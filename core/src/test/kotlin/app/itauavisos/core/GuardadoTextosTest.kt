package app.itauavisos.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** O que a linha da primeira tela e a tela Guardado dizem. Tudo inventado. */
class GuardadoTextosTest {
    private val livro = LivroCategorias()
    private fun ms(dia: String) = Horas.paraMs("${dia}T12:00:00-03:00")
    private fun linha() = TextosGuardado.linha(livro.guardado(ms("2027-02-20")))
    private fun avisos() = TextosGuardado.avisos(livro.guardado(ms("2027-02-20")))
    private fun importar(emitido: String, de: String, vararg l: LinhaExtrato, naoLidas: Int = 0) {
        val p = PlanoExtrato.montar(Extrato(l.toList(), emptyMap(), 0, naoLidas, de to emitido, emitido), livro, ms(emitido))
        livro.importar(p.itens, p.itens.filter { it.marcado }.map { it.gasto.id }.toSet(), ms(emitido), emptySet(), p.cobertura)
    }
    private fun guardou(dia: String, c: Long) = LinhaExtrato(dia, "SAÍDA APLIC AUTOMAT", "COFRINHOS", -c)
    private fun retirou(dia: String, c: Long) = LinhaExtrato(dia, "RESGATE", "COFRINHOS", c)

    @Test fun `do comeco ao extrato que falta`() {
        assertEquals("Digitar" to "quanto você tem nos cofrinhos", linha())
        livro.digitarGuardado(200000, ms("2027-01-05"))
        assertEquals("R$ 2.000,00" to "nos cofrinhos, digitado em 05/01", linha())
        importar("2027-01-20", "2027-01-01", guardou("2027-01-12", 35000))
        assertEquals("R$ 2.350,00" to "nos cofrinhos, até 19/01", linha())
        assertEquals(emptyList(), avisos())
        importar("2027-01-21", "2027-01-10", guardou("2027-01-12", 35000), guardou("2027-01-21", 100))
        assertEquals("R$ 2.351,00" to "nos cofrinhos, até 20/01 e 1 movimento depois", linha())
        importar("2027-02-01", "2027-01-26", guardou("2027-01-28", 100))
        assertEquals("R$ 2.352,00" to "confira: falta extrato", linha())
        assertEquals(listOf("Falta o extrato de 21/01 a 25/01. O que você guardou ou retirou nesses dias pode não estar na conta. Coloque o extrato ou corrija o valor."), avisos())
    }

    @Test fun `perguntas, e a frase de cada uma`() {
        livro.digitarGuardado(200000, ms("2027-01-05"))
        importar("2027-01-20", "2027-01-01", guardou("2027-01-07", 30000), LinhaExtrato("2027-01-16", "DINHEIRO GUARDADO", "VIAGEM", -8000), LinhaExtrato("2027-01-17", "DINHEIRO GUARDADO", "VIAGEM", -100))
        assertEquals("R$ 2.300,00" to "2 para conferir", linha())
        val p = livro.guardado(ms("2027-02-20"))
        assertEquals(
            listOf(
                "+ R$ 81,00, em 2 vezes, a última em 17/01: \"Dinheiro Guardado: Viagem\". É de um cofrinho? Ainda não está na conta. Se for, sai de Gastei ou Recebi.",
                "Você guardou R$ 300,00, com data de 07/01 no extrato. Foi antes ou depois de digitar o valor, em 05/01?",
            ),
            p.perguntas.map { TextosGuardado.pergunta(it, p) },
        )
    }

    @Test fun `abaixo de zero nao mostra o numero`() {
        livro.digitarGuardado(100, ms("2027-01-05"))
        importar("2027-01-20", "2027-01-01", retirou("2027-01-12", 35000))
        assertEquals("Corrigir" to "confira: deu menos que zero", linha())
    }

    @Test fun `observacoes nao acendem a linha da primeira tela`() {
        livro.digitarGuardado(200000, ms("2027-01-05"))
        importar("2027-01-20", "2027-01-01", retirou("2027-01-12", 1000), naoLidas = 1)
        assertEquals("nos cofrinhos, até 19/01", linha().second)
        assertEquals(3, TextosGuardado.observacoes(livro.guardado(ms("2027-02-20"))).size)
    }

    @Test fun `diferenca ao corrigir`() {
        livro.digitarGuardado(200000, ms("2027-01-05"))
        val p = livro.guardado(ms("2027-02-20"))
        assertEquals("+ R$ 12,40", TextosGuardado.diferenca(p, 201240))
        assertEquals("- R$ 12,40", TextosGuardado.diferenca(p, 198760))
        assertEquals("nenhuma", TextosGuardado.diferenca(p, 200000))
        assertNull(TextosGuardado.diferenca(LivroCategorias().guardado(0), 100))
        // Rendimento só explica dinheiro a mais.
        assertEquals("Pode ser rendimento, ou algo que ainda não veio no extrato. Não entra em Gastei nem em Recebi.", TextosGuardado.porQueDifere(p, 201240))
        assertEquals("Pode ser algo que ainda não veio no extrato, ou uma linha que não era do cofrinho. Não entra em Gastei nem em Recebi.", TextosGuardado.porQueDifere(p, 198760))
        assertEquals("Igual ao que o app calculava.", TextosGuardado.porQueDifere(p, 200000))
    }
}
