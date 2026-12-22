/**
 * Extrato OFX (opcional 1): leitura do texto colado na aba Importar e casamento com o que já está na planilha.
 * Funções puras, testadas no computador só com arquivos inventados. Conta e agência do arquivo nunca são lidas.
 */
if (typeof module !== 'undefined') {
  Object.assign(globalThis, require('./Regras.js'));
  Object.assign(globalThis, require('./Movimentos.js'));
}

var DIAS_CASAR_EXTRATO = 2;
var RE_COFRINHO_EXTRATO = /(cofrinho|aplic|resgate|cdb|rend pago|invest)/;
var RE_FATURA_EXTRATO = /(fatura|pagto cart|pag cartao|pagamento cartao|cartao credito)/;

/** Valor de um campo do OFX (SGML, sem fechamento, ou XML). Só os campos pedidos; nada fora da transação. */
function campoOfx(bloco, nome) {
  var m = new RegExp('<' + nome + '>([^<\\r\\n]*)', 'i').exec(bloco);
  return m ? m[1].trim() : '';
}

/** Data OFX (AAAAMMDD[HHMMSS[.XXX]][[-3:BRT]]) para ms. Sem fuso, vale o de Brasília. Sem hora, meio-dia. */
function dataOfx(t) {
  var m = /^(\d{4})(\d{2})(\d{2})(?:(\d{2})(\d{2})(\d{2})?)?(?:\.\d+)?(?:\[([+-]?\d+(?:\.\d+)?)(?::[^\]]*)?\])?/.exec(String(t || ''));
  if (!m) return NaN;
  var fuso = m[7] !== undefined ? Number(m[7]) : -3;
  var semHora = m[4] === undefined;
  var h = semHora ? 12 : Number(m[4]), mi = semHora ? 0 : Number(m[5]), s = m[6] ? Number(m[6]) : 0;
  return Date.UTC(Number(m[1]), Number(m[2]) - 1, Number(m[3]), h, mi, s) - fuso * 3600000;
}

/**
 * "-1234.56", "-1234,56" ou "1.234,56" para centavos. NaN se não for número.
 * Um só separador com 3 dígitos depois ("1.234") é ambíguo (R$ 1,234 ou R$ 1.234): devolve NaN, e o extrato
 * é recusado com aviso, em vez de errar o valor por mil.
 */
function valorOfx(t) {
  var s = String(t || '').trim();
  if (!/^[+-]?[\d.,]+$/.test(s)) return NaN;
  var sinal = s.charAt(0) === '-' ? -1 : 1;
  s = s.replace(/^[+-]/, '');
  var dec = Math.max(s.lastIndexOf(','), s.lastIndexOf('.'));
  var inteiro = s, frac = '';
  if (dec >= 0 && s.length - dec - 1 <= 2) { inteiro = s.substr(0, dec); frac = s.substr(dec + 1); }
  else if (dec >= 0 && s.length - dec - 1 === 3 && s.replace(/[^.,]/g, '').length === 1) return NaN;
  inteiro = inteiro.replace(/[.,]/g, '');
  if (!/^\d+$/.test(inteiro || '0')) return NaN;
  return sinal * (Number(inteiro || '0') * 100 + Number((frac + '00').substr(0, 2)));
}

/**
 * Lê o texto do OFX. Devolve { ok, erro, transacoes: [{ fitid, dataMs, valor, descricao, tipo }], saldo }.
 * Arquivo sem o fim (</OFX>) é recusado inteiro: o Sheets corta textos longos e uma importação pela metade
 * deixaria buracos difíceis de achar.
 */
