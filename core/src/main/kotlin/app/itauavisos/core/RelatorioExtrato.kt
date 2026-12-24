package app.itauavisos.core

import kotlin.math.abs

/** O que só o leitor de PDF do app vê: letras que ele não conseguiu traduzir e texto deitado, que ficam de fora. */
data class MedidasPdf(val semTraducao: Int = 0, val deLado: Int = 0)

/**
 * O relatório da leitura do extrato, para o Isaac copiar e mandar: quantas linhas falharam e por qual motivo. Só contagens. Nada escrito no
 * PDF entra aqui, nem o tamanho de um nome ou de um valor: dois extratos com o mesmo desenho e dados diferentes dão o mesmo relatório.
 */
object RelatorioExtrato {
    private val reDataNoComeco = Regex("""^\d{2}/?\d{2}/?\d{4}""")
    private val reDinheiroNoFim = Regex("""\d{1,3}(\.?\d{3})*,\d{2}\D?$""")
    /** Um dinheiro inteiro, com alguma coisa antes ou depois que não é letra nem número: um sinal que o leitor não conhece. */
    private val reComSinal = Regex("""^([^\p{L}\d.,$]?)(?:R\$)?\d{1,3}(?:\.\d{3})*,\d{2}([^\p{L}\d.,]?)$""")
    private val rePedaco = Regex("""^[-−–\d.,]+$""")
    private const val NUMEROS = "0123456789.,"
    /** Os traços que um PDF usa como menos. Outro sinal qualquer é só contado, sem dizer qual. */
    private val TRACOS = "-\u00AD\u2010\u2011\u2012\u2013\u2014\u2015\u2212\uFE58\uFE63\uFF0D"

    private class Contas {
        var dataQuebrada = 0; var valorQuebrado = 0; var semValor = 0; var semData = 0; var cortados = 0; var sinalDiferente = 0
        /** Dias de saldos com um sinal que o app não conhece. Contam como saldo: separados, diriam quantos dias a conta ficou negativa. */
        val saldosSemSinal = ArrayList<String>()
        var semMenos = 0; var comMenosDemais = 0; var semLargura = 0; var emBloco = 0; var espacados = 0
        val sinais = sortedMapOf<String, Int>()
        val quebrados get() = dataQuebrada + valorQuebrado + cortados
    }

    fun montar(letras: List<Letra>, pdf: MedidasPdf, versao: String): String {
        val visiveis = letras.filter { it.texto.isNotBlank() }
        val a = LeitorExtrato.analisar(visiveis)
        val lido = LeitorExtrato.ler(letras)
        val c = contar(a)
        val extrato = (lido as? LeitorExtrato.Resultado.Lido)?.extrato
        val naoBatem = extrato?.let { ConferenciaExtrato.conferir(it).naoFecham }.orEmpty()
        val malLidos = naoBatem.zipWithNext().count { (x, y) -> x.diferenca + y.diferenca == 0L }
        val diasDeSaldo = extrato?.saldos?.keys.orEmpty() + c.saldosSemSinal
        val semSaldo = extrato?.linhas.orEmpty().map { it.dia }.distinct().count { diasDeSaldo.isEmpty() || it <= diasDeSaldo.min() || it > diasDeSaldo.max() }
        val coluna = (LeitorExtrato.ler(porColuna(a)) as? LeitorExtrato.Resultado.Lido)?.extrato
        return listOf(
            "Relatório da leitura do extrato · Canhoto $versao",
            "Só contagens: nenhum nome, valor, data ou número da conta.",
            "",
            "Mais provável: " + motivo(lido, a, c, pdf, naoBatem.size),
            "",
            "Resultado: " + if (lido is LeitorExtrato.Resultado.Erro) "não leu (${lido.motivo})" else "leu",
            "Páginas: ${visiveis.map { it.pagina }.distinct().size}, com cabeçalho de colunas: ${a.paginasComColunas}",
            "Colunas de valor e saldo achadas: " + if (a.colunas?.saldo != null) "sim" else "não",
            "Lançamentos lidos: ${a.achadas.count { it.valor != null && !it.futura }}",
            "Lançamentos futuros: ${a.achadas.count { it.valor != null && it.futura }}",
            "Linhas de saldo: ${a.achadas.count { it.valor == null } + c.saldosSemSinal.size}",
            "",
            "Linhas que o app não entendeu",
            "- data quebrada: ${c.dataQuebrada}",
            "- valor quebrado: ${c.valorQuebrado}",
            "- sinal de menos diferente: ${c.sinalDiferente}",
            "- sem valor: ${c.semValor}",
            "Linhas com valor e sem data: ${c.semData}",
            "Valores talvez cortados: ${c.cortados}",
            "Saídas sem o sinal de menos: ${c.semMenos}",
            "Entradas com sinal de menos: ${c.comMenosDemais}",
        ).plus(c.sinais.map { (nome, n) -> "Sinal $nome: $n" }).plus(listOf(
            "",
            "Letras do PDF",
            "- sem tradução: ${pdf.semTraducao}",
            "- de lado: ${pdf.deLado}",
            "Linhas com letra sem largura: ${c.semLargura}",
            "Linhas com várias letras num bloco: ${c.emBloco}",
            "Linhas com número espaçado: ${c.espacados}",
            "",
            "Conferência com o saldo",
            "Trechos conferidos: ${(diasDeSaldo.size - 1).coerceAtLeast(0)}",
            "Trechos que não batem: ${naoBatem.size}",
            "- saldos talvez mal lidos: $malLidos",
            "Dias sem saldo para comparar: $semSaldo",
            "Dias com saldos diferentes: ${diasComDoisSaldos(a)}",
            "",
            "Outra forma de ler, só para testar",
            "Leitura por coluna, lançamentos: ${coluna?.linhas?.size ?: 0}",
            "Leitura por coluna, trechos que não batem: ${coluna?.let { ConferenciaExtrato.conferir(it).naoFecham.size } ?: "não leu"}",
        )).joinToString("\n")
    }

