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

# ---------- caso 7: autoteste ----------
passo "Caso 7 - autoteste: sem acesso fica anotado; com a leitura ligada passa"
adb shell cmd notification disallow_listener "$APP/$APP.OuvinteItau" || falhou=1
sleep 3
adb shell am broadcast -n "$APP/.AutotestePeloTeste" >/dev/null
sleep 3
adb shell cmd notification allow_listener "$APP/$APP.OuvinteItau" || falhou=1
sleep 8
postar t8 "Compra aprovada" 'Compra de R$ 5,50 aprovada em CAFE DE TESTE'
esperar_entregues 8 180; ok_ou_falha "aviso 8 entregue" $?
grep -q "avisos=1 .*autoteste=sem_acesso" "$REGISTRO"; ok_ou_falha "o envio levou o autoteste sem_acesso" $?
adb shell am broadcast -n "$APP/.AutotestePeloTeste" >/dev/null
sleep 15
postar t9 "Pix recebido" 'Pix recebido de TESTE DA SILVA no valor de R$ 9,00'
esperar_entregues 9 180; ok_ou_falha "aviso 9 entregue" $?
grep -q "avisos=1 .*autoteste=passou" "$REGISTRO"; ok_ou_falha "o envio levou o autoteste passou (a leitura viu a notificação de teste)" $?

# ---------- caso 8: app encerrado à força (como a Xiaomi faz) ----------
passo "Caso 8 - app encerrado à força: abrir o app recupera o aviso, uma vez só"
adb shell am force-stop $APP
sleep 5
postar t10 "Compra aprovada" 'Compra de R$ 14,90 aprovada em FARMACIA DE TESTE'
sleep 30
echo "  com o app parado: $(entregues) entregue(s) (antes eram 9)"
adb shell am start -W -n "$APP/.TelaAvisos" >/dev/null
esperar_entregues 10 180; ok_ou_falha "depois de abrir o app o aviso 10 virou e-mail" $?
sleep 20
ok_ou_falha "sem repetição ($(entregues) entregue(s) no total)" $([ "$(entregues)" -eq 10 ] && echo 0 || echo 1)

# ---------- caso 9: restrições de segundo plano (appops, standby restrito, doze) ----------
passo "Caso 9 - segundo plano restrito: o aviso espera e chega quando as restrições saem"
adb shell cmd appops set $APP RUN_IN_BACKGROUND ignore
adb shell am set-standby-bucket $APP restricted
adb shell dumpsys deviceidle enable >/dev/null 2>&1
adb shell dumpsys deviceidle force-idle 2>&1 | head -2
echo "  faixa de espera do app: $(adb shell am get-standby-bucket $APP | tr -d '\r')"
postar t11 "Pix enviado" 'Pix enviado para TESTE FILHO no valor de R$ 3,00'
sleep 40
echo "  sob restrição: $(entregues) entregue(s) (antes eram 10)"
adb shell dumpsys deviceidle unforce >/dev/null 2>&1
adb shell am set-standby-bucket $APP active
adb shell cmd appops set $APP RUN_IN_BACKGROUND allow
echo "restrições retiradas; vigia:"; conferir_vigia
esperar_entregues 11 240; ok_ou_falha "sem as restrições o aviso 11 virou e-mail" $?
sleep 20
ok_ou_falha "sem repetição ($(entregues) entregue(s) no total)" $([ "$(entregues)" -eq 11 ] && echo 0 || echo 1)

