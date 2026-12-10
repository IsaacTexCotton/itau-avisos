'use strict';
// Roda Codigo.js + Regras.js com imitações dos serviços do Google,
// para testar o contrato de ponta a ponta sem a conta real.
const test = require('node:test');
const assert = require('node:assert');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const { CHAVE, avisoExemplo, envioExemplo } = require('./exemplos.js');

function ambiente({ falharGmail = false } = {}) {
  const props = { CHAVE };
  const inseridos = [];
  const marcadores = [];
  const ctx = {
    JSON, Date, Math, Object, Array, String, Number, Buffer,
    PropertiesService: {
      getScriptProperties: () => ({
        getProperty: (k) => (k in props ? props[k] : null),
        setProperty: (k, v) => { props[k] = String(v); },
        getProperties: () => Object.assign({}, props),
        setProperties: (o) => Object.assign(props, o)
      })
    },
    LockService: { getScriptLock: () => ({ tryLock: () => true, releaseLock: () => {} }) },
    CacheService: { getScriptCache: () => ({ get: () => null, put: () => {} }) },
    ContentService: {
      MimeType: { JSON: 'json' },
      createTextOutput: (s) => ({ texto: s, setMimeType() { return this; } })
    },
    Session: { getEffectiveUser: () => ({ getEmail: () => 'eu@exemplo.com' }) },
    Utilities: {
      Charset: { UTF_8: 'utf8' },
      base64Encode: (s) => Buffer.from(s, 'utf8').toString('base64'),
      base64EncodeWebSafe: (s) => Buffer.from(s, 'utf8').toString('base64url'),
      getUuid: () => '00000000-0000-0000-0000-000000000000'
    },
    Gmail: {
      Users: {
        Labels: {
          list: () => ({ labels: marcadores }),
          create: (l) => { const n = Object.assign({ id: 'Label_1' }, l); marcadores.push(n); return n; }
        },
        Messages: {
          insert: (msg) => {
            if (falharGmail) throw new Error('falha simulada');
            inseridos.push(msg);
            return { id: 'msg' + inseridos.length };
          }
        }
      }
    }
  };
  vm.createContext(ctx);
  for (const f of ['Regras.js', 'Codigo.js']) {
    vm.runInContext(fs.readFileSync(path.join(__dirname, '..', 'src', f), 'utf8'), ctx, { filename: f });
  }
  const post = (corpo) => JSON.parse(ctx.doPost({ postData: { contents: typeof corpo === 'string' ? corpo : JSON.stringify(corpo) } }).texto);
  return { post, props, inseridos, marcadores, ctx };
}

test('envio normal cria um e-mail por aviso, com o marcador', () => {
  const amb = ambiente();
  const r = amb.post(envioExemplo());
  assert.strictEqual(r.ok, true);
  assert.deepStrictEqual(r.resultados, [{ id: avisoExemplo().id, situacao: 'criado', gmail_id: 'msg1' }]);
  assert.strictEqual(amb.inseridos.length, 1);
  assert.deepStrictEqual([...amb.inseridos[0].labelIds], ['Label_1', 'UNREAD']);
  assert.strictEqual(amb.marcadores[0].name, 'Itaú/Avisos');
  const mime = Buffer.from(amb.inseridos[0].raw, 'base64url').toString('utf8');
  assert.match(mime, /Content-Type: text\/plain; charset=UTF-8/);
});

test('envio repetido não cria e-mail novo e devolve o mesmo número', () => {
  const amb = ambiente();
  amb.post(envioExemplo());
  const r = amb.post(envioExemplo());
  assert.deepStrictEqual(r.resultados, [{ id: avisoExemplo().id, situacao: 'ja_existia', gmail_id: 'msg1' }]);
  assert.strictEqual(amb.inseridos.length, 1);
});

test('envio sem a chave é recusado e não cria nada', () => {
  const amb = ambiente();
  const r = amb.post(envioExemplo({ chave: 'errada' }));
  assert.deepStrictEqual(r, { ok: false, erro: 'chave_invalida' });
  assert.strictEqual(amb.inseridos.length, 0);
  assert.strictEqual(amb.props.ULTIMO_CONTATO, undefined);
});

test('lote grande é recusado', () => {
  const amb = ambiente();
  const avisos = Array.from({ length: 51 }, (_, i) => avisoExemplo({ sequencia: i + 1 }));
  assert.strictEqual(amb.post(envioExemplo({ avisos })).erro, 'lote_grande');
});

test('corpo que não é JSON é recusado', () => {
  assert.strictEqual(ambiente().post('isto não é json').erro, 'formato_invalido');
});

test('falha no Gmail não marca nada como entregue', () => {
  const amb = ambiente({ falharGmail: true });
  const r = amb.post(envioExemplo());
  assert.strictEqual(r.ok, false);
  assert.strictEqual(r.erro, 'falha_gmail');
  assert.deepStrictEqual(r.resultados, []);
});

test('lote com um aviso novo e um repetido', () => {
  const amb = ambiente();
  amb.post(envioExemplo());
  const novo = avisoExemplo({ id: 'b'.repeat(64), sequencia: 124 });
  const r = amb.post(envioExemplo({ avisos: [avisoExemplo(), novo] }));
  assert.deepStrictEqual(r.resultados.map((x) => x.situacao), ['ja_existia', 'criado']);
  assert.strictEqual(amb.inseridos.length, 2);
});

test('IDs ficam divididos em 16 propriedades pequenas', () => {
  const amb = ambiente();
  const avisos = Array.from({ length: 50 }, (_, i) => avisoExemplo({ id: i.toString(16).padStart(64, i.toString(16)), sequencia: i + 1 }));
  amb.post(envioExemplo({ avisos }));
  const chaves = Object.keys(amb.props).filter((k) => k.startsWith('IDS_'));
  assert.strictEqual(chaves.length, 16);
  for (const k of chaves) assert.ok(amb.props[k].length < 9000, k + ' passou de 9 KB');
});

test('GET não mostra nada', () => {
  const amb = ambiente();
  assert.strictEqual(amb.ctx.doGet().texto, '');
});

test('alerta de silêncio: cria depois de 36 horas e só um por dia', () => {
  const amb = ambiente();
  amb.props.ULTIMO_CONTATO = String(Date.now() - 40 * 3600000);
  amb.ctx.verificarSilencio();
  amb.ctx.verificarSilencio();
  assert.strictEqual(amb.inseridos.length, 1);
  assert.ok(amb.inseridos[0].labelIds.includes('INBOX'));
});
