package app.itauavisos

import android.app.Activity
import android.app.AlertDialog
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.work.testing.WorkManagerTestInitHelper
import app.itauavisos.core.Aviso
import app.itauavisos.core.Categorias
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowAlertDialog
import org.robolectric.shadows.ShadowLooper

/** As fotos da Divisão que `DivisaoTelaTest` (70 a 79) não tira: a janela de categorias da Lista de gastos. Tudo inventado, em build/fotos-gastos. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xhdpi")
class TelaDivisaoFotoTest {
    private lateinit var app: Application
    private val agora = GastosInventados.geradoEm + 60_000

    @Before fun antes() {
        app = RuntimeEnvironment.getApplication()
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        Caderno.recomecar()
        Livro.recomecar()
        Livro.guarda(app).mudar { it.comecarEm(agora - 20 * 86_400_000L) }
        Caderno.guardar(app, Aviso("%064x".format(1), "com.itau", agora - 60_000, agora - 60_000, "Feito. Pix enviado", "Você enviou R$ 600,00 para Beltrana Exemplo."))
        Livro.acompanhar(app, agora)
    }

    @Test fun `foto da Lista com a janela de categorias`() = fotoDaLista("80-divisao-lista-categorias")
    @Test @Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi", fontScale = 2f)
    fun `foto da Lista com a janela de categorias e a maior letra`() = fotoDaLista("81-divisao-lista-categorias-letra-maxima")

    private fun fotoDaLista(nome: String) {
        val t = Robolectric.buildActivity(TelaLista::class.java).setup().get()
        todas(t.window.decorView).first { it.contentDescription?.startsWith("R$ 600,00") == true }.performClick(); ShadowLooper.idleMainLooper()
        val janela = ShadowAlertDialog.getLatestDialog() as AlertDialog
        val opcoes = janela.listView.adapter.let { a -> (0 until a.count).map { a.getItem(it).toString() } }
        val divisao = opcoes.indexOf("Divisão (devolvi a parte de alguém)")
        assertEquals("entre Fatura e Ignorar", listOf("Fatura (pagou outro cartão)", "Ignorar (não conta)"), listOf(opcoes[divisao - 1], opcoes[divisao + 1]))
        // Com a maior letra a lista rola: a foto mostra a parte em que Divisão está.
        medir(janela, t); janela.listView.scrollListBy(janela.listView.height); medir(janela, t)
        foto(nome, t, janela)
        todas(janela.listView).filterIsInstance<TextView>().first { it.text.startsWith("Divisão") }.let { x ->
            val l = x.layout
            assertTrue("a linha inteira", l.getLineEnd(l.lineCount - 1) == x.text.length && (0 until l.lineCount).all { l.getEllipsisCount(it) == 0 } && l.height <= x.height)
        }
        shadowOf(janela).clickOnItem(divisao); ShadowLooper.idleMainLooper()
        assertEquals(Categorias.DIVISAO, Livro.ler(app).todos.single().categoria)
    }

    private fun medir(janela: AlertDialog, a: Activity) {
        val m = a.resources.displayMetrics
        janela.window!!.decorView.run {
            measure(View.MeasureSpec.makeMeasureSpec(m.widthPixels * 9 / 10, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(m.heightPixels * 9 / 10, View.MeasureSpec.AT_MOST))
            layout(0, 0, measuredWidth, measuredHeight)
        }
        ShadowLooper.idleMainLooper()
    }

    /** A Lista atrás, escurecida, e a janela no meio, como no celular. */
    private fun foto(nome: String, a: Activity, janela: AlertDialog) {
        val m = a.resources.displayMetrics
        val b = Bitmap.createBitmap(m.widthPixels, m.heightPixels, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        a.window.decorView.run {
            measure(View.MeasureSpec.makeMeasureSpec(m.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(m.heightPixels, View.MeasureSpec.EXACTLY))
            layout(0, 0, measuredWidth, measuredHeight); draw(c)
        }
        c.drawColor(0x99000000.toInt())
        val v = janela.window!!.decorView
        c.translate((m.widthPixels - v.width) / 2f, (m.heightPixels - v.height) / 2f); v.draw(c)
        File("build/fotos-gastos").apply { mkdirs() }.resolve("$nome.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun todas(v: View): List<View> = listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { todas(v.getChildAt(it)) } else emptyList()
}
