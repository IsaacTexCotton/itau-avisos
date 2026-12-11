'use strict';
// Roda Codigo.js + Regras.js com imitações dos serviços do Google,
// para testar o script de ponta a ponta sem a conta real.
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const { CHAVE } = require('./exemplos.js');

/** Hora fixa dos testes: um minuto depois do aviso de exemplo. */
const AGORA = Date.parse('2026-12-10T14:33:00-03:00');

/** Corpo do e-mail inserido número n, já decodificado. */
function corpoDe(inserido) {
  const mime = Buffer.from(inserido.raw, 'base64url').toString('utf8');
  return Buffer.from(mime.split('\r\n\r\n')[1].replace(/\r\n/g, ''), 'base64').toString('utf8');
}

function assuntoDe(inserido) {
  const mime = Buffer.from(inserido.raw, 'base64url').toString('utf8');
  const b64 = /Subject: =\?UTF-8\?B\?([^?]*)\?=/.exec(mime)[1];
  return Buffer.from(b64, 'base64').toString('utf8');
}

function ambiente({ falharGmail = false, falharNoInsert = 0, agora = AGORA } = {}) {
  const relogio = { agora };
  // O script lê a hora por Date.now(); aqui ela é fixa e pode andar (relogio.agora).
  class DataFixa extends Date {
    constructor(...a) { if (a.length) super(...a); else super(relogio.agora); }
    static now() { return relogio.agora; }
  }
  const props = { CHAVE };
  const inseridos = [];
  let tentativas = 0;
  const marcadores = [];
  const gatilhos = [];
  const ctx = {
    JSON, Date: DataFixa, Math, Object, Array, String, Number, Buffer, Intl, isFinite, isNaN,
    PropertiesService: {
      getScriptProperties: () => ({
        getProperty: (k) => (k in props ? props[k] : null),
        setProperty: (k, v) => { props[k] = String(v); },
        getProperties: () => Object.assign({}, props),
        setProperties: (o) => Object.assign(props, o)
      })
    },
    LockService: { getScriptLock: () => ({ tryLock: () => true, waitLock: () => {}, releaseLock: () => {} }) },
    ScriptApp: {
      getProjectTriggers: () => gatilhos.map((g) => ({ getHandlerFunction: () => g.nome, g })),
      deleteTrigger: (t) => { gatilhos.splice(gatilhos.indexOf(t.g), 1); },
      newTrigger: (nome) => {
        const g = { nome };
        const b = {
          timeBased: () => b, everyHours: () => b, everyDays: () => b, nearMinute: () => b, inTimezone: () => b,
          atHour: (h) => { g.hora = h; return b; },
          create: () => { gatilhos.push(g); return g; }
        };
        return b;
      }
    },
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
  return { post, props, inseridos, marcadores, ctx, relogio, gatilhos };
}


module.exports = { ambiente, AGORA, corpoDe, assuntoDe };
