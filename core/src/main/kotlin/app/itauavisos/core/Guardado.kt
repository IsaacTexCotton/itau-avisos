package app.itauavisos.core

import java.time.LocalDate

/**
 * Quanto está guardado nos cofrinhos do Itaú (docs/superpowers/specs/2026-12-28-guardado-design.md). O Itaú não avisa o cofrinho, e o extrato
 * traz o dinheiro indo e voltando, mas não o saldo dele: a conta parte do valor que o Isaac digitou e soma o que veio depois. O rendimento só
 * entra quando ele corrige o valor. Na dúvida, o app pergunta; nada soma nem fica de fora calado.
 */

/** O que uma linha do extrato tem a ver com o cofrinho. [NAO]: ele respondeu que não é. */
enum class Cofrinho { FORA, TALVEZ, SIM, NAO }

object MarcaDoCofrinho {
    private const val COFRINHO = "cofrinho"
    /** O que só muda o dinheiro de lugar. */
    private val MUDA = PlanoExtrato.MUDA_DE_LUGAR + "resgate"
    /** Uma palavra fora daqui (IR, tarifa, rendimento, um nome), e o app pergunta. */
    private val PERMITIDAS = MUDA + PlanoExtrato.JUNTO_DE_MUDAR + setOf("saida", "entrada")
    private val reGuardar = Regex("guardad|guardar|retirad|retirar|aplic(?!ativ)|resgat|invest|cdb")

    fun de(tipo: String, descricao: String, especie: Especie, fatura: Boolean): Cofrinho {
        val tudo = letras("$tipo $descricao")
        return when {
            fatura || especie == Especie.COMPRA || "compra" in letras(tipo) -> Cofrinho.FORA
            COFRINHO in tudo -> if (soMuda(tudo.replaceFirst(Regex("${COFRINHO}s?"), ""))) Cofrinho.SIM else Cofrinho.TALVEZ
            especie == Especie.OUTRO && letras(tipo).let { reGuardar.containsMatchIn(it) && !it.startsWith("rend") } -> Cofrinho.TALVEZ
            else -> Cofrinho.FORA
        }
    }

    private fun letras(t: String) = LeituraAviso.normalizar(t).filter { it.isLetter() }

    /** [t] é feito só de palavras permitidas, com uma de mudar de lugar. As palavras podem vir coladas no PDF. */
    private fun soMuda(t: String): Boolean {
        // Para cada tamanho do começo: null não dá para formar; true se já usou uma palavra de mudar de lugar.
        val ate = arrayOfNulls<Boolean>(t.length + 1).also { it[0] = false }
        for (i in t.indices) {
            val antes = ate[i] ?: continue
            for (p in PERMITIDAS) if (t.startsWith(p, i)) ate[i + p.length] = antes || p in MUDA || ate[i + p.length] == true
        }
        return ate[t.length] == true
    }
}

/** O total que ele viu no Itaú, e quando digitou. */
data class ValorGuardado(val centavos: Long, val ms: Long) {
    val dia: String get() = Horas.dia(ms)
}

/**
 * O que os extratos dizem de um dia. [CONFERIDO]: bate com o saldo. [COBERTO]: está no extrato, sem saldo para comparar; vale até outro extrato
 * mostrar que não bate.
 */
enum class DiaDoExtrato {
    CONFERIDO, NAO_BATE, COBERTO;

    /** Bateu com o saldo uma vez, vale; se não, a prova de que não bate vence quem só estava no extrato. Não importa quem veio antes. */
    internal fun com(outro: DiaDoExtrato?) = if (outro == null) this else minOf(this, outro)
}

/**
 * Os dias que um extrato cobre: de [de] a [ate], os dois inclusive. O dia em que ele foi tirado fica fora, porque ainda pode haver movimento.
 * [provados]: entre estes dias, o que não está em [abertos] bate com o saldo. [semConferencia]: o saldo não diz nada das linhas do cofrinho.
 */
