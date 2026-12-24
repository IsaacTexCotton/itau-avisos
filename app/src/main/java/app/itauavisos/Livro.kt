package app.itauavisos

import android.content.Context
import app.itauavisos.core.ArquivoLivro
import app.itauavisos.core.Gasto
import app.itauavisos.core.GuardaLivro
import app.itauavisos.core.Horas
import app.itauavisos.core.LivroCategorias
import app.itauavisos.core.ResumoApagar
import java.io.File
import java.io.IOException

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
            livro.reverRegras()
            val novos = livro.acompanhar(avisos, agoraMs)
            livro.limpar(agoraMs)
            // Na estreia entram os avisos que já estavam guardados: eles vão para os cards, sem encher a barra.
            if (estreia) emptyList() else novos
        }.also { esquecerAvisos(ctx, agoraMs) }
    }

    /** O texto dos avisos que ele apagou, vencido o prazo do Desfazer, também sai do arquivo dos avisos. */
    private fun esquecerAvisos(ctx: Context, agoraMs: Long) {
        val codigos = ler(ctx).apagadosDeVez()
        if (codigos.isNotEmpty()) Caderno.guarda(ctx).mudar { it.esquecerEntregues(codigos, agoraMs) }
    }

    // ---------- apagar o histórico ----------

    /** O que sairia, sem mexer em nada: a tela mostra a quantidade antes de ele confirmar. Null se não há nada. */
    fun ensaiarApagar(ctx: Context, tudo: Boolean, agoraMs: Long): ResumoApagar? =
        LivroCategorias.deTexto(ler(ctx).paraTexto()).apagar(tudo, avisos = Caderno.ler(ctx).lista, agoraMs = agoraMs)

    fun apagar(ctx: Context, tudo: Boolean, lugares: Boolean, agoraMs: Long): ResumoApagar? {
        val avisos = Caderno.ler(ctx).lista
        return guarda(ctx).mudar { it.apagar(tudo, lugares, avisos, agoraMs) }.also { espalhar(ctx) }
    }

    fun desfazerApagar(ctx: Context, agoraMs: Long): Int = guarda(ctx).mudar { it.desfazerApagar(agoraMs) }.also { espalhar(ctx) }

    fun apagarDeVez(ctx: Context, agoraMs: Long) {
        guarda(ctx).mudar { it.apagarDeVez() }
        esquecerAvisos(ctx, agoraMs)
    }

    /** O script, a barra de notificações e o widget também mostram gastos. */
    private fun espalhar(ctx: Context) {
        Envio.pedirSeFalta(ctx)
        Perguntas.arrumar(ctx)
        WidgetTela.atualizar(ctx)
    }

    /** Para as telas: um problema no arquivo (celular sem espaço, por exemplo) nunca impede a tela de abrir. */
    fun acompanharNaTela(ctx: Context) {
        try {
            acompanhar(ctx)
        } catch (e: Exception) {
            // Os avisos continuam guardados; a próxima abertura tenta de novo.
        }
    }

    /** Uma mudança pedida numa tela. Null se o arquivo não pôde ser gravado: nada mudou, e a tela explica. */
    fun <T : Any> tentar(ctx: Context, acao: (LivroCategorias) -> T): T? =
        try { guarda(ctx).mudar(acao) } catch (e: IOException) { null }

    const val SEM_GRAVAR = "Não consegui guardar. Veja se o celular está sem espaço e tente de novo."

    fun quantosEsperam(ctx: Context): Int = ler(ctx).pendentes.size
    fun temParaEnviar(ctx: Context): Boolean = ler(ctx).paraEnviar(1).isNotEmpty()
}
