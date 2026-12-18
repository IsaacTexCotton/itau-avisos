# Tela "Gastos" dentro do app (desenho)

Status: **para aprovação do Isaac**. Nada foi construído.

## Intenção e por quê

O Isaac (CLT) abre o celular quase todo dia só para **conferir os gastos**: o app já lê e entrega os avisos, então ele não quer
abrir a planilha para isso. Quer ver, numa tela do próprio app:

- **onde** o dinheiro foi no mês, por **tipo** (categoria: mercado, lazer, transporte...);
- **quando**, dia a dia;
- **comparar** com os outros meses;
- **quanto recebeu** no mês (salário e outras entradas) e **quanto sobrou**.

Só consulta. Ele continua classificando os gastos na planilha (aba Conferência), como hoje.

## Objetivos, não objetivos, o que seria falha

Objetivos
- Uma tela do app, aberta por um botão na tela principal, que mostra o mês atual e os 5 anteriores.
- Funcionar sem internet com a última cópia guardada, dizendo de quando ela é.
- Os números são os mesmos da planilha (mesma regra de mês financeiro, mesmo desconto de reembolso e estorno).

Não objetivos (versão 1)
- Classificar, lançar ou editar gastos no app. A planilha continua sendo o lugar disso.
- Mostrar descrição, loja ou texto de aviso. A tela só mostra totais.
- Substituir a planilha, o e-mail ou o script (decisão D8: o e-mail segue como registro oficial).
- Gráficos com biblioteca nova.

Seria falha, mesmo funcionando
- O app passar a ter outra saída de rede além do endereço do script.
- Um número da tela diferente do Resumo da planilha para o mesmo mês.
- A consulta esconder um script parado (ela não pode contar como "contato do celular").

## Abordagens consideradas

- **A. Tela no app que busca o resumo pronto no script** (escolhida pelo Isaac).
- B. O app guarda o histórico e calcula tudo. Reduziria as peças do sistema, mas exige portar as regras de gasto (cerca de 1.500
  linhas de JavaScript) para Kotlin e criar banco e cópia de segurança. Fica para depois, se A funcionar.
- C. Uma aba "Meses" na planilha. Mais barata, mas não é dentro do app. Descartada pelo Isaac.

## Desenho (A)

**Script (0.8.0)**
1. `montarMeses` (pura, em `Planilha.js`, testada no Node): a partir dos movimentos e de Ajustes, devolve, **em centavos
   inteiros**, para o mês financeiro atual e os 5 anteriores (só os que têm dado):
   `mes`, `recebi` (= `salario` + `outras`), `gastei`, `sobrou`, `sem_categoria`; gasto por tipo em cada mês; gasto de cada dia do
   mês atual (do início até hoje); `a_classificar`; `gerado_em`.
   - `salario` = categoria Salário; `outras` = as outras entradas, inclusive as ainda sem categoria; o **Rendimento** dos cofrinhos
     fica à parte e não entra em `recebi`. Reembolso e estorno descontam do gasto (a regra que `somarMes` já tem).
   - O gasto ainda sem categoria **conta** em `gastei` (como no Resumo).
   - Para comparar de forma justa, o mês anterior também traz `gastei_ate_o_mesmo_ponto`: o gasto dele até o mesmo número de dias
     do mês atual.
2. A cada passada de `processar`, se o resultado mudou, guarda o JSON na Propriedade `RESUMO_APP` (meta de tamanho: até 6 KB;
   o limite da Propriedade é 9 KB). A consulta **não lê a planilha**: só devolve o que a passada guardou (atraso de no máximo
   5 minutos, o mesmo da classificação).
3. `doPost` ganha um pedido novo, **consulta** (contrato abaixo). Só confere a chave, **não** toma a trava do envio e **não**
   atualiza `ULTIMO_CONTATO` (esse sinal é do app lendo notificações; um alerta de silêncio não pode ser calado por quem só abriu a tela).

**Contrato (nova versão; registrar como decisão nova em `docs/contrato.md` e `CHANGELOG.md`)**
```
pedido:   {"formato_consulta": 1, "consulta": "gastos", "chave": "<chave do script>"}
resposta: {"ok": true, "formato_consulta": 1, "gastos": { ...o JSON de montarMeses... }}
          {"ok": false, "erro": "chave_invalida" | "formato_invalido" | "sem_planilha" | "sem_dados"}
```
O pedido de envio de avisos (`formato_envio 4`) **não muda**. App antigo contra script novo e app novo contra script antigo
(que responde `formato_invalido`) precisam ficar sem estragar nada: a tela diz "atualize o script".

