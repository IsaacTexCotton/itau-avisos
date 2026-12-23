package app.itauavisos.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** O que o widget da tela inicial mostra. Tudo calculado do registro do celular; nada de rede. */
class PainelWidgetTest {
    private val hora = 3_600_000L
    private val agora = Apoio.HORA + 10 * hora // 11/12/2026 00:32 em Brasília

    /** Registro com o vigia e o autoteste em dia (leitura saudável). */
    private fun saudavel(): RegistroAvisos = RegistroAvisos().apply {
        anotarVigia(agora - 10 * 60_000L, conectado = true)
        iniciarAutoteste(agora - 2 * hora)
        anotarAutotesteVisto(agora - 2 * hora, agora - 2 * hora + 1000)
    }

    private fun aviso(n: Int, titulo: String, texto: String, horaMs: Long) =
        Aviso(Apoio.id(n), "com.itau", horaMs, horaMs + 500, titulo, texto)

    @Test
    fun `leitura saudavel diz que esta lendo e a hora em que o widget foi desenhado`() {
        val p = PainelWidget.montar(saudavel(), acessoLigado = true, agoraMs = agora, escondido = false)
        assertEquals(PainelWidget.Nivel.LENDO, p.nivel)
        assertEquals("Lendo os avisos", p.estado)
        assertEquals("conferido 11/12 00:32", p.conferido)
    }

    @Test
    fun `acesso desligado para a leitura`() {
        val p = PainelWidget.montar(saudavel(), acessoLigado = false, agoraMs = agora, escondido = false)
        assertEquals(PainelWidget.Nivel.PARADO, p.nivel)
        assertTrue(p.estado.startsWith("Leitura parada"))
    }

    @Test
    fun `duas faltas seguidas do vigia param, uma falta e atencao`() {
        val uma = saudavel().apply { anotarVigia(agora - 60_000L, conectado = false) }
        assertEquals(PainelWidget.Nivel.ATENCAO, PainelWidget.montar(uma, true, agora, false).nivel)
        val duas = uma.apply { anotarVigia(agora, conectado = false) }
        assertEquals(PainelWidget.Nivel.PARADO, PainelWidget.montar(duas, true, agora, false).nivel)
    }

    @Test
    fun `autoteste que falhou para a leitura`() {
        val r = saudavel().apply {
            iniciarAutoteste(agora - hora)
            fecharAutoteste(agora - hora + Autoteste.PRAZO_MS + 1)
        }
        val p = PainelWidget.montar(r, true, agora, false)
        assertEquals(PainelWidget.Nivel.PARADO, p.nivel)
        assertTrue(p.estado.contains("autoteste"))
    }

    @Test
    fun `vigia atrasado ou autoteste velho pedem atencao`() {
        val vigiaVelho = RegistroAvisos().apply {
            anotarVigia(agora - 3 * hora, conectado = true)
            iniciarAutoteste(agora - 2 * hora)
            anotarAutotesteVisto(agora - 2 * hora, agora - 2 * hora + 1000)
        }
        assertEquals(PainelWidget.Nivel.ATENCAO, PainelWidget.montar(vigiaVelho, true, agora, false).nivel)
        val semAutoteste = RegistroAvisos().apply { anotarVigia(agora - 60_000L, conectado = true) }
        assertEquals(PainelWidget.Nivel.ATENCAO, PainelWidget.montar(semAutoteste, true, agora, false).nivel)
    }

    @Test
    fun `envio parado pede atencao`() {
        val r = saudavel().apply { parar("chave_invalida") }
        val p = PainelWidget.montar(r, true, agora, false)
        assertEquals(PainelWidget.Nivel.ATENCAO, p.nivel)
        assertTrue(p.estado.contains("Gmail"))
    }

    @Test
    fun `um dia sem avisos nao muda o estado`() {
        val p = PainelWidget.montar(saudavel(), true, agora, false)
        assertEquals(PainelWidget.Nivel.LENDO, p.nivel)
        assertEquals("Nenhum aviso guardado ainda", p.ultimo)
        assertTrue(p.linhas.isEmpty())
        assertEquals("Nenhum movimento com valor ainda.", p.vazio)
    }

    @Test
    fun `tres ultimos movimentos com valor, do mais novo ao mais velho, e pendentes na linha do ultimo aviso`() {
        val r = saudavel()
        r.guardar(aviso(1, "Pix recebido", "Você recebeu R$ 10,00 de Beltrana Exemplo.", Apoio.HORA))
        r.guardar(aviso(2, "Compra aprovada", "Compra de R$ 45,90 aprovada no cartão final #a1b2, em PADARIA EXEMPLO.", Apoio.HORA + hora))
        r.guardar(aviso(3, "Assistente do Limite da Conta", "Você entrou no Limite da Conta.", Apoio.HORA + 2 * hora))
        r.guardar(aviso(4, "Feito. Pix enviado", "Você enviou R$ 1.234,56 para LOJA EXEMPLO LTDA, CNPJ 12.345.678/0001-90.", Apoio.HORA + 3 * hora))
        r.guardar(aviso(5, "Débito automático", "Pagamento de R$ 89,90 realizado.", Apoio.HORA - hora))
        r.marcarEntregue(Apoio.id(1), "g1", agora)
        val p = PainelWidget.montar(r, true, agora, escondido = false)
        assertEquals("Último aviso: 10/12 17:32 · 4 esperando envio", p.ultimo)
        assertEquals(
            listOf(
                "- R$ 1.234,56 · Loja Exemplo Ltda · 10/12 17:32",
                "- R$ 45,90 · Padaria Exemplo · 10/12 15:32",
                "+ R$ 10,00 · Beltrana Exemplo · 10/12 14:32",
            ),
            p.linhas,
        )
        assertNull(p.vazio)
        assertFalse(p.escondido)
    }

    @Test
    fun `escondido tira valor e nome, mas deixa o estado, o sinal e a hora`() {
        val r = saudavel()
        r.guardar(aviso(1, "Feito. Pix enviado", "Você enviou R$ 50,00 para Fulano de Tal, CPF ***.***.***-**.", Apoio.HORA))
        val p = PainelWidget.montar(r, true, agora, escondido = true)
        assertEquals(listOf("- R$ ••• · ••• · 10/12 14:32"), p.linhas)
        assertTrue(p.escondido)
        assertEquals("Lendo os avisos", p.estado)
        assertFalse(p.linhas.any { it.contains("50") || it.contains("Fulano") })
    }
}
