'use strict';
// Regras da planilha (script 0.5.0). Exemplos inventados: nenhum nome, valor ou documento real.
const test = require('node:test');
const assert = require('node:assert');
const M = require('../src/Movimentos.js');
const { TIPO, SITUACAO, MEIO_CONTA, MEIO_FORA } = M;

const ID = 'ab12' + '0'.repeat(60);
const aviso = (titulo, texto, hora) => ({ id: ID, hora_itau: hora || '2027-01-10T14:30:00-03:00', titulo, texto });
const ajustes = (extra) => Object.assign({
  meusNomes: ['FULANO DE TAL'],
  cartoes: [{ nome: 'Principal', apelidos: ['#a1b2'], fechamento: 25, vencimento: 5 }]
}, extra || {});
const ms = (iso) => Date.parse(iso);
const dia = (x) => M.textoDia(M.partesBrasil(x));

/* ---------- Tarefa 2: leitura dos avisos ---------- */

test('Pix enviado vira saída da conta com o nome do destino, sem documento', () => {
  const r = M.lerAviso(aviso('Feito. Pix enviado', 'Você enviou R$ 1.234,56 para LOJA EXEMPLO LTDA, CNPJ 12.345.678/0001-90.'), ajustes());
  assert.strictEqual(r.movimentos.length, 1);
  const m = r.movimentos[0];
  assert.strictEqual(m.tipo, TIPO.SAIDA);
  assert.strictEqual(m.meio, MEIO_CONTA);
  assert.strictEqual(m.valor, -123456);
  assert.strictEqual(m.quem, 'LOJA EXEMPLO LTDA');
  assert.strictEqual(m.id, ID.substr(0, 32));
  assert.ok(!/\d{2}\.\d{3}\.\d{3}\/\d{4}/.test(m.descricao), 'CNPJ não pode ficar na descrição');
  assert.strictEqual(m.categoria, '');
});

test('Pix enviado para um nome meu vira passagem para fora, em par ligado', () => {
  const r = M.lerAviso(aviso('Feito. Pix enviado', 'Você enviou R$ 50,00 para Fulano de Tal, CPF ***.***.***-**.'), ajustes());
  assert.strictEqual(r.movimentos.length, 2);
  const [a, b] = r.movimentos;
  assert.deepStrictEqual([a.tipo, a.meio, a.valor], [TIPO.PASSAGEM, MEIO_CONTA, -5000]);
  assert.deepStrictEqual([b.tipo, b.meio, b.valor], [TIPO.PASSAGEM, MEIO_FORA, 5000]);
  assert.strictEqual(a.ligadoA, b.id);
  assert.strictEqual(b.ligadoA, a.id);
});

test('Pix recebido vira entrada a classificar; de um nome meu, passagem', () => {
  const r = M.lerAviso(aviso('Pix recebido', 'Você recebeu R$ 25,00 de CICLANO EXEMPLO.'), ajustes());
  assert.deepStrictEqual([r.movimentos[0].tipo, r.movimentos[0].valor, r.movimentos[0].quem], [TIPO.ENTRADA, 2500, 'CICLANO EXEMPLO']);
  assert.ok(M.precisaClassificar(r.movimentos[0]));
  const p = M.lerAviso(aviso('Pix recebido', 'Você recebeu R$ 25,00 de FULANO DE TAL.'), ajustes());
  assert.strictEqual(p.movimentos[0].tipo, TIPO.PASSAGEM);
  assert.strictEqual(p.movimentos[1].meio, MEIO_CONTA);
});

test('entrada no Limite da Conta liga o marcador e não cria linha', () => {
  const r = M.lerAviso(aviso('Assistente do Limite da Conta', 'Você entrou no Limite da Conta. Tem dias sem juros disponíveis.'), ajustes());
  assert.strictEqual(r.limite, true);
  assert.strictEqual(r.movimentos.length, 0);
});

