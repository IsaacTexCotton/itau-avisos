package app.itauavisos

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * Só na variante "emulador": grava o endereço e a chave que o teste manda por `adb shell am broadcast`,
 * porque a chave só entra pela tela e fica cifrada no Keystore. Faz o mesmo que o botão Salvar.
 * Nunca escreve a chave no registro.
 */
class ConfigurarPeloTeste : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val salvou = Configuracao.salvar(
            ctx,
            intent.getStringExtra("endereco").orEmpty(),
            intent.getStringExtra("chave"),
        )
        if (salvou && Configuracao.configurado(ctx)) {
            Caderno.liberarEnvio(ctx)
            Envio.garantirSinalDeVida(ctx)
            Envio.pedir(ctx, sinal = true)
        }
        Log.i("EmuladorTeste", "configuracao salva=$salvou configurado=${Configuracao.configurado(ctx)}")
    }
}
