package app.itauavisos.core

import java.time.LocalDate
import kotlin.math.abs

/** Uma letra do PDF e onde ela está na página, em pontos. [y] cresce para baixo. */
data class Letra(val texto: String, val pagina: Int, val x: Float, val y: Float, val largura: Float, val tamanho: Float)

/** Um lançamento do extrato. [dia] é "AAAA-MM-DD"; [centavos] é negativo quando o dinheiro saiu. */
data class LinhaExtrato(val dia: String, val tipo: String, val descricao: String, val centavos: Long)

/**
 * [futuros]: quantos lançamentos futuros foram deixados de fora. [naoLidas]: linhas com valor que o app não entendeu, ou sem data.
 * [periodo] (primeiro e último dia) e [emissao]: o que o topo da primeira página diz, "AAAA-MM-DD"; null se ele não diz ou não combina com as linhas.
 */
data class Extrato(
    val linhas: List<LinhaExtrato>, val saldos: Map<String, Long>, val futuros: Int, val naoLidas: Int = 0,
    val periodo: Pair<String, String>? = null, val emissao: String? = null,
)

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
    private val reDataSolta = Regex("""\d{2}/\d{2}/\d{4}""")
    private val reHora = Regex("""\d{1,2}[:h]\d{2}""")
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
    /** Onde fica cada coluna. O dinheiro é alinhado pelo fim. */
    internal class Colunas(val descricao: Float?, val valor: Float?, val saldo: Float?, val porOnde: Onde = Onde.NADA)
    /** Como as colunas do dinheiro foram achadas. */
    internal enum class Onde(val nome: String) { NADA("nada"), TITULO("título"), VALORES("posição dos valores"), LETRAS("letras do título") }
    private class Dinheiro(val centavos: Long, val fim: Float)
    internal class Achada(val fila: Fila, val dia: LocalDate, val tipo: String, val descricao: String, val valor: Long?, val saldo: Long?, val futura: Boolean)

    /** Cada linha do PDF no seu lugar. [soltas]: não são lançamento nem saldo, ou o app não as entendeu. */
    internal class Analise(val filas: List<Fila>, val achadas: List<Achada>, val soltas: List<Fila>, val colunas: Colunas?, val cabecalhos: List<Fila>)

    fun ler(letras: List<Letra>): Resultado {
        val visiveis = letras.filter { it.texto.isNotBlank() }
        return if (visiveis.size < LETRAS_MINIMAS) Resultado.Erro(Motivo.SEM_TEXTO) else juntar(analisar(visiveis))
    }

    internal fun analisar(visiveis: List<Letra>): Analise {
        val filas = montarFilas(visiveis)
        val doCorpo by lazy { colunasDoCorpo(filas) }
        var colunas: Colunas? = null
        val cabecalhos = ArrayList<Fila>()
        var futura = false
        val achadas = ArrayList<Achada>()
        val soltas = ArrayList<Fila>()
        for (f in filas) {
            val valores = f.palavras.any { reValor.matches(it.texto) }
            if (!valores && "data" in f.junto && "valor" in f.junto && "lancamentos" in f.junto) {
                colunas = pelasPalavras(f) ?: Procura(f).let { titulo ->
                    val descricao = titulo.comeco("descri")?.takeIf { comecaMesmoAi(it, filas) }
                    doCorpo?.let { Colunas(descricao, it.first, it.second, Onde.VALORES) } ?: pelasLetras(titulo, descricao, filas)
                }
                cabecalhos.add(f)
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
        return Analise(filas, achadas, soltas, colunas, cabecalhos)
    }

    internal fun juntar(a: Analise): Resultado = juntar(a.filas, a.achadas, a.soltas, a.colunas, a.soltas.count { naoLida(it, a) })

    private fun juntar(filas: List<Fila>, achadas: List<Achada>, soltas: List<Fila>, colunas: Colunas?, naoLidas: Int): Resultado {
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
        val (periodo, emissao) = lerTopo(filas, linhas)
        return Resultado.Lido(Extrato(linhas, saldos, achadas.count { it.futura && it.valor != null }, naoLidas, periodo, emissao))
    }

    /** O período e o dia da emissão, escritos antes da primeira linha com data. Uma data que as linhas desmentem não vale. */
    private fun lerTopo(filas: List<Fila>, linhas: List<LinhaExtrato>): Pair<Pair<String, String>?, String?> {
        val topo = filas.takeWhile { f -> f.pagina == filas.first().pagina && (data(f.palavras.first().texto) == null || f.palavras.none { valor(it.texto) != null }) }.map { it.junto }
        fun datas(t: String) = reDataSolta.findAll(t).mapNotNull { data(it.value)?.toString() }.toList()
        val primeiro = linhas.minOf { it.dia }
        val ultimo = linhas.maxOf { it.dia }
        /** As datas na mesma linha ou, se ela não tem nenhuma, na de baixo. */
        fun aqui(i: Int, t: String) = datas(t).ifEmpty { topo.getOrNull(i + 1)?.takeIf { "periodo" !in it }?.let { datas(it) }.orEmpty() }
        val linhaDoPeriodo = topo.indexOfFirst { "periodo" in it }
        val doPeriodo = if (linhaDoPeriodo < 0) emptyList() else aqui(linhaDoPeriodo, topo[linhaDoPeriodo].substringAfter("periodo")).take(2)
        val periodo = doPeriodo.takeIf { it.size == 2 && it[0] <= primeiro && it[1] >= ultimo }?.let { it[0] to it[1] }
        // Na dúvida, a mais antiga: vale menos dias, e nenhum dia incompleto passa por completo.
        val emissao = topo.flatMapIndexed { i, t ->
            if ("emiss" !in t && "emitid" !in t && !reHora.containsMatchIn(t)) emptyList() else if ("periodo" in t) datas(t) - doPeriodo.toSet() else aqui(i, t)
        }.filter { it >= (periodo?.first ?: primeiro) }.minOrNull()
        return periodo to emissao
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
        val soSaldo = !futura && dinheiro.size == 1 && colunas?.valor != null && colunas.saldo != null &&
            abs(dinheiro.first().fim - colunas.saldo) < abs(dinheiro.first().fim - colunas.valor)
        return when {
            resto.isEmpty() || soSaldo || junto.startsWith("saldo") || junto.startsWith("sdo") ->
                Achada(f, if ("anterior" in junto) dia.minusDays(1) else dia, "", "", null, dinheiro.last().centavos, futura)
            else -> {
                val (tipo, descricao) = separar(resto, colunas?.descricao)
                Achada(f, dia, tipo, descricao, dinheiro.first().centavos, dinheiro.getOrNull(1)?.centavos, futura)
            }
        }
    }

    /** O título inteiro numa linha, com as palavras separadas: diz tudo. */
    private fun pelasPalavras(f: Fila): Colunas? {
        fun onde(nome: String) = f.palavras.indexOfFirst { LeituraAviso.normalizar(it.texto).startsWith(nome) }
        val valor = onde("valor")
        val saldo = onde("saldo")
        // "Valor (R$)" são duas palavras: a coluna termina antes de Saldo.
        return if (valor in 0 until saldo) Colunas(f.palavras.getOrNull(onde("descri"))?.x, f.palavras[saldo - 1].fim, f.palavras.last().fim, Onde.TITULO) else null
    }

    /**
     * O título pode vir com as palavras partidas ou coladas, ou com "Saldo" noutra linha (no extrato do Isaac o app achou o título nas 21
     * páginas e as colunas em nenhuma). Aí valem os próprios números; sem eles, as letras do título.
     */
    private fun pelasLetras(titulo: Procura, descricao: Float?, filas: List<Fila>): Colunas {
        val nada = Colunas(descricao, null, null)
        val comeco = titulo.comeco("valor") ?: return nada
        val valor = titulo.comeco("saldo")?.takeIf { it > comeco }?.let { titulo.fimAntesDe(it) } ?: return nada
        // Sem números perto delas, essas colunas jogariam fora todos os lançamentos.
        val fins = comDinheiro(filas).map { fimDoValor(it) }
        val perto = fins.count { abs(it - valor) < abs(it - titulo.fim) && abs(it - valor) <= (titulo.fim - valor) / 2 }
        return if (perto * 2 > fins.size) Colunas(descricao, valor, titulo.fim, Onde.LETRAS) else nada
    }

    /** Com valor e saldo na mesma linha, o valor é o primeiro dos dois. */
    private fun fimDoValor(f: Fila): Float {
        val antes = f.palavras.dropLast(1).lastOrNull { !reMenos.matches(it.texto) }
        return (antes?.takeIf { valor(it.texto) != null } ?: f.palavras.last()).fim
    }

    private fun comDinheiro(filas: List<Fila>) = filas.filter { f -> f.palavras.size >= 2 && data(f.palavras.first().texto) != null && valor(f.palavras.last().texto) != null }

    /** Num título colado, a posição de "Descrição" pode não ser a das descrições. */
    private fun comecaMesmoAi(x: Float, filas: List<Fila>): Boolean {
        val lancamentos = filas.filter { f -> f.palavras.size > 2 && data(f.palavras.first().texto) != null }
        return lancamentos.count { f -> f.palavras.any { abs(it.x - x) <= FOLGA_COLUNA } } * 2 > lancamentos.size
    }

    /** Acha uma palavra nas letras de uma linha, sem ligar para os espaços. */
    private class Procura(f: Fila) {
        private val letras = f.palavras.flatMap { it.letras }
        private val donas = ArrayList<Letra>()
        private val texto = buildString { letras.forEach { l -> LeituraAviso.normalizar(l.texto).filter { it != ' ' }.forEach { append(it); donas.add(l) } } }
        val fim get() = letras.last().let { it.x + it.largura }
        fun comeco(nome: String): Float? = texto.indexOf(nome).takeIf { it >= 0 }?.let { donas[it].x }
        fun fimAntesDe(x: Float): Float = letras.last { it.x < x }.let { it.x + it.largura }
    }

    /**
     * Onde os valores e os saldos terminam, pelas próprias linhas: a que só tem data e dinheiro, ou que diz "saldo", é um saldo, e as outras com data são quase
     * todas lançamentos. Null se elas não estão alinhadas ou se o extrato não tem saldo.
     */
    private fun colunasDoCorpo(filas: List<Fila>): Pair<Float, Float>? {
        val (soSaldo, outras) = comDinheiro(filas).partition { f ->
            val meio = f.palavras.subList(1, f.palavras.size - 1).joinToString("") { it.texto }
            meio.isEmpty() || reMenos.matches(meio) || LeituraAviso.normalizar(meio).let { it.startsWith("saldo") || it.startsWith("sdo") }
        }
        val saldo = alinhados(soSaldo.map { it.palavras.last().fim }) ?: return null
        val valor = alinhados(outras.map { fimDoValor(it) }) ?: return null
        return (valor to saldo).takeIf { saldo - valor > ALINHADO }
    }

    /** O fim em que a maioria está. */
    private fun alinhados(fins: List<Float>): Float? {
        val meio = fins.sorted().getOrNull(fins.size / 2) ?: return null
        return meio.takeIf { m -> fins.count { abs(it - m) <= ALINHADO } * 2 > fins.size }
    }

    // ---------- linhas que ficaram de fora ----------

    internal val reDataNoComeco = Regex("""^\d{2}/?\d{2}/?\d{4}""")
    internal val reDinheiroNoFim = Regex("""\d,\d{2}\D?$""")

    /** Tem valor, está no lugar de um lançamento e o app não a leu. */
    private fun naoLida(f: Fila, a: Analise): Boolean {
        val junto = f.palavras.joinToString("") { it.texto }
        return reDinheiroNoFim.containsMatchIn(junto) && a.colunas?.valor != null && (reDataNoComeco.containsMatchIn(junto) || noLugarDeLancamento(f, a))
    }

    /** Embaixo do título, com o dinheiro na coluna do valor: um quadro de resumo não é lançamento. Sem as colunas não há como saber. */
    internal fun noLugarDeLancamento(f: Fila, a: Analise): Boolean {
        val topo = a.cabecalhos.firstOrNull() ?: return true
        val valor = a.colunas?.valor ?: return true
        val saldo = a.colunas.saldo ?: return true
        val embaixo = f.pagina > topo.pagina || (f.pagina == topo.pagina && f.y > topo.y)
        return embaixo && abs(f.palavras.last().fim - valor) < (saldo - valor) / 2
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
    /** Pontos de diferença entre dois números da mesma coluna. */
    private const val ALINHADO = 4f
    private const val REAIS_MAXIMO = 1_000_000_000L
}

/**
 * A soma das linhas contra o saldo do extrato: entre dois dias com saldo, a diferença tem que ser o que entrou menos o que saiu.
 *
 * O saldo mostrado num dia nem sempre traz tudo o que foi feito nele: o que cai à noite entra no saldo do dia seguinte (relatório do
 * Isaac, 24/12/2026: 41 de 58 trechos não batiam, com as linhas certas). Por isso, quando dois dias vizinhos não batem sozinhos, eles são
 * conferidos juntos: a conta é a mesma, num trecho maior. Um valor lido errado ou que falta não some assim, porque o erro continua nos
 * dias seguintes, a não ser que outro erro, em poucos dias, o anule. Nas pontas do extrato não há vizinho, e o dia pode ficar aberto.
 *
 * O extrato também não diz se o saldo é o do fim ou o do começo do dia, nem se o cofrinho mexe nele: vale a leitura que fecha mais vezes.
 */
object ConferenciaExtrato {
    /** Dias [de] a [ate] que não fecham. [diferenca]: quanto o saldo mudou além do que as linhas explicam. */
    data class Trecho(val de: String, val ate: String, val diferenca: Long) {
        /** No começo ou no fim do extrato: parte do dia pode estar fora dele, e não há vizinho para conferir junto. */
        var ponta = false
            internal set
    }

    /**
     * [juntados]: quantos dias com saldo só fecharam com um vizinho. [semCofrinho]: fechou deixando de fora cofrinho e aplicação.
     * [faltaCofrinho]: nesse caso, os trechos em que parece faltar uma linha do cofrinho ([linhaQueFalta]).
     */
    data class Conferido(
        val fecham: Set<String>, val naoFecham: List<Trecho>, val semSaldo: Set<String>, val juntados: Int = 0, val semCofrinho: Boolean = false,
        val faltaCofrinho: List<Trecho> = emptyList(),
        /**
         * O saldo de antes da primeira linha, pelo último dia que fecha: com todas as linhas, dá o saldo de agora. O saldo mostrado no último dia
         * não serve sozinho, porque pode não trazer o que caiu à noite. Null se o fim do extrato não bate.
         */
        val base: Long? = null,
    )

    fun conferir(e: Extrato): Conferido = conferir(e, SALDOS_JUNTOS)

    /** Cada dia sozinho, para o relatório. */
    internal fun conferirDiaADia(e: Extrato): Conferido = conferir(e, 1)

    private fun conferir(e: Extrato, juntos: Int): Conferido {
        val semCofrinho = e.linhas.filterNot { PlanoExtrato.ehAplicacao(it) }
        val leituras = listOf(e.linhas to false) + if (semCofrinho.size < e.linhas.size) listOf(semCofrinho to true) else emptyList()
        // Na dúvida, todas as linhas e o saldo do fim do dia: minBy fica com a primeira.
        val feitas = leituras.flatMap { (linhas, sem) -> listOf(0L, 1L).map { it to conferir(e.linhas, linhas, e.saldos, it, juntos).copy(semCofrinho = sem) } }
        val (recuo, melhor) = feitas.minBy { it.second.naoFecham.size }
        return if (melhor.semCofrinho) melhor.copy(faltaCofrinho = linhaQueFalta(e, semCofrinho, recuo)) else melhor
    }

    /**
     * A soma fechou sem o cofrinho. Ou o saldo não traz mesmo o cofrinho, ou traz, e uma linha que o app não leu anula uma que ele leu. No segundo
     * caso o saldo mudou no dia da linha lida, pelo valor dela, e voltou depois: os dias dessa volta que nem com o cofrinho fecham são os da falta.
     */
    private fun linhaQueFalta(e: Extrato, semCofrinho: List<LinhaExtrato>, recuo: Long): List<Trecho> {
        val comEle = conferir(e.linhas, e.linhas, e.saldos, recuo, 1).naoFecham
        val semEle = conferir(e.linhas, semCofrinho, e.saldos, recuo, 1).naoFecham
        val dias = (e.linhas - semCofrinho.toSet()).map { it.dia }
        val falta = ArrayList<Trecho>()
        val volta = ArrayList<Trecho>()
        for (t in semEle) {
            volta.add(t)
            if (volta.sumOf { it.diferenca } != 0L) continue
            if (volta.any { v -> dias.any { it in v.de..v.ate } && comEle.none { it.de == v.de } }) falta += comEle.filter { it.de in volta.first().de..volta.last().de }
            volta.clear()
        }
        return falta
    }

    /** [recuo] 0: o trecho vai do dia seguinte ao saldo de antes até o dia do saldo. 1: do dia do saldo de antes até a véspera. */
    private fun conferir(todas: List<LinhaExtrato>, contam: List<LinhaExtrato>, saldos: Map<String, Long>, recuo: Long, juntos: Int): Conferido {
        val dias = todas.map { it.dia }.toSet()
        val datas = saldos.keys.sorted()
        val limites = datas.map { LocalDate.parse(it).minusDays(recuo).toString() }
        // O que o saldo tem além das linhas até ali. Dois dias com o mesmo número: entre eles, tudo está explicado.
        val sobra = datas.indices.map { i -> saldos.getValue(datas[i]) - contam.filter { it.dia <= limites[i] }.sumOf { it.centavos } }
        val abertos = abertos(sobra, juntos)
        // Muitos abertos seguidos já não são a ponta: é o extrato que não bate.
        fun ponta(l: List<Boolean>) = l.takeWhile { it }.size.let { if (it > DIAS_DA_PONTA) 1 else it }
        val comeco = ponta(abertos.asList())
        val fim = ponta(abertos.reversed())

        val fecham = LinkedHashSet<String>()
        val naoFecham = ArrayList<Trecho>()
        for (i in 0 until datas.lastIndex) {
            val de = LocalDate.parse(limites[i]).plusDays(1).toString()
            if (abertos[i]) naoFecham.add(Trecho(de, limites[i + 1], sobra[i + 1] - sobra[i]).apply { ponta = i < comeco || i >= abertos.size - fim })
            else fecham.addAll(dias.filter { it in de..limites[i + 1] })
        }
        val vistos = if (datas.isEmpty()) emptySet() else dias.filter { it > limites.first() && it <= limites.last() }.toSet()
        val juntados = (0 until datas.lastIndex).count { !abertos[it] && sobra[it] != sobra[it + 1] }
        return Conferido(fecham, naoFecham, dias - vistos, juntados, base = base(sobra, abertos, juntos))
    }

    private fun base(sobra: List<Long>, abertos: BooleanArray, juntos: Int): Long? {
        val i = (sobra.lastIndex downTo 1).firstOrNull { i -> (maxOf(0, i - juntos) until i).any { j -> sobra[j] == sobra[i] && (j until i).none { abertos[it] } } } ?: return null
        return sobra[i].takeIf { sobra.lastIndex - i <= DIAS_DA_PONTA }
    }

    /**
     * Quais trechos entre dois saldos seguidos ficam sem explicação. Procura o jeito de juntar vizinhos com menos trechos abertos; se há mais de
     * um, com o erro em dias diferentes, todos os dias possíveis ficam abertos. Entre os que fecham, valem os que juntam menos dias.
     */
    private fun abertos(sobra: List<Long>, juntos: Int): BooleanArray {
        val n = sobra.size
        if (n < 2) return BooleanArray(0)
        fun passo(i: Int, j: Int): Long? = if (sobra[i] == sobra[j]) (j - i - 1).toLong() else if (j == i + 1) UM_ABERTO else null
        val ateAqui = LongArray(n) { Long.MAX_VALUE / 4 }.also { it[0] = 0 }
        for (j in 1 until n) for (i in maxOf(0, j - juntos) until j) passo(i, j)?.let { ateAqui[j] = minOf(ateAqui[j], ateAqui[i] + it) }
        val daqui = LongArray(n) { Long.MAX_VALUE / 4 }.also { it[n - 1] = 0 }
        for (i in n - 2 downTo 0) for (j in i + 1..minOf(i + juntos, n - 1)) passo(i, j)?.let { daqui[i] = minOf(daqui[i], daqui[j] + it) }
        val menos = daqui[0] / UM_ABERTO
        return BooleanArray(n - 1) { i -> sobra[i] != sobra[i + 1] && (ateAqui[i] + UM_ABERTO + daqui[i + 1]) / UM_ABERTO == menos }
    }

    /** Mais que isto junto já não ajuda a achar onde está um erro. */
    private const val SALDOS_JUNTOS = 10
    private const val DIAS_DA_PONTA = 3
    private const val UM_ABERTO = 1_000_000L
}
