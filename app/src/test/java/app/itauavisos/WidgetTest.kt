package app.itauavisos

import android.app.Application
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.provider.Settings
import android.view.View
import android.widget.ImageButton
import android.widget.TextView
import androidx.work.testing.WorkManagerTestInitHelper
import app.itauavisos.core.Aviso
import app.itauavisos.core.PainelWidget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAppWidgetManager

/**
 * O widget da tela inicial, sem celular: o que ele mostra, o olho e os redesenhos. Textos inventados. Se o lançador da
 * HyperOS aceita o widget e o redesenha com a tela bloqueada, só o Redmi mostra.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WidgetTest {
    private lateinit var app: Application
    private lateinit var gerente: ShadowAppWidgetManager
    private val hora = 1_796_923_925_000L

    @Before fun antes() {
        app = RuntimeEnvironment.getApplication()
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        Caderno.recomecar()
        Livro.recomecar()
        OuvinteItau.conectado = false
        app.getSharedPreferences("widget", 0).edit().clear().commit()
        gerente = shadowOf(AppWidgetManager.getInstance(app))
    }

    private fun ligarAcesso() {
        Settings.Secure.putString(
            app.contentResolver, "enabled_notification_listeners",
            ComponentName(app, OuvinteItau::class.java).flattenToString(),
        )
    }

    private fun guardarPix() {
        Caderno.guardar(
            app,
            Aviso("ab".repeat(32), "com.itau", hora, hora + 500, "Feito. Pix enviado", "Você enviou R$ 50,00 para Fulano de Tal."),
        )
    }

    /** Põe um widget na tela e espera o desenho que o Android pede ao pôr. */
    private fun criar(): Int = gerente.createWidget(WidgetAvisos::class.java, R.layout.widget_avisos).also { WidgetTela.esperarFila() }

    private fun texto(raiz: View, id: Int) = raiz.findViewById<TextView>(id).text.toString()

    @Test fun `sem widget na tela, redesenhar nao faz nada e nao lanca`() {
        WidgetTela.atualizar(app)
        assertTrue(AppWidgetManager.getInstance(app).getAppWidgetIds(ComponentName(app, WidgetAvisos::class.java)).isEmpty())
    }

    @Test fun `comeca escondido - mostra estado e hora, mas nao o valor nem o nome`() {
        ligarAcesso()
        guardarPix()
        val id = criar()
        WidgetTela.atualizar(app, hora + 60_000)
        val raiz = gerente.getViewFor(id)
        assertTrue(texto(raiz, R.id.widget_conferido).startsWith("conferido "))
        assertEquals("- R$ ••• · ••• · 10/12 14:32", texto(raiz, R.id.widget_linha1))
        assertFalse(texto(raiz, R.id.widget_linha1).contains("Fulano"))
        assertEquals(View.GONE, raiz.findViewById<View>(R.id.widget_linha2).visibility)
        assertEquals(app.getString(R.string.widget_mostrar), raiz.findViewById<ImageButton>(R.id.widget_olho).contentDescription)
    }

    @Test fun `o olho mostra e esconde de novo`() {
        ligarAcesso()
        guardarPix()
        val id = criar()
        WidgetTela.alternarOlho(app)
        WidgetTela.atualizar(app, hora + 60_000)
        var raiz = gerente.getViewFor(id)
        assertEquals("- R$ 50,00 · Fulano de Tal · 10/12 14:32", texto(raiz, R.id.widget_linha1))
        assertEquals(app.getString(R.string.widget_esconder), raiz.findViewById<ImageButton>(R.id.widget_olho).contentDescription)
        WidgetTela.alternarOlho(app)
        WidgetTela.atualizar(app, hora + 60_000)
        raiz = gerente.getViewFor(id)
        assertEquals("- R$ ••• · ••• · 10/12 14:32", texto(raiz, R.id.widget_linha1))
    }

    @Test fun `o receptor do olho so troca com a acao do app`() {
        OlhoWidget().onReceive(app, Intent("outra.acao"))
        assertTrue(WidgetTela.escondido(app))
        OlhoWidget().onReceive(app, Intent(WidgetTela.ACAO_OLHO))
        WidgetTela.esperarFila()
        assertFalse(WidgetTela.escondido(app))
    }

    @Test fun `o vigia redesenha o widget`() {
        val id = criar()
        VigiaLeitura.conferir(app, hora)
        val raiz = gerente.getViewFor(id)
        // Acesso desligado: o vigia anota e o widget diz que a leitura parou.
        assertTrue(texto(raiz, R.id.widget_estado).startsWith("Leitura parada"))
        assertEquals("Nenhum movimento com valor ainda.", texto(raiz, R.id.widget_vazio))
        assertEquals(View.VISIBLE, raiz.findViewById<View>(R.id.widget_vazio).visibility)
    }

    @Test fun `o topo muda de cor e desenho com a situacao, e o toque abre o mesmo que o icone do app`() {
        ligarAcesso()
        val certo = PainelWidget.montar(Caderno.ler(app), true, hora, true)
        fun de(id: Int, v: View) = shadowOf(v.findViewById<View>(id).let { if (it is android.widget.ImageView) it.drawable else it.background }).createdFromResId
        fun desenhar(n: PainelWidget.Nivel) = WidgetTela.vista(app, certo.copy(nivel = n)).apply(app, android.widget.FrameLayout(app))
        mapOf(
            PainelWidget.Nivel.LENDO to (R.drawable.widget_topo_lendo to R.drawable.ic_marca),
            PainelWidget.Nivel.ATENCAO to (R.drawable.widget_topo_atencao to R.drawable.ic_atencao),
            PainelWidget.Nivel.PARADO to (R.drawable.widget_topo_parado to R.drawable.ic_parado),
        ).forEach { (nivel, esperado) ->
            val v = desenhar(nivel)
            assertEquals(nivel.name, esperado, de(R.id.widget_topo, v) to de(R.id.widget_desenho, v))
        }
        desenhar(PainelWidget.Nivel.LENDO).performClick()
        assertEquals(TelaGastos.ICONE, shadowOf(app).nextStartedActivity?.component?.className)
    }

    @Test fun `o manifesto declara o widget e o receptor do olho nao e exportado`() {
        val pm = app.packageManager
        val olho = pm.getReceiverInfo(ComponentName(app, OlhoWidget::class.java), 0)
        assertFalse(olho.exported)
        val widget = pm.getReceiverInfo(ComponentName(app, WidgetAvisos::class.java), android.content.pm.PackageManager.GET_META_DATA)
        assertTrue(widget.metaData.containsKey(AppWidgetManager.META_DATA_APPWIDGET_PROVIDER))
    }
}
