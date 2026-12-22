/**
 * Parte do script que conversa com o Google (Gmail, Propriedades, Trava).
 * As regras ficam em Regras.js, testadas no computador.
 *
 * Propriedades do script:
 *   CHAVE           chave secreta do app (gerada por gerarChave)
 *   ULTIMO_CONTATO  ms do último envio recebido do celular
 *   ULTIMO_AVISO    ms do último aviso que virou e-mail (no primeiro contato, a hora dele, para contar as 72 horas do alerta sem_avisos)
 *   AVISO_JA_CHEGOU '1' depois do primeiro aviso que virou e-mail; sem ele o alerta sem_avisos sai em 24 horas (D10) e não em 72
 *   CONTADORES_RESUMO contadores do celular vistos no último resumo diário (JSON), para o resumo mostrar só o que mudou no dia
 *   ALERTA_SILENCIO ms do último alerta de silêncio criado
 *   SITUACAO        último envio do celular: hora, versão do app, pendentes e situação (JSON)
 *   PERIODO         avisos entregues desde o último resumo: início, quantos e as sequências (JSON)
 *   ALERTAS         hora do último alerta de cada tipo (JSON), para no máximo um por tipo a cada 24 horas
 *   ALERTAS_FALHOS  alertas que o Gmail recusou (JSON), tentados de novo no envio seguinte
 *   RESUMO_DIA      data do último resumo diário criado
 *   IDS_0 .. IDS_f  IDs já entregues, divididos pelo primeiro caractere (ver Regras.js)
 *   PLANILHA_ID     planilha criada por criarPlanilha (sem ela, nada vai para a planilha)
 *   PLANILHA_TESTE  '1' quando a planilha ligada é a de teste
 *   PLANILHA_OK     ms da última passada que conseguiu ler e gravar a planilha
 *   FILA_PLANILHA_0 .. FILA_PLANILHA_29  avisos esperando para entrar na planilha (ver Planilha.js)
 *   FILA_FORA       avisos que não couberam na fila cheia (ficaram só no e-mail)
 *   ESTADO_PLANILHA conferências, limite e o que a passada anterior viu (JSON, ver Planilha.js)
 *   ESCOLHAS_0 .. ESCOLHAS_3  categorias escolhidas no app, esperando a passada (só ID do aviso e categoria)
 *   CATEGORIAS_APP  nomes das categorias de saída que o app usa (JSON); a passada acrescenta a Ajustes as que faltam
 *   RESUMO_APP      totais em centavos para a tela Gastos do app (JSON, até 6 KB; gravado pela passada, lido pela consulta)
 *
 * Um lote vazio (avisos: []) é aceito e só registra o contato, como sinal de vida do celular.
 *
 * A planilha é uma cópia: o e-mail continua sendo o registro oficial (D8). O doPost só põe o aviso na fila,
 * na mesma gravação do ID; o gatilho "processar" (a cada 5 minutos) grava na planilha.
 */

var NOME_MARCADOR = 'Itaú/Avisos';
var VERSAO_SCRIPT = '0.11.0';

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
  // A consulta da tela Gastos só confere a chave e devolve o que a passada guardou: não toma a trava e não conta como contato
  // do celular (ULTIMO_CONTATO é o sinal do app lendo notificações, e quem só abriu a tela não pode calar o alerta de silêncio).
  if (ehConsulta(corpo)) return responderConsulta(props, corpo);
  if (ehEscolhas(corpo)) return receberEscolhas(props, corpo);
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
    var fila = props.getProperty('PLANILHA_ID') ? lerFila(props.getProperties()) : null;
    var foraDaFila = 0;
    // Baldes da fila mudados neste envio: no catch eles vão junto com os IDs, para nenhum aviso que virou
    // e-mail (e que o app vai marcar como entregue) ficar fora da planilha.
    var baldesMudados = {};
    var extraDaFila = function () {
      var extra = {};
      Object.keys(baldesMudados).forEach(function (b) { extra['FILA_PLANILHA_' + b] = JSON.stringify(fila[b]); });
      return extra;
    };

    try {
      for (var i = 0; i < corpo.avisos.length; i++) {
        var aviso = corpo.avisos[i];
        var k = chaveCurta(aviso.id);
        if (ids[k]) {
          resultados.push({ id: aviso.id, situacao: 'ja_existia', gmail_id: ids[k][0] });
          continue;
        }
        var email = montarEmailAviso(aviso, horaEntrega, corpo.pendentes_no_celular);
        // A entrada da fila é montada antes do e-mail: se ela falhar, nenhum e-mail fica sem entrada.
        var entrada = fila ? entradaDaFila(aviso) : null;
        var gmailId = inserirComMarcador(endereco, email, agora);
        ids[k] = [gmailId, Math.floor(agora / 60000)];
        resultados.push({ id: aviso.id, situacao: 'criado', gmail_id: gmailId });
        criados.push(aviso);
        if (fila) {
          var balde = colocarNaFila(fila, entrada);
          if (balde >= 0) baldesMudados[balde] = true;
          else foraDaFila++;
        }
        // O ID vai para as Propriedades logo depois do e-mail, não só no fim do laço: se o script morrer
        // aqui, o reenvio acha o ID e não cria o e-mail de novo. A entrada da fila da planilha vai na mesma gravação.
        gravarIds(props, ids, agora, extraDaFila());
      }
    } catch (err) {
      // Qualquer exceção no laço (Gmail ou não): guarda o que já foi criado, com a fila da planilha, e devolve os
      // resultados, para o app marcar esses como entregues e reenviar só o resto.
      try { gravarIds(props, ids, agora, fila ? extraDaFila() : {}); } catch (e1) { /* o ID de cada e-mail já foi gravado ao criá-lo */ }
      try { somarForaDaFila(props, foraDaFila); } catch (e4) { /* só o número do alerta fila_cheia fica menor */ }
      try { anotarPeriodo(props, criados, agora); } catch (e2) { /* o resumo do dia pode ficar sem estes avisos */ }
      try { anotarUltimoAviso(props, criados, agora); } catch (e3) { /* só atrasa o alerta sem_avisos */ }
      return responder({ ok: false, erro: 'falha_gmail', resultados: resultados });
    }
    gravarIds(props, ids, agora);
    somarForaDaFila(props, foraDaFila);
    anotarPeriodo(props, criados, agora);
    anotarUltimoAviso(props, criados, agora);
    cuidarDosAlertas(props, endereco, corpo, criados, agora);
    return responder({ ok: true, versao_script: VERSAO_SCRIPT, resultados: resultados });
  } finally {
    trava.releaseLock();
  }
}

