'use strict';
// Extrato OFX (opcional 1). Arquivos inventados: nenhuma conta, agência, nome ou valor real.
const test = require('node:test');
const assert = require('node:assert');
const E = require('../src/Extrato.js');
const M = require('../src/Movimentos.js');
const { TIPO, SITUACAO } = M;

const CONTA_FALSA = '99999-0';
const AGENCIA_FALSA = '0000';

function ofxSgml(transacoes, opcoes) {
  const o = opcoes || {};
  const linhas = [
    'OFXHEADER:100', 'DATA:OFXSGML', 'VERSION:102', '', '<OFX>', '<BANKMSGSRSV1>', '<STMTTRNRS>', '<STMTRS>',
    '<CURDEF>BRL', '<BANKACCTFROM>', '<BANKID>0341', '<BRANCHID>' + AGENCIA_FALSA, '<ACCTID>' + CONTA_FALSA, '<ACCTTYPE>CHECKING', '</BANKACCTFROM>',
    '<BANKTRANLIST>', '<DTSTART>20270101', '<DTEND>20270131'
  ];
  transacoes.forEach((t) => {
    linhas.push('<STMTTRN>', '<TRNTYPE>' + (t.tipo || 'DEBIT'), '<DTPOSTED>' + t.data, '<TRNAMT>' + t.valor);
    if (t.fitid !== null) linhas.push('<FITID>' + (t.fitid || t.data + t.valor));
    linhas.push('<MEMO>' + t.memo, '</STMTTRN>');
  });
  linhas.push('</BANKTRANLIST>', '<LEDGERBAL>', '<BALAMT>-50.00', '<DTASOF>20270131', '</LEDGERBAL>', '</STMTRS>', '</STMTTRNRS>', '</BANKMSGSRSV1>');
  if (!o.cortado) linhas.push('</OFX>');
  return linhas.join(o.umaLinha ? '' : '\r\n');
}

function ofxXml(transacoes) {
  return '<?xml version="1.0"?><OFX><BANKMSGSRSV1><STMTTRNRS><STMTRS><BANKACCTFROM><ACCTID>' + CONTA_FALSA +
    '</ACCTID></BANKACCTFROM><BANKTRANLIST>' + transacoes.map((t) => '<STMTTRN><TRNTYPE>DEBIT</TRNTYPE><DTPOSTED>' + t.data +
    '</DTPOSTED><TRNAMT>' + t.valor + '</TRNAMT><FITID>' + (t.fitid || t.data) + '</FITID><MEMO>' + t.memo + '</MEMO></STMTTRN>').join('') +
    '</BANKTRANLIST></STMTRS></STMTTRNRS></BANKMSGSRSV1></OFX>';
}

const TRS = [
  { data: '20270105120000[-3:BRT]', valor: '-45.90', memo: 'PIX ENVIADO LOJA EXEMPLO' },
  { data: '20270106', valor: '-12,50', memo: 'TARIFA PACOTE' },
  { data: '20270107', valor: '1500.00', memo: 'PIX RECEBIDO CICLANO 12.345.678/0001-90', tipo: 'CREDIT' }
];

test('lê SGML em várias linhas, numa linha só e XML, com o mesmo resultado', () => {
  for (const texto of [ofxSgml(TRS), ofxSgml(TRS, { umaLinha: true }), ofxXml(TRS)]) {
    const r = E.lerOfx(texto);
    assert.strictEqual(r.ok, true, r.erro);
    assert.deepStrictEqual(r.transacoes.map((t) => t.valor), [-4590, -1250, 150000]);
    assert.strictEqual(M.textoDia(M.partesBrasil(r.transacoes[0].dataMs)), '2027-01-05');
  }
});

test('conta, agência e documentos nunca aparecem no que é lido', () => {
  const r = E.lerOfx(ofxSgml(TRS));
  const tudo = JSON.stringify(r);
  assert.ok(!tudo.includes(CONTA_FALSA));
  assert.ok(!tudo.includes('12.345.678/0001-90'));
  assert.deepStrictEqual(r.saldo.valor, -5000);
});

test('extrato cortado ou que não é OFX é recusado inteiro', () => {
  assert.strictEqual(E.lerOfx(ofxSgml(TRS, { cortado: true })).ok, false);
  assert.strictEqual(E.lerOfx('qualquer coisa').ok, false);
});

test('valores e datas do OFX', () => {
  assert.strictEqual(E.valorOfx('-1234.56'), -123456);
  assert.strictEqual(E.valorOfx('1.234,5'), 123450);
  assert.strictEqual(E.valorOfx('-7'), -700);
  assert.ok(isNaN(E.valorOfx('abc')));
  // Um só separador com 3 dígitos depois ("1.234") pode ser R$ 1,234 ou R$ 1.234: não se adivinha, recusa.
  assert.ok(isNaN(E.valorOfx('1.234')));
  assert.ok(isNaN(E.valorOfx('-1,234')));
  assert.strictEqual(E.valorOfx('1.234.567,89'), 123456789);
  assert.strictEqual(E.valorOfx('1,234.56'), 123456);
  assert.strictEqual(E.valorOfx('-12.5'), -1250);
  assert.strictEqual(E.dataOfx('20270105'), Date.parse('2027-01-05T12:00:00-03:00'));
  assert.strictEqual(E.dataOfx('20270105153000[0:GMT]'), Date.parse('2027-01-05T15:30:00Z'));
});

const ms = (iso) => Date.parse(iso);

