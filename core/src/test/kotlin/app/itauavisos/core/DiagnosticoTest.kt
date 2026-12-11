package app.itauavisos.core

import app.itauavisos.core.Apoio.HORA
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.Test

/** Relatório de diagnóstico: o que mostra, o que conta como problema e o que nunca aparece. */
class DiagnosticoTest {
    private val hora = 3_600_000L
    private val agora = HORA + 100 * hora

    private fun aparelho() = Aparelho(
        versaoApp = "0.3.9", versaoSistema = "OS1.0.11.0.UNQMIXM", android = 34, modelo = "Redmi Note 13",
        acessoNotificacoes = true, leituraConectada = true, bateriaLiberada = true, permissaoNotificacoes = true,
        naoPausar = true, iconeFixo = true, envioConfigurado = true,
    )

    /** Um celular funcionando: vigia, autoteste e script recentes, nada esperando. */
    private fun saudavel(): RegistroAvisos = RegistroAvisos().apply {
        anotarConexao(agora - 5 * hora)
        anotarVigia(agora - hora / 4, conectado = true)
        iniciarAutoteste(agora - 2 * hora)
        anotarAutotesteVisto(agora - 2 * hora, agora - 2 * hora + 1_000)
        anotarContato(agora - hora, "0.3.1")
    }

    private fun linha(relatorio: String, chave: String): String =
        relatorio.lines().firstOrNull { it.startsWith("$chave: ") }?.removePrefix("$chave: ") ?: error("Sem a linha $chave")

    @Test fun `celular funcionando da tudo certo`() {
        val r = saudavel()
        assertEquals(emptyList<String>(), Diagnostico.problemas(r, aparelho(), agora))
        val rel = Diagnostico.relatorio(r, aparelho(), agora)
        assertEquals("tudo_certo", linha(rel, "situacao"))
        assertEquals("Redmi Note 13", linha(rel, "aparelho"))
        assertEquals("0.3.1", linha(rel, "versao_script"))
    }

    @Test fun `cada ajuste desligado vira um problema`() {
        val a = aparelho().copy(
            acessoNotificacoes = false, bateriaLiberada = false, permissaoNotificacoes = false,
            naoPausar = false, envioConfigurado = false,
        )
        val p = Diagnostico.problemas(saudavel(), a, agora)
        assertEquals(5, p.size, p.toString())
        assertTrue(p[0].contains("acesso a notificações"))
        val rel = Diagnostico.relatorio(saudavel(), a, agora)
        assertEquals("5 problemas", linha(rel, "situacao"))
        assertEquals(5, rel.lines().count { it.startsWith("problema: ") })
        assertEquals("nao", linha(rel, "envio_configurado"))
    }

    @Test fun `android sem a opcao de pausar nao conta problema`() {
        assertEquals(emptyList<String>(), Diagnostico.problemas(saudavel(), aparelho().copy(naoPausar = null), agora))
        assertEquals("sem_opcao", linha(Diagnostico.relatorio(saudavel(), aparelho().copy(naoPausar = null), agora), "nao_pausar"))
    }

    @Test fun `envio parado, script calado e aviso esperando viram problemas`() {
        val r = saudavel().apply {
            parar("chave_invalida")
            anotarContato(agora - 37 * hora, "")
            guardar(Aviso(Apoio.id(1), "com.itau", agora - 25 * hora, agora - 25 * hora, "t", "x"))
        }
        val p = Diagnostico.problemas(r, aparelho(), agora)
        assertEquals(3, p.size, p.toString())
        assertTrue(p.any { it.contains("chave_invalida") })
        assertTrue(p.any { it.contains("36 horas") })
        assertTrue(p.any { it.contains("24 horas") })
    }

    @Test fun `script que nunca respondeu e vigia e autoteste que nunca rodaram`() {
        val p = Diagnostico.problemas(RegistroAvisos(), aparelho(), agora)
        assertEquals(3, p.size, p.toString())
        assertTrue(p.any { it.contains("script ainda não respondeu") })
        assertTrue(p.any { it.contains("vigia ainda não") })
        assertTrue(p.any { it.contains("autoteste ainda não") })
    }

    @Test fun `vigia atrasado, leitura caida, autoteste falhando e sistema atualizado`() {
        val r = saudavel().apply {
            anotarVigia(agora - 3 * hora, conectado = false)
            iniciarAutoteste(agora - hora)
            fecharAutoteste(agora - hora + Autoteste.PRAZO_MS + 1)
            anotarVersaoSistema("OS1", agora - 50 * hora)
            anotarVersaoSistema("OS2", agora - 40 * hora)
        }
        val p = Diagnostico.problemas(r, aparelho().copy(leituraConectada = false), agora)
        assertTrue(p.any { it.contains("2 horas") }, p.toString())
        assertTrue(p.any { it.contains("desconectada") }, p.toString())
        assertTrue(p.any { it.contains("autoteste falhou 1 vez") }, p.toString())
        assertTrue(p.any { it.contains("sistema do celular foi atualizado") }, p.toString())
    }

