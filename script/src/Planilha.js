/**
 * Planilha (script 0.5.0): o que uma passada do gatilho "processar" faz com as abas.
 * passadaPura recebe os valores lidos das abas e devolve o que gravar; não fala com o Google, então é
 * testada no computador. A leitura e a gravação (serviço avançado Sheets) ficam em Codigo.js.
 *
 * Regras de gravação: tudo em modo RAW (texto nunca vira fórmula); datas como número de série;
 * colunas achadas pelo nome no cabeçalho; colunas que o script não conhece são preservadas.
 */
if (typeof module !== 'undefined') {
  Object.assign(globalThis, require('./Regras.js'));
  Object.assign(globalThis, require('./Movimentos.js'));
  Object.assign(globalThis, require('./Extrato.js'));
}

var ABA = {
  PAINEL: 'Painel', MOV: 'Movimentos', CONF: 'Conferência', IMP: 'Importar', AJ: 'Ajustes',
  RESUMO: 'Resumo', LANCAR: 'Lançar', RECENTES: 'Recentes'
};
/** Abas pensadas para o celular (script 0.7.0). Uma planilha antiga ganha as três com `atualizarPlanilha`. */
var ABAS_CELULAR = [ABA.RESUMO, ABA.RECENTES, ABA.LANCAR];
var RECENTES_MAX = 60;
var COLUNAS_RECENTES = ['Data', 'Valor', 'Descrição', 'Categoria', 'Meio'];
var RESUMO_CATEGORIAS = 6;
var MESES_NA_TELA = 6;
var DIAS_NA_TELA = 45;
var BYTES_MAX_RESUMO_APP = 6144;
var RENOVAR_RESUMO_APP_MS = 6 * 3600000;
var MEIO_DINHEIRO = 'Dinheiro';
var LANCAR_ROTULOS = {
  valor: 'Valor', desc: 'O que foi', cat: 'Categoria', meio: 'Meio', data: 'Data (opcional)', botao: 'Lançar'
};

var COLUNAS_MOV = [
  ['ID', 'id'], ['Data', 'dataMs'], ['Mês', 'mes'], ['Tipo', 'tipo'], ['Meio', 'meio'], ['Valor', 'valor'],
  ['Categoria', 'categoria'], ['Reembolso de', 'reembolsoDe'], ['Quem', 'quem'], ['Motivo', 'motivo'],
  ['Descrição', 'descricao'], ['Fonte', 'fonte'], ['Situação', 'situacao'], ['Parcela', 'parcela'],
  ['Ligado a', 'ligadoA'], ['ID extrato', 'idExtrato']
];
var COLUNAS_LISTA = ['ID', 'Data', 'Valor', 'Quem', 'Descrição', 'Categoria', 'Reembolso de', 'Motivo'];
var LISTA_MAX = 30;
var ITEM_CONTA = 'Conta corrente';
var SUFIXO_LIMITE = ' (limite usado)';
var TEXTO_CONCLUIR = 'Concluir conferência';
var DIAS_CONFERENCIA_ATRASADA = 8;
var CONFERENCIAS_GUARDADAS = 40;

var AJ_COLUNAS = {
  saida: 'Categorias de saída', entrada: 'Categorias de entrada', nomes: 'Meus nomes', cofrinhos: 'Cofrinhos',
  cartao: 'Cartão', apelidos: 'Apelidos', fechamento: 'Fechamento', vencimento: 'Vencimento',
  ajuste: 'Ajuste', valorAjuste: 'Valor', sistema: 'Sistema'
};
var AJ_SALARIO = 'Dia do salário';
var AJ_DIAS_SEM_JUROS = 'Dias sem juros por mês';
var AJ_RENDIMENTO = 'Rendimento máximo por semana (%)';
var SISTEMA_LINHAS = ['Ponto de partida', 'Última conferência', 'No limite desde', 'Dias no limite neste mês', 'Atualizado em'];

/* ---------- Conversões ---------- */

/** ms para número de série do Sheets, na hora de Brasília. */
function serialDeMs(ms) { return (ms + OFFSET_BRASIL_MIN * 60000) / DIA_MS + 25569; }

/** Número de série (hora de Brasília) para ms. Aceita também "dd/mm/aaaa" digitado como texto. */
function msDeSerial(v) {
  if (typeof v === 'number' && isFinite(v)) return Math.round(((v - 25569) * DIA_MS - OFFSET_BRASIL_MIN * 60000) / 1000) * 1000;
  var m = /^(\d{1,2})\/(\d{1,2})\/(\d{4})/.exec(String(v || '').trim());
  return m ? meioDiaBrasil(Number(m[3]), Number(m[2]), Number(m[1])) : 0;
}

/** Valor da célula (reais) para centavos. */
function centavosDe(v) {
  if (typeof v === 'number' && isFinite(v)) return Math.round(v * 100);
  var p = primeiroValor('R$ ' + String(v || '').replace(/^\s*-?\s*R\$\s*/, ''));
  if (!p) return 0;
  return /^\s*-/.test(String(v)) ? -p.centavos : p.centavos;
}

function reaisDe(c) { return Math.round(c) / 100; }

function texto(v) { return v === null || v === undefined ? '' : String(v).trim(); }

/** Letra da coluna (1 = A). */
function letraColuna(n) {
  var s = '';
  while (n > 0) { var r = (n - 1) % 26; s = String.fromCharCode(65 + r) + s; n = Math.floor((n - 1) / 26); }
  return s;
}

function faixa(aba, col1, lin1, col2, lin2) {
  return "'" + aba + "'!" + letraColuna(col1) + lin1 + ':' + letraColuna(col2) + lin2;
}

/** Mapa nome do cabeçalho → índice (0 = coluna A). */
function mapaCabecalho(linha) {
  var m = {};
  (linha || []).forEach(function (v, i) { var t = texto(v); if (t && !(t in m)) m[t] = i; });
  return m;
}

function dataHoraCurta(ms) {
  var p = partesBrasil(ms);
  var d = new Date(ms + OFFSET_BRASIL_MIN * 60000);
  return dois(p.d) + '/' + dois(p.m) + ' ' + dois(d.getUTCHours()) + ':' + dois(d.getUTCMinutes());
}

function reaisTexto(c) {
  var s = Math.abs(c), i = String(Math.floor(s / 100)).replace(/\B(?=(\d{3})+(?!\d))/g, '.');
  return (c < 0 ? '-' : '') + 'R$ ' + i + ',' + dois(s % 100);
}

/* ---------- Planilha nova ---------- */

var LINHA_CAB_LISTA = 2;
var LINHA_CONCLUIR = LINHA_CAB_LISTA + LISTA_MAX + 4;

/** Valores iniciais de cada aba (criarPlanilha grava em RAW e depois aplica formatos e listas). */
function valoresIniciais() {
  var conf = [['A classificar: 0'], COLUNAS_LISTA.slice()];
  while (conf.length < LINHA_CONCLUIR - 2) conf.push([]);
  conf.push(['Saldos da semana', 'Digite os saldos do app do Itaú e marque a caixa abaixo.']);
  conf.push([TEXTO_CONCLUIR, false]);
  conf.push(['']);
  conf.push(['Item', 'Saldo']);
  conf.push([ITEM_CONTA, '']);
  var aj = [[AJ_COLUNAS.saida, AJ_COLUNAS.entrada, AJ_COLUNAS.nomes, AJ_COLUNAS.cofrinhos, '', AJ_COLUNAS.cartao,
    AJ_COLUNAS.apelidos, AJ_COLUNAS.fechamento, AJ_COLUNAS.vencimento, '', AJ_COLUNAS.ajuste, AJ_COLUNAS.valorAjuste, '',
    AJ_COLUNAS.sistema, 'Valor (sistema)']];
  var chaves = [[AJ_SALARIO, ''], [AJ_DIAS_SEM_JUROS, ''], [AJ_RENDIMENTO, 0.5]];
  var n = Math.max(CATEGORIAS_SAIDA_PADRAO.length, CATEGORIAS_ENTRADA_PADRAO.length, SISTEMA_LINHAS.length);
  for (var i = 0; i < n; i++) {
    aj.push([CATEGORIAS_SAIDA_PADRAO[i] || '', CATEGORIAS_ENTRADA_PADRAO[i] || '', '', '', '', '', '', '', '', '',
      chaves[i] ? chaves[i][0] : '', chaves[i] ? chaves[i][1] : '', '', SISTEMA_LINHAS[i] || '', '']);
  }
  var abas = {};
  abas[ABA.PAINEL] = [['Avisos Itaú', 'Ainda não atualizado']];
  abas[ABA.MOV] = [COLUNAS_MOV.map(function (c) { return c[0]; })];
  abas[ABA.CONF] = conf;
  abas[ABA.IMP] = [['Cole o extrato OFX a partir da célula A2. O script lê, importa e limpa esta aba.']];
  abas[ABA.AJ] = aj;
  abas[ABA.RESUMO] = [['Resumo', 'Ainda não atualizado']];
  abas[ABA.LANCAR] = [
    ['Lançar um gasto', 'Preencha e marque Lançar, por último.'],
    [LANCAR_ROTULOS.valor, ''], [LANCAR_ROTULOS.desc, ''], [LANCAR_ROTULOS.cat, ''],
    [LANCAR_ROTULOS.meio, MEIO_CONTA], [LANCAR_ROTULOS.data, ''], [LANCAR_ROTULOS.botao, false]
  ];
  abas[ABA.RECENTES] = [COLUNAS_RECENTES.slice()];
  return abas;
}

/* ---------- Leitura das abas ---------- */

/** Linhas de Movimentos para movimentos. Devolve { movs, mapa, faltando, largura }. */
function lerMovimentos(valores) {
  var cab = (valores && valores[0]) || [];
  var mapa = mapaCabecalho(cab);
  var faltando = COLUNAS_MOV.filter(function (c) { return !(c[0] in mapa); }).map(function (c) { return c[0]; });
  var movs = [];
  if (faltando.length) return { movs: movs, mapa: mapa, faltando: faltando, largura: cab.length };
  for (var r = 1; r < valores.length; r++) {
    var row = valores[r] || [];
    var id = texto(row[mapa.ID]);
    if (!id) continue;
    var x = movimento({});
    COLUNAS_MOV.forEach(function (c) {
      var v = row[mapa[c[0]]];
      if (c[1] === 'dataMs') x.dataMs = msDeSerial(v);
      else if (c[1] === 'valor') x.valor = centavosDe(v);
      else x[c[1]] = texto(v);
    });
    x._linha = r + 1;
    x._row = row;
    movs.push(x);
  }
  return { movs: movs, mapa: mapa, faltando: [], largura: cab.length };
}

