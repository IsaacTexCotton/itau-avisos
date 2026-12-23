package app.itauavisos.core

/**
 * O alerta curto no começo da tela Gastos, a primeira do app: a leitura parou, falta uma permissão ou o envio parou. Lá vai a
 * [consequencia], o que muda para o Isaac, e um toque leva à tela Verificações, que mostra a causa ([texto], a mesma frase do widget).
 * Null quando não há nada para ele resolver.
 */
data class AlertaGastos(val nivel: PainelWidget.Nivel, val texto: String, val consequencia: String) {
    companion object {
        private const val TOQUE = " Toque para resolver."
        private const val NAO_CHEGAM = "Os gastos novos não estão chegando aos números desta tela.$TOQUE"

        /** O que nunca rodou não conta: na primeira abertura o vigia e o autoteste ainda não tiveram a vez deles. */
        fun montar(r: RegistroAvisos, acesso: Boolean, configurado: Boolean, podeNotificar: Boolean, agoraMs: Long): AlertaGastos? {
            val (nivel, estado) = PainelWidget.estado(r, acesso, agoraMs, comOPassado = false)
            val atencao = PainelWidget.Nivel.ATENCAO
            return when {
                nivel == PainelWidget.Nivel.PARADO -> AlertaGastos(nivel, estado, "Os gastos novos não estão entrando.$TOQUE")
                !podeNotificar -> AlertaGastos(atencao, "Atenção: falta a permissão de notificações", "O app não consegue perguntar a categoria dos gastos novos.$TOQUE")
                estado == PainelWidget.ENVIO_PARADO -> AlertaGastos(nivel, estado, NAO_CHEGAM)
                nivel != PainelWidget.Nivel.LENDO -> AlertaGastos(nivel, estado, "Algum gasto novo pode estar ficando de fora.$TOQUE")
                AlertaLocal.semResposta(r, configurado, agoraMs) ->
                    AlertaGastos(atencao, "Atenção: o script não responde há mais de ${AlertaLocal.HORAS_SEM_RESPOSTA} horas", NAO_CHEGAM)
                else -> null
            }
        }
    }
}
