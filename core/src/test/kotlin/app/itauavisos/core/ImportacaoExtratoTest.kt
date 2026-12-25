package app.itauavisos.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** O extrato dentro do caderno das categorias: o que entra, o que já estava e o que parece repetido. Tudo inventado. */
class ImportacaoExtratoTest {
    private val agora = Horas.paraMs("2026-12-22T18:00:00-03:00")
    private val dia = 86_400_000L
    private var n = 0
    private val livro = LivroCategorias().apply { comecarEm(agora - 90 * dia); relogio = { agora } }

    private fun l(data: String, tipo: String, desc: String, centavos: Long) = LinhaExtrato(data, tipo, desc, centavos)
    private fun compra(data: String, loja: String, centavos: Long) = l(data, "COMPRA DÉBITO", loja, -centavos)
    private fun plano(vararg linhas: LinhaExtrato, saldos: Map<String, Long> = emptyMap(), em: Long = agora) =
        PlanoExtrato.montar(Extrato(linhas.toList(), saldos, 0), livro, em)
    private fun PlanoExtrato.guardarMarcados(em: Long = agora) = livro.importar(itens, itens.filter { it.marcado }.map { it.gasto.id }.toSet(), em)
    private fun PlanoExtrato.situacoes() = itens.map { it.situacao }

    private fun chega(titulo: String, texto: String, hora: String): Gasto {
        val ms = Horas.paraMs(hora)
        livro.acompanhar(listOf(Aviso(Apoio.id(++n), "com.itau", ms, ms, titulo, texto)), agora)
        return livro.gasto(Apoio.id(n))!!
    }
    private fun avisoCompra(loja: String, valor: String, hora: String) = chega("Compra aprovada", "Compra de R$ $valor aprovada no cartão final #a1b2, em $loja.", hora)
    private fun avisoPix(nome: String, valor: String, hora: String) = chega("Feito. Pix enviado", "Você enviou R$ $valor para $nome.", hora)

    // ---------- o que cada linha vira ----------

    @Test fun `compra, pix e salario viram gastos como os dos avisos`() {
        val g = plano(
            compra("2026-12-05", "PADARIA EXEMPLO", 1000),
            l("2026-12-05", "PIX ENVIADO", "MARINA EXEMPLO", -2000),
            l("2026-12-05", "PIX RECEBIDO", "JOAO EXEMPLO", 3000),
            l("2026-12-05", "PAGAMENTO DE PIX QRCODE", "LOJA EXEMPLO", -4000),
            l("2026-12-05", "SALÁRIO", "EMPRESA EXEMPLO", 290000),
        ).itens.map { it.gasto }
        assertEquals(listOf(Especie.COMPRA, Especie.PIX_ENVIADO, Especie.PIX_RECEBIDO, Especie.PIX_ENVIADO, Especie.OUTRO), g.map { it.especie })
        assertEquals(listOf(1000L, 2000L, 3000L, 4000L, 290000L), g.map { it.centavos })
        assertEquals("SALÁRIO: EMPRESA EXEMPLO", g.last().quem)
        assertTrue(g.last().pedeEntrada)
        assertEquals("2026-12-05", Horas.dia(g.first().ms))
        assertTrue(g.all { it.id.matches(Regex("[0-9a-f]{64}")) })
        assertEquals(g.size, g.map { it.id }.toSet().size)
    }

    @Test fun `so o que foi marcado entra, e sem categoria vira card`() {
        val p = plano(compra("2026-12-05", "PADARIA EXEMPLO", 1000), compra("2026-12-06", "MERCADO EXEMPLO", 2000))
        assertEquals(0, livro.todos.size)
        assertEquals(1, livro.importar(p.itens, setOf(p.itens[0].gasto.id), agora))
        assertEquals(listOf("PADARIA EXEMPLO"), livro.pendentes.map { it.quem })
    }

    @Test fun `lugar que o app ja conhece entra com a categoria, e pix pergunta`() {
        livro.escolher(avisoCompra("Padaria Exemplo", "9,00", "2026-12-20T10:00:00-03:00").id, "Mercado")
        plano(compra("2026-12-05", "PADARIA EXEMPLO", 1000), l("2026-12-05", "PIX ENVIADO", "MARINA EXEMPLO", -2000)).guardarMarcados()
        assertEquals(listOf("MARINA EXEMPLO"), livro.pendentes.map { it.quem })
        val padaria = livro.todos.single { it.centavos == 1000L }
        assertEquals("Mercado" to Origem.APP, padaria.categoria to padaria.origem)
    }

