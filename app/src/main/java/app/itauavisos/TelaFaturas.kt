package app.itauavisos

import android.app.Activity
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.Toast
import app.itauavisos.Pecas.Companion.MATCH
import app.itauavisos.Pecas.Companion.WRAP
import app.itauavisos.core.Categorias
import app.itauavisos.core.Dinheiro
import app.itauavisos.core.Gasto
import app.itauavisos.core.Horas
import app.itauavisos.core.LivroCategorias
import app.itauavisos.core.PagamentoDaFatura
import app.itauavisos.core.PagamentoPorFora
import app.itauavisos.core.SituacaoFatura
import app.itauavisos.core.TextosGastos
import app.itauavisos.core.TextosGuardado
import app.itauavisos.core.TextosLivre
import java.time.LocalDate

/** Quanto da fatura já foi pago. Só enfeita: o texto ao lado diz o mesmo, e o leitor de tela não para nela. Sem [fracao], guarda o espaço. */
internal class BarraDaFatura(ctx: Context, private val fracao: Float?, private val alturaDp: Int) : View(ctx) {
    private val trilho = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Cores.EIXO }
    private val cheio = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Cores.TINTA }

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    override fun onMeasure(larguraSpec: Int, alturaSpec: Int) = setMeasuredDimension(MeasureSpec.getSize(larguraSpec), (alturaDp * resources.displayMetrics.density).toInt())

    override fun onDraw(canvas: Canvas) {
        val f = fracao ?: return
        val r = height / 2f
        canvas.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), r, r, trilho)
        if (f > 0f) canvas.drawRoundRect(0f, 0f, maxOf(width * f, height.toFloat()), height.toFloat(), r, r, cheio)
    }
}

/** De qual fatura é o que ele soltou em Fatura. As mesmas perguntas no bloco dos cards e na Lista de gastos. */
internal class PagarFatura(private val tela: Activity) {
    fun perguntar(gastos: List<Gasto>, pagar: (codigo: String) -> Unit) {
        val opcoes = Livro.ler(tela).faturasPara(gastos.map { it.id })
        when (opcoes.size) {
            0 -> tela.startActivity(TelaDigitarFatura.nova(tela, paga = gastos.map { it.id }))
            1 -> confirmar(gastos, opcoes[0], pagar)
            else -> AlertDialog.Builder(tela)
                .setTitle("Pagou qual fatura?")
                .setItems(opcoes.map { "${it.nome}, vence em ${TextosGuardado.curto(it.fatura.vence)}: ${TextosLivre.progresso(it)}" }.toTypedArray()) { _, i -> confirmar(gastos, opcoes[i], pagar) }
                .setNegativeButton("Cancelar", null)
                .show()
        }
    }

    /** Vários de uma vez, ou mais do que falta: ele confirma antes. */
    private fun confirmar(gastos: List<Gasto>, f: SituacaoFatura, pagar: (String) -> Unit) {
        val soma = gastos.sumOf { it.centavos }
        val passa = TextosLivre.passaDoQueFalta(soma, f)
        if (gastos.size == 1 && passa == null) return pagar(f.fatura.codigo)
        AlertDialog.Builder(tela)
            .setTitle(if (gastos.size == 1) "Pagou a fatura do ${f.nome}?" else "Os ${gastos.size} pagaram a fatura do ${f.nome}?")
            .setMessage(listOfNotNull(if (gastos.size == 1) null else "${TextosGastos.reais(soma)} no total. Eles deixam de contar como gasto, porque a fatura já conta.", passa).joinToString("\n\n"))
            .setPositiveButton("Pagou a fatura") { _, _ -> pagar(f.fatura.codigo) }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    companion object {
        /** Depois de guardar. */
        fun frase(ctx: Context, gastos: List<Gasto>, codigo: String): String =
            Livro.ler(ctx).faturas().firstOrNull { it.fatura.codigo == codigo }?.let { TextosLivre.pagou(gastos.sumOf { g -> g.centavos }, it) } ?: "Guardado."
    }
}

/** As faturas dos cartões: quanto já pagou, quanto falta e cada pagamento (pedidos do Isaac, 28/12/2026). */
class TelaFaturas : TelaDeTextos() {
    override fun onResume() {
        super.onResume()
        Livro.acompanharNaTela(this)
        desenhar()
    }