test('o cartão é achado em todas as formas que a máscara deixa o apelido (final, terminado em, terminação, cartão)', () => {
  const textos = [
    'Compra de R$ 45,90 aprovada no cartão #a1b2, em PADARIA EXEMPLO.',
    'Compra de R$ 45,90 aprovada no cartão terminado em #a1b2, em PADARIA EXEMPLO.',
    'Compra de R$ 45,90 aprovada, terminação #a1b2, em PADARIA EXEMPLO.',
    'Compra de R$ 45,90 aprovada no cartão final: #a1b2, em PADARIA EXEMPLO.',
    'Compra de R$ 45,90 aprovada no CARTÃO ****, em PADARIA EXEMPLO.'
  ];
  textos.forEach((t, i) => {
    const r = M.lerAviso(aviso('Compra aprovada', t), ajustes({ cartoes: [{ nome: 'Principal', apelidos: ['#a1b2', '****'], fechamento: 25, vencimento: 5 }] }));
    assert.strictEqual(r.movimentos.length, 1, t);
    assert.strictEqual(r.movimentos[0].meio, 'Cartão Principal', 'texto ' + i + ': ' + t);
    assert.strictEqual(r.movimentos[0].tipo, TIPO.SAIDA, t);
  });
  const est = M.lerAviso(aviso('Estorno', 'Estorno de R$ 45,90 no cartão terminado em #a1b2, em PADARIA EXEMPLO.'), ajustes());
  assert.strictEqual(est.estorno, true);
  assert.strictEqual(est.movimentos[0].meio, 'Cartão Principal');
});

test('compra no cartão vai para o cartão do apelido; apelido novo é avisado', () => {
  const r = M.lerAviso(aviso('Compra aprovada', 'Compra de R$ 45,90 aprovada no cartão final #a1b2, em PADARIA EXEMPLO.'), ajustes());
  assert.deepStrictEqual([r.movimentos[0].meio, r.movimentos[0].valor, r.movimentos[0].quem], ['Cartão Principal', -4590, 'PADARIA EXEMPLO']);
  assert.strictEqual(r.apelidoNovo, '');
  const n = M.lerAviso(aviso('Compra aprovada', 'Compra de R$ 10,00 aprovada no cartão final #ffff, em LOJA.'), ajustes());
  assert.strictEqual(n.movimentos[0].meio, 'Cartão #ffff');
  assert.strictEqual(n.apelidoNovo, '#ffff');
});

test('compra negada e aviso de segurança não criam linha', () => {
  assert.strictEqual(M.lerAviso(aviso('Compra negada', 'Compra de R$ 99,00 negada no cartão final #a1b2.'), ajustes()).movimentos.length, 0);
  assert.strictEqual(M.lerAviso(aviso('Código', 'Use o código 123456 para entrar.'), ajustes()).movimentos.length, 0);
});

test('aviso com valor sem regra vai para A classificar sem sinal; sem valor, não cria linha', () => {
  const r = M.lerAviso(aviso('Novidade', 'Débito de R$ 12,00 realizado.'), ajustes());
  assert.strictEqual(r.movimentos[0].tipo, TIPO.DESCONHECIDO);
  assert.strictEqual(r.movimentos[0].valor, 1200);
  assert.ok(M.precisaClassificar(r.movimentos[0]));
  assert.strictEqual(M.lerAviso(aviso('Novidade', 'Conheça o novo app.'), ajustes()).movimentos.length, 0);
});

test('nome que começa com "=" continua texto (a gravação é em RAW)', () => {
  const r = M.lerAviso(aviso('Feito. Pix enviado', 'Você enviou R$ 1,00 para =HYPERLINK EXEMPLO.'), ajustes());
  assert.strictEqual(r.movimentos[0].quem, '=HYPERLINK EXEMPLO');
});

test('valores em reais viram centavos exatos', () => {
  assert.strictEqual(M.primeiroValor('R$ 0,5').centavos, 50);
  assert.strictEqual(M.primeiroValor('R$12.345,67').centavos, 1234567);
  assert.strictEqual(M.primeiroValor('R$ 100').centavos, 10000);
  assert.strictEqual(M.primeiroValor('sem valor'), null);
});

