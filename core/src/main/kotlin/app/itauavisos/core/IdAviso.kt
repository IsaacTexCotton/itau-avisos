package app.itauavisos.core

import java.security.MessageDigest

object IdAviso {
    /**
     * SHA-256 em hexadecimal (64 caracteres) da chave da notificação no Android,
     * da hora do Itaú (ou da chegada, se a do Itaú vier vazia), do título e do texto já mascarados.
     * O mesmo aviso lido duas vezes, inclusive na releitura da barra, gera o mesmo ID.
     */
    fun calcular(chaveNotificacao: String, horaItauMs: Long?, horaChegadaMs: Long, titulo: String, textoMascarado: String): String {
        val hora = horaItauMs?.takeIf { it > 0 } ?: horaChegadaMs
        val entrada = listOf("v1", chaveNotificacao, hora.toString(), titulo, textoMascarado).joinToString("\n")
        val bytes = MessageDigest.getInstance("SHA-256").digest(entrada.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
