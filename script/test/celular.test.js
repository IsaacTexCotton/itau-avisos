'use strict';
// Abas do celular (script 0.7.0): Lançar (formulário), Resumo (uma tela) e Recentes (cinco colunas).
// Exemplos inventados: nenhum nome, valor ou documento real.
const test = require('node:test');
const assert = require('node:assert');
const P = require('../src/Planilha.js');
const M = require('../src/Movimentos.js');
const { criarPlanilhaFalsa } = require('./planilhaFalsa.js');
const { ambiente, AGORA } = require('./ambiente.js');

const ms = (iso) => Date.parse(iso);
const HOJE = ms('2027-01-10T15:00:00-03:00');
const ABAS = { lancar: true, resumo: true, recentes: true };
let seq = 0;
const novoId = () => (String(++seq).padStart(4, '0') + 'd'.repeat(60));

function nova() { return criarPlanilhaFalsa(P.valoresIniciais()); }
function dados(pl, abas) {
  return { mov: pl.ler(P.ABA.MOV), conf: pl.ler(P.ABA.CONF), imp: pl.ler(P.ABA.IMP), aj: pl.ler(P.ABA.AJ),
    abas: abas === undefined ? ABAS : abas, lancar: pl.ler(P.ABA.LANCAR) };
}
function passar(pl, estado, fila, agora, abas) {
  const r = P.passadaPura(dados(pl, abas), estado, fila || [], agora || HOJE);
  assert.ok(r.ok, JSON.stringify(r));
  pl.aplicar(r);
  Object.assign(estado, r.estado); // a passada trabalha numa cópia: o estado novo volta como no gatilho
  return r;
}
function lancar(pl, campos, marcar = true) {
  const l = P.lerLancar(pl.ler(P.ABA.LANCAR));
  const poe = (k, v) => pl.escrever(P.faixa(P.ABA.LANCAR, 2, l.linhas[k], 2, l.linhas[k]), [[v]]);
  Object.keys(campos).forEach((k) => poe(k, campos[k]));
  if (marcar) poe('botao', true);
}
const campo = (pl, k) => P.lerLancar(pl.ler(P.ABA.LANCAR)).campos[k];
const status = (pl) => pl.abas[P.ABA.LANCAR][0][1];
const movs = (pl) => P.lerMovimentos(pl.ler(P.ABA.MOV)).movs;
const aj = (extra) => Object.assign({ categoriasSaida: M.CATEGORIAS_SAIDA_PADRAO.slice(), categoriasEntrada: M.CATEGORIAS_ENTRADA_PADRAO.slice(), cartoes: [{ nome: 'Roxo' }] }, extra);

/* ---------- A. Lançar ---------- */

test('valor digitado: vírgula, ponto de centavos, milhar e número; o resto é recusado', () => {
  const c = P.centavosDigitados;
  assert.strictEqual(c('12,50'), 1250);
  assert.strictEqual(c('12.50'), 1250);
  assert.strictEqual(c('R$ 1.234,56'), 123456);
  assert.strictEqual(c('7'), 700);
  assert.strictEqual(c(12.5), 1250);
  assert.strictEqual(c('1.234'), 123400);
  assert.strictEqual(c('abc'), 0);
  assert.strictEqual(c(''), 0);
  assert.strictEqual(c('12,345'), 0);
});

test('lancarManual: saída tira, entrada põe, meio e categoria vêm da lista, data vazia é agora', () => {
  const a = aj();
  const s = P.lancarManual({ valor: '12,50', desc: 'Feira', cat: 'Mercado', meio: '', data: '' }, a, HOJE, 1);
  assert.strictEqual(s.mov.valor, -1250);
  assert.strictEqual(s.mov.tipo, M.TIPO.SAIDA);
  assert.strictEqual(s.mov.meio, M.MEIO_CONTA);
  assert.strictEqual(s.mov.fonte, M.FONTE.MANUAL);
  assert.strictEqual(s.mov.dataMs, HOJE);
  const e = P.lancarManual({ valor: 100, desc: '', cat: 'Salário', meio: 'Dinheiro', data: '' }, a, HOJE, 2);
  assert.strictEqual(e.mov.valor, 10000);
  assert.strictEqual(e.mov.tipo, M.TIPO.ENTRADA);
  assert.notStrictEqual(s.mov.id, e.mov.id);
  const cartao = P.lancarManual({ valor: '5', cat: 'Lazer', meio: 'Cartão Roxo' }, a, HOJE, 3);
  assert.strictEqual(cartao.mov.meio, 'Cartão Roxo');
  assert.strictEqual(cartao.mov.valor, -500);
  const dia = P.lancarManual({ valor: '5', cat: 'Lazer', data: '08/01/2027' }, a, HOJE, 4);
  assert.strictEqual(dia.mov.dataMs, M.meioDiaBrasil(2027, 1, 8));
});

