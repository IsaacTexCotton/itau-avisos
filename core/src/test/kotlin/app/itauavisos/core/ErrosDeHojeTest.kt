package app.itauavisos.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Casos em que a 0.14.0 errava sem o Isaac escolher (revisão do plano, 24/12/2026). Nomes e valores inventados. */
class ErrosDeHojeTest {
    private val agora = Horas.paraMs("2026-12-24T12:00:00-03:00")
    private var n = 0
    private var livro = LivroCategorias().apply { comecarEm(Horas.inicioDoDia("2026-12-01")) }
    private fun l(d: String, tipo: String, nome: String, centavos: Long) = LinhaExtrato(d, tipo, nome, centavos)
    private fun importar(vararg linhas: LinhaExtrato, em: Long = agora) {
        val p = PlanoExtrato.montar(Extrato(linhas.toList(), emptyMap(), 0), livro, em)
        livro.importar(p.itens, p.itens.filter { it.marcado }.map { it.gasto.id }.toSet(), em)
    }
    private fun aviso(titulo: String, texto: String, hora: String): Gasto {
        val ms = Horas.paraMs(hora)
        livro.acompanhar(listOf(Aviso(Apoio.id(++n), "com.itau", ms, ms, titulo, texto)), agora + 60_000)
        return livro.gasto(Apoio.id(n))!!
    }
    private fun de(nome: String) = livro.todos.single { it.quem == nome }

    @Test fun `o aviso que o extrato ja trazia nunca volta a contar numa correcao do lugar`() {
        importar(l("2026-12-20", "COMPRA DÉBITO", "PADARIA EXEMPLO", -10000), l("2026-12-10", "COMPRA DÉBITO", "PADARIA EXEMPLO", -3000))
        val repetido = aviso("Compra aprovada", "Compra de R$ 100,00 aprovada no cartão final #a1b2, em PADARIA EXEMPLO.", "2026-12-20T09:00:00-03:00")
        assertEquals(Categorias.IGNORAR, repetido.categoria)
        val menor = livro.todos.single { it.centavos == 3000L }
        val m = livro.corrigir(menor.id, "Restaurante", "", Alcance.PROXIMOS)!!
        assertEquals(1, m.juntos)
        assertEquals(mapOf("Restaurante" to 13000L), livro.totais(0))
        assertEquals(Categorias.IGNORAR, livro.gasto(repetido.id)!!.categoria)
    }

    @Test fun `so a fatura que e claramente do Itau vira passagem sozinha`() {
        fun categoria(tipo: String, nome: String = "") = PlanoExtrato.montar(Extrato(listOf(l("2026-12-10", tipo, nome, -100)), emptyMap(), 0), livro, agora).itens.single().gasto.categoria
        for ((t, d) in listOf(
            "PAGAMENTO FATURA CARTAO" to "", "PAGTO CARTAO CREDITO" to "", "FATURA PAGA ITAUCARD" to "", "ITAUCARD" to "VISA PLATINUM", "PAG FATURA CARTAO DE CREDITO" to "ITAU",
            "DEB AUT FATURA CARTAO" to "ITAUCARD 1234", "PAGAMENTO CARTAO" to "CARTAO DE CREDITO",
        )) assertEquals(Categorias.E_MEU, categoria(t, d), "$t $d")
        for ((t, d) in listOf(
            "PAGTO CARTAO LOJA" to "", "PAGTO CARTAO" to "LOJA EXEMPLO", "PAGAMENTO FATURA CARTAO" to "OUTRO BANCO", "FATURA CARTAO CREDITO LOJA EXEMPLO" to "", "PAGTO CARTAO CREDITO" to "BANCO EXEMPLO",
        )) assertEquals("", categoria(t, d), "$t $d")
    }

    @Test fun `estorno do extrato so segue compra de mesmo nome, e quando ha uma so`() {
        importar(
            l("2026-12-10", "COMPRA DÉBITO", "MERCADO", -5000), l("2026-12-12", "ESTORNO DE COMPRA DÉBITO", "MERCADO LIVRE", 5000), l("2026-12-13", "ESTORNO DE COMPRA DÉBITO", "", 5000),
            l("2026-12-10", "COMPRA DÉBITO", "FARMACIA", -700), l("2026-12-11", "COMPRA DÉBITO", "FARMACIA", -700), l("2026-12-12", "ESTORNO DE COMPRA DÉBITO", "FARMACIA", 700),
            l("2026-12-10", "COMPRA DÉBITO", "Loja Exemplo", -900), l("2026-12-12", "ESTORNO DE COMPRA DÉBITO", "LOJA EXEMPLO", 900),
        )
        val estornos = livro.todos.filter { it.especie == Especie.ESTORNO }
        assertEquals(listOf("LOJA EXEMPLO"), estornos.filter { it.segue.isNotEmpty() }.map { it.quem })
        assertEquals(3, livro.pendentes.count { it.especie == Especie.ESTORNO })
    }

