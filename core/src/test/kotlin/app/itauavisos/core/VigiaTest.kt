package app.itauavisos.core

import app.itauavisos.core.Vigia.Acao
import kotlin.test.Test
import kotlin.test.assertEquals

class VigiaTest {
    private val t = Apoio.HORA

    @Test fun `leitura conectada nao faz nada`() =
        assertEquals(Acao.NADA, Vigia.decidir(acessoLigado = true, conectado = true, faltasAntes = 3))

    @Test fun `primeira falta pede a reconexao`() =
        assertEquals(Acao.PEDIR_RELIGAR, Vigia.decidir(acessoLigado = true, conectado = false, faltasAntes = 0))

    @Test fun `falta repetida forca a reconexao`() =
        assertEquals(Acao.FORCAR_RELIGAR, Vigia.decidir(acessoLigado = true, conectado = false, faltasAntes = 1))

    @Test fun `com o acesso desligado so avisa, porque so o Isaac liga`() =
        assertEquals(Acao.ACESSO_DESLIGADO, Vigia.decidir(acessoLigado = false, conectado = false, faltasAntes = 5))

    @Test fun `o registro conta as faltas seguidas e zera quando volta`() {
        val r = RegistroAvisos()
        assertEquals(0, r.anotarVigia(t, conectado = false))
        assertEquals(1, r.anotarVigia(t + 1, conectado = false))
        assertEquals(2, r.anotarVigia(t + 2, conectado = true))
        assertEquals(0, r.vigia.faltasSeguidas)
        assertEquals(t + 2, r.vigia.ultimaMs)
    }

    @Test fun `a situacao do vigia sobrevive ao reinicio`() {
        val r = RegistroAvisos()
        r.anotarVigia(t, conectado = false)
        r.anotarReligamento(t + 1)
        r.anotarQueda(t + 2)
        r.anotarIconeRecusado(t + 3)
        val lido = RegistroAvisos.deTexto(r.paraTexto())
        assertEquals(SituacaoVigia(ultimaMs = t, faltasSeguidas = 1, religamentos = 1, ultimoReligamentoMs = t + 1,
            ultimaQuedaMs = t + 2, iconeRecusadoMs = t + 3), lido.vigia)
    }

    @Test fun `linha do vigia estragada nao derruba o arquivo`() {
        val r = RegistroAvisos().apply { guardar(Apoio.aviso(1)) }
        val texto = r.paraTexto().replace(Regex("(?m)^vigia\t.*$"), "vigia\tx")
        val lido = RegistroAvisos.deTexto(texto)
        assertEquals(SituacaoVigia(), lido.vigia)
        assertEquals(1, lido.totalPendentes)
    }
}
