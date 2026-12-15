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

## 2. Instalar o app (tarefa 1.4)
1. No navegador do celular, logado no GitHub: repositório → Releases → versão mais nova → `itau-avisos-X.Y.Z.apk`.
   Se já houver um app antigo (debug), siga antes "Trocar do app de hoje para o da Release" em `docs/assinatura.md`.
2. Permita as configurações restritas: Configurações → Apps → Avisos Itaú → ⋮ → "Permitir configurações restritas".
3. Abra o app, cole o endereço e a chave, toque em Salvar e em "Enviar agora".
4. Toque em "Conferir os ajustes do celular" e faça os sete ajustes, na ordem. Toque em "Conferi tudo".
5. Toque em "Ver o diagnóstico". Deve dizer que está tudo certo.

## 3. Avisos reais (tarefa 1.5)
Use o celular normalmente por 3 dias, com um reinício no meio. No fim, confira no Gmail (marcador
Itaú/Avisos) um e-mail de cada tipo de aviso e mande o relatório do diagnóstico.

## 4. Casos da tarefa 3.5
Para cada caso, depois de fazer, abra o diagnóstico e confira o resultado esperado.

| Caso | O que fazer | Esperado |
|---|---|---|
| Modo avião | Ligue o modo avião, receba um aviso do Itaú (ou faça um Pix pequeno seu), espere 5 min, desligue o modo avião | O aviso fica "na fila" e depois vira "entregue"; um único e-mail |
| Reinício | Reinicie o celular, sem abrir o app | Em até 15 min o ícone fixo volta e o diagnóstico mostra a leitura conectada |
| Acesso retirado | Desligue "Avisos Itaú" em acesso a notificações | Aviso no celular, diagnóstico com o problema, e-mail `[ITAU-ALERTA]` no Gmail |
| Acesso devolvido | Ligue de novo | Diagnóstico volta a "Tudo certo" |
| Atualização por cima | Instale a Release seguinte por cima ("Atualizar") | O app volta sozinho, sem perder a fila nem a chave; anote se pediu de novo as configurações restritas |
| Autoteste | Toque em "Testar a leitura agora" | Resultado "ok" no diagnóstico |
| Resumo | Espere as 23h | E-mail `[ITAU-RESUMO]` terminando em "Tudo certo." |

Quando todos os casos derem o esperado, a fase 3 fecha e o Claude detalha a fase 4 com você.
