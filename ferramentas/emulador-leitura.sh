#!/usr/bin/env bash
# Roda dentro do emulador (reactivecircus/android-emulator-runner). Etapa 2 da tarefa 3.6, caso "leitura real":
# um aviso inventado do "Itaú" (app falso de pacote com.itau) precisa ser lido pelo app, enviado ao servidor falso
# e virar e-mail uma única vez. Variáveis: APK_APP, APK_FALSO, CERT, CHAVE_CERT, REGISTRO (veja o workflow).
# O Claude só lê o log do job, então tudo o que importa sai no log; o texto é inventado, nunca real.
set -u
APP=app.itauavisos
FALSO=com.itau
falhou=0
CHAVE_TESTE=$(openssl rand -hex 24)
export CHAVE_TESTE
ENDERECO="https://script.google.com/macros/s/AKfycb$(openssl rand -hex 20)/exec"

passo() { echo; echo "== $*"; }

passo "Servidor falso e proxy"
: > "$REGISTRO"
node emulador/servidor-falso.js "$CERT" "$CHAVE_CERT" "$REGISTRO" &
SERVIDOR=$!
for _ in $(seq 1 20); do grep -q "proxy no ar" "$REGISTRO" && break; sleep 1; done
grep -q "proxy no ar" "$REGISTRO" || { echo "O servidor falso não subiu"; cat "$REGISTRO"; exit 1; }

passo "Emulador pronto"
adb wait-for-device
until [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = "1" ]; do sleep 2; done
adb shell settings put global http_proxy 10.0.2.2:8888
echo "proxy do emulador: $(adb shell settings get global http_proxy | tr -d '\r')"

passo "Instalar os dois apps e dar as permissões"
adb install -r "$APK_APP" || falhou=1
adb install -r "$APK_FALSO" || falhou=1
adb shell pm grant $APP android.permission.POST_NOTIFICATIONS || falhou=1
adb shell pm grant $FALSO android.permission.POST_NOTIFICATIONS || falhou=1
adb shell cmd notification allow_listener "$APP/$APP.OuvinteItau" || falhou=1
adb logcat -c
adb shell am start -W -n "$APP/.TelaAvisos" >/dev/null || falhou=1

passo "Configurar o app (endereço e chave de teste, sorteados agora)"
adb shell am broadcast -n "$APP/.ConfigurarPeloTeste" \
  --es endereco "$ENDERECO" --es chave "$CHAVE_TESTE" >/dev/null
for _ in $(seq 1 15); do
  adb logcat -d -s EmuladorTeste:I | grep -q "configurado=true" && break
  sleep 1
done
adb logcat -d -s EmuladorTeste:I | grep -q "configurado=true" && echo "app configurado" \
  || { echo "O app não ficou configurado"; adb logcat -d -s EmuladorTeste:I | tail -3; falhou=1; }

passo "Publicar um aviso inventado como se fosse do Itaú"
adb shell 'am start -n com.itau/app.itauavisos.falso.Postar --es tag teste1 --es titulo "Compra aprovada" --es texto "Compra de R\$ 12,34 aprovada em LOJA DE TESTE"' >/dev/null || falhou=1

passo "Esperar o servidor registrar o e-mail (até 3 minutos)"
for _ in $(seq 1 90); do
  grep -q "avisos=1 ok=true erro=- avisos_criados=1" "$REGISTRO" && break
  sleep 2
done
echo "--- registro do servidor falso"; cat "$REGISTRO"
if grep -q "avisos=1 ok=true erro=- avisos_criados=1" "$REGISTRO"; then
  echo "OK: o aviso foi lido, enviado e virou e-mail"
else
  echo "FALHA: nenhum e-mail criado para o aviso"; falhou=1
fi

passo "Sem repetição: esperar mais um pouco e contar de novo"
sleep 20
total=$(grep -c "avisos_criados=1" "$REGISTRO")
[ "$total" -eq 1 ] && echo "OK: um único e-mail de aviso (e-mails de alerta, se houver, aparecem no registro acima)" || { echo "FALHA: $total envios criaram e-mail de aviso"; falhou=1; }

if [ "$falhou" -ne 0 ]; then
  passo "Para diagnosticar (nada de dado real)"
  echo "-- leitores de notificação"; adb shell dumpsys notification | grep -i "listener\|itauavisos" | head -12
  echo "-- trabalhos agendados do app"; adb shell dumpsys jobscheduler | grep -i -A3 "$APP" | head -20
  echo "-- rede"; adb shell dumpsys connectivity | grep -i "proxy\|validated" | head -6
  echo "-- registro do app (sem a chave: o app nunca a escreve)"
  adb logcat -d | grep -i "itauavisos\|EmuladorTeste\|WM-\|AndroidRuntime\|FATAL" | tail -60
fi

adb exec-out screencap -p > tela.png
adb logcat -d > logcat.txt
cp "$REGISTRO" servidor.log
kill "$SERVIDOR" 2>/dev/null
exit "$falhou"
