package app.itauavisos

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import app.itauavisos.core.Categorias
import app.itauavisos.core.Gasto
import app.itauavisos.core.Horas
import app.itauavisos.core.LivroCategorias
import app.itauavisos.core.Mudanca
import app.itauavisos.core.ResumoAviso
import app.itauavisos.core.TextosGastos
import kotlin.math.hypot

/**
 * Organizar gastos: os que esperam categoria viram cards em cima, e as categorias ficam embaixo, ao alcance do polegar. Dá para
 * arrastar o card até a categoria ou tocar no card e depois nela, na mesma tela (decisão do Isaac, 22/12/2026, depois de testar
 * a página "Arrastar gastos"). Tudo que o arrastar faz também se faz tocando, então serve com leitor de tela e letra grande.
 */
class TelaCards : Activity() {
    /** O que os botões de baixo mostram. Depende do card que está na mão: dinheiro que entrou pede outras opções. */
    private enum class Grade { SAIDA, ENTRADA, REEMBOLSO, ABERTA }

    private lateinit var rolagem: ScrollView
    private lateinit var titulo: TextView
    private lateinit var desfazer: Button
    private lateinit var cards: LinearLayout
    private lateinit var dica: TextView
    private lateinit var baixo: LinearLayout

    private var livro = LivroCategorias()
    private var escolhido: String? = null
    /** Aviso sem sinal conhecido que o Isaac disse que é dinheiro que entrou. */
    private var entrouId: String? = null
    /** O card que espera o segundo passo do Reembolso. As opções "de quê?" valem só para ele. */
    private var reembolsoId: String? = null
    private var alturaDasOpcoes = 0
    private var mostrandoAberta = false
    private var grade = Grade.SAIDA
    private var aberta = ""
    private val feitas = ArrayDeque<Mudanca>()
    private val vistasCards = LinkedHashMap<String, View>()
    private val alvos = ArrayList<Pair<View, String>>()
    private var arrastando: Arraste? = null

