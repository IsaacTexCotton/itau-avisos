package app.itauavisos

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Build
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/** As peças com que as telas se desenham: texto, botão, recado e moldura, iguais em todas. A letra vem do tema (Figtree). */
internal class Pecas(internal val ctx: Context) {
    fun coluna() = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    fun linha() = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }

    fun rotulo(t: String, tamanho: Float, cor: Int = Cores.TINTA, forte: Boolean = false) = TextView(ctx).apply {
        text = t
        textSize = tamanho
        setTextColor(cor)
        if (forte) setTypeface(typeface, Typeface.BOLD)
    }

    fun titulo(t: String, tamanho: Float = 17f) = rotulo(t, tamanho, forte = true).also { if (Build.VERSION.SDK_INT >= 28) it.isAccessibilityHeading = true }

    /** Botão de texto, sem maiúsculas, com a altura mínima de toque. Em areia; em tinta, é a ação principal da tela. */
    fun botao(t: String, fundo: Int = Cores.AREIA, acao: () -> Unit) = Button(ctx).apply {
        text = t
        isAllCaps = false
        textSize = 15f
        setTypeface(typeface, Typeface.BOLD)
        val escuro = fundo == Cores.TINTA
        val letra = if (escuro) Color.WHITE else Cores.TINTA
        // Desligado, a letra fica apagada.
        setTextColor(ColorStateList(arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf()), intArrayOf(letra and 0x80FFFFFF.toInt(), letra)))
        minHeight = dp(TOQUE_DP)
        minimumHeight = dp(TOQUE_DP)
        stateListAnimator = null
        background = tocavel(moldura(fundo, 12), escuro)
        comFoco(this, escuro)
        setPadding(dp(16), 0, dp(16), 0)
        setOnClickListener { acao() }
    }

    fun desenho(res: Int, lado: Int) = ImageView(ctx).apply {
        setImageResource(res)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        layoutParams = LinearLayout.LayoutParams(dp(lado), dp(lado))
    }

    /** Botão só com desenho, para a faixa do topo. [nome] é o que o leitor de tela diz e o que aparece ao segurar. */
    fun botaoDeDesenho(res: Int, nome: String, acao: () -> Unit) = ImageButton(ctx).apply {
        setImageResource(res)
        contentDescription = nome
        tooltipText = nome
        background = RippleDrawable(ColorStateList.valueOf(ONDA), null, null)
        comFoco(this)
        layoutParams = LinearLayout.LayoutParams(dp(TOQUE_DP), dp(TOQUE_DP))
        setOnClickListener { acao() }
    }

    /** Botão com o desenho em cima e o nome escrito embaixo, para a faixa do topo: um aviso que manda tocar nele precisa que o nome esteja à vista. */
    fun botaoComNome(res: Int, nome: String, acao: () -> Unit) = Button(ctx).apply {
        text = nome
        contentDescription = nome
        isAllCaps = false
        isSingleLine = true
        ellipsize = null
        textSize = 13f
        setTextColor(Cores.TINTA)
        setCompoundDrawablesWithIntrinsicBounds(0, res, 0, 0)
        gravity = Gravity.CENTER
        minWidth = dp(TOQUE_DP)
        minimumWidth = dp(TOQUE_DP)
        minHeight = dp(TOQUE_DP)
        minimumHeight = dp(TOQUE_DP)
        setPadding(dp(4), dp(4), dp(4), dp(4))
        stateListAnimator = null
        background = tocavel(null)
        comFoco(this)
        setOnClickListener { acao() }
    }

    /** Uma frase que o Isaac precisa ver. Com [aoTocar], pede uma ação: borda e texto em vinho, e o toque leva a quem resolve. */
    fun recado(t: String, aoTocar: (() -> Unit)? = null) = faixa(t, R.drawable.ic_atencao, if (aoTocar == null) Cores.TINTA else Cores.VINHO, aoTocar).apply {
        background = if (aoTocar == null) moldura(Cores.AREIA, 12) else tocavel(moldura(Color.WHITE, 12, Cores.VINHO, 2))
    }

    /** A leitura parou: o recado mais forte, todo em vinho. */
    fun parada(t: String, aoTocar: (() -> Unit)? = null) = faixa(t, R.drawable.ic_parado, Color.WHITE, aoTocar).apply {
        background = moldura(Cores.VINHO, 12).let { if (aoTocar == null) it else tocavel(it, escuro = true) }
    }

    private fun faixa(t: String, desenho: Int, cor: Int, aoTocar: (() -> Unit)?) = rotulo(t, 15f, cor, forte = true).apply {
        minHeight = dp(TOQUE_DP)
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(12), dp(8), dp(12), dp(8))
        compoundDrawablePadding = dp(10)
        // A seta no fim mostra que o recado se toca.
        val seta = if (aoTocar == null) null else ctx.getDrawable(R.drawable.ic_seta)?.mutate()?.apply { setTint(cor); setBounds(0, 0, dp(20), dp(20)) }
        setCompoundDrawablesRelative(ctx.getDrawable(desenho)?.apply { setBounds(0, 0, dp(22), dp(22)) }, null, seta, null)
        if (aoTocar != null) {
            isFocusable = true
            comFoco(this, escuro = cor == Color.WHITE)
            accessibilityDelegate = comoBotao("abrir as Verificações")
            setOnClickListener { aoTocar() }
        }
    }

    fun moldura(cor: Int, raio: Int, borda: Int? = null, largura: Int = 1) = GradientDrawable().apply {
        setColor(cor)
        cornerRadius = dp(raio).toFloat()
        if (borda != null) setStroke(dp(largura), borda)
    }

    /** A onda que o Android mostra debaixo do dedo, por cima de [fundo]. Sem fundo, ela fica no retângulo da vista. */
    fun tocavel(fundo: Drawable?, escuro: Boolean = false): Drawable =
        RippleDrawable(ColorStateList.valueOf(if (escuro) ONDA_CLARA else ONDA), fundo, if (fundo == null) moldura(Color.WHITE, 0) else null)

    /** O contorno de quem está no foco do teclado: em tinta, ou branco sobre fundo escuro. Com o dedo não aparece. */
    fun comFoco(v: View, escuro: Boolean = false) {
        v.foreground = StateListDrawable().apply {
            val contorno = moldura(Color.TRANSPARENT, 10, if (escuro) Color.WHITE else Cores.TINTA, 2)
            addState(intArrayOf(android.R.attr.state_focused), InsetDrawable(contorno, dp(2)))
        }
    }

    /** O texto encolhe até caber na largura, em vez de sair cortado. */
    fun encolher(v: TextView, menor: Int, maior: Int) = v.setAutoSizeTextTypeUniformWithConfiguration(menor, maior, 1, TypedValue.COMPLEX_UNIT_SP)

    fun sp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, ctx.resources.displayMetrics).toInt()
    fun dp(v: Int) = (v * ctx.resources.displayMetrics.density).toInt()

    companion object {
        const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
        /** A menor altura que se toca bem com o polegar (recomendação do Android). */
        const val TOQUE_DP = 48
        private const val ONDA = 0x22000000
        private const val ONDA_CLARA = 0x40FFFFFF

        /** A letra do Canhoto para quem desenha direto na tela (os gráficos). */
        fun letra(ctx: Context): Typeface = ctx.resources.getFont(R.font.figtree)

        /** O leitor de tela diz "botão" (e "selecionado") nas caixas e linhas que se tocam. [acao]: o que o toque faz, em palavras. */
        fun comoBotao(acao: String? = null) = object : View.AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.className = Button::class.java.name
                if (acao != null) info.addAction(AccessibilityNodeInfo.AccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK, acao))
            }
        }
    }
}
