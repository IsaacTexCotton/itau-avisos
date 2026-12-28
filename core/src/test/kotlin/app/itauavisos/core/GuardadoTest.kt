package app.itauavisos.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Quanto está guardado nos cofrinhos: o valor digitado mais o que o extrato traz (plano aprovado em 28/12/2026). Tudo inventado. */
class GuardadoTest {
    private var livro = LivroCategorias()
    private fun ms(dia: String, hora: String = "12:00") = Horas.paraMs("${dia}T$hora:00-03:00")
    private fun l(dia: String, tipo: String, desc: String, centavos: Long) = LinhaExtrato(dia, tipo, desc, centavos)
    private fun guardou(dia: String, centavos: Long) = l(dia, "SAÍDA APLIC AUTOMAT", "COFRINHOS", -centavos)
    private fun retirou(dia: String, centavos: Long) = l(dia, "RESGATE", "COFRINHOS", centavos)
    private fun compra(dia: String, loja: String, centavos: Long) = l(dia, "COMPRA DÉBITO", loja, -centavos)

    private fun plano(emitido: String, de: String, vararg linhas: LinhaExtrato, ate: String = emitido, saldos: Map<String, Long> = emptyMap(), naoLidas: Int = 0) =
        PlanoExtrato.montar(Extrato(linhas.toList(), saldos, 0, naoLidas, periodo = de to ate, emissao = emitido), livro, ms(emitido, "18:00"))
    /** Guarda tudo o que começa marcado, menos [menos]. */
    private fun PlanoExtrato.guardar(em: String, menos: (Gasto) -> Boolean = { false }, liberados: Set<String> = emptySet()) =
        livro.importar(itens, itens.filter { (it.marcado || Horas.dia(it.gasto.ms) in liberados) && !menos(it.gasto) }.map { it.gasto.id }.toSet(), ms(em, "18:00"), liberados, cobertura)
    private fun importar(emitido: String, de: String, vararg linhas: LinhaExtrato, ate: String = emitido) = plano(emitido, de, *linhas, ate = ate).guardar(emitido)
    private fun digitar(dia: String, centavos: Long, hora: String = "12:00") = livro.digitarGuardado(centavos, ms(dia, hora))
    private fun painel(hoje: String = "2027-03-31") = livro.guardado(ms(hoje, "23:00"))
    private fun total() = painel().total
    private fun reabrir() { livro = LivroCategorias.deTexto(livro.paraTexto()) }

    // ---------- a marca ----------

    private fun marca(tipo: String, desc: String = "", centavos: Long = -100) = plano("2027-01-20", "2027-01-01", l("2027-01-10", tipo, desc, centavos)).itens.single().gasto.cofrinho

    @Test fun `soma sozinho so o que fala de cofrinho e de guardar ou retirar`() {
        for ((t, d) in listOf(
            "RESGATE" to "COFRINHOS", "SAÍDA APLIC AUTOMAT" to "COFRINHOS", "SAÍDA APLIC AUTOMATCOFRINHOS" to "", "DINHEIRO GUARDADO" to "COFRINHOS", "DINHEIRO RETIRADO" to "COFRINHOS 07/01",
            "TRANSF ENTRE CONTAS" to "COFRINHOS", "RESGATE COFRINHO" to "", "APLICAÇÃO" to "Cofrinho",
        )) assertEquals(Cofrinho.SIM, marca(t, d), "$t | $d")
    }

    @Test fun `na duvida pergunta, e nunca soma calado`() {
        for ((t, d) in listOf(
            "IOF COFRINHOS" to "", "IR COFRINHO" to "", "TARIFA" to "COFRINHOS", "REND" to "COFRINHOS", "RESGATE IR" to "COFRINHOS", "ESTORNO APLIC" to "COFRINHOS", "TRANSFERENCIA" to "COFRINHO BAR",
            "DINHEIRO GUARDADO" to "VIAGEM", "RESGATE" to "VIAGEM", "RESGATE" to "CDB EXEMPLO", "APLICACAO CDB" to "", "CDB" to "ITAU", "INVESTIMENTO" to "", "SAIDA APLIC AUT" to "MAIS", "PIX ENVIADO" to "COFRINHOS",
        )) assertEquals(Cofrinho.TALVEZ, marca(t, d), "$t | $d")
    }