data class CoberturaExtrato(
    val de: String, val ate: String, val abertos: Set<String> = emptySet(), val naoLidas: Boolean = false, val semConferencia: Boolean = false,
    val provados: ClosedRange<String>? = null,
) {
    /** Colocar este extrato sem nenhuma linha nova ajuda a conta de [p]. */
    fun serve(p: PainelGuardado): Boolean = p.valor != null && dias().any { it >= p.valor.dia && it !in abertos }

    internal fun dias(): Sequence<String> = LocalDate.parse(ate).let { fim -> generateSequence(LocalDate.parse(de)) { it.plusDays(1) }.takeWhile { it <= fim }.map { it.toString() } }

    companion object {
        internal fun de(e: Extrato, conferido: ConferenciaExtrato.Conferido, hoje: String): CoberturaExtrato {
            val lidos = e.linhas.map { it.dia }
            val de = e.periodo?.first ?: lidos.min()
            val ate = e.periodo?.second ?: lidos.max()
            // Uma emissão depois de hoje foi lida errado.
            val emissao = e.emissao?.takeIf { it <= hoje }
            fun vespera(d: String) = LocalDate.parse(d).minusDays(1).toString()
            // Sem saber quando ele foi tirado, o período escrito pode terminar num dia que ainda não tinha chegado: só vale o que as linhas mostram.
            val completo = minOf(vespera(emissao ?: hoje), vespera(hoje), if (emissao != null && e.periodo != null) ate else vespera(lidos.max()))
            val abertos = (conferido.naoFecham + conferido.faltaCofrinho).flatMap { t -> CoberturaExtrato(t.de, t.ate).dias().toList() }.toSet()
            val provados = if (conferido.fecham.isEmpty()) null else conferido.fecham.min()..conferido.fecham.max()
            return CoberturaExtrato(de, completo, abertos, e.naoLidas > 0, conferido.semCofrinho || conferido.fecham.isEmpty(), provados)
        }
    }
}

/** O que o caderno guarda para a conta. Nunca muda por dentro: cada ação troca por outro, e a cópia do Desfazer é o próprio objeto. */
data class EstadoGuardado(
    val valor: ValorGuardado? = null,
    /** Só do dia digitado em diante. */
    val dias: Map<String, DiaDoExtrato> = emptyMap(),
    /** Os dias em que uma linha que pode ser do cofrinho estava no extrato e não entrou. */
    val fora: Set<String> = emptySet(),
    /** Começo do código da linha: ela já estava no [valor] digitado? Só vale para ele. */
    val datas: Map<String, Boolean> = emptyMap(),
    /** Nome da linha, como [chaveDoNome]: é de cofrinho? */
    val nomes: Map<String, Boolean> = emptyMap(),
    val naoLidas: Boolean = false,
    val semConferencia: Boolean = false,
) {
    fun digitar(v: ValorGuardado) = EstadoGuardado(valor = v, nomes = nomes)

    /** [comLinha]: os dias em que este extrato tem linha que pode ser do cofrinho. [deixados]: aqueles em que alguma não está no caderno. */
    internal fun conferir(c: CoberturaExtrato, comLinha: Set<String>, deixados: Set<String>): EstadoGuardado {
        val v = valor ?: return this
        val novos = LinkedHashMap(dias)
        for (d in c.dias().filter { it >= v.dia }) {
            novos[d] = (if (d in c.abertos) DiaDoExtrato.NAO_BATE else if (c.provados != null && d in c.provados) DiaDoExtrato.CONFERIDO else DiaDoExtrato.COBERTO).com(novos[d])
        }
        // Este extrato mostrou a linha de novo e nada faltou, ou cobre o dia inteiro e ela não existe: o aviso sai.
        val resolvidos = comLinha + c.dias().filter { it !in c.abertos }
        return copy(dias = novos, fora = fora - resolvidos + deixados.filter { it >= v.dia }, naoLidas = naoLidas || c.naoLidas, semConferencia = semConferencia || c.semConferencia)
    }

    /** O dia do extrato apagado já não vale; as respostas e o valor ficam. */
    internal fun semExtrato() = copy(dias = emptyMap(), fora = emptySet(), naoLidas = false, semConferencia = false)

    /** Depois do Desfazer: [antes] é o de antes do apagamento. O valor digitado depois dele é o que fica. */
    internal fun devolver(antes: EstadoGuardado): EstadoGuardado {
        val v = valor
        if (v == null) return antes.copy(nomes = antes.nomes + nomes)
        // As linhas de antes voltaram: o que ficou de fora de um extrato depois de apagar já está no caderno.
        val deAntes = antes.dias.filterKeys { it >= v.dia }
        return copy(
            dias = deAntes + dias.mapValues { (d, como) -> como.com(deAntes[d]) }, fora = antes.fora.filter { it >= v.dia }.toSet() + fora.filter { it !in deAntes }, datas = (if (antes.valor == v) antes.datas else emptyMap()) + datas, nomes = antes.nomes + nomes,
            naoLidas = naoLidas || antes.naoLidas, semConferencia = semConferencia || antes.semConferencia,
        )
    }

    companion object {
        /** Depois do dia digitado, por quantos dias uma linha pode ser de algo feito antes: noite, fim de semana e feriado somam até cinco. */
        const val DIAS_DE_DUVIDA = 5L

        /** O banco às vezes escreve a data depois do nome: sem ela, ou o app perguntaria a cada extrato. */
        private val reDataNoFim = Regex("""\s*\d{1,2}/\d{1,2}(/\d{2,4})?$""")

        internal fun chaveDoNome(g: Gasto) = g.especie.name.lowercase() + ":" + LeituraAviso.normalizar(g.quem).trim().let { n -> n.replace(reDataNoFim, "").ifBlank { n } }
    }
}

