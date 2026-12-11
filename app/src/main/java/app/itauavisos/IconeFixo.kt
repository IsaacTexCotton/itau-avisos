package app.itauavisos

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager

/**
 * Ícone fixo na barra: um serviço em primeiro plano, silencioso, que só existe para o Android não
 * encerrar o app. A leitura dos avisos roda no mesmo processo e fica protegida junto.
 * Começa ligado; o Isaac pode desligar na tela do app.
 */
object IconeFixo {
    private const val PREFS = "icone_fixo"
    private const val LIGADO = "ligado"
    const val CANAL = "icone_fixo"
    const val ID_NOTIFICACAO = 1

    fun ligado(ctx: Context): Boolean = prefs(ctx).getBoolean(LIGADO, true)

    fun definir(ctx: Context, ligado: Boolean) {
        prefs(ctx).edit().putBoolean(LIGADO, ligado).apply()
        if (ligado) garantir(ctx) else ctx.stopService(Intent(ctx, ServicoFixo::class.java))
    }

    /**
     * Liga o serviço se o Isaac quer o ícone. Com o app em segundo plano o Android pode recusar
     * (a partir do Android 12), salvo depois de reiniciar, de atualizar o app ou com a otimização de
     * bateria desligada para ele. A recusa fica anotada para a tela; o vigia tenta de novo.
     */
    fun garantir(ctx: Context): Boolean {
        if (!ligado(ctx)) return false
        return try {
            val intent = Intent(ctx, ServicoFixo::class.java)
            ctx.startForegroundService(intent)
            true
        } catch (e: IllegalStateException) {
            // Inclui ForegroundServiceStartNotAllowedException (Android 12 em diante).
            Caderno.guarda(ctx).mudar { it.anotarIconeRecusado(System.currentTimeMillis()) }
            false
        } catch (e: SecurityException) {
            Caderno.guarda(ctx).mudar { it.anotarIconeRecusado(System.currentTimeMillis()) }
            false
        }
    }

    /** Sem a otimização de bateria do Android, o app pode religar o ícone sozinho em segundo plano. */
    fun semOtimizacaoDeBateria(ctx: Context): Boolean =
        (ctx.getSystemService(Context.POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(ctx.packageName)

    fun criarCanal(ctx: Context) {
        val canal = NotificationChannel(CANAL, "Ícone fixo da leitura", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Mantém a leitura dos avisos do Itaú ligada. Não toca som."
            setShowBadge(false)
            // Sem som nem vibração, mesmo se alguém subir a importância do canal nos ajustes.
            setSound(null, null)
            enableVibration(false)
        }
        ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(canal)
    }

    fun notificacao(ctx: Context): Notification {
        criarCanal(ctx)
        val abrir = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, TelaAvisos::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return Notification.Builder(ctx, CANAL)
            .setSmallIcon(R.drawable.ic_aviso)
            .setContentTitle("Lendo os avisos do Itaú")
            .setContentText("Toque para ver a fila e o envio.")
            .setContentIntent(abrir)
            .setOngoing(true)
            .setShowWhen(false)
            .setCategory(Notification.CATEGORY_SERVICE)
            .build()
    }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}

class ServicoFixo : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return try {
            // Quem chama startForegroundService precisa ver o serviço em primeiro plano logo; se ele
            // parar antes disso, o Android encerra o app com erro. Por isso entra em primeiro plano
            // sempre, e só depois sai, se o Isaac desligou o ícone nesse meio-tempo.
            val n = IconeFixo.notificacao(this)
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(IconeFixo.ID_NOTIFICACAO, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(IconeFixo.ID_NOTIFICACAO, n)
            }
            if (!IconeFixo.ligado(this)) {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            // Se o Android encerrar o processo, ele recria o serviço quando puder.
            START_STICKY
        } catch (e: IllegalStateException) {
            Caderno.guarda(this).mudar { it.anotarIconeRecusado(System.currentTimeMillis()) }
            stopSelf()
            START_NOT_STICKY
        }
    }
}
