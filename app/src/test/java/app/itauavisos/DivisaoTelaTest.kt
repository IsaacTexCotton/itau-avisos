package app.itauavisos

import android.app.Activity
import android.app.AlertDialog
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.Button
import android.widget.ScrollView
import android.widget.TextView
import androidx.work.testing.WorkManagerTestInitHelper
import app.itauavisos.core.Alcance
import app.itauavisos.core.Aviso
import app.itauavisos.core.BuscaGastos
import app.itauavisos.core.Categorias
import app.itauavisos.core.Gasto
import app.itauavisos.core.Horas
import app.itauavisos.core.Origem
import java.io.File
import java.util.concurrent.TimeUnit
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowAlertDialog
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowToast

/** Divisão pelas telas: o Pix em que ele devolve a parte de alguém, nos cards, na notificação e na Lista. Tudo inventado. As fotos vão para build/fotos-gastos. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xhdpi")
class DivisaoTelaTest {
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
        android.provider.Settings.Secure.putString(app.contentResolver, "enabled_notification_listeners", android.content.ComponentName(app, OuvinteItau::class.java).flattenToString())
        TelaGastos.agora = { agora }
        TelaGastos.executar = { it.run() }
        TelaGastos.buscador = { BuscaGastos.Resultado.Novo(GastosInventados.completo()) }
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

    private fun chega(titulo: String, texto: String, quando: String? = null): Gasto {
        n++
        val id = "%016x%048x".format(n, n)        // o caderno guarda só o começo do código de algumas coisas
        val ms = quando?.let { Horas.paraMs("${it}T12:00:00-03:00") } ?: (agora - 60_000L * (50 - n))
        Caderno.guardar(app, Aviso(id, "com.itau", ms, ms, titulo, texto))
        Perguntas.perguntar(app, Livro.acompanhar(app, agora), agora)
        return Livro.ler(app).gasto(id)!!
    }
    private fun compra(loja: String = "LOJA EXEMPLO", valor: String = "77,00") = chega("Compra aprovada", "Compra de R$ $valor aprovada no cartão final #a1b2, em $loja.")
    private fun pix(valor: String = "600,00", nome: String = "Beltrana Exemplo") = chega("Feito. Pix enviado", "Você enviou R$ $valor para $nome.")
    private fun recebido(valor: String = "1.500,00") = chega("Pix recebido", "Você recebeu R$ $valor de Beltrana Exemplo.")
    private fun Gasto.agora() = Livro.ler(app).gasto(id)!!
    private fun cards(): TelaGastos = Robolectric.buildActivity(TelaGastos::class.java, TelaGastos.paraOrganizar(app)).setup().get().also { ShadowLooper.idleMainLooper(); medir(it) }

    /** Os botões da linha de É meu em diante, na ordem em que aparecem. */
    private fun debaixo(a: Activity): List<String> {
        val linha = vista(a, "É meu").parent as ViewGroup
        val baixo = linha.parent as ViewGroup
        return (baixo.indexOfChild(linha) until baixo.childCount).flatMap { i -> (baixo.getChildAt(i) as ViewGroup).let { l -> (0 until l.childCount).map { l.getChildAt(it).contentDescription.toString().substringBefore(",") } } }
    }

    // ---------- cards ----------

    @Test fun `com um Pix enviado na mao, Divisao fica no lugar de Ignorar`() {
        pix(); compra()
        val t = cards()
        val deSempre = listOf("É meu", "Fatura", "Ignorar", "Depois")
        assertEquals("sem card na mão, como sempre", deSempre, debaixo(t))
        tocar(t, "R$ 600,00")
        assertEquals(listOf("É meu", "Fatura", "Divisão", "Depois"), debaixo(t))
        assertEquals("Divisão, devolvi a parte de alguém", vista(t, "Divisão").contentDescription.toString())
        assertEquals(listOf("Divisão", "devolvi"), todas(vista(t, "Divisão")).filterIsInstance<TextView>().map { it.text.toString() })
        tocar(t, "R$ 600,00")
        assertEquals("largou o card", deSempre, debaixo(t))
        tocar(t, "R$ 600,00"); tocar(t, "R$ 77,00")
        assertEquals("uma compra não vai para Divisão", deSempre, debaixo(t))
    }

    @Test fun `dinheiro que entrou e aviso que nao diz o sentido nao mostram Divisao`() {
        recebido(); chega("Movimento", "Movimentação na conta de R$ 90,00.")
        val t = cards()
        tocar(t, "Entrou R$ 1.500,00")
        assertTrue("Ignorar" in debaixo(t)); assertFalse("Divisão" in debaixo(t))
        tocar(t, "R$ 90,00")
        assertEquals(listOf("É meu", "Fatura", "Ignorar", BlocoOrganizar.ENTROU, "Depois"), debaixo(t))
    }

    @Test fun `tocar no Pix e em Divisao guarda, conta o que muda, e Desfazer volta`() {
        val g = pix(); compra()
        val t = cards()
        tocar(t, "R$ 600,00"); tocar(t, "Divisão")
        assertEquals(Categorias.DIVISAO to Origem.VOCE, g.agora().let { it.categoria to it.origem })
        assertTrue(textos(t).toString(), "R$ 600,00 foram para Divisão. Não contam no Gastei e saem do Recebi." in textos(t))
        assertTrue("o nome é novo, e mesmo assim não entra sozinho", textos(t).none { "entra sozinho" in it })
        assertTrue(Livro.ler(app).lugares.single().sempre)
        foto("70-divisao-depois", t)
        botao(t, "Desfazer").performClick(); ShadowLooper.idleMainLooper()
        assertEquals("", g.agora().categoria)
        assertTrue(Livro.ler(app).lugares.isEmpty())
    }

    @Test fun `arrastar o Pix ate Divisao faz a mesma coisa, mesmo sem tocar nele antes`() {
        val g = pix(); compra()
        val t = cards()
        assertFalse("Divisão" in debaixo(t))
        arrastar(t, "R$ 600,00", "Divisão")
        assertEquals(Categorias.DIVISAO, g.agora().categoria)
    }

    @Test fun `com o Pix marcado, levantar uma compra troca Divisao por Ignorar`() {
        pix(); val c = compra()
        val t = cards()
        tocar(t, "R$ 600,00")
        assertTrue("Divisão" in debaixo(t))
        arrastar(t, "R$ 77,00", "Ignorar")
        assertEquals(Categorias.IGNORAR, c.agora().categoria)
    }

    @Test fun `varios Pix confirmam antes, e Cancelar nao guarda nada`() {
        val g = listOf("100,00", "200,00", "300,00").map { pix(it) }
        val t = cards()
        tocar(t, "R$ 600,00 em 3 Pix"); tocar(t, "Divisão")
        assertTrue(g.all { it.agora().categoria.isEmpty() })
        assertEquals("Os 3 foram devolução?", shadowOf(janela()).title.toString())
        assertEquals("São 3 Pix para Beltrana Exemplo, R$ 600,00 no total. Não contam no Gastei e saem do Recebi.", shadowOf(janela()).message.toString())
        assertEquals("Cancelar", janela().getButton(AlertDialog.BUTTON_NEGATIVE).text.toString())
        apertar(AlertDialog.BUTTON_NEGATIVE)
        assertTrue(g.all { it.agora().categoria.isEmpty() })
        assertTrue("o card continua na mão", "Divisão" in debaixo(t))
        tocar(t, "Divisão")
        assertEquals("Foram devolução", janela().getButton(AlertDialog.BUTTON_POSITIVE).text.toString())
        apertar(AlertDialog.BUTTON_POSITIVE)
        assertTrue(g.all { it.agora().categoria == Categorias.DIVISAO })
        assertTrue(textos(t).toString(), "3 Pix foram para Divisão. Não contam no Gastei e saem do Recebi." in textos(t))
        botao(t, "Desfazer").performClick(); ShadowLooper.idleMainLooper()
        assertTrue(g.all { it.agora().categoria.isEmpty() })
    }

    @Test fun `ver um por um separa a devolucao, e os outros continuam no card`() {
        val g = listOf("48,00", "600,00").map { pix(it) }
        val t = cards()
        tocar(t, "R$ 648,00 em 2 Pix"); botao(t, "Ver os 2").performClick(); ShadowLooper.idleMainLooper()
        escolherNaJanela("R$ 600,00"); escolherNaJanela("Divisão (devolvi a parte de alguém)")
        assertEquals(listOf("", Categorias.DIVISAO), g.map { it.agora().categoria })
        assertTrue(textos(t).toString(), "R$ 600,00 foram para Divisão. Não contam no Gastei e saem do Recebi. Os outros continuam juntos." in textos(t))
    }

    // ---------- espaço na tela ----------

    @Test fun `marcar o Pix nao muda a altura do bloco, e o total do mes continua a vista`() = totalAVista("71-divisao-na-mao")

    @Test @Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
    fun `em 360 de largura a linha continua com quatro, com o total do mes a vista`() = totalAVista("72-divisao-celular-menor")

    private fun totalAVista(nome: String) {
        pix(); compra()
        val t = cards()
        foto(nome, t); foto(nome, t)
        val altura = bloco(t).height
        val linha = vista(t, "Ignorar").height
        tocar(t, "R$ 600,00"); foto(nome, t); foto(nome, t)
        assertEquals(altura, bloco(t).height)
        assertEquals(linha, vista(t, "Divisão").height)
        assertEquals("numa linha só", 1, listOf("É meu", "Fatura", "Divisão", "Depois").map { alto(vista(t, it)) }.distinct().size)
        val r = rolagem(t)
        assertEquals("o total do mês continua à vista", 0, r.scrollY)
        assertTrue("e as categorias cabem embaixo dele", bloco(t).bottom <= r.height - r.paddingTop - r.paddingBottom)
        cabemOsTextos(vista(t, "Divisão"))
    }

    @Test @Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi", fontScale = 2f)
    fun `com a maior letra Divisao aparece inteira e guarda`() {
        val g = pix(); compra()
        val t = cards()
        tocar(t, "R$ 600,00"); foto("73-divisao-letra-maxima", t); foto("73-divisao-letra-maxima", t)
        assertEquals("duas por linha", alto(vista(t, "Divisão")), alto(vista(t, "Depois")))
        cabemOsTextos(vista(t, "Divisão"))
        assertTrue(vista(t, "Divisão").height >= Pecas.TOQUE_DP * t.resources.displayMetrics.density)
        tocar(t, "Divisão")
        assertEquals(Categorias.DIVISAO, g.agora().categoria)
    }

    // ---------- notificação ----------

    @Test fun `quem ja teve uma devolucao tem Divisao no primeiro botao, e ele guarda`() {
        val primeira = pix()
        assertFalse("Divisão" in botoes(primeira))
        Livro.guarda(app).mudar { it.escolher(primeira.id, Categorias.DIVISAO) }
        val g = pix("580,00")
        assertEquals("o app pergunta, não põe sozinho", "", g.categoria)
        assertEquals("Divisão", botoes(g).first()); assertEquals(3, botoes(g).size); assertEquals("Outra", botoes(g).last())
        assertFalse("outra pessoa", "Divisão" in botoes(pix("30,00", "Cicrano Exemplo")))
        RespostaPergunta().onReceive(app, shadowOf(pergunta(g).actions[0].actionIntent).savedIntent)
        ShadowLooper.idleMainLooper(); Perguntas.esperarFila()
        assertEquals(Categorias.DIVISAO, g.agora().categoria)
        assertEquals("Foi para Divisão. Para trocar, toque aqui.", pergunta(g).extras.getCharSequence(Notification.EXTRA_TEXT).toString())
    }

    // ---------- lista ----------

    @Test fun `na Lista, Divisao so aparece para o que saiu da conta, e nao pergunta para quais`() {
        val g = pix(); compra(); recebido()
        val t = Robolectric.buildActivity(TelaLista::class.java).setup().get()
        tocar(t, "R$ 77,00"); assertFalse(opcoes().any { it.startsWith("Divisão") }); janela().dismiss()
        tocar(t, "+ R$ 1.500,00"); assertFalse(opcoes().any { it.startsWith("Divisão") }); janela().dismiss()
        tocar(t, "R$ 600,00"); assertTrue("Ignorar continua na Lista", "Ignorar (não conta)" in opcoes())
        val aberta = janela()
        escolherNaJanela("Divisão (devolvi a parte de alguém)")
        assertEquals("sem a janela de até onde vale", aberta, janela())
        assertEquals(Categorias.DIVISAO, g.agora().categoria)
        assertTrue(textos(t).toString(), "Pix enviado · Divisão" in textos(t))
        assertNull(textos(t).firstOrNull { "sozinho" in it })
    }

    // ---------- as antigas ----------

    /** Um Pix de antes para o mesmo nome, já com categoria. */
    private fun antiga(valor: String, categoria: String, dia: String, nome: String = "Beltrana Exemplo"): Gasto =
        chega("Feito. Pix enviado", "Você enviou R$ $valor para $nome.", dia).also { g -> Livro.guarda(app).mudar { it.corrigir(g.id, categoria, "", Alcance.SO_ESTE) } }
    private fun duasAntigas() = antiga("550,00", Categorias.E_MEU, "2027-03-10") to antiga("48,00", "Restaurante", "2027-03-08")
    private val duasLinhas = listOf("R$ 550,00\n10/03 · está em É meu", "R$ 48,00\n08/03 · está em Restaurante")

    private fun perguntou() = ShadowAlertDialog.getLatestDialog()?.let { d -> d.isShowing && todas(d.window!!.decorView).any { (it as? TextView)?.text?.toString() == PERGUNTA } } == true
    private fun marcar(comeco: String) { val i = opcoes().indexOfFirst { it.startsWith(comeco) }; assertTrue(i >= 0); shadowOf(janela()).clickOnItem(i); ShadowLooper.idleMainLooper() }
    private fun passar() = janela().getButton(AlertDialog.BUTTON_POSITIVE)

    /** Nada marcado, o botão conta as marcadas, e só elas vão. */
    private fun conferirJanela(a: Gasto, b: Gasto) {
        assertTrue("a janela apareceu", perguntou())
        assertEquals(duasLinhas, opcoes())
        assertEquals("todas desmarcadas", 0, janela().listView.checkedItemCount)
        assertFalse("com zero, apagado", passar().isEnabled)
        val apagada = passar().currentTextColor
        assertEquals("Nenhum", janela().getButton(AlertDialog.BUTTON_NEGATIVE).text.toString())
        marcar("R$ 48,00"); assertEquals("Passar 1 para Divisão", passar().text.toString()); assertTrue(passar().isEnabled)
        assertTrue("e a letra mostra que ligou", apagada != passar().currentTextColor)
        marcar("R$ 550,00"); assertEquals("Passar 2 para Divisão", passar().text.toString())
        marcar("R$ 48,00"); assertEquals("Passar 1 para Divisão", passar().text.toString())
        apertar(AlertDialog.BUTTON_POSITIVE)
        assertEquals(listOf(Categorias.DIVISAO, "Restaurante"), listOf(a, b).map { it.agora().categoria })
        assertFalse("não pergunta de novo o que acabou de mostrar", perguntou())
    }

    @Test fun `em Organizar a janela passa so as marcadas, e o Desfazer devolve em dois passos`() {
        val (a, b) = duasAntigas(); val g = pix(); compra()
        val t = cards()
        tocar(t, "R$ 600,00"); tocar(t, "Divisão")
        conferirJanela(a, b)
        val frase = "R$ 550,00 foram para Divisão. Não contam no Gastei e saem do Recebi."
        assertTrue(textos(t).toString(), frase in textos(t))
        t.onWindowFocusChanged(true); ShadowLooper.idleMainLooper()
        assertTrue("fechar a janela não apaga a frase", frase in textos(t))
        botao(t, "Desfazer").performClick(); ShadowLooper.idleMainLooper()
        assertEquals("volta para onde estava, e a escolha fica", listOf(Categorias.E_MEU, Categorias.DIVISAO), listOf(a, g).map { it.agora().categoria })
        botao(t, "Desfazer").performClick(); ShadowLooper.idleMainLooper()
        assertEquals("", g.agora().categoria)
    }

    @Test fun `separar um Pix do card tambem pergunta das antigas`() {
        val (a, b) = duasAntigas(); listOf("70,00", "600,00").map { pix(it) }
        val t = cards()
        tocar(t, "R$ 670,00 em 2 Pix"); botao(t, "Ver os 2").performClick(); ShadowLooper.idleMainLooper()
        escolherNaJanela("R$ 600,00"); escolherNaJanela("Divisão (devolvi a parte de alguém)")
        conferirJanela(a, b)
    }

    @Test fun `na Lista a janela passa so as marcadas`() {
        val (a, b) = duasAntigas(); pix()
        val t = Robolectric.buildActivity(TelaLista::class.java).setup().get()
        tocar(t, "R$ 600,00"); escolherNaJanela("Divisão (devolvi a parte de alguém)")
        conferirJanela(a, b)
        assertEquals(2, textos(t).count { it == "Pix enviado · Divisão" })
        assertEquals("R$ 550,00 foram para Divisão. Não contam no Gastei e saem do Recebi.", ShadowToast.getTextOfLatestToast())
    }

    @Test fun `em Onde foi a janela passa so as marcadas`() {
        val (a, b) = duasAntigas(); val g = pix(); compra()
        Livro.guarda(app).mudar { it.escolher(g.id, "Mercado") }
        val t = cards()
        tocar(t, "Mercado"); escolherNaJanela("R$ 600,00"); escolherNaJanela("Divisão (devolvi a parte de alguém)")
        assertEquals(Categorias.DIVISAO, g.agora().categoria)
        conferirJanela(a, b)
        assertEquals("R$ 550,00 foram para Divisão. Não contam no Gastei e saem do Recebi.", ShadowToast.getTextOfLatestToast())
    }

    @Test fun `fechada de qualquer jeito, so volta quando aparece outro`() {
        val (a, b) = duasAntigas(); pix(); compra()
        val t = cards()
        fun devolver(valor: String) { tocar(t, valor); tocar(t, "Divisão") }
        devolver("R$ 600,00"); assertTrue(perguntou())
        apertar(AlertDialog.BUTTON_NEGATIVE)
        assertEquals(listOf(Categorias.E_MEU, "Restaurante"), listOf(a, b).map { it.agora().categoria })
        val frase = "R$ 600,00 foram para Divisão. Não contam no Gastei e saem do Recebi."
        t.onWindowFocusChanged(true); ShadowLooper.idleMainLooper()
        assertTrue("fechar a janela não apaga a frase", frase in textos(t))

        pix("580,00"); t.onWindowFocusChanged(true)
        devolver("R$ 580,00"); assertFalse("já viu as duas", perguntou())
        antiga("70,00", "Lazer", "2027-03-12"); pix("590,00"); t.onWindowFocusChanged(true)
        devolver("R$ 590,00"); assertTrue(perguntou())
        assertEquals("mostra todas de novo", listOf("R$ 70,00\n12/03 · está em Lazer") + duasLinhas, opcoes())
        janela().cancel(); ShadowLooper.idleMainLooper()                         // o Voltar do celular, ou um toque fora
        pix("610,00"); t.onWindowFocusChanged(true)
        devolver("R$ 610,00"); assertFalse(perguntou())
    }

    @Test fun `sem outro Pix para o nome, com outra categoria ou pela notificacao, nao ha janela`() {
        antiga("30,00", "Lazer", "2027-03-10", "Cicrano Exemplo"); pix(); compra()
        val t = cards()
        tocar(t, "R$ 600,00"); tocar(t, "Divisão"); assertFalse("outra pessoa", perguntou())
        val (a, _) = duasAntigas()
        val g = pix("580,00"); t.onWindowFocusChanged(true)
        tocar(t, "R$ 580,00"); tocar(t, "Mercado"); assertFalse("foi um gasto", perguntou())
        assertEquals("Mercado", g.agora().categoria)
        val outro = pix("590,00")
        RespostaPergunta().onReceive(app, shadowOf(pergunta(outro).actions[0].actionIntent).savedIntent)
        ShadowLooper.idleMainLooper(); Perguntas.esperarFila()
        assertEquals(Categorias.DIVISAO, outro.agora().categoria)
        assertFalse(perguntou()); assertEquals(Categorias.E_MEU, a.agora().categoria)
    }

    @Test fun `foto da janela`() = fotoDaJanela("74-divisao-antigas")
    @Test @Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi", fontScale = 2f)
    fun `foto da janela com a maior letra`() = fotoDaJanela("75-divisao-antigas-letra-maxima")

    private fun fotoDaJanela(nome: String) {
        duasAntigas(); pix(); compra()
        val t = cards()
        tocar(t, "R$ 600,00"); tocar(t, "Divisão"); marcar("R$ 550,00")
        val m = t.resources.displayMetrics
        val v = janela().window!!.decorView
        repeat(2) {
            v.measure(View.MeasureSpec.makeMeasureSpec(m.widthPixels * 9 / 10, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(m.heightPixels * 9 / 10, View.MeasureSpec.AT_MOST))
            v.layout(0, 0, v.measuredWidth, v.measuredHeight); ShadowLooper.idleMainLooper()
        }
        v.jumpDrawablesToCurrentState()                                         // o visto entra com uma animação, e o relógio do teste está parado
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b))
        File("build/fotos-gastos").apply { mkdirs() }.resolve("$nome.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        todas(v).filterIsInstance<TextView>().filter { it.isShown && it.text.isNotEmpty() }.forEach { cabemOsTextos(it) }
    }

    // ---------- a nota do Recebi ----------

    private val jaSem = "Já sem R$ 600,00 que devolvi"
    private fun mandar() = Livro.guarda(app).mudar { it.marcarEnviadas(it.paraEnviar(50)) }
    private fun falados(a: Activity) = vistas(a).filter { it.isShown }.mapNotNull { it.contentDescription?.toString() }
    private fun devolvida(): Gasto = pix().also { g -> Livro.guarda(app).mudar { it.escolher(g.id, Categorias.DIVISAO) }; mandar() }
    private fun digitarSaldo() = Livro.guarda(app).mudar { it.conferirConta(100000, 10, 0, 0, agora - 3_600_000L * 5) }

    @Test fun `a nota fica embaixo do Recebi no alto, e o leitor de tela le os dois juntos`() {
        val antes = cards()
        assertTrue("sem devolução, como hoje", "Recebi: R$ 2.900,00" in falados(antes)); assertTrue(textos(antes).none { "devolvi" in it })
        devolvida()
        val t = cards()
        assertEquals(1, textos(t).count { it == jaSem })
        assertTrue(falados(t).toString(), "Recebi: R$ 2.900,00. $jaSem" in falados(t))
        foto("76-divisao-recebi-no-alto", t)
    }

    @Test fun `a nota so soma o que ele devolveu depois que o mes comecou`() {
        // Nos números inventados, março começou no dia 05.
        antiga("250,00", "Casa", "2027-03-04").let { g -> Livro.guarda(app).mudar { it.escolher(g.id, Categorias.DIVISAO) } }
        devolvida()
        val x = textos(cards())
        assertEquals(x.toString(), listOf(jaSem), x.filter { "devolvi" in it })
    }

    @Test fun `com o saldo digitado a nota fica no Ritmo do mes`() {
        digitarSaldo(); devolvida()
        val t = cards()
        val x = textos(t)
        assertEquals(x.toString(), 1, x.count { it == jaSem })
        assertTrue(x.indexOf("Ritmo do mês") in 0 until x.indexOf(jaSem))
        assertEquals("logo embaixo do valor", x.indexOf("R$ 2.900,00") + 1, x.indexOf(jaSem))
        assertTrue(falados(t).toString(), "Recebi: R$ 2.900,00. $jaSem" in falados(t))
    }

    @Test @Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi", fontScale = 2f)
    fun `com a maior letra a nota tambem aparece, e e lida junto`() {
        devolvida(); pix("70,00", "Cicrano Exemplo")
        val t = cards()
        assertTrue(falados(t).toString(), "Recebi: R$ 2.900,00. $jaSem" in falados(t))
        foto("77-divisao-recebi-letra-maxima", t)
    }

    @Test fun `com a escolha a caminho a nota some, e volta depois que o script responde`() {
        val g = pix(); compra()
        Livro.guarda(app).mudar { it.escolher(g.id, Categorias.DIVISAO) }
        val t = cards()
        assertTrue(textos(t).none { "devolvi" in it })
        mandar(); assertTrue(jaSem in textos(cards()))
        tocar(t, "R$ 77,00"); tocar(t, "Mercado")
        assertTrue("outra escolha a caminho", textos(t).none { "devolvi" in it })
    }

    @Test fun `ao abrir sem internet, a copia de antes da escolha nao mostra a nota`() {
        val arquivo = File(app.filesDir, "gastos.json")
        cards(); devolvida()                                                    // a busca deixou a cópia guardada
        TelaGastos.buscador = { BuscaGastos.Resultado.SemRede }
        arquivo.setLastModified(1_000)
        assertTrue(textos(cards()).none { "devolvi" in it })
        arquivo.setLastModified(agora)
        assertTrue(jaSem in textos(cards()))
    }

    @Test fun `vale a hora em que a busca comecou, e nao a em que terminou`() {
        // Entre o pedido e a resposta passou a hora: os números são de antes da escolha.
        devolvida()
        var hora = 0L
        TelaGastos.agora = { hora }
        TelaGastos.buscador = { hora = agora; BuscaGastos.Resultado.Novo(GastosInventados.completo()) }
        assertTrue(textos(cards()).none { "devolvi" in it })
    }

    @Test fun `se o mes atual nao veio do script, o Recebi do mes passado nao ganha a nota`() {
        devolvida()
        TelaGastos.buscador = { BuscaGastos.Resultado.Novo(GastosInventados.completo().let { g -> g.copy(meses = g.meses.drop(1)) }) }
        val t = cards()
        assertTrue(textos(t).any { it.startsWith("Fevereiro, desde") })
        assertTrue(textos(t).none { "devolvi" in it })
    }

    @Test fun `Recebi negativo aparece com a frase, no alto e no Ritmo do mes`() {
        devolvida()
        TelaGastos.buscador = { BuscaGastos.Resultado.Novo(GastosInventados.completo().let { g -> g.copy(meses = listOf(g.meses[0].copy(recebi = -60000)) + g.meses.drop(1)) }) }
        val falado = "Recebi: - R$ 600,00. Devolvi R$ 600,00 a mais do que recebi neste mês"
        val t = cards()
        assertTrue(falados(t).toString(), falado in falados(t)); assertTrue("- R$ 600,00" in textos(t))
        assertTrue(textos(t).none { it.startsWith("Nenhuma entrada") })
        digitarSaldo()
        assertTrue(falado in falados(cards()))
    }

    @Test fun `com a nota no alto, o total do mes e as categorias continuam a vista`() = comANotaCabe("78-divisao-nota-e-card")
    @Test @Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
    fun `com a nota no alto, em 360 de largura tambem`() = comANotaCabe("79-divisao-nota-celular-menor")

    private fun comANotaCabe(nome: String) {
        devolvida(); pix("70,00", "Cicrano Exemplo"); compra()
        val t = cards()
        assertTrue(jaSem in textos(t))
        tocar(t, "R$ 70,00"); foto(nome, t); foto(nome, t)
        val r = rolagem(t)
        assertEquals("o total do mês continua à vista", 0, r.scrollY)
        assertTrue("e as categorias cabem embaixo dele: ${bloco(t).bottom} em ${r.height - r.paddingTop - r.paddingBottom}", bloco(t).bottom <= r.height - r.paddingTop - r.paddingBottom)
    }

    // ---------- ajuda ----------

    private val PERGUNTA = "Algum destes também foi devolução?"

    private fun pergunta(g: Gasto): Notification = shadowOf(barra).getNotification(g.id, Perguntas.ID_PERGUNTA)
    private fun botoes(g: Gasto) = pergunta(g).actions.map { it.title.toString() }

    private fun janela() = ShadowAlertDialog.getLatestDialog() as AlertDialog
    private fun opcoes() = janela().listView.adapter.let { a -> (0 until a.count).map { a.getItem(it).toString() } }
    private fun escolherNaJanela(comeco: String) { val i = opcoes().indexOfFirst { it.startsWith(comeco) }; assertTrue("$comeco em ${opcoes()}", i >= 0); shadowOf(janela()).clickOnItem(i); ShadowLooper.idleMainLooper() }
    private fun apertar(b: Int) { janela().getButton(b).performClick(); ShadowLooper.idleMainLooper() }

    private fun medir(a: Activity) {
        val m = a.resources.displayMetrics
        a.window.decorView.apply {
            measure(View.MeasureSpec.makeMeasureSpec(m.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(m.heightPixels, View.MeasureSpec.EXACTLY))
            layout(0, 0, measuredWidth, measuredHeight)
        }
    }
    private fun foto(nome: String, a: Activity) {
        ShadowLooper.idleMainLooper(); medir(a)
        val v = a.window.decorView
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        File("build/fotos-gastos").apply { mkdirs() }.resolve("$nome.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun rolagem(a: Activity) = a.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as ScrollView
    private fun bloco(a: Activity) = vista(a, "Mercado").parent.parent.parent as View
    private fun canto(v: View) = IntArray(2).also { v.getLocationOnScreen(it) }
    private fun alto(v: View) = canto(v)[1]
    private fun centro(v: View) = canto(v).let { it[0] + v.width / 2f to it[1] + v.height / 2f }
    /** Nenhum texto do botão cortado, nem no fim da linha nem embaixo. */
    private fun cabemOsTextos(v: View) = todas(v).filterIsInstance<TextView>().forEach { x ->
        val l = x.layout
        assertTrue("${x.text} coube em ${x.width} por ${x.height}", (0 until l.lineCount).all { l.getEllipsisCount(it) == 0 && l.getLineWidth(it) <= x.width } && l.getLineEnd(l.lineCount - 1) == x.text.length && l.height <= x.height)
    }

    /** Segura o card e só então procura o lugar: as opções de baixo mudam quando ele sobe. */
    private fun arrastar(a: Activity, card: String, lugar: String) {
        medir(a)
        val v = vista(a, card)
        val desde = SystemClock.uptimeMillis()
        fun toque(acao: Int, onde: Pair<Float, Float>) = MotionEvent.obtain(desde, SystemClock.uptimeMillis(), acao, onde.first, onde.second, 0).let { e ->
            canto(v).let { e.offsetLocation(-it[0].toFloat(), -it[1].toFloat()) }
            v.dispatchTouchEvent(e); e.recycle()
        }
        toque(MotionEvent.ACTION_DOWN, centro(v))
        ShadowLooper.idleMainLooper(ViewConfiguration.getLongPressTimeout() + 200L, TimeUnit.MILLISECONDS)
        medir(a)
        val fim = centro(vista(a, lugar))
        toque(MotionEvent.ACTION_MOVE, fim); toque(MotionEvent.ACTION_UP, fim)
        ShadowLooper.idleMainLooper()
    }

    private fun todas(v: View): List<View> = listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { todas(v.getChildAt(it)) } else emptyList()
    private fun vistas(a: Activity) = todas(a.window.decorView)
    private fun textos(a: Activity) = vistas(a).filterIsInstance<TextView>().filter { it.isShown }.map { it.text.toString() }
    private fun vista(a: Activity, comeco: String): View =
        vistas(a).firstOrNull { it.contentDescription?.startsWith(comeco) == true } ?: error("Sem a vista: $comeco em ${vistas(a).mapNotNull { it.contentDescription }}")
    private fun tocar(a: Activity, comeco: String) { vista(a, comeco).performClick(); ShadowLooper.idleMainLooper() }
    private fun botao(a: Activity, texto: String): Button =
        vistas(a).filterIsInstance<Button>().firstOrNull { it.text.toString() == texto } ?: error("Sem o botão: $texto")
}
