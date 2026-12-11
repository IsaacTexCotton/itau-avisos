package app.itauavisos.core

/** Ajustes do celular que o próprio app consegue conferir. */
enum class Ajuste(val nome: String) {
    ACESSO("o acesso a notificações"),
    BATERIA("a liberação de bateria"),
}

/** Versão do sistema do celular e últimos ajustes vistos. Nada de texto de aviso aqui. */
data class SituacaoSistema(
    /** Identificação da versão do sistema (Build.FINGERPRINT); muda a cada atualização. */
    val versao: String = "",
    /** Quando o app percebeu que a versão mudou; 0 se nunca mudou. */
    val mudouEmMs: Long = 0,
    /** Quando o Isaac tocou em "Conferi" na tela de conferência. */
    val conferidoEmMs: Long = 0,
    /** Último estado visto: -1 ainda não visto, 0 desligado, 1 ligado. */
    val acesso: Int = -1,
    val bateria: Int = -1,
    /** Último aviso de ajuste perdido mostrado no celular. */
    val alertaEmMs: Long = 0,
) {
    val precisaConferir: Boolean get() = mudouEmMs > conferidoEmMs
}

object ConferenciaAjustes {
    /** Texto do aviso no celular, ou null se não há o que avisar. */
    fun mensagem(sistemaMudou: Boolean, perdidos: Set<Ajuste>): String? {
        val lista = Ajuste.entries.filter { it in perdidos }.map { it.nome }
        val juntos = lista.joinToString(" e ")
        return when {
            lista.isEmpty() && !sistemaMudou -> null
            lista.isEmpty() -> "O sistema do celular foi atualizado. Toque para conferir os ajustes do app."
            sistemaMudou ->
                "O sistema do celular foi atualizado e o app perdeu $juntos. " + depois(perdidos)
            else -> "O app perdeu $juntos. " + depois(perdidos)
        }
    }

    private fun depois(perdidos: Set<Ajuste>) = when {
        perdidos.size > 1 -> "Sem eles, os avisos do Itaú não são lidos."
        Ajuste.ACESSO in perdidos -> "Sem ele, os avisos do Itaú não são lidos."
        else -> "Sem ela, o Android pode parar a leitura dos avisos."
    } + " Toque para ligar de novo."
}
