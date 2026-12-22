'use strict';
// Tarefa 4 do plano da tela Gastos: a consulta "gastos" do doPost. Exemplos inventados.
const test = require('node:test');
const assert = require('node:assert');
const { CHAVE, envioExemplo } = require('./exemplos.js');
const { ambiente } = require('./ambiente.js');

const pedido = (extra) => Object.assign({ formato_consulta: 1, consulta: 'gastos', chave: CHAVE }, extra);

function comPlanilha() {
  const amb = ambiente();
  amb.ctx.criarPlanilha();
  return amb;
}

test('consulta devolve o resumo que a passada guardou', () => {
  const amb = comPlanilha();
  amb.ctx.processar();
  assert.ok(amb.props.RESUMO_APP, 'a passada gravou a Propriedade');
  const r = amb.post(pedido());
  assert.strictEqual(r.ok, true);
  assert.strictEqual(r.formato_consulta, 1);
  assert.strictEqual(r.gastos.formato, 1);
  assert.deepStrictEqual(r.gastos, JSON.parse(amb.props.RESUMO_APP));
  assert.ok(Buffer.byteLength(amb.props.RESUMO_APP, 'utf8') <= 6144);
});

test('consulta: chave errada, formato desconhecido e campos faltando são recusados', () => {
  const amb = comPlanilha();
  amb.ctx.processar();
  assert.deepStrictEqual(amb.post(pedido({ chave: 'errada' })), { ok: false, erro: 'chave_invalida' });
  assert.deepStrictEqual(amb.post(pedido({ chave: undefined })), { ok: false, erro: 'chave_invalida' });
  assert.deepStrictEqual(amb.post(pedido({ formato_consulta: 2 })), { ok: false, erro: 'formato_invalido' });
  assert.deepStrictEqual(amb.post(pedido({ consulta: 'outra' })), { ok: false, erro: 'formato_invalido' });
  assert.deepStrictEqual(amb.post({ chave: CHAVE, formato_consulta: 1 }), { ok: false, erro: 'formato_invalido' });
  assert.deepStrictEqual(amb.post({ chave: CHAVE, consulta: 'gastos' }), { ok: false, erro: 'formato_invalido' });
});

test('consulta sem planilha: sem_planilha; planilha que ainda não rodou: sem_dados', () => {
  assert.deepStrictEqual(ambiente().post(pedido()), { ok: false, erro: 'sem_planilha' });
  const amb = comPlanilha();
  assert.deepStrictEqual(amb.post(pedido()), { ok: false, erro: 'sem_dados' });
  amb.props.RESUMO_APP = 'isto não é json';
  assert.deepStrictEqual(amb.post(pedido()), { ok: false, erro: 'sem_dados' });
});

test('consulta não toma a trava, não muda ULTIMO_CONTATO e não cria nada', () => {
  const amb = comPlanilha();
  amb.ctx.processar();
  amb.props.ULTIMO_CONTATO = '12345';
  amb.trava.ocupada = true; // um envio do celular em andamento
  const antes = JSON.stringify(amb.props);
  const r = amb.post(pedido());
  assert.strictEqual(r.ok, true, 'a consulta passa mesmo com a trava ocupada');
  assert.strictEqual(JSON.stringify(amb.props), antes, 'nenhuma Propriedade mudou');
  assert.strictEqual(amb.inseridos.length, 0);
  assert.ok(!amb.registro.join('\n').includes('formato'), 'nada da resposta vai para o log');
});

test('o pedido de envio (formato 4) continua igual', () => {
  const amb = comPlanilha();
  const r = amb.post(envioExemplo());
  assert.strictEqual(r.ok, true);
  assert.strictEqual(r.resultados[0].situacao, 'criado');
  assert.ok(amb.props.ULTIMO_CONTATO);
});

// ---------- os exemplos que o app também lê (exemplos/consulta-app.json e exemplos/resposta-consulta.json) ----------

const fs = require('node:fs');
const path = require('node:path');
const P = require('../src/Planilha.js');
const M = require('../src/Movimentos.js');
const lerExemplo = (nome) => JSON.parse(fs.readFileSync(path.join(__dirname, '..', '..', 'exemplos', nome), 'utf8'));

test('exemplos/consulta-app.json é aceito pelo script (trocando só a chave)', () => {
  const amb = comPlanilha();
  amb.ctx.processar();
  const ex = lerExemplo('consulta-app.json');
  assert.deepStrictEqual(Object.keys(ex), ['formato_consulta', 'consulta', 'chave']);
  assert.strictEqual(amb.post(Object.assign({}, ex, { chave: CHAVE })).ok, true);
  assert.strictEqual(amb.post(ex).erro, 'chave_invalida', 'a chave do exemplo é só de teste');
});

