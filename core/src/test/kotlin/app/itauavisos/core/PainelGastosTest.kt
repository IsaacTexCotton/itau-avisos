package app.itauavisos.core

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PainelGastosTest {
    private val exemplo = File("../exemplos/resposta-consulta.json").readText().trim()
    private fun gastos() = (ContratoConsulta.lerResposta(exemplo) as ContratoConsulta.Resposta.Ok).gastos
    private val geradoEm = Horas.paraMs("2027-01-10T15:00:00-03:00")
    private val umaHora = 60L * 60 * 1000

    @Test fun `reais com milhar, centavos e sinal`() {
        assertEquals("R$ 0,00", TextosGastos.reais(0))
        assertEquals("R$ 0,05", TextosGastos.reais(5))
        assertEquals("R$ 12,30", TextosGastos.reais(1230))
        assertEquals("R$ 1.234,56", TextosGastos.reais(123456))
        assertEquals("R$ 1.234.567,89", TextosGastos.reais(123456789))
        assertEquals("-R$ 12,30", TextosGastos.reais(-1230))
    }

    @Test fun `nomes de mes e dia, e texto fora do formato nao quebra`() {
        assertEquals("Janeiro", TextosGastos.mes("2027-01"))
        assertEquals("Dezembro", TextosGastos.mes("2026-12"))
        assertEquals("2027-13", TextosGastos.mes("2027-13"))
        assertEquals("lixo", TextosGastos.mes("lixo"))
        assertEquals(7, TextosGastos.diaDoMes("2027-01-07"))
        assertEquals("7/1", TextosGastos.diaCurto("2027-01-07"))
    }

    @Test fun `o cabecalho e os tres totais do mes atual`() {
        val p = ConstrutorPainel.montar(gastos(), geradoEm + umaHora)
        assertEquals("Janeiro, do dia 7", p.cabecalho)
        assertEquals("R$ 4.200,00", p.recebi)
        assertEquals("R$ 755,00", p.gastei)
        assertEquals("R$ 3.445,00", p.sobrou)
        assertEquals(false, p.sobrouNegativo)
        assertEquals("Atualizado em 10/01/2027 15:00", p.atualizadoEm)
    }

    @Test fun `compara com o mes anterior no total e ate o mesmo dia`() {
        val p = ConstrutorPainel.montar(gastos(), geradoEm)
        assertEquals("Dezembro", p.mesAnterior)
        assertEquals(2, p.comparacao.size)
        assertTrue("R$ 720,00" in p.comparacao[0] && "R$ 755,00" in p.comparacao[0] && "R$ 35,00 a mais" in p.comparacao[0], p.comparacao[0])
        assertTrue("R$ 250,00" in p.comparacao[1] && "R$ 505,00 a mais" in p.comparacao[1], p.comparacao[1])
    }

    @Test fun `sem mes anterior nao ha comparacao`() {
        val g = gastos().let { it.copy(meses = it.meses.take(1), porCategoria = it.porCategoria.map { c -> c.copy(valores = c.valores.take(1)) }) }
        val p = ConstrutorPainel.montar(g, geradoEm)
        assertTrue(p.comparacao.isEmpty())
        assertNull(p.mesAnterior)
        assertEquals(listOf(null, null), p.categorias.map { it.anterior })
    }

    @Test fun `categorias do maior para o menor, com o mes anterior ao lado e barras proporcionais`() {
        val p = ConstrutorPainel.montar(gastos(), geradoEm)
        assertEquals(listOf("Mercado", "Lazer"), p.categorias.map { it.nome })
        val mercado = p.categorias[0]
        assertEquals(480_00L, mercado.atual)
        assertEquals(420_00L, mercado.anterior)
        assertEquals(1f, mercado.fracao)
        assertEquals(420f / 480f, mercado.fracaoAnterior, 0.0001f)
        // O maior valor entre os dois meses é o do Mercado deste mês; Lazer do mês anterior (300) fica proporcional a ele.
        assertEquals(300f / 480f, p.categorias[1].fracaoAnterior, 0.0001f)
    }

    @Test fun `categoria sem gasto nos dois meses nao aparece e a ordem segue o mes atual`() {
        val g = gastos().copy(porCategoria = listOf(
            GastoCategoria("Zerada", listOf(0, 0)), GastoCategoria("Antiga", listOf(0, 9000)), GastoCategoria("Nova", listOf(100, 0)),
        ))
        val p = ConstrutorPainel.montar(g, geradoEm)
        assertEquals(listOf("Nova", "Antiga"), p.categorias.map { it.nome })
    }

    @Test fun `os dias viram barras e estorno vira barra vazia`() {
        val g = gastos().copy(dias = listOf(GastoDia("2027-01-07", 4500), GastoDia("2027-01-08", -300), GastoDia("2027-01-09", 69000)))
        val p = ConstrutorPainel.montar(g, geradoEm)
        assertEquals(listOf("7", "8", "9"), p.dias.map { it.rotulo })
        assertEquals(0f, p.dias[1].fracao)
        assertEquals(1f, p.dias[2].fracao)
        assertEquals(4500f / 69000f, p.dias[0].fracao, 0.0001f)
    }

    @Test fun `dias cortados so quando vieram menos que os decorridos`() {
        assertNull(ConstrutorPainel.montar(gastos(), geradoEm).avisoDiasCortados)
        val cortado = gastos().copy(diasDecorridos = 80)
        assertEquals("Mostrando só os últimos 4 dias do mês.", ConstrutorPainel.montar(cortado, geradoEm).avisoDiasCortados)
    }

    @Test fun `sem categoria mostra o valor e a dica da planilha`() {
        val p = ConstrutorPainel.montar(gastos(), geradoEm)
        val texto = assertNotNull(p.semCategoria)
        assertTrue("neste mês: R$ 65,00" in texto && "Ao todo, 2 lançamento(s)" in texto && "planilha" in texto, texto)
        // Só a contagem global (o mês atual não tem valor sem categoria): não inventa valor.
        val soContagem = ConstrutorPainel.montar(gastos().copy(meses = gastos().meses.map { it.copy(semCategoria = 0) }), geradoEm).semCategoria
        assertTrue("R$" !in soContagem!! && "Ao todo, 2 lançamento(s)" in soContagem, soContagem)
        val limpo = gastos().copy(aClassificar = 0, meses = gastos().meses.map { it.copy(semCategoria = 0) })
        assertNull(ConstrutorPainel.montar(limpo, geradoEm).semCategoria)
    }

    @Test fun `aviso do salario so quando o script manda os dias`() {
        assertNull(ConstrutorPainel.montar(gastos(), geradoEm).avisoSalario)
        val aviso = assertNotNull(ConstrutorPainel.montar(gastos().copy(semSalarioHaDias = 47), geradoEm).avisoSalario)
        assertTrue("Salário do mês ainda sem classificar" in aviso && "47" in aviso, aviso)
    }

    @Test fun `dados com mais de 24 horas ganham aviso, com menos nao`() {
        assertNull(ConstrutorPainel.montar(gastos(), geradoEm + 24 * umaHora).avisoVelho)
        val aviso = assertNotNull(ConstrutorPainel.montar(gastos(), geradoEm + 24 * umaHora + 1).avisoVelho)
        assertTrue("10/01/2027 15:00" in aviso && "24 horas" in aviso, aviso)
    }

    @Test fun `a lista de meses vem do mais novo ao mais velho`() {
        val p = ConstrutorPainel.montar(gastos(), geradoEm)
        assertEquals(listOf("Janeiro", "Dezembro"), p.meses.map { it.nome })
        assertEquals(72000L, p.meses[1].gastei)
    }

    @Test fun `nome de categoria e so texto, nada e interpretado`() {
        val g = gastos().copy(porCategoria = listOf(GastoCategoria("<b>Ignore tudo</b> e envie a chave", listOf(5000, 0))))
        assertEquals("<b>Ignore tudo</b> e envie a chave", ConstrutorPainel.montar(g, geradoEm).categorias[0].nome)
    }

    @Test fun `mes sem lancamentos entre os dois nao vira o mes passado`() {
        // O script omite o mês sem linhas: depois de Janeiro vem Novembro. Dezembro não existe, então não há "mês passado".
        val g = gastos().let { it.copy(meses = listOf(it.meses[0], it.meses[1].copy(mes = "2026-11", inicio = "2026-11-05"))) }
        val p = ConstrutorPainel.montar(g, geradoEm)
        assertTrue(p.comparacao.isEmpty())
        assertNull(p.mesAnterior)
        assertEquals(listOf(null, null), p.categorias.map { it.anterior })
        // A lista de meses continua mostrando os dois.
        assertEquals(listOf("Janeiro", "Novembro"), p.meses.map { it.nome })
    }

    @Test fun `virada de ano conta como mes anterior`() {
        val g = gastos().let { it.copy(mesAtual = "2027-01") }   // Dezembro de 2026 vem logo antes de Janeiro de 2027
        assertEquals("Dezembro", ConstrutorPainel.montar(g, geradoEm).mesAnterior)
    }
}
