# Roteiro para o Redmi (tarefas 1.4, 1.5 e 3.5)

Para o Isaac fazer no PC e no celular. Cada passo diz o que deve aparecer. Se algo sair diferente,
pare, toque em "Ver o diagnóstico", copie o relatório e mande para o Claude. O relatório nunca leva
texto de aviso, endereço ou chave do script.

## 1. Publicar o script (antes do app)
1. No projeto do Google, cole os arquivos de `script/src` (`Regras.js`, `Movimentos.js`, `Extrato.js`, `Planilha.js`,
   `Codigo.js`) e o `appsscript.json`. Do script 0.5.0 em diante, siga a ordem de `docs/planilha.md` (Publicar).
2. Confira a chave nas Propriedades do script (ela não vai para o repositório).
3. Publique uma nova versão da implantação como app da Web e guarde o endereço `.../exec`.
4. Rode `instalarGatilhos` uma vez (instala o resumo das 23h e os outros gatilhos).
   Deve aparecer: execução concluída, sem erro.

## 1b. Autorizar o aparelho no Android (uma vez, antes de baixar o APK)
Desde 30/09/2026 o Android no Brasil só instala sem aviso extra apps de desenvolvedor verificado (decisão D12).
O Isaac usa a conta gratuita de distribuição limitada do Android Developer Console. Os nomes das telas estão
**a confirmar** (ainda não foram vistas); anote o que aparecer de diferente e mande ao Claude.
1. Crie a chave de assinatura e grave a impressão digital (`docs/assinatura.md`). Sem a chave não há o que cadastrar.
2. No Android Developer Console, com a sua conta Google, crie a conta de distribuição limitada e registre o pacote
   `app.itauavisos` com a impressão digital da chave.
3. No Redmi, o Android mostra um identificador do aparelho (tela de instalação de app não verificado). Copie e
   cadastre no console como aparelho autorizado. Se o limite de aparelhos for um problema, anote a mensagem.
4. Plano B, se o console não funcionar: fluxo avançado do Android (opções de desenvolvedor, reiniciar, esperar
   24 horas) ou instalar pelo PC com ADB. No fluxo avançado, ele precisa ficar ligado para as atualizações funcionarem.

## 2. Instalar o app (tarefa 1.4)
1. No navegador do celular, logado no GitHub: repositório → Releases → versão mais nova → `itau-avisos-X.Y.Z.apk`.
   Se já houver um app antigo (debug), siga antes "Trocar do app de hoje para o da Release" em `docs/assinatura.md`.
   Ao abrir o APK, o Android pode barrar. O que aparece e o que fazer (nomes do HyperOS **a confirmar**):
   - "Por segurança, o celular não permite instalar apps desconhecidos desta fonte": toque em **Configurações** e ligue
     **Permitir desta fonte** para o app que baixou (navegador ou gerenciador de arquivos). O caminho de menu
     da Xiaomi é *Permissões especiais → Instalar apps desconhecidos*, e é um app de cada vez. Volte e abra o APK de novo.
   - Aviso do Play Protect ("app não reconhecido"): toque em **Mais detalhes** e depois em **Instalar mesmo assim**.
   - Verificação de segurança da Xiaomi: aguarde o fim da análise e toque em **Instalar**.
   - Mensagem de desenvolvedor não verificado: o aparelho não está autorizado. Volte ao item 1b.
   - Pedido de esperar 24 horas ou de reiniciar: é o fluxo avançado (item 1b, plano B).
   Se nada disso aparecer e o app instalar, anote que não precisou de nenhum passo extra.
2. Permita as configurações restritas: Configurações → Apps → Canhoto → ⋮ → "Permitir configurações restritas".
3. Abra o app, toque em "Verificações" (o botão no alto, à direita), cole o endereço e a chave, toque em Salvar e em "Enviar agora".
4. Toque em "Conferir os ajustes do celular" e faça os sete ajustes, na ordem. Toque em "Conferi tudo".
5. Toque em "Ver o diagnóstico". Deve dizer que está tudo certo.

## 2b. Confirmar o app do Itaú (uma vez)
O app só lê o pacote `com.itau`, e isso ainda não foi confirmado no seu celular.
1. Na Play Store, abra o app do Itaú, toque nos três pontos → Compartilhar → copiar link. O texto depois de `id=` é o
   nome do pacote. Ou: Configurações → Apps → Itaú → Informações do app. Mande esse nome ao Claude.
