package app.itauavisos.core

import java.util.Base64

/** Os nomes de categoria. Os do sistema são iguais aos do script (Movimentos.js): é por eles que os dois se entendem. */
object Categorias {
    /** As de saída, na ordem dos botões. O script acrescenta à planilha as que faltarem. */
    val SAIDA = listOf("Mercado", "Restaurante", "Transporte", "Casa", "Saúde", "Lazer", "Assinaturas", "Compras", "Outros")
    const val SALARIO = "Salário"
    const val OUTRAS_ENTRADAS = "Outras entradas"
    const val REEMBOLSO = "Reembolso"
    const val E_MEU = "É meu (passagem)"
    const val IGNORAR = "Ignorar (não é movimento)"

    /** As de dinheiro que entra, na ordem dos botões. */
    val ENTRADA = listOf(SALARIO, OUTRAS_ENTRADAS, REEMBOLSO)
    val SISTEMA = listOf(E_MEU, IGNORAR)
    val TODAS = SAIDA + ENTRADA + SISTEMA

    /** O nome curto que cabe num botão. */
    fun rotulo(c: String): String = when (c) {
        E_MEU -> "É meu"
        IGNORAR -> "Ignorar"
        else -> c
    }
}

/** Quem pôs a categoria. */
enum class Origem { NINGUEM, VOCE, APP }

/** Até onde vale uma correção. */
enum class Alcance { SO_ESTE, PROXIMOS, SEMPRE_PERGUNTAR }

/** Um movimento lido de um aviso (ou lançado à mão), com a categoria dele. */
data class Gasto(
    val id: String,
    val ms: Long,
    val especie: Especie,
    val sinal: ResumoAviso.Sinal,
    val centavos: Long,
    val quem: String,
    val parcelas: Int = 1,
    val total: Long = centavos,
    val cartao: String = "",
    val categoria: String = "",
    val reembolsoDe: String = "",
    val origem: Origem = Origem.NINGUEM,
    /** A escolha já está no script (ou não há escolha para mandar). */
    val enviada: Boolean = true,
    /** Num estorno: a compra que ele devolve. A categoria acompanha a da compra, aqui e no script. */
    val segue: String = "",
    /** Lançado à mão no app: não existe aviso, então o movimento vai junto da escolha. */
    val manual: Boolean = false,
    /** Quando o aviso não diz se entrou ou saiu: o que o Isaac disse. */
    val disse: ResumoAviso.Sinal = ResumoAviso.Sinal.NENHUM,
    /** Cresce a cada mudança, para o script saber qual escolha é a mais nova. */
    val vez: Long = 0,
    /** Quando entrou por um extrato em PDF; 0 se veio de aviso ou foi lançado à mão. Os 60 dias no celular contam daqui. */
    val importadoMs: Long = 0,
    /** A escolha foi dele, num card que valia para vários do mesmo lugar. A origem fica APP: uma correção do lugar troca todos eles. */
    val grupo: Boolean = false,
    /** Numa linha do extrato: se entra na conta do Guardado. Fica só no celular. */
    val cofrinho: Cofrinho = Cofrinho.FORA,
) {
    /** Foi ele quem disse a categoria, neste gasto ou no card do lugar. */
    val eleEscolheu: Boolean get() = categoria.isNotEmpty() && (origem == Origem.VOCE || grupo)

    /** Não existe aviso no script: o movimento vai junto da escolha. */
    val semAviso: Boolean get() = manual || importadoMs > 0

    val sinalCerto: ResumoAviso.Sinal get() = if (sinal == ResumoAviso.Sinal.NENHUM) disse else sinal

    val entrou: Boolean get() = sinalCerto == ResumoAviso.Sinal.ENTRADA || categoria in Categorias.ENTRADA

    /** Dinheiro que entrou pede Salário, Outras entradas ou Reembolso. Estorno não: ele desconta de uma categoria de gasto. */
    val pedeEntrada: Boolean get() = sinal == ResumoAviso.Sinal.ENTRADA && especie != Especie.ESTORNO

    /** O nome do lugar ou da pessoa, que é o que o Isaac procura com os olhos. Sem nome no aviso, o que ele é. */
    val nome: String get() = if (quem.isNotEmpty()) NomeDoLugar.bonito(quem) else when (especie) {
        Especie.PIX_ENVIADO -> "Pix enviado"
        Especie.PIX_RECEBIDO -> "Pix recebido"
        Especie.COMPRA -> "Compra no cartão"
        Especie.ESTORNO -> "Estorno"
        Especie.OUTRO -> "Movimento na conta"
    }

    /** O que o nome não diz. Vazio na compra comum, que é quase tudo. */
    val tipo: String get() = when {
        especie == Especie.COMPRA && parcelas > 1 -> "em ${parcelas}x"
        quem.isEmpty() -> ""
        especie == Especie.PIX_ENVIADO -> "Pix enviado"
        especie == Especie.PIX_RECEBIDO -> "Pix recebido"
        especie == Especie.ESTORNO -> "Estorno"
        else -> ""
    }

    /** Nome e tipo numa linha só, para notificações, janelas e listas. */
    val resumo: String get() = if (tipo.isEmpty()) nome else "$nome · $tipo"
}

/** Um lugar ou pessoa que o app conhece. [sempre]: vende de tudo, então pergunta toda vez. */
data class Lugar(val chave: String, val nome: String, val categoria: String, val sempre: Boolean)

/** O que uma ação mudou, para o botão Desfazer: como estavam, e como ficaram, os gastos e a memória do lugar. */
class Mudanca internal constructor(
    internal val gastos: Map<String, Gasto>,
    internal val depois: Map<String, Gasto>,
    internal val chave: String,
    internal val lugar: Lugar?,
    internal val lugarDepois: Lugar?,
    /** Quantos outros gastos do mesmo lugar entraram junto. */
    val juntos: Int,
    /** Os gastos do lugar que o caderno já tinha: o que entrar depois, pela memória que esta ação ensinou, sai com ela. */
    internal val doLugar: Set<String>,
) {
    /** O gasto em que ele tocou, como ficou. */
    val gastoQueFoi: Gasto get() = depois.values.first()
}

/**
 * Um card da tela: os gastos do mesmo lugar ou pessoa que esperam categoria, do mais novo ao mais velho (plano aprovado pelo Isaac em
 * 24/12/2026). O que não dá para juntar é um card de um gasto só.
 */
class CardDeGastos internal constructor(val gastos: List<Gasto>) {
    val primeiro: Gasto get() = gastos.first()
    val ids: List<String> get() = gastos.map { it.id }
    val quantos: Int get() = gastos.size
    val soma: Long get() = gastos.sumOf { it.centavos }

    companion object { fun de(g: Gasto) = CardDeGastos(listOf(g)) }
}

/**
 * O caderno das categorias, só no celular: os movimentos dos últimos [DIAS_NO_CELULAR] dias (decisão do Isaac, 22/12/2026)
 * e a memória dos lugares. Regras aprovadas por ele:
 * - compra no cartão num lugar conhecido entra sozinha; num lugar novo, pergunta, uma vez para todos os que esperam ([cards]);
 * - Pix sempre pergunta, a não ser que ele diga "este e os próximos" para aquela pessoa;
 * - o que ele escolheu com a mão nunca é trocado pelo app;
 * - Salário nunca é posto sozinho (a mesma empresa paga vale e 13º, que não abrem mês).
 * Lugar é comparado pelo nome inteiro: perguntar uma vez a mais é melhor do que juntar dois lugares diferentes.
 */
class LivroCategorias {
    private val gastos = LinkedHashMap<String, Gasto>()
    private val memoria = LinkedHashMap<String, Lugar>()
    /** As linhas de extrato que ele já viu, pelo começo do código: true se entrou (ou já estava), false se deixou de fora. */
    private val doExtrato = LinkedHashMap<String, Boolean>()
    /**
     * O que já saiu da lista aos 60 dias, sem nome: um extrato antigo não pode contar de novo o que veio de aviso, e "Apagar tudo" ainda
     * alcança os totais. Os de antes da 0.13.0 não têm código.
     */
    private val esquecidos = ArrayList<Gasto>()
    /** Aviso lido depois que o extrato já tinha trazido o gasto: código do aviso e o da linha do extrato. */
    private val repetidos = LinkedHashMap<String, String>()
    private var ultimaVez = 0L

