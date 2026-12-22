'use strict';
// Passada da planilha (script 0.5.0) numa planilha imitada. Exemplos inventados: nenhum nome, valor ou documento real.
const test = require('node:test');
const assert = require('node:assert');
const P = require('../src/Planilha.js');
const M = require('../src/Movimentos.js');
const { criarPlanilhaFalsa } = require('./planilhaFalsa.js');

const ms = (iso) => Date.parse(iso);
const AGORA = ms('2027-01-10T15:00:00-03:00');
let seq = 0;
const novoId = () => (String(++seq).padStart(4, '0') + 'c'.repeat(60));
const entrada = (t, x, h) => ({ i: novoId(), h: h || '2027-01-10T14:30:00-03:00', t, x });
const pix = (valor, nome, h) => entrada('Feito. Pix enviado', 'Você enviou R$ ' + valor + ' para ' + nome + '.', h);

function nova(ajustar) {
  const abas = P.valoresIniciais();
  if (ajustar) ajustar(abas);
  return criarPlanilhaFalsa(abas);
}

function dados(pl) {
  return { mov: pl.ler(P.ABA.MOV), conf: pl.ler(P.ABA.CONF), imp: pl.ler(P.ABA.IMP), aj: pl.ler(P.ABA.AJ) };
}

/** Roda uma passada e grava o resultado na planilha imitada. */
function passar(pl, estado, fila, agora) {
  const r = P.passadaPura(dados(pl), estado, fila || [], agora || AGORA);
  if (r.ok) pl.aplicar(r);
  return r;
}

function movimentos(pl) { return P.lerMovimentos(pl.ler(P.ABA.MOV)).movs; }
function celula(pl, aba, linha, col) { return ((pl.abas[aba][linha - 1] || [])[col - 1]); }
function listaIds(pl) { return P.lerConferencia(pl.ler(P.ABA.CONF)).lista.map((l) => l.id); }
function escolher(pl, id, categoria, extra) {
  const c = P.lerConferencia(pl.ler(P.ABA.CONF));
  const i = c.lista.findIndex((l) => l.id === id);
  assert.ok(i >= 0, 'item na lista');
  const linha = c.linhaCab + 1 + i;
  pl.escrever(P.faixa(P.ABA.CONF, c.mapa.Categoria + 1, linha, c.mapa.Categoria + 1, linha), [[categoria]]);
  if (extra && extra.motivo) pl.escrever(P.faixa(P.ABA.CONF, c.mapa.Motivo + 1, linha, c.mapa.Motivo + 1, linha), [[extra.motivo]]);
}
function digitarSaldo(pl, item, reais) {
  const c = P.lerConferencia(pl.ler(P.ABA.CONF));
  const i = c.itens.findIndex((x) => x.nome === item);
  assert.ok(i >= 0, 'item ' + item);
  pl.escrever(P.faixa(P.ABA.CONF, 2, c.linhaItens + 1 + i, 2, c.linhaItens + 1 + i), [[reais]]);
}
function marcarConcluir(pl) { pl.escrever(P.faixa(P.ABA.CONF, 2, P.LINHA_CONCLUIR, 2, P.LINHA_CONCLUIR), [[true]]); }

test('datas viram número de série na hora de Brasília e voltam iguais', () => {
  const t = ms('2027-01-10T14:30:00-03:00');
  assert.ok(Math.abs(P.serialDeMs(t) - (46397 + 14.5 / 24)) < 1e-9);
  assert.strictEqual(P.msDeSerial(P.serialDeMs(t)), t);
  assert.strictEqual(P.msDeSerial('10/01/2027'), M.meioDiaBrasil(2027, 1, 10));
});

test('aviso da fila vira linha em Movimentos, entra na lista A classificar e no Painel', () => {
  const pl = nova();
  const e = pix('45,90', 'LOJA EXEMPLO');
  const r = passar(pl, null, [e]);
  assert.strictEqual(r.ok, true);
  assert.deepStrictEqual(r.processados, [e.i]);
  const ms1 = movimentos(pl);
  assert.strictEqual(ms1.length, 1);
  assert.strictEqual(ms1[0].valor, -4590);
  assert.strictEqual(ms1[0].mes, '2027-01');
  const linha = pl.abas[P.ABA.MOV][1];
  assert.strictEqual(typeof linha[1], 'number', 'data gravada como número de série');
  assert.strictEqual(linha[5], -45.9);
  assert.deepStrictEqual(listaIds(pl), [ms1[0].id]);
  assert.match(String(celula(pl, P.ABA.CONF, 1, 1)), /A classificar: 1/);
  assert.match(String(celula(pl, P.ABA.PAINEL, 1, 2)), /Atualizado em 10\/01 15:00/);
});