# ---------- apoio dos casos 11 e 12 ----------
postar_estilo() { # tag, estilo, título, texto (inventados, só ASCII); o app falso é o do pacote em PACOTE_POSTAR
  local c="am start -n ${PACOTE_POSTAR:-com.itau}/app.itauavisos.falso.Postar --es tag $1 --es estilo $2"
  [ -n "${3:-}" ] && c="$c --es titulo '$3'"
  [ -n "${4:-}" ] && c="$c --es texto '$4'"
  adb shell "$c" >/dev/null || falhou=1
  sleep 2 # um pedido de cada vez: a tela invisível do app falso reaproveita a anterior se ainda estiver fechando
}
funil() { # pede ao app os contadores e mostra a linha "funil vistas=..." (só números e nomes de pacote)
  local antes depois
  antes=$(adb logcat -d -s EmuladorTeste:I | grep -c "funil conectado=")
  adb shell am broadcast -n "$APP/.DiagnosticoPeloTeste" >/dev/null
  for _ in $(seq 1 15); do
    depois=$(adb logcat -d -s EmuladorTeste:I | grep -c "funil conectado=")
    [ "$depois" -gt "$antes" ] && break
    sleep 1
  done
  adb logcat -d -s EmuladorTeste:I | grep "funil conectado=" | tail -1 | sed 's/^.*EmuladorTeste: //'
}
campo() { sed -n "s/.*[ ]$1=\([^ ]*\).*/\1/p"; } # valor de "nome=valor" numa linha do funil
esperar_funil() { # campo, valor mínimo, segundos
  local fim=$((SECONDS + $3)) v
  while [ "$SECONDS" -lt "$fim" ]; do
    v=$(funil | campo "$1")
    [ "${v:-0}" -ge "$2" ] && return 0
    sleep 3
  done
  return 1
}
no_registro() { grep -q -- "$1" "$REGISTRO"; }
alerta_pacote_na_barra() { # a notificação local de "app do Itaú com outro nome" (id 5) está na barra do app?
  adb shell dumpsys notification --noredact | grep -q "|$APP|5|null|"
}

# ---------- caso 11: notificação em cada estilo ----------
passo "Caso 11 - estilos de notificação: grande, lista, mensagens e só subtexto viram e-mail; vazio e resumo ficam contados"
base=$(funil); echo "antes: $base"
v0=$(echo "$base" | campo vistas); s0=$(echo "$base" | campo sem_texto); r0=$(echo "$base" | campo resumo)
postar_estilo e1 grande "Compra aprovada" 'Compra de R$ 45,90 aprovada em LOJA GRANDE DE TESTE'
postar_estilo e2 lista "Pix recebido" 'Pix recebido|R$ 10,00 de FULANO DE TESTE'
postar_estilo e3 mensagens "Itau" 'Compra de R$ 33,00|em PADARIA MENSAGENS DE TESTE'
postar_estilo e4 subtexto "Itau" 'Compra de R$ 7,00 em LOJA SUBTEXTO DE TESTE'
postar_estilo e5 vazio
postar_estilo e6 resumo "Itau" '3 avisos novos'
esperar_entregues 15 240; ok_ou_falha "os 4 avisos de estilos diferentes viraram e-mail ($(entregues) entregue(s) no total)" $?
sleep 20
ok_ou_falha "sem repetição ($(entregues) entregue(s) no total)" $([ "$(entregues)" -eq 15 ] && echo 0 || echo 1)
no_registro 'textos=\[.*Compra de R\$ 45,90 aprovada em LOJA GRANDE DE TESTE'; ok_ou_falha "texto grande: texto inteiro, não o cortado" $?
no_registro 'textos=\[.*Pix recebido / R\$ 10,00 de FULANO DE TESTE'; ok_ou_falha "lista: as duas linhas juntas" $?
no_registro 'textos=\[.*em PADARIA MENSAGENS DE TESTE'; ok_ou_falha "mensagens: a última mensagem (R-1: sem o histórico da conversa)" $?
! no_registro 'Compra de R\$ 33,00 / em PADARIA'; ok_ou_falha "mensagens: a conversa inteira não foi junta" $?
no_registro 'textos=\[.*Compra de R\$ 7,00 em LOJA SUBTEXTO DE TESTE'; ok_ou_falha "só subtexto: o subtexto virou o texto" $?
esperar_funil vistas $((v0 + 6)) 60
depois=$(funil); echo "depois: $depois"
# O Android também cria resumos de grupo sozinho (agrupamento automático) e eles passam pela leitura: por isso "pelo menos".
ok_ou_falha "o funil viu as 6 notificações (e talvez resumos automáticos do Android)" $([ "$(echo "$depois" | campo vistas)" -ge $((v0 + 6)) ] && echo 0 || echo 1)
ok_ou_falha "a vazia ficou contada como sem texto" $([ "$(echo "$depois" | campo sem_texto)" -eq $((s0 + 1)) ] && echo 0 || echo 1)
ok_ou_falha "o resumo de grupo ficou contado" $([ "$(echo "$depois" | campo resumo)" -ge $((r0 + 1)) ] && echo 0 || echo 1)

