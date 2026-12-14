#!/usr/bin/env bash
# Roda dentro do emulador (reactivecircus/android-emulator-runner). Etapa 1 da tarefa 3.6: instala o APK
# debug, abre a tela inicial e guarda o registro e uma foto da tela. Nenhum dado real: o app está recém-instalado.
set -u
PACOTE=app.itauavisos
falhou=0

adb wait-for-device
until [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = "1" ]; do sleep 2; done

adb install -r apk/*.apk || falhou=1
adb logcat -c
adb shell am start -W -n "$PACOTE/.TelaAvisos" || falhou=1

# Espera por condição (até 30 s), nunca um tempo fixo.
for _ in $(seq 1 15); do
  adb shell pidof "$PACOTE" >/dev/null 2>&1 && break
  sleep 2
done
adb shell pidof "$PACOTE" >/dev/null 2>&1 || { echo "O app não está rodando"; falhou=1; }

sleep 3
adb exec-out screencap -p > tela.png
adb logcat -d > logcat.txt

if grep -q "FATAL EXCEPTION" logcat.txt; then
  echo "O app caiu (veja logcat.txt)"
  grep -A8 "FATAL EXCEPTION" logcat.txt | head -30
  falhou=1
fi
exit "$falhou"
