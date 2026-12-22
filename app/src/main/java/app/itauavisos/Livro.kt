package app.itauavisos

import android.content.Context
import app.itauavisos.core.ArquivoLivro
import app.itauavisos.core.Gasto
import app.itauavisos.core.GuardaLivro
import app.itauavisos.core.Horas
import app.itauavisos.core.LivroCategorias
import java.io.File

/**
 * O caderno das categorias, em arquivo privado do app e fora do backup, separado do arquivo dos avisos. Um único objeto para o
 * app todo, para que a leitura, a notificação, as telas e o envio usem a mesma trava.
 */
object Livro {
    private const val ARQUIVO = "categorias.txt"

    @Volatile private var guarda: ArquivoLivro? = null

    fun guarda(ctx: Context): GuardaLivro =
        guarda ?: synchronized(this) {
            guarda ?: ArquivoLivro(File(ctx.applicationContext.filesDir, ARQUIVO)).also { guarda = it }
        }

    /** Só para os testes do app: cada teste tem a sua pasta de arquivos. */
    internal fun recomecar() = synchronized(this) { guarda = null }

    fun ler(ctx: Context): LivroCategorias = guarda(ctx).ler()

    /**
     * Passa para o caderno os avisos que ainda não estão nele e devolve os gastos que acabaram de entrar. Começa no dia em que
     * esta versão foi instalada, ou no primeiro gasto que a planilha já tem, se ele for mais antigo.
     */
    fun acompanhar(ctx: Context, agoraMs: Long = System.currentTimeMillis()): List<Gasto> {
        val avisos = Caderno.ler(ctx).lista
        val primeiro = TelaGastos.guarda(ctx).ler()?.primeiroGasto?.let { runCatching { Horas.inicioDoDia(it) }.getOrNull() }
        return guarda(ctx).mudar { livro ->
            val estreia = livro.inicioMs == 0L
            livro.comecarEm(Horas.inicioDoDia(agoraMs))
            primeiro?.let { livro.comecarEm(it) }
            val novos = livro.acompanhar(avisos, agoraMs)
            // Na estreia entram os avisos que já estavam guardados: eles vão para os cards, sem encher a barra.
            if (estreia) emptyList() else novos
        }
    }

    fun quantosEsperam(ctx: Context): Int = ler(ctx).pendentes.size
    fun temParaEnviar(ctx: Context): Boolean = ler(ctx).paraEnviar(1).isNotEmpty()
}
