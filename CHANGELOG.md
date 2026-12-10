# Registro de mudanças

Segue o formato Keep a Changelog e versões SemVer.

## [Não publicado]

### Adicionado
- App da fase 1 (0.1.0): lê só os avisos do pacote `com.itau`, ignora resumos de grupo,
  usa o texto expandido, mascara o cartão, calcula o ID e mostra a lista na tela.
  Sem permissão de internet; nada sai do celular. Anota só o nome de outros pacotes com "itau".
- Regras do app em `core/`, com testes.
- Script do Google (0.2.0): recebe lotes de até 50 avisos, confere a chave, evita repetição
  por 60 dias, cria um e-mail por aviso com o marcador "Itaú/Avisos" e avisa após 36 horas sem contato.
  Testes das regras e do contrato rodam no Node, sem a conta real.
- Checagens automáticas no GitHub: número de cartão, segredos, testes e compilação do app.
