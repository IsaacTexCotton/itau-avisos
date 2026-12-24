package app.itauavisos.core

import java.util.Base64

/** RETIDO: o item não pode sair do celular como está (motivo no [ItemFila.motivo]); nunca é apagado e não trava a fila. */
enum class Situacao { PENDENTE, ENTREGUE, RETIDO }

/** Um aviso na fila do celular, com a sua sequência e se já foi entregue ao script. */
data class ItemFila(
    val aviso: Aviso,
    val sequencia: Long,
    val situacao: Situacao,
    val gmailId: String? = null,
    val entregueEmMs: Long = 0,
    /** Só para RETIDO: código curto do motivo (nunca texto de aviso). */
    val motivo: String = "",
)

/**
 * Lista de avisos guardada no celular e fila de entrega ao script do Google.
 *
 * - Cada aviso novo ganha a próxima sequência (1, 2, 3...), gravada junto com ele, sem buraco.
 * - O mesmo ID não entra duas vezes.
 * - Pendentes nunca são apagados. Entregues saem 30 dias depois da entrega ([limpar]) e, se a lista
 *   passar do limite, os entregues mais antigos saem antes disso.
 * - De cada aviso apagado fica só o começo do ID, por um ano, para que a releitura da barra de
 *   notificações não o guarde e envie de novo. O ID é um resumo (SHA-256): não dá para ler o aviso nele.
 */
class RegistroAvisos(private val limite: Int = LIMITE_PADRAO) {
    private val itens = LinkedHashMap<String, ItemFila>()
    private val parecidos = sortedSetOf<String>()
    private val confirmados = sortedSetOf<String>()

    /** Começo do ID de cada aviso apagado → quando foi apagado. */
    private val apagados = LinkedHashMap<String, Long>()

    var proximaSequencia: Long = 1
        private set

    /** Os contadores que somam desde a instalação (A-2: a lista é [Contador]); os "de agora" são calculados em [valorDe]. */
    private val somas = java.util.EnumMap<Contador, Int>(Contador::class.java)

    private fun somar(c: Contador) { if ((somas[c] ?: 0) < Int.MAX_VALUE) somas[c] = (somas[c] ?: 0) + 1 }
    private fun definir(c: Contador, n: Int) { somas[c] = n.coerceAtLeast(0) }

    /** O valor de um contador agora (os de soma, do registro; os "de agora", calculados). */
    fun valorDe(c: Contador): Int = when (c) {
        Contador.RETIDOS -> totalRetidos
        Contador.PACOTES_PARECIDOS -> pacotesParecidosPendentes.size
        Contador.DESCARTADOS_SEGURANCA, Contador.VALOR_ALTERADO, Contador.REMASCARADOS, Contador.REPETIDOS_IGNORADOS,
        Contador.ITAU_VISTAS, Contador.ITAU_SEM_TEXTO, Contador.ITAU_RESUMO_IGNORADO -> somas[c] ?: 0
    }

    /** Todos os contadores, na ordem de [Contador]: é o que vai na `situacao` do envio. */
    fun contadores(): Map<Contador, Int> = Contador.entries.associateWith { valorDe(it) }

    /** Quantos avisos guardados tiveram um valor em reais mexido pela máscara (a máscara valeu). */
    val valorAlterado: Int get() = valorDe(Contador.VALOR_ALTERADO)

    private val vistos = LinkedHashMap<String, FormatoVisto>()

    /** Formatos de notificação do Itaú já vistos (só o jeito, nunca o conteúdo). */
    val formatos: List<FormatoVisto> get() = vistos.values.toList()

    /** Quantas vezes um aviso com ID já guardado chegou AO VIVO com outra hora de postagem (um repetido que foi ignorado). */
    val repetidosIgnorados: Int get() = valorDe(Contador.REPETIDOS_IGNORADOS)

