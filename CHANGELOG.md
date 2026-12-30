# Registro de mudanças

Segue o formato Keep a Changelog e versões SemVer.

## [Não publicado]

### Adicionado (publicação do script)
- **O GitHub publica o script sozinho** quando a mudança entra na main, no mesmo endereço, sem copiar e colar. Confere antes e depois, e volta à
  versão anterior se algo falhar. A autorização é feita uma vez (`docs/publicar-script.md`).

## [0.20.0] - 2026-12-30

### Alterado (app 0.20.0, a fatura só no mês em que vence)
- **O Livre para gastar só desconta a fatura no mês em que ela vence.** O mês vira no dia do seu salário, ou no dia 1 se não há salário no app. A que já
  venceu continua descontando até você pagar.
- **A fatura que espera fica avisada** embaixo do número: "A fatura de R$ 500,00 vence em 10/01 e ainda não descontei." Em Livre para gastar, ela aparece
  depois do total.
- Compra à vista no cartão do Itaú desconta na hora: o aviso não diz se foi no débito, e o dinheiro pode já ter saído. O extrato resolve.
- Se você pagar a fatura do Itaú antes do mês dela, o Itaú não avisa: o Livre fica alto até você colocar o extrato ou conferir. A tela diz isso.

## [0.19.0] - 2026-12-29

### Adicionado (app 0.19.0, suas categorias)
- **Criar as suas categorias, dentro de Outros**: ao pôr um card em Outros, ele já fica guardado, e o app pergunta se você quer dar um nome. Escolha uma
  das suas ou toque em Criar. Se não quiser, não precisa fazer nada: pegue o próximo card, e as nove voltam. Um Desfazer só volta tudo.
- **O que já estava em Outros pode ir junto**: ao criar, o app mostra esses gastos, com os do mesmo nome primeiro e nada marcado. Você marca quais
  também entram, e os meses de antes se acertam.
- **As suas valem em tudo**: ganham uma linha em Onde foi, e aparecem na Lista de gastos, no reembolso, na fatura de outro cartão e nos botões da notificação.
- **Mudar o nome, juntar com outra ou apagar**: em Onde foi, toque na categoria. Mudar o nome não mexe em nenhum número. Juntar e apagar levam os gastos
  para onde você disser, e o total do mês não muda; isso não dá para desfazer, e a confirmação avisa.
- São até 20, com nomes de até 24 letras. O app não aceita um nome que já existe, e avisa quando ele é parecido com outro.
- **O Pix pergunta sempre**: se você pôs um Pix numa das suas, o próximo para o mesmo nome não entra sozinho. Compra no cartão continua sendo lembrada pelo lugar.

### Alterado (app 0.19.0)
- Uma categoria nova, e Outros junto, só voltam à comparação com o mês passado quando o mês passado inteiro já tinha a categoria.
- O nome fica só no celular: na planilha a categoria aparece com um código, como `cat-abc234`. Num celular novo ela aparece como "Sua categoria", com os
  mesmos números, e você pode dar o nome de novo.

## [0.18.0] - 2026-12-29

### Adicionado (app 0.18.0, Divisão)
- **O lugar Divisão**, para o Pix em que você devolve a parte de alguém: ele não conta no Gastei e sai do Recebi. Com um Pix enviado na mão,
  Divisão aparece na linha de É meu, no lugar de Ignorar, que continua nos outros cards e na Lista de gastos.
- **Embaixo do Recebi, "Já sem R$ X que devolvi"**, quando os números já descontaram. Se você devolveu mais do que recebeu no mês, o Recebi aparece
  negativo e a tela diz por quê.
- **As devoluções antigas**: depois de uma escolha de Divisão, o app mostra os outros Pix para o mesmo nome e onde cada um está. Você marca quais
  também foram, e os meses de antes se acertam. Vários Pix num card só pedem confirmação.
- **O app sugere, e não põe sozinho**: quem já teve uma devolução passa a ter Divisão no primeiro botão da notificação, e o nome passa a perguntar sempre.

### Alterado (app 0.18.0)
- Na planilha não muda nada: a devolução vai como Outras entradas, com valor negativo. Os totais do mês saem certos, mas "Gastei hoje" e "Gastei nos
  últimos 7 dias" da planilha ainda a contam, porque olham só o tipo da linha.

## [0.17.0] - 2026-12-28

### Adicionado (app 0.17.0, Livre para gastar)
- **Quanto está livre para gastar**, no alto da primeira tela: o que há na conta menos as faturas dos cartões. Você digita o saldo e as faturas;
  daí em diante o app desconta o que sai, soma o que entra, e o extrato confere. Se a conta está no limite, o número aparece negativo.
- **Conferir com o Itaú**: digitar o saldo de novo troca a conta de antes, sem virar gasto nem recebimento. Um erro nunca passa para a frente.
- **A fatura do cartão de outro banco**: você digita uma vez por mês, com o nome que quiser para o cartão. Ela conta como gasto no mês em que
  vence, na categoria que você escolher. Dá para mudar o total, o vencimento, a categoria e o nome a qualquer hora, e ter mais de um cartão.
- **O lugar Fatura**, ao lado de É meu: arraste o Pix que pagou a fatura. Ele só dá baixa nela, sem contar duas vezes. Pode ser em partes: o
  lugar mostra quanto já foi, como "29 de 359".
- **A tela Livre para gastar mostra de onde vem o número**, e pergunta quando não sabe se um aviso já está no saldo do extrato.
- O saldo, o nome do cartão e as faturas do Itaú ficam só no celular. Para a planilha vai só a linha do gasto da outra fatura, sem o nome do cartão.

### Alterado (app 0.17.0)
- Saem "Sobra" e "Ainda vence", que não eram o que havia na conta. No Ritmo do mês entra a frase "Recebi R$ X a mais do que gastei", ou o contrário.
- Depois de digitar o saldo, Recebi e a comparação com o mês passado descem para o Ritmo do mês.
- "Apagar tudo" apaga também o saldo e as faturas, e o Desfazer devolve.
- Um extrato sem nada novo também pode ser marcado como conferido para o saldo.

## [0.16.0] - 2026-12-28

### Adicionado (app 0.16.0, Guardado)
- **Quanto você tem guardado nos cofrinhos do Itaú**, numa linha da primeira tela. Você digita o total uma vez; daí em diante o app soma o que
  você guardou e tira o que retirou, pelo extrato em PDF. O rendimento não vem no extrato: entra quando você corrige o valor.
- **A tela Guardado mostra de onde vem o número**, movimento por movimento, e até que dia a conta vale.
- **Na dúvida, o app pergunta**: se um nome é de cofrinho, ou se o movimento já estava no valor que você digitou. A resposta vale para o mesmo
  nome nos próximos extratos, e dá para desfazer ou responder de novo.
- Se falta um pedaço do extrato, um dia não bate com o saldo ou uma linha do cofrinho ficou de fora, a primeira tela avisa.
- Um extrato sem nada novo pode ser marcado como conferido, para a conta valer até ele.
- Tudo fica no celular. Nem o valor nem os movimentos vão para a planilha ou para o e-mail.

### Alterado (app 0.16.0)
- "Apagar tudo" apaga também o valor do Guardado, e o Desfazer devolve. Apagar só o extrato volta ao valor que você digitou.
- A linha do cofrinho no extrato já não é confundida com um Pix do mesmo valor.

## [0.15.1] - 2026-12-25

### Corrigido (app 0.15.1)
- **Dinheiro do cofrinho contado como gasto.** Quando o extrato traz "cofrinhos" só na descrição ("DINHEIRO GUARDADO", por exemplo), a linha agora
  vira "É meu" sozinha. Vale quando o tipo só fala em guardar, retirar, transferir ou aplicar. Com qualquer outra palavra, como rendimento,
  IR, pagamento ou tarifa, o app continua perguntando.
- As linhas assim que já esperavam categoria viram "É meu" uma vez, ao abrir o app. O que você escolheu não muda.
- **O botão Atualizar tem o nome escrito** embaixo do desenho, na primeira tela. Os avisos mandavam tocar em "Atualizar", e só havia o desenho.

## [0.15.0] - 2026-12-24

### Adicionado (app 0.15.0, um card por lugar)
- **Um card por lugar ou pessoa.** Os gastos do mesmo lugar que esperam categoria viram um card só, com a soma e quantas vezes. Uma escolha
  vale para todos os que o card mostra, também nos Pix. O próximo Pix da mesma pessoa continua perguntando.
- **Primeiro o que mais pesa no mês.** Os gastos antigos vêm depois e podem esperar.
- **Quantos vão mudar, antes do toque**, e o botão "Ver os 12" para separar só os que são diferentes.
- **Depois:** manda para o fim da fila um nome que você não reconhece.
- É meu e Ignorar, num card de vários, pedem confirmação, porque tiram do total. Salário e Reembolso perguntam qual deles.
- Ao guardar um extrato, o app diz em quantos cards ele coube e quantos já entraram na categoria do lugar.

### Alterado (app 0.15.0)
- Responder na notificação vale só para aquele gasto, também em "Outra", que abre o app. Os antigos do mesmo lugar esperam no app.
- O lembrete da noite conta só o que chegou por aviso, sem cobrar o extrato inteiro.
- "Este e os próximos" diz, antes e depois, quantos outros gastos mudam junto.
- Na Lista, tocar no aviso que o extrato já trazia explica por que ele não conta, com a opção "São dois gastos".

