package app.itauavisos.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

// Números de cartão nos testes são montados em tempo de execução,
// para que nenhuma sequência com cara de cartão fique escrita no repositório.
class MascaraCartaoTest {
    private fun grupos(vararg g: String) = g.joinToString(" ")
    private val quatro = "7" + "3".repeat(3)

    @Test fun `final do cartao vira asteriscos`() {
        assertEquals(
            "Compra de R$ 45,90 aprovada no cartão final ****, em PADARIA CENTRAL.",
            MascaraCartao.mascarar("Compra de R$ 45,90 aprovada no cartão final $quatro, em PADARIA CENTRAL."),
        )
    }

    @Test fun `outras formas de dizer o final`() {
        assertEquals("cartão terminado em ****", MascaraCartao.mascarar("cartão terminado em $quatro"))
        assertEquals("final: ****", MascaraCartao.mascarar("final: $quatro"))
        assertEquals("Cartão **** usado", MascaraCartao.mascarar("Cartão $quatro usado"))
        assertEquals("TERMINAÇÃO ****", MascaraCartao.mascarar("TERMINAÇÃO $quatro"))
    }

    @Test fun `numero completo com ou sem espacos vira asteriscos`() {
        val g = "5" + "2".repeat(3)
        assertEquals("cartão ****.", MascaraCartao.mascarar("cartão ${grupos(g, g, g, g)}."))
        assertEquals("nº ****", MascaraCartao.mascarar("nº ${g + g + g + g}"))
        assertEquals("nº ****", MascaraCartao.mascarar("nº ${listOf(g, g, g, g).joinToString("-")}"))
    }

    @Test fun `valores, datas e horas nao mudam`() {
        val textos = listOf(
            "Pix recebido de R$ 1.234,56 de FULANO DE TAL às 14:32",
            "Compra de R$ 12.345.678,90 em 10/12/2026",
            "Fatura de dezembro: R$ 2.000,00, vence em 15/12",
            "Seu código de rastreio é AB123",
            "Parcela 3/10 de R$ 99,90",
        )
        for (t in textos) assertEquals(t, MascaraCartao.mascarar(t))
    }

    @Test fun `texto ja mascarado continua igual`() {
        val t = "cartão final ****"
        assertEquals(t, MascaraCartao.mascarar(t))
        assertFalse(MascaraCartao.temDigitosDeCartao(t))
    }

    @Test fun `trava detecta o que sobrou`() {
        assertTrue(MascaraCartao.temDigitosDeCartao("final $quatro"))
        assertFalse(MascaraCartao.temDigitosDeCartao(MascaraCartao.mascarar("final $quatro")))
    }
}
