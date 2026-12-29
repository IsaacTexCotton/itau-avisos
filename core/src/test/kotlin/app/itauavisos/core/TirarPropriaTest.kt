package app.itauavisos.core

import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Juntar uma categoria dele a outra, ou apagar: tudo que era dela vai para o destino, também o que voltar depois. Tudo inventado. */
class TirarPropriaTest {
    private val agora = Horas.paraMs("2027-03-01T08:00:00-03:00")
    private val dia = 86_400_000L
    private var n = 0
    private var livro = LivroCategorias().apply { comecarEm(Horas.paraMs("2027-01-01T00:00:00-03:00")) }

    /** Grava e lê de novo, como o celular faz a cada mudança. */
    private fun reabrir() { livro = LivroCategorias.deTexto(livro.paraTexto()) }
    private fun b64(s: String) = Base64.getEncoder().encodeToString(s.toByteArray())
    private fun cria(nome: String): String = assertNotNull(livro.criarPropria(nome, agora + n++), "não criou $nome")
    private fun tira(codigo: String, destino: String) = assertTrue(livro.tirarPropria(codigo, destino), "não tirou $codigo")

    private fun chega(titulo: String, texto: String, q: String): String = Apoio.id(++n).also {
        val ms = Horas.paraMs("$q:00-03:00")
        livro.acompanhar(listOf(Aviso(it, "com.itau", ms, ms, titulo, texto)), ms)
    }
    private fun comprou(loja: String, valor: String = "50,00", q: String = "2027-03-02T09:00") = chega("Compra aprovada", "Compra de R$ $valor aprovada no cartão final #a1b2, em $loja.", q)
    private fun estornou(loja: String, valor: String, q: String) = chega("Compra estornada", "Estorno de R$ $valor no cartão final #a1b2, em $loja.", q)
    private fun pix(nome: String, valor: String = "20,00", q: String = "2027-03-02T10:00") = chega("Feito. Pix enviado", "Você enviou R$ $valor para $nome.", q)
    private fun recebe(nome: String, valor: String = "10,00", q: String = "2027-03-02T11:00") = chega("Pix recebido", "Você recebeu um Pix de R$ $valor de $nome.", q)
    private fun importar(em: Long, vararg l: LinhaExtrato) {
        val p = PlanoExtrato.montar(Extrato(l.toList(), emptyMap(), 0), livro, em)
        livro.importar(p.itens, p.itens.map { it.gasto.id }.toSet(), em)
    }

    private fun categoria(id: String) = livro.gasto(id)!!.categoria
    private fun enviarTudo() { while (livro.paraEnviar(50).isNotEmpty()) livro.marcarEnviadas(livro.paraEnviar(50)) }
    /** Fora da linha que diz para onde ela foi, o código não aparece em lugar nenhum do caderno. */
    private fun semRastro(codigo: String) =
        assertEquals(emptyList(), livro.paraTexto().lines().filter { !it.startsWith("propria\t") && (codigo in it || b64(codigo) in it) })

    // ---------- cada lugar do caderno ----------

    @Test fun `o gasto e o reembolso dela vao para o destino, e so eles sao mandados de novo`() {
        val pets = cria("Pets")
        val a = comprou("LOJA EXEMPLO"); livro.escolher(a, pets)
        val r = recebe("Beltrana Exemplo"); livro.escolher(r, Categorias.REEMBOLSO, pets)
        val p = pix("Beltrana Exemplo"); livro.escolher(p, pets)
        val outro = comprou("MERCADO EXEMPLO"); livro.escolher(outro, "Mercado")
        enviarTudo()
        val antes = livro.gasto(a)!!
        tira(pets, "Casa")
        semRastro(pets)
        reabrir()
        assertEquals(listOf("Casa", Categorias.REEMBOLSO, "Casa", "Mercado"), listOf(a, r, p, outro).map { categoria(it) })
        assertEquals("Casa", livro.gasto(r)!!.reembolsoDe)
        assertEquals(setOf(a, r, p), livro.paraEnviar(50).map { it.id }.toSet())
        assertEquals(antes.copy(categoria = "Casa"), livro.gasto(a)!!.copy(enviada = true, vez = antes.vez), "só a categoria muda")
        assertTrue(livro.gasto(a)!!.vez > antes.vez, "o script só troca se a vez cresceu")
        assertEquals(Categorias.SAIDA, livro.categoriasParaOScript(livro.paraEnviar(50)))
    }

