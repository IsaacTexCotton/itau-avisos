package app.itauavisos.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Leitura curta de um aviso para o widget. Exemplos inventados, nas formas que o script também lê (Movimentos.js). */
class ResumoAvisoTest {
    private fun ler(titulo: String, texto: String) = ResumoAviso.de(titulo, texto)

    @Test
    fun `Pix enviado e saida com o nome do destino, sem documento`() {
        val r = ler("Feito. Pix enviado", "Você enviou R$ 1.234,56 para LOJA EXEMPLO LTDA, CNPJ 12.345.678/0001-90.")
        assertEquals(ResumoAviso(ResumoAviso.Sinal.SAIDA, 123456, "LOJA EXEMPLO LTDA"), r)
    }

    @Test
    fun `Pix enviado para pessoa com CPF mascarado`() {
        val r = ler("Feito. Pix enviado", "Você enviou R$ 50,00 para Fulano de Tal, CPF ***.***.***-**.")
        assertEquals(ResumoAviso(ResumoAviso.Sinal.SAIDA, 5000, "Fulano de Tal"), r)
    }

    @Test
    fun `Pix recebido e entrada com o nome de quem mandou`() {
        val r = ler("Pix recebido", "Você recebeu R$ 10,00 de Beltrana Exemplo.")
        assertEquals(ResumoAviso(ResumoAviso.Sinal.ENTRADA, 1000, "Beltrana Exemplo"), r)
    }

    @Test
    fun `compra no cartao e saida com a loja`() {
        val r = ler("Compra aprovada", "Compra de R$ 45,90 aprovada no cartão final #a1b2, em PADARIA EXEMPLO.")
        assertEquals(ResumoAviso(ResumoAviso.Sinal.SAIDA, 4590, "PADARIA EXEMPLO"), r)
    }

    @Test
    fun `compra parcelada mostra o valor do texto e as parcelas junto da loja`() {
        val r = ler("Compra aprovada", "Compra parcelada em 10x de R$ 50,00 no cartão final #a1b2, em LOJA.")
        assertEquals(ResumoAviso(ResumoAviso.Sinal.SAIDA, 5000, "LOJA (10x)"), r)
    }

    @Test
    fun `estorno e entrada`() {
        val r = ler("Estorno", "Estorno de R$ 45,90 no cartão terminado em #a1b2, em PADARIA EXEMPLO.")
        assertEquals(ResumoAviso(ResumoAviso.Sinal.ENTRADA, 4590, "PADARIA EXEMPLO"), r)
    }

    @Test
    fun `compra negada, limite da conta e aviso sem valor nao viram movimento`() {
        assertNull(ler("Compra negada", "Compra de R$ 99,00 negada no cartão final #a1b2."))
        assertNull(ler("Assistente do Limite da Conta", "Você entrou no Limite da Conta. Tem dias sem juros disponíveis."))
        assertNull(ler("Novidade", "Confira as novidades do app."))
        assertNull(ler("Pix enviado", "Você enviou R$ 0,00 para Fulano."))
    }

    @Test
    fun `aviso com valor sem regra fica sem sinal e mostra o titulo`() {
        val r = ler("Débito automático", "Pagamento de R$ 89,90 realizado.")
        assertEquals(ResumoAviso(ResumoAviso.Sinal.NENHUM, 8990, "Débito automático"), r)
    }

    @Test
    fun `valor so no titulo tambem vale`() {
        val r = ler("Pix de R$ 20,00 enviado", "Para Fulano de Tal.")
        assertEquals(20_00L, r?.centavos)
    }

    @Test
    fun `nome longo e cortado e numero longo some`() {
        val r = ler("Pix enviado", "Você enviou R$ 5,00 para UM NOME MUITO MUITO MUITO COMPRIDO DE EMPRESA EXEMPLO LTDA.")
        assertEquals(ResumoAviso.TAMANHO_NOME, r!!.quem.length)
        assertEquals('…', r.quem.last())
        val doc = ler("Pix enviado", "Você enviou R$ 5,00 para LOJA 12345678.")
        assertEquals("LOJA ****", doc!!.quem)
    }
}
