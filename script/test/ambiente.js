'use strict';
// Roda Codigo.js + Regras.js com imitações dos serviços do Google,
// para testar o script de ponta a ponta sem a conta real.
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const assert = require('node:assert');
const { CHAVE } = require('./exemplos.js');
const { criarPlanilhaFalsa } = require('./planilhaFalsa.js');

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

function ambiente({ falharGmail = false, falharNoInsert = 0, agora = AGORA, falharSheets = false } = {}) {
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
  const registro = [];
  const trava = { ocupada: false };
  // Planilhas imitadas (só uma de cada vez nos testes) e os pedidos de formato/listas recebidos.
  const sheets = { planilhas: {}, pedidos: [], falhar: falharSheets, criadas: 0 };
  const planilha = (id) => {
    if (sheets.falhar) throw new Error('Sheets fora do ar (simulado)');
    const p = sheets.planilhas[id];
    if (!p) throw new Error('planilha não existe');
    return p;
  };
  const Sheets = {
    Spreadsheets: {
      create: (r) => {
        if (sheets.falhar) throw new Error('Sheets fora do ar (simulado)');
        const id = 'planilha' + (++sheets.criadas);
        const abas = {};
        r.sheets.forEach((s) => { abas[s.properties.title] = []; });
        const pl = criarPlanilhaFalsa(abas);
        r.sheets.forEach((s) => { pl.grade[s.properties.title] = s.properties.gridProperties.rowCount; });
        pl.props = r.properties;
        pl.ids = r.sheets.map((s, i) => ({ title: s.properties.title, sheetId: 100 + i }));
        sheets.planilhas[id] = pl;
        return { spreadsheetId: id, sheets: pl.ids.map((x) => ({ properties: { sheetId: x.sheetId, title: x.title, gridProperties: { rowCount: pl.grade[x.title] } } })) };
      },
      get: (id) => {
        const pl = planilha(id);
        return { sheets: pl.ids.map((x, i) => ({ properties: { sheetId: x.sheetId, title: x.title, index: i, gridProperties: { rowCount: pl.grade[x.title] } } })) };
      },
      batchUpdate: (body, id) => {
        const pl = planilha(id);
        body.requests.forEach((q) => {
          sheets.pedidos.push(q);
          if (q.addSheet) {
            const p = q.addSheet.properties;
            if (pl.abas[p.title]) throw new Error('já existe a aba ' + p.title);
            pl.abas[p.title] = [];
            pl.grade[p.title] = p.gridProperties.rowCount;
            pl.ids.splice(p.index, 0, { title: p.title, sheetId: 200 + pl.ids.length });
          }
          if (q.appendDimension) {
            const aba = pl.ids.find((x) => x.sheetId === q.appendDimension.sheetId).title;
            pl.grade[aba] += q.appendDimension.length;
          }
        });
        return {};
      },
      Values: {
        batchGet: (id, o) => {
          const pl = planilha(id);
          assert.strictEqual(o.valueRenderOption, 'UNFORMATTED_VALUE');
          return { valueRanges: o.ranges.map((r) => { const v = pl.ler(r); return v.length ? { range: r, values: v } : { range: r }; }) };
        },
        batchUpdate: (body, id) => {
          const pl = planilha(id);
          assert.strictEqual(body.valueInputOption, 'RAW');
          body.data.forEach((d) => pl.escrever(d.range, d.values));
          return {};
        },
        batchClear: (body, id) => { const pl = planilha(id); body.ranges.forEach((r) => pl.limpar(r)); return {}; }
      }
    }
  };
  const ctx = {
    Sheets,
    Logger: { log: (s) => registro.push(String(s)) },
    JSON, Date: DataFixa, Math, Object, Array, String, Number, Buffer, Intl, isFinite, isNaN,
    PropertiesService: {
      getScriptProperties: () => ({
        getProperty: (k) => (k in props ? props[k] : null),
        setProperty: (k, v) => { props[k] = String(v); },
        getProperties: () => Object.assign({}, props),
        setProperties: (o) => Object.assign(props, o)
      })
    },
    LockService: { getScriptLock: () => ({ tryLock: () => !trava.ocupada, waitLock: () => {}, releaseLock: () => {} }) },
    ScriptApp: {
      WeekDay: { SUNDAY: 'SUNDAY' },
      getProjectTriggers: () => gatilhos.map((g) => ({ getHandlerFunction: () => g.nome, g })),
      deleteTrigger: (t) => { gatilhos.splice(gatilhos.indexOf(t.g), 1); },
      newTrigger: (nome) => {
        const g = { nome };
        const b = {
          timeBased: () => b, everyHours: () => b, everyDays: () => b, nearMinute: () => b, inTimezone: () => b,
          everyMinutes: (m) => { g.minutos = m; return b; }, onWeekDay: (d) => { g.dia = d; return b; },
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
  for (const f of ['Regras.js', 'Movimentos.js', 'Extrato.js', 'Planilha.js', 'Codigo.js']) {
    vm.runInContext(fs.readFileSync(path.join(__dirname, '..', 'src', f), 'utf8'), ctx, { filename: f });
  }
  const post = (corpo) => JSON.parse(ctx.doPost({ postData: { contents: typeof corpo === 'string' ? corpo : JSON.stringify(corpo) } }).texto);
  return { post, props, inseridos, marcadores, ctx, relogio, gatilhos, sheets, registro, trava };
}


module.exports = { ambiente, AGORA, corpoDe, assuntoDe };
