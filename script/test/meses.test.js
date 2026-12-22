'use strict';
// Tarefa 3 do plano da tela Gastos: montarMeses, o resumo em centavos que o app lê. Movimentos inventados.
const test = require('node:test');
const assert = require('node:assert');
const P = require('../src/Planilha.js');
const M = require('../src/Movimentos.js');

const ms = (iso) => Date.parse(iso);
const AGORA = ms('2027-01-10T15:00:00-03:00'); // o mês atual começou no Salário de 07/01: 4 dias contados
const aj = (extra) => Object.assign({ diaSalario: 5, categoriasSaida: M.CATEGORIAS_SAIDA_PADRAO.slice(), categoriasEntrada: M.CATEGORIAS_ENTRADA_PADRAO.slice(), cartoes: [] }, extra);
let n = 0;
const mov = (iso, valor, campos) => M.movimento(Object.assign({ id: 'm' + (++n), dataMs: ms(iso + 'T12:00:00-03:00'), valor: valor,
  tipo: valor < 0 ? M.TIPO.SAIDA : M.TIPO.ENTRADA }, campos));
const salario = (iso, v) => mov(iso, v || 350000, { categoria: 'Salário' });
/** Põe a coluna Mês como a passada põe. */
function comMes(lista) {
  const sal = M.diasDeSalario(lista);
  lista.forEach((x) => { x.mes = M.mesFinanceiro(x.dataMs, 5, sal); });
  return lista;
}
const montar = (lista, agora) => P.montarMeses(comMes(lista), aj(), agora || AGORA);
const puro = (v) => JSON.parse(JSON.stringify(v));

function base() {
  return [
    salario('2026-12-05'), salario('2027-01-07'),
    mov('2027-01-07', 70000, { categoria: 'Outras entradas' }),               // vale: entra em Recebi, não abre mês
    mov('2027-01-08', 1200, { categoria: 'Rendimento', meio: 'Cofrinho Teste' }),
    mov('2027-01-07', -4500, { categoria: 'Mercado' }),
    mov('2027-01-09', -48000 + 4500, { categoria: 'Mercado' }),
    mov('2027-01-09', -6500),                                                 // ainda sem categoria
    mov('2027-01-10', -2000, { categoria: 'Lazer' }),
    mov('2027-01-10', 3000, { categoria: 'Reembolso', reembolsoDe: 'Mercado', tipo: M.TIPO.ENTRADA }),
    mov('2027-01-08', 2000, { categoria: 'Lazer', tipo: M.TIPO.SAIDA })       // estorno: valor positivo numa categoria de saída
  ];
}

test('um mês: recebi, gastei, sobrou, sem categoria; rendimento à parte; reembolso e estorno descontam', () => {
  const r = montar(base());
  const m = r.meses[0];
  assert.strictEqual(m.mes, '2027-01');
  assert.strictEqual(m.inicio, '2027-01-07');
  assert.strictEqual(m.salario, 350000);
  assert.strictEqual(m.outras, 70000);
  assert.strictEqual(m.rendimento, 1200);
  assert.strictEqual(m.recebi, 420000, 'salário + outras, sem o rendimento');
  // Mercado 480 - reembolso 30; Lazer 20 - estorno 20; sem categoria 65 também conta.
  assert.strictEqual(m.sem_categoria, 6500);
  assert.strictEqual(m.gastei, 45000 + 0 + 6500);
  assert.strictEqual(m.sobrou, 420000 - m.gastei);
  assert.deepStrictEqual(r.por_categoria.map((c) => [c.categoria, c.valores[0]]), [['Mercado', 45000]]);
});

test('entrada ainda sem categoria conta em outras, não em salário', () => {
  const r = montar(base().concat([mov('2027-01-09', 5000, { tipo: M.TIPO.ENTRADA })]));
  assert.strictEqual(r.meses[0].outras, 75000);
  assert.strictEqual(r.meses[0].salario, 350000);
});

