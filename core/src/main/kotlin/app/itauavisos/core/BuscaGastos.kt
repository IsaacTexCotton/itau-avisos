package app.itauavisos.core

import java.io.IOException

/**
 * Busca o resumo dos gastos no script (consulta "gastos") e diz o que aconteceu, em termos que a tela sabe explicar.
 * Usa o mesmo [Transporte] do envio, então a única saída de rede continua sendo o endereço do script. Nunca lança por causa
 * da rede ou da resposta, e o resultado nunca carrega o corpo da resposta (nada dele vai para log nem diagnóstico).
 */
class BuscaGastos(private val transporte: Transporte, private val chave: String) {

    sealed class Resultado {
        data class Novo(val gastos: Gastos) : Resultado()
        /** O script respondeu com erro. O código vem de docs/contrato.md (`chave_invalida`, `sem_planilha`, `sem_dados`...). */
        data class ErroDoScript(val codigo: String) : Resultado()
        /** Script antigo: não conhece a consulta (responde `formato_invalido`). A tela diz "atualize o script". */
        data object ScriptAntigo : Resultado()
        /** O script fala um formato mais novo que este app. A tela diz "atualize o app". */
        data object AppAntigo : Resultado()
        /** Sem internet, HTTP com erro ou tempo esgotado. */
        data object SemRede : Resultado()
        /** Não é a resposta do script (página de login do Google, JSON quebrado ou fora do formato). */
        data object Ilegivel : Resultado()
    }

    fun buscar(): Resultado {
        val corpo = try {
            transporte.enviar(ContratoConsulta.montarPedido(chave))
        } catch (_: IOException) {
            return Resultado.SemRede
        }
        return when (val r = ContratoConsulta.lerResposta(corpo)) {
            is ContratoConsulta.Resposta.Ok -> Resultado.Novo(r.gastos)
            is ContratoConsulta.Resposta.Erro -> if (r.codigo == "formato_invalido") Resultado.ScriptAntigo else Resultado.ErroDoScript(r.codigo)
            is ContratoConsulta.Resposta.FormatoDesconhecido -> Resultado.AppAntigo
            ContratoConsulta.Resposta.Ilegivel -> Resultado.Ilegivel
        }
    }
}