/* ---------- Tarefa 3: parcelas e mês financeiro ---------- */

test('parcelada: uma linha por parcela, na data do vencimento de cada fatura', () => {
  const r = M.lerAviso(aviso('Compra aprovada', 'Compra de R$ 100,00 em 3x aprovada no cartão final #a1b2, em LOJA.', '2027-01-10T14:30:00-03:00'), ajustes());
  assert.strictEqual(r.movimentos.length, 3);
  assert.deepStrictEqual(r.movimentos.map((x) => x.valor), [-3333, -3333, -3334]);
  // Fechamento 25, vencimento 5: compra de 10/01 fecha em 25/01 e vence em 05/02.
  assert.deepStrictEqual(r.movimentos.map((x) => dia(x.dataMs)), ['2027-02-05', '2027-03-05', '2027-04-05']);
  assert.deepStrictEqual(r.movimentos.map((x) => x.parcela), ['1/3 de 10/01/2027', '2/3 de 10/01/2027', '3/3 de 10/01/2027']);
  assert.strictEqual(dia(M.dataEfetiva(r.movimentos[2])), '2027-01-10');
});

test('parcela depois do fechamento cai na fatura seguinte; "10x de R$" usa o valor da parcela', () => {
  const r = M.lerAviso(aviso('Compra aprovada', 'Compra parcelada em 10x de R$ 50,00 no cartão final #a1b2, em LOJA.', '2027-01-26T10:00:00-03:00'), ajustes());
  assert.strictEqual(r.movimentos.length, 10);
  assert.strictEqual(r.movimentos.reduce((s, x) => s + x.valor, 0), -50000);
  assert.strictEqual(dia(r.movimentos[0].dataMs), '2027-03-05');
});

test('vencimento no dia 31 vira o último dia em fevereiro', () => {
  const c = { fechamento: 20, vencimento: 31 };
  assert.strictEqual(dia(M.dataDaParcela(ms('2027-02-10T12:00:00-03:00'), 1, c)), '2027-02-28');
});

// ADR 0001: o mês financeiro começa no dia em que o Salário cai (e vai até a véspera do próximo).
test('o mês começa no dia em que o Salário cai, cedo ou tarde', () => {
  // Salário de fevereiro caiu em 02/02 (cedo) e o de março só em 07/03 (tarde).
  const salarios = ['2027-01-07', '2027-02-02', '2027-03-07'];
  assert.strictEqual(M.mesFinanceiro(ms('2027-02-01T12:00:00-03:00'), 5, salarios), '2027-01');
  assert.strictEqual(M.mesFinanceiro(ms('2027-02-02T00:30:00-03:00'), 5, salarios), '2027-02');
  assert.strictEqual(M.mesFinanceiro(ms('2027-03-05T08:00:00-03:00'), 5, salarios), '2027-02', 'dia 5 de março ainda é o ciclo de fevereiro');
  assert.strictEqual(M.mesFinanceiro(ms('2027-03-06T23:00:00-03:00'), 5, salarios), '2027-02');
  assert.strictEqual(M.mesFinanceiro(ms('2027-03-07T08:00:00-03:00'), 5, salarios), '2027-03');
  // Depois do último Salário o ciclo dele continua até o próximo cair.
  assert.strictEqual(M.mesFinanceiro(ms('2027-04-20T12:00:00-03:00'), 5, salarios), '2027-03');
});

test('o dia útil do pagamento muda todo mês: sexta antes do sábado e o 5º dia útil que passa do dia 5', () => {
  const salarios = ['2027-05-07', '2027-06-04', '2027-07-07'];
  assert.strictEqual(M.mesFinanceiro(ms('2027-06-03T12:00:00-03:00'), 5, salarios), '2027-05');
  assert.strictEqual(M.mesFinanceiro(ms('2027-06-04T00:10:00-03:00'), 5, salarios), '2027-06');
  assert.strictEqual(M.mesFinanceiro(ms('2027-06-05T12:00:00-03:00'), 5, salarios), '2027-06', 'o sábado já é do mês novo');
  assert.strictEqual(M.mesFinanceiro(ms('2027-07-06T12:00:00-03:00'), 5, salarios), '2027-06');
});

