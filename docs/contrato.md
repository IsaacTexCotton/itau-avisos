# Contrato do envio (formato_envio 4), da consulta dos gastos (formato_consulta 1) e das escolhas (formato_escolhas 1)

O app envia por POST, em JSON, para o endereço do script publicado como app da Web
(executa como o Isaac; acesso: qualquer pessoa, protegido pela chave).
O app segue o redirecionamento 302 do Google como GET para ler a resposta.

## Pedido

```json
{
  "formato_envio": 4,
  "chave": "<chave do script>",
  "versao_app": "0.5.0",
  "pendentes_no_celular": 0,
  "avisos": [
    {
      "id": "<64 caracteres hexadecimais>",
      "sequencia": 123,
      "origem": "com.itau",
      "hora_itau": "2026-12-10T14:32:05-03:00",
      "hora_chegada": "2026-12-10T14:32:06-03:00",
      "titulo": "<título do aviso>",
      "texto": "<texto do aviso, com o cartão mascarado>"
    }
  ],
  "situacao": {
    "acesso_notificacoes": true,
    "bateria_liberada": true,
    "versao_sistema": "OS1.0.11.0.UNQMIXM",
    "autoteste": "passou",
    "hora_autoteste": "2026-12-10T10:00:00-03:00",
    "falhas_seguidas_autoteste": 0,
    "mais_antigo_esperando": "",
    "descartados_seguranca": 3,
    "valor_alterado": 1,
    "remascarados": 2,
    "retidos": 1,
    "repetidos_ignorados": 4,
    "itau_vistas": 12,
    "itau_sem_texto": 1,
    "itau_resumo_ignorado": 2,
    "pacotes_parecidos": 0
  }
}
```

- `id`: SHA-256 de `v1`, chave da notificação no Android, hora do Itaú em milissegundos
  (se vier vazia ou absurda, antes de 2000 ou mais de um dia depois da chegada: a hora em que o Android
  recebeu a notificação, e por último a hora de chegada), título e texto mascarados com `****` (o ID não usa o apelido do cartão, para não mudar com o segredo), unidos por quebra
  de linha. A mesma hora vai em `hora_itau`.
- `sequencia`: número crescente por aparelho, a partir de 1, gravado junto com o aviso (sem buraco depois de reiniciar).
- O script guarda e compara só os 32 primeiros caracteres do `id`. Com o SHA-256 isso não repete na prática;
  em teste, use IDs que diferem no começo.
- Até 50 avisos por lote. Horas com fuso e datas válidas.
- Um lote vazio (`"avisos": []`) é aceito e só registra o contato, como sinal de vida do celular.
  O app manda esse sinal a cada 12 horas quando não há nada na fila; o script alerta depois de 36 horas sem contato.
- `pendentes_no_celular`: quantos avisos continuam na fila depois deste lote.
- Exemplo exato do que o app manda: `exemplos/pedido-app.json` (testado nos dois lados).
- O script esconde de novo cartão, CPF, agência e conta no título e no texto antes de criar o e-mail.
- Apelido do cartão (decisão D3): o final de 4 dígitos chega como `#xxxx` (4 caracteres hexadecimais de um HMAC-SHA256 do
  final, com segredo guardado só no Android Keystore) ou, sem o segredo, como `****`. O script aceita `#xxxx` e não o mascara
  de novo. O contrato não muda: só o conteúdo do texto.

### Situação do celular (`situacao`, desde o formato_envio 2; os contadores, desde o 3; o funil de leitura, desde o 4)

Vai em todo envio, inclusive no sinal de vida. O script guarda a do último envio para o resumo diário
das 23h e cria um e-mail de alerta quando algo muda para pior (docs/formato-email.md).

- `acesso_notificacoes`: o acesso a notificações do app está ligado.
- `bateria_liberada`: o Android liberou o app da otimização de bateria.
- `versao_sistema`: a versão do sistema que o celular mostra (`Build.DISPLAY`), ou vazio.
- `autoteste`: resultado do último autoteste: `passou`, `falhou`, `sem_acesso`, `sem_permissao` ou `nao_rodou`.
- `hora_autoteste`: quando saiu esse resultado, ou vazio.
- `falhas_seguidas_autoteste`: quantas falhas seguidas, zerando quando um teste passa.
- `mais_antigo_esperando`: chegada do aviso mais antigo que continua no celular depois deste lote, ou vazio.

Contadores (formato_envio 3; cada um é um inteiro de 0 para cima, todos obrigatórios):

