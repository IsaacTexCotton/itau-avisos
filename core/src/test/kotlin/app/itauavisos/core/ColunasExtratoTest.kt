package app.itauavisos.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** As colunas de Valor e Saldo achadas mesmo quando o título vem estranho. Extratos inventados. */
class ColunasExtratoTest {
    private fun ler(l: List<Letra>) = (LeitorExtrato.ler(l) as LeitorExtrato.Resultado.Lido).extrato

    @Test fun `qualquer desenho do titulo da a mesma leitura`() {
        val certo = ler(ExtratoComoODoRelatorio(3, ExtratoComoODoRelatorio.Cabecalho.CERTO).letras())
        assertEquals(377, certo.linhas.size); assertEquals(59, certo.saldos.size)
        for (c in ExtratoComoODoRelatorio.Cabecalho.entries) {
            val letras = ExtratoComoODoRelatorio(3, c).letras()
            val a = LeitorExtrato.analisar(letras.filter { it.texto.isNotBlank() })
            assertEquals(21, a.cabecalhos.size, "$c")
            assertEquals(480f, assertNotNull(a.colunas?.valor, "$c"), 12f, "$c")
            assertEquals(560f, assertNotNull(a.colunas?.saldo, "$c"), 12f, "$c")
            assertEquals(certo.saldos, ler(letras).saldos, "$c")
            assertEquals(certo.linhas.map { it.dia to it.centavos }, ler(letras).linhas.map { it.dia to it.centavos }, "$c")
        }
    }

    /** Sem a coluna, um saldo com nome próprio entrava como lançamento. */
    @Test fun `saldo com outro nome na coluna do saldo nao vira lancamento, mesmo sem o titulo da coluna`() {
        val e = ExtratoFalso(); e.titulo("extrato conta corrente")
        e.escrever("Data", 30f); e.escrever("Lançamentos", 90f); e.escrever("Valor (R$)", 440f); e.y += 16f
        e.saldo("06/12/2026", "900,00"); e.linha("06/12/2026", "SDO CTA/APL AUTOMATICAS", "", "", "1.900,00"); e.linha("06/12/2026", "COMPRA DÉBITO", "PADARIA", "-10,00")
        e.saldo("05/12/2026", "910,00"); e.linha("05/12/2026", "COMPRA DÉBITO", "MERCADO", "-20,00"); e.linha("05/12/2026", "PIX ENVIADO", "MARINA", "-7,00")
        val lido = ler(e.letras)
        assertEquals(listOf(-1000L, -2000L, -700L), lido.linhas.map { it.centavos })
        assertEquals(90000L, lido.saldos["2026-12-06"])
    }

    private fun coladoComSaldo(doDia: ExtratoFalso.(String, String) -> Unit) = ExtratoFalso().apply {
        titulo("extrato conta corrente"); escrever("DataLançamentosDescriçãoValor (R$)Saldo (R$)", 30f); y += 16f
        doDia("06/12/2026", "900,00"); linha("06/12/2026", "COMPRA DÉBITO", "PADARIA", "-10,00")
        doDia("05/12/2026", "910,00"); linha("05/12/2026", "COMPRA DÉBITO", "MERCADO", "-20,00")
    }.letras

    @Test fun `titulo colado com o saldo do dia escrito na linha`() {
        val e = ler(coladoComSaldo { d, v -> linha(d, "SALDO DO DIA", "", "", v) })
        assertEquals(listOf(-1000L, -2000L), e.linhas.map { it.centavos }); assertEquals(setOf(90000L, 91000L), e.saldos.values.toSet())
    }

    @Test fun `titulo colado com o saldo na mesma linha da compra`() {
        val f = ExtratoFalso().apply { titulo("extrato conta corrente"); escrever("DataLançamentosDescriçãoValor (R$)Saldo (R$)", 30f); y += 16f
            linha("06/12/2026", "COMPRA DÉBITO", "PADARIA", "-10,00", "900,00"); linha("05/12/2026", "COMPRA DÉBITO", "MERCADO", "-20,00", "910,00") }
        val e = ler(f.letras)
        assertEquals(listOf(-1000L, -2000L), e.linhas.map { it.centavos }); assertEquals(90000L, e.saldos["2026-12-06"])
    }

