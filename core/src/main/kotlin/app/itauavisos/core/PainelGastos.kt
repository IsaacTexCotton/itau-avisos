package app.itauavisos.core

/** Dinheiro e nomes de mês como o Isaac lê: "R$ 1.234,56", "Janeiro". Sem depender de idioma do aparelho. */
object TextosGastos {
    private val meses = listOf(
        "Janeiro", "Fevereiro", "Março", "Abril", "Maio", "Junho",
        "Julho", "Agosto", "Setembro", "Outubro", "Novembro", "Dezembro",
    )

    fun reais(centavos: Long): String {
        val absoluto = if (centavos < 0) -centavos else centavos
        val inteiro = (absoluto / 100).toString().reversed().chunked(3).joinToString(".").reversed()
        val resto = (absoluto % 100).toString().padStart(2, '0')
        return (if (centavos < 0) "-" else "") + "R$ $inteiro,$resto"
    }

    /** "2027-01" vira "Janeiro". Fora do formato, devolve o próprio texto (nunca falha na tela). */
    fun mes(mes: String): String {
        val n = mes.substringAfter('-', "").toIntOrNull() ?: return mes
        return meses.getOrNull(n - 1) ?: mes
    }

    /** "2027-01-07" vira 7. */
    fun diaDoMes(dia: String): Int = dia.takeLast(2).toIntOrNull() ?: 0

    /** "2027-01-07" vira "7/1". */
    fun diaCurto(dia: String): String {
        val mes = dia.substring(5, 7).toIntOrNull() ?: return dia
        return "${diaDoMes(dia)}/$mes"
    }

    /** "R$ 5,00 a mais", "R$ 5,00 a menos" ou "igual". */
    fun diferenca(agora: Long, antes: Long): String = when {
        agora > antes -> reais(agora - antes) + " a mais"
        agora < antes -> reais(antes - agora) + " a menos"
        else -> "igual"
    }
}

/** Uma categoria na tela: o gasto neste mês e, ao lado, o do mês anterior. [fracao] e [fracaoAnterior] vão de 0 a 1 (tamanho da barra). */
data class LinhaCategoria(val nome: String, val atual: Long, val anterior: Long?, val fracao: Float, val fracaoAnterior: Float)

/** Um dia do mês na tela. [fracao] vai de 0 a 1; estorno (valor negativo) vira barra vazia. */
data class LinhaDia(val rotulo: String, val valor: Long, val fracao: Float)

/** Um mês da lista "Meses". */
data class LinhaMes(val nome: String, val gastei: Long, val recebi: Long, val sobrou: Long)

/**
 * Tudo o que a tela Gastos mostra, já em texto e proporção. Só conta e formata o resumo recebido do script: nenhum texto vindo
 * do script (nome de categoria) é interpretado, só exibido.
 */
data class PainelGastos(
    val cabecalho: String,
    val recebi: String,
    val gastei: String,
    val sobrou: String,
    val sobrouNegativo: Boolean,
    /** Linhas de comparação com o mês anterior (total e "até o mesmo dia"); vazio se só há um mês. */
    val comparacao: List<String>,
    val mesAnterior: String?,
    val categorias: List<LinhaCategoria>,
    val dias: List<LinhaDia>,
    /** Quando a lista de dias veio cortada (mês aberto há muito tempo). */
    val avisoDiasCortados: String?,
    val meses: List<LinhaMes>,
    val semCategoria: String?,
    /** Em destaque: o Salário do mês não foi classificado. */
    val avisoSalario: String?,
    /** Em destaque: o resumo tem mais de 24 horas. */
    val avisoVelho: String?,
    /** "Atualizado em 18/12 10:00". */
    val atualizadoEm: String,
)

object ConstrutorPainel {
    const val VELHO_APOS_MS = 24L * 60 * 60 * 1000

