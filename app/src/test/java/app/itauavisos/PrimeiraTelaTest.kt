package app.itauavisos

import android.app.Activity
import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.work.testing.WorkManagerTestInitHelper
import app.itauavisos.core.Aviso
import app.itauavisos.core.BuscaGastos
import app.itauavisos.core.Categorias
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

/**
 * O app abre em Gastos, e o que não é gasto fica em Verificações (pedido do Isaac, 23/12/2026). Prova que o ícone, o widget e a notificação
 * fixa chegam a Gastos, que o nome antigo da entrada continua valendo e que um problema na leitura aparece na primeira tela.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PrimeiraTelaTest {
    private lateinit var app: Application

    @Before fun antes() {
        app = RuntimeEnvironment.getApplication()
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        OuvinteItau.conectado = false
        Caderno.recomecar()
        Livro.recomecar()
        TelaGastos.executar = { it.run() }
        TelaGastos.buscador = { BuscaGastos.Resultado.SemRede }
    }

    @After fun depois() {
        OuvinteItau.conectado = false
        TelaGastos.buscador = null
        TelaGastos.executar = { Thread(it).start() }
        app.getSharedPreferences("configuracao", Context.MODE_PRIVATE).edit().clear().commit()
    }

    /** Com o acesso ligado, o Android conecta a leitura: o vigia, que roda na primeira abertura, precisa encontrá-la conectada. */
    private fun ligarTudo() {
        OuvinteItau.conectado = true
        Settings.Secure.putString(app.contentResolver, "enabled_notification_listeners", ComponentName(app, OuvinteItau::class.java).flattenToString())
        app.getSharedPreferences("configuracao", Context.MODE_PRIVATE).edit()
            .putString("endereco", "https://script.google.com/macros/s/" + "A".repeat(30) + "/exec").putString("chave_cifrada", "x").commit()
    }

    @Test fun `o icone do app abre Gastos pelo nome de sempre`() {
        val pedido = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(app.packageName)
        val entradas = app.packageManager.queryIntentActivities(pedido, 0).map { it.activityInfo }
        // Com outro nome, a atualização tiraria o ícone da tela inicial do celular do Isaac.
        assertEquals(listOf("app.itauavisos.TelaAvisos"), entradas.map { it.name })
        assertEquals(TelaGastos::class.java.name, entradas[0].targetActivity)
        assertTrue(entradas[0].exported)
        assertEquals("Canhoto", entradas[0].loadLabel(app.packageManager).toString())
        assertFalse(app.packageManager.getActivityInfo(ComponentName(app, TelaVerificacoes::class.java), 0).exported)
    }

    @Test fun `a notificacao fixa abre o mesmo que o icone`() {
        val i = shadowOf(IconeFixo.notificacao(app).contentIntent).savedIntent
        assertEquals("app.itauavisos.TelaAvisos", i.component?.className)
        assertEquals(Intent.ACTION_MAIN, i.action)
        assertEquals(setOf(Intent.CATEGORY_LAUNCHER), i.categories)
        assertEquals(TelaGastos::class.java.name, app.packageManager.resolveActivity(i, 0)?.activityInfo?.targetActivity)
    }

    @Test fun `na primeira abertura a tela Gastos diz o que falta, e os dois avisos levam a Verificacoes`() {
        val tela = abrir()
        val avisos = textos(tela).filter { it.text.startsWith("Os gastos novos não estão entrando") || it.text.startsWith("O envio ainda não está configurado") }
        assertEquals(textos(tela).map { it.text }.toString(), 2, avisos.size)
        avisos.forEach { it.performClick(); assertEquals(TelaVerificacoes::class.java.name, aberta(tela)) }
    }

    @Test fun `com tudo ligado nao ha alerta, e o botao do topo e o de baixo abrem Verificacoes`() {
        ligarTudo()
        val tela = abrir()
        assertTrue(textos(tela).none { it.text.endsWith("Toque para resolver.") || it.text.startsWith("Os gastos novos não estão entrando") })
        val caminhos = vistas(tela).filter { it.contentDescription == "Verificações" || (it is Button && it.text == "Verificações") }
        assertEquals(2, caminhos.size)
        caminhos.forEach { it.performClick(); assertEquals(TelaVerificacoes::class.java.name, aberta(tela)) }
    }

    @Test fun `o alerta some quando ele volta de resolver`() {
        ligarTudo()
        Settings.Secure.putString(app.contentResolver, "enabled_notification_listeners", "")
        val c = Robolectric.buildActivity(TelaGastos::class.java).setup()
        assertTrue(textos(c.get()).any { it.text.startsWith("Os gastos novos não estão entrando") })
        ligarTudo()
        c.pause().resume()
        assertTrue(textos(c.get()).none { it.text.startsWith("Os gastos novos não estão entrando") })
    }

    @Test fun `abrir em Gastos liga o icone fixo e o vigia, como a tela antiga fazia`() {
        val tela = abrir()
        assertEquals(ServicoFixo::class.java.name, shadowOf(tela).nextStartedService?.component?.className)
        assertEquals("o vigia da leitura", 1, trabalhos("vigia"))
    }

    @Test fun `com o envio configurado, abrir em Gastos tambem garante o sinal de vida e redesenha o widget`() {
        ligarTudo()
        val gerente = shadowOf(android.appwidget.AppWidgetManager.getInstance(app))
        val id = gerente.createWidget(WidgetAvisos::class.java, R.layout.widget_avisos)
        WidgetTela.esperarFila()
        gerente.getViewFor(id).findViewById<TextView>(R.id.widget_ultimo).text = "velho"
        abrir()
        assertEquals(1, trabalhos("sinal_de_vida"))
        assertEquals("Nenhum aviso guardado ainda", gerente.getViewFor(id).findViewById<TextView>(R.id.widget_ultimo).text.toString())
    }

    @Test fun `voltar pelo icone nao desmarca o card nem abre outra Gastos`() {
        ligarTudo()
        val agora = System.currentTimeMillis()
        Livro.guarda(app).mudar { it.comecarEm(agora - 86_400_000L) }
        Caderno.guardar(app, Aviso("ab".repeat(32), "com.itau", agora - 60_000, agora - 60_000, "Compra aprovada", "Compra de R$ 32,50 aprovada no cartão final #a1b2, em PADARIA EXEMPLO."))
        Livro.acompanhar(app, agora)
        val c = Robolectric.buildActivity(TelaGastos::class.java).setup()
        fun card() = vistas(c.get()).first { it.contentDescription?.startsWith("R$ 32,50") == true }
        card().performClick()
        c.pause().newIntent(TelaGastos.comoOIcone(app)).resume()
        assertTrue("o card continua marcado", card().isSelected)
        // Aberto antes por uma notificação: o Android criaria outra Gastos por cima do extrato que ele conferia.
        val segunda = Robolectric.buildActivity(TelaGastos::class.java, TelaGastos.comoOIcone(app))
        shadowOf(segunda.get()).setIsTaskRoot(false)
        segunda.create()
        assertTrue(segunda.get().isFinishing)
        val primeira = Robolectric.buildActivity(TelaGastos::class.java, TelaGastos.comoOIcone(app))
        shadowOf(primeira.get()).setIsTaskRoot(true)
        assertFalse(primeira.setup().get().isFinishing)
    }

    @Test fun `sair de Verificacoes para copiar a chave nao apaga o endereco digitado, e o erro fica no campo`() {
        val c = Robolectric.buildActivity(TelaVerificacoes::class.java).setup()
        fun campos() = vistas(c.get()).filterIsInstance<EditText>()
        fun salvar() = vistas(c.get()).filterIsInstance<Button>().first { it.text == "Salvar" }.performClick()
        val endereco = "https://script.google.com/macros/s/" + "B".repeat(30) + "/exec"
        assertTrue("a tela abre do começo, sem teclado", campos().none { it.isFocused })
        campos()[0].setText(endereco)
        c.pause().resume()
        assertEquals(endereco, campos()[0].text.toString())
        campos()[0].setText("https://outro-site.example/exec")
        salvar()
        assertEquals("https://outro-site.example/exec", campos()[0].text.toString())
        assertNotNull(campos()[0].error)
        campos()[0].setText(endereco); campos()[1].setText("curta")
        salvar()
        assertNotNull(campos()[1].error)
        assertNull("nada foi guardado pela metade", Configuracao.endereco(app))
        // O nome de cada campo está escrito em cima dele, e ligado a ele para o leitor de tela.
        assertEquals(campos().map { it.id }, textos(c.get()).filter { it.labelFor != View.NO_ID }.map { it.labelFor })
    }

    @Test fun `o voltar da faixa leva a Gastos quando a tela foi aberta por uma notificacao`() {
        val c = Robolectric.buildActivity(TelaDiagnostico::class.java).setup()
        shadowOf(c.get()).setIsTaskRoot(true)
        vistas(c.get()).first { it.contentDescription == "Voltar" }.performClick()
        assertEquals(TelaGastos::class.java.name, aberta(c.get()))
        assertTrue(c.get().isFinishing)
        val dentro = Robolectric.buildActivity(TelaDiagnostico::class.java).setup()
        shadowOf(dentro.get()).setIsTaskRoot(false)
        vistas(dentro.get()).first { it.contentDescription == "Voltar" }.performClick()
        assertNull(shadowOf(dentro.get()).nextStartedActivity)
        assertTrue(dentro.get().isFinishing)
    }

    @Test fun `as cores do XML sao as mesmas do codigo e toda categoria tem desenho`() {
        assertEquals(listOf(Cores.TANGERINA, Cores.TINTA, Cores.TINTA_CLARA, Cores.VINHO),
            listOf(R.color.tangerina, R.color.tinta, R.color.tinta_clara, R.color.vinho).map { app.getColor(it) })
        Categorias.SAIDA.forEach { assertNotNull(it, VisualDaCategoria.de(it)) }
    }

    @Test fun `todo texto se le sobre o fundo dele`() {
        fun luz(c: Int) = android.graphics.Color.luminance(c)
        fun contraste(a: Int, b: Int) = (maxOf(luz(a), luz(b)) + .05f) / (minOf(luz(a), luz(b)) + .05f)
        val branco = android.graphics.Color.WHITE
        val textos = listOf(Cores.TINTA to Cores.TANGERINA, Cores.TINTA to Cores.PESSEGO, Cores.TINTA to Cores.AREIA, Cores.TINTA_CLARA to branco,
            Cores.TINTA_CLARA to Cores.PESSEGO, Cores.TINTA_CLARA to Cores.AREIA, Cores.VINHO to branco, Cores.VERDE to branco) + Cores.TONS.map { (fundo, texto) -> texto to fundo } +
            Categorias.SAIDA.map { Cores.TINTA to VisualDaCategoria.de(it)!!.fundo }
        textos.forEach { (texto, fundo) -> assertTrue("%08x em %08x".format(texto, fundo), contraste(texto, fundo) >= 4.5f) }
        listOf(Cores.TANGERINA_ESCURA, Cores.CINZA).forEach { assertTrue("%08x".format(it), contraste(it, branco) >= 3f) }
    }

    private fun abrir(): Activity = Robolectric.buildActivity(TelaGastos::class.java).setup().get()
    private fun trabalhos(nome: String) = androidx.work.WorkManager.getInstance(app).getWorkInfosForUniqueWork(nome).get().size
    private fun aberta(a: Activity) = shadowOf(a).nextStartedActivity?.component?.className
    private fun textos(a: Activity) = vistas(a).filterIsInstance<TextView>()
    private fun vistas(a: Activity): List<View> {
        fun de(v: View): List<View> = listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { de(v.getChildAt(it)) } else emptyList()
        return de(a.window.decorView)
    }
}
