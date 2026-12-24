package app.itauavisos.core

import java.time.LocalDate
import kotlin.math.abs

/** Uma letra do PDF e onde ela está na página, em pontos. [y] cresce para baixo. */
data class Letra(val texto: String, val pagina: Int, val x: Float, val y: Float, val largura: Float, val tamanho: Float)

/** Um lançamento do extrato. [dia] é "AAAA-MM-DD"; [centavos] é negativo quando o dinheiro saiu. */
data class LinhaExtrato(val dia: String, val tipo: String, val descricao: String, val centavos: Long)

/** [futuros]: quantos lançamentos futuros foram deixados de fora. */
data class Extrato(val linhas: List<LinhaExtrato>, val saldos: Map<String, Long>, val futuros: Int)

/**
 * Lê o extrato da conta do Itaú em PDF (docs/superpowers/specs/2026-12-22-extrato-pdf-design.md). O texto do PDF sai letra a letra e
 * fora de ordem, então tudo é montado pela posição: mesma altura é a mesma linha, e as colunas vêm do cabeçalho da página.
 */
object LeitorExtrato {
    enum class Motivo { SEM_TEXTO, NAO_E_EXTRATO, VAZIO }

    sealed class Resultado {
        data class Lido(val extrato: Extrato) : Resultado()
        data class Erro(val motivo: Motivo) : Resultado()
    }

    private const val LETRAS_MINIMAS = 20
    private val reData = Regex("""^(\d{2})/(\d{2})/(\d{4})$""")
    private val reValor = Regex("""^([-−–]?)(?:R\$)?(\d{1,3}(?:\.\d{3})+|\d+),(\d{2})([-−–]?)$""")
    private val reMenos = Regex("^[-−–]$")
    /** O título da parte, sozinho na linha: uma frase de rodapé sobre lançamentos futuros não esconde o que vem depois. */
    private val reFuturos = Regex("^(lancamentos|saidas|entradas)futur[ao]s.{0,12}$")

    /** Tipos vistos no extrato, sem espaço nem acento, do mais comprido ao mais curto. */
    private val TIPOS = listOf(
        "estornodecompradebito", "pagamentodepixqrcode", "compradebito", "pixenviado", "pixrecebido", "salario", "resgate",
    )

    internal class Palavra(val letras: List<Letra>) {
        val texto = letras.joinToString("") { it.texto }
        val x get() = letras.first().x
        val fim get() = letras.last().let { it.x + it.largura }
    }
    internal class Fila(val pagina: Int, val y: Float, val tamanho: Float, val palavras: List<Palavra>) {
        /** Tudo junto, sem acento, para reconhecer títulos mesmo que o espaço entre letras engane. */
        val junto = LeituraAviso.normalizar(palavras.joinToString("") { it.texto }).replace(" ", "")
    }
    /** Onde o cabeçalho põe cada coluna. O dinheiro é alinhado pelo fim. */
    internal class Colunas(val descricao: Float?, val valor: Float?, val saldo: Float?)
    private class Dinheiro(val centavos: Long, val fim: Float)
    internal class Achada(val fila: Fila, val dia: LocalDate, val tipo: String, val descricao: String, val valor: Long?, val saldo: Long?, val futura: Boolean)

    /** Cada linha do PDF no seu lugar. [soltas]: não são lançamento nem saldo, ou o app não as entendeu. */
    internal class Analise(val filas: List<Fila>, val achadas: List<Achada>, val soltas: List<Fila>, val colunas: Colunas?, val paginasComColunas: Int)

    fun ler(letras: List<Letra>): Resultado {
        val visiveis = letras.filter { it.texto.isNotBlank() }
        return if (visiveis.size < LETRAS_MINIMAS) Resultado.Erro(Motivo.SEM_TEXTO) else juntar(analisar(visiveis))
    }

