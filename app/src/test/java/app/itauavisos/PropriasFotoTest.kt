package app.itauavisos

import android.app.Activity
import android.app.AlertDialog
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import android.widget.ScrollView
import android.widget.TextView
import androidx.work.testing.WorkManagerTestInitHelper
import app.itauavisos.core.Aviso
import app.itauavisos.core.BuscaGastos
import app.itauavisos.core.Categorias
import java.io.File
import org.junit.After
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

/**
 * As fotos das suas categorias que `CriarCategoriaTelaTest` (82 a 88) e `CuidarDaCategoriaTelaTest` (89 a 96) não tiram: o reembolso com as 20, Onde foi e
 * a janela da Lista de gastos. Tudo inventado, em build/fotos-gastos.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xhdpi")
class PropriasFotoTest {
    private lateinit var app: Application
    private val agora = GastosInventados.geradoEm + 60_000
    /** Vinte, com os tamanhos que um nome pode ter: até as 24 letras. */
    private val vinte = listOf(
        "Pets", "Presentes", "Presente de aniversário", "Manutenção da motocicleta".take(24), "Curso", "Academia", "Livros", "Viagem", "Jogos", "Plantas",
        "Material de construção", "Cabeleireiro", "Fotografia", "Bicicleta", "Festa junina", "Marcenaria", "Doações", "Costura", "Aulas de natação", "Computador",
    )

    @Before fun antes() {
        app = RuntimeEnvironment.getApplication()
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        Caderno.recomecar()
        Livro.recomecar()
        ShadowAlertDialog.reset()
        TelaGastos.agora = { agora }
        TelaGastos.executar = { it.run() }
        TelaGastos.buscador = { BuscaGastos.Resultado.Novo(GastosInventados.completo()) }
        android.provider.Settings.Secure.putString(app.contentResolver, "enabled_notification_listeners", android.content.ComponentName(app, OuvinteItau::class.java).flattenToString())
        app.getSharedPreferences("configuracao", android.content.Context.MODE_PRIVATE).edit()
            .putString("endereco", "https://script.google.com/macros/s/" + "A".repeat(30) + "/exec").putString("chave_cifrada", "x").commit()
        Livro.guarda(app).mudar { it.comecarEm(agora - 20 * 86_400_000L) }
    }

    @After fun depois() {
        TelaGastos.agora = { System.currentTimeMillis() }
        TelaGastos.executar = { Thread(it).start() }
        TelaGastos.buscador = null
        app.getSharedPreferences("configuracao", android.content.Context.MODE_PRIVATE).edit().clear().commit()
    }

    // ---------- de que gasto o reembolso desconta, com as 20 ----------

    @Test fun `foto do reembolso com as 20`() = fotoDoReembolso("97-propria-reembolso-vinte", "98-propria-reembolso-vinte-fim")
    @Test @Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi", fontScale = 2f)
    fun `foto do reembolso com as 20 e a maior letra`() = fotoDoReembolso("99-propria-reembolso-letra-maxima", "100-propria-reembolso-letra-maxima-fim")

    /** Duas fotos: de onde a grade começa, e do fim dela, com Cancelar. */
    private fun fotoDoReembolso(comeco: String, fim: String) {
        val codigos = vinte.map { cria(it) }
        val id = chega("Pix recebido", "Você recebeu R$ 40,00 de Beltrana Exemplo.")
        val t = gastos()
        tocar(t, "Entrou R$ 40,00"); tocar(t, "Reembolso"); medir(t); medir(t)
        assertEquals("as nove, as 20 na ordem em que foram criadas, e Cancelar", Categorias.SAIDA + vinte + "Cancelar", falados(t).let { f -> f.subList(f.indexOf("Mercado"), f.indexOf("Cancelar") + 1) })
        (vinte + Categorias.SAIDA + "Cancelar").forEach { nome -> vista(t, nome).let { cabemOsTextos(it); assertTrue("$nome dá para tocar", it.height >= Pecas.TOQUE_DP * t.resources.displayMetrics.density) } }
        val r = t.findViewById<ScrollView>(R.id.rolagem_gastos)
        rolarAte(r, vista(t, "Mercado"), 160); foto(comeco, t)
        rolarAte(r, vista(t, vinte[12]), 0); foto(fim, t)
        tocar(t, vinte.last())
        assertEquals(Categorias.REEMBOLSO to codigos.last(), Livro.ler(app).gasto(id)!!.let { it.categoria to it.reembolsoDe })
    }

    // ---------- Onde foi ----------

    @Test fun `foto de Onde foi com as suas`() = fotoDeOndeFoi("101-propria-onde-foi")
    @Test @Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi", fontScale = 2f)
    fun `foto de Onde foi com as suas e a maior letra`() = fotoDeOndeFoi("102-propria-onde-foi-letra-maxima")

    private fun fotoDeOndeFoi(nome: String) {
        val nomes = listOf("Presentes", "Presente de aniversário", "Manutenção da motocicleta".take(24)); val codigos = nomes.map { cria(it) }
        val numeros = GastosInventados.completo().let { g ->
            g.copy(porCategoria = listOf(GastosInventados.categoria("Casa", 850, 850, 850, 850), GastosInventados.categoria("Mercado", 443, 590, 443, 388)) +
                codigos.mapIndexed { i, c -> GastosInventados.categoria(c, 1380 / (i + 1), 0, 1380 / (i + 1), 0) } + GastosInventados.categoria("cat-zzzzzz", 60, 70, 60, 60) + GastosInventados.categoria("Outros", 45, 90, 45, 90))
        }
        TelaGastos.buscador = { BuscaGastos.Resultado.Novo(numeros) }; TelaGastos.guarda(app).gravar(numeros)
        val t = gastos(); medir(t); medir(t)
        val titulo = todas(t.window.decorView).filterIsInstance<TextView>().first { it.text.toString() == "Onde foi" }
        rolarAte(t.findViewById(R.id.rolagem_gastos), titulo, 16); foto(nome, t)
        (nomes + "Sua categoria" + "Outros").forEach { n -> cabemOsTextos(todas(t.window.decorView).filterIsInstance<TextView>().last { it.text.toString() == n }) }
    }

    // ---------- a janela da Lista ----------

    @Test fun `foto da Lista com as suas na janela de categorias`() {
        vinte.take(4).forEach { cria(it) }
        chega("Compra aprovada", "Compra de R$ 77,00 aprovada no cartão final #a1b2, em LOJA EXEMPLO.")
        val t = Robolectric.buildActivity(TelaLista::class.java).setup().get()
        tocar(t, "R$ 77,00")
        val janela = ShadowAlertDialog.getLatestDialog() as AlertDialog
        val opcoes = janela.listView.adapter.let { a -> (0 until a.count).map { a.getItem(it).toString() } }
        assertEquals("logo depois de Outros", listOf("Outros") + vinte.take(4), opcoes.subList(opcoes.indexOf("Outros"), opcoes.indexOf("Outros") + 5))
        medir(t); medirJanela(janela); medirJanela(janela)
        val m = t.resources.displayMetrics; val b = Bitmap.createBitmap(m.widthPixels, m.heightPixels, Bitmap.Config.ARGB_8888); val c = Canvas(b)
        t.window.decorView.draw(c); c.drawColor(0x99000000.toInt())
        val v = janela.window!!.decorView; c.translate((m.widthPixels - v.width) / 2f, (m.heightPixels - v.height) / 2f); v.draw(c)
        guardar("103-propria-lista", b)
        shadowOf(janela).clickOnItem(opcoes.indexOf("Presentes")); ShadowLooper.idleMainLooper()
        assertTrue("a compra pergunta para quais", ShadowAlertDialog.getLatestDialog() !== janela)
    }

    // ---------- ajuda ----------

    private fun cria(nome: String): String = Livro.guarda(app).mudar { it.criarPropria(nome, agora) }!!
    private fun chega(titulo: String, texto: String): String {
        val id = "%064x".format(1)
        Caderno.guardar(app, Aviso(id, "com.itau", agora - 60_000, agora - 60_000, titulo, texto)); Livro.acompanhar(app, agora)
        return id
    }
    private fun gastos(): TelaGastos = Robolectric.buildActivity(TelaGastos::class.java, TelaGastos.paraOrganizar(app)).setup().get().also { ShadowLooper.idleMainLooper(); medir(it) }

    private fun medir(a: Activity) = a.resources.displayMetrics.let { m ->
        a.window.decorView.run { measure(exato(m.widthPixels), exato(m.heightPixels)); layout(0, 0, measuredWidth, measuredHeight) }
        ShadowLooper.idleMainLooper()
    }
    private fun medirJanela(j: AlertDialog) = app.resources.displayMetrics.let { m ->
        j.window!!.decorView.run { measure(exato(m.widthPixels * 9 / 10), View.MeasureSpec.makeMeasureSpec(m.heightPixels * 9 / 10, View.MeasureSpec.AT_MOST)); layout(0, 0, measuredWidth, measuredHeight) }
        ShadowLooper.idleMainLooper()
    }
    private fun exato(px: Int) = View.MeasureSpec.makeMeasureSpec(px, View.MeasureSpec.EXACTLY)
    private fun alto(v: View) = IntArray(2).also { v.getLocationOnScreen(it) }[1]
    /** Deixa [v] no alto da tela, com [folga] em cima, em dp. */
    private fun rolarAte(r: ScrollView, v: View, folga: Int) { r.scrollTo(0, r.scrollY + alto(v) - alto(r) - (folga * r.resources.displayMetrics.density).toInt()); ShadowLooper.idleMainLooper() }

    private fun foto(nome: String, a: Activity) = a.window.decorView.let { v -> guardar(nome, Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888).also { v.draw(Canvas(it)) }) }
    private fun guardar(nome: String, b: Bitmap) = File("build/fotos-gastos").apply { mkdirs() }.resolve("$nome.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }

    /** Nenhum texto cortado, nem no fim da linha nem embaixo. O espaço em que a linha quebra não conta na largura. */
    private fun cabemOsTextos(v: View) = todas(v).filterIsInstance<TextView>().forEach { x ->
        val l = x.layout
        assertTrue("${x.text} coube em ${x.width} por ${x.height}", (0 until l.lineCount).all { l.getEllipsisCount(it) == 0 && l.getLineMax(it) <= x.width } && l.getLineEnd(l.lineCount - 1) == x.text.length && l.height <= x.height)
    }
    private fun todas(v: View): List<View> = listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { todas(v.getChildAt(it)) } else emptyList()
    private fun falados(a: Activity) = todas(a.window.decorView).filter { it.isShown }.mapNotNull { it.contentDescription?.toString() }
    private fun vista(a: Activity, nome: String) = todas(a.window.decorView).first { it.isShown && it.contentDescription?.toString() == nome }
    private fun tocar(a: Activity, comeco: String) {
        (todas(a.window.decorView).firstOrNull { it.contentDescription?.startsWith(comeco) == true } ?: error("Sem a vista: $comeco em ${falados(a)}")).performClick(); ShadowLooper.idleMainLooper()
    }
}
