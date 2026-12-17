# Proposta: testes no emulador Android (tarefa 3.6, antes da 3.5)

Revisada contra o código em 14/12/2026. Só proposta: nada disto foi construído.

> **Quando roda (17/12/2026):** no pull request, o job `emulador` (e o `app`, de que ele depende) só roda se algo que os
> afeta mudou (`ferramentas/mudancas.js`); na main roda sempre. Antes rodava também a cada envio de branch, ou seja, duas
> vezes por PR. Uma rodada completa leva cerca de 16 minutos (app 4, emulador 12). Em 17/12 o emulador falhou uma vez com
> "Timeout waiting for emulator to boot" (o emulador não ligou), e a outra rodada, do mesmo commit, passou: é falha de
> infraestrutura, não do app.

## Objetivo
Provar no GitHub Actions, sem o Redmi, o que o Robolectric não prova: o serviço de leitura real,
o WorkManager real, modo avião, reinício, acesso retirado e atualização por cima.

## O que dá e o que não dá para emular
- **Android puro (AOSP, imagem `google_apis`, x86_64):** dá. Roda com KVM nos runners `ubuntu-latest`.
- **HyperOS:** não dá. É um sistema fechado da Xiaomi, sem imagem pública. O que ele faz de diferente
  (encerrar o app, negar início automático) é imitado por comandos do Android: `am force-stop`, `am kill`,
  `cmd appops set <pacote> RUN_IN_BACKGROUND ignore`, `am set-standby-bucket <pacote> restricted`,
  `dumpsys deviceidle force-idle`. Isso prova que o app *se recupera* desses golpes, não que a HyperOS os
  aplica assim.
- **Só no Redmi (continua na 3.5):** início automático da Xiaomi, "travar o app" no Segurança, o
  comportamento real do ícone fixo sob a HyperOS e a notificação real do app do Itaú.

## Onde roda
- Nesta sessão não dá: sem `/dev/kvm` e com `dl.google.com` bloqueado.
- No GitHub Actions: job novo `emulador` no `checagens.yml`, depois do job `app`, usando o APK debug que ele
  já gera (`reactivecircus/android-emulator-runner`). Nada sai do repositório privado.
- Começar só com API 34; API 36 depois que o primeiro funcionar.

## Peças a criar
1. **Servidor falso do script**, módulo novo `emulador/servidor-falso` com `mockwebserver3` (o de hoje só
   existe em `core/src/test`). Reproduz o 302 do Google e o contrato de resposta, com chave inventada.
2. **Rota até ele sem mexer nas regras.** `EnderecoScript` (só `https://script.google.com/.../exec`),
   `usesCleartextTraffic="false"` e "nunca trocar https por http" ficam como estão. No emulador (imagem
   `google_apis` aceita `adb root`), `script.google.com` aponta para `10.0.2.2` no arquivo hosts, e o servidor
   fala HTTPS com um certificado de teste. Esse certificado só é aceito por um `network_security_config`
   na variante debug (`app/src/debug/`), nunca no release.
3. **Avisos falsos**, módulo `emulador/avisos-falsos` fora do `:app`: app de teste com o pacote `com.itau`
   que publica notificações inventadas (sem número de cartão; montados em tempo de execução).
   No Android 13+ precisa de `POST_NOTIFICATIONS` (`pm grant`), assim como o app.
4. **Testes instrumentados** em `app/src/androidTest` (UI Automator), rodados por `connectedDebugAndroidTest`
   dentro da action. Endereço e chave ficam cifrados pelo Android Keystore e só entram pela tela, então o
   teste os digita. Lê a tela de diagnóstico (`am start -n`, que o shell pode abrir mesmo não exportada, e
   `uiautomator dump`) e a fila (`run-as app.itauavisos`, no APK debug). Nenhum intent de teste novo no app.
   O que só o shell entrega (modo avião, `allow_listener`, `force-stop`, reinício) o teste pede por
   `UiAutomation.executeShellCommand`, ou o workflow roda entre duas execuções.
5. **Falha:** `logcat` e gravação de tela (`adb shell screenrecord`) guardados como artefato.

