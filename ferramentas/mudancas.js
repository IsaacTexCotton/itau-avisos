'use strict';
/**
 * Diz se uma lista de arquivos mudados pode afetar o app (e, por isso, o emulador).
 * Usado pelo workflow "Checagens": num PR, os jobs `app` e `emulador` só rodam quando isto devolve true.
 * Na main eles rodam sempre. Na dúvida, roda: lista vazia, nome estranho ou qualquer arquivo fora da lista
 * de "seguros" contam como "afeta".
 *
 * O emulador (o job mais caro, uns 30 minutos) tem uma regra a mais: além do que não afeta o app, também não é afetado por
 * mudança só de teste (`app/src/test`, `core/src/test`) nem de `exemplos/`, porque ele roda o APK e não os testes.
 *
 * Uso: git diff --name-only BASE...HEAD | node ferramentas/mudancas.js [emulador]   (imprime "true" ou "false";
 * sem argumento responde pelo app, com "emulador" responde pelo emulador)
 */

// Só o que comprovadamente não entra no APK, nos testes do app nem no emulador.
// `exemplos/` NÃO está aqui: o teste do app lê exemplos/mascara.tsv e exemplos/pedido-app.json.
const SEGUROS = [
  /^docs\/[^.][^]*$/,
  /^script\/[^.][^]*$/,
  /^[^/]+\.md$/,
  /^ferramentas\/(checagens|versao|mudancas|publicar-script)\.js$/,
  /^\.github\/workflows\/publicar-script\.yml$/
];

// Além dos seguros: o que só os testes e os exemplos usam, e que o emulador nunca executa.
const SO_TESTE = [/^(app|core)\/src\/test\/[^.][^]*$/, /^exemplos\/[^.][^]*$/];

function afeta(arquivos, ignorados) {
  const lista = (arquivos || []).map((a) => String(a).trim()).filter(Boolean);
  if (lista.length === 0) return true;
  return lista.some((f) => f.includes('..') || !ignorados.some((re) => re.test(f)));
}

function afetaOApp(arquivos) { return afeta(arquivos, SEGUROS); }
function afetaOEmulador(arquivos) { return afeta(arquivos, SEGUROS.concat(SO_TESTE)); }

if (require.main === module) {
  const entrada = require('node:fs').readFileSync(0, 'utf8').split('\n');
  const decide = process.argv[2] === 'emulador' ? afetaOEmulador : afetaOApp;
  process.stdout.write(decide(entrada) ? 'true\n' : 'false\n');
}

module.exports = { afetaOApp, afetaOEmulador };
