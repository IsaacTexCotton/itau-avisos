package app.itauavisos.core

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EnderecoScriptTest {
    // Montado em tempo de execução: endereços com cara de real não ficam no repositório.
    private val idFalso = "A".repeat(40)
    private val bom = "https://script.google.com/macros/s/$idFalso/exec"

    @Test fun `aceita so o endereco do app da Web`() {
        assertTrue(EnderecoScript.valido(bom))
        assertTrue(EnderecoScript.valido("  $bom\n"))
        listOf(
            "http://script.google.com/macros/s/$idFalso/exec",
            "https://script.google.com/macros/s/$idFalso/dev",
            "https://script.google.com.exemplo.com/macros/s/$idFalso/exec",
            "https://exemplo.com/?u=https://script.google.com/macros/s/$idFalso/exec",
            "https://script.google.com/macros/s/curto/exec",
            "$bom?x=1",
        ).forEach { assertFalse(EnderecoScript.valido(it), it) }
    }
}
