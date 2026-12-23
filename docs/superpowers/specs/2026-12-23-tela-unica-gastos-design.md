# Tela única de Gastos (app 0.11.0)

Pedido do Isaac (23/12/2026): "Unifique em uma tela o gastos e o de organização. Precisa estar organizado e seguindo as boas maneiras."
Junta `TelaGastos` (números) e `TelaCards` (cards para arrastar). O script não muda.

## A tela, nesta ordem

1. **Quanto gastei até hoje**, a comparação em palavras, a hora da atualização e o botão Atualizar. Problemas (sem internet, chave recusada, dado
   velho, Salário sem classificar) aparecem aqui em cima, não no fim da tela.
2. **Para organizar**: os cards e, logo abaixo, as categorias. Só existe enquanto há gasto sem categoria. Quando o último entra, encolhe
   para "Tudo organizado", com o Desfazer.
3. A linha do mês, Recebi, Ainda vence, Sobra até agora.
4. **Onde foi**: tocar numa categoria abre os gastos dela; tocar num gasto troca a categoria, com as mesmas opções da Lista de gastos.
5. Em que dias. 6. Meses. 7. Lista de gastos e Colocar o extrato.

O número vem antes dos cards porque é a pergunta da tela; os cards vêm antes dos gráficos porque são a única coisa que espera por ele, e porque
o que está sem categoria deixa os gráficos incompletos. Abas ("Resumo | Organizar") foram descartadas: seriam duas telas com outro nome.

## O que mudou no jeito de usar

- **Arrastar começa segurando o card** (o tempo de toque longo do Android, com uma vibração curta). A tela agora rola, e o dedo que passa por
  cima de um card precisa rolar a tela, não levantar o card. Perto da borda a tela rola sozinha, só até o bloco aparecer inteiro.
- **Tocar no card e depois na categoria** continua igual. Se as categorias estiverem fora da vista, a tela desce até elas.
- **Uma fonte só para os totais**: o script. Antes cada botão de categoria mostrava a soma do celular, que não é a mesma da barra (não tem o que
  veio antes da instalação e conta parcela de outro jeito). Lado a lado, os dois números pareceriam erro. A soma do celular foi para a janela da
  categoria, dizendo o que ela é.
- Uma escolha leva até 5 minutos para entrar nas barras. Cada escolha vai na hora, e a tela diz isso por 10 minutos. Se o envio está
  parado (sem internet, chave recusada), diz que a escolha está guardada.

## Regras

- Enquanto um card está no ar, nada redesenha por cima dele: os números que chegam esperam ele pousar.
- Com um card marcado, um aviso que chega ou some no começo da tela não tira as categorias do lugar.
- Durante a visita, o bloco não muda de altura a cada escolha (as categorias não fogem do dedo); quando acaba, encolhe de uma vez.
- Com leitor de tela, só o toque vale. O card tem os nomes "botão" e "selecionado"; cada título é um cabeçalho.
- Um card pode ser dinheiro que entrou: título, espera e lembrete dizem "para organizar" e "sem categoria", sem dizer "gasto".
- Girar o celular não refaz a tela (como na do extrato): Desfazer, rolagem e janela aberta continuam.
- Uma escolha não refaz os gráficos: só a frase da espera muda.
- Notificação, lembrete da noite e "Organizar gastos" do extrato abrem esta tela já no bloco; "Outra" marca o card daquele gasto. Uma notificação
  da versão anterior, que aponta para `TelaCards`, continua abrindo (apelido no manifesto).
- "Meses": os valores de cada mês estão escritos, e a barra do mês atual tem a mesma cor das outras (a clara tinha pouco contraste).
- O que foi para "É meu", "Ignorar" ou Salário se vê tocando no botão sem card na mão, ou na Lista de gastos.

## Peças

| Onde | O quê |
|---|---|
| `TelaGastos` | a tela: busca, números, gráficos, janela da categoria |
| `BlocoOrganizar` | os cards e as categorias, com arrastar, tocar e Desfazer (era `TelaCards`) |
| `CorrecaoDeGasto` | as janelas de trocar a categoria, usadas aqui e na `TelaLista` |
| `Pecas` | texto, botão e moldura dos blocos desta tela |

## Fica para depois

Somar na hora, no próprio celular, a escolha que acabou de ser feita. Limite por categoria.
