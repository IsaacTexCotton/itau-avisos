package app.itauavisos.core

import app.itauavisos.core.Apoio.aviso
import kotlin.test.Test
import kotlin.test.assertEquals

/** Situação do celular que vai em cada envio (formato_envio 2), para o resumo diário e os alertas do script. */
class SituacaoEnvioTest {
    private fun situacao(pedido: String) = (Json.ler(pedido) as Map<*, *>)["situacao"] as Map<*, *>

    @Test fun `pedido vai no formato 2 com a situacao do celular`() {
        val s = SituacaoEnvio(
            acessoNotificacoes = false,
            bateriaLiberada = true,
            versaoSistema = "OS1.0.11.0",
            autoteste = SituacaoAutoteste(ultimoResultado = Autoteste.Resultado.FALHOU, ultimoResultadoMs = Apoio.HORA, falhasSeguidas = 2),
            maisAntigoEsperandoMs = Apoio.HORA + 1000,
        )
        val p = ContratoEnvio.montarPedido(Apoio.CHAVE, "0.3.7", 0, emptyList(), s)
        assertEquals(2.0, (Json.ler(p) as Map<*, *>)["formato_envio"])
        val m = situacao(p)
        assertEquals(false, m["acesso_notificacoes"])
        assertEquals(true, m["bateria_liberada"])
        assertEquals("OS1.0.11.0", m["versao_sistema"])
        assertEquals("falhou", m["autoteste"])
        assertEquals("2026-12-10T14:32:05-03:00", m["hora_autoteste"])
        assertEquals(2.0, m["falhas_seguidas_autoteste"])
        assertEquals("2026-12-10T14:32:06-03:00", m["mais_antigo_esperando"])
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
}