    /** Quantos avisos já guardados foram mascarados de novo ao carregar (a máscara de hoje pega mais que a de antes). */
    val remascarados: Int get() = valorDe(Contador.REMASCARADOS)

    /** Quantos avisos de segurança foram barrados no celular (só o número; o texto nunca é guardado). */
    val descartadosSeguranca: Int get() = valorDe(Contador.DESCARTADOS_SEGURANCA)

    /**
     * Funil de leitura (plano de correções, item 4): notificações do pacote do Itaú que o Android entregou AO VIVO,
     * as que não tinham texto em campo nenhum e os resumos de grupo ignorados. Só números.
     */
    val itauVistas: Int get() = valorDe(Contador.ITAU_VISTAS)
    val itauSemTexto: Int get() = valorDe(Contador.ITAU_SEM_TEXTO)
    val itauResumoIgnorado: Int get() = valorDe(Contador.ITAU_RESUMO_IGNORADO)
    var ultimaConexaoMs: Long = 0
        private set
    var vigia = SituacaoVigia()
        private set
    var autoteste = SituacaoAutoteste()
        private set
    var sistema = SituacaoSistema()
        private set

    /** Último envio que o script respondeu e registrou (inclusive o sinal de vida). */
    var ultimoContatoMs: Long = 0
        private set
    var ultimaTentativaMs: Long = 0
        private set

    /** Última vez que o celular mostrou a notificação de "script sem resposta" (E3). */
    var alertaLocalMs: Long = 0
        private set
    var versaoScript: String = ""
        private set

    /** Último problema no envio, como um código curto (nunca texto de aviso). */
    var ultimoErro: String = ""
        private set
    var ultimoErroMs: Long = 0
        private set

    /** Motivo de o envio estar parado até alguém mexer na configuração (chave_invalida, formato_invalido...). */
    var parado: String = ""
        private set

    val lista: List<Aviso> get() = itens.values.sortedByDescending { it.aviso.horaItauMs }.map { it.aviso }
    val itensFila: List<ItemFila> get() = itens.values.sortedBy { it.sequencia }
    val pacotesParecidos: Set<String> get() = parecidos

    /** Pacotes parecidos que o Isaac confirmou com um toque como sendo o app do Itaú: passam a ser lidos. */
    val pacotesConfirmados: Set<String> get() = confirmados

    /** Parecidos que ainda esperam o toque do Isaac (nada deles é lido). */
    val pacotesParecidosPendentes: Set<String> get() = parecidos - confirmados

    /**
     * R-3: há um app parecido esperando o toque e nenhum sinal do Itaú esperado: nenhuma notificação dele vista ao vivo
     * (o contador volta a zero quando o app é atualizado) e nenhum aviso dele na fila (que sobrevive à atualização).
     * É a única condição para o alerta de "app parecido", no diagnóstico e na notificação local.
     */
    val semSinalDoItauEsperado: Boolean
        get() = pacotesParecidosPendentes.isNotEmpty() && itauVistas == 0 &&
            itens.values.none { it.aviso.origem == FiltroItau.PACOTE_ITAU }
    val totalPendentes: Int get() = itens.values.count { it.situacao == Situacao.PENDENTE }
    val totalEntregues: Int get() = itens.values.count { it.situacao == Situacao.ENTREGUE }
    val totalRetidos: Int get() = itens.values.count { it.situacao == Situacao.RETIDO }
    val totalApagados: Int get() = apagados.size

    fun foiApagado(id: String): Boolean = apagados.containsKey(curto(id))

    fun item(id: String): ItemFila? = itens[id]

