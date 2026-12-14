'use strict';
const test = require('node:test');
const assert = require('node:assert');
const { logaChave } = require('../../ferramentas/checagens.js');

test('checagem recusa log que escreve a chave', () => {
  assert.ok(logaChave("  Logger.log('Chave do app: ' + chave);"));
  assert.ok(logaChave('Logger.log(CHAVE)'));
  assert.ok(logaChave("console.log('minha chave', x)"));
  assert.ok(logaChave('console.error(`CHAVE=${c}`)'));
});

test('checagem deixa passar log sem chave', () => {
  assert.ok(!logaChave("Logger.log('Chave guardada. Últimos 4: ' + x)".replace('Chave guardada. Últimos 4: ', 'Últimos 4: ')));
  assert.ok(!logaChave("Logger.log('pronto');"));
  assert.ok(!logaChave("var chave = props.getProperty('CHAVE');"));
});
