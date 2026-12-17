package app.itauavisos.falso

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Person
import android.os.Bundle

/**
 * Publica uma notificação inventada e some. Extras do `am start`: `--es tag`, `--es titulo`, `--es texto` e, opcional,
 * `--es estilo` (texto, grande, lista, mensagens, subtexto, vazio, resumo; sem ele, texto). Em "lista" e "mensagens" o
 * `texto` vira duas linhas/mensagens separadas por "|". Uma tela invisível, porque um app recém-instalado ainda não
 * recebe transmissões. Serve aos dois apps de teste: o `com.itau` e o de outro pacote (caso 12).
 */
class Postar : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        postar()
        finish()
    }

    /** Se um pedido chega enquanto a tela anterior ainda fecha, o Android reaproveita a tela: sem isto o aviso se perdia. */
    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        postar()
        finish()
    }

    private fun postar() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("avisos", "Avisos de teste", NotificationManager.IMPORTANCE_DEFAULT))
        val titulo = intent.getStringExtra("titulo").orEmpty()
        val texto = intent.getStringExtra("texto").orEmpty()
        val partes = texto.split("|")
        val agora = System.currentTimeMillis()
        val b = Notification.Builder(this, "avisos")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setWhen(agora)
        when (intent.getStringExtra("estilo") ?: "texto") {
            // O curto é cortado, como o Android faz na barra; o texto inteiro vem só no texto grande.
            "grande" -> b.setContentTitle(titulo).setContentText(texto.take(12) + "…")
                .setStyle(Notification.BigTextStyle().bigText(texto))
            "lista" -> {
                val estilo = Notification.InboxStyle()
                partes.forEach { estilo.addLine(it) }
                b.setContentTitle(titulo).setStyle(estilo)
            }
            "mensagens" -> {
                val eu = Person.Builder().setName("Itaú").build()
                val estilo = Notification.MessagingStyle(eu)
                partes.forEach { estilo.addMessage(it, agora, eu) }
                b.setContentTitle(titulo).setStyle(estilo)
            }
            "subtexto" -> b.setContentTitle(titulo).setSubText(texto)
            "vazio" -> Unit
            "resumo" -> b.setContentTitle(titulo).setContentText(texto).setGroup("grupo-teste").setGroupSummary(true)
            else -> b.setContentTitle(titulo).setContentText(texto)
        }
        nm.notify(intent.getStringExtra("tag"), 1, b.build())
    }
}
