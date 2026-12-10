package app.itauavisos.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class JsonTest {
    @Test fun `texto escapado volta igual`() {
        val original = "Aspas \" barra \\ quebra\nlinha\ttab \u0001 acento é emoji 😀 separador  "
        assertEquals(original, Json.ler(Json.texto(original)))
    }

    @Test fun `metade solta de emoji vai escapada`() {
        val solta = "a\uD83Db"
        assertEquals("\"a\\ud83db\"", Json.texto(solta))
    }

    @Test fun `le objeto com lista, numero, booleano e nulo`() {
        val v = Json.ler(""" { "ok": true, "n": -1.5e2, "l": [1, "dois", null], "o": {} } """) as Map<*, *>
        assertEquals(true, v["ok"])
        assertEquals(-150.0, v["n"])
        assertEquals(listOf(1.0, "dois", null), v["l"])
        assertEquals(emptyMap<String, Any>(), v["o"])
    }

    @Test fun `JSON quebrado e recusado`() {
        listOf("", "{", "{\"a\":}", "[1,]", "<html>", "{\"a\":1} sobra", "\"sem fim", "{\"a\":tru}")
            .forEach { s -> assertFailsWith<IllegalArgumentException>(s) { Json.ler(s) } }
    }

    @Test fun `profundidade tem limite`() {
        assertFailsWith<IllegalArgumentException> { Json.ler("[".repeat(100) + "]".repeat(100)) }
    }
}