    /** Devolve true se o aviso era novo. Um aviso já entregue e apagado não volta. */
    fun guardar(aviso: Aviso, valorAlterado: Boolean = false, aoVivo: Boolean = false): Boolean {
        check(!MascaraCartao.temDadoSensivel(aviso.texto) && !MascaraCartao.temDadoSensivel(aviso.titulo)) {
            "aviso com dado sensível não pode ser guardado"
        }
        val existente = itens[aviso.id]
        if (existente != null) {
            // Mesmo ID, ao vivo (não é releitura da barra) e com outra hora de postagem: o Itaú postou de novo um aviso
            // igual. Pode ser um repetido de verdade ou duas ocorrências iguais; só se conta, para olhar com dados.
            val antes = existente.aviso.horaPostagemMs
            if (aoVivo && antes > 0 && aviso.horaPostagemMs > 0 && antes != aviso.horaPostagemMs) {
                somar(Contador.REPETIDOS_IGNORADOS)
            }
            return false
        }
        val apagadoEm = apagados[curto(aviso.id)]
        if (apagadoEm != null) {
            // Ainda está na barra: a lembrança conta a partir de agora, para não vencer com ele à vista.
            apagados[curto(aviso.id)] = maxOf(apagadoEm, aviso.horaChegadaMs)
            return false
        }
        itens[aviso.id] = ItemFila(aviso, proximaSequencia++, Situacao.PENDENTE)
        if (valorAlterado) somar(Contador.VALOR_ALTERADO)
        aparar()
        return true
    }

    /** Os pendentes mais antigos primeiro (pela sequência), até [maximo]. */
    fun pendentes(maximo: Int): List<ItemFila> =
        itens.values.asSequence().filter { it.situacao == Situacao.PENDENTE }.sortedBy { it.sequencia }.take(maximo).toList()

    /** Chegada do pendente mais antigo fora de [noLote] (os que vão no envio agora); 0 se nenhum. */
    fun maisAntigoEsperandoFora(noLote: Set<String>): Long =
        itens.values.filter { it.situacao == Situacao.PENDENTE && it.aviso.id !in noLote }
            .minOfOrNull { it.aviso.horaChegadaMs } ?: 0L

    /** Tira um pendente da fila de envio sem apagá-lo. Só vale para pendente. */
    fun reter(id: String, motivo: String): Boolean {
        val item = itens[id] ?: return false
        if (item.situacao != Situacao.PENDENTE) return false
        itens[id] = item.copy(situacao = Situacao.RETIDO, motivo = limparCodigo(motivo))
        return true
    }

    /** Marca como entregue. Só aceita um aviso que está na fila e um número de mensagem do Gmail não vazio. */
    fun marcarEntregue(id: String, gmailId: String, agoraMs: Long): Boolean {
        val item = itens[id] ?: return false
        if (gmailId.isBlank() || item.situacao == Situacao.ENTREGUE) return false
        itens[id] = item.copy(situacao = Situacao.ENTREGUE, gmailId = gmailId, entregueEmMs = agoraMs)
        aparar()
        return true
    }

    fun anotarFormato(f: FormatoNotificacao, agoraMs: Long) {
        val antes = vistos[f.assinatura]
        if (antes == null && vistos.size >= LIMITE_FORMATOS) return
        vistos[f.assinatura] = if (antes == null) FormatoVisto(f, 1, agoraMs, agoraMs)
        else antes.copy(vezes = antes.vezes + 1, ultimaMs = agoraMs)
    }

    fun anotarDescartadoSeguranca() = somar(Contador.DESCARTADOS_SEGURANCA)

    /** Conta uma notificação do Itaú que chegou ao vivo. De outro app (IGNORADO) não conta: nunca foi lida. */
    fun anotarFunil(motivo: MontadorDeAviso.Resultado) {
        if (motivo == MontadorDeAviso.Resultado.IGNORADO) return
        somar(Contador.ITAU_VISTAS)
        if (motivo == MontadorDeAviso.Resultado.SEM_TEXTO) somar(Contador.ITAU_SEM_TEXTO)
        if (motivo == MontadorDeAviso.Resultado.RESUMO_DE_GRUPO) somar(Contador.ITAU_RESUMO_IGNORADO)
    }