    @Test fun `cofrinho e fatura entram como E meu e nao vao ao script`() {
        plano(
            l("2026-12-05", "RESGATE", "COFRINHOS", 5000), l("2026-12-06", "SAÍDA APLIC AUTOMAT", "COFRINHOS", -100),
            l("2026-12-07", "PAGAMENTO FATURA CARTAO", "", -90000),
        ).guardarMarcados()
        assertEquals(setOf(Categorias.E_MEU), livro.todos.map { it.categoria }.toSet())
        assertEquals(0, livro.paraEnviar(50).size)
        assertEquals(0, livro.pendentes.size)
    }

    @Test fun `cofrinho que so aparece na descricao tambem entra como E meu`() {
        plano(
            l("2026-12-05", "DINHEIRO GUARDADO", "COFRINHOS", -16280), l("2026-12-06", "TRANSFERENCIA", "Cofrinho", -200),
            l("2026-12-07", "DINHEIRO RETIRADO", "COFRINHOS 07/12", 5000), l("2026-12-08", "TRANSF ENTRE CONTAS", "COFRINHOS", -300), l("2026-12-09", "Transferência recebida", "COFRINHOS", 400),
        ).guardarMarcados()
        assertEquals(setOf(Categorias.E_MEU), livro.todos.map { it.categoria }.toSet())
        assertEquals(0, livro.pendentes.size)
        assertEquals(0, livro.paraEnviar(50).size)
    }

    @Test fun `na duvida sobre o cofrinho, pergunta`() {
        plano(
            // Um nome a mais pode ser de uma loja ou de uma pessoa, e um pagamento ou uma tarifa é gasto.
            l("2026-12-05", "TRANSFERENCIA", "COFRINHO BAR", -1000), l("2026-12-05", "PAGTO BOLETO", "COFRINHOS", -2000), l("2026-12-05", "DEB AUT", "COFRINHOS", -3000),
            l("2026-12-05", "TARIFA", "COFRINHOS", -4000), l("2026-12-05", "PIX ENVIADO", "COFRINHOS", -5000), l("2026-12-05", "COMPRA DÉBITO", "COFRINHOS", -6000),
            l("2026-12-05", "ESTORNO DE COMPRA DÉBITO", "COFRINHOS", 7000),
        ).guardarMarcados()
        assertEquals(7, livro.pendentes.size)
    }

    @Test fun `rendimento, imposto e dinheiro de outra pessoa nao viram E meu por causa do cofrinho na descricao`() {
        val tipos = listOf("CREDITO DE RENDIMENTO", "REMUNERACAO", "CASHBACK", "IMPOSTO DE RENDA", "IRRF", "IR SOBRE APLICADO", "MULTA", "ANUIDADE", "CARTAO DE CREDITO", "TED RECEBIDA",
            "DEPOSITO", "TARIFA DE TRANSFERENCIA", "IOF DINHEIRO GUARDADO", "RENDIMENTO DO DINHEIRO GUARDADO", "UM TIPO QUE NINGUEM VIU",
            // Abreviados, e com uma palavra de mudar de lugar no meio.
            "DEB IR APLICACAO", "I.R. S/ TRANSFERENCIA", "RETENCAO IR TRANSF", "TAR TRANSF", "TX TRANSF", "RENTAB DINHEIRO GUARDADO", "JURO DINHEIRO GUARDADO", "CASHBACK GUARDADO", "RETIRADA CAIXA",
            "TRANSFERENCIA TED", "DINHEIRO")
        plano(*tipos.mapIndexed { i, t -> l("2026-12-05", t, "COFRINHOS", if (i % 2 == 0) 100L + i else -100L - i) }.toTypedArray()).guardarMarcados()
        assertEquals(tipos.toSet(), livro.pendentes.map { it.quem.substringBefore(": ") }.toSet())
    }

