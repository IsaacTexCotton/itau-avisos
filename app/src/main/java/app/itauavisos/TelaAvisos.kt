package app.itauavisos

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import app.itauavisos.core.Horas

/** Tela da fase 1: mostra se a leitura está ligada e os avisos já lidos, com o cartão mascarado. */
class TelaAvisos : Activity() {
    private lateinit var conteudo: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        conteudo = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = dp(16)
            setPadding(p, p, p, p)
        }
        setContentView(ScrollView(this).apply {
            fitsSystemWindows = true
            addView(conteudo)
        })
    }

    override fun onResume() {
        super.onResume()
        desenhar()
    }

    private fun desenhar() {
        conteudo.removeAllViews()
        val ligado = leituraLigada()
        val registro = Caderno.ler(this)

        texto(getString(R.string.nome_app) + " · versão " + versao(), tamanho = 20f, negrito = true)
        texto("Fase 1: o app só lê e mostra. Nada sai do celular.")
        texto(
            if (ligado) "Leitura dos avisos: ligada" else "Leitura dos avisos: desligada. Toque no botão abaixo e ligue \"Avisos Itaú\".",
            negrito = true,
        )
        botao("Abrir acesso às notificações") {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        botao("Atualizar") { desenhar() }

        if (registro.ultimaConexaoMs > 0) texto("Última ligação da leitura: " + Horas.curtaBrasil(registro.ultimaConexaoMs))
        if (registro.erros > 0) texto("Erros na leitura de avisos: ${registro.erros}. Me avise se este número subir.")
        if (registro.pacotesParecidos.isNotEmpty()) {
            texto("Outros apps com \"itau\" no nome vistos: " + registro.pacotesParecidos.joinToString(", "))
        }

        val lista = registro.lista
        texto("Avisos lidos: ${lista.size}", negrito = true)
        if (lista.isEmpty()) texto("Nenhum aviso do Itaú ainda.")
        for (a in lista) {
            texto(Horas.curtaBrasil(a.horaItauMs) + " · " + a.titulo, negrito = true, topo = dp(12))
            texto(a.texto)
        }
    }

    private fun leituraLigada(): Boolean {
        val ligados = Settings.Secure.getString(contentResolver, "enabled_notification_listeners") ?: return false
        val eu = ComponentName(this, OuvinteItau::class.java)
        return ligados.split(':').any { ComponentName.unflattenFromString(it) == eu }
    }

    private fun versao(): String =
        packageManager.getPackageInfo(packageName, 0).versionName ?: "?"

    private fun texto(t: String, tamanho: Float = 15f, negrito: Boolean = false, topo: Int = dp(6)) {
        conteudo.addView(TextView(this).apply {
            text = t
            textSize = tamanho
            setTextIsSelectable(true)
            if (negrito) setTypeface(typeface, Typeface.BOLD)
            setPadding(0, topo, 0, 0)
        })
    }

    private fun botao(t: String, acao: (View) -> Unit) {
        conteudo.addView(Button(this).apply {
            text = t
            setOnClickListener(acao)
        })
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