    @Test fun `o que a lista ja esqueceu tambem vai, e e mandado de novo`() {
        val pets = cria("Pets")
        val a = comprou("LOJA EXEMPLO"); livro.escolher(a, pets)
        enviarTudo()
        livro.limpar(agora + 70 * dia)
        assertNull(livro.gasto(a))
        tira(pets, "Casa")
        semRastro(pets)
        reabrir()
        assertEquals(listOf(a to "Casa"), livro.paraEnviar(50).map { it.id to it.categoria })
        livro.marcarEnviadas(livro.paraEnviar(50))
        assertEquals(emptyList(), livro.paraEnviar(50))
    }

    @Test fun `a memoria do lugar vai junto, e a proxima compra entra no destino`() {
        val pets = cria("Pets"); val bichos = cria("Bichos")
        val a = comprou("LOJA EXEMPLO"); livro.escolher(a, pets)
        val p = pix("Beltrana Exemplo"); livro.escolher(p, pets)
        tira(pets, bichos)
        reabrir()
        assertEquals(setOf(Lugar("compra:loja exemplo", "LOJA EXEMPLO", bichos, false), Lugar("pix_enviado:beltrana exemplo", "Beltrana Exemplo", "", true)), livro.lugares.toSet())
        assertEquals(bichos, categoria(comprou("LOJA EXEMPLO", q = "2027-03-03T09:00")))
        assertEquals("", categoria(pix("Beltrana Exemplo", q = "2027-03-03T10:00")), "o Pix continua perguntando")
    }

    @Test fun `a linha do extrato que ele apagou volta com o destino quando o extrato e recolocado`() {
        val pets = cria("Pets")
        val linhas = arrayOf(
            LinhaExtrato("2027-03-02", "PIX ENVIADO", "BELTRANA EXEMPLO", -2000), LinhaExtrato("2027-03-03", "PIX RECEBIDO", "FULANO EXEMPLO", 500),
        )
        importar(agora + 5 * dia, *linhas)
        val (r, a) = livro.todos.map { it.id }
        livro.escolher(a, pets); livro.escolher(r, Categorias.REEMBOLSO, pets)
        assertNotNull(livro.apagar(tudo = false, agoraMs = agora + 5 * dia))
        livro.apagarDeVez()
        tira(pets, "Casa")
        semRastro(pets)
        reabrir()
        importar(agora + 6 * dia, *linhas)
        assertEquals("Casa" to Origem.VOCE, livro.gasto(a)!!.let { it.categoria to it.origem })
        assertEquals(Categorias.REEMBOLSO to "Casa", livro.gasto(r)!!.let { it.categoria to it.reembolsoDe })
    }

    @Test fun `o que ele apagou volta com o destino no Desfazer, com os lugares e as faturas`() {
        val pets = cria("Pets")
        val velho = comprou("LOJA ANTIGA EXEMPLO", q = "2027-01-02T09:00"); livro.escolher(velho, pets)
        enviarTudo()
        livro.limpar(agora + 5 * dia)
        assertNull(livro.gasto(velho), "este só está entre os que a lista esqueceu")
        val a = comprou("LOJA EXEMPLO"); livro.escolher(a, pets)
        val r = recebe("Beltrana Exemplo"); livro.escolher(r, Categorias.REEMBOLSO, pets)
        assertNotNull(livro.guardarFatura(null, "Loja Exemplo", "2027-03-10", 10000, false, pets, agora))
        assertNotNull(livro.apagar(tudo = true, lugares = true, agoraMs = agora + 5 * dia))
        enviarTudo()
        tira(pets, "Casa")
        semRastro(pets)
        reabrir()
        assertEquals(3, livro.desfazerApagar(agora + 6 * dia))
        assertEquals("Casa", categoria(a))
        assertEquals("Casa", livro.gasto(r)!!.reembolsoDe)
        assertEquals(setOf("Casa"), livro.lugares.map { it.categoria }.toSet())
        assertEquals("Casa", livro.faturas().single().fatura.categoria)
        assertEquals("Casa", livro.paraEnviar(50).single { it.id == velho }.categoria)
        semRastro(pets)
    }

