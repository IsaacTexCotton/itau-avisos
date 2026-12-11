package app.itauavisos.core

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FiltroItauTest {
    private val filtro = FiltroItau()

    @Test fun `aviso do Itau entra`() = assertTrue(filtro.deveCapturar("com.itau", false, "Compra aprovada", "texto"))
    @Test fun `aviso de outro app nao entra`() = assertFalse(filtro.deveCapturar("com.whatsapp", false, "Oi", "texto"))
    @Test fun `resumo de grupo e ignorado`() = assertFalse(filtro.deveCapturar("com.itau", true, "Itaú", "3 novas"))
    @Test fun `aviso vazio e ignorado`() = assertFalse(filtro.deveCapturar("com.itau", false, " ", null))
    @Test fun `pacote parecido e notado`() {
        assertTrue(filtro.pareceItau("com.itau.empresas"))
        assertFalse(filtro.pareceItau("com.itau"))
        assertFalse(filtro.pareceItau("com.nubank"))
    }
    @Test fun `o icone fixo do proprio app nao conta como parecido`() =
        assertFalse(filtro.pareceItau(FiltroItau.PACOTE_PROPRIO))
}
