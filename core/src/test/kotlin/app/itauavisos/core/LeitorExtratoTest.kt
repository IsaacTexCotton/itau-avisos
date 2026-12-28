package app.itauavisos.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** Leitura do extrato em PDF pela posição das letras. Tudo inventado. */
class LeitorExtratoTest {
    private fun lido(letras: List<Letra>) = assertIs<LeitorExtrato.Resultado.Lido>(LeitorExtrato.ler(letras)).extrato
    private fun erro(letras: List<Letra>) = assertIs<LeitorExtrato.Resultado.Erro>(LeitorExtrato.ler(letras)).motivo

    @Test fun `le data, tipo, descricao e valor de cada linha`() {
        val e = lido(ExtratoFalso.simples {
            linha("05/12/2026", "COMPRA DÉBITO", "PADARIA EXEMPLO", "-10,00")
            linha("04/12/2026", "PIX RECEBIDO", "MARINA EXEMPLO", "1.234,56")
        })
        assertEquals(
            listOf(LinhaExtrato("2026-12-05", "COMPRA DÉBITO", "PADARIA EXEMPLO", -1000), LinhaExtrato("2026-12-04", "PIX RECEBIDO", "MARINA EXEMPLO", 123456)),
            e.linhas,
        )
    }

    @Test fun `a ordem das letras no arquivo nao importa`() {
        val letras = ExtratoFalso.simples { linha("05/12/2026", "PIX ENVIADO", "JOAO EXEMPLO", "-35,90") }
        assertEquals(listOf(LinhaExtrato("2026-12-05", "PIX ENVIADO", "JOAO EXEMPLO", -3590)), lido(letras.shuffled(kotlin.random.Random(7))).linhas)
    }

    @Test fun `letras afastadas umas das outras ainda formam as palavras`() {
        val e = lido(ExtratoFalso.simples(espaco = 1.6f) { linha("05/12/2026", "PIX ENVIADO", "JOAO EXEMPLO", "-35,90") })
        assertEquals(listOf(LinhaExtrato("2026-12-05", "PIX ENVIADO", "JOAO EXEMPLO", -3590)), e.linhas)
    }

    @Test fun `linha so com data e valor e o saldo do dia`() {
        val e = lido(ExtratoFalso.simples {
            saldo("05/12/2026", "1.090,00")
            linha("05/12/2026", "COMPRA DÉBITO", "PADARIA EXEMPLO", "-10,00")
            saldo("04/12/2026", "-1.100,00")
        })
        assertEquals(mapOf("2026-12-05" to 109000L, "2026-12-04" to -110000L), e.saldos)
        assertEquals(1, e.linhas.size)
    }

    @Test fun `saldo escrito por extenso e saldo na mesma linha do lancamento`() {
        val e = lido(ExtratoFalso.simples {
            linha("05/12/2026", "COMPRA DÉBITO", "PADARIA EXEMPLO", "-10,00", "90,00")
            linha("04/12/2026", "SALDO DO DIA", "", "", "100,00")
            linha("01/12/2026", "SALDO ANTERIOR", "", "", "70,00")
        })
        assertEquals(mapOf("2026-12-05" to 9000L, "2026-12-04" to 10000L, "2026-11-30" to 7000L), e.saldos)
        assertEquals(listOf(-1000L), e.linhas.map { it.centavos })
    }

    @Test fun `lancamentos futuros ficam de fora`() {
        val f = ExtratoFalso().apply {
            titulo("extrato conta corrente"); titulo("Lançamentos futuros"); titulo("Saídas futuras"); cabecalho()
            linha("20/12/2026", "SAÍDA APLIC AUTOMAT", "COFRINHOS", "-50,00")
            titulo("Lançamentos"); cabecalho()
            linha("05/12/2026", "COMPRA DÉBITO", "PADARIA EXEMPLO", "-10,00")
        }
        val e = lido(f.letras)
        assertEquals(listOf("2026-12-05"), e.linhas.map { it.dia })
        assertEquals(1, e.futuros)
    }

    @Test fun `o tipo colado na descricao e separado pela coluna do cabecalho`() {
        val e = lido(ExtratoFalso.simples {
            // O tipo vai até encostar na coluna da descrição, sem espaço nenhum.
            val tipo = "SAIDA APLIC AUTOMATICA MUITO COMPRID"
            escrever("05/12/2026", 30f)
            escrever(tipo, ExtratoFalso.DESCRICAO - tipo.sumOf { if (it == ' ') 0.28 * 8 else 0.5 * 8 }.toFloat())
            escrever("COFRINHOS", ExtratoFalso.DESCRICAO); escrever("-50,00", 456f)
        })
        assertEquals("SAIDA APLIC AUTOMATICA MUITO COMPRID" to "COFRINHOS", e.linhas.single().let { it.tipo to it.descricao })
    }

