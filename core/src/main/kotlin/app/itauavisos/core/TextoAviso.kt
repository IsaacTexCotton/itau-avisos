package app.itauavisos.core

object TextoAviso {
    /**
     * O texto da notificação, em cascata: curto/expandido (como sempre) e, só se faltarem, as linhas do estilo lista,
     * a última mensagem do estilo mensagens, o subtexto e o texto de resumo. As linhas ficam uma por linha; nada é reescrito.
     *
     * Estilo mensagens (R-1): só a ÚLTIMA mensagem. Uma conversa que acumula (a mesma notificação atualizada a cada mensagem)
     * traria o histórico inteiro a cada atualização: um e-mail novo por mensagem, com as anteriores repetidas, e o mesmo
     * gasto contado duas vezes. Se o Itaú mandar um aviso em duas mensagens que precisam ficar juntas, o diagnóstico mostra
     * o estilo (`formato_notificacao`) e esta regra se revê.
     */
    fun escolherDe(n: NotificacaoLida): String {
        val base = escolher(n.textoCurto, n.textoExpandido)
        if (base.isNotEmpty()) return base
        return juntar(n.linhas)
            .ifEmpty { n.mensagens.map { it.trim() }.lastOrNull { it.isNotEmpty() }.orEmpty() }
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