test('os números do mês são os do Resumo da planilha', () => {
  const lista = comMes(base());
  const r = P.montarMeses(lista, aj(), AGORA);
  const mapa = Object.fromEntries(P.montarResumo(lista, aj(), P.estadoNovo(), AGORA).map((l) => [l[0], l[1]]));
  assert.strictEqual(mapa['Gastei em 01/2027'], r.meses[0].gastei / 100);
  assert.strictEqual(mapa['Recebi no mês'], r.meses[0].recebi / 100);
  assert.strictEqual(mapa['Sem categoria ainda'], r.meses[0].sem_categoria / 100);
});

test('passagem, ignorar, cancelada e o ponto de partida ficam de fora', () => {
  const extra = [
    mov('2027-01-08', -9000, { tipo: M.TIPO.PASSAGEM, categoria: M.CAT_PASSAGEM }),
    mov('2027-01-08', -9100, { categoria: M.CAT_IGNORAR, situacao: M.SITUACAO.IGNORADO }),
    mov('2027-01-08', -9200, { categoria: 'Mercado', situacao: M.SITUACAO.CANCELADA }),
    mov('2027-01-08', 9300, { tipo: M.TIPO.INICIAL })
  ];
  assert.strictEqual(montar(base().concat(extra)).meses[0].gastei, 51500);
  assert.strictEqual(montar(base().concat(extra)).meses[0].recebi, 420000);
});

test('parcela entra no mês dela, não o valor total da compra', () => {
  const lista = base().concat([
    mov('2026-12-20', -12000, { categoria: 'Casa', parcela: '1/3', meio: 'Cartão Roxo' }),
    mov('2027-01-09', -12000, { categoria: 'Casa', parcela: '2/3', meio: 'Cartão Roxo' })
  ]);
  const r = montar(lista);
  assert.strictEqual(r.meses[0].gastei, 51500 + 12000);
  assert.strictEqual(r.meses[1].gastei, 12000);
});

test('cabeçalho: mês atual, início, dias contados, a classificar, sem aviso de Salário', () => {
  const r = montar(base());
  assert.strictEqual(r.formato, 1);
  assert.strictEqual(r.gerado_em, '2027-01-10T15:00:00-03:00');
  assert.strictEqual(r.mes_atual, '2027-01');
  assert.strictEqual(r.inicio_mes_atual, '2027-01-07');
  assert.strictEqual(r.dias_decorridos, 4);
  assert.strictEqual(r.a_classificar, 1, 'o gasto sem categoria e a entrada sem categoria, se houver');
  assert.strictEqual(r.sem_salario_ha_dias, null);
  const velho = montar([salario('2026-11-20')]);
  assert.strictEqual(velho.sem_salario_ha_dias, 51);
});

test('gastei_ate_o_mesmo_ponto: o mês anterior até o mesmo número de dias; o mês atual não traz', () => {
  const lista = base().concat([
    mov('2026-12-05', -1000, { categoria: 'Mercado' }),  // dia 1
    mov('2026-12-08', -2000, { categoria: 'Lazer' }),    // dia 4: ainda entra
    mov('2026-12-09', -4000, { categoria: 'Mercado' }),  // dia 5: fora
    mov('2026-12-20', -8000, { categoria: 'Casa' })
  ]);
  const r = montar(lista);
  assert.strictEqual(r.meses[1].mes, '2026-12');
  assert.strictEqual(r.meses[1].gastei, 15000);
  assert.strictEqual(r.meses[1].gastei_ate_o_mesmo_ponto, 3000);
  assert.ok(!('gastei_ate_o_mesmo_ponto' in r.meses[0]));
});

test('dias do mês atual: do início até hoje, com dias zerados, no mesmo critério do gastei', () => {
  const r = montar(base().concat([mov('2027-01-13', -7700, { categoria: 'Casa' })])); // ainda vai acontecer: não entra nos dias
  assert.deepStrictEqual(puro(r.dias), [
    { d: '2027-01-07', v: 4500 }, { d: '2027-01-08', v: -2000 }, { d: '2027-01-09', v: 50000 }, { d: '2027-01-10', v: -1000 }
  ]);
  const parado = montar([salario('2027-01-07')]);
  assert.deepStrictEqual(puro(parado.dias.map((x) => x.v)), [0, 0, 0, 0], 'dia sem gasto aparece zerado');
});