    override fun onPause() {
        super.onPause()
        Envio.pedirSeFalta(this)
    }

    private fun desenhar(): Unit = refazer {
        val livro = Livro.ler(this)
        val hoje = Horas.dia(TelaGastos.agora())
        val faturas = livro.faturas()
        // De cada cartão, as abertas e a última. As outras ficam embaixo, numa linha cada.
        val aVista = faturas.filter { f -> f.aberta || f === faturas.last { it.fatura.cartao == f.fatura.cartao } }
        if (faturas.isEmpty()) texto("Tem cartão de outro banco? Digite a fatura dele uma vez por mês. Ela conta como gasto no mês em que vence, e o Pix que você faz para pagar só dá baixa nela.")
        aVista.forEach { mostrar(it, hoje) }
        botao(if (faturas.isEmpty()) "Digitar a fatura de outro cartão" else "Digitar outra fatura", principal = faturas.isEmpty(), topo = 16) { startActivity(TelaDigitarFatura.nova(this)) }

        val soltos = livro.pagosSemFatura()
        if (soltos.isNotEmpty()) {
            secao("Pagamentos sem fatura")
            texto("A fatura deles foi apagada. Toque para dizer de qual são, ou para tirar.", tamanho = 13f, cor = Cores.TINTA_CLARA)
            soltos.forEach { x -> por(p.par(TextosGuardado.curto(x.dia) + " · Já paguei", TextosGastos.reais(x.centavos)).apply { abrir("escolher a fatura") { escolherFatura(x) } }, 2) }
        }

        secao("Cartão do Itaú")
        val itau = livro.livre(TelaGastos.agora()).itau
        if (itau == null) texto("Você ainda não digitou a fatura do Itaú.") else por(p.par("Falta pagar, com as compras avisadas", TextosGastos.reais(itau)), 9)
        livro.diaDaFaturaDoItau?.let { texto("Vence todo dia $it.", cor = Cores.TINTA_CLARA) }
        botao("Conferir com o Itaú") { startActivity(Intent(this, TelaConferirConta::class.java)) }

        val antigas = faturas - aVista.toSet()
        if (antigas.isNotEmpty()) secao("Faturas anteriores")
        antigas.reversed().forEach { f ->
            por(p.par("${f.nome}, ${TextosGuardado.curto(f.fatura.vence)}", TextosGastos.reais(f.fatura.total)).apply { abrir("ver") { maisOpcoes(f) } }, 9)
            texto(TextosLivre.apoio(f, hoje), tamanho = 13f, cor = Cores.TINTA_CLARA, topo = 2)
        }
    }

    private fun View.abrir(acao: String, aoTocar: () -> Unit) {
        isFocusable = true
        minimumHeight = p.dp(Pecas.TOQUE_DP)
        background = p.tocavel(null)
        p.comFoco(this)
        accessibilityDelegate = Pecas.comoBotao(acao)
        setOnClickListener { aoTocar() }
    }

