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
import kotlin.math.floor

/** Barra horizontal de 0 a 1 com um traço opcional em [marca] (o mês passado, ou o que recebi). Sem biblioteca de gráfico. */
internal class BarraComMarca(ctx: Context, private val fracao: Float, private val marca: Float?, cor: Int) : View(ctx) {
    private val d = resources.displayMetrics.density
    private val trilho = Paint().apply { color = Cores.AREIA }
    private val cheio = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cor }
    private val tinta = Paint().apply { color = Cores.TINTA }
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

/**
 * A barra de "Onde foi", em quadradinhos do mesmo valor, com um traço no mês passado. [noMaior] é quantos quadradinhos tem a barra maior
 * da tela (até 20); o último aparece só em parte. Sem trilho: contar os quadradinhos já diz o tamanho.
 */
internal class BarraDeQuadrados(ctx: Context, private val fracao: Float, private val marca: Float?, private val noMaior: Float, cor: Int) : View(ctx) {
    private val d = resources.displayMetrics.density
    private val cheio = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cor }
    private val tinta = Paint().apply { color = Cores.TINTA }
    private val folga = Paint().apply { color = Color.WHITE }

    override fun onMeasure(larguraSpec: Int, alturaSpec: Int) =
        setMeasuredDimension(MeasureSpec.getSize(larguraSpec), (ALTURA_DP * d).toInt())

    override fun onDraw(canvas: Canvas) {
        val passo = minOf(width / CABEM, (ALTURA_DP - 4 + FOLGA_DP) * d)
        val lado = passo - FOLGA_DP * d
        val topo = (height - lado) / 2
        /** Um valor cheio cai no meio da folga entre dois quadradinhos. */
        fun x(quadrados: Float): Float = floor(quadrados).let { inteiros ->
            val parte = quadrados - inteiros
            inteiros * passo + if (parte < 0.001f) -FOLGA_DP * d / 2 else parte * lado
        }
        val tem = fracao.coerceIn(0f, 1f) * noMaior
        var i = 0
        while (i < tem - 0.001f) {
            val parte = minOf(1f, tem - i)
            val comeco = i * passo
            // Um gasto pequeno ainda aparece.
            val fim = comeco + maxOf(lado * parte, 2 * d)
            val raio = minOf(2 * d, (fim - comeco) / 2)
            canvas.drawRoundRect(comeco, topo, fim, topo + lado, raio, raio, cheio)
            i++
        }
        val m = marca ?: return
        val meio = x(m.coerceIn(0f, 1f) * noMaior).coerceIn(2 * d, width - 2 * d)
        canvas.drawRect(meio - 2.5f * d, 0f, meio + 2.5f * d, height.toFloat(), folga)
        canvas.drawRect(meio - 1.5f * d, 0f, meio + 1.5f * d, height.toFloat(), tinta)
    }

    private companion object {
        const val ALTURA_DP = 18
        const val FOLGA_DP = 3
        const val CABEM = 20f
    }
}

/** O gasto somado dia a dia: este mês em tangerina escura até hoje, o mês passado inteiro em cinza. Os números estão também em texto na tela. */
internal class GraficoRitmo(ctx: Context, private val r: Ritmo) : View(ctx) {
    private val d = resources.displayMetrics.density
    private val letra = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Cores.TINTA_CLARA
        typeface = Pecas.letra(ctx)
        // sp: acompanha o tamanho de letra que o Isaac escolheu no celular.
        textSize = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, 13f, resources.displayMetrics)
    }
    private val letraHoje = Paint(letra).apply { color = Cores.TINTA; typeface = Typeface.create(Pecas.letra(ctx), Typeface.BOLD) }
    private val grade = Paint().apply { color = Cores.LINHA; strokeWidth = d }
    private val eixo = Paint().apply { color = Cores.EIXO; strokeWidth = d }
    private val deste = traco(Cores.TANGERINA_ESCURA, 3f)
    private val doPassado = traco(Cores.CINZA, 2f)
    private val ponto = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Cores.TANGERINA_ESCURA }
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
        canvas.drawPath(caminho(r.anterior), doPassado)
        canvas.drawPath(caminho(r.atual), deste)

        val px = x(r.atual.size)
        val py = y(r.atual.last())
        canvas.drawCircle(px, py, 8 * d, anel)
        canvas.drawCircle(px, py, 6 * d, ponto)
        val hoje = "hoje"
        val largura = letraHoje.measureText(hoje)
        canvas.drawText(hoje, (px - largura / 2).coerceIn(esquerda, direita - largura), py - 11 * d, letraHoje)

        canvas.drawText(r.inicio, esquerda, height - 3 * d, letra)
        r.fim?.let { canvas.drawText(it, direita - letra.measureText(it), height - 3 * d, letra) }
    }

    private companion object { const val ALTURA_DP = 150 }
}
