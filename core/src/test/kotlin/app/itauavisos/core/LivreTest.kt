package app.itauavisos.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** O Livre para gastar: na conta, menos o que falta das faturas. Tudo inventado. */
class LivreTest {
    private var livro = LivroCategorias()
    private var agora = ms("2027-03-01T08:00")
    private var n = 0

    init { livro.comecarEm(ms("2027-01-01T00:00")); livro.relogio = { agora } }

    private fun ms(q: String) = Horas.paraMs("$q:00-03:00")
    private fun em(q: String) { agora = ms(q) }
    /** Grava e lê de novo, como o celular faz a cada mudança. */
    private fun reabrir() { livro = LivroCategorias.deTexto(livro.paraTexto()); livro.relogio = { agora } }
    private fun painel(): PainelLivre { reabrir(); return livro.livre(agora) }
    private fun livre() = painel().livre
    /** Na conta menos todas as faturas, até as que só descontam quando o mês virar. */
    private fun comTodas() = painel().let { p -> p.livre?.let { p.naConta - p.faturas } }
    private fun digita(saldo: Long, fechada: Long? = 0, aberta: Long? = 0, vence: Int? = 10) = livro.conferirConta(saldo, vence, fechada, aberta, agora)

    private fun chega(titulo: String, texto: String, q: String): String {
        em(q)
        val id = Apoio.id(++n)
        livro.acompanhar(listOf(Aviso(id, "com.itau", agora, agora, titulo, texto)), agora)
        return id
    }
    private fun pix(nome: String, valor: String, q: String) = chega("Feito. Pix enviado", "Você enviou R$ $valor para $nome.", q)
    private fun recebe(nome: String, valor: String, q: String) = chega("Pix recebido", "Você recebeu um Pix de R$ $valor de $nome.", q)
    private fun compra(loja: String, valor: String, q: String) = chega("Compra aprovada", "Compra de R$ $valor aprovada no cartão final #a1b2, em $loja.", q)
    private fun l(data: String, tipo: String, desc: String, centavos: Long) = LinhaExtrato(data, tipo, desc, centavos)

    /** Um extrato em que tudo bate: os saldos saem de [antes] e das linhas. */
    private fun extrato(antes: Long, vararg linhas: LinhaExtrato, naoLidas: Int = 0, marcar: (ItemExtrato) -> Boolean = { it.marcado }): PlanoExtrato {
        val lista = listOf(l("2027-02-01", "TARIFA", "PACOTE EXEMPLO", -100)) + linhas
        val dias = lista.map { it.dia }.distinct().sorted()
        val saldos = dias.associateWith { d -> antes + lista.filter { it.dia <= d }.sumOf { it.centavos } } + ("2027-01-31" to antes)
        val p = PlanoExtrato.montar(Extrato(lista, saldos, 0, naoLidas), livro, agora)
        livro.importar(p.itens, p.itens.filter(marcar).map { it.gasto.id }.toSet(), agora, emptySet(), p.cobertura, p.paraSaldo)
        return p
    }
    private fun fatura(total: Long, vence: String = "2027-04-10", comResto: Boolean = false, codigo: String? = null) =
        livro.guardarFatura(codigo, "Cartão Azul", vence, total, comResto, "Compras", agora)!!

    // ---------- na conta ----------

    @Test fun `antes de digitar nao ha numero nenhum`() {
        pix("Marina Exemplo", "50,00", "2027-03-01T09:00")
        val p = painel()
        assertNull(p.digitado); assertNull(p.livre)
        assertFalse(p.confira)
    }

    @Test fun `o saldo digitado desconta o que sai e soma o que entra depois dele`() {
        pix("Marina Exemplo", "50,00", "2027-03-01T07:00")
        em("2027-03-01T08:00"); digita(100000)
        assertEquals(100000L, livre())
        pix("Marina Exemplo", "50,00", "2027-03-01T09:00")
        recebe("Joao Exemplo", "20,00", "2027-03-01T10:00")
        assertEquals(97000L, livre())
    }

    @Test fun `conta no limite mostra o numero negativo`() {
        digita(-15000)
        assertEquals(-15000L, livre())
    }

    @Test fun `nenhuma categoria mexe no saldo, nem Ignorar, nem desfazer, nem devolver`() {
        digita(100000)
        val id = pix("Marina Exemplo", "50,00", "2027-03-01T09:00")
        for (c in listOf("Mercado", Categorias.E_MEU, Categorias.IGNORAR)) {
            val m = livro.escolher(id, c)!!
            assertEquals(95000L, livro.livre(agora).livre, c)
            livro.desfazer(m)
            assertEquals(95000L, livro.livre(agora).livre)
        }
        livro.escolher(id, "Mercado"); livro.corrigir(id, "Lazer", "", Alcance.PROXIMOS); livro.devolver(id)
        assertEquals(95000L, livre())
    }

    @Test fun `entrada que ele ignorou nao soma, e a saida ignorada continua descontando`() {
        digita(100000)
        livro.escolher(recebe("Joao Exemplo", "20,00", "2027-03-01T10:00"), Categorias.IGNORAR)
        assertEquals(100000L, livre())
    }

    @Test fun `aviso que nao diz se entrou ou saiu desconta ate ele responder`() {
        digita(100000)
        val id = chega("Movimento na conta", "Movimento de R$ 30,00 na sua conta.", "2027-03-01T10:00")
        assertEquals(97000L, livre())
        livro.escolher(id, Categorias.OUTRAS_ENTRADAS)
        assertEquals(103000L, livre())
        livro.corrigir(id, Categorias.IGNORAR, "", Alcance.SO_ESTE)
        assertEquals(100000L, livre(), "não era movimento nenhum")
    }

    @Test fun `salario lancado a mao so soma se for de depois do dia digitado`() {
        digita(100000)
        assertTrue(livro.lancarSalario(Apoio.id(900), 300000, ms("2027-03-01T12:00")))
        assertEquals(100000L, livre(), "do mesmo dia: pode já estar no saldo que ele viu")
        em("2027-03-05T13:00")
        livro.lancarSalario(Apoio.id(901), 300000, ms("2027-03-05T12:00"))
        assertEquals(400000L, livre())
    }

    @Test fun `depois de 60 dias o gasto sai da lista e continua no saldo`() {
        digita(100000)
        livro.escolher(pix("Marina Exemplo", "50,00", "2027-03-01T09:00"), "Mercado")
        em("2027-03-01T10:00")
        livro.marcarEnviadas(livro.paraEnviar(50))
        em("2027-05-05T10:00"); livro.limpar(agora)
        assertEquals(0, livro.todos.size)
        assertEquals(95000L, painel().naConta)
    }

    @Test fun `apagar tudo leva o saldo, e o Desfazer devolve`() {
        digita(100000, 5000, 1000)
        pix("Marina Exemplo", "50,00", "2027-03-01T09:00")
        assertTrue(livro.apagar(tudo = true, agoraMs = agora)!!.temSaldo)
        assertNull(painel().digitado)
        livro.desfazerApagar(agora)
        assertEquals(89000L, comTodas())
    }

    @Test fun `so o saldo digitado ja e coisa para apagar`() {
        digita(100000)
        assertNotNull(livro.apagar(tudo = true, agoraMs = agora))
        assertNull(painel().digitado)
    }

    @Test fun `o relogio que voltou pede para conferir`() {
        digita(100000)
        em("2027-02-20T08:00")
        assertTrue(painel().confira)
    }

    // ---------- extrato ----------

    @Test fun `o extrato confere o saldo e o aviso que ele ja traz nao desconta de novo`() {
        digita(100000)
        pix("Marina Exemplo", "50,00", "2027-03-02T09:00")
        em("2027-03-20T09:00")
        extrato(200100, l("2027-03-02", "PIX ENVIADO", "MARINA EXEMPLO", -5000), l("2027-03-18", "BOLETO PAGO", "ESCOLA EXEMPLO", -30000), l("2027-03-19", "COMPRA DÉBITO", "PADARIA EXEMPLO", -1000))
        assertEquals(164000L, painel().naConta)
        pix("Marina Exemplo", "10,00", "2027-03-20T10:00")
        assertEquals(163000L, painel().naConta)
    }

    @Test fun `saida que o extrato ainda nao trouxe continua descontando`() {
        digita(100000)
        pix("Marina Exemplo", "50,00", "2027-03-19T22:00")
        em("2027-03-20T09:00")
        extrato(200100, l("2027-03-18", "TARIFA", "PACOTE EXEMPLO", -100), l("2027-03-19", "TARIFA", "PACOTE EXEMPLO", -100))
        assertEquals(194800L, painel().naConta)
    }

    @Test fun `extrato perto do dia digitado mostra o menor dos dois`() {
        em("2027-03-15T08:00"); digita(100000)
        em("2027-03-17T09:00")
        extrato(200100, l("2027-03-15", "TARIFA", "PACOTE EXEMPLO", -100), l("2027-03-16", "TARIFA", "PACOTE EXEMPLO", -100))
        assertEquals(99800L, painel().naConta, "o digitado, menos o que só o extrato trouxe")
        em("2027-03-22T09:00")
        extrato(200100, l("2027-03-15", "TARIFA", "PACOTE EXEMPLO", -100), l("2027-03-16", "TARIFA", "PACOTE EXEMPLO", -100), l("2027-03-20", "TARIFA", "PACOTE EXEMPLO", -100), l("2027-03-21", "TARIFA", "PACOTE EXEMPLO", -100))
        assertEquals(199600L, painel().naConta, "seis dias depois, vale o extrato")
    }

    @Test fun `salario que so o extrato trouxe entra nos dois calculos`() {
        em("2027-03-15T08:00"); digita(100000)
        em("2027-03-18T09:00")
        extrato(100100, l("2027-03-17", "SALÁRIO", "EMPRESA EXEMPLO", 290000), l("2027-03-18", "TARIFA", "PACOTE EXEMPLO", -100))
        assertEquals(389900L, painel().naConta)
    }

    @Test fun `extrato antigo nao troca o saldo digitado`() {
        em("2027-03-20T08:00"); digita(100000)
        extrato(200100, l("2027-03-01", "TARIFA", "PACOTE EXEMPLO", -100), l("2027-03-02", "TARIFA", "PACOTE EXEMPLO", -100))
        assertEquals(100000L, painel().naConta)
    }

