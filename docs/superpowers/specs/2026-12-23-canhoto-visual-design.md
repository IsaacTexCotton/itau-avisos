# Canhoto: o visual do app e a primeira tela (app 0.12.0)

Pedidos do Isaac (23/12/2026): montar juntos uma identidade visual (sério e discreto, laranja, compacto, nome novo); entre três estilos,
"2 com canhoto"; e "eu quero que essa seja a tela quando eu entrar no app e as verificações e demais sejam outra tela".

## Primeira tela

- O app abre em `TelaGastos`. A tela antiga virou `TelaVerificacoes`: leitura, proteção, envio e avisos lidos.
- A entrada do Android continua com o nome `.TelaAvisos`, agora um apelido (`activity-alias`) que aponta para `TelaGastos`. Se o nome mudasse, a
  atualização tiraria o ícone da tela inicial, e o widget e a notificação fixa já criados não abririam.
- O widget e a notificação fixa fazem o mesmo pedido do ícone: com o app aberto, voltam para onde ele estava. O card marcado continua marcado, e se o
  app nasceu de uma notificação a segunda Gastos que o Android criaria se fecha sozinha (`TelaGastos.onCreate`).
- `Partida` junta o que a tela aberta põe em dia (sinal de vida, vigia, ícone fixo, avisos novos, widget) e o pedido da permissão de notificações,
  feito uma vez ao abrir o app.
- `AlertaGastos` (em `core`) decide o alerta de Gastos com as frases do widget: leitura parada, permissão faltando, envio parado, script calado há
  24 horas. O que nunca rodou não conta, para a primeira abertura não começar com alarme falso. Um toque leva a Verificações.

## Cores (`Cores.kt`)

| Nome | Valor | Uso |
|---|---|---|
| Tangerina | #FF9B42 | Topo das telas e do widget, fundo do ícone. Só leva texto em Tinta |
| Tangerina escura | #D9600A | Linha do mês, barras, ponto de hoje. Nunca em texto |
| Pêssego | #FFE3C9 | Card marcado e categoria embaixo do card na mão |
| Tinta | #241307 | Texto, desenho do ícone, borda do card marcado, botão da ação principal |
| Tinta clara | #5E5047 | Texto de apoio |
| Areia | #F3EEEA | Botão comum, dia sem gasto |
| Linha | #E6DDD6 | Borda de card, linha entre partes |
| Cinza | #85807B | Mês passado e sem categoria, só em gráfico |
| Vinho | #8C1D5A | Gastou mais, leitura parada, aviso que pede ação |
| Verde-azulado | #0B6E69 | Gastou menos |

Contraste mínimo: 4,5 para 1 em texto e 3 para 1 em gráfico. A cor nunca é o único sinal: há sempre palavra ou desenho junto. Vinho e
verde-azulado não ficam direto sobre a tangerina: no topo vão numa caixa branca. Cada categoria tem um desenho (Lucide) e um fundo claro
(`VisualDaCategoria`), com o nome em Tinta.

## Letra e medidas

Figtree (400 e 700), algarismos da mesma largura (`tnum`), pelo tema `TemaCanhoto`. Total 38; título de parte 17 em negrito; texto e valor 15; apoio 13, o
menor, a não ser quando o texto encolhe para caber. O widget usa a letra do sistema, porque quem o desenha é o lançador do celular. Toque de 48 dp, margem 16, espaço 8,
canto 12 (18 no widget), topo reto. Uma ação principal por tela, no máximo.

## Leitor de tela e teclado

Texto só é copiável onde serve (relatório e avisos lidos), porque copiável também se anuncia como tocável. Conjuntos (dia do calendário, Recebi/Ainda
vence/Sobra) são lidos de uma vez. Todo controle tem contorno de foco (`Pecas.comFoco`) e onda de toque, clara sobre fundo escuro. Campos têm o nome
em cima, sempre à vista. Refazer uma tela devolve o foco à mesma linha (`TelaDeTextos.refazer`).

## Textos na tela Gastos

- O alerta diz a consequência para o Isaac e "Toque para resolver.", com seta (`AlertaGastos.consequencia`). A causa técnica fica em Verificações.
- O nome do lugar vem primeiro (`Gasto.nome`), e o tipo depois, só quando o nome não diz (`Gasto.tipo`). `NomeDoLugar.bonito` troca as maiúsculas
  só na tela: o caderno, o envio e a comparação de lugares usam o nome do banco. Sigla com vogal sai como palavra ("ABC" vira "Abc").
- O Desfazer fica na linha da frase que conta o que mudou; com letra grande, embaixo dela.

## Peças

- `porPagina`: a faixa com voltar e o nome da tela. Gastos tem a própria, com a marca, Atualizar (com o nome escrito) e Verificações.
- `FundoComFaixa`: do Android 15 em diante a tela passa por baixo da barra de status; o app pinta essa parte.
- `BarraDeQuadrados`: cada quadradinho vale 1, 2 ou 5 vezes uma potência de dez reais, o menor valor que deixa a maior barra com até 20.

## Nome

"Canhoto", nunca junto com "Itaú", que só aparece explicando ("Lendo os avisos do Itaú"). Sem marca nem cores do banco juntas (laranja com azul). O
pacote `app.itauavisos` não muda, para instalar por cima. O script e a planilha continuam "Avisos Itaú".

Licenças da letra (OFL 1.1) e dos desenhos (ISC) vão no APK, em `assets/licencas`.
