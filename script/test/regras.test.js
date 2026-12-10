'use strict';
const test = require('node:test');
const assert = require('node:assert');
const R = require('../src/Regras.js');
const { avisoExemplo, envioExemplo, CHAVE } = require('./exemplos.js');

const b64 = (s) => Buffer.from(s, 'utf8').toString('base64');

test('envio válido passa', () => {
  assert.deepStrictEqual(R.validarEnvio(envioExemplo(), CHAVE), { ok: true });
});

test('chave errada, ausente ou não configurada é recusada', () => {
  assert.strictEqual(R.validarEnvio(envioExemplo({ chave: 'x' }), CHAVE).erro, 'chave_invalida');
  assert.strictEqual(R.validarEnvio(envioExemplo({ chave: undefined }), CHAVE).erro, 'chave_invalida');
  assert.strictEqual(R.validarEnvio(envioExemplo(), null).erro, 'chave_invalida');
});

test('lote com mais de 50 avisos é recusado', () => {
  const avisos = Array.from({ length: 51 }, (_, i) => avisoExemplo({ sequencia: i + 1 }));
  assert.strictEqual(R.validarEnvio(envioExemplo({ avisos }), CHAVE).erro, 'lote_grande');
});

test('campos inválidos são recusados', () => {
  const casos = [
    { formato_envio: 2 },
    { avisos: [avisoExemplo({ id: 'curto' })] },
    { avisos: [avisoExemplo({ sequencia: 0 })] },
    { avisos: [avisoExemplo({ hora_itau: '10/12/2026 14:32' })] },
    { pendentes_no_celular: '0' }
  ];
  for (const c of casos) assert.strictEqual(R.validarEnvio(envioExemplo(c), CHAVE).erro, 'formato_invalido');
  assert.strictEqual(R.validarEnvio(null, CHAVE).erro, 'formato_invalido');
});

test('hora vira horário de Brasília em qualquer fuso de entrada', () => {
  assert.strictEqual(R.horaBrasilIso('2026-12-10T17:32:05Z'), '2026-12-10T14:32:05-03:00');
  assert.strictEqual(R.horaBrasilIso('2026-12-10T14:32:05-03:00'), '2026-12-10T14:32:05-03:00');
  assert.strictEqual(R.horaBrasilCurta('2026-12-11T02:59:00Z'), '10/12/2026 23:59');
});

test('e-mail do aviso segue o formato 1, campo por campo', () => {
  const email = R.montarEmailAviso(avisoExemplo(), '2026-12-10T17:33:10Z', 0);
  assert.strictEqual(email.assunto, '[ITAU-AVISO] #000123 10/12/2026 14:32');
  const linhas = email.corpo.split('\r\n');
  assert.deepStrictEqual(linhas.slice(0, 10), [
    'formato: 1',
    'sequencia: 123',
    'id: ' + avisoExemplo().id,
    'origem: com.itau',
    'hora_itau: 2026-12-10T14:32:05-03:00',
    'hora_chegada: 2026-12-10T14:32:07-03:00',
    'hora_entrega: 2026-12-10T14:33:10-03:00',
    'titulo: Compra aprovada',
    'texto: Compra de R$ 45,90 aprovada no cartão final ****, em PADARIA CENTRAL.',
    'pendentes_no_celular: 0'
  ]);
  const json = JSON.parse(linhas[11].replace(/^json: /, ''));
  assert.strictEqual(json.texto, avisoExemplo().texto);
  assert.strictEqual(json.sequencia, 123);
});

test('texto do aviso não é alterado, só as quebras de linha', () => {
  const texto = 'Pix recebido\nR$ 1.234,56 de FULANO';
  const email = R.montarEmailAviso(avisoExemplo({ texto }), '2026-12-10T17:33:10Z', 0);
  assert.ok(email.corpo.includes('texto: Pix recebido / R$ 1.234,56 de FULANO'));
});

test('MIME leva assunto e corpo em UTF-8, e o acento volta intacto', () => {
  const email = R.montarEmailAviso(avisoExemplo({ titulo: 'Transação no cartão' }), '2026-12-10T17:33:10Z', 0);
  const mime = R.montarMime('eu@exemplo.com', '[ITAU-AVISO] Itaú', email.corpo, Date.parse('2026-12-10T17:33:10Z'), b64);
  const [cabecalho, corpoB64] = mime.split('\r\n\r\n');
  assert.match(cabecalho, /^Subject: =\?UTF-8\?B\?/m);
  const assunto = cabecalho.match(/Subject: =\?UTF-8\?B\?(.*)\?=/)[1];
  assert.strictEqual(Buffer.from(assunto, 'base64').toString('utf8'), '[ITAU-AVISO] Itaú');
  assert.match(cabecalho, /Date: Thu, 10 Dec 2026 14:33:10 -0300/);
  const corpo = Buffer.from(corpoB64.replace(/\r\n/g, ''), 'base64').toString('utf8');
  assert.ok(corpo.includes('titulo: Transação no cartão'));
  for (const linha of corpoB64.split('\r\n')) assert.ok(linha.length <= 76);
});

test('IDs com mais de 60 dias são apagados', () => {
  const agora = Date.parse('2026-12-10T12:00:00Z');
  const dia = 86400000;
  const mapa = { a: { g: '1', t: agora - 59 * dia }, b: { g: '2', t: agora - 61 * dia } };
  assert.deepStrictEqual(Object.keys(R.limparIdsAntigos(mapa, agora)), ['a']);
});

test('silêncio só depois de 36 horas', () => {
  const agora = Date.parse('2026-12-10T12:00:00Z');
  assert.strictEqual(R.emSilencio(agora - 35 * 3600000, agora), false);
  assert.strictEqual(R.emSilencio(agora - 37 * 3600000, agora), true);
  assert.strictEqual(R.emSilencio(undefined, agora), false);
});

test('alerta de silêncio diz há quantas horas', () => {
  const agora = Date.parse('2026-12-10T12:00:00Z');
  const email = R.montarEmailSilencio(agora - 40 * 3600000, agora);
  assert.strictEqual(email.assunto, '[ITAU-ALERTA] 10/12/2026 09:00 celular sem contato há 40 horas');
});
