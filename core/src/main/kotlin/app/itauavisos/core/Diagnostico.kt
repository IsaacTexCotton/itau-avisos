package app.itauavisos.core

/**
 * O que o app lê do Android para o diagnóstico. Não tem endereço do script, chave nem nada de um aviso.
 * [naoPausar] é null no Android sem a opção "Pausar atividade do app se não for usado".
 */
data class Aparelho(
    val versaoApp: String,
    val versaoSistema: String,
    val android: Int,
    val modelo: String,
    val acessoNotificacoes: Boolean,
    val leituraConectada: Boolean,
    val bateriaLiberada: Boolean,
    val permissaoNotificacoes: Boolean,
    val naoPausar: Boolean?,
    val iconeFixo: Boolean,
    val envioConfigurado: Boolean,
)

/**
 * Relatório de diagnóstico (plano, "Como eu acompanho o seu celular"): versões, ajustes, horários e
 * contagens, para conferir a instalação e para o Isaac copiar e mandar. Só horas, contagens e códigos:
 * nunca o texto, o título ou o ID de um aviso.
 */
object Diagnostico {
    private const val HORA_MS = 3_600_000L
    /** O script alerta depois de 36 horas sem notícia do celular; o sinal de vida vai a cada 12. */
    const val HORAS_SEM_SCRIPT = 36L
    /** Igual ao alerta de aviso atrasado do script. */
    const val HORAS_ESPERANDO = 24L
    /** O autoteste roda uma vez por dia. */
    const val HORAS_SEM_AUTOTESTE = 36L
    /** O vigia roda a cada 15 minutos; a HyperOS às vezes atrasa um pouco. */
    const val HORAS_SEM_VIGIA = 2L

    /** Problemas, do mais grave ao menos, em frases para o Isaac. Lista vazia: tudo certo. */
    fun problemas(r: RegistroAvisos, a: Aparelho, agoraMs: Long): List<String> = buildList {
        fun passou(ms: Long, horas: Long) = agoraMs - ms > horas * HORA_MS
        if (!a.acessoNotificacoes) add("O acesso a notificações está desligado: o app não lê os avisos.")
        // A Xiaomi encerra o app e a leitura fica solta; o vigia só percebe na conferência seguinte.
        else if (!a.leituraConectada) add(
            "A leitura dos avisos não está conectada agora. O app tenta religar a cada 15 minutos; " +
                "se continuar assim, desligue e ligue de novo o acesso a notificações."
        )
        // Plano, item 5: o app viu um app "itau" que não é o esperado e nenhum aviso do esperado chegou.
        if (r.pacotesParecidosPendentes.isNotEmpty() && r.itauVistas == 0) add(
            "Vi um app do Itaú com outro nome (${r.pacotesParecidosPendentes.joinToString(", ")}) e nenhum aviso do app esperado. " +
                "Se é o app do banco, toque em \"Usar este app como o Itaú\" neste diagnóstico."
        )
        if (!a.bateriaLiberada) add("A liberação de bateria está desligada: a Xiaomi pode encerrar o app.")
        if (!a.permissaoNotificacoes) add("O app está sem permissão de mostrar notificações (ou o aviso do autoteste está bloqueado): o ícone fixo e o autoteste não funcionam.")
        if (a.naoPausar == false) add("\"Pausar atividade do app se não for usado\" está marcado.")
        if (!a.envioConfigurado) add("O envio para o Gmail não está configurado.")
        else {
            if (r.parado.isNotEmpty()) add("O envio está parado (${r.parado}).")
            if (r.ultimoContatoMs == 0L) add("O script ainda não respondeu: toque em \"Enviar agora e testar o script\" na tela principal.")
            else if (passou(r.ultimoContatoMs, HORAS_SEM_SCRIPT)) add("O script não responde há mais de $HORAS_SEM_SCRIPT horas.")
        }
        if (r.totalRetidos > 0) add("${r.totalRetidos} aviso(s) retido(s) no celular: não puderam sair (motivo no relatório). Nenhum foi apagado.")
        val esperando = r.maisAntigoEsperandoFora(emptySet())
        if (esperando > 0 && passou(esperando, HORAS_ESPERANDO)) add("Há aviso esperando no celular há mais de $HORAS_ESPERANDO horas.")
        val v = r.vigia
        if (v.faltasSeguidas > 0) add("A leitura estava desconectada na última conferência do vigia.")
        if (v.ultimaMs == 0L) add("O vigia ainda não conferiu a leitura: ele roda a cada 15 minutos; toque em Atualizar daqui a pouco.")
        else if (passou(v.ultimaMs, HORAS_SEM_VIGIA)) add("O vigia não confere a leitura há mais de $HORAS_SEM_VIGIA horas.")
        val t = r.autoteste
        if (t.falhasSeguidas > 0) add("O autoteste falhou ${t.falhasSeguidas} vez(es) seguida(s).")
        if (t.ultimoResultadoMs == 0L) add("O autoteste ainda não rodou: toque em \"Testar a leitura agora\" na tela principal.")
        else if (passou(t.ultimoResultadoMs, HORAS_SEM_AUTOTESTE)) add("O autoteste não roda há mais de $HORAS_SEM_AUTOTESTE horas.")
        if (r.sistema.precisaConferir) add("O sistema do celular foi atualizado: confira os ajustes.")
    }

