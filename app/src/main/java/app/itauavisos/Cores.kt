package app.itauavisos

import android.graphics.Color
import app.itauavisos.core.Proprias

/**
 * As cores do Canhoto (docs/superpowers/specs/2026-12-23-canhoto-visual-design.md). O app só tem tema claro. O sentido nunca depende só
 * da cor: sempre há texto ou desenho junto.
 */
internal object Cores {
    /** O topo das telas. Só leva texto em [TINTA]: branco em cima dela não se lê. */
    val TANGERINA = cor("#FF9B42")
    /** Linha, barras e o ponto de hoje. Nunca em texto. */
    val TANGERINA_ESCURA = cor("#D9600A")
    val PESSEGO = cor("#FFE3C9")
    val TINTA = cor("#241307")
    val TINTA_CLARA = cor("#5E5047")
    val AREIA = cor("#F3EEEA")
    val LINHA = cor("#E6DDD6")
    val EIXO = cor("#CFC4BC")
    /** O mês passado e o que está sem categoria, só em gráfico. */
    val CINZA = cor("#85807B")
    /** Gastou mais e leitura parada. */
    val VINHO = cor("#8C1D5A")
    /** Gastou menos. */
    val VERDE = cor("#0B6E69")

    /** Fundo e texto de cada tom do calendário, do dia sem gasto ao gasto maior. */
    val TONS = listOf("#F3EEEA" to "#5E5047", "#FFE3C9" to "#241307", "#FFBF85" to "#241307", "#F08A35" to "#241307", "#A84400" to "#FFFFFF")
        .map { (fundo, texto) -> cor(fundo) to cor(texto) }

    private fun cor(t: String) = Color.parseColor(t)
}

/** O desenho e o fundo claro de cada categoria. Só ajudam a achar: o nome está sempre escrito, em tinta. */
internal object VisualDaCategoria {
    class Visual(val desenho: Int, val fundo: Int)

    private val VISUAIS = mapOf(
        "Mercado" to Visual(R.drawable.cat_mercado, Color.parseColor("#DFE7DB")),
        "Restaurante" to Visual(R.drawable.cat_restaurante, Color.parseColor("#FADEEA")),
        "Transporte" to Visual(R.drawable.cat_transporte, Color.parseColor("#DBE5F4")),
        "Casa" to Visual(R.drawable.cat_casa, Color.parseColor("#E6DEEC")),
        "Saúde" to Visual(R.drawable.cat_saude, Color.parseColor("#DBECEC")),
        "Lazer" to Visual(R.drawable.cat_lazer, Color.parseColor("#F3E9F3")),
        "Assinaturas" to Visual(R.drawable.cat_assinaturas, Color.parseColor("#E9ECFB")),
        "Compras" to Visual(R.drawable.cat_compras, Color.parseColor("#F0EFDD")),
        "Outros" to Visual(R.drawable.cat_outros, Color.parseColor("#E2E3E4")),
    )

    /** A etiqueta é de todas as que ele criou: o que as separa é o nome. */
    private val PROPRIA = Visual(R.drawable.cat_propria, Color.parseColor("#E9E0F5"))

    /** Pelo que está no gasto: das dele, o código, e não o nome. Null para o que não é categoria de gasto ("É meu", "Ignorar") e para um nome que o app não conhece. */
    fun de(nome: String): Visual? = VISUAIS[nome] ?: if (Proprias.ehCodigo(nome)) PROPRIA else null
}
