package app.itauavisos

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.text.method.DigitsKeyListener
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import app.itauavisos.Pecas.Companion.MATCH
import app.itauavisos.Pecas.Companion.WRAP
import app.itauavisos.core.Dinheiro
import app.itauavisos.core.FaltaFatura
import app.itauavisos.core.Horas
import app.itauavisos.core.PerguntaSaldo
import app.itauavisos.core.TextosGastos
import app.itauavisos.core.TextosLivre

/** Um campo de escrever, igual em todas as telas do Livre. O id deixa o Android devolver o que foi digitado ao girar o celular. */
internal fun TelaDeTextos.campo(id: Int, nome: String, dica: String, topo: Int = 14, dinheiro: Boolean = true, aoMudar: () -> Unit): EditText {
    val c = EditText(this).apply {
        this.id = id
        hint = dica
        if (dinheiro) keyListener = DigitsKeyListener.getInstance("0123456789.,") else inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        isSingleLine = true
        typeface = Pecas.letra(context)
        textSize = 20f
        setTextColor(Cores.TINTA)
        setHintTextColor(Cores.TINTA_CLARA)
        background = p.moldura(android.graphics.Color.WHITE, 12, Cores.TINTA)
        setPadding(p.dp(14), p.dp(10), p.dp(14), p.dp(10))
        minHeight = p.dp(Pecas.TOQUE_DP)
        importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(s: Editable?) = aoMudar()
        })
    }
    por(p.rotulo(nome, 13f, Cores.TINTA_CLARA).apply { labelFor = id }, topo)
    por(c, 4)
    return c
}

/** Centavos como ele escreveria: "1.234,56". */
internal fun paraCampo(centavos: Long) = TextosGastos.reais(kotlin.math.abs(centavos)).removePrefix("R$ ")

/**
 * De onde vem o Livre para gastar (pedido do Isaac, 28/12/2026): o saldo conferido, o que saiu e entrou depois, as faturas, e o que o app não tem
 * como saber. Desenho em docs/superpowers/specs/2026-12-28-livre-para-gastar-design.md.
 */
class TelaLivre : TelaDeTextos() {
    /** O segundo toque de um toque duplo cairia na pergunta seguinte, que sobe para o mesmo lugar. */
    private var respondeuEm = -TelaGuardado.ESPERA_MS

    override fun onResume() {
        super.onResume()
        Livro.acompanharNaTela(this)
        desenhar()
    }

    private fun desenhar(): Unit = refazer {
        val livro = Livro.ler(this)
        val l = livro.livre(TelaGastos.agora())
        val faturas = livro.faturas()
        if (l.digitado == null) {
            texto("Digite o saldo da conta e as faturas dos cartões. O app passa a mostrar quanto está livre para gastar.")
            botao("Digitar", principal = true, topo = 12) { conferir() }
            return@refazer
        }
        val (_, _, frase) = TextosLivre.topo(l, Horas.dia(TelaGastos.agora()))
        if (l.confira || l.falta != null) por(p.recado(if (l.perguntas.isNotEmpty() && l.falta == null && !l.limiteNaoBate && !l.extratoSemUso && !l.noFuturo) "O número pode estar baixo até você responder." else frase), 8)
        l.perguntas.forEach { perguntar(it) }
        TextosLivre.linhas(l, faturas).forEach { x ->
            por(p.par(x.nome, x.valor).apply {
                minimumHeight = p.dp(36)
                if (x.total) for (i in 0 until childCount) (getChildAt(i) as android.widget.TextView).apply { textSize = 17f; setTypeface(typeface, android.graphics.Typeface.BOLD) }
            }, if (x.total) 10 else 6)
        }
        texto(TextosLivre.oQuePodeFaltar(l, livro.cartoesEmUso), tamanho = 13f, cor = Cores.TINTA_CLARA, topo = 12)
        texto("O cofrinho e o limite do Itaú não entram. Trocar a categoria de um gasto não muda o saldo.", tamanho = 13f, cor = Cores.TINTA_CLARA)
        if (l.falta == FaltaFatura.OUTRA_NOVA) botao("Digitar a fatura nova do ${l.cartao}", principal = true, topo = 14) { startActivity(TelaDigitarFatura.nova(this, l.cartao)) }
        botao("Conferir com o Itaú", principal = l.falta != FaltaFatura.OUTRA_NOVA, topo = 14) { conferir() }
        botao("Faturas") { startActivity(Intent(this, TelaFaturas::class.java)) }
        botao("Colocar o extrato (PDF)") { startActivity(Intent(this, TelaExtrato::class.java)) }
    }

