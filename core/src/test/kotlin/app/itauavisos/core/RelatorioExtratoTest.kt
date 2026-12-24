package app.itauavisos.core

import java.util.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** O relatório da leitura: só contagens, e cada defeito conhecido aparece com o nome dele. Extratos inventados. */
class RelatorioExtratoTest {
    private class L(val data: String, val tipo: String, val nome: String, val centavos: Long)

    private val nomes = listOf("PADARIA", "MERCADO", "MARINA", "FARMACIA", "POSTO")

    /** Três meses inventados. [semente] muda nomes, valores e o ano; o desenho fica igual. */
    private fun meses(semente: Long, ano: Int = 2026, dias: Int = 90, maximo: Int = 8999): Pair<List<L>, Map<String, Long>> {
        val r = Random(semente)
        var saldo = 200_000L + r.nextInt(100_000)
        val linhas = ArrayList<L>(); val saldos = LinkedHashMap<String, Long>()
        for (d in 0 until dias) {
            val data = "%02d/%02d/%d".format(1 + d % 28, 9 + d / 28, ano)
            repeat(1 + d % 5) { k ->
                val (tipo, sinal) = listOf("COMPRA DÉBITO" to -1, "PIX ENVIADO" to -1, "PIX RECEBIDO" to 1)[(d + k) % 3]
                val l = L(data, tipo, nomes[r.nextInt(5)] + " " + ('A' + r.nextInt(26)) + ('A' + r.nextInt(26)), sinal * (1000L + r.nextInt(maximo)))
                linhas.add(l); saldo += l.centavos
            }
            saldos[data] = saldo
        }
        return linhas to saldos
    }

    private fun br(c: Long): String = (if (c < 0) "-" else "") + "%,d".format(java.util.Locale.US, kotlin.math.abs(c) / 100).replace(',', '.') + ",%02d".format(kotlin.math.abs(c) % 100)

    private fun pdf(
        dados: Pair<List<L>, Map<String, Long>>, data: (Int, String) -> String = { _, d -> d }, valor: (Long) -> String = ::br, saldo: (Int, Long) -> String = { _, s -> br(s) }, comCabecalho: Boolean = true,
    ): List<Letra> {
        val e = ExtratoFalso(); var n = 0; var i = 0
        e.titulo("extrato conta corrente"); e.titulo("Lançamentos"); if (comCabecalho) e.cabecalho()
        fun vira() { if (++n % 42 == 0) { e.novaPagina(); if (comCabecalho) e.cabecalho() } }
        dados.first.groupBy { it.data }.toList().reversed().forEachIndexed { d, (dia, doDia) ->
            vira(); e.saldo(dia, saldo(d, dados.second.getValue(dia)))
            doDia.forEach { vira(); e.linha(data(i++, it.data), it.tipo, it.nome, valor(it.centavos)) }
        }
        return e.letras
    }

    private fun relatorio(letras: List<Letra>, pdf: MedidasPdf = MedidasPdf()) = RelatorioExtrato.montar(letras, pdf, "0.13.0")
    private fun motivo(letras: List<Letra>, pdf: MedidasPdf = MedidasPdf()) = relatorio(letras, pdf).lines().first { it.startsWith("Mais provável") }
    private fun quanto(t: String, nome: String) = Regex(Regex.escape(nome) + ": (\\d+)").find(t)?.groupValues?.get(1)?.toInt() ?: error("sem \"$nome\" em:\n$t")

    // ---------- nada identifica ----------

    /** A prova forte: trocar todos os nomes, valores e o ano não muda uma letra do relatório. */
    @Test fun `nomes, valores e datas nao mudam o relatorio`() {
        val defeitos = listOf<(Pair<List<L>, Map<String, Long>>) -> List<Letra>>(
            { pdf(it) },
            { pdf(it, valor = { c -> br(kotlin.math.abs(c)) }) },
            { pdf(it, valor = { c -> br(c).replace('-', '\u2010') }) },
            // Saldo negativo com o sinal que o app não conhece: não pode dizer quantos dias a conta ficou no vermelho.
            { d -> pdf(d, saldo = { _, s -> br(s).replace('-', '\u2010') }) },
            { d -> pdf(d).map { l -> if (l.x > 425f && l.texto == ",") l.copy(largura = 0f) else l } },
            { d -> pdf(d, data = { i, t -> if (i % 7 == 0) t.replace("/", "") else t }) },
            // Sem as colunas, o app não separa valor de saldo.
            { d -> pdf(d, comCabecalho = false) },
            { d -> pdf(d, valor = { c -> br(c).replace('-', '\u2010') }, saldo = { _, s -> br(s).replace('-', '\u2010') }, comCabecalho = false) },
        )
        // O segundo tem valores e saldos de outro tamanho: de dezenas a milhares, com mais dias no vermelho.
        for ((i, d) in defeitos.withIndex()) assertEquals(relatorio(d(meses(1, 2026))), relatorio(d(meses(2, 2024, maximo = 400_000))), "defeito $i")
    }

