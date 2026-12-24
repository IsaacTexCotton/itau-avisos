package app.itauavisos.core

import java.io.File
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** O caderno das categorias (parte 1 aprovada em 22/12/2026). Nomes e valores inventados. */
class LivroCategoriasTest {
    private val dia = 86_400_000L
    private val agora = Apoio.HORA
    private var n = 0
    private val livro = LivroCategorias().apply { comecarEm(agora - 90 * dia) }

    private fun aviso(titulo: String, texto: String, ms: Long = agora + n * 1000L) = Aviso(Apoio.id(++n), "com.itau", ms, ms, titulo, texto)
    private fun compra(loja: String, valor: String = "10,00", ms: Long = agora + n * 1000L, extra: String = "") =
        aviso("Compra aprovada", "Compra de R$ $valor aprovada no cartão final #a1b2$extra, em $loja.", ms)
    private fun pix(nome: String, valor: String = "35,00", ms: Long = agora + n * 1000L) = aviso("Feito. Pix enviado", "Você enviou R$ $valor para $nome.", ms)
    private fun recebido(nome: String, valor: String = "35,00") = aviso("Pix recebido", "Você recebeu R$ $valor de $nome.")
    private fun estorno(loja: String, valor: String = "10,00") = aviso("Estorno", "Estorno de R$ $valor no cartão final #a1b2, em $loja.")
    private fun entra(a: Aviso): Gasto = livro.acompanhar(listOf(a), agora + dia).single()
    private fun Gasto.agora() = livro.gasto(id)!!

    // ---------- memória ----------

    @Test fun `lugar novo pergunta, e da segunda vez entra sozinho`() {
        val a = entra(compra("PADARIA EXEMPLO"))
        assertEquals("", a.categoria)
        assertEquals(listOf(a), livro.pendentes)
        livro.escolher(a.id, "Mercado")
        val b = entra(compra("Padária  Exemplo"))      // acento, maiúscula e espaço não mudam o lugar
        assertEquals("Mercado", b.categoria)
        assertEquals(Origem.APP, b.origem)
        assertFalse(b.enviada)
        assertTrue(livro.pendentes.isEmpty())
    }

    @Test fun `nome parecido e outro lugar`() {
        livro.escolher(entra(compra("PADARIA EXEMPLO")).id, "Mercado")
        assertEquals("", entra(compra("PADARIA EXEMPLO CENTRO")).categoria)
    }

    @Test fun `Pix pergunta sempre, e a ultima escolha vem como palpite`() {
        livro.escolher(entra(pix("Marina Exemplo")).id, "Lazer")
        val b = entra(pix("Marina Exemplo"))
        assertEquals("", b.categoria)
        assertEquals("Lazer", livro.palpites(b).first())
        assertTrue(livro.lugares.isEmpty())
    }

    @Test fun `Pix fixo pode ser lembrado, e cartao e Pix com o mesmo nome nao se misturam`() {
        val a = entra(pix("Imobiliaria Exemplo"))
        livro.corrigir(a.id, "Casa", "", Alcance.PROXIMOS)
        assertEquals("Casa", entra(pix("Imobiliaria Exemplo")).categoria)
        assertEquals("", entra(compra("Imobiliaria Exemplo")).categoria)
        assertEquals("", entra(recebido("Imobiliaria Exemplo")).categoria)
    }

    @Test fun `escolher um card leva junto os outros do mesmo lugar que esperavam`() {
        val a = entra(compra("LOJA A")); val b = entra(compra("LOJA A")); val c = entra(compra("LOJA B"))
        val m = livro.escolherCard(listOf(b.id, a.id), "Compras")!!
        assertEquals(1, m.juntos)
        assertEquals("Compras" to Origem.APP, b.agora().let { it.categoria to it.origem })
        assertEquals("", c.agora().categoria)
    }

    @Test fun `corrigir so este nao muda o lugar`() {
        livro.escolher(entra(compra("LOJA A")).id, "Mercado")
        val b = entra(compra("LOJA A"))
        livro.corrigir(b.id, "Casa", "", Alcance.SO_ESTE)
        assertEquals("Casa", b.agora().categoria)
        assertEquals("Mercado", entra(compra("LOJA A")).categoria)
    }

