package app.itauavisos

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import app.itauavisos.core.Gasto
import app.itauavisos.core.LivroCategorias
import app.itauavisos.core.TextosDosCards
import app.itauavisos.core.TextosGastos
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * A pergunta na hora do gasto, sem som, e um só lembrete à noite para o que sobrou (decisão do Isaac, 22/12/2026).
 * O Android mostra no máximo 3 botões: dois palpites e "Outra", que abre os cards. Com o celular bloqueado a pergunta não aparece
 * (VISIBILITY_SECRET): a versão sem valor só valeria se o Isaac tivesse escolhido esconder conteúdo nos ajustes do Android.
 */
object Perguntas {
    const val CANAL = "perguntas"
    const val ID_PERGUNTA = 6
    const val ID_LEMBRETE = 7
    const val ACAO_ESCOLHER = "app.itauavisos.ESCOLHER"
    const val ID_GASTO = "gasto"
    const val CATEGORIA = "categoria"
    private const val SEGUNDOS_DA_CONFIRMACAO = 5L

    private val fila = Executors.newSingleThreadExecutor { r -> Thread(r, "perguntas") }

    fun criarCanal(ctx: Context) {
        val canal = NotificationChannel(CANAL, "Categoria dos gastos", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Pergunta a categoria quando o gasto é novo e lembra uma vez, à noite, do que ficou sem. Não toca som."
            setShowBadge(true)
            setSound(null, null)
            enableVibration(false)
        }
        gerente(ctx).createNotificationChannel(canal)
    }

    /** Uma pergunta para cada gasto novo que ficou sem categoria. Os que o app já soube pôr não aparecem. */
    fun perguntar(ctx: Context, novos: List<Gasto>, agoraMs: Long = System.currentTimeMillis()) {
        if (novos.isEmpty()) return
        val livro = Livro.ler(ctx)
        val esperam = livro.pendentes.map { it.id }.toSet()
        val perguntas = novos.filter { it.id in esperam && agoraMs - it.ms <= LivroCategorias.VALE_PERGUNTAR_MS }
        if (perguntas.isEmpty()) return
        criarCanal(ctx)
        perguntas.forEach { gerente(ctx).notify(it.id, ID_PERGUNTA, pergunta(ctx, it, livro.palpites(it), livro::nomeDa)) }
    }