    @Test fun `nome de loja com investimento ou cofrinho continua compra`() {
        assertEquals("", plano(compra("2026-12-05", "RESGATE COFRINHO BAR", 1000)).itens.single().gasto.categoria)
    }

    @Test fun `conta de consumo em debito automatico pergunta, em vez de virar E meu`() {
        plano(
            l("2026-12-05", "DEBITO AUTOMATICO FATURA", "OPERADORA EXEMPLO", -5000), l("2026-12-05", "PAGAMENTO BOLETO INVESTCRED", "", -100),
            l("2026-12-05", "PAGAMENTO CARTORIO", "", -200), l("2026-12-05", "DEBITO APLICATIVO", "", -300),
        ).itens.forEach { assertEquals("", it.gasto.categoria, it.gasto.quem) }
        plano(l("2026-12-05", "FATURA PAGA ITAUCARD", "", -1), l("2026-12-05", "PAGTO CARTAO CREDITO", "", -2), l("2026-12-05", "APLICACAO CDB", "", -3))
            .itens.forEach { assertEquals(Categorias.E_MEU, it.gasto.categoria, it.gasto.quem) }
    }

    @Test fun `rendimento e outra entrada, sem perguntar`() {
        plano(l("2026-12-05", "REND PAGO APLIC AUT MAIS", "", 12)).guardarMarcados()
        assertEquals(Categorias.OUTRAS_ENTRADAS, livro.todos.single().categoria)
        assertEquals(1, livro.paraEnviar(50).size)
    }

    @Test fun `estorno acompanha a compra do mesmo lugar e valor, mesmo listado antes dela`() {
        plano(l("2026-12-06", "ESTORNO DE COMPRA DÉBITO", "LOJA EXEMPLO", 7000), compra("2026-12-06", "LOJA EXEMPLO", 7000), compra("2026-12-05", "OUTRA", 7000)).guardarMarcados()
        val estorno = livro.todos.single { it.especie == Especie.ESTORNO }
        val dela = livro.todos.single { it.quem == "LOJA EXEMPLO" && it.especie == Especie.COMPRA }
        assertEquals(dela.id, estorno.segue)
        livro.escolher(dela.id, "Compras")
        assertEquals("Compras", livro.gasto(estorno.id)!!.categoria)
    }

    // ---------- o que já tinha chegado por aviso ----------

    @Test fun `o que chegou por aviso nao entra de novo`() {
        avisoCompra("Padaria Exemplo", "10,00", "2026-12-05T08:00:00-03:00")
        avisoPix("Marina Exemplo da Silva", "20,00", "2026-12-05T09:00:00-03:00")
        val p = plano(compra("2026-12-05", "PADARIA EXEMPLO", 1000), l("2026-12-05", "PIX ENVIADO", "MARINA EXEMPLO DA S", -2000))
        assertEquals(listOf(SituacaoItem.JA_AVISADO, SituacaoItem.JA_AVISADO), p.situacoes())
        assertTrue(p.itens.none { it.marcado })
    }

    @Test fun `compra do fim de semana ou o pix do feriado cai no extrato ate 4 dias depois`() {
        avisoCompra("Padaria Exemplo", "10,00", "2026-12-04T20:00:00-03:00")
        avisoPix("Marina Exemplo", "20,00", "2026-12-04T20:00:00-03:00")
        assertEquals(
            listOf(SituacaoItem.JA_AVISADO, SituacaoItem.JA_AVISADO),
            plano(compra("2026-12-08", "PADARIA EXEMPLO", 1000), l("2026-12-08", "PIX ENVIADO", "MARINA EXEMPLO", -2000)).situacoes(),
        )
        assertEquals(listOf(SituacaoItem.NOVO), plano(compra("2026-12-09", "PADARIA EXEMPLO", 1000)).situacoes())
    }

    @Test fun `aviso de depois da linha nunca e o mesmo gasto`() {
        avisoCompra("Padaria Exemplo", "10,00", "2026-12-06T08:00:00-03:00")
        assertEquals(listOf(SituacaoItem.NOVO), plano(compra("2026-12-05", "PADARIA EXEMPLO", 1000)).situacoes())
    }

