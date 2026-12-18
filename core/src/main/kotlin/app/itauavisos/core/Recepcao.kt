package app.itauavisos.core

/**
 * O que acontece com UMA notificação que o Android entregou (A-1 do plano das revisões): a decisão inteira, numa só
 * transação do registro (uma leitura e, se algo mudou, uma gravação), sem nada do Android. O app só copia os extras da
 * notificação, chama [receber] ou [receberDeParecido] e executa o [Efeito] que voltar.
 */
object Recepcao {
    enum class Efeito {
        NADA,

        /** Entrou um aviso novo, ao vivo: acordar o envio. */
        PEDIR_ENVIO,

        /** Primeira vez que se viu um app parecido e nada do Itaú esperado: mostrar a notificação local. */
        AVISAR_PACOTE_PARECIDO,
    }

    /** A notificação já copiada, com o jeito dela. [lida] é null quando veio sem extras. */
    class Leitura(val lida: NotificacaoLida?, val formato: FormatoNotificacao)

    /** Notificação do pacote do Itaú (ou de um pacote parecido já confirmado, com o [montador] que o aceita). */
    fun receber(
        guarda: GuardaRegistro,
        montador: MontadorDeAviso,
        leitura: Leitura,
        chegouEm: Long,
        aoVivo: Boolean,
    ): Efeito = guarda.mudar { r -> aplicar(r, montador, leitura, chegouEm, aoVivo) }

    /**
     * Notificação de um pacote com "itau" no nome que não é o esperado. Sem o toque do Isaac só o NOME do pacote é
     * guardado: [ler] (que abre os extras) nem é chamada. Com o toque, passa pelo mesmo caminho do Itaú.
     * Um pacote já conhecido e ainda sem toque não muda nada, então não regrava o arquivo (R-5).
     */
    fun receberDeParecido(
        guarda: GuardaRegistro,
        pacote: String,
        montadorDe: (String) -> MontadorDeAviso,
        ler: () -> Leitura,
        chegouEm: Long,
        aoVivo: Boolean,
    ): Efeito = guarda.mudar { r ->
        val novo = r.anotarPacoteParecido(pacote)
        when {
            pacote in r.pacotesConfirmados -> aplicar(r, montadorDe(pacote), ler(), chegouEm, aoVivo)
            novo && r.semSinalDoItauEsperado -> Efeito.AVISAR_PACOTE_PARECIDO
            else -> Efeito.NADA
        }
    }

    private fun aplicar(r: RegistroAvisos, montador: MontadorDeAviso, leitura: Leitura, chegouEm: Long, aoVivo: Boolean): Efeito {
        r.anotarFormato(leitura.formato, chegouEm)
        val lida = leitura.lida
        if (lida == null) {
            // Notificação do Itaú que veio sem extras: não há nada para ler, mas ela existiu e fica contada.
            if (aoVivo) r.anotarFunil(MontadorDeAviso.Resultado.SEM_TEXTO)
            return Efeito.NADA
        }
        val avaliacao = montador.avaliar(lida)
        // Funil de leitura: só o que chega na hora (a releitura da barra repetiria a contagem).
        if (aoVivo) r.anotarFunil(avaliacao.motivo)
        if (avaliacao.motivo == MontadorDeAviso.Resultado.BARRADO_SEGURANCA) {
            // Aviso de segurança: não é gravado; só soma o contador, e só quando chega na hora. Na releitura da barra
            // (ao reconectar) o mesmo aviso ainda está lá e seria contado de novo.
            if (aoVivo) r.anotarDescartadoSeguranca()
            return Efeito.NADA
        }
        val aviso = avaliacao.aviso ?: return Efeito.NADA
        val novo = r.guardar(aviso, avaliacao.valorAlterado, aoVivo)
        return if (novo && aoVivo) Efeito.PEDIR_ENVIO else Efeito.NADA
    }
}
