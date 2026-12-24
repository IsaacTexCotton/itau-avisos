package app.itauavisos.core

import java.io.File
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Apagar o histórico: só o que veio do extrato ou tudo, com o Desfazer de 7 dias. Tudo inventado. */
class ApagarHistoricoTest {
    private val agora = Horas.paraMs("2026-12-23T20:00:00-03:00")
    private val dia = 86_400_000L
    private var n = 0
    private var livro = LivroCategorias().apply { comecarEm(agora - 40 * dia); relogio = { agora } }
    private val avisos = ArrayList<Aviso>()

    private fun chega(titulo: String, texto: String, ms: Long = agora - dia): Gasto {
        avisos.add(Aviso(Apoio.id(++n), "com.itau", ms, ms, titulo, texto))
        livro.acompanhar(avisos, agora)
        return livro.gasto(Apoio.id(n))!!
    }
    private fun compra(loja: String, valor: String = "10,00", ms: Long = agora - dia, extra: String = "") =
        chega("Compra aprovada", "Compra$extra de R$ $valor aprovada no cartão final #a1b2, em $loja.", ms)
    private fun pix(nome: String, valor: String = "20,00", ms: Long = agora - dia) = chega("Feito. Pix enviado", "Você enviou R$ $valor para $nome.", ms)

    private fun linha(data: String, tipo: String, desc: String, centavos: Long) = LinhaExtrato(data, tipo, desc, centavos)
    private fun importar(vararg l: LinhaExtrato, em: Long = agora, saldos: Map<String, Long> = emptyMap()): PlanoExtrato {
        val p = PlanoExtrato.montar(Extrato(l.toList(), saldos, 0), livro, em)
        livro.importar(p.itens, p.itens.map { it.gasto.id }.toSet(), em)
        return p
    }
    private fun enviarTudo() { while (livro.paraEnviar(50).isNotEmpty()) livro.marcarEnviadas(livro.paraEnviar(50)) }
    /** Como se o Android tivesse matado o app: só o que está no arquivo continua. */
    private fun reabrir() { livro = LivroCategorias.deTexto(livro.paraTexto()).apply { relogio = { agora } } }
    private fun conteudo(l: LivroCategorias = livro) = l.todos.map { it.copy(vez = 0, enviada = true) }.toSet()

    // ---------- só o extrato ----------

    @Test fun `so o extrato tira o que veio do pdf e deixa os avisos e os lugares`() {
        val a = compra("LOJA A"); livro.escolher(a.id, "Mercado")
        importar(linha("2026-12-05", "COMPRA DÉBITO", "PADARIA EXEMPLO", -1000), linha("2026-12-05", "PIX ENVIADO", "MARINA EXEMPLO", -2000))
        livro.escolher(livro.todos.first { it.quem == "PADARIA EXEMPLO" }.id, "Restaurante")
        val r = livro.apagar(tudo = false, agoraMs = agora)
        assertEquals(2, r!!.quantos)
        reabrir()
        assertEquals(listOf(a.id), livro.todos.map { it.id })
        assertEquals("Mercado", livro.gasto(a.id)!!.categoria)
        assertEquals(setOf("LOJA A", "PADARIA EXEMPLO"), livro.lugares.map { it.nome }.toSet())
        assertEquals(0, livro.apagar(tudo = false, agoraMs = agora)?.quantos ?: 0, "não há mais nada do extrato")
    }

    @Test fun `apagar sem nada para apagar nao muda o arquivo`() {
        compra("LOJA A")
        val antes = livro.paraTexto()
        assertNull(livro.apagar(tudo = false, agoraMs = agora))
        assertEquals(antes, livro.paraTexto())
        assertNull(LivroCategorias().apagar(tudo = true, agoraMs = agora))
    }

