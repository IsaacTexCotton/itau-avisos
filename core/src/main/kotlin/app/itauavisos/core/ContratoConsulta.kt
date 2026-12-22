package app.itauavisos.core

/** Um mês financeiro da tela Gastos. Tudo em centavos. [gasteiAteOMesmoPonto] só vem nos meses que não são o atual. */
data class MesGasto(
    val mes: String,
    val inicio: String,
    val recebi: Long,
    val salario: Long,
    val outras: Long,
    val rendimento: Long,
    val gastei: Long,
    val sobrou: Long,
    val semCategoria: Long,
    val gasteiAteOMesmoPonto: Long?,
)

/**
 * O gasto de uma categoria em cada mês, na mesma ordem de [Gastos.meses]. [ateHoje] e [ateOMesmoPonto] (o mês anterior até o mesmo
 * dia) vêm do script 0.9.0 em diante; null quando o script não mandou.
 */
data class GastoCategoria(val categoria: String, val valores: List<Long>, val ateHoje: Long? = null, val ateOMesmoPonto: Long? = null)

/** O gasto de um dia ('AAAA-MM-DD') do mês atual. */
data class GastoDia(val dia: String, val valor: Long)

/** O resumo que o script guardou para a tela Gastos (docs/contrato.md, "Consulta dos gastos"). Só totais, nunca texto de aviso. */
data class Gastos(
    val geradoEmMs: Long,
    val mesAtual: String,
    val inicioMesAtual: String,
    val diasDecorridos: Int,
    val meses: List<MesGasto>,
    val porCategoria: List<GastoCategoria>,
    val dias: List<GastoDia>,
    val aClassificar: Int,
    /** Dias sem Salário classificado, só quando passaram de 40; senão null. */
    val semSalarioHaDias: Int?,
    /** O gasto de cada dia do mês imediatamente anterior, em centavos (script 0.9.0); vazio se não há ou se o script não mandou. */
    val diasMesAnterior: List<Long> = emptyList(),
    /** O mês financeiro anterior ('AAAA-MM'), mesmo que não tenha linhas: o ciclo que veio antes, que pode pular um mês do calendário. */
    val mesAnterior: String? = null,
    /** O dia do primeiro gasto registrado: antes dele não há com o que comparar. */
    val primeiroGasto: String? = null,
    /** O gasto do mês atual até hoje, que vale mesmo com a lista de dias cortada. Os três vêm do script 0.9.0 em diante. */
    val gasteiAteHoje: Long? = null,
)

/**
 * Pedido e resposta da consulta "gastos" ao script (formato_consulta 1), conforme docs/contrato.md.
 * Não é um envio: não leva avisos. Usa o mesmo [Transporte] do envio, então a única saída de rede continua sendo o endereço do script.
 * O corpo da resposta nunca vai para log nem diagnóstico.
 */
object ContratoConsulta {
    const val FORMATO_CONSULTA = 1
    private const val FORMATO_GASTOS = 1

    /** Nome de categoria vem da planilha: é só texto e fica limitado. */
    const val TAMANHO_MAXIMO_DE_NOME = 60
    private const val MESES_MAXIMO = 12
    private const val CATEGORIAS_MAXIMO = 100
    private const val DIAS_MAXIMO = 62
    private const val CENTAVOS_MAXIMO = 9_000_000_000_000_000.0

    private val padraoMes = Regex("^\\d{4}-\\d{2}$")
    private val padraoDia = Regex("^\\d{4}-\\d{2}-\\d{2}$")

    fun montarPedido(chave: String): String =
        "{" + listOf(
            "\"formato_consulta\":$FORMATO_CONSULTA",
            "\"consulta\":\"gastos\"",
            "\"chave\":" + Json.texto(chave),
        ).joinToString(",") + "}"

