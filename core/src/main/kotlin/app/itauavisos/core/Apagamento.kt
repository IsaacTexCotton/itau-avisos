package app.itauavisos.core

/** O que [LivroCategorias.apagar] tirou, para a tela contar antes de ele confirmar. */
data class ResumoApagar(val quantos: Int, val temSalario: Boolean, val temParcelas: Boolean)

/** O último apagamento que ainda dá para desfazer, e até quando. */
data class PodeDesfazer(val quantos: Int, val tudo: Boolean, val ateMs: Long)

/** O pedido para o script tirar um gasto das contas. Fica guardado até ele confirmar, mesmo depois de vencido o prazo do Desfazer. */
internal data class Ordem(val id: String, val ms: Long, val sinal: ResumoAviso.Sinal, val vez: Long) {
    /** Como vai ao script: Ignorar, só com o código. Sem [Gasto.semAviso], a data e o valor não vão. */
    fun comoGasto() = Gasto(id, ms, Especie.OUTRO, sinal, 0, "", categoria = Categorias.IGNORAR, origem = Origem.APP, enviada = false, vez = vez)
}

/** A cópia de um apagamento, no próprio caderno, para o Desfazer. Some depois de [LivroCategorias.DIAS_PARA_DESFAZER] dias. */
internal class Apagamento(val emMs: Long, val tudo: Boolean) {
    val gastos = ArrayList<Gasto>()
    /** Já tinham saído da lista aos 60 dias (sem nome): só contam nos totais. */
    val saidos = ArrayList<Gasto>()
    val marcas = LinkedHashMap<String, Boolean>()
    val repetidos = LinkedHashMap<String, String>()
    val lugares = ArrayList<Lugar>()

    val quantos: Int get() = gastos.size + saidos.count { it.temCodigo }
    val ateMs: Long get() = emMs + LivroCategorias.DIAS_PARA_DESFAZER * 86_400_000L
}

private val reCodigo = Regex("[0-9a-f]{64}")

/** Falso no que a lista esqueceu antes da 0.13.0: dele só ficaram o dia, o valor e o tipo. */
internal val Gasto.temCodigo: Boolean get() = reCodigo.matches(id)

/** O script pode ter este gasto nas contas. Só o "É meu" que o próprio app pôs numa linha do extrato nunca foi mandado. */
internal val Gasto.foiAoScript: Boolean get() = temCodigo && !(semAviso && vez == 0L)