    @Test fun `a mesma linha pode ser importada de novo depois de apagada, com a categoria que ele tinha escolhido`() {
        val pix = linha("2026-12-05", "PIX ENVIADO", "MARINA EXEMPLO", -2000)
        importar(pix, linha("2026-12-06", "PIX ENVIADO", "JOAO EXEMPLO", -3000))
        livro.escolher(livro.todos.first { "MARINA" in it.quem }.id, "Lazer")
        livro.apagar(tudo = false, agoraMs = agora); enviarTudo(); reabrir()
        val p = PlanoExtrato.montar(Extrato(listOf(pix), emptyMap(), 0), livro, agora + dia)
        assertEquals(SituacaoItem.NOVO, p.itens.single().situacao)
        importar(pix, em = agora + dia)
        assertEquals("Lazer" to Origem.VOCE, livro.todos.single().let { it.categoria to it.origem })
        assertEquals("Lazer", livro.paraEnviar(50).single().categoria)
        assertTrue("\"lancar\"" in ContratoEscolhas.montarPedido("c", livro.paraEnviar(50)))
    }

    @Test fun `aviso que estava ignorado por causa do extrato volta a contar, e o desfazer o ignora de novo`() {
        importar(linha("2026-12-22", "PIX ENVIADO", "MARINA EXEMPLO", -2000))
        val a = pix("Marina Exemplo")
        assertEquals(Categorias.IGNORAR, a.categoria)
        enviarTudo()
        livro.apagar(tudo = false, agoraMs = agora); reabrir()
        assertEquals("", livro.gasto(a.id)!!.categoria)
        assertTrue(livro.paraEnviar(50).any { it.id == a.id && it.categoria.isEmpty() }, "o script precisa voltar a contar o aviso")
        assertEquals(1, livro.desfazerApagar(agora + dia)); reabrir()
        assertEquals(Categorias.IGNORAR, livro.gasto(a.id)!!.categoria)
        assertEquals(2, livro.todos.size)
    }

    // ---------- tudo ----------

    @Test fun `tudo leva avisos, extrato e o salario a mao, e os avisos nao voltam sozinhos`() {
        compra("LOJA A"); pix("Marina Exemplo", ms = agora - 30 * dia)
        livro.lancarSalario("a".repeat(64), 290000, agora - 2 * dia)
        importar(linha("2026-12-05", "COMPRA DÉBITO", "PADARIA EXEMPLO", -1000))
        val r = livro.apagar(tudo = true, avisos = avisos, agoraMs = agora)!!
        assertEquals(4, r.quantos)
        assertTrue(r.temSalario); assertFalse(r.temParcelas)
        reabrir()
        // A lista de avisos do celular é relida toda vez que a tela abre, e o início pode andar para trás com a cópia dos números.
        livro.comecarEm(agora - 50 * dia)
        assertEquals(emptyList(), livro.acompanhar(avisos, agora + 1000))
        assertEquals(emptyList(), livro.todos)
        assertTrue(avisos.all { livro.foiApagado(it.id) })
        val novo = compra("LOJA B", ms = agora + 2000)
        assertFalse(livro.foiApagado(novo.id))
        assertEquals(listOf(novo.id), livro.todos.map { it.id })
    }

    @Test fun `tudo alcanca o aviso que o caderno nunca pegou, porque os totais o contam`() {
        val antigo = Aviso(Apoio.id(900), "com.itau", agora - 5 * dia, agora - 5 * dia, "Feito. Pix enviado", "Você enviou R$ 7,00 para Marina Exemplo.")
        livro = LivroCategorias().apply { comecarEm(agora - dia); relogio = { agora } }
        importar(linha("2026-12-05", "COMPRA DÉBITO", "PADARIA EXEMPLO", -1000))
        livro.acompanhar(listOf(antigo), agora)
        assertNull(livro.gasto(antigo.id))
        assertEquals(2, livro.apagar(tudo = true, avisos = listOf(antigo), agoraMs = agora)!!.quantos)
        assertTrue(livro.paraEnviar(50).any { it.id == antigo.id && it.categoria == Categorias.IGNORAR })
    }

