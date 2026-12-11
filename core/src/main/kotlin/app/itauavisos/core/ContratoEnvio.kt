package app.itauavisos.core

/** O que o app lê do Android na hora do envio: acesso a notificações, liberação de bateria e versão do sistema. */
data class Ambiente(
    val acessoNotificacoes: Boolean,
    val bateriaLiberada: Boolean,
    val versaoSistema: String,
)

/**
 * Situação do celular que vai em cada envio (formato_envio 2). O script guarda a última para o resumo
 * diário e cria um e-mail de alerta quando o acesso ou a bateria caem, o autoteste falha ou um aviso
 * fica mais de 24 horas sem entrega. Os valores padrão servem só aos testes.
 */
data class SituacaoEnvio(
    val acessoNotificacoes: Boolean = true,
    val bateriaLiberada: Boolean = true,
    val versaoSistema: String = "",
    val autoteste: SituacaoAutoteste = SituacaoAutoteste(),
    /** Chegada do aviso mais antigo que continua na fila depois deste lote; 0 se nenhum. */
    val maisAntigoEsperandoMs: Long = 0,
)

/** Pedido e resposta do envio ao script, conforme docs/contrato.md (formato_envio 2). */
object ContratoEnvio {
    const val FORMATO_ENVIO = 2
    const val LOTE_MAXIMO = 50

    fun montarPedido(
        chave: String,
        versaoApp: String,
        pendentesNoCelular: Int,
        lote: List<ItemFila>,
        situacao: SituacaoEnvio = SituacaoEnvio(),
    ): String {
        require(lote.size <= LOTE_MAXIMO) { "lote com mais de $LOTE_MAXIMO avisos" }
        val avisos = lote.joinToString(",", "[", "]") { item ->
            val a = item.aviso
            check(!MascaraCartao.temDadoSensivel(a.texto) && !MascaraCartao.temDadoSensivel(a.titulo)) {
                "aviso com dado sensível não sai do celular"
            }
            "{" + listOf(
                "\"id\":" + Json.texto(a.id),
                "\"sequencia\":" + item.sequencia,
                "\"origem\":" + Json.texto(a.origem),
                "\"hora_itau\":" + Json.texto(Horas.isoBrasil(a.horaItauMs)),
                "\"hora_chegada\":" + Json.texto(Horas.isoBrasil(a.horaChegadaMs)),
                "\"titulo\":" + Json.texto(a.titulo),
                "\"texto\":" + Json.texto(a.texto),
            ).joinToString(",") + "}"
        }
        return "{" + listOf(
            "\"formato_envio\":$FORMATO_ENVIO",
            "\"chave\":" + Json.texto(chave),
            "\"versao_app\":" + Json.texto(versaoApp),
            "\"pendentes_no_celular\":" + maxOf(0, pendentesNoCelular),
            "\"avisos\":$avisos",
            "\"situacao\":" + situacaoJson(situacao),
        ).joinToString(",") + "}"
    }

    private fun situacaoJson(s: SituacaoEnvio): String {
        val a = s.autoteste
        val resultado = a.ultimoResultado
        return "{" + listOf(
            "\"acesso_notificacoes\":" + s.acessoNotificacoes,
            "\"bateria_liberada\":" + s.bateriaLiberada,
            "\"versao_sistema\":" + Json.texto(s.versaoSistema),
            "\"autoteste\":" + Json.texto(resultado?.name?.lowercase() ?: "nao_rodou"),
            "\"hora_autoteste\":" + Json.texto(if (resultado != null && a.ultimoResultadoMs > 0) Horas.isoBrasil(a.ultimoResultadoMs) else ""),
            "\"falhas_seguidas_autoteste\":" + a.falhasSeguidas,
            "\"mais_antigo_esperando\":" + Json.texto(if (s.maisAntigoEsperandoMs > 0) Horas.isoBrasil(s.maisAntigoEsperandoMs) else ""),
        ).joinToString(",") + "}"
    }

    data class Resultado(val id: String, val situacao: String, val gmailId: String)

    sealed class Resposta {
        data class Ok(val versaoScript: String, val resultados: List<Resultado>) : Resposta()
        data class Erro(val codigo: String, val resultados: List<Resultado>) : Resposta()
        /** Não é a resposta do script (página de login do Google, HTML de erro, JSON quebrado...). */
        data object Ilegivel : Resposta()
    }

    fun lerResposta(corpo: String): Resposta {
        val raiz = runCatching { Json.ler(corpo.trim()) }.getOrNull() as? Map<*, *> ?: return Resposta.Ilegivel
        val ok = raiz["ok"] as? Boolean ?: return Resposta.Ilegivel
        val resultados = (raiz["resultados"] as? List<*>).orEmpty().mapNotNull { r ->
            val m = r as? Map<*, *> ?: return@mapNotNull null
            val id = m["id"] as? String ?: return@mapNotNull null
            val situacao = m["situacao"] as? String ?: return@mapNotNull null
            val gmail = m["gmail_id"] as? String ?: return@mapNotNull null
            Resultado(id, situacao, gmail)
        }
        return if (ok) {
            Resposta.Ok(raiz["versao_script"] as? String ?: "", resultados)
        } else {
            Resposta.Erro(raiz["erro"] as? String ?: "erro_sem_nome", resultados)
        }
    }
}
