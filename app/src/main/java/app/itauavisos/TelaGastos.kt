package app.itauavisos

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import app.itauavisos.core.BuscaGastos
import app.itauavisos.core.ConstrutorPainel
import app.itauavisos.core.Gastos
import app.itauavisos.core.GuardaGastos
import app.itauavisos.core.PainelGastos
import app.itauavisos.core.SemanaCalendario
import app.itauavisos.core.TextosGastos
import app.itauavisos.core.TransporteOkHttp
import java.io.File

/**
 * Tela Gastos: mostra os números e leva para onde se escolhe a categoria. Abre na hora com a última cópia guardada no aparelho, pergunta ao script em segundo plano e troca
 * pelos números novos quando chegam. Sem internet, a cópia continua na tela com um aviso. Nada nesta tela muda a planilha, a fila nem
 * o diagnóstico, e o texto vindo do script (nome de categoria) é só exibido, nunca interpretado.
 * A única saída de rede é a do envio: o endereço do script.
 */
class TelaGastos : Activity() {
    private lateinit var conteudo: LinearLayout
    private var copia: Gastos? = null
    private var buscando = false
    private var problema: String? = null
    private var esperam = 0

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
        copia = guarda(this).ler()
        Livro.acompanharNaTela(this)
        esperam = Livro.quantosEsperam(this)
        desenhar()
        buscar()
    }

    private fun buscar() {
        if (buscando) return
        if (!Configuracao.configurado(this)) {
            problema = "O envio ainda não está configurado. Na tela principal, cole o endereço e a chave do script."
            desenhar()
            return
        }
        buscando = true
        problema = null
        desenhar()
        val contexto = applicationContext
        executar {
            val resultado = try {
                val busca = buscador
                if (busca != null) busca(contexto) else buscaPadrao(contexto)
            } catch (_: RuntimeException) {
                // Só o fato de ter falhado: nunca a mensagem, que poderia trazer parte da resposta.
                BuscaGastos.Resultado.Ilegivel
            }
            val novo = (resultado as? BuscaGastos.Resultado.Novo)?.gastos
            val gravou = novo?.let { guarda(contexto).gravar(it) }
            runOnUiThread {
                buscando = false
                if (isDestroyed) return@runOnUiThread
                if (novo != null) {
                    copia = novo
                    problema = if (gravou == false) "Não consegui guardar a cópia para abrir sem internet." else null
                } else {
                    problema = explicarBusca(resultado)
                }
                desenhar()
            }
        }
    }

    private fun desenhar() {
        conteudo.removeAllViews()
        texto("Gastos", tamanho = 20f, negrito = true)
        // Só quando falta algo: sem pendência, a tela abre direto no número.
        if (esperam > 0) botao("Organizar gastos ($esperam)") { startActivity(Intent(this, TelaCards::class.java)) }
        val g = copia
        if (g == null) {
            texto(
                when {
                    buscando -> "Buscando os números no script..."
                    problema == null -> "Ainda não há números guardados."
                    else -> "Ainda não há números guardados neste aparelho."
                },
            )
        } else {
            desenharPainel(ConstrutorPainel.montar(g, agora(), esperam))
        }
        // Em destaque quando a cópia aparece junto de um problema (ex.: sem internet): a cópia pode estar velha.
        problema?.let { texto(it, negrito = true, cor = CoresGastos.VERMELHO, topo = dp(12)) }
        if (buscando && g != null) texto("Atualizando...")
        botao("Lista de gastos") { startActivity(Intent(this, TelaLista::class.java)) }
        botao("Atualizar") { buscar() }
    }

    /** Uma pergunta por bloco, na ordem do desenho aprovado em 22/12/2026 (docs/superpowers/specs/2026-12-22-tela-gastos-ritmo-design.md). */
    private fun desenharPainel(p: PainelGastos) {
        p.avisoVelho?.let { destaque(it) }
        p.avisoSalario?.let { destaque(it) }
        texto(p.cabecalho, tamanho = 18f, negrito = true, topo = dp(12))
        texto(p.atualizadoEm, tamanho = 13f, cor = CoresGastos.CINZA_TEXTO, topo = dp(2))

        texto(p.rotuloGastei, tamanho = 14f, cor = CoresGastos.CINZA_TEXTO, topo = dp(14))
        texto(p.gastei, tamanho = 36f, negrito = true, topo = 0)
        texto(p.frase, tamanho = 16f, topo = dp(4))
        p.ritmo?.let {
            por(GraficoRitmo(this, it), topo = dp(8))
            legenda(CoresGastos.AZUL to it.nomeAtual, CoresGastos.CINZA_BARRA to it.nomeAnterior)
        }
        if (p.mesmoPonto.isNotEmpty()) {
            texto("Gasto até o mesmo dia de cada mês", tamanho = 13f, cor = CoresGastos.CINZA_TEXTO, topo = dp(12))
            p.mesmoPonto.forEachIndexed { i, b ->
                par(b.nome, TextosGastos.reais(b.valor), topo = dp(8))
                por(BarraComMarca(this, b.fracao, null, if (i == 0) CoresGastos.AZUL else CoresGastos.CINZA_BARRA))
            }
        }

        p.recebi?.let { par("Recebi", it, topo = dp(14)) }
        p.aindaVence?.let { par("Ainda vence neste mês", it) }
        p.sobra?.let { par("Sobra até agora", it) }
        p.semEntrada?.let { texto(it, tamanho = 14f, cor = CoresGastos.CINZA_TEXTO, topo = dp(12)) }

        titulo("Onde foi", p.fraseCategorias)
        if (p.categorias.isEmpty()) texto("Nenhum gasto neste mês.")
        for (c in p.categorias) {
            par(c.nome, TextosGastos.reais(c.valor), topo = dp(10))
            por(BarraComMarca(this, c.fracao, c.marca, if (c.semCategoria) CoresGastos.CINZA_BARRA else CoresGastos.AZUL), descricao = c.antes)
        }
        p.legendaMarca?.let { legenda(CoresGastos.TINTA to it) }
        p.esperamCategoria?.let { texto(it, tamanho = 14f, topo = dp(10)) }

        titulo("Em que dias", p.fraseSemana)
        p.avisoDiasCortados?.let { texto(it, tamanho = 13f, cor = CoresGastos.CINZA_TEXTO) }
        if (p.semanas.isNotEmpty()) calendario(p.semanas)

        if (p.meses.isNotEmpty()) {
            titulo("Meses", "Barra antes do traço: fechou no azul.")
            p.meses.forEachIndexed { i, m ->
                par(m.nome, m.situacao, topo = dp(10), forte = false)
                por(BarraComMarca(this, m.fracao, m.marca, if (i == 0) CoresGastos.AZUL_CLARO else CoresGastos.AZUL))
            }
            legenda(CoresGastos.AZUL to "Gastei", CoresGastos.TINTA to "Recebi")
        }
    }

    private fun titulo(t: String, frase: String?) {
        por(View(this).apply { setBackgroundColor(CoresGastos.GRADE) }, topo = dp(20), altura = dp(1))
        texto(t, tamanho = 18f, negrito = true, topo = dp(14))
        frase?.let { texto(it, tamanho = 14f, cor = CoresGastos.CINZA_TEXTO, topo = dp(2)) }
    }

    /** Nome à esquerda e valor à direita. O nome quebra a linha se for comprido; o valor nunca é cortado. */
    private fun par(nome: String, valor: String, topo: Int = dp(4), forte: Boolean = true) {
        val linha = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        linha.addView(rotulo(nome, 15f), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(10) })
        linha.addView(rotulo(valor, 15f).apply { if (forte) setTypeface(typeface, Typeface.BOLD) },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        por(linha, topo = topo)
    }

    private fun legenda(vararg itens: Pair<Int, String>) {
        for ((cor, nome) in itens) {
            val linha = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            linha.addView(View(this).apply { setBackgroundColor(cor) }, LinearLayout.LayoutParams(dp(16), dp(3)).apply { marginEnd = dp(8) })
            linha.addView(rotulo(nome, 13f, CoresGastos.CINZA_TEXTO))
            por(linha, topo = dp(4))
        }
    }

    private fun calendario(semanas: List<SemanaCalendario>) {
        val cabeca = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        DIAS_DA_SEMANA.forEach { cabeca.addView(rotulo(it, 11f, CoresGastos.CINZA_TEXTO).apply { gravity = Gravity.CENTER; maxLines = 1 }, casa()) }
        por(cabeca, topo = dp(10))
        for (s in semanas) {
            val linha = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for (c in s.dias) {
                if (c == null) {
                    linha.addView(View(this), casa())
                } else {
                    val (fundo, tinta) = CoresGastos.TONS[c.tom.coerceIn(0, CoresGastos.TONS.size - 1)]
                    linha.addView(celula(c.dia.toString(), c.texto, tinta).apply {
                        background = GradientDrawable().apply { setColor(fundo); cornerRadius = dp(5).toFloat() }
                        contentDescription = "Dia ${c.dia}: ${c.texto} reais"
                    }, casa())
                }
            }
            linha.addView(celula("", s.total, CoresGastos.TINTA).apply { contentDescription = "Total da semana: ${s.total} reais" }, casa())
            por(linha, topo = dp(3))
        }
    }

    private fun celula(dia: String, valor: String, tinta: Int) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(0, dp(3), 0, dp(3))
        addView(rotulo(dia, 11f, tinta).apply { gravity = Gravity.CENTER })
        addView(rotulo(valor, 13f, tinta).apply {
            gravity = Gravity.CENTER
            maxLines = 1
            setTypeface(typeface, Typeface.BOLD)
            // Um valor comprido ou letra grande no celular encolhe até caber, em vez de sair cortado.
            setAutoSizeTextTypeUniformWithConfiguration(7, 13, 1, TypedValue.COMPLEX_UNIT_SP)
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
            TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 20f, resources.displayMetrics).toInt()))
    }

    private fun casa() = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply { marginEnd = dp(3) }

    private fun rotulo(t: String, tamanho: Float, cor: Int = CoresGastos.TINTA) = TextView(this).apply {
        text = t
        textSize = tamanho
        setTextColor(cor)
    }

    private fun por(v: View, topo: Int = dp(2), altura: Int = LinearLayout.LayoutParams.WRAP_CONTENT, descricao: String? = null) {
        if (descricao != null) v.contentDescription = descricao
        conteudo.addView(v, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, altura).apply { topMargin = topo })
    }

    private fun destaque(t: String) {
        por(rotulo(t, 15f, Color.BLACK).apply {
            setTypeface(typeface, Typeface.BOLD)
            setBackgroundColor(CoresGastos.AMARELO)
            val p = dp(10)
            setPadding(p, p, p, p)
        }, topo = dp(8))
    }

    private fun texto(t: String, tamanho: Float = 15f, negrito: Boolean = false, topo: Int = dp(6), cor: Int? = null) {
        conteudo.addView(TextView(this).apply {
            text = t
            textSize = tamanho
            setTextIsSelectable(true)
            if (negrito) setTypeface(typeface, Typeface.BOLD)
            if (cor != null) setTextColor(cor)
            setPadding(0, topo, 0, 0)
        })
    }

    private fun botao(t: String, acao: (View) -> Unit) {
        conteudo.addView(Button(this).apply {
            text = t
            setOnClickListener(acao)
        })
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    companion object {
        private val DIAS_DA_SEMANA = listOf("seg", "ter", "qua", "qui", "sex", "sáb", "dom", "total")

        /** Troca a busca de verdade, nos testes. */
        internal var buscador: ((Context) -> BuscaGastos.Resultado)? = null
        /** Troca a linha de execução em segundo plano, nos testes (para rodar na hora). */
        internal var executar: (Runnable) -> Unit = { Thread(it).start() }
        internal var agora: () -> Long = { System.currentTimeMillis() }

        /** A cópia fica em arquivo privado do app, fora do backup (allowBackup=false) e fora de qualquer log. */
        internal fun guarda(ctx: Context) = GuardaGastos(File(ctx.applicationContext.filesDir, "gastos.json"))

        private fun buscaPadrao(ctx: Context): BuscaGastos.Resultado {
            val endereco = Configuracao.endereco(ctx) ?: return BuscaGastos.Resultado.Ilegivel
            val chave = Configuracao.chave(ctx) ?: return BuscaGastos.Resultado.ErroDoScript("chave_ilegivel")
            return BuscaGastos(TransporteOkHttp(endereco, Envio.cliente), chave).buscar()
        }
    }
}

