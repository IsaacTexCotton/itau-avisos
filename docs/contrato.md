# Contrato do envio (formato_envio 1)

O app envia por POST, em JSON, para o endereço do script publicado como app da Web
(executa como o Isaac; acesso: qualquer pessoa, protegido pela chave).
O app segue o redirecionamento 302 do Google como GET para ler a resposta.

## Pedido

```json
{
  "formato_envio": 1,
  "chave": "<chave do script>",
  "versao_app": "0.3.0",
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
  (ou hora de chegada, se a do Itaú vier vazia), título e texto mascarados, unidos por quebra de linha.
- `sequencia`: número crescente por aparelho, a partir de 1.
- Até 50 avisos por lote. Horas com fuso e datas válidas.
- Tamanhos máximos: `origem` 200, `titulo` 2.000 e `texto` 10.000 caracteres.
- `pendentes_no_celular` é um número inteiro de 0 para cima.
- Um lote vazio (`"avisos": []`) é aceito e só registra o contato, como sinal de vida do celular.
- O script esconde de novo cartão, CPF, agência e conta no título e no texto antes de criar o e-mail.

## Resposta

```json
{ "ok": true, "versao_script": "0.2.0",
  "resultados": [ { "id": "...", "situacao": "criado", "gmail_id": "..." } ] }
```

`situacao` é `criado` ou `ja_existia`. O app só marca um aviso como entregue com essa resposta.

## Erros

| erro | quando | o que o app faz |
|---|---|---|
| `chave_invalida` | chave ausente, errada ou não configurada no script | para de enviar e mostra o problema |
| `formato_invalido` | corpo não é JSON ou algum campo está fora do formato | para de enviar e mostra o problema |
| `lote_grande` | mais de 50 avisos | divide o lote |
| `ocupado` | outro envio está em andamento há mais de 30 segundos | tenta de novo mais tarde |
| `falha_gmail` | o Gmail recusou a criação; `resultados` traz o que já foi criado | marca os criados e tenta o resto depois |
