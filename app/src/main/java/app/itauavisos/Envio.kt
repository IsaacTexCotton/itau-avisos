package app.itauavisos

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import android.os.Build
import app.itauavisos.core.Ambiente
import app.itauavisos.core.Entregador
import app.itauavisos.core.EntregadorEscolhas
import app.itauavisos.core.Transporte
import app.itauavisos.core.TransporteOkHttp
import java.util.concurrent.TimeUnit

/**
 * Agenda o envio ao script pelo WorkManager: só roda com internet, tenta de novo com intervalos
 * crescentes (1 minuto, 2, 4... até 5 horas) e continua depois de o celular reiniciar.
 */
object Envio {
    private const val NOME_ENVIO = "envio"
    private const val NOME_SINAL = "sinal_de_vida"
    const val SINAL = "sinal"

    /** Sinal de vida a cada 12 horas: o script alerta depois de 36 horas sem notícia. */
    private const val HORAS_SINAL = 12L

    private val comInternet = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    /** Um cliente HTTP para o app todo. */
    val cliente by lazy { TransporteOkHttp.clientePadrao() }

    fun pedir(ctx: Context, sinal: Boolean = false) {
        if (!Configuracao.configurado(ctx)) return
        val pedido = OneTimeWorkRequest.Builder(TrabalhoEnvio::class.java)
            .setConstraints(comInternet)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
            .setInputData(Data.Builder().putBoolean(SINAL, sinal).build())
            .build()
        // Substitui o envio que estiver esperando. Com APPEND, um envio novo ficava atrás de um que
        // estivesse esperando a próxima tentativa (até 5 horas), mesmo com a internet de volta.
        // Um envio em andamento termina o lote atual e para; o script evita e-mail repetido.
        WorkManager.getInstance(ctx).enqueueUniqueWork(NOME_ENVIO, ExistingWorkPolicy.REPLACE, pedido)
    }

    /** Aviso na fila ou escolha de categoria que o script ainda não tem. */
    fun pedirSeFalta(ctx: Context) {
        if (Caderno.ler(ctx).totalPendentes > 0 || Livro.temParaEnviar(ctx)) pedir(ctx)
    }

    fun garantirSinalDeVida(ctx: Context) {
        if (!Configuracao.configurado(ctx)) return
        val periodico = PeriodicWorkRequest.Builder(TrabalhoSinal::class.java, HORAS_SINAL, TimeUnit.HOURS)
            .setConstraints(comInternet)
            .build()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(NOME_SINAL, ExistingPeriodicWorkPolicy.KEEP, periodico)
    }

    /**
     * O que vai na situação de cada envio (docs/contrato.md, formato_envio 2): o script guarda a última
     * para o resumo diário das 23h e cria o e-mail de alerta quando o acesso ou a bateria caem.
     */
    fun ambiente(ctx: Context): Ambiente = Ambiente(
        acessoNotificacoes = VigiaLeitura.acessoLigado(ctx),
        bateriaLiberada = IconeFixo.semOtimizacaoDeBateria(ctx),
        versaoSistema = Build.DISPLAY.orEmpty(),
    )

    fun versaoApp(ctx: Context): String =
        runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "0"
}

/** Entrega os pendentes. Com o sinal ligado e nada pendente, manda só o sinal de vida. */
class TrabalhoEnvio(ctx: Context, params: WorkerParameters) : Worker(ctx, params) {
    override fun doWork(): Result {
        val ctx = applicationContext
        val endereco = Configuracao.endereco(ctx) ?: return Result.success()
        val guarda = Caderno.guarda(ctx)
        val chave = Configuracao.chave(ctx)
        if (chave == null) {
            guarda.mudar { it.anotarErro("chave_ilegivel", System.currentTimeMillis()) }
            return Result.success()
        }
        return try {
            val transporte = TransporteOkHttp(endereco, Envio.cliente)
            val entregador = Entregador(
                transporte, Envio.versaoApp(ctx), ambiente = { Envio.ambiente(ctx) },
            )
            val resultado = entregador.enviar(guarda, chave, inputData.getBoolean(Envio.SINAL, false)) { isStopped }
            WidgetTela.atualizar(ctx)
            when (resultado) {
                // As escolhas vão depois dos avisos: o script precisa ter o gasto para pôr a categoria nele.
                Entregador.Resultado.TUDO_ENTREGUE -> if (enviarEscolhas(ctx, transporte, chave)) Result.success() else Result.retry()
                Entregador.Resultado.PARADO -> Result.success()
                Entregador.Resultado.TENTAR_DEPOIS -> Result.retry()
            }
        } catch (e: RuntimeException) {
            // Só o tipo do erro, nunca a mensagem nem o texto de um aviso.
            guarda.mudar { it.anotarErro("falha_interna_" + (e::class.simpleName ?: "erro"), System.currentTimeMillis()) }
            Result.failure()
        }
    }

    /** Manda as categorias escolhidas no app. Um problema aqui nunca marca erro no envio dos avisos. False: tentar de novo depois. */
    private fun enviarEscolhas(ctx: Context, transporte: Transporte, chave: String): Boolean {
        val livro = Livro.guarda(ctx)
        return try {
            val r = EntregadorEscolhas(transporte).enviar(livro, chave) { isStopped }
            livro.mudar { it.limpar(System.currentTimeMillis()) }
            r != EntregadorEscolhas.Resultado.TENTAR_DEPOIS
        } catch (e: RuntimeException) {
            // Só o tipo do erro. As escolhas continuam guardadas e vão no próximo envio.
            livro.mudar { it.anotarErro("falha_interna_" + (e::class.simpleName ?: "erro")) }
            true
        }
    }
}

/** Roda a cada 12 horas e pede um envio com sinal de vida. */
class TrabalhoSinal(ctx: Context, params: WorkerParameters) : Worker(ctx, params) {
    override fun doWork(): Result {
        Envio.pedir(applicationContext, sinal = true)
        return Result.success()
    }
}