    @Test fun `a fatura e a linha dela no script vao para o destino, sem virar outra`() {
        val pets = cria("Pets")
        val f = assertNotNull(livro.guardarFatura(null, "Loja Exemplo", "2027-03-10", 10000, false, pets, agora))
        val linha = livro.paraEnviar(50).single()
        enviarTudo()
        tira(pets, "Casa")
        semRastro(pets)
        reabrir()
        assertEquals("Casa", livro.faturas().single().fatura.categoria)
        assertEquals(listOf(f), livro.daCategoria("Casa", agora).map { it.id })
        assertEquals(listOf(linha.id to "Casa"), livro.paraEnviar(50).map { it.id to it.categoria })
        // A fatura que já não vale: a linha dela só lembra que o script deve ignorar.
        assertTrue(livro.apagarFatura(f))
        assertEquals(listOf(Categorias.IGNORAR), livro.paraEnviar(50).map { it.categoria })
    }

    @Test fun `tirar no meio de um envio manda de novo o que estava a caminho`() {
        val pets = cria("Pets")
        val a = comprou("LOJA EXEMPLO"); livro.escolher(a, pets)
        val lote = livro.paraEnviar(50)
        tira(pets, "Casa")
        livro.marcarEnviadas(lote)
        assertEquals(listOf(a to "Casa"), livro.paraEnviar(50).map { it.id to it.categoria })
    }

    // ---------- o que volta depois ----------

    @Test fun `o Desfazer de uma escolha de antes segue o destino, e a memoria tambem`() {
        val pets = cria("Pets")
        val a = comprou("LOJA EXEMPLO"); livro.escolher(a, pets)
        val b = comprou("OUTRA LOJA EXEMPLO")
        val saiu = assertNotNull(livro.corrigir(a, "Lazer", "", Alcance.PROXIMOS))
        val entrou = assertNotNull(livro.escolher(b, pets))
        tira(pets, "Casa")
        assertTrue(livro.desfazer(saiu))
        assertEquals("Casa", categoria(a), "estava nela, e ela agora é Casa")
        assertTrue(livro.desfazer(entrou), "a escolha ainda é a dele: só a categoria mudou de nome")
        assertEquals("", categoria(b))
        assertEquals(listOf("LOJA EXEMPLO" to "Casa"), livro.lugares.map { it.nome to it.categoria })
        semRastro(pets)
    }

    @Test fun `o Desfazer nao passa por cima do que ele corrigiu depois de tirar`() {
        val pets = cria("Pets")
        val a = comprou("LOJA EXEMPLO")
        val m = assertNotNull(livro.escolher(a, pets))
        tira(pets, "Casa")
        assertNotNull(livro.corrigir(a, "Lazer", "", Alcance.SO_ESTE))
        assertFalse(livro.desfazer(m))
        assertEquals("Lazer", categoria(a))
    }

