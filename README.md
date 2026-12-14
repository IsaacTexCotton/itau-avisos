# Avisos Itaú

Lê os avisos do app do Itaú no Android e entrega cada um como e-mail na própria conta Google,
por um script do Google Apps Script, com cartão, CPF e conta mascarados. Repositório privado.

- Regras e testes: veja `CLAUDE.md`.
- Contrato do envio: `docs/contrato.md`.
- Formato do e-mail: `docs/formato-email.md`.
- Roteiro de instalação e testes no Redmi: `docs/roteiro-redmi.md`.
- Testes no emulador (GitHub): `docs/proposta-emulador.md`.

O APK de teste de cada envio fica em Actions → Checagens → app-debug, por 14 dias.
Instalação só pelo PC, com ADB (`adb install app-debug.apk`).
Quando o contrato do envio muda (docs/contrato.md), publique o script novo antes de instalar o app novo.
Depois de instalar, abra o app e toque em "Ver o diagnóstico": a tela diz se está tudo certo e tem o relatório para copiar.