    @Test fun `extrato com linha nao lida nao troca o saldo, e o app pede para conferir`() {
        digita(100000)
        em("2027-03-20T09:00")
        extrato(200100, l("2027-03-18", "TARIFA", "PACOTE EXEMPLO", -100), l("2027-03-19", "TARIFA", "PACOTE EXEMPLO", -100), naoLidas = 1)
        val p = painel()
        assertEquals(99800L, p.naConta)
        assertTrue(p.extratoSemUso && p.confira)
        digita(150000)
        assertFalse(painel().confira)
    }

    @Test fun `entrada com outro nome no extrato nao soma duas vezes, e o app pergunta`() {
        digita(100000)
        val id = recebe("Joao Exemplo", "200,00", "2027-03-19T10:00")
        em("2027-03-20T09:00")
        extrato(200100, l("2027-03-18", "TARIFA", "PACOTE EXEMPLO", -100), l("2027-03-19", "TED RECEBIDA", "OUTRO NOME", 20000)) { it.marcado }
        assertEquals(219900L, painel().naConta)
        assertEquals(listOf(id), painel().perguntas.map { it.id })
        assertTrue(livro.responderPar(id, mesmo = false, agora))
        assertEquals(239900L, painel().naConta)
        assertEquals(emptyList(), painel().perguntas)
    }

    @Test fun `entrada de antes do comeco do extrato ja esta no saldo dele, e o app nao pergunta`() {
        em("2027-01-20T08:00"); digita(100000)
        recebe("Joao Exemplo", "200,00", "2027-01-29T10:00")
        em("2027-02-02T09:00")
        extrato(200100, l("2027-02-01", "TARIFA", "PACOTE EXEMPLO", -100))
        assertEquals(199900L, painel().naConta)
        assertEquals(emptyList(), painel().perguntas)
    }

    @Test fun `ele disse que nao estava num extrato, e o seguinte traz`() {
        digita(100000)
        val id = recebe("Joao Exemplo", "200,00", "2027-03-19T10:00")
        em("2027-03-20T09:00")
        val linhas = arrayOf(l("2027-03-18", "TARIFA", "PACOTE EXEMPLO", -100), l("2027-03-19", "TARIFA", "PACOTE EXEMPLO", -100))
        extrato(200100, *linhas)
        livro.responderPar(id, mesmo = false, agora)
        assertEquals(219800L, painel().naConta)
        em("2027-03-22T09:00")
        extrato(200100, *linhas, l("2027-03-22", "TED RECEBIDA", "OUTRO NOME", 20000))
        assertEquals(219800L, painel().naConta, "a resposta valia para o extrato de antes")
        assertEquals(listOf(id), painel().perguntas.map { it.id })
        livro.responderPar(id, mesmo = false, agora)
        assertEquals(239800L, painel().naConta)
        extrato(200100, *linhas, l("2027-03-22", "TED RECEBIDA", "OUTRO NOME", 20000))
        assertEquals(emptyList(), painel().perguntas, "a mesma linha não pergunta de novo")
    }

    @Test fun `saida com outro nome no extrato desconta ate ele dizer que e a mesma`() {
        digita(100000)
        val id = pix("Joao Exemplo", "200,00", "2027-03-19T10:00")
        em("2027-03-20T09:00")
        extrato(200100, l("2027-03-18", "TARIFA", "PACOTE EXEMPLO", -100), l("2027-03-19", "PIX ENVIADO", "OUTRO NOME", -20000))
        assertEquals(159900L, painel().naConta)
        assertEquals(listOf(id), painel().perguntas.map { it.id })
        livro.responderPar(id, mesmo = true, agora)
        assertEquals(179900L, painel().naConta)
        assertFalse(painel().confira)
    }

    @Test fun `apagar so o extrato volta ao saldo digitado, e o Desfazer devolve o do extrato`() {
        digita(100000)
        pix("Marina Exemplo", "50,00", "2027-03-02T09:00")
        em("2027-03-20T09:00")
        extrato(200100, l("2027-03-02", "PIX ENVIADO", "MARINA EXEMPLO", -5000), l("2027-03-19", "TARIFA", "PACOTE EXEMPLO", -100))
        assertEquals(194900L, painel().naConta)
        livro.apagar(tudo = false, agoraMs = agora)
        assertEquals(95000L, painel().naConta)
        livro.desfazerApagar(agora)
        assertEquals(194900L, painel().naConta)
    }

    @Test fun `aviso lido depois do extrato que ja o trouxe nao desconta`() {
        digita(100000)
        em("2027-03-20T09:00")
        extrato(200100, l("2027-03-19", "PIX ENVIADO", "MARINA EXEMPLO", -5000), l("2027-03-19", "TARIFA", "PACOTE EXEMPLO", -100))
        livro.acompanhar(listOf(Aviso(Apoio.id(50), "com.itau", ms("2027-03-19T10:00"), agora, "Feito. Pix enviado", "Você enviou R$ 50,00 para Marina Exemplo.")), agora)
        assertTrue(livro.ehRepetido(Apoio.id(50)))
        assertEquals(194900L, painel().naConta)
    }

    @Test fun `o aviso do limite prova que a conta do app esta alta`() {
        digita(100000)
        chega("Entrou no Limite da Conta", "Você entrou no Limite da Conta.", "2027-03-02T10:00")
        assertTrue(painel().limiteNaoBate && painel().confira)
        em("2027-03-02T11:00"); digita(-5000)
        assertFalse(painel().confira)
        chega("Entrou no Limite da Conta", "Você entrou no Limite da Conta.", "2027-03-02T12:00")
        assertFalse(painel().confira, "a conta do app também está no limite")
    }

    // ---------- fatura do Itaú ----------

    @Test fun `a fatura digitada e as compras avisadas depois tiram do Livre`() {
        compra("Padaria Exemplo", "10,00", "2027-03-01T07:00")
        em("2027-03-01T08:00"); digita(100000, 20000, 5000)
        assertEquals(75000L, comTodas())
        compra("Padaria Exemplo", "30,00", "2027-03-02T07:00")
        val p = painel()
        assertEquals(72000L, p.naConta - p.faturas)
        assertEquals(100000L to 28000L, p.naConta to p.faturas)
    }

    @Test fun `fatura vazia nao e zero`() {
        digita(100000, 20000, null)
        val p = painel()
        assertNull(p.livre)
        assertEquals(FaltaFatura.ITAU_VAZIA, p.falta)
        assertEquals(100000L, p.naConta)
        digita(100000, null, null, null)
        assertEquals(FaltaFatura.ITAU_VAZIA, painel().falta)
    }

    @Test fun `compra no debito que o extrato trouxe sai da conta, e nao da fatura`() {
        digita(100000)
        compra("Padaria Exemplo", "30,00", "2027-03-02T07:00")
        assertEquals(97000L, livre())
        em("2027-03-20T09:00")
        extrato(103200, l("2027-03-02", "COMPRA DÉBITO", "PADARIA EXEMPLO", -3000), l("2027-03-19", "TARIFA", "PACOTE EXEMPLO", -100))
        val p = painel()
        assertEquals(0L, p.itau)
        assertEquals(100000L, p.livre)
    }

    @Test fun `parcelada entra uma parcela agora e as outras 10 dias antes de cada vencimento`() {
        digita(100000)
        chega("Compra aprovada", "Compra de 3x de R$ 30,00 aprovada no cartão final #a1b2, em Loja Exemplo.", "2027-03-15T07:00")
        assertEquals(97000L, comTodas())
        em("2027-04-01T12:00")
        assertEquals(6000L, livro.livre(agora).partes.itauDepois)
        em("2027-05-02T12:00")
        assertEquals(9000L, livro.livre(agora).partes.itauDepois)
        em("2027-06-02T12:00")
        assertEquals(9000L, livro.livre(agora).partes.itauDepois)
    }

    @Test fun `estorno so devolve o que a compra dele tirou`() {
        chega("Compra aprovada", "Compra de 3x de R$ 30,00 aprovada no cartão final #a1b2, em Loja Exemplo.", "2027-02-20T07:00")
        em("2027-03-01T08:00"); digita(100000, 3000, 0)
        chega("Estorno", "Estorno de R$ 90,00 no cartão final #a1b2, em Loja Exemplo.", "2027-03-02T07:00")
        assertEquals(97000L, livre(), "a compra é de antes da fatura digitada: nada para devolver")
        compra("Padaria Exemplo", "20,00", "2027-03-03T07:00")
        assertEquals(95000L, livre())
        chega("Estorno", "Estorno de R$ 20,00 no cartão final #a1b2, em Padaria Exemplo.", "2027-03-04T07:00")
        assertEquals(97000L, comTodas())
    }

    @Test fun `a fatura do Itau paga no extrato baixa a conta e a fatura`() {
        digita(100000, 30000, 5000)
        em("2027-03-12T09:00")
        extrato(100100, l("2027-03-10", "PAGAMENTO FATURA CARTAO ITAU", "", -30000), l("2027-03-11", "TARIFA", "PACOTE EXEMPLO", -100))
        val p = painel()
        assertEquals(69900L, p.naConta)
        assertEquals(5000L, p.itau)
    }

    @Test fun `fatura paga no sabado, digitada zerada no domingo, nao baixa de novo na segunda`() {
        em("2027-04-11T17:00"); digita(100000, 0, 5000)
        em("2027-04-13T09:00")
        extrato(130100, l("2027-04-12", "PAGAMENTO FATURA CARTAO ITAU", "", -30000), l("2027-04-12", "TARIFA", "PACOTE EXEMPLO", -100))
        val p = painel()
        assertEquals(5000L, p.itau)
        assertEquals(99900L, p.naConta)
    }

    @Test fun `fatura paga depois de ele digitar, no mesmo dia, baixa dos dois lados`() {
        em("2027-03-10T08:00"); digita(100000, 30000, 5000)
        em("2027-03-12T09:00")
        extrato(100100, l("2027-03-10", "PAGAMENTO FATURA CARTAO ITAU", "", -30000), l("2027-03-11", "TARIFA", "PACOTE EXEMPLO", -100))
        val p = painel()
        assertEquals(5000L, p.itau)
        assertEquals(69900L, p.naConta)
    }