    @Test fun `tudo faz o extrato entrar inteiro depois, mesmo o que ja tinha chegado por aviso`() {
        pix("Marina Exemplo", ms = Horas.paraMs("2026-12-20T10:00:00-03:00"))
        livro.limpar(agora)
        livro.apagar(tudo = true, avisos = avisos, agoraMs = agora); enviarTudo(); reabrir()
        val p = PlanoExtrato.montar(Extrato(listOf(linha("2026-12-20", "PIX ENVIADO", "MARINA EXEMPLO", -2000)), emptyMap(), 0), livro, agora)
        assertEquals(SituacaoItem.NOVO, p.itens.single().situacao)
        assertTrue(p.itens.single().marcado)
    }

    @Test fun `esquecer os lugares e so se ele pedir, e volta no desfazer`() {
        livro.escolher(compra("LOJA A").id, "Mercado")
        livro.apagar(tudo = true, lugares = true, avisos = avisos, agoraMs = agora); reabrir()
        assertEquals(emptyList(), livro.lugares)
        livro.escolher(compra("LOJA B", ms = agora + 1000).id, "Casa")
        livro.desfazerApagar(agora + dia)
        assertEquals(setOf("LOJA A", "LOJA B"), livro.lugares.map { it.nome }.toSet())
    }

    @Test fun `diz quando ha parcelas, que tambem saem dos totais`() {
        chega("Compra aprovada", "Compra parcelada em 3x de R$ 10,00 no cartão final #a1b2, em LOJA A.")
        assertTrue(livro.apagar(tudo = true, avisos = avisos, agoraMs = agora)!!.temParcelas)
    }

    // ---------- o que vai ao script ----------

    /** Sem o valor, o script guardaria por 2 dias a ordem de uma linha que ainda não está na planilha, e a fila dele encheria. */
    @Test fun `o script recebe Ignorar, com a data e o valor so no que nao teve aviso, e nunca o nome`() {
        val a = compra("LOJA A")
        importar(linha("2026-12-05", "COMPRA DÉBITO", "PADARIA EXEMPLO", -1000), linha("2026-12-05", "RESGATE", "COFRINHOS", 5000))
        enviarTudo()
        val doPdf = livro.todos.first { "PADARIA" in it.quem }
        livro.apagar(tudo = true, avisos = avisos, agoraMs = agora); reabrir()
        val vao = livro.paraEnviar(50)
        assertEquals(setOf(a.id, doPdf.id), vao.map { it.id }.toSet(), "o cofrinho nunca foi ao script")
        assertTrue(vao.all { it.categoria == Categorias.IGNORAR && it.vez > doPdf.vez })
        fun pedido(id: String) = ContratoEscolhas.montarPedido("c", vao.filter { it.id == id })
        assertFalse("lancar" in pedido(a.id), pedido(a.id))
        assertTrue("\"centavos\":1000,\"hora\":\"2026-12-05T12:00:00-03:00\",\"descricao\":\"Compra no débito\",\"origem\":\"extrato\"" in pedido(doPdf.id), pedido(doPdf.id))
        assertFalse("PADARIA" in pedido(doPdf.id))
        assertTrue(livro.escolhaACaminho(agora + dia))
        livro.marcarEnviadas(vao); reabrir()
        assertEquals(emptyList(), livro.paraEnviar(50))
        assertFalse(livro.escolhaACaminho(agora + dia))
    }

    @Test fun `o salario a mao apagado vai como foi, sem origem de extrato`() {
        livro.lancarSalario("a".repeat(64), 290000, agora - 2 * dia); enviarTudo()
        livro.apagar(tudo = true, agoraMs = agora); reabrir()
        val pedido = ContratoEscolhas.montarPedido("c", livro.paraEnviar(50))
        assertTrue("\"centavos\":290000" in pedido && LivroCategorias.SALARIO_NO_APP in pedido && "\"origem\"" !in pedido, pedido)
    }

