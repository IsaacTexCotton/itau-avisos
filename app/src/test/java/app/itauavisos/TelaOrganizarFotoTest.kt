package app.itauavisos

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.ScrollView
import androidx.work.testing.WorkManagerTestInitHelper
import app.itauavisos.core.Aviso
import app.itauavisos.core.BuscaGastos
import app.itauavisos.core.Extrato
import app.itauavisos.core.Horas
import app.itauavisos.core.LinhaExtrato
import app.itauavisos.core.PlanoExtrato
import app.itauavisos.core.TextosGastos
import java.io.File
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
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

/** Fotos da tela Gastos com gastos para organizar, e da Lista de gastos, com valores inventados, em build/fotos-gastos (o GitHub as guarda junto do PR). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xhdpi")
class TelaOrganizarFotoTest {
    private val app = RuntimeEnvironment.getApplication()
    private val agora = GastosInventados.geradoEm + 60_000
    private var n = 0

    @Before fun antes() {
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        Caderno.recomecar()
        Livro.recomecar()
        android.provider.Settings.Secure.putString(app.contentResolver, "enabled_notification_listeners",
            android.content.ComponentName(app, OuvinteItau::class.java).flattenToString())
        TelaGastos.agora = { agora }
        TelaGastos.executar = { it.run() }
        TelaGastos.buscador = { BuscaGastos.Resultado.Novo(GastosInventados.completo()) }
        app.getSharedPreferences("configuracao", Context.MODE_PRIVATE).edit()
            .putString("endereco", "https://script.google.com/macros/s/" + "A".repeat(30) + "/exec").putString("chave_cifrada", "x").commit()
        Livro.guarda(app).mudar { it.comecarEm(agora - 20 * 86_400_000L) }
        compra("PADARIA EXEMPLO", "7,50", 60); compra("PADARIA EXEMPLO", "9,00", 1500); compra("CINEMA EXEMPLO", "64,00", 2000)
        Livro.guarda(app).mudar { l -> l.pendentes.forEach { l.escolher(it.id, if ("CINEMA" in it.quem) "Lazer" else "Mercado") } }
        compra("PADARIA EXEMPLO", "8,00", 30)
        compra("POSTO AVENIDA EXEMPLO", "20,00", 20)
        chega("Feito. Pix enviado", "Você enviou R$ 28,00 para Marina Exemplo da Silva Santos.", 200)
        chega("Pix recebido", "Você recebeu R$ 2.900,00 de EMPRESA EXEMPLO LTDA.", 400)
        compra("FARMACIA CENTRAL", "15,00", 1400)
        compra("LOJA TUDO ONLINE", "10,00", 1700)
    }

    @After fun depois() {
        TelaGastos.agora = { System.currentTimeMillis() }
        TelaGastos.executar = { Thread(it).start() }
        TelaGastos.buscador = null
        app.getSharedPreferences("configuracao", Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun chega(titulo: String, texto: String, minutos: Int) {
        val ms = agora - minutos * 60_000L
        Caderno.guardar(app, Aviso("%064x".format(++n), "com.itau", ms, ms, titulo, texto))
        Livro.acompanhar(app, agora)
    }
    private fun compra(loja: String, valor: String, minutos: Int) = chega("Compra aprovada", "Compra de R$ $valor aprovada no cartão final #a1b2, em $loja.", minutos)

    private fun foto(nome: String, tela: Activity, inteira: Boolean = false): Bitmap {
        ShadowLooper.idleMainLooper()
        val raiz: View = if (inteira) rolagem(tela).getChildAt(0) else tela.window.decorView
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
    private fun cards() = Robolectric.buildActivity(TelaGastos::class.java, TelaGastos.paraOrganizar(app)).setup().get()
    private fun vista(v: View, comeco: String): View? =
        if (v.contentDescription?.startsWith(comeco) == true) v else (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { vista(g.getChildAt(it), comeco) } }
    private fun tocar(a: Activity, comeco: String) { vista(a.window.decorView, comeco)!!.performClick(); ShadowLooper.idleMainLooper() }
    /** Gastos é a própria rolagem; nas outras telas ela fica embaixo da faixa com o nome. */
    private fun rolagem(a: Activity): ScrollView = a.findViewById<ViewGroup>(android.R.id.content).getChildAt(0).let { it as? ScrollView ?: (it as ViewGroup).getChildAt(1) as ScrollView }
    /** Card e categoria juntos na mesma tela, sem rolar: a parte de organizar inteira cabe na janela. */
    private fun cabe(a: Activity): Boolean {
        val r = rolagem(a)
        val bloco = vista(r, "Mercado")!!.parent.parent.parent as View
        return bloco.top >= r.scrollY && bloco.bottom <= r.scrollY + r.height - r.paddingTop - r.paddingBottom
    }

    @Test fun `foto da tela com cards, do dinheiro que entrou e da tela inteira`() {
        val t = cards()
        foto("5-tela-unica", t)
        assertTrue("os cards e as categorias cabem juntos", cabe(t))
        assertEquals("e o total do mês continua à vista", 0, rolagem(t).scrollY)
        foto("7-tela-unica-inteira", t, inteira = true)
        foto("5-tela-unica", t)
        tocar(t, "Entrou R$ 2.900,00"); foto("6-dinheiro-que-entrou", t)
    }

    /** O bloco como fica depois de guardar um extrato: um card por lugar, com valores e nomes inventados. */
    private fun comExtrato(): Activity {
        val r = java.util.Random(3)
        fun l(d: Int, tipo: String, nome: String, v: Long) = LinhaExtrato(java.time.LocalDate.parse(Horas.dia(agora)).minusDays(d.toLong()).toString(), tipo, nome, v)
        val linhas = List(12) { l(it, "COMPRA DÉBITO", "MERCADO EXEMPLO", -(4000L + r.nextInt(9000))) } + List(9) { l(it * 2, "PIX ENVIADO", "JOAO EXEMPLO DE SOUZA", -(1000L + r.nextInt(9000))) } +
            List(5) { l(it * 3, "PAGAMENTO DE PIX QRCODE", "FEIRA DO BAIRRO", -(1500L + r.nextInt(3000))) } + List(70) { l(20 + it, "COMPRA DÉBITO", "LOJA ${'A' + it % 26}${'A' + it / 26}", -(900L + r.nextInt(6000))) }
        Livro.guarda(app).mudar { livro ->
            val p = PlanoExtrato.montar(Extrato(linhas, emptyMap(), 0), livro, agora)
            livro.importar(p.itens, p.itens.filter { it.marcado }.map { it.gasto.id }.toSet(), agora)
        }
        return cards()
    }
    private fun janela(t: Activity, nome: String) {
        val v = ShadowAlertDialog.getLatestDialog().window!!.decorView
        v.measure(View.MeasureSpec.makeMeasureSpec((t.resources.displayMetrics.widthPixels * .9f).toInt(), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1500, View.MeasureSpec.AT_MOST))
        v.layout(0, 0, v.measuredWidth, v.measuredHeight)
        val b = Bitmap.createBitmap(v.measuredWidth, v.measuredHeight, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        File("build/fotos-gastos").apply { mkdirs() }.resolve("$nome.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun `fotos de um card por lugar`() {
        val t = comExtrato()
        foto("30-cards-por-lugar", t); foto("30-cards-por-lugar", t)
        assertTrue("os cards e as categorias cabem juntos", cabe(t))
        val mercado = Livro.ler(app).cards(0).first { it.primeiro.quem == "MERCADO EXEMPLO" }
        tocar(t, TextosGastos.reais(mercado.soma)); foto("31-card-marcado", t); foto("31-card-marcado", t)
        assertTrue(cabe(t))
        vistas(t).filterIsInstance<android.widget.Button>().first { it.text.startsWith("Ver as 12") }.performClick(); ShadowLooper.idleMainLooper()
        janela(t, "32-ver-um-por-um")
        ShadowAlertDialog.getLatestDialog().dismiss()
        tocar(t, "Ignorar"); janela(t, "33-confirmar"); ShadowAlertDialog.getLatestDialog().dismiss()
        tocar(t, "Mercado"); foto("34-depois-da-escolha", t); foto("34-depois-da-escolha", t)
    }

    @Test @Config(sdk = [34], qualifiers = "w360dp-h740dp-xhdpi")
    fun `num celular menor o card de varios tambem cabe sem rolar`() {
        val t = comExtrato()
        foto("35-cards-celular-menor", t); foto("35-cards-celular-menor", t)
        val mercado = Livro.ler(app).cards(0).first { it.primeiro.quem == "MERCADO EXEMPLO" }
        tocar(t, TextosGastos.reais(mercado.soma)); foto("35-cards-celular-menor", t)
        rolagem(t).let { r -> (vista(r, "Mercado")!!.parent.parent.parent as View).let { r.scrollTo(0, it.top) } }
        assertTrue(cabe(t))
    }

    @Test @Config(sdk = [34], qualifiers = "w393dp-h873dp-xhdpi", fontScale = 2f)
    fun `foto do card de varios com a maior letra`() {
        val t = comExtrato()
        val mercado = Livro.ler(app).cards(0).first { it.primeiro.quem == "MERCADO EXEMPLO" }
        tocar(t, TextosGastos.reais(mercado.soma)); foto("36-cards-letra-maxima", t, inteira = true)
    }
    private fun vistas(t: Activity): List<View> {
        fun de(v: View): List<View> = listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { de(v.getChildAt(it)) } else emptyList()
        return de(t.window.decorView)
    }

    @Test fun `foto com a leitura parada, com o alerta logo abaixo do topo`() {
        android.provider.Settings.Secure.putString(app.contentResolver, "enabled_notification_listeners", "")
        val t = cards()
        foto("16-leitura-parada", t); foto("16-leitura-parada", t)
        rolagem(t).scrollTo(0, 0)
        foto("16-leitura-parada", t)
        assertEquals(0, rolagem(t).scrollY)
    }

    @Test fun `foto com o card no ar, em cima de uma categoria`() {
        val t = cards()
        foto("12-arrastando", t)
        val card = vista(t.window.decorView, "R$ 15,00")!!
        fun centro(v: View) = IntArray(2).also { v.getLocationOnScreen(it) }.let { it[0] + v.width / 2f to it[1] + v.height / 2f }
        fun toque(acao: Int, onde: Pair<Float, Float>) =
            MotionEvent.obtain(0L, 10L, acao, onde.first, onde.second, 0).let { card.dispatchTouchEvent(it); it.recycle() }
        val inicio = centro(card)
        toque(MotionEvent.ACTION_DOWN, inicio)
        ShadowLooper.idleMainLooper(ViewConfiguration.getLongPressTimeout() + 200L, TimeUnit.MILLISECONDS)
        foto("12-arrastando", t)                // desenha as opções de novo antes de o dedo chegar nelas
        val fim = centro(vista(t.window.decorView, "Saúde")!!)
        toque(MotionEvent.ACTION_MOVE, fim)
        foto("12-arrastando", t)
        toque(MotionEvent.ACTION_UP, fim)
        assertTrue(Livro.ler(app).todos.any { it.categoria == "Saúde" })
        foto("13-depois-de-soltar", t)
    }

    @Test fun `foto dos gastos de uma categoria`() {
        val t = cards()
        tocar(t, "Mercado")
        val janela = ShadowAlertDialog.getLatestDialog().window!!.decorView
        val largura = (t.resources.displayMetrics.widthPixels * .9f).toInt()
        janela.measure(View.MeasureSpec.makeMeasureSpec(largura, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1400, View.MeasureSpec.AT_MOST))
        janela.layout(0, 0, janela.measuredWidth, janela.measuredHeight)
        val b = Bitmap.createBitmap(janela.measuredWidth, janela.measuredHeight, Bitmap.Config.ARGB_8888)
        janela.draw(Canvas(b))
        File("build/fotos-gastos").mkdirs()
        File("build/fotos-gastos/14-categoria-aberta.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(b.height > 200)
    }

    @Test fun `foto da lista`() {
        foto("8-lista", Robolectric.buildActivity(TelaLista::class.java).setup().get(), inteira = true)
    }

    @Test fun `foto de quando o ultimo card entra`() {
        Livro.guarda(app).mudar { l -> l.pendentes.drop(1).forEach { l.escolher(it.id, if (it.pedeEntrada) "Salário" else "Casa") } }
        val t = cards()
        foto("9-ultimo-card", t)
        tocar(t, "R$ 20,00"); tocar(t, "Transporte")
        foto("9-tudo-organizado", t)
        assertTrue(rolagem(t).scrollY == 0)
    }

    @Test @Config(sdk = [34], qualifiers = "w320dp-h640dp-xhdpi", fontScale = 1.5f)
    fun `foto em celular estreito com letra grande`() {
        foto("10-letra-grande-inteira", cards(), inteira = true)
    }

    @Test @Config(sdk = [34], qualifiers = "w393dp-h873dp-xhdpi", fontScale = 2f)
    fun `foto com a maior letra do Android`() {
        val t = cards()
        tocar(t, "Entrou R$ 2.900,00")
        foto("15-letra-maxima", t, inteira = true)
    }

    @Test @Config(sdk = [34], qualifiers = "w360dp-h740dp-xhdpi")
    fun `num celular menor a parte de organizar ainda cabe sem rolar`() {
        val t = cards()
        foto("11-celular-menor", t); foto("11-celular-menor", t)
        rolagem(t).let { r -> (vista(r, "Mercado")!!.parent.parent.parent as View).let { r.scrollTo(0, it.top) } }
        assertTrue(cabe(t))
    }
}
