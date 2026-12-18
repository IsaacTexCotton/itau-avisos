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
}
