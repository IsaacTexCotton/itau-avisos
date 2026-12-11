package app.itauavisos.core

import app.itauavisos.core.Apoio.aviso
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import java.io.IOException
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class TransporteOkHttpTest {
    private val servidor = MockWebServer()

    @AfterTest fun fechar() = servidor.close()

    /** Como o Apps Script: o POST recebe 302 e a resposta vem no GET do outro endereço. */
    private fun comoOGoogle(script: ScriptFalso) {
        servidor.dispatcher = object : Dispatcher() {
            var ultimaResposta = ""
            override fun dispatch(request: RecordedRequest): MockResponse = when {
                request.method == "POST" && request.target == "/macros/s/x/exec" -> {
                    ultimaResposta = script.enviar(request.body!!.utf8())
                    MockResponse.Builder().code(302).setHeader("Location", "/macros/echo?user_content_key=abc").build()
                }
                request.method == "GET" && request.target.startsWith("/macros/echo") ->
                    MockResponse.Builder().setHeader("Content-Type", "application/json").body(ultimaResposta).build()
                else -> MockResponse.Builder().code(405).build()
            }
        }
        servidor.start()
    }

    @Test fun `segue o redirecionamento com GET e le a resposta`() {
        val script = ScriptFalso()
        comoOGoogle(script)
        val g = RegistroNaMemoria().apply { mudar { it.guardar(aviso(1)) } }
        val t = TransporteOkHttp(servidor.url("/macros/s/x/exec").toString())
        assertEquals(Entregador.Resultado.TUDO_ENTREGUE, Entregador(t, "0.3.0").enviar(g, Apoio.CHAVE))
        assertEquals(0, g.registro.totalPendentes)

        val post = servidor.takeRequest()
        assertEquals("POST", post.method)
        assertEquals("application/json; charset=utf-8", post.headers["Content-Type"])
        val get = servidor.takeRequest()
        assertEquals("GET", get.method)
        assertEquals(0L, get.bodySize)
    }

    @Test fun `erro HTTP vira falha de rede e o aviso fica`() {
        servidor.enqueue(MockResponse.Builder().code(500).body("erro").build())
        servidor.start()
        val t = TransporteOkHttp(servidor.url("/macros/s/x/exec").toString())
        assertFailsWith<IOException> { t.enviar("{}") }
    }
}