/** Linha da planilha para um movimento, mantendo o que houver nas colunas que o script não conhece. */
function linhaDeMovimento(x, mapa, largura) {
  var row = [];
  for (var i = 0; i < largura; i++) row.push(x._row && x._row[i] !== undefined ? x._row[i] : '');
  COLUNAS_MOV.forEach(function (c) {
    var v = x[c[1]];
    if (c[1] === 'dataMs') v = x.dataMs ? serialDeMs(x.dataMs) : '';
    else if (c[1] === 'valor') v = reaisDe(x.valor);
    row[mapa[c[0]]] = v === undefined || v === null ? '' : v;
  });
  return row;
}

/** Ajustes: listas, cartões e valores. */
function lerAjustes(valores) {
  var cab = mapaCabecalho(valores && valores[0]);
  function coluna(nome) {
    if (!(nome in cab)) return [];
    var lista = [];
    for (var r = 1; r < valores.length; r++) {
      var t = texto((valores[r] || [])[cab[nome]]);
      if (t && lista.indexOf(t) < 0) lista.push(t);
    }
    return lista;
  }
  function celula(r, nome) { return nome in cab ? (valores[r] || [])[cab[nome]] : ''; }
  var a = {
    categoriasSaida: coluna(AJ_COLUNAS.saida), categoriasEntrada: coluna(AJ_COLUNAS.entrada),
    meusNomes: coluna(AJ_COLUNAS.nomes), cofrinhos: coluna(AJ_COLUNAS.cofrinhos), cartoes: [],
    diaSalario: 0, diasSemJuros: 0, tetoPermilSemana: 5, linhasCartao: 0
  };
  if (!a.categoriasSaida.length) a.categoriasSaida = CATEGORIAS_SAIDA_PADRAO.slice();
  if (!a.categoriasEntrada.length) a.categoriasEntrada = CATEGORIAS_ENTRADA_PADRAO.slice();
  [CAT_REEMBOLSO, CAT_RENDIMENTO, CAT_SALARIO].forEach(function (c) { if (a.categoriasEntrada.indexOf(c) < 0) a.categoriasEntrada.push(c); });
  for (var r = 1; r < (valores || []).length; r++) {
    var nome = texto(celula(r, AJ_COLUNAS.cartao));
    if (nome) {
      a.linhasCartao = r;
      a.cartoes.push({
        nome: nome,
        apelidos: texto(celula(r, AJ_COLUNAS.apelidos)).split(/[,;\s]+/).map(function (s) { return s.toLowerCase(); }).filter(Boolean),
        fechamento: Number(celula(r, AJ_COLUNAS.fechamento)) || 0,
        vencimento: Number(celula(r, AJ_COLUNAS.vencimento)) || 0
      });
    }
    var chave = texto(celula(r, AJ_COLUNAS.ajuste));
    var v = celula(r, AJ_COLUNAS.valorAjuste);
    if (chave === AJ_SALARIO) a.diaSalario = Number(v) || 0;
    if (chave === AJ_DIAS_SEM_JUROS) a.diasSemJuros = Number(v) || 0;
    if (chave === AJ_RENDIMENTO && texto(v) !== '') {
      var pct = typeof v === 'number' ? v : Number(texto(v).replace(',', '.').replace('%', ''));
      // O Sheets pode guardar "0,5%" como 0,005.
      if (isFinite(pct)) a.tetoPermilSemana = Math.round((pct < 0.05 && pct > 0 && typeof v === 'number' ? pct * 100 : pct) * 10);
    }
  }
  // Última linha usada de cada coluna de categorias (a do cabeçalho é a 1), para acrescentar abaixo sem tapar nada.
  function ultimaLinha(nome) {
    var ultima = 1;
    for (var r = 1; r < (valores || []).length; r++) if (texto(celula(r, nome))) ultima = r + 1;
    return ultima;
  }
  a.ultimaLinhaSaida = ultimaLinha(AJ_COLUNAS.saida);
  a.ultimaLinhaEntrada = ultimaLinha(AJ_COLUNAS.entrada);
  a._cab = cab;
  return a;
}

/** Todas as categorias que a lista A classificar oferece. */
function opcoesDeCategoria(aj) {
  return aj.categoriasSaida.concat(aj.categoriasEntrada.filter(function (c) { return aj.categoriasSaida.indexOf(c) < 0; }))
    .concat([CAT_PASSAGEM, CAT_IGNORAR]);
}

/** Categorias do formulário Lançar: saídas e entradas simples (Reembolso e Rendimento pedem outros dados). */
function opcoesDeLancar(aj) {
  return aj.categoriasSaida.concat(aj.categoriasEntrada.filter(function (c) {
    return aj.categoriasSaida.indexOf(c) < 0 && c !== CAT_REEMBOLSO && c !== CAT_RENDIMENTO;
  }));
}

/** Meios do formulário Lançar: a conta, dinheiro e cada cartão de Ajustes. */
function meiosDeLancar(aj) {
  return [MEIO_CONTA, MEIO_DINHEIRO].concat(aj.cartoes.map(function (c) { return PREFIXO_CARTAO + c.nome; }));
}

/** A aba com este nome é a do script (e não uma sua com o mesmo nome)? Confere o cabeçalho que o script escreveu. */
function abaEhDoScript(nome, valores) {
  var v = valores || [];
  if (nome === ABA.RESUMO) return texto((v[0] || [])[0]) === 'Resumo';
  if (nome === ABA.RECENTES) return COLUNAS_RECENTES.every(function (c, i) { return texto((v[0] || [])[i]) === c; });
  if (nome === ABA.LANCAR) return lerLancar(v).ok;
  return true;
}

/** Aba Lançar: acha cada campo pelo rótulo na coluna A; o valor fica na B. */
function lerLancar(valores) {
  var v = valores || [];
  var l = { linhas: {}, campos: {}, marcado: false, ok: true };
  Object.keys(LANCAR_ROTULOS).forEach(function (k) {
    for (var r = 0; r < v.length; r++) {
      if (texto((v[r] || [])[0]) === LANCAR_ROTULOS[k]) { l.linhas[k] = r + 1; l.campos[k] = (v[r] || [])[1]; return; }
    }
    l.ok = false;
  });
  l.marcado = l.ok && l.campos.botao === true;
  return l;
}

/** Valor digitado ("12,50", "12.50", "1.234,56" ou número) em centavos; 0 quando não dá para entender. */
function centavosDigitados(v) {
  if (typeof v === 'number') return isFinite(v) ? Math.round(v * 100) : 0;
  var t = texto(v).replace(/^R\$\s*/i, '').replace(/\s+/g, '');
  if (/^\d+(?:[.,]\d{1,2})?$/.test(t)) return Math.round(parseFloat(t.replace(',', '.')) * 100);
  if (/^\d{1,3}(?:\.\d{3})+(?:,\d{1,2})?$/.test(t)) return Math.round(parseFloat(t.replace(/\./g, '').replace(',', '.')) * 100);
  return 0;
}

/**
 * Um lançamento digitado na aba Lançar. campos: { valor, desc, cat, meio, data } como estão nas células.
 * Devolve { mov } ou { erro } (texto para o Isaac). O sinal vem da categoria: saída tira, entrada põe.
 */
function lancarManual(campos, aj, agora, seq) {
  var cent = centavosDigitados(campos.valor);
  if (cent <= 0) return { erro: 'Valor: digite um número maior que zero, como 12,50.' };
  var cat = texto(campos.cat);
  if (opcoesDeLancar(aj).indexOf(cat) < 0) return { erro: 'Categoria: escolha uma da lista.' };
  var meio = texto(campos.meio) || MEIO_CONTA;
  if (meiosDeLancar(aj).indexOf(meio) < 0) return { erro: 'Meio: escolha um da lista.' };
  var ms = agora;
  if (texto(campos.data) !== '') {
    ms = msDeSerial(campos.data);
    if (!ms) return { erro: 'Data: use dia/mês/ano, como 10/01/2027, ou deixe vazio.' };
    if (textoDia(partesBrasil(ms)) > textoDia(partesBrasil(agora))) return { erro: 'Data: está no futuro.' };
  }
  var entrada = aj.categoriasEntrada.indexOf(cat) >= 0 && aj.categoriasSaida.indexOf(cat) < 0;
  return { mov: movimento({
    id: 'manual-' + agora.toString(36) + '-' + seq, dataMs: ms, tipo: entrada ? TIPO.ENTRADA : TIPO.SAIDA, meio: meio,
    valor: entrada ? cent : -cent, categoria: cat, descricao: limparDocumento(texto(campos.desc)), fonte: FONTE.MANUAL
  }) };
}

/** Conferência: a lista A classificar e o bloco de saldos, achados pelo cabeçalho. */
function lerConferencia(valores) {
  var v = valores || [];
  var c = { lista: [], linhaCab: 0, mapa: null, linhaConcluir: 0, concluir: false, linhaItens: 0, itens: [] };
  for (var r = 0; r < v.length; r++) {
    var a = texto((v[r] || [])[0]);
    if (!c.linhaCab && a === 'ID' && (v[r] || []).map(texto).indexOf('Categoria') >= 0) { c.linhaCab = r + 1; c.mapa = mapaCabecalho(v[r]); }
    if (!c.linhaConcluir && a === TEXTO_CONCLUIR) { c.linhaConcluir = r + 1; c.concluir = (v[r] || [])[1] === true; }
    if (!c.linhaItens && a === 'Item' && texto((v[r] || [])[1]) === 'Saldo') c.linhaItens = r + 1;
  }
  if (c.linhaCab) {
    var m = c.mapa;
    for (var i = 0; i < LISTA_MAX; i++) {
      var row = v[c.linhaCab + i] || [];
      var id = texto(row[m.ID]);
      if (!id) continue;
      c.lista.push({
        id: id, categoria: texto(row[m.Categoria]), reembolsoDe: 'Reembolso de' in m ? texto(row[m['Reembolso de']]) : '',
        motivo: 'Motivo' in m ? texto(row[m.Motivo]) : ''
      });
    }
  }
  if (c.linhaItens) {
    for (var k = c.linhaItens; k < v.length; k++) {
      var nome = texto((v[k] || [])[0]);
      if (!nome) break;
      var bruto = (v[k] || [])[1];
      c.itens.push({ nome: nome, valor: texto(bruto) === '' ? null : centavosDe(bruto) });
    }
  }
  return c;
}

