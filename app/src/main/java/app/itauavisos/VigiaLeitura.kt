package app.itauavisos

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import android.service.notification.NotificationListenerService
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import app.itauavisos.core.Autoteste
import app.itauavisos.core.Vigia
import java.util.concurrent.TimeUnit

/**
 * Vigia a cada 15 minutos (o menor intervalo do WorkManager): confere se a leitura dos avisos está
 * conectada e, se não estiver, pede ao Android para religar. Também religa o ícone fixo.
 */
object VigiaLeitura {
    private const val NOME = "vigia"

    fun agendar(ctx: Context) {
        val periodico = PeriodicWorkRequest.Builder(TrabalhoVigia::class.java, 15, TimeUnit.MINUTES).build()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(NOME, ExistingPeriodicWorkPolicy.KEEP, periodico)
        AutotesteDiario.agendar(ctx)
    }

    fun componente(ctx: Context) = ComponentName(ctx, OuvinteItau::class.java)

    fun acessoLigado(ctx: Context): Boolean {
        val ligados = Settings.Secure.getString(ctx.contentResolver, "enabled_notification_listeners") ?: return false
        val eu = componente(ctx)
        return ligados.split(':').any { ComponentName.unflattenFromString(it) == eu }
    }

    /** Uma conferência. Devolve o que foi feito, para os testes. No fim, redesenha o widget (estado e hora "conferido"). */
    fun conferir(ctx: Context, agoraMs: Long = System.currentTimeMillis()): Vigia.Acao =
        try {
            conferirLeitura(ctx, agoraMs)
        } finally {
            // À noite, uma vez: o que ficou sem categoria. Um erro aqui não pode atrapalhar o vigia.
            runCatching { Perguntas.lembrarSeForHora(ctx, agoraMs) }
            WidgetTela.atualizar(ctx, agoraMs)
        }

    private fun conferirLeitura(ctx: Context, agoraMs: Long): Vigia.Acao {
        IconeFixo.garantir(ctx)
        // Fecha o autoteste do dia, se passou do prazo, e confere versão do sistema e ajustes.
        val autotesteForcou = AutotesteDiario.concluir(ctx, agoraMs) == Autoteste.Resultado.FALHOU
        ConferirAjustes.conferir(ctx, agoraMs)
        // E3: script sem responder há mais de 24 horas -> notificação local.
        ConferirAjustes.conferirScriptSemResposta(ctx, agoraMs)
        val conectado = OuvinteItau.conectado
        val guarda = Caderno.guarda(ctx)
        val acesso = acessoLigado(ctx)
        val faltasAntes = guarda.mudar { it.anotarVigia(agoraMs, conectado, acesso) }
        val acao = Vigia.decidir(acesso, conectado, faltasAntes)
        // O autoteste acabou de forçar a reconexão nesta mesma passada: forçar de novo só derruba a
        // leitura outra vez. A próxima conferência, em 15 minutos, vê se ela voltou.
        if (autotesteForcou) return acao
        when (acao) {
            Vigia.Acao.PEDIR_RELIGAR -> pedirReligar(ctx)
            Vigia.Acao.FORCAR_RELIGAR -> forcarReligar(ctx)
            Vigia.Acao.NADA, Vigia.Acao.ACESSO_DESLIGADO -> return acao
        }
        guarda.mudar { it.anotarReligamento(agoraMs) }
        return acao
    }

    fun pedirReligar(ctx: Context) {
        try {
            NotificationListenerService.requestRebind(componente(ctx))
        } catch (e: RuntimeException) {
            // Sem acesso ou recusado pelo sistema: o próximo vigia tenta de novo, e a tela mostra.
        }
    }

    /** Desliga e liga o serviço de leitura do app; a HyperOS costuma religar a leitura depois disso. */
    fun forcarReligar(ctx: Context) {
        val pm = ctx.packageManager
        val c = componente(ctx)
        try {
            pm.setComponentEnabledSetting(c, PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
            pm.setComponentEnabledSetting(c, PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
        } catch (e: RuntimeException) {
            // Sem efeito; o pedido abaixo ainda vale.
        }
        pedirReligar(ctx)
    }

    /** O que roda quando o app volta: depois de reiniciar o celular ou de atualizar o app. */
    fun religarTudo(ctx: Context) {
        IconeFixo.garantir(ctx)
        agendar(ctx)
        // Depois de uma atualização do sistema o celular sempre reinicia: é aqui que ela costuma ser vista.
        ConferirAjustes.conferir(ctx)
        Envio.garantirSinalDeVida(ctx)
        Envio.pedirSeFalta(ctx)
        WidgetTela.atualizar(ctx)
    }
}

class TrabalhoVigia(ctx: Context, params: WorkerParameters) : Worker(ctx, params) {
    override fun doWork(): Result {
        VigiaLeitura.conferir(applicationContext)
        return Result.success()
    }
}

/** Celular ligado de novo ou app atualizado pelo ADB: religa o ícone fixo e o vigia e confere os ajustes. */
class AoReiniciar : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> VigiaLeitura.religarTudo(ctx)
        }
    }
}
