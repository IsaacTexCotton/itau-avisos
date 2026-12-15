'use strict';
const test = require('node:test');
const assert = require('node:assert');
const fs = require('node:fs');
const path = require('node:path');
const { lerVersao, secaoDoChangelog, avaliar } = require('../../ferramentas/versao.js');

const LOG = '# Registro\n\n## [Não publicado]\n\n## [0.4.3] - 2027-01-02\n- coisa nova\n\n## [0.4.2] - 2026-12-15\n- antiga\n';

test('lê a versão do build.gradle.kts de verdade', () => {
  const v = lerVersao(fs.readFileSync(path.join(__dirname, '../../app/build.gradle.kts'), 'utf8'));
  assert.ok(Number.isInteger(v.codigo) && v.codigo > 0);
  assert.match(v.nome, /^\d+\.\d+\.\d+$/);
});

test('lê versionCode simples e com a propriedade de teste', () => {
  assert.deepStrictEqual(lerVersao('versionCode = 16\n versionName = "0.4.1"'), { codigo: 16, nome: '0.4.1' });
  assert.deepStrictEqual(
    lerVersao('versionCode = (findProperty("versaoCodigoTeste") as String?)?.toInt() ?: 17\nversionName = "0.4.2"'),
    { codigo: 17, nome: '0.4.2' });
});

test('seção do CHANGELOG vai até a próxima versão', () => {
  assert.strictEqual(secaoDoChangelog(LOG, '0.4.3'), '- coisa nova');
  assert.strictEqual(secaoDoChangelog(LOG, '0.4.2'), '- antiga');
  assert.strictEqual(secaoDoChangelog(LOG, '0.9.9'), null);
});

test('sem nenhuma versão publicada, basta a seção no CHANGELOG', () => {
  assert.deepStrictEqual(avaliar({ atual: { codigo: 17, nome: '0.4.2' }, publicadas: [], mudouDesdeATag: false, changelog: LOG }), []);
  assert.strictEqual(avaliar({ atual: { codigo: 18, nome: '0.5.0' }, publicadas: [], mudouDesdeATag: false, changelog: LOG }).length, 1);
});

test('versão já publicada: passa sem mudança no app, falha com mudança', () => {
  const publicadas = [{ nome: '0.4.2', codigo: 17 }];
  assert.deepStrictEqual(avaliar({ atual: { codigo: 17, nome: '0.4.2' }, publicadas, mudouDesdeATag: false, changelog: LOG }), []);
  const p = avaliar({ atual: { codigo: 17, nome: '0.4.2' }, publicadas, mudouDesdeATag: true, changelog: LOG });
  assert.strictEqual(p.length, 1);
  assert.match(p[0], /suba versionCode/);
});

test('versão nova precisa de versionCode maior que todas as publicadas', () => {
  const publicadas = [{ nome: '0.4.2', codigo: 17 }, { nome: '0.4.3', codigo: 18 }];
  const p = avaliar({ atual: { codigo: 18, nome: '0.4.4' }, publicadas, mudouDesdeATag: false, changelog: LOG + '\n## [0.4.4]\n- x\n' });
  assert.strictEqual(p.length, 1);
  assert.match(p[0], /não é maior que 18/);
  assert.deepStrictEqual(avaliar({ atual: { codigo: 19, nome: '0.4.4' }, publicadas, mudouDesdeATag: false, changelog: LOG + '\n## [0.4.4]\n- x\n' }), []);
});