    fun anotarAlertaLocal(agoraMs: Long) { alertaLocalMs = agoraMs }

    fun anotarTentativa(agoraMs: Long) { ultimaTentativaMs = agoraMs }

    fun anotarContato(agoraMs: Long, versao: String) {
        ultimoContatoMs = agoraMs
        if (versao.isNotBlank()) versaoScript = versao.take(20)
    }

    fun anotarErro(codigo: String, agoraMs: Long) {
        ultimoErro = limparCodigo(codigo)
        ultimoErroMs = agoraMs
    }

    fun limparErro() { ultimoErro = ""; ultimoErroMs = 0 }

    fun parar(motivo: String) { parado = limparCodigo(motivo) }

    /** Chamado quando a configuração muda ou o Isaac pede para tentar de novo. */
    fun liberar() { parado = "" }

    /** Devolve true se o pacote ainda não era conhecido. Só o nome é guardado. */
    fun anotarPacoteParecido(pacote: String): Boolean = parecidos.add(pacote)

    /** O toque do Isaac em "Usar este app como o Itaú". Só vale para um pacote que o app já viu; devolve true se mudou algo. */
    fun confirmarPacote(pacote: String): Boolean = pacote in parecidos && confirmados.add(pacote)
    fun anotarConexao(ms: Long) { ultimaConexaoMs = ms }

    /**
     * Anota uma conferência do vigia e devolve as faltas seguidas antes desta, para [Vigia.decidir].
     * - Com o acesso desligado não há falta a contar: só o Isaac religa, e depois o vigia começa pedindo.
     * - Se a leitura conectou depois da conferência anterior, a sequência de faltas foi quebrada (o Android
     *   recriou o app e esta conferência roda antes da nova conexão): conta como primeira falta, e o vigia
     *   só pede para religar, sem forçar (forçar derruba a leitura por um instante).
     */
    fun anotarVigia(agoraMs: Long, conectado: Boolean, acessoLigado: Boolean = true): Int {
        val antes = vigia.faltasSeguidas
        val conectouDesdeAAnterior = ultimaConexaoMs > vigia.ultimaMs
        val (faltas, devolve) = when {
            !acessoLigado || conectado -> 0 to antes
            conectouDesdeAAnterior -> 1 to 0
            else -> (antes + 1) to antes
        }
        vigia = vigia.copy(ultimaMs = agoraMs, faltasSeguidas = faltas)
        return devolve
    }

    fun anotarReligamento(agoraMs: Long) {
        vigia = vigia.copy(religamentos = vigia.religamentos + 1, ultimoReligamentoMs = agoraMs)
    }

    /**
     * Começa um autoteste e devolve a marca que vai na notificação de teste. Se um teste ainda está no
     * prazo, devolve a marca dele: testar de novo não pode contar uma falha que não houve. Um teste
     * anterior que passou do prazo sem ser visto conta como falha.
     */
    fun iniciarAutoteste(agoraMs: Long): Long {
        val enviado = autoteste.enviadoMs
        if (enviado > 0 && agoraMs - enviado in 0 until Autoteste.PRAZO_MS) return enviado
        if (enviado > 0) concluirAutoteste(Autoteste.Resultado.FALHOU, agoraMs)
        autoteste = autoteste.copy(enviadoMs = agoraMs)
        return agoraMs
    }

    /** A leitura viu a notificação de teste [enviadoMs]. Só vale para o teste que está esperando. */
    fun anotarAutotesteVisto(enviadoMs: Long, agoraMs: Long): Boolean {
        if (enviadoMs <= 0 || enviadoMs != autoteste.enviadoMs) return false
        concluirAutoteste(Autoteste.Resultado.PASSOU, agoraMs)
        autoteste = autoteste.copy(demoraMs = maxOf(0, agoraMs - enviadoMs))
        return true
    }

