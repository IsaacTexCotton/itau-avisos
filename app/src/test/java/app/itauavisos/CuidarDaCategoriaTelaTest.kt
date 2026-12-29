package app.itauavisos

import android.app.Activity
import android.app.AlertDialog
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.work.testing.WorkManagerTestInitHelper
import app.itauavisos.core.Alcance
import app.itauavisos.core.Aviso
import app.itauavisos.core.BuscaGastos
import app.itauavisos.core.Categorias
import app.itauavisos.core.Gasto
import app.itauavisos.core.Extrato
import app.itauavisos.core.GastoCategoria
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
import org.robolectric.shadows.ShadowToast
import java.io.File
import java.time.LocalDate

/** Mudar o nome, juntar, apagar e dar nome a uma categoria dele, a partir de Onde foi. Tudo inventado. As fotos vão para build/fotos-gastos, de 89 em diante. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xhdpi")
class CuidarDaCategoriaTelaTest {
    private lateinit var app: Application
    private val barra get() = app.getSystemService(NotificationManager::class.java)
    private val agora = GastosInventados.geradoEm + 60_000
    private var n = 0

    @Before fun antes() {
        app = RuntimeEnvironment.getApplication()
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        Caderno.recomecar()
        Livro.recomecar()
        ShadowAlertDialog.reset()
        ShadowToast.reset()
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
        app.getSharedPreferences("configuracao", android.content.Context.MODE_PRIVATE).edit().clear().commit()
    }
    private fun configurar() = app.getSharedPreferences("configuracao", android.content.Context.MODE_PRIVATE).edit()
        .putString("endereco", "https://script.google.com/macros/s/" + "A".repeat(30) + "/exec").putString("chave_cifrada", "x").commit()

    private fun chega(titulo: String, texto: String): Gasto {
        n++
        val id = "%016x%048x".format(n, n)
        val ms = agora - 60_000L * (50 - n)
        Caderno.guardar(app, Aviso(id, "com.itau", ms, ms, titulo, texto))
        Perguntas.perguntar(app, Livro.acompanhar(app, agora), agora)
        return Livro.ler(app).gasto(id)!!
    }
    private fun compra(valor: String = "77,00", loja: String = "LOJA EXEMPLO") = chega("Compra aprovada", "Compra de R$ $valor aprovada no cartão final #a1b2, em $loja.")
    private fun pix(valor: String = "90,00", nome: String = "Beltrana Exemplo") = chega("Feito. Pix enviado", "Você enviou R$ $valor para $nome.")
    private fun recebido(valor: String = "40,00") = chega("Pix recebido", "Você recebeu R$ $valor de Beltrana Exemplo.")
    private fun Gasto.agora() = Livro.ler(app).gasto(id)!!
    /** Criada antes do mês passado, para já se comparar com ele. */
    private fun cria(nome: String): String = Livro.guarda(app).mudar { it.criarPropria(nome, agora - 90 * 86_400_000L) }!!
    private fun Gasto.vaiPara(categoria: String, reembolsoDe: String = "") = also { g -> Livro.guarda(app).mudar { it.corrigir(g.id, categoria, reembolsoDe, Alcance.SO_ESTE) }!! }
    private fun tudoChegou() = Livro.guarda(app).mudar { it.marcarEnviadas(it.paraEnviar(500)) }
    private fun caderno() = Livro.ler(app).paraTexto()
    private fun proprias() = Livro.ler(app).proprias.map { it.nome }
    private fun totais() = Livro.ler(app).totais(0)
    private fun script(vararg c: GastoCategoria) = TelaGastos.guarda(app).gravar(GastosInventados.completo().copy(porCategoria = c.toList() + GastosInventados.categoria("Mercado", 443, 590, 443, 443)))
    private fun cards(): Activity = Robolectric.buildActivity(TelaGastos::class.java, TelaGastos.paraOrganizar(app)).setup().get().also { ShadowLooper.idleMainLooper() }

    private val mudar = "Mudar o nome"
    private val juntar = "Juntar com outra ou apagar"
    private val asOutrasOito = Categorias.SAIDA - Categorias.OUTROS

    // ---------- a janela dos gastos dela ----------

    @Test fun `a janela da sua mostra os gastos, e embaixo mudar o nome e juntar ou apagar`() {
        val ela = cria("Meu hobby"); pix().vaiPara(ela)
        script(GastosInventados.categoria(ela, 90, 60, 90, 60))
        val t = cards()
        abrir(t, "Meu hobby")
        assertEquals(listOf("R$ 90,00"), opcoes().map { it.substringBefore(" · ") })
        assertEquals(listOf(mudar, juntar), acoes())
        fotoDaJanela("89-cuidar-da-sua", t)
        val v = todas(janela().window!!.decorView)
        assertTrue("os gastos vêm antes", alto(janela().listView) < alto(naJanela(mudar)))
        assertTrue(listOf(mudar, juntar).all { a -> v.any { (it as? TextView)?.text?.toString() == a && it.height >= Pecas.TOQUE_DP * t.resources.displayMetrics.density } })
    }

    @Test fun `as nove nao mudam de nome nem se apagam`() {
        script()
        val t = cards()
        abrir(t, "Mercado")
        assertEquals(emptyList<String>(), acoes())
    }

    // ---------- mudar o nome ----------

    @Test fun `mudar o nome troca em todas as telas, e nada vai ao script`() {
        val ela = cria("Meu hobby"); val g = pix().vaiPara(ela); recebido("30,00").vaiPara(Categorias.REEMBOLSO, ela)
        Livro.guarda(app).mudar { it.guardarFatura(null, "Cartão Azul", "2027-03-30", 35900, false, ela, agora) }
        tudoChegou()
        recebido("25,00")
        script(GastosInventados.categoria(ela, 380, 60, 380, 60))
        val t = cards()
        abrir(t, "Meu hobby"); tocar(mudar)
        assertEquals("vem com o nome de agora", "Meu hobby", campo().text.toString())
        digitar("Presentes"); fotoDaJanela("90-cuidar-mudar-nome", t); apertar(AlertDialog.BUTTON_POSITIVE)
        assertEquals("O nome agora é Presentes.", ShadowToast.getTextOfLatestToast())
        assertEquals("o código é o mesmo", ela, Livro.ler(app).proprias.single { it.nome == "Presentes" }.codigo)
        assertEquals(ela, g.agora().categoria)
        assertFalse("nada espera para ir ao script", Livro.temParaEnviar(app))
        assertEquals("R$ 380,00", valorDaLinha(t, "Presentes"))
        tocarNaTela(t, "Entrou R$ 25,00"); tocarNaTela(t, "Reembolso")
        val telas = mapOf(
            "gastos" to t, "lista" to Robolectric.buildActivity(TelaLista::class.java).setup().get(),
            "digitar fatura" to Robolectric.buildActivity(TelaDigitarFatura::class.java, TelaDigitarFatura.nova(app)).setup().get(),
        )
        ShadowLooper.idleMainLooper()
        telas.forEach { (nome, a) -> tudo(a).let { x -> assertTrue("$nome: $x", x.any { "Presentes" in it } && x.none { "Meu hobby" in it }) } }
        assertEquals("Presentes", palpites(pix("90,00")).first())
    }

    @Test fun `o nome que nao serve diz por que, e o parecido so avisa`() {
        val ela = cria("Meu hobby"); cria("Presentes")
        script(GastosInventados.categoria(ela, 90, 0, 90, 0))
        abrir(cards(), "Meu hobby"); tocar(mudar)
        fun guarda() = janela().getButton(AlertDialog.BUTTON_POSITIVE).isEnabled
        assertTrue("o nome dela mesma não é repetido", guarda()); assertEquals("", recado())
        digitar("presentes"); assertFalse(guarda()); assertEquals("Já existe uma categoria com esse nome.", recado())
        digitar("Divisão"); assertFalse(guarda()); assertEquals("O app já usa esse nome.", recado())
        digitar(" "); assertFalse(guarda()); assertEquals("", recado())
        digitar("Presente"); assertTrue(guarda()); assertEquals("Parecido com Presentes, que já existe.", recado())
        digitar("a".repeat(40)); assertEquals(24, campo().text.length)
        apertar(AlertDialog.BUTTON_NEGATIVE)
        assertEquals(listOf("Meu hobby", "Presentes"), proprias())
    }

    // ---------- juntar ou apagar ----------

    /** Dois Pix nela, um na outra dele: R$ 160,00 e R$ 50,00. */
    private fun comDois(): Pair<String, String> {
        val ela = cria("Meu hobby"); val presentes = cria("Presentes")
        pix("70,00").vaiPara(ela); pix("90,00").vaiPara(ela); pix("50,00", "Fulano Exemplo").vaiPara(presentes)
        tudoChegou()
        script(GastosInventados.categoria(ela, 160, 0, 160, 0), GastosInventados.categoria(presentes, 50, 0, 50, 0))
        return ela to presentes
    }

    @Test fun `apagar para Outros diz quantos sao, confirma e nao muda o total do mes`() {
        val (ela, presentes) = comDois(); val antes = totais()
        val t = cards()
        abrir(t, "Meu hobby"); tocar(juntar)
        assertTrue(textosDaJanela().toString(), textosDaJanela().containsAll(listOf("Apagar Meu hobby?", "São 2 gastos, R$ 160,00. Para onde eles vão?")))
        assertEquals(listOf("Outros", "Presentes", "Outra categoria"), opcoes())
        fotoDaJanela("91-cuidar-apagar", t)
        escolher("Outros")
        assertEquals("ainda não apagou", listOf("Meu hobby", "Presentes"), proprias())
        assertTrue(textosDaJanela().toString(), textosDaJanela().containsAll(listOf("Apagar Meu hobby?", "Os 2 gastos, R$ 160,00, vão para Outros. Não dá para desfazer.")))
        fotoDaJanela("92-cuidar-confirmar", t)
        apertar(AlertDialog.BUTTON_POSITIVE)
        assertEquals("Meu hobby saiu. 2 gastos foram para Outros.", ShadowToast.getTextOfLatestToast())
        assertEquals(mapOf(Categorias.OUTROS to 160_00L, presentes to 50_00L), totais().filterValues { it != 0L })
        assertEquals(antes.values.sum(), totais().values.sum())
        assertEquals(listOf("Presentes"), proprias()); assertEquals(Categorias.OUTROS, Livro.ler(app).destinoDe(ela))
        assertFalse("a linha dela saiu", "Meu hobby" in textos(t)); assertEquals("R$ 160,00", valorDaLinha(t, "Outros"))
        assertEquals("os dois vão de novo ao script", 2, Livro.ler(app).paraEnviar(500).size)
    }

    @Test fun `juntar com outra sua soma as duas numa linha`() {
        val (_, presentes) = comDois(); val antes = totais()
        val t = cards()
        abrir(t, "Meu hobby"); tocar(juntar); escolher("Presentes")
        assertTrue("Os 2 gastos, R$ 160,00, vão para Presentes. Não dá para desfazer." in textosDaJanela())
        apertar(AlertDialog.BUTTON_POSITIVE)
        assertEquals(mapOf(presentes to 210_00L), totais().filterValues { it != 0L })
        assertEquals(antes.values.sum(), totais().values.sum())
        assertEquals("R$ 210,00", valorDaLinha(t, "Presentes")); assertFalse("Meu hobby" in textos(t))
    }

    @Test fun `Outra categoria abre as oito que faltam`() {
        val (_, presentes) = comDois(); val antes = totais()
        val t = cards()
        abrir(t, "Meu hobby"); tocar(juntar); escolher("Outra categoria")
        assertEquals(asOutrasOito, opcoes())
        escolher("Casa")
        assertTrue("Os 2 gastos, R$ 160,00, vão para Casa. Não dá para desfazer." in textosDaJanela())
        apertar(AlertDialog.BUTTON_POSITIVE)
        assertEquals(mapOf("Casa" to 160_00L, presentes to 50_00L), totais().filterValues { it != 0L })
        assertEquals(antes.values.sum(), totais().values.sum())
        assertEquals("R$ 160,00", valorDaLinha(t, "Casa"))
    }

    @Test fun `cancelar em cada passo nao muda nada`() {
        comDois()
        val t = cards(); val antes = caderno()
        val passos = listOf<() -> Unit>({ tocar(mudar); digitar("Outro nome") }, { tocar(juntar) }, { tocar(juntar); escolher("Outra categoria") }, { tocar(juntar); escolher("Outros") }, { tocar(juntar); escolher("Outra categoria"); escolher("Casa") })
        passos.forEachIndexed { i, passo ->
            abrir(t, "Meu hobby"); passo()
            assertEquals("passo $i", "Cancelar", janela().getButton(AlertDialog.BUTTON_NEGATIVE).text.toString())
            apertar(AlertDialog.BUTTON_NEGATIVE)
            assertFalse(janela().isShowing)
            assertEquals("passo $i", antes, caderno())
        }
        abrir(t, "Meu hobby"); assertEquals(listOf(mudar, juntar), acoes()); apertar(AlertDialog.BUTTON_NEGATIVE)
        assertEquals(antes, caderno()); assertNull(ShadowToast.getTextOfLatestToast())
    }

    @Test fun `a sem gasto nenhum so confirma`() {
        val ela = cria("Meu hobby"); cria("Presentes")
        // A linha existe pelo que o script contou, e nenhum gasto dela está no celular.
        script(GastosInventados.categoria(ela, 20, 0, 20, 0))
        abrir(cards(), "Meu hobby"); tocar(juntar)
        assertTrue(textosDaJanela().toString(), textosDaJanela().containsAll(listOf("Apagar Meu hobby?", "Nenhum gasto está nela. Não dá para desfazer.")))
        apertar(AlertDialog.BUTTON_POSITIVE)
        assertEquals(listOf("Presentes"), proprias()); assertEquals("Meu hobby saiu.", ShadowToast.getTextOfLatestToast())
        assertFalse(Livro.temParaEnviar(app))
    }

    @Test fun `com o extrato apagado ainda na copia, a pergunta conta o que pode voltar`() {
        val ela = cria("Meu hobby"); cria("Presentes")
        Livro.guarda(app).mudar { l ->
            val p = PlanoExtrato.montar(Extrato(listOf(LinhaExtrato("2027-03-10", "COMPRA CARTAO", "LOJA EXEMPLO", -5000), LinhaExtrato("2027-03-11", "COMPRA CARTAO", "BAR EXEMPLO", -4000)), emptyMap(), 0), l, agora)
            l.importar(p.itens, p.itens.map { it.gasto.id }.toSet(), agora)
            l.todos.forEach { g -> l.escolher(g.id, ela) }
        }
        tudoChegou(); Livro.apagar(app, tudo = false, lugares = false, agoraMs = agora)
        script(GastosInventados.categoria(ela, 90, 0, 90, 0))
        abrir(cards(), "Meu hobby"); tocar(juntar)
        assertTrue(textosDaJanela().toString(), "São 2 gastos, R$ 90,00. Para onde eles vão?" in textosDaJanela())
        escolher("Presentes"); apertar(AlertDialog.BUTTON_POSITIVE)
        Livro.desfazerApagar(app, agora + 60_000)
        assertEquals(listOf("Presentes", "Presentes"), Livro.ler(app).run { todos.map { nomeDa(it.categoria) } })
    }

    @Test fun `depois de juntar, o Desfazer de Organizar nao separa o estorno da compra`() {
        val ela = cria("Meu hobby"); val c = compra("77,00"); val e = chega("Compra estornada", "Estorno de R$ 77,00 no cartão final #a1b2, em LOJA EXEMPLO.")
        val t = cards()
        tocarNaTela(t, "R$ 77,00"); tocarNaTela(t, "Outros"); tocarNaTela(t, "Meu hobby")
        c.vaiPara("Casa"); Livro.guarda(app).mudar { it.tirarPropria(ela, "Casa") }
        t.onWindowFocusChanged(true)
        vistas(t).filterIsInstance<Button>().first { it.text.toString() == "Desfazer" }.performClick(); ShadowLooper.idleMainLooper()
        assertEquals(listOf("Casa", "Casa"), listOf(c, e).map { it.agora().categoria }); assertEquals(0L, totais()["Casa"])
        assertFalse(textos(t).toString(), "Desfeito." in textos(t))
    }

    @Test fun `uma categoria sem gasto nenhum nao tira Outros da frase do que mais subiu`() {
        script(GastosInventados.categoria("Outros", 700, 100, 700, 100), GastosInventados.categoria("Lazer", 150, 100, 150, 100))
        val certa = "Outros foi o que mais subiu: R$ 600,00 a mais que em fevereiro."
        val nova = Livro.guarda(app).mudar { it.criarPropria("Teste", agora) }!!
        assertTrue(cards().let { textos(it) }.toString(), certa in textos(cards()))
        pix().vaiPara(nova)
        assertFalse("com gasto, parte pode ter saído de Outros", certa in textos(cards()))
    }

    @Test fun `juntar manda a troca ao script na hora`() {
        configurar()
        val ela = cria("Meu hobby"); cria("Presentes"); pix().vaiPara(ela); tudoChegou()
        TelaGastos.buscador = { BuscaGastos.Resultado.Novo(GastosInventados.completo().copy(porCategoria = listOf(GastosInventados.categoria(ela, 90, 0, 90, 0)))) }
        val t = cards(); abrir(t, "Meu hobby"); tocar(juntar); escolher("Presentes")
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        apertar(AlertDialog.BUTTON_POSITIVE)
        assertEquals(1, listOf("envio", "escolhas").sumOf { androidx.work.WorkManager.getInstance(app).getWorkInfosForUniqueWork(it).get().size })
    }

    @Test fun `com um gasto so, as frases ficam no singular`() {
        val ela = cria("Meu hobby"); pix().vaiPara(ela)
        script(GastosInventados.categoria(ela, 90, 0, 90, 0))
        abrir(cards(), "Meu hobby"); tocar(juntar)
        assertTrue(textosDaJanela().toString(), "É 1 gasto, R$ 90,00. Para onde ele vai?" in textosDaJanela())
        assertEquals("sem outra dele, só Outros e as oito", listOf("Outros", "Outra categoria"), opcoes())
        escolher("Outros")
        assertTrue(textosDaJanela().toString(), "O gasto, R$ 90,00, vai para Outros. Não dá para desfazer." in textosDaJanela())
        apertar(AlertDialog.BUTTON_POSITIVE)
        assertEquals("Meu hobby saiu. 1 gasto foi para Outros.", ShadowToast.getTextOfLatestToast())
    }

    // ---------- celular novo ----------

    @Test fun `a sem nome oferece dar um, e depois so mudar`() {
        cria("Presentes")
        script(GastosInventados.categoria("cat-zzzzzz", 20, 0, 20, 0))
        val t = cards()
        abrir(t, "Sua categoria")
        assertEquals(listOf("Dar um nome"), acoes())
        assertTrue(textosDaJanela().toString(), "É uma categoria sua, mas o nome dela não está neste celular. Dar um nome não mexe em nenhum número." in textosDaJanela())
        fotoDaJanela("93-cuidar-sem-nome", t)
        tocar("Dar um nome")
        assertEquals("", campo().text.toString()); digitar("Meu hobby"); apertar(AlertDialog.BUTTON_POSITIVE)
        assertEquals("R$ 20,00", valorDaLinha(t, "Meu hobby")); assertFalse("Sua categoria" in textos(t))
        assertFalse(Livro.temParaEnviar(app))
        abrir(t, "Meu hobby")
        assertEquals("os gastos velhos dela não estão no celular", listOf(mudar), acoes())
    }

    @Test fun `com 20 suas, a sem nome explica em vez de abrir o campo`() {
        repeat(20) { cria("Categoria inventada ${it + 1}") }
        script(GastosInventados.categoria("cat-zzzzzz", 20, 0, 20, 0))
        abrir(cards(), "Sua categoria")
        val aberta = janela()
        tocar("Dar um nome")
        assertEquals("Você já tem 20 categorias suas.", ShadowToast.getTextOfLatestToast())
        assertEquals("sem a janela do nome", aberta, janela())
    }

    // ---------- o que estava aberto quando ela saiu ----------

    @Test fun `o botao da notificacao que ficou na barra leva para onde ela foi`() {
        val (_, presentes) = comDois(); val g = pix("33,00")
        assertEquals("Meu hobby", palpites(g).first())
        abrir(cards(), "Meu hobby"); tocar(juntar); escolher("Presentes"); apertar(AlertDialog.BUTTON_POSITIVE)
        RespostaPergunta().onReceive(app, shadowOf(pergunta(g).actions[0].actionIntent).savedIntent)
        ShadowLooper.idleMainLooper(); Perguntas.esperarFila()
        assertEquals(presentes, g.agora().categoria)
        assertEquals("Foi para Presentes. Para trocar, toque aqui.", pergunta(g).extras.getCharSequence(Notification.EXTRA_TEXT).toString())
    }

    @Test fun `a fatura que ele estava digitando conta para onde ela foi`() {
        val (ela, presentes) = comDois()
        val f = Robolectric.buildActivity(TelaDigitarFatura::class.java, TelaDigitarFatura.nova(app)).setup().get().also { ShadowLooper.idleMainLooper() }
        botao(f, "Compras").performClick(); ShadowLooper.idleMainLooper(); escolher("Meu hobby")
        Livro.guarda(app).mudar { it.tirarPropria(ela, presentes) }
        f.findViewById<EditText>(R.id.campo_cartao).setText("Cartão Azul"); f.findViewById<EditText>(R.id.campo_total).setText("359")
        f.escolherVencimento(LocalDate.parse("2027-03-30"))
        assertEquals("a tela já mostra o destino", "Presentes", botao(f, "Presentes").text.toString())
        Livro.guarda(app).mudar { it.tirarPropria(presentes, Categorias.OUTROS) }
        botao(f, "Guardar").performClick(); ShadowLooper.idleMainLooper()
        assertEquals(Categorias.OUTROS, Livro.ler(app).faturas().single().fatura.categoria)
    }

    // ---------- muitos gastos e letra grande ----------

    @Test fun `com muitos gastos a lista rola e os dois botoes continuam a vista`() {
        val ela = cria("Meu hobby"); repeat(30) { pix("1$it,00", "Beltrana Exemplo $it").vaiPara(ela) }
        script(GastosInventados.categoria(ela, 700, 0, 700, 0))
        val t = cards()
        abrir(t, "Meu hobby"); fotoDaJanela("94-cuidar-muitos", t)
        tudoAVista(t)
    }

    @Test @Config(sdk = [34], qualifiers = "w320dp-h640dp-xhdpi", fontScale = 2f)
    fun `num celular pequeno com a maior letra cabem a lista e os dois botoes`() {
        val ela = cria("Presente de aniversário"); repeat(6) { pix("8$it,00").vaiPara(ela) }
        script(GastosInventados.categoria(ela, 480, 0, 480, 0))
        val t = cards()
        abrir(t, "Presente de aniversário"); fotoDaJanela("95-cuidar-letra-maxima", t)
        tudoAVista(t)
        tocar(juntar); fotoDaJanela("96-cuidar-apagar-letra-maxima", t)
        assertTrue("dá para escolher", janela().listView.height >= Pecas.TOQUE_DP * t.resources.displayMetrics.density)
    }

    private fun tudoAVista(t: Activity) {
        val v = janela().window!!.decorView; val toque = Pecas.TOQUE_DP * t.resources.displayMetrics.density
        assertTrue("a lista tem lugar: ${janela().listView.height}", janela().listView.height >= toque)
        listOf(naJanela(mudar), naJanela(juntar), janela().getButton(AlertDialog.BUTTON_NEGATIVE)).forEach { b ->
            assertTrue("$b: ${b.height}", b.height >= toque * 0.99f || b is Button); assertTrue("dentro da janela", alto(b) - alto(v) + b.height <= v.height)
        }
        assertTrue("um embaixo do outro", alto(janela().listView) + janela().listView.height <= alto(naJanela(mudar)) && alto(naJanela(mudar)) + naJanela(mudar).height <= alto(naJanela(juntar)))
    }

    // ---------- ajuda ----------

    private fun janela() = ShadowAlertDialog.getLatestDialog() as AlertDialog
    private fun opcoes() = janela().listView.adapter.let { a -> (0 until a.count).map { a.getItem(it).toString() } }
    private fun escolher(nome: String) { val i = opcoes().indexOf(nome); assertTrue("$nome em ${opcoes()}", i >= 0); shadowOf(janela()).clickOnItem(i); ShadowLooper.idleMainLooper() }
    private fun apertar(b: Int) { janela().getButton(b).performClick(); ShadowLooper.idleMainLooper() }
    private fun textosDaJanela() = todas(janela().window!!.decorView).filterIsInstance<TextView>().map { it.text.toString() }
    private fun naJanela(texto: String): TextView = todas(janela().window!!.decorView).filterIsInstance<TextView>().firstOrNull { it.text.toString() == texto } ?: error("Sem $texto em ${textosDaJanela()}")
    /** O que se toca na janela fora da lista e dos botões dela. */
    private fun acoes() = todas(janela().window!!.decorView).filterIsInstance<TextView>().filter { it.hasOnClickListeners() && it !is Button }.map { it.text.toString() }
    private fun tocar(acao: String) { val de = janela(); naJanela(acao).performClick(); ShadowLooper.idleMainLooper(); assertFalse("a de antes fechou", de.isShowing) }
    private fun campo() = todas(janela().window!!.decorView).filterIsInstance<EditText>().single()
    private fun digitar(nome: String) { campo().setText(nome); ShadowLooper.idleMainLooper() }
    private fun recado() = (campo().parent as ViewGroup).let { (it.getChildAt(it.indexOfChild(campo()) + 1) as TextView).text.toString() }

    /** A linha de "Onde foi": o que se toca, com o nome dentro. */
    private fun linha(a: Activity, nome: String): View =
        vistas(a).filterIsInstance<TextView>().filter { it.text.toString() == nome }.mapNotNull { v -> generateSequence(v.parent as? View) { it.parent as? View }.firstOrNull { it.hasOnClickListeners() } }
            .lastOrNull() ?: error("Sem a linha: $nome em ${textos(a)}")
    private fun valorDaLinha(a: Activity, nome: String) = todas(linha(a, nome)).filterIsInstance<TextView>().map { it.text.toString() }.first { it.startsWith("R$") }
    private fun abrir(a: Activity, nome: String) { linha(a, nome).performClick(); ShadowLooper.idleMainLooper() }

    private fun pergunta(g: Gasto): Notification = shadowOf(barra).getNotification(g.id, Perguntas.ID_PERGUNTA)
    private fun palpites(g: Gasto) = pergunta(g).actions.map { it.title.toString() }

    private fun exato(px: Int) = View.MeasureSpec.makeMeasureSpec(px, View.MeasureSpec.EXACTLY)
    private fun medir(a: Activity) = a.resources.displayMetrics.let { m -> a.window.decorView.run { measure(exato(m.widthPixels), exato(m.heightPixels)); layout(0, 0, measuredWidth, measuredHeight) } }
    private fun medirJanela() {
        val m = app.resources.displayMetrics
        janela().window!!.decorView.run { measure(exato(m.widthPixels * 9 / 10), View.MeasureSpec.makeMeasureSpec(m.heightPixels * 9 / 10, View.MeasureSpec.AT_MOST)); layout(0, 0, measuredWidth, measuredHeight) }
        ShadowLooper.idleMainLooper()
    }
    /** A tela atrás, escurecida, e a janela no meio, como no celular. */
    private fun fotoDaJanela(nome: String, a: Activity) {
        medir(a); medirJanela(); medirJanela()
        val m = a.resources.displayMetrics
        val b = Bitmap.createBitmap(m.widthPixels, m.heightPixels, Bitmap.Config.ARGB_8888); val c = Canvas(b)
        a.window.decorView.draw(c); c.drawColor(0x99000000.toInt())
        val v = janela().window!!.decorView
        v.jumpDrawablesToCurrentState()
        c.translate((m.widthPixels - v.width) / 2f, (m.heightPixels - v.height) / 2f); v.draw(c)
        File("build/fotos-gastos").apply { mkdirs() }.resolve("$nome.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    private fun alto(v: View) = IntArray(2).also { v.getLocationOnScreen(it) }[1]

    private fun todas(v: View): List<View> = listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { todas(v.getChildAt(it)) } else emptyList()
    private fun vistas(a: Activity) = todas(a.window.decorView)
    private fun textos(a: Activity) = vistas(a).filterIsInstance<TextView>().filter { it.isShown }.map { it.text.toString() }
    private fun tudo(a: Activity) = vistas(a).flatMap { v -> listOfNotNull((v as? TextView)?.text, v.contentDescription).map { it.toString() } }
    private fun tocarNaTela(a: Activity, comeco: String) { vistas(a).first { it.contentDescription?.startsWith(comeco) == true }.performClick(); ShadowLooper.idleMainLooper() }
    private fun botao(a: Activity, texto: String): Button = vistas(a).filterIsInstance<Button>().firstOrNull { it.text.toString() == texto } ?: error("Sem o botão: $texto")
}
