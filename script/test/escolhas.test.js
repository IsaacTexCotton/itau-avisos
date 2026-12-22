'use strict';
// Escolhas de categoria feitas no app (script 0.10.0, decisão D15) e linhas do extrato (0.11.0). Exemplos inventados.
const test = require('node:test');
const assert = require('node:assert');
const fs = require('node:fs');
const path = require('node:path');
const P = require('../src/Planilha.js');
const M = require('../src/Movimentos.js');
const { CHAVE } = require('./exemplos.js');
const { ambiente, AGORA: AGORA_AMB } = require('./ambiente.js');
const { criarPlanilhaFalsa } = require('./planilhaFalsa.js');

const AGORA = Date.parse('2027-01-10T15:00:00-03:00');
const CATS = ['Mercado', 'Restaurante', 'Transporte', 'Casa', 'Saúde', 'Lazer', 'Assinaturas', 'Compras', 'Outros'];
let seq = 0;
const novoId = () => (String(++seq).padStart(4, '0') + 'e'.repeat(60));
const curto = (id) => id.substr(0, 32);
const entrada = (t, x, h) => ({ i: novoId(), h: h || '2027-01-10T14:30:00-03:00', t, x });
const pix = (valor, nome, h) => entrada('Feito. Pix enviado', 'Você enviou R$ ' + valor + ' para ' + nome + '.', h);
const pixRecebido = (valor, nome, h) => entrada('Pix recebido', 'Você recebeu R$ ' + valor + ' de ' + nome + '.', h);
const compra = (valor, loja, h, extra) => entrada('Compra aprovada', 'Compra de R$ ' + valor + ' aprovada no cartão final #a3f9' + (extra || '') + ', em ' + loja + '.', h);

const nova = (ajustar) => { const abas = P.valoresIniciais(); if (ajustar) ajustar(abas); return criarPlanilhaFalsa(abas); };
const dados = (pl) => ({ mov: pl.ler(P.ABA.MOV), conf: pl.ler(P.ABA.CONF), imp: pl.ler(P.ABA.IMP), aj: pl.ler(P.ABA.AJ) });
const esc = (id, c, extra) => Object.assign({ i: curto(id), c, r: '', s: 'saida', t: Math.floor(AGORA / 60000) }, extra);
function passar(pl, estado, fila, escolhas, agora, categorias) {
  const r = P.passadaPura(dados(pl), estado, fila || [], agora || AGORA, { escolhas: escolhas || [], categorias: categorias || CATS });
  assert.strictEqual(r.ok, true);
  pl.aplicar(r);
  return r;
}
const movs = (pl) => P.lerMovimentos(pl.ler(P.ABA.MOV)).movs;
const mov = (pl, id) => movs(pl).find((x) => x.id === curto(id));
const naLista = (pl) => P.lerConferencia(pl.ler(P.ABA.CONF)).lista.map((l) => l.id);

test('escolha do app vale na mesma passada do aviso e tira o item da lista A classificar', () => {
  const pl = nova();
  const e = compra('45,90', 'PADARIA EXEMPLO');
  const r = passar(pl, null, [e], [esc(e.i, 'Mercado')]);
  assert.deepStrictEqual(r.escolhasFeitas, [curto(e.i)]);
  assert.strictEqual(mov(pl, e.i).categoria, 'Mercado');
  assert.strictEqual(mov(pl, e.i).valor, -4590);
  assert.deepStrictEqual(naLista(pl), []);
});

test('corrigir e devolver: a última escolha vale, e devolver deixa como o aviso chegou', () => {
  const pl = nova();
  const e = pix('30,00', 'PESSOA EXEMPLO');
  let r = passar(pl, null, [e]);
  const original = mov(pl, e.i);
  for (const c of ['Lazer', M.CAT_PASSAGEM, M.CAT_IGNORAR, 'Casa', M.CAT_PASSAGEM]) {
    r = passar(pl, r.estado, [], [esc(e.i, c)]);
    assert.strictEqual(mov(pl, e.i).categoria, c);
  }
  assert.strictEqual(mov(pl, e.i).tipo, M.TIPO.PASSAGEM);
  r = passar(pl, r.estado, [], [esc(e.i, '')]);
  const x = mov(pl, e.i);
  assert.deepStrictEqual([x.tipo, x.valor, x.categoria, x.situacao, x.ligadoA], [original.tipo, original.valor, '', 'OK', '']);
  assert.deepStrictEqual(naLista(pl), [curto(e.i)]);
});

