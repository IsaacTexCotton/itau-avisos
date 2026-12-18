package app.itauavisos.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Plano de correções (item 2): toda notificação do Itaú vira aviso ou entra num contador; nada some em silêncio.
 * Textos e números inventados; o final do cartão é montado aqui, em tempo de execução.
 */
class FunilLeituraTest {
    private val montador = MontadorDeAviso()
    private val hora = 1_796_923_925_000L
    private val quatro = "7" + "3".repeat(3)

    private fun n(
        pacote: String = "com.itau", resumo: Boolean = false, titulo: String? = "Compra aprovada",
        curto: String? = null, expandido: String? = null, linhas: List<String> = emptyList(),
        mensagens: List<String> = emptyList(), subtexto: String? = null, textoResumo: String? = null,
    ) = NotificacaoLida(
        "k", pacote, resumo, hora, hora + 2000, titulo, curto, expandido,
        linhas = linhas, mensagens = mensagens, subtexto = subtexto, textoResumo = textoResumo,
    )

    // --- Leitura em cascata ---

    @Test fun `texto curto e expandido continuam valendo como antes`() {
        assertEquals("Pix recebido", TextoAviso.escolherDe(n(curto = "Pix recebido")))
        assertEquals("Texto inteiro", TextoAviso.escolherDe(n(curto = "Texto int…", expandido = "Texto inteiro")))
    }

    @Test fun `sem texto curto nem expandido usa as linhas do estilo lista, uma por linha`() {
        assertEquals("Pix recebido\nR$ 10,00 de FULANO", TextoAviso.escolherDe(n(linhas = listOf(" Pix recebido ", "", "R$ 10,00 de FULANO"))))
    }

    @Test fun `sem linhas usa as mensagens, depois o subtexto, depois o resumo`() {
        assertEquals("Mensagem 2", TextoAviso.escolherDe(n(mensagens = listOf("Mensagem 1", "Mensagem 2", " "), subtexto = "sub")))
        assertEquals("só o subtexto", TextoAviso.escolherDe(n(subtexto = "só o subtexto", textoResumo = "resumo")))
        assertEquals("só o resumo", TextoAviso.escolherDe(n(textoResumo = "só o resumo")))
    }

    // R-1: uma conversa que acumula não pode mandar o histórico inteiro a cada atualização.
    @Test fun `estilo mensagens usa so a ultima mensagem, sem repetir o historico`() {
        val primeira = TextoAviso.escolherDe(n(curto = "Compra de R$ 45,90", mensagens = listOf("Compra de R$ 45,90")))
        val segunda = TextoAviso.escolherDe(n(curto = "em PADARIA", mensagens = listOf("Compra de R$ 45,90", "em PADARIA")))
        assertEquals("Compra de R$ 45,90", primeira)
        assertEquals("em PADARIA", segunda)
        // Sem o curto, vale a última mensagem não vazia, nunca a conversa inteira.
        assertEquals("em PADARIA", TextoAviso.escolherDe(n(mensagens = listOf("Compra de R$ 45,90", "em PADARIA", ""))))
    }

    @Test fun `o texto curto manda - os campos novos só entram quando ele falta`() {
        assertEquals("curto", TextoAviso.escolherDe(n(curto = "curto", linhas = listOf("linha"), subtexto = "sub")))
    }

    @Test fun `notificacao em lista vira aviso com o texto mascarado`() {
        val a = montador.avaliar(n(linhas = listOf("Compra de R$ 45,90", "no cartão final $quatro")))
        assertEquals(MontadorDeAviso.Resultado.AVISO, a.motivo)
        val aviso = assertNotNull(a.aviso)
        assertEquals("Compra de R$ 45,90\nno cartão final ****", aviso.texto)
        assertFalse(MascaraCartao.temDadoSensivel(aviso.texto))
    }

    @Test fun `numero de cartao nos campos novos tambem e escondido`() {
        val grupos = listOf("4000", "0000", "0000", "0001").joinToString(" ")
        listOf(
            n(mensagens = listOf("Cartão $grupos")), n(subtexto = "Cartão $grupos"), n(textoResumo = "Cartão $grupos"),
        ).forEach { notif ->
            val aviso = assertNotNull(montador.avaliar(notif).aviso)
            assertFalse(MascaraCartao.temDadoSensivel(aviso.texto), aviso.texto)
            assertFalse(aviso.texto.contains("0001"))
        }
    }

