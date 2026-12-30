package app.itauavisos.core

import java.time.LocalDate
import java.time.YearMonth

/** Um pagamento, na lista da fatura. [id]: o do gasto, ou o do "Já paguei" ([porFora]). */
data class PagamentoDaFatura(val id: String, val dia: String, val nome: String, val centavos: Long, val porFora: Boolean)

/** Uma fatura de outro cartão, com o que já foi pago. Tudo é refeito dos gastos que estão na categoria Fatura. */
data class SituacaoFatura(
    val fatura: FaturaOutra, /** O do cartão. */ val nome: String, val pagamentos: List<PagamentoDaFatura>,
    /** O que faltou pagar da anterior e está dentro desta. */
    val dentro: Long = 0,
    /** Quando o que falta desta passou para a seguinte: o vencimento dela. */
    val passouPara: String? = null,
) {
    val pago: Long get() = pagamentos.sumOf { it.centavos }
    /** Do total que está escrito na fatura. */
    val resto: Long get() = maxOf(0, fatura.total - pago)
    /** O que ela ainda tira do Livre. */
    val falta: Long get() = if (passouPara == null) resto else 0
    val aMais: Long get() = maxOf(0, pago - fatura.total)
    val aberta: Boolean get() = falta > 0
    /** O que ela põe no Gastei: sem o resto da anterior, que já contou lá. */
    val gasto: Long get() = maxOf(0, fatura.total - dentro)
}

/** Por que o alto mostra só o que há na conta. */
enum class FaltaFatura { ITAU_VAZIA, ITAU_NOVA, OUTRA_NOVA }

/** Um aviso que pode já estar no saldo do extrato. [achou]: o extrato tem uma linha com o mesmo valor, com outro nome. */
data class PerguntaSaldo(val id: String, val nome: String, val dia: String, val centavos: Long, val entrou: Boolean, val achou: Boolean)

/** De onde o número vem. [saiu] e [soNoExtrato] são o que desconta; [entrou], o que soma. */
data class PartesDaConta(
    val partida: Long = 0, val doExtrato: Boolean = false, val partidaDia: String = "", val partidaMs: Long = 0,
    val saiu: Long = 0, val entrou: Long = 0, val soNoExtrato: Long = 0, val porFora: Long = 0,
    val itauDigitada: Long = 0, val itauDepois: Long = 0, val itauPaga: Long = 0,
)

/**
 * O que falta pagar e só vence depois de o mês virar: ainda não sai do Livre. [fatura]: o código dela, vazio na do Itaú, que pode ter uma por vencimento. [centavos] negativo: um estorno
 * que só vem na fatura seguinte, e que não baixa a de agora.
 */
data class FaturaQueEspera(val fatura: String, val vence: String, val centavos: Long)

/** Tudo o que a primeira tela e as telas do Livre mostram, ainda sem texto ([TextosLivre]). */
data class PainelLivre(
    val digitado: SaldoDigitado? = null,
    val naConta: Long = 0,
    /** Null: ele não digitou, ou a que digitou ficou velha. */
    val itau: Long? = null,
    val outras: Long = 0,
    val falta: FaltaFatura? = null,
    /** O cartão que pede fatura nova. */
    val cartao: String = "",
    val partes: PartesDaConta = PartesDaConta(),
    /** O último dia que ele conferiu, digitando ou com um extrato. */
    val conferidoEm: String = "",
    /** Quanto o Livre sobe se o Pix que espera categoria pagou a fatura aberta. */
    val podeSubir: Long = 0,
    val perguntas: List<PerguntaSaldo> = emptyList(),
    /** O Itaú avisou que a conta entrou no limite, e a conta do app não chegou lá. */
    val limiteNaoBate: Boolean = false,
    val extratoSemUso: Boolean = false,
    /** O relógio do celular mudou. */
    val noFuturo: Boolean = false,
    /** O extrato trouxe um pagamento da fatura do Itaú que pode ser de antes de ele digitar. */
    val itauDuvidosa: Boolean = false,
    /** Da que vence antes à que vence depois. */
    val esperam: List<FaturaQueEspera> = emptyList(),
    /** O dia em que o mês do Livre vira ([MesDoLivre]). */
    val viraEm: String = "",
) {
    /** Tudo o que falta pagar, até o que ainda não desconta. */
    val faturas: Long get() = (itau ?: 0) + outras
    /** O que já sai do Livre: o que vence antes de o mês virar ([MesDoLivre]) e o que já venceu. */
    val descontadas: Long get() = faturas - esperam.sumOf { it.centavos }
    /** Null: o alto mostra "Na conta". */
    val livre: Long? get() = if (digitado == null || falta != null || itau == null) null else naConta - descontadas
    val confira: Boolean get() = perguntas.isNotEmpty() || limiteNaoBate || extratoSemUso || noFuturo || itauDuvidosa
}

/**
 * Até quando vai o mês do Livre: a fatura que vence antes já desconta, e a que vence nesse dia ou depois espera (pedido do Isaac, 29/12/2026). Só esta
 * função decide.
 */
