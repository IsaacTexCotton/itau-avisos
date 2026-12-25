package app.itauavisos.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Casos em que a 0.14.0 errava sem o Isaac escolher (revisão do plano, 24/12/2026). Nomes e valores inventados. */
class ErrosDeHojeTest {
    private val agora = Horas.paraMs("2026-12-24T12:00:00-03:00")
    private var n = 0
    private var livro = LivroCategorias().apply { comecarEm(Horas.inicioDoDia("2026-12-01")) }
    private fun l(d: String, tipo: String, nome: String, centavos: Long) = LinhaExtrato(d, tipo, nome, centavos)
    private fun importar(vararg linhas: LinhaExtrato, em: Long = agora) {
        val p = PlanoExtrato.montar(Extrato(linhas.toList(), emptyMap(), 0), livro, em)
        livro.importar(p.itens, p.itens.filter { it.marcado }.map { it.gasto.id }.toSet(), em)
    }
    private fun aviso(titulo: String, texto: String, hora: String): Gasto {
        val ms = Horas.paraMs(hora)
        livro.acompanhar(listOf(Aviso(Apoio.id(++n), "com.itau", ms, ms, titulo, texto)), agora + 60_000)
        return livro.gasto(Apoio.id(n))!!
    }
    private fun de(nome: String) = livro.todos.single { it.quem == nome }

    @Test fun `o aviso que o extrato ja trazia nunca volta a contar numa correcao do lugar`() {
        importar(l("2026-12-20", "COMPRA DÉBITO", "PADARIA EXEMPLO", -10000), l("2026-12-10", "COMPRA DÉBITO", "PADARIA EXEMPLO", -3000))
        val repetido = aviso("Compra aprovada", "Compra de R$ 100,00 aprovada no cartão final #a1b2, em PADARIA EXEMPLO.", "2026-12-20T09:00:00-03:00")
        assertEquals(Categorias.IGNORAR, repetido.categoria)
        val menor = livro.todos.single { it.centavos == 3000L }
        val m = livro.corrigir(menor.id, "Restaurante", "", Alcance.PROXIMOS)!!
        assertEquals(1, m.juntos)
        assertEquals(mapOf("Restaurante" to 13000L), livro.totais(0))
        assertEquals(Categorias.IGNORAR, livro.gasto(repetido.id)!!.categoria)
    }

    @Test fun `so a fatura que e claramente do Itau vira passagem sozinha`() {
        fun categoria(tipo: String, nome: String = "") = PlanoExtrato.montar(Extrato(listOf(l("2026-12-10", tipo, nome, -100)), emptyMap(), 0), livro, agora).itens.single().gasto.categoria
        for ((t, d) in listOf(
            "PAGAMENTO FATURA CARTAO" to "", "PAGTO CARTAO CREDITO" to "", "FATURA PAGA ITAUCARD" to "", "ITAUCARD" to "VISA PLATINUM", "PAG FATURA CARTAO DE CREDITO" to "ITAU",
            "DEB AUT FATURA CARTAO" to "ITAUCARD 1234", "PAGAMENTO CARTAO" to "CARTAO DE CREDITO",
            "FATURA PAGA ITAUCARD S A" to "", "PAGTO CARTAO CREDITO" to "BANCO ITAU", "FATURA CARTAO" to "ITAU UNIBANCO FINAL 1234", "DEB AUTOM CARTAO CREDITO" to "",
        )) assertEquals(Categorias.E_MEU, categoria(t, d), "$t $d")
        for ((t, d) in listOf(
            "PAGTO CARTAO DEBITO" to "", "PAGAMENTO CARTAO DE DEBITO" to "", "PAGTO CARTAO DEB VISA" to "", "PAGTO CARTAO VISA" to "", "PAG CARTAO" to "BANCO", "PAGTO CARTAO LOJA" to "", "PAGTO CARTAO" to "LOJA EXEMPLO", "PAGAMENTO FATURA CARTAO" to "OUTRO BANCO", "FATURA CARTAO CREDITO LOJA EXEMPLO" to "", "PAGTO CARTAO CREDITO" to "BANCO EXEMPLO",
        )) assertEquals("", categoria(t, d), "$t $d")
    }

