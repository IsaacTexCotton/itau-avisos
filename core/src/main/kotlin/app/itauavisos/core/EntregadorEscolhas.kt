package app.itauavisos.core

import java.io.IOException

/**
 * Pedido e resposta das escolhas de categoria (docs/contrato.md, formato_escolhas 1, decisão D15). Vai o ID do aviso e a
 * categoria: nunca a loja, a pessoa nem o texto do aviso, que o script já tem. O que não teve aviso (salário à mão, linha de
 * extrato) leva também a data e o valor.
 */
object ContratoEscolhas {
    const val FORMATO = 1
    const val LOTE_MAXIMO = 50
    /** Quantos nomes de categoria o script aceita num pedido (CATEGORIAS_APP_MAXIMO). */
    const val CATEGORIAS_MAXIMO = 40

    /** [categorias]: as que o script precisa conhecer ([LivroCategorias.categoriasParaOScript]). Das que ele criou vai só o código. */
    fun montarPedido(chave: String, gastos: List<Gasto>, categorias: List<String> = Categorias.SAIDA): String {
        require(gastos.size <= LOTE_MAXIMO) { "lote com mais de $LOTE_MAXIMO escolhas" }
        return "{" + listOf(
            "\"formato_escolhas\":$FORMATO",
            "\"chave\":" + Json.texto(chave),
            "\"categorias\":" + categorias.joinToString(",", "[", "]") { Json.texto(it) },
            "\"escolhas\":" + gastos.joinToString(",", "[", "]") { escolha(it) },
        ).joinToString(",") + "}"
    }

    private fun escolha(g: Gasto): String = "{" + listOfNotNull(
        "\"id\":" + Json.texto(g.id),
        // Para o script, o que pagou a fatura de outro cartão é só dinheiro que mudou de lugar: a fatura já conta.
        // A devolução é uma entrada com sinal de saída: ele desconta do Recebi.
        "\"categoria\":" + Json.texto(when (g.categoria) { Categorias.FATURA -> Categorias.E_MEU; Categorias.DIVISAO -> Categorias.OUTRAS_ENTRADAS; else -> g.categoria }),
        "\"reembolso_de\":" + Json.texto(g.reembolsoDe),
        "\"sinal\":" + Json.texto(g.sinalCerto.name.lowercase()),
        "\"vez\":" + g.vez,
        if (!g.semAviso) null else "\"lancar\":{" + listOfNotNull(
            "\"centavos\":" + g.centavos,
            "\"hora\":" + Json.texto(Horas.isoBrasil(g.ms)),
            "\"descricao\":" + Json.texto(if (g.manual) g.quem else tipoNoExtrato(g.especie)),
            if (g.manual) null else "\"origem\":\"extrato\"",
        ).joinToString(",") + "}",
    ).joinToString(",") + "}"

    /** Do extrato, o script recebe só o tipo: o nome da loja ou da pessoa fica no celular. */
    private fun tipoNoExtrato(e: Especie) = when (e) {
        Especie.COMPRA -> "Compra no débito"
        Especie.PIX_ENVIADO -> "Pix enviado"
        Especie.PIX_RECEBIDO -> "Pix recebido"
        Especie.ESTORNO -> "Estorno"
        Especie.OUTRO -> "Movimento da conta"
    }

    sealed class Resposta {
        data class Ok(val recebidas: Set<String>) : Resposta()
        data class Erro(val codigo: String) : Resposta()
        data object Ilegivel : Resposta()
    }

    fun lerResposta(corpo: String): Resposta {
        val raiz = runCatching { Json.ler(corpo.trim()) }.getOrNull() as? Map<*, *> ?: return Resposta.Ilegivel
        return when (raiz["ok"]) {
            true -> (raiz["recebidas"] as? List<*>)?.let { Resposta.Ok(it.filterIsInstance<String>().toSet()) } ?: Resposta.Ilegivel
            false -> Resposta.Erro(raiz["erro"] as? String ?: "erro_sem_nome")
            else -> Resposta.Ilegivel
        }
    }
}

/**
 * Manda ao script as escolhas que ele ainda não tem. Um problema aqui nunca para o envio dos avisos: a escolha continua
 * guardada e o motivo fica em [LivroCategorias.erro], para a tela explicar. Um envio por vez no app todo: dois ao mesmo tempo
 * poderiam chegar trocados e deixar no script a escolha velha.
 */
class EntregadorEscolhas(private val transporte: Transporte, private val lotesPorVez: Int = 10) {
    enum class Resultado {
        /** Nada mais para mandar. */
        TUDO_ENTREGUE,
        /** Passa sozinho (rede, script ocupado): tentar mais tarde. */
        TENTAR_DEPOIS,
        /** Script antigo, chave errada, sem planilha: insistir não resolve; tenta de novo no próximo envio. */
        RECUSADO,
    }

    fun enviar(guarda: GuardaLivro, chave: String, deveParar: () -> Boolean = { false }): Resultado =
        synchronized(UM_POR_VEZ) { enviarTudo(guarda, chave, deveParar) }

    private fun enviarTudo(guarda: GuardaLivro, chave: String, deveParar: () -> Boolean): Resultado {
        repeat(lotesPorVez) {
            if (deveParar()) return Resultado.TENTAR_DEPOIS
            val livro = guarda.ler()
            val lote = livro.paraEnviar(ContratoEscolhas.LOTE_MAXIMO)
            if (lote.isEmpty()) return Resultado.TUDO_ENTREGUE
            // A trava não fica presa durante a rede.
            val corpo = try {
                transporte.enviar(ContratoEscolhas.montarPedido(chave, lote, livro.categoriasParaOScript(lote)))
            } catch (e: IOException) {
                guarda.mudar { it.anotarErro("rede") }
                return Resultado.TENTAR_DEPOIS
            }
            when (val r = ContratoEscolhas.lerResposta(corpo)) {
                is ContratoEscolhas.Resposta.Ok -> {
                    val aceitas = lote.filter { it.id in r.recebidas }
                    guarda.mudar { it.marcarEnviadas(aceitas) }
                    if (aceitas.size < lote.size) {
                        guarda.mudar { it.anotarErro("resposta_incompleta") }
                        return Resultado.TENTAR_DEPOIS
                    }
                }
                is ContratoEscolhas.Resposta.Erro -> {
                    guarda.mudar { it.anotarErro(r.codigo) }
                    return if (r.codigo in PASSAM_SOZINHOS) Resultado.TENTAR_DEPOIS else Resultado.RECUSADO
                }
                ContratoEscolhas.Resposta.Ilegivel -> {
                    guarda.mudar { it.anotarErro("resposta_ilegivel") }
                    return Resultado.TENTAR_DEPOIS
                }
            }
        }
        return Resultado.TENTAR_DEPOIS
    }

    private companion object {
        val PASSAM_SOZINHOS = setOf("ocupado", "fila_cheia")
        val UM_POR_VEZ = Any()
    }
}