    private fun mostrar(f: SituacaoFatura, hoje: String) {
        por(p.titulo("Fatura do ${f.nome}"), 14)
        val (pago, de) = TextosLivre.pagoDe(f)
        por(p.coluna().apply {
            setPadding(p.dp(16), p.dp(12), p.dp(16), p.dp(12))
            background = p.moldura(android.graphics.Color.WHITE, 12, Cores.LINHA)
            addView((if (letraGrande) p.coluna() else p.linha()).apply {
                addView(p.rotulo(pago, 24f, forte = true))
                addView(p.rotulo(de, 15f), LinearLayout.LayoutParams(WRAP, WRAP).apply { if (!letraGrande) marginStart = p.dp(6) })
                if (!letraGrande) gravity = android.view.Gravity.BOTTOM
            })
            addView(BarraDaFatura(context, TextosLivre.fracao(f), 10), LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = p.dp(8); bottomMargin = p.dp(8) })
            addView(p.rotulo(TextosLivre.apoio(f, hoje), 15f, Cores.TINTA_CLARA))
            if (f.dentro > 0) addView(p.rotulo("${TextosGastos.reais(f.dentro)} são o resto da anterior.", 13f, Cores.TINTA_CLARA))
            for (i in 0 until childCount) getChildAt(i).importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            contentDescription = "Pagos $pago $de. ${TextosLivre.apoio(f, hoje)}"
        }, 8)
        botao("Mudar o total") { startActivity(TelaDigitarFatura.mudarTotal(this, f.fatura.codigo)) }.contentDescription = "Mudar o total da fatura do ${f.nome}"
        if (f.aberta) botao("Já paguei") { pedirQuanto(f) }.contentDescription = "Já paguei a fatura do ${f.nome}"
        botao("Mais opções") { maisOpcoes(f) }.contentDescription = "Mais opções da fatura do ${f.nome}"
        if (f.pagamentos.isNotEmpty()) texto("Pagamentos", tamanho = 13f, cor = Cores.TINTA_CLARA, topo = 12)
        f.pagamentos.forEach { x ->
            por(p.par(TextosGuardado.curto(x.dia) + " · " + if (x.porFora) "Já paguei" else x.nome, TextosGastos.reais(x.centavos)).apply { abrir("tirar da fatura") { tirar(x) } }, 2)
        }
        if (f.pagamentos.isNotEmpty()) texto("Toque num pagamento para tirar da fatura.", tamanho = 13f, cor = Cores.TINTA_CLARA, topo = 4)
        if (f.aberta && f.pagamentos.isEmpty()) texto("Fez o Pix? Na primeira tela, arraste o card dele para Fatura.", tamanho = 13f, cor = Cores.TINTA_CLARA, topo = 10)
    }

