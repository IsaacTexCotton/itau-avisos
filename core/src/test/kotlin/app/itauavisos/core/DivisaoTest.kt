package app.itauavisos.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Divisão: a parte de alguém que ele devolveu por Pix. Não é gasto, e sai do Recebi. Tudo inventado. */
class DivisaoTest {
    private var livro = LivroCategorias()
    private var agora = ms("2027-03-01T08:00")
    private var n = 0

    init { novo() }

    private fun novo() { livro = LivroCategorias().apply { comecarEm(ms("2027-01-01T00:00")); relogio = { agora } }; agora = ms("2027-03-01T08:00") }
    private fun ms(q: String) = Horas.paraMs("$q:00-03:00")
    private fun em(q: String) { agora = ms(q) }
    /** Grava e lê de novo, como o celular faz a cada mudança. */
    private fun reabrir() { livro = LivroCategorias.deTexto(livro.paraTexto()); livro.relogio = { agora } }

    private fun chega(titulo: String, texto: String, q: String): String {
        em(q)
        val id = Apoio.id(++n)
        livro.acompanhar(listOf(Aviso(id, "com.itau", agora, agora, titulo, texto)), agora)
        return id
    }
    private fun pix(nome: String, valor: String, q: String) = chega("Feito. Pix enviado", "Você enviou R$ $valor para $nome.", q)
    private fun recebe(nome: String, valor: String, q: String) = chega("Pix recebido", "Você recebeu um Pix de R$ $valor de $nome.", q)
    private fun compra(loja: String, valor: String, q: String) = chega("Compra aprovada", "Compra de R$ $valor aprovada no cartão final #a1b2, em $loja.", q)
    private fun semSinal(valor: String, q: String) = chega("Movimento na conta", "Movimento de R$ $valor na sua conta.", q)
    private fun l(data: String, tipo: String, desc: String, centavos: Long) = LinhaExtrato(data, tipo, desc, centavos)

    /** Um extrato em que tudo bate: os saldos saem de [antes] e das linhas. */
    private fun extrato(antes: Long, vararg linhas: LinhaExtrato): PlanoExtrato {
        val lista = listOf(l("2027-02-01", "TARIFA", "PACOTE EXEMPLO", -100)) + linhas
        val dias = lista.map { it.dia }.distinct().sorted()
        val saldos = dias.associateWith { d -> antes + lista.filter { it.dia <= d }.sumOf { it.centavos } } + ("2027-01-31" to antes)
        val p = PlanoExtrato.montar(Extrato(lista, saldos, 0), livro, agora)
        livro.importar(p.itens, p.itens.filter { it.marcado }.map { it.gasto.id }.toSet(), agora, emptySet(), p.cobertura, p.paraSaldo)
        return p
    }
    private fun doExtrato(quem: String) = livro.todos.single { it.importadoMs > 0 && it.quem == quem }
    private fun pedido() = ContratoEscolhas.montarPedido("c", livro.paraEnviar(50))
    private fun conteudo() = livro.todos.map { it.copy(vez = 0, enviada = true) }.toSet() to livro.lugares
    private fun emDivisao() = livro.todos.filter { it.categoria == Categorias.DIVISAO }.sumOf { it.centavos }

    // ---------- a categoria ----------

    @Test fun `o pix em Divisao grava, volta do arquivo e continua sendo dinheiro que saiu`() {
        val id = pix("Beltrana Exemplo", "600,00", "2027-03-01T09:00")
        assertTrue(livro.podeSerDevolucao(listOf(id)))
        assertNotNull(livro.escolher(id, Categorias.DIVISAO))
        reabrir()
        val g = livro.gasto(id)!!
        assertEquals(Categorias.DIVISAO to Origem.VOCE, g.categoria to g.origem)
        assertFalse(g.entrou)
        assertEquals(listOf(Categorias.E_MEU, Categorias.FATURA, Categorias.DIVISAO, Categorias.IGNORAR), Categorias.SISTEMA)
        assertFalse(Categorias.DIVISAO in Categorias.ENTRADA || Categorias.DIVISAO in Categorias.SAIDA)
    }

