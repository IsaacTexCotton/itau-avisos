package app.itauavisos.core

import java.io.IOException

/** Leva o pedido ao script e devolve o corpo da resposta. Lança [IOException] se a rede ou o HTTP falharem. */
fun interface Transporte {
    @Throws(IOException::class)
    fun enviar(corpo: String): String
}

/**
 * Entrega os avisos pendentes ao script, em lotes de até 50, na ordem da sequência.
 *
 * - Um aviso só vira entregue quando o script responde "criado" ou "ja_existia" com o número
 *   da mensagem no Gmail. Qualquer outra coisa deixa o aviso pendente para a próxima tentativa.
 * - A trava do registro não fica presa durante a rede: lê o lote, solta, envia, e só então grava o resultado.
 * - Com [sinal] verdadeiro e nada pendente, manda um lote vazio, que o script registra como sinal de vida.
 */
class Entregador(
    private val transporte: Transporte,
    private val versaoApp: String,
    private val relogio: () -> Long = System::currentTimeMillis,
    private val lotesPorVez: Int = 20,
    /** Lido do Android a cada lote, fora da trava do registro. O padrão serve só aos testes. */
    private val ambiente: () -> Ambiente = { Ambiente(acessoNotificacoes = true, bateriaLiberada = true, versaoSistema = "") },
) {
    enum class Resultado {
        /** Nada mais pendente (ou só o sinal, que foi registrado). */
        TUDO_ENTREGUE,
        /** Algo falhou de um jeito que passa sozinho (rede, script ocupado, Gmail): tentar mais tarde. */
        TENTAR_DEPOIS,
        /** Chave errada ou formato recusado: só volta depois de mexer na configuração. */
        PARADO,
    }

    /**
     * [deveParar] é conferido antes de cada lote: quando um envio novo substitui este, ele termina o lote
     * em andamento (o resultado é gravado) e não começa outro.
     */
    fun enviar(guarda: GuardaRegistro, chave: String, sinal: Boolean = false, deveParar: () -> Boolean = { false }): Resultado {
        var tamanho = ContratoEnvio.LOTE_MAXIMO
        var falouComScript = false
        // Todo envio (inclusive o sinal de vida, a cada 12 horas) tira do celular os entregues há 30 dias.
        guarda.mudar { it.limpar(relogio()) }
        repeat(lotesPorVez) {
            if (deveParar()) return Resultado.TENTAR_DEPOIS
            val amb = ambiente()
            val preparo = guarda.mudar { r ->
                if (r.parado.isNotEmpty()) return@mudar null
                val lote = loteQuePodeSair(r, tamanho)
                if (lote.isEmpty() && (falouComScript || !sinal)) return@mudar Preparo(lote, "", vazio = true)
                r.anotarTentativa(relogio())
                val situacao = SituacaoEnvio(
                    acessoNotificacoes = amb.acessoNotificacoes,
                    bateriaLiberada = amb.bateriaLiberada,
                    versaoSistema = amb.versaoSistema,
                    autoteste = r.autoteste,
                    maisAntigoEsperandoMs = r.maisAntigoEsperandoFora(lote.map { it.aviso.id }.toSet()),
                    descartadosSeguranca = r.descartadosSeguranca,
                    valorAlterado = r.valorAlterado,
                    remascarados = r.remascarados,
                    retidos = r.totalRetidos,
                    repetidosIgnorados = r.repetidosIgnorados,
                    itauVistas = r.itauVistas,
                    itauSemTexto = r.itauSemTexto,
                    itauResumoIgnorado = r.itauResumoIgnorado,
                    pacotesParecidos = r.pacotesParecidosPendentes.size,
                )
                Preparo(lote, ContratoEnvio.montarPedido(chave, versaoApp, r.totalPendentes - lote.size, lote, situacao), vazio = false)
            } ?: return Resultado.PARADO
            if (preparo.vazio) return Resultado.TUDO_ENTREGUE

            val corpo = try {
                transporte.enviar(preparo.pedido)
            } catch (e: IOException) {
                // Só o tipo do erro: a mensagem pode trazer o endereço do script.
                guarda.mudar { it.anotarErro("rede_" + (e::class.simpleName ?: "erro"), relogio()) }
                return Resultado.TENTAR_DEPOIS
            }
            val idsDoLote = preparo.lote.map { it.aviso.id }.toSet()

            when (val resp = ContratoEnvio.lerResposta(corpo)) {
                is ContratoEnvio.Resposta.Ok -> {
                    val faltou = guarda.mudar { r ->
                        val agora = relogio()
                        aplicar(r, resp.resultados, idsDoLote, agora)
                        r.anotarContato(agora, resp.versaoScript)
                        val entregues = resp.resultados.filter { it.id in idsDoLote && valido(it) }.map { it.id }.toSet()
                        val faltou = idsDoLote - entregues
                        if (faltou.isEmpty()) r.limparErro() else r.anotarErro("resposta_incompleta", agora)
                        faltou.isNotEmpty()
                    }
                    if (faltou) return Resultado.TENTAR_DEPOIS
                    falouComScript = true
                    if (preparo.lote.isEmpty()) return Resultado.TUDO_ENTREGUE
                }
                is ContratoEnvio.Resposta.Erro -> when (resp.codigo) {
                    "chave_invalida", "formato_invalido" -> {
                        guarda.mudar { r -> r.anotarErro(resp.codigo, relogio()); r.parar(resp.codigo) }
                        return Resultado.PARADO
                    }
                    "lote_grande" -> {
                        guarda.mudar { it.anotarErro(resp.codigo, relogio()) }
                        if (tamanho == 1) {
                            guarda.mudar { it.parar(resp.codigo) }
                            return Resultado.PARADO
                        }
                        tamanho = maxOf(1, tamanho / 2)
                    }
                    "falha_gmail" -> {
                        guarda.mudar { r ->
                            val agora = relogio()
                            aplicar(r, resp.resultados, idsDoLote, agora)
                            r.anotarContato(agora, "")
                            r.anotarErro(resp.codigo, agora)
                        }
                        return Resultado.TENTAR_DEPOIS
                    }
                    else -> { // "ocupado" ou um erro que esta versão não conhece
                        guarda.mudar { it.anotarErro(resp.codigo, relogio()) }
                        return Resultado.TENTAR_DEPOIS
                    }
                }
                ContratoEnvio.Resposta.Ilegivel -> {
                    guarda.mudar { it.anotarErro("resposta_ilegivel", relogio()) }
                    return Resultado.TENTAR_DEPOIS
                }
            }
        }
        return Resultado.TENTAR_DEPOIS
    }

    /**
     * Os próximos pendentes que podem sair. Quem não pode (dado sensível, ID ou hora inválidos...) vira RETIDO e
     * fica de fora, em vez de derrubar o lote e travar todos os seguintes. Retido nunca é apagado.
     */
    private fun loteQuePodeSair(r: RegistroAvisos, tamanho: Int): List<ItemFila> {
        while (true) {
            val lote = r.pendentes(tamanho)
            val ruins = lote.mapNotNull { i -> ContratoEnvio.motivoDeRetencao(i)?.let { i to it } }
            if (ruins.isEmpty()) return lote
            ruins.forEach { (i, motivo) -> r.reter(i.aviso.id, motivo) }
        }
    }

    private class Preparo(val lote: List<ItemFila>, val pedido: String, val vazio: Boolean)

    private fun valido(r: ContratoEnvio.Resultado) =
        (r.situacao == "criado" || r.situacao == "ja_existia") && r.gmailId.isNotBlank()

    private fun aplicar(r: RegistroAvisos, resultados: List<ContratoEnvio.Resultado>, idsDoLote: Set<String>, agora: Long) {
        for (res in resultados) {
            if (res.id in idsDoLote && valido(res)) r.marcarEntregue(res.id, res.gmailId, agora)
        }
    }
}
