package app.itauavisos

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import app.itauavisos.core.BuscaGastos
import app.itauavisos.core.GastoCategoria
import app.itauavisos.core.GastoDia
import app.itauavisos.core.Gastos
import app.itauavisos.core.Horas
import app.itauavisos.core.MesGasto
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Desenha a tela Gastos inteira com valores inventados e guarda as imagens em build/fotos-gastos (o GitHub as guarda junto do PR),
 * para dar para olhar a aparência sem celular. Falha se a linha, as barras ou o calendário não aparecerem.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xhdpi")
class TelaGastosFotoTest {
    private val app = RuntimeEnvironment.getApplication()
    private val geradoEm = Horas.paraMs("2027-03-22T15:02:00-03:00")
    private val marco = listOf(850, 142, 40, 58, 55, 96, 74, 0, 63, 39, 158, 60, 82, 45, 87, 0, 67, 28)
    private val fevereiro = listOf(850, 120, 40, 0, 55, 45, 88, 0, 90, 40, 0, 104, 52, 0, 38, 76, 0, 40, 60, 110, 40, 44, 0, 70, 92, 80, 36, 0)

    private fun mes(mes: String, inicio: String, recebi: Int, gastei: Int, semCategoria: Int, ponto: Int?) = MesGasto(
        mes, inicio, recebi * 100L, recebi * 100L, 0, 0, gastei * 100L, (recebi - gastei) * 100L, semCategoria * 100L, ponto?.let { it * 100L },
    )
    private fun categoria(nome: String, mes: Int, passado: Int, hoje: Int, ponto: Int) =
        GastoCategoria(nome, listOf(mes * 100L, passado * 100L, 0, 0), hoje * 100L, ponto * 100L)
    private fun dias(valores: List<Int>) = valores.mapIndexed { i, v -> GastoDia("2027-03-%02d".format(i + 5), v * 100L) }

    private fun completo() = Gastos(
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

    @After fun depois() {
        TelaGastos.buscador = null
        TelaGastos.executar = { Thread(it).start() }
        TelaGastos.agora = { System.currentTimeMillis() }
        app.getSharedPreferences("configuracao", Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun foto(nome: String, dados: Gastos): Bitmap {
        app.getSharedPreferences("configuracao", Context.MODE_PRIVATE).edit()
            .putString("endereco", "https://script.google.com/macros/s/" + "A".repeat(30) + "/exec").putString("chave_cifrada", "x").commit()
        TelaGastos.guarda(app).gravar(dados)
        TelaGastos.executar = { it.run() }
        TelaGastos.agora = { geradoEm }
        TelaGastos.buscador = { BuscaGastos.Resultado.Novo(dados) }
        val tela = Robolectric.buildActivity(TelaGastos::class.java).setup().get()
        val rolagem = tela.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as ViewGroup
        val conteudo = rolagem.getChildAt(0)
        val largura = tela.resources.displayMetrics.widthPixels
        conteudo.measure(View.MeasureSpec.makeMeasureSpec(largura, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        conteudo.layout(0, 0, largura, conteudo.measuredHeight)
        val imagem = Bitmap.createBitmap(largura, conteudo.measuredHeight, Bitmap.Config.ARGB_8888)
        imagem.eraseColor(Color.WHITE)
        conteudo.draw(Canvas(imagem))
        val pasta = File("build/fotos-gastos").apply { mkdirs() }
        File(pasta, "$nome.png").outputStream().use { imagem.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return imagem
    }

    private fun tem(imagem: Bitmap, cor: Int): Boolean {
        val pontos = IntArray(imagem.width * imagem.height)
        imagem.getPixels(pontos, 0, imagem.width, 0, 0, imagem.width, imagem.height)
        return pontos.any { it == cor }
    }

    @Test fun `foto da tela completa`() {
        val f = foto("1-completa", completo())
        assertTrue(tem(f, CoresGastos.AZUL) && tem(f, CoresGastos.CINZA_BARRA) && tem(f, CoresGastos.TONS[4].first))
    }

    @Test fun `foto do primeiro mes`() {
        val f = foto("2-primeiro-mes", completo().copy(
            diasDecorridos = 5, dias = dias(listOf(74, 38, 0, 52, 20)), diasMesAnterior = emptyList(), aClassificar = 1,
            meses = listOf(mes("2027-03", "2027-03-05", 0, 184, 52, null)),
            porCategoria = listOf(GastoCategoria("Mercado", listOf(7400), 7400), GastoCategoria("Restaurante", listOf(3800), 3800), GastoCategoria("Transporte", listOf(2000), 2000)),
        ))
        assertTrue(tem(f, CoresGastos.AZUL))
    }

    @Test fun `foto com o script antigo`() {
        val f = foto("3-script-antigo", completo().let { g ->
            g.copy(diasMesAnterior = emptyList(), porCategoria = g.porCategoria.map { it.copy(ateHoje = null, ateOMesmoPonto = null) })
        })
        assertTrue(tem(f, CoresGastos.AZUL))
    }

    @Test @Config(sdk = [34], qualifiers = "w320dp-h640dp-xhdpi", fontScale = 1.5f)
    fun `foto em celular estreito com letra grande`() {
        assertTrue(tem(foto("4-letra-grande", completo()), CoresGastos.AZUL))
    }
}
