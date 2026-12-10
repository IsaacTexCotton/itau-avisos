/**
 * Regras puras do script: sem nenhuma chamada a serviços do Google.
 * Roda igual no Apps Script e no Node (testes em script/test).
 *
 * Contrato do envio: docs/contrato.md
 * Formato do e-mail: docs/formato-email.md
 */

var FORMATO_ENVIO = 1;
var FORMATO_EMAIL = 1;
var LOTE_MAXIMO = 50;
var DIAS_GUARDAR_IDS = 60;
var OFFSET_BRASIL_MIN = -180; // America/Sao_Paulo, sem horário de verão desde 2019

var PADRAO_ID = /^[0-9a-f]{64}$/;
var PADRAO_HORA = /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(\.\d+)?([+-]\d{2}:\d{2}|Z)$/;

/**
 * Valida o corpo do envio. Não lança erro: devolve {ok:true} ou {ok:false, erro}.
 * A chave é comparada em tempo constante.
 */
function validarEnvio(corpo, chaveEsperada) {
  if (!corpo || typeof corpo !== 'object') return { ok: false, erro: 'formato_invalido' };
  if (!chaveEsperada || typeof corpo.chave !== 'string' || !compararSeguro(corpo.chave, chaveEsperada)) {
    return { ok: false, erro: 'chave_invalida' };
  }
  if (corpo.formato_envio !== FORMATO_ENVIO) return { ok: false, erro: 'formato_invalido' };
  if (!Array.isArray(corpo.avisos)) return { ok: false, erro: 'formato_invalido' };
  if (corpo.avisos.length > LOTE_MAXIMO) return { ok: false, erro: 'lote_grande' };
  if (typeof corpo.pendentes_no_celular !== 'number') return { ok: false, erro: 'formato_invalido' };
  for (var i = 0; i < corpo.avisos.length; i++) {
    if (!avisoValido(corpo.avisos[i])) return { ok: false, erro: 'formato_invalido' };
  }
  return { ok: true };
}

function avisoValido(a) {
  return !!a && typeof a === 'object' &&
    typeof a.id === 'string' && PADRAO_ID.test(a.id) &&
    typeof a.sequencia === 'number' && a.sequencia >= 1 && Math.floor(a.sequencia) === a.sequencia &&
    typeof a.origem === 'string' && a.origem.length > 0 &&
    horaValida(a.hora_itau) && horaValida(a.hora_chegada) &&
    typeof a.titulo === 'string' &&
    typeof a.texto === 'string';
}

/** Formato com fuso e data que existe (o formato sozinho aceitaria mês 13). */
function horaValida(h) { return typeof h === 'string' && PADRAO_HORA.test(h) && !isNaN(Date.parse(h)); }

function compararSeguro(a, b) {
  if (a.length !== b.length) return false;
  var dif = 0;
  for (var i = 0; i < a.length; i++) dif |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return dif === 0;
}

/** Hora ISO (qualquer fuso) para ISO no horário de Brasília, com offset -03:00. */
function horaBrasilIso(isoOuMs) {
  var ms = typeof isoOuMs === 'number' ? isoOuMs : Date.parse(isoOuMs);
  var d = new Date(ms + OFFSET_BRASIL_MIN * 60000);
  return d.getUTCFullYear() + '-' + dois(d.getUTCMonth() + 1) + '-' + dois(d.getUTCDate()) +
    'T' + dois(d.getUTCHours()) + ':' + dois(d.getUTCMinutes()) + ':' + dois(d.getUTCSeconds()) + '-03:00';
}

/** Hora ISO para "dd/mm/aaaa hh:mm" no horário de Brasília. */
function horaBrasilCurta(isoOuMs) {
  var iso = horaBrasilIso(isoOuMs);
  return iso.substr(8, 2) + '/' + iso.substr(5, 2) + '/' + iso.substr(0, 4) + ' ' + iso.substr(11, 5);
}

function dois(n) { return (n < 10 ? '0' : '') + n; }

function seisDigitos(n) {
  var s = String(n);
  while (s.length < 6) s = '0' + s;
  return s;
}

