/**
 * Parte do script que conversa com o Google (Gmail, Propriedades, Trava).
 * As regras ficam em Regras.js, testadas no computador.
 *
 * Propriedades do script:
 *   CHAVE           chave secreta do app (gerada por gerarChave)
 *   ULTIMO_CONTATO  ms do último envio recebido do celular
 *   ULTIMO_AVISO    ms do último aviso que virou e-mail (no primeiro contato, a hora dele, para contar as 72 horas do alerta sem_avisos)
 *   CONTADORES_RESUMO contadores do celular vistos no último resumo diário (JSON), para o resumo mostrar só o que mudou no dia
 *   ALERTA_SILENCIO ms do último alerta de silêncio criado
 *   SITUACAO        último envio do celular: hora, versão do app, pendentes e situação (JSON)
 *   PERIODO         avisos entregues desde o último resumo: início, quantos e as sequências (JSON)
 *   ALERTAS         hora do último alerta de cada tipo (JSON), para no máximo um por tipo a cada 24 horas
 *   ALERTAS_FALHOS  alertas que o Gmail recusou (JSON), tentados de novo no envio seguinte
 *   RESUMO_DIA      data do último resumo diário criado
 *   IDS_0 .. IDS_f  IDs já entregues, divididos pelo primeiro caractere (ver Regras.js)
 *
 * Um lote vazio (avisos: []) é aceito e só registra o contato, como sinal de vida do celular.
 */

var NOME_MARCADOR = 'Itaú/Avisos';
var VERSAO_SCRIPT = '0.4.0';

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
    var endereco = Session.getEffectiveUser().getEmail();
    var horaEntrega = new Date(agora).toISOString();
    var criados = [];

    try {
      for (var i = 0; i < corpo.avisos.length; i++) {
        var aviso = corpo.avisos[i];
        var k = chaveCurta(aviso.id);
        if (ids[k]) {
          resultados.push({ id: aviso.id, situacao: 'ja_existia', gmail_id: ids[k][0] });
          continue;
        }
        var email = montarEmailAviso(aviso, horaEntrega, corpo.pendentes_no_celular);
        var gmailId = inserirComMarcador(endereco, email, agora);
        ids[k] = [gmailId, Math.floor(agora / 60000)];
        resultados.push({ id: aviso.id, situacao: 'criado', gmail_id: gmailId });
        criados.push(aviso);
        // O ID vai para as Propriedades logo depois do e-mail, não só no fim do laço: se o script morrer
        // aqui, o reenvio acha o ID e não cria o e-mail de novo.
        gravarIds(props, ids, agora);
      }
    } catch (err) {
      // Qualquer exceção no laço (Gmail ou não): guarda o que já foi criado e devolve os resultados, para
      // o app marcar esses como entregues e reenviar só o resto.
      try { gravarIds(props, ids, agora); } catch (e1) { /* o ID de cada e-mail já foi gravado ao criá-lo */ }
      try { anotarPeriodo(props, criados, agora); } catch (e2) { /* o resumo do dia pode ficar sem estes avisos */ }
      try { anotarUltimoAviso(props, criados, agora); } catch (e3) { /* só atrasa o alerta sem_avisos */ }
      return responder({ ok: false, erro: 'falha_gmail', resultados: resultados });
    }
    gravarIds(props, ids, agora);
    anotarPeriodo(props, criados, agora);
    anotarUltimoAviso(props, criados, agora);
    cuidarDosAlertas(props, endereco, corpo, criados, agora);
    return responder({ ok: true, versao_script: VERSAO_SCRIPT, resultados: resultados });
  } finally {
    trava.releaseLock();
  }
}

function lerJson(props, nome) {
  var v = props.getProperty(nome);
  if (!v) return null;
  try { return JSON.parse(v); } catch (err) { return null; }
}

/** Soma ao período do resumo os avisos criados agora (os já existentes não contam de novo). */
function anotarPeriodo(props, criados, agora) {
  if (criados.length === 0) return;
  var seqs = criados.map(function (a) { return a.sequencia; });
  props.setProperty('PERIODO', JSON.stringify(somarEntregues(lerJson(props, 'PERIODO'), seqs, agora)));
}

/** Hora do último aviso que virou e-mail. Sem nenhum registro ainda, começa a contar no primeiro contato. */
function anotarUltimoAviso(props, criados, agora) {
  if (criados.length > 0 || !props.getProperty('ULTIMO_AVISO')) props.setProperty('ULTIMO_AVISO', String(agora));
}

/**
 * Guarda a situação deste envio e cria os e-mails de alerta, na caixa de entrada. Um alerta que o Gmail
 * recusar fica guardado e é tentado de novo no envio seguinte; a entrega dos avisos não depende dele.
 */
