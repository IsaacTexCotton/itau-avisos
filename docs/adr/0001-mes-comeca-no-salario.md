# O mês financeiro começa no dia em que o Salário cai

Status: accepted

O Isaac é CLT e recebe por volta do 5º dia útil, que muda todo mês (quando cai num sábado, o pagamento sai na sexta). Um "Dia do salário" fixo em Ajustes errava o mês sempre que o pagamento caía depois dele. Decidimos que o mês financeiro começa no dia em que um movimento com categoria Salário entra, e vai até a véspera do próximo; o dia de Ajustes só vale antes do primeiro Salário.

## Considered Options

- **Dia fixo (regra antiga):** simples, mas erra todo mês em que o pagamento cai depois do dia marcado.
- **Calcular o 5º dia útil no script:** exigiria lista de feriados no código e ainda erraria quando a empresa paga em outro dia (o 5º dia útil é um prazo, não a data do pagamento).
- **Dia real do Salário (escolhida):** usa o dado que o Isaac já classifica, sem calendário.

## Consequences

- Só o pagamento principal é Salário. Vale, 13º, férias e extras são "Outras entradas": contam em Recebi, mas não abrem mês.
- Um Salário a menos de 20 dias do anterior não abre mês novo (continua contando em Recebi).
- Se o Salário não for classificado, o mês não vira: depois de 40 dias sem Salário, o Resumo e a tela avisam.
- O mês em aberto ainda não tem fim. Para o que vai vencer depois de hoje (parcelas), o próximo Salário é esperado um mês depois do último:
  o que vence dali em diante já é dos meses seguintes. Quando o dia chega e o Salário não caiu, a linha volta ao mês em aberto (script 0.9.0).
- Muda a coluna Mês de Movimentos, o Painel e o Resumo. A coluna é refeita a cada passada, sem migração manual.
