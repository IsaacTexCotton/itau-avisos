package app.itauavisos.core

import java.util.Base64

enum class Situacao { PENDENTE, ENTREGUE }

/** Um aviso na fila do celular, com a sua sequência e se já foi entregue ao script. */
data class ItemFila(
    val aviso: Aviso,
    val sequencia: Long,
    val situacao: Situacao,
    val gmailId: String? = null,
    val entregueEmMs: Long = 0,
)

/**
 * Lista de avisos guardada no celular e fila de entrega ao script do Google.
 *
 * - Cada aviso novo ganha a próxima sequência (1, 2, 3...), gravada junto com ele, sem buraco.
 * - O mesmo ID não entra duas vezes.
 * - Pendentes nunca são apagados. Quando passa do limite, saem os entregues mais antigos.
 */
class RegistroAvisos(private val limite: Int = LIMITE_PADRAO) {
    private val itens = LinkedHashMap<String, ItemFila>()
    private val parecidos = sortedSetOf<String>()

    var proximaSequencia: Long = 1
        private set
    var ultimaConexaoMs: Long = 0
        private set

    /** Último envio que o script respondeu e registrou (inclusive o sinal de vida). */
    var ultimoContatoMs: Long = 0
        private set
    var ultimaTentativaMs: Long = 0
        private set
    var versaoScript: String = ""
        private set

    /** Último problema no envio, como um código curto (nunca texto de aviso). */
    var ultimoErro: String = ""
        private set
    var ultimoErroMs: Long = 0
        private set

    /** Motivo de o envio estar parado até alguém mexer na configuração (chave_invalida, formato_invalido...). */
    var parado: String = ""
        private set

    val lista: List<Aviso> get() = itens.values.sortedByDescending { it.aviso.horaItauMs }.map { it.aviso }
    val itensFila: List<ItemFila> get() = itens.values.sortedBy { it.sequencia }
    val pacotesParecidos: Set<String> get() = parecidos
    val totalPendentes: Int get() = itens.values.count { it.situacao == Situacao.PENDENTE }
    val totalEntregues: Int get() = itens.values.count { it.situacao == Situacao.ENTREGUE }

    fun item(id: String): ItemFila? = itens[id]

    /** Devolve true se o aviso era novo. */
    fun guardar(aviso: Aviso): Boolean {
        check(!MascaraCartao.temDadoSensivel(aviso.texto) && !MascaraCartao.temDadoSensivel(aviso.titulo)) {
            "aviso com dado sensível não pode ser guardado"
        }
        if (itens.containsKey(aviso.id)) return false
        itens[aviso.id] = ItemFila(aviso, proximaSequencia++, Situacao.PENDENTE)
        aparar()
        return true
    }

    /** Os pendentes mais antigos primeiro (pela sequência), até [maximo]. */
    fun pendentes(maximo: Int): List<ItemFila> =
        itens.values.asSequence().filter { it.situacao == Situacao.PENDENTE }.sortedBy { it.sequencia }.take(maximo).toList()

    /** Marca como entregue. Só aceita um aviso que está na fila e um número de mensagem do Gmail não vazio. */
    fun marcarEntregue(id: String, gmailId: String, agoraMs: Long): Boolean {
        val item = itens[id] ?: return false
        if (gmailId.isBlank() || item.situacao == Situacao.ENTREGUE) return false
        itens[id] = item.copy(situacao = Situacao.ENTREGUE, gmailId = gmailId, entregueEmMs = agoraMs)
        aparar()
        return true
    }

    fun anotarTentativa(agoraMs: Long) { ultimaTentativaMs = agoraMs }

    fun anotarContato(agoraMs: Long, versao: String) {
        ultimoContatoMs = agoraMs
        if (versao.isNotBlank()) versaoScript = versao.take(20)
    }

    fun anotarErro(codigo: String, agoraMs: Long) {
        ultimoErro = limparCodigo(codigo)
        ultimoErroMs = agoraMs
    }

    fun limparErro() { ultimoErro = ""; ultimoErroMs = 0 }

    fun parar(motivo: String) { parado = limparCodigo(motivo) }

    /** Chamado quando a configuração muda ou o Isaac pede para tentar de novo. */
    fun liberar() { parado = "" }

    fun anotarPacoteParecido(pacote: String) { parecidos.add(pacote) }
    fun anotarConexao(ms: Long) { ultimaConexaoMs = ms }

