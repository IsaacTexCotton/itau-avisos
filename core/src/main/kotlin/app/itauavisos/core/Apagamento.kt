package app.itauavisos.core

/** O que [LivroCategorias.apagar] tirou, para a tela contar antes de ele confirmar. */
data class ResumoApagar(val quantos: Int, val temSalario: Boolean, val temParcelas: Boolean, /** Sai também o valor digitado do Guardado. */ val temGuardado: Boolean = false, /** E o saldo ou as faturas. */ val temSaldo: Boolean = false)

/** O último apagamento que ainda dá para desfazer, e até quando. */
data class PodeDesfazer(val quantos: Int, val tudo: Boolean, val ateMs: Long)

/**
 * O pedido para o script tirar [g] das contas: Ignorar, sem o nome. Fica guardado até ele confirmar, mesmo depois de vencido o prazo do
 * Desfazer. No que não teve aviso vão também a data e o valor, como na importação: a linha que ainda não chegou à planilha entra já
 * ignorada, em vez de ocupar por 2 dias a fila do script.
 */
internal fun ordemDeIgnorar(g: Gasto, vez: Long) = Gasto(
    g.id, g.ms, g.especie, g.sinal, g.centavos, if (g.manual) LivroCategorias.SALARIO_NO_APP else "", categoria = Categorias.IGNORAR,
    origem = Origem.APP, enviada = false, manual = g.manual, disse = g.disse, vez = vez, importadoMs = g.importadoMs,
)

/** A cópia de um apagamento, no próprio caderno, para o Desfazer. Some depois de [LivroCategorias.DIAS_PARA_DESFAZER] dias. */
internal class Apagamento(val emMs: Long, val tudo: Boolean) {
    val gastos = ArrayList<Gasto>()
    /** Já tinham saído da lista aos 60 dias (sem nome): só contam nos totais. */
    val saidos = ArrayList<Gasto>()
    val marcas = LinkedHashMap<String, Boolean>()
    val repetidos = LinkedHashMap<String, String>()
    val lugares = ArrayList<Lugar>()
    /** A conta do Guardado como estava. */
    var guardado = EstadoGuardado()
    /** O saldo e as faturas como estavam. */
    var saldo = EstadoSaldo()

    val quantos: Int get() = gastos.size + saidos.count { it.temCodigo }
    val ateMs: Long get() = emMs + LivroCategorias.DIAS_PARA_DESFAZER * 86_400_000L
}

private val reCodigo = Regex("[0-9a-f]{64}")

/** Falso no que a lista esqueceu antes da 0.13.0: dele só ficaram o dia, o valor e o tipo. */
internal val Gasto.temCodigo: Boolean get() = reCodigo.matches(id)

/** O script pode ter este gasto nas contas. Só o "É meu" que o próprio app pôs numa linha do extrato nunca foi mandado. */
internal val Gasto.foiAoScript: Boolean get() = temCodigo && !(semAviso && vez == 0L)