    @Test fun `tres linhas iguais e dois avisos deixam uma nova`() {
        repeat(2) { avisoCompra("Padaria Exemplo", "10,00", "2026-12-05T0${8 + it}:00:00-03:00") }
        val s = plano(*Array(3) { compra("2026-12-05", "PADARIA EXEMPLO", 1000) }).situacoes()
        assertEquals(2, s.count { it == SituacaoItem.JA_AVISADO })
        assertEquals(1, s.count { it == SituacaoItem.NOVO })
    }

    @Test fun `o aviso do mesmo dia vem antes do de dias anteriores`() {
        avisoCompra("Padaria Exemplo", "10,00", "2026-12-04T08:00:00-03:00")
        avisoCompra("Padaria Exemplo", "10,00", "2026-12-05T08:00:00-03:00")
        // Listadas da mais nova para a mais velha: a do dia 5 não pode pegar o aviso do dia 4 e deixar a do dia 4 sem par.
        assertEquals(
            listOf(SituacaoItem.JA_AVISADO, SituacaoItem.JA_AVISADO),
            plano(compra("2026-12-05", "PADARIA EXEMPLO", 1000), compra("2026-12-04", "PADARIA EXEMPLO", 1000)).situacoes(),
        )
    }

    @Test fun `mesmo valor com outro nome so parece, e comeca desmarcado`() {
        val a = avisoPix("Marina Exemplo", "50,00", "2026-12-05T09:00:00-03:00")
        val i = plano(compra("2026-12-05", "POSTO EXEMPLO", 5000)).itens.single()
        assertEquals(SituacaoItem.PARECE, i.situacao)
        assertEquals(a.id, i.parecido?.id)
        assertFalse(i.marcado)
    }

    @Test fun `maria silva e maria souza sao pessoas diferentes`() {
        avisoPix("Maria Silva", "50,00", "2026-12-05T09:00:00-03:00")
        assertEquals(listOf(SituacaoItem.PARECE), plano(l("2026-12-05", "PIX ENVIADO", "MARIA SOUZA", -5000)).situacoes())
    }

    @Test fun `aviso sem nome combina com a linha do mesmo tipo`() {
        chega("Feito. Pix enviado", "Você enviou R$ 50,00.", "2026-12-05T09:00:00-03:00")
        assertEquals(listOf(SituacaoItem.JA_AVISADO), plano(l("2026-12-05", "PIX ENVIADO", "MARIA SOUZA", -5000)).situacoes())
    }

    @Test fun `entrada nao casa com saida do mesmo valor`() {
        avisoPix("Marina Exemplo", "50,00", "2026-12-05T09:00:00-03:00")
        assertEquals(listOf(SituacaoItem.NOVO), plano(l("2026-12-05", "PIX RECEBIDO", "MARINA EXEMPLO", 5000)).situacoes())
    }

    @Test fun `compra parcelada nunca esta no extrato da conta`() {
        chega("Compra aprovada", "Compra de R$ 100,00 em 2x aprovada no cartão final #a1b2, em LOJA EXEMPLO.", "2026-12-05T09:00:00-03:00")
        assertEquals(listOf(SituacaoItem.NOVO), plano(compra("2026-12-05", "LOJA EXEMPLO", 10000)).situacoes())
    }

    @Test fun `salario lancado a mao aparece como parecido`() {
        livro.lancarSalario("f".repeat(64), 290000, Horas.paraMs("2026-12-05T12:00:00-03:00"))
        assertEquals(listOf(SituacaoItem.PARECE), plano(l("2026-12-05", "SALÁRIO", "EMPRESA", 290000)).situacoes())
    }

    // ---------- importar de novo ----------

    @Test fun `o mesmo extrato de novo nao duplica, nem depois de a lista esquecer`() {
        val linhas = arrayOf(compra("2026-12-05", "PADARIA EXEMPLO", 1000), compra("2026-12-05", "PADARIA EXEMPLO", 1000))
        avisoPix("Marina Exemplo", "20,00", "2026-12-05T09:00:00-03:00")
        val pix = l("2026-12-05", "PIX ENVIADO", "MARINA EXEMPLO", -2000)
        plano(*linhas, pix).guardarMarcados()
        assertEquals(3, livro.todos.size)
        assertEquals(setOf(SituacaoItem.JA_ENTROU), plano(*linhas, pix).situacoes().toSet())

        val depois = agora + 61 * dia
        livro.marcarEnviadas(livro.paraEnviar(50))
        livro.limpar(depois)
        assertEquals(0, livro.todos.size)
        val s = plano(*linhas, pix, compra("2026-12-05", "PADARIA EXEMPLO", 1000), em = depois).situacoes()
        assertEquals(listOf(SituacaoItem.JA_ENTROU, SituacaoItem.JA_ENTROU, SituacaoItem.JA_ENTROU, SituacaoItem.NOVO), s)
    }

