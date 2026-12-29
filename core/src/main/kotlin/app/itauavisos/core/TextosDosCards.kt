package app.itauavisos.core

import app.itauavisos.core.TextosGastos.reais

/** As frases dos cards por lugar: antes do toque, dizem quantos gastos vão mudar; depois, o que mudou. */
object TextosDosCards {
    /** "12 compras", "9 Pix", "1 compra". */
    fun quantos(c: CardDeGastos): String = "${c.quantos} " + when {
        c.primeiro.especie != Especie.COMPRA -> "Pix"
        c.quantos == 1 -> "compra"
        else -> "compras"
    }

    private fun os(c: CardDeGastos) = if (c.primeiro.especie == Especie.COMPRA) "as" else "os"
    fun ver(c: CardDeGastos): String = "Ver ${os(c)} ${c.quantos}"

    /** A frase entre os cards e as categorias, com o card marcado. [aprende]: a escolha vai valer também para as próximas compras do lugar. */
    fun antes(c: CardDeGastos, aprende: Boolean): String {
        val g = c.primeiro
        if (c.quantos == 1) return when {
            g.especie == Especie.ESTORNO -> "Este dinheiro voltou. Toque na categoria da compra."
            g.pedeEntrada -> "Agora toque no que é este dinheiro."
            else -> "Agora toque na categoria."
        }
        val valem = "São ${quantos(c)}, ${reais(c.soma)}."
        return when {
            g.especie == Especie.COMPRA -> "$valem A categoria vale para as ${c.quantos}" + if (aprende) " e para as próximas." else "."
            g.pedeEntrada -> "$valem Outras entradas vale para os ${c.quantos}; Salário e Reembolso, um por um."
            else -> "$valem Foi tudo pelo mesmo motivo? A categoria vale só para estes ${c.quantos}."
        }
    }

    private const val SAI_DO_RECEBI = "Não contam no Gastei e saem do Recebi."

    /** O que mudou. [nomeDa]: o nome para a tela ([LivroCategorias.nomeDa]); sem ele, uma das suas sairia com o código. */
    fun depois(c: CardDeGastos, categoria: String, reembolsoDe: String, aprendeu: Boolean, nomeDa: (String) -> String = Categorias::rotulo): String = buildString {
        // O nome que entra em Divisão passa a perguntar sempre: "entra sozinho" seria falso.
        if (categoria == Categorias.DIVISAO) return "${if (c.quantos == 1) reais(c.soma) else quantos(c)} foram para ${Categorias.rotulo(categoria)}. $SAI_DO_RECEBI"
        if (c.quantos == 1) append(reais(c.soma)).append(" foi para ") else append(quantos(c)).append(" foram para ")
        append(nomeDa(categoria))
        if (reembolsoDe.isNotEmpty()) append(" de ").append(nomeDa(reembolsoDe))
        append('.')
        if (aprendeu) append(" Da próxima vez, este lugar entra sozinho.")
    }

    /** As antigas que ele marcou também foram ([LivroCategorias.passarParaDivisao]). */
    fun passaram(m: Mudanca): String = depois(CardDeGastos(m.depois.values.toList()), Categorias.DIVISAO, "", aprendeu = false)

    /** É meu, Divisão e Ignorar tiram do total: num grupo, ele confirma antes. */
    fun confirmar(c: CardDeGastos, categoria: String): Pair<String, String> {
        val (titulo, explica) = when (categoria) {
            Categorias.E_MEU -> "Marcar ${os(c)} ${c.quantos} como É meu?" to "É dinheiro entre contas suas, então deixa de contar nos seus números."
            Categorias.DIVISAO -> "Os ${c.quantos} foram devolução?" to SAI_DO_RECEBI
            else -> "Ignorar ${os(c)} ${c.quantos}?" to "Não é gasto nem dinheiro que entrou, então deixa de contar nos seus números."
        }
        return titulo to "São ${quantos(c)} ${ligacao(c.primeiro)} ${c.primeiro.nome}, ${reais(c.soma)} no total. $explica"
    }

    private fun ligacao(g: Gasto) = when (g.especie) { Especie.PIX_ENVIADO -> "para"; Especie.PIX_RECEBIDO -> "de"; else -> "em" }

    /** "deste lugar" ou "desta pessoa", conforme o gasto. */
    fun daqui(g: Gasto): String = if (g.especie == Especie.COMPRA) "deste lugar" else "desta pessoa"

    /** Embaixo dos cards: quanto falta, e que dá para parar. Só quando não cabem todos. */
    fun faltam(cards: List<CardDeGastos>, naTela: Int, desdeMs: Long): String {
        val resto = "E mais ${cards.size - naTela} depois destes."
        val doMes = cards.flatMap { it.gastos }.filter { it.ms >= desdeMs }
        val soma = doMes.filter { !it.pedeEntrada && it.especie != Especie.ESTORNO }.sumOf { it.centavos }
        return when {
            soma > 0 -> "$resto Ao todo, faltam ${reais(soma)} deste mês."
            doMes.isNotEmpty() -> resto
            else -> "$resto Tudo de antes deste mês: pode deixar para quando quiser."
        }
    }

    /** A correção de um gasto que levou outros junto. */
    fun corrigido(m: Mudanca): String = when (m.juntos) {
        0 -> "Guardado."
        1 -> "Guardado. Mais 1 ${daqui(m.depois.values.first())} mudou junto."
        else -> "Guardado. Mais ${m.juntos} ${daqui(m.depois.values.first())} mudaram junto."
    }
}