### Corrigido (app 0.15.0)
- **Gasto contado em dobro:** o aviso que o extrato já trazia voltava a contar ao corrigir o lugar com "este e os próximos".
- **Pagamento de cartão de loja ou de outro banco** saía do total sem perguntar. Agora só a fatura do Itaú vira "É meu" sozinha.
- **Cartão de débito sem o nome da loja** também era tratado como fatura. Agora pergunta.
- **Estorno do extrato** podia seguir uma compra de nome só parecido. Agora o nome tem de ser o mesmo, e a compra, uma só.
- O que a versão anterior tinha posto errado nesses dois casos volta para os cards uma vez, ao abrir o app.
- **Estorno que chega por aviso:** volta para os cards junto com a compra ao desfazer, e desconta também da compra que o extrato já tinha trazido.
- Desfazer leva junto o que entrou por aquela escolha enquanto isso.

## [0.14.0] - 2026-12-24

### Corrigido (app 0.14.0, conferência do extrato)
- **Dias que não batiam com o saldo, com as linhas certas.** O saldo que o extrato mostra num dia nem sempre traz tudo o que foi feito nele: o que
  cai à noite entra no dia seguinte. O app agora confere esses dias junto com os vizinhos. Um valor que falta ou está errado continua
  aparecendo, a não ser que outro erro, em poucos dias, o anule.
- **Colunas de Valor e Saldo**, achadas também quando o título da página vem colado, partido ou em duas linhas.
- Cofrinho e aplicação que não mexem no saldo mostrado não atrapalham mais a conferência.
- Depois de 60 dias, apagar o extrato faz voltar a contar o aviso que ele repetia.

### Adicionado (app 0.14.0)
- **Liberar um dia** que não bate com o saldo, um por vez: o app mostra a diferença antes. É comum nos primeiros e nos últimos dias do extrato.
- Aviso de quantas linhas com valor ficaram de fora, por estarem sem data ou por o app não as entender.
- Colocar o mesmo extrato de novo não repete a linha que já entrou, mesmo que agora o app separe melhor o tipo e o nome.
- O relatório diz como achou as colunas e quantos trechos só batem junto com os vizinhos.

## [0.13.0] - 2026-12-24

### Adicionado (app 0.13.0, apagar o histórico e relatório do extrato)
- **Apagar histórico**, na Lista de gastos: "Só o que veio do extrato" ou "Tudo". O app mostra quantos gastos saem e pede uma confirmação.
  Os e-mails ficam no Gmail, e as linhas ficam na planilha, mas deixam de contar. O script não muda.
- **Desfazer por 7 dias**, no alto da Lista de gastos. Termina antes se você guardar outro extrato, para nada contar em dobro, ou se tocar em
  "Apagar de vez agora".
- **Relatório da leitura**, na tela do extrato, com o botão "Copiar relatório": diz quantas linhas falharam e por qual motivo, sem nomes,
  valores nem datas. Aparece só de abrir o PDF, sem guardar nada, e também quando a leitura falha.
- Gastos avisa enquanto os números ainda podem contar o que foi apagado.

### Alterado (app 0.13.0)
- A linha de um dia que não bate com o saldo do extrato não entra mais, para não guardar um valor errado. O botão que marcava todas saiu.
- Depois de apagar só o extrato, a linha importada de novo volta com a categoria que você tinha escolhido. Depois de apagar tudo, não.

## [0.12.0] - 2026-12-23

### Alterado (app 0.12.0, o app virou Canhoto)
- **Nome e ícone novos:** o app agora se chama Canhoto, no celular, no widget e na lista de permissões. Continua o mesmo app: instala por cima,
  com os seus dados e ajustes.
- **O app abre em Gastos.** A leitura, a proteção, o envio e os avisos lidos foram para outra tela, "Verificações", que abre pelo botão no alto,
  à direita, ou em "Mais". O ícone, o widget e a notificação fixa abrem Gastos.
- **Aviso em Gastos quando algo para:** leitura parada, envio parado ou permissão faltando aparecem logo abaixo do topo, e um toque leva a
  Verificações. Na primeira vez, é por ali que se liga a leitura e se configura o envio.
- **Visual novo em todas as telas:** topo laranja com o total do mês, letra Figtree, um desenho para cada categoria e botões iguais.
- Recebi, Ainda vence e Sobra subiram para junto do total.
- "Onde foi" mostra quadradinhos: cada um vale um valor redondo, escrito embaixo, e o traço preto continua sendo o mês passado.
- Gastou mais aparece em vinho, com seta para cima; gastou menos, em verde-azulado, com seta para baixo. As palavras continuam lá.
- Widget: topo laranja quando está lendo, branco com vinho em "Atenção" e todo vinho quando a leitura parou.
- Todas as telas têm um botão de voltar no topo. Aberta por uma notificação, ele leva a Gastos.

### Adicionado (app 0.12.0)
- Em Verificações, um botão para a permissão de notificações, quando ela falta.
- O alerta em Gastos diz o que muda para você ("Os gastos novos não estão entrando. Toque para resolver.") e tem uma seta; a causa continua em
  Verificações.
- O nome do lugar vem primeiro, escrito como nome: "Posto Avenida Exemplo" em vez de "Compra em POSTO AVENIDA EXEMPLO". Vale nos cards, na
  Lista, no extrato, nas notificações e no widget. O que é Pix, parcelado ou estorno vem depois do nome.
- "Desfazer" fica ao lado da frase que conta o que mudou, entre os cards e as categorias.
- Com o card na mão, a frase "Solte para pôr em…" aparece também em cima, onde o card não tapa.

### Corrigido (app 0.12.0)
- Sair de Verificações para copiar a chave não apaga mais o endereço digitado, e um erro aparece no próprio campo.
- O nome do lugar aparece inteiro no card também com letra grande.
- A liberação de bateria tem o mesmo nome em todas as telas (antes, "ligada" era bom numa e ruim na outra), e o ajuste 6 diz "desmarque" quando
  está errado.
- O widget não deixa mais encolher até cortar os movimentos.
- Leitor de tela e teclado: cada dia do calendário é lido de uma vez, com o dia da semana; texto comum não se anuncia mais como botão; o foco
  do teclado aparece em todos os botões.

## [0.11.0] - 2026-12-23

### Alterado (app 0.11.0, uma tela só para os gastos)
- **Gastos e Organizar gastos viraram uma tela só**: em cima quanto você gastou até hoje, depois os gastos para organizar, depois a linha do mês,
  "Onde foi", os dias e os meses. Quando não falta organizar nada, a parte dos cards some. Na tela principal há um botão só, "Gastos", que diz
  quantos faltam.
- **Para arrastar, segure o card** até ele subir. Um toque no card e outro na categoria continua funcionando. A mudança é porque a tela agora
  rola, e o dedo por cima de um card precisa poder rolar.
- **Tocar numa categoria em "Onde foi"** mostra os gastos dela, e tocar num gasto troca a categoria, como na Lista de gastos.
- Os botões de categoria não mostram mais uma soma: a do celular não era a mesma da barra. Ela aparece ao abrir a categoria.
- Cada escolha é enviada na hora. A tela avisa que as barras levam até 5 minutos para mostrá-la, ou que ela está guardada esperando o envio voltar.
- Um card pode ser dinheiro que entrou, então a tela e o lembrete da noite não chamam mais tudo de "gasto" ("5 para organizar").
- "Sobra" diz quando já desconta o que ainda vence no mês.
- Girar o celular não perde o Desfazer nem o lugar da tela, e com letra muito grande as categorias ficam em duas colunas.
- Sem internet, chave recusada e outros problemas aparecem no começo da tela, não no fim.
- "Meses" mostra por escrito quanto você gastou e recebeu, e a barra do mês atual ficou mais fácil de ver.
- "Colocar o extrato (PDF)" também abre daqui.

### Corrigido (app 0.11.0)
- Com 1 ou 3 gastos esperando categoria, o último card não aparecia (ficava com menos de um milímetro de altura). Vinha desde a 0.9.0.

## [0.10.0] - 2026-12-22

### Adicionado (app 0.10.0, extrato em PDF)
- **Colocar o extrato (PDF)**, na Lista de gastos: você escolhe o arquivo, o app lê no próprio celular, mostra cada lançamento e só guarda
  o que ficar marcado. O PDF não é copiado nem enviado. O que não tem categoria vira card.
- **Conferência pelo saldo**: o app soma as linhas e compara com o saldo de cada dia. Se um dia não fecha, ele diz qual e quanto falta, e as
  linhas dele começam desmarcadas.
- **Sem repetir**: o que já chegou por aviso começa desmarcado, o que só parece mostra com qual aviso, e o mesmo extrato colocado de novo não
  entra duas vezes.
- Cofrinho e pagamento de fatura entram como "É meu". Lançamentos futuros ficam de fora.
- O que vem do extrato fica 60 dias na lista a partir do dia em que entrou, mesmo que o gasto seja mais antigo.

### Adicionado (script 0.11.0)
- Recebe as linhas do extrato confirmadas no app (data, valor, tipo e categoria; nunca o nome da loja ou da pessoa) e as soma na tela Gastos.
  A comparação com o mês passado continua começando nos avisos, porque o extrato da conta não traz as compras no crédito.

## [0.9.0] - 2026-12-22

### Adicionado (app 0.9.0, categorias escolhidas no app)
- **Organizar gastos**: os gastos sem categoria viram cards com valor e resumo do aviso. Arraste o card até a categoria, ou toque nele e
  depois nela. Tem Desfazer, e tocar numa categoria mostra o que entrou nela, com o botão de devolver.
- **O app lembra o lugar**: compra no cartão num lugar que você já escolheu entra sozinha, marcada "posta pelo app". Pix para pessoa
  sempre pergunta.
