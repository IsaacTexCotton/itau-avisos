package app.itauavisos.core

import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * A-1: a decisão de uma notificação, sem Android, numa só transação. R-3 (alerta com a fila cheia), R-5 (nenhuma gravação
 * à toa) e o funil. Tudo inventado.
 */
class RecepcaoTest {
    private val agora = Apoio.HORA
    private val parecido = "com.itau.teste"
    private val montador = MontadorDeAviso()
    private val montadorDe: (String) -> MontadorDeAviso = { p ->
        if (p == FiltroItau.PACOTE_ITAU) montador else MontadorDeAviso(FiltroItau(setOf(FiltroItau.PACOTE_ITAU, p)))
    }
    private val formato = FormatoNotificacao.de(null, emptySet(), false, null)

    private fun lida(pacote: String, chave: String = "k", titulo: String? = "Compra aprovada", texto: String? = "Compra de R\$ 5,00 em LOJA DE TESTE") =
        NotificacaoLida(chave, pacote, false, agora, agora + 1000, titulo, texto, null, horaPostagemMs = agora)

    private fun leitura(pacote: String, chave: String = "k", titulo: String? = "Compra aprovada", texto: String? = "Compra de R\$ 5,00 em LOJA DE TESTE") =
        Recepcao.Leitura(lida(pacote, chave, titulo, texto), formato)

    private fun arquivo() = ArquivoRegistro(File(Files.createTempDirectory("recepcao").toFile(), "avisos.txt"))

    // --- O Itaú esperado ---

    @Test fun `aviso novo ao vivo guarda, conta no funil e pede o envio`() {
        val g = RegistroNaMemoria()
        assertEquals(Recepcao.Efeito.PEDIR_ENVIO, Recepcao.receber(g, montador, leitura("com.itau"), agora, aoVivo = true))
        assertEquals(1, g.ler().totalPendentes)
        assertEquals(1, g.ler().itauVistas)
    }

    @Test fun `releitura da barra guarda mas nao conta nem pede o envio`() {
        val g = RegistroNaMemoria()
        assertEquals(Recepcao.Efeito.NADA, Recepcao.receber(g, montador, leitura("com.itau"), agora, aoVivo = false))
        assertEquals(1, g.ler().totalPendentes)
        assertEquals(0, g.ler().itauVistas)
    }

    @Test fun `aviso repetido nao pede o envio de novo`() {
        val g = RegistroNaMemoria()
        Recepcao.receber(g, montador, leitura("com.itau"), agora, aoVivo = true)
        assertEquals(Recepcao.Efeito.NADA, Recepcao.receber(g, montador, leitura("com.itau"), agora, aoVivo = true))
        assertEquals(1, g.ler().totalPendentes)
    }

    @Test fun `sem extras fica contado como sem texto`() {
        val g = RegistroNaMemoria()
        assertEquals(Recepcao.Efeito.NADA, Recepcao.receber(g, montador, Recepcao.Leitura(null, formato), agora, aoVivo = true))
        assertEquals(1, g.ler().itauVistas)
        assertEquals(1, g.ler().itauSemTexto)
    }

    @Test fun `aviso de seguranca nao e gravado e so soma o contador`() {
        val g = RegistroNaMemoria()
        val e = Recepcao.receber(g, montador, leitura("com.itau", titulo = "Itaú", texto = "Seu código de verificação é 482913"), agora, aoVivo = true)
        assertEquals(Recepcao.Efeito.NADA, e)
        assertEquals(0, g.ler().itensFila.size)
        assertEquals(1, g.ler().descartadosSeguranca)
    }

    // --- Pacote parecido ---

    @Test fun `parecido novo e sem sinal do esperado manda avisar, uma vez so`() {
        val g = RegistroNaMemoria()
        var abriu = 0
        val ler = { abriu++; leitura(parecido) }
        assertEquals(Recepcao.Efeito.AVISAR_PACOTE_PARECIDO, Recepcao.receberDeParecido(g, parecido, montadorDe, ler, agora, true))
        assertEquals(Recepcao.Efeito.NADA, Recepcao.receberDeParecido(g, parecido, montadorDe, ler, agora, true))
        assertEquals(0, abriu, "sem o toque nenhum extra da notificação é aberto")
        assertEquals(0, g.ler().itensFila.size)
        assertEquals(setOf(parecido), g.ler().pacotesParecidosPendentes)
    }

    @Test fun `R-3 com aviso do esperado na fila o parecido novo nao alerta, mesmo com o funil zerado`() {
        val g = RegistroNaMemoria()
        // Como depois de atualizar o app: o contador do funil voltou a zero, mas há avisos do Itaú esperado na fila.
        Recepcao.receber(g, montador, leitura("com.itau"), agora, aoVivo = false)
        assertEquals(0, g.ler().itauVistas)
        assertEquals(Recepcao.Efeito.NADA, Recepcao.receberDeParecido(g, parecido, montadorDe, { leitura(parecido) }, agora, true))
        assertFalse(g.ler().semSinalDoItauEsperado)
    }

    @Test fun `instalacao nova com parecido e sem nenhum aviso alerta`() {
        val g = RegistroNaMemoria()
        Recepcao.receberDeParecido(g, parecido, montadorDe, { leitura(parecido) }, agora, true)
        assertTrue(g.ler().semSinalDoItauEsperado)
    }

    @Test fun `depois da confirmacao o parecido passa pelo mesmo caminho do Itau`() {
        val g = RegistroNaMemoria()
        Recepcao.receberDeParecido(g, parecido, montadorDe, { leitura(parecido) }, agora, true)
        g.mudar { it.confirmarPacote(parecido) }
        val e = Recepcao.receberDeParecido(g, parecido, montadorDe, { leitura(parecido, chave = "k2") }, agora, true)
        assertEquals(Recepcao.Efeito.PEDIR_ENVIO, e)
        assertEquals(parecido, g.ler().itensFila.single().aviso.origem)
    }

    @Test fun `parecido confirmado lido na releitura da barra vira aviso sem pedir envio`() {
        val g = RegistroNaMemoria()
        Recepcao.receberDeParecido(g, parecido, montadorDe, { leitura(parecido) }, agora, true)
        g.mudar { it.confirmarPacote(parecido) }
        // R-4: a notificação que causou o alerta ainda está na barra e é relida depois do toque.
        assertEquals(Recepcao.Efeito.NADA, Recepcao.receberDeParecido(g, parecido, montadorDe, { leitura(parecido) }, agora, false))
        assertEquals(1, g.ler().totalPendentes)
    }

    // --- R-5: nenhuma gravação à toa ---

    @Test fun `R-5 cinquenta notificacoes do mesmo parecido sem toque gravam o arquivo uma vez so`() {
        val g = arquivo()
        repeat(50) { Recepcao.receberDeParecido(g, parecido, montadorDe, { leitura(parecido) }, agora + it, true) }
        assertEquals(1, g.gravacoes)
        assertEquals(setOf(parecido), g.ler().pacotesParecidosPendentes)
    }

    @Test fun `uma notificacao do Itau ainda e uma gravacao so`() {
        val g = arquivo()
        Recepcao.receber(g, montador, leitura("com.itau"), agora, aoVivo = true)
        assertEquals(1, g.gravacoes, "formato, funil e aviso numa transação só")
    }
}