    private fun tirar(x: PagamentoDaFatura) {
        if (!x.porFora && Livro.ler(this).gasto(x.id) == null) return avisar("Este pagamento tem mais de 60 dias. Já não dá para tirar.")
        AlertDialog.Builder(this)
            .setTitle("Tirar ${TextosGastos.reais(x.centavos)} desta fatura?")
            .setMessage(if (x.porFora) "O Já paguei sai, e a fatura volta a contar este valor." else "O Pix volta para os cards, sem categoria, e a fatura volta a contar este valor.")
            .setPositiveButton("Tirar") { _, _ ->
                mudar("Tirado da fatura.") { l -> if (x.porFora) l.tirarJaPaguei(x.id) else l.devolver(x.id) != null }
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun escolherFatura(x: PagamentoPorFora) {
        val faturas = Livro.ler(this).faturas().filter { it.aberta }
        if (faturas.isEmpty()) {
            AlertDialog.Builder(this).setTitle("${TextosGastos.reais(x.centavos)}, sem fatura").setMessage("Digite a fatura certa e volte aqui para dizer que este pagamento é dela. Se o dinheiro não saiu da conta do Itaú, tire.")
                .setPositiveButton("Fechar", null).setNegativeButton("Não saiu, tirar") { _, _ -> mudar("Tirado.") { it.tirarJaPaguei(x.id) } }.show()
            return
        }
        val opcoes = faturas.map { "${it.nome}, vence em ${TextosGuardado.curto(it.fatura.vence)}" } + "O dinheiro não saiu da conta"
        AlertDialog.Builder(this).setTitle("${TextosGastos.reais(x.centavos)} pagaram qual fatura?").setItems(opcoes.toTypedArray()) { _, i ->
            mudar(if (i < faturas.size) "Pago." else "Tirado.") { l -> faturas.getOrNull(i)?.let { l.ligarJaPaguei(x.id, it.fatura.codigo) } ?: l.tirarJaPaguei(x.id) }
        }.setNegativeButton("Cancelar", null).show()
    }

    private fun maisOpcoes(f: SituacaoFatura) {
        val nome = f.nome
        val codigo = f.fatura.codigo
        val opcoes = listOf<Pair<String, () -> Unit>>(
            "Mudar o total" to { startActivity(TelaDigitarFatura.mudarTotal(this, codigo)) },
            "Mudar o vencimento ou a categoria" to { startActivity(TelaDigitarFatura.corrigir(this, codigo)) },
            "Trocar o nome do cartão" to { trocarNome(nome) },
            "Apagar esta fatura" to { confirmarApagar(f) },
            "Não uso mais este cartão" to { mudar("O app não pede mais a fatura do $nome.") { it.encerrarCartao(nome); true } },
        )
        AlertDialog.Builder(this).setTitle("$nome, vence em ${TextosGuardado.curto(f.fatura.vence)}")
            .setItems(opcoes.map { it.first }.toTypedArray()) { _, i -> opcoes[i].second() }
            .setNegativeButton("Fechar", null).show()
    }

    private fun caixa(c: EditText) = LinearLayout(this).apply { setPadding(p.dp(20), p.dp(8), p.dp(20), 0); addView(c, LinearLayout.LayoutParams(MATCH, WRAP)) }

    private fun trocarNome(nome: String) {
        val c = EditText(this).apply { setText(nome); isSingleLine = true; filters = arrayOf(android.text.InputFilter.LengthFilter(LivroCategorias.TAMANHO_CARTAO)); setSelection(text.length) }
        AlertDialog.Builder(this).setTitle("Nome do cartão").setMessage("Só o nome muda. As faturas e os pagamentos ficam. Ele não sai do celular.").setView(caixa(c))
            .setPositiveButton("Guardar") { _, _ ->
                val novo = c.text.toString()
                if (novo.isBlank()) avisar("O nome não pode ficar vazio.") else mudar("Nome trocado.", "Outro cartão já tem este nome.") { it.renomearCartao(nome, novo) }
            }
            .setNegativeButton("Cancelar", null).show()
    }

    private fun confirmarApagar(f: SituacaoFatura) {
        val daConta = Livro.ler(this).saiuPorFora(f.fatura.codigo)
        AlertDialog.Builder(this).setTitle("Apagar a fatura do ${f.nome}?")
            .setMessage("Use só se ela não existe. Ela sai dos gastos, e os Pix que a pagaram voltam para os cards. Se o valor mudou, toque em Mudar o total.")
            .setPositiveButton("Apagar") { _, _ -> if (daConta == 0L) apagar(f, true) else perguntarSeSaiu(f, daConta) }
            .setNegativeButton("Cancelar", null).show()
    }

    /** O dinheiro do "Já paguei" não volta sozinho para a conta: ele diz se saiu mesmo. */
    private fun perguntarSeSaiu(f: SituacaoFatura, centavos: Long) {
        AlertDialog.Builder(this).setTitle("Os ${TextosGastos.reais(centavos)} saíram mesmo do Itaú?")
            .setMessage("Você marcou Já paguei nesta fatura. Se saíram, eles continuam fora da conta, e ficam em Pagamentos sem fatura até você digitar a certa.")
            .setPositiveButton("Saíram") { _, _ -> apagar(f, true) }
            .setNegativeButton("Não saíram") { _, _ -> apagar(f, false) }
            .setNeutralButton("Cancelar", null).show()
    }

    private fun apagar(f: SituacaoFatura, saiuDaConta: Boolean) {
        mudar("Fatura apagada.") { it.apagarFatura(f.fatura.codigo, saiuDaConta) }
    }

    // ---------- já paguei ----------

    private fun pedirQuanto(f: SituacaoFatura) {
        val c = EditText(this).apply { setText(paraCampo(f.falta)); keyListener = android.text.method.DigitsKeyListener.getInstance("0123456789.,"); isSingleLine = true; setSelection(text.length) }
        AlertDialog.Builder(this).setTitle("Quanto você pagou?")
            .setMessage("Use quando o Pix ou o boleto não virou card. Se virou, arraste o card para Fatura.").setView(caixa(c))
            .setPositiveButton("Escolher o dia") { _, _ ->
                val centavos = Dinheiro.ler(c.text.toString())
                if (centavos == null) avisar("Não entendi o valor. Escreva como 2.900,00.") else pedirDia(f, centavos)
            }
            .setNegativeButton("Cancelar", null).show()
    }

    private fun pedirDia(f: SituacaoFatura, centavos: Long) {
        val hoje = LocalDate.parse(Horas.dia(TelaGastos.agora()))
        DatePickerDialog(this, { _, a, m, d -> perguntarDeOnde(f.fatura.codigo, centavos, LocalDate.of(a, m + 1, d)) }, hoje.year, hoje.monthValue - 1, hoje.dayOfMonth).apply {
            datePicker.maxDate = TelaGastos.agora()
            show()
        }
    }

    internal fun perguntarDeOnde(codigo: String, centavos: Long, dia: LocalDate) {
        AlertDialog.Builder(this).setTitle("O dinheiro saiu da conta do Itaú?")
            .setItems(arrayOf("Saiu do Itaú", "Não, saiu de outro lugar")) { _, i ->
                mudar("Anotado.") { it.jaPaguei(codigo, dia.toString(), centavos, saiuDaConta = i == 0, TelaGastos.agora()) != null }
            }
            .setNegativeButton("Cancelar", null).show()
    }

    private fun mudar(deu: String, naoDeu: String = "Isto mudou. Confira de novo.", acao: (LivroCategorias) -> Boolean) {
        avisar(when (Livro.tentar(this, acao)) { null -> Livro.SEM_GRAVAR; true -> deu; false -> naoDeu })
        Envio.pedirSeFalta(this)
        desenhar()
    }

    private fun avisar(t: String) = Toast.makeText(this, t, Toast.LENGTH_SHORT).show()
}

/** Digitar a fatura de um cartão de outro banco, uma vez por mês, ou mudar uma que já está no app. */
class TelaDigitarFatura : TelaDeTextos() {
    private var codigo: String? = null
    private var soTotal = false
    /** Os Pix que ele soltou em Fatura quando não havia nenhuma: pagam esta. */
    private var paga: List<String> = emptyList()
    private var cartao: String? = null
    private var vence: String? = null
    private var categoria = "Compras"
    /** O resto da anterior está dentro do total? Null: ele ainda não respondeu. */
    private var comResto: Boolean? = null

    private lateinit var total: EditText
    private var nome: EditText? = null
    private lateinit var guardar: Button
    private lateinit var aviso: View
    private var texto = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        codigo = intent.getStringExtra(CODIGO)
        soTotal = intent.getBooleanExtra(SO_TOTAL, false)
        if (soTotal) setTitle(R.string.nome_mudar_total)
        super.onCreate(savedInstanceState)
        paga = intent.getStringArrayListExtra(PAGA).orEmpty()
        val livro = Livro.ler(this)
        val velha = livro.faturas().firstOrNull { it.fatura.codigo == codigo }
        if (codigo != null && velha == null) return finish()
        val ultima = velha ?: livro.faturas().lastOrNull { intent.getStringExtra(CARTAO).let { c -> if (c == null) it.nome in livro.cartoesEmUso else it.nome == c } }
        cartao = ultima?.nome ?: livro.cartoesEmUso.lastOrNull()
        categoria = ultima?.fatura?.categoria ?: categoria
        vence = velha?.fatura?.vence ?: ultima?.let { LocalDate.parse(it.fatura.vence).plusMonths(1).toString() }
        comResto = velha?.fatura?.comResto
        savedInstanceState?.let { s ->
            cartao = s.getString(CARTAO); vence = s.getString(VENCE); categoria = s.getString(CATEGORIA) ?: categoria
            comResto = if (s.containsKey(RESTO)) s.getBoolean(RESTO) else null
        }
        montar(velha)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(CARTAO, cartao); outState.putString(VENCE, vence); outState.putString(CATEGORIA, categoria)
        comResto?.let { outState.putBoolean(RESTO, it) }
    }

    /** Redesenha com o que ele já digitou: escolher o dia ou o cartão muda as perguntas de baixo. */
    private fun remontar() {
        val t = total.text.toString()
        val n = nome?.text?.toString()
        refazer { montar(Livro.ler(this).faturas().firstOrNull { it.fatura.codigo == codigo }) }
        total.setText(t)
        n?.let { nome?.setText(it) }
        conferir()
    }

    private fun montar(velha: SituacaoFatura?) {
        nome = null
        // Com esta tela aberta, ele pode ter apagado a categoria: vale para onde ela foi.
        categoria = Livro.ler(this).destinoDe(categoria)
        if (soTotal && velha != null) {
            texto("Fatura do ${velha.nome}, vence em ${TextosGuardado.curto(velha.fatura.vence)}. Os pagamentos ficam como estão.")
            total = campo(R.id.campo_total, "Total da fatura agora", "R$ 0,00", aoMudar = ::conferir)
            if (total.text.isEmpty()) total.setText(paraCampo(velha.fatura.total))
        } else {
            if (codigo == null) escolherCartao()
            total = campo(R.id.campo_total, "Total da fatura", "R$ 0,00", aoMudar = ::conferir)
            if (velha != null && total.text.isEmpty()) total.setText(paraCampo(velha.fatura.total))
            rotulado("Vence em", vence?.let { TextosGuardado.curto(it) + "/" + it.take(4) } ?: "Escolher o dia", ::pedirVencimento)
            rotulado("Conta como gasto em", Livro.ler(this).nomeDa(categoria), ::pedirCategoria)
            perguntarResto()
        }
        aviso = p.rotulo("", 15f, Cores.TINTA_CLARA).apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        por(aviso, 10)
        guardar = botao("Guardar", principal = true, topo = 12) { salvar() }
        botao("Cancelar") { finish() }
        texto = ""
        conferir()
    }

    private fun rotulado(nome: String, valor: String, acao: () -> Unit) {
        por(p.rotulo(nome, 13f, Cores.TINTA_CLARA).apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }, 14)
        botao(valor, topo = 4) { acao() }.contentDescription = "$nome: $valor. Mudar"
    }