test('um segundo Salário a menos de 20 dias do anterior não abre mês novo', () => {
  const salarios = ['2027-01-07', '2027-01-20', '2027-02-05'];
  assert.deepStrictEqual(M.iniciosDeMes(salarios), ['2027-01-07', '2027-02-05']);
  assert.strictEqual(M.mesFinanceiro(ms('2027-01-25T12:00:00-03:00'), 5, salarios), '2027-01');
  assert.strictEqual(M.mesFinanceiro(ms('2027-02-05T12:00:00-03:00'), 5, salarios), '2027-02');
  // Exatamente 20 dias depois já abre.
  assert.deepStrictEqual(M.iniciosDeMes(['2027-01-07', '2027-01-27']), ['2027-01-07', '2027-01-27']);
  // Datas repetidas e fora de ordem.
  assert.deepStrictEqual(M.iniciosDeMes(['2027-02-05', '2027-01-07', '2027-02-05']), ['2027-01-07', '2027-02-05']);
});

test('dois ciclos que cairiam no mesmo ano-mês ganham rótulos diferentes', () => {
  const salarios = ['2027-01-07', '2027-01-28', '2027-02-26'];
  assert.deepStrictEqual(M.ciclosDeSalario(salarios).map((c) => c.mes), ['2027-01', '2027-02', '2027-03']);
  assert.strictEqual(M.mesFinanceiro(ms('2027-01-30T12:00:00-03:00'), 5, salarios), '2027-02');
  assert.strictEqual(M.mesFinanceiro(ms('2027-03-01T12:00:00-03:00'), 5, salarios), '2027-03');
});

test('antes do primeiro Salário e sem nenhum Salário vale o dia de Ajustes', () => {
  // Sem Salário: dia 5 de Ajustes.
  assert.strictEqual(M.mesFinanceiro(ms('2027-03-04T23:00:00-03:00'), 5, []), '2027-02');
  assert.strictEqual(M.mesFinanceiro(ms('2027-03-05T08:00:00-03:00'), 5, []), '2027-03');
  // Sem dia de Ajustes: mês do calendário.
  assert.strictEqual(M.mesFinanceiro(ms('2027-03-01T00:30:00-03:00'), '', []), '2027-03');
  // Um Salário que caiu em 07/03: o que veio antes dele segue o dia de Ajustes.
  assert.strictEqual(M.mesFinanceiro(ms('2027-03-04T12:00:00-03:00'), 5, ['2027-03-07']), '2027-02');
  assert.strictEqual(M.mesFinanceiro(ms('2027-03-07T12:00:00-03:00'), 5, ['2027-03-07']), '2027-03');
  // Dia 31: em fevereiro o mês começa no último dia.
  assert.strictEqual(M.mesFinanceiro(ms('2027-02-28T12:00:00-03:00'), 31, []), '2027-02');
  assert.strictEqual(M.mesFinanceiro(ms('2027-02-27T12:00:00-03:00'), 31, []), '2027-01');
});

test('só o Salário que conta abre mês: OK e Histórico sim; cancelado, ignorado e Outras entradas não', () => {
  const linha = (cat, situacao, iso) => M.movimento({ id: iso + cat, categoria: cat, situacao, dataMs: ms(iso), valor: 100000 });
  const movs = [
    linha('Salário', SITUACAO.OK, '2027-02-05T10:00:00-03:00'),
    linha('Salário', SITUACAO.HISTORICO, '2027-01-07T10:00:00-03:00'),
    linha('Salário', SITUACAO.CANCELADA, '2027-03-01T10:00:00-03:00'),
    linha('Salário', SITUACAO.IGNORADO, '2027-03-02T10:00:00-03:00'),
    linha('Outras entradas', SITUACAO.OK, '2027-01-20T10:00:00-03:00')
  ];
  assert.deepStrictEqual(M.diasDeSalario(movs).sort(), ['2027-01-07', '2027-02-05']);
});