    @Test fun `aviso de seguranca nos campos novos continua barrado`() {
        val a = montador.avaliar(n(titulo = "Itaú", linhas = listOf("Seu código de verificação", "é 482913")))
        assertEquals(MontadorDeAviso.Resultado.BARRADO_SEGURANCA, a.motivo)
    }

    // --- O que não vira aviso tem um motivo contado ---

    @Test fun `do Itau sem titulo nem texto em nenhum campo conta como sem texto`() {
        assertEquals(MontadorDeAviso.Resultado.SEM_TEXTO, montador.avaliar(n(titulo = null)).motivo)
        assertEquals(MontadorDeAviso.Resultado.SEM_TEXTO, montador.avaliar(n(titulo = " ", curto = "  ", linhas = listOf(" "))).motivo)
    }

    @Test fun `resumo de grupo do Itau conta como resumo ignorado`() {
        assertEquals(MontadorDeAviso.Resultado.RESUMO_DE_GRUPO, montador.avaliar(n(resumo = true, curto = "3 avisos")).motivo)
    }

    @Test fun `outro app continua simplesmente ignorado, sem contar nada do funil`() {
        assertEquals(MontadorDeAviso.Resultado.IGNORADO, montador.avaliar(n(pacote = "com.whatsapp", curto = "oi")).motivo)
        assertEquals(MontadorDeAviso.Resultado.IGNORADO, montador.avaliar(n(pacote = "com.whatsapp", titulo = null)).motivo)
    }

    @Test fun `so o titulo ja basta para virar aviso`() {
        assertEquals(MontadorDeAviso.Resultado.AVISO, montador.avaliar(n(titulo = "Pix recebido")).motivo)
    }

    // --- Contadores no registro ---

    @Test fun `o funil conta so o que e do Itau, e sobrevive a recarga`() {
        val r = RegistroAvisos()
        assertEquals(0, r.itauVistas)
        r.anotarFunil(MontadorDeAviso.Resultado.AVISO)
        r.anotarFunil(MontadorDeAviso.Resultado.SEM_TEXTO)
        r.anotarFunil(MontadorDeAviso.Resultado.RESUMO_DE_GRUPO)
        r.anotarFunil(MontadorDeAviso.Resultado.BARRADO_SEGURANCA)
        r.anotarFunil(MontadorDeAviso.Resultado.IGNORADO) // outro app: não é do Itaú, não entra
        assertEquals(4, r.itauVistas)
        assertEquals(1, r.itauSemTexto)
        assertEquals(1, r.itauResumoIgnorado)
        val volta = RegistroAvisos.deTexto(r.paraTexto())
        assertEquals(4, volta.itauVistas)
        assertEquals(1, volta.itauSemTexto)
        assertEquals(1, volta.itauResumoIgnorado)
    }

    @Test fun `arquivo antigo, sem a linha do funil, carrega com tudo zero`() {
        val antigo = RegistroAvisos().paraTexto().lines().filterNot { it.startsWith("funil") }.joinToString("\n")
        val r = RegistroAvisos.deTexto(antigo)
        assertEquals(0, r.itauVistas)
        assertEquals(0, r.itauSemTexto)
        assertEquals(0, r.itauResumoIgnorado)
    }

    @Test fun `notificacao sem extras conta como vista e sem texto`() {
        val r = RegistroAvisos()
        r.anotarFunil(MontadorDeAviso.Resultado.SEM_TEXTO)
        assertTrue(r.itauVistas == 1 && r.itauSemTexto == 1)
    }

    @Test fun `o diagnostico mostra o funil`() {
        val r = RegistroAvisos()
        r.anotarFunil(MontadorDeAviso.Resultado.AVISO)
        r.anotarFunil(MontadorDeAviso.Resultado.SEM_TEXTO)
        val aparelho = Aparelho(
            versaoApp = "0.5.0", versaoSistema = "OS1.0.11.0.UNQMIXM", android = 34, modelo = "Redmi Note 13",
            acessoNotificacoes = true, leituraConectada = true, bateriaLiberada = true, permissaoNotificacoes = true,
            naoPausar = true, iconeFixo = true, envioConfigurado = true,
        )
        val rel = Diagnostico.relatorio(r, aparelho, Apoio.HORA)
        fun linha(chave: String) = rel.lines().firstOrNull { it.startsWith("$chave: ") }?.removePrefix("$chave: ")
        assertEquals("2", linha("itau_vistas"))
        assertEquals("1", linha("itau_sem_texto"))
        assertEquals("0", linha("itau_resumo_ignorado"))
    }
}
