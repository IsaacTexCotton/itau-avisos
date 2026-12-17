'use strict';
// Os dois apps de avisos falsos do emulador (com.itau e com.itau.teste) usam o mesmo código e o mesmo manifesto; o segundo
// tem cópias dos arquivos. Se um mudar e o outro não, o caso 12 testaria outra coisa.
const test = require('node:test');
const assert = require('node:assert');
const fs = require('node:fs');
const path = require('node:path');

const raiz = path.join(__dirname, '..', '..', 'emulador');
const ler = (app, rel) => fs.readFileSync(path.join(raiz, app, 'src', 'main', rel), 'utf8');

test('o app de avisos falsos de outro pacote tem o mesmo código e o mesmo manifesto', () => {
  for (const rel of ['java/app/itauavisos/falso/Postar.kt', 'AndroidManifest.xml']) {
    assert.strictEqual(ler('avisos-falsos-outro', rel), ler('avisos-falsos', rel), rel);
  }
});
