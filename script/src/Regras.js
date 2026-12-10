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
    typeof a.hora_itau === 'string' && PADRAO_HORA.test(a.hora_itau) &&
    typeof a.hora_chegada === 'string' && PADRAO_HORA.test(a.hora_chegada) &&
    typeof a.titulo === 'string' &&
    typeof a.texto === 'string';
}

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
    titulo: umaLinha(aviso.titulo),
    texto: umaLinha(aviso.texto),
    pendentes_no_celular: pendentes
  };
  var ordem = ['formato', 'sequencia', 'id', 'origem', 'hora_itau', 'hora_chegada',
    'hora_entrega', 'titulo', 'texto', 'pendentes_no_celular'];
  var linhas = ordem.map(function (k) { return k + ': ' + campos[k]; });
  linhas.push('');
  linhas.push('json: ' + JSON.stringify(campos));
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

/** Remove IDs guardados há mais de DIAS_GUARDAR_IDS. mapa: {id: {g: gmailId, t: ms}} */
function limparIdsAntigos(mapa, agoraMs) {
  var limite = agoraMs - DIAS_GUARDAR_IDS * 86400000;
  var novo = {};
  Object.keys(mapa).forEach(function (id) {
    if (mapa[id].t >= limite) novo[id] = mapa[id];
  });
  return novo;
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
    montarMime: montarMime, limparIdsAntigos: limparIdsAntigos, emSilencio: emSilencio,
    umaLinha: umaLinha
  };
}
