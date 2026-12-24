package app.itauavisos.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** A soma das linhas contra o saldo de cada dia. Valores inventados. */
class ConferenciaExtratoTest {
    private fun l(dia: Int, centavos: Long) = LinhaExtrato("2026-12-%02d".format(dia), "COMPRA DÉBITO", "LOJA", centavos)
    private fun d(dia: Int) = "2026-12-%02d".format(dia)
    private fun conferir(linhas: List<LinhaExtrato>, vararg saldos: Pair<Int, Long>) =
        ConferenciaExtrato.conferir(Extrato(linhas, saldos.associate { d(it.first) to it.second }, 0))

    @Test fun `fecha quando a diferenca dos saldos e a soma do dia`() {
        val c = conferir(listOf(l(5, -1000), l(5, 300), l(4, -50), l(3, -7)), 5 to 9300L, 4 to 10000L, 3 to 10050L)
        assertEquals(emptyList(), c.naoFecham)
        assertEquals(setOf(d(5), d(4)), c.fecham)
        assertEquals(setOf(d(3)), c.semSaldo)
    }

    @Test fun `diz quais dias nao fecham e por quanto`() {
        val c = conferir(listOf(l(5, -1000), l(4, -50)), 5 to 8800L, 4 to 10000L, 3 to 10050L)
        assertEquals(listOf(ConferenciaExtrato.Trecho(d(5), d(5), -200)), c.naoFecham)
        assertEquals(setOf(d(4)), c.fecham)
    }

    @Test fun `dias sem saldo no meio sao conferidos juntos`() {
        val c = conferir(listOf(l(7, -10), l(6, -20), l(5, -30)), 7 to 9900L, 4 to 10000L)
        assertEquals(listOf(ConferenciaExtrato.Trecho(d(5), d(7), -40)), c.naoFecham)
    }

    @Test fun `aceita o saldo do comeco do dia quando e ele que fecha`() {
        val c = conferir(listOf(l(5, -1000), l(4, -50), l(3, -7)), 5 to 9943L, 4 to 9993L, 3 to 10000L)
        assertEquals(emptyList(), c.naoFecham)
        assertEquals(setOf(d(4), d(3)), c.fecham)
        assertEquals(setOf(d(5)), c.semSaldo)
    }

    @Test fun `sem saldo nenhum, nada e conferido`() {
        val c = conferir(listOf(l(5, -1000)))
        assertEquals(setOf(d(5)), c.semSaldo)
        assertEquals(emptyList(), c.naoFecham)
    }

    // ---------- o saldo do dia que não traz tudo do dia (relatório do Isaac, 24/12/2026) ----------

    @Test fun `o que foi feito a noite cai no saldo do dia seguinte, e os dois dias fecham juntos`() {
        // Dia 5: 10,00 de dia e 3,00 à noite. O saldo do dia 5 só conta os 10,00.
        val c = conferir(listOf(l(7, -5), l(6, -20), l(5, -300), l(5, -1000), l(4, -50)), 7 to 8675L, 6 to 8680L, 5 to 9000L, 4 to 10000L, 3 to 10050L)
        assertEquals(emptyList(), c.naoFecham)
        assertEquals(setOf(d(7), d(6), d(5), d(4)), c.fecham)
        assertEquals(2, c.juntados)
    }

    @Test fun `noites seguidas tambem fecham, e um erro de verdade continua aparecendo com o tamanho certo`() {
        val linhas = listOf(l(9, -1), l(8, -2), l(7, -7), l(7, -70), l(6, -6), l(6, -60), l(5, -5), l(5, -50), l(4, -40))
        // À noite: 5 no dia 5, 6 no dia 6, 7 no dia 7. No dia 9 saíram 100 que não estão em linha nenhuma.
        val saldos = arrayOf(3 to 10000L, 4 to 9960L, 5 to 9910L, 6 to 9845L, 7 to 9769L, 8 to 9760L, 9 to 9659L, 10 to 9659L)
        val c = conferir(linhas, *saldos)
        assertEquals(listOf(ConferenciaExtrato.Trecho(d(9), d(9), -100)), c.naoFecham)
        assertEquals(setOf(4, 5, 6, 7, 8).map { d(it) }.toSet(), c.fecham)
    }

    @Test fun `um erro no meio nao e escondido pelos vizinhos`() {
        val linhas = (4..12).map { l(it, -10L * it) }
        var s = 10000L
        val saldos = (3..12).map { dia -> if (dia > 3) s -= 10L * dia; if (dia == 8) s -= 33; dia to s }.toTypedArray()
        assertEquals(listOf(ConferenciaExtrato.Trecho(d(8), d(8), -33)), conferir(linhas, *saldos).naoFecham)
    }

