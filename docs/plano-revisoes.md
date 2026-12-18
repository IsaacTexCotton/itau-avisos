# Plano de correção das duas revisões (18/12/2026)

Duas revisões olharam o trabalho da F0 à F2 e do emulador:
- **Revisão de código** (7 achados: R-1 a R-7, abaixo).
- **Revisão de arquitetura** (5 candidatas: A-1 a A-5, abaixo).

Este plano diz o que corrigir, em que ordem, como provar que ficou pronto e quanto custa em minutos do GitHub Actions
(o emulador leva uns 30 minutos por rodada; cada envio ao PR roda de novo).

## 1. O que cada revisão achou

### Achados da revisão de código

| Id | Gravidade | Onde | O problema, em uma frase |
|---|---|---|---|
| R-1 | Importante | `core/.../TextoAviso.kt:15` | Notificação de conversa ou lista que acumula manda o texto inteiro a cada atualização: e-mails repetidos e gasto contado duas vezes. |
| R-2 | Importante | `script/src/Codigo.js:147` | Script que já recebia avisos, ao virar 0.6.0, é tratado como "nunca chegou aviso": alerta falso em 24 h. |
| R-3 | Importante | `core/.../Diagnostico.kt:47` e `ConferirAjustes.kt:96` | O alerta de "app parecido" só olha `itau_vistas == 0`; depois de atualizar o app o contador volta a zero, com avisos já na fila. |
| R-4 | Importante | `ConferirAjustes.kt:118` | Confirmar o pacote não relê as notificações que já estão na barra: o Pix que causou o alerta pode se perder. |
| R-5 | Antigo | `OuvinteItau.kt:113` | Toda notificação de um pacote "itau" regrava o arquivo inteiro com fsync, mesmo sem mudar nada. |
| R-6 | Menor | `script/src/Regras.js:504` | O primeiro resumo do formato 4 mostra o total desde a instalação como se fosse "do dia". |
| R-7 | Menor | `OuvinteItau.kt:194` | Uma linha nula em `EXTRA_TEXT_LINES` derruba a lista toda. |

### Candidatas da revisão de arquitetura

| Id | Força | O que | Resolve também |
|---|---|---|---|
| A-1 | Forte | Módulo `Recepcao` no `core`: uma notificação, uma transação, um efeito (pedir envio, avisar pacote parecido ou nada). | R-3, R-4, R-5 |
| A-2 | Vale explorar | Tabela única de contadores (`Contadores`) que dirige arquivo, diagnóstico e contrato. | evita o espalhamento visto na F1a e na F2 |
| A-3 | Vale explorar | Dividir `RegistroAvisos` em fila e saúde do celular, atrás do mesmo `GuardaRegistro`. | prepara A-2 |
| A-4 | Vale explorar | Alertas do script decididos a partir de um estado (`EstadoDosAlertas`), e não de 7 parâmetros. | R-2 (a raiz) |
| A-5 | Especulativa | Um construtor só para as notificações locais do app. | nada urgente |

## 2. Raiz comum e princípios

- **R-2, R-3 e R-6 têm a mesma raiz:** estado que "começa em zero" na atualização (`AVISO_JA_CHEGOU`, `itau_vistas`,
  contadores do resumo anterior) foi tratado como se fosse a história inteira. Regra daqui em diante: **todo contador ou
  marca nova diz o que significa quando ainda não existe** (instalação nova, atualização, arquivo antigo), e tem teste
  para os três casos.
- **R-1 mexe numa regra do projeto** ("o texto do aviso nunca é alterado além da máscara e das quebras de linha"). A
  correção restringe, e não amplia, o que o app monta.
- **R-3, R-4 e R-5 moram no mesmo código** que A-1 reescreve. Corrigir antes e refatorar depois faria o trabalho duas vezes e
  duas rodadas caras de emulador. Por isso entram juntos (fase B).
- **O script é publicado uma vez só pelo Isaac.** Tudo o que muda no script deve entrar **antes** dessa publicação (fases A e
  D), para ele não ter de republicar.
- **Minutos do GitHub Actions:** o app e o emulador só rodam quando algo do app muda. Cada fase abaixo diz quantos PRs
  de app ela custa. Regra de trabalho: escrever tudo e os testes, rodar as checagens locais, e só então enviar ao PR.

## 3. Fases

### Fase A: script (sem emulador, barato). Script 0.6.1
Itens: **R-2**, **R-6**.
1. **R-2.** O script passa a saber que "já chegou aviso" também por rastro antigo: `AVISO_JA_CHEGOU` igual a `'1'` **ou** algum
   balde `IDS_*` guardado não vazio. Quando achar o rastro, grava `AVISO_JA_CHEGOU`.
   - Testes primeiro: (a) instalação nova sem aviso: alerta em 24 h; (b) script atualizado com `IDS_*` cheios e sem
     `AVISO_JA_CHEGOU`: alerta só em 72 h; (c) depois do primeiro envio a propriedade existe.