internal object MesDoLivre {
    /** O próximo dia do salário depois de [hoje]. Se ele atrasa, o mês vira no dia esperado: na dúvida, desconta. Sem salário no app, o dia 1. */
    fun vira(gastos: Collection<Gasto>, hoje: String): String {
        var ultimo: String? = null
        // Como no script: um acerto a menos de 20 dias do salário não abre outro mês.
        gastos.filter { it.categoria == Categorias.SALARIO }.map { Horas.dia(it.ms) }.filter { it <= hoje }.sorted().forEach { d -> if (ultimo.let { it == null || diasEntre(it, d) >= DIAS_ENTRE_SALARIOS }) ultimo = d }
        return vencimentos(ultimo?.takeLast(2)?.toInt() ?: 1, hoje).first { it > hoje }
    }

    /** O dia [diaDoMes] em cada mês, do mês de [desde] em diante. No mês curto, o último dia. */
    fun vencimentos(diaDoMes: Int, desde: String): Sequence<String> =
        generateSequence(YearMonth.parse(desde.take(7))) { it.plusMonths(1) }.map { it.atDay(minOf(diaDoMes, it.lengthOfMonth())).toString() }

    private const val DIAS_ENTRE_SALARIOS = 20
}

internal object ContaFatura {
    /**
     * Quanto de cada fatura ainda aberta já sai do Livre, pelo código. A que espera ([vira]) só desconta o resto de uma anterior que já descontava, e o
     * que ele paga baixa esse resto primeiro.
     */
    fun descontam(faturas: List<SituacaoFatura>, vira: String): Map<String, Long> {
        val devido = HashMap<String, Long>()
        for (f in faturas.sortedBy { it.fatura.vence }) devido[f.fatura.codigo] =
            if (f.fatura.vence < vira) f.resto else if (f.dentro == 0L) 0 else maxOf(0, minOf(devido[f.fatura.restoDe] ?: 0, f.dentro) - f.pago)
        return faturas.filter { it.aberta }.associate { it.fatura.codigo to devido.getValue(it.fatura.codigo) }
    }

    /** [gastos]: os que valem, sem os avisos repetidos. */
    fun montar(e: EstadoSaldo, gastos: Collection<Gasto>): List<SituacaoFatura> {
        if (e.faturas.isEmpty()) return emptyList()
        val pagos = gastos.filter { it.categoria == Categorias.FATURA }.groupBy { it.fatura }
        val porCartao = e.faturas.sortedBy { it.vence }.groupBy { it.cartao }
        return porCartao.values.flatMap { doCartao ->
            val prontas = doCartao.mapTo(ArrayList()) { f ->
                val pagamentos = pagos[f.codigo].orEmpty().map { PagamentoDaFatura(it.id, Horas.dia(it.ms), it.nome, it.centavos, porFora = false) } +
                    e.porFora.filter { it.fatura == f.codigo }.map { PagamentoDaFatura(it.id, it.dia, "", it.centavos, porFora = true) }
                SituacaoFatura(f, e.cartoes[f.cartao].orEmpty(), pagamentos.sortedBy { it.dia })
            }
            // O resto nunca é guardado: um Pix antigo que ele arrasta depois acerta as duas. Cada resto entra numa fatura só.
            for ((i, f) in doCartao.withIndex()) {
                val anterior = prontas.indexOfFirst { it.fatura.codigo == f.restoDe && it.passouPara == null && it.resto > 0 && !e.levaResto(it.fatura.codigo, f.codigo) }
                if (anterior < 0) continue
                prontas[i] = prontas[i].copy(dentro = minOf(prontas[anterior].resto, f.total))
                prontas[anterior] = prontas[anterior].copy(passouPara = f.vence)
            }
            prontas
        }.sortedBy { it.fatura.vence }
    }
}

/**
 * Na conta, faturas e Livre, refeitos da lista de gastos. Na dúvida, vale o menor: o que pode ter saído desconta, o que pode já estar no saldo não
 * soma. O extrato até [DIAS_PARA_CAIR] dias mais novo que o saldo digitado pode ainda não ter tudo: a conta é feita pelos dois.
 * A regra foi testada em docs/superpowers/specs/2026-12-28-livre-para-gastar-design.md, e com este código em LivreSorteioTest.
 */
internal class ContaLivre(private val e: EstadoSaldo, todos: Collection<Gasto>, repetidos: Map<String, String>, private val faturas: List<SituacaoFatura>) {
    private val avisos = salariosAvisados(todos).let { em -> todos.filter { it.importadoMs == 0L && it.id !in repetidos && it.id !in em } }
    private val linhas = todos.filter { it.importadoMs > 0 }
    /** A hora certa das linhas do extrato que também tiveram aviso. */
    private val horaDaLinha = todos.filter { it.id in repetidos }.associate { repetidos.getValue(it.id) to it.ms }
    private val salarios = todos.filter { it.categoria == Categorias.SALARIO }
    private val estornos = todos.filter { it.especie == Especie.ESTORNO && it.segue.isNotEmpty() }.associate { it.segue to it.ms }