test('lancarManual recusa o que não dá para entender, com a razão em português', () => {
  const a = aj();
  const erro = (c) => P.lancarManual(c, a, HOJE, 1).erro;
  assert.match(erro({ valor: '', cat: 'Mercado' }), /^Valor/);
  assert.match(erro({ valor: '0', cat: 'Mercado' }), /^Valor/);
  assert.match(erro({ valor: '5', cat: '' }), /^Categoria/);
  assert.match(erro({ valor: '5', cat: 'Reembolso' }), /^Categoria/);
  assert.match(erro({ valor: '5', cat: M.CAT_PASSAGEM }), /^Categoria/);
  assert.match(erro({ valor: '5', cat: 'Mercado', meio: 'Cartão Fantasma' }), /^Meio/);
  assert.match(erro({ valor: '5', cat: 'Mercado', data: 'ontem' }), /^Data/);
  assert.match(erro({ valor: '5', cat: 'Mercado', data: '20/02/2027' }), /^Data.*futuro/);
  assert.match(erro({ valor: '5', cat: 'Mercado', data: '11/01/2027' }), /^Data.*futuro/, 'amanhã já é futuro');
  assert.ok(P.lancarManual({ valor: '5', cat: 'Mercado', data: '10/01/2027' }, a, HOJE, 1).mov, 'hoje pode');
});

test('lancarManual esconde número de cartão e documento na descrição', () => {
  const cartao = ['4', '1', '1', '1'].join('') + ' ' + ['1', '1', '1', '1'].join('') + ' ' + ['1', '1', '1', '1'].join('') + ' ' + ['1', '1', '1', '1'].join('');
  const r = P.lancarManual({ valor: '5', cat: 'Mercado', desc: 'compra ' + cartao }, aj(), HOJE, 1);
  assert.ok(!/\d{4} ?\d{4}/.test(r.mov.descricao), r.mov.descricao);
});

test('caixa Lançar marcada: vira linha em Movimentos, limpa o formulário, desmarca e diz o que fez', () => {
  const pl = nova();
  const estado = P.estadoNovo();
  lancar(pl, { valor: '12,50', desc: 'Feira', cat: 'Mercado' });
  const r = passar(pl, estado);
  const [m] = movs(pl);
  assert.strictEqual(movs(pl).length, 1);
  assert.strictEqual(m.valor, -1250);
  assert.strictEqual(m.categoria, 'Mercado');
  assert.strictEqual(m.fonte, 'Manual');
  assert.strictEqual(m.descricao, 'Feira');
  assert.strictEqual(m.mes, '2027-01');
  assert.strictEqual(r.resumo.lancados, 1);
  assert.strictEqual(campo(pl, 'botao'), false);
  ['valor', 'desc', 'cat', 'data'].forEach((k) => assert.ok(campo(pl, k) === '' || campo(pl, k) === undefined, k));
  assert.strictEqual(campo(pl, 'meio'), 'Conta', 'o meio fica para o próximo lançamento');
  assert.match(status(pl), /^Lançado: R\$ 12,50 em Mercado/);
  // Não precisa classificar: já tem categoria.
  assert.deepStrictEqual(P.lerConferencia(pl.ler(P.ABA.CONF)).lista, []);
  // De novo sem marcar: nada muda.
  passar(pl, estado);
  assert.strictEqual(movs(pl).length, 1);
});

test('dois lançamentos seguidos têm identificadores diferentes e entram no saldo da conta', () => {
  const pl = nova();
  const estado = P.estadoNovo();
  lancar(pl, { valor: '10', cat: 'Mercado' });
  passar(pl, estado);
  lancar(pl, { valor: '20', cat: 'Lazer' });
  passar(pl, estado);
  const ids = movs(pl).map((x) => x.id);
  assert.strictEqual(new Set(ids).size, 2);
  assert.strictEqual(M.saldosPorMeio(movs(pl)).Conta, -3000);
});

test('formulário com erro: nada entra, o que foi digitado fica, a caixa desmarca e a mensagem diz o problema', () => {
  const pl = nova();
  const estado = P.estadoNovo();
  lancar(pl, { valor: 'abc', desc: 'Feira', cat: 'Mercado' });
  const r = passar(pl, estado);
  assert.strictEqual(movs(pl).length, 0);
  assert.strictEqual(r.resumo.lancados, 0);
  assert.match(status(pl), /^Não lançado\. Valor/);
  assert.strictEqual(campo(pl, 'botao'), false);
  assert.strictEqual(campo(pl, 'desc'), 'Feira');
  // Corrigiu e marcou de novo.
  lancar(pl, { valor: '9,90' });
  passar(pl, estado);
  assert.strictEqual(movs(pl).length, 1);
});

test('cartão novo em Ajustes entra na lista de meios do formulário', () => {
  const pl = nova();
  const estado = P.estadoNovo();
  let r = passar(pl, estado);
  assert.deepStrictEqual(r.opcoes.meios, ['Conta', 'Dinheiro']);
  pl.escrever(P.faixa(P.ABA.AJ, 6, 2, 6, 2), [['Roxo']]);
  r = passar(pl, estado);
  assert.deepStrictEqual(r.opcoes.meios, ['Conta', 'Dinheiro', 'Cartão Roxo']);
  assert.ok(r.opcoes.lancar.includes('Salário'));
  assert.ok(!r.opcoes.lancar.includes('Reembolso'));
  assert.ok(r.listaFaixa.lancar.cat > 0);
});

