package app.itauavisos

import android.app.Notification
import android.content.ComponentName
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import app.itauavisos.core.FiltroItau
import app.itauavisos.core.MontadorDeAviso
import app.itauavisos.core.NotificacaoLida
import java.util.concurrent.Executors

/**
 * Recebe do Android as notificações. Só os avisos do Itaú são lidos;
 * de qualquer outro app nada é aberto nem guardado.
 * O trabalho roda numa fila própria, fora da linha principal, e nenhum erro derruba o serviço.
 */
class OuvinteItau : NotificationListenerService() {
    private val filtro = FiltroItau()
    private val montador = MontadorDeAviso(filtro)
    private val fila = Executors.newSingleThreadExecutor()

    override fun onListenerConnected() {
        super.onListenerConnected()
        val agora = System.currentTimeMillis()
        // Releitura da barra: pega o que chegou enquanto a leitura estava parada.
        val ativas = try { activeNotifications } catch (e: RuntimeException) { null }
        executar {
            Caderno.anotarConexao(this, agora)
            ativas?.forEach { tratar(it) }
        }
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        // O sistema (ou o HyperOS) desligou a leitura: pede para religar.
        try {
            requestRebind(ComponentName(this, OuvinteItau::class.java))
        } catch (e: RuntimeException) {
            // Sem acesso às notificações: a tela mostra que a leitura está desligada.
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        val chegada = System.currentTimeMillis()
        executar { tratar(sbn, chegada) }
    }

    override fun onDestroy() {
        fila.shutdown()
        super.onDestroy()
    }

    private fun executar(trabalho: () -> Unit) {
        try {
            fila.execute {
                try {
                    trabalho()
                } catch (e: Exception) {
                    // Só conta o erro. Nada do aviso vai para log.
                    try { Caderno.anotarErro(this) } catch (e2: Exception) { }
                }
            }
        } catch (e: RuntimeException) {
            // Fila já encerrada: o serviço está sendo desligado.
        }
    }

    private fun tratar(sbn: StatusBarNotification, chegada: Long = System.currentTimeMillis()) {
        val pacote = sbn.packageName ?: return
        if (filtro.pareceItau(pacote)) {
            // Só o nome do pacote, para confirmar na fase 1 qual é o app certo do Itaú.
            Caderno.anotarPacoteParecido(this, pacote)
            return
        }
        if (pacote != FiltroItau.PACOTE_ITAU) return

        val n = sbn.notification ?: return
        val extras = n.extras ?: return
        val lida = NotificacaoLida(
            chave = sbn.key,
            pacote = pacote,
            ehResumoDeGrupo = (n.flags and Notification.FLAG_GROUP_SUMMARY) != 0,
            horaItauMs = n.`when`.takeIf { it > 0 },
            horaChegadaMs = chegada,
            titulo = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
            textoCurto = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString(),
            textoExpandido = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString(),
        )
        val aviso = montador.montar(lida) ?: return
        Caderno.guardar(this, aviso)
    }
}
