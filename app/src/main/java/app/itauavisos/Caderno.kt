package app.itauavisos

import android.content.Context
import app.itauavisos.core.ArquivoRegistro
import app.itauavisos.core.Aviso
import app.itauavisos.core.FormatoNotificacao
import app.itauavisos.core.GuardaRegistro
import app.itauavisos.core.MontadorDeAviso
import app.itauavisos.core.RegistroAvisos
import java.io.File

/**
 * Arquivo privado do app com os avisos e a fila de entrega. Só este app consegue abrir.
 * Um único objeto para o app todo, para que o serviço de leitura, o envio e a tela usem a mesma trava.
 */
object Caderno {
    private const val ARQUIVO = "avisos.txt"

    @Volatile private var guarda: ArquivoRegistro? = null

    fun guarda(ctx: Context): GuardaRegistro =
        guarda ?: synchronized(this) {
            guarda ?: ArquivoRegistro(File(ctx.applicationContext.filesDir, ARQUIVO), ApelidoKeystore).also { guarda = it }
        }

    /** Só para os testes do app: cada teste tem a sua pasta de arquivos. */
    internal fun recomecar() = synchronized(this) { guarda = null }

    fun ler(ctx: Context): RegistroAvisos = guarda(ctx).ler()

    /** Devolve true se o aviso era novo. */
    fun guardar(ctx: Context, aviso: Aviso, valorAlterado: Boolean = false, aoVivo: Boolean = false): Boolean =
        guarda(ctx).mudar { it.guardar(aviso, valorAlterado, aoVivo) }
    fun anotarFunil(ctx: Context, motivo: MontadorDeAviso.Resultado) = guarda(ctx).mudar { it.anotarFunil(motivo) }
    fun anotarDescartadoSeguranca(ctx: Context) = guarda(ctx).mudar { it.anotarDescartadoSeguranca() }
    fun anotarFormato(ctx: Context, formato: FormatoNotificacao, agoraMs: Long) = guarda(ctx).mudar { it.anotarFormato(formato, agoraMs) }
    /** Devolve true se o pacote parecido ainda não era conhecido. */
    fun anotarPacoteParecido(ctx: Context, pacote: String): Boolean = guarda(ctx).mudar { it.anotarPacoteParecido(pacote) }
    /** O toque do Isaac em "Usar este app como o Itaú". Devolve true se passou a valer. */
    fun confirmarPacote(ctx: Context, pacote: String): Boolean = guarda(ctx).mudar { it.confirmarPacote(pacote) }
    fun anotarConexao(ctx: Context, ms: Long) = guarda(ctx).mudar { it.anotarConexao(ms) }
    fun liberarEnvio(ctx: Context) = guarda(ctx).mudar { it.liberar(); it.limparErro() }
}