function lerOfx(texto) {
  var t = String(texto || '');
  if (!/<OFX>/i.test(t)) return { ok: false, erro: 'O texto colado não parece um extrato OFX.' };
  if (!/<\/OFX>/i.test(t)) return { ok: false, erro: 'O extrato está cortado. Exporte um período menor e cole de novo.' };
  var transacoes = [];
  var re = /<STMTTRN>([\s\S]*?)(?=<\/STMTTRN>|<STMTTRN>|<\/BANKTRANLIST>)/gi;
  var m;
  while ((m = re.exec(t)) !== null) {
    var b = m[1];
    var dataMs = dataOfx(campoOfx(b, 'DTPOSTED'));
    var valor = valorOfx(campoOfx(b, 'TRNAMT'));
    if (isNaN(dataMs) || isNaN(valor)) return { ok: false, erro: 'Uma linha do extrato não tem data ou valor válidos.' };
    var desc = [campoOfx(b, 'NAME'), campoOfx(b, 'MEMO')].filter(function (x, i, a) { return x && a.indexOf(x) === i; }).join(' ');
    transacoes.push({
      fitid: campoOfx(b, 'FITID').substr(0, 80), dataMs: dataMs, valor: valor,
      descricao: umaLinha(limparDocumento(desc)).substr(0, 200), tipo: campoOfx(b, 'TRNTYPE').toUpperCase()
    });
  }
  var bal = /<LEDGERBAL>([\s\S]*?)(?=<\/LEDGERBAL>|<AVAILBAL>|<\/STMTRS>)/i.exec(t);
  var saldo = null;
  if (bal) {
    var sv = valorOfx(campoOfx(bal[1], 'BALAMT')), sd = dataOfx(campoOfx(bal[1], 'DTASOF'));
    if (!isNaN(sv) && !isNaN(sd)) saldo = { valor: sv, dataMs: sd };
  }
  return { ok: true, transacoes: transacoes, saldo: saldo };
}

/** Chave para não importar a mesma linha duas vezes, mesmo se o banco mudar o identificador entre exportações. */
function chaveExtrato(tr) {
  return textoDia(partesBrasil(tr.dataMs)) + '|' + tr.valor + '|' + normalizar(tr.descricao);
}

/**
 * Decide o que cada transação do extrato vira. movs: linhas já na planilha (com idExtrato quando vieram ou
 * casaram com o extrato). Devolve { ligar: [{ id, idExtrato }], novas: [movimento], jaExistiam, repetidos, detalhes }.
 *   - já importada (mesmo FITID ou mesma data, valor e descrição): ignora;
 *   - um aviso da Conta (ou uma linha do extrato em PDF, lida no app) com o mesmo valor e até 2 dias de diferença, ainda sem extrato: só liga;
 *   - dois ou mais desses: linha nova "Possível repetido", para o Isaac decidir;
 *   - cofrinho (aplicação, resgate): "Detalhe", porque as passagens de cofrinho entram pela conferência;
 *   - pagamento de fatura com um só cartão em Ajustes: passagem Conta → cartão;
 *   - o resto: linha nova "A classificar".
 * As linhas novas ainda passam por encaixarAtrasado (data já conferida) em Planilha.js.
 */