test('a mesma entrada da fila de novo não repete a linha (fila esvaziada pela metade)', () => {
  const pl = nova();
  const e = pix('10,00', 'LOJA EXEMPLO');
  const r = passar(pl, null, [e]);
  passar(pl, r.estado, [e]);
  assert.strictEqual(movimentos(pl).length, 1);
});

test('texto que começa com "=" fica texto; a passada não monta fórmula', () => {
  const pl = nova();
  passar(pl, null, [pix('1,00', '=HYPERLINK EXEMPLO')]);
  assert.strictEqual(movimentos(pl)[0].quem, '=HYPERLINK EXEMPLO');
  assert.strictEqual(typeof pl.abas[P.ABA.MOV][1][8], 'string');
});

test('coluna faltando: não grava nada e diz qual coluna', () => {
  const pl = nova((abas) => { abas[P.ABA.MOV][0] = abas[P.ABA.MOV][0].filter((c) => c !== 'Valor'); });
  const antes = JSON.stringify(pl.abas);
  const r = P.passadaPura(dados(pl), null, [pix('1,00', 'LOJA')], AGORA);
  assert.strictEqual(r.ok, false);
  assert.deepStrictEqual(r.faltando, ['Valor']);
  assert.strictEqual(JSON.stringify(pl.abas), antes);
});

test('colunas fora de ordem e coluna minha a mais: o script acha pelo nome e preserva a coluna extra', () => {
  const pl = nova((abas) => {
    const cab = abas[P.ABA.MOV][0];
    abas[P.ABA.MOV][0] = ['Anotação minha'].concat(cab.slice().reverse());
  });
  let r = passar(pl, null, [pix('20,00', 'LOJA EXEMPLO')]);
  pl.escrever("'Movimentos'!A2", [['minha nota']]);
  const id = movimentos(pl)[0].id;
  escolher(pl, id, 'Lazer');
  r = passar(pl, r.estado);
  r = passar(pl, r.estado);
  const x = movimentos(pl)[0];
  assert.strictEqual(x.categoria, 'Lazer');
  assert.strictEqual(x.valor, -2000);
  assert.strictEqual(pl.abas[P.ABA.MOV][1][0], 'minha nota');
});

test('a lista só tira o item depois de duas passadas com a mesma escolha', () => {
  const pl = nova();
  let r = passar(pl, null, [pix('30,00', 'LOJA EXEMPLO')]);
  const id = movimentos(pl)[0].id;
  escolher(pl, id, 'Mercado', { motivo: 'compra da semana' });
  r = passar(pl, r.estado);
  assert.strictEqual(movimentos(pl)[0].categoria, '', '1ª passada: ainda não');
  assert.deepStrictEqual(listaIds(pl), [id]);
  r = passar(pl, r.estado);
  const x = movimentos(pl)[0];
  assert.deepStrictEqual([x.categoria, x.motivo], ['Mercado', 'compra da semana']);
  assert.deepStrictEqual(listaIds(pl), []);
  assert.match(String(celula(pl, P.ABA.CONF, 1, 1)), /A classificar: 0/);
});

test('escolha mudada entre as passadas recomeça a contagem (quando há o que esperar: motivo digitado)', () => {
  const pl = nova();
  let r = passar(pl, null, [pix('30,00', 'LOJA EXEMPLO')]);
  const id = movimentos(pl)[0].id;
  escolher(pl, id, 'Mercado', { motivo: 'primeira nota' });
  r = passar(pl, r.estado);
  escolher(pl, id, 'Mercado', { motivo: 'segunda nota' });
  r = passar(pl, r.estado);
  assert.strictEqual(movimentos(pl)[0].categoria, '');
  r = passar(pl, r.estado);
  assert.strictEqual(movimentos(pl)[0].categoria, 'Mercado');
  assert.strictEqual(movimentos(pl)[0].motivo, 'segunda nota');
});

