#!/usr/bin/env bash
# Sorteia uma chave de assinatura de TESTE no computador do GitHub e a entrega ao Gradle pelas mesmas variáveis
# da chave real (ASSINATURA_ARQUIVO, ASSINATURA_SENHA, ASSINATURA_NOME). Vale só nesta execução e some com ela.
# Serve para montar e testar o release em todo envio sem tocar na chave real (docs/assinatura.md).
set -euo pipefail
pasta="${RUNNER_TEMP:?}/chave-teste"
mkdir -p "$pasta"
senha=$(openssl rand -hex 24)
echo "::add-mask::$senha"
keytool -genkeypair -noprompt -keystore "$pasta/teste.p12" -storetype PKCS12 \
  -storepass "$senha" -keypass "$senha" -alias teste -keyalg RSA -keysize 2048 -validity 2 \
  -dname "CN=Chave de teste das checagens" >/dev/null
{
  echo "ASSINATURA_ARQUIVO=$pasta/teste.p12"
  echo "ASSINATURA_SENHA=$senha"
  echo "ASSINATURA_NOME=teste"
} >> "$GITHUB_ENV"
echo "chave de teste pronta (vale só nesta execução)"
