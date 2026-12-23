'use strict';
// A publicação automática do script (ferramentas/publicar-script.js) contra um Google imitado: nada aqui usa a internet.
const test = require('node:test');
const assert = require('node:assert');
const fs = require('node:fs');
const path = require('node:path');
const { publicar, lerAutorizacao, lerIdScript, lerIdImplantacao, lerArquivos, ESCOPOS } = require('../../ferramentas/publicar-script.js');

// IDs e credenciais inventados, montados aqui para não parecerem segredos no código.
const ID_SCRIPT = '1' + 'a'.repeat(56);
const ID_IMPLANTACAO = 'AKfycb' + 'x'.repeat(50);
const RENOVACAO = 'renovacao-' + 'r'.repeat(30);
const ACESSO = 'acesso-' + 't'.repeat(30);
const SECRETO = 'cliente-' + 's'.repeat(20);
const AUTORIZACAO = JSON.stringify({
  tokens: { default: { client_id: 'cliente', client_secret: SECRETO, type: 'authorized_user', refresh_token: RENOVACAO } },
}, null, 2);

const manifesto = (extra = {}) => JSON.stringify(Object.assign(
  { timeZone: 'America/Sao_Paulo', oauthScopes: ['a', 'b'], webapp: { executeAs: 'USER_DEPLOYING', access: 'ANYONE_ANONYMOUS' } }, extra));
const js = (name, source) => ({ name, type: 'SERVER_JS', source });
const mf = (extra) => ({ name: 'appsscript', type: 'JSON', source: manifesto(extra) });

const ANTIGO = [js('Codigo', "var VERSAO_SCRIPT = '0.8.0';\n"), js('Regras', 'antiga'), mf()];
const NOVO = [js('Codigo', "var VERSAO_SCRIPT = '0.11.0';\n"), js('Regras', 'nova'), js('Extrato', 'extrato'), mf()];

/** Google imitado: um projeto, versões que não mudam e uma implantação. `quebrar(metodo, caminho, n)` força respostas. */
function google({ head = ANTIGO, publicado = ANTIGO, escopo = ESCOPOS.join(' '), quebrar = () => null, saude = () => '{"ok":false,"erro":"formato_invalido"}', webapp = true, semVersao = false } = {}) {
  const g = { head, versoes: { 7: publicado }, ultima: 7, implantada: semVersao ? undefined : 7, pedidos: [], descricoes: [] };
  const conta = {};
  const resposta = (status, corpo) => ({ ok: status < 400, status, text: async () => (typeof corpo === 'string' ? corpo : JSON.stringify(corpo)) });
  g.fetch = async (url, op = {}) => {
    const u = new URL(url);
    const metodo = op.method || 'GET';
    const caminho = u.pathname.replace(`/v1/projects/${ID_SCRIPT}`, '').replace(ID_IMPLANTACAO, 'IMPL') + u.search;
    const nome = `${metodo} ${caminho}`;
    g.pedidos.push(nome);
    conta[nome] = (conta[nome] || 0) + 1;
    const forcada = quebrar(nome, conta[nome], g);
    if (forcada instanceof Error) throw forcada;
    if (forcada) return resposta(...forcada);
    if (u.host === 'oauth2.googleapis.com') {
      assert.strictEqual(new URLSearchParams(op.body).get('refresh_token'), RENOVACAO);
      return resposta(200, { access_token: ACESSO, scope: escopo });
    }
    if (u.host === 'script.google.com') {
      assert.strictEqual(op.body, '{}');
      return resposta(200, saude(g));
    }
    assert.strictEqual(u.host, 'script.googleapis.com');
    assert.strictEqual(op.headers.authorization, `Bearer ${ACESSO}`);
    const corpo = op.body && JSON.parse(op.body);
    if (nome === 'GET /content') return resposta(200, { files: g.head });
    if (metodo === 'GET' && caminho.startsWith('/content?versionNumber=')) return resposta(200, { files: g.versoes[u.searchParams.get('versionNumber')] });
    if (nome === 'PUT /content') { g.head = corpo.files; return resposta(200, {}); }
    if (nome === 'GET /versions?pageSize=200') {
      return resposta(200, { versions: Object.keys(g.versoes).map((n) => ({ versionNumber: Number(n), description: g.descricoes[n - 8] })) });
    }
    if (nome === 'POST /versions') {
      g.versoes[++g.ultima] = g.head; g.descricoes.push(corpo.description);
      return resposta(200, { versionNumber: g.ultima });
    }
    if (caminho === '/deployments/IMPL') {
      if (metodo === 'PUT') {
        assert.strictEqual(corpo.deploymentConfig.scriptId, ID_SCRIPT);
        assert.strictEqual(corpo.deploymentConfig.manifestFileName, 'appsscript');
        g.implantada = corpo.deploymentConfig.versionNumber;
      }
      return resposta(200, {
        deploymentConfig: { versionNumber: g.implantada, description: 'x' },
        entryPoints: webapp ? [{ entryPointType: 'WEB_APP' }] : [],
      });
    }
    throw new Error('pedido inesperado: ' + nome);
  };
  return g;
}

