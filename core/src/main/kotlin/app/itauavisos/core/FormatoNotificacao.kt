package app.itauavisos.core

/**
 * O jeito de uma notificação do Itaú, SEM o conteúdo: o estilo (BigText, Inbox...), os NOMES das chaves de extras,
 * se é resumo de grupo e o id do canal. Nunca título, texto ou valores. Serve para o Isaac e o Claude verem em que
 * campos o Itaú coloca o aviso (tarefa C1) antes de decidir ler mais campos.
 */
data class FormatoNotificacao(
    val template: String,
    val chaves: List<String>,
    val resumoDeGrupo: Boolean,
    val canal: String,
) {
    /** Identifica o formato: dois avisos com o mesmo jeito somam no mesmo item do diagnóstico. */
    val assinatura: String get() = listOf(template, chaves.joinToString(","), resumoDeGrupo, canal).joinToString("|")

    companion object {
        private const val TAMANHO = 60
        private const val MAX_CHAVES = 40
        private val estranho = Regex("[^A-Za-z0-9._:\\-]")

        private fun limpo(s: String?, vazio: String): String {
            val t = estranho.replace(s.orEmpty().trim(), "_").take(TAMANHO)
            return t.ifEmpty { vazio }
        }

        /** [template] como o Android entrega (ex.: "android.app.Notification$BigTextStyle"); [chaves] são só os nomes. */
        fun de(template: String?, chaves: Collection<String>, resumoDeGrupo: Boolean, canal: String?): FormatoNotificacao {
            val curto = template.orEmpty().substringAfterLast('$').substringAfterLast('.')
            return FormatoNotificacao(
                template = limpo(curto, "sem_template"),
                chaves = chaves.map { limpo(it, "_") }.distinct().sorted().take(MAX_CHAVES),
                resumoDeGrupo = resumoDeGrupo,
                canal = limpo(canal, "sem_canal"),
            )
        }
    }
}

/** Um formato visto, quantas vezes foi lido (inclusive na releitura da barra) e quando. */
data class FormatoVisto(val formato: FormatoNotificacao, val vezes: Int, val primeiraMs: Long, val ultimaMs: Long)
