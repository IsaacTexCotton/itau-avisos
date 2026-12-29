package app.itauavisos

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextWatcher
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.CheckedTextView
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import app.itauavisos.Pecas.Companion.MATCH
import app.itauavisos.Pecas.Companion.WRAP
import app.itauavisos.core.Especie
import app.itauavisos.core.Gasto
import app.itauavisos.core.Horas
import app.itauavisos.core.LivroCategorias
import app.itauavisos.core.ProblemaDoNome
import app.itauavisos.core.Proprias
import app.itauavisos.core.TextosGastos
import app.itauavisos.core.TextosGuardado

/**
 * A janela de criar uma categoria dele: o nome e, embaixo, o que já está em Outros, para ele marcar o que também entra nela
 * ([LivroCategorias.emOutros]). Nada vem marcado. O nome é conferido enquanto ele digita. Ela não guarda nada: quem abre é que guarda.
 * A mesma janela, sem a lista, muda o nome de uma que já existe.
 */
internal class CriarCategoria(private val tela: Activity) {
    /** [ids]: o que vai para ela de qualquer jeito, e por isso não aparece na lista. */
    fun abrir(ids: List<String>, criar: (nome: String, tambem: List<String>) -> Unit) = abrir(null, Livro.ler(tela).emOutros(ids), "Criar", criar)

    /** Só o campo do nome, já com o de agora. [codigo] pode ainda não ter nome neste celular. */
    fun mudarNome(codigo: String, guardar: (nome: String) -> Unit) = abrir(codigo, emptyList(), "Guardar") { nome, _ -> guardar(nome) }

    /** [codigo]: a que ele está renomeando, ou null para uma nova. */
    private fun abrir(codigo: String?, outros: List<Gasto>, botao: String, feito: (nome: String, tambem: List<String>) -> Unit) {
        val livro = Livro.ler(tela)
        val construtor = AlertDialog.Builder(tela)
        val p = Pecas(construtor.context)
        val titulo = p.titulo("Nome da categoria").apply { setPadding(p.dp(24), p.dp(20), p.dp(24), p.dp(8)) }
        val recado = p.rotulo("", 14f).apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        val campo = campo(p)
        livro.proprias.firstOrNull { it.codigo == codigo }?.let { campo.setText(it.nome); campo.setSelection(campo.length()) }
        titulo.labelFor = campo.id
        val lista = if (outros.isEmpty()) null else lista(p, outros)
        // O campo e o recado ficam parados; a pergunta e os gastos rolam, porque com letra grande não cabe tudo.
        val corpo = p.coluna().apply {
            val aosLados = { topo: Int -> LinearLayout.LayoutParams(MATCH, WRAP).apply { marginStart = p.dp(24); marginEnd = p.dp(24); topMargin = p.dp(topo) } }
            addView(campo, aosLados(0))
            addView(recado, aosLados(4))
            if (lista != null) addView(lista, LinearLayout.LayoutParams(MATCH, WRAP, 1f))
        }
        val janela = construtor.setCustomTitle(titulo).setView(corpo)
            .setNegativeButton("Cancelar", null)
            .setPositiveButton(botao) { _, _ -> feito(campo.text.toString(), if (lista == null) emptyList() else outros.filterIndexed { i, _ -> lista.isItemChecked(i + lista.headerViewsCount) }.map { it.id }) }
            .show()
        fun conferir() {
            val nome = campo.text.toString()
            val problema = livro.problemaDoNome(nome, codigo)
            recado.text = if (problema != null) explicar(problema) else livro.nomeParecido(nome, codigo)?.let { "Parecido com $it, que já existe." }.orEmpty()
            recado.setTextColor(if (problema != null) Cores.VINHO else Cores.TINTA_CLARA)
            janela.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = problema == null
        }
        campo.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(s: Editable?) = conferir()
        })
        conferir()
    }

    private fun campo(p: Pecas) = EditText(p.ctx).apply {
        id = View.generateViewId()
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        isSingleLine = true
        filters = arrayOf(InputFilter.LengthFilter(Proprias.TAMANHO_NOME))
        textSize = 17f
        setTextColor(Cores.TINTA)
        background = p.moldura(Color.WHITE, 12, Cores.TINTA, 2)
        setPadding(p.dp(14), p.dp(10), p.dp(14), p.dp(10))
        minHeight = p.dp(Pecas.TOQUE_DP)
        importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
    }

    private fun lista(p: Pecas, outros: List<Gasto>) = ListView(p.ctx).apply {
        val pergunta = p.rotulo("Algum destes, que estão em Outros, também entra nela?", 15f, forte = true).apply { setPadding(p.dp(24), p.dp(8), p.dp(24), p.dp(4)) }
        addHeaderView(pergunta, null, false)
        divider = ColorDrawable(Color.TRANSPARENT)
        choiceMode = ListView.CHOICE_MODE_MULTIPLE
        adapter = object : BaseAdapter() {
            override fun getCount() = outros.size
            override fun getItem(i: Int) = outros[i]
            override fun getItemId(i: Int) = i.toLong()
            override fun getView(i: Int, velha: View?, pai: ViewGroup?): View = ((velha as? CheckedTextView) ?: linha(p)).apply { text = descrever(outros[i]) }
        }
    }

    /** O quadradinho no começo da linha, como nas outras janelas de marcar. */
    private fun linha(p: Pecas) = CheckedTextView(p.ctx).apply {
        textSize = 15f
        setTextColor(Cores.TINTA)
        minHeight = p.dp(Pecas.TOQUE_DP)
        gravity = android.view.Gravity.CENTER_VERTICAL
        setPadding(p.dp(20), p.dp(6), p.dp(24), p.dp(6))
        compoundDrawablePadding = p.dp(12)
        val estilo = context.obtainStyledAttributes(intArrayOf(android.R.attr.listChoiceIndicatorMultiple))
        setCompoundDrawablesRelativeWithIntrinsicBounds(estilo.getDrawable(0), null, null, null)
        estilo.recycle()
    }

    /** Duas linhas: o valor e o nome, e embaixo o dia e, se não foi compra, o que é. */
    private fun descrever(g: Gasto): CharSequence = SpannableStringBuilder((if (g.entrou) "+ " else "") + TextosGastos.reais(g.centavos) + " · " + g.nome).apply {
        setSpan(StyleSpan(Typeface.BOLD), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        val primeira = length
        val tipo = if (g.especie == Especie.PIX_ENVIADO) "Pix" else g.tipo
        append("\n").append(TextosGuardado.curto(Horas.dia(g.ms))).append(if (tipo.isEmpty()) "" else " · $tipo")
        setSpan(ForegroundColorSpan(Cores.TINTA_CLARA), primeira, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        setSpan(RelativeSizeSpan(0.85f), primeira, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }

    companion object {
        /** Por que o nome não serve. Vazio, o botão apagado já diz. */
        fun explicar(problema: ProblemaDoNome): String = when (problema) {
            ProblemaDoNome.VAZIO -> ""
            ProblemaDoNome.JA_EXISTE -> "Já existe uma categoria com esse nome."
            ProblemaDoNome.RESERVADO -> "O app já usa esse nome."
            ProblemaDoNome.CHEIO -> "Você já tem ${Proprias.MAXIMO} categorias suas."
        }
    }
}