## Casos (viram o corpo da tarefa 3.6)
| Caso | Como | Esperado |
|---|---|---|
| Leitura real | `cmd notification allow_listener`, avisos falsos | Fila recebe, mascarado, na ordem |
| Modo avião | `cmd connectivity airplane-mode enable`, aviso, desligar | Entrega única depois da volta |
| Reinício | `adb reboot`, esperar por condição | Ícone fixo, vigia e leitura voltam |
| Acesso retirado e devolvido | `disallow_listener`, depois `allow_listener` | Diagnóstico com o problema, depois sem |
| Atualização por cima | `adb install -r` | Fila e chave intactas |
| Golpes estilo HyperOS | `force-stop`, appops, standby `restricted`, doze | Vigia religa a leitura; nada se perde |
| Vigia e autoteste | `cmd jobscheduler run -f`, sem esperar o relógio | Resultado anotado no diagnóstico |

Fora do emulador, só nos testes de unidade: sinal de vida de 12 horas e resumo das 23h (mudar a hora do
emulador exige root e não vale o custo).

## Riscos e o que ainda não foi confirmado
- Não consegui ler a documentação da action nem conferir, daqui, os nomes das entradas, a imagem
  `google_apis` x86_64 do API 36 e o `cmd connectivity airplane-mode` no API 34. Confirmar na primeira rodada.
- Emulador cria o serviço de leitura devagar: esperas por condição, nunca `sleep` fixo.
- O pacote falso `com.itau` não prova que o app real do Itaú notifica assim; isso fica para a 1.5.
- Emulador no Actions é mais lento e às vezes instável: uma repetição automática em caso de falha.
- Celular real em nuvem (Firebase Test Lab, BrowserStack) tem Xiaomi, mas manda o APK para fora do
  repositório, contra a regra "Nada é publicado fora dele". Só com decisão do Isaac e registro.

## Ordem de trabalho
1. Job mínimo: sobe o emulador (API 34), instala o APK, abre a tela, guarda o `logcat`.
   **Feita em 14/12/2026, na primeira rodada** (`ferramentas/emulador-minimo.sh` e o job `emulador`):
   KVM liberado, emulador subiu, `adb install` deu Success, o app abriu e ficou rodando, sem
   `FATAL EXCEPTION`. A tela em primeiro plano era o pedido de permissão de notificações do Android 14,
   então os testes seguintes dão `pm grant` antes. Confirmado: a action `android-emulator-runner@v2`
   com `google_apis` x86_64 no API 34 funciona. Ainda não confirmados: API 36 e `airplane-mode`.
   Obs.: daqui não consigo baixar os artefatos (host de blobs do GitHub bloqueado), só ler o log do job;
   por isso o script deve imprimir no log o que importa.
2. Servidor falso, rota, avisos falsos e o caso "leitura real". **Planejamento da etapa 2 (14/12/2026):**
   - **Variante `emulador` do app** (`app/src/emulador/`, nunca no APK do Isaac): confia num certificado de
     teste só para `script.google.com` e tem um receptor que grava endereço e chave por `adb` (a tela só
     entra por digitação e a chave fica no Keystore). O APK `debug` que o Isaac instala não muda.
   - **Rota por proxy, não por hosts:** `settings put global http_proxy 10.0.2.2:8888`. Um proxy em Node leva
     `script.google.com` ao servidor falso e repassa o resto de verdade (o Android valida a rede por ele).
     Dispensa `adb root` e `remount`.
   - **Servidor falso em Node** (`emulador/servidor-falso.js`) que roda o próprio `Codigo.js` e `Regras.js` do
     script, com o Gmail imitado de `script/test/ambiente.js`: valida, mascara e monta o e-mail como o
     script real, e responde POST 302 e GET como o Google. Certificado e chave de teste gerados na hora, nunca
     no repositório; a chave do script também é sorteada na hora.
   - **Avisos falsos** (`emulador/avisos-falsos`, pacote `com.itau`): uma tela invisível que publica a
     notificação recebida por `am start --es`.
   - **Caso "leitura real"** (`ferramentas/emulador-leitura.sh`): instala os dois apps, dá `pm grant`,
     `allow_listener`, configura o app, publica um aviso e espera o servidor registrar `criado` uma vez.
     Em falha, imprime no log do job o que importa (daqui só leio o log, não os artefatos).
   - **Feita em 14/12/2026** (commits `565fda1` e `b3d1dad`, 2 rodadas): o aviso inventado foi lido pelo
     serviço de leitura real, enviado pelo WorkManager (proxy e certificado de teste) e virou um único
     e-mail `[ITAU-AVISO] #000001`, sem repetição depois de 20 s. De graça, o sinal de vida gerou o
     `[ITAU-ALERTA] ... perdeu a liberação de bateria`, então o alerta também funciona de ponta a ponta.
     Primeira rodada falhou só porque a minha checagem contava o e-mail de alerta como aviso.
   - Sem emulador aqui: cada passo é uma rodada no GitHub; vale a regra de recomeçar do zero se a mesma
     correção falhar duas vezes.