test('passagem: o par nasce, é cancelado quando deixa de ser passagem e volta sem repetir linha', () => {
  const pl = nova();
  const e = pix('100,00', 'OUTRO BANCO');
  let r = passar(pl, null, [e], [esc(e.i, M.CAT_PASSAGEM)]);
  const par = () => movs(pl).filter((x) => x.id === curto(e.i) + ':p');
  assert.strictEqual(par().length, 1);
  assert.strictEqual(par()[0].valor, 10000);
  r = passar(pl, r.estado, [], [esc(e.i, 'Outros')]);
  assert.strictEqual(par()[0].situacao, 'Cancelada');
  r = passar(pl, r.estado, [], [esc(e.i, M.CAT_PASSAGEM)]);
  assert.strictEqual(par().length, 1);
  assert.strictEqual(par()[0].situacao, 'OK');
  const s = M.saldosPorMeio(movs(pl));
  assert.strictEqual(s.Conta, -10000);
  assert.strictEqual(s[M.MEIO_FORA], 10000);
});

test('Pix recebido de "Meus nomes" (já nasce passagem) pode virar entrada na conta', () => {
  const pl = nova((abas) => { abas[P.ABA.AJ][1][2] = 'EU MESMO'; });
  const e = pixRecebido('80,00', 'EU MESMO');
  let r = passar(pl, null, [e]);
  assert.strictEqual(mov(pl, e.i).tipo, M.TIPO.PASSAGEM);
  r = passar(pl, r.estado, [], [esc(e.i, 'Outras entradas', { s: 'entrada' })]);
  const x = mov(pl, e.i);
  assert.deepStrictEqual([x.tipo, x.meio, x.valor, x.categoria], [M.TIPO.ENTRADA, 'Conta', 8000, 'Outras entradas']);
  assert.strictEqual(M.saldosPorMeio(movs(pl)).Conta, 8000);
});

test('compra parcelada: a escolha vale para todas as parcelas', () => {
  const pl = nova();
  const e = compra('300,00', 'LOJA EXEMPLO', null, ' em 3x de R$ 100,00');
  passar(pl, null, [e], [esc(e.i, 'Compras')]);
  const todas = movs(pl);
  assert.strictEqual(todas.length, 3);
  assert.ok(todas.every((x) => x.categoria === 'Compras' && x.situacao === 'OK'));
});

test('estorno sem categoria segue a compra; depois disso, a dele só muda quando o app manda', () => {
  const pl = nova();
  const c = compra('50,00', 'LOJA EXEMPLO', '2027-01-08T10:00:00-03:00');
  const est = entrada('Estorno', 'Estorno de compra de R$ 50,00 no cartão final #a3f9, em LOJA EXEMPLO.', '2027-01-09T10:00:00-03:00');
  let r = passar(pl, null, [c, est]);
  assert.strictEqual(mov(pl, est.i).ligadoA, curto(c.i));
  r = passar(pl, r.estado, [], [esc(c.i, 'Compras')]);
  assert.strictEqual(mov(pl, est.i).categoria, 'Compras');
  r = passar(pl, r.estado, [], [esc(c.i, 'Lazer'), esc(est.i, 'Lazer', { s: 'entrada' })]);
  assert.strictEqual(mov(pl, est.i).categoria, 'Lazer');
  assert.strictEqual(mov(pl, est.i).valor, 5000);
  r = passar(pl, r.estado, [], [esc(est.i, 'Casa', { s: 'entrada' })]);
  r = passar(pl, r.estado, [], [esc(c.i, 'Mercado')]);
  assert.strictEqual(mov(pl, est.i).categoria, 'Casa');
});

