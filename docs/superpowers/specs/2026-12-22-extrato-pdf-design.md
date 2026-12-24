# Importar o extrato do Itaú em PDF pelo app (app 0.10.0, script 0.11.0)

Pedido do Isaac (22/12/2026): ele baixou o extrato da conta, o Itaú dele só dá PDF, e ele quer os gastos no aplicativo, sem planilha.
Todo exemplo deste documento e dos testes é inventado; ninguém viu o extrato de verdade.

## O caminho

1. Na Lista de gastos, **Colocar o extrato (PDF)** abre o seletor de arquivos do Android. O app não pede permissão de armazenamento.
2. O PDF é lido na memória do celular. Ele não é copiado, guardado nem mandado a lugar nenhum, e nada dele vai para log ou diagnóstico.
3. A tela mostra o que achou, por dia, com uma caixa em cada linha, e diz se a soma fecha com o saldo do extrato.
4. **Só entra o que ele confirmar.** O que ficar sem categoria vira card, com a mesma memória de lugares da parte 1.

## Ler o texto pela posição

O texto do PDF sai letra a letra e fora de ordem. O app lê cada letra com a posição (`LeitorPdf`, PdfBox-Android) e o `core` junta:
letras na mesma altura viram linha; o espaço entre letras, comparado com o normal da linha, separa palavras; o cabeçalho
(Data, Lançamentos, Descrição, Valor, Saldo) diz onde começa a descrição.

- PdfBox-Android 2.0.27.0 (licença Apache 2.0), sem o BouncyCastle, que só serve para PDF protegido por certificado. O leitor de PDF do
  próprio Android só entrega texto a partir do Android 15; o celular do Isaac é Android 14.
- "Lançamentos futuros" fica de fora, e também a linha com data depois de hoje. Linha só com data e valor é o saldo do dia.
- PDF com senha, sem texto (foto) ou que não é extrato: a tela diz qual dos casos é, e nada muda.

## Conferir pelo saldo

Entre dois dias com saldo, a diferença dos saldos tem que ser a soma das linhas. Se um trecho não fecha, falta ou sobra linha ali: a tela diz
os dias e a diferença, e as linhas deles começam **desmarcadas**. O primeiro dia não tem com o que comparar e fica "sem conferência".
O modelo do extrato não deixa claro se o saldo do dia é o do fim ou o do começo do dia: o app testa os dois e fica com o que fecha mais.

## Não contar duas vezes

| Situação | Como o app decide | Caixa |
|---|---|---|
| já tinha chegado por aviso | mesmo valor e sentido, mesmo tipo, nome que combina, aviso no mesmo dia ou até 4 dias antes (fim de semana e feriado) | desmarcada |
| parece com um aviso | mesmo valor e sentido nesses dias, mas o nome ou o tipo não combina | desmarcada, mostrando com qual parece |
| já entrou por outro extrato | a mesma linha (dia, valor, tipo, começo da descrição e a vez dela no dia) | nem aparece, só é contada |
| deixada de fora antes | idem, mas ele desmarcou | desmarcada |
| nova | o resto | marcada |

Cada aviso casa com uma linha só, e o mais próximo no dia vem primeiro. Quando um aviso sai da lista aos 60 dias, o app guarda só o dia, o
valor e o tipo dele, para um extrato antigo não contá-lo de novo. E o aviso que o app só consegue ler depois da importação (a leitura tinha
caído) entra como Ignorar, porque o extrato já trouxe aquele gasto. Duas compras iguais no mesmo dia são duas compras.

## O que cada linha vira

- Compra no débito e Pix: iguais aos do aviso. Lugar conhecido entra sozinho; Pix pergunta.
- Estorno acompanha a compra de mesmo valor e mesmo lugar, até 90 dias antes.
- Cofrinho, aplicação, resgate e pagamento da fatura do cartão: "É meu", posto pelo app. Não é gasto (decisões de 15/12) e não vai ao script.
- Salário: card, porque a mesma empresa paga vale e 13º.
- Compra no crédito não vem no extrato da conta.

## Meses antigos

A lista guarda 60 dias, e o extrato dele começa em 01/09. Saída mais simples: **o que vem do extrato fica 60 dias a partir do dia em que
entrou**, não da data do gasto. Depois disso sai da lista, e os totais continuam na tela Gastos. A marca de "já entrou" fica guardada
(só um código, sem nome nem valor), para importar de novo não duplicar.

## O que vai ao script

A tela Gastos soma no script, então a linha confirmada vai para lá como o salário lançado à mão: `lancar` com data, valor, tipo e
`"origem": "extrato"`. **Nome de loja e de pessoa não vão**; ficam só no celular. No script 0.11.0:
- a linha entra com fonte "Extrato" e com o sinal certo desde o começo (antes, um lançamento nascia positivo);
- `primeiro_gasto` ignora o extrato: os meses antigos não têm as compras do crédito, e compará-los com o atual enganaria.

## Fica para depois

Receber o PDF pelo "Compartilhar" do Itaú, ler a fatura do cartão.

## Mudou na 0.13.0 (24/12/2026)

A linha de um dia que não bate com o saldo não entra (antes começava desmarcada, com um botão para marcar todas), e não fica anotada como
"deixada de fora": numa leitura certa ela é nova. Apagar uma importação e o relatório da leitura: `2026-12-24-apagar-historico-design.md`.
