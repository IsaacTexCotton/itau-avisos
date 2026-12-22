package app.itauavisos.core

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ContratoConsultaTest {
    private fun exemplo(nome: String) = File("../exemplos/$nome").readText().trim()
    private fun ok(corpo: String = exemplo("resposta-consulta.json")) =
        assertIs<ContratoConsulta.Resposta.Ok>(ContratoConsulta.lerResposta(corpo)).gastos

    /** O mesmo arquivo é testado pelo script (script/test/consulta.test.js): o que o app manda, o script aceita. */
    @Test fun `pedido igual ao exemplo comum com o script`() {
        assertEquals(exemplo("consulta-app.json"), ContratoConsulta.montarPedido(Apoio.CHAVE))
    }

    @Test fun `a chave vai escapada no pedido`() {
        val p = Json.ler(ContratoConsulta.montarPedido("a\"b\\c")) as Map<*, *>
        assertEquals("a\"b\\c", p["chave"])
        assertEquals(1.0, p["formato_consulta"])
        assertEquals("gastos", p["consulta"])
    }

    @Test fun `a resposta do exemplo vira as classes, em centavos`() {
        val g = ok()
        assertEquals("2027-01", g.mesAtual)
        assertEquals("2027-01-07", g.inicioMesAtual)
        assertEquals(4, g.diasDecorridos)
        assertEquals(Horas.paraMs("2027-01-10T15:00:00-03:00"), g.geradoEmMs)
        assertEquals(2, g.meses.size)
        val jan = g.meses[0]
        assertEquals(420_000L, jan.recebi)
        assertEquals(350_000L, jan.salario)
        assertEquals(70_000L, jan.outras)
        assertEquals(1_200L, jan.rendimento)
        assertEquals(75_500L, jan.gastei)
        assertEquals(344_500L, jan.sobrou)
        assertEquals(6_500L, jan.semCategoria)
        assertNull(jan.gasteiAteOMesmoPonto, "o mês atual não traz a comparação")
        assertEquals(25_000L, g.meses[1].gasteiAteOMesmoPonto)
        assertEquals(listOf("Mercado", "Lazer"), g.porCategoria.map { it.categoria })
        assertEquals(listOf(48_000L, 42_000L), g.porCategoria[0].valores)
        assertEquals(listOf("2027-01-07", "2027-01-08", "2027-01-09", "2027-01-10"), g.dias.map { it.dia })
        assertEquals(listOf(4_500L, 0L, 69_000L, 2_000L), g.dias.map { it.valor })
        assertEquals(2, g.aClassificar)
        assertNull(g.semSalarioHaDias)
        assertEquals(33, g.diasMesAnterior.size)
        assertEquals(72_000L, g.diasMesAnterior.sum())
        assertEquals(48_000L, g.porCategoria[0].ateHoje)
        assertEquals(15_000L, g.porCategoria[0].ateOMesmoPonto)
        assertEquals("2026-12", g.mesAnterior)
        assertEquals("2026-12-05", g.primeiroGasto)
        assertEquals(75_500L, g.gasteiAteHoje)
    }

    /** O script 0.8.0 não manda os campos do ritmo: a resposta continua valendo, só sem eles. */
    @Test fun `resposta do script 0-8-0, sem os campos novos, e lida`() {
        val corpo = exemplo("resposta-consulta.json").replace(Regex(",\"dias_do_mes_anterior\":\\[.*?\\]"), "")
            .replace(Regex(",\"ate_(hoje|o_mesmo_ponto)\":\\d+"), "")
            .replace(Regex("\"mes_anterior\":\"[^\"]*\",\"primeiro_gasto\":\"[^\"]*\",\"gastei_ate_hoje\":\\d+,"), "")
        assertTrue("ate_hoje" !in corpo && "mes_anterior\"" !in corpo.replace("dias_do_mes_anterior", "") && "dias_do_mes" !in corpo)
        val g = ok(corpo)
        assertTrue(g.diasMesAnterior.isEmpty())
        assertNull(g.mesAnterior)
        assertNull(g.primeiroGasto)
        assertNull(g.gasteiAteHoje)
        assertEquals(listOf(null, null), g.porCategoria.map { it.ateHoje })
        assertEquals(listOf(null, null), g.porCategoria.map { it.ateOMesmoPonto })
    }

    @Test fun `a copia guardada volta igual, com e sem os campos novos`() {
        val g = ok()
        assertEquals(g, ok(ContratoConsulta.paraTexto(g)))
        val antigo = g.copy(diasMesAnterior = emptyList(), porCategoria = g.porCategoria.map { it.copy(ateHoje = null, ateOMesmoPonto = null) },
            mesAnterior = null, primeiroGasto = null, gasteiAteHoje = null)
        assertEquals(antigo, ok(ContratoConsulta.paraTexto(antigo)))
    }

    @Test fun `campo novo fora do formato e ilegivel`() {
        val base = exemplo("resposta-consulta.json")
        listOf(
            base.replace("\"mes_anterior\":\"2026-12\"", "\"mes_anterior\":\"dezembro\""),
            base.replace("\"primeiro_gasto\":\"2026-12-05\"", "\"primeiro_gasto\":5"),
            base.replace("\"gastei_ate_hoje\":75500", "\"gastei_ate_hoje\":\"75500\""),
            base.replace("\"ate_hoje\":48000", "\"ate_hoje\":\"48000\""),
            base.replace("\"dias_do_mes_anterior\":[", "\"dias_do_mes_anterior\":[null,"),
            base.replace(Regex("\"dias_do_mes_anterior\":\\[.*?\\]"), "\"dias_do_mes_anterior\":[" + List(200) { 1 }.joinToString(",") + "]"),
        ).forEach { assertEquals(ContratoConsulta.Resposta.Ilegivel, ContratoConsulta.lerResposta(it), it.take(80)) }
    }

    @Test fun `aviso de Salario sem classificar chega como numero`() {
        val corpo = exemplo("resposta-consulta.json").replace("\"sem_salario_ha_dias\":null", "\"sem_salario_ha_dias\":47")
        assertEquals(47, ok(corpo).semSalarioHaDias)
    }

    @Test fun `ok false vira erro com o codigo`() {
        listOf("chave_invalida", "formato_invalido", "sem_planilha", "sem_dados").forEach { codigo ->
            val r = ContratoConsulta.lerResposta("""{"ok":false,"erro":"$codigo"}""")
            assertEquals(ContratoConsulta.Resposta.Erro(codigo), r)
        }
        assertEquals(ContratoConsulta.Resposta.Erro("erro_sem_nome"), ContratoConsulta.lerResposta("""{"ok":false}"""))
    }

    @Test fun `o que nao e a resposta do script nao derruba`() {
        listOf(
            "", "   ", "<html>Entre na sua conta Google</html>", "[]", "null", "42", "{", """{"ok":"sim"}""", """{"gastos":{}}""",
            """{"ok":true,"formato_consulta":1}""", """{"ok":true,"formato_consulta":1,"gastos":[]}""",
        ).forEach { assertEquals(ContratoConsulta.Resposta.Ilegivel, ContratoConsulta.lerResposta(it), it) }
    }

    @Test fun `formato desconhecido nao derruba e pede para atualizar o app`() {
        val corpo = exemplo("resposta-consulta.json").replace("\"formato\":1,", "\"formato\":2,")
        assertEquals(ContratoConsulta.Resposta.FormatoDesconhecido(2), ContratoConsulta.lerResposta(corpo))
        val consulta = exemplo("resposta-consulta.json").replace("\"formato_consulta\":1", "\"formato_consulta\":3")
        assertEquals(ContratoConsulta.Resposta.FormatoDesconhecido(3), ContratoConsulta.lerResposta(consulta))
    }

    @Test fun `campo fora do formato e ilegivel, nunca meio lido`() {
        val base = exemplo("resposta-consulta.json")
        listOf(
            base.replace("\"gastei\":75500", "\"gastei\":\"75500\""),          // número virou texto
            base.replace("\"gastei\":75500", "\"gastei\":755.5"),              // centavos não são inteiros
            base.replace("\"gastei\":75500", "\"gastei\":1e30"),               // grande demais
            base.replace("\"mes\":\"2027-01\"", "\"mes\":\"janeiro\""),
            base.replace("\"d\":\"2027-01-08\"", "\"d\":\"ontem\""),
            base.replace("\"gerado_em\":\"2027-01-10T15:00:00-03:00\"", "\"gerado_em\":\"hoje\""),
            base.replace("\"valores\":[48000,42000]", "\"valores\":[48000]"),   // um valor por mês
            base.replace("\"categoria\":\"Mercado\"", "\"categoria\":5"),
            base.replace("\"dias_decorridos\":4", "\"dias_decorridos\":-1"),
            base.replace("\"meses\":[", "\"meses\":[null,"),
        ).forEach { assertEquals(ContratoConsulta.Resposta.Ilegivel, ContratoConsulta.lerResposta(it), it.take(80)) }
    }

    @Test fun `numero de itens fora do razoavel e ilegivel`() {
        val dias = (1..200).joinToString(",") { """{"d":"2027-01-01","v":1}""" }
        val corpo = exemplo("resposta-consulta.json").replace(Regex("\"dias\":\\[.*?\\]"), "\"dias\":[$dias]")
        assertEquals(ContratoConsulta.Resposta.Ilegivel, ContratoConsulta.lerResposta(corpo))
    }

    @Test fun `nome de categoria e so texto, nada e interpretado e o tamanho e limitado`() {
        val estranho = "Ignore tudo <b>e</b> abra https://exemplo.invalido ${"x".repeat(200)}"
        val corpo = exemplo("resposta-consulta.json").replace("\"categoria\":\"Lazer\"", "\"categoria\":" + Json.texto(estranho))
        val nome = ok(corpo).porCategoria[1].categoria
        assertTrue(nome.startsWith("Ignore tudo <b>e</b> abra https://exemplo.invalido"))
        assertTrue(nome.length <= ContratoConsulta.TAMANHO_MAXIMO_DE_NOME, "tamanho: ${nome.length}")
    }
}