    @Test fun `o pagamento nunca baixa a fatura abaixo do que foi comprado depois dele`() {
        digita(100000, 30000, 0)
        compra("Padaria Exemplo", "40,00", "2027-03-11T07:00")
        em("2027-03-12T09:00")
        extrato(100100, l("2027-03-10", "PAGAMENTO FATURA CARTAO ITAU", "", -50000), l("2027-03-11", "TARIFA", "PACOTE EXEMPLO", -100))
        assertEquals(4000L, painel().itau)
    }

    @Test fun `fatura do Itau velha volta para Na conta 4 dias depois do vencimento`() {
        em("2027-03-15T08:00"); digita(100000, 0, 5000)
        em("2027-04-13T08:00"); assertNotNull(livre())
        em("2027-04-14T08:00")
        assertEquals(FaltaFatura.ITAU_NOVA, painel().falta)
        em("2027-04-02T08:00"); digita(100000, 0, 5000)
        em("2027-04-20T08:00"); assertNotNull(livre(), "conferida logo depois de fechar, já vale para o mês")
    }

    @Test fun `dia 31 vence no ultimo dia do mes curto`() {
        em("2027-04-01T08:00"); digita(100000, 0, 0, vence = 31)
        em("2027-05-04T08:00")
        assertEquals(FaltaFatura.ITAU_NOVA, painel().falta)
    }

    // ---------- fatura do outro cartão ----------

    @Test fun `a fatura do outro cartao tira do Livre o que falta pagar, uma vez so`() {
        em("2027-04-01T08:00"); digita(100000)
        val c = fatura(30000)
        assertEquals(70000L, livre())
        val id = pix("Loja Virtual", "300,00", "2027-04-05T09:00")
        assertEquals(40000L, livre(), "enquanto o Pix espera, conta dos dois lados")
        assertEquals(30000L, painel().podeSubir)
        val m = livro.pagarFatura(listOf(id), c)!!
        assertEquals(70000L, livre())
        assertEquals(0L, painel().faturas)
        livro.desfazer(m)
        assertEquals(40000L, livre())
    }

    @Test fun `fatura paga em partes, em dias diferentes`() {
        em("2027-04-01T08:00"); digita(100000)
        val c = fatura(35900)
        for ((q, valor, falta) in listOf(Triple("2027-04-02T09:00", "29,00", 33000L), Triple("2027-04-03T09:00", "30,00", 30000L), Triple("2027-04-08T09:00", "300,00", 0L))) {
            val id = pix("Loja Virtual", valor, q)
            assertTrue(livro.pendentes.any { it.id == id }, "$valor tem de virar card")
            assertNotNull(livro.pagarFatura(listOf(id), c))
            assertEquals(64100L, livre())
            assertEquals(falta, livro.faturas().single().falta)
        }
        assertEquals(3, livro.faturas().single().pagamentos.size)
        assertFalse(livro.faturas().single().aberta)
    }

    @Test fun `o card com os tres Pix baixa todos, e um Desfazer devolve os tres`() {
        em("2027-04-01T08:00"); digita(100000)
        val c = fatura(35900)
        val ids = listOf(pix("Loja Virtual", "29,00", "2027-04-02T09:00"), pix("Loja Virtual", "30,00", "2027-04-03T09:00"), pix("Loja Virtual", "300,00", "2027-04-04T09:00"))
        assertEquals(1, livro.cards(0).size)
        val m = livro.pagarFatura(ids, c)!!
        assertEquals(0L, livro.faturas().single().falta)
        livro.desfazer(m)
        assertEquals(3, livro.pendentes.size)
        assertEquals(35900L, livro.faturas().single().falta)
    }

    @Test fun `trocar a categoria do Pix, devolver ou apagar volta a fatura`() {
        em("2027-04-01T08:00"); digita(100000)
        val c = fatura(30000)
        val id = pix("Loja Virtual", "300,00", "2027-04-05T09:00")
        livro.pagarFatura(listOf(id), c); livro.corrigir(id, "Compras", "", Alcance.SO_ESTE)
        assertEquals(30000L, livro.faturas().single().falta)
        assertEquals("", livro.gasto(id)!!.fatura)
        livro.pagarFatura(listOf(id), c); assertEquals(0L, livro.faturas().single().falta)
        livro.devolver(id)
        assertEquals(30000L, livro.faturas().single().falta)
    }

    @Test fun `so o que saiu da conta paga fatura`() {
        em("2027-04-01T08:00"); digita(100000)
        val c = fatura(30000)
        val compra = compra("Loja Exemplo", "300,00", "2027-04-05T09:00")
        val entrou = recebe("Loja Virtual", "300,00", "2027-04-05T10:00")
        for (id in listOf(compra, entrou)) {
            assertFalse(livro.podePagarFatura(listOf(id)))
            assertNull(livro.pagarFatura(listOf(id), c))
            assertNull(livro.escolher(id, Categorias.FATURA), "sem dizer qual, ninguém entra em Fatura")
        }
        assertNull(livro.pagarFatura(listOf(pix("Loja Virtual", "300,00", "2027-04-05T11:00")), "nao existe"))
    }

    @Test fun `a mais fica no zero e diz quanto passou`() {
        em("2027-04-01T08:00"); digita(100000)
        val c = fatura(30000)
        livro.pagarFatura(listOf(pix("Loja Virtual", "350,00", "2027-04-05T09:00")), c)
        val f = livro.faturas().single()
        assertEquals(0L to 5000L, f.falta to f.aMais)
        assertEquals(65000L, livre())
    }

    @Test fun `nome lembrado pergunta enquanto ha fatura aberta, e volta a entrar sozinho depois`() {
        em("2027-03-20T08:00")
        val id = pix("Loja Virtual", "5,00", "2027-03-20T09:00")
        livro.corrigir(id, Categorias.E_MEU, "", Alcance.PROXIMOS)
        val outro = pix("Marina Exemplo", "5,00", "2027-03-20T10:00")
        livro.corrigir(outro, "Casa", "", Alcance.PROXIMOS)
        em("2027-04-01T08:00"); digita(100000)
        assertEquals(Categorias.E_MEU, livro.gasto(pix("Loja Virtual", "6,00", "2027-04-01T09:00"))!!.categoria, "sem fatura, entra como antes")
        val c = fatura(30000)
        val p1 = pix("Loja Virtual", "100,00", "2027-04-02T09:00")
        assertEquals("", livro.gasto(p1)!!.categoria, "nome em É meu")
        assertEquals("", livro.gasto(pix("Marina Exemplo", "7,00", "2027-04-02T10:00"))!!.categoria, "ninguém pagou fatura ainda: pode ser qualquer nome")
        livro.pagarFatura(listOf(p1), c); reabrir()
        assertEquals("Casa", livro.gasto(pix("Marina Exemplo", "8,00", "2027-04-02T11:00"))!!.categoria, "já se sabe quem paga")
        assertEquals("", livro.gasto(pix("Marina Exemplo", "200,00", "2027-04-02T12:00"))!!.categoria, "o valor exato que falta")
        val p2 = pix("Loja Virtual", "200,00", "2027-04-02T13:00")
        assertEquals("", livro.gasto(p2)!!.categoria)
        livro.pagarFatura(listOf(p2), c); reabrir()
        assertEquals(Categorias.E_MEU, livro.gasto(pix("Loja Virtual", "9,00", "2027-04-03T09:00"))!!.categoria, "fatura paga, e a memória do nome não mudou")
    }

    @Test fun `resto dentro da seguinte conta uma vez, mesmo com um Pix antigo arrastado depois`() {
        em("2027-03-01T08:00"); digita(200000)
        val a = fatura(40000, "2027-03-10")
        livro.pagarFatura(listOf(pix("Loja Virtual", "200,00", "2027-03-08T09:00")), a)
        val velho = pix("Loja Virtual", "100,00", "2027-03-09T09:00")
        em("2027-04-01T08:00"); digita(170000)
        val b = fatura(60000, comResto = true)
        assertEquals(60000L, painel().outras)
        assertEquals(listOf(40000L, 40000L), livro.faturas().map { it.gasto }, "600 menos os 200 que faltavam")
        assertEquals("2027-04-10", livro.faturas().first().passouPara)
        assertEquals(listOf(a, b), livro.faturasPara(listOf(velho)).map { it.fatura.codigo }, "é de antes da nova: pergunta de qual")
        livro.pagarFatura(listOf(velho), a)
        assertEquals(60000L, painel().outras, "o total da nova é o que está escrito nela")
        assertEquals(listOf(40000L, 50000L), livro.faturas().map { it.gasto })
    }

    @Test fun `corrigir o total mantem os pagamentos`() {
        em("2027-04-01T08:00"); digita(100000)
        val c = fatura(30000)
        livro.pagarFatura(listOf(pix("Loja Virtual", "100,00", "2027-04-05T09:00")), c)
        assertEquals(c, fatura(50000, codigo = c))
        assertEquals(40000L, livro.faturas().single().falta)
    }

    @Test fun `a fatura que cresce muda de total quantas vezes ele quiser, com pagamentos no meio`() {
        em("2027-04-01T08:00"); digita(500000)
        val c = fatura(30000)
        livro.pagarFatura(listOf(pix("Loja Virtual", "100,00", "2027-04-02T09:00")), c); mandar()
        em("2027-04-03T08:00"); fatura(45000, codigo = c); mandar()
        assertEquals(35000L to 455000L, livro.faturas().single().falta to livre())
        livro.pagarFatura(listOf(pix("Loja Virtual", "50,00", "2027-04-04T09:00")), c); mandar()
        em("2027-04-05T08:00"); fatura(60000, codigo = c); mandar()
        assertEquals(45000L to 440000L, livro.faturas().single().falta to livre())
        em("2027-04-06T08:00"); fatura(12000, codigo = c); mandar()
        assertEquals(0L to 3000L, livro.faturas().single().let { it.falta to it.aMais }, "menos do que já pagou")
        assertEquals(485000L, livre())
        em("2027-04-07T08:00"); fatura(20000, codigo = c); mandar()
        assertEquals(5000L, livro.faturas().single().falta, "paga, e abriu de novo")
        em("2027-04-20T08:00"); fatura(21000, codigo = c); mandar()
        assertEquals(6000L, livro.faturas().single().falta, "depois de vencida")
        assertEquals(2, livro.faturas().single().pagamentos.size)
        assertEquals(listOf("Compras" to "21000 2027-04-10"), noScript().filter { it.first == "Compras" }, "no script fica uma linha só")
    }

