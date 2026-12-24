package app.itauavisos.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Um card por lugar (plano aprovado pelo Isaac em 24/12/2026). Nomes e valores inventados. */
class CardPorLugarTest {
    private val dia = 86_400_000L
    private val agora = Horas.paraMs("2026-12-24T12:00:00-03:00")
    private val mes = Horas.inicioDoDia("2026-12-05")
    private var n = 0
    private var livro = LivroCategorias().apply { comecarEm(Horas.inicioDoDia("2026-09-01")) }

    private fun chega(titulo: String, texto: String, ms: Long): Gasto {
        livro.acompanhar(listOf(Aviso(Apoio.id(++n), "com.itau", ms, ms, titulo, texto)), agora)
        return livro.gasto(Apoio.id(n))!!
    }
    private fun avisoCompra(loja: String, valor: String, ms: Long = agora + n * 1000L) = chega("Compra aprovada", "Compra de R$ $valor aprovada no cartão final #a1b2, em $loja.", ms)
    private fun avisoPix(nome: String, valor: String, ms: Long = agora + n * 1000L) = chega("Feito. Pix enviado", "Você enviou R$ $valor para $nome.", ms)
    private fun recebido(nome: String, valor: String, ms: Long = agora + n * 1000L) = chega("Pix recebido", "Você recebeu R$ $valor de $nome.", ms)

    private fun l(d: String, tipo: String, nome: String, centavos: Long) = LinhaExtrato(d, tipo, nome, centavos)
    private fun compra(d: String, nome: String, centavos: Long) = l(d, "COMPRA DÉBITO", nome, -centavos)
    private fun pix(d: String, nome: String, centavos: Long) = l(d, "PIX ENVIADO", nome, -centavos)
    private fun importar(vararg linhas: LinhaExtrato, em: Long = agora) {
        val p = PlanoExtrato.montar(Extrato(linhas.toList(), emptyMap(), 0), livro, em)
        livro.importar(p.itens, p.itens.filter { it.marcado }.map { it.gasto.id }.toSet(), em)
    }
    private fun reabrir() { livro = LivroCategorias.deTexto(livro.paraTexto()) }
    private fun cards() = livro.cards(mes)
    private fun card(nome: String) = cards().single { it.primeiro.quem == nome }
    private fun de(nome: String) = livro.todos.filter { it.quem == nome }
    private fun escolher(c: CardDeGastos, categoria: String, de: String = "") = livro.escolherCard(c.ids, categoria, de)

    // ---------- o que vai junto ----------

    @Test fun `compra e pix com nome viram um card por lugar, com quantidade e soma`() {
        importar(compra("2026-12-06", "PADARIA EXEMPLO", 1000), compra("2026-12-07", "PADARIA EXEMPLO", 2500), pix("2026-12-08", "MARINA EXEMPLO", 400), pix("2026-12-09", "MARINA EXEMPLO", 600), pix("2026-12-10", "PADARIA EXEMPLO", 100))
        assertEquals(setOf(Triple("PADARIA EXEMPLO", 2, 3500L), Triple("MARINA EXEMPLO", 2, 1000L), Triple("PADARIA EXEMPLO", 1, 100L)), cards().map { Triple(it.primeiro.quem, it.quantos, it.soma) }.toSet())
    }

    @Test fun `boleto, debito automatico, salario e linha sem nome ficam um por um`() {
        importar(
            l("2026-12-06", "PAGAMENTO DE BOLETO", "", -1000), l("2026-12-07", "PAGAMENTO DE BOLETO", "", -2000), l("2026-12-05", "SALÁRIO", "EMPRESA", 100000),
            l("2026-11-05", "SALÁRIO", "EMPRESA", 100000), pix("2026-12-08", "", 300), pix("2026-12-09", "", 400),
        )
        assertEquals(6, cards().size)
        assertTrue(cards().all { it.quantos == 1 })
    }

