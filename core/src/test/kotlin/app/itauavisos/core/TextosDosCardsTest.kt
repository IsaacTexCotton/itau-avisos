package app.itauavisos.core

import kotlin.test.Test
import kotlin.test.assertEquals

class TextosDosCardsTest {
    private val hoje = Horas.paraMs("2026-12-24T12:00:00-03:00")
    private fun g(e: Especie, centavos: Long, nome: String = "Loja A", ms: Long = hoje) =
        Gasto("$e$centavos$ms", ms, e, if (e == Especie.PIX_RECEBIDO || e == Especie.ESTORNO) ResumoAviso.Sinal.ENTRADA else ResumoAviso.Sinal.SAIDA, centavos, nome)
    private fun card(e: Especie, vararg v: Long) = CardDeGastos(v.map { g(e, it) })

    @Test fun `antes do toque, o card diz quantos mudam`() {
        assertEquals("Agora toque na categoria.", TextosDosCards.antes(card(Especie.COMPRA, 100), true))
        assertEquals("São 2 compras, R$ 3,00. A categoria vale para as 2 e para as próximas.", TextosDosCards.antes(card(Especie.COMPRA, 100, 200), true))
        assertEquals("São 2 compras, R$ 3,00. A categoria vale para as 2.", TextosDosCards.antes(card(Especie.COMPRA, 100, 200), false))
        assertEquals("São 2 Pix, R$ 3,00. Foi tudo pelo mesmo motivo? A categoria vale só para estes 2.", TextosDosCards.antes(card(Especie.PIX_ENVIADO, 100, 200), false))
        assertEquals("São 2 Pix, R$ 3,00. Outras entradas vale para os 2; Salário e Reembolso, um por um.", TextosDosCards.antes(card(Especie.PIX_RECEBIDO, 100, 200), false))
        assertEquals("Este dinheiro voltou. Toque na categoria da compra.", TextosDosCards.antes(card(Especie.ESTORNO, 100), false))
    }

    @Test fun `depois do toque, a frase conta o que mudou`() {
        assertEquals("R$ 1,00 foi para Mercado. Da próxima vez, este lugar entra sozinho.", TextosDosCards.depois(card(Especie.COMPRA, 100), "Mercado", "", true))
        assertEquals("2 Pix foram para Lazer.", TextosDosCards.depois(card(Especie.PIX_ENVIADO, 100, 200), "Lazer", "", false))
        assertEquals("R$ 1,00 foi para Reembolso de Casa.", TextosDosCards.depois(card(Especie.PIX_RECEBIDO, 100), Categorias.REEMBOLSO, "Casa", false))
    }

    @Test fun `o que falta fala do mes, e avisa quando so sobrou o antigo`() {
        val mes = Horas.inicioDoDia("2026-12-05")
        val deste = CardDeGastos(listOf(g(Especie.COMPRA, 500), g(Especie.COMPRA, 700, ms = mes - 1)))
        assertEquals("E mais 1 depois destes. Ao todo, faltam R$ 5,00 deste mês.", TextosDosCards.faltam(listOf(deste, card(Especie.PIX_RECEBIDO, 900)), 1, mes))
        val antigo = CardDeGastos(listOf(g(Especie.COMPRA, 700, ms = mes - 1)))
        assertEquals("E mais 1 depois destes. Tudo de antes deste mês: pode deixar para quando quiser.", TextosDosCards.faltam(listOf(antigo, antigo), 1, mes))
        assertEquals("E mais 1 depois destes.", TextosDosCards.faltam(listOf(antigo, card(Especie.PIX_RECEBIDO, 900)), 1, mes), "uma entrada do mês também é do mês")
    }

    @Test fun `a confirmacao diz para quem foi`() {
        assertEquals("Ignorar as 2?" to "São 2 compras em Loja A, R$ 3,00 no total. Não é gasto nem dinheiro que entrou, então deixa de contar nos seus números.", TextosDosCards.confirmar(card(Especie.COMPRA, 100, 200), Categorias.IGNORAR))
        assertEquals("Marcar os 2 como É meu?", TextosDosCards.confirmar(card(Especie.PIX_ENVIADO, 100, 200), Categorias.E_MEU).first)
    }
}