    private fun motivo(lido: LeitorExtrato.Resultado, a: LeitorExtrato.Analise, c: Contas, pdf: MedidasPdf, naoBatem: Int): String {
        val erro = (lido as? LeitorExtrato.Resultado.Erro)?.motivo
        if (erro == LeitorExtrato.Motivo.SEM_TEXTO) return "o arquivo não tem texto para ler."
        if (erro == LeitorExtrato.Motivo.NAO_E_EXTRATO) return "o arquivo não parece um extrato da conta."
        val (nome, quantos) = listOf(
            "números ou datas quebrados em pedaços." to c.quebrados,
            "sinal de menos diferente do que o app conhece." to c.sinalDiferente,
            (if (pdf.semTraducao > 0) "letras que o PDF não traduz; o sinal de menos deve ser uma delas." else "saídas sem o sinal de menos.") to c.semMenos,
            "linhas sem data." to c.semData,
        ).maxBy { it.second }
        return when {
            quantos > 0 -> nome
            a.colunas?.saldo == null -> "não achei as colunas de valor e saldo."
            pdf.semTraducao > 0 -> "letras que o PDF não traduz."
            naoBatem > 0 -> "o saldo muda sem uma linha que explique, ou um saldo foi mal lido."
            else -> "nada de errado na leitura."
        }
    }

    private fun contar(a: LeitorExtrato.Analise): Contas {
        val c = Contas()
        for (f in a.soltas) entenderSolta(f, a.colunas, c)
        for (x in a.achadas) {
            if (temPedacoAntes(x.fila)) c.cortados++
            val tipo = LeituraAviso.normalizar(x.tipo).replace(" ", "")
            if (x.valor == null || x.futura) continue
            if (x.valor > 0 && SAIDAS.any { tipo.startsWith(it) }) c.semMenos++
            if (x.valor < 0 && ENTRADAS.any { tipo.startsWith(it) }) c.comMenosDemais++
        }
        for (f in a.filas) {
            val letras = f.palavras.flatMap { it.letras }
            if (!reDinheiroNoFim.containsMatchIn(texto(letras))) continue
            if (letras.any { it.largura <= 0f }) c.semLargura++
            if (letras.any { it.texto.length > 1 }) c.emBloco++
            val numero = finalDeDinheiro(letras)
            if (vaos(numero).let { v -> v.isNotEmpty() && v.max() - v.min() > IRREGULAR * f.tamanho }) c.espacados++
            if (!naColunaDoSaldo(f, a.colunas)) sinal(letras, numero, f.tamanho)?.let { c.sinais[it] = (c.sinais[it] ?: 0) + 1 }
        }
        return c
    }

    private val SAIDAS = listOf("compra", "pixenviado", "pagamento", "saida", "saque", "tarifa")
    private val ENTRADAS = listOf("pixrecebido", "salario", "estorno")

    private fun entenderSolta(f: LeitorExtrato.Fila, colunas: LeitorExtrato.Colunas?, c: Contas) {
        val junto = texto(f.palavras.flatMap { it.letras })
        val comData = reDataNoComeco.containsMatchIn(junto)
        val comDinheiro = reDinheiroNoFim.containsMatchIn(junto)
        when {
            !comData -> if (comDinheiro) c.semData++
            LeitorExtrato.data(f.palavras.first().texto) == null -> if (comDinheiro) c.dataQuebrada++
            reComSinal.matches(f.palavras.last().texto) ->
                if (naColunaDoSaldo(f, colunas)) c.saldosSemSinal.add(LeitorExtrato.data(f.palavras.first().texto).toString()) else c.sinalDiferente++
            comDinheiro -> c.valorQuebrado++
            else -> c.semValor++
        }
    }