    @Test fun `este e os proximos arruma os que o app pos e nunca os que ele escolheu`() {
        val a = entra(compra("LOJA A")); livro.escolher(a.id, "Mercado")
        val b = entra(compra("LOJA A")); val c = entra(compra("LOJA A"))
        livro.corrigir(c.id, "Casa", "", Alcance.PROXIMOS)
        assertEquals("Mercado", a.agora().categoria)
        assertEquals("Casa", b.agora().categoria)
        assertEquals("Casa", entra(compra("LOJA A")).categoria)
    }

    @Test fun `perguntar sempre faz a loja voltar a perguntar, mesmo depois de outra escolha`() {
        val a = entra(compra("LOJA DE TUDO")); livro.escolher(a.id, "Mercado")
        livro.corrigir(entra(compra("LOJA DE TUDO")).id, "Lazer", "", Alcance.SEMPRE_PERGUNTAR)
        val c = entra(compra("LOJA DE TUDO"))
        assertEquals("", c.categoria)
        livro.escolher(c.id, "Casa")
        assertEquals("", entra(compra("LOJA DE TUDO")).categoria)
        livro.esquecer(livro.lugares.single().chave)
        val d = entra(compra("LOJA DE TUDO"))
        livro.escolher(d.id, "Casa")
        assertEquals("Casa", entra(compra("LOJA DE TUDO")).categoria)
    }

    @Test fun `Salario e Reembolso nunca sao lembrados`() {
        val a = entra(recebido("EMPRESA EXEMPLO", "2.900,00"))
        livro.corrigir(a.id, Categorias.SALARIO, "", Alcance.PROXIMOS)
        assertEquals("", entra(recebido("EMPRESA EXEMPLO", "900,00")).categoria)
        val r = entra(recebido("Amigo Exemplo"))
        livro.corrigir(r.id, Categorias.REEMBOLSO, "Restaurante", Alcance.PROXIMOS)
        assertEquals("", entra(recebido("Amigo Exemplo")).categoria)
        assertTrue(livro.lugares.isEmpty())
    }

    @Test fun `aviso sem regra tem o titulo no lugar do nome e nao e lembrado`() {
        val a = entra(aviso("Débito automático", "Pagamento de R$ 89,90 realizado."))
        livro.corrigir(a.id, "Casa", "", Alcance.PROXIMOS)
        assertEquals("", entra(aviso("Débito automático", "Pagamento de R$ 50,00 realizado.")).categoria)
    }

    @Test fun `ignorar uma compra no card nao ensina o lugar`() {
        livro.escolher(entra(compra("LOJA A")).id, Categorias.IGNORAR)
        assertEquals("", entra(compra("LOJA A")).categoria)
    }

    @Test fun `Reembolso exige a categoria de onde desconta, e categoria inventada nao entra`() {
        val a = entra(recebido("Amigo Exemplo"))
        assertNull(livro.escolher(a.id, Categorias.REEMBOLSO))
        assertNull(livro.escolher(a.id, "Mercado", "Casa"))
        assertNull(livro.escolher(a.id, "Inventada"))
        assertNull(livro.escolher("não existe", "Mercado"))
        assertEquals("", a.agora().categoria)
        assertNotNull(livro.escolher(a.id, Categorias.REEMBOLSO, "Restaurante"))
    }

    // ---------- desfazer e devolver ----------

    @Test fun `desfazer deixa os gastos e a memoria como estavam e avisa o script`() {
        val a = entra(compra("LOJA A")); val b = entra(compra("LOJA A"))
        val m = livro.escolherCard(listOf(b.id, a.id), "Compras")!!
        livro.marcarEnviadas(livro.paraEnviar(50))
        livro.desfazer(m)
        assertEquals(listOf("", ""), listOf(a, b).map { it.agora().categoria })
        assertTrue(livro.lugares.isEmpty())
        assertEquals(setOf(a.id, b.id), livro.paraEnviar(50).map { it.id }.toSet())
    }

    @Test fun `desfazer uma correcao volta a memoria anterior`() {
        livro.escolher(entra(compra("LOJA A")).id, "Mercado")
        val m = livro.corrigir(entra(compra("LOJA A")).id, "Casa", "", Alcance.PROXIMOS)!!
        livro.desfazer(m)
        assertEquals("Mercado", entra(compra("LOJA A")).categoria)
    }

