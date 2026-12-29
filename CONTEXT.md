# Canhoto (antes Avisos Itaú)

App que lê os avisos do Itaú no celular do Isaac e os transforma em e-mail, planilha e (em breve) uma tela de gastos.
Este arquivo é só o vocabulário; o resto está em `CLAUDE.md` e em `docs/`.

## Language

**Aviso**:
Uma notificação do app do Itaú, lida no celular, mascarada e entregue ao script como e-mail.
_Avoid_: notificação (quando já virou registro), alerta (alerta é outra coisa: um e-mail do sistema sobre falha)

**Movimento**:
Uma linha da aba Movimentos: dinheiro que entrou ou saiu de um meio (conta, cartão, cofrinho). Um aviso gera zero ou mais movimentos.
_Avoid_: transação, lançamento (lançamento é o que se faz à mão, na aba Lançar)

**Categoria**:
Onde o dinheiro foi (Mercado, Lazer, Transporte...) ou de onde veio (Salário, Outras entradas). O Isaac escolhe uma por movimento, no app. É o que ele chama de "tipo".
_Avoid_: tipo, classe

**Categoria própria**:
Uma categoria que o Isaac criou dentro de Outros, como Presentes. Na tela é "sua categoria". O nome fica só no celular; o script e a planilha veem um código.
_Avoid_: subcategoria (ela conta separada de Outros), etiqueta, categoria personalizada

**Juntar** e **apagar** (uma categoria própria):
A mesma ação: os gastos dela vão para a categoria que ele disser, e ela sai das listas. Nenhum gasto é apagado, e não há Desfazer.
_Avoid_: excluir, mesclar

**Lugar**:
A loja (ou a pessoa, num Pix) de um movimento, pelo nome que o aviso traz. O app lembra a categoria de um lugar no cartão; Pix pergunta sempre.
_Avoid_: estabelecimento, favorecido

**Card**:
Um movimento sem categoria, na parte "para organizar" da tela Gastos.
_Avoid_: pendência, cartão (cartão é o de crédito)

**Tipo**:
O sentido do movimento: Saída, Entrada, Passagem, Inicial, Não explicado ou desconhecido. Não é a categoria.
_Avoid_: categoria, natureza

**Extrato**:
O PDF da conta corrente que o Isaac baixa do Itaú e coloca no app. Cada linha confirmada vira movimento, como se tivesse chegado por aviso.
_Avoid_: fatura (é a do cartão de crédito)

**Livre para gastar**:
O que há na conta menos o que falta pagar das faturas. Só aparece com o saldo e as faturas digitados; sem uma delas, o app mostra só "Na conta".
_Avoid_: saldo (é o que o banco mostra), sobra, disponível

**Na conta**:
O saldo da conta corrente, do último valor digitado ou do extrato, com o que saiu e entrou depois. Não traz o cofrinho nem o limite.
_Avoid_: livre, guardado

**Fatura**:
O que falta pagar de um cartão de crédito. A do Itaú é digitada em Conferir com o Itaú. A de outro banco tem total, vencimento e categoria, conta como gasto no mês em que vence, e é também o nome da categoria para onde vai o Pix que a paga.
_Avoid_: boleto, extrato

**Divisão**:
A categoria do Pix em que o Isaac devolve a parte de alguém. Não é gasto: sai do que ele recebeu. O app sugere pelo nome, e nunca põe sozinho. Só existe
no app; na planilha é uma linha de Outras entradas com valor negativo.
_Avoid_: reembolso (é dinheiro que volta para ele e desconta de um gasto), passagem, É meu

**Passagem**:
Dinheiro que muda de lugar entre contas do próprio Isaac (conta, cofrinho, pagamento de fatura). Não é gasto nem entrada.
_Avoid_: transferência

**Gasto do mês**:
A soma das saídas do mês financeiro por categoria. Compra à vista conta no dia da compra; compra parcelada conta a parcela no mês do vencimento da fatura, não o valor total.
_Avoid_: despesa, compras do mês

**Salário**:
A categoria do pagamento principal do mês (cai por volta do 5º dia útil). Vale, adiantamento, 13º, férias e extras são "Outras entradas": contam em Recebi, mas não abrem mês novo. Um segundo Salário a menos de 20 dias do anterior também não abre mês.
_Avoid_: pagamento, holerite

**Mês financeiro**:
O período entre dois Salários: começa no dia em que o Salário cai e termina na véspera do próximo. Antes do primeiro Salário classificado, vale o "Dia do salário" de Ajustes.
_Avoid_: mês fiscal, ciclo, mês (quando se quer dizer o do calendário)