    @Test fun `o pedido ao script leva Outras entradas e saida, por aviso e por extrato`() {
        val id = pix("Beltrana Exemplo", "600,00", "2027-03-01T09:00")
        livro.escolher(id, Categorias.DIVISAO)
        assertTrue("\"categoria\":\"Outras entradas\",\"reembolso_de\":\"\",\"sinal\":\"saida\"" in pedido(), pedido())
        assertFalse("Divis" in pedido(), "o script não conhece este nome")

        novo(); em("2027-03-05T08:00")
        extrato(500000, l("2027-03-02", "PIX ENVIADO", "BELTRANA EXEMPLO", -60000))
        livro.escolher(doExtrato("BELTRANA EXEMPLO").id, Categorias.DIVISAO)
        assertTrue("\"categoria\":\"Outras entradas\",\"reembolso_de\":\"\",\"sinal\":\"saida\"" in pedido(), pedido())
        assertTrue("\"lancar\":{\"centavos\":60000" in pedido())
        assertFalse("Divis" in pedido())
    }

    @Test fun `o aviso que nao diz se entrou ou saiu vai como saida`() {
        val a = semSinal("30,00", "2027-03-01T10:00")
        assertNotNull(livro.escolher(a, Categorias.DIVISAO))
        assertEquals(ResumoAviso.Sinal.SAIDA, livro.gasto(a)!!.disse)
        assertTrue("\"categoria\":\"Outras entradas\",\"reembolso_de\":\"\",\"sinal\":\"saida\"" in pedido(), "sem isso a devolução somaria no Recebi")
        // Ele tinha dito que entrou, e corrige.
        val b = semSinal("40,00", "2027-03-01T11:00")
        livro.escolher(b, Categorias.E_MEU, disse = ResumoAviso.Sinal.ENTRADA)
        assertNotNull(livro.corrigir(b, Categorias.DIVISAO, "", Alcance.SO_ESTE))
        assertEquals(ResumoAviso.Sinal.SAIDA, livro.gasto(b)!!.sinalCerto)
        assertEquals(emptyList(), livro.lugares, "o título do aviso não é nome de ninguém")
    }

    @Test fun `so o que saiu da conta vai para Divisao, por qualquer caminho`() {
        val c = compra("LOJA EXEMPLO", "10,00", "2027-03-01T09:00")
        val c2 = compra("LOJA EXEMPLO", "12,00", "2027-03-01T09:30")
        val r = recebe("Beltrana Exemplo", "1.500,00", "2027-03-01T10:00")
        val e = chega("Estorno", "Estorno de R$ 77,00 no cartão final #a1b2, em LOJA EXEMPLO.", "2027-03-01T11:00")
        val s = Apoio.id(900)
        assertTrue(livro.lancarSalario(s, 300000, ms("2027-03-01T12:00")))
        // O extrato já trouxe este Pix quando o app lê o aviso dele.
        em("2027-03-05T08:00")
        extrato(500000, l("2027-03-02", "PIX ENVIADO", "BELTRANA EXEMPLO", -60000))
        val repetido = Apoio.id(901)
        livro.acompanhar(listOf(Aviso(repetido, "com.itau", ms("2027-03-02T09:00"), ms("2027-03-02T09:00"), "Feito. Pix enviado", "Você enviou R$ 600,00 para Beltrana Exemplo.")), agora)
        assertTrue(livro.ehRepetido(repetido))

        val antes = conteudo()
        listOf(c, r, e, s, repetido).forEach { id ->
            assertFalse(livro.podeSerDevolucao(listOf(id)))
            assertNull(livro.escolher(id, Categorias.DIVISAO))
            assertNull(livro.escolherCard(listOf(id), Categorias.DIVISAO))
            Alcance.entries.forEach { assertNull(livro.corrigir(id, Categorias.DIVISAO, "", it)) }
        }
        assertNull(livro.escolherCard(listOf(c2, c), Categorias.DIVISAO))
        assertEquals(antes, conteudo(), "nada mudou")

        assertFalse(livro.podeSerDevolucao(emptyList()))
        val bom = doExtrato("BELTRANA EXEMPLO").id
        assertTrue(livro.podeSerDevolucao(listOf(bom)))
        assertFalse(livro.podeSerDevolucao(listOf(bom, c)), "um que não serve basta")
    }

    @Test fun `os Pix do mesmo card vao juntos, e o Desfazer devolve todos`() {
        val a = pix("Beltrana Exemplo", "200,00", "2027-03-01T09:00")
        val b = pix("Beltrana Exemplo", "400,00", "2027-03-01T10:00")
        val antes = conteudo()
        val m = livro.escolherCard(listOf(b, a), Categorias.DIVISAO)
        assertNotNull(m)
        assertEquals(60000L, emDivisao())
        assertTrue(livro.lugares.single().sempre)
        assertTrue(livro.desfazer(m))
        assertEquals(antes, conteudo())
    }

