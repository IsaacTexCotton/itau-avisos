package app.itauavisos

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import app.itauavisos.core.AlertaLocal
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
    const val ID_SEM_RESPOSTA = 4
    const val ID_PACOTE_PARECIDO = 5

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

    /**
     * E3: se o script não responde há mais de 24 horas, mostra uma notificação local no canal "alertas" (no máximo
     * uma por dia). O caminho do e-mail pode estar quebrado, e aí o alerta do script nunca chegaria. Quando o script
     * volta a responder, a notificação some. Devolve true se mostrou.
     */
    fun conferirScriptSemResposta(ctx: Context, agoraMs: Long = System.currentTimeMillis()): Boolean {
        val guarda = Caderno.guarda(ctx)
        val configurado = Configuracao.configurado(ctx)
        val deve = guarda.mudar { r ->
            val sem = AlertaLocal.deveNotificar(r, configurado, agoraMs)
            if (sem) r.anotarAlertaLocal(agoraMs)
            sem
        }
        if (!deve) {
            if (!AlertaLocal.semResposta(guarda.ler(), configurado, agoraMs)) gerente(ctx).cancel(ID_SEM_RESPOSTA)
            return false
        }
        criarCanal(ctx)
        val abrir = PendingIntent.getActivity(
            ctx, 2, Intent(ctx, TelaDiagnostico::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val texto = "O script não responde há mais de ${AlertaLocal.HORAS_SEM_RESPOSTA} horas. " +
            "Os avisos continuam guardados no celular. Abra o diagnóstico para ver o motivo."
        val n = Notification.Builder(ctx, CANAL)
            .setSmallIcon(R.drawable.ic_canhoto_notificacao)
            .setContentTitle("Os avisos não estão chegando ao Gmail")
            .setContentText(texto)
            .setStyle(Notification.BigTextStyle().bigText(texto))
            .setContentIntent(abrir)
            .setAutoCancel(true)
            .setCategory(Notification.CATEGORY_STATUS)
            .build()
        gerente(ctx).notify(ID_SEM_RESPOSTA, n)
        return true
    }

    /**
     * Plano, item 5: o app viu um app "itau" com outro nome. Se ainda não chegou nenhum aviso do esperado, mostra uma
     * notificação local (canal "alertas") que abre o diagnóstico, onde está o botão de confirmar. Devolve true se mostrou.
     */
    fun avisarPacoteParecido(ctx: Context): Boolean {
        val r = Caderno.ler(ctx)
        if (!r.semSinalDoItauEsperado) return false
        criarCanal(ctx)
        val abrir = PendingIntent.getActivity(
            ctx, 3, Intent(ctx, TelaDiagnostico::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val texto = "Vi um app do Itaú com outro nome, e nenhum aviso do app esperado. " +
            "Toque para ver e, se for o app do banco, confirmar."
        val n = Notification.Builder(ctx, CANAL)
            .setSmallIcon(R.drawable.ic_canhoto_notificacao)
            .setContentTitle("Vi um app do Itaú com outro nome")
            .setContentText(texto)
            .setStyle(Notification.BigTextStyle().bigText(texto))
            .setContentIntent(abrir)
            .setAutoCancel(true)
            .setCategory(Notification.CATEGORY_STATUS)
            .build()
        gerente(ctx).notify(ID_PACOTE_PARECIDO, n)
        return true
    }

    /** O Isaac tocou em "Usar este app como o Itaú": o pacote passa a ser lido e o aviso some. */
    fun usarPacoteComoItau(ctx: Context, pacote: String): Boolean {
        val mudou = Caderno.confirmarPacote(ctx, pacote)
        if (Caderno.ler(ctx).pacotesParecidosPendentes.isEmpty()) gerente(ctx).cancel(ID_PACOTE_PARECIDO)
        // R-4: a notificação que causou o alerta ainda está na barra; relê agora, para ela não se perder.
        if (mudou) OuvinteItau.pedirReleituraDaBarra()
        return mudou
    }

    private fun avisar(ctx: Context, texto: String) {
        criarCanal(ctx)
        // Com o app em segundo plano o Android não deixa abrir uma tela sozinho; o aviso abre ao toque.
        val abrir = PendingIntent.getActivity(
            ctx, 1, Intent(ctx, TelaConferencia::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = Notification.Builder(ctx, CANAL)
            .setSmallIcon(R.drawable.ic_canhoto_notificacao)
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