    @Test fun `nome so com asteriscos conta como sem nome, e nunca e lembrado`() {
        importar(pix("2026-12-08", "****", 300), pix("2026-12-09", "****", 400), pix("2026-12-09", "99", 500), pix("2026-12-10", "99", 500))
        assertEquals(listOf(1, 1, 2), cards().map { it.quantos }.sorted(), "99 é nome de aplicativo; **** esconde pessoas diferentes")
        livro.corrigir(de("****").first().id, "Casa", "", Alcance.PROXIMOS)
        assertTrue(livro.lugares.isEmpty())
        assertEquals(1, de("****").count { it.categoria.isEmpty() })
    }

    // ---------- a escolha ----------

    @Test fun `escolher o card de pix vale para os que ele mostrava, e o proximo pergunta`() {
        importar(*(1..12).map { pix("2026-12-%02d".format(it + 5), "MARINA EXEMPLO", 100L + it) }.toTypedArray())
        val m = escolher(card("MARINA EXEMPLO"), "Lazer")!!
        assertEquals(11, m.juntos)
        assertEquals(12, de("MARINA EXEMPLO").count { it.categoria == "Lazer" && it.grupo })
        assertTrue(livro.pendentes.isEmpty() && livro.lugares.isEmpty())
        assertEquals("", avisoPix("Marina Exemplo", "9,00").categoria)
    }

    @Test fun `escolher o card de compra ensina o lugar`() {
        importar(compra("2026-12-06", "PADARIA EXEMPLO", 1000), compra("2026-12-07", "PADARIA EXEMPLO", 2500))
        escolher(card("PADARIA EXEMPLO"), "Mercado")
        val nova = avisoCompra("Padaria Exemplo", "9,00")
        assertEquals(Triple("Mercado", Origem.APP, false), Triple(nova.categoria, nova.origem, nova.grupo))
    }

    @Test fun `o que chega com o card aberto fica de fora`() {
        importar(pix("2026-12-06", "MARINA EXEMPLO", 1000), pix("2026-12-07", "MARINA EXEMPLO", 2500), compra("2026-12-06", "LOJA A", 100), compra("2026-12-07", "LOJA A", 100))
        val marina = card("MARINA EXEMPLO"); val loja = card("LOJA A")
        val p = avisoPix("Marina Exemplo", "9,00"); val c = avisoCompra("Loja A", "9,00")
        escolher(marina, "Lazer"); escolher(loja, "Casa")
        assertEquals(setOf(p.id, c.id), livro.pendentes.map { it.id }.toSet())
    }

    @Test fun `se um gasto do card ja foi respondido noutro lugar, nada muda`() {
        importar(pix("2026-12-06", "MARINA EXEMPLO", 1000), pix("2026-12-07", "MARINA EXEMPLO", 2500))
        val c = card("MARINA EXEMPLO")
        livro.escolher(c.ids.last(), "Casa")
        val antes = livro.paraTexto()
        assertNull(escolher(c, "Lazer"))
        assertEquals(antes, livro.paraTexto())
        assertNull(livro.escolherCard(emptyList(), "Lazer"))
        assertNull(livro.escolherCard(listOf("não existe"), "Lazer"))
    }

    @Test fun `gastos de lugares diferentes nunca vao num card so`() {
        importar(pix("2026-12-06", "MARINA EXEMPLO", 1000), pix("2026-12-07", "JOAO EXEMPLO", 2500))
        assertNull(livro.escolherCard(livro.pendentes.map { it.id }, "Lazer"))
        assertEquals(2, livro.pendentes.size)
    }

    @Test fun `Salario e Reembolso nunca valem para um grupo`() {
        importar(l("2026-12-05", "PIX RECEBIDO", "EMPRESA", 290000), l("2026-11-05", "PIX RECEBIDO", "EMPRESA", 290000))
        val c = card("EMPRESA")
        assertNull(escolher(c, Categorias.SALARIO))
        assertNull(escolher(c, Categorias.REEMBOLSO, "Casa"))
        assertEquals(2, livro.pendentes.size)
        assertNotNull(livro.corrigir(c.primeiro.id, Categorias.SALARIO, "", Alcance.SO_ESTE))
        assertNotNull(escolher(card("EMPRESA"), Categorias.SALARIO), "sozinho, pode")
    }