    @Test fun `devolver volta o gasto para os cards e manda ao script`() {
        val a = entra(compra("LOJA A"))
        livro.escolher(a.id, "Compras")
        livro.marcarEnviadas(livro.paraEnviar(50))
        assertNotNull(livro.devolver(a.id))
        assertEquals(listOf(a.id), livro.pendentes.map { it.id })
        assertEquals("", livro.paraEnviar(50).single().categoria)
        assertNull(livro.devolver(a.id))
    }

    // ---------- estorno ----------

    @Test fun `estorno segue a compra e nao pergunta`() {
        val a = entra(compra("LOJA A", "50,00"))
        val e = entra(estorno("LOJA A", "50,00"))
        assertEquals(listOf(a.id), livro.pendentes.map { it.id })
        livro.escolher(a.id, "Compras")
        assertEquals("Compras", e.agora().categoria)
        assertEquals(setOf(a.id, e.id), livro.paraEnviar(50).map { it.id }.toSet(), "o script nem sempre liga os dois")
        livro.devolver(a.id)
        assertEquals("", e.agora().categoria)
    }

    @Test fun `estorno de compra ja escolhida entra com a mesma categoria e e mandado, tambem em E meu e Ignorar`() {
        for (c in listOf("Compras", Categorias.E_MEU, Categorias.IGNORAR)) {
            val a = entra(compra("LOJA $c", "51,00"))
            livro.escolher(a.id, c)
            val e = entra(estorno("LOJA $c", "51,00"))
            assertEquals(a.id to c, e.segue to e.categoria)
            assertFalse(e.enviada)
        }
        assertTrue(livro.pendentes.isEmpty())
    }

    // ---------- achados da revisão independente de 22/12/2026 ----------

    @Test fun `gasto nunca vira Reembolso nem Salario, e dinheiro que entrou nunca vira Mercado`() {
        val a = entra(compra("LOJA A")); val r = entra(recebido("Amigo Exemplo"))
        assertNull(livro.escolher(a.id, Categorias.REEMBOLSO, "Mercado"))
        assertNull(livro.escolher(a.id, Categorias.SALARIO))
        assertNull(livro.escolher(r.id, "Mercado"))
        assertEquals(2, livro.pendentes.size)
    }

    @Test fun `desfazer nao apaga uma correcao feita depois, nem a memoria dela`() {
        val a = entra(compra("LOJA A")); val b = entra(compra("LOJA A"))
        val m = livro.escolher(a.id, "Mercado")!!
        livro.corrigir(a.id, "Casa", "", Alcance.PROXIMOS)
        assertFalse(livro.desfazer(m))
        assertEquals(listOf("Casa", "Casa"), listOf(a, b).map { it.agora().categoria })
        assertEquals("Casa", livro.lugares.single().categoria)
    }

    @Test fun `desfazer varias vezes seguidas volta passo a passo`() {
        val a = entra(pix("P"))
        val passos = listOf("Lazer", "Casa", "Mercado").map { livro.escolher(a.id, it)!! }
        assertEquals(listOf("Casa", "Lazer", ""), passos.reversed().map { livro.desfazer(it); a.agora().categoria })
    }

    @Test fun `desfazer a devolucao de uma compra avisa o script do estorno tambem`() {
        val a = entra(compra("LOJA A", "50,00")); val e = entra(estorno("LOJA A", "50,00"))
        livro.escolher(a.id, "Compras")
        val m = livro.devolver(a.id)!!
        livro.marcarEnviadas(livro.paraEnviar(50))
        assertTrue(livro.desfazer(m))
        assertEquals(setOf(a.id to "Compras", e.id to "Compras"), livro.paraEnviar(50).map { it.id to it.categoria }.toSet())
    }

    @Test fun `a vez sempre cresce, mesmo com o relogio voltando ou o app reinstalado`() {
        livro.relogio = { 1000 }
        val a = entra(pix("P"))
        livro.escolher(a.id, "Lazer"); val v1 = a.agora().vez
        livro.relogio = { 5 }
        livro.escolher(a.id, "Casa"); val v2 = a.agora().vez
        assertTrue(v2 > v1)
        val lido = LivroCategorias.deTexto(livro.paraTexto()).apply { relogio = { 5 } }
        lido.escolher(a.id, "Lazer")
        assertTrue(lido.gasto(a.id)!!.vez > v2)
    }

