package app.itauavisos.core

import java.text.Normalizer

/**
 * Reconhece avisos de segurança (código de verificação, token, senha, novo acesso...) por LISTA DE BLOQUEIO
 * (decisão D1): o que não está na lista passa, para que um tipo novo de transação nunca se perca.
 * Roda ANTES de mascarar e de gravar: um aviso barrado não é guardado em lugar nenhum.
 *
 * Bloqueia: código, token, senha, verificação/verifique, "novo acesso", autorize/autorizar,
 * confirme/confirmar identidade, número de 4 a 8 dígitos perto de uma palavra de pedido
 * (use, digite, informe, confirme, acesso...) e telefone.
 * Não bloqueia compras comuns: "autorizada" passa, e "código de barras" de boleto também.
 * O script aplica a mesma regra (script/src/Regras.js). Exemplos comuns: exemplos/seguranca.tsv.
 */
object FiltroSeguranca {
    private val fraseCodigoDeBarras = Regex("codigo\\s+de\\s+barras")

    private val palavras = Regex(
        "\\b(codigo|token|senha|verificacao|verifique|novo\\s+acesso|autorize|autorizar)\\b"
    )

    private val confirmarIdentidade = Regex("\\bconfirm(?:e|ar)\\b(?:\\W+\\w+){0,3}?\\W+identidade\\b")

    // Palavras que pedem um número ao cliente. Sozinhas não barram nada; só junto de um número de 4 a 8 dígitos.
    private val pedido = Regex(
        "\\b(use|usar|digite|digitar|informe|informar|insira|inserir|confirme|confirmar|valide|validar|entrar|login|acesso|acessar)\\b"
    )

    // 4 a 8 dígitos soltos: fora de valor (R$ 1234, 1234,56), de data/hora (10/12, 14:32) e de número maior.
    private val numeroCurto = Regex("(?<![\\d.,/:\\-]|r\\$\\s?)\\d{4,8}(?![\\d]|[.,/:\\-]\\d)")

    // (11) 91234-5678, 11 91234-5678, 91234-5678, 3333-4444, +55 11 91234 5678
    private val telefone = Regex(
        "\\(\\d{2}\\)\\s*\\d{4,5}[- ]?\\d{4}|(?<![\\d.,/\\-])\\d{4,5}-\\d{4}(?![\\d])|\\+55\\s?\\d{2}\\s?\\d{4,5}[- ]?\\d{4}|\\b0800[ -]?\\d{3}[ -]?\\d{4}"
    )

    private const val JANELA = 30

    fun ehAvisoDeSeguranca(titulo: String?, texto: String?): Boolean {
        val t = normalizar(listOfNotNull(titulo, texto).joinToString("\n"))
        if (t.isBlank()) return false
        val semBarras = fraseCodigoDeBarras.replace(t, " ")
        if (palavras.containsMatchIn(semBarras)) return true
        if (confirmarIdentidade.containsMatchIn(semBarras)) return true
        if (telefone.containsMatchIn(semBarras)) return true
        for (n in numeroCurto.findAll(semBarras)) {
            val de = maxOf(0, n.range.first - JANELA)
            val ate = minOf(semBarras.length, n.range.last + 1 + JANELA)
            if (pedido.containsMatchIn(semBarras.substring(de, ate))) return true
        }
        return false
    }

    /** Minúsculas e sem acento, para a lista não depender de como o Itaú escreve. */
    private fun normalizar(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").lowercase()
}