    @Test fun `o que nao tem a ver com guardar fica de fora`() {
        for ((t, d) in listOf(
            "PAGAMENTO FATURA CARTAO" to "", "TRANSFERENCIA" to "MARINA EXEMPLO", "PIX ENVIADO" to "JOAO EXEMPLO", "COMPRA DÉBITO" to "COFRINHO BAR", "SALÁRIO" to "EMPRESA EXEMPLO",
            "REND PAGO APLIC AUT MAIS" to "", "DEB AUT" to "LUZ EXEMPLO",
        )) assertEquals(Cofrinho.FORA, marca(t, d), "$t | $d")
    }

    @Test fun `o que soma sozinho e sempre E meu, mesmo com o tipo colado`() {
        val g = plano("2027-01-20", "2027-01-01", l("2027-01-10", "DINHEIROGUARDADO", "COFRINHOS", -100)).itens.single().gasto
        assertEquals(Cofrinho.SIM to Categorias.E_MEU, g.cofrinho to g.categoria)
    }

    // ---------- a conta ----------

    @Test fun `sem valor digitado nao ha total, nem pergunta`() {
        importar("2027-01-20", "2027-01-01", guardou("2027-01-10", 30000), l("2027-01-11", "RESGATE", "VIAGEM", 500))
        val p = painel()
        assertNull(p.valor); assertNull(p.total)
        assertEquals(0, p.perguntas.size)
        assertFalse(p.confira)
    }

    @Test fun `o digitado, mais o que guardou, menos o que retirou`() {
        digitar("2027-01-05", 200000)
        importar("2027-01-20", "2027-01-01", guardou("2027-01-12", 30000), retirou("2027-01-14", 15000), guardou("2027-01-18", 20000), compra("2027-01-13", "PADARIA EXEMPLO", 900))
        val p = painel()
        assertEquals(235000L, p.total)
        assertEquals(listOf(30000L, -15000L, 20000L), p.movimentos.map { it.centavos })
        assertEquals("2027-01-19", p.ate)
        assertFalse(p.confira)
        reabrir()
        assertEquals(235000L, total())
    }

    @Test fun `o que veio antes do dia digitado ja esta dentro do valor`() {
        digitar("2027-01-15", 200000)
        importar("2027-01-25", "2026-12-01", guardou("2026-12-20", 30000), retirou("2027-01-14", 5000))
        assertEquals(200000L, total())
        assertFalse(painel().confira)
    }

    @Test fun `o mesmo extrato de novo nao conta duas vezes`() {
        digitar("2027-01-05", 200000)
        repeat(2) { importar("2027-01-20", "2027-01-01", guardou("2027-01-12", 30000)) }
        importar("2027-01-25", "2027-01-01", guardou("2027-01-12", 30000), guardou("2027-01-22", 1000))
        assertEquals(231000L, total())
    }

    @Test fun `corrigir recomeca a conta do valor novo`() {
        digitar("2027-01-05", 200000)
        importar("2027-01-20", "2027-01-01", guardou("2027-01-12", 30000))
        digitar("2027-01-20", 231240, "20:00")
        assertEquals(231240L, total())
        assertEquals(0, painel().movimentos.size)
        importar("2027-02-10", "2027-01-10", guardou("2027-01-12", 30000), guardou("2027-02-01", 1000))
        assertEquals(232240L, total())
        assertFalse(painel().confira)
    }

    @Test fun `zero digitado vale, e total abaixo de zero pede para corrigir`() {
        digitar("2027-01-05", 0)
        assertEquals(0L, total())
        importar("2027-01-20", "2027-01-01", retirou("2027-01-12", 1000))
        assertTrue(painel().abaixoDeZero)
        assertTrue(painel().confira)
    }

    @Test fun `o cofrinho que ele pos em outra categoria sai da conta, e a tela diz`() {
        digitar("2027-01-05", 200000)
        importar("2027-01-20", "2027-01-01", guardou("2027-01-12", 30000))
        val g = livro.todos.single()
        livro.corrigir(g.id, "Lazer", "", Alcance.SO_ESTE)
        assertEquals(200000L, total())
        assertEquals(1, painel().emOutraCategoria)
        assertTrue(painel().confira)
        livro.corrigir(g.id, Categorias.E_MEU, "", Alcance.SO_ESTE)
        assertEquals(230000L, total())
    }

