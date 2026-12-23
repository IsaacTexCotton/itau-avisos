# Assinatura fixa e atualização pelo celular (decisões D5, D6 e D7)

O app é instalado e atualizado pelo celular, com o APK da Release do GitHub. Para o Android aceitar uma versão
nova por cima da antiga, as duas precisam da mesma chave de assinatura e de um `versionCode` maior. Antes, cada
envio era assinado por uma chave de debug sorteada no GitHub, e atualizar exigia desinstalar.

## Como funciona
- **A chave:** um arquivo `avisos-itau.p12` (PKCS12, uma senha só) criado pelo Isaac no PC. Fica com ele, com uma
  cópia no Google Drive e a senha guardada em outro lugar. No GitHub, fica só nos três segredos do repositório
  (`ASSINATURA_CHAVE`, `ASSINATURA_SENHA`, `ASSINATURA_NOME`). Nunca no código, num commit, num log ou no chat.
- **A impressão digital:** `ferramentas/certificado-assinatura.txt` guarda a impressão digital SHA-256 do certificado.
  Ela é pública. Antes de publicar, o workflow confere que o APK foi assinado pela chave fixa.
- **Checagens (todo envio, qualquer branch):** o release é montado e analisado com uma chave de teste sorteada na hora
  (`ferramentas/chave-teste.sh`). No emulador, o caso 10 instala o release N, atualiza por cima com o N+1 (mesma chave
  de teste) e confere que voltar para o N é recusado. `ferramentas/versao.js` impede mudar o app sem subir a versão.
- **Publicar (`.github/workflows/publicar.yml`):** roda sozinho quando as Checagens terminam verdes num envio à main.
  Só publica se os três segredos existem, se a versão ainda não tem tag e se a main não andou depois daquele envio.
  Uma publicação de cada vez. Cria a Release `vX.Y.Z` com `itau-avisos-X.Y.Z.apk` e o texto da seção `## [X.Y.Z]` do
  CHANGELOG, e apaga a chave do computador do GitHub no fim, mesmo se algo falhar.
- **Por que não um ambiente do GitHub (`producao`):** em repositório privado no plano gratuito, o GitHub não oferece
  ambientes nem segredos de ambiente. Por isso a chave fica nos segredos do repositório, e só o workflow `Publicar`
  os usa. Ele roda sempre na versão que está na main, nunca na de uma branch. O limite que sobra: quem consegue enviar
  uma branch ao repositório conseguiria escrever um workflow que lê os segredos. Hoje só o Isaac e o Claude enviam.
  Com o GitHub Pro, dá para mover os segredos para um ambiente liberado só para a main.

## Criar a chave (uma vez, no PC, pelo Isaac)
Use o `keytool`, que vem com o Android Studio (pasta `jbr\bin`) ou com qualquer Java 17. No PowerShell, numa pasta
fora do repositório:

1. Criar a chave (ele pede a senha duas vezes; use uma senha forte e guarde no seu gerenciador de senhas):
   ```
   & "C:\Program Files\Android\Android Studio\jbr\bin\keytool.exe" -genkeypair -keystore avisos-itau.p12 -storetype PKCS12 -alias avisos -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=Avisos Itau"
   ```
2. Ver a impressão digital (pede a senha). Copie a linha `SHA256:` e mande para o Claude; ela é pública:
   ```
   & "C:\Program Files\Android\Android Studio\jbr\bin\keytool.exe" -list -v -keystore avisos-itau.p12
   ```
3. Copiar o arquivo em base64 para a área de transferência:
   ```
   [Convert]::ToBase64String([IO.File]::ReadAllBytes("$PWD\avisos-itau.p12")) | Set-Clipboard
   ```
4. No GitHub, no repositório: Settings → Secrets and variables → Actions → New repository secret. Crie três:
   - `ASSINATURA_CHAVE`: cole o que está na área de transferência.
   - `ASSINATURA_SENHA`: a senha do passo 1.
   - `ASSINATURA_NOME`: `avisos`
5. Limpe a área de transferência: `Set-Clipboard -Value " "`.
6. Guarde `avisos-itau.p12` no Google Drive. A senha fica no gerenciador de senhas, nunca no mesmo lugar do arquivo.

Depois que o Claude gravar a impressão digital em `ferramentas/certificado-assinatura.txt` e esse envio chegar à
main, a Release da versão atual é criada sozinha.

