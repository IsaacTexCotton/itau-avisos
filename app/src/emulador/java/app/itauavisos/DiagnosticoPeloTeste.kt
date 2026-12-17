package app.itauavisos

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * Só na variante "emulador": escreve no log os contadores do funil de leitura e os pacotes parecidos, para os casos 11 e 12
 * conferirem o que o app contou. Só números e nomes de pacote; nenhum texto de aviso.
 */
class DiagnosticoPeloTeste : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val r = Caderno.ler(ctx)
        Log.i(
            "EmuladorTeste",
            "funil conectado=${OuvinteItau.conectado} vistas=${r.itauVistas} sem_texto=${r.itauSemTexto} resumo=${r.itauResumoIgnorado} itens=${r.itensFila.size} " +
                "pendentes_parecidos=[${r.pacotesParecidosPendentes.joinToString(",")}] confirmados=[${r.pacotesConfirmados.joinToString(",")}]",
        )
    }
}
