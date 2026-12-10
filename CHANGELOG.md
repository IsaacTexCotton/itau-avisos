# Registro de mudanças

Segue o formato Keep a Changelog e versões SemVer.

## [Não publicado]

### Corrigido (revisão de 10/12/2026)
- Script: os IDs entregues agora são gravados logo depois de cada e-mail criado; antes, um erro no meio
  do lote podia gerar e-mail repetido no reenvio.
- Script: os IDs ocupam menos espaço e cada grupo nunca passa de 9 KB; antes, com muitos avisos em
  60 dias, as Propriedades do script podiam estourar e travar todos os envios.
- Script: um grupo de IDs estragado é ignorado em vez de travar os envios.
- Script: datas impossíveis, números inválidos e textos enormes são recusados.
- Script: a hora de Brasília vem da tabela de fusos, em vez de -03:00 fixo.
- Script: assunto com acento vai em pedaços dentro do limite do padrão de e-mail.
- Script: se o marcador "Itaú/Avisos" for apagado, ele é recriado em vez de falhar por 6 horas.
- App: a leitura roda fora da linha principal, e um erro num aviso não derruba o serviço
  (a tela mostra só a contagem de erros).
- App: quando o sistema desliga a leitura, o app pede para religar.
- App: o arquivo só é regravado quando algo muda.

### Segurança
- A máscara agora esconde também CPF e números de agência e conta, no app e de novo no script.
  Exemplos comuns aos dois lados em `exemplos/mascara.tsv`.

### Adicionado
- App da fase 1 (0.1.0): lê só os avisos do pacote `com.itau`, ignora resumos de grupo,
  usa o texto expandido, mascara o cartão, calcula o ID e mostra a lista na tela.
  Sem permissão de internet; nada sai do celular. Anota só o nome de outros pacotes com "itau".
- Regras do app em `core/`, com testes.
- Script do Google (0.2.0): recebe lotes de até 50 avisos, confere a chave, evita repetição
  por 60 dias, cria um e-mail por aviso com o marcador "Itaú/Avisos" e avisa após 36 horas sem contato.
  Testes das regras e do contrato rodam no Node, sem a conta real.
- Checagens automáticas no GitHub: número de cartão, segredos, testes e compilação do app.
