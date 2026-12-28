package app.itauavisos.core

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * As correções em qualquer ordem: pagar, corrigir "este e os próximos", devolver, desfazer velho, mudar total, dia e resto, "Já paguei", apagar a
 * fatura, apagar tudo, digitar de novo e Desfazer. A cada passo a conta é a soma direta do que saiu, cada Pix vale uma vez, e o script fica igual às faturas.
 * Tudo inventado. Mais histórias: -Dhistorias=4000 -Dsemente=11.
 */
class FaturaSorteioTest {
    private fun ms(q: String) = Horas.paraMs("$q:00-03:00")

    @Test fun `corrigir em qualquer ordem nunca deixa um total errado`() {
        val historias = System.getProperty("historias")?.toInt() ?: 300
        val semente = System.getProperty("semente")?.toInt() ?: 1
        for (s in semente until semente + historias) historia(s)
    }

    private fun historia(s: Int) {
        val r = Random(s)
        var agora = ms("2027-03-01T08:00")
        var l = LivroCategorias().apply { comecarEm(ms("2027-01-01T00:00")) }
        l.relogio = { agora }
        val passos = ArrayList<String>()
        val script = HashMap<String, Gasto>()
        val mudancas = ArrayList<Mudanca>()
        // O que saiu da conta de verdade desde que ele digitou: aviso ou "Já paguei", e o valor.
        val saiu = LinkedHashMap<String, Long>()
        var n = 0
        l.conferirConta(SALDO, 10, 0, 0, agora)
        repeat(45) {
            agora += r.nextLong(1, 40) * 3_600_000L
            l.limpar(agora)
            val fs = l.faturas()
            val pagos = fs.associate { it.fatura.codigo to it.pago }
            val pix = l.todos.filter { it.especie == Especie.PIX_ENVIADO }
            var mexeEmPagos = true
            when (r.nextInt(18)) {
                0, 1, 2 -> {
                    val id = Apoio.id(s * 100 + ++n); val v = r.nextInt(5, 300)
                    l.acompanhar(listOf(Aviso(id, "com.itau", agora, agora, "Feito. Pix enviado", "Você enviou R$ $v,00 para ${listOf("Ana Exemplo", "Bia Exemplo").random(r)}.")), agora)
                    saiu[id] = v * 100L; passos.add("pix $v")
                }
                3, 4 -> {
                    val v = DIAS.random(r); val resto = l.anteriorComResto(null, "Azul", v) != null && r.nextBoolean()
                    if (l.faturaNoDia("Azul", v) == null) { l.guardarFatura(null, "Azul", v, r.nextLong(100, 500) * 100, resto, "Compras", agora); passos.add("fatura $v $resto") }
                }
                5 -> fs.randomOrNull(r)?.fatura?.let { f -> l.guardarFatura(f.codigo, "Azul", f.vence, r.nextLong(100, 500) * 100, f.comResto, "Compras", agora); passos.add("total ${f.vence}"); mexeEmPagos = false }
                6 -> fs.randomOrNull(r)?.fatura?.let { f ->
                    val v = DIAS.random(r); val deu = l.guardarFatura(f.codigo, "Azul", v, f.total, f.comResto, "Lazer", agora) != null
                    assertEquals(v == f.vence || fs.none { it.fatura.vence == v }, deu); passos.add("dia ${f.vence} $v"); mexeEmPagos = false
                }
                7, 8 -> { val c = l.cards(0).randomOrNull(r); if (c != null && fs.isNotEmpty()) { l.pagarFatura(c.ids, fs.random(r).fatura.codigo)?.let { mudancas.add(it) }; passos.add("pagar ${c.quantos}") } }
                9, 10 -> pix.randomOrNull(r)?.let { g ->
                    val alcance = Alcance.entries.random(r); val c = listOf("Casa", Categorias.E_MEU, Categorias.IGNORAR).random(r)
                    l.corrigir(g.id, c, "", alcance)?.let { mudancas.add(it) }; passos.add("corrigir $c $alcance")
                    for (f in l.faturas()) assertEquals(pagos.getValue(f.fatura.codigo) - (if (g.fatura == f.fatura.codigo) g.centavos else 0), f.pago, "história $s: $passos")
                }
                11 -> { pix.randomOrNull(r)?.let { g -> l.devolver(g.id)?.let { mudancas.add(it) }; passos.add("devolver") } }
                12 -> { mudancas.randomOrNull(r)?.let { l.desfazer(it); mudancas.remove(it); passos.add("desfazer") } }
                13 -> fs.randomOrNull(r)?.let { f ->
                    val v = r.nextLong(10, 200) * 100; val daConta = r.nextBoolean()
                    val id = l.jaPaguei(f.fatura.codigo, Horas.dia(agora), v, daConta, agora)!!; if (daConta) saiu[id] = v; passos.add("ja paguei $v $daConta")
                }
                14 -> fs.randomOrNull(r)?.let { f ->
                    val fica = r.nextBoolean()
                    if (!fica) f.pagamentos.filter { it.porFora }.forEach { saiu.remove(it.id) }
                    l.apagarFatura(f.fatura.codigo, fica); passos.add("apagar fatura ${f.fatura.vence} $fica")
                }
                15 -> if (r.nextInt(3) == 0) {
                    l.apagar(true, agoraMs = agora); passos.add("apagar tudo")
                    if (r.nextBoolean()) fs.randomOrNull(r)?.fatura?.let { f -> l.guardarFatura(null, "azul", f.vence, f.total, false, "Compras", agora); passos.add("digitar de novo ${f.vence}") }
                }
                16 -> { l.desfazerApagar(agora); passos.add("desfazer o apagar") }
                17 -> { l.pagosSemFatura().randomOrNull(r)?.let { p -> fs.randomOrNull(r)?.let { l.ligarJaPaguei(p.id, it.fatura.codigo); passos.add("ligar") } }; if (r.nextInt(3) == 0) agora += 20L * 86_400_000L }
            }
            if (r.nextInt(3) > 0) l.paraEnviar(50).let { m -> m.forEach { script[it.id] = it }; l.marcarEnviadas(m) }
            l = LivroCategorias.deTexto(l.paraTexto()).also { x -> x.relogio = { agora } }
            val onde = "história $s: $passos"
            val painel = l.livre(agora)
            val faturas = l.faturas()
            if (!mexeEmPagos) assertEquals(pagos, faturas.associate { it.fatura.codigo to it.pago }, onde)
            if (painel.digitado != null) assertEquals(SALDO - saiu.values.sum(), painel.naConta, onde)
            assertTrue(l.todos.none { g -> g.categoria == Categorias.FATURA && faturas.none { it.fatura.codigo == g.fatura } }, "Pix preso, $onde")
            assertTrue(faturas.groupBy { it.fatura.cartao to it.fatura.vence }.all { it.value.size == 1 }, "fatura em dobro, $onde")
            assertEquals(l.todos.filter { it.categoria == Categorias.FATURA }.sumOf { it.centavos }, faturas.sumOf { f -> f.pagamentos.filter { !it.porFora && l.gasto(it.id) != null }.sumOf { it.centavos } }, onde)
            // O resto que passou de uma está dentro da outra, uma vez só.
            assertEquals(faturas.filter { it.passouPara != null }.sumOf { it.resto }, faturas.sumOf { f -> if (f.dentro == 0L) 0L else faturas.filter { it.fatura.codigo == f.fatura.restoDe }.sumOf { it.resto } }, onde)
            val noScript = HashMap(script).apply { l.paraEnviar(500).forEach { put(it.id, it) } }
            assertEquals(faturas.filter { it.gasto > 0 }.map { "${it.fatura.vence} ${it.gasto} ${it.fatura.categoria}" }.sorted(),
                noScript.values.filter { it.quem == LivroCategorias.FATURA_NO_SCRIPT && it.categoria != Categorias.IGNORAR }.map { "${Horas.dia(it.ms)} ${it.centavos} ${it.categoria}" }.sorted(), "script, $onde")
        }
    }

    private companion object {
        const val SALDO = 10_000_000L
        val DIAS = listOf("2027-04-10", "2027-05-10", "2027-06-10")
    }
}