    @Test fun `ver um por um muda so aquele e nao ensina o lugar`() {
        importar(compra("2026-12-06", "ATACADO", 1000), compra("2026-12-07", "ATACADO", 2000), compra("2026-12-08", "ATACADO", 3000))
        livro.corrigir(card("ATACADO").ids[1], "Casa", "", Alcance.SO_ESTE)
        assertEquals(2 to 4000L, card("ATACADO").let { it.quantos to it.soma })
        assertTrue(livro.lugares.isEmpty())
        escolher(card("ATACADO"), "Mercado")
        assertEquals(listOf("Mercado", "Casa", "Mercado"), de("ATACADO").map { it.categoria }, "o que ele separou fica")
    }

    @Test fun `responder a notificacao vale so para aquele gasto, e ensina os proximos`() {
        importar(compra("2026-12-06", "LOJA A", 1000), compra("2026-12-07", "LOJA A", 2000))
        val nova = avisoCompra("Loja A", "9,00")
        assertEquals(0, livro.escolher(nova.id, "Compras")!!.juntos)
        assertEquals(2, card("LOJA A").quantos)
        assertEquals("Compras", avisoCompra("Loja A", "8,00").categoria)
    }

    // ---------- ordem ----------

    @Test fun `primeiro os lugares que mais pesam no mes, depois os antigos`() {
        importar(
            compra("2026-10-10", "ANTIGA GRANDE", 90000), compra("2026-10-11", "ANTIGA PEQUENA", 100), compra("2026-12-06", "MES PEQUENA", 500),
            compra("2026-12-10", "MES GRANDE", 5000), compra("2026-12-11", "NOS DOIS", 600), compra("2026-10-11", "NOS DOIS", 70000),
        )
        assertEquals(listOf("MES GRANDE", "NOS DOIS", "MES PEQUENA", "ANTIGA GRANDE", "ANTIGA PEQUENA"), cards().map { it.primeiro.quem })
    }

    @Test fun `deixar para depois manda para o fim, e continua assim ao reabrir`() {
        importar(compra("2026-12-06", "A", 3000), compra("2026-12-06", "B", 2000), compra("2026-12-06", "C", 1000))
        livro.deixarParaDepois(card("A").ids)
        assertEquals(listOf("B", "C", "A"), cards().map { it.primeiro.quem })
        livro.deixarParaDepois(card("B").ids); reabrir()
        assertEquals(listOf("C", "A", "B"), cards().map { it.primeiro.quem })
        livro.deixarParaDepois(card("A").ids)
        assertEquals(listOf("C", "B", "A"), cards().map { it.primeiro.quem })
        escolher(card("A"), "Casa"); livro.limpar(agora); reabrir()
        assertEquals(1, livro.paraTexto().lines().count { it.startsWith("depois\t") }, "o que já foi escolhido sai da fila")
    }

    // ---------- desfazer ----------

    @Test fun `desfazer devolve o grupo inteiro, a memoria e o que entrou por ela enquanto isso`() {
        importar(compra("2026-12-06", "LOJA A", 1000), compra("2026-12-07", "LOJA A", 2000))
        val m = escolher(card("LOJA A"), "Saúde")!!
        val nova = avisoCompra("Loja A", "55,00")
        val volta = chega("Estorno", "Estorno de R$ 55,00 no cartão final #a1b2, em Loja A.", agora + 90_000)
        assertEquals(listOf("Saúde", "Saúde"), listOf(nova, volta).map { livro.gasto(it.id)!!.categoria })
        assertTrue(livro.desfazer(m))
        assertEquals(3, livro.pendentes.size)
        assertEquals(mapOf(), livro.totais(0))
        assertTrue(livro.lugares.isEmpty())
        assertTrue(livro.todos.none { it.grupo })
    }

