package app.itauavisos.core

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * O que o caderno guarda para o Livre para gastar (docs/superpowers/specs/2026-12-28-livre-para-gastar-design.md). Só entram aqui valores que
 * o Isaac viu (digitou, ou estavam no extrato) e as respostas dele. Nenhum total calculado é guardado: saldo, faturas e Livre são refeitos da
 * lista de gastos toda vez ([ContaLivre]), e por isso corrigir um gasto nunca deixa um número velho para trás.
 */

/** O saldo que ele viu no Itaú. Negativo quando a conta está no limite. */
data class SaldoDigitado(val centavos: Long, val ms: Long) {
    val dia: String get() = Horas.dia(ms)
}

/** O saldo do último extrato que serviu. [de]: o primeiro dia que ele cobre. [ate]: o dia da última linha. [ms]: quando entrou no app. */
data class SaldoDoExtrato(val centavos: Long, val de: String, val ate: String, val ms: Long)

/** A fatura do cartão do Itaú, digitada junto com o saldo. Vazio ([fechada] ou [aberta] null) é "não sei", nunca zero. */
data class FaturaItau(val diaQueVence: Int, val fechada: Long?, val aberta: Long?, val ms: Long) {
    val total: Long? get() = if (fechada == null || aberta == null) null else fechada + aberta
}

/** Um aviso e uma linha do extrato: [MESMO] movimento, [TALVEZ] (falta ele dizer), ou [OUTRO] (são dois). */
enum class Par { MESMO, TALVEZ, OUTRO }

/** [dia] e [ms]: a data da linha do extrato, e quando ele entrou no app. [linha]: o código dela, vazio se o app não achou nenhuma parecida. */
data class ParDoAviso(val par: Par, val dia: String, val ms: Long, val linha: String = "")

/**
 * Uma fatura de cartão de outro banco, que ele digita uma vez por mês. [total] é o que está escrito nela; [restoDe] é o código da
 * fatura cujo resto, o que faltou pagar, está dentro dele (vazio se nenhum). [cartao] é o código do cartão, não o nome. Não é um [Gasto]: não disputa linha do extrato, e só vira linha para o script no envio.
 */
data class FaturaOutra(
    val codigo: String, val cartao: String, val vence: String, val total: Long, val restoDe: String, val categoria: String, val ms: Long,
) {
    val comResto: Boolean get() = restoDe.isNotEmpty()
}

/** "Já paguei": um pagamento que nenhum aviso trouxe. [fatura] vazia: ele apagou a fatura, e o dinheiro saiu da conta mesmo assim. */
data class PagamentoPorFora(val id: String, val fatura: String, val dia: String, val centavos: Long, val saiuDaConta: Boolean, val ms: Long)

/** O que um extrato diz para o saldo. [centavos] null: ele não serve, e o app pede para digitar. [certos] e [parecem]: aviso e dia da linha. */
class ExtratoParaSaldo internal constructor(
    val centavos: Long?, val de: String, val ate: String, internal val certos: Map<String, String>, internal val parecem: Map<String, ParecidoNoExtrato>,
) {
    /** Colocar este extrato sem nenhuma linha nova ainda confere o saldo. */
    fun serve(p: PainelLivre): Boolean = p.digitado != null && centavos != null && ate >= p.conferidoEm
}

internal data class ParecidoNoExtrato(val linha: String, val dia: String)

