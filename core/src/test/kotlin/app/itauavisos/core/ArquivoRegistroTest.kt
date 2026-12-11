package app.itauavisos.core

import app.itauavisos.core.Apoio.aviso
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

class ArquivoRegistroTest {
    private val pasta: File = Files.createTempDirectory("registro").toFile()

    @Test fun `sequencia sem buraco depois de reiniciar`() {
        val arquivo = File(pasta, "avisos.txt")
        ArquivoRegistro(arquivo).mudar { r -> (1..3).forEach { r.guardar(aviso(it)) } }
        // "Reinício": outro objeto lendo o mesmo arquivo, como depois de o Android matar o app.
        val depois = ArquivoRegistro(arquivo)
        depois.mudar { r -> r.guardar(aviso(3)); r.guardar(aviso(4)) }
        assertEquals(listOf(1L, 2L, 3L, 4L), ArquivoRegistro(arquivo).ler().itensFila.map { it.sequencia })
        assertFalse(File(pasta, "avisos.txt.tmp").exists())
    }

    @Test fun `erro no meio da mudanca nao grava nada`() {
        val arquivo = File(pasta, "avisos.txt")
        val g = ArquivoRegistro(arquivo)
        g.mudar { it.guardar(aviso(1)) }
        assertFailsWith<IllegalStateException> { g.mudar { r -> r.guardar(aviso(2)); error("falhou") } }
        assertEquals(1, g.ler().itensFila.size)
    }
}
