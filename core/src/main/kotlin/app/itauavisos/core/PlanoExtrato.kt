package app.itauavisos.core

import java.security.MessageDigest
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs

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
class PlanoExtrato private constructor(
    val itens: List<ItemExtrato>, val conferido: ConferenciaExtrato.Conferido, val futuros: Int, val naoLidas: Int,
    /** Os dias que este extrato cobre, para a conta do Guardado. */
    val cobertura: CoberturaExtrato,
    /** O que ele diz para o Livre para gastar. */
    val paraSaldo: ExtratoParaSaldo,
) {

    companion object {
        private const val MEIO_DIA_MS = 12 * 3_600_000L
        private const val TAMANHO_QUEM = 60
        /** O que acontece num fim de semana ou feriado pode cair no extrato só no próximo dia útil. */
        private const val DIAS_DE_FOLGA = 4L
        private const val DIAS_DO_JA_PAGUEI = 5L
        private const val LETRAS_DE_UM_NOME = 5
        private const val LETRAS_NA_CHAVE = 10
        private val reMeu = Regex("cofrinho|^(saida|entrada)?aplic(acao|aut|$)|^resgate|cdb$|^invest")
        /** Só a do cartão: "fatura" sozinha pode ser a da luz ou a do telefone, que são gasto. E só a do Itaú ([ehFaturaDoItau]). */
        private val reFatura = Regex("itaucard|cartao(de)?credito|(fatura|pagto|pagamento|pag).*(cartao|cart$)")

        /** O que só muda o dinheiro de lugar. */
        internal val MUDA_DE_LUGAR = setOf("guardado", "guardada", "guardar", "retirado", "retirada", "retirar", "transf", "transferencia", "aplic", "aplicacao", "movimentacao")
        /** As outras palavras que esses tipos podem ter. Com qualquer uma fora daqui (IR, tarifa, rendimento, ou o que ninguém viu ainda), o app pergunta. */
        internal val JUNTO_DE_MUDAR = setOf(
            "dinheiro", "valor", "aut", "autom", "automat", "automatica", "automatico", "programada", "agendada", "enviada", "recebida", "interna", "entre", "contas", "conta", "para",
            "do", "da", "de", "no", "na",
        )

        fun montar(extrato: Extrato, livro: LivroCategorias, agoraMs: Long): PlanoExtrato {
            val vezes = HashMap<String, Int>()
            val hoje = Horas.dia(agoraMs)
            // A linha com data de amanhã ainda pode mudar: vem no próximo extrato.
            val (deHoje, futuras) = extrato.linhas.partition { it.dia <= hoje }
            val gastos = deHoje.map { livro.semFaturaDuvidosa(livro.lembrarCofrinho(gasto(it, agoraMs, vezes))) }
            val conferido = ConferenciaExtrato.conferir(extrato)
            val deOutroJeito = lidasDeOutroJeito(gastos, livro)
            // A linha que já entrou continua dona do aviso dela; só a que virou gasto próprio não tem aviso.
            // O Itaú não avisa o cofrinho: a linha dele não é o Pix de mesmo valor. Um Pix que ele disse ser do cofrinho ainda tem o aviso dele.
            val pares = casar(gastos.filter { (it.cofrinho != Cofrinho.SIM || it.especie != Especie.OUTRO) && !livro.temGasto(it.id) && deOutroJeito.getOrDefault(it.id, it) != null }, livro.avisosParaCasar(), livro.pagosPorForaParaCasar())
            val itens = deHoje.zip(gastos) { l, g ->
                val marca = livro.marcaDoExtrato(g.id)
                val (situacao, par) = when {
                    marca == true -> SituacaoItem.JA_ENTROU to null
                    g.id in deOutroJeito -> deOutroJeito.getValue(g.id)?.let { SituacaoItem.PARECE to it } ?: (SituacaoItem.JA_ENTROU to null)
                    g.id in pares -> pares.getValue(g.id)
                    marca == false -> SituacaoItem.DEIXADO to null
                    else -> SituacaoItem.NOVO to null
                }
                val dia = Horas.dia(g.ms)
                val fecha = when {
                    conferido.naoFecham.any { dia in it.de..it.ate } -> false
                    conferido.semCofrinho && ehAplicacao(l) -> null
                    dia in conferido.fecham -> true
                    else -> null
                }
                ItemExtrato(g, situacao, par, fecha)
            }
            return PlanoExtrato(itens, conferido, extrato.futuros + futuras.size, extrato.naoLidas, CoberturaExtrato.de(extrato, conferido, hoje), paraSaldo(extrato, conferido, deHoje, gastos, pares))
        }

        private fun paraSaldo(
            e: Extrato, conferido: ConferenciaExtrato.Conferido, linhas: List<LinhaExtrato>, gastos: List<Gasto>, pares: Map<String, Pair<SituacaoItem, Gasto>>,
        ): ExtratoParaSaldo {
            val dias = gastos.associate { it.id to Horas.dia(it.ms) }
            val (certos, parecem) = pares.entries.partition { it.value.first == SituacaoItem.JA_AVISADO }
            return ExtratoParaSaldo(
                centavos = if (e.naoLidas > 0 || conferido.semCofrinho) null else conferido.base?.plus(linhas.sumOf { it.centavos }),
                de = e.periodo?.first ?: linhas.minOfOrNull { it.dia } ?: "", ate = linhas.maxOfOrNull { it.dia } ?: "", certos = certos.associate { it.value.second.id to dias.getValue(it.key) },
                parecem = parecem.associate { it.value.second.id to ParecidoNoExtrato(it.key, dias.getValue(it.key)) },
            )
        }

        /**
         * Linhas que já entraram por um extrato lido de outro jeito: se o tipo e o nome foram separados noutro lugar, o código muda, mas o dia e
         * o valor não. Cada gasto guardado vale para uma linha só, primeiro a de mesmo nome. Se o nome não decide e há mais linhas do que gastos
         * guardados, vem o gasto junto: quem decide é o Isaac.
         */
        private fun lidasDeOutroJeito(gastos: List<Gasto>, livro: LivroCategorias): Map<String, Gasto?> {
            val doExtrato = gastos.map { it.id }.toSet()
            val sobram = livro.importados().filter { it.id !in doExtrato }.groupBy { diaEValor(it) }
            if (sobram.isEmpty()) return emptyMap()
            val achadas = HashMap<String, Gasto?>()
            // A linha com gasto próprio não disputa. A que já foi vista sem gasto próprio disputa: foi reconhecida assim da outra vez.
            for ((chave, linhas) in gastos.filter { !livro.temGasto(it.id) }.groupBy { diaEValor(it) }) {
                val antes = sobram[chave]?.toMutableList() ?: continue
                val resto = linhas.toMutableList()
                for (l in linhas) antes.firstOrNull { it.quem.isNotEmpty() && letrasDe(it.quem) == letrasDe(l.quem) }?.let { antes.remove(it); resto.remove(l); achadas[l.id] = null }
                if (antes.isEmpty()) continue
                val decide = resto.size <= antes.size
                resto.forEach { achadas[it.id] = if (decide) null else antes.first() }
            }
            return achadas
        }

        private fun diaEValor(g: Gasto) = Triple(Horas.dia(g.ms), g.centavos, g.sinal)
        private fun letrasDe(quem: String) = LeituraAviso.normalizar(quem).filter { it.isLetterOrDigit() }

        /** Cofrinho, aplicação e resgate: dinheiro que só muda de lugar. */
        internal fun ehAplicacao(l: LinhaExtrato) = reMeu.containsMatchIn(junto(l.tipo)) || "cofrinho" in junto(l.descricao)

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
            val cofrinho = MarcaDoCofrinho.de(l.tipo, l.descricao, especie, fatura = saiu && ehFaturaDoItau(l.tipo, l.descricao))
            val categoria = when {
                cofrinho == Cofrinho.SIM -> Categorias.E_MEU
                especie != Especie.OUTRO -> ""
                tipo.startsWith("rend") && !saiu -> Categorias.OUTRAS_ENTRADAS
                ehPassagem(l.tipo, l.descricao, saiu) -> Categorias.E_MEU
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
                sinal = if (saiu) ResumoAviso.Sinal.SAIDA else ResumoAviso.Sinal.ENTRADA, centavos = abs(l.centavos),
                quem = quem.take(TAMANHO_QUEM), categoria = categoria, origem = if (categoria.isEmpty()) Origem.NINGUEM else Origem.APP,
                importadoMs = agoraMs, cofrinho = cofrinho,
            )
        }

        private fun ehPassagem(tipo: String, descricao: String, saiu: Boolean) =
            reMeu.containsMatchIn(junto(tipo)) || soODaDescricaoEhCofrinho(tipo, descricao) || (saiu && ehFaturaDoItau(tipo, descricao))

        /**
         * O extrato pode trazer o cofrinho só na descrição ("DINHEIRO GUARDADO", "COFRINHOS"). Vale quando ela é só esse nome
         * (com outra palavra pode ser uma loja ou uma pessoa) e o tipo só fala em guardar, retirar, transferir ou aplicar. Em qualquer outro caso o app pergunta.
         */
        private fun soODaDescricaoEhCofrinho(tipo: String, descricao: String): Boolean {
            val p = palavras(descricao).filterNot { it.all { c -> c.isDigit() } }
            val t = palavras(tipo)
            return p.isNotEmpty() && p.all { it == "cofrinho" || it == "cofrinhos" } && t.any { it in MUDA_DE_LUGAR } && t.all { it in MUDA_DE_LUGAR || it in JUNTO_DE_MUDAR }
        }

        /** A mesma pergunta para uma linha que já está no caderno, onde o tipo e a descrição ficam juntos. */
        internal fun ehPassagem(g: Gasto) = ehPassagem(g.quem.substringBefore(": "), g.quem.substringAfter(": ", ""), g.sinal == ResumoAviso.Sinal.SAIDA)

        /** Só a parte da regra que chegou depois da 0.15.0: a linha que as versões de antes deixavam sem categoria. */
        internal fun ehCofrinhoSoPelaDescricao(g: Gasto) = g.quem.substringBefore(": ").let { tipo ->
            !reMeu.containsMatchIn(junto(tipo)) && soODaDescricaoEhCofrinho(tipo, g.quem.substringAfter(": ", ""))
        }

        /** O pagamento da fatura do cartão do Itaú, numa linha que já está no caderno. */
        internal fun ehFaturaDoItau(g: Gasto) = g.sinal == ResumoAviso.Sinal.SAIDA && ehFaturaDoItau(g.quem.substringBefore(": "), g.quem.substringAfter(": ", ""))

        /** A linha diz que a fatura é do Itaú. Sem isso, pode ser a de outro cartão. */
        internal fun dizItau(g: Gasto) = "itau" in junto(g.quem)

        /** O cartão de uma loja ou de outro banco é gasto: as compras dele não chegam por aviso. Uma palavra que não seja da fatura, e o app pergunta. */
        private fun ehFaturaDoItau(tipo: String, descricao: String): Boolean {
            if (!reFatura.containsMatchIn(junto(tipo))) return false
            val p = palavras("$tipo $descricao").filterNot { it.all { c -> c.isDigit() } }.toSet()
            // "Débito" só como débito automático da fatura: cartão de débito é compra.
            if (("deb" in p || "debito" in p) && "fatura" !in p && p.none { it.startsWith("aut") }) return false
            return PALAVRAS_DA_FATURA.containsAll(p) || (("itau" in p || "itaucard" in p) && (PALAVRAS_DA_FATURA + PALAVRAS_DO_ITAU).containsAll(p))
        }

        private val PALAVRAS_DA_FATURA =
            setOf("pagamento", "pagto", "pag", "pgto", "paga", "fatura", "cartao", "cart", "credito", "cred", "de", "do", "da", "deb", "debito", "aut", "autom", "automatico", "int")
        /** A bandeira e o tipo do cartão não dizem de que banco ele é: só valem com o nome do Itaú na linha. */
        private val PALAVRAS_DO_ITAU = setOf(
            "itau", "itaucard", "banco", "unibanco", "s", "a", "sa", "personnalite", "uniclass", "visa", "master", "mastercard", "elo", "platinum", "gold", "black", "click",
            "internacional", "final",
        )

        private fun junto(t: String) = LeituraAviso.normalizar(t).replace(" ", "")

        internal fun sha256(t: String) =
            MessageDigest.getInstance("SHA-256").digest(t.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

        // ---------- extrato e avisos ----------

        /** Cada aviso casa com uma linha só. Primeiro os do mesmo dia, depois os de 1 dia antes, e assim por diante; por fim, os parecidos. */
        private fun casar(linhas: List<Gasto>, avisos: List<Gasto>, porFora: Map<Gasto, String>): Map<String, Pair<SituacaoItem, Gasto>> {
            val usados = HashSet<String>()
            val pares = HashMap<String, Pair<SituacaoItem, Gasto>>()
            for (certo in listOf(true, false)) for (dias in 0..DIAS_DE_FOLGA) for (l in linhas) {
                if (l.id in pares) continue
                val a = avisos.firstOrNull { it.id !in usados && diasAntes(it, l) == dias && if (certo) mesmoGasto(it, l) else mesmoValor(it, l) } ?: continue
                usados.add(a.id)
                pares[l.id] = (if (certo) SituacaoItem.JA_AVISADO else SituacaoItem.PARECE) to a
            }
            // O dia do "Já paguei" é o que ele lembra: a linha pode ser de antes ou de depois. A que ele disse ser outra não volta.
            for ((p, outra) in porFora) linhas.filter {
                it.id !in pares && it.id != outra && it.sinal == ResumoAviso.Sinal.SAIDA && it.especie != Especie.COMPRA && it.centavos == p.centavos && abs(diasAntes(p, it)) <= DIAS_DO_JA_PAGUEI
            }.minByOrNull { abs(diasAntes(p, it)) }?.let { pares[it.id] = SituacaoItem.PARECE to p }
            return pares
        }

        private fun mesmoValor(aviso: Gasto, linha: Gasto) = aviso.centavos == linha.centavos && diasAntes(aviso, linha) in 0..DIAS_DE_FOLGA &&
            (aviso.sinalCerto == linha.sinal || aviso.sinalCerto == ResumoAviso.Sinal.NENHUM)

        /** O aviso e a linha do extrato contam o mesmo gasto. */
        internal fun mesmoGasto(aviso: Gasto, linha: Gasto) = mesmoValor(aviso, linha) && aviso.parcelas == 1 &&
            aviso.especie == linha.especie && linha.especie != Especie.OUTRO && nomesCombinam(aviso.quem, linha.quem)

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