/** Um movimento que entrou na conta. Positivo: guardou. */
data class MovimentoGuardado(val id: String, val dia: String, val centavos: Long)

sealed class PerguntaGuardado {
    abstract val dia: String
    abstract val centavos: Long

    /** É de um cofrinho? Uma pergunta por nome. [nosGastos]: hoje ela conta como gasto ou recebimento, e o sim tira. */
    data class Nome(val ids: List<String>, val quem: String, val especie: Especie, override val dia: String, override val centavos: Long, val nosGastos: Boolean = false) : PerguntaGuardado()
    /** Já estava no valor que ele digitou? */
    data class Data(val id: String, override val dia: String, override val centavos: Long) : PerguntaGuardado()
}

enum class MotivoDaFalta { EXTRATO, NAO_BATE }

/** Um pedaço sem conferir, com dia conferido depois dele. */
data class FaltaGuardado(val de: String, val ate: String, val motivo: MotivoDaFalta)

/** Tudo o que a linha da primeira tela e a tela Guardado mostram, ainda sem texto ([TextosGuardado]). */
data class PainelGuardado(
    val valor: ValorGuardado? = null,
    /** Null sem valor digitado. */
    val total: Long? = null,
    /** Do mais antigo ao mais novo. */
    val movimentos: List<MovimentoGuardado> = emptyList(),
    /** Do mais novo ao mais antigo. */
    val perguntas: List<PerguntaGuardado> = emptyList(),
    /** O último dia conferido sem falta no caminho. Null se nenhum extrato passou do dia digitado. */
    val ate: String? = null,
    /** Quantos movimentos da conta são de depois de [ate]. */
    val depois: Int = 0,
    val falta: FaltaGuardado? = null,
    /** Dias em que ele deixou de fora uma linha que pode ser do cofrinho. */
    val deixados: List<String> = emptyList(),
    /** Movimentos do cofrinho que ele pôs noutra categoria. */
    val emOutraCategoria: Int = 0,
    /** Quantas perguntas ele já respondeu: sobre nomes, e sobre movimentos perto do dia digitado. */
    val respostas: Int = 0,
    val soRetiradas: Boolean = false,
    val linhasNaoLidas: Boolean = false,
    val semConferencia: Boolean = false,
    /** O dia digitado ainda não chegou: o relógio do celular mudou. */
    val noFuturo: Boolean = false,
) {
    val abaixoDeZero: Boolean get() = total != null && total < 0
    /** O número pode estar errado, e a primeira tela diz. */
    val confira: Boolean get() = abaixoDeZero || noFuturo || falta != null || perguntas.isNotEmpty() || deixados.isNotEmpty() || emOutraCategoria > 0
}