/** Texto para o Isaac de cada resultado que não trouxe números novos. Nunca repete texto vindo do script. */
internal fun explicarBusca(r: BuscaGastos.Resultado): String = when (r) {
    is BuscaGastos.Resultado.Novo -> ""
    BuscaGastos.Resultado.SemRede -> "Sem internet agora. Mostrando a última cópia; toque em Atualizar quando a internet voltar."
    BuscaGastos.Resultado.ScriptAntigo -> "O script publicado é antigo e não conhece esta tela. Publique o script 0.10.0 (passo a passo em docs/planilha.md) e toque em Atualizar."
    BuscaGastos.Resultado.AppAntigo -> "O script é mais novo que este app. Atualize o app."
    BuscaGastos.Resultado.Ilegivel -> "O endereço respondeu algo que não é o script. Confira se a implantação está com acesso \"Qualquer pessoa\"."
    is BuscaGastos.Resultado.ErroDoScript -> when (r.codigo) {
        "chave_invalida" -> "O script recusou a chave. Na tela principal, cole a chave de novo e toque em Salvar."
        "chave_ilegivel" -> "Não consegui ler a chave guardada. Na tela principal, cole a chave de novo e toque em Salvar."
        "sem_planilha" -> "O script ainda não está ligado a uma planilha. Ligue a planilha (docs/planilha.md)."
        "sem_dados" -> "O script ainda não preparou os totais. Espere uns 5 minutos e toque em Atualizar."
        else -> "O script respondeu com um erro que o app não conhece. Mostrando a última cópia."
    }
}