    private class Conta(val naConta: Long, val partes: PartesDaConta)

    fun montar(agoraMs: Long): PainelLivre {
        val v = e.digitado ?: return PainelLivre()
        val hoje = Horas.dia(agoraMs)
        val vira = MesDoLivre.vira(salarios, hoje)
        val itau = faturaDoItau(agoraMs, vira)
        val descontam = ContaFatura.descontam(faturas, vira)
        // null é o saldo digitado.
        val partidas = if (e.extrato == null) listOf(null) else if (e.extrato.ate <= v.dia.maisDias(DIAS_PARA_CAIR)) listOf(e.extrato, null) else listOf(e.extrato)
        val conta = partidas.map { conta(it, agoraMs) }.minBy { it.naConta }
        val (falta, cartao) = faltaFatura(hoje)
        return PainelLivre(
            digitado = v, conferidoEm = maxOf(v.dia, e.extrato?.ate.orEmpty()), naConta = conta.naConta, itau = itau?.total, outras = faturas.sumOf { it.falta }, falta = falta, cartao = cartao,
            partes = conta.partes.let { p -> itau?.let { p.copy(itauDigitada = it.digitada, itauDepois = it.depois, itauPaga = it.digitada + it.depois - it.total) } ?: p },
            esperam = (itau?.esperam.orEmpty().map { (vence, c) -> FaturaQueEspera("", vence, c) } + faturas.filter { it.aberta }.map { FaturaQueEspera(it.fatura.codigo, it.fatura.vence, it.falta - descontam.getValue(it.fatura.codigo)) })
                .filter { it.centavos != 0L }.sortedBy { it.vence },
            perguntas = perguntas(agoraMs), limiteNaoBate = limiteNaoBate(partidas), extratoSemUso = e.extratoSemUso, noFuturo = v.ms > agoraMs, viraEm = vira, itauDuvidosa = pagamentoDuvidoso(hoje),
        )
    }

    // ---------- na conta ----------

    /** O que não se sabe se entrou ou saiu desconta. Ignorado, não era movimento. */
    private fun Gasto.saiu() = !entrou && especie != Especie.ESTORNO && !(sinal == ResumoAviso.Sinal.NENHUM && categoria == Categorias.IGNORAR)
    private fun Gasto.soma() = entrou && especie != Especie.ESTORNO && categoria != Categorias.IGNORAR

    /**
     * O salário lançado à mão que teve aviso é o mesmo dinheiro, e conta uma vez: sai o lançado e, se ele pode já estar no saldo digitado, o aviso também. O
     * aviso que ele mesmo pôs em Outras entradas é outro dinheiro; o que o app pôs sozinho pode ser o salário.
     */
    private fun salariosAvisados(todos: Collection<Gasto>): Set<String> {
        val livres = todos.filter { it.importadoMs == 0L && !it.manual && it.soma() && !(it.eleEscolheu && it.categoria !in setOf(Categorias.SALARIO, Categorias.E_MEU)) }.toMutableList()
        val saem = HashSet<String>()
        for (m in todos.filter { it.manual && it.soma() }.sortedBy { it.ms }) {
            val par = livres.filter { it.centavos == m.centavos && diasEntre(Horas.dia(m.ms), Horas.dia(it.ms)) in -DIAS_PARA_CAIR..DIAS_PARA_CAIR }.minByOrNull { kotlin.math.abs(it.ms - m.ms) } ?: continue
            livres.remove(par)
            saem.add(m.id)
            if (e.digitado != null && (m.ms <= e.digitado.ms || (Horas.dia(m.ms) <= e.digitado.dia && par.ms > m.ms))) saem.add(par.id)
        }
        return saem
    }

    private fun Gasto.noDebito() = e.pares[id]?.par == Par.MESMO

    private fun SaldoDoExtrato.traz(dia: String, ms: Long) = dia < ate || ms <= this.ms
    private fun SaldoDoExtrato.traz(id: String) = e.pares[id]?.let { it.par == Par.MESMO && traz(it.dia, it.ms) } == true
    /** Mais velho que isto, já caiu: ou está no extrato com outro nome, ou não saiu da conta. */
    private fun SaldoDoExtrato.podeNaoTer(dia: String) = dia > ate.maisDias(-DIAS_PARA_CAIR)

