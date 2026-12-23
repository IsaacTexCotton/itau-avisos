package app.itauavisos

import android.app.Activity
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import app.itauavisos.Pecas.Companion.MATCH
import app.itauavisos.Pecas.Companion.WRAP

/**
 * Branco, com a parte atrás da barra de status em tangerina. Do Android 15 em diante a tela vai até a borda e a cor da barra de status
 * do tema não vale mais: quem pinta é a tela. [vista] usa fitsSystemWindows, então o espaço da barra é a folga de cima dela.
 */
internal class FundoComFaixa(private val vista: View) : Drawable() {
    private val faixa = Paint().apply { color = Cores.TANGERINA }
    override fun draw(canvas: Canvas) {
        canvas.drawColor(Color.WHITE)
        canvas.drawRect(0f, 0f, bounds.right.toFloat(), vista.paddingTop.toFloat(), faixa)
    }
    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(filtro: ColorFilter?) = Unit
    @Deprecated("O Android ainda pede.") override fun getOpacity() = PixelFormat.OPAQUE
}

/** Todas as telas menos Gastos: a faixa tangerina com voltar e o nome da tela, e [conteudo] embaixo. */
internal fun Activity.porPagina(conteudo: View) {
    val p = Pecas(this)
    val barra = p.linha().apply {
        setBackgroundColor(Cores.TANGERINA)
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = p.dp(56)
        setPadding(p.dp(4), 0, p.dp(16), 0)
        addView(p.botaoDeDesenho(R.drawable.ic_voltar, "Voltar") { voltar() })
        addView(p.titulo(title.toString()), LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginStart = p.dp(4) })
    }
    setContentView(p.coluna().apply {
        fitsSystemWindows = true
        background = FundoComFaixa(this)
        addView(barra, LinearLayout.LayoutParams(MATCH, WRAP))
        addView(conteudo, LinearLayout.LayoutParams(MATCH, 0, 1f))
    })
}

/** Uma notificação pode abrir o Diagnóstico ou a conferência sem a tela Gastos por baixo: o voltar da faixa leva a ela, e não para fora. */
private fun Activity.voltar() {
    if (isTaskRoot) startActivity(Intent(this, TelaGastos::class.java))
    finish()
}

/** Uma tela que é uma coluna de textos e botões que rola: Verificações, conferência, diagnóstico e a lista. */
abstract class TelaDeTextos : Activity() {
    internal lateinit var p: Pecas
    internal lateinit var conteudo: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        p = Pecas(this)
        conteudo = p.coluna().apply {
            setPadding(p.dp(16), p.dp(8), p.dp(16), p.dp(24))
            // O foco começa aqui, e não no primeiro campo: a tela abre do começo e sem teclado.
            isFocusableInTouchMode = true
            descendantFocusability = ViewGroup.FOCUS_BEFORE_DESCENDANTS
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        porPagina(ScrollView(this).apply { addView(conteudo) })
    }

    internal fun texto(t: String, tamanho: Float = 15f, negrito: Boolean = false, topo: Int = 6, cor: Int = Cores.TINTA, fixo: Boolean = false, copiavel: Boolean = false): TextView =
        p.rotulo(t, tamanho, cor).also {
            // Um texto que se copia também "se toca" para o leitor de tela: só onde copiar serve para alguma coisa.
            if (copiavel) it.setTextIsSelectable(true)
            if (fixo) it.typeface = Typeface.MONOSPACE
            if (negrito) it.setTypeface(it.typeface, Typeface.BOLD)
            por(it, topo)
        }

    /** Um texto em negrito que abre um assunto: o leitor de tela para nele ao pular de título em título. */
    internal fun subtitulo(t: String, tamanho: Float = 15f, topo: Int = 16) =
        texto(t, tamanho, negrito = true, topo = topo).also { if (Build.VERSION.SDK_INT >= 28) it.isAccessibilityHeading = true }

    /**
     * Refaz a tela sem perder o lugar: o foco do teclado ou do leitor de tela volta para a linha em que estava. [linha]: a que se tocou, quando
     * o foco está numa janela aberta por ela.
     */
    internal fun refazer(linha: Int = -1, desenho: () -> Unit) {
        val vistas = (0 until conteudo.childCount).map { conteudo.getChildAt(it) }
        val teclado = vistas.indexOfFirst { it.isFocused }
        val leitor = vistas.indexOfFirst { it.isAccessibilityFocused }.takeIf { it >= 0 } ?: linha
        conteudo.removeAllViews()
        desenho()
        conteudo.getChildAt(teclado)?.requestFocus()
        if (leitor >= 0) conteudo.post { conteudo.getChildAt(leitor)?.performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null) }
    }

    /** O nome de uma parte da tela, com a linha que a separa da anterior. */
    internal fun secao(t: String) {
        conteudo.addView(View(this).apply { setBackgroundColor(Cores.LINHA) }, LinearLayout.LayoutParams(MATCH, p.dp(1)).apply { topMargin = p.dp(20) })
        por(p.titulo(t), 14)
    }

    /** [principal]: a ação da tela, em tinta. No máximo uma por tela. */
    internal fun botao(t: String, principal: Boolean = false, topo: Int = 8, acao: () -> Unit): Button =
        p.botao(t, if (principal) Cores.TINTA else Cores.AREIA, acao).also { por(it, topo) }

    internal fun por(v: View, topo: Int) = conteudo.addView(v, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = p.dp(topo) })
}
