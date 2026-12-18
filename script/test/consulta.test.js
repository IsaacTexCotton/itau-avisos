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
