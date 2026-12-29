package app.itauavisos.core

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** "Onde foi" com as categorias dele: o nome no lugar do código, a que saiu somada no destino, e a nova fora da comparação. Tudo inventado. */
class PainelPropriasTest {
    private val exemplo = File("../exemplos/resposta-consulta.json").readText().trim()
    private val geradoEm = Horas.paraMs("2027-01-10T15:00:00-03:00")
    private val livro = LivroCategorias()
    private fun cria(nome: String, quando: String = "2027-03-08T10:00"): String = assertNotNull(livro.criarPropria(nome, Horas.paraMs("$quando:00-03:00")), "não criou $nome")
    private fun reaberto() = LivroCategorias.deTexto(livro.paraTexto())

    private fun cat(nome: String, hoje: Long, antes: Long, mes: Long = hoje, mesPassado: Long = antes) = GastoCategoria(nome, listOf(mes, mesPassado), hoje, antes)
    /** O exemplo do script, com estas categorias no lugar das dele. */
    private fun gastos(vararg c: GastoCategoria) = (ContratoConsulta.lerResposta(exemplo) as ContratoConsulta.Resposta.Ok).gastos.copy(porCategoria = c.toList())
    /** Como a tela pede. O mês anterior começa em [inicioDoMesAnterior]. */
    private fun painel(g: Gastos, inicioDoMesAnterior: String = "2027-03-01") =
        ConstrutorPainel.montar(g, geradoEm, nomeDa = livro::nomeDa, foraDaComparacao = livro.foraDaComparacao(inicioDoMesAnterior), destinoDe = livro::destinoDe)
    private fun PainelGastos.linha(chave: String) = assertNotNull(categorias.firstOrNull { it.chave == chave }, "sem a linha $chave em ${categorias.map { it.chave }}")

    // ---------- o nome e a chave ----------

    @Test fun `a linha mostra o nome e guarda o codigo`() {
        val dela = cria("Meu hobby")
        val semNome = "cat-zzzzzz"
        val p = painel(gastos(cat(dela, 30000, 0), cat("Mercado", 20000, 0), cat(semNome, 10000, 0)))
        assertEquals(listOf("Meu hobby" to dela, "Mercado" to "Mercado", "Sua categoria" to semNome, "Sem categoria" to "Sem categoria"), p.categorias.map { it.nome to it.chave })
    }

    @Test fun `sem dizer nada do caderno, a chave e o proprio nome`() {
        val p = ConstrutorPainel.montar(gastos(cat("Mercado", 20000, 10000)), geradoEm)
        assertEquals(listOf("Mercado", "Sem categoria"), p.categorias.map { it.chave })
        assertEquals(p.categorias.map { it.nome }, p.categorias.map { it.chave })
    }

    @Test fun `a frase do que mais subiu usa o nome`() {
        val dela = cria("Meu hobby", "2026-06-01T10:00")
        assertEquals("Meu hobby foi o que mais subiu: R$ 50,00 a mais que em dezembro.", painel(gastos(cat(dela, 8000, 3000))).fraseCategorias)
    }

    // ---------- fora da comparação ----------

    @Test fun `criada em 8 de marco, fica de fora em marco e abril, e volta em maio`() {
        val dela = cria("Meu hobby")
        cria("Pets", "2027-01-20T10:00")
        assertEquals(setOf(dela, "Outros"), livro.foraDaComparacao("2027-02-01"), "em março")
        assertEquals(setOf(dela, "Outros"), livro.foraDaComparacao("2027-03-01"), "em abril")
        assertEquals(emptySet(), livro.foraDaComparacao("2027-04-01"), "em maio, contra abril completo")
        assertEquals(setOf(dela, "Outros"), reaberto().foraDaComparacao("2027-03-01"))
        assertEquals(emptySet(), LivroCategorias().foraDaComparacao("2027-03-01"), "sem nenhuma dele, Outros se compara como hoje")
    }

    @Test fun `a criada no primeiro dia do mes anterior ja se compara, pelo dia do Brasil`() {
        cria("Meu hobby", "2027-03-01T23:30")
        assertEquals(emptySet(), livro.foraDaComparacao("2027-03-01"))
        val pets = cria("Pets", "2027-03-02T00:10")
        assertEquals(setOf(pets, "Outros"), livro.foraDaComparacao("2027-03-01"))
    }

