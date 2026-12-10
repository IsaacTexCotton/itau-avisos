package app.itauavisos.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class IdAvisoTest {
    private val hora = 1_796_923_925_000L // 10/12/2026 14:32:05 em Brasília

    @Test fun `id tem 64 caracteres hexadecimais`() =
        assertTrue(Regex("^[0-9a-f]{64}$").matches(IdAviso.calcular("0|com.itau|1|null|10123", hora, hora + 2000, "Compra", "texto")))

    @Test fun `mesmo aviso lido duas vezes da o mesmo id`() = assertEquals(
        IdAviso.calcular("k", hora, hora + 2000, "Compra", "texto"),
        IdAviso.calcular("k", hora, hora + 90_000, "Compra", "texto"),
    )

    @Test fun `sem hora do Itau usa a hora de chegada`() = assertEquals(
        IdAviso.calcular("k", null, hora, "Compra", "texto"),
        IdAviso.calcular("k", hora, hora + 5000, "Compra", "texto"),
    )

    @Test fun `texto diferente da id diferente`() = assertNotEquals(
        IdAviso.calcular("k", hora, hora, "Compra", "R$ 10,00"),
        IdAviso.calcular("k", hora, hora, "Compra", "R$ 10,01"),
    )

    @Test fun `valor conhecido nao muda entre versoes`() =
        assertEquals(sha256("v1\nk\n$hora\nCompra\ntexto"), IdAviso.calcular("k", hora, hora, "Compra", "texto"))

    private fun sha256(s: String) = java.security.MessageDigest.getInstance("SHA-256")
        .digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
}
