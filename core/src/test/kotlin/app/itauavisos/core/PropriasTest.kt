package app.itauavisos.core

import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** As categorias que ele cria dentro de Outros. O código vai ao script; o nome fica no celular. Tudo inventado. */
class PropriasTest {
    private var livro = LivroCategorias()
    private val agora = Horas.paraMs("2027-03-01T08:00:00-03:00")
    private var n = 0

    /** Grava e lê de novo, como o celular faz a cada mudança. */
    private fun reabrir() { livro = LivroCategorias.deTexto(livro.paraTexto()) }
    private fun cria(nome: String): String = assertNotNull(livro.criarPropria(nome, agora + n++), "não criou $nome")
    /** Uma que saiu: a linha do caderno já sabe guardar para onde foi. */
    private fun comAposentada(codigo: String, nome: String, destino: String = "Outros") {
        livro = LivroCategorias.deTexto(livro.paraTexto() + "propria\t$codigo\t${b64(nome)}\t$agora\t$destino\n")
    }
    private fun b64(s: String) = Base64.getEncoder().encodeToString(s.toByteArray())
    private fun compra(loja: String): String = Apoio.id(++n).also {
        livro.comecarEm(agora - 1000)
        livro.acompanhar(listOf(Aviso(it, "com.itau", agora, agora, "Compra aprovada", "Compra de R$ 50,00 aprovada no cartão final #a1b2, em $loja.")), agora)
    }

    // ---------- o código ----------

    @Test fun `o codigo e cat e seis sorteados, sem zero nem um`() {
        val sorteados = List(500) { Proprias.sortear() }
        assertTrue(sorteados.all { Regex("cat-[a-z2-9]{6}").matches(it) }, sorteados.first())
        assertTrue(sorteados.toSet().size > 490)
        assertTrue(sorteados.all { Proprias.ehCodigo(it) })
        listOf("", "Outros", "cat-", "cat-abc23", "cat-abc2345", "cat-abc230", "cat-abc231", "cat-ABC234", "CAT-abc234", " cat-abc234", "cat-abc234\n")
            .forEach { assertFalse(Proprias.ehCodigo(it), it) }
        assertTrue(Proprias.ehCodigo("cat-abc234"))
    }

    @Test fun `codigo sorteado que ja existe, mesmo aposentado, e sorteado de novo`() {
        comAposentada("cat-velha2", "Feira")
        val fila = ArrayDeque(listOf("cat-aaaaaa", "cat-aaaaaa", "cat-velha2", "cat-bbbbbb"))
        livro.sorteio = { fila.removeFirst() }
        assertEquals("cat-aaaaaa", cria("Pets"))
        assertEquals("cat-bbbbbb", cria("Presentes"))
        assertTrue(fila.isEmpty())
        assertEquals("Feira", livro.nomeDa("cat-velha2"))
    }

    // ---------- criar e usar os nomes ----------

    @Test fun `sem nenhuma criada, as saidas sao as nove do app`() {
        assertEquals(Categorias.SAIDA, livro.saidas)
        assertEquals(emptyList(), livro.proprias)
        assertFalse("propria" in livro.paraTexto())
    }

    @Test fun `as criadas entram depois das nove, na ordem de criacao, e voltam do arquivo`() {
        val pets = cria("Pets")
        val presentes = cria("  Presentes \t da   família ")
        assertNotEquals(pets, presentes)
        val esperadas = listOf(Propria(pets, "Pets", agora), Propria(presentes, "Presentes da família", agora + 1))
        repeat(2) {
            assertEquals(esperadas, livro.proprias)
            assertEquals(Categorias.SAIDA + pets + presentes, livro.saidas)
            assertEquals("Presentes da família", livro.nomeDa(presentes))
            reabrir()
        }
        assertEquals(livro.paraTexto(), LivroCategorias.deTexto(livro.paraTexto()).paraTexto())
    }

    @Test fun `o nome para mostrar vale para as do app, as suas, as aposentadas e as sem nome`() {
        val pets = cria("Pets")
        comAposentada("cat-velha2", "Feira", pets)
        assertEquals("Pets", livro.nomeDa(pets))
        assertEquals("Mercado", livro.nomeDa("Mercado"))
        assertEquals("É meu", livro.nomeDa(Categorias.E_MEU))
        assertEquals("Ignorar", livro.nomeDa(Categorias.IGNORAR))
        assertEquals("Feira", livro.nomeDa("cat-velha2"))
        assertEquals("Sua categoria", livro.nomeDa("cat-outra2"))
        assertEquals("", livro.nomeDa(""))
        assertEquals(listOf(pets), livro.proprias.map { it.codigo }, "a aposentada não volta aos botões")
        reabrir()
        assertEquals("Feira", livro.nomeDa("cat-velha2"))
        assertTrue("\t$pets\n" in livro.paraTexto(), "o destino da aposentada continua no caderno")
    }