    // ---------- "é de um cofrinho?" ----------

    @Test fun `nome desconhecido pergunta uma vez, e a resposta vale para o mesmo nome`() {
        digitar("2027-01-05", 200000)
        importar("2027-01-20", "2027-01-01", l("2027-01-12", "DINHEIRO GUARDADO", "VIAGEM", -8000), l("2027-01-15", "DINHEIRO GUARDADO", "VIAGEM", -2000), l("2027-01-16", "RESGATE", "CDB EXEMPLO", 700))
        val p = painel()
        assertEquals(200000L, p.total)
        val nomes = p.perguntas.filterIsInstance<PerguntaGuardado.Nome>()
        assertEquals(listOf("RESGATE: CDB EXEMPLO" to 1, "DINHEIRO GUARDADO: VIAGEM" to 2), nomes.map { it.quem to it.ids.size })
        assertNotNull(livro.responderNome(nomes[1].ids, true))
        assertNotNull(livro.responderNome(nomes[0].ids, false))
        assertEquals(210000L, total())
        assertEquals(setOf(Categorias.E_MEU), livro.todos.filter { "VIAGEM" in it.quem }.map { it.categoria }.toSet(), "saiu dos gastos")
        reabrir()
        importar("2027-02-10", "2027-01-15", l("2027-02-03", "DINHEIRO GUARDADO", "VIAGEM", -4000), l("2027-02-04", "RESGATE", "CDB EXEMPLO", 900))
        assertEquals(214000L, total())
        assertEquals(0, painel().perguntas.size)
        assertEquals(0, livro.pendentes.size)
    }

    @Test fun `o script fica sabendo do que saiu dos gastos, e so disso`() {
        digitar("2027-01-05", 200000)
        importar("2027-01-20", "2027-01-01", l("2027-01-12", "DINHEIRO GUARDADO", "VIAGEM", -8000))
        livro.marcarEnviadas(livro.paraEnviar(50))
        livro.responderNome(livro.todos.map { it.id }, true)
        assertEquals(listOf(Categorias.E_MEU), livro.paraEnviar(50).map { it.categoria })
        livro.marcarEnviadas(livro.paraEnviar(50))
        importar("2027-02-10", "2027-01-15", l("2027-02-03", "DINHEIRO GUARDADO", "VIAGEM", -4000))
        assertEquals(0, livro.paraEnviar(50).size, "o É meu que o app põe na importação nunca foi ao script")
    }

    @Test fun `nada do guardado vai no pedido ao script`() {
        digitar("2027-01-05", 987654)
        importar("2027-01-20", "2027-01-01", l("2027-01-12", "DINHEIRO GUARDADO", "VIAGEM", -8000))
        livro.responderNome(livro.todos.map { it.id }, true)
        val pedido = ContratoEscolhas.montarPedido("c", livro.paraEnviar(50))
        for (t in listOf("987654", "995654", "cofrinho", "guardado", "VIAGEM", "SIM")) assertFalse(t in pedido, t)
    }

    @Test fun `linha de nome estranho que ele disse que e dele tambem pergunta`() {
        digitar("2027-01-05", 200000)
        importar("2027-01-20", "2027-01-01", l("2027-01-12", "MOV XPTO", "EXEMPLO", -8000), l("2027-01-12", "PAGAMENTO FATURA CARTAO", "", -500), l("2027-01-13", "PIX ENVIADO", "MARINA EXEMPLO", -300))
        assertEquals(0, painel().perguntas.size, "antes de ele responder, é um gasto como outro")
        livro.todos.filter { it.categoria.isEmpty() }.forEach { livro.escolher(it.id, Categorias.E_MEU) }
        assertEquals(listOf("MOV XPTO: EXEMPLO"), painel().perguntas.map { (it as PerguntaGuardado.Nome).quem }, "Pix e fatura não")
        livro.responderNome((painel().perguntas.single() as PerguntaGuardado.Nome).ids, true)
        assertEquals(208000L, total())
    }