    private fun aparar() {
        if (itens.size <= limite) return
        val entreguesAntigos = itens.values.filter { it.situacao == Situacao.ENTREGUE }.sortedBy { it.sequencia }
        for (e in entreguesAntigos) {
            if (itens.size <= limite) break
            itens.remove(e.aviso.id)
        }
    }

    fun paraTexto(): String = buildString {
        appendLine("formato\t2")
        appendLine("sequencia\t$proximaSequencia")
        appendLine("conexao\t$ultimaConexaoMs")
        appendLine(
            listOf("envio", ultimoContatoMs, ultimaTentativaMs, b64(versaoScript), b64(ultimoErro), ultimoErroMs, b64(parado))
                .joinToString("\t")
        )
        parecidos.forEach { appendLine("parecido\t${b64(it)}") }
        itensFila.forEach {
            val a = it.aviso
            appendLine(
                listOf(
                    "item", a.id, b64(a.origem), a.horaItauMs, a.horaChegadaMs, b64(a.titulo), b64(a.texto),
                    it.sequencia, it.situacao.name, b64(it.gmailId.orEmpty()), it.entregueEmMs,
                ).joinToString("\t")
            )
        }
    }

    companion object {
        const val LIMITE_PADRAO = 1000

        private val codigoSeguro = Regex("[^a-z0-9_]")
        private fun limparCodigo(c: String) = c.lowercase().replace(codigoSeguro, "_").take(40)

        private fun b64(s: String) = Base64.getEncoder().encodeToString(s.toByteArray(Charsets.UTF_8))
        private fun de64(s: String) = String(Base64.getDecoder().decode(s), Charsets.UTF_8)

        /**
         * Lê o que [paraTexto] gravou. Linhas estragadas são puladas.
         * Também lê o arquivo da fase 1 (formato 1): esses avisos entram como pendentes,
         * na ordem em que chegaram.
         */
        fun deTexto(texto: String, limite: Int = LIMITE_PADRAO): RegistroAvisos {
            val r = RegistroAvisos(limite)
            val itensLidos = ArrayList<ItemFila>()
            val antigos = ArrayList<Aviso>()
            var seqGravada = 1L
            for (linha in texto.lineSequence()) {
                val c = linha.split('\t')
                try {
                    when (c[0]) {
                        "sequencia" -> seqGravada = c[1].toLong()
                        "conexao" -> r.ultimaConexaoMs = c[1].toLong()
                        "envio" -> {
                            r.ultimoContatoMs = c[1].toLong()
                            r.ultimaTentativaMs = c[2].toLong()
                            r.versaoScript = de64(c[3])
                            r.ultimoErro = de64(c[4])
                            r.ultimoErroMs = c[5].toLong()
                            r.parado = de64(c[6])
                        }
                        "parecido" -> r.anotarPacoteParecido(de64(c[1]))
                        "item" -> {
                            val a = Aviso(c[1], de64(c[2]), c[3].toLong(), c[4].toLong(), de64(c[5]), de64(c[6]))
                            val seq = c[7].toLong()
                            require(seq >= 1)
                            val sit = Situacao.valueOf(c[8])
                            val gmail = de64(c[9]).ifEmpty { null }
                            require(sit == Situacao.PENDENTE || gmail != null)
                            itensLidos.add(ItemFila(a, seq, sit, gmail, c[10].toLong()))
                        }
                        "aviso" -> antigos.add(Aviso(c[1], de64(c[2]), c[3].toLong(), c[4].toLong(), de64(c[5]), de64(c[6])))
                    }
                } catch (e: RuntimeException) {
                    // Linha estragada: fica de fora, e o resto do arquivo é lido.
                }
            }
            val maiorLida = itensLidos.maxOfOrNull { it.sequencia } ?: 0
            r.proximaSequencia = maxOf(seqGravada, maiorLida + 1)
            for (it in itensLidos.sortedBy { it.sequencia }) {
                val a = it.aviso
                if (MascaraCartao.temDadoSensivel(a.texto) || MascaraCartao.temDadoSensivel(a.titulo)) continue
                if (r.itens.containsKey(a.id)) continue
                r.itens[a.id] = it
            }
            antigos.sortedBy { it.horaChegadaMs }.forEach {
                try { r.guardar(it) } catch (e: RuntimeException) { /* aviso antigo recusado pela regra de hoje: fica de fora */ }
            }
            r.aparar()
            return r
        }
    }
}
