package app.itauavisos.core

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** O Recebi com a Divisão: o script já manda o valor sem o que ele devolveu, e a tela diz isso. Tudo inventado. */
class PainelDivisaoTest {
    private val exemplo = File("../exemplos/resposta-consulta.json").readText().trim()
    private val geradoEm = Horas.paraMs("2027-01-10T15:00:00-03:00")
    private fun ler(json: String) = (ContratoConsulta.lerResposta(json) as ContratoConsulta.Resposta.Ok).gastos
    private fun gastos() = ler(exemplo)
    private fun painel(g: Gastos, devolvi: Long = 0) = ConstrutorPainel.montar(g, geradoEm, devolvi = devolvi)

    /** Como o script responde com o [recebi] deste mês. */
    private fun comRecebi(recebi: Long) = gastos().let { it.copy(meses = listOf(it.meses[0].copy(recebi = recebi, sobrou = recebi - it.meses[0].gastei), it.meses[1])) }

    @Test fun `com devolucao, o Recebi fica como hoje e a nota diz quanto ja saiu`() {
        val p = painel(gastos(), devolvi = 60000)
        assertEquals("Já sem R$ 600,00 que devolvi", p.notaRecebi)
        assertEquals(painel(gastos()), p.copy(notaRecebi = null), "o resto da tela não muda")
        assertEquals("R$ 4.200,00", p.recebi)
        assertEquals("Recebi R$ 3.445,00 a mais do que gastei." to Sentido.A_MENOS, p.contraRecebi to p.sentidoRecebi)
        assertNull(p.semEntrada)
    }

    @Test fun `sem devolucao nao ha nota, e nao dizer devolvi e o mesmo que zero`() {
        assertNull(painel(gastos()).notaRecebi)
        assertEquals(ConstrutorPainel.montar(gastos(), geradoEm), painel(gastos(), devolvi = 0))
    }

    @Test fun `Recebi zero fica como hoje, mesmo com devolucao`() {
        val p = painel(comRecebi(0), devolvi = 60000)
        assertEquals(painel(comRecebi(0)), p)
        assertEquals("Nenhuma entrada registrada neste mês ainda.", p.semEntrada)
        assertNull(p.recebi)
        assertNull(p.notaRecebi)
        assertNull(p.contraRecebi)
    }

    @Test fun `Recebi negativo mostra o valor e diz que devolveu mais do que recebeu`() {
        // O valor da nota é o que falta no Recebi, e não tudo o que ele devolveu: aqui devolveu 800,00 e recebeu 200,00.
        for (devolvi in listOf(0L, 60000L, 80000L)) {
            val p = painel(comRecebi(-60000), devolvi)
            assertEquals("- R$ 600,00", p.recebi)
            assertEquals("Devolvi R$ 600,00 a mais do que recebi neste mês", p.notaRecebi)
            assertNull(p.semEntrada)
            assertNull(p.contraRecebi)
            assertNull(p.sentidoRecebi)
        }
    }

    @Test fun `o valor negativo chega pela resposta do script`() {
        val g = ler(exemplo.replaceFirst(Regex("\"recebi\":\\s*420000"), "\"recebi\": -60000"))
        assertEquals("- R$ 600,00", painel(g).recebi)
    }

    @Test fun `em Meses, o mes fechado com Recebi negativo diz a devolucao e mostra so o Gastei`() {
        val g = gastos().let { it.copy(meses = listOf(it.meses[0], it.meses[1].copy(recebi = -60000, sobrou = -132000))) }
        val m = painel(g).meses[1]
        assertEquals("devolvi R$ 600,00 a mais do que recebi", m.situacao)
        assertEquals("Gastei R$ 720,00", m.valores)
        assertNull(m.marca)
    }

    @Test fun `em Meses, o mes atual com Recebi negativo continua ate agora`() {
        val m = painel(comRecebi(-60000), devolvi = 60000).meses[0]
        assertEquals("até agora", m.situacao)
        assertEquals("Gastei R$ 755,00", m.valores)
    }
}