    @Test fun `resposta errada se desfaz, e o nao se reve depois`() {
        digitar("2027-01-05", 200000)
        importar("2027-01-20", "2027-01-01", l("2027-01-12", "DINHEIRO GUARDADO", "VIAGEM", -8000))
        val id = livro.todos.single().id
        val r = livro.responderNome(listOf(id), true)!!
        assertTrue(livro.desfazerResposta(r))
        assertEquals("" to 200000L, livro.gasto(id)!!.categoria to total())
        assertEquals(1, painel().perguntas.size)
        livro.responderNome(listOf(id), false)
        assertEquals(1, painel().respostas)
        reabrir()
        livro.reverRespostas()
        assertEquals(1, painel().perguntas.size)
        assertEquals(0, painel().respostas)
    }

    // ---------- "já estava no valor que você digitou?" ----------

    @Test fun `movimento perto do dia digitado pergunta, e a resposta decide`() {
        digitar("2027-01-05", 200000)
        importar("2027-01-20", "2027-01-01", guardou("2027-01-05", 100), guardou("2027-01-10", 3000), guardou("2027-01-11", 50000))
        val datas = painel().perguntas.map { it as PerguntaGuardado.Data }
        assertEquals(listOf("2027-01-10" to 3000L, "2027-01-05" to 100L), datas.map { it.dia to it.centavos })
        assertEquals(253000L, total(), "sem resposta: o do próprio dia não soma, os outros somam")
        assertTrue(painel().confira)
        livro.responderData(datas[0].id, jaEstava = true)
        livro.responderData(datas[1].id, jaEstava = false)
        assertEquals(250100L, total())
        assertFalse(painel().confira)
        reabrir()
        assertEquals(250100L, total())
    }

    @Test fun `as duas viradas em que o banco pode datar cinco dias depois perguntam`() {
        for ((feito, datado) in listOf("2026-12-30" to "2027-01-04", "2027-02-05" to "2027-02-10")) {
            livro = LivroCategorias()
            digitar(feito, 210000, "22:00")
            importar("2027-02-15", "2026-12-01", guardou(datado, 10000))
            assertEquals(datado, (painel().perguntas.single() as PerguntaGuardado.Data).dia)
        }
    }

    @Test fun `o que ja estava no app quando ele digitou nao pergunta`() {
        importar("2027-01-05", "2026-12-20", guardou("2027-01-05", 100))
        digitar("2027-01-05", 200000, "19:00")
        assertEquals(0, painel().perguntas.size)
        assertEquals(200000L, total())
    }

    @Test fun `apagar o extrato e colocar de novo guarda as respostas`() {
        digitar("2027-01-05", 200000)
        val linhas = arrayOf(guardou("2027-01-07", 3000), l("2027-01-12", "DINHEIRO GUARDADO", "VIAGEM", -8000))
        importar("2027-01-20", "2027-01-01", *linhas)
        livro.responderNome(livro.todos.filter { "VIAGEM" in it.quem }.map { it.id }, true)
        livro.responderData(livro.todos.single { it.centavos == 3000L }.id, jaEstava = true)
        assertEquals(208000L, total())
        livro.apagar(tudo = false, agoraMs = ms("2027-01-21"))
        assertEquals(200000L, total())
        assertNull(painel().ate, "só vale o que ele digitou")
        reabrir()
        importar("2027-01-22", "2027-01-01", *linhas)
        assertEquals(208000L, total())
        assertEquals(0, painel().perguntas.size)
    }

    // ---------- até que dia vale ----------

    @Test fun `o dia em que o extrato foi tirado nao vale como completo`() {
        digitar("2027-01-05", 200000)
        importar("2027-01-20", "2027-01-01", guardou("2027-01-20", 700))
        val p = painel()
        assertEquals("2027-01-19", p.ate)
        assertEquals(200700L, p.total)
        assertEquals(1, p.depois)
    }

    @Test fun `extrato tirado num dia e colocado no app dias depois vale so ate a vespera de quando foi tirado`() {
        digitar("2027-03-05", 100000)
        PlanoExtrato.montar(Extrato(listOf(guardou("2027-03-12", 5000)), emptyMap(), 0, 0, "2027-03-01" to "2027-03-20", "2027-03-20"), livro, ms("2027-03-25")).guardar("2027-03-25")
        assertEquals("2027-03-19", painel().ate)
    }