    /** Do mais antigo ao mais novo. */
    private val apagamentos = ArrayList<Apagamento>()
    /** As que o script ainda não confirmou ([ordemDeIgnorar]). */
    private val ordens = LinkedHashMap<String, Gasto>()
    /** Avisos apagados (começo do código e a hora): a lista de avisos do celular é relida toda hora, e eles não podem voltar. */
    private val naoVoltam = LinkedHashMap<String, Long>()
    /** O que ele tinha escolhido à mão em linhas do extrato que apagou: a mesma linha, importada de novo, volta com a categoria. */
    private val escolhidas = LinkedHashMap<String, Escolhida>()
    private data class Escolhida(val categoria: String, val reembolsoDe: String, val grupo: Boolean)
    /** Os cards que ele deixou para depois, na ordem: vão para o fim da fila. */
    private val paraDepois = LinkedHashSet<String>()
    /** Qual revisão das regras automáticas este caderno já teve ([reverRegras]). O que nasce agora já segue as de hoje. */
    private var regras = REGRAS
    /** Quando o script confirmou a última ordem. */
    private var ordemMs = 0L
    private var guardado = EstadoGuardado()

    /** Só os testes trocam. */
    internal var relogio: () -> Long = { System.currentTimeMillis() }

    /** Desde quando os avisos viram gasto aqui. 0: ainda não decidido. */
    var inicioMs: Long = 0
        private set

    /** Dia (AAAA-MM-DD) do último lembrete da noite. */
    var ultimoLembrete: String = ""
        internal set

    /** Código do último problema ao mandar as escolhas; vazio quando deu certo. */
    var erro: String = ""
        private set

    /** Do mais novo ao mais velho. */
    val todos: List<Gasto> get() = gastos.values.sortedByDescending { it.ms }
    val lugares: List<Lugar> get() = memoria.values.sortedBy { LeituraAviso.normalizar(it.nome) }

    fun gasto(id: String): Gasto? = gastos[id]

    /** Os que esperam o Isaac, do mais novo ao mais velho. Estorno ligado a uma compra espera por ela, não por ele. */
    val pendentes: List<Gasto> get() = todos.filter { it.categoria.isEmpty() && it.segue !in gastos }

    /** Só os que chegaram por aviso: o lembrete da noite não cobra um extrato inteiro. */
    val esperandoDeAviso: Int get() = pendentes.count { it.importadoMs == 0L }

    /**
     * Os cards, na ordem da tela: primeiro os lugares com mais dinheiro desde [desdeMs] (o mês que os gráficos mostram), depois os
     * que só têm gasto antigo. No fim, os que ele deixou para depois. [separado]: o gasto que a notificação perguntou, num card só dele.
     */
    fun cards(desdeMs: Long, separado: String? = null): List<CardDeGastos> {
        val grupos = pendentes.groupBy { if (it.id == separado) it.id else chaveDoCard(it) }
        val depois = paraDepois.toList()
        return grupos.entries.sortedWith(
            compareBy<Map.Entry<String, List<Gasto>>> { depois.indexOf(it.key) }
                .thenByDescending { e -> e.value.filter { it.ms >= desdeMs }.sumOf { it.centavos } }
                .thenByDescending { e -> e.value.sumOf { it.centavos } },
        ).map { CardDeGastos(it.value) }
    }

    /** Quantos do mesmo lugar ou pessoa ainda esperam: o que ele respondeu na notificação não os leva junto. */
    fun esperamComo(g: Gasto): Int = pendentes.count { chaveDoCard(it) == chaveDoCard(g) && it.id != g.id }

    /** Em quantos cards couberam os que entraram pelo extrato guardado em [ms]. */
    fun cardsDoExtrato(ms: Long): Int = cards(ms).count { c -> c.gastos.any { it.importadoMs == ms } }

    /** A escolha neste card vai valer também para as próximas compras do lugar. */
    fun aprendeNo(c: CardDeGastos): Boolean = aprendeCom(c.primeiro.id, Categorias.SAIDA.first())

    /** O card de [ids] vai para o fim da fila. Continua sem categoria, e o que chegar do mesmo lugar vai junto. */
    fun deixarParaDepois(ids: List<String>): Boolean {
        val chave = chaveDoCard(ids.firstNotNullOfOrNull { gastos[it] } ?: return false)
        paraDepois.remove(chave)
        return paraDepois.add(chave)
    }

    fun anotarErro(codigo: String) { erro = codigo.lowercase().replace(Regex("[^a-z0-9_]"), "_").take(40) }

    /**
     * O início só anda para trás: a planilha pode ter começado antes deste app. Depois de um extrato ele não anda mais, porque os
     * avisos antigos contariam de novo o que o extrato já trouxe.
     */
    fun comecarEm(ms: Long) { if (ms > 0 && (inicioMs == 0L || (ms < inicioMs && doExtrato.isEmpty()))) inicioMs = ms }

    /** Põe no caderno os avisos que ainda não estão nele. Devolve os gastos novos, na ordem em que aconteceram. */
    fun acompanhar(avisos: List<Aviso>, agoraMs: Long): List<Gasto> {
        val corte = maxOf(inicioMs, agoraMs - DIAS_NO_CELULAR * DIA_MS)
        return trazer(avisos.filter { it.horaItauMs >= corte })
    }

    private fun trazer(avisos: List<Aviso>): List<Gasto> =
        avisos.filter { it.id !in gastos && !foiApagado(it.id) }.sortedBy { it.horaItauMs }
            // Um aviso esquisito fica fora sozinho; os outros entram.
            .mapNotNull { runCatching { registrar(it) }.getOrNull() }

    private fun registrar(a: Aviso): Gasto? {
        val l = LeituraAviso.de(a.titulo, a.texto) ?: return null
        val lido = Gasto(a.id, a.horaItauMs, l.especie, l.sinal, l.centavos, l.quem.take(TAMANHO_QUEM), l.parcelas, l.total, l.cartao)
        val doExtrato = linhaQueJaTrouxe(lido)
        if (doExtrato != null) {
            repetidos[lido.id] = doExtrato.id
            gastos[lido.id] = mudou(lido.copy(categoria = Categorias.IGNORAR, origem = Origem.APP))
            return gastos[lido.id]
        }
        // A linha que o trouxe está apagada: ele conta, mas se o Desfazer a devolver volta a ser repetido.
        apagamentos.asReversed().firstNotNullOfOrNull { a -> linhaQueJaTrouxe(lido, a.gastos, a.repetidos)?.let { a.repetidos[lido.id] = it.id } }
        val g = categorizar(lido, if (l.especie == Especie.ESTORNO) compraDoEstorno(lido) else null)
        gastos[g.id] = if (g.categoria.isNotEmpty()) mudou(g) else g
        return gastos[g.id]
    }

    /**
     * O aviso de antes da importação que o app só leu agora (a leitura tinha caído): o extrato já trouxe este gasto. O aviso fica como
     * Ignorar, aqui e no script, que também o recebe.
     */
    private fun linhaQueJaTrouxe(aviso: Gasto, linhas: Collection<Gasto> = gastos.values, usadas: Map<String, String> = repetidos): Gasto? = linhas.firstOrNull {
        it.importadoMs > aviso.ms && it.id !in usadas.values && PlanoExtrato.mesmoGasto(aviso, it)
    }

    /** A categoria que o app sabe pôr sozinho: a da compra, num estorno, ou a do lugar lembrado. */
    private fun categorizar(g: Gasto, compra: Gasto?): Gasto {
        if (compra != null) return aQueConta(compra).let { g.copy(segue = compra.id, categoria = it.categoria, reembolsoDe = it.reembolsoDe, origem = Origem.APP) }
        val lugar = memoria[chaveDe(g)]
        return if (g.categoria.isEmpty() && lugar != null && !lugar.sempre) g.copy(categoria = lugar.categoria, origem = Origem.APP) else g
    }

