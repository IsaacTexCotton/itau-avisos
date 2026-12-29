package app.itauavisos

import android.app.Activity
import android.app.AlertDialog
import app.itauavisos.core.Alcance
import app.itauavisos.core.Categorias
import app.itauavisos.core.Especie
import app.itauavisos.core.Gasto
import app.itauavisos.core.LivroCategorias
import app.itauavisos.core.Mudanca
import app.itauavisos.core.ResumoAviso
import app.itauavisos.core.TextosDosCards
import app.itauavisos.core.TextosGastos

/**
 * As janelas de trocar a categoria de um gasto: a categoria, de que é o reembolso, se entrou ou saiu e até onde vale a troca.
 * As mesmas na tela Gastos e na Lista de gastos. [mudar] guarda a mudança e conta o que aconteceu, do jeito de cada tela.
 * [soEste]: aberta a partir de um card com vários gastos, a escolha separa um deles, sem perguntar até onde vale nem ensinar o lugar.
 */
internal class CorrecaoDeGasto(
    private val tela: Activity, private val soEste: Boolean = false,
    private val mudar: (frase: (Mudanca) -> String, acao: (LivroCategorias) -> Mudanca?) -> Unit,
) {
    fun abrir(g: Gasto) {
        val livro = Livro.ler(tela)
        if (livro.ehRepetido(g.id)) return explicarRepetido(g)
        val opcoes = opcoesPara(g, livro.saidas).filter {
            when (it) {
                Categorias.FATURA -> livro.podePagarFatura(listOf(g.id))
                Categorias.DIVISAO -> livro.podeSerDevolucao(listOf(g.id))
                else -> true
            }
        }
        val devolver = if (g.categoria.isNotEmpty() && !g.manual) listOf("Voltar para os cards, sem categoria") else emptyList()
        AlertDialog.Builder(tela)
            .setTitle(TextosGastos.reais(g.centavos) + " · " + g.resumo)
            .setItems((opcoes.map { nomeNaLista(it, livro::nomeDa) } + devolver).toTypedArray()) { _, i ->
                val c = opcoes.getOrNull(i)
                when {
                    c == null -> mudar({ "Voltou para os cards." }) { it.devolver(g.id) }
                    c == Categorias.REEMBOLSO -> escolherReembolso(g)
                    c == Categorias.FATURA -> PagarFatura(tela).perguntar(listOf(g)) { codigo -> mudar({ PagarFatura.frase(tela, listOf(g), codigo) }) { it.pagarFatura(listOf(g.id), codigo) } }
                    c == Categorias.E_MEU && g.sinal == ResumoAviso.Sinal.NENHUM -> perguntarSentido(g)
                    else -> escolherAlcance(g, c)
                }
            }
            .setNegativeButton("Fechar", null)
            .show()
    }

    private fun explicarRepetido(g: Gasto) {
        AlertDialog.Builder(tela)
            .setTitle("O extrato já trouxe este gasto")
            .setMessage("Por isso este aviso de ${TextosGastos.reais(g.centavos)} não conta: somaria em dobro. Para trocar a categoria, toque na linha que veio do extrato, no mesmo dia ou logo depois.")
            .setPositiveButton("Entendi", null)
            .setNegativeButton("São dois gastos") { _, _ -> mudar({ "Este também passou a contar." }) { it.contarTambem(g.id) } }
            .show()
    }

    /** O aviso não diz se o dinheiro entrou ou saiu, e entre contas próprias a categoria também não diz. */
    private fun perguntarSentido(g: Gasto) {
        val sentidos = listOf(ResumoAviso.Sinal.SAIDA, ResumoAviso.Sinal.ENTRADA)
        AlertDialog.Builder(tela)
            .setTitle("Este dinheiro saiu ou entrou na conta?")
            .setItems(arrayOf("Saiu", "Entrou")) { _, i ->
                mudar(TextosDosCards::corrigido) { it.corrigir(g.id, Categorias.E_MEU, "", Alcance.SO_ESTE, sentidos[i]) }
            }
            .setNegativeButton("Fechar", null)
            .show()
    }

    fun escolherReembolso(g: Gasto) {
        val livro = Livro.ler(tela)
        val saidas = livro.saidas
        AlertDialog.Builder(tela)
            .setTitle("Reembolso de quê? Desconta desta categoria:")
            .setItems(saidas.map { livro.nomeDa(it) }.toTypedArray()) { _, i ->
                mudar(TextosDosCards::corrigido) { it.corrigir(g.id, Categorias.REEMBOLSO, saidas[i], Alcance.SO_ESTE) }
            }
            .setNegativeButton("Fechar", null)
            .show()
    }

    private fun escolherAlcance(g: Gasto, categoria: String) {
        if (soEste || !Livro.ler(tela).podeLembrar(g, categoria)) {
            mudar(TextosDosCards::corrigido) { it.corrigir(g.id, categoria, "", Alcance.SO_ESTE) }
            return
        }
        val quem = TextosDosCards.daqui(g)
        val outros = Livro.ler(tela).osQueACorrecaoLeva(g).size
        val nomes = arrayOf("Só este", "Este e os próximos $quem" + (if (outros == 0) "" else if (outros == 1) " (e mais 1 que já está aqui)" else " (e mais $outros que já estão aqui)"), if (g.especie == Especie.COMPRA) "Este, e perguntar sempre neste lugar" else "Este, e perguntar sempre desta pessoa")
        AlertDialog.Builder(tela)
            .setTitle(Livro.ler(tela).nomeDa(categoria) + ": vale para quais?")
            .setItems(nomes) { _, i ->
                mudar(TextosDosCards::corrigido) { it.corrigir(g.id, categoria, "", Alcance.entries[i]) }
            }
            .setNegativeButton("Fechar", null)
            .show()
    }

    companion object {
        /** As categorias que servem para este gasto. Sem saber se entrou ou saiu, aparecem todas. [saidas]: as nove e as dele ([LivroCategorias.saidas]). */
        internal fun opcoesPara(g: Gasto, saidas: List<String> = Categorias.SAIDA): List<String> = when {
            g.manual -> listOf(Categorias.SALARIO, Categorias.OUTRAS_ENTRADAS, Categorias.IGNORAR)
            g.pedeEntrada -> Categorias.ENTRADA + Categorias.SISTEMA
            g.sinal == ResumoAviso.Sinal.NENHUM -> saidas + Categorias.ENTRADA + Categorias.SISTEMA
            else -> saidas + Categorias.SISTEMA
        }

        private fun nomeNaLista(c: String, nomeDa: (String) -> String) = when (c) {
            Categorias.E_MEU -> "É meu (entre contas minhas)"
            Categorias.IGNORAR -> "Ignorar (não conta)"
            Categorias.REEMBOLSO -> "Reembolso (desconta de um gasto)"
            Categorias.FATURA -> "Fatura (pagou outro cartão)"
            Categorias.DIVISAO -> "Divisão (devolvi a parte de alguém)"
            else -> nomeDa(c)
        }
    }
}