    private class Arraste(val gasto: Gasto, val vista: View, val dedo: Int, val x: Float, val y: Float) { var andou = false }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        montar()
        escolhido = savedInstanceState?.getString(ESCOLHIDO) ?: intent.getStringExtra(Perguntas.ID_GASTO)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        escolhido = intent.getStringExtra(Perguntas.ID_GASTO)
        reembolsoId = null
        grade = Grade.SAIDA
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(ESCOLHIDO, escolhido)
    }

    override fun onResume() {
        super.onResume()
        Livro.acompanharNaTela(this)
        desenhar()
    }

    /** A gaveta de notificações passou por cima e voltou: um gasto pode ter sido respondido lá. */
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && arrastando == null && Livro.ler(this).paraTexto() != livro.paraTexto()) desenhar()
    }

    override fun onPause() {
        super.onPause()
        arrastando?.let { cancelar(it) }
        Perguntas.arrumar(this)
        Envio.pedirSeFalta(this)
    }

    // ---------- desenho ----------

    private fun montar() {
        val topo = linha().apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(8))
        }
        titulo = rotulo("", 20f, Color.WHITE, forte = true).also { if (android.os.Build.VERSION.SDK_INT >= 28) it.isAccessibilityHeading = true }
        desfazer = Button(this).apply {
            text = "Desfazer"
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = moldura(Color.TRANSPARENT, 12, Color.WHITE)
            minHeight = dp(48)
            setOnClickListener { voltarAtras() }
        }
        topo.addView(titulo, LinearLayout.LayoutParams(0, WRAP, 1f))
        topo.addView(desfazer, LinearLayout.LayoutParams(WRAP, WRAP))

        cards = coluna().apply {
            setPadding(dp(16), dp(4), dp(16), dp(12))
            minimumHeight = dp(236)
            clipChildren = false
            clipToPadding = false
        }
        dica = rotulo("", 14f, CoresGastos.CINZA_TEXTO).apply {
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            // Sempre o espaço de duas linhas: trocar a frase não mexe no resto da tela.
            minLines = 2
            gravity = Gravity.BOTTOM
        }
        baixo = coluna()
        val folha = coluna().apply {
            background = moldura(Color.WHITE, 0)
            setPadding(dp(16), dp(12), dp(16), dp(14))
            addView(dica, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(8) })
            addView(baixo, LinearLayout.LayoutParams(MATCH, WRAP))
        }
        val tudo = coluna().apply {
            clipChildren = false
            addView(topo, LinearLayout.LayoutParams(MATCH, WRAP))
            addView(cards, LinearLayout.LayoutParams(MATCH, WRAP, 1f))
            addView(folha, LinearLayout.LayoutParams(MATCH, WRAP))
        }
        rolagem = ScrollView(this).apply {
            fitsSystemWindows = true
            isFillViewport = true
            setBackgroundColor(CoresGastos.AZUL)
            addView(tudo, ViewGroup.LayoutParams(MATCH, WRAP))
        }
        setContentView(rolagem)
    }

    private fun desenhar(mensagem: String? = null) {
        arrastando = null
        livro = Livro.ler(this)
        val esperam = livro.pendentes
        if (esperam.none { it.id == escolhido }) escolhido = null
        titulo.text = when (esperam.size) {
            0 -> "Tudo organizado"
            1 -> "1 gasto para organizar"
            else -> "${esperam.size} gastos para organizar"
        }
        desfazer.isEnabled = feitas.isNotEmpty()
        desfazer.alpha = if (feitas.isEmpty()) .5f else 1f

        cards.removeAllViews()
        vistasCards.clear()
        // O escolhido (que pode ter vindo da notificação) fica sempre entre os que aparecem.
        val naTela = (esperam.filter { it.id == escolhido } + esperam.filter { it.id != escolhido }).take(CARDS_NA_TELA).sortedByDescending { it.ms }
        if (naTela.isEmpty()) desenharVazio() else naTela.chunked(2).forEach { par ->
            val l = linha().apply { clipChildren = false }
            par.forEachIndexed { i, g -> l.addView(card(g), LinearLayout.LayoutParams(0, MATCH, 1f).apply { if (i > 0) marginStart = dp(10) }) }
            if (par.size == 1) l.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f).apply { marginStart = dp(10) })
            cards.addView(l, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(10) })
        }
        if (esperam.size > naTela.size) cards.addView(rotulo("E mais ${esperam.size - naTela.size} depois destes.", 13f, Color.WHITE))
        desenharBaixo(gradePara(focado() ?: naTela.firstOrNull()?.takeIf { naTela.all { g -> g.pedeEntrada } }))
        dizer(mensagem ?: dicaPadrao())
    }

    private fun desenharVazio() {
        cards.addView(rotulo("Pronto, não sobrou nenhum.", 24f, Color.WHITE, forte = true), LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(28) })
        cards.addView(rotulo("Toque numa categoria para ver o que entrou nela.", 15f, Color.WHITE), LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(6) })
        cards.addView(Button(this).apply {
            text = "Ver a lista de gastos"
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = moldura(Color.TRANSPARENT, 12, Color.WHITE)
            setPadding(dp(16), 0, dp(16), 0)
            setOnClickListener { startActivity(Intent(context, TelaLista::class.java)) }
        }, LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = dp(14) })
    }

    private fun card(g: Gasto): View {
        // O extrato só traz o dia, sem a hora.
        val quando = if (g.importadoMs > 0) Horas.nomeDoDia(g.ms, agora()) else Horas.quando(g.ms, agora())
        val v = coluna().apply {
            minimumHeight = dp(104)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            elevation = dp(2).toFloat()
            isFocusable = true
            addView(rotulo((if (g.pedeEntrada) "+ " else "") + TextosGastos.reais(g.centavos), 20f, forte = true).apply { maxLines = 1; encolher(this, 12, 20) },
                LinearLayout.LayoutParams(MATCH, sp(28f)))
            addView(rotulo(g.resumo, 15f).apply { maxLines = if (resources.configuration.fontScale > 1.2f) 3 else 2; ellipsize = android.text.TextUtils.TruncateAt.END }, LinearLayout.LayoutParams(MATCH, WRAP, 1f))
            addView(rotulo(quando, 13f, CoresGastos.CINZA_TEXTO))
            for (i in 0 until childCount) getChildAt(i).importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            contentDescription = (if (g.pedeEntrada) "Entrou " else "") + TextosGastos.reais(g.centavos) + ", " + g.resumo + ", " + quando
            accessibilityDelegate = comoBotao
            setOnClickListener { tocarCard(g) }
        }
        ligarArraste(v, g)
        vistasCards[g.id] = v
        pintarCard(v, g.id == escolhido)
        return v
    }

    private fun pintarCard(v: View, marcado: Boolean) {
        v.isSelected = marcado
        v.background = moldura(Color.WHITE, 16, if (marcado) AMARELO_FORTE else null, 4)
    }

    private fun desenharBaixo(nova: Grade) {
        grade = nova
        // Trocar de opções não muda a altura: a parte de cima não pula enquanto um card está na mão. Uma categoria aberta pode ser
        // bem mais alta, e essa altura não fica.
        if (!mostrandoAberta) alturaDasOpcoes = maxOf(alturaDasOpcoes, baixo.height)
        mostrandoAberta = nova == Grade.ABERTA
        baixo.minimumHeight = alturaDasOpcoes
        baixo.removeAllViews()
        alvos.clear()
        val g = focado()
        when (nova) {
            Grade.SAIDA -> {
                val totais = livro.totais(inicioDoMes())
                emTres(Categorias.SAIDA.map { c -> alvo(c, totais[c]?.let { TextosGastos.reais(it) } ?: "vazio") })
                val semSinal = (g?.let { listOf(it) } ?: livro.pendentes.take(CARDS_NA_TELA)).any { it.sinal == ResumoAviso.Sinal.NENHUM }
                emTres(listOfNotNull(
                    alvo(Categorias.E_MEU, "entre contas minhas"), alvo(Categorias.IGNORAR, "não conta"),
                    if (semSinal) alvo(ENTROU, "salário e outros") else null,
                ))
            }
            Grade.ENTRADA -> {
                emTres(listOf(alvo(Categorias.SALARIO, "abre o mês"), alvo(Categorias.OUTRAS_ENTRADAS, "vale, venda, 13º"), alvo(Categorias.REEMBOLSO, "desconta de um gasto")))
                emTres(listOfNotNull(
                    alvo(Categorias.E_MEU, "entre contas minhas"), alvo(Categorias.IGNORAR, "não conta"),
                    if (g != null && !g.pedeEntrada) alvo(FOI_GASTO, "voltar") else null,
                ))
            }
            Grade.REEMBOLSO -> {
                emTres(Categorias.SAIDA.map { alvo(it, "") })
                emTres(listOf(alvo(CANCELAR, "")))
            }
            Grade.ABERTA -> desenharAberta()
        }
    }

    private fun emTres(itens: List<View>) = itens.chunked(3).forEach { tres ->
        val l = linha()
        tres.forEachIndexed { i, v -> l.addView(v, LinearLayout.LayoutParams(0, MATCH, 1f).apply { if (i > 0) marginStart = dp(8) }) }
        baixo.addView(l, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(8) })
    }

    private fun alvo(nome: String, legenda: String): View = coluna().apply {
        gravity = Gravity.CENTER
        minimumHeight = dp(62)
        setPadding(dp(4), dp(6), dp(4), dp(6))
        isFocusable = true
        addView(rotulo(Categorias.rotulo(nome), 14f, forte = true).apply { gravity = Gravity.CENTER; maxLines = 1; encolher(this, 9, 14) }, LinearLayout.LayoutParams(MATCH, sp(20f)))
        if (legenda.isNotEmpty()) addView(rotulo(legenda, 12f, CoresGastos.CINZA_TEXTO).apply { gravity = Gravity.CENTER; maxLines = 2 })
        for (i in 0 until childCount) getChildAt(i).importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        contentDescription = Categorias.rotulo(nome) + (if (legenda.isEmpty()) "" else ", $legenda")
        accessibilityDelegate = comoBotao
        setOnClickListener { tocarAlvo(nome) }
        pintarAlvo(this, nome, false)
        alvos.add(this to nome)
    }

    private fun pintarAlvo(v: View, nome: String, sobre: Boolean) {
        v.background = moldura(if (sobre) AMARELO_FORTE else CORES[nome] ?: CoresGastos.TRILHO, 14)
        v.scaleX = if (sobre) 1.06f else 1f
        v.scaleY = v.scaleX
    }

    /** O que entrou numa categoria neste mês, com o botão de devolver para os cards. */
    private fun desenharAberta() {
        val topo = linha().apply { gravity = Gravity.CENTER_VERTICAL }
        topo.addView(rotulo(Categorias.rotulo(aberta) + ", neste mês", 18f, forte = true), LinearLayout.LayoutParams(0, WRAP, 1f))
        topo.addView(botaoPequeno("Fechar") { grade = Grade.SAIDA; desenhar() })
        baixo.addView(topo)
        val dela = livro.todos.filter { it.categoria == aberta && it.ms >= inicioDoMes() }
        if (dela.isEmpty()) baixo.addView(rotulo("Nada aqui ainda.", 15f), LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(12) })
        for (g in dela) {
            val l = linha().apply { gravity = Gravity.CENTER_VERTICAL }
            l.addView(coluna().apply {
                addView(rotulo(TextosGastos.reais(g.centavos), 15f, forte = true))
                addView(rotulo(g.resumo + " · " + Horas.nomeDoDia(g.ms, agora()), 14f))
            }, LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginEnd = dp(8) })
            if (!g.manual) l.addView(botaoPequeno("Devolver") {
                guardar({ it.devolver(g.id) }, { "Voltou para os cards." })
            }.apply { contentDescription = "Devolver " + TextosGastos.reais(g.centavos) + ", " + g.resumo })
            baixo.addView(l, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(8) })
        }
    }

    // ---------- tocar ----------

    private fun tocarCard(g: Gasto) {
        escolhido = if (escolhido == g.id && grade != Grade.ABERTA) null else g.id
        reembolsoId = null
        vistasCards.forEach { (id, v) -> pintarCard(v, id == escolhido) }
        desenharBaixo(gradePara(focado()))
        dizer(if (escolhido == null) dicaPadrao() else if (g.pedeEntrada) "Agora toque no que é este dinheiro." else "Agora toque na categoria.")
    }

    private fun tocarAlvo(nome: String) {
        val g = focado()
        if (nome == CANCELAR) { reembolsoId = null; grade = Grade.SAIDA; desenhar(); return }
        if (g != null) { soltarEm(g, nome); return }
        if (nome == ENTROU || nome == FOI_GASTO) { dizer("Toque primeiro no card."); return }
        aberta = nome
        desenharBaixo(Grade.ABERTA)
        dizer("O que entrou aqui:")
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
            val aprendeu = !conhecia && Livro.ler(this).lugares.any { it.chave == LivroCategorias.chaveDe(g) }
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
        val feito = Livro.tentar(this) { listOfNotNull(acao(it)) }
        val m = feito?.firstOrNull()
        if (m != null) {
            feitas.addLast(m)
            if (feitas.size > PASSOS_PARA_DESFAZER) feitas.removeFirst()
        }
        recomecarEscolha()
        desenhar(if (feito == null) Livro.SEM_GRAVAR else if (m == null) "Este gasto mudou. Confira de novo." else frase(m))
        return m != null
    }

    private fun recomecarEscolha() {
        escolhido = null
        entrouId = null
        reembolsoId = null
        grade = Grade.SAIDA
    }

    private fun voltarAtras() {
        val m = feitas.lastOrNull() ?: return
        val voltou = Livro.tentar(this) { it.desfazer(m) }
        if (voltou != null) feitas.removeLast()
        recomecarEscolha()
        desenhar(when (voltou) {
            true -> "Desfeito."
            false -> "Não desfiz: este gasto já foi corrigido depois."
            null -> Livro.SEM_GRAVAR
        })
    }

    // ---------- arrastar ----------

    /** Um toque curto vira clique (o mesmo do leitor de tela); depois de andar um pouco, o card sai do lugar e segue o dedo. */
    @SuppressLint("ClickableViewAccessibility")
    private fun ligarArraste(v: View, g: Gasto) {
        val folga = ViewConfiguration.get(this).scaledTouchSlop
        v.setOnTouchListener { _, e ->
            val a = arrastando
            // Com leitor de tela, ou quando a tela precisa rolar, só o toque vale: o dedo no card rola a tela ou é um gesto do leitor.
            if (a == null && (leitorDeTela() || rolagem.canScrollVertically(1) || rolagem.canScrollVertically(-1))) return@setOnTouchListener false
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> if (a == null) {
                    arrastando = Arraste(g, v, e.getPointerId(0), e.rawX, e.rawY)
                    // Senão a tela rolaria no lugar do card.
                    v.parent.requestDisallowInterceptTouchEvent(true)
                }
                MotionEvent.ACTION_MOVE -> if (a != null && a.vista === v && e.getPointerId(0) == a.dedo) {
                    if (!a.andou && hypot(e.rawX - a.x, e.rawY - a.y) >= folga) levantar(a)
                    if (a.andou) {
                        v.translationX = e.rawX - a.x
                        v.translationY = e.rawY - a.y - dp(SOBE_DP)
                        val sob = alvoEm(e.rawX, e.rawY)
                        alvos.forEach { (vista, nome) -> pintarAlvo(vista, nome, vista === sob?.first) }
                        dizer(sob?.let { "Solte para pôr em ${Categorias.rotulo(it.second)}." } ?: fraseSolte(a.gasto))
                    }
                }
                MotionEvent.ACTION_UP -> if (a != null && a.vista === v) {
                    arrastando = null
                    if (!a.andou) v.performClick() else soltar(a, alvoEm(e.rawX, e.rawY)?.second)
                }
                // Um segundo dedo no mesmo card não solta nada; se foi o primeiro que saiu, o card volta.
                MotionEvent.ACTION_POINTER_UP -> if (a != null && a.vista === v && e.getPointerId(e.actionIndex) == a.dedo) cancelar(a)
                MotionEvent.ACTION_CANCEL -> if (a != null && a.vista === v) cancelar(a)
            }
            true
        }
    }

    private fun levantar(a: Arraste) {
        a.andou = true
        if (reembolsoId != a.gasto.id) reembolsoId = null
        escolhido = a.gasto.id
        vistasCards.forEach { (_, v) -> pintarCard(v, false) }
        desenharBaixo(gradePara(a.gasto))
        dizer(fraseSolte(a.gasto))
        cards.translationZ = dp(24).toFloat()          // passa por cima da folha branca
        (a.vista.parent as View).translationZ = dp(8).toFloat()
        a.vista.translationZ = dp(12).toFloat()
        a.vista.scaleX = .8f
        a.vista.scaleY = .8f
        a.vista.rotation = -2f
        a.vista.alpha = .95f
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
    }

    private fun cancelar(a: Arraste) {
        arrastando = null
        if (a.andou) soltar(a, null)
    }

    private fun baixar(a: Arraste) {
        cards.translationZ = 0f
        (a.vista.parent as? View)?.translationZ = 0f
        a.vista.apply { translationX = 0f; translationY = 0f; translationZ = 0f; scaleX = 1f; scaleY = 1f; rotation = 0f; alpha = 1f }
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
        grade == Grade.ABERTA && escolhido == null -> Grade.ABERTA
        g != null && (g.pedeEntrada || g.id == entrouId) -> Grade.ENTRADA
        else -> Grade.SAIDA
    }

    private fun dicaPadrao(): String = when {
        grade == Grade.ABERTA -> "O que entrou aqui:"
        livro.pendentes.isEmpty() -> "Embaixo de cada nome, quanto foi para ela neste mês."
        focado() != null -> "Agora toque na categoria."
        leitorDeTela() || resources.configuration.fontScale > 1.2f -> "Toque num card e depois na categoria."
        else -> "Arraste um card até a categoria, ou toque nele e depois nela."
    }

    private fun dizer(t: String) { if (dica.text.toString() != t) dica.text = t }

    /** O mês da tela Gastos (que vira no Salário), se ela tem uma cópia recente; senão, o do calendário. */
    private fun inicioDoMes(): Long {
        val hoje = Horas.dia(agora())
        val doScript = TelaGastos.guarda(this).ler()?.takeIf { agora() - it.geradoEmMs < TRES_DIAS_MS }?.inicioMesAtual
        return doScript?.let { runCatching { Horas.inicioDoDia(it) }.getOrNull() } ?: Horas.inicioDoDia(hoje.take(8) + "01")
    }

    private fun leitorDeTela() = (getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager).isTouchExplorationEnabled

    /** Com leitor de tela, o card tocado some: o foco vai para o próximo em vez de voltar ao começo da tela. */
    private fun focarPrimeiroCard() {
        if (leitorDeTela()) (vistasCards.values.firstOrNull() ?: titulo).post {
            (vistasCards.values.firstOrNull() ?: titulo).sendAccessibilityEvent(AccessibilityEvent.TYPE_VIEW_FOCUSED)
        }
    }

    private fun coluna() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun linha() = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
    private fun rotulo(t: String, tamanho: Float, cor: Int = CoresGastos.TINTA, forte: Boolean = false) = TextView(this).apply {
        text = t
        textSize = tamanho
        setTextColor(cor)
        if (forte) setTypeface(typeface, Typeface.BOLD)
    }

    private fun botaoPequeno(t: String, acao: () -> Unit) = Button(this).apply {
        text = t
        isAllCaps = false
        minHeight = dp(48)
        setOnClickListener { acao() }
    }

    /** O texto encolhe até caber na largura, em vez de sair cortado. */
    private fun encolher(v: TextView, menor: Int, maior: Int) =
        v.setAutoSizeTextTypeUniformWithConfiguration(menor, maior, 1, android.util.TypedValue.COMPLEX_UNIT_SP)

    private fun moldura(cor: Int, raio: Int, borda: Int? = null, largura: Int = 1) = GradientDrawable().apply {
        setColor(cor)
        cornerRadius = dp(raio).toFloat()
        if (borda != null) setStroke(dp(largura), borda)
    }

    private fun sp(v: Float) = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, v, resources.displayMetrics).toInt()
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    companion object {
        private const val ESCOLHIDO = "escolhido"
        private const val CARDS_NA_TELA = 4
        /** O card na mão fica acima do dedo o bastante para não tapar o nome da categoria. */
        private const val SOBE_DP = 74
        private const val PASSOS_PARA_DESFAZER = 30
        private const val TRES_DIAS_MS = 3 * 86_400_000L
        private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
        internal const val ENTROU = "Entrou dinheiro"
        internal const val FOI_GASTO = "Foi gasto"
        internal const val CANCELAR = "Cancelar"
        private val AMARELO_FORTE = Color.parseColor("#FFB300")
        internal var agora: () -> Long = { System.currentTimeMillis() }

        /** Fundo claro de cada categoria, com o texto sempre escuro. A cor só ajuda a achar: o nome está sempre escrito. */
        private val CORES = mapOf(
            "Mercado" to "#DDF7D4", "Restaurante" to "#F9E0D2", "Transporte" to "#D2E9F9", "Casa" to "#E4D2F9", "Saúde" to "#F9D2DC",
            "Lazer" to "#F9D2F9", "Assinaturas" to "#D2D5F9", "Compras" to "#F9ECD2", "Outros" to "#D2E4F9",
        ).mapValues { Color.parseColor(it.value) }

        /** O leitor de tela diz "botão" e "selecionado" no card e na categoria, que são desenhados como caixas. */
        private val comoBotao = object : View.AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: android.view.accessibility.AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.className = Button::class.java.name
            }
        }
    }
}
