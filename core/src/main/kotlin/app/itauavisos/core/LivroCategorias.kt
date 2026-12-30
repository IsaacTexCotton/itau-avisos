package app.itauavisos.core

import java.util.Base64

/** Os nomes de categoria. Os do sistema são iguais aos do script (Movimentos.js): é por eles que os dois se entendem. */
object Categorias {
    /** As de saída, na ordem dos botões. O script acrescenta à planilha as que faltarem. */
    val SAIDA = listOf("Mercado", "Restaurante", "Transporte", "Casa", "Saúde", "Lazer", "Assinaturas", "Compras", "Outros")
    /** A última delas: é dentro dela que ele cria as suas ([Propria]). */
    const val OUTROS = "Outros"
    const val SALARIO = "Salário"
    const val OUTRAS_ENTRADAS = "Outras entradas"
    const val REEMBOLSO = "Reembolso"
    const val E_MEU = "É meu (passagem)"
    const val IGNORAR = "Ignorar (não é movimento)"
    /** O que pagou a fatura de um cartão de outro banco. Só existe no app: o script recebe [E_MEU]. */
    const val FATURA = "Fatura"
    /** A parte de alguém que ele devolveu: não é gasto, desconta do que ele recebeu. Só existe no app: o script recebe [OUTRAS_ENTRADAS] com saída. */
    const val DIVISAO = "Divisão"

    /** As de dinheiro que entra, na ordem dos botões. */
    val ENTRADA = listOf(SALARIO, OUTRAS_ENTRADAS, REEMBOLSO)
    val SISTEMA = listOf(E_MEU, FATURA, DIVISAO, IGNORAR)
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
    /** Na categoria Fatura: o código da fatura que ele paga. Fica só no celular. */
    val fatura: String = "",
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
    /** A memória de cada lugar destes gastos, pela chave: como estava e como ficou. */
    internal val lugares: Map<String, Pair<Lugar?, Lugar?>>,
    /** Quantos outros gastos entraram junto. */
    val juntos: Int,
    /** Os gastos destes lugares que o caderno já tinha: o que entrar depois, pela memória que esta ação ensinou, sai com ela. */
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
    private data class Escolhida(val categoria: String, val reembolsoDe: String, val grupo: Boolean, val fatura: String = "")
    /** Os cards que ele deixou para depois, na ordem: vão para o fim da fila. */
    private val paraDepois = LinkedHashSet<String>()
    /** Os Pix antigos que a janela "também foram devolução?" já mostrou, pelo começo do código. */
    private val vistasParaDivisao = LinkedHashSet<String>()
    /** Qual revisão das regras automáticas este caderno já teve ([reverRegras]). O que nasce agora já segue as de hoje. */
    private var regras = REGRAS
    /** Quando o script confirmou a última ordem. */
    private var ordemMs = 0L
    /** Quando o script aceitou a última escolha: a que ficou horas sem internet só entra nos números depois daqui. */
    private var envioMs = 0L
    private var guardado = EstadoGuardado()
    private var saldo = EstadoSaldo()
    /** O que o script tem de cada fatura de outro cartão ([acertarFaturas]). */
    private val linhasDeFatura = LinkedHashMap<String, Gasto>()
    /** As categorias que ele criou, pelo código, também as aposentadas. "Apagar tudo" não mexe nelas. */
    private val criadas = LinkedHashMap<String, Propria>()

    /** Só os testes trocam. */
    internal var relogio: () -> Long = { System.currentTimeMillis() }
    internal var sorteio: () -> String = Proprias::sortear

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
        avisos.filter { LeituraAviso.ehLimiteDaConta(it.titulo, it.texto) }.maxOfOrNull { it.horaItauMs }?.let { if (it > saldo.limiteMs) saldo = saldo.copy(limiteMs = it) }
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
        val apagada = apagamentos.asReversed().firstNotNullOfOrNull { a -> linhaQueJaTrouxe(lido, a.gastos, a.repetidos)?.also { a.repetidos[lido.id] = it.id } }
        // A apagada fazia o nome perguntar: ele também pergunta, como em [voltaAContar].
        val g = if (apagada != null && fazPerguntar(apagada)) lido else categorizar(lido, if (l.especie == Especie.ESTORNO) compraDoEstorno(lido) else null)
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
        return if (g.categoria.isEmpty() && lugar != null && !lugar.sempre && !podePagarAlguma(g, lugar)) g.copy(categoria = lugar.categoria, origem = Origem.APP) else g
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
     * [saldo]: o que ele diz para o Livre para gastar.
     */
    fun importar(itens: List<ItemExtrato>, marcados: Set<String>, agoraMs: Long, liberados: Set<String> = emptySet(), cobertura: CoberturaExtrato? = null, saldo: ExtratoParaSaldo? = null): Int {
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
        if (saldo != null) this.saldo = this.saldo.comExtrato(saldo, marcados, agoraMs)
        if (cobertura != null) guardado = guardado.conferir(cobertura, itens.filter { it.gasto.cofrinho != Cofrinho.FORA }.map { Horas.dia(it.gasto.ms) }.toSet(), diasSemCofrinho(itens))
        return entraram
    }

    private fun escolhidaAntes(g: Gasto): Gasto {
        val (categoria, reembolsoDe, grupo, fatura) = escolhidas.remove(g.id.take(TAMANHO_MARCA)) ?: return g
        return semFaturaPerdida(g.copy(categoria = categoria, reembolsoDe = reembolsoDe, origem = if (grupo) Origem.APP else Origem.VOCE, grupo = grupo, segue = "", fatura = fatura))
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
        val temSaldo = tudo && !saldo.vazio
        if (a.quantos == 0 && !temGuardado && !temSaldo) return null
        a.saldo = saldo
        saldo = if (tudo) EstadoSaldo() else saldo.semExtrato()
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
        val perguntam = (a.gastos + a.saidos).filter { fazPerguntar(it) }.map { it.id }.toSet()
        a.repetidos.forEach { (aviso, linha) ->
            repetidos.remove(aviso)
            mudarOndeEstiver(aviso) { voltaAContar(it, perguntar = linha in perguntam) }
            seguirCompra(aviso)
        }
        if (tudo) { escolhidas.clear(); vistasParaDivisao.clear() }
        if (!tudo) (a.gastos + a.saidos).filter { it.eleEscolheu && it.temCodigo }.forEach { escolhidas[it.id.take(TAMANHO_MARCA)] = Escolhida(it.categoria, it.reembolsoDe, it.grupo, it.fatura) }
        if (lugares) { a.lugares += memoria.values; memoria.clear() }
        apagamentos.add(a)
        val todosOsQueSaem = a.gastos + a.saidos
        return ResumoApagar(a.quantos, todosOsQueSaem.any { it.categoria == Categorias.SALARIO }, todosOsQueSaem.any { it.parcelas > 1 }, temGuardado, temSaldo)
    }

    /** Na lista, ou entre os que ela já esqueceu. */
    private fun mudarOndeEstiver(id: String, mudar: (Gasto) -> Gasto) {
        gastos[id]?.let { gastos[id] = mudar(it) }
        esquecidos.replaceAll { if (it.id == id) mudar(it) else it }
    }

