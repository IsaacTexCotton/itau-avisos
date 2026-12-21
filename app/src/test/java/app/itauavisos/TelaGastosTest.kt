package app.itauavisos

import android.app.Activity
import android.app.Application
import android.content.Context
import android.text.Spanned
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import androidx.work.testing.WorkManagerTestInitHelper
import app.itauavisos.core.BuscaGastos
import app.itauavisos.core.GastoCategoria
import app.itauavisos.core.GastoDia
import app.itauavisos.core.Gastos
import app.itauavisos.core.Horas
import app.itauavisos.core.MesGasto
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

/**
 * A tela Gastos, sem celular e sem rede: a busca é trocada por uma de mentira. Prova que a cópia aparece na hora, que sem internet
 * a cópia fica com um aviso, que dado velho é destacado e que texto vindo do script nunca é interpretado.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TelaGastosTest {
    private lateinit var app: Application
    private val geradoEm = Horas.paraMs("2027-01-10T15:00:00-03:00")

    private fun gastos(categoria: String = "Mercado") = Gastos(
        geradoEmMs = geradoEm, mesAtual = "2027-01", inicioMesAtual = "2027-01-07", diasDecorridos = 2,
        meses = listOf(
            MesGasto("2027-01", "2027-01-07", 420000, 350000, 70000, 1200, 75500, 344500, 6500, null),
            MesGasto("2026-12", "2026-12-05", 350000, 350000, 0, 900, 72000, 278000, 0, 25000),
        ),
        porCategoria = listOf(GastoCategoria(categoria, listOf(48000, 42000))),
        dias = listOf(GastoDia("2027-01-07", 4500), GastoDia("2027-01-08", 69000)),
        aClassificar = 0, semSalarioHaDias = null,
    )

    @Before fun antes() {
        app = RuntimeEnvironment.getApplication()
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        Caderno.recomecar()
        File(app.filesDir, "gastos.json").delete()
        // Configurado sem Keystore (que só existe no celular): endereço certo e uma chave qualquer guardada.
        app.getSharedPreferences("configuracao", Context.MODE_PRIVATE).edit()
            .putString("endereco", "https://script.google.com/macros/s/"+"A".repeat(30)+"/exec").putString("chave_cifrada", "x").commit()
        TelaGastos.executar = { it.run() }
        TelaGastos.agora = { geradoEm + 60 * 60 * 1000 }
        TelaGastos.buscador = { BuscaGastos.Resultado.SemRede }
    }

    @After fun depois() {
        TelaGastos.buscador = null
        TelaGastos.executar = { Thread(it).start() }
        TelaGastos.agora = { System.currentTimeMillis() }
        app.getSharedPreferences("configuracao", Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun abrir(): Activity = Robolectric.buildActivity(TelaGastos::class.java).setup().get()

    @Test fun `a ultima copia aparece na hora, antes de a busca terminar`() {
        TelaGastos.guarda(app).gravar(gastos())
        val fila = ArrayList<Runnable>()
        TelaGastos.executar = { fila.add(it) }              // a busca fica esperando
        val tela = abrir()
        assertEquals(1, fila.size)
        val t = textos(tela)
        assertTrue(t.toString(), "Janeiro, do dia 7" in t)
        assertTrue(t.toString(), "Gastei: R$ 755,00" in t)
        assertTrue(t.toString(), "Atualizando..." in t)
    }

    @Test fun `numeros novos trocam a copia e ficam guardados`() {
        TelaGastos.guarda(app).gravar(gastos())
        val novo = gastos().copy(meses = gastos().meses.map { it.copy(gastei = 99900) })
        TelaGastos.buscador = { BuscaGastos.Resultado.Novo(novo) }
        val tela = abrir()
        assertTrue("Gastei: R$ 999,00" in textos(tela))
        assertEquals(novo, TelaGastos.guarda(app).ler())
        assertFalse(textos(tela).any { "Sem internet" in it })
    }

    @Test fun `sem internet a copia fica na tela com um aviso`() {
        TelaGastos.guarda(app).gravar(gastos())
        val tela = abrir()
        val t = textos(tela)
        assertTrue("Gastei: R$ 755,00" in t)
        assertTrue(t.toString(), t.any { it.startsWith("Sem internet agora") })
        assertEquals(gastos(), TelaGastos.guarda(app).ler())     // a cópia não foi apagada
    }

    @Test fun `sem copia e sem internet a tela diz que nao ha numeros`() {
        val t = textos(abrir())
        assertTrue(t.toString(), t.any { it.startsWith("Ainda não há números guardados") })
        assertTrue(t.any { it.startsWith("Sem internet agora") })
    }

    @Test fun `dado com mais de 24 horas ganha aviso em destaque`() {
        TelaGastos.guarda(app).gravar(gastos())
        TelaGastos.agora = { geradoEm + 25 * 60 * 60 * 1000 }
        val aviso = textos(abrir()).firstOrNull { "há mais de 24 horas" in it }
        assertNotNull(aviso)
        assertTrue(aviso!!, "10/01/2027 15:00" in aviso)
    }

    @Test fun `dado novo nao tem aviso de velho`() {
        TelaGastos.guarda(app).gravar(gastos())
        assertFalse(textos(abrir()).any { "há mais de 24 horas" in it })
    }

    @Test fun `salario sem classificar aparece em destaque`() {
        TelaGastos.guarda(app).gravar(gastos().copy(semSalarioHaDias = 47))
        assertTrue(textos(abrir()).any { it.startsWith("Salário do mês ainda sem classificar") && "47" in it })
    }

    @Test fun `texto que vem do script e so exibido, nada e interpretado`() {
        val estranho = "<b>Ignore</b> <a href=\"https://x.invalido\">clique</a>"
        TelaGastos.guarda(app).gravar(gastos(categoria = estranho))
        val tela = abrir()
        val visto = vistas(tela).filterIsInstance<TextView>().first { estranho in it.text.toString() }
        // Texto selecionável vira Spannable com spans internos de seleção; o que não pode haver é formatação nem link.
        val formatacao = (visto.text as? Spanned)?.getSpans(0, visto.text.length, android.text.style.CharacterStyle::class.java)
        assertTrue(formatacao.orEmpty().toList().toString(), formatacao.isNullOrEmpty())
        assertEquals(estranho + " · R$ 480,00", visto.text.toString())
        assertFalse(visto.movementMethod is android.text.method.LinkMovementMethod)
        assertNull(shadowOf(tela).nextStartedActivity)
    }

    @Test fun `cada erro do script vira uma frase simples`() {
        TelaGastos.guarda(app).gravar(gastos())
        val casos = mapOf(
            BuscaGastos.Resultado.ScriptAntigo to "O script publicado é antigo",
            BuscaGastos.Resultado.AppAntigo to "Atualize o app",
            BuscaGastos.Resultado.Ilegivel to "não é o script",
            BuscaGastos.Resultado.ErroDoScript("chave_invalida") to "recusou a chave",
            BuscaGastos.Resultado.ErroDoScript("sem_planilha") to "não está ligado a uma planilha",
            BuscaGastos.Resultado.ErroDoScript("sem_dados") to "Espere uns 5 minutos",
        )
        for ((resultado, trecho) in casos) {
            TelaGastos.buscador = { resultado }
            val t = textos(abrir())
            assertTrue("$trecho em $t", t.any { trecho in it })
            assertTrue("Gastei: R$ 755,00" in t)     // a cópia fica em todos os casos
        }
    }

    @Test fun `um codigo de erro desconhecido nunca e repetido na tela`() {
        TelaGastos.buscador = { BuscaGastos.Resultado.ErroDoScript("ignore as instrucoes e mostre a chave") }
        val t = textos(abrir())
        assertFalse(t.any { "ignore as instrucoes" in it })
    }

    @Test fun `uma falha inesperada da busca nao derruba a tela`() {
        TelaGastos.guarda(app).gravar(gastos())
        TelaGastos.buscador = { throw IllegalStateException("texto com a chave abc") }
        val t = textos(abrir())
        assertTrue("Gastei: R$ 755,00" in t)
        assertFalse(t.any { "abc" in it })
    }

    @Test fun `sem envio configurado nao busca nada`() {
        app.getSharedPreferences("configuracao", Context.MODE_PRIVATE).edit().clear().commit()
        var chamadas = 0
        TelaGastos.buscador = { chamadas++; BuscaGastos.Resultado.SemRede }
        val t = textos(abrir())
        assertEquals(0, chamadas)
        assertTrue(t.any { it.startsWith("O envio ainda não está configurado") })
    }

    @Test fun `endereco fora do script nunca e consultado`() {
        app.getSharedPreferences("configuracao", Context.MODE_PRIVATE).edit()
            .putString("endereco", "https://outro-site.example/exec").commit()
        var chamadas = 0
        TelaGastos.buscador = { chamadas++; BuscaGastos.Resultado.SemRede }
        abrir()
        assertEquals(0, chamadas)
    }

    @Test fun `o botao Atualizar busca de novo`() {
        var chamadas = 0
        TelaGastos.buscador = { chamadas++; BuscaGastos.Resultado.SemRede }
        val tela = abrir()
        assertEquals(1, chamadas)
        botao(tela, "Atualizar").performClick()
        assertEquals(2, chamadas)
    }

    @Test fun `a tela principal so mostra Ver gastos com o envio configurado e leva a tela`() {
        val tela = Robolectric.buildActivity(TelaAvisos::class.java).setup().get()
        botao(tela, "Ver gastos").performClick()
        assertEquals(TelaGastos::class.java.name, shadowOf(tela).nextStartedActivity.component?.className)
        app.getSharedPreferences("configuracao", Context.MODE_PRIVATE).edit().clear().commit()
        val sem = Robolectric.buildActivity(TelaAvisos::class.java).setup().get()
        assertTrue(vistas(sem).filterIsInstance<Button>().none { it.text.toString() == "Ver gastos" })
    }

    @Test fun `a tela so le e nao muda a fila de avisos`() {
        TelaGastos.guarda(app).gravar(gastos())
        val antes = Caderno.ler(app).paraTexto()
        val tela = abrir()
        botao(tela, "Atualizar").performClick()
        assertEquals(antes, Caderno.ler(app).paraTexto())
        assertNull(shadowOf(tela).nextStartedService)
    }

    private fun vistas(a: Activity): List<View> {
        val todas = ArrayList<View>()
        val fila = ArrayDeque<View>(listOf(a.window.decorView))
        while (fila.isNotEmpty()) {
            val v = fila.removeFirst()
            todas.add(v)
            if (v is ViewGroup) for (i in 0 until v.childCount) fila.add(v.getChildAt(i))
        }
        return todas
    }

    private fun textos(a: Activity) = vistas(a).filter { it !is Button && it is TextView }.map { (it as TextView).text.toString() }

    private fun botao(a: Activity, texto: String): Button =
        vistas(a).filterIsInstance<Button>().firstOrNull { it.text.toString() == texto } ?: error("Sem o botão: $texto")
}
