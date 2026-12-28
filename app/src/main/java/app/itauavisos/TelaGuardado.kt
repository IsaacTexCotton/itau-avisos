package app.itauavisos

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.text.Editable
import android.text.TextWatcher
import android.text.method.DigitsKeyListener
import android.view.Gravity
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import app.itauavisos.Pecas.Companion.MATCH
import app.itauavisos.Pecas.Companion.WRAP
import app.itauavisos.core.Dinheiro
import app.itauavisos.core.LivroCategorias
import app.itauavisos.core.PainelGuardado
import app.itauavisos.core.PerguntaGuardado
import app.itauavisos.core.RespostaGuardado
import app.itauavisos.core.TextosGastos
import app.itauavisos.core.TextosGuardado
import app.itauavisos.core.ValorGuardado

internal val Context.letraGrande get() = resources.configuration.fontScale > 1.3f

/** Nome à esquerda e valor à direita (com letra grande, embaixo), numa parada só do leitor de tela. O valor nunca é cortado. */
internal fun Pecas.par(nome: String, valor: String): LinearLayout = (if (ctx.letraGrande) coluna() else linha()).apply {
    if (ctx.letraGrande) addView(rotulo(nome, 15f)) else {
        gravity = Gravity.CENTER_VERTICAL
        addView(rotulo(nome, 15f), LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginEnd = dp(10) })
    }
    addView(rotulo(valor, 15f, forte = true))
    contentDescription = "$nome: $valor"
    for (i in 0 until childCount) getChildAt(i).importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
}

/**
 * Quanto está guardado nos cofrinhos (pedido do Isaac, 28/12/2026): o total, o que há para conferir e de onde vem a conta. Tudo fica no
 * caderno do celular ([Livro]). Desenho em docs/superpowers/specs/2026-12-28-guardado-design.md.
 */
class TelaGuardado : TelaDeTextos() {
    /** As respostas dadas enquanto a tela está aberta, da primeira à última. Girar o celular não as perde. */
    private var dadas = ArrayList<RespostaGuardado>()
    /** Quando respondeu: o segundo toque de um toque duplo cairia na pergunta seguinte, que sobe para o mesmo lugar. */
    private var respondeuEm = -ESPERA_MS