    internal fun analisar(visiveis: List<Letra>): Analise {
        val filas = montarFilas(visiveis)
        var colunas: Colunas? = null
        val comColunas = HashSet<Int>()
        var futura = false
        val achadas = ArrayList<Achada>()
        val soltas = ArrayList<Fila>()
        for (f in filas) {
            val valores = f.palavras.any { reValor.matches(it.texto) }
            if (!valores && "data" in f.junto && "valor" in f.junto && "lancamentos" in f.junto) {
                colunas = colunas(f)
                comColunas.add(f.pagina)
                continue
            }
            if (!valores && reFuturos.containsMatchIn(f.junto)) { futura = true; continue }
            if (!valores && f.junto.startsWith("lancamentos")) { futura = false; continue }
            val a = entender(f, colunas, futura)
            if (a == null) { soltas.add(f); continue }
            // Só a parte dos lançamentos já feitos tem saldo por dia.
            if (a.valor == null) futura = false
            achadas.add(a)
        }
        return Analise(filas, achadas, soltas, colunas, comColunas.size)
    }

    internal fun juntar(a: Analise): Resultado = juntar(a.filas, a.achadas, a.soltas, a.colunas)

    private fun juntar(filas: List<Fila>, achadas: List<Achada>, soltas: List<Fila>, colunas: Colunas?): Resultado {
        if (colunas == null && (achadas.isEmpty() || filas.none { "extrato" in it.junto })) return Resultado.Erro(Motivo.NAO_E_EXTRATO)

        val linhas = ArrayList<LinhaExtrato>()
        val saldos = LinkedHashMap<String, Long>()
        for (a in achadas) {
            if (a.valor == null || !a.futura) a.saldo?.let { saldos.putIfAbsent(a.dia.toString(), it) }
            if (a.valor == null || a.valor == 0L || a.futura) continue
            val (tipo, descricao) = completar(a, soltas, achadas)
            linhas.add(LinhaExtrato(a.dia.toString(), esconder(tipo), esconder(descricao), a.valor))
        }
        if (linhas.isEmpty()) return Resultado.Erro(Motivo.VAZIO)
        return Resultado.Lido(Extrato(linhas, saldos, achadas.count { it.futura && it.valor != null }))
    }

    /** Data no começo e dinheiro no fim. Null se a linha é outra coisa. */
    private fun entender(f: Fila, colunas: Colunas?, futura: Boolean): Achada? {
        val dia = f.palavras.firstOrNull()?.let { data(it.texto) } ?: return null
        val resto = f.palavras.drop(1).toMutableList()
        val dinheiro = ArrayDeque<Dinheiro>()
        while (resto.isNotEmpty() && dinheiro.size < 2) {
            val p = resto.last()
            val v = valor(p.texto) ?: break
            // Um preço no meio da descrição ("TUDO POR 10,00") não está embaixo de Valor nem de Saldo.
            if (colunas?.valor != null && colunas.saldo != null && minOf(abs(p.fim - colunas.valor), abs(p.fim - colunas.saldo)) > (colunas.saldo - colunas.valor) / 2) break
            resto.removeAt(resto.lastIndex)
            val menos = resto.lastOrNull()?.takeIf { reMenos.matches(it.texto) && p.x - it.fim <= f.tamanho * MENOS_PERTO }
            if (menos != null) resto.removeAt(resto.lastIndex)
            dinheiro.addFirst(Dinheiro(if (menos != null) -abs(v) else v, p.fim))
        }
        if (dinheiro.isEmpty()) return null
        val junto = LeituraAviso.normalizar(resto.joinToString("") { it.texto })
        val soSaldo = dinheiro.size == 1 && colunas?.valor != null && colunas.saldo != null &&
            abs(dinheiro.first().fim - colunas.saldo) < abs(dinheiro.first().fim - colunas.valor)
        return when {
            resto.isEmpty() || soSaldo || junto.startsWith("saldo") ->
                Achada(f, if ("anterior" in junto) dia.minusDays(1) else dia, "", "", null, dinheiro.last().centavos, futura)
            else -> {
                val (tipo, descricao) = separar(resto, colunas?.descricao)
                Achada(f, dia, tipo, descricao, dinheiro.first().centavos, dinheiro.getOrNull(1)?.centavos, futura)
            }
        }
    }

