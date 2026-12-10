package app.itauavisos

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import app.itauavisos.core.EnderecoScript
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Endereço do script e chave do app. A chave fica cifrada com uma chave do Android Keystore,
 * que não sai do aparelho. O backup do app está desligado, então nada disso vai para a nuvem.
 * A chave nunca é mostrada na tela nem escrita no registro do sistema.
 */
object Configuracao {
    private const val PREFS = "configuracao"
    private const val ENDERECO = "endereco"
    private const val CHAVE_CIFRADA = "chave_cifrada"
    private const val APELIDO_KEYSTORE = "chave_do_script"
    private val padraoChave = Regex("^[A-Za-z0-9_-]{32,256}$")

    fun chaveValida(chave: String) = padraoChave.matches(chave.trim())

    fun endereco(ctx: Context): String? =
        prefs(ctx).getString(ENDERECO, null)?.takeIf { EnderecoScript.valido(it) }

    fun temChave(ctx: Context) = prefs(ctx).getString(CHAVE_CIFRADA, null) != null

    fun configurado(ctx: Context) = endereco(ctx) != null && temChave(ctx)

    /** A chave decifrada, ou null se não houver ou não der para ler. */
    fun chave(ctx: Context): String? {
        val guardada = prefs(ctx).getString(CHAVE_CIFRADA, null) ?: return null
        return runCatching { decifrar(guardada) }.getOrNull()
    }

    /** Salva o endereço e, se vier, a chave nova. Devolve false se algo não estiver no formato. */
    fun salvar(ctx: Context, endereco: String, chaveNova: String?): Boolean {
        val e = EnderecoScript.limpar(endereco)
        if (!EnderecoScript.valido(e)) return false
        val editor = prefs(ctx).edit().putString(ENDERECO, e)
        if (!chaveNova.isNullOrBlank()) {
            if (!chaveValida(chaveNova)) return false
            editor.putString(CHAVE_CIFRADA, cifrar(chaveNova.trim()))
        }
        return editor.commit()
    }

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun chaveDoAparelho(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(APELIDO_KEYSTORE, null) as? SecretKey)?.let { return it }
        val gerador = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gerador.init(
            KeyGenParameterSpec.Builder(APELIDO_KEYSTORE, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gerador.generateKey()
    }

    private fun cifrar(texto: String): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, chaveDoAparelho())
        val cifrado = c.doFinal(texto.toByteArray(Charsets.UTF_8))
        return b64(c.iv) + ":" + b64(cifrado)
    }

    private fun decifrar(guardado: String): String {
        val (iv, cifrado) = guardado.split(':', limit = 2)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, chaveDoAparelho(), GCMParameterSpec(128, de64(iv)))
        return String(c.doFinal(de64(cifrado)), Charsets.UTF_8)
    }

    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)
    private fun de64(s: String) = Base64.decode(s, Base64.NO_WRAP)
}