/** Texto colado na aba Importar (da linha 2 para baixo, coluna A). */
function textoImportar(valores) {
  var linhas = [];
  for (var r = 1; r < (valores || []).length; r++) linhas.push(texto((valores[r] || [])[0]));
  while (linhas.length && !linhas[linhas.length - 1]) linhas.pop();
  return linhas.join('\n');
}

/* ---------- Estado guardado nas Propriedades ---------- */

function estadoNovo() {
  return {
    ponto: 0, conferencias: [], limiteDesde: 0, periodosLimite: [], cartoes: {}, assinaturas: {},
    confAssinatura: '', importarAssinatura: '', listaAssinatura: '', painelAssinatura: '', opcoesAssinatura: '',
    ultimaGravacao: 0, manualSeq: 0, resumoAssinatura: '', recentesAssinatura: '', appAssinatura: ''
  };
}

/** Assinatura curta de qualquer valor, para comparar passadas. */
function assinatura(v) { return hashCurto(JSON.stringify(v)); }

/* ---------- Limite da conta ---------- */

/** Dias do mês do calendário de agora em que a conta esteve no limite. */
function diasNoLimite(periodos, agora) {
  var mes = textoDia(partesBrasil(agora)).substr(0, 7);
  var dias = {};
  (periodos || []).forEach(function (q) {
    var ate = q.ate || agora;
    for (var t = q.de; ; t += DIA_MS) {
      var d = textoDia(partesBrasil(Math.min(t, ate)));
      if (d.substr(0, 7) === mes) dias[d] = true;
      if (t >= ate) break;
    }
  });
  return Object.keys(dias).length;
}

function entrarNoLimite(estado, ms) {
  if (estado.limiteDesde) return false;
  estado.limiteDesde = ms;
  estado.periodosLimite.push({ de: ms, ate: 0 });
  return true;
}

function sairDoLimite(estado, ms) {
  if (!estado.limiteDesde) return;
  estado.limiteDesde = 0;
  estado.periodosLimite.forEach(function (q) { if (!q.ate) q.ate = ms; });
}

/** Guarda só os períodos deste mês e do anterior. */
function podarPeriodos(estado, agora) {
  var corte = agora - 62 * DIA_MS;
  estado.periodosLimite = estado.periodosLimite.filter(function (q) { return !q.ate || q.ate >= corte; });
}

/* ---------- A passada ---------- */

/**
 * Uma passada. dados: valores das abas { mov, conf, imp, aj } (linha 0 = linha 1 da planilha).
 * fila: entradas { i, h, t, x } (ID, hora do Itaú, título e texto já mascarados).
 * doApp (script 0.10.0): { escolhas: entradas de entradaDeEscolha, categorias: [nomes que o app usa] }.
 * Devolve { ok, erro, faltando, estado, gravar: [{ range, values }], limpar: [range], opcoes, processados, escolhasFeitas,
 *           alertas: [{ tipo, ... }], resumo }.
 */
