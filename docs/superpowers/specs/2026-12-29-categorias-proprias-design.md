# Categorias próprias: criar dentro de Outros

Pedido do Isaac em 29/12/2026: poder criar as próprias categorias. Ele escolheu criar dentro de Outros, em vez de pôr mais lugares na grade.

**Tocar em Outros já guarda.** A grade troca para as dele e Criar, e quem não quer nome não ganha um toque a mais: pegar o próximo card devolve as nove.
Outros e o nome são uma mudança só, e um Desfazer volta os dois.

## O código
- Uma própria é `cat-` e 6 letras ou números sorteados (`Proprias`). Nunca um contador: num celular novo o caderno começa vazio, e um segundo "1" somaria duas
  categorias diferentes. O código de uma que saiu também não volta.
- O código é o que vai nos gastos, na memória dos lugares, nas faturas e para o script, que não mudou. O nome fica só no caderno do celular.
- Até 20 ativas: o script aceita 40 nomes por pedido, e perto de 20 o resumo dele passa de 6 KB e deixa de levar o mês mais velho.

## O nome
- Até 24 letras. Não pode ser vazio, igual a uma das nove ou a outra dele (maiúscula, acento e espaço não contam), nem um nome que o app já usa.
  Singular e plural só avisam: ele decide.
- Mudar o nome não muda gasto nem total, e nada vai ao script.

## O que entra sozinho
- Compra no cartão ensina o lugar, como nas nove. Se a memória do lugar dizia outra coisa que não Outros, ela fica.
- Pix enviado segue a regra da Divisão: não é lembrado, e o nome passa a perguntar sempre. A própria só aparece como sugestão no botão da notificação.

## Juntar ou apagar
- É a mesma ação (`tirarPropria`), com o destino que ele disser. Varre os gastos, os que a lista já esqueceu, a memória, os reembolsos, as faturas, o que
  ele escolheu no extrato e as cópias do Desfazer do histórico. O total do mês não muda.
- Ela fica no caderno como aposentada, com o destino. O que ainda voltar com o código dela (Desfazer, extrato importado de novo, botão velho da
  notificação) segue para lá, e as que tinham ido para ela também: o destino está sempre a um passo só.
- Não tem Desfazer, e a confirmação diz.

## O pedido ao script
Leva as nove, as dele e as aposentadas que ainda estão em algo por mandar (`categoriasParaOScript`). Um código que falte faz o script recusar o lote inteiro, e
nenhuma escolha chega mais.

## A comparação com o mês passado
A criada depois do início do mês anterior fica de fora, e Outros junto, porque o gasto dela de antes pode ter ficado em Outros. Criada em março, as duas voltam
em maio, contra abril completo.

## Celular novo
O código sem nome aparece como "Sua categoria", com os números certos, e a janela dela oferece dar um nome. Essa não dá para juntar nem apagar: os gastos
velhos dela não estão no celular.

## Limites
- Na planilha a categoria aparece pelo código, e a que saiu continua na lista de Ajustes.
- Uma sem gasto no mês não aparece em Onde foi: não dá para mudar o nome nem apagar até ter um, e ela conta nas 20.
- Num celular novo, uma que ainda não tinha gasto no mês passado pode aparecer como o que mais subiu: o app não sabe quando ela foi criada.
- A notificação que já está na barra mantém o nome de antes no botão; o toque vai para o lugar certo.

## Provas
`PropriasTest` e os outros testes das regras em `core`, `PropriasTelaTest`, `CriarCategoriaTelaTest`, `CuidarDaCategoriaTelaTest` e `PropriasFotoTest`. Fora do
repositório, 3.400 histórias sorteadas passaram pelo script de verdade, com criar, dar nome, mudar o nome, juntar, apagar, reembolso e fatura numa própria, o botão
velho, o app fechado no meio, extratos, apagar o histórico e desfazer: cada linha, o Recebi, o Gastei e cada categoria do mês deram igual nos dois lados, e
nenhum pedido foi recusado. Pedidos estragados de propósito são acusados. O estorno sem categoria de antes da Divisão foi contado à parte.