    @Test fun `sem internet a ordem continua guardada, mesmo depois dos 7 dias`() {
        compra("LOJA A")
        livro.apagar(tudo = true, avisos = avisos, agoraMs = agora)
        val guarda = LivroNaMemoria(livro)
        assertEquals(EntregadorEscolhas.Resultado.TENTAR_DEPOIS, EntregadorEscolhas({ throw IOException() }).enviar(guarda, "c"))
        livro.limpar(agora + 8 * dia); reabrir()
        assertNull(livro.podeDesfazer(agora + 8 * dia))
        val vai = livro.paraEnviar(50).single()
        assertEquals(avisos.single().id to Categorias.IGNORAR, vai.id to vai.categoria)
        assertFalse("LOJA A" in de64(livro.paraTexto()), "vencido o prazo, o nome não fica na cópia")
        livro.marcarEnviadas(listOf(vai)); livro.limpar(agora + 8 * dia)
        assertFalse("apagamento" in livro.paraTexto())
    }

    private fun de64(t: String) = t.split('\t', '\n').joinToString(" ") { p -> runCatching { String(java.util.Base64.getDecoder().decode(p)) }.getOrDefault("") }

    // ---------- desfazer ----------

    @Test fun `desfazer devolve tudo como estava, manda de novo e deixa o que chegou depois`() {
        val a = compra("LOJA A"); livro.escolher(a.id, "Mercado")
        pix("Marina Exemplo"); livro.lancarSalario("a".repeat(64), 290000, agora - 2 * dia)
        importar(linha("2026-12-05", "PIX ENVIADO", "JOAO EXEMPLO", -1000), linha("2026-12-05", "RESGATE", "COFRINHOS", 5000))
        enviarTudo()
        val antes = conteudo()
        livro.apagar(tudo = true, avisos = avisos, agoraMs = agora); enviarTudo(); reabrir()
        val novo = compra("LOJA B", ms = agora + 1000)
        assertEquals(agora + 7 * dia, livro.podeDesfazer(agora + 6 * dia)!!.ateMs)
        assertEquals(5, livro.podeDesfazer(agora)!!.quantos)
        assertEquals(5, livro.desfazerApagar(agora + 6 * dia)); reabrir()
        assertEquals(antes + novo.copy(vez = 0, enviada = true), conteudo())
        assertNull(livro.podeDesfazer(agora))
        val vao = livro.paraEnviar(50)
        assertEquals(4, vao.size, "o cofrinho não vai, e o novo ainda não tem escolha")
        assertTrue("\"lancar\"" in ContratoEscolhas.montarPedido("c", vao))
        assertFalse(livro.foiApagado(a.id))
        // As marcas do extrato também voltam: importar o mesmo arquivo não duplica.
        val p = PlanoExtrato.montar(Extrato(listOf(linha("2026-12-05", "PIX ENVIADO", "JOAO EXEMPLO", -1000)), emptyMap(), 0), livro, agora)
        assertEquals(SituacaoItem.JA_ENTROU, p.itens.single().situacao)
    }

    @Test fun `apagar, desfazer e apagar de novo`() {
        compra("LOJA A"); enviarTudo()
        repeat(2) {
            assertEquals(1, livro.apagar(tudo = true, avisos = avisos, agoraMs = agora)!!.quantos); enviarTudo(); reabrir()
            assertEquals(1, livro.desfazerApagar(agora)); enviarTudo(); reabrir()
        }
        assertEquals(1, livro.todos.size)
        assertEquals(1, livro.apagar(tudo = true, avisos = avisos, agoraMs = agora)!!.quantos)
        assertEquals(Categorias.IGNORAR, livro.paraEnviar(50).single().categoria)
    }

