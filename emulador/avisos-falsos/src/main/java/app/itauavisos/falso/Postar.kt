package app.itauavisos.falso

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Bundle

/**
 * Publica uma notificação com o título e o texto recebidos (`--es titulo`, `--es texto`, `--es tag`) e some.
 * Uma tela invisível, porque um app recém-instalado ainda não recebe transmissões.
 */
class Postar : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("avisos", "Avisos de teste", NotificationManager.IMPORTANCE_DEFAULT))
        val n = Notification.Builder(this, "avisos")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(intent.getStringExtra("titulo").orEmpty())
            .setContentText(intent.getStringExtra("texto").orEmpty())
            .setWhen(System.currentTimeMillis())
            .build()
        nm.notify(intent.getStringExtra("tag"), 1, n)
        finish()
    }
}
