package app.itauavisos

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Bundle
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import app.itauavisos.core.Autoteste
import java.util.concurrent.TimeUnit

/**
 * Autoteste diário: o app publica uma notificação própria, silenciosa e escondida, e a leitura dos
 * avisos precisa vê-la em até 10 minutos. Se não vir, a leitura está parada mesmo parecendo ligada:
 * o app força a reconexão e o resultado fica anotado para a tela e vai na situação de cada envio, para o resumo diário.
 */
object AutotesteDiario {
    const val CANAL = "autoteste"
    const val TAG = "autoteste"
    const val ID_NOTIFICACAO = 2
    const val EXTRA_MARCA = "app.itauavisos.autoteste.marca"
    private const val NOME = "autoteste"

    /** Uma vez por dia. O primeiro espera uma hora, para dar tempo de ligar o acesso depois de instalar. */
    fun agendar(ctx: Context) {
        val diario = PeriodicWorkRequest.Builder(TrabalhoAutoteste::class.java, 1, TimeUnit.DAYS)
            .setInitialDelay(1, TimeUnit.HOURS)
            .build()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(NOME, ExistingPeriodicWorkPolicy.KEEP, diario)
    }

    /**
     * Começa um teste agora. Devolve o motivo se não deu para testar (sem acesso ou sem permissão);
     * null quando a notificação de teste foi publicada.
     */
    fun rodar(ctx: Context, agoraMs: Long = System.currentTimeMillis()): Autoteste.Resultado? {
        concluir(ctx, agoraMs)
        val guarda = Caderno.guarda(ctx)
        val impedido = when {
            !VigiaLeitura.acessoLigado(ctx) -> Autoteste.Resultado.SEM_ACESSO
            !podeMostrar(ctx) -> Autoteste.Resultado.SEM_PERMISSAO
            else -> null
        }
        if (impedido != null) {
            guarda.mudar { it.anotarAutotesteImpedido(impedido, agoraMs) }
            return impedido
        }
        // Com um teste ainda no prazo, a marca é a dele e a notificação é só publicada de novo.
        val marca = guarda.mudar { it.iniciarAutoteste(agoraMs) }
        gerente(ctx).notify(TAG, ID_NOTIFICACAO, notificacao(ctx, marca))
        return null
    }

    /**
     * Chamado pela leitura para cada notificação. Devolve true se era a notificação de teste do app
     * (vista ou de um teste antigo); nesse caso ela sai da barra e não é tratada como aviso.
     * [gravar] recebe a anotação no arquivo (com fsync): a leitura a manda para a sua thread de gravação, fora da
     * thread principal. A marca é lida na hora, antes de o Android reaproveitar os extras.
     */
    fun visto(
        ctx: Context, pacote: String?, tag: String?, extras: Bundle?, agoraMs: Long = System.currentTimeMillis(),
        gravar: (() -> Unit) -> Unit = { it() },
    ): Boolean {
        if (pacote != ctx.packageName || tag != TAG) return false
        val marca = extras?.getLong(EXTRA_MARCA, 0L) ?: 0L
        gravar { Caderno.guarda(ctx).mudar { it.anotarAutotesteVisto(marca, agoraMs) } }
        gerente(ctx).cancel(TAG, ID_NOTIFICACAO)
        return true
    }

    /**
     * Fecha o teste que passou do prazo sem ser visto. Chamado pelo vigia e antes de cada teste novo.
     * Devolve FALHOU quando forçou a reconexão da leitura.
     */
    fun concluir(ctx: Context, agoraMs: Long = System.currentTimeMillis()): Autoteste.Resultado? {
        val acesso = VigiaLeitura.acessoLigado(ctx)
        val r = Caderno.guarda(ctx).mudar { it.fecharAutoteste(agoraMs, acesso) } ?: return null
        gerente(ctx).cancel(TAG, ID_NOTIFICACAO)
        if (r == Autoteste.Resultado.FALHOU) {
            // A leitura não viu com o acesso ligado: força a reconexão, como o vigia faz depois da segunda falta.
            VigiaLeitura.forcarReligar(ctx)
            Caderno.guarda(ctx).mudar { it.anotarReligamento(agoraMs) }
            // A falha vai na situação do próximo envio; pedir agora faz o e-mail de alerta sair logo.
            Envio.pedir(ctx, sinal = true)
        }
        return r
    }

    /** Sem a permissão de notificações (ou com o canal de teste bloqueado), não há o que a leitura ver. */
    fun podeMostrar(ctx: Context): Boolean {
        val nm = gerente(ctx)
        if (!nm.areNotificationsEnabled()) return false
        criarCanal(ctx)
        return nm.getNotificationChannel(CANAL)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    fun criarCanal(ctx: Context) {
        val canal = NotificationChannel(CANAL, "Autoteste da leitura", NotificationManager.IMPORTANCE_MIN).apply {
            description = "Uma vez por dia o app confere se a leitura dos avisos está funcionando. Não toca som nem aparece no topo."
            setShowBadge(false)
            setSound(null, null)
            enableVibration(false)
        }
        gerente(ctx).createNotificationChannel(canal)
    }

    private fun notificacao(ctx: Context, marca: Long): Notification {
        criarCanal(ctx)
        return Notification.Builder(ctx, CANAL)
            .setSmallIcon(R.drawable.ic_canhoto_notificacao)
            .setContentTitle("Autoteste da leitura")
            .setContentText("O app está conferindo se a leitura dos avisos funciona. Some sozinho.")
            .setExtras(Bundle().apply { putLong(EXTRA_MARCA, marca) })
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setLocalOnly(true)
            .setCategory(Notification.CATEGORY_STATUS)
            // Se a leitura não vir, some da barra no fim do prazo do mesmo jeito.
            .setTimeoutAfter(Autoteste.PRAZO_MS)
            .build()
    }

    private fun gerente(ctx: Context) = ctx.getSystemService(NotificationManager::class.java)
}

class TrabalhoAutoteste(ctx: Context, params: WorkerParameters) : Worker(ctx, params) {
    override fun doWork(): Result {
        AutotesteDiario.rodar(applicationContext)
        return Result.success()
    }
}
