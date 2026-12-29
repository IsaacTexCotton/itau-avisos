# Divisão: a parte de alguém que ele devolve

Pedido do Isaac em 29/12/2026: que o Pix em que ele devolve a parte de alguém apareça certo no app. Ele escolheu o lugar "Divisão" em vez de É meu,
que acertava o Gastei e deixava o Recebi alto.

**A devolução não conta no Gastei e sai do Recebi.** As contas que ele paga e o dinheiro que a pessoa manda (Outras entradas) continuam como eram.
Exemplo: recebe 3.000, paga 1.200, entram 1.500 e ele devolve 600. Recebi 3.900, Gastei 1.200, 2.700 a mais. O Livre não muda: o dinheiro saiu da conta.

## A categoria
- `Categorias.DIVISAO` fica em `SISTEMA`, nunca em `ENTRADA`: `Gasto.entrou` olha essa lista, e a devolução somaria no Livre.
- Só serve o que saiu da conta (`podeSerDevolucao`, a mesma regra da Fatura): nem compra no cartão, nem estorno, nem entrada, nem lançado à mão.
- Aviso que não diz o sentido grava `disse = SAIDA`. Sem isso, o script somaria no Recebi.
- Para o script vai Outras entradas com sinal de saída, e ele não mudou. A devolução conta no mês em que foi feita.

## O nome
- O app sugere, e não põe sozinho: pelo nome, uma devolução e a metade de um jantar são iguais. Escolher Divisão faz o nome perguntar sempre.
- Quem já teve uma devolução tem Divisão no primeiro botão da notificação (`palpites`).
- "Este e os próximos" não leva o que está em Divisão.

## As antigas
- Depois da escolha num card, na Lista ou em Onde foi, a janela (`OutrasDevolucoes`) mostra os outros Pix enviados para o mesmo nome que têm outra
  categoria, com o dia e onde estão. Nada vem marcado. O extrato corta e abrevia, então o nome basta combinar.
- Fechada, ela só volta quando aparece um que ele ainda não viu. Pela notificação não há janela.
- Em Organizar, a escolha e as antigas são dois passos no Desfazer.

## Recebi
- O valor vem do script. "Já sem R$ X que devolvi" é somado no celular (`devolvido`), do início do mês do script até agora, e só aparece se a busca foi
  feita depois de o script receber a escolha e ter tempo de aplicar (`numerosJaTem`). Não usa `gerado_em`: o script só o renova quando um total muda.
- Recebi negativo aparece com "Devolvi R$ X a mais do que recebi neste mês", no lugar de "Nenhuma entrada registrada".

## Na tela
Com um Pix enviado na mão, Divisão fica no lugar de Ignorar: um Pix que ele enviou é sempre dinheiro que saiu, e a linha continua com quatro. Ignorar
continua nos outros cards e na Lista.

## Limites
- Na planilha, "Gastei hoje" e "Gastei nos últimos 7 dias" ainda contam a devolução, porque olham só o tipo da linha.
- A Lista guarda 60 dias: devolução mais antiga não dá para trocar.
- Se o dinheiro que a pessoa manda não está no Recebi (em É meu ou Ignorar), o Recebi fica baixo. O app não avisa.

## Provas
`DivisaoTest`, `PainelDivisaoTest`, `DivisaoTelaTest` e `TelaDivisaoFotoTest`. Fora do repositório, 2.000 histórias sorteadas passaram pelo script de verdade, com
avisos, extratos, trocas, antigas, Desfazer e apagar: cada linha, o Recebi, o Gastei, cada categoria e o "Já sem" deram igual nos dois lados. Pedidos
estragados de propósito são acusados. Oito conferências traziam um estorno sem categoria no app que o script põe na categoria da compra: é um caso
de antes da Divisão (a 0.17.0 dá igual) e foi contado à parte.
