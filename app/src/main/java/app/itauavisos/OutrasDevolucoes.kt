package app.itauavisos

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import app.itauavisos.core.Categorias
import app.itauavisos.core.Gasto
import app.itauavisos.core.Horas
import app.itauavisos.core.LivroCategorias
import app.itauavisos.core.Mudanca
import app.itauavisos.core.TextosGastos
import app.itauavisos.core.TextosGuardado

/**
 * A janela depois de uma devolução: os outros Pix para o mesmo nome que já têm categoria, para ele marcar quais também foram
 * ([LivroCategorias.outrasParaDivisao]). Nada vem marcado: pelo nome, uma devolução e a metade de um jantar são iguais. Fechar de qualquer
 * jeito conta como visto, e a janela só volta quando aparece outro.
 */
internal class OutrasDevolucoes(private val tela: Activity) {
    /** [feita]: a escolha que ele acabou de fazer. Se não foi Divisão, ou não há outros, nada aparece. [aoFechar] vem por último, depois de [passar]. */
    fun perguntar(feita: Mudanca, aoFechar: () -> Unit = {}, passar: (ids: List<String>) -> Unit) {
        val livro = Livro.ler(tela)
        val id = feita.gastoQueFoi.id
        // O que está no caderno, e não na mudança: ela pode não ter sido gravada.
        if (livro.gasto(id)?.categoria != Categorias.DIVISAO) return
        val outras = livro.outrasParaDivisao(listOf(id))
        if (outras.isEmpty()) return
        val marcadas = BooleanArray(outras.size)
        val p = Pecas(tela)
        val janela = AlertDialog.Builder(tela)
            // Com letra grande, o título comum da janela sairia cortado.
            .setCustomTitle(p.titulo("Algum destes também foi devolução?").apply { setPadding(p.dp(24), p.dp(20), p.dp(24), p.dp(8)) })
            .setMultiChoiceItems(outras.map { linha(it, livro::nomeDa) }.toTypedArray(), marcadas) { d, i, marcada -> marcadas[i] = marcada; contar(d as AlertDialog, marcadas.count { it }) }
            .setNegativeButton("Nenhum", null)
            .setPositiveButton(PASSAR) { _, _ -> passar(outras.filterIndexed { i, _ -> marcadas[i] }.map { it.id }) }
            .setOnDismissListener {
                Livro.tentar(tela) { l -> l.viuParaDivisao(outras.map { it.id }) }
                aoFechar()
            }
            .show()
        // Um respiro entre uma e outra: cada uma tem duas linhas.
        janela.listView.divider = ColorDrawable(Color.TRANSPARENT)
        janela.listView.dividerHeight = p.dp(8)
        contar(janela, 0)
    }

    private fun contar(janela: AlertDialog, quantas: Int) = janela.getButton(AlertDialog.BUTTON_POSITIVE).run {
        text = if (quantas == 0) PASSAR else "Passar $quantas para Divisão"
        isEnabled = quantas > 0
    }

    /** Duas linhas: o valor, e embaixo o dia e onde está. */
    private fun linha(g: Gasto, nomeDa: (String) -> String): CharSequence = SpannableStringBuilder(TextosGastos.reais(g.centavos)).apply {
        setSpan(StyleSpan(Typeface.BOLD), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        val valor = length
        append("\n").append(TextosGuardado.curto(Horas.dia(g.ms))).append(" · está em ").append(nomeDa(g.categoria))
        setSpan(ForegroundColorSpan(Cores.TINTA_CLARA), valor, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        setSpan(RelativeSizeSpan(0.85f), valor, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }

    private companion object { const val PASSAR = "Passar para Divisão" }
}