test('linha que já entrou pelo extrato em PDF do app liga com a do OFX, em vez de entrar de novo', () => {
  const trs = E.lerOfx(ofxSgml(TRS)).transacoes.slice(0, 1);
  const doPdf = M.movimento({ id: 'pdf1', dataMs: trs[0].dataMs, valor: trs[0].valor, fonte: M.FONTE.EXTRATO });
  const r = E.casarExtrato(trs, [doPdf], {});
  assert.deepStrictEqual([r.ligar.map((x) => x.id), r.novas.length], [['pdf1'], 0]);
});

test('casamento: aviso igual liga; dois iguais, possível repetido; sem par, a classificar; importar de novo não repete', () => {
  const trs = E.lerOfx(ofxSgml(TRS)).transacoes;
  const avisoPix = M.movimento({ id: 'av1', dataMs: ms('2027-01-04T10:00:00-03:00'), valor: -4590 });
  let r = E.casarExtrato(trs, [avisoPix], {});
  assert.deepStrictEqual(r.ligar.map((x) => x.id), ['av1']);
  assert.strictEqual(r.novas.length, 2);
  assert.ok(r.novas.every((x) => x.fonte === M.FONTE.EXTRATO && M.precisaClassificar(x)));

  const ligado = Object.assign({}, avisoPix, { idExtrato: r.ligar[0].idExtrato });
  const tudo = [ligado].concat(r.novas);
  r = E.casarExtrato(trs, tudo, {});
  assert.strictEqual(r.jaExistiam, 3);
  assert.strictEqual(r.novas.length + r.ligar.length, 0);

  // Mesmo extrato sem FITID (o banco mudou o identificador): a segunda chave segura a repetição.
  const semId = E.lerOfx(ofxSgml(TRS.map((t) => Object.assign({}, t, { fitid: null })))).transacoes;
  assert.strictEqual(E.casarExtrato(semId, tudo, {}).jaExistiam, 3);

  const dois = [avisoPix, Object.assign({}, avisoPix, { id: 'av2' })];
  r = E.casarExtrato(trs.slice(0, 1), dois, {});
  assert.strictEqual(r.repetidos, 1);
  assert.strictEqual(r.novas[0].situacao, SITUACAO.REPETIDO);
  assert.ok(M.precisaClassificar(r.novas[0]));
});

test('aviso a 3 dias de distância não casa', () => {
  const trs = E.lerOfx(ofxSgml(TRS.slice(0, 1))).transacoes;
  const longe = M.movimento({ id: 'av1', dataMs: ms('2027-01-01T10:00:00-03:00'), valor: -4590 });
  assert.strictEqual(E.casarExtrato(trs, [longe], {}).ligar.length, 0);
});

test('cofrinho no extrato vira Detalhe; fatura com um só cartão vira passagem', () => {
  const trs = E.lerOfx(ofxSgml([
    { data: '20270110', valor: '-200.00', memo: 'APLICACAO COFRINHO' },
    { data: '20270111', valor: '-800.00', memo: 'PAGTO FATURA CARTAO' }
  ])).transacoes;
  const r = E.casarExtrato(trs, [], { cartoes: [{ nome: 'Principal', apelidos: [] }] });
  assert.strictEqual(r.novas[0].situacao, SITUACAO.DETALHE);
  assert.ok(!M.contaNoSaldo(r.novas[0]));
  const pares = r.novas.slice(1);
  assert.deepStrictEqual(pares.map((x) => [x.meio, x.tipo, x.valor]), [['Conta', TIPO.PASSAGEM, -80000], ['Cartão Principal', TIPO.PASSAGEM, 80000]]);
});

test('duas linhas iguais no mesmo dia são duas compras, e reimportar não repete nenhuma', () => {
  const iguais = [
    { data: '20270105', valor: '-5.00', memo: 'CAFE', fitid: 'A1' },
    { data: '20270105', valor: '-5.00', memo: 'CAFE', fitid: 'A2' }
  ];
  const trs = E.lerOfx(ofxSgml(iguais)).transacoes;
  const r = E.casarExtrato(trs, [], {});
  assert.strictEqual(r.novas.length, 2);
  const outra = E.lerOfx(ofxSgml(iguais.map((t, i) => Object.assign({}, t, { fitid: 'B' + i })))).transacoes;
  assert.strictEqual(E.casarExtrato(outra, r.novas, {}).jaExistiam, 2);
});

test('o mesmo FITID em duas linhas diferentes do mesmo extrato não descarta a segunda, e reimportar não repete', () => {
  const mesmoId = [
    { data: '20270105', valor: '-10.00', memo: 'PADARIA EXEMPLO', fitid: '000123' },
    { data: '20270106', valor: '-80.00', memo: 'MERCADO EXEMPLO', fitid: '000123' }
  ];
  const trs = E.lerOfx(ofxSgml(mesmoId)).transacoes;
  const r = E.casarExtrato(trs, [], {});
  assert.strictEqual(r.jaExistiam, 0);
  assert.deepStrictEqual(r.novas.map((x) => x.valor), [-1000, -8000]);
  assert.strictEqual(E.casarExtrato(trs, r.novas, {}).jaExistiam, 2);
  // A primeira linha de cada FITID guarda o mesmo ID de antes desta correção: o que já foi importado não repete.
  const so1 = E.casarExtrato(trs.slice(0, 1), [], {}).novas[0];
  assert.strictEqual(so1.idExtrato, r.novas[0].idExtrato);
});
