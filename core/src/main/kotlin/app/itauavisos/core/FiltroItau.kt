package app.itauavisos.core

/** Decide quais notificações viram aviso. */
class FiltroItau(private val pacotes: Set<String> = setOf(PACOTE_ITAU)) {

    /** O pacote é um dos do Itaú que o app lê (ainda que a notificação não vire aviso). */
    fun ehDoItau(pacote: String): Boolean = pacote in pacotes

    fun deveCapturar(pacote: String, ehResumoDeGrupo: Boolean, titulo: String?, texto: String?): Boolean {
        if (pacote !in pacotes) return false
        if (ehResumoDeGrupo) return false
        return !titulo.isNullOrBlank() || !texto.isNullOrBlank()
    }

    /** Pacotes que parecem do Itaú mas não estão na lista. Só o nome é guardado, para a fase 1 confirmar o pacote certo. */
    fun pareceItau(pacote: String): Boolean =
        pacote !in pacotes && pacote != PACOTE_PROPRIO && pacote.lowercase().contains("itau")

    companion object {
        const val PACOTE_ITAU = "com.itau"

        /** Este app: o ícone fixo dele também passa pela leitura e não é do Itaú. */
        const val PACOTE_PROPRIO = "app.itauavisos"
    }
}