test('lançamento manual na conta casa com a mesma linha do extrato em vez de contar duas vezes', () => {
  const pl = nova();
  const estado = P.estadoNovo();
  lancar(pl, { valor: '25,00', desc: 'Padaria', cat: 'Mercado', data: '09/01/2027' });
  passar(pl, estado);
  const x = M.movimento({ id: 'x', dataMs: M.meioDiaBrasil(2027, 1, 9), valor: -2500, fonte: 'Manual' });
  const cas = require('../src/Extrato.js').casarExtrato([{ fitid: 'f1', dataMs: M.meioDiaBrasil(2027, 1, 9), valor: -2500, descricao: 'PADARIA' }], [x], aj());
  assert.strictEqual(cas.ligar.length, 1);
  assert.strictEqual(cas.novas.length, 0);
});

/* ---------- Planilha antiga, sem as abas novas ---------- */

test('sem as abas novas (planilha antiga), a passada não grava nada nelas', () => {
  const pl = nova();
  lancar(pl, { valor: '10', cat: 'Mercado' });
  const r = P.passadaPura(dados(pl, undefined), P.estadoNovo(), [], HOJE);
  const antigo = P.passadaPura({ mov: pl.ler(P.ABA.MOV), conf: pl.ler(P.ABA.CONF), imp: pl.ler(P.ABA.IMP), aj: pl.ler(P.ABA.AJ) }, P.estadoNovo(), [], HOJE);
  assert.ok(antigo.ok);
  assert.ok(!antigo.gravar.some((g) => /Resumo|Lançar|Recentes/.test(g.range)));
  assert.strictEqual(antigo.listaFaixa.lancar, null);
  assert.strictEqual(antigo.opcoes.lancar, undefined);
  assert.ok(r.gravar.some((g) => /Lançar/.test(g.range)), 'com as abas, o formulário é lido');
});

/* ---------- B. Resumo ---------- */

function comGastos() {
  const pl = nova();
  const estado = P.estadoNovo();
  const lancamentos = [['100', 'Mercado', '03/01/2027'], ['40', 'Mercado', '04/01/2027'], ['30', 'Lazer', '05/01/2027'], ['15', 'Casa', '06/01/2027'],
    ['10', 'Saúde', '07/01/2027'], ['9', 'Outros', '08/01/2027'], ['8', 'Transporte', '08/01/2027'], ['7', 'Restaurante', '09/01/2027'], ['2000', 'Salário', '01/01/2027']]; // o Salário cai antes de todos os gastos: o ciclo de janeiro começa em 01/01
  lancamentos.forEach(([v, c, d]) => { lancar(pl, { valor: v, cat: c, data: d }); passar(pl, estado); });
  return { pl, estado };
}

test('Resumo cabe numa tela: mês, gastei, recebi, mês anterior, saldo, maiores categorias e o que pede atenção', () => {
  const { pl } = comGastos();
  const linhas = pl.ler(P.ABA.RESUMO);
  const mapa = Object.fromEntries(linhas.map((l) => [l[0], l[1]]));
  assert.strictEqual(linhas[0][0], 'Resumo');
  assert.match(linhas[0][1], /^Último gasto: 09\/01 /);
  assert.strictEqual(mapa['Gastei em 01/2027'], 219);
  assert.strictEqual(mapa['Recebi no mês'], 2000);
  assert.strictEqual(mapa['Gastei no mês anterior (12/2026)'], 0);
  assert.strictEqual(mapa['Gastei hoje'], 0);
  assert.strictEqual(mapa['Gastei nos últimos 7 dias'], 40 + 30 + 15 + 10 + 9 + 8 + 7, 'a compra de 03/01 ao meio-dia já saiu da janela de 7 dias');
  assert.strictEqual(mapa['Saldo da conta'], 'faça a 1ª conferência');
  assert.strictEqual(mapa.Mercado, 140);
  assert.strictEqual(mapa['Outras categorias'], 7, 'só as 6 maiores aparecem; o resto vira uma linha');
  assert.ok('Transporte' in mapa && !('Restaurante' in mapa));
  assert.strictEqual(mapa['Conferência'], 'nenhuma ainda');
  assert.ok(linhas.length <= 24, 'uma tela: ' + linhas.length);
});

test('Resumo some com as linhas que sobram quando a lista encolhe, e não reescreve quando nada mudou', () => {
  const { pl, estado } = comGastos();
  const r = passar(pl, estado, [], HOJE + 60000);
  assert.ok(!r.gravar.some((g) => /Resumo/.test(g.range)), 'nada mudou');
  assert.ok(!r.gravar.some((g) => /Recentes/.test(g.range)));
  const cheio = pl.ler(P.ABA.RESUMO).length;
  const pl2 = nova();
  passar(pl2, P.estadoNovo());
  assert.ok(pl2.ler(P.ABA.RESUMO).length < cheio);
});

test('Resumo avisa quando a conferência está atrasada e quando a conta está no limite', () => {
  const estado = P.estadoNovo();
  estado.ponto = HOJE - 30 * M.DIA_MS;
  estado.conferencias = [{ dataMs: HOJE - 12 * M.DIA_MS, meios: ['Conta'] }];
  estado.limiteDesde = HOJE - M.DIA_MS;
  const linhas = P.montarResumo([], aj(), estado, HOJE);
  const mapa = Object.fromEntries(linhas.map((l) => [l[0], l[1]]));
  assert.match(mapa['Conferência'], /^ATRASADA/);
  assert.ok(mapa['Conta no limite desde']);
  assert.strictEqual(mapa['Saldo da conta'], 0);
});