    @Test fun `estorno do extrato so segue compra de mesmo nome, e quando ha uma so`() {
        importar(
            l("2026-12-10", "COMPRA DÉBITO", "MERCADO", -5000), l("2026-12-12", "ESTORNO DE COMPRA DÉBITO", "MERCADO LIVRE", 5000), l("2026-12-13", "ESTORNO DE COMPRA DÉBITO", "", 5000),
            l("2026-12-10", "COMPRA DÉBITO", "FARMACIA", -700), l("2026-12-11", "COMPRA DÉBITO", "FARMACIA", -700), l("2026-12-12", "ESTORNO DE COMPRA DÉBITO", "FARMACIA", 700),
            l("2026-12-10", "COMPRA DÉBITO", "Loja Exemplo", -900), l("2026-12-12", "ESTORNO DE COMPRA DÉBITO", "LOJA EXEMPLO", 900),
        )
        val estornos = livro.todos.filter { it.especie == Especie.ESTORNO }
        assertEquals(listOf("LOJA EXEMPLO"), estornos.filter { it.segue.isNotEmpty() }.map { it.quem })
        assertEquals(3, livro.pendentes.count { it.especie == Especie.ESTORNO })
    }

    // ---------- o que já tinha entrado pela 0.14.0 ----------

    /** O caderno como a 0.14.0 o deixava: sem a linha das regras, com a passagem e o estorno que ela punha. */
    private fun cadernoAntigo() {
        importar(
            l("2026-12-10", "PAGTO CARTAO LOJA", "", -20000), l("2026-12-11", "PAGAMENTO FATURA CARTAO", "", -90000), l("2026-12-11", "RESGATE", "COFRINHOS", 5000),
            l("2026-12-10", "COMPRA DÉBITO", "MERCADO", -5000), l("2026-12-12", "ESTORNO DE COMPRA DÉBITO", "MERCADO LIVRE", 5000),
            l("2026-12-10", "COMPRA DÉBITO", "LOJA EXEMPLO", -900), l("2026-12-12", "ESTORNO DE COMPRA DÉBITO", "LOJA EXEMPLO", 900),
        )
        val mercado = de("MERCADO")
        livro.escolher(mercado.id, "Mercado")
        val b64 = { s: String -> java.util.Base64.getEncoder().encodeToString(s.toByteArray()) }
        fun trocar(id: String, categoria: String, segue: String) = { linha: String ->
            if (!linha.startsWith("gasto\t$id")) linha else linha.split('\t').toMutableList().also { it[10] = b64(categoria); it[12] = "APP"; it[13] = "true"; it[14] = segue; it[17] = "0" }.joinToString("\t")
        }
        val loja = trocar(de("PAGTO CARTAO LOJA").id, Categorias.E_MEU, "")
        val volta = trocar(de("MERCADO LIVRE").id, "Mercado", mercado.id)
        livro = LivroCategorias.deTexto(livro.paraTexto().lines().filterNot { it.startsWith("regras") }.joinToString("\n") { volta(loja(it)) })
        assertEquals(Categorias.E_MEU to "Mercado", de("PAGTO CARTAO LOJA").categoria to de("MERCADO LIVRE").categoria)
    }

