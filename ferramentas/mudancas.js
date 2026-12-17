'use strict';
/**
 * Diz se uma lista de arquivos mudados pode afetar o app (e, por isso, o emulador).
 * Usado pelo workflow "Checagens": num PR, os jobs `app` e `emulador` só rodam quando isto devolve true.
 * Na main eles rodam sempre. Na dúvida, roda: lista vazia, nome estranho ou qualquer arquivo fora da lista
 * de "seguros" contam como "afeta".
 *
 * Uso: git diff --name-only BASE...HEAD | node ferramentas/mudancas.js   (imprime "true" ou "false")
 */

// Só o que comprovadamente não entra no APK, nos testes do app nem no emulador.
// `exemplos/` NÃO está aqui: o teste do app lê exemplos/mascara.tsv e exemplos/pedido-app.json.
const SEGUROS = [
  /^docs\/[^.][^]*$/,
  /^script\/[^.][^]*$/,
  /^[^/]+\.md$/,
  /^ferramentas\/(checagens|versao|mudancas)\.js$/
];

function afetaOApp(arquivos) {
  const lista = (arquivos || []).map((a) => String(a).trim()).filter(Boolean);
  if (lista.length === 0) return true;
  return lista.some((f) => f.includes('..') || !SEGUROS.some((re) => re.test(f)));
}

if (require.main === module) {
  const entrada = require('node:fs').readFileSync(0, 'utf8').split('\n');
  process.stdout.write(afetaOApp(entrada) ? 'true\n' : 'false\n');
}

module.exports = { afetaOApp };
