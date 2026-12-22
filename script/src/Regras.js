/**
 * Regras puras do script: sem nenhuma chamada a serviços do Google.
 * Roda igual no Apps Script e no Node (testes em script/test).
 *
 * Contrato do envio: docs/contrato.md
 * Formato do e-mail: docs/formato-email.md
 */

var FORMATO_ENVIO = 4;          // o que o app 0.5.0 em diante manda (o 3, do app 0.4.0; o 2, do 0.3.7; e o 1 continuam aceitos)
var FORMATOS_ENVIO_ACEITOS = [1, 2, 3, 4]; // o 1 não tem a situação do celular; o 2 não tem os contadores; o 3 não tem o funil
// Contadores do formato 3, dentro de situacao. Os quatro primeiros somam desde que o app foi instalado;
// retidos é quantos avisos estão retidos agora no celular.
var CONTADORES = ['descartados_seguranca', 'valor_alterado', 'remascarados', 'retidos', 'repetidos_ignorados'];
// Contadores do formato 4 (funil de leitura, decisão D11), também dentro de situacao. Os três primeiros somam desde que o app
// foi instalado; pacotes_parecidos é quantos apps com "itau" no nome (que não são o esperado) esperam o toque do Isaac agora.
var CONTADORES_FUNIL = ['itau_vistas', 'itau_sem_texto', 'itau_resumo_ignorado', 'pacotes_parecidos'];
// Contadores que são o número de agora e não uma soma: no resumo valem como estão, sem subtrair o resumo anterior.
var CONTADORES_DE_AGORA = ['retidos', 'pacotes_parecidos'];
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
  if (FORMATOS_ENVIO_ACEITOS.indexOf(corpo.formato_envio) < 0) return { ok: false, erro: 'formato_invalido' };
  if (corpo.formato_envio >= 2 && !situacaoValida(corpo.situacao, corpo.formato_envio)) return { ok: false, erro: 'formato_invalido' };
  if (!Array.isArray(corpo.avisos)) return { ok: false, erro: 'formato_invalido' };
  if (corpo.avisos.length > LOTE_MAXIMO) return { ok: false, erro: 'lote_grande' };
  if (typeof corpo.pendentes_no_celular !== 'number') return { ok: false, erro: 'formato_invalido' };
  for (var i = 0; i < corpo.avisos.length; i++) {
    if (!avisoValido(corpo.avisos[i])) return { ok: false, erro: 'formato_invalido' };
  }
  return { ok: true };
}

/** Pedido de consulta (tela Gastos do app): { formato_consulta: 1, consulta: 'gastos', chave }. Mesma ordem de erros do envio. */
function ehConsulta(corpo) {
  return !!corpo && typeof corpo === 'object' && ('formato_consulta' in corpo || 'consulta' in corpo);
}

function validarConsulta(corpo, chaveEsperada) {
  if (!chaveEsperada || typeof corpo.chave !== 'string' || !compararSeguro(corpo.chave, chaveEsperada)) {
    return { ok: false, erro: 'chave_invalida' };
  }
  if (corpo.formato_consulta !== 1 || corpo.consulta !== 'gastos') return { ok: false, erro: 'formato_invalido' };
  return { ok: true };
}

/**
 * Escolhas do app (script 0.10.0, decisão D15): { formato_escolhas: 1, chave, categorias: [...], escolhas: [...] }.
 * Cada escolha diz a categoria de UM aviso, pelo ID. Não traz loja, descrição nem texto de aviso.
 */
var ESCOLHAS_MAXIMO = 50;
var CATEGORIAS_APP_MAXIMO = 40;
var TAMANHO_CATEGORIA = 40;

function ehEscolhas(corpo) { return !!corpo && typeof corpo === 'object' && 'formato_escolhas' in corpo; }

function nomeDeCategoriaValido(c) {
  return typeof c === 'string' && c.length > 0 && c.length <= TAMANHO_CATEGORIA && c === c.trim() && !/[\u0000-\u001f\u2028\u2029]/.test(c);
}

function validarEscolhas(corpo, chaveEsperada) {
  if (!chaveEsperada || typeof corpo.chave !== 'string' || !compararSeguro(corpo.chave, chaveEsperada)) {
    return { ok: false, erro: 'chave_invalida' };
  }
  var invalido = { ok: false, erro: 'formato_invalido' };
  if (corpo.formato_escolhas !== 1 || !Array.isArray(corpo.escolhas) || !Array.isArray(corpo.categorias)) return invalido;
  if (corpo.escolhas.length > ESCOLHAS_MAXIMO) return { ok: false, erro: 'lote_grande' };
  if (!corpo.categorias.length || corpo.categorias.length > CATEGORIAS_APP_MAXIMO || !corpo.categorias.every(nomeDeCategoriaValido)) return invalido;
  return corpo.escolhas.every(escolhaValida) ? { ok: true } : invalido;
}

