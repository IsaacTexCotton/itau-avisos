package app.itauavisos.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** As frases do Livre e das faturas. Tudo inventado. */
class TextosLivreTest {
    private val hoje = "2027-03-22"
    private fun f(total: Long, pago: Long, vence: String = "2027-04-10", passou: String? = null) = SituacaoFatura(
        FaturaOutra("c", "k", vence, total, "", "Compras", 0), "Cartão Azul",
        if (pago == 0L) emptyList() else listOf(PagamentoDaFatura("p", "2027-03-21", "Loja", pago, false)), passouPara = passou,
    )
    private fun p(conta: Long, itau: Long? = 0, outras: Long = 0, falta: FaltaFatura? = null, em: String = "2027-03-20", sobe: Long = 0, perguntas: List<PerguntaSaldo> = emptyList(), limite: Boolean = false, semUso: Boolean = false, cartao: String = "") =
        PainelLivre(SaldoDigitado(0, 0), naConta = conta, itau = itau, outras = outras, falta = falta, cartao = cartao, conferidoEm = em, podeSubir = sobe, perguntas = perguntas, limiteNaoBate = limite, extratoSemUso = semUso)
    private val q = PerguntaSaldo("a", "Joao Exemplo", "2027-03-19", 20000, entrou = true, achou = false)

    @Test fun `o alto diz o Livre e uma frase curta`() {
        assertEquals(Triple("Livre para gastar", "R$ 230,00", "Já descontei as faturas."), TextosLivre.topo(p(64000, 41000), hoje))
        assertEquals("Nenhuma fatura para pagar.", TextosLivre.topo(p(64000), hoje).third)
        assertEquals(Triple("Livre para gastar", "- R$ 530,00", "A conta está no limite do Itaú."), TextosLivre.topo(p(-12000, 41000), hoje))
        assertEquals("Sobe para R$ 641,00 se o Pix pagou a fatura.", TextosLivre.topo(p(94100, 0, 33000, sobe = 3000), hoje).third)
        assertEquals("Saldo conferido em 12/03.", TextosLivre.topo(p(64000, 41000, em = "2027-03-12"), hoje).third)
        assertEquals("1 para conferir. Toque aqui.", TextosLivre.topo(p(64000, perguntas = listOf(q)), hoje).third)
        assertEquals("O Itaú avisou que a conta entrou no limite. Confira o saldo.", TextosLivre.topo(p(64000, limite = true), hoje).third)
        assertEquals("O último extrato não serviu para o saldo. Confira com o Itaú.", TextosLivre.topo(p(64000, semUso = true), hoje).third)
    }

    @Test fun `sem a fatura o alto diz Na conta e o que falta`() {
        assertEquals(Triple("Na conta", "R$ 640,00", "Falta a fatura do Itaú para dizer o que está livre."), TextosLivre.topo(p(64000, null, falta = FaltaFatura.ITAU_VAZIA), hoje))
        assertEquals("Falta a fatura nova do Itaú para dizer o que está livre.", TextosLivre.topo(p(64000, 5, falta = FaltaFatura.ITAU_NOVA), hoje).third)
        assertEquals("Falta a fatura nova do Cartão da loja para dizer o que está livre.", TextosLivre.topo(p(64000, 5, falta = FaltaFatura.OUTRA_NOVA, cartao = "Cartão da loja"), hoje).third)
    }

    @Test fun `o progresso nao arredonda para cima, e so diz paga com falta zero`() {
        assertEquals("0 de 359", TextosLivre.progresso(f(35900, 0)))
        assertEquals("29 de 359", TextosLivre.progresso(f(35900, 2999)))
        assertEquals("358 de 359", TextosLivre.progresso(f(35999, 35899)))
        assertEquals("falta 0,30", TextosLivre.progresso(f(35890, 35860)))
        assertEquals("paga", TextosLivre.progresso(f(35900, 35900)))
        assertEquals("paga", TextosLivre.progresso(f(35900, 40000)))
        assertEquals("1.200 de 3.500", TextosLivre.progresso(f(350000, 120000)))
        assertEquals(0f to 1f, TextosLivre.fracao(f(35900, 0)) to TextosLivre.fracao(f(35900, 99999)))
        assertTrue(TextosLivre.fracao(f(35900, 35899)) < 1f)
    }

    @Test fun `o lugar Fatura diz o que ha nele`() {
        assertEquals("digitar" to null, TextosLivre.lugar(emptyList()))
        assertEquals("digitar" to null, TextosLivre.lugar(listOf(f(100, 100))))
        assertEquals("29 de 359", TextosLivre.lugar(listOf(f(100, 100), f(35900, 2900))).first)
        assertEquals("2 abertas" to null, TextosLivre.lugar(listOf(f(35900, 0), f(5000, 0))))
        assertEquals("Fatura do Cartão Azul, pagos R$ 29,00 de R$ 359,00, faltam R$ 330,00", TextosLivre.lugarFalado(listOf(f(35900, 2900))))
        assertEquals("Fatura, 2 abertas", TextosLivre.lugarFalado(listOf(f(35900, 0), f(5000, 0))))
        assertEquals("Fatura, digitar uma fatura", TextosLivre.lugarFalado(emptyList()))
    }