const SEGREDOS = { SCRIPT_AUTORIZACAO: AUTORIZACAO, SCRIPT_ID: ID_SCRIPT, SCRIPT_IMPLANTACAO: ID_IMPLANTACAO };
async function rodar(g, { arquivos = NOVO, env = SEGREDOS, peloBotao = false } = {}) {
  const linhas = [];
  const mascarados = [];
  let erro = null, r = null;
  try {
    r = await publicar({ env, arquivos, commit: 'abc1234', peloBotao, fetch: g.fetch, dormir: async () => {}, registrar: (l) => linhas.push(l), mascarar: (v) => mascarados.push(v) });
  } catch (e) { erro = e; }
  const tudo = linhas.join('\n') + (erro ? erro.message : '');
  for (const s of [ID_SCRIPT, ID_IMPLANTACAO, RENOVACAO, ACESSO, SECRETO]) assert.ok(!tudo.includes(s), 'segredo no registro');
  return { r, erro, linhas, mascarados };
}
const mexeu = (g) => g.pedidos.some((p) => /^(PUT|POST) \/(content|versions|deployments)/.test(p));

test('publica: troca os arquivos, cria a versão e atualiza a MESMA implantação', async () => {
  const g = google();
  const { r, erro, mascarados } = await rodar(g);
  assert.ifError(erro);
  assert.deepStrictEqual(r, { publicado: true, script: '0.11.0', versao: 8, anterior: 7 });
  assert.deepStrictEqual(g.head, NOVO);
  assert.strictEqual(g.implantada, 8);
  assert.deepStrictEqual(g.descricoes, ['Script 0.11.0 (abc1234)']);
  assert.ok(!g.pedidos.some((p) => p.startsWith('POST /deployments')), 'nunca cria implantação nova');
  for (const s of [ID_SCRIPT, ID_IMPLANTACAO, RENOVACAO, ACESSO, SECRETO]) assert.ok(mascarados.includes(s));
});

test('já publicado: não muda nada', async () => {
  const g = google({ head: NOVO, publicado: NOVO });
  const { r, erro } = await rodar(g);
  assert.ifError(erro);
  assert.strictEqual(r.publicado, false);
  assert.ok(!mexeu(g));
});

test('fim de linha, linha em branco no fim e ordem do JSON não contam como mudança', async () => {
  const outro = NOVO.map((f) => (f.type === 'JSON'
    ? { ...f, source: JSON.stringify(Object.fromEntries(Object.entries(JSON.parse(f.source)).reverse()), null, 4) }
    : { ...f, source: f.source.trimEnd().replace(/\n/g, '\r\n') }));
  const g = google({ head: outro, publicado: outro });
  assert.strictEqual((await rodar(g)).r.publicado, false);
});

test('colado no editor mas não implantado: publica', async () => {
  const g = google({ head: NOVO, publicado: ANTIGO });
  const { r, erro } = await rodar(g);
  assert.ifError(erro);
  assert.strictEqual(r.publicado, true);
  assert.notDeepStrictEqual(g.versoes[g.implantada], ANTIGO);
});

test('o editor tem algo que nenhuma versão guarda: guarda uma cópia antes de trocar', async () => {
  const mexido = [js('Codigo', 'mexido à mão'), ANTIGO[1], ANTIGO[2]];
  const g = google({ head: mexido });
  const { r, erro } = await rodar(g);
  assert.ifError(erro);
  assert.deepStrictEqual(g.versoes[8], mexido);
  assert.match(g.descricoes[0], /Cópia/);
  assert.strictEqual(r.versao, 9);
  assert.strictEqual(g.implantada, 9);
});

