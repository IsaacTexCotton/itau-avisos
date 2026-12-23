#!/usr/bin/env bash
# Autoriza a publicação automática do script (docs/publicar-script.md, passo 2). Roda no terminal temporário do Google (Cloud Shell).
# Quem faz o login é o clasp, a ferramenta oficial do Google, só com as duas permissões necessárias. Este arquivo mostra o link,
# confere o endereço colado (e diz o que faltou, em vez de desistir) e, no fim, mostra a autorização. Não manda nada a lugar nenhum
# além do Google.
entrar() {
  rm -rf ~/itau; mkdir -p ~/itau; cd ~/itau || return
  echo '{"scriptId":"x"}' > .clasp.json
  echo '{"oauthScopes":["https://www.googleapis.com/auth/script.projects","https://www.googleapis.com/auth/script.deployments"]}' > appsscript.json
  (npm_config_ignore_scripts=true npx --yes @google/clasp@3.4.1 -A ~/itau/autorizacao.json login --use-project-scopes --redirect-port 8765 > saida.txt 2>&1 &)
  echo "Preparando, espere o link..."
  local link="" i u e c s
  for i in $(seq 90); do link=$(grep -o 'https://accounts.google.com[^ ]*' saida.txt | head -1); [ -n "$link" ] && break; sleep 1; done
  [ -z "$link" ] && { echo "NAO ABRIU:"; tail -3 saida.txt; return; }
  s=$(echo "$link" | grep -o '[?&]state=[^&]*' | cut -d= -f2)
  printf '\n1) Selecione com o mouse TODO o link abaixo, de https ate o final, copie e cole na barra de endereco de uma aba nova:\n\n%s\n\n' "$link"
  while true; do
    read -r -p "2) Cole aqui o endereco da pagina de erro e aperte Enter: " u || return
    e=$(echo "$u" | grep -o '[?&]state=[^&[:space:]]*' | cut -d= -f2)
    c=$(echo "$u" | grep -o '[?&]code=[^&[:space:]]*' | cut -d= -f2)
    u=${u//[[:space:]]/}
    # So o comeco diz de que pagina e: o endereco certo tambem traz "iss=https://accounts.google.com" no meio.
    if [ -z "$u" ]; then echo ">> Veio vazio. Cole o endereco."
    elif [[ "$u" == https://accounts.google.com/*oauth/error* ]]; then echo ">> O Google nao aceitou o link: ele foi copiado pela metade. Copie o link inteiro de novo."
    elif [[ "$u" == https://accounts.google.com* ]]; then echo ">> Esse e o link do Google. Falta o da pagina de erro, que comeca com localhost:8765."
    elif [ -z "$e" ] || [ -z "$c" ]; then echo ">> O endereco veio incompleto. Clique na barra, Ctrl+A, Ctrl+C."
    elif [ "$e" != "$s" ]; then echo ">> Esse endereco e de uma tentativa antiga. Use o link que esta acima."
    elif [[ "$u" != *script.projects* || "$u" != *script.deployments* ]]; then echo ">> Faltou marcar as duas caixas. Abra o link de novo e marque as duas."
    else break; fi
  done
  curl -s -o /dev/null "http://localhost:8765/?state=$e&code=$c"
  for i in $(seq 20); do grep -q refresh_token autorizacao.json 2>/dev/null && break; sleep 1; done
  if grep -q refresh_token autorizacao.json 2>/dev/null; then printf '\nDEU CERTO. Copie daqui para baixo, do primeiro { ao ultimo }:\n\n'; cat autorizacao.json; echo
  else echo "NAO DEU CERTO:"; grep -v '^npm\|accounts.google.com' saida.txt | tail -3; echo 'Rode o comando de novo.'; fi
}
entrar