    /** A mesma regra do script (acharCompraDoEstorno): mesmo cartão, mesmo total, até 90 dias antes, a mais recente ainda sem estorno. */
    private fun compraDoEstorno(e: Gasto): Gasto? = gastos.values.filter { c ->
        c.especie == Especie.COMPRA && c.cartao == e.cartao && c.cartao.isNotEmpty() && c.total == e.centavos &&
            c.ms <= e.ms && e.ms - c.ms <= 90 * DIA_MS && gastos.values.none { it.segue == c.id }
    }.maxByOrNull { it.ms }

    /** O relógio serve para a vez continuar crescendo depois de reinstalar o app; o contador, para um relógio que volta. */
    private fun mudou(g: Gasto): Gasto = g.copy(enviada = false, vez = proximaVez())

    private fun proximaVez(): Long {
        ultimaVez = maxOf(ultimaVez + 1, relogio())
        return ultimaVez
    }

    // ---------- extrato em PDF ----------

    /** O que ele decidiu sobre esta linha do extrato: true entrou, false deixou de fora, null nunca viu. */
    fun marcaDoExtrato(id: String): Boolean? = if (id in gastos) true else doExtrato[id.take(TAMANHO_MARCA)]

    /** Os gastos que vieram de aviso (ou à mão), inclusive os que a lista já esqueceu, para comparar com o extrato. */
    internal fun avisosParaCasar(): List<Gasto> =
        (todos + esquecidos).filter { it.id !in repetidos }.filter { it.importadoMs == 0L && it.parcelas == 1 }

    /** Está no caderno com este código, na lista ou entre os que ela já esqueceu. */
    internal fun temGasto(id: String): Boolean = id in gastos || esquecidos.any { it.id == id }

    /** O que entrou por um extrato e não foi apagado, inclusive o que a lista já esqueceu. */
    internal fun importados(): List<Gasto> = (gastos.values + esquecidos).filter { it.importadoMs > 0 }

    /**
     * Põe no caderno as linhas que o Isaac deixou marcadas e anota as outras, para o próximo extrato não perguntar de novo.
     * Devolve quantas entraram. Passagem posta pelo app não vai ao script: não é gasto, e o cofrinho lá entra pela conferência.
     * A linha de um dia que não bate com o saldo não entra, marcada ou não, nem fica anotada: numa leitura certa ela é nova. A não ser que
     * ele tenha liberado o dia, depois de ver a diferença ([liberados], AAAA-MM-DD). [cobertura]: os dias do extrato, para a conta do Guardado.
     */
    fun importar(itens: List<ItemExtrato>, marcados: Set<String>, agoraMs: Long, liberados: Set<String> = emptySet(), cobertura: CoberturaExtrato? = null): Int {
        var entraram = 0
        val aceitos = itens.filter { it.fecha != false || Horas.dia(it.gasto.ms) in liberados }
        // O estorno procura a compra dele, que precisa ter entrado antes.
        aceitos.filter { it.gasto.id in marcados && it.situacao != SituacaoItem.JA_ENTROU && marcaDoExtrato(it.gasto.id) != true }
            .sortedWith(compareBy({ it.gasto.ms }, { it.gasto.especie == Especie.ESTORNO }))
            .forEach { i ->
                val g = escolhidaAntes(categorizar(i.gasto.copy(importadoMs = agoraMs), if (i.gasto.especie == Especie.ESTORNO) compraDoEstornoNoExtrato(i.gasto) else null))
                val scriptTem = ordens.remove(g.id) != null
                gastos[g.id] = if (g.categoria == Categorias.E_MEU && g.segue.isEmpty() && i.gasto.categoria.isNotEmpty() && !scriptTem) g else mudou(g)
                entraram++
            }
        // Devolver agora o que foi apagado somaria com o que acabou de entrar.
        if (entraram > 0) apagamentos.clear()
        aceitos.forEach { i ->
            val marca = i.gasto.id.take(TAMANHO_MARCA)
            doExtrato[marca] = doExtrato[marca] == true || i.gasto.id in gastos || i.situacao == SituacaoItem.JA_AVISADO || i.situacao == SituacaoItem.JA_ENTROU
        }
        if (cobertura != null) guardado = guardado.conferir(cobertura, itens.filter { it.gasto.cofrinho != Cofrinho.FORA }.map { Horas.dia(it.gasto.ms) }.toSet(), diasSemCofrinho(itens))
        return entraram
    }

    private fun escolhidaAntes(g: Gasto): Gasto {
        val (categoria, reembolsoDe, grupo) = escolhidas.remove(g.id.take(TAMANHO_MARCA)) ?: return g
        return g.copy(categoria = categoria, reembolsoDe = reembolsoDe, origem = if (grupo) Origem.APP else Origem.VOCE, grupo = grupo, segue = "")
    }

    /**
     * No extrato não há número de cartão: vale o mesmo valor no mesmo lugar, até 90 dias antes. Se mais de uma compra pode ser a dele, mesmo
     * que só com o nome parecido, pergunta.
     */
    private fun compraDoEstornoNoExtrato(e: Gasto): Gasto? = gastos.values.filter { c ->
        c.especie == Especie.COMPRA && c.id !in repetidos && c.parcelas == 1 && c.centavos == e.centavos && PlanoExtrato.nomesCombinam(c.quem, e.quem) &&
            Horas.dia(c.ms) <= Horas.dia(e.ms) && e.ms - c.ms <= 90 * DIA_MS && gastos.values.none { it.segue == c.id && it.id != e.id }
    }.singleOrNull()?.takeIf { temNome(e) && LeituraAviso.normalizar(it.quem) == LeituraAviso.normalizar(e.quem) }

    /**
     * Uma vez só, ao abrir a versão que trouxe a regra: a passagem e o estorno que o app tinha posto numa linha do extrato, e que hoje ele
     * não poria, voltam para os cards; e o cofrinho que esperava resposta, e que hoje ele reconhece, vira É meu. O que o Isaac escolheu não
     * muda. Devolve quantos mudaram.
     */
    fun reverRegras(): Int {
        if (regras >= REGRAS) return 0
        val antes = regras
        regras = REGRAS
        // Quem já passou pela 0.15.0 não vê de novo o que ela conferiu.
        return (if (antes < REGRAS_0150) devolverOQueHojeNaoPoria() else 0) + reconhecerCofrinhos()
    }

    private fun reconhecerCofrinhos(): Int {
        fun esperava(g: Gasto) = g.importadoMs > 0 && g.categoria.isEmpty() && g.especie == Especie.OUTRO && PlanoExtrato.ehCofrinhoSoPelaDescricao(g)
        // O script contava estas linhas como gasto ou entrada: ele precisa saber.
        fun meu(g: Gasto) = mudou(g.copy(categoria = Categorias.E_MEU, origem = Origem.APP))
        val meus = gastos.values.filter { esperava(it) }
        meus.forEach { gastos[it.id] = meu(it) }
        // A cópia de um apagamento ainda pode voltar pelo Desfazer.
        apagamentos.forEach { a -> a.gastos.replaceAll { if (esperava(it)) meu(it) else it } }
        return meus.size
    }

    private fun devolverOQueHojeNaoPoria(): Int {
        val voltam = gastos.values.filter { it.importadoMs > 0 && it.origem != Origem.VOCE && !it.grupo }.filter { g ->
            if (g.segue.isNotEmpty()) g.segue in gastos && compraDoEstornoNoExtrato(g)?.id != g.segue
            else g.categoria == Categorias.E_MEU && g.especie == Especie.OUTRO && g.cofrinho != Cofrinho.SIM && !PlanoExtrato.ehPassagem(g)
        }
        voltam.forEach { gastos[it.id] = mudou(it.copy(categoria = "", reembolsoDe = "", origem = Origem.NINGUEM, segue = "")) }
        return voltam.size
    }

    // ---------- apagar o histórico ----------