    private fun pergunta(ctx: Context, g: Gasto, palpites: List<String>, nomeDa: (String) -> String): Notification {
        val b = Notification.Builder(ctx, CANAL)
            .setSmallIcon(R.drawable.ic_canhoto_notificacao)
            .setContentTitle(TextosGastos.reais(g.centavos) + " · " + g.resumo)
            .setContentText(if (g.pedeEntrada) "O que é este dinheiro?" else "Em que categoria entra?")
            .setContentIntent(abrirCards(ctx, g.id))
            .setWhen(g.ms).setShowWhen(true)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_STATUS)
            .setVisibility(Notification.VISIBILITY_SECRET)
        palpites.forEach { c -> b.addAction(botao(nomeDa(c), escolher(ctx, g.id, c))) }
        return b.addAction(botao("Outra", abrirCards(ctx, g.id))).build()
    }

    /** O lembrete da noite. O vigia chama a cada 15 minutos; a regra do caderno deixa passar uma vez por dia. */
    fun lembrarSeForHora(ctx: Context, agoraMs: Long = System.currentTimeMillis()): Boolean {
        // Abre no gasto mais novo: num extrato grande, o card dele poderia estar lá no fim.
        val (sobraram, maisNovo) = Livro.guarda(ctx).mudar { l -> l.lembrar(agoraMs) to l.pendentes.firstOrNull { it.importadoMs == 0L }?.id }
        if (sobraram == 0) return false
        criarCanal(ctx)
        // O lembrete junta todas as perguntas numa só.
        perguntasNaBarra(ctx).forEach { gerente(ctx).cancel(it, ID_PERGUNTA) }
        val titulo = if (sobraram == 1) "Falta 1 sem categoria" else "Faltam $sobraram sem categoria"
        gerente(ctx).notify(ID_LEMBRETE, Notification.Builder(ctx, CANAL)
            .setSmallIcon(R.drawable.ic_canhoto_notificacao)
            .setContentTitle(titulo)
            .setContentText("Toque para organizar.")
            .setContentIntent(abrirCards(ctx, maisNovo))
            .setAutoCancel(true)
            .setCategory(Notification.CATEGORY_REMINDER)
            // Só a quantidade, sem valor nem nome: pode aparecer com o celular bloqueado.
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .build())
        return true
    }

    /** Tira da barra as perguntas que já foram respondidas, em qualquer lugar do app. O lembrete só fala dos avisos, não do extrato. */
    fun arrumar(ctx: Context) {
        val livro = Livro.ler(ctx)
        val esperam = livro.pendentes.map { it.id }.toSet()
        perguntasNaBarra(ctx).filter { it !in esperam }.forEach { gerente(ctx).cancel(it, ID_PERGUNTA) }
        if (livro.esperandoDeAviso == 0) gerente(ctx).cancel(ID_LEMBRETE)
    }

    /** O toque num palpite da notificação. */
    internal fun responder(ctx: Context, id: String, categoria: String) {
        val (gasto, mudanca) = Livro.guarda(ctx).mudar { it.gasto(id) to it.escolher(id, categoria) }
        if (gasto == null || mudanca == null) {
            gerente(ctx).cancel(id, ID_PERGUNTA)
            return
        }
        arrumar(ctx)
        // A resposta vale para este gasto. Os antigos do mesmo lugar continuam no card deles.
        val livro = Livro.ler(ctx)
        val antigos = livro.esperamComo(gasto)
        // Para onde ele foi, e não o que o botão dizia: num botão velho, o de uma categoria que já saiu segue para outra.
        val texto = "Foi para ${livro.nomeDa(mudanca.gastoQueFoi.categoria)}. " + when (antigos) {
            0 -> "Para trocar, toque aqui."
            1 -> "Há mais 1 ${TextosDosCards.daqui(gasto)} esperando no app."
            else -> "Há mais $antigos ${TextosDosCards.daqui(gasto)} esperando no app."
        }
        val lista = if (antigos > 0) abrirCards(ctx, null) else PendingIntent.getActivity(
            ctx, 5, Intent(ctx, TelaLista::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        gerente(ctx).notify(id, ID_PERGUNTA, Notification.Builder(ctx, CANAL)
            .setSmallIcon(R.drawable.ic_canhoto_notificacao)
            .setContentTitle(TextosGastos.reais(gasto.centavos) + " · " + gasto.resumo)
            .setContentText(texto)
            .setContentIntent(lista)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setTimeoutAfter(TimeUnit.SECONDS.toMillis(SEGUNDOS_DA_CONFIRMACAO))
            .setVisibility(Notification.VISIBILITY_SECRET)
            .build())
        Envio.pedirSeFalta(ctx)
    }

    internal fun responderFora(ctx: Context, id: String, categoria: String, pendente: BroadcastReceiver.PendingResult?) {
        val c = ctx.applicationContext
        fila.execute {
            try {
                responder(c, id, categoria)
            } catch (e: Exception) {
                // Inclui celular sem espaço. O gasto continua sem categoria e volta nos cards e no lembrete da noite.
            } finally {
                pendente?.finish()
            }
        }
    }

    /** Só para os testes: espera as respostas que já estão na fila. */
    internal fun esperarFila() {
        fila.submit {}.get(30, TimeUnit.SECONDS)
    }

    private fun botao(texto: String, acao: PendingIntent) = Notification.Action.Builder(null, texto, acao).build()

    /** O endereço em data separa um PendingIntent do outro: sem ele, o Android entregaria a escolha do último gasto em todos. */
    private fun escolher(ctx: Context, id: String, categoria: String) = PendingIntent.getBroadcast(
        ctx, 0,
        Intent(ctx, RespostaPergunta::class.java).setAction(ACAO_ESCOLHER).setData(Uri.fromParts("gasto", id, categoria))
            .putExtra(ID_GASTO, id).putExtra(CATEGORIA, categoria),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun abrirCards(ctx: Context, id: String?): PendingIntent {
        // Sem CLEAR_TOP: um extrato que ele está conferindo por cima da tela Gastos continua lá embaixo, com o que marcou.
        val i = TelaGastos.paraOrganizar(ctx, id).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (id != null) i.setData(Uri.fromParts("gasto", id, null))
        return PendingIntent.getActivity(ctx, 4, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun perguntasNaBarra(ctx: Context): List<String> =
        runCatching { gerente(ctx).activeNotifications.filter { it.id == ID_PERGUNTA }.mapNotNull { it.tag } }.getOrDefault(emptyList())

    private fun gerente(ctx: Context) = ctx.getSystemService(NotificationManager::class.java)
}

/** Recebe o toque num palpite. Não é exportado: só o próprio app (e a notificação dele) chega aqui. */
class RespostaPergunta : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action != Perguntas.ACAO_ESCOLHER) return
        val id = intent.getStringExtra(Perguntas.ID_GASTO) ?: return
        val categoria = intent.getStringExtra(Perguntas.CATEGORIA) ?: return
        Perguntas.responderFora(ctx, id, categoria, goAsync())
    }
}