    @Test fun `mudar o total da anterior acerta a que trouxe o resto dela`() {
        em("2027-03-01T08:00")
        val a = fatura(40000, "2027-03-10")
        em("2027-04-01T08:00"); fatura(60000, comResto = true)
        livro.guardarFatura(a, "Cartão Azul", "2027-03-10", 45000, false, "Compras", agora); mandar()
        assertEquals(60000L, livro.livre(agora).outras.takeIf { it > 0 } ?: livro.faturas().last().falta)
        assertEquals(listOf("Compras" to "15000 2027-04-10", "Compras" to "45000 2027-03-10"), noScript())
    }

    @Test fun `ele escolhe o nome do cartao, e trocar o nome nao muda mais nada`() {
        em("2027-03-01T08:00"); digita(200000)
        val a = fatura(40000, "2027-03-10")
        livro.pagarFatura(listOf(pix("Loja Virtual", "100,00", "2027-03-08T09:00")), a)
        em("2027-04-01T08:00"); digita(200000); fatura(60000, comResto = true); mandar()
        val antes = livro.faturas().map { it.falta to it.gasto } to livre()
        val noScript = noScript()
        assertTrue(livro.renomearCartao("Cartão Azul", "  Cartão   da loja  ")); mandar()
        assertEquals(setOf("Cartão da loja"), livro.faturas().map { it.nome }.toSet())
        assertEquals(antes, livro.faturas().map { it.falta to it.gasto } to livre())
        assertEquals(noScript, noScript())
        val c = livro.guardarFatura(null, "cartao da LOJA", "2027-05-10", 1000, true, "Compras", agora)!!
        assertEquals(1, livro.cartoes.size, "maiúscula e acento não fazem outro cartão")
        assertEquals(60000L, livro.faturas().single { it.fatura.codigo == c }.dentro.coerceAtLeast(livro.faturas()[1].resto))
    }

    @Test fun `nome de cartao vazio ou de outro cartao nao serve, e o comprido e cortado`() {
        fatura(1000)
        livro.guardarFatura(null, "Banco Exemplo", "2027-04-15", 2000, false, "Casa", agora)
        assertEquals(listOf("Cartão Azul", "Banco Exemplo"), livro.cartoes)
        assertFalse(livro.renomearCartao("Cartão Azul", "  "))
        assertFalse(livro.renomearCartao("Cartão Azul", "banco exemplo"))
        assertFalse(livro.renomearCartao("Nao Existe", "Outro"))
        assertTrue(livro.renomearCartao("Cartão Azul", "cartão azul"), "o mesmo, só mudou a letra")
        assertTrue(livro.renomearCartao("cartão azul", "x".repeat(80)))
        assertEquals(30, livro.cartoes.first().length)
        assertEquals(2, livro.faturas().size)
    }

    @Test fun `ao digitar a nova, o app sabe se faltou pagar a anterior`() {
        val a = fatura(40000, "2027-03-10")
        assertEquals(40000L, livro.anteriorComResto(null, "cartão azul", "2027-04-10")?.resto)
        assertNull(livro.anteriorComResto(null, "Outro", "2027-04-10"))
        assertNull(livro.anteriorComResto(null, "Cartão Azul", "2027-03-10"))
        assertNull(livro.anteriorComResto(a, "Cartão Azul", "2027-04-10"))
        em("2027-03-09T09:00"); livro.jaPaguei(a, "2027-03-09", 40000, false, agora)
        assertNull(livro.anteriorComResto(null, "Cartão Azul", "2027-04-10"))
    }

    @Test fun `dois outros cartoes nao se misturam`() {
        em("2027-04-01T08:00"); digita(100000)
        val a = fatura(30000)
        val b = livro.guardarFatura(null, "Banco Exemplo", "2027-04-15", 20000, true, "Casa", agora)!!
        assertEquals(50000L, livre())
        assertEquals(20000L, livro.faturas().last().gasto, "o resto é só da anterior do mesmo cartão")
        val id = pix("Loja Virtual", "200,00", "2027-04-05T09:00")
        assertEquals(listOf(a, b), livro.faturasPara(listOf(id)).map { it.fatura.codigo })
        livro.pagarFatura(listOf(id), b)
        assertEquals(listOf(30000L, 0L), livro.faturas().map { it.falta })
    }

    @Test fun `apagar a fatura devolve os Pix aos cards`() {
        em("2027-04-01T08:00"); digita(100000)
        val c = fatura(30000)
        val id = pix("Loja Virtual", "100,00", "2027-04-05T09:00")
        livro.pagarFatura(listOf(id), c)
        assertTrue(livro.apagarFatura(c)); reabrir()
        assertEquals(listOf(id), livro.pendentes.map { it.id })
        assertEquals(90000L, livre())
    }

    @Test fun `fatura com dado ruim nao entra`() {
        assertNull(livro.guardarFatura(null, "Cartão Azul", "2027-02-30", 1000, false, "Compras", agora))
        assertNull(livro.guardarFatura(null, "Cartão Azul", "2027-04-10", 0, false, "Compras", agora))
        assertNull(livro.guardarFatura(null, " ", "2027-04-10", 1000, false, "Compras", agora))
        assertNull(livro.guardarFatura(null, "Cartão Azul", "2027-04-10", 1000, false, Categorias.E_MEU, agora))
        assertNull(livro.guardarFatura("nao existe", "Cartão Azul", "2027-04-10", 1000, false, "Compras", agora))
    }

    @Test fun `sete dias antes do vencimento seguinte pede a fatura nova`() {
        em("2027-04-02T08:00"); digita(100000)
        fatura(30000)
        em("2027-05-02T08:00"); digita(100000)
        assertNotNull(livre())
        em("2027-05-03T08:00")
        assertEquals(FaltaFatura.OUTRA_NOVA to "Cartão Azul", painel().let { it.falta to it.cartao })
        livro.encerrarCartao("Cartão Azul")
        assertNotNull(livre(), "não usa mais o cartão")
        fatura(100, "2027-05-10")
        em("2027-06-03T08:00"); digita(100000)
        assertEquals(FaltaFatura.OUTRA_NOVA, painel().falta, "digitou outra: voltou a usar")
    }

    @Test fun `ja paguei desconta da conta e zera a fatura`() {
        em("2027-04-01T08:00"); digita(100000)
        val c = fatura(30000)
        em("2027-04-01T09:00")
        val id = assertNotNull(livro.jaPaguei(c, "2027-04-01", 30000, true, agora))
        val p = painel()
        assertEquals(70000L to 0L, p.naConta to p.outras)
        assertEquals(70000L, p.livre)
        assertTrue(livro.tirarJaPaguei(id))
        assertEquals(30000L, painel().outras)
        livro.jaPaguei(c, "2027-04-01", 30000, false, agora)
        assertEquals(100000L, livre(), "não saiu do Itaú: só zera a fatura")
        assertNull(livro.jaPaguei(c, "2027-04-09", 100, true, agora), "dia que não chegou")
    }

    @Test fun `ja paguei que o extrato traz pergunta se e o mesmo, e a linha nao vira gasto sozinha`() {
        em("2027-04-01T08:00"); digita(100000)
        val c = fatura(30000)
        em("2027-04-12T09:00")
        val id = livro.jaPaguei(c, "2027-04-10", 30000, true, agora)!!
        val p = extrato(100100, l("2027-04-09", "BOLETO PAGO", "BANCO EXEMPLO", -30000), l("2027-04-11", "TARIFA", "PACOTE EXEMPLO", -100))
        assertEquals(SituacaoItem.PARECE, p.itens.single { it.gasto.centavos == 30000L }.situacao)
        assertEquals(39900L, painel().naConta, "até ele responder, desconta dos dois lados")
        assertEquals(listOf(id), painel().perguntas.map { it.id })
        livro.responderPar(id, mesmo = true, agora)
        assertEquals(69900L, livre())
    }

    @Test fun `linha de fatura sem nome de banco, com o valor da fatura do outro cartao, pergunta`() {
        em("2027-04-01T08:00"); digita(100000)
        val c = fatura(30000)
        em("2027-04-12T09:00")
        extrato(100100, l("2027-04-10", "PAGAMENTO FATURA CARTAO", "", -30000), l("2027-04-11", "TARIFA", "PACOTE EXEMPLO", -100))
        val g = livro.pendentes.single { it.centavos == 30000L }
        livro.pagarFatura(listOf(g.id), c)
        assertEquals(69900L, livre())
    }

    @Test fun `61 dias depois a fatura paga continua paga, e o nome continua conhecido`() {
        em("2027-04-01T08:00"); digita(100000)
        val c = fatura(30000)
        livro.pagarFatura(listOf(pix("Loja Virtual", "300,00", "2027-04-05T09:00")), c)
        livro.marcarEnviadas(livro.paraEnviar(50))
        em("2027-06-10T09:00"); livro.limpar(agora); reabrir()
        assertEquals(0, livro.todos.size)
        assertFalse(livro.faturas().single().aberta)
        livro.corrigir(pix("Marina Exemplo", "5,00", "2027-06-10T10:00"), "Casa", "", Alcance.PROXIMOS)
        fatura(30000, "2027-06-20")
        assertEquals("Casa", livro.gasto(pix("Marina Exemplo", "6,00", "2027-06-10T11:00"))!!.categoria)
    }

