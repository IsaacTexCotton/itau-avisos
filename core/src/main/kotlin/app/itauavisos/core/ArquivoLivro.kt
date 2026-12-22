package app.itauavisos.core

import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Acesso ao caderno das categorias com trava: lê, muda e grava numa só operação. */
interface GuardaLivro {
    fun <T> mudar(acao: (LivroCategorias) -> T): T
    fun ler(): LivroCategorias
}

/**
 * O caderno num arquivo privado do app, separado do arquivo dos avisos: um problema aqui nunca atrapalha a leitura nem o envio.
 * A gravação é atômica: ou fica o arquivo antigo inteiro, ou o novo inteiro.
 */
class ArquivoLivro(private val arquivo: File) : GuardaLivro {
    private val trava = Any()

    override fun ler(): LivroCategorias = synchronized(trava) { LivroCategorias.deTexto(textoAtual().orEmpty()) }

    override fun <T> mudar(acao: (LivroCategorias) -> T): T = synchronized(trava) {
        val antes = textoAtual()
        val livro = LivroCategorias.deTexto(antes.orEmpty())
        val resultado = acao(livro)
        val depois = livro.paraTexto()
        if (depois != antes) gravar(depois)
        resultado
    }

    private fun textoAtual(): String? = if (arquivo.exists()) arquivo.readText(Charsets.UTF_8) else null

    private fun gravar(texto: String) {
        val tmp = File(arquivo.parentFile, arquivo.name + ".tmp")
        FileOutputStream(tmp).use { out ->
            out.write(texto.toByteArray(Charsets.UTF_8))
            out.fd.sync()
        }
        Files.move(tmp.toPath(), arquivo.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }
}

/** Caderno só na memória, para testes. */
class LivroNaMemoria(val livro: LivroCategorias = LivroCategorias()) : GuardaLivro {
    override fun ler(): LivroCategorias = livro
    override fun <T> mudar(acao: (LivroCategorias) -> T): T = synchronized(this) { acao(livro) }
}