# ---------- caso 12: app do Itaú com outro nome de pacote ----------
passo "Caso 12 - app parecido (com.itau.teste): avisa, não lê sem o toque, lê depois do toque"
# Recomeça o app do zero: o aviso local só sai enquanto nenhum aviso do Itaú esperado foi visto. O force-stop do app falso
# tira as notificações dele da barra (senão a leitura as releria ao religar e o registro não começaria vazio).
adb shell am force-stop $FALSO
adb shell pm clear $APP >/dev/null
adb shell pm grant $APP android.permission.POST_NOTIFICATIONS || falhou=1
adb shell cmd notification disallow_listener "$APP/$APP.OuvinteItau" >/dev/null 2>&1
sleep 3
adb shell cmd notification allow_listener "$APP/$APP.OuvinteItau" || falhou=1
adb shell am start -W -n "$APP/.TelaAvisos" >/dev/null || falhou=1
for _ in $(seq 1 30); do funil | grep -q "conectado=true" && break; sleep 2; done
funil | grep -q "conectado=true"; ok_ou_falha "a leitura religou depois de recomeçar o app do zero" $?
adb shell am broadcast -n "$APP/.ConfigurarPeloTeste" --es endereco "$ENDERECO" --es chave "$CHAVE_TESTE" >/dev/null
for _ in $(seq 1 15); do
  [ "$(adb logcat -d -s EmuladorTeste:I | grep -c 'configurado=true')" -ge 2 ] && break
  sleep 1
done
adb install -r "$APK_OUTRO" || falhou=1
adb shell pm grant com.itau.teste android.permission.POST_NOTIFICATIONS || falhou=1
antes=$(entregues)
PACOTE_POSTAR=com.itau.teste postar_estilo p1 texto "Compra aprovada" 'Compra de R$ 5,00 no app parecido'
for _ in $(seq 1 20); do funil | grep -q "pendentes_parecidos=\[com.itau.teste\]" && break; sleep 3; done
l=$(funil); echo "depois do 1º aviso do app parecido: $l"
echo "$l" | grep -q "pendentes_parecidos=\[com.itau.teste\]"; ok_ou_falha "o app anotou o pacote parecido" $?
ok_ou_falha "nada dele foi lido (itens=0, vistas=0)" $([ "$(echo "$l" | campo itens)" -eq 0 ] && [ "$(echo "$l" | campo vistas)" -eq 0 ] && echo 0 || echo 1)
for _ in $(seq 1 10); do alerta_pacote_na_barra && break; sleep 2; done
alerta_pacote_na_barra; ok_ou_falha "a notificação local de app parecido apareceu" $?
sleep 20
ok_ou_falha "sem o toque nenhum e-mail saiu ($(entregues) entregue(s), eram $antes)" $([ "$(entregues)" -eq "$antes" ] && echo 0 || echo 1)
adb shell am broadcast -n "$APP/.ConfirmarPacotePeloTeste" --es pacote com.itau.teste >/dev/null
for _ in $(seq 1 15); do adb logcat -d -s EmuladorTeste:I | grep -q "confirmou pacote=com.itau.teste mudou=true" && break; sleep 1; done
adb logcat -d -s EmuladorTeste:I | grep -q "confirmou pacote=com.itau.teste mudou=true"; ok_ou_falha "o toque de confirmar valeu" $?
sleep 3
alerta_pacote_na_barra; ok_ou_falha "depois do toque a notificação local sumiu" $([ $? -ne 0 ] && echo 0 || echo 1)
# R-4: o aviso postado ANTES do toque ainda está na barra; o toque faz o app reler a barra, sem postar nada novo.
esperar_entregues $((antes + 1)) 240; ok_ou_falha "o aviso que já estava na barra virou e-mail logo depois do toque, sem postar outro" $?
no_registro 'Compra de R\$ 5,00 no app parecido'; ok_ou_falha "o e-mail é o aviso que causou o alerta" $?
PACOTE_POSTAR=com.itau.teste postar_estilo p2 texto "Compra aprovada" 'Compra de R$ 6,00 depois do toque'
esperar_entregues $((antes + 2)) 240; ok_ou_falha "depois do toque o aviso novo do app parecido também virou e-mail" $?
no_registro 'origens=\[com.itau.teste\]'; ok_ou_falha "a origem do e-mail é o pacote confirmado" $?
sleep 20
ok_ou_falha "sem repetição ($(entregues) entregue(s) no total)" $([ "$(entregues)" -eq $((antes + 2)) ] && echo 0 || echo 1)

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
