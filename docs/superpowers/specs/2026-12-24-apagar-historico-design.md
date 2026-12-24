# Apagar o histórico e relatório da leitura (app 0.13.0; o script não muda)

Pedidos do Isaac (23/12/2026): "O principal seria ter uma opção para apagar todo o meu histórico" e um relatório dos erros de importação para
ele mandar. O plano passou por dois revisores independentes antes de ser programado. Tudo aqui e nos testes é inventado.

## Apagar

Lista de gastos > **Apagar histórico**: "Só o que veio do extrato" ou "Tudo". Uma confirmação, com a quantidade no título e no botão.

- **Uma gravação só.** O que sai vai para uma parte do próprio `categorias.txt` (`apagamento` e as linhas `ap-`): é a cópia do Desfazer. Se o
  Android matar o app no meio, ou saiu tudo, ou nada.
- **Totais.** Para cada gasto que o script pode ter, fica guardada uma `ordem`: Ignorar, só com o código. Ela espera a internet e não vence com o
  prazo do Desfazer. O "É meu" que o próprio app pôs nunca foi ao script e não gera ordem.
- **Não voltam sozinhos.** A lista de avisos do celular é relida toda hora; o começo do código de cada aviso apagado fica em `nao-volta` por 60
  dias. Eles também somem do widget e de Verificações. Vencido o prazo do Desfazer, o texto dos já entregues sai do arquivo dos avisos; o que
  ainda não foi entregue nunca é tirado da fila.
- **"Tudo" alcança o que a lista já esqueceu.** Aos 60 dias o gasto sai da lista, mas ficam código, dia, valor, tipo e categoria, sem nome
  (`saido`). Alcança também os avisos que o caderno nunca pegou, porque os totais os contam. O que foi digitado direto na planilha fica.
- **"Só o extrato"** faz voltar a contar o aviso que estava Ignorado porque o extrato já trazia o gasto, e guarda a categoria escolhida à mão
  em cada linha (`escolhida`): a mesma linha, importada de novo, volta com ela.

## Desfazer

Vale por 7 dias, numa frase fixa no alto da lista. Devolve do último apagamento para o primeiro, manda tudo de novo ao script e não mexe no que
chegou depois. **Guardar outro extrato encerra o Desfazer**, com aviso antes: a linha lida errada e a certa têm códigos diferentes, e as duas
contariam. "Apagar de vez agora" tira a cópia na hora.

## Relatório da leitura

`RelatorioExtrato` conta quantas linhas falharam e por qual motivo: data quebrada, valor quebrado, sinal de menos diferente (só o código do
sinal), sem valor, sem data, valor talvez cortado, saída sem menos, letras que o PDF não traduz, colunas não achadas e trechos que não batem com o
saldo. Também testa uma leitura por coluna e diz só quantos trechos bateriam: é a correção planejada para a próxima versão.

**Nada escrito no PDF entra nele, nem indiretamente:** dois extratos com o mesmo desenho e nomes, valores e ano diferentes dão o mesmo texto, e
um teste cobra isso. Por isso não há total de letras (diria o tamanho dos nomes) nem contagem separada de saldos negativos.

## Conferido

Pedidos gerados pelo app foram passados ao código do script num Google de mentira: 351 linhas de extrato, 4 avisos, uma compra em 3 vezes.
Apagar só o extrato deixa o resumo idêntico ao de antes de importar; "Tudo" zera; desfazer devolve o resumo idêntico.

## Limites

- Com a primeira conferência já feita na planilha, Ignorar uma linha de um período conferido deixa um "Não explicado" lá.
- O script aplica cerca de 260 ordens a cada passada de 5 minutos: centenas de gastos levam uns 20 minutos para sair dos números.