2. Se não for `com.itau`, não use o app até o Claude corrigir (o diagnóstico mostra "outro app do Itaú visto").
   Se o app viu um app parecido, ele mostra uma notificação "Vi um app do Itaú com outro nome": toque nela, confira o nome
   do pacote e, só se for o app do banco, toque em **Usar este app como o Itaú**. Sem o toque, nada dele é lido. Com o toque, o app relê as notificações que já estão na barra, então o aviso que causou o alerta também vira e-mail (app 0.5.1).

## 2c. Prova da fonte (antes dos 3 dias de uso)
Mostra se o Itaú está mesmo mandando notificações. Os nomes das opções dentro do app do Itaú estão **a confirmar**.
1. Android: Configurações → Apps → Itaú → Notificações: ligadas, sem "silenciar" nenhuma categoria.
2. No app do Itaú: Menu → Notificações → Pagamentos Instantâneos - Pix → escolha cada chave Pix que você usa → marque
   **Push** (o aviso é por chave e por canal). Confira também as notificações de compra no cartão.
3. Faça um movimento pequeno e real, como um Pix de R$ 1,00 para outra conta sua, e espere até 2 minutos.
4. Deve chegar a notificação do Itaú, e o e-mail `[ITAU-AVISO]` no Gmail (marcador Itaú/Avisos).
5. Se o e-mail não chegar, abra "Ver o diagnóstico" e mande o relatório. Ele diz se o app viu a notificação.
6. Preencha a tabela (**chega push?**), um movimento de cada vez, conforme acontecer nos dias de uso:

| Tipo de movimento | Chega notificação? | Observação |
|---|---|---|
| Pix enviado | | |
| Pix recebido | | |
| Compra no crédito | | |
| Compra no débito | | |
| Boleto pago | | |
| Tarifa | | |
| Salário | | |

O que não gerar notificação não se perde: entra pela conferência semanal e pelo extrato OFX da planilha.

## 3. Avisos reais (tarefa 1.5)
Use o celular normalmente por 3 dias, com um reinício no meio. No fim, confira no Gmail (marcador
Itaú/Avisos) um e-mail de cada tipo de aviso e mande o relatório do diagnóstico.

## 4. Casos da tarefa 3.5
Para cada caso, depois de fazer, abra o diagnóstico e confira o resultado esperado.

| Caso | O que fazer | Esperado |
|---|---|---|
| Modo avião | Ligue o modo avião, receba um aviso do Itaú (ou faça um Pix pequeno seu), espere 5 min, desligue o modo avião | O aviso fica "na fila" e depois vira "entregue"; um único e-mail |
| Reinício | Reinicie o celular, sem abrir o app | Em até 15 min o ícone fixo volta e o diagnóstico mostra a leitura conectada |
| Acesso retirado | Desligue "Canhoto" em acesso a notificações | Aviso vinho no começo da tela Gastos, diagnóstico com o problema, e-mail `[ITAU-ALERTA]` no Gmail |
| Acesso devolvido | Ligue de novo | Diagnóstico volta a "Tudo certo" |
| Atualização por cima | Instale a Release seguinte por cima ("Atualizar") | O app volta sozinho, sem perder a fila nem a chave; anote se pediu de novo as configurações restritas |
| Autoteste | Toque em "Testar a leitura agora" | Resultado "ok" no diagnóstico |
| Resumo | Espere as 23h | E-mail `[ITAU-RESUMO]` terminando em "Tudo certo." |

Quando todos os casos derem o esperado, a fase 3 fecha e o Claude detalha a fase 4 com você.

## 5. Tela Gastos (app 0.8.0; desde a 0.11.0 é também a de organizar)
Publique antes o script 0.9.0 (passo a passo em `docs/planilha.md`) e compare o Resumo e o Painel da planilha
com os seus números. A tela só mostra o que o script já calculou.