    @Test fun `duas vezes seguidas se desfazem da ultima para a primeira`() {
        compra("LOJA A")
        importar(linha("2026-12-05", "COMPRA DÉBITO", "PADARIA EXEMPLO", -1000))
        val antes = conteudo()
        livro.apagar(tudo = false, agoraMs = agora)
        livro.apagar(tudo = true, avisos = avisos, agoraMs = agora + 1000); reabrir()
        assertEquals(1, livro.desfazerApagar(agora + 2000)); reabrir()
        assertEquals(listOf("LOJA A"), livro.todos.map { it.quem })
        assertEquals(1, livro.desfazerApagar(agora + 2000)); reabrir()
        assertEquals(antes, conteudo())
        assertEquals(0, livro.desfazerApagar(agora + 2000))
    }

    @Test fun `depois de 7 dias nao da mais, e os avisos continuam sem voltar`() {
        compra("LOJA A")
        livro.apagar(tudo = true, avisos = avisos, agoraMs = agora); enviarTudo()
        assertNotNull(livro.podeDesfazer(agora + 7 * dia - 1))
        assertNull(livro.podeDesfazer(agora + 7 * dia))
        assertEquals(0, livro.desfazerApagar(agora + 7 * dia))
        livro.limpar(agora + 7 * dia); reabrir()
        assertEquals(emptyList(), livro.acompanhar(avisos, agora + 7 * dia))
        assertEquals(setOf(avisos.single().id.take(32)), livro.apagadosDeVez())
        livro.limpar(agora + 62 * dia)
        assertEquals(emptySet(), livro.apagadosDeVez())
    }

    @Test fun `apagar de vez agora tira a copia na hora`() {
        compra("LOJA SECRETA")
        livro.apagar(tudo = true, avisos = avisos, agoraMs = agora)
        livro.apagarDeVez(); reabrir()
        assertNull(livro.podeDesfazer(agora))
        assertFalse("SECRETA" in de64(livro.paraTexto()))
        assertEquals(1, livro.paraEnviar(50).size, "o script ainda precisa saber")
        assertEquals(emptyList(), livro.acompanhar(avisos, agora))
    }

    @Test fun `importar outro extrato encerra o desfazer, para nada contar em dobro`() {
        importar(linha("2026-12-05", "COMPRA DÉBITO", "PADARIA EXEMPLO", -3457))
        enviarTudo()
        livro.apagar(tudo = false, agoraMs = agora)
        importar(linha("2026-12-05", "COMPRA DÉBITO", "PADARIA EXEMPLO", -123457), em = agora + 1000); reabrir()
        assertNull(livro.podeDesfazer(agora + 1000))
        assertEquals(0, livro.desfazerApagar(agora + 1000))
        assertEquals(listOf(123457L), livro.todos.map { it.centavos })
        assertEquals(setOf("", Categorias.IGNORAR), livro.paraEnviar(50).map { it.categoria }.toSet())
    }

    @Test fun `a linha importada de novo nao e apagada por uma ordem antiga`() {
        val l = linha("2026-12-05", "PIX ENVIADO", "MARINA EXEMPLO", -2000)
        importar(l); enviarTudo()
        livro.apagar(tudo = false, agoraMs = agora)          // sem internet: a ordem não saiu
        importar(l, em = agora + 1000); reabrir()
        assertEquals("", livro.paraEnviar(50).single().categoria)
        assertEquals(1, livro.todos.size)
    }

    // ---------- achados da revisão do código (24/12/2026) ----------

    @Test fun `o aviso lido atrasado, depois de apagar o extrato, nao conta junto com a linha que o desfazer devolve`() {
        importar(linha("2026-12-22", "PIX ENVIADO", "MARINA EXEMPLO", -2000)); enviarTudo()
        livro.apagar(tudo = false, agoraMs = agora); reabrir()
        val a = pix("Marina Exemplo")
        assertEquals("", a.categoria, "enquanto o extrato está apagado, o aviso é o gasto")
        reabrir(); livro.desfazerApagar(agora); reabrir()
        assertEquals(Categorias.IGNORAR, livro.gasto(a.id)!!.categoria)
        assertEquals(1, livro.todos.count { it.categoria != Categorias.IGNORAR })
    }

