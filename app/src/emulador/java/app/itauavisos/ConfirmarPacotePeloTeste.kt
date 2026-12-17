package app.itauavisos

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/** Só na variante "emulador": o mesmo que o toque em "Usar este app como o Itaú" do diagnóstico (`--es pacote`). */
class ConfirmarPacotePeloTeste : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val pacote = intent.getStringExtra("pacote").orEmpty()
        val mudou = ConferirAjustes.usarPacoteComoItau(ctx, pacote)
        Log.i("EmuladorTeste", "confirmou pacote=$pacote mudou=$mudou")
    }
}
