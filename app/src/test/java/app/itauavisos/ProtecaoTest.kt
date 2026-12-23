package app.itauavisos

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import app.itauavisos.core.Autoteste
import app.itauavisos.core.FormatoNotificacao
import app.itauavisos.core.NotificacaoLida
import app.itauavisos.core.Vigia.Acao
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Cada gatilho da proteção contra o desligamento (tarefa 3.3), sem celular. O que só se prova no
 * Redmi (a HyperOS respeitar o ícone, o pedido de religar funcionar de verdade) fica para a tarefa 3.5.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ProtecaoTest {
    private lateinit var app: Application

    @Before fun antes() {
        app = RuntimeEnvironment.getApplication()
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        Caderno.recomecar()
        Livro.recomecar()
        OuvinteItau.conectado = false
    }

    private fun ligarAcesso() {
        Settings.Secure.putString(
            app.contentResolver, "enabled_notification_listeners",
            ComponentName(app, OuvinteItau::class.java).flattenToString(),
        )
    }

    private fun servicoIniciado(): String? = shadowOf(app).nextStartedService?.component?.className

    private fun vigiaAgendado() =
        WorkManager.getInstance(app).getWorkInfosForUniqueWork("vigia").get().size == 1

    @Test fun `celular reiniciado religa o icone e agenda o vigia`() {
        AoReiniciar().onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))
        assertEquals(ServicoFixo::class.java.name, servicoIniciado())
        assertTrue(vigiaAgendado())
    }

    @Test fun `app atualizado pelo ADB tambem religa`() {
        AoReiniciar().onReceive(app, Intent(Intent.ACTION_MY_PACKAGE_REPLACED))
        assertEquals(ServicoFixo::class.java.name, servicoIniciado())
        assertTrue(vigiaAgendado())
    }

    @Test fun `outro aviso do sistema nao faz nada`() {
        AoReiniciar().onReceive(app, Intent(Intent.ACTION_TIME_CHANGED))
        assertNull(servicoIniciado())
    }

    @Test fun `com o icone desligado pelo Isaac nada e ligado`() {
        IconeFixo.definir(app, false)
        AoReiniciar().onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))
        assertNull(servicoIniciado())
        assertTrue(vigiaAgendado())
    }

    @Test fun `o icone fica em primeiro plano, fixo e sem som`() {
        val servico = Robolectric.buildService(ServicoFixo::class.java).create().startCommand(0, 1).get()
        val sombra = shadowOf(servico)
        assertFalse(sombra.isForegroundStopped)
        val n = sombra.lastForegroundNotification
        assertEquals(IconeFixo.CANAL, n.channelId)
        assertTrue(n.flags and Notification.FLAG_ONGOING_EVENT != 0)
        val canal = app.getSystemService(NotificationManager::class.java).getNotificationChannel(IconeFixo.CANAL)
        assertEquals(NotificationManager.IMPORTANCE_LOW, canal.importance)
        assertNull(canal.sound)
    }

    @Test fun `servico com o icone desligado entra em primeiro plano antes de se encerrar`() {
        IconeFixo.definir(app, false)
        val servico = Robolectric.buildService(ServicoFixo::class.java).create().startCommand(0, 1).get()
        val sombra = shadowOf(servico)
        // Saiu do primeiro plano (só depois de ter entrado, como o Android exige após startForegroundService)
        // e tirou o ícone da barra.
        assertTrue(sombra.isForegroundStopped)
        assertNull(sombra.lastForegroundNotification)
        assertTrue(sombra.isStoppedBySelf)
    }

    @Test fun `a primeira tela pede a permissao do icone uma vez, e nao de novo ao voltar`() {
        val controle = Robolectric.buildActivity(TelaGastos::class.java).setup()
        val primeiro = shadowOf(controle.get()).lastRequestedPermission
        assertEquals(listOf(android.Manifest.permission.POST_NOTIFICATIONS), primeiro.requestedPermissions.toList())
        // A janela de permissão pausa a tela e a devolve; isso não pode pedir de novo.
        controle.pause().resume()
        assertTrue(primeiro === shadowOf(controle.get()).lastRequestedPermission)
    }

    @Test fun `vigia com a leitura conectada nao mexe em nada`() {
        ligarAcesso()
        OuvinteItau.conectado = true
        assertEquals(Acao.NADA, VigiaLeitura.conferir(app, 1_000))
        assertEquals(0, Caderno.ler(app).vigia.religamentos)
        assertEquals(1_000L, Caderno.ler(app).vigia.ultimaMs)
    }

    @Test fun `vigia pede para religar e, se faltar de novo, forca`() {
        ligarAcesso()
        assertEquals(Acao.PEDIR_RELIGAR, VigiaLeitura.conferir(app, 1_000))
        assertEquals(Acao.FORCAR_RELIGAR, VigiaLeitura.conferir(app, 2_000))
        val v = Caderno.ler(app).vigia
        assertEquals(2, v.religamentos)
        assertEquals(2, v.faltasSeguidas)
        // Depois de forçar, o serviço de leitura continua ligado.
        val estado = app.packageManager.getComponentEnabledSetting(ComponentName(app, OuvinteItau::class.java))
        assertEquals(PackageManager.COMPONENT_ENABLED_STATE_ENABLED, estado)
        // A leitura voltou: as faltas zeram.
        OuvinteItau.conectado = true
        assertEquals(Acao.NADA, VigiaLeitura.conferir(app, 3_000))
        assertEquals(0, Caderno.ler(app).vigia.faltasSeguidas)
    }

    @Test fun `vigia sem o acesso as notificacoes so anota`() {
        assertEquals(Acao.ACESSO_DESLIGADO, VigiaLeitura.conferir(app, 1_000))
        assertEquals(Acao.ACESSO_DESLIGADO, VigiaLeitura.conferir(app, 2_000))
        assertEquals(0, Caderno.ler(app).vigia.religamentos)
        // Quando o Isaac religar o acesso, o vigia começa pedindo, sem forçar.
        assertEquals(0, Caderno.ler(app).vigia.faltasSeguidas)
        ligarAcesso()
        assertEquals(Acao.PEDIR_RELIGAR, VigiaLeitura.conferir(app, 3_000))
    }

    @Test fun `vigia tambem religa o icone fixo`() {
        ligarAcesso()
        OuvinteItau.conectado = true
        VigiaLeitura.conferir(app, 1_000)
        assertEquals(ServicoFixo::class.java.name, servicoIniciado())
    }

    @Test fun `formato da notificacao do Itau guarda so nomes, nunca titulo, texto ou valores`() {
        val segredo = "CONTEUDO-INVENTADO-DO-AVISO"
        val n = Notification.Builder(app, "canal_avisos")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Titulo $segredo")
            .setContentText("Texto $segredo")
            .setStyle(Notification.BigTextStyle().bigText("Texto grande $segredo"))
            .build()
        n.extras.putString("chave.personalizada", "Valor $segredo")
        val formato = OuvinteItau.formatoDe(n)
        assertEquals("BigTextStyle", formato.template)
        assertEquals("canal_avisos", formato.canal)
        assertTrue(formato.chaves.contains("android.title"))
        assertTrue(formato.chaves.contains("chave.personalizada"))
        Caderno.anotarFormato(app, formato, 1_000)
        val guardado = Caderno.ler(app)
        assertEquals(1, guardado.formatos.size)
        assertFalse(guardado.paraTexto().contains(segredo))
        val arquivo = java.io.File(app.filesDir, "avisos.txt").readText()
        assertFalse(arquivo.contains(segredo))
        assertFalse(formato.toString().contains(segredo))
    }

    @Test fun `50 notificacoes seguidas sao todas gravadas, na ordem, fora da thread principal`() {
        val ouvinte = Robolectric.buildService(OuvinteItau::class.java).create().get()
        val hora = 1_796_923_925_000L
        val formato = FormatoNotificacao.de("android.app.Notification\$BigTextStyle", listOf("android.title"), false, "avisos")
        for (i in 1..50) {
            val lida = NotificacaoLida(
                chave = "k$i", pacote = "com.itau", ehResumoDeGrupo = false,
                horaItauMs = hora + i * 1000L, horaChegadaMs = hora + i * 1000L + 500,
                titulo = "Compra aprovada", textoCurto = "Compra numero $i de R$ 10,00", textoExpandido = null,
            )
            ouvinte.receber(lida, formato, aoVivo = false)
        }
        ouvinte.aguardarGravacoes()
        val fila = Caderno.ler(app).itensFila
        assertEquals(50, fila.size)
        assertEquals((1L..50L).toList(), fila.map { it.sequencia })
        assertEquals((1..50).map { "Compra numero $it de R$ 10,00" }, fila.map { it.aviso.texto })
        assertEquals("gravador-avisos", ouvinte.threadDaUltimaGravacao)
        assertEquals(50, Caderno.ler(app).formatos.single().vezes)
    }

    @Test fun `notificacao de autoteste vista pela leitura e anotada fora da thread principal`() {
        val ouvinte = Robolectric.buildService(OuvinteItau::class.java).create().get()
        Caderno.guarda(app).mudar { it.iniciarAutoteste(1_000) }
        val extras = Bundle().apply { putLong(AutotesteDiario.EXTRA_MARCA, 1_000L) }
        assertFalse(ouvinte.verAutoteste("com.itau", AutotesteDiario.TAG, extras))
        assertTrue(ouvinte.verAutoteste(app.packageName, AutotesteDiario.TAG, extras))
        ouvinte.aguardarGravacoes()
        assertEquals(Autoteste.Resultado.PASSOU, Caderno.ler(app).autoteste.ultimoResultado)
        assertEquals("gravador-avisos", ouvinte.threadDaUltimaGravacao)
    }

    @Test fun `aviso de seguranca conta uma vez ao chegar e nao de novo na releitura da barra`() {
        val ouvinte = Robolectric.buildService(OuvinteItau::class.java).create().get()
        val formato = FormatoNotificacao.de("android.app.Notification\$BigTextStyle", listOf("android.title"), false, "avisos")
        val lida = NotificacaoLida(
            chave = "seg1", pacote = "com.itau", ehResumoDeGrupo = false,
            horaItauMs = 1_796_923_925_000L, horaChegadaMs = 1_796_923_925_500L,
            titulo = "Itaú", textoCurto = "Seu código de verificação Itaú é 482913.", textoExpandido = null,
        )
        ouvinte.receber(lida, formato, aoVivo = true)
        ouvinte.receber(lida, formato, aoVivo = false)
        ouvinte.receber(lida, formato, aoVivo = false)
        ouvinte.aguardarGravacoes()
        val r = Caderno.ler(app)
        assertEquals(1, r.descartadosSeguranca)
        assertEquals(0, r.itensFila.size)
    }
}