    // ---------- o nome ----------

    @Test fun `o nome que estava em E meu passa a perguntar, e o Desfazer devolve E meu`() {
        val a = pix("Beltrana Exemplo", "100,00", "2027-03-01T09:00")
        livro.corrigir(a, Categorias.E_MEU, "", Alcance.PROXIMOS)
        val b = pix("Beltrana Exemplo", "600,00", "2027-03-02T09:00")
        assertEquals(Categorias.E_MEU, livro.gasto(b)!!.categoria)
        val m = livro.corrigir(b, Categorias.DIVISAO, "", Alcance.SO_ESTE)
        assertNotNull(m)
        assertEquals(Lugar("pix_enviado:beltrana exemplo", "Beltrana Exemplo", "", sempre = true), livro.lugares.single())
        assertEquals(Categorias.E_MEU, livro.gasto(a)!!.categoria, "o outro fica onde estava")
        assertTrue(livro.desfazer(m))
        assertEquals(Categorias.E_MEU to false, livro.lugares.single().let { it.categoria to it.sempre })
        assertEquals(Categorias.E_MEU, livro.gasto(b)!!.categoria)
        assertEquals(Categorias.E_MEU, livro.gasto(pix("Beltrana Exemplo", "50,00", "2027-03-03T09:00"))!!.categoria)
    }

    @Test fun `o proximo Pix nao entra sozinho, e Divisao vem primeiro`() {
        val a = pix("Beltrana Exemplo", "100,00", "2027-03-01T09:00")
        livro.corrigir(a, "Lazer", "", Alcance.PROXIMOS)
        assertFalse(livro.podeLembrar(livro.gasto(a)!!, Categorias.DIVISAO))
        livro.corrigir(pix("Beltrana Exemplo", "600,00", "2027-03-02T09:00"), Categorias.DIVISAO, "", Alcance.PROXIMOS)
        reabrir()
        val c = livro.gasto(pix("Beltrana Exemplo", "700,00", "2027-04-02T09:00"))!!
        assertEquals("", c.categoria)
        assertEquals(listOf(Categorias.DIVISAO, "Lazer"), livro.palpites(c))
    }

    @Test fun `dois nomes nao se misturam`() {
        livro.corrigir(pix("Fulano Exemplo", "20,00", "2027-03-01T09:00"), "Lazer", "", Alcance.PROXIMOS)
        assertNotNull(livro.escolher(pix("Beltrana Exemplo", "600,00", "2027-03-02T09:00"), Categorias.DIVISAO))
        assertEquals("Lazer", livro.gasto(pix("Fulano Exemplo", "30,00", "2027-03-03T09:00"))!!.categoria)
        val outro = livro.gasto(pix("Sicrano Exemplo", "40,00", "2027-03-04T09:00"))!!
        assertFalse(Categorias.DIVISAO in livro.palpites(outro))
        val recebido = livro.gasto(recebe("Beltrana Exemplo", "1.500,00", "2027-03-05T09:00"))!!
        assertFalse(Categorias.DIVISAO in livro.palpites(recebido), "o Pix que ela manda é outra coisa")
    }

    @Test fun `este e os proximos nao leva os que estao em Divisao`() {
        val a = pix("Beltrana Exemplo", "200,00", "2027-03-01T09:00")
        val b = pix("Beltrana Exemplo", "400,00", "2027-03-01T10:00")
        assertNotNull(livro.escolherCard(listOf(b, a), Categorias.DIVISAO))
        val c = pix("Beltrana Exemplo", "30,00", "2027-03-02T09:00")
        assertEquals(emptyList(), livro.osQueACorrecaoLeva(livro.gasto(c)!!))
        assertEquals(0, livro.corrigir(c, "Lazer", "", Alcance.PROXIMOS)!!.juntos)
        assertEquals(60000L, emDivisao())
    }

    @Test fun `o que esta em Divisao nao e oferecido para a fatura`() {
        val a = pix("Beltrana Exemplo", "600,00", "2027-03-25T09:00")
        val b = pix("Loja Virtual", "5,00", "2027-03-26T09:00")
        assertNotNull(livro.escolher(a, Categorias.DIVISAO)); livro.escolher(b, "Casa")
        em("2027-04-01T08:00")
        val c = livro.guardarFatura(null, "Cartão Azul", "2027-04-10", 60000, false, "Compras", agora)!!
        assertEquals(listOf(b), livro.podemSerDaFatura(c).map { it.id })
    }

    // ---------- os totais ----------