test('no máximo 6 meses, do mais novo ao mais velho; mês sem dado não aparece', () => {
  const lista = [];
  // Salários de 07/2026 a 01/2027 (7 meses) e gasto em cada um, menos em 09/2026.
  ['2026-07-06', '2026-08-05', '2026-09-07', '2026-10-06', '2026-11-05', '2026-12-07', '2027-01-07'].forEach((d) => lista.push(salario(d)));
  ['2026-07-10', '2026-08-10', '2026-10-10', '2026-11-10', '2026-12-10', '2027-01-08'].forEach((d) => lista.push(mov(d, -1000, { categoria: 'Mercado' })));
  const r = montar(lista);
  // 09/2026 tem Salário (então tem dado: recebi). Sem nenhuma linha, o mês não existe.
  assert.deepStrictEqual(r.meses.map((m) => m.mes), ['2027-01', '2026-12', '2026-11', '2026-10', '2026-09', '2026-08']);
  // Sem nenhuma linha no mês, ele não existe: o mês do meio (novembro) não aparece.
  const sem = montar([salario('2026-12-07'), mov('2026-12-10', -1000, { categoria: 'Mercado' }), mov('2026-10-10', -500, { categoria: 'Mercado' })]);
  assert.deepStrictEqual(sem.meses.map((m) => m.mes), ['2026-12', '2026-10']);
});

test('por_categoria: valores na ordem dos meses, maiores do mês atual primeiro, só categorias com gasto', () => {
  const lista = base().concat([
    mov('2026-12-10', -9000, { categoria: 'Transporte' }),
    mov('2026-12-11', -3000, { categoria: 'Mercado' }),
    mov('2027-01-09', -9900, { categoria: 'Lazer' })
  ]);
  const r = montar(lista);
  assert.deepStrictEqual(puro(r.por_categoria), [
    { categoria: 'Mercado', valores: [45000, 3000], ate_hoje: 45000, ate_o_mesmo_ponto: 0 },
    { categoria: 'Lazer', valores: [9900, 0], ate_hoje: 9900, ate_o_mesmo_ponto: 0 },
    { categoria: 'Transporte', valores: [0, 9000], ate_hoje: 0, ate_o_mesmo_ponto: 0 }
  ]);
  assert.deepStrictEqual(r.meses.map((m) => m.mes), ['2027-01', '2026-12']);
});

test('tamanho: 12 categorias, 6 meses e 31 dias cabem em 6 KB', () => {
  const cats = ['Mercado', 'Restaurante', 'Transporte', 'Casa', 'Saúde', 'Lazer', 'Assinaturas', 'Outros', 'Educação', 'Presentes', 'Viagem', 'Animais de estimação'];
  const lista = [], datas = ['2026-08-05', '2026-09-07', '2026-10-06', '2026-11-05', '2026-12-07', '2027-01-04'];
  datas.forEach((d) => lista.push(salario(d, 1234567)));
  datas.forEach((d) => cats.forEach((c, i) => lista.push(mov(d, -(123456789 + i), { categoria: c }))));
  for (let dia = 4; dia <= 31; dia++) lista.push(mov('2027-01-' + String(dia).padStart(2, '0'), -123456, { categoria: 'Mercado' }));
  const agora = ms('2027-02-03T15:00:00-03:00');
  const r = P.montarMeses(comMes(lista), aj({ categoriasSaida: cats }), agora);
  const bytes = Buffer.byteLength(JSON.stringify(r), 'utf8');
  assert.ok(r.por_categoria.length === 12 && r.meses.length === 6, 'o caso é de verdade grande');
  assert.ok(bytes < 6144, 'tamanho: ' + bytes);
});