/** Resposta à consulta "gastos". Nunca vai para o log. */
function responderConsulta(props, corpo) {
  var validacao = validarConsulta(corpo, props.getProperty('CHAVE'));
  if (!validacao.ok) return responder(validacao);
  if (!props.getProperty('PLANILHA_ID')) return responder({ ok: false, erro: 'sem_planilha' });
  var gastos = lerJson(props, 'RESUMO_APP');
  if (!gastos || typeof gastos !== 'object') return responder({ ok: false, erro: 'sem_dados' });
  return responder({ ok: true, formato_consulta: 1, gastos: gastos });
}

/**
 * Escolhas de categoria feitas no app (docs/contrato.md, decisão D15). Só guarda: quem aplica é a passada, em até 5 minutos.
 * Como a consulta, não conta como contato do celular. A resposta devolve só os IDs guardados, nunca o que há na planilha.
 */
function receberEscolhas(props, corpo) {
  var validacao = validarEscolhas(corpo, props.getProperty('CHAVE'));
  if (!validacao.ok) return responder(validacao);
  if (!categoriasConhecidas(corpo.escolhas, corpo.categorias)) return responder({ ok: false, erro: 'formato_invalido' });
  if (!props.getProperty('PLANILHA_ID')) return responder({ ok: false, erro: 'sem_planilha' });
  // A mesma trava da passada: ela tira da fila o que aplicou, e as duas gravações não podem se cruzar.
  var trava = LockService.getScriptLock();
  if (!trava.tryLock(30000)) return responder({ ok: false, erro: 'ocupado' });
  try {
    var agora = Date.now();
    var baldes = lerBaldes(props.getProperties(), 'ESCOLHAS_', ESCOLHAS_BALDES);
    var mudaram = juntarEscolhas(baldes, corpo.escolhas.map(function (e) { return entradaDeEscolha(e, agora); }));
    if (!mudaram) return responder({ ok: false, erro: 'fila_cheia' });
    var saida = { CATEGORIAS_APP: JSON.stringify(corpo.categorias) };
    mudaram.forEach(function (k) { saida['ESCOLHAS_' + k] = JSON.stringify(baldes[k]); });
    props.setProperties(saida, false);
    return responder({ ok: true, formato_escolhas: 1, recebidas: corpo.escolhas.map(function (e) { return e.id; }) });
  } finally {
    trava.releaseLock();
  }
}

/** Soma os avisos que não couberam na fila cheia (ficaram só no e-mail), para o alerta fila_cheia. */
function somarForaDaFila(props, n) {
  if (n) props.setProperty('FILA_FORA', String((Number(props.getProperty('FILA_FORA')) || 0) + n));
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
  if (criados.length > 0) props.setProperty('AVISO_JA_CHEGOU', '1');
}

/**
 * Guarda a situação deste envio e cria os e-mails de alerta, na caixa de entrada. Um alerta que o Gmail
 * recusar fica guardado e é tentado de novo no envio seguinte; a entrega dos avisos não depende dele.
 */