    @Suppress("UNCHECKED_CAST")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        (lastNonConfigurationInstance as? ArrayList<RespostaGuardado>)?.let { dadas = it }
    }

    override fun onRetainNonConfigurationInstance(): Any = dadas

    override fun onResume() {
        super.onResume()
        Livro.acompanharNaTela(this)
        desenhar()
    }

    override fun onPause() {
        super.onPause()
        Envio.pedirSeFalta(this)
    }

    private var nomeDasPerguntas: View? = null

    private fun desenhar(): Unit = refazer {
        val livro = Livro.ler(this)
        val g = livro.guardado(TelaGastos.agora())
        if (dadas.isNotEmpty() && !livro.podeDesfazerResposta(dadas.last())) dadas.clear()
        val v = g.valor
        if (v == null) {
            texto(TelaCorrigirGuardado.COMO)
            botao("Digitar o valor", principal = true) { corrigir() }
        } else montar(g, v)
    }

    private fun montar(g: PainelGuardado, v: ValorGuardado) {
        if (g.abaixoDeZero) texto("Nos cofrinhos do Itaú", cor = Cores.TINTA_CLARA, topo = 8) else {
            texto("Nos cofrinhos do Itaú, ${TextosGuardado.ateQuando(g, v)}:", cor = Cores.TINTA_CLARA, topo = 8)
            por(p.rotulo(TextosGastos.reais(g.total!!), 38f, forte = true).apply { maxLines = 1; p.encolher(this, 18, 38); height = p.sp(48f) }, 0)
        }
        texto("Sem o rendimento desde ${TextosGuardado.curto(v.dia)}, que o extrato não mostra.", cor = Cores.TINTA_CLARA, topo = 2)
        TextosGuardado.avisos(g).forEach { por(p.recado(it), 12) }
        botao("Corrigir o valor", principal = true, topo = 12) { corrigir() }
        if (g.falta != null || g.deixados.isNotEmpty()) botao("Colocar o extrato (PDF)") { startActivity(Intent(this, TelaExtrato::class.java)) }
        if (g.emOutraCategoria > 0) botao("Abrir a Lista de gastos") { startActivity(Intent(this, TelaLista::class.java)) }

        if (g.perguntas.isNotEmpty() || dadas.isNotEmpty()) {
            secao(if (g.perguntas.isEmpty()) "Perguntas respondidas" else "${g.perguntas.size} para conferir")
            nomeDasPerguntas = conteudo.getChildAt(conteudo.childCount - 1)
            if (dadas.isNotEmpty()) botao("Desfazer a última resposta") { desfazer() }
            g.perguntas.forEach { perguntar(it, g) }
        }

        secao("De onde vem")
        por(p.par("Você digitou em ${TextosGuardado.curto(v.dia)}", TextosGastos.reais(v.centavos)), 9)
        val antigos = g.movimentos.dropLast(NA_LISTA)
        if (antigos.isNotEmpty()) por(p.par("Antes de ${TextosGuardado.curto(g.movimentos[antigos.size].dia)}, ${antigos.size} movimentos", TextosGuardado.comSinal(antigos.sumOf { it.centavos })), 9)
        g.movimentos.takeLast(NA_LISTA).forEach { m -> TextosGuardado.movimento(m).let { (nome, valor) -> por(p.par(nome, valor), 9) } }
        if (g.movimentos.isEmpty()) texto("Nenhum movimento do cofrinho depois disso, nos extratos que você colocou.", cor = Cores.TINTA_CLARA)
        TextosGuardado.observacoes(g).forEach { texto(it, topo = 12) }
        texto("O que você faz à noite ou no fim de semana pode aparecer no extrato só no dia útil seguinte.", tamanho = 13f, cor = Cores.TINTA_CLARA, topo = 12)
        if (g.respostas > 0) botao(if (g.respostas == 1) "Rever a resposta que dei" else "Rever as ${g.respostas} respostas que dei", topo = 12) { rever() }
    }

    private fun perguntar(q: PerguntaGuardado, g: PainelGuardado) {
        texto(TextosGuardado.pergunta(q, g), topo = 14)
        val (sim, nao) = when (q) {
            is PerguntaGuardado.Nome -> ("É do cofrinho" to { it: LivroCategorias -> it.responderNome(q.ids, true) }) to ("Não é" to { it: LivroCategorias -> it.responderNome(q.ids, false) })
            is PerguntaGuardado.Data -> ("Foi antes" to { it: LivroCategorias -> it.responderData(q.id, true) }) to ("Foi depois" to { it: LivroCategorias -> it.responderData(q.id, false) })
        }
        // Lado a lado; com letra grande, um embaixo do outro.
        val grande = letraGrande
        por((if (grande) p.coluna() else p.linha()).apply {
            listOf(sim, nao).forEachIndexed { i, (nome, acao) ->
                val b = p.botao(nome) { responder(acao) }.apply { tag = RESPOSTA }
                // O leitor de tela ouve a que pergunta o botão responde.
                b.contentDescription = "$nome. ${TextosGuardado.comSinal(q.centavos)} em ${TextosGuardado.curto(q.dia)}"
                addView(b, if (grande) LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = p.dp(8) } else LinearLayout.LayoutParams(0, WRAP, 1f).apply { if (i > 0) marginStart = p.dp(8) })
            }
        }, 8)
    }

    private fun responder(acao: (LivroCategorias) -> RespostaGuardado?) {
        if (SystemClock.uptimeMillis() - respondeuEm < ESPERA_MS) return
        respondeuEm = SystemClock.uptimeMillis()
        val feito = Livro.tentar(this) { listOfNotNull(acao(it)) }
        if (feito == null) avisar(Livro.SEM_GRAVAR) else feito.firstOrNull().let { r -> if (r == null) avisar("Este movimento mudou. Confira de novo.") else dadas.add(r) }
        Envio.pedirSeFalta(this)
        desenhar()
        irParaAsPerguntas()
    }

    /** O botão tocado sumiu: o leitor de tela ouve quantas faltam, e o teclado para na próxima. */
    private fun irParaAsPerguntas() {
        val nome = nomeDasPerguntas ?: return
        conteudo.post {
            nome.performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null)
            if (!conteudo.isInTouchMode) (conteudo.findViewWithTag<View>(RESPOSTA) ?: conteudo.getChildAt(conteudo.indexOfChild(nome) + 1))?.requestFocus()
        }
    }

    private fun desfazer() {
        if (SystemClock.uptimeMillis() - respondeuEm < ESPERA_MS) return
        respondeuEm = SystemClock.uptimeMillis()
        val r = dadas.lastOrNull() ?: return
        val voltou = Livro.tentar(this) { it.desfazerResposta(r) }
        avisar(when (voltou) { null -> Livro.SEM_GRAVAR; true -> "Resposta desfeita."; false -> "Algo mudou depois da resposta. Confira de novo." })
        if (voltou != null) dadas.removeAt(dadas.lastIndex)
        Envio.pedirSeFalta(this)
        desenhar()
        irParaAsPerguntas()
    }

    private fun rever() {
        if (Livro.tentar(this) { it.reverRespostas() } == null) avisar(Livro.SEM_GRAVAR)
        dadas.clear()
        Envio.pedirSeFalta(this)
        desenhar()
        irParaAsPerguntas()
    }

    private fun corrigir() = startActivity(Intent(this, TelaCorrigirGuardado::class.java))
    private fun avisar(t: String) = Toast.makeText(this, t, Toast.LENGTH_SHORT).show()

    internal companion object {
        /** Os mais antigos viram uma linha só, com a soma. */
        const val NA_LISTA = 30
        const val ESPERA_MS = 400L
        private const val RESPOSTA = "resposta"
    }
}

