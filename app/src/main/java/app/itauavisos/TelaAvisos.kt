package app.itauavisos

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.content.Intent
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import app.itauavisos.core.Autoteste
import app.itauavisos.core.Horas
import app.itauavisos.core.RegistroAvisos

/** Tela do app: leitura ligada ou não, configuração do envio, situação da fila e avisos lidos. */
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
        // Pede só ao abrir a tela e no botão do ícone. Pedir em onResume repetia o pedido logo depois de
        // um "não", porque a janela de permissão pausa a tela e a devolve.
        if (savedInstanceState == null) pedirPermissaoDoIcone()
    }

    override fun onResume() {
        super.onResume()
        Envio.garantirSinalDeVida(this)
        VigiaLeitura.agendar(this)
        // Com a tela aberta o Android sempre deixa ligar o ícone fixo.
        IconeFixo.garantir(this)
        Livro.acompanharNaTela(this)
        desenhar()
        WidgetTela.atualizar(this)
    }

    private fun desenhar() {
        conteudo.removeAllViews()
        val ligado = leituraLigada()
        val registro = Caderno.ler(this)

        texto(getString(R.string.nome_app) + " · versão " + Envio.versaoApp(this), tamanho = 20f, negrito = true)
        texto(
            if (ligado) "Leitura dos avisos: ligada" else "Leitura dos avisos: desligada. Toque no botão abaixo e ligue \"Avisos Itaú\".",
            negrito = true,
        )
        botao("Abrir acesso às notificações") {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        val esperam = Livro.quantosEsperam(this)
        botao(if (esperam > 0) "Organizar gastos ($esperam)" else "Organizar gastos") { startActivity(Intent(this, TelaCards::class.java)) }
        botao("Lista de gastos") { startActivity(Intent(this, TelaLista::class.java)) }
        botao("Atualizar") { desenhar() }
        botao("Ver o diagnóstico") { startActivity(Intent(this, TelaDiagnostico::class.java)) }
        if (Configuracao.configurado(this)) botao("Ver gastos") { startActivity(Intent(this, TelaGastos::class.java)) }

        desenharProtecao(registro)
        desenharEnvio(registro)

        if (registro.ultimaConexaoMs > 0) texto("Última ligação da leitura: " + Horas.curtaBrasil(registro.ultimaConexaoMs))
        if (registro.pacotesParecidos.isNotEmpty()) {
            texto("Outros apps com \"itau\" no nome vistos: " + registro.pacotesParecidos.joinToString(", "))
        }

        val itens = registro.itensFila.sortedByDescending { it.aviso.horaItauMs }
        texto("Avisos lidos: ${itens.size}", negrito = true, topo = dp(16))
        if (itens.isEmpty()) texto("Nenhum aviso do Itaú ainda.")
        for (item in itens) {
            val a = item.aviso
            val marca = if (item.gmailId != null) "entregue" else "na fila"
            texto("#${item.sequencia} · " + Horas.curtaBrasil(a.horaItauMs) + " · " + a.titulo + " · " + marca, negrito = true, topo = dp(12))
            texto(a.texto)
        }
    }

    private fun desenharProtecao(r: RegistroAvisos) {
        texto("Proteção contra o desligamento", tamanho = 18f, negrito = true, topo = dp(16))
        val icone = IconeFixo.ligado(this)
        texto("Ícone fixo na barra: " + if (icone) "ligado" else "desligado")
        botao(if (icone) "Desligar o ícone fixo" else "Ligar o ícone fixo") {
            IconeFixo.definir(this, !icone)
            pedirPermissaoDoIcone()
            desenhar()
        }
        texto(
            if (IconeFixo.semOtimizacaoDeBateria(this)) "Otimização de bateria do Android: desligada para o app (bom)"
            else "Otimização de bateria do Android: ligada para o app. Com ela, o app não consegue religar o ícone sozinho."
        )
        val v = r.vigia
        texto(
            if (v.ultimaMs > 0) "Vigia: última conferência " + Horas.curtaBrasil(v.ultimaMs) +
                (if (v.faltasSeguidas > 0) " · leitura desconectada em ${v.faltasSeguidas} conferência(s) seguida(s)" else " · leitura conectada")
            else "Vigia: ainda não conferiu (roda a cada 15 minutos)."
        )
        if (v.religamentos > 0) {
            texto("Pedidos para religar a leitura: ${v.religamentos} · último " + Horas.curtaBrasil(v.ultimoReligamentoMs))
        }
        if (v.ultimaQuedaMs > 0) texto("Última vez que a leitura caiu: " + Horas.curtaBrasil(v.ultimaQuedaMs))
        if (icone && v.iconeRecusadoMs > 0) {
            texto("O Android não deixou religar o ícone em segundo plano em " + Horas.curtaBrasil(v.iconeRecusadoMs) + ".")
        }

        val a = r.autoteste
        val resultado = a.ultimoResultado
        texto(
            when {
                a.enviadoMs > 0 -> "Autoteste: em andamento desde " + Horas.curtaBrasil(a.enviadoMs) + ". Toque em Atualizar daqui a pouco."
                resultado == null -> "Autoteste: ainda não rodou (roda uma vez por dia)."
                else -> "Autoteste: " + explicarAutoteste(resultado) + " em " + Horas.curtaBrasil(a.ultimoResultadoMs) +
                    " · passou ${a.passou}, falhou ${a.falhou}"
            },
            negrito = a.falhasSeguidas > 0,
        )
        botao("Testar a leitura agora") {
            val motivo = AutotesteDiario.rodar(this)
            aviso(if (motivo == null) "Teste começou. Toque em Atualizar em alguns segundos." else "Não deu para testar: " + explicarAutoteste(motivo))
            desenhar()
        }

        if (r.sistema.precisaConferir) {
            texto("O sistema do celular foi atualizado em " + Horas.curtaBrasil(r.sistema.mudouEmMs) + ". Confira os ajustes.", negrito = true)
        }
        botao("Conferir os ajustes do celular") { startActivity(Intent(this, TelaConferencia::class.java)) }
    }

    private fun explicarAutoteste(r: Autoteste.Resultado): String = when (r) {
        Autoteste.Resultado.PASSOU -> "a leitura viu a notificação de teste"
        Autoteste.Resultado.FALHOU -> "a leitura NÃO viu a notificação de teste; o app pediu para religar"
        Autoteste.Resultado.SEM_ACESSO -> "o acesso a notificações está desligado"
        Autoteste.Resultado.SEM_PERMISSAO -> "o app está sem permissão de mostrar notificações"
    }

    /** No Android 13 em diante, o ícone só aparece na barra com a permissão de notificações. */
    private fun pedirPermissaoDoIcone() {
        if (Build.VERSION.SDK_INT >= 33 && IconeFixo.ligado(this) &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
    }

    private fun desenharEnvio(r: RegistroAvisos) {
        texto("Envio para o seu Gmail", tamanho = 18f, negrito = true, topo = dp(16))
        val configurado = Configuracao.configurado(this)
        if (!configurado) {
            texto("Ainda não configurado. Cole o endereço do script e a chave que ele mostrou, e toque em Salvar.")
        } else {
            texto("Na fila: ${r.totalPendentes} · entregues: ${r.totalEntregues}")
            texto(
                if (r.ultimoContatoMs > 0) "Última resposta do script: " + Horas.curtaBrasil(r.ultimoContatoMs) +
                    (if (r.versaoScript.isNotEmpty()) " (script ${r.versaoScript})" else "")
                else "O script ainda não respondeu."
            )
            if (r.parado.isNotEmpty()) {
                texto("Envio parado: " + explicar(r.parado), negrito = true)
                botao("Tentar de novo") {
                    Caderno.liberarEnvio(this)
                    Envio.pedir(this, sinal = true)
                    aviso("Envio pedido. Toque em Atualizar daqui a pouco.")
                    desenhar()
                }
            } else if (r.ultimoErro.isNotEmpty()) {
                texto("Último problema (" + Horas.curtaBrasil(r.ultimoErroMs) + "): " + explicar(r.ultimoErro))
            }
            botao("Enviar agora e testar o script") {
                Envio.pedir(this, sinal = true)
                aviso("Envio pedido. Toque em Atualizar daqui a pouco.")
            }
        }

        val campoEndereco = campo(
            "Endereço do script (termina em /exec)",
            Configuracao.endereco(this).orEmpty(),
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI,
        )
        val campoChave = campo(
            if (Configuracao.temChave(this)) "Chave já guardada (só cole para trocar)" else "Chave do script",
            "",
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,
        )
        botao("Salvar") {
            val chave = campoChave.text.toString().trim()
            when {
                !Configuracao.salvar(this, campoEndereco.text.toString(), chave.ifEmpty { null }) ->
                    aviso("Confira: o endereço precisa ser https://script.google.com/macros/s/.../exec e a chave, a que o script mostrou.")
                !Configuracao.temChave(this) -> aviso("Endereço salvo. Falta a chave.")
                else -> {
                    Caderno.liberarEnvio(this)
                    Envio.garantirSinalDeVida(this)
                    Envio.pedir(this, sinal = true)
                    aviso("Salvo. Testando o script; toque em Atualizar daqui a pouco.")
                }
            }
            campoChave.text.clear()
            desenhar()
        }
    }

    private fun explicar(codigo: String): String = explicarErroEnvio(codigo)

    private fun leituraLigada(): Boolean = VigiaLeitura.acessoLigado(this)

    private fun aviso(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()

    private fun texto(t: String, tamanho: Float = 15f, negrito: Boolean = false, topo: Int = dp(6)) {
        conteudo.addView(TextView(this).apply {
            text = t
            textSize = tamanho
            setTextIsSelectable(true)
            if (negrito) setTypeface(typeface, Typeface.BOLD)
            setPadding(0, topo, 0, 0)
        })
    }

    private fun campo(dica: String, valor: String, tipo: Int): EditText = EditText(this).apply {
        hint = dica
        setText(valor)
        inputType = tipo
        isSingleLine = true
        importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
    }.also { conteudo.addView(it) }

    private fun botao(t: String, acao: (View) -> Unit) {
        conteudo.addView(Button(this).apply {
            text = t
            setOnClickListener(acao)
        })
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}

/** Texto para o Isaac de cada código de erro do envio. */
internal fun explicarErroEnvio(codigo: String): String = when {
    codigo == "chave_invalida" -> "o script recusou a chave. Cole a chave de novo e toque em Salvar."
    // O script antigo recusa o formato de envio novo (o 4 do app 0.5.0 pede o script 0.6.0): é o caso mais provável.
    codigo == "formato_invalido" -> "o script recusou o formato do envio. Se o script publicado é anterior ao 0.6.0, " +
        "publique a versão nova e toque em Tentar de novo. Se não for isso, me mande uma foto desta tela."
    codigo == "lote_grande" -> "o script recusou o tamanho do lote."
    codigo == "ocupado" -> "o script estava ocupado. Vou tentar de novo sozinho."
    codigo == "falha_gmail" -> "o Gmail não aceitou criar um e-mail. Vou tentar de novo sozinho."
    codigo == "resposta_ilegivel" -> "o endereço respondeu algo que não é o script. Confira se a implantação está com acesso \"Qualquer pessoa\"."
    codigo == "resposta_incompleta" -> "o script não confirmou todos os avisos. Vou tentar de novo sozinho."
    codigo == "chave_ilegivel" -> "não consegui ler a chave guardada. Cole a chave de novo e toque em Salvar."
    codigo.startsWith("rede_") -> "sem conexão com o script. Vou tentar de novo sozinho."
    else -> codigo
}
