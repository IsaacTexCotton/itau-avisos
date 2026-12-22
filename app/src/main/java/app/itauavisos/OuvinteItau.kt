package app.itauavisos

import android.app.Notification
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import app.itauavisos.core.FiltroItau
import app.itauavisos.core.FormatoNotificacao
import app.itauavisos.core.MontadorDeAviso
import app.itauavisos.core.NotificacaoLida
import app.itauavisos.core.Recepcao
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Recebe do Android as notificações. Só os avisos do Itaú são lidos;
 * de qualquer outro app nada é aberto nem guardado.
 *
 * A gravação (arquivo com fsync) não roda na thread principal: o que o Android entrega é copiado aqui, na hora, e a
 * gravação vai para um executor de uma thread só, que mantém a ordem de chegada.
 */
class OuvinteItau : NotificationListenerService() {
    private val filtro = FiltroItau()
    private val montador = MontadorDeAviso(filtro, ApelidoKeystore)
    private val gravador = Executors.newSingleThreadExecutor { r -> Thread(r, NOME_THREAD) }

    /** Nome da thread da última gravação. Só para os testes provarem que não foi a principal. */
    @Volatile internal var threadDaUltimaGravacao: String = ""

    override fun onListenerConnected() {
        super.onListenerConnected()
        conectado = true
        Caderno.anotarConexao(this, System.currentTimeMillis())
        IconeFixo.garantir(this)
        VigiaLeitura.agendar(this)
        instancia = this
        relerBarra()
    }

    /**
     * Releitura da barra: pega o que chegou enquanto o app estava parado e, depois do toque em "Usar este app como o Itaú"
     * (R-4), a notificação que causou o alerta e ainda está lá. Nada é contado de novo (aoVivo = false).
     */
    internal fun relerBarra() {
        val ativas = try { activeNotifications } catch (e: SecurityException) { null }
        // Um pedido de envio só no fim, e não um por aviso relido.
        ativas?.forEach { if (!verAutoteste(it.packageName, it.tag, it.notification?.extras)) tratar(it, aoVivo = false) }
        // Depois das gravações da releitura (mesma fila).
        gravador.execute {
            executar {
                Envio.garantirSinalDeVida(this)
                acompanharGastos()
                Envio.pedirSeFalta(this)
            }
        }
    }

    override fun onListenerDisconnected() {
        conectado = false
        if (instancia === this) instancia = null
        Caderno.guarda(this).mudar { it.anotarQueda(System.currentTimeMillis()) }
        // Pede para religar na hora; se não der, o vigia tenta de novo em até 15 minutos.
        VigiaLeitura.pedirReligar(this)
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        // A notificação de autoteste do próprio app: anota que a leitura viu e para aqui.
        if (verAutoteste(sbn.packageName, sbn.tag, sbn.notification?.extras)) return
        tratar(sbn, aoVivo = true)
    }

    /** True se é a notificação de autoteste do app. A anotação no arquivo vai para o gravador, como as outras gravações. */
    internal fun verAutoteste(pacote: String?, tag: String?, extras: Bundle?): Boolean =
        AutotesteDiario.visto(this, pacote, tag, extras) { anotar ->
            gravador.execute {
                executar {
                    threadDaUltimaGravacao = Thread.currentThread().name
                    anotar()
                }
            }
        }

    override fun onDestroy() {
        // Termina o que já está na fila de gravação; não aceita mais nada.
        gravador.shutdown()
        super.onDestroy()
    }

    /** Copia o que importa da notificação (rápido, sem arquivo) e entrega a gravação ao executor. */
    private fun tratar(sbn: StatusBarNotification, aoVivo: Boolean) {
        val pacote = sbn.packageName ?: return
        tratarNotificacao(pacote, sbn.key, sbn.notification ?: return, sbn.postTime, aoVivo)
    }

    /** O mesmo caminho de [tratar], sem o StatusBarNotification (que o Android não deixa criar nos testes). */
    internal fun tratarNotificacao(pacote: String, chave: String, n: Notification, postagemMs: Long, aoVivo: Boolean) {
        val chegouEm = System.currentTimeMillis()
        val posta = postagemMs.takeIf { it > 0 }
        if (filtro.pareceItau(pacote)) {
            // Pacote com "itau" no nome que não é o esperado. Sem o toque do Isaac só o NOME é guardado (os extras nem são
            // abertos: a leitura abaixo só roda dentro da transação, depois de conferir a confirmação no arquivo).
            gravador.execute {
                executar {
                    threadDaUltimaGravacao = Thread.currentThread().name
                    val efeito = Recepcao.receberDeParecido(
                        Caderno.guarda(this), pacote, { p -> montadorDe(p) }, { leituraDe(chave, pacote, n, chegouEm, posta) }, chegouEm, aoVivo,
                    )
                    cumprir(efeito)
                }
            }
            return
        }
        if (pacote != FiltroItau.PACOTE_ITAU) return
        // C1: só o jeito da notificação (estilo, nomes das chaves, resumo, canal); nunca título, texto ou valores.
        val leitura = leituraDe(chave, pacote, n, chegouEm, posta)
        gravador.execute {
            executar {
                threadDaUltimaGravacao = Thread.currentThread().name
                cumprir(Recepcao.receber(Caderno.guarda(this), montador, leitura, chegouEm, aoVivo))
            }
        }
    }