    /**
     * Tira da lista e dos totais o que veio do extrato, ou [tudo]. Fica uma cópia no próprio caderno para o Desfazer, e o script recebe
     * Ignorar para cada um. [avisos]: os que estão no celular, porque o script conta também os que o caderno nunca pegou.
     * Null se não havia nada.
     */
    fun apagar(tudo: Boolean, lugares: Boolean = false, avisos: List<Aviso> = emptyList(), agoraMs: Long): ResumoApagar? {
        if (tudo) trazer(avisos.filter { it.horaItauMs >= agoraMs - DIAS_NO_CELULAR * DIA_MS })
        val a = Apagamento(agoraMs, tudo)
        a.gastos += gastos.values.filter { tudo || it.importadoMs > 0 }
        a.saidos += esquecidos.filter { tudo || it.importadoMs > 0 }
        val temGuardado = tudo && guardado != EstadoGuardado()
        if (a.quantos == 0 && !temGuardado) return null
        a.guardado = guardado
        guardado = if (tudo) EstadoGuardado() else guardado.semExtrato()
        a.marcas += doExtrato
        doExtrato.clear()
        val saem = (a.gastos + a.saidos).map { it.id }.toSet()
        a.repetidos += repetidos.filter { (aviso, linha) -> aviso in saem || linha in saem }
        a.gastos.forEach { gastos.remove(it.id) }
        esquecidos.removeAll(a.saidos)
        (a.gastos + a.saidos).filter { it.foiAoScript }.forEach { ordens[it.id] = ordemDeIgnorar(it, proximaVez()) }
        a.gastos.filter { !it.semAviso }.forEach { naoVoltam[it.id.take(TAMANHO_CODIGO)] = it.ms }
        a.repetidos.keys.forEach { aviso -> 
            repetidos.remove(aviso)
            mudarOndeEstiver(aviso) { voltaAContar(it) }
            seguirCompra(aviso)
        }
        if (tudo) escolhidas.clear()
        if (!tudo) (a.gastos + a.saidos).filter { it.eleEscolheu && it.temCodigo }.forEach { escolhidas[it.id.take(TAMANHO_MARCA)] = Escolhida(it.categoria, it.reembolsoDe, it.grupo) }
        if (lugares) { a.lugares += memoria.values; memoria.clear() }
        apagamentos.add(a)
        val todosOsQueSaem = a.gastos + a.saidos
        return ResumoApagar(a.quantos, todosOsQueSaem.any { it.categoria == Categorias.SALARIO }, todosOsQueSaem.any { it.parcelas > 1 }, temGuardado)
    }

    /** Na lista, ou entre os que ela já esqueceu. */
    private fun mudarOndeEstiver(id: String, mudar: (Gasto) -> Gasto) {
        gastos[id]?.let { gastos[id] = mudar(it) }
        esquecidos.replaceAll { if (it.id == id) mudar(it) else it }
    }

    /** O aviso que estava Ignorado porque o extrato já trazia o gasto: sem a linha do extrato, ele é o gasto. */
    private fun voltaAContar(aviso: Gasto): Gasto {
        if (aviso.categoria != Categorias.IGNORAR || aviso.origem != Origem.APP) return aviso
        val limpo = aviso.copy(categoria = "", origem = Origem.NINGUEM, grupo = false)
        return mudou(categorizar(limpo, if (limpo.especie == Especie.ESTORNO) compraDoEstorno(limpo) else null))
    }

    /** O último apagamento, se ainda está no prazo. */
    fun podeDesfazer(agoraMs: Long): PodeDesfazer? = apagamentos.lastOrNull()?.takeIf { agoraMs < it.ateMs }?.let { PodeDesfazer(it.quantos, it.tudo, it.ateMs) }

    /** Devolve o que o último apagamento tirou, sem mexer no que chegou depois. O script recebe tudo de novo. Quantos voltaram. */
    fun desfazerApagar(agoraMs: Long): Int {
        if (podeDesfazer(agoraMs) == null) return 0
        val a = apagamentos.removeAt(apagamentos.lastIndex)
        fun volta(g: Gasto): Gasto {
            ordens.remove(g.id)
            naoVoltam.remove(g.id.take(TAMANHO_CODIGO))
            escolhidas.remove(g.id.take(TAMANHO_MARCA))
            return if (g.foiAoScript) mudou(g) else g
        }
        a.gastos.forEach { if (it.id !in gastos) gastos[it.id] = volta(it) }
        esquecidos += a.saidos.map { volta(it) }
        a.marcas.forEach { (marca, entrou) -> doExtrato[marca] = entrou || doExtrato[marca] == true }
        a.repetidos.forEach { (aviso, linha) ->
            if (aviso !in gastos && esquecidos.none { it.id == aviso }) return@forEach
            repetidos[aviso] = linha
            mudarOndeEstiver(aviso) { if (it.categoria == Categorias.IGNORAR) it else mudou(it.copy(categoria = Categorias.IGNORAR, reembolsoDe = "", origem = Origem.APP, segue = "", grupo = false)) }
            seguirCompra(aviso)
        }
        // A compra pode ter mudado de categoria enquanto o estorno dela estava apagado.
        a.gastos.map { it.segue }.filter { it.isNotEmpty() }.distinct().forEach { seguirCompra(it) }
        if (ordens.isEmpty()) ordemMs = 0
        a.lugares.forEach { memoria.putIfAbsent(it.chave, it) }
        guardado = guardado.devolver(a.guardado)
        // A cópia pode ser de antes de uma regra ficar mais exigente.
        devolverOQueHojeNaoPoria()
        return a.quantos
    }

    /** Tira já a cópia do Desfazer. As ordens que o script ainda não confirmou continuam. */
    fun apagarDeVez() = apagamentos.clear()

    /** Este aviso foi apagado: não aparece mais no app. */
    fun foiApagado(idAviso: String): Boolean = idAviso.take(TAMANHO_CODIGO) in naoVoltam

    /** O começo do código dos avisos apagados que já não voltam: o texto deles também pode sair do celular. */
    fun apagadosDeVez(): Set<String> =
        naoVoltam.keys - apagamentos.flatMap { a -> a.gastos.map { it.id.take(TAMANHO_CODIGO) } }.toSet()

    // ---------- escolhas ----------

    /**
     * O Isaac pôs a categoria num gasto só: na notificação, ou num card de um gasto. Compra no cartão ensina o lugar aos próximos (só com
     * categoria de saída); os antigos do mesmo lugar esperam no card deles. Null se o gasto não existe mais ou a categoria não serve.
     * [disse]: se entrou ou saiu, quando o aviso não conta e ele disse.
     */
    fun escolher(id: String, categoria: String, reembolsoDe: String = "", disse: ResumoAviso.Sinal = ResumoAviso.Sinal.NENHUM): Mudanca? =
        aplicar(gastos[id]?.takeIf { it.id !in repetidos }?.copy(disse = disse) ?: return null, categoria, reembolsoDe, ensina = aprendeCom(id, categoria))

    /**
     * O Isaac pôs a categoria num card: vale para os [ids] que o card mostrava, e só para eles. Null, sem mudar nada, se algum deles já não
     * espera (foi respondido na notificação) ou se a categoria não serve: a tela desenha o card de novo. Salário e Reembolso são sempre
     * de um gasto só: a mesma empresa paga o salário e o 13º, e cada reembolso desconta de um gasto.
     */
    fun escolherCard(ids: List<String>, categoria: String, reembolsoDe: String = "", disse: ResumoAviso.Sinal = ResumoAviso.Sinal.NENHUM): Mudanca? {
        val dele = ids.distinct().map { id -> gastos[id]?.takeIf { it.categoria.isEmpty() } ?: return null }
        if (dele.isEmpty()) return null
        if (dele.size == 1) return escolher(dele[0].id, categoria, reembolsoDe, disse)
        if (categoria == Categorias.SALARIO || categoria == Categorias.REEMBOLSO || dele.map { chaveDoCard(it) }.distinct().size > 1) return null
        return aplicar(dele[0].copy(disse = disse), categoria, "", ensina = aprendeCom(dele[0].id, categoria), junto = dele.drop(1))
    }

