package app.itauavisos

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import app.itauavisos.core.FiltroItau
import app.itauavisos.core.Horas

/**
 * Tela de conferência dos sete ajustes do plano, com um botão para cada um. O acesso a notificações e a
 * liberação de bateria do Android o app confere sozinho; o resto a Xiaomi não deixa um app verificar,
 * então a tela pede que o Isaac confira e toque em "Conferi tudo".
 */
class TelaConferencia : TelaDeTextos() {
    override fun onResume() {
        super.onResume()
        // Ao voltar de um ajuste, a tela já mostra o novo estado.
        ConferirAjustes.conferir(this)
        desenhar()
    }

    private fun desenhar() {
        conteudo.removeAllViews()
        val s = Caderno.ler(this).sistema
        if (s.precisaConferir) {
            texto("O sistema do celular foi atualizado em " + Horas.curtaBrasil(s.mudouEmMs) +
                ". Atualizações às vezes desfazem estes ajustes. Confira cada um e toque em \"Conferi tudo\" no fim.")
        } else if (s.conferidoEmMs > 0) {
            texto("Última conferência: " + Horas.curtaBrasil(s.conferidoEmMs))
        }
        texto("Versão do sistema: " + Build.DISPLAY)

        val acesso = VigiaLeitura.acessoLigado(this)
        val bateria = IconeFixo.semOtimizacaoDeBateria(this)
        secao("O app confere sozinho")
        texto("Acesso a notificações: " + if (acesso) "ligado (bom)" else "DESLIGADO", negrito = !acesso)
        texto("Liberação de bateria do Android: " + if (bateria) "ligada (bom)" else "desligada", negrito = !bateria)
        botao("Abrir a liberação de bateria do Android") { abrir(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }

        secao("Os sete ajustes")
        item(
            "1. Configurações restritas",
            "No menu de três pontos desta página, toque em Permitir configurações restritas (se aparecer).",
            "Abrir a página do app",
        ) { abrir(detalhesDoApp()) }
        item(
            "2. Acesso a notificações" + if (acesso) " (ligado)" else " (DESLIGADO)",
            "Ligue \"${getString(R.string.nome_app)}\".",
            "Abrir acesso às notificações",
        ) { abrir(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
        item(
            "3. Bateria sem restrições",
            "Na página do app, Economia de bateria > Sem restrições.",
            "Abrir a página do app",
        ) { abrir(detalhesDoApp()) }
        item(
            "4. Início automático",
            "Na página do app, ligue o início automático. O app não consegue conferir este; confira você.",
            "Abrir a página do app",
        ) { abrir(detalhesDoApp()) }
        val seguranca = packageManager.getLaunchIntentForPackage(PACOTE_SEGURANCA)
        item(
            "5. Travar o app",
            "Na tela de apps recentes, segure o app e toque no cadeado. Ou no app Segurança: Acelerar > engrenagem > " +
                "Bloquear apps. O app não consegue conferir este; confira você.",
            if (seguranca != null) "Abrir o app Segurança" else null,
        ) { seguranca?.let { abrir(it) } }
        item(
            "6. Não pausar por falta de uso" + naoPausar(),
            "Desmarque \"Pausar atividade do app se não for usado\".",
            "Abrir as permissões do app",
        ) {
            abrir(
                if (Build.VERSION.SDK_INT >= 30) Intent(Intent.ACTION_AUTO_REVOKE_PERMISSIONS, Uri.parse("package:$packageName"))
                else detalhesDoApp()
            )
        }
        item(
            "7. Avisos do Itaú ligados",
            "Confira se os avisos do app do Itaú estão ligados aqui e dentro do próprio app do Itaú.",
            "Abrir os avisos do app do Itaú",
        ) {
            abrir(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, FiltroItau.PACOTE_ITAU))
        }

        botao("Conferi tudo", principal = true, topo = 20) {
            ConferirAjustes.marcarConferido(this)
            Toast.makeText(this, "Obrigado. O app avisa de novo se algo mudar.", Toast.LENGTH_LONG).show()
            finish()
        }
    }

    private fun naoPausar(): String = when (ColetaDiagnostico.naoPausar(this)) {
        true -> " (desmarcado)"
        false -> " (MARCADO)"
        null -> ""
    }

    private fun detalhesDoApp() = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))

    /** Se o sistema não tiver a tela pedida, abre a página do app, de onde dá para chegar em todas. */
    private fun abrir(intent: Intent) {
        try {
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            try {
                startActivity(detalhesDoApp())
            } catch (e2: ActivityNotFoundException) {
                Toast.makeText(this, "Não achei essa tela. Procure nos Ajustes do celular.", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun item(titulo: String, explicacao: String, rotulo: String?, acao: () -> Unit) {
        texto(titulo, negrito = true, topo = 16)
        texto(explicacao, topo = 2)
        if (rotulo != null) botao(rotulo, acao = acao)
    }

    companion object {
        /** App Segurança da Xiaomi, onde fica a trava de apps. */
        const val PACOTE_SEGURANCA = "com.miui.securitycenter"
    }
}
