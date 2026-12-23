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
) {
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
)

/**
 * O caderno das categorias, só no celular: os movimentos dos últimos [DIAS_NO_CELULAR] dias (decisão do Isaac, 22/12/2026)
 * e a memória dos lugares. Regras aprovadas por ele:
 * - compra no cartão num lugar conhecido entra sozinha; num lugar novo, pergunta;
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
    /** Avisos que já saíram do celular, só com dia, valor e tipo (sem nome): um extrato antigo não pode contá-los de novo. */
    private val esquecidos = ArrayList<Gasto>()
    /** Aviso lido depois que o extrato já tinha trazido o gasto: código do aviso e o da linha do extrato. */
    private val repetidos = LinkedHashMap<String, String>()
    private var ultimaVez = 0L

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

    fun anotarErro(codigo: String) { erro = codigo.lowercase().replace(Regex("[^a-z0-9_]"), "_").take(40) }

    /**
     * O início só anda para trás: a planilha pode ter começado antes deste app. Depois de um extrato ele não anda mais, porque os
     * avisos antigos contariam de novo o que o extrato já trouxe.
     */
    fun comecarEm(ms: Long) { if (ms > 0 && (inicioMs == 0L || (ms < inicioMs && doExtrato.isEmpty()))) inicioMs = ms }

    /** Põe no caderno os avisos que ainda não estão nele. Devolve os gastos novos, na ordem em que aconteceram. */
    fun acompanhar(avisos: List<Aviso>, agoraMs: Long): List<Gasto> {
        val corte = maxOf(inicioMs, agoraMs - DIAS_NO_CELULAR * DIA_MS)
        return avisos.filter { it.id !in gastos && it.horaItauMs >= corte }.sortedBy { it.horaItauMs }
            // Um aviso esquisito fica fora sozinho; os outros entram.
            .mapNotNull { runCatching { registrar(it) }.getOrNull() }
    }

    private fun registrar(a: Aviso): Gasto? {
        val l = LeituraAviso.de(a.titulo, a.texto) ?: return null
        val lido = Gasto(a.id, a.horaItauMs, l.especie, l.sinal, l.centavos, l.quem.take(TAMANHO_QUEM), l.parcelas, l.total, l.cartao)
        val doExtrato = linhaQueJaTrouxe(lido)
        if (doExtrato != null) {
            repetidos[lido.id] = doExtrato.id
            gastos[lido.id] = mudou(lido.copy(categoria = Categorias.IGNORAR, origem = Origem.APP))
            return gastos[lido.id]
        }
        val g = categorizar(lido, if (l.especie == Especie.ESTORNO) compraDoEstorno(lido) else null)
        gastos[g.id] = if (g.categoria.isNotEmpty()) mudou(g) else g
        return gastos[g.id]
    }

    /**
     * O aviso de antes da importação que o app só leu agora (a leitura tinha caído): o extrato já trouxe este gasto. O aviso fica como
     * Ignorar, aqui e no script, que também o recebe.
     */
    private fun linhaQueJaTrouxe(aviso: Gasto): Gasto? = gastos.values.firstOrNull {
        it.importadoMs > aviso.ms && it.id !in repetidos.values && PlanoExtrato.mesmoGasto(aviso, it)
    }

    /** A categoria que o app sabe pôr sozinho: a da compra, num estorno, ou a do lugar lembrado. */
    private fun categorizar(g: Gasto, compra: Gasto?): Gasto {
        if (compra != null) return g.copy(segue = compra.id, categoria = compra.categoria, reembolsoDe = compra.reembolsoDe, origem = Origem.APP)
        val lugar = memoria[chaveDe(g)]
        return if (g.categoria.isEmpty() && lugar != null && !lugar.sempre) g.copy(categoria = lugar.categoria, origem = Origem.APP) else g
    }

    /** A mesma regra do script (acharCompraDoEstorno): mesmo cartão, mesmo total, até 90 dias antes, a mais recente ainda sem estorno. */
    private fun compraDoEstorno(e: Gasto): Gasto? = gastos.values.filter { c ->
        c.especie == Especie.COMPRA && c.cartao == e.cartao && c.cartao.isNotEmpty() && c.total == e.centavos &&
            c.ms <= e.ms && e.ms - c.ms <= 90 * DIA_MS && gastos.values.none { it.segue == c.id }
    }.maxByOrNull { it.ms }

    /** O relógio serve para a vez continuar crescendo depois de reinstalar o app; o contador, para um relógio que volta. */
    private fun mudou(g: Gasto): Gasto {
        ultimaVez = maxOf(ultimaVez + 1, relogio())
        return g.copy(enviada = false, vez = ultimaVez)
    }

    // ---------- extrato em PDF ----------

    /** O que ele decidiu sobre esta linha do extrato: true entrou, false deixou de fora, null nunca viu. */
    fun marcaDoExtrato(id: String): Boolean? = if (id in gastos) true else doExtrato[id.take(TAMANHO_MARCA)]

    /** Os gastos que vieram de aviso (ou à mão), inclusive os que a lista já esqueceu, para comparar com o extrato. */
    internal fun avisosParaCasar(): List<Gasto> =
        todos.filter { it.importadoMs == 0L && it.parcelas == 1 && it.id !in repetidos } + esquecidos

    /**
     * Põe no caderno as linhas que o Isaac deixou marcadas e anota as outras, para o próximo extrato não perguntar de novo.
     * Devolve quantas entraram. Passagem posta pelo app não vai ao script: não é gasto, e o cofrinho lá entra pela conferência.
     */
    fun importar(itens: List<ItemExtrato>, marcados: Set<String>, agoraMs: Long): Int {
        var entraram = 0
        // O estorno procura a compra dele, que precisa ter entrado antes.
        itens.filter { it.gasto.id in marcados && marcaDoExtrato(it.gasto.id) != true }
            .sortedWith(compareBy({ it.gasto.ms }, { it.gasto.especie == Especie.ESTORNO }))
            .forEach { i ->
                val g = categorizar(i.gasto.copy(importadoMs = agoraMs), if (i.gasto.especie == Especie.ESTORNO) compraDoEstornoNoExtrato(i.gasto) else null)
                gastos[g.id] = if (g.categoria == Categorias.E_MEU && g.segue.isEmpty() && i.gasto.categoria.isNotEmpty()) g else mudou(g)
                entraram++
            }
        itens.forEach { i ->
            val marca = i.gasto.id.take(TAMANHO_MARCA)
            doExtrato[marca] = doExtrato[marca] == true || i.gasto.id in gastos || i.situacao == SituacaoItem.JA_AVISADO
        }
        return entraram
    }

    /** No extrato não há número de cartão: vale o mesmo lugar e o mesmo valor, até 90 dias antes. */
    private fun compraDoEstornoNoExtrato(e: Gasto): Gasto? = gastos.values.filter { c ->
        c.especie == Especie.COMPRA && c.parcelas == 1 && c.centavos == e.centavos && PlanoExtrato.nomesCombinam(c.quem, e.quem) &&
            Horas.dia(c.ms) <= Horas.dia(e.ms) && e.ms - c.ms <= 90 * DIA_MS && gastos.values.none { it.segue == c.id }
    }.maxByOrNull { it.ms }

    // ---------- escolhas ----------

    /**
     * O Isaac pôs a categoria num card ou na notificação. Compra no cartão ensina o lugar (só com categoria de saída) e leva
     * junto os outros cards do mesmo lugar que esperavam. Null se o gasto não existe mais ou a categoria não serve.
     * [disse]: se entrou ou saiu, quando o aviso não conta e ele disse.
     */
    fun escolher(id: String, categoria: String, reembolsoDe: String = "", disse: ResumoAviso.Sinal = ResumoAviso.Sinal.NENHUM): Mudanca? {
        val g = gastos[id] ?: return null
        val aprende = g.especie == Especie.COMPRA && categoria in Categorias.SAIDA && memoria[chaveDe(g)]?.sempre != true
        return aplicar(g.copy(disse = disse), categoria, reembolsoDe, if (aprende) Alcance.PROXIMOS else Alcance.SO_ESTE, soVazios = true)
    }

    /** Correção de um gasto que já tinha categoria, com o alcance que o Isaac escolheu. */
    fun corrigir(
        id: String, categoria: String, reembolsoDe: String, alcance: Alcance, disse: ResumoAviso.Sinal = ResumoAviso.Sinal.NENHUM,
    ): Mudanca? {
        val g = gastos[id] ?: return null
        return aplicar(g.copy(disse = disse), categoria, reembolsoDe, if (podeLembrar(g, categoria)) alcance else Alcance.SO_ESTE, soVazios = false)
    }

    /**
     * Só compra e Pix com nome são lembrados, e nunca como Salário ou Reembolso. Nos outros avisos o nome é o título
     * ("Débito automático"), igual para contas diferentes.
     */
    fun podeLembrar(g: Gasto, categoria: String): Boolean =
        g.quem.isNotEmpty() && g.especie in LEMBRAVEIS && categoria != Categorias.SALARIO && categoria != Categorias.REEMBOLSO

    private fun aplicar(g: Gasto, categoria: String, reembolsoDe: String, alcance: Alcance, soVazios: Boolean): Mudanca? {
        if (categoria !in Categorias.TODAS || !combina(g, categoria)) return null
        if ((categoria == Categorias.REEMBOLSO) != (reembolsoDe in Categorias.SAIDA)) return null
        val chave = chaveDe(g)
        val antes = LinkedHashMap<String, Gasto>()
        val lugarAntes = memoria[chave]
        fun por(x: Gasto, origem: Origem) {
            antes[x.id] = gastos.getValue(x.id)
            gastos[x.id] = mudou(x.copy(categoria = categoria, reembolsoDe = reembolsoDe, origem = origem, segue = ""))
        }
        por(g, Origem.VOCE)
        var juntos = 0
        when (alcance) {
            Alcance.SO_ESTE -> Unit
            Alcance.SEMPRE_PERGUNTAR -> memoria[chave] = Lugar(chave, g.quem, "", sempre = true)
            Alcance.PROXIMOS -> if (chave.isNotEmpty()) {
                memoria[chave] = Lugar(chave, g.quem, categoria, sempre = false)
                gastos.values.filter { o ->
                    o.id != g.id && !o.manual && chaveDe(o) == chave && o.origem != Origem.VOCE && (o.categoria.isEmpty() || !soVazios)
                }.forEach { por(it, Origem.APP); juntos++ }
            }
        }
        antes.keys.toList().forEach { seguirCompra(it, antes) }
        return mudanca(antes, chave, lugarAntes, juntos)
    }

    /** Dinheiro que saiu não é Salário nem Reembolso, e o que entrou não é Mercado. Estorno desconta de um gasto. */
    private fun combina(g: Gasto, categoria: String): Boolean = when {
        categoria in Categorias.SISTEMA || g.sinal == ResumoAviso.Sinal.NENHUM -> true
        else -> (categoria in Categorias.ENTRADA) == g.pedeEntrada
    }

    private fun mudanca(antes: Map<String, Gasto>, chave: String, lugarAntes: Lugar?, juntos: Int) =
        Mudanca(antes, antes.keys.associateWith { gastos.getValue(it) }, chave, lugarAntes, memoria[chave], juntos)

    /** O estorno acompanha a compra, e a categoria dele também é mandada: o script nem sempre liga os dois. */
    private fun seguirCompra(idCompra: String, antes: MutableMap<String, Gasto>) {
        val compra = gastos[idCompra] ?: return
        gastos.values.filter { it.segue == idCompra }.forEach {
            antes.putIfAbsent(it.id, it)
            gastos[it.id] = mudou(it.copy(categoria = compra.categoria, reembolsoDe = compra.reembolsoDe, origem = Origem.APP))
        }
    }

    /** Volta para os cards, sem categoria. A memória do lugar fica: a próxima escolha a corrige. */
    fun devolver(id: String): Mudanca? {
        val g = gastos[id] ?: return null
        if (g.categoria.isEmpty() || g.manual) return null
        val antes = linkedMapOf(id to g)
        gastos[id] = mudou(g.copy(categoria = "", reembolsoDe = "", origem = Origem.NINGUEM, segue = "", disse = ResumoAviso.Sinal.NENHUM))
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
        voltam.forEach { gastos[it.id] = mudou(it) }
        if (m.chave.isNotEmpty() && m.lugar != m.lugarDepois && memoria[m.chave] == m.lugarDepois) {
            if (m.lugar == null) memoria.remove(m.chave) else memoria[m.chave] = m.lugar
        }
        return voltam.isNotEmpty()
    }

    /** As duas categorias mais prováveis para os botões da notificação: a última daquela pessoa ou lugar, depois as mais usadas. */
    fun palpites(g: Gasto): List<String> {
        val opcoes = if (g.pedeEntrada) listOf(Categorias.OUTRAS_ENTRADAS, Categorias.SALARIO) else Categorias.SAIDA
        val chave = chaveDe(g)
        val ultima = todos.firstOrNull { it.id != g.id && it.origem == Origem.VOCE && chaveDe(it) == chave && chave.isNotEmpty() && it.categoria in opcoes }
        val usos = gastos.values.groupingBy { it.categoria }.eachCount()
        // sortedByDescending mantém a ordem dos botões quando há empate.
        return (listOfNotNull(ultima?.categoria) + opcoes.sortedByDescending { usos[it] ?: 0 }).distinct().take(2)
    }

    // ---------- perguntas e lembrete ----------

    /**
     * Um lembrete por dia, à noite, só se sobrou gasto sem categoria. Devolve quantos sobraram e anota o dia; 0 quando não é
     * hora, já lembrou hoje ou não sobrou nada.
     */
    fun lembrar(agoraMs: Long): Int {
        val hoje = Horas.dia(agoraMs)
        val sobraram = pendentes.size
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
    fun escolhaACaminho(agoraMs: Long): Boolean = gastos.values.any { !it.enviada || (it.vez > 0 && agoraMs - it.vez < DEMORA_MS) }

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

    // ---------- envio e limpeza ----------

    fun paraEnviar(maximo: Int): List<Gasto> = gastos.values.filter { !it.enviada }.sortedBy { it.ms }.take(maximo)

    /** Só marca o que não mudou desde que foi mandado: uma escolha feita durante o envio continua esperando. */
    fun marcarEnviadas(mandados: List<Gasto>) {
        mandados.forEach { if (gastos[it.id] == it) gastos[it.id] = it.copy(enviada = true) }
        erro = ""
    }

    /**
     * Tira do celular o que passou de [DIAS_NO_CELULAR] dias; o que veio de um extrato conta do dia em que entrou. Uma escolha que
     * ainda não chegou ao script nunca some.
     */
    fun limpar(agoraMs: Long) {
        val corte = agoraMs - DIAS_NO_CELULAR * DIA_MS
        gastos.values.filter { maxOf(it.ms, it.importadoMs) < corte && it.enviada }.forEach { g ->
            gastos.remove(g.id)
            if (g.importadoMs == 0L && g.parcelas == 1 && g.id !in repetidos) esquecidos.add(esquecido(esquecidos.size, g.ms, g.especie, g.sinalCerto, g.centavos))
        }
        repetidos.keys.retainAll(gastos.keys)
    }

    // ---------- arquivo ----------

    fun paraTexto(): String = buildString {
        appendLine("livro\t1")
        appendLine("inicio\t$inicioMs")
        if (ultimaVez > 0) appendLine("vez\t$ultimaVez")
        if (ultimoLembrete.isNotEmpty()) appendLine("lembrete\t$ultimoLembrete")
        if (erro.isNotEmpty()) appendLine("erro\t$erro")
        memoria.values.forEach { appendLine(listOf("lugar", b64(it.chave), b64(it.nome), b64(it.categoria), it.sempre).joinToString("\t")) }
        doExtrato.forEach { (marca, entrou) -> appendLine("extrato\t$marca\t$entrou") }
        repetidos.forEach { (aviso, linha) -> appendLine("repetido\t$aviso\t$linha") }
        esquecidos.forEach { appendLine(listOf("esquecido", it.ms, it.especie, it.sinal, it.centavos).joinToString("\t")) }
        gastos.values.forEach { g ->
            appendLine(
                listOf(
                    "gasto", g.id, g.ms, g.especie, g.sinal, g.centavos, b64(g.quem), g.parcelas, g.total, b64(g.cartao),
                    b64(g.categoria), b64(g.reembolsoDe), g.origem, g.enviada, g.segue, g.manual, g.disse, g.vez, g.importadoMs,
                ).joinToString("\t"),
            )
        }
    }

    companion object {
        const val DIAS_NO_CELULAR = 60L
        /** 20h30. */
        const val MINUTO_DO_LEMBRETE = 20 * 60 + 30
        /** Um aviso mais velho que isto não vira pergunta na barra: fica para os cards e o lembrete da noite. */
        const val VALE_PERGUNTAR_MS = 6 * 3_600_000L
        /** O script aplica as escolhas a cada 5 minutos; o dobro cobre a que chegou logo depois de uma passada. */
        const val DEMORA_MS = 10 * 60_000L
        const val SALARIO_NO_APP = "Salário lançado no app"
        private const val DIA_MS = 86_400_000L
        private const val TAMANHO_QUEM = 60
        /** 16 letras do código bastam para não confundir duas linhas, e o arquivo fica pequeno. */
        private const val TAMANHO_MARCA = 16
        private val LEMBRAVEIS = setOf(Especie.COMPRA, Especie.PIX_ENVIADO, Especie.PIX_RECEBIDO)

        /**
         * A chave da memória. Cartão, Pix enviado e Pix recebido são separados: quem recebe o aluguel pode também ser quem
         * divide a conta. Vazia (sem memória) quando o aviso não diz com quem foi.
         */
        fun chaveDe(g: Gasto): String {
            val n = LeituraAviso.normalizar(g.quem)
            return if (n.isEmpty()) "" else g.especie.name.lowercase() + ":" + n
        }

        private fun esquecido(n: Int, ms: Long, especie: Especie, sinal: ResumoAviso.Sinal, centavos: Long) =
            Gasto("esquecido$n", ms, especie, sinal, centavos, quem = "")

        private fun b64(s: String): String = Base64.getEncoder().encodeToString(s.toByteArray(Charsets.UTF_8))
        private fun de64(s: String): String = String(Base64.getDecoder().decode(s), Charsets.UTF_8)

        /** Uma linha estragada é ignorada sozinha; o resto do caderno continua valendo. */
        fun deTexto(texto: String): LivroCategorias = LivroCategorias().apply {
            texto.lineSequence().forEach { linha ->
                val c = linha.split('\t')
                runCatching {
                    when (c[0]) {
                        "inicio" -> inicioMs = c[1].toLong()
                        "vez" -> ultimaVez = c[1].toLong()
                        "lembrete" -> ultimoLembrete = c[1]
                        "erro" -> anotarErro(c[1])
                        "lugar" -> Lugar(de64(c[1]), de64(c[2]), de64(c[3]), c[4].toBooleanStrict()).let { memoria[it.chave] = it }
                        "extrato" -> doExtrato[c[1]] = c[2].toBooleanStrict()
                        "repetido" -> repetidos[c[1]] = c[2]
                        "esquecido" -> esquecidos.add(
                            esquecido(esquecidos.size, c[1].toLong(), Especie.valueOf(c[2]), ResumoAviso.Sinal.valueOf(c[3]), c[4].toLong()),
                        )
                        "gasto" -> Gasto(
                            c[1], c[2].toLong(), Especie.valueOf(c[3]), ResumoAviso.Sinal.valueOf(c[4]), c[5].toLong(), de64(c[6]), c[7].toInt(),
                            c[8].toLong(), de64(c[9]), de64(c[10]), de64(c[11]), Origem.valueOf(c[12]), c[13].toBooleanStrict(), c[14], c[15].toBooleanStrict(),
                            ResumoAviso.Sinal.valueOf(c[16]), c[17].toLong(), c.getOrNull(18)?.toLong() ?: 0L,
                        ).let { gastos[it.id] = it }
                        else -> Unit
                    }
                }
            }
        }
    }
}
