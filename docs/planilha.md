# Planilha (script 0.5.0)

A planilha "Avisos Itaú" é uma cópia organizada dos avisos. O e-mail continua sendo o registro oficial
(decisão D8): se a planilha parar, os avisos continuam virando e-mail e entram na planilha quando ela voltar.
O script só enxerga a planilha que ele mesmo criou (permissão `drive.file`, decisão D9).

## Como funciona

- Cada aviso que vira e-mail entra numa fila, na mesma gravação do ID do aviso.
- A cada 5 minutos o gatilho `processar` põe a fila em Movimentos, lê o que foi classificado na Conferência,
  conclui a conferência marcada, importa o extrato colado em Importar e refaz o Painel.
- O script acha cada coluna pelo nome do cabeçalho. Pode mudar a ordem das colunas ou criar colunas suas.
  Se um cabeçalho que o script usa sumir, nada é gravado e chega um alerta dizendo qual (`planilha_coluna`).
- Se você mexer em Movimentos ou na Conferência enquanto uma passada roda, ela não grava nada (para não apagar o que
  você digitou) e a passada seguinte, 5 minutos depois, lê tudo de novo.
- Tudo é gravado como valor (texto nunca vira fórmula) e as datas são datas de verdade.

## As abas

**Para o celular** (script 0.7.0), na ordem do dia a dia: Resumo e Recentes são as primeiras abas, e Lançar fica logo depois da Conferência:

- **Resumo**: uma tela só, para abrir e ver. Em cima, a hora do último gasto registrado (se parou de chegar, você vê
  aqui). Depois: quanto gastei hoje, nos últimos 7 dias e no mês, quanto recebi, quanto gastei no mês anterior, o saldo da
  conta (o "Recebi" é Salário e outras entradas; o Rendimento dos cofrinhos não entra) e as 6 maiores categorias (o resto vira "Outras categorias"). O que chegou do Itaú e ainda não tem categoria já
  conta no gasto, e aparece em "Sem categoria ainda". Só quando existe, mais embaixo: itens a classificar (a escolha é na aba
  Conferência), conferência atrasada, conta no limite. Se passaram mais de 40 dias desde o último Salário classificado, a linha "ATENÇÃO: Salário do mês ainda sem
  classificar" aparece logo no alto (classifique o Salário na aba Conferência para o mês virar). É refeito pelo script; não precisa mexer.
- **Recentes**: os 60 últimos movimentos em 5 colunas (data, valor, descrição, categoria, meio), do mais novo ao mais
  velho, sem passagens, canceladas nem parcelas futuras. É só para olhar: para corrigir, use Movimentos.
- **Lançar**: formulário para o que não tem aviso (dinheiro, um gasto que o Itaú não avisou). Preencha **Valor**, **O que
  foi**, **Categoria** e **Meio** (Conta, Dinheiro ou um cartão de Ajustes), a **Data** se não for agora, e por último marque
  **Lançar**. Em até 5 minutos o gasto entra em Movimentos já com a categoria, o formulário se limpa (o Meio fica) e a
  linha de cima diz o que foi feito. Se algo estiver errado, a mesma linha diz o quê e o que você digitou fica. O sinal vem da
  categoria: saída tira, entrada (Salário, Outras entradas) põe. Reembolso, Rendimento e passagens não vêm por aqui (use
  Conferência ou Movimentos). Não faz compra parcelada. O gasto na Conta casa com a mesma linha do extrato, se você importar
  depois, em vez de contar duas vezes. Número de cartão e documento na descrição são escondidos, como nos avisos.

**Completas:**

- **Painel** (a versão longa do Resumo): saldo calculado da conta, última conferência, limite e dias sem juros, cofrinhos, dívida e parcelas
  futuras de cada cartão, quantos itens faltam classificar e o mês atual e o anterior por categoria. É refeito pelo
  script; não precisa mexer.
- **Conferência** (a aba do dia a dia, feita para o celular):
  - Lista "A classificar": escolha a Categoria de cada item (e "Reembolso de", quando for Reembolso). Uma categoria comum (saída ou entrada) vale na
    primeira passada, em até 5 minutos. Reembolso, "É meu (passagem)", "Ignorar" e qualquer Motivo digitado esperam duas passadas
    iguais (5 a 10 minutos), para nada sumir enquanto você preenche. Errou a categoria? Corrija em Movimentos.
    Opções do sistema: "É meu (passagem)" para dinheiro entre contas suas e "Ignorar (não é movimento)".
  - "Saldos da semana": digite o saldo da conta corrente, o de cada cofrinho que mudou e, se quiser, o limite usado
    de cada cartão (tudo como aparece no app do Itaú). Marque "Concluir conferência". Em 5 a 10 minutos a caixa é
    desmarcada e a linha de baixo diz o resultado. Diferenças que o script não explica entram na lista.