    /** A partir do extrato, ou do saldo digitado ([x] null), com o que se sabia até [ateMs]. */
    private fun conta(x: SaldoDoExtrato?, ateMs: Long): Conta {
        val v = e.digitado!!
        val hoje = Horas.dia(ateMs)
        var saiu = 0L
        var entrou = 0L
        var soNoExtrato = 0L
        for (a in avisos) {
            // O que é de antes de ele digitar está no saldo que ele viu, e enquanto o extrato pode não ter, a conta dele também é feita.
            if (a.ms > ateMs || a.ms <= v.ms || (a.manual && Horas.dia(a.ms) <= v.dia)) continue
            val dia = Horas.dia(a.ms)
            if (x != null && (x.traz(a.id) || !x.podeNaoTer(dia))) continue
            when {
                a.soma() -> if (x == null || dia > x.ate || a.ms > x.ms || (e.pares[a.id]?.par == Par.OUTRO && dia >= x.de)) entrou += a.centavos
                a.saiu() && (a.especie != Especie.COMPRA || (a.parcelas == 1 && a.noDebito())) -> saiu += a.centavos
            }
        }
        for (l in linhas) {
            val dia = Horas.dia(l.ms)
            if (dia > hoje) continue
            val hora = horaDaLinha[l.id]
            val saida = l.sinal == ResumoAviso.Sinal.SAIDA
            val conta = when {
                x != null -> !x.traz(dia, l.importadoMs) && (saida || dia > x.ate)
                hora != null -> hora > v.ms
                // No mesmo dia não se sabe o que foi antes: a saída desconta.
                else -> l.importadoMs > v.ms && (dia > v.dia || (saida && dia == v.dia))
            }
            if (conta) if (saida) soNoExtrato += if (x == null && ehPagamentoDoItau(l)) pagoDepoisDeDigitar(l) else l.centavos else entrou += l.centavos
        }
        val porFora = e.porFora.filter { p ->
            p.saiuDaConta && p.dia <= hoje && p.ms > v.ms && if (x == null) p.dia >= v.dia else !x.traz(p.id) && x.podeNaoTer(p.dia)
        }.sumOf { it.centavos }
        val partida = x?.centavos ?: v.centavos
        return Conta(partida - saiu - soNoExtrato - porFora + entrou, PartesDaConta(partida, x != null, x?.ate ?: v.dia, x?.ms ?: v.ms, saiu, entrou, soNoExtrato, porFora))
    }

    // ---------- fatura do Itaú ----------

    private fun ehPagamentoDoItau(l: Gasto) = l.categoria == Categorias.E_MEU && PlanoExtrato.ehFaturaDoItau(l)

    /**
     * Quanto do pagamento é de depois de ele digitar. Feito num sábado, ele aparece no extrato só na segunda: perto do dia digitado, só vale se é o
     * valor da fatura fechada que ele ainda via. Outro valor pode ser de antes, e aí o app pede para conferir ([pagamentoDuvidoso]). O mesmo número sai da
     * conta e da fatura, ou de nenhuma.
     */
    private fun pagoDepoisDeDigitar(p: Gasto): Long {
        val v = e.digitado!!
        val dia = Horas.dia(p.ms)
        val fechada = e.itau?.fechada ?: 0
        return if (dia < v.dia || p.importadoMs <= v.ms) 0 else if (dia > v.dia.maisDias(DIAS_PARA_CAIR)) p.centavos else if (p.centavos == fechada) fechada else 0
    }

    /** Um pagamento perto do dia digitado que não é o da fechada: pode ser de antes ou de depois, e o app pede para conferir. */
    private fun pagamentoDuvidoso(hoje: String): Boolean = e.digitado!!.let { v ->
        val f = e.itau
        f != null && linhas.any { ehPagamentoDoItau(it) && it.importadoMs > v.ms && Horas.dia(it.ms).let { d -> d <= hoje && d >= v.dia && d <= v.dia.maisDias(DIAS_PARA_CAIR) } &&
            if ((f.fechada ?: 0) > 0) it.centavos != f.fechada else it.centavos == f.aberta }
    }

    /** [esperam]: o que do [total] só vence depois de o mês virar, por vencimento. */
    private class DoItau(val total: Long, val digitada: Long, val depois: Long, val esperam: Map<String, Long>)
    /** O que uma compra pôs na fatura, e quando cada parcela vence. [credito]: quando vem o estorno que ainda não baixa a de agora, e [preso] quanto ele é. */
    private class Posto(val total: Long, val vencem: List<Pair<String, Long>>, val credito: String = "", val preso: Long = 0)

