package app.itauavisos

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Typeface
import android.text.SpannableString
import android.text.Spanned
import android.text.style.StyleSpan
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.Toast
import app.itauavisos.Pecas.Companion.MATCH
import app.itauavisos.Pecas.Companion.WRAP
import app.itauavisos.core.Categorias
import app.itauavisos.core.LivroCategorias
import app.itauavisos.core.ProblemaDoNome
import app.itauavisos.core.Proprias
import app.itauavisos.core.TextosGastos

/**
 * O que ele faz com uma categoria dele, embaixo dos gastos dela em Onde foi: mudar o nome, juntar com outra ou apagar. Juntar e apagar são a mesma
 * coisa: os gastos vão para onde ele disser, e o total do mês não muda. Não tem Desfazer, e a última janela diz isso. [aoMudar] redesenha a tela.
 */
internal class CuidarDaCategoria(private val tela: Activity, private val aoMudar: () -> Unit) {
    private val p = Pecas(tela)

    /** As linhas de toque para a janela dos gastos de [codigo]. [fechar] fecha essa janela antes de abrir a próxima. */
    fun acoes(codigo: String, fechar: () -> Unit): LinearLayout = p.coluna().apply {
        val ela = Livro.ler(tela).proprias.firstOrNull { it.codigo == codigo }
        setPadding(0, p.dp(4), 0, 0)
        addView(acao(if (ela == null) "Dar um nome" else "Mudar o nome") { fechar(); mudarNome(codigo) })
        // A que veio de outro celular não sai: os gastos velhos dela não estão neste, e o script não saberia para onde foram.
        if (ela != null && ela.criadaMs > 0) addView(acao("Juntar com outra ou apagar") { fechar(); escolherDestino(codigo) })
    }

    private fun acao(nome: String, aoTocar: () -> Unit): View = p.coluna().apply {
        addView(View(tela).apply { setBackgroundColor(Cores.LINHA) }, LinearLayout.LayoutParams(MATCH, p.dp(1)).apply { marginStart = p.dp(24); marginEnd = p.dp(24) })
        addView(p.rotulo(nome, 15f, forte = true).apply {
            minHeight = p.dp(Pecas.TOQUE_DP)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(p.dp(24), p.dp(4), p.dp(24), p.dp(4))
            isFocusable = true
            background = p.tocavel(null)
            p.comFoco(this)
            accessibilityDelegate = Pecas.comoBotao()
            setOnClickListener { aoTocar() }
        }, LinearLayout.LayoutParams(MATCH, WRAP))
    }

    private fun mudarNome(codigo: String) {
        val livro = Livro.ler(tela)
        // Com 20 dele, ele sabe antes de digitar um nome que não seria aceito.
        if (livro.proprias.size >= Proprias.MAXIMO && livro.proprias.none { it.codigo == codigo }) return dizer(CriarCategoria.explicar(ProblemaDoNome.CHEIO))
        CriarCategoria(tela).mudarNome(codigo) { nome -> mudar({ "O nome agora é ${Livro.ler(tela).nomeDa(codigo)}." }) { it.darNomeA(codigo, nome) } }
    }

    private fun escolherDestino(codigo: String) {
        val livro = Livro.ler(tela)
        val (quantos, soma) = livro.resumoDaPropria(codigo)
        if (quantos == 0) return confirmar(codigo, Categorias.OUTROS)
        val destinos = listOf(Categorias.OUTROS) + livro.proprias.map { it.codigo }.filter { it != codigo }
        val nomes = listOf<CharSequence>(SpannableString(Categorias.OUTROS).apply { setSpan(StyleSpan(Typeface.BOLD), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }) + destinos.drop(1).map { livro.nomeDa(it) } + "Outra categoria"
        val valor = TextosGastos.reais(soma)
        janela(codigo, if (quantos == 1) "É 1 gasto, $valor. Para onde ele vai?" else "São $quantos gastos, $valor. Para onde eles vão?")
            .setItems(nomes.toTypedArray()) { _, i -> if (i < destinos.size) confirmar(codigo, destinos[i]) else escolherDasNove(codigo, quantos) }
            .show()
    }

    /** As oito do app que faltam: Outros já estava na janela de antes. */
    private fun escolherDasNove(codigo: String, quantos: Int) {
        val oito = Categorias.SAIDA - Categorias.OUTROS
        janela(codigo, if (quantos == 1) "Para onde ele vai?" else "Para onde eles vão?").setItems(oito.toTypedArray()) { _, i -> confirmar(codigo, oito[i]) }.show()
    }

    private fun confirmar(codigo: String, destino: String) {
        val livro = Livro.ler(tela)
        val (quantos, soma) = livro.resumoDaPropria(codigo)
        val ela = livro.nomeDa(codigo); val para = livro.nomeDa(destino); val valor = TextosGastos.reais(soma)
        val vao = when (quantos) { 0 -> "Nenhum gasto está nela."; 1 -> "O gasto, $valor, vai para $para."; else -> "Os $quantos gastos, $valor, vão para $para." }
        val foram = when (quantos) { 0 -> ""; 1 -> " 1 gasto foi para $para."; else -> " $quantos gastos foram para $para." }
        janela(codigo, "$vao Não dá para desfazer.").setPositiveButton("Apagar") { _, _ -> mudar({ "$ela saiu.$foram" }) { it.tirarPropria(codigo, destino) } }.show()
    }

    /** O título e a frase no alto: com uma lista embaixo, a janela comum não mostraria a frase. */
    private fun janela(codigo: String, frase: String) = AlertDialog.Builder(tela).setNegativeButton("Cancelar", null).setCustomTitle(p.coluna().apply {
        setPadding(p.dp(24), p.dp(20), p.dp(24), p.dp(8))
        addView(p.titulo("Apagar ${Livro.ler(tela).nomeDa(codigo)}?"))
        addView(p.rotulo(frase, 15f), LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = p.dp(4) })
    })

    private fun mudar(deu: () -> String, acao: (LivroCategorias) -> Boolean) {
        val feito = Livro.tentar(tela, acao)
        dizer(if (feito == null) Livro.SEM_GRAVAR else if (feito) deu() else "Isto mudou. Confira de novo.")
        if (feito != true) return
        Envio.pedirSeFalta(tela)
        aoMudar()
    }

    private fun dizer(t: String) = Toast.makeText(tela, t, Toast.LENGTH_LONG).show()
}
