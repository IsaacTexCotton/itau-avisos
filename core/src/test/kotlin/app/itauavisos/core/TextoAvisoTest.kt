package app.itauavisos.core

import kotlin.test.Test
import kotlin.test.assertEquals

class TextoAvisoTest {
    @Test fun `usa o texto expandido quando o curto vem cortado`() =
        assertEquals("Compra de R$ 45,90 aprovada em PADARIA CENTRAL", TextoAviso.escolher("Compra de R$ 45,90 apro…", "Compra de R$ 45,90 aprovada em PADARIA CENTRAL"))

    @Test fun `sem texto expandido usa o curto`() = assertEquals("Pix recebido", TextoAviso.escolher("Pix recebido", null))
    @Test fun `sem texto curto usa o expandido`() = assertEquals("Pix recebido", TextoAviso.escolher(null, " Pix recebido "))
    @Test fun `expandido menor e contido no curto fica o curto`() = assertEquals("Pix recebido de FULANO", TextoAviso.escolher("Pix recebido de FULANO", "Pix recebido"))
}
