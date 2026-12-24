package app.itauavisos.core

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * O que o widget da tela inicial mostra, já em texto: se a leitura está funcionando, o último aviso e os 3 últimos
 * movimentos com valor. Só lê o registro do celular (nada de rede). Os prazos são os mesmos do [Diagnostico].
 *
 * As horas vão sempre com o dia ("22/12 14:32"), nunca "hoje": se o Android parar o app, o widget fica parado no
 * último desenho, e "hoje" passaria a mentir no dia seguinte. A hora de [conferido] mostra quando foi esse desenho.
 */
data class PainelWidget(
    val nivel: Nivel,
    val estado: String,
    val conferido: String,
    val ultimo: String,
    val linhas: List<String>,
    /** Frase no lugar das linhas quando não há movimento com valor. */
    val vazio: String?,
    val escondido: Boolean,
) {
    enum class Nivel { LENDO, ATENCAO, PARADO }

    companion object {
        internal const val ENVIO_PARADO = "Atenção: envio ao Gmail parado"
        const val MOVIMENTOS = 3
        const val OCULTO = "•••"
        private const val HORA_MS = 3_600_000L
        private val brasil: ZoneId = ZoneId.of("America/Sao_Paulo")
        private val diaHora = DateTimeFormatter.ofPattern("dd/MM HH:mm")

        fun montar(r: RegistroAvisos, acessoLigado: Boolean, agoraMs: Long, escondido: Boolean, apagado: (String) -> Boolean = { false }): PainelWidget {
            val (nivel, estado) = estado(r, acessoLigado, agoraMs)
            val avisos = r.lista
            val ultimo = avisos.firstOrNull()?.let { a ->
                "Último aviso: " + quando(a.horaItauMs) + (if (r.totalPendentes > 0) " · ${r.totalPendentes} esperando envio" else "")
            } ?: "Nenhum aviso guardado ainda"
            val linhas = avisos.asSequence().filterNot { apagado(it.id) }
                .mapNotNull { a -> ResumoAviso.de(a.titulo, a.texto)?.let { linha(it, a.horaItauMs, escondido) } }
                .take(MOVIMENTOS).toList()
            return PainelWidget(
                nivel = nivel,
                estado = estado,
                conferido = "conferido " + quando(agoraMs),
                ultimo = ultimo,
                linhas = linhas,
                vazio = if (linhas.isEmpty()) "Nenhum movimento com valor ainda." else null,
                escondido = escondido,
            )
        }

        /**
         * Do mais grave ao mais leve. A hora do último aviso não entra: um dia sem gasto não é leitura parada.
         * [comOPassado]: conta o que ainda não rodou (app recém-instalado) e o último autoteste sem permissão. Na tela Gastos não conta: o
         * que nunca rodou não é problema, e a permissão se confere na hora.
         */
        internal fun estado(r: RegistroAvisos, acesso: Boolean, agoraMs: Long, comOPassado: Boolean = true): Pair<Nivel, String> {
            fun atrasou(ms: Long, horas: Long) = if (ms == 0L) comOPassado else agoraMs - ms > horas * HORA_MS
            val v = r.vigia
            val t = r.autoteste
            return when {
                !acesso -> Nivel.PARADO to "Leitura parada: acesso a notificações desligado"
                v.faltasSeguidas >= 2 -> Nivel.PARADO to "Leitura parada: desconectada"
                t.ultimoResultado == Autoteste.Resultado.FALHOU && t.falhasSeguidas > 0 -> Nivel.PARADO to "Leitura parada: o autoteste falhou"
                v.faltasSeguidas == 1 -> Nivel.ATENCAO to "Atenção: leitura desconectada na última conferência"
                atrasou(v.ultimaMs, Diagnostico.HORAS_SEM_VIGIA) ->
                    Nivel.ATENCAO to "Atenção: o vigia não confere há mais de ${Diagnostico.HORAS_SEM_VIGIA} horas"
                atrasou(t.ultimoResultadoMs, Diagnostico.HORAS_SEM_AUTOTESTE) ->
                    Nivel.ATENCAO to "Atenção: autoteste atrasado"
                comOPassado && t.ultimoResultado == Autoteste.Resultado.SEM_PERMISSAO -> Nivel.ATENCAO to "Atenção: autoteste sem permissão de notificação"
                r.parado.isNotEmpty() -> Nivel.ATENCAO to ENVIO_PARADO
                else -> Nivel.LENDO to "Lendo os avisos"
            }
        }

        private fun linha(m: ResumoAviso, horaMs: Long, escondido: Boolean): String {
            val sinal = when (m.sinal) { ResumoAviso.Sinal.SAIDA -> "- "; ResumoAviso.Sinal.ENTRADA -> "+ "; ResumoAviso.Sinal.NENHUM -> "" }
            val valor = if (escondido) "R$ $OCULTO" else TextosGastos.reais(m.centavos)
            val quem = if (escondido) OCULTO else NomeDoLugar.bonito(m.quem).ifEmpty { "sem nome" }
            return "$sinal$valor · $quem · ${quando(horaMs)}"
        }

        private fun quando(ms: Long): String = Instant.ofEpochMilli(ms).atZone(brasil).format(diaHora)
    }
}