    @Test fun `o caderno de antes abre sem nenhuma, e uma linha estragada nao leva as outras`() {
        val pets = cria("Pets")
        val texto = livro.paraTexto()
        val estragado = "propria\n" + texto + "propria\tMercado\t${b64("Feira")}\t5\t\npropria\tcat-abc234\t%%%\t5\t\npropria\tcat-abc235\t${b64("Feira")}\tlixo\t\n"
        assertEquals(texto, LivroCategorias.deTexto(estragado).paraTexto())
        assertEquals(listOf(pets), LivroCategorias.deTexto(estragado).proprias.map { it.codigo })
        assertEquals(emptyList(), LivroCategorias.deTexto(texto.lines().filter { !it.startsWith("propria") }.joinToString("\n")).proprias)
    }

    // ---------- que nome serve ----------

    @Test fun `nome vazio nao serve`() {
        listOf("", "   ", "\t\n", "\u00a0").forEach {
            assertEquals(ProblemaDoNome.VAZIO, livro.problemaDoNome(it))
            assertNull(livro.criarPropria(it, agora))
        }
        assertNull(livro.problemaDoNome("Pets"))
    }

    @Test fun `o mesmo nome com acento, maiuscula ou espaco diferente e recusado`() {
        cria("Família")
        cria("Casa da praia")
        listOf("Família", "familia", "FAMÍLIA", " Familia  ", "casa  da   praia").forEach {
            assertEquals(ProblemaDoNome.JA_EXISTE, livro.problemaDoNome(it), it)
            assertNull(livro.criarPropria(it, agora), it)
        }
        listOf("mercado", "Saude", "OUTROS").forEach { assertEquals(ProblemaDoNome.JA_EXISTE, livro.problemaDoNome(it), it) }
        assertEquals(2, livro.proprias.size)
    }

    @Test fun `os nomes que o app usa para outra coisa sao recusados`() {
        listOf("Salário", "salario", "Outras entradas", "REEMBOLSO", "É meu", "e meu", "É meu (passagem)", "Fatura", "divisao", "Ignorar", "Ignorar (não é movimento)",
            "Outras  categorias", "sem categoria", "Sem categoria ainda", "Sua categoria").forEach {
            assertEquals(ProblemaDoNome.RESERVADO, livro.problemaDoNome(it), it)
            assertNull(livro.criarPropria(it, agora), it)
        }
        assertEquals(emptyList(), livro.proprias)
    }

    @Test fun `o nome fica com 24 letras no maximo`() {
        val c = cria("Presentes de aniversário da família")
        assertEquals("Presentes de aniversário", livro.nomeDa(c))
        assertEquals(24, livro.nomeDa(c).length)
        assertEquals(ProblemaDoNome.JA_EXISTE, livro.problemaDoNome("Presentes de aniversário dos amigos"), "cortado, seria o mesmo nome")
        // Um desenho conta duas posições e não pode ser cortado no meio.
        assertEquals("Coisas para o cachorro🐶", livro.nomeDa(cria("Coisas para o cachorro🐶🐶")))
        assertEquals("Coisas para os cachorro", livro.nomeDa(cria("Coisas para os cachorro🐶")))
    }

    @Test fun `a vigesima primeira e recusada, e mudar um nome continua podendo`() {
        val codigos = (1..20).map { cria("Exemplo $it") }
        assertEquals(20, codigos.toSet().size)
        assertEquals(ProblemaDoNome.CHEIO, livro.problemaDoNome("Mais uma"))
        assertNull(livro.criarPropria("Mais uma", agora))
        assertNull(livro.problemaDoNome("Mais uma", codigos[3]))
        assertEquals(ProblemaDoNome.CHEIO, livro.problemaDoNome("Mais uma", "cat-abc234"))
        assertFalse(livro.darNomeA("cat-abc234", "Mais uma"), "dar nome a um código que veio do script também ocupa um lugar")
        assertEquals(20, livro.proprias.size)
    }

    @Test fun `a aposentada nao ocupa lugar nem segura o nome`() {
        repeat(19) { cria("Exemplo $it") }
        comAposentada("cat-velha2", "Feira")
        assertNull(livro.problemaDoNome("Feira"))
        val nova = cria("Feira")
        assertNotEquals("cat-velha2", nova)
        assertEquals("cat-velha2" to "Outros", livro.paraTexto().lines().single { "cat-velha2" in it }.split("\t").let { it[1] to it[4] })
    }

    // ---------- mudar o nome ----------