    @Test fun `o aviso que ja serviu a uma linha antiga nao serve a uma nova`() {
        avisoCompra("Padaria Exemplo", "10,00", "2026-12-15T08:00:00-03:00")
        val velha = compra("2026-12-15", "PADARIA EXEMPLO", 1000)
        plano(velha, compra("2026-12-14", "OUTRA LOJA", 500)).guardarMarcados()
        assertEquals(listOf(SituacaoItem.NOVO, SituacaoItem.JA_ENTROU), plano(compra("2026-12-17", "PADARIA EXEMPLO", 1000), velha).situacoes())
    }

    @Test fun `descricao cortada pela virada da pagina ainda e a mesma linha`() {
        plano(compra("2026-12-05", "MERCADO CENTRAL DA VILA EXEMPLO", 1000)).guardarMarcados()
        assertEquals(listOf(SituacaoItem.JA_ENTROU), plano(compra("2026-12-05", "MERCADO CENTRAL DA", 1000)).situacoes())
    }

    @Test fun `o que ele deixou de fora volta desmarcado, e ainda pode entrar`() {
        val linhas = arrayOf(compra("2026-12-05", "PADARIA EXEMPLO", 1000), compra("2026-12-06", "MERCADO EXEMPLO", 2000))
        val p = plano(*linhas)
        livro.importar(p.itens, setOf(p.itens[0].gasto.id), agora)
        val q = plano(*linhas)
        assertEquals(listOf(SituacaoItem.JA_ENTROU, SituacaoItem.DEIXADO), q.situacoes())
        assertFalse(q.itens[1].marcado)
        assertEquals(1, livro.importar(q.itens, setOf(q.itens[1].gasto.id), agora))
        assertEquals(setOf(SituacaoItem.JA_ENTROU), plano(*linhas).situacoes().toSet())
    }

    @Test fun `as marcas sobrevivem ao arquivo, e um caderno antigo continua valendo`() {
        plano(compra("2026-12-05", "PADARIA EXEMPLO", 1000)).guardarMarcados()
        val lido = LivroCategorias.deTexto(livro.paraTexto())
        assertEquals(livro.todos, lido.todos)
        assertEquals(livro.paraTexto(), lido.paraTexto())
        assertFalse("PADARIA" in livro.paraTexto().lines().filter { it.startsWith("extrato") }.joinToString())
        // Um caderno gravado pela 0.9.0 não tem o último campo do gasto.
        val antigo = livro.paraTexto().lines().joinToString("\n") { if (it.startsWith("gasto")) it.substringBeforeLast('\t') else it }
        assertEquals(1, LivroCategorias.deTexto(antigo).todos.size)
    }

    // ---------- 60 dias ----------

    @Test fun `aviso que a lista ja esqueceu ainda evita a repeticao`() {
        livro.escolher(avisoCompra("Padaria Exemplo", "10,00", "2026-12-05T08:00:00-03:00").id, "Mercado")
        livro.marcarEnviadas(livro.paraEnviar(50))
        val depois = agora + 70 * dia
        livro.limpar(depois)
        assertEquals(0, livro.todos.size)
        val lido = LivroCategorias.deTexto(livro.paraTexto())
        assertFalse("Padaria" in livro.paraTexto() && lido.lugares.isEmpty())
        for (l in listOf(livro, lido)) {
            val p = PlanoExtrato.montar(Extrato(listOf(compra("2026-12-06", "PADARIA EXEMPLO", 1000), compra("2026-12-06", "PADARIA EXEMPLO", 1000)), emptyMap(), 0), l, depois)
            assertEquals(listOf(SituacaoItem.JA_AVISADO, SituacaoItem.NOVO), p.situacoes())
        }
    }

