# Apagar no Gmail os e-mails antigos de segurança

Antes da regra nova (app 0.3.11, script 0.3.2), avisos com código de verificação ou token podem ter virado
e-mail em `Itaú/Avisos`. Quem apaga é você, à mão. O Claude não abre esses e-mails.

## Passo a passo (no computador, em mail.google.com)

1. Na caixa de busca do Gmail, cole:

   `label:Itaú/Avisos (código OR token OR "novo acesso" OR senha)`

   Se o Gmail não achar o marcador, escreva o nome como ele aparece na lista da esquerda (por exemplo
   `label:Itaú-Avisos`).
2. Aperte Enter. Os e-mails achados aparecem na lista.
3. Confira a lista só pelo assunto (`[ITAU-AVISO] #número hora`). A busca é larga de propósito e pode pegar
   um aviso comum, por exemplo um boleto pago que cita "código de barras". Se algum assunto parecer de
   compra ou de boleto e você não quiser apagar, não marque esse.
4. Marque os e-mails que quer apagar. Para marcar todos de uma vez, use a caixinha no alto da lista; se o
   Gmail oferecer "Selecionar todas as conversas que correspondem a esta pesquisa", clique nisso.
5. Clique no ícone da lixeira (Excluir).
6. Para apagar de vez, abra "Lixeira" na lista da esquerda, ache esses e-mails e clique em "Excluir
   definitivamente". Se não fizer isso, o Gmail apaga sozinho depois de 30 dias.
7. Repita a busca do passo 1. Ela deve voltar vazia (ou só com o que você decidiu manter).

## O que esperar depois

- Vai ficar um buraco na numeração (`#000123`, `#000125`...). É normal: o número é do celular, e o buraco é
  só um e-mail que você apagou de propósito.
- Os e-mails novos de segurança, se ainda chegarem ao script, saem com o texto
  "[aviso de segurança omitido]" (script 0.3.2). Esses podem ficar.
- No celular, na primeira abertura do app 0.3.11, os avisos já entregues que a regra nova barraria saem da
  lista do aparelho. Os pendentes não são apagados.

Dica: depois de apagar, troque a senha/token que apareceu naqueles e-mails se algum ainda estiver valendo
(códigos de verificação costumam vencer em minutos).
