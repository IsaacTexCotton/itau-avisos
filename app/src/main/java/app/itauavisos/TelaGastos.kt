package app.itauavisos

import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import app.itauavisos.Pecas.Companion.MATCH
import app.itauavisos.Pecas.Companion.WRAP
import app.itauavisos.core.AlertaGastos
import app.itauavisos.core.BuscaGastos
import app.itauavisos.core.ConstrutorPainel
import app.itauavisos.core.Escolhas
import app.itauavisos.core.FaltaFatura
import app.itauavisos.core.Gastos
import app.itauavisos.core.GuardaGastos
import app.itauavisos.core.Horas
import app.itauavisos.core.LinhaCategoria
import app.itauavisos.core.LivroCategorias
import app.itauavisos.core.Mudanca
import app.itauavisos.core.PainelGastos
import app.itauavisos.core.PainelGuardado
import app.itauavisos.core.PainelLivre
import app.itauavisos.core.PainelWidget
import app.itauavisos.core.Proprias
import app.itauavisos.core.SemanaCalendario
import app.itauavisos.core.Sentido
import app.itauavisos.core.TextosDosCards
import app.itauavisos.core.TextosGastos
import app.itauavisos.core.TextosLivre
import app.itauavisos.core.TransporteOkHttp
import java.io.File

/**
 * A primeira tela do app e a única dos gastos (pedidos do Isaac, 23/12/2026): quanto gastei, os gastos para organizar ([BlocoOrganizar])
 * e para onde o dinheiro foi. O que não é gasto fica em [TelaVerificacoes]; se a leitura ou o envio pararem, um alerta aqui leva até lá.
 * Desenho em docs/superpowers/specs/2026-12-23-tela-unica-gastos-design.md e 2026-12-23-canhoto-visual-design.md.
 *
 * Os números vêm prontos do script: a tela abre na hora com a última cópia guardada no aparelho, pergunta em segundo plano e troca quando
 * chegam. Sem internet, a cópia continua com um aviso. O texto vindo do script (nome de categoria) é só exibido, nunca interpretado, e a
 * única saída de rede é a do envio: o endereço do script. O que ela muda é só a categoria dos gastos, no caderno do celular ([Livro]).
 */
class TelaGastos : Activity() {
    private lateinit var p: Pecas
    private lateinit var rolagem: ScrollView
    private lateinit var topo: LinearLayout
    private lateinit var situacao: TextView
    private lateinit var avisos: LinearLayout
    private lateinit var numeros: LinearLayout
    private lateinit var convite: LinearLayout
    private lateinit var guardado: LinearLayout
    private lateinit var organizar: BlocoOrganizar
    private lateinit var painel: LinearLayout
    private val correcao = CorrecaoDeGasto(this, mudar = ::corrigir)
    private val cuidar by lazy { CuidarDaCategoria(this, ::desenhar) }

    private var copia: Gastos? = null
    /** Quando a cópia foi buscada. Não serve o geradoEmMs: o script só o renova quando um total muda. */
    private var copiaMs = 0L
    private var buscando = false
    private var problema: String? = null
    private var semRede = false
    /** O que está desenhado: uma escolha de categoria não precisa refazer os gráficos. */
    private var avisosNaTela: Pair<AlertaGastos?, List<String>>? = null
    private var painelNaTela: PainelGastos? = null
    private var guardadoNaTela: PainelGuardado? = null
    private var esperavam = 0
    private var comLivre = false
    private lateinit var espera: TextView
    /** Quem abriu a tela pediu o bloco de organizar (notificação, lembrete, fim do extrato). */
    private var irParaOrganizar = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // O app já estava aberto por uma notificação, e o ícone (ou o widget) abriria uma segunda Gastos por cima do que ele fazia.
        if (!isTaskRoot && intent.hasCategory(Intent.CATEGORY_LAUNCHER)) return finish()
        p = Pecas(this)
        topo = montarTopo()
        painel = p.coluna()
        convite = p.coluna()
        guardado = p.coluna()
        val conteudo = p.coluna().apply {
            clipChildren = false
            clipToPadding = false
            // Só para o foco: o leitor de tela continua lendo cada parte sozinha, e não a tela toda como uma coisa só.
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            setPadding(0, 0, 0, p.dp(24))
            // O foco fica aqui: redesenhar um bloco não leva a tela de volta para o começo.
            isFocusableInTouchMode = true
            descendantFocusability = ViewGroup.FOCUS_BEFORE_DESCENDANTS
        }
        rolagem = ScrollView(this).apply {
            id = R.id.rolagem_gastos
            fitsSystemWindows = true
            background = FundoComFaixa(this)
            addView(conteudo)
        }
        organizar = BlocoOrganizar(this, rolagem, ::inicioDoMes, ::abrirCategoria, ::desenharNumeros)
        conteudo.addView(topo)
        conteudo.addView(organizar.vista, naMargem().apply { topMargin = p.dp(12) })
        // Depois dos cards: o total do mês, os cards e as categorias precisam caber juntos na tela, e nada aqui tira as categorias do lugar.
        conteudo.addView(convite, naMargem())
        conteudo.addView(guardado, naMargem().apply { topMargin = p.dp(12) })
        conteudo.addView(painel, naMargem())
        setContentView(rolagem)
        if (savedInstanceState == null) lerPedido(intent) else organizar.retomar(savedInstanceState.getString(ESCOLHIDO), savedInstanceState.getString(SEPARADO))
        if (savedInstanceState == null) Partida.pedirPermissaoDoIcone(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // O ícone, o widget e a notificação fixa só trazem o app de volta: o card marcado continua marcado.
        if (!intent.hasCategory(Intent.CATEGORY_LAUNCHER)) lerPedido(intent)
    }

