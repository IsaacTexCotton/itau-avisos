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

    /** Ex.: 10/12/2026 14:32 */
    fun curtaBrasil(ms: Long): String = Instant.ofEpochMilli(ms).atZone(brasil).format(formatoCurto)
}