    @Test fun `gasto antigo do extrato fica 60 dias a partir da importacao`() {
        plano(compra("2026-09-01", "PADARIA EXEMPLO", 1000)).guardarMarcados()
        livro.marcarEnviadas(livro.paraEnviar(50))
        livro.limpar(agora + 59 * dia)
        assertEquals(1, livro.todos.size)
        livro.limpar(agora + 61 * dia)
        assertEquals(0, livro.todos.size)
    }

    @Test fun `depois do extrato o caderno nao busca avisos mais antigos`() {
        val novo = LivroCategorias().apply { comecarEm(agora) }
        val p = PlanoExtrato.montar(Extrato(listOf(compra("2026-12-05", "PADARIA EXEMPLO", 1000)), emptyMap(), 0), novo, agora)
        novo.importar(p.itens, p.itens.map { it.gasto.id }.toSet(), agora)
        novo.comecarEm(agora - 30 * dia)
        assertEquals(agora, novo.inicioMs)
    }

    // ---------- aviso que chega depois do extrato ----------

    @Test fun `aviso de antes da importacao que so foi lido depois nao conta de novo`() {
        plano(l("2026-12-22", "PIX ENVIADO", "MARINA EXEMPLO", -2000)).guardarMarcados()
        livro.marcarEnviadas(livro.paraEnviar(50))
        val a = avisoPix("Marina Exemplo", "20,00", "2026-12-22T16:00:00-03:00")
        assertEquals(Categorias.IGNORAR to Origem.APP, a.categoria to a.origem)
        // Vai ao script, porque o aviso também chega lá.
        assertEquals(listOf(a.id), livro.paraEnviar(50).map { it.id })
        // Um segundo aviso igual não tem par: é outro gasto.
        assertEquals("", avisoPix("Marina Exemplo", "20,00", "2026-12-22T16:30:00-03:00").categoria)
        // E o aviso repetido não serve de par para outra linha do extrato.
        val lido = LivroCategorias.deTexto(livro.paraTexto())
        assertEquals(livro.paraTexto(), lido.paraTexto())
    }

    @Test fun `aviso de depois da importacao e um gasto novo`() {
        plano(l("2026-12-22", "PIX ENVIADO", "MARINA EXEMPLO", -2000)).guardarMarcados()
        assertEquals("", avisoPix("Marina Exemplo", "20,00", "2026-12-22T19:00:00-03:00").categoria)
    }

    // ---------- saldo ----------

    @Test fun `linha com data de amanha espera o proximo extrato, mas conta na soma`() {
        val p = plano(
            compra("2026-12-23", "PADARIA EXEMPLO", 1000), compra("2026-12-22", "BAR EXEMPLO", 500),
            saldos = mapOf("2026-12-23" to 8500L, "2026-12-21" to 10000L),
        )
        assertEquals(listOf("BAR EXEMPLO"), p.itens.map { it.gasto.quem })
        assertEquals(1, p.futuros)
        assertEquals(emptyList(), p.conferido.naoFecham)
    }

    @Test fun `linhas de um dia que nao fecha comecam desmarcadas`() {
        val p = plano(
            compra("2026-12-05", "PADARIA EXEMPLO", 1000), compra("2026-12-04", "MERCADO EXEMPLO", 2000), compra("2026-12-03", "BAR EXEMPLO", 3000),
            saldos = mapOf("2026-12-05" to 6500L, "2026-12-04" to 8000L, "2026-12-03" to 10000L),
        )
        assertEquals(listOf(false, true, true), p.itens.map { it.marcado })
        assertEquals(listOf(-500L), p.conferido.naoFecham.map { it.diferenca })
    }

    @Test fun `quando a conta fecha sem o cofrinho, a linha do cofrinho nao foi conferida`() {
        val p = plano(
            compra("2026-12-06", "BAR EXEMPLO", 300), compra("2026-12-05", "PADARIA EXEMPLO", 1000), l("2026-12-05", "RESGATE", "COFRINHOS", 5000), compra("2026-12-04", "MERCADO EXEMPLO", 2000),
            saldos = mapOf("2026-12-06" to 6700L, "2026-12-05" to 7000L, "2026-12-04" to 8000L, "2026-12-03" to 10000L),
        )
        assertEquals(listOf(true, true, null, true), p.itens.map { it.fecha })
    }

