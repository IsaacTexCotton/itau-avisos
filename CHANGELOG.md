# Registro de mudanças

Segue o formato Keep a Changelog e versões SemVer.

## [Não publicado]

### Corrigido (revisão de 10/12/2026, cada achado provado contra o código original)
- Script: com cerca de 1.080 avisos em 60 dias (uns 18 por dia), um grupo de IDs passava do limite
  de 9 KB das Propriedades do script; daí em diante todo envio falhava depois de criar o e-mail,
  e cada reenvio repetia o e-mail. Agora cada ID ocupa menos espaço e cada grupo fica abaixo do limite.
- Script: data impossível (como mês 13) passava e o assunto saía com "NaN". Agora é recusada.
- Script: se o marcador "Itaú/Avisos" fosse apagado, todos os envios falhavam por até 6 horas.
  Agora o marcador é buscado ou criado de novo.

### Segurança
- A máscara agora esconde também CPF e números de agência e conta, no app e de novo no script
  (o script antes não mascarava nada). Exemplos comuns aos dois lados em `exemplos/mascara.tsv`.
  Ainda falta ver, com avisos reais, se o Itaú manda esses dados.

### Adicionado
- App da fase 1 (0.1.0): lê só os avisos do pacote `com.itau`, ignora resumos de grupo,
  usa o texto expandido, mascara o cartão, calcula o ID e mostra a lista na tela.
  Sem permissão de internet; nada sai do celular. Anota só o nome de outros pacotes com "itau".
- Regras do app em `core/`, com testes.
- Script do Google (0.2.0): recebe lotes de até 50 avisos, confere a chave, evita repetição
  por 60 dias, cria um e-mail por aviso com o marcador "Itaú/Avisos" e avisa após 36 horas sem contato.
  Testes das regras e do contrato rodam no Node, sem a conta real.
- Checagens automáticas no GitHub: número de cartão, segredos, testes e compilação do app.
