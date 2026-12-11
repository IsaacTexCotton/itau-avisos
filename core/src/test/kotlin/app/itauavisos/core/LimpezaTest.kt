package app.itauavisos.core

import app.itauavisos.core.Apoio.aviso
import app.itauavisos.core.Apoio.id
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Limpeza de 30 dias (decisão do Isaac em 11/12/2026): o histórico fica no Gmail, não no celular. */
class LimpezaTest {
    private val dia = 86_400_000L
    private val t0 = Apoio.HORA

    private fun comEntregues(vararg n: Int) = RegistroAvisos().apply {
        n.forEach { guardar(aviso(it)); marcarEntregue(id(it), "g$it", t0) }
    }

    @Test fun `entregue ha 30 dias sai do celular e com 29 dias fica`() {
        val r = comEntregues(1, 2)
        assertEquals(0, r.limpar(t0 + 29 * dia))
        assertEquals(2, r.totalEntregues)
        assertEquals(2, r.limpar(t0 + 30 * dia))
        assertEquals(0, r.itensFila.size)
    }

    @Test fun `pendente nunca e apagado, por mais antigo que seja`() {
        val r = RegistroAvisos().apply { guardar(aviso(1)) }
        assertEquals(0, r.limpar(t0 + 400 * dia))
        assertEquals(1, r.totalPendentes)
    }

    @Test fun `aviso apagado ainda na barra nao volta para a fila nem gasta sequencia`() {
        val r = comEntregues(1)
        r.limpar(t0 + 31 * dia)
        assertFalse(r.guardar(aviso(1))) // releitura da barra ao religar o app
        assertEquals(0, r.totalPendentes)
        assertEquals(2L, r.proximaSequencia)
        assertTrue(r.guardar(aviso(2)))
        assertEquals(2L, r.itensFila.single().sequencia)
    }

    @Test fun `a lembranca dos apagados sobrevive ao reinicio e guarda so o comeco do id`() {
        val r = comEntregues(1)
        r.limpar(t0 + 31 * dia)
        val texto = r.paraTexto()
        assertFalse(aviso(1).texto.lines().first() in texto)
        assertFalse(id(1) in texto)
        assertTrue(id(1).take(32) in texto)
        val lido = RegistroAvisos.deTexto(texto)
        assertFalse(lido.guardar(aviso(1)))
        assertEquals(1, lido.totalApagados)
    }

    @Test fun `apagado ha mais de um ano e esquecido`() {
        val r = comEntregues(1)
        r.limpar(t0 + 31 * dia)
        r.limpar(t0 + 31 * dia + 364 * dia)
        assertTrue(r.foiApagado(id(1)))
        r.limpar(t0 + 31 * dia + 365 * dia)
        assertFalse(r.foiApagado(id(1)))
    }

    @Test fun `o limite de 1000 tambem guarda a lembranca`() {
        val r = RegistroAvisos(limite = 2)
        (1..3).forEach { r.guardar(aviso(it)); r.marcarEntregue(id(it), "g$it", t0) }
        assertTrue(r.foiApagado(id(1)))
        assertFalse(r.guardar(aviso(1)))
    }

    @Test fun `todo envio limpa, inclusive o sinal de vida`() {
        val g = RegistroNaMemoria()
        g.mudar { r -> r.guardar(aviso(1)); r.marcarEntregue(id(1), "g1", t0) }
        val script = ScriptFalso()
        Entregador(script, "0.3.2", relogio = { t0 + 30 * dia }).enviar(g, Apoio.CHAVE, sinal = true)
        assertEquals(0, g.ler().itensFila.size)
        assertTrue(g.ler().foiApagado(id(1)))
    }
}
