package app.itauavisos.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AjustesTest {
    private val t = Apoio.HORA

    @Test fun `primeira versao vista so fica guardada`() {
        val r = RegistroAvisos()
        assertFalse(r.anotarVersaoSistema("xiaomi/v1", t))
        assertEquals("xiaomi/v1", r.sistema.versao)
        assertFalse(r.sistema.precisaConferir)
    }

    @Test fun `versao igual nao pede conferencia`() {
        val r = RegistroAvisos()
        r.anotarVersaoSistema("xiaomi/v1", t)
        assertFalse(r.anotarVersaoSistema("xiaomi/v1", t + 1))
        assertFalse(r.sistema.precisaConferir)
    }

    @Test fun `versao nova pede conferencia ate o Isaac conferir`() {
        val r = RegistroAvisos()
        r.anotarVersaoSistema("xiaomi/v1", t)
        assertTrue(r.anotarVersaoSistema("xiaomi/v2", t + 10))
        assertTrue(r.sistema.precisaConferir)
        assertEquals(t + 10, r.sistema.mudouEmMs)
        r.marcarConferido(t + 20)
        assertFalse(r.sistema.precisaConferir)
        // A mesma versão de novo não pede outra vez.
        assertFalse(r.anotarVersaoSistema("xiaomi/v2", t + 30))
        assertFalse(r.sistema.precisaConferir)
    }

    @Test fun `versao vazia e ignorada`() {
        val r = RegistroAvisos()
        r.anotarVersaoSistema("xiaomi/v1", t)
        assertFalse(r.anotarVersaoSistema("", t + 1))
        assertEquals("xiaomi/v1", r.sistema.versao)
    }

    @Test fun `so avisa o ajuste que estava ligado e caiu`() {
        val r = RegistroAvisos()
        // Primeira olhada: a bateria nunca foi liberada, então não é perda.
        assertEquals(emptySet(), r.anotarAjustes(acesso = true, bateria = false, agoraMs = t))
        assertEquals(setOf(Ajuste.ACESSO), r.anotarAjustes(acesso = false, bateria = false, agoraMs = t + 1))
        assertEquals(t + 1, r.sistema.alertaEmMs)
        // Continua desligado: não avisa de novo.
        assertEquals(emptySet(), r.anotarAjustes(acesso = false, bateria = false, agoraMs = t + 2))
        // Volta e cai de novo: avisa de novo.
        r.anotarAjustes(acesso = true, bateria = true, agoraMs = t + 3)
        assertEquals(setOf(Ajuste.ACESSO, Ajuste.BATERIA), r.anotarAjustes(acesso = false, bateria = false, agoraMs = t + 4))
    }

    @Test fun `mensagem do aviso no celular`() {
        assertNull(ConferenciaAjustes.mensagem(sistemaMudou = false, perdidos = emptySet()))
        assertEquals(
            "O sistema do celular foi atualizado. Toque para conferir os ajustes do app.",
            ConferenciaAjustes.mensagem(sistemaMudou = true, perdidos = emptySet()),
        )
        assertEquals(
            "O app perdeu o acesso a notificações. Sem ele, os avisos do Itaú não são lidos. Toque para ligar de novo.",
            ConferenciaAjustes.mensagem(sistemaMudou = false, perdidos = setOf(Ajuste.ACESSO)),
        )
        assertEquals(
            "O sistema do celular foi atualizado e o app perdeu o acesso a notificações e a liberação de bateria. " +
                "Sem eles, os avisos do Itaú não são lidos. Toque para ligar de novo.",
            ConferenciaAjustes.mensagem(sistemaMudou = true, perdidos = setOf(Ajuste.BATERIA, Ajuste.ACESSO)),
        )
        assertEquals(
            "O app perdeu a liberação de bateria. Sem ela, o Android pode parar a leitura dos avisos. Toque para ligar de novo.",
            ConferenciaAjustes.mensagem(sistemaMudou = false, perdidos = setOf(Ajuste.BATERIA)),
        )
    }

    @Test fun `a situacao do sistema sobrevive ao reinicio`() {
        val r = RegistroAvisos()
        r.anotarVersaoSistema("Xiaomi/fingerprint:14/UP1A/OS1.0.11.0:user/release-keys", t)
        r.anotarVersaoSistema("Xiaomi/fingerprint:14/UP1A/OS1.0.12.0:user/release-keys", t + 1)
        r.anotarAjustes(acesso = true, bateria = false, agoraMs = t + 2)
        val lido = RegistroAvisos.deTexto(r.paraTexto())
        assertEquals(r.sistema, lido.sistema)
    }

    @Test fun `linha do sistema estragada nao derruba o arquivo`() {
        val r = RegistroAvisos().apply { guardar(Apoio.aviso(1)); anotarVersaoSistema("v1", t) }
        val texto = r.paraTexto().replace(Regex("(?m)^sistema\t.*$"), "sistema\tx")
        val lido = RegistroAvisos.deTexto(texto)
        assertEquals(SituacaoSistema(), lido.sistema)
        assertEquals(1, lido.totalPendentes)
    }
}
