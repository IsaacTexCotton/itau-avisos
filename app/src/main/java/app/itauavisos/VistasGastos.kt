package app.itauavisos

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.view.View
import app.itauavisos.core.Ritmo
import app.itauavisos.core.TextosGastos

/** As cores da tela Gastos (o app só tem tema claro). O sentido nunca depende só da cor: sempre há texto junto. */
internal object CoresGastos {
    val AZUL = Color.parseColor("#1565C0")
    val AZUL_CLARO = Color.parseColor("#84B9F3")
    val CINZA_TEXTO = Color.parseColor("#5F5F5F")
    val CINZA_BARRA = Color.parseColor("#8B8B8B")
    val TRILHO = Color.parseColor("#EEF1F4")
    val GRADE = Color.parseColor("#E7E7E7")
    val EIXO = Color.parseColor("#C2C2C2")
    val TINTA = Color.parseColor("#191919")
    val VERMELHO = Color.parseColor("#B71C1C")
    val AMARELO = Color.parseColor("#FFE082")

    /** Fundo e texto de cada tom do calendário, do dia sem gasto ao gasto maior. */
    val TONS = listOf("#F1F3F5" to "#5F5F5F", "#D6E7FA" to "#191919", "#A9CDF5" to "#191919", "#4A8FDC" to "#0B0B0B", "#0F4A96" to "#FFFFFF")
        .map { (fundo, texto) -> Color.parseColor(fundo) to Color.parseColor(texto) }
}

/** Barra horizontal de 0 a 1 com um traço opcional em [marca] (o mês passado, ou o que recebi). Sem biblioteca de gráfico. */
internal class BarraComMarca(ctx: Context, private val fracao: Float, private val marca: Float?, cor: Int) : View(ctx) {
    private val d = resources.displayMetrics.density
    private val trilho = Paint().apply { color = CoresGastos.TRILHO }
    private val cheio = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cor }
    private val tinta = Paint().apply { color = CoresGastos.TINTA }
    private val folga = Paint().apply { color = Color.WHITE }

    override fun onMeasure(larguraSpec: Int, alturaSpec: Int) =
        setMeasuredDimension(MeasureSpec.getSize(larguraSpec), (ALTURA_DP * d).toInt())

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val topo = 4 * d
        val base = height - 4 * d
        canvas.drawRect(0f, topo, w, base, trilho)
        val fim = w * fracao.coerceIn(0f, 1f)
        if (fim > 0f) {
            // Canto redondo só na ponta: a barra nasce reta na linha de partida.
            val raio = minOf(4 * d, fim / 2)
            canvas.drawRoundRect(0f, topo, fim, base, raio, raio, cheio)
            canvas.drawRect(0f, topo, fim - raio, base, cheio)
        }
        val m = marca ?: return
        val x = (w * m.coerceIn(0f, 1f)).coerceIn(2 * d, w - 2 * d)
        canvas.drawRect(x - 3 * d, 0f, x + 3 * d, height.toFloat(), folga)
        canvas.drawRect(x - 1.5f * d, 0f, x + 1.5f * d, height.toFloat(), tinta)
    }

    private companion object { const val ALTURA_DP = 20 }
}

/** O gasto somado dia a dia: este mês em azul até hoje, o mês passado inteiro em cinza. Os números estão também em texto na tela. */
internal class GraficoRitmo(ctx: Context, private val r: Ritmo) : View(ctx) {
    private val d = resources.displayMetrics.density
    private val letra = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = CoresGastos.CINZA_TEXTO
        // sp: acompanha o tamanho de letra que o Isaac escolheu no celular.
        textSize = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, 12f, resources.displayMetrics)
    }
    private val letraHoje = Paint(letra).apply { color = CoresGastos.TINTA; typeface = Typeface.DEFAULT_BOLD }
    private val grade = Paint().apply { color = CoresGastos.GRADE; strokeWidth = d }
    private val eixo = Paint().apply { color = CoresGastos.EIXO; strokeWidth = d }
    private val azul = traco(CoresGastos.AZUL, 3f)
    private val cinza = traco(CoresGastos.CINZA_BARRA, 2f)
    private val ponto = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = CoresGastos.AZUL }
    private val anel = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }

    init { contentDescription = r.descricao }

    private fun traco(cor: Int, dp: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = cor
        style = Paint.Style.STROKE
        strokeWidth = dp * d
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }

    override fun onMeasure(larguraSpec: Int, alturaSpec: Int) =
        setMeasuredDimension(MeasureSpec.getSize(larguraSpec), (ALTURA_DP * d + 2 * letra.textSize).toInt())

    override fun onDraw(canvas: Canvas) {
        val rotulos = r.referencias.map { it to TextosGastos.inteiros(it) }
        val direita = width - (rotulos.maxOfOrNull { letra.measureText(it.second) } ?: 0f) - 6 * d
        val esquerda = 2 * d
        val base = height - letra.textSize - 8 * d
        val topo = letra.textSize + 10 * d          // espaço para a palavra "hoje" acima do ponto
        val passos = maxOf(r.atual.size, r.anterior.size)
        fun x(dia: Int) = esquerda + (direita - esquerda) * dia / passos
        fun y(v: Long) = base - (base - topo) * (v.coerceIn(0L, r.maximo).toFloat() / r.maximo)

        for ((valor, texto) in rotulos) {
            canvas.drawLine(esquerda, y(valor), direita, y(valor), grade)
            canvas.drawText(texto, direita + 6 * d, y(valor) + letra.textSize / 3, letra)
        }
        canvas.drawLine(esquerda, base, direita, base, eixo)

        fun caminho(valores: List<Long>) = Path().apply {
            moveTo(x(0), y(0))
            valores.forEachIndexed { i, v -> lineTo(x(i + 1), y(v)) }
        }
        canvas.drawPath(caminho(r.anterior), cinza)
        canvas.drawPath(caminho(r.atual), azul)

        val px = x(r.atual.size)
        val py = y(r.atual.last())
        canvas.drawCircle(px, py, 8 * d, anel)
        canvas.drawCircle(px, py, 6 * d, ponto)
        val hoje = "hoje"
        val largura = letraHoje.measureText(hoje)
        canvas.drawText(hoje, (px - largura / 2).coerceIn(esquerda, direita - largura), py - 11 * d, letraHoje)

        canvas.drawText(r.inicio, esquerda, height - 3 * d, letra)
        val fim = "fim do mês"
        canvas.drawText(fim, direita - letra.measureText(fim), height - 3 * d, letra)
    }

    private companion object { const val ALTURA_DP = 150 }
}
