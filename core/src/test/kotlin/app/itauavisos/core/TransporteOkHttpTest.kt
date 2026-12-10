package app.itauavisos.core

import app.itauavisos.core.Apoio.aviso
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import java.io.IOException
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class TransporteOkHttpTest {
    private val servidor = MockWebServer()

    @AfterTest fun fechar() = servidor.shutdown()

    /** Como o Apps Script: o POST recebe 302 e a resposta vem no GET do outro endereço. */
    private fun comoOGoogle(script: ScriptFalso) {
        servidor.dispatcher = object : Dispatcher() {
            var ultimaResposta = ""
            override fun dispatch(request: RecordedRequest): MockResponse = when {
                request.method == "POST" && request.path == "/macros/s/x/exec" -> {
                    ultimaResposta = script.enviar(request.body.readUtf8())
                    MockResponse().setResponseCode(302).setHeader("Location", "/macros/echo?user_content_key=abc")
                }
                request.method == "GET" && request.path!!.startsWith("/macros/echo") ->
                    MockResponse().setHeader("Content-Type", "application/json").setBody(ultimaResposta)
                else -> MockResponse().setResponseCode(405)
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
        assertEquals("application/json; charset=utf-8", post.getHeader("Content-Type"))
        val get = servidor.takeRequest()
        assertEquals("GET", get.method)
        assertEquals(0L, get.bodySize)
    }

    @Test fun `erro HTTP vira falha de rede e o aviso fica`() {
        servidor.enqueue(MockResponse().setResponseCode(500).setBody("erro"))
        servidor.start()
        val t = TransporteOkHttp(servidor.url("/macros/s/x/exec").toString())
        assertFailsWith<IOException> { t.enviar("{}") }
    }
}