test('contas fecham: gastei = categorias + sem categoria; recebi = salário + outras; sobrou = recebi - gastei', () => {
  const lista = base().concat([mov('2026-12-10', -9000, { categoria: 'Transporte' }), mov('2026-12-11', -3000, { categoria: 'Mercado' }), mov('2026-12-12', -700)]);
  const r = montar(lista);
  r.meses.forEach((m, i) => {
    assert.strictEqual(r.por_categoria.reduce((t, c) => t + c.valores[i], 0) + m.sem_categoria, m.gastei, m.mes);
    assert.strictEqual(m.salario + m.outras, m.recebi, m.mes);
    assert.strictEqual(m.recebi - m.gastei, m.sobrou, m.mes);
  });
});

test('Salário parado há meses: a lista de dias é limitada e o resumo continua abaixo de 6 KB', () => {
  const lista = [salario('2027-01-07')];
  for (let i = 0; i < 270; i += 3) lista.push(mov('2027-01-08', -1000, { categoria: 'Mercado', dataMs: ms('2027-01-08T12:00:00-03:00') + i * 86400000 }));
  const agora = ms('2027-01-07T12:00:00-03:00') + 270 * 86400000;
  const r = P.montarMeses(comMes(lista), aj({ categoriasSaida: ['Mercado'] }), agora);
  assert.ok(r.dias.length <= 45, 'dias: ' + r.dias.length);
  assert.strictEqual(r.dias[r.dias.length - 1].d, '2027-10-04', 'termina em hoje');
  assert.strictEqual(r.dias_decorridos, 271, 'o total de dias do mês continua verdadeiro');
  assert.ok(Buffer.byteLength(P.textoDoResumoApp(r), 'utf8') < 6144);
  assert.strictEqual(r.meses[0].gastei, 90000, 'os totais não perdem nada');
});

test('lançamento só com o dia (meio-dia) de hoje conta nos dias mesmo de manhã, como já conta no gastei', () => {
  const lista = [salario('2027-01-07'), mov('2027-01-10', -2000, { categoria: 'Mercado' })]; // 12:00 de hoje
  const r = P.montarMeses(comMes(lista), aj(), ms('2027-01-10T09:00:00-03:00'));
  assert.strictEqual(r.meses[0].gastei, 2000);
  assert.strictEqual(r.dias.reduce((t, d) => t + d.v, 0), 2000, 'os dias somam o gastei');
  assert.strictEqual(r.dias[r.dias.length - 1].v, 2000);
  // O que é de amanhã continua fora dos dias.
  const amanha = P.montarMeses(comMes(lista.concat([mov('2027-01-11', -500, { categoria: 'Mercado' })])), aj(), ms('2027-01-10T09:00:00-03:00'));
  assert.strictEqual(amanha.dias.reduce((t, d) => t + d.v, 0), 2000);
});

// ---------- o ritmo do mês (script 0.9.0): comparar até o mesmo dia ----------

test('dias_do_mes_anterior: do início dele à véspera do atual, e soma o gastei dele', () => {
  const lista = base().concat([
    mov('2026-12-05', -1000, { categoria: 'Mercado' }), mov('2026-12-06', 300, { categoria: 'Mercado', tipo: M.TIPO.SAIDA }), // estorno
    mov('2027-01-06', -4000, { categoria: 'Lazer' })
  ]);
  const r = montar(lista);
  assert.strictEqual(r.dias_do_mes_anterior.length, 33, '05/12 a 06/01');
  assert.deepStrictEqual(puro(r.dias_do_mes_anterior.slice(0, 3)), [1000, -300, 0]);
  assert.strictEqual(r.dias_do_mes_anterior[32], 4000);
  assert.strictEqual(r.dias_do_mes_anterior.reduce((t, v) => t + v, 0), r.meses[1].gastei);
  assert.strictEqual(r.dias_do_mes_anterior.slice(0, r.dias_decorridos).reduce((t, v) => t + v, 0), r.meses[1].gastei_ate_o_mesmo_ponto);
});

