package app.itauavisos.core

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A-2: a lista de contadores é uma só ([Contador]). Um contador novo só passa nestes testes se estiver no arquivo, no
 * relatório, no pedido e no exemplo comum com o script.
 */
class ContadorTest {
    /** Põe um valor diferente em cada contador de soma, pelos métodos de verdade do registro. */
    private fun registroComTudo(): RegistroAvisos = RegistroAvisos().apply {
        repeat(2) { anotarDescartadoSeguranca() }
        guardar(Apoio.aviso(1), valorAlterado = true)
        guardar(Apoio.aviso(1).copy(horaPostagemMs = 5), aoVivo = true) // mesmo ID, chegou de novo: o primeiro não tem postagem
        guardar(Apoio.aviso(2).copy(horaPostagemMs = 7))
        guardar(Apoio.aviso(2).copy(horaPostagemMs = 8), aoVivo = true) // repetido ignorado
        repeat(5) { anotarFunil(MontadorDeAviso.Resultado.AVISO) }
        anotarFunil(MontadorDeAviso.Resultado.SEM_TEXTO)
        anotarFunil(MontadorDeAviso.Resultado.RESUMO_DE_GRUPO)
        anotarPacoteParecido("com.itau.teste")
    }

    @Test fun `todo contador de soma esta num grupo do arquivo`() {
        val noArquivo = RegistroAvisos.GRUPO_CONTADORES + RegistroAvisos.GRUPO_FUNIL
        assertEquals(Contador.somas.toSet(), noArquivo.toSet())
        assertEquals(noArquivo.size, noArquivo.toSet().size, "nenhum contador em dois lugares")
    }

    @Test fun `todo contador sobrevive a gravar e ler o arquivo`() {
        val r = registroComTudo()
        val antes = r.contadores()
        // REMASCARADOS só sobe ao carregar um arquivo com número de cartão por mascarar; os outros o teste mexe aqui.
        assertTrue((Contador.somas - Contador.REMASCARADOS).all { (antes[it] ?: 0) > 0 }, "o teste precisa mexer em todos: $antes")
        val lido = RegistroAvisos.deTexto(r.paraTexto())
        assertEquals(antes, lido.contadores())
        assertEquals(r.paraTexto(), lido.paraTexto())
    }

    @Test fun `arquivo antigo com menos colunas carrega com zero no que falta`() {
        val antigo = "contadores\t4\nfunil\t9\n"
        val r = RegistroAvisos.deTexto(antigo)
        assertEquals(4, r.valorDe(Contador.DESCARTADOS_SEGURANCA))
        assertEquals(0, r.valorDe(Contador.VALOR_ALTERADO))
        assertEquals(9, r.valorDe(Contador.ITAU_VISTAS))
        assertEquals(0, r.valorDe(Contador.ITAU_SEM_TEXTO))
    }

    @Test fun `todo contador aparece no relatorio do diagnostico`() {
        val rel = Diagnostico.relatorio(registroComTudo(), Aparelho(
            versaoApp = "0.5.2", versaoSistema = "OS1", android = 34, modelo = "Redmi Note 13",
            acessoNotificacoes = true, leituraConectada = true, bateriaLiberada = true, permissaoNotificacoes = true,
            naoPausar = true, iconeFixo = true, envioConfigurado = true,
        ), Apoio.HORA)
        val linhas = rel.lines().map { it.substringBefore(':') }
        // pacotes_parecidos tem as linhas próprias outros_apps_itau_*; todos os outros têm a linha com o nome do contrato.
        for (c in Contador.entries.filter { it != Contador.PACOTES_PARECIDOS }) assertTrue(c.chave in linhas, c.chave)
    }

    @Test fun `todo contador vai no pedido e o exemplo comum com o script tem exatamente os mesmos`() {
        val pedido = ContratoEnvio.montarPedido(Apoio.CHAVE, "0.5.2", 0, emptyList(), SituacaoEnvio(contadores = registroComTudo().contadores()))
        val situacao = (Json.ler(pedido) as Map<*, *>)["situacao"] as Map<*, *>
        for (c in Contador.entries) assertEquals(registroComTudo().valorDe(c).toDouble(), situacao[c.chave], c.chave)
        val exemplo = Json.ler(File("../exemplos/pedido-app.json").readText().trim()) as Map<*, *>
        val doExemplo = (exemplo["situacao"] as Map<*, *>).keys.map { it as String }.toSet()
        val naoContadores = setOf(
            "acesso_notificacoes", "bateria_liberada", "versao_sistema", "autoteste", "hora_autoteste",
            "falhas_seguidas_autoteste", "mais_antigo_esperando",
        )
        assertEquals(Contador.entries.map { it.chave }.toSet(), doExemplo - naoContadores)
    }
}