    @Test fun `apagar o extrato e importar de novo nao perde a ligacao com a fatura`() {
        em("2027-04-01T08:00"); digita(100000)
        val c = fatura(30000)
        em("2027-04-12T09:00")
        val linhas = arrayOf(l("2027-04-10", "PIX ENVIADO", "LOJA VIRTUAL", -30000), l("2027-04-11", "TARIFA", "PACOTE EXEMPLO", -100))
        extrato(100100, *linhas)
        livro.pagarFatura(listOf(livro.todos.single { it.centavos == 30000L }.id), c)
        livro.apagar(tudo = false, agoraMs = agora)
        assertEquals(30000L, livro.faturas().single().falta)
        reabrir(); extrato(100100, *linhas)
        assertEquals(0L, livro.faturas().single().falta)
    }

    @Test fun `apagar tudo leva as faturas e o Desfazer devolve`() {
        em("2027-04-01T08:00"); digita(100000)
        val c = fatura(30000)
        livro.pagarFatura(listOf(pix("Loja Virtual", "100,00", "2027-04-05T09:00")), c)
        livro.apagar(tudo = true, agoraMs = agora); reabrir()
        assertEquals(0, livro.faturas().size)
        livro.desfazerApagar(agora); reabrir()
        assertEquals(20000L, livro.faturas().single().falta)
        assertEquals(70000L, livre())
    }

    @Test fun `fatura digitada entre o apagar e o Desfazer continua no mesmo cartao`() {
        em("2027-03-01T08:00"); fatura(40000, "2027-03-10")
        em("2027-04-01T08:00"); livro.apagar(tudo = true, agoraMs = agora)
        // Sem a anterior no app, não há o que perguntar do resto. Depois do Desfazer, ele diz em "Mudar o vencimento ou a categoria".
        assertNull(livro.anteriorComResto(null, "Cartão Azul", "2027-04-10"))
        val c = fatura(60000)
        livro.desfazerApagar(agora); reabrir()
        assertEquals(listOf("Cartão Azul"), livro.cartoes)
        assertEquals(40000L, livro.anteriorComResto(c, "Cartão Azul", "2027-04-10")?.resto)
        fatura(60000, comResto = true, codigo = c)
        assertEquals(listOf(40000L, 20000L), livro.faturas().map { it.gasto })
    }

    @Test fun `ao guardar a fatura o app oferece os Pix de antes que podem ser dela`() {
        val a = pix("Loja Virtual", "5,00", "2027-03-25T09:00")
        livro.corrigir(a, Categorias.E_MEU, "", Alcance.PROXIMOS)
        val b = pix("Marina Exemplo", "6,00", "2027-03-26T09:00")
        livro.escolher(b, "Casa")
        val velho = pix("Loja Virtual", "7,00", "2027-02-01T09:00")
        em("2027-04-01T08:00")
        val c = fatura(30000)
        assertEquals(listOf(b, a), livro.podemSerDaFatura(c).map { it.id })
        assertFalse(velho in livro.podemSerDaFatura(c).map { it.id })
        livro.pagarFatura(listOf(a), c)
        assertEquals(emptyList(), livro.podemSerDaFatura(c).map { it.id }, "já se sabe o nome: a Marina fica de fora")
    }

    // ---------- script ----------

    /** O que o script tem depois de receber tudo: código, categoria e a linha inteira. */
    private val script = LinkedHashMap<String, Pair<String, String>>()
    private fun mandar(): String {
        reabrir()
        val pedido = ContratoEscolhas.montarPedido("c", livro.paraEnviar(50))
        livro.paraEnviar(50).forEach { g -> script[g.id] = ((Json.ler(ContratoEscolhas.montarPedido("c", listOf(g))) as Map<*, *>)["escolhas"] as List<*>).first().let { it as Map<*, *> }["categoria"] as String to "${g.centavos} ${Horas.dia(g.ms)}" }
        livro.marcarEnviadas(livro.paraEnviar(50)); reabrir()
        assertEquals(0, livro.paraEnviar(50).size)
        return pedido
    }
    private fun noScript() = script.values.filter { it.first !in setOf(Categorias.IGNORAR, "") }.sortedBy { it.second }

    @Test fun `o script recebe a fatura no vencimento, sem o nome do cartao, e o Pix como E meu`() {
        em("2027-04-01T08:00"); digita(123456, 7777, 8888)
        val c = fatura(30000)
        livro.pagarFatura(listOf(pix("Loja Virtual", "300,00", "2027-04-05T09:00")), c)
        val pedido = mandar()
        assertEquals(listOf("Compras" to "30000 2027-04-10", Categorias.E_MEU to "30000 2027-04-05"), noScript().sortedBy { it.first })
        assertTrue("\"Fatura de outro cartão\"" in pedido)
        for (fora in listOf("Cartão Azul", "123456", "7777", "8888", "\"Fatura\"", c)) assertFalse(fora in pedido, fora)
    }

    @Test fun `mudar a fatura troca a linha do script, e nunca deixa duas`() {
        em("2027-04-01T08:00")
        val c = fatura(30000); mandar()
        em("2027-04-01T09:00"); fatura(50000, codigo = c); mandar()
        assertEquals(listOf("Compras" to "50000 2027-04-10"), noScript())
        em("2027-04-01T10:00"); fatura(30000, codigo = c); mandar()
        assertEquals(listOf("Compras" to "30000 2027-04-10"), noScript())
        em("2027-04-01T11:00"); livro.guardarFatura(c, "Cartão Azul", "2027-04-12", 30000, false, "Casa", agora); mandar()
        assertEquals(listOf("Casa" to "30000 2027-04-12"), noScript())
        livro.apagar(tudo = true, agoraMs = agora); mandar()
        assertEquals(emptyList(), noScript())
        livro.desfazerApagar(agora); mandar()
        assertEquals(listOf("Casa" to "30000 2027-04-12"), noScript())
        livro.apagarFatura(c); mandar()
        assertEquals(emptyList(), noScript())
    }

    @Test fun `o Pix antigo que muda o resto acerta a linha da fatura seguinte no script`() {
        em("2027-03-01T08:00")
        val a = fatura(40000, "2027-03-10")
        val velho = pix("Loja Virtual", "100,00", "2027-03-09T09:00")
        em("2027-04-01T08:00"); fatura(60000, comResto = true); mandar()
        assertEquals(listOf("Compras" to "20000 2027-04-10", "Compras" to "40000 2027-03-10"), noScript())
        livro.pagarFatura(listOf(velho), a); mandar()
        assertEquals(listOf("Compras" to "30000 2027-04-10", "Compras" to "40000 2027-03-10"), noScript().filter { it.first == "Compras" })
    }

    @Test fun `a fatura aparece nos gastos da categoria dela`() {
        em("2027-04-15T08:00")
        fatura(30000)
        assertEquals(listOf(30000L), livro.daCategoria("Compras", 0).map { it.centavos })
        assertEquals("Fatura do Cartão Azul", livro.daCategoria("Compras", 0).single().nome)
        assertEquals(30000L, livro.totais(0)["Compras"])
        assertEquals(0, livro.pendentes.size)
    }

    // ---------- o arquivo ----------

    @Test fun `tudo o que ele digitou sobrevive ao arquivo`() {
        em("2027-04-01T08:00"); digita(-100, 200, 300, 31)
        val c = fatura(30000, comResto = true)
        livro.jaPaguei(c, "2027-04-01", 100, true, agora); livro.encerrarCartao("Banco Exemplo")
        val texto = livro.paraTexto()
        assertEquals(texto, LivroCategorias.deTexto(texto).paraTexto())
        assertEquals(livro.livre(agora), LivroCategorias.deTexto(texto).livre(agora))
        assertEquals(livro.faturas(), LivroCategorias.deTexto(texto).faturas())
    }

    @Test fun `o caderno de antes nao muda enquanto ele nao digita`() {
        pix("Marina Exemplo", "50,00", "2027-03-01T09:00")
        val texto = livro.paraTexto()
        assertFalse(Regex("^(saldo|fatura)", RegexOption.MULTILINE).containsMatchIn(texto))
    }

    // ---------- o que a revisão do código achou ----------

    private fun faturaDe(f: String) = livro.faturas().single { it.fatura.codigo == f }

    @Test fun `corrigir outro Pix da mesma pessoa e os proximos nao tira o que ja pagou fatura`() {
        digita(100000); val c = fatura(35900)
        val a = pix("Fulano Exemplo", "29,00", "2027-03-01T09:00"); val b = pix("Fulano Exemplo", "330,00", "2027-03-02T09:00")
        livro.pagarFatura(listOf(a, b), c)
        val d = pix("Fulano Exemplo", "50,00", "2027-03-05T09:00"); livro.escolher(d, "Lazer")
        assertTrue(livro.osQueACorrecaoLeva(livro.gasto(d)!!).isEmpty())
        livro.corrigir(d, "Casa", "", Alcance.PROXIMOS)
        assertEquals(59100L, livre())
        assertEquals(35900L, faturaDe(c).pago)
    }

    @Test fun `apagar a fatura nao devolve o dinheiro do Ja paguei que saiu da conta, e a fatura certa fica com ele`() {
        digita(100000); val c = fatura(30000)
        em("2027-03-03T09:00"); val p = livro.jaPaguei(c, "2027-03-03", 30000, true, agora)!!
        assertEquals(70000L, livre())
        assertTrue(livro.apagarFatura(c))
        assertEquals(70000L, livre())
        val certa = livro.guardarFatura(null, "Cartão Azul", "2027-04-12", 30000, false, "Compras", agora)!!
        assertEquals(40000L, comTodas())
        assertEquals(listOf(p), livro.pagosSemFatura().map { it.id })
        assertTrue(livro.ligarJaPaguei(p, certa))
        assertEquals(70000L, livre())
        assertTrue(livro.pagosSemFatura().isEmpty())
    }

    @Test fun `apagar a fatura com o Ja paguei que nao saiu da conta leva tudo`() {
        digita(100000); val c = fatura(30000)
        em("2027-03-03T09:00"); livro.jaPaguei(c, "2027-03-03", 30000, true, agora)
        livro.apagarFatura(c, saiuDaConta = false)
        assertEquals(100000L, livre())
    }

