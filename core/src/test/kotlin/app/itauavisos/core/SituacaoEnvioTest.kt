package app.itauavisos.core

import app.itauavisos.core.Apoio.aviso
import kotlin.test.Test
import kotlin.test.assertEquals

/** Situação do celular que vai em cada envio (formato_envio 4: a do formato 2 mais os contadores e o funil de leitura), para o resumo diário e os alertas do script. */
class SituacaoEnvioTest {
    private fun situacao(pedido: String) = (Json.ler(pedido) as Map<*, *>)["situacao"] as Map<*, *>

    @Test fun `pedido vai no formato 4 com a situacao do celular`() {
        val s = SituacaoEnvio(
            acessoNotificacoes = false,
            bateriaLiberada = true,
            versaoSistema = "OS1.0.11.0",
            autoteste = SituacaoAutoteste(ultimoResultado = Autoteste.Resultado.FALHOU, ultimoResultadoMs = Apoio.HORA, falhasSeguidas = 2),
            maisAntigoEsperandoMs = Apoio.HORA + 1000,
        )
        val p = ContratoEnvio.montarPedido(Apoio.CHAVE, "0.3.7", 0, emptyList(), s)
        assertEquals(4.0, (Json.ler(p) as Map<*, *>)["formato_envio"])
        val m = situacao(p)
        assertEquals(false, m["acesso_notificacoes"])
        assertEquals(true, m["bateria_liberada"])
        assertEquals("OS1.0.11.0", m["versao_sistema"])
        assertEquals("falhou", m["autoteste"])
        assertEquals("2026-12-10T14:32:05-03:00", m["hora_autoteste"])
        assertEquals(2.0, m["falhas_seguidas_autoteste"])
        assertEquals("2026-12-10T14:32:06-03:00", m["mais_antigo_esperando"])
    }

    @Test fun `o funil de leitura vai na situacao, e negativo vira zero`() {
        val m = situacao(ContratoEnvio.montarPedido(Apoio.CHAVE, "0.5.0", 0, emptyList(),
            SituacaoEnvio(contadores = mapOf(
                Contador.ITAU_VISTAS to 12, Contador.ITAU_SEM_TEXTO to 1, Contador.ITAU_RESUMO_IGNORADO to 2, Contador.PACOTES_PARECIDOS to -3,
            ))))
        assertEquals(12.0, m["itau_vistas"])
        assertEquals(1.0, m["itau_sem_texto"])
        assertEquals(2.0, m["itau_resumo_ignorado"])
        assertEquals(0.0, m["pacotes_parecidos"])
    }

    @Test fun `o entregador manda o funil do registro e so os parecidos que esperam o toque`() {
        val script = ScriptFalso()
        val g = RegistroNaMemoria().apply {
            mudar { r ->
                r.guardar(aviso(1))
                r.anotarFunil(MontadorDeAviso.Resultado.AVISO)
                r.anotarFunil(MontadorDeAviso.Resultado.SEM_TEXTO)
                r.anotarFunil(MontadorDeAviso.Resultado.RESUMO_DE_GRUPO)
                r.anotarPacoteParecido("com.itau.a")
                r.anotarPacoteParecido("com.itau.b")
                r.confirmarPacote("com.itau.b")
            }
        }
        assertEquals(Entregador.Resultado.TUDO_ENTREGUE, Entregador(script, "0.5.0").enviar(g, Apoio.CHAVE))
        val m = script.pedidos[0]["situacao"] as Map<*, *>
        assertEquals(3.0, m["itau_vistas"])
        assertEquals(1.0, m["itau_sem_texto"])
        assertEquals(1.0, m["itau_resumo_ignorado"])
        assertEquals(1.0, m["pacotes_parecidos"])
    }

    @Test fun `sem autoteste e sem nada esperando, horas vazias`() {
        val m = situacao(ContratoEnvio.montarPedido(Apoio.CHAVE, "0.3.7", 0, emptyList(), SituacaoEnvio()))
        assertEquals("nao_rodou", m["autoteste"])
        assertEquals("", m["hora_autoteste"])
        assertEquals("", m["mais_antigo_esperando"])
    }

    @Test fun `cada resultado do autoteste tem seu nome no envio`() {
        val nomes = Autoteste.Resultado.entries.map { r ->
            situacao(ContratoEnvio.montarPedido(Apoio.CHAVE, "0.3.7", 0, emptyList(),
                SituacaoEnvio(autoteste = SituacaoAutoteste(ultimoResultado = r, ultimoResultadoMs = Apoio.HORA))))["autoteste"]
        }
        assertEquals(listOf("passou", "falhou", "sem_acesso", "sem_permissao"), nomes)
    }

