package app.itauavisos.core

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

// Números de cartão que passariam no dígito verificador são montados em tempo de execução,
// para que nenhum fique escrito no repositório.
class MascaraCartaoTest {
    private val quatro = "7" + "3".repeat(3)

    private fun exemplos(): List<Pair<String, String>> {
        val arq = listOf(File("../exemplos/mascara.tsv"), File("exemplos/mascara.tsv")).first { it.exists() }
        return arq.readLines(Charsets.UTF_8)
            .filter { it.isNotBlank() && !it.startsWith("#") }
            .map { val c = it.split('\t'); c[0] to c[1] }
    }

    @Test fun `exemplos comuns com o script`() {
        val lista = exemplos()
        assertTrue(lista.size >= 20)
        for ((entrada, esperado) in lista) assertEquals(esperado, MascaraCartao.mascarar(entrada), "entrada: $entrada")
    }

    @Test fun `cartao valido montado em tempo de execucao`() {
        val numero = "4" + "1".repeat(15)
        assertEquals("cartão ****", MascaraCartao.mascarar("cartão $numero"))
        assertEquals("cartão ****", MascaraCartao.mascarar("cartão " + numero.chunked(4).joinToString(" ")))
    }

    @Test fun `mascarar de novo nao muda nada`() {
        for ((entrada, _) in exemplos()) {
            val uma = MascaraCartao.mascarar(entrada)
            assertEquals(uma, MascaraCartao.mascarar(uma))
            assertFalse(MascaraCartao.temDadoSensivel(uma))
        }
    }

    @Test fun `trava detecta o que sobrou`() {
        assertTrue(MascaraCartao.temDadoSensivel("final $quatro"))
        assertFalse(MascaraCartao.temDadoSensivel(MascaraCartao.mascarar("final $quatro")))
    }

    private val valores = Regex("R\\$\\s?\\d[\\d.]*(?:,\\d{1,2})?")

    @Test fun `valores em reais nao mudam em nenhum exemplo`() {
        for ((entrada, _) in exemplos()) {
            val antes = valores.findAll(entrada).map { it.value }.toList()
            val depois = valores.findAll(MascaraCartao.mascarar(entrada)).map { it.value }.toList()
            assertEquals(antes, depois, "entrada: $entrada")
            assertFalse(MascaraCartao.mascararConferindoValores(entrada).valorAlterado, "entrada: $entrada")
        }
    }

    @Test fun `se a mascara mexer num valor, a mascara vale e avisa`() {
        val quatroGrupos = listOf("4000", "0000", "0000", "0001").joinToString(" ")
        val r = MascaraCartao.mascararConferindoValores("Compra de R$ $quatroGrupos em LOJA")
        assertTrue(r.valorAlterado)
        assertEquals("Compra de R$ **** em LOJA", r.texto)
        assertFalse(MascaraCartao.mascararConferindoValores("Compra de R$ 45,90 no cartão final $quatro").valorAlterado)
    }
}