- **Lista de gastos** dos últimos 60 dias, por dia. Tocar num gasto troca a categoria: só dele, dele e dos próximos do mesmo lugar, ou
  "perguntar sempre" para o lugar que vende de tudo. Também mostra os lugares lembrados, para esquecer um.
- **Pergunta na hora do gasto, sem som**, com dois palpites e "Outra". Com o celular bloqueado ela não aparece. Às 20h30, um só lembrete,
  se sobrou gasto sem categoria (só a quantidade).
- Dinheiro que entrou mostra Salário, Outras entradas e Reembolso (que pergunta de qual gasto desconta). "É meu" e "Ignorar" ficam numa
  fileira menor.
- Se o salário caiu e o Itaú não avisou, dá para lançá-lo na Lista de gastos.

### Alterado (app 0.9.0)
- A tela Gastos leva para os cards e para a lista, e não manda mais escolher categoria na planilha.

### Adicionado (script 0.10.0)
- Recebe do app a categoria de cada aviso (docs/contrato.md, formato_escolhas 1, decisão D15) e a põe na planilha em até 5 minutos. A
  escolha do app vale mais que a da aba Conferência. A chave do script passa a gravar a categoria; continua sem mostrar loja nem pessoa.
- Categoria nova: Compras.

## [0.8.0] - 2026-12-22

### Alterado (app 0.8.0, tela Gastos nova)
- A tela abre com **quanto gastei até hoje** e a diferença para o mês passado até o mesmo dia, em palavras, e uma linha que soma os
  gastos do mês com o mês passado em cinza.
- **Onde foi**: a categoria que mais subiu, barras com um traço no valor do mês passado até o mesmo dia, e "Sem categoria" em cinza.
- **Em que dias**: um calendário com o valor de cada dia e o total da semana, no lugar da lista de barras, e os últimos 7 dias
  contra os 7 anteriores.
- **Meses**: barra do que gastei com um traço no que recebi, e "sobrou" ou "faltou".
- "Sobrou" virou "Sobra até agora", sem destaque, e só aparece quando há entrada no mês. Saiu a frase que comparava o mês pela metade
  com o mês passado inteiro.
- Com o script 0.8.0 a tela funciona, mas mostra barras no lugar da linha e as categorias sem o traço.

### Corrigido (app 0.8.0)
- Uma parcela que ainda vai vencer neste mês não conta mais na comparação "até o mesmo dia". Antes a tela podia dizer "a mais" sem
  você ter gasto nada a mais. Ela aparece à parte, em "Ainda vence neste mês".
- Mês passado registrado só a partir do meio não entra em nenhuma comparação: a tela diz desde que dia ele foi registrado.
- Quando este mês já tem mais dias que o passado, a tela compara com o mês passado inteiro e diz isso.

### Adicionado (script 0.9.0)
- O resumo da tela Gastos ganhou os dias do mês anterior e, por categoria, o gasto até hoje e o do mês anterior até o mesmo dia
  (docs/contrato.md). Nenhuma descrição, loja ou texto de aviso. Publique o script para a tela mostrar tudo.
- Também manda o nome do mês anterior, o dia do primeiro gasto registrado e o total até hoje.

### Corrigido (script 0.9.0)
- As parcelas que vencem depois do próximo Salário não contam mais no mês atual. Antes, uma compra em 12 vezes somava as 12 no mês em
  aberto, no Resumo, no Painel e na tela Gastos.
- Uma categoria em que compra e estorno se anulam no mês não some mais da comparação.
- Sem Salário classificado e com o dia 29, 30 ou 31 em Ajustes, o "mês anterior" do Resumo podia ser o de dois meses antes.

## [0.7.0] - 2026-12-22

### Adicionado (app 0.7.0, widget da tela inicial)
- Widget "Avisos Itaú" (4×2, dá para esticar): estado da leitura ("Lendo os avisos", "Atenção: ..." ou "Leitura parada: ...",
  sempre escrito), a hora em que o widget foi desenhado ("conferido 22/12 16:15"), o último aviso com quantos esperam envio
  e os 3 últimos movimentos com valor (sinal, valor, destino ou origem, dia e hora). Um toque abre o app.
- Olho no próprio widget: mostra ou esconde valores e nomes (aparecem como "•••"). Começa escondido. O estado da leitura
  fica sempre à vista. Só o próprio app consegue trocar o olho.
- O estado vem do vigia e do autoteste, com os prazos do diagnóstico; um dia sem avisos não conta como leitura parada.
- Sem relógio próprio e sem rede: o app redesenha o widget quando já está acordado (aviso novo, vigia a cada 15 minutos,
  envio, reinício, atualização do app e tela aberta). Se o Android parar o app, o widget fica no último desenho, e a hora
  "conferido" mostra isso.
- Valor e destino são lidos do aviso já mascarado só para mostrar, nas mesmas formas que o script lê. O texto guardado e o
  e-mail não mudam, e o script e o contrato do envio também não.

## [0.6.0] - 2026-12-19

### Alterado (script 0.8.0, tela Gastos, tarefa 1)
- **O mês financeiro começa no dia em que o Salário cai** (ADR 0001), e não mais num dia fixo. Quem recebe no 5º dia útil não precisa
  acertar o dia todo mês. O "Dia do salário" de Ajustes só vale antes do primeiro Salário. Um segundo Salário a menos de 20 dias do
  anterior não abre mês; Salário em situação Histórico também conta. O "mês anterior" do Painel é o ciclo anterior. A coluna Mês é
  refeita sozinha na próxima passada, e os números dos meses antigos podem mudar.

### Adicionado (script 0.8.0, tela Gastos, tarefa 2)
- **Aviso no Resumo**: se passaram mais de 40 dias desde o último Salário classificado, a segunda linha do Resumo diz
  "ATENÇÃO: Salário do mês ainda sem classificar (há N dias)". Sem nenhum Salário classificado ainda, não há aviso (vale o dia de Ajustes).

### Adicionado (script 0.8.0, tela Gastos, tarefa 3)
- **`montarMeses`** (ainda sem uso na planilha): o resumo em centavos que a tela Gastos vai ler. Mês atual e até 5 anteriores (só com
  linhas), recebi (Salário + outras entradas), gastei, sobrou, sem categoria, gasto por categoria, gasto de cada dia do mês atual e o
  gasto do mês anterior "até o mesmo dia". Usa a mesma regra do Resumo (`efeitoDaLinha`).

### Adicionado (app 0.6.0, tela Gastos, tarefa 6)
- **`ContratoConsulta`** no `core` (ainda sem tela): monta o pedido da consulta e lê a resposta (centavos como `Long`). Resposta com erro,
  página de login do Google, JSON quebrado, campo fora do formato ou `formato` desconhecido não derruba nada; nome de categoria é só texto.

### Corrigido (script 0.8.0, tela Gastos, revisão do PR 1)
- **Dias antes do primeiro Salário** não ganham mais o rótulo do primeiro ciclo: com o primeiro Salário em 07/03 e o dia de Ajustes
  em 5, os dias 5 e 6 de março são do período anterior (fevereiro), e não se misturam com o ciclo de março.
- **Mês anterior** com um só Salário (antigo): é o período antes dele, e não o mesmo mês duas vezes.
- **Lista de dias** da tela Gastos limitada aos últimos 45 dias: um Salário sem classificar por meses não estoura os 6 KB do resumo.
- **Lançamento só com o dia** (meio-dia) de hoje, consultado de manhã, agora aparece nos dias da tela Gastos, como já aparecia no total.
- **Muitas categorias**: se o resumo passar de 6 KB mesmo com 1 mês, os dias encolhem para 14 e as menores categorias viram
  "Outras categorias" (nenhum valor se perde). Se nem assim couber, a passada não grava o resumo, em vez de estourar a Propriedade.
- **Trocar a planilha ligada** (por exemplo, da de teste para a de verdade) apaga o resumo guardado da anterior: a consulta responde
  `sem_dados` até a primeira passada da planilha nova, em vez de devolver os totais da antiga.
- Uma categoria sua chamada "Outras categorias" não vira duas linhas quando o resumo precisa juntar categorias: a soma vai para a sua.
- `docs/contrato.md` agora diz que a lista de dias traz no máximo os últimos 45 (ou 14) e como o app percebe o corte
  (`dias.length` menor que `dias_decorridos`).
- O exemplo `exemplos/resposta-consulta.json` agora fecha as contas (gastei = categorias + sem categoria), e um teste confere isso.

### Adicionado (script 0.8.0, tela Gastos, tarefa 5)
- Documentação da consulta em `docs/contrato.md` (pedido, resposta, erros) e **decisão D14: a chave do script passa a abrir também os
  totais**. Exemplos comuns aos dois lados: `exemplos/consulta-app.json` e `exemplos/resposta-consulta.json`.

### Adicionado (script 0.8.0, tela Gastos, tarefa 4)
- **Consulta "gastos"** no `doPost` (`formato_consulta` 1): devolve o resumo que a passada guardou na Propriedade `RESUMO_APP` (até 6 KB;
  passando disso, saem os meses mais velhos, nunca categorias com gasto). A passada regrava só quando algo mudou ou de 6 em 6 horas.
  A consulta só confere a chave: **não toma a trava e não muda `ULTIMO_CONTATO`**, então quem só abriu a tela não cala o alerta de
  silêncio. Erros: `chave_invalida`, `formato_invalido`, `sem_planilha`, `sem_dados`. O pedido de envio (`formato_envio` 4) não mudou.
- O script informa a versão 0.8.0.

