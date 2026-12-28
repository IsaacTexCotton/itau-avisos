package app.itauavisos.core

import java.text.Normalizer

/** O que o aviso conta: Pix, compra, estorno ou outra coisa com valor. */
enum class Especie { PIX_ENVIADO, PIX_RECEBIDO, COMPRA, ESTORNO, OUTRO }

/**
 * Leitura de um aviso já mascarado: que movimento é, quanto e com quem. Segue as mesmas formas que o script lê
 * (script/src/Movimentos.js, lerAviso). Serve ao widget ([ResumoAviso]) e à escolha de categoria ([LivroCategorias]);
 * o texto guardado e enviado não muda.
 */
data class LeituraAviso(
    val especie: Especie,
    val sinal: ResumoAviso.Sinal,
    /** O valor escrito no aviso (numa parcelada, pode ser o de cada parcela). */
    val centavos: Long,
    /** Loja ou pessoa, sem documento nem número longo. Vazio se o aviso não diz. */
    val quem: String,
    /** 1 quando não é parcelada. */
    val parcelas: Int = 1,
    /** O valor da compra inteira. */
    val total: Long = centavos,
    /** Apelido do cartão ("#a1b2") ou vazio. */
    val cartao: String = "",
) {
    companion object {
        private val reValor = Regex("""R\$\s?(\d{1,3}(?:\.\d{3})+|\d+)(?:,(\d{1,2}))?""")
        private val reNegado = Regex("""\b(negad[ao]|recusad[ao]|nao (foi )?aprovad[ao]|nao autorizad[ao])\b""")
        private val reEnviado = Regex("voce enviou|pix enviado|transferencia enviada|voce transferiu")
        private val reRecebido = Regex("voce recebeu|pix recebido|recebeu um pix|transferencia recebida")
        private val reCompra = Regex("""\bcompra\b""")
        private val reParcelas = Regex("""\b(\d{1,2})\s*x\b""")
        private val reDeCada = Regex("""\b\d{1,2}\s*x\s*de\s*(?=R\$)""", RegexOption.IGNORE_CASE)
        private val reLoja = Regex(""",?\s+em\s+([^,]+?)\.?\s*$""", RegexOption.IGNORE_CASE)
        private val reCartao = Regex("""\b(?:final|terminad[oa] em|termina[çc][ãa]o|cart[ãa]o)\s*:?\s*(#[0-9a-f]{4}|\*{4})""", RegexOption.IGNORE_CASE)
        private val reCnpj = Regex("""\b\d{2}\.?\d{3}\.?\d{3}/?\d{4}-?\d{2}\b""")
        private val reCnpjMascarado = Regex("""[*\d]{2,3}\.[*\d]{3}\.[*\d]{3}/[*\d]{4}-[*\d]{2}""")
        private val reNumeroLongo = Regex("""\d{6,}""")
        private val reEspacos = Regex("""\s+""")

        /** "Entrou no Limite da Conta": não traz valor, mas prova que a conta está negativa. */
        fun ehLimiteDaConta(titulo: String, texto: String): Boolean = "entrou no limite da conta" in normalizar("$titulo / $texto")

        /** null quando o aviso não é um movimento com valor (sem valor, valor zero, compra negada, Limite da Conta). */
        fun de(titulo: String, texto: String): LeituraAviso? {
            val n = normalizar("$titulo / $texto")
            if (ehLimiteDaConta(titulo, texto)) return null
            if (reNegado.containsMatchIn(n)) return null
            val noTexto = reValor.find(texto)
            val valor = noTexto ?: reValor.find(titulo) ?: return null
            val centavos = centavos(valor) ?: return null
            if (centavos == 0L) return null
            val depois = (if (noTexto != null) texto else titulo).substring(valor.range.last + 1)

            if (reEnviado.containsMatchIn(n)) {
                return LeituraAviso(Especie.PIX_ENVIADO, ResumoAviso.Sinal.SAIDA, centavos, limpar(nomeDepois(depois, "para")))
            }
            if (reRecebido.containsMatchIn(n)) {
                return LeituraAviso(Especie.PIX_RECEBIDO, ResumoAviso.Sinal.ENTRADA, centavos, limpar(nomeDepois(depois, "de|do|da")))
            }
            val loja = limpar(reLoja.find(texto)?.groupValues?.get(1).orEmpty())
            val cartao = (reCartao.find(texto) ?: reCartao.find(titulo))?.groupValues?.get(1)?.lowercase().orEmpty()
            if ("estorn" in n) return LeituraAviso(Especie.ESTORNO, ResumoAviso.Sinal.ENTRADA, centavos, loja, cartao = cartao)
            if (reCompra.containsMatchIn(n)) {
                val qtd = reParcelas.find(n)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it >= 2 } ?: 1
                val junto = "$titulo / $texto"
                val deCada = if (qtd < 2) null else reDeCada.find(junto)?.let { reValor.find(junto, it.range.last + 1) }?.let { centavos(it) }
                return LeituraAviso(
                    Especie.COMPRA, ResumoAviso.Sinal.SAIDA, centavos, loja, parcelas = qtd,
                    total = if (deCada != null) deCada * qtd else centavos, cartao = cartao,
                )
            }
            return LeituraAviso(Especie.OUTRO, ResumoAviso.Sinal.NENHUM, centavos, limpar(titulo))
        }

        /** null num número absurdo (mais de um trilhão): não é valor, e a conta não pode estourar. */
        private fun centavos(m: MatchResult): Long? {
            val reais = m.groupValues[1].replace(".", "").toLongOrNull()?.takeIf { it <= 1_000_000_000_000L } ?: return null
            val c = m.groupValues[2]
            val cent = when (c.length) { 0 -> 0L; 1 -> (c + "0").toLong(); else -> c.toLong() }
            return reais * 100 + cent
        }

        /** Nome logo depois da preposição, até a vírgula, o ponto final ou o documento. */
        private fun nomeDepois(texto: String, preposicoes: String): String {
            val re = Regex("""^\s*(?:$preposicoes)\s+(.+?)(?=\s*,|\s+-\s|\s+(?:cpf|cnpj|chave)\b|\.\s|\.$|$)""", RegexOption.IGNORE_CASE)
            return re.find(texto)?.groupValues?.get(1).orEmpty()
        }

        /** Sem CPF, CNPJ nem número longo, numa linha só. */
        internal fun limpar(t: String): String =
            t.replace(reCnpj, "****").replace(reCnpjMascarado, "****").replace(reNumeroLongo, "****").replace(reEspacos, " ").trim()

        /** Minúsculas e sem acento, para comparar textos (igual ao normalizar do script). */
        fun normalizar(t: String): String =
            Normalizer.normalize(t, Normalizer.Form.NFD).replace(Regex("""\p{Mn}+"""), "").lowercase().replace(reEspacos, " ").trim()
    }
}
