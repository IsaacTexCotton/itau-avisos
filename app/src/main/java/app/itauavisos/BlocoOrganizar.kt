package app.itauavisos

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.SystemClock
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import app.itauavisos.Pecas.Companion.MATCH
import app.itauavisos.Pecas.Companion.WRAP
import app.itauavisos.core.CardDeGastos
import app.itauavisos.core.Categorias
import app.itauavisos.core.Especie
import app.itauavisos.core.Gasto
import app.itauavisos.core.Horas
import app.itauavisos.core.LivroCategorias
import app.itauavisos.core.Mudanca
import app.itauavisos.core.ProblemaDoNome
import app.itauavisos.core.Proprias
import app.itauavisos.core.ResumoAviso
import app.itauavisos.core.TextosDosCards
import app.itauavisos.core.TextosGastos
import app.itauavisos.core.TextosLivre
import kotlin.math.hypot

/**
 * O bloco "para organizar" da tela Gastos: os gastos que esperam categoria viram cards e as categorias ficam logo abaixo. Dá para
 * segurar o card e arrastar até a categoria, ou tocar no card e depois nela (decisão do Isaac, 22/12/2026). Tudo que o arrastar faz
 * também se faz tocando, então serve com leitor de tela e letra grande. Só aparece enquanto há o que organizar ou desfazer.
 *
 * Cada card vale por um lugar ou pessoa, com todos os gastos que esperam (decisão dele, 24/12/2026, [LivroCategorias.cards]): a escolha
 * muda só os que o card mostrava, e a frase diz quantos antes do toque.
 *
 * O bloco vive dentro de uma tela que rola: por isso o arrastar começa com um toque longo, como na tela inicial do Android.
 * [inicioDoMes]: os lugares que mais pesam desde esse dia vêm primeiro. [aoAbrir] mostra o que já entrou numa categoria; [aoMudar] avisa que o caderno mudou ou que o card pousou.
 */