// Mesma máscara do app (core/.../MascaraCartao.kt), aplicada de novo aqui como segunda trava.
// Exemplos comuns aos dois: exemplos/mascara.tsv.
var MASCARA = '****';
var RE_NUMERO_COMPLETO = /(?<![\d,])\d(?:[ .-]?\d){12,18}(?![\d,])/g;
var RE_CPF_FORMATADO = /(?<![\d*.])[\d*]{3}\.[\d*]{3}\.[\d*]{3}-[\d*]{2}(?![\d*])/g;
var RE_CPF_SEM_PONTOS = /\b(CPF\s*:?\s*)\d{11}(?!\d)/gi;
var RE_AGENCIA_CONTA = /\b(ag[eê]ncia|ag\.?|conta(?:\s+corrente)?|c\/c|cc)(\s*:?\s*(?:n[º°o]\.?\s*)?)(\d[\d.-]{2,}\d)(?![\d\/])/gi;
var RE_FINAL_CARTAO = /\b(final|terminad[oa] em|termina[çc][ãa]o|cart[ãa]o)(\s*:?\s*)(\d{4})(?![\dA-Za-z])/gi;

function mascarar(texto) {
  return String(texto)
    .replace(RE_NUMERO_COMPLETO, MASCARA)
    .replace(RE_CPF_FORMATADO, function (m) { return /\d/.test(m) ? '***.***.***-**' : m; })
    .replace(RE_CPF_SEM_PONTOS, function (m, a) { return a + '***********'; })
    .replace(RE_AGENCIA_CONTA, function (m, a, b) { return a + b + MASCARA; })
    .replace(RE_FINAL_CARTAO, function (m, a, b) { return a + b + MASCARA; });
}

/** Quebras de linha viram " / " para cada campo caber numa linha. Nada mais muda. */
function umaLinha(texto) {
  return String(texto).replace(/\r\n|\r|\n/g, ' / ');
}

/**
 * Monta assunto e corpo do e-mail [ITAU-AVISO] no formato 1.
 * Os campos e a ordem são fixos (docs/formato-email.md).
 */
function montarEmailAviso(aviso, horaEntregaIso, pendentes) {
  var campos = {
    formato: FORMATO_EMAIL,
    sequencia: aviso.sequencia,
    id: aviso.id,
    origem: aviso.origem,
    hora_itau: horaBrasilIso(aviso.hora_itau),
    hora_chegada: horaBrasilIso(aviso.hora_chegada),
    hora_entrega: horaBrasilIso(horaEntregaIso),
    titulo: umaLinha(mascarar(aviso.titulo)),
    texto: umaLinha(mascarar(aviso.texto)),
    pendentes_no_celular: pendentes
  };
  var ordem = ['formato', 'sequencia', 'id', 'origem', 'hora_itau', 'hora_chegada',
    'hora_entrega', 'titulo', 'texto', 'pendentes_no_celular'];
  var linhas = ordem.map(function (k) { return k + ': ' + campos[k]; });
  linhas.push('');
  var original = {};
  ordem.forEach(function (k) { original[k] = campos[k]; });
  original.titulo = mascarar(aviso.titulo);
  original.texto = mascarar(aviso.texto);
  linhas.push('json: ' + JSON.stringify(original));
  return {
    assunto: '[ITAU-AVISO] #' + seisDigitos(aviso.sequencia) + ' ' + horaBrasilCurta(aviso.hora_itau),
    corpo: linhas.join('\r\n') + '\r\n'
  };
}

/** Alerta enviado pelo próprio script quando o celular some. */
function montarEmailSilencio(ultimoContatoMs, agoraMs) {
  var horas = Math.floor((agoraMs - ultimoContatoMs) / 3600000);
  return {
    assunto: '[ITAU-ALERTA] ' + horaBrasilCurta(agoraMs) + ' celular sem contato há ' + horas + ' horas',
    corpo: [
      'tipo: silencio',
      'ultimo_contato: ' + horaBrasilIso(ultimoContatoMs),
      'horas_sem_contato: ' + horas,
      '',
      'O celular não falou com o script nesse tempo. Confira se o app está aberto,',
      'se o acesso a notificações está ligado e se o celular tem internet.'
    ].join('\r\n') + '\r\n'
  };
}