    @Test fun `o Desfazer da resposta do cofrinho segue o destino`() {
        val pets = cria("Pets")
        importar(agora + 5 * dia, LinhaExtrato("2027-03-02", "RESGATE", "CDB EXEMPLO", 5000), LinhaExtrato("2027-03-03", "TARIFA", "COFRINHOS", -500))
        val g = livro.todos.single { it.quem.startsWith("TARIFA") }
        assertNotNull(livro.escolher(g.id, pets))
        val r = assertNotNull(livro.responderNome(listOf(g.id), true))
        assertEquals(Categorias.E_MEU, categoria(g.id))
        tira(pets, "Casa")
        assertTrue(livro.desfazerResposta(r))
        assertEquals("Casa", categoria(g.id))
        semRastro(pets)
    }

    @Test fun `o botao velho da notificacao segue o destino, e ensina ele`() {
        val pets = cria("Pets"); val bichos = cria("Bichos")
        tira(pets, bichos)
        reabrir()
        val a = comprou("LOJA EXEMPLO")
        assertNotNull(livro.escolher(a, pets))
        assertEquals(bichos, categoria(a))
        assertEquals(listOf(bichos), livro.lugares.map { it.categoria })
        val r = recebe("Beltrana Exemplo")
        assertNotNull(livro.escolher(r, Categorias.REEMBOLSO, pets))
        assertEquals(bichos, livro.gasto(r)!!.reembolsoDe)
        semRastro(pets)
    }

    @Test fun `o destino segue em cadeia`() {
        val pets = cria("Pets"); val bichos = cria("Bichos"); val casa = cria("Da casa")
        val a = comprou("LOJA EXEMPLO"); livro.escolher(a, pets)
        val b = comprou("OUTRA LOJA EXEMPLO"); livro.escolher(b, bichos)
        val m = assertNotNull(livro.corrigir(a, "Lazer", "", Alcance.SO_ESTE))
        val m2 = assertNotNull(livro.corrigir(b, "Lazer", "", Alcance.SO_ESTE))
        tira(pets, bichos); reabrir()
        tira(bichos, casa); reabrir()
        assertTrue(livro.desfazer(m)); assertTrue(livro.desfazer(m2))
        assertEquals(listOf(casa, casa), listOf(categoria(a), categoria(b)))
        assertEquals(setOf(casa), livro.lugares.map { it.categoria }.toSet())
        tira(casa, "Outros"); reabrir()
        assertEquals(listOf("Outros", "Outros"), listOf(categoria(a), categoria(b)))
        listOf(pets, bichos, casa).forEach { semRastro(it) }
        assertEquals(emptyList(), livro.proprias)
        assertEquals("Pets", livro.nomeDa(pets), "o nome de antes continua para quem ainda mostrar o código")
    }

    // ---------- o que não muda ----------

    @Test fun `a soma do mes e a mesma antes e depois`() {
        val pets = cria("Pets"); val bichos = cria("Bichos")
        livro.escolher(comprou("LOJA EXEMPLO", "80,00"), pets)
        livro.escolher(comprou("OUTRA LOJA EXEMPLO", "35,00", "2027-03-02T09:30"), pets)
        estornou("OUTRA LOJA EXEMPLO", "35,00", "2027-03-02T09:40")
        livro.escolher(comprou("MERCADO EXEMPLO", "60,00"), "Mercado")
        livro.escolher(comprou("LOJA DE BICHO EXEMPLO", "15,00"), bichos)
        livro.escolher(recebe("Beltrana Exemplo", "5,00"), Categorias.REEMBOLSO, pets)
        livro.escolher(pix("Beltrana Exemplo", "100,00"), Categorias.DIVISAO)
        livro.guardarFatura(null, "Loja Exemplo", "2027-03-10", 10000, false, pets, agora)
        val quando = agora + 9 * dia
        livro.conferirConta(200000, null, null, null, quando)
        fun numeros() = listOf<Any>(livro.totais(agora).values.sum(), livro.totais(agora)["Mercado"]!!, livro.devolvido(agora, quando), livro.livre(quando))
        val antes = numeros()
        assertEquals(17500L, livro.totais(agora)[pets])
        tira(pets, bichos)
        assertEquals(antes, numeros())
        assertEquals(mapOf("Mercado" to 6000L, bichos to 19000L), livro.totais(agora))
    }