function passadaPura(dados, estadoAntigo, fila, agora, doApp) {
  var estado = JSON.parse(JSON.stringify(estadoAntigo || estadoNovo()));
  Object.keys(estadoNovo()).forEach(function (k) { if (!(k in estado)) estado[k] = estadoNovo()[k]; });
  var lidos = lerMovimentos(dados.mov);
  if (lidos.faltando.length) return { ok: false, erro: 'coluna', faltando: lidos.faltando, estado: estadoAntigo };
  var conf = lerConferencia(dados.conf);
  if (!conf.linhaCab || !conf.linhaConcluir || !conf.linhaItens) {
    return { ok: false, erro: 'coluna', faltando: ['Conferência (cabeçalhos)'], estado: estadoAntigo };
  }
  var aj = lerAjustes(dados.aj || []);
  var movs = lidos.movs;
  var porId = {};
  movs.forEach(function (x) { porId[x.id] = x; });
  var mudou = {};
  var novas = [];
  var alertas = [];
  var resumo = { avisos: 0, classificados: 0, importados: '', conferencia: '', lancados: 0 };
  var gravar = [], limpar = [];
  var ajustesNovos = [];

  function todos() { return movs.concat(novas); }
  function marcar(x) { if (x._linha) mudou[x.id] = x; }
  function adicionar(x) {
    if (porId[x.id]) return;
    // Linhas da própria conferência (saldo inicial, passagens, diferenças) já são o saldo conferido.
    var enc = x.fonte === FONTE.CONFERENCIA ? {} : encaixarAtrasado(x, estado.conferencias, todos());
    if (enc.historico) x.situacao = SITUACAO.HISTORICO;
    if (enc.ajustar) {
      var ne = porId[enc.ajustar.id];
      ne.valor = enc.ajustar.valor;
      if (ne.valor === 0) ne.situacao = SITUACAO.CANCELADA;
      marcar(ne);
    }
    porId[x.id] = x;
    novas.push(x);
    if (enc.criar) adicionar(enc.criar);
  }

  // 1. Cartões renomeados em Ajustes: o meio antigo passa a ter o nome novo.
  var mapaCartoes = {};
  aj.cartoes.forEach(function (c) { c.apelidos.forEach(function (ap) { mapaCartoes[ap] = c.nome; }); });
  Object.keys(estado.cartoes).forEach(function (ap) {
    var antes = estado.cartoes[ap], agoraNome = mapaCartoes[ap];
    if (!agoraNome || agoraNome === antes) return;
    var de = PREFIXO_CARTAO + antes, para = PREFIXO_CARTAO + agoraNome;
    movs.forEach(function (x) {
      if (x.meio === de) { x.meio = para; marcar(x); }
      if (x.quem === de) { x.quem = para; marcar(x); }
    });
    estado.conferencias.forEach(function (c) { c.meios = c.meios.map(function (m) { return m === de ? para : m; }); });
  });
  estado.cartoes = mapaCartoes;

  // 2. Fila de avisos.
  var processados = [];
  (fila || []).forEach(function (e) {
    processados.push(e.i);
    if (porId[chaveCurta(e.i)]) return;
    var r = lerAviso({ id: e.i, hora_itau: e.h, titulo: e.t, texto: e.x }, aj);
    if (r.limite && entrarNoLimite(estado, Date.parse(e.h))) alertas.push({ tipo: 'limite', desde: horaBrasilIso(e.h) });
    if (r.apelidoNovo && !mapaCartoes[r.apelidoNovo]) {
      mapaCartoes[r.apelidoNovo] = r.apelidoNovo;
      aj.cartoes.push({ nome: r.apelidoNovo, apelidos: [r.apelidoNovo], fechamento: 0, vencimento: 0 });
      ajustesNovos.push(r.apelidoNovo);
    }
    var lista = r.movimentos;
    if (r.estorno && lista[0]) {
      var est = lista[0];
      var compra = acharCompraDoEstorno(est, todos());
      if (compra) {
        est.ligadoA = compra.id;
        est.categoria = compra.categoria;
        if (compra.parcela) {
          // Parcelas que ainda não venceram somem; o estorno devolve só o que já foi cobrado.
          var base = String(compra.id).split(':')[0], canceladas = 0;
          todos().forEach(function (x) {
            if (String(x.id).split(':')[0] === base && x.parcela && x.situacao === SITUACAO.OK && x.dataMs > est.dataMs) {
              x.situacao = SITUACAO.CANCELADA;
              canceladas += -x.valor;
              marcar(x);
            }
          });
          est.valor -= canceladas;
        }
      }
    }
    lista.forEach(function (x) { if (x.valor !== 0) adicionar(x); });
    if (lista.length) resumo.avisos++;
  });

  // 2a. Escolhas feitas no app. O app manda: valem na hora e ganham do que estiver digitado na Conferência para o mesmo item.
  var noApp = doApp || {};
  var escolhasFeitas = [], decididasNoApp = {};
  categoriasDoApp(aj, noApp.categorias).forEach(function (n) {
    gravar.push({ range: faixa(ABA.AJ, n.coluna, n.linha, n.coluna, n.linha), values: [[n.nome]] });
  });
  (noApp.escolhas || []).forEach(function (e) {
    if (e.l && !porId[e.i]) adicionar(lancadoNoApp(e.i, { centavos: e.l.v, hora: e.l.h, descricao: e.l.d, origem: e.l.o }, e.s));
    var feita = aplicarEscolhaDoApp(e.i, {
      categoria: nomeNaPlanilha(e.c, aj), reembolsoDe: nomeNaPlanilha(e.r, aj), sinal: e.s
    }, todos(), aj, estado.ponto);
    if (!feita) {
      // O aviso ainda não chegou à planilha: espera, mas não para sempre (um aviso de antes da planilha nunca chega).
      if (agora - e.t * 60000 > DIAS_ESPERANDO_ESCOLHA * DIA_MS) escolhasFeitas.push(e.i);
      return;
    }
    escolhasFeitas.push(e.i);
    feita.mudar.forEach(function (y) { Object.assign(porId[y.id], y); marcar(porId[y.id]); decididasNoApp[y.id] = true; });
    feita.extras.forEach(function (x) {
      if (!porId[x.id]) { adicionar(x); return; }
      Object.assign(porId[x.id], x, { situacao: porId[x.ligadoA].situacao });
      marcar(porId[x.id]);
    });
    resumo.classificados++;
  });
  // Com o app no comando, os dois avisos inventados de criarPlanilhaTeste saem das contas.
  if (noApp.categorias) {
    movs.concat(novas).forEach(function (x) {
      if (/^teste\d/.test(x.id) && x.situacao !== SITUACAO.IGNORADO) { x.situacao = SITUACAO.IGNORADO; x.categoria = CAT_IGNORAR; marcar(x); decididasNoApp[x.id] = true; }
    });
  }

  // 2b. Formulário da aba Lançar: um lançamento por vez, quando a caixa é marcada (ela é o último campo, sem espera).
  var lan = dados.abas && dados.abas.lancar ? lerLancar(dados.lancar) : null;
  if (lan && !lan.ok) lan = null;
  if (lan && lan.marcado) {
    var celulaLancar = function (k, v) { gravar.push({ range: faixa(ABA.LANCAR, 2, lan.linhas[k], 2, lan.linhas[k]), values: [[v]] }); };
    var lc = lancarManual({ valor: lan.campos.valor, desc: lan.campos.desc, cat: lan.campos.cat, meio: lan.campos.meio, data: lan.campos.data },
      aj, agora, estado.manualSeq + 1);
    if (lc.erro) {
      gravar.push({ range: faixa(ABA.LANCAR, 2, 1, 2, 1), values: [['Não lançado. ' + lc.erro]] });
    } else {
      estado.manualSeq++;
      adicionar(lc.mov);
      resumo.lancados++;
      ['valor', 'desc', 'cat', 'data'].forEach(function (k) { celulaLancar(k, ''); });
      gravar.push({ range: faixa(ABA.LANCAR, 2, 1, 2, 1),
        values: [['Lançado: ' + reaisTexto(Math.abs(lc.mov.valor)) + ' em ' + lc.mov.categoria + ' (' + dataHoraCurta(agora) + ').']] });
    }
    celulaLancar('botao', false);
  }

  // 3. Extrato colado em Importar: lido depois de duas passadas iguais (o Sheets termina de colar).
  var colado = textoImportar(dados.imp);
  if (colado) {
    var asImp = assinatura(colado);
    if (estado.importarAssinatura === asImp) {
      var ofx = lerOfx(colado);
      if (!ofx.ok) {
        resumo.importados = 'Não importado: ' + ofx.erro;
      } else {
        var cas = casarExtrato(ofx.transacoes, todos(), aj);
        cas.ligar.forEach(function (l) { var x = porId[l.id]; x.idExtrato = l.idExtrato; marcar(x); });
        var antes = novas.length;
        cas.novas.forEach(function (x) {
          if (estado.ponto && dataEfetiva(x) < estado.ponto) x.situacao = x.situacao === SITUACAO.OK ? SITUACAO.HISTORICO : x.situacao;
          adicionar(x);
        });
        resumo.importados = dataHoraCurta(agora) + ': ' + (novas.length - antes) + ' linhas novas, ' + cas.ligar.length +
          ' ligadas a avisos, ' + cas.jaExistiam + ' já existiam, ' + cas.repetidos + ' possíveis repetidos.';
      }
      estado.importarAssinatura = '';
      gravar.push({ range: faixa(ABA.IMP, 1, 1, 1, 1), values: [[resumo.importados]] });
      limpar.push("'" + ABA.IMP + "'!A2:A");
    } else {
      estado.importarAssinatura = asImp;
    }
  } else {
    estado.importarAssinatura = '';
  }

  // 4. Classificações: da lista A classificar e das que o Isaac fez direto em Movimentos.
  var escolhas = {};
  conf.lista.forEach(function (l) { if (l.categoria && !decididasNoApp[l.id]) escolhas[l.id] = l; });
  movs.forEach(function (x) {
    if (escolhas[x.id] || !x.categoria || decididasNoApp[x.id]) return;
    var precisa = x.tipo === TIPO.DESCONHECIDO || x.tipo === TIPO.NAO_EXPLICADO || x.situacao === SITUACAO.REPETIDO ||
      (x.categoria === CAT_PASSAGEM && x.tipo !== TIPO.PASSAGEM) ||
      (x.categoria === CAT_IGNORAR && x.situacao === SITUACAO.OK);
    if (precisa) escolhas[x.id] = { id: x.id, categoria: x.categoria, reembolsoDe: x.reembolsoDe, motivo: x.motivo };
  });
  var assinaturas = {};
  Object.keys(escolhas).forEach(function (id) {
    var e = escolhas[id], x = porId[id];
    if (!x) return;
    var as = assinatura([e.categoria, e.reembolsoDe, e.motivo]);
    // Categoria comum escolhida no menu, sem mais nada digitado: vale na primeira passada. O resto (Reembolso, Motivo digitado,
    // passagem, ignorar) espera duas passadas iguais, para dar tempo de terminar de preencher.
    var simples = (aj.categoriasSaida.indexOf(e.categoria) >= 0 || aj.categoriasEntrada.indexOf(e.categoria) >= 0) &&
      e.categoria !== CAT_REEMBOLSO && !e.reembolsoDe && texto(e.motivo) === texto(x.motivo);
    if (!simples && estado.assinaturas[id] !== as) { assinaturas[id] = as; return; }
    var r = classificar(x, e, aj);
    if (r.linha === x) { assinaturas[id] = as; return; } // categoria que não existe em Ajustes: espera
    Object.assign(x, r.linha);
    marcar(x);
    if (r.extra) adicionar(r.extra);
    resumo.classificados++;
  });
  estado.assinaturas = assinaturas;

  // 5. Conferência: concluída quando a caixa está marcada e os saldos ficaram iguais em duas passadas.
  var itensEsperados = itensDaConferencia(aj);
  var valoresConf = {};
  conf.itens.forEach(function (it) { valoresConf[it.nome] = it.valor; });
  var resultadoConf = '';
  var desmarcar = false, prefill = null;
  if (conf.concluir) {
    var asConf = assinatura(conf.itens);
    if (estado.confAssinatura === asConf) {
      var informado = { conta: valoresConf[ITEM_CONTA], cofrinhos: {}, cartoes: {} };
      aj.cofrinhos.forEach(function (c) {
        var v = valoresConf[PREFIXO_COFRINHO + c];
        if (typeof v === 'number') informado.cofrinhos[c] = v;
      });
      aj.cartoes.forEach(function (c) {
        var v = valoresConf[PREFIXO_CARTAO + c.nome + SUFIXO_LIMITE];
        if (typeof v === 'number') informado.cartoes[c.nome] = v;
      });
      var anterior = estado.conferencias[estado.conferencias.length - 1];
      var fc = fecharConferencia({
        dataMs: agora, primeira: !estado.ponto, diasDesdeAnterior: anterior ? (agora - anterior.dataMs) / DIA_MS : 7,
        informado: informado, calculado: saldosPorMeio(todos(), agora), tetoPermilSemana: aj.tetoPermilSemana
      });
      if (fc.erro) {
        resultadoConf = 'Não concluída: ' + fc.erro;
      } else {
        if (!estado.ponto) {
          // Ponto de partida: o que veio antes (avisos e extrato) vira histórico e não mexe mais nos saldos.
          todos().forEach(function (x) {
            if (x.situacao === SITUACAO.OK && dataEfetiva(x) <= agora) { x.situacao = SITUACAO.HISTORICO; marcar(x); }
          });
          estado.ponto = agora;
        }
        fc.movimentos.forEach(adicionar);
        var meios = [MEIO_CONTA].concat(Object.keys(informado.cofrinhos).map(function (c) { return PREFIXO_COFRINHO + c; }))
          .concat(Object.keys(informado.cartoes).map(function (c) { return PREFIXO_CARTAO + c; }));
        estado.conferencias.push({ dataMs: agora, meios: meios });
        if (estado.conferencias.length > CONFERENCIAS_GUARDADAS) estado.conferencias.splice(1, 1);
        if (fc.sairDoLimite) sairDoLimite(estado, agora); else entrarNoLimite(estado, agora);
        var ne = fc.movimentos.filter(function (x) { return x.tipo === TIPO.NAO_EXPLICADO; }).length;
        resultadoConf = 'Conferida em ' + dataHoraCurta(agora) + '.' + (ne ? ' ' + ne + ' diferença(s) para explicar na lista.' : ' Tudo bateu.');
        resumo.conferencia = resultadoConf;
        prefill = { cofrinhos: informado.cofrinhos };
      }
      desmarcar = true;
      estado.confAssinatura = '';
    } else {
      estado.confAssinatura = asConf;
    }
  } else {
    estado.confAssinatura = '';
  }

  // 6. Mês financeiro de todas as linhas (muda quando um Salário é classificado).
  var salarios = diasDeSalario(todos());
  todos().forEach(function (x) {
    var m = x.dataMs ? mesDaLinha(x.dataMs, aj.diaSalario, salarios, agora) : '';
    if (x.mes !== m) { x.mes = m; marcar(x); }
  });

  // 7. Limite: sai quando o saldo calculado da conta volta a ficar positivo.
  var saldos = saldosPorMeio(todos(), agora);
  if (estado.limiteDesde && estado.ponto && (saldos[MEIO_CONTA] || 0) >= 0) sairDoLimite(estado, agora);
  podarPeriodos(estado, agora);
  var usados = diasNoLimite(estado.periodosLimite, agora);
  if (aj.diasSemJuros > 0 && estado.limiteDesde && aj.diasSemJuros - usados <= 2) {
    alertas.push({ tipo: 'dias_sem_juros', usados: usados, por_mes: aj.diasSemJuros });
  }

  // 8. O que gravar em Movimentos.
  Object.keys(mudou).forEach(function (id) {
    var x = mudou[id];
    gravar.push({ range: faixa(ABA.MOV, 1, x._linha, lidos.largura, x._linha), values: [linhaDeMovimento(x, lidos.mapa, lidos.largura)] });
  });
  var proxima = Math.max(1, dados.mov.length) + 1;
  var linhasNovas = novas.map(function (x) { return linhaDeMovimento(x, lidos.mapa, lidos.largura); });
  if (linhasNovas.length) {
    gravar.push({ range: faixa(ABA.MOV, 1, proxima, lidos.largura, proxima + linhasNovas.length - 1), values: linhasNovas });
  }
  var ultimaLinha = proxima + linhasNovas.length - 1;
  var finais = todos();
  // Mesma ordem de linhas que a planilha terá depois da gravação.
  novas.forEach(function (x, i) { x._linha = proxima + i; });

  // 9. Lista A classificar (só reescrita quando muda; mantém o que o Isaac já digitou).
  var pendentes = finais.filter(precisaClassificar).sort(function (a, b) { return b.dataMs - a.dataMs; });
  var digitado = {};
  conf.lista.forEach(function (l) { digitado[l.id] = l; });
  var m = conf.mapa, largLista = Math.max.apply(null, Object.keys(m).map(function (k) { return m[k]; })) + 1;
  var linhasLista = [];
  for (var i = 0; i < LISTA_MAX; i++) {
    var row = []; for (var j = 0; j < largLista; j++) row.push('');
    var x = pendentes[i];
    if (x) {
      var d = decididasNoApp[x.id] ? {} : digitado[x.id] || {};
      var put = function (nome, v) { if (nome in m) row[m[nome]] = v; };
      put('ID', x.id); put('Data', dataHoraCurta(x.dataMs)); put('Valor', reaisDe(x.valor)); put('Quem', x.quem);
      put('Descrição', (x.situacao === SITUACAO.REPETIDO ? '[possível repetido] ' : '') + (x.tipo === TIPO.NAO_EXPLICADO ? '[diferença da conferência] ' : '') + x.descricao);
      put('Categoria', d.categoria || ''); put('Reembolso de', d.reembolsoDe || ''); put('Motivo', d.motivo || x.motivo || '');
    }
    linhasLista.push(row);
  }
  var nota = []; for (var k = 0; k < largLista; k++) nota.push('');
  var somaPend = pendentes.reduce(function (s, x) { return s + Math.abs(x.valor); }, 0);
  nota[0] = pendentes.length > LISTA_MAX ? 'Mais ' + (pendentes.length - LISTA_MAX) + ' itens aparecem quando estes forem classificados.' : '';
  linhasLista.push(nota);
  var asLista = assinatura(linhasLista);
  if (asLista !== estado.listaAssinatura) {
    gravar.push({ range: faixa(ABA.CONF, 1, conf.linhaCab + 1, largLista, conf.linhaCab + LISTA_MAX + 1), values: linhasLista });
    estado.listaAssinatura = asLista;
  }
  if (conf.linhaCab > 1) {
    gravar.push({ range: faixa(ABA.CONF, 1, conf.linhaCab - 1, 1, conf.linhaCab - 1), values: [['A classificar: ' + pendentes.length + (pendentes.length ? ' (' + reaisTexto(somaPend) + ')' : '')]] });
  }

  // 10. Bloco de saldos: itens conforme Ajustes; depois de concluir, desmarca e deixa a conta em branco.
  var nomesAtuais = conf.itens.map(function (it) { return it.nome; });
  var mesmaLista = JSON.stringify(nomesAtuais) === JSON.stringify(itensEsperados);
  if (desmarcar) gravar.push({ range: faixa(ABA.CONF, 2, conf.linhaConcluir, 2, conf.linhaConcluir), values: [[false]] });
  if (resultadoConf) gravar.push({ range: faixa(ABA.CONF, 1, conf.linhaConcluir + 1, 1, conf.linhaConcluir + 1), values: [[resultadoConf]] });
  if (prefill || !mesmaLista) {
    var bloco = itensEsperados.map(function (nome) {
      var v;
      if (prefill) v = nome.indexOf(PREFIXO_COFRINHO) === 0 && typeof prefill.cofrinhos[nome.substr(PREFIXO_COFRINHO.length)] === 'number'
        ? reaisDe(prefill.cofrinhos[nome.substr(PREFIXO_COFRINHO.length)]) : '';
      else v = typeof valoresConf[nome] === 'number' ? reaisDe(valoresConf[nome]) : '';
      return [nome, v];
    });
    var total = Math.max(bloco.length, conf.itens.length);
    while (bloco.length < total) bloco.push(['', '']);
    if (total) gravar.push({ range: faixa(ABA.CONF, 1, conf.linhaItens + 1, 2, conf.linhaItens + total), values: bloco });
  }

  // 11. Ajustes: cartões novos e o bloco Sistema.
  if (ajustesNovos.length && (AJ_COLUNAS.cartao in aj._cab) && (AJ_COLUNAS.apelidos in aj._cab)) {
    var lin = aj.linhasCartao + 2;
    ajustesNovos.forEach(function (ap) {
      gravar.push({ range: faixa(ABA.AJ, aj._cab[AJ_COLUNAS.cartao] + 1, lin, aj._cab[AJ_COLUNAS.cartao] + 1, lin), values: [[ap]] });
      gravar.push({ range: faixa(ABA.AJ, aj._cab[AJ_COLUNAS.apelidos] + 1, lin, aj._cab[AJ_COLUNAS.apelidos] + 1, lin), values: [[ap]] });
      lin++;
    });
  }
  var ultimaConf = estado.conferencias[estado.conferencias.length - 1];
  var sistema = [
    estado.ponto ? dataCurta(estado.ponto) : 'ainda não houve conferência',
    ultimaConf ? dataHoraCurta(ultimaConf.dataMs) : '—',
    estado.limiteDesde ? dataHoraCurta(estado.limiteDesde) : '—',
    usados,
    dataHoraCurta(agora)
  ];
  if (AJ_COLUNAS.sistema in aj._cab) {
    var cs = aj._cab[AJ_COLUNAS.sistema] + 1;
    gravar.push({ range: faixa(ABA.AJ, cs, 2, cs + 1, SISTEMA_LINHAS.length + 1), values: SISTEMA_LINHAS.map(function (n, i) { return [n, sistema[i]]; }) });
  }

  // 12. Painel (o script calcula; sem fórmulas, para não depender da localidade da planilha).
  var painel = montarPainel(finais, aj, estado, usados, agora);
  var asPainel = assinatura(painel.slice(1));
  if (asPainel !== estado.painelAssinatura || linhasNovas.length || Object.keys(mudou).length) {
    gravar.push({ range: faixa(ABA.PAINEL, 1, 1, 2, painel.length), values: painel });
    limpar.push("'" + ABA.PAINEL + "'!A" + (painel.length + 1) + ':B');
    estado.painelAssinatura = asPainel;
  }
  var movimentou = linhasNovas.length || Object.keys(mudou).length;
  if (dados.abas && dados.abas.resumo) {
    var resumoTela = montarResumo(finais, aj, estado, agora);
    var asResumo = assinatura(resumoTela.slice(1));
    if (asResumo !== estado.resumoAssinatura || movimentou) {
      gravar.push({ range: faixa(ABA.RESUMO, 1, 1, 2, resumoTela.length), values: resumoTela });
      limpar.push("'" + ABA.RESUMO + "'!A" + (resumoTela.length + 1) + ':B');
      estado.resumoAssinatura = asResumo;
    }
  }
  // 12b. O que a tela Gastos do app lê: só quando mudou, ou de 6 em 6 horas (o app mostra de quando é e avisa se está velho).
  var app = montarMeses(finais, aj, agora);
  var semHora = Object.assign({}, app, { gerado_em: Math.floor(agora / RENOVAR_RESUMO_APP_MS) });
  var asApp = assinatura(semHora);
  var resumoApp = null;
  if (asApp !== estado.appAssinatura) {
    resumoApp = textoDoResumoApp(app);
    estado.appAssinatura = asApp;
  }
  if (dados.abas && dados.abas.recentes) {
    var recentes = montarRecentes(finais, agora);
    var asRecentes = assinatura(recentes);
    if (asRecentes !== estado.recentesAssinatura) {
      gravar.push({ range: faixa(ABA.RECENTES, 1, 2, COLUNAS_RECENTES.length, RECENTES_MAX + 1), values: recentes });
      estado.recentesAssinatura = asRecentes;
    }
  }

  // 13. Listas de categorias (validação) mudam quando Ajustes muda.
  var opcoes = { categorias: opcoesDeCategoria(aj), reembolso: aj.categoriasSaida.slice() };
  if (lan) { opcoes.lancar = opcoesDeLancar(aj); opcoes.meios = meiosDeLancar(aj); }
  var asOpcoes = assinatura(opcoes);
  var trocarOpcoes = asOpcoes !== estado.opcoesAssinatura;
  estado.opcoesAssinatura = asOpcoes;

  if (linhasNovas.length || Object.keys(mudou).length) estado.ultimaGravacao = agora;
  estado.pendentes = { n: pendentes.length, soma: somaPend };
  return {
    ok: true, estado: estado, gravar: gravar, limpar: limpar, processados: processados, escolhasFeitas: escolhasFeitas, alertas: alertas,
    resumo: resumo, resumoApp: resumoApp, ultimaLinha: ultimaLinha, opcoes: trocarOpcoes ? opcoes : null,
    colunas: { data: lidos.mapa.Data, valor: lidos.mapa.Valor, categoria: lidos.mapa.Categoria, reembolso: lidos.mapa['Reembolso de'] },
    listaFaixa: { linha: conf.linhaCab + 1, colCategoria: m.Categoria, colReembolso: m['Reembolso de'], lancar: lan ? lan.linhas : null }
  };
}

