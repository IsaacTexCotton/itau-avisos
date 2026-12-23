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
        Livro.recomecar()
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
    @Test fun `estilo mensagens - o texto vira so a ultima mensagem, sem repetir o historico`() {
        val n = construtor().setContentTitle("Itaú")
            .setStyle(Notification.MessagingStyle("Eu").addMessage("Compra de R$ 45,90", hora, "Itaú").addMessage("em PADARIA", hora, "Itaú")).build()
        assertEquals(listOf("Compra de R$ 45,90", "em PADARIA"), lida(n).mensagens)
        assertEquals("em PADARIA", TextoAviso.escolherDe(lida(n)))
    }

    // R-7: uma linha nula na lista não derruba as outras.
    @Suppress("UNCHECKED_CAST")
    @Test fun `estilo lista com uma linha nula mantem as outras`() {
        val n = construtor().setContentTitle("Itaú").build()
        n.extras.putCharSequenceArray(Notification.EXTRA_TEXT_LINES, arrayOf<CharSequence?>("Pix recebido", null, "R$ 10,00 de FULANO") as Array<CharSequence>)
        assertEquals(listOf("Pix recebido", "", "R$ 10,00 de FULANO"), lida(n).linhas)
        assertEquals("Pix recebido\nR$ 10,00 de FULANO", TextoAviso.escolherDe(lida(n)))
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

    // --- Item 5: pacote parecido ---

    private fun avisoDe(texto: String) = construtor().setContentTitle("Compra aprovada").setContentText(texto).build()

    @Test fun `pacote parecido sem o toque so anota o nome e nada e lido`() {
        val ouvinte = Robolectric.buildService(OuvinteItau::class.java).create().get()
        ouvinte.tratarNotificacao("com.itau.teste", "k1", avisoDe("Texto de teste"), hora, aoVivo = true)
        ouvinte.aguardarGravacoes()
        val r = Caderno.ler(app)
        assertEquals(setOf("com.itau.teste"), r.pacotesParecidosPendentes)
        assertEquals(0, r.itensFila.size)
        assertEquals(0, r.itauVistas)
        assertTrue(r.formatos.isEmpty())
    }

    @Test fun `o primeiro parecido sem aviso do esperado mostra a notificacao local, uma vez so`() {
        val ouvinte = Robolectric.buildService(OuvinteItau::class.java).create().get()
        val nm = app.getSystemService(android.app.NotificationManager::class.java)
        ouvinte.tratarNotificacao("com.itau.teste", "k1", avisoDe("Texto de teste"), hora, aoVivo = true)
        ouvinte.aguardarGravacoes()
        assertEquals(listOf(ConferirAjustes.ID_PACOTE_PARECIDO), nm.activeNotifications.map { it.id })
        nm.cancel(ConferirAjustes.ID_PACOTE_PARECIDO)
        ouvinte.tratarNotificacao("com.itau.teste", "k2", avisoDe("Outro texto"), hora, aoVivo = true)
        ouvinte.aguardarGravacoes()
        assertTrue(nm.activeNotifications.isEmpty())
    }

    @Test fun `depois do toque o pacote parecido passa a ser lido e o aviso some`() {
        val ouvinte = Robolectric.buildService(OuvinteItau::class.java).create().get()
        val nm = app.getSystemService(android.app.NotificationManager::class.java)
        ouvinte.tratarNotificacao("com.itau.teste", "k1", avisoDe("Texto de teste"), hora, aoVivo = true)
        ouvinte.aguardarGravacoes()
        assertTrue(ConferirAjustes.usarPacoteComoItau(app, "com.itau.teste"))
        assertTrue(nm.activeNotifications.isEmpty())
        ouvinte.tratarNotificacao("com.itau.teste", "k3", avisoDe("Compra de R$ 45,90"), hora, aoVivo = true)
        ouvinte.tratarNotificacao("com.itau.outro", "k4", avisoDe("Texto de outro app"), hora, aoVivo = true)
        ouvinte.aguardarGravacoes()
        val r = Caderno.ler(app)
        val aviso = r.itensFila.single().aviso
        assertEquals("com.itau.teste", aviso.origem)
        assertEquals("Compra de R$ 45,90", aviso.texto)
        assertEquals(1, r.itauVistas)
        assertEquals(setOf("com.itau.outro"), r.pacotesParecidosPendentes)
    }

    @Test fun `o toque num pacote que o app nunca viu nao faz nada`() {
        assertFalse(ConferirAjustes.usarPacoteComoItau(app, "com.itau.inventado"))
        assertTrue(Caderno.ler(app).pacotesConfirmados.isEmpty())
    }

    @Test fun `sem parecido nenhum a notificacao local nao aparece`() {
        assertFalse(ConferirAjustes.avisarPacoteParecido(app))
    }
}
