package app.itauavisos.core

/** Um aviso do Itaú já pronto para guardar: cartão mascarado e ID calculado. */
data class Aviso(
    val id: String,
    val origem: String,
    val horaItauMs: Long,
    val horaChegadaMs: Long,
    val titulo: String,
    val texto: String,
    /** Hora em que o Android postou a notificação (0 se não se sabe). Só para contar repetidos; não vai no envio. */
    val horaPostagemMs: Long = 0,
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
    /** Hora em que o Android recebeu a notificação (postTime). Não muda numa releitura da barra. */
    val horaPostagemMs: Long? = null,
    /** Estilo lista (EXTRA_TEXT_LINES). Só entram no texto quando o curto e o expandido faltam. */
    val linhas: List<String> = emptyList(),
    /** Estilo mensagens (EXTRA_MESSAGES): o texto de cada mensagem. */
    val mensagens: List<String> = emptyList(),
    /** EXTRA_SUB_TEXT. */
    val subtexto: String? = null,
    /** EXTRA_SUMMARY_TEXT. */
    val textoResumo: String? = null,
)

class MontadorDeAviso(
    private val filtro: FiltroItau = FiltroItau(),
    /** Apelido do final do cartão; null: o final vira "****". */
    private val apelido: ApelidoDoFinal? = null,
) {

    /**
     * IGNORADO: não é do Itaú (nunca foi lido). SEM_TEXTO e RESUMO_DE_GRUPO são do Itaú e não viraram aviso, mas ficam
     * contados (nada some em silêncio): ver [RegistroAvisos.anotarFunil].
     */
    enum class Resultado { AVISO, IGNORADO, BARRADO_SEGURANCA, SEM_TEXTO, RESUMO_DE_GRUPO }

    /** O que aconteceu com a notificação: o aviso pronto, ou o motivo de não ter virado aviso. */
    class Avaliacao(val motivo: Resultado, val aviso: Aviso? = null, val valorAlterado: Boolean = false)

    /** Devolve o aviso pronto, ou null se a notificação não é um aviso do Itaú (ou é de segurança). */
    fun montar(n: NotificacaoLida): Aviso? = avaliar(n).aviso

    fun avaliar(n: NotificacaoLida): Avaliacao {
        val texto = TextoAviso.escolherDe(n)
        if (!filtro.ehDoItau(n.pacote)) return Avaliacao(Resultado.IGNORADO)
        if (n.ehResumoDeGrupo) return Avaliacao(Resultado.RESUMO_DE_GRUPO)
        if (n.titulo.isNullOrBlank() && texto.isBlank()) return Avaliacao(Resultado.SEM_TEXTO)
        if (!filtro.deveCapturar(n.pacote, n.ehResumoDeGrupo, n.titulo, texto)) return Avaliacao(Resultado.IGNORADO)
        // Antes de mascarar e de gravar: um aviso de segurança não deixa rastro além de um contador.
        if (FiltroSeguranca.ehAvisoDeSeguranca(n.titulo, texto)) return Avaliacao(Resultado.BARRADO_SEGURANCA)
        val tituloOriginal = n.titulo?.trim().orEmpty()
        val tituloConferido = MascaraCartao.mascararConferindoValores(tituloOriginal, apelido)
        val textoConferido = MascaraCartao.mascararConferindoValores(texto, apelido)
        val titulo = tituloConferido.texto
        val textoMascarado = textoConferido.texto
        val horaItau = escolherHora(n)
        // O ID sai do texto com "****", sem o apelido: assim ele não muda com a versão do app nem com o segredo estar
        // ou não disponível, e a releitura da barra não cria e-mail repetido.
        val tituloParaId = MascaraCartao.mascarar(tituloOriginal)
        val textoParaId = MascaraCartao.mascarar(texto)
        return Avaliacao(
            Resultado.AVISO,
            Aviso(
                id = IdAviso.calcular(n.chave, horaItau, n.horaChegadaMs, tituloParaId, textoParaId),
                origem = n.pacote,
                horaItauMs = horaItau,
                horaChegadaMs = n.horaChegadaMs,
                titulo = titulo,
                texto = textoMascarado,
                horaPostagemMs = n.horaPostagemMs ?: 0,
            ),
            valorAlterado = tituloConferido.valorAlterado || textoConferido.valorAlterado,
        )
    }

    /**
     * Hora do aviso: a do Itaú; se faltar ou for absurda, a hora em que o Android recebeu a
     * notificação (igual numa releitura, então o ID não muda); por último, a hora de chegada.
     * Absurda é antes de 2000 ou mais de um dia depois da chegada (alguns apps usam o maior número
     * possível para fixar a notificação no topo, e o script recusaria uma data com ano de 9 dígitos).
     */
    private fun escolherHora(n: NotificacaoLida): Long {
        fun plausivel(h: Long?) = h != null && h >= ANO_2000_MS && h <= n.horaChegadaMs + UM_DIA_MS
        return n.horaItauMs?.takeIf { plausivel(it) }
            ?: n.horaPostagemMs?.takeIf { plausivel(it) }
            ?: n.horaChegadaMs
    }

    companion object {
        private const val ANO_2000_MS = 946_684_800_000L
        private const val UM_DIA_MS = 86_400_000L
    }
}