2. **R-6.** `contadoresDoDia` não mostra o funil quando os contadores do resumo anterior não têm as chaves do funil (primeiro
   resumo depois de virar formato 4): as linhas saem como `sem_informacao` nesse dia e o "Para olhar" não as usa.
   - Testes primeiro: resumo anterior com 5 contadores e atual com 9; e o resumo seguinte já com o funil do dia.
3. Docs: `docs/contrato.md` e `docs/formato-email.md` (uma linha cada); `CHANGELOG.md`; `VERSAO_SCRIPT` 0.6.1 e a linha do
   teste que checa a versão.
**Pronto quando:** `npm test` verde e as 4 checagens locais.
**Custo:** 1 PR, sem app e sem emulador (cerca de 5 minutos de Actions).

### Fase B: leitura da notificação (app). App 0.5.1
Itens: **A-1** (que absorve **R-3**, **R-4**, **R-5**), **R-1**, **R-7**.
1. **A-1: `Recepcao` no `core`.** Interface: `receber(registro, notificacao?, formato, aoVivo, pacoteConfirmado) -> Efeito`, com
   `Efeito` = `PedirEnvio`, `AvisarPacoteParecido` ou `Nada`. Uma transação do registro por notificação (hoje são 3 a 4
   reescritas com fsync). `OuvinteItau` fica só com copiar os extras e executar o efeito.
   - Testes primeiro, no `core` e sem Robolectric: passam os casos de `FunilLeituraAppTest` e `PacoteParecidoTest`
     (aviso, sem texto, resumo, segurança, repetido, parecido sem toque, parecido confirmado).
   - **Comportamento não muda** no primeiro commit do PR; os achados entram nos commits seguintes.
2. **R-5.** O pacote parecido já conhecido não regrava o arquivo (a decisão acontece dentro da transação única).
   Teste: 50 notificações do mesmo pacote parecido fazem 0 gravações extras.
3. **R-3.** O alerta e o problema do diagnóstico exigem também que **não haja aviso do pacote esperado na fila**. Um só
   predicado no `core` (`semSinalDoItauEsperado`), usado pelo diagnóstico e pelo efeito `AvisarPacoteParecido`. Testes: app
   atualizado com 40 avisos na fila e itau_vistas 0 não alerta; instalação nova com parecido alerta.
4. **R-4.** Ao confirmar, o app pede a releitura das notificações ativas (religa a leitura, que já relê a barra). Teste no
   Robolectric: notificação do pacote parecido já na barra vira aviso depois da confirmação. Caso do emulador (12) ganha:
   o aviso postado antes do toque vira e-mail sem postar outro.
5. **R-1.** No estilo mensagens o texto é só a **última** mensagem não vazia (some a regra "conversa inteira"); no estilo lista
   fica como está (as linhas de um aviso só). Nada se reescreve. Testes primeiro: duas atualizações da mesma chave de uma conversa
   dão dois textos sem repetição. **Ponto aberto:** não sabemos qual estilo o Itaú usa de verdade. O diagnóstico já mostra
   `formato_notificacao` (estilo e vezes lidas); olhar isso no primeiro relatório do Redmi e rever se for lista que acumula.
6. **R-7.** `it?.toString().orEmpty()` e filtrar vazios. Teste com lista contendo nulo (Robolectric).
7. Docs: `CHANGELOG.md` (0.5.1), `docs/roteiro-redmi.md` (o toque agora relê a barra), emulador (caso 12 atualizado).
**Pronto quando:** `core:test`, Robolectric e lint verdes, e o emulador verde com o caso 12 novo.
**Custo:** 1 PR de app, com 1 rodada de emulador se o envio já estiver completo (evitar pushes parciais).

### Fase C: contadores e registro (refatoração). Decisão D13 pendente
Itens: **A-2**, **A-3**.
- **A-2 (`Contadores`):** uma tabela (nome do contrato, tipo `SOMA` ou `DE_AGORA`, texto do diagnóstico) que dirige o
  arquivo, o relatório e o `situacao` do pedido; o script mantém a lista dele, e `exemplos/pedido-app.json` amarra os dois.
  Teste: um só prova que todo contador da tabela vai ao arquivo, ao relatório e ao pedido.
- **A-3 (fila e saúde):** `RegistroAvisos` vira `FilaDeAvisos` e `SaudeDoCelular` sob o mesmo `GuardaRegistro`; o arquivo
  continua um só, com seções, e **arquivo antigo carrega igual** (teste com um arquivo da 0.4.x e da 0.5.0).