- `descartados_seguranca`: avisos de segurança (código, token, senha...) que o celular barrou e nunca gravou. Soma desde a instalação.
- `valor_alterado`: avisos novos em que a máscara mexeu num valor em reais (a máscara valeu). Soma desde a instalação.
- `remascarados`: avisos já guardados que foram mascarados de novo ao carregar, porque a máscara de hoje pega mais. Soma desde a instalação.
- `retidos`: quantos avisos estão RETIDOS agora no celular (não puderam sair; nunca são apagados). É o número de agora, não uma soma.
- `repetidos_ignorados`: vezes em que um aviso com ID já guardado chegou ao vivo (não numa releitura da barra) com outra
  hora de postagem do Android e foi ignorado. Soma desde a instalação.

Funil de leitura (formato_envio 4, decisão D11; cada um é um inteiro de 0 para cima, todos obrigatórios). Diz em que ponto
um aviso do Itaú deixa de aparecer: `itau_vistas` igual a zero é fonte ou permissão; vistas acima de zero e nenhum aviso é leitura
ou filtro; aviso gravado e e-mail ausente é envio.

- `itau_vistas`: notificações do app do Itaú (o pacote esperado ou um confirmado) que o Android entregou ao app na hora (a
  releitura da barra não conta). Inclui as que não viraram aviso. Soma desde a instalação.
- `itau_sem_texto`: dessas, as que vieram sem título e sem texto em nenhum campo (nem texto grande, linhas, mensagens, subtexto ou
  resumo) e por isso não viraram aviso. Soma desde a instalação.
- `itau_resumo_ignorado`: dessas, os resumos de grupo (o Android também cria alguns sozinho), que não são aviso. Soma desde a instalação.
- `pacotes_parecidos`: quantos apps com "itau" no nome que não são o esperado esperam o toque do Isaac em "Usar este app como o
  Itaú" agora. É o número de agora, não uma soma. O nome do pacote nunca sai do celular.

O app pede um envio na hora quando perde o acesso ou a liberação de bateria e quando o autoteste falha,
para o alerta não esperar o sinal de vida de 12 horas.

### Versões aceitas

O app 0.5.0 em diante manda o formato_envio 4. O script 0.6.0 em diante aceita o 1 (sem `situacao`, como o app 0.3.6
e anteriores), o 2 (app 0.3.7 em diante, com `situacao` obrigatória e nos tipos acima, sem os contadores), o 3 (app 0.4.0
em diante, com `situacao` e os cinco contadores obrigatórios) e o 4 (com `situacao`, os cinco contadores e os quatro do funil
obrigatórios). Outro número: `formato_invalido`.

Decisão (dezembro de 2026): o formato 3 só acrescenta os contadores à `situacao`; o resto do pedido, a resposta, os erros
e o formato do e-mail do aviso (formato 1) não mudam. Os contadores servem ao resumo diário e ao Claude (docs/registro-claude.md).

Decisão D11 (17/12/2026): o formato 4 só acrescenta os quatro contadores do funil à `situacao`; o resto do pedido, a resposta,
os erros e o formato do e-mail do aviso (formato 1) não mudam.

Ordem de instalação: publique o script novo antes de instalar o app novo. O script 0.2.0 recusa o formato 2 com
`formato_invalido`, e o app para de enviar até alguém tocar em "Tentar de novo" (a tela explica isso).
O formato 1 continua igual ao de antes; ver o histórico do repositório.

## Resposta

```json
{ "ok": true, "versao_script": "0.4.0",
  "resultados": [ { "id": "...", "situacao": "criado", "gmail_id": "..." } ] }
```

`situacao` é `criado` ou `ja_existia`. O app só marca um aviso como entregue com essa resposta e um `gmail_id` não vazio, e só para avisos daquele lote.
Um aviso do lote que não aparece em `resultados` continua na fila.

Qualquer resposta que não seja esse JSON (página de login do Google, erro HTTP, sem rede) deixa tudo
na fila e o envio é tentado de novo mais tarde.

## Erros

| erro | quando | o que o app faz |
|---|---|---|
| `chave_invalida` | chave ausente, errada ou não configurada no script | para de enviar e mostra o problema |
| `formato_invalido` | corpo não é JSON, `formato_envio` não é 1, 2, 3 nem 4, ou algum campo (inclusive da `situacao`) está fora do formato | para de enviar e mostra o problema |
| `lote_grande` | mais de 50 avisos | divide o lote ao meio e tenta de novo |
| `ocupado` | outro envio está em andamento há mais de 30 segundos | tenta de novo mais tarde |
| `falha_gmail` | o Gmail recusou a criação, ou outra falha interrompeu o lote; `resultados` traz o que já foi criado | marca os criados e tenta o resto depois |

## Consulta dos gastos (formato_consulta 1, script 0.8.0; campos a mais no 0.9.0)

A tela "Gastos" do app pergunta ao script pelos totais do mês. É um pedido à parte, no mesmo endereço, e **não é um envio**: não
traz avisos, não cria e-mail e não muda nada.

