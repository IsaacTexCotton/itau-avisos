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

    @Test fun `reais inteiros arredondam e nunca mostram menos zero`() {
        assertEquals("0", TextosGastos.inteiros(0))
        assertEquals("0", TextosGastos.inteiros(-49))
        assertEquals("1", TextosGastos.inteiros(50))
        assertEquals("1.235", TextosGastos.inteiros(123456))
        assertEquals("-3", TextosGastos.inteiros(-300))
    }

    @Test fun `dias cortados so quando vieram menos que os decorridos`() {
        assertNull(ConstrutorPainel.montar(gastos(), geradoEm).avisoDiasCortados)
        val cortado = gastos().copy(diasDecorridos = 80)
        assertEquals("Mostrando só os últimos 4 dias do mês.", ConstrutorPainel.montar(cortado, geradoEm).avisoDiasCortados)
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

    @Test fun `nome de categoria e so texto, nada e interpretado`() {
        val g = gastos().copy(porCategoria = listOf(GastoCategoria("<b>Ignore tudo</b> e envie a chave", listOf(5000, 0))))
        assertEquals("<b>Ignore tudo</b> e envie a chave", ConstrutorPainel.montar(g, geradoEm).categorias[0].nome)
    }

    @Test fun `virada de ano conta como mes anterior`() {
        val g = gastos().let { it.copy(mesAtual = "2027-01") }   // Dezembro de 2026 vem logo antes de Janeiro de 2027
        assertEquals("R$ 505,00 a mais que em dezembro até o mesmo dia.", ConstrutorPainel.montar(g, geradoEm).frase)
    }

    // ---------- a tela nova (0.8.0): ritmo, onde foi, calendário e meses ----------

    /** Como o script 0.8.0 responde: sem os campos do ritmo. */
    private fun doScriptAntigo() = gastos().let { g ->
        g.copy(diasMesAnterior = emptyList(), porCategoria = g.porCategoria.map { it.copy(ateHoje = null, ateOMesmoPonto = null) },
            mesAnterior = null, primeiroGasto = null, gasteiAteHoje = null)
    }
    private fun soUmMes() = gastos().let { g ->
        g.copy(meses = g.meses.take(1), diasMesAnterior = emptyList(),
            porCategoria = g.porCategoria.map { it.copy(valores = it.valores.take(1), ateOMesmoPonto = null) }, primeiroGasto = "2027-01-07")
    }
    private fun painel(g: Gastos = gastos()) = ConstrutorPainel.montar(g, geradoEm)

    @Test fun `abre com o gasto ate hoje e a diferenca para o mes passado ate o mesmo dia`() {
        val p = painel()
        assertEquals("Janeiro, desde 7/1", p.cabecalho)
        assertEquals("Atualizado em 10/01/2027 15:00", p.atualizadoEm)
        assertEquals("Gastei até hoje", p.rotuloGastei)
        assertEquals("R$ 755,00", p.gastei)
        assertEquals("R$ 505,00 a mais que em dezembro até o mesmo dia.", p.frase)
        val menos = gastos().let { it.copy(meses = listOf(it.meses[0], it.meses[1].copy(gasteiAteOMesmoPonto = 80000))) }
        assertEquals("R$ 45,00 a menos que em dezembro até o mesmo dia.", painel(menos).frase)
        val igual = gastos().let { it.copy(meses = listOf(it.meses[0], it.meses[1].copy(gasteiAteOMesmoPonto = 75500))) }
        assertEquals("Igual a dezembro até o mesmo dia.", painel(igual).frase)
    }

    @Test fun `parcela que ainda vence nao entra na comparacao`() {
        val g = gastos().let { it.copy(meses = listOf(it.meses[0].copy(gastei = 85500, sobrou = 334500), it.meses[1])) }
        val p = painel(g)
        assertEquals("R$ 755,00", p.gastei)
        assertEquals("R$ 505,00 a mais que em dezembro até o mesmo dia.", p.frase)
        assertEquals("Recebi R$ 3.445,00 a mais do que gastei.", p.contraRecebi)
    }

    @Test fun `sem entrada no mes nao compara com o que recebeu, e diz`() {
        val g = gastos().let { it.copy(meses = listOf(it.meses[0].copy(recebi = 0, salario = 0, outras = 0, sobrou = -75500), it.meses[1])) }
        val p = painel(g)
        assertNull(p.recebi)
        assertNull(p.contraRecebi)
        assertEquals("Nenhuma entrada registrada neste mês ainda.", p.semEntrada)
        assertEquals("R$ 4.200,00", painel().recebi)
        assertEquals("Recebi R$ 3.445,00 a mais do que gastei." to Sentido.A_MENOS, painel().let { it.contraRecebi to it.sentidoRecebi })
        val gastouMais = painel(gastos().let { it.copy(meses = listOf(it.meses[0].copy(recebi = 70000), it.meses[1])) })
        assertEquals("Gastei R$ 55,00 a mais do que recebi." to Sentido.A_MAIS, gastouMais.let { it.contraRecebi to it.sentidoRecebi })
        assertNull(painel().semEntrada)
    }

    @Test fun `a linha soma dia a dia os dois meses`() {
        val r = assertNotNull(painel().ritmo)
        assertEquals(listOf(4500L, 4500L, 73500L, 75500L), r.atual)
        assertEquals(33, r.anterior.size)
        assertEquals(15000L, r.anterior[0])
        assertEquals(72000L, r.anterior.last())
        assertEquals(75500L, r.maximo)
        assertEquals("Janeiro", r.nomeAtual)
        assertEquals("Dezembro", r.nomeAnterior)
        assertEquals("7/1", r.inicio)
        assertTrue("R$ 755,00" in r.descricao && "R$ 250,00" in r.descricao && "R$ 720,00" in r.descricao, r.descricao)
        assertTrue(painel().mesmoPonto.isEmpty(), "com a linha, não há barras")
    }

    @Test fun `as linhas de referencia do grafico sao numeros redondos e poucas`() {
        assertEquals(listOf(20000L, 40000L, 60000L), painel().ritmo!!.referencias)
        assertEquals(listOf(100000L, 200000L), ConstrutorPainel.referencias(243000))
        assertEquals(listOf(500000L, 1000000L), ConstrutorPainel.referencias(1200000))
        for (m in listOf(1L, 99L, 5000L, 75500L, 100000L, 999999L, 123456789L)) {
            val l = ConstrutorPainel.referencias(m)
            assertTrue(l.size <= 4 && l.all { it in 1..m && it % 100 == 0L }, "$m: $l")
        }
    }

    @Test fun `primeiro mes nao compara nem mostra meses`() {
        val p = painel(soUmMes())
        assertEquals("Este é o primeiro mês. A comparação aparece quando o próximo começar.", p.frase)
        assertNull(p.ritmo)
        assertTrue(p.mesmoPonto.isEmpty())
        assertTrue(p.meses.isEmpty())
        assertNull(p.fraseCategorias)
        assertTrue(p.categorias.all { it.marca == null && it.antes == null })
        assertNull(p.fraseSemana, "só 4 dias")
    }

    @Test fun `mes vazio entre os dois nao vira o mes passado`() {
        // O script omite o mês sem linhas: depois de Janeiro vem Novembro.
        val g = gastos().let { it.copy(meses = listOf(it.meses[0], it.meses[1].copy(mes = "2026-11", inicio = "2026-11-05")), diasMesAnterior = emptyList(),
            porCategoria = it.porCategoria.map { c -> c.copy(ateOMesmoPonto = null) }) }
        val p = painel(g)
        assertEquals("Não há gastos de dezembro para comparar.", p.frase)
        assertNull(p.ritmo)
        assertEquals(listOf("Janeiro", "Novembro"), p.meses.map { it.nome })
    }

    @Test fun `com o script antigo a linha vira barras do mesmo ponto e as categorias ficam sem comparacao`() {
        val p = painel(doScriptAntigo())
        assertNull(p.ritmo)
        assertEquals(listOf("Janeiro", "Dezembro"), p.mesmoPonto.map { it.nome })
        assertEquals(listOf(75500L, 25000L), p.mesmoPonto.map { it.valor })
        assertEquals(1f, p.mesmoPonto[0].fracao)
        assertEquals("R$ 505,00 a mais que em dezembro até o mesmo dia.", p.frase)
        assertEquals(listOf(48000L, 21000L, 6500L), p.categorias.map { it.valor })
        assertTrue(p.categorias.all { it.marca == null })
        assertNull(p.fraseCategorias)
    }

    @Test fun `categorias da maior para a menor, com o traco do mes passado e o sem categoria no fim`() {
        val p = painel()
        assertEquals(listOf("Mercado", "Lazer", "Sem categoria"), p.categorias.map { it.nome })
        assertEquals(listOf(48000L, 21000L, 6500L), p.categorias.map { it.valor })
        assertEquals(75500L, p.categorias.sumOf { it.valor }, "as barras somam o gastei até hoje")
        assertEquals(listOf(false, false, true), p.categorias.map { it.semCategoria })
        assertEquals(1f, p.categorias[0].fracao)
        assertEquals(150f / 480f, p.categorias[0].marca!!, 0.0001f)
        assertNull(p.categorias[2].marca)
        assertEquals("R$ 150,00 em dezembro até o mesmo dia", p.categorias[0].antes)
        assertEquals("Mercado foi o que mais subiu: R$ 330,00 a mais que em dezembro.", p.fraseCategorias)
        assertEquals("Dezembro até o mesmo dia", p.legendaMarca)
    }

    @Test fun `parcela sem categoria que ainda vence nao entra na barra de sem categoria`() {
        // Uma compra parcelada recém-chegada: R$ 40 de hoje e R$ 40 que vencem depois de hoje, as duas sem categoria.
        val g = gastos().let { it.copy(meses = listOf(it.meses[0].copy(gastei = 79500, sobrou = 340500, semCategoria = 10500), it.meses[1])) }
        val p = painel(g)
        assertEquals(6500L, p.categorias.last { it.semCategoria }.valor)
        assertEquals(75500L, p.categorias.sumOf { it.valor }, "as barras somam o gastei até hoje")
        // Só há parcela futura sem categoria: a barra some.
        val soFutura = gastos().let { it.copy(meses = listOf(it.meses[0].copy(gastei = 73000 + 4000, semCategoria = 4000), it.meses[1]),
            dias = listOf(GastoDia("2027-01-07", 69000), GastoDia("2027-01-08", 0), GastoDia("2027-01-09", 0), GastoDia("2027-01-10", 0))) }
        assertTrue(painel(soFutura).categorias.none { it.semCategoria })
    }

    @Test fun `com o script antigo as categorias avisam que incluem o que ainda vence`() {
        val g = doScriptAntigo().let { it.copy(meses = listOf(it.meses[0].copy(gastei = 85500, sobrou = 334500), it.meses[1])) }
        assertEquals("Inclui o que ainda vence neste mês.", painel(g).fraseCategorias)
    }

    @Test fun `o fim do mes so aparece no grafico enquanto hoje nao chegou la`() {
        assertEquals("fim do mês", painel().ritmo!!.fim)
        val longo = gastos().copy(diasMesAnterior = listOf(15000, 10000, 47000))
        assertNull(painel(longo).ritmo!!.fim, "este mês já tem mais dias que o passado")
        assertNull(painel(gastos().copy(diasMesAnterior = listOf(15000, 10000, 40000, 7000))).ritmo!!.fim)
    }

    @Test fun `categoria so do mes passado aparece com o traco, e a zerada nao aparece`() {
        val g = gastos().copy(porCategoria = listOf(
            GastoCategoria("Zerada", listOf(0, 0), 0, 0), GastoCategoria("Antiga", listOf(0, 9000), 0, 9000), GastoCategoria("Nova", listOf(100, 0), 100, 0),
            GastoCategoria("Ainda vai vir", listOf(0, 7000), 0, 0),
        ))
        val p = painel(g)
        assertEquals(listOf("Nova", "Antiga", "Sem categoria"), p.categorias.map { it.nome })
        assertEquals(1f, p.categorias[1].marca)
        assertNull(p.categorias[0].marca, "zero no mês passado não ganha traço")
        val caiu = gastos().copy(porCategoria = listOf(GastoCategoria("Mercado", listOf(100, 9000), 100, 9000)))
        assertNull(painel(caiu).fraseCategorias, "nada subiu")
    }

    @Test fun `estorno maior que as compras nao quebra as barras nem a linha`() {
        val g = gastos().copy(dias = listOf(GastoDia("2027-01-07", -300), GastoDia("2027-01-08", 0), GastoDia("2027-01-09", 0), GastoDia("2027-01-10", 0)),
            porCategoria = listOf(GastoCategoria("Lazer", listOf(-300, 0), -300, 0)))
        val p = painel(g)
        assertEquals("-R$ 3,00", p.gastei)
        assertEquals(0f, p.categorias.first { it.nome == "Lazer" }.fracao)
        assertTrue(p.ritmo!!.maximo >= 1)
        assertEquals("-3", p.semanas.flatMap { it.dias }.filterNotNull().first().texto)
    }

    @Test fun `quantos lancamentos esperam categoria`() {
        fun com(noApp: Int, escolhas: Escolhas = Escolhas.NENHUMA) = ConstrutorPainel.montar(gastos().copy(aClassificar = 9), geradoEm, noApp, escolhas).esperamCategoria
        val demora = "As categorias que você escolheu entram nestes números em até 5 minutos. Depois disso, toque em Atualizar."
        assertEquals("2 esperam categoria, no começo desta tela.", com(2))
        assertEquals("1 espera categoria, no começo desta tela.", com(1))
        assertNull(com(0), "sem escolha nenhuma a caminho, a tela não promete nada")
        assertEquals(demora, com(0, Escolhas.A_CAMINHO))
        assertEquals("1 espera categoria, no começo desta tela. $demora", com(1, Escolhas.A_CAMINHO))
        assertEquals("As categorias que você escolheu estão guardadas e entram nestes números quando o envio voltar.", com(0, Escolhas.PARADAS))
        assertNull(painel(gastos().copy(aClassificar = 0)).esperamCategoria)
    }

    @Test fun `calendario de segunda a domingo com o total da semana`() {
        // 7/1/2027 é quinta e 10/1 é domingo: uma semana só, com três casas vazias antes.
        val s = painel().semanas
        assertEquals(1, s.size)
        assertEquals(listOf(null, null, null, 7, 8, 9, 10), s[0].dias.map { it?.dia })
        assertEquals(listOf("45", "0", "690", "20"), s[0].dias.filterNotNull().map { it.texto })
        assertEquals(listOf(1, 0, 4, 1), s[0].dias.filterNotNull().map { it.tom })
        assertEquals("755", s[0].total)
        val mais = painel(gastos().copy(dias = gastos().dias + GastoDia("2027-01-11", 123456), diasDecorridos = 5)).semanas
        assertEquals(listOf(11, null, null, null, null, null, null), mais[1].dias.map { it?.dia })
        assertEquals("1.235", mais[1].total)
    }

    @Test fun `data que nao existe no calendario nao derruba a tela`() {
        val g = gastos().copy(dias = listOf(GastoDia("2027-02-31", 100)), diasDecorridos = 1)
        assertTrue(painel(g).semanas.isEmpty())
    }

    @Test fun `ultimos 7 dias contra os 7 anteriores, juntando o fim do mes passado`() {
        // 4 dias de janeiro (755) + os 3 últimos de dezembro (0); antes disso, 7 dias de dezembro com 200 no dia 29.
        assertEquals("Últimos 7 dias: R$ 755,00. Nos 7 anteriores: R$ 200,00.", painel().fraseSemana)
        assertNull(painel(doScriptAntigo()).fraseSemana, "sem os dias do mês passado só há 4 dias")
    }

    @Test fun `com o script antigo, mes aberto ha muito tempo usa o total e nao inventa ritmo`() {
        val p = painel(doScriptAntigo().copy(diasDecorridos = 80))
        assertEquals("Gastei no mês", p.rotuloGastei)
        assertEquals("R$ 755,00", p.gastei)
        assertNull(p.ritmo)
        assertNotNull(p.avisoDiasCortados)
    }

    @Test fun `meses com barra do gasto, traco do recebido e situacao em palavras`() {
        val g = gastos().let { it.copy(meses = it.meses + it.meses[1].copy(mes = "2026-11", recebi = 100000, gastei = 180000, sobrou = -80000) +
            it.meses[1].copy(mes = "2026-10", recebi = 0, gastei = 5000, sobrou = -5000),
            porCategoria = it.porCategoria.map { c -> c.copy(valores = c.valores + listOf(0L, 0L)) }) }
        val m = painel(g).meses
        assertEquals(listOf("Janeiro", "Dezembro", "Novembro", "Outubro"), m.map { it.nome })
        assertEquals(listOf("até agora", "sobrou R$ 2.780,00", "faltou R$ 800,00", "sem entradas registradas"), m.map { it.situacao })
        assertEquals("Gastei " + painel(g).gastei + " · Recebi R$ 4.200,00", m[0].valores, "o mês de agora repete o número do começo da tela")
        assertEquals(listOf("Gastei R$ 720,00 · Recebi R$ 3.500,00", "Gastei R$ 1.800,00 · Recebi R$ 1.000,00", "Gastei R$ 50,00"), m.drop(1).map { it.valores })
        assertEquals(72000f / 420000f, m[1].fracao, 0.0001f)
        assertEquals(350000f / 420000f, m[1].marca!!, 0.0001f)
        assertNull(m[3].marca)
    }

    @Test fun `mes sem nenhum gasto`() {
        val g = soUmMes().let { it.copy(meses = listOf(it.meses[0].copy(gastei = 0, semCategoria = 0, sobrou = 420000)), porCategoria = emptyList(),
            dias = it.dias.map { d -> d.copy(valor = 0) }, aClassificar = 0) }
        val p = painel(g)
        assertEquals("R$ 0,00", p.gastei)
        assertTrue(p.categorias.isEmpty())
        assertNull(p.esperamCategoria)
    }

    // ---------- revisão independente de 22/12 ----------

    @Test fun `mes passado registrado so a partir do meio nao entra em nenhuma comparacao`() {
        val p = painel(gastos().copy(primeiroGasto = "2026-12-22"))
        assertEquals("Dezembro começou a ser registrado no dia 22. A comparação aparece no próximo mês.", p.frase)
        assertNull(p.ritmo)
        assertTrue(p.mesmoPonto.isEmpty())
        assertNull(p.fraseCategorias)
        assertNull(p.legendaMarca)
        assertTrue(p.categorias.all { it.marca == null && it.antes == null })
        assertEquals("R$ 755,00", p.gastei)
        assertEquals(listOf("Janeiro", "Dezembro"), p.meses.map { it.nome }, "os meses continuam na lista")
        assertEquals("R$ 505,00 a mais que em dezembro até o mesmo dia.", painel(gastos().copy(primeiroGasto = "2026-12-05")).frase, "desde o primeiro dia")
        // Dezembro só tem o Salário, lançado depois; o primeiro gasto já é de janeiro.
        assertEquals("Não há gastos de dezembro para comparar.", painel(gastos().copy(primeiroGasto = "2027-01-08")).frase)
    }

    @Test fun `os 7 dias anteriores so aparecem se todos foram registrados`() {
        // 10/1 menos 13 dias = 28/12: a partir daí os 14 dias precisam estar registrados.
        assertEquals("Últimos 7 dias: R$ 755,00. Nos 7 anteriores: R$ 200,00.", painel(gastos().copy(primeiroGasto = "2026-12-28")).fraseSemana)
        assertNull(painel(gastos().copy(primeiroGasto = "2026-12-29")).fraseSemana)
    }

    @Test fun `barras do mesmo dia deixam de fora o mes registrado pela metade`() {
        // Sem os dias do mês passado (mais de 45), a linha vira barras; novembro começou a ser registrado no dia 20.
        val g = gastos().let { it.copy(meses = it.meses + it.meses[1].copy(mes = "2026-11", inicio = "2026-11-05"), diasMesAnterior = emptyList(),
            primeiroGasto = "2026-11-20", porCategoria = it.porCategoria.map { c -> c.copy(valores = c.valores + 0L) }) }
        assertEquals(listOf("Janeiro", "Dezembro"), painel(g).mesmoPonto.map { it.nome })
    }

    @Test fun `mes com mais dias que o passado compara com o mes passado inteiro, e diz isso`() {
        // Dezembro com 3 dias (5/12 a 7/12, para caber no teste) e janeiro já no 4º.
        val g = gastos().let { it.copy(diasMesAnterior = listOf(15000, 10000, 47000), inicioMesAtual = "2026-12-08",
            meses = listOf(it.meses[0].copy(inicio = "2026-12-08"), it.meses[1].copy(gasteiAteOMesmoPonto = 72000))) }
        val p = painel(g)
        assertEquals("R$ 35,00 a mais que em dezembro inteiro (3 dias).", p.frase)
        assertEquals("Mercado foi o que mais subiu: R$ 330,00 a mais que em dezembro.", p.fraseCategorias)
        assertEquals("Dezembro inteiro", p.legendaMarca)
        assertEquals("R$ 150,00 em dezembro inteiro", p.categorias[0].antes)
        assertTrue("Dezembro inteiro, com 3 dias, fechou em R$ 720,00." in p.ritmo!!.descricao, p.ritmo.descricao)
        val igual = g.copy(meses = listOf(g.meses[0], g.meses[1].copy(gasteiAteOMesmoPonto = 75500)))
        assertEquals("Igual a dezembro inteiro (3 dias).", painel(igual).frase)
        assertEquals("R$ 15,00 a mais que em dezembro até o mesmo dia.",
            painel(g.copy(diasDecorridos = 3, dias = g.dias.take(3))).frase, "no último dia ainda é o mesmo dia")
    }

    @Test fun `com a lista de dias cortada o ate hoje vem pronto do script`() {
        // Mês aberto há 80 dias: 5.000 gastos, dos quais só 755 nos dias mandados, e uma parcela de 100 ainda por vencer.
        val g = gastos().let { it.copy(diasDecorridos = 80, gasteiAteHoje = 500000,
            meses = listOf(it.meses[0].copy(gastei = 510000, sobrou = -90000), it.meses[1])) }
        val p = painel(g)
        assertEquals("Gastei até hoje", p.rotuloGastei)
        assertEquals("R$ 5.000,00", p.gastei)
        assertNull(p.ritmo)
        assertEquals(listOf(48000L, 21000L), p.categorias.filter { !it.semCategoria }.map { it.valor })
        assertNotNull(p.avisoDiasCortados)
    }

    @Test fun `o mes anterior e o que o script diz, mesmo pulando um mes do calendario`() {
        // Salários em 31/01 e 01/03: não existe fevereiro, e o anterior a março é janeiro.
        val g = gastos().let { it.copy(mesAtual = "2027-03", inicioMesAtual = "2027-03-01", mesAnterior = "2027-01", primeiroGasto = "2026-12-05",
            meses = listOf(it.meses[0].copy(mes = "2027-03", inicio = "2027-03-01"), it.meses[1].copy(mes = "2027-01", inicio = "2027-01-31"))) }
        assertEquals("R$ 505,00 a mais que em janeiro até o mesmo dia.", painel(g).frase)
        assertNotNull(painel(g).ritmo)
    }

    @Test fun `resumo que perdeu os meses anteriores nao diz que e o primeiro mes`() {
        assertEquals("Os meses anteriores não couberam no resumo. Por isso não há comparação.", painel(soUmMes().copy(primeiroGasto = "2026-12-05")).frase)
    }

    // ---------- o visual do Canhoto (0.12.0) ----------

    @Test fun `a comparacao diz se subiu ou desceu, para a tela por o desenho certo`() {
        assertEquals(Sentido.A_MAIS, painel().sentido)
        val g = gastos()
        fun comAntes(v: Long) = g.copy(meses = listOf(g.meses[0], g.meses[1].copy(gasteiAteOMesmoPonto = v)))
        assertEquals(Sentido.A_MENOS, painel(comAntes(90000)).sentido)
        assertNull(painel(comAntes(75500)).sentido, "igual não é nem mais nem menos")
        assertNull(painel(soUmMes()).sentido, "sem comparação não há sentido")
    }

    @Test fun `cada quadradinho vale um valor redondo e a barra nunca passa de 20`() {
        mapOf(1L to 100L, 20_00L to 1_00L, 20_01L to 2_00L, 480_00L to 50_00L, 1_000_00L to 50_00L, 1_000_01L to 100_00L, 123_456_789L to 100_000_00L)
            .forEach { (maior, vale) -> assertEquals(vale, ConstrutorPainel.valorDoQuadrado(maior), "maior $maior") }
        val p = painel()
        assertEquals(50_00L, p.valorDoQuadrado)
        assertEquals(480f / 50f, p.quadradosNaMaior, 0.0001f)
    }
}
