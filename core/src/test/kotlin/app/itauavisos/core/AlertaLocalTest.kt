package app.itauavisos.core

import app.itauavisos.core.Apoio.aviso
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** E3: mais de 24 horas sem resposta do script gera uma notificação local (o caminho do e-mail pode estar quebrado). */
class AlertaLocalTest {
    private val hora = 3_600_000L
    private val agora = 1_800_000_000_000L

    private fun registro(contato: Long = 0, pendenteDesde: Long = 0): RegistroAvisos {
        val r = RegistroAvisos()
        if (contato > 0) r.anotarContato(contato, "0.4.0")
        if (pendenteDesde > 0) r.guardar(aviso(1).copy(horaChegadaMs = pendenteDesde))
        return r
    }

    @Test fun `script que respondeu ha menos de 24 horas nao gera alerta`() {
        assertFalse(AlertaLocal.semResposta(registro(contato = agora - 23 * hora), true, agora))
    }

    @Test fun `script calado ha mais de 24 horas gera alerta`() {
        val r = registro(contato = agora - 25 * hora)
        assertTrue(AlertaLocal.semResposta(r, true, agora))
        assertTrue(AlertaLocal.deveNotificar(r, true, agora))
    }

    @Test fun `sem configurar o envio nao ha o que avisar`() {
        assertFalse(AlertaLocal.semResposta(registro(contato = agora - 50 * hora), false, agora))
    }

    @Test fun `nunca respondeu mas ja ha aviso esperando ha mais de 24 horas`() {
        assertTrue(AlertaLocal.semResposta(registro(pendenteDesde = agora - 30 * hora), true, agora))
        assertFalse(AlertaLocal.semResposta(registro(pendenteDesde = agora - 2 * hora), true, agora))
        assertFalse(AlertaLocal.semResposta(registro(), true, agora))
    }

    @Test fun `no maximo uma notificacao a cada 24 horas, e volta a avisar se continuar sem resposta`() {
        val r = registro(contato = agora - 25 * hora)
        r.anotarAlertaLocal(agora - 2 * hora)
        assertFalse(AlertaLocal.deveNotificar(r, true, agora))
        assertTrue(AlertaLocal.deveNotificar(r, true, agora + 23 * hora))
        // O alerta anotado sobrevive à gravação.
        assertEquals(agora - 2 * hora, RegistroAvisos.deTexto(r.paraTexto()).alertaLocalMs)
    }
}
