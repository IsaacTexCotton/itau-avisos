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

    // ---------- as que já têm outra categoria ----------

    private fun outras(vararg ids: String) = livro.outrasParaDivisao(ids.toList()).map { it.id }
    private fun categoria(id: String) = livro.gasto(id)!!.categoria
    private fun lugar(nome: String) = livro.lugares.single { it.nome == nome }.let { it.categoria to it.sempre }
    private fun mandar() = livro.marcarEnviadas(livro.paraEnviar(200))

    @Test fun `as antigas aparecem em qualquer categoria, da mais nova a mais velha`() {
        val meu = pix("Beltrana Exemplo", "100,00", "2027-01-10T09:00"); livro.escolher(meu, Categorias.E_MEU)
        val g1 = pix("Beltrana Exemplo", "20,00", "2027-02-02T09:00")
        val g2 = pix("Beltrana Exemplo", "30,00", "2027-02-03T09:00")
        assertNotNull(livro.escolherCard(listOf(g2, g1), Categorias.IGNORAR))
        val mercado = pix("BELTRANA EXEMPLO", "40,00", "2027-02-20T09:00"); livro.escolher(mercado, "Mercado")
        // Estes ficam de fora: já em Divisão, em Fatura, sem categoria, de outra pessoa, e o que não é Pix enviado.
        livro.escolher(pix("Beltrana Exemplo", "50,00", "2027-02-21T09:00"), Categorias.DIVISAO)
        val pagou = pix("Beltrana Exemplo", "60,00", "2027-02-22T09:00")
        assertNotNull(livro.pagarFatura(listOf(pagou), livro.guardarFatura(null, "Cartão Azul", "2027-03-05", 6000, false, "Compras", agora)!!))
        livro.escolher(pix("Fulano Exemplo", "70,00", "2027-02-23T09:00"), Categorias.E_MEU)
        livro.escolher(recebe("Beltrana Exemplo", "80,00", "2027-02-24T09:00"), Categorias.OUTRAS_ENTRADAS)
        livro.escolher(compra("BELTRANA EXEMPLO", "90,00", "2027-02-25T09:00"), "Mercado")
        pix("Beltrana Exemplo", "15,00", "2027-02-26T09:00")
        val hoje = pix("Beltrana Exemplo", "600,00", "2027-03-01T09:00"); livro.escolher(hoje, Categorias.DIVISAO)
        reabrir()
        assertEquals(listOf(mercado, g2, g1, meu), outras(hoje))
        assertEquals(emptyList(), outras(), "sem escolha não há nome")
    }

    @Test fun `o aviso que o extrato ja trazia nao aparece entre as antigas`() {
        em("2027-03-05T08:00")
        extrato(500000, l("2027-03-02", "PIX ENVIADO", "BELTRANA EXEMPLO", -60000))
        val linha = doExtrato("BELTRANA EXEMPLO").id; livro.escolher(linha, Categorias.E_MEU)
        val a = Apoio.id(++n)
        livro.acompanhar(listOf(Aviso(a, "com.itau", ms("2027-03-02T09:00"), ms("2027-03-02T09:00"), "Feito. Pix enviado", "Você enviou R$ 600,00 para Beltrana Exemplo.")), agora)
        assertTrue(livro.ehRepetido(a))
        val hoje = pix("Beltrana Exemplo", "50,00", "2027-03-06T09:00"); livro.escolher(hoje, Categorias.DIVISAO)
        assertEquals(listOf(linha), outras(hoje))
        assertNull(livro.passarParaDivisao(listOf(linha, a)))
        assertEquals(Categorias.E_MEU, categoria(linha))
    }

    @Test fun `o nome cortado no extrato e a mesma pessoa, e nome vazio nao e ninguem`() {
        val cheio = pix("Beltrana Exemplo Inventada", "100,00", "2027-02-10T09:00"); livro.escolher(cheio, Categorias.E_MEU)
        val escondido = pix("***.123.456-**", "30,00", "2027-02-11T09:00"); livro.escolher(escondido, Categorias.E_MEU)
        val escondido2 = pix("***.123.456-**", "35,00", "2027-02-11T10:00"); livro.escolher(escondido2, Categorias.DIVISAO)
        // Sem nenhuma letra de a a z: comparado por palavras, seria igual a todo mundo.
        val outroAlfabeto = pix("Ωμέγα", "40,00", "2027-02-12T09:00"); livro.escolher(outroAlfabeto, Categorias.E_MEU)
        em("2027-03-05T08:00")
        extrato(500000, l("2027-03-02", "PIX ENVIADO", "BELTRANA EXEMPLO INV", -60000), l("2027-03-02", "PIX ENVIADO", "", -2000), l("2027-03-03", "PIX ENVIADO", "", -3000))
        val semNome = livro.todos.filter { it.importadoMs > 0 && it.quem.isEmpty() && it.especie == Especie.PIX_ENVIADO }.map { it.id }
        assertEquals(2, semNome.size)
        assertNotNull(livro.escolher(semNome[0], Categorias.E_MEU)); assertNotNull(livro.escolher(semNome[1], Categorias.DIVISAO))
        val cortado = doExtrato("BELTRANA EXEMPLO INV").id; livro.escolher(cortado, Categorias.DIVISAO)
        assertEquals(listOf(cheio), outras(cortado))
        assertEquals(emptyList(), outras(semNome[1]))
        assertEquals(emptyList(), outras(escondido2))
        val outro2 = pix("Ωμέγα", "45,00", "2027-03-06T09:00"); livro.escolher(outro2, Categorias.DIVISAO)
        assertEquals(listOf(outroAlfabeto), outras(outro2), "o nome igual vale em qualquer alfabeto")
    }

    @Test fun `vista uma vez nao volta, e volta quando ha uma nova`() {
        val a = pix("Beltrana Exemplo", "100,00", "2027-02-10T09:00"); livro.escolher(a, Categorias.E_MEU)
        val b = pix("Beltrana Exemplo", "200,00", "2027-02-11T09:00"); livro.escolher(b, "Lazer")
        val x = pix("Beltrana Exemplo", "600,00", "2027-03-01T09:00"); livro.escolher(x, Categorias.DIVISAO)
        livro.viuParaDivisao(outras(x).take(1)); reabrir()
        assertEquals(listOf(b, a), outras(x), "falta ver uma, e a janela mostra todas")
        livro.viuParaDivisao(outras(x)); livro.limpar(agora); reabrir()
        assertEquals(emptyList(), outras(x))
        assertTrue("divisao-vista\t${a.take(16)}\n" in livro.paraTexto(), "só o começo do código, sem o nome")
        val c = pix("Beltrana Exemplo", "300,00", "2027-03-02T09:00"); livro.escolher(c, "Casa")
        assertEquals(listOf(c, b, a), outras(x))
    }

    @Test fun `o que ele ja viu sai do caderno com o gasto, e em Apagar tudo`() {
        fun vistas() = livro.paraTexto().lines().count { it.startsWith("divisao-vista") }
        val a = pix("Beltrana Exemplo", "100,00", "2027-02-10T09:00"); livro.escolher(a, Categorias.E_MEU)
        val b = pix("Beltrana Exemplo", "200,00", "2027-03-01T09:00"); livro.escolher(b, Categorias.E_MEU)
        livro.viuParaDivisao(listOf(b, a)); mandar()
        em("2027-04-15T08:00"); livro.limpar(agora)
        assertNull(livro.gasto(a))
        assertEquals(1, vistas())
        livro.apagar(tudo = true, agoraMs = agora)
        assertEquals(0, vistas())
    }

    @Test fun `apagar so o extrato e desfazer nao faz a janela voltar`() {
        em("2027-03-05T08:00")
        extrato(500000, l("2027-03-02", "PIX ENVIADO", "BELTRANA EXEMPLO", -60000))
        val linha = doExtrato("BELTRANA EXEMPLO").id; livro.escolher(linha, Categorias.E_MEU)
        val x = pix("Beltrana Exemplo", "50,00", "2027-03-06T09:00"); livro.escolher(x, Categorias.DIVISAO)
        assertEquals(listOf(linha), outras(x))
        livro.viuParaDivisao(listOf(linha))
        livro.apagar(tudo = false, agoraMs = agora); livro.limpar(agora); reabrir()
        assertTrue(livro.desfazerApagar(agora) > 0)
        assertEquals(Categorias.E_MEU, categoria(linha))
        assertEquals(emptyList(), outras(x))
    }

    @Test fun `passar as antigas acerta meses diferentes de uma vez, e o Desfazer devolve cada uma`() {
        val meu = pix("Beltrana Exemplo", "100,00", "2027-01-10T09:00"); livro.corrigir(meu, Categorias.E_MEU, "", Alcance.PROXIMOS)
        val g1 = pix("Fulano Exemplo", "20,00", "2027-02-02T09:00")
        val g2 = pix("Fulano Exemplo", "30,00", "2027-02-03T09:00")
        livro.escolherCard(listOf(g2, g1), Categorias.IGNORAR)
        val mercado = pix("Fulano Exemplo", "40,00", "2027-02-20T09:00"); livro.corrigir(mercado, "Mercado", "", Alcance.PROXIMOS)
        val lazer = pix("Sicrano Exemplo", "45,00", "2027-02-21T09:00"); livro.corrigir(lazer, "Lazer", "", Alcance.SO_ESTE)
        mandar()
        val antes = conteudo()
        val m = livro.passarParaDivisao(listOf(mercado, g1, meu, lazer))
        assertNotNull(m)
        assertEquals(3, m.juntos)
        assertEquals(mercado, m.gastoQueFoi.id)
        assertEquals(20500L, emDivisao())
        assertTrue(listOf(mercado, g1, meu, lazer).all { livro.gasto(it)!!.eleEscolheu })
        listOf("Beltrana Exemplo", "Fulano Exemplo", "Sicrano Exemplo").forEach { assertEquals("" to true, lugar(it), it) }
        assertEquals(4, livro.paraEnviar(50).size, "o script recebe as quatro")
        assertTrue(livro.desfazer(m))
        assertEquals(antes, conteudo())
        assertEquals(Categorias.E_MEU to false, lugar("Beltrana Exemplo"))
        assertEquals("Mercado" to false, lugar("Fulano Exemplo"))
        assertTrue(livro.lugares.none { it.nome == "Sicrano Exemplo" })
    }

    @Test fun `o Desfazer nao mexe no nome que ele mudou depois`() {
        val a = pix("Beltrana Exemplo", "100,00", "2027-02-10T09:00"); livro.corrigir(a, Categorias.E_MEU, "", Alcance.PROXIMOS)
        val b = pix("Beltrana Exemplo Inventada", "200,00", "2027-02-11T09:00"); livro.corrigir(b, "Lazer", "", Alcance.PROXIMOS)
        val m = livro.passarParaDivisao(listOf(a, b))
        assertNotNull(m)
        val c = pix("Beltrana Exemplo Inventada", "30,00", "2027-02-12T09:00"); livro.corrigir(c, "Casa", "", Alcance.PROXIMOS)
        assertTrue(livro.desfazer(m))
        assertEquals(listOf(Categorias.E_MEU, "Lazer", "Casa"), listOf(a, b, c).map { categoria(it) })
        assertEquals(Categorias.E_MEU to false, lugar("Beltrana Exemplo"))
        assertEquals("Casa" to false, lugar("Beltrana Exemplo Inventada"))
    }

    @Test fun `o nome completo tambem passa a perguntar quando a escolha foi no nome cortado do extrato`() {
        val cheio = pix("Beltrana Exemplo Inventada", "100,00", "2027-02-10T09:00"); livro.corrigir(cheio, Categorias.E_MEU, "", Alcance.PROXIMOS)
        em("2027-03-05T08:00")
        extrato(500000, l("2027-03-02", "PIX ENVIADO", "BELTRANA EXEMPLO INV", -60000))
        val cortado = doExtrato("BELTRANA EXEMPLO INV").id; livro.escolher(cortado, Categorias.DIVISAO)
        assertNotNull(livro.passarParaDivisao(outras(cortado)))
        reabrir()
        assertEquals("" to true, lugar("Beltrana Exemplo Inventada"))
        assertEquals("", categoria(pix("Beltrana Exemplo Inventada", "50,00", "2027-03-06T09:00")))
    }

    @Test fun `antiga passada continua em Divisao com o extrato apagado e colocado de novo`() {
        em("2027-03-05T08:00")
        val linhas = arrayOf(l("2027-03-01", "PIX ENVIADO", "BELTRANA EXEMPLO", -20000), l("2027-03-02", "PIX ENVIADO", "BELTRANA EXEMPLO", -40000), l("2027-03-02", "PIX ENVIADO", "FULANO EXEMPLO", -3000))
        extrato(500000, *linhas)
        livro.todos.filter { it.especie == Especie.PIX_ENVIADO }.forEach { livro.escolher(it.id, "Mercado") }
        val (umaSo, duas) = livro.todos.filter { it.especie == Especie.PIX_ENVIADO }.partition { it.quem == "FULANO EXEMPLO" }
        assertNotNull(livro.passarParaDivisao(umaSo.map { it.id })); assertNotNull(livro.passarParaDivisao(duas.map { it.id }))
        livro.apagar(tudo = false, agoraMs = agora); reabrir()
        assertEquals(0L, emDivisao())
        em("2027-03-06T08:00"); extrato(500000, *linhas); reabrir()
        assertEquals(63000L, emDivisao())
    }

    @Test fun `se uma nao serve, nenhuma muda`() {
        val a = pix("Beltrana Exemplo", "100,00", "2027-02-10T09:00"); livro.escolher(a, Categorias.E_MEU)
        val compra = compra("LOJA EXEMPLO", "50,00", "2027-02-11T09:00"); livro.escolher(compra, "Mercado")
        val espera = pix("Fulano Exemplo", "20,00", "2027-02-12T09:00")
        val ja = pix("Sicrano Exemplo", "30,00", "2027-02-13T09:00"); livro.escolher(ja, Categorias.DIVISAO)
        val pagou = pix("Loja Virtual", "60,00", "2027-02-22T09:00")
        assertNotNull(livro.pagarFatura(listOf(pagou), livro.guardarFatura(null, "Cartão Azul", "2027-03-05", 6000, false, "Compras", agora)!!))
        val antes = conteudo()
        listOf(compra, espera, ja, pagou, "nao-existe").forEach { assertNull(livro.passarParaDivisao(listOf(a, it))) }
        assertNull(livro.passarParaDivisao(emptyList()))
        assertEquals(antes, conteudo())
        assertNotNull(livro.passarParaDivisao(listOf(a, a)), "marcada duas vezes é uma só")
        assertEquals(13000L, emDivisao())
    }

    // ---------- quanto foi devolvido ----------

    @Test fun `os numeros ja tem a escolha dez minutos depois da ultima mudanca`() {
        val minuto = 60_000L
        assertTrue(livro.numerosJaTem(agora), "sem escolha nenhuma")
        livro.escolher(pix("Beltrana Exemplo", "600,00", "2027-03-01T09:00"), Categorias.DIVISAO)
        assertFalse(livro.numerosJaTem(agora + 600 * minuto), "ainda não foi mandada")
        mandar()
        assertFalse(livro.numerosJaTem(agora - minuto), "buscados antes da escolha")
        assertFalse(livro.numerosJaTem(agora + 10 * minuto - 1))
        assertTrue(livro.numerosJaTem(agora + 10 * minuto))

        // As linhas de fatura também mudam os totais do script.
        em("2027-03-02T09:00")
        livro.guardarFatura(null, "Cartão Azul", "2027-03-05", 6000, false, "Compras", agora); reabrir()
        assertFalse(livro.numerosJaTem(agora + 600 * minuto))
        mandar()
        assertFalse(livro.numerosJaTem(agora + 9 * minuto))
        assertTrue(livro.numerosJaTem(agora + 10 * minuto))

        // E as ordens de Ignorar do que ele apagou.
        em("2027-03-03T09:00")
        livro.apagar(tudo = true, agoraMs = agora)
        assertFalse(livro.numerosJaTem(agora + 600 * minuto))
        mandar()
        assertFalse(livro.numerosJaTem(agora + 9 * minuto))
        assertTrue(livro.numerosJaTem(agora + 10 * minuto + 1), "cada mudança do mesmo instante tem a sua vez, 1 ms depois da outra")
    }

    @Test fun `escolhida sem internet, os numeros buscados antes do envio nao tem a escolha`() {
        em("2027-03-01T08:00")
        livro.escolher(pix("Beltrana Exemplo", "600,00", "2027-03-01T08:00"), Categorias.DIVISAO)
        em("2027-03-01T09:05"); mandar(); reabrir()
        assertFalse(livro.numerosJaTem(ms("2027-03-01T09:00")), "a busca foi antes do envio")
        assertFalse(livro.numerosJaTem(ms("2027-03-01T09:14")), "o script ainda leva uns minutos")
        assertTrue(livro.numerosJaTem(ms("2027-03-01T09:15")))
        em("2027-03-01T10:00"); livro.marcarEnviadas(emptyList()); reabrir()
        assertTrue(livro.numerosJaTem(ms("2027-03-01T10:00")), "um envio em que nada foi aceito não muda a conta")
        assertTrue("envio-ms\t${ms("2027-03-01T09:05")}\n" in livro.paraTexto())
    }

    @Test fun `a frase das antigas diz para onde foram e o que muda`() {
        val a = pix("Beltrana Exemplo", "550,00", "2027-02-10T09:00"); livro.escolher(a, Categorias.E_MEU)
        val b = pix("Beltrana Exemplo", "48,00", "2027-02-11T09:00"); livro.escolher(b, "Restaurante")
        val c = pix("Beltrana Exemplo", "50,00", "2027-02-12T09:00"); livro.escolher(c, "Restaurante")
        assertEquals("R$ 550,00 foram para Divisão. Não contam no Gastei e saem do Recebi.", TextosDosCards.passaram(livro.passarParaDivisao(listOf(a))!!))
        assertEquals("2 Pix foram para Divisão. Não contam no Gastei e saem do Recebi.", TextosDosCards.passaram(livro.passarParaDivisao(listOf(b, c))!!))
    }

    @Test fun `devolvido conta o que ja saiu da lista aos 60 dias, e nao conta o de fora do periodo`() {
        val a = pix("Beltrana Exemplo", "100,00", "2027-03-01T00:00"); livro.escolher(a, Categorias.DIVISAO)
        val b = pix("Beltrana Exemplo", "200,00", "2027-03-31T09:00"); livro.escolher(b, Categorias.DIVISAO)
        livro.escolher(pix("Beltrana Exemplo", "5,00", "2027-02-28T23:59"), Categorias.DIVISAO)
        livro.escolher(pix("Beltrana Exemplo", "7,00", "2027-03-31T10:00"), Categorias.E_MEU)
        livro.escolher(pix("Beltrana Exemplo", "9,00", "2027-04-01T00:00"), Categorias.DIVISAO)
        fun marco() = livro.devolvido(ms("2027-03-01T00:00"), ms("2027-03-31T09:00"))
        assertEquals(30000L, marco(), "o começo e o fim contam")
        mandar(); em("2027-05-15T08:00"); livro.limpar(agora); reabrir()
        assertNull(livro.gasto(a)); assertNotNull(livro.gasto(b))
        assertEquals(30000L, marco())
        assertEquals(20000L, livro.devolvido(ms("2027-03-01T00:01"), ms("2027-03-31T09:00")))
    }

    @Test fun `devolvido conta uma vez o Pix que veio pelo aviso e pelo extrato`() {
        em("2027-03-05T08:00")
        extrato(500000, l("2027-03-02", "PIX ENVIADO", "BELTRANA EXEMPLO", -60000))
        assertNotNull(livro.escolher(doExtrato("BELTRANA EXEMPLO").id, Categorias.DIVISAO))
        val a = Apoio.id(++n)
        livro.acompanhar(listOf(Aviso(a, "com.itau", ms("2027-03-02T09:00"), ms("2027-03-02T09:00"), "Feito. Pix enviado", "Você enviou R$ 600,00 para Beltrana Exemplo.")), agora)
        // Mesmo que o caderno traga o repetido em Divisão.
        val linha = livro.paraTexto().lines().single { it.startsWith("gasto\t$a\t") }
        fun b64(s: String) = java.util.Base64.getEncoder().encodeToString(s.toByteArray())
        livro = LivroCategorias.deTexto(livro.paraTexto().replace(linha, linha.replace(b64(Categorias.IGNORAR), b64(Categorias.DIVISAO))))
        assertEquals(Categorias.DIVISAO, categoria(a)); assertTrue(livro.ehRepetido(a))
        assertEquals(60000L, livro.devolvido(0, agora))
    }

    @Test fun `o caderno de antes, sem a linha nova, abre igual`() {
        val a = pix("Beltrana Exemplo", "100,00", "2027-02-10T09:00"); livro.escolher(a, Categorias.E_MEU)
        val x = pix("Beltrana Exemplo", "600,00", "2027-03-01T09:00"); livro.escolher(x, Categorias.DIVISAO)
        livro.viuParaDivisao(listOf(a))
        val linhas = livro.paraTexto().lines()
        val velho = linhas.filterNot { it.startsWith("divisao-") }
        assertEquals(linhas.size - 1, velho.size)
        val antes = conteudo()
        livro = LivroCategorias.deTexto(velho.joinToString("\n")); livro.relogio = { agora }
        assertEquals(antes, conteudo())
        assertEquals(listOf(a), outras(x), "não sabe que ele já viu: pergunta")
    }

    // ---------- o que a revisão achou ----------

    @Test fun `desfazer uma devolucao nao faz o nome entrar sozinho se outra ficou`() {
        val a = pix("Beltrana Exemplo", "48,00", "2027-03-01T09:00")
        livro.corrigir(pix("Beltrana Exemplo", "10,00", "2027-03-01T09:10"), Categorias.E_MEU, "", Alcance.PROXIMOS)
        livro.devolver(a)
        val m = livro.escolherCard(listOf(a), Categorias.DIVISAO)!!
        val b = pix("Beltrana Exemplo", "600,00", "2027-03-02T10:00")
        assertNotNull(livro.escolher(b, Categorias.DIVISAO))
        assertTrue(livro.desfazer(m))
        reabrir()
        assertEquals("" to Categorias.DIVISAO, livro.gasto(a)!!.categoria to livro.gasto(b)!!.categoria)
        assertEquals("", livro.gasto(pix("Beltrana Exemplo", "580,00", "2027-04-02T09:00"))!!.categoria, "a próxima tem de perguntar")
    }

    @Test fun `desfazer a unica devolucao devolve o que o nome lembrava`() {
        val a = pix("Beltrana Exemplo", "48,00", "2027-03-01T09:00")
        livro.corrigir(pix("Beltrana Exemplo", "10,00", "2027-03-01T09:10"), Categorias.E_MEU, "", Alcance.PROXIMOS)
        livro.devolver(a)
        assertTrue(livro.desfazer(livro.escolherCard(listOf(a), Categorias.DIVISAO)!!))
        assertEquals(Categorias.E_MEU, livro.gasto(pix("Beltrana Exemplo", "580,00", "2027-04-02T09:00"))!!.categoria)
    }

    @Test fun `desfazer nao esquece a regra que ele deu depois de uma devolucao antiga`() {
        livro.escolher(pix("Beltrana Exemplo", "48,00", "2027-02-20T09:00"), Categorias.DIVISAO)
        livro.corrigir(pix("Beltrana Exemplo", "10,00", "2027-02-21T09:00"), Categorias.E_MEU, "", Alcance.PROXIMOS)
        val c = pix("Beltrana Exemplo", "70,00", "2027-03-01T09:00"); livro.devolver(c)
        val antes = livro.lugares
        assertTrue(livro.desfazer(livro.escolherCard(listOf(c), Categorias.DIVISAO)!!))
        assertEquals(antes, livro.lugares)
        assertEquals(Categorias.E_MEU, livro.gasto(pix("Beltrana Exemplo", "80,00", "2027-03-02T09:00"))!!.categoria)
    }

    @Test fun `desfazer a antiga e depois a nova devolve o que o nome lembrava`() {
        em("2027-02-27T08:00"); extrato(500000, l("2027-02-12", "PIX ENVIADO", "BELTRANA EXEMPLO", -7000))
        val antiga = doExtrato("BELTRANA EXEMPLO").id; livro.escolher(antiga, Categorias.E_MEU)
        livro.corrigir(pix("Beltrana Exemplo", "10,00", "2027-02-28T09:00"), Categorias.E_MEU, "", Alcance.PROXIMOS)
        val a = pix("Beltrana Exemplo", "48,00", "2027-03-01T09:00"); livro.devolver(a)
        val antes = conteudo()
        val nova = livro.escolherCard(listOf(a), Categorias.DIVISAO)!!; val passou = livro.passarParaDivisao(listOf(antiga))!!
        assertTrue(livro.desfazer(passou)); reabrir(); assertTrue(livro.desfazer(nova))
        assertEquals(antes, conteudo())
    }

    @Test fun `o aviso que chega depois de apagar o extrato da devolucao tambem pergunta`() {
        livro.corrigir(pix("Beltrana Exemplo Inventada", "10,00", "2027-02-20T09:00"), Categorias.E_MEU, "", Alcance.PROXIMOS)
        em("2027-03-05T08:00")
        extrato(500000, l("2027-03-02", "PIX ENVIADO", "BELTRANA EXEMPLO INV", -60000))
        livro.escolher(doExtrato("BELTRANA EXEMPLO INV").id, Categorias.DIVISAO)
        livro.apagar(false, agoraMs = agora)
        val aviso = Apoio.id(77)
        livro.acompanhar(listOf(Aviso(aviso, "com.itau", ms("2027-03-02T09:00"), ms("2027-03-02T09:00"), "Feito. Pix enviado", "Você enviou R$ 600,00 para Beltrana Exemplo Inventada.")), agora)
        assertEquals("", livro.gasto(aviso)!!.categoria)
    }

    @Test fun `apagar o extrato de uma devolucao com o nome cortado deixa o aviso nos cards`() {
        livro.corrigir(pix("Beltrana Exemplo Inventada", "10,00", "2027-02-20T09:00"), Categorias.E_MEU, "", Alcance.PROXIMOS)
        em("2027-03-05T08:00")
        extrato(500000, l("2027-03-02", "PIX ENVIADO", "BELTRANA EXEMPLO INV", -60000))
        livro.escolher(doExtrato("BELTRANA EXEMPLO INV").id, Categorias.DIVISAO)
        val aviso = Apoio.id(77)
        livro.acompanhar(listOf(Aviso(aviso, "com.itau", ms("2027-03-02T09:00"), ms("2027-03-02T09:00"), "Feito. Pix enviado", "Você enviou R$ 600,00 para Beltrana Exemplo Inventada.")), agora)
        assertTrue(livro.ehRepetido(aviso))
        livro.apagar(false, agoraMs = agora)
        assertEquals("", livro.gasto(aviso)!!.categoria, "entraria calado em É meu")
        livro.desfazerApagar(agora)
        assertTrue(livro.ehRepetido(aviso)); assertEquals(60000L, emDivisao())
        assertNotNull(livro.contarTambem(aviso))
        assertEquals("", livro.gasto(aviso)!!.categoria, "são dois gastos: o segundo também pergunta")
    }

    @Test fun `so Pix enviado aparece entre as antigas`() {
        em("2027-03-02T08:00")
        extrato(500000, l("2027-02-12", "PAGAMENTO", "BELTRANA EXEMPLO", -4000), l("2027-02-13", "PIX ENVIADO", "BELTRANA EXEMPLO", -7000))
        val outro = livro.todos.single { it.centavos == 4000L }; val antiga = livro.todos.single { it.centavos == 7000L }
        assertFalse(outro.especie == Especie.PIX_ENVIADO)
        assertNotNull(livro.escolher(outro.id, "Casa")); assertNotNull(livro.escolher(antiga.id, "Casa"))
        val a = pix("Beltrana Exemplo", "600,00", "2027-03-02T09:00")
        livro.escolher(a, Categorias.DIVISAO)
        assertEquals(listOf(antiga.id), livro.outrasParaDivisao(listOf(a)).map { it.id })
        assertNull(livro.passarParaDivisao(listOf(outro.id)))
    }
}