    /**
     * O aviso que estava Ignorado porque o extrato já trazia o gasto: sem a linha do extrato, ele é o gasto. [perguntar]: a linha
     * fazia o nome perguntar ([fazPerguntar]), e o extrato corta o nome; o que o caderno lembra do nome inteiro poria o aviso, calado, em outro lugar.
     */
    private fun voltaAContar(aviso: Gasto, perguntar: Boolean): Gasto {
        if (aviso.categoria != Categorias.IGNORAR || aviso.origem != Origem.APP) return aviso
        val limpo = aviso.copy(categoria = "", origem = Origem.NINGUEM, grupo = false, fatura = "")
        if (perguntar) return mudou(limpo)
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
        val troca = if (a.tudo) saldo.faturasRepetidas(a.saldo) else emptyMap()
        saldo = saldo.devolver(a.saldo, a.tudo)
        gastos.replaceAll { _, g -> troca[g.fatura]?.let { g.copy(fatura = it) } ?: g }
        (apagamentos.flatMap { listOf(it.gastos, it.saidos) } + listOf(esquecidos)).forEach { l -> l.replaceAll { g -> troca[g.fatura]?.let { g.copy(fatura = it) } ?: g } }
        // Uma fatura que ele apagou nesse meio-tempo.
        gastos.replaceAll { _, g -> semFaturaPerdida(g) }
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
        g != null && g.especie == Especie.COMPRA && destinoDe(categoria) in saidas && memoria[chaveDe(g)]?.sempre != true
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

    /** Os outros que "este e os próximos" muda. O aviso que o extrato já trazia fica de fora: com categoria, ele contaria em dobro. O que pagou uma fatura, o que foi devolução e o Pix que está numa das suas também: foi ele quem disse. */
    fun osQueACorrecaoLeva(g: Gasto): List<Gasto> = chaveDe(g).let { chave ->
        if (chave.isEmpty()) emptyList()
        else gastos.values.filter { o -> o.id != g.id && !o.manual && o.id !in repetidos && o.origem != Origem.VOCE && o.categoria != Categorias.FATURA && o.categoria != Categorias.DIVISAO && !pixNumaPropria(o, o.categoria) && chaveDe(o) == chave }
    }

    /**
     * Só compra e Pix com nome são lembrados, e nunca como Salário ou Reembolso. Nos outros avisos o nome é o título
     * ("Débito automático"), igual para contas diferentes. Nem como Divisão: pelo nome, uma devolução e a metade de um jantar são iguais.
     * O Pix para uma das suas segue a mesma regra.
     */
    fun podeLembrar(g: Gasto, categoria: String): Boolean =
        chaveDe(g).isNotEmpty() && g.especie in LEMBRAVEIS && categoria != Categorias.SALARIO && categoria != Categorias.REEMBOLSO && categoria != Categorias.FATURA && categoria != Categorias.DIVISAO && !pixNumaPropria(g, categoria)

    private fun pixNumaPropria(g: Gasto, categoria: String): Boolean = g.especie == Especie.PIX_ENVIADO && Proprias.ehCodigo(categoria)

    /**
     * [junto]: os que foram no mesmo card. [outros]: os do lugar que uma correção arruma; a origem deles não muda, para o que ele já
     * tinha escolhido em grupo voltar igual se o extrato for apagado e importado de novo.
     */
    private fun aplicar(
        g: Gasto, categoria: String, reembolsoDe: String, ensina: Boolean = false, pergunta: Boolean = false, junto: List<Gasto> = emptyList(), outros: List<Gasto> = emptyList(),
        fatura: String = "",
    ): Mudanca? {
        // Um botão velho da notificação ainda pode ter o código de uma que já saiu.
        if (destinoDe(categoria) != categoria || destinoDe(reembolsoDe) != reembolsoDe) return aplicar(g, destinoDe(categoria), destinoDe(reembolsoDe), ensina, pergunta, junto, outros, fatura)
        // Em Fatura só se entra por [pagarFatura], que diz qual.
        if ((categoria == Categorias.FATURA) != fatura.isNotEmpty()) return null
        if (categoria !in saidas + Categorias.ENTRADA + Categorias.SISTEMA || !(junto + g).all { combina(it, categoria) }) return null
        if ((categoria == Categorias.REEMBOLSO) != (reembolsoDe in saidas)) return null
        val chave = chaveDe(g)
        val antes = LinkedHashMap<String, Gasto>()
        val lugaresAntes = (listOf(g) + junto).map { chaveDe(it) }.filter { it.isNotEmpty() }.associateWith { memoria[it] }
        fun por(x: Gasto, origem: Origem, grupo: Boolean) {
            antes[x.id] = gastos.getValue(x.id)
            // Devolução é dinheiro que saiu, mesmo que o aviso não diga: sem o sinal, o script somaria no Recebi.
            val disse = if (categoria == Categorias.DIVISAO && x.sinal == ResumoAviso.Sinal.NENHUM) ResumoAviso.Sinal.SAIDA else x.disse
            gastos[x.id] = mudou(x.copy(categoria = categoria, reembolsoDe = reembolsoDe, origem = origem, segue = "", grupo = grupo, fatura = fatura, disse = disse))
        }
        if (junto.isEmpty()) por(g, Origem.VOCE, false) else (listOf(g) + junto.map { it.copy(disse = g.disse) }).forEach { por(it, Origem.APP, true) }
        outros.forEach { por(it, Origem.APP, it.grupo) }
        // Quem já recebeu uma devolução, ou um Pix numa das suas, passa a perguntar sempre: o próximo Pix pode ser outra coisa. As antigas podem ser de nomes diferentes.
        (listOf(g) + junto).filter { chaveDe(it).isNotEmpty() && (pergunta || fazPerguntar(it.copy(categoria = categoria))) }
            .distinctBy { chaveDe(it) }.forEach { memoria[chaveDe(it)] = Lugar(chaveDe(it), it.quem, "", sempre = true) }
        if (chave.isNotEmpty() && ensina) memoria[chave] = Lugar(chave, g.quem, categoria, sempre = false)
        antes.keys.toList().forEach { seguirCompra(it, antes) }
        return mudanca(antes, lugaresAntes, junto.size + outros.size)
    }

    /** Dinheiro que saiu não é Salário nem Reembolso, e o que entrou não é Mercado nem devolução. Estorno desconta de um gasto. */
    private fun combina(g: Gasto, categoria: String): Boolean = when {
        categoria == Categorias.DIVISAO -> saiuDaConta(g)
        categoria in Categorias.SISTEMA || g.sinal == ResumoAviso.Sinal.NENHUM -> true
        else -> (categoria in Categorias.ENTRADA) == g.pedeEntrada
    }

    private fun mudanca(antes: Map<String, Gasto>, lugaresAntes: Map<String, Lugar?>, juntos: Int) =
        Mudanca(antes, antes.keys.associateWith { gastos.getValue(it) }, lugaresAntes.mapValues { (chave, lugar) -> lugar to memoria[chave] }, juntos,
            gastos.values.filter { chaveDe(it) in lugaresAntes }.map { it.id }.toSet())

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
        val linha = repetidos.remove(id) ?: return null
        val antes = linkedMapOf(id to g)
        gastos[id] = voltaAContar(g, perguntar = gastos[linha]?.let { fazPerguntar(it) } == true)
        seguirCompra(id, antes)
        return mudanca(antes, emptyMap(), 0)
    }

    /** Volta para os cards, sem categoria. A memória do lugar fica: a próxima escolha a corrige. */
    fun devolver(id: String): Mudanca? {
        val g = gastos[id] ?: return null
        if (g.categoria.isEmpty() || g.manual || id in repetidos) return null
        val antes = linkedMapOf(id to g)
        gastos[id] = mudou(g.copy(categoria = "", reembolsoDe = "", origem = Origem.NINGUEM, segue = "", disse = ResumoAviso.Sinal.NENHUM, grupo = false, fatura = ""))
        seguirCompra(id, antes)
        return mudanca(antes, emptyMap(), 0)
    }

    /**
     * Deixa como estava antes de [m] só o que ainda está como [m] deixou: uma correção feita depois, em outra tela, fica. O
     * script recebe de novo o que voltou. O que era de uma categoria dele que já saiu volta para onde ela foi. False se nada voltou.
     */
    fun desfazer(m: Mudanca): Boolean {
        val iguais = m.gastos.values.filter { antes -> antes.id in gastos && conteudo(gastos[antes.id]) == conteudo(m.depois[antes.id]) }
        // O estorno só volta com a compra: se ela ficou, porque ele a corrigiu depois, um sem o outro deixaria o total errado.
        val voltam = iguais.filter { antes ->
            val compra = gastos.getValue(antes.id).segue.let { s -> repetidos[s]?.takeIf { it in gastos } ?: s }
            compra !in gastos || compra !in m.gastos || iguais.any { it.id == compra }
        }
        if (voltam.isEmpty()) return false
        voltam.forEach { gastos[it.id] = mudou(semFaturaPerdida(noDestino(it))) }
        // O estorno que chegou depois da escolha acompanha a compra de volta.
        voltam.forEach { seguirCompra(it.id) }
        // E o que volta a acompanhar uma compra fica como ela está agora.
        voltam.filter { it.segue in gastos }.forEach { seguirCompra(it.segue) }
        // Se outro Pix do mesmo nome que faz perguntar, escolhido depois deste, ficou, o nome continua perguntando: o próximo não pode entrar sozinho.
        val destaVez = m.depois.values.maxOf { it.vez }
        m.lugares.mapValues { (_, l) -> l.first?.let { noDestino(it) } to l.second?.let { noDestino(it) } }
            .filter { (chave, l) -> l.first != l.second && memoria[chave] == l.second && !(l.second?.sempre == true && temOutro(chave) { fazPerguntar(it) && it.vez > destaVez }) }.forEach { (chave, l) ->
            l.first.let { if (it == null) memoria.remove(chave) else memoria[chave] = it }
            // O que chegou nesse meio-tempo e entrou pela memória desfeita também volta, e o estorno vai com a compra.
            gastos.values.filter { chaveDe(it) == chave && it.id !in m.doLugar && it.origem == Origem.APP && !it.grupo && it.id !in repetidos }.forEach {
                gastos[it.id] = mudou(categorizar(it.copy(categoria = "", origem = Origem.NINGUEM), null))
                seguirCompra(it.id)
            }
        }
        return true
    }