    /** Um defeito só no ponto do milhar diria quantos valores passam de R$ 1.000: aí o relatório diz só que acontece. */
    @Test fun `valores cortados no ponto aparecem sem quantidade`() {
        val e = pdf(meses(2, maximo = 400_000)).let { letras ->
            // Tudo o que vem antes do ponto do milhar, na coluna do valor, se afasta um pouco.
            letras.groupBy { it.pagina to it.y }.values.flatMap { l ->
                val ponto = l.lastOrNull { it.texto == "." && it.x in 425f..480f } ?: return@flatMap l
                l.map { if (it.x in 425f..ponto.x - 0.1f || it === ponto) it.copy(x = it.x - 3f) else it }
            }
        }
        val t = relatorio(e)
        assertTrue("Valores talvez cortados: sim" in t, t)
        assertTrue("números ou datas quebrados" in t, t)
    }

    @Test fun `nenhum pedaco do extrato aparece, em nenhum defeito`() {
        val dados = meses(5); val sorte = Random(3)
        val proibidos = nomes + dados.first.map { it.nome } + dados.first.map { br(it.centavos).trim('-') } + dados.second.values.map { br(it) } + dados.second.keys
        val casos = listOf(pdf(dados), pdf(dados).map { it.copy(x = it.x + sorte.nextFloat() * 2f) }, pdf(dados, valor = { br(kotlin.math.abs(it)) }), emptyList())
        for (c in casos) {
            val t = relatorio(c)
            proibidos.forEach { assertFalse(it in t, "$it em\n$t") }
            assertFalse(Regex("""\d+,\d{2}|\d{1,2}/\d{1,2}|\d{4}-\d{2}""").containsMatchIn(t), t)
        }
    }

    @Test fun `texto estranho no arquivo nao vaza pelos sinais nem pelo cabecalho`() {
        val e = ExtratoFalso()
        e.titulo("agencia 1234 conta 56789-0 FULANO DE TAL"); e.titulo("extrato conta corrente"); e.cabecalho()
        e.linha("05/12/2026", "COMPRA DÉBITO", "FULANO ~ SEGREDO", "~10,00")
        val t = relatorio(e.letras)
        listOf("FULANO", "SEGREDO", "1234", "56789", "~").forEach { assertFalse(it in t, t) }
    }

    // ---------- cada causa com o seu nome ----------

    @Test fun `leitura certa diz que esta tudo certo`() {
        val dados = meses(1)
        val t = relatorio(pdf(dados))
        assertEquals(dados.first.size, quanto(t, "Lançamentos lidos"), t)
        assertEquals(90, quanto(t, "Linhas de saldo"))
        assertEquals(89, quanto(t, "Trechos conferidos")); assertEquals(0, quanto(t, "Trechos que não batem"))
        listOf("data quebrada", "valor quebrado", "sem valor", "Saídas sem o sinal de menos").forEach { assertEquals(0, quanto(t, it), "$it\n$t") }
        assertTrue("Valores talvez cortados: não" in t, t)
        assertTrue("nada de errado" in motivo(pdf(dados)))
    }

    @Test fun `numero quebrado`() {
        val sorte = Random(3)
        val letras = pdf(meses(1)).map { it.copy(x = it.x + sorte.nextFloat() * 2f) }
        val t = relatorio(letras)
        assertTrue(quanto(t, "valor quebrado") + quanto(t, "data quebrada") > 20, t)
        assertTrue(quanto(t, "Trechos que não batem") > 10, t)
        assertTrue("números ou datas quebrados" in motivo(letras), t)
    }