function casarExtrato(transacoes, movs, ajustes) {
  var res = { ligar: [], novas: [], jaExistiam: 0, repetidos: 0, detalhes: 0 };
  // ID extrato = "ofx:" + hash do identificador do banco + ":" + hash de data, valor e descrição. Qualquer uma das
  // duas partes igual já conta como a mesma linha (o banco pode mudar o identificador entre exportações).
  var fitids = {}, chaves = {}, usados = {};
  movs.forEach(function (x) {
    if (!x.idExtrato) return;
    var partes = String(x.idExtrato).split(':');
    if (partes[1]) fitids[partes[1]] = true;
    if (partes[2]) chaves[partes[2]] = true;
    usados[x.id] = true;
  });
  var vezes = {}, vezesFitid = {};
  transacoes.forEach(function (tr) {
    // Duas compras iguais no mesmo dia são duas linhas: a chave leva o número da vez dentro do arquivo.
    var ch = chaveExtrato(tr);
    vezes[ch] = (vezes[ch] || 0) + 1;
    // O mesmo FITID em mais de uma linha do arquivo (há bancos que repetem): da segunda em diante leva o número da vez,
    // para não ser tomado pela primeira. A primeira guarda o hash de antes, e o que já foi importado continua igual.
    var vf = tr.fitid ? (vezesFitid[tr.fitid] = (vezesFitid[tr.fitid] || 0) + 1) : 0;
    var hf = tr.fitid ? hashCurto('f' + tr.fitid + (vf > 1 ? '#' + vf : '')) : '';
    var hc = hashCurto('c' + ch + '#' + vezes[ch]);
    if ((hf && fitids[hf]) || chaves[hc]) { res.jaExistiam++; return; }
    if (hf) fitids[hf] = true;
    chaves[hc] = true;
    var idExt = 'ofx:' + hf + ':' + hc;
    var cands = movs.filter(function (x) {
      return (x.fonte === FONTE.AVISO || x.fonte === FONTE.MANUAL || (x.fonte === FONTE.EXTRATO && !x.idExtrato)) && x.meio === MEIO_CONTA && x.valor === tr.valor && !usados[x.id] &&
        Math.abs(x.dataMs - tr.dataMs) <= DIAS_CASAR_EXTRATO * DIA_MS && x.situacao !== SITUACAO.IGNORADO;
    });
    if (cands.length === 1) {
      usados[cands[0].id] = true;
      res.ligar.push({ id: cands[0].id, idExtrato: idExt });
      return;
    }
    var n = normalizar(tr.descricao);
    var base = {
      id: 'x:' + hc, dataMs: tr.dataMs, meio: MEIO_CONTA, valor: tr.valor, descricao: tr.descricao,
      fonte: FONTE.EXTRATO, idExtrato: idExt
    };
    if (cands.length > 1) {
      res.repetidos++;
      res.novas.push(movimento(Object.assign({}, base, {
        tipo: tr.valor < 0 ? TIPO.SAIDA : TIPO.ENTRADA, situacao: SITUACAO.REPETIDO, ligadoA: cands[0].id
      })));
      return;
    }
    if (RE_COFRINHO_EXTRATO.test(n)) {
      res.detalhes++;
      res.novas.push(movimento(Object.assign({}, base, { tipo: TIPO.PASSAGEM, situacao: SITUACAO.DETALHE, categoria: CAT_PASSAGEM })));
      return;
    }
    var cartoes = ajustes && ajustes.cartoes || [];
    if (RE_FATURA_EXTRATO.test(n) && tr.valor < 0 && cartoes.length === 1) {
      var meioCartao = PREFIXO_CARTAO + cartoes[0].nome;
      var a = movimento(Object.assign({}, base, { tipo: TIPO.PASSAGEM, categoria: CAT_PASSAGEM, quem: meioCartao }));
      var b = movimento(Object.assign({}, base, {
        id: base.id + ':p', tipo: TIPO.PASSAGEM, meio: meioCartao, valor: -tr.valor, categoria: CAT_PASSAGEM,
        quem: MEIO_CONTA, ligadoA: a.id, idExtrato: ''
      }));
      a.ligadoA = b.id;
      res.novas.push(a, b);
      return;
    }
    res.novas.push(movimento(Object.assign({}, base, { tipo: tr.valor < 0 ? TIPO.SAIDA : TIPO.ENTRADA })));
  });
  return res;
}

/** Hash estável de 64 bits (dois FNV-1a de 32 bits, em hexadecimal) para os IDs das linhas do extrato. */
function hashCurto(s) {
  function fnv(t) {
    var h = 0x811c9dc5;
    for (var i = 0; i < t.length; i++) {
      h ^= t.charCodeAt(i);
      h = Math.imul(h, 0x01000193) >>> 0;
    }
    return ('0000000' + h.toString(16)).slice(-8);
  }
  return fnv(String(s)) + fnv(String(s) + '#');
}

if (typeof module !== 'undefined') {
  module.exports = {
    lerOfx: lerOfx, dataOfx: dataOfx, valorOfx: valorOfx, casarExtrato: casarExtrato, chaveExtrato: chaveExtrato,
    hashCurto: hashCurto
  };
}
