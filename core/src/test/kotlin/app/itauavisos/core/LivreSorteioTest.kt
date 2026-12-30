package app.itauavisos.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A prova do Livre para gastar com o código de verdade. Cada história são cinco meses de conta, cartão do Itaú (com parcelas, estornos e
 * anuidade) e cartão de outro banco (pago por Pix, em partes, a mais, por boleto ou deixando resto), com avisos perdidos, extratos de vários
 * tamanhos, nomes diferentes no extrato, gasto em Ignorar, categoria errada corrigida dias depois, fatura esquecida, apagar, desfazer e a
 * limpeza dos 60 dias. Alguém paga a fatura do Itaú antes de vencer, e o salário nem sempre está classificado. São duas provas: na conta menos todas as
 * faturas, e o Livre, que só desconta as que vencem antes de o mês virar. Os dois podem ficar abaixo do que é de verdade; acima, só pelo que ninguém contou ao app. Tudo inventado.
 */
class LivreSorteioTest {
    private enum class K { DEBITO, CREDITO, ANUIDADE, PIX_SAI, PIX_ENTRA, SALARIO, BOLETO, COFRINHO, TARIFA, FATURA, PIX_ML, BOLETO_ML }
    private val entram = setOf(K.PIX_ENTRA, K.SALARIO)
    private val naConta = K.entries.toSet() - K.CREDITO - K.ANUIDADE
    private class Mov(val id: Int, val t: LocalDateTime, val k: K, val v: Long, val parcelas: Int = 1, val fatura: Int = -1) {
        lateinit var posta: LocalDateTime
        val aviso = Apoio.id(id)
        var organiza: LocalDateTime? = null
        var certo = true
    }
    private class Carga(val fatura: Int, val v: Long, val de: LocalDateTime, val mov: Int)
    private class Estorno(val t: LocalDateTime, val mov: Int, val total: Long)
    private class FaturaML(val i: Int, val fecha: LocalDateTime, val vence: LocalDateTime, val digita: LocalDateTime, val total: Long, val dentro: Long, val nova: Long) {
        val pagam = ArrayList<Mov>()
        var codigo = ""
    }