| Caso | O que fazer | Esperado |
|---|---|---|
| Abrir | Abra o app | "Gastei até hoje" com a comparação em palavras, a linha do mês, "Onde foi", o calendário e os meses |
| Letra grande | Aumente a letra do celular nos Ajustes e abra de novo | Nada cortado; os valores do calendário encolhem até caber |
| Primeiro mês | (enquanto só houver um mês na planilha) | A tela diz que a comparação aparece quando o próximo mês começar |
| Script 0.8.0 | Abra a tela antes de publicar o script 0.9.0 | Barras "até o mesmo dia de cada mês" no lugar da linha (se já houver dois meses) |
| Sem internet | Ligue o modo avião e abra "Gastos" | Os números da última vez continuam na tela, com o aviso "Sem internet agora" no começo |
| Script antigo | (só se o script ainda for o 0.7.x) | "O script publicado é antigo...": publique o 0.11.0 |
| Sem categoria | Deixe um gasto sem categoria | Os cards aparecem logo depois do total; sem nenhum, essa parte some |
| Girar | Organize um card, gire o celular e volte | O Desfazer continua lá |
| Entrada | Com um Pix recebido esperando, toque nele | As opções viram Salário, Outras entradas e Reembolso |
| Rolar | Passe o dedo por cima de um card, sem segurar | A tela rola e o card fica no lugar |
| Categoria | Em "Onde foi", toque numa categoria e depois num gasto | Abrem os gastos dela; dá para trocar a categoria |
| Atualização | Se havia uma pergunta na barra antes de atualizar o app, toque nela | Abre a tela Gastos, nos cards |
| Verificações | Toque no botão no alto, à direita, e depois na seta de voltar | Abre a tela com a leitura, a proteção e o envio; a seta volta a Gastos |
| Ícone | Depois de atualizar para a 0.12.0, olhe a tela inicial do celular | O ícone continua no lugar, com o desenho e o nome novos |
| Voltar pelo ícone | Marque um card, saia do app e volte pelo ícone | O card continua marcado |
| Voltar ao extrato | Com o app fechado, toque numa pergunta da barra, abra "Colocar o extrato", saia e volte pelo ícone | Volta para o extrato, sem abrir outra Gastos |
| Dado velho | (só se a passada do script parar por mais de 24 horas) | Aviso "há mais de 24 horas" |

## 6. Widget da tela inicial (app 0.7.0)
O widget só mostra o que o app já guarda no celular; não usa internet.

| Caso | O que fazer | Esperado |
|---|---|---|
| Pôr na tela | Segure num espaço vazio da tela inicial → Widgets → "Canhoto" | Quadro com o estado da leitura, "conferido" com dia e hora e os últimos movimentos escondidos ("R$ •••") |
| Olho | Toque no olho | Valores e nomes aparecem; outro toque esconde de novo |
| Aviso novo | Espere um aviso real (ou um Pix de teste) | Em poucos segundos a primeira linha mostra o movimento novo |
| Abrir o app | Toque no texto do widget | Abre a tela Gastos |
| Reiniciar | Reinicie o celular e espere uns minutos | O widget volta, e a hora "conferido" anda em até 15 minutos |
| Um dia depois | Olhe o widget no dia seguinte | "conferido" com hora recente; se estiver velha, o HyperOS parou o app: abra o app e mande o diagnóstico |
| Tema escuro | Ligue o tema escuro | O widget continua legível |

Anote se o lançador do HyperOS não oferecer o widget ou se o quadro ficar cortado, e mande ao Claude.

## 7. Categorias no app (app 0.9.0)
Publique o script 0.11.0 (`docs/planilha.md`) antes ou depois; sem ele as escolhas ficam guardadas no celular.

| Caso | O que fazer | Esperado |
|---|---|---|
| Arrastar | Na tela Gastos, segure um card até ele subir e leve até uma categoria com o polegar | O celular vibra de leve, o card sobe acima do dedo, a categoria fica amarela e o gasto entra nela |
| Tocar | Toque num card e depois numa categoria | O mesmo resultado; Desfazer volta |
| Tela inteira | Toque no lembrete da noite, ou em "Organizar gastos" depois do extrato | Os 4 cards e todas as categorias aparecem juntos; nada fica atrás da barra de gestos |
| Letra grande | Aumente a letra nos Ajustes | Nada cortado; se não couber, a tela rola sozinha com o card na mão, perto da borda |
| Lugar conhecido | Compre de novo num lugar já escolhido | Entra sozinho, sem notificação, e aparece "posta pelo app" na lista |
| Lugar novo | Compre num lugar novo | Notificação sem som com dois palpites e "Outra"; um toque resolve |
| Tela bloqueada | Bloqueie o celular e receba um gasto de lugar novo | A pergunta do app não aparece na tela bloqueada; aparece ao desbloquear |
| Leitor de tela | (opcional) Ligue o TalkBack e organize um gasto só tocando | Card e categoria são lidos como botões; não é preciso arrastar |
| Noite | Deixe um gasto sem categoria até 20h30 | Um lembrete só, sem som, até 20h45 |
| Chegou ao script | Espere 5 minutos e toque em Atualizar na tela Gastos | A categoria aparece em "Onde foi" |

## 8. Extrato em PDF (app 0.10.0)
Publique o script 0.11.0 antes. Use um extrato baixado no dia. Se algo der errado, conte o que a tela disse; **não mande o PDF nem foto dele**.

