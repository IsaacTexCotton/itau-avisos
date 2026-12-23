'use strict';
// Quando o app e o emulador precisam rodar num PR (ferramentas/mudancas.js). Na dúvida, roda.
const test = require('node:test');
const assert = require('node:assert');
const { afetaOApp, afetaOEmulador } = require('../../ferramentas/mudancas.js');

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

test('o emulador também não roda por mudança só de teste, exemplo, documento ou script', () => {
  assert.strictEqual(afetaOEmulador(['app/src/test/java/app/itauavisos/FunilLeituraAppTest.kt']), false);
  assert.strictEqual(afetaOEmulador(['core/src/test/kotlin/app/itauavisos/core/PacoteParecidoTest.kt', 'exemplos/mascara.tsv']), false);
  assert.strictEqual(afetaOEmulador(['docs/a.md', 'script/src/Regras.js', 'exemplos/pedido-app.json']), false);
  // Mas o app continua sendo testado quando só o teste ou o exemplo mudam (o teste do app lê os exemplos).
  assert.strictEqual(afetaOApp(['app/src/test/java/app/itauavisos/FunilLeituraAppTest.kt']), true);
  assert.strictEqual(afetaOApp(['exemplos/pedido-app.json']), true);
});

test('o emulador roda quando o código do app, do core ou do emulador muda, e na dúvida', () => {
  [
    'app/src/main/java/app/itauavisos/OuvinteItau.kt', 'app/src/emulador/AndroidManifest.xml', 'app/build.gradle.kts',
    'core/src/main/kotlin/app/itauavisos/core/FiltroItau.kt', 'core/build.gradle.kts', 'build.gradle.kts',
    'emulador/servidor-falso.js', 'ferramentas/emulador-leitura.sh', 'ferramentas/emulador-release.sh',
    '.github/workflows/checagens.yml', 'gradle/wrapper/gradle-wrapper.properties'
  ].forEach((f) => assert.strictEqual(afetaOEmulador([f]), true, f));
  assert.strictEqual(afetaOEmulador(['docs/a.md', 'app/src/main/res/values/strings.xml']), true);
  assert.strictEqual(afetaOEmulador([]), true);
  assert.strictEqual(afetaOEmulador(['app/src/test/../main/x.kt']), true);
});

test('a publicação do script não afeta o app; a do app e as Checagens continuam afetando', () => {
  assert.strictEqual(afetaOApp(['ferramentas/publicar-script.js', '.github/workflows/publicar-script.yml', 'docs/publicar-script.md']), false);
  assert.strictEqual(afetaOApp(['.github/workflows/publicar.yml']), true);
  assert.strictEqual(afetaOApp(['.github/workflows/outro.yml']), true);
});
