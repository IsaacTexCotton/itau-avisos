package app.itauavisos.core

import app.itauavisos.core.Autoteste.Resultado
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Achados da revisão de 11/12/2026 à tarde (app 0.3.5), cada um provado antes da correção. */
class RevisaoAutotesteTest {
    private val t = Apoio.HORA

    @Test fun `testar de novo com um teste esperando nao conta falha e mantem o mesmo teste`() {
        val r = RegistroAvisos()
        val primeiro = r.iniciarAutoteste(t)
        assertNull(r.fecharAutoteste(t + 5_000))
        assertEquals(primeiro, r.iniciarAutoteste(t + 5_000))
        assertNull(r.autoteste.ultimoResultado)
        assertEquals(0, r.autoteste.falhou)
        // A leitura vendo a notificação republicada ainda fecha o mesmo teste.
        assertTrue(r.anotarAutotesteVisto(primeiro, t + 6_000))
        assertEquals(Resultado.PASSOU, r.autoteste.ultimoResultado)
    }

    @Test fun `teste vencido com o acesso desligado nao e falha da leitura`() {
        val r = RegistroAvisos()
        r.iniciarAutoteste(t)
        assertEquals(Resultado.SEM_ACESSO, r.fecharAutoteste(t + Autoteste.PRAZO_MS, acessoLigado = false))
        assertEquals(Resultado.SEM_ACESSO, r.autoteste.ultimoResultado)
        assertEquals(0, r.autoteste.falhou)
        assertEquals(0, r.autoteste.falhasSeguidas)
        assertEquals(0, r.autoteste.enviadoMs)
    }

    @Test fun `teste vencido com o acesso ligado continua falhando`() {
        val r = RegistroAvisos()
        r.iniciarAutoteste(t)
        assertEquals(Resultado.FALHOU, r.fecharAutoteste(t + Autoteste.PRAZO_MS, acessoLigado = true))
    }
}