test('arquivo que só existe no Google: para antes de mexer', async () => {
  const g = google({ head: [...ANTIGO, js('MeuTeste', 'x')] });
  const { erro } = await rodar(g);
  assert.match(erro.message, /arquivo/);
  assert.ok(!erro.message.includes('MeuTeste'), 'o nome não vai para o registro público');
  assert.ok(!mexeu(g));
});

test('"Código" com acento é o Codigo do repositório; os dois juntos param', async () => {
  const comAcento = [js('Código', ANTIGO[0].source), ANTIGO[1], ANTIGO[2]];
  const g = google({ head: comAcento, publicado: comAcento });
  assert.ifError((await rodar(g)).erro);
  assert.deepStrictEqual(g.head, NOVO);
  const g2 = google({ head: [...ANTIGO, js('Código', 'x')] });
  assert.ok((await rodar(g2)).erro);
  assert.ok(!mexeu(g2));
});

test('permissão nova do Google: para antes de mexer e diz o que fazer', async () => {
  const g = google();
  const { erro } = await rodar(g, { arquivos: [NOVO[0], NOVO[1], NOVO[2], mf({ oauthScopes: ['a', 'b', 'c'] })] });
  assert.match(erro.message, /permissão nova/);
  assert.ok(!mexeu(g));
});

test('falta segredo: diz qual, sem chamar o Google', async () => {
  for (const nome of Object.keys(SEGREDOS)) {
    const g = google();
    const { erro } = await rodar(g, { env: { ...SEGREDOS, [nome]: '' } });
    assert.match(erro.message, new RegExp(nome));
    assert.deepStrictEqual(g.pedidos, []);
  }
});

test('autorização vencida ou cancelada', async () => {
  const g = google({ quebrar: (n) => (n.includes('/token') ? [400, { error: 'invalid_grant', error_description: 'segredo' }] : null) });
  const { erro } = await rodar(g);
  assert.match(erro.message, /venceu ou foi cancelada/);
});

test('autorização com permissão de menos ou de mais é recusada', async () => {
  const menos = google({ escopo: ESCOPOS[0] });
  assert.match((await rodar(menos)).erro.message, /duas permissões/);
  const mais = google({ escopo: ESCOPOS.join(' ') + ' https://www.googleapis.com/auth/cloud-platform' });
  assert.match((await rodar(mais)).erro.message, /mais do que/);
  assert.ok(!mexeu(menos) && !mexeu(mais));
});

test('API do Apps Script desligada na conta', async () => {
  const g = google({ quebrar: (n) => (n.startsWith('GET /deployments') ? [403, { error: { status: 'PERMISSION_DENIED', message: 'User has not enabled the Apps Script API. Enable it by visiting x' } }] : null) });
  assert.match((await rodar(g)).erro.message, /API do Google Apps Script/);
});

test('implantação de teste ou que não é app da Web é recusada', async () => {
  for (const op of [{ semVersao: true }, { webapp: false }]) {
    const g = google(op);
    assert.ok((await rodar(g)).erro);
    assert.ok(!mexeu(g));
  }
});

test('falha no meio: volta sozinho ao código e à versão de antes', async () => {
  const casos = {
    versao: (n) => (n === 'POST /versions' ? [429, { error: { status: 'RESOURCE_EXHAUSTED' } }] : null),
    rede: (n) => (n === 'POST /versions' ? new Error('caiu') : null),
    implantacao: (n, i) => (n === 'PUT /deployments/IMPL' && i <= 3 ? [500, {}] : null),
    conferencia: (n) => (n === 'GET /content?versionNumber=8' ? [200, { files: ANTIGO }] : null),
  };
  for (const [nome, quebrar] of Object.entries(casos)) {
    const g = google({ quebrar });
    const { erro } = await rodar(g);
    assert.ok(erro, nome);
    assert.match(erro.message, /voltou/, nome);
    assert.deepStrictEqual(g.head, ANTIGO, nome);
    assert.strictEqual(g.implantada, 7, nome);
  }
});