    private fun escolherCartao() {
        val cartoes = Livro.ler(this).cartoes
        val c = cartao
        if (c != null && c in cartoes) rotulado("Cartão", c) {
            AlertDialog.Builder(this).setTitle("De qual cartão?").setItems((cartoes + "Outro cartão").toTypedArray()) { _, i ->
                cartao = cartoes.getOrNull(i)
                comResto = null
                Livro.ler(this).faturas().lastOrNull { it.nome == cartao }?.let { vence = LocalDate.parse(it.fatura.vence).plusMonths(1).toString(); categoria = it.fatura.categoria }
                remontar()
            }.setNegativeButton("Cancelar", null).show()
        } else {
            nome = campo(R.id.campo_cartao, "Nome do cartão, como você quiser", "Nome do cartão", topo = 8, dinheiro = false, aoMudar = ::conferir)
                .apply { filters = arrayOf(android.text.InputFilter.LengthFilter(LivroCategorias.TAMANHO_CARTAO)) }
            texto("O nome fica só no celular.", tamanho = 13f, cor = Cores.TINTA_CLARA)
        }
    }

    private fun nomeLido() = nome?.text?.toString()?.trim() ?: cartao.orEmpty()
    private fun anterior(): SituacaoFatura? = vence?.let { Livro.ler(this).anteriorComResto(codigo, nomeLido(), it) }

