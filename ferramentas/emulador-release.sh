#!/usr/bin/env bash
# Caso 10 no emulador: o APK release atualiza por cima de si mesmo quando a versão sobe e a chave é a mesma, e o
# Android recusa voltar para a versão menor (docs/assinatura.md). Os dois APKs foram montados com a mesma chave de
# TESTE, com versionCode 1000 (N) e 1001 (N+1). Variáveis: APK_RELEASE_N, APK_RELEASE_N1 (veja o workflow).
set -u
APP=app.itauavisos
falhou=0
passo() { echo; echo "== $*"; }
ok_ou_falha() { if [ "$2" -eq 0 ]; then echo "  ok: $1"; else echo "  FALHOU: $1"; falhou=1; fi; }
versao() { adb shell dumpsys package $APP | grep -m1 "versionCode=" | sed 's/.*versionCode=\([0-9]*\).*/\1/' | tr -d '\r'; }
instalado_em() { adb shell dumpsys package $APP | grep -m1 "firstInstallTime=" | tr -d '\r '; }

passo "Caso 10 - release: atualização por cima com a mesma chave, sem voltar versão"
# O app de teste dos casos 1 a 9 é assinado com a chave de debug; trocar de chave exige desinstalar, como no Redmi.
adb uninstall $APP >/dev/null 2>&1
adb install "$APK_RELEASE_N"; ok_ou_falha "release N instalado" $?
ok_ou_falha "versão instalada é a N (1000): $(versao)" $([ "$(versao)" = 1000 ] && echo 0 || echo 1)
antes=$(instalado_em)
adb install -r "$APK_RELEASE_N1"; ok_ou_falha "release N+1 instalado por cima do N, sem desinstalar" $?
ok_ou_falha "versão instalada é a N+1 (1001): $(versao)" $([ "$(versao)" = 1001 ] && echo 0 || echo 1)
ok_ou_falha "é a mesma instalação (data da primeira instalação não mudou)" $([ -n "$antes" ] && [ "$(instalado_em)" = "$antes" ] && echo 0 || echo 1)
if adb install -r "$APK_RELEASE_N" 2>&1 | grep -q "VERSION_DOWNGRADE"; then
  ok_ou_falha "voltar para a N é recusado (voltar atrás = publicar versão nova)" 0
else
  ok_ou_falha "voltar para a N é recusado (voltar atrás = publicar versão nova)" 1
fi
ok_ou_falha "continua na N+1 depois da recusa: $(versao)" $([ "$(versao)" = 1001 ] && echo 0 || echo 1)
adb uninstall $APP >/dev/null 2>&1
exit "$falhou"