test('sem mês anterior, com um mês vazio no meio ou longo demais, não há dias para comparar', () => {
  const um = montar([salario('2027-01-07'), mov('2027-01-08', -100, { categoria: 'Mercado' })]);
  assert.deepStrictEqual(puro(um.dias_do_mes_anterior), []);
  assert.ok(!('ate_o_mesmo_ponto' in um.por_categoria[0]));
  // Só novembro e janeiro têm linhas: dezembro não existe, então novembro não é o "mês passado".
  const lista = [mov('2026-11-10', -500, { categoria: 'Mercado' }), mov('2027-01-08', -100, { categoria: 'Mercado' })];
  const buraco = montar(lista);
  assert.deepStrictEqual(buraco.meses.map((m) => m.mes), ['2027-01', '2026-11']);
  assert.deepStrictEqual(puro(buraco.dias_do_mes_anterior), []);
  assert.ok(!('ate_o_mesmo_ponto' in buraco.por_categoria[0]));
  // Salário em 01/12 e o seguinte em 20/01: mais de 45 dias.
  const longo = montar([salario('2026-12-01'), mov('2026-12-02', -500, { categoria: 'Mercado' }), salario('2027-01-20')], ms('2027-01-22T15:00:00-03:00'));
  assert.deepStrictEqual(puro(longo.dias_do_mes_anterior), []);
  assert.strictEqual(longo.por_categoria[0].ate_o_mesmo_ponto, 500, 'a comparação por categoria continua');
});

test('parcela que vence depois de hoje fica fora do até hoje, mas continua no gastei', () => {
  const lista = base().concat([
    mov('2026-12-20', -10000, { categoria: 'Lazer', parcela: '1/2', meio: 'Cartão Roxo' }),
    mov('2027-01-20', -10000, { categoria: 'Lazer', parcela: '2/2', meio: 'Cartão Roxo' }),
    mov('2026-12-07', -2500, { categoria: 'Lazer' })
  ]);
  const r = montar(lista), lazer = r.por_categoria.find((c) => c.categoria === 'Lazer');
  assert.deepStrictEqual(puro(lazer.valores), [10000, 12500]);
  assert.strictEqual(lazer.ate_hoje, 0, 'Lazer 20 menos o estorno de 20');
  assert.strictEqual(lazer.ate_o_mesmo_ponto, 2500);
  assert.strictEqual(r.meses[0].gastei - r.dias.reduce((t, d) => t + d.v, 0), 10000, 'o que ainda vence');
});

test('até hoje: categorias + sem categoria = soma dos dias; no mês anterior também', () => {
  const lista = base().concat([mov('2026-12-06', -900, { categoria: 'Casa' }), mov('2026-12-07', -100), mov('2027-01-25', -700, { categoria: 'Casa' })]);
  const r = montar(lista);
  const soma = (k) => r.por_categoria.reduce((t, c) => t + c[k], 0);
  assert.strictEqual(soma('ate_hoje') + r.meses[0].sem_categoria, r.dias.reduce((t, d) => t + d.v, 0));
  assert.strictEqual(soma('ate_o_mesmo_ponto') + r.meses[1].sem_categoria, r.meses[1].gastei_ate_o_mesmo_ponto);
});

test('resumo grande demais: sem o mês anterior some a comparação; juntando categorias, os totais até hoje não se perdem', () => {
  const cats = []; for (let i = 0; i < 70; i++) cats.push('Categoria com um nome bem comprido número ' + i);
  const lista = [salario('2026-12-05'), salario('2027-01-07')];
  cats.forEach((c, i) => { lista.push(mov('2026-12-06', -(200000 + i), { categoria: c })); lista.push(mov('2027-01-08', -(100000 + i), { categoria: c })); });
  const r = P.montarMeses(comMes(lista), aj({ categoriasSaida: cats }), AGORA);
  const total = r.por_categoria.reduce((t, c) => t + c.ate_hoje, 0);
  const curto = JSON.parse(P.textoDoResumoApp(r));
  assert.strictEqual(curto.meses.length, 1);
  assert.deepStrictEqual(curto.dias_do_mes_anterior, []);
  assert.ok(curto.por_categoria.every((c) => !('ate_o_mesmo_ponto' in c)));
  assert.strictEqual(curto.por_categoria.reduce((t, c) => t + c.ate_hoje, 0), total);
  assert.strictEqual(r.por_categoria.length, 70, 'o objeto recebido não muda');
  assert.ok('ate_o_mesmo_ponto' in r.por_categoria[0]);
});