/* ---------- Tarefa 4: conferência ---------- */

const conf = (informado, calculado, extra) => M.fecharConferencia(Object.assign({
  dataMs: ms('2027-01-17T10:00:00-03:00'), primeira: false, diasDesdeAnterior: 7, tetoPermilSemana: 5,
  informado, calculado
}, extra || {}));

function somaPorMeio(calc, movs) {
  const s = Object.assign({}, calc);
  movs.forEach((x) => { s[x.meio] = (s[x.meio] || 0) + x.valor; });
  return s;
}

test('primeira conferência é o ponto de partida', () => {
  const r = conf({ conta: -5000, cofrinhos: { Reserva: 100000 }, cartoes: { Principal: 30000 } }, {}, { primeira: true });
  assert.deepStrictEqual(r.movimentos.map((x) => [x.meio, x.tipo, x.valor]), [
    ['Conta', TIPO.INICIAL, -5000], ['Cofrinho Reserva', TIPO.INICIAL, 100000], ['Cartão Principal', TIPO.INICIAL, -30000]
  ]);
  assert.strictEqual(r.sairDoLimite, false);
});

test('guardar no cofrinho com rendimento dentro do teto: passagem + rendimento, nada sem explicação', () => {
  const calc = { Conta: 200000, 'Cofrinho Reserva': 100000 };
  const inf = { conta: 190000, cofrinhos: { Reserva: 110300 } }; // guardou 100,00 e rendeu 3,00
  const r = conf(inf, calc);
  const final = somaPorMeio(calc, r.movimentos);
  assert.strictEqual(final.Conta, 190000);
  assert.strictEqual(final['Cofrinho Reserva'], 110300);
  assert.ok(!r.movimentos.some((x) => x.tipo === TIPO.NAO_EXPLICADO));
  assert.strictEqual(r.movimentos.filter((x) => x.categoria === M.CAT_RENDIMENTO)[0].valor, 300);
});

test('Pix direto no cofrinho fica Não explicado na conta, para classificar', () => {
  const calc = { Conta: 200000, 'Cofrinho Reserva': 100000 };
  const r = conf({ conta: 200000, cofrinhos: { Reserva: 150000 } }, calc);
  const final = somaPorMeio(calc, r.movimentos);
  assert.strictEqual(final.Conta, 200000);
  assert.strictEqual(final['Cofrinho Reserva'], 150000);
  const ne = r.movimentos.filter((x) => x.tipo === TIPO.NAO_EXPLICADO);
  assert.strictEqual(ne.length, 1);
  assert.strictEqual(ne[0].valor, 50000);
  assert.ok(M.precisaClassificar(ne[0]));
});

test('pequena entrada na conta sem mexer no cofrinho não vira rendimento', () => {
  const calc = { Conta: 200000, 'Cofrinho Reserva': 100000 };
  const r = conf({ conta: 200100, cofrinhos: { Reserva: 100000 } }, calc);
  assert.ok(!r.movimentos.some((x) => x.categoria === M.CAT_RENDIMENTO));
  assert.strictEqual(r.movimentos.filter((x) => x.tipo === TIPO.NAO_EXPLICADO)[0].valor, 100);
});

test('limite usado do cartão diferente do calculado vira Não explicado no cartão (anuidade, juros)', () => {
  const calc = { Conta: 1000, 'Cartão Principal': -30000 };
  const r = conf({ conta: 1000, cartoes: { Principal: 31290 } }, calc);
  const ne = r.movimentos.filter((x) => x.meio === 'Cartão Principal');
  assert.strictEqual(ne[0].valor, -1290);
  assert.strictEqual(somaPorMeio(calc, r.movimentos)['Cartão Principal'], -31290);
});

test('saldo positivo na conferência desliga o marcador do limite; sem saldo da conta, recusa', () => {
  assert.strictEqual(conf({ conta: 0 }, { Conta: -100 }).sairDoLimite, true);
  assert.strictEqual(conf({ conta: -1 }, { Conta: -100 }).sairDoLimite, false);
  assert.ok(conf({ conta: null }, {}).erro);
});