    @Test fun `autoteste velho vira problema`() {
        val r = saudavel().apply { anotarAutotesteImpedido(Autoteste.Resultado.SEM_ACESSO, agora - 37 * hora) }
        val p = Diagnostico.problemas(r, aparelho(), agora)
        assertEquals(1, p.size, p.toString())
        assertTrue(p[0].contains("36 horas"))
    }

    // Revisão de 11/12/2026: com a leitura solta e o vigia ainda sem perceber, a tela dizia "tudo certo".
    @Test fun `leitura desconectada com o acesso ligado vira problema`() {
        val p = Diagnostico.problemas(saudavel(), aparelho().copy(leituraConectada = false), agora)
        assertEquals(1, p.size, p.toString())
        assertTrue(p[0].contains("não está conectada"))
        // Com o acesso desligado, o problema é o acesso: a leitura não tem como conectar.
        val q = Diagnostico.problemas(saudavel(), aparelho().copy(acessoNotificacoes = false, leituraConectada = false), agora)
        assertEquals(1, q.size, q.toString())
        assertTrue(q[0].contains("acesso a notificações está desligado"))
    }

    // Revisão de 11/12/2026: logo depois de instalar o autoteste só roda em 1 hora, e a tela não dizia o que fazer.
    @Test fun `cada coisa que ainda nao rodou diz o que tocar`() {
        val p = Diagnostico.problemas(RegistroAvisos(), aparelho(), agora)
        assertTrue(p.first { it.contains("autoteste ainda não") }.contains("Testar a leitura agora"))
        assertTrue(p.first { it.contains("script ainda não") }.contains("Enviar agora e testar o script"))
        assertTrue(p.first { it.contains("vigia ainda não") }.contains("Atualizar"))
    }

    @Test fun `contagens, sequencias e horarios da fila`() {
        val r = saudavel()
        r.guardar(Aviso(Apoio.id(1), "com.itau", agora - 30 * hora, agora - 30 * hora, "t", "x"))
        r.guardar(Aviso(Apoio.id(2), "com.itau", agora - 3 * hora, agora - 3 * hora, "t", "x"))
        r.guardar(Aviso(Apoio.id(3), "com.itau", agora - 2 * hora, agora - 2 * hora, "t", "x"))
        r.marcarEntregue(Apoio.id(1), "g1", agora - 29 * hora)
        r.marcarEntregue(Apoio.id(2), "g2", agora - 2 * hora)
        val rel = Diagnostico.relatorio(r, aparelho(), agora)
        assertEquals("3", linha(rel, "avisos_guardados"))
        assertEquals("1", linha(rel, "pendentes"))
        assertEquals("2", linha(rel, "entregues"))
        assertEquals("1 a 3", linha(rel, "sequencias_guardadas"))
        assertEquals("4", linha(rel, "proxima_sequencia"))
        assertEquals("2", linha(rel, "lidos_24h"))
        assertEquals("3", linha(rel, "lidos_7_dias"))
        assertEquals(Horas.isoBrasil(agora - 2 * hora), linha(rel, "ultima_captura"))
        assertEquals(Horas.isoBrasil(agora - 2 * hora), linha(rel, "ultima_entrega"))
        assertEquals(Horas.isoBrasil(agora - 2 * hora), linha(rel, "mais_antigo_esperando"))
        assertEquals("passou", linha(rel, "autoteste"))
    }

    @Test fun `o relatorio nunca leva texto, titulo nem final de cartao de um aviso`() {
        val final = (1..4).joinToString("") { (it + 4).toString() } // montado na hora, nunca escrito inteiro
        val texto = "Compra aprovada de R$ 1.234,56 no cartão final ****"
        val r = saudavel()
        r.guardar(Aviso(Apoio.id(1), "com.itau", agora - hora, agora - hora, "Título secreto $final", texto))
        r.anotarPacoteParecido("com.itau.cartoes")
        val rel = Diagnostico.relatorio(r, aparelho(), agora)
        for (proibido in listOf("Compra", "1.234", "R$", "Título", final, "****", Apoio.id(1).take(12))) {
            assertFalse(rel.contains(proibido), "o relatório trouxe: $proibido")
        }
        assertEquals("com.itau.cartoes", linha(rel, "outros_apps_itau"))
    }

    @Test fun `cada linha e uma chave e um valor`() {
        val rel = Diagnostico.relatorio(saudavel(), aparelho().copy(acessoNotificacoes = false), agora)
        assertTrue(rel.startsWith("tipo: diagnostico\n"))
        for (l in rel.lines().filter { it.isNotEmpty() }) assertTrue(Regex("^[a-z0-9_]+: .+$").matches(l), l)
    }
}
