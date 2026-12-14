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

    private fun linhas(): List<List<String>> {
        val arq = listOf(File("../exemplos/mascara.tsv"), File("exemplos/mascara.tsv")).first { it.exists() }
        return arq.readLines(Charsets.UTF_8)
            .filter { it.isNotBlank() && !it.startsWith("#") }
            .map { it.split('\t') }
    }

    private fun exemplos(): List<Pair<String, String>> = linhas().map { it[0] to it[1] }

    /** Segredo fixo, só de teste: o do app de verdade é aleatório e fica no Android Keystore. */
    private val apelidoDeTeste = Apelido.comSegredo("segredo-so-de-teste".toByteArray())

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

    @Test fun `exemplos com apelido do cartao (terceira coluna)`() {
        val comApelido = linhas().filter { it.size >= 3 }
        assertTrue(comApelido.size >= 5)
        for (c in comApelido) {
            assertEquals(c[2], MascaraCartao.mascarar(c[0], apelidoDeTeste), "entrada: ${c[0]}")
            // Sem segredo (ou sem Keystore), o final continua virando ****.
            assertEquals(c[1], MascaraCartao.mascarar(c[0]), "entrada: ${c[0]}")
            // Mascarar de novo não muda nada e o apelido não conta como dado sensível.
            assertEquals(c[2], MascaraCartao.mascarar(c[2], apelidoDeTeste))
            assertFalse(MascaraCartao.temDadoSensivel(c[2]))
        }
    }

    @Test fun `apelido e igual para o mesmo final, diferente entre finais, e so 4 caracteres hexadecimais`() {
        val a = apelidoDeTeste.de("7333")
        assertEquals(a, apelidoDeTeste.de("7333"))
        assertTrue(Regex("^#[0-9a-f]{4}$").matches(a!!))
        assertTrue(a != apelidoDeTeste.de("7334"))
        // Outro segredo, outro apelido: sem o segredo não dá para voltar ao final.
        assertTrue(a != Apelido.comSegredo("outro-segredo-de-teste".toByteArray()).de("7333"))
        // Apelido todo de dígitos ("#6003") não é confundido com um final de cartão.
        assertEquals("cartão #6003", MascaraCartao.mascarar("cartão #6003", apelidoDeTeste))
    }

    @Test fun `se o apelido falhar ou nao existir, vira asteriscos`() {
        val quebrado = ApelidoDoFinal { throw IllegalStateException("sem keystore") }
        assertEquals("final ****", MascaraCartao.mascarar("final $quatro", quebrado))
        assertEquals("final ****", MascaraCartao.mascarar("final $quatro", ApelidoDoFinal { null }))
        assertEquals("final ****", MascaraCartao.mascarar("final $quatro", null))
    }

    @Test fun `valores em reais nao mudam com o apelido`() {
        val r = MascaraCartao.mascararConferindoValores("Compra de R$ 45,90 no cartão final $quatro", apelidoDeTeste)
        assertEquals("Compra de R$ 45,90 no cartão final #907e", r.texto)
        assertFalse(r.valorAlterado)
    }
}