    /** Sem saber, o resto contaria duas vezes ou nenhuma: ele responde. */
    private fun perguntarResto() {
        val a = anterior() ?: return
        texto("Faltou pagar ${TextosGastos.reais(a.resto)} da que ${if (a.fatura.vence < Horas.dia(TelaGastos.agora())) "venceu" else "vence"} em ${TextosGuardado.curto(a.fatura.vence)}. Esse resto já está dentro do total novo?", topo = 14)
        por(RadioGroup(this).apply {
            listOf(true to "Sim, está no total", false to "Não, vou pagar separado").forEach { (sim, t) ->
                addView(RadioButton(context).apply { id = View.generateViewId(); text = t; textSize = 15f; setTextColor(Cores.TINTA); minHeight = p.dp(Pecas.TOQUE_DP); isChecked = comResto == sim; setOnClickListener { comResto = sim; conferir() } })
            }
        }, 4)
    }

    private fun conferir() {
        if (!::guardar.isInitialized) return
        val lido = Dinheiro.ler(total.text.toString())
        val pago = Livro.ler(this).faturas().firstOrNull { it.fatura.codigo == codigo }?.pago ?: 0
        val livro = Livro.ler(this)
        // Com o nome ainda sendo escrito, a pergunta do resto só aparece ao guardar.
        val precisaResto = !soTotal && nome == null && anterior() != null && comResto == null
        val noDia = if (soTotal) null else vence?.let { livro.faturaNoDia(nomeLido(), it) }?.takeIf { it.fatura.codigo != codigo }
        val falta = when {
            lido == null -> null
            soTotal -> null
            nomeLido().isEmpty() -> "Falta o nome do cartão."
            vence == null -> "Falta o dia em que ela vence."
            codigo != null && noDia != null -> "O ${noDia.nome} já tem uma fatura que vence neste dia."
            precisaResto -> "Falta dizer se o resto da anterior está dentro do total."
            else -> null
        }
        guardar.isEnabled = lido != null && falta == null
        val frase = when {
            falta != null -> falta
            lido != null && noDia != null -> "Esta fatura já está no app, com ${TextosGastos.reais(noDia.fatura.total)}. Guardar troca o total dela."
            lido == null && total.text.isNotBlank() -> "Escreva o total como 2.900,00."
            lido == null -> ""
            pago > lido -> "Você já pagou ${TextosGastos.reais(pago)}: a fatura fica paga, com ${TextosGastos.reais(pago - lido)} a mais."
            pago > 0 -> "Você já pagou ${TextosGastos.reais(pago)}. Vai faltar ${TextosGastos.reais(lido - pago)}."
            else -> ""
        }
        if (frase != texto) { texto = frase; (aviso as android.widget.TextView).text = frase }
    }