test('linha atrasada com data já conferida desconta do Não explicado e o saldo conferido não muda', () => {
  const c1 = { dataMs: ms('2027-01-10T10:00:00-03:00'), meios: ['Conta'] };
  const c2 = { dataMs: ms('2027-01-17T10:00:00-03:00'), meios: ['Conta'] };
  const ne = M.movimento({ id: 'cf:' + c2.dataMs + ':ne:Conta', dataMs: c2.dataMs, tipo: TIPO.NAO_EXPLICADO, valor: -1500 });
  const tarifa = M.movimento({ id: 'x:1', dataMs: ms('2027-01-12T10:00:00-03:00'), valor: -1500 });
  assert.deepStrictEqual(M.encaixarAtrasado(tarifa, [c1, c2], [ne]), { ajustar: { id: ne.id, valor: 0 } });
  // Sem Não explicado aberto: cria um que compensa.
  const r = M.encaixarAtrasado(tarifa, [c1, c2], []);
  assert.strictEqual(r.criar.valor, 1500);
  assert.strictEqual(r.criar.dataMs, c2.dataMs);
  // Antes do ponto de partida: histórico. Depois da última conferência: nada a fazer.
  assert.deepStrictEqual(M.encaixarAtrasado(M.movimento({ dataMs: ms('2027-01-01T10:00:00-03:00'), valor: -1 }), [c1, c2], []), { historico: true });
  assert.deepStrictEqual(M.encaixarAtrasado(M.movimento({ dataMs: ms('2027-01-20T10:00:00-03:00'), valor: -1 }), [c1, c2], []), {});
});

/* ---------- Classificação e reembolso ---------- */

test('classificar: categoria de saída, reembolso, passagem e ignorar', () => {
  const desconhecido = M.movimento({ id: 'a', tipo: TIPO.DESCONHECIDO, valor: 1200 });
  assert.strictEqual(M.classificar(desconhecido, { categoria: 'Casa' }).linha.valor, -1200);
  const pix = M.movimento({ id: 'b', tipo: TIPO.ENTRADA, valor: 1500 });
  const r = M.classificar(pix, { categoria: 'Reembolso', reembolsoDe: 'Transporte', motivo: 'corrida dividida' });
  assert.deepStrictEqual([r.linha.categoria, r.linha.reembolsoDe, r.linha.valor, r.linha.motivo], ['Reembolso', 'Transporte', 1500, 'corrida dividida']);
  const p = M.classificar(M.movimento({ id: 'c', tipo: TIPO.SAIDA, valor: -800 }), { categoria: M.CAT_PASSAGEM });
  assert.strictEqual(p.linha.tipo, TIPO.PASSAGEM);
  assert.deepStrictEqual([p.extra.meio, p.extra.valor], [MEIO_FORA, 800]);
  const ig = M.classificar(M.movimento({ id: 'd', tipo: TIPO.DESCONHECIDO, valor: 1 }), { categoria: M.CAT_IGNORAR });
  assert.strictEqual(ig.linha.situacao, SITUACAO.IGNORADO);
  assert.ok(!M.precisaClassificar(ig.linha));
});

test('Não explicado classificado mantém o valor (o saldo conferido não muda)', () => {
  const ne = M.movimento({ id: 'e', tipo: TIPO.NAO_EXPLICADO, valor: 50000 });
  const r = M.classificar(ne, { categoria: 'Salário' });
  assert.deepStrictEqual([r.linha.tipo, r.linha.valor], [TIPO.ENTRADA, 50000]);
});