    /** O que ele digitou, mais as compras avisadas depois, menos os pagamentos que o extrato trouxe. */
    private fun faturaDoItau(agoraMs: Long, vira: String): DoItau? {
        val f = e.itau ?: return null
        val digitada = f.total ?: return null
        val hoje = Horas.dia(agoraMs)
        val compras = avisos.filter { it.especie == Especie.COMPRA && it.ms <= agoraMs && !(it.parcelas == 1 && it.noDebito()) }
        val postas = compras.map { naFatura(it, f, hoje, vira) }
        val depois = postas.sumOf { it.total }
        // Nem crédito nem pagamento cobre a compra que pode ter saído da conta.
        val naDuvida = compras.zip(postas).filter { (c, _) -> podeSerDebito(c) }.sumOf { (_, posto) -> posto.total }
        val esperam = java.util.TreeMap<String, Long>()
        for ((vence, c) in digitadaPorVencimento(f) + postas.flatMap { it.vencem }) if (vence >= vira && c != 0L) esperam.merge(vence, c, Long::plus)
        fun tirar(quanto: Long) {
            var falta = quanto
            for (v in esperam.keys.toList()) { val x = minOf(maxOf(0, esperam.getValue(v)), maxOf(0, falta)); esperam[v] = esperam.getValue(v) - x; falta -= x }
        }
        val presos = postas.filter { it.preso > 0 }
        var preso = presos.sumOf { it.preso }
        var total = digitada + depois
        for (p in linhas.filter { ehPagamentoDoItau(it) && pagoDepoisDeDigitar(it) > 0 && Horas.dia(it.ms) <= hoje }.sortedBy { it.ms }) {
            // Nunca baixa o que foi comprado depois do pagamento.
            val novas = compras.filter { Horas.dia(it.ms) >= Horas.dia(p.ms) && it.id !in estornos }.sumOf { it.total / it.parcelas }
            val pago = pagoDepoisDeDigitar(p)
            val antes = total
            total = maxOf(total - pago, novas)
            // Pagou antes do mês dela: baixa a que esperava, e não o que já desconta.
            if (paga(f, Horas.dia(p.ms)) >= vira) tirar(antes - total)
            else (naDuvida + esperam.values.sum()).let { fora ->
                // Pagou a de agora inteira, com a compra que depois foi estornada: o crédito não prende mais nada.
                preso = (maxOf(0, antes - fora + preso - pago) - (total - fora)).coerceIn(0, preso)
            }
        }
        // A de agora nunca fica menor que zero: o crédito que sobra só vem na seguinte.
        val cabe = total - naDuvida + preso
        tirar(esperam.values.sum() - cabe)
        if (esperam.values.sum() > cabe) esperam.merge(vencimentos(f.diaQueVence, vira).first { it >= vira }, cabe - esperam.values.sum(), Long::plus)
        if (preso > 0) esperam.merge(presos.minOf { it.credito }, -preso, Long::plus)
        return DoItau(total, digitada, depois, esperam)
    }

    /** O vencimento que um pagamento neste dia paga: o seguinte, se ela já pode ter fechado; senão, o que passou. */
    private fun paga(f: FaturaItau, dia: String): String = vencimentos(f.diaQueVence, dia).first { it >= dia }.let { if (dia >= it.maisDias(-FECHA_ANTES)) it else dia }

    /** Quando vence cada valor que ele digitou. */
    private fun digitadaPorVencimento(f: FaturaItau): List<Pair<String, Long>> {
        val dia = Horas.dia(f.ms)
        val fechada = f.fechada ?: 0
        val aberta = f.aberta ?: 0
        val (este, seguinte) = vencimentos(f.diaQueVence, dia).filter { it >= dia }.take(2).toList()
        val podeTerFechado = dia >= este.maisDias(-FECHA_ANTES)
        // Longe do vencimento, a fechada que ainda não foi paga é a que já venceu. Fechada zero nos dias em que ela fecha: a aberta pode ser deste
        // vencimento ou do seguinte, e vale o que deixa o Livre mais baixo.
        val abertaESeguinte = podeTerFechado && (fechada > 0 || aberta < 0 || dia >= este.maisDias(-FECHA_ATE))
        return listOf((if (podeTerFechado) este else dia) to fechada, (if (abertaESeguinte) seguinte else este) to aberta)
    }

    /**
     * O aviso não diz se a compra à vista foi no débito. Se foi, o dinheiro já saiu da conta: ela desconta na hora, até um extrato que já teria trazido
     * mostrar que não.
     */
    private fun podeSerDebito(c: Gasto) = c.parcelas == 1 && (e.extrato == null || e.extrato.podeNaoTer(Horas.dia(c.ms)) || e.pares[c.id]?.par == Par.TALVEZ)

    private fun naFatura(c: Gasto, f: FaturaItau, hoje: String, vira: String): Posto {
        val estorno = estornos[c.id]
        val dia = Horas.dia(c.ms)
        val parcela = c.total / c.parcelas
        // A fatura fecha entre 10 e 5 dias antes de vencer: a compra vai para a primeira que ainda pode estar aberta.
        val vencem = vencimentos(f.diaQueVence, dia).filter { dia < it.maisDias(-FECHA_ATE) }
        val cobradas = ArrayList<String>()
        if (c.ms > f.ms) cobradas.add(vencem.first())
        if (c.parcelas > 1) {
            // Quem comprou nos dias em que ela fecha ganha uma parcela de folga. Cada uma entra quando a fatura fecha, e vence na seguinte.
            val folga = if (vencem.first().maisDias(-FECHA_ANTES) <= dia) 1 else 0
            vencem.zipWithNext().take(c.parcelas - 1 + folga).filter { (v, _) ->
                val fecha = v.maisDias(-FECHA_ANTES)
                fecha <= hoje && v.maisDias(-FECHA_ATE) > Horas.dia(f.ms) && (estorno == null || fecha <= Horas.dia(estorno))
            }.mapTo(cobradas) { it.second }
        }
        // O estorno só tira o que esta compra pôs desde que ele digitou. Se o crédito pode vir depois de o mês virar, a de agora é cobrada inteira.
        if (estorno != null && estorno > f.ms) {
            val credito = Horas.dia(estorno).let { q -> vencimentos(f.diaQueVence, q).first { q < it.maisDias(-FECHA_ANTES) } }
            return Posto(0, emptyList(), credito, if (credito < vira) 0 else parcela * cobradas.count { it < vira })
        }
        return Posto(parcela * cobradas.size, if (podeSerDebito(c)) emptyList() else cobradas.map { it to parcela })
    }