```json
{ "formato_consulta": 1, "consulta": "gastos", "chave": "<chave do script>" }
```

Exemplo comum aos dois lados: `exemplos/consulta-app.json` (o app precisa montar o pedido igual a ele; a chave do exemplo é só de teste).

Resposta:

```json
{ "ok": true, "formato_consulta": 1, "gastos": { "...": "o resumo guardado pela passada" } }
```

`gastos` é o JSON que a passada do script grava na Propriedade `RESUMO_APP` (até 6 KB). Todos os valores são **centavos inteiros**.
Campos: `formato` (1), `gerado_em`, `mes_atual`, `inicio_mes_atual`, `dias_decorridos`, `meses` (do mais novo ao mais velho, até 6;
cada um com `mes`, `inicio`, `recebi`, `salario`, `outras`, `rendimento`, `gastei`, `sobrou`, `sem_categoria` e, nos meses que não são o
atual, `gastei_ate_o_mesmo_ponto`), `por_categoria` (cada `valores` na mesma ordem de `meses`), `dias` (o gasto de cada dia do mês atual,
do início até hoje), `a_classificar` e `sem_salario_ha_dias` (número só quando passaram mais de 40 dias sem Salário; senão `null`).
`dias` traz, no máximo, os **últimos 45 dias** do mês atual (e só os últimos 14 se o resumo precisar encolher, ver abaixo): num mês aberto
há muito tempo (Salário sem classificar) ele não vai do início do mês. Para saber se veio completo, compare `dias.length` com
`dias_decorridos`; se for menor, a lista está cortada e o app deve dizer que mostra só os últimos dias.
Desde o script 0.9.0, para a comparação "até o mesmo dia" (o app 0.6.0 e o 0.7.0 ignoram esses campos, e o app 0.8.0 funciona sem eles):
`dias_do_mes_anterior` é a lista de centavos de cada dia do mês **imediatamente anterior**, do início dele à véspera do atual (`[]` se
esse mês não tem linhas ou passa de 45 dias), e soma o `gastei` dele; em cada item de `por_categoria`, `ate_hoje` é o gasto do mês atual
até hoje e `ate_o_mesmo_ponto`, só quando existe o mês anterior, o gasto dele até o mesmo número de dias (uma categoria em que compra e
estorno se anulam no mês continua na lista se algum desses dois não é zero). `gastei_ate_hoje` é o total do mês atual até hoje e vale mesmo
com `dias` cortado. `mes_anterior` é o nome do mês financeiro anterior, com ou sem linhas: é o ciclo que veio antes, que pode pular um mês
do calendário (Salários em 31/01 e 01/03). `primeiro_gasto` é o dia do primeiro gasto registrado (`null` se não há nenhum), sem contar
Salário nem parcela, que podem ser lançados depois com data de antes: se ele é posterior ao `inicio` do mês anterior, aquele mês foi
registrado só em parte e o app não compara.
O `gastei` e os `valores` do mês atual incluem a parcela que ainda vai vencer neste mês (até a véspera do próximo Salário esperado, um mês depois do
último; as de depois já são dos meses seguintes); `dias`, `ate_hoje` e `gastei_ate_hoje` não. A diferença é o que ainda vence.
`recebi` é `salario` + `outras`; o `rendimento` dos cofrinhos fica à parte. Não há descrição, loja nem texto de aviso.
Exemplo completo: `exemplos/resposta-consulta.json`.

| erro | quando | o que o app faz |
|---|---|---|
| `chave_invalida` | chave ausente, errada ou não configurada | mostra o problema; mantém a última cópia |
| `formato_invalido` | `formato_consulta` não é 1, ou `consulta` não é `gastos`, ou o corpo não é um objeto | "atualize o script" (um script antigo responde assim a qualquer consulta) |
| `sem_planilha` | o script não tem planilha ligada | diz que falta ligar a planilha |
| `sem_dados` | a planilha existe, mas a passada ainda não guardou o resumo (até 5 minutos depois de publicar) | diz para tentar de novo em alguns minutos |

O resumo guardado tem no máximo 6 KB. Passando disso, saem primeiro os meses mais velhos (nunca o atual; se sair o mês anterior, saem junto
os dias dele e o `ate_o_mesmo_ponto`), depois sobram só os últimos
14 dias e, por fim, as menores categorias viram uma só, **"Outras categorias"**, que soma os valores (se você já tem uma categoria com
esse nome, a soma vai para a linha dela: nomes nunca se repetem). Nenhum valor se perde. Se nem assim couber, o script não grava o resumo
e a consulta segue devolvendo o anterior.