- **Movimentos**: o histórico, uma linha por movimento. Valor negativo é dinheiro que saiu daquele meio.
  Dá para classificar direto aqui, na coluna Categoria.
- **Importar**: abra o OFX do Itaú no Bloco de Notas, copie tudo e cole na célula A2. Em 5 a 10 minutos o script
  importa, limpa a aba e escreve o resultado na A1. Extrato cortado é recusado inteiro. Importar o mesmo extrato
  de novo não repete linhas. Duas linhas com o mesmo identificador (FITID) no mesmo arquivo entram as duas.
- **Ajustes**: categorias, meus nomes (Pix para ou de esses nomes é passagem), cofrinhos, cartões (nome, apelidos,
  dia de fechamento e de vencimento da fatura), dia do salário, dias sem juros por mês e o rendimento máximo dos
  cofrinhos por semana. Um cartão novo aparece sozinho com o apelido (`#a1b2`); troque o nome na coluna Cartão e
  as linhas dele mudam junto. O bloco "Sistema" é mantido pelo script.

## Regras que valem a pena saber

- **Ponto de partida**: a primeira conferência. O que veio antes (avisos e extrato) fica como Histórico: conta nos
  gastos do mês, mas não nos saldos.
- **Cofrinhos**: as passagens entre conta e cofrinho entram pela conferência (o Itaú não avisa). Uma sobra pequena
  no cofrinho, até o teto de Ajustes, vira Rendimento. Aplicação e resgate que aparecem no extrato ficam como
  Detalhe, para não contar duas vezes.
- **Cartão**: compra à vista conta no dia da compra; parcelada, uma linha por parcela na data do vencimento da fatura
  em que cai (por isso o fechamento e o vencimento em Ajustes). O limite usado digitado na conferência inclui as
  parcelas futuras, e o script compara com tudo o que está no cartão. Pagamento de fatura é passagem, não gasto.
- **Estorno** de compra parcelada: as parcelas que ainda não venceram ficam canceladas e o estorno devolve só o que
  já foi cobrado.
- **Aviso atrasado** ou linha do extrato com data já conferida: não muda o saldo que você conferiu; o script
  desconta da diferença daquela conferência ou cria uma diferença que se compensa.
- **Limite da Conta**: o aviso de entrada liga o marcador "No limite desde" e manda um alerta. Ele desliga quando
  o saldo calculado volta a ficar positivo ou quando uma conferência mostra a conta positiva. Com os dias sem juros
  preenchidos em Ajustes, chega um alerta quando faltam 2 ou menos no mês do calendário.
- **Mês financeiro**: começa no dia em que o **Salário** cai e vai até a véspera do próximo (decisão em `docs/adr/0001-mes-comeca-no-salario.md`).
  Só o pagamento principal é Salário; vale, 13º, férias e extras são "Outras entradas" e não abrem mês. Um segundo Salário a menos de
  20 dias do anterior também não abre mês. O "Dia do salário" de Ajustes só vale antes do primeiro Salário classificado. Se o Salário
  do mês não for classificado, o mês não vira.
- **Reembolso**: um Pix recebido classificado como Reembolso desconta do gasto da categoria em "Reembolso de" e não
  conta como entrada.

## E-mails da planilha

- `[ITAU-SEMANA]`, domingo às 10h: itens a classificar, dias desde a última conferência e, na primeira semana do
  mês, o lembrete do extrato. Leva o link da planilha.
- Alertas novos: `limite`, `dias_sem_juros`, `planilha_parada`, `planilha_coluna` e `fila_cheia`
  (docs/formato-email.md).

## Planilha que já existe: acrescentar as abas do celular (script 0.7.0)

1. Cole `Planilha.js`, `Extrato.js` e `Codigo.js` no editor (e as outras de `script/src`, se mudaram) e salve.
2. Rode `atualizarPlanilha` uma vez. Ela só acrescenta Resumo, Lançar e Recentes; não mexe em nada que já existe.
   Rodar de novo não faz nada.
3. Implantar → nova versão. Em até 5 minutos o Resumo e o Recentes se preenchem e o formulário passa a valer.

Sem rodar `atualizarPlanilha`, a planilha continua como estava (o script só usa as abas que existem).
Planilha nova (`criarPlanilha`) já vem com as três.

## Publicar (o Isaac, no PC)

**Isto é só para a primeira instalação.** Com a publicação automática ligada (`docs/publicar-script.md`), o GitHub envia os arquivos e
atualiza a implantação sozinho; onde este documento diz "cole" e "nova versão", não precisa fazer nada.

