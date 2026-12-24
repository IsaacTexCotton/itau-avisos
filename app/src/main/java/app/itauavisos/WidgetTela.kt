package app.itauavisos

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import app.itauavisos.core.PainelWidget
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Widget da tela inicial: estado da leitura, último aviso e os 3 últimos movimentos (texto em [PainelWidget]).
 *
 * Não tem relógio próprio nem usa rede. O app redesenha nos momentos em que já está acordado: aviso novo gravado, vigia
 * (a cada 15 minutos), envio, reinício ou atualização do app, toque no olho e tela do app aberta. Se o Android parar o
 * app, o widget fica no último desenho, e a hora "conferido" mostra isso.
 */
object WidgetTela {
    const val ACAO_OLHO = "app.itauavisos.ALTERNAR_OLHO"
    private const val PREFS = "widget"
    private const val ESCONDIDO = "escondido"

    private val fila = Executors.newSingleThreadExecutor { r -> Thread(r, "widget") }

    /** Começa escondido: valores e nomes só aparecem depois de um toque no olho. */
    fun escondido(ctx: Context): Boolean = prefs(ctx).getBoolean(ESCONDIDO, true)

    fun alternarOlho(ctx: Context) {
        prefs(ctx).edit().putBoolean(ESCONDIDO, !escondido(ctx)).commit()
    }

    /**
     * Redesenha todos os widgets do app, na thread de quem chama. Sem widget na tela, não faz nada. Nunca lança:
     * um erro aqui não pode atrapalhar a leitura, o vigia nem o envio.
     */
    fun atualizar(ctx: Context, agoraMs: Long = System.currentTimeMillis()) {
        try {
            val c = ctx.applicationContext
            val gerente = AppWidgetManager.getInstance(c) ?: return
            val ids = gerente.getAppWidgetIds(ComponentName(c, WidgetAvisos::class.java))
            if (ids == null || ids.isEmpty()) return
            val painel = PainelWidget.montar(Caderno.ler(c), VigiaLeitura.acessoLigado(c), agoraMs, escondido(c), Livro.ler(c)::foiApagado)
            gerente.updateAppWidget(ids, vista(c, painel))
        } catch (e: Exception) {
            // Fica para o próximo redesenho.
        }
    }

    /** Para os receptores: o trabalho sai da thread principal e o Android espera até [pendente] terminar. */
    fun atualizarFora(ctx: Context, pendente: BroadcastReceiver.PendingResult?) {
        val c = ctx.applicationContext
        fila.execute {
            try {
                atualizar(c)
            } finally {
                pendente?.finish()
            }
        }
    }

    /** Só para os testes: espera os redesenhos que já estão na fila. */
    internal fun esperarFila() {
        fila.submit {}.get(30, TimeUnit.SECONDS)
    }

    internal fun vista(ctx: Context, p: PainelWidget): RemoteViews {
        val v = RemoteViews(ctx.packageName, R.layout.widget_avisos)
        v.setTextViewText(R.id.widget_estado, p.estado)
        val topo = topo(p.nivel)
        v.setInt(R.id.widget_topo, "setBackgroundResource", topo.fundo)
        v.setImageViewResource(R.id.widget_desenho, topo.desenho)
        v.setTextColor(R.id.widget_estado, ctx.getColor(topo.tinta))
        v.setInt(R.id.widget_olho, "setColorFilter", ctx.getColor(topo.tinta))
        v.setTextViewText(R.id.widget_conferido, p.conferido)
        v.setTextViewText(R.id.widget_ultimo, p.ultimo)
        listOf(R.id.widget_linha1, R.id.widget_linha2, R.id.widget_linha3).forEachIndexed { i, id ->
            val linha = p.linhas.getOrNull(i)
            v.setTextViewText(id, linha.orEmpty())
            v.setViewVisibility(id, if (linha == null) View.GONE else View.VISIBLE)
        }
        v.setTextViewText(R.id.widget_vazio, p.vazio.orEmpty())
        v.setViewVisibility(R.id.widget_vazio, if (p.vazio == null) View.GONE else View.VISIBLE)
        v.setImageViewResource(R.id.widget_olho, if (p.escondido) R.drawable.ic_olho else R.drawable.ic_olho_fechado)
        v.setContentDescription(
            R.id.widget_olho, ctx.getString(if (p.escondido) R.string.widget_mostrar else R.string.widget_esconder),
        )
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        v.setOnClickPendingIntent(R.id.widget_raiz, PendingIntent.getActivity(ctx, 0, TelaGastos.comoOIcone(ctx), flags))
        v.setOnClickPendingIntent(
            R.id.widget_olho, PendingIntent.getBroadcast(ctx, 0, Intent(ctx, OlhoWidget::class.java).setAction(ACAO_OLHO), flags),
        )
        return v
    }

    private class Topo(val fundo: Int, val desenho: Int, val tinta: Int)

    /** Cor e desenho reforçam, mas o estado está sempre escrito. Com problema, o topo deixa de ser laranja. */
    private fun topo(n: PainelWidget.Nivel): Topo = when (n) {
        PainelWidget.Nivel.LENDO -> Topo(R.drawable.widget_topo_lendo, R.drawable.ic_marca, R.color.tinta)
        PainelWidget.Nivel.ATENCAO -> Topo(R.drawable.widget_topo_atencao, R.drawable.ic_atencao, R.color.vinho)
        PainelWidget.Nivel.PARADO -> Topo(R.drawable.widget_topo_parado, R.drawable.ic_parado, R.color.branco)
    }

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}

/** O Android pede o desenho quando o widget é posto na tela (e depois de reiniciar). */
class WidgetAvisos : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, gerente: AppWidgetManager, ids: IntArray) {
        WidgetTela.atualizarFora(ctx, goAsync())
    }
}

/** Toque no olho do widget. Receptor só do app (não exportado): outro app não consegue mostrar os valores. */
class OlhoWidget : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action != WidgetTela.ACAO_OLHO) return
        WidgetTela.alternarOlho(ctx)
        WidgetTela.atualizarFora(ctx, goAsync())
    }
}