    @Test fun `faltou um pedaco do extrato, e o proximo fecha`() {
        digitar("2027-01-05", 200000)
        importar("2027-01-20", "2027-01-01", guardou("2027-01-12", 30000))
        importar("2027-02-01", "2027-01-26", retirou("2027-01-28", 1000))
        val f = painel().falta!!
        assertEquals(Triple("2027-01-20", "2027-01-25", MotivoDaFalta.EXTRATO), Triple(f.de, f.ate, f.motivo))
        assertEquals("2027-01-19", painel().ate)
        assertTrue(painel().confira)
        // Nada novo no período: guardar com zero linhas fecha a falta.
        val p = plano("2027-02-01", "2027-01-18", retirou("2027-01-28", 1000))
        assertEquals(0, p.guardar("2027-02-01"))
        assertNull(painel().falta)
        assertEquals("2027-01-31", painel().ate)
        reabrir()
        assertFalse(painel().confira)
    }

    @Test fun `dois meses fechados seguidos nao acusam falta`() {
        digitar("2027-01-05", 200000)
        importar("2027-02-03", "2027-01-01", guardou("2027-01-12", 30000), ate = "2027-01-31")
        importar("2027-03-03", "2027-02-01", guardou("2027-02-12", 1000), ate = "2027-02-28")
        assertNull(painel().falta)
        assertEquals("2027-02-28", painel().ate)
    }

    @Test fun `sem o periodo escrito no PDF vale do primeiro ao penultimo dia lido`() {
        digitar("2027-01-05", 200000)
        val p = PlanoExtrato.montar(Extrato(listOf(compra("2027-01-02", "LOJA EXEMPLO", 100), guardou("2027-01-12", 30000), compra("2027-01-15", "LOJA EXEMPLO", 100)), emptyMap(), 0), livro, ms("2027-01-20"))
        p.guardar("2027-01-20")
        assertEquals("2027-01-14", painel().ate)
        assertNull(painel().falta)
    }

    @Test fun `dia que nao bate com o saldo nao vale, nem liberado`() {
        digitar("2027-01-05", 200000)
        val saldos = mapOf("2027-01-09" to 100000L, "2027-01-10" to 99000L, "2027-01-11" to 68000L, "2027-01-12" to 67000L, "2027-01-13" to 66000L)
        val p = plano("2027-01-14", "2027-01-05", compra("2027-01-10", "LOJA A", 1000), compra("2027-01-11", "LOJA B", 1000), compra("2027-01-12", "LOJA C", 1000), compra("2027-01-13", "LOJA D", 1000), saldos = saldos)
        assertEquals(listOf("2027-01-11"), p.conferido.naoFecham.map { it.de })
        p.guardar("2027-01-14", liberados = setOf("2027-01-11"))
        val f = painel().falta!!
        assertEquals(Triple("2027-01-11", "2027-01-11", MotivoDaFalta.NAO_BATE), Triple(f.de, f.ate, f.motivo))
    }

    @Test fun `linha do cofrinho deixada de fora fica escrita, ate entrar`() {
        digitar("2027-01-05", 200000)
        val linhas = arrayOf(guardou("2027-01-12", 30000), guardou("2027-01-14", 500), compra("2027-01-15", "LOJA EXEMPLO", 100))
        plano("2027-01-20", "2027-01-01", *linhas).guardar("2027-01-20", menos = { it.centavos == 30000L })
        assertEquals(200500L, total())
        assertEquals(listOf("2027-01-12"), painel().deixados)
        assertTrue(painel().confira)
        val p = plano("2027-01-21", "2027-01-01", *linhas)
        livro.importar(p.itens, p.itens.map { it.gasto.id }.toSet(), ms("2027-01-21"), emptySet(), p.cobertura)
        assertEquals(230500L, total())
        assertEquals(emptyList(), painel().deixados)
        assertFalse(painel().confira)
    }

    @Test fun `cofrinho do mesmo valor de um pix avisado entra sem duvida`() {
        val quando = ms("2027-01-08")
        livro.comecarEm(ms("2027-01-01"))
        livro.acompanhar(listOf(Aviso(Apoio.id(1), "com.itau", quando, quando, "Feito. Pix enviado", "Você enviou R$ 100,00 para JOAO EXEMPLO.")), ms("2027-01-08"))
        assertEquals(SituacaoItem.NOVO, plano("2027-01-20", "2027-01-01", l("2027-01-10", "DINHEIRO GUARDADO", "COFRINHOS", -10000)).itens.single().situacao)
    }

