package app.itauavisos.core

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

object Horas {
    private val brasil: ZoneId = ZoneId.of("America/Sao_Paulo")
    private val formato = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssxxx")
    private val formatoCurto = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")

    /** Ex.: 2026-12-10T14:32:05-03:00 */
    fun isoBrasil(ms: Long): String = Instant.ofEpochMilli(ms).atZone(brasil).format(formato)

    /** Lê uma hora ISO com fuso (ex.: 2027-01-10T15:00:00-03:00). Lança [java.time.format.DateTimeParseException] se não for. */
    fun paraMs(iso: String): Long = java.time.OffsetDateTime.parse(iso).toInstant().toEpochMilli()

    /** Ex.: 10/12/2026 14:32 */
    fun curtaBrasil(ms: Long): String = Instant.ofEpochMilli(ms).atZone(brasil).format(formatoCurto)

    /** O dia no Brasil, "AAAA-MM-DD". */
    fun dia(ms: Long): String = Instant.ofEpochMilli(ms).atZone(brasil).toLocalDate().toString()

    /** Meia-noite, no Brasil, do dia de [ms]. */
    fun inicioDoDia(ms: Long): Long = inicioDoDia(dia(ms))

    /** Meia-noite, no Brasil, do dia "AAAA-MM-DD". */
    fun inicioDoDia(dia: String): Long = java.time.LocalDate.parse(dia).atStartOfDay(brasil).toInstant().toEpochMilli()

    /** Minutos desde a meia-noite, no Brasil. */
    fun minutoDoDia(ms: Long): Int = Instant.ofEpochMilli(ms).atZone(brasil).toLocalTime().let { it.hour * 60 + it.minute }

    /** "hoje", "ontem" ou "sáb 19/12". */
    fun nomeDoDia(ms: Long, agoraMs: Long): String {
        val d = Instant.ofEpochMilli(ms).atZone(brasil).toLocalDate()
        val hoje = Instant.ofEpochMilli(agoraMs).atZone(brasil).toLocalDate()
        return when (d) {
            hoje -> "hoje"
            hoje.minusDays(1) -> "ontem"
            else -> DIAS[d.dayOfWeek.value - 1] + " %02d/%02d".format(d.dayOfMonth, d.monthValue)
        }
    }

    /** "hoje, 14:32". */
    fun quando(ms: Long, agoraMs: Long): String = nomeDoDia(ms, agoraMs) + minutoDoDia(ms).let { ", %02d:%02d".format(it / 60, it % 60) }

    private val DIAS = listOf("seg", "ter", "qua", "qui", "sex", "sáb", "dom")
}