    private fun aprendeCom(id: String, categoria: String): Boolean = gastos[id].let { g ->
        g != null && g.especie == Especie.COMPRA && categoria in Categorias.SAIDA && memoria[chaveDe(g)]?.sempre != true
    }

    /** Correção de um gasto que já tinha categoria, com o alcance que o Isaac escolheu. */
    fun corrigir(
        id: String, categoria: String, reembolsoDe: String, alcance: Alcance, disse: ResumoAviso.Sinal = ResumoAviso.Sinal.NENHUM,
    ): Mudanca? {
        val g = gastos[id]?.takeIf { it.id !in repetidos } ?: return null
        val ate = if (podeLembrar(g, categoria)) alcance else Alcance.SO_ESTE
        val outros = if (ate == Alcance.PROXIMOS) osQueACorrecaoLeva(g) else emptyList()
        return aplicar(g.copy(disse = disse), categoria, reembolsoDe, ensina = ate == Alcance.PROXIMOS, pergunta = ate == Alcance.SEMPRE_PERGUNTAR, outros = outros)
    }

    /** Os outros que "este e os próximos" muda. O aviso que o extrato já trazia fica de fora: com categoria, ele contaria em dobro. */
    fun osQueACorrecaoLeva(g: Gasto): List<Gasto> = chaveDe(g).let { chave ->
        if (chave.isEmpty()) emptyList()
        else gastos.values.filter { o -> o.id != g.id && !o.manual && o.id !in repetidos && o.origem != Origem.VOCE && chaveDe(o) == chave }
    }

    /**
     * Só compra e Pix com nome são lembrados, e nunca como Salário ou Reembolso. Nos outros avisos o nome é o título
     * ("Débito automático"), igual para contas diferentes.
     */
    fun podeLembrar(g: Gasto, categoria: String): Boolean =
        chaveDe(g).isNotEmpty() && g.especie in LEMBRAVEIS && categoria != Categorias.SALARIO && categoria != Categorias.REEMBOLSO

    /**
     * [junto]: os que foram no mesmo card. [outros]: os do lugar que uma correção arruma; a origem deles não muda, para o que ele já
     * tinha escolhido em grupo voltar igual se o extrato for apagado e importado de novo.
     */
    private fun aplicar(
        g: Gasto, categoria: String, reembolsoDe: String, ensina: Boolean = false, pergunta: Boolean = false, junto: List<Gasto> = emptyList(), outros: List<Gasto> = emptyList(),
    ): Mudanca? {
        if (categoria !in Categorias.TODAS || !(junto + g).all { combina(it, categoria) }) return null
        if ((categoria == Categorias.REEMBOLSO) != (reembolsoDe in Categorias.SAIDA)) return null
        val chave = chaveDe(g)
        val antes = LinkedHashMap<String, Gasto>()
        val lugarAntes = memoria[chave]
        fun por(x: Gasto, origem: Origem, grupo: Boolean) {
            antes[x.id] = gastos.getValue(x.id)
            gastos[x.id] = mudou(x.copy(categoria = categoria, reembolsoDe = reembolsoDe, origem = origem, segue = "", grupo = grupo))
        }
        if (junto.isEmpty()) por(g, Origem.VOCE, false) else (listOf(g) + junto.map { it.copy(disse = g.disse) }).forEach { por(it, Origem.APP, true) }
        outros.forEach { por(it, Origem.APP, it.grupo) }
        if (chave.isNotEmpty() && pergunta) memoria[chave] = Lugar(chave, g.quem, "", sempre = true)
        if (chave.isNotEmpty() && ensina) memoria[chave] = Lugar(chave, g.quem, categoria, sempre = false)
        antes.keys.toList().forEach { seguirCompra(it, antes) }
        return mudanca(antes, chave, lugarAntes, junto.size + outros.size)
    }

    /** Dinheiro que saiu não é Salário nem Reembolso, e o que entrou não é Mercado. Estorno desconta de um gasto. */
    private fun combina(g: Gasto, categoria: String): Boolean = when {
        categoria in Categorias.SISTEMA || g.sinal == ResumoAviso.Sinal.NENHUM -> true
        else -> (categoria in Categorias.ENTRADA) == g.pedeEntrada
    }

    private fun mudanca(antes: Map<String, Gasto>, chave: String, lugarAntes: Lugar?, juntos: Int) =
        Mudanca(antes, antes.keys.associateWith { gastos.getValue(it) }, chave, lugarAntes, memoria[chave], juntos,
            gastos.values.filter { chave.isNotEmpty() && chaveDe(it) == chave }.map { it.id }.toSet())

    /** O estorno acompanha a compra, e a categoria dele também é mandada: o script nem sempre liga os dois. */
    private fun seguirCompra(idCompra: String, antes: MutableMap<String, Gasto> = HashMap()) {
        val compra = aQueConta(gastos[idCompra] ?: return)
        val dela = repetidos.filterValues { it == idCompra }.keys + idCompra
        gastos.values.filter { it.segue in dela }.forEach {
            antes.putIfAbsent(it.id, it)
            gastos[it.id] = mudou(it.copy(categoria = compra.categoria, reembolsoDe = compra.reembolsoDe, origem = Origem.APP))
        }
    }

    /** O aviso repetido não conta: quem vale é a linha do extrato que o trouxe, e é da categoria dela que o estorno desconta. */
    private fun aQueConta(compra: Gasto): Gasto = repetidos[compra.id]?.let { gastos[it] } ?: compra

    /** O extrato já trouxe este gasto: o aviso não conta, e só [contarTambem] o tira daí. */
    fun ehRepetido(id: String): Boolean = id in repetidos

    /** O app se enganou, e são dois gastos: o aviso passa a contar, e pergunta a categoria se o lugar não é conhecido. */
    fun contarTambem(id: String): Mudanca? {
        val g = gastos[id] ?: return null
        repetidos.remove(id) ?: return null
        val antes = linkedMapOf(id to g)
        gastos[id] = voltaAContar(g)
        seguirCompra(id, antes)
        return mudanca(antes, "", null, 0)
    }

    /** Volta para os cards, sem categoria. A memória do lugar fica: a próxima escolha a corrige. */
    fun devolver(id: String): Mudanca? {
        val g = gastos[id] ?: return null
        if (g.categoria.isEmpty() || g.manual || id in repetidos) return null
        val antes = linkedMapOf(id to g)
        gastos[id] = mudou(g.copy(categoria = "", reembolsoDe = "", origem = Origem.NINGUEM, segue = "", disse = ResumoAviso.Sinal.NENHUM, grupo = false))
        seguirCompra(id, antes)
        val chave = chaveDe(g)
        return mudanca(antes, chave, memoria[chave], 0)
    }

    /**
     * Deixa como estava antes de [m] só o que ainda está como [m] deixou: uma correção feita depois, em outra tela, fica. O
     * script recebe de novo o que voltou. False se nada voltou.
     */
    fun desfazer(m: Mudanca): Boolean {
        fun conteudo(g: Gasto?) = g?.copy(enviada = true, vez = 0)
        val voltam = m.gastos.values.filter { antes -> antes.id in gastos && conteudo(gastos[antes.id]) == conteudo(m.depois[antes.id]) }
        if (voltam.isEmpty()) return false
        voltam.forEach { gastos[it.id] = mudou(it) }
        // O estorno que chegou depois da escolha acompanha a compra de volta.
        voltam.forEach { seguirCompra(it.id) }
        if (m.chave.isNotEmpty() && m.lugar != m.lugarDepois && memoria[m.chave] == m.lugarDepois) {
            if (m.lugar == null) memoria.remove(m.chave) else memoria[m.chave] = m.lugar
            // O que chegou nesse meio-tempo e entrou pela memória desfeita também volta, e o estorno vai com a compra.
            gastos.values.filter { chaveDe(it) == m.chave && it.id !in m.doLugar && it.origem == Origem.APP && !it.grupo && it.id !in repetidos }.forEach {
                gastos[it.id] = mudou(categorizar(it.copy(categoria = "", origem = Origem.NINGUEM), null))
                seguirCompra(it.id)
            }
        }
        return true
    }