    // ---------- quando falta uma fatura ----------

    private fun faltaFatura(hoje: String): Pair<FaltaFatura?, String> {
        val f = e.itau
        if (f?.total == null) return FaltaFatura.ITAU_VAZIA to ""
        val digitada = Horas.dia(f.ms)
        if (vencimentos(f.diaQueVence, digitada).takeWhile { it.maisDias(FOLGA_DEPOIS) <= hoje }.any { digitada < it.maisDias(-FECHA_ANTES) }) return FaltaFatura.ITAU_NOVA to ""
        val velha = faturas.map { it.fatura }.groupBy { it.cartao }.filterKeys { it !in e.encerrados }.values.map { l -> l.maxBy { it.vence } }
            .firstOrNull { LocalDate.parse(it.vence).plusMonths(1).minusDays(PEDE_ANTES).toString() <= hoje }
        return if (velha == null) null to "" else FaltaFatura.OUTRA_NOVA to e.cartoes[velha.cartao].orEmpty()
    }

    private fun vencimentos(diaDoMes: Int, desde: String) = MesDoLivre.vencimentos(diaDoMes, desde)

    // ---------- o que o app pergunta ----------

    private fun perguntas(agoraMs: Long): List<PerguntaSaldo> {
        val x = e.extrato ?: return emptyList()
        val v = e.digitado!!
        val dosAvisos = avisos.filter { a ->
            val dia = Horas.dia(a.ms)
            val par = e.pares[a.id]?.par
            when {
                a.ms > agoraMs || a.ms <= v.ms || (a.manual && dia <= v.dia) || par == Par.MESMO || par == Par.OUTRO -> false
                // A de antes do começo do extrato já está no saldo dele.
                a.soma() -> (dia >= x.de || par == Par.TALVEZ) && dia <= x.ate && a.ms <= x.ms && x.podeNaoTer(dia)
                // A compra que está no extrato com outro nome foi no débito: conta na fatura até ele dizer.
                a.especie == Especie.COMPRA -> par == Par.TALVEZ && a.parcelas == 1 && a.id !in estornos
                else -> par == Par.TALVEZ && a.saiu() && x.podeNaoTer(dia)
            }
        }.map { PerguntaSaldo(it.id, it.nome, Horas.dia(it.ms), it.centavos, it.entrou, achou = e.pares[it.id]?.par == Par.TALVEZ) }
        val porFora = e.porFora.filter { it.saiuDaConta && it.ms > v.ms && e.pares[it.id]?.par == Par.TALVEZ && x.podeNaoTer(it.dia) }.map { p ->
            PerguntaSaldo(p.id, faturas.firstOrNull { it.fatura.codigo == p.fatura }?.let { "Fatura do ${it.nome}" } ?: "Pagamento de fatura", p.dia, p.centavos, entrou = false, achou = true)
        }
        return (dosAvisos + porFora).sortedByDescending { it.dia }
    }

    /** O Itaú avisou que a conta entrou no limite, e naquela hora a conta do app ainda tinha dinheiro. */
    private fun limiteNaoBate(partidas: List<SaldoDoExtrato?>): Boolean =
        e.limiteMs > e.digitado!!.ms && (e.extrato == null || Horas.dia(e.limiteMs) > e.extrato.ate) && partidas.minOf { conta(it, e.limiteMs).naConta } > 0

    companion object {
        /** Noite, fim de semana e feriado: até quando o extrato pode não ter o que já aconteceu. */
        const val DIAS_PARA_CAIR = 5L
        private const val FECHA_ANTES = 10L
        private const val FECHA_ATE = 5L
        /** Depois do vencimento, até o app pedir a fatura nova do Itaú. */
        private const val FOLGA_DEPOIS = 4L
        /** Antes do vencimento seguinte, quando o app pede a do outro cartão. */
        private const val PEDE_ANTES = 7L
    }
}

/** Uma linha de "de onde vem". [total]: em destaque. */
data class LinhaDoLivre(val nome: String, val valor: String, val total: Boolean = false)

/** As frases do alto da primeira tela, da tela do Livre e das faturas. */
object TextosLivre {
    const val LIVRE = "Livre para gastar"
    const val NA_CONTA = "Na conta"
    /** Conferido há mais que isto, o alto diz quando foi. */
    private const val DIAS_CONFERIDO = 7L

    fun valor(c: Long): String = (if (c < 0) "- " else "") + TextosGastos.reais(kotlin.math.abs(c))
    private fun curto(dia: String) = TextosGuardado.curto(dia)
    private fun menos(c: Long) = "- " + TextosGastos.reais(c)
    private fun faltam(c: Long) = (if (c in 100..199) "Falta " else "Faltam ") + TextosGastos.reais(c)

