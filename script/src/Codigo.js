/**
 * Parte do script que conversa com o Google (Gmail, Propriedades, Trava).
 * As regras ficam em Regras.js, testadas no computador.
 *
 * Propriedades do script:
 *   CHAVE           chave secreta do app (gerada por gerarChave)
 *   ULTIMO_CONTATO  ms do último envio recebido do celular
 *   ALERTA_SILENCIO ms do último alerta de silêncio criado
 *   IDS_0 .. IDS_f  IDs já entregues, divididos pelo primeiro caractere
 */

var NOME_MARCADOR = 'Itaú/Avisos';
var VERSAO_SCRIPT = '0.2.0';

function doGet() {
  return ContentService.createTextOutput('');
}

function doPost(e) {
  var props = PropertiesService.getScriptProperties();
  var corpo;
  try {
    corpo = JSON.parse(e && e.postData ? e.postData.contents : '');
  } catch (err) {
    return responder({ ok: false, erro: 'formato_invalido' });
  }
  var validacao = validarEnvio(corpo, props.getProperty('CHAVE'));
  if (!validacao.ok) return responder(validacao);

  var trava = LockService.getScriptLock();
  if (!trava.tryLock(30000)) return responder({ ok: false, erro: 'ocupado' });
  try {
    var agora = Date.now();
    props.setProperty('ULTIMO_CONTATO', String(agora));
    var ids = lerIds(props);
    var resultados = [];
    var marcador = idDoMarcador();
    var endereco = Session.getEffectiveUser().getEmail();

    for (var i = 0; i < corpo.avisos.length; i++) {
      var aviso = corpo.avisos[i];
      if (ids[aviso.id]) {
        resultados.push({ id: aviso.id, situacao: 'ja_existia', gmail_id: ids[aviso.id].g });
        continue;
      }
      var email = montarEmailAviso(aviso, new Date(agora).toISOString(), corpo.pendentes_no_celular);
      var gmailId;
      try {
        gmailId = inserirNoGmail(endereco, email, agora, [marcador]);
      } catch (err) {
        gravarIds(props, ids);
        return responder({ ok: false, erro: 'falha_gmail', resultados: resultados });
      }
      ids[aviso.id] = { g: gmailId, t: agora };
      resultados.push({ id: aviso.id, situacao: 'criado', gmail_id: gmailId });
    }
    gravarIds(props, limparIdsAntigos(ids, agora));
    return responder({ ok: true, versao_script: VERSAO_SCRIPT, resultados: resultados });
  } finally {
    trava.releaseLock();
  }
}

function responder(obj) {
  return ContentService.createTextOutput(JSON.stringify(obj))
    .setMimeType(ContentService.MimeType.JSON);
}

function inserirNoGmail(endereco, email, agora, marcadores) {
  var mime = montarMime(endereco, email.assunto, email.corpo, agora, function (s) {
    return Utilities.base64Encode(s, Utilities.Charset.UTF_8);
  });
  var msg = Gmail.Users.Messages.insert(
    { raw: Utilities.base64EncodeWebSafe(mime, Utilities.Charset.UTF_8), labelIds: marcadores.concat(['UNREAD']) },
    'me'
  );
  return msg.id;
}

function idDoMarcador() {
  var cache = CacheService.getScriptCache();
  var guardado = cache.get('MARCADOR');
  if (guardado) return guardado;
  var lista = Gmail.Users.Labels.list('me').labels || [];
  var achado = lista.filter(function (l) { return l.name === NOME_MARCADOR; })[0];
  if (!achado) {
    achado = Gmail.Users.Labels.create(
      { name: NOME_MARCADOR, labelListVisibility: 'labelShow', messageListVisibility: 'show' }, 'me');
  }
  cache.put('MARCADOR', achado.id, 21600);
  return achado.id;
}

function lerIds(props) {
  var todas = props.getProperties();
  var ids = {};
  Object.keys(todas).forEach(function (k) {
    if (k.indexOf('IDS_') === 0) {
      var parte = JSON.parse(todas[k]);
      Object.keys(parte).forEach(function (id) { ids[id] = parte[id]; });
    }
  });
  return ids;
}

function gravarIds(props, ids) {
  var baldes = {};
  '0123456789abcdef'.split('').forEach(function (c) { baldes['IDS_' + c] = {}; });
  Object.keys(ids).forEach(function (id) { baldes['IDS_' + id.charAt(0)][id] = ids[id]; });
  var saida = {};
  Object.keys(baldes).forEach(function (k) { saida[k] = JSON.stringify(baldes[k]); });
  props.setProperties(saida, false);
}

/** Gatilho de hora em hora: cria um alerta se o celular sumir por mais de 36 horas. */
function verificarSilencio() {
  var props = PropertiesService.getScriptProperties();
  var ultimo = Number(props.getProperty('ULTIMO_CONTATO'));
  var agora = Date.now();
  if (!ultimo || !emSilencio(ultimo, agora)) return;
  var ultimoAlerta = Number(props.getProperty('ALERTA_SILENCIO') || 0);
  if (agora - ultimoAlerta < 24 * 3600000) return; // no máximo um alerta por dia
  var email = montarEmailSilencio(ultimo, agora);
  inserirNoGmail(Session.getEffectiveUser().getEmail(), email, agora, ['INBOX', idDoMarcador()]);
  props.setProperty('ALERTA_SILENCIO', String(agora));
}

/** Rode uma vez no editor: cria a chave e mostra no registro de execução. */
function gerarChave() {
  var bytes = [];
  for (var i = 0; i < 4; i++) bytes.push(Utilities.getUuid().replace(/-/g, ''));
  var chave = bytes.join('');
  PropertiesService.getScriptProperties().setProperty('CHAVE', chave);
  Logger.log('Chave do app (copie para a tela de configuração do app): ' + chave);
}

/** Rode uma vez no editor: instala o gatilho de silêncio. */
function instalarGatilhos() {
  ScriptApp.getProjectTriggers().forEach(function (t) {
    if (t.getHandlerFunction() === 'verificarSilencio') ScriptApp.deleteTrigger(t);
  });
  ScriptApp.newTrigger('verificarSilencio').timeBased().everyHours(1).create();
}