    @Test fun `mudar o nome nao muda o codigo nem o lugar, e nao manda nada ao script`() {
        val pets = cria("Pets"); val presentes = cria("Presentes")
        val id = compra("LOJA EXEMPLO")
        livro.escolher(id, "Outros")
        livro.marcarEnviadas(livro.paraEnviar(50))
        val antes = livro.gasto(id)
        assertTrue(livro.darNomeA(pets, " Gatos  e cães "))
        assertEquals(listOf(Propria(pets, "Gatos e cães", agora), Propria(presentes, "Presentes", agora + 1)), livro.proprias)
        assertEquals(emptyList(), livro.paraEnviar(50))
        assertEquals(antes, livro.gasto(id))
        reabrir()
        assertEquals("Gatos e cães", livro.nomeDa(pets))
        assertNull(livro.problemaDoNome("Pets"), "o nome antigo fica livre")
    }

    @Test fun `mudar so a maiuscula ou o acento do proprio nome vale, e o nome de outra nao`() {
        val c = cria("familia"); cria("Pets")
        assertNull(livro.problemaDoNome("Família", c))
        assertTrue(livro.darNomeA(c, "Família"))
        assertEquals("Família", livro.nomeDa(c))
        listOf("pets", "Lazer", "Salário", "  ").forEach { assertFalse(livro.darNomeA(c, it), it) }
        assertEquals("Família", livro.nomeDa(c))
    }

    @Test fun `da nome a um codigo que veio so do script, e a nenhuma outra coisa`() {
        assertTrue(livro.darNomeA("cat-abc234", "Pets"))
        assertEquals(listOf(Propria("cat-abc234", "Pets", 0)), livro.proprias)
        assertFalse(livro.darNomeA("Mercado", "Feira"))
        assertFalse(livro.darNomeA("cat-ABC", "Feira"))
        comAposentada("cat-velha2", "Feira")
        assertFalse(livro.darNomeA("cat-velha2", "Feirinha"), "a aposentada não volta por aqui")
        assertEquals("Feira", livro.nomeDa("cat-velha2"))
        reabrir()
        assertEquals("Pets", livro.nomeDa("cat-abc234"))
    }

    // ---------- nome parecido ----------

    @Test fun `singular e plural avisam, e nao proibem`() {
        val c = cria("Presentes"); cria("Viagem de férias"); cria("Pet shop")
        assertEquals("Presentes", livro.nomeParecido("presente"))
        assertEquals("Viagem de férias", livro.nomeParecido("Viagens de feria"))
        assertEquals("Pet shop", livro.nomeParecido("Pet-shops"))
        assertEquals("Restaurante", livro.nomeParecido("Restaurantes"))
        assertEquals("Reembolso", livro.nomeParecido("Reembolsos"))
        assertNull(livro.problemaDoNome("Presente"))
        assertNull(livro.nomeParecido("Presente", c), "o próprio nome não conta")
        listOf("Farmácia", "Presépio", "", "🐶", "Casamento").forEach { assertNull(livro.nomeParecido(it), it) }
        comAposentada("cat-velha2", "Feira")
        assertNull(livro.nomeParecido("Feiras"), "a aposentada não aparece mais em lugar nenhum")
    }

    // ---------- apagar ----------

    @Test fun `Apagar tudo nao tira as categorias`() {
        val pets = cria("Pets")
        compra("LOJA EXEMPLO")
        assertNotNull(livro.apagar(tudo = true, lugares = true, agoraMs = agora))
        assertEquals(listOf(pets), livro.proprias.map { it.codigo })
        reabrir()
        assertEquals("Pets", livro.nomeDa(pets))
        assertEquals(1, livro.desfazerApagar(agora))
        assertEquals("Pets", livro.nomeDa(pets))
    }

    // ---------- usar as suas (C2) ----------

    private fun chega(titulo: String, texto: String, q: String): String = Apoio.id(++n).also {
        val ms = Horas.paraMs("$q:00-03:00")
        livro.comecarEm(Horas.paraMs("2027-01-01T00:00:00-03:00"))
        livro.acompanhar(listOf(Aviso(it, "com.itau", ms, ms, titulo, texto)), ms)
    }
    private fun comprou(loja: String, valor: String, q: String) = chega("Compra aprovada", "Compra de R$ $valor aprovada no cartão final #a1b2, em $loja.", q)
    private fun estornou(loja: String, valor: String, q: String) = chega("Compra estornada", "Estorno de R$ $valor no cartão final #a1b2, em $loja.", q)
    private fun pix(nome: String, valor: String, q: String) = chega("Feito. Pix enviado", "Você enviou R$ $valor para $nome.", q)
    private fun recebe(nome: String, valor: String, q: String) = chega("Pix recebido", "Você recebeu um Pix de R$ $valor de $nome.", q)
    private fun categoria(id: String) = livro.gasto(id)!!.categoria
    private fun lembra(id: String): Lugar? = livro.lugares.singleOrNull { it.chave == LivroCategorias.chaveDe(livro.gasto(id)!!) }
    /** Tudo o que ele vê: cada gasto, sem o que só serve ao envio, e a memória dos lugares. */
    private fun conteudo() = livro.todos.map { it.copy(vez = 0, enviada = true) }.toSet() to livro.lugares
    private fun soma(m: Map<String, Long>) = m.values.sum()