    /** As duas categorias mais prováveis para os botões da notificação: a última daquela pessoa ou lugar, depois as mais usadas. */
    fun palpites(g: Gasto): List<String> {
        val opcoes = if (g.pedeEntrada) listOf(Categorias.OUTRAS_ENTRADAS, Categorias.SALARIO) else Categorias.SAIDA
        val chave = chaveDe(g)
        val ultima = todos.firstOrNull { it.id != g.id && it.eleEscolheu && chaveDe(it) == chave && chave.isNotEmpty() && it.categoria in opcoes }
        val usos = gastos.values.groupingBy { it.categoria }.eachCount()
        // sortedByDescending mantém a ordem dos botões quando há empate.
        return (listOfNotNull(ultima?.categoria) + opcoes.sortedByDescending { usos[it] ?: 0 }).distinct().take(2)
    }

    // ---------- perguntas e lembrete ----------

    /**
     * Um lembrete por dia, à noite, só se sobrou gasto de aviso sem categoria. Devolve quantos sobraram e anota o dia; 0 quando não é
     * hora, já lembrou hoje ou não sobrou nada.
     */
    fun lembrar(agoraMs: Long): Int {
        val hoje = Horas.dia(agoraMs)
        val sobraram = esperandoDeAviso
        if (sobraram == 0 || ultimoLembrete == hoje || Horas.minutoDoDia(agoraMs) < MINUTO_DO_LEMBRETE) return 0
        ultimoLembrete = hoje
        return sobraram
    }

    /**
     * Quanto foi para cada categoria de saída desde [desdeMs]. Estorno e reembolso descontam, e de uma compra parcelada entra uma
     * parcela só, como na tela Gastos (que põe cada parcela na fatura dela: é ela que vale para as contas).
     */
    fun totais(desdeMs: Long): Map<String, Long> {
        val soma = LinkedHashMap<String, Long>()
        gastos.values.filter { it.ms >= desdeMs }.forEach { g ->
            val (nome, valor) = when {
                g.categoria == Categorias.REEMBOLSO -> g.reembolsoDe to -g.centavos
                g.especie == Especie.ESTORNO -> g.categoria to -g.centavos
                else -> g.categoria to g.total / g.parcelas
            }
            if (nome in Categorias.SAIDA) soma[nome] = (soma[nome] ?: 0L) + valor
        }
        return soma
    }

    /** Os gastos de uma categoria desde [desdeMs], do mais novo ao mais velho, com os reembolsos que descontam dela. */
    fun daCategoria(nome: String, desdeMs: Long): List<Gasto> =
        todos.filter { it.ms >= desdeMs && (it.categoria == nome || (it.categoria == Categorias.REEMBOLSO && it.reembolsoDe == nome)) }

    /**
     * Há escolha que os números do script podem ainda não ter: a que não foi mandada, ou a dos últimos minutos ([DEMORA_MS]). A hora
     * dos números não serve para saber: o script só a troca quando os totais mudam.
     */
    fun escolhaACaminho(agoraMs: Long): Boolean = apagandoNosTotais(agoraMs) || (gastos.values + esquecidos).any { !it.enviada || (it.vez > 0 && agoraMs - it.vez < DEMORA_MS) }

    /** Os números do script podem ainda contar o que foi apagado. */
    fun apagandoNosTotais(agoraMs: Long): Boolean = ordens.isNotEmpty() || (ordemMs > 0 && agoraMs - ordemMs < DEMORA_MS)

    // ---------- memória ----------

    fun esquecer(chave: String) { memoria.remove(chave) }

    // ---------- salário à mão ----------

    /** Só para quando o Itaú não avisou. [id]: 64 caracteres hexadecimais, como os dos avisos. */
    fun lancarSalario(id: String, centavos: Long, ms: Long): Boolean {
        if (centavos <= 0 || id in gastos) return false
        gastos[id] = Gasto(
            id, ms, Especie.OUTRO, ResumoAviso.Sinal.NENHUM, centavos, SALARIO_NO_APP, categoria = Categorias.SALARIO,
            origem = Origem.VOCE, manual = true,
        ).let { mudou(it) }
        return true
    }

    // ---------- guardado nos cofrinhos ----------

    /** Só o que veio do extrato conta: o Itaú não avisa o cofrinho. */
    fun guardado(agoraMs: Long): PainelGuardado = ContaGuardado.montar(guardado, importados(), Horas.dia(agoraMs))

    /** O total que ele viu no Itaú. A conta recomeça daqui. */
    fun digitarGuardado(centavos: Long, agoraMs: Long) { guardado = guardado.digitar(ValorGuardado(centavos, agoraMs)) }

    /** A linha recém-lida com a resposta que ele já deu para o mesmo nome. */
    internal fun lembrarCofrinho(g: Gasto): Gasto {
        if (g.cofrinho == Cofrinho.SIM) return g
        val sim = guardado.nomes[EstadoGuardado.chaveDoNome(g)] ?: return g
        return if (sim) g.copy(cofrinho = Cofrinho.SIM, categoria = Categorias.E_MEU, origem = Origem.APP) else g.copy(cofrinho = Cofrinho.NAO)
    }

    /**
     * Os dias em que falta no caderno uma linha deste extrato que pode ser do cofrinho. O que não está lá com o mesmo código pode ter sido lido de
     * outro jeito antes: vale uma linha do cofrinho que não seja deste extrato, com o mesmo dia, valor e sentido, uma para cada.
     */
    private fun diasSemCofrinho(itens: List<ItemExtrato>): Set<String> {
        fun chave(g: Gasto) = Triple(Horas.dia(g.ms), g.centavos, g.sinal)
        val deste = itens.map { it.gasto.id }.toSet()
        val deOutro = importados().filter { it.cofrinho in PODEM_SER && it.id !in deste }.groupingBy { chave(it) }.eachCount()
        // O que chegou por aviso não é cofrinho: o Itaú não avisa.
        return itens.filter { it.gasto.cofrinho in PODEM_SER && it.situacao != SituacaoItem.JA_AVISADO && !temGasto(it.gasto.id) }.groupBy { chave(it.gasto) }
            .filter { (c, linhas) -> linhas.size > (deOutro[c] ?: 0) }.keys.map { it.first }.toSet()
    }

    /**
     * A linha ainda pode mudar a conta do Guardado: ele pode responder, responder de novo ([reverRespostas]) ou trocar a categoria. Sem o nome dela,
     * não teria como.
     */
    private fun esperaNoGuardado(g: Gasto): Boolean = guardado.valor?.let { Horas.dia(g.ms) >= it.dia } == true && g.importadoMs > 0 &&
        (ContaGuardado.podeSer(g) || (g.cofrinho == Cofrinho.SIM && g.categoria != Categorias.E_MEU) || EstadoGuardado.chaveDoNome(g) in guardado.nomes)

    /**
     * É de um cofrinho? Vale para [ids], que têm o mesmo nome, e para as próximas linhas com ele. Sim também põe em É meu, e sai dos gastos. Null se
     * a pergunta já não está de pé.
     */
    fun responderNome(ids: List<String>, ehCofrinho: Boolean): RespostaGuardado? {
        val dele = ids.map { id -> gastos[id]?.takeIf { ContaGuardado.podeSer(it) } ?: return null }
        if (dele.isEmpty()) return null
        return responder(guardado.copy(nomes = guardado.nomes + (EstadoGuardado.chaveDoNome(dele[0]) to ehCofrinho))) {
            dele.forEach { g ->
                gastos[g.id] = when {
                    !ehCofrinho -> g.copy(cofrinho = Cofrinho.NAO)
                    g.categoria == Categorias.E_MEU -> g.copy(cofrinho = Cofrinho.SIM)
                    // Como a escolha num card de vários: foi ele, e [reverRespostas] sabe que veio daqui.
                    else -> mudou(g.copy(cofrinho = Cofrinho.SIM, categoria = Categorias.E_MEU, reembolsoDe = "", origem = Origem.APP, segue = "", grupo = true))
                }
            }
        }
    }

