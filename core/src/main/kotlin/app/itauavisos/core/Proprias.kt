package app.itauavisos.core

import java.security.SecureRandom

/**
 * Uma categoria que ele criou dentro de Outros. O script e os totais só veem o [codigo]; o [nome] fica no celular. [criadaMs] 0: o código veio do
 * script, e aqui só ganhou nome. [destino]: ela saiu (aposentada), e o que era dela vai para esta outra.
 */
data class Propria(val codigo: String, val nome: String, val criadaMs: Long, val destino: String = "")

/** Por que um nome não serve. */
enum class ProblemaDoNome { VAZIO, /** Já é uma das nove, ou outra dele. */ JA_EXISTE, /** O app usa este nome para outra coisa. */ RESERVADO, /** Já são [Proprias.MAXIMO]. */ CHEIO }

object Proprias {
    /** Perto disto o resumo do script já enche, e ele deixa de mandar o mês mais velho. */
    const val MAXIMO = 20
    const val TAMANHO_NOME = 24
    /** Um código sem nome neste caderno: veio de outro celular. */
    const val SEM_NOME = "Sua categoria"
    // Sem 0 e 1, que parecem letras.
    private const val LETRAS = "abcdefghijklmnopqrstuvwxyz23456789"
    private const val SORTEADAS = 6
    private val reCodigo = Regex("cat-[a-z2-9]{$SORTEADAS}")
    private val reEspacos = Regex("""[\s\p{Z}]+""")
    private val sorte = SecureRandom()
    /** Os dois últimos nomes são linhas que o script escreve nos resumos. */
    private val RESERVADOS = ((Categorias.TODAS - Categorias.SAIDA).flatMap { listOf(it, Categorias.rotulo(it)) } + SEM_NOME + ConstrutorPainel.SEM_CATEGORIA + "Sem categoria ainda" + "Outras categorias").map { comparavel(it) }.toSet()

    fun ehCodigo(c: String): Boolean = reCodigo.matches(c)

    /** Sorteado, nunca contado: num celular novo o caderno começa vazio, e um segundo "1" somaria duas categorias diferentes. */
    fun sortear(): String = "cat-" + String(CharArray(SORTEADAS) { LETRAS[sorte.nextInt(LETRAS.length)] })

    /** O nome como fica guardado: sem espaço sobrando e com [TAMANHO_NOME] letras no máximo, sem cortar um desenho no meio. */
    internal fun limpar(nome: String): String = nome.replace(reEspacos, " ").trim().take(TAMANHO_NOME).let { if (it.lastOrNull()?.isHighSurrogate() == true) it.dropLast(1) else it }.trim()

    /** Maiúscula, acento e espaço não fazem outro nome. */
    internal fun comparavel(nome: String): String = LeituraAviso.normalizar(limpar(nome))

    internal fun reservado(nome: String): Boolean = comparavel(nome) in RESERVADOS

    /** Singular e plural dão o mesmo ("Presente" e "Presentes", "Viagem" e "Viagens"). Vazio se não há letra nem número. */
    internal fun semPlural(nome: String): String = comparavel(nome).split(Regex("""[^\p{L}\p{N}]+""")).joinToString("") { p ->
        if (p.endsWith("ns")) p.dropLast(2) + "m" else p.removeSuffix("s").removeSuffix("e")
    }
}