    @Test fun `o Livre e o mesmo com o Pix em Divisao, E meu ou Mercado`() {
        fun livreCom(categoria: String, porExtrato: Boolean): Long? {
            novo()
            livro.conferirConta(300000, 10, 0, 0, agora)
            val id = if (porExtrato) {
                em("2027-03-05T08:00")
                extrato(300100, l("2027-03-02", "PIX ENVIADO", "BELTRANA EXEMPLO", -60000))
                doExtrato("BELTRANA EXEMPLO").id
            } else pix("Beltrana Exemplo", "600,00", "2027-03-02T09:00")
            assertNotNull(livro.escolher(id, categoria), categoria)
            reabrir()
            return livro.livre(agora).livre
        }
        listOf(false, true).forEach { porExtrato ->
            listOf(Categorias.DIVISAO, Categorias.E_MEU, "Mercado").forEach { assertEquals(240000L, livreCom(it, porExtrato), "$it, por extrato: $porExtrato") }
        }
    }

    @Test fun `extrato apagado e colocado de novo volta em Divisao`() {
        em("2027-03-05T08:00")
        val linhas = arrayOf(
            l("2027-03-01", "PIX ENVIADO", "BELTRANA EXEMPLO", -20000), l("2027-03-02", "PIX ENVIADO", "BELTRANA EXEMPLO", -40000), l("2027-03-02", "PIX ENVIADO", "FULANO EXEMPLO", -3000),
        )
        extrato(500000, *linhas)
        val dela = livro.todos.filter { it.quem == "BELTRANA EXEMPLO" }.map { it.id }
        assertNotNull(livro.escolherCard(dela, Categorias.DIVISAO))
        assertNotNull(livro.escolher(doExtrato("FULANO EXEMPLO").id, Categorias.DIVISAO))
        livro.apagar(tudo = false, agoraMs = agora); reabrir()
        assertEquals(0L, emDivisao())
        em("2027-03-06T08:00")
        extrato(500000, *linhas); reabrir()
        assertEquals(63000L, emDivisao())
        assertTrue(livro.todos.filter { it.categoria == Categorias.DIVISAO }.all { it.eleEscolheu && !it.entrou })
    }

    @Test fun `o mesmo Pix por aviso e por extrato conta uma vez so`() {
        // O aviso primeiro.
        assertNotNull(livro.escolher(pix("Beltrana Exemplo", "600,00", "2027-03-02T09:00"), Categorias.DIVISAO))
        em("2027-03-05T08:00")
        extrato(500000, l("2027-03-02", "PIX ENVIADO", "BELTRANA EXEMPLO", -60000))
        assertEquals(60000L, emDivisao())
        assertEquals(1, livro.todos.count { it.especie == Especie.PIX_ENVIADO })

        // O extrato primeiro.
        novo(); em("2027-03-05T08:00")
        extrato(500000, l("2027-03-02", "PIX ENVIADO", "BELTRANA EXEMPLO", -60000))
        assertNotNull(livro.escolher(doExtrato("BELTRANA EXEMPLO").id, Categorias.DIVISAO))
        val a = Apoio.id(++n)
        livro.acompanhar(listOf(Aviso(a, "com.itau", ms("2027-03-02T09:00"), ms("2027-03-02T09:00"), "Feito. Pix enviado", "Você enviou R$ 600,00 para Beltrana Exemplo.")), agora)
        assertTrue(livro.ehRepetido(a))
        assertEquals(60000L, emDivisao())
    }

    // ---------- as frases ----------

    @Test fun `as frases dizem que nao conta no Gastei e sai do Recebi`() {
        fun card(vararg v: Long) = CardDeGastos(v.mapIndexed { i, c -> Gasto("g$i", agora, Especie.PIX_ENVIADO, ResumoAviso.Sinal.SAIDA, c, "Beltrana Exemplo") })
        assertEquals("R$ 600,00 foram para Divisão. Não contam no Gastei e saem do Recebi.", TextosDosCards.depois(card(60000), Categorias.DIVISAO, "", aprendeu = true))
        assertEquals("3 Pix foram para Divisão. Não contam no Gastei e saem do Recebi.", TextosDosCards.depois(card(10000, 20000, 30000), Categorias.DIVISAO, "", aprendeu = false))
        assertEquals(
            "Os 3 foram devolução?" to "São 3 Pix para Beltrana Exemplo, R$ 600,00 no total. Não contam no Gastei e saem do Recebi.",
            TextosDosCards.confirmar(card(10000, 20000, 30000), Categorias.DIVISAO),
        )
    }
}