3. Os demais casos, um por vez, com o teste primeiro.
   **Feitos em 14/12/2026, na primeira rodada (commit `cf31834`):** modo avião (nada sai sem internet; ao
   voltar, um único e-mail), acesso a notificações retirado (e-mail `[ITAU-ALERTA] ... perdeu o acesso a
   notificações`) e devolvido (volta a ler), e atualização por cima com `adb install -r` (configuração e
   leitura continuam). Sequência dos avisos #000001 a #000004, sem buraco e sem repetição.
   **Também feitos (commit `0b9a855`, tudo verde):** aviso preso no modo avião durante a atualização por cima
   (chega uma vez só depois) e reinício do emulador (aviso da fila sobrevive, o ícone fixo volta sozinho e a
   leitura volta: aviso seguinte vira e-mail). 7 avisos, sequência #000001 a #000007, sem repetição.
   O modo avião espera a rede mudar de verdade (`Active default network: none`); uma rodada falhou porque a
   espera era um tempo fixo.
   **Etapa 5 (commit `06dcaec`, tudo verde, 11 avisos #000001 a #000011, sem repetição):**
   - **Autoteste:** sem acesso, o envio seguinte leva `sem_acesso`; com a leitura ligada, leva `passou`
     (a leitura viu a notificação de teste). Prova de verdade.
   - **`force-stop` e segundo plano restrito (appops `RUN_IN_BACKGROUND ignore`, standby `restricted`, doze
     forçado):** o app passou, mas **o golpe não impediu nada no Android puro**: o aviso foi entregue
     mesmo com o app parado (10 entregues) e mesmo sob doze (11 entregues), antes de as restrições
     saírem. Ou seja, estes dois casos só provam que o app não quebra nem repete com esses golpes; **não
     provam que ele se recupera de um encerramento que de fato derrube a leitura**, que é o que a
     Xiaomi faz. Isso continua só no Redmi (3.5).
   - Para derrubar a leitura de verdade no emulador seria preciso matar o processo sem religar o
     serviço (por exemplo `am kill` com o serviço de leitura desligado pelo sistema); fica como ideia, não
     como pendência.
4. Registrar no plano (quadro: tarefa 3.6; decisões: "emulador AOSP no lugar de HyperOS", com data),
   no `CLAUDE.md` (comando novo, que só roda no GitHub), no README e no CHANGELOG.
Cada etapa é um envio ao GitHub e uma leitura dos logs; conte com algumas rodadas por etapa.

## Plano de evolução do emulador no GitHub (17/12/2026)

Raiz: o emulador rodava por hábito, e não por risco; ele não sabia o que mudou no PR. Princípio: roda quando a mudança pode
afetar o app, e sempre na main (última barreira antes de uma Release, de que o `Publicar` depende).

| Fase | O que | Estado |
|---|---|---|
| E1 | `Checagens` só no PR e na main (antes um PR rodava duas vezes) | feita (PR #9) |
| E2 | No PR, `app` e `emulador` só rodam se algo que os afeta mudou (`ferramentas/mudancas.js`, na dúvida roda; na main sempre) | feita (PR #9) |
| E3 | Nova tentativa se o emulador não ligar (feita: só repete se nem chegou a gravar `logcat.txt`; falha de teste nunca é repetida) | feita; rodadas mais rápidas (app e emulador em paralelo, cache) só se doer |
| E5 | No PR, o emulador também é pulado quando só mudam testes (`app/src/test`, `core/src/test`) ou `exemplos/` (`ferramentas/mudancas.js emulador`); o app roda mesmo assim | feita (economia de minutos do Actions, dezembro de 2026) |
| E4 | Casos novos: 11 (notificação em cada estilo: texto, BigText, InboxStyle, MessagingStyle, só subtexto, vazio, só resumo de grupo) e 12 (app falso com outro pacote, para o aviso do pacote parecido) | feita junto da F1b (app 0.4.5): casos 11 e 12 em `ferramentas/emulador-leitura.sh`; o caso 12 recomeça o app do zero (`pm clear`) porque o aviso local só sai enquanto nenhum aviso do Itaú esperado foi visto |

Prova do filtro: um PR só de documento deve pular `app` e `emulador` (o log do job "O que mudou" diz o motivo); um PR que toca
`app/`, `core/`, `emulador/`, `exemplos/`, `ferramentas/` (exceto as de checagem) ou os workflows deve rodar os dois.
