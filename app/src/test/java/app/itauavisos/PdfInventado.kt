package app.itauavisos

import android.content.Context
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import java.io.ByteArrayOutputStream

/** Extrato inventado em PDF, montado na hora do teste. Cada linha: data, tipo, descrição, valor e saldo. */
internal object PdfInventado {
    private val COLUNAS = listOf(40f, 110f, 260f, 440f, 510f)
    private val CABECALHO = listOf("Data", "Lançamentos", "Descrição", "Valor (R$)", "Saldo (R$)")

    /** [senha]: a de abrir; vazia protege só contra edição. */
    fun comLinhas(ctx: Context, linhas: List<List<String>>, senha: String? = null): ByteArray = PDDocument().use { doc ->
        LeitorPdf.preparar(ctx)
        val pagina = PDPage().also { doc.addPage(it) }
        if (linhas.isNotEmpty()) PDPageContentStream(doc, pagina).use { c ->
            var y = 740f
            fun escrever(partes: List<String>) {
                partes.forEachIndexed { i, t ->
                    if (t.isNotEmpty()) { c.beginText(); c.setFont(PDType1Font.HELVETICA, 9f); c.newLineAtOffset(COLUNAS[i], y); c.showText(t); c.endText() }
                }
                y -= 20f
            }
            escrever(listOf("extrato conta corrente")); escrever(listOf("Lançamentos")); escrever(CABECALHO)
            linhas.forEach { escrever(it) }
        }
        if (senha != null) doc.protect(StandardProtectionPolicy("dono", senha, AccessPermission()).apply { encryptionKeyLength = 128; isPreferAES = true })
        ByteArrayOutputStream().also { doc.save(it) }.toByteArray()
    }
}
