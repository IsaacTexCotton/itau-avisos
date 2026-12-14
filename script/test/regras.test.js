'use strict';
const test = require('node:test');
const assert = require('node:assert');
const fs = require('node:fs');
const path = require('node:path');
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
    { pendentes_no_celular: '0' },
    { avisos: [avisoExemplo({ hora_itau: '2026-13-45T14:32:05-03:00' })] },
    { avisos: [avisoExemplo({ titulo: 5 })] }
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
  const min = (ms) => Math.floor(ms / 60000);
  const dia = 86400000;
  const mapa = { a: ['1', min(agora - 59 * dia)], b: ['2', min(agora - 61 * dia)] };
  assert.deepStrictEqual(Object.keys(R.limparIdsAntigos(mapa, agora)), ['a']);
});

test('balde cheio perde os mais antigos e fica abaixo do limite', () => {
  const mapa = {};
  for (let i = 0; i < 400; i++) mapa[i.toString(16).padStart(32, '0')] = ['19a2b3c4d5e6f7a8', 29948000 + i];
  const cabe = R.caberNoBalde(mapa);
  assert.ok(JSON.stringify(cabe).length <= 8500);
  assert.ok(Object.keys(cabe).length > 100);
  assert.ok(cabe[(399).toString(16).padStart(32, '0')], 'o mais novo fica');
  assert.ok(!cabe[(0).toString(16).padStart(32, '0')], 'o mais antigo sai');
});

test('máscara: mesmos exemplos do app', () => {
  const linhas = fs.readFileSync(path.join(__dirname, '..', '..', 'exemplos', 'mascara.tsv'), 'utf8')
    .split('\n').filter((l) => l.trim() && !l.startsWith('#'));
  assert.ok(linhas.length >= 20);
  for (const l of linhas) {
    const [entrada, esperado] = l.split('\t');
    assert.strictEqual(R.mascarar(entrada), esperado, 'entrada: ' + entrada);
    assert.strictEqual(R.mascarar(esperado), esperado);
  }
  const cartao = '4' + '1'.repeat(15);
  assert.strictEqual(R.mascarar('cartão ' + cartao), 'cartão ****');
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

test('segurança: mesmos exemplos do app', () => {
  const linhas = fs.readFileSync(path.join(__dirname, '..', '..', 'exemplos', 'seguranca.tsv'), 'utf8')
    .split('\n').filter((l) => l.trim() && !l.startsWith('#'));
  assert.ok(linhas.length >= 30);
  for (const l of linhas) {
    const [frase, esperado] = l.split('\t');
    assert.strictEqual(R.ehAvisoDeSeguranca(null, frase), esperado === 'barra', 'frase: ' + frase);
  }
  assert.strictEqual(R.ehAvisoDeSeguranca('Token Itaú', '829104'), true);
  assert.strictEqual(R.ehAvisoDeSeguranca('Compra aprovada', 'R$ 45,90 em PADARIA'), false);
});

test('aviso de segurança vira e-mail com texto omitido, sem perder a sequência', () => {
  const aviso = avisoExemplo({ sequencia: 77, titulo: 'Token Itaú', texto: 'Seu código de verificação é 482913.' });
  const email = R.montarEmailAviso(aviso, '2026-12-10T17:33:10Z', 3);
  assert.ok(email.assunto.startsWith('[ITAU-AVISO] #000077 '));
  assert.ok(email.corpo.includes('sequencia: 77'));
  assert.ok(email.corpo.includes('titulo: ' + R.TEXTO_OMITIDO));
  assert.ok(email.corpo.includes('texto: ' + R.TEXTO_OMITIDO));
  assert.ok(!email.corpo.includes('482913') && !email.corpo.includes('Token'));
  const json = JSON.parse(email.corpo.split('json: ')[1]);
  assert.strictEqual(json.titulo, R.TEXTO_OMITIDO);
  assert.strictEqual(json.texto, R.TEXTO_OMITIDO);
  assert.strictEqual(json.sequencia, 77);
  assert.strictEqual(json.id, aviso.id);
});

test('aviso comum não muda com a segunda trava', () => {
  const email = R.montarEmailAviso(avisoExemplo(), '2026-12-10T17:33:10Z', 0);
  assert.ok(email.corpo.includes('PADARIA CENTRAL'));
  assert.ok(!email.corpo.includes(R.TEXTO_OMITIDO));
});

test('máscara: valores em reais iguais antes e depois, em todos os exemplos', () => {
  const linhas = fs.readFileSync(path.join(__dirname, '..', '..', 'exemplos', 'mascara.tsv'), 'utf8')
    .split('\n').filter((l) => l.trim() && !l.startsWith('#'));
  for (const l of linhas) {
    const [entrada] = l.split('\t');
    assert.deepStrictEqual(R.listaValores(R.mascarar(entrada)), R.listaValores(entrada), 'entrada: ' + entrada);
    assert.strictEqual(R.valorAlterado(entrada), false, 'entrada: ' + entrada);
  }
  const grupos = ['4000', '0000', '0000', '0001'].join(' ');
  assert.strictEqual(R.valorAlterado('Compra de R$ ' + grupos + ' em LOJA'), true);
});

test('F - apelido do cartão que veio do celular passa sem mascarar de novo, e o e-mail o mantém', () => {
  const texto = 'Compra de R$ 45,90 aprovada no cartão final #907e, em PADARIA CENTRAL.';
  assert.strictEqual(R.mascarar(texto), texto);
  assert.strictEqual(R.ehAvisoDeSeguranca(null, texto), false);
  assert.strictEqual(R.valorAlterado(texto), false);
  const email = R.montarEmailAviso(avisoExemplo({ texto }), '2026-12-10T17:33:10Z', 0);
  assert.ok(email.corpo.includes('texto: ' + texto));
  // Um final com dígitos que ainda chegue ao script continua escondido (segunda trava).
  assert.strictEqual(R.mascarar('cartão final ' + '7' + '3'.repeat(3)), 'cartão final ****');
  // Apelido todo de dígitos ("#6003") também não é mexido.
  assert.strictEqual(R.mascarar('Cartão #6003 usado'), 'Cartão #6003 usado');
});