    private fun perguntar(q: PerguntaSaldo) {
        texto(TextosLivre.pergunta(q), topo = 14)
        val nomes = if (q.achou) listOf("É o mesmo" to true, "São dois" to false) else listOf("Já está" to true, "Não está" to false)
        val grande = letraGrande
        por((if (grande) p.coluna() else p.linha()).apply {
            nomes.forEachIndexed { i, (nome, sim) ->
                // O leitor de tela ouve a que pergunta o botão responde.
                val b = p.botao(nome) { responder(q, sim) }.apply { contentDescription = "$nome. ${TextosGastos.reais(q.centavos)}, ${q.nome}" }
                addView(b, if (grande) LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = p.dp(8) } else LinearLayout.LayoutParams(0, WRAP, 1f).apply { if (i > 0) marginStart = p.dp(8) })
            }
        }, 8)
    }

    private fun responder(q: PerguntaSaldo, mesmo: Boolean) {
        if (SystemClock.uptimeMillis() - respondeuEm < TelaGuardado.ESPERA_MS) return
        respondeuEm = SystemClock.uptimeMillis()
        val feito = Livro.tentar(this) { it.responderPar(q.id, mesmo, TelaGastos.agora()) }
        if (feito != true) Toast.makeText(this, if (feito == null) Livro.SEM_GRAVAR else "Isto mudou. Confira de novo.", Toast.LENGTH_SHORT).show()
        desenhar()
    }

    private fun conferir() = startActivity(Intent(this, TelaConferirConta::class.java))
}

