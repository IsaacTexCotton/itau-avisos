package app.itauavisos

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.ListView
import android.widget.TextView
import androidx.work.testing.WorkManagerTestInitHelper
import app.itauavisos.core.Aviso
import app.itauavisos.core.Extrato
import app.itauavisos.core.Horas
import app.itauavisos.core.LinhaExtrato
import app.itauavisos.core.PlanoExtrato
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
import org.robolectric.shadows.ShadowLooper
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream

/** Colocar o extrato em PDF: do arquivo escolhido até os cards. Extrato e avisos inventados. As fotos vão para build/fotos-gastos. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xhdpi")
class TelaExtratoTest {
    private val app = RuntimeEnvironment.getApplication()
    private val agora = Horas.paraMs("2026-12-05T18:30:00-03:00")
    private var n = 0

    @Before fun antes() {
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        Caderno.recomecar()
        Livro.recomecar()
        TelaGastos.agora = { agora }
        Livro.guarda(app).mudar { it.comecarEm(agora - 20 * 86_400_000L) }
    }
    @After fun depois() { TelaGastos.agora = { System.currentTimeMillis() } }

    private fun chega(titulo: String, texto: String, hora: String) {
        val ms = Horas.paraMs(hora)
        Caderno.guardar(app, Aviso("%064x".format(++n), "com.itau", ms, ms, titulo, texto))
        Livro.acompanhar(app, agora)
    }
    private fun inventado() = javaClass.getResourceAsStream("/extrato-inventado.pdf")!!.readBytes()
    private fun abrir() = Robolectric.buildActivity(TelaExtrato::class.java).setup().get()

    private fun escolher(t: TelaExtrato, conteudo: () -> InputStream) {
        val uri = Uri.parse("content://teste/${++n}")
        shadowOf(app.contentResolver).registerInputStreamSupplier(uri) { conteudo() }
        shadowOf(t).receiveResult(shadowOf(t).peekNextStartedActivityForResult()!!.intent, Activity.RESULT_OK, Intent().setData(uri))
        TelaExtrato.esperarLeitura()
        ShadowLooper.idleMainLooper()
    }
    private fun escolher(t: TelaExtrato, pdf: ByteArray) = escolher(t) { ByteArrayInputStream(pdf) }
    private fun comExtrato(): TelaExtrato = abrir().also { tocar(it, "Escolher o PDF"); escolher(it, inventado()) }

    private fun vistas(v: View): List<View> = listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { vistas(v.getChildAt(it)) } else emptyList()
    private fun raiz(t: Activity) = t.findViewById<ViewGroup>(android.R.id.content)
    private fun textos(t: Activity) = vistas(raiz(t)).filterIsInstance<TextView>().filter { it.isShown || true }.map { it.text.toString() }
    private fun botao(t: Activity, comeco: String) = vistas(raiz(t)).filterIsInstance<Button>().first { it !is CheckBox && it.text.startsWith(comeco) }
    private fun tocar(t: Activity, comeco: String) { botao(t, comeco).performClick(); ShadowLooper.idleMainLooper() }
    private fun lista(t: Activity) = vistas(raiz(t)).filterIsInstance<ListView>().single()

    /** A linha da lista com este texto, montada de novo pelo adaptador: a tela só tem as que cabem. */
    private fun linha(t: Activity, trecho: String): View {
        val l = lista(t)
        return (0 until l.adapter.count).map { l.adapter.getView(it, null, l) }.first { v -> v.contentDescription?.contains(trecho) == true }
    }

    private fun foto(nome: String, t: Activity) {
        ShadowLooper.idleMainLooper()
        val v = t.window.decorView
        val m = t.resources.displayMetrics
        v.measure(View.MeasureSpec.makeMeasureSpec(m.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(m.heightPixels, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, v.measuredWidth, v.measuredHeight)
        val b = Bitmap.createBitmap(v.measuredWidth, v.measuredHeight, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        File("build/fotos-gastos").apply { mkdirs() }.resolve("$nome.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun `abre o seletor de arquivos so para PDF`() {
        val t = abrir()
        foto("13-extrato-inicio", t)
        tocar(t, "Escolher o PDF")
        val i = shadowOf(t).peekNextStartedActivityForResult()!!.intent
        assertEquals(Intent.ACTION_OPEN_DOCUMENT, i.action)
        assertEquals("application/pdf", i.type)
    }

    @Test fun `mostra o que achou, confere o saldo e nada entra antes de confirmar`() {
        chega("Compra aprovada", "Compra de R$ 12,50 aprovada no cartão final #a1b2, em PADARIA EXEMPLO.", "2026-12-05T08:00:00-03:00")
        chega("Feito. Pix enviado", "Você enviou R$ 27,90 para Marina Exemplo.", "2026-12-04T09:00:00-03:00")
        val t = comExtrato()
        foto("14-extrato-conferir", t)
        val tudo = textos(t).joinToString("\n")
        assertTrue(tudo, "26 lançamentos, de 11/11 a 05/12" in tudo)
        assertTrue(tudo, "A soma fecha com o saldo do extrato. 18 dias ficaram sem conferência, por falta de saldo para comparar." in tudo)
        assertTrue(tudo, "1 já tinha chegado por aviso" in tudo)
        assertTrue(tudo, "1 parece com um aviso" in tudo)
        assertTrue(tudo, "1 lançamento futuro ficou de fora" in tudo)
        assertEquals("Guardar 24", botao(t, "Guardar").text.toString())
        assertEquals(2, Livro.ler(app).todos.size)
        assertTrue(linha(t, "Farmácia").contentDescription.contains("parece com R$ 27,90, Marina Exemplo · Pix enviado"))
    }

    @Test fun `desmarcar, guardar e ir para os cards`() {
        val t = comExtrato()
        linha(t, "Marina Exemplo").performClick()
        assertEquals("Guardar 25", botao(t, "Guardar").text.toString())
        tocar(t, "Guardar")
        foto("15-extrato-guardado", t)
        val livro = Livro.ler(app)
        assertEquals(25, livro.todos.size)
        assertFalse(livro.todos.any { "MARINA" in it.quem })
        assertTrue(textos(t).any { it.startsWith("Guardei 25") })
        tocar(t, "Organizar gastos")
        assertEquals(TelaGastos::class.java.name, shadowOf(t).nextStartedActivity.component!!.className)
    }

    @Test fun `o mesmo arquivo de novo avisa que ja entrou`() {
        tocar(comExtrato(), "Guardar")
        val t = comExtrato()
        assertTrue(textos(t).joinToString("\n"), "26 já tinham entrado por um extrato" in textos(t).joinToString("\n"))
        assertFalse(botao(t, "Guardar").isEnabled)
        assertEquals(26, Livro.ler(app).todos.size)
    }

    @Test fun `diz por que nao leu, e deixa escolher outro`() {
        val t = abrir()
        tocar(t, "Escolher o PDF"); escolher(t, "isto não é um PDF".toByteArray())
        assertTrue(textos(t).any { "não consegui abrir" in it.lowercase() })
        foto("16-extrato-erro", t)
        tocar(t, "Escolher o PDF"); escolher(t) { throw IOException("sumiu") }
        assertTrue(textos(t).any { "não consegui abrir" in it.lowercase() })
        tocar(t, "Escolher o PDF"); escolher(t, ByteArray(TelaExtrato.TAMANHO_MAXIMO + 1))
        assertTrue(textos(t).any { "grande demais" in it })
        tocar(t, "Escolher o PDF"); escolher(t, inventado())
        assertTrue(botao(t, "Guardar").isEnabled)
    }

    @Test fun `voltar sem escolher nada deixa a tela como estava`() {
        val t = abrir()
        tocar(t, "Escolher o PDF")
        shadowOf(t).receiveResult(shadowOf(t).peekNextStartedActivityForResult()!!.intent, Activity.RESULT_CANCELED, null)
        assertTrue(botao(t, "Escolher o PDF").isEnabled)
    }

    private fun quebrado() = PdfInventado.comLinhas(app, listOf(
        listOf("05/12/2026", "", "", "", "80,00"), listOf("05/12/2026", "COMPRA DÉBITO", "PADARIA EXEMPLO", "-10,00", ""),
        listOf("04/12/2026", "", "", "", "100,00"), listOf("04/12/2026", "COMPRA DÉBITO", "MERCADO EXEMPLO", "-20,00", ""),
        listOf("03/12/2026", "", "", "", "120,00"),
    ))

    /** Decisão do Isaac (23/12/2026): o dia que não bate com o saldo não entra. Antes, um botão marcava todos. */
    @Test fun `linha de um dia que nao bate com o saldo nao entra, nem com o toque`() {
        val t = abrir()
        tocar(t, "Escolher o PDF"); escolher(t, quebrado())
        foto("17-extrato-nao-fecha", t)
        val tudo = textos(t).joinToString("\n")
        assertTrue(tudo, "05/12" in tudo && "saíram R$ 10,00 que não achei" in tudo)
        assertFalse(tudo, "Marcar também" in tudo)
        assertEquals("Guardar 1", botao(t, "Guardar").text.toString())
        val presa = linha(t, "Padaria")
        assertFalse(presa.isEnabled)
        assertTrue(presa.contentDescription.contains("não entra: a conta deste dia não bate"))
        presa.performClick()
        tocar(t, "Guardar")
        assertEquals(listOf("MERCADO EXEMPLO"), Livro.ler(app).todos.map { it.quem })
    }

    @Test fun `conta quando dois dias so fecham juntos e quando o cofrinho fica de fora`() {
        fun abrirCom(vararg linhas: List<String>): String {
            val t = abrir(); tocar(t, "Escolher o PDF"); escolher(t, PdfInventado.comLinhas(app, listOf(listOf("extrato conta corrente"), listOf("Data", "Lançamentos", "Descrição", "Valor (R$)", "Saldo (R$)")) + linhas))
            return textos(t).joinToString("\n")
        }
        val noite = abrirCom(
            listOf("05/12/2026", "", "", "", "70,00"), listOf("05/12/2026", "COMPRA DÉBITO", "PADARIA EXEMPLO", "-5,00", ""),
            listOf("04/12/2026", "", "", "", "80,00"), listOf("04/12/2026", "COMPRA DÉBITO", "BAR EXEMPLO", "-5,00", ""), listOf("04/12/2026", "COMPRA DÉBITO", "MERCADO EXEMPLO", "-20,00", ""),
            listOf("03/12/2026", "", "", "", "100,00"),
        )
        assertTrue(noite, "A soma fecha com o saldo do extrato." in noite && "2 dias só fecham junto com o dia vizinho" in noite)
        val cofre = abrirCom(
            listOf("05/12/2026", "", "", "", "75,00"), listOf("05/12/2026", "COMPRA DÉBITO", "PADARIA EXEMPLO", "-5,00", ""), listOf("05/12/2026", "RESGATE", "COFRINHOS", "50,00", ""),
            listOf("04/12/2026", "", "", "", "80,00"), listOf("04/12/2026", "COMPRA DÉBITO", "MERCADO EXEMPLO", "-20,00", ""), listOf("03/12/2026", "", "", "", "100,00"),
        )
        assertTrue(cofre, "Fiz a conta sem o cofrinho" in cofre)
    }

    @Test fun `liberar um dia mostra a diferenca antes, e so entao as linhas dele entram`() {
        val t = abrir()
        tocar(t, "Escolher o PDF"); escolher(t, quebrado())
        assertTrue(textos(t).joinToString("\n"), textos(t).any { "1 dia conferido com o saldo. 1 dia precisa de você:" in it })
        fun janela() = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog()
        fun tocarLiberar() { (0 until lista(t).adapter.count).map { lista(t).adapter.getView(it, null, lista(t)) }.flatMap { vistas(it) }.filterIsInstance<Button>().first { it.text == "Liberar 05/12" }.performClick(); ShadowLooper.idleMainLooper() }
        tocarLiberar()
        val recado = shadowOf(janela()).message.toString()
        assertTrue(recado, "05/12: saíram R$ 10,00 que não achei" in recado && "fim do extrato" in recado)
        janela().getButton(android.app.AlertDialog.BUTTON_NEGATIVE).performClick(); ShadowLooper.idleMainLooper()
        assertFalse(linha(t, "Padaria").isEnabled)
        tocarLiberar()
        janela().getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick(); ShadowLooper.idleMainLooper()
        assertTrue(linha(t, "Padaria").isEnabled)
        assertFalse(linha(t, "Padaria").contentDescription.contains("não entra"))
        vistas(lista(t)).filterIsInstance<CheckBox>().forEach { it.jumpDrawablesToCurrentState() }
        foto("34-extrato-liberado", t)
        assertEquals("Guardar 2", botao(t, "Guardar").text.toString())
        tocar(t, "Guardar")
        assertEquals(setOf("PADARIA EXEMPLO", "MERCADO EXEMPLO"), Livro.ler(app).todos.map { it.quem }.toSet())
    }

    // ---------- relatório ----------

    private fun relatorio(t: TelaExtrato): TelaRelatorio {
        tocar(t, "Relatório da leitura")
        val i = shadowOf(t).nextStartedActivity
        assertEquals(TelaRelatorio::class.java.name, i.component!!.className)
        return Robolectric.buildActivity(TelaRelatorio::class.java, i).setup().get()
    }
    private fun copiado() = app.getSystemService(android.content.ClipboardManager::class.java).primaryClip?.getItemAt(0)?.text?.toString()

    @Test fun `o relatorio aparece inteiro antes de copiar, sem guardar nada e sem nada do extrato`() {
        val t = abrir()
        tocar(t, "Escolher o PDF"); escolher(t, quebrado())
        val r = relatorio(t)
        foto("27-relatorio", r)
        val naTela = textos(r).single { it.startsWith("Relatório da leitura do extrato") }
        assertNull(copiado())
        tocar(r, "Copiar relatório")
        assertEquals(naTela, copiado())
        assertTrue(naTela, "Trechos que não batem: 1" in naTela && "Lançamentos lidos: 2" in naTela)
        for (x in listOf("PADARIA", "MERCADO", "EXEMPLO", "10,00", "20,00", "80,00", "05/12", "2026")) assertFalse("$x em $naTela", naTela.contains(x, ignoreCase = true))
        assertEquals(0, Livro.ler(app).todos.size)
    }

    @Test fun `a leitura que falha tambem tem relatorio, e um arquivo novo nao fica com o do anterior`() {
        val t = abrir()
        tocar(t, "Escolher o PDF"); escolher(t, PdfInventado.comLinhas(app, listOf(listOf("um", "texto", "comprido", "sem", "lançamento"))))
        val r = relatorio(t)
        assertTrue(textos(r).joinToString(), textos(r).any { "não leu (VAZIO)" in it })
        tocar(t, "Escolher o PDF"); escolher(t, "isto não é um PDF".toByteArray())
        assertFalse(textos(t).any { it == "Relatório da leitura" })
    }

    // ---------- depois de apagar ----------

    @Test fun `guardar outro extrato avisa que o desfazer acaba`() {
        tocar(comExtrato(), "Guardar")
        // A releitura dos avisos vence o prazo pela hora de verdade do celular.
        Livro.apagar(app, tudo = false, lugares = false, System.currentTimeMillis())
        val t = comExtrato()
        tocar(t, "Guardar")
        val d = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog()
        assertTrue(shadowOf(d).message.toString().contains("26 gastos"))
        assertEquals(0, Livro.ler(app).todos.size)
        d.getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick(); ShadowLooper.idleMainLooper()
        assertEquals(26, Livro.ler(app).todos.size)
        assertNull(Livro.ler(app).podeDesfazer(agora))
    }

    // ---------- o Guardado (28/12/2026) ----------

    @Test fun `extrato sem nada novo ainda confere o periodo do Guardado`() {
        val t = comExtrato()
        tocar(t, "Guardar ")
        assertFalse("sem valor digitado, o extrato não fala do Guardado", textos(t).any { "Guardado" in it })
        Livro.guarda(app).mudar { it.digitarGuardado(100000, Horas.paraMs("2026-12-01T12:00:00-03:00")) }

        tocar(t, "Colocar outro PDF"); tocar(t, "Escolher o PDF"); escolher(t, inventado())
        assertTrue(botao(t, "Marcar o período como conferido").isEnabled)
        val antes = Livro.ler(app).todos.size
        tocar(t, "Marcar o período como conferido")
        assertEquals(antes, Livro.ler(app).todos.size)
        val fim = textos(t)
        assertTrue(fim.toString(), "Período conferido para o Guardado. Nenhum lançamento novo entrou." in fim)
        assertFalse(fim.toString(), fim.any { it.startsWith("Eles ficam na lista") || it.startsWith("Todos já têm") })
        assertTrue(fim.toString(), fim.any { it.startsWith("Guardado: R$ ") })
        foto("49-extrato-conferido", t)
        tocar(t, "Ver o Guardado")
        assertEquals(TelaGuardado::class.java.name, shadowOf(t).nextStartedActivity.component?.className)
    }

    @Test fun `extrato que nao ajuda o Guardado nao oferece conferir`() {
        val t = comExtrato()
        tocar(t, "Guardar ")
        // Digitado depois do último dia do extrato: ele não diz nada do que veio depois.
        Livro.guarda(app).mudar { it.digitarGuardado(100000, agora) }
        tocar(t, "Colocar outro PDF"); tocar(t, "Escolher o PDF"); escolher(t, inventado())
        assertFalse(botao(t, "Guardar").isEnabled)
    }

    @Test fun `quem apagou so o valor do Guardado le isso ao guardar o extrato`() {
        Livro.guarda(app).mudar { it.digitarGuardado(100000, agora) }
        Livro.apagar(app, tudo = true, lugares = false, System.currentTimeMillis())
        val t = comExtrato()
        tocar(t, "Guardar ")
        val m = shadowOf(org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog()).message.toString()
        assertTrue(m, m.startsWith("Você apagou o valor do Guardado e ainda pode desfazer."))
    }

    @Test @Config(sdk = [34], qualifiers = "w320dp-h640dp-xhdpi", fontScale = 1.5f)
    fun `foto em celular estreito com letra grande`() { foto("18-extrato-letra-grande", comExtrato()) }

    @Test fun `a lista comprida mostra os mais novos primeiro e o resto quando ele pede`() {
        val linhas = (1..130).map { LinhaExtrato("2026-11-%02d".format(1 + it % 28), "COMPRA DÉBITO", "LOJA $it", -100L * it) }
        Livro.guarda(app).mudar { l ->
            val p = PlanoExtrato.montar(Extrato(linhas, emptyMap(), 0), l, agora)
            l.importar(p.itens, p.itens.map { it.gasto.id }.toSet(), agora)
        }
        val l = Robolectric.buildActivity(TelaLista::class.java).setup().get()
        fun quantos() = textos(l).count { it.startsWith("Loja ") }
        assertEquals(100, quantos())
        tocar(l, "Mostrar mais antigos (30)")
        assertEquals(130, quantos())
    }

    @Test fun `a lista leva ao extrato e o card do extrato mostra so o dia`() {
        tocar(comExtrato(), "Guardar")
        val l = Robolectric.buildActivity(TelaLista::class.java).setup().get()
        tocar(l, "Colocar o extrato")
        assertEquals(TelaExtrato::class.java.name, shadowOf(l).nextStartedActivity.component!!.className)
        val c = Robolectric.buildActivity(TelaGastos::class.java, Intent(app, TelaGastos::class.java)).setup().get()
        foto("19-cards-do-extrato", c)
        assertFalse(textos(c).any { "12:00" in it })
    }
}
