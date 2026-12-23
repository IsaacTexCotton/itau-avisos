package app.itauavisos

import android.app.NotificationManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.Toast
import app.itauavisos.core.Aparelho
import app.itauavisos.core.Diagnostico

/** Junta o que o diagnóstico lê do Android. Nada do endereço, da chave ou dos avisos. */
object ColetaDiagnostico {
    fun aparelho(ctx: Context): Aparelho = Aparelho(
        versaoApp = Envio.versaoApp(ctx),
        versaoSistema = Build.DISPLAY.orEmpty(),
        android = Build.VERSION.SDK_INT,
        modelo = (Build.MANUFACTURER.orEmpty() + " " + Build.MODEL.orEmpty()).trim(),
        acessoNotificacoes = VigiaLeitura.acessoLigado(ctx),
        leituraConectada = OuvinteItau.conectado,
        bateriaLiberada = IconeFixo.semOtimizacaoDeBateria(ctx),
        permissaoNotificacoes = podeNotificar(ctx),
        naoPausar = naoPausar(ctx),
        iconeFixo = IconeFixo.ligado(ctx),
        envioConfigurado = Configuracao.configurado(ctx),
    )

    /**
     * Mesma condição do autoteste (AutotesteDiario.podeMostrar): notificações do app ligadas e o canal do
     * autoteste não bloqueado. Só lê o canal; não o cria.
     */
    fun podeNotificar(ctx: Context): Boolean {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        return nm.areNotificationsEnabled() &&
            nm.getNotificationChannel(AutotesteDiario.CANAL)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    /** true se "Pausar atividade do app se não for usado" está desmarcado; null se o Android não tem a opção. */
    fun naoPausar(ctx: Context): Boolean? {
        if (Build.VERSION.SDK_INT < 30) return null
        return try {
            ctx.packageManager.isAutoRevokeWhitelisted
        } catch (e: RuntimeException) {
            null
        }
    }

    fun relatorio(ctx: Context, agoraMs: Long = System.currentTimeMillis()): String =
        Diagnostico.relatorio(Caderno.ler(ctx), aparelho(ctx), agoraMs)
}

/**
 * Tela de diagnóstico: diz de cara se está tudo funcionando e mostra o relatório para copiar ou
 * compartilhar. Só lê; não muda nada no app.
 */
class TelaDiagnostico : TelaDeTextos() {
    override fun onResume() {
        super.onResume()
        desenhar()
    }

    private fun desenhar() {
        conteudo.removeAllViews()
        val agora = System.currentTimeMillis()
        val aparelho = ColetaDiagnostico.aparelho(this)
        val registro = Caderno.ler(this)
        val problemas = Diagnostico.problemas(registro, aparelho, agora)
        val relatorio = Diagnostico.relatorio(registro, aparelho, agora)

        if (problemas.isEmpty()) {
            texto("Tudo certo: o app está lendo e entregando os avisos.", tamanho = 17f, negrito = true, topo = 8)
        } else {
            texto(if (problemas.size == 1) "1 problema:" else "${problemas.size} problemas:", tamanho = 17f, negrito = true, topo = 8)
            problemas.forEach { texto("• $it") }
        }
        registro.pacotesParecidosPendentes.forEach { pacote ->
            texto("App parecido com o Itaú: $pacote. Só toque abaixo se for mesmo o app do banco; sem o toque nada dele é lido.")
            botao("Usar este app como o Itaú ($pacote)") {
                ConferirAjustes.usarPacoteComoItau(this, pacote)
                desenhar()
            }
        }
        if (registro.pacotesConfirmados.isNotEmpty()) {
            texto("Lendo também como Itaú: " + registro.pacotesConfirmados.joinToString(", "))
        }
        botao("Copiar o relatório") { copiar(relatorio) }
        botao("Compartilhar o relatório") { compartilhar(relatorio) }
        botao("Atualizar") { desenhar() }
        texto("O relatório tem só versões, ajustes, horários e contagens. Nenhum texto de aviso, valor ou cartão.", topo = 12)
        secao("Relatório")
        texto(relatorio, tamanho = 13f, fixo = true)
    }

    private fun copiar(relatorio: String) {
        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Diagnóstico do Canhoto", relatorio))
        Toast.makeText(this, "Relatório copiado.", Toast.LENGTH_SHORT).show()
    }

    private fun compartilhar(relatorio: String) {
        val envio = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Diagnóstico do Canhoto")
            putExtra(Intent.EXTRA_TEXT, relatorio)
        }
        startActivity(Intent.createChooser(envio, "Compartilhar o relatório"))
    }
}
