package app.itauavisos.core

/** O que o app lê do Android na hora do envio: acesso a notificações, liberação de bateria e versão do sistema. */
data class Ambiente(
    val acessoNotificacoes: Boolean,
    val bateriaLiberada: Boolean,
    val versaoSistema: String,
)

/**
 * Situação do celular que vai em cada envio (formato_envio 2, e no 3 também os contadores, e no 4 o funil de leitura). O script guarda a última para o resumo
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
    /** Contadores do formato 3 (os quatro primeiros somam desde a instalação; retidos é quantos estão retidos agora). */
    val descartadosSeguranca: Int = 0,
    val valorAlterado: Int = 0,
    val remascarados: Int = 0,
    val retidos: Int = 0,
    val repetidosIgnorados: Int = 0,
    /** Funil de leitura do formato 4 (decisão D11): os três primeiros somam desde a instalação; pacotesParecidos é quantos esperam o toque agora. */
    val itauVistas: Int = 0,
    val itauSemTexto: Int = 0,
    val itauResumoIgnorado: Int = 0,
    val pacotesParecidos: Int = 0,
)

/** Pedido e resposta do envio ao script, conforme docs/contrato.md (formato_envio 4). */
object ContratoEnvio {
    const val FORMATO_ENVIO = 4
    const val LOTE_MAXIMO = 50

    private val padraoId = Regex("^[0-9a-f]{64}$")
    private const val ULTIMO_MS_COM_ANO_DE_4_DIGITOS = 253_402_300_799_999L

    /**
     * Por que este item não pode sair no pedido, ou null se pode. Um item assim não pode derrubar o lote
     * inteiro (o script recusaria tudo): o Entregador o marca RETIDO e segue com os outros.
     */
    fun motivoDeRetencao(item: ItemFila): String? {
        val a = item.aviso
        return when {
            MascaraCartao.temDadoSensivel(a.texto) || MascaraCartao.temDadoSensivel(a.titulo) -> "dado_sensivel"
            !padraoId.matches(a.id) -> "id_invalido"
            a.origem.isBlank() -> "origem_vazia"
            item.sequencia < 1 -> "sequencia_invalida"
            a.horaItauMs !in 0..ULTIMO_MS_COM_ANO_DE_4_DIGITOS || a.horaChegadaMs !in 0..ULTIMO_MS_COM_ANO_DE_4_DIGITOS -> "hora_invalida"
            else -> null
        }
    }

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
            "\"descartados_seguranca\":" + maxOf(0, s.descartadosSeguranca),
            "\"valor_alterado\":" + maxOf(0, s.valorAlterado),
            "\"remascarados\":" + maxOf(0, s.remascarados),
            "\"retidos\":" + maxOf(0, s.retidos),
            "\"repetidos_ignorados\":" + maxOf(0, s.repetidosIgnorados),
            "\"itau_vistas\":" + maxOf(0, s.itauVistas),
            "\"itau_sem_texto\":" + maxOf(0, s.itauSemTexto),
            "\"itau_resumo_ignorado\":" + maxOf(0, s.itauResumoIgnorado),
            "\"pacotes_parecidos\":" + maxOf(0, s.pacotesParecidos),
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
