# Tela "Gastos" nova: ritmo do mês (desenho)

Status: **desenho escolhido pelo Isaac em 22/12/2026** ("Desenho 1, completo"). App 0.8.0 e script 0.9.0.

## Intenção
A tela responde primeiro: **estou gastando mais que o meu normal, e onde?** Continua só leitura e só com totais (D14 não muda).

## Blocos, nesta ordem
1. Mês e hora da atualização. Avisos em destaque só quando existem (Salário sem classificar, dado velho).
2. **Gastei até hoje**, a frase "R$ X a mais (a menos) que em <mês> até o mesmo dia." e a linha acumulada do mês com o mês passado em cinza.
3. Recebi, Ainda vence neste mês (parcelas), Sobra até agora. Sem entrada no mês, não há sobra: a tela diz por quê.
4. **Onde foi**: categoria que mais subiu, barras da maior para a menor com um traço no valor do mês passado até o mesmo dia, e Sem categoria
   em cinza no fim (a soma das barras é o "Gastei até hoje").
5. **Em que dias**: últimos 7 dias contra os 7 anteriores e um calendário de segunda a domingo com o total da semana.
6. **Meses**: barra do que gastei, traço no que recebi, "sobrou" ou "faltou". Só com 2 meses ou mais.

Sem cor de alarme para "a mais" (status sempre em palavras). Nada de "ainda pode gastar".

## Regras
- "Até hoje" é a soma de `dias`. O `gastei` do mês inclui parcela com vencimento depois de hoje; comparar esse número com
  `gastei_ate_o_mesmo_ponto` dizia "a mais" sem ser verdade (erro da 0.6.0, corrigido aqui). `gastei - soma(dias)` é o que ainda vence.
- Lista de dias cortada (mês aberto há mais de 45 dias): sem linha; o "até hoje" vem pronto em `gastei_ate_hoje`. Com o script antigo,
  usa `gastei`, sem "ainda vence".
- Mês passado registrado só a partir do meio: nenhuma comparação com ele (frase, linha, traços, categoria que mais subiu), e a tela diz
  desde que dia ele foi registrado.
- Este mês com mais dias que o passado: a comparação é "em <mês> inteiro (N dias)", não "até o mesmo dia".
- Parcela que vence depois do próximo Salário esperado não é "ainda vence neste mês" (ADR 0001).
- Primeiro mês: sem comparação, sem linha e sem Meses.
- Script 0.8.0 com app 0.8.0: sem os campos novos, a linha vira barras do mesmo ponto de cada mês e as categorias ficam sem o traço.

## Contrato (formato 1, só campos a mais; o app 0.6.0 e o 0.7.0 ignoram)
- `dias_do_mes_anterior`: centavos de cada dia do mês imediatamente anterior, do início à véspera do atual; `[]` se não há esse mês
  ou se ele passa de 45 dias.
- `mes_anterior`, `primeiro_gasto` e `gastei_ate_hoje` (revisão independente de 22/12, ver docs/contrato.md).
- em `por_categoria`: `ate_hoje` e, se há mês anterior, `ate_o_mesmo_ponto`.

## Abordagens
- **1. Completo (escolhida)**: a linha e a comparação por categoria pedem campos novos no script.
- 2. Só app: barras no lugar da linha, sem comparar categorias. Ficou como o que a tela mostra enquanto o script é o antigo.

## Tarefas
1. Script: campos novos, corte em 6 KB, contrato, exemplo. Prova: `npm test`.
2. Core: leitura dos campos e `PainelGastos` novo. Prova: `:core:test`.
3. App: `TelaGastos` e as vistas `GraficoRitmo` e `BarraComMarca`. Prova: `TelaGastosTest` (no GitHub).
4. Versões, CHANGELOG, checagens.

## O que pode dar errado e tem teste
Parcela a vencer; estorno (dia negativo); mês passado mais curto ou mais longo; categoria só no mês passado; categoria com nome estranho;
resumo que precisou encolher; mês vazio entre dois meses.