/* ---------- C. Recentes ---------- */

test('Recentes: cinco colunas, do mais novo ao mais velho, sem passagens nem linhas canceladas ou futuras', () => {
  const lista = [
    M.movimento({ id: 'a', dataMs: HOJE - 3 * M.DIA_MS, valor: -1000, categoria: 'Mercado', quem: 'LOJA EXEMPLO', descricao: 'Pix enviado' }),
    M.movimento({ id: 'b', dataMs: HOJE - M.DIA_MS, valor: 500, tipo: M.TIPO.ENTRADA, categoria: 'Outras entradas', descricao: 'Pix recebido', meio: 'Dinheiro' }),
    M.movimento({ id: 'c', dataMs: HOJE - M.DIA_MS, valor: -700, tipo: M.TIPO.PASSAGEM, categoria: M.CAT_PASSAGEM }),
    M.movimento({ id: 'd', dataMs: HOJE - 2 * M.DIA_MS, valor: -800, situacao: M.SITUACAO.CANCELADA }),
    M.movimento({ id: 'e', dataMs: HOJE + 5 * M.DIA_MS, valor: -900, parcela: '2/3' }),
    M.movimento({ id: 'f', dataMs: HOJE - 4 * M.DIA_MS, valor: -100, descricao: 'Sem categoria' })
  ];
  const r = P.montarRecentes(lista, HOJE);
  assert.strictEqual(r.length, P.RECENTES_MAX, 'sempre do mesmo tamanho, para apagar o que sobrou');
  assert.deepStrictEqual(r.slice(0, 3).map((l) => l[1]), [5, -10, -1]);
  assert.strictEqual(r[2][3], '(sem categoria)');
  assert.deepStrictEqual(r[0], ['09/01 15:00', 5, 'Pix recebido', 'Outras entradas', 'Dinheiro']);
  assert.strictEqual(r[1][2], 'Pix enviado - LOJA EXEMPLO');
  const longo = P.montarRecentes([M.movimento({ id: 'z', dataMs: HOJE - 1000, valor: -4500, quem: 'LOJA EXEMPLO', descricao: 'Feito. Pix enviado / Você enviou R$ 45,00 para LOJA EXEMPLO.' })], HOJE);
  assert.strictEqual(longo[0][2], 'Feito. Pix enviado - LOJA EXEMPLO', 'só o título e quem, não o texto inteiro');
  assert.deepStrictEqual(r[4], ['', '', '', '', '']);
  assert.strictEqual(r[0].length, 5);
});

test('Recentes guarda só as últimas 60 e acompanha a planilha passada a passada', () => {
  const pl = nova();
  const estado = P.estadoNovo();
  for (let i = 0; i < 65; i++) {
    lancar(pl, { valor: String(i + 1), cat: 'Mercado', data: '01/01/2027' });
    passar(pl, estado, [], HOJE + i * 1000);
  }
  const linhas = pl.ler(P.ABA.RECENTES);
  assert.strictEqual(linhas.length, P.RECENTES_MAX + 1);
  assert.deepStrictEqual(linhas[0], P.COLUNAS_RECENTES);
  assert.strictEqual(linhas[1][1], -65, 'empate de data: a linha mais nova (a de baixo) vem primeiro');
  assert.strictEqual(linhas[P.RECENTES_MAX][1], -6, 'as 5 mais antigas ficaram de fora');
});

/* ---------- Google: criar, atualizar, ler e gravar ---------- */

const puro = (x) => JSON.parse(JSON.stringify(x)); // arrays do script vêm de outro contexto
const planilhaDe = (amb) => amb.sheets.planilhas[amb.props.PLANILHA_ID];

test('criarPlanilha já traz Resumo, Lançar e Recentes, com listas no formulário e caixa de marcar', () => {
  const amb = ambiente();
  amb.ctx.criarPlanilha();
  const pl = planilhaDe(amb);
  assert.deepStrictEqual(puro(pl.ids.map((x) => x.title).slice(0, 2)), ['Resumo', 'Recentes']);
  assert.strictEqual(pl.abas['Lançar'][6][1], false);
  const sid = pl.ids.find((x) => x.title === 'Lançar').sheetId;
  const doForm = amb.sheets.pedidos.filter((q) => q.setDataValidation && q.setDataValidation.range.sheetId === sid);
  assert.deepStrictEqual(puro(doForm.map((q) => q.setDataValidation.rule.condition.type).sort()), ['BOOLEAN', 'ONE_OF_LIST', 'ONE_OF_LIST']);
  assert.ok(pl.abas['Recentes'][0].includes('Categoria'));
});