    @Test fun `parte da fatura do Itau paga antes de digitar nao baixa de novo quando o extrato traz`() {
        em("2027-03-06T12:00"); digita(80000, fechada = 30000)
        em("2027-03-08T12:00"); extrato(100100, l("2027-03-08", "PAGAMENTO FATURA CARTAO ITAU", "", -20000))
        assertEquals(50000L, livre())
        em("2027-03-13T12:00")
        extrato(100100, l("2027-03-08", "PAGAMENTO FATURA CARTAO ITAU", "", -20000), l("2027-03-12", "TARIFA", "X", -1))
        assertEquals(49999L, livre())
    }

    @Test fun `duas faturas do mesmo cartao nao ficam no mesmo dia`() {
        digita(100000); fatura(30000, "2027-04-10"); val b = fatura(20000, "2027-05-10")
        assertNull(livro.guardarFatura(b, "Cartão Azul", "2027-04-10", 20000, false, "Compras", agora))
        assertEquals(listOf("2027-04-10", "2027-05-10"), livro.faturas().map { it.fatura.vence })
        assertEquals("2027-04-10", livro.faturaNoDia("cartão azul", "2027-04-10")?.fatura?.vence)
        assertNull(livro.faturaNoDia("Outro", "2027-04-10"))
    }

    @Test fun `apagar tudo, digitar a mesma fatura e desfazer deixa uma so, com os pagamentos`() {
        digita(100000); val c = fatura(35900); val p = pix("Fulano Exemplo", "29,00", "2027-03-01T09:00"); livro.pagarFatura(listOf(p), c)
        livro.jaPaguei(c, "2027-03-01", 1000, false, agora)
        fatura(60000, "2027-05-10", comResto = true)
        em("2027-03-02T09:00"); livro.apagar(true, agoraMs = agora)
        em("2027-03-02T09:10"); digita(100000); fatura(40000)
        em("2027-03-02T09:20"); livro.desfazerApagar(agora); reabrir()
        val (abril, maio) = livro.faturas()
        assertEquals(listOf(40000L, 3900L, 36100L), listOf(abril.fatura.total, abril.pago, maio.dentro))
        assertEquals(Categorias.FATURA, livro.gasto(p)!!.categoria)
        assertEquals(40000L, comTodas())
    }

    @Test fun `apagar a fatura do meio nao faz a seguinte engolir o resto de outra`() {
        digita(1000000); fatura(5000, "2027-02-10"); val m = fatura(10000, "2027-03-10"); fatura(40000, "2027-04-10", comResto = true)
        assertEquals(955000L, comTodas())
        livro.apagarFatura(m)
        assertEquals(955000L, comTodas())
        // Mudar só o total depois não traz o resto de outra.
        livro.faturas().last().let { fatura(40000, it.fatura.vence, it.fatura.comResto, it.fatura.codigo) }
        assertEquals(955000L, comTodas())
    }

    @Test fun `digitar uma fatura no meio nao troca de quem e o resto`() {
        digita(1000000); fatura(5000, "2027-02-10"); val abril = fatura(40000, "2027-04-10", comResto = true)
        fatura(10000, "2027-03-10")
        assertEquals(5000L, faturaDe(abril).dentro)
        livro.guardarFatura(abril, "Cartão Azul", "2027-04-12", 45000, true, "Compras", agora)
        assertEquals(5000L, faturaDe(abril).dentro)
        assertEquals(945000L, comTodas())
    }

    @Test fun `na lista do mes, a fatura so entra se vence nele`() {
        digita(100000); fatura(30000, "2027-04-10"); fatura(20000, "2027-04-02")
        val inicio = ms("2027-03-05T00:00")
        assertEquals(20000L, livro.totais(inicio, ate = "2027-04-05")["Compras"])
        assertEquals(1, livro.daCategoria("Compras", inicio, ate = "2027-04-05").size)
    }

    @Test fun `o salario lancado a mao e o aviso dele somam uma vez so`() {
        digita(200000)
        em("2027-03-05T12:00"); livro.lancarSalario(Apoio.id(900), 300000, agora)
        assertEquals(500000L, livre())
        val r = recebe("Empresa Exemplo", "3.000,00", "2027-03-05T14:00")
        assertEquals(500000L, livre())
        livro.escolher(r, Categorias.IGNORAR)
        assertEquals(500000L, livre())
        recebe("Empresa Exemplo", "3.000,00", "2027-03-20T14:00")
        assertEquals(800000L, livre())
    }

    @Test fun `linha estragada das faturas some sozinha e nao trava o app`() {
        digita(100000); val c = fatura(30000); val p = pix("Fulano Exemplo", "29,00", "2027-03-01T09:00"); livro.pagarFatura(listOf(p), c)
        livro.jaPaguei(c, "2027-03-01", 1000, true, agora)
        val t = livro.paraTexto()
        for ((de, para) in listOf("2027-04-10" to "2027-0", "\t30000\t" to "\t0\t", "fatura-itau\t10" to "fatura-itau\t0", "\t2027-03-01\t1000" to "\t2027-13-01\t1000")) {
            assertTrue(de in t, de)
            val l = LivroCategorias.deTexto(t.replace(de, para)); l.relogio = { agora }
            l.livre(agora); l.faturas(); l.paraEnviar(50); l.paraTexto()
            assertTrue(l.todos.none { g -> g.categoria == Categorias.FATURA && l.faturas().none { it.fatura.codigo == g.fatura } }, "nenhum Pix fica preso numa fatura que não existe")
        }
    }

    @Test fun `mudar o total de um cartao que ele nao usa mais nao volta a pedir a fatura`() {
        digita(100000); val c = fatura(30000, "2027-03-10"); livro.encerrarCartao("Cartão Azul")
        em("2027-04-05T09:00"); digita(100000)
        fatura(31000, "2027-03-10", codigo = c)
        assertNull(painel().falta)
        assertTrue(livro.cartoesEmUso.isEmpty())
    }

    @Test fun `disse que sao dois, e o extrato seguinte traz o certo`() {
        digita(200000); val c = fatura(30000, "2027-03-10")
        em("2027-03-04T09:00"); val j = livro.jaPaguei(c, "2027-03-04", 30000, true, agora)!!
        em("2027-03-05T12:00"); extrato(200100, l("2027-03-03", "BOLETO PAGO", "ESCOLA", -30000))
        livro.responderPar(j, false, agora)
        em("2027-03-06T12:00"); extrato(200100, l("2027-03-03", "BOLETO PAGO", "ESCOLA", -30000), l("2027-03-05", "BOLETO PAGO", "BANCO EXEMPLO", -30000))
        assertTrue(livro.livre(agora).perguntas.any { it.id == j }, "o app pergunta de novo")
        livro.responderPar(j, true, agora)
        assertEquals(140000L, livre())
    }

    // ---------- o que a segunda revisão achou ----------

    @Test fun `pagamento da fatura do Itau perto do dia digitado que nao bate com a fechada pede para conferir`() {
        em("2027-03-07T12:00"); digita(100000, fechada = 40000)
        em("2027-03-15T12:00")
        extrato(160100, l("2027-03-08", "PAGAMENTO FATURA CARTAO ITAU", "", -60000), l("2027-03-15", "TARIFA", "X", -1))
        assertEquals(59999L, livre())
        assertTrue(painel().confira)
        assertEquals("O extrato trouxe um pagamento da fatura do Itaú. Confira com o Itaú.", TextosLivre.topo(painel(), "2027-03-15").third)
        digita(100000); assertTrue(!painel().confira)
    }

    @Test fun `o mesmo Ja paguei digitado de novo nao vale duas vezes depois do Desfazer`() {
        digita(200000); livro.jaPaguei(fatura(100000), "2027-03-01", 50000, true, agora)
        em("2027-03-02T09:00"); livro.apagar(true, agoraMs = agora)
        em("2027-03-02T09:10"); digita(150000); livro.jaPaguei(fatura(100000), "2027-03-01", 50000, true, agora)
        em("2027-03-02T09:20"); livro.desfazerApagar(agora); reabrir()
        assertEquals(50000L, livro.faturas().single().pago)
        assertEquals(50000L, livro.faturas().single().falta)
    }

    @Test fun `apagar a do meio de uma corrente passa o resto adiante`() {
        digita(1000000); fatura(100000, "2027-02-10"); val b = fatura(150000, "2027-03-10", comResto = true); fatura(200000, "2027-04-10", comResto = true)
        assertEquals(800000L, comTodas())
        livro.apagarFatura(b)
        assertEquals(800000L, comTodas())
        assertEquals(200000L, livro.faturas().sumOf { it.gasto })
    }

    @Test fun `digitar de novo so a fatura atual e desfazer nao conta o resto duas vezes`() {
        digita(1000000); fatura(100000, "2027-03-10"); fatura(150000, "2027-04-10", comResto = true)
        livro.apagar(true, agoraMs = agora); em("2027-03-01T09:00"); digita(1000000); fatura(150000, "2027-04-10")
        em("2027-03-01T10:00"); livro.desfazerApagar(agora); reabrir()
        assertEquals(850000L, comTodas())
        assertEquals(150000L, livro.faturas().sumOf { it.gasto })
    }

    @Test fun `cartao que ele voltou a usar continua em uso depois do Desfazer`() {
        digita(100000); fatura(1000, "2027-03-10"); livro.encerrarCartao("Cartão Azul")
        livro.apagar(true, agoraMs = agora); em("2027-03-01T09:00"); digita(100000); fatura(2000, "2027-04-10")
        livro.desfazerApagar(agora)
        assertEquals(listOf("Cartão Azul"), livro.cartoesEmUso)
    }

    @Test fun `dinheiro igual ao salario lancado a mao soma quando ele diz que e outra coisa`() {
        digita(200000); em("2027-03-05T12:00"); livro.lancarSalario(Apoio.id(900), 300000, agora)
        val r = recebe("Fulano Exemplo", "3.000,00", "2027-03-08T14:00")
        assertEquals(500000L, livre(), "na dúvida, o menor")
        livro.escolher(r, Categorias.OUTRAS_ENTRADAS)
        assertEquals(800000L, livre())
    }

    @Test fun `aviso atrasado do salario que ja estava no saldo nao soma`() {
        digita(1000); em("2027-03-05T12:00"); livro.lancarSalario(Apoio.id(900), 300000, agora)
        em("2027-03-05T18:00"); digita(500000)
        recebe("Empresa Exemplo", "3.000,00", "2027-03-06T09:00")
        assertEquals(500000L, livre())
    }

