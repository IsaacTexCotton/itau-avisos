package app.itauavisos

import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Bundle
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
import app.itauavisos.core.TextosGastos
import app.itauavisos.core.TransporteOkHttp
import java.io.File

/**
 * Tela Gastos: só leitura. Abre na hora com a última cópia guardada no aparelho, pergunta ao script em segundo plano e troca
 * pelos números novos quando chegam. Sem internet, a cópia continua na tela com um aviso. Nada aqui muda a planilha, a fila nem
 * o diagnóstico, e o texto vindo do script (nome de categoria) é só exibido, nunca interpretado.
 * A única saída de rede é a do envio: o endereço do script.
 */
class TelaGastos : Activity() {
    private lateinit var conteudo: LinearLayout
    private var copia: Gastos? = null
    private var buscando = false
    private var problema: String? = null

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
            desenharPainel(ConstrutorPainel.montar(g, agora()))
        }
        // Em destaque quando a cópia aparece junto de um problema (ex.: sem internet): a cópia pode estar velha.
        problema?.let { texto(it, negrito = true, cor = VERMELHO, topo = dp(12)) }
        if (buscando && g != null) texto("Atualizando...")
        botao("Atualizar") { buscar() }
    }

    private fun desenharPainel(p: PainelGastos) {
        p.avisoVelho?.let { destaque(it) }
        p.avisoSalario?.let { destaque(it) }
        texto(p.cabecalho, tamanho = 18f, negrito = true, topo = dp(12))
        texto("Recebi: " + p.recebi)
        texto("Gastei: " + p.gastei, negrito = true)
        texto("Sobrou: " + p.sobrou, negrito = true, cor = if (p.sobrouNegativo) VERMELHO else null)
        texto(p.atualizadoEm, tamanho = 13f, cor = CINZA)

        if (p.comparacao.isNotEmpty()) {
            texto("Comparação com ${p.mesAnterior}", tamanho = 17f, negrito = true, topo = dp(16))
            p.comparacao.forEach { texto(it) }
        }

        p.semCategoria?.let { texto(it, negrito = true, topo = dp(12)) }

        texto("Por categoria", tamanho = 17f, negrito = true, topo = dp(16))
        if (p.categorias.isEmpty()) texto("Nenhum gasto com categoria neste mês.")
        for (c in p.categorias) {
            texto(c.nome + " · " + TextosGastos.reais(c.atual), negrito = true, topo = dp(8))
            barra(c.fracao, AZUL)
            val anterior = c.anterior
            if (anterior != null) {
                texto("Mês passado: " + TextosGastos.reais(anterior), tamanho = 13f, cor = CINZA, topo = dp(2))
                barra(c.fracaoAnterior, CINZA_CLARO)
            }
        }

        texto("Por dia", tamanho = 17f, negrito = true, topo = dp(16))
        p.avisoDiasCortados?.let { texto(it, tamanho = 13f, cor = CINZA) }
        if (p.dias.isEmpty()) texto("Nenhum dia ainda.")
        for (d in p.dias) {
            texto("Dia " + d.rotulo + " · " + TextosGastos.reais(d.valor), tamanho = 13f, topo = dp(4))
            barra(d.fracao, AZUL)
        }

        texto("Meses", tamanho = 17f, negrito = true, topo = dp(16))
        for (m in p.meses) {
            texto(m.nome + ": gastei " + TextosGastos.reais(m.gastei) + ", recebi " + TextosGastos.reais(m.recebi) +
                ", sobrou " + TextosGastos.reais(m.sobrou), topo = dp(6))
        }
    }

    private fun destaque(t: String) {
        conteudo.addView(TextView(this).apply {
            text = t
            textSize = 15f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.BLACK)
            setBackgroundColor(AMARELO)
            val p = dp(10)
            setPadding(p, p, p, p)
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })
    }

    private fun barra(fracao: Float, cor: Int) {
        conteudo.addView(Barra(this, fracao, cor), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(8)).apply { topMargin = dp(2) })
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

    /** Barra horizontal proporcional (0 a 1), sem biblioteca de gráfico. */
    private class Barra(ctx: Context, private val fracao: Float, cor: Int) : View(ctx) {
        private val pincel = Paint().apply { color = cor }
        private val fundo = Paint().apply { color = Color.parseColor("#EEEEEE") }
        override fun onDraw(canvas: Canvas) {
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fundo)
            canvas.drawRect(0f, 0f, width * fracao.coerceIn(0f, 1f), height.toFloat(), pincel)
        }
    }

    companion object {
        private val AZUL = Color.parseColor("#1565C0")
        private val CINZA = Color.parseColor("#616161")
        private val CINZA_CLARO = Color.parseColor("#9E9E9E")
        private val VERMELHO = Color.parseColor("#B71C1C")
        private val AMARELO = Color.parseColor("#FFE082")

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
    BuscaGastos.Resultado.ScriptAntigo -> "O script publicado é antigo e não conhece esta tela. Publique o script 0.8.0 (passo a passo em docs/planilha.md) e toque em Atualizar."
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
