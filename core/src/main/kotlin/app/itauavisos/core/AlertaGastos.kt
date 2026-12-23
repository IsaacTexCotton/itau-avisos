package app.itauavisos.core

/**
 * O alerta curto no começo da tela Gastos, a primeira do app: a leitura parou, falta uma permissão ou o envio parou. Usa as mesmas
 * frases do widget, e um toque leva à tela Verificações. Null quando não há nada para o Isaac resolver.
 */
data class AlertaGastos(val nivel: PainelWidget.Nivel, val texto: String) {
    companion object {
        /** O que nunca rodou não conta: na primeira abertura o vigia e o autoteste ainda não tiveram a vez deles. */
        fun montar(r: RegistroAvisos, acesso: Boolean, configurado: Boolean, podeNotificar: Boolean, agoraMs: Long): AlertaGastos? {
            val (nivel, estado) = PainelWidget.estado(r, acesso, agoraMs, contarQuemNaoRodou = false)
            fun atencao(t: String) = AlertaGastos(PainelWidget.Nivel.ATENCAO, "Atenção: $t")
            return when {
                nivel == PainelWidget.Nivel.PARADO -> AlertaGastos(nivel, estado)
                !podeNotificar -> atencao("falta a permissão de notificações")
                nivel != PainelWidget.Nivel.LENDO -> AlertaGastos(nivel, estado)
                AlertaLocal.semResposta(r, configurado, agoraMs) -> atencao("o script não responde há mais de ${AlertaLocal.HORAS_SEM_RESPOSTA} horas")
                else -> null
            }
        }
    }
}
