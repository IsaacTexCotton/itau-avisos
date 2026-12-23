package app.itauavisos

import android.app.Activity
import android.app.AlertDialog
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
import app.itauavisos.core.BuscaGastos
import app.itauavisos.core.Categorias
import app.itauavisos.core.ConstrutorPainel
import app.itauavisos.core.Escolhas
import app.itauavisos.core.Gastos
import app.itauavisos.core.GuardaGastos
import app.itauavisos.core.Horas
import app.itauavisos.core.LinhaCategoria
import app.itauavisos.core.LivroCategorias
import app.itauavisos.core.PainelGastos
import app.itauavisos.core.SemanaCalendario
import app.itauavisos.core.TextosGastos
import app.itauavisos.core.TransporteOkHttp
import java.io.File

/**
 * A tela dos gastos, uma só (pedido do Isaac, 23/12/2026): quanto gastei, os gastos para organizar ([BlocoOrganizar]) e para onde o
 * dinheiro foi. Desenho em docs/superpowers/specs/2026-12-23-tela-unica-gastos-design.md.
 *
 * Os números vêm prontos do script: a tela abre na hora com a última cópia guardada no aparelho, pergunta em segundo plano e troca quando
 * chegam. Sem internet, a cópia continua com um aviso. O texto vindo do script (nome de categoria) é só exibido, nunca interpretado, e a
 * única saída de rede é a do envio: o endereço do script. O que ela muda é só a categoria dos gastos, no caderno do celular ([Livro]).
 */
class TelaGastos : Activity() {
    private lateinit var p: Pecas
    private lateinit var rolagem: ScrollView
    private lateinit var topo: LinearLayout
    private lateinit var titulo: TextView
    private lateinit var situacao: TextView
    private lateinit var avisos: LinearLayout
    private lateinit var numeros: LinearLayout
    private lateinit var organizar: BlocoOrganizar
    private lateinit var painel: LinearLayout
    private val correcao = CorrecaoDeGasto(this, ::corrigir)