    @Test fun `dois pix iguais, um do aviso e um do extrato, continuam dois depois do desfazer`() {
        val a = pix("Marina Exemplo")
        val l = linha("2026-12-22", "PIX ENVIADO", "MARINA EXEMPLO", -2000)
        importar(l, l)
        livro.apagar(tudo = false, agoraMs = agora); reabrir(); livro.acompanhar(avisos, agora)
        livro.desfazerApagar(agora)
        assertEquals("", livro.gasto(a.id)!!.categoria)
    }

    @Test fun `o estorno que volta acompanha a categoria nova da compra`() {
        val c = compra("LOJA A", "50,00"); livro.escolher(c.id, "Mercado")
        importar(linha("2026-12-23", "ESTORNO DE COMPRA DÉBITO", "LOJA A", 5000)); enviarTudo()
        val estorno = livro.todos.first { it.especie == Especie.ESTORNO }
        assertEquals(c.id, estorno.segue)
        livro.apagar(tudo = false, agoraMs = agora)
        livro.corrigir(c.id, "Casa", "", Alcance.SO_ESTE); enviarTudo()
        livro.desfazerApagar(agora); reabrir()
        assertEquals("Casa", livro.gasto(estorno.id)!!.categoria)
        assertEquals(0L, livro.totais(0)["Casa"])
        assertTrue(livro.paraEnviar(50).any { it.id == estorno.id && it.categoria == "Casa" })
    }

    @Test fun `apagar um segundo extrato nao perde as escolhas do primeiro, e apagar tudo perde`() {
        val marina = linha("2026-12-05", "PIX ENVIADO", "MARINA EXEMPLO", -2000); val joao = linha("2026-12-06", "PIX ENVIADO", "JOAO EXEMPLO", -3000)
        fun escolher(nome: String, c: String) = livro.escolher(livro.todos.first { nome in it.quem }.id, c)
        importar(marina); escolher("MARINA", "Lazer"); livro.apagar(tudo = false, agoraMs = agora)
        importar(joao); escolher("JOAO", "Casa"); livro.apagar(tudo = false, agoraMs = agora); reabrir()
        importar(marina, joao)
        assertEquals(setOf("Lazer", "Casa"), livro.todos.map { it.categoria }.toSet())
        livro.apagar(tudo = true, agoraMs = agora); importar(marina, joao)
        assertEquals(setOf(""), livro.todos.map { it.categoria }.toSet())
    }

    @Test fun `quando a compra do aviso volta a contar, o estorno dela volta junto`() {
        livro.escolher(compra("LOJA A", "1,00", ms = agora - 10 * dia).id, "Mercado")
        importar(linha("2026-12-22", "COMPRA DÉBITO", "LOJA A", -5000))
        val c = compra("LOJA A", "50,00")
        val e = chega("Compra estornada", "A compra de R$ 50,00 no cartão final #a1b2, em LOJA A, foi estornada.", agora - 1000)
        // O estorno desconta da linha do extrato, que é a que conta. Até a 0.14.0 ele ia para Ignorar, e o total ficava maior.
        assertEquals(listOf(Categorias.IGNORAR, "Mercado", c.id), listOf(c.categoria, e.categoria, e.segue))
        livro.apagar(tudo = false, agoraMs = agora); reabrir()
        assertEquals("Mercado" to "Mercado", livro.gasto(c.id)!!.categoria to livro.gasto(e.id)!!.categoria)
        livro.desfazerApagar(agora); reabrir()
        assertEquals(Categorias.IGNORAR to "Mercado", livro.gasto(c.id)!!.categoria to livro.gasto(e.id)!!.categoria)
    }