    @Test fun `destino que nao serve, ou categoria que nao sai, nao muda nada`() {
        val pets = cria("Pets"); val velha = cria("Feira")
        val a = comprou("LOJA EXEMPLO"); livro.escolher(a, pets)
        livro.tirarPropria(velha, "Outros")
        assertTrue(livro.darNomeA("cat-outra2", "Do outro celular"))
        val antes = livro.paraTexto()
        listOf(pets, velha, "cat-nunca2", "", "Pets", "mercado", Categorias.DIVISAO, Categorias.E_MEU, Categorias.IGNORAR, Categorias.FATURA, Categorias.SALARIO, Categorias.REEMBOLSO)
            .forEach { assertFalse(livro.tirarPropria(pets, it), it) }
        listOf("Mercado", "", velha, "cat-nunca2").forEach { assertFalse(livro.tirarPropria(it, "Casa"), it) }
        assertFalse(livro.tirarPropria("cat-outra2", "Casa"), "os gastos velhos dela só estão no script")
        assertEquals(antes, livro.paraTexto())
        assertEquals(listOf(pets, "cat-outra2"), livro.proprias.map { it.codigo }, "a Feira saiu, e só ela")
        tira(pets, "cat-outra2")
        assertEquals("cat-outra2", categoria(a), "mas ela pode receber")
    }

    @Test fun `a que saiu some dos botoes, e o nome dela pode ser usado de novo`() {
        val pets = cria("Pets")
        tira(pets, "Casa")
        reabrir()
        assertEquals(Categorias.SAIDA, livro.saidas)
        assertFalse(livro.tirarPropria(pets, "Mercado"), "já saiu")
        assertFalse(livro.darNomeA(pets, "Bichos"))
        assertTrue(cria("Pets") != pets)
    }

    // ---------- o resumo da confirmação ----------

    @Test fun `o resumo conta tudo que vai mudar, com o que descontava`() {
        val pets = cria("Pets")
        assertEquals(0 to 0L, livro.resumoDaPropria(pets))
        livro.escolher(comprou("LOJA ANTIGA EXEMPLO", "7,00", "2027-01-02T09:00"), pets)
        enviarTudo(); livro.limpar(agora + 5 * dia)
        livro.escolher(comprou("LOJA EXEMPLO", "80,00"), pets)
        livro.escolher(recebe("Beltrana Exemplo", "5,00"), Categorias.REEMBOLSO, pets)
        livro.escolher(comprou("MERCADO EXEMPLO", "60,00"), "Mercado")
        assertEquals(3 to 8200L, livro.resumoDaPropria(pets))
        livro.guardarFatura(null, "Loja Exemplo", "2027-03-10", 10000, false, pets, agora)
        assertEquals(4 to 18200L, livro.resumoDaPropria(pets))
        tira(pets, "Casa")
        assertEquals(0 to 0L, livro.resumoDaPropria(pets))
    }

    // ---------- o que a revisão achou ----------

    @Test fun `depois de juntar, o Desfazer de antes nao separa o estorno da compra que ele corrigiu`() {
        val pets = cria("Pets"); val a = comprou("LOJA EXEMPLO"); val e = estornou("LOJA EXEMPLO", "50,00", "2027-03-03T09:00")
        // Como a tela faz: o card diz que saiu, e a correção não.
        val m = assertNotNull(livro.darNome(assertNotNull(livro.escolherCard(listOf(a), "Outros", "", ResumoAviso.Sinal.SAIDA)), listOf(a), pets))
        assertNotNull(livro.corrigir(a, "Casa", "", Alcance.SO_ESTE))
        tira(pets, "Casa")
        assertFalse(livro.desfazer(m), "a compra ficou, e o estorno fica com ela")
        assertEquals(listOf("Casa", "Casa"), listOf(categoria(a), categoria(e))); assertEquals(0L, livro.totais(0)["Casa"])
    }

