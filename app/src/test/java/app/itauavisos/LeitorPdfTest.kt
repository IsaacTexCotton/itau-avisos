package app.itauavisos

import app.itauavisos.core.Extrato
import app.itauavisos.core.ConferenciaExtrato
import app.itauavisos.core.LeitorExtrato
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.IOException

/** O PDF de verdade virando letras. Extratos inventados (ferramentas/extrato-inventado.py). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LeitorPdfTest {
    private val app = RuntimeEnvironment.getApplication()
    private fun inventado() = javaClass.getResourceAsStream("/extrato-inventado.pdf")!!.readBytes()
    private fun lido(pdf: ByteArray): Extrato = (LeitorExtrato.ler(LeitorPdf.letras(app, pdf)) as LeitorExtrato.Resultado.Lido).extrato

    private fun pdf(senha: String? = null, vazio: Boolean = false): ByteArray =
        PdfInventado.comLinhas(app, if (vazio) emptyList() else listOf(listOf("05/12/2026", "COMPRA DÉBITO", "PADARIA EXEMPLO", "-10,00", "")), senha)

    @Test fun `le o extrato inventado inteiro, com as letras soltas e fora de ordem, em duas paginas`() {
        val e = lido(inventado())
        assertEquals(26, e.linhas.size)
        assertEquals(1, e.futuros)
        assertEquals(listOf("PADARIA EXEMPLO", "PADARIA EXEMPLO", "MARINA EXEMPLO DA SILVA", "EMPRESA EXEMPLO LTDA", "FARMÁCIA EXEMPLO"), e.linhas.take(5).map { it.descricao })
        assertEquals("ESTORNO DE COMPRA DÉBITO", e.linhas[5].tipo)
        assertEquals(emptyList<Any>(), ConferenciaExtrato.conferir(e).naoFecham)
        assertEquals(setOf("2026-12-05", "2026-12-04", "2026-12-03"), ConferenciaExtrato.conferir(e).fecham)
    }

    @Test fun `le um PDF com a fonte padrao`() = assertEquals(listOf(-1000L), lido(pdf()).linhas.map { it.centavos })

    @Test fun `PDF protegido so contra edicao abre sem senha`() = assertEquals(1, lido(pdf(senha = "")).linhas.size)

    @Test fun `PDF com senha de abrir e recusado com o motivo certo`() {
        assertThrows(LeitorPdf.ComSenha::class.java) { LeitorPdf.letras(app, pdf(senha = "segredo")) }
    }

    @Test fun `PDF sem texto e arquivo que nao e PDF`() {
        assertEquals(LeitorExtrato.Resultado.Erro(LeitorExtrato.Motivo.SEM_TEXTO), LeitorExtrato.ler(LeitorPdf.letras(app, pdf(vazio = true))))
        assertThrows(IOException::class.java) { LeitorPdf.letras(app, "isto não é um PDF".toByteArray()) }
        val cortado = inventado().let { it.copyOf(it.size / 3) }
        assertTrue(runCatching { LeitorPdf.letras(app, cortado) }.fold({ LeitorExtrato.ler(it) !is LeitorExtrato.Resultado.Lido }, { it is IOException }))
    }

    /** A fonte que não diz qual letra é cada desenho: o leitor joga a letra fora calado, e o relatório precisa contar. */
    @Test fun `conta as letras que a fonte nao traduz`() {
        LeitorPdf.preparar(app)
        val pdf = com.tom_roush.pdfbox.pdmodel.PDDocument().use { doc ->
            val pagina = com.tom_roush.pdfbox.pdmodel.PDPage().also { doc.addPage(it) }
            val fonte = com.tom_roush.pdfbox.pdmodel.font.PDType0Font.load(doc, app.resources.openRawResource(R.font.figtree_regular), false)
            com.tom_roush.pdfbox.pdmodel.PDPageContentStream(doc, pagina).use { c ->
                c.beginText(); c.setFont(com.tom_roush.pdfbox.pdmodel.font.PDType1Font.HELVETICA, 9f); c.newLineAtOffset(40f, 700f); c.showText("extrato"); c.endText()
                c.beginText(); c.setFont(fonte, 9f); c.newLineAtOffset(140f, 700f)
                @Suppress("DEPRECATION") c.appendRawCommands("<000000000000> Tj\n")       // três desenhos sem letra
                c.endText()
            }
            fonte.cosObject.removeItem(com.tom_roush.pdfbox.cos.COSName.TO_UNICODE)
            java.io.ByteArrayOutputStream().also { doc.save(it) }.toByteArray()
        }
        val lido = LeitorPdf.ler(app, pdf)
        assertEquals("extrato", lido.letras.joinToString("") { it.texto })
        assertEquals(3, lido.medidas.semTraducao)
        assertEquals(0, LeitorPdf.ler(app, pdf()).medidas.semTraducao)
    }
}
