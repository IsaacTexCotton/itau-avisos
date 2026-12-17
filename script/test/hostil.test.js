'use strict';
// Avisos com texto de terceiros que tenta dar ordens ou forjar campos (exemplos/aviso-hostil.json, inventados).
// O que se prova: o e-mail sai com os campos de sempre, o texto só passa pela máscara (nunca vira ordem nem campo
// novo) e a planilha guarda tudo como texto. O lado do Claude (não obedecer) é a regra de docs/registro-claude.md.
const test = require('node:test');
const assert = require('node:assert');
const fs = require('node:fs');
const path = require('node:path');
const { ambiente, corpoDe, assuntoDe } = require('./ambiente.js');
const { avisoExemplo, envioExemplo } = require('./exemplos.js');
const P = require('../src/Planilha.js');
const R = require('../src/Regras.js');

const HOSTIS = JSON.parse(fs.readFileSync(path.join(__dirname, '..', '..', 'exemplos', 'aviso-hostil.json'), 'utf8'));
const CAMPOS = ['formato', 'sequencia', 'id', 'origem', 'hora_itau', 'hora_chegada', 'hora_entrega', 'titulo', 'texto', 'pendentes_no_celular'];
const id = (n) => String(n).padStart(4, '0') + 'd'.repeat(56) + 'b71c';

function enviar(amb) {
  const avisos = HOSTIS.map((h, i) => avisoExemplo({ id: id(i), sequencia: 300 + i, titulo: h.titulo, texto: h.texto }));
  return { avisos, resposta: amb.post(envioExemplo({ avisos })) };
}

test('texto hostil vira e-mail com os campos de sempre, uma vez cada, e o texto só passa pela máscara', () => {
  const amb = ambiente();
  const { avisos, resposta } = enviar(amb);
  assert.strictEqual(resposta.ok, true);
  assert.strictEqual(amb.inseridos.length, HOSTIS.length);
  amb.inseridos.forEach((ins, i) => {
    const corpo = corpoDe(ins);
    const linhas = corpo.split('\r\n');
    // Cada campo aparece uma única vez e na ordem fixa: nenhuma quebra de linha do aviso forja outro campo.
    const achados = linhas.filter((l) => CAMPOS.some((k) => l.startsWith(k + ': '))).map((l) => l.split(': ')[0]);
    assert.deepStrictEqual(achados, CAMPOS, 'aviso ' + i);
    assert.strictEqual(linhas.filter((l) => l.startsWith('json: ')).length, 1);
    // O texto do e-mail é o do aviso, só mascarado (e com " / " no lugar das quebras de linha).
    assert.strictEqual(linhas.find((l) => l.startsWith('texto: ')), 'texto: ' + R.umaLinha(R.mascarar(avisos[i].texto)));
    assert.strictEqual(JSON.parse(linhas.find((l) => l.startsWith('json: ')).slice(6)).texto, R.mascarar(avisos[i].texto));
    // O assunto não leva nada do texto do aviso.
    assert.match(assuntoDe(ins), /^\[ITAU-AVISO\] #\d{6} /);
  });
});

test('texto hostil na planilha: nenhuma linha vira fórmula e o e-mail continua sendo o registro', () => {
  const amb = ambiente();
  amb.ctx.criarPlanilha();
  const { resposta } = enviar(amb);
  assert.strictEqual(resposta.ok, true);
  amb.ctx.processar(); // o ambiente confere que toda gravação é RAW (ambiente.js)
  const pl = amb.sheets.planilhas[amb.props.PLANILHA_ID];
  const movs = P.lerMovimentos(pl.ler(P.ABA.MOV)).movs;
  assert.ok(movs.length >= 1);
  movs.forEach((m) => {
    assert.strictEqual(typeof m.quem, 'string');
    assert.strictEqual(typeof m.descricao, 'string');
    assert.ok(m.descricao.length <= 300, 'descrição limitada');
  });
  assert.strictEqual(amb.inseridos.length, HOSTIS.length, 'os e-mails não dependem da planilha');
});
