package app.itauavisos

import android.app.Activity
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.text.method.DigitsKeyListener
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import app.itauavisos.core.Categorias
import app.itauavisos.core.Dinheiro
import app.itauavisos.core.Gasto
import app.itauavisos.core.Horas
import app.itauavisos.core.LivroCategorias
import app.itauavisos.core.Lugar
import app.itauavisos.core.Origem
import app.itauavisos.core.TextosGastos
import java.security.SecureRandom
import java.time.LocalDate

/**
 * Lista de gastos: os últimos 60 dias (e o que entrou por um extrato), por dia, com a categoria de cada um. Aqui se confere o que o app pôs sozinho e se corrige
 * qualquer um: só aquele, aquele e os próximos do mesmo lugar, ou "perguntar sempre" para o lugar que vende de tudo.
 */
class TelaLista : Activity() {
    private lateinit var conteudo: LinearLayout
    /** Um extrato traz centenas de gastos: montar todos de uma vez deixaria a tela lenta. */
    private var mostrando = DE_CADA_VEZ
    private val correcao = CorrecaoDeGasto(this, ::mudar)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        conteudo = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = dp(16)
            setPadding(p, p, p, p)
        }
        setContentView(ScrollView(this).apply {
            fitsSystemWindows = true
            addView(conteudo)
        })
    }

    override fun onResume() {
        super.onResume()
        Livro.acompanharNaTela(this)
        desenhar()
    }

    override fun onPause() {
        super.onPause()
        Perguntas.arrumar(this)
        Envio.pedirSeFalta(this)
    }

    private fun desenhar() {
        val livro = Livro.ler(this)
        val agora = TelaGastos.agora()
        conteudo.removeAllViews()
        explicarErroEscolhas(livro.erro)?.let { destaque(it) }
        texto("Toque num gasto para trocar a categoria.", 15f)
        val lugares = livro.lugares
        botao(if (lugares.isEmpty()) "Lugares que o app lembra: nenhum ainda" else "Lugares que o app lembra (${lugares.size})") { mostrarLugares() }
            .isEnabled = lugares.isNotEmpty()
        botao("O salário caiu e o Itaú não avisou") { pedirSalario() }
        botao("Colocar o extrato (PDF)") { startActivity(Intent(this, TelaExtrato::class.java)) }

        val todos = livro.todos
        if (todos.isEmpty()) texto("Ainda não há gastos aqui. Eles aparecem quando o Itaú avisar.", 15f, topo = dp(16))
        todos.take(mostrando).groupBy { Horas.dia(it.ms) }.values.forEach { doDia ->
            texto(Horas.nomeDoDia(doDia.first().ms, agora).replaceFirstChar { it.uppercase() }, 16f, forte = true, topo = dp(18)).also {
                if (android.os.Build.VERSION.SDK_INT >= 28) it.isAccessibilityHeading = true
            }
            doDia.forEach { linhaDoGasto(it) }
        }
        if (todos.size > mostrando) botao("Mostrar mais antigos (${todos.size - mostrando})") { mostrando += DE_CADA_VEZ; desenhar() }
    }

    private fun linhaDoGasto(g: Gasto) {
        val situacao = situacao(g)
        val valor = (if (g.entrou) "+ " else "") + TextosGastos.reais(g.centavos)
        val nomes = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(rotulo(g.resumo, 15f))
            addView(rotulo(situacao, 14f, if (g.categoria.isEmpty()) CoresGastos.VERMELHO else CoresGastos.CINZA_TEXTO))
        }
        val linha = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(56)
            setPadding(0, dp(6), 0, dp(6))
            isFocusable = true
            addView(nomes, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(10) })
            addView(rotulo(valor, 15f, forte = true))
            contentDescription = "$valor, ${g.resumo}, $situacao. Trocar a categoria."
            nomes.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            getChildAt(1).importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            setOnClickListener { correcao.abrir(g) }
        }
        conteudo.addView(linha)
        conteudo.addView(View(this).apply { setBackgroundColor(CoresGastos.GRADE) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)))
    }

    private fun situacao(g: Gasto): String = when {
        g.categoria.isEmpty() && g.segue.isNotEmpty() -> "Acompanha a compra, que está sem categoria"
        g.categoria.isEmpty() -> "Sem categoria"
        else -> Categorias.rotulo(g.categoria) +
            (if (g.reembolsoDe.isNotEmpty()) " de ${g.reembolsoDe}" else "") +
            when {
                g.segue.isNotEmpty() -> " · acompanha a compra"
                g.origem == Origem.APP -> " · posta pelo app"
                else -> ""
            }
    }

    // ---------- lugares lembrados ----------

    private fun mostrarLugares() {
        val lugares = Livro.ler(this).lugares
        if (lugares.isEmpty()) return
        AlertDialog.Builder(this)
            .setTitle("Toque num lugar para o app esquecer")
            .setItems(lugares.map { nomeDoLugar(it) }.toTypedArray()) { _, i -> confirmarEsquecer(lugares[i]) }
            .setNegativeButton("Fechar", null)
            .show()
    }

    private fun nomeDoLugar(l: Lugar) = l.nome + ": " + if (l.sempre) "pergunta sempre" else Categorias.rotulo(l.categoria)

    private fun confirmarEsquecer(l: Lugar) {
        AlertDialog.Builder(this)
            .setTitle("Esquecer ${l.nome}?")
            .setMessage("O próximo gasto neste lugar vai perguntar a categoria. Os que já estão guardados não mudam.")
            .setPositiveButton("Esquecer") { _, _ -> mudar("Esquecido.") { it.esquecer(l.chave); true } }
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
            setPadding(dp(20), dp(8), dp(20), 0)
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
        mudar("Salário guardado.") { it.lancarSalario(id, centavos, minOf(meioDia, TelaGastos.agora())) }
    }

    // ---------- miudezas ----------

    private fun mudar(certo: String, acao: (LivroCategorias) -> Boolean) {
        aviso(when (Livro.tentar(this, acao)) {
            true -> certo
            false -> "Este gasto mudou. Confira de novo."
            null -> Livro.SEM_GRAVAR
        })
        desenhar()
    }

    private fun aviso(t: String) = Toast.makeText(this, t, Toast.LENGTH_SHORT).show()

    private fun destaque(t: String) = texto(t, 15f, forte = true).apply {
        setBackgroundColor(CoresGastos.AMARELO)
        val p = dp(10)
        setPadding(p, p, p, p)
    }

    private fun texto(t: String, tamanho: Float, forte: Boolean = false, topo: Int = dp(6)): TextView =
        rotulo(t, tamanho, forte = forte).apply { setPadding(0, topo, 0, dp(2)) }.also { conteudo.addView(it) }

    private fun rotulo(t: String, tamanho: Float, cor: Int = CoresGastos.TINTA, forte: Boolean = false) = TextView(this).apply {
        text = t
        textSize = tamanho
        setTextColor(cor)
        if (forte) setTypeface(typeface, Typeface.BOLD)
    }

    private fun botao(t: String, acao: () -> Unit): Button = Button(this).apply {
        text = t
        isAllCaps = false
        setOnClickListener { acao() }
    }.also { conteudo.addView(it) }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    companion object {
        private const val DE_CADA_VEZ = 100
        private const val MEIO_DIA_MS = 12 * 3_600_000L
    }
}

/** O que dizer quando o script não aceitou as escolhas. Null quando não há nada para o Isaac fazer: elas vão sozinhas. */
internal fun explicarErroEscolhas(codigo: String): String? = when (codigo) {
    // O script antigo não conhece o pedido das escolhas.
    "formato_invalido" -> "Suas escolhas estão guardadas no celular, mas o script publicado ainda não sabe recebê-las. Publique o script 0.11.0 e elas vão sozinhas."
    "chave_invalida", "chave_ilegivel" -> "Suas escolhas estão guardadas no celular, mas o script recusou a chave. Na tela principal, cole a chave de novo e toque em Salvar."
    "sem_planilha" -> "Suas escolhas estão guardadas no celular, mas o script não está ligado a uma planilha."
    else -> null
}