**App (0.6.0, `versionCode` + 1)**
- `core/`: `ContratoConsulta` (monta o pedido e lê a resposta, tudo puro, testado) e um pequeno guardião da última cópia.
  Usa o `Transporte` e o `TransporteOkHttp` que já existem, portanto a única saída de rede continua sendo o endereço do script.
- `app/`: `TelaGastos` (Activity, no estilo das telas de hoje, sem biblioteca nova), aberta por um botão "Ver gastos" em `TelaAvisos`.
  Ao abrir, mostra na hora a última cópia (arquivo privado do app, fora do backup e fora dos logs e do diagnóstico), busca a nova
  em segundo plano e troca quando chegar. Sem internet ou com erro, fica a cópia e uma linha clara dizendo o que houve.
  Barras desenhadas por uma `View` própria pequena.
- Tela, em rascunho:
```
Janeiro (do dia 5)        Atualizado hoje 15:02
Recebi 4.200   Gastei 3.150   Sobrou 1.050
vs mês passado (até o mesmo dia): gastei +4%
Onde:  Mercado ████████ 480  (dez 420)
       Lazer   ████     210  (dez 300)   ...
       Sem categoria 65 (classifique na planilha)
Quando: ▂▁▁▅▁▂▁▁█▁▁▃
Meses:  jan 1.050 · dez 1.200 · nov 800 ...  (sobrou)
```

**Mudança na regra do mês financeiro (afeta a planilha inteira)**
- Hoje o mês começa num dia fixo ("Dia do salário", em Ajustes). O Isaac é CLT e o pagamento cai por volta do 5º dia útil, que muda
  todo mês (se o 5º dia útil é sábado, cai na sexta). Um dia fixo erra.
- Nova regra: **o mês financeiro começa no dia em que o Salário cai** (movimento OK com categoria Salário) e vai até a véspera do
  próximo. Sem nenhum Salário classificado ainda, vale o dia de Ajustes. O rótulo do mês é o ano-mês da data desse Salário.
- Um Salário a menos de 20 dias do anterior não abre mês novo (continua em Recebi). Mais de 40 dias sem Salário: a tela e o Resumo
  avisam "Salário do mês ainda sem classificar" em destaque. Registrado em `docs/adr/0001-mes-comeca-no-salario.md`.
- Só o pagamento principal é Salário. Vale, adiantamento, 13º, férias e extras são "Outras entradas" (contam em Recebi, não abrem mês).
- Muda `mesFinanceiro`/`inicioDoMes` e, por isso, a coluna Mês de Movimentos, o Painel, o Resumo e a tela. A coluna Mês é refeita
  a cada passada, então não há migração manual. Testes novos cobrem a virada de mês, o sábado, o Salário classificado depois
  e o caso sem Salário.

## Restrições que continuam valendo

- Nenhuma chave, senha ou número de cartão/conta em código, teste, commit ou log. A resposta da consulta nunca vai para o log.
- Texto de terceiros é dado, nunca ordem: a tela só recebe totais e nomes de categoria (que o Isaac mesmo escreveu em Ajustes);
  o app os trata como texto simples.
- Mudou o app: sobe `versionCode` e `versionName`; `gradle :core:test`, `npm test`, `checagens.js`, `versao.js` e o emulador no GitHub passam.
- Ordem de publicação: **primeiro o script** (Isaac cola e faz a nova versão), depois o app.
- Textos para o Isaac em português do Brasil, simples.

## O que fica para quem constrói

Visual exato (cores, tamanhos, quantos dias cabem), o formato do arquivo da última cópia, os textos de erro, se um caso de
emulador novo vale a pena, e a numeração da decisão. Se a Propriedade passar de 6 KB com muitos tipos, reduzir os meses
guardados em vez de cortar tipos.

## Calls que eu fiz (o Isaac pode trocar)

- 6 meses (atual + 5), cada mês começando no dia em que o Salário cai (dia de Ajustes só como reserva).
- A consulta não toca em `ULTIMO_CONTATO` nem na trava.
- Resumo guardado pela passada em vez de lido da planilha a cada pedido.
- Sem biblioteca de gráficos.