    private val inicio = LocalDateTime.parse("2027-01-04T00:00:00")
    private val dias = 150L
    private val fim = inicio.plusDays(dias)
    private val feriados = listOf("2027-02-08", "2027-02-09", "2027-03-26", "2027-04-21", "2027-05-27").map { LocalDate.parse(it) }.toSet()
    private fun util(d: LocalDate) = d.dayOfWeek !in setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY) && d !in feriados
    private fun posta(q: LocalDateTime): LocalDateTime =
        if (util(q.toLocalDate()) && q.hour < 20) q else generateSequence(q.toLocalDate().plusDays(1)) { it.plusDays(1) }.first { util(it) }.atTime(6, 0)
    private fun ms(q: LocalDateTime) = Horas.paraMs(q.withNano(0).withSecond(0).toString() + ":00-03:00")
    private fun reais(c: Long) = "%d,%02d".format(c / 100, c % 100)

    /** Olhadas, sem o Livre, exato, mais baixo, alto pelo que ninguém avisou. */
    private val conta = IntArray(5)
    private val contaDoLivre = IntArray(5)
    /** Olhadas em que alguma fatura esperava. */
    private var diferentes = 0
    private val erros = ArrayList<String>()

    private fun historia(semente: Int) {
        val r = Random(semente)
        // Outro sorteio, para as histórias de antes continuarem as mesmas.
        val r2 = Random(semente + 1_000_003)
        fun quando() = inicio.plusMinutes(r.nextLong(dias * 1440))
        val vence = r.nextInt(5, 26)
        val movs = ArrayList<Mov>()
        fun por(t: LocalDateTime, k: K, v: Long, parcelas: Int = 1, fatura: Int = -1) = Mov(movs.size + 1, t.withSecond(0).withNano(0), k, v, parcelas, fatura).also { it.posta = posta(it.t); movs.add(it) }
        val tipos = List(4) { K.DEBITO } + List(6) { K.CREDITO } + listOf(K.PIX_SAI, K.PIX_SAI, K.PIX_ENTRA, K.BOLETO, K.COFRINHO, K.TARIFA, K.ANUIDADE)
        repeat(r.nextInt(60, 160)) { tipos.random(r).let { k -> por(quando(), k, r.nextLong(500, 30000), if (k == K.CREDITO && r.nextInt(3) == 0) r.nextInt(2, 7) else 1) } }
        for (m in 0L..4L) por(inicio.plusDays(30 * m + 2).withHour(8), K.SALARIO, 600000 + m)

        // O cartão do Itaú fecha de 6 a 10 dias antes de vencer. O estorno cancela as parcelas e devolve o que já foi cobrado.
        val vencem = (0..6).map { LocalDate.of(2027, 1 + it, vence).atTime(10, 0) }
        val fecham = vencem.map { it.minusDays(r.nextLong(6, 11)).plusHours(r.nextLong(0, 13)) }
        fun faturaDe(t: LocalDateTime) = fecham.indexOfFirst { t <= it }.let { if (it < 0) fecham.size else it }
        val cargas = ArrayList<Carga>()
        val estornos = ArrayList<Estorno>()
        for (m in movs.filter { it.k == K.CREDITO || it.k == K.ANUIDADE }.toList()) {
            val i = faturaDe(m.t)
            val parcela = m.v / m.parcelas
            val e = if (m.k == K.CREDITO && r.nextInt(100) < 6) m.t.plusMinutes(r.nextLong(720, 57600)).takeIf { it < fim } else null
            if (e != null) estornos.add(Estorno(e, m.id, parcela * m.parcelas))
            var posto = 0L
            for (j in 0 until m.parcelas) {
                if (i + j >= fecham.size) continue
                val de = if (j == 0) m.t else maxOf(m.t, fecham[i + j - 1])
                if (e != null && de > e) continue
                cargas.add(Carga(i + j, parcela, de, m.id)); posto += parcela
            }
            if (e != null && faturaDe(e) < fecham.size) cargas.add(Carga(faturaDe(e), -posto, e, m.id))
        }
        val pagou = vencem.toMutableList()
        for ((i, x) in vencem.withIndex()) {
            val v = cargas.filter { it.fatura == i }.sumOf { it.v }
            if (v > 0 && r2.nextInt(4) == 0) pagou[i] = fecham[i].plusMinutes(r2.nextLong(60, ChronoUnit.MINUTES.between(fecham[i], x))).withSecond(0)
            if (v > 0 && pagou[i] < fim) por(pagou[i], K.FATURA, v, fatura = i)
            else if (v < 0 && i + 1 < vencem.size) { cargas.add(Carga(i + 1, v, fecham[i], -1)); cargas.add(Carga(i, -v, fecham[i], -1)) }
        }

        // O outro cartão.
        val ml = ArrayList<FaturaML>()
        val novasML = ArrayList<Pair<LocalDateTime, Int>>()
        if (r.nextInt(4) > 0) {
            var resto = 0L
            for (i in 0 until 5) {
                val fecha = inicio.plusDays(30L * i + r.nextLong(3, 7))
                val nova = r.nextLong(5000, 90000)
                val f = FaturaML(i, fecha, fecha.plusDays(8), fecha.plusMinutes(if (r.nextInt(5) > 0) r.nextLong(300, 8640) else r.nextLong(8640, 36000)), nova + resto, resto, nova)
                ml.add(f); novasML.add(fecha.minusDays(r.nextLong(1, 26)) to i)
                val valores = when (r.nextInt(9)) {
                    0, 1 -> { val a = f.total * 29 / 359; val b = f.total * 30 / 359; listOf(a, b, f.total - a - b) }
                    2 -> listOf(f.total + 5000)
                    3 -> listOf(-f.total)
                    4 -> listOf(f.total * 2 / 3)
                    else -> listOf(f.total)
                }
                for (v in valores.filter { it != 0L }) {
                    val t = fecha.plusMinutes(r.nextLong(144, 11376))
                    val p = por(t, if (v < 0) K.BOLETO_ML else K.PIX_ML, kotlin.math.abs(v), fatura = i)
                    p.organiza = maxOf(t, f.digita).plusMinutes(listOf(15L, 15L, 144L, 1440L, 8640L).random(r)); p.certo = r.nextInt(100) < 85
                    f.pagam.add(p)
                }
                resto = maxOf(0, f.total - valores.sumOf { kotlin.math.abs(it) })
            }
        }

        fun sinal(m: Mov) = if (m.k in entram) m.v else -m.v
        val daConta = movs.filter { it.k in naConta }
        fun contaEm(t: LocalDateTime) = 300000 + daConta.filter { it.t <= t }.sumOf { sinal(it) }
        fun itauEm(t: LocalDateTime) = cargas.filter { it.de <= t && pagou[it.fatura] > t }.sumOf { it.v }
        fun itauFechada(t: LocalDateTime) = cargas.filter { it.de <= t && pagou[it.fatura] > t && fecham[it.fatura] <= t }.sumOf { it.v }
        fun fechadaML(t: LocalDateTime) = ml.lastOrNull { it.fecha <= t }?.let { f -> maxOf(0, f.total - f.pagam.filter { it.t <= t }.sumOf { it.v }) } ?: 0L
        fun novasNoML(t: LocalDateTime) = novasML.filter { (q, i) -> q <= t && ml[i].fecha > t }.sumOf { ml[it.second].nova }
        // Só o que vence antes de o mês virar, ou já venceu.
        fun venceAntes(q: LocalDateTime, vira: String) = q.toLocalDate().toString() < vira
        fun itauAgora(t: LocalDateTime, vira: String) = cargas.filter { it.de <= t && pagou[it.fatura] > t && venceAntes(vencem[it.fatura], vira) }.sumOf { it.v }
        fun restoVencido(f: FaturaML, t: LocalDateTime, vira: String) = if (f.i > 0 && venceAntes(ml[f.i - 1].vence, vira)) maxOf(0, f.dentro - f.pagam.filter { it.t <= t }.sumOf { it.v }) else 0L
        fun fechadaMLAgora(t: LocalDateTime, vira: String) = ml.lastOrNull { it.fecha <= t }?.let { f -> if (venceAntes(f.vence, vira)) fechadaML(t) else restoVencido(f, t, vira) } ?: 0L
        fun novasNoMLAgora(t: LocalDateTime, vira: String) = novasML.filter { (q, i) -> q <= t && ml[i].fecha > t && venceAntes(ml[i].vence, vira) }.sumOf { ml[it.second].nova }

        val avisam = setOf(K.DEBITO, K.CREDITO, K.PIX_SAI, K.PIX_ENTRA, K.PIX_ML) + if (r.nextBoolean()) setOf(K.SALARIO) else emptySet()
        val avisados = movs.filter { it.k in avisam && r.nextInt(100) >= 3 }
        val comAviso = avisados.map { it.id }.toSet()
        val outroNome = movs.filter { r.nextInt(10) == 0 }.map { it.id }.toSet()
        val porAviso = movs.associateBy { it.aviso }
        fun nome(m: Mov) = when (m.k) { K.PIX_ML -> "Loja Virtual"; K.SALARIO -> "Empresa Exemplo"; else -> "Lugar " + "ABCDEFGH"[m.id % 8] + " Exemplo" }

        // ---- o que ele faz
        val acoes = ArrayList<Pair<LocalDateTime, () -> Unit>>()
        var livro = LivroCategorias().apply { comecarEm(ms(inicio) - 1) }
        var agora = inicio
        livro.relogio = { ms(agora) }
        var digitou: LocalDateTime? = null
        var antesDeApagar: Pair<LocalDateTime?, Set<Int>>? = null
        var linhas = emptySet<Int>()                      // o que o extrato já contou ao app
        val doExtrato = HashMap<String, Mov>()
        val apagados = HashSet<Int>()

        for (m in avisados) acoes.add(m.t to {
            val (titulo, texto) = when (m.k) {
                K.PIX_SAI, K.PIX_ML -> "Feito. Pix enviado" to "Você enviou R$ ${reais(m.v)} para ${nome(m)}."
                K.PIX_ENTRA, K.SALARIO -> "Pix recebido" to "Você recebeu um Pix de R$ ${reais(m.v)} de ${nome(m)}."
                else -> "Compra aprovada" to (if (m.parcelas > 1) "Compra de ${m.parcelas}x de R$ ${reais(m.v / m.parcelas)}" else "Compra de R$ ${reais(m.v)}") + " aprovada no cartão final #a1b2, em ${nome(m)}."
            }
            livro.acompanhar(listOf(Aviso(m.aviso, "com.itau", ms(m.t), ms(m.t), titulo, texto)), ms(m.t))
        })
        if (r2.nextInt(3) > 0) for (m in avisados.filter { it.k == K.SALARIO && r2.nextInt(100) < 90 }) acoes.add(m.t.plusMinutes(r2.nextLong(5, 5000)) to { livro.escolher(m.aviso, Categorias.SALARIO) })
        for (e in estornos.filter { it.mov in comAviso }) acoes.add(e.t to {
            livro.acompanhar(listOf(Aviso(Apoio.id(10_000 + e.mov), "com.itau", ms(e.t), ms(e.t), "Estorno", "Estorno de R$ ${reais(e.total)} no cartão final #a1b2, em ${nome(movs[e.mov - 1])}.")), ms(e.t))
        })
        fun digita(q: LocalDateTime) = acoes.add(q to { itauFechada(agora).let { livro.conferirConta(contaEm(agora), vence, it, itauEm(agora) - it, ms(agora)) }; digitou = agora })
        digita(inicio.plusHours(1))
        repeat(r.nextInt(0, 4)) { digita(quando()) }
        for (f in fecham) if (r.nextInt(100) < 85) digita(f.plusHours(r.nextLong(1, 220)))
        for (f in ml) acoes.add(f.digita to { f.codigo = livro.guardarFatura(null, "Cartão Azul", f.vence.toLocalDate().toString(), f.total, f.dentro > 0, "Compras", ms(agora))!! })
        for (f in ml) for (p in f.pagam) {
            fun paga() {
                if (f.codigo.isEmpty() || livro.faturas().none { it.fatura.codigo == f.codigo }) return
                if (p.k == K.BOLETO_ML) { livro.jaPaguei(f.codigo, p.t.toLocalDate().toString(), p.v, true, ms(agora)); return }
                val g = livro.gasto(p.aviso) ?: livro.todos.firstOrNull { doExtrato[it.id] === p } ?: return
                livro.pagarFatura(listOf(g.id), f.codigo)
            }
            if (p.certo) acoes.add(p.organiza!! to { paga() })
            else { acoes.add(p.organiza!! to { livro.escolher(p.aviso, listOf("Compras", Categorias.E_MEU, Categorias.IGNORAR).random(r)) }); acoes.add(p.organiza!!.plusDays(5) to { paga() }) }
            // Se o aviso não chegou, o Pix só aparece depois de um extrato.
            if (p.k == K.PIX_ML && p.id !in comAviso) for (n in 1L..4L) acoes.add(p.organiza!!.plusDays(12 * n) to { if (livro.todos.none { it.categoria == Categorias.FATURA && doExtrato[it.id] === p }) paga() })
        }
        repeat(r.nextInt(4, 21)) { acoes.add(quando() to {
            val quandoTirou = agora
            val hoje = quandoTirou.toLocalDate()
            val feitas = daConta.filter { it.posta <= quandoTirou }.sortedBy { it.posta }
            val de = if (r.nextBoolean()) inicio.toLocalDate() else hoje.minusDays(r.nextLong(5, 60))
            val dele = feitas.filter { it.posta.toLocalDate() >= de }
            if (dele.isNotEmpty()) {
                val lidas = dele.map { m ->
                    val n = if (m.id in outroNome) "OUTRO NOME QUALQUER" else nome(m).uppercase()
                    val (tipo, desc) = when (m.k) {
                        K.DEBITO -> "COMPRA DÉBITO" to n; K.PIX_SAI, K.PIX_ML -> "PIX ENVIADO" to n; K.PIX_ENTRA -> "PIX RECEBIDO" to n; K.SALARIO -> "SALÁRIO" to n
                        K.BOLETO, K.BOLETO_ML -> "BOLETO PAGO" to n; K.COFRINHO -> "SAÍDA APLIC AUTOMAT" to "COFRINHOS"; K.TARIFA -> "TARIFA" to "PACOTE EXEMPLO"
                        else -> "PAGAMENTO FATURA CARTAO ITAU" to ""
                    }
                    LinhaExtrato(m.posta.toLocalDate().toString(), tipo, desc, sinal(m))
                }
                val saldos = (listOf(de.minusDays(1)) + dele.map { it.posta.toLocalDate() }).distinct().associate { d -> d.toString() to 300000 + feitas.filter { it.posta.toLocalDate() <= d }.sumOf { sinal(it) } }
                val p = PlanoExtrato.montar(Extrato(lidas, saldos, 0), livro, ms(agora))
                p.itens.forEachIndexed { i, x -> doExtrato[x.gasto.id] = dele[i] }
                livro.importar(p.itens, p.itens.filter { it.marcado }.map { it.gasto.id }.toSet(), ms(agora), emptySet(), p.cobertura, p.paraSaldo)
                linhas = linhas + dele.map { it.id }
                if (livro.podeDesfazer(ms(agora)) == null) antesDeApagar = null
            }
        }) }
        // Ignorar, trocar de categoria, desfazer, devolver: nada disso pode mexer no saldo.
        repeat(20) { acoes.add(quando() to {
            val g = livro.todos.filter { it.categoria != Categorias.FATURA && doExtrato[it.id]?.k !in setOf(K.PIX_ML, K.FATURA) && porAviso[it.id]?.k != K.PIX_ML && it.especie != Especie.ESTORNO }.randomOrNull(r)
            if (g != null) {
                val c = if (g.pedeEntrada) Categorias.OUTRAS_ENTRADAS else listOf("Mercado", "Casa", Categorias.IGNORAR, Categorias.E_MEU).random(r)
                val m = if (r.nextInt(5) == 0) livro.devolver(g.id) else livro.escolher(g.id, c)
                if (m != null && r.nextInt(4) == 0) livro.desfazer(m)
            }
        }) }
        // A que ele digitou com o histórico apagado não tinha anterior para o app perguntar do resto: ele diz depois.
        fun restoDeNovo() = ml.filter { it.dentro > 0 }.forEach { f ->
            livro.faturas().firstOrNull { it.fatura.codigo == f.codigo && !it.fatura.comResto }?.let { livro.guardarFatura(f.codigo, "Cartão Azul", it.fatura.vence, f.total, true, "Compras", ms(agora)) }
        }
        if (r.nextInt(4) == 0) quando().let { q ->
            val tudo = r.nextInt(3) == 0
            acoes.add(q to { antesDeApagar = digitou to linhas; if (livro.apagar(tudo, agoraMs = ms(agora)) != null) { linhas = emptySet(); if (tudo) { digitou = null; apagados += avisados.filter { it.t <= agora }.map { it.id } } } else antesDeApagar = null })
            acoes.add(q.plusHours(r.nextLong(1, 100)) to { antesDeApagar?.let { (d, l) -> if (livro.desfazerApagar(ms(agora)) > 0) { linhas = linhas + l; if (digitou == null) digitou = d; apagados.clear(); restoDeNovo() }; antesDeApagar = null } })
        }

        // O aviso que ele apagou com o histórico já não conta nada ao app.
        fun sabe(id: Int) = id in comAviso && id !in apagados
        val passos = acoes.filter { it.first < fim } + List(25) { quando() to {} }
        val emOrdem = passos.sortedBy { it.first.truncatedTo(ChronoUnit.MINUTES) }
        for ((n, passo) in emOrdem.withIndex()) {
            val (q, faz) = passo
            agora = q.withSecond(0).withNano(0)
            livro.limpar(ms(agora))
            faz()
            for (p in livro.livre(ms(agora)).perguntas) if (r.nextInt(10) < 7) {
                val m = porAviso[p.id] ?: ml.flatMap { it.pagam }.firstOrNull { it.k == K.BOLETO_ML && it.v == p.centavos } ?: continue
                livro.responderPar(p.id, m.id in linhas, ms(agora))
            }
            livro.marcarEnviadas(livro.paraEnviar(50))
            livro = LivroCategorias.deTexto(livro.paraTexto()).also { l -> l.relogio = { ms(agora) } }
            // Dois acontecimentos no mesmo minuto: olha depois dos dois.
            if (n < emOrdem.lastIndex && emOrdem[n + 1].first.truncatedTo(ChronoUnit.MINUTES) == agora) continue
            val painel = livro.livre(ms(agora))
            val base = digitou ?: continue
            // O que ninguém contou ao app.
            val aindaNaoDigitada = ml.lastOrNull { it.fecha <= agora }?.takeIf { f -> livro.faturas().none { it.fatura.codigo == f.codigo } }
            val semAviso = daConta.filter { m -> m.t <= agora && m.t > base && m.k !in entram && m.k != K.FATURA && !sabe(m.id) && m.id !in linhas && !(m.k == K.BOLETO_ML && agora >= m.organiza!!) }.sumOf { it.v }
            fun semAvisoNoCartao(vale: (Carga) -> Boolean) = cargas.filter { it.v > 0 && it.mov > 0 && !sabe(it.mov) && it.de > digitou!! && it.de <= agora && vale(it) }.sumOf { it.v }
            conferir("Na conta menos todas", semente, agora, painel, painel.livre?.let { painel.naConta - painel.faturas },
                novasNoML(agora) + (if (aindaNaoDigitada != null) fechadaML(agora) else 0) + semAviso + semAvisoNoCartao { true },
                contaEm(agora) - itauEm(agora) - fechadaML(agora) - novasNoML(agora), conta)
            val vira = painel.viraEm
            // Pagou antes do mês dela, e o Itaú não avisa: só o extrato conta ao app.
            val pagouAntes = daConta.filter { it.k == K.FATURA && it.t <= agora && it.t > base && it.id !in linhas && !venceAntes(vencem[it.fatura], vira) }.sumOf { it.v }
            conferir("Livre", semente, agora, painel, painel.livre,
                novasNoMLAgora(agora, vira) + (if (aindaNaoDigitada != null) fechadaMLAgora(agora, vira) else 0) + semAviso + semAvisoNoCartao { venceAntes(vencem[it.fatura], vira) } + pagouAntes,
                contaEm(agora) - itauAgora(agora, vira) - fechadaMLAgora(agora, vira) - novasNoMLAgora(agora, vira), contaDoLivre)
            if (painel.livre != null && painel.livre != painel.naConta - painel.faturas) diferentes++
        }

        // No fim, tudo digitado e arrastado: o Gastei conta cada fatura uma vez, sem o resto da anterior.
        val soltos = ml.flatMap { it.pagam }.filter { p -> p.k == K.PIX_ML && p.id in comAviso && livro.gasto(p.aviso)?.let { it.categoria != Categorias.FATURA } == true }
        val todosPagos = ml.all { f -> f.codigo.isNotEmpty() && livro.faturas().firstOrNull { it.fatura.codigo == f.codigo }?.pago == f.pagam.sumOf { it.v } }
        if (ml.isNotEmpty() && soltos.isEmpty() && todosPagos) {
            completas++
            assertEquals(ml.sumOf { it.nova }, livro.faturas().sumOf { it.gasto }, "Gastei errado na história $semente")
            assertEquals(maxOf(0, ml.last().total - ml.last().pagam.sumOf { it.v }), livro.livre(ms(agora)).outras, "fatura errada na história $semente")
        }
    }
    private var completas = 0

    private fun conferir(qual: String, semente: Int, t: LocalDateTime, p: PainelLivre, numero: Long?, cego: Long, real: Long, conta: IntArray) {
        conta[0]++
        if (numero == null) { conta[1]++; return }
        val erro = numero - real
        if (erro > maxOf(cego, 0)) erros.add("$qual, história $semente em $t: no app $numero, de verdade $real, ninguém avisou $cego, $p")
        else conta[if (erro == 0L) 2 else if (erro < 0) 3 else 4]++
    }

    @Test fun `o Livre nunca promete a mais por erro da conta`() {
        val semente = System.getProperty("semente")?.toInt() ?: 1
        val quantas = System.getProperty("historias")?.toInt() ?: 150
        repeat(quantas) { historia(semente + it) }
        val com = conta[0] - conta[1]
        println("SÓ AS DO MÊS: exato ${contaDoLivre[2] * 100 / com}%, mais baixo ${contaDoLivre[3] * 100 / com}%, alto pelo que ninguém avisou ${contaDoLivre[4] * 100 / com}%; alguma fatura esperava em ${diferentes * 100 / com}%")
        println("LIVRE $quantas histórias, ${conta[0]} olhadas, ${conta[1]} só com Na conta; com o Livre: exato ${conta[2] * 100 / com}%, mais baixo ${conta[3] * 100 / com}%, alto pelo que ninguém avisou ${conta[4] * 100 / com}%, alto por erro ${erros.size}; fatura e Gastei conferidos no fim de $completas")
        assertTrue(erros.isEmpty(), "${erros.size} vezes. " + erros.distinctBy { it.substringBefore(" em 2") }.take(12).joinToString("\n"))
        assertTrue(conta[2] > quantas && contaDoLivre[2] > quantas && diferentes > quantas && completas > quantas / 10, "o sorteio precisa passar pelos casos: ${conta.toList()} $completas")
    }
}
