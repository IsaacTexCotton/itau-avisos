package app.itauavisos.core

import java.text.Normalizer

/**
 * Leitura curta de um aviso, só para mostrar no widget: sinal, valor e quem. Segue as mesmas formas que o script lê
 * (script/src/Movimentos.js, lerAviso), mas não decide nada: a planilha continua sendo a leitura oficial, e o texto
 * guardado e enviado não muda. Recebe título e texto já mascarados.
 */
data class ResumoAviso(val sinal: Sinal, val centavos: Long, val quem: String) {
    enum class Sinal { SAIDA, ENTRADA, NENHUM }

    companion object {
        const val TAMANHO_NOME = 28

        private val reValor = Regex("""R\$\s?(\d{1,3}(?:\.\d{3})+|\d+)(?:,(\d{1,2}))?""")
        private val reNegado = Regex("""\b(negad[ao]|recusad[ao]|nao (foi )?aprovad[ao]|nao autorizad[ao])\b""")
        private val reEnviado = Regex("voce enviou|pix enviado|transferencia enviada|voce transferiu")
        private val reRecebido = Regex("voce recebeu|pix recebido|recebeu um pix|transferencia recebida")
        private val reParcelas = Regex("""\b(\d{1,2})\s*x\b""")
        private val reLoja = Regex(""",?\s+em\s+([^,]+?)\.?\s*$""", RegexOption.IGNORE_CASE)
        private val reCnpj = Regex("""\b\d{2}\.?\d{3}\.?\d{3}/?\d{4}-?\d{2}\b""")
        private val reCnpjMascarado = Regex("""[*\d]{2,3}\.[*\d]{3}\.[*\d]{3}/[*\d]{4}-[*\d]{2}""")
        private val reNumeroLongo = Regex("""\d{6,}""")

        /** null quando o aviso não é um movimento com valor (sem valor, valor zero, compra negada, Limite da Conta). */
        fun de(titulo: String, texto: String): ResumoAviso? {
            val n = normalizar("$titulo / $texto")
            if ("entrou no limite da conta" in n) return null
            if (reNegado.containsMatchIn(n)) return null
            val noTexto = reValor.find(texto)
            val valor = noTexto ?: reValor.find(titulo) ?: return null
            val centavos = centavos(valor)
            if (centavos == 0L) return null
            val depois = (if (noTexto != null) texto else titulo).substring(valor.range.last + 1)

            if (reEnviado.containsMatchIn(n)) return ResumoAviso(Sinal.SAIDA, centavos, nome(nomeDepois(depois, "para")))
            if (reRecebido.containsMatchIn(n)) return ResumoAviso(Sinal.ENTRADA, centavos, nome(nomeDepois(depois, "de|do|da")))
            val loja = reLoja.find(texto)?.groupValues?.get(1).orEmpty()
            if ("estorn" in n) return ResumoAviso(Sinal.ENTRADA, centavos, nome(loja))
            if (Regex("""\bcompra\b""").containsMatchIn(n)) {
                val qtd = reParcelas.find(n)?.groupValues?.get(1)?.toIntOrNull() ?: 1
                return ResumoAviso(Sinal.SAIDA, centavos, nome(if (qtd >= 2) "$loja (${qtd}x)" else loja))
            }
            return ResumoAviso(Sinal.NENHUM, centavos, nome(titulo))
        }

        private fun centavos(m: MatchResult): Long {
            val reais = m.groupValues[1].replace(".", "").toLong()
            val c = m.groupValues[2]
            val cent = when (c.length) { 0 -> 0L; 1 -> (c + "0").toLong(); else -> c.toLong() }
            return reais * 100 + cent
        }

        /** Nome logo depois da preposição, até a vírgula, o ponto final ou o documento. */
        private fun nomeDepois(texto: String, preposicoes: String): String {
            val re = Regex("""^\s*(?:$preposicoes)\s+(.+?)(?=\s*,|\s+-\s|\s+(?:cpf|cnpj|chave)\b|\.\s|\.$|$)""", RegexOption.IGNORE_CASE)
            return re.find(texto)?.groupValues?.get(1)?.replace(Regex("""\s+"""), " ")?.trim().orEmpty()
        }

        /** Sem CPF, CNPJ nem número longo, numa linha e no tamanho que cabe no widget. */
        private fun nome(t: String): String {
            val limpo = t.replace(reCnpj, "****").replace(reCnpjMascarado, "****").replace(reNumeroLongo, "****")
                .replace(Regex("""\s+"""), " ").trim()
            return if (limpo.length <= TAMANHO_NOME) limpo else limpo.take(TAMANHO_NOME - 1) + "…"
        }

        private fun normalizar(t: String): String =
            Normalizer.normalize(t, Normalizer.Form.NFD).replace(Regex("""\p{Mn}+"""), "").lowercase().replace(Regex("""\s+"""), " ").trim()
    }
}