/** Digitar, ou corrigir, o total que o Itaú mostra. A diferença aparece antes de confirmar, e não vira gasto nem recebimento. */
class TelaCorrigirGuardado : TelaDeTextos() {
    private lateinit var campo: EditText
    private lateinit var confirmar: Button
    private lateinit var diferenca: LinearLayout
    private var mostrado = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        if (Livro.ler(this).guardado(TelaGastos.agora()).valor == null) setTitle(R.string.nome_digitar_guardado)
        super.onCreate(savedInstanceState)
        val g = Livro.ler(this).guardado(TelaGastos.agora())
        texto(COMO)
        texto("Guardou à noite ou no fim de semana? Espere aparecer lá.", cor = Cores.TINTA_CLARA)
        campo = EditText(this).apply {
            // Com o mesmo id, girar o celular não apaga o que foi digitado.
            id = R.id.valor_guardado
            hint = "R$ 0,00"
            keyListener = DigitsKeyListener.getInstance("0123456789.,")
            isSingleLine = true
            typeface = Pecas.letra(context)
            textSize = 28f
            setTextColor(Cores.TINTA)
            setHintTextColor(Cores.TINTA_CLARA)
            background = p.moldura(android.graphics.Color.WHITE, 12, Cores.TINTA, 2)
            setPadding(p.dp(14), p.dp(10), p.dp(14), p.dp(10))
            minHeight = p.dp(Pecas.TOQUE_DP)
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
        }
        por(p.rotulo("Total guardado no Itaú", 13f, Cores.TINTA_CLARA).apply { labelFor = campo.id }, 14)
        por(campo, 4)
        diferenca = p.coluna().apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        por(diferenca, 4)
        confirmar = botao("Confirmar", principal = true, topo = 14) { guardar() }
        botao("Cancelar") { finish() }
        campo.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(s: Editable?) = conferir(g)
        })
        conferir(g)
    }

    private fun conferir(g: PainelGuardado) {
        val novo = Dinheiro.lerComZero(campo.text.toString())
        confirmar.isEnabled = novo != null
        // Refazer a cada tecla faria o leitor de tela repetir a mesma frase.
        val agora = novo?.toString() ?: if (campo.text.isEmpty()) "" else "errado"
        if (agora == mostrado) return
        mostrado = agora
        diferenca.removeAllViews()
        fun mais(v: View) = diferenca.addView(v, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = p.dp(8) })
        if (novo == null) {
            if (campo.text.isNotEmpty()) mais(p.rotulo("Escreva como 2.900,00.", 15f, Cores.VINHO))
            return
        }
        // Na primeira vez não há com o que comparar: só o valor, para ele conferir.
        val dif = TextosGuardado.diferenca(g, novo) ?: return mais(p.par("Vou guardar", TextosGastos.reais(novo)))
        mais(p.par("O app calculava", TextosGastos.reais(g.total!!)))
        mais(p.par("Diferença", dif))
        mais(p.rotulo(TextosGuardado.porQueDifere(g, novo), 15f, Cores.TINTA_CLARA))
    }

    private fun guardar() {
        val novo = Dinheiro.lerComZero(campo.text.toString()) ?: return
        if (Livro.tentar(this) { it.digitarGuardado(novo, TelaGastos.agora()) } == null) Toast.makeText(this, Livro.SEM_GRAVAR, Toast.LENGTH_LONG).show() else finish()
    }

    internal companion object {
        const val COMO = "Abra o Itaú, some o valor guardado de todos os cofrinhos e digite aqui. Daí em diante o app faz a conta pelo extrato."
    }
}

/** A linha da primeira tela: quanto está guardado, até quando a conta vale e se há algo a conferir. */
internal fun Pecas.linhaDoGuardado(g: PainelGuardado, grande: Boolean, aoTocar: () -> Unit): View = linha().apply {
    val (valor, apoio) = TextosGuardado.linha(g)
    gravity = Gravity.CENTER_VERTICAL
    minimumHeight = dp(56)
    setPadding(dp(12), dp(8), dp(12), dp(8))
    background = tocavel(moldura(android.graphics.Color.WHITE, 12, Cores.LINHA))
    isFocusable = true
    comFoco(this)
    contentDescription = "Guardado: $valor, $apoio"
    accessibilityDelegate = Pecas.comoBotao(if (g.valor == null) "digitar o valor" else "ver a conta")
    setOnClickListener { aoTocar() }
    addView(desenho(R.drawable.ic_guardado, 24))
    val quanto = rotulo(valor, 15f, forte = true)
    addView(coluna().apply {
        addView(rotulo("Guardado", 15f))
        if (grande) addView(quanto)
        addView(rotulo(apoio, 13f, if (g.confira) Cores.VINHO else Cores.TINTA_CLARA))
    }, LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginStart = dp(12); marginEnd = dp(8) })
    if (!grande) addView(quanto)
    addView(rotulo("›", 18f, Cores.TINTA_CLARA), LinearLayout.LayoutParams(WRAP, WRAP).apply { marginStart = dp(8) })
    for (i in 0 until childCount) getChildAt(i).importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
}
