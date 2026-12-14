package app.itauavisos

import app.itauavisos.core.MascaraCartao
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** O Keystore de verdade só existe no celular: aqui se prova que, sem ele, o app não quebra e o final vira "****". */
class ApelidoKeystoreTest {
    private val quatro = "7" + "3".repeat(3)

    @Test fun `apelido do Keystore e null ou tem 4 caracteres hexadecimais`() {
        val a = ApelidoKeystore.de(quatro)
        assertTrue(a == null || Regex("^#[0-9a-f]{4}$").matches(a))
    }

    @Test fun `a mascara com o Keystore nunca deixa o final do cartao`() {
        val m = MascaraCartao.mascarar("Compra no cartão final $quatro", ApelidoKeystore)
        assertTrue(m == "Compra no cartão final ****" || Regex("^Compra no cartão final #[0-9a-f]{4}$").matches(m))
        assertEquals(false, m.contains(quatro))
    }
}
