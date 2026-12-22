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
import app.itauavisos.core.Categorias
import app.itauavisos.core.Gasto
import app.itauavisos.core.Horas
import app.itauavisos.core.Origem
import app.itauavisos.core.ResumoAviso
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
import java.time.LocalDate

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
        TelaCards.agora = { agora }
        Livro.guarda(app).mudar { it.comecarEm(agora - 10 * 86_400_000L) }
    }

    @After fun depois() { TelaCards.agora = { System.currentTimeMillis() } }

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

    private fun cards(id: String? = null): TelaCards {
        val i = Intent(app, TelaCards::class.java)
        if (id != null) i.putExtra(Perguntas.ID_GASTO, id)
        return Robolectric.buildActivity(TelaCards::class.java, i).setup().get().also { ShadowLooper.idleMainLooper() }
    }

    // ---------- cards ----------

    @Test fun `tocar no card e depois na categoria guarda, e Desfazer volta`() {
        val g = compra("PADARIA EXEMPLO")
        val tela = cards()
        assertTrue("1 gasto para organizar" in textos(tela))
        tocar(tela, "R$ 32,50, Compra em PADARIA EXEMPLO")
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
        assertTrue(vista(tela, "R$ 32,50").isSelected)
    }

    @Test fun `aparecem quatro cards por vez e a tela diz quantos faltam`() {
        repeat(6) { compra("LOJA $it") }
        val tela = cards()
        assertEquals(4, vistas(tela).count { it.contentDescription?.startsWith("R$ 32,50, Compra em LOJA") == true })
        assertTrue("E mais 2 depois destes." in textos(tela))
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

    @Test fun `a parte de baixo volta ao tamanho depois de abrir uma categoria cheia`() {
        repeat(25) { compra("LOJA A") }
        Livro.guarda(app).mudar { l -> l.escolher(l.pendentes.first().id, "Compras") }
        val tela = cards()
        val opcoes = vista(tela, "Mercado").parent.parent as View
        val antes = opcoes.height
        tocar(tela, "Compras"); medir(tela)
        assertTrue(opcoes.height > antes)
        botao(tela, "Fechar").performClick(); ShadowLooper.idleMainLooper(); medir(tela)
        assertEquals(antes, opcoes.height)
    }

    @Test fun `gasto respondido na barra some dos cards quando a gaveta fecha`() {
        val a = compra("LOJA A"); compra("LOJA B")
        val tela = cards()
        Perguntas.responder(app, a.id, "Casa")
        assertTrue("2 gastos para organizar" in textos(tela))
        tela.onWindowFocusChanged(true)
        assertTrue("1 gasto para organizar" in textos(tela))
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
            Robolectric.buildActivity(TelaAvisos::class.java).setup()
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
        tocar(tela, "R$ 2.900,00"); tocar(tela, TelaCards.ENTROU); tocar(tela, TelaCards.FOI_GASTO); tocar(tela, TelaCards.ENTROU); tocar(tela, "Salário")
        assertEquals("Salário", g.agora().categoria)
    }

    @Test fun `abrir uma categoria mostra o que entrou nela e deixa devolver`() {
        val g = compra("LOJA A")
        Livro.guarda(app).mudar { it.escolher(g.id, "Compras") }
        val tela = cards()
        tocar(tela, "Compras")
        assertTrue("Compras, neste mês" in textos(tela))
        tocar(tela, "Devolver R$ 32,50")
        assertEquals("", g.agora().categoria)
        assertTrue("1 gasto para organizar" in textos(tela))
    }

    @Test fun `a tela se desenha em celular estreito e a parte de baixo nao muda de altura`() {
        recebido("Amigo Exemplo", "40,00"); compra("LOJA A")
        val tela = cards()
        val folha = vista(tela, "Mercado").parent.parent as View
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
        escolherNoDialogo("LOJA DE TUDO: pergunta sempre")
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
        assertEquals(listOf("Salário", "Outras entradas", Categorias.IGNORAR), TelaLista.opcoesPara(manual))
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
        assertEquals("R$ 32,50 · Compra em PADARIA EXEMPLO", titulo(p))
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
        assertEquals(TelaCards::class.java.name, i.component?.className)
        assertTrue(vista(cards(i.getStringExtra(Perguntas.ID_GASTO)), "R$ 32,50, " + velho.resumo).isSelected)
    }

    @Test fun `um lembrete por noite junta as perguntas e nao mostra valor`() {
        compra("LOJA A"); compra("LOJA B")
        assertTrue(Perguntas.lembrarSeForHora(app, agora))
        assertFalse(Perguntas.lembrarSeForHora(app, agora + 900_000))
        val l = perguntas().single()
        assertEquals("Faltam 2 gastos sem categoria", titulo(l))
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

    @Test fun `a tela principal e a de gastos dizem quantos faltam`() {
        compra("LOJA A")
        val principal = Robolectric.buildActivity(TelaAvisos::class.java).setup().get()
        botao(principal, "Organizar gastos (1)").performClick()
        assertEquals(TelaCards::class.java.name, shadowOf(principal).nextStartedActivity.component?.className)
        val gastos = Robolectric.buildActivity(TelaGastos::class.java).setup().get()
        assertNotNull(botao(gastos, "Organizar gastos (1)"))
        Livro.guarda(app).mudar { x -> x.pendentes.forEach { x.escolher(it.id, "Casa") } }
        val depois = Robolectric.buildActivity(TelaGastos::class.java).setup().get()
        assertTrue(vistas(depois).filterIsInstance<Button>().none { it.text.startsWith("Organizar") })
        botao(depois, "Lista de gastos").performClick()
        assertEquals(TelaLista::class.java.name, shadowOf(depois).nextStartedActivity.component?.className)
    }

    // ---------- ajuda ----------

    private fun medir(a: Activity, largura: Int = a.resources.displayMetrics.widthPixels): View {
        val raiz = a.window.decorView
        raiz.measure(View.MeasureSpec.makeMeasureSpec(largura, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1700, View.MeasureSpec.EXACTLY))
        raiz.layout(0, 0, largura, 1700)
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
        v.dispatchTouchEvent(e)
        e.recycle()
    }

    private fun arrastar(card: View, alvo: View) {
        medir(card.context as Activity)
        val (x, y) = centro(card)
        val (ax, ay) = centro(alvo)
        evento(card, MotionEvent.ACTION_DOWN, x, y)
        evento(card, MotionEvent.ACTION_MOVE, x + 60, y + 60)
        ShadowLooper.idleMainLooper()
        medir(card.context as Activity)
        evento(card, MotionEvent.ACTION_MOVE, ax, ay)
        evento(card, MotionEvent.ACTION_UP, ax, ay)
        ShadowLooper.idleMainLooper()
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

    private fun textos(a: Activity) = vistas(a).filterIsInstance<TextView>().map { it.text.toString() }
    private fun vista(a: Activity, comeco: String): View =
        vistas(a).firstOrNull { it.contentDescription?.startsWith(comeco) == true } ?: error("Sem a vista: $comeco em ${vistas(a).mapNotNull { it.contentDescription }}")
    private fun tocar(a: Activity, comeco: String) { vista(a, comeco).performClick(); ShadowLooper.idleMainLooper() }
    private fun botao(a: Activity, texto: String): Button =
        vistas(a).filterIsInstance<Button>().firstOrNull { it.text.toString() == texto } ?: error("Sem o botão: $texto")
}