/**
 * Monta a mensagem RFC 2822 em texto, com assunto e corpo em UTF-8 (base64).
 * paraBase64 recebe uma string e devolve o base64 dos bytes UTF-8.
 */
function montarMime(endereco, assunto, corpo, dataMs, paraBase64) {
  var corpoB64 = paraBase64(corpo).replace(/(.{76})/g, '$1\r\n');
  return [
    'From: ' + endereco,
    'To: ' + endereco,
    'Subject: =?UTF-8?B?' + paraBase64(assunto) + '?=',
    'Date: ' + dataRfc2822(dataMs),
    'MIME-Version: 1.0',
    'Content-Type: text/plain; charset=UTF-8',
    'Content-Transfer-Encoding: base64',
    '',
    corpoB64
  ].join('\r\n');
}

function dataRfc2822(ms) {
  var dias = ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat'];
  var meses = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];
  var d = new Date(ms + OFFSET_BRASIL_MIN * 60000);
  return dias[d.getUTCDay()] + ', ' + d.getUTCDate() + ' ' + meses[d.getUTCMonth()] + ' ' +
    d.getUTCFullYear() + ' ' + dois(d.getUTCHours()) + ':' + dois(d.getUTCMinutes()) + ':' +
    dois(d.getUTCSeconds()) + ' -0300';
}

/*
 * IDs já entregues ficam nas Propriedades do script, que aceitam no máximo 9 KB por valor.
 * Para caber, cada ID guarda só os 32 primeiros caracteres (128 bits, sem risco prático de colisão)
 * e o valor é [id da mensagem no Gmail, minuto da entrega]. Cerca de 130 IDs por balde, 16 baldes.
 */
var BYTES_MAX_BALDE = 8500;

function chaveCurta(id) { return id.substr(0, 32); }

/** Remove IDs guardados há mais de DIAS_GUARDAR_IDS. mapa: {chaveCurta: [gmailId, minuto]} */
function limparIdsAntigos(mapa, agoraMs) {
  var limiteMin = Math.floor((agoraMs - DIAS_GUARDAR_IDS * 86400000) / 60000);
  var novo = {};
  Object.keys(mapa).forEach(function (k) {
    if (mapa[k][1] >= limiteMin) novo[k] = mapa[k];
  });
  return novo;
}

/** Se o balde passar do tamanho, tira os mais antigos até caber. Nunca lança erro. */
function caberNoBalde(mapa) {
  var chaves = Object.keys(mapa).sort(function (a, b) { return mapa[a][1] - mapa[b][1]; });
  var copia = {};
  chaves.forEach(function (k) { copia[k] = mapa[k]; });
  var i = 0;
  while (JSON.stringify(copia).length > BYTES_MAX_BALDE && i < chaves.length) {
    delete copia[chaves[i]];
    i++;
  }
  return copia;
}

/** O celular está em silêncio há mais de 36 horas? */
function emSilencio(ultimoContatoMs, agoraMs) {
  return typeof ultimoContatoMs === 'number' && agoraMs - ultimoContatoMs > 36 * 3600000;
}

if (typeof module !== 'undefined') {
  module.exports = {
    FORMATO_ENVIO: FORMATO_ENVIO, LOTE_MAXIMO: LOTE_MAXIMO,
    validarEnvio: validarEnvio, horaBrasilIso: horaBrasilIso, horaBrasilCurta: horaBrasilCurta,
    montarEmailAviso: montarEmailAviso, montarEmailSilencio: montarEmailSilencio,
    montarMime: montarMime, limparIdsAntigos: limparIdsAntigos, caberNoBalde: caberNoBalde, chaveCurta: chaveCurta, emSilencio: emSilencio,
    umaLinha: umaLinha, mascarar: mascarar
  };
}