test('de ponta a ponta: lançar pelo celular, esperar a passada e ver em Movimentos, Resumo e Recentes', () => {
  const amb = ambiente();
  amb.ctx.criarPlanilha();
  const pl = planilhaDe(amb);
  pl.escrever("'Lançar'!B2:B5", [['18,90'], ['Almoço'], ['Restaurante'], ['Conta']]);
  pl.escrever("'Lançar'!B7", [[true]]);
  amb.ctx.processar();
  assert.strictEqual(P.lerMovimentos(pl.ler('Movimentos')).movs.length, 1);
  assert.match(pl.abas['Lançar'][0][1], /^Lançado: R\$ 18,90 em Restaurante/);
  assert.strictEqual(pl.abas['Lançar'][6][1], false);
  assert.strictEqual(pl.ler('Resumo').find((l) => /^Gastei em /.test(l[0]))[1], 18.9);
  assert.strictEqual(pl.ler('Resumo').find((l) => l[0] === 'Gastei hoje')[1], 18.9);
  assert.strictEqual(pl.ler('Recentes')[1][2], 'Almoço');
  assert.deepStrictEqual(amb.inseridos.length, 0, 'lançar à mão não manda e-mail nem alerta');
});

test('digitar no formulário durante a passada não se perde: a passada pula a vez', () => {
  const amb = ambiente();
  amb.ctx.criarPlanilha();
  const pl = planilhaDe(amb);
  pl.escrever("'Lançar'!B2:B5", [['10'], ['Pão'], ['Mercado'], ['Conta']]);
  pl.escrever("'Lançar'!B7", [[true]]);
  const valores = amb.ctx.Sheets.Spreadsheets.Values;
  const ler = valores.batchGet;
  let editou = false;
  valores.batchGet = (planilhaId, o) => {
    const r = ler(planilhaId, o);
    if (!editou) { editou = true; pl.escrever("'Lançar'!B3", [['Pão e leite']]); }
    return r;
  };
  amb.ctx.processar();
  valores.batchGet = ler;
  assert.strictEqual(P.lerMovimentos(pl.ler('Movimentos')).movs.length, 0);
  assert.strictEqual(pl.abas['Lançar'][2][1], 'Pão e leite');
  amb.ctx.processar();
  const [m] = P.lerMovimentos(pl.ler('Movimentos')).movs;
  assert.strictEqual(m.descricao, 'Pão e leite');
});

test('atualizarPlanilha acrescenta as três abas a uma planilha antiga e a próxima passada as preenche', () => {
  const amb = ambiente();
  amb.ctx.criarPlanilha();
  const pl = planilhaDe(amb);
  // Planilha "antiga": sem as abas novas e sem as assinaturas delas.
  ['Resumo', 'Lançar', 'Recentes'].forEach((n) => { delete pl.abas[n]; delete pl.grade[n]; pl.ids.splice(pl.ids.findIndex((x) => x.title === n), 1); });
  assert.deepStrictEqual(puro(pl.ids.map((x) => x.title)), ['Painel', 'Conferência', 'Movimentos', 'Importar', 'Ajustes']);
  amb.ctx.processar(); // passada normal numa planilha antiga: segue funcionando
  assert.ok(!Object.keys(pl.abas).includes('Lançar'));
  amb.ctx.atualizarPlanilha();
  assert.deepStrictEqual(puro(pl.ids.map((x) => x.title)), ['Resumo', 'Recentes', 'Painel', 'Conferência', 'Lançar', 'Movimentos', 'Importar', 'Ajustes']);
  assert.strictEqual(pl.abas['Lançar'][6][0], 'Lançar');
  assert.match(amb.registro.join('\n'), /Abas acrescentadas: Resumo, Recentes, Lançar/);
  amb.ctx.processar();
  assert.ok(pl.ler('Resumo').length > 1, 'Resumo preenchido');
  assert.ok(amb.sheets.pedidos.filter((q) => q.setDataValidation && q.setDataValidation.rule.condition.type === 'ONE_OF_LIST').length >= 6);
  // De novo: não duplica nada.
  amb.ctx.atualizarPlanilha();
  assert.match(amb.registro.join('\n'), /já tem as abas/);
  assert.strictEqual(pl.ids.length, 8);
});

test('Resumo: o que chegou do Itaú sem categoria já conta no gasto, hoje e nos últimos 7 dias', () => {
  const lista = [
    M.movimento({ id: 'a', dataMs: HOJE - 3600000, valor: -4500, quem: 'LOJA EXEMPLO', mes: '2027-01' }),
    M.movimento({ id: 'b', dataMs: HOJE - 2 * M.DIA_MS, valor: -1000, categoria: 'Mercado', mes: '2027-01' }),
    M.movimento({ id: 'c', dataMs: HOJE - 2 * M.DIA_MS, valor: 2000, tipo: M.TIPO.ENTRADA, mes: '2027-01' }),
    M.movimento({ id: 'd', dataMs: HOJE - 20 * M.DIA_MS, valor: -300, categoria: 'Casa', mes: '2027-01' }),
    M.movimento({ id: 'e', dataMs: HOJE - 3600000, valor: -999, categoria: M.CAT_IGNORAR, situacao: M.SITUACAO.IGNORADO, mes: '2027-01' })
  ];
  const mapa = Object.fromEntries(P.montarResumo(lista, aj(), P.estadoNovo(), HOJE).map((l) => [l[0], l[1]]));
  assert.strictEqual(mapa['Gastei em 01/2027'], 45 + 10 + 3);
  assert.strictEqual(mapa['Sem categoria ainda'], 45);
  assert.strictEqual(mapa['Recebi no mês'], 20);
  assert.strictEqual(mapa['Gastei hoje'], 45);
  assert.strictEqual(mapa['Gastei nos últimos 7 dias'], 55);
});