    /** O gasto sem o que só serve ao envio. Tirar uma categoria dele não conta como correção: a escolha de antes é a mesma, com outro nome. */
    private fun conteudo(g: Gasto?): Gasto? = g?.let { noDestino(it) }?.copy(enviada = true, vez = 0)

    // ---------- Divisão ----------

    /**
     * Os outros Pix enviados para o mesmo nome dos [ids], do mais novo ao mais velho, que têm outra categoria e também podem ter sido
     * devolução. O extrato corta e abrevia o nome: aqui basta combinar, porque quem marca é ele. Vazia se ele já viu todos ([viuParaDivisao]).
     */
    fun outrasParaDivisao(ids: List<String>): List<Gasto> {
        val nomes = ids.mapNotNull { gastos[it] }.filter { it.especie == Especie.PIX_ENVIADO }
        val outras = todos.filter { o -> o.id !in ids && podePassarParaDivisao(o) && nomes.any { mesmoNome(it, o) } }
        return if (outras.all { it.id.take(TAMANHO_MARCA) in vistasParaDivisao }) emptyList() else outras
    }

    /** A janela mostrou estes: só pergunta de novo quando aparecer outro. */
    fun viuParaDivisao(ids: List<String>) { vistasParaDivisao += ids.map { it.take(TAMANHO_MARCA) } }

    /** As antigas que ele marcou, numa mudança só. Null, sem mudar nada, se alguma já não serve: a lista na tela ficou velha. */
    fun passarParaDivisao(ids: List<String>): Mudanca? {
        val dele = ids.distinct().map { id -> gastos[id]?.takeIf { podePassarParaDivisao(it) } ?: return null }
        return aplicar(dele.firstOrNull() ?: return null, Categorias.DIVISAO, "", junto = dele.drop(1))
    }

    private fun ehDevolucao(g: Gasto): Boolean = g.categoria == Categorias.DIVISAO && g.especie == Especie.PIX_ENVIADO

    /** Devolução, ou Pix numa das categorias dele: o próximo Pix para o mesmo nome pode ser outra coisa. */
    private fun fazPerguntar(g: Gasto): Boolean = ehDevolucao(g) || pixNumaPropria(g, g.categoria)

    private fun temOutro(chave: String, vale: (Gasto) -> Boolean): Boolean = gastos.values.any { chaveDe(it) == chave && vale(it) }

    private fun podePassarParaDivisao(g: Gasto): Boolean =
        g.especie == Especie.PIX_ENVIADO && g.categoria.isNotEmpty() && g.categoria != Categorias.DIVISAO && g.categoria != Categorias.FATURA && saiuDaConta(g)

    /** Sem uma letra ou número que se compare, [PlanoExtrato.nomesCombinam] diz sim para qualquer um. */
    private fun mesmoNome(a: Gasto, b: Gasto): Boolean {
        fun comparavel(g: Gasto) = LeituraAviso.normalizar(g.quem).any { it in 'a'..'z' || it in '0'..'9' }
        if (chaveDe(a).isEmpty() || chaveDe(b).isEmpty()) return false
        return chaveDe(a) == chaveDe(b) || (comparavel(a) && comparavel(b) && PlanoExtrato.nomesCombinam(a.quem, b.quem))
    }

    /** Quanto ele devolveu entre [desdeMs] e [ateMs], com o que já saiu da lista. */
    fun devolvido(desdeMs: Long, ateMs: Long): Long =
        (gastos.values + esquecidos).filter { it.categoria == Categorias.DIVISAO && it.id !in repetidos && it.ms in desdeMs..ateMs }.sumOf { it.centavos }

    // ---------- palpites ----------