    // ---------- o que já tinha entrado pela 0.14.0 ----------

    /** O caderno como a 0.14.0 o deixava: sem a linha das regras, com a passagem e o estorno que ela punha. */
    private fun cadernoAntigo() {
        importar(
            l("2026-12-10", "PAGTO CARTAO LOJA", "", -20000), l("2026-12-11", "PAGAMENTO FATURA CARTAO", "", -90000), l("2026-12-11", "RESGATE", "COFRINHOS", 5000),
            l("2026-12-10", "COMPRA DÉBITO", "MERCADO", -5000), l("2026-12-12", "ESTORNO DE COMPRA DÉBITO", "MERCADO LIVRE", 5000),
            l("2026-12-10", "COMPRA DÉBITO", "LOJA EXEMPLO", -900), l("2026-12-12", "ESTORNO DE COMPRA DÉBITO", "LOJA EXEMPLO", 900),
        )
        val mercado = de("MERCADO")
        livro.escolher(mercado.id, "Mercado")
        val b64 = { s: String -> java.util.Base64.getEncoder().encodeToString(s.toByteArray()) }
        fun trocar(id: String, categoria: String, segue: String) = { linha: String ->
            if (!linha.startsWith("gasto\t$id")) linha else linha.split('\t').toMutableList().also { it[10] = b64(categoria); it[12] = "APP"; it[13] = "true"; it[14] = segue; it[17] = "0" }.joinToString("\t")
        }
        val loja = trocar(de("PAGTO CARTAO LOJA").id, Categorias.E_MEU, "")
        val volta = trocar(de("MERCADO LIVRE").id, "Mercado", mercado.id)
        livro = LivroCategorias.deTexto(livro.paraTexto().lines().filterNot { it.startsWith("regras") }.joinToString("\n") { volta(loja(it)) })
        assertEquals(Categorias.E_MEU to "Mercado", de("PAGTO CARTAO LOJA").categoria to de("MERCADO LIVRE").categoria)
    }

    @Test fun `uma vez so, o que as regras novas nao aceitam volta para os cards`() {
        cadernoAntigo()
        assertEquals(2, livro.reverRegras())
        assertEquals(setOf("PAGTO CARTAO LOJA", "MERCADO LIVRE", "LOJA EXEMPLO"), livro.pendentes.map { it.quem }.toSet())
        assertEquals(setOf(de("PAGTO CARTAO LOJA").id, de("MERCADO LIVRE").id), livro.paraEnviar(50).map { it.id }.toSet() - livro.todos.filter { it.quem in setOf("MERCADO", "LOJA EXEMPLO") }.map { it.id }.toSet())
        assertEquals(Categorias.E_MEU, de("PAGAMENTO FATURA CARTAO").categoria)
        assertEquals("Mercado", de("MERCADO").categoria)
        // Ele diz que é dele mesmo: não volta de novo, nem depois de fechar o app.
        livro.escolher(de("PAGTO CARTAO LOJA").id, Categorias.E_MEU)
        livro = LivroCategorias.deTexto(livro.paraTexto())
        assertEquals(0, livro.reverRegras())
        assertEquals(Categorias.E_MEU, de("PAGTO CARTAO LOJA").categoria)
    }

    @Test fun `rever as regras nao mexe no que ele escolheu, nem no estorno que veio por aviso`() {
        cadernoAntigo()
        livro.corrigir(de("PAGTO CARTAO LOJA").id, Categorias.E_MEU, "", Alcance.SO_ESTE)
        livro.corrigir(de("MERCADO LIVRE").id, "Mercado", "", Alcance.SO_ESTE)
        aviso("Compra aprovada", "Compra de R$ 77,00 aprovada no cartão final #a1b2, em LOJA A.", "2026-12-24T08:00:00-03:00")
        val e = aviso("Estorno", "Estorno de R$ 77,00 no cartão final #a1b2, em LOJA B.", "2026-12-24T09:00:00-03:00")
        assertTrue(e.segue.isNotEmpty())
        assertEquals(0, livro.reverRegras())
        assertEquals(e.segue, livro.gasto(e.id)!!.segue)
    }

    @Test fun `caderno novo ja nasce com as regras vistas`() {
        assertEquals(0, livro.reverRegras())
        importar(l("2026-12-10", "RESGATE", "COFRINHOS", 5000))
        assertEquals(0, livro.reverRegras())
        assertFalse(livro.todos.any { it.categoria.isEmpty() })
    }
}
