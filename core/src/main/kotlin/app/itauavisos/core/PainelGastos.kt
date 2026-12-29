package app.itauavisos.core

import java.time.LocalDate
import java.time.temporal.ChronoUnit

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

    /** Reais inteiros, para caber no calendário: 123456 vira "1.235". */
    fun inteiros(centavos: Long): String {
        val absoluto = ((if (centavos < 0) -centavos else centavos) + 50) / 100
        val texto = absoluto.toString().reversed().chunked(3).joinToString(".").reversed()
        return if (centavos < 0 && absoluto > 0) "-$texto" else texto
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

/**
 * Uma categoria na tela, até hoje. [fracao] é o tamanho da barra (0 a 1) e [marca] a posição do traço do mês passado até o mesmo dia
 * (null se não há com o que comparar). [semCategoria] é a barra cinza do fim.
 */
data class LinhaCategoria(val nome: String, val valor: Long, val fracao: Float, val marca: Float?, val semCategoria: Boolean = false,
    /** O valor do traço em palavras, para o leitor de tela. */
    val antes: String? = null,
    /** O que o script chama de categoria (de uma das dele, o código): é por ela que a tela abre e desenha, e nunca pelo nome. */
    val chave: String = nome)

/** O gasto somado dia a dia: este mês até hoje e o mês passado inteiro. [maximo] é o topo do gráfico (sempre 1 ou mais). */
data class Ritmo(
    val atual: List<Long>,
    val anterior: List<Long>,
    val maximo: Long,
    /** Valores redondos, em centavos, para as linhas de referência do fundo. */
    val referencias: List<Long>,
    val nomeAtual: String,
    val nomeAnterior: String,
    /** "7/1": o primeiro dia do gráfico. */
    val inicio: String,
    /** "fim do mês", ou null quando este mês já passou do tamanho do anterior (a ponta direita é hoje, e o mês não fechou). */
    val fim: String?,
    /** O gráfico em palavras, para o leitor de tela. */
    val descricao: String,
)

/** Uma barra de "até o mesmo dia de cada mês" (no lugar da linha, enquanto o script não manda os dias do mês passado). */
data class BarraMes(val nome: String, val valor: Long, val fracao: Float)

/** Um dia no calendário. [tom] vai de 0 (sem gasto) a 4 (o mais escuro); o valor está sempre escrito em [texto], em reais inteiros. */
data class CelulaDia(val dia: Int, val texto: String, val tom: Int)

/** Uma linha do calendário: sete dias de segunda a domingo (null fora do período) e o total da semana, em reais inteiros. */
data class SemanaCalendario(val dias: List<CelulaDia?>, val total: String)

/** Um mês da lista "Meses": barra do que gastei, traço no que recebi, o resultado em palavras e os dois [valores] por escrito. */
data class LinhaMes(val nome: String, val fracao: Float, val marca: Float?, val situacao: String, val valores: String)

/**
 * Tudo o que a tela Gastos mostra, já em texto e proporção. Só conta e formata o resumo recebido do script: nenhum texto vindo
 * do script (nome de categoria) é interpretado, só exibido. Desenho: docs/superpowers/specs/2026-12-22-tela-gastos-ritmo-design.md.
 */
data class PainelGastos(
    /** "Janeiro, desde 7/1". */
    val cabecalho: String,
    /** "Atualizado em 18/12 10:00". */
    val atualizadoEm: String,
    /** "Gastei até hoje", ou "Gastei no mês" quando a lista de dias veio cortada e o script é antigo. */
    val rotuloGastei: String,
    val gastei: String,
    /** A comparação com o mês passado até o mesmo dia, em palavras, ou por que ela não existe. */
    val frase: String,
    /** Para o desenho e a cor da frase; null quando está igual ou não há com o que comparar. */
    val sentido: Sentido?,
    val ritmo: Ritmo?,
    val mesmoPonto: List<BarraMes>,
    /** Null quando não há entrada no mês, e [semEntrada] diz. "- R$ 600,00" quando ele devolveu mais do que recebeu, e [notaRecebi] diz. */
    val recebi: String?,
    /** O que gastei até hoje contra o que recebi, em palavras. Não é o saldo: ele está no alto ([PainelLivre]). */
    val contraRecebi: String?,
    val sentidoRecebi: Sentido?,
    val semEntrada: String?,
    /** O que ele devolveu de parte de alguém (Divisão), embaixo do Recebi: o valor já vem do script com o desconto. */
    val notaRecebi: String?,
    val categorias: List<LinhaCategoria>,
    /** A barra de "Onde foi" é feita de quadradinhos: quanto cada um vale, em centavos, e quantos cabem na maior barra. */
    val valorDoQuadrado: Long,
    val quadradosNaMaior: Float,
    val fraseCategorias: String?,
    /** O que o traço das categorias quer dizer; null se nenhuma tem traço. */
    val legendaMarca: String?,
    val esperamCategoria: String?,
    val fraseSemana: String?,
    val semanas: List<SemanaCalendario>,
    /** Quando a lista de dias veio cortada (mês aberto há muito tempo). */
    val avisoDiasCortados: String?,
    /** Vazio enquanto só existe um mês. */
    val meses: List<LinhaMes>,
    /** Em destaque: o Salário do mês não foi classificado. */
    val avisoSalario: String?,
    /** Em destaque: o resumo tem mais de 24 horas. */
    val avisoVelho: String?,
)

/** Gastei mais ou menos que no mês passado até o mesmo dia. */
enum class Sentido { A_MAIS, A_MENOS }

/** Em que pé estão as escolhas de categoria que os números do script podem ainda não ter. */
enum class Escolhas { NENHUMA, A_CAMINHO, MUITAS_A_CAMINHO, PARADAS }

object ConstrutorPainel {
    const val VELHO_APOS_MS = 24L * 60 * 60 * 1000
    const val SEM_CATEGORIA = "Sem categoria"
    private const val BARRAS_DO_MESMO_PONTO = 4
    private const val QUADRADOS_NO_MAXIMO = 20

    /**
     * [esperamNoApp]: quantos movimentos esperam categoria no celular. [escolhas]: se há escolha que as barras ainda não mostram, e se
     * ela está indo ou parada (sem internet, chave recusada). [devolvi]: quanto foi para Divisão neste mês, que o Recebi do script já
     * descontou. [nomeDa]: o nome para a tela de cada categoria do script. [foraDaComparacao]: as que não se comparam com o mês passado.
     * [destinoDe]: para onde foi a categoria que ele juntou a outra ou apagou. Os três vêm do caderno ([LivroCategorias]).
     */
    fun montar(
        recebido: Gastos, agoraMs: Long, esperamNoApp: Int = 0, escolhas: Escolhas = Escolhas.NENHUMA, devolvi: Long = 0,
        nomeDa: (String) -> String = { it }, foraDaComparacao: Set<String> = emptySet(), destinoDe: (String) -> String = { it },
    ): PainelGastos {
        val g = recebido.copy(porCategoria = noDestino(recebido.porCategoria, destinoDe))
        val atual = g.meses.firstOrNull { it.mes == g.mesAtual } ?: g.meses.firstOrNull()
        val pos = if (atual == null) 0 else g.meses.indexOf(atual)
        // O script deixa de fora o mês sem lançamentos. Se o próximo da lista não é o mês imediatamente anterior, não há
        // "mês passado" para comparar (senão um mês mais velho passaria por ele).
        val vizinho = if (atual == null) null else g.meses.getOrNull(pos + 1)?.takeIf { it.mes == nomeDoAnterior(g, atual) }
        // Mês registrado só a partir do meio parece barato: comparar com ele diria sempre "a mais".
        val anterior = vizinho?.takeIf { registradoInteiro(g, it) }
        // Este mês já tem mais dias que o passado inteiro teve: a comparação é com ele todo, e a tela diz isso.
        val diasDoAnterior = if (atual == null || anterior == null) null else diasEntre(anterior.inicio, atual.inicio)
        val inteiro = diasDoAnterior?.takeIf { g.diasDecorridos > it }

        // O gastei do mês inclui parcela que vence depois de hoje; os dias não. Com a lista cortada, vale o total pronto do script.
        val completo = g.dias.size >= g.diasDecorridos && g.dias.isNotEmpty()
        val sabeHoje = completo || g.gasteiAteHoje != null
        val gastei = atual?.gastei ?: 0L
        val ateHoje = if (completo) g.dias.sumOf { it.valor } else g.gasteiAteHoje ?: gastei
        val recebi = atual?.recebi ?: 0L

        val ritmo = if (atual == null || anterior == null || !completo || g.diasMesAnterior.isEmpty()) null else ritmo(g, atual, anterior, inteiro)
        val (categorias, maior) = categorias(g, pos, atual, if (sabeHoje) ateHoje else null, anterior, inteiro != null, nomeDa, foraDaComparacao)
        val vale = valorDoQuadrado(maior)
        val (frase, sentido) = frase(g, atual, vizinho, ateHoje, inteiro)
        val temMarca = categorias.any { it.marca != null }
        return PainelGastos(
            cabecalho = if (atual == null) "Sem meses ainda" else TextosGastos.mes(atual.mes) + ", desde " + TextosGastos.diaCurto(atual.inicio),
            atualizadoEm = "Atualizado em " + Horas.curtaBrasil(g.geradoEmMs),
            rotuloGastei = if (sabeHoje) "Gastei até hoje" else "Gastei no mês",
            gastei = TextosGastos.reais(ateHoje),
            frase = frase,
            sentido = sentido,
            ritmo = ritmo,
            mesmoPonto = if (ritmo != null || atual == null || anterior == null) emptyList() else mesmoPonto(g, atual, ateHoje),
            recebi = when {
                recebi > 0 -> TextosGastos.reais(recebi)
                recebi < 0 -> "- " + TextosGastos.reais(-recebi)
                else -> null
            },
            contraRecebi = when {
                recebi <= 0 -> null
                ateHoje > recebi -> "Gastei ${TextosGastos.reais(ateHoje - recebi)} a mais do que recebi."
                ateHoje < recebi -> "Recebi ${TextosGastos.reais(recebi - ateHoje)} a mais do que gastei."
                else -> "Gastei o mesmo que recebi."
            },
            sentidoRecebi = if (recebi <= 0 || ateHoje == recebi) null else if (ateHoje > recebi) Sentido.A_MAIS else Sentido.A_MENOS,
            semEntrada = if (recebi != 0L) null else "Nenhuma entrada registrada neste mês ainda.",
            notaRecebi = when {
                recebi < 0 -> "Devolvi ${TextosGastos.reais(-recebi)} a mais do que recebi neste mês"
                recebi > 0 && devolvi > 0 -> "Já sem ${TextosGastos.reais(devolvi)} que devolvi"
                else -> null
            },
            categorias = categorias,
            valorDoQuadrado = vale,
            quadradosNaMaior = maior.toFloat() / vale,
            fraseCategorias = when {
                !temAteHoje(g) && gastei > ateHoje -> "Inclui o que ainda vence neste mês."
                anterior == null -> null
                else -> maiorAlta(g, TextosGastos.mes(anterior.mes).lowercase(), nomeDa, foraDaComparacao)
            },
            legendaMarca = if (temMarca && anterior != null) TextosGastos.mes(anterior.mes) + ateQuando(inteiro != null) else null,
            esperamCategoria = listOfNotNull(
                when (esperamNoApp) {
                    0 -> null
                    1 -> "1 espera categoria, no começo desta tela."
                    else -> "$esperamNoApp esperam categoria, no começo desta tela."
                },
                when (escolhas) {
                    Escolhas.NENHUMA -> null
                    Escolhas.A_CAMINHO -> "As categorias que você escolheu entram nestes números em até 5 minutos. Depois disso, toque em Atualizar."
                    Escolhas.MUITAS_A_CAMINHO -> "São muitos gastos a caminho do script: eles entram nestes números aos poucos, em até uma hora. Depois disso, toque em Atualizar."
                    Escolhas.PARADAS -> "As categorias que você escolheu estão guardadas e entram nestes números quando o envio voltar."
                },
            ).joinToString(" ").ifEmpty { null },
            fraseSemana = fraseSemana(g, completo && vizinho != null),
            semanas = calendario(g.dias),
            avisoDiasCortados = if (g.dias.size < g.diasDecorridos) "Mostrando só os últimos ${g.dias.size} dias do mês." else null,
            meses = if (g.meses.size < 2) emptyList() else meses(g, atual, ateHoje),
            avisoSalario = g.semSalarioHaDias?.let { "Salário do mês ainda sem classificar (há $it dias). Marque o Salário nos cards ou na Lista de gastos." },
            avisoVelho = if (agoraMs - g.geradoEmMs > VELHO_APOS_MS)
                "Estes números são de " + Horas.curtaBrasil(g.geradoEmMs) + ", há mais de 24 horas. O script pode ter parado: veja o diagnóstico, em Verificações."
            else null,
        )
    }

    private fun frase(g: Gastos, atual: MesGasto?, anterior: MesGasto?, ateHoje: Long, inteiro: Int?): Pair<String, Sentido?> {
        val primeiro = g.primeiroGasto
        if (atual == null || g.meses.size < 2) {
            return (if (atual != null && primeiro != null && primeiro < atual.inicio) "Os meses anteriores não couberam no resumo. Por isso não há comparação."
                else "Este é o primeiro mês. A comparação aparece quando o próximo começar.") to null
        }
        val antes = anterior?.gasteiAteOMesmoPonto
        val nome = TextosGastos.mes(nomeDoAnterior(g, atual) ?: "").lowercase()
        val quando = nome + ateQuando(inteiro != null) + if (inteiro != null) " ($inteiro dias)" else ""
        return when {
            antes == null || (primeiro != null && primeiro >= atual.inicio) -> "Não há gastos de $nome para comparar." to null
            !registradoInteiro(g, anterior) -> TextosGastos.mes(anterior.mes) + " começou a ser registrado no dia ${TextosGastos.diaDoMes(primeiro ?: "")}. " +
                "A comparação aparece no próximo mês." to null
            antes == ateHoje -> "Igual a $quando." to null
            else -> TextosGastos.diferenca(ateHoje, antes) + " que em $quando." to if (ateHoje > antes) Sentido.A_MAIS else Sentido.A_MENOS
        }
    }

    private fun ateQuando(inteiro: Boolean): String = if (inteiro) " inteiro" else " até o mesmo dia"

    /** O mês já estava sendo registrado desde o começo? O script antigo não diz: vale como sim. */
    private fun registradoInteiro(g: Gastos, m: MesGasto): Boolean = g.primeiroGasto == null || g.primeiroGasto <= m.inicio

    private fun nomeDoAnterior(g: Gastos, atual: MesGasto): String? = g.mesAnterior ?: mesAnteriorDe(atual.mes)

    /** Quantos dias vão de [de] até [ate]; null se uma das datas não existe no calendário. */
    private fun diasEntre(de: String, ate: String): Int? =
        runCatching { ChronoUnit.DAYS.between(LocalDate.parse(de), LocalDate.parse(ate)).toInt() }.getOrNull()

    private fun ritmo(g: Gastos, atual: MesGasto, anterior: MesGasto, inteiro: Int?): Ritmo {
        val esta = acumular(g.dias.map { it.valor })
        val passada = acumular(g.diasMesAnterior)
        val nome = TextosGastos.mes(atual.mes)
        val nomeAntes = TextosGastos.mes(anterior.mes)
        return Ritmo(
            atual = esta, anterior = passada, maximo = maxOf(esta.max(), passada.max(), 1L),
            referencias = referencias(maxOf(esta.max(), passada.max(), 1L)),
            nomeAtual = nome, nomeAnterior = nomeAntes, inicio = TextosGastos.diaCurto(atual.inicio),
            fim = if (esta.size < passada.size) "fim do mês" else null,
            descricao = "Gasto somado dia a dia. $nome está em ${TextosGastos.reais(esta.last())}. " +
                if (inteiro != null) "$nomeAntes inteiro, com $inteiro dias, fechou em ${TextosGastos.reais(passada.last())}."
                else "$nomeAntes estava em ${TextosGastos.reais(passada[minOf(esta.size, passada.size) - 1])} no mesmo dia e fechou em " +
                    "${TextosGastos.reais(passada.last())}.",
        )
    }

    /** De 1 a 4 valores redondos (1, 2 ou 5 vezes 10, 100...) até [maximo]; nenhum abaixo de R$ 1. */
    internal fun referencias(maximo: Long): List<Long> {
        var base = 100L
        while (true) {
            for (m in listOf(1L, 2L, 5L)) {
                val passo = base * m
                if (maximo / passo <= 3) return (1..maximo / passo).map { it * passo }
            }
            base *= 10
        }
    }

    private fun acumular(dias: List<Long>): List<Long> = dias.runningReduce { soma, v -> soma + v }

    private fun mesmoPonto(g: Gastos, atual: MesGasto, ateHoje: Long): List<BarraMes> {
        val valores = g.meses.filter { it == atual || registradoInteiro(g, it) }.mapNotNull { m ->
            val v = if (m == atual) ateHoje else m.gasteiAteOMesmoPonto
            if (v == null) null else TextosGastos.mes(m.mes) to v
        }.take(BARRAS_DO_MESMO_PONTO)
        if (valores.size < 2) return emptyList()
        val maior = valores.maxOf { it.second }.coerceAtLeast(1L)
        return valores.map { (nome, v) -> BarraMes(nome, v, proporcao(v, maior)) }
    }

    /** O menor valor redondo (1, 2 ou 5 vezes R$ 1, 10, 100...) que deixa a maior barra com até 20 quadradinhos. */
    internal fun valorDoQuadrado(maior: Long): Long {
        var base = 100L
        while (true) {
            for (m in listOf(1L, 2L, 5L)) if (maior <= base * m * QUADRADOS_NO_MAXIMO) return base * m
            base *= 10
        }
    }

    /** As que foram para o mesmo lugar viram uma linha só, com a soma: a que ele apagou some na hora, também dos meses que já não estão no celular. */
    private fun noDestino(categorias: List<GastoCategoria>, destinoDe: (String) -> String): List<GastoCategoria> =
        categorias.groupBy { destinoDe(it.categoria) }.map { (destino, l) ->
            // O script manda "até hoje" de todas ou de nenhuma: se faltar em uma, a soma não vale.
            fun soma(valor: (GastoCategoria) -> Long?): Long? = l.mapNotNull(valor).takeIf { it.size == l.size }?.sum()
            GastoCategoria(destino, l[0].valores.indices.map { i -> l.sumOf { it.valores.getOrElse(i) { 0L } } }, soma { it.ateHoje }, soma { it.ateOMesmoPonto })
        }

    /** As linhas e o valor que enche a barra maior. */
    private fun categorias(
        g: Gastos, pos: Int, atual: MesGasto?, ateHoje: Long?, anterior: MesGasto?, inteiro: Boolean, nomeDa: (String) -> String, fora: Set<String>,
    ): Pair<List<LinhaCategoria>, Long> {
        class Item(val chave: String, val valor: Long, val antes: Long)
        val itens = g.porCategoria.map { c ->
            Item(c.categoria, c.ateHoje.takeIf { ateHoje != null } ?: c.valores.getOrNull(pos) ?: 0L, if (anterior != null && c.categoria !in fora) c.ateOMesmoPonto ?: 0L else 0L)
        }.filter { it.valor != 0L || it.antes > 0L }.sortedByDescending { it.valor }
        val semNoMes = atual?.semCategoria ?: 0L
        // O sem categoria do mês também inclui parcela que ainda vence. Até hoje, ele é o que falta para as categorias somarem os dias.
        val sem = if (ateHoje == null || !temAteHoje(g)) semNoMes
            else (ateHoje - g.porCategoria.sumOf { it.ateHoje ?: 0L }).coerceIn(0L, maxOf(semNoMes, 0L))
        val maior = maxOf(itens.maxOfOrNull { maxOf(it.valor, it.antes) } ?: 0L, sem, 1L)
        val nomeAntes = TextosGastos.mes(anterior?.mes ?: "").lowercase()
        val linhas = itens.map {
            LinhaCategoria(nomeDa(it.chave), it.valor, proporcao(it.valor, maior), if (it.antes > 0L) proporcao(it.antes, maior) else null,
                antes = if (it.antes > 0L) TextosGastos.reais(it.antes) + " em $nomeAntes" + ateQuando(inteiro) else null, chave = it.chave)
        }
        return (if (sem == 0L) linhas else linhas + LinhaCategoria(SEM_CATEGORIA, sem, proporcao(sem, maior), null, semCategoria = true)) to maior
    }

    /** O script mandou o gasto até hoje de cada categoria (0.9.0 em diante). Sem categorias, não falta nada. */
    private fun temAteHoje(g: Gastos): Boolean = g.porCategoria.all { it.ateHoje != null }

    /** A categoria que mais subiu até o mesmo dia; null se nenhuma subiu ou se o script não mandou a comparação. */
    private fun maiorAlta(g: Gastos, nomeAntes: String, nomeDa: (String) -> String, fora: Set<String>): String? {
        val (categoria, alta) = g.porCategoria.filter { it.categoria !in fora }.mapNotNull { c ->
            val hoje = c.ateHoje
            val antes = c.ateOMesmoPonto
            if (hoje == null || antes == null) null else c.categoria to hoje - antes
        }.maxByOrNull { it.second } ?: return null
        return if (alta <= 0) null else "${nomeDa(categoria)} foi o que mais subiu: ${TextosGastos.reais(alta)} a mais que em $nomeAntes."
    }

    /** Os dias do mês anterior vêm logo antes dos deste mês, então as duas semanas podem atravessar a virada. */
    private fun fraseSemana(g: Gastos, podeJuntar: Boolean): String? {
        val dias = (if (podeJuntar) g.diasMesAnterior else emptyList()) + g.dias.map { it.valor }
        if (dias.size < 14) return null
        val desde = runCatching { LocalDate.parse(g.dias.last().dia).minusDays(13).toString() }.getOrNull() ?: return null
        if (g.primeiroGasto != null && g.primeiroGasto > desde) return null // parte dos 14 dias não foi registrada: sairia zero
        return "Últimos 7 dias: " + TextosGastos.reais(dias.takeLast(7).sum()) + ". Nos 7 anteriores: " +
            TextosGastos.reais(dias.dropLast(7).takeLast(7).sum()) + "."
    }

    private fun calendario(dias: List<GastoDia>): List<SemanaCalendario> {
        // O formato é conferido na leitura, mas "2027-02-31" passa por ele: um dia que não existe tira só o calendário, não a tela.
        val datas = dias.map { d -> runCatching { LocalDate.parse(d.dia) }.getOrNull() ?: return emptyList() }
        return dias.zip(datas).groupBy { (_, data) -> data.minusDays((data.dayOfWeek.value - 1).toLong()) }.toSortedMap().values.map { semana ->
            val celulas = arrayOfNulls<CelulaDia>(7)
            semana.forEach { (d, data) ->
                celulas[data.dayOfWeek.value - 1] = CelulaDia(data.dayOfMonth, TextosGastos.inteiros(d.valor), tom(d.valor))
            }
            SemanaCalendario(celulas.toList(), TextosGastos.inteiros(semana.sumOf { it.first.valor }))
        }
    }

    /** Faixas fixas (até R$ 50, 100, 200 e acima), para a mesma cor querer dizer o mesmo valor todo dia. */
    private fun tom(centavos: Long): Int = when {
        centavos <= 0 -> 0
        centavos < 50_00 -> 1
        centavos < 100_00 -> 2
        centavos < 200_00 -> 3
        else -> 4
    }

    /** O mês de agora conta só até hoje, como o número do começo da tela: o que ainda vence tem a sua linha. */
    private fun meses(g: Gastos, atual: MesGasto?, ateHoje: Long): List<LinhaMes> {
        val maior = g.meses.maxOf { maxOf(it.gastei, it.recebi) }.coerceAtLeast(1L)
        return g.meses.map { m ->
            val gastei = if (m == atual) ateHoje else m.gastei
            LinhaMes(
                nome = TextosGastos.mes(m.mes), fracao = proporcao(gastei, maior), marca = if (m.recebi > 0) proporcao(m.recebi, maior) else null,
                situacao = when {
                    m == atual -> "até agora"
                    m.recebi < 0 -> "devolvi " + TextosGastos.reais(-m.recebi) + " a mais do que recebi"
                    m.recebi == 0L -> "sem entradas registradas"
                    m.sobrou < 0 -> "faltou " + TextosGastos.reais(-m.sobrou)
                    else -> "sobrou " + TextosGastos.reais(m.sobrou)
                },
                valores = "Gastei " + TextosGastos.reais(gastei) + if (m.recebi > 0) " · Recebi " + TextosGastos.reais(m.recebi) else "",
            )
        }
    }

    /** "2027-01" vira "2026-12". Fora do formato, devolve null (nunca bate com nenhum mês). */
    private fun mesAnteriorDe(mes: String): String? {
        val ano = mes.substringBefore('-').toIntOrNull() ?: return null
        val n = mes.substringAfter('-', "").toIntOrNull() ?: return null
        return if (n == 1) "%04d-12".format(ano - 1) else "%04d-%02d".format(ano, n - 1)
    }

    private fun proporcao(valor: Long, maior: Long): Float = if (valor <= 0) 0f else (valor.toFloat() / maior).coerceIn(0f, 1f)
}
