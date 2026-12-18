package app.itauavisos.core

/**
 * A tabela única dos contadores do celular (A-2 do plano das revisões). Cada um tem o nome que vai no contrato do envio
 * (`situacao` do formato 4, ver docs/contrato.md) e é de um de dois tipos:
 * - soma desde a instalação: o registro guarda o número e o arquivo o grava ([RegistroAvisos.valorDe]);
 * - "de agora" ([deAgora]): é calculado na hora (quantos avisos estão retidos agora, quantos apps parecidos esperam o toque).
 *
 * A ORDEM é a do pedido de exemplo (`exemplos/pedido-app.json`). O pedido, o relatório do diagnóstico e o arquivo saem
 * desta lista: um contador novo entra aqui, e o compilador aponta o que mais falta ([RegistroAvisos.valorDe] e o arquivo).
 * O script do Google tem a lista dele (`CONTADORES` e `CONTADORES_FUNIL` em `Regras.js`); o exemplo comum amarra os dois.
 */
enum class Contador(val chave: String, val deAgora: Boolean = false) {
    DESCARTADOS_SEGURANCA("descartados_seguranca"),
    VALOR_ALTERADO("valor_alterado"),
    REMASCARADOS("remascarados"),
    RETIDOS("retidos", deAgora = true),
    REPETIDOS_IGNORADOS("repetidos_ignorados"),
    ITAU_VISTAS("itau_vistas"),
    ITAU_SEM_TEXTO("itau_sem_texto"),
    ITAU_RESUMO_IGNORADO("itau_resumo_ignorado"),
    PACOTES_PARECIDOS("pacotes_parecidos", deAgora = true);

    companion object {
        /** Os que somam desde a instalação, na ordem do relatório. */
        val somas: List<Contador> = entries.filter { !it.deAgora }
    }
}