    @Test fun `a que so veio do script e a que ja saiu nao tiram Outros da comparacao`() {
        assertTrue(livro.darNomeA("cat-zzzzzz", "Pets"))
        assertTrue(livro.tirarPropria(cria("Meu hobby"), "Casa"))
        assertEquals(emptySet(), livro.foraDaComparacao("2027-03-01"))
    }

    @Test fun `a de fora e Outros ficam sem traco e sem o valor falado, e as outras continuam`() {
        val dela = cria("Meu hobby")
        val g = gastos(cat(dela, 8000, 1000), cat("Outros", 5000, 20000), cat("Mercado", 4000, 3000))
        val p = painel(g)
        for (c in listOf(dela, "Outros")) assertEquals(null to null, p.linha(c).let { it.marca to it.antes }, c)
        assertNotNull(p.linha("Mercado").marca)
        assertEquals("R$ 30,00 em dezembro até o mesmo dia", p.linha("Mercado").antes)
        assertEquals("Dezembro até o mesmo dia", p.legendaMarca)
        val volta = painel(g, "2027-04-01")
        assertTrue(listOf(dela, "Outros").all { volta.linha(it).marca != null }, "em maio o traço volta")
        assertNull(painel(gastos(cat(dela, 8000, 1000), cat("Outros", 5000, 20000))).legendaMarca, "sem traço nenhum, não há o que explicar")
    }

    @Test fun `criada neste mes, com os antigos ainda em Outros, nao diz que foi o que mais subiu`() {
        val dela = cria("Meu hobby")
        val g = gastos(cat(dela, 8000, 0), cat("Outros", 9000, 2000), cat("Mercado", 4000, 3000))
        assertEquals("Meu hobby foi o que mais subiu: R$ 80,00 a mais que em dezembro.", painel(g, "2027-04-01").fraseCategorias, "o que ela diria")
        assertEquals("Mercado foi o que mais subiu: R$ 10,00 a mais que em dezembro.", painel(g).fraseCategorias)
        assertNull(painel(gastos(cat(dela, 8000, 0), cat("Outros", 9000, 2000), cat("Mercado", 3000, 3000))).fraseCategorias, "das que se comparam, nenhuma subiu")
    }

    @Test fun `valores e total sao iguais com e sem a exclusao`() {
        val dela = cria("Meu hobby")
        val g = gastos(cat(dela, 8000, 1000), cat("Outros", 5000, 20000), cat("Mercado", 56000, 3000))
        val (com, sem) = painel(g) to painel(g, "2027-04-01")
        assertTrue(com.categorias != sem.categorias)
        assertEquals(sem.categorias.map { it.chave to it.valor }, com.categorias.map { it.chave to it.valor })
        assertEquals(75500, com.categorias.sumOf { it.valor }, "com o sem categoria, o mesmo que o Gastei")
        assertEquals(listOf(sem.gastei, sem.frase, sem.recebi, sem.contraRecebi, sem.meses, sem.ritmo), listOf(com.gastei, com.frase, com.recebi, com.contraRecebi, com.meses, com.ritmo))
    }

    @Test fun `a de fora que so tinha gasto no mes passado sai da lista, porque so o traco a mostrava`() {
        cria("Meu hobby")
        val g = gastos(cat("Outros", 0, 20000), cat("Mercado", 4000, 3000))
        assertEquals(listOf("Mercado", "Sem categoria"), painel(g).categorias.map { it.chave })
        assertEquals(0, painel(g, "2027-04-01").linha("Outros").valor)
    }

    // ---------- a que ele juntou ou apagou ----------