    @Test fun `o card da fatura`() {
        assertEquals("R$ 59,00" to "de R$ 359,00", TextosLivre.pagoDe(f(35900, 5900)))
        assertEquals("Faltam R$ 300,00. Vence em 10/04.", TextosLivre.apoio(f(35900, 5900), hoje))
        assertEquals("Falta R$ 1,00. Vence hoje.", TextosLivre.apoio(f(35900, 35800), "2027-04-10"))
        assertEquals("Faltam R$ 300,00. Venceu em 10/04.", TextosLivre.apoio(f(35900, 5900), "2027-04-11"))
        assertEquals("Paga em 21/03.", TextosLivre.apoio(f(35900, 35900), hoje))
        assertEquals("R$ 359,00" to "de R$ 359,00", TextosLivre.pagoDe(f(35900, 40000)))
        assertEquals("Paga em 21/03. R$ 41,00 a mais, em É meu.", TextosLivre.apoio(f(35900, 40000), hoje))
        assertEquals("R$ 100,00 passaram para a que vence em 10/05.", TextosLivre.apoio(f(35900, 25900, passou = "2027-05-10"), hoje))
    }

    @Test fun `depois de soltar`() {
        assertEquals("R$ 29,00 pagaram a fatura do Cartão Azul. Faltam R$ 330,00.", TextosLivre.pagou(2900, f(35900, 2900)))
        assertEquals("R$ 300,00 pagaram a fatura do Cartão Azul. Fatura paga.", TextosLivre.pagou(30000, f(35900, 35900)))
        assertEquals("Passa R$ 41,00 do que falta. Pagou assim mesmo?", TextosLivre.passaDoQueFalta(40000, f(35900, 0)))
        assertNull(TextosLivre.passaDoQueFalta(35900, f(35900, 0)))
    }

    @Test fun `as perguntas`() {
        assertEquals("Entrou R$ 200,00 de Joao Exemplo em 19/03. Já está no extrato que você colocou?", TextosLivre.pergunta(q))
        assertEquals("Entrou R$ 200,00 de Joao Exemplo em 19/03. O extrato tem um valor igual, com outro nome. É o mesmo?", TextosLivre.pergunta(q.copy(achou = true)))
        assertEquals("Saiu R$ 200,00 em 19/03: Joao Exemplo. O extrato tem um valor igual, com outro nome. É o mesmo?", TextosLivre.pergunta(q.copy(entrou = false, achou = true)))
    }

    @Test fun `de onde vem soma certo`() {
        val x = PainelLivre(
            SaldoDigitado(70000, 0), naConta = 64000, itau = 11000, outras = 30000, conferidoEm = "2027-03-18",
            partes = PartesDaConta(partida = 70000, partidaDia = "2027-03-18", saiu = 5000, entrou = 0, soNoExtrato = 1000, itauDigitada = 10000, itauDepois = 1000),
        )
        val linhas = TextosLivre.linhas(x, listOf(f(30000, 0)))
        assertEquals(
            listOf("Saldo que você digitou em 18/03" to "R$ 700,00", "Saiu depois, pelos avisos" to "- R$ 50,00", "Saiu, só no extrato" to "- R$ 10,00", "Na conta" to "R$ 640,00",
                "Cartão do Itaú, que você digitou" to "- R$ 100,00", "Compras avisadas depois" to "- R$ 10,00", "Cartão Azul, vence em 10/04" to "- R$ 300,00", "Livre para gastar" to "R$ 230,00"),
            linhas.map { it.nome to it.valor },
        )
        assertEquals(listOf("Na conta", "Livre para gastar"), linhas.filter { it.total }.map { it.nome })
        val semFatura = TextosLivre.linhas(x.copy(itau = null, falta = FaltaFatura.ITAU_VAZIA), emptyList())
        assertEquals("Na conta", semFatura.last().nome)
        val doExtrato = x.copy(partes = x.partes.copy(doExtrato = true, porFora = 100, itauPaga = 200))
        assertEquals("Saldo do extrato até 18/03", TextosLivre.linhas(doExtrato, emptyList()).first().nome)
        assertTrue("Já paguei, sem aviso" to "- R$ 1,00" in TextosLivre.linhas(doExtrato, emptyList()).map { it.nome to it.valor })
        assertTrue("Pagamento que o extrato trouxe" to "+ R$ 2,00" in TextosLivre.linhas(doExtrato, emptyList()).map { it.nome to it.valor })
    }

    @Test fun `o que pode faltar`() {
        assertEquals("Pode estar alto se depois de 20/03 saiu dinheiro sem aviso: boleto, débito automático, tarifa ou cofrinho. Compras novas no Cartão Azul só entram quando você digita a fatura.", TextosLivre.oQuePodeFaltar(p(1), listOf("Cartão Azul")))
        assertFalse("Compras novas" in TextosLivre.oQuePodeFaltar(p(1), emptyList()))
    }

    @Test fun `o saldo aceita negativo`() {
        assertEquals(-12000L, Dinheiro.lerComSinal("-120,00")); assertEquals(-12000L, Dinheiro.lerComSinal("- R$ 120"))
        assertEquals(12000L, Dinheiro.lerComSinal("120")); assertEquals(0L, Dinheiro.lerComSinal("0"))
        assertNull(Dinheiro.lerComSinal("-")); assertNull(Dinheiro.lerComSinal("12-0"))
    }
}
