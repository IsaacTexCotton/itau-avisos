package app.itauavisos.core

object TextoAviso {
    /**
     * O texto curto às vezes vem cortado. Usa o texto expandido quando ele existe
     * e não é só uma parte do curto.
     */
    /**
     * O texto da notificação, em cascata: curto/expandido (como sempre) e, só se faltarem, as linhas do estilo lista,
     * as mensagens, o subtexto e o texto de resumo. As linhas ficam uma por linha; nada é reescrito.
     */
    fun escolherDe(n: NotificacaoLida): String {
        val base = escolher(n.textoCurto, n.textoExpandido)
        if (base.isNotEmpty()) return base
        return juntar(n.linhas).ifEmpty { juntar(n.mensagens) }
            .ifEmpty { n.subtexto?.trim().orEmpty() }
            .ifEmpty { n.textoResumo?.trim().orEmpty() }
    }

    private fun juntar(partes: List<String>): String =
        partes.map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n")

    fun escolher(textoCurto: String?, textoExpandido: String?): String {
        val curto = textoCurto?.trim().orEmpty()
        val expandido = textoExpandido?.trim().orEmpty()
        if (expandido.isEmpty()) return curto
        if (curto.isEmpty()) return expandido
        return if (expandido.length >= curto.length || !curto.contains(expandido)) expandido else curto
    }
}