    @Test fun `compra ensina a sua categoria, e a proxima do lugar entra sozinha`() {
        val pets = cria("Pets")
        val a = comprou("LOJA EXEMPLO", "50,00", "2027-03-02T09:00")
        assertNotNull(livro.escolher(a, pets))
        assertEquals(Lugar("compra:loja exemplo", "LOJA EXEMPLO", pets, false), lembra(a))
        reabrir()
        val b = comprou("LOJA EXEMPLO", "30,00", "2027-03-03T09:00")
        assertEquals(pets to Origem.APP, livro.gasto(b)!!.let { it.categoria to it.origem })
        assertEquals(mapOf(pets to 8000L), livro.totais(agora))
        assertEquals(listOf(b, a), livro.daCategoria(pets, agora).map { it.id })
        // O card de vários e a correção seguem o mesmo caminho.
        val dois = listOf(comprou("OUTRA LOJA EXEMPLO", "10,00", "2027-03-04T09:00"), comprou("OUTRA LOJA EXEMPLO", "20,00", "2027-03-04T10:00"))
        assertNotNull(livro.escolherCard(dois, pets))
        assertEquals(pets, lembra(dois[0])!!.categoria)
        assertNotNull(livro.corrigir(a, "Lazer", "", Alcance.PROXIMOS))
        assertNotNull(livro.corrigir(a, pets, "", Alcance.PROXIMOS))
        assertEquals(listOf(pets, pets, pets), listOf(categoria(a), categoria(b), lembra(a)!!.categoria))
    }

    @Test fun `codigo que nao e de uma ativa nao serve de categoria`() {
        val pets = cria("Pets")
        val a = comprou("LOJA EXEMPLO", "50,00", "2027-03-02T09:00")
        listOf("cat-outra2", "Pets").forEach { assertNull(livro.escolher(a, it), it) }
        assertEquals("", categoria(a))
        assertNotNull(livro.escolher(a, pets))
        assertNull(livro.escolher(recebe("Beltrana Exemplo", "50,00", "2027-03-02T10:00"), pets), "dinheiro que entrou não é gasto")
    }

    @Test fun `pix na sua categoria pergunta sempre, e o palpite vem`() {
        val presentes = cria("Presentes")
        val velho = pix("Beltrana Exemplo", "10,00", "2027-03-01T09:00")
        assertNotNull(livro.escolher(velho, "Lazer"))
        assertNotNull(livro.corrigir(velho, "Lazer", "", Alcance.PROXIMOS))
        val antes = conteudo()
        val b = pix("Beltrana Exemplo", "20,00", "2027-03-02T09:00")
        assertEquals("Lazer", categoria(b), "a memória de antes ainda valia")
        val m = assertNotNull(livro.corrigir(b, presentes, "", Alcance.PROXIMOS))
        assertFalse(livro.podeLembrar(livro.gasto(b)!!, presentes))
        assertTrue(livro.podeLembrar(livro.gasto(b)!!, "Lazer"))
        assertEquals("Lazer", categoria(velho), "pedir os próximos vale como só este")
        assertEquals(Lugar("pix_enviado:beltrana exemplo", "Beltrana Exemplo", "", true), lembra(b))
        reabrir()
        val c = pix("Beltrana Exemplo", "30,00", "2027-03-03T09:00")
        assertEquals("", categoria(c))
        assertEquals(presentes, livro.palpites(livro.gasto(c)!!).first())
        assertTrue(livro.desfazer(m))
        assertEquals(antes.second, livro.lugares, "desfazer devolve o que o app sabia do nome")
        // O Pix que ele pôs em grupo na sua categoria não vai junto com a correção de outro.
        val dois = listOf(pix("Fulano Exemplo", "1,00", "2027-03-04T09:00"), pix("Fulano Exemplo", "2,00", "2027-03-04T10:00"))
        assertNotNull(livro.escolherCard(dois, presentes))
        val outro = pix("Fulano Exemplo", "3,00", "2027-03-05T09:00")
        assertEquals("", categoria(outro))
        assertNotNull(livro.corrigir(outro, "Mercado", "", Alcance.PROXIMOS))
        assertEquals(listOf(presentes, presentes), dois.map { categoria(it) })
    }

