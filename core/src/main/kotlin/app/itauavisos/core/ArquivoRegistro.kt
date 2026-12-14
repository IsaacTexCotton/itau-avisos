package app.itauavisos.core

import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Acesso ao registro com trava: lê, muda e grava numa só operação. */
interface GuardaRegistro {
    fun <T> mudar(acao: (RegistroAvisos) -> T): T
    fun ler(): RegistroAvisos
}

/** Registro num arquivo privado. A gravação é atômica: ou fica o arquivo antigo inteiro, ou o novo inteiro. */
class ArquivoRegistro(private val arquivo: File, private val apelido: ApelidoDoFinal? = null) : GuardaRegistro {
    private val trava = Any()

    override fun ler(): RegistroAvisos = synchronized(trava) {
        if (arquivo.exists()) RegistroAvisos.deTexto(arquivo.readText(Charsets.UTF_8), apelido = apelido) else RegistroAvisos()
    }

    override fun <T> mudar(acao: (RegistroAvisos) -> T): T = synchronized(trava) {
        val r = ler()
        val resultado = acao(r)
        gravar(r.paraTexto())
        resultado
    }

    private fun gravar(texto: String) {
        val tmp = File(arquivo.parentFile, arquivo.name + ".tmp")
        FileOutputStream(tmp).use { out ->
            out.write(texto.toByteArray(Charsets.UTF_8))
            out.fd.sync()
        }
        Files.move(tmp.toPath(), arquivo.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }
}

/** Registro só na memória, para testes. */
class RegistroNaMemoria(val registro: RegistroAvisos = RegistroAvisos()) : GuardaRegistro {
    override fun ler(): RegistroAvisos = registro
    override fun <T> mudar(acao: (RegistroAvisos) -> T): T = synchronized(this) { acao(registro) }
}
