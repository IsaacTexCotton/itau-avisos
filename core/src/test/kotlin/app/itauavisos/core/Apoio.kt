package app.itauavisos.core

/** Peças comuns dos testes. Nada aqui é dado real. */
object Apoio {
    const val CHAVE = "chave-de-teste"
    const val HORA = 1_796_923_925_000L // 10/12/2026 14:32:05 em Brasília

    /** IDs como os reais (SHA-256): o script compara só os 32 primeiros caracteres, então eles precisam diferir no começo. */
    fun id(n: Int): String = java.security.MessageDigest.getInstance("SHA-256")
        .digest("aviso-de-teste-$n".toByteArray()).joinToString("") { "%02x".format(it) }

    fun aviso(n: Int, texto: String = "Pix recebido de R$ 10,00\ncom quebra\tde linha") =
        Aviso(id(n), "com.itau", HORA + n * 1000L, HORA + n * 1000L + 500, "Título com acento", texto)
}

/**
 * Imita o script do Google: confere a chave, evita repetição por ID e devolve o JSON do contrato.
 * Dá para mandar falhar de vários jeitos.
 */
class ScriptFalso(
    var chave: String = Apoio.CHAVE,
    var limiteLote: Int = 50,
) : Transporte {
    val pedidos = ArrayList<Map<*, *>>()
    val criados = LinkedHashMap<String, String>()
    /** Respostas forçadas, uma por chamada, antes do comportamento normal. */
    val roteiro = ArrayDeque<(Map<*, *>) -> String>()
    var antesDeResponder: () -> Unit = {}

    override fun enviar(corpo: String): String {
        val p = Json.ler(corpo) as Map<*, *>
        pedidos.add(p)
        antesDeResponder()
        roteiro.removeFirstOrNull()?.let { return it(p) }
        if (p["chave"] != chave) return """{"ok":false,"erro":"chave_invalida"}"""
        val avisos = p["avisos"] as List<*>
        if (avisos.size > limiteLote) return """{"ok":false,"erro":"lote_grande"}"""
        return """{"ok":true,"versao_script":"0.2.0","resultados":[""" + avisos.joinToString(",") { resultado(it as Map<*, *>) } + "]}"
    }

    fun resultado(a: Map<*, *>): String {
        val id = a["id"] as String
        val existia = criados.containsKey(id)
        val gmail = criados.getOrPut(id) { "g" + criados.size }
        return """{"id":"$id","situacao":"${if (existia) "ja_existia" else "criado"}","gmail_id":"$gmail"}"""
    }

    fun idsEnviados(n: Int) = (pedidos[n]["avisos"] as List<*>).map { (it as Map<*, *>)["id"] }
}