/** Itens do bloco de saldos, na ordem: conta, cofrinhos, cartões. */
function itensDaConferencia(aj) {
  return [ITEM_CONTA].concat(aj.cofrinhos.map(function (c) { return PREFIXO_COFRINHO + c; }))
    .concat(aj.cartoes.map(function (c) { return PREFIXO_CARTAO + c.nome + SUFIXO_LIMITE; }));
}

/**
 * O que uma linha faz nos totais do mês, ou null se não conta (cancelada, ignorada, passagem, ponto de partida).
 * k: 'naoExplicado', 'sem' (sem categoria; v = valor com sinal), 'saida' (v = gasto: positivo gasta, estorno e reembolso descontam)
 * ou 'entrada' (v = valor; cat Salário e Rendimento ficam à parte). Uma regra só, para o Resumo e para a tela Gastos.
 */
function efeitoDaLinha(x, aj) {
  if (x.situacao !== SITUACAO.OK && x.situacao !== SITUACAO.HISTORICO) return null;
  if (x.tipo === TIPO.PASSAGEM || x.tipo === TIPO.INICIAL) return null;
  if (x.tipo === TIPO.NAO_EXPLICADO) return { k: 'naoExplicado', v: x.valor };
  if (!x.categoria) return { k: 'sem', v: x.valor, entrada: x.tipo === TIPO.ENTRADA };
  if (x.categoria === CAT_IGNORAR) return null;
  var cat = x.categoria === CAT_REEMBOLSO ? x.reembolsoDe : x.categoria;
  if (aj.categoriasSaida.indexOf(cat) >= 0) return { k: 'saida', cat: cat, v: -x.valor };
  if (x.categoria !== CAT_REEMBOLSO) return { k: 'entrada', cat: x.categoria, v: x.valor };
  return null;
}

/** O gasto que a linha soma ao mês e ao dia, em centavos (0 se não é gasto). Sem categoria também é gasto. */
function gastoDaLinha(x, aj) {
  var e = efeitoDaLinha(x, aj);
  if (!e) return 0;
  if (e.k === 'saida') return e.v;
  if (e.k === 'sem' && e.v < 0) return -e.v;
  return 0;
}

