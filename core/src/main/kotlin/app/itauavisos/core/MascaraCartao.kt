package app.itauavisos.core

/**
 * Esconde dados sensíveis no texto do aviso antes de gravar qualquer coisa no celular:
 * dígitos do cartão, CPF e números de agência e conta. Valores, datas, nomes e
 * estabelecimentos não mudam. O script do Google aplica a mesma máscara de novo,
 * como segunda trava (script/src/Regras.js). Exemplos comuns: exemplos/mascara.tsv.
 */
object MascaraCartao {
    const val MASCARA = "****"

    // Sequência de 13 a 19 dígitos, com ou sem espaço, ponto ou hífen entre os grupos.
    private val numeroCompleto = Regex("(?<![\\d,])\\d(?:[ .-]?\\d){12,18}(?![\\d,])")

    // CPF formatado, inteiro ou já parcialmente escondido (ex.: ***.456.789-**).
    private val cpfFormatado = Regex("(?<![\\d*.])[\\d*]{3}\\.[\\d*]{3}\\.[\\d*]{3}-[\\d*]{2}(?![\\d*])")

    // CPF sem pontuação, logo depois da palavra CPF.
    private val cpfSemPontos = Regex("(?i)\\b(CPF\\s*:?\\s*)\\d{11}(?!\\d)")

    // Agência e conta: "ag 0001", "agência: 1234", "conta 12345-6", "c/c 12345-6".
    private val agenciaConta = Regex(
        "(?iu)\\b(ag[eê]ncia|ag\\.?|conta(?:\\s+corrente)?|c/c|cc)(\\s*:?\\s*(?:n[º°o]\\.?\\s*)?)(\\d[\\d.-]{2,}\\d)(?![\\d/])"
    )

    // "final 1234", "final: 1234", "terminado em 1234", "terminação 1234", "cartão 1234"
    private val finalDoCartao = Regex(
        "(?iu)\\b(final|terminad[oa] em|termina[çc][ãa]o|cart[ãa]o)(\\s*:?\\s*)(\\d{4})\\b"
    )

    fun mascarar(texto: String): String {
        var t = numeroCompleto.replace(texto, MASCARA)
        t = cpfFormatado.replace(t) { m -> if (m.value.any { it.isDigit() }) "***.***.***-**" else m.value }
        t = cpfSemPontos.replace(t) { m -> m.groupValues[1] + "*".repeat(11) }
        t = agenciaConta.replace(t) { m -> m.groupValues[1] + m.groupValues[2] + MASCARA }
        t = finalDoCartao.replace(t) { m -> m.groupValues[1] + m.groupValues[2] + MASCARA }
        return t
    }

    /** Verdadeiro se ainda sobrou algo que a máscara esconderia. Usado como trava antes de gravar. */
    fun temDadoSensivel(texto: String): Boolean = mascarar(texto) != texto
}
