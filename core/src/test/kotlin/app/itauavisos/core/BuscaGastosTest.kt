package app.itauavisos.core

import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import java.io.File
import java.io.IOException
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class BuscaGastosTest {
    private val servidor = MockWebServer()
    private val exemplo = File("../exemplos/resposta-consulta.json").readText().trim()
    private val pedidoExemplo = File("../exemplos/consulta-app.json").readText().trim()

    @AfterTest fun fechar() = servidor.close()

    /** Como o Apps Script: o POST recebe 302 e a resposta vem no GET do outro endereço. */
    private fun comoOGoogle(resposta: String, recebidos: MutableList<String> = mutableListOf()) {
        servidor.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when {
                request.method == "POST" && request.target == "/macros/s/x/exec" -> {
                    recebidos += request.body!!.utf8()
                    MockResponse.Builder().code(302).setHeader("Location", "/macros/echo?user_content_key=abc").build()
                }
                request.method == "GET" && request.target.startsWith("/macros/echo") ->
                    MockResponse.Builder().setHeader("Content-Type", "application/json").body(resposta).build()
                else -> MockResponse.Builder().code(405).build()
            }
        }
        servidor.start()
    }

    private fun busca() = BuscaGastos(TransporteOkHttp(servidor.url("/macros/s/x/exec").toString()), Apoio.CHAVE)

    @Test fun `a consulta atravessa o redirecionamento do Google como o envio`() {
        val recebidos = mutableListOf<String>()
        comoOGoogle(exemplo, recebidos)
        val r = assertIs<BuscaGastos.Resultado.Novo>(busca().buscar())
        assertEquals("2027-01", r.gastos.mesAtual)
        assertEquals(listOf(pedidoExemplo), recebidos, "o POST leva o pedido do exemplo comum com o script")
        val post = servidor.takeRequest()
        assertEquals("POST", post.method)
        val get = servidor.takeRequest()
        assertEquals("GET", get.method)
        assertEquals(0L, get.bodySize)
        assertEquals(2, servidor.requestCount, "só o endereço do script: um POST e um GET")
    }

    @Test fun `erro do script chega com o codigo`() {
        comoOGoogle("""{"ok":false,"erro":"chave_invalida"}""")
        assertEquals(BuscaGastos.Resultado.ErroDoScript("chave_invalida"), busca().buscar())
    }

    @Test fun `script antigo que nao conhece a consulta pede para atualizar o script`() {
        comoOGoogle("""{"ok":false,"erro":"formato_invalido"}""")
        assertEquals(BuscaGastos.Resultado.ScriptAntigo, busca().buscar())
    }

    @Test fun `pagina de login do Google e resposta ilegivel`() {
        comoOGoogle("<html><body>Entre na sua conta Google</body></html>")
        assertEquals(BuscaGastos.Resultado.Ilegivel, busca().buscar())
    }

    @Test fun `formato novo pede para atualizar o app`() {
        comoOGoogle(exemplo.replace("\"formato\":1,", "\"formato\":2,"))
        assertEquals(BuscaGastos.Resultado.AppAntigo, busca().buscar())
    }

    @Test fun `erro HTTP e rede caida viram sem rede, sem derrubar`() {
        servidor.enqueue(MockResponse.Builder().code(500).body("erro").build())
        servidor.start()
        assertEquals(BuscaGastos.Resultado.SemRede, busca().buscar())
        val queFalha = Transporte { throw IOException("sem rede (simulado)") }
        assertEquals(BuscaGastos.Resultado.SemRede, BuscaGastos(queFalha, Apoio.CHAVE).buscar())
    }

    @Test fun `o resultado nunca carrega o corpo da resposta`() {
        comoOGoogle("""{"ok":false,"erro":"sem_dados","extra":"SEGREDO-NO-CORPO"}""")
        assertTrue(!busca().buscar().toString().contains("SEGREDO-NO-CORPO"))
    }
}