    @Test fun `sem a coluna no lugar, o tipo conhecido separa a descricao`() {
        val f = ExtratoFalso().apply {
            titulo("extrato conta corrente"); titulo("Lançamentos")
            escrever("Data", 30f); escrever("Lançamentos", 90f); escrever("Valor (R$)", 440f); y += 16f
            listOf("COMPRA DÉBITO PADARIA EXEMPLO", "PAGAMENTO DE PIX QRCODE LOJA EXEMPLO", "SALÁRIO").forEach {
                escrever("05/12/2026", 30f); escrever(it, 90f); escrever("-10,00", 456f); y += 16f
            }
        }
        assertEquals(
            listOf("COMPRA DÉBITO" to "PADARIA EXEMPLO", "PAGAMENTO DE PIX QRCODE" to "LOJA EXEMPLO", "SALÁRIO" to ""),
            lido(f.letras).linhas.map { it.tipo to it.descricao },
        )
    }

    @Test fun `o cabecalho repetido em cada pagina nao vira lancamento`() {
        val f = ExtratoFalso().apply {
            titulo("extrato conta corrente"); titulo("Lançamentos"); cabecalho()
            linha("05/12/2026", "COMPRA DÉBITO", "PADARIA EXEMPLO", "-10,00")
            novaPagina(); cabecalho()
            linha("04/12/2026", "COMPRA DÉBITO", "MERCADO EXEMPLO", "-20,00")
        }
        assertEquals(listOf(-1000L, -2000L), lido(f.letras).linhas.map { it.centavos })
    }

    @Test fun `descricao em duas linhas fica inteira`() {
        val e = lido(ExtratoFalso.simples {
            linha("06/12/2026", "COMPRA DÉBITO", "OUTRA LOJA", "-1,00")
            y += 4f
            escrever("MERCADO CENTRAL", ExtratoFalso.DESCRICAO, y - 5f)
            escrever("DA VILA EXEMPLO", ExtratoFalso.DESCRICAO, y + 5f)
            linha("05/12/2026", "COMPRA DÉBITO", "", "-10,00")
        })
        assertEquals(listOf("OUTRA LOJA", "MERCADO CENTRAL DA VILA EXEMPLO"), e.linhas.map { it.descricao })
    }

    @Test fun `numero no fim da descricao nao entra no valor`() {
        val e = lido(ExtratoFalso.simples { linha("05/12/2026", "COMPRA DÉBITO", "LOJA 12", "10,00") })
        assertEquals(LinhaExtrato("2026-12-05", "COMPRA DÉBITO", "LOJA 12", 1000), e.linhas.single())
    }

    @Test fun `menos separado do numero, menos tipografico e menos no fim`() {
        val e = lido(ExtratoFalso.simples {
            linha("05/12/2026", "COMPRA DÉBITO", "A LOJA", "- 10,00")
            linha("05/12/2026", "COMPRA DÉBITO", "B LOJA", "−11,00")
            linha("05/12/2026", "COMPRA DÉBITO", "C LOJA", "12,00-")
        })
        assertEquals(listOf(-1000L, -1100L, -1200L), e.linhas.map { it.centavos })
    }

    @Test fun `letra desenhada duas vezes para parecer negrito conta uma vez`() {
        val letras = ExtratoFalso.simples { linha("05/12/2026", "COMPRA DÉBITO", "PADARIA EXEMPLO", "-11,00") }
        val dobradas = letras.flatMap { listOf(it, it.copy(x = it.x + 0.3f)) }
        assertEquals(LinhaExtrato("2026-12-05", "COMPRA DÉBITO", "PADARIA EXEMPLO", -1100), lido(dobradas).linhas.single())
    }

    @Test fun `dinheiro escrito na descricao e hifen no fim do nome nao mudam o valor`() {
        val e = lido(ExtratoFalso.simples {
            linha("05/12/2026", "COMPRA DÉBITO", "TUDO POR 10,00", "-25,00")
            linha("05/12/2026", "PIX RECEBIDO", "MARIA EXEMPLO -", "26,00")
        })
        assertEquals(listOf(-2500L, 2600L), e.linhas.map { it.centavos })
        assertEquals("TUDO POR 10,00", e.linhas.first().descricao)
        assertEquals(emptyMap(), e.saldos)
    }