    private fun colunas(f: Fila): Colunas {
        fun onde(nome: String) = f.palavras.indexOfFirst { LeituraAviso.normalizar(it.texto).startsWith(nome) }
        val valor = onde("valor")
        val saldo = onde("saldo")
        return Colunas(
            descricao = f.palavras.getOrNull(onde("descri"))?.x,
            // "Valor (R$)" são duas palavras: a coluna termina antes de Saldo.
            valor = if (valor in 0 until saldo) f.palavras[saldo - 1].fim else null,
            saldo = if (valor in 0 until saldo) f.palavras.last().fim else null,
        )
    }

    private fun separar(palavras: List<Palavra>, coluna: Float?): Pair<String, String> {
        if (coluna != null) {
            // O tipo comprido encosta na descrição sem espaço: separa na letra que começa bem em cima da coluna.
            val partidas = palavras.flatMap { p ->
                val i = p.letras.indexOfFirst { abs(it.x - coluna) <= FOLGA_COLUNA }
                if (i <= 0) listOf(p) else listOf(Palavra(p.letras.take(i)), Palavra(p.letras.drop(i)))
            }
            val (tipo, descricao) = partidas.partition { it.x < coluna - FOLGA_COLUNA }
            if (tipo.isNotEmpty() && descricao.isNotEmpty()) return texto(tipo) to texto(descricao)
        }
        for (n in palavras.indices) {
            val comeco = LeituraAviso.normalizar(palavras.take(n + 1).joinToString("") { it.texto })
            if (comeco in TIPOS) return texto(palavras.take(n + 1)) to texto(palavras.drop(n + 1))
        }
        return texto(palavras) to ""
    }

    private fun texto(p: List<Palavra>) = p.joinToString(" ") { it.texto }

    /**
     * Uma descrição comprida ocupa duas linhas, com a data e o valor na primeira ou no meio: junta as soltas que estão coladas nela. A que
     * fica no meio do caminho entre dois lançamentos é o resto do de cima.
     */
    private fun completar(a: Achada, soltas: List<Fila>, achadas: List<Achada>): Pair<String, String> {
        val perto = soltas.filter { s ->
            val d = abs(s.y - a.fila.y)
            s.pagina == a.fila.pagina && d <= a.fila.tamanho * 1.3f && s.palavras.first().x > a.fila.palavras.first().x + a.fila.tamanho &&
                achadas.none {
                    val outra = abs(it.fila.y - s.y)
                    it !== a && it.fila.pagina == s.pagina && (outra < d - EMPATE || (outra <= d + EMPATE && it.fila.y < a.fila.y))
                }
        }
        if (perto.isEmpty()) return a.tipo to a.descricao
        val antes = perto.filter { it.y < a.fila.y }.joinToString(" ") { texto(it.palavras) }
        val depois = perto.filter { it.y > a.fila.y }.joinToString(" ") { texto(it.palavras) }
        return a.tipo to listOf(antes, a.descricao, depois).filter { it.isNotEmpty() }.joinToString(" ")
    }

    internal fun data(t: String): LocalDate? {
        val m = reData.matchEntire(t) ?: return null
        return runCatching { LocalDate.of(m.groupValues[3].toInt(), m.groupValues[2].toInt(), m.groupValues[1].toInt()) }.getOrNull()
    }

    internal fun valor(t: String): Long? {
        val m = reValor.matchEntire(t) ?: return null
        val reais = m.groupValues[2].replace(".", "").toLongOrNull()?.takeIf { it <= REAIS_MAXIMO } ?: return null
        val centavos = reais * 100 + m.groupValues[3].toLong()
        return if (m.groupValues[1].isNotEmpty() || m.groupValues[4].isNotEmpty()) -centavos else centavos
    }

    /** A mesma máscara dos avisos: documento, conta e número longo nunca passam da leitura. */
    private fun esconder(t: String): String = LeituraAviso.limpar(MascaraCartao.mascarar(t))

    // ---------- letras em linhas e palavras ----------