    /** O movimento já estava no valor que ele digitou? Null se a linha não existe mais. */
    fun responderData(id: String, jaEstava: Boolean): RespostaGuardado? =
        if (guardado.valor == null || importados().none { it.id == id }) null
        else responder(guardado.copy(datas = guardado.datas + (id.take(TAMANHO_MARCA) to jaEstava))) {}

    private fun responder(novo: EstadoGuardado, mudar: () -> Unit): RespostaGuardado {
        val antes = LinkedHashMap(gastos)
        val estado = guardado
        guardado = novo
        mudar()
        val mudaram = antes.filter { (id, g) -> gastos[id] != g }
        return RespostaGuardado(mudaram, mudaram.mapValues { gastos.getValue(it.key) }, estado, novo)
    }

    /** Nada mudou depois da resposta, nem entrou outra linha que a seguiu. */
    fun podeDesfazerResposta(r: RespostaGuardado): Boolean {
        val nomes = (r.estadoDepois.nomes.entries - r.antes.nomes.entries).map { it.key }
        return guardado == r.estadoDepois && r.depois.all { (id, g) -> gastos[id]?.copy(enviada = g.enviada) == g } &&
            gastos.values.none { it.importadoMs > 0 && it.id !in r.depois && it.cofrinho in SO_RESPONDIDOS && EstadoGuardado.chaveDoNome(it) in nomes }
    }

    /** False se já não dá ([podeDesfazerResposta]): aí nada volta. */
    fun desfazerResposta(r: RespostaGuardado): Boolean {
        if (!podeDesfazerResposta(r)) return false
        guardado = r.antes
        r.gastos.forEach { (id, g) -> gastos[id] = if (g.categoria == r.depois.getValue(id).categoria) g.copy(enviada = gastos.getValue(id).enviada) else mudou(g) }
        return true
    }

    /**
     * Esquece as respostas: o app volta a perguntar o que ainda muda a conta. O É meu que veio de um "é de cofrinho" sai junto; o que ele pôs à
     * mão, ou que o app põe em toda aplicação e resgate, fica.
     */
    fun reverRespostas() {
        val nomes = guardado.nomes.keys
        val v = guardado.valor
        guardado = guardado.copy(nomes = emptyMap(), datas = emptyMap())
        gastos.values.filter { it.importadoMs > 0 && it.cofrinho in SO_RESPONDIDOS && EstadoGuardado.chaveDoNome(it) in nomes }
            .filter { v != null && it.importadoMs > v.ms && Horas.dia(it.ms) >= v.dia }.forEach { g ->
            val tirar = g.cofrinho == Cofrinho.SIM && g.categoria == Categorias.E_MEU && g.origem == Origem.APP && !PlanoExtrato.ehPassagem(g)
            gastos[g.id] = if (tirar) mudou(g.copy(cofrinho = Cofrinho.TALVEZ, categoria = "", origem = Origem.NINGUEM, grupo = false)) else g.copy(cofrinho = Cofrinho.TALVEZ)
        }
    }

    // ---------- envio e limpeza ----------

    fun paraEnviar(maximo: Int): List<Gasto> =
        ((gastos.values + esquecidos).filter { !it.enviada } + ordens.values).sortedBy { it.ms }.take(maximo)

    /** Só marca o que não mudou desde que foi mandado: uma escolha feita durante o envio continua esperando. */
    fun marcarEnviadas(mandados: List<Gasto>) {
        mandados.forEach {
            if (gastos[it.id] == it) gastos[it.id] = it.copy(enviada = true)
            if (ordens[it.id]?.vez == it.vez) { ordens.remove(it.id); ordemMs = relogio() }
        }
        val saidos = mandados.toSet()
        esquecidos.replaceAll { if (!it.enviada && it in saidos) it.copy(enviada = true) else it }
        erro = ""
    }

    /**
     * Tira do celular o que passou de [DIAS_NO_CELULAR] dias; o que veio de um extrato conta do dia em que entrou. Uma escolha que
     * ainda não chegou ao script nunca some, nem a linha sobre a qual o Guardado pergunta, e o aviso repetido fica enquanto a linha do extrato estiver aqui. O prazo do Desfazer também vence aqui.
     */
    fun limpar(agoraMs: Long) {
        val corte = agoraMs - DIAS_NO_CELULAR * DIA_MS
        gastos.values.filter { maxOf(it.ms, it.importadoMs) < corte && it.enviada && repetidos[it.id] !in gastos && !esperaNoGuardado(it) }.forEach { g ->
            gastos.remove(g.id)
            esquecidos.add(g.copy(quem = "", cartao = "", segue = ""))
        }
        repetidos.keys.retainAll(gastos.keys + esquecidos.map { it.id })
        apagamentos.removeAll { agoraMs >= it.ateMs }
        if (paraDepois.isNotEmpty()) paraDepois.retainAll(pendentes.map { chaveDoCard(it) }.toSet())
        naoVoltam.values.removeAll { it < corte }
    }

    // ---------- arquivo ----------

    fun paraTexto(): String = buildString {
        fun linha(vararg campos: Any) = appendLine(campos.joinToString("\t"))
        fun lugar(nome: String, l: Lugar) = linha(nome, b64(l.chave), b64(l.nome), b64(l.categoria), l.sempre)
        fun gasto(nome: String, g: Gasto) = linha(
            nome, g.id, g.ms, g.especie, g.sinal, g.centavos, b64(g.quem), g.parcelas, g.total, b64(g.cartao),
            b64(g.categoria), b64(g.reembolsoDe), g.origem, g.enviada, g.segue, g.manual, g.disse, g.vez, g.importadoMs, g.grupo,
            // A coluna do cofrinho só existe em quem pode ser dele.
            *(if (g.cofrinho == Cofrinho.FORA) emptyArray() else arrayOf<Any>(g.cofrinho)),
        )
        fun guardado(prefixo: String, e: EstadoGuardado) {
            e.valor?.let { linha(prefixo + "guardado", it.centavos, it.ms) }
            e.dias.forEach { (dia, como) -> linha(prefixo + "guardado-dia", dia, como) }
            e.fora.forEach { linha(prefixo + "guardado-fora", it) }
            e.datas.forEach { (marca, jaEstava) -> linha(prefixo + "guardado-data", marca, jaEstava) }
            e.nomes.forEach { (nome, sim) -> linha(prefixo + "guardado-nome", b64(nome), sim) }
            if (e.naoLidas || e.semConferencia) linha(prefixo + "guardado-leitura", e.naoLidas, e.semConferencia)
        }
        fun saido(prefixo: String, g: Gasto) =
            if (g.temCodigo) gasto(prefixo + "saido", g) else linha(prefixo + "esquecido", g.ms, g.especie, g.sinal, g.centavos)
        linha("livro", 1)
        linha("inicio", inicioMs)
        linha("regras", regras)
        if (ultimaVez > 0) linha("vez", ultimaVez)
        if (ultimoLembrete.isNotEmpty()) linha("lembrete", ultimoLembrete)
        if (erro.isNotEmpty()) linha("erro", erro)
        memoria.values.forEach { lugar("lugar", it) }
        doExtrato.forEach { (marca, entrou) -> linha("extrato", marca, entrou) }
        repetidos.forEach { (aviso, linha) -> linha("repetido", aviso, linha) }
        esquecidos.forEach { saido("", it) }
        gastos.values.forEach { gasto("gasto", it) }
        if (ordemMs > 0) linha("ordem-ms", ordemMs)
        ordens.values.forEach { gasto("ordem", it) }
        naoVoltam.forEach { (id, ms) -> linha("nao-volta", id, ms) }
        escolhidas.forEach { (marca, e) -> linha("escolhida", marca, b64(e.categoria), b64(e.reembolsoDe), e.grupo) }
        paraDepois.forEach { linha("depois", b64(it)) }
        guardado("", guardado)
        // Cada "apagamento" abre uma cópia; as linhas "ap-" seguintes são dela.
        apagamentos.forEach { a ->
            linha("apagamento", a.emMs, a.tudo)
            a.gastos.forEach { gasto("ap-gasto", it) }
            a.saidos.forEach { saido("ap-", it) }
            a.marcas.forEach { (marca, entrou) -> linha("ap-extrato", marca, entrou) }
            a.repetidos.forEach { (aviso, linha) -> linha("ap-repetido", aviso, linha) }
            a.lugares.forEach { lugar("ap-lugar", it) }
            guardado("ap-", a.guardado)
        }
    }

