package app.itauavisos.core

/** Um aviso do Itaú já pronto para guardar: cartão mascarado e ID calculado. */
data class Aviso(
    val id: String,
    val origem: String,
    val horaItauMs: Long,
    val horaChegadaMs: Long,
    val titulo: String,
    val texto: String,
)

/** Dados crus de uma notificação, como o Android entrega. */
data class NotificacaoLida(
    val chave: String,
    val pacote: String,
    val ehResumoDeGrupo: Boolean,
    val horaItauMs: Long?,
    val horaChegadaMs: Long,
    val titulo: String?,
    val textoCurto: String?,
    val textoExpandido: String?,
)

class MontadorDeAviso(private val filtro: FiltroItau = FiltroItau()) {

    /** Devolve o aviso pronto, ou null se a notificação não é um aviso do Itaú. */
    fun montar(n: NotificacaoLida): Aviso? {
        val texto = TextoAviso.escolher(n.textoCurto, n.textoExpandido)
        if (!filtro.deveCapturar(n.pacote, n.ehResumoDeGrupo, n.titulo, texto)) return null
        val titulo = MascaraCartao.mascarar(n.titulo?.trim().orEmpty())
        val textoMascarado = MascaraCartao.mascarar(texto)
        val horaItau = n.horaItauMs?.takeIf { it > 0 } ?: n.horaChegadaMs
        return Aviso(
            id = IdAviso.calcular(n.chave, n.horaItauMs, n.horaChegadaMs, titulo, textoMascarado),
            origem = n.pacote,
            horaItauMs = horaItau,
            horaChegadaMs = n.horaChegadaMs,
            titulo = titulo,
            texto = textoMascarado,
        )
    }
}
