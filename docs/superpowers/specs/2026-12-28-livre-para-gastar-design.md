# Livre para gastar: a conta menos as faturas

Pedido do Isaac em 28/12/2026: o app "não mostra quando eu tenho de saldo atualmente". Ele escolheu o número "Livre para gastar", com textos curtos,
negativo quando a conta está no limite, o saldo digitado uma vez e conferido pelo extrato, e "um método que não gere divergências".

**Livre = na conta − o que falta das faturas que vencem antes de o mês virar.** Nenhum total é guardado: tudo é refeito dos lançamentos cada vez. Conferir troca o ponto de partida, nunca
soma um ajuste, então um erro acaba na conferência seguinte. Trocar uma categoria não muda o saldo.

## Regra principal
O Livre nunca fica alto por erro do app. Na dúvida, fica baixo e pergunta. O que não tem aviso (boleto, débito automático, tarifa, cofrinho) só entra
com o extrato ou ao conferir, e a tela diz isso.

## Na conta
- Parte do último valor: o digitado ou o saldo do último dia que fecha no extrato. O extrato até 5 dias mais novo que o digitado: calcula pelos dois e mostra o menor.
- Extrato com linha não lida, ou que só fecha sem o cofrinho, não troca o saldo: pede para conferir.
- Aviso que o extrato trouxe conta uma vez. Aviso que o extrato não trouxe, num dia que ele cobre: a saída desconta e a entrada não soma, até ele dizer se é a mesma.
  O "não está" vale só para o extrato que ele olhou.
- Salário lançado à mão e o aviso do mesmo valor, até 5 dias um do outro, contam uma vez. Se ele puser o aviso em Outras entradas, é outro dinheiro.
- O saldo vale da hora em que ele escreveu o número, e não da hora do Confirmar.
- Entrada ignorada não soma; saída ignorada continua descontando.
- Aviso de "entrou no Limite da Conta" com o app achando que há dinheiro: pede para conferir. Do aviso fica só a hora.

## Qual fatura já desconta (29/12/2026)
Pedido do Isaac: a fatura que só vence no mês seguinte baixava o Livre antes da hora. Ela passa a descontar só no mês em que vence.
- **O mês vira** no próximo dia do salário (`MesDoLivre.vira`), pelo último Salário no app; sem Salário, no dia 1. Se ele atrasa, vira no dia esperado. A que vence
  nesse dia já é do mês novo. A vencida desconta até ser paga.
- **Resto de uma vencida** dentro da fatura seguinte continua descontando, e o que ele paga baixa esse resto primeiro.
- **Do Itaú só se sabe o dia do mês.** Cada pedaço vai para a fatura mais cedo em que pode estar (ela fecha de 10 a 5 dias antes de vencer). Fechada em zero nesses
  dias: a aberta pode ser deste vencimento, e desconta. Fechada digitada mais de 10 dias antes do vencimento já venceu, e desconta.
- **Compra à vista** desconta na hora: o aviso não diz se foi no débito. Só espera quando um extrato que já a teria trazido não trouxe. Parcelada é sempre crédito.
- **Estorno** que pode vir só na fatura seguinte não baixa a de agora. **Pagamento** no extrato baixa a fatura do vencimento dele, e nunca a compra que pode ser no débito.
- **"Sobe para"** só aparece se o Pix baixa algo que já descontava.
- **O aviso** da que espera aparece sempre: no lugar da frase do alto, ou embaixo dos três números quando outra frase é mais importante. "Faturas" mostra o total a pagar.

## Fatura do Itaú
- Fechada e aberta são digitadas junto com o saldo, na mesma hora: uma sem a outra faria o Livre prometer a mais. Vazio é "não sei", nunca zero: sem elas o alto mostra "Na conta".
- Soma as compras no crédito avisadas depois. A parcela seguinte entra 10 dias antes de vencer. O estorno só devolve o que a compra dele tirou.
- Pagamento visto no extrato baixa os dois lados. Até 5 dias depois do dia digitado, só se for o valor exato da fechada:
  paga no fim de semana e digitada como zero, ela não baixa de novo. Outro valor pode ser de antes: o app não baixa nada e pede para conferir.