// ---------- achados da revisão independente de 22/12/2026 ----------

const totais = (pl) => P.somarMes(movs(pl), '2027-01', P.lerAjustes(pl.ler(P.ABA.AJ)));
const estornoDe = (valor, cartao) => entrada('Estorno', 'Estorno de compra de R$ ' + valor + (cartao === false ? '' : ' no cartão final #a3f9') + ', em LOJA EXEMPLO.', '2027-01-09T10:00:00-03:00');

test('estorno que o script não soube ler desconta, porque o app diz que entrou', () => {
  const pl = nova();
  const e = estornoDe('50,00', false);
  passar(pl, null, [e], [esc(e.i, 'Compras', { s: 'entrada' })]);
  assert.deepStrictEqual([mov(pl, e.i).tipo, mov(pl, e.i).valor], [M.TIPO.ENTRADA, 5000]);
});

test('aviso sem sinal que o Isaac disse que entrou: "É meu" soma na conta', () => {
  const pl = nova();
  const e = entrada('Movimentação', 'Movimentação de R$ 70,00 na sua conta.');
  passar(pl, null, [e], [esc(e.i, M.CAT_PASSAGEM, { s: 'entrada' })]);
  assert.strictEqual(M.saldosPorMeio(movs(pl)).Conta, 7000);
});

test('compra e estorno em "É meu", e depois em Lazer: nada sobra na categoria antiga', () => {
  const pl = nova();
  const c = compra('50,00', 'LOJA EXEMPLO', '2027-01-08T10:00:00-03:00');
  const e = estornoDe('50,00');
  const os2 = (cat) => [esc(c.i, cat), esc(e.i, cat, { s: 'entrada' })];
  let r = passar(pl, null, [c, e], os2('Casa'));
  for (const cat of [M.CAT_PASSAGEM, 'Lazer', M.CAT_IGNORAR, 'Lazer']) r = passar(pl, r.estado, [], os2(cat));
  assert.deepStrictEqual([mov(pl, c.i), mov(pl, e.i)].map((x) => [x.tipo, x.valor, x.categoria, x.situacao]),
    [[M.TIPO.SAIDA, -5000, 'Lazer', 'OK'], [M.TIPO.ENTRADA, 5000, 'Lazer', 'OK']]);
  assert.ok(!Object.values(totais(pl).saidas || {}).some((v) => v !== 0), JSON.stringify(totais(pl)));
});

test('compra ignorada e depois estornada: o app manda Ignorar para os dois e nada sobra nas contas', () => {
  const pl = nova();
  const c = compra('50,00', 'LOJA EXEMPLO', '2027-01-08T10:00:00-03:00');
  let r = passar(pl, null, [c], [esc(c.i, M.CAT_IGNORAR)]);
  const e = estornoDe('50,00');
  r = passar(pl, r.estado, [e], [esc(e.i, M.CAT_IGNORAR, { s: 'entrada' })]);
  assert.strictEqual(mov(pl, e.i).situacao, 'Ignorado');
  assert.deepStrictEqual(naLista(pl), []);
});

test('parcela cancelada pelo estorno nunca volta às contas, nem com Ignorar e desfazer', () => {
  const pl = nova();
  const c = compra('300,00', 'LOJA EXEMPLO', '2027-01-08T10:00:00-03:00', ' em 3x de R$ 100,00');
  const e = estornoDe('300,00');
  let r = passar(pl, null, [c, e], [esc(c.i, 'Compras')]);
  const canceladas = () => movs(pl).filter((x) => x.situacao === 'Cancelada').map((x) => x.id);
  const antes = canceladas();
  assert.ok(antes.length > 0);
  for (const cat of [M.CAT_IGNORAR, 'Compras', '']) r = passar(pl, r.estado, [], [esc(c.i, cat)]);
  assert.deepStrictEqual(canceladas(), antes);
});