    @Test fun `quando o aviso nao diz, vale o que o Isaac disse`() {
        val a = entra(aviso("Movimentação", "Movimentação de R$ 70,00 na sua conta."))
        livro.escolher(a.id, Categorias.E_MEU, disse = ResumoAviso.Sinal.ENTRADA)
        assertTrue("\"sinal\":\"entrada\"" in ContratoEscolhas.montarPedido("c", livro.paraEnviar(50)))
        livro.devolver(a.id)
        assertEquals(ResumoAviso.Sinal.NENHUM, a.agora().sinalCerto)
        val p = entra(pix("P"))
        livro.escolher(p.id, "Lazer", disse = ResumoAviso.Sinal.ENTRADA)
        assertEquals(ResumoAviso.Sinal.SAIDA, p.agora().sinalCerto, "o aviso dizia que saiu")
    }

    @Test fun `um numero absurdo num aviso nao impede os outros`() {
        val novos = livro.acompanhar(listOf(aviso("Aviso", "Valor de R$ " + "9".repeat(25)), compra("LOJA A")), agora + dia)
        assertEquals(1, novos.size)
        assertNull(ResumoAviso.de("Aviso", "Valor de R$ " + "9".repeat(25)))
    }

    @Test fun `parcelada conta uma parcela nos totais, e o reembolso desconta`() {
        val a = entra(aviso("Compra aprovada", "Compra parcelada em 3x de R$ 100,00 no cartão final #a1b2, em LOJA A."))
        val b = entra(aviso("Compra aprovada", "Compra de R$ 300,00 em 3x no cartão final #a1b2, em LOJA B."))
        livro.escolher(a.id, "Casa"); livro.escolher(b.id, "Casa")
        livro.escolher(entra(recebido("Amigo Exemplo", "30,00")).id, Categorias.REEMBOLSO, "Casa")
        assertEquals(mapOf("Casa" to 17000L), livro.totais(agora - dia))
    }

    @Test fun `dois envios ao mesmo tempo nunca se cruzam`() {
        val a = entra(pix("P")); livro.escolher(a.id, "Mercado")
        val guarda = LivroNaMemoria(livro)
        val chegaram = java.util.Collections.synchronizedList(ArrayList<String>())
        val noAr = java.util.concurrent.atomic.AtomicInteger(); var cruzou = false
        val primeiro = java.util.concurrent.CountDownLatch(1)
        val t = Transporte { c ->
            if (noAr.incrementAndGet() > 1) cruzou = true
            primeiro.countDown()
            Thread.sleep(80)
            val p = Json.ler(c) as Map<*, *>
            chegaram.add(((p["escolhas"] as List<*>).single() as Map<*, *>)["categoria"] as String)
            noAr.decrementAndGet()
            ok(p)
        }
        val um = Thread { EntregadorEscolhas(t).enviar(guarda, "c") }.apply { start() }
        primeiro.await()
        guarda.mudar { it.escolher(a.id, "Lazer") }
        val dois = Thread { EntregadorEscolhas(t).enviar(guarda, "c") }.apply { start() }
        um.join(); dois.join()
        assertFalse(cruzou)
        assertEquals(listOf("Mercado", "Lazer"), chegaram)
        assertTrue(livro.paraEnviar(1).isEmpty())
    }

    @Test fun `estorno sem compra vira card, e descontar de uma categoria de gasto e a opcao`() {
        val e = entra(estorno("LOJA A", "77,00"))
        assertEquals(listOf(e.id), livro.pendentes.map { it.id })
        assertFalse(e.pedeEntrada)
        assertTrue(livro.palpites(e).all { it in Categorias.SAIDA })
    }

    @Test fun `estorno de parcelada compara o total da compra`() {
        val a = entra(aviso("Compra aprovada", "Compra parcelada em 3x de R$ 100,00 no cartão final #a1b2, em LOJA A."))
        assertEquals(a.id, entra(estorno("LOJA A", "300,00")).segue)
    }

    // ---------- que avisos entram ----------

    @Test fun `aviso repetido, sem valor ou de antes do inicio nao entra`() {
        val a = compra("LOJA A")
        assertEquals(1, livro.acompanhar(listOf(a), agora).size)
        assertEquals(0, livro.acompanhar(listOf(a), agora).size)
        assertEquals(0, livro.acompanhar(listOf(aviso("Novidade", "Veja o app.")), agora).size)
        val outro = LivroCategorias().apply { comecarEm(agora) }
        assertEquals(0, outro.acompanhar(listOf(compra("LOJA B", ms = agora - 1)), agora).size)
        outro.comecarEm(agora + dia)                 // o início só anda para trás
        assertEquals(agora, outro.inicioMs)
    }