    /** O relatório em linhas "chave: valor", no mesmo jeito dos e-mails, para copiar e mandar. */
    fun relatorio(r: RegistroAvisos, a: Aparelho, agoraMs: Long): String {
        val p = problemas(r, a, agoraMs)
        val itens = r.itensFila
        val linhas = ArrayList<String>()
        fun l(chave: String, valor: Any) { linhas.add("$chave: $valor") }
        fun hora(ms: Long, nada: String = "nenhuma") = if (ms > 0) Horas.isoBrasil(ms) else nada
        fun simNao(b: Boolean) = if (b) "sim" else "nao"
        fun lidosDesde(horas: Long) = itens.count { agoraMs - it.aviso.horaChegadaMs <= horas * HORA_MS }

        l("tipo", "diagnostico")
        l("gerado", Horas.isoBrasil(agoraMs))
        l("versao_app", a.versaoApp.ifEmpty { "sem_informacao" })
        l("versao_sistema", a.versaoSistema.ifEmpty { "sem_informacao" })
        l("android", a.android)
        l("aparelho", a.modelo.ifEmpty { "sem_informacao" })
        l("situacao", when (p.size) { 0 -> "tudo_certo"; 1 -> "1 problema"; else -> "${p.size} problemas" })
        p.forEach { l("problema", it) }

        l("acesso_notificacoes", if (a.acessoNotificacoes) "ligado" else "desligado")
        l("leitura_conectada", simNao(a.leituraConectada))
        l("bateria_liberada", simNao(a.bateriaLiberada))
        l("permissao_notificacoes", simNao(a.permissaoNotificacoes))
        l("nao_pausar", a.naoPausar?.let { simNao(it) } ?: "sem_opcao")
        l("icone_fixo", if (a.iconeFixo) "ligado" else "desligado")

        l("envio_configurado", simNao(a.envioConfigurado))
        l("envio_parado", r.parado.ifEmpty { "nao" })
        l("ultimo_erro", if (r.ultimoErro.isNotEmpty()) r.ultimoErro + " em " + hora(r.ultimoErroMs) else "nenhum")
        l("ultima_resposta_script", hora(r.ultimoContatoMs))
        l("versao_script", r.versaoScript.ifEmpty { "sem_informacao" })
        l("ultima_tentativa_envio", hora(r.ultimaTentativaMs))
        l("ultimo_alerta_script_sem_resposta", hora(r.alertaLocalMs, "nunca"))

        l("avisos_guardados", itens.size)
        l("pendentes", r.totalPendentes)
        l("entregues", r.totalEntregues)
        l("retidos", r.totalRetidos)
        itens.filter { it.situacao == Situacao.RETIDO }.map { it.motivo }.groupingBy { it }.eachCount().toSortedMap()
            .forEach { (m, n) -> l("motivo_retido", "$m ($n)") }
        l("descartados_seguranca", r.descartadosSeguranca)
        l("valor_alterado", r.valorAlterado)
        l("remascarados", r.remascarados)
        l("repetidos_ignorados", r.repetidosIgnorados)
        l("itau_vistas", r.itauVistas)
        l("itau_sem_texto", r.itauSemTexto)
        l("itau_resumo_ignorado", r.itauResumoIgnorado)
        l("apagados_pela_limpeza", r.totalApagados)
        l("sequencias_guardadas", if (itens.isEmpty()) "nenhuma" else "${itens.first().sequencia} a ${itens.last().sequencia}")
        l("proxima_sequencia", r.proximaSequencia)
        l("lidos_24h", lidosDesde(24))
        l("lidos_7_dias", lidosDesde(24 * 7))
        l("ultima_captura", hora(itens.maxOfOrNull { it.aviso.horaChegadaMs } ?: 0))
        l("ultima_entrega", hora(itens.maxOfOrNull { it.entregueEmMs } ?: 0))
        l("mais_antigo_esperando", hora(r.maisAntigoEsperandoFora(emptySet()), "nenhum"))
        l("ultima_ligacao_leitura", hora(r.ultimaConexaoMs))

        val v = r.vigia
        l("vigia_ultima", hora(v.ultimaMs))
        l("vigia_faltas_seguidas", v.faltasSeguidas)
        l("religamentos", v.religamentos)
        l("ultimo_religamento", hora(v.ultimoReligamentoMs, "nenhum"))
        l("ultima_queda", hora(v.ultimaQuedaMs))
        l("icone_recusado", hora(v.iconeRecusadoMs, "nunca"))

        val t = r.autoteste
        l("autoteste", t.ultimoResultado?.name?.lowercase() ?: "nao_rodou")
        l("hora_autoteste", hora(t.ultimoResultadoMs))
        l("autoteste_em_andamento", if (t.enviadoMs > 0) "desde " + hora(t.enviadoMs) else "nao")
        l("autoteste_passou", t.passou)
        l("autoteste_falhou", t.falhou)
        l("falhas_seguidas_autoteste", t.falhasSeguidas)
        l("demora_ultimo_autoteste_s", t.demoraMs / 1000)

        val s = r.sistema
        l("sistema_mudou_em", hora(s.mudouEmMs, "nunca"))
        l("ajustes_conferidos_em", hora(s.conferidoEmMs, "nunca"))
        l("conferir_ajustes", simNao(s.precisaConferir))
        r.formatos.forEach {
            val f = it.formato
            l(
                "formato_notificacao",
                "template=${f.template}; extras=${f.chaves.joinToString(",")}; resumo=${if (f.resumoDeGrupo) "sim" else "nao"}; " +
                    "canal=${f.canal}; lidas=${it.vezes}; primeira=${hora(it.primeiraMs)}; ultima=${hora(it.ultimaMs)}",
            )
        }
        l("outros_apps_itau", if (r.pacotesParecidos.isEmpty()) "nenhum" else r.pacotesParecidos.joinToString(", "))
        l("outros_apps_itau_confirmados", if (r.pacotesConfirmados.isEmpty()) "nenhum" else r.pacotesConfirmados.joinToString(", "))
        return linhas.joinToString("\n") + "\n"
    }
}
