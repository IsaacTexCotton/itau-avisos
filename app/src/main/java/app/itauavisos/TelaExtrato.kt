package app.itauavisos

import android.app.Activity
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import android.widget.TextView
import app.itauavisos.core.Categorias
import app.itauavisos.core.ConferenciaExtrato
import app.itauavisos.core.Horas
import app.itauavisos.core.ItemExtrato
import app.itauavisos.core.LeitorExtrato
import app.itauavisos.core.PlanoExtrato
import app.itauavisos.core.SituacaoItem
import app.itauavisos.core.TextosGastos
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/**
 * Colocar o extrato: o Isaac escolhe o PDF, o app lê no próprio celular, mostra linha por linha e só guarda o que ficou marcado
 * (docs/superpowers/specs/2026-12-22-extrato-pdf-design.md). O arquivo não é copiado nem enviado, e nada dele vai para o log.
 */
class TelaExtrato : Activity() {
    private var plano: PlanoExtrato? = null
    private val marcados = LinkedHashSet<String>()
    private lateinit var guardar: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        mostrarInicio()
    }

    override fun onPause() {
        super.onPause()
        Envio.pedirSeFalta(this)
    }

    // ---------- escolher e ler ----------

    private fun mostrarInicio(problema: String? = null) = pagina {
        if (problema != null) addView(destaque(problema))
        addView(texto("Escolha o PDF do extrato da conta. O app lê aqui no celular, mostra o que achou e só guarda o que você confirmar.", 16f))
        addView(texto("O arquivo não sai do celular. Compras no crédito não vêm no extrato da conta: elas entram pelos avisos.", 15f, CoresGastos.CINZA_TEXTO))
        addView(botao("Escolher o PDF") { pedirArquivo() })
    }

    private fun pedirArquivo() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/pdf")
        try {
            @Suppress("DEPRECATION") startActivityForResult(i, PEDIDO_ARQUIVO)
        } catch (e: android.content.ActivityNotFoundException) {
            mostrarInicio("Este celular não abriu o seletor de arquivos.")
        }
    }

    @Deprecated("A tela usa só o Android puro, sem a biblioteca que traz a forma nova.")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION") super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (requestCode != PEDIDO_ARQUIVO || resultCode != RESULT_OK || uri == null) return
        pagina { addView(texto("Lendo o extrato…", 18f).apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }) }
        fila.execute {
            val lido = ler(uri)
            runOnUiThread { if (!isDestroyed) lido.fold({ mostrarPlano(it) }, { mostrarInicio(it.message) }) }
        }
    }

    /** Fora da tela principal. O erro já vem com a frase para o Isaac, e nunca com nada do arquivo. */
    private fun ler(uri: Uri): Result<PlanoExtrato> {
        fun erro(frase: String) = Result.failure<PlanoExtrato>(Exception(frase))
        return try {
            val pdf = contentResolver.openInputStream(uri)?.use { lerAte(it, TAMANHO_MAXIMO) } ?: return erro(NAO_ABRIU)
            if (pdf.size > TAMANHO_MAXIMO) return erro("Este arquivo é grande demais para um extrato. Escolha um período menor.")
            when (val r = LeitorExtrato.ler(LeitorPdf.letras(this, pdf))) {
                is LeitorExtrato.Resultado.Lido -> {
                    Livro.acompanharNaTela(this)
                    Result.success(PlanoExtrato.montar(r.extrato, Livro.ler(this), TelaGastos.agora()))
                }
                is LeitorExtrato.Resultado.Erro -> erro(when (r.motivo) {
                    LeitorExtrato.Motivo.SEM_TEXTO -> "Este PDF é uma imagem, sem texto para ler. Baixe o extrato em PDF pelo app do Itaú."
                    LeitorExtrato.Motivo.NAO_E_EXTRATO -> "Este PDF não parece o extrato da conta do Itaú. Confira se não é a fatura do cartão."
                    LeitorExtrato.Motivo.VAZIO -> "É um extrato, mas não achei nenhum lançamento nele."
                })
            }
        } catch (e: LeitorPdf.ComSenha) {
            erro("Este PDF pede senha para abrir, e o app não lê PDF com senha. Baixe o extrato sem senha.")
        } catch (e: IOException) {
            erro(NAO_ABRIU)
        } catch (e: RuntimeException) {
            // O leitor de PDF lança de tudo num arquivo estragado; a permissão do arquivo também pode ter vencido.
            erro(NAO_ABRIU)
        } catch (e: OutOfMemoryError) {
            erro("O celular não teve memória para ler este PDF. Escolha um período menor.")
        }
    }

    // ---------- conferir ----------

    private fun mostrarPlano(p: PlanoExtrato) {
        plano = p
        marcados.clear()
        p.itens.filter { it.marcado }.forEach { marcados.add(it.gasto.id) }
        val lista = ListView(this).apply {
            divider = null
            addHeaderView(cabecalho(p, this), null, false)
            adapter = Linhas(p.itens.filter { it.situacao != SituacaoItem.JA_ENTROU }, p.conferido)
        }
        guardar = botao("") { guardarMarcados() }
        val barra = LinearLayout(this).apply {
            setPadding(dp(16), dp(8), dp(16), dp(8))
            addView(guardar, LinearLayout.LayoutParams(MATCH, WRAP))
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            addView(lista, LinearLayout.LayoutParams(MATCH, 0, 1f))
            addView(View(context).apply { setBackgroundColor(CoresGastos.GRADE) }, LinearLayout.LayoutParams(MATCH, dp(1)))
            addView(barra)
        })
        contarMarcados()
    }

    private fun cabecalho(p: PlanoExtrato, lista: ListView): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(12), dp(16), dp(4))
        addView(texto(plural(p.itens.size, "lançamento", "lançamentos") + periodo(p), 20f, forte = true).apply {
            if (android.os.Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
        })
        val abertos = p.conferido.naoFecham
        when {
            abertos.isNotEmpty() -> addView(destaque(
                "A soma não fecha com o saldo do extrato:\n" + abertos.take(TRECHOS_NA_TELA).joinToString("\n") { trecho(it) } +
                    (if (abertos.size > TRECHOS_NA_TELA) "\ne mais ${abertos.size - TRECHOS_NA_TELA}" else "") +
                    "\nAs linhas desses dias estão desmarcadas. Confira com o PDF.",
            ))
            p.conferido.fecham.isEmpty() -> addView(texto("Não achei saldos no extrato para conferir a soma.", 15f))
            else -> {
                val sem = p.conferido.semSaldo.size
                addView(texto("A soma fecha com o saldo do extrato." + if (sem == 0) "" else
                    " " + plural(sem, "dia ficou", "dias ficaram") + " sem conferência, por falta de saldo para comparar.", 15f))
            }
        }
        fun quantos(s: SituacaoItem) = p.itens.count { it.situacao == s }
        listOf(
            quantos(SituacaoItem.JA_AVISADO) to ("já tinha chegado por aviso" to "já tinham chegado por aviso"),
            quantos(SituacaoItem.PARECE) to ("parece com um aviso: confira" to "parecem com um aviso: confira"),
            quantos(SituacaoItem.JA_ENTROU) to ("já tinha entrado por um extrato" to "já tinham entrado por um extrato"),
            p.futuros to ("lançamento futuro ficou de fora" to "lançamentos futuros ficaram de fora"),
        ).filter { it.first > 0 }.forEach { (n, frases) -> addView(texto("· " + plural(n, frases.first, frases.second), 15f, topo = dp(2))) }
        addView(texto("Toque numa linha para tirar ou pôr.", 15f, CoresGastos.CINZA_TEXTO))
        val presos = p.itens.filter { it.situacao == SituacaoItem.NOVO && it.fecha == false }
        if (presos.isNotEmpty()) addView(botao("Marcar também os dias que não fecham") {
            presos.forEach { marcados.add(it.gasto.id) }
            (lista.adapter as android.widget.HeaderViewListAdapter).let { (it.wrappedAdapter as BaseAdapter).notifyDataSetChanged() }
            contarMarcados()
        })
    }

    private fun periodo(p: PlanoExtrato): String {
        val dias = p.itens.map { Horas.dia(it.gasto.ms) }
        val de = dias.min()
        val ate = dias.max()
        if (de == ate) return ", de " + curto(de)
        val ano = de.take(4) != ate.take(4)
        fun d(t: String) = curto(t) + if (ano) "/" + t.take(4) else ""
        return ", de ${d(de)} a ${d(ate)}"
    }

    private fun trecho(t: ConferenciaExtrato.Trecho): String {
        val dias = if (t.de == t.ate) curto(t.de) else curto(t.de) + " a " + curto(t.ate)
        return "$dias: " + (if (t.diferenca < 0) "saíram " else "entraram ") + TextosGastos.reais(abs(t.diferenca)) + " que não achei"
    }

    private fun contarMarcados() {
        guardar.text = if (marcados.isEmpty()) "Guardar" else "Guardar ${marcados.size}"
        guardar.isEnabled = marcados.isNotEmpty()
    }

    /** Uma linha por lançamento, com o título do dia antes. A lista recicla as linhas: um extrato de meses tem centenas. */
    private inner class Linhas(itens: List<ItemExtrato>, private val conferido: ConferenciaExtrato.Conferido) : BaseAdapter() {
        private val tudo: List<Any> = itens.groupBy { Horas.dia(it.gasto.ms) }.toSortedMap(reverseOrder()).flatMap { (dia, dele) -> listOf(dia) + dele }

        override fun getCount() = tudo.size
        override fun getItem(i: Int) = tudo[i]
        override fun getItemId(i: Int) = i.toLong()
        override fun getViewTypeCount() = 2
        override fun getItemViewType(i: Int) = if (tudo[i] is String) 0 else 1
        override fun areAllItemsEnabled() = false
        override fun isEnabled(i: Int) = false          // o toque é da própria linha

        override fun getView(i: Int, antiga: View?, pai: ViewGroup): View = when (val x = tudo[i]) {
            is ItemExtrato -> (antiga as? LinhaDoExtrato ?: LinhaDoExtrato()).apply { mostrar(x) }
            else -> (antiga as? TextView ?: texto("", 16f, forte = true).apply {
                setPadding(dp(16), dp(16), dp(16), dp(2))
                if (android.os.Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
            }).apply { text = tituloDoDia(x as String) }
        }

        private fun tituloDoDia(dia: String) = Horas.nomeDoDia(Horas.inicioDoDia(dia), TelaGastos.agora()).replaceFirstChar { it.uppercase() } +
            if (conferido.naoFecham.any { dia in it.de..it.ate }) " · não fecha" else ""
    }

    private inner class LinhaDoExtrato : LinearLayout(this) {
        private val caixa = CheckBox(context).apply { isClickable = false; isFocusable = false }
        private val nome = texto("", 15f, topo = 0)
        private val detalhe = texto("", 14f, CoresGastos.CINZA_TEXTO, topo = 0)
        private val valor = texto("", 15f, forte = true, topo = 0)

        init {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(56)
            setPadding(dp(8), dp(4), dp(16), dp(4))
            isFocusable = true
            addView(caixa)
            addView(LinearLayout(context).apply { orientation = VERTICAL; addView(nome); addView(detalhe) },
                LayoutParams(0, WRAP, 1f).apply { marginEnd = dp(10) })
            addView(valor)
            for (i in 0 until childCount) getChildAt(i).importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            accessibilityDelegate = object : AccessibilityDelegate() {
                override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                    super.onInitializeAccessibilityNodeInfo(host, info)
                    info.className = CheckBox::class.java.name
                    info.isCheckable = true
                    @Suppress("DEPRECATION")
                    info.isChecked = caixa.isChecked
                }
            }
        }

        fun mostrar(x: ItemExtrato) {
            val g = x.gasto
            val quanto = (if (g.entrou) "+ " else "") + TextosGastos.reais(g.centavos)
            val explica = explicar(x)
            nome.text = g.resumo
            valor.text = quanto
            detalhe.text = explica
            detalhe.visibility = if (explica.isEmpty()) GONE else VISIBLE
            caixa.isChecked = g.id in marcados
            contentDescription = listOf(quanto, g.resumo, explica).filter { it.isNotEmpty() }.joinToString(", ")
            setOnClickListener {
                if (!marcados.add(g.id)) marcados.remove(g.id)
                caixa.isChecked = g.id in marcados
                contarMarcados()
            }
        }
    }

    private fun explicar(x: ItemExtrato): String = when (x.situacao) {
        SituacaoItem.JA_AVISADO -> "já chegou por aviso"
        SituacaoItem.PARECE -> x.parecido?.let { "parece com " + TextosGastos.reais(it.centavos) + ", " + it.resumo + ", " + curto(Horas.dia(it.ms)) } ?: ""
        SituacaoItem.DEIXADO -> "você deixou de fora antes"
        else -> when (x.gasto.categoria) {
            Categorias.E_MEU -> "entre contas suas, não conta como gasto"
            "" -> ""
            else -> Categorias.rotulo(x.gasto.categoria)
        }
    }

    // ---------- guardar ----------

    private fun guardarMarcados() {
        val p = plano ?: return
        guardar.isEnabled = false
        val agora = TelaGastos.agora()
        val entraram = Livro.tentar(this) { it.importar(p.itens, marcados, agora) }
        if (entraram == null) {
            android.widget.Toast.makeText(this, Livro.SEM_GRAVAR, android.widget.Toast.LENGTH_LONG).show()
            contarMarcados()
            return
        }
        plano = null
        Envio.pedirSeFalta(this)
        val livro = Livro.ler(this)
        val novos = livro.pendentes.count { it.importadoMs == agora }
        pagina {
            addView(texto("Guardei " + plural(entraram, "lançamento", "lançamentos") + ".", 22f, forte = true).apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE })
            addView(texto(if (novos == 0) "Todos já têm categoria." else plural(novos, "espera", "esperam") + " a sua categoria nos cards.", 16f))
            addView(texto("Eles ficam na lista por 60 dias a partir de hoje, e os totais continuam na tela Gastos. Pode apagar o PDF se quiser.", 15f, CoresGastos.CINZA_TEXTO))
            if (livro.pendentes.isNotEmpty()) addView(botao("Organizar gastos (${livro.pendentes.size})") { startActivity(TelaGastos.paraOrganizar(context)) })
            addView(botao("Ver a lista de gastos") {
                // O extrato também se abre pela tela Gastos: a lista pode não estar por baixo.
                startActivity(Intent(context, TelaLista::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
                finish()
            })
            addView(botao("Colocar outro PDF") { mostrarInicio() })
        }
    }

    // ---------- miudezas ----------

    private fun pagina(conteudo: LinearLayout.() -> Unit) {
        val coluna = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = dp(16)
            setPadding(p, p, p, p)
            conteudo()
        }
        setContentView(ScrollView(this).apply {
            fitsSystemWindows = true
            addView(coluna)
        })
    }

    private fun destaque(t: String) = texto(t, 15f, forte = true).apply {
        setBackgroundColor(CoresGastos.AMARELO)
        val p = dp(10)
        setPadding(p, p, p, p)
    }

    private fun texto(t: String, tamanho: Float, cor: Int = CoresGastos.TINTA, forte: Boolean = false, topo: Int = dp(6)) = TextView(this).apply {
        text = t
        textSize = tamanho
        setTextColor(cor)
        setPadding(0, topo, 0, dp(2))
        if (forte) setTypeface(typeface, Typeface.BOLD)
    }

    private fun botao(t: String, acao: () -> Unit) = Button(this).apply {
        text = t
        isAllCaps = false
        minHeight = dp(48)
        setOnClickListener { acao() }
    }

    private fun plural(n: Int, um: String, varios: String) = "$n " + if (n == 1) um else varios
    private fun curto(dia: String) = dia.substring(8, 10) + "/" + dia.substring(5, 7)
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    companion object {
        private const val PEDIDO_ARQUIVO = 1
        private const val TRECHOS_NA_TELA = 4
        private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
        private const val NAO_ABRIU = "Não consegui abrir este arquivo. Baixe o extrato de novo e escolha o PDF."
        internal const val TAMANHO_MAXIMO = 20 * 1024 * 1024

        private val fila = Executors.newSingleThreadExecutor { r -> Thread(r, "extrato") }

        /** Só para os testes: espera a leitura que está na fila. */
        internal fun esperarLeitura() { fila.submit {}.get(60, TimeUnit.SECONDS) }

        /** Até [limite] mais um byte: o bastante para saber que passou, sem encher a memória. */
        private fun lerAte(e: java.io.InputStream, limite: Int): ByteArray {
            val saida = java.io.ByteArrayOutputStream()
            val pedaco = ByteArray(64 * 1024)
            while (saida.size() <= limite) {
                val n = e.read(pedaco)
                if (n < 0) break
                saida.write(pedaco, 0, n)
            }
            return saida.toByteArray()
        }
    }
}