### Alterado (script 0.8.0, tela Gastos, tarefa 3)
- **"Recebi no mês" do Resumo não conta mais o Rendimento dos cofrinhos** (Salário e outras entradas apenas), para bater com a tela Gastos.
  O Painel continua somando o Rendimento em "Entradas".

### Adicionado (script 0.7.0, planilha para o celular)
- **Aba Lançar**: formulário (valor, o que foi, categoria, meio, data) para gastos sem aviso. Marcar a caixa Lançar cria a
  linha em Movimentos (fonte Manual) já com categoria, limpa o formulário e escreve o resultado ou o erro. Entra na Conta,
  em Dinheiro ou num cartão; casa com o extrato importado depois (mudança em `casarExtrato`: linhas Manual na Conta também casam).
- **Aba Resumo**: uma tela com o último gasto registrado, gasto de hoje, dos últimos 7 dias e do mês (o que ainda não tem categoria já conta), entradas, mês anterior, saldo, maiores categorias e avisos de atenção.
- **Aba Recentes**: os 60 últimos movimentos em 5 colunas, para ler no celular. O Painel e Movimentos continuam como estavam.
- **Classificar mais rápido**: uma categoria comum escolhida no menu (na Conferência ou direto em Movimentos), sem Motivo digitado nem
  "Reembolso de", vale na primeira passada (até 5 minutos, antes 5 a 10). Reembolso, passagem, ignorar e Motivo digitado seguem
  esperando duas passadas iguais. Vale também para planilhas antigas (é só trocar os arquivos do script).
- Cuidados: o Lançar recusa qualquer data depois de hoje (pelo dia, não por 24 horas); o Recentes, com datas iguais, guarda os
  lançamentos mais novos; uma aba sua chamada Resumo, Recentes ou Lançar, com outro cabeçalho, nunca é lida nem escrita (e
  `atualizarPlanilha` avisa e a deixa quieta); o script informa a versão 0.7.0.
- `atualizarPlanilha` (rodar uma vez no editor) acrescenta as três abas a uma planilha antiga; planilha nova já vem com elas.
  Sem as abas, a passada não muda nada.

### Adicionado (app 0.6.0, tela Gastos, tarefas 7 a 9)
- **Tela Gastos** (botão "Ver gastos" na tela principal, só com o envio configurado): só leitura. Mostra o mês atual ("Janeiro, do dia 7"),
  quanto você recebeu, gastou e quanto sobrou, a comparação com o mês anterior (no mês todo e até o mesmo dia), o gasto por categoria
  (com o mês passado ao lado e barras), o gasto de cada dia, a lista dos últimos 6 meses e os lançamentos sem categoria, com a dica de
  escolher a categoria na planilha.
- Ela abre na hora com a **última cópia guardada no aparelho** (arquivo privado, fora do backup) e pergunta ao script em segundo plano.
  Sem internet, a cópia continua na tela com um aviso. Números com mais de 24 horas e "Salário do mês ainda sem classificar" aparecem
  em destaque. Erros viram frases simples ("o script publicado é antigo", "o script recusou a chave"...).
- **`BuscaGastos`** e **`GuardaGastos`** no `core`: a busca atravessa o redirecionamento do Google como o envio (a única saída de rede
  continua sendo o endereço do script) e a cópia é gravada de forma atômica.
- O texto que vem do script (nome de categoria) é só exibido: nunca vira link nem formatação.
- A cópia dos gastos é gravada com uma trava só para o app todo: se a tela for recriada (por exemplo, ao girar o celular) com uma busca em
  andamento, duas gravações não usam mais o mesmo arquivo temporário ao mesmo tempo.
- A tela separa o valor sem categoria do mês atual da contagem de lançamentos de todos os meses (antes estavam na mesma frase).
- A comparação com o "mês passado" só aparece quando o mês anterior da lista é mesmo o mês imediatamente anterior. Se um mês ficou sem
  lançamentos (o script o deixa de fora), a tela não compara com um mês mais velho como se fosse o passado.
- Nada disso muda a fila, o envio nem o diagnóstico, e a resposta da consulta nunca vai para log, diagnóstico nem e-mail.

## [0.5.1] - 2026-12-18

### Alterado (script 0.6.2, fase D do plano das revisões, A-4)
- A decisão dos alertas saiu do `Codigo.js` e foi para funções puras (`planejarAlertas` e `fecharAlertas`, em `Regras.js`), testadas
  sem Propriedades nem Gmail. **Nenhum alerta nem e-mail muda**: os testes antigos passam sem alteração. Agora é o momento de
  publicar o script no Google (0.6.2 já traz as duas fases).

### Alterado (app 0.5.1, fase C do plano das revisões, A-2)
- Os contadores do celular (`descartados_seguranca`, `valor_alterado`, `remascarados`, `retidos`, `repetidos_ignorados`, `itau_vistas`,
  `itau_sem_texto`, `itau_resumo_ignorado`, `pacotes_parecidos`) saem de uma lista só, `Contador`: o pedido do envio, o relatório do
  diagnóstico e o arquivo usam a mesma tabela. **Nada muda para quem usa**: o contrato, o relatório e o formato do arquivo são os
  mesmos, e um arquivo antigo carrega igual. Os testes provam que um contador novo só passa se estiver no arquivo, no relatório, no
  pedido e no exemplo comum com o script. (Como a 0.5.1 ainda não foi publicada, isto entra nela.)

### Corrigido (app 0.5.1, fase B do plano das revisões)
- **A-1.** Nova peça `Recepcao` no `core`: o que acontece com cada notificação (formato, funil, segurança, aviso novo, app
  parecido) é decidido numa transação só, sem nada do Android, e o app só executa o resultado. Uma notificação do Itaú passa a
  custar uma gravação do arquivo, em vez de três ou quatro. O comportamento não muda além dos itens abaixo.
- **R-1.** Estilo mensagens: o texto do aviso é só a **última** mensagem. Antes valia a conversa inteira, e uma conversa que
  acumula mandava um e-mail novo a cada mensagem com as anteriores repetidas (e o gasto contado duas vezes). Estilo lista não muda.
  Se o Itaú mandar um aviso em duas mensagens que precisam ficar juntas, o diagnóstico mostra o estilo e a regra se revê.
- **R-3.** O alerta de "vi um app do Itaú com outro nome" só vale se não houver nenhum aviso do Itaú esperado na fila. Antes, ao
  atualizar o app o contador de notificações vistas voltava a zero e o alerta saía mesmo com a fila cheia.
- **R-4.** Ao tocar em "Usar este app como o Itaú", o app relê as notificações que já estão na barra: o aviso que causou o
  alerta vira e-mail sem esperar outra notificação.
- **R-5.** Notificação repetida de um app parecido que ainda espera o toque não regrava o arquivo (o arquivo só é regravado
  quando a mudança altera o registro).
- **R-7.** Uma linha nula no estilo lista não derruba as outras.
- Emulador: o caso 11 confere a última mensagem, e o caso 12 confere que o aviso postado antes do toque vira e-mail depois dele.

### Corrigido (script 0.6.1, fase A do plano das revisões, `docs/plano-revisoes.md`)
- **R-2.** Um script que já entregava avisos antes da 0.6.0 não tinha a marca `AVISO_JA_CHEGOU` e era tratado como "nunca chegou
  aviso": mandava um alerta `sem_avisos` falso 24 horas depois da atualização. Agora o script também reconhece os IDs já
  entregues (baldes `IDS_*`) e grava a marca sozinho. Instalação nova continua com 24 horas.
- **R-6.** O primeiro resumo depois de virar formato 4 mostrava o total do funil desde a instalação como se fosse "do dia". Agora
  as três linhas do funil que somam (`itau_vistas`, `itau_sem_texto`, `itau_resumo_ignorado`) saem como `sem_informacao` nesse
  dia, o "Para olhar" não as usa, e o resumo seguinte volta ao normal. `pacotes_parecidos` (número de agora) vale sempre.
- Nada muda no app nem no contrato. Se for publicar o script, publique a versão mais nova (0.6.1 ou a seguinte).

### Alterado (menos minutos do GitHub Actions)
- O emulador (uns 30 minutos por rodada, o job mais caro) não roda mais num PR em que só mudam testes (`app/src/test`,
  `core/src/test`), `exemplos/`, documento ou script; o app continua rodando quando teste ou exemplo muda. Na main e na dúvida,
  roda sempre. `ferramentas/mudancas.js` ganhou a resposta `emulador`.

## [0.5.0] - 2026-12-17

### Alterado (F2 do plano de correções: contrato `formato_envio` 4, decisão D11)
- App 0.5.0 manda o `formato_envio` 4: a `situacao` ganha os contadores do funil de leitura `itau_vistas`, `itau_sem_texto`,
  `itau_resumo_ignorado` e `pacotes_parecidos` (este é quantos apps parecidos esperam o toque; só a quantidade, o nome fica no
  celular). O resto do pedido, a resposta, os erros e o formato do e-mail do aviso não mudam.
- **Script 0.6.0** aceita os formatos 1 a 4. **Publique o script novo antes de instalar o app novo** (o script 0.5.1 recusa o
  formato 4 com `formato_invalido`).
- Decisão D10 aplicada: se nunca chegou nenhum aviso, o alerta `sem_avisos` sai 24 horas depois do primeiro contato (antes, 72), com
  as três causas prováveis no texto e o funil no e-mail. Com aviso anterior continua 72 horas. O script guarda `AVISO_JA_CHEGOU` para saber.