    /** Copia da notificação o que importa (rápido, sem arquivo). Sem extras, a leitura vem sem notificação lida. */
    private fun leituraDe(chave: String, pacote: String, n: Notification, chegouEm: Long, postagemMs: Long?): Recepcao.Leitura {
        val extras = n.extras
        return Recepcao.Leitura(extras?.let { lidaDe(chave, pacote, n, it, chegouEm, postagemMs) }, formatoDe(n))
    }

    /** O que a [Recepcao] mandou fazer. */
    private fun cumprir(efeito: Recepcao.Efeito) {
        when (efeito) {
            Recepcao.Efeito.PEDIR_ENVIO -> {
                // Antes do envio: a categoria de um lugar conhecido vai na mesma viagem.
                acompanharGastos()
                Envio.pedir(this)
                WidgetTela.atualizar(this)
            }
            Recepcao.Efeito.AVISAR_PACOTE_PARECIDO -> ConferirAjustes.avisarPacoteParecido(this)
            Recepcao.Efeito.NADA -> Unit
        }
    }

    /** Passa os avisos novos para o caderno das categorias e pergunta o que o app não sabe. Nunca atrapalha a leitura nem o envio. */
    private fun acompanharGastos() {
        try {
            Perguntas.perguntar(this, Livro.acompanhar(this))
        } catch (e: Exception) {
            runCatching { Livro.guarda(this).mudar { it.anotarErro("acompanhar_" + (e::class.simpleName ?: "erro")) } }
        }
    }

    /** O montador do Itaú esperado, ou um que também aceita o pacote que o Isaac confirmou. */
    private fun montadorDe(pacote: String): MontadorDeAviso =
        if (pacote == FiltroItau.PACOTE_ITAU) montador
        else MontadorDeAviso(FiltroItau(setOf(FiltroItau.PACOTE_ITAU, pacote)), ApelidoKeystore)

    /**
     * Só para os testes (e a variante de emulador): põe uma leitura já pronta na fila de gravação, na ordem de chegada.
     * [lida] é null quando a notificação veio sem extras.
     */
    internal fun receber(lida: NotificacaoLida?, formato: FormatoNotificacao, aoVivo: Boolean = true) {
        val chegouEm = System.currentTimeMillis()
        gravador.execute {
            executar {
                threadDaUltimaGravacao = Thread.currentThread().name
                cumprir(Recepcao.receber(Caderno.guarda(this), montador, Recepcao.Leitura(lida, formato), chegouEm, aoVivo))
            }
        }
    }

    /** Uma falha numa gravação não derruba o app nem as gravações seguintes: fica só o código do erro. */
    private fun executar(acao: () -> Unit) {
        try {
            acao()
        } catch (e: Exception) {
            runCatching {
                Caderno.guarda(this).mudar { it.anotarErro("gravacao_" + (e::class.simpleName ?: "erro"), System.currentTimeMillis()) }
            }
        }
    }

    /** Só para os testes: espera as gravações que já estão na fila. */
    internal fun aguardarGravacoes() {
        gravador.submit {}.get(30, TimeUnit.SECONDS)
    }

    companion object {
        private const val NOME_THREAD = "gravador-avisos"

        /**
         * Copia da notificação os campos que podem ter o texto. O Itaú pode usar texto simples, texto grande, lista de
         * linhas ou mensagens; só o que existir é copiado, e a escolha entre eles é de [app.itauavisos.core.TextoAviso].
         */
        internal fun lidaDe(chave: String, pacote: String, n: Notification, extras: Bundle, chegadaMs: Long, postagemMs: Long?) =
            NotificacaoLida(
                chave = chave,
                pacote = pacote,
                ehResumoDeGrupo = (n.flags and Notification.FLAG_GROUP_SUMMARY) != 0,
                horaItauMs = n.`when`.takeIf { it > 0 },
                horaChegadaMs = chegadaMs,
                titulo = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
                textoCurto = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString(),
                textoExpandido = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString(),
                horaPostagemMs = postagemMs,
                linhas = runCatching { extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.map { it?.toString().orEmpty() } }
                    .getOrNull().orEmpty(),
                mensagens = mensagensDe(extras),
                subtexto = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString(),
                textoResumo = extras.getCharSequence(Notification.EXTRA_SUMMARY_TEXT)?.toString(),
            )

        @Suppress("DEPRECATION")
        private fun mensagensDe(extras: Bundle): List<String> = runCatching {
            extras.getParcelableArray(Notification.EXTRA_MESSAGES)
                ?.mapNotNull { (it as? Bundle)?.getCharSequence("text")?.toString() }
        }.getOrNull().orEmpty()

        /** O formato da notificação, sem nenhum conteúdo: só nomes de chaves, o estilo e o canal. */
        internal fun formatoDe(n: Notification): FormatoNotificacao {
            val extras = n.extras
            return FormatoNotificacao.de(
                template = extras?.getString(Notification.EXTRA_TEMPLATE),
                chaves = extras?.keySet().orEmpty(),
                resumoDeGrupo = (n.flags and Notification.FLAG_GROUP_SUMMARY) != 0,
                canal = n.channelId,
            )
        }

        /** Se a leitura está conectada neste processo. Some quando o Android encerra o app. */
        @Volatile var conectado = false

        /** O serviço conectado agora, para a tela pedir a releitura da barra depois do toque de confirmar (R-4). */
        @Volatile private var instancia: OuvinteItau? = null

        /** Relê a barra se a leitura está conectada. Se não está, ela relê sozinha ao conectar. Devolve true se pediu. */
        fun pedirReleituraDaBarra(): Boolean {
            val ouvinte = instancia ?: return false
            ouvinte.relerBarra()
            return true
        }
    }
}
