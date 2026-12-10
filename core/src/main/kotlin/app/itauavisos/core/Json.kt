package app.itauavisos.core

/**
 * JSON mínimo para o contrato do envio: escrever o pedido e ler a resposta do script.
 * Sem biblioteca externa, porque o Android já traz org.json e uma cópia no app daria conflito.
 */
object Json {

    fun texto(s: String): String = buildString(s.length + 2) {
        append('"')
        var i = 0
        while (i < s.length) {
            val c = s[i]
            when {
                c == '"' -> append("\\\"")
                c == '\\' -> append("\\\\")
                c == '\n' -> append("\\n")
                c == '\r' -> append("\\r")
                c == '\t' -> append("\\t")
                c < ' ' || c == ' ' || c == ' ' -> append(unicode(c))
                c.isHighSurrogate() && i + 1 < s.length && s[i + 1].isLowSurrogate() -> {
                    append(c); append(s[i + 1]); i++
                }
                c.isSurrogate() -> append(unicode(c)) // metade solta de um par: vai escapada
                else -> append(c)
            }
            i++
        }
        append('"')
    }

    private fun unicode(c: Char) = "\\u%04x".format(c.code)

    /** Lê um JSON. Devolve Map, List, String, Double, Boolean ou null. Lança [IllegalArgumentException] se estiver mal formado. */
    fun ler(s: String): Any? {
        val l = Leitor(s)
        l.espacos()
        val v = l.valor(0)
        l.espacos()
        require(l.i == s.length) { "sobra depois do JSON" }
        return v
    }

    private class Leitor(val s: String) {
        var i = 0

        fun espacos() { while (i < s.length && s[i] in " \t\r\n") i++ }

        fun valor(profundidade: Int): Any? {
            require(profundidade < 32) { "JSON fundo demais" }
            require(i < s.length) { "JSON terminou antes da hora" }
            return when (s[i]) {
                '{' -> objeto(profundidade)
                '[' -> lista(profundidade)
                '"' -> texto()
                't' -> palavra("true", true)
                'f' -> palavra("false", false)
                'n' -> palavra("null", null)
                else -> numero()
            }
        }

        fun palavra(p: String, v: Any?): Any? {
            require(s.startsWith(p, i)) { "palavra inválida" }
            i += p.length
            return v
        }

        fun objeto(profundidade: Int): Map<String, Any?> {
            i++
            val m = LinkedHashMap<String, Any?>()
            espacos()
            if (i < s.length && s[i] == '}') { i++; return m }
            while (true) {
                espacos()
                require(i < s.length && s[i] == '"') { "esperava nome" }
                val k = texto()
                espacos()
                require(i < s.length && s[i] == ':') { "esperava ':'" }
                i++
                espacos()
                m[k] = valor(profundidade + 1)
                espacos()
                require(i < s.length) { "objeto sem fim" }
                when (s[i]) {
                    ',' -> i++
                    '}' -> { i++; return m }
                    else -> throw IllegalArgumentException("esperava ',' ou '}'")
                }
            }
        }

        fun lista(profundidade: Int): List<Any?> {
            i++
            val l = ArrayList<Any?>()
            espacos()
            if (i < s.length && s[i] == ']') { i++; return l }
            while (true) {
                espacos()
                l.add(valor(profundidade + 1))
                espacos()
                require(i < s.length) { "lista sem fim" }
                when (s[i]) {
                    ',' -> i++
                    ']' -> { i++; return l }
                    else -> throw IllegalArgumentException("esperava ',' ou ']'")
                }
            }
        }

        fun texto(): String {
            i++
            val b = StringBuilder()
            while (true) {
                require(i < s.length) { "texto sem fim" }
                val c = s[i++]
                when {
                    c == '"' -> return b.toString()
                    c == '\\' -> {
                        require(i < s.length) { "escape sem fim" }
                        when (val e = s[i++]) {
                            '"' -> b.append('"'); '\\' -> b.append('\\'); '/' -> b.append('/')
                            'b' -> b.append('\b'); 'f' -> b.append('\u000c')
                            'n' -> b.append('\n'); 'r' -> b.append('\r'); 't' -> b.append('\t')
                            'u' -> {
                                require(i + 4 <= s.length) { "escape curto" }
                                b.append(s.substring(i, i + 4).toInt(16).toChar())
                                i += 4
                            }
                            else -> throw IllegalArgumentException("escape inválido: $e")
                        }
                    }
                    c < ' ' -> throw IllegalArgumentException("caractere de controle no texto")
                    else -> b.append(c)
                }
            }
        }

        fun numero(): Double {
            val ini = i
            while (i < s.length && (s[i].isDigit() || s[i] in "+-.eE")) i++
            require(i > ini) { "valor inválido" }
            return s.substring(ini, i).toDouble()
        }
    }
}