    @Test fun `uma vez so, o que as regras novas nao aceitam volta para os cards`() {
        cadernoAntigo()
        assertEquals(2, livro.reverRegras())
        assertEquals(setOf("PAGTO CARTAO LOJA", "MERCADO LIVRE", "LOJA EXEMPLO"), livro.pendentes.map { it.quem }.toSet())
        assertEquals(setOf(de("PAGTO CARTAO LOJA").id, de("MERCADO LIVRE").id), livro.paraEnviar(50).map { it.id }.toSet() - livro.todos.filter { it.quem in setOf("MERCADO", "LOJA EXEMPLO") }.map { it.id }.toSet())
        assertEquals(Categorias.E_MEU, de("PAGAMENTO FATURA CARTAO").categoria)
        assertEquals("Mercado", de("MERCADO").categoria)
        // Ele diz que é dele mesmo: não volta de novo, nem depois de fechar o app.
        livro.escolher(de("PAGTO CARTAO LOJA").id, Categorias.E_MEU)
        livro = LivroCategorias.deTexto(livro.paraTexto())
        assertEquals(0, livro.reverRegras())
        assertEquals(Categorias.E_MEU, de("PAGTO CARTAO LOJA").categoria)
    }

    @Test fun `rever as regras nao mexe no que ele escolheu, nem no estorno que veio por aviso`() {
        cadernoAntigo()
        livro.corrigir(de("PAGTO CARTAO LOJA").id, Categorias.E_MEU, "", Alcance.SO_ESTE)
        livro.corrigir(de("MERCADO LIVRE").id, "Mercado", "", Alcance.SO_ESTE)
        aviso("Compra aprovada", "Compra de R$ 77,00 aprovada no cartão final #a1b2, em LOJA A.", "2026-12-24T08:00:00-03:00")
        val e = aviso("Estorno", "Estorno de R$ 77,00 no cartão final #a1b2, em LOJA B.", "2026-12-24T09:00:00-03:00")
        assertTrue(e.segue.isNotEmpty())
        assertEquals(0, livro.reverRegras())
        assertEquals(e.segue, livro.gasto(e.id)!!.segue)
    }

    /** O caderno como a 0.15.0 o deixava: a linha do cofrinho esperando resposta. */
    private fun comoNa0150(vararg quem: String) {
        val b64 = { s: String -> java.util.Base64.getEncoder().encodeToString(s.toByteArray()) }
        val ids = quem.map { de(it).id }
        livro = LivroCategorias.deTexto(livro.paraTexto().lines().joinToString("\n") { linha ->
            when {
                linha.startsWith("regras") -> "regras\t2"
                ids.none { linha.startsWith("gasto\t$it") } -> linha
                else -> linha.split('\t').toMutableList().also { it[10] = b64(""); it[12] = "NINGUEM"; it[13] = "true" }.joinToString("\t")
            }
        })
        assertEquals(quem.toSet(), livro.pendentes.map { it.quem }.toSet())
    }

    @Test fun `uma vez so, o cofrinho que esperava resposta vira E meu e o script fica sabendo`() {
        importar(l("2026-12-10", "DINHEIRO GUARDADO", "COFRINHOS", -16280), l("2026-12-11", "TRANSFERENCIA", "COFRINHO BAR", -1000))
        comoNa0150("DINHEIRO GUARDADO: COFRINHOS", "TRANSFERENCIA: COFRINHO BAR")
        assertEquals(1, livro.reverRegras())
        val g = de("DINHEIRO GUARDADO: COFRINHOS")
        assertEquals(Categorias.E_MEU to Origem.APP, g.categoria to g.origem)
        assertTrue(g.id in livro.paraEnviar(50).map { it.id }, "o script contava como gasto")
        assertEquals(listOf("TRANSFERENCIA: COFRINHO BAR"), livro.pendentes.map { it.quem })
        // Se ele devolver a linha para os cards, ela fica lá.
        livro.devolver(g.id)
        livro = LivroCategorias.deTexto(livro.paraTexto())
        assertEquals(0, livro.reverRegras())
        assertEquals("", de("DINHEIRO GUARDADO: COFRINHOS").categoria)
    }