    /**
     * O resumo reescrito no mesmo formato da resposta do script (ok, formato_consulta, gastos), para guardar a última cópia e
     * ler de novo com [lerResposta]. Só totais e nomes de categoria: nunca a chave nem texto de aviso.
     */
    fun paraTexto(g: Gastos): String {
        fun mes(m: MesGasto) = "{" + listOfNotNull(
            "\"mes\":" + Json.texto(m.mes), "\"inicio\":" + Json.texto(m.inicio),
            "\"recebi\":${m.recebi}", "\"salario\":${m.salario}", "\"outras\":${m.outras}", "\"rendimento\":${m.rendimento}",
            "\"gastei\":${m.gastei}", "\"sobrou\":${m.sobrou}", "\"sem_categoria\":${m.semCategoria}",
            m.gasteiAteOMesmoPonto?.let { "\"gastei_ate_o_mesmo_ponto\":$it" },
        ).joinToString(",") + "}"
        val meses = g.meses.joinToString(",", "[", "]") { mes(it) }
        val categorias = g.porCategoria.joinToString(",", "[", "]") {
            "{\"categoria\":" + Json.texto(it.categoria) + ",\"valores\":" + it.valores.joinToString(",", "[", "]") +
                (it.ateHoje?.let { v -> ",\"ate_hoje\":$v" } ?: "") + (it.ateOMesmoPonto?.let { v -> ",\"ate_o_mesmo_ponto\":$v" } ?: "") + "}"
        }
        val dias = g.dias.joinToString(",", "[", "]") { "{\"d\":" + Json.texto(it.dia) + ",\"v\":${it.valor}}" }
        val gastos = "{" + listOfNotNull(
            "\"formato\":$FORMATO_GASTOS", "\"gerado_em\":" + Json.texto(Horas.isoBrasil(g.geradoEmMs)),
            "\"mes_atual\":" + Json.texto(g.mesAtual), "\"inicio_mes_atual\":" + Json.texto(g.inicioMesAtual),
            "\"dias_decorridos\":${g.diasDecorridos}", g.mesAnterior?.let { "\"mes_anterior\":" + Json.texto(it) },
            g.primeiroGasto?.let { "\"primeiro_gasto\":" + Json.texto(it) }, g.gasteiAteHoje?.let { "\"gastei_ate_hoje\":$it" },
            "\"meses\":$meses", "\"por_categoria\":$categorias", "\"dias\":$dias",
            "\"dias_do_mes_anterior\":" + g.diasMesAnterior.joinToString(",", "[", "]"),
            "\"a_classificar\":${g.aClassificar}", "\"sem_salario_ha_dias\":${g.semSalarioHaDias ?: "null"}",
        ).joinToString(",") + "}"
        return "{\"ok\":true,\"formato_consulta\":$FORMATO_CONSULTA,\"gastos\":$gastos}"
    }

    sealed class Resposta {
        data class Ok(val gastos: Gastos) : Resposta()
        data class Erro(val codigo: String) : Resposta()
        /** O script (ou o app) fala uma versão do formato que o outro lado não conhece: atualizar o app. */
        data class FormatoDesconhecido(val versao: Int) : Resposta()
        /** Não é a resposta do script (página de login do Google, HTML de erro, JSON quebrado ou fora do formato). */
        data object Ilegivel : Resposta()
    }

    fun lerResposta(corpo: String): Resposta {
        val raiz = runCatching { Json.ler(corpo.trim()) }.getOrNull() as? Map<*, *> ?: return Resposta.Ilegivel
        val ok = raiz["ok"] as? Boolean ?: return Resposta.Ilegivel
        if (!ok) return Resposta.Erro(raiz["erro"] as? String ?: "erro_sem_nome")
        val formato = inteiro(raiz["formato_consulta"]) ?: return Resposta.Ilegivel
        if (formato != FORMATO_CONSULTA) return Resposta.FormatoDesconhecido(formato)
        val gastos = raiz["gastos"] as? Map<*, *> ?: return Resposta.Ilegivel
        val formatoGastos = inteiro(gastos["formato"]) ?: return Resposta.Ilegivel
        if (formatoGastos != FORMATO_GASTOS) return Resposta.FormatoDesconhecido(formatoGastos)
        return runCatching { Resposta.Ok(lerGastos(gastos)) }.getOrElse { Resposta.Ilegivel }
    }

