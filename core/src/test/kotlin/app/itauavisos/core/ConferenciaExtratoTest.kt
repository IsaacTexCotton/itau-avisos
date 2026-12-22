package app.itauavisos.core

import kotlin.test.Test
import kotlin.test.assertEquals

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

    @Test fun `trecho que nao fecha sem nenhuma linha tambem aparece`() {
        assertEquals(listOf(ConferenciaExtrato.Trecho(d(5), d(5), -100)), conferir(emptyList(), 5 to 900L, 4 to 1000L).naoFecham)
    }
}
