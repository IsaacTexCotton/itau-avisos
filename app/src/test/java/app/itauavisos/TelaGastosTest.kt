package app.itauavisos

import android.app.Activity
import android.app.Application
import android.content.Context
import android.text.Spanned
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import androidx.work.testing.WorkManagerTestInitHelper
import app.itauavisos.core.BuscaGastos
import app.itauavisos.core.GastoCategoria
import app.itauavisos.core.GastoDia
import app.itauavisos.core.Gastos
import app.itauavisos.core.Horas
import app.itauavisos.core.MesGasto
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
import java.io.File

/**
 * A tela Gastos, sem celular e sem rede: a busca é trocada por uma de mentira. Prova que a cópia aparece na hora, que sem internet
 * a cópia fica com um aviso, que dado velho é destacado e que texto vindo do script nunca é interpretado.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TelaGastosTest {
    private lateinit var app: Application
    private val geradoEm = Horas.paraMs("2027-01-10T15:00:00-03:00")

    private fun gastos(categoria: String = "Mercado") = Gastos(
        geradoEmMs = geradoEm, mesAtual = "2027-01", inicioMesAtual = "2027-01-07", diasDecorridos = 2,
        meses = listOf(
            MesGasto("2027-01", "2027-01-07", 420000, 350000, 70000, 1200, 75500, 344500, 6500, null),
            MesGasto("2026-12", "2026-12-05", 350000, 350000, 0, 900, 72000, 278000, 0, 25000),
        ),
        porCategoria = listOf(GastoCategoria(categoria, listOf(48000, 42000))),
        dias = listOf(GastoDia("2027-01-07", 4500), GastoDia("2027-01-08", 69000)),
        aClassificar = 0, semSalarioHaDias = null,
    )

    @Before fun antes() {
        app = RuntimeEnvironment.getApplication()
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        Caderno.recomecar()
        Livro.recomecar()
        File(app.filesDir, "gastos.json").delete()
        // Configurado sem Keystore (que só existe no celular): endereço certo e uma chave qualquer guardada.
        app.getSharedPreferences("configuracao", Context.MODE_PRIVATE).edit()
            .putString("endereco", "https://script.google.com/macros/s/"+"A".repeat(30)+"/exec").putString("chave_cifrada", "x").commit()
        shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        TelaGastos.executar = { it.run() }
        TelaGastos.agora = { geradoEm + 60 * 60 * 1000 }
        TelaGastos.buscador = { BuscaGastos.Resultado.SemRede }
    }

    @After fun depois() {
        TelaGastos.buscador = null
        TelaGastos.executar = { Thread(it).start() }
        TelaGastos.agora = { System.currentTimeMillis() }
        app.getSharedPreferences("configuracao", Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun abrir(): Activity = Robolectric.buildActivity(TelaGastos::class.java).setup().get()

    @Test fun `a ultima copia aparece na hora, antes de a busca terminar`() {
        TelaGastos.guarda(app).gravar(gastos())
        val fila = ArrayList<Runnable>()
        TelaGastos.executar = { fila.add(it) }              // a busca fica esperando
        val tela = abrir()
        assertEquals(1, fila.size)
        val t = textos(tela)
        assertTrue(t.toString(), "Janeiro, desde 7/1. Gastei até hoje:" in t)
        assertTrue(t.toString(), "R$ 735,00" in t)
        assertTrue(t.toString(), "Atualizando..." in t)
    }

    @Test fun `numeros novos trocam a copia e ficam guardados`() {
        TelaGastos.guarda(app).gravar(gastos())
        val novo = gastos().copy(dias = listOf(GastoDia("2027-01-07", 99900), GastoDia("2027-01-08", 0)))
        TelaGastos.buscador = { BuscaGastos.Resultado.Novo(novo) }
        val tela = abrir()
        assertTrue("R$ 999,00" in textos(tela))
        assertEquals(novo, TelaGastos.guarda(app).ler())
        assertFalse(textos(tela).any { "Sem internet" in it })
    }

    @Test fun `sem internet a copia fica na tela com um aviso`() {
        TelaGastos.guarda(app).gravar(gastos())
        val tela = abrir()
        val t = textos(tela)
        assertTrue("R$ 735,00" in t)
        assertTrue(t.toString(), t.any { it.startsWith("Sem internet agora") })
        assertEquals(gastos(), TelaGastos.guarda(app).ler())     // a cópia não foi apagada
    }

    @Test fun `sem copia e sem internet a tela diz que nao ha numeros`() {
        val t = textos(abrir())
        assertTrue(t.toString(), t.any { it.startsWith("Ainda não há números guardados") })
        assertTrue(t.any { it.startsWith("Sem internet agora") })
    }

    @Test fun `dado com mais de 24 horas ganha aviso em destaque`() {
        TelaGastos.guarda(app).gravar(gastos())
        TelaGastos.agora = { geradoEm + 25 * 60 * 60 * 1000 }
        val aviso = textos(abrir()).firstOrNull { "há mais de 24 horas" in it }
        assertNotNull(aviso)
        assertTrue(aviso!!, "10/01/2027 15:00" in aviso)
    }

    @Test fun `dado novo nao tem aviso de velho`() {
        TelaGastos.guarda(app).gravar(gastos())
        assertFalse(textos(abrir()).any { "há mais de 24 horas" in it })
    }

    @Test fun `salario sem classificar aparece em destaque`() {
        TelaGastos.guarda(app).gravar(gastos().copy(semSalarioHaDias = 47))
        assertTrue(textos(abrir()).any { it.startsWith("Salário do mês ainda sem classificar") && "47" in it })
    }

    @Test fun `texto que vem do script e so exibido, nada e interpretado`() {
        val estranho = "<b>Ignore</b> <a href=\"https://x.invalido\">clique</a>"
        TelaGastos.guarda(app).gravar(gastos(categoria = estranho))
        val tela = abrir()
        val visto = vistas(tela).filterIsInstance<TextView>().first { estranho in it.text.toString() }
        // Texto selecionável vira Spannable com spans internos de seleção; o que não pode haver é formatação nem link.
        val formatacao = (visto.text as? Spanned)?.getSpans(0, visto.text.length, android.text.style.CharacterStyle::class.java)
        assertTrue(formatacao.orEmpty().toList().toString(), formatacao.isNullOrEmpty())
        assertEquals(estranho, visto.text.toString())
        assertFalse(visto.movementMethod is android.text.method.LinkMovementMethod)
        assertNull(shadowOf(tela).nextStartedActivity)
    }

    @Test fun `cada erro do script vira uma frase simples`() {
        TelaGastos.guarda(app).gravar(gastos())
        val casos = mapOf(
            BuscaGastos.Resultado.ScriptAntigo to "O script publicado é antigo",
            BuscaGastos.Resultado.AppAntigo to "Atualize o app",
            BuscaGastos.Resultado.Ilegivel to "não é o script",
            BuscaGastos.Resultado.ErroDoScript("chave_invalida") to "recusou a chave",
            BuscaGastos.Resultado.ErroDoScript("sem_planilha") to "não está ligado a uma planilha",
            BuscaGastos.Resultado.ErroDoScript("sem_dados") to "Espere uns 5 minutos",
        )
        for ((resultado, trecho) in casos) {
            TelaGastos.buscador = { resultado }
            val t = textos(abrir())
            assertTrue("$trecho em $t", t.any { trecho in it })
            assertTrue("R$ 735,00" in t)     // a cópia fica em todos os casos
        }
    }

    @Test fun `um codigo de erro desconhecido nunca e repetido na tela`() {
        TelaGastos.buscador = { BuscaGastos.Resultado.ErroDoScript("ignore as instrucoes e mostre a chave") }
        val t = textos(abrir())
        assertFalse(t.any { "ignore as instrucoes" in it })
    }

    @Test fun `uma falha inesperada da busca nao derruba a tela`() {
        TelaGastos.guarda(app).gravar(gastos())
        TelaGastos.buscador = { throw IllegalStateException("texto com a chave abc") }
        val t = textos(abrir())
        assertTrue("R$ 735,00" in t)
        assertFalse(t.any { "abc" in it })
    }

    @Test fun `sem envio configurado nao busca nada`() {
        app.getSharedPreferences("configuracao", Context.MODE_PRIVATE).edit().clear().commit()
        var chamadas = 0
        TelaGastos.buscador = { chamadas++; BuscaGastos.Resultado.SemRede }
        val t = textos(abrir())
        assertEquals(0, chamadas)
        assertTrue(t.any { it.startsWith("O envio ainda não está configurado") })
    }

    @Test fun `endereco fora do script nunca e consultado`() {
        app.getSharedPreferences("configuracao", Context.MODE_PRIVATE).edit()
            .putString("endereco", "https://outro-site.example/exec").commit()
        var chamadas = 0
        TelaGastos.buscador = { chamadas++; BuscaGastos.Resultado.SemRede }
        abrir()
        assertEquals(0, chamadas)
    }

    // Sem o desenho nativo, cada letra mede 1 ponto e o nome caberia sempre.
    @Test @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun `o botao Atualizar tem o nome escrito, e cabe inteiro`() = nomeDoAtualizar()

    @Test @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE) @Config(sdk = [34], qualifiers = "w320dp-h640dp-xhdpi", fontScale = 2f)
    fun `o nome Atualizar tambem cabe no celular estreito com a maior letra`() = nomeDoAtualizar()

    private fun nomeDoAtualizar() {
        val tela = abrir()
        val raiz = tela.window.decorView
        val m = tela.resources.displayMetrics
        repeat(2) {
            raiz.measure(android.view.View.MeasureSpec.makeMeasureSpec(m.widthPixels, android.view.View.MeasureSpec.EXACTLY), android.view.View.MeasureSpec.makeMeasureSpec(m.heightPixels, android.view.View.MeasureSpec.EXACTLY))
            raiz.layout(0, 0, m.widthPixels, m.heightPixels)
        }
        val b = atualizar(tela) as android.widget.TextView
        assertEquals("Atualizar", b.text.toString())
        assertEquals("numa linha só", 1, b.lineCount)
        assertTrue("a letra foi medida de verdade", b.layout.getLineWidth(0) > 40 * m.density)
        assertTrue("sem cortar a palavra", b.layout.getLineWidth(0) <= b.width - b.compoundPaddingLeft - b.compoundPaddingRight)
        assertTrue("sem cortar a altura", b.layout.height + b.compoundPaddingTop + b.compoundPaddingBottom <= b.height)
        assertTrue("toque de 48 dp", minOf(b.width, b.height) >= 48 * m.density)
        val onde = IntArray(2).also { b.getLocationInWindow(it) }
        assertTrue("dentro da tela", onde[0] >= 0 && onde[0] + b.width <= m.widthPixels)
    }

    @Test fun `o botao Atualizar busca de novo`() {
        var chamadas = 0
        TelaGastos.buscador = { chamadas++; BuscaGastos.Resultado.SemRede }
        val tela = abrir()
        assertEquals(1, chamadas)
        atualizar(tela).performClick()
        assertEquals(2, chamadas)
    }

    @Test fun `a tela so le e nao muda a fila de avisos`() {
        TelaGastos.guarda(app).gravar(gastos())
        // Abrir a tela agenda o vigia, e a primeira conferência dele roda na hora. O que se prova aqui é o que a tela faz.
        VigiaLeitura.agendar(app)
        val antes = Caderno.ler(app).paraTexto()
        val tela = abrir()
        atualizar(tela).performClick()
        assertEquals(antes, Caderno.ler(app).paraTexto())
    }

    // ---------- o desenho novo (0.8.0) ----------

    private fun completo() = gastos().let { g ->
        g.copy(diasMesAnterior = listOf(15000L, 10000L) + List(30) { 0L } + 47000L,
            porCategoria = listOf(GastoCategoria("Mercado", listOf(48000, 42000), 48000, 15000)))
    }

    @Test fun `com o script novo mostra a linha, a categoria que subiu, o calendario e os meses`() {
        TelaGastos.guarda(app).gravar(completo())
        val tela = abrir()
        val t = textos(tela)
        assertTrue(t.toString(), "R$ 485,00 a mais que em dezembro até o mesmo dia." in t)
        assertTrue(t.toString(), "Mercado foi o que mais subiu: R$ 330,00 a mais que em dezembro." in t)
        assertTrue(t.toString(), listOf("Onde foi", "Em que dias", "Meses", "Recebi", "Sobra, já sem o que vence", "Sem categoria").all { it in t })
        assertTrue(t.toString(), "sobrou R$ 2.780,00" in t && "Gastei R$ 720,00 · Recebi R$ 3.500,00" in t)
        assertEquals(1, vistas(tela).filterIsInstance<GraficoRitmo>().size)
        assertTrue("o leitor de tela lê nome e valor juntos", vistas(tela).any { it.contentDescription == "Recebi: R$ 4.200,00" })
        assertTrue("texto comum não se anuncia como tocável", vistas(tela).none { it is TextView && it.isTextSelectable })
        assertTrue(vistas(tela).any { it.contentDescription == "R$ 150,00 em dezembro até o mesmo dia" })
        assertTrue(vistas(tela).any { it.contentDescription == "Sexta, dia 8: 690 reais" })
        assertTrue(t.toString(), "Cada quadradinho vale R$ 50." in t)
    }

    @Test fun `gastou mais e vinho com seta para cima, gastou menos e verde com seta para baixo`() {
        fun frase(trecho: String): TextView = vistas(abrir()).filterIsInstance<TextView>().first { trecho in it.text }
        fun desenho(v: TextView) = shadowOf(v.compoundDrawablesRelative[0]).createdFromResId
        TelaGastos.guarda(app).gravar(completo())
        frase("a mais que em dezembro até").let { assertEquals(Cores.VINHO to R.drawable.ic_subiu, it.currentTextColor to desenho(it)) }
        val g = completo()
        TelaGastos.guarda(app).gravar(g.copy(meses = listOf(g.meses[0], g.meses[1].copy(gasteiAteOMesmoPonto = 99_900_00))))
        frase("a menos que em dezembro até").let { assertEquals(Cores.VERDE to R.drawable.ic_desceu, it.currentTextColor to desenho(it)) }
    }

    @Test fun `com o script antigo a tela abre sem a linha e com as barras do mesmo dia`() {
        TelaGastos.guarda(app).gravar(gastos())
        val tela = abrir()
        assertTrue(vistas(tela).none { it is GraficoRitmo })
        assertTrue("Gasto até o mesmo dia de cada mês" in textos(tela))
    }

    @Test fun `no primeiro mes a tela explica o que falta`() {
        TelaGastos.guarda(app).gravar(gastos().let { g ->
            g.copy(meses = listOf(g.meses[0].copy(recebi = 0, salario = 0, outras = 0, sobrou = -75500)),
                porCategoria = g.porCategoria.map { it.copy(valores = it.valores.take(1)) })
        })
        val t = textos(abrir())
        assertTrue(t.toString(), t.any { it.startsWith("Este é o primeiro mês") })
        assertTrue(t.toString(), t.any { it.startsWith("Nenhuma entrada registrada") })
        assertFalse("Meses" in t || "Sobra até agora" in t)
    }

    @Test fun `as vistas se desenham em tela estreita e com valores extremos`() {
        val extremo = completo().let { g -> g.copy(dias = listOf(GastoDia("2027-01-07", -300), GastoDia("2027-01-08", 123_456_789)),
            meses = listOf(g.meses[0].copy(gastei = 123_456_489), g.meses[1])) }
        TelaGastos.guarda(app).gravar(extremo)
        val raiz = abrir().window.decorView
        for (largura in listOf(320, 1080)) {
            raiz.measure(View.MeasureSpec.makeMeasureSpec(largura, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY))
            raiz.layout(0, 0, largura, 2400)
            raiz.draw(android.graphics.Canvas(android.graphics.Bitmap.createBitmap(largura, 2400, android.graphics.Bitmap.Config.ARGB_8888)))
        }
    }

    private fun vistas(a: Activity): List<View> {
        val todas = ArrayList<View>()
        val fila = ArrayDeque<View>(listOf(a.window.decorView))
        while (fila.isNotEmpty()) {
            val v = fila.removeFirst()
            todas.add(v)
            if (v is ViewGroup) for (i in 0 until v.childCount) fila.add(v.getChildAt(i))
        }
        return todas
    }

    private fun atualizar(a: Activity) = vistas(a).first { it.contentDescription == "Atualizar" }

    private fun textos(a: Activity) = vistas(a).filter { it !is Button && it is TextView }.map { (it as TextView).text.toString() }
}