    @Test fun `desfazer um pix na sua categoria nao faz o nome entrar sozinho se outro, feito depois, ficou`() {
        val presentes = cria("Presentes")
        val a = pix("Beltrana Exemplo", "10,00", "2027-03-01T09:00")
        assertNotNull(livro.corrigir(pix("Beltrana Exemplo", "5,00", "2027-03-01T09:10"), "Lazer", "", Alcance.PROXIMOS))
        livro.devolver(a)
        val m = assertNotNull(livro.escolherCard(listOf(a), presentes))
        assertNotNull(livro.escolher(pix("Beltrana Exemplo", "20,00", "2027-03-02T09:00"), presentes))
        assertTrue(livro.desfazer(m))
        assertEquals("", categoria(pix("Beltrana Exemplo", "30,00", "2027-03-03T09:00")))
    }

    @Test fun `fatura e reembolso valem na sua categoria, tambem nos totais`() {
        val pets = cria("Pets")
        val a = comprou("LOJA EXEMPLO", "50,00", "2027-03-02T09:00")
        livro.escolher(a, pets)
        val r = recebe("Beltrana Exemplo", "20,00", "2027-03-03T09:00")
        assertNotNull(livro.escolher(r, Categorias.REEMBOLSO, pets))
        assertNull(livro.guardarFatura(null, "Loja Exemplo", "2027-03-10", 10000, false, "cat-outra2", agora))
        val f = assertNotNull(livro.guardarFatura(null, "Loja Exemplo", "2027-03-10", 10000, false, pets, agora))
        reabrir()
        assertEquals(pets, livro.faturas().single().fatura.categoria)
        assertEquals(mapOf(pets to 13000L), livro.totais(agora))
        assertEquals(setOf(a, r, f), livro.daCategoria(pets, agora).map { it.id }.toSet())
        assertEquals(listOf(pets), livro.paraEnviar(50).filter { it.quem == LivroCategorias.FATURA_NO_SCRIPT }.map { it.categoria })
    }

    // ---------- o que vai ao script ----------

    @Test fun `o pedido leva o codigo e a lista que o script precisa conhecer, nunca o nome`() {
        val pets = cria("Pets"); val presentes = cria("Presentes")
        val a = comprou("LOJA EXEMPLO", "50,00", "2027-03-02T09:00")
        livro.escolher(a, pets)
        assertEquals(Categorias.SAIDA + pets + presentes, livro.categoriasParaOScript(livro.paraEnviar(50)))
        val corpos = ArrayList<Map<*, *>>()
        val t = Transporte { c ->
            val p = (Json.ler(c) as Map<*, *>).also { corpos.add(it) }
            """{"ok":true,"recebidas":[${(p["escolhas"] as List<*>).joinToString(",") { "\"" + (it as Map<*, *>)["id"] + "\"" }}]}"""
        }
        assertEquals(EntregadorEscolhas.Resultado.TUDO_ENTREGUE, EntregadorEscolhas(t).enviar(LivroNaMemoria(livro), "c"))
        val p = corpos.single()
        assertEquals(Categorias.SAIDA + pets + presentes, p["categorias"])
        assertEquals(pets, ((p["escolhas"] as List<*>).single() as Map<*, *>)["categoria"])
        assertFalse("Pets" in p.toString() || "Presentes" in p.toString(), "o nome fica no celular")
        assertTrue("\"categorias\":[" + Categorias.SAIDA.joinToString(",") { "\"$it\"" } + "]" in ContratoEscolhas.montarPedido("c", emptyList()), "sem dizer, vão as nove")
    }

    @Test fun `a que saiu continua na lista enquanto algo com ela nao foi mandado`() {
        val pets = cria("Pets"); val feira = cria("Feira")
        val a = comprou("LOJA EXEMPLO", "50,00", "2027-03-02T09:00")
        livro.escolher(a, pets)
        val r = recebe("Beltrana Exemplo", "20,00", "2027-03-03T09:00")
        livro.escolher(r, Categorias.REEMBOLSO, feira)
        comAposentada(pets, "Pets"); comAposentada(feira, "Feira")
        assertEquals(Categorias.SAIDA, livro.saidas)
        val lote = livro.paraEnviar(50)
        assertEquals(Categorias.SAIDA.toSet() + pets + feira, livro.categoriasParaOScript(lote).toSet())
        assertEquals(Categorias.SAIDA.toSet() + pets + feira, livro.categoriasParaOScript(lote.take(1)).toSet(), "também a que está em outro lote")
        livro.marcarEnviadas(lote)
        assertEquals(Categorias.SAIDA, livro.categoriasParaOScript(emptyList()))
        // A fatura só conta depois de virar linha do script.
        val nova = cria("Cartões")
        livro.guardarFatura(null, "Loja Exemplo", "2027-03-10", 10000, false, nova, agora)
        val daFatura = livro.paraEnviar(50)
        comAposentada(nova, "Cartões")
        assertEquals(Categorias.SAIDA + nova, livro.categoriasParaOScript(daFatura))
        assertEquals(Categorias.SAIDA + nova, livro.categoriasParaOScript(emptyList()))
    }