/** Copiar do app do Itaú o saldo e a fatura, uma vez por mês. O valor novo substitui a conta de antes: não vira gasto nem recebimento. */
class TelaConferirConta : TelaDeTextos() {
    private lateinit var saldo: EditText
    private lateinit var negativo: CheckBox
    private lateinit var fechada: EditText
    private lateinit var aberta: EditText
    private var dia: EditText? = null
    private var diaGuardado: Int? = null
    private lateinit var conta: LinearLayout
    private lateinit var confirmar: Button
    private var mostrado = ""
    /** Quando ele escreveu o saldo que está no campo ([escrito]). O que acontecer depois disso, mesmo antes de ele confirmar, não está no número que ele viu. */
    private var escreveuEm = 0L
    private var escrito = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val livro = Livro.ler(this)
        diaGuardado = livro.diaDaFaturaDoItau
        texto("Copie do app do Itaú. O que você digitar vale a partir de agora.")
        saldo = campo(R.id.campo_saldo, "Saldo da conta agora", "R$ 0,00", aoMudar = ::conferir)
        negativo = CheckBox(this).apply {
            text = "A conta está negativa, no limite"
            textSize = 15f
            setTextColor(Cores.TINTA)
            minHeight = p.dp(Pecas.TOQUE_DP)
            id = R.id.campo_negativo
            setOnCheckedChangeListener { _, _ -> conferir() }
        }
        por(negativo, 2)
        fechada = campo(R.id.campo_fechada, "Cartão do Itaú: fatura fechada que falta pagar", "R$ 0,00", topo = 10, aoMudar = ::conferir)
        aberta = campo(R.id.campo_aberta, "Cartão do Itaú: fatura aberta, até hoje", "R$ 0,00", aoMudar = ::conferir)
        texto("Se já pagou a fechada, digite 0. Se deixar uma delas vazia, o app mostra só o que há na conta.", tamanho = 13f, cor = Cores.TINTA_CLARA)
        if (diaGuardado == null || savedInstanceState?.getBoolean(MUDA_DIA) == true) pedirDia()
        else botao("A fatura vence todo dia $diaGuardado. Mudar") { trocarBotaoPeloDia() }.also { it.tag = MUDA_DIA }
        conta = p.coluna().apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        por(conta, 4)
        confirmar = botao("Confirmar", principal = true, topo = 14) { guardar() }
        botao("Cancelar") { finish() }
        conferir()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(MUDA_DIA, dia != null)
        outState.putLong(ESCREVEU, escreveuEm)
    }

    private fun pedirDia() {
        dia = campo(R.id.campo_dia, "Dia em que a fatura do Itaú vence", "Por exemplo, 10", aoMudar = ::conferir).apply { inputType = InputType.TYPE_CLASS_NUMBER }
    }

    private fun trocarBotaoPeloDia() {
        val onde = conteudo.indexOfChild(conteudo.findViewWithTag(MUDA_DIA))
        conteudo.removeViewAt(onde)
        pedirDia()
        // O campo nasce no fim da tela: vai para o lugar do botão.
        val novos = listOf(conteudo.getChildAt(conteudo.childCount - 2), conteudo.getChildAt(conteudo.childCount - 1))
        novos.forEachIndexed { i, v -> conteudo.removeView(v); conteudo.addView(v, onde + i) }
        dia?.requestFocus()
        conferir()
    }

    /** Null se não dá para entender. Vazio vira null dentro do par. */
    private fun lerFatura(c: EditText): Pair<Long?, Boolean> = c.text.toString().let { t -> if (t.isBlank()) null to true else Dinheiro.lerComZero(t).let { it to (it != null) } }
    private fun diaLido(): Int? = dia.let { if (it == null) diaGuardado else it.text.toString().toIntOrNull()?.takeIf { d -> d in 1..31 } }
    private fun saldoLido(): Long? = Dinheiro.lerComZero(saldo.text.toString())?.let { if (negativo.isChecked) -it else it }

    private fun conferir() {
        if (!::confirmar.isInitialized) return
        val novo = saldoLido()
        if (saldo.text.toString() != escrito) { escrito = saldo.text.toString(); escreveuEm = TelaGastos.agora() }
        val (f, serveF) = lerFatura(fechada)
        val (a, serveA) = lerFatura(aberta)
        val semDia = (f != null || a != null) && diaLido() == null
        confirmar.isEnabled = novo != null && serveF && serveA && !semDia
        val errado = (novo == null && saldo.text.isNotBlank()) || !serveF || !serveA
        // Refazer a cada tecla faria o leitor de tela repetir a mesma frase.
        val agora = "$novo $errado $semDia"
        if (agora == mostrado) return
        mostrado = agora
        conta.removeAllViews()
        fun mais(v: View) = conta.addView(v, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = p.dp(8) })
        if (errado) mais(p.rotulo("Escreva como 2.900,00.", 15f, Cores.VINHO))
        if (semDia) mais(p.rotulo("Falta o dia em que a fatura vence, de 1 a 31.", 15f, Cores.VINHO))
        val l = Livro.ler(this).livre(TelaGastos.agora())
        if (novo == null || l.digitado == null) return
        mais(p.par("O app calculava na conta", TextosLivre.valor(l.naConta)))
        val dif = novo - l.naConta
        mais(p.par("Diferença", if (dif == 0L) "nenhuma" else (if (dif < 0) "- " else "+ ") + TextosGastos.reais(kotlin.math.abs(dif))))
        if (dif != 0L) mais(p.rotulo("A conta passa a valer do número que você digitou. A diferença não vira gasto nem recebimento.", 13f, Cores.TINTA_CLARA))
    }

    private fun guardar() {
        val novo = saldoLido() ?: return
        val feito = Livro.tentar(this) { it.conferirConta(novo, diaLido(), lerFatura(fechada).first, lerFatura(aberta).first, if (escreveuEm > 0) escreveuEm else TelaGastos.agora()) }
        if (feito == null) return Toast.makeText(this, Livro.SEM_GRAVAR, Toast.LENGTH_LONG).show()
        // Na primeira vez, o cartão de outro banco também entra na conta: a tela das faturas pergunta por ele.
        if (Livro.ler(this).cartoes.isEmpty()) startActivity(Intent(this, TelaFaturas::class.java))
        finish()
    }

    /** Ao voltar de um giro, o Android escreve o campo de novo: a hora é a de quando ele escreveu. */
    override fun onRestoreInstanceState(savedInstanceState: Bundle) {
        super.onRestoreInstanceState(savedInstanceState)
        if (saldo.text.isNotEmpty()) escreveuEm = savedInstanceState.getLong(ESCREVEU)
    }

    private companion object {
        const val MUDA_DIA = "muda-dia"
        const val ESCREVEU = "escreveu"
    }
}