    /** O nome do número, o número e a frase embaixo dele: a que mais importa, uma só. */
    fun topo(p: PainelLivre, hoje: String): Triple<String, String, String> {
        val livre = p.livre
        val espera = espera(p)
        val frase = when {
            p.noFuturo -> "O saldo foi conferido num dia que ainda não chegou. Confira a data do celular."
            p.falta == FaltaFatura.ITAU_VAZIA -> "Falta a fatura do Itaú para dizer o que está livre."
            p.falta == FaltaFatura.ITAU_NOVA -> "Falta a fatura nova do Itaú para dizer o que está livre."
            p.falta == FaltaFatura.OUTRA_NOVA -> "Falta a fatura nova do ${p.cartao} para dizer o que está livre."
            p.limiteNaoBate -> "O Itaú avisou que a conta entrou no limite. Confira o saldo."
            p.extratoSemUso -> "O último extrato não serviu para o saldo. Confira com o Itaú."
            p.itauDuvidosa -> "O extrato trouxe um pagamento da fatura do Itaú. Confira com o Itaú."
            p.perguntas.isNotEmpty() -> "${p.perguntas.size} para conferir. Toque aqui."
            p.podeSubir > 0 && livre != null -> "Sobe para ${valor(livre + p.podeSubir)} se o Pix pagou a fatura."
            p.naConta < 0 -> "A conta está no limite do Itaú."
            p.conferidoEm < hoje.maisDias(-DIAS_CONFERIDO) -> "Saldo conferido em ${curto(p.conferidoEm)}."
            espera != null -> espera
            p.faturas > 0 || p.descontadas > 0 -> "Já descontei as faturas."
            else -> "Nenhuma fatura para pagar."
        }
        return Triple(if (livre == null) NA_CONTA else LIVRE, valor(livre ?: p.naConta), frase)
    }

    /** A fatura que ainda não saiu do Livre, para não parecer que sobra dinheiro. Null se não há nenhuma, ou se o alto mostra "Na conta". */
    fun espera(p: PainelLivre): String? {
        val esperam = p.esperam.filter { it.centavos > 0 }
        if (p.livre == null || esperam.isEmpty()) return null
        val quanto = TextosGastos.reais(esperam.sumOf { it.centavos })
        val dia = curto(esperam.first().vence)
        return if (esperam.size == 1) "A fatura de $quanto vence em $dia e ainda não descontei." else "$quanto de faturas vencem ${if (esperam.all { it.vence == esperam.first().vence }) "em" else "a partir de"} $dia e ainda não descontei."
    }

    // ---------- faturas ----------

    /** "29 de 359", sem centavos e sempre para baixo. Se assim parecer paga, diz quanto falta. */
    fun progresso(f: SituacaoFatura): String {
        val pago = minOf(f.pago, f.fatura.total)
        return when {
            f.resto == 0L -> "paga"
            pago / 100 == f.fatura.total / 100 -> "falta " + TextosGastos.reais(f.resto).removePrefix("R$ ")
            else -> "${inteiros(pago)} de ${inteiros(f.fatura.total)}"
        }
    }

    private fun inteiros(c: Long) = TextosGastos.inteiros(c / 100 * 100)

    /** O tamanho da barra, de 0 a 1. Cheia só com a fatura paga. */
    fun fracao(f: SituacaoFatura): Float = if (f.resto == 0L) 1f else minOf(f.pago.toFloat() / f.fatura.total, .99f)

    /** O que o lugar Fatura diz embaixo do nome, e a barra (null sem barra). */
    fun lugar(faturas: List<SituacaoFatura>): Pair<String, Float?> {
        val abertas = faturas.filter { it.aberta }
        return when (abertas.size) { 0 -> "digitar" to null; 1 -> progresso(abertas[0]) to fracao(abertas[0]); else -> "${abertas.size} abertas" to null }
    }

    fun lugarFalado(faturas: List<SituacaoFatura>): String {
        val abertas = faturas.filter { it.aberta }
        return when (abertas.size) {
            0 -> "Fatura, digitar uma fatura"
            1 -> abertas[0].let { "Fatura do ${it.nome}, pagos ${TextosGastos.reais(it.pago)} de ${TextosGastos.reais(it.fatura.total)}, ${faltam(it.falta).lowercase().replace("r$", "R$")}" }
            else -> "Fatura, ${abertas.size} abertas"
        }
    }

    fun pagoDe(f: SituacaoFatura): Pair<String, String> = TextosGastos.reais(minOf(f.pago, f.fatura.total)) to "de " + TextosGastos.reais(f.fatura.total)

    fun apoio(f: SituacaoFatura, hoje: String): String {
        f.passouPara?.let { if (f.resto > 0) return "${TextosGastos.reais(f.resto)} passaram para a que vence em ${curto(it)}." }
        if (f.resto == 0L) return "Paga em ${curto(f.pagamentos.last().dia)}." + if (f.aMais > 0) " ${TextosGastos.reais(f.aMais)} a mais, em É meu." else ""
        val vence = f.fatura.vence
        return faltam(f.resto) + if (vence == hoje) ". Vence hoje." else if (vence < hoje) ". Venceu em ${curto(vence)}." else ". Vence em ${curto(vence)}."
    }

