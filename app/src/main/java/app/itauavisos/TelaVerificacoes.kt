package app.itauavisos

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.Toast
import app.itauavisos.core.AlertaGastos
import app.itauavisos.core.Autoteste
import app.itauavisos.core.EnderecoScript
import app.itauavisos.core.Horas
import app.itauavisos.core.PainelWidget
import app.itauavisos.core.RegistroAvisos

/**
 * O que não é gasto: leitura ligada ou não, proteção contra o desligamento, envio e avisos lidos. Era a tela principal até a 0.11.0; desde
 * a 0.12.0 o app abre em Gastos e chega aqui pelo botão do topo, pelo alerta ou por "Mais" (pedido do Isaac, 23/12/2026).
 */
class TelaVerificacoes : TelaDeTextos() {
    private lateinit var campoEndereco: EditText
    private lateinit var campoChave: EditText

    override fun onResume() {
        super.onResume()
        Partida.aoMostrar(this)
        Livro.acompanharNaTela(this)
        desenhar()
    }

    /** Os campos nascem uma vez: sair para copiar a chave e voltar não apaga o que já foi digitado. */
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        campoEndereco = campo(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
        campoEndereco.setText(Configuracao.endereco(this).orEmpty())
        campoChave = campo(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)
    }

    private fun desenhar(): Unit = refazer {
        val ligado = leituraLigada()
        val registro = Caderno.ler(this)
        val podeNotificar = ColetaDiagnostico.podeNotificar(this)

        AlertaGastos.montar(registro, ligado, Configuracao.configurado(this), podeNotificar, System.currentTimeMillis())
            ?.let { por(if (it.nivel == PainelWidget.Nivel.PARADO) p.parada(it.texto) else p.recado(it.texto), 8) }
        texto(
            if (ligado) "Leitura dos avisos: ligada" else "Leitura dos avisos: desligada. Toque no botão abaixo e ligue \"${getString(R.string.nome_app)}\".",
            negrito = true, topo = 8,
        )
        botao("Abrir acesso às notificações", principal = !ligado) {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        if (!podeNotificar) {
            texto("Sem a permissão de notificações, o ícone fixo e o teste da leitura não funcionam.")
            botao("Abrir a permissão de notificações", principal = ligado) {
                startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
            }
        }
        if (registro.ultimaConexaoMs > 0) texto("Última ligação da leitura: " + Horas.curtaBrasil(registro.ultimaConexaoMs))
        if (registro.pacotesParecidos.isNotEmpty()) {
            texto("Outros apps com \"itau\" no nome vistos: " + registro.pacotesParecidos.joinToString(", "))
        }
        botao("Atualizar") { desenhar() }
        botao("Ver o diagnóstico") { startActivity(Intent(this, TelaDiagnostico::class.java)) }

        desenharProtecao(registro)
        desenharEnvio(registro)

        secao("Avisos lidos")
        val livro = Livro.ler(this)
        val itens = registro.itensFila.filterNot { livro.foiApagado(it.aviso.id) }.sortedByDescending { it.aviso.horaItauMs }
        texto(if (itens.isEmpty()) "Nenhum aviso do Itaú ainda." else "${itens.size} no celular.", cor = Cores.TINTA_CLARA)
        for (item in itens) {
            val a = item.aviso
            val marca = if (item.gmailId != null) "entregue" else "na fila"
            texto("#${item.sequencia} · " + Horas.curtaBrasil(a.horaItauMs) + " · " + a.titulo + " · " + marca, negrito = true, topo = 12)
            texto(a.texto, topo = 2, copiavel = true)
        }
        texto(getString(R.string.nome_app) + " · versão " + Envio.versaoApp(this), tamanho = 13f, topo = 24, cor = Cores.TINTA_CLARA)
    }

    private fun desenharProtecao(r: RegistroAvisos) {
        secao("Proteção contra o desligamento")
        val icone = IconeFixo.ligado(this)
        texto("Ícone fixo na barra: " + if (icone) "ligado" else "desligado")
        botao(if (icone) "Desligar o ícone fixo" else "Ligar o ícone fixo") {
            IconeFixo.definir(this, !icone)
            Partida.pedirPermissaoDoIcone(this)
            desenhar()
        }
        texto(
            if (IconeFixo.semOtimizacaoDeBateria(this)) "Liberação de bateria do Android: ligada (bom)"
            else "Liberação de bateria do Android: desligada. Sem ela, o app não consegue religar o ícone sozinho."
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

    private fun desenharEnvio(r: RegistroAvisos) {
        secao("Envio para o seu Gmail")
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

        comRotulo("Endereço do script (termina em /exec)", campoEndereco)
        comRotulo(if (Configuracao.temChave(this)) "Chave já guardada (só cole para trocar)" else "Chave do script", campoChave)
        botao("Salvar") { salvar() }
    }

    /** Com erro, o campo diz o que está errado e nada do que foi digitado se perde. */
    private fun salvar() {
        val chave = campoChave.text.toString().trim()
        if (!EnderecoScript.valido(EnderecoScript.limpar(campoEndereco.text.toString()))) {
            campoEndereco.error = "Precisa ser https://script.google.com/macros/s/.../exec"
            campoEndereco.requestFocus()
            return
        }
        if (chave.isNotEmpty() && !Configuracao.chaveValida(chave)) {
            campoChave.error = "Precisa ser a chave que o script mostrou, inteira."
            campoChave.requestFocus()
            return
        }
        if (!Configuracao.salvar(this, campoEndereco.text.toString(), chave.ifEmpty { null })) {
            aviso("Não consegui guardar. Confira se o celular tem espaço e toque em Salvar de novo.")
            return
        }
        if (!Configuracao.temChave(this)) aviso("Endereço salvo. Falta a chave.")
        else {
            Caderno.liberarEnvio(this)
            Envio.garantirSinalDeVida(this)
            Envio.pedir(this, sinal = true)
            aviso("Salvo. Testando o script; toque em Atualizar daqui a pouco.")
        }
        campoEndereco.setText(Configuracao.endereco(this).orEmpty())
        campoChave.text.clear()
        desenhar()
    }

    private fun explicar(codigo: String): String = explicarErroEnvio(codigo)

    private fun leituraLigada(): Boolean = VigiaLeitura.acessoLigado(this)

    private fun aviso(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()

    private fun campo(tipo: Int): EditText = EditText(this).apply {
        id = View.generateViewId()
        // O texto não vai para o estado que o Android grava ao girar ou fechar a tela: um dos campos é a chave.
        isSaveEnabled = false
        textSize = 16f
        inputType = tipo
        // O campo de senha troca a letra por uma de máquina.
        typeface = Pecas.letra(context)
        isSingleLine = true
        minHeight = p.dp(Pecas.TOQUE_DP)
        importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
    }

    /** O nome fica em cima do campo, e não dentro dele: continua à vista depois de preenchido. */
    private fun comRotulo(nome: String, campo: EditText) {
        texto(nome, tamanho = 13f, topo = 14, cor = Cores.TINTA_CLARA).labelFor = campo.id
        por(campo, 0)
    }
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
