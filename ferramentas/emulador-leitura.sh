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

# ---------- apoio ----------
postar() { # tag, título, texto (inventados)
  adb shell "am start -n com.itau/app.itauavisos.falso.Postar --es tag $1 --es titulo '$2' --es texto '$3'" >/dev/null || falhou=1
}
entregues() { awk -F'avisos_criados=' 'NF>1{split($2,a," ");s+=a[1]}END{print s+0}' "$REGISTRO"; }
esperar_entregues() { # quantos, segundos
  local fim=$((SECONDS + $2))
  while [ "$(entregues)" -lt "$1" ] && [ "$SECONDS" -lt "$fim" ]; do sleep 2; done
  [ "$(entregues)" -ge "$1" ]
}
conferir_vigia() { # faz a conferência do vigia agora e mostra a resposta
  local antes depois
  antes=$(adb logcat -d -s EmuladorTeste:I | grep -c "vigia acao=")
  adb shell am broadcast -n "$APP/.VigiarPeloTeste" >/dev/null
  for _ in $(seq 1 15); do
    depois=$(adb logcat -d -s EmuladorTeste:I | grep -c "vigia acao=")
    [ "$depois" -gt "$antes" ] && break
    sleep 1
  done
  adb logcat -d -s EmuladorTeste:I | grep "vigia acao=" | tail -1 | sed 's/^.*EmuladorTeste: /  /'
}
rede_ativa() { # linha "Active default network" do Android: "none" quando não há rede
  adb shell dumpsys connectivity 2>/dev/null | grep -m1 "Active default network" | tr -d '\r'
}
modo_aviao() { # on|off; espera a rede mudar de verdade (nunca um tempo fixo)
  local v=0 cmd=disable
  [ "$1" = on ] && { v=1; cmd=enable; }
  adb shell cmd connectivity airplane-mode $cmd >/dev/null 2>&1 || {
    adb shell settings put global airplane_mode_on $v
    adb shell am broadcast -a android.intent.action.AIRPLANE_MODE --ez state $([ $v = 1 ] && echo true || echo false) >/dev/null
  }
  local fim=$((SECONDS + 60)) l
  while [ "$SECONDS" -lt "$fim" ]; do
    l=$(rede_ativa)
    if [ "$1" = on ]; then case "$l" in *none*|"") break;; esac
    else case "$l" in *none*|"") ;; *) break;; esac; fi
    sleep 2
  done
  sleep 3
  echo "  modo avião: $(adb shell settings get global airplane_mode_on | tr -d '\r') | ${l:-sem linha de rede}"
}
ok_ou_falha() { # descrição, condição (0 = ok)
  if [ "$2" -eq 0 ]; then echo "OK: $1"; else echo "FALHA: $1"; falhou=1; fi
}

# ---------- caso 1: leitura real ----------
passo "Caso 1 - leitura real: aviso inventado vira e-mail, uma vez só"
postar t1 "Compra aprovada" 'Compra de R$ 12,34 aprovada em LOJA DE TESTE'
esperar_entregues 1 180; ok_ou_falha "o aviso 1 virou e-mail" $?
sleep 20
ok_ou_falha "sem repetição ($(entregues) entregue(s))" $([ "$(entregues)" -eq 1 ] && echo 0 || echo 1)
echo "--- registro do servidor falso"; cat "$REGISTRO"

# ---------- caso 2: modo avião ----------
passo "Caso 2 - modo avião: aviso espera a internet e chega uma vez só"
modo_aviao on
postar t2 "Pix recebido" 'Pix recebido de FULANO DE TESTE no valor de R$ 50,00'
sleep 25
ok_ou_falha "com o modo avião ligado nada foi enviado" $([ "$(entregues)" -eq 1 ] && echo 0 || echo 1)
modo_aviao off
esperar_entregues 2 180; ok_ou_falha "depois da internet voltar o aviso 2 virou e-mail" $?
sleep 20
ok_ou_falha "sem repetição ($(entregues) entregue(s))" $([ "$(entregues)" -eq 2 ] && echo 0 || echo 1)