test('estorno acha a compra do mesmo cartão e valor; numa parcelada, pelo total', () => {
  const compra = M.movimento({ id: 'k1', meio: 'Cartão Principal', valor: -4590, dataMs: ms('2027-01-05T10:00:00-03:00'), categoria: 'Lazer' });
  const est = M.movimento({ id: 'k2', meio: 'Cartão Principal', tipo: TIPO.ENTRADA, valor: 4590, dataMs: ms('2027-01-09T10:00:00-03:00') });
  assert.strictEqual(M.acharCompraDoEstorno(est, [compra]).id, 'k1');
  const parc = M.lerAviso(aviso('Compra aprovada', 'Compra de R$ 100,00 em 3x aprovada no cartão final #a1b2, em LOJA.', '2027-01-03T10:00:00-03:00'), ajustes()).movimentos;
  const est2 = M.movimento({ meio: 'Cartão Principal', tipo: TIPO.ENTRADA, valor: 10000, dataMs: ms('2027-01-09T10:00:00-03:00') });
  assert.strictEqual(M.acharCompraDoEstorno(est2, parc.slice(0, 1).concat(parc.slice(1))).id, parc[0].id);
  // Compra já estornada não casa de novo.
  assert.strictEqual(M.acharCompraDoEstorno(est, [compra, Object.assign({}, est, { ligadoA: 'k1' })]), null);
});

test('limite usado já inclui parcelas futuras: saldo do cartão numa data conta a parcela pela data da compra', () => {
  const parc = M.lerAviso(aviso('Compra aprovada', 'Compra de R$ 300,00 em 3x aprovada no cartão final #a1b2, em LOJA.', '2027-01-10T14:30:00-03:00'), ajustes()).movimentos;
  const s = M.saldosPorMeio(parc, ms('2027-01-17T10:00:00-03:00'));
  assert.strictEqual(s['Cartão Principal'], -30000);
  const c = [{ dataMs: ms('2027-01-17T10:00:00-03:00'), meios: ['Cartão Principal'] }];
  assert.deepStrictEqual(M.encaixarAtrasado(parc[2], c, []), { historico: true });
});

test('primeiro Salário depois do dia de Ajustes, no mesmo mês: os dias antes dele não ganham o rótulo do ciclo', () => {
  const salarios = ['2027-03-07'];
  const mes = (iso) => M.mesFinanceiro(ms(iso), 5, salarios);
  assert.strictEqual(mes('2027-03-04T12:00:00-03:00'), '2027-02');
  assert.strictEqual(mes('2027-03-05T12:00:00-03:00'), '2027-02', 'dia de Ajustes, mas o Salário ainda não caiu');
  assert.strictEqual(mes('2027-03-06T12:00:00-03:00'), '2027-02');
  assert.strictEqual(mes('2027-03-07T12:00:00-03:00'), '2027-03');
  // Salário antes do dia de Ajustes: o fallback já era de outro mês.
  assert.strictEqual(M.mesFinanceiro(ms('2027-03-02T12:00:00-03:00'), 5, ['2027-03-03']), '2027-02');
});

test('mês da linha: só o que ainda vai vencer olha o próximo Salário esperado', () => {
  const agora = ms('2027-02-05T15:00:00-03:00'), sal = ['2027-01-04', '2027-01-31'];
  const mes = (iso, quando) => M.mesDaLinha(ms(iso + 'T12:00:00-03:00'), 5, sal, quando || agora);
  assert.strictEqual(mes('2027-01-10'), '2027-01', 'o passado não muda');
  assert.strictEqual(mes('2027-02-27'), '2027-02', 'véspera do Salário esperado');
  assert.strictEqual(mes('2027-02-28'), '2027-03', 'recebeu em 31/01: o próximo é esperado no fim de fevereiro');
  assert.strictEqual(mes('2027-03-30'), '2027-03');
  assert.strictEqual(mes('2028-01-31'), '2028-02', 'a virada do ano');
  // O dia chegou e o Salário não caiu: a linha fica no mês em aberto, como antes.
  assert.strictEqual(mes('2027-02-28', ms('2027-03-02T15:00:00-03:00')), '2027-02');
  assert.strictEqual(M.mesDaLinha(ms('2027-04-10T12:00:00-03:00'), 5, [], agora), '2027-04', 'sem Salário vale o dia de Ajustes');
});
