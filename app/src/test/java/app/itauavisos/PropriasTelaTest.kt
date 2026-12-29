package app.itauavisos

import android.app.Activity
import android.app.AlertDialog
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.ListView
import android.widget.TextView
import androidx.work.testing.WorkManagerTestInitHelper
import app.itauavisos.core.Alcance
import app.itauavisos.core.Aviso
import app.itauavisos.core.BuscaGastos
import app.itauavisos.core.Categorias
import app.itauavisos.core.Gasto
import app.itauavisos.core.GastoCategoria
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
import org.robolectric.shadows.ShadowAlertDialog
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowToast
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/** As categorias dele pelas telas: aparece sempre o nome que ele deu, e nunca o código que vai ao script. Tudo inventado. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xhdpi")
class PropriasTelaTest {
    private lateinit var app: Application
    private val barra get() = app.getSystemService(NotificationManager::class.java)
    // GastosInventados é de 22/03/2027.
    private val agora = GastosInventados.geradoEm + 60_000
    private var n = 0

    @Before fun antes() {
        app = RuntimeEnvironment.getApplication()
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        Caderno.recomecar()
        Livro.recomecar()
        shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        TelaGastos.agora = { agora }
        TelaGastos.executar = { it.run() }
        TelaGastos.buscador = { BuscaGastos.Resultado.Novo(GastosInventados.completo()) }
        Livro.guarda(app).mudar { it.comecarEm(agora - 20 * 86_400_000L) }
    }

    @After fun depois() {
        TelaGastos.agora = { System.currentTimeMillis() }
        TelaGastos.executar = { Thread(it).start() }
        TelaGastos.buscador = null
    }

    private fun chega(titulo: String, texto: String): Gasto {
        n++
        val id = "%016x%048x".format(n, n)        // o caderno guarda só o começo do código de algumas coisas
        val ms = agora - 60_000L * (50 - n)
        Caderno.guardar(app, Aviso(id, "com.itau", ms, ms, titulo, texto))
        Perguntas.perguntar(app, Livro.acompanhar(app, agora), agora)
        return Livro.ler(app).gasto(id)!!
    }
    private fun compra(valor: String = "77,00", loja: String = "LOJA EXEMPLO") = chega("Compra aprovada", "Compra de R$ $valor aprovada no cartão final #a1b2, em $loja.")
    private fun pix(valor: String = "90,00", nome: String = "Beltrana Exemplo") = chega("Feito. Pix enviado", "Você enviou R$ $valor para $nome.")
    private fun recebido(valor: String = "40,00") = chega("Pix recebido", "Você recebeu R$ $valor de Beltrana Exemplo.")
    private fun Gasto.agora() = Livro.ler(app).gasto(id)!!
    /** [antiga]: criada antes do mês passado, para já se comparar com ele. */
    private fun cria(nome: String, antiga: Boolean = false): String = Livro.guarda(app).mudar { it.criarPropria(nome, if (antiga) agora - 90 * 86_400_000L else agora) }!!
    private fun Gasto.vaiPara(categoria: String, reembolsoDe: String = "") = Livro.guarda(app).mudar { it.corrigir(id, categoria, reembolsoDe, Alcance.SO_ESTE) }!!

    private fun cards(): Activity = Robolectric.buildActivity(TelaGastos::class.java, TelaGastos.paraOrganizar(app)).setup().get().also { ShadowLooper.idleMainLooper() }
    private fun lista(): Activity = Robolectric.buildActivity(TelaLista::class.java).setup().get()

    // ---------- notificação ----------

    @Test fun `o botao da notificacao tem o nome dela, e a resposta tambem`() {
        val ela = cria("Meu hobby")
        pix().vaiPara(ela)
        val g = pix("90,00")
        assertEquals("o app pergunta, não põe sozinho", "", g.categoria)
        assertEquals("Meu hobby", botoes(g).first()); assertEquals(3, botoes(g).size); assertEquals("Outra", botoes(g).last())
        responder(g)
        assertEquals("o caderno guarda o código", ela, g.agora().categoria)
        assertEquals("Foi para Meu hobby. Para trocar, toque aqui.", texto(g))
    }

    @Test fun `o botao velho de uma que saiu diz para onde o gasto foi`() {
        val ela = cria("Meu hobby"); val presentes = cria("Presentes")
        pix().vaiPara(ela)
        val g = pix("90,00")
        assertEquals("Meu hobby", botoes(g).first())
        Livro.guarda(app).mudar { it.tirarPropria(ela, presentes) }
        responder(g)
        assertEquals(presentes, g.agora().categoria)
        assertEquals("Foi para Presentes. Para trocar, toque aqui.", texto(g))
    }

    // ---------- lista ----------

    @Test fun `a Lista mostra os nomes, tambem no reembolso, no leitor de tela e nos lugares`() {
        val ela = cria("Meu hobby"); val presentes = cria("Presentes")
        pix().vaiPara(ela); recebido().vaiPara(Categorias.REEMBOLSO, ela)
        compra().let { g -> Livro.guarda(app).mudar { it.escolher(g.id, presentes) } }; compra("30,00")
        val t = lista()
        val x = textos(t)
        listOf("Pix enviado · Meu hobby", "Pix recebido · Reembolso de Meu hobby", "Presentes", "Presentes · posta pelo app").forEach { assertTrue("$it em $x", it in x) }
        assertTrue(falados(t).toString(), "R$ 90,00, Beltrana Exemplo, Pix enviado · Meu hobby" in falados(t))
        semCodigo(x + falados(t))
        botao(t, "Lugares que o app lembra (2)").performClick(); ShadowLooper.idleMainLooper()
        assertEquals(listOf("Beltrana Exemplo: pergunta sempre", "Loja Exemplo: Presentes"), opcoes())
    }

    @Test fun `depois de mudar o nome, a Lista mostra o novo`() {
        val ela = cria("Meu hobby"); pix().vaiPara(ela)
        Livro.guarda(app).mudar { it.darNomeA(ela, "Presentes") }
        assertTrue("Pix enviado · Presentes" in textos(lista()))
    }

    // ---------- a janela de trocar a categoria ----------

    @Test fun `a compra pode ir para uma das suas, e a janela pergunta para quais com o nome`() {
        val presentes = cria("Presentes"); cria("Meu hobby")
        val g = compra(); g.vaiPara("Mercado")
        val t = lista()
        tocar(t, "R$ 77,00")
        assertEquals("logo depois de Outros, na ordem em que ele criou", listOf("Outros", "Presentes", "Meu hobby", "É meu (entre contas minhas)"), opcoes().let { o -> o.indexOf("Outros").let { o.subList(it, it + 4) } })
        semCodigo(opcoes())
        escolherNaJanela("Presentes")
        assertEquals("Presentes: vale para quais?", shadowOf(janela()).title.toString())
        escolherNaJanela("Este e os próximos")
        assertEquals(presentes, g.agora().categoria)
        assertEquals(presentes, Livro.ler(app).lugares.single().categoria)
    }

    @Test fun `o Pix vai para uma das suas sem perguntar para quais, e o nome pergunta sempre`() {
        val ela = cria("Meu hobby")
        val g = pix()
        val t = lista()
        tocar(t, "R$ 90,00")
        val aberta = janela()
        escolherNaJanela("Meu hobby")
        assertEquals("sem a janela de até onde vale", aberta, janela())
        assertEquals(ela, g.agora().categoria)
        assertTrue(Livro.ler(app).lugares.single().sempre)
    }

    @Test fun `quem recebeu nao ve as suas, mas o reembolso desconta delas`() {
        val ela = cria("Meu hobby")
        val g = recebido()
        val t = lista()
        tocar(t, "+ R$ 40,00")
        assertFalse("Meu hobby" in opcoes())
        escolherNaJanela("Reembolso")
        assertEquals(listOf("Outros", "Meu hobby"), opcoes().takeLast(2))
        escolherNaJanela("Meu hobby")
        assertEquals(Categorias.REEMBOLSO to ela, g.agora().let { it.categoria to it.reembolsoDe })
        assertTrue(textos(t).toString(), "Pix recebido · Reembolso de Meu hobby" in textos(t))
    }

    @Test fun `o aviso que nao diz o sentido tambem mostra as suas`() {
        cria("Meu hobby"); chega("Movimento", "Movimentação na conta de R$ 90,00.")
        val t = lista()
        tocar(t, "R$ 90,00")
        assertTrue(opcoes().toString(), "Meu hobby" in opcoes())
    }

    // ---------- a frase em Organizar ----------

    @Test fun `separar um do card conta para onde ele foi pelo nome`() {
        val ela = cria("Meu hobby")
        val g = listOf("48,00", "90,00").map { pix(it) }
        val t = cards()
        tocar(t, "R$ 138,00 em 2 Pix"); botao(t, "Ver os 2").performClick(); ShadowLooper.idleMainLooper()
        escolherNaJanela("R$ 90,00"); escolherNaJanela("Meu hobby")
        assertEquals(listOf("", ela), g.map { it.agora().categoria })
        assertTrue(textos(t).toString(), "R$ 90,00 foi para Meu hobby. Os outros continuam juntos." in textos(t))
        semCodigo(textos(t) + falados(t))
    }

    @Test fun `separar um reembolso diz o nome da que ele desconta`() {
        val ela = cria("Meu hobby")
        val g = listOf("30,00", "40,00").map { recebido(it) }
        val t = cards()
        tocar(t, "Entrou R$ 70,00 em 2 Pix"); tocar(t, "Reembolso")
        escolherNaJanela("R$ 40,00"); escolherNaJanela("Meu hobby")
        assertEquals(listOf("", ela), g.map { it.agora().reembolsoDe })
        assertTrue(textos(t).toString(), "R$ 40,00 foi para Reembolso de Meu hobby. Os outros continuam juntos." in textos(t))
        semCodigo(textos(t) + falados(t))
    }

    // ---------- Onde foi ----------

    @Test fun `Onde foi mostra o nome e a etiqueta, soma a que saiu no destino e abre pelo codigo`() {
        val ela = cria("Meu hobby", antiga = true); val presentes = cria("Presentes", antiga = true); val velha = cria("Pets", antiga = true)
        Livro.guarda(app).mudar { it.tirarPropria(velha, presentes) }
        pix().vaiPara(ela); recebido("30,00").vaiPara(Categorias.REEMBOLSO, ela)
        script(GastosInventados.categoria(ela, 380, 60, 380, 60), GastosInventados.categoria(presentes, 50, 0, 50, 0), GastosInventados.categoria(velha, 40, 0, 40, 0), GastosInventados.categoria("cat-zzzzzz", 20, 0, 20, 0))
        val t = cards()
        val x = textos(t)
        listOf("Meu hobby", "R$ 380,00", "Presentes", "R$ 90,00", "Sua categoria", "Meu hobby foi o que mais subiu: R$ 320,00 a mais que em fevereiro.").forEach { assertTrue("$it em $x", it in x) }
        assertFalse("a que saiu não tem linha", "Pets" in x)
        semCodigo(x + falados(t))
        listOf("Meu hobby", "Sua categoria").forEach { assertEquals(it, R.drawable.cat_propria, desenho(linha(t, it))) }
        assertEquals(R.drawable.cat_mercado, desenho(linha(t, "Mercado")))

        linha(t, "Meu hobby").performClick(); ShadowLooper.idleMainLooper()
        assertEquals(listOf("+ R$ 30,00", "R$ 90,00"), opcoes().map { it.substringBefore(" · ") })
        val j = textosDaJanela()
        assertTrue(j.toString(), "Meu hobby, neste mês" in j)
        assertTrue(j.toString(), j.any { it.startsWith("R$ 60,00 no que chegou por aviso ou extrato neste celular") })
        semCodigo(j + opcoes())
        escolherNaJanela("R$ 90,00"); escolherNaJanela("Presentes")
        assertEquals(listOf(presentes), Livro.ler(app).todos.filter { it.centavos == 90_00L }.map { it.categoria })
    }

    @Test fun `sem gasto no celular, a sua explica como as nove`() {
        val ela = cria("Meu hobby", antiga = true)
        script(GastosInventados.categoria(ela, 90, 0, 90, 0))
        val t = cards()
        linha(t, "Meu hobby").performClick(); ShadowLooper.idleMainLooper()
        assertTrue(textosDaJanela().toString(), textosDaJanela().any { it.startsWith("Nenhuma compra deste mês chegou por aviso ou extrato neste celular.") })
    }

    @Test fun `a criada neste mes nao se compara com o mes passado, nem Outros`() {
        val ela = cria("Meu hobby")
        script(GastosInventados.categoria(ela, 380, 60, 380, 60), GastosInventados.categoria("Outros", 90, 70, 90, 70), GastosInventados.categoria("Mercado", 443, 388, 443, 388))
        val t = cards()
        assertTrue(textos(t).toString(), "Mercado foi o que mais subiu: R$ 55,00 a mais que em fevereiro." in textos(t))
        assertEquals(listOf(true, false, false), listOf("Mercado", "Meu hobby", "Outros").map { nome -> todas(linha(t, nome)).any { it.contentDescription?.contains("em fevereiro") == true } })
    }

    // ---------- Organizar: o reembolso ----------

    @Test fun `o reembolso no card pode descontar de uma das suas, que nao aparece entre as nove`() {
        val ela = cria("Meu hobby"); cria("Presentes")
        val g = recebido(); compra()
        val t = cards()
        assertFalse("as suas ficam dentro de Outros", "Meu hobby" in falados(t))
        tocar(t, "Entrou R$ 40,00"); tocar(t, "Reembolso")
        assertEquals(listOf("Outros", "Meu hobby", "Presentes", "Cancelar"), falados(t).let { f -> f.subList(f.indexOf("Outros"), f.indexOf("Cancelar") + 1) })
        semCodigo(textos(t) + falados(t))
        val alvo = vistas(t).first { it.contentDescription == "Meu hobby" }
        assertEquals("Meu hobby" to R.drawable.cat_propria, todas(alvo).filterIsInstance<TextView>().first().text.toString() to desenho(alvo))
        tocar(t, "Meu hobby")
        assertEquals(Categorias.REEMBOLSO to ela, g.agora().let { it.categoria to it.reembolsoDe })
        semCodigo(textos(t) + falados(t))
    }

    @Test fun `com o card na mao, a frase diz o nome da sua`() {
        val ela = cria("Meu hobby")
        val g = recebido()
        val t = cards()
        tocar(t, "Entrou R$ 40,00"); tocar(t, "Reembolso")
        val card = vistas(t).first { it.contentDescription?.startsWith("Entrou R$ 40,00") == true }; val alvo = vistas(t).first { it.contentDescription == "Meu hobby" }
        medir(t)
        val (x, y) = centro(card); val (ax, ay) = centro(alvo)
        evento(card, MotionEvent.ACTION_DOWN, x, y)
        ShadowLooper.idleMainLooper(ViewConfiguration.getLongPressTimeout() + 200L, TimeUnit.MILLISECONDS)
        evento(card, MotionEvent.ACTION_MOVE, ax, ay)
        assertEquals("na frase e no título", 2, textos(t).count { it == "Solte para pôr em Meu hobby." })
        semCodigo(textos(t) + falados(t))
        evento(card, MotionEvent.ACTION_UP, ax, ay); ShadowLooper.idleMainLooper()
        assertEquals(ela, g.agora().reembolsoDe)
    }

    @Test fun `a janela das outras devolucoes diz o nome da categoria em que cada uma esta`() {
        pix().vaiPara(cria("Meu hobby")); pix("90,00")
        val t = lista()
        tocar(t, "R$ 90,00"); escolherNaJanela("Divisão")
        assertTrue(opcoes().toString(), opcoes().single().let { it.startsWith("R$ 90,00\n") && it.endsWith("está em Meu hobby") })
    }

    // ---------- faturas ----------

    @Test fun `a fatura pode contar numa das suas, e a proxima do cartao ja vem com ela`() {
        val ela = cria("Meu hobby")
        val t = digitarFatura()
        botao(t, "Compras").performClick(); ShadowLooper.idleMainLooper()
        assertEquals(Categorias.SAIDA + "Meu hobby", opcoes())
        escolherNaJanela("Meu hobby")
        assertEquals("Conta como gasto em: Meu hobby. Mudar", botao(t, "Meu hobby").contentDescription)
        semCodigo(textos(t) + falados(t))
        t.findViewById<EditText>(R.id.campo_cartao).setText("Cartão Azul"); t.findViewById<EditText>(R.id.campo_total).setText("359")
        t.escolherVencimento(LocalDate.parse("2027-03-30"))
        botao(t, "Guardar").performClick(); ShadowLooper.idleMainLooper()
        assertEquals(ela, Livro.ler(app).faturas().single().fatura.categoria)
        val outra = digitarFatura()
        assertEquals("Meu hobby", botao(outra, "Meu hobby").text.toString())
        semCodigo(textos(outra) + falados(outra))
    }

    // ---------- nenhuma tela mostra o código ----------

    @Test fun `o codigo nao aparece em nenhuma tela, janela, notificacao, nem no leitor de tela`() {
        val ela = cria("Meu hobby"); val presentes = cria("Presentes"); val velha = cria("Pets")
        compra("12,50", "PADARIA EXEMPLO").let { g -> Livro.guarda(app).mudar { it.escolher(g.id, presentes) } }
        compra("33,00", "BAR EXEMPLO").vaiPara(velha); pix().vaiPara(ela); recebido("30,00").vaiPara(Categorias.REEMBOLSO, ela)
        Livro.guarda(app).mudar {
            it.tirarPropria(velha, ela)
            it.conferirConta(290000, 10, 5000, 1000, agora - 3_600_000L)
            it.guardarFatura(null, "Cartão Azul", "2027-03-30", 35900, false, ela, agora)
        }
        val g = pix("90,00"); recebido("25,00"); compra("41,00")
        script(GastosInventados.categoria(ela, 380, 60, 380, 60), GastosInventados.categoria(velha, 40, 10, 40, 10), GastosInventados.categoria("cat-zzzzzz", 20, 0, 20, 0))
        val visto = LinkedHashMap<String, List<String>>()
        fun olhar(nome: String, t: Activity) { visto[nome] = tudo(t) }
        fun janelaDe(nome: String) { visto[nome] = textosDaJanela() + opcoes() + janela().let { shadowOf(it).title?.toString().orEmpty() }; janela().dismiss(); ShadowLooper.idleMainLooper() }

        visto["notificação"] = botoes(g) + texto(g) + pergunta(g).extras.getCharSequence(Notification.EXTRA_TITLE).toString()
        val t = cards(); olhar("gastos", t)
        linha(t, "Meu hobby").performClick(); ShadowLooper.idleMainLooper(); janelaDe("os gastos da sua")
        linha(t, "Sua categoria").performClick(); ShadowLooper.idleMainLooper(); janelaDe("os gastos da sem nome")
        tocar(t, "R$ 90,00"); olhar("card na mão", t)
        tocar(t, "Entrou R$ 25,00"); tocar(t, "Reembolso"); olhar("reembolso de quê", t)
        tocar(t, "Meu hobby"); olhar("depois do reembolso", t)
        val l = lista(); olhar("lista", l)
        tocar(l, "R$ 90,00"); janelaDe("trocar a categoria")
        botao(l, "Lugares que o app lembra (${Livro.ler(app).lugares.size})").performClick(); ShadowLooper.idleMainLooper(); janelaDe("lugares")
        tocar(l, "R$ 90,00"); escolherNaJanela("Presentes"); visto["aviso rápido"] = listOf(ShadowToast.getTextOfLatestToast())
        olhar("digitar fatura", digitarFatura())
        visto["extrato"] = extrato().let { tudo(it) + linhasDoExtrato(it) }
        listOf(TelaFaturas::class.java, TelaLivre::class.java, TelaConferirConta::class.java, TelaGuardado::class.java, TelaApagar::class.java, TelaVerificacoes::class.java, TelaDiagnostico::class.java, TelaConferencia::class.java)
            .forEach { olhar(it.simpleName, Robolectric.buildActivity(it).setup().get().also { ShadowLooper.idleMainLooper() }) }
        visto.forEach { (nome, x) -> assertTrue("$nome: $x", x.any { it.isNotBlank() } && x.none { it.contains("cat-", ignoreCase = true) }) }
        listOf("gastos", "os gastos da sua", "reembolso de quê", "lista", "digitar fatura").forEach { nome -> assertTrue("$nome mostra o nome: ${visto[nome]}", visto.getValue(nome).any { "Meu hobby" in it }) }
    }

    // ---------- ajuda ----------

    /** Os números do script com estas categorias, e Mercado igual ao mês passado quando ele não está nelas. */
    private fun script(vararg c: GastoCategoria) {
        val mercado = if (c.any { it.categoria == "Mercado" }) emptyList() else listOf(GastosInventados.categoria("Mercado", 443, 590, 443, 443))
        TelaGastos.guarda(app).gravar(GastosInventados.completo().copy(porCategoria = c.toList() + mercado))
    }
    private fun digitarFatura(): TelaDigitarFatura = Robolectric.buildActivity(TelaDigitarFatura::class.java, TelaDigitarFatura.nova(app)).setup().get().also { ShadowLooper.idleMainLooper() }

    private fun extrato(): TelaExtrato {
        val pdf = PdfInventado.comLinhas(app, listOf(
            listOf("20/03/2027", "", "", "", "80,00"), listOf("20/03/2027", "COMPRA DÉBITO", "PADARIA EXEMPLO", "-10,00", ""), listOf("19/03/2027", "", "", "", "90,00"),
        ))
        val t = Robolectric.buildActivity(TelaExtrato::class.java).setup().get()
        botao(t, "Escolher o PDF").performClick()
        val uri = Uri.parse("content://teste/extrato")
        shadowOf(app.contentResolver).registerInputStreamSupplier(uri) { pdf.inputStream() }
        shadowOf(t).receiveResult(shadowOf(t).peekNextStartedActivityForResult()!!.intent, Activity.RESULT_OK, Intent().setData(uri))
        TelaExtrato.esperarLeitura(); ShadowLooper.idleMainLooper()
        return t
    }
    /** O que o leitor de tela diz de cada linha, montada de novo pelo adaptador: a tela só tem as que cabem. */
    private fun linhasDoExtrato(t: Activity) = vistas(t).filterIsInstance<ListView>().single().let { l -> (0 until l.adapter.count).mapNotNull { l.adapter.getView(it, null, l).contentDescription?.toString() } }

    /** A linha de "Onde foi": o que se toca, com o nome dentro. */
    private fun linha(a: Activity, nome: String): View =
        vistas(a).filterIsInstance<TextView>().filter { it.text.toString() == nome }.mapNotNull { v -> generateSequence(v.parent as? View) { it.parent as? View }.firstOrNull { it.hasOnClickListeners() } }
            .lastOrNull() ?: error("Sem a linha: $nome em ${textos(a)}")
    private fun desenho(v: View) = shadowOf(todas(v).filterIsInstance<ImageView>().first().drawable).createdFromResId
    private fun textosDaJanela() = todas(janela().window!!.decorView).filterIsInstance<TextView>().map { it.text.toString() }
    /** Também o que está escondido, e o que só o leitor de tela diz. */
    private fun tudo(a: Activity) = vistas(a).flatMap { v -> listOfNotNull((v as? TextView)?.text, (v as? TextView)?.hint, v.contentDescription, v.tooltipText, v.stateDescription, a.title).map { it.toString() } }

    private fun medir(a: Activity) = a.window.decorView.run {
        val largura = a.resources.displayMetrics.widthPixels
        measure(View.MeasureSpec.makeMeasureSpec(largura, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1700, View.MeasureSpec.EXACTLY)); layout(0, 0, largura, 1700)
    }
    private fun centro(v: View): Pair<Float, Float> { val c = IntArray(2); v.getLocationOnScreen(c); return c[0] + v.width / 2f to c[1] + v.height / 2f }
    private val inicioToque = SystemClock.uptimeMillis()
    /** Entrega o evento ao card como o Android faz: a posição crua (rawX) é a da tela. */
    private fun evento(v: View, acao: Int, x: Float, y: Float) {
        val e = MotionEvent.obtain(inicioToque, SystemClock.uptimeMillis(), acao, x, y, 0)
        val canto = IntArray(2).also { v.getLocationOnScreen(it) }
        e.offsetLocation(-canto[0].toFloat(), -canto[1].toFloat()); v.dispatchTouchEvent(e); e.recycle()
    }

    /** A Lista põe maiúscula no começo da linha: o código também apareceria como "Cat-". */
    private fun semCodigo(x: List<String>) = assertTrue(x.toString(), x.isNotEmpty() && x.none { it.contains("cat-", ignoreCase = true) })

    private fun pergunta(g: Gasto): Notification = shadowOf(barra).getNotification(g.id, Perguntas.ID_PERGUNTA)
    private fun botoes(g: Gasto) = pergunta(g).actions.map { it.title.toString() }
    private fun texto(g: Gasto) = pergunta(g).extras.getCharSequence(Notification.EXTRA_TEXT).toString()
    private fun responder(g: Gasto) {
        RespostaPergunta().onReceive(app, shadowOf(pergunta(g).actions[0].actionIntent).savedIntent)
        ShadowLooper.idleMainLooper(); Perguntas.esperarFila()
    }

    private fun janela() = ShadowAlertDialog.getLatestDialog() as AlertDialog
    private fun opcoes() = janela().listView.adapter.let { a -> (0 until a.count).map { a.getItem(it).toString() } }
    private fun escolherNaJanela(comeco: String) { val i = opcoes().indexOfFirst { it.startsWith(comeco) }; assertTrue("$comeco em ${opcoes()}", i >= 0); shadowOf(janela()).clickOnItem(i); ShadowLooper.idleMainLooper() }

    private fun todas(v: View): List<View> = listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { todas(v.getChildAt(it)) } else emptyList()
    private fun vistas(a: Activity) = todas(a.window.decorView)
    private fun textos(a: Activity) = vistas(a).filterIsInstance<TextView>().filter { it.isShown }.map { it.text.toString() }
    private fun falados(a: Activity) = vistas(a).filter { it.isShown }.mapNotNull { it.contentDescription?.toString() }
    private fun tocar(a: Activity, comeco: String) {
        (vistas(a).firstOrNull { it.contentDescription?.startsWith(comeco) == true } ?: error("Sem a vista: $comeco em ${falados(a)}")).performClick(); ShadowLooper.idleMainLooper()
    }
    private fun botao(a: Activity, texto: String): Button =
        vistas(a).filterIsInstance<Button>().firstOrNull { it.text.toString() == texto } ?: error("Sem o botão: $texto")
}
