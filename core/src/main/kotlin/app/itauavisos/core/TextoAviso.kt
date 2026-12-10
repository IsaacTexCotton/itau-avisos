package app.itauavisos.core

object TextoAviso {
    /**
     * O texto curto às vezes vem cortado. Usa o texto expandido quando ele existe
     * e não é só uma parte do curto.
     */
    fun escolher(textoCurto: String?, textoExpandido: String?): String {
        val curto = textoCurto?.trim().orEmpty()
        val expandido = textoExpandido?.trim().orEmpty()
        if (expandido.isEmpty()) return curto
        if (curto.isEmpty()) return expandido
        return if (expandido.length >= curto.length || !curto.contains(expandido)) expandido else curto
    }
}