    @Test fun `lancamento futuro com o valor na ultima coluna nao vira saldo`() {
        val e = ler(ExtratoFalso().apply { titulo("extrato conta corrente"); cabecalho(); titulo("Lançamentos futuros")
            linha("28/12/2026", "SAÍDA APLIC", "COFRINHOS", "", "-10,00"); linha("29/12/2026", "SAÍDA APLIC", "COFRINHOS", "", "-10,00")
            saldo("06/12/2026", "900,00"); linha("06/12/2026", "COMPRA DÉBITO", "PADARIA", "-10,00") }.letras)
        assertEquals(listOf(-1000L), e.linhas.map { it.centavos }); assertEquals(setOf("2026-12-06"), e.saldos.keys); assertEquals(2, e.futuros)
    }

    // ---------- achados da segunda revisão (24/12/2026) ----------

    @Test fun `saldo na mesma coluna do valor, com um futuro noutro lugar, nao apaga as compras`() {
        val e = ler(ExtratoFalso().apply { titulo("extrato conta corrente"); escrever("Data", 30f); escrever("Lançamentos", 90f); escrever("Valor (R$)", 440f); y += 16f
            titulo("Lançamentos futuros"); escrever("28/12/2026", 30f); escrever("SAÍDA APLIC", 90f); escrever("-10,00", 416f); y += 16f; titulo("Lançamentos")
            for (d in 6 downTo 4) { linha("0$d/12/2026", "SALDO DO DIA", "", "900,00"); linha("0$d/12/2026", "COMPRA DÉBITO", "PADARIA", "-1$d,00"); linha("0$d/12/2026", "COMPRA DÉBITO", "BAR", "-2$d,00") } }.letras)
        assertEquals(listOf(-1600L, -2600L, -1500L, -2500L, -1400L, -2400L), e.linhas.map { it.centavos })
    }

    @Test fun `titulo partido a esquerda dos numeros, sem linha de saldo, nao apaga as compras`() {
        val e = ExtratoFalso().apply { titulo("extrato conta corrente"); escrever("Data", 30f); escrever("Lançamentos", 90f); escrever("Valor", 415f); escrever("Saldo", 495f); y += 16f }
        for (i in e.letras.indices) if (e.letras[i].x > 414f && i % 2 == 0) e.letras[i] = e.letras[i].copy(x = e.letras[i].x - 1.7f)
        repeat(20) { e.linha("%02d/12/2026".format(1 + it), "COMPRA DÉBITO", "LOJA $it", "-10,00") }
        assertEquals(20, ler(e.letras).linhas.size)
    }

    @Test fun `os futuros acabam no primeiro saldo, mesmo com o nome abreviado`() {
        val e = ler(ExtratoFalso().apply { titulo("extrato conta corrente"); cabecalho(); titulo("Lançamentos futuros"); linha("28/12/2026", "SAÍDA APLIC", "COFRINHOS", "-10,00")
            linha("06/12/2026", "SDO CTA/APL", "", "", "900,00"); linha("06/12/2026", "COMPRA DÉBITO", "PADARIA", "-10,00") }.letras)
        assertEquals(listOf(-1000L), e.linhas.map { it.centavos }); assertEquals(1, e.futuros)
    }

    @Test fun `sem nenhum saldo no extrato, as colunas continuam desconhecidas`() {
        val e = ExtratoFalso(); e.titulo("extrato conta corrente")
        repeat(30) { e.linha("%02d/12/2026".format(1 + it % 28), "COMPRA DÉBITO", "LOJA $it", "-10,00") }
        assertEquals(null, LeitorExtrato.analisar(e.letras.filter { it.texto.isNotBlank() }).colunas?.saldo)
        assertEquals(30, ler(e.letras).linhas.size)
    }

    @Test fun `conta as linhas com valor que ficaram de fora`() {
        assertEquals(0, ler(ExtratoFalso.simples { saldo("05/12/2026", "80,00"); linha("05/12/2026", "COMPRA DÉBITO", "PADARIA", "-10,00") }).naoLidas)
        val e = ler(ExtratoFalso.simples {
            saldo("05/12/2026", "80,00"); linha("05/12/2026", "COMPRA DÉBITO", "PADARIA", "-10,00"); linha("", "COMPRA DÉBITO", "MERCADO", "-20,00"); linha("05/12/2026", "PIX ENVIADO", "MARINA", "~30,00")
        })
        assertEquals(1, e.linhas.size); assertEquals(2, e.naoLidas)
        assertTrue(ler(ExtratoComoODoRelatorio(3).letras()).naoLidas in 0..5)
    }
}