- **Decisão D13 (para o Isaac):** fazer a fase C **antes** ou **depois** da primeira Release?
  - Antes: ainda não há aparelho com arquivo guardado, então formato de arquivo se muda sem migrar.
  - Depois: atrasa a Release por um trabalho que ninguém vê, e gasta minutos.
  - **Recomendação: depois.** O carregador já aceita arquivo antigo (linha por linha), e a fase C é feita com testes de carga de
    arquivo antigo. Se o Isaac demorar nos passos dele (chave e cadastro), dá para adiantar sem custo para ele.
**Pronto quando:** testes de carga de arquivo antigo, `core:test`, Robolectric e emulador verdes.
**Custo:** 1 PR de app grande (ou 2: A-2 e A-3 separados, pelo risco).

### Fase D: alertas do script (sem emulador). Script 0.6.2, antes da publicação
Item: **A-4**.
- `EstadoDosAlertas` puro: `decidir(estado, envio, agora) -> { alertas, estado }`. `Codigo.js` vira adaptador fino que lê e
  grava as Propriedades. Os testes de alerta deixam de montar Propriedades falsas.
- **Sem mudar nenhum alerta nem e-mail:** a rede de proteção são os testes de `resumo.test.js` e `hostil.test.js` existentes,
  que têm de passar sem alteração (depois só se movem).
**Pronto quando:** `npm test` verde sem mudar as expectativas; `VERSAO_SCRIPT` 0.6.2.
**Custo:** 1 PR de script (barato). **Fazer logo depois da fase A, para o Isaac publicar o script uma vez só.**

### Fase E: notificações locais (A-5). Fica na lista de espera
Só vale se aparecer um quarto alerta local. Hoje 3 blocos quase iguais em `ConferirAjustes.kt` e nada pede a mudança.
Entra junto com a fase B se a refatoração ali tocar nesses blocos; senão, não fazer.

## 4. Ordem e dependências

```
A (script: R-2, R-6) ─► D (script: A-4) ─► [Isaac publica o script uma vez]
B (app: A-1 + R-1, R-3, R-4, R-5, R-7) ─────────────────────────────┐
                                                                     ▼
                       [Isaac: chave, segredos, cadastro] ─► F4: primeira Release
C (A-2, A-3) ── depois da Release (D13), com teste de arquivo antigo
E (A-5) ── só se pedir
```

| Fase | Itens | Muda | Versão | PRs com emulador | Antes da Release? |
|---|---|---|---|---|---|
| A | R-2, R-6 | script | script 0.6.1 | 0 | Sim |
| D | A-4 | script | script 0.6.2 | 0 | Sim |
| B | A-1, R-1, R-3, R-4, R-5, R-7 | app | app 0.5.1 | 1 | Sim |
| C | A-2, A-3 | app | app 0.6.0 | 1 ou 2 | Não (D13) |
| E | A-5 | app | (junto de outra) | 0 | Não |

Total antes da Release: 2 PRs de script (baratos) e 1 PR de app (uma rodada de emulador). O que o Isaac precisa fazer
(chave, segredos, cadastro no console, publicar o script) não depende destas fases e pode andar em paralelo.

## 5. Como cada achado fica provado

| Id | Teste que prova | Onde |
|---|---|---|
| R-1 | Duas atualizações da mesma conversa não repetem texto | `core` (`TextoAviso`) e Robolectric |
| R-2 | Script atualizado com `IDS_*` cheios não alerta em 24 h | `script/test/resumo.test.js` |
| R-3 | App atualizado com avisos na fila não alerta o parecido | `core` (`Recepcao` e `Diagnostico`) |
| R-4 | Aviso já na barra vira e-mail depois do toque | Robolectric e emulador (caso 12) |
| R-5 | 50 notificações do mesmo parecido: zero gravações extras | `core` (`Recepcao`, contando gravações) |
| R-6 | Primeiro resumo do formato 4 sem funil falso | `script/test/resumo.test.js` |
| R-7 | Lista com nulo mantém as outras linhas | Robolectric |
| A-1 | Casos do funil e do parecido passam sem Robolectric | `core` |
| A-4 | Os testes de alerta existentes passam sem mudar | `script/test` |

## 6. O que fica fora (de propósito)
- A duplicação Kotlin e JS da máscara e do contrato: é um seam real com dois adapters, amarrado por `exemplos/`.
- Reescrever as telas do app: nenhuma das revisões apontou problema ali.
- Aceitar o aviso da conversa inteira: só se o Redmi mostrar que o Itaú usa um estilo que exige isso (ponto aberto de R-1).