    @Test fun `depois de 60 dias o gasto sai, mas nunca uma escolha que o script nao tem`() {
        val a = entra(compra("LOJA A", ms = agora)); val b = entra(compra("LOJA B", ms = agora + 1))
        livro.escolher(b.id, "Casa")
        livro.limpar(agora + 60 * dia)
        assertNotNull(livro.gasto(a.id))
        livro.limpar(agora + 61 * dia)
        assertNull(livro.gasto(a.id))
        assertNotNull(livro.gasto(b.id))
        livro.marcarEnviadas(livro.paraEnviar(50))
        livro.limpar(agora + 61 * dia)
        assertNull(livro.gasto(b.id))
        assertEquals("Casa", livro.lugares.single().categoria, "a memória do lugar fica")
        assertEquals(0, livro.acompanhar(listOf(compra("LOJA A", ms = agora)), agora + 61 * dia).size, "aviso velho não volta")
    }

    // ---------- texto do card e palpites ----------

    @Test fun `o nome do lugar vem primeiro, e o tipo so quando o nome nao diz`() {
        assertEquals("Loja A", entra(compra("LOJA A")).resumo)
        assertEquals("Marina Exemplo · Pix enviado", entra(pix("Marina Exemplo")).resumo)
        assertEquals("Marina Exemplo · Pix recebido", entra(recebido("Marina Exemplo")).resumo)
        assertEquals("Loja A · em 3x", entra(aviso("Compra aprovada", "Compra parcelada em 3x de R$ 10,00 no cartão final #a1b2, em LOJA A.")).resumo)
        assertEquals("Débito automático", entra(aviso("Débito automático", "Pagamento de R$ 5,00.")).resumo)
    }

    @Test fun `palpites sao dois, os mais usados primeiro, e de entrada quando entrou dinheiro`() {
        val novo = entra(compra("LOJA NOVA"))
        assertEquals(listOf("Mercado", "Restaurante"), livro.palpites(novo))
        repeat(2) { livro.escolher(entra(pix("P$it")).id, "Transporte") }
        livro.escolher(entra(pix("Q")).id, "Lazer")
        assertEquals(listOf("Transporte", "Lazer"), livro.palpites(novo))
        assertEquals(listOf(Categorias.OUTRAS_ENTRADAS, Categorias.SALARIO), livro.palpites(entra(recebido("EMPRESA EXEMPLO"))))
    }

    // ---------- lembrete da noite, totais e valor digitado ----------

    @Test fun `um lembrete por noite, so depois das 20h30 e so se sobrou`() {
        fun as_(h: String, d: Int = 9) = Horas.paraMs("2026-12-%02dT$h:00-03:00".format(d))
        assertEquals(0, livro.lembrar(as_("21:00")), "nada sobrou")
        entra(compra("LOJA A")); entra(compra("LOJA B"))
        assertEquals(0, livro.lembrar(as_("20:29")))
        assertEquals(2, livro.lembrar(as_("20:30")))
        assertEquals(0, livro.lembrar(as_("20:45")))
        assertEquals(2, livro.lembrar(as_("20:30", 10)))
    }

    @Test fun `os totais somam por categoria e descontam o estorno`() {
        livro.escolher(entra(compra("LOJA A", "50,00")).id, "Compras")
        entra(compra("LOJA A", "20,00")); entra(estorno("LOJA A", "50,00"))
        livro.escolher(entra(pix("Marina Exemplo")).id, Categorias.E_MEU)
        assertEquals(mapOf("Compras" to 2000L), livro.totais(agora - dia))
        assertEquals(emptyMap(), livro.totais(agora + dia))
    }

    @Test fun `os gastos de uma categoria trazem o reembolso que desconta dela`() {
        val a = entra(compra("LOJA A", "50,00")); val b = entra(recebido("Amigo Exemplo", "20,00")); val c = entra(compra("LOJA B", "9,00"))
        livro.escolher(a.id, "Casa"); livro.escolher(b.id, Categorias.REEMBOLSO, "Casa"); livro.escolher(c.id, "Lazer")
        assertEquals(setOf(a.id, b.id), livro.daCategoria("Casa", agora - dia).map { it.id }.toSet())
        assertEquals(listOf(b.id), livro.daCategoria(Categorias.REEMBOLSO, agora - dia).map { it.id })
        assertEquals(emptyList(), livro.daCategoria("Casa", agora + dia))
    }