test('criar versão nunca é repetido: cada tentativa gastaria uma das 200 versões', async () => {
  const g = google({ quebrar: (n) => (n === 'POST /versions' ? [503, {}] : null) });
  await rodar(g);
  assert.strictEqual(g.pedidos.filter((p) => p === 'POST /versions').length, 1);
});

test('o Google diz que trocou mas a implantação ficou na antiga: volta', async () => {
  const g = google({ quebrar: (n, i) => (n === 'PUT /deployments/IMPL' && i === 1 ? [200, {}] : null) });
  assert.match((await rodar(g)).erro.message, /não é o que foi enviado.*voltou/);
  assert.deepStrictEqual(g.head, ANTIGO);
});

test('a volta do endereço não depende da volta do editor', async () => {
  const g = google({
    saude: (x) => (x.implantada === 7 ? '{"ok":false,"erro":"chave_invalida"}' : '<html>erro</html>'),
    quebrar: (n, i) => (n === 'PUT /content' && i > 1 ? [503, {}] : null),
  });
  assert.match((await rodar(g)).erro.message, /desfazer os arquivos do editor: volte à mão/);
  assert.strictEqual(g.implantada, 7);
});

test('publicação cortada no meio e a seguinte falha: o editor volta ao que estava no ar, não ao código novo', async () => {
  const g = google({ head: NOVO, publicado: ANTIGO, quebrar: (n) => (n === 'PUT /deployments/IMPL' ? [500, {}] : null) });
  assert.ok((await rodar(g)).erro);
  assert.deepStrictEqual(g.head, ANTIGO);
});

test('versão desfeita não volta ao ar no próximo envio; o botão tenta de novo', async () => {
  const g = google();
  assert.ifError((await rodar(g)).erro);
  g.implantada = 7; g.head = ANTIGO; // o Isaac voltou à mão
  const antes = g.pedidos.length;
  const { erro } = await rodar(g);
  assert.match(erro.message, /já foi enviado antes e não ficou no ar/);
  assert.ok(!g.pedidos.slice(antes).some((p) => /^(PUT|POST) \/(content|versions|deployments)/.test(p)));
  assert.ifError((await rodar(g, { peloBotao: true })).erro);
  assert.strictEqual(g.implantada, 9);
});

test('desfeita à mão com "Nova versão", ou numa segunda página de versões: também não volta sozinha', async () => {
  const g = google();
  assert.ifError((await rodar(g)).erro);
  g.head = ANTIGO; g.versoes[9] = ANTIGO; g.ultima = 9; g.implantada = 9;
  assert.match((await rodar(g)).erro.message, /não ficou no ar/);
  const g2 = google({ quebrar: (n) => {
    if (n === 'GET /versions?pageSize=200') return [200, { versions: [], nextPageToken: 'p2' }];
    return n === 'GET /versions?pageSize=200&pageToken=p2' ? [200, { versions: [{ versionNumber: 3, description: 'Script 0.11.0 (x)' }] }] : null;
  } });
  assert.match((await rodar(g2)).erro.message, /não ficou no ar/);
  assert.ok(!mexeu(g2));
});

test('publicação cortada entre criar a versão e implantar: o aviso diz que o editor está diferente', async () => {
  const g = google({ head: NOVO });
  g.versoes[8] = NOVO; g.ultima = 8; g.descricoes.push('Script 0.11.0 (x)');
  assert.match((await rodar(g)).erro.message, /editor está diferente/);
  assert.ifError((await rodar(g, { peloBotao: true })).erro);
});

test('já publicado mas o endereço não responde: avisa', async () => {
  const g = google({ head: NOVO, publicado: NOVO, saude: () => '<html></html>' });
  const { linhas } = await rodar(g);
  assert.ok(linhas.some((l) => l.startsWith('::warning::')));
});

test('se nem a volta funcionar, diz como voltar à mão', async () => {
  const g = google({ quebrar: (n, i) => ((n === 'POST /versions' || (n === 'PUT /content' && i > 1)) ? [500, {}] : null) });
  assert.match((await rodar(g)).erro.message, /à mão/);
});

test('o app respondia e parou de responder depois de publicar: volta', async () => {
  const g = google({ saude: (x) => (x.implantada === 7 ? '{"ok":false,"erro":"chave_invalida"}' : '<html>erro</html>') });
  const { erro } = await rodar(g);
  assert.match(erro.message, /voltou/);
  assert.strictEqual(g.implantada, 7);
});

