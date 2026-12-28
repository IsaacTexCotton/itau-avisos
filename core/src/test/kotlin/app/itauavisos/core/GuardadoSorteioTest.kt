package app.itauavisos.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A prova do Guardado com o código de verdade: sorteia guardar, retirar, extratos (inteiros, dos últimos dias, de mês fechado), linhas não lidas
 * ou deixadas de fora, nomes que o app não conhece, respostas (certas) ou silêncio, apagar, desfazer e a limpeza dos 60 dias. Sempre que a tela
 * não pede para conferir, o total tem que ser o certo pela data do extrato. Uma parte das histórias tem valores que se repetem, PDF tirado dias
 * antes de entrar no app, topo que o app não leu, período que termina no fim do mês e saldo que não
 * traz o cofrinho. Tudo inventado.
 */
class GuardadoSorteioTest {
    private class Mov(val hora: LocalDateTime, val centavos: Long, val nome: Int)       // nome 0: cofrinho; 1: cofrinho com nome próprio; 2: não é cofrinho
    private class Linha(val mov: Mov?, val dia: LocalDate, val hora: LocalDateTime, val linha: LinhaExtrato)
    private val feriados = listOf("2026-12-25", "2026-12-31", "2027-01-01", "2027-02-08", "2027-02-09", "2027-03-26", "2027-04-21").map { LocalDate.parse(it) }.toSet()
    private val inicio = LocalDateTime.parse("2026-12-01T00:00:00")
    private fun util(d: LocalDate) = d.dayOfWeek !in setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY) && d !in feriados
    /** O pior caso: o banco data no dia útil seguinte o que foi feito depois das 20h ou em dia não útil. */
    private fun datado(q: LocalDateTime, atrasa: Boolean): LocalDate {
        if (!atrasa || (util(q.toLocalDate()) && q.hour < 20)) return q.toLocalDate()
        return generateSequence(q.toLocalDate().plusDays(1)) { it.plusDays(1) }.first { util(it) }
    }
    private fun ms(q: LocalDateTime) = Horas.paraMs(q.withNano(0).toString().let { if (it.length == 16) "$it:00" else it } + "-03:00")

    /** Quantas vezes o total estava certo sem aviso, certo com aviso, errado com aviso; o errado sem aviso é a falha. */
    private val conta = IntArray(4)

    private fun historia(r: Random, atrasa: Boolean) {
        fun quando() = inicio.plusDays(r.nextLong(150)).plusMinutes(r.nextLong(121, 1429))
        val iguais = r.nextInt(3) == 0
        val antigo = r.nextInt(3) == 0
        val topoRuim = r.nextInt(3) == 0
        val saldoSem = r.nextInt(4) == 0
        val movs = List(r.nextInt(3, 30)) { Mov(quando(), (if (r.nextInt(3) == 0) -1 else 1) * (if (iguais) r.nextLong(1, 4) * 10000 else r.nextLong(1000, 50000)), if (r.nextInt(10) > 1) 0 else r.nextInt(1, 3)) }
        val conhecidas = movs.map { m ->
            val (tipo, desc) = when (m.nome) { 0 -> (if (m.centavos > 0) "SAÍDA APLIC AUTOMAT" else "RESGATE") to "COFRINHOS"; 1 -> (if (m.centavos > 0) "DINHEIRO GUARDADO" else "RESGATE") to "VIAGEM"; else -> "RESGATE" to "CDB EXEMPLO" }
            datado(m.hora, atrasa).let { Linha(m, it, m.hora, LinhaExtrato(it.toString(), tipo, desc, -m.centavos)) }
        } + List(60) { quando().let { q -> Linha(null, q.toLocalDate(), q, LinhaExtrato(q.toLocalDate().toString(), "COMPRA DÉBITO", "LOJA ${it % 7}", -r.nextLong(100, 90000))) } }
        val linhas = conhecidas.sortedBy { it.dia }
        val perdidas = linhas.filter { r.nextInt(100) < 2 && !(saldoSem && it.mov != null) }.toSet()          // o app nunca consegue ler; sem o saldo, só a frase da tela avisa
        val modo = r.nextInt(3)
        val acoes = (List(r.nextInt(2, 9)) { "extrato" } + List(r.nextInt(1, 4)) { "digita" } + List(r.nextInt(3)) { listOf("apaga", "apaga tudo").random(r) } + List(r.nextInt(2)) { "desfaz" }).map { quando() to it }.sortedBy { it.first }

        var livro = LivroCategorias()
        var digitou: LocalDateTime? = null
        var guardado: LocalDateTime? = null              // o valor de antes de "apagar tudo"
        fun real(q: LocalDateTime) = 10_000_000 + movs.filter { it.nome < 2 && it.hora <= q }.sumOf { it.centavos }
        for ((agora, acao) in acoes) {
            livro.limpar(ms(agora))
            when (acao) {
                "digita" -> { livro.digitarGuardado(real(agora), ms(agora)); digitou = agora }
                "apaga" -> livro.apagar(tudo = false, agoraMs = ms(agora))
                "apaga tudo" -> if (livro.apagar(tudo = true, agoraMs = ms(agora)) != null) { guardado = digitou; digitou = null }
                "desfaz" -> livro.podeDesfazer(ms(agora))?.let { if (it.tudo) digitou = digitou ?: guardado; livro.desfazerApagar(ms(agora)) }
                else -> {
                    val tirado = if (antigo) agora.minusDays(r.nextLong(25)) else agora
                    val hoje = tirado.toLocalDate()
                    val (de, ate) = when (modo) { 0 -> inicio.toLocalDate() to hoje; 1 -> hoje.minusDays(r.nextLong(5, 60)) to hoje; else -> hoje.withDayOfMonth(1).minusDays(1).let { it.withDayOfMonth(1) to it } }
                    val feitas = linhas.filter { it.hora <= tirado && it.dia <= hoje }
                    val dele = feitas.filter { it.dia in de..ate && it !in perdidas }.map { it.linha }
                    if (dele.isEmpty()) continue
                    val saldos = generateSequence(de.minusDays(1)) { it.plusDays(1) }.takeWhile { it <= ate }.associate { d -> d.toString() to 5_000_000 + feitas.filter { it.dia <= d && !(saldoSem && it.mov?.nome == 0) }.sumOf { it.linha.centavos } }
                    val p = PlanoExtrato.montar(Extrato(
                        dele, saldos, 0, 0, if (topoRuim && r.nextBoolean()) null else de.toString() to (if (topoRuim && ate == hoje) hoje.withDayOfMonth(hoje.lengthOfMonth()) else ate).toString(),
                        if (topoRuim && r.nextBoolean()) null else hoje.toString(),
                    ), livro, ms(agora))
                    livro.importar(p.itens, p.itens.filter { it.marcado && r.nextInt(100) >= 3 }.map { it.gasto.id }.toSet(), ms(agora), emptySet(), p.cobertura)
                    if (livro.podeDesfazer(ms(agora)) == null) guardado = null
                }
            }
            val antes = livro.guardado(ms(agora))
            for (q in antes.perguntas) if (r.nextInt(10) < 7) when (q) {
                is PerguntaGuardado.Nome -> livro.responderNome(q.ids, "CDB" !in q.quem)
                // Duas iguais, uma de antes e outra de depois: nem ele saberia qual é qual.
                is PerguntaGuardado.Data -> conhecidas.filter { it.mov?.nome != 2 && it.dia.toString() == q.dia && it.mov?.centavos == q.centavos }.map { it.hora <= digitou!! }.distinct().singleOrNull()?.let { livro.responderData(q.id, it) }
            }
            livro = LivroCategorias.deTexto(livro.paraTexto())
            val p = livro.guardado(ms(agora))
            assertEquals(digitou != null, p.valor != null, "$acao $agora")
            val a = digitou ?: continue
            // Com valores repetidos não dá para saber qual das linhas depois do último dia completo entrou.
            if (iguais && (p.depois > 0 || p.ate == null)) continue
            val noCaderno = livro.importados().groupBy { Triple(Horas.dia(it.ms), it.centavos, it.sinal) }
            val certo = p.valor!!.centavos + conhecidas.filter { c ->
                c.mov != null && c.mov.nome < 2 && c.hora > a && c.hora <= agora && ((p.ate != null && c.dia.toString() <= p.ate) ||
                    Triple(c.dia.toString(), kotlin.math.abs(c.mov.centavos), if (c.mov.centavos > 0) ResumoAviso.Sinal.SAIDA else ResumoAviso.Sinal.ENTRADA) in noCaderno)
            }.sumOf { it.mov!!.centavos }
            conta[(if (p.confira) 1 else 0) + (if (p.total == certo) 0 else 2)]++
            assertTrue(p.total == certo || p.confira, "errado sem aviso: $acao em $agora, digitou em $a, total ${p.total}, certo $certo, até ${p.ate}")
        }
    }

    @Test fun `o total nunca sai errado calado`() {
        val semente = System.getProperty("semente")?.toInt() ?: 7
        val r = Random(semente)
        repeat(System.getProperty("historias")?.toInt() ?: 2000) { historia(r, atrasa = it % 2 == 0) }
        println("GUARDADO certo sem aviso ${conta[0]}, certo com aviso ${conta[1]}, errado com aviso ${conta[3]}, errado sem aviso ${conta[2]}")
        assertTrue(conta[0] > 1000 && conta[3] > 100, "o sorteio precisa passar pelos casos: ${conta.toList()}")
    }
}
