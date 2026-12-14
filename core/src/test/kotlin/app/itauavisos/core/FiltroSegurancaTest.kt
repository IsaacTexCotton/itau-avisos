package app.itauavisos.core

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FiltroSegurancaTest {
    private fun exemplos(): List<Pair<String, String>> {
        val arq = listOf(File("../exemplos/seguranca.tsv"), File("exemplos/seguranca.tsv")).first { it.exists() }
        return arq.readLines(Charsets.UTF_8)
            .filter { it.isNotBlank() && !it.startsWith("#") }
            .map { val c = it.split('\t'); c[0] to c[1] }
    }

    @Test fun `exemplos comuns com o script`() {
        val lista = exemplos()
        assertTrue(lista.size >= 30)
        assertTrue(lista.any { it.second == "barra" } && lista.any { it.second == "entra" })
        for ((frase, esperado) in lista) {
            val barrou = FiltroSeguranca.ehAvisoDeSeguranca(null, frase)
            assertEquals(esperado == "barra", barrou, "frase: $frase")
        }
    }

    @Test fun `titulo tambem conta`() {
        assertTrue(FiltroSeguranca.ehAvisoDeSeguranca("Token Itaú", "829104"))
        assertTrue(FiltroSeguranca.ehAvisoDeSeguranca("Novo acesso", null))
        assertFalse(FiltroSeguranca.ehAvisoDeSeguranca("Compra aprovada", "R$ 45,90 em PADARIA"))
    }

    @Test fun `monta barra o aviso de seguranca e nao o grava`() {
        val montador = MontadorDeAviso()
        val hora = 1_796_923_925_000L
        fun n(texto: String) = NotificacaoLida("k", "com.itau", false, hora, hora + 2000, "Itaú", texto, null)
        assertNull(montador.montar(n("Seu código de verificação é 482913.")))
        assertEquals(MontadorDeAviso.Resultado.BARRADO_SEGURANCA, montador.avaliar(n("Token Itaú: 829104")).motivo)
        assertNotNull(montador.montar(n("Compra de R$ 45,90 aprovada")))
        // Outro app não conta como barrado: nunca foi lido.
        val outro = NotificacaoLida("k", "com.whatsapp", false, hora, hora + 2000, "x", "token 123456", null)
        assertEquals(MontadorDeAviso.Resultado.IGNORADO, montador.avaliar(outro).motivo)
    }

    @Test fun `contador de descartados fica no registro e sobrevive a recarga`() {
        val r = RegistroAvisos()
        assertEquals(0, r.descartadosSeguranca)
        r.anotarDescartadoSeguranca()
        r.anotarDescartadoSeguranca()
        assertEquals(0, r.totalPendentes)
        val volta = RegistroAvisos.deTexto(r.paraTexto())
        assertEquals(2, volta.descartadosSeguranca)
        // Nada do texto barrado aparece no arquivo: só o número.
        assertFalse(r.paraTexto().contains("token", ignoreCase = true))
    }
}