function cuidarDosAlertas(props, endereco, corpo, criados, agora) {
  var atual = registrarSituacao(corpo, agora);
  var estado = {
    anterior: lerJson(props, 'SITUACAO'),
    ultimos: lerJson(props, 'ALERTAS') || {},
    pendentes: lerJson(props, 'ALERTAS_FALHOS'),
    ultimoAvisoMs: Number(props.getProperty('ULTIMO_AVISO')) || 0,
    marcaAviso: props.getProperty('AVISO_JA_CHEGOU'),
    ids: lerIds(props)
  };
  var plano = planejarAlertas(estado, atual, chegaramAtrasados(criados, agora), agora);
  // R-2: o rastro antigo (IDs já entregues) vira a marca.
  if (plano.jaHouveAviso && estado.marcaAviso !== '1') props.setProperty('AVISO_JA_CHEGOU', '1');
  var resultados = plano.alertas.map(function (a) {
    try {
      inserirComMarcador(endereco, montarEmailAlerta(a, atual, agora), agora, ['INBOX']);
      return { alerta: a, enviado: true };
    } catch (err) {
      return { alerta: a, enviado: false };
    }
  });
  var fechado = fecharAlertas(estado, resultados, agora);
  props.setProperty('ALERTAS', JSON.stringify(fechado.ultimos));
  props.setProperty('ALERTAS_FALHOS', JSON.stringify(fechado.falhos));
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

/** Grava os 16 baldes, sem os IDs antigos e cada um dentro do limite de 9 KB das Propriedades. extra: outras Propriedades na mesma gravação. */
function gravarIds(props, ids, agora, extra) {
  var baldes = {};
  '0123456789abcdef'.split('').forEach(function (c) { baldes[c] = {}; });
  var recentes = limparIdsAntigos(ids, agora);
  Object.keys(recentes).forEach(function (k) { baldes[k.charAt(0)][k] = recentes[k]; });
  var saida = {};
  Object.keys(baldes).forEach(function (c) { saida['IDS_' + c] = JSON.stringify(caberNoBalde(baldes[c])); });
  Object.keys(extra || {}).forEach(function (k) { saida[k] = extra[k]; });
  props.setProperties(saida, false);
}

/**
 * Gatilho de hora em hora: cria um alerta se o celular sumir por mais de 36 horas. Entre 23h e meia-noite também cria
 * o resumo do dia, se o gatilho das 23h não conseguiu (trava ocupada); enviarResumo não repete o do mesmo dia.
 */
function verificarSilencio() {
  if (horaBrasilIso(Date.now()).substr(11, 2) === '23') {
    try { enviarResumo(); } catch (err) { /* o gatilho das 23h e a hora seguinte tentam de novo */ }
  }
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

/**
 * Gatilho diário das 23h: cria o [ITAU-RESUMO] do dia, só no marcador, uma vez por dia. Com a trava ocupada (um envio
 * grande do celular ou a passada da planilha), não lança erro: verificarSilencio tenta de novo antes da meia-noite.
 */
function enviarResumo() {
  var trava = LockService.getScriptLock();
  if (!trava.tryLock(30000)) return;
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

/**
 * Rode uma vez no editor (de novo a cada versão): instala o gatilho de silêncio, o do resumo das 23h, o da
 * planilha (a cada 5 minutos) e o do e-mail semanal (domingo às 10h). Os dois últimos não fazem nada sem planilha.
 */
function instalarGatilhos() {
  var nossos = ['verificarSilencio', 'enviarResumo', 'processar', 'lembrarSemana'];
  ScriptApp.getProjectTriggers().forEach(function (t) {
    if (nossos.indexOf(t.getHandlerFunction()) >= 0) ScriptApp.deleteTrigger(t);
  });
  ScriptApp.newTrigger('verificarSilencio').timeBased().everyHours(1).create();
  ScriptApp.newTrigger('enviarResumo').timeBased().atHour(23).everyDays(1).inTimezone('America/Sao_Paulo').create();
  ScriptApp.newTrigger('processar').timeBased().everyMinutes(5).create();
  ScriptApp.newTrigger('lembrarSemana').timeBased().onWeekDay(ScriptApp.WeekDay.SUNDAY).atHour(10)
    .inTimezone('America/Sao_Paulo').create();
}

/* ---------- Planilha (script 0.5.0) ---------- */

function lerFila(todas) { return lerBaldes(todas, 'FILA_PLANILHA_', FILA_BALDES); }

function lerBaldes(todas, prefixo, quantos) {
  var baldes = [];
  for (var k = 0; k < quantos; k++) {
    var v = todas[prefixo + k];
    var b = [];
    if (v) { try { b = JSON.parse(v); } catch (err) { b = []; } }
    baldes.push(b);
  }
  return baldes;
}

function aspas(aba) { return "'" + aba + "'"; }

/** Lê as abas, roda a passada e grava o resultado. Devolve o resultado de passadaPura. */
function rodarPassada(id, estado, entradas, agora, doApp) {
  // Resumo, Lançar e Recentes só existem em planilha criada na 0.7.0 ou atualizada com atualizarPlanilha, e só valem se o
  // cabeçalho for o do script: uma aba sua com o mesmo nome nunca é lida nem escrita.
  var existentes = abasDa(id);
  var faixasLidas = [aspas(ABA.MOV) + '!A1:AZ', aspas(ABA.CONF) + '!A1:L80', aspas(ABA.IMP) + '!A1:A', aspas(ABA.AJ) + '!A1:T200'];
  var extras = [];
  [[ABA.RESUMO, '!A1:B1'], [ABA.RECENTES, '!A1:E1'], [ABA.LANCAR, '!A1:C12']].forEach(function (q) {
    if (existentes[q[0]]) { extras.push(q[0]); faixasLidas.push(aspas(q[0]) + q[1]); }
  });
  var lidos = lerAbas(id, faixasLidas);
  var cabecalhos = {};
  extras.forEach(function (n, i) { cabecalhos[n] = lidos[4 + i]; });
  var tem = {};
  tem.lancar = extras.indexOf(ABA.LANCAR) >= 0 && abaEhDoScript(ABA.LANCAR, cabecalhos[ABA.LANCAR]);
  tem.resumo = extras.indexOf(ABA.RESUMO) >= 0 && abaEhDoScript(ABA.RESUMO, cabecalhos[ABA.RESUMO]);
  tem.recentes = extras.indexOf(ABA.RECENTES) >= 0 && abaEhDoScript(ABA.RECENTES, cabecalhos[ABA.RECENTES]);
  var faixaLancar = aspas(ABA.LANCAR) + '!A1:C12';
  var dados = { mov: lidos[0], conf: lidos[1], imp: lidos[2], aj: lidos[3], abas: tem, lancar: tem.lancar ? cabecalhos[ABA.LANCAR] : [] };
  var r = passadaPura(dados, estado, entradas, agora, doApp);
  if (!r.ok) return r;
  // A passada grava por número de linha. Se o Isaac mexeu em Movimentos, na Conferência ou no formulário Lançar desde a
  // leitura (uma linha manual, uma categoria), gravar agora apagaria o que ele digitou: pula a vez e a próxima passada
  // lê tudo de novo.
  var conferir = lerAbas(id, [aspas(ABA.MOV) + '!A1:AZ', aspas(ABA.CONF) + '!A1:L80'].concat(tem.lancar ? [faixaLancar] : []));
  if (JSON.stringify(conferir[0]) !== JSON.stringify(dados.mov) || JSON.stringify(conferir[1]) !== JSON.stringify(dados.conf) ||
    (tem.lancar && JSON.stringify(conferir[2]) !== JSON.stringify(dados.lancar))) {
    return { ok: false, erro: 'mudou' };
  }
  if (r.ultimaLinha > 1) garantirLinhas(id, r.ultimaLinha, r.colunas);
  if (r.gravar.length) Sheets.Spreadsheets.Values.batchUpdate({ valueInputOption: 'RAW', data: r.gravar }, id);
  if (r.limpar.length) Sheets.Spreadsheets.Values.batchClear({ ranges: r.limpar }, id);
  if (r.opcoes) Sheets.Spreadsheets.batchUpdate({ requests: pedidosDeListas(abasDa(id), r.opcoes, r.listaFaixa, r.colunas) }, id);
  return r;
}

/** Valores das faixas, na ordem pedida ([] para faixa vazia). */
function lerAbas(id, faixas) {
  return Sheets.Spreadsheets.Values.batchGet(id, {
    ranges: faixas, valueRenderOption: 'UNFORMATTED_VALUE', dateTimeRenderOption: 'SERIAL_NUMBER'
  }).valueRanges.map(function (v) { return v.values || []; });
}

/** sheetId e número de linhas de cada aba. */
function abasDa(id) {
  var mapa = {};
  (Sheets.Spreadsheets.get(id, { fields: 'sheets.properties(sheetId,title,index,gridProperties.rowCount)' }).sheets || [])
    .forEach(function (s) { mapa[s.properties.title] = { id: s.properties.sheetId, linhas: s.properties.gridProperties.rowCount, indice: s.properties.index }; });
  return mapa;
}

var FORMATO_DATA = { type: 'DATE_TIME', pattern: 'dd/mm/yyyy hh:mm' };
var FORMATO_REAIS = { type: 'CURRENCY', pattern: '"R$" #,##0.00;-"R$" #,##0.00' };

function formatar(sheetId, l1, l2, coluna, formato) {
  return {
    repeatCell: {
      range: { sheetId: sheetId, startRowIndex: l1, endRowIndex: l2, startColumnIndex: coluna, endColumnIndex: coluna + 1 },
      cell: { userEnteredFormat: { numberFormat: formato } }, fields: 'userEnteredFormat.numberFormat'
    }
  };
}

/** Movimentos sempre com 200 linhas livres; as linhas novas ganham os formatos de data e valor. */
function garantirLinhas(id, ultimaLinha, colunas) {
  var aba = abasDa(id)[ABA.MOV];
  if (!aba || aba.linhas >= ultimaLinha + 200) return;
  var mais = Math.max(2000, ultimaLinha + 200 - aba.linhas);
  Sheets.Spreadsheets.batchUpdate({ requests: [
    { appendDimension: { sheetId: aba.id, dimension: 'ROWS', length: mais } },
    formatar(aba.id, aba.linhas, aba.linhas + mais, colunas.data, FORMATO_DATA),
    formatar(aba.id, aba.linhas, aba.linhas + mais, colunas.valor, FORMATO_REAIS)
  ] }, id);
}

function lista(sheetId, l1, l2, coluna, valores, estrita) {
  return {
    setDataValidation: {
      range: { sheetId: sheetId, startRowIndex: l1, endRowIndex: l2, startColumnIndex: coluna, endColumnIndex: coluna + 1 },
      rule: {
        condition: { type: 'ONE_OF_LIST', values: valores.map(function (v) { return { userEnteredValue: v }; }) },
        strict: estrita, showCustomUi: true
      }
    }
  };
}

/** Listas de categoria na Conferência (estritas) e em Movimentos (só avisam). */
function pedidosDeListas(abas, opcoes, listaFaixa, colunas) {
  var conf = abas[ABA.CONF], mov = abas[ABA.MOV];
  var l1 = listaFaixa.linha - 1, l2 = l1 + LISTA_MAX;
  var pedidos = [
    lista(conf.id, l1, l2, listaFaixa.colCategoria, opcoes.categorias, true),
    lista(mov.id, 1, mov.linhas, colunas.categoria, opcoes.categorias, false)
  ];
  var lan = abas[ABA.LANCAR], ll = listaFaixa.lancar;
  if (lan && ll && opcoes.lancar) {
    pedidos.push(lista(lan.id, ll.cat - 1, ll.cat, 1, opcoes.lancar, true));
    pedidos.push(lista(lan.id, ll.meio - 1, ll.meio, 1, opcoes.meios, true));
  }
  if (listaFaixa.colReembolso !== undefined) pedidos.push(lista(conf.id, l1, l2, listaFaixa.colReembolso, opcoes.reembolso, true));
  if (colunas.reembolso !== undefined) pedidos.push(lista(mov.id, 1, mov.linhas, colunas.reembolso, opcoes.reembolso, false));
  return pedidos;
}

/**
 * Gatilho de 5 minutos: põe na planilha os avisos da fila, lê a lista A classificar, a conferência e o extrato
 * colado. Com a trava ocupada (um envio do celular chegando), pula a vez.
 */
function processar() {
  var props = PropertiesService.getScriptProperties();
  var id = props.getProperty('PLANILHA_ID');
  if (!id) return;
  var trava = LockService.getScriptLock();
  if (!trava.tryLock(5000)) return;
  try {
    var agora = Date.now();
    var todas = props.getProperties();
    var fila = lerFila(todas);
    var entradas = [].concat.apply([], fila);
    var escolhas = lerBaldes(todas, 'ESCOLHAS_', ESCOLHAS_BALDES);
    var doApp = { escolhas: [].concat.apply([], escolhas), categorias: lerJson(props, 'CATEGORIAS_APP') };
    var estado = lerJson(props, 'ESTADO_PLANILHA') || estadoNovo();
    var alertas = [];
    var r;
    try {
      r = rodarPassada(id, estado, entradas, agora, doApp);
    } catch (err) {
      r = { ok: false, erro: 'planilha', detalhe: String(err && err.message || err).substr(0, 150) };
    }
    // O Isaac estava mexendo na planilha: nada foi gravado, e a próxima passada (em 5 minutos) tenta de novo.
    if (r.erro === 'mudou') return;
    if (r.ok) {
      var saida = { ESTADO_PLANILHA: guardarEstado(r.estado), PLANILHA_OK: String(agora) };
      if (r.resumoApp) saida.RESUMO_APP = r.resumoApp;
      tirarDaFila(fila, r.processados).forEach(function (k) { saida['FILA_PLANILHA_' + k] = JSON.stringify(fila[k]); });
      tirarDaFila(escolhas, r.escolhasFeitas).forEach(function (k) { saida['ESCOLHAS_' + k] = JSON.stringify(escolhas[k]); });
      props.setProperties(saida, false);
      alertas = r.alertas;
    } else if (r.erro === 'coluna') {
      alertas.push({ tipo: 'planilha_coluna', faltando: r.faltando.join(', ') });
    }
    var ultimoOk = Number(props.getProperty('PLANILHA_OK')) || 0;
    // Com avisos esperando, alerta depois de 1 hora; sem avisos, depois de 1 dia (a Conferência também parou).
    if (!r.ok && r.erro !== 'coluna' && agora - ultimoOk > (entradas.length ? UMA_HORA : 24 * UMA_HORA)) {
      alertas.push({ tipo: 'planilha_parada', ultima_gravacao: ultimoOk ? horaBrasilIso(ultimoOk) : 'nenhuma', na_fila: entradas.length,
        erro: r.detalhe || '' });
    }
    var fora = Number(props.getProperty('FILA_FORA')) || 0;
    var ocupado = ocupacaoDaFila(fila);
    if (ocupado >= 50 || fora) alertas.push({ tipo: 'fila_cheia', ocupado: ocupado + '%', fora_da_planilha: fora });
    enviarAlertasDaPlanilha(props, alertas, agora);
  } finally {
    trava.releaseLock();
  }
}

/** O estado cabe numa Propriedade (9 KB, em bytes: acento conta 2): se crescer, as conferências mais antigas saem (a primeira fica). */
function guardarEstado(estado) {
  var t = JSON.stringify(estado);
  while (bytesDe(estado) > 8500 && estado.conferencias.length > 2) {
    estado.conferencias.splice(1, 1);
    t = JSON.stringify(estado);
  }
  return t;
}

/**
 * Alertas da planilha que só aparecem uma vez (a entrada no limite): se o Gmail recusar, vão para ALERTAS_FALHOS e são
 * tentados de novo na passada seguinte (e no próximo envio do celular). Os outros são vistos de novo a cada passada.
 */
var ALERTAS_DE_EVENTO = ['limite'];

function enviarAlertasDaPlanilha(props, alertas, agora) {
  var pendentes = (lerJson(props, 'ALERTAS_FALHOS') || []).filter(function (p) { return p && ALERTAS_DE_EVENTO.indexOf(p.tipo) >= 0; });
  if (!alertas.length && !pendentes.length) return;
  var ultimos = lerJson(props, 'ALERTAS') || {};
  var registro = lerJson(props, 'SITUACAO');
  var endereco = Session.getEffectiveUser().getEmail();
  var falhos = (lerJson(props, 'ALERTAS_FALHOS') || []).filter(function (p) { return p && ALERTAS_DE_EVENTO.indexOf(p.tipo) < 0; });
  juntarAlertas(alertas, pendentes, ultimos, agora).forEach(function (a) {
    if (typeof ultimos[a.tipo] === 'number' && agora - ultimos[a.tipo] < HORAS_ATRASO * UMA_HORA) return;
    try {
      inserirComMarcador(endereco, montarEmailAlerta(a, registro, agora), agora, ['INBOX']);
      ultimos[a.tipo] = agora;
      if (a.tipo === 'fila_cheia') props.setProperty('FILA_FORA', '0');
    } catch (err) {
      // Os de evento ficam guardados; os outros são vistos de novo na passada seguinte.
      if (ALERTAS_DE_EVENTO.indexOf(a.tipo) >= 0) falhos.push(a);
    }
  });
  props.setProperty('ALERTAS', JSON.stringify(ultimos));
  props.setProperty('ALERTAS_FALHOS', JSON.stringify(falhos));
}

function linkDaPlanilha(id) { return 'https://docs.google.com/spreadsheets/d/' + id + '/edit'; }

/** Gatilho de domingo às 10h: e-mail [ITAU-SEMANA] na caixa de entrada, com o link da planilha. */
function lembrarSemana() {
  var props = PropertiesService.getScriptProperties();
  var id = props.getProperty('PLANILHA_ID');
  if (!id) return;
  var agora = Date.now();
  var email = montarEmailSemana(lerJson(props, 'ESTADO_PLANILHA'), linkDaPlanilha(id), agora);
  inserirComMarcador(Session.getEffectiveUser().getEmail(), email, agora, ['INBOX']);
}

/** Rode uma vez no editor: cria a planilha "Avisos Itaú" e liga o script a ela. */
function criarPlanilha() {
  var props = PropertiesService.getScriptProperties();
  if (props.getProperty('PLANILHA_ID') && props.getProperty('PLANILHA_TESTE') !== '1') {
    Logger.log('Já existe uma planilha ligada: ' + linkDaPlanilha(props.getProperty('PLANILHA_ID')) +
      '. Para trocar, apague a Propriedade PLANILHA_ID e rode de novo.');
    return;
  }
  montarPlanilha('Avisos Itaú', false);
}

/**
 * Rode no editor para testar: cria "Avisos Itaú (teste)", liga o script a ela e põe na fila dois avisos
 * inventados. Em até 5 minutos eles aparecem na aba Conferência para classificar. Depois do teste, rode
 * criarPlanilha (a de teste pode ser apagada no Drive).
 */
function criarPlanilhaTeste() {
  var id = montarPlanilha('Avisos Itaú (teste)', true);
  var props = PropertiesService.getScriptProperties();
  var fila = lerFila({});
  var hora = new Date(Date.now() - 60000).toISOString();
  [['Feito. Pix enviado', 'Você enviou R$ 12,34 para LOJA TESTE.'], ['Pix recebido', 'Você recebeu R$ 5,00 de PESSOA TESTE.']]
    .forEach(function (a, i) {
      colocarNaFila(fila, entradaDaFila({ id: 'teste' + i + Utilities.getUuid().replace(/-/g, ''), hora_itau: hora, titulo: a[0], texto: a[1] }));
    });
  props.setProperty('FILA_PLANILHA_0', JSON.stringify(fila[0]));
  return id;
}

/** Formatos, larguras e avisos das abas do celular (Resumo, Lançar, Recentes). ids: { aba: { id } }. */
function pedidosDasAbasCelular(ids, nomes) {
  var largura = function (sheetId, col, px) {
    return { updateDimensionProperties: { range: { sheetId: sheetId, dimension: 'COLUMNS', startIndex: col, endIndex: col + 1 },
      properties: { pixelSize: px }, fields: 'pixelSize' } };
  };
  var aviso = function (sheetId, texto) {
    return { addProtectedRange: { protectedRange: { range: { sheetId: sheetId, startRowIndex: 0, endRowIndex: 200, startColumnIndex: 0, endColumnIndex: 5 },
      description: texto, warningOnly: true } } };
  };
  var pedidos = [];
  nomes.forEach(function (n) {
    var sid = ids[n].id;
    if (n === ABA.RESUMO) {
      pedidos.push(formatar(sid, 1, 60, 1, FORMATO_REAIS), largura(sid, 0, 190), largura(sid, 1, 150),
        aviso(sid, 'O Resumo é refeito pelo script a cada 5 minutos.'));
    } else if (n === ABA.LANCAR) {
      pedidos.push(formatar(sid, 1, 2, 1, FORMATO_REAIS), formatar(sid, 5, 6, 1, { type: 'DATE', pattern: 'dd/mm/yyyy' }),
        { setDataValidation: { range: { sheetId: sid, startRowIndex: 6, endRowIndex: 7, startColumnIndex: 1, endColumnIndex: 2 },
          rule: { condition: { type: 'BOOLEAN' } } } },
        largura(sid, 0, 130), largura(sid, 1, 260));
    } else if (n === ABA.RECENTES) {
      pedidos.push(formatar(sid, 1, RECENTES_MAX + 1, 1, FORMATO_REAIS), largura(sid, 0, 85), largura(sid, 1, 90), largura(sid, 2, 220),
        largura(sid, 3, 110), largura(sid, 4, 100), aviso(sid, 'Recentes é só para olhar: o script refaz a lista a cada 5 minutos. Corrija em Movimentos.'));
    }
  });
  return pedidos;
}

/**
 * Rode uma vez no editor, numa planilha criada antes da 0.7.0: acrescenta as abas Resumo, Lançar e Recentes, sem mexer
 * no que já existe. Em até 5 minutos o script as preenche.
 */
function atualizarPlanilha() {
  var props = PropertiesService.getScriptProperties();
  var id = props.getProperty('PLANILHA_ID');
  if (!id) { Logger.log('Nenhuma planilha ligada. Rode criarPlanilha.'); return; }
  var trava = LockService.getScriptLock();
  if (!trava.tryLock(10000)) { Logger.log('O script está ocupado. Tente de novo em um minuto.'); return; }
  try {
    var abas = abasDa(id);
    var faltam = ABAS_CELULAR.filter(function (n) { return !abas[n]; });
    // Uma aba sua com o mesmo nome não é tocada: renomeie-a e rode de novo.
    var estranhas = ABAS_CELULAR.filter(function (n) {
      return abas[n] && !abaEhDoScript(n, lerAbas(id, [aspas(n) + '!A1:E12'])[0]);
    });
    estranhas.forEach(function (n) {
      Logger.log('Já existe uma aba "' + n + '" que não é do script: ela não foi mexida e o script não a usa. ' +
        'Renomeie-a e rode atualizarPlanilha de novo.');
    });
    if (!faltam.length) { if (!estranhas.length) Logger.log('A planilha já tem as abas Resumo, Lançar e Recentes.'); return; }
    // Ordem: Resumo e Recentes na frente, Lançar logo depois da Conferência. As abas já existentes não se mexem.
    var adiante = faltam.filter(function (n) { return n !== ABA.LANCAR; }).length;
    var posicao = {};
    posicao[ABA.RESUMO] = 0;
    posicao[ABA.RECENTES] = faltam.indexOf(ABA.RESUMO) >= 0 ? 1 : 0;
    posicao[ABA.LANCAR] = (abas[ABA.CONF] ? abas[ABA.CONF].indice + 1 : 0) + adiante;
    Sheets.Spreadsheets.batchUpdate({ requests: faltam.map(function (n) {
      return { addSheet: { properties: { title: n, index: posicao[n],
        gridProperties: { rowCount: n === ABA.LANCAR ? 30 : (n === ABA.RESUMO ? 60 : 200), columnCount: 26, frozenRowCount: n === ABA.RECENTES ? 1 : 0 } } } };
    }) }, id);
    var inicial = valoresIniciais();
    Sheets.Spreadsheets.Values.batchUpdate({ valueInputOption: 'RAW', data: faltam.map(function (n) {
      return { range: aspas(n) + '!A1', values: inicial[n] };
    }) }, id);
    Sheets.Spreadsheets.batchUpdate({ requests: pedidosDasAbasCelular(abasDa(id), faltam) }, id);
    // As listas do formulário e o conteúdo das abas novas saem na próxima passada.
    var estado = lerJson(props, 'ESTADO_PLANILHA') || estadoNovo();
    estado.opcoesAssinatura = '';
    estado.resumoAssinatura = '';
    estado.recentesAssinatura = '';
    props.setProperty('ESTADO_PLANILHA', guardarEstado(estado));
    Logger.log('Abas acrescentadas: ' + faltam.join(', ') + '. Em até 5 minutos o script as preenche. ' + linkDaPlanilha(id));
  } finally {
    trava.releaseLock();
  }
}

function montarPlanilha(titulo, teste) {
  var props = PropertiesService.getScriptProperties();
  var abas = valoresIniciais();
  var nomes = [ABA.RESUMO, ABA.RECENTES, ABA.PAINEL, ABA.CONF, ABA.LANCAR, ABA.MOV, ABA.IMP, ABA.AJ];
  var criada = Sheets.Spreadsheets.create({
    properties: { title: titulo, locale: 'pt_BR', timeZone: 'America/Sao_Paulo' },
    sheets: nomes.map(function (n, i) {
      return { properties: { title: n, index: i, gridProperties: {
        rowCount: n === ABA.MOV ? 5000 : (n === ABA.IMP ? 3000 : 200), columnCount: 26,
        frozenRowCount: n === ABA.MOV || n === ABA.AJ || n === ABA.RECENTES ? 1 : 0 } } };
    })
  });
  var id = criada.spreadsheetId;
  Sheets.Spreadsheets.Values.batchUpdate({ valueInputOption: 'RAW', data: nomes.map(function (n) {
    return { range: aspas(n) + '!A1', values: abas[n] };
  }) }, id);
  var ids = {};
  criada.sheets.forEach(function (s) { ids[s.properties.title] = { id: s.properties.sheetId, linhas: s.properties.gridProperties.rowCount }; });
  var cabMov = abas[ABA.MOV][0];
  var colunas = { data: cabMov.indexOf('Data'), valor: cabMov.indexOf('Valor'), categoria: cabMov.indexOf('Categoria'), reembolso: cabMov.indexOf('Reembolso de') };
  var conf = ids[ABA.CONF].id;
  var largura = function (sheetId, col, px) {
    return { updateDimensionProperties: { range: { sheetId: sheetId, dimension: 'COLUMNS', startIndex: col, endIndex: col + 1 },
      properties: { pixelSize: px }, fields: 'pixelSize' } };
  };
  var aviso = function (sheetId, l1, l2, c1, c2, texto) {
    return { addProtectedRange: { protectedRange: { range: { sheetId: sheetId, startRowIndex: l1, endRowIndex: l2, startColumnIndex: c1, endColumnIndex: c2 },
      description: texto, warningOnly: true } } };
  };
  var pedidos = [
    formatar(ids[ABA.MOV].id, 1, 5000, colunas.data, FORMATO_DATA),
    formatar(ids[ABA.MOV].id, 1, 5000, colunas.valor, FORMATO_REAIS),
    formatar(conf, LINHA_CAB_LISTA, LINHA_CAB_LISTA + LISTA_MAX, COLUNAS_LISTA.indexOf('Valor'), FORMATO_REAIS),
    formatar(conf, LINHA_CONCLUIR + 2, 200, 1, FORMATO_REAIS),
    formatar(ids[ABA.PAINEL].id, 1, 200, 1, FORMATO_REAIS),
    { setDataValidation: { range: { sheetId: conf, startRowIndex: LINHA_CONCLUIR - 1, endRowIndex: LINHA_CONCLUIR, startColumnIndex: 1, endColumnIndex: 2 },
      rule: { condition: { type: 'BOOLEAN' } } } },
    largura(conf, 0, 40), largura(conf, 4, 220), largura(ids[ABA.PAINEL].id, 0, 220),
    aviso(ids[ABA.PAINEL].id, 0, 200, 0, 2, 'O Painel é refeito pelo script a cada 5 minutos.'),
    aviso(ids[ABA.MOV].id, 0, 1, 0, cabMov.length, 'O script acha as colunas pelo nome do cabeçalho.'),
    aviso(conf, LINHA_CAB_LISTA - 1, LINHA_CAB_LISTA, 0, COLUNAS_LISTA.length, 'O script acha as colunas pelo nome do cabeçalho.'),
    aviso(ids[ABA.AJ].id, 0, 1, 0, abas[ABA.AJ][0].length, 'O script acha as colunas pelo nome do cabeçalho.')
  ];
  var aj = lerAjustes(abas[ABA.AJ]);
  var opcoes = { categorias: opcoesDeCategoria(aj), reembolso: aj.categoriasSaida.slice(), lancar: opcoesDeLancar(aj), meios: meiosDeLancar(aj) };
  pedidos = pedidos.concat(pedidosDeListas(ids, opcoes, {
    linha: LINHA_CAB_LISTA + 1, colCategoria: COLUNAS_LISTA.indexOf('Categoria'), colReembolso: COLUNAS_LISTA.indexOf('Reembolso de'),
    lancar: lerLancar(abas[ABA.LANCAR]).linhas
  }, colunas));
  pedidos = pedidos.concat(pedidosDasAbasCelular(ids, ABAS_CELULAR));
  Sheets.Spreadsheets.batchUpdate({ requests: pedidos }, id);

  var estado = estadoNovo();
  estado.opcoesAssinatura = hashCurto(JSON.stringify(opcoes));
  var saida = { PLANILHA_ID: id, PLANILHA_TESTE: teste ? '1' : '0', PLANILHA_OK: String(Date.now()), ESTADO_PLANILHA: JSON.stringify(estado), FILA_FORA: '0',
    RESUMO_APP: '' }; // o resumo da planilha anterior (a de teste, por exemplo) não pode responder pela nova
  for (var k = 0; k < FILA_BALDES; k++) saida['FILA_PLANILHA_' + k] = '[]';
  props.setProperties(saida, false);
  Logger.log('Planilha criada: ' + linkDaPlanilha(id) + '. Rode instalarGatilhos se ainda não rodou nesta versão.');
  return id;
}