    @Test fun `desfazer um apagamento feito na versao antiga tambem traz o cofrinho como E meu, e so dessa vez`() {
        importar(l("2026-12-10", "DINHEIRO GUARDADO", "COFRINHOS", -16280), l("2026-12-11", "COMPRA DÉBITO", "LOJA EXEMPLO", -1000))
        comoNa0150("DINHEIRO GUARDADO: COFRINHOS", "LOJA EXEMPLO")
        livro.apagar(tudo = false, agoraMs = agora)
        livro.reverRegras()
        assertEquals(2, livro.desfazerApagar(agora))
        val g = de("DINHEIRO GUARDADO: COFRINHOS")
        assertEquals(Categorias.E_MEU, g.categoria)
        assertTrue(g.id in livro.paraEnviar(50).map { it.id })
        assertEquals(listOf("LOJA EXEMPLO"), livro.pendentes.map { it.quem })
        // Depois disso, o que ele devolve continua devolvido, mesmo apagando e desfazendo.
        livro.devolver(g.id)
        livro.apagar(tudo = false, agoraMs = agora)
        livro.desfazerApagar(agora)
        assertEquals("", de("DINHEIRO GUARDADO: COFRINHOS").categoria)
    }

    @Test fun `o cofrinho que ele ja respondeu nao muda, nem a linha de aplicacao que ele devolveu`() {
        importar(l("2026-12-10", "DINHEIRO GUARDADO", "COFRINHOS", -16280), l("2026-12-11", "APLIC AUT", "COFRINHOS", -5000))
        comoNa0150("DINHEIRO GUARDADO: COFRINHOS", "APLIC AUT: COFRINHOS")
        livro.escolher(de("DINHEIRO GUARDADO: COFRINHOS").id, "Casa")
        assertEquals(0, livro.reverRegras())
        assertEquals("Casa" to "", de("DINHEIRO GUARDADO: COFRINHOS").categoria to de("APLIC AUT: COFRINHOS").categoria)
    }

    @Test fun `quem vem da 0_15_0 nao ve de novo o estorno que o app ja tinha ligado`() {
        importar(l("2026-12-10", "COMPRA DÉBITO", "LOJA EXEMPLO", -900), l("2026-12-12", "ESTORNO DE COMPRA DÉBITO", "LOJA EXEMPLO", 900))
        importar(l("2026-12-05", "COMPRA DÉBITO", "LOJA EXEMPLO", -900))
        livro = LivroCategorias.deTexto(livro.paraTexto().lines().joinToString("\n") { if (it.startsWith("regras")) "regras\t2" else it })
        assertEquals(1, livro.todos.count { it.segue.isNotEmpty() })
        assertEquals(0, livro.reverRegras())
        assertEquals(1, livro.todos.count { it.segue.isNotEmpty() })
    }

    @Test fun `caderno novo ja nasce com as regras vistas`() {
        assertEquals(0, livro.reverRegras())
        importar(l("2026-12-10", "RESGATE", "COFRINHOS", 5000))
        assertEquals(0, livro.reverRegras())
        assertFalse(livro.todos.any { it.categoria.isEmpty() })
    }

    // ---------- achados da revisão do código (24/12/2026) ----------

    private fun compraPorAviso(loja: String, valor: String, hora: String) = aviso("Compra aprovada", "Compra de R$ $valor aprovada no cartão final #a1b2, em $loja.", hora)
    private fun estornoPorAviso(loja: String, valor: String, hora: String) = aviso("Estorno", "Estorno de R$ $valor no cartão final #a1b2, em $loja.", hora)

    @Test fun `desfazer a compra desfaz o estorno que chegou depois`() {
        val a = compraPorAviso("LOJA A", "55,00", "2026-12-23T09:00:00-03:00")
        val m = livro.escolher(a.id, "Saúde")!!
        val e = estornoPorAviso("LOJA A", "55,00", "2026-12-23T10:00:00-03:00")
        assertEquals("Saúde", e.categoria)
        assertTrue(livro.desfazer(m))
        assertEquals("", livro.gasto(e.id)!!.categoria)
        assertEquals(emptyMap(), livro.totais(0))
    }

