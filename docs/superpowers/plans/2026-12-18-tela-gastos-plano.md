# Plano: tela "Gastos" no app

Desenho aprovado: `docs/superpowers/specs/2026-12-18-tela-gastos-design.md`. Decisão do mês: `docs/adr/0001-mes-comeca-no-salario.md`.
Vocabulário: `CONTEXT.md` (categoria, não "tipo"; gasto do mês; mês financeiro).

Regras de trabalho (do `CLAUDE.md`): uma tarefa por vez; teste primeiro quando a regra é pura; duas correções que falham = recomeçar a tarefa;
nada de chave, cartão ou conta em código, teste ou log; toda mudança visível vai em `CHANGELOG.md` ("Não publicado").
Duas entregas, **script primeiro**: PR 1 (tarefas 1 a 5, só script e docs) e PR 2 (tarefas 6 a 10, app).

## Formato do resumo que o script guarda e o app lê (valores em **centavos**, inteiros)

```json
{ "formato": 1, "gerado_em": "2027-01-10T15:00:00-03:00", "mes_atual": "2027-01", "inicio_mes_atual": "2027-01-07",
  "dias_decorridos": 4,
  "meses": [ { "mes": "2027-01", "inicio": "2027-01-07", "recebi": 420000, "salario": 350000, "outras": 70000, "rendimento": 1200,
               "gastei": 315000, "sobrou": 105000, "sem_categoria": 6500, "gastei_ate_o_mesmo_ponto": 98000 } ],
  "por_categoria": [ { "categoria": "Mercado", "valores": [48000, 42000] } ],
  "dias": [ { "d": "2027-01-07", "v": 4500 } ],
  "a_classificar": 2, "sem_salario_ha_dias": null }
```
`meses` do mais novo ao mais velho (até 6); cada `valores` na mesma ordem de `meses`. Sem descrição, loja nem texto de aviso.
`gastei_ate_o_mesmo_ponto` só existe para os meses que não são o atual (o gasto deles até o mesmo número de dias do atual).
`sem_salario_ha_dias` é um número só quando passaram mais de 40 dias sem Salário. Exemplo comum aos dois lados: `exemplos/resposta-consulta.json`.

## PR 1: script 0.8.0 (sem mexer no app)

**1. Mês financeiro começa no dia do Salário** (`script/src/Movimentos.js`; ADR 0001)
- Teste primeiro, em `script/test/movimentos.test.js`: trocar os testes do "salário adiantado e atrasado" e do "dia 31" pelos novos.
  Casos: o mês vira no dia do Salário (sábado/sexta incluídos); Salário classificado depois mantém a data do movimento; **segundo Salário
  a menos de 20 dias não abre mês**; vale e extras (Outras entradas) não abrem; sem nenhum Salário vale o dia de Ajustes (e calendário
  se vazio); dois ciclos que cairiam no mesmo ano-mês ganham rótulos diferentes (o segundo usa o mês seguinte).
- Mudar `inicioDoMes`/`mesFinanceiro`/`diasDeSalario` e `mesesFinanceiros` (Planilha.js: o "mês anterior" passa a ser o ciclo anterior, não "data menos um mês").
- Pronto quando: `cd script && npm test` verde, incluindo os testes de Painel/Resumo atualizados.

**2. Resumo e aviso de Salário** (`Planilha.js`)
- Teste primeiro: com mais de 40 dias sem Salário, o Resumo traz "Salário do mês ainda sem classificar" em destaque.
- Pronto quando: o Resumo e o exemplo `.xlsx` continuam coerentes; testes verdes.

**3. `montarMeses`** (pura, em `Planilha.js`; testada em `script/test/meses.test.js`)
- Teste primeiro, com movimentos inventados: recebi = salário + outras (inclui entradas ainda sem categoria); rendimento à parte;
  gastei inclui o sem categoria; parcela no mês dela; reembolso e estorno descontam; passagens fora; `gastei_ate_o_mesmo_ponto`;
  dias do mês atual do início até hoje (inclui dias zerados); no máximo 6 meses; mês sem dado não aparece;
  tamanho do JSON de um caso grande abaixo de 6 KB (12 categorias, 6 meses, 31 dias).
- Pronto quando: o teste confere os mesmos números do Resumo para o mesmo mês (uma fonte só, `somarMes` ampliado).

**4. Guardar na passada e responder à consulta** (`Planilha.js` `passadaPura`, `Codigo.js` `processar` e `doPost`)
- Teste primeiro (`planilha-google.test.js` e `contrato.test.js`): a passada devolve `resumoApp` só quando muda; `processar` grava a
  Propriedade `RESUMO_APP`; `doPost` com `{"formato_consulta":1,"consulta":"gastos","chave":...}` devolve `{ok:true,...}`;
  chave errada = `chave_invalida`; corpo sem os campos = `formato_invalido`; sem planilha = `sem_planilha`; sem resumo ainda = `sem_dados`;
  **a consulta não toma a trava e não muda `ULTIMO_CONTATO`**; o pedido de envio (formato 4) continua igual.