    @Test fun `passando de quarenta, ficam as nove, as do lote e as por mandar, antes das outras`() {
        val fila = ArrayDeque((1..40).map { "cat-aaaa" + "abcdefghijklmnopqrstuvwxyz23456789".let { l -> "${l[it / 34]}${l[it % 34]}" } })
        livro.sorteio = { fila.removeFirst() }
        val velhas = (1..15).map { cria("Velha $it") }
        val ids = velhas.mapIndexed { i, c -> comprou("LOJA EXEMPLO ${'a' + i}", "1,00", "2027-03-02T10:${10 + i}").also { livro.escolher(it, c) } }
        velhas.forEachIndexed { i, c -> comAposentada(c, "Velha $i") }
        val novas = (1..20).map { cria("Exemplo $it") }
        val lote = listOf(livro.gasto(ids[14])!!, livro.gasto(ids[13])!!)
        val vao = livro.categoriasParaOScript(lote)
        assertEquals(40, vao.size)
        assertEquals(40, vao.toSet().size)
        assertEquals(Categorias.SAIDA + velhas[14] + velhas[13], vao.take(11))
        assertEquals(velhas.toSet(), vao.subList(9, 24).toSet())
        assertEquals(novas.take(16), vao.drop(24))
        // O lote pode não estar mais por mandar no caderno, e mesmo assim precisa ir.
        livro.marcarEnviadas(livro.paraEnviar(50))
        assertEquals(Categorias.SAIDA + novas, livro.categoriasParaOScript(emptyList()))
        assertTrue(livro.categoriasParaOScript(lote).containsAll(listOf(velhas[13], velhas[14])))
    }

    // ---------- dar nome ao que foi para Outros ----------

    @Test fun `o estorno de uma compra que a lista ja esqueceu nao vai sozinho para a nova`() {
        val a = comprou("LOJA EXEMPLO", "50,00", "2027-03-01T09:00"); livro.escolher(a, "Outros")
        val e = estornou("LOJA EXEMPLO", "50,00", "2027-04-20T09:00")
        assertEquals("Outros", categoria(e))
        livro.marcarEnviadas(livro.paraEnviar(50)); livro.limpar(Horas.paraMs("2027-05-10T08:00:00-03:00")); reabrir()
        assertNull(livro.gasto(a)); assertNotNull(livro.gasto(e))
        assertEquals(emptyList(), livro.emOutros(emptyList()))
    }

    @Test fun `em Outros, os do mesmo nome vem primeiro, sem os que ele acabou de por`() {
        val longe = comprou("LOJA EXEMPLO", "10,00", "2027-03-01T09:00")
        livro.escolher(longe, "Outros")
        val fulano = pix("Fulano Exemplo", "20,00", "2027-03-03T09:00"); livro.escolher(fulano, "Outros")
        val velho = pix("Beltrana Exemplo", "30,00", "2027-03-02T09:00"); livro.escolher(velho, "Outros")
        val lazer = pix("Beltrana Exemplo", "40,00", "2027-03-02T10:00"); livro.escolher(lazer, "Lazer")
        val agoraMesmo = pix("Beltrana Exemplo", "50,00", "2027-03-04T09:00"); livro.escolher(agoraMesmo, "Outros")
        assertEquals(listOf(velho, fulano, longe), livro.emOutros(listOf(agoraMesmo)).map { it.id })
        assertEquals(listOf(agoraMesmo, fulano, velho, longe), livro.emOutros(emptyList()).map { it.id })
        // O estorno acompanha a compra dele: não dá para mandar um sem o outro.
        val estorno = estornou("LOJA EXEMPLO", "10,00", "2027-03-05T09:00")
        assertEquals("Outros", categoria(estorno))
        assertEquals(listOf(velho, fulano, longe), livro.emOutros(listOf(agoraMesmo)).map { it.id })
    }

    @Test fun `dar nome leva a compra e o lugar, e um Desfazer volta os dois passos`() {
        val pets = cria("Pets")
        val a = comprou("LOJA EXEMPLO", "50,00", "2027-03-02T09:00")
        val antes = conteudo()
        val m = assertNotNull(livro.escolher(a, "Outros"))
        assertEquals("Outros", lembra(a)!!.categoria)
        livro.marcarEnviadas(livro.paraEnviar(50))
        val d = assertNotNull(livro.darNome(m, listOf(a), pets))
        assertEquals(pets to Origem.VOCE, livro.gasto(a)!!.let { it.categoria to it.origem })
        assertEquals(pets, lembra(a)!!.categoria)
        assertEquals(a to pets, d.gastoQueFoi.let { it.id to it.categoria })
        assertEquals(0, d.juntos)
        assertEquals(listOf(a), livro.paraEnviar(50).map { it.id }, "o script fica sabendo")
        assertTrue(livro.desfazer(d))
        assertEquals(antes, conteudo())
        assertEquals(listOf(a), livro.pendentes.map { it.id })
    }

