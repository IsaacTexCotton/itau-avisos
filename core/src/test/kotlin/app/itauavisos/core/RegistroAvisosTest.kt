package app.itauavisos.core

import app.itauavisos.core.Apoio.aviso
import app.itauavisos.core.Apoio.id
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RegistroAvisosTest {

    @Test fun `mesmo aviso nao entra duas vezes nem ganha outra sequencia`() {
        val r = RegistroAvisos()
        assertTrue(r.guardar(aviso(1)))
        assertFalse(r.guardar(aviso(1)))
        assertTrue(r.guardar(aviso(2)))
        assertEquals(listOf(1L, 2L), r.itensFila.map { it.sequencia })
        assertEquals(3L, r.proximaSequencia)
    }

    @Test fun `pendentes saem pela ordem da sequencia`() {
        val r = RegistroAvisos()
        listOf(5, 1, 3).forEach { r.guardar(aviso(it)) }
        assertEquals(listOf(id(5), id(1)), r.pendentes(2).map { it.aviso.id })
    }

    @Test fun `limite apaga so os entregues mais antigos e nunca um pendente`() {
        val r = RegistroAvisos(limite = 3)
        (1..5).forEach { r.guardar(aviso(it)) }
        assertEquals(5, r.totalPendentes) // nada some enquanto não foi entregue
        r.marcarEntregue(id(1), "g1", 1)
        r.marcarEntregue(id(2), "g2", 2)
        r.marcarEntregue(id(3), "g3", 3)
        assertEquals(listOf(id(4), id(5)), r.pendentes(10).map { it.aviso.id })
        assertEquals(3, r.itensFila.size)
        assertEquals(listOf(3L, 4L, 5L), r.itensFila.map { it.sequencia })
    }

    @Test fun `entregue so com numero do Gmail e so uma vez`() {
        val r = RegistroAvisos()
        r.guardar(aviso(1))
        assertFalse(r.marcarEntregue(id(1), " ", 10))
        assertFalse(r.marcarEntregue(id(9), "g", 10))
        assertTrue(r.marcarEntregue(id(1), "g1", 10))
        assertFalse(r.marcarEntregue(id(1), "g2", 11))
        assertEquals("g1", r.item(id(1))?.gmailId)
    }

    @Test fun `gravar e ler devolve o mesmo conteudo`() {
        val r = RegistroAvisos()
        (1..3).forEach { r.guardar(aviso(it)) }
        r.marcarEntregue(id(2), "msg-2", 99)
        r.anotarPacoteParecido("com.itau.empresas")
        r.anotarConexao(123L)
        r.anotarTentativa(456L)
        r.anotarContato(457L, "0.2.0")
        r.anotarErro("ocupado", 458L)
        r.parar("chave_invalida")
        val lido = RegistroAvisos.deTexto(r.paraTexto())
        assertEquals(r.itensFila, lido.itensFila)
        assertEquals(r.paraTexto(), lido.paraTexto())
        assertEquals(setOf("com.itau.empresas"), lido.pacotesParecidos)
        assertEquals(123L, lido.ultimaConexaoMs)
        assertEquals("chave_invalida", lido.parado)
        assertEquals(4L, lido.proximaSequencia)
    }

    @Test fun `sequencia nunca volta mesmo se a linha dela se perder`() {
        val r = RegistroAvisos()
        (1..3).forEach { r.guardar(aviso(it)) }
        val semLinha = r.paraTexto().lines().filterNot { it.startsWith("sequencia\t") }.joinToString("\n")
        assertEquals(4L, RegistroAvisos.deTexto(semLinha).proximaSequencia)
    }

    @Test fun `linha estragada e pulada`() {
        val texto = RegistroAvisos().apply { guardar(aviso(1)) }.paraTexto() +
            "item\tquebrado\n" + "item\t${id(7)}\tx\t1\t2\tx\tx\t0\tPENDENTE\t\t0\n"
        assertEquals(1, RegistroAvisos.deTexto(texto).itensFila.size)
    }

    @Test fun `arquivo da fase 1 vira fila pendente na ordem de chegada`() {
        fun b64(s: String) = java.util.Base64.getEncoder().encodeToString(s.toByteArray())
        val linhas = listOf(2, 1).map { n ->
            val a = aviso(n)
            listOf("aviso", a.id, b64(a.origem), a.horaItauMs, a.horaChegadaMs, b64(a.titulo), b64(a.texto)).joinToString("\t")
        }
        val fase1 = "formato\t1\nconexao\t55\n" + linhas.joinToString("\n")
        val r = RegistroAvisos.deTexto(fase1)
        assertEquals(listOf(id(1) to 1L, id(2) to 2L), r.itensFila.map { it.aviso.id to it.sequencia })
        assertEquals(2, r.totalPendentes)
        assertEquals(55L, r.ultimaConexaoMs)
    }

    @Test fun `aviso com digitos de cartao e recusado`() {
        val quatro = "7" + "3".repeat(3)
        assertFailsWith<IllegalStateException> { RegistroAvisos().guardar(aviso(1, "cartão final $quatro")) }
    }

    @Test fun `codigo de erro guardado e so letras simples`() {
        val r = RegistroAvisos()
        r.anotarErro("rede_Unknown Host: script.google.com/x", 1)
        assertEquals("rede_unknown_host__script_google_com_x", r.ultimoErro)
    }

    @Test fun `ao carregar, entregue que o filtro de seguranca barraria e apagado e pendente fica`() {
        val r = RegistroAvisos()
        r.guardar(aviso(1, "Seu código de verificação é 482913."))
        r.guardar(aviso(2, "Token Itaú: 829104"))
        r.guardar(aviso(3, "Compra de R\$ 45,90 aprovada"))
        r.guardar(aviso(4, "Compra de R\$ 10,00 aprovada"))
        r.marcarEntregue(id(1), "g1", 1)
        r.marcarEntregue(id(3), "g3", 3)
        val volta = RegistroAvisos.deTexto(r.paraTexto())
        // Entregue de segurança sai; entregue comum fica; pendente (mesmo de segurança) nunca é apagado aqui.
        assertEquals(null, volta.item(id(1)))
        assertEquals(Situacao.ENTREGUE, volta.item(id(3))?.situacao)
        assertEquals(Situacao.PENDENTE, volta.item(id(2))?.situacao)
        assertEquals(Situacao.PENDENTE, volta.item(id(4))?.situacao)
        // O ID fica lembrado, para a releitura da barra não trazê-lo de volta, e a sequência não anda para trás.
        assertTrue(volta.foiApagado(id(1)))
        assertEquals(r.proximaSequencia, volta.proximaSequencia)
        assertFalse(volta.guardar(aviso(1, "Seu código de verificação é 482913.")))
    }

    @Test fun `contador valor_alterado soma so aviso novo e sobrevive a recarga`() {
        val r = RegistroAvisos()
        assertTrue(r.guardar(aviso(1), valorAlterado = true))
        assertFalse(r.guardar(aviso(1), valorAlterado = true)) // releitura: não soma de novo
        assertTrue(r.guardar(aviso(2)))
        assertEquals(1, r.valorAlterado)
        assertEquals(1, RegistroAvisos.deTexto(r.paraTexto()).valorAlterado)
    }

    private fun b64(s: String) = java.util.Base64.getEncoder().encodeToString(s.toByteArray(Charsets.UTF_8))

    @Test fun `pendente gravado com texto que a regra nova pega continua pendente e mascarado`() {
        val quatro = "7" + "3".repeat(3)
        val r = RegistroAvisos()
        r.guardar(aviso(1, "Compra de R\$ 45,90 no cartão final XXXX"))
        r.guardar(aviso(2, "Compra de R\$ 10,00 aprovada"))
        r.marcarEntregue(id(2), "g2", 5)
        // Arquivo gravado por uma versão antiga da máscara: o texto do item 1 ficou com os dígitos.
        val antigo = r.paraTexto().replace(b64("Compra de R\$ 45,90 no cartão final XXXX"), b64("Compra de R\$ 45,90 no cartão final $quatro"))
        val volta = RegistroAvisos.deTexto(antigo)
        val item = volta.item(id(1))!!
        assertEquals(Situacao.PENDENTE, item.situacao)
        assertEquals(1L, item.sequencia)
        assertEquals("Compra de R\$ 45,90 no cartão final ****", item.aviso.texto)
        assertEquals(1, volta.remascarados)
        assertEquals(1, volta.totalPendentes)
        assertEquals(Situacao.ENTREGUE, volta.item(id(2))?.situacao)
        assertEquals(r.proximaSequencia, volta.proximaSequencia)
        // Gravado de novo, o contador fica e não soma outra vez.
        val denovo = RegistroAvisos.deTexto(volta.paraTexto())
        assertEquals(1, denovo.remascarados)
        assertFalse(denovo.item(id(1))!!.aviso.texto.contains(quatro))
    }

    @Test fun `titulo tambem e remascarado`() {
        val quatro = "7" + "3".repeat(3)
        val r = RegistroAvisos()
        r.guardar(aviso(1).copy(titulo = "Cartão final XXXX"))
        val volta = RegistroAvisos.deTexto(r.paraTexto().replace(b64("Cartão final XXXX"), b64("Cartão final $quatro")))
        assertEquals("Cartão final ****", volta.item(id(1))!!.aviso.titulo)
        assertEquals(1, volta.remascarados)
    }

    @Test fun `remascarar ao carregar usa o apelido quando ele existe`() {
        val quatro = "7" + "3".repeat(3)
        val apelido = Apelido.comSegredo("segredo-so-de-teste".toByteArray())
        val r = RegistroAvisos()
        r.guardar(aviso(1, "Compra no cartão final XXXX"))
        val antigo = r.paraTexto().replace(b64("Compra no cartão final XXXX"), b64("Compra no cartão final $quatro"))
        assertEquals("Compra no cartão final #907e", RegistroAvisos.deTexto(antigo, apelido = apelido).item(id(1))!!.aviso.texto)
        assertEquals("Compra no cartão final ****", RegistroAvisos.deTexto(antigo).item(id(1))!!.aviso.texto)
    }
}
