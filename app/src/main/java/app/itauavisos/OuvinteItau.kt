package app.itauavisos

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import app.itauavisos.core.FiltroItau
import app.itauavisos.core.FormatoNotificacao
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
        conectado = true
        Caderno.anotarConexao(this, System.currentTimeMillis())
        IconeFixo.garantir(this)
        VigiaLeitura.agendar(this)
        // Releitura da barra: pega o que chegou enquanto o app estava parado.
        val ativas = try { activeNotifications } catch (e: SecurityException) { null }
        // Um pedido de envio só no fim, e não um por aviso relido.
        ativas?.forEach { if (!AutotesteDiario.visto(this, it.packageName, it.tag, it.notification?.extras)) tratar(it) }
        Envio.garantirSinalDeVida(this)
        if (Caderno.ler(this).totalPendentes > 0) Envio.pedir(this)
    }

    override fun onListenerDisconnected() {
        conectado = false
        Caderno.guarda(this).mudar { it.anotarQueda(System.currentTimeMillis()) }
        // Pede para religar na hora; se não der, o vigia tenta de novo em até 15 minutos.
        VigiaLeitura.pedirReligar(this)
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        // A notificação de autoteste do próprio app: anota que a leitura viu e para aqui.
        if (AutotesteDiario.visto(this, sbn.packageName, sbn.tag, sbn.notification?.extras)) return
        if (tratar(sbn)) Envio.pedir(this)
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
        // C1: só o jeito da notificação (estilo, nomes das chaves, resumo, canal); nunca título, texto ou valores.
        Caderno.anotarFormato(this, formatoDe(n), System.currentTimeMillis())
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
        val avaliacao = montador.avaliar(lida)
        if (avaliacao.motivo == MontadorDeAviso.Resultado.BARRADO_SEGURANCA) {
            // Aviso de segurança: não é gravado; só soma o contador.
            Caderno.anotarDescartadoSeguranca(this)
            return false
        }
        val aviso = avaliacao.aviso ?: return false
        return Caderno.guardar(this, aviso, avaliacao.valorAlterado)
    }

    companion object {
        /** O formato da notificação, sem nenhum conteúdo: só nomes de chaves, o estilo e o canal. */
        internal fun formatoDe(n: Notification): FormatoNotificacao {
            val extras = n.extras
            return FormatoNotificacao.de(
                template = extras?.getString(Notification.EXTRA_TEMPLATE),
                chaves = extras?.keySet().orEmpty(),
                resumoDeGrupo = (n.flags and Notification.FLAG_GROUP_SUMMARY) != 0,
                canal = n.channelId,
            )
        }

        /** Se a leitura está conectada neste processo. Some quando o Android encerra o app. */
        @Volatile var conectado = false
    }
}
