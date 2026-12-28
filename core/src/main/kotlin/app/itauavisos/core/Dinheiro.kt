package app.itauavisos.core

/** Valor digitado pelo Isaac. */
object Dinheiro {
    private val forma = Regex("^(\\d{1,3}(?:\\.\\d{3})+|\\d+)(?:,(\\d{1,2}))?$")
    private const val MAXIMO = 100_000_000L

    /** "2.900,50", "2900,5" e "2900" viram centavos. Null quando não dá para ter certeza ("29.00") ou o valor não serve. */
    fun ler(texto: String): Long? = lerComZero(texto)?.takeIf { it > 0 }

    /** O mesmo, para onde zero é uma resposta: ele pode não ter nada guardado. */
    fun lerComZero(texto: String): Long? {
        val m = forma.matchEntire(texto.trim().removePrefix("R$").trim()) ?: return null
        val inteiros = m.groupValues[1].replace(".", "").toLongOrNull() ?: return null
        if (inteiros > MAXIMO) return null
        return inteiros * 100 + m.groupValues[2].padEnd(2, '0').toLong()
    }

    /** O saldo da conta, que pode estar negativo: "-120,00". */
    fun lerComSinal(texto: String): Long? {
        val t = texto.trim()
        return if (t.startsWith("-")) lerComZero(t.drop(1))?.let { -it } else lerComZero(t)
    }
}