    @Test fun `corrigida para a mesma categoria, o Desfazer do card nao leva so o estorno`() {
        val a = comprou("LOJA EXEMPLO"); val e = estornou("LOJA EXEMPLO", "50,00", "2027-03-03T09:00")
        val m = assertNotNull(livro.escolherCard(listOf(a), "Casa", "", ResumoAviso.Sinal.SAIDA))
        assertNotNull(livro.corrigir(a, "Casa", "", Alcance.SO_ESTE))
        assertFalse(livro.desfazer(m)); assertEquals(listOf("Casa", "Casa"), listOf(categoria(a), categoria(e)))
    }

    @Test fun `o estorno que volta a acompanhar a compra fica como ela esta agora`() {
        val a = comprou("LOJA EXEMPLO"); val e = estornou("LOJA EXEMPLO", "50,00", "2027-03-03T09:00")
        assertNotNull(livro.corrigir(a, "Casa", "", Alcance.SO_ESTE))
        val m = assertNotNull(livro.corrigir(e, "Lazer", "", Alcance.SO_ESTE))
        assertNotNull(livro.corrigir(a, "Mercado", "", Alcance.SO_ESTE))
        assertTrue(livro.desfazer(m))
        assertEquals(listOf("Mercado", "Mercado"), listOf(categoria(a), categoria(e)))
    }

    @Test fun `o resumo conta o extrato apagado que ainda pode voltar`() {
        val pets = cria("Pets"); val depois = Horas.paraMs("2027-03-06T08:00:00-03:00")
        importar(depois, LinhaExtrato("2027-03-02", "COMPRA CARTAO", "LOJA EXEMPLO", -5000))
        assertNotNull(livro.escolher(livro.todos.single().id, pets))
        assertNotNull(livro.apagar(tudo = false, agoraMs = depois))
        assertEquals(1 to 5000L, livro.resumoDaPropria(pets))
        tira(pets, "Casa"); assertEquals(1, livro.desfazerApagar(depois)); assertEquals("Casa", livro.todos.single().categoria)
    }

    /** O extrato traz a compra, e o aviso dela, lido depois, fica repetido. */
    private fun noExtratoENoAviso(): String {
        importar(Horas.paraMs("2027-03-05T08:00:00-03:00"), LinhaExtrato("2027-03-02", "COMPRA CARTAO", "LOJA EXEMPLO", -5000))
        val linha = livro.todos.single().id
        assertTrue(livro.ehRepetido(comprou("LOJA EXEMPLO")))
        return linha
    }

    @Test fun `com a compra no extrato e no aviso, o Desfazer tambem nao diz que desfez`() {
        val pets = cria("Pets"); val l = noExtratoENoAviso(); val e = estornou("LOJA EXEMPLO", "50,00", "2027-03-06T09:00")
        val m = assertNotNull(livro.darNome(assertNotNull(livro.escolherCard(listOf(l), "Outros", "", ResumoAviso.Sinal.SAIDA)), listOf(l), pets))
        assertNotNull(livro.corrigir(l, "Casa", "", Alcance.SO_ESTE))
        tira(pets, "Casa"); val lugares = livro.lugares
        assertFalse(livro.desfazer(m))
        assertEquals(listOf("Casa", "Casa"), listOf(categoria(l), categoria(e))); assertEquals(lugares, livro.lugares)
    }

    @Test fun `o resumo nao conta duas vezes a compra cujo aviso voltou a contar`() {
        val pets = cria("Pets"); val l = noExtratoENoAviso()
        assertNotNull(livro.escolher(l, pets))
        assertEquals(1 to 5000L, livro.resumoDaPropria(pets))
        assertNotNull(livro.apagar(tudo = false, agoraMs = Horas.paraMs("2027-03-06T08:00:00-03:00")))
        assertEquals(1 to 5000L, livro.resumoDaPropria(pets))
    }
}