Como o resumo é guardado pela passada e não lido na hora, o atraso é de até 5 minutos (o mesmo da classificação), e `gerado_em` diz
de quando é. A passada regrava o resumo quando algo muda e, no mínimo, de 6 em 6 horas; um `gerado_em` com mais de 24 horas quer dizer
que a passada parou (o app avisa em destaque).

A consulta **só confere a chave**: não toma a trava do envio e **não atualiza `ULTIMO_CONTATO`**. Esse sinal é do app lendo
notificações; quem só abriu a tela não pode calar o alerta de silêncio. A resposta nunca vai para o log nem para o diagnóstico.

Versões: o pedido de envio (`formato_envio 4`) **não muda**. App antigo com script novo segue enviando como antes; app novo com
script antigo recebe `formato_invalido` na consulta e a tela diz "atualize o script", sem afetar o envio.

Decisão D14 (18/12/2026): **a chave do script passa a abrir também os totais.** Antes ela só deixava entregar avisos (escrever); agora
quem tem a chave também lê os totais do mês (categorias e valores, sem descrição, loja nem texto de aviso). Aceito pelo Isaac: a chave
já fica só no armazenamento do app e nas Propriedades do script, e o endereço do script continua sendo a única saída de rede do app.

## Escolhas de categoria (formato_escolhas 1, script 0.10.0)

O app manda a categoria que o Isaac escolheu para cada aviso. É um pedido à parte, no mesmo endereço, sempre depois dos avisos.

```json
{ "formato_escolhas": 1, "chave": "<chave do script>",
  "categorias": ["Mercado", "..."],
  "escolhas": [ { "id": "<id do aviso>", "categoria": "Mercado", "reembolso_de": "", "sinal": "saida", "vez": 1798000000000 } ] }
```

Exemplo comum aos dois lados: `exemplos/escolhas-app.json`.

- `categorias`: as de saída que o app conhece. O script acrescenta em Ajustes as que faltarem; nunca apaga nem renomeia.
- `id`: o mesmo do aviso (64 caracteres hexadecimais). `categoria` vazia devolve o movimento para "sem categoria".
- `reembolso_de`: só com `categoria` igual a `Reembolso`; é a categoria de saída que ele desconta.
- `sinal`: `saida` ou `entrada`, como o app leu no aviso ou como o Isaac disse; o script segue. `nenhum`: a categoria decide.
- `vez`: inteiro que cresce a cada escolha no celular. Se dois pedidos chegam trocados, fica a escolha de `vez` maior.
- O estorno de uma compra vai com a sua própria escolha, igual à da compra: os dois lados nem sempre ligam um ao outro.
- `lancar` (opcional): `{ "centavos", "hora", "descricao" }`, para o salário que o Itaú não avisou. O `id` é sorteado pelo app.
  Com `"origem": "extrato"` (script 0.11.0) é uma linha do extrato em PDF que o Isaac confirmou: o `id` vem do dia, do valor, do tipo e do
  começo da descrição, então a mesma linha tem sempre o mesmo; a `hora` é meio-dia, porque o extrato só traz o dia; e a `descricao` é só o
  tipo ("Compra no débito", "Pix enviado"...). O script 0.10.0 aceita o pedido, mas trata a linha como lançamento à mão.
- No máximo 50 escolhas por pedido. **Loja, pessoa e texto do aviso nunca vão**, nem os do extrato: ficam no celular.

Resposta: `{ "ok": true, "formato_escolhas": 1, "recebidas": ["<id>", "..."] }`. "Recebida" quer dizer guardada na fila do script; a passada
aplica em até 5 minutos. Repetir a mesma escolha não muda nada, e a última vale.

| erro | o que o app faz |
|---|---|
| `chave_invalida`, `sem_planilha` | guarda as escolhas e explica na Lista de gastos |
| `formato_invalido` | script anterior ao 0.10.0 (ou pedido estranho): guarda as escolhas e pede para publicar o script |
| `ocupado`, `fila_cheia` | tenta de novo sozinho |

Um problema aqui **nunca para o envio dos avisos**, e uma escolha não entregue nunca é apagada do celular.

Decisão D15 (22/12/2026): **a chave do script passa também a gravar a categoria** (e o salário sem aviso). Antes ela entregava avisos e lia
totais (D14). Quem tem a chave não consegue ler loja, pessoa nem texto, nem apagar um movimento. Aprovado pelo Isaac.

**Apagar o histórico** (app 0.13.0) usa este mesmo pedido: cada gasto apagado vai como `Ignorar (não é movimento)`, com o `lancar` da
importação no que não teve aviso: a linha que ainda não chegou à planilha entra já ignorada, em vez de esperar 2 dias na fila. A linha continua na planilha e deixa de contar. O Desfazer manda a categoria de antes, com `lancar` se não houve aviso.