/** Soma do mês financeiro: entradas, saídas por categoria (reembolsos e estornos descontados), sem categoria. */
function somarMes(movs, mes, aj) {
  var r = { entradas: 0, salario: 0, rendimento: 0, saidas: {}, totalSaidas: 0, semCategoria: 0, semCategoriaSaida: 0, semCategoriaEntrada: 0, naoExplicado: 0 };
  movs.forEach(function (x) {
    if (x.mes !== mes) return;
    var e = efeitoDaLinha(x, aj);
    if (!e) return;
    if (e.k === 'naoExplicado') { r.naoExplicado += e.v; return; }
    if (e.k === 'sem') {
      r.semCategoria += Math.abs(e.v);
      if (e.v < 0) r.semCategoriaSaida -= e.v; else if (e.entrada) r.semCategoriaEntrada += e.v;
      return;
    }
    if (e.k === 'saida') {
      r.saidas[e.cat] = (r.saidas[e.cat] || 0) + e.v;
      r.totalSaidas += e.v;
    } else {
      r.entradas += e.v;
      if (e.cat === CAT_SALARIO) r.salario += e.v;
      else if (e.cat === CAT_RENDIMENTO) r.rendimento += e.v;
    }
  });
  return r;
}

/** O que entrou no mês sem contar o Rendimento dos cofrinhos: Salário e outras entradas (as sem categoria inclusive). */
function recebidoDe(s) { return s.entradas - s.rendimento + s.semCategoriaEntrada; }

/** Mês financeiro de agora e o anterior ('AAAA-MM'). */
function mesesFinanceiros(movs, aj, agora) {
  var salarios = diasDeSalario(movs);
  var mesAtual = mesFinanceiro(agora, aj.diaSalario, salarios);
  // Dentro dos ciclos de Salário, o mês anterior é o ciclo que veio antes (ADR 0001).
  var ciclos = ciclosDeSalario(salarios);
  var pos = posicaoDoCiclo(textoDia(partesBrasil(agora)), ciclos);
  if (pos > 0) return [mesAtual, ciclos[pos - 1].mes];
  if (pos === 0) {
    // No primeiro ciclo: o anterior é o período antes do primeiro Salário (o dia de Ajustes decide onde ele começa).
    var i = ciclos[0].inicio.split('-');
    var antes = mesFinanceiro(meioDiaBrasil(Number(i[0]), Number(i[1]), Number(i[2])) - DIA_MS, aj.diaSalario, salarios);
    return [mesAtual, antes];
  }
  return [mesAtual, mesAnterior(mesAtual)]; // sem Salário, os meses seguem o dia de Ajustes, um por mês do calendário
}

/** 'AAAA-MM' para 'MM/AAAA'. */
function mesLegivel(mes) { return mes.substr(5, 2) + '/' + mes.substr(0, 4); }

/**
 * Resumo para o celular: cabe numa tela. Gasto e entradas do mês, o mês anterior, o saldo da conta, as maiores
 * categorias e o que pede atenção. [rótulo, valor]; valores em reais (número) ou texto.
 */
function montarResumo(movs, aj, estado, agora) {
  var meses = mesesFinanceiros(movs, aj, agora);
  var s = somarMes(movs, meses[0], aj), a = somarMes(movs, meses[1], aj);
  var saldos = saldosPorMeio(movs, agora);
  // O que chega do Itaú ainda não tem categoria: ele conta no gasto desde o primeiro minuto.
  var gastoDe = function (r) { return r.totalSaidas + r.semCategoriaSaida; };
  var hoje = textoDia(partesBrasil(agora));
  var gastoHoje = 0, gasto7 = 0, ultimo = 0;
  movs.forEach(function (x) {
    if (x.situacao !== SITUACAO.OK && x.situacao !== SITUACAO.HISTORICO) return;
    if (x.tipo !== TIPO.SAIDA || x.valor >= 0 || x.categoria === CAT_IGNORAR || !x.dataMs || x.dataMs > agora) return;
    if (x.dataMs > ultimo) ultimo = x.dataMs;
    if (textoDia(partesBrasil(x.dataMs)) === hoje) gastoHoje -= x.valor;
    if (x.dataMs > agora - 7 * DIA_MS) gasto7 -= x.valor;
  });
  var linhas = [['Resumo', ultimo ? 'Último gasto: ' + dataHoraCurta(ultimo) : 'Nenhum gasto ainda']];
  var semSalario = diasSemSalario(movs, agora);
  if (semSalario !== null) linhas.push(['ATENÇÃO', 'Salário do mês ainda sem classificar (há ' + semSalario + ' dias)']);
  linhas.push(['Gastei hoje', reaisDe(gastoHoje)]);
  linhas.push(['Gastei nos últimos 7 dias', reaisDe(gasto7)]);
  linhas.push(['Gastei em ' + mesLegivel(meses[0]), reaisDe(gastoDe(s))]);
  linhas.push(['Recebi no mês', reaisDe(recebidoDe(s))]);
  linhas.push(['Gastei no mês anterior (' + mesLegivel(meses[1]) + ')', reaisDe(gastoDe(a))]);
  linhas.push(['Saldo da conta', estado.ponto ? reaisDe(saldos[MEIO_CONTA] || 0) : 'faça a 1ª conferência']);
  var cats = Object.keys(s.saidas).filter(function (c) { return s.saidas[c] !== 0; })
    .sort(function (x, y) { return s.saidas[y] - s.saidas[x]; });
  if (cats.length || s.semCategoriaSaida) linhas.push(['', '']);
  cats.slice(0, RESUMO_CATEGORIAS).forEach(function (c) { linhas.push([c, reaisDe(s.saidas[c])]); });
  var resto = cats.slice(RESUMO_CATEGORIAS).reduce(function (t, c) { return t + s.saidas[c]; }, 0);
  if (cats.length > RESUMO_CATEGORIAS) linhas.push(['Outras categorias', reaisDe(resto)]);
  if (s.semCategoriaSaida) linhas.push(['Sem categoria ainda', reaisDe(s.semCategoriaSaida)]);
  var atencao = [];
  var pend = movs.filter(precisaClassificar);
  if (pend.length) atencao.push(['A classificar (aba Conferência)', pend.length + ' (' + reaisTexto(pend.reduce(function (t, x) { return t + Math.abs(x.valor); }, 0)) + ')']);
  var ultima = estado.conferencias[estado.conferencias.length - 1];
  if (!ultima) atencao.push(['Conferência', 'nenhuma ainda']);
  else if ((agora - ultima.dataMs) / DIA_MS > DIAS_CONFERENCIA_ATRASADA) atencao.push(['Conferência', 'ATRASADA (' + dataCurta(ultima.dataMs) + ')']);
  if (estado.limiteDesde) atencao.push(['Conta no limite desde', dataHoraCurta(estado.limiteDesde)]);
  if (atencao.length) linhas.push(['', '']);
  return linhas.concat(atencao);
}

/** Os dias 'AAAA-MM-DD' de inicio até fim, inclusive. */
function diasDe(inicio, fim) {
  var a = inicio.split('-'), t = Date.UTC(+a[0], +a[1] - 1, +a[2]), lista = [];
  for (var i = 0; i <= diasEntre(fim, inicio); i++) lista.push(new Date(t + i * DIA_MS).toISOString().substr(0, 10));
  return lista;
}

/** A categoria tem algum valor a mostrar? Compra e estorno que se anulam no mês ainda contam na comparação até o mesmo dia. */
function categoriaComValor(c) {
  return !!c.ate_hoje || !!c.ate_o_mesmo_ponto || c.valores.some(function (v) { return v !== 0; });
}

/**
 * O resumo que o app lê (tela Gastos), em centavos inteiros: o mês financeiro de agora e até 5 anteriores (só os que têm linhas),
 * o gasto por categoria, o gasto de cada dia do mês atual e o que pede atenção. Não leva descrição, loja nem texto de aviso.
 * Usa a coluna Mês de cada linha (a passada a refaz antes) e as mesmas regras do Resumo (somarMes).
 */
