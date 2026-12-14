package app.itauavisos

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * Só na variante "emulador": faz agora a conferência que o vigia faz a cada 15 minutos, pelo mesmo
 * código (`VigiaLeitura.conferir`), para o teste não esperar o relógio do WorkManager.
 */
class VigiarPeloTeste : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val acao = VigiaLeitura.conferir(ctx)
        Log.i("EmuladorTeste", "vigia acao=$acao acesso=${VigiaLeitura.acessoLigado(ctx)}")
    }
}