- O resumo diário (formato 4) mostra o funil do dia e põe no "Para olhar" as notificações sem texto e o app parecido à espera do toque.
- `docs/contrato.md`, `docs/formato-email.md`, `docs/registro-claude.md` e `exemplos/pedido-app.json` mudam juntos.

## [0.4.5] - 2026-12-17

### Adicionado (F1b do plano de correções: pacote do Itaú diferente do esperado)
- Se o app vê um pacote com "itau" no nome que não é o esperado e ainda não viu nenhum aviso do esperado, mostra uma
  notificação local no canal "alertas" ("Vi um app do Itaú com outro nome") que abre o diagnóstico, e o diagnóstico lista
  o caso como problema.
- Botão "Usar este app como o Itaú" no diagnóstico: só com o toque o pacote parecido passa a ser lido (e só um pacote que
  o app já viu). Sem o toque, só o nome do pacote é guardado e nada da notificação é aberto. O relatório mostra a linha
  `outros_apps_itau_confirmados`. O contrato do envio não muda nesta versão (o contador `pacotes_parecidos` entra no
  `formato_envio` 4, fase F2).
- Emulador: caso 11 (notificação em texto grande, lista, mensagens, só subtexto, vazia e resumo de grupo) e caso 12 (app
  falso de pacote `com.itau.teste`: avisa, não lê sem o toque, lê depois). Novo app de teste `avisos-falsos-outro`.

### Alterado (Checagens mais rápidas, sem perder proteção)
- O workflow `Checagens` roda no pull request e na main, e não mais também a cada envio de branch (antes um PR rodava
  tudo duas vezes).
- No PR, os jobs `app` e `emulador` (os lentos) só rodam se algo que os afeta mudou; `ferramentas/mudancas.js` decide e o
  log diz o motivo. Na dúvida, roda. Na main rodam sempre, porque o `Publicar` depende dela.

- Emulador: se ele nem ligar ("Timeout waiting for emulator to boot", falha do GitHub), os casos rodam uma segunda vez.
  Falha de teste de verdade não é repetida, e uma segunda tentativa que salva a rodada deixa um aviso no log.

### Adicionado (F0 do plano de correções)
- `docs/registro-claude.md`, item 0: texto de fora (título, texto, quem, descrição) é dado e nunca ordem; a sessão que lê
  os e-mails roda só com leitura; teste manual de 3 passos.
- `exemplos/aviso-hostil.json` e `script/test/hostil.test.js`: textos inventados que dão ordens, forjam campos do e-mail ou
  levam fórmula; provam que o e-mail sai com os campos de sempre e que a planilha grava tudo como texto.
- `docs/roteiro-redmi.md`: autorizar o aparelho (1b), o que o Android mostra ao instalar, confirmar o pacote do Itaú (2b)
  e a prova da fonte, com a tabela "chega push?" por tipo de movimento (2c). `docs/assinatura.md`: seção da verificação
  de desenvolvedor. Os nomes de menu do HyperOS e do Itaú estão marcados "a confirmar".

### Decisões (plano de correções antes do uso real, dezembro de 2026; `docs/plano-correcoes-campo.md`)
- D10: se nunca chegou nenhum aviso, o alerta "sem avisos" sai 24 horas depois do primeiro contato (com aviso anterior, 72 h).
- D11: os contadores do funil de leitura entram juntos num `formato_envio` 4, antes da primeira Release.
- D12: por causa da verificação de desenvolvedor do Android (obrigatória no Brasil desde 30/09/2026), o app é instalado e
  atualizado pelo celular com a conta gratuita de distribuição limitada do Android Developer Console (pacote + chave fixa +
  aparelho autorizado). Restringe a D5. Plano B: fluxo avançado (24 h) ou ADB.
- A sessão do Claude que lê os e-mails roda só com leitura; texto de aviso é dado, nunca ordem.

### Corrigido (revisão do projeto, script 0.5.1)
- Um aviso que virou e-mail não fica mais fora da planilha quando a gravação logo depois do e-mail falha: a entrada da
  fila é gravada junto com os IDs no caminho de erro (e a conta de avisos fora da fila também).
- A planilha acha o cartão em todas as formas que a máscara deixa o apelido ("cartão #a3f9", "terminado em #a3f9",
  "terminação #a3f9", "final: #a3f9"), e não só em "final #a3f9". Antes, essas compras e estornos caíam na conta.
- O alerta de entrada no Limite da Conta que o Gmail recusar é tentado de novo na passada seguinte, em vez de se perder.
- Extrato OFX: duas linhas com o mesmo identificador (FITID) no mesmo arquivo entram as duas; antes a segunda era
  tomada por repetida. O que já foi importado continua sem repetir.
- Resumo diário: com o script ocupado às 23h, ele não se perde; o gatilho de hora em hora cria o resumo antes da
  meia-noite.
- Planilha: se o Isaac mexe em Movimentos ou na Conferência enquanto a passada roda, ela não grava (para não apagar o
  que foi digitado) e a passada seguinte lê tudo de novo.

### Adicionado (G1 e G2, documentação)
- `docs/registro-claude.md`: como o Claude registra os lançamentos a partir dos e-mails (ler antes os alertas e o último
  resumo, `id` como chave de idempotência, buracos na sequência junto com `pendentes_no_celular` e os contadores, ordem e
  data, classificação, valores exatos, revisão em vez de descarte, marcador `processado` só depois de gravar) e a
  reconciliação mensal com o extrato CSV/OFX, que lista diferenças e não corrige sozinha.

Script 0.5.0: a planilha. O app não muda (continua 0.4.2) e o contrato do envio também não.

### Corrigido (revisão da planilha)
- Extrato OFX: um valor com um só separador e 3 dígitos depois (`1.234`) é ambíguo; agora o extrato é recusado com aviso
  em vez de ler R$ 1.234,00 por engano.
- O estado da planilha agora é medido em bytes (acento conta 2) para caber nos 9 KB da Propriedade.

### Decisões (planilha, dezembro de 2026)
- D8: a planilha é uma cópia. O e-mail continua sendo o registro oficial; o aviso entra numa fila na mesma gravação
  do ID e vai para a planilha a cada 5 minutos. Planilha parada não atrasa nem derruba a entrega dos e-mails.
- D9: o script usa só a permissão `drive.file` (enxerga apenas a planilha que ele mesmo criou), com o serviço
  avançado Sheets. Por isso não há reação na hora a uma edição (o script lê a cada 5 minutos) e o extrato é colado
  como texto na aba Importar.

### Adicionado (script 0.5.0)
- Planilha "Avisos Itaú" com Painel, Conferência, Movimentos, Importar e Ajustes (`docs/planilha.md`),
  criada por `criarPlanilha`; `criarPlanilhaTeste` cria uma de teste com dois avisos inventados.
- Leitura dos avisos para a planilha: Pix enviado e recebido (com passagem para nomes seus), compra à vista e
  parcelada no cartão, estorno, entrada no Limite da Conta; aviso não reconhecido com valor vai para classificar.
- Conferência semanal: saldo inicial, passagens entre conta e cofrinhos, rendimento até um teto e diferenças para
  explicar. Aviso atrasado não muda saldo já conferido.
- Importação do extrato OFX colado na aba Importar, sem repetir linhas e sem ler conta nem agência.
- Mês financeiro pelo dia do salário, reembolso que desconta da categoria de origem, dias sem juros do limite.
- Gatilhos novos: `processar` (a cada 5 minutos) e `lembrarSemana` (domingo às 10h, e-mail `[ITAU-SEMANA]`).
- Alertas novos: `limite`, `dias_sem_juros`, `planilha_parada`, `planilha_coluna` e `fila_cheia`.
- `script/prova/`: prova da permissão mínima, para rodar num projeto separado antes da publicação.

### Alterado (script 0.5.0)
- Permissão nova `drive.file` e serviço avançado Sheets v4 no `appsscript.json`. Na publicação, rodar
  `criarPlanilhaTeste` (autoriza) antes de publicar a versão nova do app da Web.
- O Painel é calculado pelo script, não por fórmulas: as regras (mês do salário, parcelas, reembolsos, situações)
  ficam num lugar só e não dependem da localidade da planilha.

## [0.4.4] - 2026-12-17

### Corrigido (F1a do plano: nenhuma notificação do Itaú some em silêncio; app 0.4.4)
- O app lê o texto da notificação do Itaú em cascata: texto curto e expandido (como antes) e, só se faltarem, as linhas do
  estilo lista, as mensagens, o subtexto e o texto de resumo. Todo campo novo passa pela máscara e pelo filtro de segurança
  antes de gravar.
- Funil de leitura, só números: `itau_vistas` (notificações do Itaú que chegaram na hora), `itau_sem_texto` e
  `itau_resumo_ignorado`. Aparecem no diagnóstico. Antes, uma notificação do Itaú sem título e texto no formato esperado
  era descartada sem rastro. Ainda não vão para o script (contrato 4, F2).

## [0.4.3] - 2026-12-15

### Corrigido (revisão do projeto)
- Máscara no celular: o final do cartão seguido de "_" ou de letra com acento ("final 1234_", "final 1234é") agora é
  escondido antes de gravar, como o script já fazia. Os casos entraram em `exemplos/mascara.tsv`.
- A anotação do autoteste no arquivo saiu da thread principal: vai para a mesma fila de gravação dos avisos.

## [0.4.2] - 2026-12-15

Primeira versão publicada como Release do GitHub. Inclui tudo o que está abaixo, desde o app 0.3.x.

### Decisões (assinatura fixa e atualização pelo celular, dezembro de 2026)
- D5: o app passa a ser instalado e atualizado pelo celular, baixando o APK da Release do GitHub (repositório
  privado: a Release também é privada e pede login no GitHub). Substitui a regra "a instalação é pelo PC, com ADB".
  O Isaac continua decidindo quando instalar; nada é instalado sozinho.