    /** As duas categorias mais prováveis para os botões da notificação: Divisão, se já devolveu a esta pessoa; a última daquela pessoa ou lugar; depois as mais usadas. */
    fun palpites(g: Gasto): List<String> {
        val opcoes = if (g.pedeEntrada) listOf(Categorias.OUTRAS_ENTRADAS, Categorias.SALARIO) else saidas
        val chave = chaveDe(g)
        val ultima = todos.firstOrNull { it.id != g.id && it.eleEscolheu && chaveDe(it) == chave && chave.isNotEmpty() && it.categoria in opcoes }
        val devolveu = chave.isNotEmpty() && temOutro(chave) { it.id != g.id && ehDevolucao(it) }
        val usos = gastos.values.groupingBy { it.categoria }.eachCount()
        // sortedByDescending mantém a ordem dos botões quando há empate.
        return (listOfNotNull(Categorias.DIVISAO.takeIf { devolveu }, ultima?.categoria) + opcoes.sortedByDescending { usos[it] ?: 0 }).distinct().take(2)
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
     * parcela só, como na tela Gastos (que põe cada parcela na fatura dela: é ela que vale para as contas). [ate]: o primeiro dia que já não é do
     * mês, para a fatura que só vence depois ficar de fora.
     */
    fun totais(desdeMs: Long, ate: String = SEM_FIM): Map<String, Long> {
        val soma = LinkedHashMap<String, Long>()
        val valem = saidas
        gastos.values.filter { it.ms >= desdeMs }.forEach { g ->
            val (nome, valor) = ondeConta(g)
            if (nome in valem) soma[nome] = (soma[nome] ?: 0L) + valor
        }
        faturasComoGasto().filter { it.ms >= desdeMs && Horas.dia(it.ms) < ate }.forEach { soma[it.categoria] = (soma[it.categoria] ?: 0L) + it.centavos }
        return soma
    }

    /** Em que categoria este gasto pesa, e quanto. */
    private fun ondeConta(g: Gasto): Pair<String, Long> = when {
        g.categoria == Categorias.REEMBOLSO -> g.reembolsoDe to -g.centavos
        g.especie == Especie.ESTORNO -> g.categoria to -g.centavos
        else -> g.categoria to g.total / g.parcelas
    }

    /** Os gastos de uma categoria desde [desdeMs], do mais novo ao mais velho, com os reembolsos que descontam dela. */
    fun daCategoria(nome: String, desdeMs: Long, ate: String = SEM_FIM): List<Gasto> =
        (todos + faturasComoGasto().filter { Horas.dia(it.ms) < ate }).filter { it.ms >= desdeMs && (it.categoria == nome || (it.categoria == Categorias.REEMBOLSO && it.reembolsoDe == nome)) }.sortedByDescending { it.ms }

    /**
     * Há escolha que os números do script podem ainda não ter: a que não foi mandada, ou a dos últimos minutos ([DEMORA_MS]). A hora
     * dos números não serve para saber: o script só a troca quando os totais mudam.
     */
    fun escolhaACaminho(agoraMs: Long): Boolean = apagandoNosTotais(agoraMs) || (gastos.values + esquecidos + linhasDeFatura.values).any { !it.enviada || (it.vez > 0 && agoraMs - it.vez < DEMORA_MS) }

    /** Os números buscados em [buscadaMs] já contam tudo o que ele escolheu e apagou. Os minutos do script contam da escolha ou do envio, o que veio por último. */
    fun numerosJaTem(buscadaMs: Long): Boolean = !escolhaACaminho(buscadaMs) && (envioMs == 0L || buscadaMs - envioMs >= DEMORA_MS)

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
        r.gastos.forEach { (id, g) -> gastos[id] = if (g.categoria == r.depois.getValue(id).categoria) g.copy(enviada = gastos.getValue(id).enviada) else mudou(noDestino(g)) }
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

    // ---------- livre para gastar ----------

    private fun paraConta(): Collection<Gasto> = gastos.values + esquecidos

    fun livre(agoraMs: Long): PainelLivre {
        val faturas = faturas()
        return ContaLivre(saldo, paraConta(), repetidos, faturas).montar(agoraMs).copy(podeSubir = podeSubir(faturas, Horas.dia(agoraMs)))
    }

    /** Enquanto o Pix espera, ele desconta da conta e a fatura também: o Livre está baixo. Só diz quando não há dúvida de qual Pix e de qual fatura. */
    private fun podeSubir(faturas: List<SituacaoFatura>, hoje: String): Long {
        val aberta = faturas.filter { it.aberta }.singleOrNull() ?: return 0
        val soma = pendentes.filter { it.especie == Especie.PIX_ENVIADO && podePagarFatura(listOf(it.id)) && ehDoTempoDe(it, aberta.fatura) }
            .groupBy { chaveDoCard(it) }.values.singleOrNull()?.sumOf { it.centavos } ?: return 0
        // A que só vence depois de o mês virar ainda não descontava: dar baixa nela não devolve nada.
        return if (soma <= aberta.falta) minOf(soma, ContaFatura.descontam(faturas, MesDoLivre.vira(paraConta(), hoje)).getValue(aberta.fatura.codigo)) else 0
    }

    /** O que ele viu no app do Itaú. Saldo e fatura juntos: conferir só um deles faria o Livre prometer a mais. A conta recomeça daqui. */
    fun conferirConta(centavos: Long, diaQueVence: Int?, fechada: Long?, aberta: Long?, agoraMs: Long) {
        saldo = saldo.conferir(centavos, diaQueVence?.let { FaturaItau(it, fechada, aberta, agoraMs) }, agoraMs)
    }

    /** O dia que ele já disse que a fatura do Itaú vence. */
    val diaDaFaturaDoItau: Int? get() = saldo.itau?.diaQueVence

    /** As faturas de outro cartão, da mais antiga à mais nova. */
    fun faturas(): List<SituacaoFatura> = ContaFatura.montar(saldo, paraConta().filter { it.id !in repetidos })

    /** Nas listas, a fatura aparece como gasto com o código dela: tocar nela abre as faturas, e não a troca de categoria. */
    fun ehFatura(id: String): Boolean = saldo.faturas.any { it.codigo == id }

    /** A deste cartão que vence neste dia, se já está no app. */
    fun faturaNoDia(cartao: String, vence: String): SituacaoFatura? = codigoDoCartao(cartao)?.let { c -> faturas().firstOrNull { it.fatura.cartao == c && it.fatura.vence == vence } }

    /**
     * Guarda uma fatura nova, ou corrige a de [codigo]: os pagamentos ficam. [comResto]: o que faltou pagar da anterior está dentro dela. O código
     * dela, ou null se um dado não serve ou se o cartão já tem outra neste dia.
     */
    fun guardarFatura(codigo: String?, cartao: String, vence: String, total: Long, comResto: Boolean, categoria: String, agoraMs: Long): String? {
        val nome = nomeDoCartao(cartao)
        if (nome.isEmpty() || total <= 0 || categoria !in saidas || runCatching { java.time.LocalDate.parse(vence) }.isFailure) return null
        val velha = if (codigo != null) saldo.faturas.firstOrNull { it.codigo == codigo } ?: return null else null
        val doCartao = velha?.cartao ?: codigoDoCartao(nome) ?: PlanoExtrato.sha256("cartao|$nome|$agoraMs").take(TAMANHO_MARCA)
        // A mesma fatura digitada de novo é uma correção.
        val noDia = saldo.faturas.firstOrNull { it.cartao == doCartao && it.vence == vence }
        if (velha != null && noDia != null && noDia.codigo != velha.codigo) return null
        val mesma = velha ?: noDia
        // Digitou de novo a do mesmo dia, e não havia resto para a tela perguntar: vale a resposta de antes.
        val semPergunta = codigo == null && mesma != null && anteriorComResto(null, nome, vence) == null
        val restoDe = if (!comResto) (if (semPergunta) mesma.restoDe else "") else mesma?.restoDe?.ifEmpty { null } ?: (anteriorComResto(mesma?.codigo, nome, vence) ?: anteriores(mesma?.codigo, doCartao, vence).lastOrNull())?.fatura?.codigo.orEmpty()
        val nova = FaturaOutra(mesma?.codigo ?: PlanoExtrato.sha256("fatura|$doCartao|$vence|$agoraMs").take(TAMANHO_MARCA), doCartao, vence, total, restoDe, categoria, mesma?.ms ?: agoraMs)
        saldo = saldo.copy(
            faturas = saldo.faturas.filter { it.codigo != nova.codigo } + nova, encerrados = if (codigo == null) saldo.encerrados - doCartao else saldo.encerrados,
            cartoes = if (doCartao in saldo.cartoes) saldo.cartoes else saldo.cartoes + (doCartao to nome),
        )
        return nova.codigo
    }

    /** Ao digitar a fatura de [cartao] que vence em [vence]: a de antes, se faltou pagar um resto que pode estar dentro da nova. [codigo]: a que ele está corrigindo. */
    fun anteriorComResto(codigo: String?, cartao: String, vence: String): SituacaoFatura? {
        val c = codigoDoCartao(cartao) ?: return null
        // Digitar de novo a do mesmo dia é corrigir ela.
        val mesma = saldo.faturas.firstOrNull { if (codigo != null) it.codigo == codigo else it.cartao == c && it.vence == vence }
        val restoDe = mesma?.restoDe.orEmpty()
        if (restoDe.isNotEmpty()) return faturas().firstOrNull { it.fatura.codigo == restoDe && it.resto > 0 }
        return anteriores(mesma?.codigo, c, vence).lastOrNull { it.resto > 0 && it.passouPara == null }
    }

    /** As do cartão que vencem antes e podem ter o resto dentro da de [codigo]. */
    private fun anteriores(codigo: String?, cartao: String, vence: String): List<SituacaoFatura> =
        faturas().filter { it.fatura.cartao == cartao && it.fatura.vence < vence && it.fatura.codigo != codigo && (codigo == null || !saldo.levaResto(it.fatura.codigo, codigo)) }

    private fun nomeDoCartao(t: String) = t.trim().replace(Regex("\\s+"), " ").take(TAMANHO_CARTAO).trim()
    /** Maiúscula e acento não fazem outro cartão. */
    private fun codigoDoCartao(nome: String): String? = saldo.cartoes.entries.firstOrNull { LeituraAviso.normalizar(it.value) == LeituraAviso.normalizar(nome) }?.key

    /** Os cartões de outros bancos, na ordem em que ele os criou. */
    val cartoes: List<String> get() = saldo.cartoes.values.toList()
    /** Sem os que ele disse não usar mais. */
    val cartoesEmUso: List<String> get() = saldo.cartoes.filterKeys { it !in saldo.encerrados }.values.toList()

    /** Só o nome muda: as faturas, os pagamentos e os totais ficam. False se o nome está vazio ou já é o de outro cartão. */
    fun renomearCartao(de: String, para: String): Boolean {
        val codigo = codigoDoCartao(de) ?: return false
        val nome = nomeDoCartao(para)
        if (nome.isEmpty() || (codigoDoCartao(nome) ?: codigo) != codigo) return false
        saldo = saldo.copy(cartoes = saldo.cartoes + (codigo to nome))
        return true
    }

    /**
     * Digitou errado, e ela não existe: os Pix que a pagavam voltam para os cards. O "Já paguei" que saiu da conta continua descontando, sem fatura
     * ([pagosSemFatura]), a não ser que ele diga que o dinheiro não saiu.
     */
    fun apagarFatura(codigo: String, saiuDaConta: Boolean = true): Boolean {
        val apagada = saldo.faturas.firstOrNull { it.codigo == codigo } ?: return false
        saldo = saldo.copy(faturas = saldo.faturas.filter { it.codigo != codigo }.map { if (it.restoDe == codigo) it.copy(restoDe = apagada.restoDe) else it }, porFora = saldo.porFora.mapNotNull { p -> if (p.fatura != codigo) p else if (saiuDaConta && p.saiuDaConta) p.copy(fatura = "") else null })
        gastos.values.filter { it.fatura == codigo }.forEach { gastos[it.id] = mudou(semFaturaPerdida(it)) }
        // O que a lista já esqueceu não tem card para onde voltar: fica fora dos gastos, como estava.
        esquecidos.replaceAll { if (it.fatura == codigo) it.copy(categoria = Categorias.E_MEU, fatura = "") else it }
        return true
    }

    private fun semFaturaPerdida(g: Gasto): Gasto =
        if (g.categoria != Categorias.FATURA || saldo.faturas.any { it.codigo == g.fatura }) g
        else g.copy(categoria = "", fatura = "", origem = Origem.NINGUEM, grupo = false)

    /** Só o que saiu da conta paga fatura. Compra no cartão não: a fatura iria a zero sem nada sair. */
    fun podePagarFatura(ids: List<String>): Boolean = ids.isNotEmpty() && ids.all { id -> gastos[id]?.let { saiuDaConta(it) } == true }

    /** Só o que saiu da conta é devolução ([Categorias.DIVISAO]): uma compra no cartão tiraria do Recebi um dinheiro que não foi a ninguém. */
    fun podeSerDevolucao(ids: List<String>): Boolean = ids.isNotEmpty() && ids.all { id -> gastos[id]?.let { saiuDaConta(it) } == true }

    private fun saiuDaConta(g: Gasto): Boolean =
        g.id !in repetidos && !g.manual && g.sinal != ResumoAviso.Sinal.ENTRADA && g.especie != Especie.COMPRA && g.especie != Especie.ESTORNO

    /**
     * As que [ids] podem estar pagando: as abertas e, se algum é de antes de ele digitar a seguinte, a que passou o resto para ela.
     */
    fun faturasPara(ids: List<String>): List<SituacaoFatura> {
        val primeiro = ids.mapNotNull { gastos[it]?.ms }.minOrNull() ?: return emptyList()
        val todas = faturas()
        return todas.filter { f ->
            f.aberta || (f.passouPara != null && f.resto > 0 && todas.any { it.fatura.cartao == f.fatura.cartao && it.fatura.vence == f.passouPara && primeiro < it.fatura.ms })
        }
    }

    /** Os [ids] pagaram a fatura: saem dos gastos e baixam o que falta dela. Não ensina o nome a ninguém. */
    fun pagarFatura(ids: List<String>, codigo: String): Mudanca? {
        if (!podePagarFatura(ids) || saldo.faturas.none { it.codigo == codigo }) return null
        val dele = ids.distinct().map { gastos.getValue(it).let { g -> if (g.sinal == ResumoAviso.Sinal.NENHUM) g.copy(disse = ResumoAviso.Sinal.SAIDA) else g } }
        return aplicar(dele[0], Categorias.FATURA, "", junto = dele.drop(1), fatura = codigo)
    }

    /** Pagou, e nenhum aviso chegou. O código do pagamento, ou null se um dado não serve. */
    fun jaPaguei(codigo: String, dia: String, centavos: Long, saiuDaConta: Boolean, agoraMs: Long): String? {
        if (centavos <= 0 || saldo.faturas.none { it.codigo == codigo } || dia > Horas.dia(agoraMs) || runCatching { java.time.LocalDate.parse(dia) }.isFailure) return null
        val p = PagamentoPorFora(PlanoExtrato.sha256("fora|$codigo|$dia|$centavos|$agoraMs"), codigo, dia, centavos, saiuDaConta, agoraMs)
        saldo = saldo.copy(porFora = saldo.porFora.filter { it.id != p.id } + p)
        return p.id
    }

    /** Quanto ele disse que pagou desta fatura com dinheiro da conta, sem aviso. */
    fun saiuPorFora(codigo: String): Long = saldo.porFora.filter { it.fatura == codigo && it.saiuDaConta }.sumOf { it.centavos }

    /** Os "Já paguei" de faturas que ele apagou. [vence]: só os que podem ser da que vence nesse dia. */
    fun pagosSemFatura(vence: String? = null): List<PagamentoPorFora> =
        saldo.porFora.filter { it.fatura.isEmpty() && (vence == null || diasEntre(it.dia, vence) in -DIAS_ANTES_DE_VENCER..DIAS_DO_SOLTO) }

    /** Este pagamento era da fatura [codigo]. */
    fun ligarJaPaguei(id: String, codigo: String): Boolean {
        if (saldo.faturas.none { it.codigo == codigo } || saldo.porFora.none { it.id == id && it.fatura.isEmpty() }) return false
        saldo = saldo.copy(porFora = saldo.porFora.map { if (it.id == id) it.copy(fatura = codigo) else it })
        return true
    }

    fun tirarJaPaguei(id: String): Boolean {
        val ficam = saldo.porFora.filter { it.id != id }
        if (ficam.size == saldo.porFora.size) return false
        saldo = saldo.copy(porFora = ficam, pares = saldo.pares - id)
        return true
    }

    /** Os que ainda podem ser uma linha do extrato, como gasto só para comparar, e o código da linha que ele disse ser outra coisa. */
    internal fun pagosPorForaParaCasar(): Map<Gasto, String> = saldo.porFora.filter { it.saiuDaConta && saldo.pares[it.id]?.par != Par.MESMO }.associate { p ->
        val nome = saldo.faturas.firstOrNull { it.codigo == p.fatura }?.let { "Fatura do " + saldo.cartoes[it.cartao].orEmpty() } ?: "Pagamento de fatura"
        Gasto(p.id, Horas.inicioDoDia(p.dia) + MEIO_DIA_MS, Especie.OUTRO, ResumoAviso.Sinal.SAIDA, p.centavos, nome, categoria = Categorias.FATURA, fatura = p.fatura) to
            saldo.pares[p.id]?.takeIf { it.par == Par.OUTRO }?.linha.orEmpty()
    }

    /** A resposta de uma pergunta de [PainelLivre.perguntas]: o aviso é a mesma coisa que está no extrato? False se ela já não está de pé. */
    fun responderPar(idAviso: String, mesmo: Boolean, agoraMs: Long): Boolean {
        val p = livre(agoraMs).perguntas.firstOrNull { it.id == idAviso } ?: return false
        val antes = saldo.pares[idAviso]
        saldo = saldo.copy(pares = saldo.pares + (idAviso to ParDoAviso(if (mesmo) Par.MESMO else Par.OUTRO, antes?.dia ?: p.dia, antes?.ms ?: saldo.extrato?.ms ?: agoraMs, antes?.linha.orEmpty())))
        return true
    }

    /** Os nomes que já pagaram fatura. */
    private fun quemPagaFatura(): Set<String> = saldo.nomes + gastos.values.filter { it.categoria == Categorias.FATURA }.map { chaveDe(it) }.filter { it.isNotEmpty() }

    private fun ehDoTempoDe(g: Gasto, f: FaturaOutra) = g.ms >= f.ms || Horas.dia(g.ms) >= f.vence.maisDias(-DIAS_ANTES_DE_VENCER)

    /**
     * Com fatura aberta, um Pix para um nome lembrado pode ser o pagamento dela: ele pergunta, em vez de entrar sozinho em outro lugar. Vale para
     * quem já pagou fatura, para o que está em É meu, para todos enquanto ninguém pagou, e para o valor exato que falta.
     */
    private fun podePagarAlguma(g: Gasto, lugar: Lugar): Boolean {
        if (g.especie != Especie.PIX_ENVIADO || saldo.faturas.isEmpty()) return false
        val abertas = faturas().filter { it.aberta && ehDoTempoDe(g, it.fatura) }
        if (abertas.isEmpty()) return false
        val nomes = quemPagaFatura()
        return nomes.isEmpty() || chaveDe(g) in nomes || lugar.categoria == Categorias.E_MEU || abertas.any { it.falta == g.centavos }
    }

    /** Os Pix de antes de ele digitar a fatura que podem ser o pagamento dela, do mais novo ao mais velho. */
    fun podemSerDaFatura(codigo: String): List<Gasto> {
        val f = faturas().firstOrNull { it.fatura.codigo == codigo && it.aberta } ?: return emptyList()
        val nomes = quemPagaFatura()
        return todos.filter { g ->
            g.especie == Especie.PIX_ENVIADO && g.categoria != Categorias.FATURA && g.categoria != Categorias.DIVISAO && podePagarFatura(listOf(g.id)) && ehDoTempoDe(g, f.fatura) &&
                (nomes.isEmpty() || chaveDe(g) in nomes || g.categoria == Categorias.E_MEU || g.centavos == f.falta)
        }
    }

    /** Não usa mais este cartão: o app para de pedir a fatura dele. Digitar uma nova volta a pedir. */
    fun encerrarCartao(cartao: String) { codigoDoCartao(cartao)?.let { saldo = saldo.copy(encerrados = saldo.encerrados + it) } }

    /** A linha de pagamento de fatura que não diz de que banco é, com o valor que falta na de outro cartão: ele diz qual é. */
    internal fun semFaturaDuvidosa(g: Gasto): Gasto =
        if (g.categoria == Categorias.E_MEU && g.origem == Origem.APP && PlanoExtrato.ehFaturaDoItau(g) && !PlanoExtrato.dizItau(g) && faturas().any { it.aberta && it.falta == g.centavos })
            g.copy(categoria = "", origem = Origem.NINGUEM) else g

    /**
     * Deixa as linhas do script como as faturas estão agora. O script não troca o valor nem a data de uma linha que já tem: o código sai deles, e a
     * linha que não vale mais vira Ignorar. Roda em toda gravação e em todo envio, porque o resto da anterior muda com qualquer Pix.
     */
    private fun acertarFaturas() {
        if (saldo.faturas.isEmpty() && linhasDeFatura.isEmpty()) return
        val valem = faturas().filter { it.gasto > 0 }.associate { s ->
            val f = s.fatura
            PlanoExtrato.sha256("fatura|${f.codigo}|${s.gasto}|${f.vence}") to (f to s.gasto)
        }
        linhasDeFatura.values.filter { it.id !in valem && it.categoria != Categorias.IGNORAR }.forEach { linhasDeFatura[it.id] = mudou(it.copy(categoria = Categorias.IGNORAR)) }
        valem.forEach { (id, x) ->
            val (f, centavos) = x
            if (linhasDeFatura[id]?.categoria != f.categoria) linhasDeFatura[id] = mudou(
                Gasto(id, Horas.inicioDoDia(f.vence) + MEIO_DIA_MS, Especie.OUTRO, ResumoAviso.Sinal.SAIDA, centavos, FATURA_NO_SCRIPT, categoria = f.categoria, origem = Origem.VOCE, manual = true),
            )
        }
    }

    /** As faturas como gastos, no dia em que vencem, para as listas do celular. O código é o da fatura. */
    private fun faturasComoGasto(): List<Gasto> = faturas().filter { it.gasto > 0 }.map { s ->
        Gasto(s.fatura.codigo, Horas.inicioDoDia(s.fatura.vence) + MEIO_DIA_MS, Especie.OUTRO, ResumoAviso.Sinal.SAIDA, s.gasto, "Fatura do ${s.nome}", categoria = s.fatura.categoria, origem = Origem.VOCE, manual = true)
    }

    // ---------- envio e limpeza ----------

    fun paraEnviar(maximo: Int): List<Gasto> {
        acertarFaturas()
        return ((gastos.values + esquecidos + linhasDeFatura.values).filter { !it.enviada } + ordens.values).sortedBy { it.ms }.take(maximo)
    }

    /** Só marca o que não mudou desde que foi mandado: uma escolha feita durante o envio continua esperando. */
    fun marcarEnviadas(mandados: List<Gasto>) {
        if (mandados.isNotEmpty()) envioMs = relogio()
        mandados.forEach {
            if (gastos[it.id] == it) gastos[it.id] = it.copy(enviada = true)
            if (linhasDeFatura[it.id] == it) linhasDeFatura[it.id] = it.copy(enviada = true)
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
            if (g.categoria == Categorias.FATURA && chaveDe(g).isNotEmpty()) saldo = saldo.copy(nomes = saldo.nomes + chaveDe(g))
            // Num estorno, a compra que ele devolve ainda conta para as parcelas do Livre.
            esquecidos.add(g.copy(quem = "", cartao = ""))
        }
        if (saldo.pares.isNotEmpty()) (gastos.keys + esquecidos.map { it.id } + saldo.porFora.map { it.id }).let { ficam -> if (!ficam.containsAll(saldo.pares.keys)) saldo = saldo.copy(pares = saldo.pares.filterKeys { it in ficam }) }
        // O "Já paguei" sem fatura que o saldo digitado depois já conta.
        if (saldo.porFora.any { it.fatura.isEmpty() }) saldo = saldo.copy(porFora = saldo.porFora.filterNot { it.fatura.isEmpty() && it.dia < Horas.dia(corte) && it.ms <= (saldo.digitado?.ms ?: Long.MAX_VALUE) })
        linhasDeFatura.values.removeAll { it.categoria == Categorias.IGNORAR && it.enviada && it.vez < corte }
        repetidos.keys.retainAll(gastos.keys + esquecidos.map { it.id })
        apagamentos.removeAll { agoraMs >= it.ateMs }
        if (paraDepois.isNotEmpty()) paraDepois.retainAll(pendentes.map { chaveDoCard(it) }.toSet())
        naoVoltam.values.removeAll { it < corte }
        // O que está na cópia do Desfazer pode voltar.
        if (vistasParaDivisao.isNotEmpty()) vistasParaDivisao.retainAll((gastos.keys + apagamentos.flatMap { a -> a.gastos.map { it.id } }).map { it.take(TAMANHO_MARCA) }.toSet())
    }

    // ---------- as suas categorias ----------

    /** Só as ativas, na ordem em que ele as criou. */
    val proprias: List<Propria> get() = criadas.values.filter { it.destino.isEmpty() }
    /** O que pode ser categoria de um gasto: as nove do app e as dele, pelo código. */
    val saidas: List<String> get() = Categorias.SAIDA + proprias.map { it.codigo }

    /** O nome para a tela, a partir do que está guardado no gasto. */
    fun nomeDa(c: String): String = criadas[c]?.nome ?: if (Proprias.ehCodigo(c)) Proprias.SEM_NOME else Categorias.rotulo(c)

    /** Por que [nome] não serve, ou null se serve. [codigo]: a que ele está renomeando. */
    fun problemaDoNome(nome: String, codigo: String? = null): ProblemaDoNome? {
        val novo = Proprias.comparavel(nome)
        val ativas = proprias
        return when {
            novo.isEmpty() -> ProblemaDoNome.VAZIO
            (Categorias.SAIDA + ativas.filter { it.codigo != codigo }.map { it.nome }).any { Proprias.comparavel(it) == novo } -> ProblemaDoNome.JA_EXISTE
            Proprias.reservado(nome) -> ProblemaDoNome.RESERVADO
            ativas.size >= Proprias.MAXIMO && ativas.none { it.codigo == codigo } -> ProblemaDoNome.CHEIO
            else -> null
        }
    }

    /** Uma categoria que só difere no singular ou plural: a tela avisa, e ele decide. */
    fun nomeParecido(nome: String, codigo: String? = null): String? = Proprias.semPlural(nome).takeIf { it.isNotEmpty() }?.let { novo ->
        (Categorias.TODAS.map { Categorias.rotulo(it) } + proprias.filter { it.codigo != codigo }.map { it.nome }).firstOrNull { Proprias.semPlural(it) == novo }
    }

    /** O código da nova, ou null se o nome não serve ([problemaDoNome]). */
    fun criarPropria(nome: String, agoraMs: Long): String? {
        if (problemaDoNome(nome) != null) return null
        // O de uma aposentada também não volta: o que ainda chegar com ele segue o destino dela.
        val codigo = generateSequence { sorteio() }.first { it !in criadas }
        criadas[codigo] = Propria(codigo, Proprias.limpar(nome), agoraMs)
        return codigo
    }

    /** Só o nome muda: o código, os gastos e os totais ficam, e nada vai ao script. Serve também para um código que veio dele sem nome. */
    fun darNomeA(codigo: String, nome: String): Boolean {
        val velha = criadas[codigo]
        if (!Proprias.ehCodigo(codigo) || velha?.destino.orEmpty().isNotEmpty() || problemaDoNome(nome, codigo) != null) return false
        criadas[codigo] = Propria(codigo, Proprias.limpar(nome), velha?.criadaMs ?: 0)
        return true
    }

    /**
     * O que está em Outros no celular, menos os [ids], do mais novo ao mais velho, com os do mesmo nome primeiro: ele marca quais também vão para
     * a que acabou de criar. O estorno que acompanha uma compra fica de fora, também se a lista já a esqueceu: um não pode ir sem o outro.
     */
    fun emOutros(ids: List<String>): List<Gasto> {
        val dele = ids.mapNotNull { gastos[it] }
        val saiu = esquecidos.map { it.id }.toSet()
        return todos.filter { it.categoria == Categorias.OUTROS && it.id !in ids && it.id !in repetidos && it.segue !in gastos && it.segue !in saiu }
            .sortedByDescending { o -> dele.any { mesmoNome(it, o) } }
    }

    /**
     * Os [ids], que [m] acabou de pôr em Outros, vão para a sua categoria [codigo], com os [tambem] que ele marcou em [emOutros]. O Desfazer da
     * mudança que sai daqui volta tudo ao que era antes de Outros. Null, sem mudar nada, se algum já não serve: a lista na tela ficou velha.
     */
    fun darNome(m: Mudanca, ids: List<String>, codigo: String, tambem: List<String> = emptyList()): Mudanca? {
        val dele = ids.distinct().map { id -> gastos[id]?.takeIf { it.categoria == Categorias.OUTROS && conteudo(it) == conteudo(m.depois[id]) } ?: return null }
        val marcados = tambem.distinct()
        if (dele.isEmpty() || proprias.none { it.codigo == codigo } || !emOutros(ids).map { it.id }.containsAll(marcados)) return null
        // Só troca a memória que dizia Outros: o que o app sabia do lugar de outro jeito continua, e o "só este" não ensina.
        val ensina = aprendeCom(dele[0].id, codigo) && memoria[chaveDe(dele[0])]?.categoria == Categorias.OUTROS
        var tudo = depoisDe(m, aplicar(dele[0], codigo, "", ensina = ensina, junto = dele.drop(1)) ?: return null)
        marcados.map { gastos.getValue(it) }.forEach { g ->
            val sabeOutra = memoria[chaveDe(g)]?.let { it.categoria != Categorias.OUTROS } == true
            aplicar(g, codigo, "", ensina = aprendeCom(g.id, codigo) && !sabeOutra)?.let { tudo = depoisDe(tudo, it) }
        }
        return Mudanca(tudo.gastos, tudo.depois, tudo.lugares, dele.size - 1 + marcados.size, tudo.doLugar)
    }

    /** As mudanças [a] e [b], feitas nesta ordem, numa só. O que mudou entre as duas por outro caminho não volta além de [b]. */
    private fun depoisDe(a: Mudanca, b: Mudanca): Mudanca {
        val antes = a.gastos + b.gastos.filter { (id, g) -> id !in a.gastos || conteudo(g) != conteudo(a.depois[id]) }
        val seguidos = b.lugares.filter { (chave, l) -> chave in a.lugares && a.lugares.getValue(chave).second == l.first }.keys
        val lugares = a.lugares + b.lugares.mapValues { (chave, l) -> if (chave in seguidos) a.lugares.getValue(chave).first to l.second else l }
        // O que entrou sozinho entre as duas veio da memória de [a], e sai com ela.
        return Mudanca(antes, a.depois + b.depois, lugares, a.juntos + b.juntos, a.doLugar + b.doLugar.filter { chaveDe(gastos.getValue(it)) !in seguidos })
    }

    /**
     * Para a pergunta antes de [tirarPropria]: quantos vão mudar, com os que a lista já esqueceu, as faturas e os apagados que ainda podem voltar
     * ([desfazerApagar]), e quanto somam, como em [totais].
     */
    fun resumoDaPropria(codigo: String): Pair<Int, Long> =
        (gastos.values + esquecidos + faturasComoGasto() + apagamentos.flatMap { a ->
            // A linha apagada cujo aviso voltou a contar já está na lista.
            val noAviso = a.repetidos.filterKeys { it in gastos && it !in repetidos }.values.toSet()
            (a.gastos + a.saidos).filter { it.id !in noAviso }
        }).map { ondeConta(it) }.filter { it.first == codigo }.let { l -> l.size to l.sumOf { it.second } }

    /**
     * Junta a categoria [codigo] a [destino], ou apaga, que é a mesma coisa com o destino que ele disser. Tudo que era dela passa para lá, e o script
     * recebe de novo. Não tem Desfazer. Ela fica no caderno como aposentada: o que ainda voltar com o código dela segue o mesmo caminho ([destinoDe]).
     * False, sem mudar nada, se o destino não serve ou se ela só veio do script: os gastos velhos dela não estão no celular.
     */
    fun tirarPropria(codigo: String, destino: String): Boolean {
        val ela = proprias.firstOrNull { it.codigo == codigo } ?: return false
        if (ela.criadaMs == 0L || destino == codigo || destino !in saidas) return false
        // As que já tinham ido para ela vão junto: o destino está sempre a um passo só.
        criadas.replaceAll { _, p -> if (p.codigo == codigo || p.destino == codigo) p.copy(destino = destino) else p }
        fun manda(g: Gasto) = noDestino(g).let { if (it === g) g else mudou(it) }
        fun faturas(e: EstadoSaldo) = e.copy(faturas = e.faturas.map { it.copy(categoria = destinoDe(it.categoria)) })
        gastos.replaceAll { _, g -> manda(g) }
        esquecidos.replaceAll { manda(it) }
        linhasDeFatura.replaceAll { _, g -> manda(g) }
        memoria.replaceAll { _, l -> noDestino(l) }
        escolhidas.replaceAll { _, e -> e.copy(categoria = destinoDe(e.categoria), reembolsoDe = destinoDe(e.reembolsoDe)) }
        saldo = faturas(saldo)
        // As cópias dos apagamentos só vão ao script se voltarem ([desfazerApagar]).
        apagamentos.forEach { a ->
            a.gastos.replaceAll { noDestino(it) }
            a.saidos.replaceAll { noDestino(it) }
            a.lugares.replaceAll { noDestino(it) }
            a.saldo = faturas(a.saldo)
        }
        return true
    }

    /**
     * As que não se comparam com o mês passado, que começou no dia [inicioDoMesAnterior]: as dele criadas depois desse dia, porque os gastos de
     * antes podem ter ficado em Outros, e por isso Outros junto.
     */
    fun foraDaComparacao(inicioDoMesAnterior: String): Set<String> =
        proprias.filter { Horas.dia(it.criadaMs) > inicioDoMesAnterior }.map { it.codigo }.let { if (it.isEmpty()) emptySet() else it.toSet() + Categorias.OUTROS }

    /** A própria [c] ou, se é uma das dele que já saiu, para onde ela foi. */
    fun destinoDe(c: String): String = criadas[c]?.destino.orEmpty().ifEmpty { c }

    private fun noDestino(g: Gasto): Gasto =
        if (destinoDe(g.categoria) == g.categoria && destinoDe(g.reembolsoDe) == g.reembolsoDe) g else g.copy(categoria = destinoDe(g.categoria), reembolsoDe = destinoDe(g.reembolsoDe))
    private fun noDestino(l: Lugar): Lugar = l.copy(categoria = destinoDe(l.categoria))

    /**
     * As categorias que o script precisa conhecer para aceitar [lote]: as nove, as suas, e a que já saiu mas ainda está em algo por mandar. Uma
     * que faltasse faria ele recusar o lote inteiro: não cabendo todas, saem primeiro as que ninguém está usando agora.
     */
    fun categoriasParaOScript(lote: List<Gasto>): List<String> {
        fun codigos(l: List<Gasto>) = l.flatMap { listOf(it.categoria, it.reembolsoDe) }.filter { Proprias.ehCodigo(it) }
        val doLote = codigos(lote)
        val porMandar = codigos((gastos.values + esquecidos + linhasDeFatura.values).filter { !it.enviada })
        val todas = (saidas + doLote + porMandar).distinct()
        return if (todas.size <= ContratoEscolhas.CATEGORIAS_MAXIMO) todas else (Categorias.SAIDA + doLote + porMandar + saidas).distinct().take(ContratoEscolhas.CATEGORIAS_MAXIMO)
    }

    // ---------- arquivo ----------

    fun paraTexto(): String = buildString {
        acertarFaturas()
        fun linha(vararg campos: Any) = appendLine(campos.joinToString("\t"))
        fun lugar(nome: String, l: Lugar) = linha(nome, b64(l.chave), b64(l.nome), b64(l.categoria), l.sempre)
        fun gasto(nome: String, g: Gasto) = linha(
            nome, g.id, g.ms, g.especie, g.sinal, g.centavos, b64(g.quem), g.parcelas, g.total, b64(g.cartao),
            b64(g.categoria), b64(g.reembolsoDe), g.origem, g.enviada, g.segue, g.manual, g.disse, g.vez, g.importadoMs, g.grupo,
            // A do cofrinho só existe em quem pode ser dele, e a da fatura em quem pagou uma.
            *(if (g.fatura.isNotEmpty()) arrayOf<Any>(g.cofrinho, g.fatura) else if (g.cofrinho == Cofrinho.FORA) emptyArray() else arrayOf<Any>(g.cofrinho)),
        )
        fun guardado(prefixo: String, e: EstadoGuardado) {
            e.valor?.let { linha(prefixo + "guardado", it.centavos, it.ms) }
            e.dias.forEach { (dia, como) -> linha(prefixo + "guardado-dia", dia, como) }
            e.fora.forEach { linha(prefixo + "guardado-fora", it) }
            e.datas.forEach { (marca, jaEstava) -> linha(prefixo + "guardado-data", marca, jaEstava) }
            e.nomes.forEach { (nome, sim) -> linha(prefixo + "guardado-nome", b64(nome), sim) }
            if (e.naoLidas || e.semConferencia) linha(prefixo + "guardado-leitura", e.naoLidas, e.semConferencia)
        }
        fun saldo(prefixo: String, e: EstadoSaldo) {
            e.digitado?.let { linha(prefixo + "saldo", it.centavos, it.ms) }
            e.extrato?.let { linha(prefixo + "saldo-extrato", it.centavos, it.de, it.ate, it.ms) }
            if (e.extratoSemUso) linha(prefixo + "saldo-sem-uso")
            if (e.limiteMs > 0) linha(prefixo + "saldo-limite", e.limiteMs)
            e.pares.forEach { (aviso, p) -> linha(prefixo + "saldo-par", aviso, p.par, p.dia, p.ms, p.linha) }
            e.itau?.let { linha(prefixo + "fatura-itau", it.diaQueVence, it.fechada ?: "", it.aberta ?: "", it.ms) }
            e.cartoes.forEach { (codigo, nome) -> linha(prefixo + "fatura-cartao", codigo, b64(nome)) }
            e.faturas.forEach { linha(prefixo + "fatura", it.codigo, it.cartao, it.vence, it.total, it.restoDe, b64(it.categoria), it.ms) }
            e.porFora.forEach { linha(prefixo + "fatura-fora", it.id, it.fatura, it.dia, it.centavos, it.saiuDaConta, it.ms) }
            e.nomes.forEach { linha(prefixo + "fatura-nome", b64(it)) }
            e.encerrados.forEach { linha(prefixo + "fatura-encerrado", it) }
        }
        fun saido(prefixo: String, g: Gasto) =
            if (g.temCodigo) gasto(prefixo + "saido", g) else linha(prefixo + "esquecido", g.ms, g.especie, g.sinal, g.centavos)
        linha("livro", 1)
        linha("inicio", inicioMs)
        linha("regras", regras)
        if (ultimaVez > 0) linha("vez", ultimaVez)
        if (ultimoLembrete.isNotEmpty()) linha("lembrete", ultimoLembrete)
        if (erro.isNotEmpty()) linha("erro", erro)
        criadas.values.forEach { linha("propria", it.codigo, b64(it.nome), it.criadaMs, it.destino) }
        memoria.values.forEach { lugar("lugar", it) }
        doExtrato.forEach { (marca, entrou) -> linha("extrato", marca, entrou) }
        repetidos.forEach { (aviso, linha) -> linha("repetido", aviso, linha) }
        esquecidos.forEach { saido("", it) }
        gastos.values.forEach { gasto("gasto", it) }
        if (ordemMs > 0) linha("ordem-ms", ordemMs)
        if (envioMs > 0) linha("envio-ms", envioMs)
        ordens.values.forEach { gasto("ordem", it) }
        naoVoltam.forEach { (id, ms) -> linha("nao-volta", id, ms) }
        escolhidas.forEach { (marca, e) -> linha("escolhida", marca, b64(e.categoria), b64(e.reembolsoDe), e.grupo, e.fatura) }
        paraDepois.forEach { linha("depois", b64(it)) }
        vistasParaDivisao.forEach { linha("divisao-vista", it) }
        guardado("", guardado)
        saldo("", saldo)
        linhasDeFatura.values.forEach { gasto("fatura-linha", it) }
        // Cada "apagamento" abre uma cópia; as linhas "ap-" seguintes são dela.
        apagamentos.forEach { a ->
            linha("apagamento", a.emMs, a.tudo)
            a.gastos.forEach { gasto("ap-gasto", it) }
            a.saidos.forEach { saido("ap-", it) }
            a.marcas.forEach { (marca, entrou) -> linha("ap-extrato", marca, entrou) }
            a.repetidos.forEach { (aviso, linha) -> linha("ap-repetido", aviso, linha) }
            a.lugares.forEach { lugar("ap-lugar", it) }
            guardado("ap-", a.guardado)
            saldo("ap-", a.saldo)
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
        /** O que o script guarda no lugar do nome do cartão. */
        const val FATURA_NO_SCRIPT = "Fatura de outro cartão"
        /** Depois de qualquer dia. */
        const val SEM_FIM = "9999-12-31"
        private const val DIA_MS = 86_400_000L
        private const val MEIO_DIA_MS = 12 * 3_600_000L
        /** Uma fatura fecha poucos dias antes de vencer: um Pix mais velho que isto não é dela. */
        private const val DIAS_ANTES_DE_VENCER = 20L
        /** Do "Já paguei" sem fatura até o vencimento da que ele pode ter pagado. */
        private const val DIAS_DO_SOLTO = 45L
        private const val TAMANHO_QUEM = 60
        const val TAMANHO_CARTAO = 30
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
            c[1], c[2].toLong(), Especie.valueOf(c[3]), ResumoAviso.Sinal.valueOf(c[4]), c[5].toLong(), de64(c[6]), c[7].toInt().also { require(it > 0) },
            c[8].toLong(), de64(c[9]), de64(c[10]), de64(c[11]), Origem.valueOf(c[12]), c[13].toBooleanStrict(), c[14], c[15].toBooleanStrict(),
            ResumoAviso.Sinal.valueOf(c[16]), c[17].toLong(), c.getOrNull(18)?.toLong() ?: 0L, c.getOrNull(19) == "true",
            c.getOrNull(20)?.let { Cofrinho.valueOf(it) } ?: Cofrinho.FORA, c.getOrNull(21) ?: "",
        )
        private fun lerLugar(c: List<String>) = Lugar(de64(c[1]), de64(c[2]), de64(c[3]), c[4].toBooleanStrict())
        private fun lerPropria(c: List<String>) = Propria(c[1].also { require(Proprias.ehCodigo(it)) }, de64(c[2]).also { require(it.isNotBlank()) }, c[3].toLong(), c.getOrNull(4) ?: "")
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

        private fun lerSaldo(e: EstadoSaldo, nome: String, c: List<String>): EstadoSaldo = when (nome) {
            "saldo" -> e.copy(digitado = SaldoDigitado(c[1].toLong(), c[2].toLong()))
            "saldo-extrato" -> e.copy(extrato = SaldoDoExtrato(c[1].toLong(), dia(c[2]), dia(c[3]), c[4].toLong()))
            "saldo-sem-uso" -> e.copy(extratoSemUso = true)
            "saldo-limite" -> e.copy(limiteMs = c[1].toLong())
            "saldo-par" -> e.copy(pares = e.pares + (c[1] to ParDoAviso(Par.valueOf(c[2]), dia(c[3]), c[4].toLong(), c.getOrNull(5).orEmpty())))
            "fatura-itau" -> e.copy(itau = FaturaItau(c[1].toInt().also { require(it in 1..31) }, c[2].toLongOrNull(), c[3].toLongOrNull(), c[4].toLong()))
            "fatura-cartao" -> e.copy(cartoes = e.cartoes + (c[1] to de64(c[2])))
            "fatura" -> e.copy(faturas = e.faturas + FaturaOutra(c[1], c[2], dia(c[3]), c[4].toLong().also { require(it > 0) }, c[5], de64(c[6]), c[7].toLong()))
            "fatura-fora" -> e.copy(porFora = e.porFora + PagamentoPorFora(c[1], c[2], dia(c[3]), c[4].toLong(), c[5].toBooleanStrict(), c[6].toLong()))
            "fatura-nome" -> e.copy(nomes = e.nomes + de64(c[1]))
            "fatura-encerrado" -> e.copy(encerrados = e.encerrados + c[1])
            else -> e
        }
        /** Uma data que não existe derrubaria toda conta: a linha dela é que cai ([deTexto]). */
        private fun dia(t: String): String = java.time.LocalDate.parse(t).toString()
        private fun ehDoSaldo(nome: String) = nome.startsWith("saldo") || nome.startsWith("fatura")

        /** Uma linha estragada é ignorada sozinha; o resto do caderno continua valendo. */
        fun deTexto(texto: String): LivroCategorias = LivroCategorias().apply {
            // O caderno de antes da 0.15.0 não diz que regras seguiu.
            if (texto.isNotEmpty()) regras = 1
            texto.lineSequence().forEach { linha -> runCatching { ler(linha.split('\t')) } }
            // Se a linha de uma fatura se perdeu, o que a pagava volta para os cards.
            gastos.replaceAll { _, g -> semFaturaPerdida(g).let { if (it === g) g else mudou(it) } }
        }

        private fun LivroCategorias.ler(c: List<String>) {
            when (c[0]) {
                "inicio" -> inicioMs = c[1].toLong()
                "vez" -> ultimaVez = c[1].toLong()
                "lembrete" -> ultimoLembrete = c[1]
                "erro" -> anotarErro(c[1])
                "propria" -> lerPropria(c).let { criadas[it.codigo] = it }
                "lugar" -> lerLugar(c).let { memoria[it.chave] = it }
                "extrato" -> doExtrato[c[1]] = c[2].toBooleanStrict()
                "repetido" -> repetidos[c[1]] = c[2]
                "esquecido" -> esquecidos.add(lerEsquecido(esquecidos.size, c))
                "saido" -> esquecidos.add(lerGasto(c))
                "gasto" -> lerGasto(c).let { gastos[it.id] = it }
                "ordem-ms" -> ordemMs = c[1].toLong()
                "envio-ms" -> envioMs = c[1].toLong()
                "ordem" -> lerGasto(c).let { ordens[it.id] = it }
                "nao-volta" -> naoVoltam[c[1]] = c[2].toLong()
                "escolhida" -> escolhidas[c[1]] = Escolhida(de64(c[2]), de64(c[3]), c.getOrNull(4) == "true", c.getOrNull(5) ?: "")
                "depois" -> paraDepois.add(de64(c[1]))
                "divisao-vista" -> vistasParaDivisao.add(c[1])
                "regras" -> regras = c[1].toInt()
                "apagamento" -> apagamentos.add(Apagamento(c[1].toLong(), c[2].toBooleanStrict()))
                "ap-gasto" -> apagamentos.last().gastos.add(lerGasto(c))
                "ap-saido" -> apagamentos.last().saidos.add(lerGasto(c))
                "ap-esquecido" -> apagamentos.last().saidos.let { it.add(lerEsquecido(it.size, c)) }
                "ap-extrato" -> apagamentos.last().marcas[c[1]] = c[2].toBooleanStrict()
                "ap-repetido" -> apagamentos.last().repetidos[c[1]] = c[2]
                "ap-lugar" -> apagamentos.last().lugares.add(lerLugar(c))
                "fatura-linha" -> lerGasto(c).let { linhasDeFatura[it.id] = it }
                else -> if (ehDoSaldo(c[0])) saldo = lerSaldo(saldo, c[0], c)
                else if (ehDoSaldo(c[0].removePrefix("ap-"))) apagamentos.last().let { it.saldo = lerSaldo(it.saldo, c[0].removePrefix("ap-"), c) }
                else if (c[0].startsWith("ap-guardado")) apagamentos.last().let { it.guardado = lerGuardado(it.guardado, c[0].removePrefix("ap-"), c) } else guardado = lerGuardado(guardado, c[0], c)
            }
        }
    }
}