| Caso | O que fazer | Esperado |
|---|---|---|
| Abrir | Lista de gastos → "Colocar o extrato (PDF)" → "Escolher o PDF" | O seletor de arquivos abre, com o extrato em Downloads |
| Ler | Escolha o extrato | Em poucos segundos aparecem o número de lançamentos e o período; confira a primeira e a última linha com o PDF |
| Saldo | Leia a frase sobre a soma | "A soma fecha com o saldo do extrato". Se não fechar, anote quantos dias e se foi em todos |
| Repetidos | Procure um gasto que chegou por aviso | Está desmarcado, com "já chegou por aviso" |
| Guardar | Toque em "Guardar" e depois em "Organizar gastos" | Os sem categoria viram cards, só com o dia |
| De novo | Coloque o mesmo PDF outra vez | "já tinham entrado por um extrato", e nada para guardar |
| Total | Espere cerca de uma hora (centenas de linhas vão em partes) e toque em Atualizar na tela Gastos | Os meses do extrato aparecem em "Meses" |

## 9. Apagar o histórico e relatório (app 0.13.0)
O script não muda.

| Caso | O que fazer | Esperado |
|---|---|---|
| Relatório | "Colocar o extrato (PDF)" → escolha o PDF → "Relatório da leitura" → "Copiar relatório" | Nada é guardado. O texto tem só contagens; confira e cole no chat |
| Apagar o extrato | Lista de gastos → "Apagar histórico" → "Apagar N gastos do extrato" | A janela mostra a quantidade; depois os gastos dos avisos continuam na lista |
| Desfazer | No alto da Lista, toque em "Desfazer" | Tudo volta, com as categorias |
| Totais | Com internet, espere até uma hora e toque em Atualizar em Gastos | O aviso de cima some, e os números já não contam o que foi apagado |
| Não volta | Feche o app, abra de novo e espere um aviso novo | Só o gasto novo aparece |
| Leitor de tela | (opcional) Com o TalkBack, apague e volte à Lista | Ele começa pela frase "Você apagou…" |

## 10. Colocar o extrato de novo (app 0.14.0)

| Caso | O que fazer | Esperado |
|---|---|---|
| Relatório | Abra o mesmo PDF e copie o "Relatório da leitura", antes de guardar | Cole o relatório no chat antes de guardar. "Trechos que não batem" até uns 5, quase todos no começo ou no fim, é o esperado |
| Conferir | Leia o alto da tela do extrato | Quase todos os dias conferidos; compare 3 linhas com o app do Itaú |
| Já guardadas | Se o extrato de 23/12 ainda está no app | "já tinham entrado por um extrato", sem repetir |
| Liberar | Num dia que não bate, toque em "Liberar" | A janela mostra a diferença; só as linhas daquele dia entram |

## 11. Um card por lugar (app 0.15.0)

| Caso | O que fazer | Esperado |
|---|---|---|
| Abrir | Instale por cima e abra Gastos | Os cards mostram a soma e "12 vezes"; o que mais pesa no mês vem primeiro |
| Antes do toque | Toque num card de vários | A frase diz quantos mudam e a soma, e aparece "Ver os..." |
| Escolher | Toque na categoria, ou arraste o card | Todos vão juntos; "Desfazer" devolve todos |
| Separar | "Ver os..." → toque num diferente → escolha a categoria | Só ele sai; o card fica com um a menos |
| Depois | Num nome que você não reconhece, toque em "Depois" | O card vai para o fim e outro toma o lugar |
| Já importado | Procure um pagamento de cartão de loja, se houver | Voltou para os cards |
| Notificação | Responda um gasto novo de um lugar com gastos antigos | Só ele muda, e a frase diz quantos esperam |

## 12. Guardado (app 0.16.0)

| Caso | O que fazer | Esperado |
|---|---|---|
| Linha | Instale por cima e abra o app | Aparece "Guardado", com "Digitar": embaixo da parte laranja ou, se há cards para organizar, logo depois das categorias |
| Digitar | Some no Itaú o valor guardado de todos os cofrinhos, toque na linha e digite | A linha mostra o total |
| Extrato novo | Uns dias depois, com dinheiro guardado ou retirado, coloque um extrato novo | O total muda sozinho, ou o app pergunta "É de um cofrinho?" |
| Comparar | Toque na linha e compare com o Itaú | Só o rendimento de diferença. Se faltar um movimento, olhe com que palavras ele aparece no extrato |
| Corrigir | "Corrigir o valor", com o total do Itaú | A diferença aparece antes de confirmar, e não entra em Gastei nem em Recebi |
| Letra | Olhe a linha e a tela com a letra que você usa | Nada cortado |

## 13. Livre para gastar e faturas (app 0.17.0)

