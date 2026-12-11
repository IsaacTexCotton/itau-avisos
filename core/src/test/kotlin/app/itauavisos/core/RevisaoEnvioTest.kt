package app.itauavisos.core

import app.itauavisos.core.Apoio.aviso
import java.io.File
import java.nio.file.Files
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Revisão de 10/12/2026 do envio (app 0.3.0). Os testes A e B falhavam no código 422508d;
 * os dois últimos já passavam (suspeitas que não se confirmaram) e ficam como proteção.
 */
class RevisaoEnvioTest {
    private val hora = Apoio.HORA
    private val montador = MontadorDeAviso()
    // Mesmo padrão de hora que o script aceita (script/src/Regras.js, PADRAO_HORA).
    private val horaDoScript = Regex("^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d+)?([+-]\\d{2}:\\d{2}|Z)$")

    private fun notif(quando: Long?, chegada: Long, postagem: Long? = hora - 2_000) =
        NotificacaoLida("0|com.itau|7|null|10123", "com.itau", false, quando, chegada, "Pix recebido", "Você recebeu R$ 10,00", null, postagem)

    // Achado A
    @Test fun `A - sem hora do Itau, a releitura da mesma notificacao gera o mesmo id`() {
        val primeira = montador.montar(notif(null, hora))!!
        val releitura = montador.montar(notif(null, hora + 3_600_000))!! // lida de novo uma hora depois, ao religar
        assertEquals(primeira.id, releitura.id)
    }

    @Test fun `A - sem hora do Itau, a hora do aviso e a da postagem no Android`() {
        assertEquals(hora - 2_000, montador.montar(notif(null, hora))!!.horaItauMs)
        assertEquals(hora, montador.montar(notif(null, hora, postagem = null))!!.horaItauMs)
    }

    // Achado B
    @Test fun `B - aviso com hora absurda sai numa hora que o script aceita`() {
        val a = montador.montar(notif(Long.MAX_VALUE, hora))!!
        val reg = RegistroAvisos().apply { guardar(a) }
        val p = Json.ler(ContratoEnvio.montarPedido(Apoio.CHAVE, "0.3.0", 0, reg.itensFila)) as Map<*, *>
        val h = ((p["avisos"] as List<*>)[0] as Map<*, *>)["hora_itau"] as String
        assertTrue(horaDoScript.matches(h), "hora enviada: $h")
    }

    @Test fun `B - hora do Itau valida continua sendo usada`() {
        assertEquals(hora - 60_000, montador.montar(notif(hora - 60_000, hora))!!.horaItauMs)
        assertEquals(hora - 2_000, montador.montar(notif(0L + 1, hora))!!.horaItauMs) // 1970: absurda
    }

    @Test fun `B - um aviso recusado pelo script nao trava os avisos seguintes`() {
        val script = object : Transporte {
            val criados = HashSet<String>()
            override fun enviar(corpo: String): String {
                val avisos = (Json.ler(corpo) as Map<*, *>)["avisos"] as List<*>
                if (avisos.any { !horaDoScript.matches((it as Map<*, *>)["hora_itau"] as String) }) {
                    return """{"ok":false,"erro":"formato_invalido"}"""
                }
                return """{"ok":true,"resultados":[""" + avisos.joinToString(",") {
                    val id = (it as Map<*, *>)["id"] as String; criados.add(id)
                    """{"id":"$id","situacao":"criado","gmail_id":"g$id"}"""
                } + "]}"
            }
        }
        val g = RegistroNaMemoria()
        g.mudar { it.guardar(montador.montar(notif(Long.MAX_VALUE, hora))!!) }
        Entregador(script, "0.3.0").enviar(g, Apoio.CHAVE)
        // Chega um Pix normal depois.
        g.mudar { it.guardar(aviso(2)) }
        Entregador(script, "0.3.0").enviar(g, Apoio.CHAVE)
        assertTrue(Apoio.id(2) in script.criados, "o Pix normal ficou preso na fila")
    }

    // Achado C: um envio substituído por outro para antes do lote seguinte, sem perder o que já mandou.
    @Test fun `C - envio que deve parar termina o lote atual e nao comeca outro`() {
        val g = RegistroNaMemoria()
        g.mudar { r -> (1..120).forEach { r.guardar(aviso(it)) } }
        val script = ScriptFalso()
        var lotes = 0
        val contando = Transporte { corpo -> lotes++; script.enviar(corpo) }
        val r = Entregador(contando, "0.3.0").enviar(g, Apoio.CHAVE) { lotes >= 1 }
        assertEquals(Entregador.Resultado.TENTAR_DEPOIS, r)
        assertEquals(1, lotes)
        assertEquals(70, g.ler().totalPendentes) // os 50 do primeiro lote ficaram marcados como entregues
    }

    // Possível achado: dois envios ao mesmo tempo (ex.: o sinal de vida e um aviso novo) duplicam ou perdem avisos?
    @Test fun `dois envios ao mesmo tempo nao duplicam nem perdem`() {
        val pasta = Files.createTempDirectory("conc").toFile()
        val g = ArquivoRegistro(File(pasta, "avisos.txt"))
        g.mudar { r -> (1..120).forEach { r.guardar(aviso(it)) } }
        val script = ScriptFalso()
        val comTrava = Transporte { corpo -> synchronized(script) { Thread.sleep(5); script.enviar(corpo) } } // como o LockService
        val t = (1..3).map { thread { Entregador(comTrava, "0.3.0").enviar(g, Apoio.CHAVE) } }
        t.forEach { it.join() }
        assertEquals(0, g.ler().totalPendentes)
        assertEquals(120, script.criados.size) // um e-mail por aviso, nenhum a mais
    }

    // Possível achado: a chave vai junto no redirecionamento do Google?
    @Test fun `a chave nao vai no pedido do redirecionamento`() {
        val servidor = mockwebserver3.MockWebServer()
        servidor.enqueue(mockwebserver3.MockResponse.Builder().code(302).setHeader("Location", "/echo?k=1").build())
        servidor.enqueue(mockwebserver3.MockResponse.Builder().body("""{"ok":true,"resultados":[]}""").build())
        servidor.start()
        TransporteOkHttp(servidor.url("/exec").toString()).enviar(ContratoEnvio.montarPedido(Apoio.CHAVE, "0.3.0", 0, emptyList()))
        servidor.takeRequest()
        val get = servidor.takeRequest()
        val tudo = get.method + " " + get.target + "\n" + get.headers.toString() + (get.body?.utf8() ?: "")
        assertTrue(Apoio.CHAVE !in tudo)
        servidor.close()
    }
}
