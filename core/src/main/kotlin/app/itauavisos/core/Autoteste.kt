package app.itauavisos.core

/**
 * Autoteste diário: o app publica uma notificação própria e silenciosa e confere se a leitura a viu.
 * Pega o caso em que a leitura parece ligada mas o Android parou de entregar as notificações.
 */
object Autoteste {
    /** Tempo que a leitura tem para ver a notificação de teste. */
    const val PRAZO_MS = 10 * 60_000L

    enum class Resultado {
        /** A leitura viu a notificação de teste. */
        PASSOU,
        /** A leitura não viu dentro do prazo. */
        FALHOU,
        /** O acesso a notificações estava desligado: nem deu para testar. */
        SEM_ACESSO,
        /** O app estava sem permissão de mostrar notificações: nem deu para testar. */
        SEM_PERMISSAO,
    }
}

/** Situação do autoteste, para a tela e o resumo diário. Só horas e contagens. */
data class SituacaoAutoteste(
    /** Quando o teste em andamento foi publicado; 0 se nenhum está esperando. */
    val enviadoMs: Long = 0,
    val ultimoResultado: Autoteste.Resultado? = null,
    val ultimoResultadoMs: Long = 0,
    /** Quanto a leitura demorou para ver o último teste que passou. */
    val demoraMs: Long = 0,
    val falhasSeguidas: Int = 0,
    val passou: Int = 0,
    val falhou: Int = 0,
)
