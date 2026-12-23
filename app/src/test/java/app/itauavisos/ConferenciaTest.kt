package app.itauavisos

import android.app.Activity
import android.app.Application
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import app.itauavisos.core.Autoteste
import app.itauavisos.core.Autoteste.Resultado
import app.itauavisos.core.Vigia.Acao
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowBuild

/**
 * Autoteste diário e aviso de sistema atualizado (fim da tarefa 3.3), sem celular. Se a HyperOS entrega
 * a notificação de teste à leitura e se o app percebe a atualização de verdade só se prova no Redmi.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ConferenciaTest {
    private lateinit var app: Application
    private lateinit var nm: NotificationManager

    @Before fun antes() {
        app = RuntimeEnvironment.getApplication()
        nm = app.getSystemService(NotificationManager::class.java)
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        Caderno.recomecar()
        Livro.recomecar()
        OuvinteItau.conectado = false
    }

    private fun acesso(ligado: Boolean) {
        Settings.Secure.putString(
            app.contentResolver, "enabled_notification_listeners",
            if (ligado) ComponentName(app, OuvinteItau::class.java).flattenToString() else "",
        )
    }

    private fun notificacaoDeTeste() = shadowOf(nm).getNotification(AutotesteDiario.TAG, AutotesteDiario.ID_NOTIFICACAO)
    private fun alerta() = shadowOf(nm).getNotification(ConferirAjustes.ID_NOTIFICACAO)

    // Autoteste

    @Test fun `autoteste publica uma notificacao propria, silenciosa e escondida`() {
        acesso(true)
        assertNull(AutotesteDiario.rodar(app, 1_000))
        val n = notificacaoDeTeste()
        assertNotNull(n)
        assertEquals(AutotesteDiario.CANAL, n.channelId)
        assertEquals(1_000L, n.extras.getLong(AutotesteDiario.EXTRA_MARCA))
        val canal = nm.getNotificationChannel(AutotesteDiario.CANAL)
        assertEquals(NotificationManager.IMPORTANCE_MIN, canal.importance)
        assertNull(canal.sound)
        assertEquals(1_000L, Caderno.ler(app).autoteste.enviadoMs)
    }

    @Test fun `a leitura ve a notificacao de teste, o teste passa e ela sai da barra`() {
        acesso(true)
        AutotesteDiario.rodar(app, 1_000)
        val n = notificacaoDeTeste()
        assertTrue(AutotesteDiario.visto(app, app.packageName, AutotesteDiario.TAG, n.extras, 3_000))
        val a = Caderno.ler(app).autoteste
        assertEquals(Resultado.PASSOU, a.ultimoResultado)
        assertEquals(2_000L, a.demoraMs)
        assertNull(notificacaoDeTeste())
    }

    @Test fun `notificacao de outro app nao conta como autoteste`() {
        acesso(true)
        AutotesteDiario.rodar(app, 1_000)
        val n = notificacaoDeTeste()
        assertFalse(AutotesteDiario.visto(app, "com.itau", AutotesteDiario.TAG, n.extras, 2_000))
        assertFalse(AutotesteDiario.visto(app, app.packageName, null, n.extras, 2_000))
        assertEquals(1_000L, Caderno.ler(app).autoteste.enviadoMs)
    }

    @Test fun `nao visto no prazo, o vigia anota a falha e forca a reconexao`() {
        acesso(true)
        OuvinteItau.conectado = true
        AutotesteDiario.rodar(app, 1_000)
        VigiaLeitura.conferir(app, 1_000 + Autoteste.PRAZO_MS)
        val r = Caderno.ler(app)
        assertEquals(Resultado.FALHOU, r.autoteste.ultimoResultado)
        assertEquals(1, r.autoteste.falhasSeguidas)
        assertEquals(1, r.vigia.religamentos)
        assertNull(notificacaoDeTeste())
    }

    @Test fun `antes do prazo o vigia deixa o teste esperando`() {
        acesso(true)
        OuvinteItau.conectado = true
        AutotesteDiario.rodar(app, 1_000)
        VigiaLeitura.conferir(app, 1_000 + Autoteste.PRAZO_MS - 1)
        assertEquals(1_000L, Caderno.ler(app).autoteste.enviadoMs)
        assertNotNull(notificacaoDeTeste())
    }

    // Achados da revisão de 11/12/2026 à tarde (app 0.3.6)

    @Test fun `testar duas vezes seguidas nao conta falha`() {
        acesso(true)
        AutotesteDiario.rodar(app, 1_000)
        assertNull(AutotesteDiario.rodar(app, 5_000))
        val a = Caderno.ler(app).autoteste
        assertEquals(0, a.falhou)
        assertNull(a.ultimoResultado)
        assertEquals(1_000L, notificacaoDeTeste().extras.getLong(AutotesteDiario.EXTRA_MARCA))
    }

    @Test fun `autoteste vencido e falta do vigia na mesma passada forcam uma vez so`() {
        acesso(true)
        assertEquals(Acao.PEDIR_RELIGAR, VigiaLeitura.conferir(app, 1_000))
        AutotesteDiario.rodar(app, 2_000)
        VigiaLeitura.conferir(app, 2_000 + Autoteste.PRAZO_MS)
        val r = Caderno.ler(app)
        assertEquals(Resultado.FALHOU, r.autoteste.ultimoResultado)
        // 1 do pedido da primeira falta + 1 do autoteste; o vigia não força de novo na mesma passada.
        assertEquals(2, r.vigia.religamentos)
    }

    @Test fun `teste vencido com o acesso desligado nao conta falha nem forca`() {
        acesso(true)
        AutotesteDiario.rodar(app, 1_000)
        acesso(false)
        VigiaLeitura.conferir(app, 1_000 + Autoteste.PRAZO_MS)
        val r = Caderno.ler(app)
        assertEquals(Resultado.SEM_ACESSO, r.autoteste.ultimoResultado)
        assertEquals(0, r.autoteste.falhou)
        assertEquals(0, r.vigia.religamentos)
        assertNull(notificacaoDeTeste())
    }

    @Test fun `sem o acesso a notificacoes nao testa e anota o motivo`() {
        acesso(false)
        assertEquals(Resultado.SEM_ACESSO, AutotesteDiario.rodar(app, 1_000))
        assertNull(notificacaoDeTeste())
        assertEquals(Resultado.SEM_ACESSO, Caderno.ler(app).autoteste.ultimoResultado)
    }

    @Test fun `sem permissao de notificacoes nao testa e anota o motivo`() {
        acesso(true)
        shadowOf(nm).setNotificationsEnabled(false)
        assertEquals(Resultado.SEM_PERMISSAO, AutotesteDiario.rodar(app, 1_000))
        assertNull(notificacaoDeTeste())
    }

    @Test fun `o autoteste diario fica agendado junto com o vigia`() {
        VigiaLeitura.agendar(app)
        assertEquals(1, WorkManager.getInstance(app).getWorkInfosForUniqueWork("autoteste").get().size)
    }

    // Sistema atualizado e ajustes perdidos

    @Test fun `primeira versao vista nao avisa`() {
        assertNull(ConferirAjustes.conferir(app, 1_000, "xiaomi/v1"))
        assertNull(alerta())
    }

    @Test fun `sistema atualizado mostra um aviso que abre a conferencia, uma vez so`() {
        ConferirAjustes.conferir(app, 1_000, "xiaomi/v1")
        assertNotNull(ConferirAjustes.conferir(app, 2_000, "xiaomi/v2"))
        val n = alerta()
        assertNotNull(n)
        assertEquals(ConferirAjustes.CANAL, n.channelId)
        assertEquals(TelaConferencia::class.java.name, shadowOf(n.contentIntent).savedIntent.component?.className)
        assertTrue(Caderno.ler(app).sistema.precisaConferir)
        // A conferência seguinte do vigia não repete o aviso.
        assertNull(ConferirAjustes.conferir(app, 3_000, "xiaomi/v2"))
    }

    @Test fun `perder o acesso a notificacoes mostra um aviso`() {
        acesso(true)
        ConferirAjustes.conferir(app, 1_000, "xiaomi/v1")
        acesso(false)
        val texto = ConferirAjustes.conferir(app, 2_000, "xiaomi/v1")
        assertNotNull(texto)
        assertTrue(texto!!.contains("acesso a notificações"))
        assertNotNull(alerta())
    }

    @Test fun `a situacao que vai no envio le o acesso, a bateria e a versao do sistema`() {
        acesso(true)
        val a = Envio.ambiente(app)
        assertTrue(a.acessoNotificacoes)
        assertEquals(IconeFixo.semOtimizacaoDeBateria(app), a.bateriaLiberada)
        assertEquals(android.os.Build.DISPLAY.orEmpty(), a.versaoSistema)
        acesso(false)
        assertFalse(Envio.ambiente(app).acessoNotificacoes)
    }

    @Test fun `celular reiniciado depois da atualizacao percebe a versao nova`() {
        ShadowBuild.setFingerprint("xiaomi/v1")
        AoReiniciar().onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))
        assertNull(alerta())
        ShadowBuild.setFingerprint("xiaomi/v2")
        AoReiniciar().onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))
        assertNotNull(alerta())
        assertEquals("xiaomi/v2", Caderno.ler(app).sistema.versao)
    }

    // Tela de conferência

    @Test fun `a tela mostra os sete ajustes e os botoes abrem as telas certas`() {
        ShadowBuild.setFingerprint("xiaomi/v1")
        val tela = Robolectric.buildActivity(TelaConferencia::class.java).setup().get()
        val titulos = textos(tela).filter { Regex("^[1-7]\\. ").containsMatchIn(it) }
        assertEquals(7, titulos.size)

        botao(tela, "Abrir acesso às notificações").performClick()
        assertEquals(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS, shadowOf(tela).nextStartedActivity.action)

        botao(tela, "Abrir os avisos do app do Itaú").performClick()
        val itau = shadowOf(tela).nextStartedActivity
        assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, itau.action)
        assertEquals("com.itau", itau.getStringExtra(Settings.EXTRA_APP_PACKAGE))

        botao(tela, "Abrir as permissões do app").performClick()
        assertEquals(Intent.ACTION_AUTO_REVOKE_PERMISSIONS, shadowOf(tela).nextStartedActivity.action)
    }

    @Test fun `conferi tudo tira o aviso e a tela para de pedir`() {
        ShadowBuild.setFingerprint("xiaomi/v1")
        ConferirAjustes.conferir(app, 1_000)
        ShadowBuild.setFingerprint("xiaomi/v2")
        ConferirAjustes.conferir(app, 2_000)
        assertNotNull(alerta())
        val tela = Robolectric.buildActivity(TelaConferencia::class.java).setup().get()
        assertTrue(textos(tela).any { it.startsWith("O sistema do celular foi atualizado") })
        botao(tela, "Conferi tudo").performClick()
        assertFalse(Caderno.ler(app).sistema.precisaConferir)
        assertNull(alerta())
        assertTrue(tela.isFinishing)
    }

    @Test fun `a tela Verificacoes leva a conferencia`() {
        val tela = Robolectric.buildActivity(TelaVerificacoes::class.java).setup().get()
        botao(tela, "Conferir os ajustes do celular").performClick()
        assertEquals(TelaConferencia::class.java.name, shadowOf(tela).nextStartedActivity.component?.className)
    }

    private fun vistas(a: Activity): List<View> {
        val todas = ArrayList<View>()
        val fila = ArrayDeque<View>(listOf(a.window.decorView))
        while (fila.isNotEmpty()) {
            val v = fila.removeFirst()
            todas.add(v)
            if (v is ViewGroup) for (i in 0 until v.childCount) fila.add(v.getChildAt(i))
        }
        return todas
    }

    private fun textos(a: Activity) = vistas(a).filter { it !is Button && it is TextView }.map { (it as TextView).text.toString() }

    private fun botao(a: Activity, texto: String): Button =
        vistas(a).filterIsInstance<Button>().firstOrNull { it.text.toString() == texto } ?: error("Sem o botão: $texto")
}