    /**
     * Fecha o teste que esperava, se o prazo passou sem a leitura ver. Devolve FALHOU nesse caso, ou
     * SEM_ACESSO se o acesso a notificações estava desligado: aí a leitura não tinha como ver, e isso
     * não é falha dela.
     */
    fun fecharAutoteste(agoraMs: Long, acessoLigado: Boolean = true): Autoteste.Resultado? {
        val enviado = autoteste.enviadoMs
        if (enviado <= 0 || agoraMs - enviado < Autoteste.PRAZO_MS) return null
        if (!acessoLigado) {
            anotarAutotesteImpedido(Autoteste.Resultado.SEM_ACESSO, agoraMs)
            return Autoteste.Resultado.SEM_ACESSO
        }
        concluirAutoteste(Autoteste.Resultado.FALHOU, agoraMs)
        return Autoteste.Resultado.FALHOU
    }

    /** Não deu para testar (sem acesso ou sem permissão). Não conta como falha da leitura. */
    fun anotarAutotesteImpedido(motivo: Autoteste.Resultado, agoraMs: Long) {
        autoteste = autoteste.copy(enviadoMs = 0, ultimoResultado = motivo, ultimoResultadoMs = agoraMs)
    }

    private fun concluirAutoteste(resultado: Autoteste.Resultado, agoraMs: Long) {
        val a = autoteste
        autoteste = when (resultado) {
            Autoteste.Resultado.PASSOU -> a.copy(passou = a.passou + 1, falhasSeguidas = 0)
            else -> a.copy(falhou = a.falhou + 1, falhasSeguidas = a.falhasSeguidas + 1)
        }.copy(enviadoMs = 0, ultimoResultado = resultado, ultimoResultadoMs = agoraMs)
    }

    /** Anota a versão do sistema. Devolve true se ela mudou desde a última vista. */
    fun anotarVersaoSistema(versao: String, agoraMs: Long): Boolean {
        if (versao.isEmpty() || versao == sistema.versao) return false
        val primeira = sistema.versao.isEmpty()
        sistema = if (primeira) sistema.copy(versao = versao) else sistema.copy(versao = versao, mudouEmMs = agoraMs)
        return !primeira
    }

    fun marcarConferido(agoraMs: Long) { sistema = sistema.copy(conferidoEmMs = agoraMs) }

    /** Anota os ajustes vistos agora e devolve os que estavam ligados e caíram. */
    fun anotarAjustes(acesso: Boolean, bateria: Boolean, agoraMs: Long): Set<Ajuste> {
        val perdidos = buildSet {
            if (sistema.acesso == 1 && !acesso) add(Ajuste.ACESSO)
            if (sistema.bateria == 1 && !bateria) add(Ajuste.BATERIA)
        }
        sistema = sistema.copy(
            acesso = if (acesso) 1 else 0,
            bateria = if (bateria) 1 else 0,
            alertaEmMs = if (perdidos.isEmpty()) sistema.alertaEmMs else agoraMs,
        )
        return perdidos
    }

    fun anotarQueda(agoraMs: Long) { vigia = vigia.copy(ultimaQuedaMs = agoraMs) }
    fun anotarIconeRecusado(agoraMs: Long) { vigia = vigia.copy(iconeRecusadoMs = agoraMs) }

    /**
     * Apaga os entregues há [DIAS_NO_CELULAR] dias ou mais (o histórico fica no Gmail) e esquece os IDs
     * apagados há mais de [DIAS_LEMBRANDO_APAGADOS] dias. Devolve quantos avisos saíram.
     */
    fun limpar(agoraMs: Long): Int {
        val corte = agoraMs - DIAS_NO_CELULAR * UM_DIA_MS
        val velhos = itens.values.filter { it.situacao == Situacao.ENTREGUE && entregueEm(it) <= corte }
        velhos.forEach { apagar(it, agoraMs) }
        val corteLembranca = agoraMs - DIAS_LEMBRANDO_APAGADOS * UM_DIA_MS
        apagados.entries.removeIf { it.value <= corteLembranca }
        return velhos.size
    }

