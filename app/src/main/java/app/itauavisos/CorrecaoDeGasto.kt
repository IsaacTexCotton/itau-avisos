package app.itauavisos

import android.app.Activity
import android.app.AlertDialog
import app.itauavisos.core.Alcance
import app.itauavisos.core.Categorias
import app.itauavisos.core.Especie
import app.itauavisos.core.Gasto
import app.itauavisos.core.LivroCategorias
import app.itauavisos.core.ResumoAviso
import app.itauavisos.core.TextosGastos

/**
 * As janelas de trocar a categoria de um gasto: a categoria, de que é o reembolso, se entrou ou saiu e até onde vale a troca.
 * As mesmas na tela Gastos e na Lista de gastos. [mudar] guarda a mudança e conta o que aconteceu, do jeito de cada tela.
 */
internal class CorrecaoDeGasto(private val tela: Activity, private val mudar: (String, (LivroCategorias) -> Boolean) -> Unit) {
    fun abrir(g: Gasto) {
        val opcoes = opcoesPara(g)
        val devolver = if (g.categoria.isNotEmpty() && !g.manual) listOf("Voltar para os cards, sem categoria") else emptyList()
        AlertDialog.Builder(tela)
            .setTitle(TextosGastos.reais(g.centavos) + " · " + g.resumo)
            .setItems((opcoes.map { nomeNaLista(it) } + devolver).toTypedArray()) { _, i ->
                val c = opcoes.getOrNull(i)
                when {
                    c == null -> mudar("Voltou para os cards.") { it.devolver(g.id) != null }
                    c == Categorias.REEMBOLSO -> escolherReembolso(g)
                    c == Categorias.E_MEU && g.sinal == ResumoAviso.Sinal.NENHUM -> perguntarSentido(g)
                    else -> escolherAlcance(g, c)
                }
            }
            .setNegativeButton("Fechar", null)
            .show()
    }

    /** O aviso não diz se o dinheiro entrou ou saiu, e entre contas próprias a categoria também não diz. */
    private fun perguntarSentido(g: Gasto) {
        val sentidos = listOf(ResumoAviso.Sinal.SAIDA, ResumoAviso.Sinal.ENTRADA)
        AlertDialog.Builder(tela)
            .setTitle("Este dinheiro saiu ou entrou na conta?")
            .setItems(arrayOf("Saiu", "Entrou")) { _, i ->
                mudar("Guardado.") { it.corrigir(g.id, Categorias.E_MEU, "", Alcance.SO_ESTE, sentidos[i]) != null }
            }
            .setNegativeButton("Fechar", null)
            .show()
    }

    private fun escolherReembolso(g: Gasto) {
        AlertDialog.Builder(tela)
            .setTitle("Reembolso de quê? Desconta desta categoria:")
            .setItems(Categorias.SAIDA.toTypedArray()) { _, i ->
                mudar("Guardado.") { it.corrigir(g.id, Categorias.REEMBOLSO, Categorias.SAIDA[i], Alcance.SO_ESTE) != null }
            }
            .setNegativeButton("Fechar", null)
            .show()
    }

    private fun escolherAlcance(g: Gasto, categoria: String) {
        if (!Livro.ler(tela).podeLembrar(g, categoria)) {
            mudar("Guardado.") { it.corrigir(g.id, categoria, "", Alcance.SO_ESTE) != null }
            return
        }
        val quem = if (g.especie == Especie.COMPRA) "deste lugar" else "desta pessoa"
        val nomes = arrayOf("Só este", "Este e os próximos $quem", if (g.especie == Especie.COMPRA) "Este, e perguntar sempre neste lugar" else "Este, e perguntar sempre desta pessoa")
        AlertDialog.Builder(tela)
            .setTitle(Categorias.rotulo(categoria) + ": vale para quais?")
            .setItems(nomes) { _, i ->
                mudar("Guardado.") { it.corrigir(g.id, categoria, "", Alcance.entries[i]) != null }
            }
            .setNegativeButton("Fechar", null)
            .show()
    }

    companion object {
        /** As categorias que servem para este gasto. Sem saber se entrou ou saiu, aparecem todas. */
        internal fun opcoesPara(g: Gasto): List<String> = when {
            g.manual -> listOf(Categorias.SALARIO, Categorias.OUTRAS_ENTRADAS, Categorias.IGNORAR)
            g.pedeEntrada -> Categorias.ENTRADA + Categorias.SISTEMA
            g.sinal == ResumoAviso.Sinal.NENHUM -> Categorias.SAIDA + Categorias.ENTRADA + Categorias.SISTEMA
            else -> Categorias.SAIDA + Categorias.SISTEMA
        }

        private fun nomeNaLista(c: String) = when (c) {
            Categorias.E_MEU -> "É meu (entre contas minhas)"
            Categorias.IGNORAR -> "Ignorar (não conta)"
            Categorias.REEMBOLSO -> "Reembolso (desconta de um gasto)"
            else -> c
        }
    }
}