test('pedidos que chegam trocados: fica a escolha mais nova do celular', () => {
  const amb = ambiente();
  amb.ctx.criarPlanilha();
  const id = novoId();
  amb.post(pedido([umaEscolha(id, { categoria: 'Lazer', vez: 9 })]));
  assert.deepStrictEqual(amb.post(pedido([umaEscolha(id, { vez: 8 })])).recebidas, [id]);
  assert.deepStrictEqual(JSON.parse(amb.props.ESCOLHAS_0).map((e) => e.c), ['Lazer']);
  amb.post(pedido([umaEscolha(id, { vez: 10 })]));
  assert.deepStrictEqual(JSON.parse(amb.props.ESCOLHAS_0).map((e) => e.c), ['Mercado']);
});

test('aviso que não diz se entrou ou saiu: a categoria decide o sinal, e trocar de ideia troca o sinal', () => {
  const pl = nova();
  const e = entrada('Movimentação', 'Movimentação de R$ 70,00 na sua conta.');
  let r = passar(pl, null, [e], [esc(e.i, 'Casa', { s: 'nenhum' })]);
  assert.deepStrictEqual([mov(pl, e.i).tipo, mov(pl, e.i).valor], [M.TIPO.SAIDA, -7000]);
  r = passar(pl, r.estado, [], [esc(e.i, 'Salário', { s: 'nenhum' })]);
  assert.deepStrictEqual([mov(pl, e.i).tipo, mov(pl, e.i).valor], [M.TIPO.ENTRADA, 7000]);
});

test('Salário escolhido no app abre o mês', () => {
  const pl = nova();
  const s = pixRecebido('2.900,00', 'EMPRESA EXEMPLO', '2027-01-07T09:00:00-03:00');
  const g = pix('10,00', 'LOJA EXEMPLO', '2027-01-06T09:00:00-03:00');
  passar(pl, null, [s, g], [esc(s.i, 'Salário', { s: 'entrada' })]);
  assert.strictEqual(mov(pl, s.i).mes, '2027-01');
  assert.strictEqual(mov(pl, g.i).mes, '2026-12');
});

test('Reembolso desconta da categoria escolhida', () => {
  const pl = nova();
  const c = compra('90,00', 'BAR EXEMPLO');
  const p = pixRecebido('45,00', 'AMIGO EXEMPLO');
  passar(pl, null, [c, p], [esc(c.i, 'Restaurante'), esc(p.i, 'Reembolso', { r: 'Restaurante', s: 'entrada' })]);
  const aj = P.lerAjustes(pl.ler(P.ABA.AJ));
  const m = P.somarMes(movs(pl), '2027-01', aj);
  assert.strictEqual(m.saidas.Restaurante, 4500);
  assert.strictEqual(m.entradas, 0);
});

test('Histórico (antes da primeira conferência): ignorar e voltar não traz a linha para o saldo', () => {
  const pl = nova();
  const e = pix('30,00', 'LOJA EXEMPLO', '2027-01-02T10:00:00-03:00');
  const estado = Object.assign(P.estadoNovo(), { ponto: AGORA - 3 * 86400000, conferencias: [{ dataMs: AGORA - 3 * 86400000, meios: ['Conta'] }] });
  let r = passar(pl, estado, [e], [esc(e.i, M.CAT_IGNORAR)]);
  assert.strictEqual(mov(pl, e.i).situacao, 'Ignorado');
  r = passar(pl, r.estado, [], [esc(e.i, 'Lazer')]);
  assert.strictEqual(mov(pl, e.i).situacao, 'Histórico');
  assert.strictEqual(mov(pl, e.i).categoria, 'Lazer');
});

