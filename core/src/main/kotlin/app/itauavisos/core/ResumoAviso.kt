package app.itauavisos.core

/**
 * Leitura curta de um aviso, só para mostrar no widget: sinal, valor e quem, no tamanho que cabe numa linha. A leitura de
 * verdade é a [LeituraAviso]. Não decide nada, e o texto guardado e enviado não muda.
 */
data class ResumoAviso(val sinal: Sinal, val centavos: Long, val quem: String) {
    enum class Sinal { SAIDA, ENTRADA, NENHUM }

    companion object {
        const val TAMANHO_NOME = 28

        /** null quando o aviso não é um movimento com valor (sem valor, valor zero, compra negada, Limite da Conta). */
        fun de(titulo: String, texto: String): ResumoAviso? = LeituraAviso.de(titulo, texto)?.let {
            ResumoAviso(it.sinal, it.centavos, cortar((if (it.parcelas > 1) "${it.quem} (${it.parcelas}x)" else it.quem).trim()))
        }

        private fun cortar(t: String) = if (t.length <= TAMANHO_NOME) t else t.take(TAMANHO_NOME - 1) + "…"
    }
}
