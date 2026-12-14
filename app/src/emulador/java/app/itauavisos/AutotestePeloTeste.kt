package app.itauavisos

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/** Só na variante "emulador": o mesmo que o botão "Testar a leitura agora" (`AutotesteDiario.rodar`). */
class AutotestePeloTeste : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val motivo = AutotesteDiario.rodar(ctx)
        Log.i("EmuladorTeste", "autoteste impedido=${motivo ?: "nao"}")
    }
}
