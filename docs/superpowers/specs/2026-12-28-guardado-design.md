# Guardado: quanto há nos cofrinhos

Pedido do Isaac em 28/12/2026: "quero planejar uma parte aonde mostra o quanto eu tenho guardado". Escolhas: só os cofrinhos do Itaú, um total só, valor à vista.

## O que o app sabe
- O Itaú não avisa quando ele guarda ou retira.
- O extrato em PDF traz o dinheiro indo e voltando, com palavras que variam, e não traz o saldo do cofrinho nem o rendimento.

Por isso: **Guardado = valor digitado + guardou depois − retirou depois.** O rendimento entra quando ele corrige o valor.

## Caminhos vistos
| Caminho | Por que ficou, ou não |
|---|---|
| Valor digitado + extrato | **Escolhido.** Uma digitação, e o extrato que ele já coloca faz o resto |
| Só digitar sempre | Sempre certo no dia, mas dá trabalho e envelhece calado |
| Só o extrato, desde o começo | Precisaria de todos os extratos desde o primeiro cofrinho, e erraria o rendimento |

## Regra principal
O total nunca sai errado sem aviso, fora o que está em "O que o app não vê". Na dúvida ele pergunta ou diz o que falta.

### Que linha é do cofrinho (`MarcaDoCofrinho`)
- **SIM:** tem "cofrinho", e o resto só tem palavras de mudar dinheiro de lugar. Entra na conta e é É meu.
- **TALVEZ:** tem "cofrinho" com outra palavra, ou o tipo fala em guardar, retirar, aplicar, resgatar, investir ou CDB. Pergunta "É de um cofrinho?".
- **FORA:** o resto. Se for de um tipo que o app não conhece e ele puser em É meu, também pergunta.
- Compra e fatura nunca são. A resposta vale para o mesmo nome (`chaveDoNome`) e fica depois de apagar o extrato.

### Antes ou depois do valor digitado
- O que já estava no app quando ele digitou está dentro do valor.
- Linha que entra depois, com data até 5 dias depois do dia digitado: pergunta "Já estava no valor?". O banco data no dia útil seguinte o que foi feito
  à noite, no fim de semana ou no feriado; cinco dias cobrem fim de semana com feriado. Enquanto não responde, a do próprio dia não entra e a dos seguintes entra.
- Mais de cinco dias depois: entra sozinha.

### Até quando a conta vale (`CoberturaExtrato`)
- O período e o dia da emissão saem do topo do PDF. O dia da emissão não está completo. Sem período escrito, vale do primeiro ao penúltimo dia lido.
- Dia que não bate com o saldo não vale, nem quando ele o libera. Buraco entre dias conferidos vira "Falta o extrato de...".
- Linha que pode ser do cofrinho e ficou desmarcada: o dia fica escrito até ela entrar.

## Telas
- **Primeira tela:** uma linha embaixo da parte laranja. Com um card marcado ela não se redesenha, para as categorias não saírem do lugar.
- **Guardado:** total, avisos, perguntas e de onde vem cada real. As linhas mais antigas que as 30 últimas viram uma só.
- **Corrigir o valor:** a diferença aparece antes de confirmar.
- **Extrato:** sem nada novo, dá para "Marcar o período como conferido". No fim aparece o total do Guardado.

## Onde fica
No caderno (`LivroCategorias`), linhas `guardado`, `guardado-dia`, `guardado-data`, `guardado-nome` e `guardado-leitura`, e a coluna 20 do gasto só em
linha que pode ser do cofrinho. A versão anterior ignora as linhas novas. Nada disso vai ao script; só a categoria, quando ele a escolhe, como antes.

## O que o app não vê
- Nome que não fala de guardar e que ele põe em outra categoria: o app não tem como saber que era do cofrinho. Se só aparecem retiradas, a tela avisa.
- O primeiro dia de um extrato, que não tem saldo antes para comparar, conta como conferido.
- O saldo do extrato pode não trazer o cofrinho. Aí a tela diz que o saldo não confere essas linhas.

## Provas
`GuardadoTest`, `GuardadoTextosTest`, `TelaGuardadoTest` e `GuardadoSorteioTest`: histórias sorteadas, com noite, fim de semana, feriado, extrato faltando,
linha desmarcada, apagar e desfazer, comparadas com a verdade. Nenhum total errado sem aviso.