    @Test fun `desfazer nao mexe no que ele escolheu a mao depois`() {
        importar(compra("2026-12-06", "LOJA A", 1000), compra("2026-12-07", "LOJA A", 2000))
        val m = escolher(card("LOJA A"), "Saúde")!!
        val nova = avisoCompra("Loja A", "55,00")
        livro.corrigir(nova.id, "Casa", "", Alcance.SO_ESTE)
        livro.desfazer(m)
        assertEquals("Casa", livro.gasto(nova.id)!!.categoria)
        assertEquals(2, livro.pendentes.size)
    }

    // ---------- noutro dia ----------

    @Test fun `este e os proximos troca o grupo inteiro, seja qual for o tocado, e deixa o que ele corrigiu`() {
        importar(*(6..10).map { compra("2026-12-%02d".format(it), "LOJA A", 1000L * it) }.toTypedArray())
        val c = card("LOJA A")
        escolher(c, "Mercado")
        livro.corrigir(c.ids[2], "Casa", "", Alcance.SO_ESTE)
        val m = livro.corrigir(c.ids[4], "Compras", "", Alcance.PROXIMOS)!!
        assertEquals(3, m.juntos)
        assertEquals(listOf("Compras", "Compras", "Casa", "Compras", "Compras"), c.ids.map { livro.gasto(it)!!.categoria })
    }

    @Test fun `apagar o extrato e importar de novo devolve o que foi em grupo, e ele continua sendo um grupo`() {
        val linhas = arrayOf(pix("2026-12-06", "MARINA EXEMPLO", 1000), pix("2026-12-07", "MARINA EXEMPLO", 2500), pix("2026-12-08", "MARINA EXEMPLO", 3000))
        importar(*linhas)
        livro.corrigir(card("MARINA EXEMPLO").ids.first(), "Casa", "", Alcance.SO_ESTE)
        escolher(card("MARINA EXEMPLO"), "Lazer")
        livro.apagar(tudo = false, agoraMs = agora); reabrir(); importar(*linhas)
        assertEquals(listOf("Casa" to false, "Lazer" to true, "Lazer" to true), de("MARINA EXEMPLO").map { it.categoria to it.grupo })
        assertEquals(Origem.VOCE, de("MARINA EXEMPLO").first().origem)
    }

    // ---------- lembrete ----------

    @Test fun `o lembrete da noite conta so o que chegou por aviso`() {
        importar(*(6..20).map { compra("2026-12-%02d".format(it), "LOJA $it", 1000) }.toTypedArray())
        val noite = Horas.paraMs("2026-12-24T21:00:00-03:00")
        assertEquals(0, livro.lembrar(noite))
        avisoCompra("Loja Nova", "9,00")
        assertEquals(1, livro.esperandoDeAviso)
        assertEquals(1, livro.lembrar(noite))
    }

    // ---------- arquivo ----------

    @Test fun `o caderno da versao anterior abre igual, e a de antes le o novo`() {
        importar(pix("2026-12-06", "MARINA EXEMPLO", 1000), pix("2026-12-07", "MARINA EXEMPLO", 2500))
        escolher(card("MARINA EXEMPLO"), "Lazer")
        val novo = livro.paraTexto()
        assertEquals(novo, LivroCategorias.deTexto(novo).paraTexto())
        // Na 0.14.0 a linha do gasto termina antes da marca do grupo; as outras colunas não mudaram de lugar.
        val antigo = novo.lines().filterNot { it.startsWith("regras") }.joinToString("\n") { if (it.startsWith("gasto\t")) it.substringBeforeLast('\t') else it }
        val lido = LivroCategorias.deTexto(antigo)
        assertEquals(listOf("Lazer", "Lazer"), lido.todos.map { it.categoria })
        assertTrue(lido.todos.none { it.grupo })
        assertTrue(novo.lines().filter { it.startsWith("gasto\t") }.all { it.split('\t').size == 20 })
    }
}