    @Test fun `num dia aberto, a linha do cofrinho tambem espera ele liberar`() {
        val p = plano(
            compra("2026-12-07", "BAR EXEMPLO", 100), l("2026-12-07", "RESGATE", "COFRINHOS", 700), compra("2026-12-06", "LOJA EXEMPLO", 300),
            compra("2026-12-05", "PADARIA EXEMPLO", 1000), l("2026-12-05", "RESGATE", "COFRINHOS", 5000), compra("2026-12-04", "MERCADO EXEMPLO", 2000),
            saldos = mapOf("2026-12-07" to 6000L, "2026-12-06" to 6700L, "2026-12-05" to 7000L, "2026-12-04" to 8000L, "2026-12-03" to 10000L),
        )
        assertEquals(listOf(false, false, true, true, null, true), p.itens.map { it.fecha })
    }

    @Test fun `um dia que nao bate entra se ele liberar, e so esse dia`() {
        val p = plano(
            compra("2026-12-07", "BAR EXEMPLO", 700), compra("2026-12-05", "PADARIA EXEMPLO", 1000), compra("2026-12-04", "MERCADO EXEMPLO", 2000),
            saldos = mapOf("2026-12-07" to 5000L, "2026-12-05" to 6500L, "2026-12-04" to 9999L, "2026-12-03" to 10000L),
        )
        assertEquals(listOf(false, false, false), p.itens.map { it.fecha })
        val todos = p.itens.map { it.gasto.id }.toSet()
        assertEquals(0, livro.importar(p.itens, todos, agora))
        assertEquals(1, livro.importar(p.itens, todos, agora, liberados = setOf("2026-12-05")))
        assertEquals(listOf("PADARIA EXEMPLO"), livro.todos.map { it.quem })
        assertEquals(listOf(null, true, null), p.itens.map { livro.marcaDoExtrato(it.gasto.id) }, "os outros dias continuam novos")
    }

    // ---------- a mesma linha, lida com outro nome ----------

    @Test fun `linha que ja entrou com o tipo e o nome juntos nao entra de novo quando a leitura os separa`() {
        // Sem as colunas, o app de antes guardava "DEBITO AUTOMATICO LUZ" tudo no tipo, e o código da linha era outro.
        plano(l("2026-12-05", "DEBITO AUTOMATICO LUZ", "", -9000), compra("2026-12-05", "PADARIA EXEMPLO", 1000)).guardarMarcados()
        livro.escolher(livro.todos.first { "LUZ" in it.quem }.id, "Casa")
        val certo = arrayOf(l("2026-12-05", "DEBITO AUTOMATICO", "LUZ", -9000), l("2026-12-05", "DEBITO AUTOMATICO", "AGUA", -9000), compra("2026-12-05", "PADARIA EXEMPLO", 1000))
        val p = plano(*certo)
        assertEquals(listOf(SituacaoItem.JA_ENTROU, SituacaoItem.NOVO, SituacaoItem.JA_ENTROU), p.situacoes())
        assertEquals(1, p.guardarMarcados())
        assertEquals(3, livro.todos.size)
        assertEquals("Casa", livro.todos.first { "LUZ" in it.quem }.categoria)
        assertEquals(setOf(SituacaoItem.JA_ENTROU), plano(*certo).situacoes().toSet())
    }

    @Test fun `se o nome nao decide qual das duas ja entrou, nenhuma entra sozinha`() {
        val bia = l("2026-12-05", "PIX TRANSF BIA", "", -5000); val ana = l("2026-12-05", "PIX TRANSF ANA", "", -5000)
        val antes = plano(bia, ana)
        livro.importar(antes.itens, setOf(antes.itens[0].gasto.id), agora)
        val p = plano(l("2026-12-05", "PIX TRANSF", "BIA", -5000), l("2026-12-05", "PIX TRANSF", "ANA", -5000))
        assertEquals(listOf(SituacaoItem.PARECE, SituacaoItem.PARECE), p.situacoes())
        assertTrue(p.itens.none { it.marcado })
        assertEquals(5000L, p.itens[0].parecido!!.centavos)
    }