    @Test fun `dar nome com estorno e com card de varios, e Desfazer`() {
        val pets = cria("Pets")
        val a = comprou("LOJA EXEMPLO", "50,00", "2027-03-02T09:00")
        val e = estornou("LOJA EXEMPLO", "50,00", "2027-03-03T09:00")
        val b = comprou("LOJA EXEMPLO", "70,00", "2027-03-04T09:00")
        val antes = conteudo()
        val m = assertNotNull(livro.escolherCard(listOf(b, a), "Outros"))
        assertEquals("Outros", categoria(e))
        val d = assertNotNull(livro.darNome(m, listOf(b, a), pets))
        assertEquals(listOf(pets, pets, pets), listOf(a, b, e).map { categoria(it) })
        assertEquals(a, livro.gasto(e)!!.segue, "o estorno continua ligado à compra")
        assertTrue(livro.gasto(a)!!.grupo && livro.gasto(b)!!.grupo, "continua sendo um card do lugar")
        assertEquals(1, d.juntos)
        assertEquals(mapOf(pets to 7000L), livro.totais(agora))
        assertTrue(livro.desfazer(d))
        assertEquals(antes, conteudo())
    }

    @Test fun `os marcados vao juntos, cada um com a regra do seu nome`() {
        val pets = cria("Pets")
        val loja = comprou("LOJA EXEMPLO", "10,00", "2027-03-01T09:00"); livro.escolher(loja, "Outros")
        val estorno = estornou("LOJA EXEMPLO", "10,00", "2027-03-01T10:00")
        val mercado = comprou("OUTRA LOJA EXEMPLO", "15,00", "2027-03-01T11:00"); livro.escolher(mercado, "Mercado")
        livro.corrigir(mercado, "Outros", "", Alcance.SO_ESTE)
        val fulano = pix("Fulano Exemplo", "20,00", "2027-03-02T09:00"); livro.escolher(fulano, "Outros")
        livro.corrigir(fulano, "Outros", "", Alcance.PROXIMOS)
        val fica = pix("Sicrana Exemplo", "25,00", "2027-03-02T10:00"); livro.escolher(fica, "Outros")
        val novo = pix("Beltrana Exemplo", "50,00", "2027-03-04T09:00")
        val antes = conteudo()
        val m = assertNotNull(livro.escolher(novo, "Outros"))
        val d = assertNotNull(livro.darNome(m, listOf(novo), pets, listOf(loja, mercado, fulano, loja)))
        assertEquals(List(5) { pets }, listOf(novo, loja, estorno, mercado, fulano).map { categoria(it) })
        assertEquals("Outros", categoria(fica))
        assertEquals(3, d.juntos)
        assertEquals(novo, d.gastoQueFoi.id)
        assertEquals(pets, lembra(loja)!!.categoria, "a compra marcada ensina o lugar")
        assertEquals("Mercado", lembra(mercado)!!.categoria, "o que o app sabia de outro jeito fica")
        assertTrue(lembra(novo)!!.sempre && lembra(fulano)!!.sempre)
        assertNull(lembra(fica))
        assertEquals("", categoria(pix("Fulano Exemplo", "1,00", "2027-03-05T09:00")))
        assertEquals(pets, categoria(comprou("LOJA EXEMPLO", "1,00", "2027-03-05T10:00")))
        assertTrue(livro.desfazer(d))
        val (gastos, lugares) = conteudo()
        assertEquals(antes.second, lugares)
        assertEquals(antes.first, gastos.filter { g -> antes.first.any { it.id == g.id } }.toSet())
    }

    @Test fun `o que entrou sozinho entre Outros e o nome tambem volta no Desfazer`() {
        val pets = cria("Pets")
        val a = comprou("LOJA EXEMPLO", "50,00", "2027-03-02T09:00")
        val m = assertNotNull(livro.escolher(a, "Outros"))
        val b = comprou("LOJA EXEMPLO", "60,00", "2027-03-02T10:00")
        assertEquals("Outros", categoria(b))
        val d = assertNotNull(livro.darNome(m, listOf(a), pets))
        assertEquals("Outros", categoria(b), "só foi o que ele viu")
        val c = comprou("LOJA EXEMPLO", "70,00", "2027-03-02T11:00")
        assertEquals(pets, categoria(c))
        assertTrue(livro.desfazer(d))
        assertEquals(listOf("", "", ""), listOf(a, b, c).map { categoria(it) })
        assertEquals(emptyList(), livro.lugares)
    }

