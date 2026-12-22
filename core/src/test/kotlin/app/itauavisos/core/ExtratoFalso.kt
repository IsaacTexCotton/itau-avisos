package app.itauavisos.core

/** Monta as letras de um extrato inventado, no desenho das colunas do Itaú. Nenhum dado de verdade. */
class ExtratoFalso(private val espacoEntreLetras: Float = 0f, private val tamanho: Float = 8f) {
    val letras = ArrayList<Letra>()
    private var pagina = 1
    var y = 40f

    fun escrever(texto: String, x: Float, y: Float = this.y) {
        var onde = x
        texto.forEach { c ->
            val largura = tamanho * if (c == ' ') 0.28f else 0.5f
            letras.add(Letra(c.toString(), pagina, onde, y, largura, tamanho))
            onde += largura + espacoEntreLetras
        }
    }

    /** Termina em [fim], como as colunas de dinheiro. */
    private fun aDireita(texto: String, fim: Float) =
        escrever(texto, fim - texto.sumOf { (tamanho * if (it == ' ') 0.28 else 0.5) + espacoEntreLetras }.toFloat())

    fun titulo(t: String) { escrever(t, 30f); y += 18f }
    fun cabecalho() {
        escrever("Data", 30f); escrever("Lançamentos", 90f); escrever("Descrição", DESCRICAO)
        aDireita("Valor (R$)", 480f); aDireita("Saldo (R$)", 560f)
        y += 16f
    }
    fun linha(data: String, tipo: String, descricao: String, valor: String, saldo: String = "") {
        escrever(data, 30f); escrever(tipo, 90f); escrever(descricao, DESCRICAO)
        aDireita(valor, 480f); aDireita(saldo, 560f)
        y += 16f
    }
    fun saldo(data: String, valor: String) = linha(data, "", "", "", valor)
    fun novaPagina() { pagina++; y = 40f }

    companion object {
        const val DESCRICAO = 230f

        fun simples(espaco: Float = 0f, corpo: ExtratoFalso.() -> Unit) = ExtratoFalso(espaco).apply {
            titulo("extrato conta corrente"); titulo("período de visualização: 01/12/2026 até 15/12/2026"); titulo("Lançamentos"); cabecalho(); corpo()
        }.letras
    }
}
