package app.itauavisos.core

/**
 * Esconde dados sensíveis no texto do aviso antes de gravar qualquer coisa no celular:
 * dígitos do cartão, CPF e números de agência e conta. Valores, datas, nomes e
 * estabelecimentos não mudam. O final de 4 dígitos do cartão vira um apelido fixo ("#a3f9", ver [Apelido]) quando
 * o celular tem o segredo, e "****" quando não tem. O script do Google aplica a mesma máscara de novo,
 * como segunda trava (script/src/Regras.js). Exemplos comuns: exemplos/mascara.tsv.
 */
object MascaraCartao {
    const val MASCARA = "****"

    // Número de cartão: 13 a 19 dígitos com ponto ou hífen entre quaisquer dígitos, ou separado por ESPAÇO só em
    // grupos de cartão (4-4-4-4, com 1 a 3 dígitos no fim; 4-6-4 e 4-6-5 dos cartões mais curtos). Assim uma data e
    // hora sem pontuação ("10 12 2026 14 32 05 99") não vira número de cartão.
    private val numeroCompleto = Regex(
        "(?<![\\d,])(?:\\d(?:[.-]?\\d){12,18}|\\d{4}(?: \\d{4}){3}(?: \\d{1,3})?|\\d{4} \\d{6} \\d{4,5})(?![\\d,])"
    )

    // CPF formatado, inteiro ou já parcialmente escondido (ex.: ***.456.789-**).
    private val cpfFormatado = Regex("(?<![\\d*.])[\\d*]{3}\\.[\\d*]{3}\\.[\\d*]{3}-[\\d*]{2}(?![\\d*])")

    // CPF sem pontuação, logo depois da palavra CPF.
    private val cpfSemPontos = Regex("(?i)\\b(CPF\\s*:?\\s*)\\d{11}(?!\\d)")

    // Agência e conta: "ag 0001", "agência: 1234", "conta 12345-6", "c/c 12345-6".
    private val agenciaConta = Regex(
        "(?iu)\\b(ag[eê]ncia|ag\\.?|conta(?:\\s+corrente)?|c/c|cc)(\\s*:?\\s*(?:n[º°o]\\.?\\s*)?)(\\d[\\d.-]{2,}\\d)(?![\\d/]|,\\d\\d|\\.\\d{3})"
    )

    // "final 1234", "final: 1234", "terminado em 1234", "terminação 1234", "cartão 1234". Depois dos 4 dígitos, o mesmo
    // teste do script ((?![\dA-Za-z]), e não \b): o \b do Android (ICU) não separa "1234" de "_" nem de "é", e o final
    // ficaria gravado no celular.
    private val finalDoCartao = Regex(
        "(?iu)\\b(final|terminad[oa] em|termina[çc][ãa]o|cart[ãa]o)(\\s*:?\\s*)(\\d{4})(?![\\dA-Za-z])(?!,\\d\\d|\\.\\d{3})"
    )

    // Valor em reais, como "R$ 1.234,56". A lista deles tem de ser a mesma antes e depois da máscara.
    private val valorEmReais = Regex("R\\$\\s?\\d[\\d.]*(?:,\\d{1,2})?")

    /** [texto] já mascarado; [valorAlterado] é verdadeiro se a máscara mudou algum valor em reais (a máscara vale mesmo assim). */
    class Conferido(val texto: String, val valorAlterado: Boolean)

    fun mascararConferindoValores(texto: String, apelido: ApelidoDoFinal? = null): Conferido {
        val mascarado = mascarar(texto, apelido)
        val alterado = valores(texto) != valores(mascarado)
        return Conferido(mascarado, alterado)
    }

    private fun valores(t: String): List<String> = valorEmReais.findAll(t).map { it.value }.toList()

    /** [apelido] troca o final de 4 dígitos por "#xxxx"; sem ele, ou se ele falhar, o final vira "****". */
    fun mascarar(texto: String, apelido: ApelidoDoFinal? = null): String {
        var t = numeroCompleto.replace(texto, MASCARA)
        t = cpfFormatado.replace(t) { m -> if (m.value.any { it.isDigit() }) "***.***.***-**" else m.value }
        t = cpfSemPontos.replace(t) { m -> m.groupValues[1] + "*".repeat(11) }
        t = agenciaConta.replace(t) { m -> m.groupValues[1] + m.groupValues[2] + MASCARA }
        t = finalDoCartao.replace(t) { m -> m.groupValues[1] + m.groupValues[2] + apelidoOuMascara(apelido, m.groupValues[3]) }
        return t
    }

    private fun apelidoOuMascara(apelido: ApelidoDoFinal?, final4: String): String =
        (try { apelido?.de(final4) } catch (e: Exception) { null })
            ?.takeIf { Regex("^#[0-9a-f]{4}$").matches(it) }
            ?: MASCARA

    /** Verdadeiro se ainda sobrou algo que a máscara esconderia. Usado como trava antes de gravar. */
    fun temDadoSensivel(texto: String): Boolean = mascarar(texto) != texto
}