test('categoria comum escolhida no menu vale na primeira passada, e sai da lista', () => {
  const pl = nova();
  let r = passar(pl, null, [pix('30,00', 'LOJA EXEMPLO')]);
  const id = movimentos(pl)[0].id;
  escolher(pl, id, 'Casa');
  r = passar(pl, r.estado);
  assert.strictEqual(movimentos(pl)[0].categoria, 'Casa');
  assert.deepStrictEqual(listaIds(pl), []);
  assert.match(String(celula(pl, P.ABA.CONF, 1, 1)), /A classificar: 0/);
});

test('categoria comum escolhida direto em Movimentos também vale na primeira passada', () => {
  const pl = nova();
  let r = passar(pl, null, [pix('30,00', 'LOJA EXEMPLO')]);
  const c = P.lerMovimentos(pl.ler(P.ABA.MOV)).mapa.Categoria;
  pl.escrever(P.faixa(P.ABA.MOV, c + 1, 2, c + 1, 2), [['Lazer']]);
  passar(pl, r.estado);
  assert.strictEqual(movimentos(pl)[0].categoria, 'Lazer');
});

test('passagem, ignorar e reembolso continuam esperando duas passadas', () => {
  ['É meu (passagem)', 'Ignorar (não é movimento)', 'Reembolso'].forEach((cat) => {
    const pl = nova();
    let r = passar(pl, null, [pix('30,00', 'LOJA EXEMPLO')]);
    const id = movimentos(pl)[0].id;
    escolher(pl, id, cat);
    r = passar(pl, r.estado);
    assert.strictEqual(movimentos(pl)[0].categoria, '', cat + ': 1ª passada ainda não');
    assert.deepStrictEqual(listaIds(pl), [id]);
  });
});

test('primeira conferência: ponto de partida, linhas anteriores viram histórico e a caixa é desmarcada', () => {
  const pl = nova((abas) => { abas[P.ABA.AJ][1][3] = 'Viagem'; });
  let r = passar(pl, null, [pix('50,00', 'LOJA EXEMPLO', '2027-01-09T10:00:00-03:00')]);
  digitarSaldo(pl, 'Conta corrente', -120.5);
  digitarSaldo(pl, 'Cofrinho Viagem', 300);
  marcarConcluir(pl);
  r = passar(pl, r.estado);
  assert.strictEqual(celula(pl, P.ABA.CONF, P.LINHA_CONCLUIR, 2), true, '1ª passada só observa');
  r = passar(pl, r.estado);
  assert.strictEqual(celula(pl, P.ABA.CONF, P.LINHA_CONCLUIR, 2), false);
  assert.match(String(celula(pl, P.ABA.CONF, P.LINHA_CONCLUIR + 1, 1)), /Conferida em 10\/01/);
  const xs = movimentos(pl);
  assert.strictEqual(xs[0].situacao, M.SITUACAO.HISTORICO);
  const iniciais = xs.filter((x) => x.tipo === M.TIPO.INICIAL).map((x) => [x.meio, x.valor]);
  assert.deepStrictEqual(iniciais, [['Conta', -12050], ['Cofrinho Viagem', 30000]]);
  assert.strictEqual(r.estado.ponto, AGORA);
  assert.ok(r.estado.limiteDesde, 'conta negativa na conferência liga o marcador do limite');
  const c = P.lerConferencia(pl.ler(P.ABA.CONF));
  assert.deepStrictEqual(c.itens, [{ nome: 'Conta corrente', valor: null }, { nome: 'Cofrinho Viagem', valor: 30000 }]);
});