    private fun lerPedido(i: Intent) {
        // O nome antigo da tela dos cards: uma pergunta ou um lembrete que a versão anterior deixou na barra.
        irParaOrganizar = i.getBooleanExtra(ORGANIZAR, false) || i.hasExtra(Perguntas.ID_GASTO) || i.component?.className?.endsWith(".TelaCards") == true
        organizar.escolher(i.getStringExtra(Perguntas.ID_GASTO))
    }

    /** Girou o celular: as medidas mudam, e o resto (Desfazer, janela aberta, lugar da rolagem) continua. */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        organizar.largar()
        organizar.recomecarVisita()
        organizar.desenhar()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(ESCOLHIDO, organizar.escolhido)
        outState.putString(SEPARADO, organizar.separado)
    }

    override fun onResume() {
        super.onResume()
        Partida.aoMostrar(this)
        // A hora antes da cópia: se uma busca gravar no meio, a hora fica velha para ela, e nunca nova para a anterior.
        copiaMs = guarda(this).gravadaEm()
        copia = guarda(this).ler()
        organizar.recomecarVisita()
        atualizar()
        if (irParaOrganizar) organizar.porNaVista()
        irParaOrganizar = false
    }

    /** A gaveta de notificações passou por cima e voltou: um gasto pode ter sido respondido lá. */
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && organizar.desatualizado()) desenhar()
    }

    override fun onPause() {
        super.onPause()
        organizar.largar()
        Perguntas.arrumar(this)
        Envio.pedirSeFalta(this)
    }

    private fun atualizar() {
        Livro.acompanharNaTela(this)
        organizar.desenhar()
        // O que ainda não chegou ao script vai antes de perguntar os números.
        Envio.pedirSeFalta(this)
        buscar()
    }

    private fun buscar() {
        if (buscando) return
        if (!Configuracao.configurado(this)) {
            problema = "O envio ainda não está configurado. Em Verificações, cole o endereço e a chave do script."
            desenharNumeros()
            return
        }
        buscando = true                     // o problema anterior fica à vista até a resposta chegar
        desenharNumeros()
        val contexto = applicationContext
        val pedidaMs = agora()                 // o que ele escolher daqui até a resposta pode não estar nela
        executar {
            val resultado = try {
                val busca = buscador
                if (busca != null) busca(contexto) else buscaPadrao(contexto)
            } catch (_: RuntimeException) {
                // Só o fato de ter falhado: nunca a mensagem, que poderia trazer parte da resposta.
                BuscaGastos.Resultado.Ilegivel
            }
            val novo = (resultado as? BuscaGastos.Resultado.Novo)?.gastos
            val gravou = novo?.let { guarda(contexto).gravar(it) }
            runOnUiThread {
                buscando = false
                if (isDestroyed) return@runOnUiThread
                semRede = resultado == BuscaGastos.Resultado.SemRede
                if (novo != null) {
                    copia = novo
                    copiaMs = pedidaMs
                    problema = if (gravou == false) "Não consegui guardar a cópia para abrir sem internet." else null
                } else {
                    problema = explicarBusca(resultado, temCopia = copia != null)
                }
                desenharNumeros()
            }
        }
    }

    // ---------- desenho ----------

    private fun desenhar() {
        organizar.desenhar()
        desenharNumeros()
    }

    /**
     * O começo da tela: a faixa tangerina com a marca, os dois botões e os números do mês, e embaixo dela os avisos. A faixa fica a mesma do
     * começo ao fim: o foco do teclado e do leitor de tela não se perde ao tocar em Atualizar, e o leitor conta quando a busca termina ou
     * quando aparece um aviso.
     */
    private fun montarTopo() = p.coluna().apply {
        situacao = p.rotulo("", 13f).apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        avisos = p.coluna().apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        numeros = p.coluna()
        val nomes = p.coluna().apply { addView(p.titulo(getString(R.string.nome_app))); addView(situacao) }
        addView(p.coluna().apply {
            setBackgroundColor(Cores.TANGERINA)
            setPadding(p.dp(16), p.dp(4), p.dp(16), p.dp(14))
            clipToPadding = false
            // O desenho do último botão fica na margem; a área de toque passa dela.
            addView(p.linha().apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(p.desenho(R.drawable.ic_marca, 28))
                addView(nomes, LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginStart = p.dp(10); marginEnd = p.dp(8) })
                addView(p.botaoComNome(R.drawable.ic_atualizar, "Atualizar") { if (!organizar.ocupado) atualizar() })
                addView(p.botaoDeDesenho(R.drawable.ic_verificacoes, getString(R.string.nome_verificacoes), ::abrirVerificacoes))
            }, LinearLayout.LayoutParams(MATCH, WRAP).apply { marginEnd = -p.dp(12) })
            por(numeros, topo = 6)
        }, LinearLayout.LayoutParams(MATCH, WRAP))
        addView(avisos, naMargem())
    }

    private fun letraGrande() = resources.configuration.fontScale > 1.3f

    private fun naMargem() = LinearLayout.LayoutParams(MATCH, WRAP).apply { marginStart = p.dp(16); marginEnd = p.dp(16) }

    private fun abrirVerificacoes() = startActivity(Intent(this, TelaVerificacoes::class.java))

    /** Tudo menos o bloco dos cards. Com um card no ar, espera: mudar a altura do começo da tela tiraria as categorias de baixo do dedo. */
    private fun desenharNumeros() {
        if (organizar.ocupado) return               // o bloco chama de novo quando o card pousa
        organizar.acompanharMes()
        val livro = Livro.ler(this)
        val g = copia
        val esperam = livro.cards(inicioDoMes()).size
        val dados = g?.let { ConstrutorPainel.montar(it, agora(), esperam, escolhas(livro), devolvi(it, livro), livro::nomeDa, foraDaComparacao(it, livro), livro::destinoDe) }
        segurarCategorias()
        // No mesmo lugar da hora: começar e terminar a busca não empurra o resto da tela.
        situacao.mudar(if (buscando) "Atualizando..." else dados?.atualizadoEm ?: "Sem números ainda")
        desenharAvisos(listOfNotNull(if (dados == null) null else avisoApagando(livro), dados?.avisoVelho, problema, explicarErroEscolhas(livro.erro), dados?.avisoSalario))
        numeros.removeAllViews()
        val livre = livro.livre(agora())
        if (livre.digitado == null) numeros.desenharTotal(dados) else numeros.desenharLivre(livre, dados)
        desenharConvite(livre)
        desenharGuardado(livro)
        desenharPainelSeMudou(dados, esperam, temLivre = livre.digitado != null)
    }

    /** O alto quando ele já digitou o saldo: o que está livre, e embaixo a conta, as faturas e o que gastou. */
    private fun LinearLayout.desenharLivre(l: PainelLivre, d: PainelGastos?) {
        val (nome, valor, frase) = TextosLivre.topo(l, Horas.dia(agora()))
        fun conta() = startActivity(Intent(this@TelaGastos, TelaLivre::class.java))
        por(p.coluna().apply {
            addView(p.rotulo(nome, 15f))
            addView(p.rotulo(valor, 38f, forte = true).apply { maxLines = 1; p.encolher(this, 18, 38) }, LinearLayout.LayoutParams(MATCH, p.sp(48f)))
            addView(p.rotulo(frase, 15f))
            tocar("$nome: $valor. $frase", "ver de onde vem") { conta() }
        }, topo = 0)
        val tres = listOfNotNull(
            if (l.livre == null) null else Triple(TextosLivre.NA_CONTA, TextosLivre.valor(l.naConta), ::conta),
            Triple("Faturas", if (l.itau == null && l.outras == 0L) "Digitar" else TextosLivre.valor(l.faturas)) { startActivity(Intent(this@TelaGastos, TelaFaturas::class.java)) },
            d?.let { Triple("Gastei em " + it.cabecalho.substringBefore(',').lowercase(), it.gastei, null) },
        )
        val embaixo = letraGrande()
        por((if (embaixo) p.coluna() else p.linha()).apply {
            tres.forEachIndexed { i, (quem, quanto, abre) ->
                addView(if (embaixo) par(quem, quanto).apply { minimumHeight = p.dp(Pecas.TOQUE_DP); if (abre != null) tocar("$quem: $quanto", "abrir", abre) } else p.coluna().apply {
                    minimumHeight = p.dp(Pecas.TOQUE_DP)
                    addView(p.rotulo(quanto, 15f, forte = true).apply { maxLines = 1; p.encolher(this, 10, 15) }, LinearLayout.LayoutParams(MATCH, p.sp(20f)))
                    addView(p.rotulo(quem, 13f))
                    if (abre != null) tocar("$quem: $quanto", "abrir", abre) else numaParadaSo("$quem: $quanto")
                }, if (embaixo) LinearLayout.LayoutParams(MATCH, WRAP) else LinearLayout.LayoutParams(0, WRAP, 1f).apply { if (i > 0) marginStart = p.dp(10) })
            }
        }, topo = 8)
        // Outra frase ganhou o alto: a fatura que espera não pode sumir por isso.
        TextosLivre.espera(l)?.takeIf { it != frase }?.let { texto(it, tamanho = 13f, topo = 8) }
        if (d == null && !buscando) texto("O que você gastou aparece quando os números chegarem.", tamanho = 13f, topo = 8)
    }

    private fun View.tocar(falado: String, acao: String, aoTocar: () -> Unit) {
        contentDescription = falado
        if (this is ViewGroup) for (i in 0 until childCount) getChildAt(i).importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        isFocusable = true
        background = p.tocavel(null)
        p.comFoco(this)
        accessibilityDelegate = Pecas.comoBotao(acao)
        setOnClickListener { aoTocar() }
    }

    /** Embaixo dos cards, para não tirar as categorias do lugar: o convite para digitar, ou a fatura que falta. */
    private fun desenharConvite(l: PainelLivre) {
        val (titulo, frase) = when {
            l.digitado == null -> "Quer ver quanto está livre para gastar?" to "Digite o saldo da conta e as faturas dos cartões."
            l.falta == FaltaFatura.OUTRA_NOVA -> "Fatura nova do ${l.cartao}" to "Digite o total e o vencimento."
            l.falta != null -> "Confira a fatura do Itaú" to "Olhe no app do Itaú e digite o saldo e a fatura."
            else -> "" to ""
        }
        if (convite.tag == titulo) return
        convite.tag = titulo
        convite.removeAllViews()
        if (titulo.isEmpty()) return
        convite.por(p.titulo(titulo), topo = 16)
        convite.por(p.rotulo(frase, 15f), topo = 4)
        convite.por(p.botao("Digitar", Cores.TINTA) {
            val agora = Livro.ler(this).livre(agora())
            startActivity(if (agora.falta == FaltaFatura.OUTRA_NOVA) TelaDigitarFatura.nova(this, agora.cartao) else Intent(this, TelaConferirConta::class.java))
        }, topo = 10)
    }

    private fun desenharGuardado(livro: LivroCategorias) {
        val g = livro.guardado(agora())
        if (g == guardadoNaTela) return
        guardadoNaTela = g
        guardado.removeAllViews()
        guardado.addView(p.linhaDoGuardado(g, letraGrande()) {
            startActivity(Intent(this, if (g.valor == null) TelaCorrigirGuardado::class.java else TelaGuardado::class.java))
        }, LinearLayout.LayoutParams(MATCH, WRAP))
    }

    /** Quanto ele devolveu no mês dos números, se o Recebi da cópia já desconta. Sem o mês atual na resposta, a tela mostra outro mês, e a soma não seria dele. */
    private fun devolvi(g: Gastos, livro: LivroCategorias): Long {
        if (g.meses.none { it.mes == g.mesAtual } || !livro.numerosJaTem(copiaMs)) return 0L
        return runCatching { Horas.inicioDoDia(g.inicioMesAtual) }.getOrNull()?.let { livro.devolvido(it, agora()) } ?: 0L
    }

    /** As dele criadas depois que o mês passado começou, e Outros junto, se alguma já tem gasto: vazia, ela não tirou nada de Outros. O mês passado é o que vem na lista depois do mostrado, como em [ConstrutorPainel.montar]. */
    private fun foraDaComparacao(g: Gastos, livro: LivroCategorias): Set<String> =
        g.meses.getOrNull(g.meses.indexOfFirst { it.mes == g.mesAtual }.coerceAtLeast(0) + 1)?.let { livro.foraDaComparacao(it.inicio) }.orEmpty()
            .takeIf { fora -> fora.any { c -> Proprias.ehCodigo(c) && (g.porCategoria.any { it.categoria == c } || livro.resumoDaPropria(c).first > 0) } }.orEmpty()

    /** O script tira os apagados aos poucos: até lá, o total ainda os conta. */
    private fun avisoApagando(livro: LivroCategorias): String? =
        if (livro.apagandoNosTotais(agora())) "Estes números ainda podem contar o que você apagou. Com internet, eles se acertam em até uma hora: toque em Atualizar." else null

    private fun escolhas(livro: LivroCategorias): Escolhas = when {
        livro.apagandoNosTotais(agora()) -> Escolhas.NENHUMA            // a frase de cima já explica
        !livro.escolhaACaminho(agora()) -> Escolhas.NENHUMA
        livro.paraEnviar(1).isEmpty() -> Escolhas.A_CAMINHO
        semRede || !Configuracao.configurado(this) || explicarErroEscolhas(livro.erro) != null -> Escolhas.PARADAS
        // O script recebe perto de 150 por passada de 5 minutos: um extrato inteiro vai em várias.
        livro.paraEnviar(MUITAS).size == MUITAS -> Escolhas.MUITAS_A_CAMINHO
        else -> Escolhas.A_CAMINHO
    }

    /**
     * Com um card marcado, o próximo toque é numa categoria: se o começo da tela muda de altura (chegou um aviso, saiu outro), as
     * categorias ficam onde estavam. O começo não encolhe até a escolha, e o que ele cresce a rolagem compensa antes de desenhar.
     */
    private fun segurarCategorias() {
        val segura = organizar.escolhido != null && topo.height > 0
        topo.minimumHeight = if (segura) topo.height else 0
        if (!segura) return
        val onde = organizar.vista.top - rolagem.scrollY
        topo.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                topo.viewTreeObserver.removeOnPreDrawListener(this)
                val saiu = organizar.vista.top - rolagem.scrollY - onde
                if (saiu > 0) rolagem.scrollBy(0, saiu)
                return saiu <= 0
            }
        })
    }

    /** O alerta da leitura vem primeiro e diz o que muda para ele; a causa está em Verificações. Um aviso que fala da tela Verificações leva até ela. */
    private fun desenharAvisos(textos: List<String>) {
        val alerta = AlertaGastos.montar(Caderno.ler(this), VigiaLeitura.acessoLigado(this), Configuracao.configurado(this),
            ColetaDiagnostico.podeNotificar(this), System.currentTimeMillis())
        if (alerta to textos == avisosNaTela) return
        avisosNaTela = alerta to textos
        avisos.removeAllViews()
        alerta?.let { avisos.por(if (it.nivel == PainelWidget.Nivel.PARADO) p.parada(it.consequencia, ::abrirVerificacoes) else p.recado(it.consequencia, ::abrirVerificacoes), topo = 12) }
        textos.forEach { t -> avisos.por(p.recado(t, if (getString(R.string.nome_verificacoes) in t) ::abrirVerificacoes else null), topo = 12) }
    }

    /** Dentro da faixa tangerina: só texto em tinta. O que subiu ou desceu vai numa caixa branca, para a cor dele aparecer. */
    private fun LinearLayout.desenharTotal(d: PainelGastos?) {
        if (d == null) {
            texto(
                when {
                    buscando -> "Buscando os números no script..."
                    problema == null -> "Ainda não há números guardados."
                    else -> "Ainda não há números guardados neste celular."
                },
                topo = 0,
            )
            return
        }
        texto(d.cabecalho + ". " + d.rotuloGastei + ":", topo = 0)
        por(p.rotulo(d.gastei, 38f, forte = true).apply { maxLines = 1; p.encolher(this, 18, 38) }, topo = 0, altura = p.sp(48f))
        if (d.sentido == null) texto(d.frase, topo = 2) else por(comparacao(d.frase, d.sentido!!), topo = 4)
        d.recebi?.let { valor ->
            if (letraGrande()) por(recebiNumaLinha(valor, d.notaRecebi, Cores.TINTA), topo = 6) else por(p.coluna().apply {
                addView(p.rotulo(valor, 15f, forte = true))
                addView(p.rotulo("Recebi", 13f))
                d.notaRecebi?.let { addView(p.rotulo(it, 13f)) }
                numaParadaSo(recebiFalado(valor, d.notaRecebi))
            }, topo = 10)
        }
        d.semEntrada?.let { texto(it, tamanho = 13f, topo = 8) }
    }

    private fun recebiFalado(valor: String, nota: String?) = "Recebi: $valor" + if (nota == null) "" else ". $nota"

    /** O nome e o valor numa linha, com a nota da devolução embaixo. */
    private fun recebiNumaLinha(valor: String, nota: String?, cor: Int): View = if (nota == null) par("Recebi", valor) else p.coluna().apply {
        por(par("Recebi", valor), topo = 0)
        texto(nota, tamanho = 13f, cor = cor, topo = 0)
        numaParadaSo(recebiFalado(valor, nota))
    }

    private fun comparacao(t: String, sentido: Sentido): View {
        val (cor, desenho) = if (sentido == Sentido.A_MAIS) Cores.VINHO to R.drawable.ic_subiu else Cores.VERDE to R.drawable.ic_desceu
        return p.rotulo(t, 15f, cor, forte = true).apply {
            background = p.moldura(Color.WHITE, 12)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(p.dp(10), p.dp(6), p.dp(10), p.dp(6))
            compoundDrawablePadding = p.dp(8)
            setCompoundDrawablesRelative(getDrawable(desenho)?.apply { setBounds(0, 0, p.dp(20), p.dp(20)) }, null, null, null)
        }
    }

    /** Numa escolha de categoria só a frase da espera muda: os gráficos ficam como estão. */
    private fun desenharPainelSeMudou(d: PainelGastos?, esperam: Int, temLivre: Boolean) {
        val antes = painelNaTela
        val igual = painel.childCount > 0 && temLivre == comLivre && (esperam > 0) == (esperavam > 0) &&
            d?.copy(esperamCategoria = null) == antes?.copy(esperamCategoria = null)
        painelNaTela = d
        esperavam = esperam
        comLivre = temLivre
        if (!igual) {
            painel.removeAllViews()
            if (d != null) painel.desenharPainel(d, esperam, temLivre)
            painel.desenharAtalhos()
        }
        if (d == null) return
        espera.mudar(d.esperamCategoria.orEmpty())
        espera.visibility = if (d.esperamCategoria == null) View.GONE else View.VISIBLE
    }

    private fun TextView.mudar(t: String) { if (text.toString() != t) text = t }

    /** Uma pergunta por bloco. */
    private fun LinearLayout.desenharPainel(d: PainelGastos, esperam: Int, temLivre: Boolean) {
        if (temLivre || d.ritmo != null || d.mesmoPonto.isNotEmpty()) secao("Ritmo do mês", null)
        // Com o Livre no alto, o que recebeu e a comparação com o mês passado descem para cá.
        if (temLivre) {
            d.recebi?.let { por(recebiNumaLinha(it, d.notaRecebi, Cores.TINTA_CLARA), topo = 8) }
            por(par(d.rotuloGastei, d.gastei), topo = 4)
            d.contraRecebi?.let { t -> d.sentidoRecebi.let { s -> if (s == null) texto(t, topo = 6) else por(comparacao(t, s), topo = 6) } }
            d.semEntrada?.let { texto(it, tamanho = 13f, cor = Cores.TINTA_CLARA, topo = 6) }
            texto(d.frase, topo = 6)
        }
        d.ritmo?.let {
            por(GraficoRitmo(context, it), topo = 8)
            // O ponto é o mesmo do gráfico: a legenda não depende só da cor.
            legenda(Cores.TANGERINA_ESCURA to it.nomeAtual, Cores.CINZA to it.nomeAnterior, ponto = true)
        }
        if (d.mesmoPonto.isNotEmpty()) {
            texto("Gasto até o mesmo dia de cada mês", tamanho = 13f, cor = Cores.TINTA_CLARA, topo = 2)
            d.mesmoPonto.forEachIndexed { i, b ->
                por(par(b.nome, TextosGastos.reais(b.valor)), topo = 8)
                por(BarraComMarca(context, b.fracao, null, if (i == 0) Cores.TANGERINA_ESCURA else Cores.CINZA))
            }
        }

        secao("Onde foi", d.fraseCategorias)
        if (d.categorias.isEmpty()) texto("Nenhum gasto neste mês.")
        else texto("Toque numa categoria para ver os gastos dela.", tamanho = 13f, cor = Cores.TINTA_CLARA, topo = 2)
        d.categorias.forEach { por(linhaDaCategoria(it, esperam, d.quadradosNaMaior), topo = 4) }
        if (d.categorias.isNotEmpty()) texto("Cada quadradinho vale R$ ${TextosGastos.inteiros(d.valorDoQuadrado)}.", tamanho = 13f, cor = Cores.TINTA_CLARA)
        d.legendaMarca?.let { legenda(Cores.TINTA to it) }
        espera = p.rotulo("", 13f)
        por(espera, topo = 10)

        secao("Em que dias", d.fraseSemana)
        d.avisoDiasCortados?.let { texto(it, tamanho = 13f, cor = Cores.TINTA_CLARA) }
        if (d.semanas.isNotEmpty()) calendario(d.semanas)

        if (d.meses.isNotEmpty()) {
            secao("Meses", "Barra antes do traço: fechou no azul.")
            for (m in d.meses) {
                por(par(m.nome, m.situacao, forte = false), topo = 12)
                texto(m.valores, tamanho = 13f, cor = Cores.TINTA_CLARA, topo = 0)
                por(BarraComMarca(context, m.fracao, m.marca, Cores.TANGERINA_ESCURA))
            }
            legenda(Cores.TANGERINA_ESCURA to "Gastei", Cores.TINTA to "Recebi")
        }
    }

    private fun LinearLayout.desenharAtalhos() {
        secao("Mais", null)
        por(p.botao("Lista de gastos") { startActivity(Intent(context, TelaLista::class.java)) }, topo = 10)
        por(p.botao("Colocar o extrato (PDF)") { startActivity(Intent(context, TelaExtrato::class.java)) }, topo = 8)
        por(p.botao(getString(R.string.nome_verificacoes), acao = ::abrirVerificacoes), topo = 8)
    }

    /** Desenho, nome, valor e barra numa linha só de toque. "Sem categoria" leva aos cards, quando há. */
    private fun linhaDaCategoria(c: LinhaCategoria, esperam: Int, noMaior: Float): View = p.linha().apply {
        val toca = !c.semCategoria || esperam > 0
        gravity = Gravity.CENTER_VERTICAL
        // Um nome que o app não conhece fica com o desenho de "Outros".
        addView(p.desenho(if (c.semCategoria) R.drawable.cat_sem else VisualDaCategoria.de(c.chave)?.desenho ?: R.drawable.cat_outros, 24))
        addView(p.coluna().apply {
            // Com letra grande a seta sai, para o nome caber numa linha.
            addView(par(c.nome, TextosGastos.reais(c.valor), seta = if (letraGrande()) null else toca), LinearLayout.LayoutParams(MATCH, WRAP))
            addView(BarraDeQuadrados(context, c.fracao, c.marca, noMaior, if (c.semCategoria) Cores.CINZA else Cores.TANGERINA_ESCURA).apply { contentDescription = c.antes },
                LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = p.dp(2) })
        }, LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginStart = p.dp(12) })
        minimumHeight = p.dp(Pecas.TOQUE_DP)
        setPadding(0, p.dp(4), 0, p.dp(4))
        if (!toca) return@apply
        isFocusable = true
        background = p.tocavel(null)
        p.comFoco(this)
        accessibilityDelegate = Pecas.comoBotao(if (c.semCategoria) "organizar" else "ver os gastos")
        setOnClickListener { if (c.semCategoria) organizar.porNaVista() else abrirCategoria(c.chave) }
    }

    // ---------- os gastos de uma categoria ----------

    /**
     * O que entrou na categoria neste mês, no que o celular tem. A soma pode não ser a da barra (o script conta cada parcela no mês da
     * fatura dela, e tem o que veio antes do app), e a janela diz por quê. [chave]: a [LinhaCategoria.chave], e não o nome da tela.
     * Numa categoria dele, embaixo dos gastos fica o que ele pode fazer com ela ([CuidarDaCategoria]).
     */
    private fun abrirCategoria(chave: String) {
        val livro = Livro.ler(this)
        val desde = inicioDoMes()
        // A fatura que só vence depois deste mês conta no mês dela.
        val ate = java.time.LocalDate.parse(Horas.dia(desde)).plusMonths(1).toString()
        val dela = livro.daCategoria(chave, desde, ate)
        val sua = Proprias.ehCodigo(chave)
        val explica = when {
            sua && chave !in livro.saidas -> "É uma categoria sua, mas o nome dela não está neste celular. Dar um nome não mexe em nenhum número."
            chave !in livro.saidas -> if (dela.isEmpty()) "Nada chegou neste mês por aviso ou extrato." else "Toque num para trocar a categoria."
            dela.isEmpty() -> "Nenhuma compra deste mês chegou por aviso ou extrato neste celular. Parcela de compra de outro mês conta na barra, mas não aparece aqui."
            // Com letra grande a frase curta: os gastos e os dois botões de baixo precisam caber.
            sua && letraGrande() -> TextosGastos.reais(livro.totais(desde, ate)[chave] ?: 0L) + " no que chegou por aviso ou extrato neste celular."
            else -> TextosGastos.reais(livro.totais(desde, ate)[chave] ?: 0L) + " no que chegou por aviso ou extrato neste celular, sem as parcelas de " +
                "compras de outros meses. Toque num gasto para trocar a categoria."
        }
        val cabeca = p.coluna().apply {
            setPadding(p.dp(24), p.dp(20), p.dp(24), p.dp(8))
            addView(p.titulo(livro.nomeDa(chave) + ", neste mês"))
            addView(p.rotulo(explica, 15f, Cores.TINTA_CLARA), LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = p.dp(4) })
        }
        var janela: AlertDialog? = null
        janela = AlertDialog.Builder(this)
            .setCustomTitle(cabeca)
            .setView(if (sua) cuidar.acoes(chave) { janela?.dismiss() } else null)
            .setItems(dela.map { g ->
                // De uma compra parcelada, a soma conta uma parcela.
                val valor = if (g.parcelas > 1) TextosGastos.reais(g.total / g.parcelas) + " por mês" else TextosGastos.reais(g.centavos)
                (if (g.entrou) "+ " else "") + valor + " · " + g.resumo + " · " + Horas.nomeDoDia(g.ms, agora())
            }.toTypedArray()) { _, i ->
                if (livro.ehFatura(dela[i].id)) startActivity(Intent(this, TelaFaturas::class.java)) else correcao.abrir(dela[i])
            }
            .setNegativeButton("Fechar", null)
            .show()
        // Com muitos gastos é a lista que encolhe e rola, e não os botões de baixo.
        if (sua) janela.listView.parent.let { it as View }.let { v -> v.layoutParams = (v.layoutParams as? LinearLayout.LayoutParams)?.apply { weight = 1f } ?: v.layoutParams }
    }

    private fun corrigir(frase: (Mudanca) -> String, acao: (LivroCategorias) -> Mudanca?) {
        mudar(frase, acao)?.let { feita -> OutrasDevolucoes(this).perguntar(feita) { ids -> mudar(TextosDosCards::passaram) { it.passarParaDivisao(ids) } } }
    }

    private fun mudar(frase: (Mudanca) -> String, acao: (LivroCategorias) -> Mudanca?): Mudanca? {
        val antes = Livro.quantosEsperam(this)
        val feito = Livro.tentar(this) { listOfNotNull(acao(it)) }
        Toast.makeText(this, if (feito == null) Livro.SEM_GRAVAR else feito.firstOrNull()?.let(frase) ?: "Este gasto mudou. Confira de novo.", Toast.LENGTH_SHORT).show()
        Envio.pedirSeFalta(this)
        desenhar()
        if (Livro.quantosEsperam(this) > antes) organizar.porNaVista()
        return feito?.firstOrNull()
    }

    /** O mês dos números (que vira no Salário), se a cópia é recente; senão, o do calendário. */
    private fun inicioDoMes(): Long {
        val hoje = Horas.dia(agora())
        val doScript = copia?.takeIf { agora() - it.geradoEmMs < TRES_DIAS_MS }?.inicioMesAtual
        return doScript?.let { runCatching { Horas.inicioDoDia(it) }.getOrNull() } ?: Horas.inicioDoDia(hoje.take(8) + "01")
    }

    // ---------- peças da tela ----------

    private fun LinearLayout.secao(t: String, frase: String?) {
        por(View(context).apply { setBackgroundColor(Cores.LINHA) }, topo = 20, altura = p.dp(1))
        por(p.titulo(t), topo = 14)
        frase?.let { texto(it, tamanho = 13f, cor = Cores.TINTA_CLARA, topo = 2) }
    }

    /**
     * Nome à esquerda e valor à direita. O nome quebra a linha se for comprido; o valor nunca é cortado. [seta]: false guarda o lugar dela, para
     * os valores ficarem na mesma coluna.
     */
    private fun par(nome: String, valor: String, forte: Boolean = true, seta: Boolean? = null): View = p.linha().apply {
        gravity = Gravity.CENTER_VERTICAL
        addView(p.rotulo(nome, 15f), LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginEnd = p.dp(10) })
        addView(p.rotulo(valor, 15f, forte = forte), LinearLayout.LayoutParams(WRAP, WRAP))
        if (seta != null) addView(p.rotulo("›", 18f, Cores.TINTA_CLARA).apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO; if (!seta) visibility = View.INVISIBLE },
            LinearLayout.LayoutParams(WRAP, WRAP).apply { marginStart = p.dp(8) })
    }

    /** [ponto]: o primeiro item ganha um ponto redondo no lugar do traço. */
    private fun LinearLayout.legenda(vararg itens: Pair<Int, String>, ponto: Boolean = false) {
        itens.forEachIndexed { i, (cor, nome) ->
            val redondo = ponto && i == 0
            val linha = p.linha().apply { gravity = Gravity.CENTER_VERTICAL }
            linha.addView(View(context).apply { background = p.moldura(cor, if (redondo) 6 else 0) },
                LinearLayout.LayoutParams(p.dp(if (redondo) 12 else 16), p.dp(if (redondo) 12 else 3)).apply { marginStart = p.dp(if (redondo) 2 else 0); marginEnd = p.dp(if (redondo) 10 else 8) })
            linha.addView(p.rotulo(nome, 13f, Cores.TINTA_CLARA))
            por(linha, topo = 4)
        }
    }

    private fun LinearLayout.calendario(semanas: List<SemanaCalendario>) {
        val cabeca = p.linha()
        // Com letra grande a coluna do total sai, e ele vai por escrito embaixo da semana: espremido, ficaria menor que o resto.
        val colunaDoTotal = !letraGrande()
        DIAS_DA_SEMANA.dropLast(if (colunaDoTotal) 0 else 1).forEach { cabeca.addView(p.rotulo(it, 13f, Cores.TINTA_CLARA).apply { gravity = Gravity.CENTER; maxLines = 1; p.encolher(this, 7, 13) }, casa(p.sp(20f))) }
        por(cabeca, topo = 10)
        for (s in semanas) {
            val linha = p.linha()
            s.dias.forEachIndexed { i, c ->
                if (c == null) {
                    linha.addView(View(context), casa())
                } else {
                    val (fundo, tinta) = Cores.TONS[c.tom.coerceIn(0, Cores.TONS.size - 1)]
                    linha.addView(celula(c.dia.toString(), c.texto, tinta).apply {
                        background = GradientDrawable().apply { setColor(fundo); cornerRadius = p.dp(6).toFloat() }
                        numaParadaSo("${NOMES_DOS_DIAS[i]}, dia ${c.dia}: ${c.texto} reais")
                    }, casa())
                }
            }
            if (colunaDoTotal) linha.addView(celula("", s.total, Cores.TINTA).apply { numaParadaSo("Total da semana: ${s.total} reais") }, casa())
            por(linha, topo = 3)
            if (!colunaDoTotal) texto("Semana: R$ ${s.total}", tamanho = 13f, cor = Cores.TINTA_CLARA, topo = 2)
        }
    }

    /** O leitor de tela lê o conjunto de uma vez, em vez de parar em cada pedaço. */
    private fun ViewGroup.numaParadaSo(t: String) {
        contentDescription = t
        for (i in 0 until childCount) getChildAt(i).importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    }

    private fun celula(dia: String, valor: String, tinta: Int) = p.coluna().apply {
        setPadding(0, p.dp(3), 0, p.dp(3))
        addView(p.rotulo(dia, 13f, tinta).apply { gravity = Gravity.CENTER; maxLines = 1 })
        addView(p.rotulo(valor, 13f, tinta, forte = true).apply {
            gravity = Gravity.CENTER
            maxLines = 1
            // Um valor comprido ou letra grande no celular encolhe até caber, em vez de sair cortado.
            p.encolher(this, 7, 13)
        }, LinearLayout.LayoutParams(MATCH, p.sp(20f)))
    }

    private fun casa(altura: Int = MATCH) = LinearLayout.LayoutParams(0, altura, 1f).apply { marginEnd = p.dp(3) }

    private fun LinearLayout.por(v: View, topo: Int = 2, altura: Int = WRAP) =
        addView(v, LinearLayout.LayoutParams(MATCH, altura).apply { topMargin = p.dp(topo) })

    private fun LinearLayout.texto(t: String, tamanho: Float = 15f, negrito: Boolean = false, topo: Int = 6, cor: Int = Cores.TINTA) =
        por(p.rotulo(t, tamanho, cor, negrito), topo = topo)

    companion object {
        private val DIAS_DA_SEMANA = listOf("seg", "ter", "qua", "qui", "sex", "sáb", "dom", "total")
        private val NOMES_DOS_DIAS = listOf("Segunda", "Terça", "Quarta", "Quinta", "Sexta", "Sábado", "Domingo")
        private const val ESCOLHIDO = "escolhido"
        private const val ORGANIZAR = "organizar"
        private const val SEPARADO = "separado"
        private const val MUITAS = 100
        private const val TRES_DIAS_MS = 3 * 86_400_000L

        /** Abre a tela já nos cards, com o de [id] marcado. Se ela já está aberta embaixo de outra, volta para ela. */
        internal fun paraOrganizar(ctx: Context, id: String? = null): Intent = Intent(ctx, TelaGastos::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(ORGANIZAR, true)
            .apply { if (id != null) putExtra(Perguntas.ID_GASTO, id) }

        /**
         * O mesmo pedido do ícone do app: com o app aberto, volta para onde ele estava em vez de abrir outra tela por cima. É o do widget e o
         * da notificação fixa.
         */
        internal fun comoOIcone(ctx: Context): Intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            .setComponent(ComponentName(ctx, ICONE)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        /** O nome da entrada do app no Android. Nunca muda: se mudar, o ícone some da tela inicial do celular na atualização. */
        internal const val ICONE = "app.itauavisos.TelaAvisos"

        /** Troca a busca de verdade, nos testes. */
        internal var buscador: ((Context) -> BuscaGastos.Resultado)? = null
        /** Troca a linha de execução em segundo plano, nos testes (para rodar na hora). */
        internal var executar: (Runnable) -> Unit = { Thread(it).start() }
        /** O relógio das telas de gastos (esta, a lista e o extrato). */
        internal var agora: () -> Long = { System.currentTimeMillis() }

        /** A cópia fica em arquivo privado do app, fora do backup (allowBackup=false) e fora de qualquer log. */
        internal fun guarda(ctx: Context) = GuardaGastos(File(ctx.applicationContext.filesDir, "gastos.json"))

        private fun buscaPadrao(ctx: Context): BuscaGastos.Resultado {
            val endereco = Configuracao.endereco(ctx) ?: return BuscaGastos.Resultado.Ilegivel
            val chave = Configuracao.chave(ctx) ?: return BuscaGastos.Resultado.ErroDoScript("chave_ilegivel")
            return BuscaGastos(TransporteOkHttp(endereco, Envio.cliente), chave).buscar()
        }
    }
}

/** Texto para o Isaac de cada resultado que não trouxe números novos. Nunca repete texto vindo do script. */
internal fun explicarBusca(r: BuscaGastos.Resultado, temCopia: Boolean = true): String = when (r) {
    is BuscaGastos.Resultado.Novo -> ""
    BuscaGastos.Resultado.SemRede -> if (temCopia) "Sem internet agora. Mostrando a última cópia; toque em Atualizar quando a internet voltar."
        else "Sem internet agora. Toque em Atualizar quando a internet voltar."
    BuscaGastos.Resultado.ScriptAntigo -> "O script publicado é antigo e não conhece esta tela. Publique o script 0.11.0 (passo a passo em docs/planilha.md) e toque em Atualizar."
    BuscaGastos.Resultado.AppAntigo -> "O script é mais novo que este app. Atualize o app."
    BuscaGastos.Resultado.Ilegivel -> "O endereço respondeu algo que não é o script. Confira se a implantação está com acesso \"Qualquer pessoa\"."
    is BuscaGastos.Resultado.ErroDoScript -> when (r.codigo) {
        "chave_invalida" -> "O script recusou a chave. Em Verificações, cole a chave de novo e toque em Salvar."
        "chave_ilegivel" -> "Não consegui ler a chave guardada. Em Verificações, cole a chave de novo e toque em Salvar."
        "sem_planilha" -> "O script ainda não está ligado a uma planilha. Ligue a planilha (docs/planilha.md)."
        "sem_dados" -> "O script ainda não preparou os totais. Espere uns 5 minutos e toque em Atualizar."
        else -> "O script respondeu com um erro que o app não conhece." + if (temCopia) " Mostrando a última cópia." else ""
    }
}
