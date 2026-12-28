package app.itauavisos.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** O que a revisão independente de 28/12/2026 achou: cada teste falhava antes da correção. Tudo inventado. */
class GuardadoRevisaoTest {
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


    @Test fun `duas linhas iguais no mesmo dia, uma desmarcada`() {
        digitar("2027-01-05", 200000)
        val p = plano("2027-01-20", "2027-01-01", guardou("2027-01-12", 30000), guardou("2027-01-12", 30000))
        livro.importar(p.itens, setOf(p.itens[0].gasto.id), ms("2027-01-20","18:00"), emptySet(), p.cobertura)
        assertTrue(total() == 260000L || painel().confira)
    }
    @Test fun `duas de nomes diferentes e mesmo valor, uma desmarcada`() {
        digitar("2027-01-05", 200000)
        val p = plano("2027-01-20", "2027-01-01", guardou("2027-01-12", 30000), retirou("2027-01-13", 5), l("2027-01-12", "TRANSF ENTRE CONTAS", "COFRINHOS", -30000))
        livro.importar(p.itens, p.itens.dropLast(1).map { it.gasto.id }.toSet(), ms("2027-01-20","18:00"), emptySet(), p.cobertura)
        assertTrue(painel().confira)
    }
    @Test fun `rever nomes depois de 60 dias`() {
        digitar("2027-01-05", 200000)
        importar("2027-01-20", "2027-01-01", l("2027-01-12", "DINHEIRO GUARDADO", "VIAGEM", -8000))
        livro.responderNome(livro.todos.map { it.id }, false)
        val g = livro.todos.single(); livro.escolher(g.id, "Outros")
        while (livro.paraEnviar(50).isNotEmpty()) livro.marcarEnviadas(livro.paraEnviar(50))
        livro.limpar(ms("2027-05-01")); reabrir()
        livro.reverRespostas()
        assertTrue(painel("2027-05-01").confira)
    }
    @Test fun `primeiro dia conta como conferido e o extrato seguinte prova que nao bate`() {
        digitar("2027-01-05", 200000)
        // 1o extrato sem saldo: a linha do cofrinho de 12/01 nao foi lida
        plano("2027-01-20", "2027-01-01", compra("2027-01-12", "LOJA A", 1000), naoLidas = 1).guardar("2027-01-20")
        // 2o extrato, com saldo: 12/01 nao bate
        val s = mapOf("2027-01-10" to 100000L, "2027-01-11" to 100000L, "2027-01-12" to 69000L, "2027-01-13" to 68000L, "2027-01-14" to 67000L)
        val p = plano("2027-01-25", "2027-01-10", compra("2027-01-12", "LOJA A", 1000), compra("2027-01-13", "LOJA B", 1000), compra("2027-01-14", "LOJA C", 1000), saldos = s)
        p.guardar("2027-01-25")
        assertTrue(painel().confira)
    }
    @Test fun `idem, so o primeiro dia do primeiro extrato, com saldo`() {
        digitar("2027-01-11", 200000)
        plano("2027-01-20", "2027-01-12", compra("2027-01-12", "LOJA A", 1000), compra("2027-01-13", "LOJA B", 1000), saldos = mapOf("2027-01-12" to 69000L, "2027-01-13" to 68000L)).guardar("2027-01-20")
        val s = mapOf("2027-01-10" to 100000L, "2027-01-11" to 100000L, "2027-01-12" to 69000L, "2027-01-13" to 68000L, "2027-01-14" to 67000L)
        val p = plano("2027-01-25", "2027-01-10", compra("2027-01-12", "LOJA A", 1000), compra("2027-01-13", "LOJA B", 1000), compra("2027-01-14", "LOJA C", 1000), saldos = s)
        p.guardar("2027-01-25")
        assertTrue(painel().confira)
    }
    @Test fun `periodo ate o fim do mes, emissao nao lida, colocado depois`() {
        digitar("2027-01-05", 200000)
        PlanoExtrato.montar(Extrato(listOf(guardou("2027-01-12", 30000), compra("2027-01-19", "LOJA A", 100)), emptyMap(), 0, 0, "2027-01-01" to "2027-01-31", null), livro, ms("2027-02-05")).guardar("2027-02-05")
        assertTrue(painel().ate!! <= "2027-01-19")
    }
    @Test fun `desfazer depois de marcar periodo com zero linhas`() {
        digitar("2027-01-05", 200000)
        importar("2027-01-20", "2027-01-01", guardou("2027-01-12", 30000))
        livro.apagar(tudo = false, agoraMs = ms("2027-01-21"))
        val p = plano("2027-01-21", "2027-01-01", guardou("2027-01-12", 30000))
        livro.importar(p.itens, emptySet(), ms("2027-01-21"), emptySet(), p.cobertura)
        livro.desfazerApagar(ms("2027-01-21","19:00"))
        assertEquals(230000L, total()); assertEquals(emptyList(), painel().deixados)
    }
    @Test fun `desfazer resposta depois de importar mais uma linha com o mesmo nome`() {
        digitar("2027-01-05", 200000)
        val a = l("2027-01-12", "DINHEIRO GUARDADO", "VIAGEM", -8000)
        importar("2027-01-20", "2027-01-01", a)
        val r = livro.responderNome(livro.todos.map { it.id }, true)!!
        importar("2027-01-20", "2027-01-01", a, l("2027-01-20", "DINHEIRO GUARDADO", "VIAGEM", -4000))
        assertFalse(livro.desfazerResposta(r))
        assertTrue(livro.todos.map { it.cofrinho }.distinct().size == 1)
    }
    @Test fun `nome com data no fim pergunta sempre`() {
        digitar("2027-01-05", 200000)
        importar("2027-01-20", "2027-01-01", l("2027-01-12", "DINHEIRO GUARDADO", "VIAGEM 12/01", -8000))
        livro.responderNome(livro.todos.map { it.id }, true)
        importar("2027-02-20", "2027-01-15", l("2027-02-12", "DINHEIRO GUARDADO", "VIAGEM 12/02", -8000))
        assertEquals(0, painel().perguntas.size)
    }
    @Test fun `noutra categoria, e a lista ja esqueceu`() {
        digitar("2027-01-05", 200000)
        importar("2027-01-20", "2027-01-01", guardou("2027-01-12", 30000))
        livro.corrigir(livro.todos.single().id, "Lazer", "", Alcance.SO_ESTE)
        while (livro.paraEnviar(50).isNotEmpty()) livro.marcarEnviadas(livro.paraEnviar(50))
        livro.limpar(ms("2027-05-01"))
        assertTrue(livro.todos.isNotEmpty())
    }
    @Test fun `pergunta por linha que ja esta no valor`() {
        importar("2027-01-20", "2027-01-01", l("2027-01-20", "DINHEIRO GUARDADO", "VIAGEM", -8000))
        digitar("2027-01-20", 200000, "19:00")
        assertEquals(0, painel().perguntas.size)
    }
    @Test fun `falta o extrato, com movimento contado naquele dia`() {
        digitar("2027-01-05", 200000)
        importar("2027-01-20", "2027-01-01", guardou("2027-01-20", 700))
        importar("2027-02-01", "2027-01-26", retirou("2027-01-28", 1000))
        assertEquals(2, painel().movimentos.size)
        assertTrue("pode não estar na conta" in TextosGuardado.avisos(painel()).single())
    }
    @Test fun `app que debita com nome de aplicativo`() {
        assertEquals(listOf(Cofrinho.FORA, Cofrinho.FORA, Cofrinho.TALVEZ), listOf("DEB AUT APLICATIVO" to "TAXI EXEMPLO", "PAGAMENTO APLICATIVO" to "X", "DEB SEGURO INVEST" to "").map { (t, d) -> plano("2027-01-20", "2027-01-01", l("2027-01-10", t, d, -100)).itens.single().gasto.cofrinho })
    }
    @Test fun `ida e volta do texto`() {
        digitar("2027-01-05", 200000)
        importar("2027-01-20", "2027-01-01", guardou("2027-01-07", 30000), l("2027-01-13", "DINHEIRO GUARDADO", "VIAGEM ç", -8000))
        livro.responderNome(livro.todos.filter { "VIAGEM" in it.quem }.map { it.id }, true)
        livro.responderData(livro.todos.first { it.centavos == 30000L }.id, true)
        livro.apagar(tudo = true, agoraMs = ms("2027-01-21")); digitar("2027-01-21", 7)
        val t = livro.paraTexto(); assertEquals(t, LivroCategorias.deTexto(t).paraTexto())
    }
    @Test fun `resposta sim tira dos gastos o que ele tinha classificado`() {
        digitar("2027-01-05", 200000)
        importar("2027-01-20", "2027-01-01", l("2027-01-12", "DEB SEGURO INVEST", "EXEMPLO", -8000))
        livro.escolher(livro.todos.single().id, "Transporte")
        assertTrue(TextosGuardado.pergunta(painel().perguntas.single(), painel()).endsWith("Se for, sai de Gastei ou Recebi."))
    }
    @Test fun `leitura sem cofrinho esconde a linha perdida`() {
        digitar("2027-01-05", 200000)
        // de verdade: guardou 300 em 12/01 (lida) e retirou 300 em 14/01 (nao lida), saldo certo
        val s = mapOf("2027-01-11" to 100000L, "2027-01-12" to 69000L, "2027-01-13" to 68000L, "2027-01-14" to 98000L, "2027-01-15" to 97000L)
        val p = plano("2027-01-20", "2027-01-01", guardou("2027-01-12", 30000), compra("2027-01-12", "A", 1000), compra("2027-01-13", "B", 1000), compra("2027-01-15", "C", 1000), saldos = s)
        p.guardar("2027-01-20")
        assertEquals(MotivoDaFalta.NAO_BATE, painel().falta?.motivo)
    }
    @Test fun `parece com aviso, comeca desmarcada, e outra do mesmo valor entra`() {
        val q = ms("2027-01-11"); livro.comecarEm(ms("2027-01-01")); digitar("2027-01-05", 200000)
        livro.acompanhar(listOf(Aviso(Apoio.id(1), "com.itau", q, q, "Feito. Pix enviado", "Você enviou R$ 100,00 para JOAO EXEMPLO.")), q)
        val p = plano("2027-01-20", "2027-01-01", guardou("2027-01-12", 10000), l("2027-01-12", "DINHEIRO GUARDADO", "VIAGEM", -10000))
        p.guardar("2027-01-20")
        assertEquals(listOf("2027-01-12"), painel().deixados)
    }
    @Test fun `meses fechados, emissao nao lida`() {
        digitar("2027-01-05", 200000)
        for ((de, ate, em) in listOf(Triple("2027-01-01", "2027-01-31", "2027-02-03"), Triple("2027-02-01", "2027-02-28", "2027-03-03")))
            repeat(2) { PlanoExtrato.montar(Extrato(listOf(compra(de, "A", 100), compra(ate, "A", 100)), emptyMap(), 0, 0, de to ate, null), livro, ms(em)).guardar(em) }
        assertEquals("2027-01-31" to "2027-01-31", painel().falta?.let { it.de to it.ate }, "sem a data da emissão, pede para conferir em vez de calar")
    }
    private fun ler(vararg t: String, corpo: ExtratoFalso.() -> Unit) = (LeitorExtrato.ler(ExtratoFalso().apply { titulo("extrato conta corrente"); t.forEach { titulo(it) }; titulo("Lançamentos"); cabecalho(); corpo() }.letras) as LeitorExtrato.Resultado.Lido).extrato
    @Test fun `o topo do extrato escrito de outros jeitos nunca vale mais dias do que devia`() {
        val c: ExtratoFalso.() -> Unit = { linha("08/01/2027", "COMPRA DÉBITO", "A", "-10,00") }
        for (t in listOf(
            arrayOf("período de visualização: 01/01/2027 até 31/01/2027", "emitido em 08 de janeiro de 2027"),
            arrayOf("período: 01/01/2027 até 31/01/2027 emitido em 08/01/2027 10:00"),
            arrayOf("emitido em 08/01/2027 10:00 período: 01/01/2027 até 31/01/2027"),
            arrayOf("período de visualização:", "01/01/2027 até 31/01/2027", "emitido em: 08/01/2027"),
            arrayOf("período: 01/01/2027 até 31/01/2027", "08/01/2027 10:00:00 agência 1234"),
            arrayOf("período: 01/01/2027 até 31/01/2027", "limite válido até 31/01/2027 23:59", "emitido em: 08/01/2027"),
            arrayOf("período: 01/01/2027 até 31/01/2027", "emitido em", "08/01/2027"),
        )) ler(*t, corpo = c).let {
            assertEquals("2027-01-01" to "2027-01-31", it.periodo, t.toList().toString())
            assertEquals("2027-01-07", CoberturaExtrato.de(it, ConferenciaExtrato.conferir(it), "2027-03-01").ate, t.toList().toString())
        }
        val depois = ler("período: 01/01/2027 até 08/01/2027", "emitido em: 08/01/2027 10:00") { c(); linha("11/01/2027", "COMPRA DÉBITO", "A", "-10,00") }
        assertEquals("2027-01-07", CoberturaExtrato.de(depois, ConferenciaExtrato.conferir(depois), "2027-03-01").ate)
    }
}
