package app.itauavisos

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.os.SystemClock
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.widget.LinearLayout
import android.widget.ScrollView
import app.itauavisos.Pecas.Companion.MATCH
import app.itauavisos.Pecas.Companion.WRAP
import app.itauavisos.core.Categorias
import app.itauavisos.core.Gasto
import app.itauavisos.core.Horas
import app.itauavisos.core.LivroCategorias
import app.itauavisos.core.Mudanca
import app.itauavisos.core.ResumoAviso
import app.itauavisos.core.TextosGastos
import kotlin.math.hypot

/**
 * O bloco "para organizar" da tela Gastos: os gastos que esperam categoria viram cards e as categorias ficam logo abaixo. Dá para
 * segurar o card e arrastar até a categoria, ou tocar no card e depois nela (decisão do Isaac, 22/12/2026). Tudo que o arrastar faz
 * também se faz tocando, então serve com leitor de tela e letra grande. Só aparece enquanto há o que organizar ou desfazer.
 *
 * O bloco vive dentro de uma tela que rola: por isso o arrastar começa com um toque longo, como na tela inicial do Android.
 * [aoAbrir] mostra o que já entrou numa categoria; [aoMudar] avisa que o caderno mudou ou que o card pousou.
 */
internal class BlocoOrganizar(
    private val tela: Activity,
    private val rolagem: ScrollView,
    private val aoAbrir: (String) -> Unit,
    private val aoMudar: () -> Unit,
) {
    /** O que os botões de baixo mostram. Depende do card que está na mão: dinheiro que entrou pede outras opções. */
    private enum class Grade { SAIDA, ENTRADA, REEMBOLSO }

    private val p = Pecas(tela)
    val vista: LinearLayout = p.coluna()
    private val titulo = p.titulo("")
    private val desfazer = p.botao("Desfazer", Color.WHITE) { voltarAtras() }
    private val cards = p.coluna()
    private val dica = p.rotulo("", 13f, Cores.TINTA_CLARA)
    private val frase = p.linha()
    private val baixo = p.coluna()

    private var livro = LivroCategorias()
    var escolhido: String? = null
        private set
    /** Aviso sem sinal conhecido que o Isaac disse que é dinheiro que entrou. */
    private var entrouId: String? = null
    /** O card que espera o segundo passo do Reembolso. As opções "de quê?" valem só para ele. */
    private var reembolsoId: String? = null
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
    private class Arraste(val gasto: Gasto, val vista: View, val x: Float, val y: Float, val rolado: Int) {
        var andou = false
        var agoraX = x
        var agoraY = y
    }

    /** Um card está no ar: a tela não pode redesenhar nada até ele pousar. */
    val ocupado: Boolean get() = arrastando != null

    init { montar() }

    // ---------- o que a tela pede ----------

    /** Marca o card de [id] (o toque em "Outra" na notificação) e esquece qualquer escolha pela metade. */
    fun escolher(id: String?) {
        recomecarEscolha()
        escolhido = id
    }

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

    /** O começo do bloco na rolagem e quanto do fim dele passa da parte de baixo da tela (negativo: sobra espaço). */
    private fun medidas(): Pair<Int, Int> {
        val janela = rolagem.height - rolagem.paddingTop - rolagem.paddingBottom
        return maxOf(vista.top - p.dp(8), 0) to vista.bottom + p.dp(8) - (rolagem.scrollY + janela)
    }

    private fun depoisDeMedir(acao: () -> Unit) { vista.post { if (vista.visibility == View.VISIBLE) acao() } }

    // ---------- desenho ----------

    private fun montar() {
        desfazer.background = p.tocavel(p.moldura(Color.WHITE, 12, Cores.EIXO))
        // O Desfazer fica ao lado da frase que conta o que mudou, perto do polegar. Com letra grande, embaixo dela.
        val letraGrande = tela.resources.configuration.fontScale > 1.2f
        frase.apply {
            orientation = if (letraGrande) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            gravity = if (letraGrande) Gravity.START else Gravity.CENTER_VERTICAL
            minimumHeight = p.dp(Pecas.TOQUE_DP)
            addView(dica, if (letraGrande) LinearLayout.LayoutParams(MATCH, WRAP) else LinearLayout.LayoutParams(0, WRAP, 1f))
            addView(desfazer, LinearLayout.LayoutParams(WRAP, WRAP).apply { if (letraGrande) topMargin = p.dp(4) else marginStart = p.dp(8) })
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
        val esperam = livro.pendentes
        if (esperam.none { it.id == escolhido }) escolhido = null
        vista.visibility = if (esperam.isEmpty() && feitas.isEmpty() && mensagem == null) View.GONE else View.VISIBLE
        contar(esperam.size)
        desfazer.isEnabled = feitas.isNotEmpty()
        desfazer.visibility = if (feitas.isEmpty()) View.GONE else View.VISIBLE
        val temCards = esperam.isNotEmpty()
        cards.visibility = if (temCards) View.VISIBLE else View.GONE
        baixo.visibility = cards.visibility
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
        val naTela = (esperam.filter { it.id == escolhido } + esperam.filter { it.id != escolhido }).take(CARDS_NA_TELA).sortedByDescending { it.ms }
        naTela.chunked(2).forEach { par ->
            val l = p.linha().apply { clipChildren = false }
            par.forEachIndexed { i, g -> l.addView(card(g), LinearLayout.LayoutParams(0, MATCH, 1f).apply { if (i > 0) marginStart = p.dp(8) }) }
            if (par.size == 1) l.addView(View(tela), LinearLayout.LayoutParams(0, MATCH, 1f).apply { marginStart = p.dp(8) })
            cards.addView(l, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = p.dp(8) })
        }
        if (esperam.size > naTela.size) cards.addView(p.rotulo("E mais ${esperam.size - naTela.size} depois destes.", 13f, Cores.TINTA_CLARA))
        if (temCards) desenharBaixo(gradePara(focado() ?: naTela.first().takeIf { naTela.all { g -> g.pedeEntrada } })) else alturaDasOpcoes = 0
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

    private fun card(g: Gasto): View {
        // O extrato só traz o dia, sem a hora.
        val quando = if (g.importadoMs > 0) Horas.nomeDoDia(g.ms, TelaGastos.agora()) else Horas.quando(g.ms, TelaGastos.agora())
        // Se o Pix foi ou veio, o "+" do valor já diz; assim a linha cabe no card.
        val noCard = when { g.tipo.isEmpty() -> ""; g.tipo.startsWith("Pix") -> "Pix · "; else -> g.tipo.replaceFirstChar { it.uppercase() } + " · " }
        val v = p.coluna().apply {
            minimumHeight = p.dp(96)
            setPadding(p.dp(12), p.dp(8), p.dp(12), p.dp(8))
            elevation = p.dp(1).toFloat()
            isFocusable = true
            addView(p.rotulo((if (g.pedeEntrada) "+ " else "") + TextosGastos.reais(g.centavos), 20f, forte = true).apply { maxLines = 1; p.encolher(this, 8, 20) },
                LinearLayout.LayoutParams(MATCH, p.sp(28f)))
            addView(p.rotulo(g.nome, 15f).apply { if (resources.configuration.fontScale <= 1.2f) maxLines = 3; ellipsize = TextUtils.TruncateAt.END }, LinearLayout.LayoutParams(MATCH, WRAP, 1f))
            addView(p.rotulo(noCard + quando, 13f, Cores.TINTA_CLARA))
            for (i in 0 until childCount) getChildAt(i).importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            contentDescription = (if (g.pedeEntrada) "Entrou " else "") + TextosGastos.reais(g.centavos) + ", " + listOf(g.nome, g.tipo, quando).filter { it.isNotEmpty() }.joinToString(", ")
            accessibilityDelegate = comoBotao
            setOnClickListener { tocarCard(g) }
        }
        p.comFoco(v)
        ligarArraste(v, g)
        vistasCards[g.id] = v
        pintarCard(v, g.id == escolhido)
        return v
    }

    private fun pintarCard(v: View, marcado: Boolean) {
        v.isSelected = marcado
        v.background = p.tocavel(p.moldura(if (marcado) Cores.PESSEGO else Color.WHITE, 12, if (marcado) Cores.TINTA else Cores.LINHA, if (marcado) 2 else 1))
    }

    private fun desenharBaixo(nova: Grade) {
        grade = nova
        // Trocar de opções não muda a altura: o resto da tela não pula enquanto um card está na mão.
        if (!visitaNova) alturaDasOpcoes = maxOf(alturaDasOpcoes, baixo.height)
        baixo.minimumHeight = alturaDasOpcoes
        baixo.removeAllViews()
        alvos.clear()
        val g = focado()
        when (nova) {
            Grade.SAIDA -> {
                emLinhas(Categorias.SAIDA.map { alvo(it) })
                val semSinal = (g?.let { listOf(it) } ?: livro.pendentes.take(CARDS_NA_TELA)).any { it.sinal == ResumoAviso.Sinal.NENHUM }
                emLinhas(listOfNotNull(
                    alvo(Categorias.E_MEU, "entre contas minhas"), alvo(Categorias.IGNORAR, "não conta"),
                    if (semSinal) alvo(ENTROU, "salário e outros") else null,
                ))
            }
            Grade.ENTRADA -> {
                emLinhas(listOf(alvo(Categorias.SALARIO, "abre o mês"), alvo(Categorias.OUTRAS_ENTRADAS, "vale, venda, 13º"), alvo(Categorias.REEMBOLSO, "desconta de um gasto")))
                emLinhas(listOfNotNull(
                    alvo(Categorias.E_MEU, "entre contas minhas"), alvo(Categorias.IGNORAR, "não conta"),
                    if (g != null && !g.pedeEntrada) alvo(FOI_GASTO, "voltar") else null,
                ))
            }
            Grade.REEMBOLSO -> {
                emLinhas(Categorias.SAIDA.map { alvo(it) })
                emLinhas(listOf(alvo(CANCELAR)))
            }
        }
    }

    /** Três por linha; com letra muito grande, duas, para o nome caber inteiro. */
    private fun emLinhas(itens: List<View>) = itens.chunked(if (tela.resources.configuration.fontScale > 1.5f) 2 else 3).forEach { tres ->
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
        addView(p.rotulo(Categorias.rotulo(nome), 14f, forte = true).apply { gravity = Gravity.CENTER; maxLines = 1; p.encolher(this, 9, 14) }, LinearLayout.LayoutParams(MATCH, p.sp(20f)))
        if (legenda.isNotEmpty()) addView(p.rotulo(legenda, 13f, Cores.TINTA_CLARA).apply { gravity = Gravity.CENTER; maxLines = 2 })
        for (i in 0 until childCount) getChildAt(i).importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        contentDescription = Categorias.rotulo(nome) + (if (legenda.isEmpty()) "" else ", $legenda")
        accessibilityDelegate = comoBotao
        setOnClickListener { tocarAlvo(nome) }
        p.comFoco(this)
        pintarAlvo(this, nome, false)
        alvos.add(this to nome)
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

    private fun tocarCard(g: Gasto) {
        if (ocupado) return
        escolhido = if (escolhido == g.id) null else g.id
        reembolsoId = null
        vistasCards.forEach { (id, v) -> pintarCard(v, id == escolhido) }
        desenharBaixo(gradePara(focado()))
        dizer(dicaPadrao())
        if (escolhido != null) mostrarCategorias()
    }

    private fun tocarAlvo(nome: String) {
        if (ocupado) return
        val g = focado()
        when {
            nome == CANCELAR -> { reembolsoId = null; desenhar() }
            g != null -> soltarEm(g, nome)
            nome == ENTROU || nome == FOI_GASTO -> dizer("Toque primeiro no card.")
            else -> aoAbrir(nome)
        }
    }

    private fun soltarEm(g: Gasto, nome: String) {
        when {
            reembolsoId == g.id -> guardarEscolha(g, Categorias.REEMBOLSO, nome)
            nome == Categorias.REEMBOLSO -> { reembolsoId = g.id; pedirDetalhe(g, Grade.REEMBOLSO, "Reembolso de quê? Escolha a categoria que ele desconta.") }
            nome == ENTROU -> { entrouId = g.id; pedirDetalhe(g, Grade.ENTRADA, "O que é este dinheiro?") }
            nome == FOI_GASTO -> { entrouId = null; pedirDetalhe(g, Grade.SAIDA, "Agora toque na categoria.") }
            else -> guardarEscolha(g, nome, "")
        }
    }

    /** A escolha tem um segundo passo: o card continua marcado e só as opções de baixo mudam. */
    private fun pedirDetalhe(g: Gasto, nova: Grade, frase: String) {
        escolhido = g.id
        vistasCards.forEach { (id, v) -> pintarCard(v, id == g.id) }
        desenharBaixo(nova)
        dizer(frase)
    }

    private fun guardarEscolha(g: Gasto, categoria: String, reembolsoDe: String) {
        val conhecia = livro.lugares.any { it.chave == LivroCategorias.chaveDe(g) }
        // Quando o aviso não diz se entrou ou saiu, as opções em que ele tocou dizem.
        val disse = if (g.id == entrouId) ResumoAviso.Sinal.ENTRADA else ResumoAviso.Sinal.SAIDA
        val guardou = guardar({ it.escolher(g.id, categoria, reembolsoDe, disse) }) { m ->
            val aprendeu = !conhecia && Livro.ler(tela).lugares.any { it.chave == LivroCategorias.chaveDe(g) }
            buildString {
                append(TextosGastos.reais(g.centavos)).append(" foi para ").append(Categorias.rotulo(categoria))
                if (reembolsoDe.isNotEmpty()) append(" de ").append(reembolsoDe)
                append('.')
                when (m.juntos) { 0 -> Unit; 1 -> append(" Mais 1 do mesmo lugar foi junto."); else -> append(" Mais ${m.juntos} do mesmo lugar foram junto.") }
                if (aprendeu) append(" Da próxima vez, este lugar entra sozinho.")
            }
        }
        if (guardou) focarPrimeiroCard()
    }

    /** Muda o caderno, guarda o passo para o Desfazer e redesenha. A ação devolve null quando o gasto já não aceita a mudança. */
    private fun guardar(acao: (LivroCategorias) -> Mudanca?, frase: (Mudanca) -> String): Boolean {
        val feito = Livro.tentar(tela) { listOfNotNull(acao(it)) }
        val m = feito?.firstOrNull()
        if (m != null) {
            feitas.addLast(m)
            if (feitas.size > PASSOS_PARA_DESFAZER) feitas.removeFirst()
        }
        recomecarEscolha()
        desenhar(if (feito == null) Livro.SEM_GRAVAR else if (m == null) "Este gasto mudou. Confira de novo." else frase(m))
        // Ele fica na mesma tela para olhar os números: cada escolha vai na hora, sem esperar a tela fechar. O Desfazer manda de novo.
        if (m != null) Envio.pedirSeFalta(tela)
        aoMudar()
        return m != null
    }

    private fun recomecarEscolha() {
        escolhido = null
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
    private fun ligarArraste(v: View, g: Gasto) {
        // Onde está o dedo deste card, para ele sair de baixo dele quando o toque longo termina.
        var dedoX = 0f
        var dedoY = 0f
        var dedoNaTela = false
        v.setOnLongClickListener {
            if (ocupado) return@setOnLongClickListener true
            // Um toque longo de teclado ou de acessibilidade não tem dedo para soltar o card depois.
            if (!dedoNaTela || leitorDeTela()) return@setOnLongClickListener false
            levantar(Arraste(g, v, dedoX, dedoY, rolagem.scrollY))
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
        if (reembolsoId != a.gasto.id) reembolsoId = null
        escolhido = a.gasto.id
        vistasCards.forEach { (_, v) -> pintarCard(v, false) }
        desenharBaixo(gradePara(a.gasto))
        dizer(fraseSolte(a.gasto))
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
        val frase = sob?.let { "Solte para pôr em ${Categorias.rotulo(it.second)}." } ?: fraseSolte(a.gasto)
        dizer(frase)
        // O card na mão tapa a frase de baixo: a mesma vai no título, acima dos cards. Se não cabe numa linha (letra grande), só a categoria.
        val emCima = if (titulo.paint.measureText(frase) <= titulo.width) frase else sob?.let { Categorias.rotulo(it.second) }.orEmpty()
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

    private fun fraseSolte(g: Gasto) = if (g.pedeEntrada) "Solte em cima do que é este dinheiro." else "Solte em cima da categoria."

    private fun soltar(a: Arraste, nome: String?) {
        baixar(a)
        if (nome == null || nome == CANCELAR) {
            recomecarEscolha()
            desenhar("Voltou para o lugar. Solte em cima de uma categoria.")
        } else {
            soltarEm(a.gasto, nome)
        }
        aoMudar()
    }

    /** Segurou e soltou sem sair do lugar: vale como um toque que marca o card. */
    private fun pousar(a: Arraste) {
        baixar(a)
        vistasCards.forEach { (id, v) -> pintarCard(v, id == escolhido) }
        dizer(dicaPadrao())
        mostrarCategorias()
        aoMudar()
    }

    private fun baixar(a: Arraste) {
        arrastando = null
        contar(livro.pendentes.size)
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

    private fun focado(): Gasto? = escolhido?.let { livro.gasto(it) }

    private fun gradePara(g: Gasto?): Grade = when {
        g != null && g.id == reembolsoId -> Grade.REEMBOLSO
        g != null && (g.pedeEntrada || g.id == entrouId) -> Grade.ENTRADA
        else -> Grade.SAIDA
    }

    private fun dicaPadrao(): String = when {
        livro.pendentes.isEmpty() -> "Não sobrou nada sem categoria."
        focado()?.pedeEntrada == true -> "Agora toque no que é este dinheiro."
        focado() != null -> "Agora toque na categoria."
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
        private const val CARDS_NA_TELA = 4
        /** O card na mão fica acima do dedo o bastante para não tapar o nome da categoria. */
        private const val SOBE_DP = 74
        private const val BORDA_DP = 56
        private const val DP_POR_SEGUNDO = 420
        private const val PASSOS_PARA_DESFAZER = 30
        const val ENTROU = "Entrou dinheiro"
        const val FOI_GASTO = "Foi gasto"
        const val CANCELAR = "Cancelar"
        private val comoBotao = Pecas.comoBotao()
    }
}