    /** O texto dos entregues que ele apagou de vez sai do celular. [codigos]: o começo de cada ID. O que ainda não foi entregue fica. */
    fun esquecerEntregues(codigos: Set<String>, agoraMs: Long): Int {
        val saem = itens.values.filter { it.situacao == Situacao.ENTREGUE && curto(it.aviso.id) in codigos }
        saem.forEach { apagar(it, agoraMs) }
        return saem.size
    }

    /** Devolve o item com título e texto mascarados pela regra de hoje; soma [remascarados] se algo mudou. */
    private var apelido: ApelidoDoFinal? = null

    private fun remascarar(i: ItemFila): ItemFila {
        val novo = remascararAviso(i.aviso)
        return if (novo === i.aviso) i else i.copy(aviso = novo)
    }

    private fun remascararAviso(a: Aviso): Aviso {
        val titulo = MascaraCartao.mascarar(a.titulo, apelido)
        val texto = MascaraCartao.mascarar(a.texto, apelido)
        if (titulo == a.titulo && texto == a.texto) return a
        somar(Contador.REMASCARADOS)
        return a.copy(titulo = titulo, texto = texto)
    }

    private fun entregueEm(i: ItemFila) = if (i.entregueEmMs > 0) i.entregueEmMs else i.aviso.horaChegadaMs

    private fun apagar(i: ItemFila, agoraMs: Long) {
        itens.remove(i.aviso.id)
        apagados[curto(i.aviso.id)] = agoraMs
    }

    private fun aparar() {
        if (itens.size <= limite) return
        val entreguesAntigos = itens.values.filter { it.situacao == Situacao.ENTREGUE }.sortedBy { it.sequencia }
        for (e in entreguesAntigos) {
            if (itens.size <= limite) break
            apagar(e, maxOf(entregueEm(e), e.aviso.horaChegadaMs))
        }
    }

    fun paraTexto(): String = buildString {
        appendLine("formato\t2")
        appendLine("sequencia\t$proximaSequencia")
        appendLine("conexao\t$ultimaConexaoMs")
        appendLine((listOf("contadores") + GRUPO_CONTADORES.map { valorDe(it) }).joinToString("\t"))
        appendLine((listOf("funil") + GRUPO_FUNIL.map { valorDe(it) }).joinToString("\t"))
        vigia.let {
            appendLine(
                listOf("vigia", it.ultimaMs, it.faltasSeguidas, it.religamentos, it.ultimoReligamentoMs, it.ultimaQuedaMs, it.iconeRecusadoMs)
                    .joinToString("\t")
            )
        }
        autoteste.let {
            appendLine(
                listOf("autoteste", it.enviadoMs, it.ultimoResultado?.name ?: "-", it.ultimoResultadoMs, it.demoraMs,
                    it.falhasSeguidas, it.passou, it.falhou).joinToString("\t")
            )
        }
        sistema.let {
            appendLine(
                listOf("sistema", b64(it.versao), it.mudouEmMs, it.conferidoEmMs, it.acesso, it.bateria, it.alertaEmMs)
                    .joinToString("\t")
            )
        }
        appendLine(
            listOf("envio", ultimoContatoMs, ultimaTentativaMs, b64(versaoScript), b64(ultimoErro), ultimoErroMs, b64(parado))
                .joinToString("\t")
        )
        appendLine("alertalocal\t$alertaLocalMs")
        vistos.values.forEach {
            appendLine(
                listOf(
                    "formato", b64(it.formato.template), b64(it.formato.chaves.joinToString(",")),
                    if (it.formato.resumoDeGrupo) 1 else 0, b64(it.formato.canal), it.vezes, it.primeiraMs, it.ultimaMs,
                ).joinToString("\t")
            )
        }
        parecidos.forEach { appendLine("parecido\t${b64(it)}") }
        confirmados.forEach { appendLine("confirmado\t${b64(it)}") }
        apagados.forEach { (id, ms) -> appendLine("apagado\t$id\t$ms") }
        itensFila.forEach {
            val a = it.aviso
            appendLine(
                listOf(
                    "item", a.id, b64(a.origem), a.horaItauMs, a.horaChegadaMs, b64(a.titulo), b64(a.texto),
                    it.sequencia, it.situacao.name, b64(it.gmailId.orEmpty()), it.entregueEmMs, b64(it.motivo), a.horaPostagemMs,
                ).joinToString("\t")
            )
        }
    }

