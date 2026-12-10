package app.itauavisos.core

/** Só aceita o endereço de um app da Web do Apps Script, para o app não mandar avisos a outro lugar. */
object EnderecoScript {
    private val padrao = Regex("^https://script\\.google\\.com/macros/s/[A-Za-z0-9_-]{20,200}/exec$")

    fun limpar(texto: String): String = texto.trim()

    fun valido(texto: String): Boolean = padrao.matches(limpar(texto))
}