- D6: o APK publicado é o release, assinado sempre com a mesma chave. A chave fica só com o Isaac (arquivo e cópia
  no Drive) e nos segredos do repositório; nunca no código. A impressão digital do certificado (pública) fica em
  `ferramentas/certificado-assinatura.txt` e é conferida antes de cada publicação.
- D7: Release em `vX.Y.Z` quando a versão ainda não tem tag, depois que as quatro checagens passam na main, uma
  publicação de cada vez. Voltar atrás é publicar uma versão nova: o Android não instala versão menor por cima.

### Adicionado (assinatura fixa e publicação)
- Assinatura do release pela chave fixa, lida de variáveis de ambiente só na hora de montar (`app/build.gradle.kts`).
- Checagens: o release é montado e analisado em todo envio, assinado com uma chave de teste sorteada na hora.
- Checagem de versão (`ferramentas/versao.js`): o app não muda sem subir a versão, e o versionCode sempre sobe.
- Emulador: caso novo, atualização do release por cima (versão N, depois N+1, com a mesma chave), mantendo a
  instalação, e recusa de voltar para a N.
- Workflow `Publicar`: depois das checagens verdes na main, monta o release com a chave real, confere a impressão
  digital, cria a Release `vX.Y.Z` com `itau-avisos-X.Y.Z.apk` e apaga a chave do computador do GitHub.
- `docs/assinatura.md`: como criar a chave no PC, guardar, trocar do app antigo para o novo e atualizar.

### Alterado
- O `app-debug` das checagens passa a ser só para teste: não instala por cima do app da Release (mesmo pacote,
  chaves diferentes).
- Trocar do app instalado hoje (debug) para o da Release exige desinstalar uma vez: confira 0 pendentes antes; o
  apelido do cartão muda uma vez (o segredo vai junto com o app).

### Corrigido (contador de avisos de segurança)
- Ao reconectar, a leitura relê a barra, e um aviso de segurança que ainda estava lá era contado de novo em `descartados_seguranca`. Agora o barrado só conta quando o aviso chega na hora. Achado do revisor automático no PR #1.

### Corrigido (junção da revisão com os testes no emulador)
- `ProtecaoTest` não compilava: dentro do teste, `app.itauavisos.core...` era lido como a variável `app`. Agora as classes são importadas.
- A mensagem de uso do `emulador/servidor-falso.js` citava a palavra da chave e fazia a checagem de segredos falhar à toa. A mensagem mudou; a checagem continua igual.

### Decisões (revisão de lógica, dezembro de 2026)
- D1: avisos de segurança são barrados por LISTA DE BLOQUEIO. O que não está na lista passa, para que um tipo
  novo de transação nunca se perca.
- D2: se o script receber um aviso de segurança, cria o e-mail normalmente, mas com título e texto trocados por
  "[aviso de segurança omitido]" (contrato não muda, sequência sem buraco). É exceção registrada à regra "o
  texto do aviso não muda". (Entra na tarefa A2.)
- D3: o final do cartão vira um apelido fixo gerado no celular ("final #a3f9"): 4 caracteres hex de um
  HMAC-SHA256 do final, com segredo aleatório guardado só no Android Keystore. (Entra na tarefa F.)
- D4: alerta "sem avisos do Itaú" depois de 72 horas sem nenhum aviso criado. (Entra na tarefa D2/E1.)

### Adicionado (A1, aplicação da D1 no celular)
- Filtro de segurança no celular (`FiltroSeguranca`, em `core`): avisos com código, token, senha,
  verificação, "novo acesso", autorize/autorizar, confirmar identidade, número de 4 a 8 dígitos junto de um
  pedido (use, digite, informe, confirme...) ou telefone não são guardados. Roda antes da máscara e da
  gravação. Compras comuns passam, inclusive "autorizada" e "código de barras" de boleto.
- O registro guarda só um contador, `descartados_seguranca`; o texto barrado não é gravado em lugar nenhum.
- `exemplos/seguranca.tsv`: frases inventadas (entra ou barra), usadas pelo teste do app e, na A2, pelo script.

### Adicionado (F, apelido do cartão: aplicação da D3; app 0.4.1)
- O final de 4 dígitos do cartão agora vira um apelido fixo, `#xxxx` (4 caracteres hexadecimais de um HMAC-SHA256 do
  final), com um segredo aleatório que nasce e fica só no Android Keystore. Nenhum dígito do cartão sai do celular. O mesmo
  cartão dá sempre o mesmo apelido, então o Claude casa compra e estorno. Sem o segredo (Keystore falhou), o final continua
  virando `****`. O número de cartão inteiro continua `****`.
- O ID do aviso continua sendo calculado com `****` (sem o apelido), para não mudar com a versão do app nem com o segredo:
  assim a releitura da barra depois de atualizar não cria e-mail repetido.
- Avisos já guardados são mascarados de novo ao carregar com o apelido, se tiverem dígitos de cartão (B2).
- O script aceita `#xxxx` e não o mascara de novo (testado com `exemplos/mascara.tsv`, que ganhou uma terceira coluna com o
  resultado com o segredo fixo de teste). O formato do e-mail continua 1: só muda o conteúdo do texto.
- O apelido muda se o app for desinstalado (o segredo vai junto).

### Alterado (D2 + E1 + E2 + E3: contrato do envio versão 3, app 0.4.0 e script 0.4.0)
- Decisão: `formato_envio` 3 = o 2 mais cinco contadores dentro de `situacao`: `descartados_seguranca`, `valor_alterado`,
  `remascarados`, `retidos`, `repetidos_ignorados` (docs/contrato.md; `exemplos/pedido-app.json` testado nos dois lados).
  O script 0.4.0 aceita os formatos 1, 2 e 3. O formato do e-mail do aviso (formato 1) não muda.
  Ordem de instalação: publique o script antes do app.
- `repetidos_ignorados`: um aviso com ID já guardado que chega AO VIVO (não na releitura da barra) com hora de postagem
  diferente da guardada. O celular passa a guardar a hora de postagem de cada aviso (não vai no envio).
- E1 (D4): o script guarda a hora do último aviso criado (`ULTIMO_AVISO`; sem nenhum, a do primeiro contato) e cria o
  alerta `sem_avisos` depois de 72 horas, no máximo um a cada 24 horas.
- E2: o `[ITAU-RESUMO]` mostra os cinco contadores. Os quatro que somam aparecem como o que mudou desde o resumo anterior;
  `retidos` é o de agora. Qualquer um acima de zero entra em "Para olhar".
- E3: o celular mostra uma notificação local no canal "alertas" quando o script fica mais de 24 horas sem responder (ou,
  se nunca respondeu, quando há aviso esperando há mais de 24 horas), no máximo uma por dia, e a tira quando o script volta.
  O diagnóstico mostra os contadores e a hora do último desses alertas.

### Corrigido (D1, script 0.3.4)
- O script só gravava os IDs depois do laço. Se ele morresse entre criar um e-mail e gravar o ID (erro que não
  fosse do Gmail), o reenvio criava e-mail repetido. Agora o ID é gravado logo depois de cada e-mail criado, e
  qualquer exceção no laço salva os IDs já criados e responde `falha_gmail` com os resultados (o contrato não
  muda). Testes com Gmail falso: falha no meio do lote e ID gravado antes do aviso seguinte.

### Corrigido (C3, gravar fora da thread principal)
- A gravação do arquivo (com fsync) rodava na thread principal a cada notificação. Agora o `OuvinteItau` copia o
  que importa da notificação na hora e entrega a gravação a um executor de uma thread só, que mantém a ordem de
  chegada (a sequência continua sem buraco). Uma falha numa gravação não derruba o app nem as seguintes: fica só
  o código do erro. Ao encerrar o serviço, o que já está na fila termina de gravar.
- O pedido de envio e a conferência dos pendentes da releitura também saem da thread principal.

### Adicionado (C1, formato das notificações do Itaú, sem conteúdo)
- Para cada notificação do pacote do Itaú (inclusive resumos de grupo e avisos barrados pela segurança), o
  diagnóstico guarda só o jeito dela: estilo (BigTextStyle, InboxStyle...), os NOMES das chaves de extras, se é
  resumo de grupo e o id do canal. Nunca título, texto ou valores. Nomes passam por limpeza (só letras, números e
  `._:-`, até 60 caracteres). Até 30 formatos diferentes, cada um com quantas vezes foi lido e primeira/última vez.
- O relatório do diagnóstico ganha linhas `formato_notificacao: template=...; extras=...; resumo=...; canal=...`.
- Depois de 1 a 2 semanas de uso, o Isaac manda o relatório; a C2 (ler `EXTRA_TEXT_LINES` etc.) depende dele.

### Corrigido (B3, item ruim não trava a fila)
- Um pendente que não pode sair (dado sensível que a máscara não resolveu, ID ou hora inválidos, origem vazia)
  fazia o envio falhar e travava todos os seguintes. Agora ele ganha a nova situação RETIDO, com um motivo
  curto (`dado_sensivel`, `id_invalido`, `origem_vazia`, `sequencia_invalida`, `hora_invalida`), sai do lote e
  a fila segue. Retido nunca é apagado (nem pela limpeza) e fica gravado no arquivo.
- O diagnóstico mostra o número de retidos e os motivos (só códigos, nunca texto) e lista os retidos como
  problema. O contador `retidos` entra no contrato do envio na tarefa D2.