test('categoria que a planilha não tem é acrescentada a Ajustes uma vez; acento e maiúscula não criam outra', () => {
  const pl = nova((abas) => { abas[P.ABA.AJ].forEach((l, i) => { if (l[0] === 'Compras') l[0] = ''; if (l[0] === 'Saúde') l[0] = 'saude'; if (i === 0) l[0] = 'Categorias de saída'; }); });
  const e = compra('45,90', 'LOJA EXEMPLO'), f = compra('10,00', 'FARMACIA EXEMPLO');
  const r = passar(pl, null, [e, f], [esc(e.i, 'Compras'), esc(f.i, 'Saúde')]);
  const coluna = () => pl.ler(P.ABA.AJ).slice(1).map((l) => l[0]).filter(Boolean);
  assert.strictEqual(coluna().filter((c) => c === 'Compras').length, 1);
  assert.ok(!coluna().includes('Saúde'));
  assert.strictEqual(mov(pl, e.i).categoria, 'Compras');
  assert.strictEqual(mov(pl, f.i).categoria, 'saude');
  const antes = JSON.stringify(coluna());
  passar(pl, r.estado, [], []);
  assert.strictEqual(JSON.stringify(coluna()), antes);
  assert.ok(coluna().includes('Outros'), 'nenhuma categoria foi tapada');
});

test('escolha de um aviso que ainda não chegou espera; depois de dois dias sai da fila', () => {
  const pl = nova();
  const e = pix('30,00', 'LOJA EXEMPLO');
  let r = passar(pl, null, [], [esc(e.i, 'Lazer')]);
  assert.deepStrictEqual(r.escolhasFeitas, []);
  r = passar(pl, r.estado, [], [esc(e.i, 'Lazer')], AGORA + 3 * 86400000);
  assert.deepStrictEqual(r.escolhasFeitas, [curto(e.i)]);
  assert.strictEqual(movs(pl).length, 0);
});

test('o app ganha do que está digitado na Conferência para o mesmo item', () => {
  const pl = nova();
  const e = pix('30,00', 'LOJA EXEMPLO');
  let r = passar(pl, null, [e]);
  const c = P.lerConferencia(pl.ler(P.ABA.CONF));
  pl.escrever(P.faixa(P.ABA.CONF, c.mapa.Categoria + 1, c.linhaCab + 1, c.mapa.Categoria + 1, c.linhaCab + 1), [['Casa']]);
  r = passar(pl, r.estado, [], [esc(e.i, 'Lazer')]);
  assert.strictEqual(mov(pl, e.i).categoria, 'Lazer');
  r = passar(pl, r.estado, [], []);
  assert.strictEqual(mov(pl, e.i).categoria, 'Lazer');
});

test('salário lançado no app vira movimento uma vez só, e ignorar o tira das contas', () => {
  const pl = nova();
  const id = novoId();
  const l = { v: 290000, h: '2027-01-07T12:00:00-03:00', d: 'Salário lançado no app' };
  let r = passar(pl, null, [], [esc(id, 'Salário', { s: 'nenhum', l })]);
  r = passar(pl, r.estado, [], [esc(id, 'Salário', { s: 'nenhum', l })]);
  assert.strictEqual(movs(pl).length, 1);
  assert.deepStrictEqual([mov(pl, id).tipo, mov(pl, id).valor, mov(pl, id).fonte], [M.TIPO.ENTRADA, 290000, 'Manual']);
  passar(pl, r.estado, [], [esc(id, M.CAT_IGNORAR, { s: 'nenhum', l })]);
  assert.strictEqual(mov(pl, id).situacao, 'Ignorado');
});

/* ---------- linha do extrato em PDF (script 0.11.0) ---------- */

const doExtrato = (v, h, d) => ({ v, h, d: d || 'Compra no débito', o: 'extrato' });

test('linha do extrato entra uma vez, com fonte Extrato e o sinal certo, mesmo sem categoria', () => {
  const pl = nova();
  const id = novoId();
  const e = esc(id, '', { l: doExtrato(1000, '2026-12-05T12:00:00-03:00') });
  let r = passar(pl, null, [], [e]);
  assert.deepStrictEqual([mov(pl, id).tipo, mov(pl, id).valor, mov(pl, id).fonte, mov(pl, id).categoria], [M.TIPO.SAIDA, -1000, 'Extrato', '']);
  r = passar(pl, r.estado, [], [esc(id, 'Mercado', { l: e.l })]);
  assert.strictEqual(movs(pl).length, 1);
  assert.strictEqual(mov(pl, id).categoria, 'Mercado');
});