    @Test fun `sabe se ha escolha que os numeros do script podem ainda nao ter`() {
        val a = entra(compra("LOJA A"))
        val minuto = 60_000L
        assertEquals(false, livro.escolhaACaminho(agora), "gasto sem escolha não conta")
        livro.relogio = { agora }
        livro.escolher(a.id, "Casa")
        assertEquals(true, livro.escolhaACaminho(agora + 600 * minuto), "ainda não foi mandada")
        livro.marcarEnviadas(livro.paraEnviar(9))
        assertEquals(true, livro.escolhaACaminho(agora + 9 * minuto))
        assertEquals(false, livro.escolhaACaminho(agora + 11 * minuto))
    }

    @Test fun `valor digitado`() {
        assertEquals(listOf<Long?>(290050, 290050, 290000, 5), listOf("2.900,50", "2900,5", "R$ 2900", "0,05").map { Dinheiro.ler(it) })
        assertEquals(listOf<Long?>(null, null, null, null, null), listOf("29.00", "0", "", "1,234", "9".repeat(30)).map { Dinheiro.ler(it) })
    }

    @Test fun `nome do dia`() {
        val hoje = Horas.paraMs("2026-12-22T08:00:00-03:00")
        assertEquals("hoje, 00:05", Horas.quando(Horas.paraMs("2026-12-22T00:05:00-03:00"), hoje))
        assertEquals("ontem, 23:59", Horas.quando(Horas.paraMs("2026-12-21T23:59:00-03:00"), hoje))
        assertEquals("sáb 19/12", Horas.nomeDoDia(Horas.paraMs("2026-12-19T10:00:00-03:00"), hoje))
        assertEquals(Horas.paraMs("2026-12-22T00:00:00-03:00"), Horas.inicioDoDia(hoje))
    }

    // ---------- salário à mão ----------

    @Test fun `salario lancado no app vai com o valor e nao vira card`() {
        val id = "a".repeat(64)
        assertTrue(livro.lancarSalario(id, 290000, agora))
        assertFalse(livro.lancarSalario(id, 290000, agora))
        assertFalse(livro.lancarSalario("b".repeat(64), 0, agora))
        assertTrue(livro.pendentes.isEmpty())
        assertTrue(livro.gasto(id)!!.entrou)
        assertNull(livro.devolver(id), "sem aviso não há card para voltar: a saída é Ignorar")
    }

    // ---------- arquivo ----------

    @Test fun `o caderno volta igual do arquivo, e uma linha estragada nao leva as outras`() {
        val a = entra(compra("LOJA\tCOM \"aspas\"")); livro.escolher(a.id, "Saúde")
        entra(pix("Marina Exemplo")); livro.lancarSalario("a".repeat(64), 100, agora)
        livro.lembrar(Horas.paraMs("2026-12-22T21:00:00-03:00")); livro.anotarErro("Formato inválido!")
        val texto = livro.paraTexto()
        assertEquals(texto, LivroCategorias.deTexto(texto).paraTexto())
        val estragado = "gasto\tlixo\n" + texto + "lugar\t%%%\nqualquer"
        assertEquals(texto, LivroCategorias.deTexto(estragado).paraTexto())
        assertEquals("", LivroCategorias.deTexto("").pendentes.joinToString())
    }

    @Test fun `o arquivo so e regravado quando algo muda`() {
        val pasta = File.createTempFile("livro", "").let { it.delete(); it.mkdirs(); it }
        val arq = File(pasta, "categorias.txt")
        ArquivoLivro(arq).mudar { it.comecarEm(5) }
        val antes = arq.lastModified(); arq.setLastModified(antes - 10_000)
        ArquivoLivro(arq).mudar { it.comecarEm(9) }
        assertEquals(antes - 10_000, arq.lastModified())
        assertEquals(5, ArquivoLivro(arq).ler().inicioMs)
        pasta.deleteRecursively()
    }

    // ---------- envio ----------

