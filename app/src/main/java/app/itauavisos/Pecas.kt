package app.itauavisos

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/** As peças com que a tela Gastos se desenha: texto, botão e moldura, iguais em todos os blocos. */
internal class Pecas(private val ctx: Context) {
    fun coluna() = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    fun linha() = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }

    fun rotulo(t: String, tamanho: Float, cor: Int = CoresGastos.TINTA, forte: Boolean = false) = TextView(ctx).apply {
        text = t
        textSize = tamanho
        setTextColor(cor)
        if (forte) setTypeface(typeface, Typeface.BOLD)
    }

    fun titulo(t: String, tamanho: Float = 18f) = rotulo(t, tamanho, forte = true).also { if (Build.VERSION.SDK_INT >= 28) it.isAccessibilityHeading = true }

    /** Botão de texto comum, sem maiúsculas, com a altura mínima de toque e o fundo claro das telas. */
    fun botao(t: String, fundo: Int = CoresGastos.TRILHO, acao: () -> Unit) = Button(ctx).apply {
        text = t
        isAllCaps = false
        setTextColor(CoresGastos.TINTA)
        minHeight = dp(TOQUE_DP)
        minimumHeight = dp(TOQUE_DP)
        stateListAnimator = null
        background = tocavel(moldura(fundo, 12))
        setPadding(dp(16), 0, dp(16), 0)
        setOnClickListener { acao() }
    }

    fun moldura(cor: Int, raio: Int, borda: Int? = null, largura: Int = 1) = GradientDrawable().apply {
        setColor(cor)
        cornerRadius = dp(raio).toFloat()
        if (borda != null) setStroke(dp(largura), borda)
    }

    /** A onda que o Android mostra debaixo do dedo, por cima de [fundo]. Sem fundo, ela fica no retângulo da vista. */
    fun tocavel(fundo: Drawable?): Drawable =
        RippleDrawable(ColorStateList.valueOf(Color.parseColor("#22000000")), fundo, if (fundo == null) moldura(Color.WHITE, 0) else null)

    /** O texto encolhe até caber na largura, em vez de sair cortado. */
    fun encolher(v: TextView, menor: Int, maior: Int) = v.setAutoSizeTextTypeUniformWithConfiguration(menor, maior, 1, TypedValue.COMPLEX_UNIT_SP)

    fun sp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, ctx.resources.displayMetrics).toInt()
    fun dp(v: Int) = (v * ctx.resources.displayMetrics.density).toInt()

    companion object {
        const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
        /** A menor altura que se toca bem com o polegar (recomendação do Android). */
        const val TOQUE_DP = 48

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
