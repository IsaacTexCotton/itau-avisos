package app.itauavisos

import android.app.AlertDialog
import android.app.DatePickerDialog
import android.content.Context
import android.content.Intent
import android.text.method.DigitsKeyListener
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import app.itauavisos.core.Dinheiro
import app.itauavisos.core.Gasto
import app.itauavisos.core.Horas
import app.itauavisos.core.LivroCategorias
import app.itauavisos.core.Lugar
import app.itauavisos.core.Mudanca
import app.itauavisos.core.NomeDoLugar
import app.itauavisos.core.Origem
import app.itauavisos.core.PodeDesfazer
import app.itauavisos.core.TextosDosCards
import app.itauavisos.core.TextosGastos
import java.io.IOException
import java.security.SecureRandom
import java.time.LocalDate

/**
 * Lista de gastos: os últimos 60 dias (e o que entrou por um extrato), por dia, com a categoria de cada um. Aqui se confere o que o app pôs sozinho e se corrige
 * qualquer um: só aquele, aquele e os próximos do mesmo lugar, ou "perguntar sempre" para o lugar que vende de tudo.
 */
class TelaLista : TelaDeTextos() {
    /** Um extrato traz centenas de gastos: montar todos de uma vez deixaria a tela lenta. */
    private var mostrando = DE_CADA_VEZ
    private val correcao = CorrecaoDeGasto(this, mudar = ::corrigir)
    /** A linha que abriu a janela de categoria: o leitor de tela volta para ela. */
    private var tocada = -1
    /** Voltou de apagar: o leitor de tela começa pela frase do Desfazer. */
    private var contarQueApagou = false

    override fun onResume() {
        super.onResume()
        Livro.acompanharNaTela(this)
        desenhar()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        contarQueApagou = intent.getBooleanExtra(APAGOU, false)
    }

    override fun onPause() {
        super.onPause()
        Perguntas.arrumar(this)
        Envio.pedirSeFalta(this)
    }

    private fun desenhar() {
        refazer(tocada) { montar() }
        tocada = -1
    }

    private fun montar() {
        val livro = Livro.ler(this)
        val agora = TelaGastos.agora()
        explicarErroEscolhas(livro.erro)?.let { por(p.recado(it), 8) }
        livro.podeDesfazer(agora)?.let { mostrarDesfazer(it) }
        texto("Toque num gasto para trocar a categoria.")
        val lugares = livro.lugares
        botao(if (lugares.isEmpty()) "Lugares que o app lembra: nenhum ainda" else "Lugares que o app lembra (${lugares.size})") { mostrarLugares() }
            .isEnabled = lugares.isNotEmpty()
        botao("O salário caiu e o Itaú não avisou") { pedirSalario() }
        botao("Colocar o extrato (PDF)") { startActivity(Intent(this, TelaExtrato::class.java)) }
        botao(getString(R.string.nome_apagar)) { startActivity(Intent(this, TelaApagar::class.java)) }

        val todos = livro.todos
        if (todos.isEmpty()) texto("Ainda não há gastos aqui. Eles aparecem quando o Itaú avisar.", 15f, topo = 16)
        todos.take(mostrando).groupBy { Horas.dia(it.ms) }.values.forEach { doDia ->
            subtitulo(Horas.nomeDoDia(doDia.first().ms, agora).replaceFirstChar { it.uppercase() }, 17f, topo = 18)
            doDia.forEach { linhaDoGasto(it, livro::nomeDa) }
        }
        if (todos.size > mostrando) botao("Mostrar mais antigos (${todos.size - mostrando})") { mostrando += DE_CADA_VEZ; desenhar() }
    }

