package app.itauavisos.core

import app.itauavisos.core.Autoteste.Resultado
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AutotesteTest {
    private val t = Apoio.HORA
    private val prazo = Autoteste.PRAZO_MS

    @Test fun `visto dentro do prazo passa`() {
        val r = RegistroAvisos()
        val enviado = r.iniciarAutoteste(t)
        assertTrue(r.anotarAutotesteVisto(enviado, t + 2_000))
        val a = r.autoteste
        assertEquals(Resultado.PASSOU, a.ultimoResultado)
        assertEquals(t + 2_000, a.ultimoResultadoMs)
        assertEquals(2_000, a.demoraMs)
        assertEquals(0, a.enviadoMs)
        assertEquals(1, a.passou)
    }

    @Test fun `antes do prazo ainda espera`() {
        val r = RegistroAvisos()
        r.iniciarAutoteste(t)
        assertNull(r.fecharAutoteste(t + prazo - 1))
        assertEquals(t, r.autoteste.enviadoMs)
        assertNull(r.autoteste.ultimoResultado)
    }

    @Test fun `nao visto ate o prazo falha e conta seguidas`() {
        val r = RegistroAvisos()
        r.iniciarAutoteste(t)
        assertEquals(Resultado.FALHOU, r.fecharAutoteste(t + prazo))
        r.iniciarAutoteste(t + 1000 * prazo)
        assertEquals(Resultado.FALHOU, r.fecharAutoteste(t + 1001 * prazo))
        assertEquals(2, r.autoteste.falhasSeguidas)
        assertEquals(2, r.autoteste.falhou)
        val enviado = r.iniciarAutoteste(t + 2000 * prazo)
        r.anotarAutotesteVisto(enviado, t + 2000 * prazo + 1)
        assertEquals(0, r.autoteste.falhasSeguidas)
    }

    @Test fun `visto depois de falhar nao muda o resultado`() {
        val r = RegistroAvisos()
        val enviado = r.iniciarAutoteste(t)
        r.fecharAutoteste(t + prazo)
        assertFalse(r.anotarAutotesteVisto(enviado, t + prazo + 1))
        assertEquals(Resultado.FALHOU, r.autoteste.ultimoResultado)
    }

    @Test fun `notificacao de um teste antigo nao vale para o novo`() {
        val r = RegistroAvisos()
        val antigo = r.iniciarAutoteste(t)
        r.iniciarAutoteste(t + prazo * 200)
        assertFalse(r.anotarAutotesteVisto(antigo, t + prazo * 200 + 1))
        assertEquals(t + prazo * 200, r.autoteste.enviadoMs)
    }

    @Test fun `comecar um teste novo fecha o anterior nao visto como falha`() {
        val r = RegistroAvisos()
        r.iniciarAutoteste(t)
        r.iniciarAutoteste(t + prazo * 200)
        assertEquals(Resultado.FALHOU, r.autoteste.ultimoResultado)
        assertEquals(1, r.autoteste.falhou)
    }

    @Test fun `sem acesso ou sem permissao fica anotado sem contar como falha da leitura`() {
        val r = RegistroAvisos()
        r.anotarAutotesteImpedido(Resultado.SEM_ACESSO, t)
        assertEquals(Resultado.SEM_ACESSO, r.autoteste.ultimoResultado)
        assertEquals(0, r.autoteste.falhou)
        assertEquals(0, r.autoteste.enviadoMs)
    }

    @Test fun `a situacao do autoteste sobrevive ao reinicio`() {
        val r = RegistroAvisos()
        val e = r.iniciarAutoteste(t)
        r.anotarAutotesteVisto(e, t + 5)
        r.iniciarAutoteste(t + prazo * 200)
        val lido = RegistroAvisos.deTexto(r.paraTexto())
        assertEquals(r.autoteste, lido.autoteste)
    }

    @Test fun `linha do autoteste estragada nao derruba o arquivo`() {
        val r = RegistroAvisos().apply { guardar(Apoio.aviso(1)); iniciarAutoteste(t) }
        val texto = r.paraTexto().replace(Regex("(?m)^autoteste\t.*$"), "autoteste\tx")
        val lido = RegistroAvisos.deTexto(texto)
        assertEquals(SituacaoAutoteste(), lido.autoteste)
        assertEquals(1, lido.totalPendentes)
    }
}
