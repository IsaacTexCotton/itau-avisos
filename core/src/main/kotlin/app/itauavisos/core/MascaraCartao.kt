package app.itauavisos.core

/**
 * Troca por asteriscos os dígitos de cartão no texto do aviso.
 * Roda no celular antes de gravar qualquer coisa. Nada além disso muda no texto.
 */
object MascaraCartao {
    const val MASCARA = "****"

    // "final 1234", "final: 1234", "terminado em 1234", "terminação 1234", "cartão 1234"
    private val finalDoCartao = Regex(
        "(?iu)\\b(final|terminad[oa] em|termina[çc][ãa]o|cart[ãa]o)(\\s*:?\\s*)(\\d{4})\\b"
    )

    // Sequência de 13 a 19 dígitos, com ou sem espaço, ponto ou hífen entre os grupos.
    private val numeroCompleto = Regex("(?<![\\d,])\\d(?:[ .-]?\\d){12,18}(?![\\d,])")

    fun mascarar(texto: String): String {
        val semNumero = numeroCompleto.replace(texto, MASCARA)
        return finalDoCartao.replace(semNumero) { m ->
            m.groupValues[1] + m.groupValues[2] + MASCARA
        }
    }

    /** Verdadeiro se ainda sobrou algo com cara de cartão. Usado nos testes e como trava. */
    fun temDigitosDeCartao(texto: String): Boolean =
        numeroCompleto.containsMatchIn(texto) || finalDoCartao.containsMatchIn(texto)
}