    @Test fun `o caderno diz para onde foi a que saiu`() {
        val (a, b, c) = Triple(cria("Meu hobby"), cria("Pets"), cria("Viagens"))
        assertEquals(a, livro.destinoDe(a))
        assertTrue(livro.tirarPropria(a, b))
        assertEquals(b, livro.destinoDe(a))
        assertTrue(livro.tirarPropria(b, c))
        for (l in listOf(livro, reaberto())) {
            assertEquals(listOf(c, c, c), listOf(a, b, c).map { l.destinoDe(it) }, "em cadeia")
            assertEquals(listOf("Mercado", "Outros", "Outras categorias", "cat-zzzzzz", ""), listOf("Mercado", "Outros", "Outras categorias", "cat-zzzzzz", "").map { l.destinoDe(it) })
        }
    }

    @Test fun `a apagada some e o destino soma este mes, o passado e o mesmo ponto`() {
        val dela = cria("Meu hobby", "2026-06-01T10:00")
        val g = gastos(cat("Casa", 10000, 4000, mes = 11000, mesPassado = 9000), cat(dela, 8000, 3000, mes = 8500, mesPassado = 7000), cat("Mercado", 12000, 10000))
        val antes = painel(g)
        assertTrue(livro.tirarPropria(dela, "Casa"))
        val p = painel(g)
        assertEquals(listOf("Casa", "Mercado"), p.categorias.filter { !it.semCategoria }.map { it.chave })
        assertEquals(18000, p.linha("Casa").valor)
        assertEquals("R$ 70,00 em dezembro até o mesmo dia", p.linha("Casa").antes)
        assertEquals("Casa foi o que mais subiu: R$ 110,00 a mais que em dezembro.", p.fraseCategorias)
        assertEquals(antes.categorias.sumOf { it.valor }, p.categorias.sumOf { it.valor })
        assertEquals(antes.gastei to antes.meses, p.gastei to p.meses)
    }

    @Test fun `a apagada que so tinha valor no mes passado some, e o traco vai para o destino`() {
        val dela = cria("Meu hobby", "2026-06-01T10:00")
        assertTrue(livro.tirarPropria(dela, "Casa"))
        val p = painel(gastos(cat("Mercado", 12000, 10000), cat(dela, 0, 3000)))
        assertEquals(listOf("Mercado", "Casa"), p.categorias.filter { !it.semCategoria }.map { it.chave }, "o destino aparece mesmo sem linha dele no script")
        assertEquals("R$ 30,00 em dezembro até o mesmo dia", p.linha("Casa").antes)
    }

    @Test fun `duas que sairam para a mesma viram uma linha, tambem com o script antigo`() {
        val (a, b, c) = Triple(cria("Meu hobby"), cria("Pets"), cria("Viagens"))
        assertTrue(livro.tirarPropria(a, c) && livro.tirarPropria(b, c))
        val antigo = gastos(GastoCategoria(a, listOf(100, 10)), GastoCategoria("Mercado", listOf(150, 0)), GastoCategoria(b, listOf(200, 20)), GastoCategoria(c, listOf(300, 30)))
            .copy(gasteiAteHoje = null, dias = emptyList())
        assertEquals(listOf("Viagens" to 600L, "Mercado" to 150L), painel(antigo).categorias.filter { !it.semCategoria }.map { it.nome to it.valor })
    }

    @Test fun `apagada para Outros, com outra nova, Outros soma e continua de fora`() {
        val pets = cria("Pets")
        val dela = cria("Meu hobby")
        assertTrue(livro.tirarPropria(dela, "Outros"))
        val p = painel(gastos(cat("Outros", 5000, 1000), cat(dela, 8000, 0), cat(pets, 2000, 0)))
        assertEquals(13000, p.linha("Outros").valor)
        assertNull(p.linha("Outros").marca)
        assertNull(p.fraseCategorias)
    }

    @Test fun `sem nenhuma apagada nada muda`() {
        val dela = cria("Meu hobby")
        val g = gastos(cat(dela, 8000, 1000), cat("Outros", 5000, 20000), cat("Mercado", 4000, 3000))
        val fora = livro.foraDaComparacao("2027-03-01")
        assertEquals(ConstrutorPainel.montar(g, geradoEm, nomeDa = livro::nomeDa, foraDaComparacao = fora), painel(g))
        assertEquals(ConstrutorPainel.montar(gastos(cat("Outros", 5000, 20000)), geradoEm), painel(gastos(cat("Outros", 5000, 20000)), "2027-04-01"))
    }
}