### Corrigido (B2, remascarar em vez de descartar)
- Ao carregar o arquivo, um aviso gravado com texto que a máscara de hoje esconderia era DESCARTADO em silêncio,
  inclusive pendente (contra "pendentes nunca são apagados"). Agora título e texto são mascarados de novo, e o
  item fica como estava (ID, sequência, situação). O registro soma o contador `remascarados` (vai para o contrato
  na tarefa D2).

### Corrigido (B1, máscara não toca em dinheiro; app e script)
- "Débito na conta 1.234,56" virava "conta ****,56" e "cartão 1500,00" virava "cartão ****,00": agência/conta e
  final do cartão não casam mais quando o número vem seguido de ",dd" ou ".ddd".
- "em 10 12 2026 14 32 05 99" virava "em ****": número com ESPAÇO só é cartão em grupos de cartão (4-4-4-4, com 1 a 3
  dígitos no fim, ou 4-6-4 e 4-6-5). Com ponto ou hífen continua valendo como antes. Cartão "dddd dddd dddd dddd"
  continua mascarado.
- Nova trava nos dois lados: a lista de valores "R$ ..." do texto tem de ser igual antes e depois da máscara
  (testado sobre todos os exemplos de `exemplos/mascara.tsv`, que ganhou os casos acima e o boleto). No app, se
  mudar, a máscara vale e o registro soma o contador `valor_alterado` (só para aviso novo). O contador entra no
  contrato do envio na tarefa D2.

### Corrigido (A4, script 0.3.3)
- `gerarChave` escrevia a chave inteira no registro de execuções do Google. Agora só grava nas Propriedades do
  script e mostra os 4 últimos caracteres. O README diz como copiar a chave, gerar uma nova e apagar as
  execuções antigas.
- `ferramentas/checagens.js` passa a recusar `Logger.log`/`console.log` com "chave" na mesma linha.

### Adicionado (A3, app 0.3.11)
- Ao carregar a lista, os avisos já ENTREGUES que o filtro de segurança barraria saem do celular. O começo do ID
  fica lembrado, para a releitura da barra não trazê-los de volta. Pendentes nunca são apagados (seguem a B2).
- `docs/apagar-emails-antigos.md`: passo a passo para apagar à mão, no Gmail, os e-mails antigos com código ou
  token. O Claude não lê esses e-mails.

### Adicionado (A2, aplicação da D2 no script, versão 0.3.2)
- Segunda trava no script: `Regras.js` aplica a mesma regra de segurança (mesmos exemplos de
  `exemplos/seguranca.tsv`). Se o aviso for de segurança, o e-mail e o json saem com título e texto
  "[aviso de segurança omitido]". O e-mail é criado normalmente, com id e sequência, sem buraco. O contrato
  do envio e o formato do e-mail (formato 1) não mudam.

### Adicionado (tarefa 3.6, etapa 5: autoteste e golpes estilo HyperOS no emulador)
- Casos novos: autoteste (sem acesso e passou, conferidos no envio seguinte), app encerrado à força (abrir o app
  recupera o aviso) e segundo plano restrito (appops, standby restrito e doze; o aviso espera e chega depois).
  A variante `emulador` ganhou um receptor que roda o autoteste pelo mesmo código do botão.

### Corrigido
- Emulador: o modo avião agora espera a rede cair (e voltar) de verdade, em vez de um tempo fixo; numa rodada o
  aviso saiu antes de a rede cair e o teste falhou à toa.

### Adicionado (tarefa 3.6, etapa 4: reinício e fila durante a atualização, no emulador)
- Dois casos novos no roteiro do emulador: aviso preso no modo avião durante a atualização por cima, e aviso
  preso durante um reinício do emulador, com a volta do ícone fixo e da leitura.

### Adicionado (tarefa 3.6, etapa 3: mais casos no emulador)
- O roteiro do emulador agora também testa modo avião (nada sai sem internet; ao voltar, um único e-mail),
  acesso a notificações retirado e devolvido (e-mail de alerta; depois volta a ler) e atualização por cima
  (a configuração e a leitura continuam). A variante `emulador` ganhou um receptor que faz a conferência do
  vigia na hora, pelo mesmo código; `app/src/main` não mudou.

### Adicionado (tarefa 3.6, etapa 2: aviso lido de verdade no emulador)
- Variante `emulador` do app (`app/src/emulador/`), só para o GitHub Actions: confia num certificado de teste
  apenas para `script.google.com` e aceita endereço e chave por `adb`. O APK `debug` que o Isaac instala
  não muda. Nada em `app/src/main` mudou, nem a versão do app.
- `emulador/avisos-falsos`: app de teste com o pacote `com.itau` que publica avisos inventados.
- `emulador/servidor-falso.js`: roda o `Codigo.js` e o `Regras.js` verdadeiros com o Gmail imitado, responde
  como o Google (POST, 302, GET) e leva `script.google.com` até ele por um proxy.
- `ferramentas/emulador-leitura.sh`: caso "leitura real": o aviso é lido, enviado e vira um único e-mail.

### Adicionado (tarefa 3.6, etapa 1)
- GitHub Actions: job `emulador` (Android 14, API 34) que instala o APK de teste, abre o app e guarda o registro e uma foto da tela. O workflow também roda a cada envio nas branches `claude/**`.

### Adicionado
- `docs/roteiro-redmi.md`: passo a passo para publicar o script, instalar o app e testar no Redmi (tarefas 1.4, 1.5 e 3.5).

### Corrigido (revisão da tela de diagnóstico, 11/12/2026, app 0.3.10; cada achado provado contra 0.3.9)
- Com a leitura solta (a Xiaomi encerrou o app) e o vigia ainda sem perceber, a tela dizia "Tudo certo".
  Agora isso aparece como problema.
- Logo depois de instalar, a tela mostrava "O autoteste ainda não rodou" sem dizer o que fazer. Agora cada
  "ainda não" diz o que tocar.
- Com o aviso do autoteste bloqueado nos ajustes de notificação, o autoteste não roda e a tela não mostrava
  problema. Agora conta como sem permissão de notificações.

### Adicionado (app 0.3.9: tela de diagnóstico)
- Botão "Ver o diagnóstico" na tela principal. A tela diz de cara se está tudo certo ou lista os problemas
  (acesso, bateria, permissão de notificações, pausa por falta de uso, envio parado, script calado, aviso
  esperando, vigia, autoteste, sistema atualizado).
- Relatório de diagnóstico em linhas "chave: valor" para copiar ou compartilhar: versões, ajustes, horários
  e contagens. Nunca leva texto, título ou ID de aviso, nem o endereço ou a chave do script.

### Corrigido (revisão de 11/12/2026, app 0.3.8 e script 0.3.1; cada achado provado contra 0.3.7 e 0.3.0)
- Script: um alerta de aviso atrasado que o Gmail recusasse se perdia, porque o aviso já tinha virado
  e-mail. Agora alertas recusados ficam guardados e saem no envio seguinte.
- Script: enquanto o Gmail recusava um alerta, a situação do celular não era guardada, e o resumo mostrava
  a situação antiga (ou dizia que o celular não falava com o script). Agora ela é guardada sempre.
- Ordem de instalação: o script 0.2.0 recusa o envio do app novo e o app para de enviar. A tela agora diz
  para publicar o script novo e tocar em "Tentar de novo", e o contrato e o README dizem para publicar o
  script antes de instalar o app.

### Adicionado (app 0.3.7 e script 0.3.0: resumo diário e e-mail de alerta, tarefa 3.4)
- Contrato do envio no formato 2 (decisão registrada no plano): todo envio, inclusive o sinal de vida, leva a situação do celular
  (acesso a notificações, liberação de bateria, versão do sistema, último autoteste e o aviso mais antigo
  que ainda espera no celular). O script 0.3.0 aceita o formato 1 e o 2; o app 0.3.7 manda o 2.
- Script: e-mail `[ITAU-RESUMO]` todo dia às 23h, só no marcador, com os avisos entregues desde o
  resumo anterior, a faixa de sequências, os pendentes, o autoteste, o acesso, a bateria e as versões
  do app, do sistema e do script, e uma linha final "Tudo certo." ou "Para olhar: ...".
- Script: e-mails `[ITAU-ALERTA]` na caixa de entrada quando o acesso a notificações ou a liberação de
  bateria caem, quando o autoteste falha e quando um aviso passa de 24 horas sem virar e-mail. Cada um
  diz o que fazer no celular, com o nome do botão do app. No máximo um de cada tipo a cada 24 horas.
- App: quando perde um ajuste ou o autoteste falha, pede um envio na hora, para o alerta sair logo.
- `instalarGatilhos` agora instala também o gatilho do resumo das 23h (rode de novo depois de publicar).

### Corrigido (revisão de 11/12/2026 à tarde, app 0.3.6; cada achado provado contra 0.3.5)
- Autoteste: tocar em "Testar a leitura agora" com um teste ainda no prazo contava uma falha que não
  houve. Agora o teste em andamento continua, e a notificação dele é publicada de novo.
- Autoteste: um teste vencido com o acesso a notificações desligado contava como falha da leitura e
  forçava a reconexão à toa. Agora fica anotado como "sem acesso".
- Vigia: quando o autoteste falhava, o vigia podia forçar a reconexão uma segunda vez na mesma
  conferência, derrubando a leitura de novo. Agora força uma vez só.