    @Test fun `o Ja paguei sem fatura so e oferecido perto do vencimento, e some depois de conferido e velho`() {
        digita(100000); em("2027-03-01T09:00"); val c = fatura(30000, "2027-03-10"); livro.jaPaguei(c, "2027-03-01", 30000, true, agora); livro.apagarFatura(c)
        assertEquals(1, livro.pagosSemFatura("2027-04-10").size)
        assertEquals(0, livro.pagosSemFatura("2027-05-10").size)
        em("2027-05-10T09:00"); livro.limpar(agora); assertEquals(1, livro.pagosSemFatura().size, "ainda tira da conta")
        digita(100000); livro.limpar(agora); assertEquals(0, livro.pagosSemFatura().size)
    }

    @Test fun `disse que sao dois, e a mesma pergunta nao volta`() {
        digita(200000); val c = fatura(30000, "2027-03-10")
        em("2027-03-04T09:00"); val j = livro.jaPaguei(c, "2027-03-04", 30000, true, agora)!!
        for (d in 5..8) {
            em("2027-03-0${d}T12:00"); extrato(200100, l("2027-03-03", "BOLETO PAGO", "ESCOLA", -30000), l("2027-03-0$d", "TARIFA", "X", -d.toLong()))
            assertEquals(d == 5, livro.livre(agora).perguntas.any { it.id == j }, "dia $d")
            livro.responderPar(j, false, agora)
        }
    }

    @Test fun `dois apagamentos e dois Desfazer nao perdem o pagamento`() {
        digita(200000); val c = fatura(50000); val p = pix("Fulano Exemplo", "200,00", "2027-03-01T09:00")
        em("2027-03-02T09:00"); extrato(200100, l("2027-03-01", "PIX ENVIADO", "OUTRO EXEMPLO", -10000))
        livro.todos.first { it.importadoMs > 0 }.let { livro.pagarFatura(listOf(it.id), c) }; livro.pagarFatura(listOf(p), c)
        livro.apagar(false, agoraMs = agora); livro.apagar(true, agoraMs = agora)
        em("2027-03-02T10:00"); digita(200000); fatura(50000)
        livro.desfazerApagar(agora); livro.desfazerApagar(agora); reabrir()
        assertEquals(30000L, livro.faturas().single().pago)
    }

    @Test fun `mudar a data da anterior para depois nao conta o resto duas vezes, e um nao fica dentro do outro`() {
        digita(1000000); val a = fatura(100000, "2027-03-10"); val b = fatura(150000, "2027-04-10", comResto = true)
        fatura(100000, "2027-05-10", codigo = a)
        assertEquals(850000L, comTodas())
        assertNull(livro.anteriorComResto(a, "Cartão Azul", "2027-05-10"), "o de b já traz o desta")
        fatura(100000, "2027-05-10", comResto = true, codigo = a)
        assertEquals(850000L, comTodas()); assertTrue(faturaDe(b).fatura.comResto)
    }

    @Test fun `o resto de duas faturas atras tambem e perguntado`() {
        digita(1000000); fatura(10000, "2027-02-10"); val b = fatura(5000, "2027-03-10"); livro.jaPaguei(b, "2027-03-01", 5000, false, agora)
        assertEquals("2027-02-10", livro.anteriorComResto(null, "Cartão Azul", "2027-04-10")?.fatura?.vence)
        fatura(40000, "2027-04-10", comResto = true)
        assertEquals(960000L, comTodas())
    }

    @Test fun `gasto com parcela zero no arquivo nao trava o app`() {
        digita(100000); compra("LOJA EXEMPLO", "50,00", "2027-03-02T09:00")
        val l = LivroCategorias.deTexto(livro.paraTexto().lines().joinToString("\n") { x -> x.split("\t").toMutableList().also { if (it[0] == "gasto") it[7] = "0" }.joinToString("\t") })
        l.livre(agora); l.totais(0)
    }

    // ---------- o que a terceira revisão achou ----------

    @Test fun `o aviso do salario que o app pos sozinho em outra categoria nao soma de novo`() {
        for (c in listOf(Categorias.OUTRAS_ENTRADAS, Categorias.E_MEU)) {
            livro = LivroCategorias(); livro.comecarEm(ms("2027-01-01T00:00")); livro.relogio = { agora }
            val vale = recebe("Empresa Exemplo", "200,00", "2027-02-10T09:00"); livro.escolher(vale, c); livro.corrigir(vale, c, "", Alcance.PROXIMOS)
            em("2027-03-01T08:00"); digita(100000)
            val s = recebe("Empresa Exemplo", "3.000,00", "2027-03-05T09:00")
            assertEquals(c, livro.gasto(s)!!.categoria)
            em("2027-03-05T12:00"); livro.lancarSalario(Apoio.id(900), 300000, agora)
            assertEquals(400000L, livre(), c)
            livro.corrigir(s, Categorias.E_MEU, "", Alcance.SO_ESTE)
            assertEquals(400000L, livre(), "em É meu, vale o menor")
        }
    }

    @Test fun `salario lancado no dia do saldo pode ja estar nele, e o aviso que chega depois nao soma`() {
        // Ele digitou com o salário já na conta, e lançou porque o app não o mostrava. O aviso atrasou.
        digita(400000); em("2027-03-01T08:05"); livro.lancarSalario(Apoio.id(900), 300000, agora)
        assertEquals(400000L, livre())
        recebe("Empresa Exemplo", "3.000,00", "2027-03-01T14:00")
        assertEquals(400000L, livre())
    }

    @Test fun `salario com aviso depois do saldo, lancado de novo por engano, soma uma vez`() {
        digita(100000); recebe("Empresa Exemplo", "3.000,00", "2027-03-01T09:00")
        em("2027-03-01T15:00"); livro.lancarSalario(Apoio.id(900), 300000, agora)
        assertEquals(400000L, livre())
    }

    @Test fun `digitar de novo a fatura cuja anterior ja foi paga guarda de quem e o resto`() {
        digita(1000000); val a = fatura(100000, "2027-03-10"); fatura(150000, "2027-04-10", comResto = true)
        val p = livro.jaPaguei(a, "2027-03-01", 100000, false, agora)!!
        fatura(150000, "2027-04-10")
        livro.tirarJaPaguei(p)
        assertEquals(850000L, comTodas())
    }

    @Test fun `digitar de novo a mesma fatura continua perguntando do resto`() {
        digita(1000000); fatura(100000, "2027-03-10"); val b = fatura(150000, "2027-04-10", comResto = true)
        assertEquals("2027-03-10", livro.anteriorComResto(null, "Cartão Azul", "2027-04-10")?.fatura?.vence)
        assertEquals(b, fatura(160000, "2027-04-10", comResto = true))
        assertEquals(840000L, comTodas())
        assertEquals(160000L, livro.faturas().sumOf { it.gasto })
    }

    @Test fun `antecipou a fatura aberta e o app pede para conferir`() {
        em("2027-03-07T12:00"); digita(100000, fechada = 0, aberta = 40000)
        em("2027-03-15T12:00"); extrato(100100, l("2027-03-09", "PAGAMENTO FATURA CARTAO ITAU", "", -40000), l("2027-03-15", "TARIFA", "X", -1))
        assertTrue(painel().itauDuvidosa)
    }

    // ---------- a fatura só desconta no mês em que vence ----------

    private fun salario(q: String) { livro.escolher(recebe("Empresa Exemplo", "0,01", q), Categorias.SALARIO) }

    @Test fun `a fatura do mes que vem espera, e desconta quando o mes vira`() {
        salario("2027-03-05T08:00")
        em("2027-03-06T08:00"); digita(100000)
        fatura(35900, "2027-04-10"); livro.guardarFatura(null, "Cartão Verde", "2027-04-04", 20000, false, "Compras", agora)
        // A de 04/04 vence antes do salário, e desconta já.
        assertEquals(80000L, livre())
        em("2027-04-04T23:00"); assertEquals(80000L, livre())
        em("2027-04-05T08:00"); assertEquals(44100L, livre())
        assertEquals(55900L, painel().outras)
    }

    @Test fun `a que vence no dia em que o mes vira ja e do mes novo`() {
        salario("2027-03-05T08:00")
        em("2027-03-06T08:00"); digita(100000); fatura(35900, "2027-04-05")
        assertEquals(100000L, livre())
        em("2027-04-05T00:01"); assertEquals(64100L, livre())
    }

    @Test fun `sem salario no app o mes vira no dia 1`() {
        digita(100000); fatura(35900, "2027-04-01")
        em("2027-03-31T23:59"); assertEquals(100000L, livre())
        em("2027-04-01T00:01"); assertEquals(64100L, livre())
    }

    @Test fun `a vencida e nao paga continua descontando ate ser paga`() {
        digita(100000); val f = fatura(35900, "2027-03-10")
        assertEquals(64100L, livre())
        em("2027-03-30T08:00"); assertEquals(64100L, livre())
        val id = pix("Loja Virtual", "359,00", "2027-03-30T09:00")
        assertEquals(28200L, livre())
        livro.pagarFatura(listOf(id), f)
        assertEquals(64100L, livre())
    }

    @Test fun `pagar adiantado baixa uma vez so, e nada muda quando o mes vira`() {
        digita(100000); val f = fatura(35900, "2027-04-10")
        val id = pix("Loja Virtual", "359,00", "2027-03-20T09:00")
        assertEquals(64100L, livre())
        assertEquals(0L, painel().podeSubir, "nada volta: ela ainda não descontava")
        livro.pagarFatura(listOf(id), f)
        assertEquals(64100L, livre())
        em("2027-04-02T08:00"); assertEquals(64100L, livre())
    }