    @Test fun `leitura incompleta e saldo sem o cofrinho aparecem como observacao`() {
        digitar("2027-01-05", 200000)
        plano("2027-01-20", "2027-01-01", guardou("2027-01-12", 30000), naoLidas = 2).guardar("2027-01-20")
        assertTrue(painel().linhasNaoLidas)
        assertTrue(painel().semConferencia, "o extrato não trouxe saldo para conferir")
        assertFalse(painel().confira)
        digitar("2027-01-21", 1)
        assertFalse(painel().linhasNaoLidas)
    }

    @Test fun `so retiradas no extrato levanta a suspeita de nome que o app nao conhece`() {
        digitar("2027-01-05", 200000)
        importar("2027-01-20", "2027-01-01", retirou("2027-01-12", 1000))
        assertTrue(painel().soRetiradas)
        importar("2027-02-10", "2027-01-10", retirou("2027-01-12", 1000), guardou("2027-02-01", 50))
        assertFalse(painel().soRetiradas)
    }

    @Test fun `relogio adiantado ao digitar pede para corrigir`() {
        digitar("2027-06-01", 200000)
        assertTrue(painel("2027-01-10").noFuturo)
        assertTrue(painel("2027-01-10").confira)
    }

    // ---------- sessenta dias ----------

    @Test fun `depois de sessenta dias o total e o mesmo, e nenhuma pergunta some`() {
        digitar("2027-01-05", 200000)
        importar("2027-01-20", "2027-01-01", guardou("2027-01-12", 30000), l("2027-01-13", "DINHEIRO GUARDADO", "VIAGEM", -8000), l("2027-01-14", "RESGATE", "CDB EXEMPLO", 900), guardou("2027-01-07", 400), compra("2027-01-13", "LOJA EXEMPLO", 100))
        while (livro.paraEnviar(50).isNotEmpty()) livro.marcarEnviadas(livro.paraEnviar(50))
        val antes = painel()
        livro.limpar(ms("2027-05-01")); reabrir(); livro.limpar(ms("2027-05-02"))
        assertEquals(antes.total to antes.perguntas.map { it.toString() }, painel().let { it.total to it.perguntas.map { q -> q.toString() } })
        assertEquals(setOf("DINHEIRO GUARDADO: VIAGEM", "RESGATE: CDB EXEMPLO"), livro.todos.map { it.quem }.toSet(), "as outras saem da lista")
        livro.responderNome(livro.todos.filter { "VIAGEM" in it.quem }.map { it.id }, true)
        assertEquals(238400L, total())
        // Respondida, ela fica na lista, para ele poder responder de novo.
        livro.responderNome(livro.todos.filter { "CDB" in it.quem }.map { it.id }, false)
        while (livro.paraEnviar(50).isNotEmpty()) livro.marcarEnviadas(livro.paraEnviar(50))
        livro.limpar(ms("2027-05-02")); reabrir()
        assertEquals(2, livro.todos.size)
        assertEquals(238400L, total())
        livro.reverRespostas()
        assertEquals(2, painel().perguntas.count { it is PerguntaGuardado.Nome })
        assertEquals("", livro.todos.single { "VIAGEM" in it.quem }.categoria, "o É meu que veio da resposta sai com ela")
    }

    @Test fun `responder de novo desfaz um sim errado, mas nao o É meu que ele pos a mao`() {
        digitar("2027-01-05", 200000)
        importar("2027-01-20", "2027-01-01", l("2027-01-13", "DINHEIRO GUARDADO", "VIAGEM", 900), l("2027-01-14", "CREDITO ESTRANHO", "", 500))
        val estranho = livro.todos.single { "ESTRANHO" in it.quem }.id
        livro.corrigir(estranho, Categorias.E_MEU, "", Alcance.SO_ESTE)
        painel().perguntas.filterIsInstance<PerguntaGuardado.Nome>().forEach { livro.responderNome(it.ids, true) }
        assertEquals(198600L, total())
        livro.reverRespostas(); reabrir()
        assertEquals(200000L, total())
        assertEquals(2, painel().perguntas.size)
        assertEquals(setOf("", Categorias.E_MEU), livro.todos.map { it.categoria }.toSet())
        painel().perguntas.filterIsInstance<PerguntaGuardado.Nome>().forEach { livro.responderNome(it.ids, false) }
        assertEquals(1, livro.todos.count { it.categoria.isEmpty() }, "volta a esperar a categoria")
    }