# ---------- caso 3: acesso retirado e devolvido ----------
passo "Caso 3 - acesso a notificações retirado de propósito gera o alerta; devolvido, volta a ler"
echo "vigia com o acesso ligado:"; conferir_vigia
adb shell cmd notification disallow_listener "$APP/$APP.OuvinteItau" || falhou=1
sleep 3
echo "vigia com o acesso desligado:"; conferir_vigia
for _ in $(seq 1 60); do grep -q "perdeu o acesso a notificações" "$REGISTRO" && break; sleep 2; done
grep -q "perdeu o acesso a notificações" "$REGISTRO"; ok_ou_falha "e-mail de alerta de acesso perdido" $?
adb shell cmd notification allow_listener "$APP/$APP.OuvinteItau" || falhou=1
sleep 5
echo "vigia com o acesso devolvido:"; conferir_vigia
postar t3 "Compra aprovada" 'Compra de R$ 8,90 aprovada em PADARIA DE TESTE'
esperar_entregues 3 180; ok_ou_falha "devolvido o acesso, o aviso 3 virou e-mail" $?

# ---------- caso 4: atualização por cima ----------
passo "Caso 4 - atualização por cima (adb install -r): configuração e leitura continuam"
adb install -r "$APK_APP" || falhou=1
sleep 10
postar t4 "Compra aprovada" 'Compra de R$ 21,00 aprovada em MERCADO DE TESTE'
esperar_entregues 4 180; ok_ou_falha "depois da atualização o aviso 4 virou e-mail, sem configurar de novo" $?
sleep 20
ok_ou_falha "sem repetição ($(entregues) entregue(s) no total)" $([ "$(entregues)" -eq 4 ] && echo 0 || echo 1)

# ---------- caso 5: fila e atualização juntas ----------
passo "Caso 5 - aviso preso sem internet sobrevive à atualização por cima e chega uma vez só"
modo_aviao on
postar t5 "Pix enviado" 'Pix enviado para BELTRANO DE TESTE no valor de R$ 15,00'
sleep 10
adb install -r "$APK_APP" || falhou=1
sleep 10
ok_ou_falha "preso durante a atualização: nada enviado ($(entregues) entregue(s))" $([ "$(entregues)" -eq 4 ] && echo 0 || echo 1)
modo_aviao off
esperar_entregues 5 180; ok_ou_falha "depois da internet voltar o aviso 5 (que estava na fila) virou e-mail" $?
sleep 20
ok_ou_falha "sem repetição ($(entregues) entregue(s) no total)" $([ "$(entregues)" -eq 5 ] && echo 0 || echo 1)

# ---------- caso 6: reinício ----------
passo "Caso 6 - reinício: o aviso da fila sobrevive, o ícone fixo e a leitura voltam"
modo_aviao on
postar t6 "Compra aprovada" 'Compra de R$ 33,30 aprovada em LIVRARIA DE TESTE'
sleep 10
echo "reiniciando o emulador"
adb reboot
sleep 15
adb wait-for-device
fim=$((SECONDS + 240))
until [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ] || [ "$SECONDS" -ge "$fim" ]; do sleep 3; done
ok_ou_falha "o emulador voltou do reinício" $([ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ] && echo 0 || echo 1)
echo "  proxy depois do reinício: $(adb shell settings get global http_proxy | tr -d '\r')"
for _ in $(seq 1 30); do
  adb shell dumpsys activity services $APP 2>/dev/null | grep -q "ServicoFixo" && break; sleep 3
done
adb shell dumpsys activity services $APP 2>/dev/null | grep -q "ServicoFixo"
ok_ou_falha "o ícone fixo voltou sozinho depois do reinício" $?
modo_aviao off
esperar_entregues 6 240; ok_ou_falha "o aviso 6, que estava na fila, virou e-mail depois do reinício" $?
postar t7 "Pix recebido" 'Pix recebido de CICLANO DE TESTE no valor de R$ 70,00'
esperar_entregues 7 180; ok_ou_falha "depois do reinício a leitura voltou: o aviso 7 virou e-mail" $?
sleep 20
ok_ou_falha "sem repetição ($(entregues) entregue(s) no total)" $([ "$(entregues)" -eq 7 ] && echo 0 || echo 1)

passo "Registro final do servidor falso"; cat "$REGISTRO"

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
