# Publicação automática do script

Quando uma mudança do script entra na main e as Checagens passam, o GitHub envia `script/src` ao Google e atualiza a **mesma**
implantação. O endereço que o app usa não muda, e a chave do script, a fila, a planilha e os gatilhos ficam como estão: a publicação
só troca os arquivos de código.

## O que o Isaac faz uma vez (num computador)

Use uma janela anônima, com a sua conta Google dona do script e a sua conta do GitHub. A credencial **não fica no computador**: o
comando roda num terminal temporário do próprio Google, dentro do navegador. Nunca cole nada disto no chat.

### 1. Ligar a opção na conta Google
Abra https://script.google.com/home/usersettings e ligue **API Google Apps Script**.

### 2. Autorizar
1. Abra https://shell.cloud.google.com/?ephemeral=true e espere o terminal aparecer. Na primeira vez o Google pede para você aceitar os
   termos do Cloud Shell e pode pedir a verificação em duas etapas. Não precisa de cartão nem de criar projeto.
2. Cole isto no terminal e aperte Enter:
   ```
   mkdir -p ~/itau && cd ~/itau
   echo '{"scriptId":"x"}' > .clasp.json
   echo '{"oauthScopes":["https://www.googleapis.com/auth/script.projects","https://www.googleapis.com/auth/script.deployments"]}' > appsscript.json
   npm_config_ignore_scripts=true npx --yes @google/clasp@3.4.1 -A ~/itau/autorizacao.json login --no-localhost --use-project-scopes
   ```
3. Aparece um link comprido. Clique nele, escolha a **mesma conta**, marque **as duas caixas** e continue. O nome que aparece é
   "clasp", a ferramenta oficial do Google para o Apps Script.
4. O navegador vai parar numa página de erro que começa com `localhost`. **É assim mesmo.** Copie o endereço inteiro dessa página, cole
   no terminal e aperte Enter. Se ele disser que você entrou como "unknown user", também está certo.
5. Mostre a autorização: `cat ~/itau/autorizacao.json`

### 3. Guardar os três segredos no GitHub
Abra https://github.com/IsaacTexCotton/itau-avisos/settings/secrets/actions/new e crie um de cada vez:

| Nome | O que colar |
|---|---|
| `SCRIPT_AUTORIZACAO` | tudo o que o passo 2.5 mostrou, do primeiro `{` ao último `}` |
| `SCRIPT_ID` | o endereço da barra do navegador com o editor do script aberto (termina em `/edit`) |
| `SCRIPT_IMPLANTACAO` | no editor: **Implantar → Gerenciar implantações** → o endereço do **App da Web** que o celular usa (termina em `/exec`) |

### 4. Limpar
1. No terminal: `rm -rf ~/itau`, e feche a aba. O terminal temporário apaga o resto sozinho.
2. Copie uma palavra qualquer, para a autorização sair da área de transferência. No Windows, aperte **Windows + V** e escolha
   **Limpar tudo**, se o histórico estiver ligado.
3. Feche a janela anônima.

Se o terminal do Google não abrir, o mesmo comando serve num Codespace vazio do GitHub (https://github.com/codespaces/new). No fim,
apague o Codespace.

## O que essa autorização permite
- **Permite:** ver, criar e alterar **todos** os seus projetos do Apps Script, e as publicações deles. Quem tivesse a autorização poderia trocar o
  código de um projeto, e o código roda com as permissões que você já deu a ele. Neste script, isso alcança a chave do app e os gastos
  guardados na planilha; se outro projeto seu lê o Gmail ou o Drive, alcança isso também.
- **Não permite** diretamente: ler o seu Gmail, abrir o seu Drive ou trocar a sua senha.
- **Onde fica:** só nos segredos do GitHub, que ninguém consegue ler de volta, nem você. Só o passo que publica os recebe.
- **Como cancelar:** https://myaccount.google.com/connections → **clasp** → excluir as conexões. Vale na hora. Depois, apague os três segredos.
- **Quando vence:** se ficar 6 meses sem uso ou se você cancelar. O workflow fica vermelho e diz que venceu: refaça os passos 2 a 4.

## No dia a dia
- O Isaac diz "juntar e publicar", a mudança entra na main e o script vai junto. Sem mudança no script, o workflow só confere e termina.
- **Rodar de novo:** GitHub → Actions → **Publicar script** → **Run workflow** (só na main).
- O workflow do app (`publicar.yml`) é outro: se o do script falhar, o app é publicado do mesmo jeito, e vice-versa.

O workflow para **antes de mexer** se: falta um segredo, a autorização venceu ou permite coisa demais, o projeto no Google tem um
arquivo que não está no repositório, a versão pede uma permissão nova, ou essa versão do script já foi enviada e não ficou no ar.
Se algo falhar **depois** de mexer, ele volta sozinho ao código e à versão de antes. No fim ele confere no Google que a versão no ar é
igual ao repositório e que o endereço responde (com um pedido vazio, sem chave, que o script recusa sem gravar nada).

## Voltar atrás
- **O jeito certo:** desfazer a mudança na main, com um número de versão novo em `VERSAO_SCRIPT`. O workflow publica o código antigo.
- **Com pressa:** no editor, **Implantar → Gerenciar implantações** → lápis → escolha a versão anterior → **Implantar**. Isso troca o que o endereço
  do app responde. Os gatilhos (a cada 5 minutos, 23h) usam o código que está no editor, então cole também os arquivos antigos. A versão
  desfeita não volta sozinha no próximo envio; só pelo botão **Run workflow**.

O Google guarda até 200 versões por projeto, e cada publicação gasta uma. Se encher: no editor, **Histórico do projeto** → excluir as antigas.

## Permissão nova
Se um dia o script pedir uma permissão nova do Google (`oauthScopes` no `appsscript.json`), só o Isaac pode aceitar: cole os arquivos
da versão nova no editor, rode qualquer função, aceite a permissão e use **Run workflow**.

## Para quem muda o código
- `ferramentas/publicar-script.js` fala direto com a API do Apps Script (`script.googleapis.com/v1`) e não usa nenhuma biblioteca. O
  `clasp` serve só para a autorização: dentro do GitHub ele traria umas 300 bibliotecas de terceiros para perto da credencial.
- Conta de serviço não serve: a API do Apps Script não aceita. A autorização tem que ser da conta dona.
- O registro do Actions é público. Nunca escreva nele o que o Google responde, só os textos do próprio arquivo.
- Toda mudança do script sobe `VERSAO_SCRIPT` em `script/src/Codigo.js`.
- Os segredos ficam no repositório, e não num ambiente do GitHub, pelo motivo de `docs/assinatura.md`: quem consegue enviar uma branch a
  este repositório conseguiria lê-los. Hoje só o Isaac e o Claude enviam.
- Testes: `script/test/publicar-script.test.js`, contra um Google imitado.