    @Test fun `na terceira vez, uma linha nova de mesmo dia e valor nao some`() {
        plano(l("2026-12-05", "PIX TRANSF BIA", "", -500)).guardarMarcados()
        val bia = l("2026-12-05", "PIX TRANSF", "BIA", -500)
        assertEquals(listOf(SituacaoItem.JA_ENTROU), plano(bia).also { it.guardarMarcados() }.situacoes())
        assertEquals(SituacaoItem.PARECE, plano(bia, l("2026-12-05", "PIX TRANSF", "CAIO", -500)).situacoes()[1])
    }

    @Test fun `a linha em duvida continua dona do aviso dela, para o aviso nao esconder outra`() {
        avisoPix("Ana Exemplo", "5,00", "2026-12-05T10:00:00-03:00")
        plano(l("2026-12-05", "DEBITO AUTOMATICO", "ANA EXEMPLO", -500), l("2026-12-05", "PIX ENVIADO", "ANA EXEMPLO", -500)).guardarMarcados()
        val p = plano(l("2026-12-05", "DEBITO", "AUTOMATICO ANA", -500), l("2026-12-05", "PIX ENVIADO ANA", "EXEMPLO", -500), l("2026-12-07", "PIX ENVIADO", "ANA EXEMPLO", -500))
        assertEquals(SituacaoItem.NOVO, p.itens[2].situacao, "${p.situacoes()}")
    }

    @Test fun `isso vale tambem depois que a lista esqueceu a linha`() {
        plano(l("2026-12-05", "DEBITO AUTOMATICO LUZ", "", -9000)).guardarMarcados()
        while (livro.paraEnviar(50).isNotEmpty()) livro.marcarEnviadas(livro.paraEnviar(50))
        livro.limpar(agora + 70 * dia)
        assertEquals(0, livro.todos.size)
        assertEquals(listOf(SituacaoItem.JA_ENTROU), plano(l("2026-12-05", "DEBITO AUTOMATICO", "LUZ", -9000)).situacoes())
    }

    @Test fun `depois de apagar o extrato, a linha volta a ser nova`() {
        plano(l("2026-12-05", "DEBITO AUTOMATICO LUZ", "", -9000)).guardarMarcados()
        livro.apagar(tudo = false, agoraMs = agora)
        assertEquals(listOf(SituacaoItem.NOVO), plano(l("2026-12-05", "DEBITO AUTOMATICO", "LUZ", -9000)).situacoes())
    }

    // ---------- envio ----------

    @Test fun `vai ao script com data, valor e tipo, sem o nome`() {
        plano(compra("2026-12-05", "PADARIA EXEMPLO", 1000)).guardarMarcados()
        val g = livro.paraEnviar(50).single()
        val pedido = ContratoEscolhas.montarPedido("chave-de-teste", listOf(g))
        assertTrue("\"categoria\":\"\"" in pedido)
        assertTrue("\"sinal\":\"saida\"" in pedido)
        assertTrue("\"lancar\":{\"centavos\":1000,\"hora\":\"2026-12-05T12:00:00-03:00\",\"descricao\":\"Compra no débito\",\"origem\":\"extrato\"}" in pedido, pedido)
        assertFalse("PADARIA" in pedido)
    }

    @Test fun `a hora de hoje nunca fica no futuro`() {
        val cedo = Horas.paraMs("2026-12-22T09:00:00-03:00")
        assertEquals(cedo, plano(compra("2026-12-22", "PADARIA EXEMPLO", 1000), em = cedo).itens.single().gasto.ms)
        // E a hora em que ele importa não muda a identidade da linha.
        assertEquals(plano(compra("2026-12-22", "PADARIA EXEMPLO", 1000), em = cedo).itens.single().gasto.id, plano(compra("2026-12-22", "PADARIA EXEMPLO", 1000)).itens.single().gasto.id)
    }

    @Test fun `devolver um gasto do extrato o deixa sem categoria outra vez`() {
        plano(compra("2026-12-05", "PADARIA EXEMPLO", 1000)).guardarMarcados()
        val id = livro.todos.single().id
        assertNotNull(livro.escolher(id, "Mercado"))
        assertNotNull(livro.devolver(id))
        assertEquals(1, livro.pendentes.size)
        assertNull(livro.gasto("0".repeat(64)))
    }
}
