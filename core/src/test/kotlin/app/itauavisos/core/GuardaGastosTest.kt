package app.itauavisos.core

import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GuardaGastosTest {
    private val pasta: File = Files.createTempDirectory("gastos").toFile()
    private val arquivo = File(pasta, "gastos.json")
    private val exemplo = File("../exemplos/resposta-consulta.json").readText().trim()
    private fun gastos() = (ContratoConsulta.lerResposta(exemplo) as ContratoConsulta.Resposta.Ok).gastos

    @Test fun `sem arquivo nao ha copia`() {
        assertNull(GuardaGastos(arquivo).ler())
    }

    @Test fun `o que se grava volta igual, mesmo com outro objeto lendo o arquivo`() {
        GuardaGastos(arquivo).gravar(gastos())
        assertEquals(gastos(), GuardaGastos(arquivo).ler())
        assertFalse(File(pasta, "gastos.json.tmp").exists(), "a gravação atômica não deixa o temporário")
    }

    @Test fun `a copia diz quando foi gravada`() {
        val g = GuardaGastos(arquivo)
        assertEquals(0L, g.gravadaEm(), "sem cópia")
        val antes = System.currentTimeMillis() - 2_000       // há disco que arredonda a hora
        g.gravar(gastos())
        assertTrue(g.gravadaEm() in antes..System.currentTimeMillis() + 2_000, "${g.gravadaEm()}")
        arquivo.setLastModified(1_000_000L)
        assertEquals(1_000_000L, GuardaGastos(arquivo).gravadaEm())
    }

    @Test fun `gravar de novo troca a copia inteira`() {
        val g = GuardaGastos(arquivo)
        g.gravar(gastos())
        val novo = gastos().copy(aClassificar = 9, semSalarioHaDias = 47)
        g.gravar(novo)
        assertEquals(novo, g.ler())
    }

    @Test fun `arquivo corrompido e ignorado e o app segue sem copia`() {
        arquivo.writeText("{\"ok\":true,\"formato_consulta\":1,\"gastos\":{")           // cortado no meio
        assertNull(GuardaGastos(arquivo).ler())
        arquivo.writeText("<html>qualquer coisa</html>")
        assertNull(GuardaGastos(arquivo).ler())
        arquivo.writeBytes(byteArrayOf(0, -1, -2, 0x7f))
        assertNull(GuardaGastos(arquivo).ler())
        // E uma gravação nova conserta.
        GuardaGastos(arquivo).gravar(gastos())
        assertEquals(gastos(), GuardaGastos(arquivo).ler())
    }

    @Test fun `copia de formato desconhecido ou de erro do script nao vale como copia`() {
        arquivo.writeText(exemplo.replace("\"formato\":1,", "\"formato\":2,"))
        assertNull(GuardaGastos(arquivo).ler())
        arquivo.writeText("""{"ok":false,"erro":"sem_dados"}""")
        assertNull(GuardaGastos(arquivo).ler())
    }

    @Test fun `erro ao gravar nao apaga a copia anterior`() {
        val g = GuardaGastos(arquivo)
        g.gravar(gastos())
        val semPasta = GuardaGastos(File(File(pasta, "nao-existe"), "gastos.json"))
        runCatching { semPasta.gravar(gastos()) } // falha de gravação não pode derrubar quem chamou nem mexer na outra cópia
        assertEquals(gastos(), g.ler())
    }

    @Test fun `o texto guardado so tem totais e nomes de categoria`() {
        GuardaGastos(arquivo).gravar(gastos())
        val t = arquivo.readText()
        listOf("chave", "descricao", "texto", "titulo", "quem").forEach { assertFalse(t.contains("\"$it\""), it) }
    }

    @Test fun `varios objetos gravando o mesmo arquivo ao mesmo tempo nao se atrapalham`() {
        val a = gastos()
        val b = gastos().copy(aClassificar = 7)
        val resultados = java.util.concurrent.ConcurrentLinkedQueue<Boolean>()
        val fila = java.util.concurrent.Executors.newFixedThreadPool(8)
        repeat(200) { i ->
            fila.execute { resultados.add(GuardaGastos(arquivo).gravar(if (i % 2 == 0) a else b)) }
        }
        fila.shutdown()
        assertTrue(fila.awaitTermination(30, java.util.concurrent.TimeUnit.SECONDS))
        assertEquals(200, resultados.size)
        assertTrue(resultados.all { it }, "nenhuma gravação pode falhar")
        val lido = GuardaGastos(arquivo).ler()
        assertTrue(lido == a || lido == b, "o arquivo fica com uma cópia inteira, de um dos dois")
        assertFalse(File(pasta, "gastos.json.tmp").exists())
    }
}