function montarMeses(movs, aj, agora) {
  var ciclos = ciclosDeSalario(diasDeSalario(movs));
  var financeiros = mesesFinanceiros(movs, aj, agora), mesAtual = financeiros[0];
  var hoje = textoDia(partesBrasil(agora));
  var inicioDe = function (mes) {
    for (var i = 0; i < ciclos.length; i++) if (ciclos[i].mes === mes) return ciclos[i].inicio;
    return inicioDoMes(Number(mes.substr(0, 4)), Number(mes.substr(5, 2)), aj.diaSalario);
  };
  var comDado = {};
  comDado[mesAtual] = true;
  movs.forEach(function (x) { if (x.mes && x.mes <= mesAtual && efeitoDaLinha(x, aj)) comDado[x.mes] = true; });
  var lista = Object.keys(comDado).sort().reverse().slice(0, MESES_NA_TELA);
  var inicioAtual = inicioDe(mesAtual);
  var decorridos = Math.max(1, diasEntre(hoje, inicioAtual) + 1);
  var somas = lista.map(function (mes) { return somarMes(movs, mes, aj); });
  var meses = lista.map(function (mes, i) {
    var s = somas[i], inicio = inicioDe(mes);
    var recebi = recebidoDe(s), gastei = s.totalSaidas + s.semCategoriaSaida;
    var m = { mes: mes, inicio: inicio, recebi: recebi, salario: s.salario, outras: recebi - s.salario, rendimento: s.rendimento,
      gastei: gastei, sobrou: recebi - gastei, sem_categoria: s.semCategoriaSaida };
    if (mes !== mesAtual) {
      m.gastei_ate_o_mesmo_ponto = 0;
      movs.forEach(function (x) {
        if (x.mes === mes && x.dataMs && diasEntre(textoDia(partesBrasil(x.dataMs)), inicio) < decorridos) m.gastei_ate_o_mesmo_ponto += gastoDaLinha(x, aj);
      });
    }
    return m;
  });
  var nomes = {};
  somas.forEach(function (s) { Object.keys(s.saidas).forEach(function (c) { nomes[c] = true; }); });
  var porCategoria = Object.keys(nomes).map(function (c) {
    return { categoria: c, valores: somas.map(function (s) { return s.saidas[c] || 0; }) };
  });
  // Até o mesmo dia, para comparar de forma justa: o valor do mês inclui parcela que ainda vai vencer (o app soma os dias).
  var temAnterior = lista.length > 1 && lista[1] === financeiros[1];
  var ateODia = function (mes, inicio) {
    var r = {};
    movs.forEach(function (x) {
      if (x.mes !== mes || !x.dataMs || diasEntre(textoDia(partesBrasil(x.dataMs)), inicio) >= decorridos) return;
      var e = efeitoDaLinha(x, aj);
      if (e && e.k === 'saida') r[e.cat] = (r[e.cat] || 0) + e.v;
    });
    return r;
  };
  var ateHoje = ateODia(mesAtual, inicioAtual), ateLa = temAnterior ? ateODia(lista[1], meses[1].inicio) : null;
  porCategoria.forEach(function (c) {
    c.ate_hoje = ateHoje[c.categoria] || 0;
    if (ateLa) c.ate_o_mesmo_ponto = ateLa[c.categoria] || 0;
  });
  porCategoria = porCategoria.filter(categoriaComValor);
  var soma = function (c) { return c.valores.reduce(function (t, v) { return t + v; }, 0); };
  porCategoria.sort(function (a, b) {
    return b.valores[0] - a.valores[0] || soma(b) - soma(a) || (a.categoria < b.categoria ? -1 : a.categoria > b.categoria ? 1 : 0);
  });
  // O gasto de cada dia do mês anterior, do início dele à véspera do atual (a linha cinza da tela). Longo demais: não vai.
  var diasAntes = temAnterior ? diasDe(meses[1].inicio, inicioAtual).slice(0, -1) : [];
  if (diasAntes.length > DIAS_NA_TELA) diasAntes = [];
  var porDiaAntes = {};
  if (diasAntes.length) movs.forEach(function (x) {
    if (x.mes !== lista[1] || !x.dataMs) return;
    var d = textoDia(partesBrasil(x.dataMs));
    porDiaAntes[d] = (porDiaAntes[d] || 0) + gastoDaLinha(x, aj);
  });
  var porDia = {}, gasteiAteHoje = 0, primeiroGasto = null;
  movs.forEach(function (x) {
    if (!x.dataMs) return;
    var d = textoDia(partesBrasil(x.dataMs));
    // Desde quando há registro completo: Salário e parcela podem ter sido lançados depois, com data de antes, e o extrato não traz o crédito.
    if (!x.parcela && x.fonte !== FONTE.EXTRATO && gastoDaLinha(x, aj) > 0 && (primeiroGasto === null || d < primeiroGasto)) primeiroGasto = d;
    if (x.mes !== mesAtual || d > hoje) return; // vale o dia do calendário: lançamento só com o dia (meio-dia) de hoje já conta de manhã, como no gastei
    porDia[d] = (porDia[d] || 0) + gastoDaLinha(x, aj);
    gasteiAteHoje += gastoDaLinha(x, aj);
  });
  return {
    formato: 1, gerado_em: horaBrasilIso(agora), mes_atual: mesAtual, inicio_mes_atual: inicioAtual, dias_decorridos: decorridos,
    mes_anterior: financeiros[1], primeiro_gasto: primeiroGasto, gastei_ate_hoje: gasteiAteHoje,
    meses: meses, por_categoria: porCategoria,
    // Um mês aberto há muito tempo (Salário sem classificar) não enche o resumo: só os últimos dias.
    dias: diasDe(inicioAtual, hoje).slice(-DIAS_NA_TELA).map(function (d) { return { d: d, v: porDia[d] || 0 }; }),
    dias_do_mes_anterior: diasAntes.map(function (d) { return porDiaAntes[d] || 0; }),
    a_classificar: movs.filter(precisaClassificar).length, sem_salario_ha_dias: diasSemSalario(movs, agora)
  };
}

/**
 * O texto da Propriedade RESUMO_APP, ou null se nem reduzido ele cabe (então a passada não grava, em vez de estourar a Propriedade).
 * Passou de 6 KB, em ordem: saem os meses mais velhos (nunca o atual); sobram só os últimos 14 dias; as menores categorias viram uma
 * só, "Outras categorias", somando os valores (nenhum valor se perde). Não altera o objeto recebido.
 */
function textoDoResumoApp(original) {
  var app = Object.assign({}, original, {
    meses: original.meses.slice(),
    por_categoria: original.por_categoria.map(function (c) { return Object.assign({}, c, { valores: c.valores.slice() }); })
  });
  var cabe = function () { return bytesDe(app) <= BYTES_MAX_RESUMO_APP; };
  while (!cabe() && app.meses.length > 1) {
    app.meses.pop();
    app.por_categoria.forEach(function (c) { c.valores.pop(); });
    if (app.meses.length === 1) {
      // Sem o mês anterior na resposta, não há com o que comparar.
      app.dias_do_mes_anterior = [];
      app.por_categoria.forEach(function (c) { delete c.ate_o_mesmo_ponto; });
    }
    app.por_categoria = app.por_categoria.filter(categoriaComValor);
  }
  if (!cabe() && app.dias.length > 14) app.dias = app.dias.slice(-14);
  if (!cabe()) {
    var soma = function (c) { return c.valores.reduce(function (t, v) { return t + v; }, 0); };
    var ordem = app.por_categoria.slice().sort(function (a, b) {
      return b.valores[0] - a.valores[0] || soma(b) - soma(a) || (a.categoria < b.categoria ? -1 : a.categoria > b.categoria ? 1 : 0);
    });
    // Se você mesmo tem uma categoria com esse nome, a soma vai para a linha dela (nunca duas linhas com o mesmo nome).
    var existente = ordem.filter(function (c) { return c.categoria === 'Outras categorias'; })[0];
    if (existente) ordem.splice(ordem.indexOf(existente), 1);
    var outras = existente || { categoria: 'Outras categorias', valores: app.meses.map(function () { return 0; }), ate_hoje: 0 };
    while (ordem.length > 0 && !cabe()) {
      var menor = ordem.pop();
      menor.valores.forEach(function (v, i) { outras.valores[i] += v; });
      ['ate_hoje', 'ate_o_mesmo_ponto'].forEach(function (k) { if (k in menor) outras[k] = (outras[k] || 0) + menor[k]; });
      app.por_categoria = ordem.concat([outras]);
    }
  }
  return cabe() ? JSON.stringify(app) : null;
}

/** Últimos movimentos, só com o que importa no celular: [data, valor, descrição, categoria, meio], do mais novo ao mais velho. */
function montarRecentes(movs, agora) {
  // Datas iguais (lançamento só com o dia): a linha mais embaixo na planilha é a mais nova.
  var lista = movs.map(function (x, i) { return { x: x, i: i }; }).filter(function (q) {
    var x = q.x;
    return (x.situacao === SITUACAO.OK || x.situacao === SITUACAO.HISTORICO) && x.tipo !== TIPO.PASSAGEM && x.tipo !== TIPO.INICIAL &&
      x.dataMs && x.dataMs <= agora;
  }).sort(function (a, b) { return b.x.dataMs - a.x.dataMs || b.i - a.i; }).slice(0, RECENTES_MAX);
  var linhas = lista.map(function (q) {
    var x = q.x;
    // Aviso: "título - quem" (o texto inteiro fica em Movimentos). Lançamento manual: o que foi digitado.
    var d = x.descricao || x.quem;
    if (x.quem) {
      var titulo = String(x.descricao || '').split(' / ')[0];
      d = titulo && normalizar(titulo) !== normalizar(x.quem) ? titulo + ' - ' + x.quem : x.quem;
    }
    return [dataHoraCurta(x.dataMs), reaisDe(x.valor), d + (x.parcela ? ' (' + x.parcela + ')' : ''), x.categoria || '(sem categoria)', x.meio];
  });
  while (linhas.length < RECENTES_MAX) linhas.push(['', '', '', '', '']);
  return linhas;
}

/** Linhas do Painel: [rótulo, valor]. Valores em reais (número) ou texto. */
function montarPainel(movs, aj, estado, usados, agora) {
  var linhas = [['Avisos Itaú', 'Atualizado em ' + dataHoraCurta(agora)]];
  var saldos = saldosPorMeio(movs, agora);
  var ultima = estado.conferencias[estado.conferencias.length - 1];
  linhas.push(['', '']);
  linhas.push(['Saldo da conta (calculado)', estado.ponto ? reaisDe(saldos[MEIO_CONTA] || 0) : 'faça a 1ª conferência']);
  if (ultima) {
    var dias = Math.floor((agora - ultima.dataMs) / DIA_MS);
    linhas.push(['Última conferência', dataCurta(ultima.dataMs) + ' (há ' + dias + ' dia' + (dias === 1 ? '' : 's') + ')' +
      (dias > DIAS_CONFERENCIA_ATRASADA ? ' ATRASADA' : '')]);
  } else {
    linhas.push(['Última conferência', 'nenhuma ainda']);
  }
  linhas.push(['No limite desde', estado.limiteDesde ? dataHoraCurta(estado.limiteDesde) : 'não está no limite']);
  if (aj.diasSemJuros > 0) linhas.push(['Dias sem juros usados no mês', usados + ' de ' + aj.diasSemJuros]);
  aj.cofrinhos.forEach(function (c) { linhas.push([PREFIXO_COFRINHO + c, reaisDe(saldos[PREFIXO_COFRINHO + c] || 0)]); });
  aj.cartoes.forEach(function (c) {
    var meio = PREFIXO_CARTAO + c.nome;
    var todasLinhas = saldosPorMeio(movs);
    var futuras = 0;
    movs.forEach(function (x) { if (x.meio === meio && x.parcela && x.situacao === SITUACAO.OK && x.dataMs > agora) futuras += -x.valor; });
    linhas.push([meio + ': dívida total', reaisDe(-(todasLinhas[meio] || 0))]);
    linhas.push([meio + ': parcelas futuras', reaisDe(futuras)]);
  });
  var pend = movs.filter(precisaClassificar);
  linhas.push(['A classificar', pend.length + ' (' + reaisTexto(pend.reduce(function (s, x) { return s + Math.abs(x.valor); }, 0)) + ')']);
  var meses = mesesFinanceiros(movs, aj, agora);
  meses.forEach(function (mes, i) {
    var s = somarMes(movs, mes, aj);
    linhas.push(['', '']);
    linhas.push([(i === 0 ? 'Mês atual ' : 'Mês anterior ') + mes, '']);
    linhas.push(['Entradas', reaisDe(s.entradas)]);
    linhas.push(['Saídas', reaisDe(s.totalSaidas)]);
    aj.categoriasSaida.forEach(function (c) { if (s.saidas[c]) linhas.push(['  ' + c, reaisDe(s.saidas[c])]); });
    if (s.semCategoria) linhas.push(['Ainda sem categoria', reaisDe(s.semCategoria)]);
    if (s.naoExplicado) linhas.push(['Diferenças não explicadas', reaisDe(s.naoExplicado)]);
  });
  return linhas;
}

