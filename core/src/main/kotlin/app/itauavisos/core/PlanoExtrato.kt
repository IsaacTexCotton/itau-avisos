package app.itauavisos.core

import java.security.MessageDigest
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** O que o app acha de cada linha do extrato, antes de qualquer coisa entrar. */
enum class SituacaoItem {
    NOVO,
    /** O aviso do Itaú já trouxe este gasto. */
    JA_AVISADO,
    /** Um aviso tem o mesmo valor nesses dias, mas o nome ou o tipo não combina: quem decide é o Isaac. */
    PARECE,
    /** Já entrou por um extrato. */
    JA_ENTROU,
    /** Numa importação anterior, ele deixou de fora. */
    DEIXADO,
}

/** Uma linha do extrato como gasto. [fecha]: false quando a soma do dia não bate com o saldo; null quando não há como conferir. */
data class ItemExtrato(val gasto: Gasto, val situacao: SituacaoItem, val parecido: Gasto?, val fecha: Boolean?) {
    /** Como a caixa começa na tela. */
    val marcado: Boolean get() = situacao == SituacaoItem.NOVO && fecha != false
}

/**
 * O extrato comparado com o que o caderno já tem. Só lê: nada entra até [LivroCategorias.importar]. As regras de repetição estão em
 * docs/superpowers/specs/2026-12-22-extrato-pdf-design.md.
 */
class PlanoExtrato private constructor(val itens: List<ItemExtrato>, val conferido: ConferenciaExtrato.Conferido, val futuros: Int) {

