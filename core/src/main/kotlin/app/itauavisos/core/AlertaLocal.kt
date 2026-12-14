package app.itauavisos.core

/**
 * E3: o caminho do e-mail pode estar quebrado (internet, chave, script fora do ar), e aí o alerta do script
 * nunca sairia. Se o script não responde há mais de 24 horas, o próprio celular avisa, numa notificação local.
 */
object AlertaLocal {
    const val HORAS_SEM_RESPOSTA = 24L
    private const val HORA_MS = 3_600_000L

    /**
     * O script está sem responder há mais de 24 horas? Conta desde a última resposta; se nunca respondeu,
     * desde o aviso que espera há mais tempo no celular. Sem o envio configurado não há o que avisar.
     */
    fun semResposta(r: RegistroAvisos, configurado: Boolean, agoraMs: Long): Boolean {
        if (!configurado) return false
        val limite = HORAS_SEM_RESPOSTA * HORA_MS
        if (r.ultimoContatoMs > 0) return agoraMs - r.ultimoContatoMs > limite
        val esperando = r.maisAntigoEsperandoFora(emptySet())
        return esperando > 0 && agoraMs - esperando > limite
    }

    /** Verdadeiro se é hora de mostrar a notificação: sem resposta, e a anterior (se houve) tem mais de 24 horas. */
    fun deveNotificar(r: RegistroAvisos, configurado: Boolean, agoraMs: Long): Boolean =
        semResposta(r, configurado, agoraMs) && agoraMs - r.alertaLocalMs >= HORAS_SEM_RESPOSTA * HORA_MS
}
