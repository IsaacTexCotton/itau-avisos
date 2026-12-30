package app.itauavisos

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.TextView
import androidx.work.testing.WorkManagerTestInitHelper
import app.itauavisos.core.Aviso
import app.itauavisos.core.BuscaGastos
import app.itauavisos.core.Categorias
import app.itauavisos.core.Horas
import app.itauavisos.core.LivroCategorias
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
import java.io.File

/** O Livre para gastar e as faturas pelas telas. Tudo inventado. As fotos vão para build/fotos-gastos. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xhdpi")
class TelaLivreTest {
    private val app = RuntimeEnvironment.getApplication()
    private var agora = GastosInventados.geradoEm
    private fun ms(dia: String) = Horas.paraMs("${dia}T12:00:00-03:00")

    @Before fun antes() {
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        Caderno.recomecar(); Livro.recomecar()
        TelaGastos.agora = { agora }
        TelaGastos.executar = { it.run() }
        TelaGastos.buscador = { BuscaGastos.Resultado.Novo(GastosInventados.completo()) }
        TelaGastos.guarda(app).gravar(GastosInventados.completo())
        android.provider.Settings.Secure.putString(app.contentResolver, "enabled_notification_listeners", android.content.ComponentName(app, OuvinteItau::class.java).flattenToString())
        app.getSharedPreferences("configuracao", Context.MODE_PRIVATE).edit()
            .putString("endereco", "https://script.google.com/macros/s/" + "A".repeat(30) + "/exec").putString("chave_cifrada", "x").commit()
        Livro.guarda(app).mudar { it.comecarEm(ms("2027-03-01")) }
    }
    @After fun depois() {
        TelaGastos.agora = { System.currentTimeMillis() }
        TelaGastos.executar = { Thread(it).start() }
        TelaGastos.buscador = null
        app.getSharedPreferences("configuracao", Context.MODE_PRIVATE).edit().clear().commit()
    }

    // GastosInventados é de 22/03/2027.
    private fun mudar(acao: (LivroCategorias) -> Unit) = Livro.guarda(app).mudar(acao)
    private fun livre() = Livro.ler(app).livre(agora)
    private fun faturas() = Livro.ler(app).faturas()
    private fun conta(saldo: Long, fechada: Long? = 0, aberta: Long? = 0) = mudar { it.conferirConta(saldo, 10, fechada, aberta, agora - 3_600_000L * 5) }
    private fun fatura(total: Long, vence: String = "2027-04-10", nome: String = "Cartão Azul"): String {
        var c: String? = null
        mudar { c = it.guardarFatura(null, nome, vence, total, false, "Compras", agora - 3_600_000L * 5) }
        return c!!
    }
    private var n = 0
    private fun chega(titulo: String, texto: String, minutos: Int): String {
        val ms = agora - minutos * 60_000L
        val id = "%064x".format(++n)
        Caderno.guardar(app, Aviso(id, "com.itau", ms, ms, titulo, texto)); Livro.acompanhar(app, agora)
        return id
    }
    private fun pix(nome: String, valor: String, minutos: Int = 60) = chega("Feito. Pix enviado", "Você enviou R$ $valor para $nome.", minutos)
    private fun compra(loja: String, valor: String, minutos: Int = 60) = chega("Compra aprovada", "Compra de R$ $valor aprovada no cartão final #a1b2, em $loja.", minutos)

    private inline fun <reified T : Activity> abrir(): T = Robolectric.buildActivity(T::class.java).setup().get().also { ShadowLooper.idleMainLooper() }
    private fun vistas(v: View): List<View> = listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { vistas(v.getChildAt(it)) } else emptyList()
    private fun raiz(t: Activity) = t.findViewById<ViewGroup>(android.R.id.content)
    private fun textos(t: Activity) = vistas(raiz(t)).filterIsInstance<TextView>().map { it.text.toString() }
    private fun botao(t: Activity, nome: String) = vistas(raiz(t)).filterIsInstance<Button>().first { it !is CheckBox && it.text.startsWith(nome) }
    private fun tocar(t: Activity, nome: String) { org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(1)); val b = botao(t, nome); assertTrue("$nome está desligado: ${textos(t)}", b.isEnabled); b.performClick(); ShadowLooper.idleMainLooper() }
    private fun falado(t: Activity, comeco: String) = vistas(raiz(t)).firstOrNull { it.contentDescription?.startsWith(comeco) == true }
    private fun tocarFalado(t: Activity, comeco: String) { falado(t, comeco)!!.performClick(); ShadowLooper.idleMainLooper() }
    private fun seguinte(t: Activity) = shadowOf(t).nextStartedActivity?.component?.className
    private fun escrever(t: Activity, id: Int, v: String) { t.findViewById<EditText>(id).setText(v); ShadowLooper.idleMainLooper() }
    private fun janela() = ShadowAlertDialog.getLatestDialog() as AlertDialog
    private fun opcoes() = janela().listView.adapter.let { a -> (0 until a.count).map { a.getItem(it).toString() } }
    private fun escolher(t: String) { val i = opcoes().indexOfFirst { it.startsWith(t) }; assertTrue("$t em ${opcoes()}", i >= 0); shadowOf(janela()).clickOnItem(i); ShadowLooper.idleMainLooper() }
    private fun apertar(b: Int) { janela().getButton(b).performClick(); ShadowLooper.idleMainLooper() }
    private fun mensagem() = shadowOf(janela()).message.toString()
    private inline fun <reified T : Activity> abrirCom(i: android.content.Intent): T = Robolectric.buildActivity(T::class.java, i).setup().get().also { ShadowLooper.idleMainLooper() }

    private fun foto(t: Activity, nome: String): Bitmap {
        val rolagem = vistas(raiz(t)).filterIsInstance<android.widget.ScrollView>().first()
        val conteudo = if (t is TelaGastos) rolagem.getChildAt(0) else raiz(t).getChildAt(0)
        val largura = t.resources.displayMetrics.widthPixels
        val altura = if (t is TelaGastos) 0 else rolagem.top + rolagem.getChildAt(0).let { c ->
            c.measure(View.MeasureSpec.makeMeasureSpec(largura, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)); c.measuredHeight
        }
        conteudo.measure(View.MeasureSpec.makeMeasureSpec(largura, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(altura, if (altura == 0) View.MeasureSpec.UNSPECIFIED else View.MeasureSpec.EXACTLY))
        conteudo.layout(0, 0, largura, conteudo.measuredHeight)
        val imagem = Bitmap.createBitmap(largura, conteudo.measuredHeight, Bitmap.Config.ARGB_8888)
        imagem.eraseColor(Color.WHITE)
        conteudo.draw(Canvas(imagem))
        val pasta = File("build/fotos-gastos").apply { mkdirs() }
        File(pasta, "$nome.png").outputStream().use { imagem.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return imagem
    }

    // ---------- a primeira tela ----------

    @Test fun `antes de digitar, a primeira tela e a de hoje, com um convite embaixo`() {
        val t = abrir<TelaGastos>()
        assertTrue(textos(t).any { it == "R$ 1.944,00" })
        assertTrue("Quer ver quanto está livre para gastar?" in textos(t))
        foto(t, "50-convite")
        tocar(t, "Digitar")
        assertEquals(TelaConferirConta::class.java.name, seguinte(t))
    }

    @Test fun `depois de digitar, o alto mostra o livre, a conta, as faturas e o gastei`() {
        conta(290000, fechada = 60000, aberta = 12000); fatura(35900)
        val t = abrir<TelaGastos>()
        assertEquals("Livre para gastar: R$ 2.300,00. R$ 479,00 de faturas vencem em 10/04 e ainda não descontei.", falado(t, "Livre para gastar")!!.contentDescription)
        assertEquals("Na conta: R$ 2.900,00", falado(t, "Na conta")!!.contentDescription)
        assertEquals("Faturas: R$ 1.079,00", falado(t, "Faturas:")!!.contentDescription)
        assertFalse("Quer ver quanto está livre para gastar?" in textos(t))
        assertTrue(textos(t).toString(), textos(t).any { it.startsWith("Recebi R$ ") && it.endsWith("a mais do que gastei.") })
        foto(t, "51-inicio-livre")
        tocarFalado(t, "Livre para gastar"); assertEquals(TelaLivre::class.java.name, seguinte(t))
        tocarFalado(t, "Faturas:"); assertEquals(TelaFaturas::class.java.name, seguinte(t))
    }

    @Test fun `com a fatura deste mes o alto diz que ja descontou`() {
        conta(290000, fechada = 60000); fatura(35900, "2027-03-28")
        assertEquals("Livre para gastar: R$ 1.941,00. Já descontei as faturas.", falado(abrir<TelaGastos>(), "Livre para gastar")!!.contentDescription)
    }

    @Test fun `com outra frase no alto, a fatura que espera continua avisada`() {
        conta(-15000); fatura(35900)
        val t = abrir<TelaGastos>()
        assertEquals("Livre para gastar: - R$ 150,00. A conta está no limite do Itaú.", falado(t, "Livre para gastar")!!.contentDescription)
        assertEquals(1, textos(t).count { it == "A fatura de R$ 359,00 vence em 10/04 e ainda não descontei." })
        foto(t, "53b-inicio-negativo-com-fatura")
    }

    @Test fun `sem outra frase, o aviso da fatura aparece uma vez so`() {
        conta(290000); fatura(35900)
        assertEquals(1, textos(abrir<TelaGastos>()).count { "ainda não descontei" in it })
    }

    @Test fun `sem uma das faturas, o alto mostra so o que ha na conta e leva a digitar`() {
        conta(290000, fechada = null, aberta = null)
        val t = abrir<TelaGastos>()
        assertEquals("Na conta: R$ 2.900,00. Falta a fatura do Itaú para dizer o que está livre.", falado(t, "Na conta")!!.contentDescription)
        foto(t, "52-inicio-falta-fatura")
        tocarFalado(t, "Na conta"); assertEquals("o número sempre leva a de onde ele vem", TelaLivre::class.java.name, seguinte(t))
        tocar(t, "Digitar"); assertEquals(TelaConferirConta::class.java.name, seguinte(t))
    }

    @Test fun `a conta negativa aparece negativa`() {
        conta(-15000)
        val t = abrir<TelaGastos>()
        assertTrue(falado(t, "Livre para gastar: - R$ 150,00") != null)
        foto(t, "53-inicio-negativo")
    }

    // ---------- arrastar para Fatura ----------

    @Test fun `o Pix solto em Fatura baixa a fatura aberta, e desfazer volta tudo`() {
        conta(290000); val c = fatura(35900, "2027-03-28"); pix("Beltrana Exemplo", "77,00", 90); pix("Fulano Exemplo", "29,00")
        val antes = livre()
        val t = abrirCom<TelaGastos>(TelaGastos.paraOrganizar(app))
        assertEquals("Fatura do Cartão Azul, pagos R$ 0,00 de R$ 359,00, faltam R$ 359,00", falado(t, "Fatura do")!!.contentDescription)
        assertTrue("0 de 359" in textos(t))
        tocarFalado(t, "R$ 29,00"); foto(t, "54-card-marcado"); tocarFalado(t, "Fatura do")
        assertEquals(2900L, faturas().single { it.fatura.codigo == c }.pago)
        assertEquals(antes.livre!! + 2900, livre().livre)
        assertTrue(textos(t).toString(), "29 de 359" in textos(t))
        assertTrue(textos(t).toString(), textos(t).any { it.startsWith("R$ 29,00 pagaram a fatura do Cartão Azul. Faltam R$ 330,00.") })
        foto(t, "55-depois-de-soltar")
        tocar(t, "Desfazer")
        assertEquals(0L, faturas().single().pago)
        assertEquals(antes.livre, livre().livre)
    }

    @Test fun `compra no cartao nao paga fatura, e o app diz por que`() {
        conta(290000); fatura(35900); compra("LOJA EXEMPLO", "50,00")
        val t = abrirCom<TelaGastos>(TelaGastos.paraOrganizar(app))
        tocarFalado(t, "R$ 50,00"); tocarFalado(t, "Fatura do")
        assertTrue(textos(t).toString(), textos(t).any { it.startsWith("Compra no cartão não paga fatura.") })
        assertEquals(1, Livro.ler(app).pendentes.size)
        assertEquals(0L, faturas().single().pago)
    }

    @Test fun `sem fatura aberta, soltar o Pix abre a tela de digitar, e ele ja paga a nova`() {
        conta(290000); pix("Fulano Exemplo", "100,00")
        val t = abrirCom<TelaGastos>(TelaGastos.paraOrganizar(app))
        assertEquals("Fatura, digitar uma fatura", falado(t, "Fatura, ")!!.contentDescription)
        tocarFalado(t, "R$ 100,00"); tocarFalado(t, "Fatura, ")
        val d = abrirCom<TelaDigitarFatura>(shadowOf(t).nextStartedActivity)
        escrever(d, R.id.campo_cartao, "Cartão Azul"); escrever(d, R.id.campo_total, "359")
        d.escolherVencimento(java.time.LocalDate.parse("2027-03-25"))
        assertEquals("o que ele digitou fica ao escolher o dia", "359" to "Cartão Azul", d.findViewById<EditText>(R.id.campo_total).text.toString() to d.findViewById<EditText>(R.id.campo_cartao).text.toString())
        tocar(d, "Guardar")
        assertTrue(d.isFinishing)
        assertEquals(10000L, faturas().single().pago)
        assertTrue(Livro.ler(app).pendentes.isEmpty())
    }

    @Test fun `com duas abertas o app pergunta qual, e avisa quando passa do que falta`() {
        conta(290000); fatura(35900); val v = fatura(5000, nome = "Cartão Verde"); pix("Fulano Exemplo", "100,00")
        val t = abrirCom<TelaGastos>(TelaGastos.paraOrganizar(app))
        assertTrue("2 abertas" in textos(t))
        tocarFalado(t, "R$ 100,00"); tocarFalado(t, "Fatura, 2 abertas")
        assertEquals(2, opcoes().size)
        escolher("Cartão Verde")
        assertEquals("nada muda antes de ele confirmar", 0L, faturas().single { it.fatura.codigo == v }.pago)
        apertar(AlertDialog.BUTTON_POSITIVE)
        assertEquals(10000L, faturas().single { it.fatura.codigo == v }.pago)
    }

    @Test fun `tocar em Fatura sem card marcado abre as faturas`() {
        conta(290000); fatura(35900); pix("Fulano Exemplo", "100,00")
        val t = abrir<TelaGastos>()
        tocarFalado(t, "Fatura do")
        assertEquals(TelaFaturas::class.java.name, seguinte(t))
    }

    @Test fun `a lista de gastos tambem oferece a Fatura, e so para o que sai da conta`() {
        conta(290000); fatura(35900)
        val p = pix("Fulano Exemplo", "100,00"); val k = compra("LOJA EXEMPLO", "50,00")
        mudar { it.escolher(p, "Casa"); it.escolher(k, "Casa") }
        val t = abrir<TelaLista>()
        fun corrigir(id: String) { CorrecaoDeGasto(t) { _, acao -> Livro.guarda(app).mudar { acao(it) } }.abrir(Livro.ler(app).todos.single { it.id == id }); ShadowLooper.idleMainLooper() }
        corrigir(k)
        assertFalse(opcoes().any { it.startsWith("Fatura") })
        corrigir(p)
        escolher("Fatura")
        assertEquals(10000L, faturas().single().pago)
    }

    // ---------- a conta ----------

    @Test fun `a tela Livre mostra de onde vem o numero`() {
        conta(290000, fechada = 60000, aberta = 12000); fatura(35900); pix("Fulano Exemplo", "29,00")
        val t = abrir<TelaLivre>()
        val x = textos(t)
        assertTrue(x.toString(), "R$ 2.271,00" in x && "Ainda não descontei: Cartão Azul, vence em 10/04" in x && "A parte que só vence em 10/04" in x && "Conferir com o Itaú" in x)
        foto(t, "56-livre")
        tocar(t, "Faturas"); assertEquals(TelaFaturas::class.java.name, seguinte(t))
    }

    @Test fun `conferir pede o saldo e as faturas, e na primeira vez o dia em que vence`() {
        val t = abrir<TelaConferirConta>()
        assertFalse(botao(t, "Confirmar").isEnabled)
        escrever(t, R.id.campo_saldo, "2.900,00")
        assertTrue("sem fatura também serve", botao(t, "Confirmar").isEnabled)
        escrever(t, R.id.campo_fechada, "600"); escrever(t, R.id.campo_aberta, "0")
        assertFalse("falta o dia", botao(t, "Confirmar").isEnabled)
        escrever(t, R.id.campo_dia, "32"); assertFalse(botao(t, "Confirmar").isEnabled)
        escrever(t, R.id.campo_dia, "10")
        foto(t, "57-conferir-primeira-vez")
        tocar(t, "Confirmar")
        assertTrue(t.isFinishing)
        assertEquals(230000L, livre().livre)
        assertEquals("na primeira vez ele segue para as faturas de outro cartão", TelaFaturas::class.java.name, seguinte(t))
    }

    @Test fun `conferir de novo mostra a diferenca, aceita conta negativa e deixa mudar o dia`() {
        conta(290000); fatura(35900)
        val t = abrir<TelaConferirConta>()
        escrever(t, R.id.campo_saldo, "100")
        assertTrue(textos(t).toString(), "- R$ 2.800,00" in textos(t))
        vistas(raiz(t)).filterIsInstance<CheckBox>().single().performClick(); ShadowLooper.idleMainLooper()
        assertTrue(textos(t).toString(), "- R$ 3.000,00" in textos(t))
        escrever(t, R.id.campo_fechada, "0"); escrever(t, R.id.campo_aberta, "0")
        tocar(t, "A fatura vence todo dia 10"); escrever(t, R.id.campo_dia, "15")
        foto(t, "58-conferir-de-novo")
        tocar(t, "Confirmar")
        assertEquals(-10000L, livre().naConta)
        assertEquals(15, Livro.ler(app).diaDaFaturaDoItau)
        assertNull(seguinte(t))
    }

    @Test fun `girar o celular nao perde o que ele digitou`() {
        conta(290000)
        val c = Robolectric.buildActivity(TelaConferirConta::class.java).setup(); ShadowLooper.idleMainLooper()
        tocar(c.get(), "A fatura vence todo dia 10")
        escrever(c.get(), R.id.campo_saldo, "100"); escrever(c.get(), R.id.campo_dia, "15")
        c.recreate(); ShadowLooper.idleMainLooper()
        assertEquals("100" to "15", c.get().findViewById<EditText>(R.id.campo_saldo).text.toString() to c.get().findViewById<EditText>(R.id.campo_dia).text.toString())
        val f = Robolectric.buildActivity(TelaDigitarFatura::class.java, TelaDigitarFatura.nova(app)).setup(); ShadowLooper.idleMainLooper()
        escrever(f.get(), R.id.campo_cartao, "Cartão Azul"); escrever(f.get(), R.id.campo_total, "359"); f.get().escolherVencimento(java.time.LocalDate.parse("2027-04-10"))
        f.recreate(); ShadowLooper.idleMainLooper()
        tocar(f.get(), "Guardar")
        assertEquals(Triple("Cartão Azul", 35900L, "2027-04-10"), faturas().single().let { Triple(it.nome, it.fatura.total, it.fatura.vence) })
    }

    // ---------- faturas ----------

    @Test fun `a fatura mostra quanto ja pagou, cada pagamento e o botao de mudar o total`() {
        conta(290000); val c = fatura(35900)
        val ids = listOf(pix("Fulano Exemplo", "29,00", 180), pix("Fulano Exemplo", "30,00", 60)); mudar { it.pagarFatura(ids, c) }
        val t = abrir<TelaFaturas>()
        val x = textos(t)
        for (s in listOf("Fatura do Cartão Azul", "R$ 59,00", "de R$ 359,00", "Faltam R$ 300,00. Vence em 10/04.", "Mudar o total", "Já paguei")) assertTrue("$s em $x", s in x)
        assertEquals(2, x.count { it.startsWith("22/03 · ") })
        foto(t, "59-faturas")
    }

    @Test fun `mudar o total sobe e desce, no meio dos pagamentos, sem perder nenhum`() {
        conta(290000); val c = fatura(35900)
        fun total(v: String, frase: String) {
            val t = abrir<TelaFaturas>(); tocar(t, "Mudar o total")
            val m = abrirCom<TelaDigitarFatura>(shadowOf(t).nextStartedActivity)
            escrever(m, R.id.campo_total, v)
            assertTrue(textos(m).toString(), frase.isEmpty() || frase in textos(m))
            if (frase.isNotEmpty()) foto(m, "60-mudar-total")
            tocar(m, "Guardar"); assertTrue(m.isFinishing)
        }
        total("400", "")
        pix("Fulano Exemplo", "29,00", 180).let { p -> mudar { it.pagarFatura(listOf(p), c) } }
        total("500", "Você já pagou R$ 29,00. Vai faltar R$ 471,00.")
        pix("Fulano Exemplo", "71,00", 60).let { p -> mudar { it.pagarFatura(listOf(p), c) } }
        total("80", "Você já pagou R$ 100,00: a fatura fica paga, com R$ 20,00 a mais.")
        assertEquals(Triple(8000L, 10000L, 2000L), faturas().single().let { Triple(it.fatura.total, it.pago, it.aMais) })
        total("600", "Você já pagou R$ 100,00. Vai faltar R$ 500,00.")
        assertEquals(1, faturas().size)
        assertEquals(50000L, faturas().single().resto)
        assertEquals("2027-04-10" to "Compras", faturas().single().fatura.let { it.vence to it.categoria })
    }

    @Test fun `o nome do cartao e dele, e trocar nao perde nada`() {
        conta(290000); val c = fatura(35900); fatura(100, nome = "Outro")
        val p = pix("Fulano Exemplo", "29,00"); mudar { it.pagarFatura(listOf(p), c) }
        fun trocar(para: String) {
            val t = abrir<TelaFaturas>()
            falado(t, "Mais opções da fatura do Cartão")!!.performClick(); ShadowLooper.idleMainLooper(); escolher("Trocar o nome")
            vistas(janela().window!!.decorView).filterIsInstance<EditText>().single().setText(para); apertar(AlertDialog.BUTTON_POSITIVE)
        }
        fun aviso() = org.robolectric.shadows.ShadowToast.getTextOfLatestToast()
        trocar("  "); assertEquals("O nome não pode ficar vazio.", aviso())
        trocar("outro"); assertEquals("Outro cartão já tem este nome.", aviso())
        trocar("Cartão da loja"); assertEquals("Nome trocado.", aviso())
        assertEquals(listOf("Cartão da loja", "Outro"), Livro.ler(app).cartoes.sorted())
        assertEquals(35900L to 2900L, faturas().single { it.fatura.codigo == c }.let { it.fatura.total to it.pago })
    }

    @Test fun `a proxima fatura ja vem com o cartao, o mes seguinte e a pergunta do resto`() {
        conta(290000); fatura(35900, "2027-03-20")
        val t = abrir<TelaFaturas>(); tocar(t, "Digitar outra fatura")
        val d = abrirCom<TelaDigitarFatura>(shadowOf(t).nextStartedActivity)
        assertTrue(textos(d).toString(), "Cartão Azul" in textos(d) && "20/04/2027" in textos(d))
        escrever(d, R.id.campo_total, "500")
        assertFalse("falta responder do resto", botao(d, "Guardar").isEnabled)
        foto(d, "61-digitar-proxima")
        vistas(raiz(d)).filterIsInstance<android.widget.RadioButton>().first { it.text.startsWith("Sim") }.performClick(); ShadowLooper.idleMainLooper()
        tocar(d, "Guardar")
        assertEquals(listOf("Cartão Azul"), Livro.ler(app).cartoes)
        assertEquals(35900L, faturas().single { it.fatura.vence == "2027-04-20" }.dentro)
        assertEquals("o resto conta uma vez só", 50000L, livre().outras)
    }

    @Test fun `um cartao novo com nome em branco nao guarda, e o que ja existe continua o mesmo`() {
        conta(290000); fatura(35900)
        val d = abrirCom<TelaDigitarFatura>(TelaDigitarFatura.nova(app))
        tocar(d, "Cartão Azul"); escolher("Outro cartão")
        escrever(d, R.id.campo_total, "500")
        assertFalse(botao(d, "Guardar").isEnabled)
        escrever(d, R.id.campo_cartao, "   "); assertFalse(botao(d, "Guardar").isEnabled)
        escrever(d, R.id.campo_cartao, "x".repeat(80))
        assertEquals(LivroCategorias.TAMANHO_CARTAO, d.findViewById<EditText>(R.id.campo_cartao).text.length)
        escrever(d, R.id.campo_cartao, " cartão  azul")
        d.escolherVencimento(java.time.LocalDate.parse("2027-05-10"))
        tocar(d, "Guardar")
        // O nome é o de um cartão que já existe, e a anterior tem resto: a pergunta aparece antes de guardar.
        assertFalse(d.isFinishing)
        assertTrue(textos(d).toString(), "Falta dizer se o resto da anterior está dentro do total." in textos(d))
        vistas(raiz(d)).filterIsInstance<android.widget.RadioButton>().first { it.text.startsWith("Não") }.performClick(); ShadowLooper.idleMainLooper()
        tocar(d, "Guardar")
        assertEquals(listOf("Cartão Azul"), Livro.ler(app).cartoes)
        assertEquals(listOf(35900L, 50000L), faturas().map { it.fatura.total })
    }

    @Test fun `o Guardar desligado diz o que falta`() {
        conta(290000); fatura(35900); fatura(20000, "2027-05-10")
        val d = abrirCom<TelaDigitarFatura>(TelaDigitarFatura.nova(app)); tocar(d, "Cartão Azul"); escolher("Outro cartão")
        escrever(d, R.id.campo_total, "500"); assertTrue(textos(d).toString(), "Falta o nome do cartão." in textos(d))
        val v = abrirCom<TelaDigitarFatura>(TelaDigitarFatura.corrigir(app, faturas()[1].fatura.codigo))
        v.escolherVencimento(java.time.LocalDate.parse("2027-04-10"))
        assertTrue(textos(v).toString(), "O Cartão Azul já tem uma fatura que vence neste dia." in textos(v))
        assertFalse(botao(v, "Guardar").isEnabled)
        val n = abrirCom<TelaDigitarFatura>(TelaDigitarFatura.nova(app, "Cartão Azul")); escrever(n, R.id.campo_total, "100"); n.escolherVencimento(java.time.LocalDate.parse("2027-04-10"))
        assertTrue(textos(n).toString(), "Esta fatura já está no app, com R$ 359,00. Guardar troca o total dela." in textos(n))
    }

    @Test fun `apagar a fatura com Ja paguei pergunta se o dinheiro saiu, e a certa fica com ele`() {
        conta(290000); val c = fatura(35900); mudar { it.jaPaguei(c, "2027-03-22", 35900, true, agora) }
        val t = abrir<TelaFaturas>(); tocar(t, "Mais opções"); escolher("Apagar esta fatura"); apertar(AlertDialog.BUTTON_POSITIVE)
        assertEquals("Os R$ 359,00 saíram mesmo do Itaú?", shadowOf(janela()).title.toString())
        apertar(AlertDialog.BUTTON_POSITIVE)
        assertEquals(254100L, livre().livre)
        val d = abrirCom<TelaDigitarFatura>(TelaDigitarFatura.nova(app)); tocar(d, "Cartão Azul"); escolher("Outro cartão")
        escrever(d, R.id.campo_cartao, "Cartão Verde"); escrever(d, R.id.campo_total, "359"); d.escolherVencimento(java.time.LocalDate.parse("2027-04-10"))
        tocar(d, "Guardar"); escolher("R$ 359,00 · Já paguei"); apertar(AlertDialog.BUTTON_POSITIVE)
        assertEquals(35900L, faturas().single().pago)
        assertEquals(254100L, livre().livre)
    }

    @Test fun `o Ja paguei sem fatura fica na tela das faturas, para ligar ou tirar`() {
        conta(290000); val c = fatura(35900); mudar { it.jaPaguei(c, "2027-03-22", 10000, true, agora); it.apagarFatura(c) }; fatura(20000, nome = "Cartão Verde")
        val t = abrir<TelaFaturas>()
        assertTrue("Pagamentos sem fatura" in textos(t))
        foto(t, "68-pagamento-sem-fatura")
        tocarFalado(t, "22/03 · Já paguei"); escolher("Cartão Verde")
        assertEquals(10000L, faturas().single().pago)
        assertFalse("Pagamentos sem fatura" in textos(t))
        mudar { it.apagarFatura(faturas().single().fatura.codigo) }
        val u = abrir<TelaFaturas>(); tocarFalado(u, "22/03 · Já paguei"); apertar(AlertDialog.BUTTON_NEGATIVE)
        assertEquals(290000L, livre().livre)
    }

    @Test fun `ele escreve o saldo, vai ao Itau e troca o numero, mesmo girando o celular`() {
        conta(290000)
        val c = Robolectric.buildActivity(TelaConferirConta::class.java).setup(); ShadowLooper.idleMainLooper()
        escrever(c.get(), R.id.campo_saldo, "1.000,00")
        agora += 3 * 3_600_000L; chega("Pix recebido", "Você recebeu um Pix de R$ 500,00 de Fulano Exemplo.", 0); agora += 60_000L
        escrever(c.get(), R.id.campo_saldo, "1.500,00")
        agora += 60_000L; pix("Fulano Exemplo", "100,00", 0); agora += 60_000L
        c.recreate(); ShadowLooper.idleMainLooper()
        escrever(c.get(), R.id.campo_fechada, "0"); escrever(c.get(), R.id.campo_aberta, "0"); tocar(c.get(), "Confirmar")
        assertEquals(140000L, livre().livre)
    }

    @Test fun `o que sai da conta enquanto ele confere continua descontando`() {
        conta(290000)
        val t = abrir<TelaConferirConta>()
        escrever(t, R.id.campo_saldo, "1.000,00")
        agora += 60_000L; pix("Fulano Exemplo", "100,00", 0); agora += 60_000L
        escrever(t, R.id.campo_fechada, "0"); escrever(t, R.id.campo_aberta, "0"); tocar(t, "Confirmar")
        assertEquals(90000L, livre().livre)
    }

    @Test fun `ja paguei baixa a fatura, e da para tirar`() {
        conta(290000); val c = fatura(35900)
        val t = abrir<TelaFaturas>()
        t.perguntarDeOnde(c, 35900, java.time.LocalDate.parse("2027-03-22")); ShadowLooper.idleMainLooper()
        escolher("Saiu do Itaú")
        assertTrue(textos(t).toString(), "Paga em 22/03." in textos(t))
        foto(t, "62-fatura-paga")
        tocarFalado(t, "22/03 · Já paguei"); apertar(AlertDialog.BUTTON_POSITIVE)
        assertEquals(35900L, faturas().single().resto)
    }

    @Test fun `tirar um Pix da fatura volta o card, e apagar a fatura tambem`() {
        conta(290000); val c = fatura(35900); val p = pix("Fulano Exemplo", "29,00"); mudar { it.pagarFatura(listOf(p), c) }
        val t = abrir<TelaFaturas>()
        tocarFalado(t, "22/03 · Fulano"); apertar(AlertDialog.BUTTON_POSITIVE)
        assertEquals(1, Livro.ler(app).pendentes.size)
        mudar { it.pagarFatura(listOf(p), c) }
        tocar(t, "Mais opções"); escolher("Apagar esta fatura"); apertar(AlertDialog.BUTTON_POSITIVE)
        assertTrue(faturas().isEmpty())
        assertEquals(1, Livro.ler(app).pendentes.size)
    }

    @Test fun `depois de digitar a fatura, o app pergunta dos Pix que ja a pagaram`() {
        conta(290000); val p = pix("Fulano Exemplo", "29,00"); mudar { it.escolher(p, "Casa") }
        val d = abrirCom<TelaDigitarFatura>(TelaDigitarFatura.nova(app))
        escrever(d, R.id.campo_cartao, "Cartão Azul"); escrever(d, R.id.campo_total, "359"); d.escolherVencimento(java.time.LocalDate.parse("2027-03-25"))
        tocar(d, "Guardar")
        assertFalse(d.isFinishing)
        escolher("R$ 29,00"); apertar(AlertDialog.BUTTON_POSITIVE)
        assertTrue(d.isFinishing)
        assertEquals(2900L, faturas().single().pago)
    }

    @Test fun `tocar numa fatura dentro da categoria abre as faturas`() {
        conta(290000); fatura(35900, "2027-03-25"); fatura(70000, "2027-04-25"); pix("Fulano Exemplo", "29,00")
        val t = abrir<TelaGastos>()
        tocarFalado(t, "Compras"); assertFalse("a que vence depois do mês não entra", opcoes().any { "700,00" in it }); escolher("R$ 359,00")
        assertEquals(TelaFaturas::class.java.name, seguinte(t))
    }

    // ---------- apagar ----------

    @Test fun `apagar tudo avisa do saldo e das faturas, e desfazer traz de volta`() {
        conta(290000); fatura(35900)
        val t = abrir<TelaApagar>()
        tocar(t, "Apagar o que você digitou")
        assertTrue(mensagem(), "o saldo, as faturas" in mensagem())
        apertar(AlertDialog.BUTTON_POSITIVE)
        assertNull(livre().digitado)
        val lista = abrir<TelaLista>()
        assertTrue(textos(lista).any { it.startsWith("Você apagou o que tinha digitado.") })
        tocar(lista, "Desfazer")
        assertEquals(254100L, livre().let { it.naConta - it.faturas })
    }

    // ---------- letra grande ----------

    @Test @Config(sdk = [34], qualifiers = "w320dp-h640dp-xhdpi", fontScale = 2f)
    fun `com letra grande nada sai cortado`() {
        conta(12345678, fechada = 1234567, aberta = 12000); val c = fatura(3590000)
        val p = pix("Fulano Exemplo da Silva", "12.345,67"); mudar { it.pagarFatura(listOf(p), c) }
        pix("Beltrana Exemplo", "30,00")
        for ((t, nome) in listOf(abrir<TelaLivre>() to "63-livre-letra-grande", abrir<TelaFaturas>() to "64-faturas-letra-grande", abrir<TelaConferirConta>() to "65-conferir-letra-grande",
            abrirCom<TelaDigitarFatura>(TelaDigitarFatura.nova(app)) to "66-digitar-letra-grande", abrir<TelaGastos>() to "67-inicio-letra-grande")) {
            foto(t, nome)
            for (v in vistas(raiz(t)).filterIsInstance<TextView>().filter { it.text.isNotEmpty() && it.layout != null }) {
                val l = v.layout
                assertTrue("${v.text} em $nome", (0 until l.lineCount).none { l.getEllipsisCount(it) > 0 })
                assertTrue("${v.text} passa da altura em $nome", l.height <= v.height - v.compoundPaddingTop - v.compoundPaddingBottom + 1)
            }
        }
    }
}
