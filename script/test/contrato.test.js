'use strict';
// Roda Codigo.js + Regras.js com imitações dos serviços do Google,
// para testar o contrato de ponta a ponta sem a conta real.
const test = require('node:test');
const assert = require('node:assert');
const fs = require('node:fs');
const path = require('node:path');
const crypto = require('node:crypto');
const { CHAVE, avisoExemplo, envioExemplo } = require('./exemplos.js');
const { ambiente } = require('./ambiente.js');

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
  amb.props.ULTIMO_CONTATO = String(amb.relogio.agora - 40 * 3600000);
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

test('D1 - exceção no meio do lote salva os IDs já criados e responde falha_gmail com os resultados', () => {
  const amb = ambiente();
  const a1 = avisoExemplo({ id: 'a'.repeat(64), sequencia: 1 });
  const a2 = avisoExemplo({ id: 'b'.repeat(64), sequencia: 2 });
  const a3 = avisoExemplo({ id: 'c'.repeat(64), sequencia: 3 });
  // Falha que não é do Gmail, no meio do laço (o e-mail do segundo aviso não consegue ser montado).
  const original = amb.ctx.montarEmailAviso;
  amb.ctx.montarEmailAviso = (aviso, ...resto) => {
    if (aviso.sequencia === 2) throw new Error('falha que não é do Gmail');
    return original(aviso, ...resto);
  };
  const r1 = amb.post(envioExemplo({ avisos: [a1, a2, a3] }));
  assert.strictEqual(r1.erro, 'falha_gmail');
  assert.deepStrictEqual(r1.resultados.map((x) => x.situacao), ['criado']);
  assert.strictEqual(amb.inseridos.length, 1);
  // Reenvio com a falha resolvida: o primeiro não é criado de novo.
  amb.ctx.montarEmailAviso = original;
  const r2 = amb.post(envioExemplo({ avisos: [a1, a2, a3] }));
  assert.deepStrictEqual(r2.resultados.map((x) => x.situacao), ['ja_existia', 'criado', 'criado']);
  assert.strictEqual(amb.inseridos.length, 3);
});

test('D1 - o ID é gravado logo depois de cada e-mail criado, antes do próximo aviso', () => {
  const amb = ambiente();
  const original = amb.ctx.montarEmailAviso;
  const idsNaHoraDoSegundo = [];
  amb.ctx.montarEmailAviso = (aviso, ...resto) => {
    if (aviso.sequencia === 2) {
      for (const k of Object.keys(amb.props)) if (k.startsWith('IDS_')) idsNaHoraDoSegundo.push(amb.props[k]);
    }
    return original(aviso, ...resto);
  };
  const a1 = avisoExemplo({ id: 'a'.repeat(64), sequencia: 1 });
  const a2 = avisoExemplo({ id: 'b'.repeat(64), sequencia: 2 });
  assert.strictEqual(amb.post(envioExemplo({ avisos: [a1, a2] })).ok, true);
  assert.ok(idsNaHoraDoSegundo.some((v) => v.includes('a'.repeat(32))), 'o ID do primeiro já estava gravado');
});