internal object ContaGuardado {
    /** [linhas]: as do extrato que estão no caderno, inclusive as que a lista já esqueceu. */
    fun montar(e: EstadoGuardado, linhas: List<Gasto>, hoje: String): PainelGuardado {
        val v = e.valor ?: return PainelGuardado(respostas = e.nomes.size + e.datas.size)
        val limite = LocalDate.parse(v.dia).plusDays(EstadoGuardado.DIAS_DE_DUVIDA).toString()
        val desde = linhas.filter { it.importadoMs > 0 && Horas.dia(it.ms) >= v.dia }.sortedBy { it.ms }

        // O que já estava no app quando ele digitou está no valor que ele viu: nem pergunta.
        val nomes = desde.filter { podeSer(it) && it.importadoMs > v.ms }.groupBy { EstadoGuardado.chaveDoNome(it) }.values
            .map { g -> PerguntaGuardado.Nome(g.map { it.id }, g.last().quem, g.last().especie, Horas.dia(g.last().ms), g.sumOf { emReais(it) }, g.any { it.categoria != Categorias.E_MEU }) }
        val datas = ArrayList<PerguntaGuardado>()
        val movimentos = ArrayList<MovimentoGuardado>()
        val doCofrinho = desde.filter { it.cofrinho == Cofrinho.SIM }
        for (g in doCofrinho.filter { it.categoria == Categorias.E_MEU }) {
            val dia = Horas.dia(g.ms)
            val duvida = g.importadoMs > v.ms && dia <= limite
            val resposta = e.datas[g.id.take(LivroCategorias.TAMANHO_MARCA)]
            if (duvida && resposta == null) datas.add(PerguntaGuardado.Data(g.id, dia, emReais(g)))
            val jaEstava = if (duvida) resposta ?: (dia == v.dia) else g.importadoMs <= v.ms
            if (!jaEstava) movimentos.add(MovimentoGuardado(g.id, dia, emReais(g)))
        }

        val conferidos = e.dias.filterValues { it != DiaDoExtrato.NAO_BATE }.keys
        val ultimo = conferidos.filter { it > v.dia }.maxOrNull()
        // O próprio dia digitado também precisa estar num extrato: o que ele fez mais tarde naquele dia não estava no valor.
        val buraco = if (ultimo == null) null else CoberturaExtrato(v.dia, ultimo).dias().firstOrNull { it !in conferidos }
        val falta = buraco?.let { b ->
            val motivo = motivoDe(e.dias[b])
            val dias = CoberturaExtrato(b, ultimo!!).dias().takeWhile { it !in conferidos && motivoDe(e.dias[it]) == motivo }
            FaltaGuardado(b, dias.last(), motivo)
        }
        val ate = if (buraco == null) ultimo else LocalDate.parse(buraco).minusDays(1).toString().takeIf { it > v.dia }
        return PainelGuardado(
            valor = v, total = v.centavos + movimentos.sumOf { it.centavos }, movimentos = movimentos,
            perguntas = (nomes + datas).sortedByDescending { it.dia }, ate = ate, depois = movimentos.count { it.dia > (ate ?: v.dia) }, falta = falta,
            deixados = e.fora.sorted(), emOutraCategoria = doCofrinho.count { it.categoria != Categorias.E_MEU },
            respostas = e.nomes.size + e.datas.size, soRetiradas = movimentos.isNotEmpty() && movimentos.all { it.centavos < 0 }, linhasNaoLidas = e.naoLidas, semConferencia = e.semConferencia,
            noFuturo = v.dia > hoje,
        )
    }

    /** Falta ele dizer se é de cofrinho: a linha que fala de guardar, ou a que o app não conhece e ele disse que é dele. */
    fun podeSer(g: Gasto): Boolean = g.importadoMs > 0 && g.quem.isNotEmpty() && (g.cofrinho == Cofrinho.TALVEZ ||
        (g.cofrinho == Cofrinho.FORA && g.especie == Especie.OUTRO && g.categoria == Categorias.E_MEU && g.eleEscolheu))

    private fun motivoDe(d: DiaDoExtrato?) = if (d == DiaDoExtrato.NAO_BATE) MotivoDaFalta.NAO_BATE else MotivoDaFalta.EXTRATO

    private fun emReais(g: Gasto) = if (g.sinal == ResumoAviso.Sinal.SAIDA) g.centavos else -g.centavos
}

/** O que uma resposta mudou, para o Desfazer da tela Guardado. */
class RespostaGuardado internal constructor(
    internal val gastos: Map<String, Gasto>, internal val depois: Map<String, Gasto>, internal val antes: EstadoGuardado, internal val estadoDepois: EstadoGuardado,
)

/** As frases da linha da primeira tela e da tela Guardado. */
object TextosGuardado {
    /** O valor (ou a ação) e o apoio embaixo do nome. */
    fun linha(p: PainelGuardado): Pair<String, String> {
        val v = p.valor ?: return "Digitar" to "quanto você tem nos cofrinhos"
        val apoio = when {
            p.abaixoDeZero -> "confira: deu menos que zero"
            p.noFuturo -> "confira: a data do celular mudou"
            p.falta?.motivo == MotivoDaFalta.EXTRATO -> "confira: falta extrato"
            p.falta?.motivo == MotivoDaFalta.NAO_BATE -> "confira: um dia não bate"
            p.perguntas.isNotEmpty() -> "${p.perguntas.size} para conferir"
            p.confira -> "confira: ficou movimento de fora"
            else -> "nos cofrinhos, " + ateQuando(p, v)
        }
        return (if (p.abaixoDeZero) "Corrigir" else TextosGastos.reais(p.total!!)) to apoio
    }

    fun ateQuando(p: PainelGuardado, v: ValorGuardado): String =
        (p.ate?.let { "até " + curto(it) } ?: ("digitado em " + curto(v.dia))) + if (p.depois > 0) " e ${p.depois} movimento${if (p.depois == 1) "" else "s"} depois" else ""