    @Test fun `dar nome respeita o que ele mudou no lugar depois de Outros`() {
        val pets = cria("Pets")
        val velho = comprou("LOJA EXEMPLO", "40,00", "2027-03-01T09:00")
        val a = comprou("LOJA EXEMPLO", "50,00", "2027-03-02T09:00")
        val m = assertNotNull(livro.escolher(a, "Outros"))
        livro.escolher(velho, "Mercado")
        val d = assertNotNull(livro.darNome(m, listOf(a), pets))
        assertEquals("Mercado", lembra(a)!!.categoria)
        assertTrue(livro.desfazer(d))
        assertEquals(listOf("", "Mercado", "Mercado"), listOf(categoria(a), categoria(velho), lembra(a)!!.categoria))
        // "Só este" não ensinou Outros ao lugar, e o nome também não ensina.
        val so = assertNotNull(livro.corrigir(velho, "Outros", "", Alcance.SO_ESTE))
        assertNotNull(livro.darNome(so, listOf(velho), pets))
        assertEquals("Mercado", lembra(velho)!!.categoria)
    }

    @Test fun `dar nome e tudo ou nada`() {
        val pets = cria("Pets")
        comAposentada("cat-velha2", "Feira", pets)
        val outro = pix("Fulano Exemplo", "20,00", "2027-03-02T09:00"); livro.escolher(outro, "Outros")
        val lazer = pix("Fulano Exemplo", "20,00", "2027-03-02T10:00"); livro.escolher(lazer, "Lazer")
        val a = comprou("LOJA EXEMPLO", "50,00", "2027-03-03T09:00")
        val m = assertNotNull(livro.escolher(a, "Outros"))
        val antes = livro.paraTexto()
        assertNull(livro.darNome(m, emptyList(), pets))
        assertNull(livro.darNome(m, listOf(outro), pets), "não foi nesta mudança")
        assertNull(livro.darNome(m, listOf(a, outro), pets))
        assertNull(livro.darNome(m, listOf(a), pets, listOf(outro, lazer)), "um dos marcados já não está em Outros")
        assertNull(livro.darNome(m, listOf(a), pets, listOf(a)))
        assertNull(livro.darNome(m, listOf(a), pets, listOf("nenhum")))
        listOf("cat-velha2", "cat-outra2", "Mercado", "").forEach { assertNull(livro.darNome(m, listOf(a), it), it) }
        assertEquals(antes, livro.paraTexto(), "nada mudou")
        livro.escolher(a, "Lazer")
        assertNull(livro.darNome(m, listOf(a), pets), "ele já corrigiu em outra tela")
        assertEquals("Lazer", categoria(a))
        val certa = assertNotNull(livro.escolher(a, "Outros"))
        assertNotNull(livro.darNome(certa, listOf(a), pets, listOf(outro)), "e com tudo certo vai")
    }

    @Test fun `trocar de Outros para a sua nao muda nenhum total do mes`() {
        val pets = cria("Pets")
        val salario = recebe("EMPRESA EXEMPLO", "1.000,00", "2027-03-01T09:00"); livro.escolher(salario, Categorias.SALARIO)
        val mercado = comprou("MERCADO EXEMPLO", "80,00", "2027-03-01T10:00"); livro.escolher(mercado, "Mercado")
        val loja = comprou("LOJA EXEMPLO", "35,00", "2027-03-02T09:00"); livro.escolher(loja, "Outros")
        estornou("LOJA EXEMPLO", "35,00", "2027-03-02T10:00")
        val amigo = pix("Fulano Exemplo", "20,00", "2027-03-02T11:00"); livro.escolher(amigo, "Outros")
        val volta = recebe("Fulano Exemplo", "5,00", "2027-03-02T12:00"); livro.escolher(volta, Categorias.REEMBOLSO, "Outros")
        val parte = pix("Beltrana Exemplo", "100,00", "2027-03-03T09:00"); livro.escolher(parte, Categorias.DIVISAO)
        val a = pix("Sicrana Exemplo", "50,00", "2027-03-04T09:00")
        val m = assertNotNull(livro.escolher(a, "Outros"))
        val quando = Horas.paraMs("2027-03-05T08:00:00-03:00")
        livro.conferirConta(200000, null, null, null, quando)
        fun numeros() = listOf<Any>(soma(livro.totais(agora)), livro.devolvido(agora, quando), livro.livre(quando), livro.totais(agora)["Mercado"]!!)
        val antes = numeros()
        val emOutros = livro.totais(agora)["Outros"]!!
        val d = assertNotNull(livro.darNome(m, listOf(a), pets, listOf(loja, amigo)))
        assertEquals(antes, numeros())
        assertEquals(mapOf("Mercado" to 8000L, "Outros" to -500L, pets to 7000L), livro.totais(agora))
        assertEquals(emOutros, livro.totais(agora).let { it["Outros"]!! + it[pets]!! })
        livro.desfazer(d)
        assertEquals(emOutros - 5000, livro.totais(agora)["Outros"])
    }
}