/* ---------- Fila de avisos para a planilha (gravada pelo doPost junto com os IDs) ---------- */

var FILA_BALDES = 30;
var BYTES_MAX_FILA = 8500;

/** O que a planilha precisa de um aviso, já mascarado. Aviso de segurança entra sem o conteúdo. */
function entradaDaFila(aviso) {
  var seg = ehAvisoDeSeguranca(aviso.titulo, aviso.texto);
  return {
    i: aviso.id, h: aviso.hora_itau,
    t: seg ? TEXTO_OMITIDO : umaLinha(mascarar(aviso.titulo)).substr(0, 200),
    x: seg ? TEXTO_OMITIDO : umaLinha(mascarar(aviso.texto)).substr(0, 800)
  };
}

function bytesDe(v) { return unescape(encodeURIComponent(JSON.stringify(v))).length; }

/** Põe a entrada no primeiro balde com espaço. Devolve o número do balde, ou -1 se a fila está cheia. */
function colocarNaFila(baldes, entrada, maximo) {
  for (var k = 0; k < (maximo || FILA_BALDES); k++) {
    var b = baldes[k] || (baldes[k] = []);
    if (bytesDe(b.concat([entrada])) <= BYTES_MAX_FILA) { b.push(entrada); return k; }
  }
  return -1;
}

/** Tira da fila as entradas processadas. Devolve os números dos baldes que mudaram. */
function tirarDaFila(baldes, ids) {
  var fora = {};
  (ids || []).forEach(function (i) { fora[i] = true; });
  var mudaram = [];
  baldes.forEach(function (b, k) {
    var resto = (b || []).filter(function (e) { return !fora[e.i]; });
    if (resto.length !== (b || []).length) { baldes[k] = resto; mudaram.push(k); }
  });
  return mudaram;
}

/** Quanto da fila está ocupado, de 0 a 100. */
function ocupacaoDaFila(baldes) {
  var usado = 0;
  baldes.forEach(function (b) { if (b && b.length) usado += bytesDe(b); });
  return Math.round(usado * 100 / (FILA_BALDES * BYTES_MAX_FILA));
}

/* ---------- Escolhas do app esperando a passada (script 0.10.0) ---------- */

var ESCOLHAS_BALDES = 4; // cabem mais de 300 escolhas; as Propriedades têm limite no total
var DIAS_ESPERANDO_ESCOLHA = 2;

/** Uma escolha do app como fica guardada: i ID curto, c categoria, r reembolso de, s sinal, l lançamento à mão, t minuto em que chegou, n a vez. */
function entradaDeEscolha(e, agora) {
  var x = { i: chaveCurta(e.id), c: e.categoria, r: e.reembolso_de, s: e.sinal, t: Math.floor(agora / 60000), n: e.vez };
  if (e.lancar) x.l = { v: e.lancar.centavos, h: e.lancar.hora, d: umaLinha(mascarar(e.lancar.descricao)) };
  if (e.lancar && e.lancar.origem) x.l.o = e.lancar.origem;
  return x;
}

/**
 * Junta as escolhas recebidas às que esperam (a mais nova do mesmo aviso fica, chegue na ordem que chegar). Devolve os baldes que mudaram,
 * ou null se não couber (nada foi mudado em definitivo: quem chama descarta os baldes).
 */
function juntarEscolhas(baldes, novas) {
  var mudaram = {}, esperando = {};
  baldes.forEach(function (b) { (b || []).forEach(function (e) { esperando[e.i] = e.n || 0; }); });
  novas = novas.filter(function (e) { return !((e.n || 0) < esperando[e.i]); });
  tirarDaFila(baldes, novas.map(function (e) { return e.i; })).forEach(function (k) { mudaram[k] = true; });
  for (var n = 0; n < novas.length; n++) {
    var k = colocarNaFila(baldes, novas[n], ESCOLHAS_BALDES);
    if (k < 0) return null;
    mudaram[k] = true;
  }
  return Object.keys(mudaram).map(Number);
}

/** O nome como está em Ajustes, sem ligar para acento e maiúscula ("mercado" do app é o "Mercado" da planilha). */
function nomeNaPlanilha(nome, aj) {
  if (!nome) return '';
  var todas = aj.categoriasSaida.concat(aj.categoriasEntrada);
  return todas.filter(function (c) { return c === nome; })[0] || todas.filter(function (c) { return mesmoNome(c, nome); })[0] || nome;
}

/**
 * Acrescenta a Ajustes as categorias que o app usa e a planilha não tem (nunca tira nem renomeia).
 * Muda aj e devolve as células a gravar: [{ nome, coluna, linha }].
 */
function categoriasDoApp(aj, nomes) {
  if (!nomes) return [];
  var celulas = [];
  function juntar(lista, nomesNovos, titulo, usadas) {
    nomesNovos.forEach(function (n) {
      if (lista.some(function (c) { return mesmoNome(c, n); })) return;
      lista.push(n);
      if (titulo in aj._cab) celulas.push({ nome: n, coluna: aj._cab[titulo] + 1, linha: ++usadas });
    });
  }
  juntar(aj.categoriasSaida, nomes, AJ_COLUNAS.saida, aj.ultimaLinhaSaida);
  juntar(aj.categoriasEntrada, CATEGORIAS_ENTRADA_PADRAO, AJ_COLUNAS.entrada, aj.ultimaLinhaEntrada);
  return celulas;
}

/* ---------- E-mail semanal ---------- */

/** [ITAU-SEMANA]: lembrete da conferência, itens a classificar e, na 1ª semana do mês, o extrato OFX. */
function montarEmailSemana(estado, link, agora) {
  var e = estado || estadoNovo();
  var ultima = e.conferencias && e.conferencias[e.conferencias.length - 1];
  var dias = ultima ? Math.floor((agora - ultima.dataMs) / DIA_MS) : -1;
  var pend = e.pendentes || { n: 0, soma: 0 };
  var linhas = [
    'tipo: semana',
    'hora: ' + horaBrasilIso(agora),
    'a_classificar: ' + pend.n + (pend.n ? ' (' + reaisTexto(pend.soma) + ')' : ''),
    'ultima_conferencia: ' + (ultima ? dataCurta(ultima.dataMs) + ' (há ' + dias + ' dias)' : 'nenhuma'),
    'no_limite_desde: ' + (e.limiteDesde ? horaBrasilIso(e.limiteDesde) : 'não está no limite'),
    '',
    'Conferência da semana: abra a planilha, aba Conferência, digite o saldo da conta e dos cofrinhos que mudaram ' +
      '(no app do Itaú) e marque "' + TEXTO_CONCLUIR + '".'
  ];
  if (pend.n) linhas.push('Itens a classificar: escolha a categoria de cada um na lista da mesma aba.');
  if (partesBrasil(agora).d <= 7) {
    linhas.push('Primeira semana do mês: no site do Itaú (no computador), exporte o extrato do mês passado em OFX, ' +
      'abra o arquivo no Bloco de Notas, copie tudo e cole na célula A2 da aba Importar.');
  }
  linhas.push('', 'Planilha: ' + link);
  return {
    assunto: '[ITAU-SEMANA] ' + horaBrasilCurta(agora) + ' conferência da semana' + (pend.n ? ', ' + pend.n + ' a classificar' : ''),
    corpo: linhas.join('\r\n') + '\r\n'
  };
}

if (typeof module !== 'undefined') {
  module.exports = {
    FILA_BALDES: FILA_BALDES, BYTES_MAX_FILA: BYTES_MAX_FILA, entradaDaFila: entradaDaFila, colocarNaFila: colocarNaFila,
    ESCOLHAS_BALDES: ESCOLHAS_BALDES, entradaDeEscolha: entradaDeEscolha, juntarEscolhas: juntarEscolhas,
    tirarDaFila: tirarDaFila, ocupacaoDaFila: ocupacaoDaFila, montarEmailSemana: montarEmailSemana, reaisTexto: reaisTexto,
    ABA: ABA, COLUNAS_MOV: COLUNAS_MOV, COLUNAS_LISTA: COLUNAS_LISTA, LISTA_MAX: LISTA_MAX, ITEM_CONTA: ITEM_CONTA,
    SUFIXO_LIMITE: SUFIXO_LIMITE, TEXTO_CONCLUIR: TEXTO_CONCLUIR, AJ_COLUNAS: AJ_COLUNAS, AJ_SALARIO: AJ_SALARIO,
    AJ_DIAS_SEM_JUROS: AJ_DIAS_SEM_JUROS, AJ_RENDIMENTO: AJ_RENDIMENTO, SISTEMA_LINHAS: SISTEMA_LINHAS,
    valoresIniciais: valoresIniciais, LINHA_CAB_LISTA: LINHA_CAB_LISTA, LINHA_CONCLUIR: LINHA_CONCLUIR,
    serialDeMs: serialDeMs, msDeSerial: msDeSerial, centavosDe: centavosDe, letraColuna: letraColuna, faixa: faixa,
    lerMovimentos: lerMovimentos, linhaDeMovimento: linhaDeMovimento, lerAjustes: lerAjustes, lerConferencia: lerConferencia,
    textoImportar: textoImportar, estadoNovo: estadoNovo, diasNoLimite: diasNoLimite, passadaPura: passadaPura,
    itensDaConferencia: itensDaConferencia, somarMes: somarMes, montarPainel: montarPainel, opcoesDeCategoria: opcoesDeCategoria,
    ABAS_CELULAR: ABAS_CELULAR, abaEhDoScript: abaEhDoScript, mesesFinanceiros: mesesFinanceiros, RECENTES_MAX: RECENTES_MAX, COLUNAS_RECENTES: COLUNAS_RECENTES, LANCAR_ROTULOS: LANCAR_ROTULOS,
    MEIO_DINHEIRO: MEIO_DINHEIRO, lerLancar: lerLancar, lancarManual: lancarManual, centavosDigitados: centavosDigitados,
    opcoesDeLancar: opcoesDeLancar, meiosDeLancar: meiosDeLancar, montarResumo: montarResumo, montarMeses: montarMeses, textoDoResumoApp: textoDoResumoApp, montarRecentes: montarRecentes
  };
}