test('aviso que chega atrasado, com data já conferida, não muda o saldo conferido', () => {
  const pl = nova();
  const conferir = (r, quando) => {
    digitarSaldo(pl, 'Conta corrente', 1000);
    marcarConcluir(pl);
    r = passar(pl, r.estado, [], quando);
    return passar(pl, r.estado, [], quando);
  };
  let r = passar(pl, null, []);
  r = conferir(r, AGORA);
  const dois = AGORA + 2 * M.DIA_MS;
  r = conferir(r, dois);
  assert.strictEqual(r.estado.conferencias.length, 2);
  const depois = AGORA + 3 * M.DIA_MS;
  r = passar(pl, r.estado, [pix('40,00', 'LOJA EXEMPLO', '2027-01-11T09:00:00-03:00')], depois);
  const xs = movimentos(pl);
  assert.strictEqual(M.saldosPorMeio(xs, depois).Conta, 100000);
  assert.ok(xs.some((x) => x.tipo === M.TIPO.NAO_EXPLICADO && x.valor === 4000));
  // De antes do ponto de partida: histórico, fora do saldo.
  r = passar(pl, r.estado, [pix('5,00', 'LOJA EXEMPLO', '2027-01-09T09:00:00-03:00')], depois);
  assert.strictEqual(movimentos(pl).pop().situacao, M.SITUACAO.HISTORICO);
});

test('extrato colado em Importar: lido depois de duas passadas, importado sem repetir e a aba limpa', () => {
  const pl = nova();
  const ofx = ['<OFX>', '<BANKTRANLIST>',
    '<STMTTRN>', '<TRNTYPE>DEBIT', '<DTPOSTED>20270105', '<TRNAMT>-15.00', '<FITID>A1', '<MEMO>TARIFA EXEMPLO', '</STMTTRN>',
    '<STMTTRN>', '<TRNTYPE>DEBIT', '<DTPOSTED>20270106', '<TRNAMT>-200.00', '<FITID>A2', '<MEMO>APLICACAO COFRINHO', '</STMTTRN>',
    '</BANKTRANLIST>', '</OFX>'];
  const colar = () => pl.escrever("'Importar'!A2:A" + (ofx.length + 1), ofx.map((l) => [l]));
  colar();
  let r = passar(pl, null);
  assert.strictEqual(movimentos(pl).length, 0);
  r = passar(pl, r.estado);
  const xs = movimentos(pl);
  assert.strictEqual(xs.length, 2);
  assert.deepStrictEqual(xs.map((x) => x.situacao), [M.SITUACAO.OK, M.SITUACAO.DETALHE]);
  assert.match(String(celula(pl, P.ABA.IMP, 1, 1)), /2 linhas novas/);
  assert.strictEqual(pl.ler(P.ABA.IMP).length, 1, 'texto colado apagado');
  colar();
  r = passar(pl, r.estado);
  r = passar(pl, r.estado);
  assert.strictEqual(movimentos(pl).length, 2);
  assert.match(String(celula(pl, P.ABA.IMP, 1, 1)), /2 já existiam/);
});

test('extrato cortado: nada importado, aviso na aba', () => {
  const pl = nova();
  pl.escrever("'Importar'!A2:A3", [['<OFX>'], ['<STMTTRN><TRNAMT>-1.00']]);
  let r = passar(pl, null);
  r = passar(pl, r.estado);
  assert.strictEqual(movimentos(pl).length, 0);
  assert.match(String(celula(pl, P.ABA.IMP, 1, 1)), /cortado/);
});

test('entrada no limite: alerta uma vez; dias sem juros perto do fim avisam', () => {
  const pl = nova((abas) => { abas[P.ABA.AJ][2][11] = 3; });
  const lim = entrada('Assistente do Limite da Conta', 'Você entrou no Limite da Conta.', '2027-01-08T10:00:00-03:00');
  let r = passar(pl, null, [lim]);
  assert.deepStrictEqual(r.alertas.map((a) => a.tipo), ['limite', 'dias_sem_juros']);
  assert.strictEqual(P.diasNoLimite(r.estado.periodosLimite, AGORA), 3);
  r = passar(pl, r.estado, [entrada('Assistente do Limite da Conta', 'Você entrou no Limite da Conta.')]);
  assert.ok(!r.alertas.some((a) => a.tipo === 'limite'), 'já estava no limite');
});

