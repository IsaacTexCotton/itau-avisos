package app.itauavisos

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import androidx.work.testing.WorkManagerTestInitHelper
import app.itauavisos.core.Aviso
import app.itauavisos.core.Horas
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

/** Fotos de Organizar gastos e da Lista de gastos, com valores inventados, em build/fotos-gastos (o GitHub as guarda junto do PR). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xhdpi")
class TelaCardsFotoTest {
    private val app = RuntimeEnvironment.getApplication()
    private val agora = Horas.paraMs("2026-12-22T18:00:00-03:00")
    private var n = 0

    @Before fun antes() {
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        Caderno.recomecar()
        Livro.recomecar()
        TelaCards.agora = { agora }
        Livro.guarda(app).mudar { it.comecarEm(agora - 20 * 86_400_000L) }
        compra("PADARIA EXEMPLO", "7,50", 60); compra("PADARIA EXEMPLO", "9,00", 1500); compra("CINEMA EXEMPLO", "64,00", 2000)
        Livro.guarda(app).mudar { l -> l.pendentes.forEach { l.escolher(it.id, if ("CINEMA" in it.quem) "Lazer" else "Mercado") } }
        compra("PADARIA EXEMPLO", "8,00", 30)
        compra("POSTO AVENIDA EXEMPLO", "1.260,00", 20)
        chega("Feito. Pix enviado", "Você enviou R$ 80,00 para Marina Exemplo da Silva Santos.", 200)
        chega("Pix recebido", "Você recebeu R$ 2.900,00 de EMPRESA EXEMPLO LTDA.", 400)
        compra("FARMACIA CENTRAL", "27,90", 1400)
        compra("LOJA TUDO ONLINE", "79,90", 1700)
    }

    @After fun depois() { TelaCards.agora = { System.currentTimeMillis() } }

    private fun chega(titulo: String, texto: String, minutos: Int) {
        val ms = agora - minutos * 60_000L
        Caderno.guardar(app, Aviso("%064x".format(++n), "com.itau", ms, ms, titulo, texto))
        Livro.acompanhar(app, agora)
    }
    private fun compra(loja: String, valor: String, minutos: Int) = chega("Compra aprovada", "Compra de R$ $valor aprovada no cartão final #a1b2, em $loja.", minutos)

    private fun foto(nome: String, tela: Activity, inteira: Boolean = false): Bitmap {
        ShadowLooper.idleMainLooper()
        val raiz: View = if (inteira) (tela.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as ViewGroup).getChildAt(0) else tela.window.decorView
        val m = tela.resources.displayMetrics
        raiz.measure(View.MeasureSpec.makeMeasureSpec(m.widthPixels, View.MeasureSpec.EXACTLY),
            if (inteira) View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED) else View.MeasureSpec.makeMeasureSpec(m.heightPixels, View.MeasureSpec.EXACTLY))
        raiz.layout(0, 0, raiz.measuredWidth, raiz.measuredHeight)
        val b = Bitmap.createBitmap(raiz.measuredWidth, raiz.measuredHeight, Bitmap.Config.ARGB_8888)
        if (inteira) b.eraseColor(android.graphics.Color.WHITE)
        raiz.draw(Canvas(b))
        File("build/fotos-gastos").apply { mkdirs() }.resolve("$nome.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return b
    }
    private fun cards() = Robolectric.buildActivity(TelaCards::class.java, Intent(app, TelaCards::class.java)).setup().get()
    private fun vista(v: View, comeco: String): View? =
        if (v.contentDescription?.startsWith(comeco) == true) v else (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { vista(g.getChildAt(it), comeco) } }
    private fun tocar(a: Activity, comeco: String) { vista(a.window.decorView, comeco)!!.performClick(); ShadowLooper.idleMainLooper() }
    /** Tudo na tela, sem rolar: a decisão foi card e categoria juntos na mesma tela. */
    private fun cabe(a: Activity) = (a.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as ViewGroup).let { it.getChildAt(0).height <= it.height }

    @Test fun `foto dos cards, do dinheiro que entrou e da categoria aberta`() {
        val t = cards()
        foto("5-cards", t)
        assertTrue("os cards e as categorias cabem juntos", cabe(t))
        tocar(t, "Entrou R$ 2.900,00"); foto("6-cards-entrou", t)
        tocar(t, "Entrou R$ 2.900,00"); tocar(t, "Mercado"); foto("7-cards-categoria-aberta", t)
    }

    @Test fun `foto com o card no ar, em cima de uma categoria`() {
        val t = cards()
        foto("12-cards-arrastando", t)
        val card = vista(t.window.decorView, "R$ 27,90")!!
        val alvo = vista(t.window.decorView, "Saúde")!!
        fun centro(v: View) = IntArray(2).also { v.getLocationOnScreen(it) }.let { it[0] + v.width / 2f to it[1] + v.height / 2f }
        fun toque(acao: Int, onde: Pair<Float, Float>) =
            android.view.MotionEvent.obtain(0L, 10L, acao, onde.first, onde.second, 0).let { card.dispatchTouchEvent(it); it.recycle() }
        val (inicio, fim) = centro(card) to centro(alvo)
        toque(android.view.MotionEvent.ACTION_DOWN, inicio)
        toque(android.view.MotionEvent.ACTION_MOVE, inicio.first + 80 to inicio.second + 80)
        foto("12-cards-arrastando", t)          // desenha as opções de novo antes de o dedo chegar nelas
        toque(android.view.MotionEvent.ACTION_MOVE, fim)
        foto("12-cards-arrastando", t)
        toque(android.view.MotionEvent.ACTION_UP, fim)
        assertTrue(Livro.ler(app).todos.any { it.categoria == "Saúde" })
    }

    @Test fun `foto da lista`() {
        foto("8-lista", Robolectric.buildActivity(TelaLista::class.java).setup().get(), inteira = true)
    }

    @Test fun `foto sem nada para organizar`() {
        Livro.guarda(app).mudar { l -> l.pendentes.forEach { l.escolher(it.id, if (it.pedeEntrada) "Salário" else "Casa") } }
        foto("9-cards-vazio", cards())
    }

    @Test @Config(sdk = [34], qualifiers = "w320dp-h640dp-xhdpi", fontScale = 1.5f)
    fun `foto em celular estreito com letra grande`() { foto("10-cards-letra-grande", cards(), inteira = false) }

    @Test @Config(sdk = [34], qualifiers = "w360dp-h740dp-xhdpi")
    fun `num celular menor ainda cabe sem rolar`() {
        val t = cards()
        foto("11-cards-celular-menor", t)
        assertTrue(cabe(t))
    }
}
