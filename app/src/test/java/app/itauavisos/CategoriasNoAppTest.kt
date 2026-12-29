package app.itauavisos

import android.app.Activity
import android.app.AlertDialog
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import androidx.work.testing.WorkManagerTestInitHelper
import app.itauavisos.core.Alcance
import app.itauavisos.core.Aviso
import app.itauavisos.core.BuscaGastos
import app.itauavisos.core.Categorias
import app.itauavisos.core.Extrato
import app.itauavisos.core.Gasto
import app.itauavisos.core.GastoCategoria
import app.itauavisos.core.GastoDia
import app.itauavisos.core.Gastos
import app.itauavisos.core.Horas
import app.itauavisos.core.LinhaExtrato
import app.itauavisos.core.MesGasto
import app.itauavisos.core.Origem
import app.itauavisos.core.PlanoExtrato
import app.itauavisos.core.ResumoAviso
import java.time.LocalDate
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
import org.robolectric.shadows.ShadowAlertDialog
import org.robolectric.shadows.ShadowLooper

/** As categorias escolhidas só no app: cards, lista, pergunta na barra e lembrete. Nomes e valores inventados. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xhdpi")
class CategoriasNoAppTest {
    private lateinit var app: Application
    private val barra get() = app.getSystemService(NotificationManager::class.java)
    private val agora = Horas.paraMs("2026-12-22T21:00:00-03:00")
    private var n = 0

    @Before fun antes() {
        app = RuntimeEnvironment.getApplication()
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        Caderno.recomecar()
        Livro.recomecar()
        shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        TelaGastos.agora = { agora }
        Livro.guarda(app).mudar { it.comecarEm(agora - 10 * 86_400_000L) }
    }

    @After fun depois() { TelaGastos.agora = { System.currentTimeMillis() } }

    private fun chega(titulo: String, texto: String, ms: Long = agora - 60_000L * (50 - n)): Gasto {
        n++
        val id = "%064x".format(n)
        Caderno.guardar(app, Aviso(id, "com.itau", ms, ms, titulo, texto))
        val novos = Livro.acompanhar(app, agora)
        Perguntas.perguntar(app, novos, agora)
        return Livro.ler(app).gasto(id)!!
    }
    private fun compra(loja: String, valor: String = "32,50", ms: Long = agora - 60_000L * (50 - n)) =
        chega("Compra aprovada", "Compra de R$ $valor aprovada no cartão final #a1b2, em $loja.", ms)
    private fun pix(nome: String, valor: String = "80,00") = chega("Feito. Pix enviado", "Você enviou R$ $valor para $nome.")
    private fun recebido(nome: String, valor: String = "2.900,00") = chega("Pix recebido", "Você recebeu R$ $valor de $nome.")
    private fun Gasto.agora() = Livro.ler(app).gasto(id)!!

    private fun cards(id: String? = null): TelaGastos {
        val i = Intent(app, TelaGastos::class.java)
        if (id != null) i.putExtra(Perguntas.ID_GASTO, id)
        return Robolectric.buildActivity(TelaGastos::class.java, i).setup().get().also { ShadowLooper.idleMainLooper() }
    }

    // ---------- cards ----------

    @Test fun `tocar no card e depois na categoria guarda, e Desfazer volta`() {
        val g = compra("PADARIA EXEMPLO")
        val tela = cards()
        assertTrue("1 para organizar" in textos(tela))
        tocar(tela, "R$ 32,50, Padaria Exemplo")
        assertTrue(vista(tela, "R$ 32,50").isSelected)
        tocar(tela, "Mercado")
        assertEquals("Mercado" to Origem.VOCE, g.agora().let { it.categoria to it.origem })
        assertTrue(textos(tela).toString(), "R$ 32,50 foi para Mercado. Da próxima vez, este lugar entra sozinho." in textos(tela))
        assertTrue("Tudo organizado" in textos(tela))
        botao(tela, "Desfazer").performClick()
        assertEquals("", g.agora().categoria)
        assertTrue(Livro.ler(app).lugares.isEmpty())
        assertFalse(botao(tela, "Desfazer").isEnabled)
    }

    @Test @Config(sdk = [34], qualifiers = "w320dp-h640dp-xhdpi", fontScale = 1.5f)
    fun `com letra grande o Desfazer vai embaixo da frase, inteiro`() {
        compra("LOJA A"); compra("LOJA B", "10,00")
        val tela = cards()
        tocar(tela, "R$ 32,50"); tocar(tela, "Mercado"); medir(tela)
        val desfazer = botao(tela, "Desfazer")
        val frase = (desfazer.parent as android.view.ViewGroup).getChildAt(0)
        assertTrue(desfazer.top >= frase.bottom)
        assertTrue(desfazer.width > 0 && desfazer.lineCount == 1 && desfazer.height >= 48 * raizDp)
    }

    @Test fun `o Desfazer aparece na mesma linha da frase que conta o que mudou, abaixo dos cards`() {
        compra("LOJA A"); compra("LOJA B", "10,00")
        val tela = cards()
        val desfazer = botao(tela, "Desfazer")
        assertEquals(View.GONE, desfazer.visibility)
        tocar(tela, "R$ 32,50"); tocar(tela, "Mercado")
        assertEquals(View.VISIBLE, desfazer.visibility)
        val linha = desfazer.parent as android.view.ViewGroup
        assertTrue((linha.getChildAt(0) as android.widget.TextView).text.startsWith("R$ 32,50 foi para Mercado."))
        assertTrue("abaixo dos cards", centro(desfazer).second > centro(vista(tela, "R$ 10,00")).second)
        assertTrue("acima das categorias", centro(desfazer).second < centro(vista(tela, "Mercado")).second)
    }

    @Test fun `arrastar o card ate a categoria faz a mesma coisa`() {
        val g = compra("PADARIA EXEMPLO")
        val tela = cards()
        val alvo = vista(tela, "Restaurante")
        arrastar(vista(tela, "R$ 32,50"), alvo)
        assertEquals("Restaurante", g.agora().categoria)
    }

    @Test fun `soltar fora de uma categoria devolve o card para o lugar`() {
        val g = compra("PADARIA EXEMPLO")
        val tela = cards()
        val card = vista(tela, "R$ 32,50")
        arrastar(card, card)
        assertEquals("", g.agora().categoria)
        assertTrue(textos(tela).any { it.startsWith("Voltou para o lugar") })
        assertEquals(0f, vista(tela, "R$ 32,50").translationX)
    }

    @Test fun `um toque que treme um pouco continua sendo toque`() {
        compra("PADARIA EXEMPLO")
        val tela = cards()
        val card = vista(tela, "R$ 32,50")
        val (x, y) = centro(card)
        evento(card, MotionEvent.ACTION_DOWN, x, y); evento(card, MotionEvent.ACTION_MOVE, x + 3, y + 3); evento(card, MotionEvent.ACTION_UP, x + 3, y + 3)
        ShadowLooper.idleMainLooper()
        assertTrue(vista(tela, "R$ 32,50").isSelected)
    }

    @Test fun `aparecem quatro cards por vez e a tela diz quantos faltam`() {
        repeat(6) { compra("LOJA $it") }
        val tela = cards()
        assertEquals(4, vistas(tela).count { it.contentDescription?.startsWith("R$ 32,50, Loja") == true })
        assertTrue(textos(tela).any { it.startsWith("E mais 2 depois destes. Ao todo, faltam R$ ") })
    }

    // ---------- um card por lugar (24/12/2026) ----------

    @Test fun `varias compras do lugar sao um card, que diz antes quantas mudam`() {
        val g = listOf("10,00", "20,00", "30,00").map { compra("PADARIA EXEMPLO", it) }
        val tela = cards()
        assertTrue("1 para organizar" in textos(tela))
        tocar(tela, "R$ 60,00 em 3 compras, Padaria Exemplo")
        assertTrue(textos(tela).toString(), "São 3 compras, R$ 60,00. A categoria vale para as 3 e para as próximas." in textos(tela))
        assertEquals(View.VISIBLE, botao(tela, "Ver as 3").visibility)
        tocar(tela, "Mercado")
        assertTrue(g.all { it.agora().categoria == "Mercado" })
        assertTrue("3 compras foram para Mercado. Da próxima vez, este lugar entra sozinho." in textos(tela))
        assertEquals("o Ver sai e o Desfazer aparece", listOf(View.GONE, View.VISIBLE), listOf(botao(tela, "Ver as 3"), botao(tela, "Desfazer")).map { it.visibility })
        botao(tela, "Desfazer").performClick()
        assertTrue(g.all { it.agora().categoria.isEmpty() })
    }

    @Test fun `arrastar o card do lugar leva todos, e a frase no titulo diz quantos`() {
        val g = listOf("10,00", "20,00").map { pix("Marina Exemplo", it) }
        val tela = cards()
        arrastar(vista(tela, "R$ 30,00 em 2 Pix"), vista(tela, "Lazer"))
        assertTrue(g.all { it.agora().categoria == "Lazer" })
        assertTrue(Livro.ler(app).lugares.isEmpty())
        assertEquals("o próximo Pix pergunta", "", pix("Marina Exemplo", "5,00").agora().categoria)
    }

    @Test fun `ver um por um separa so aquele, e os outros continuam na mao`() {
        val g = listOf("10,00", "20,00", "30,00").map { compra("ATACADO EXEMPLO", it) }
        val tela = cards()
        tocar(tela, "R$ 60,00 em 3"); botao(tela, "Ver as 3").performClick(); ShadowLooper.idleMainLooper()
        escolherNoDialogo("R$ 20,00"); escolherNoDialogo("Casa")
        assertEquals(listOf("", "Casa", ""), g.map { it.agora().categoria })
        assertTrue(Livro.ler(app).lugares.isEmpty())
        assertTrue(textos(tela).toString(), "R$ 20,00 foi para Casa. Os outros continuam juntos." in textos(tela))
        botao(tela, "Desfazer").performClick()
        assertEquals("", g[1].agora().categoria)
        tocar(tela, "R$ 60,00 em 3"); botao(tela, "Ver as 3").performClick(); ShadowLooper.idleMainLooper()
        escolherNoDialogo("R$ 20,00"); escolherNoDialogo("Casa")
        tocar(tela, "R$ 40,00 em 2 compras"); tocar(tela, "Mercado")
        assertEquals(listOf("Mercado", "Casa", "Mercado"), g.map { it.agora().categoria })
    }

    @Test fun `deixar para depois manda para o fim, sem escolher nada`() {
        repeat(5) { compra("LOJA $it", "${90 - it * 10},00") }
        val tela = cards()
        tocar(tela, "Depois")
        assertTrue("Toque primeiro no card." in textos(tela))
        tocar(tela, "R$ 90,00"); tocar(tela, "Depois")
        assertTrue("Foi para o fim da fila. Continua sem categoria." in textos(tela))
        assertEquals(5, Livro.quantosEsperam(app))
        assertTrue("o quinto entrou no lugar dele", vistas(tela).none { it.contentDescription?.startsWith("R$ 90,00") == true } && vistas(tela).any { it.contentDescription?.startsWith("R$ 50,00") == true })
        assertTrue(vistas(cards()).none { it.contentDescription?.startsWith("R$ 90,00") == true })
    }

    @Test fun `pôr um grupo em Ignorar pede confirmacao, com quantidade e soma`() {
        val g = listOf("10,00", "20,00").map { compra("LOJA EXEMPLO", it) }
        val tela = cards()
        tocar(tela, "R$ 30,00 em 2 compras"); tocar(tela, "Ignorar")
        assertTrue(g.all { it.agora().categoria.isEmpty() })
        val d = ShadowAlertDialog.getLatestDialog() as android.app.AlertDialog
        assertEquals("Ignorar as 2?", shadowOf(d).title.toString())
        assertTrue(shadowOf(d).message.toString(), "São 2 compras em Loja Exemplo, R$ 30,00 no total." in shadowOf(d).message)
        d.getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick(); ShadowLooper.idleMainLooper()
        assertTrue(g.all { it.agora().categoria == Categorias.IGNORAR })
    }

    @Test fun `Salario e Reembolso num grupo perguntam qual deles`() {
        val g = listOf("2.900,00", "1.450,00", "30,00").map { recebido("EMPRESA EXEMPLO", it) }
        val tela = cards()
        tocar(tela, "Entrou R$ 4.380,00 em 3 Pix"); tocar(tela, "Salário")
        assertTrue(g.all { it.agora().categoria.isEmpty() })
        escolherNoDialogo("R$ 2.900,00")
        assertEquals(listOf("Salário", "", ""), g.map { it.agora().categoria })
        tocar(tela, "Entrou R$ 1.480,00 em 2 Pix"); tocar(tela, "Reembolso"); escolherNoDialogo("R$ 30,00"); escolherNoDialogo("Casa")
        assertEquals(listOf("Salário", "", Categorias.REEMBOLSO), g.map { it.agora().categoria })
        assertEquals("Casa", g[2].agora().reembolsoDe)
    }

    @Test fun `Outra na notificacao de um Pix nao leva os antigos da mesma pessoa`() {
        val antigos = List(3) { pix("Joao Exemplo", "100,00") }
        val novo = pix("Joao Exemplo", "9,00")
        val c = Robolectric.buildActivity(TelaGastos::class.java, Intent(app, TelaGastos::class.java).putExtra(Perguntas.ID_GASTO, novo.id)).setup()
        ShadowLooper.idleMainLooper()
        assertTrue(vista(c.get(), "R$ 9,00, Joao Exemplo").isSelected)
        c.recreate(); ShadowLooper.idleMainLooper()
        assertTrue("refazer a tela não junta de novo", vista(c.get(), "R$ 9,00, Joao Exemplo").isSelected)
        tocar(c.get(), "Lazer")
        assertEquals("Lazer", novo.agora().categoria)
        assertTrue(antigos.all { it.agora().categoria.isEmpty() })
        assertTrue(vistas(c.get()).any { it.contentDescription?.startsWith("R$ 300,00 em 3 Pix") == true })
    }

    @Test fun `depois de deixar para depois nao aparece um Desfazer de outra coisa`() {
        repeat(3) { compra("LOJA A") }; pix("Nome X"); compra("LOJA B", "5,00")
        val tela = cards()
        tocar(tela, "R$ 97,50 em 3"); tocar(tela, "Mercado")
        assertEquals(View.VISIBLE, botao(tela, "Desfazer").visibility)
        tocar(tela, "R$ 80,00"); tocar(tela, "Depois")
        assertEquals(View.GONE, botao(tela, "Desfazer").visibility)
    }

    @Test fun `o card continua na mao se um dos gastos dele e respondido na barra`() {
        val g = List(3) { pix("Marina Exemplo", "1$it,00") }
        val tela = cards()
        tocar(tela, "R$ 33,00 em 3")
        Livro.guarda(app).mudar { it.escolher(g[2].id, "Casa") }
        tela.onWindowFocusChanged(true); ShadowLooper.idleMainLooper()
        assertTrue(vista(tela, "R$ 21,00 em 2").isSelected)
        tocar(tela, "Lazer")
        assertEquals(listOf("Lazer", "Lazer", "Casa"), g.map { it.agora().categoria })
    }

    @Test @Config(sdk = [34], qualifiers = "w393dp-h852dp-xhdpi", fontScale = 1.3f)
    fun `com letra grande, marcar um card de varios nao empurra as categorias`() {
        repeat(3) { compra("LOJA A", "10,00") }; compra("LOJA B")
        val tela = cards(); medir(tela)
        val antes = (vista(tela, "Mercado").parent.parent as View).top
        tocar(tela, "R$ 30,00 em 3"); medir(tela)
        assertEquals(antes, (vista(tela, "Mercado").parent.parent as View).top)
    }

    @Test fun `o aviso que o extrato ja trazia explica por que nao conta, e deixa dizer que sao dois gastos`() {
        Livro.guarda(app).mudar { l ->
            val p = PlanoExtrato.montar(Extrato(listOf(LinhaExtrato("2026-12-20", "COMPRA DÉBITO", "PADARIA EXEMPLO", -10000L)), emptyMap(), 0), l, agora)
            l.importar(p.itens, p.itens.map { it.gasto.id }.toSet(), agora)
        }
        val r = compra("PADARIA EXEMPLO", "100,00", ms = Horas.paraMs("2026-12-20T09:00:00-03:00"))
        assertEquals(Categorias.IGNORAR, r.categoria)
        val tela = Robolectric.buildActivity(TelaLista::class.java).setup().get()
        vistas(tela).first { it.contentDescription?.contains("Ignorar") == true && it.contentDescription.startsWith("R$ 100,00") }.performClick(); ShadowLooper.idleMainLooper()
        val d = ShadowAlertDialog.getLatestDialog() as android.app.AlertDialog
        assertEquals("O extrato já trouxe este gasto", shadowOf(d).title.toString())
        d.getButton(android.app.AlertDialog.BUTTON_NEGATIVE).performClick(); ShadowLooper.idleMainLooper()
        assertEquals("", r.agora().categoria)
    }

    @Test fun `escolher um card de varios nao muda a altura do bloco`() {
        repeat(3) { compra("LOJA A", "10,00") }; compra("LOJA B")
        val tela = cards()
        val bloco = vista(tela, "Mercado").parent.parent.parent as View
        val antes = bloco.height
        tocar(tela, "R$ 30,00 em 3"); medir(tela)
        assertEquals(antes, bloco.height)
    }

    @Test fun `a resposta da barra vale para um gasto, e conta os que ficaram`() {
        val antigos = List(2) { compra("LOJA A", "10,00", ms = agora - 8 * 3_600_000L) }
        val nova = compra("LOJA A", "9,00")
        Perguntas.responder(app, nova.id, "Mercado")
        assertEquals("Mercado", nova.agora().categoria)
        assertTrue(antigos.all { it.agora().categoria.isEmpty() })
        val depois = shadowOf(barra).getNotification(nova.id, Perguntas.ID_PERGUNTA)
        assertEquals("Foi para Mercado. Há mais 2 deste lugar esperando no app.", depois.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
    }

    @Test fun `este e os proximos conta quantos mudaram junto`() {
        val g = List(3) { compra("LOJA A", "1$it,00") }
        Livro.guarda(app).mudar { it.escolherCard(g.map { x -> x.id }, "Mercado") }
        val tela = Robolectric.buildActivity(TelaLista::class.java).setup().get()
        assertTrue(textos(tela).any { it.startsWith("Mercado · junto com os outros") })
        tocar(tela, "R$ 11,00"); escolherNoDialogo("Casa"); escolherNoDialogo("Este e os próximos")
        assertTrue(g.all { it.agora().categoria == "Casa" })
        assertEquals("Guardado. Mais 2 deste lugar mudaram junto.", org.robolectric.shadows.ShadowToast.getTextOfLatestToast())
    }

    @Test fun `o lembrete da noite ignora o extrato e abre no gasto mais novo`() {
        Livro.guarda(app).mudar { l ->
            val p = PlanoExtrato.montar(Extrato(List(8) { LinhaExtrato("2026-12-1$it", "COMPRA DÉBITO", "LOJA $it", -9000L) }, emptyMap(), 0), l, agora)
            l.importar(p.itens, p.itens.map { it.gasto.id }.toSet(), agora)
        }
        assertFalse(Perguntas.lembrarSeForHora(app, agora))
        val nova = compra("BANCA EXEMPLO", "2,00")
        barra.cancelAll()
        assertTrue(Perguntas.lembrarSeForHora(app, agora))
        assertEquals("Falta 1 sem categoria", titulo(perguntas().single()))
        val i = shadowOf(perguntas().single().contentIntent).savedIntent
        assertEquals(nova.id, i.getStringExtra(Perguntas.ID_GASTO))
        assertTrue(vista(cards(nova.id), "R$ 2,00").isSelected)
        Livro.guarda(app).mudar { it.escolher(nova.id, "Lazer") }
        Perguntas.arrumar(app)
        assertTrue("o extrato que falta não segura o lembrete", perguntas().isEmpty())
    }

    @Test fun `o que a versao anterior errou volta para os cards ao abrir`() {
        Livro.guarda(app).mudar { l ->
            val p = PlanoExtrato.montar(Extrato(listOf(LinhaExtrato("2026-12-15", "PAGTO CARTAO LOJA", "", -20000L)), emptyMap(), 0), l, agora)
            l.importar(p.itens, p.itens.map { it.gasto.id }.toSet(), agora)
        }
        val arq = app.filesDir.resolve("categorias.txt")
        val meu = java.util.Base64.getEncoder().encodeToString(Categorias.E_MEU.toByteArray())
        arq.writeText(arq.readText().lines().filterNot { it.startsWith("regras") }.joinToString("\n") { x ->
            if (!x.startsWith("gasto")) x else x.split('\t').toMutableList().also { it[10] = meu; it[12] = "APP"; it[13] = "true" }.joinToString("\t")
        })
        Livro.recomecar()
        assertEquals(0, Livro.quantosEsperam(app))
        assertTrue(vistas(cards()).any { it.contentDescription?.startsWith("R$ 200,00") == true })
    }

    @Test fun `dinheiro que entrou troca as opcoes, e Reembolso pergunta de que`() {
        val g = recebido("Amigo Exemplo", "40,00")
        compra("LOJA A")
        val tela = cards()
        assertNotNull(vista(tela, "Mercado"))
        tocar(tela, "Entrou R$ 40,00")
        assertTrue(vistas(tela).none { it.contentDescription?.startsWith("Mercado") == true })
        assertNotNull(vista(tela, "Salário"))
        tocar(tela, "Reembolso")
        assertEquals("", g.agora().categoria)
        tocar(tela, "Restaurante")
        assertEquals("Reembolso" to "Restaurante", g.agora().let { it.categoria to it.reembolsoDe })
    }

    @Test fun `Cancelar no Reembolso nao guarda nada`() {
        val g = recebido("Amigo Exemplo", "40,00")
        val tela = cards()
        tocar(tela, "Entrou R$ 40,00"); tocar(tela, "Reembolso"); tocar(tela, "Cancelar")
        assertEquals("", g.agora().categoria)
        assertNotNull(vista(tela, "Salário"))
    }

    // ---------- uma tela só (23/12/2026) ----------

    @Test fun `segurar e soltar no lugar marca o card, sem mexer em nada`() {
        val g = compra("PADARIA EXEMPLO")
        val tela = cards(); medir(tela)
        val card = vista(tela, "R$ 32,50")
        val (x, y) = centro(card)
        evento(card, MotionEvent.ACTION_DOWN, x, y); segurar(); evento(card, MotionEvent.ACTION_UP, x, y)
        assertEquals("", g.agora().categoria)
        assertTrue(vista(tela, "R$ 32,50").isSelected)
        assertEquals(0f, vista(tela, "R$ 32,50").translationY)
        assertTrue("Agora toque na categoria." in textos(tela))
    }

    @Test @Config(sdk = [34], qualifiers = "w393dp-h600dp-xhdpi")
    fun `passar o dedo por cima do card sem segurar rola a tela e nao arrasta`() {
        val g = compra("PADARIA EXEMPLO")
        val tela = cards()
        val rolagem = vistas(tela).filterIsInstance<android.widget.ScrollView>().single()
        rolagem.scrollTo(0, 0)
        val card = vista(tela, "R$ 32,50"); val (x, y) = centro(card)
        val raiz = tela.window.decorView            // o toque entra pela janela, como no celular
        evento(raiz, MotionEvent.ACTION_DOWN, x, y)
        for (i in 1..6) evento(raiz, MotionEvent.ACTION_MOVE, x, y - 40f * i)
        assertTrue("rolou ${rolagem.scrollY}", rolagem.scrollY > 0)
        evento(raiz, MotionEvent.ACTION_UP, x, y - 240f)
        ShadowLooper.idleMainLooper()
        assertEquals(0f, card.translationY)
        assertFalse(card.isSelected)
        assertEquals("", g.agora().categoria)
    }

    // ---------- achados da revisão independente de 23/12/2026 ----------

    private val raizDp get() = app.resources.displayMetrics.density

    @Test fun `com um card so, ou tres, o ultimo aparece do tamanho dos outros`() {
        fun alturas(t: Activity) = vistas(t).filter { it.contentDescription?.startsWith("R$ 32,50") == true }.map { it.height / raizDp }
        compra("LOJA A")
        assertTrue(alturas(cards()).toString(), alturas(cards()).single() >= 96)
        compra("LOJA B"); compra("LOJA C")
        val tres = alturas(cards())
        assertTrue(tres.toString(), tres.size == 3 && tres.all { it >= 96 })
    }

    @Test fun `numeros que chegam com um card marcado nao tiram as categorias do lugar`() {
        configurar()
        try {
            compra("LOJA A")
            TelaGastos.guarda(app).gravar(resumo())
            val fila = ArrayDeque<Runnable>()
            TelaGastos.executar = { fila.add(it) }
            for (resposta in listOf(BuscaGastos.Resultado.SemRede, BuscaGastos.Resultado.Novo(resumo()))) {
                TelaGastos.buscador = { resposta }
                val tela = cards()
                tocar(tela, "R$ 32,50")
                val antes = centro(vista(tela, "Mercado"))
                fila.removeFirst().run(); ShadowLooper.idleMainLooper()
                assertEquals("$resposta", antes, centro(vista(tela, "Mercado")))
            }
        } finally { desconfigurar() }
    }

    @Test fun `o aviso de sem internet nao pisca a cada tentativa`() {
        configurar()
        try {
            TelaGastos.guarda(app).gravar(resumo())
            val tela = cards()
            assertTrue(textos(tela).any { it.startsWith("Sem internet agora") })
            TelaGastos.executar = { }
            vista(tela, "Atualizar").performClick()
            assertTrue(textos(tela).any { it.startsWith("Sem internet agora") } && "Atualizando..." in textos(tela))
        } finally { desconfigurar() }
    }

    @Test fun `ao voltar para a tela, o espaco dos cards que ja foram nao fica`() {
        repeat(4) { compra("LOJA $it") }
        val c = Robolectric.buildActivity(TelaGastos::class.java, TelaGastos.paraOrganizar(app)).setup()
        val tela = c.get(); ShadowLooper.idleMainLooper()
        val bloco = vista(tela, "Mercado").parent.parent.parent as View
        val cheio = bloco.height
        repeat(3) { i -> tocar(tela, "R$ 32,50, Loja $i"); tocar(tela, "Mercado") }
        assertEquals(cheio, bloco.height)
        c.pause().resume(); ShadowLooper.idleMainLooper()
        assertTrue("${bloco.height} de $cheio", bloco.height < cheio - 90 * raizDp)
    }

    @Test fun `toque longo sem dedo, de teclado ou de acessibilidade, nao prende a tela`() {
        compra("LOJA A")
        val tela = cards()
        vista(tela, "R$ 32,50").performLongClick(); ShadowLooper.idleMainLooper()
        tocar(tela, "R$ 32,50"); tocar(tela, "Mercado")
        assertTrue("Tudo organizado" in textos(tela))
    }

    @Test fun `compra parcelada aparece na janela com o valor da parcela, que e o que soma`() {
        val g = chega("Compra aprovada", "Compra de R$ 1.200,00 em 12x no cartão final #a1b2, em LOJA P.")
        Livro.guarda(app).mudar { it.escolher(g.id, "Casa") }
        compra("LOJA A")
        tocar(cards(), "Casa")
        val janela = ShadowAlertDialog.getLatestDialog() as AlertDialog
        assertTrue(janela.listView.adapter.getItem(0).toString().startsWith("R$ 100,00 por mês · Loja P · em 12x"))
    }

    @Test @Config(sdk = [34], qualifiers = "w320dp-h480dp-xhdpi")
    fun `o lembrete que a versao anterior deixou na barra tambem abre nos cards`() {
        repeat(4) { compra("LOJA $it") }
        val i = Intent().setClassName(app, "app.itauavisos.TelaCards")
        val tela = Robolectric.buildActivity(TelaGastos::class.java, i).setup().get(); ShadowLooper.idleMainLooper()
        assertTrue(vistas(tela).filterIsInstance<android.widget.ScrollView>().single().scrollY > 0)
    }

    // ---------- segunda revisão, pelas melhores práticas (23/12/2026) ----------

    @Test @Config(sdk = [34], qualifiers = "w393dp-h700dp-xhdpi")
    fun `segurar e arrastar funciona pela janela, numa tela que rola`() {
        repeat(4) { compra("LOJA $it") }
        val tela = cards()
        val rolagem = vistas(tela).filterIsInstance<android.widget.ScrollView>().single()
        assertTrue("a tela rola", rolagem.canScrollVertically(1))
        val card = vista(tela, "R$ 32,50, Loja 3"); val (x, y) = centro(card)
        val raiz = tela.window.decorView
        evento(raiz, MotionEvent.ACTION_DOWN, x, y); segurar()
        val (ax, ay) = centro(vista(tela, "Casa"))
        for (i in 1..8) evento(raiz, MotionEvent.ACTION_MOVE, x + (ax - x) * i / 8, y + (ay - y) * i / 8)
        evento(raiz, MotionEvent.ACTION_UP, ax, ay); ShadowLooper.idleMainLooper()
        assertEquals(listOf("LOJA 3" to "Casa"), Livro.ler(app).todos.filter { it.categoria.isNotEmpty() }.map { it.quem to it.categoria })
    }

    @Test fun `se o primeiro dedo sai com outro na tela, o card volta`() {
        val g = compra("LOJA A")
        val tela = cards(); medir(tela)
        val card = vista(tela, "R$ 32,50"); val (x, y) = centro(card); val (ax, ay) = centro(vista(tela, "Casa"))
        evento(card, MotionEvent.ACTION_DOWN, x, y); segurar(); evento(card, MotionEvent.ACTION_MOVE, ax, ay)
        val dedos = Array(2) { MotionEvent.PointerProperties().apply { id = it; toolType = MotionEvent.TOOL_TYPE_FINGER } }
        val onde = Array(2) { MotionEvent.PointerCoords().apply { this.x = ax; this.y = ay; pressure = 1f; size = 1f } }
        MotionEvent.obtain(inicioToque, SystemClock.uptimeMillis(), MotionEvent.ACTION_POINTER_UP, 2, dedos, onde, 0, 0, 1f, 1f, 0, 0, 0, 0).let { card.dispatchTouchEvent(it); it.recycle() }
        assertEquals("", g.agora().categoria)
        assertTrue(textos(tela).any { it.startsWith("Voltou para o lugar") })
    }

    @Test fun `sair da tela com um card no ar o devolve, e a tela continua respondendo`() {
        val g = compra("LOJA A")
        val c = Robolectric.buildActivity(TelaGastos::class.java, TelaGastos.paraOrganizar(app)).setup(); ShadowLooper.idleMainLooper()
        val card = vista(c.get(), "R$ 32,50"); val (x, y) = centro(card)
        evento(card, MotionEvent.ACTION_DOWN, x, y); segurar(); evento(card, MotionEvent.ACTION_MOVE, x + 60, y + 60)
        c.pause().resume(); ShadowLooper.idleMainLooper()
        assertEquals("", g.agora().categoria)
        tocar(c.get(), "R$ 32,50"); tocar(c.get(), "Casa")
        assertEquals("Casa", g.agora().categoria)
    }

    @Test fun `dois dedos em dois cards - o que sobe nao pula para o outro dedo`() {
        compra("LOJA A"); compra("LOJA B", "10,00")
        val tela = cards(); medir(tela)
        val a = vista(tela, "R$ 32,50"); val b = vista(tela, "R$ 10,00"); val (x, y) = centro(a); val (bx, by) = centro(b)
        evento(a, MotionEvent.ACTION_DOWN, x, y); evento(b, MotionEvent.ACTION_DOWN, bx, by); evento(b, MotionEvent.ACTION_CANCEL, bx, by)
        segurar()
        evento(a, MotionEvent.ACTION_MOVE, x, y)
        assertEquals(0f, a.translationX)
    }

    @Test @Config(sdk = [34], qualifiers = "w873dp-h393dp-land-xhdpi")
    fun `com o celular deitado, tocar no card traz as categorias para a vista`() {
        repeat(4) { compra("LOJA $it") }
        val tela = cards()
        tocar(tela, "R$ 32,50"); ShadowLooper.idleMainLooper(2, java.util.concurrent.TimeUnit.SECONDS)
        val rolagem = vistas(tela).filterIsInstance<android.widget.ScrollView>().single()
        repeat(60) { rolagem.computeScroll(); ShadowLooper.idleMainLooper(16, java.util.concurrent.TimeUnit.MILLISECONDS) }
        fun naJanela(nome: String) = android.graphics.Rect().let { vista(tela, nome).getGlobalVisibleRect(it) && it.height() >= vista(tela, nome).height }
        assertTrue(naJanela("Mercado") && naJanela("Restaurante") && naJanela("Transporte"))
    }

    @Test fun `girar o celular nao perde o Desfazer, e refazer a tela nao perde o card marcado`() {
        val a = compra("LOJA A"); compra("LOJA B", "10,00")
        val c = Robolectric.buildActivity(TelaGastos::class.java, TelaGastos.paraOrganizar(app)).setup(); ShadowLooper.idleMainLooper()
        val tela = c.get()
        tocar(tela, "R$ 32,50"); tocar(tela, "Casa")
        c.configurationChange(android.content.res.Configuration(tela.resources.configuration).apply { orientation = 2; screenWidthDp = 852; screenHeightDp = 393 })
        assertTrue("a mesma tela", c.get() === tela)
        tocar(tela, "R$ 10,00")
        val outra = Robolectric.buildActivity(TelaGastos::class.java)
        val guardado = android.os.Bundle().also { c.saveInstanceState(it) }
        outra.setup(guardado); ShadowLooper.idleMainLooper()
        assertTrue(vista(outra.get(), "R$ 10,00").isSelected)
        tocar(tela, "R$ 10,00")
        botao(tela, "Desfazer").performClick()
        assertEquals("", a.agora().categoria)
    }

    @Test fun `cada escolha vai na hora, e os graficos nao sao refeitos por causa dela`() {
        configurar()
        try {
            compra("LOJA A"); compra("LOJA B", "10,00"); compra("LOJA C", "11,00")
            TelaGastos.guarda(app).gravar(resumo())
            TelaGastos.buscador = { BuscaGastos.Resultado.Novo(resumo()) }
            val tela = cards()
            fun barra() = vistas(tela).filterIsInstance<BarraDeQuadrados>().first()
            val antes = barra()
            WorkManagerTestInitHelper.initializeTestWorkManager(app)
            tocar(tela, "R$ 32,50"); tocar(tela, "Mercado")
            assertEquals(1, androidx.work.WorkManager.getInstance(app).getWorkInfosForUniqueWork("envio").get().size)
            assertTrue(textos(tela).any { it.startsWith("2 esperam categoria") && "em até 5 minutos. Depois disso, toque em Atualizar." in it })
            assertTrue("a mesma barra", barra() === antes)
        } finally { desconfigurar() }
    }

    @Test fun `dinheiro que entrou nunca e chamado de gasto`() {
        recebido("EMPRESA EXEMPLO")
        val t = textos(cards())
        assertTrue(t.toString(), "1 para organizar" in t && "Segure um card e arraste até o que ele é, ou toque nele e depois na opção." in t)
        Perguntas.lembrarSeForHora(app, agora)
        assertEquals("Falta 1 sem categoria", titulo(perguntas().single()))
    }

    @Test fun `sem copia e sem internet, a tela nao fala em ultima copia`() {
        configurar()
        try {
            val t = textos(cards())
            assertTrue(t.toString(), "Sem internet agora. Toque em Atualizar quando a internet voltar." in t)
        } finally { desconfigurar() }
    }

    @Test fun `a resposta que chega depois de a tela fechar nao faz nada`() {
        configurar()
        try {
            val fila = ArrayDeque<Runnable>()
            TelaGastos.executar = { fila.add(it) }
            val c = Robolectric.buildActivity(TelaGastos::class.java).setup()
            val antes = textos(c.get())
            c.pause().stop().destroy()
            fila.removeFirst().run(); ShadowLooper.idleMainLooper()
            assertEquals(antes, vistas(c.get()).filterIsInstance<TextView>().map { it.text.toString() }.filter { it in antes })
        } finally { desconfigurar() }
    }

    @Test fun `a pergunta da barra nao fecha o extrato que esta por cima`() {
        val g = compra("LOJA A")
        val i = shadowOf(shadowOf(barra).getNotification(g.id, Perguntas.ID_PERGUNTA).contentIntent).savedIntent
        assertEquals(0, i.flags and Intent.FLAG_ACTIVITY_CLEAR_TOP)
        assertTrue(i.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
    }

    private fun configurar() {
        app.getSharedPreferences("configuracao", Context.MODE_PRIVATE).edit()
            .putString("endereco", "https://script.google.com/macros/s/" + "A".repeat(30) + "/exec").putString("chave_cifrada", "x").commit()
        TelaGastos.executar = { it.run() }
        TelaGastos.buscador = { BuscaGastos.Resultado.SemRede }
    }

    private fun desconfigurar() {
        TelaGastos.buscador = null
        TelaGastos.executar = { Thread(it).start() }
        app.getSharedPreferences("configuracao", Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun resumo() = Gastos(
        geradoEmMs = agora, mesAtual = "2026-12", inicioMesAtual = "2026-12-05", diasDecorridos = 1,
        meses = listOf(MesGasto("2026-12", "2026-12-05", 0, 0, 0, 0, 9000, -9000, 0, null)),
        porCategoria = listOf(GastoCategoria("Mercado", listOf(9000), 9000)),
        dias = listOf(GastoDia("2026-12-05", 9000)), aClassificar = 0, semSalarioHaDias = null,
    )

    @Test @Config(sdk = [34], qualifiers = "w320dp-h480dp-xhdpi")
    fun `perto da borda a tela rola com o card na mao, ate o bloco caber`() {
        repeat(4) { compra("LOJA $it") }
        val tela = cards()
        val rolagem = vistas(tela).filterIsInstance<android.widget.ScrollView>().single()
        rolagem.scrollTo(0, 0)
        val embaixo = IntArray(2).also { rolagem.getLocationOnScreen(it) }[1] + rolagem.height
        val card = vista(tela, "R$ 32,50"); val (x, y) = centro(card)
        evento(card, MotionEvent.ACTION_DOWN, x, y); segurar()
        evento(card, MotionEvent.ACTION_MOVE, x, embaixo - 10f)
        ShadowLooper.idleMainLooper(3, java.util.concurrent.TimeUnit.SECONDS)
        val rolou = rolagem.scrollY
        assertTrue("rolou $rolou", rolou > 0)
        val fim = IntArray(2).also { vista(tela, "Ignorar").getLocationOnScreen(it) }[1] + vista(tela, "Ignorar").height
        assertTrue("a última categoria aparece ($fim)", fim <= embaixo)
        evento(card, MotionEvent.ACTION_CANCEL, x, embaixo - 10f)
        assertEquals(0f, vista(tela, "R$ 32,50").translationY)
    }

    @Test fun `depois de escolher, a tela diz que os numeros demoram e ja manda a escolha`() {
        configurar()
        try {
            compra("LOJA A")
            TelaGastos.guarda(app).gravar(resumo())
            val tela = cards()
            val t = textos(tela)
            assertTrue(t.toString(), listOf("R$ 90,00", "1 para organizar", "Onde foi").all { it in t })
            assertTrue(t.toString(), t.any { it.endsWith("Gastei até hoje:") } && "1 espera categoria, no começo desta tela." in t)
            tocar(tela, "R$ 32,50"); tocar(tela, "Mercado")
            assertTrue(textos(tela).any { it == "As categorias que você escolheu estão guardadas e entram nestes números quando o envio voltar." })
            assertEquals(1, androidx.work.WorkManager.getInstance(app).getWorkInfosForUniqueWork("envio").get().size)
        } finally { desconfigurar() }
    }

    @Test fun `os numeros que chegam com um card no ar esperam ele pousar`() {
        configurar()
        try {
            val g = compra("PADARIA EXEMPLO")
            TelaGastos.guarda(app).gravar(resumo())
            val fila = ArrayDeque<Runnable>()
            TelaGastos.executar = { fila.add(it) }
            TelaGastos.buscador = { BuscaGastos.Resultado.Novo(resumo().copy(dias = listOf(GastoDia("2026-12-05", 7700)))) }
            val tela = cards(); medir(tela)
            val card = vista(tela, "R$ 32,50"); val (x, y) = centro(card)
            evento(card, MotionEvent.ACTION_DOWN, x, y); segurar(); evento(card, MotionEvent.ACTION_MOVE, x + 60, y + 60)
            vista(tela, "Atualizar").performClick()
            fila.removeFirst().run()
            tela.onWindowFocusChanged(true)
            assertTrue("nada foi redesenhado", "R$ 90,00" in textos(tela) && vista(tela, "R$ 32,50") === card)
            val (ax, ay) = centro(vista(tela, "Casa"))
            evento(card, MotionEvent.ACTION_MOVE, ax, ay); evento(card, MotionEvent.ACTION_UP, ax, ay)
            assertEquals("Casa", g.agora().categoria)
            assertTrue("R$ 77,00" in textos(tela))
        } finally { desconfigurar() }
    }

    @Test fun `a pergunta da versao anterior, que aponta para a tela dos cards, continua abrindo`() {
        @Suppress("DEPRECATION")
        val apelido = app.packageManager.getActivityInfo(android.content.ComponentName(app, "app.itauavisos.TelaCards"), 0)
        assertEquals(TelaGastos::class.java.name, apelido.targetActivity)
    }

    // ---------- achados da revisão independente de 22/12/2026 ----------

    @Test fun `mudar de card no meio do Reembolso nao transforma o outro em Reembolso`() {
        val r = recebido("Amigo Exemplo", "40,00"); val a = compra("LOJA A"); val b = compra("LOJA B", "10,00")
        val tela = cards()
        tocar(tela, "Entrou R$ 40,00"); tocar(tela, "Reembolso")
        tocar(tela, "R$ 32,50"); tocar(tela, "Mercado")
        assertEquals("Mercado", a.agora().categoria)
        tocar(tela, "Entrou R$ 40,00"); tocar(tela, "Reembolso")
        arrastar(vista(tela, "R$ 10,00"), vista(tela, "Casa"))
        assertEquals("Casa", b.agora().categoria)
        assertEquals("", r.agora().categoria)
    }

    @Test fun `escolher um card nao muda a altura do bloco enquanto sobra outro`() {
        compra("LOJA A"); compra("LOJA B"); compra("LOJA C")
        val tela = cards()
        val bloco = vista(tela, "Mercado").parent.parent.parent as View
        medir(tela)
        val antes = bloco.height
        tocar(tela, "R$ 32,50, Loja A"); tocar(tela, "Mercado"); medir(tela)
        assertEquals(2, vistas(tela).count { it.contentDescription?.startsWith("R$ 32,50, Loja") == true })
        assertEquals("as categorias não fogem do dedo", antes, bloco.height)
    }

    @Test fun `gasto respondido na barra some dos cards quando a gaveta fecha`() {
        val a = compra("LOJA A"); compra("LOJA B")
        val tela = cards()
        Perguntas.responder(app, a.id, "Casa")
        assertTrue("2 para organizar" in textos(tela))
        tela.onWindowFocusChanged(true)
        assertTrue("1 para organizar" in textos(tela))
    }

    @Test fun `Desfazer nao apaga uma correcao feita depois na lista`() {
        val a = compra("LOJA A")
        val tela = cards()
        tocar(tela, "R$ 32,50"); tocar(tela, "Mercado")
        Livro.guarda(app).mudar { it.corrigir(a.id, "Casa", "", Alcance.PROXIMOS) }
        botao(tela, "Desfazer").performClick()
        assertEquals("Casa", a.agora().categoria)
        assertTrue(textos(tela).any { it.startsWith("Não desfiz") })
    }

    @Test fun `celular sem espaco nao derruba as telas nem a notificacao, e a tela explica`() {
        val a = compra("LOJA A")
        val tela = cards()
        val trava = app.filesDir.resolve("categorias.txt.tmp").apply { mkdirs() }     // a gravação falha com IOException
        try {
            tocar(tela, "R$ 32,50"); tocar(tela, "Mercado")
            assertTrue(textos(tela).toString(), Livro.SEM_GRAVAR in textos(tela))
            Perguntas.responderFora(app, a.id, "Casa", null); Perguntas.esperarFila()
            Caderno.guardar(app, Aviso("d".repeat(64), "com.itau", agora, agora, "Feito. Pix enviado", "Você enviou R$ 1,00 para Fulano."))
            Robolectric.buildActivity(TelaVerificacoes::class.java).setup()
        } finally { trava.delete() }
        assertEquals("", a.agora().categoria)
    }

    @Test fun `com leitor de tela o dedo no card nao arrasta, so toca`() {
        val g = compra("PADARIA EXEMPLO")
        shadowOf(app.getSystemService(android.view.accessibility.AccessibilityManager::class.java)).setTouchExplorationEnabled(true)
        val tela = cards()
        arrastar(vista(tela, "R$ 32,50"), vista(tela, "Restaurante"))
        assertEquals("", g.agora().categoria)
        assertTrue("Toque num card e depois na categoria." in textos(tela))
        tocar(tela, "R$ 32,50"); tocar(tela, "Restaurante")
        assertEquals("Restaurante", g.agora().categoria)
    }

    @Test fun `aviso sem saber se entrou ou saiu tem as duas portas`() {
        val g = chega("Movimento", "Crédito na conta de R$ 2.900,00.").copy()
        assertEquals(ResumoAviso.Sinal.NENHUM, g.sinal)
        val tela = cards()
        tocar(tela, "R$ 2.900,00"); tocar(tela, BlocoOrganizar.ENTROU); tocar(tela, BlocoOrganizar.FOI_GASTO); tocar(tela, BlocoOrganizar.ENTROU); tocar(tela, "Salário")
        assertEquals("Salário", g.agora().categoria)
    }

    @Test fun `abrir uma categoria mostra o que entrou nela e deixa devolver`() {
        val g = compra("LOJA A")
        Livro.guarda(app).mudar { it.escolher(g.id, "Compras") }
        compra("LOJA B", "10,00")
        val tela = cards()
        tocar(tela, "Compras")
        val janela = ShadowAlertDialog.getLatestDialog() as AlertDialog
        assertEquals(1, janela.listView.adapter.count)
        assertTrue(todas(janela.window!!.decorView).filterIsInstance<TextView>().any { it.text.startsWith("R$ 32,50 no que chegou por aviso") })
        escolherNoDialogo("R$ 32,50 · Loja A · hoje"); escolherNoDialogo("Voltar para os cards")
        assertEquals("", g.agora().categoria)
        assertTrue("2 para organizar" in textos(tela))
    }

    @Test fun `a tela se desenha em celular estreito e a parte de baixo nao muda de altura`() {
        recebido("Amigo Exemplo", "40,00"); compra("LOJA A")
        val tela = cards()
        val folha = vista(tela, "Mercado").parent.parent as View
        medir(tela)
        val altura = folha.height
        tocar(tela, "Entrou R$ 40,00")
        ShadowLooper.idleMainLooper()
        medir(tela)
        assertEquals(altura, folha.height)
        for (largura in listOf(320, 1080)) medir(tela, largura).draw(android.graphics.Canvas(android.graphics.Bitmap.createBitmap(largura, 1700, android.graphics.Bitmap.Config.ARGB_8888)))
    }

    // ---------- lista ----------

    private fun lista() = Robolectric.buildActivity(TelaLista::class.java).setup().get()
    private fun escolherNoDialogo(texto: String) {
        val d = ShadowAlertDialog.getLatestDialog() as AlertDialog
        val i = (0 until d.listView.adapter.count).first { d.listView.adapter.getItem(it).toString().startsWith(texto) }
        shadowOf(d.listView).performItemClick(i)
        ShadowLooper.idleMainLooper()
    }

    @Test fun `a lista mostra o que o app pos sozinho e corrige este e os proximos`() {
        val a = compra("LOJA A")
        Livro.guarda(app).mudar { it.escolher(a.id, "Mercado") }
        val b = compra("LOJA A", "10,00")
        val tela = lista()
        assertTrue(textos(tela).toString(), "Mercado · posta pelo app" in textos(tela))
        tocar(tela, "R$ 10,00")
        escolherNoDialogo("Casa"); escolherNoDialogo("Este e os próximos")
        assertEquals("Casa" to Origem.VOCE, b.agora().let { it.categoria to it.origem })
        assertEquals("Casa", compra("LOJA A").categoria)
        assertTrue(vistas(tela).filterIsInstance<Button>().any { it.text == "Lugares que o app lembra (1)" })
    }

    @Test fun `perguntar sempre e esquecer o lugar`() {
        val a = compra("LOJA DE TUDO")
        val tela = lista()
        tocar(tela, "R$ 32,50"); escolherNoDialogo("Lazer"); escolherNoDialogo("Este, e perguntar sempre")
        assertEquals("Lazer", a.agora().categoria)
        assertEquals("", compra("LOJA DE TUDO").categoria)
        botao(tela, "Lugares que o app lembra (1)").performClick()
        escolherNoDialogo("Loja de Tudo: pergunta sempre")
        (ShadowAlertDialog.getLatestDialog() as AlertDialog).getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        ShadowLooper.idleMainLooper()
        assertTrue(Livro.ler(app).lugares.isEmpty())
    }

    @Test fun `Salario nao pergunta para quais, e o salario sem aviso entra pela lista`() {
        val g = recebido("EMPRESA EXEMPLO")
        val tela = lista()
        tocar(tela, "+ R$ 2.900,00"); escolherNoDialogo("Salário")
        assertEquals("Salário", g.agora().categoria)
        tela.guardarSalario(290000, LocalDate.of(2026, 12, 5))
        val manual = Livro.ler(app).paraEnviar(50).single { it.manual }
        assertEquals("2026-12-05", Horas.dia(manual.ms))
        assertTrue(manual.id.matches(Regex("[0-9a-f]{64}")))
        assertEquals(listOf("Salário", "Outras entradas", Categorias.IGNORAR), CorrecaoDeGasto.opcoesPara(manual))
    }

    @Test fun `script antigo aparece em destaque na lista`() {
        Livro.guarda(app).mudar { it.anotarErro("formato_invalido") }
        assertTrue(textos(lista()).any { "Publique o script 0.11.0" in it })
        assertNull(explicarErroEscolhas("rede"))
    }

    // ---------- pergunta e lembrete ----------

    private fun perguntas() = shadowOf(barra).allNotifications.filter { it.channelId == Perguntas.CANAL }
    private fun titulo(x: Notification) = x.extras.getCharSequence(Notification.EXTRA_TITLE).toString()

    @Test fun `gasto novo pergunta sem som, com dois palpites e Outra, e nao aparece com o celular bloqueado`() {
        compra("PADARIA EXEMPLO")
        val p = perguntas().single()
        assertEquals("R$ 32,50 · Padaria Exemplo", titulo(p))
        assertEquals(listOf("Mercado", "Restaurante", "Outra"), p.actions.map { it.title.toString() })
        assertEquals(NotificationManager.IMPORTANCE_LOW, barra.getNotificationChannel(Perguntas.CANAL).importance)
        assertNull(barra.getNotificationChannel(Perguntas.CANAL).sound)
        // Só some de verdade com SECRET: PRIVATE dependeria do ajuste do Android.
        assertEquals(Notification.VISIBILITY_SECRET, p.visibility)
    }

    @Test fun `lugar conhecido nao pergunta, e aviso velho so vai para os cards`() {
        val a = compra("LOJA A")
        Livro.guarda(app).mudar { it.escolher(a.id, "Mercado") }
        barra.cancelAll()
        compra("LOJA A")
        compra("LOJA B", ms = agora - 7 * 3_600_000L)
        assertTrue(perguntas().isEmpty())
        assertEquals(1, Livro.quantosEsperam(app))
    }

    @Test fun `tocar no palpite guarda, cada gasto com o seu, e a confirmacao some sozinha`() {
        val a = compra("LOJA A"); val b = compra("LOJA B")
        val doB = shadowOf(barra).getNotification(b.id, Perguntas.ID_PERGUNTA)
        val toque = shadowOf(doB.actions[1].actionIntent).savedIntent
        assertEquals(RespostaPergunta::class.java.name, toque.component?.className)
        RespostaPergunta().onReceive(app, toque)
        ShadowLooper.idleMainLooper(); Perguntas.esperarFila()
        assertEquals("Restaurante", b.agora().categoria)
        assertEquals("", a.agora().categoria)
        val depois = shadowOf(barra).getNotification(b.id, Perguntas.ID_PERGUNTA)
        assertTrue(depois.extras.getCharSequence(Notification.EXTRA_TEXT).toString().startsWith("Foi para Restaurante"))
        assertTrue(depois.timeoutAfter > 0)
        assertNotNull(shadowOf(barra).getNotification(a.id, Perguntas.ID_PERGUNTA))
    }

    @Test fun `Outra abre os cards com aquele gasto marcado`() {
        repeat(5) { compra("LOJA $it") }
        val velho = Livro.ler(app).pendentes.last()
        val p = shadowOf(barra).getNotification(velho.id, Perguntas.ID_PERGUNTA)
        val i = shadowOf(p.actions[2].actionIntent).savedIntent
        assertEquals(TelaGastos::class.java.name, i.component?.className)
        assertTrue(vista(cards(i.getStringExtra(Perguntas.ID_GASTO)), "R$ 32,50, " + velho.resumo).isSelected)
    }

    @Test fun `outra pergunta tocada com a tela aberta troca o card marcado`() {
        val um = compra("LOJA A", "10,00")
        val dois = compra("LOJA B", "20,00")
        val i = { id: String -> Intent(app, TelaGastos::class.java).putExtra(Perguntas.ID_GASTO, id) }
        val c = Robolectric.buildActivity(TelaGastos::class.java, i(um.id)).setup()
        ShadowLooper.idleMainLooper()
        assertTrue(vista(c.get(), "R$ 10,00").isSelected)
        // O Android sempre pausa a tela antes de entregar o novo pedido e depois a retoma.
        c.pause().newIntent(i(dois.id)).resume()
        ShadowLooper.idleMainLooper()
        assertFalse(vista(c.get(), "R$ 10,00").isSelected)
        assertTrue(vista(c.get(), "R$ 20,00").isSelected)
    }

    @Test fun `um lembrete por noite junta as perguntas e nao mostra valor`() {
        compra("LOJA A"); compra("LOJA B")
        assertTrue(Perguntas.lembrarSeForHora(app, agora))
        assertFalse(Perguntas.lembrarSeForHora(app, agora + 900_000))
        val l = perguntas().single()
        assertEquals("Faltam 2 sem categoria", titulo(l))
        Livro.guarda(app).mudar { x -> x.pendentes.forEach { x.escolher(it.id, "Casa") } }
        Perguntas.arrumar(app)
        assertTrue(perguntas().isEmpty())
    }

    @Test fun `na estreia os avisos ja guardados vao para os cards sem encher a barra`() {
        app.filesDir.resolve("categorias.txt").delete()
        Livro.recomecar()
        val ms = Horas.inicioDoDia(agora) + 1000
        Caderno.guardar(app, Aviso("f".repeat(64), "com.itau", ms, ms, "Compra aprovada", "Compra de R$ 5,00 aprovada no cartão final #a1b2, em LOJA Z."))
        assertTrue(Livro.acompanhar(app, agora).isEmpty())
        assertEquals(1, Livro.quantosEsperam(app))
        // Um aviso de antes da estreia não vira card.
        Caderno.guardar(app, Aviso("e".repeat(64), "com.itau", ms - 86_400_000L, ms, "Compra aprovada", "Compra de R$ 5,00 aprovada no cartão final #a1b2, em LOJA Y."))
        Livro.acompanhar(app, agora)
        assertEquals(1, Livro.quantosEsperam(app))
    }

    @Test fun `sem nada para organizar o bloco some, e a Lista continua a um toque`() {
        compra("LOJA A")
        Livro.guarda(app).mudar { x -> x.pendentes.forEach { x.escolher(it.id, "Casa") } }
        val depois = cards()
        assertTrue("sem nada para organizar, o bloco não aparece", vistas(depois).none { it.isShown && it.contentDescription?.startsWith("Mercado") == true })
        assertFalse("Tudo organizado" in textos(depois))
        botao(depois, "Lista de gastos").performClick()
        assertEquals(TelaLista::class.java.name, shadowOf(depois).nextStartedActivity.component?.className)
    }

    // ---------- ajuda ----------

    private fun medir(a: Activity, largura: Int = a.resources.displayMetrics.widthPixels, altura: Int = 1700): View {
        val raiz = a.window.decorView
        raiz.measure(View.MeasureSpec.makeMeasureSpec(largura, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(altura, View.MeasureSpec.EXACTLY))
        raiz.layout(0, 0, largura, altura)
        return raiz
    }

    private fun centro(v: View): Pair<Float, Float> {
        val c = IntArray(2); v.getLocationOnScreen(c)
        return c[0] + v.width / 2f to c[1] + v.height / 2f
    }

    private val inicioToque = SystemClock.uptimeMillis()
    /** Entrega o evento ao card como o Android faz: a posição crua (rawX) é a da tela. */
    private fun evento(v: View, acao: Int, x: Float, y: Float) {
        val e = MotionEvent.obtain(inicioToque, SystemClock.uptimeMillis(), acao, x, y, 0)
        val canto = IntArray(2).also { v.getLocationOnScreen(it) }
        e.offsetLocation(-canto[0].toFloat(), -canto[1].toFloat())
        v.dispatchTouchEvent(e)
        e.recycle()
    }

    /** O tempo do toque longo do Android. */
    private fun segurar() = ShadowLooper.idleMainLooper(android.view.ViewConfiguration.getLongPressTimeout() + 200L, java.util.concurrent.TimeUnit.MILLISECONDS)

    private fun arrastar(card: View, alvo: View) {
        medir(card.context as Activity)
        val (x, y) = centro(card)
        val (ax, ay) = centro(alvo)
        evento(card, MotionEvent.ACTION_DOWN, x, y)
        segurar()
        evento(card, MotionEvent.ACTION_MOVE, x + 60, y + 60)
        ShadowLooper.idleMainLooper()
        medir(card.context as Activity)
        evento(card, MotionEvent.ACTION_MOVE, ax, ay)
        evento(card, MotionEvent.ACTION_UP, ax, ay)
        ShadowLooper.idleMainLooper()
    }

    private fun vistas(a: Activity): List<View> = todas(a.window.decorView)
    private fun todas(raiz: View): List<View> {
        val todas = ArrayList<View>()
        val fila = ArrayDeque<View>(listOf(raiz))
        while (fila.isNotEmpty()) {
            val v = fila.removeFirst()
            todas.add(v)
            if (v is ViewGroup) for (i in 0 until v.childCount) fila.add(v.getChildAt(i))
        }
        return todas
    }

    private fun textos(a: Activity) = vistas(a).filterIsInstance<TextView>().filter { it.isShown }.map { it.text.toString() }
    private fun vista(a: Activity, comeco: String): View =
        vistas(a).firstOrNull { it.contentDescription?.startsWith(comeco) == true } ?: error("Sem a vista: $comeco em ${vistas(a).mapNotNull { it.contentDescription }}")
    private fun tocar(a: Activity, comeco: String) { vista(a, comeco).performClick(); ShadowLooper.idleMainLooper() }
    private fun botao(a: Activity, texto: String): Button =
        vistas(a).filterIsInstance<Button>().firstOrNull { it.text.toString() == texto } ?: error("Sem o botão: $texto")
}
