# Categorias escolhidas no app (app 0.9.0, script 0.10.0)

> Desde o app 0.11.0 os cards ficam na tela Gastos e arrastar começa segurando: `2026-12-23-tela-unica-gastos-design.md`.

Pedido do Isaac (22/12/2026): ele não usa a planilha e quer tudo no aplicativo. Um sistema não acerta sozinho a categoria de todo
gasto; então o app lembra o que já sabe e pergunta só o resto.

## O que ele aprovou

- **Cards** com valor e resumo do aviso, para **arrastar até a categoria ou tocar no card e depois nela**, na mesma tela, com uma mão.
- **Memória por lugar**: compra no cartão num lugar conhecido entra sozinha, marcada "posta pelo app". Lugar novo pergunta.
- **Pix para pessoa sempre pergunta.** Só deixa de perguntar se ele disser "este e os próximos" para aquela pessoa.
- **Correção** na lista: só este, este e os próximos, ou perguntar sempre neste lugar.
- **Pergunta na hora, sem som**, e **um lembrete à noite** só do que sobrou.
- Nove categorias de saída: as 8 da planilha e Compras. A lista pode mudar depois.
- **60 dias** de gastos no celular. A planilha é só cópia. A chave do script passa a **gravar** a categoria (decisão D15).

## Como ficou o que não cabia nos nove botões

- **É meu** e **Ignorar** são uma fileira menor embaixo das nove, com a explicação no próprio botão.
- **Salário, Outras entradas e Reembolso** só aparecem quando o card na mão é dinheiro que entrou: as opções de baixo trocam sozinhas,
  sem mudar de altura.
- **Reembolso** pede um segundo toque: de qual categoria ele desconta.
- Num aviso em que o texto não diz se entrou ou saiu, aparece o botão "Entrou dinheiro".

## Regras (testadas em `core`, `LivroCategoriasTest`)

- O lugar é comparado pelo nome inteiro, sem acento nem maiúscula. Nome parecido é outro lugar: perguntar uma vez a mais é melhor do que
  juntar dois lugares diferentes. Cartão, Pix enviado e Pix recebido são memórias separadas.
- O que ele escolheu com a mão o app nunca troca. "Este e os próximos" arruma só os que o app tinha posto.
- Salário e Reembolso nunca são lembrados (a mesma empresa paga vale e 13º, que não abrem mês).
- Estorno acompanha a compra e não vira card; a categoria dele também é mandada ao script.
- Desfazer nunca apaga uma correção feita depois em outra tela.
- Com leitor de tela, ou letra tão grande que a tela precise rolar, só o toque vale: arrastar atrapalharia a rolagem.
- Uma escolha que ainda não chegou ao script nunca é apagada do celular.
- O caderno começa no dia da instalação, ou no primeiro gasto que a planilha já tem.

## Peças

| Onde | O quê |
|---|---|
| `core`: `LeituraAviso`, `LivroCategorias`, `ArquivoLivro`, `EntregadorEscolhas` | ler o aviso, a memória e as regras, o arquivo, o envio |
| `app`: `Livro`, `Perguntas`, `TelaCards`, `TelaLista` | o arquivo do app, a barra, os cards, a lista |
| `script`: `validarEscolhas`, `receberEscolhas`, passo 2a da passada | receber, guardar na fila e aplicar em até 5 minutos |

O caderno fica em `filesDir/categorias.txt`, separado do arquivo dos avisos: um problema nele nunca atrapalha a leitura nem o envio.

## Fica para depois

Criar, renomear e apagar categoria no app; dividir um gasto em dois; limite por categoria.