    // ---------- apagar e desfazer ----------

    @Test fun `apagar tudo leva o valor digitado, e o desfazer devolve`() {
        digitar("2027-01-05", 200000)
        importar("2027-01-20", "2027-01-01", guardou("2027-01-12", 30000))
        val r = livro.apagar(tudo = true, agoraMs = ms("2027-01-21"))!!
        assertEquals(1 to true, r.quantos to r.temGuardado)
        assertNull(painel().valor)
        reabrir()
        livro.desfazerApagar(ms("2027-01-22"))
        assertEquals(230000L, total())
        assertFalse(painel().confira)
    }

    @Test fun `quem so digitou o valor tambem consegue apagar`() {
        digitar("2027-01-05", 200000)
        assertNull(livro.apagar(tudo = false, agoraMs = ms("2027-01-06")), "não há extrato")
        val r = livro.apagar(tudo = true, agoraMs = ms("2027-01-06"))!!
        assertEquals(0 to true, r.quantos to r.temGuardado)
        reabrir()
        assertNull(painel().valor)
        assertNotNull(livro.podeDesfazer(ms("2027-01-07")))
        livro.desfazerApagar(ms("2027-01-07"))
        assertEquals(200000L, total())
    }

    @Test fun `no desfazer fica o valor mais novo, e a resposta antiga nao vale para ele`() {
        digitar("2027-01-05", 200000)
        importar("2027-01-08", "2027-01-01", guardou("2027-01-07", 30000))
        livro.responderData(livro.todos.single().id, jaEstava = false)
        assertEquals(230000L, total())
        livro.apagar(tudo = true, agoraMs = ms("2027-01-08", "19:00"))
        digitar("2027-01-08", 230000, "20:00")
        livro.desfazerApagar(ms("2027-01-08", "21:00"))
        assertEquals(230000L, total())
        assertEquals(0, painel().perguntas.size)
    }

    @Test fun `o cofrinho resolvido pela memoria continua E meu depois de um desfazer`() {
        digitar("2027-01-05", 200000)
        importar("2027-01-20", "2027-01-01", l("2027-01-12", "DINHEIRO GUARDADO", "VIAGEM", -8000))
        livro.responderNome(livro.todos.map { it.id }, true)
        importar("2027-02-10", "2027-01-15", l("2027-02-03", "DINHEIRO GUARDADO", "VIAGEM", -4000))
        livro.apagar(tudo = false, agoraMs = ms("2027-02-11"))
        livro.desfazerApagar(ms("2027-02-11"))
        assertEquals(212000L, total())
    }

    // ---------- arquivo ----------

    @Test fun `caderno da versao anterior abre igual, sem valor nenhum`() {
        importar("2027-01-20", "2027-01-01", guardou("2027-01-12", 30000), compra("2027-01-13", "LOJA EXEMPLO", 100))
        val antigo = livro.paraTexto().lines().joinToString("\n") { x -> if (x.startsWith("gasto\t")) x.split('\t').take(20).joinToString("\t") else x }
        val quantos = livro.todos.size
        livro = LivroCategorias.deTexto(antigo)
        assertEquals(quantos, livro.todos.size)
        assertNull(painel().valor)
        digitar("2027-01-21", 5000)
        assertEquals(5000L, total())
    }

    // ---------- o que se digita ----------

    @Test fun `o campo aceita zero e recusa negativo`() {
        assertEquals(listOf(236240L, 236240L, 236200L, 0L, 0L), listOf("2.362,40", "2362,4", "R$ 2362", "0", "0,00").map { Dinheiro.lerComZero(it) })
        for (t in listOf("", "-5", "23.62", "abc")) assertNull(Dinheiro.lerComZero(t), t)
        assertNull(Dinheiro.ler("0"), "nos outros campos, zero continua não valendo")
    }
}
