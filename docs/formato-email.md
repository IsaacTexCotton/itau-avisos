# Formato do e-mail (formato 1)

Um e-mail por aviso, em texto simples UTF-8, criado direto na caixa do Isaac
com o marcador "Itaú/Avisos" e como não lido. Não passa por envio externo.

Assunto: `[ITAU-AVISO] #000123 10/12/2026 14:32` (sequência com 6 dígitos e hora do Itaú em Brasília).

Corpo, um campo por linha, sempre nesta ordem:

```
formato: 1
sequencia: 123
id: <64 caracteres hexadecimais>
origem: com.itau
hora_itau: 2026-12-10T14:32:05-03:00
hora_chegada: 2026-12-10T14:32:07-03:00
hora_entrega: 2026-12-10T14:33:10-03:00
titulo: Compra aprovada
texto: Compra de R$ 45,90 aprovada no cartão final ****, em PADARIA CENTRAL.
pendentes_no_celular: 0

json: {"formato":1,"sequencia":123,...}
```

- As horas vão sempre no horário de Brasília (-03:00).
- Quebras de linha dentro do título ou do texto viram " / ". A linha `json:` guarda o texto original.
- O texto do aviso não muda além disso. Cartão, CPF, agência e conta já chegam escondidos do celular,
  e o script esconde de novo, como segunda trava.
- O final do cartão aparece como um apelido fixo, `final #a3f9` (decisão D3): o mesmo cartão dá sempre o mesmo apelido,
  então compra e estorno se casam, mas o final de verdade nunca sai do celular. Sem o segredo no celular, o final
  aparece como `****`. O apelido muda se o app for desinstalado. O formato do e-mail continua 1: só o conteúdo do texto.
- Avisos de segurança (código, token, senha...) não chegam; se um chegar, o título e o texto saem como
  `[aviso de segurança omitido]` (decisão D2).

Outros tipos de e-mail usam o mesmo estilo de campos: um por linha, `tipo:` primeiro, uma linha em
branco e depois a explicação em português. Quem lê ignora um tipo ou um campo que não conhece.
Eles não mudam o e-mail do aviso acima, que continua no formato 1.

## `[ITAU-RESUMO]` (script 0.3.0 em diante)

Um por dia, às 23h, só no marcador "Itaú/Avisos" (não vai para a caixa de entrada).
Assunto: `[ITAU-RESUMO] 10/12/2026`.

```
tipo: resumo
data: 2026-12-10
desde: 2026-12-09T23:04:00-03:00
avisos_entregues: 12
sequencias: #000120 a #000131
pendentes_no_celular: 0
ultimo_contato: 2026-12-10T21:40:00-03:00
acesso_notificacoes: ligado
bateria_liberada: sim
autoteste: passou
hora_autoteste: 2026-12-10T10:00:00-03:00
falhas_seguidas_autoteste: 0
descartados_seguranca: 0
valor_alterado: 0
remascarados: 0
retidos: 0
repetidos_ignorados: 0
versao_app: 0.4.0
versao_sistema: OS1.0.11.0.UNQMIXM
versao_script: 0.4.0

Tudo certo.
```

- `desde` a `avisos_entregues` e `sequencias`: avisos que viraram e-mail desde o resumo anterior
  (os repetidos não contam). Sem nenhum: `0` e `nenhuma`.
- Os campos do celular vêm do último envio (`ultimo_contato`). App 0.3.6 ou anterior, ou nenhum contato:
  `sem_informacao` (e `ultimo_contato: nenhum`).
- `acesso_notificacoes`: `ligado` ou `desligado`; `bateria_liberada`: `sim` ou `nao`; `autoteste` como no
  contrato do envio; `hora_autoteste: nenhuma` se ainda não rodou.
- Contadores do celular (script 0.4.0 e app 0.4.0 em diante; `sem_informacao` para app mais antigo):
  `descartados_seguranca`, `valor_alterado`, `remascarados` e `repetidos_ignorados` mostram o que aconteceu
  desde o resumo anterior (o script guarda os números vistos no resumo anterior e subtrai; se o número do celular
  caiu, o app foi reinstalado e vale o de agora). `retidos` é quantos avisos estão retidos agora no celular.
  Significado de cada um: docs/contrato.md.
- A última linha é `Tudo certo.` ou `Para olhar:` com os problemas separados por `;`: acesso desligado,
  bateria desligada, autoteste falhando, avisos esperando no celular, celular sem falar com o script
  nas últimas 24 horas; e qualquer contador do celular acima de zero (aviso de segurança barrado, valor mexido pela
  máscara, aviso mascarado de novo, aviso retido, repetido ignorado).

## `[ITAU-ALERTA]`

Vai para a caixa de entrada e para o marcador, como não lido. Assunto:
`[ITAU-ALERTA] 10/12/2026 14:33 <o problema em poucas palavras>`.
Cada tipo sai no máximo uma vez a cada 24 horas.

| tipo | quando | campos além de `tipo` |
|---|---|---|
| `silencio` | o celular fica 36 horas sem falar com o script | `ultimo_contato`, `horas_sem_contato` |
| `acesso_desligado` | o envio mostra o acesso a notificações desligado (e o anterior não) | `hora`, `versao_app`, `versao_sistema` |
| `bateria_restrita` | o envio mostra a liberação de bateria desligada (e o anterior não) | `hora`, `versao_app`, `versao_sistema` |
| `autoteste_falhou` | chega um autoteste com falha nova | `hora`, `versao_app`, `versao_sistema`, `hora_autoteste`, `falhas_seguidas` |
| `sem_avisos` | nenhum aviso virou e-mail há mais de 72 horas, com o celular falando com o script (a contagem começa no primeiro contato, se nunca houve aviso) | `hora`, `versao_app`, `versao_sistema`, `ultimo_aviso`, `horas_sem_avisos` |
| `aviso_atrasado` | um aviso vira e-mail mais de 24 horas depois de chegar ao celular, ou um espera no celular há mais de 24 horas | `hora`, `versao_app`, `versao_sistema`, `entregues_com_atraso`, `mais_antigo`, `esperando_desde` |

Depois dos campos, uma linha em branco, uma frase com o problema e uma linha `O que fazer:` com o passo
no celular (o nome do botão do app que resolve). Exemplo:

```
tipo: acesso_desligado
hora: 2026-12-10T14:33:00-03:00
versao_app: 0.3.7
versao_sistema: OS1.0.11.0.UNQMIXM

Sem esse acesso, o app não lê os avisos do Itaú.
O que fazer: no celular, abra o app, toque em "Conferir os ajustes do celular" e no botão "Abrir acesso às notificações", e ligue o app de novo.
```

Previsto no plano, ainda não feito: `[ITAU-CONFERENCIA]` (conferência do celular).
