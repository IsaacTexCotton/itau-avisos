# Proposta: testes no emulador Android (tarefa 3.6, antes da 3.5)

## Objetivo
Provar no GitHub Actions, sem o Redmi, o que o Robolectric não prova: o serviço de leitura real,
o WorkManager real, modo avião, reinício, acesso retirado e atualização por cima.

## O que dá e o que não dá para emular
- **Android puro (AOSP, Google APIs, x86_64):** dá. Imagem oficial, roda com KVM nos runners `ubuntu-latest`.
- **HyperOS:** não dá. É um sistema fechado da Xiaomi, sem imagem de emulador pública. O que ele faz de
  diferente (encerrar o app, negar início automático) é imitado por comandos do Android:
  `am force-stop`, `am kill`, `cmd appops set <pacote> RUN_IN_BACKGROUND ignore`,
  `am set-standby-bucket <pacote> restricted`, `dumpsys deviceidle force-idle`.
  Isso prova que o app *se recupera* desses golpes, não que a HyperOS os aplica assim.
- **Só no Redmi (continua na 3.5):** início automático da Xiaomi, "travar o app" no Segurança, o
  comportamento real do ícone fixo sob a HyperOS, a notificação real do app do Itaú.

## Onde roda
- Nesta sessão não dá: sem `/dev/kvm` e com `dl.google.com` bloqueado.
- No GitHub Actions dá: runner com KVM, SDK e imagem baixados lá. Um job novo `emulador` no `checagens.yml`
  (action `reactivecircus/android-emulator-runner`, API 34 e API 36, `google_apis`, x86_64), depois do job `app`.
  O APK vem do job `app` (já guardado como artefato). Nada sai do repositório privado.

## Peças a criar
1. `emulador/avisos-falsos/`: mini-app de teste com o pacote `com.itau` (só no teste, nunca no APK do Isaac)
   que publica notificações inventadas (sem número de cartão: montados em tempo de execução).
2. `emulador/roteiro.sh`: roteiro `adb` dos casos abaixo, com `adb shell dumpsys` e a tela de diagnóstico
   lida por um intent de teste só na variante debug (nunca com texto de aviso).
3. Servidor falso do script: `core` já tem um que imita o redirecionamento do Google; um `main` pequeno
   o sobe no runner, e o emulador o alcança em `10.0.2.2`. Exige liberar HTTP simples só no debug.
4. Job `emulador` no workflow, com `--trace`/vídeo da tela guardado como artefato em caso de falha.

## Casos (viram o corpo da tarefa 3.6)
| Caso | Como | Esperado |
|---|---|---|
| Leitura real | `cmd notification allow_listener`, avisos falsos | Fila recebe, mascarado, na ordem |
| Modo avião | `cmd connectivity airplane-mode enable`, aviso, desligar | Entrega única depois da volta |
| Reinício | `adb reboot`, esperar boot | Ícone fixo, vigia e leitura voltam |
| Acesso retirado | `disallow_listener` | Diagnóstico com o problema e alerta pedido |
| Atualização por cima | `adb install -r` | Fila e chave intactas |
| Golpes estilo HyperOS | `force-stop`, appops, standby `restricted`, doze | Vigia religa a leitura; nada se perde |
| Autoteste | botão e vencimento | Resultado ok / falha anotada |

## Riscos
- Falha de leitura de notificação em emulador por tempo (Android recria o serviço devagar): usar esperas
  por condição, nunca `sleep` fixo.
- O pacote falso `com.itau` não prova que o app real do Itaú notifica assim; isso fica para a 1.5.
- Emulador no Actions é mais lento e às vezes instável: o job roda só em `main` e em PR, com 1 repetição.
- Alternativa de celular real em nuvem (Firebase Test Lab, BrowserStack): tem Xiaomi, mas manda o APK para
  fora do repositório, contra a regra "Nada é publicado fora dele". Só com decisão sua e registro.

## Ordem de trabalho
1. Job mínimo: sobe o emulador, instala o APK, abre a tela (prova que o ambiente funciona).
2. Avisos falsos e o caso "leitura real".
3. Os demais casos, um por vez, com o teste primeiro.
4. Atualizar CHANGELOG, README, CLAUDE.md (novo comando) e o plano (tarefa 3.6).
Como não rodo o emulador aqui, cada etapa é um envio ao GitHub e uma leitura dos logs; conte com
algumas rodadas por etapa.