    private fun pedirVencimento() {
        val d = LocalDate.parse(vence ?: Horas.dia(TelaGastos.agora()))
        DatePickerDialog(this, { _, a, m, dia -> escolherVencimento(LocalDate.of(a, m + 1, dia)) }, d.year, d.monthValue - 1, d.dayOfMonth).show()
    }

    internal fun escolherVencimento(d: LocalDate) { vence = d.toString(); remontar() }

    private fun pedirCategoria() {
        val livro = Livro.ler(this)
        val saidas = livro.saidas
        AlertDialog.Builder(this).setTitle("Conta como gasto em").setItems(saidas.map { livro.nomeDa(it) }.toTypedArray()) { _, i -> categoria = saidas[i]; remontar() }.setNegativeButton("Cancelar", null).show()
    }

    private fun salvar() {
        val centavos = Dinheiro.ler(total.text.toString()) ?: return
        val livro = Livro.ler(this)
        val velha = livro.faturas().firstOrNull { it.fatura.codigo == codigo }
        // Um nome digitado que já é de um cartão continua sendo esse cartão, e o resto dele também precisa de resposta.
        if (!soTotal && comResto == null) anterior()?.let { cartao = it.nome; nome = null; return remontar() }
        val feito = Livro.tentar(this) { l ->
            val c = if (soTotal && velha != null) l.guardarFatura(codigo, velha.nome, velha.fatura.vence, centavos, velha.fatura.comResto, velha.fatura.categoria, TelaGastos.agora())
            else l.guardarFatura(codigo, nomeLido(), vence!!, centavos, comResto == true && (codigo != null || anterior() != null), l.destinoDe(categoria), TelaGastos.agora())
            if (c != null && paga.isNotEmpty()) l.pagarFatura(paga, c)
            listOfNotNull(c)
        }
        val c = feito?.firstOrNull() ?: return Toast.makeText(this, if (feito == null) Livro.SEM_GRAVAR else "Confira o que você digitou.", Toast.LENGTH_LONG).show()
        Envio.pedirSeFalta(this)
        if (codigo != null) return finish()
        oferecerPix(c)
    }

