package app.itauavisos.core

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Envia o pedido por HTTPS com POST. O Google responde com um redirecionamento (302) para outro
 * endereço, que o OkHttp segue com GET, como o Apps Script espera; a resposta do script vem nesse GET.
 */
class TransporteOkHttp(
    private val endereco: String,
    private val cliente: OkHttpClient = clientePadrao(),
) : Transporte {

    override fun enviar(corpo: String): String {
        val pedido = Request.Builder()
            .url(endereco)
            .post(corpo.toRequestBody(TIPO_JSON))
            .build()
        cliente.newCall(pedido).execute().use { resp ->
            if (resp.code != 200) throw IOException("HTTP ${resp.code}")
            return resp.body?.string().orEmpty()
        }
    }

    companion object {
        private val TIPO_JSON = "application/json; charset=utf-8".toMediaType()

        fun clientePadrao(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .callTimeout(150, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(false) // nunca trocar de https para http
            .build()
    }
}