    private fun ok(p: Map<*, *>) = (p["escolhas"] as List<*>).joinToString(",", "{\"ok\":true,\"formato_escolhas\":1,\"recebidas\":[", "]}") {
        "\"" + (it as Map<*, *>)["id"] + "\""
    }

    @Test fun `o pedido e igual ao exemplo comum aos dois lados`() {
        val g = listOf(
            Gasto(Apoio2.ID1, agora, Especie.COMPRA, ResumoAviso.Sinal.SAIDA, 1000, "LOJA", categoria = "Mercado", vez = 1),
            Gasto(Apoio2.ID2, agora, Especie.PIX_RECEBIDO, ResumoAviso.Sinal.ENTRADA, 1000, "Fulano", categoria = "Reembolso", reembolsoDe = "Restaurante", vez = 2),
            Gasto("1".repeat(64), Horas.paraMs("2026-12-07T12:00:00-03:00"), Especie.OUTRO, ResumoAviso.Sinal.NENHUM, 290000,
                LivroCategorias.SALARIO_NO_APP, categoria = "Salário", manual = true, vez = 3),
            Gasto("2".repeat(64), Horas.paraMs("2026-12-05T12:00:00-03:00"), Especie.COMPRA, ResumoAviso.Sinal.SAIDA, 1000, "LOJA", vez = 4,
                importadoMs = agora),
        )
        val pedido = ContratoEscolhas.montarPedido(Apoio.CHAVE, g)
        assertEquals(File("../exemplos/escolhas-app.json").readText().trim(), pedido)
        assertFalse("LOJA" in pedido || "Fulano" in pedido, "a loja e a pessoa não saem do celular")
    }

    @Test fun `manda em lotes de 50 e marca so o que o script recebeu`() {
        repeat(60) { livro.escolher(entra(pix("P$it")).id, "Lazer") }
        val guarda = LivroNaMemoria(livro)
        val tamanhos = ArrayList<Int>()
        val t = Transporte { c -> (Json.ler(c) as Map<*, *>).let { p -> tamanhos.add((p["escolhas"] as List<*>).size); ok(p) } }
        assertEquals(EntregadorEscolhas.Resultado.TUDO_ENTREGUE, EntregadorEscolhas(t).enviar(guarda, "c"))
        assertEquals(listOf(50, 10), tamanhos)
        assertTrue(livro.paraEnviar(50).isEmpty())
    }

    @Test fun `escolha trocada durante o envio continua esperando`() {
        val a = entra(pix("P")); livro.escolher(a.id, "Lazer")
        val guarda = LivroNaMemoria(livro)
        var vezes = 0
        val t = Transporte { c -> if (vezes++ == 0) livro.escolher(a.id, "Casa"); ok(Json.ler(c) as Map<*, *>) }
        assertEquals(EntregadorEscolhas.Resultado.TUDO_ENTREGUE, EntregadorEscolhas(t).enviar(guarda, "c"))
        assertEquals(2, vezes)
    }

    @Test fun `script antigo, rede e resposta estranha guardam a escolha e dizem o motivo`() {
        livro.escolher(entra(pix("P")).id, "Lazer")
        val guarda = LivroNaMemoria(livro)
        fun com(resposta: () -> String) = EntregadorEscolhas(Transporte { resposta() }).enviar(guarda, "c")
        assertEquals(EntregadorEscolhas.Resultado.RECUSADO, com { """{"ok":false,"erro":"formato_invalido"}""" })
        assertEquals("formato_invalido", livro.erro)
        assertEquals(EntregadorEscolhas.Resultado.TENTAR_DEPOIS, com { """{"ok":false,"erro":"ocupado"}""" })
        assertEquals(EntregadorEscolhas.Resultado.TENTAR_DEPOIS, com { throw IOException("x") })
        assertEquals(EntregadorEscolhas.Resultado.TENTAR_DEPOIS, com { "<html>" })
        assertEquals(EntregadorEscolhas.Resultado.TENTAR_DEPOIS, com { """{"ok":true,"recebidas":[]}""" })
        assertEquals(1, livro.paraEnviar(50).size)
    }
}

private object Apoio2 {
    const val ID1 = "d342556c73528e30fc122746cbae45c2c95727b9717e76e7e674e613d61ed64f"
    const val ID2 = "8d6dcaeae0d16b1e57001d5e587d266ced0948e68d2730d6614cd7ef3f3c2e93"
}
