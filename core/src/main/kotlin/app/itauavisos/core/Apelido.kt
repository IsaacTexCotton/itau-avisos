package app.itauavisos.core

import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** Dá o apelido de um final de cartão ("#a3f9"), ou null se não há como (aí a máscara usa "****"). */
fun interface ApelidoDoFinal {
    fun de(final4: String): String?
}

/**
 * Apelido do cartão (decisão D3): o final de 4 dígitos vira "#xxxx", com 4 caracteres hexadecimais de um
 * HMAC-SHA256 do final. O segredo é aleatório e fica só no Android Keystore do celular; sem ele não dá para voltar do
 * apelido ao final. O mesmo final dá sempre o mesmo apelido (o Claude consegue casar compra e estorno), e nenhum
 * dígito do cartão sai do celular.
 */
object Apelido {
    /** [novoMac] devolve um HMAC-SHA256 já iniciado com o segredo (no app, a chave do Keystore). */
    fun deMac(novoMac: () -> Mac): ApelidoDoFinal = ApelidoDoFinal { final4 ->
        val bytes = novoMac().doFinal(final4.toByteArray(Charsets.UTF_8))
        "#" + "%02x%02x".format(bytes[0].toInt() and 0xff, bytes[1].toInt() and 0xff)
    }

    /** Com um segredo em bytes. Serve aos testes (segredo fixo); o app usa a chave do Keystore. */
    fun comSegredo(segredo: ByteArray): ApelidoDoFinal = deMac {
        Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(segredo, "HmacSHA256")) }
    }
}