    /** Ele pode ter pagado antes de digitar: o Pix está noutra categoria, ou num card. */
    private fun oferecerPix(codigo: String) {
        val livro = Livro.ler(this)
        val pix = if (paga.isEmpty()) livro.podemSerDaFatura(codigo).take(PIX_NA_LISTA) else emptyList()
        // Os "Já paguei" de uma fatura que ele apagou.
        val soltos = livro.pagosSemFatura(livro.faturas().first { it.fatura.codigo == codigo }.fatura.vence)
        if (pix.isEmpty() && soltos.isEmpty()) return finish()
        val nomes = pix.map { TextosGastos.reais(it.centavos) + " · " + it.nome + " · " + Horas.nomeDoDia(it.ms, TelaGastos.agora()) } +
            soltos.map { TextosGastos.reais(it.centavos) + " · Já paguei · " + TextosGuardado.curto(it.dia) }
        val marcados = BooleanArray(nomes.size)
        AlertDialog.Builder(this).setTitle("Algum destes já pagou esta fatura?")
            .setMultiChoiceItems(nomes.toTypedArray(), marcados) { _, i, sim -> marcados[i] = sim }
            .setPositiveButton("Continuar") { _, _ ->
                val ids = pix.filterIndexed { i, _ -> marcados[i] }.map { it.id }
                val ligar = soltos.filterIndexed { i, _ -> marcados[pix.size + i] }.map { it.id }
                if (ids.isNotEmpty() || ligar.isNotEmpty()) {
                    val feito = Livro.tentar(this) { l -> ligar.forEach { l.ligarJaPaguei(it, codigo) }; if (ids.isNotEmpty()) l.pagarFatura(ids, codigo); true }
                    if (feito == null) Toast.makeText(this, Livro.SEM_GRAVAR, Toast.LENGTH_LONG).show()
                    Envio.pedirSeFalta(this)
                }
                finish()
            }
            .setNegativeButton("Nenhum") { _, _ -> finish() }
            .setOnCancelListener { finish() }
            .show()
    }

    companion object {
        private const val CODIGO = "codigo"
        private const val SO_TOTAL = "so-total"
        private const val PAGA = "paga"
        private const val CARTAO = "cartao"
        private const val VENCE = "vence"
        private const val CATEGORIA = "categoria"
        private const val RESTO = "resto"
        private const val PIX_NA_LISTA = 12

        fun nova(ctx: Context, cartao: String? = null, paga: List<String> = emptyList()): Intent =
            Intent(ctx, TelaDigitarFatura::class.java).putExtra(CARTAO, cartao).putStringArrayListExtra(PAGA, ArrayList(paga))
        fun corrigir(ctx: Context, codigo: String): Intent = Intent(ctx, TelaDigitarFatura::class.java).putExtra(CODIGO, codigo)
        fun mudarTotal(ctx: Context, codigo: String): Intent = corrigir(ctx, codigo).putExtra(SO_TOTAL, true)
    }
}