internal class BlocoOrganizar(
    private val tela: Activity,
    private val rolagem: ScrollView,
    private val inicioDoMes: () -> Long,
    private val aoAbrir: (String) -> Unit,
    private val aoMudar: () -> Unit,
) {
    /** O que os botões de baixo mostram. Depende do card que está na mão: dinheiro que entrou pede outras opções. */
    private enum class Grade { SAIDA, ENTRADA, REEMBOLSO, NOMES }

    /** O card que acabou de ir para Outros e pode ganhar um nome: a mudança dele é sempre a última de [feitas]. [conhecia]: o app já sabia do lugar antes. */
    private class ParaNomear(val card: CardDeGastos, val conhecia: Boolean) {
        val frase = (if (card.quantos == 1) TextosGastos.reais(card.soma) else TextosDosCards.quantos(card)) + " foram para Outros. Quer dar um nome?"
    }

    private val p = Pecas(tela)
    val vista: LinearLayout = p.coluna()
    private val titulo = p.titulo("")
    private val desfazer = p.botao("Desfazer", Color.WHITE) { voltarAtras() }
    /** No lugar do Desfazer enquanto um card de vários gastos está marcado. */
    private val ver = p.botao("", Color.WHITE) { focado()?.let { verUmPorUm(it) } }
    private val separar = CorrecaoDeGasto(tela, soEste = true) { _, acao -> guardarSeparado(acao) }
    /** Só com letra grande o botão vai para baixo da frase. */
    private val letraGrande = tela.resources.configuration.fontScale > 1.2f
    private val cards = p.coluna()
    private val dica = p.rotulo("", 13f, Cores.TINTA_CLARA)
    private val frase = p.linha()
    private val baixo = p.coluna()

    private var livro = LivroCategorias()
    private var esperam: List<CardDeGastos> = emptyList()
    /** Um gasto do card que está na mão. */
    var escolhido: String? = null
        private set
    /** O gasto que a notificação perguntou fica num card só dele: a resposta não pode levar os antigos junto. */
    var separado: String? = null
        private set
    private var mes = 0L
    /** Aviso sem sinal conhecido que o Isaac disse que é dinheiro que entrou. */
    private var entrouId: String? = null
    /** O card que espera o segundo passo do Reembolso. As opções "de quê?" valem só para ele. */
    private var reembolsoId: String? = null
    /** Enquanto ele não pega o próximo card, as opções são as categorias dele e Criar. O gasto já está guardado em Outros. */
    private var paraNomear: ParaNomear? = null
    private var alturaDasOpcoes = 0
    private var alturaDosCards = 0
    private var alturaDaDica = 0
    /** O próximo desenho mede tudo de novo, em vez de guardar o espaço que já estava em uso. */
    private var visitaNova = false
    private var grade = Grade.SAIDA
    private val feitas = ArrayDeque<Mudanca>()
    private val vistasCards = LinkedHashMap<String, View>()
    private val alvos = ArrayList<Pair<View, String>>()
    private var arrastando: Arraste? = null
    private class Arraste(val card: CardDeGastos, val vista: View, val x: Float, val y: Float, val rolado: Int) {
        var andou = false
        var agoraX = x
        var agoraY = y
    }

    /** Um card está no ar: a tela não pode redesenhar nada até ele pousar. */
    val ocupado: Boolean get() = arrastando != null

    init { montar() }

    // ---------- o que a tela pede ----------

    /** Marca o card de [id] (o toque em "Outra" na notificação) e esquece qualquer escolha pela metade. */
    fun escolher(id: String?) = retomar(id, id)

    fun retomar(escolhido: String?, separado: String?) {
        recomecarEscolha()
        this.escolhido = escolhido
        this.separado = separado
    }

    /** O mês dos números mudou (o salário entrou, ou chegou a primeira cópia): a ordem dos cards e o que falta também mudam. */
    fun acompanharMes() { if (!ocupado && escolhido == null && esperam.isNotEmpty() && inicioDoMes() != mes) desenhar(dica.text.toString()) }

    /** O caderno mudou por fora (a notificação, por exemplo) desde o último desenho? */
    fun desatualizado(): Boolean = !ocupado && Livro.ler(tela).paraTexto() != livro.paraTexto()

    /** A tela voltou: o espaço guardado para a visita anterior não vale mais. */
    fun recomecarVisita() { visitaNova = true }

    fun largar() { arrastando?.let { soltar(it, null) } }

    /** Rola até o bloco aparecer inteiro (ou o quanto couber, a partir do começo dele). */
    fun porNaVista() = depoisDeMedir {
        val (topo, passa) = medidas()
        if (topo < rolagem.scrollY || passa > 0) rolagem.scrollTo(0, minOf(topo, rolagem.scrollY + maxOf(passa, 0)))
    }

    /** As categorias ficaram abaixo da tela (celular deitado, letra grande): desce até elas, com a frase que diz o que fazer em cima. */
    private fun mostrarCategorias() = depoisDeMedir {
        val desce = minOf(medidas().second, vista.top + frase.top - rolagem.scrollY)
        if (desce > 0) rolagem.smoothScrollBy(0, desce)
    }

    /** Com letra grande, Outros fica bem abaixo da frase: sobe até ela, para a pergunta e os nomes não ficarem acima da tela. */
    private fun mostrarNomes() = depoisDeMedir {
        val onde = maxOf(vista.top + frase.top - p.dp(8), 0)
        if (onde < rolagem.scrollY) rolagem.smoothScrollTo(0, onde)
    }

    /** O começo do bloco na rolagem e quanto do fim dele passa da parte de baixo da tela (negativo: sobra espaço). */
    private fun medidas(): Pair<Int, Int> {
        val janela = rolagem.height - rolagem.paddingTop - rolagem.paddingBottom
        return maxOf(vista.top - p.dp(8), 0) to vista.bottom + p.dp(8) - (rolagem.scrollY + janela)
    }

    private fun depoisDeMedir(acao: () -> Unit) { vista.post { if (vista.visibility == View.VISIBLE) acao() } }

    // ---------- desenho ----------

    private fun montar() {
        listOf(desfazer, ver).forEach { it.background = p.tocavel(p.moldura(Color.WHITE, 12, Cores.EIXO)) }
        // O Desfazer fica ao lado da frase que conta o que mudou, perto do polegar. Com letra grande, embaixo dela.
        frase.apply {
            orientation = if (letraGrande) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            gravity = if (letraGrande) Gravity.START else Gravity.CENTER_VERTICAL
            minimumHeight = p.dp(Pecas.TOQUE_DP)
            addView(dica, if (letraGrande) LinearLayout.LayoutParams(MATCH, WRAP) else LinearLayout.LayoutParams(0, WRAP, 1f))
            listOf(ver, desfazer).forEach { addView(it, LinearLayout.LayoutParams(WRAP, WRAP).apply { if (letraGrande) topMargin = p.dp(4) else marginStart = p.dp(8) }) }
        }
        cards.clipChildren = false
        baixo.clipChildren = false
        dica.apply {
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            gravity = Gravity.CENTER_VERTICAL
        }
        vista.apply {
            // Sem sombra: o bloco sobe por cima dos gráficos só enquanto um card está no ar.
            outlineProvider = null
            clipChildren = false
            clipToPadding = false
            addView(titulo, LinearLayout.LayoutParams(MATCH, WRAP))
            addView(cards, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = p.dp(8) })
            addView(frase, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = p.dp(2); bottomMargin = p.dp(8) })
            addView(baixo, LinearLayout.LayoutParams(MATCH, WRAP))
        }
    }

    /** Com um card no ar não faz nada: quem o solta chama de novo. */
    fun desenhar(mensagem: String? = null) {
        if (ocupado) return
        livro = Livro.ler(tela)
        mes = inicioDoMes()
        val naMao = focado()?.ids.orEmpty()
        esperam = livro.cards(mes, separado)
        // Um gasto do card pode ter sido respondido na barra: o card continua na mão com os outros.
        if (esperam.none { escolhido in it.ids }) escolhido = if (escolhido == null) null else naMao.firstOrNull { id -> esperam.any { id in it.ids } }
        // Corrigido em outra tela, ele não espera mais nome.
        if (paraNomear?.card?.ids?.any { livro.gasto(it)?.categoria != Categorias.OUTROS } == true) paraNomear = null
        vista.visibility = if (esperam.isEmpty() && feitas.isEmpty() && mensagem == null) View.GONE else View.VISIBLE
        contar(esperam.size)
        mostrarBotao()
        val temCards = esperam.isNotEmpty()
        cards.visibility = if (temCards) View.VISIBLE else View.GONE
        baixo.visibility = if (temCards || paraNomear != null) View.VISIBLE else View.GONE
        // A frase nunca ocupa menos do que já ocupou: trocá-la não mexe no resto da tela, nem com letra grande.
        if (visitaNova || !temCards) alturaDaDica = 0
        dica.minLines = if (temCards) 2 else 1
        if (alturaDaDica > 0) dica.minHeight = alturaDaDica

        if (visitaNova) alturaDasOpcoes = 0
        alturaDosCards = if (temCards && !visitaNova) maxOf(alturaDosCards, cards.height) else 0
        cards.minimumHeight = alturaDosCards
        cards.removeAllViews()
        vistasCards.clear()
        // O escolhido (que pode ter vindo da notificação) fica sempre entre os que aparecem.
        val naTela = (esperam.filter { escolhido in it.ids } + esperam.filter { escolhido !in it.ids }).take(CARDS_NA_TELA).sortedBy { esperam.indexOf(it) }
        val porLinha = if (tela.resources.configuration.fontScale > 1.5f) 1 else 2
        naTela.chunked(porLinha).forEach { par ->
            val l = p.linha().apply { clipChildren = false }
            par.forEachIndexed { i, g -> l.addView(card(g), LinearLayout.LayoutParams(0, MATCH, 1f).apply { if (i > 0) marginStart = p.dp(8) }) }
            if (par.size < porLinha) l.addView(View(tela), LinearLayout.LayoutParams(0, MATCH, 1f).apply { marginStart = p.dp(8) })
            cards.addView(l, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = p.dp(8) })
        }
        if (esperam.size > naTela.size) cards.addView(p.rotulo(TextosDosCards.faltam(esperam, naTela.size, mes), 13f, Cores.TINTA_CLARA))
        if (paraNomear != null) desenharBaixo(Grade.NOMES)
        else if (temCards) desenharBaixo(gradePara(focado()?.primeiro ?: naTela.first().primeiro.takeIf { naTela.all { c -> c.primeiro.pedeEntrada } })) else alturaDasOpcoes = 0
        dizer(mensagem ?: dicaPadrao())
        visitaNova = false
    }

    private fun contar(esperam: Int) {
        titulo.maxHeight = Int.MAX_VALUE
        titulo.minHeight = 0
        titulo.maxLines = Int.MAX_VALUE
        // Sem dizer "gastos": um card pode ser dinheiro que entrou.
        titulo.text = if (esperam == 0) "Tudo organizado" else "$esperam para organizar"
    }

    /** O Desfazer e o "Ver os 12" usam o mesmo lugar: a altura da linha não muda, e nunca há três botões juntos. */
    private fun mostrarBotao() {
        val varios = focado()?.takeIf { it.quantos > 1 }
        varios?.let { ver.text = TextosDosCards.ver(it) }
        // Com letra grande o botão ganha uma linha: o lugar dela já fica guardado, para as categorias não descerem com o toque.
        val guardaLugar = letraGrande && feitas.isEmpty() && esperam.any { it.quantos > 1 }
        ver.visibility = if (varios != null) View.VISIBLE else if (guardaLugar) View.INVISIBLE else View.GONE
        desfazer.isEnabled = feitas.isNotEmpty()
        desfazer.visibility = if (feitas.isEmpty() || varios != null) View.GONE else View.VISIBLE
    }

    private fun card(c: CardDeGastos): View {
        val g = c.primeiro
        // O extrato só traz o dia, sem a hora.
        val quando = if (g.importadoMs > 0) Horas.nomeDoDia(g.ms, TelaGastos.agora()) else Horas.quando(g.ms, TelaGastos.agora())
        // Se o Pix foi ou veio, o "+" do valor já diz; assim a linha cabe no card.
        val noCard = when { g.tipo.isEmpty() -> ""; g.tipo.startsWith("Pix") -> "Pix · "; else -> g.tipo.replaceFirstChar { it.uppercase() } + " · " }
        val embaixo = if (c.quantos == 1) noCard + quando else noCard + "${c.quantos} vezes"
        val falado = (if (g.pedeEntrada) "Entrou " else "") + TextosGastos.reais(c.soma) +
            if (c.quantos == 1) ", " + listOf(g.nome, g.tipo, quando).filter { it.isNotEmpty() }.joinToString(", ") else " em ${TextosDosCards.quantos(c)}, ${g.nome}"
        val v = p.coluna().apply {
            minimumHeight = p.dp(96)
            setPadding(p.dp(12), p.dp(8), p.dp(12), p.dp(8))
            elevation = p.dp(1).toFloat()
            isFocusable = true
            addView(p.rotulo((if (g.pedeEntrada) "+ " else "") + TextosGastos.reais(c.soma), 20f, forte = true).apply { maxLines = 1; p.encolher(this, 8, 20) },
                LinearLayout.LayoutParams(MATCH, p.sp(28f)))
            addView(p.rotulo(g.nome, 15f).apply { if (resources.configuration.fontScale <= 1.2f) maxLines = 3; ellipsize = TextUtils.TruncateAt.END }, LinearLayout.LayoutParams(MATCH, WRAP, 1f))
            addView(p.rotulo(embaixo, 13f, if (c.quantos == 1) Cores.TINTA_CLARA else Cores.TINTA, forte = c.quantos > 1))
            for (i in 0 until childCount) getChildAt(i).importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            contentDescription = falado
            accessibilityDelegate = comoBotao
            setOnClickListener { tocarCard(c) }
        }
        p.comFoco(v)
        ligarArraste(v, c)
        vistasCards[g.id] = v
        pintarCard(v, escolhido in c.ids)
        return v
    }

    private fun pintarCards() = vistasCards.forEach { (id, v) -> pintarCard(v, esperam.firstOrNull { it.primeiro.id == id }?.let { escolhido in it.ids } == true) }

    private fun pintarCard(v: View, marcado: Boolean) {
        v.isSelected = marcado
        v.background = p.tocavel(p.moldura(if (marcado) Cores.PESSEGO else Color.WHITE, 12, if (marcado) Cores.TINTA else Cores.LINHA, if (marcado) 2 else 1))
    }

    private fun desenharBaixo(nova: Grade) {
        grade = nova
        // Trocar de opções não muda a altura: o resto da tela não pula enquanto um card está na mão.
        if (esperam.isEmpty()) alturaDasOpcoes = 0 else if (!visitaNova) alturaDasOpcoes = maxOf(alturaDasOpcoes, baixo.height)
        baixo.minimumHeight = alturaDasOpcoes
        baixo.removeAllViews()
        alvos.clear()
        val g = focado()?.primeiro
        when (nova) {
            Grade.SAIDA -> {
                // Só as nove: as dele ficam dentro de Outros.
                emLinhas(Categorias.SAIDA.map { alvo(it) })
                val semSinal = (g?.let { listOf(it) } ?: esperam.take(CARDS_NA_TELA).map { it.primeiro }).any { it.sinal == ResumoAviso.Sinal.NENHUM }
                emLinhas(listOfNotNull(
                    alvo(Categorias.E_MEU, "minhas contas"), alvoFatura(),
                    // Um Pix que ele enviou é sempre dinheiro que saiu: Ignorar dá o lugar, e a linha não cresce. Ele continua na Lista.
                    if (g?.especie == Especie.PIX_ENVIADO) alvoDivisao() else alvo(Categorias.IGNORAR, "não conta"),
                    if (semSinal) alvo(ENTROU, "salário e outros") else null, depoisSeServe(),
                ))
            }
            Grade.ENTRADA -> {
                emLinhas(listOf(alvo(Categorias.SALARIO, "abre o mês"), alvo(Categorias.OUTRAS_ENTRADAS, "vale, venda, 13º"), alvo(Categorias.REEMBOLSO, "desconta de um gasto")))
                emLinhas(listOfNotNull(
                    alvo(Categorias.E_MEU, "minhas contas"), alvo(Categorias.IGNORAR, "não conta"),
                    if (g != null && !g.pedeEntrada) alvo(FOI_GASTO, "voltar") else null, depoisSeServe(),
                ))
            }
            Grade.REEMBOLSO -> {
                emLinhas(livro.saidas.map { alvo(it) })
                emLinhas(listOf(alvo(CANCELAR)))
            }
            Grade.NOMES -> (livro.proprias.map { alvo(it.codigo) } + alvoCriar()).let { itens ->
                // Do tamanho das nove, mesmo quando são poucas: o lugar que sobra na linha fica vazio.
                val cabem = porLinha(3)
                emLinhas(itens + List((cabem - itens.size % cabem) % cabem) { View(tela) }, cabem)
            }
        }
    }

    /** Com um card só, não há fila. */
    private fun depoisSeServe(): View? = if (esperam.size > 1) alvo(DEPOIS, "fim da fila") else null

    /**
     * Três por linha; com letra muito grande, duas, para o nome caber inteiro. As quatro de baixo (É meu, Fatura, Ignorar ou Divisão, e Depois) vão numa linha só
     * quando cabem: com mais uma linha, o total do mês sairia da tela.
     */
    private fun porLinha(quantos: Int): Int = tela.resources.configuration.let {
        if (it.fontScale > 1.5f) 2 else if (quantos == 4 && it.fontScale <= 1.15f && it.screenWidthDp >= 360) 4 else 3
    }

    /** Com a altura que ela já teria, para a linha de quatro e a de três ficarem iguais. */
    private fun numaLinhaSo(legenda: TextView) {
        legenda.maxLines = 1
        legenda.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        legenda.layoutParams = LinearLayout.LayoutParams(MATCH, legenda.measuredHeight)
        p.encolher(legenda, 10, 13)
    }

    private fun emLinhas(itens: List<View>, cabem: Int = porLinha(itens.size)) = itens.chunked(cabem).forEach { tres ->
        // Na linha de quatro a legenda encolhe um pouco, em vez de quebrar.
        if (tres.size == 4) tres.forEach { v -> (v as ViewGroup).findViewWithTag<TextView>(LEGENDA)?.let(::numaLinhaSo) }
        val l = p.linha().apply { clipChildren = false }        // a categoria cresce um pouco com o card em cima
        tres.forEachIndexed { i, v -> l.addView(v, LinearLayout.LayoutParams(0, MATCH, 1f).apply { if (i > 0) marginStart = p.dp(8) }) }
        baixo.addView(l, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = p.dp(8) })
    }

    private fun alvo(nome: String, legenda: String = ""): View = p.coluna().apply {
        gravity = Gravity.CENTER
        minimumHeight = p.dp(Pecas.TOQUE_DP)
        setPadding(p.dp(4), p.dp(4), p.dp(4), p.dp(4))
        isFocusable = true
        VisualDaCategoria.de(nome)?.let { addView(p.desenho(it.desenho, 20)) }
        // O nome comprido que ele deu usa duas linhas, em vez de sair cortado.
        val linhas = if (Proprias.ehCodigo(nome) && livro.nomeDa(nome).length > CABE_NUMA_LINHA) 2 else 1
        addView(p.rotulo(livro.nomeDa(nome), 14f, forte = true).apply { gravity = Gravity.CENTER; maxLines = linhas; p.encolher(this, 9, 14) }, LinearLayout.LayoutParams(MATCH, p.sp(20f) * linhas))
        if (legenda.isNotEmpty()) addView(p.rotulo(legenda, 13f, Cores.TINTA_CLARA).apply { gravity = Gravity.CENTER; maxLines = 2; tag = LEGENDA })
        for (i in 0 until childCount) getChildAt(i).importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        contentDescription = livro.nomeDa(nome) + (if (legenda.isEmpty()) "" else ", $legenda")
        accessibilityDelegate = comoBotao
        setOnClickListener { tocarAlvo(nome) }
        p.comFoco(this)
        pintarAlvo(this, nome, false)
        alvos.add(this to nome)
    }

    /** Na tela cabe só "devolvi"; o leitor de tela diz inteiro. */
    private fun alvoDivisao(): View = alvo(Categorias.DIVISAO, "devolvi").apply { contentDescription = "Divisão, devolvi a parte de alguém" }

    private fun alvoCriar(): View = (alvo(CRIAR) as LinearLayout).apply {
        addView(p.rotulo("+", 16f, forte = true).apply { gravity = Gravity.CENTER; importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }, 0, LinearLayout.LayoutParams(MATCH, WRAP))
        contentDescription = "Criar uma categoria"
    }

    /** O lugar Fatura mostra o progresso da que está aberta. O espaço da barra fica sempre: a linha não muda de altura. */
    private fun alvoFatura(): View {
        val faturas = livro.faturas()
        val (legenda, fracao) = TextosLivre.lugar(faturas)
        return (alvo(Categorias.FATURA, legenda) as LinearLayout).apply {
            addView(BarraDaFatura(tela, fracao, 6), LinearLayout.LayoutParams(MATCH, p.dp(6)).apply { topMargin = p.dp(3); marginStart = p.dp(8); marginEnd = p.dp(8) })
            contentDescription = TextosLivre.lugarFalado(faturas)
        }
    }

    private fun pintarAlvo(v: View, nome: String, sobre: Boolean) {
        val fundo = VisualDaCategoria.de(nome)?.fundo
        v.background = p.tocavel(when {
            sobre -> p.moldura(Cores.PESSEGO, 12, Cores.TINTA, 2)
            fundo != null -> p.moldura(fundo, 12)
            else -> p.moldura(Color.WHITE, 12, Cores.EIXO)
        })
        v.scaleX = if (sobre) 1.06f else 1f
        v.scaleY = v.scaleX
    }

    // ---------- tocar ----------

    private fun tocarCard(c: CardDeGastos) {
        if (ocupado) return
        escolhido = if (escolhido in c.ids) null else c.primeiro.id
        reembolsoId = null
        paraNomear = null
        pintarCards()
        mostrarBotao()
        desenharBaixo(gradePara(focado()?.primeiro))
        dizer(dicaPadrao())
        if (escolhido != null) mostrarCategorias()
    }

    private fun tocarAlvo(nome: String) {
        if (ocupado) return
        val c = focado()
        val n = paraNomear
        when {
            n != null && nome == CRIAR -> criarPara(n)
            n != null -> darNome(n) { nome }
            nome == CANCELAR -> { reembolsoId = null; desenhar() }
            c != null -> soltarEm(c, nome)
            nome == ENTROU || nome == FOI_GASTO || nome == DEPOIS -> dizer("Toque primeiro no card.")
            nome == Categorias.FATURA -> tela.startActivity(if (livro.faturas().isEmpty()) TelaDigitarFatura.nova(tela) else Intent(tela, TelaFaturas::class.java))
            else -> aoAbrir(nome)
        }
    }

    private fun soltarEm(c: CardDeGastos, nome: String) {
        val g = c.primeiro
        when {
            nome == DEPOIS -> deixarParaDepois(c)
            reembolsoId == g.id -> guardarEscolha(c, Categorias.REEMBOLSO, nome)
            // A mesma empresa paga o salário e o 13º, e cada reembolso desconta de um gasto: num grupo, ele diz qual.
            c.quantos > 1 && (nome == Categorias.SALARIO || nome == Categorias.REEMBOLSO) -> { marcar(c); verUmPorUm(c, nome) }
            nome == Categorias.REEMBOLSO -> { reembolsoId = g.id; pedirDetalhe(c, Grade.REEMBOLSO, "Reembolso de quê? Escolha a categoria que ele desconta.") }
            nome == ENTROU -> { entrouId = g.id; pedirDetalhe(c, Grade.ENTRADA, "O que é este dinheiro?") }
            nome == FOI_GASTO -> { entrouId = null; pedirDetalhe(c, Grade.SAIDA, "Agora toque na categoria.") }
            nome == Categorias.FATURA -> pagarNaFatura(c)
            c.quantos > 1 && nome in Categorias.SISTEMA -> { marcar(c); confirmarQueSai(c, nome) }
            else -> guardarEscolha(c, nome, "")
        }
    }

    /** Só o que saiu da conta paga fatura. Com o card marcado, ele diz qual fatura, se há mais de uma, e o app abre a tela de digitar se não há nenhuma. */
    private fun pagarNaFatura(c: CardDeGastos) {
        if (!livro.podePagarFatura(c.ids)) {
            marcar(c)
            return dizer(if (c.primeiro.especie == Especie.COMPRA) "Compra no cartão não paga fatura. Escolha a categoria dela." else "Só o que saiu da conta paga fatura.")
        }
        marcar(c)
        PagarFatura(tela).perguntar(c.gastos) { codigo ->
            if (guardar({ it.pagarFatura(c.ids, codigo) }) { PagarFatura.frase(tela, c.gastos, codigo) } != null) focarPrimeiroCard()
        }
    }

    private fun marcar(c: CardDeGastos) {
        escolhido = c.primeiro.id
        pintarCards()
        mostrarBotao()
        desenharBaixo(gradePara(c.primeiro))
        dizer(dicaPadrao())
    }

    /** A escolha tem um segundo passo: o card continua marcado e só as opções de baixo mudam. */
    private fun pedirDetalhe(c: CardDeGastos, nova: Grade, frase: String) {
        escolhido = c.primeiro.id
        pintarCards()
        mostrarBotao()
        desenharBaixo(nova)
        dizer(frase)
    }

    private fun confirmarQueSai(c: CardDeGastos, nome: String) {
        val (titulo, explica) = TextosDosCards.confirmar(c, nome)
        AlertDialog.Builder(tela).setTitle(titulo).setMessage(explica)
            .setPositiveButton(when (nome) { Categorias.E_MEU -> "Marcar como É meu"; Categorias.DIVISAO -> "Foram devolução"; else -> "Ignorar" }) { _, _ -> guardarEscolha(c, nome, "") }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    /**
     * Os gastos do card, um por linha. O que ele separa aqui não leva os outros nem ensina o lugar. [entrada]: Salário ou Reembolso, que
     * ele já escolheu e falta dizer de qual.
     */
    private fun verUmPorUm(c: CardDeGastos, entrada: String? = null) {
        val cabeca = p.coluna().apply {
            setPadding(p.dp(24), p.dp(20), p.dp(24), p.dp(8))
            addView(p.titulo(if (entrada == null) c.primeiro.nome else if (entrada == Categorias.SALARIO) "Qual destes é o salário?" else "Qual destes é o reembolso?"))
            addView(p.rotulo(if (entrada == null) "Toque só nos que são diferentes. Os outros continuam juntos." else "Os outros continuam juntos no card.", 15f, Cores.TINTA_CLARA),
                LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = p.dp(4) })
        }
        AlertDialog.Builder(tela)
            .setCustomTitle(cabeca)
            .setItems(c.gastos.map { TextosGastos.reais(it.centavos) + " · " + Horas.nomeDoDia(it.ms, TelaGastos.agora()) }.toTypedArray()) { _, i ->
                val g = c.gastos[i]
                when (entrada) {
                    null -> separar.abrir(g)
                    Categorias.REEMBOLSO -> separar.escolherReembolso(g)
                    else -> guardarSeparado { it.escolher(g.id, entrada) }
                }
            }
            .setNegativeButton("Fechar", null)
            .show()
    }

    private fun deixarParaDepois(c: CardDeGastos) {
        val feito = Livro.tentar(tela) { it.deixarParaDepois(c.ids) }
        recomecarEscolha()
        desenhar(if (feito == null) Livro.SEM_GRAVAR else "Foi para o fim da fila. Continua sem categoria.")
        // O Desfazer aqui voltaria a escolha anterior, e não esta. Ele reaparece na próxima.
        desfazer.visibility = View.GONE
        aoMudar()
        focarPrimeiroCard()
    }

    private fun guardarEscolha(c: CardDeGastos, categoria: String, reembolsoDe: String) {
        val chave = LivroCategorias.chaveDe(c.primeiro)
        val conhecia = livro.lugares.any { it.chave == chave }
        // Quando o aviso não diz se entrou ou saiu, as opções em que ele tocou dizem.
        val disse = if (c.primeiro.id == entrouId) ResumoAviso.Sinal.ENTRADA else ResumoAviso.Sinal.SAIDA
        val nomear = if (categoria == Categorias.OUTROS) ParaNomear(c, conhecia) else null
        val feita = guardar({ it.escolherCard(c.ids, categoria, reembolsoDe, disse) }, nomear = nomear) {
            if (nomear != null) return@guardar nomear.frase
            val novo = Livro.ler(tela)
            // Quem passou a perguntar sempre também está nos lugares, mas não entra sozinho.
            TextosDosCards.depois(c, categoria, reembolsoDe, aprendeu = !conhecia && novo.lugares.any { it.chave == chave && !it.sempre }, novo::nomeDa)
        }
        if (feita != null) { focarPrimeiroCard(); if (nomear != null) mostrarNomes() else perguntarDasOutras(feita) }
    }

    /** Com 20 dele, ele sabe antes de digitar um nome que não seria aceito. */
    private fun criarPara(n: ParaNomear) {
        if (livro.proprias.size >= Proprias.MAXIMO) return dizer(CriarCategoria.explicar(ProblemaDoNome.CHEIO))
        CriarCategoria(tela).abrir(n.card.ids) { nome, tambem -> darNome(n, tambem) { it.criarPropria(nome, TelaGastos.agora()) } }
    }

    /** O que estava em Outros vai para a dele, com os [tambem] que ele marcou. Outros e o nome são um passo só no Desfazer. [codigo] pode criar a categoria na hora. */
    private fun darNome(n: ParaNomear, tambem: List<String> = emptyList(), codigo: (LivroCategorias) -> String?) {
        val outros = feitas.last()
        var dela = ""
        val feita = guardar({ l ->
            val havia = l.proprias.map { it.codigo }
            // Criada agora, e o gasto não entrou: ela sai, para não ficar uma vazia que ele não pediu.
            codigo(l)?.let { c -> dela = c; l.darNome(outros, n.card.ids, c, tambem) ?: null.also { if (c !in havia) l.tirarPropria(c, Categorias.OUTROS) } }
        }, juntar = true) {
            val novo = Livro.ler(tela)
            val chave = LivroCategorias.chaveDe(n.card.primeiro)
            TextosDosCards.depois(n.card, dela, "", aprendeu = !n.conhecia && novo.lugares.any { it.chave == chave && !it.sempre }, novo::nomeDa) +
                when (tambem.size) { 0 -> ""; 1 -> " E mais 1 que estava em Outros."; else -> " E mais ${tambem.size} que estavam em Outros." }
        }
        if (feita != null) focarPrimeiroCard()
    }

    /** Foi devolução: outros Pix para o mesmo nome também podem ter sido. Os que ele passar são um passo a mais no Desfazer. */
    private fun perguntarDasOutras(feita: Mudanca) = OutrasDevolucoes(tela).perguntar(feita, aoFechar = {
        // O que a janela já mostrou fica no caderno: sem isto, a tela se veria desatualizada e apagaria a frase que conta o que mudou.
        if (desatualizado()) { desenhar(dica.text.toString()); focarPrimeiroCard() }
    }) { ids -> guardar({ it.passarParaDivisao(ids) }, frase = TextosDosCards::passaram) }

    /** Um gasto saiu do card. A frase diz para onde ele foi, com o Desfazer do lado; os outros continuam juntos no card. */
    private fun guardarSeparado(acao: (LivroCategorias) -> Mudanca?) {
        guardar(acao) { m -> m.gastoQueFoi.let { TextosDosCards.depois(CardDeGastos.de(it), it.categoria, it.reembolsoDe, aprendeu = false, Livro.ler(tela)::nomeDa) } + " Os outros continuam juntos." }?.let { perguntarDasOutras(it) }
    }

    /**
     * Muda o caderno, guarda o passo para o Desfazer e redesenha. Devolve o que mudou; a ação devolve null quando o gasto já não aceita a mudança.
     * [juntar]: a mudança já traz a anterior dentro dela, e fica no lugar dela. [nomear]: o que passa a esperar um nome, se deu certo.
     */
    private fun guardar(acao: (LivroCategorias) -> Mudanca?, juntar: Boolean = false, nomear: ParaNomear? = null, frase: (Mudanca) -> String): Mudanca? {
        val feito = Livro.tentar(tela) { listOfNotNull(acao(it)) }
        val m = feito?.firstOrNull()
        if (m != null) {
            if (juntar) feitas.removeLast()
            feitas.addLast(m)
            if (feitas.size > PASSOS_PARA_DESFAZER) feitas.removeFirst()
        }
        recomecarEscolha()
        if (m != null) paraNomear = nomear
        desenhar(if (feito == null) Livro.SEM_GRAVAR else if (m == null) "Este gasto mudou. Confira de novo." else frase(m))
        // Ele fica na mesma tela para olhar os números: cada escolha vai na hora, sem esperar a tela fechar. O Desfazer manda de novo.
        if (m != null) Envio.pedirSeFalta(tela)
        aoMudar()
        return m
    }

    private fun recomecarEscolha() {
        escolhido = null
        paraNomear = null
        entrouId = null
        reembolsoId = null
        grade = Grade.SAIDA
    }

    private fun voltarAtras() {
        if (ocupado) return
        val m = feitas.lastOrNull() ?: return
        val voltou = Livro.tentar(tela) { it.desfazer(m) }
        if (voltou != null) feitas.removeLast()
        recomecarEscolha()
        desenhar(when (voltou) {
            true -> "Desfeito."
            false -> "Não desfiz: este gasto já foi corrigido depois."
            null -> Livro.SEM_GRAVAR
        })
        if (voltou == true) Envio.pedirSeFalta(tela)
        aoMudar()
        if (voltou == true) porNaVista()
    }

    // ---------- arrastar ----------

    /**
     * Segurar levanta o card; antes disso, o dedo que anda rola a tela, como em qualquer lugar dela. Com leitor de tela só o toque
     * vale: segurar e arrastar é um gesto do próprio leitor.
     */
    @SuppressLint("ClickableViewAccessibility")
    private fun ligarArraste(v: View, c: CardDeGastos) {
        // Onde está o dedo deste card, para ele sair de baixo dele quando o toque longo termina.
        var dedoX = 0f
        var dedoY = 0f
        var dedoNaTela = false
        v.setOnLongClickListener {
            if (ocupado) return@setOnLongClickListener true
            // Um toque longo de teclado ou de acessibilidade não tem dedo para soltar o card depois.
            if (!dedoNaTela || leitorDeTela()) return@setOnLongClickListener false
            levantar(Arraste(c, v, dedoX, dedoY, rolagem.scrollY))
            true
        }
        v.isLongClickable = !leitorDeTela()
        v.setOnTouchListener { _, e ->
            val a = arrastando
            if (a == null || a.vista !== v) {
                dedoX = e.rawX
                dedoY = e.rawY
                dedoNaTela = e.actionMasked != MotionEvent.ACTION_UP && e.actionMasked != MotionEvent.ACTION_CANCEL
                return@setOnTouchListener false
            }
            if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) dedoNaTela = false
            when (e.actionMasked) {
                MotionEvent.ACTION_MOVE -> mover(a, e.rawX, e.rawY)
                MotionEvent.ACTION_UP -> if (a.andou) soltar(a, alvoEm(e.rawX, e.rawY)?.second) else pousar(a)
                // Um segundo dedo não solta nada; se foi o primeiro que saiu, o card volta.
                MotionEvent.ACTION_POINTER_UP -> if (e.actionIndex == 0) soltar(a, null)
                MotionEvent.ACTION_CANCEL -> soltar(a, null)
            }
            true
        }
    }

    private fun levantar(a: Arraste) {
        arrastando = a
        // Daqui até soltar, o dedo leva o card e a tela não rola com ele.
        rolagem.requestDisallowInterceptTouchEvent(true)
        if (reembolsoId != a.card.primeiro.id) reembolsoId = null
        paraNomear = null
        escolhido = a.card.primeiro.id
        mostrarBotao()
        vistasCards.forEach { (_, v) -> pintarCard(v, false) }
        desenharBaixo(gradePara(a.card.primeiro))
        dizer(fraseSolte(a.card))
        // A frase no título não muda a altura da tela com o card no ar.
        titulo.maxHeight = titulo.height
        titulo.minHeight = titulo.height
        titulo.maxLines = 1
        // Por cima das categorias e do que vem depois do bloco.
        vista.translationZ = p.dp(24).toFloat()
        cards.translationZ = p.dp(24).toFloat()
        (a.vista.parent as View).translationZ = p.dp(8).toFloat()
        a.vista.apply {
            isPressed = false
            translationZ = p.dp(12).toFloat()
            scaleX = .8f
            scaleY = .8f
            rotation = -2f
            alpha = .95f
        }
        seguirDedo(a)
    }

    private fun mover(a: Arraste, x: Float, y: Float) {
        a.agoraX = x
        a.agoraY = y
        if (!a.andou && hypot(x - a.x, y - a.y) >= ViewConfiguration.get(tela).scaledTouchSlop) a.andou = true
        seguirDedo(a)
        if (passoDaBorda(a, 1) != 0 && ultimoQuadro == 0L) {
            ultimoQuadro = SystemClock.uptimeMillis()
            rolagem.postOnAnimation(rolarNaBorda)
        }
    }

    private fun seguirDedo(a: Arraste) {
        a.vista.translationX = a.agoraX - a.x
        a.vista.translationY = a.agoraY - a.y - p.dp(SOBE_DP) + (rolagem.scrollY - a.rolado)
        if (!a.andou) return
        val sob = alvoEm(a.agoraX, a.agoraY)
        alvos.forEach { (v, nome) -> pintarAlvo(v, nome, v === sob?.first) }
        val frase = sob?.let { (_, nome) -> when { nome == DEPOIS -> "Solte para deixar para depois."; a.card.quantos > 1 -> "Solte para pôr ${TextosDosCards.quantos(a.card)} em ${livro.nomeDa(nome)}."; else -> "Solte para pôr em ${livro.nomeDa(nome)}." } } ?: fraseSolte(a.card)
        dizer(frase)
        // O card na mão tapa a frase de baixo: a mesma vai no título, acima dos cards. Se não cabe numa linha (letra grande), só a categoria.
        val emCima = if (titulo.paint.measureText(frase) <= titulo.width) frase else sob?.let { livro.nomeDa(it.second) }.orEmpty()
        if (titulo.text.toString() != emCima) titulo.text = emCima
    }

    /** Num celular pequeno ou com letra grande, card e categoria não cabem juntos: perto da borda, a tela anda com o card na mão. */
    private var ultimoQuadro = 0L
    private val rolarNaBorda = object : Runnable {
        override fun run() {
            val agora = SystemClock.uptimeMillis()
            // Pelo tempo, e não por quadro: a mesma velocidade numa tela de 60 e numa de 120 quadros por segundo.
            val passou = (agora - ultimoQuadro).coerceIn(1L, 48L).toInt()
            ultimoQuadro = 0
            val a = arrastando ?: return
            val passo = passoDaBorda(a, passou)
            if (passo == 0) return
            rolagem.scrollBy(0, passo)
            seguirDedo(a)
            ultimoQuadro = agora
            rolagem.postOnAnimation(this)
        }
    }

    /** Quanto rolar em [ms] milésimos de segundo: 0 longe da borda, ou quando o bloco já aparece até o fim daquele lado (as categorias não fogem do dedo). */
    private fun passoDaBorda(a: Arraste, ms: Int): Int {
        val canto = IntArray(2).also { rolagem.getLocationOnScreen(it) }
        val cima = canto[1] + rolagem.paddingTop + p.dp(BORDA_DP)
        val embaixo = canto[1] + rolagem.height - rolagem.paddingBottom - p.dp(BORDA_DP)
        val (topo, passa) = medidas()
        val passo = maxOf(p.dp(DP_POR_SEGUNDO * ms) / 1000, 1)
        return when {
            a.agoraY > embaixo && passa > 0 -> minOf(passo, passa)
            a.agoraY < cima && rolagem.scrollY > topo -> -minOf(passo, rolagem.scrollY - topo)
            else -> 0
        }
    }

    private fun fraseSolte(c: CardDeGastos) = if (c.primeiro.pedeEntrada) "Solte em cima do que é este dinheiro." else "Solte em cima da categoria."

    private fun soltar(a: Arraste, nome: String?) {
        baixar(a)
        if (nome == null || nome == CANCELAR) {
            recomecarEscolha()
            desenhar("Voltou para o lugar. Solte em cima de uma categoria.")
        } else {
            soltarEm(a.card, nome)
        }
        aoMudar()
    }

    /** Segurou e soltou sem sair do lugar: vale como um toque que marca o card. */
    private fun pousar(a: Arraste) {
        baixar(a)
        pintarCards()
        dizer(dicaPadrao())
        mostrarCategorias()
        aoMudar()
    }

    private fun baixar(a: Arraste) {
        arrastando = null
        contar(esperam.size)
        rolagem.removeCallbacks(rolarNaBorda)
        ultimoQuadro = 0
        vista.translationZ = 0f
        cards.translationZ = 0f
        (a.vista.parent as? View)?.translationZ = 0f
        a.vista.apply { translationX = 0f; translationY = 0f; translationZ = 0f; scaleX = 1f; scaleY = 1f; rotation = 0f; alpha = 1f }
        alvos.forEach { (v, nome) -> pintarAlvo(v, nome, false) }
    }

    private fun alvoEm(x: Float, y: Float): Pair<View, String>? {
        val canto = IntArray(2)
        return alvos.firstOrNull { (v, _) ->
            v.getLocationOnScreen(canto)
            x >= canto[0] && x < canto[0] + v.width && y >= canto[1] && y < canto[1] + v.height
        }
    }

    // ---------- miudezas ----------

    private fun focado(): CardDeGastos? = escolhido?.let { id -> esperam.firstOrNull { id in it.ids } }

    private fun gradePara(g: Gasto?): Grade = when {
        g != null && g.id == reembolsoId -> Grade.REEMBOLSO
        g != null && (g.pedeEntrada || g.id == entrouId) -> Grade.ENTRADA
        else -> Grade.SAIDA
    }

    private fun dicaPadrao(): String = when {
        paraNomear != null -> paraNomear!!.frase
        esperam.isEmpty() -> "Não sobrou nada sem categoria."
        focado() != null -> focado()!!.let { TextosDosCards.antes(it, livro.aprendeNo(it)) }
        leitorDeTela() -> "Toque num card e depois na categoria."
        grade == Grade.ENTRADA -> "Segure um card e arraste até o que ele é, ou toque nele e depois na opção."
        else -> "Segure um card e arraste até a categoria, ou toque nele e depois nela."
    }

    private fun dizer(t: String) {
        if (dica.text.toString() == t) return
        if (cards.visibility == View.VISIBLE && !visitaNova && dica.height > 0) {
            alturaDaDica = maxOf(alturaDaDica, dica.height)
            dica.minHeight = alturaDaDica
        }
        dica.text = t
    }

    private fun leitorDeTela() = (tela.getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager).isTouchExplorationEnabled

    /** Com leitor de tela, o card tocado some: o foco vai para o próximo em vez de voltar ao começo da tela. */
    private fun focarPrimeiroCard() {
        if (leitorDeTela()) vista.post {
            (vistasCards.values.firstOrNull() ?: titulo).sendAccessibilityEvent(AccessibilityEvent.TYPE_VIEW_FOCUSED)
        }
    }

    companion object {
        private const val LEGENDA = "legenda"
        private const val CARDS_NA_TELA = 4
        /** O card na mão fica acima do dedo o bastante para não tapar o nome da categoria. */
        private const val SOBE_DP = 74
        private const val BORDA_DP = 56
        private const val DP_POR_SEGUNDO = 420
        private const val PASSOS_PARA_DESFAZER = 30
        const val ENTROU = "Entrou dinheiro"
        const val FOI_GASTO = "Foi gasto"
        const val CANCELAR = "Cancelar"
        const val DEPOIS = "Depois"
        const val CRIAR = "Criar"
        private const val CABE_NUMA_LINHA = 12
        private val comoBotao = Pecas.comoBotao()
    }
}
