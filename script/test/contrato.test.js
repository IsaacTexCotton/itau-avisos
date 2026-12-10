'use strict';
// Roda Codigo.js + Regras.js com imitações dos serviços do Google,
// para testar o contrato de ponta a ponta sem a conta real.
const test = require('node:test');
const assert = require('node:assert');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const crypto = require('node:crypto');
const { CHAVE, avisoExemplo, envioExemplo } = require('./exemplos.js');

function ambiente({ falharGmail = false, falharNoInsert = 0 } = {}) {
  const props = { CHAVE };
  const inseridos = [];
  let tentativas = 0;
  const marcadores = [];
  const ctx = {
    JSON, Date, Math, Object, Array, String, Number, Buffer, Intl, isFinite, isNaN,
    PropertiesService: {
      getScriptProperties: () => ({
        getProperty: (k) => (k in props ? props[k] : null),
        setProperty: (k, v) => { props[k] = String(v); },
        getProperties: () => Object.assign({}, props),
        setProperties: (o) => Object.assign(props, o)
      })
    },
    LockService: { getScriptLock: () => ({ tryLock: () => true, releaseLock: () => {} }) },
    CacheService: { getScriptCache: () => ({ get: () => null, put: () => {}, remove: () => {} }) },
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
            tentativas++;
            if (falharGmail || tentativas === falharNoInsert) throw new Error('falha simulada');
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

test('IDs ficam em baldes pequenos, abaixo do limite de 9 KB', () => {
  const amb = ambiente();
  for (let lote = 0; lote < 60; lote++) {
    const avisos = Array.from({ length: 50 }, (_, i) => {
      const n = lote * 50 + i;
      return avisoExemplo({ id: crypto.createHash('sha256').update(String(n)).digest('hex'), sequencia: n + 1 });
    });
    assert.strictEqual(amb.post(envioExemplo({ avisos })).ok, true);
  }
  const chaves = Object.keys(amb.props).filter((k) => k.startsWith('IDS_'));
  assert.strictEqual(chaves.length, 16);
  for (const k of chaves) assert.ok(amb.props[k].length < 9000, k + ' passou de 9 KB');
});

test('erro do Gmail no meio do lote não gera e-mail repetido no reenvio (já funcionava)', () => {
  const amb = ambiente({ falharNoInsert: 2 });
  const a1 = avisoExemplo({ id: 'a'.repeat(64), sequencia: 1 });
  const a2 = avisoExemplo({ id: 'b'.repeat(64), sequencia: 2 });
  const r1 = amb.post(envioExemplo({ avisos: [a1, a2] }));
  assert.strictEqual(r1.erro, 'falha_gmail');
  assert.deepStrictEqual(r1.resultados.map((x) => x.situacao), ['criado']);
  const r2 = amb.post(envioExemplo({ avisos: [a1, a2] }));
  assert.deepStrictEqual(r2.resultados.map((x) => x.situacao), ['ja_existia', 'criado']);
  assert.strictEqual(amb.inseridos.length, 2);
});

test('número de cartão que escapou do celular não chega ao Gmail', () => {
  const amb = ambiente();
  const cartao = '4' + '1'.repeat(15);
  amb.post(envioExemplo({ avisos: [avisoExemplo({ texto: 'cartão ' + cartao + ' e final 7333' })] }));
  const mime = Buffer.from(amb.inseridos[0].raw, 'base64url').toString('utf8');
  const corpo = Buffer.from(mime.split('\r\n\r\n')[1].replace(/\r\n/g, ''), 'base64').toString('utf8');
  assert.ok(!corpo.includes(cartao));
  assert.ok(!corpo.includes('7333'));
  assert.ok(corpo.includes('texto: cartão **** e final ****'));
});

test('lote vazio só registra o contato', () => {
  const amb = ambiente();
  const r = amb.post(envioExemplo({ avisos: [] }));
  assert.deepStrictEqual(r.resultados, []);
  assert.ok(Number(amb.props.ULTIMO_CONTATO) > 0);
  assert.strictEqual(amb.inseridos.length, 0);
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

// O mesmo arquivo é conferido do lado do app (core/.../ContratoEnvioTest.kt):
// é exatamente o que o app manda, e o script precisa aceitar.
test('pedido montado pelo app é aceito, e o reenvio não repete e-mail', () => {
  const amb = ambiente();
  const pedido = JSON.parse(fs.readFileSync(path.join(__dirname, '..', '..', 'exemplos', 'pedido-app.json'), 'utf8'));
  pedido.chave = CHAVE;
  const r = amb.post(JSON.stringify(pedido));
  assert.strictEqual(r.ok, true);
  assert.deepStrictEqual(r.resultados.map((x) => x.situacao), ['criado', 'criado']);
  assert.deepStrictEqual(r.resultados.map((x) => x.id), pedido.avisos.map((a) => a.id));
  const de_novo = amb.post(JSON.stringify(pedido));
  assert.deepStrictEqual(de_novo.resultados.map((x) => x.situacao), ['ja_existia', 'ja_existia']);
  assert.strictEqual(amb.inseridos.length, 2);
  const mime = Buffer.from(amb.inseridos[0].raw, 'base64url').toString('utf8');
  const corpo = Buffer.from(mime.split('\r\n\r\n')[1].replace(/\r\n/g, ''), 'base64').toString('utf8');
  assert.match(corpo, /^sequencia: 1$/m);
  assert.match(corpo, /^texto: Pix recebido de R\$ 10,00 \/ com quebra\tde linha$/m);
});

test('sinal de vida do app (lote vazio) é aceito e só registra o contato', () => {
  const amb = ambiente();
  const pedido = JSON.parse(fs.readFileSync(path.join(__dirname, '..', '..', 'exemplos', 'pedido-app.json'), 'utf8'));
  pedido.chave = CHAVE;
  pedido.avisos = [];
  const r = amb.post(JSON.stringify(pedido));
  assert.strictEqual(r.ok, true);
  assert.deepStrictEqual([...r.resultados], []);
  assert.strictEqual(amb.inseridos.length, 0);
  assert.ok(Number(amb.props.ULTIMO_CONTATO) > 0);
});