    fun montar(g: Gastos, agoraMs: Long): PainelGastos {
        val atual = g.meses.firstOrNull { it.mes == g.mesAtual } ?: g.meses.firstOrNull()
        // O script deixa de fora o mês sem lançamentos. Se o próximo da lista não é o mês imediatamente anterior, não há
        // "mês passado" para comparar (senão um mês mais velho passaria por ele).
        val anterior = if (atual == null) null else g.meses.getOrNull(g.meses.indexOf(atual) + 1)?.takeIf { mesAnteriorDe(atual.mes) == it.mes }
        val posAtual = if (atual == null) 0 else g.meses.indexOf(atual)
        val posAnterior = if (anterior == null) -1 else g.meses.indexOf(anterior)

        val comparacao = buildList {
            if (atual != null && anterior != null) {
                val nome = TextosGastos.mes(anterior.mes)
                add("No mês todo, $nome fechou em " + TextosGastos.reais(anterior.gastei) + " e este está em " +
                    TextosGastos.reais(atual.gastei) + " (" + TextosGastos.diferenca(atual.gastei, anterior.gastei) + ").")
                anterior.gasteiAteOMesmoPonto?.let {
                    add("Até o mesmo dia de $nome você tinha gasto " + TextosGastos.reais(it) + ": hoje " +
                        TextosGastos.diferenca(atual.gastei, it).let { d -> if (d == "igual") "está igual" else "está $d" } + ".")
                }
            }
        }

        val linhas = g.porCategoria.filter { c ->
            (c.valores.getOrNull(posAtual) ?: 0L) != 0L || (posAnterior >= 0 && (c.valores.getOrNull(posAnterior) ?: 0L) != 0L)
        }.sortedByDescending { it.valores.getOrNull(posAtual) ?: 0L }
        val maiorCategoria = linhas.maxOfOrNull { c ->
            maxOf(c.valores.getOrNull(posAtual) ?: 0L, if (posAnterior >= 0) c.valores.getOrNull(posAnterior) ?: 0L else 0L)
        }?.coerceAtLeast(1L) ?: 1L
        val categorias = linhas.map { c ->
            val a = c.valores.getOrNull(posAtual) ?: 0L
            val p = if (posAnterior >= 0) c.valores.getOrNull(posAnterior) ?: 0L else null
            LinhaCategoria(c.categoria, a, p, proporcao(a, maiorCategoria), proporcao(p ?: 0L, maiorCategoria))
        }

        val maiorDia = g.dias.maxOfOrNull { it.valor }?.coerceAtLeast(1L) ?: 1L
        val dias = g.dias.map { LinhaDia(TextosGastos.diaDoMes(it.dia).toString(), it.valor, proporcao(it.valor, maiorDia)) }
        val cortados = if (g.dias.size < g.diasDecorridos) "Mostrando só os últimos ${g.dias.size} dias do mês." else null

        // O valor é do mês atual; a contagem do script é de todos os meses. Por isso não ficam na mesma frase.
        val valorSem = atual?.semCategoria?.takeIf { it != 0L }
        val semCategoria = if (valorSem == null && g.aClassificar == 0) null else listOfNotNull(
            valorSem?.let { "Sem categoria neste mês: " + TextosGastos.reais(it) + "." },
            if (g.aClassificar > 0) "Ao todo, ${g.aClassificar} lançamento(s) esperam categoria (de todos os meses)." else null,
            "Escolha a categoria na planilha.",
        ).joinToString(" ")

        return PainelGastos(
            cabecalho = if (atual == null) "Sem meses ainda" else TextosGastos.mes(atual.mes) + ", do dia " + TextosGastos.diaDoMes(atual.inicio),
            recebi = TextosGastos.reais(atual?.recebi ?: 0L),
            gastei = TextosGastos.reais(atual?.gastei ?: 0L),
            sobrou = TextosGastos.reais(atual?.sobrou ?: 0L),
            sobrouNegativo = (atual?.sobrou ?: 0L) < 0,
            comparacao = comparacao,
            mesAnterior = anterior?.let { TextosGastos.mes(it.mes) },
            categorias = categorias,
            dias = dias,
            avisoDiasCortados = cortados,
            meses = g.meses.map { LinhaMes(TextosGastos.mes(it.mes), it.gastei, it.recebi, it.sobrou) },
            semCategoria = semCategoria,
            avisoSalario = g.semSalarioHaDias?.let { "Salário do mês ainda sem classificar (há $it dias). Classifique o Salário na planilha." },
            avisoVelho = if (agoraMs - g.geradoEmMs > VELHO_APOS_MS)
                "Estes números são de " + Horas.curtaBrasil(g.geradoEmMs) + ", há mais de 24 horas. O script pode ter parado: confira a planilha."
            else null,
            atualizadoEm = "Atualizado em " + Horas.curtaBrasil(g.geradoEmMs),
        )
    }

    /** "2027-01" vira "2026-12". Fora do formato, devolve null (nunca bate com nenhum mês). */
    private fun mesAnteriorDe(mes: String): String? {
        val ano = mes.substringBefore('-').toIntOrNull() ?: return null
        val n = mes.substringAfter('-', "").toIntOrNull() ?: return null
        return if (n == 1) "%04d-12".format(ano - 1) else "%04d-%02d".format(ano, n - 1)
    }

    private fun proporcao(valor: Long, maior: Long): Float = if (valor <= 0) 0f else (valor.toFloat() / maior).coerceIn(0f, 1f)
}