    private fun lerGastos(g: Map<*, *>): Gastos {
        val meses = lista(g["meses"], MESES_MAXIMO).map { m ->
            val mapa = m as? Map<*, *> ?: error("mês")
            MesGasto(
                mes = texto(mapa["mes"], padraoMes), inicio = texto(mapa["inicio"], padraoDia),
                recebi = centavos(mapa["recebi"]), salario = centavos(mapa["salario"]), outras = centavos(mapa["outras"]),
                rendimento = centavos(mapa["rendimento"]), gastei = centavos(mapa["gastei"]), sobrou = centavos(mapa["sobrou"]),
                semCategoria = centavos(mapa["sem_categoria"]),
                gasteiAteOMesmoPonto = opcional(mapa, "gastei_ate_o_mesmo_ponto"),
            )
        }
        val categorias = lista(g["por_categoria"], CATEGORIAS_MAXIMO).map { c ->
            val mapa = c as? Map<*, *> ?: error("categoria")
            val valores = lista(mapa["valores"], MESES_MAXIMO).map { centavos(it) }
            check(valores.size == meses.size) { "um valor por mês" }
            GastoCategoria((mapa["categoria"] as? String ?: error("nome")).take(TAMANHO_MAXIMO_DE_NOME), valores,
                ateHoje = opcional(mapa, "ate_hoje"), ateOMesmoPonto = opcional(mapa, "ate_o_mesmo_ponto"))
        }
        val dias = lista(g["dias"], DIAS_MAXIMO).map { d ->
            val mapa = d as? Map<*, *> ?: error("dia")
            GastoDia(texto(mapa["d"], padraoDia), centavos(mapa["v"]))
        }
        val diasSemSalario = g["sem_salario_ha_dias"]
        return Gastos(
            geradoEmMs = Horas.paraMs(g["gerado_em"] as? String ?: error("gerado_em")),
            mesAtual = texto(g["mes_atual"], padraoMes),
            inicioMesAtual = texto(g["inicio_mes_atual"], padraoDia),
            diasDecorridos = naoNegativo(g["dias_decorridos"]),
            meses = meses, porCategoria = categorias, dias = dias,
            aClassificar = naoNegativo(g["a_classificar"]),
            semSalarioHaDias = if (diasSemSalario == null) null else naoNegativo(diasSemSalario),
            diasMesAnterior = if ("dias_do_mes_anterior" in g) lista(g["dias_do_mes_anterior"], DIAS_MAXIMO).map { centavos(it) } else emptyList(),
            mesAnterior = g["mes_anterior"]?.let { texto(it, padraoMes) },
            primeiroGasto = g["primeiro_gasto"]?.let { texto(it, padraoDia) }, // null: nenhum gasto ainda
            gasteiAteHoje = opcional(g, "gastei_ate_hoje"),
        )
    }

    private fun lista(v: Any?, maximo: Int): List<*> {
        val l = v as? List<*> ?: error("lista")
        check(l.size <= maximo) { "lista grande demais" }
        return l
    }

    private fun texto(v: Any?, padrao: Regex): String = (v as? String)?.takeIf { padrao.matches(it) } ?: error("texto fora do formato")

    /** Número inteiro, sem casas, ou null. */
    private fun inteiro(v: Any?): Int? {
        val d = v as? Double ?: return null
        return if (d == Math.floor(d) && d in Int.MIN_VALUE.toDouble()..Int.MAX_VALUE.toDouble()) d.toInt() else null
    }

    private fun naoNegativo(v: Any?): Int = inteiro(v)?.takeIf { it >= 0 } ?: error("número fora do formato")

    /** Campo que pode não vir. Se veio, tem que ser centavos. */
    private fun opcional(mapa: Map<*, *>, nome: String): Long? = if (nome in mapa) centavos(mapa[nome]) else null

    /** Centavos inteiros (podem ser negativos: estorno maior que as compras do dia). */
    private fun centavos(v: Any?): Long {
        val d = v as? Double ?: error("não é número")
        check(d == Math.floor(d) && d in -CENTAVOS_MAXIMO..CENTAVOS_MAXIMO) { "centavos fora do formato" }
        return d.toLong()
    }
}
