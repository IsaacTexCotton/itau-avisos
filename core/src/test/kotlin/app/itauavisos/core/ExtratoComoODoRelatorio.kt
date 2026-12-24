package app.itauavisos.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.util.Random

/**
 * Extratos INVENTADOS que dão o mesmo relatório que o Isaac colou em 24/12/2026: 21 páginas, 377 lançamentos, 59 dias com saldo, cabeçalho
 * em todas as páginas sem as colunas achadas, e perto de 41 trechos sem bater com nenhuma linha estragada.
 */
class ExtratoComoODoRelatorio(
    semente: Long = 7, private val cabecalho: Cabecalho = Cabecalho.PARTIDO, private val porque: Porque = Porque.DEPOIS_DO_SALDO,
    /** Um valor que não está em nenhuma linha some do saldo neste dia (contado do mais antigo): erro de verdade. */
    private val some: Pair<Int, Long>? = null,
) {
    /** Jeitos de o título estar na página sem o app de antes achar as colunas. O relatório não diz qual é o do PDF dele. */
    enum class Cabecalho { CERTO, PARTIDO, COLADO, SALDO_NOUTRA_LINHA, SEM_SALDO }
    /** Jeitos de o saldo do dia não bater com linhas todas certas. */
    enum class Porque { DEPOIS_DO_SALDO, COFRINHO_FORA_DO_SALDO, OS_DOIS }

    class L(val dia: LocalDate, val tipo: String, val nome: String, val centavos: Long, val tarde: Boolean)
    val linhas = ArrayList<L>()
    val saldos = LinkedHashMap<LocalDate, Long>()
    private val r = Random(semente)

    init {
        val dias = generateSequence(LocalDate.of(2026, 9, 25)) { it.plusDays(1) }.filter { it.dayOfWeek != DayOfWeek.SATURDAY && it.dayOfWeek != DayOfWeek.SUNDAY }.take(59).toList()
        for (d in dias) {
            val n = 6
            val umTarde = porque != Porque.COFRINHO_FORA_DO_SALDO && r.nextInt(100) < 46
            repeat(n) { k ->
                val (tipo, sinal) = listOf("COMPRA DÉBITO" to -1, "PIX ENVIADO" to -1, "PIX RECEBIDO" to 1, "PAGAMENTO DE PIX QRCODE" to -1)[r.nextInt(4)]
                linhas.add(L(d, tipo, "LOJA " + ('A' + r.nextInt(26)) + ('A' + r.nextInt(26)) + ('A' + r.nextInt(26)), sinal * (200L + r.nextInt(20_000)), umTarde && k >= n - 1 - r.nextInt(2)))
            }
            if (porque != Porque.DEPOIS_DO_SALDO && r.nextInt(100) < 70) {
                val v = listOf(1000L, 2000L, 5000L, 10000L)[r.nextInt(4)]
                linhas.add(if (r.nextBoolean()) L(d, "RESGATE", "COFRINHOS", v, false) else L(d, "SAÍDA APLIC AUTOMAT", "COFRINHOS", -v, false))
            }
        }
        while (linhas.size < 377) { val d = dias[r.nextInt(59)]; linhas.add(linhas.indexOfFirst { it.dia == d }, L(d, "PIX ENVIADO", "MARIA " + linhas.size, -(200L + r.nextInt(9000)), false)) }
        val conta = linhas.filter { porque == Porque.DEPOIS_DO_SALDO || it.nome != "COFRINHOS" }
        dias.forEachIndexed { i, d ->
            saldos[d] = 300_000L + conta.filter { it.dia < d || (it.dia == d && !it.tarde) }.sumOf { it.centavos } + (some?.let { if (i >= it.first) it.second else 0L } ?: 0L)
        }
    }

    private fun br(c: Long) = (if (c < 0) "-" else "") + "%,d".format(java.util.Locale.US, kotlin.math.abs(c) / 100).replace(',', '.') + ",%02d".format(kotlin.math.abs(c) % 100)
    private fun data(d: LocalDate) = "%02d/%02d/%d".format(d.dayOfMonth, d.monthValue, d.year)

    fun letras(): List<Letra> {
        val e = ExtratoFalso()
        e.titulo("extrato conta corrente")
        fun resumo(k: Int) = repeat(k) { e.linha("", "limite $it", "", "1.234,00") }
        resumo(5)
        titulo(e)
        e.titulo("Lançamentos futuros"); e.linha(data(LocalDate.of(2026, 12, 28)), "SAÍDA APLIC AUTOMAT", "COFRINHOS", "-10,00"); e.titulo("Lançamentos")
        var n = 0
        fun vira() { if (++n % 21 == 0) { e.novaPagina(); titulo(e) } }
        saldos.keys.reversed().forEach { d ->
            vira(); e.saldo(data(d), br(saldos.getValue(d)))
            linhas.filter { it.dia == d }.reversed().forEach { vira(); e.linha(data(it.dia), it.tipo, it.nome, br(it.centavos)) }
        }
        resumo(5)
        return e.letras
    }

    private fun titulo(e: ExtratoFalso) {
        val de = e.letras.size
        when (cabecalho) {
            Cabecalho.CERTO -> e.cabecalho()
            Cabecalho.PARTIDO -> { e.cabecalho(); e.letras.subList(de, e.letras.size).withIndex().filter { it.index % 4 == 0 }.forEach { (i, l) -> e.letras[de + i] = l.copy(x = l.x - 1.7f) } }
            Cabecalho.COLADO -> { e.escrever("DataLançamentosDescriçãoValor (R$)Saldo (R$)", 30f); e.y += 16f }
            Cabecalho.SALDO_NOUTRA_LINHA -> {
                e.cabecalho()
                for (i in de until e.letras.size) if (e.letras[i].x > 485f) e.letras[i] = e.letras[i].copy(y = e.letras[i].y + 4f)
            }
            Cabecalho.SEM_SALDO -> { e.cabecalho(); e.letras.subList(de, e.letras.size).removeAll { it.x > 485f } }
        }
    }
}
