package app.itauavisos.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** O alerta curto no começo da tela Gastos, que agora é a primeira do app: só aparece quando há algo para o Isaac resolver. */
class AlertaGastosTest {
    private val hora = 3_600_000L
    private val agora = Apoio.HORA + 10 * hora

    private fun saudavel() = RegistroAvisos().apply {
        anotarVigia(agora - 10 * 60_000L, conectado = true)
        iniciarAutoteste(agora - 2 * hora)
        anotarAutotesteVisto(agora - 2 * hora, agora - 2 * hora + 1000)
    }
    private fun alerta(r: RegistroAvisos = saudavel(), acesso: Boolean = true, configurado: Boolean = true, notifica: Boolean = true) =
        AlertaGastos.montar(r, acesso, configurado, notifica, agora)

    @Test fun `tudo certo, nada na tela`() { assertNull(alerta()) }

    @Test fun `na primeira abertura, com o acesso ligado, o que ainda nao rodou nao e problema`() {
        assertNull(alerta(RegistroAvisos()))
        assertNull(alerta(RegistroAvisos().apply { anotarVigia(agora, conectado = true) }))
    }

    @Test fun `leitura parada vem antes de tudo`() {
        val a = assertNotNull(alerta(RegistroAvisos().apply { parar("chave_invalida") }, acesso = false, configurado = false, notifica = false))
        assertEquals(PainelWidget.Nivel.PARADO, a.nivel)
        assertEquals("Leitura parada: acesso a notificações desligado", a.texto)
        val caiu = saudavel().apply { anotarVigia(agora - 60_000L, conectado = false); anotarVigia(agora, conectado = false) }
        assertEquals(PainelWidget.Nivel.PARADO, alerta(caiu, notifica = false)!!.nivel)
    }

    @Test fun `sem permissao de notificacoes o alerta diz qual falta`() {
        val a = assertNotNull(alerta(notifica = false))
        assertEquals(PainelWidget.Nivel.ATENCAO, a.nivel)
        assertEquals("Atenção: falta a permissão de notificações", a.texto)
    }

    @Test fun `com a permissao devolvida, o autoteste antigo que ficou sem ela nao vira alerta`() {
        val r = saudavel().apply { anotarAutotesteImpedido(Autoteste.Resultado.SEM_PERMISSAO, agora - hora) }
        assertNull(alerta(r))
        assertEquals("Atenção: falta a permissão de notificações", alerta(r, notifica = false)!!.texto)
        assertEquals("Atenção: autoteste sem permissão de notificação", PainelWidget.montar(r, true, agora, true).estado, "o widget não confere a permissão")
    }

    @Test fun `envio parado aparece mesmo antes do primeiro vigia`() {
        assertTrue("envio" in alerta(RegistroAvisos().apply { parar("chave_invalida") })!!.texto)
    }

    @Test fun `vigia atrasado aparece como no widget`() {
        val r = saudavel()
        val a = AlertaGastos.montar(r, true, true, true, agora + 3 * hora)
        assertEquals(PainelWidget.montar(r, true, agora + 3 * hora, true).estado, a!!.texto)
    }

    @Test fun `script calado ha mais de um dia so conta com o envio configurado`() {
        val r = saudavel().apply { anotarContato(agora - 25 * hora, "0.11.0") }
        assertEquals("Atenção: o script não responde há mais de 24 horas", alerta(r)!!.texto)
        assertNull(alerta(r, configurado = false), "sem configurar, quem fala é o recado da configuração")
    }

    @Test fun `na tela Gastos o alerta diz o que muda para ele, e que e so tocar`() {
        fun diz(a: AlertaGastos?) = assertNotNull(a).consequencia
        assertEquals("Os gastos novos não estão entrando. Toque para resolver.", diz(alerta(acesso = false)))
        assertEquals("O app não consegue perguntar a categoria dos gastos novos. Toque para resolver.", diz(alerta(notifica = false)))
        assertEquals("Algum gasto novo pode estar ficando de fora. Toque para resolver.", diz(alerta(saudavel().apply { anotarVigia(agora, conectado = false) })))
        val parado = "Os gastos novos não estão chegando aos números desta tela. Toque para resolver."
        assertEquals(parado, diz(alerta(saudavel().apply { parar("chave_invalida") })))
        assertEquals(parado, diz(alerta(saudavel().apply { anotarContato(agora - 25 * hora, "0.11.0") })))
    }
}
