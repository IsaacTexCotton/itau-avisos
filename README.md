# Canhoto (antes Avisos Itaú)

Lê os avisos do app do Itaú no Android e entrega cada um como e-mail na própria conta Google,
por um script do Google Apps Script, com cartão, CPF e conta mascarados. Repositório privado.

- Regras e testes: veja `CLAUDE.md`.
- Contrato do envio: `docs/contrato.md`.
- Formato do e-mail: `docs/formato-email.md`.
- Planilha (script 0.5.0): uso, regras e publicação em `docs/planilha.md`.
- Roteiro de instalação e testes no Redmi: `docs/roteiro-redmi.md`.
- Testes no emulador (GitHub): `docs/proposta-emulador.md`.

- Publicação automática do script: `docs/publicar-script.md`.
- Assinatura fixa, instalação e atualização pelo celular: `docs/assinatura.md`.

Instalar e atualizar: no celular, logado no GitHub, Releases → versão mais nova → `itau-avisos-X.Y.Z.apk`.
A primeira troca do app antigo para o da Release exige desinstalar uma vez (passo a passo em `docs/assinatura.md`).
O `app-debug` de Actions → Checagens é só para teste e não instala por cima do app da Release.
Quando o contrato do envio muda (docs/contrato.md), **publique o script novo antes de instalar o app novo**:
o script 0.3.x recusa o formato 3 do app 0.4.0 com `formato_invalido`, e o app para de enviar até alguém tocar em "Tentar de novo".
O script 0.4.0 e o 0.5.0 aceitam os formatos 1, 2 e 3.
Depois de instalar, abra o app, toque em "Verificações" (o botão no alto, à direita) e em "Ver o diagnóstico": a tela diz se está tudo certo e tem o relatório para copiar.

## Chave do script
- Rode `gerarChave` uma vez no editor do script. Ela grava a chave nas Propriedades do script e mostra no registro
  só os 4 últimos caracteres, para conferir.
- Para copiar a chave: Configurações do projeto → Propriedades do script → `CHAVE`. Cole em Verificações, no app.
- Se uma versão antiga do script (0.3.1 ou anterior) já mostrou a chave inteira no registro de execuções:
  rode `gerarChave` de novo (chave nova), copie a nova das Propriedades para o app e apague as execuções antigas
  (Execuções → selecionar → Excluir). A chave antiga deixa de valer assim que a nova é gravada.
- `ferramentas/checagens.js` recusa `Logger.log`/`console.log` que citem a chave.