test('aba sua com o mesmo nome de Resumo ou Recentes nunca é lida nem escrita', () => {
  const amb = ambiente();
  amb.ctx.criarPlanilha();
  const pl = planilhaDe(amb);
  pl.abas['Resumo'] = [['Minhas contas', 'x'], ['Aluguel', 1200]];
  pl.abas['Recentes'] = [['Quando', 'Quanto'], ['ontem', 5]];
  pl.escrever("'Lançar'!B2:B5", [['10'], ['Pão'], ['Mercado'], ['Conta']]);
  pl.escrever("'Lançar'!B7", [[true]]);
  amb.ctx.processar();
  assert.deepStrictEqual(puro(pl.abas['Resumo']), [['Minhas contas', 'x'], ['Aluguel', 1200]]);
  assert.deepStrictEqual(puro(pl.abas['Recentes']), [['Quando', 'Quanto'], ['ontem', 5]]);
  assert.strictEqual(P.lerMovimentos(pl.ler('Movimentos')).movs.length, 1, 'o resto da planilha segue funcionando');
});

test('atualizarPlanilha não mexe numa aba sua com o nome de Resumo e acrescenta só as que faltam', () => {
  const amb = ambiente();
  amb.ctx.criarPlanilha();
  const pl = planilhaDe(amb);
  ['Resumo', 'Lançar', 'Recentes'].forEach((n) => { delete pl.abas[n]; delete pl.grade[n]; pl.ids.splice(pl.ids.findIndex((x) => x.title === n), 1); });
  pl.abas['Resumo'] = [['Minhas contas', 'x']]; pl.grade['Resumo'] = 100; pl.ids.unshift({ title: 'Resumo', sheetId: 900 });
  amb.ctx.atualizarPlanilha();
  assert.deepStrictEqual(puro(pl.abas['Resumo']), [['Minhas contas', 'x']]);
  assert.ok(pl.abas['Lançar'] && pl.abas['Recentes']);
  assert.match(amb.registro.join('\n'), /Já existe uma aba "Resumo" que não é do script/);
  assert.match(amb.registro.join('\n'), /Abas acrescentadas: Recentes, Lançar/);
});

test('o script informa a versão 0.10.0', () => {
  const amb = ambiente();
  assert.strictEqual(amb.ctx.VERSAO_SCRIPT, '0.10.0');
});

/* ---------- Tarefa 1 do plano da tela Gastos: o "mês anterior" é o ciclo anterior ---------- */

test('mês anterior é o ciclo de Salário anterior, não "a data menos um mês"', () => {
  const sal = (iso) => M.movimento({ id: 's' + iso, categoria: 'Salário', tipo: M.TIPO.ENTRADA, valor: 350000, dataMs: ms(iso) });
  const movs = [sal('2027-01-07T10:00:00-03:00'), sal('2027-02-05T10:00:00-03:00'), sal('2027-03-09T10:00:00-03:00')];
  const mes = (iso) => puro(P.mesesFinanceiros(movs, { diaSalario: 5 }, ms(iso)));
  assert.deepStrictEqual(mes('2027-02-10T12:00:00-03:00'), ['2027-02', '2027-01']);
  assert.deepStrictEqual(mes('2027-03-08T12:00:00-03:00'), ['2027-02', '2027-01'], 'dia 8 de março ainda é o ciclo de fevereiro');
  assert.deepStrictEqual(mes('2027-03-09T12:00:00-03:00'), ['2027-03', '2027-02']);
  // Ciclo curto no fim: o anterior é o ciclo que veio antes, mesmo que "um mês atrás" caia mais longe.
  const curto = [sal('2027-01-07T10:00:00-03:00'), sal('2027-02-05T10:00:00-03:00'), sal('2027-02-28T10:00:00-03:00')];
  assert.deepStrictEqual(puro(P.mesesFinanceiros(curto, { diaSalario: 5 }, ms('2027-03-03T12:00:00-03:00'))), ['2027-03', '2027-02']);
  // No primeiro ciclo (nada antes dele): o anterior vem do dia de Ajustes.
  assert.deepStrictEqual(mes('2027-01-20T12:00:00-03:00'), ['2027-01', '2026-12']);
  // Sem Salário nenhum: tudo pelo dia de Ajustes, como antes.
  assert.deepStrictEqual(puro(P.mesesFinanceiros([], { diaSalario: 5 }, ms('2027-03-20T12:00:00-03:00'))), ['2027-03', '2027-02']);
});

/* ---------- Tarefa 2 do plano da tela Gastos: aviso de Salário sem classificar ---------- */

