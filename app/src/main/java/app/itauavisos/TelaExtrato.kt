package app.itauavisos

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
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
import app.itauavisos.core.Especie
import app.itauavisos.core.Horas
import app.itauavisos.core.ItemExtrato
import app.itauavisos.core.LeitorExtrato
import app.itauavisos.core.PlanoExtrato
import app.itauavisos.core.RelatorioExtrato
import app.itauavisos.core.SituacaoItem
import app.itauavisos.core.TextosGastos
import app.itauavisos.core.TextosGuardado
import app.itauavisos.core.TextosLivre
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/**
 * Colocar o extrato: o Isaac escolhe o PDF, o app lê no próprio celular, mostra linha por linha e só guarda o que ficou marcado
 * (docs/superpowers/specs/2026-12-22-extrato-pdf-design.md). O arquivo não é copiado nem enviado, e nada dele vai para o log.
 */
class TelaExtrato : Activity() {
    private lateinit var p: Pecas
    private var plano: PlanoExtrato? = null
    /** Todas as linhas já entraram, e este extrato ajuda a conta do Guardado ou a do Livre. */
    private var serveAoGuardado = false
    /** Na tela do fim, o total do Guardado: ele pode ir lá, responder e voltar. */
    private var totalNoFim: TextView? = null
    /** Só contagens. Existe também quando a leitura falha. */
    private var relatorio: String? = null
    private val marcados = LinkedHashSet<String>()
    /** Dias que não batem com o saldo e que ele liberou, um por vez, depois de ver a diferença. */
    private val liberados = HashSet<String>()
    private lateinit var guardar: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        p = Pecas(this)
        mostrarInicio()
    }

    override fun onPause() {
        super.onPause()
        Envio.pedirSeFalta(this)
    }

    // ---------- escolher e ler ----------

    private fun mostrarInicio(problema: String? = null) = pagina {
        if (problema != null) addView(destaque(problema))
        addView(texto("Escolha o PDF do extrato da conta. O app lê aqui no celular, mostra o que achou e só guarda o que você confirmar.", 15f))
        addView(texto("O arquivo não sai do celular. Compras no crédito não vêm no extrato da conta: elas entram pelos avisos.", 15f, Cores.TINTA_CLARA))
        addView(botao("Escolher o PDF", principal = true) { pedirArquivo() })
        porRelatorio()
    }

    /** Dá para gerar o relatório só abrindo o PDF, sem guardar nada. */
    private fun LinearLayout.porRelatorio() {
        val t = relatorio ?: return
        addView(botao("Relatório da leitura") { startActivity(TelaRelatorio.abrir(this@TelaExtrato, t)) })
        addView(texto("Só contagens, sem nomes, valores nem datas. Serve para descobrir por que uma leitura deu errado.", 13f, Cores.TINTA_CLARA))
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
        relatorio = null
        pagina { addView(texto("Lendo o extrato…", 17f).apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }) }
        fila.execute {
            val lido = ler(uri)
            runOnUiThread { if (!isDestroyed) lido.fold({ mostrarPlano(it) }, { mostrarInicio(it.message) }) }
        }
    }

    /** Um PDF esquisito nunca deixa de ser importado por causa do relatório: na pior das hipóteses, o botão não aparece. */
    @Suppress("TooGenericExceptionCaught")
    private fun montarRelatorio(lido: LeitorPdf.Lido): String? = try {
        RelatorioExtrato.montar(lido.letras, lido.medidas, Envio.versaoApp(this))
    } catch (e: Throwable) {
        null
    }

    /** Fora da linha principal do Android. O erro já vem com a frase para o Isaac, e nunca com nada do arquivo. */
    private fun ler(uri: Uri): Result<PlanoExtrato> {
        fun erro(frase: String) = Result.failure<PlanoExtrato>(Exception(frase))
        return try {
            val pdf = contentResolver.openInputStream(uri)?.use { lerAte(it, TAMANHO_MAXIMO) } ?: return erro(NAO_ABRIU)
            if (pdf.size > TAMANHO_MAXIMO) return erro("Este arquivo é grande demais para um extrato. Escolha um período menor.")
            val lido = LeitorPdf.ler(this, pdf)
            relatorio = montarRelatorio(lido)
            when (val r = LeitorExtrato.ler(lido.letras)) {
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
        // Uma linha nova que ele desmarcou não é "nada novo": aí o botão continua pedindo uma linha.
        serveAoGuardado = p.itens.none { it.situacao == SituacaoItem.NOVO && it.fecha != false } && Livro.ler(this).let { p.cobertura.serve(it.guardado(TelaGastos.agora())) || p.paraSaldo.serve(it.livre(TelaGastos.agora())) }
        marcados.clear()
        liberados.clear()
        p.itens.filter { it.marcado }.forEach { marcados.add(it.gasto.id) }
        val lista = ListView(this).apply {
            divider = null
            addHeaderView(cabecalho(p), null, false)
            adapter = Linhas(p.itens.filter { it.situacao != SituacaoItem.JA_ENTROU }, p.conferido)
        }
        guardar = botao("", principal = true) { guardarMarcados() }
        val barra = LinearLayout(this).apply {
            setPadding(dp(16), dp(8), dp(16), dp(8))
            addView(guardar, LinearLayout.LayoutParams(MATCH, WRAP))
        }
        porPagina(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(lista, LinearLayout.LayoutParams(MATCH, 0, 1f))
            addView(View(context).apply { setBackgroundColor(Cores.LINHA) }, LinearLayout.LayoutParams(MATCH, dp(1)))
            addView(barra)
        })
        contarMarcados()
    }

    private fun cabecalho(p: PlanoExtrato): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(12), dp(16), dp(4))
        addView(texto(plural(p.itens.size, "lançamento", "lançamentos") + periodo(p), 17f, forte = true).apply {
            if (android.os.Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
        })
        val abertos = p.conferido.naoFecham
        when {
            abertos.isNotEmpty() -> addView(destaque(
                resumoDosDias(p) + "\n" + abertos.take(TRECHOS_NA_TELA).joinToString("\n") { trecho(it) } +
                    (if (abertos.size > TRECHOS_NA_TELA) "\ne mais ${abertos.size - TRECHOS_NA_TELA}" else "") +
                    "\nAs linhas desses dias só entram se você liberar o dia, na lista.",
            ))
            p.conferido.fecham.isEmpty() -> addView(texto("Não achei saldos no extrato para conferir a soma.", 15f))
            else -> {
                val sem = p.conferido.semSaldo.size
                addView(texto("A soma fecha com o saldo do extrato." + if (sem == 0) "" else
                    " " + plural(sem, "dia ficou", "dias ficaram") + " sem conferência, por falta de saldo para comparar.", 15f))
            }
        }
        if (p.conferido.juntados > 0) addView(texto(
            plural(p.conferido.juntados, "dia só fecha", "dias só fecham") + " junto com o dia vizinho: o saldo de um dia traz parte do outro.", 15f, Cores.TINTA_CLARA))
        if (p.conferido.semCofrinho) addView(texto(
            "Fiz a conta sem o cofrinho e as aplicações, que não mexem no saldo do extrato. Essas linhas ficaram sem conferência.", 15f, Cores.TINTA_CLARA))
        fun quantos(s: SituacaoItem) = p.itens.count { it.situacao == s }
        listOf(
            quantos(SituacaoItem.JA_AVISADO) to ("já tinha chegado por aviso" to "já tinham chegado por aviso"),
            p.itens.count { it.situacao == SituacaoItem.PARECE && it.parecido?.importadoMs != 0L } to ("pode já ter entrado por um extrato: confira" to "podem já ter entrado por um extrato: confira"),
            p.itens.count { it.situacao == SituacaoItem.PARECE && it.parecido?.importadoMs == 0L } to ("parece com um aviso: confira" to "parecem com um aviso: confira"),
            quantos(SituacaoItem.JA_ENTROU) to ("já tinha entrado por um extrato" to "já tinham entrado por um extrato"),
            p.naoLidas to ("linha com valor ficou de fora: não entendi, ou está sem data" to "linhas com valor ficaram de fora: não entendi, ou estão sem data"),
            p.futuros to ("lançamento futuro ficou de fora" to "lançamentos futuros ficaram de fora"),
        ).filter { it.first > 0 }.forEach { (n, frases) -> addView(texto("· " + plural(n, frases.first, frases.second), 15f, topo = dp(2))) }
        addView(texto("Toque numa linha para tirar ou pôr.", 15f, Cores.TINTA_CLARA))
        porRelatorio()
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

    private fun resumoDosDias(p: PlanoExtrato): String {
        val dias = p.itens.groupBy { Horas.dia(it.gasto.ms) }.values
        val certos = dias.count { it.first().fecha == true }
        val abertos = dias.count { it.first().fecha == false }
        if (abertos == 0) return "A soma não fecha com o saldo do extrato:"
        return (if (certos == 0) "" else plural(certos, "dia conferido", "dias conferidos") + " com o saldo. ") + plural(abertos, "dia precisa", "dias precisam") + " de você:"
    }

    private fun trecho(t: ConferenciaExtrato.Trecho): String {
        val dias = if (t.de == t.ate) curto(t.de) else curto(t.de) + " a " + curto(t.ate)
        return "$dias: " + (if (t.diferenca < 0) "saíram " else "entraram ") + TextosGastos.reais(abs(t.diferenca)) + " que não achei"
    }

    private fun contarMarcados() {
        // Sem nada novo, guardar ainda serve ao Guardado: diz que nesses dias não faltou movimento.
        val soConferir = marcados.isEmpty() && serveAoGuardado
        guardar.text = if (soConferir) "Marcar o período como conferido" else if (marcados.isEmpty()) "Guardar" else "Guardar ${marcados.size}"
        guardar.isEnabled = marcados.isNotEmpty() || soConferir
    }

    /** Uma linha por lançamento, com o título do dia antes. A lista recicla as linhas: um extrato de meses tem centenas. */
    private inner class Linhas(itens: List<ItemExtrato>, private val conferido: ConferenciaExtrato.Conferido) : BaseAdapter() {
        private val tudo: List<Any> = itens.groupBy { Horas.dia(it.gasto.ms) }.toSortedMap(reverseOrder()).flatMap { (dia, dele) -> listOf(dia) + dele }
        /** Lido uma vez só: a lista passa por aqui a cada linha que aparece. */
        private val nomeDa: (String) -> String = Livro.ler(this@TelaExtrato)::nomeDa

        override fun getCount() = tudo.size
        override fun getItem(i: Int) = tudo[i]
        override fun getItemId(i: Int) = i.toLong()
        override fun getViewTypeCount() = 3
        override fun getItemViewType(i: Int) = when (val x = tudo[i]) { is ItemExtrato -> 1; else -> if (trechoDe(x as String) == null) 0 else 2 }
        override fun areAllItemsEnabled() = false
        override fun isEnabled(i: Int) = false          // o toque é da própria linha

        override fun getView(i: Int, antiga: View?, pai: ViewGroup): View = when (val x = tudo[i]) {
            is ItemExtrato -> (antiga as? LinhaDoExtrato ?: LinhaDoExtrato()).apply { mostrar(x, nomeDa) }
            else -> trechoDe(x as String).let { t -> if (t == null) (antiga as? TextView ?: titulo()).apply { text = tituloDoDia(x) } else (antiga as? DiaAberto ?: DiaAberto()).apply { mostrar(x, t) } }
        }

        private fun titulo() = texto("", 17f, forte = true).apply {
            setPadding(dp(16), dp(16), dp(16), dp(2))
            if (android.os.Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
        }

        private fun trechoDe(dia: String) = conferido.naoFecham.firstOrNull { dia in it.de..it.ate }

        /** O título de um dia que não bate, com o botão que o libera. */
        private inner class DiaAberto : LinearLayout(this@TelaExtrato) {
            private val nome = titulo()
            private val liberar = botao("") {}
            init {
                orientation = VERTICAL
                addView(nome)
                addView(liberar, LayoutParams(MATCH, WRAP).apply { setMargins(dp(16), dp(6), dp(16), dp(4)) })
            }
            fun mostrar(dia: String, t: ConferenciaExtrato.Trecho) {
                val livre = dia in liberados
                nome.text = tituloDoDia(dia) + if (livre) ", liberado por você" else ""
                liberar.visibility = if (livre) GONE else VISIBLE
                liberar.text = "Liberar ${curto(dia)}"
                liberar.setOnClickListener { perguntarLiberar(dia, t) }
            }
        }

        private fun perguntarLiberar(dia: String, t: ConferenciaExtrato.Trecho) {
            val porque = if (t.ponta) "É o começo ou o fim do extrato, e o saldo pode ainda não trazer tudo desses dias."
                else "Pode ser uma linha que o app não leu ou leu errado."
            AlertDialog.Builder(this@TelaExtrato)
                .setTitle("Liberar ${curto(dia)}?")
                .setMessage("Pelo saldo, ${trecho(t)}.\n\n$porque Compare as linhas com o app do Itaú antes.")
                .setPositiveButton("Liberar ${curto(dia)}") { _, _ ->
                    liberados.add(dia)
                    tudo.filterIsInstance<ItemExtrato>().filter { Horas.dia(it.gasto.ms) == dia && it.situacao == SituacaoItem.NOVO }.forEach { marcados.add(it.gasto.id) }
                    notifyDataSetChanged()
                    contarMarcados()
                }
                .setNegativeButton("Cancelar", null)
                .show()
        }

        private fun tituloDoDia(dia: String) = Horas.nomeDoDia(Horas.inicioDoDia(dia), TelaGastos.agora()).replaceFirstChar { it.uppercase() } +
            if (conferido.naoFecham.any { dia in it.de..it.ate }) " · a conta não bate" else ""
    }

    private inner class LinhaDoExtrato : LinearLayout(this) {
        private val caixa = CheckBox(context).apply { isClickable = false; isFocusable = false }
        private val nome = texto("", 15f, topo = 0)
        private val detalhe = texto("", 13f, Cores.TINTA_CLARA, topo = 0)
        private val valor = texto("", 15f, forte = true, topo = 0)

        init {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(56)
            setPadding(dp(8), dp(4), dp(16), dp(4))
            isFocusable = true
            background = p.tocavel(null)
            p.comFoco(this)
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

        fun mostrar(x: ItemExtrato, nomeDa: (String) -> String) {
            val g = x.gasto
            val quanto = (if (g.entrou) "+ " else "") + TextosGastos.reais(g.centavos)
            val explica = explicar(x, nomeDa)
            nome.text = g.resumo
            valor.text = quanto
            detalhe.text = explica
            detalhe.visibility = if (explica.isEmpty()) GONE else VISIBLE
            caixa.isChecked = g.id in marcados
            contentDescription = listOf(quanto, g.resumo, explica).filter { it.isNotEmpty() }.joinToString(", ")
            // A linha de um dia que não bate com o saldo pode ter o valor errado: só entra se ele liberar o dia.
            val entra = x.fecha != false || Horas.dia(g.ms) in liberados
            isEnabled = entra
            caixa.isEnabled = entra
            setOnClickListener {
                if (!marcados.add(g.id)) marcados.remove(g.id)
                caixa.isChecked = g.id in marcados
                contarMarcados()
            }
        }
    }

    private fun explicar(x: ItemExtrato, nomeDa: (String) -> String): String = if (x.fecha == false && Horas.dia(x.gasto.ms) !in liberados) "não entra: a conta deste dia não bate" else when (x.situacao) {
        SituacaoItem.JA_AVISADO -> "já chegou por aviso"
        SituacaoItem.PARECE -> x.parecido?.let { "parece com " + TextosGastos.reais(it.centavos) + ", " + it.resumo + ", " + curto(Horas.dia(it.ms)) } ?: ""
        SituacaoItem.DEIXADO -> "você deixou de fora antes"
        else -> when (x.gasto.categoria) {
            Categorias.E_MEU -> "entre contas suas, não conta como gasto"
            "" -> ""
            else -> nomeDa(x.gasto.categoria)
        }
    }

    // ---------- guardar ----------

    override fun onResume() {
        super.onResume()
        mostrarTotalNoFim()
    }

    private fun mostrarTotalNoFim() {
        val (valor, apoio) = TextosGuardado.linha(Livro.ler(this).guardado(TelaGastos.agora()))
        totalNoFim?.text = "Guardado: $valor, $apoio."
    }

    private fun guardarMarcados() {
        // Sem linha nova, o Desfazer continua de pé.
        val d = Livro.ler(this).podeDesfazer(TelaGastos.agora())?.takeIf { marcados.isNotEmpty() } ?: return guardarMesmo()
        AlertDialog.Builder(this)
            .setTitle("Guardar e perder o Desfazer?")
            .setMessage("Você apagou ${if (d.quantos == 0) "o que tinha digitado" else plural(d.quantos, "gasto", "gastos")} e ainda pode desfazer. Ao guardar este extrato isso acaba, para nada contar em dobro.")
            .setPositiveButton("Guardar") { _, _ -> guardarMesmo() }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun guardarMesmo() {
        val p = plano ?: return
        guardar.isEnabled = false
        val agora = TelaGastos.agora()
        val entraram = Livro.tentar(this) { it.importar(p.itens, marcados, agora, liberados, p.cobertura, p.paraSaldo) }
        if (entraram == null) {
            android.widget.Toast.makeText(this, Livro.SEM_GRAVAR, android.widget.Toast.LENGTH_LONG).show()
            contarMarcados()
            return
        }
        plano = null
        Envio.pedirSeFalta(this)
        val livro = Livro.ler(this)
        val novos = livro.pendentes.count { it.importadoMs == agora }
        val cards = livro.cardsDoExtrato(agora)
        val sozinhos = livro.todos.count { it.importadoMs == agora && it.especie != Especie.OUTRO && it.especie != Especie.ESTORNO && it.categoria.isNotEmpty() && !it.eleEscolheu }
        pagina {
            addView(texto(if (entraram == 0) "Período conferido. Nenhum lançamento novo entrou." else "Guardei " + plural(entraram, "lançamento", "lançamentos") + ".", 17f, forte = true).apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE })
            if (entraram > 0) addView(texto(if (novos == 0) "Todos já têm categoria." else plural(novos, "espera", "esperam") + " a sua categoria, " + (if (cards == 1) "num card só." else "em $cards cards, com os do mesmo lugar juntos. Comece pelos primeiros, que são os que mais pesam. O resto pode esperar: sem categoria, já conta no total."), 15f))
            if (sozinhos > 0) addView(texto(plural(sozinhos, "já entrou", "já entraram") + " na categoria que você escolheu antes para o lugar. Confira na lista.", 15f))
            if (entraram > 0) addView(texto("Eles ficam na lista por 60 dias a partir de hoje, e os totais ficam na primeira tela. Compras no crédito não vêm no extrato da conta. Pode apagar o PDF se quiser.", 15f, Cores.TINTA_CLARA))
            val g = livro.guardado(agora)
            if (g.valor != null) {
                addView(texto("", 15f, forte = true).also { totalNoFim = it })
                mostrarTotalNoFim()
                addView(botao("Ver o Guardado") { startActivity(Intent(context, TelaGuardado::class.java)) })
            }
            val l = livro.livre(agora)
            if (l.digitado != null) TextosLivre.topo(l, Horas.dia(agora)).let { (nome, valor, frase) ->
                addView(texto("$nome: $valor. ${frase.removeSuffix(" Toque aqui.")}", 15f, forte = true))
                addView(botao("Ver o Livre") { startActivity(Intent(context, TelaLivre::class.java)) })
            }
            if (livro.pendentes.isNotEmpty()) addView(botao("Organizar gastos", principal = true) { startActivity(TelaGastos.paraOrganizar(context)) })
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
        porPagina(ScrollView(this).apply { addView(coluna) })
    }

    private fun destaque(t: String) = p.recado(t).apply { layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(8) } }

    private fun texto(t: String, tamanho: Float, cor: Int = Cores.TINTA, forte: Boolean = false, topo: Int = dp(6)) =
        p.rotulo(t, tamanho, cor, forte).apply { setPadding(0, topo, 0, dp(2)) }

    private fun botao(t: String, principal: Boolean = false, acao: () -> Unit) = p.botao(t, if (principal) Cores.TINTA else Cores.AREIA, acao).apply {
        layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(8) }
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
