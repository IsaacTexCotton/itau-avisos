package app.itauavisos.core

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * A última cópia do resumo dos gastos, num arquivo privado do app (fora do backup, fora dos logs e do diagnóstico), para a tela
 * abrir na hora e funcionar sem internet. A gravação é atômica: ou fica a cópia antiga inteira, ou a nova inteira.
 * Arquivo ausente, cortado ou fora do formato é ignorado: o app segue sem cópia e a próxima busca conserta.
 */
class GuardaGastos(private val arquivo: File) {
    private companion object {
        /**
         * Uma trava só para todos os objetos: a tela cria um [GuardaGastos] novo a cada uso (e pode ser recriada, por exemplo ao girar
         * o celular, com uma busca ainda em andamento). Com uma trava por objeto, duas gravações usariam o mesmo arquivo temporário ao mesmo tempo.
         */
        val trava = Any()
    }

    fun ler(): Gastos? = synchronized(trava) {
        val texto = try {
            if (arquivo.exists()) arquivo.readText(Charsets.UTF_8) else return null
        } catch (_: IOException) {
            return null
        }
        (ContratoConsulta.lerResposta(texto) as? ContratoConsulta.Resposta.Ok)?.gastos
    }

    /** Quando a cópia foi gravada, pelo relógio do celular; 0 se não há cópia. */
    fun gravadaEm(): Long = synchronized(trava) { arquivo.lastModified() }

    /** Devolve false se não conseguiu gravar (disco cheio, pasta sumiu): a cópia anterior fica como estava. */
    fun gravar(gastos: Gastos): Boolean = synchronized(trava) {
        val tmp = File(arquivo.parentFile, arquivo.name + ".tmp")
        try {
            FileOutputStream(tmp).use { out ->
                out.write(ContratoConsulta.paraTexto(gastos).toByteArray(Charsets.UTF_8))
                out.fd.sync()
            }
            Files.move(tmp.toPath(), arquivo.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            true
        } catch (_: IOException) {
            tmp.delete()
            false
        }
    }
}
