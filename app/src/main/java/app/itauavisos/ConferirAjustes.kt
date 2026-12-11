package app.itauavisos

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import app.itauavisos.core.ConferenciaAjustes

/**
 * Depois de cada atualização do sistema, e a cada conferência do vigia: percebe se a versão do sistema
 * mudou e se o app perdeu o acesso a notificações ou a liberação de bateria do Android. Nesses casos
 * mostra um aviso no celular que abre a tela de conferência. Quando um ajuste cai, pede um envio na hora:
 * a situação vai junto e o script cria o e-mail de alerta.
 */
object ConferirAjustes {
    const val CANAL = "alertas"
    const val ID_NOTIFICACAO = 3

    fun versaoAtual(): String = Build.FINGERPRINT.orEmpty()

    /** Devolve o texto do aviso mostrado, ou null se não havia o que avisar. */
    fun conferir(ctx: Context, agoraMs: Long = System.currentTimeMillis(), versao: String = versaoAtual()): String? {
        val acesso = VigiaLeitura.acessoLigado(ctx)
        val bateria = IconeFixo.semOtimizacaoDeBateria(ctx)
        val (mudou, perdidos) = Caderno.guarda(ctx).mudar { r ->
            r.anotarVersaoSistema(versao, agoraMs) to r.anotarAjustes(acesso, bateria, agoraMs)
        }
        if (perdidos.isNotEmpty()) Envio.pedir(ctx, sinal = true)
        val texto = ConferenciaAjustes.mensagem(mudou, perdidos) ?: return null
        avisar(ctx, texto)
        return texto
    }

    /** O Isaac conferiu tudo na tela: some o aviso e a tela para de pedir. */
    fun marcarConferido(ctx: Context, agoraMs: Long = System.currentTimeMillis()) {
        Caderno.guarda(ctx).mudar { it.marcarConferido(agoraMs) }
        gerente(ctx).cancel(ID_NOTIFICACAO)
    }

    fun criarCanal(ctx: Context) {
        val canal = NotificationChannel(CANAL, "Alertas da leitura", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Avisa quando o sistema do celular foi atualizado ou quando o app perdeu um ajuste necessário para ler os avisos."
        }
        gerente(ctx).createNotificationChannel(canal)
    }

    private fun avisar(ctx: Context, texto: String) {
        criarCanal(ctx)
        // Com o app em segundo plano o Android não deixa abrir uma tela sozinho; o aviso abre ao toque.
        val abrir = PendingIntent.getActivity(
            ctx, 1, Intent(ctx, TelaConferencia::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = Notification.Builder(ctx, CANAL)
            .setSmallIcon(R.drawable.ic_aviso)
            .setContentTitle("Confira os ajustes da leitura dos avisos")
            .setContentText(texto)
            .setStyle(Notification.BigTextStyle().bigText(texto))
            .setContentIntent(abrir)
            .setAutoCancel(true)
            .setCategory(Notification.CATEGORY_STATUS)
            .build()
        gerente(ctx).notify(ID_NOTIFICACAO, n)
    }

    private fun gerente(ctx: Context) = ctx.getSystemService(NotificationManager::class.java)
}
