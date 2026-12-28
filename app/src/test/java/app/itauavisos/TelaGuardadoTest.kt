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
import app.itauavisos.core.BuscaGastos
import app.itauavisos.core.Categorias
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
import org.robolectric.shadows.ShadowAlertDialog
import org.robolectric.shadows.ShadowLooper
import java.io.File

/** O Guardado pelas telas: a linha da primeira tela, a conta, as perguntas e corrigir o valor. Tudo inventado. As fotos vão para build/fotos-gastos. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xhdpi")
class TelaGuardadoTest {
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
    private fun digitar(centavos: Long, dia: String = "2027-03-05") = Livro.guarda(app).mudar { it.digitarGuardado(centavos, ms(dia)) }
    private fun extrato(de: String, emitido: String, vararg l: LinhaExtrato, naoLidas: Int = 0) = Livro.guarda(app).mudar { livro ->
        val p = PlanoExtrato.montar(Extrato(l.toList(), emptyMap(), 0, naoLidas, de to emitido, emitido), livro, ms(emitido))
        livro.importar(p.itens, p.itens.filter { it.marcado }.map { it.gasto.id }.toSet(), ms(emitido), emptySet(), p.cobertura)
    }
    private fun guardou(dia: String, c: Long) = LinhaExtrato(dia, "SAÍDA APLIC AUTOMAT", "COFRINHOS", -c)
    private fun retirou(dia: String, c: Long) = LinhaExtrato(dia, "RESGATE", "COFRINHOS", c)
    private fun viagem(dia: String, c: Long) = LinhaExtrato(dia, "DINHEIRO GUARDADO", "VIAGEM", -c)
    private fun comConta() { digitar(200000); extrato("2027-03-01", "2027-03-20", guardou("2027-03-12", 30000), retirou("2027-03-14", 15000), guardou("2027-03-18", 20000)) }

    private inline fun <reified T : Activity> abrir(): T = Robolectric.buildActivity(T::class.java).setup().get().also { ShadowLooper.idleMainLooper() }
    private fun vistas(v: View): List<View> = listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { vistas(v.getChildAt(it)) } else emptyList()
    private fun raiz(t: Activity) = t.findViewById<ViewGroup>(android.R.id.content)
    private fun textos(t: Activity) = vistas(raiz(t)).filterIsInstance<TextView>().map { it.text.toString() }
    private fun botao(t: Activity, nome: String) = vistas(raiz(t)).filterIsInstance<Button>().first { it !is CheckBox && it.text.startsWith(nome) }
    private fun tocar(t: Activity, nome: String) { org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(1)); botao(t, nome).performClick(); ShadowLooper.idleMainLooper() }
    private fun linha(t: Activity) = vistas(raiz(t)).single { it.contentDescription?.startsWith("Guardado:") == true }
    private fun conteudoEmToque(t: Activity) = raiz(t).isInTouchMode
    private fun total() = Livro.ler(app).guardado(agora).total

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

    @Test fun `antes de digitar, a linha leva direto ao campo`() {
        val t = abrir<TelaGastos>()
        assertEquals("Guardado: Digitar, quanto você tem nos cofrinhos", linha(t).contentDescription)
        linha(t).performClick()
        assertEquals(TelaCorrigirGuardado::class.java.name, shadowOf(t).nextStartedActivity.component!!.className)
        foto(t, "40-inicio-digitar")
    }

    @Test fun `a linha mostra o total e abre a conta`() {
        comConta()
        val t = abrir<TelaGastos>()
        assertEquals("Guardado: R$ 2.350,00, nos cofrinhos, até 19/03", linha(t).contentDescription)
        linha(t).performClick()
        assertEquals(TelaGuardado::class.java.name, shadowOf(t).nextStartedActivity.component!!.className)
        // Os números do mês não mudam com o valor digitado.
        assertTrue(textos(t).any { it == "R$ 1.944,00" })
        foto(t, "41-inicio-com-total")
    }

    @Test fun `ao voltar para a primeira tela, a linha ja traz o valor novo`() {
        comConta()
        val c = Robolectric.buildActivity(TelaGastos::class.java).setup()
        c.pause()
        digitar(500000, "2027-03-22")
        c.resume()
        assertTrue(linha(c.get()).contentDescription.startsWith("Guardado: R$ 5.000,00"))
    }

    @Test fun `com cards para organizar, a linha vem depois das categorias e nao empurra nada`() {
        extrato("2027-03-01", "2027-03-21", LinhaExtrato("2027-03-15", "PIX TRANSF", "FULANO EXEMPLO", -5000))
        val t = abrir<TelaGastos>()
        val ordem = vistas(raiz(t)).mapNotNull { it.contentDescription?.toString() }
        assertTrue(ordem.toString(), ordem.indexOfFirst { it.startsWith("Guardado:") } > ordem.indexOfFirst { it.startsWith("Mercado") })
    }

    @Test fun `com um card marcado, a linha tambem se refaz ao voltar`() {
        extrato("2027-03-01", "2027-03-21", LinhaExtrato("2027-03-15", "PIX TRANSF", "FULANO EXEMPLO", -5000))
        val c = Robolectric.buildActivity(TelaGastos::class.java).setup(); ShadowLooper.idleMainLooper()
        vistas(raiz(c.get())).first { it.contentDescription?.contains("Fulano") == true }.performClick(); ShadowLooper.idleMainLooper()
        c.pause(); digitar(500000, "2027-03-22"); c.resume()
        assertTrue(linha(c.get()).contentDescription.startsWith("Guardado: R$ 5.000,00"))
    }

    // ---------- a conta ----------

    @Test fun `a tela conta de onde vem cada real`() {
        comConta()
        val t = abrir<TelaGuardado>()
        val x = textos(t)
        for (s in listOf("Nos cofrinhos do Itaú, até 19/03:", "R$ 2.350,00", "Sem o rendimento desde 05/03, que o extrato não mostra.", "Você digitou em 05/03", "R$ 2.000,00", "12/03 · Guardou", "+ R$ 300,00", "14/03 · Retirou", "- R$ 150,00"))
            assertTrue("$s em $x", s in x)
        foto(t, "42-guardado")
    }

    @Test fun `muitos movimentos viram uma linha so com os antigos`() {
        digitar(0, "2027-01-01")
        extrato("2027-01-01", "2027-03-20", *(8..67).map { guardou(java.time.LocalDate.parse("2027-01-01").plusDays(it.toLong()).toString(), 100) }.toTypedArray())
        val x = textos(abrir<TelaGuardado>())
        assertEquals(TelaGuardado.NA_LISTA, x.count { " · Guardou" in it })
        assertTrue(x.any { it.startsWith("Antes de ") })
        assertTrue("R$ 60,00" in x)
    }

    @Test fun `as perguntas se respondem com um toque, e se desfazem`() {
        digitar(200000)
        extrato("2027-03-01", "2027-03-20", guardou("2027-03-08", 30000), viagem("2027-03-16", 8000))
        val t = abrir<TelaGuardado>()
        assertTrue("2 para conferir" in textos(t))
        foto(t, "43-perguntas")
        tocar(t, "É do cofrinho")
        assertEquals(238000L, total())
        assertEquals(Categorias.E_MEU, Livro.ler(app).todos.single { "VIAGEM" in it.quem }.categoria)
        assertTrue("1 para conferir" in textos(t))
        tocar(t, "Desfazer")
        assertEquals(230000L, total())
        tocar(t, "Foi antes")
        assertEquals(200000L, total())
        tocar(t, "Não é")
        assertFalse(textos(t).any { "para conferir" in it })
        // O "não é" não prende ele: dá para rever.
        val outra = abrir<TelaGuardado>()
        tocar(outra, "Rever as 2 respostas")
        assertTrue("2 para conferir" in textos(outra))
    }

    @Test fun `girar o celular ou cancelar a correcao nao perde o desfazer`() {
        digitar(200000); extrato("2027-03-01", "2027-03-20", viagem("2027-03-16", 8000))
        val c = Robolectric.buildActivity(TelaGuardado::class.java).setup()
        tocar(c.get(), "É do cofrinho")
        c.recreate(); ShadowLooper.idleMainLooper()
        c.pause(); c.resume()
        tocar(c.get(), "Desfazer a última")
        assertEquals(200000L, total())
        assertEquals("", Livro.ler(app).todos.single().categoria)
    }

    @Test fun `toque duplo responde uma pergunta so, e o desfazer volta uma por uma`() {
        digitar(200000); extrato("2027-03-01", "2027-03-20", guardou("2027-03-06", 100), guardou("2027-03-07", 200), guardou("2027-03-08", 300))
        val t = abrir<TelaGuardado>()
        tocar(t, "Foi antes")
        botao(t, "Foi antes").performClick(); ShadowLooper.idleMainLooper()
        assertTrue("2 para conferir" in textos(t))
        tocar(t, "Foi antes")
        tocar(t, "Desfazer"); tocar(t, "Desfazer")
        assertTrue("3 para conferir" in textos(t))
    }

    @Test fun `depois de responder o foco do teclado vai para a proxima pergunta`() {
        digitar(200000); extrato("2027-03-01", "2027-03-20", guardou("2027-03-06", 100), guardou("2027-03-07", 200))
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        val t = abrir<TelaGuardado>()
        assertTrue(botao(t, "Foi antes").requestFocus())
        tocar(t, "Foi antes")
        assertEquals("Foi antes" to false, (raiz(t).findFocus() as? Button)?.text to conteudoEmToque(t))
    }

    @Test fun `com a conta abaixo de zero a tela nao promete um numero`() {
        digitar(1000); extrato("2027-03-01", "2027-03-20", retirou("2027-03-14", 5000))
        val x = textos(abrir<TelaGuardado>())
        assertTrue(x.toString(), "Nos cofrinhos do Itaú" in x)
        assertFalse(x.any { it.startsWith("Nos cofrinhos do Itaú,") })
    }

    @Test fun `falta de extrato manda colocar o extrato`() {
        comConta()
        extrato("2027-03-21", "2027-03-22", LinhaExtrato("2027-03-21", "COMPRA DÉBITO", "LOJA EXEMPLO", -100))
        val t = abrir<TelaGuardado>()
        assertTrue(textos(t).any { it.startsWith("Falta o extrato de 20/03.") })
        tocar(t, "Colocar o extrato")
        assertEquals(TelaExtrato::class.java.name, shadowOf(t).nextStartedActivity.component!!.className)
        assertTrue(linha(abrir<TelaGastos>()).contentDescription.endsWith("confira: falta extrato"))
        foto(t, "44-falta")
    }

    // ---------- corrigir ----------

    private fun escrever(t: Activity, v: String) { vistas(raiz(t)).filterIsInstance<EditText>().single().setText(v); ShadowLooper.idleMainLooper() }

    @Test fun `corrigir mostra a diferenca antes, e so guarda com valor certo`() {
        comConta()
        val t = abrir<TelaCorrigirGuardado>()
        assertFalse(botao(t, "Confirmar").isEnabled)
        escrever(t, "23.62")
        assertFalse(botao(t, "Confirmar").isEnabled)
        escrever(t, "2.362,40")
        assertTrue("+ R$ 12,40" in textos(t))
        foto(t, "45-corrigir")
        tocar(t, "Confirmar")
        assertTrue(t.isFinishing)
        assertEquals(236240L, total())
        assertEquals(agora, Livro.ler(app).guardado(agora).valor!!.ms)
    }

    @Test fun `na primeira vez nao ha diferenca, zero vale e cancelar nao guarda`() {
        val t = abrir<TelaCorrigirGuardado>()
        assertTrue("Digitar o valor" in textos(t))
        assertFalse(textos(t).any { it == "Diferença" })
        escrever(t, "100")
        tocar(t, "Cancelar")
        assertTrue(t.isFinishing)
        assertNull(total())
        abrir<TelaCorrigirGuardado>().let { escrever(it, "0"); tocar(it, "Confirmar") }
        assertEquals(0L, total())
    }

    // ---------- apagar ----------

    @Test fun `quem so digitou o valor apaga, ve na lista e desfaz`() {
        digitar(200000)
        val t = abrir<TelaApagar>()
        tocar(t, "Apagar o que você digitou")
        val janela = ShadowAlertDialog.getLatestDialog() as AlertDialog
        janela.getButton(AlertDialog.BUTTON_POSITIVE).performClick(); ShadowLooper.idleMainLooper()
        assertNull(total())
        val lista = abrir<TelaLista>()
        assertTrue(textos(lista).any { it.startsWith("Você apagou o que tinha digitado.") })
        tocar(lista, "Desfazer")
        assertEquals(200000L, total())
    }

    @Test fun `o desfazer nao diz que voltou o que nao voltou`() {
        digitar(200000)
        Livro.apagar(app, tudo = true, lugares = false, agora)
        digitar(300000, "2027-03-22")
        val lista = abrir<TelaLista>()
        tocar(lista, "Apagar de vez")
        assertEquals("O saldo, as faturas e o valor do Guardado que você apagou não voltam mais.", shadowOf(ShadowAlertDialog.getLatestDialog() as AlertDialog).message.toString())
        tocar(lista, "Desfazer")
        assertEquals("O que você digitou depois continua valendo.", org.robolectric.shadows.ShadowToast.getTextOfLatestToast())
        assertEquals(300000L, total())
    }

    @Test fun `apagar avisa o que acontece com o Guardado`() {
        comConta()
        val t = abrir<TelaApagar>()
        fun mensagem(b: String): String { tocar(t, b); return shadowOf(ShadowAlertDialog.getLatestDialog() as AlertDialog).message.toString() }
        assertTrue("volta ao valor que você digitou" in mensagem("Apagar 3 gastos do extrato"))
        assertTrue("O valor do Guardado também sai." in mensagem("Apagar tudo"))
    }

    // ---------- letra grande ----------

    @Test @Config(sdk = [34], qualifiers = "w320dp-h640dp-xhdpi", fontScale = 2f)
    fun `com letra grande nada sai cortado`() {
        digitar(200000)
        extrato("2027-03-01", "2027-03-20", guardou("2027-03-08", 30000), viagem("2027-03-16", 8000), guardou("2027-03-12", 12345678))
        for ((t, nome) in listOf(abrir<TelaGuardado>() to "46-guardado-letra-grande", abrir<TelaCorrigirGuardado>() to "47-corrigir-letra-grande", abrir<TelaGastos>() to "48-inicio-letra-grande")) {
            foto(t, nome)
            for (v in vistas(raiz(t)).filterIsInstance<TextView>().filter { it.text.isNotEmpty() && it.layout != null }) {
                val l = v.layout
                assertTrue("${v.text} em $nome", (0 until l.lineCount).none { l.getEllipsisCount(it) > 0 })
                assertTrue("${v.text} passa da altura em $nome", l.height <= v.height - v.compoundPaddingTop - v.compoundPaddingBottom + 1)
            }
        }
    }
}