    @Test fun `valor so na coluna do saldo e saldo, seja qual for o texto`() {
        val e = lido(ExtratoFalso.simples {
            linha("05/12/2026", "COMPRA DÉBITO", "A LOJA", "-10,00")
            linha("05/12/2026", "SDO CTA/APL AUTOMATICAS", "", "", "2.000,00")
        })
        assertEquals(1, e.linhas.size)
        assertEquals(mapOf("2026-12-05" to 200000L), e.saldos)
    }

    @Test fun `linha de valor zero nao e lancamento`() {
        val e = lido(ExtratoFalso.simples { linha("05/12/2026", "TARIFA ISENTA", "", "0,00"); linha("05/12/2026", "COMPRA DÉBITO", "A LOJA", "-10,00") })
        assertEquals(listOf(-1000L), e.linhas.map { it.centavos })
    }

    @Test fun `aviso no rodape sobre lancamentos futuros nao esconde as linhas seguintes`() {
        val e = lido(ExtratoFalso.simples {
            linha("05/12/2026", "COMPRA DÉBITO", "A LOJA", "-10,00")
            y += 30f; titulo("Os lançamentos futuros podem mudar até a data.")
            titulo("Lançamentos futuros são previsões e podem ser alterados até o dia do débito.")
            novaPagina(); cabecalho()
            linha("04/12/2026", "COMPRA DÉBITO", "B LOJA", "-11,00")
        })
        assertEquals(listOf("A LOJA", "B LOJA"), e.linhas.map { it.descricao })
        assertEquals(0, e.futuros)
    }

    @Test fun `sobra da descricao de cima no meio do caminho nao vai para a linha de baixo`() {
        val e = lido(ExtratoFalso.simples {
            linha("06/12/2026", "COMPRA DÉBITO", "MERCADO CENTRAL", "-1,00")
            y -= 6f; escrever("DA VILA", ExtratoFalso.DESCRICAO); y += 10f
            linha("05/12/2026", "COMPRA DÉBITO", "PADARIA", "-10,00")
        })
        assertEquals(listOf("MERCADO CENTRAL DA VILA", "PADARIA"), e.linhas.map { it.descricao })
    }

    @Test fun `documento e numero longo na descricao sao escondidos na leitura`() {
        val cpf = listOf("123", "456", "789").joinToString(".") + "-09"
        val e = lido(ExtratoFalso.simples { linha("05/12/2026", "PIX ENVIADO", "JOAO $cpf 99887766", "-10,00") })
        assertEquals("JOAO ***.***.***-** ****", e.linhas.single().descricao)
    }

    @Test fun `data que nao existe nao vira lancamento`() {
        val e = lido(ExtratoFalso.simples {
            linha("31/11/2026", "COMPRA DÉBITO", "A LOJA", "-10,00")
            linha("05/12/2026", "COMPRA DÉBITO", "B LOJA", "-11,00")
        })
        assertEquals(listOf("B LOJA"), e.linhas.map { it.descricao })
    }

    @Test fun `diz o motivo quando nao da para ler`() {
        assertEquals(LeitorExtrato.Motivo.SEM_TEXTO, erro(emptyList()))
        assertEquals(LeitorExtrato.Motivo.NAO_E_EXTRATO, erro(ExtratoFalso().apply { repeat(5) { titulo("Uma carta qualquer, sem coluna nenhuma.") } }.letras))
        assertEquals(LeitorExtrato.Motivo.VAZIO, erro(ExtratoFalso.simples { }))
    }

    // ---------- período e emissão (0.16.0) ----------

    private fun topo(espaco: Float = 0f, vararg titulos: String) = lido(ExtratoFalso(espaco).apply {
        titulo("extrato conta corrente"); titulos.forEach { titulo(it) }; titulo("Lançamentos"); cabecalho(); linha("05/12/2026", "COMPRA DÉBITO", "PADARIA EXEMPLO", "-10,00")
    }.letras)

    @Test fun `le o periodo e o dia da emissao, no topo`() {
        for (e in listOf(0f, 1.6f)) {
            val x = topo(e, "período de visualização: 01/12/2026 até 15/12/2026", "emitido em: 16/12/2026 às 18:00:00")
            assertEquals(("2026-12-01" to "2026-12-15") to "2026-12-16", x.periodo to x.emissao)
            assertEquals(1, x.linhas.size)
        }
    }

    @Test fun `sem periodo, ou com um que nao serve, fica sem`() {
        assertEquals(null to null, topo().let { it.periodo to it.emissao })
        assertEquals(null, topo(0f, "período de visualização: 15/12/2026 até 01/12/2026").periodo)
        assertEquals(null, topo(0f, "período de visualização: 01/01/2026 até 31/01/2026").periodo, "o lançamento está fora dele")
    }
}
