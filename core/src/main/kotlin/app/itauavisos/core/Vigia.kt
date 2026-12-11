package app.itauavisos.core

/**
 * O que o vigia faz a cada 15 minutos. A HyperOS às vezes desliga a leitura dos avisos sem avisar;
 * o vigia percebe e pede ao Android para religar.
 */
object Vigia {
    enum class Acao {
        /** A leitura está ligada e conectada. */
        NADA,
        /** Primeira falta: pede ao Android para religar a leitura. */
        PEDIR_RELIGAR,
        /** Já faltou antes e o pedido não bastou: desliga e liga de novo o serviço de leitura do app. */
        FORCAR_RELIGAR,
        /** O acesso às notificações foi tirado; só o Isaac pode ligar de novo, então a tela avisa. */
        ACESSO_DESLIGADO,
    }

    /** [faltasAntes]: quantas conferências seguidas, antes desta, acharam a leitura desconectada. */
    fun decidir(acessoLigado: Boolean, conectado: Boolean, faltasAntes: Int): Acao = when {
        !acessoLigado -> Acao.ACESSO_DESLIGADO
        conectado -> Acao.NADA
        faltasAntes == 0 -> Acao.PEDIR_RELIGAR
        else -> Acao.FORCAR_RELIGAR
    }
}

/** Situação da vigia, para a tela e o diagnóstico. Só horas e contagens, nunca texto de aviso. */
data class SituacaoVigia(
    val ultimaMs: Long = 0,
    val faltasSeguidas: Int = 0,
    val religamentos: Int = 0,
    val ultimoReligamentoMs: Long = 0,
    val ultimaQuedaMs: Long = 0,
    /** Última vez que o Android não deixou ligar o ícone fixo com o app em segundo plano. */
    val iconeRecusadoMs: Long = 0,
)
