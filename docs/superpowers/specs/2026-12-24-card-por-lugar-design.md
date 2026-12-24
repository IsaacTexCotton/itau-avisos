# Um card por lugar (app 0.15.0; o script não muda)

Pedido do Isaac (24/12/2026, voz): "Como são 300 gastos? Eu tenho que juntar eles. (...) a gente não pode classificar automaticamente errado."
Plano revisado duas vezes por revisores independentes e aprovado por ele no mesmo dia ("Programar"), em duas entregas. Esta é a primeira.
Tudo aqui e nos testes é inventado.

## O card
- **O que se junta** (`LivroCategorias.cards`): compra e Pix com nome, pelo nome inteiro (sem contar acento, maiúscula e espaço). Compra, Pix
  enviado e Pix recebido do mesmo nome são cards separados. Boleto, débito automático, salário, estorno e linha sem nome são um por um: o
  nome deles é o tipo do lançamento, igual para contas diferentes. "****" (telefone ou documento escondido) conta como sem nome.
- **Ordem:** o que mais pesa no mês dos gráficos, depois o que só tem gasto antigo, e no fim o que ele deixou para depois (`depois`, no caderno).
- **A escolha vale só para os que o card mostrava** (`escolherCard`, pelos códigos). Se um deles já foi respondido noutro lugar, nada muda e o
  card é desenhado de novo. Compra ensina o lugar; Pix não.
- **Antes do toque** a frase diz quantos mudam e a soma. É meu e Ignorar, num grupo, pedem confirmação: tiram do total.
- **Salário e Reembolso nunca valem para um grupo:** a mesma empresa paga o salário e o 13º, e só um abre o mês. O app pergunta qual.
- **Ver os 12:** a escolha vale só para aquele e não ensina o lugar. A frase diz para onde ele foi, com o
  Desfazer do lado, e os outros continuam juntos no card.
- **Notificação:** a resposta vale para aquele gasto (e ensina a loja). "Outra" abre o app com ele num card só dele (`cards(..., separado)`).
  Os antigos esperam no outro card.
- **Letra bem grande:** um card por linha.
- **Lembrete da noite:** conta só o que veio por aviso, e abre no mais novo.

## No arquivo (`categorias.txt`)
- `gasto` ganhou no fim a marca do grupo (`grupo`). A origem continua APP, para "este e os próximos" trocar o grupo inteiro e deixar o que ele
  corrigiu à mão. A 0.14.0 ignora a coluna a mais. Apagar o extrato e importar de novo devolve as escolhas em grupo (`escolhida`).
- `depois`: os cards deixados para depois. `regras`: que revisão das regras automáticas o caderno já teve.

## Casos em que o app errava sozinho
- **Em dobro:** o aviso que o extrato já trazia fica Ignorar; "este e os próximos" no mesmo lugar o fazia contar de novo. Agora fica sempre de fora:
  só `contarTambem` ("São dois gastos", na Lista) o faz contar. O estorno ligado a ele desconta da linha do extrato, que é a que conta.
- **Cartão de loja ou de outro banco:** só vira É meu a linha de fatura cujas palavras são todas de fatura ou do Itaú (`PALAVRAS_DA_FATURA`).
  A bandeira só vale com o Itaú na linha, e "débito" só como débito automático. Qualquer outra palavra, e o app pergunta.
- **Estorno do extrato:** só segue a compra de mesmo nome e valor, e quando nenhuma outra compra, nem de nome parecido, pode ser a dele.
- **O que já tinha entrado** (`reverRegras`): uma vez ao abrir esta versão, e ao desfazer um apagamento, o que o app pôs numa linha do extrato e hoje não poria volta para
  os cards. O que ele escolheu não muda.

## Fora desta entrega
- O estorno que chega por aviso é ligado à compra pelo cartão e pelo valor, sem olhar a loja, no app e no script: os dois precisam mudar juntos.
- "Perguntar sempre" direto no card, lista de intermediários (ex.: "Mercado Pago" sozinho), achar um lugar na Lista por busca, e juntar nomes
  que variam. Dependem de ver o uso no celular.
