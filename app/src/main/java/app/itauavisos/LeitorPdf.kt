package app.itauavisos

import android.content.Context
import app.itauavisos.core.Letra
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import java.io.IOException
import java.io.StringWriter
import java.text.Normalizer

/**
 * Tira as letras de um PDF, com a posição de cada uma. Tudo na memória: nada do arquivo é gravado, enviado ou escrito no log. Quem
 * entende o que está escrito é o [app.itauavisos.core.LeitorExtrato].
 */
internal object LeitorPdf {
    class ComSenha : IOException("PDF com senha")

    private const val PAGINAS_MAXIMO = 300

    fun preparar(ctx: Context) {
        if (!PDFBoxResourceLoader.isReady()) PDFBoxResourceLoader.init(ctx.applicationContext)
    }

    /** Lança [ComSenha] ou [IOException] quando não dá para abrir. */
    fun letras(ctx: Context, pdf: ByteArray): List<Letra> {
        preparar(ctx)
        val doc = try {
            PDDocument.load(pdf, "", null, null, MemoryUsageSetting.setupMainMemoryOnly())
        } catch (e: InvalidPasswordException) {
            throw ComSenha()
        }
        return doc.use { d ->
            if (d.numberOfPages > PAGINAS_MAXIMO) throw IOException("PDF com páginas demais")
            Coletor().apply { writeText(d, StringWriter()) }.emPe()
        }
    }

    private class Coletor : PDFTextStripper() {
        private val achadas = ArrayList<Pair<Float, Letra>>()

        override fun processTextPosition(t: TextPosition) {
            val texto = Normalizer.normalize(t.unicode ?: return, Normalizer.Form.NFKC)
            if (texto.isBlank()) return
            val tamanho = t.fontSizeInPt.takeIf { it > 0f } ?: t.heightDir
            achadas.add(t.dir to Letra(texto, currentPageNo, t.xDirAdj, t.yDirAdj, t.widthDirAdj, tamanho))
        }

        /** Só o texto no sentido da maioria: uma marca d'água de lado se misturaria às linhas. */
        fun emPe(): List<Letra> {
            val sentido = achadas.groupingBy { it.first }.eachCount().maxByOrNull { it.value }?.key
            return achadas.filter { it.first == sentido }.map { it.second }
        }
    }
}