    @Test fun `a passagem devolvida aos cards, apagada e importada de novo, tambem corrige o script`() {
        val cofre = linha("2026-12-05", "RESGATE", "COFRINHOS", 5000)
        importar(cofre); livro.devolver(livro.todos.single().id); enviarTudo()
        livro.apagar(tudo = false, agoraMs = agora)      // sem internet: a ordem não saiu
        importar(cofre, em = agora + 1000); reabrir()
        assertEquals(listOf(Categorias.E_MEU), livro.paraEnviar(50).map { it.categoria })
    }

    @Test fun `o aviso ignorado fica enquanto a linha do extrato estiver na lista, para voltar a contar se ela for apagada`() {
        importar(linha("2026-12-22", "PIX ENVIADO", "MARINA EXEMPLO", -2000), em = agora)
        val a = pix("Marina Exemplo"); enviarTudo()
        // O aviso passa dos 60 dias um dia antes da linha, que conta de quando entrou.
        val depois = agora + 59 * dia + dia / 2
        livro.limpar(depois); reabrir()
        livro.apagar(tudo = false, agoraMs = depois)
        assertEquals("", livro.gasto(a.id)!!.categoria)
    }

    /** Prometido no PR 32. */
    @Test fun `o aviso ignorado volta a contar mesmo depois que ele e a linha sairam da lista`() {
        importar(linha("2026-12-22", "PIX ENVIADO", "MARINA EXEMPLO", -2000))
        val a = pix("Marina Exemplo"); enviarTudo()
        val depois = agora + 70 * dia
        livro.limpar(depois); livro.limpar(depois + 1); reabrir()
        assertEquals(emptyList(), livro.todos)
        // Um extrato antigo de novo: a linha já entrou, e o aviso repetido não serve de par para outra.
        val outro = PlanoExtrato.montar(Extrato(List(2) { linha("2026-12-22", "PIX ENVIADO", "MARINA EXEMPLO", -2000) }, emptyMap(), 0), livro, depois)
        assertEquals(listOf(SituacaoItem.JA_ENTROU, SituacaoItem.NOVO), outro.itens.map { it.situacao })
        assertEquals(1, livro.apagar(tudo = false, agoraMs = depois)!!.quantos); reabrir()
        assertEquals(setOf(a.id to ""), livro.paraEnviar(50).filter { it.id == a.id }.map { it.id to it.categoria }.toSet())
        enviarTudo()
        livro.desfazerApagar(depois + dia); reabrir()
        assertEquals(Categorias.IGNORAR, livro.paraEnviar(50).single { it.id == a.id }.categoria)
    }

    @Test fun `depois do desfazer, a tela nao diz mais que os totais contam o que foi apagado`() {
        compra("LOJA A")
        livro.apagar(tudo = true, avisos = avisos, agoraMs = agora); enviarTudo()
        assertTrue(livro.apagandoNosTotais(agora))
        livro.desfazerApagar(agora)
        assertFalse(livro.apagandoNosTotais(agora))
        assertTrue(livro.escolhaACaminho(agora), "mas os números ainda podem estar mudando")
    }

    // ---------- 60 dias ----------

    @Test fun `o que ja saiu da lista aos 60 dias tambem pode ser apagado dos totais, e volta`() {
        val a = compra("LOJA A"); livro.escolher(a.id, "Mercado")
        importar(linha("2026-12-05", "PIX ENVIADO", "JOAO EXEMPLO", -1000)); enviarTudo()
        val depois = agora + 70 * dia
        livro.limpar(depois); reabrir()
        assertEquals(emptyList(), livro.todos)
        assertFalse("JOAO" in de64(livro.paraTexto()), "o nome sai com a lista")
        assertEquals(2, livro.apagar(tudo = true, agoraMs = depois)!!.quantos); reabrir()
        assertEquals(setOf(Categorias.IGNORAR), livro.paraEnviar(50).map { it.categoria }.toSet())
        enviarTudo()
        assertEquals(2, livro.desfazerApagar(depois + dia)); reabrir()
        assertEquals(emptyList(), livro.todos, "voltam para os totais, não para a lista")
        assertEquals(setOf("Mercado", ""), livro.paraEnviar(50).map { it.categoria }.toSet())
        enviarTudo()
        assertEquals(1, livro.apagar(tudo = false, agoraMs = depois)!!.quantos)
    }