test('cartão novo entra em Ajustes; renomeado, o meio das linhas muda junto', () => {
  const pl = nova();
  let r = passar(pl, null, [entrada('Compra aprovada', 'Compra de R$ 80,00 aprovada no cartão final #a1b2, em LOJA EXEMPLO.')]);
  assert.strictEqual(movimentos(pl)[0].meio, 'Cartão #a1b2');
  const aj = P.lerAjustes(pl.ler(P.ABA.AJ));
  assert.deepStrictEqual(aj.cartoes.map((c) => [c.nome, c.apelidos]), [['#a1b2', ['#a1b2']]]);
  assert.ok(P.lerConferencia(pl.ler(P.ABA.CONF)).itens.some((i) => i.nome === 'Cartão #a1b2 (limite usado)'));
  pl.escrever("'Ajustes'!F2", [['Principal']]);
  r = passar(pl, r.estado);
  assert.strictEqual(movimentos(pl)[0].meio, 'Cartão Principal');
  assert.ok(P.lerConferencia(pl.ler(P.ABA.CONF)).itens.some((i) => i.nome === 'Cartão Principal (limite usado)'));
});

test('estorno de parcelada cancela as parcelas que não venceram e devolve só o já cobrado', () => {
  const pl = nova((abas) => { abas[P.ABA.AJ][1].splice(5, 4, 'Principal', '#a1b2', 25, 5); });
  const compra = entrada('Compra aprovada', 'Compra de R$ 300,00 em 3x aprovada no cartão final #a1b2, em LOJA EXEMPLO.', '2026-12-10T10:00:00-03:00');
  let r = passar(pl, null, [compra]);
  const est = entrada('Estorno', 'Estorno de R$ 300,00 no cartão final #a1b2, em LOJA EXEMPLO.', '2027-01-08T10:00:00-03:00');
  r = passar(pl, r.estado, [est]);
  const xs = movimentos(pl);
  assert.deepStrictEqual(xs.filter((x) => x.parcela).map((x) => x.situacao), ['OK', 'Cancelada', 'Cancelada']);
  const e = xs.find((x) => x.tipo === M.TIPO.ENTRADA);
  assert.strictEqual(e.valor, 10000);
  assert.strictEqual(M.saldosPorMeio(xs)['Cartão Principal'], 0);
});

test('Painel mostra o mês com o reembolso descontado da categoria de origem', () => {
  const pl = nova();
  let r = passar(pl, null, [pix('60,00', 'MOTORISTA EXEMPLO'), entrada('Pix recebido', 'Você recebeu R$ 20,00 de AMIGO EXEMPLO.')]);
  const [saida, ent] = movimentos(pl);
  escolher(pl, saida.id, 'Transporte');
  escolher(pl, ent.id, 'Reembolso');
  const c = P.lerConferencia(pl.ler(P.ABA.CONF));
  const i = c.lista.findIndex((l) => l.id === ent.id);
  pl.escrever(P.faixa(P.ABA.CONF, c.mapa['Reembolso de'] + 1, c.linhaCab + 1 + i, c.mapa['Reembolso de'] + 1, c.linhaCab + 1 + i), [['Transporte']]);
  r = passar(pl, r.estado);
  r = passar(pl, r.estado);
  const painel = pl.ler(P.ABA.PAINEL);
  const achar = (rotulo) => (painel.find((l) => l[0] === rotulo) || [])[1];
  assert.strictEqual(achar('  Transporte'), 40);
  assert.strictEqual(achar('Entradas'), 0);
});

test('a passada deixa a parcela de depois do próximo Salário fora do mês atual, na coluna Mês e no resumo do app', () => {
  const pl = nova((abas) => { abas[P.ABA.AJ][1].splice(5, 4, 'Principal', '#a1b2', 25, 9); });
  let r = passar(pl, null, [entrada('Pix recebido', 'Você recebeu R$ 3.500,00 de EMPRESA EXEMPLO.', '2027-01-07T10:00:00-03:00'),
    entrada('Compra aprovada', 'Compra de R$ 300,00 em 3x aprovada no cartão final #a1b2, em LOJA EXEMPLO.', '2027-01-08T10:00:00-03:00')]);
  escolher(pl, movimentos(pl).find((x) => x.valor > 0).id, 'Salário');
  r = passar(pl, r.estado);
  assert.deepStrictEqual(movimentos(pl).filter((x) => x.parcela).map((x) => x.mes), ['2027-02', '2027-03', '2027-04']);
  const app = JSON.parse(r.resumoApp);
  assert.strictEqual(app.meses[0].mes, '2027-01');
  assert.strictEqual(app.meses[0].gastei, 0);
});
