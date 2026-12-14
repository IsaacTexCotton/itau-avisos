package app.itauavisos

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import app.itauavisos.core.Apelido
import app.itauavisos.core.ApelidoDoFinal
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey

/**
 * Apelido do final do cartão (decisão D3): HMAC-SHA256 do final com um segredo aleatório que nasce e fica dentro
 * do Android Keystore, e de lá não sai (o app só pede a assinatura). O backup do app está desligado e a chave do
 * Keystore não vai para a nuvem; se o app for desinstalado, o segredo some e os apelidos novos serão outros.
 * Se o Keystore falhar por qualquer motivo, devolve null e o final vira "****".
 */
object ApelidoKeystore : ApelidoDoFinal {
    private const val NOME_DA_CHAVE = "apelido_do_cartao"

    @Volatile private var chave: SecretKey? = null

    override fun de(final4: String): String? =
        try {
            Apelido.deMac { Mac.getInstance("HmacSHA256").apply { init(chave()) } }.de(final4)
        } catch (e: Exception) {
            null
        }

    private fun chave(): SecretKey =
        chave ?: synchronized(this) {
            chave ?: abrirOuCriar().also { chave = it }
        }

    private fun abrirOuCriar(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(NOME_DA_CHAVE, null) as? SecretKey)?.let { return it }
        val gerador = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, "AndroidKeyStore")
        gerador.init(KeyGenParameterSpec.Builder(NOME_DA_CHAVE, KeyProperties.PURPOSE_SIGN).build())
        return gerador.generateKey()
    }
}
