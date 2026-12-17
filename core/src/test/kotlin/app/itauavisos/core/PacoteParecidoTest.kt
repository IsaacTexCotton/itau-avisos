package app.itauavisos.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Plano de correções (item 5): o app do banco pode ter outro nome de pacote. O app avisa, e só depois do toque do
 * Isaac passa a ler o pacote parecido. Nomes inventados.
 */
class PacoteParecidoTest {
    private val agora = Apoio.HORA
    private val parecido = "com.itau.teste"

    private fun aparelho() = Aparelho(
        versaoApp = "0.4.5", versaoSistema = "OS1", android = 34, modelo = "Redmi Note 13",
        acessoNotificacoes = true, leituraConectada = true, bateriaLiberada = true, permissaoNotificacoes = true,
        naoPausar = true, iconeFixo = true, envioConfigurado = true,
    )

    private fun lida(pacote: String) = NotificacaoLida(
        "k", pacote, false, agora, agora + 1000, "Compra aprovada", "Texto de teste", null,
    )

    // --- Filtro e montador: nada é lido sem a confirmação ---

    @Test fun `sem a confirmacao o pacote parecido nao vira aviso`() {
        val r = MontadorDeAviso().avaliar(lida(parecido))
        assertEquals(MontadorDeAviso.Resultado.IGNORADO, r.motivo)
        assertNull(r.aviso)
    }

    @Test fun `com a confirmacao o pacote parecido vira aviso`() {
        val montador = MontadorDeAviso(FiltroItau(setOf(FiltroItau.PACOTE_ITAU, parecido)))
        val r = montador.avaliar(lida(parecido))
        assertEquals(MontadorDeAviso.Resultado.AVISO, r.motivo)
        assertEquals(parecido, r.aviso?.origem)
    }

    @Test fun `confirmar um pacote nao libera os outros`() {
        val montador = MontadorDeAviso(FiltroItau(setOf(FiltroItau.PACOTE_ITAU, parecido)))
        assertEquals(MontadorDeAviso.Resultado.IGNORADO, montador.avaliar(lida("com.itau.empresas")).motivo)
        assertEquals(MontadorDeAviso.Resultado.IGNORADO, montador.avaliar(lida("com.whatsapp")).motivo)
    }

    // --- Registro: só se confirma o que o app já viu ---

    @Test fun `so confirma um pacote que o app ja viu`() {
        val r = RegistroAvisos()
        assertFalse(r.confirmarPacote(parecido))
        assertTrue(r.pacotesConfirmados.isEmpty())
        assertTrue(r.anotarPacoteParecido(parecido))
        assertFalse(r.anotarPacoteParecido(parecido)) // já conhecido
        assertEquals(setOf(parecido), r.pacotesParecidosPendentes)
        assertTrue(r.confirmarPacote(parecido))
        assertFalse(r.confirmarPacote(parecido))
        assertEquals(setOf(parecido), r.pacotesConfirmados)
        assertTrue(r.pacotesParecidosPendentes.isEmpty())
    }

    @Test fun `a confirmacao sobrevive a gravar e ler o arquivo`() {
        val r = RegistroAvisos()
        r.anotarPacoteParecido(parecido)
        r.anotarPacoteParecido("com.itau.outro")
        r.confirmarPacote(parecido)
        val lido = RegistroAvisos.deTexto(r.paraTexto())
        assertEquals(setOf(parecido), lido.pacotesConfirmados)
        assertEquals(setOf("com.itau.outro"), lido.pacotesParecidosPendentes)
        assertEquals(r.paraTexto(), lido.paraTexto())
    }

    @Test fun `arquivo antigo sem confirmacao carrega sem confirmados`() {
        val r = RegistroAvisos()
        r.anotarPacoteParecido(parecido)
        val antigo = r.paraTexto().lines().filterNot { it.startsWith("confirmado\t") }.joinToString("\n")
        assertTrue(RegistroAvisos.deTexto(antigo).pacotesConfirmados.isEmpty())
    }

    // --- Diagnóstico ---

    private fun saudavel(): RegistroAvisos = RegistroAvisos().apply {
        anotarConexao(agora - 5 * 3_600_000L)
        anotarVigia(agora - 900_000L, conectado = true)
        iniciarAutoteste(agora - 2 * 3_600_000L)
        anotarAutotesteVisto(agora - 2 * 3_600_000L, agora - 2 * 3_600_000L + 1_000)
        anotarContato(agora - 3_600_000L, "0.5.1")
    }

    private fun problemaDoPacote(r: RegistroAvisos) =
        Diagnostico.problemas(r, aparelho(), agora).filter { it.contains("outro nome") }

    @Test fun `parecido e nenhum aviso do esperado vira problema em destaque`() {
        val r = saudavel()
        r.anotarPacoteParecido(parecido)
        val p = problemaDoPacote(r)
        assertEquals(1, p.size)
        assertTrue(p[0].contains(parecido) && p[0].contains("Usar este app como o Itaú"))
    }

    @Test fun `com aviso do esperado ja visto nao e problema`() {
        val r = saudavel()
        r.anotarPacoteParecido(parecido)
        r.anotarFunil(MontadorDeAviso.Resultado.AVISO)
        assertTrue(problemaDoPacote(r).isEmpty())
    }

    @Test fun `depois do toque o problema some e o relatorio mostra o confirmado`() {
        val r = saudavel()
        r.anotarPacoteParecido(parecido)
        r.confirmarPacote(parecido)
        assertTrue(problemaDoPacote(r).isEmpty())
        val rel = Diagnostico.relatorio(r, aparelho(), agora)
        assertTrue(rel.lines().contains("outros_apps_itau_confirmados: $parecido"))
    }
}