test('o endereço já não respondia daqui antes: publica e só avisa', async () => {
  const g = google({ saude: () => '<html>entre na conta</html>' });
  const { r, erro, linhas } = await rodar(g);
  assert.ifError(erro);
  assert.strictEqual(r.publicado, true);
  assert.ok(linhas.some((l) => l.startsWith('::warning::')));
});

test('erro passageiro do Google é tentado de novo', async () => {
  const g = google({ quebrar: (n, i) => (n === 'GET /content' && i < 3 ? [503, {}] : null) });
  assert.ifError((await rodar(g)).erro);
});

test('lê os segredos do jeito que são copiados', () => {
  assert.strictEqual(lerAutorizacao(AUTORIZACAO).refresh_token, RENOVACAO);
  // O terminal pode quebrar a linha no meio do valor.
  assert.strictEqual(lerAutorizacao(AUTORIZACAO.replace('rrrr', 'rr\r\nrr')).refresh_token, RENOVACAO);
  assert.throws(() => lerAutorizacao(AUTORIZACAO.replace('rrrr', 'rr\\nrr')), /SCRIPT_AUTORIZACAO/);
  assert.throws(() => lerAutorizacao('oi'), /SCRIPT_AUTORIZACAO/);
  assert.throws(() => lerAutorizacao('{"tokens":{}}'), /SCRIPT_AUTORIZACAO/);
  assert.strictEqual(lerIdScript(` ${ID_SCRIPT}\n`), ID_SCRIPT);
  assert.strictEqual(lerIdScript(`https://script.google.com/u/0/home/projects/${ID_SCRIPT}/edit`), ID_SCRIPT);
  assert.strictEqual(lerIdImplantacao(ID_IMPLANTACAO), ID_IMPLANTACAO);
  assert.strictEqual(lerIdImplantacao(`https://script.google.com/macros/s/${ID_IMPLANTACAO}/exec`), ID_IMPLANTACAO);
  assert.throws(() => lerIdImplantacao(`https://script.google.com/macros/s/${ID_IMPLANTACAO}/dev`), /SCRIPT_IMPLANTACAO/);
  assert.throws(() => lerIdScript(ID_IMPLANTACAO), /SCRIPT_ID/);
  assert.throws(() => lerIdImplantacao(ID_SCRIPT), /SCRIPT_IMPLANTACAO/);
  assert.throws(() => lerIdScript('../../outro?x=1'), /SCRIPT_ID/);
});

test('os arquivos de verdade: só os do script, com o manifesto', () => {
  const nomes = lerArquivos(path.join(__dirname, '../src')).map((f) => `${f.name}:${f.type}`).sort();
  assert.deepStrictEqual(nomes, ['Codigo:SERVER_JS', 'Extrato:SERVER_JS', 'Movimentos:SERVER_JS', 'Planilha:SERVER_JS', 'Regras:SERVER_JS', 'appsscript:JSON']);
});

test('o workflow: segredos só no passo de publicar, só na main, nada de pull_request e actions presas ao commit', () => {
  const y = fs.readFileSync(path.join(__dirname, '../../.github/workflows/publicar-script.yml'), 'utf8').replace(/^\s*#.*$/gm, '');
  assert.ok(!/pull_request/.test(y));
  assert.match(y, /workflow_run\.event == 'push'/);
  assert.match(y, /head_repository\.full_name == github\.repository/);
  assert.match(y, /github\.ref == 'refs\/heads\/main'/);
  assert.match(y, /^permissions: \{\}$/m);
  assert.ok(!/: write/.test(y));
  for (const m of y.matchAll(/uses: *(\S+)/g)) assert.match(m[1], /@[0-9a-f]{40}$/, m[1]);
  // Os três segredos aparecem uma vez cada, todos depois do último "- name:" ou "- uses:".
  const ultimo = y.slice(Math.max(y.lastIndexOf('- name:'), y.lastIndexOf('- uses:')));
  assert.strictEqual((y.match(/secrets\./g) || []).length, 3);
  assert.strictEqual((ultimo.match(/secrets\./g) || []).length, 3);
  assert.ok(!/\$\{\{/.test(ultimo.split('run:')[1]), 'nada de expressão dentro do comando');
});