function cuidarDosAlertas(props, endereco, corpo, criados, agora) {
  var anterior = lerJson(props, 'SITUACAO');
  var atual = registrarSituacao(corpo, agora);
  var ultimos = lerJson(props, 'ALERTAS') || {};
  var novos = decidirAlertas(anterior, atual, chegaramAtrasados(criados, agora), ultimos, agora, Number(props.getProperty('ULTIMO_AVISO')) || 0);
  var alertas = juntarAlertas(novos, lerJson(props, 'ALERTAS_FALHOS'), ultimos, agora);
  var falhos = [];
  alertas.forEach(function (a) {
    try {
      inserirComMarcador(endereco, montarEmailAlerta(a, atual, agora), agora, ['INBOX']);
      ultimos[a.tipo] = agora;
    } catch (err) {
      falhos.push(a);
    }
  });
  props.setProperty('ALERTAS', JSON.stringify(ultimos));
  props.setProperty('ALERTAS_FALHOS', JSON.stringify(falhos));
  props.setProperty('SITUACAO', JSON.stringify(atual));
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

/** Insere com o marcador. Se o marcador guardado não existir mais (foi apagado), busca de novo e tenta outra vez. */
function inserirComMarcador(endereco, email, agora, extras) {
  var outros = extras || [];
  try {
    return inserirNoGmail(endereco, email, agora, outros.concat([idDoMarcador()]));
  } catch (err) {
    if (!/label/i.test(String(err && err.message || err))) throw err;
    CacheService.getScriptCache().remove('MARCADOR');
    return inserirNoGmail(endereco, email, agora, outros.concat([idDoMarcador()]));
  }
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

/** Grava os 16 baldes, sem os IDs antigos e cada um dentro do limite de 9 KB das Propriedades. */
function gravarIds(props, ids, agora) {
  var baldes = {};
  '0123456789abcdef'.split('').forEach(function (c) { baldes[c] = {}; });
  var recentes = limparIdsAntigos(ids, agora);
  Object.keys(recentes).forEach(function (k) { baldes[k.charAt(0)][k] = recentes[k]; });
  var saida = {};
  Object.keys(baldes).forEach(function (c) { saida['IDS_' + c] = JSON.stringify(caberNoBalde(baldes[c])); });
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
  inserirComMarcador(Session.getEffectiveUser().getEmail(), email, agora, ['INBOX']);
  props.setProperty('ALERTA_SILENCIO', String(agora));
}

/** Gatilho diário das 23h: cria o [ITAU-RESUMO] do dia, só no marcador, uma vez por dia. */
function enviarResumo() {
  var trava = LockService.getScriptLock();
  trava.waitLock(30000);
  try {
    var props = PropertiesService.getScriptProperties();
    var agora = Date.now();
    if (props.getProperty('RESUMO_DIA') === diaBrasil(agora)) return;
    var registro = lerJson(props, 'SITUACAO');
    var email = montarEmailResumo(lerJson(props, 'PERIODO'), registro, agora, VERSAO_SCRIPT, lerJson(props, 'CONTADORES_RESUMO'));
    inserirComMarcador(Session.getEffectiveUser().getEmail(), email, agora);
    props.setProperty('RESUMO_DIA', diaBrasil(agora));
    var contadores = contadoresDe(registro && registro.situacao);
    if (contadores) props.setProperty('CONTADORES_RESUMO', JSON.stringify(contadores));
    props.setProperty('PERIODO', JSON.stringify(somarEntregues(null, [], agora)));
  } finally {
    trava.releaseLock();
  }
}

/**
 * Rode uma vez no editor: cria a chave e a grava nas Propriedades do script. O registro de execuções mostra só os
 * 4 últimos caracteres, para conferir; a chave inteira nunca vai para o registro (ele fica guardado no Google).
 * Para copiar a chave: Configurações do projeto → Propriedades do script → CHAVE.
 */
function gerarChave() {
  var bytes = [];
  for (var i = 0; i < 4; i++) bytes.push(Utilities.getUuid().replace(/-/g, ''));
  var chave = bytes.join('');
  PropertiesService.getScriptProperties().setProperty('CHAVE', chave);
  var final4 = chave.slice(-4);
  Logger.log('Gravada nas Propriedades do script. Últimos 4 caracteres: ' + final4);
}

/** Rode uma vez no editor (de novo a cada versão): instala o gatilho de silêncio e o do resumo das 23h. */
function instalarGatilhos() {
  ScriptApp.getProjectTriggers().forEach(function (t) {
    var f = t.getHandlerFunction();
    if (f === 'verificarSilencio' || f === 'enviarResumo') ScriptApp.deleteTrigger(t);
  });
  ScriptApp.newTrigger('verificarSilencio').timeBased().everyHours(1).create();
  ScriptApp.newTrigger('enviarResumo').timeBased().atHour(23).everyDays(1).inTimezone('America/Sao_Paulo').create();
}
