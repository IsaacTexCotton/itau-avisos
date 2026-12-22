'use strict';
const test = require('node:test');
const assert = require('node:assert');
const { logaChave, pareceSegredo } = require('../../ferramentas/checagens.js');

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

test('checagem recusa as autorizações do Google e o ID da implantação', () => {
  // Montados aqui para não escrever nada com cara de segredo no código.
  assert.ok(pareceSegredo('x = AKfyc' + 'b'.repeat(50)));
  assert.ok(pareceSegredo('"refresh_token": "1/' + '/0' + 'a'.repeat(60) + '"'));
  assert.ok(pareceSegredo('ya29' + '.' + 'a'.repeat(40)));
  assert.ok(pareceSegredo('GOCSPX' + '-' + 'a'.repeat(28)));
  assert.ok(!pareceSegredo('O endereço tem AKfyc no começo; o da autorização, 1//0.'));
});
