package app.itauavisos.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class MontadorDeAvisoTest {
    private val montador = MontadorDeAviso()
    private val hora = 1_796_923_925_000L
    private val quatro = "7" + "3".repeat(3)

    private fun notif(pacote: String = "com.itau", resumo: Boolean = false, curto: String? = "Compra de R$ 45,90 no cartão final $quatro", expandido: String? = null) =
        NotificacaoLida("k", pacote, resumo, hora, hora + 2000, "Compra aprovada", curto, expandido)

    @Test fun `aviso do Itau sai mascarado e com id`() {
        val a = assertNotNull(montador.montar(notif()))
        assertEquals("Compra de R$ 45,90 no cartão final ****", a.texto)
        assertFalse(MascaraCartao.temDigitosDeCartao(a.texto))
        assertEquals(64, a.id.length)
        assertEquals("com.itau", a.origem)
    }

    @Test fun `outro app e resumo de grupo nao viram aviso`() {
        assertNull(montador.montar(notif(pacote = "com.whatsapp")))
        assertNull(montador.montar(notif(resumo = true)))
    }

    @Test fun `hora em Brasilia`() {
        assertEquals("2026-12-10T14:32:05-03:00", Horas.isoBrasil(hora))
        assertEquals("10/12/2026 14:32", Horas.curtaBrasil(hora))
    }
}