/** categoria vazia: o Isaac devolveu o gasto (volta a ficar sem categoria). lancar: só no que não teve aviso (salário à mão, linha do extrato em PDF). */
function escolhaValida(e) {
  if (!e || typeof e !== 'object' || typeof e.id !== 'string' || !PADRAO_ID.test(e.id)) return false;
  if (e.categoria !== '' && !nomeDeCategoriaValido(e.categoria)) return false;
  if (e.reembolso_de !== '' && !nomeDeCategoriaValido(e.reembolso_de)) return false;
  if (['saida', 'entrada', 'nenhum'].indexOf(e.sinal) < 0) return false;
  // vez: cresce a cada escolha no celular. Um pedido atrasado, que chega depois de um mais novo, perde.
  if (typeof e.vez !== 'number' || e.vez < 0 || Math.floor(e.vez) !== e.vez) return false;
  if (e.lancar === undefined) return true;
  var l = e.lancar;
  return !!l && typeof l === 'object' && inteiroNaoNegativo(l.centavos) && l.centavos > 0 && horaValida(l.hora) &&
    typeof l.descricao === 'string' && l.descricao.length <= 80 && (l.origem === undefined || l.origem === 'extrato');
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

function inteiroNaoNegativo(n) { return typeof n === 'number' && n >= 0 && n <= 1e9 && Math.floor(n) === n; }

/** Situação do celular (formato_envio 2; no 3, também os contadores; no 4, também os do funil). Horas vazias quando não há. */
function situacaoValida(s, formato) {
  if (formato >= 4 && !(s && typeof s === 'object' && CONTADORES_FUNIL.every(function (k) { return inteiroNaoNegativo(s[k]); }))) return false;
  if (formato >= 3 && !(s && typeof s === 'object' && CONTADORES.every(function (k) { return inteiroNaoNegativo(s[k]); }))) return false;
  return !!s && typeof s === 'object' && !Array.isArray(s) &&
    typeof s.acesso_notificacoes === 'boolean' &&
    typeof s.bateria_liberada === 'boolean' &&
    typeof s.versao_sistema === 'string' &&
    typeof s.autoteste === 'string' && /^[a-z_]{1,20}$/.test(s.autoteste) &&
    (s.hora_autoteste === '' || horaValida(s.hora_autoteste)) &&
    typeof s.falhas_seguidas_autoteste === 'number' && s.falhas_seguidas_autoteste >= 0 &&
    Math.floor(s.falhas_seguidas_autoteste) === s.falhas_seguidas_autoteste &&
    (s.mais_antigo_esperando === '' || horaValida(s.mais_antigo_esperando));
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
var RE_NUMERO_COMPLETO = /(?<![\d,])(?:\d(?:[.-]?\d){12,18}|\d{4}(?: \d{4}){3}(?: \d{1,3})?|\d{4} \d{6} \d{4,5})(?![\d,])/g;
var RE_CPF_FORMATADO = /(?<![\d*.])[\d*]{3}\.[\d*]{3}\.[\d*]{3}-[\d*]{2}(?![\d*])/g;
var RE_CPF_SEM_PONTOS = /\b(CPF\s*:?\s*)\d{11}(?!\d)/gi;
var RE_AGENCIA_CONTA = /\b(ag[eê]ncia|ag\.?|conta(?:\s+corrente)?|c\/c|cc)(\s*:?\s*(?:n[º°o]\.?\s*)?)(\d[\d.-]{2,}\d)(?![\d\/]|,\d\d|\.\d{3})/gi;
var RE_FINAL_CARTAO = /\b(final|terminad[oa] em|termina[çc][ãa]o|cart[ãa]o)(\s*:?\s*)(\d{4})(?![\dA-Za-z])(?!,\d\d|\.\d{3})/gi;

function mascarar(texto) {
  return String(texto)
    .replace(RE_NUMERO_COMPLETO, MASCARA)
    .replace(RE_CPF_FORMATADO, function (m) { return /\d/.test(m) ? '***.***.***-**' : m; })
    .replace(RE_CPF_SEM_PONTOS, function (m, a) { return a + '***********'; })
    .replace(RE_AGENCIA_CONTA, function (m, a, b) { return a + b + MASCARA; })
    .replace(RE_FINAL_CARTAO, function (m, a, b) { return a + b + MASCARA; });
}

// Segunda trava do filtro de segurança (decisão D1/D2). Mesma regra do app (core/.../FiltroSeguranca.kt);
// exemplos comuns aos dois: exemplos/seguranca.tsv. Se o aviso é de segurança, o e-mail sai com o texto omitido.
var TEXTO_OMITIDO = '[aviso de segurança omitido]';
var RE_SEG_CODIGO_BARRAS = /codigo\s+de\s+barras/g;
var RE_SEG_PALAVRAS = /\b(codigo|token|senha|verificacao|verifique|novo\s+acesso|autorize|autorizar)\b/;
var RE_SEG_IDENTIDADE = /\bconfirm(?:e|ar)\b(?:\W+\w+){0,3}?\W+identidade\b/;
var RE_SEG_PEDIDO = /\b(use|usar|digite|digitar|informe|informar|insira|inserir|confirme|confirmar|valide|validar|entrar|login|acesso|acessar)\b/;
var RE_SEG_NUMERO_CURTO = /(?<![\d.,\/:\-]|r\$\s?)\d{4,8}(?![\d]|[.,\/:\-]\d)/g;
var RE_SEG_TELEFONE = /\(\d{2}\)\s*\d{4,5}[- ]?\d{4}|(?<![\d.,\/\-])\d{4,5}-\d{4}(?![\d])|\+55\s?\d{2}\s?\d{4,5}[- ]?\d{4}|\b0800[ -]?\d{3}[ -]?\d{4}/;
var JANELA_SEGURANCA = 30;

function ehAvisoDeSeguranca(titulo, texto) {
  var partes = [];
  if (typeof titulo === 'string') partes.push(titulo);
  if (typeof texto === 'string') partes.push(texto);
  var t = partes.join('\n').normalize('NFD').replace(/\p{Mn}+/gu, '').toLowerCase();
  if (!t.trim()) return false;
  var s = t.replace(RE_SEG_CODIGO_BARRAS, ' ');
  if (RE_SEG_PALAVRAS.test(s) || RE_SEG_IDENTIDADE.test(s) || RE_SEG_TELEFONE.test(s)) return true;
  var m;
  RE_SEG_NUMERO_CURTO.lastIndex = 0;
  while ((m = RE_SEG_NUMERO_CURTO.exec(s)) !== null) {
    var de = Math.max(0, m.index - JANELA_SEGURANCA);
    var ate = Math.min(s.length, m.index + m[0].length + JANELA_SEGURANCA);
    if (RE_SEG_PEDIDO.test(s.substring(de, ate))) return true;
  }
  return false;
}

// Trava de valores: a lista de "R$ ..." do texto tem de ser a mesma antes e depois da máscara.
var RE_VALOR_REAIS = /R\$\s?\d[\d.]*(?:,\d{1,2})?/g;

function listaValores(texto) { return String(texto).match(RE_VALOR_REAIS) || []; }

/** Verdadeiro se a máscara mudou algum valor em reais (a máscara vale mesmo assim). */
function valorAlterado(texto) {
  return JSON.stringify(listaValores(texto)) !== JSON.stringify(listaValores(mascarar(texto)));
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
  if (ehAvisoDeSeguranca(aviso.titulo, aviso.texto)) {
    // D2: o e-mail é criado (a sequência não tem buraco), mas sem o conteúdo do aviso.
    aviso = Object.assign({}, aviso, { titulo: TEXTO_OMITIDO, texto: TEXTO_OMITIDO });
  }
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

/* ---------- Resumo diário e alertas (tarefa 3.4) ---------- */

var HORAS_ATRASO = 24;
var HORAS_SEM_AVISOS = 72;
var HORAS_SEM_AVISOS_NUNCA = 24; // decisão D10: se nunca chegou nenhum aviso, é falha de configuração quase certa
var UMA_HORA = 3600000;

/** O que o script guarda do último envio: a hora, a versão do app, os pendentes e a situação (null no formato 1). */
function registrarSituacao(corpo, agoraMs) {
  return {
    hora_ms: agoraMs,
    versao_app: String(corpo.versao_app || ''),
    pendentes_no_celular: corpo.pendentes_no_celular,
    situacao: corpo.formato_envio >= 2 ? corpo.situacao : null
  };
}

/** Horas de chegada dos avisos que chegaram ao celular há mais de 24 horas. */
function chegaramAtrasados(avisos, agoraMs) {
  return avisos
    .filter(function (a) { return agoraMs - Date.parse(a.hora_chegada) > HORAS_ATRASO * UMA_HORA; })
    .map(function (a) { return a.hora_chegada; });
}

/**
 * Decide os e-mails de alerta deste envio. anterior e atual vêm de registrarSituacao; entreguesAtrasados
 * são as chegadas dos avisos criados agora com mais de 24 horas; ultimos guarda, por tipo, a hora do
 * último alerta. Cada tipo sai no máximo uma vez a cada 24 horas.
 * - acesso_desligado e bateria_restrita: quando o ajuste cai (ou já chega desligado no primeiro contato).
 * - autoteste_falhou: quando chega uma falha nova (hora do autoteste diferente da anterior).
 * - aviso_atrasado: aviso entregue com mais de 24 horas, ou um esperando no celular há mais de 24 horas.
 * - sem_avisos (D4): nenhum aviso virou e-mail há mais de 72 horas (ultimoAvisoMs); o celular está falando com o script.
 *   Se nunca chegou nenhum aviso (jaHouveAviso === false; ultimoAvisoMs é então o primeiro contato), o limite é 24 horas (D10).
 */
function decidirAlertas(anterior, atual, entreguesAtrasados, ultimos, agoraMs, ultimoAvisoMs, jaHouveAviso) {
  var lista = [];
  var s = atual && atual.situacao;
  var a = anterior && anterior.situacao;
  if (s) {
    if (!s.acesso_notificacoes && !(a && a.acesso_notificacoes === false)) lista.push({ tipo: 'acesso_desligado' });
    if (!s.bateria_liberada && !(a && a.bateria_liberada === false)) lista.push({ tipo: 'bateria_restrita' });
    if (s.autoteste === 'falhou' && !(a && a.autoteste === 'falhou' && a.hora_autoteste === s.hora_autoteste)) {
      lista.push({ tipo: 'autoteste_falhou', hora_autoteste: s.hora_autoteste, falhas_seguidas: s.falhas_seguidas_autoteste });
    }
  }
  var esperando = s && s.mais_antigo_esperando &&
    agoraMs - Date.parse(s.mais_antigo_esperando) > HORAS_ATRASO * UMA_HORA ? s.mais_antigo_esperando : '';
  if (entreguesAtrasados.length > 0 || esperando) {
    var maisAntigo = entreguesAtrasados.slice().sort(function (x, y) { return Date.parse(x) - Date.parse(y); })[0] || '';
    lista.push({
      tipo: 'aviso_atrasado',
      entregues_com_atraso: entreguesAtrasados.length,
      mais_antigo: maisAntigo ? horaBrasilIso(maisAntigo) : '',
      esperando_desde: esperando ? horaBrasilIso(esperando) : ''
    });
  }
  var nunca = jaHouveAviso === false;
  var limite = nunca ? HORAS_SEM_AVISOS_NUNCA : HORAS_SEM_AVISOS;
  if (typeof ultimoAvisoMs === 'number' && ultimoAvisoMs > 0 && agoraMs - ultimoAvisoMs > limite * UMA_HORA) {
    var semAvisos = {
      tipo: 'sem_avisos',
      ultimo_aviso: nunca ? 'nenhum' : horaBrasilIso(ultimoAvisoMs),
      horas_sem_avisos: Math.floor((agoraMs - ultimoAvisoMs) / UMA_HORA),
      limite_horas: limite
    };
    if (nunca) semAvisos.primeiro_contato = horaBrasilIso(ultimoAvisoMs);
    lista.push(semAvisos);
  }
  return lista.filter(function (x) {
    var ultimo = ultimos && ultimos[x.tipo];
    return !(typeof ultimo === 'number' && agoraMs - ultimo < HORAS_ATRASO * UMA_HORA);
  });
}

var TEXTOS_ALERTA = {
  acesso_desligado: {
    frase: 'o app perdeu o acesso a notificações',
    explicacao: 'Sem esse acesso, o app não lê os avisos do Itaú.',
    fazer: 'O que fazer: no celular, abra o app, toque em "Conferir os ajustes do celular" e no botão "Abrir acesso às notificações", e ligue o app de novo.'
  },
  bateria_restrita: {
    frase: 'o app perdeu a liberação de bateria',
    explicacao: 'Sem ela, o Android pode parar a leitura dos avisos quando o celular fica parado.',
    fazer: 'O que fazer: no celular, abra o app, toque em "Conferir os ajustes do celular" e em "Abrir a liberação de bateria do Android", e libere o app de novo.'
  },
  autoteste_falhou: {
    frase: 'o autoteste da leitura falhou',
    explicacao: 'A leitura não viu, em 10 minutos, a notificação de teste do próprio app. O app já reconectou a leitura sozinho.',
    fazer: 'O que fazer: no celular, abra o app e toque em "Testar a leitura agora". Se falhar de novo, toque em "Conferir os ajustes do celular" e confira os sete itens.'
  },
  sem_avisos: {
    frase: 'nenhum aviso do Itaú há mais de 72 horas',
    explicacao: 'O celular está falando com o script, mas nenhum aviso do Itaú virou e-mail há mais de 72 horas. Pode ser só um período sem movimento na conta, ou a leitura pode não estar pegando os avisos do Itaú.',
    fazer: 'O que fazer: no celular, abra o app e toque em "Ver o diagnóstico" (veja "lidos_7_dias" e "ultima_captura"); depois toque em "Testar a leitura agora".'
  },
  aviso_atrasado: {
    frase: 'aviso do Itaú com mais de 24 horas de atraso',
    explicacao: 'Um ou mais avisos levaram mais de 24 horas para virar e-mail. Eles não se perdem: ficam no celular até serem entregues.',
    fazer: 'O que fazer: confira se o celular tem internet e abra o app para ver se a tela mostra algum erro no envio.'
  },
  limite: {
    frase: 'a conta entrou no Limite da Conta',
    explicacao: 'O Itaú avisou que a conta corrente entrou no limite. A planilha marca a data e conta os dias sem juros do mês.',
    fazer: 'O que fazer: se der, cubra o saldo (um resgate de cofrinho só cai no dia útil seguinte) e faça a conferência na planilha quando o saldo voltar a ficar positivo.'
  },
  dias_sem_juros: {
    frase: 'faltam 2 dias sem juros ou menos no limite',
    explicacao: 'A conta está no limite e quase todos os dias sem juros do mês já foram usados (veja usados e por_mes).',
    fazer: 'O que fazer: cubra o saldo da conta antes que os juros comecem a contar.'
  },
  planilha_parada: {
    frase: 'o script não consegue gravar na planilha',
    explicacao: 'Os avisos continuam virando e-mail, mas o script não conseguiu gravar na planilha. Eles esperam na fila e entram quando a planilha voltar.',
    fazer: 'O que fazer: abra o editor do script, veja em Execuções o erro de "processar" e confira se a planilha ainda existe.'
  },
  planilha_coluna: {
    frase: 'falta uma coluna ou um cabeçalho na planilha',
    explicacao: 'O script acha as colunas pelo nome no cabeçalho. Uma delas sumiu ou foi renomeada (veja faltando), então nada foi gravado. Os avisos esperam na fila.',
    fazer: 'O que fazer: na planilha, devolva o nome do cabeçalho (desfazer com Ctrl+Z, ou digitar o nome de novo). Na passada seguinte tudo entra.'
  },
  fila_cheia: {
    frase: 'a fila da planilha passou da metade',
    explicacao: 'Os avisos esperam numa fila até entrarem na planilha. Com a fila cheia, eles continuam virando e-mail, mas ficam fora da planilha (veja fora_da_planilha).',
    fazer: 'O que fazer: veja o alerta de planilha parada, se houver, e resolva o que impede a gravação. Os avisos de fora da planilha voltam com a importação do extrato.'
  }
};

/**
 * Junta aos alertas novos os que o Gmail recusou no envio anterior (um por tipo; o novo vale mais),
 * para um alerta recusado não se perder. Os pendentes também respeitam o limite de um por tipo a cada 24 horas.
 */
function juntarAlertas(novos, pendentes, ultimos, agoraMs) {
  var lista = novos.slice();
  (pendentes || []).forEach(function (p) {
    if (!p || !TEXTOS_ALERTA[p.tipo]) return;
    if (lista.some(function (n) { return n.tipo === p.tipo; })) return;
    var ultimo = ultimos && ultimos[p.tipo];
    if (typeof ultimo === 'number' && agoraMs - ultimo < HORAS_ATRASO * UMA_HORA) return;
    lista.push(p);
  });
  return lista;
}

/**
 * Estado dos alertas (A-4), todo o que o script precisa lembrar entre dois envios, e as duas funções puras que o usam.
 * estado: { anterior (último registro do celular), ultimos (hora do último alerta de cada tipo), pendentes (alertas que
 * o Gmail recusou), ultimoAvisoMs, marcaAviso (valor de AVISO_JA_CHEGOU), ids (IDs já entregues) }.
 * Devolve { jaHouveAviso, alertas }: os alertas a mandar agora (novos e pendentes). Quem chama manda cada um e
 * entrega o resultado a fecharAlertas.
 */
function planejarAlertas(estado, atual, entreguesAtrasados, agoraMs) {
  var jaHouveAviso = jaChegouAviso(estado.marcaAviso, estado.ids);
  var novos = decidirAlertas(estado.anterior, atual, entreguesAtrasados, estado.ultimos || {}, agoraMs, estado.ultimoAvisoMs, jaHouveAviso);
  return { jaHouveAviso: jaHouveAviso, alertas: juntarAlertas(novos, estado.pendentes, estado.ultimos || {}, agoraMs) };
}

/** Depois de tentar mandar: resultados = [{ alerta, enviado }]. Devolve { ultimos, falhos } para guardar. */
function fecharAlertas(estado, resultados, agoraMs) {
  var ultimos = {};
  Object.keys(estado.ultimos || {}).forEach(function (k) { ultimos[k] = estado.ultimos[k]; });
  var falhos = [];
  resultados.forEach(function (r) {
    if (r.enviado) ultimos[r.alerta.tipo] = agoraMs;
    else falhos.push(r.alerta);
  });
  return { ultimos: ultimos, falhos: falhos };
}

/** E-mail [ITAU-ALERTA] de um alerta de decidirAlertas. registro é o envio que gerou o alerta. */
function montarEmailAlerta(alerta, registro, agoraMs) {
  var t = TEXTOS_ALERTA[alerta.tipo];
  var s = registro && registro.situacao;
  if (alerta.tipo === 'sem_avisos') t = textoSemAvisos(alerta);
  var linhas = [
    'tipo: ' + alerta.tipo,
    'hora: ' + horaBrasilIso(agoraMs),
    'versao_app: ' + (registro && registro.versao_app || 'sem_informacao'),
    'versao_sistema: ' + (s && s.versao_sistema || 'sem_informacao')
  ];
  Object.keys(alerta).forEach(function (k) {
    if (k !== 'tipo') linhas.push(k + ': ' + alerta[k]);
  });
  // Com o formato 4, o funil de leitura do celular vai junto: mostra em que ponto os avisos deixam de aparecer.
  var funil = contadoresFunilDe(s);
  if (alerta.tipo === 'sem_avisos' && funil) CONTADORES_FUNIL.forEach(function (k) { linhas.push(k + ': ' + funil[k]); });
  linhas.push('', t.explicacao, t.fazer);
  return {
    assunto: '[ITAU-ALERTA] ' + horaBrasilCurta(agoraMs) + ' ' + t.frase,
    corpo: linhas.join('\r\n') + '\r\n'
  };
}

/** Texto do alerta sem_avisos: o de sempre (72 horas) ou, se nunca chegou aviso (D10), o das três causas prováveis. */
function textoSemAvisos(alerta) {
  var base = TEXTOS_ALERTA.sem_avisos;
  var horas = alerta.limite_horas || HORAS_SEM_AVISOS;
  if (alerta.ultimo_aviso !== 'nenhum') {
    return { frase: 'nenhum aviso do Itaú há mais de ' + horas + ' horas', explicacao: base.explicacao, fazer: base.fazer };
  }
  return {
    frase: 'nenhum aviso do Itaú chegou desde o primeiro contato do celular (' + horas + ' horas)',
    explicacao: 'O celular está falando com o script, mas nunca chegou nenhum aviso do Itaú. Quase sempre é configuração. ' +
      'As três causas mais prováveis: (1) as notificações do app do Itaú estão desligadas, no Android ou dentro do app do Itaú; ' +
      '(2) o app do Itaú tem outro nome de pacote que o esperado (veja pacotes_parecidos); (3) o Itaú manda um formato de ' +
      'notificação que o app ainda não leu (veja itau_sem_texto). Com itau_vistas igual a zero, a notificação nem chegou ao app (causas 1 e 2).',
    fazer: base.fazer
  };
}

/** Soma ao período do resumo as sequências dos avisos criados agora. */
function somarEntregues(periodo, sequencias, agoraMs) {
  var p = periodo || { desde_ms: agoraMs, entregues: 0, seq_min: 0, seq_max: 0 };
  if (sequencias.length === 0) return p;
  var min = p.seq_min, max = p.seq_max;
  sequencias.forEach(function (n) {
    if (!min || n < min) min = n;
    if (n > max) max = n;
  });
  return { desde_ms: p.desde_ms, entregues: p.entregues + sequencias.length, seq_min: min, seq_max: max };
}

/**
 * R-2: já chegou algum aviso? A marca AVISO_JA_CHEGOU só existe desde a 0.6.0; um script que já entregava avisos antes
 * não a tem, mas guarda os IDs entregues (baldes IDS_*). marca: valor da propriedade; ids: os IDs guardados (objeto).
 */
function jaChegouAviso(marca, ids) {
  return marca === '1' || !!ids && Object.keys(ids).length > 0;
}

/** Os contadores do funil (formato 4) que estão numa situação, ou null (formatos 1 a 3). */
function contadoresFunilDe(situacao) {
  if (!situacao || !CONTADORES_FUNIL.every(function (k) { return inteiroNaoNegativo(situacao[k]); })) return null;
  var c = {};
  CONTADORES_FUNIL.forEach(function (k) { c[k] = situacao[k]; });
  return c;
}

/** Os contadores do formato 3 que estão numa situação (e os do funil, se for formato 4), ou null (formatos 1 e 2). */
function contadoresDe(situacao) {
  if (!situacao || !CONTADORES.every(function (k) { return inteiroNaoNegativo(situacao[k]); })) return null;
  var c = {};
  CONTADORES.forEach(function (k) { c[k] = situacao[k]; });
  var funil = contadoresFunilDe(situacao);
  if (funil) CONTADORES_FUNIL.forEach(function (k) { c[k] = funil[k]; });
  return c;
}

/**
 * Contadores do resumo: o que aconteceu desde o resumo anterior (atual menos o que foi visto no resumo anterior;
 * se o número do celular caiu, o app foi reinstalado e vale o atual). Retidos é quantos estão retidos agora.
 * Sem contadores (formato 1 ou 2): null.
 */
function contadoresDoDia(situacao, anteriores) {
  var atual = contadoresDe(situacao);
  if (!atual) return null;
  var dia = {};
  // R-6: se o resumo anterior não guardou o funil (era do formato 3), não há com o que comparar: o total desde a
  // instalação não é o do dia, então as chaves do funil que somam ficam de fora ("sem_informacao" no resumo).
  var semBaseDoFunil = !!anteriores && typeof anteriores.itau_vistas !== 'number';
  Object.keys(atual).forEach(function (k) {
    var ehFunil = CONTADORES_FUNIL.indexOf(k) >= 0;
    var deAgora = CONTADORES_DE_AGORA.indexOf(k) >= 0;
    if (ehFunil && !deAgora && semBaseDoFunil) return;
    var antes = anteriores && typeof anteriores[k] === 'number' ? anteriores[k] : 0;
    dia[k] = deAgora || atual[k] < antes ? atual[k] : atual[k] - antes;
  });
  return dia;
}

/**
 * E-mail [ITAU-RESUMO] do dia. periodo: avisos entregues desde o resumo anterior (somarEntregues);
 * registro: o último envio do celular (registrarSituacao). Os dois podem ser null.
 */
function montarEmailResumo(periodo, registro, agoraMs, versaoScript, contadoresAnteriores) {
  var p = periodo || { desde_ms: 0, entregues: 0, seq_min: 0, seq_max: 0 };
  var s = registro && registro.situacao;
  var sem = 'sem_informacao';
  var hoje = horaBrasilIso(agoraMs);
  var dia = contadoresDoDia(s, contadoresAnteriores);
  var linhas = [
    'tipo: resumo',
    'data: ' + hoje.substr(0, 10),
    'desde: ' + (p.desde_ms ? horaBrasilIso(p.desde_ms) : sem),
    'avisos_entregues: ' + p.entregues,
    'sequencias: ' + (p.entregues > 0 ? '#' + seisDigitos(p.seq_min) + ' a #' + seisDigitos(p.seq_max) : 'nenhuma'),
    'pendentes_no_celular: ' + (registro ? registro.pendentes_no_celular : sem),
    'ultimo_contato: ' + (registro ? horaBrasilIso(registro.hora_ms) : 'nenhum'),
    'acesso_notificacoes: ' + (s ? (s.acesso_notificacoes ? 'ligado' : 'desligado') : sem),
    'bateria_liberada: ' + (s ? (s.bateria_liberada ? 'sim' : 'nao') : sem),
    'autoteste: ' + (s ? s.autoteste : sem),
    'hora_autoteste: ' + (s ? (s.hora_autoteste || 'nenhuma') : sem),
    'falhas_seguidas_autoteste: ' + (s ? s.falhas_seguidas_autoteste : sem)
  ].concat(CONTADORES.map(function (k) { return k + ': ' + (dia ? dia[k] : sem); })).concat(
    // As linhas do funil só existem com o formato 4: nos formatos 1 a 3 o resumo continua como era.
    dia && contadoresFunilDe(s) ? CONTADORES_FUNIL.map(function (k) { return k + ': ' + (typeof dia[k] === 'number' ? dia[k] : sem); }) : []
  ).concat([
    'versao_app: ' + (registro && registro.versao_app || sem),
    'versao_sistema: ' + (s && s.versao_sistema || sem),
    'versao_script: ' + versaoScript
  ]);
  var olhar = [];
  if (dia) {
    var q = function (n, um, varios) { return n === 1 ? '1 ' + um : n + ' ' + varios; };
    if (dia.descartados_seguranca > 0) olhar.push(q(dia.descartados_seguranca, 'aviso de segurança foi barrado no celular', 'avisos de segurança foram barrados no celular'));
    if (dia.valor_alterado > 0) olhar.push(q(dia.valor_alterado, 'valor em reais foi mexido pela máscara', 'valores em reais foram mexidos pela máscara'));
    if (dia.remascarados > 0) olhar.push(q(dia.remascarados, 'aviso foi mascarado de novo no celular', 'avisos foram mascarados de novo no celular'));
    if (dia.retidos > 0) olhar.push(q(dia.retidos, 'aviso está retido no celular', 'avisos estão retidos no celular'));
    if (dia.repetidos_ignorados > 0) olhar.push(q(dia.repetidos_ignorados, 'aviso repetido foi ignorado no celular', 'avisos repetidos foram ignorados no celular'));
  }
  if (dia && typeof dia.itau_sem_texto === 'number') {
    if (dia.itau_sem_texto > 0) olhar.push(q(dia.itau_sem_texto, 'notificação do Itaú chegou sem texto e não virou aviso', 'notificações do Itaú chegaram sem texto e não viraram aviso'));
  }
  if (dia && dia.pacotes_parecidos > 0) olhar.push('o celular viu um app com "itau" no nome que não é o esperado (abra o diagnóstico do app)');
  if (s && !s.acesso_notificacoes) olhar.push('o acesso a notificações está desligado');
  if (s && !s.bateria_liberada) olhar.push('a liberação de bateria está desligada');
  if (s && s.autoteste === 'falhou') {
    olhar.push('o autoteste falhou ' + (s.falhas_seguidas_autoteste === 1 ? '1 vez' : s.falhas_seguidas_autoteste + ' vezes seguidas'));
  }
  if (registro && registro.pendentes_no_celular > 0) {
    olhar.push(registro.pendentes_no_celular === 1 ? '1 aviso espera no celular' : registro.pendentes_no_celular + ' avisos esperam no celular');
  }
  if (!registro || agoraMs - registro.hora_ms > HORAS_ATRASO * UMA_HORA) olhar.push('o celular não falou com o script nas últimas 24 horas');
  linhas.push('', olhar.length ? 'Para olhar: ' + olhar.join('; ') + '.' : 'Tudo certo.');
  return {
    assunto: '[ITAU-RESUMO] ' + hoje.substr(8, 2) + '/' + hoje.substr(5, 2) + '/' + hoje.substr(0, 4),
    corpo: linhas.join('\r\n') + '\r\n'
  };
}

/** Data no horário de Brasília, como 2026-12-10. */
function diaBrasil(ms) { return horaBrasilIso(ms).substr(0, 10); }

if (typeof module !== 'undefined') {
  module.exports = {
    FORMATO_ENVIO: FORMATO_ENVIO, LOTE_MAXIMO: LOTE_MAXIMO,
    validarEnvio: validarEnvio, ehConsulta: ehConsulta, validarConsulta: validarConsulta, ehEscolhas: ehEscolhas, validarEscolhas: validarEscolhas,
    ESCOLHAS_MAXIMO: ESCOLHAS_MAXIMO, horaBrasilIso: horaBrasilIso, horaBrasilCurta: horaBrasilCurta,
    montarEmailAviso: montarEmailAviso, montarEmailSilencio: montarEmailSilencio,
    montarMime: montarMime, limparIdsAntigos: limparIdsAntigos, caberNoBalde: caberNoBalde, chaveCurta: chaveCurta, emSilencio: emSilencio,
    umaLinha: umaLinha, mascarar: mascarar,
    listaValores: listaValores, valorAlterado: valorAlterado,
    ehAvisoDeSeguranca: ehAvisoDeSeguranca, TEXTO_OMITIDO: TEXTO_OMITIDO,
    jaChegouAviso: jaChegouAviso, planejarAlertas: planejarAlertas, fecharAlertas: fecharAlertas, registrarSituacao: registrarSituacao, chegaramAtrasados: chegaramAtrasados, decidirAlertas: decidirAlertas,
    montarEmailAlerta: montarEmailAlerta, juntarAlertas: juntarAlertas, somarEntregues: somarEntregues, montarEmailResumo: montarEmailResumo,
    dois: dois, OFFSET_BRASIL_MIN: OFFSET_BRASIL_MIN, TEXTOS_ALERTA: TEXTOS_ALERTA,
    diaBrasil: diaBrasil, contadoresDe: contadoresDe, contadoresFunilDe: contadoresFunilDe, contadoresDoDia: contadoresDoDia,
    CONTADORES: CONTADORES, CONTADORES_FUNIL: CONTADORES_FUNIL
  };
}