- Pede conferência nova 4 dias depois do vencimento, se a última é de mais de 10 dias antes dele.

## Fatura de outro cartão
- `FaturaOutra`: cartão (código e nome, que ele escolhe e troca), vencimento, total, categoria. É gasto no mês em que vence. Mesmo cartão e mesmo vencimento é correção, não outra
  fatura; mudar a data para um dia que já tem outra é recusado. Depois do Desfazer de "apagar tudo", a que ele digitou de novo é a que fica, com os pagamentos das duas.
- O que falta = total − pagamentos ligados a ela. Mudar o total nunca mexe nos pagamentos. O que passa do total é "a mais".
- Se faltou pagar a anterior, ele diz se o resto está dentro do total novo. Guarda-se de qual fatura é o resto
  (`restoDe`), nunca o valor: ele é refeito, entra numa fatura só, e apagar a do meio passa a ligação adiante.
- **Categoria Fatura**, só para o que sai da conta. Compra no cartão não paga fatura. Não ensina o lugar. `escolher` não a aceita: só `pagarFatura`, que sabe qual.
- Com fatura aberta, o Pix que pode ser dela vira card mesmo se o nome já é lembrado.
- "Já paguei" serve ao que não virou card, com o dia e de onde saiu. Se ele apaga a fatura, o app pergunta se o dinheiro saiu mesmo: se saiu, continua
  descontando e fica em "Pagamentos sem fatura" até ele dizer de qual é.
- 7 dias antes do vencimento seguinte sem fatura nova, o alto volta para "Na conta". "Não uso mais este cartão" para de pedir.
- Para o script vai uma linha de gasto com descrição fixa, sem o nome do cartão. Ele não troca o valor de uma linha: mudar o total manda Ignorar para a velha e cria outra.
  O Pix vai como É meu, porque o script não conhece Fatura. O saldo e a fatura do Itaú não saem do celular.

## Telas
- **Primeira tela:** o número, uma frase, a que mais importa, e embaixo Na conta, Faturas e Gastei. Quem não digitou vê a de antes, com um convite embaixo das categorias.
- **O lugar Fatura** fica entre É meu e Ignorar, com o progresso sem centavos ("29 de 359") e uma barra. O espaço da barra fica sempre, para nada mudar de lugar.
- **Livre para gastar:** de onde vem o número, as perguntas e o que pode faltar. **Conferir com o Itaú**, **Faturas**, **Digitar a fatura** e **Mudar o total**.

## Onde fica
No caderno (`LivroCategorias`), linhas que começam com `saldo`. A versão anterior as ignora.

## O que a prova não cobre
Fatura do Itaú paga antes do mês dela: o Itaú não avisa, e o Livre fica alto até o extrato ou a conferência. A tela do Livre diz isso.
Fatura fechada que ficou mais de 20 dias sem pagar e foi digitada quando a seguinte já pode ter fechado: o app a toma pela seguinte.
Dois Salários por mês a 20 dias ou mais um do outro: vale o dia do último.
Estorno de uma compra parcelada com o mesmo total de outra, à vista, na mesma loja: o app pode tirar a errada (já era assim).
Aviso de salário que chega depois de o dinheiro já estar no saldo digitado, sem ele ter lançado o salário: o app vai pela hora do aviso e soma de novo, até
conferir ou colocar o extrato.
Quem paga exatamente metade da fatura do Itaú num fim de semana e digita a outra metade antes de o banco lançar: o Livre fica alto até conferir de novo.
Valores digitados errado, mais de um cartão do Itaú, feriado fora da lista e mudança no formato do extrato.

## Provas
`LivreTest`, `TextosLivreTest`, `TelaLivreTest`, `FaturaSorteioTest` (as correções em qualquer ordem) e `LivreSorteioTest`: histórias sorteadas, com aviso que não chega, noite, fim de semana, estorno, parcela, extrato com nome diferente,
fatura em partes, resto, correção, desfazer e apagar, comparadas com a verdade. Regras trocadas de propósito fazem os testes falhar.