    companion object {
        const val DIAS_NO_CELULAR = 60L
        const val DIAS_PARA_DESFAZER = 7L
        /** 20h30. */
        const val MINUTO_DO_LEMBRETE = 20 * 60 + 30
        /** Um aviso mais velho que isto não vira pergunta na barra: fica para os cards e o lembrete da noite. */
        const val VALE_PERGUNTAR_MS = 6 * 3_600_000L
        /** O script aplica as escolhas a cada 5 minutos; o dobro cobre a que chegou logo depois de uma passada. */
        const val DEMORA_MS = 10 * 60_000L
        /** Sobe quando uma regra automática fica mais exigente, ou reconhece mais. 2: fatura e estorno do extrato (0.15.0). 3: cofrinho só na descrição (0.15.1). */
        private const val REGRAS = 3
        private const val REGRAS_0150 = 2
        const val SALARIO_NO_APP = "Salário lançado no app"
        private const val DIA_MS = 86_400_000L
        private const val TAMANHO_QUEM = 60
        /** 16 letras do código bastam para não confundir duas linhas, e o arquivo fica pequeno. */
        internal const val TAMANHO_MARCA = 16
        /** O script também compara só os 32 primeiros. */
        private const val TAMANHO_CODIGO = 32
        private val PODEM_SER = setOf(Cofrinho.SIM, Cofrinho.TALVEZ)
        private val SO_RESPONDIDOS = setOf(Cofrinho.SIM, Cofrinho.NAO)
        private val LEMBRAVEIS = setOf(Especie.COMPRA, Especie.PIX_ENVIADO, Especie.PIX_RECEBIDO)

        /**
         * A chave da memória. Cartão, Pix enviado e Pix recebido são separados: quem recebe o aluguel pode também ser quem
         * divide a conta. Vazia (sem memória) quando o aviso não diz com quem foi.
         */
        fun chaveDe(g: Gasto): String = if (temNome(g)) g.especie.name.lowercase() + ":" + LeituraAviso.normalizar(g.quem) else ""

        /** "****" é um telefone ou documento escondido: pessoas diferentes ficam iguais. "99" é nome de verdade. */
        private fun temNome(g: Gasto): Boolean = g.quem.any { it.isLetter() } || (g.quem.any { it.isDigit() } && '*' !in g.quem)

        /** Compra e Pix com nome vão num card só; nos outros o nome é o tipo do lançamento, igual para contas diferentes. */
        private fun chaveDoCard(g: Gasto): String = chaveDe(g).takeIf { it.isNotEmpty() && g.especie in LEMBRAVEIS } ?: g.id

        private fun esquecido(n: Int, ms: Long, especie: Especie, sinal: ResumoAviso.Sinal, centavos: Long) =
            Gasto("esquecido$n", ms, especie, sinal, centavos, quem = "")

        private fun b64(s: String): String = Base64.getEncoder().encodeToString(s.toByteArray(Charsets.UTF_8))
        private fun de64(s: String): String = String(Base64.getDecoder().decode(s), Charsets.UTF_8)

        private fun lerGasto(c: List<String>) = Gasto(
            c[1], c[2].toLong(), Especie.valueOf(c[3]), ResumoAviso.Sinal.valueOf(c[4]), c[5].toLong(), de64(c[6]), c[7].toInt(),
            c[8].toLong(), de64(c[9]), de64(c[10]), de64(c[11]), Origem.valueOf(c[12]), c[13].toBooleanStrict(), c[14], c[15].toBooleanStrict(),
            ResumoAviso.Sinal.valueOf(c[16]), c[17].toLong(), c.getOrNull(18)?.toLong() ?: 0L, c.getOrNull(19) == "true",
            c.getOrNull(20)?.let { Cofrinho.valueOf(it) } ?: Cofrinho.FORA,
        )
        private fun lerLugar(c: List<String>) = Lugar(de64(c[1]), de64(c[2]), de64(c[3]), c[4].toBooleanStrict())
        private fun lerEsquecido(n: Int, c: List<String>) =
            esquecido(n, c[1].toLong(), Especie.valueOf(c[2]), ResumoAviso.Sinal.valueOf(c[3]), c[4].toLong())

        private fun lerGuardado(e: EstadoGuardado, nome: String, c: List<String>): EstadoGuardado = when (nome) {
            "guardado" -> e.copy(valor = ValorGuardado(c[1].toLong(), c[2].toLong()))
            "guardado-dia" -> e.copy(dias = e.dias + (c[1] to DiaDoExtrato.valueOf(c[2])))
            "guardado-fora" -> e.copy(fora = e.fora + c[1])
            "guardado-data" -> e.copy(datas = e.datas + (c[1] to c[2].toBooleanStrict()))
            "guardado-nome" -> e.copy(nomes = e.nomes + (de64(c[1]) to c[2].toBooleanStrict()))
            "guardado-leitura" -> e.copy(naoLidas = c[1].toBooleanStrict(), semConferencia = c[2].toBooleanStrict())
            else -> e
        }

        /** Uma linha estragada é ignorada sozinha; o resto do caderno continua valendo. */
        fun deTexto(texto: String): LivroCategorias = LivroCategorias().apply {
            // O caderno de antes da 0.15.0 não diz que regras seguiu.
            if (texto.isNotEmpty()) regras = 1
            texto.lineSequence().forEach { linha -> runCatching { ler(linha.split('\t')) } }
        }

        private fun LivroCategorias.ler(c: List<String>) {
            when (c[0]) {
                "inicio" -> inicioMs = c[1].toLong()
                "vez" -> ultimaVez = c[1].toLong()
                "lembrete" -> ultimoLembrete = c[1]
                "erro" -> anotarErro(c[1])
                "lugar" -> lerLugar(c).let { memoria[it.chave] = it }
                "extrato" -> doExtrato[c[1]] = c[2].toBooleanStrict()
                "repetido" -> repetidos[c[1]] = c[2]
                "esquecido" -> esquecidos.add(lerEsquecido(esquecidos.size, c))
                "saido" -> esquecidos.add(lerGasto(c))
                "gasto" -> lerGasto(c).let { gastos[it.id] = it }
                "ordem-ms" -> ordemMs = c[1].toLong()
                "ordem" -> lerGasto(c).let { ordens[it.id] = it }
                "nao-volta" -> naoVoltam[c[1]] = c[2].toLong()
                "escolhida" -> escolhidas[c[1]] = Escolhida(de64(c[2]), de64(c[3]), c.getOrNull(4) == "true")
                "depois" -> paraDepois.add(de64(c[1]))
                "regras" -> regras = c[1].toInt()
                "apagamento" -> apagamentos.add(Apagamento(c[1].toLong(), c[2].toBooleanStrict()))
                "ap-gasto" -> apagamentos.last().gastos.add(lerGasto(c))
                "ap-saido" -> apagamentos.last().saidos.add(lerGasto(c))
                "ap-esquecido" -> apagamentos.last().saidos.let { it.add(lerEsquecido(it.size, c)) }
                "ap-extrato" -> apagamentos.last().marcas[c[1]] = c[2].toBooleanStrict()
                "ap-repetido" -> apagamentos.last().repetidos[c[1]] = c[2]
                "ap-lugar" -> apagamentos.last().lugares.add(lerLugar(c))
                else -> if (c[0].startsWith("ap-guardado")) apagamentos.last().let { it.guardado = lerGuardado(it.guardado, c[0].removePrefix("ap-"), c) } else guardado = lerGuardado(guardado, c[0], c)
            }
        }
    }
}
