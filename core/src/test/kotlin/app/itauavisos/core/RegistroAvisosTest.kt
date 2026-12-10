package app.itauavisos.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RegistroAvisosTest {
    private fun aviso(n: Int, texto: String = "Pix recebido de R$ 10,00\ncom quebra\tde linha") =
        Aviso("%064x".format(n), "com.itau", 1_796_923_925_000L + n, 1_796_923_926_000L + n, "Título com acento", texto)

    @Test fun `mesmo aviso nao entra duas vezes`() {
        val r = RegistroAvisos()
        assertTrue(r.guardar(aviso(1)))
        assertFalse(r.guardar(aviso(1)))
        assertEquals(1, r.lista.size)
    }

    @Test fun `limite apaga os mais antigos`() {
        val r = RegistroAvisos(limite = 3)
        (1..5).forEach { r.guardar(aviso(it)) }
        assertEquals(listOf(5, 4, 3).map { "%064x".format(it) }, r.lista.map { it.id })
    }

    @Test fun `gravar e ler devolve o mesmo conteudo`() {
        val r = RegistroAvisos()
        (1..3).forEach { r.guardar(aviso(it)) }
        r.anotarPacoteParecido("com.itau.empresas")
        r.anotarConexao(123L)
        r.anotarErro()
        val lido = RegistroAvisos.deTexto(r.paraTexto())
        assertEquals(r.lista, lido.lista)
        assertEquals(setOf("com.itau.empresas"), lido.pacotesParecidos)
        assertEquals(123L, lido.ultimaConexaoMs)
        assertEquals(1, lido.erros)
    }

    @Test fun `linha estragada e pulada`() {
        val texto = RegistroAvisos().apply { guardar(aviso(1)) }.paraTexto() + "aviso\tquebrado\n"
        assertEquals(1, RegistroAvisos.deTexto(texto).lista.size)
    }

    @Test fun `pacote parecido so conta uma vez`() {
        val r = RegistroAvisos()
        assertTrue(r.anotarPacoteParecido("com.itau.empresas"))
        assertFalse(r.anotarPacoteParecido("com.itau.empresas"))
    }

    @Test fun `aviso com digitos de cartao e recusado`() {
        val quatro = "7" + "3".repeat(3)
        assertFailsWith<IllegalStateException> { RegistroAvisos().guardar(aviso(1, "cartão final $quatro")) }
    }
}
