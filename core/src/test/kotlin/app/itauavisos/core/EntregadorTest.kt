package app.itauavisos.core

import app.itauavisos.core.Apoio.aviso
import app.itauavisos.core.Apoio.id
import app.itauavisos.core.Entregador.Resultado
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class EntregadorTest {
    private val script = ScriptFalso()
    private var agora = 1_000L
    private val entregador = Entregador(script, "0.3.0", relogio = { agora++ })

    private fun fila(vararg n: Int) = RegistroNaMemoria().apply { mudar { r -> n.forEach { r.guardar(aviso(it)) } } }
    private fun RegistroNaMemoria.pendentes() = registro.pendentes(1000).map { it.aviso.id }

    @Test fun `entrega tudo e guarda o numero do Gmail`() {
        val g = fila(1, 2)
        assertEquals(Resultado.TUDO_ENTREGUE, entregador.enviar(g, Apoio.CHAVE))
        assertEquals(listOf("g0", "g1"), g.registro.itensFila.map { it.gmailId })
        assertEquals("0.2.0", g.registro.versaoScript)
        assertTrue(g.registro.ultimoContatoMs > 0)
        assertEquals(1, script.pedidos.size)
    }

    @Test fun `120 pendentes vao em lotes de 50, 50 e 20, na ordem`() {
        val g = fila(*IntArray(120) { 120 - it })
        assertEquals(Resultado.TUDO_ENTREGUE, entregador.enviar(g, Apoio.CHAVE))
        assertEquals(listOf(50, 50, 20), script.pedidos.map { (it["avisos"] as List<*>).size })
        val seqs = script.pedidos.flatMap { p -> (p["avisos"] as List<*>).map { (it as Map<*, *>)["sequencia"] as Double } }
        assertEquals((1..120).map { it.toDouble() }, seqs)
        assertEquals(listOf(70.0, 20.0, 0.0), script.pedidos.map { it["pendentes_no_celular"] })
    }

    @Test fun `sem rede o aviso fica pendente e o erro nao guarda a mensagem`() {
        val g = fila(1)
        val semRede = Transporte { throw IOException("Unable to resolve host script.google.com/macros/s/xyz") }
        assertEquals(Resultado.TENTAR_DEPOIS, Entregador(semRede, "0.3.0").enviar(g, Apoio.CHAVE))
        assertEquals(listOf(id(1)), g.pendentes())
        assertEquals("rede_ioexception", g.registro.ultimoErro)
    }

    @Test fun `reenvio depois de perder a resposta nao duplica e entrega`() {
        val g = fila(1, 2)
        // O script cria os e-mails, mas a resposta se perde no caminho.
        script.roteiro.add { p -> (p["avisos"] as List<*>).forEach { script.resultado(it as Map<*, *>) }; throw IOException("caiu") }
        assertEquals(Resultado.TENTAR_DEPOIS, entregador.enviar(g, Apoio.CHAVE))
        assertEquals(2, g.registro.totalPendentes)
        assertEquals(Resultado.TUDO_ENTREGUE, entregador.enviar(g, Apoio.CHAVE))
        assertEquals(2, script.criados.size) // nenhum e-mail a mais
        assertEquals(0, g.registro.totalPendentes)
        assertEquals("", g.registro.ultimoErro)
    }

    @Test fun `pagina que nao e do script nao marca nada`() {
        val g = fila(1)
        script.roteiro.add { "<html>Fazer login na Conta do Google</html>" }
        assertEquals(Resultado.TENTAR_DEPOIS, entregador.enviar(g, Apoio.CHAVE))
        assertEquals(listOf(id(1)), g.pendentes())
        assertEquals("resposta_ilegivel", g.registro.ultimoErro)
    }

    @Test fun `chave errada para de enviar ate liberar`() {
        val g = fila(1)
        assertEquals(Resultado.PARADO, entregador.enviar(g, "chave-errada"))
        assertEquals("chave_invalida", g.registro.parado)
        assertEquals(Resultado.PARADO, entregador.enviar(g, Apoio.CHAVE))
        assertEquals(1, script.pedidos.size) // parado não fala com o script
        g.mudar { it.liberar() }
        assertEquals(Resultado.TUDO_ENTREGUE, entregador.enviar(g, Apoio.CHAVE))
    }

    @Test fun `formato recusado tambem para`() {
        val g = fila(1)
        script.roteiro.add { """{"ok":false,"erro":"formato_invalido"}""" }
        assertEquals(Resultado.PARADO, entregador.enviar(g, Apoio.CHAVE))
        assertEquals(listOf(id(1)), g.pendentes())
    }

    @Test fun `lote grande e dividido`() {
        script.limiteLote = 20
        val g = fila(*IntArray(45) { it + 1 })
        assertEquals(Resultado.TUDO_ENTREGUE, entregador.enviar(g, Apoio.CHAVE))
        assertEquals(listOf(45, 25, 12, 12, 12, 9), script.pedidos.map { (it["avisos"] as List<*>).size })
        assertEquals(0, g.registro.totalPendentes)
    }

    @Test fun `falha do Gmail no meio marca o que foi criado e tenta o resto depois`() {
        val g = fila(1, 2, 3)
        script.roteiro.add { p ->
            val primeiro = script.resultado((p["avisos"] as List<*>)[0] as Map<*, *>)
            """{"ok":false,"erro":"falha_gmail","resultados":[$primeiro]}"""
        }
        assertEquals(Resultado.TENTAR_DEPOIS, entregador.enviar(g, Apoio.CHAVE))
        assertEquals(listOf(id(2), id(3)), g.pendentes())
        assertEquals("falha_gmail", g.registro.ultimoErro)
        assertEquals(Resultado.TUDO_ENTREGUE, entregador.enviar(g, Apoio.CHAVE))
        assertEquals(listOf(id(2), id(3)), script.idsEnviados(1))
    }

    @Test fun `script ocupado tenta depois`() {
        val g = fila(1)
        script.roteiro.add { """{"ok":false,"erro":"ocupado"}""" }
        assertEquals(Resultado.TENTAR_DEPOIS, entregador.enviar(g, Apoio.CHAVE))
        assertEquals(listOf(id(1)), g.pendentes())
        assertEquals("", g.registro.parado)
    }

    @Test fun `resposta sem um dos avisos deixa esse pendente`() {
        val g = fila(1, 2)
        script.roteiro.add { p -> """{"ok":true,"resultados":[${script.resultado((p["avisos"] as List<*>)[0] as Map<*, *>)}]}""" }
        assertEquals(Resultado.TENTAR_DEPOIS, entregador.enviar(g, Apoio.CHAVE))
        assertEquals(listOf(id(2)), g.pendentes())
        assertEquals("resposta_incompleta", g.registro.ultimoErro)
    }

    @Test fun `resposta nao marca aviso que nao foi neste lote nem situacao estranha`() {
        val g = fila(1, 2)
        script.roteiro.add {
            """{"ok":true,"resultados":[{"id":"${id(1)}","situacao":"recusado","gmail_id":"g"},{"id":"${id(9)}","situacao":"criado","gmail_id":"g"}]}"""
        }
        entregador.enviar(g, Apoio.CHAVE)
        assertEquals(listOf(id(1), id(2)), g.pendentes())
    }

    @Test fun `sinal de vida manda lote vazio so quando pedido`() {
        val g = RegistroNaMemoria()
        assertEquals(Resultado.TUDO_ENTREGUE, entregador.enviar(g, Apoio.CHAVE))
        assertEquals(0, script.pedidos.size)
        assertEquals(Resultado.TUDO_ENTREGUE, entregador.enviar(g, Apoio.CHAVE, sinal = true))
        assertEquals(1, script.pedidos.size)
        assertEquals(emptyList<Any>(), script.pedidos[0]["avisos"])
        assertTrue(g.registro.ultimoContatoMs > 0)
    }

    @Test fun `sinal com pendentes nao manda lote vazio a mais`() {
        val g = fila(1)
        assertEquals(Resultado.TUDO_ENTREGUE, entregador.enviar(g, Apoio.CHAVE, sinal = true))
        assertEquals(1, script.pedidos.size)
    }

    @Test fun `a fila nao fica travada enquanto espera a rede`() {
        val pasta = Files.createTempDirectory("fila").toFile()
        val g = ArquivoRegistro(File(pasta, "avisos.txt"))
        g.mudar { r -> r.guardar(aviso(1)) }
        var gravouDuranteEnvio = false
        script.antesDeResponder = {
            // Enquanto o envio espera a resposta, chega um aviso novo pelo serviço de leitura.
            val t = thread { g.mudar { r -> r.guardar(aviso(2)) }; gravouDuranteEnvio = true }
            t.join(TimeUnit.SECONDS.toMillis(5))
        }
        assertEquals(Resultado.TUDO_ENTREGUE, Entregador(script, "0.3.0").enviar(g, Apoio.CHAVE))
        assertTrue(gravouDuranteEnvio)
        assertEquals(0, g.ler().totalPendentes) // o aviso 2 foi no lote seguinte
    }

    @Test fun `B3 - item que nao pode sair fica retido e os outros dois sao entregues`() {
        val g = RegistroNaMemoria().apply {
            mudar { r ->
                r.guardar(aviso(1))
                r.guardar(aviso(2).copy(origem = "")) // o script recusaria o lote inteiro por causa deste
                r.guardar(aviso(3))
            }
        }
        assertEquals(Resultado.TUDO_ENTREGUE, entregador.enviar(g, Apoio.CHAVE))
        assertEquals(1, script.pedidos.size)
        assertEquals(2, (script.pedidos[0]["avisos"] as List<*>).size)
        assertEquals(Situacao.ENTREGUE, g.registro.item(id(1))?.situacao)
        assertEquals(Situacao.ENTREGUE, g.registro.item(id(3))?.situacao)
        val retido = g.registro.item(id(2))!!
        assertEquals(Situacao.RETIDO, retido.situacao)
        assertEquals("origem_vazia", retido.motivo)
        assertEquals(2L, retido.sequencia)
        assertEquals(1, g.registro.totalRetidos)
        assertEquals(0, g.registro.totalPendentes)
        assertEquals("", g.registro.parado)
        // Nos envios seguintes ele continua de fora e não trava ninguém.
        g.mudar { it.guardar(aviso(4)) }
        assertEquals(Resultado.TUDO_ENTREGUE, entregador.enviar(g, Apoio.CHAVE))
        assertEquals(Situacao.ENTREGUE, g.registro.item(id(4))?.situacao)
    }

    @Test fun `B3 - retido nunca e apagado, sobrevive a recarga e aparece no diagnostico`() {
        val g = RegistroNaMemoria().apply {
            mudar { r -> r.guardar(aviso(1).copy(id = "curto")); r.guardar(aviso(2)) }
        }
        entregador.enviar(g, Apoio.CHAVE)
        val r = g.registro
        assertEquals(Situacao.RETIDO, r.item("curto")?.situacao)
        assertEquals("id_invalido", r.item("curto")?.motivo)
        r.limpar(Long.MAX_VALUE / 2) // a limpeza dos entregues não leva o retido
        val volta = RegistroAvisos.deTexto(r.paraTexto())
        assertEquals(Situacao.RETIDO, volta.item("curto")?.situacao)
        assertEquals("id_invalido", volta.item("curto")?.motivo)
        val aparelho = Aparelho("0.3.12", "OS", 14, "m", true, true, true, true, true, true, true)
        val relatorio = Diagnostico.relatorio(volta, aparelho, 2_000_000_000_000L)
        assertTrue(relatorio.contains("retidos: 1"), relatorio)
        assertTrue(relatorio.contains("motivo_retido: id_invalido"), relatorio)
        assertTrue(Diagnostico.problemas(volta, aparelho, 2_000_000_000_000L).any { it.contains("retido") })
        assertTrue(!relatorio.contains("Título com acento"))
    }
}