    /** Depois de soltar em Fatura. [depois]: a fatura como ficou. */
    fun pagou(centavos: Long, depois: SituacaoFatura): String =
        "${TextosGastos.reais(centavos)} pagaram a fatura do ${depois.nome}. " + if (depois.resto == 0L) "Fatura paga." else faltam(depois.resto) + "."

    /** Pagou mais do que falta: ele confirma antes. Null se cabe. */
    fun passaDoQueFalta(centavos: Long, f: SituacaoFatura): String? =
        if (centavos <= f.resto) null else "Passa ${TextosGastos.reais(centavos - f.resto)} do que falta. Pagou assim mesmo?"

    // ---------- de onde vem ----------

    fun linhas(p: PainelLivre, faturas: List<SituacaoFatura>): List<LinhaDoLivre> {
        val x = p.partes
        fun espera(codigo: String) = p.esperam.firstOrNull { it.fatura == codigo }?.centavos ?: 0
        fun se(c: Long, nome: String, soma: Boolean = false) = if (c == 0L) null else LinhaDoLivre(nome, if (soma) "+ " + TextosGastos.reais(c) else menos(c))
        return listOfNotNull(
            LinhaDoLivre(if (x.doExtrato) "Saldo do extrato até ${curto(x.partidaDia)}" else "Saldo que você digitou em ${curto(x.partidaDia)}", valor(x.partida)),
            se(x.entrou, "Entrou depois", soma = true),
            se(x.saiu, "Saiu depois, pelos avisos"),
            se(x.soNoExtrato, "Saiu, só no extrato"),
            se(x.porFora, "Já paguei, sem aviso"),
            LinhaDoLivre(NA_CONTA, valor(p.naConta), total = true),
        ) + doItau(p) + faturas.filter { it.aberta }.mapNotNull { f -> se(f.falta - espera(f.fatura.codigo), "${f.nome}, vence em ${curto(f.fatura.vence)}") } +
            listOfNotNull(p.livre?.let { LinhaDoLivre(LIVRE, valor(it), total = true) }) +
            p.esperam.filter { it.centavos > 0 && p.livre != null }.map { q ->
                LinhaDoLivre("Ainda não descontei: ${faturas.firstOrNull { it.fatura.codigo == q.fatura }?.nome ?: "Cartão do Itaú"}, vence em ${curto(q.vence)}", TextosGastos.reais(q.centavos))
            }
    }

    /** Só o que já desconta. Se a fatura inteira espera, nenhuma linha: ela aparece embaixo do Livre. */
    private fun doItau(p: PainelLivre): List<LinhaDoLivre> {
        val x = p.partes
        val esperam = p.esperam.filter { it.fatura.isEmpty() }
        if (p.itau == null || (esperam.isNotEmpty() && esperam.all { it.centavos > 0 } && esperam.sumOf { it.centavos } == p.itau)) return emptyList()
        return listOfNotNull(
            LinhaDoLivre("Cartão do Itaú, que você digitou", menos(x.itauDigitada)),
            if (x.itauDepois == 0L) null else LinhaDoLivre("Compras avisadas depois", menos(x.itauDepois)),
            if (x.itauPaga == 0L) null else LinhaDoLivre("Pagamento que o extrato trouxe", "+ " + TextosGastos.reais(x.itauPaga)),
        ) + esperam.map { if (it.centavos > 0) LinhaDoLivre("A parte que só vence em ${curto(it.vence)}", "+ " + TextosGastos.reais(it.centavos)) else LinhaDoLivre("Estorno que só vem na fatura de ${curto(it.vence)}", menos(-it.centavos)) }
    }

    fun oQuePodeFaltar(p: PainelLivre, cartoes: List<String>): String =
        "Pode estar alto se depois de ${curto(p.conferidoEm)} saiu dinheiro sem aviso: boleto, débito automático, tarifa ou cofrinho." +
            // O Itaú não avisa o pagamento da fatura dele. Enquanto ela não descontava, ninguém segurava esse dinheiro.
            (if (p.livre != null && p.partes.itauDepois > 0) " Compra à vista no cartão desconta na hora: o aviso não diz se foi no débito, e o extrato resolve." else "") +
            (if (p.livre != null && p.esperam.any { it.fatura.isEmpty() && it.centavos > 0 }) " Também se você já pagou a fatura do Itaú que ainda não descontei." else "") +
            if (cartoes.isEmpty()) "" else " Compras novas no ${cartoes.joinToString(" e no ")} só entram quando você digita a fatura."

    fun pergunta(q: PerguntaSaldo): String =
        (if (q.entrou) "Entrou ${TextosGastos.reais(q.centavos)} de ${q.nome} em ${curto(q.dia)}." else "Saiu ${TextosGastos.reais(q.centavos)} em ${curto(q.dia)}: ${q.nome}.") +
            if (q.achou) " O extrato tem um valor igual, com outro nome. É o mesmo?" else " Já está no extrato que você colocou?"
}
