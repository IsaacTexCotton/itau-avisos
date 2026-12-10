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

- As horas vão sempre no horário de Brasília, com o deslocamento (hoje -03:00). Se o horário de
  verão voltar, o deslocamento muda sozinho, porque vem da tabela de fusos.
- Assunto com acento vai codificado em pedaços (RFC 2047); o Gmail mostra normal.
- Quebras de linha dentro do título ou do texto viram " / ". A linha `json:` guarda o texto original.
- O texto do aviso não muda além disso. Cartão, CPF, agência e conta já chegam escondidos do celular,
  e o script esconde de novo, como segunda trava.

Outros tipos de e-mail usam o mesmo estilo de campos:
`[ITAU-RESUMO]` (resumo diário), `[ITAU-CONFERENCIA]` (conferência do celular) e
`[ITAU-ALERTA]` (por exemplo, `tipo: silencio` quando o celular fica 36 horas sem contato).
