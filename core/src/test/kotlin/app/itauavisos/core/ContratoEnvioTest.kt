package app.itauavisos.core

import app.itauavisos.core.Apoio.aviso
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

class ContratoEnvioTest {
    private fun itens(vararg n: Int) = RegistroAvisos().apply { n.forEach { guardar(aviso(it)) } }.itensFila

    @Test fun `pedido segue o contrato`() {
        val p = Json.ler(ContratoEnvio.montarPedido(Apoio.CHAVE, "0.3.0", 7, itens(1))) as Map<*, *>
        assertEquals(4.0, p["formato_envio"])
        assertEquals(Apoio.CHAVE, p["chave"])
        assertEquals("0.3.0", p["versao_app"])
        assertEquals(7.0, p["pendentes_no_celular"])
        val a = (p["avisos"] as List<*>).single() as Map<*, *>
        assertEquals(Apoio.id(1), a["id"])
        assertEquals(1.0, a["sequencia"])
        assertEquals("com.itau", a["origem"])
        assertEquals("2026-12-10T14:32:06-03:00", a["hora_itau"])
        assertEquals("2026-12-10T14:32:06-03:00", a["hora_chegada"])
        assertEquals("Título com acento", a["titulo"])
        assertEquals("Pix recebido de R$ 10,00\ncom quebra\tde linha", a["texto"])
    }

    /** O mesmo arquivo é testado pelo script (script/test/regras.test.js): o que o app manda, o script aceita. */
    @Test fun `pedido igual ao exemplo comum com o script`() {
        val exemplo = File("../exemplos/pedido-app.json").readText().trim()
        val situacao = SituacaoEnvio(
            versaoSistema = "OS1.0.11.0.UNQMIXM",
            autoteste = SituacaoAutoteste(ultimoResultado = Autoteste.Resultado.PASSOU, ultimoResultadoMs = Apoio.HORA, passou = 1),
            contadores = mapOf(
                Contador.DESCARTADOS_SEGURANCA to 3, Contador.VALOR_ALTERADO to 1, Contador.REMASCARADOS to 2, Contador.RETIDOS to 1,
                Contador.REPETIDOS_IGNORADOS to 4, Contador.ITAU_VISTAS to 12, Contador.ITAU_SEM_TEXTO to 1,
                Contador.ITAU_RESUMO_IGNORADO to 2, Contador.PACOTES_PARECIDOS to 0,
            ),
        )
        assertEquals(exemplo, ContratoEnvio.montarPedido(Apoio.CHAVE, "0.3.0", 0, itens(1, 2), situacao))
    }

    @Test fun `lote vazio e o sinal de vida`() {
        val p = Json.ler(ContratoEnvio.montarPedido(Apoio.CHAVE, "0.3.0", 0, emptyList())) as Map<*, *>
        assertEquals(emptyList<Any>(), p["avisos"])
    }

    @Test fun `mais de 50 nao sai`() {
        assertFailsWith<IllegalArgumentException> {
            ContratoEnvio.montarPedido(Apoio.CHAVE, "0.3.0", 0, itens(*IntArray(51) { it + 1 }))
        }
    }

    @Test fun `aviso com dado sensivel nao sai mesmo se entrar na fila por fora`() {
        val quatro = "7" + "3".repeat(3)
        val item = ItemFila(aviso(1, "cartão final $quatro"), 1, Situacao.PENDENTE)
        assertFailsWith<IllegalStateException> { ContratoEnvio.montarPedido(Apoio.CHAVE, "0.3.0", 0, listOf(item)) }
    }

    @Test fun `le as respostas do script`() {
        val ok = ContratoEnvio.lerResposta(
            """{"ok":true,"versao_script":"0.2.0","resultados":[{"id":"a","situacao":"criado","gmail_id":"g1"},{"id":"b"}]}"""
        )
        assertEquals(ContratoEnvio.Resposta.Ok("0.2.0", listOf(ContratoEnvio.Resultado("a", "criado", "g1"))), ok)
        val erro = ContratoEnvio.lerResposta("""{"ok":false,"erro":"falha_gmail","resultados":[]}""")
        assertEquals(ContratoEnvio.Resposta.Erro("falha_gmail", emptyList()), erro)
        assertIs<ContratoEnvio.Resposta.Ilegivel>(ContratoEnvio.lerResposta("<html>Fazer login</html>"))
        assertIs<ContratoEnvio.Resposta.Ilegivel>(ContratoEnvio.lerResposta("""{"resultados":[]}"""))
        assertIs<ContratoEnvio.Resposta.Ilegivel>(ContratoEnvio.lerResposta(""))
    }
}
