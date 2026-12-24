package app.itauavisos

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.TextView
import androidx.work.testing.WorkManagerTestInitHelper
import app.itauavisos.core.Aviso
import app.itauavisos.core.Categorias
import app.itauavisos.core.Extrato
import app.itauavisos.core.Horas
import app.itauavisos.core.LinhaExtrato
import app.itauavisos.core.PainelWidget
import app.itauavisos.core.PlanoExtrato
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
import java.io.File

/** Apagar o histórico pelas telas, com valores inventados. As fotos vão para build/fotos-gastos. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xhdpi")
class TelaApagarTest {
    private val app = RuntimeEnvironment.getApplication()
    /** Os avisos passam pela hora de verdade do celular na releitura: o teste usa a de agora. */
    private var agora = System.currentTimeMillis()
    private val dia = 86_400_000L
    private var n = 0

    @Before fun antes() {
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        Caderno.recomecar(); Livro.recomecar()
        TelaGastos.agora = { agora }
        Livro.guarda(app).mudar { it.comecarEm(agora - 20 * dia) }
    }
    @After fun depois() { TelaGastos.agora = { System.currentTimeMillis() } }

    private fun aviso(titulo: String, texto: String, ms: Long): Aviso =
        Aviso("%032x".format(1000 + ++n).repeat(2), "com.itau", ms, ms, titulo, texto).also { Caderno.guardar(app, it); Livro.acompanhar(app, agora) }
    private fun compra(loja: String, valor: String, ms: Long = agora - dia, extra: String = "") =
        aviso("Compra aprovada", "Compra$extra de R$ $valor aprovada no cartão final #a1b2, em $loja.", ms)
    private fun extrato(quantas: Int) = Livro.guarda(app).mudar { l ->
        val linhas = (1..quantas).map { LinhaExtrato(Horas.dia(agora - (2 + it % 60) * dia), "COMPRA DÉBITO", "LOJA EXEMPLO $it", -100L * it) }
        val p = PlanoExtrato.montar(Extrato(linhas, emptyMap(), 0), l, agora)
        l.importar(p.itens, p.itens.map { it.gasto.id }.toSet(), agora)
    }

    private fun vistas(v: View): List<View> = listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { vistas(v.getChildAt(it)) } else emptyList()
    private fun raiz(t: Activity) = t.findViewById<ViewGroup>(android.R.id.content)
    private fun textos(t: Activity) = vistas(raiz(t)).filterIsInstance<TextView>().map { it.text.toString() }
    private fun botao(t: Activity, comeco: String) = vistas(raiz(t)).filterIsInstance<Button>().first { it !is CheckBox && it.text.startsWith(comeco) }
    private fun tocar(t: Activity, comeco: String) { botao(t, comeco).performClick(); ShadowLooper.idleMainLooper() }
    private fun janela(): AlertDialog = ShadowAlertDialog.getLatestAlertDialog()
    private fun confirmar() { janela().getButton(AlertDialog.BUTTON_POSITIVE).performClick(); ShadowLooper.idleMainLooper() }
    private fun lista() = Robolectric.buildActivity(TelaLista::class.java).setup().get()
    private fun apagar() = Robolectric.buildActivity(TelaApagar::class.java).setup().get()

    private fun foto(nome: String, v: View, t: Activity) {
        ShadowLooper.idleMainLooper()
        val m = t.resources.displayMetrics
        v.measure(View.MeasureSpec.makeMeasureSpec(m.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(m.heightPixels, if (v === t.window.decorView) View.MeasureSpec.EXACTLY else View.MeasureSpec.AT_MOST))
        v.layout(0, 0, v.measuredWidth, v.measuredHeight)
        val b = Bitmap.createBitmap(v.measuredWidth, v.measuredHeight, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        File("build/fotos-gastos").apply { mkdirs() }.resolve("$nome.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun `girar a tela nao desmarca a opcao de esquecer os lugares`() {
        val a = compra("PADARIA EXEMPLO", "12,50")
        Livro.guarda(app).mudar { it.escolher(a.id, "Mercado")!! }
        val c = Robolectric.buildActivity(TelaApagar::class.java).setup()
        fun caixa() = vistas(raiz(c.get())).filterIsInstance<CheckBox>().single()
        caixa().performClick(); ShadowLooper.idleMainLooper()
        c.recreate()
        assertTrue(caixa().isChecked)
    }

    @Test fun `so o extrato, do comeco ao desfazer`() {
        compra("PADARIA EXEMPLO", "12,50"); extrato(351)
        val t = apagar()
        foto("28-apagar", t.window.decorView, t)
        tocar(t, "Apagar 351 gastos do extrato")
        assertEquals("Apagar 351 gastos do extrato?", shadowOf(janela()).title.toString())
        assertEquals("Apagar 351", janela().getButton(AlertDialog.BUTTON_POSITIVE).text.toString())
        foto("29-apagar-confirmar", janela().window!!.decorView, t)
        assertEquals(352, Livro.ler(app).todos.size)
        confirmar()
        assertTrue(t.isFinishing)
        assertEquals(TelaLista::class.java.name, shadowOf(t).nextStartedActivity.component!!.className)
        assertEquals(1, Livro.ler(app).todos.size)

        val l = lista()
        foto("30-lista-desfazer", l.window.decorView, l)
        assertTrue(textos(l).joinToString("\n"), textos(l).any { it.startsWith("Você apagou 351 gastos. Dá para desfazer até " + TelaLista.diaEHora(agora + 7 * dia)) })
        tocar(l, "Desfazer")
        assertEquals(352, Livro.ler(app).todos.size)
        assertFalse(textos(l).any { it.startsWith("Você apagou") })
    }

    @Test fun `cancelar nao apaga nada`() {
        extrato(3)
        val t = apagar()
        tocar(t, "Apagar 3 gastos do extrato")
        janela().getButton(AlertDialog.BUTTON_NEGATIVE).performClick(); ShadowLooper.idleMainLooper()
        assertEquals(3, Livro.ler(app).todos.size)
        assertFalse(t.isFinishing)
    }

    @Test fun `tudo some da lista, do widget e das verificacoes, e reabrir o app nao traz de volta`() {
        val a = compra("PADARIA EXEMPLO", "12,50"); compra("LOJA EXEMPLO", "10,00", extra = " parcelada em 3x"); extrato(2)
        Livro.guarda(app).mudar { it.escolher(a.id, "Mercado"); it.lancarSalario("a".repeat(64), 290000, agora - 3 * dia) }
        val t = apagar()
        vistas(raiz(t)).filterIsInstance<CheckBox>().single().performClick()
        tocar(t, "Apagar tudo (5 gastos)")
        val mensagem = shadowOf(janela()).message.toString()
        listOf("Salário", "parcelas", "esquece os lugares", "7 dias").forEach { assertTrue(mensagem, it in mensagem) }
        foto("31-apagar-tudo-confirmar", janela().window!!.decorView, t)
        confirmar()
        Livro.recomecar(); Caderno.recomecar()
        Livro.acompanhar(app, agora)
        assertEquals(0, Livro.ler(app).todos.size)
        assertEquals(0, Livro.ler(app).lugares.size)
        val v = Robolectric.buildActivity(TelaVerificacoes::class.java).setup().get()
        assertTrue(textos(v).any { it == "Nenhum aviso do Itaú ainda." })
        assertEquals(emptyList<String>(), PainelWidget.montar(Caderno.ler(app), true, agora, false, Livro.ler(app)::foiApagado).linhas)
        // Os avisos ainda não foram entregues: apagar o gasto não pode tirar o e-mail dele.
        assertEquals(2, Caderno.ler(app).totalPendentes)
        assertTrue(textos(apagar()).contains("Nada para apagar"))
        assertFalse(botao(apagar(), "Nada para apagar").isEnabled)
    }

    @Test fun `vencido o prazo, o texto do aviso entregue sai do celular`() {
        val a = compra("PADARIA EXEMPLO", "12,50"); val b = compra("LOJA EXEMPLO", "9,00")
        Caderno.guarda(app).mudar { it.marcarEntregue(a.id, "m1", agora) }
        Livro.apagar(app, tudo = true, lugares = false, agora)
        Livro.acompanhar(app, agora + 6 * dia)
        assertEquals(2, Caderno.ler(app).itensFila.size)
        Livro.acompanhar(app, agora + 7 * dia)
        assertEquals(listOf(b.id), Caderno.ler(app).itensFila.map { it.aviso.id })
    }

    @Test fun `apagar de vez pede confirmacao e tira a copia`() {
        extrato(2); Livro.apagar(app, tudo = false, lugares = false, agora)
        val l = lista()
        tocar(l, "Apagar de vez agora"); confirmar()
        assertFalse(textos(l).any { it.startsWith("Você apagou") })
        assertEquals(setOf(Categorias.IGNORAR), Livro.ler(app).paraEnviar(9).map { it.categoria }.toSet())
    }

    @Test fun `a lista leva a tela de apagar`() {
        val l = lista()
        tocar(l, "Apagar histórico")
        assertEquals(TelaApagar::class.java.name, shadowOf(l).nextStartedActivity.component!!.className)
    }

    @Test @Config(sdk = [34], qualifiers = "w320dp-h640dp-xhdpi", fontScale = 1.5f)
    fun `foto em celular estreito com letra grande`() {
        compra("PADARIA EXEMPLO", "12,50"); extrato(351)
        val t = apagar()
        foto("32-apagar-letra-grande", t.window.decorView, t)
        Livro.apagar(app, tudo = false, lugares = false, agora)
        val l = lista()
        foto("33-desfazer-letra-grande", l.window.decorView, l)
    }
}