    // ---------- trava do dia que não bate ----------

    @Test fun `linha de um dia que nao bate com o saldo nao entra, nem marcada, e nao vira deixada de fora`() {
        val linhas = arrayOf(linha("2026-12-05", "COMPRA DÉBITO", "PADARIA EXEMPLO", -1000), linha("2026-12-04", "COMPRA DÉBITO", "MERCADO EXEMPLO", -2000))
        val saldos = mapOf("2026-12-05" to 7500L, "2026-12-04" to 8000L, "2026-12-03" to 10000L)
        importar(*linhas, saldos = saldos)
        assertEquals(listOf("MERCADO EXEMPLO"), livro.todos.map { it.quem })
        val certo = PlanoExtrato.montar(Extrato(linhas.toList(), saldos + ("2026-12-05" to 7000L), 0), livro, agora)
        assertEquals(listOf(SituacaoItem.NOVO, SituacaoItem.JA_ENTROU), certo.itens.map { it.situacao })
        assertTrue(certo.itens.first().marcado)
    }

    // ---------- arquivo ----------

    @Test fun `o caderno volta igual do arquivo, e linha estragada nao leva as outras`() {
        val a = compra("LOJA\tA"); livro.escolher(a.id, "Mercado")
        importar(linha("2026-12-22", "PIX ENVIADO", "MARINA EXEMPLO", -2000)); pix("Marina Exemplo")
        livro.apagar(tudo = false, agoraMs = agora)
        livro.apagar(tudo = true, lugares = true, avisos = avisos, agoraMs = agora + 1)
        val texto = livro.paraTexto()
        assertEquals(texto, LivroCategorias.deTexto(texto).paraTexto())
        assertEquals(texto, LivroCategorias.deTexto("ap-gasto\tlixo\n$texto" + "apagamento\t%%\nap-marca\t1").paraTexto())
    }

    @Test fun `quatrocentos gastos de uma vez, em lotes`() {
        importar(*(1..400).map { linha("2026-11-%02d".format(1 + it % 28), "COMPRA DÉBITO", "LOJA $it", -100L * it) }.toTypedArray())
        enviarTudo()
        assertEquals(400, livro.apagar(tudo = false, agoraMs = agora)!!.quantos)
        var lotes = 0
        val t = Transporte { c -> lotes++; (Json.ler(c) as Map<*, *>).let { p -> (p["escolhas"] as List<*>).joinToString(",", "{\"ok\":true,\"recebidas\":[", "]}") { "\"" + (it as Map<*, *>)["id"] + "\"" } } }
        assertEquals(EntregadorEscolhas.Resultado.TUDO_ENTREGUE, EntregadorEscolhas(t).enviar(LivroNaMemoria(livro), "c"))
        assertEquals(8, lotes)
        assertEquals(400, livro.desfazerApagar(agora))
    }

    @Test fun `a gravacao e uma so, no mesmo arquivo`() {
        val pasta = File.createTempFile("livro", "").let { it.delete(); it.mkdirs(); it }
        val g = ArquivoLivro(File(pasta, "categorias.txt"))
        g.mudar { l -> l.comecarEm(agora - dia); l.lancarSalario("a".repeat(64), 100, agora) }
        g.mudar { it.apagar(tudo = true, agoraMs = agora) }
        assertEquals(listOf("categorias.txt"), pasta.list()!!.toList())
        val l = ArquivoLivro(File(pasta, "categorias.txt")).ler()
        assertEquals(0 to 1, l.todos.size to l.podeDesfazer(agora)!!.quantos)
        pasta.deleteRecursively()
    }
}