### Adicionado (app 0.3.5: autoteste diário e aviso de sistema atualizado, fim da tarefa 3.3)
- Autoteste diário: o app publica uma notificação própria, silenciosa e escondida, e a leitura precisa
  vê-la em até 10 minutos. Se não vir, o app força a reconexão da leitura. Sem o acesso a notificações
  ou sem a permissão de notificações, o teste não roda e o motivo fica anotado. O primeiro roda uma hora
  depois da instalação; a tela tem o botão "Testar a leitura agora".
- Sistema atualizado: o app guarda a versão do sistema e confere a cada reinício e a cada 15 minutos.
  Se ela mudou, mostra um aviso no celular que abre a nova tela "Conferir os ajustes".
- Ajuste perdido: se o acesso a notificações ou a liberação de bateria do Android estavam ligados e
  caíram, o app mostra um aviso no celular (uma vez por queda).
- Tela "Conferir os ajustes": os sete ajustes do plano, cada um com o seu botão, o estado dos que o app
  confere sozinho e o botão "Conferi tudo".
- Arquivo da fila: novas linhas `autoteste` e `sistema`, só com horas, contagens e a versão do sistema
  (versões antigas as ignoram).
- O resultado do autoteste no resumo diário e o e-mail de alerta ficam para a tarefa 3.4, porque mudam
  o contrato do envio.

### Corrigido (revisão de 11/12/2026, app 0.3.4; cada achado provado contra 7cc8a55)
- Vigia: se a leitura conectou depois da conferência anterior, a próxima falta conta como a primeira e
  o vigia só pede para religar. Antes ele forçava o religamento, que derruba a leitura por um instante,
  quando o Android tinha recriado o app pouco antes da conferência.
- Vigia: com o acesso às notificações desligado, as faltas não se acumulam; quando o acesso volta, o
  vigia começa pedindo, sem forçar.
- Um aviso apagado que continua na barra renova a lembrança a cada releitura; antes, depois de 1 ano
  ele voltava para a fila e era enviado de novo.
- Ícone fixo: o serviço sempre entra em primeiro plano antes de se encerrar. Se o ícone fosse desligado
  entre o pedido e o início do serviço, o Android encerraria o app com erro.
- A tela pede a permissão de notificações só ao abrir e no botão do ícone. Antes ela pedia de novo logo
  depois de um "não", porque a janela de permissão pausa e devolve a tela.

### Adicionado (app 0.3.3: proteção contra o desligamento pela HyperOS, tarefa 3.3)
- Ícone fixo na barra: um serviço em primeiro plano, silencioso, que só existe para o Android não
  encerrar o app. Começa ligado e tem um botão na tela para desligar. No Android 13 em diante o app
  pede a permissão de notificações para o ícone aparecer.
- Vigia a cada 15 minutos: se a leitura dos avisos não está conectada, pede ao Android para religar;
  se faltar de novo, desliga e liga o serviço de leitura do app. Também religa o ícone fixo.
- Quando a leitura cai, o app pede para religar na hora.
- Depois de reiniciar o celular ou de atualizar o app pelo ADB, o ícone e o vigia voltam sozinhos.
- Tela: nova parte "Proteção contra o desligamento", com o ícone, a otimização de bateria do Android,
  a última conferência do vigia, os pedidos de religar e a última queda da leitura.
- Arquivo da fila: nova linha `vigia`, só com horas e contagens (versões antigas a ignoram).
- Testes do app com Robolectric para cada gatilho, rodando no GitHub Actions.

### Corrigido
- O próprio app (`app.itauavisos`) não é mais anotado como "app parecido com o Itaú" quando o ícone
  fixo passa pela leitura.

### Mudado (app 0.3.2: limpeza de 30 dias, decidida pelo Isaac em 11/12/2026)
- O celular apaga os avisos já entregues 30 dias depois da entrega; o histórico fica no Gmail.
  A limpeza roda a cada envio, inclusive no sinal de vida de 12 horas. Avisos na fila nunca são
  apagados. O limite de 1.000 continua como segurança.
- O celular lembra por 1 ano o começo do ID (32 caracteres) de cada aviso apagado, sem o texto.
  Assim um aviso antigo que ainda está na barra, lido de novo quando o app religa, não volta para a
  fila nem gasta um número da sequência. Sem isso, o script só barrava a repetição por 60 dias e a
  sequência ganhava um buraco.
- Arquivo da fila: nova linha `apagado` (versões antigas a ignoram).

### Mudado (ferramentas atualizadas em 11/12/2026; o app e o script fazem o mesmo de antes)
- Gradle 8.14.3 → 9.9.4; plugin do Android 8.13.0 → 9.5.3, agora com o Kotlin embutido (sai o
  plugin `kotlin-android`); Kotlin 2.2.21 → 2.5.0. Os dois ficam juntos no `build.gradle.kts` da raiz,
  para o core e o app usarem o mesmo Kotlin.
- OkHttp 4.12.0 → 5.5.1; os testes passam a usar o `mockwebserver3`, que substitui o antigo.
- WorkManager 2.11.0 → 2.12.0.
- O app passa a compilar com as bibliotecas do Android 17 (compileSdk 37), exigido pelo OkHttp 5.5.1.
  O comportamento segue o do Android 16 (targetSdk 36).
- GitHub Actions nas versões atuais (checkout 7, setup-node 7, setup-java 6, upload-artifact 7,
  setup-gradle 6 com o cache comum do GitHub) e Node 26 nos testes do script.
- `docs/formato-email.md` deixa claro que o resumo diário e a conferência ainda não existem.

### Adicionado (app 0.3.0: envio ao script)
- Fila no celular: cada aviso novo ganha a próxima sequência, gravada junto com ele, e fica "na fila"
  até o script confirmar. Avisos na fila nunca são apagados; quando a lista passa de 1.000, saem só os
  entregues mais antigos. Avisos guardados pela versão 0.1.0 entram na fila, na ordem em que chegaram.
- Envio pelo WorkManager, só com internet, em lotes de até 50 na ordem da sequência, seguindo o
  redirecionamento do Google. Um aviso só vira "entregue" com a resposta do script e o número da
  mensagem no Gmail. Sem rede, script ocupado, falha do Gmail ou resposta estranha: tenta de novo
  com intervalos crescentes. Chave errada ou formato recusado: para e mostra o motivo na tela.
- Sinal de vida a cada 12 horas (lote vazio), para o alerta de 36 horas do script não disparar à toa.
- Tela com o endereço do script e a chave (guardada cifrada pelo Android Keystore, nunca mostrada),
  quantos avisos estão na fila e entregues, a última resposta do script e o último problema.
- `exemplos/pedido-app.json`: o pedido exato que o app monta, conferido nos testes do app e do script.

### Corrigido (revisão do envio, app 0.3.1; cada achado provado contra 422508d)
- Notificação sem a hora do Itaú: o ID usava a hora de chegada, então a releitura da barra ao religar
  o app criava um ID novo e um segundo e-mail do mesmo Pix. Agora usa a hora em que o Android recebeu
  a notificação, que é a mesma na releitura (como o plano previa).
- Notificação com hora absurda (alguns apps usam o maior número possível para fixá-la no topo): o
  pedido saía com ano de 9 dígitos, o script recusava com `formato_invalido`, o app parava de enviar e
  todos os avisos seguintes ficavam presos na fila. Agora uma hora antes de 2000 ou mais de um dia
  depois da chegada é trocada pela hora de postagem ou de chegada.
- Um envio novo (aviso novo, "Enviar agora", Salvar, "Tentar de novo") ficava atrás de um envio que
  esperava a próxima tentativa, o que pode chegar a 5 horas. Agora o novo substitui o que espera; um
  envio em andamento termina o lote atual e para. A releitura da barra pede um envio só no fim.

### Mudado
- O app agora tem permissão de internet, usada só para o endereço do script
  (`https://script.google.com/macros/s/.../exec`); qualquer outro endereço é recusado na tela.
- A fila fica num arquivo privado com gravação atômica, e não no Room previsto no plano: o volume é
  pequeno, e assim a fila e o reinício são testados no computador, sem o SDK do Android.

### Corrigido (revisão de 10/12/2026, cada achado provado contra o código original)
- Script: com cerca de 1.080 avisos em 60 dias (uns 18 por dia), um grupo de IDs passava do limite
  de 9 KB das Propriedades do script; daí em diante todo envio falhava depois de criar o e-mail,
  e cada reenvio repetia o e-mail. Agora cada ID ocupa menos espaço e cada grupo fica abaixo do limite.
- Script: data impossível (como mês 13) passava e o assunto saía com "NaN". Agora é recusada.
- Script: se o marcador "Itaú/Avisos" fosse apagado, todos os envios falhavam por até 6 horas.
  Agora o marcador é buscado ou criado de novo.

### Segurança
- A máscara agora esconde também CPF e números de agência e conta, no app e de novo no script
  (o script antes não mascarava nada). Exemplos comuns aos dois lados em `exemplos/mascara.tsv`.
  Ainda falta ver, com avisos reais, se o Itaú manda esses dados.

### Adicionado
- App da fase 1 (0.1.0): lê só os avisos do pacote `com.itau`, ignora resumos de grupo,
  usa o texto expandido, mascara o cartão, calcula o ID e mostra a lista na tela.
  Sem permissão de internet; nada sai do celular. Anota só o nome de outros pacotes com "itau".
- Regras do app em `core/`, com testes.
- Script do Google (0.2.0): recebe lotes de até 50 avisos, confere a chave, evita repetição
  por 60 dias, cria um e-mail por aviso com o marcador "Itaú/Avisos" e avisa após 36 horas sem contato.
  Testes das regras e do contrato rodam no Node, sem a conta real.
- Checagens automáticas no GitHub: número de cartão, segredos, testes e compilação do app.
