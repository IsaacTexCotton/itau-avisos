# Contrato do envio (formato_envio 1)

O app envia por POST, em JSON, para o endereço do script publicado como app da Web
(executa como o Isaac; acesso: qualquer pessoa, protegido pela chave).
O app segue o redirecionamento 302 do Google como GET para ler a resposta.

## Pedido

```json
{
  "formato_envio": 1,
  "chave": "<chave do script>",
  "versao_app": "0.3.5",
  "pendentes_no_celular": 0,
  "avisos": [
    {
      "id": "<64 caracteres hexadecimais>",
      "sequencia": 123,
      "origem": "com.itau",
      "hora_itau": "2026-12-10T14:32:05-03:00",
      "hora_chegada": "2026-12-10T14:32:06-03:00",
      "titulo": "<título do aviso>",
      "texto": "<texto do aviso, com o cartão mascarado>"
    }
  ]
}
```

- `id`: SHA-256 de `v1`, chave da notificação no Android, hora do Itaú em milissegundos
  (se vier vazia ou absurda, antes de 2000 ou mais de um dia depois da chegada: a hora em que o Android
  recebeu a notificação, e por último a hora de chegada), título e texto mascarados, unidos por quebra
  de linha. A mesma hora vai em `hora_itau`.
- `sequencia`: número crescente por aparelho, a partir de 1, gravado junto com o aviso (sem buraco depois de reiniciar).
- O script guarda e compara só os 32 primeiros caracteres do `id`. Com o SHA-256 isso não repete na prática;
  em teste, use IDs que diferem no começo.
- Até 50 avisos por lote. Horas com fuso e datas válidas.
- Um lote vazio (`"avisos": []`) é aceito e só registra o contato, como sinal de vida do celular.
  O app manda esse sinal a cada 12 horas quando não há nada na fila; o script alerta depois de 36 horas sem contato.
- `pendentes_no_celular`: quantos avisos continuam na fila depois deste lote.
- Exemplo exato do que o app manda: `exemplos/pedido-app.json` (testado nos dois lados).
- O script esconde de novo cartão, CPF, agência e conta no título e no texto antes de criar o e-mail.

## Resposta

```json
{ "ok": true, "versao_script": "0.2.0",
  "resultados": [ { "id": "...", "situacao": "criado", "gmail_id": "..." } ] }
```

`situacao` é `criado` ou `ja_existia`. O app só marca um aviso como entregue com essa resposta e um `gmail_id` não vazio, e só para avisos daquele lote.
Um aviso do lote que não aparece em `resultados` continua na fila.

Qualquer resposta que não seja esse JSON (página de login do Google, erro HTTP, sem rede) deixa tudo
na fila e o envio é tentado de novo mais tarde.

## Erros

| erro | quando | o que o app faz |
|---|---|---|
| `chave_invalida` | chave ausente, errada ou não configurada no script | para de enviar e mostra o problema |
| `formato_invalido` | corpo não é JSON ou algum campo está fora do formato | para de enviar e mostra o problema |
| `lote_grande` | mais de 50 avisos | divide o lote ao meio e tenta de novo |
| `ocupado` | outro envio está em andamento há mais de 30 segundos | tenta de novo mais tarde |
| `falha_gmail` | o Gmail recusou a criação; `resultados` traz o que já foi criado | marca os criados e tenta o resto depois |
