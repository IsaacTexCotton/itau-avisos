package app.itauavisos

import android.content.Context
import app.itauavisos.core.Aviso
import app.itauavisos.core.RegistroAvisos
import java.io.File

/** Arquivo privado do app com os avisos lidos. Só este app consegue abrir; não vai para backup. */
object Caderno {
    private const val ARQUIVO = "avisos.txt"
    private val trava = Any()

    private fun arquivo(ctx: Context) = File(ctx.filesDir, ARQUIVO)

    fun ler(ctx: Context): RegistroAvisos = synchronized(trava) {
        val f = arquivo(ctx)
        if (f.exists()) RegistroAvisos.deTexto(f.readText(Charsets.UTF_8)) else RegistroAvisos()
    }

    /** Aplica a mudança e grava só se ela mudou algo. */
    private fun mudar(ctx: Context, acao: (RegistroAvisos) -> Boolean) = synchronized(trava) {
        val r = ler(ctx)
        if (!acao(r)) return@synchronized
        val f = arquivo(ctx)
        val tmp = File(f.parentFile, "$ARQUIVO.tmp")
        tmp.writeText(r.paraTexto(), Charsets.UTF_8)
        if (!tmp.renameTo(f)) {
            f.delete()
            tmp.renameTo(f)
        }
    }

    fun guardar(ctx: Context, aviso: Aviso) = mudar(ctx) { it.guardar(aviso) }
    fun anotarPacoteParecido(ctx: Context, pacote: String) = mudar(ctx) { it.anotarPacoteParecido(pacote) }
    fun anotarConexao(ctx: Context, ms: Long) = mudar(ctx) { it.anotarConexao(ms); true }
    fun anotarErro(ctx: Context) = mudar(ctx) { it.anotarErro(); true }
}