| Caso | O que fazer | Esperado |
|---|---|---|
| Antes | Instale por cima e abra o app | A primeira tela é a de antes, sem "Sobra", com "Quer ver quanto está livre para gastar?" embaixo das categorias |
| Digitar | Toque em "Digitar" e copie do Itaú o saldo, a fatura fechada, a aberta e o dia em que vence | O app segue para Faturas; o alto passa a mostrar "Livre para gastar" |
| Outro cartão | "Digitar a fatura de outro cartão": nome, total, vencimento e categoria | Se vence antes do próximo salário, o Livre baixa pelo total. Se vence depois, ele não muda, e um aviso diz o dia (app 0.20.0). Em Gastei, ela entra no mês em que vence, depois de até 5 minutos |
| Em partes | Pague uma parte por Pix e arraste o card para Fatura | O lugar Fatura mostra "29 de 359", com a barra; o Livre não baixa duas vezes |
| Desfazer | Toque em "Desfazer" logo depois | O card e o progresso voltam |
| Mudar o total | Faturas → "Mudar o total" | Os pagamentos ficam; só o que falta muda |
| Extrato | Uns dias depois, coloque um extrato novo | "Na conta" fica igual ao saldo do Itaú. Se o app perguntar de um Pix, responda |
| Comparar | Abra o Itaú e compare o saldo com "Na conta" | Igual. Se não for, veja se houve boleto, débito automático ou tarifa sem aviso, e toque em "Conferir com o Itaú" |
| Letra e arraste | Arraste até Fatura com a letra que você usa | O lugar não muda de tamanho, e nada sai cortado |

## 14. Divisão (app 0.18.0)

| Caso | O que fazer | Esperado |
|---|---|---|
| Abrir | Instale por cima e abra o app | Tudo como antes; sem card na mão, a última linha ainda mostra Ignorar |
| Devolver | Toque num Pix que você enviou para devolver a parte de alguém, e em Divisão. Sem card desses, toque no Pix na Lista de gastos e escolha "Divisão (devolvi a parte de alguém)" | Nos cards, Divisão aparece no lugar de Ignorar. A frase diz "Não contam no Gastei e saem do Recebi" |
| As antigas | Se aparecer "Algum destes também foi devolução?", marque só os que foram e toque em "Passar" | Só os marcados mudam. Sem outro Pix para o mesmo nome, a janela não aparece |
| Recebi | Espere uns 5 minutos e toque em Atualizar | O Recebi baixa pelo que você devolveu neste mês, com "Já sem R$ ... que devolvi" embaixo. O Livre para gastar não muda |
| Desfazer | Noutro Pix enviado, arraste até Divisão e toque em "Desfazer" | O card volta |
| A próxima | Quando fizer a próxima devolução para a mesma pessoa, olhe a notificação | Divisão é o primeiro botão, e nada entra sozinho |
| Letra | Olhe a linha de quatro e a janela com a letra que você usa | Nada cortado |

## 15. Suas categorias (app 0.19.0)

| Caso | O que fazer | Esperado |
|---|---|---|
| Abrir | Instale por cima e abra o app | Tudo como antes: as nove categorias na grade, e os mesmos números |
| Só Outros | Ponha um card em Outros e pegue o próximo card | O app pergunta "Quer dar um nome?", e as nove voltam sem você responder |
| Criar | Ponha outro card em Outros, toque em Criar, digite um nome e marque o que mais entra nela | O gasto e os marcados vão para a nova. A frase aparece com Desfazer |
| Desfazer | Repita com outro card, escolhendo a que você criou, e toque em "Desfazer" | O card volta de uma vez, sem passar por Outros. A categoria continua existindo |
| Arrastar | Arraste um card até Outros e dê o nome | Igual ao toque |
| Onde foi | Espere uns 5 minutos e toque em Atualizar | A categoria tem uma linha, com o desenho de etiqueta. O total do mês é o mesmo; só Outros baixou |
| Mudar o nome | Toque na linha dela em Onde foi e em "Mudar o nome" | O nome muda em todas as telas, e nenhum número muda |
| Juntar ou apagar | Crie uma só para o teste, com um gasto. Em Onde foi, toque nela, em "Juntar com outra ou apagar" e escolha Outros | O app diz quantos gastos são e avisa que não dá para desfazer. Depois de uns 5 minutos, o valor aparece em Outros e o total não muda |
| O próximo Pix | Quando fizer outro Pix para a mesma pessoa, olhe a notificação | A sua categoria aparece num botão, e nada entra sozinho |
| Letra | Olhe a grade, a janela de Criar e Onde foi com a letra que você usa | Nenhum nome cortado |
