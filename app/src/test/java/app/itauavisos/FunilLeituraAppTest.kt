package app.itauavisos

import android.app.Application
import android.app.Notification
import android.os.Bundle
import app.itauavisos.core.FormatoNotificacao
import app.itauavisos.core.MontadorDeAviso
import app.itauavisos.core.NotificacaoLida
import app.itauavisos.core.TextoAviso
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Plano de correções, itens 2 e 4: as notificações do Itaú em cada estilo viram aviso ou entram num contador, e o funil
 * só conta o que chega na hora. Textos inventados. O que o Itaú manda de verdade só se vê no celular.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FunilLeituraAppTest {
    private lateinit var app: Application
    private val hora = 1_796_923_925_000L

    @Before fun antes() {
        app = RuntimeEnvironment.getApplication()
        Caderno.recomecar()
        OuvinteItau.conectado = false
    }

    private fun construtor() = Notification.Builder(app, "avisos").setSmallIcon(android.R.drawable.ic_dialog_info)

    private fun lida(n: Notification, chave: String = "k") =
        OuvinteItau.lidaDe(chave, "com.itau", n, n.extras, hora + 500, hora)

    @Test fun `estilo lista - as linhas viram o texto do aviso`() {
        val n = construtor().setContentTitle("Itaú")
            .setStyle(Notification.InboxStyle().addLine("Pix recebido").addLine("R$ 10,00 de FULANO")).build()
        assertEquals("Pix recebido\nR$ 10,00 de FULANO", TextoAviso.escolherDe(lida(n)))
    }

    @Suppress("DEPRECATION")
    @Test fun `estilo mensagens - o texto de cada mensagem vira o texto do aviso`() {
        val n = construtor().setContentTitle("Itaú")
            .setStyle(Notification.MessagingStyle("Eu").addMessage("Compra de R$ 45,90", hora, "Itaú").addMessage("em PADARIA", hora, "Itaú")).build()
        assertEquals(listOf("Compra de R$ 45,90", "em PADARIA"), lida(n).mensagens)
        assertEquals("Compra de R$ 45,90\nem PADARIA", TextoAviso.escolherDe(lida(n)))
    }

    @Test fun `texto grande e curto continuam como antes`() {
        val n = construtor().setContentTitle("Compra aprovada").setContentText("Compra de R$ 4…")
            .setStyle(Notification.BigTextStyle().bigText("Compra de R$ 45,90 aprovada")).build()
        assertEquals("Compra de R$ 45,90 aprovada", TextoAviso.escolherDe(lida(n)))
    }

    @Test fun `so subtexto tambem vira texto, e resumo de grupo e reconhecido`() {
        val n = construtor().setContentTitle("Itaú").setSubText("só o subtexto").setGroupSummary(true).setGroup("g").build()
        val l = lida(n)
        assertEquals("só o subtexto", TextoAviso.escolherDe(l))
        assertTrue(l.ehResumoDeGrupo)
    }

    @Test fun `o funil conta ao vivo e nao conta na releitura da barra`() {
        val ouvinte = Robolectric.buildService(OuvinteItau::class.java).create().get()
        val formato = FormatoNotificacao.de("android.app.Notification\$InboxStyle", listOf("android.title"), false, "avisos")
        fun l(chave: String, titulo: String?, curto: String?, resumo: Boolean = false) =
            NotificacaoLida(chave, "com.itau", resumo, hora, hora + 500, titulo, curto, null)
        listOf(true, false).forEach { aoVivo ->
            ouvinte.receber(l("a", "Pix recebido", "R$ 10,00"), formato, aoVivo)
            ouvinte.receber(l("b", null, null), formato, aoVivo)
            ouvinte.receber(l("c", "3 avisos", "resumo", resumo = true), formato, aoVivo)
        }
        ouvinte.receber(null, formato, aoVivo = true)
        ouvinte.aguardarGravacoes()
        val r = Caderno.ler(app)
        // Ao vivo: aviso, sem texto, resumo, e a sem extras (conta como sem texto). A releitura não conta.
        assertEquals(4, r.itauVistas)
        assertEquals(2, r.itauSemTexto)
        assertEquals(1, r.itauResumoIgnorado)
        assertEquals(1, r.itensFila.size)
    }

    @Test fun `numero de cartao num campo novo nunca chega ao registro`() {
        val ouvinte = Robolectric.buildService(OuvinteItau::class.java).create().get()
        val formato = FormatoNotificacao.de("android.app.Notification\$InboxStyle", listOf("android.title"), false, "avisos")
        val grupos = listOf("4000", "0000", "0000", "0001").joinToString(" ")
        val lida = NotificacaoLida("m", "com.itau", false, hora, hora + 500, "Compra aprovada", null, null, linhas = listOf("Cartão $grupos"))
        ouvinte.receber(lida, formato, aoVivo = true)
        ouvinte.aguardarGravacoes()
        val aviso = Caderno.ler(app).itensFila.single().aviso
        assertFalse(aviso.texto.contains("0001"))
        assertEquals("Cartão ****", aviso.texto)
    }
}
