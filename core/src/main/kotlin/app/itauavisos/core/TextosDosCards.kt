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
            g.pedeEntrada -> "$valem Salário e Reembolso você escolhe um por um."
            else -> "$valem Foi tudo pelo mesmo motivo? A categoria vale para os ${c.quantos}."
        }
    }

    fun depois(c: CardDeGastos, categoria: String, reembolsoDe: String, aprendeu: Boolean): String = buildString {
        if (c.quantos == 1) append(reais(c.soma)).append(" foi para ") else append(quantos(c)).append(" foram para ")
        append(Categorias.rotulo(categoria))
        if (reembolsoDe.isNotEmpty()) append(" de ").append(reembolsoDe)
        append('.')
        if (aprendeu) append(" Da próxima vez, este lugar entra sozinho.")
    }

    /** É meu e Ignorar tiram do total: num grupo, ele confirma antes. */
    fun confirmar(c: CardDeGastos, categoria: String): Pair<String, String> =
        "Pôr ${os(c)} ${c.quantos} em ${Categorias.rotulo(categoria)}?" to "São ${quantos(c)} de ${c.primeiro.nome}, ${reais(c.soma)} no total. " +
            (if (categoria == Categorias.E_MEU) "É dinheiro entre contas suas" else "Não é gasto nem dinheiro que entrou") + ", então deixa de contar nos seus números."

    /** Embaixo dos cards: quanto falta, e que dá para parar. Só quando não cabem todos. */
    fun faltam(cards: List<CardDeGastos>, naTela: Int, desdeMs: Long): String {
        val resto = "E mais ${cards.size - naTela} depois destes."
        val doMes = cards.flatMap { it.gastos }.filter { it.ms >= desdeMs && !it.pedeEntrada && it.especie != Especie.ESTORNO }.sumOf { it.centavos }
        return if (doMes > 0) "$resto Deste mês faltam ${reais(doMes)}." else "$resto São de antes deste mês: pode deixar para quando quiser."
    }

    /** A correção de um gasto que levou outros junto. */
    fun corrigido(m: Mudanca): String = when (m.juntos) {
        0 -> "Guardado."
        1 -> "Guardado. Mais 1 do mesmo lugar mudou junto."
        else -> "Guardado. Mais ${m.juntos} do mesmo lugar mudaram junto."
    }
}
