package app.itauavisos.core

/**
 * O nome de um lugar ou pessoa como se escreve: "POSTO AVENIDA EXEMPLO LTDA" vira "Posto Avenida Exemplo Ltda". Só na tela: o caderno, o
 * envio e a comparação de lugares usam o nome como o banco mandou. Um nome que já veio com minúsculas fica como está. Sigla com vogal
 * não dá para reconhecer e sai como palavra ("ABC" vira "Abc"); sem vogal ("BRK", "SP") continua sigla.
 */
object NomeDoLugar {
    private val MINUSCULAS = setOf("DE", "DA", "DO", "DAS", "DOS", "E")
    private val palavra = Regex("""\p{L}+""")
    private val vogal = Regex("[AEIOUY]")

    fun bonito(nome: String): String {
        if (nome.any { it.isLowerCase() }) return nome
        return palavra.replace(nome) { m ->
            val t = m.value
            val antes = nome.getOrNull(m.range.first - 1)
            when {
                // O "S" de "Donald's".
                t.length == 1 && antes == '\'' -> t.lowercase()
                t in MINUSCULAS && antes == ' ' && nome.getOrNull(m.range.last + 1) == ' ' -> t.lowercase()
                t.length == 1 -> t
                t == "LTDA" -> "Ltda"
                !vogal.containsMatchIn(LeituraAviso.normalizar(t).uppercase()) -> t
                else -> t.take(1) + t.drop(1).lowercase()
            }
        }
    }
}
