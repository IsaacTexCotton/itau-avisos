package app.itauavisos

import android.app.Activity
import android.app.Application
import android.app.NotificationManager
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Intent
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import androidx.work.testing.WorkManagerTestInitHelper
import app.itauavisos.core.Aviso
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

/**
 * Tela de diagnóstico, sem celular. O que a HyperOS responde de verdade para cada ajuste só se vê no Redmi.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DiagnosticoTelaTest {
    private lateinit var app: Application

    @Before fun antes() {
        app = RuntimeEnvironment.getApplication()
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

    private val textoDoAviso = "Pix recebido de R$ 987,65 de Fulano"

    private fun abrir(): Activity {
        Caderno.guardar(app, Aviso("a".repeat(64), "com.itau", 1_000, 2_000, "Pix recebido", textoDoAviso))
        return Robolectric.buildActivity(TelaDiagnostico::class.java).setup().get()
    }

    @Test fun `a tela Verificacoes leva ao diagnostico`() {
        val tela = Robolectric.buildActivity(TelaVerificacoes::class.java).setup().get()
        botao(tela, "Ver o diagnóstico").performClick()
        assertEquals(TelaDiagnostico::class.java.name, shadowOf(tela).nextStartedActivity.component?.className)
    }

    @Test fun `o aparelho le acesso, bateria, permissao, icone e versao do sistema`() {
        acesso(true)
        OuvinteItau.conectado = true
        var a = ColetaDiagnostico.aparelho(app)
        assertTrue(a.acessoNotificacoes)
        assertTrue(a.leituraConectada)
        assertTrue(a.permissaoNotificacoes)
        assertEquals(android.os.Build.DISPLAY.orEmpty(), a.versaoSistema)
        assertEquals(34, a.android)
        assertFalse(a.envioConfigurado)
        acesso(false)
        shadowOf(app.getSystemService(NotificationManager::class.java)).setNotificationsEnabled(false)
        a = ColetaDiagnostico.aparelho(app)
        assertFalse(a.acessoNotificacoes)
        assertFalse(a.permissaoNotificacoes)
    }

    // Revisão de 11/12/2026: com o canal do autoteste bloqueado, o autoteste não roda e a tela dizia que estava tudo bem.
    @Test fun `canal do autoteste bloqueado conta como sem permissao`() {
        assertTrue(ColetaDiagnostico.aparelho(app).permissaoNotificacoes)
        app.getSystemService(NotificationManager::class.java).createNotificationChannel(
            android.app.NotificationChannel(AutotesteDiario.CANAL, "Autoteste da leitura", NotificationManager.IMPORTANCE_NONE)
        )
        assertFalse(ColetaDiagnostico.aparelho(app).permissaoNotificacoes)
    }

    @Test fun `a tela mostra os problemas no topo e o relatorio sem texto de aviso`() {
        acesso(false)
        val t = textos(abrir())
        assertTrue(t.toString(), t.any { it.endsWith("problemas:") })
        assertTrue(t.toString(), t.any { it.startsWith("• O acesso a notificações está desligado") })
        val relatorio = t.first { it.startsWith("tipo: diagnostico") }
        assertTrue(relatorio.contains("acesso_notificacoes: desligado"))
        assertTrue(relatorio.contains("avisos_guardados: 1"))
        assertFalse(relatorio.contains("987,65"))
        assertFalse(relatorio.contains("Fulano"))
    }

    @Test fun `copiar poe o relatorio inteiro na area de transferencia`() {
        val tela = abrir()
        botao(tela, "Copiar o relatório").performClick()
        val copiado = app.getSystemService(ClipboardManager::class.java).primaryClip!!.getItemAt(0).text.toString()
        assertTrue(copiado.startsWith("tipo: diagnostico\n"))
        assertTrue(copiado.contains("pendentes: 1"))
        assertFalse(copiado.contains("987,65"))
    }

    @Test fun `compartilhar abre a escolha de app com o relatorio`() {
        val tela = abrir()
        botao(tela, "Compartilhar o relatório").performClick()
        val escolha = shadowOf(tela).nextStartedActivity
        assertEquals(Intent.ACTION_CHOOSER, escolha.action)
        @Suppress("DEPRECATION")
        val envio = escolha.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        assertEquals("text/plain", envio.type)
        assertTrue(envio.getStringExtra(Intent.EXTRA_TEXT)!!.startsWith("tipo: diagnostico\n"))
    }

    @Test fun `a tela so le e nao muda o caderno`() {
        val tela = abrir()
        val depois = Caderno.ler(app).paraTexto()
        botao(tela, "Atualizar").performClick()
        assertEquals(depois, Caderno.ler(app).paraTexto())
        assertNull(shadowOf(tela).nextStartedService)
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