    @Test fun `sem o sinal de menos`() {
        val letras = pdf(meses(1), valor = { br(kotlin.math.abs(it)) })
        assertTrue(quanto(relatorio(letras), "Saídas sem o sinal de menos") > 100)
        assertTrue("sem o sinal de menos" in motivo(letras))
    }

    @Test fun `sinal de menos diferente`() {
        for ((c, nome) in listOf('\u2010' to "U+2010", '\u00AD' to "U+00AD", '\u2014' to "U+2014", '\u2011' to "U+2011")) {
            val letras = pdf(meses(1), valor = { br(it).replace('-', c) })
            assertTrue(quanto(relatorio(letras), "Sinal $nome") > 100, relatorio(letras))
            assertTrue("sinal de menos diferente" in motivo(letras), nome)
        }
        assertTrue(quanto(relatorio(pdf(meses(1))), "Sinal U+002D") > 100)
    }

    @Test fun `so o saldo com sinal diferente tambem e a causa`() {
        val letras = pdf(meses(2, maximo = 400_000), saldo = { _, s -> br(-kotlin.math.abs(s)).replace('-', '\u2010') })
        assertTrue("sinal de menos diferente" in motivo(letras), relatorio(letras))
    }

    @Test fun `data em pedacos e linha sem data`() {
        val meio = pdf(meses(1)).map { if (it.x in 29f..80f && it.x > 55f) it.copy(x = it.x + 6f) else it }
        assertTrue(quanto(relatorio(meio), "data quebrada") > 100, relatorio(meio))
        val sem = pdf(meses(1), data = { _, _ -> "" })
        assertTrue(quanto(relatorio(sem), "Linhas com valor e sem data") > 100, relatorio(sem))
        assertTrue("linhas sem data" in motivo(sem))
    }

    /** Um quadro de resumo tem dinheiro e não tem data, mas não é lançamento. */
    @Test fun `resumo com dinheiro e sem data nao vira a causa`() {
        fun comResumo(letras: List<Letra>): List<Letra> {
            val fim = ExtratoFalso()
            fim.linha("", "Saldo em conta", "", "", "1.234,00"); fim.linha("", "Limite da conta", "", "", "500,00"); fim.linha("", "Limite usado", "", "10,00")
            val topo = ExtratoFalso().apply { y = 5f; linha("", "Saldo em conta", "", "", "1.234,00") }
            val ultima = letras.maxOf { it.pagina }
            return topo.letras + letras + fim.letras.map { it.copy(pagina = ultima + 1) }
        }
        assertEquals(0, quanto(relatorio(ExtratoFalso().apply { titulo("extrato conta corrente"); linha("", "Saldo em conta", "", "", "1.234,00"); cabecalho(); linha("05/12/2026", "COMPRA DÉBITO", "PADARIA", "-10,00") }.letras), "Linhas com valor e sem data"))
        assertTrue("nada de errado" in motivo(comResumo(pdf(meses(1)))) || "a soma fecha" in motivo(comResumo(pdf(meses(1)))), motivo(comResumo(pdf(meses(1)))))
        val semLinha = pdf(meses(1), saldo = { d, s -> br(s - d / 3 * 1000L) })
        assertTrue("o saldo muda sem uma linha" in motivo(comResumo(semLinha)), motivo(comResumo(semLinha)))
    }

    @Test fun `um numero sem fim nao derruba o relatorio`() {
        val e = ExtratoFalso(); e.titulo("extrato conta corrente"); e.cabecalho()
        e.linha("05/12/2026", "COMPRA DÉBITO", "PADARIA", "-10,00"); e.escrever("1".repeat(20_000) + ",00", 30f)
        assertTrue("Relatório" in relatorio(e.letras))
    }

    @Test fun `saldo que muda sem linha, com a leitura certa`() {
        val dados = meses(1)
        val letras = pdf(dados, saldo = { d, s -> br(s - d / 3 * 1000L) })
        val t = relatorio(letras)
        assertEquals(dados.first.size, quanto(t, "Lançamentos lidos"))
        assertTrue(quanto(t, "Trechos que não batem") in 25..32, t)
        assertTrue("saldo" in motivo(letras), t)
    }