    private var copia: Gastos? = null
    private var buscando = false
    private var problema: String? = null
    private var semRede = false
    /** O que está desenhado: uma escolha de categoria não precisa refazer os gráficos. */
    private var avisosNaTela: List<String>? = null
    private var painelNaTela: PainelGastos? = null
    private var esperavam = 0
    private lateinit var espera: TextView
    /** Quem abriu a tela pediu o bloco de organizar (notificação, lembrete, fim do extrato). */
    private var irParaOrganizar = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        p = Pecas(this)
        topo = montarTopo()
        painel = p.coluna()
        val conteudo = p.coluna().apply {
            clipChildren = false
            clipToPadding = false
            // Só para o foco: o leitor de tela continua lendo cada parte sozinha, e não a tela toda como uma coisa só.
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            setPadding(p.dp(16), p.dp(8), p.dp(16), p.dp(24))
            // O foco fica aqui: redesenhar um bloco não leva a tela de volta para o começo.
            isFocusableInTouchMode = true
            descendantFocusability = ViewGroup.FOCUS_BEFORE_DESCENDANTS
        }
        rolagem = ScrollView(this).apply {
            id = R.id.rolagem_gastos
            fitsSystemWindows = true
            addView(conteudo)
        }
        organizar = BlocoOrganizar(this, rolagem, ::abrirCategoria, ::desenharNumeros)
        conteudo.addView(topo)
        // O bloco vai um pouco além do texto, para os cards terem largura.
        conteudo.addView(organizar.vista, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = p.dp(12); marginStart = -p.dp(6); marginEnd = -p.dp(6) })
        conteudo.addView(painel)
        setContentView(rolagem)
        if (savedInstanceState == null) lerPedido(intent) else organizar.escolher(savedInstanceState.getString(ESCOLHIDO))
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        lerPedido(intent)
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
    }

    override fun onResume() {
        super.onResume()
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
            problema = "O envio ainda não está configurado. Na tela principal, cole o endereço e a chave do script."
            desenharNumeros()
            return
        }
        buscando = true                     // o problema anterior fica à vista até a resposta chegar
        desenharNumeros()
        val contexto = applicationContext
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
     * O começo da tela. A linha do mês e o botão ficam os mesmos do começo ao fim: o foco do teclado e do leitor de tela não se perde ao
     * tocar em Atualizar, e o leitor conta quando a busca termina ou quando aparece um aviso.
     */
    private fun montarTopo() = p.coluna().apply {
        titulo = p.titulo("Este mês")
        situacao = p.rotulo("", 13f, CoresGastos.CINZA_TEXTO).apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        avisos = p.coluna().apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        numeros = p.coluna()
        val nomes = p.coluna().apply { addView(titulo); addView(situacao) }
        por(p.linha().apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(nomes, LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginEnd = p.dp(8) })
            addView(p.botao("Atualizar") { if (!organizar.ocupado) atualizar() }, LinearLayout.LayoutParams(WRAP, WRAP))
        })
        por(avisos, topo = 0)
        por(numeros, topo = 0)
    }

    /** Tudo menos o bloco dos cards. Com um card no ar, espera: mudar a altura do começo da tela tiraria as categorias de baixo do dedo. */
    private fun desenharNumeros() {
        if (organizar.ocupado) return               // o bloco chama de novo quando o card pousa
        val livro = Livro.ler(this)
        val g = copia
        val esperam = livro.pendentes.size
        val dados = g?.let { ConstrutorPainel.montar(it, agora(), esperam, escolhas(livro)) }
        segurarCategorias()
        titulo.text = dados?.cabecalho ?: "Este mês"
        // No mesmo lugar da hora: começar e terminar a busca não empurra o resto da tela.
        situacao.mudar(if (buscando) "Atualizando..." else dados?.atualizadoEm ?: "Sem números ainda")
        desenharAvisos(listOfNotNull(dados?.avisoVelho, problema, explicarErroEscolhas(livro.erro), dados?.avisoSalario))
        numeros.removeAllViews()
        numeros.desenharTotal(dados)
        desenharPainelSeMudou(dados, esperam)
    }

    private fun escolhas(livro: LivroCategorias): Escolhas = when {
        !livro.escolhaACaminho(agora()) -> Escolhas.NENHUMA
        livro.paraEnviar(1).isEmpty() -> Escolhas.A_CAMINHO
        semRede || !Configuracao.configurado(this) || explicarErroEscolhas(livro.erro) != null -> Escolhas.PARADAS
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

    private fun desenharAvisos(textos: List<String>) {
        if (textos == avisosNaTela) return
        avisosNaTela = textos
        avisos.removeAllViews()
        textos.forEach { avisos.destaque(it) }
    }

    private fun LinearLayout.desenharTotal(d: PainelGastos?) {
        if (d == null) {
            texto(
                when {
                    buscando -> "Buscando os números no script..."
                    problema == null -> "Ainda não há números guardados."
                    else -> "Ainda não há números guardados neste aparelho."
                },
                topo = 12,
            )
            return
        }
        texto(d.rotuloGastei, tamanho = 14f, cor = CoresGastos.CINZA_TEXTO, topo = 10)
        texto(d.gastei, tamanho = 34f, negrito = true, topo = 0)
        texto(d.frase, tamanho = 16f, topo = 2)
    }

    /** Numa escolha de categoria só a frase da espera muda: os gráficos ficam como estão. */
    private fun desenharPainelSeMudou(d: PainelGastos?, esperam: Int) {
        val antes = painelNaTela
        val igual = painel.childCount > 0 && (esperam > 0) == (esperavam > 0) &&
            d?.copy(esperamCategoria = null) == antes?.copy(esperamCategoria = null)
        painelNaTela = d
        esperavam = esperam
        if (!igual) {
            painel.removeAllViews()
            if (d != null) painel.desenharPainel(d, esperam)
            painel.desenharAtalhos()
        }
        if (d == null) return
        espera.mudar(d.esperamCategoria.orEmpty())
        espera.visibility = if (d.esperamCategoria == null) View.GONE else View.VISIBLE
    }

    private fun TextView.mudar(t: String) { if (text.toString() != t) text = t }

    /** Uma pergunta por bloco. */
    private fun LinearLayout.desenharPainel(d: PainelGastos, esperam: Int) {
        d.ritmo?.let {
            por(GraficoRitmo(context, it), topo = 12)
            legenda(CoresGastos.AZUL to it.nomeAtual, CoresGastos.CINZA_BARRA to it.nomeAnterior)
        }
        if (d.mesmoPonto.isNotEmpty()) {
            texto("Gasto até o mesmo dia de cada mês", tamanho = 13f, cor = CoresGastos.CINZA_TEXTO, topo = 16)
            d.mesmoPonto.forEachIndexed { i, b ->
                por(par(b.nome, TextosGastos.reais(b.valor)), topo = 8)
                por(BarraComMarca(context, b.fracao, null, if (i == 0) CoresGastos.AZUL else CoresGastos.CINZA_BARRA))
            }
        }
        d.recebi?.let { por(par("Recebi", it), topo = 14) }
        d.aindaVence?.let { por(par("Ainda vence neste mês", it), topo = 4) }
        d.sobra?.let { por(par(d.rotuloSobra, it), topo = 4) }
        d.semEntrada?.let { texto(it, tamanho = 14f, cor = CoresGastos.CINZA_TEXTO, topo = 12) }

        secao("Onde foi", d.fraseCategorias)
        if (d.categorias.isEmpty()) texto("Nenhum gasto neste mês.")
        else texto("Toque numa categoria para ver os gastos dela.", tamanho = 14f, cor = CoresGastos.CINZA_TEXTO, topo = 2)
        d.categorias.forEach { por(linhaDaCategoria(it, esperam), topo = 4) }
        d.legendaMarca?.let { legenda(CoresGastos.TINTA to it) }
        espera = p.rotulo("", 14f)
        por(espera, topo = 10)

        secao("Em que dias", d.fraseSemana)
        d.avisoDiasCortados?.let { texto(it, tamanho = 13f, cor = CoresGastos.CINZA_TEXTO) }
        if (d.semanas.isNotEmpty()) calendario(d.semanas)

        if (d.meses.isNotEmpty()) {
            secao("Meses", "Barra antes do traço: fechou no azul.")
            for (m in d.meses) {
                por(par(m.nome, m.situacao, forte = false), topo = 12)
                texto(m.valores, tamanho = 13f, cor = CoresGastos.CINZA_TEXTO, topo = 0)
                por(BarraComMarca(context, m.fracao, m.marca, CoresGastos.AZUL))
            }
            legenda(CoresGastos.AZUL to "Gastei", CoresGastos.TINTA to "Recebi")
        }
    }

    private fun LinearLayout.desenharAtalhos() {
        secao("Mais", null)
        por(p.botao("Lista de gastos") { startActivity(Intent(context, TelaLista::class.java)) }, topo = 10)
        por(p.botao("Colocar o extrato (PDF)") { startActivity(Intent(context, TelaExtrato::class.java)) }, topo = 8)
    }

    /** Nome, valor e barra numa linha só de toque. "Sem categoria" leva aos cards, quando há. */
    private fun linhaDaCategoria(c: LinhaCategoria, esperam: Int): View = p.coluna().apply {
        val toca = !c.semCategoria || esperam > 0
        addView(par(c.nome, TextosGastos.reais(c.valor), seta = toca), LinearLayout.LayoutParams(MATCH, WRAP))
        addView(BarraComMarca(context, c.fracao, c.marca, if (c.semCategoria) CoresGastos.CINZA_BARRA else CoresGastos.AZUL).apply { contentDescription = c.antes },
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = p.dp(2) })
        minimumHeight = p.dp(Pecas.TOQUE_DP)
        setPadding(0, p.dp(4), 0, p.dp(4))
        if (!toca) return@apply
        isFocusable = true
        background = p.tocavel(null)
        accessibilityDelegate = Pecas.comoBotao(if (c.semCategoria) "organizar" else "ver os gastos")
        setOnClickListener { if (c.semCategoria) organizar.porNaVista() else abrirCategoria(c.nome) }
    }

    // ---------- os gastos de uma categoria ----------

    /**
     * O que entrou na categoria neste mês, no que o celular tem. A soma pode não ser a da barra (o script conta cada parcela no mês da
     * fatura dela, e tem o que veio antes do app), e a janela diz por quê.
     */
    private fun abrirCategoria(nome: String) {
        val livro = Livro.ler(this)
        val desde = inicioDoMes()
        val dela = livro.daCategoria(nome, desde)
        val explica = when {
            nome !in Categorias.SAIDA -> if (dela.isEmpty()) "Nada chegou neste mês por aviso ou extrato." else "Toque num para trocar a categoria."
            dela.isEmpty() -> "Nenhuma compra deste mês chegou por aviso ou extrato neste celular. Parcela de compra de outro mês conta na barra, mas não aparece aqui."
            else -> TextosGastos.reais(livro.totais(desde)[nome] ?: 0L) + " no que chegou por aviso ou extrato neste celular, sem as parcelas de " +
                "compras de outros meses. Toque num gasto para trocar a categoria."
        }
        val cabeca = p.coluna().apply {
            setPadding(p.dp(24), p.dp(20), p.dp(24), p.dp(8))
            addView(p.titulo(Categorias.rotulo(nome) + ", neste mês", 20f))
            addView(p.rotulo(explica, 14f, CoresGastos.CINZA_TEXTO), LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = p.dp(4) })
        }
        AlertDialog.Builder(this)
            .setCustomTitle(cabeca)
            .setItems(dela.map { g ->
                // De uma compra parcelada, a soma conta uma parcela.
                val valor = if (g.parcelas > 1) TextosGastos.reais(g.total / g.parcelas) + " por mês" else TextosGastos.reais(g.centavos)
                (if (g.entrou) "+ " else "") + valor + " · " + g.resumo + " · " + Horas.nomeDoDia(g.ms, agora())
            }.toTypedArray()) { _, i -> correcao.abrir(dela[i]) }
            .setNegativeButton("Fechar", null)
            .show()
    }

    private fun corrigir(certo: String, acao: (LivroCategorias) -> Boolean) {
        val antes = Livro.quantosEsperam(this)
        Toast.makeText(this, when (Livro.tentar(this, acao)) {
            true -> certo
            false -> "Este gasto mudou. Confira de novo."
            null -> Livro.SEM_GRAVAR
        }, Toast.LENGTH_SHORT).show()
        Envio.pedirSeFalta(this)
        desenhar()
        if (Livro.quantosEsperam(this) > antes) organizar.porNaVista()
    }

    /** O mês dos números (que vira no Salário), se a cópia é recente; senão, o do calendário. */
    private fun inicioDoMes(): Long {
        val hoje = Horas.dia(agora())
        val doScript = copia?.takeIf { agora() - it.geradoEmMs < TRES_DIAS_MS }?.inicioMesAtual
        return doScript?.let { runCatching { Horas.inicioDoDia(it) }.getOrNull() } ?: Horas.inicioDoDia(hoje.take(8) + "01")
    }

    // ---------- peças da tela ----------

    private fun LinearLayout.secao(t: String, frase: String?) {
        por(View(context).apply { setBackgroundColor(CoresGastos.GRADE) }, topo = 20, altura = p.dp(1))
        por(p.titulo(t), topo = 14)
        frase?.let { texto(it, tamanho = 14f, cor = CoresGastos.CINZA_TEXTO, topo = 2) }
    }

    /** Nome à esquerda e valor à direita. O nome quebra a linha se for comprido; o valor nunca é cortado. */
    private fun par(nome: String, valor: String, forte: Boolean = true, seta: Boolean = false): View = p.linha().apply {
        gravity = Gravity.CENTER_VERTICAL
        addView(p.rotulo(nome, 15f), LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginEnd = p.dp(10) })
        addView(p.rotulo(valor, 15f, forte = forte), LinearLayout.LayoutParams(WRAP, WRAP))
        if (seta) addView(p.rotulo("›", 18f, CoresGastos.CINZA_TEXTO).apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO },
            LinearLayout.LayoutParams(WRAP, WRAP).apply { marginStart = p.dp(8) })
    }

    private fun LinearLayout.legenda(vararg itens: Pair<Int, String>) {
        for ((cor, nome) in itens) {
            val linha = p.linha().apply { gravity = Gravity.CENTER_VERTICAL }
            linha.addView(View(context).apply { setBackgroundColor(cor) }, LinearLayout.LayoutParams(p.dp(16), p.dp(3)).apply { marginEnd = p.dp(8) })
            linha.addView(p.rotulo(nome, 13f, CoresGastos.CINZA_TEXTO))
            por(linha, topo = 4)
        }
    }

    private fun LinearLayout.calendario(semanas: List<SemanaCalendario>) {
        val cabeca = p.linha()
        DIAS_DA_SEMANA.forEach { cabeca.addView(p.rotulo(it, 11f, CoresGastos.CINZA_TEXTO).apply { gravity = Gravity.CENTER; maxLines = 1 }, casa()) }
        por(cabeca, topo = 10)
        for (s in semanas) {
            val linha = p.linha()
            for (c in s.dias) {
                if (c == null) {
                    linha.addView(View(context), casa())
                } else {
                    val (fundo, tinta) = CoresGastos.TONS[c.tom.coerceIn(0, CoresGastos.TONS.size - 1)]
                    linha.addView(celula(c.dia.toString(), c.texto, tinta).apply {
                        background = GradientDrawable().apply { setColor(fundo); cornerRadius = p.dp(5).toFloat() }
                        contentDescription = "Dia ${c.dia}: ${c.texto} reais"
                    }, casa())
                }
            }
            linha.addView(celula("", s.total, CoresGastos.TINTA).apply { contentDescription = "Total da semana: ${s.total} reais" }, casa())
            por(linha, topo = 3)
        }
    }

    private fun celula(dia: String, valor: String, tinta: Int) = p.coluna().apply {
        setPadding(0, p.dp(3), 0, p.dp(3))
        addView(p.rotulo(dia, 11f, tinta).apply { gravity = Gravity.CENTER })
        addView(p.rotulo(valor, 13f, tinta, forte = true).apply {
            gravity = Gravity.CENTER
            maxLines = 1
            // Um valor comprido ou letra grande no celular encolhe até caber, em vez de sair cortado.
            p.encolher(this, 7, 13)
        }, LinearLayout.LayoutParams(MATCH, p.sp(20f)))
    }

    private fun casa() = LinearLayout.LayoutParams(0, MATCH, 1f).apply { marginEnd = p.dp(3) }

    private fun LinearLayout.por(v: View, topo: Int = 2, altura: Int = WRAP) =
        addView(v, LinearLayout.LayoutParams(MATCH, altura).apply { topMargin = p.dp(topo) })

    private fun LinearLayout.destaque(t: String) = por(p.rotulo(t, 15f, Color.BLACK, forte = true).apply {
        background = p.moldura(CoresGastos.AMARELO, 8)
        setPadding(p.dp(10), p.dp(10), p.dp(10), p.dp(10))
    }, topo = 8)

    private fun LinearLayout.texto(t: String, tamanho: Float = 15f, negrito: Boolean = false, topo: Int = 6, cor: Int = CoresGastos.TINTA) =
        por(p.rotulo(t, tamanho, cor, negrito).apply { setTextIsSelectable(true) }, topo = topo)

    companion object {
        private val DIAS_DA_SEMANA = listOf("seg", "ter", "qua", "qui", "sex", "sáb", "dom", "total")
        private const val ESCOLHIDO = "escolhido"
        private const val ORGANIZAR = "organizar"
        private const val TRES_DIAS_MS = 3 * 86_400_000L

        /** Abre a tela já nos cards, com o de [id] marcado. Se ela já está aberta embaixo de outra, volta para ela. */
        internal fun paraOrganizar(ctx: Context, id: String? = null): Intent = Intent(ctx, TelaGastos::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(ORGANIZAR, true)
            .apply { if (id != null) putExtra(Perguntas.ID_GASTO, id) }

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
        "chave_invalida" -> "O script recusou a chave. Na tela principal, cole a chave de novo e toque em Salvar."
        "chave_ilegivel" -> "Não consegui ler a chave guardada. Na tela principal, cole a chave de novo e toque em Salvar."
        "sem_planilha" -> "O script ainda não está ligado a uma planilha. Ligue a planilha (docs/planilha.md)."
        "sem_dados" -> "O script ainda não preparou os totais. Espere uns 5 minutos e toque em Atualizar."
        else -> "O script respondeu com um erro que o app não conhece." + if (temCopia) " Mostrando a última cópia." else ""
    }
}
