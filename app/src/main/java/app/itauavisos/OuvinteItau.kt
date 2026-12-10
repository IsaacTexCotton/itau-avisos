package app.itauavisos

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import app.itauavisos.core.FiltroItau
import app.itauavisos.core.MontadorDeAviso
import app.itauavisos.core.NotificacaoLida

/**
 * Recebe do Android as notificações. Só os avisos do Itaú são lidos;
 * de qualquer outro app nada é aberto nem guardado.
 */
class OuvinteItau : NotificationListenerService() {
    private val filtro = FiltroItau()
    private val montador = MontadorDeAviso(filtro)

    override fun onListenerConnected() {
        super.onListenerConnected()
        Caderno.anotarConexao(this, System.currentTimeMillis())
        // Releitura da barra: pega o que chegou enquanto o app estava parado.
        val ativas = try { activeNotifications } catch (e: SecurityException) { null }
        // Um pedido de envio só no fim, e não um por aviso relido.
        ativas?.forEach { tratar(it) }
        Envio.garantirSinalDeVida(this)
        if (Caderno.ler(this).totalPendentes > 0) Envio.pedir(this)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn != null && tratar(sbn)) Envio.pedir(this)
    }

    /** Devolve true se guardou um aviso novo. */
    private fun tratar(sbn: StatusBarNotification): Boolean {
        val pacote = sbn.packageName ?: return false
        if (filtro.pareceItau(pacote)) {
            // Só o nome do pacote, para confirmar na fase 1 qual é o app certo do Itaú.
            Caderno.anotarPacoteParecido(this, pacote)
            return false
        }
        if (pacote != FiltroItau.PACOTE_ITAU) return false

        val n = sbn.notification ?: return false
        val extras = n.extras ?: return false
        val lida = NotificacaoLida(
            chave = sbn.key,
            pacote = pacote,
            ehResumoDeGrupo = (n.flags and Notification.FLAG_GROUP_SUMMARY) != 0,
            horaItauMs = n.`when`.takeIf { it > 0 },
            horaChegadaMs = System.currentTimeMillis(),
            titulo = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
            textoCurto = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString(),
            textoExpandido = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString(),
            horaPostagemMs = sbn.postTime.takeIf { it > 0 },
        )
        val aviso = montador.montar(lida) ?: return false
        return Caderno.guardar(this, aviso)
    }
}
