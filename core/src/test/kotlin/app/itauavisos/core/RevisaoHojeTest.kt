package app.itauavisos.core

import app.itauavisos.core.Apoio.aviso
import app.itauavisos.core.Apoio.id
import app.itauavisos.core.Vigia.Acao
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Achados da revisão de 11/12/2026 (0.3.2 e 0.3.3), cada um provado antes da correção. */
class RevisaoHojeTest {
    private val dia = 86_400_000L
    private val min = 60_000L
    private val t0 = Apoio.HORA

    private fun decidir(r: RegistroAvisos, agora: Long, conectado: Boolean, acesso: Boolean = true): Acao =
        Vigia.decidir(acesso, conectado, r.anotarVigia(agora, conectado, acesso))

    // Achado 1: a leitura reconecta entre duas conferências (o Android encerrou e recriou o app), mas o
    // vigia roda num processo novo, ainda sem a conexão, e forçava o religamento, que derruba a leitura.
    @Test fun `conexao entre duas conferencias nao conta como falta seguida`() {
        val r = RegistroAvisos()
        assertEquals(Acao.PEDIR_RELIGAR, decidir(r, t0, conectado = false))
        r.anotarConexao(t0 + 5 * min)
        assertEquals(Acao.PEDIR_RELIGAR, decidir(r, t0 + 15 * min, conectado = false))
        // Sem conexão nenhuma desde a última conferência, aí sim força.
        assertEquals(Acao.FORCAR_RELIGAR, decidir(r, t0 + 30 * min, conectado = false))
    }

    // Achado 2: com o acesso desligado as faltas se acumulavam; quando o Isaac religava o acesso, a primeira
    // conferência já forçava, em vez de só pedir.
    @Test fun `acesso desligado nao acumula faltas`() {
        val r = RegistroAvisos()
        decidir(r, t0, conectado = false, acesso = false)
        decidir(r, t0 + 15 * min, conectado = false, acesso = false)
        assertEquals(0, r.vigia.faltasSeguidas)
        assertEquals(Acao.PEDIR_RELIGAR, decidir(r, t0 + 30 * min, conectado = false))
    }

    // Achado 3: um aviso que continua na barra por mais de um ano depois de apagado voltava para a fila,
    // porque a lembrança vencia mesmo com ele ainda à vista.
    @Test fun `aviso ainda na barra renova a lembranca`() {
        val r = RegistroAvisos().apply { guardar(aviso(1)); marcarEntregue(id(1), "g1", t0) }
        r.limpar(t0 + 31 * dia)
        r.limpar(t0 + 300 * dia)
        assertFalse(r.guardar(aviso(1).copy(horaChegadaMs = t0 + 300 * dia))) // relido na barra
        r.limpar(t0 + 31 * dia + 400 * dia)
        assertTrue(r.foiApagado(id(1)))
        assertFalse(r.guardar(aviso(1).copy(horaChegadaMs = t0 + 431 * dia)))
    }
}