    @Test fun `o estorno da compra que o extrato ja tinha trazido desconta da linha do extrato`() {
        importar(l("2026-12-20", "COMPRA DÉBITO", "LOJA A", -10000))
        compraPorAviso("LOJA A", "100,00", "2026-12-20T09:00:00-03:00")
        livro.escolher(livro.pendentes.single().id, "Mercado")
        val e = estornoPorAviso("LOJA A", "100,00", "2026-12-23T10:00:00-03:00")
        assertEquals("Mercado", e.categoria)
        assertEquals(mapOf("Mercado" to 0L), livro.totais(0))
        livro.corrigir(livro.todos.single { it.importadoMs > 0 }.id, "Casa", "", Alcance.SO_ESTE)
        assertEquals(mapOf("Casa" to 0L), livro.totais(0))
    }

    @Test fun `o aviso repetido nao volta para os cards nem ganha categoria, a nao ser que ele diga que sao dois`() {
        importar(l("2026-12-20", "COMPRA DÉBITO", "LOJA A", -10000))
        val r = compraPorAviso("LOJA A", "100,00", "2026-12-20T09:00:00-03:00")
        livro.escolher(livro.pendentes.single().id, "Mercado")
        assertTrue(livro.ehRepetido(r.id))
        assertEquals(null, livro.devolver(r.id)); assertEquals(null, livro.escolher(r.id, "Mercado")); assertEquals(null, livro.corrigir(r.id, "Mercado", "", Alcance.PROXIMOS))
        assertEquals(mapOf("Mercado" to 10000L), livro.totais(0))
        livro.contarTambem(r.id)
        assertFalse(livro.ehRepetido(r.id))
        assertEquals(mapOf("Mercado" to 20000L), livro.totais(0))
    }

    @Test fun `desfazer um apagamento de antes da regra nova tambem reve o que o app tinha posto`() {
        cadernoAntigo()
        livro.apagar(tudo = false, agoraMs = agora)
        livro.reverRegras()
        livro.desfazerApagar(agora)
        assertEquals("", de("PAGTO CARTAO LOJA").categoria)
    }

    @Test fun `estorno pergunta quando outra compra de nome mais longo tambem pode ser a dele`() {
        compraPorAviso("Atacado Exemplo Centro", "50,00", "2026-12-10T09:00:00-03:00")
        importar(l("2026-12-12", "COMPRA DÉBITO", "ATACADO EXEMPLO", -5000), l("2026-12-20", "ESTORNO DE COMPRA DÉBITO", "ATACADO EXEMPLO", 5000))
        assertEquals("", livro.todos.single { it.especie == Especie.ESTORNO }.segue)
    }

    @Test fun `quando o Desfazer nao serve mais, nada muda`() {
        val a = compraPorAviso("LOJA A", "10,00", "2026-12-23T09:00:00-03:00")
        val m = livro.escolher(a.id, "Mercado")!!
        val b = compraPorAviso("LOJA A", "20,00", "2026-12-23T10:00:00-03:00")
        livro.corrigir(a.id, "Casa", "", Alcance.SO_ESTE)
        assertFalse(livro.desfazer(m))
        assertEquals("Mercado", livro.gasto(b.id)!!.categoria)
        assertEquals("Mercado", livro.lugares.single().categoria)
    }

    @Test fun `apagar o extrato depois de 60 dias tambem guarda o que ele escolheu`() {
        val linha = l("2026-12-20", "PIX ENVIADO", "MARINA EXEMPLO", -500)
        importar(linha)
        livro.escolher(livro.pendentes.single().id, "Lazer")
        livro.marcarEnviadas(livro.paraEnviar(50))
        val depois = agora + 61 * 86_400_000L
        livro.limpar(depois)
        assertTrue(livro.todos.isEmpty())
        livro.apagar(tudo = false, agoraMs = depois)
        importar(linha, em = depois)
        assertEquals("Lazer", livro.todos.single().categoria)
    }
}
