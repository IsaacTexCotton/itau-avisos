package app.itauavisos

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ScrollView
import androidx.work.testing.WorkManagerTestInitHelper
import app.itauavisos.core.Aviso
import app.itauavisos.core.BuscaGastos
import app.itauavisos.core.PainelWidget
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.File

/** Fotos do que não é a tela Gastos: Verificações, os ajustes, o diagnóstico, a primeira abertura, o widget e o ícone. Valores inventados. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xhdpi")
class TelasFotoTest {
    private val app = RuntimeEnvironment.getApplication()

    @Before fun antes() {
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        Caderno.recomecar()
        Livro.recomecar()
        TelaGastos.executar = { it.run() }
        TelaGastos.buscador = { BuscaGastos.Resultado.SemRede }
    }

    @After fun depois() {
        TelaGastos.executar = { Thread(it).start() }
        TelaGastos.buscador = null
        app.getSharedPreferences("configuracao", Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun tudoCerto() {
        val agora = System.currentTimeMillis()
        Settings.Secure.putString(app.contentResolver, "enabled_notification_listeners", ComponentName(app, OuvinteItau::class.java).flattenToString())
        app.getSharedPreferences("configuracao", Context.MODE_PRIVATE).edit()
            .putString("endereco", "https://script.google.com/macros/s/" + "A".repeat(30) + "/exec").putString("chave_cifrada", "x").commit()
        Caderno.guarda(app).mudar { r ->
            r.anotarVigia(agora - 600_000, conectado = true)
            r.iniciarAutoteste(agora - 7_200_000)
            r.anotarAutotesteVisto(agora - 7_200_000, agora - 7_199_000)
            r.anotarContato(agora - 900_000, "0.11.0")
        }
        Caderno.guardar(app, Aviso("ab".repeat(32), "com.itau", agora - 900_000, agora - 900_000, "Compra aprovada", "Compra de R$ 32,50 aprovada no cartão final #a1b2, em PADARIA EXEMPLO."))
    }

    private fun foto(nome: String, v: View, largura: Int, altura: Int? = null) {
        ShadowLooper.idleMainLooper()
        v.measure(View.MeasureSpec.makeMeasureSpec(largura, View.MeasureSpec.EXACTLY),
            if (altura == null) View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED) else View.MeasureSpec.makeMeasureSpec(altura, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, v.measuredWidth, v.measuredHeight)
        val b = Bitmap.createBitmap(v.measuredWidth, v.measuredHeight, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        File("build/fotos-gastos").apply { mkdirs() }.resolve("$nome.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(b.height > 50)
    }

    /** A tela como ela abre, e depois inteira, sem rolagem. */
    private fun fotos(nome: String, a: Activity) {
        val m = a.resources.displayMetrics
        foto(nome, a.window.decorView, m.widthPixels, m.heightPixels)
        val rolagem = vistas(a.window.decorView).filterIsInstance<ScrollView>().first()
        foto("$nome-inteira", rolagem.getChildAt(0), m.widthPixels)
    }
    private fun vistas(v: View): List<View> = listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { vistas(v.getChildAt(it)) } else emptyList()

    @Test fun `fotos das telas com tudo certo`() {
        tudoCerto()
        fotos("20-verificacoes", Robolectric.buildActivity(TelaVerificacoes::class.java).setup().get())
        fotos("21-conferencia", Robolectric.buildActivity(TelaConferencia::class.java).setup().get())
        fotos("22-diagnostico", Robolectric.buildActivity(TelaDiagnostico::class.java).setup().get())
    }

    @Test fun `fotos da primeira abertura`() {
        fotos("23-primeira-abertura", Robolectric.buildActivity(TelaGastos::class.java).setup().get())
        fotos("24-verificacoes-sem-acesso", Robolectric.buildActivity(TelaVerificacoes::class.java).setup().get())
    }

    /** Do Android 15 em diante a tela passa por baixo da barra de status, e quem pinta essa parte é o app. */
    @Test fun `atras da barra de status a cor e a da faixa, tambem com a tela rolada`() {
        tudoCerto()
        for (tela in listOf(TelaGastos::class.java, TelaVerificacoes::class.java)) {
            val a = Robolectric.buildActivity(tela).setup().get()
            val raiz = a.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
            @Suppress("DEPRECATION")
            raiz.dispatchApplyWindowInsets(android.view.WindowInsets.Builder().setSystemWindowInsets(android.graphics.Insets.of(0, 60, 0, 40)).build())
            assertTrue("${raiz.paddingTop} e ${raiz.paddingBottom}", raiz.paddingTop == 60 && raiz.paddingBottom == 40)
            val rolagem = vistas(raiz).filterIsInstance<ScrollView>().first()
            for (desce in listOf(0, 400)) {
                rolagem.scrollTo(0, desce)
                raiz.measure(View.MeasureSpec.makeMeasureSpec(786, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(900, View.MeasureSpec.EXACTLY))
                raiz.layout(0, 0, 786, 900)
                val b = Bitmap.createBitmap(786, 900, Bitmap.Config.ARGB_8888)
                raiz.draw(Canvas(b).apply { translate(-raiz.scrollX.toFloat(), -raiz.scrollY.toFloat()) })
                assertTrue("$tela rolada $desce", listOf(5, 390, 780).all { x -> listOf(1, 30, 58).all { y -> b.getPixel(x, y) == Cores.TANGERINA } })
                assertTrue(b.getPixel(390, 880) == android.graphics.Color.WHITE)
            }
        }
    }

    @Test fun `fotos do widget e do icone`() {
        tudoCerto()
        val d = app.resources.displayMetrics.density
        val agora = System.currentTimeMillis()
        val certo = PainelWidget.montar(Caderno.ler(app), true, agora, false)
        val casos = mapOf("lendo" to certo, "atencao" to certo.copy(nivel = PainelWidget.Nivel.ATENCAO, estado = "Atenção: envio ao Gmail parado"),
            "parado" to certo.copy(nivel = PainelWidget.Nivel.PARADO, estado = "Leitura parada: desconectada", escondido = true))
        casos.forEach { (nome, painel) ->
            foto("25-widget-$nome", WidgetTela.vista(app, painel).apply(app, FrameLayout(app)), (330 * d).toInt())
        }
        // Três movimentos, o máximo: precisa caber na altura mínima que o widget declara.
        val cheio = certo.copy(linhas = List(3) { certo.linhas[0] })
        val v = WidgetTela.vista(app, cheio).apply(app, FrameLayout(app))
        foto("25-widget-cheio", v, (330 * d).toInt())
        val minimo = android.appwidget.AppWidgetManager.getInstance(app).let { app.packageManager.getReceiverInfo(ComponentName(app, WidgetAvisos::class.java), android.content.pm.PackageManager.GET_META_DATA) }
            .loadXmlMetaData(app.packageManager, android.appwidget.AppWidgetManager.META_DATA_APPWIDGET_PROVIDER)!!.let { x ->
                while (x.next() != org.xmlpull.v1.XmlPullParser.START_TAG) Unit
                app.obtainStyledAttributes(x, intArrayOf(android.R.attr.minResizeHeight)).getDimensionPixelSize(0, 0)
            }
        assertTrue("${v.height} em $minimo", minimo > 0 && v.height <= minimo)
        val icone = app.getDrawable(R.mipmap.ic_canhoto)!!
        val b = Bitmap.createBitmap(432, 432, Bitmap.Config.ARGB_8888)
        icone.setBounds(0, 0, 432, 432); icone.draw(Canvas(b))
        File("build/fotos-gastos/26-icone.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(b.getPixel(216, 40) == Cores.TANGERINA)
    }
}