test('diasSemSalario: só passa de 40 dias sem Salário vira número; antes disso e sem nenhum Salário, nada', () => {
  const sal = (iso, extra) => M.movimento(Object.assign({ id: 's' + iso, categoria: 'Salário', tipo: M.TIPO.ENTRADA, valor: 350000, dataMs: ms(iso) }, extra));
  const lista = [sal('2027-01-07T10:00:00-03:00')];
  const em = (iso, l) => M.diasSemSalario(l || lista, ms(iso));
  assert.strictEqual(em('2027-02-16T12:00:00-03:00'), null, '40 dias exatos ainda não avisa');
  assert.strictEqual(em('2027-02-17T12:00:00-03:00'), 41);
  assert.strictEqual(em('2027-03-01T12:00:00-03:00'), 53);
  assert.strictEqual(em('2027-03-01T12:00:00-03:00', []), null, 'sem nenhum Salário classificado não há de onde contar');
  // Conta o Salário mais recente; Salário cancelado não vale; vale ("Outras entradas") não é Salário.
  const novo = sal('2027-02-10T10:00:00-03:00');
  assert.strictEqual(em('2027-03-01T12:00:00-03:00', lista.concat([novo])), null);
  const cancelado = sal('2027-02-10T10:00:00-03:00', { situacao: M.SITUACAO.CANCELADA });
  assert.strictEqual(em('2027-03-01T12:00:00-03:00', lista.concat([cancelado])), 53);
  const vale = M.movimento({ id: 'v', categoria: 'Outras entradas', tipo: M.TIPO.ENTRADA, valor: 90000, dataMs: ms('2027-02-20T10:00:00-03:00') });
  assert.strictEqual(em('2027-03-01T12:00:00-03:00', lista.concat([vale])), 53);
});

test('Resumo: mais de 40 dias sem Salário traz o aviso "Salário do mês ainda sem classificar" no alto', () => {
  const sal = (iso) => M.movimento({ id: 's' + iso, categoria: 'Salário', tipo: M.TIPO.ENTRADA, valor: 350000, dataMs: ms(iso) });
  const velho = P.montarResumo([sal('2026-11-30T10:00:00-03:00')], aj(), P.estadoNovo(), HOJE);
  assert.deepStrictEqual(velho[1], ['ATENÇÃO', 'Salário do mês ainda sem classificar (há 41 dias)']);
  assert.strictEqual(velho[0][0], 'Resumo');
  // Dentro do prazo, o Resumo não muda.
  const sem = P.montarResumo([sal('2027-01-05T10:00:00-03:00')], aj(), P.estadoNovo(), HOJE);
  assert.ok(!sem.some((l) => /Salário do mês ainda sem classificar/.test(l[1])));
  assert.strictEqual(sem[1][0], 'Gastei hoje');
});

/* ---------- Tarefa 4 do plano da tela Gastos: o que a passada guarda para o app ---------- */

test('passada: resumoApp só vem quando muda, e de 6 em 6 horas para mostrar que o script está vivo', () => {
  const pl = nova();
  const estado = P.estadoNovo();
  const r1 = passar(pl, estado);
  assert.strictEqual(typeof r1.resumoApp, 'string');
  assert.strictEqual(JSON.parse(r1.resumoApp).formato, 1);
  assert.strictEqual(passar(pl, estado, [], HOJE + 60000).resumoApp, null, 'nada mudou');
  lancar(pl, { valor: '10', cat: 'Mercado' });
  const r3 = passar(pl, estado, [], HOJE + 120000);
  assert.strictEqual(JSON.parse(r3.resumoApp).meses[0].gastei, 1000);
  assert.strictEqual(passar(pl, estado, [], HOJE + 180000).resumoApp, null);
  assert.strictEqual(typeof passar(pl, estado, [], HOJE + 7 * 3600000).resumoApp, 'string', 'passaram mais de 6 horas');
});

test('textoDoResumoApp: passou de 6 KB, saem os meses mais velhos e as categorias que ficaram zeradas, nunca categorias com gasto', () => {
  const nomes = Array.from({ length: 80 }, (_, i) => 'Categoria de teste número ' + i);
  const app = {
    formato: 1, gerado_em: '2027-01-10T15:00:00-03:00', mes_atual: '2027-01', inicio_mes_atual: '2027-01-07', dias_decorridos: 4,
    meses: ['2027-01', '2026-12', '2026-11', '2026-10', '2026-09', '2026-08'].map((mes) => ({ mes: mes, inicio: mes + '-05', recebi: 1234567, salario: 1234567, outras: 0, rendimento: 0, gastei: 7654321, sobrou: 1, sem_categoria: 1 })),
    por_categoria: nomes.map((c, i) => ({ categoria: c, valores: [123456 + i, 654321, 111111, 222222, 333333, i === 0 ? 5 : 0] })),
    dias: [], a_classificar: 0, sem_salario_ha_dias: null
  };
  const t = P.textoDoResumoApp(app);
  const lido = JSON.parse(t);
  assert.ok(Buffer.byteLength(t, 'utf8') <= 6144, 'bytes: ' + Buffer.byteLength(t, 'utf8'));
  assert.ok(lido.meses.length >= 1 && lido.meses.length < 6);
  assert.strictEqual(lido.meses[0].mes, '2027-01', 'o mês atual fica');
  assert.strictEqual(lido.por_categoria.length, 80, 'nenhuma categoria com gasto foi cortada');
  lido.por_categoria.forEach((c) => assert.strictEqual(c.valores.length, lido.meses.length));
  // Cabendo, não mexe em nada.
  const pequeno = Object.assign({}, app, { por_categoria: app.por_categoria.slice(0, 3) });
  assert.strictEqual(JSON.parse(P.textoDoResumoApp(pequeno)).meses.length, 6);
});

