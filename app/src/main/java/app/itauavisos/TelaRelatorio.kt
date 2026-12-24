package app.itauavisos

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast

/**
 * O relatório da leitura do extrato, que o Isaac copia e cola no chat. O texto inteiro aparece antes de copiar, e só tem contagens
 * ([app.itauavisos.core.RelatorioExtrato]). O app não manda nada sozinho.
 */
class TelaRelatorio : TelaDeTextos() {
    override fun onResume() {
        super.onResume()
        val relatorio = intent.getStringExtra(TEXTO).orEmpty()
        refazer {
            texto("Confira o texto abaixo, copie e cole no chat. Ele só tem contagens: nenhum nome, valor, data ou número da conta.")
            botao("Copiar relatório", principal = true) {
                getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Relatório da leitura", relatorio))
                Toast.makeText(this, "Relatório copiado.", Toast.LENGTH_SHORT).show()
            }
            texto(relatorio, topo = 16, copiavel = true)
        }
    }

    companion object {
        private const val TEXTO = "texto"
        fun abrir(ctx: Context, relatorio: String): Intent = Intent(ctx, TelaRelatorio::class.java).putExtra(TEXTO, relatorio)
    }
}
