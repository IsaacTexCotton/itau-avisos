package app.itauavisos.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Um Pix numa das categorias dele, e o extrato que corta o nome: o aviso nunca entra calado onde o nome inteiro lembrava. Tudo inventado. */
class PixNaPropriaTest {
    private val livro = LivroCategorias()
    private var agora = ms("2027-03-01T08:00")
    private var n = 0

    init { livro.comecarEm(ms("2027-01-01T00:00")); livro.relogio = { agora } }

    private fun ms(q: String) = Horas.paraMs("$q:00-03:00")
    private fun em(q: String) { agora = ms(q) }

    private fun chega(titulo: String, texto: String, q: String): String {
        em(q)
        val id = Apoio.id(++n)
        livro.acompanhar(listOf(Aviso(id, "com.itau", agora, agora, titulo, texto)), agora)
        return id
    }
    private fun pix(nome: String, valor: String, q: String) = chega("Feito. Pix enviado", "Você enviou R$ $valor para $nome.", q)
    private fun l(data: String, tipo: String, desc: String, centavos: Long) = LinhaExtrato(data, tipo, desc, centavos)

    /** Um extrato em que tudo bate: os saldos saem de [antes] e das linhas. */
    private fun extrato(antes: Long, vararg linhas: LinhaExtrato): PlanoExtrato {
        val lista = listOf(l("2027-02-01", "TARIFA", "PACOTE EXEMPLO", -100)) + linhas
        val dias = lista.map { it.dia }.distinct().sorted()
        val saldos = dias.associateWith { d -> antes + lista.filter { it.dia <= d }.sumOf { it.centavos } } + ("2027-01-31" to antes)
        val p = PlanoExtrato.montar(Extrato(lista, saldos, 0), livro, agora)
        livro.importar(p.itens, p.itens.filter { it.marcado }.map { it.gasto.id }.toSet(), agora, emptySet(), p.cobertura, p.paraSaldo)
        return p
    }
    private fun doExtrato(quem: String) = livro.todos.single { it.importadoMs > 0 && it.quem == quem }

    @Test fun `o aviso que chega depois de apagar o extrato da propria tambem pergunta`() {
        livro.corrigir(pix("Beltrana Exemplo Inventada", "10,00", "2027-02-20T09:00"), Categorias.E_MEU, "", Alcance.PROXIMOS)
        em("2027-03-05T08:00")
        extrato(500000, l("2027-03-02", "PIX ENVIADO", "BELTRANA EXEMPLO INV", -60000))
        livro.escolher(doExtrato("BELTRANA EXEMPLO INV").id, sua())
        livro.apagar(false, agoraMs = agora)
        val aviso = Apoio.id(77)
        livro.acompanhar(listOf(Aviso(aviso, "com.itau", ms("2027-03-02T09:00"), ms("2027-03-02T09:00"), "Feito. Pix enviado", "Você enviou R$ 600,00 para Beltrana Exemplo Inventada.")), agora)
        assertEquals("", livro.gasto(aviso)!!.categoria)
    }

    @Test fun `apagar o extrato de uma propria com o nome cortado deixa o aviso nos cards`() {
        livro.corrigir(pix("Beltrana Exemplo Inventada", "10,00", "2027-02-20T09:00"), Categorias.E_MEU, "", Alcance.PROXIMOS)
        em("2027-03-05T08:00")
        extrato(500000, l("2027-03-02", "PIX ENVIADO", "BELTRANA EXEMPLO INV", -60000))
        livro.escolher(doExtrato("BELTRANA EXEMPLO INV").id, sua())
        val aviso = Apoio.id(77)
        livro.acompanhar(listOf(Aviso(aviso, "com.itau", ms("2027-03-02T09:00"), ms("2027-03-02T09:00"), "Feito. Pix enviado", "Você enviou R$ 600,00 para Beltrana Exemplo Inventada.")), agora)
        assertTrue(livro.ehRepetido(aviso))
        livro.apagar(false, agoraMs = agora)
        assertEquals("", livro.gasto(aviso)!!.categoria, "entraria calado em É meu")
        livro.desfazerApagar(agora)
        assertTrue(livro.ehRepetido(aviso))
        assertNotNull(livro.contarTambem(aviso))
        assertEquals("", livro.gasto(aviso)!!.categoria, "são dois gastos: o segundo também pergunta")
    }

    private var codigo = ""
    private fun sua(): String { if (codigo.isEmpty()) codigo = livro.criarPropria("Meu hobby", agora)!!; return codigo }
}