    @Test fun `cofrinho que nao mexe no saldo mostrado nao impede a conferencia`() {
        val cofre = LinhaExtrato(d(5), "RESGATE", "COFRINHOS", 5000)
        val c = conferir(listOf(l(6, -30), l(5, -1000), cofre, l(4, -50)), 6 to 8970L, 5 to 9000L, 4 to 10000L, 3 to 10050L)
        assertEquals(emptyList(), c.naoFecham)
        assertEquals(setOf(d(6), d(5), d(4)), c.fecham)
    }

    @Test fun `diz quando o trecho e a ponta do extrato`() {
        val c = conferir(listOf(l(7, -300), l(7, -5), l(6, -20), l(5, -30)), 7 to 9944L, 6 to 9950L, 5 to 9970L, 4 to 10000L)
        assertEquals(listOf(d(7) to true), c.naoFecham.map { it.ate to it.ponta })
    }

    /** Achados da revisão independente (24/12/2026). */
    @Test fun `no ultimo dia, uma linha repetida nao se explica sozinha`() {
        val linhas = listOf(l(7, -300), l(7, -300), l(7, -5), l(6, -20), l(5, -30))
        val c = conferir(linhas, 7 to 9645L, 6 to 9950L, 5 to 9970L, 4 to 10000L)
        assertEquals(listOf(ConferenciaExtrato.Trecho(d(7), d(7), 300)), c.naoFecham)
        assertTrue(c.naoFecham.single().ponta)
    }

    @Test fun `junta o minimo de dias que fecha`() {
        assertEquals(0, conferir((4..12).map { l(it, -10) }, *(3..12).map { it to 10_000L - 10 * (it - 3) }.toTypedArray()).juntados)
    }

    @Test fun `quando nao da para saber em qual dia esta o erro, todos os possiveis ficam abertos`() {
        // Uma linha de 10,00 a mais, no dia 6 ou no 7; o saldo do dia 6 está 10,00 fora dos dois lados possíveis.
        val linhas = listOf(l(8, -1), l(7, -1000), l(6, -1000), l(5, -2), l(4, -3))
        val c = conferir(linhas, 8 to 8994L, 7 to 8995L, 6 to 9995L, 5 to 9995L, 4 to 9997L, 3 to 10000L)
        assertEquals(setOf(d(4), d(5), d(7), d(8)), c.fecham)
        val dois = conferir(listOf(l(8, -1), l(7, -1000), l(6, -500), l(5, -1000), l(4, -3)), 8 to 8496L, 7 to 8497L, 6 to 8497L, 5 to 9997L, 4 to 9997L, 3 to 10000L)
        assertTrue(dois.naoFecham.isNotEmpty(), "$dois")
    }

    @Test fun `so o primeiro e o ultimo trecho sao pontas`() {
        val c = conferir((4..9).map { l(it, -10) }, *(3..9).map { it to 10_000L - it * it * 7 }.toTypedArray())
        assertEquals(listOf(true, false, false, false, false, true), c.naoFecham.map { it.ponta })
    }

    @Test fun `os extratos com o mesmo relatorio do dele fecham, menos as pontas`() {
        for (semente in 1L..12L) for (porque in ExtratoComoODoRelatorio.Porque.entries) {
            val e = ExtratoComoODoRelatorio(semente, porque = porque)
            val c = ConferenciaExtrato.conferir((LeitorExtrato.ler(e.letras()) as LeitorExtrato.Resultado.Lido).extrato)
            // Só os primeiros e os últimos dias podem ficar abertos: tirando os seguidos das duas pontas, não sobra nenhum.
            val dias = e.saldos.keys.map { it.toString() }.drop(1)
            val ruins = dias.map { d -> c.naoFecham.any { it.ate == d } }
            assertEquals(emptyList(), ruins.dropWhile { it }.dropLastWhile { it }.filter { it }, "$semente $porque")
            assertTrue(c.naoFecham.size <= 8, "$semente $porque ${c.naoFecham.size}")
        }
    }

    @Test fun `num extrato assim, um valor que sumiu e achado no dia certo ou no vizinho`() {
        for (semente in 1L..12L) {
            val e = ExtratoComoODoRelatorio(semente, some = 30 to -12_345L)
            val dia = e.saldos.keys.toList()[30]
            val ruins = ConferenciaExtrato.conferir((LeitorExtrato.ler(e.letras()) as LeitorExtrato.Resultado.Lido).extrato).naoFecham.filter { !it.ponta }
            assertTrue(ruins.isNotEmpty() && ruins.size <= 8, "$semente $ruins")
            assertTrue(ruins.any { dia.toString() in it.de..it.ate } || ruins.any { java.time.temporal.ChronoUnit.DAYS.between(java.time.LocalDate.parse(it.ate), dia) in -6..6 }, "$semente $ruins $dia")
        }
    }

    @Test fun `trecho que nao fecha sem nenhuma linha tambem aparece`() {
        assertEquals(listOf(ConferenciaExtrato.Trecho(d(5), d(5), -100)), conferir(emptyList(), 5 to 900L, 4 to 1000L).naoFecham)
    }
}