    companion object {
        private const val MEIO_DIA_MS = 12 * 3_600_000L
        private const val TAMANHO_QUEM = 60
        /** A compra no débito pode cair no extrato só no próximo dia útil. */
        private const val DIAS_COMPRA = 4L
        private const val DIAS_OUTROS = 2L
        private const val LETRAS_DE_UM_NOME = 5
        private const val LETRAS_NA_CHAVE = 10
        private val reMeu = Regex("cofrinho|aplic|resgate|cdb|invest")
        private val reFatura = Regex("fatura|pagtocart|pagcartao|pagamentocartao|cartaocredito|itaucard")

        fun montar(extrato: Extrato, livro: LivroCategorias, agoraMs: Long): PlanoExtrato {
            val vezes = HashMap<String, Int>()
            val gastos = extrato.linhas.map { gasto(it, agoraMs, vezes) }
            val conferido = ConferenciaExtrato.conferir(extrato)
            // A linha que já entrou continua dona do aviso dela; só a que virou gasto próprio não tem aviso.
            val pares = casar(gastos.filter { livro.gasto(it.id) == null }, livro.todos)
            val itens = gastos.map { g ->
                val marca = livro.marcaDoExtrato(g.id)
                val (situacao, par) = when {
                    marca == true -> SituacaoItem.JA_ENTROU to null
                    g.id in pares -> pares.getValue(g.id)
                    marca == false -> SituacaoItem.DEIXADO to null
                    else -> SituacaoItem.NOVO to null
                }
                val dia = Horas.dia(g.ms)
                val fecha = if (dia in conferido.fecham) true else if (conferido.naoFecham.any { dia in it.de..it.ate }) false else null
                ItemExtrato(g, situacao, par, fecha)
            }
            return PlanoExtrato(itens, conferido, extrato.futuros)
        }

        // ---------- linha do extrato em gasto ----------

        private fun gasto(l: LinhaExtrato, agoraMs: Long, vezes: MutableMap<String, Int>): Gasto {
            val tipo = junto(l.tipo)
            val saiu = l.centavos < 0
            val especie = when {
                "estorno" in tipo && !saiu -> Especie.ESTORNO
                "pix" in tipo -> if (saiu) Especie.PIX_ENVIADO else Especie.PIX_RECEBIDO
                "compra" in tipo && saiu -> Especie.COMPRA
                else -> Especie.OUTRO
            }
            val categoria = when {
                especie != Especie.OUTRO -> ""
                tipo.startsWith("rend") && !saiu -> Categorias.OUTRAS_ENTRADAS
                reMeu.containsMatchIn(tipo) || (saiu && reFatura.containsMatchIn(tipo)) -> Categorias.E_MEU
                else -> ""
            }
            // A mesma linha tem sempre o mesmo código; a vez separa duas compras iguais no mesmo dia. Do nome vale só o começo: noutro
            // extrato a página vira noutro lugar, e uma descrição de duas linhas pode sair cortada.
            val chave = listOf(l.dia, l.centavos, tipo, junto(l.descricao).take(LETRAS_NA_CHAVE)).joinToString("|")
            val vez = (vezes[chave] ?: 0) + 1
            vezes[chave] = vez
            val quem = if (especie == Especie.OUTRO) listOf(l.tipo, l.descricao).filter { it.isNotEmpty() }.joinToString(": ") else l.descricao
            return Gasto(
                id = sha256("extrato|$chave|$vez"), ms = minOf(Horas.inicioDoDia(l.dia) + MEIO_DIA_MS, agoraMs), especie = especie,
                sinal = if (saiu) ResumoAviso.Sinal.SAIDA else ResumoAviso.Sinal.ENTRADA, centavos = kotlin.math.abs(l.centavos),
                quem = quem.take(TAMANHO_QUEM), categoria = categoria, origem = if (categoria.isEmpty()) Origem.NINGUEM else Origem.APP,
                importadoMs = agoraMs,
            )
        }

        private fun junto(t: String) = LeituraAviso.normalizar(t).replace(" ", "")

        private fun sha256(t: String) =
            MessageDigest.getInstance("SHA-256").digest(t.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

        // ---------- extrato e avisos ----------

        /** Cada aviso casa com uma linha só. Primeiro os do mesmo dia, depois os de 1 dia antes, e assim por diante; por fim, os parecidos. */
        private fun casar(linhas: List<Gasto>, doLivro: List<Gasto>): Map<String, Pair<SituacaoItem, Gasto>> {
            val avisos = doLivro.filter { it.importadoMs == 0L && it.parcelas == 1 }
            val usados = HashSet<String>()
            val pares = HashMap<String, Pair<SituacaoItem, Gasto>>()
            for (certo in listOf(true, false)) for (dias in 0..DIAS_COMPRA) for (l in linhas) {
                if (l.id in pares || dias > if (l.especie == Especie.COMPRA) DIAS_COMPRA else DIAS_OUTROS) continue
                val a = avisos.firstOrNull {
                    it.id !in usados && it.centavos == l.centavos && diasAntes(it, l) == dias &&
                        (it.sinalCerto == l.sinal || it.sinalCerto == ResumoAviso.Sinal.NENHUM) &&
                        (!certo || (it.especie == l.especie && l.especie != Especie.OUTRO && nomesCombinam(it.quem, l.quem)))
                } ?: continue
                usados.add(a.id)
                pares[l.id] = (if (certo) SituacaoItem.JA_AVISADO else SituacaoItem.PARECE) to a
            }
            return pares
        }

        private fun diasAntes(aviso: Gasto, linha: Gasto) =
            ChronoUnit.DAYS.between(LocalDate.parse(Horas.dia(aviso.ms)), LocalDate.parse(Horas.dia(linha.ms)))

        /** O extrato corta e abrevia: basta o nome mais curto caber no outro, palavra por palavra. Sem nome de um dos lados, combina. */
        internal fun nomesCombinam(a: String, b: String): Boolean {
            val pa = palavras(a)
            val pb = palavras(b)
            if (pa.isEmpty() || pb.isEmpty()) return true
            val ja = pa.joinToString("")
            val jb = pb.joinToString("")
            if (minOf(ja.length, jb.length) >= LETRAS_DE_UM_NOME && (ja.startsWith(jb) || jb.startsWith(ja))) return true
            return (pa.size <= pb.size && cabe(pa, pb)) || (pb.size <= pa.size && cabe(pb, pa))
        }

        private fun palavras(t: String) = LeituraAviso.normalizar(t).split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }

        private fun cabe(curto: List<String>, longo: List<String>): Boolean = curto.withIndex().all { (i, p) ->
            longo.any { it == p || (i == curto.lastIndex && it.startsWith(p)) }
        }
    }
}