1. Opcional: confira no app que há 0 pendentes.
2. No editor do script, cole os arquivos de `script/src`: `Regras.js`, `Movimentos.js`, `Extrato.js`, `Planilha.js`,
   `Codigo.js` (crie os três novos com "+" → Script, com o mesmo nome) e o `appsscript.json`.
3. Rode `criarPlanilhaTeste`. O Google pede a permissão nova: "ver, editar, criar e excluir apenas os arquivos do
   Google Drive que você usa com este app". O registro mostra o link da planilha de teste.
   Este passo vem antes de publicar: o app da Web só funciona com todas as permissões do arquivo já autorizadas.
4. Rode `instalarGatilhos`.
5. Implantar → Gerenciar implantações → editar a atual → Nova versão. O endereço `/exec` é o mesmo; o app não muda.
6. No celular, abra a planilha de teste. Em até 5 minutos aparecem 2 itens em Conferência. Escolha a categoria dos
   dois e espere 10 minutos: eles saem da lista e aparecem em Movimentos com a categoria.
7. Deu certo: rode `criarPlanilha` (a de verdade; a de teste pode ser apagada no Drive), preencha Ajustes e faça
   a primeira conferência.

Voltar atrás: editar a implantação e escolher a versão anterior, colar de volta os arquivos da 0.4.0 e rodar o
`instalarGatilhos` dela (os gatilhos usam o código salvo no editor, não a versão publicada). Os e-mails continuam.

## Script 0.8.0: mês pelo Salário e consulta da tela Gastos

1. Cole **todos** os arquivos de `script/src` (`Regras.js`, `Movimentos.js`, `Extrato.js`, `Planilha.js` e `Codigo.js`) no editor e salve.
   Não precisa rodar `atualizarPlanilha` nem `instalarGatilhos`.
2. Implantar → nova versão (a mesma implantação; o endereço não muda).
3. Em até 5 minutos a passada refaz a coluna Mês de Movimentos (agora pelo dia do Salário) e guarda o resumo da tela Gastos. Antes
   disso, a consulta responde `sem_dados`.
4. **Confira antes de instalar o app novo**: abra o Resumo e o Painel e veja se os meses fazem sentido. Os números dos meses antigos
   podem mudar (o mês agora começa no dia do Salário, não num dia fixo). Se o Salário de um mês não estiver classificado, classifique-o
   na aba Conferência; sem isso o mês não vira, e depois de 40 dias o Resumo avisa.

## Script 0.9.0: comparação até o mesmo dia na tela Gastos

1. Cole **todos** os arquivos de `script/src` no editor e salve. Não precisa rodar nenhuma função.
2. Implantar → nova versão (a mesma implantação; o endereço não muda).
3. Em até 5 minutos a passada guarda o resumo com os campos novos. Na planilha, só muda a coluna Mês das parcelas que vencem depois do
   próximo Salário: elas saem do mês atual e vão para o mês em que vencem (o Resumo e o Painel acompanham). O app 0.6.0 e o 0.7.0 continuam funcionando.

A ordem entre script e app não importa: com o script antigo, o app 0.8.0 mostra barras no lugar da linha.

## Script 0.10.0: categorias escolhidas no app

1. Cole `Regras.js`, `Movimentos.js`, `Planilha.js` e `Codigo.js` no editor e salve. Não precisa rodar nenhuma função. (Vindo do script
   0.8.0, é o mesmo passo: o 0.9.0 já está dentro deste.)
2. Implantar → nova versão (a mesma implantação; o endereço não muda).
3. Pronto. A planilha continua sendo preenchida sozinha, como cópia. O que você escolhe no app vale mais que a aba Conferência.

## Script 0.11.0: linhas do extrato em PDF

1. Cole `Regras.js`, `Movimentos.js`, `Extrato.js`, `Planilha.js` e `Codigo.js` no editor e salve. Não precisa rodar nenhuma função. (Vindo
   do script 0.8.0, é o mesmo passo: o 0.9.0 e o 0.10.0 já estão dentro deste.)
2. Implantar → nova versão (a mesma implantação; o endereço não muda).

**Publique antes de colocar o primeiro extrato**: com o 0.10.0 as linhas entram, mas a comparação com o mês passado passaria a contar meses
que não têm as compras no crédito. Um extrato de meses vai em partes e pode levar cerca de uma hora para aparecer inteiro na tela Gastos.

A ordem entre script e app não importa para as categorias: com o script antigo, o app 0.9.0 guarda as escolhas no celular e as manda quando o script novo
for publicado. Até lá, os totais da tela Gastos não contam as escolhas.