## Trocar do app de hoje para o da Release (uma vez)
O app instalado hoje foi assinado por outra chave, então desta vez é preciso desinstalar.
1. No app, toque em "Ver o diagnóstico" e confira **0 pendentes**. Se houver, toque em "Enviar agora e testar o script"
   e espere zerar. Pendentes só existem no celular e somem com a desinstalação.
2. Tenha à mão o endereço `.../exec` e a chave do script (Propriedades do script → `CHAVE`). Eles não mudam.
3. Desinstale "Canhoto" (ou "Avisos Itaú", até a 0.11.0).
4. No navegador do celular, entre no GitHub com a sua conta (o repositório é privado), abra o repositório → Releases
   → a versão mais nova → `itau-avisos-X.Y.Z.apk`. Baixe e instale.
5. Permita as configurações restritas de novo: Configurações → Apps → Canhoto → ⋮ → "Permitir configurações
   restritas".
6. Abra o app: cole o endereço e a chave, toque em "Salvar" e em "Enviar agora e testar o script". Depois em
   "Conferir os ajustes do celular", faça os sete ajustes e toque em "Conferi tudo". Por fim, "Ver o diagnóstico".

O que muda uma vez: o apelido do cartão (`#xxxx`), porque o segredo dele vai embora com o app. Avisos que ainda
estiverem na barra são lidos de novo, e o script ignora os que já viraram e-mail.

## Verificação de desenvolvedor do Android (decisão D12)
Desde 30/09/2026, no Brasil, o Android só instala sem aviso extra apps de desenvolvedor verificado. O app é assinado
pela chave fixa e baixado do GitHub, então conta como não verificado. Por isso a D5 (instalar e atualizar pelo celular)
vale **sujeita** a esta etapa. Escolha do Isaac: conta gratuita de distribuição limitada do Android Developer Console
(sem documento e sem taxa), com a lista de aparelhos autorizados. (Fontes e confiança: seção 8 de `docs/plano-correcoes-campo.md`.)
- **O que se cadastra:** o pacote `app.itauavisos` e a impressão digital SHA-256 da chave fixa (a mesma de
  `ferramentas/certificado-assinatura.txt`), mais o identificador do Redmi. Por isso a chave vem antes do cadastro.
- **A chave não pode mudar:** trocar a chave obriga a refazer o cadastro e a desinstalar o app.
- **O que ainda não sabemos (confirmar no console):** o limite de aparelhos (os textos do Google dizem 20 ou 50), se a
  autorização vale para toda atualização e quais telas aparecem. Anote e mande ao Claude.
- **Plano B:** fluxo avançado do Android (opções de desenvolvedor, reiniciar e esperar 24 horas; precisa ficar ligado
  para as atualizações) ou instalar pelo PC com ADB, que não passa pela verificação.
- **Primeiro uso:** se o Android barrar ou pedir confirmação extra na instalação ou na atualização, o roteiro
  `docs/roteiro-redmi.md` (itens 1b e 2) diz o que aparece e o que fazer.

## Atualizar (daqui para frente)
1. Se a Release diz que o script mudou, publique o script antes (veja o README).
2. No navegador do celular, logado no GitHub: Releases → a versão mais nova → baixe o APK e toque em "Atualizar".
3. Abra o app e toque em "Ver o diagnóstico". Endereço, chave, fila e ajustes continuam.
4. Na primeira atualização, anote se o Android pediu de novo "Permitir configurações restritas" e conte ao Claude
   (ainda não foi testado na HyperOS). Anote também qualquer confirmação extra (Play Protect, verificação de
   desenvolvedor).

O `app-debug` das Checagens continua existindo, mas é só para teste: ele não instala por cima do app da Release
(mesmo pacote, chave diferente).

## Para quem muda o código
- Mudou algo que vai no APK (`app/src/main`, `core/src/main`, arquivos do Gradle)? Suba `versionCode` e `versionName`
  em `app/build.gradle.kts` e mova as entradas de "Não publicado" para a seção `## [X.Y.Z] - data` do CHANGELOG.
  A checagem de versão falha se esquecer.
- Voltar atrás é publicar uma versão nova com o código antigo e um `versionCode` maior: o Android não instala
  versão menor por cima.

## Se der problema com a chave
- **Perdeu a chave e a cópia:** o app instalado não aceita mais atualização. É preciso criar uma chave nova, trocar a
  impressão digital (registro de decisão) e repetir a troca com desinstalação, como acima.
- **A chave vazou:** apague os três segredos, crie uma chave nova e faça o mesmo que no item acima.
- **O workflow Publicar falhou na impressão digital:** os segredos não são da chave fixa. Nada foi publicado; confira
  os segredos.
