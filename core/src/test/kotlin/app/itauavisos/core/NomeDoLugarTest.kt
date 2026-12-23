package app.itauavisos.core

import kotlin.test.Test
import kotlin.test.assertEquals

/** O nome como se escreve, só na tela. */
class NomeDoLugarTest {
    private fun assertNome(certo: String, doBanco: String) = assertEquals(certo, NomeDoLugar.bonito(doBanco))

    @Test fun `tudo maiusculo vira nome proprio`() {
        assertNome("Posto Avenida Exemplo Ltda", "POSTO AVENIDA EXEMPLO LTDA")
        assertNome("Padaria do João e Filhos", "PADARIA DO JOÃO E FILHOS")
        assertNome("Farmácia São José", "FARMÁCIA SÃO JOSÉ")
        assertNome("Órgão Exemplo", "ÓRGÃO EXEMPLO")
    }

    @Test fun `nome que ja veio escrito fica como esta`() {
        assertNome("Marina Exemplo da Silva", "Marina Exemplo da Silva")
        assertNome("iFood", "iFood")
        assertNome("", "")
    }

    @Test fun `sinais, numeros, letra solta e sigla sem vogal`() {
        assertNome("Exemplo*Loja 24H", "EXEMPLO*LOJA 24H")
        assertNome("Loja A", "LOJA A")
        assertNome("Exemplo S/A", "EXEMPLO S/A")
        assertNome("Donald's", "DONALD'S")
        assertNome("Caixa d'Água", "Caixa d'Água")
        assertNome("BRK Exemplo SP", "BRK EXEMPLO SP")
        assertNome("De Exemplo", "DE EXEMPLO")
    }
}