test('linha do extrato num período já conferido não muda o saldo: a compensação tem o sinal contrário ao do gasto', () => {
  const pl = nova();
  const ponto = AGORA - 9 * 86400000;
  const conferencias = [{ dataMs: ponto, meios: ['Conta'] }, { dataMs: AGORA - 86400000, meios: ['Conta'] }];
  const id = novoId();
  passar(pl, Object.assign(P.estadoNovo(), { ponto, conferencias }), [], [esc(id, 'Mercado', { l: doExtrato(1000, '2027-01-05T12:00:00-03:00') })]);
  assert.strictEqual(M.saldosPorMeio(movs(pl)).Conta, 0);
});

test('linha do extrato de antes da primeira conferência é Histórico', () => {
  const pl = nova();
  const ponto = AGORA - 9 * 86400000;
  const id = novoId();
  passar(pl, Object.assign(P.estadoNovo(), { ponto, conferencias: [{ dataMs: ponto, meios: ['Conta'] }] }), [],
    [esc(id, 'Mercado', { l: doExtrato(1000, '2026-12-05T12:00:00-03:00') })]);
  assert.strictEqual(mov(pl, id).situacao, 'Histórico');
});

test('a origem do extrato chega pelo pedido e só "extrato" é aceita', () => {
  const amb = ambiente();
  amb.ctx.criarPlanilha();
  const id = novoId();
  const lancar = { centavos: 1000, hora: '2026-12-05T12:00:00-03:00', descricao: 'Compra no débito', origem: 'extrato' };
  assert.strictEqual(amb.post(pedido([umaEscolha(id, { lancar })])).ok, true);
  assert.strictEqual([].concat(...[0, 1, 2, 3].map((k) => JSON.parse(amb.props['ESCOLHAS_' + k] || '[]')))[0].l.o, 'extrato');
  assert.strictEqual(amb.post(pedido([umaEscolha(id, { lancar: Object.assign({}, lancar, { origem: 'x' }) })])).ok, false);
});

test('sem o app no comando, a passada continua como era (nem mexe nos avisos de teste)', () => {
  const pl = nova();
  const t = { i: 'teste0' + 'a'.repeat(32), h: '2027-01-10T14:30:00-03:00', t: 'Feito. Pix enviado', x: 'Você enviou R$ 12,34 para LOJA TESTE.' };
  const r = P.passadaPura(dados(pl), null, [t], AGORA);
  pl.aplicar(r);
  assert.strictEqual(movs(pl)[0].situacao, 'OK');
  passar(pl, r.estado, [], []);
  assert.strictEqual(movs(pl)[0].situacao, 'Ignorado');
  assert.deepStrictEqual(naLista(pl), []);
});

// ---------- o pedido, pelo doPost ----------

const pedido = (escolhas, extra) => Object.assign({ formato_escolhas: 1, chave: CHAVE, categorias: CATS, escolhas }, extra);
const umaEscolha = (id, extra) => Object.assign({ id, categoria: 'Mercado', reembolso_de: '', sinal: 'saida', vez: 1 }, extra);

test('doPost guarda a escolha, a passada aplica e a fila esvazia', () => {
  const amb = ambiente();
  amb.ctx.criarPlanilha();
  const id = novoId();
  amb.post(Object.assign(require('./exemplos.js').envioExemplo(), {}));
  const aviso = require('./exemplos.js').envioExemplo().avisos[0];
  const r = amb.post(pedido([umaEscolha(aviso.id), umaEscolha(id)]));
  assert.deepStrictEqual(r, { ok: true, formato_escolhas: 1, recebidas: [aviso.id, id] });
  amb.ctx.processar();
  const pl = amb.sheets.planilhas[amb.props.PLANILHA_ID];
  assert.strictEqual(mov(pl, aviso.id).categoria, 'Mercado');
  const resta = [0, 1, 2, 3].flatMap((k) => JSON.parse(amb.props['ESCOLHAS_' + k] || '[]'));
  assert.deepStrictEqual(resta.map((e) => e.i), [curto(id)], 'só a que espera o aviso fica');
});