    @Test fun `o mais antigo esperando conta so quem ficou fora do lote`() {
        val r = RegistroAvisos()
        (1..3).forEach { r.guardar(aviso(it).copy(horaChegadaMs = Apoio.HORA + it * 60_000L)) }
        assertEquals(Apoio.HORA + 60_000L, r.maisAntigoEsperandoFora(emptySet()))
        val lote = r.pendentes(2).map { it.aviso.id }.toSet()
        assertEquals(Apoio.HORA + 180_000L, r.maisAntigoEsperandoFora(lote))
        assertEquals(0L, r.maisAntigoEsperandoFora(r.pendentes(3).map { it.aviso.id }.toSet()))
    }

    @Test fun `o entregador manda o ambiente do celular, o autoteste e quem ficou fora do lote`() {
        val script = ScriptFalso()
        val g = RegistroNaMemoria().apply {
            mudar { r ->
                (1..51).forEach { r.guardar(aviso(it).copy(horaChegadaMs = Apoio.HORA + it * 1000L)) }
                r.anotarAutotesteImpedido(Autoteste.Resultado.SEM_PERMISSAO, Apoio.HORA)
            }
        }
        val e = Entregador(script, "0.3.7", relogio = { Apoio.HORA + 5_000_000L },
            ambiente = { Ambiente(acessoNotificacoes = true, bateriaLiberada = false, versaoSistema = "OS2") })
        assertEquals(Entregador.Resultado.TUDO_ENTREGUE, e.enviar(g, Apoio.CHAVE))
        val primeiro = script.pedidos[0]["situacao"] as Map<*, *>
        assertEquals(true, primeiro["acesso_notificacoes"])
        assertEquals(false, primeiro["bateria_liberada"])
        assertEquals("OS2", primeiro["versao_sistema"])
        assertEquals("sem_permissao", primeiro["autoteste"])
        assertEquals(Horas.isoBrasil(Apoio.HORA + 51_000L), primeiro["mais_antigo_esperando"])
        assertEquals("", (script.pedidos[1]["situacao"] as Map<*, *>)["mais_antigo_esperando"])
    }

    @Test fun `os cinco contadores vao na situacao, zerados por padrao`() {
        val zero = situacao(ContratoEnvio.montarPedido(Apoio.CHAVE, "0.4.0", 0, emptyList(), SituacaoEnvio()))
        for (k in CONTADORES) assertEquals(0.0, zero[k], k)
        val s = SituacaoEnvio(contadores = mapOf(
            Contador.DESCARTADOS_SEGURANCA to 3, Contador.VALOR_ALTERADO to 1, Contador.REMASCARADOS to 2, Contador.RETIDOS to 5,
            Contador.REPETIDOS_IGNORADOS to 4,
        ))
        val m = situacao(ContratoEnvio.montarPedido(Apoio.CHAVE, "0.4.0", 0, emptyList(), s))
        assertEquals(3.0, m["descartados_seguranca"])
        assertEquals(1.0, m["valor_alterado"])
        assertEquals(2.0, m["remascarados"])
        assertEquals(5.0, m["retidos"])
        assertEquals(4.0, m["repetidos_ignorados"])
    }

    @Test fun `o entregador manda os contadores do registro`() {
        val g = RegistroNaMemoria().apply {
            mudar { r ->
                r.anotarDescartadoSeguranca(); r.anotarDescartadoSeguranca()
                r.guardar(aviso(1), valorAlterado = true)
                r.guardar(aviso(2).copy(origem = ""))
            }
        }
        val script = ScriptFalso()
        Entregador(script, "0.4.0").enviar(g, Apoio.CHAVE)
        val m = script.pedidos.single()["situacao"] as Map<*, *>
        assertEquals(2.0, m["descartados_seguranca"])
        assertEquals(1.0, m["valor_alterado"])
        assertEquals(1.0, m["retidos"])
        assertEquals(0.0, m["repetidos_ignorados"])
    }

    @Test fun `repetido ao vivo com outra hora de postagem soma, releitura e mesma hora nao`() {
        fun a(post: Long) = aviso(1).copy(horaPostagemMs = post)
        val r = RegistroAvisos()
        assertEquals(true, r.guardar(a(1_000), aoVivo = true))
        assertEquals(false, r.guardar(a(1_000), aoVivo = true))   // mesma postagem: é o mesmo evento
        assertEquals(0, r.repetidosIgnorados)
        assertEquals(false, r.guardar(a(9_000), aoVivo = false))  // releitura da barra: não conta
        assertEquals(0, r.repetidosIgnorados)
        assertEquals(false, r.guardar(a(9_000), aoVivo = true))   // ao vivo, outra postagem: conta
        assertEquals(1, r.repetidosIgnorados)
        assertEquals(1, RegistroAvisos.deTexto(r.paraTexto()).repetidosIgnorados)
        // A hora de postagem guardada sobrevive à gravação.
        assertEquals(1_000L, RegistroAvisos.deTexto(r.paraTexto()).item(Apoio.id(1))?.aviso?.horaPostagemMs)
        assertEquals(1, r.itensFila.size)
    }

    private companion object {
        val CONTADORES = listOf("descartados_seguranca", "valor_alterado", "remascarados", "retidos", "repetidos_ignorados")
    }
}
