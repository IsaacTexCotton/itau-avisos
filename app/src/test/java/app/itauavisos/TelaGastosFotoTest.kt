package app.itauavisos

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import androidx.work.testing.WorkManagerTestInitHelper
import app.itauavisos.core.BuscaGastos
import app.itauavisos.core.GastoCategoria
import app.itauavisos.core.Gastos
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
 * Desenha os números e os gráficos da tela Gastos (os cards estão em TelaOrganizarFotoTest) com valores inventados e guarda as imagens em build/fotos-gastos (o GitHub as guarda junto do PR),
 * para dar para olhar a aparência sem celular. Falha se a linha, as barras ou o calendário não aparecerem.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xhdpi")
class TelaGastosFotoTest {
    private val app = RuntimeEnvironment.getApplication()
    @After fun depois() {
        TelaGastos.buscador = null
        TelaGastos.executar = { Thread(it).start() }
        TelaGastos.agora = { System.currentTimeMillis() }
        app.getSharedPreferences("configuracao", Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun foto(nome: String, dados: Gastos): Bitmap {
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        Caderno.recomecar()
        Livro.recomecar()
        android.provider.Settings.Secure.putString(app.contentResolver, "enabled_notification_listeners",
            android.content.ComponentName(app, OuvinteItau::class.java).flattenToString())
        app.getSharedPreferences("configuracao", Context.MODE_PRIVATE).edit()
            .putString("endereco", "https://script.google.com/macros/s/" + "A".repeat(30) + "/exec").putString("chave_cifrada", "x").commit()
        TelaGastos.guarda(app).gravar(dados)
        TelaGastos.executar = { it.run() }
        TelaGastos.agora = { GastosInventados.geradoEm }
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
        val f = foto("1-completa", GastosInventados.completo())
        assertTrue(tem(f, Cores.TANGERINA_ESCURA) && tem(f, Cores.CINZA) && tem(f, Cores.TONS[4].first))
    }

    @Test fun `foto do primeiro mes`() {
        val f = foto("2-primeiro-mes", GastosInventados.completo().copy(
            diasDecorridos = 5, dias = GastosInventados.dias(listOf(74, 38, 0, 52, 20)), diasMesAnterior = emptyList(), aClassificar = 1,
            meses = listOf(GastosInventados.mes("2027-03", "2027-03-05", 0, 184, 52, null)),
            porCategoria = listOf(GastoCategoria("Mercado", listOf(7400), 7400), GastoCategoria("Restaurante", listOf(3800), 3800), GastoCategoria("Transporte", listOf(2000), 2000)),
        ))
        assertTrue(tem(f, Cores.TANGERINA_ESCURA))
    }

    @Test fun `foto com o script antigo`() {
        val f = foto("3-script-antigo", GastosInventados.completo().let { g ->
            g.copy(diasMesAnterior = emptyList(), porCategoria = g.porCategoria.map { it.copy(ateHoje = null, ateOMesmoPonto = null) })
        })
        assertTrue(tem(f, Cores.TANGERINA_ESCURA))
    }

    @Test @Config(sdk = [34], qualifiers = "w320dp-h640dp-xhdpi", fontScale = 1.5f)
    fun `foto em celular estreito com letra grande`() {
        assertTrue(tem(foto("4-letra-grande", GastosInventados.completo()), Cores.TANGERINA_ESCURA))
    }
}
