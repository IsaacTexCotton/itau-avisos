'use strict';
// Quando o app e o emulador precisam rodar num PR (ferramentas/mudancas.js). Na dúvida, roda.
const test = require('node:test');
const assert = require('node:assert');
const { afetaOApp } = require('../../ferramentas/mudancas.js');

test('só documento, script e as ferramentas de checagem: o app não é afetado', () => {
  assert.strictEqual(afetaOApp(['docs/plano-correcoes-campo.md']), false);
  assert.strictEqual(afetaOApp(['CHANGELOG.md', 'CLAUDE.md', 'README.md']), false);
  assert.strictEqual(afetaOApp(['script/src/Codigo.js', 'script/test/hostil.test.js']), false);
  assert.strictEqual(afetaOApp(['ferramentas/checagens.js', 'ferramentas/versao.js', 'ferramentas/mudancas.js']), false);
  assert.strictEqual(afetaOApp(['docs/a.md', 'script/src/Regras.js', 'CHANGELOG.md']), false);
});

test('qualquer coisa que o app, o core ou o emulador usam afeta', () => {
  [
    'app/src/main/java/app/itauavisos/OuvinteItau.kt', 'core/src/main/kotlin/app/itauavisos/core/FiltroItau.kt',
    'emulador/avisos-falsos/build.gradle.kts', 'ferramentas/emulador-leitura.sh', 'ferramentas/chave-teste.sh',
    'build.gradle.kts', 'gradle/wrapper/gradle-wrapper.properties', 'gradle.properties', 'settings.gradle.kts',
    '.github/workflows/checagens.yml', '.github/workflows/publicar.yml',
    'exemplos/mascara.tsv', 'exemplos/pedido-app.json' // o teste do app lê estes exemplos
  ].forEach((f) => assert.strictEqual(afetaOApp([f]), true, f));
});

test('um arquivo que afeta no meio de vários que não afetam basta para rodar', () => {
  assert.strictEqual(afetaOApp(['docs/a.md', 'app/build.gradle.kts', 'script/src/Codigo.js']), true);
});

test('na dúvida, roda: lista vazia, linhas em branco e nomes estranhos', () => {
  assert.strictEqual(afetaOApp([]), true);
  assert.strictEqual(afetaOApp(['', '  ']), true);
  assert.strictEqual(afetaOApp(['docs/../app/x.kt']), true);
  assert.strictEqual(afetaOApp(['scripts/novo.sh']), true);
  assert.strictEqual(afetaOApp(['docs']), true);
});