test('escolha repetida do mesmo aviso substitui a que esperava', () => {
  const amb = ambiente();
  amb.ctx.criarPlanilha();
  const id = novoId();
  amb.post(pedido([umaEscolha(id)]));
  amb.post(pedido([umaEscolha(id, { categoria: 'Lazer' })]));
  const f = JSON.parse(amb.props.ESCOLHAS_0);
  assert.deepStrictEqual(f.map((e) => e.c), ['Lazer']);
});

test('pedidos ruins são recusados inteiros e não guardam nada', () => {
  const amb = ambiente();
  amb.ctx.criarPlanilha();
  const antes = JSON.stringify(amb.props);
  const id = novoId();
  const invalido = { ok: false, erro: 'formato_invalido' };
  assert.deepStrictEqual(amb.post(pedido([umaEscolha(id)], { chave: 'errada' })), { ok: false, erro: 'chave_invalida' });
  assert.deepStrictEqual(amb.post(pedido([umaEscolha(id)], { formato_escolhas: 2 })), invalido);
  assert.deepStrictEqual(amb.post(pedido([umaEscolha('curto')])), invalido);
  assert.deepStrictEqual(amb.post(pedido([umaEscolha(id, { categoria: 'Não existe' })])), invalido);
  assert.deepStrictEqual(amb.post(pedido([umaEscolha(id, { categoria: 'Reembolso', reembolso_de: '' })])), invalido);
  assert.deepStrictEqual(amb.post(pedido([umaEscolha(id, { sinal: 'x' })])), invalido);
  assert.deepStrictEqual(amb.post(pedido([umaEscolha(id, { vez: '1' })])), invalido);
  assert.deepStrictEqual(amb.post(pedido([umaEscolha(id, { lancar: { centavos: 0, hora: '2027-01-07T12:00:00-03:00', descricao: '' } })])), invalido);
  assert.deepStrictEqual(amb.post(pedido([umaEscolha(id)], { categorias: [] })), invalido);
  assert.deepStrictEqual(amb.post(pedido([umaEscolha(id)], { categorias: ['a\nb'] })), invalido);
  assert.deepStrictEqual(amb.post(pedido(Array.from({ length: 51 }, () => umaEscolha(novoId())))), { ok: false, erro: 'lote_grande' });
  assert.strictEqual(JSON.stringify(amb.props), antes);
});

test('sem planilha, ocupado e fila cheia têm erro próprio; nada conta como contato do celular', () => {
  assert.deepStrictEqual(ambiente().post(pedido([umaEscolha(novoId())])), { ok: false, erro: 'sem_planilha' });
  const amb = ambiente();
  amb.ctx.criarPlanilha();
  amb.trava.ocupada = true;
  assert.deepStrictEqual(amb.post(pedido([umaEscolha(novoId())])), { ok: false, erro: 'ocupado' });
  amb.trava.ocupada = false;
  let r = { ok: true };
  for (let i = 0; i < 40 && r.ok; i++) r = amb.post(pedido(Array.from({ length: 50 }, () => umaEscolha(novoId()))));
  assert.deepStrictEqual(r, { ok: false, erro: 'fila_cheia' });
  assert.ok(Object.keys(amb.props).filter((k) => k.startsWith('ESCOLHAS_')).every((k) => Buffer.byteLength(amb.props[k]) < 9000));
  assert.strictEqual(amb.props.ULTIMO_CONTATO, undefined);
  assert.strictEqual(amb.inseridos.length, 0);
});

test('o exemplo comum aos dois lados é aceito', () => {
  const amb = ambiente();
  amb.ctx.criarPlanilha();
  const corpo = JSON.parse(fs.readFileSync(path.join(__dirname, '../../exemplos/escolhas-app.json'), 'utf8'));
  corpo.chave = CHAVE;
  assert.strictEqual(amb.post(corpo).ok, true);
});