    private fun linhaDoGasto(g: Gasto, nomeDa: (String) -> String) {
        val situacao = listOf(g.tipo, situacao(g, nomeDa)).filter { it.isNotEmpty() }.joinToString(" · ").replaceFirstChar { it.uppercase() }
        val valor = (if (g.entrou) "+ " else "") + TextosGastos.reais(g.centavos)
        val nomes = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(p.rotulo(g.nome, 15f))
            addView(p.rotulo(situacao, 13f, if (g.categoria.isEmpty()) Cores.VINHO else Cores.TINTA_CLARA))
        }
        val linha = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = p.dp(56)
            setPadding(0, p.dp(6), 0, p.dp(6))
            isFocusable = true
            addView(nomes, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = p.dp(10) })
            addView(p.rotulo(valor, 15f, forte = true))
            background = p.tocavel(null)
            p.comFoco(this)
            contentDescription = "$valor, ${g.nome}, $situacao"
            accessibilityDelegate = Pecas.comoBotao("trocar a categoria")
            nomes.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            getChildAt(1).importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            setOnClickListener { tocada = conteudo.indexOfChild(this); correcao.abrir(g) }
        }
        conteudo.addView(linha)
        conteudo.addView(View(this).apply { setBackgroundColor(Cores.LINHA) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, p.dp(1)))
    }

    private fun situacao(g: Gasto, nomeDa: (String) -> String): String = when {
        g.categoria.isEmpty() && g.segue.isNotEmpty() -> "Acompanha a compra, que está sem categoria"
        g.categoria.isEmpty() -> "Sem categoria"
        else -> nomeDa(g.categoria) +
            (if (g.reembolsoDe.isNotEmpty()) " de ${nomeDa(g.reembolsoDe)}" else "") +
            when {
                g.segue.isNotEmpty() -> " · acompanha a compra"
                g.grupo -> " · junto com os outros"
                g.origem == Origem.APP -> " · posta pelo app"
                else -> ""
            }
    }

    // ---------- desfazer o que apagou ----------

    /** Fica no alto da tela até vencer o prazo: apagar centenas de gastos não pode depender de uma mensagem que some. */
    private fun mostrarDesfazer(d: PodeDesfazer) {
        val quantos = if (d.quantos == 0) "Você apagou o que tinha digitado." else if (d.quantos == 1) "Você apagou 1 gasto." else "Você apagou ${d.quantos} gastos."
        val frase = p.recado("$quantos Dá para desfazer até ${diaEHora(d.ateMs)}.").apply { isFocusable = true }
        por(frase, 8)
        if (contarQueApagou) {
            contarQueApagou = false
            conteudo.post { frase.performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null) }
        }
        botao("Desfazer", principal = true) {
            aviso(try {
                val agora = TelaGastos.agora()
                val antes = Livro.ler(this)
                val n = Livro.desfazerApagar(this, agora)
                if (antes.podeDesfazer(agora) == null) "O prazo para desfazer acabou."
                else if (n == 0) (if (antes.guardado(agora).valor == null && antes.livre(agora).digitado == null) "O que você tinha digitado voltou." else "O que você digitou depois continua valendo.")
                else if (n == 1) "1 gasto voltou." else "$n gastos voltaram."
            } catch (e: IOException) { Livro.SEM_GRAVAR })
            desenhar()
        }
        botao("Apagar de vez agora") { confirmarDeVez() }
    }

    private fun confirmarDeVez() {
        AlertDialog.Builder(this)
            .setTitle("Apagar a cópia do Desfazer?")
            .setMessage(if (Livro.ler(this).podeDesfazer(TelaGastos.agora())?.quantos == 0) "O saldo, as faturas e o valor do Guardado que você apagou não voltam mais." else "Os gastos que você apagou não voltam mais.")
            .setPositiveButton("Apagar de vez") { _, _ ->
                aviso(try { Livro.apagarDeVez(this, TelaGastos.agora()); "Apagado de vez." } catch (e: IOException) { Livro.SEM_GRAVAR })
                desenhar()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    // ---------- lugares lembrados ----------

    private fun mostrarLugares() {
        val livro = Livro.ler(this)
        val lugares = livro.lugares
        if (lugares.isEmpty()) return
        AlertDialog.Builder(this)
            .setTitle("Toque num lugar para o app esquecer")
            .setItems(lugares.map { nomeDoLugar(it, livro::nomeDa) }.toTypedArray()) { _, i -> confirmarEsquecer(lugares[i]) }
            .setNegativeButton("Fechar", null)
            .show()
    }

    private fun nomeDoLugar(l: Lugar, nomeDa: (String) -> String) = NomeDoLugar.bonito(l.nome) + ": " + if (l.sempre) "pergunta sempre" else nomeDa(l.categoria)

    private fun confirmarEsquecer(l: Lugar) {
        AlertDialog.Builder(this)
            .setTitle("Esquecer ${NomeDoLugar.bonito(l.nome)}?")
            .setMessage("O próximo gasto neste lugar vai perguntar a categoria. Os que já estão guardados não mudam.")
            .setPositiveButton("Esquecer") { _, _ -> mudar { it.esquecer(l.chave); "Esquecido." } }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    // ---------- salário que o Itaú não avisou ----------

    private fun pedirSalario() {
        val campo = EditText(this).apply {
            hint = "Valor, por exemplo 2.900,00"
            keyListener = DigitsKeyListener.getInstance("0123456789.,")
            isSingleLine = true
        }
        val caixa = LinearLayout(this).apply {
            setPadding(p.dp(20), p.dp(8), p.dp(20), 0)
            addView(campo, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        AlertDialog.Builder(this)
            .setTitle("Quanto caiu de salário?")
            .setMessage("Use só quando o aviso não chegou. Se chegou, marque o aviso como Salário.")
            .setView(caixa)
            .setPositiveButton("Escolher o dia") { _, _ ->
                val centavos = Dinheiro.ler(campo.text.toString())
                if (centavos == null) aviso("Não entendi o valor. Escreva como 2.900,00.") else pedirDiaDoSalario(centavos)
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun pedirDiaDoSalario(centavos: Long) {
        val hoje = LocalDate.parse(Horas.dia(TelaGastos.agora()))
        DatePickerDialog(this, { _, ano, mes, dia -> guardarSalario(centavos, LocalDate.of(ano, mes + 1, dia)) }, hoje.year, hoje.monthValue - 1, hoje.dayOfMonth).apply {
            datePicker.maxDate = System.currentTimeMillis()
            show()
        }
    }

    internal fun guardarSalario(centavos: Long, dia: LocalDate) {
        val id = ByteArray(32).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
        val meioDia = Horas.inicioDoDia(dia.toString()) + MEIO_DIA_MS
        // Se hoje ainda não é meio-dia, a hora de agora: o script não aceita um salário no futuro.
        mudar { if (it.lancarSalario(id, centavos, minOf(meioDia, TelaGastos.agora()))) "Salário guardado." else null }
    }

    // ---------- miudezas ----------

    private fun corrigir(frase: (Mudanca) -> String, acao: (LivroCategorias) -> Mudanca?) {
        var feita: Mudanca? = null
        mudar { l -> acao(l)?.also { feita = it }?.let(frase) }
        feita?.let { f -> OutrasDevolucoes(this).perguntar(f) { ids -> mudar { l -> l.passarParaDivisao(ids)?.let(TextosDosCards::passaram) } } }
    }

    /** A ação devolve a frase do que mudou, ou null se o gasto já não aceita a mudança. */
    private fun mudar(acao: (LivroCategorias) -> String?) {
        val feito = Livro.tentar(this) { listOfNotNull(acao(it)) }
        aviso(if (feito == null) Livro.SEM_GRAVAR else feito.firstOrNull() ?: "Este gasto mudou. Confira de novo.")
        desenhar()
    }

    private fun aviso(t: String) = Toast.makeText(this, t, Toast.LENGTH_SHORT).show()

    companion object {
        private const val APAGOU = "apagou"

        /** A lista que já está aberta por baixo, com a frase do Desfazer em foco. */
        fun depoisDeApagar(ctx: Context): Intent = Intent(ctx, TelaLista::class.java).putExtra(APAGOU, true)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)

        /** "30/12, às 20h15": o prazo do Desfazer. */
        internal fun diaEHora(ms: Long): String {
            val m = Horas.minutoDoDia(ms)
            return Horas.dia(ms).let { it.substring(8, 10) + "/" + it.substring(5, 7) } + ", às ${m / 60}h" + if (m % 60 == 0) "" else "%02d".format(m % 60)
        }

        private const val DE_CADA_VEZ = 100
        private const val MEIO_DIA_MS = 12 * 3_600_000L
    }
}

/** O que dizer quando o script não aceitou as escolhas. Null quando não há nada para o Isaac fazer: elas vão sozinhas. */
internal fun explicarErroEscolhas(codigo: String): String? = when (codigo) {
    // O script antigo não conhece o pedido das escolhas.
    "formato_invalido" -> "Suas escolhas estão guardadas no celular, mas o script publicado ainda não sabe recebê-las. Publique o script 0.11.0 e elas vão sozinhas."
    "chave_invalida", "chave_ilegivel" -> "Suas escolhas estão guardadas no celular, mas o script recusou a chave. Em Verificações, cole a chave de novo e toque em Salvar."
    "sem_planilha" -> "Suas escolhas estão guardadas no celular, mas o script não está ligado a uma planilha."
    else -> null
}