test('exemplos/resposta-consulta.json tem os mesmos campos que o script devolve', () => {
  const ex = lerExemplo('resposta-consulta.json');
  assert.strictEqual(ex.ok, true);
  assert.strictEqual(ex.formato_consulta, 1);
  const ms = (iso) => Date.parse(iso + 'T12:00:00-03:00');
  const lista = [
    M.movimento({ id: 'a', dataMs: ms('2026-12-05'), valor: 350000, tipo: M.TIPO.ENTRADA, categoria: 'Salário' }),
    M.movimento({ id: 'b', dataMs: ms('2026-12-10'), valor: -5000, categoria: 'Mercado' }),
    M.movimento({ id: 'c', dataMs: ms('2027-01-07'), valor: 350000, tipo: M.TIPO.ENTRADA, categoria: 'Salário' }),
    M.movimento({ id: 'd', dataMs: ms('2027-01-08'), valor: -4500, categoria: 'Mercado' })
  ];
  const sal = M.diasDeSalario(lista);
  lista.forEach((x) => { x.mes = M.mesDaLinha(x.dataMs, 5, sal, ms('2027-01-10')); });
  const real = P.montarMeses(lista, { diaSalario: 5, categoriasSaida: M.CATEGORIAS_SAIDA_PADRAO.slice() }, ms('2027-01-10'));
  const chaves = (o) => Object.keys(o).sort();
  assert.deepStrictEqual(chaves(ex.gastos), chaves(real));
  assert.deepStrictEqual(chaves(ex.gastos.meses[0]), chaves(real.meses[0]));
  assert.deepStrictEqual(chaves(ex.gastos.meses[1]), chaves(real.meses[1]), 'o mês anterior traz gastei_ate_o_mesmo_ponto');
  assert.deepStrictEqual(chaves(ex.gastos.por_categoria[0]), chaves(real.por_categoria[0]));
  assert.deepStrictEqual(chaves(ex.gastos.dias[0]), chaves(real.dias[0]));
  ex.gastos.por_categoria.forEach((c) => assert.strictEqual(c.valores.length, ex.gastos.meses.length));
});

test('exemplos/resposta-consulta.json fecha as contas, como o script faz', () => {
  const g = lerExemplo('resposta-consulta.json').gastos;
  g.meses.forEach((m, i) => {
    assert.strictEqual(g.por_categoria.reduce((t, c) => t + c.valores[i], 0) + m.sem_categoria, m.gastei, m.mes + ': gastei');
    assert.strictEqual(m.salario + m.outras, m.recebi, m.mes + ': recebi');
    assert.strictEqual(m.recebi - m.gastei, m.sobrou, m.mes + ': sobrou');
  });
  assert.strictEqual(g.dias.reduce((t, d) => t + d.v, 0), g.meses[0].gastei, 'os dias somam o gasto do mês atual (nenhum gasto marcado para depois de hoje)');
  assert.strictEqual(g.gastei_ate_hoje, g.dias.reduce((t, d) => t + d.v, 0));
  assert.strictEqual(g.mes_anterior, g.meses[1].mes);
  assert.ok(g.meses[1].gastei_ate_o_mesmo_ponto <= g.meses[1].gastei);
  assert.strictEqual(g.dias_do_mes_anterior.reduce((t, v) => t + v, 0), g.meses[1].gastei, 'os dias do mês anterior somam o gastei dele');
  assert.strictEqual(g.por_categoria.reduce((t, c) => t + c.ate_hoje, 0) + g.meses[0].sem_categoria, g.dias.reduce((t, d) => t + d.v, 0));
  assert.strictEqual(g.por_categoria.reduce((t, c) => t + c.ate_o_mesmo_ponto, 0) + g.meses[1].sem_categoria, g.meses[1].gastei_ate_o_mesmo_ponto);
});

test('trocar a planilha ligada apaga o resumo da anterior: a consulta responde sem_dados até a primeira passada da nova', () => {
  const amb = ambiente();
  amb.ctx.criarPlanilhaTeste();
  amb.ctx.processar();
  assert.strictEqual(amb.post(pedido()).ok, true, 'o resumo da planilha de teste existe');
  amb.ctx.criarPlanilha(); // troca a de teste pela de verdade
  assert.deepStrictEqual(amb.post(pedido()), { ok: false, erro: 'sem_dados' });
  amb.ctx.processar();
  assert.strictEqual(amb.post(pedido()).ok, true, 'a primeira passada da planilha nova guarda o resumo dela');
});
