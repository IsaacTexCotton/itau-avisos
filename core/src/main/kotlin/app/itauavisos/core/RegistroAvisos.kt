package app.itauavisos.core

import java.util.Base64

/**
 * Lista de avisos guardada no celular na fase 1 (só para ver na tela, nada é enviado).
 * Sem repetição por ID, com limite de tamanho, e um texto simples para gravar em arquivo.
 */
class RegistroAvisos(private val limite: Int = 300) {
    private val avisos = LinkedHashMap<String, Aviso>()
    private val parecidos = sortedSetOf<String>()
    var ultimaConexaoMs: Long = 0
        private set

    /** Quantas vezes a leitura de um aviso deu erro. Só o número; nada do aviso é guardado. */
    var erros: Int = 0
        private set

    val lista: List<Aviso> get() = avisos.values.sortedByDescending { it.horaItauMs }
    val pacotesParecidos: Set<String> get() = parecidos

    /** Devolve true se o aviso era novo. */
    fun guardar(aviso: Aviso): Boolean {
        check(!MascaraCartao.temDadoSensivel(aviso.texto) && !MascaraCartao.temDadoSensivel(aviso.titulo)) {
            "aviso com dado sensível não pode ser guardado"
        }
        if (avisos.containsKey(aviso.id)) return false
        avisos[aviso.id] = aviso
        while (avisos.size > limite) {
            val maisAntigo = avisos.values.minBy { it.horaItauMs }
            avisos.remove(maisAntigo.id)
        }
        return true
    }

    /** Devolve true se o pacote era novo. */
    fun anotarPacoteParecido(pacote: String): Boolean = parecidos.add(pacote)
    fun anotarConexao(ms: Long) { ultimaConexaoMs = ms }
    fun anotarErro() { erros++ }

    fun paraTexto(): String = buildString {
        appendLine("formato\t1")
        appendLine("conexao\t$ultimaConexaoMs")
        appendLine("erros\t$erros")
        parecidos.forEach { appendLine("parecido\t${b64(it)}") }
        avisos.values.forEach {
            appendLine(listOf("aviso", it.id, b64(it.origem), it.horaItauMs, it.horaChegadaMs, b64(it.titulo), b64(it.texto)).joinToString("\t"))
        }
    }

    companion object {
        private fun b64(s: String) = Base64.getEncoder().encodeToString(s.toByteArray(Charsets.UTF_8))
        private fun de64(s: String) = String(Base64.getDecoder().decode(s), Charsets.UTF_8)

        /** Lê o que [paraTexto] gravou. Linhas estragadas são puladas. */
        fun deTexto(texto: String, limite: Int = 300): RegistroAvisos {
            val r = RegistroAvisos(limite)
            for (linha in texto.lineSequence()) {
                val c = linha.split('\t')
                runCatching {
                    when (c[0]) {
                        "conexao" -> r.anotarConexao(c[1].toLong())
                        "erros" -> r.erros = c[1].toInt()
                        "parecido" -> r.anotarPacoteParecido(de64(c[1]))
                        "aviso" -> r.guardar(Aviso(c[1], de64(c[2]), c[3].toLong(), c[4].toLong(), de64(c[5]), de64(c[6])))
                    }
                }
            }
            return r
        }
    }
}