    @Test fun `um saldo mal lido aparece como dois trechos que se compensam, e juntos eles batem`() {
        val letras = pdf(meses(1), saldo = { d, s -> br(if (d == 10) s + 100_000 else s) })
        val t = relatorio(letras)
        assertEquals(2, quanto(t, "sem juntar os dias vizinhos"))
        assertEquals(1, quanto(t, "saldos talvez mal lidos"), t)
        assertEquals(0, quanto(t, "Trechos que não batem"), t)
    }

    /** O relatório que o Isaac colou em 24/12/2026, com um extrato inventado: tem que dizer qual das causas é. */
    @Test fun `o relatorio separa as causas possiveis do dele`() {
        for (c in ExtratoComoODoRelatorio.Cabecalho.entries) {
            val t = relatorio(ExtratoComoODoRelatorio(7, c).letras())
            assertEquals(377, quanto(t, "Lançamentos lidos")); assertEquals(59, quanto(t, "Linhas de saldo")); assertEquals(41, quanto(t, "sem juntar os dias vizinhos"))
            assertTrue(quanto(t, "Trechos que não batem") <= 2, t)
            assertTrue("Colunas de valor e saldo achadas: sim" in t, t)
            assertTrue((c == ExtratoComoODoRelatorio.Cabecalho.CERTO) == ("Achadas por: título" + "\n" in t), "$c\n$t")
        }
        assertTrue("Achadas por: posição dos valores\n" in relatorio(ExtratoComoODoRelatorio(7, ExtratoComoODoRelatorio.Cabecalho.SEM_SALDO).letras()))
        assertTrue("Cofrinho e aplicação fora da conta: não" in relatorio(ExtratoComoODoRelatorio(7).letras()))
        assertTrue("Cofrinho e aplicação fora da conta: sim" in relatorio(ExtratoComoODoRelatorio(7, porque = ExtratoComoODoRelatorio.Porque.COFRINHO_FORA_DO_SALDO).letras()))
    }

    @Test fun `mais de um saldo no mesmo dia`() {
        val e = ExtratoFalso(); e.titulo("extrato conta corrente"); e.cabecalho()
        e.saldo("05/12/2026", "80,00"); e.linha("05/12/2026", "SALDO TOTAL DISPONÍVEL", "", "", "500,00"); e.linha("05/12/2026", "COMPRA DÉBITO", "PADARIA", "-10,00")
        assertEquals(1, quanto(relatorio(e.letras), "Dias com saldos diferentes"))
    }

    @Test fun `cabecalho ausente ou diferente`() {
        val e = ExtratoFalso(); e.titulo("extrato conta corrente")
        repeat(30) { e.linha("%02d/12/2026".format(1 + it % 28), "COMPRA DÉBITO", "LOJA $it", "-10,00") }
        val t = relatorio(e.letras)
        assertEquals(0, quanto(t, "com cabeçalho de colunas"), t)
        assertTrue("colunas" in motivo(e.letras), t)
    }

    @Test fun `letras que o leitor de pdf descarta`() {
        val pdf = MedidasPdf(semTraducao = 351, deLado = 12)
        val t = relatorio(pdf(meses(1), valor = { br(kotlin.math.abs(it)) }), pdf)
        assertEquals(351, quanto(t, "sem tradução")); assertEquals(12, quanto(t, "de lado"))
        assertTrue("letras que o PDF não traduz" in motivo(pdf(meses(1), valor = { br(kotlin.math.abs(it)) }), pdf))
    }

    @Test fun `a leitura por coluna diz se a correcao planejada resolveria`() {
        val sorte = Random(3); val dados = meses(1)
        val t = relatorio(pdf(dados).map { it.copy(x = it.x + sorte.nextFloat() * 2f) })
        assertTrue(quanto(t, "Leitura por coluna, lançamentos") >= dados.first.size * 98 / 100, t)
        assertTrue(quanto(t, "Leitura por coluna, trechos que não batem") <= 3, t)
    }

    @Test fun `arquivo sem texto ou que nao e extrato tambem tem relatorio`() {
        assertTrue("SEM_TEXTO" in relatorio(emptyList()))
        val e = ExtratoFalso(); repeat(30) { e.titulo("uma carta qualquer sem nada de banco") }
        assertTrue("NAO_E_EXTRATO" in relatorio(e.letras))
        assertFalse("carta" in relatorio(e.letras))
    }
}