    @Test fun `o resto de uma vencida continua descontando dentro da seguinte`() {
        em("2027-03-02T08:00"); digita(100000); val a = fatura(30000, "2027-03-10")
        livro.pagarFatura(listOf(pix("Loja Virtual", "200,00", "2027-03-10T09:00")), a)
        assertEquals(70000L, livre())
        em("2027-03-25T08:00"); val b = fatura(50000, "2027-04-10", comResto = true)
        assertEquals(70000L, livre(), "faltam 100 da vencida; os 400 novos esperam")
        val id = pix("Loja Virtual", "150,00", "2027-03-26T09:00")
        assertEquals(10000L, painel().podeSubir)
        livro.pagarFatura(listOf(id), b)
        assertEquals(65000L, livre(), "o que ele paga baixa primeiro a vencida")
        em("2027-04-01T08:00"); assertEquals(30000L, livre())
    }

    @Test fun `a do Itau espera inteira, e no mes dela so a fechada desconta`() {
        salario("2027-03-05T08:00")
        em("2027-04-02T08:00"); digita(100000, fechada = 50000, aberta = 20000, vence = 10)
        assertEquals(100000L, livre(), "o mês vira em 05/04, e ela vence em 10/04")
        assertEquals(70000L, painel().itau)
        em("2027-04-05T08:00"); assertEquals(50000L, livre(), "a aberta só vence em 10/05")
    }

    @Test fun `a fechada que ja venceu desconta`() {
        em("2027-03-13T08:00"); digita(100000, fechada = 50000, aberta = 20000, vence = 10)
        assertEquals(50000L, livre(), "a aberta vence em 10/04, no mês que vem")
    }

    @Test fun `a compra no credito vai para a fatura em que pode estar`() {
        em("2027-03-13T08:00"); digita(100000, fechada = 0, aberta = 20000, vence = 20)
        // Entre 10 e 5 dias antes de vencer, com a fechada em zero, não dá para saber de qual ela é: desconta.
        assertEquals(80000L, livre())
        compra("Loja A", "10,00", "2027-03-14T09:00"); assertEquals(79000L, livre())
        compra("Loja B", "30,00", "2027-03-15T09:00"); assertEquals(76000L, livre(), "pode ter sido no débito")
        em("2027-03-22T08:00")
        extrato(100100, l("2027-03-22", "TARIFA", "PACOTE EXEMPLO", -100))
        assertEquals(99900L - 21000, livre(), "o extrato não trouxe: foi no crédito, já tinha fechado, e vence em 20/04")
        assertEquals(24000L, painel().itau)
        em("2027-03-31T08:00"); assertEquals(99900L - 21000, painel().naConta - painel().descontadas)
        em("2027-04-01T08:00"); assertEquals(99900L - 24000, painel().naConta - painel().descontadas)
    }

    @Test fun `a parcela seguinte vai para a fatura seguinte`() {
        em("2027-03-02T08:00"); digita(100000, vence = 20)
        chega("Compra aprovada", "Compra de 3x de R$ 100,00 aprovada no cartão final #a1b2, em Loja C.", "2027-03-03T09:00")
        assertEquals(90000L, livre())
        em("2027-03-11T08:00"); assertEquals(90000L, livre(), "a segunda parcela vence em 20/04")
        assertEquals(20000L, painel().itau)
        em("2027-04-01T08:00"); assertEquals(20000L, painel().descontadas, "o app já pede a fatura nova, mas a conta segue certa")
    }

    @Test fun `o estorno que so vem na fatura seguinte nao solta a de agora`() {
        em("2027-03-02T08:00"); digita(100000, vence = 20)
        compra("Loja D", "100,00", "2027-03-03T09:00")
        assertEquals(90000L, livre())
        chega("Estorno", "Estorno de R$ 100,00 no cartão final #a1b2, em Loja D.", "2027-03-17T09:00")
        assertEquals(90000L, livre(), "a compra é cobrada em 20/03, e o crédito vem em 20/04")
        assertEquals(0L, painel().itau)
        em("2027-04-01T08:00"); assertEquals(0L, painel().descontadas)
    }

    @Test fun `o estorno antes de fechar solta na hora`() {
        em("2027-03-02T08:00"); digita(100000, vence = 20)
        compra("Loja D", "100,00", "2027-03-03T09:00")
        chega("Estorno", "Estorno de R$ 100,00 no cartão final #a1b2, em Loja D.", "2027-03-05T09:00")
        assertEquals(100000L, livre())
    }

    @Test fun `o pagamento que o extrato trouxe baixa a que desconta, e nao a que espera`() {
        em("2027-03-02T08:00"); digita(100000, fechada = 30000, aberta = 20000, vence = 10)
        assertEquals(70000L, livre())
        em("2027-03-12T08:00")
        extrato(100100, l("2027-03-10", "PAGAMENTO FATURA CARTAO ITAU", "", -30000))
        val p = painel()
        assertEquals(70000L, p.naConta); assertEquals(20000L, p.itau); assertEquals(70000L, p.livre)
        em("2027-04-01T08:00"); assertEquals(50000L, painel().naConta - painel().faturas)
    }

    @Test fun `o pagamento adiantado do Itau baixa a que esperava, e nao a compra que pode ser no debito`() {
        salario("2027-03-05T08:00")
        em("2027-04-01T08:00"); digita(100000, fechada = 30000, aberta = 20000, vence = 10)
        assertEquals(100000L, livre())
        em("2027-04-03T08:00")
        extrato(100100, l("2027-04-02", "PAGAMENTO FATURA CARTAO ITAU", "", -30000))
        compra("Loja E", "10,00", "2027-04-03T09:00")
        val p = painel()
        assertEquals(70000L, p.naConta); assertEquals(21000L, p.itau)
        assertEquals(69000L, p.livre)
        em("2027-04-05T08:00"); assertEquals(69000L, livre(), "a aberta só vence em 10/05")
    }

    private fun esperam() = painel().esperam.map { it.vence to it.centavos }

    @Test fun `a fechada e a aberta do Itau esperam cada uma o seu vencimento`() {
        salario("2027-03-05T08:00")
        em("2027-04-02T08:00"); digita(100000, fechada = 50000, aberta = 20000)
        assertEquals(listOf("2027-04-10" to 50000L, "2027-05-10" to 20000L), esperam())
        em("2027-04-04T08:00")
        extrato(100100, l("2027-04-03", "PAGAMENTO FATURA CARTAO ITAU", "", -50000))
        assertEquals(listOf("2027-05-10" to 20000L), esperam(), "pagou adiantado a fechada")
        assertEquals(50000L, livre())
    }

    @Test fun `a aberta digitada depois de fechar vence no mes seguinte`() {
        em("2027-03-31T08:00"); digita(100000, fechada = 0, aberta = 20000, vence = 5)
        assertEquals(listOf("2027-05-05" to 20000L), esperam())
    }

    @Test fun `pagar a que espera nao baixa a vencida que ninguem viu ser paga`() {
        salario("2027-03-05T08:00")
        em("2027-03-05T09:00"); digita(100000, fechada = 30000, aberta = 20000)
        em("2027-04-03T08:00")
        extrato(100100, l("2027-04-02", "PAGAMENTO FATURA CARTAO ITAU", "", -20000))
        assertEquals(80000L - 30000, livre())
    }

    @Test fun `a fatura paga com dias de atraso baixa a que venceu, e nao a que espera`() {
        em("2027-03-02T08:00"); digita(100000, fechada = 30000, aberta = 20000)
        em("2027-03-14T08:00")
        extrato(100100, l("2027-03-12", "PAGAMENTO FATURA CARTAO ITAU", "", -30000))
        assertEquals(70000L, livre()); assertEquals(listOf("2027-04-10" to 20000L), esperam())
    }

    @Test fun `depois de pagar a fatura, o estorno que vem na seguinte nao prende mais nada`() {
        em("2027-03-02T08:00"); digita(500000, fechada = 0, aberta = 100000, vence = 20)
        compra("Loja D", "100,00", "2027-03-03T09:00")
        chega("Estorno", "Estorno de R$ 100,00 no cartão final #a1b2, em Loja D.", "2027-03-17T09:00")
        assertEquals(390000L, livre())
        em("2027-03-22T08:00")
        extrato(500100, l("2027-03-20", "PAGAMENTO FATURA CARTAO ITAU", "", -110000), l("2027-03-22", "TARIFA", "PACOTE EXEMPLO", -100))
        assertEquals(389900L, livre())
    }

    @Test fun `pagar so uma parte deixa o resto e a compra estornada descontando`() {
        em("2027-03-02T08:00"); digita(500000, fechada = 0, aberta = 100000, vence = 20)
        compra("Loja D", "100,00", "2027-03-03T09:00")
        chega("Estorno", "Estorno de R$ 100,00 no cartão final #a1b2, em Loja D.", "2027-03-17T09:00")
        em("2027-03-22T08:00")
        extrato(500100, l("2027-03-20", "PAGAMENTO FATURA CARTAO ITAU", "", -50000), l("2027-03-22", "TARIFA", "PACOTE EXEMPLO", -100))
        assertEquals(449900L - 60000, livre())
    }

    @Test fun `quando o mes vira`() {
        fun vira(hoje: String, vararg dias: String) = MesDoLivre.vira(dias.map { Gasto(it, ms("${it}T08:00"), Especie.PIX_RECEBIDO, ResumoAviso.Sinal.ENTRADA, 100, "Empresa Exemplo", categoria = Categorias.SALARIO) }, hoje)
        assertEquals("2027-04-01", vira("2027-03-01"), "sem salário, no dia 1")
        assertEquals("2027-04-05", vira("2027-03-05", "2027-03-05"))
        assertEquals("2027-04-05", vira("2027-04-04", "2027-03-05"))
        assertEquals("2027-05-05", vira("2027-04-05", "2027-03-05"), "atrasou: vira no dia esperado")
        assertEquals("2027-05-08", vira("2027-04-08", "2027-03-05", "2027-04-08"))
        assertEquals("2027-04-05", vira("2027-03-16", "2027-03-05", "2027-03-15"), "um acerto dez dias depois não muda o dia")
        assertEquals("2027-02-28", vira("2027-01-31", "2027-01-31"), "no mês curto, o último dia")
        assertEquals("2027-03-31", vira("2027-02-28", "2027-01-31"))
        assertEquals("2027-04-01", vira("2027-03-02", "2027-03-05"), "o salário de amanhã ainda não conta")
    }
}