    internal fun montarFilas(letras: List<Letra>): List<Fila> {
        val filas = ArrayList<Fila>()
        for ((pagina, daPagina) in letras.groupBy { it.pagina }.toSortedMap()) {
            var atual = ArrayList<Letra>()
            for (l in daPagina.sortedBy { it.y }) {
                if (atual.isNotEmpty() && l.y - atual.first().y > MESMA_LINHA * maxOf(l.tamanho, atual.first().tamanho)) {
                    filas.add(fila(pagina, atual))
                    atual = ArrayList()
                }
                atual.add(l)
            }
            if (atual.isNotEmpty()) filas.add(fila(pagina, atual))
        }
        return filas
    }

    private fun fila(pagina: Int, letras: List<Letra>): Fila {
        val ordem = ArrayList<Letra>()
        for (l in letras.sortedBy { it.x }) {
            // Negrito falso: a mesma letra desenhada de novo, quase no mesmo lugar.
            if (ordem.takeLast(2).none { it.texto == l.texto && l.x - it.x < l.largura * 0.4f }) ordem.add(l)
        }
        val tamanho = ordem.map { it.tamanho }.sorted()[ordem.size / 2]
        val vaos = ordem.zipWithNext { a, b -> b.x - (a.x + a.largura) }
        // O vão mais comum da linha é o que separa duas letras da mesma palavra; o que passa bem dele separa palavras.
        val normal = if (vaos.isEmpty()) 0f else maxOf(0f, vaos.sorted()[vaos.size / 2])
        val palavras = arrayListOf(arrayListOf(ordem.first()))
        vaos.forEachIndexed { i, vao ->
            if (vao - normal > ENTRE_PALAVRAS * tamanho) palavras.add(ArrayList())
            palavras.last().add(ordem[i + 1])
        }
        return Fila(pagina, letras.first().y, tamanho, palavras.map { Palavra(it) })
    }

    private const val MESMA_LINHA = 0.35f
    private const val ENTRE_PALAVRAS = 0.15f
    private const val FOLGA_COLUNA = 1f
    private const val MENOS_PERTO = 1f
    private const val EMPATE = 0.5f
    private const val REAIS_MAXIMO = 1_000_000_000L
}

/**
 * A soma das linhas contra o saldo do extrato: entre dois dias com saldo, a diferença tem que ser o que entrou menos o que saiu. O
 * extrato não diz se o saldo do dia é o do fim ou o do começo do dia: vale a leitura que fecha mais vezes (na dúvida, o do fim).
 */
object ConferenciaExtrato {
    /** Dias [de] a [ate] que não fecham. [diferenca]: quanto o saldo mudou além do que as linhas explicam. */
    data class Trecho(val de: String, val ate: String, val diferenca: Long)
    data class Conferido(val fecham: Set<String>, val naoFecham: List<Trecho>, val semSaldo: Set<String>)

    fun conferir(e: Extrato): Conferido {
        val porDia = e.linhas.groupBy { it.dia }.mapValues { (_, l) -> l.sumOf { it.centavos } }
        val doFim = conferir(porDia, e.saldos, 0)
        val doComeco = conferir(porDia, e.saldos, 1)
        return if (doComeco.naoFecham.size < doFim.naoFecham.size) doComeco else doFim
    }

    /** [recuo] 0: o trecho vai do dia seguinte ao saldo de antes até o dia do saldo. 1: do dia do saldo de antes até a véspera. */
    private fun conferir(porDia: Map<String, Long>, saldos: Map<String, Long>, recuo: Long): Conferido {
        val fecham = LinkedHashSet<String>()
        val naoFecham = ArrayList<Trecho>()
        val vistos = HashSet<String>()
        saldos.keys.sorted().zipWithNext { antes, depois ->
            val de = LocalDate.parse(antes).plusDays(1 - recuo).toString()
            val ate = LocalDate.parse(depois).minusDays(recuo).toString()
            val dias = porDia.keys.filter { it in de..ate }
            vistos.addAll(dias)
            val diferenca = saldos.getValue(depois) - saldos.getValue(antes) - dias.sumOf { porDia.getValue(it) }
            if (diferenca == 0L) fecham.addAll(dias) else naoFecham.add(Trecho(de, ate, diferenca))
        }
        return Conferido(fecham, naoFecham, porDia.keys - vistos)
    }
}