- `VERSAO_SCRIPT` = 0.8.0 (ajustar o teste que confere a versão).
- Pronto quando: `npm test` verde e `node ferramentas/checagens.js` ok.

**5. Docs e publicação do PR 1**
- `docs/contrato.md`: seção "Consulta" (pedido, resposta, erros) e a decisão nova (próximo número livre) sobre a chave abrir os totais.
  `docs/planilha.md` (regra do mês), `CHANGELOG.md`, `exemplos/consulta-app.json` e `exemplos/resposta-consulta.json`.
- Abrir o PR 1. Quando o GitHub ficar verde e for mesclado, o Isaac cola `script/src`, roda `instalarGatilhos` se pedido, e faz **nova versão
  da implantação**. A consulta só passa a responder depois da primeira passada (até 5 minutos).

## PR 2: app 0.6.0 (depois do script publicado)

**6. Contrato da consulta no core** (`core/src/main/kotlin/app/itauavisos/core/ContratoConsulta.kt`)
- Teste primeiro (`ContratoConsultaTest`): o pedido sai igual a `exemplos/consulta-app.json`; a resposta de `exemplos/resposta-consulta.json`
  vira as classes (centavos como `Long`); `ok:false` vira erro com código; JSON ilegível e `formato` desconhecido não derrubam.
- Usa `Json.ler` e o `Transporte` que já existem. Pronto quando: `./gradlew :core:test` verde (roda sem SDK).

**7. Servidor falso com redirecionamento** (`core/src/test/.../TransporteOkHttpTest.kt` ou teste novo)
- A consulta atravessa o 302 do Google como o envio. Teste primeiro com `MockWebServer`.

**8. Última cópia guardada** (core, `GuardaGastos`): arquivo privado em `filesDir`, gravação atômica, lê a anterior; teste com arquivo
  corrompido (ignora e segue sem cópia). Fora do backup (`allowBackup=false` já vale). Nada vai para log nem diagnóstico.

**9. `TelaGastos` e o botão** (`app/src/main/java/app/itauavisos/TelaGastos.kt`, `TelaAvisos.kt`, `AndroidManifest.xml`, `strings`)
- Activity no estilo atual (Views, sem biblioteca nova), registrada com `exported=false`, botão "Ver gastos" só quando o app está configurado.
- Mostra: cabeçalho do mês ("Janeiro, do dia 7"), Recebi/Gastei/Sobrou, comparação com o mês anterior (total e "até o mesmo dia"),
  categorias com barras (`View` própria) e o mês anterior ao lado, os dias, e a lista "Meses". "Sem categoria" com a dica de classificar na planilha.
- Abre mostrando a cópia, busca em segundo plano, troca ao chegar. Erros em português simples (sem internet, chave, "atualize o script" para `formato_invalido`).
  Resumo com mais de 24 horas: aviso em destaque. `sem_salario_ha_dias` presente: "Salário do mês ainda sem classificar" em destaque.
- Testes com Robolectric em `app/src/test/.../TelaGastosTest.kt`: cópia aparece na hora; sem internet mantém a cópia e avisa; dado velho em destaque;
  nada de texto de terceiros é interpretado. Estender `ProtecaoTest` para provar que a **única saída de rede** continua sendo o endereço do script.

**10. Versão, docs e publicação do PR 2**
- `versionCode` 23, `versionName` 0.6.0 (`app/build.gradle.kts`); `CHANGELOG.md` (virar a seção, se for publicar); `CLAUDE.md` e `docs/` com a tela.
- Rodar: `./gradlew :core:test`; `node ferramentas/checagens.js`; `node ferramentas/versao.js`; `cd script && npm test`. O app completo e o emulador rodam no GitHub (o emulador roda porque o app mudou).
- Depois do verde: PR 2, mesclar, `Publicar` gera a Release, o Isaac instala pelo celular.

## Como saber que está pronto

1. Na planilha de teste, com avisos inventados e um Salário classificado, a tela do Redmi mostra os mesmos números do Resumo.
2. Modo avião: a tela mostra a última cópia e diz de quando é. Dado com mais de 1 dia: aviso em destaque.
3. Script antigo com app novo: a tela diz para atualizar o script, sem travar. App antigo com script novo: o envio de avisos segue igual.
4. Nenhum log, e-mail ou diagnóstico contém a resposta da consulta.
5. Os quatro comandos do `CLAUDE.md` passam e o emulador no GitHub fica verde.

## Riscos a vigiar

- A regra nova do mês mexe nos números antigos: comparar o Resumo antes e depois com a planilha real do Isaac, antes de publicar.
- A Propriedade `RESUMO_APP` pode passar de 6 KB com muitas categorias: reduzir os meses guardados, nunca cortar categorias.
- Teste no Redmi (HyperOS) fica para o Isaac, como as outras tarefas só do aparelho.
