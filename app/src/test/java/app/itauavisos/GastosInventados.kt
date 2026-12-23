package app.itauavisos

import app.itauavisos.core.GastoCategoria
import app.itauavisos.core.GastoDia
import app.itauavisos.core.Gastos
import app.itauavisos.core.Horas
import app.itauavisos.core.MesGasto

/** O resumo inventado que as fotos da tela Gastos usam. */
internal object GastosInventados {
    val geradoEm = Horas.paraMs("2027-03-22T15:02:00-03:00")
    private val marco = listOf(850, 142, 40, 58, 55, 96, 74, 0, 63, 39, 158, 60, 82, 45, 87, 0, 67, 28)
    private val fevereiro = listOf(850, 120, 40, 0, 55, 45, 88, 0, 90, 40, 0, 104, 52, 0, 38, 76, 0, 40, 60, 110, 40, 44, 0, 70, 92, 80, 36, 0)

    fun mes(mes: String, inicio: String, recebi: Int, gastei: Int, semCategoria: Int, ponto: Int?) = MesGasto(
        mes, inicio, recebi * 100L, recebi * 100L, 0, 0, gastei * 100L, (recebi - gastei) * 100L, semCategoria * 100L, ponto?.let { it * 100L },
    )
    fun categoria(nome: String, mes: Int, passado: Int, hoje: Int, ponto: Int) =
        GastoCategoria(nome, listOf(mes * 100L, passado * 100L, 0, 0), hoje * 100L, ponto * 100L)
    fun dias(valores: List<Int>) = valores.mapIndexed { i, v -> GastoDia("2027-03-%02d".format(i + 5), v * 100L) }

    fun completo() = Gastos(
        geradoEmMs = geradoEm, mesAtual = "2027-03", inicioMesAtual = "2027-03-05", diasDecorridos = 18,
        meses = listOf(
            mes("2027-03", "2027-03-05", 2900, 2034, 73, null), mes("2027-02", "2027-02-05", 2900, 2170, 0, 1638),
            mes("2027-01", "2027-01-07", 2900, 2310, 0, 1702), mes("2026-12", "2026-12-05", 2900, 2980, 0, 1890),
        ),
        porCategoria = listOf(
            categoria("Casa", 850, 850, 850, 850), categoria("Mercado", 443, 590, 443, 388), categoria("Restaurante", 320, 275, 320, 135),
            categoria("Lazer", 150, 200, 60, 130), categoria("Transporte", 80, 120, 80, 80), categoria("Saúde", 63, 80, 63, 0),
            categoria("Assinaturas", 55, 55, 55, 55),
        ),
        dias = dias(marco), aClassificar = 2, semSalarioHaDias = null, diasMesAnterior = fevereiro.map { it * 100L },
    )
}