    /** O que pode deixar o número errado, na ordem do que mais pesa. As perguntas têm lugar próprio. */
    fun avisos(p: PainelGuardado): List<String> = listOfNotNull(
        if (p.abaixoDeZero) "A conta deu menos que zero: falta algum movimento. Corrija o valor." else null,
        if (p.noFuturo) "O valor foi digitado num dia que ainda não chegou. Confira a data do celular e corrija o valor." else null,
        p.falta?.let { f ->
            val dias = if (f.de == f.ate) curto(f.de) else curto(f.de) + " a " + curto(f.ate)
            val plural = f.de != f.ate
            when (f.motivo) {
                MotivoDaFalta.EXTRATO -> "Falta o extrato de $dias. O que você guardou ou retirou ${if (plural) "nesses dias" else "nesse dia"} pode não estar na conta. Coloque o extrato ou corrija o valor."
                MotivoDaFalta.NAO_BATE -> (if (plural) "Os dias $dias não batem" else "O dia $dias não bate") + " com o saldo do extrato. Pode faltar ali um movimento do cofrinho. Coloque um extrato que comece antes e termine depois, ou corrija o valor."
            }
        },
        if (p.deixados.isEmpty()) null else "Um movimento que pode ser do cofrinho ficou fora do extrato em " + p.deixados.joinToString(", ") { curto(it) } +
            ". Coloque o extrato de novo e marque a linha (se o dia não bate com o saldo, libere o dia antes), ou corrija o valor.",
        when (p.emOutraCategoria) {
            0 -> null
            1 -> "1 movimento do cofrinho não está em É meu, por isso ficou fora da conta. Troque na Lista de gastos."
            else -> "${p.emOutraCategoria} movimentos do cofrinho não estão em É meu, por isso ficaram fora da conta. Troque na Lista de gastos."
        },
    )

    /** O que ele precisa saber, sem que o número esteja errado. */
    fun observacoes(p: PainelGuardado): List<String> = listOfNotNull(
        if (p.soRetiradas) "Só achei retiradas no extrato. Se você guardou dinheiro, o app pode não ter reconhecido o nome: procure na Lista de gastos e escolha É meu, ou corrija o valor." else null,
        if (p.linhasNaoLidas) "O extrato tinha linhas que o app não conseguiu ler. Elas não estão na conta." else null,
        if (p.semConferencia) "O saldo do extrato não confere as linhas do cofrinho. De vez em quando, compare o total com o do Itaú." else null,
    )

    fun pergunta(q: PerguntaGuardado, p: PainelGuardado): String = when (q) {
        is PerguntaGuardado.Nome -> {
            val vezes = if (q.ids.size == 1) " em ${curto(q.dia)}" else ", em ${q.ids.size} vezes, a última em ${curto(q.dia)}"
            comSinal(q.centavos) + vezes + ": \"" + NomeDoLugar.bonito(q.quem) + "\". É de um cofrinho? Ainda não está na conta." + if (q.nosGastos) " Se for, sai de Gastei ou Recebi." else ""
        }
        is PerguntaGuardado.Data -> "Você ${if (q.centavos < 0) "retirou" else "guardou"} ${TextosGastos.reais(kotlin.math.abs(q.centavos))}, com data de ${curto(q.dia)} no extrato. Foi antes ou depois de digitar o valor, em ${curto(p.valor!!.dia)}?"
    }

    fun movimento(m: MovimentoGuardado): Pair<String, String> = (curto(m.dia) + " · " + if (m.centavos < 0) "Retirou" else "Guardou") to comSinal(m.centavos)

    /** O que o valor novo tem a mais ou a menos. Null na primeira vez. */
    fun diferenca(p: PainelGuardado, novo: Long): String? = p.total?.let { if (novo == it) "nenhuma" else comSinal(novo - it) }

    /** Rendimento só explica dinheiro a mais. */
    fun porQueDifere(p: PainelGuardado, novo: Long): String = when {
        novo == p.total -> "Igual ao que o app calculava."
        novo > (p.total ?: 0) -> "Pode ser rendimento, ou algo que ainda não veio no extrato. Não entra em Gastei nem em Recebi."
        else -> "Pode ser algo que ainda não veio no extrato, ou uma linha que não era do cofrinho. Não entra em Gastei nem em Recebi."
    }

    fun comSinal(c: Long) = (if (c < 0) "- " else "+ ") + TextosGastos.reais(kotlin.math.abs(c))
    fun curto(dia: String) = dia.substring(8, 10) + "/" + dia.substring(5, 7)
}