    /** Antes do dinheiro lido, colado nele, há outro pedaço de número: o valor deve ser maior do que o app leu. */
    private fun temPedacoAntes(f: LeitorExtrato.Fila): Boolean = f.palavras.drop(1).zipWithNext().any { (antes, p) ->
        LeitorExtrato.valor(p.texto) != null && LeitorExtrato.valor(antes.texto) == null && rePedaco.matches(antes.texto) &&
            antes.texto.any { it.isDigit() } && p.x - antes.fim <= PERTO * f.tamanho
    }

    /** O nome do sinal na frente do número. Null: não há sinal. */
    private fun sinal(letras: List<Letra>, numero: List<Letra>, tamanho: Float): String? {
        val antes = letras.getOrNull(letras.size - numero.size - 1) ?: return null
        val t = antes.texto.singleOrNull() ?: return null
        val perto = numero.isNotEmpty() && numero.first().x - (antes.x + antes.largura) <= PERTO * tamanho
        return if (!perto || t.isLetterOrDigit() || t == '$') null else if (t in TRACOS) "U+%04X".format(t.code) else "desconhecido"
    }

    private fun naColunaDoSaldo(f: LeitorExtrato.Fila, colunas: LeitorExtrato.Colunas?): Boolean {
        val valor = colunas?.valor ?: return false
        val saldo = colunas.saldo ?: return false
        return f.palavras.last().fim.let { abs(it - saldo) < abs(it - valor) }
    }

    private fun diasComDoisSaldos(a: LeitorExtrato.Analise): Int =
        a.achadas.filter { it.valor == null && it.saldo != null }.groupBy { it.dia }.count { (_, s) -> s.map { it.saldo }.distinct().size > 1 }

    private fun texto(letras: List<Letra>) = letras.joinToString("") { it.texto }
    private fun vaos(letras: List<Letra>) = letras.zipWithNext { a, b -> b.x - (a.x + a.largura) }

    /** As letras do último número da linha, contadas do fim, sem o sinal. */
    private fun finalDeDinheiro(letras: List<Letra>): List<Letra> {
        val ate = letras.size
        var i = ate
        while (i > 0 && letras[i - 1].texto.all { it in NUMEROS } &&
            (i == ate || letras[i].x - (letras[i - 1].x + letras[i - 1].largura) <= PERTO * letras[i - 1].tamanho)) i--
        return letras.subList(i, ate).toList()
    }

    // ---------- leitura por coluna ----------

    /**
     * As mesmas letras, com a data e os números arrumados pela coluna em que estão, e não pelo vão entre as letras: diz se essa forma de
     * ler resolveria. Aqui ela só é contada; nada do que ela lê entra no app.
     */
    private fun porColuna(a: LeitorExtrato.Analise): List<Letra> = a.filas.flatMap { f ->
        val letras = f.palavras.flatMap { it.letras }.toMutableList()
        val valor = a.colunas?.valor
        val saldo = a.colunas?.saldo
        if (valor == null || saldo == null) return@flatMap letras
        val prontas = ArrayList<Letra>()
        for (coluna in listOf(saldo, valor)) {
            val fim = letras.lastOrNull()?.let { it.x + it.largura } ?: break
            if (abs(fim - coluna) > (saldo - valor) / 2) continue
            val numero = finalDeDinheiro(letras)
            if (LeitorExtrato.valor(texto(numero)) == null) break
            val menos = letras.getOrNull(letras.size - numero.size - 1)?.takeIf { it.texto.length == 1 && it.texto[0] in TRACOS }
            repeat(numero.size + if (menos == null) 0 else 1) { letras.removeAt(letras.lastIndex) }
            val t = (if (menos == null) "" else "-") + texto(numero)
            prontas += alinhar(t, numero.first(), coluna - LARGURA * f.tamanho * t.length, f.tamanho)
        }
        val data = if (reDataNoComeco.containsMatchIn(texto(letras)) && letras.size >= 10) letras.take(10) else emptyList()
        if (data.isNotEmpty()) {
            repeat(data.size) { letras.removeAt(0) }
            prontas += alinhar(texto(data), data.first(), data.first().x, f.tamanho)
        }
        letras + prontas
    }

    private fun alinhar(t: String, modelo: Letra, x: Float, tamanho: Float): List<Letra> =
        t.mapIndexed { i, l -> modelo.copy(texto = l.toString(), x = x + i * LARGURA * tamanho, largura = LARGURA * tamanho, tamanho = tamanho) }

    private const val LARGURA = 0.45f
    private const val PERTO = 1.5f
    private const val IRREGULAR = 0.15f
}
