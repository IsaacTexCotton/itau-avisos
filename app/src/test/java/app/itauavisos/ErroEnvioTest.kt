package app.itauavisos

import org.junit.Assert.assertTrue
import org.junit.Test

/** Revisão de 11/12/2026: com o script antigo, o app 0.3.7 para com "formato recusado" e precisa dizer o que fazer. */
class ErroEnvioTest {
    @Test fun `formato recusado pede para publicar o script novo`() {
        val t = explicarErroEnvio("formato_invalido")
        assertTrue(t, t.contains("publique a versão nova") && t.contains("Tentar de novo"))
    }
}