test('mesesFinanceiros: com um só Salário, antigo, o mês anterior é o período antes dele, nunca o mesmo mês duas vezes', () => {
  const sal = M.movimento({ id: 's', categoria: 'Salário', tipo: M.TIPO.ENTRADA, valor: 350000, dataMs: ms('2027-01-07T10:00:00-03:00') });
  assert.deepStrictEqual(puro(P.mesesFinanceiros([sal], { diaSalario: 5 }, ms('2027-05-20T12:00:00-03:00'))), ['2027-01', '2026-12']);
  assert.deepStrictEqual(puro(P.mesesFinanceiros([sal], { diaSalario: 5 }, ms('2027-01-20T12:00:00-03:00'))), ['2027-01', '2026-12']);
  // Primeiro Salário depois do dia de Ajustes no mesmo mês (07/03, Ajustes 5): o anterior é fevereiro.
  const tarde = M.movimento({ id: 't', categoria: 'Salário', tipo: M.TIPO.ENTRADA, valor: 350000, dataMs: ms('2027-03-07T10:00:00-03:00') });
  assert.deepStrictEqual(puro(P.mesesFinanceiros([tarde], { diaSalario: 5 }, ms('2027-03-20T12:00:00-03:00'))), ['2027-03', '2027-02']);
});

test('textoDoResumoApp: com categorias demais para 1 mês, os dias encolhem e as menores viram "Outras categorias" sem perder valor', () => {
  const nomes = Array.from({ length: 90 }, (_, i) => 'Categoria longa de teste ' + i + ' ' + 'x'.repeat(40));
  const app = {
    formato: 1, gerado_em: '2027-01-10T15:00:00-03:00', mes_atual: '2027-01', inicio_mes_atual: '2027-01-07', dias_decorridos: 4,
    meses: [{ mes: '2027-01', inicio: '2027-01-07', recebi: 1, salario: 1, outras: 0, rendimento: 0, gastei: 1, sobrou: 0, sem_categoria: 0 }],
    por_categoria: nomes.map((c, i) => ({ categoria: c, valores: [100000 - i * 10] })),
    dias: Array.from({ length: 45 }, (_, i) => ({ d: '2027-01-' + String(i % 28 + 1).padStart(2, '0'), v: 123456 })),
    a_classificar: 0, sem_salario_ha_dias: null
  };
  const total = (a) => a.por_categoria.reduce((t, c) => t + c.valores[0], 0);
  const t = P.textoDoResumoApp(app);
  const lido = JSON.parse(t);
  assert.ok(Buffer.byteLength(t, 'utf8') <= 6144, 'bytes: ' + Buffer.byteLength(t, 'utf8'));
  assert.strictEqual(total(lido), total(app), 'nenhum valor se perde: o que sai vira "Outras categorias"');
  assert.strictEqual(lido.por_categoria[0].categoria, nomes[0], 'as maiores ficam como estavam');
  assert.strictEqual(lido.por_categoria[lido.por_categoria.length - 1].categoria, 'Outras categorias');
  assert.ok(lido.dias.length <= 14);
  assert.strictEqual(app.por_categoria.length, 90, 'o objeto recebido não é alterado');
  // Um nome gigante sozinho também é juntado em "Outras categorias" e cabe.
  const gigante = Object.assign({}, app, { por_categoria: [{ categoria: 'x'.repeat(20000), valores: [1] }] });
  assert.ok(Buffer.byteLength(P.textoDoResumoApp(gigante), 'utf8') <= 6144);
  // Nem assim cabe (um campo fixo absurdo): não grava nada, em vez de estourar a Propriedade.
  const absurdo = Object.assign({}, app, { mes_atual: 'x'.repeat(20000) });
  assert.strictEqual(P.textoDoResumoApp(absurdo), null);
});

test('textoDoResumoApp: uma categoria real chamada "Outras categorias" não vira duas linhas com o mesmo nome', () => {
  const nomes = Array.from({ length: 90 }, (_, i) => 'Categoria longa de teste ' + i + ' ' + 'x'.repeat(40));
  nomes.push('Outras categorias');
  const app = {
    formato: 1, gerado_em: '2027-01-10T15:00:00-03:00', mes_atual: '2027-01', inicio_mes_atual: '2027-01-07', dias_decorridos: 4,
    meses: [{ mes: '2027-01', inicio: '2027-01-07', recebi: 1, salario: 1, outras: 0, rendimento: 0, gastei: 1, sobrou: 0, sem_categoria: 0 }],
    por_categoria: nomes.map((c, i) => ({ categoria: c, valores: [c === 'Outras categorias' ? 9999999 : 100000 - i * 10] })),
    dias: [], a_classificar: 0, sem_salario_ha_dias: null
  };
  const lido = JSON.parse(P.textoDoResumoApp(app));
  const iguais = lido.por_categoria.filter((c) => c.categoria === 'Outras categorias');
  assert.strictEqual(iguais.length, 1, 'um nome, uma linha');
  const total = (a) => a.por_categoria.reduce((t, c) => t + c.valores[0], 0);
  assert.strictEqual(total(lido), total(app), 'nenhum valor se perde');
  assert.ok(iguais[0].valores[0] > 9999999, 'o que foi juntado somou na linha que já existia');
  assert.ok(new Set(lido.por_categoria.map((c) => c.categoria)).size === lido.por_categoria.length, 'nomes únicos');
});
