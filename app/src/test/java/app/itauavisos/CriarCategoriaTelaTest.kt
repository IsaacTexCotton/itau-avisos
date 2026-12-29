package app.itauavisos

import android.app.Activity
import android.app.AlertDialog
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.CheckedTextView
import android.widget.EditText
import android.widget.ListView
import android.widget.ScrollView
import android.widget.TextView
import androidx.work.testing.WorkManagerTestInitHelper
import app.itauavisos.core.Alcance
import app.itauavisos.core.Aviso
import app.itauavisos.core.BuscaGastos
import app.itauavisos.core.Categorias
import app.itauavisos.core.Gasto
import app.itauavisos.core.Horas
import org.junit.After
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
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowAlertDialog
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.util.concurrent.TimeUnit

/** Dar um nome ao que acabou de ir para Outros: escolher uma das suas ou criar. Tudo inventado. As fotos vão para build/fotos-gastos, de 82 em diante. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xhdpi")
class CriarCategoriaTelaTest {
    private lateinit var app: Application
    private val agora = GastosInventados.geradoEm + 60_000
    private var n = 0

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
        Livro.guarda(app).mudar { it.comecarEm(agora - 50 * 86_400_000L) }
    }

    @After fun depois() {
        TelaGastos.agora = { System.currentTimeMillis() }
        TelaGastos.executar = { Thread(it).start() }
        TelaGastos.buscador = null
        app.getSharedPreferences("configuracao", android.content.Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun chega(titulo: String, texto: String, dia: String? = null): Gasto {
        n++
        val id = "%016x%048x".format(n, n)
        val ms = dia?.let { Horas.paraMs("${it}T12:00:00-03:00") } ?: (agora - 60_000L * (50 - n))
        Caderno.guardar(app, Aviso(id, "com.itau", ms, ms, titulo, texto))
        Livro.acompanhar(app, agora)
        return Livro.ler(app).gasto(id)!!
    }
    private fun compra(valor: String = "77,00", loja: String = "LOJA EXEMPLO", dia: String? = null) = chega("Compra aprovada", "Compra de R$ $valor aprovada no cartão final #a1b2, em $loja.", dia)
    private fun pix(valor: String = "90,00", nome: String = "Beltrana Exemplo", dia: String? = null) = chega("Feito. Pix enviado", "Você enviou R$ $valor para $nome.", dia)
    private fun recebido(valor: String = "40,00") = chega("Pix recebido", "Você recebeu R$ $valor de Beltrana Exemplo.")
    private fun Gasto.emOutros() = also { g -> Livro.guarda(app).mudar { it.corrigir(g.id, Categorias.OUTROS, "", Alcance.SO_ESTE) }!! }
    private fun Gasto.agora() = Livro.ler(app).gasto(id)!!
    private fun cria(nome: String): String = Livro.guarda(app).mudar { it.criarPropria(nome, agora) }!!
    private fun codigoDe(nome: String) = Livro.ler(app).proprias.single { it.nome == nome }.codigo
    private fun cards(): TelaGastos = Robolectric.buildActivity(TelaGastos::class.java, TelaGastos.paraOrganizar(app)).setup().get().also { ShadowLooper.idleMainLooper(); medir(it) }

    private val pergunta = "R$ 90,00 foram para Outros. Quer dar um nome?"
    private val criar = "Criar uma categoria"
    private val algum = "Algum destes, que estão em Outros, também entra nela?"
    private fun asNove(t: Activity) = "É meu, minhas contas" in falados(t)
    private fun assertNomes(t: Activity, vararg nomes: String) {
        assertFalse("as nove saíram", asNove(t))
        assertEquals(nomes.toList() + criar, (vista(t, criar).parent.parent as ViewGroup).let { todas(it) }.mapNotNull { it.contentDescription?.toString() })
    }

    // ---------- depois de Outros ----------

    @Test fun `Outros guarda na hora e oferece as suas e Criar, e quem nao quer nome nao ganha toque`() {
        cria("Presentes")
        val g = pix(); val c = compra()
        val t = cards()
        tocar(t, "R$ 90,00"); foto("82-propria-na-mao", t); val altura = bloco(t).height
        tocar(t, "Outros")
        assertEquals("já está guardado", Categorias.OUTROS, g.agora().categoria)
        assertTrue(textos(t).toString(), pergunta in textos(t))
        assertNomes(t, "Presentes")
        assertTrue(botao(t, "Desfazer").isShown)
        assertNull(ShadowAlertDialog.getLatestDialog())
        foto("83-propria-dar-nome", t); foto("83-propria-dar-nome", t)
        assertEquals("o resto da tela não pula", altura, bloco(t).height)
        tocar(t, "R$ 77,00")
        assertTrue("o próximo card devolve as nove", asNove(t)); assertFalse(criar in falados(t))
        assertFalse(pergunta in textos(t))
        tocar(t, "Mercado")
        assertEquals(listOf(Categorias.OUTROS, "Mercado"), listOf(g, c).map { it.agora().categoria })
    }

    @Test fun `arrastar ate Outros tambem pergunta, e levantar o proximo devolve as nove`() {
        val g = pix(); val c = compra()
        val t = cards()
        arrastar(t, "R$ 90,00", "Outros")
        assertEquals(Categorias.OUTROS, g.agora().categoria)
        assertTrue(pergunta in textos(t)); assertNomes(t)
        arrastar(t, "R$ 77,00", "Mercado")
        assertEquals("Mercado", c.agora().categoria)
        assertTrue(asNove(t) || textos(t).any { it == "Tudo organizado" }); assertFalse(criar in falados(t))
    }

    @Test fun `levantar o proximo e soltar no mesmo lugar tira a pergunta, e a categoria serve para ele`() {
        val g = pix(); val c = compra()
        val t = cards()
        tocar(t, "R$ 90,00"); tocar(t, "Outros")
        arrastar(t, "R$ 77,00", "R$ 77,00", mexe = false)
        assertTrue(asNove(t)); assertFalse(pergunta in textos(t))
        tocar(t, "Mercado")
        assertEquals(listOf(Categorias.OUTROS, "Mercado"), listOf(g, c).map { it.agora().categoria })
    }

    @Test @Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi", fontScale = 2f)
    fun `com letra grande, o titulo diz o nome da sua enquanto o card esta em cima dela`() {
        cria("Presentes"); recebido()
        val t = cards(); var naMao = emptyList<String>()
        tocar(t, "Entrou R$ 40,00"); tocar(t, "Reembolso")
        arrastar(t, "Entrou R$ 40,00", "Presentes") { naMao = textos(t) }
        assertTrue(naMao.toString(), naMao.count { "Presentes" in it } >= 2); assertFalse(naMao.toString(), naMao.any { "cat-" in it })
    }

    @Test fun `Criar que nao deu certo nao deixa uma categoria vazia`() {
        // Com a janela aberta, o mais velho dos marcados passa dos 60 dias e sai da lista.
        Livro.guarda(app).mudar { it.comecarEm(agora - 80 * 86_400_000L) }
        val quase = agora - 60 * 86_400_000L + 60_000L
        Caderno.guardar(app, Aviso("%016x%048x".format(900, 900), "com.itau", quase, quase, "Compra aprovada", "Compra de R$ 45,00 aprovada no cartão final #a1b2, em BAR EXEMPLO."))
        Livro.acompanhar(app, agora); Livro.ler(app).todos.single().emOutros()
        val g = pix(); Livro.guarda(app).mudar { it.marcarEnviadas(it.paraEnviar(500)) }
        val t = cards()
        tocar(t, "R$ 90,00"); tocar(t, "Outros"); tocar(t, criar); digitar("Viagem"); marcar("R$ 45,00")
        Livro.guarda(app).mudar { it.marcarEnviadas(it.paraEnviar(500)) }; Livro.acompanhar(app, agora + 120_000)
        apertar(AlertDialog.BUTTON_POSITIVE)
        assertEquals(Categorias.OUTROS, g.agora().categoria)
        assertEquals(emptyList<String>(), Livro.ler(app).proprias.map { it.nome })
    }

    @Test fun `no ultimo card tambem da para escolher, e um Desfazer volta tudo`() {
        val presentes = cria("Presentes")
        val g = pix()
        val t = cards()
        tocar(t, "R$ 90,00"); tocar(t, "Outros")
        assertTrue(textos(t).toString(), "Tudo organizado" in textos(t) && pergunta in textos(t))
        assertNomes(t, "Presentes")
        foto("84-propria-ultimo-card", t); foto("84-propria-ultimo-card", t)
        assertTrue("sem um vão embaixo", bloco(t).height < 220 * t.resources.displayMetrics.density)
        tocar(t, "Presentes")
        assertEquals(presentes, g.agora().categoria)
        assertTrue(textos(t).toString(), "R$ 90,00 foi para Presentes." in textos(t))
        assertFalse("as opções saem", criar in falados(t))
        botao(t, "Desfazer").performClick(); ShadowLooper.idleMainLooper()
        assertEquals("um só volta Outros e Presentes", "", g.agora().categoria)
        assertFalse(botao(t, "Desfazer").isShown)
        assertTrue(Livro.ler(app).lugares.isEmpty())
        assertTrue(asNove(t))
    }

    @Test fun `Desfazer antes de dar o nome tira de Outros e devolve as nove`() {
        val g = pix(); compra()
        val t = cards()
        tocar(t, "R$ 90,00"); tocar(t, "Outros"); botao(t, "Desfazer").performClick(); ShadowLooper.idleMainLooper()
        assertEquals("", g.agora().categoria)
        assertTrue(asNove(t)); assertFalse(criar in falados(t))
    }

    @Test fun `a compra ensina o lugar, e a frase so diz isso depois do nome`() {
        val presentes = cria("Presentes")
        compra(); pix()
        val t = cards()
        tocar(t, "R$ 77,00"); tocar(t, "Outros")
        assertTrue(textos(t).toString(), "R$ 77,00 foram para Outros. Quer dar um nome?" in textos(t))
        tocar(t, "Presentes")
        assertTrue(textos(t).toString(), "R$ 77,00 foi para Presentes. Da próxima vez, este lugar entra sozinho." in textos(t))
        assertEquals(presentes, compra("30,00").categoria)
    }

    @Test fun `um card de dois Pix vai inteiro, e o nome da pessoa continua perguntando`() {
        val ela = cria("Meu hobby")
        val g = listOf("48,00", "90,00").map { pix(it) }; compra()
        val t = cards()
        tocar(t, "R$ 138,00 em 2 Pix"); tocar(t, "Outros")
        assertTrue(textos(t).toString(), "2 Pix foram para Outros. Quer dar um nome?" in textos(t))
        tocar(t, "Meu hobby")
        assertEquals(listOf(ela, ela), g.map { it.agora().categoria })
        assertTrue(textos(t).toString(), "2 Pix foram para Meu hobby." in textos(t))
        assertTrue(Livro.ler(app).lugares.single().sempre)
        botao(t, "Desfazer").performClick(); ShadowLooper.idleMainLooper()
        assertEquals(listOf("", ""), g.map { it.agora().categoria })
    }

    @Test fun `Outros como reembolso nao pergunta nome`() {
        cria("Presentes")
        val g = recebido(); compra()
        val t = cards()
        tocar(t, "Entrou R$ 40,00"); tocar(t, "Reembolso"); tocar(t, "Outros")
        assertEquals(Categorias.OUTROS, g.agora().reembolsoDe)
        assertTrue(asNove(t)); assertFalse(criar in falados(t)); assertTrue(textos(t).none { "Quer dar um nome" in it })
    }

    @Test fun `corrigido em outra tela, o gasto nao espera mais nome`() {
        val g = pix(); compra()
        val t = cards()
        tocar(t, "R$ 90,00"); tocar(t, "Outros")
        Livro.guarda(app).mudar { it.corrigir(g.id, "Lazer", "", Alcance.SO_ESTE) }
        t.onWindowFocusChanged(true); ShadowLooper.idleMainLooper()
        assertTrue(asNove(t)); assertFalse(criar in falados(t))
        assertEquals("Lazer", g.agora().categoria)
    }

    // ---------- girar a tela ----------

    @Test fun `girar a tela no meio nao perde o gasto nem a pergunta`() {
        cria("Presentes")
        val g = pix(); compra()
        val t = cards()
        tocar(t, "R$ 90,00"); tocar(t, "Outros")
        t.onConfigurationChanged(t.resources.configuration); ShadowLooper.idleMainLooper()
        assertTrue(textos(t).toString(), pergunta in textos(t)); assertNomes(t, "Presentes")
        tocar(t, criar); digitar("Meu hobby")
        t.onConfigurationChanged(t.resources.configuration); ShadowLooper.idleMainLooper()
        assertTrue("a janela continua", janela().isShowing); assertEquals("Meu hobby", campo().text.toString())
        apertar(AlertDialog.BUTTON_POSITIVE)
        assertEquals(codigoDe("Meu hobby"), g.agora().categoria)
    }

    @Test fun `se o Android refaz a tela, o gasto fica em Outros e as nove voltam`() {
        val g = pix(); compra()
        val c = Robolectric.buildActivity(TelaGastos::class.java, TelaGastos.paraOrganizar(app)).setup(); ShadowLooper.idleMainLooper()
        tocar(c.get(), "R$ 90,00"); tocar(c.get(), "Outros"); tocar(c.get(), criar); digitar("Meu hobby")
        c.recreate(); ShadowLooper.idleMainLooper()
        assertEquals(Categorias.OUTROS, g.agora().categoria)
        assertTrue(Livro.ler(app).proprias.isEmpty())
        assertTrue(asNove(c.get()))
    }

    // ---------- a janela de criar ----------

    @Test fun `Criar poe o gasto e os marcados na nova, e o Desfazer volta os gastos e deixa a categoria`() {
        val loja = compra("45,00", dia = "2027-03-12").emOutros(); val antigo = pix("60,00", dia = "2027-02-08").emOutros()
        val g = pix(); compra("33,00", "BAR EXEMPLO")
        val t = cards()
        tocar(t, "R$ 90,00"); tocar(t, "Outros"); tocar(t, criar)
        assertTrue(textosDaJanela().toString(), listOf("Nome da categoria", algum).all { it in textosDaJanela() })
        assertEquals("os do mesmo nome primeiro", listOf("R$ 60,00 · Beltrana Exemplo\n08/02 · Pix", "R$ 45,00 · Loja Exemplo\n12/03"), linhas())
        assertEquals("nada marcado", 0, marcadas()); assertEquals("Cancelar" to "Criar", janela().getButton(AlertDialog.BUTTON_NEGATIVE).text.toString() to janela().getButton(AlertDialog.BUTTON_POSITIVE).text.toString())
        assertFalse("sem nome, apagado", botaoCriar().isEnabled)
        assertEquals("o teclado pode abrir", 0, janela().window!!.attributes.flags and WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM)
        digitar("Meu hobby"); marcar("R$ 60,00"); marcar("R$ 45,00"); marcar("R$ 45,00")
        fotoDaJanela("85-propria-criar", t)
        apertar(AlertDialog.BUTTON_POSITIVE)
        val ela = codigoDe("Meu hobby")
        assertEquals(listOf(ela, ela, Categorias.OUTROS), listOf(g, antigo, loja).map { it.agora().categoria })
        assertTrue(textos(t).toString(), "R$ 90,00 foi para Meu hobby. E mais 1 que estava em Outros." in textos(t))
        assertTrue("as nove voltam", asNove(t))
        t.onWindowFocusChanged(true); ShadowLooper.idleMainLooper()
        assertTrue("fechar a janela não apaga a frase", textos(t).any { it.startsWith("R$ 90,00 foi para Meu hobby.") })
        botao(t, "Desfazer").performClick(); ShadowLooper.idleMainLooper()
        assertEquals(listOf("", Categorias.OUTROS, Categorias.OUTROS), listOf(g, antigo, loja).map { it.agora().categoria })
        assertFalse("era um passo só", botao(t, "Desfazer").isShown)
        assertEquals("a categoria fica, vazia", listOf("Meu hobby"), Livro.ler(app).proprias.map { it.nome })
        assertEquals(0 to 0L, Livro.ler(app).resumoDaPropria(ela))
    }

    @Test fun `sem mais nada em Outros, a janela so pede o nome`() {
        val g = pix(); compra()
        val t = cards()
        tocar(t, "R$ 90,00"); tocar(t, "Outros"); tocar(t, criar)
        assertFalse(algum in textosDaJanela()); assertTrue(todas(janela().window!!.decorView).none { it is ListView && it.isShown && it.count > 0 })
        digitar("  Meu   hobby "); apertar(AlertDialog.BUTTON_POSITIVE)
        assertEquals(codigoDe("Meu hobby"), g.agora().categoria)
        assertTrue(textos(t).toString(), "R$ 90,00 foi para Meu hobby." in textos(t))
    }

    @Test fun `Cancelar deixa em Outros, com as opcoes ainda na tela`() {
        val g = pix(); compra()
        val t = cards()
        tocar(t, "R$ 90,00"); tocar(t, "Outros"); tocar(t, criar); digitar("Meu hobby"); apertar(AlertDialog.BUTTON_NEGATIVE)
        t.onWindowFocusChanged(true); ShadowLooper.idleMainLooper()
        assertEquals(Categorias.OUTROS, g.agora().categoria)
        assertTrue(Livro.ler(app).proprias.isEmpty())
        assertTrue(pergunta in textos(t)); assertNomes(t)
    }

    @Test fun `enquanto digita, a janela diz por que o nome nao serve`() {
        cria("Presentes"); pix(); compra()
        val t = cards()
        tocar(t, "R$ 90,00"); tocar(t, "Outros"); tocar(t, criar)
        fun conferir(nome: String, frase: String, cria: Boolean) {
            digitar(nome)
            assertEquals(nome, frase, recado()); assertEquals(nome, cria, botaoCriar().isEnabled)
        }
        conferir("presentes", "Já existe uma categoria com esse nome.", false)
        conferir("MERCADO", "Já existe uma categoria com esse nome.", false)
        conferir("Salário", "O app já usa esse nome.", false)
        conferir("Divisão", "O app já usa esse nome.", false)
        conferir("Presente", "Parecido com Presentes, que já existe.", true)
        conferir("Meu hobby", "", true)
        conferir("   ", "", false)
        digitar("a".repeat(30))
        assertEquals("a".repeat(24), campo().text.toString())
    }

    @Test fun `com 20 categorias, Criar explica sem abrir a janela, e as suas continuam ali`() {
        val g = pix(); compra()
        val codigos = (1..20).map { cria("Categoria inventada $it") }
        val t = cards()
        tocar(t, "R$ 90,00"); tocar(t, "Outros"); tocar(t, criar)
        assertNull(ShadowAlertDialog.getLatestDialog())
        assertTrue(textos(t).toString(), "Você já tem 20 categorias suas." in textos(t))
        foto("86-propria-vinte", t); foto("86-propria-vinte", t)
        codigos.forEachIndexed { i, _ -> cabemOsTextos(vista(t, "Categoria inventada ${i + 1}")) }
        tocar(t, "Categoria inventada 20")
        assertEquals(codigos.last(), g.agora().categoria)
    }

    // ---------- letra grande ----------

    @Test @Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi", fontScale = 2f)
    fun `com a maior letra a pergunta fica a vista e os nomes cabem inteiros`() {
        val nomes = listOf("Presentes", "Presente de aniversário", "Manutenção da motocicleta".take(24)); nomes.forEach { cria(it) }
        val g = pix(); compra()
        val t = cards()
        tocar(t, "R$ 90,00")
        rolagem(t).let { r -> r.scrollTo(0, bloco(t).top + (vista(t, "Outros").parent as View).let { (it.parent as View).top + it.top }) }
        tocar(t, "Outros"); medir(t); ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
        foto("87-propria-letra-maxima", t); foto("87-propria-letra-maxima", t)
        val r = rolagem(t)
        val frase = vistas(t).filterIsInstance<TextView>().first { it.text.toString() == pergunta }
        assertTrue("a pergunta à vista", alto(frase) >= alto(r) && alto(frase) + frase.height <= alto(r) + r.height)
        (nomes + criar).forEach { cabemOsTextos(vista(t, it)); assertTrue(vista(t, it).height >= Pecas.TOQUE_DP * t.resources.displayMetrics.density) }
        tocar(t, nomes[1])
        assertEquals(codigoDe(nomes[1]), g.agora().categoria)
    }

    @Test @Config(sdk = [34], qualifiers = "w320dp-h640dp-xhdpi", fontScale = 2f)
    fun `num celular pequeno com a maior letra a janela mostra o campo, a frase, a lista e os botoes`() {
        cria("Presentes"); repeat(6) { compra("4$it,00", "LOJA EXEMPLO $it", "2027-03-1$it").emOutros() }
        pix(); compra()
        val t = cards()
        tocar(t, "R$ 90,00"); tocar(t, "Outros"); tocar(t, criar); digitar("Presente")
        fotoDaJanela("88-propria-criar-letra-maxima", t)
        val v = janela().window!!.decorView
        todas(v).filterIsInstance<TextView>().filter { it.isShown && it.text.isNotEmpty() && it !is EditText }.forEach { cabemOsTextos(it) }
        assertTrue("a lista tem lugar", lista().height >= 2 * Pecas.TOQUE_DP * t.resources.displayMetrics.density)
        assertTrue("os botões dentro da janela", alto(botaoCriar()) - alto(v) + botaoCriar().height <= v.height)
    }

    // ---------- ajuda ----------

    private fun janela() = ShadowAlertDialog.getLatestDialog() as AlertDialog
    private fun naJanela(): List<View> { medirJanela(); return todas(janela().window!!.decorView) }
    private fun textosDaJanela() = naJanela().filterIsInstance<TextView>().filter { it.isShown }.map { it.text.toString() }
    private fun campo() = todas(janela().window!!.decorView).filterIsInstance<EditText>().single()
    private fun digitar(nome: String) { campo().setText(nome); ShadowLooper.idleMainLooper() }
    /** O que está escrito logo embaixo do campo. */
    private fun recado() = (campo().parent as ViewGroup).let { (it.getChildAt(it.indexOfChild(campo()) + 1) as TextView).text.toString() }
    private fun botaoCriar() = janela().getButton(AlertDialog.BUTTON_POSITIVE)
    private fun lista() = naJanela().filterIsInstance<ListView>().single { it.isShown }
    private fun linhas() = lista().let { l -> (l.headerViewsCount until l.count).map { (l.adapter.getView(it, null, l) as CheckedTextView).text.toString() } }
    private fun marcadas() = lista().checkedItemCount
    private fun marcar(comeco: String) {
        val l = lista(); val i = l.headerViewsCount + linhas().indexOfFirst { it.startsWith(comeco) }
        l.performItemClick(l.getChildAt(i - l.firstVisiblePosition), i, l.adapter.getItemId(i)); ShadowLooper.idleMainLooper()
    }
    private fun apertar(b: Int) { janela().getButton(b).performClick(); ShadowLooper.idleMainLooper() }

    private fun medir(a: Activity) = a.resources.displayMetrics.let { m ->
        a.window.decorView.run { measure(exato(m.widthPixels), exato(m.heightPixels)); layout(0, 0, measuredWidth, measuredHeight) }
    }
    private fun exato(px: Int) = View.MeasureSpec.makeMeasureSpec(px, View.MeasureSpec.EXACTLY)
    private fun medirJanela() {
        val m = app.resources.displayMetrics
        janela().window!!.decorView.run { measure(exato(m.widthPixels * 9 / 10), View.MeasureSpec.makeMeasureSpec(m.heightPixels * 9 / 10, View.MeasureSpec.AT_MOST)); layout(0, 0, measuredWidth, measuredHeight) }
        ShadowLooper.idleMainLooper()
    }
    private fun guardarFoto(nome: String, b: Bitmap) = File("build/fotos-gastos").apply { mkdirs() }.resolve("$nome.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    private fun foto(nome: String, a: Activity) {
        ShadowLooper.idleMainLooper(); medir(a)
        val v = a.window.decorView
        guardarFoto(nome, Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888).also { v.draw(Canvas(it)) })
    }
    /** A tela atrás, escurecida, e a janela no meio, como no celular. */
    private fun fotoDaJanela(nome: String, a: Activity) {
        medir(a); medirJanela(); medirJanela()
        val m = a.resources.displayMetrics
        val b = Bitmap.createBitmap(m.widthPixels, m.heightPixels, Bitmap.Config.ARGB_8888); val c = Canvas(b)
        a.window.decorView.draw(c); c.drawColor(0x99000000.toInt())
        val v = janela().window!!.decorView
        v.jumpDrawablesToCurrentState()
        c.translate((m.widthPixels - v.width) / 2f, (m.heightPixels - v.height) / 2f); v.draw(c)
        guardarFoto(nome, b)
    }

    private fun rolagem(a: Activity) = a.findViewById<ScrollView>(R.id.rolagem_gastos)
    private fun bloco(a: Activity): View = botao(a, "Desfazer").parent.parent as View
    private fun canto(v: View) = IntArray(2).also { v.getLocationOnScreen(it) }
    private fun alto(v: View) = canto(v)[1]
    private fun centro(v: View) = canto(v).let { it[0] + v.width / 2f to it[1] + v.height / 2f }
    /** Nenhum texto cortado, nem no fim da linha nem embaixo. */
    private fun cabemOsTextos(v: View) = todas(v).filterIsInstance<TextView>().forEach { x ->
        val l = x.layout
        assertTrue("${x.text} coube em ${x.width} por ${x.height}", (0 until l.lineCount).all { l.getEllipsisCount(it) == 0 && l.getLineWidth(it) <= x.width } && l.getLineEnd(l.lineCount - 1) == x.text.length && l.height <= x.height)
    }
    /** Segura o card e só então procura o lugar: as opções de baixo mudam quando ele sobe. */
    /** [mexe]: false solta sem sair do lugar. [naMao]: roda com o card em cima do lugar, antes de soltar. */
    private fun arrastar(a: Activity, card: String, lugar: String, mexe: Boolean = true, naMao: () -> Unit = {}) {
        medir(a)
        val v = vista(a, card); val desde = SystemClock.uptimeMillis()
        fun toque(acao: Int, onde: Pair<Float, Float>) = MotionEvent.obtain(desde, SystemClock.uptimeMillis(), acao, onde.first, onde.second, 0).let { e ->
            canto(v).let { e.offsetLocation(-it[0].toFloat(), -it[1].toFloat()) }
            v.dispatchTouchEvent(e); e.recycle()
        }
        toque(MotionEvent.ACTION_DOWN, centro(v))
        ShadowLooper.idleMainLooper(ViewConfiguration.getLongPressTimeout() + 200L, TimeUnit.MILLISECONDS)
        medir(a)
        val fim = centro(vista(a, lugar))
        if (mexe) toque(MotionEvent.ACTION_MOVE, fim)
        naMao(); toque(MotionEvent.ACTION_UP, if (mexe) fim else centro(v))
        ShadowLooper.idleMainLooper()
    }

    private fun todas(v: View): List<View> = listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { todas(v.getChildAt(it)) } else emptyList()
    private fun vistas(a: Activity) = todas(a.window.decorView)
    private fun textos(a: Activity) = vistas(a).filterIsInstance<TextView>().filter { it.isShown }.map { it.text.toString() }
    private fun falados(a: Activity) = vistas(a).filter { it.isShown }.mapNotNull { it.contentDescription?.toString() }
    private fun vista(a: Activity, comeco: String): View = vistas(a).firstOrNull { it.contentDescription?.startsWith(comeco) == true && it.isShown } ?: error("Sem a vista: $comeco em ${falados(a)}")
    private fun tocar(a: Activity, comeco: String) { vista(a, comeco).performClick(); ShadowLooper.idleMainLooper() }
    private fun botao(a: Activity, texto: String): Button = vistas(a).filterIsInstance<Button>().firstOrNull { it.text.toString() == texto } ?: error("Sem o botão: $texto")
}