    companion object {
        /**
         * As colunas das linhas "contadores" e "funil" do arquivo, na ordem em que já eram gravadas (o formato do arquivo não
         * muda). Todo contador de soma tem de estar num dos dois grupos; um teste confere.
         */
        internal val GRUPO_CONTADORES = listOf(
            Contador.DESCARTADOS_SEGURANCA, Contador.VALOR_ALTERADO, Contador.REMASCARADOS, Contador.REPETIDOS_IGNORADOS,
        )
        internal val GRUPO_FUNIL = listOf(Contador.ITAU_VISTAS, Contador.ITAU_SEM_TEXTO, Contador.ITAU_RESUMO_IGNORADO)

        const val LIMITE_PADRAO = 1000
        const val LIMITE_FORMATOS = 30
        const val DIAS_NO_CELULAR = 30L
        const val DIAS_LEMBRANDO_APAGADOS = 365L
        private const val UM_DIA_MS = 86_400_000L

        /** Mesmo tamanho que o script guarda: 32 caracteres do SHA-256 bastam para não repetir. */
        private fun curto(id: String) = id.take(32)
        private val idCurto = Regex("^[0-9a-f]{32}$")

        private val codigoSeguro = Regex("[^a-z0-9_]")
        private fun limparCodigo(c: String) = c.lowercase().replace(codigoSeguro, "_").take(40)

        private fun b64(s: String) = Base64.getEncoder().encodeToString(s.toByteArray(Charsets.UTF_8))
        private fun de64(s: String) = String(Base64.getDecoder().decode(s), Charsets.UTF_8)

        /**
         * Lê o que [paraTexto] gravou. Linhas estragadas são puladas.
         * Também lê o arquivo da fase 1 (formato 1): esses avisos entram como pendentes,
         * na ordem em que chegaram.
         */
        fun deTexto(texto: String, limite: Int = LIMITE_PADRAO, apelido: ApelidoDoFinal? = null): RegistroAvisos {
            val r = RegistroAvisos(limite)
            r.apelido = apelido
            val itensLidos = ArrayList<ItemFila>()
            val antigos = ArrayList<Aviso>()
            var seqGravada = 1L
            for (linha in texto.lineSequence()) {
                val c = linha.split('\t')
                try {
                    when (c[0]) {
                        "sequencia" -> seqGravada = c[1].toLong()
                        "conexao" -> r.ultimaConexaoMs = c[1].toLong()
                        // Arquivo antigo, com menos colunas: o que falta é zero.
                        "contadores" -> GRUPO_CONTADORES.forEachIndexed { i, k -> r.definir(k, if (i == 0) c[1].toInt() else c.getOrNull(i + 1)?.toInt() ?: 0) }
                        "funil" -> GRUPO_FUNIL.forEachIndexed { i, k -> r.definir(k, if (i == 0) c[1].toInt() else c.getOrNull(i + 1)?.toInt() ?: 0) }
                        "vigia" -> r.vigia = SituacaoVigia(
                            c[1].toLong(), c[2].toInt(), c[3].toInt(), c[4].toLong(), c[5].toLong(), c[6].toLong(),
                        )
                        "autoteste" -> r.autoteste = SituacaoAutoteste(
                            c[1].toLong(),
                            if (c[2] == "-") null else Autoteste.Resultado.valueOf(c[2]),
                            c[3].toLong(), c[4].toLong(), c[5].toInt(), c[6].toInt(), c[7].toInt(),
                        )
                        "sistema" -> r.sistema = SituacaoSistema(
                            de64(c[1]), c[2].toLong(), c[3].toLong(), c[4].toInt(), c[5].toInt(), c[6].toLong(),
                        )
                        "envio" -> {
                            r.ultimoContatoMs = c[1].toLong()
                            r.ultimaTentativaMs = c[2].toLong()
                            r.versaoScript = de64(c[3])
                            r.ultimoErro = de64(c[4])
                            r.ultimoErroMs = c[5].toLong()
                            r.parado = de64(c[6])
                        }
                        "parecido" -> r.anotarPacoteParecido(de64(c[1]))
                        "confirmado" -> r.confirmados.add(de64(c[1]))
                        "alertalocal" -> r.alertaLocalMs = c[1].toLong()
                        "formato" -> {
                            val chaves = de64(c[2]).split(',').filter { k -> k.isNotEmpty() }
                            val f = FormatoNotificacao(de64(c[1]), chaves, c[3] == "1", de64(c[4]))
                            if (r.vistos.size < LIMITE_FORMATOS) {
                                r.vistos[f.assinatura] = FormatoVisto(f, c[5].toInt(), c[6].toLong(), c[7].toLong())
                            }
                        }
                        "apagado" -> {
                            require(idCurto.matches(c[1]))
                            r.apagados[c[1]] = c[2].toLong()
                        }
                        "item" -> {
                            val a = Aviso(c[1], de64(c[2]), c[3].toLong(), c[4].toLong(), de64(c[5]), de64(c[6]))
                            val seq = c[7].toLong()
                            require(seq >= 1)
                            val sit = Situacao.valueOf(c[8])
                            val gmail = de64(c[9]).ifEmpty { null }
                            require(sit != Situacao.ENTREGUE || gmail != null)
                            val motivo = c.getOrNull(11)?.let { m -> de64(m) }.orEmpty()
                            val postagem = c.getOrNull(12)?.toLongOrNull() ?: 0L
                            itensLidos.add(ItemFila(a.copy(horaPostagemMs = postagem), seq, sit, gmail, c[10].toLong(), motivo))
                        }
                        "aviso" -> antigos.add(Aviso(c[1], de64(c[2]), c[3].toLong(), c[4].toLong(), de64(c[5]), de64(c[6])))
                    }
                } catch (e: RuntimeException) {
                    // Linha estragada: fica de fora, e o resto do arquivo é lido.
                }
            }
            val maiorLida = itensLidos.maxOfOrNull { it.sequencia } ?: 0
            r.proximaSequencia = maxOf(seqGravada, maiorLida + 1)
            for (lido in itensLidos.sortedBy { it.sequencia }) {
                // Máscara de hoje sobre o que foi gravado antes: mascara de novo em vez de descartar. O item
                // (ID, sequência, situação) não muda; um pendente nunca some por causa da máscara.
                val it = r.remascarar(lido)
                val a = it.aviso
                if (r.itens.containsKey(a.id) || r.foiApagado(a.id)) continue
                r.itens[a.id] = it
                // Entregue que a regra de segurança de hoje barraria: sai do celular (o e-mail é apagado à mão no
                // Gmail). Pendente nunca é apagado aqui.
                if (it.situacao == Situacao.ENTREGUE && FiltroSeguranca.ehAvisoDeSeguranca(a.titulo, a.texto)) {
                    r.apagar(it, r.entregueEm(it))
                }
            }
            antigos.sortedBy { it.horaChegadaMs }.forEach {
                try { r.guardar(r.remascararAviso(it)) } catch (e: RuntimeException) { /* linha do arquivo da fase 1 que não vale: fica de fora */ }
            }
            r.aparar()
            return r
        }
    }
}