/** Nunca muda por dentro: cada ação troca por outro, e a cópia do Desfazer é o próprio objeto. */
data class EstadoSaldo(
    val digitado: SaldoDigitado? = null,
    val extrato: SaldoDoExtrato? = null,
    /** O último extrato não deu para usar no saldo. */
    val extratoSemUso: Boolean = false,
    val itau: FaturaItau? = null,
    /** Código e nome dos cartões de outros bancos. O nome é ele quem escolhe, e trocar não muda mais nada. */
    val cartoes: Map<String, String> = emptyMap(),
    val faturas: List<FaturaOutra> = emptyList(),
    val porFora: List<PagamentoPorFora> = emptyList(),
    val pares: Map<String, ParDoAviso> = emptyMap(),
    /** Nomes (como [LivroCategorias.chaveDe]) que já pagaram fatura e cujo gasto a lista já esqueceu. */
    val nomes: Set<String> = emptySet(),
    /** Cartões que ele disse não usar mais. */
    val encerrados: Set<String> = emptySet(),
    /** O último aviso "Entrou no Limite da Conta". */
    val limiteMs: Long = 0,
) {
    fun conferir(saldo: Long, fatura: FaturaItau?, agoraMs: Long) =
        copy(digitado = SaldoDigitado(saldo, agoraMs), extrato = null, extratoSemUso = false, itau = fatura)

    /** [novos]: os que ele marcou para entrar como gasto novo, e que por isso não são o aviso parecido. */
    internal fun comExtrato(e: ExtratoParaSaldo, novos: Set<String>, agoraMs: Long): EstadoSaldo {
        // "Não está" vale para o extrato que ele olhou: o seguinte pode trazer.
        // O "Já paguei" desconta de qualquer jeito: a resposta dele fica até aparecer outra linha.
        val porForaIds = porFora.map { it.id }.toSet()
        val pares = LinkedHashMap(pares.filter { (aviso, p) -> p.par != Par.OUTRO || e.parecem[aviso]?.linha == p.linha || (aviso in porForaIds && aviso !in e.parecem) })
        e.certos.forEach { (aviso, dia) -> if (pares[aviso]?.par != Par.MESMO) pares[aviso] = ParDoAviso(Par.MESMO, dia, agoraMs) }
        e.parecem.forEach { (aviso, p) ->
            if (p.linha in novos) pares[aviso] = ParDoAviso(Par.OUTRO, p.dia, agoraMs, p.linha)
            else if (pares[aviso]?.par !in setOf(Par.MESMO, Par.OUTRO)) pares[aviso] = ParDoAviso(Par.TALVEZ, p.dia, agoraMs, p.linha)
        }
        val com = copy(pares = pares)
        val v = digitado ?: return com
        // Um extrato antigo não diz nada do saldo de agora.
        if (e.ate < v.dia || (extrato != null && e.ate < extrato.ate)) return com
        return if (e.centavos == null) com.copy(extratoSemUso = true) else com.copy(extrato = SaldoDoExtrato(e.centavos, e.de, e.ate, agoraMs), extratoSemUso = false)
    }

    /** Sem o que veio dos extratos, volta ao último saldo digitado. */
    internal fun semExtrato() = copy(extrato = null, extratoSemUso = false, pares = emptyMap())

    /** Depois do Desfazer: [antes] é o de antes do apagamento. O que ele digitou depois é o que fica. */
    internal fun devolver(antes: EstadoSaldo, tudo: Boolean): EstadoSaldo {
        val mesmoDigitado = digitado == null || digitado == antes.digitado
        val comExtrato = copy(
            extrato = extrato ?: if (mesmoDigitado) antes.extrato else null, extratoSemUso = extratoSemUso || (mesmoDigitado && extrato == null && antes.extratoSemUso),
            pares = antes.pares + pares,
        )
        if (!tudo) return comExtrato
        // Um cartão digitado de novo depois de apagar é o mesmo de antes.
        val agora = cartoes.entries.associate { (codigo, nome) -> LeituraAviso.normalizar(nome) to codigo }
        val codigoDe = antes.cartoes.mapValues { (codigo, nome) -> agora[LeituraAviso.normalizar(nome)] ?: codigo }
        val troca = faturasRepetidas(antes)
        val codigos = faturas.map { it.codigo }.toSet() + troca.keys
        val pagos = porFora.map { it.id }.toSet()
        // O mesmo "Já paguei" que ele marcou de novo.
        fun repetido(p: PagamentoPorFora) = p.fatura.isNotEmpty() && porFora.any { it.fatura == p.fatura && it.dia == p.dia && it.centavos == p.centavos }
        // A que ele digitou de novo sem a anterior no app não teve a pergunta do resto: vale a resposta de antes.
        val restos = antes.faturas.mapNotNull { f -> troca[f.codigo]?.let { it to (troca[f.restoDe] ?: f.restoDe) } }.toMap()
        val deNovo = faturas.map { f -> if (f.comResto || faturas.any { it.cartao == f.cartao && it.vence < f.vence }) f else f.copy(restoDe = restos[f.codigo].orEmpty()) }
        return comExtrato.copy(
            digitado = digitado ?: antes.digitado, itau = if (digitado == null) antes.itau else itau,
            faturas = antes.faturas.filter { it.codigo !in codigos }.map { it.copy(cartao = codigoDe[it.cartao] ?: it.cartao, restoDe = troca[it.restoDe] ?: it.restoDe) } + deNovo,
            porFora = antes.porFora.filter { it.id !in pagos }.map { it.copy(fatura = troca[it.fatura] ?: it.fatura) }.filterNot { repetido(it) } + porFora,
            cartoes = antes.cartoes.mapKeys { codigoDe.getValue(it.key) } + cartoes, nomes = antes.nomes + nomes, encerrados = antes.encerrados.map { codigoDe[it] ?: it }.toSet() - cartoes.keys + encerrados, limiteMs = maxOf(limiteMs, antes.limiteMs),
        )
    }

    /** As faturas de [antes] que ele digitou de novo depois de apagar (mesmo cartão e mesmo dia), e o código que fica no lugar do delas. */
    internal fun faturasRepetidas(antes: EstadoSaldo): Map<String, String> {
        fun chave(e: EstadoSaldo, f: FaturaOutra) = LeituraAviso.normalizar(e.cartoes[f.cartao].orEmpty()) to f.vence
        val agora = faturas.associate { chave(this, it) to it.codigo }
        return antes.faturas.mapNotNull { f -> agora[chave(antes, f)]?.takeIf { it != f.codigo }?.let { f.codigo to it } }.toMap()
    }

    /** O resto de [outra] já está dentro de [codigo], direto ou passando por outras: o contrário não pode. */
    internal fun levaResto(codigo: String, outra: String): Boolean =
        generateSequence(codigo) { c -> faturas.firstOrNull { it.codigo == c }?.restoDe?.takeIf { it.isNotEmpty() } }.take(faturas.size + 1).drop(1).any { it == outra }

    /** Há algo que ele digitou. */
    internal val vazio: Boolean get() = digitado == null && faturas.isEmpty()
}

/** Datas "AAAA-MM-DD" que o Livre soma e compara. */
internal fun String.maisDias(n: Long): String = LocalDate.parse(this).plusDays(n).toString()
internal fun diasEntre(a: String, b: String): Long = ChronoUnit.DAYS.between(LocalDate.parse(a), LocalDate.parse(b))
