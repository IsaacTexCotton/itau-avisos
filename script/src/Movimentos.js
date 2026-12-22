/**
 * Regras da planilha (script 0.5.0): de aviso a movimento, mês financeiro, parcelas, conferência e classificação.
 * Funções puras, testadas no computador (npm test). Valores em centavos (inteiros, com sinal: negativo = saiu do
 * meio); datas em milissegundos. A parte que fala com o Google fica em Planilha.js.
 */
if (typeof module !== 'undefined') Object.assign(globalThis, require('./Regras.js'));

var TIPO = {
  SAIDA: 'Saída', ENTRADA: 'Entrada', PASSAGEM: 'Passagem', INICIAL: 'Inicial',
  NAO_EXPLICADO: 'Não explicado', DESCONHECIDO: '?'
};
var SITUACAO = {
  OK: 'OK', HISTORICO: 'Histórico', REPETIDO: 'Possível repetido', CANCELADA: 'Cancelada',
  DETALHE: 'Detalhe', IGNORADO: 'Ignorado'
};
var FONTE = { AVISO: 'Aviso', EXTRATO: 'Extrato', CONFERENCIA: 'Conferência', MANUAL: 'Manual' };
var MEIO_CONTA = 'Conta';
var MEIO_FORA = 'Fora (outra conta minha)';
var PREFIXO_CARTAO = 'Cartão ';
var PREFIXO_COFRINHO = 'Cofrinho ';

var CAT_PASSAGEM = 'É meu (passagem)';
var CAT_IGNORAR = 'Ignorar (não é movimento)';
var CAT_REEMBOLSO = 'Reembolso';
var CAT_RENDIMENTO = 'Rendimento';
var CAT_SALARIO = 'Salário';
var CATEGORIAS_SAIDA_PADRAO = ['Mercado', 'Restaurante', 'Transporte', 'Casa', 'Saúde', 'Lazer', 'Assinaturas', 'Compras', 'Outros'];
var CATEGORIAS_ENTRADA_PADRAO = ['Salário', 'Reembolso', 'Outras entradas', 'Rendimento'];

var DIA_MS = 86400000;
var DIAS_ESTORNO = 90;

/* ---------- Apoio ---------- */

/** Minúsculas e sem acento, para comparar textos. */
function normalizar(t) {
  return String(t || '').normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase().replace(/\s+/g, ' ').trim();
}

var RE_VALOR_CENTAVOS = /R\$\s?(\d{1,3}(?:\.\d{3})+|\d+)(?:,(\d{1,2}))?/;

/** Primeiro valor "R$ 1.234,56" do texto, em centavos, e onde ele termina. null se não houver. */
function primeiroValor(texto) {
  var m = RE_VALOR_CENTAVOS.exec(String(texto || ''));
  if (!m) return null;
  var reais = Number(m[1].replace(/\./g, ''));
  var cent = m[2] ? Number(m[2].length === 1 ? m[2] + '0' : m[2]) : 0;
  return { centavos: reais * 100 + cent, fim: m.index + m[0].length, inicio: m.index };
}

/** Nome logo depois de "para"/"de" (ou outra preposição), até a vírgula, o ponto final ou o documento. */
function nomeDepois(texto, preposicoes) {
  var re = new RegExp('^\\s*(?:' + preposicoes.join('|') + ')\\s+(.+?)(?=\\s*,|\\s+-\\s|\\s+(?:cpf|cnpj|chave)\\b|\\.\\s|\\.$|$)', 'i');
  var m = re.exec(String(texto || ''));
  if (!m) return '';
  return m[1].replace(/\s+/g, ' ').trim();
}

/** Tira CPF e CNPJ (com ou sem máscara) e números longos de um nome ou descrição. */
function limparDocumento(t) {
  return mascarar(String(t || ''))
    .replace(/\b\d{2}\.?\d{3}\.?\d{3}\/?\d{4}-?\d{2}\b/g, '****')
    .replace(/[*\d]{2,3}\.[*\d]{3}\.[*\d]{3}\/[*\d]{4}-[*\d]{2}/g, '****')
    .replace(/\d{6,}/g, '****');
}

function mesmoNome(a, b) { return normalizar(a) !== '' && normalizar(a) === normalizar(b); }

function ehMeuNome(nome, ajustes) {
  return (ajustes && ajustes.meusNomes || []).some(function (n) { return mesmoNome(n, nome); });
}

/** Partes da data em Brasília (y, m de 1 a 12, d) de um instante em ms. */
function partesBrasil(ms) {
  var iso = horaBrasilIso(ms);
  return { y: Number(iso.substr(0, 4)), m: Number(iso.substr(5, 2)), d: Number(iso.substr(8, 2)) };
}

function diasNoMes(y, m) { return new Date(Date.UTC(y, m, 0)).getUTCDate(); }

/** Meio-dia em Brasília do dia (y, m, d), com mês podendo passar de 12 e dia limitado ao fim do mês. */
function meioDiaBrasil(y, m, d) {
  var yy = y + Math.floor((m - 1) / 12);
  var mm = ((m - 1) % 12 + 12) % 12 + 1;
  var dd = Math.min(d, diasNoMes(yy, mm));
  return Date.UTC(yy, mm - 1, dd, 15, 0, 0);
}

function textoDia(p) { return p.y + '-' + dois(p.m) + '-' + dois(p.d); }

function movimento(campos) {
  return Object.assign({
    id: '', dataMs: 0, tipo: TIPO.SAIDA, meio: MEIO_CONTA, valor: 0, categoria: '', reembolsoDe: '', quem: '',
    motivo: '', descricao: '', fonte: FONTE.AVISO, situacao: SITUACAO.OK, parcela: '', ligadoA: '', idExtrato: ''
  }, campos);
}

/* ---------- Cartões ---------- */

/** Cartão de Ajustes que tem este apelido (#xxxx ou ****), ou null. */
function cartaoDoApelido(apelido, ajustes) {
  var lista = ajustes && ajustes.cartoes || [];
  for (var i = 0; i < lista.length; i++) {
    if ((lista[i].apelidos || []).indexOf(apelido) >= 0) return lista[i];
  }
  return null;
}

function meioDoCartao(apelido, ajustes) {
  var c = cartaoDoApelido(apelido, ajustes);
  return { meio: PREFIXO_CARTAO + (c ? c.nome : apelido), cartao: c, novo: !c };
}

// As mesmas palavras da máscara do final do cartão (RE_FINAL_CARTAO em Regras.js): todas deixam "#xxxx" ou "****".
var RE_APELIDO = /\b(?:final|terminad[oa] em|termina[çc][ãa]o|cart[ãa]o)\s*:?\s*(#[0-9a-f]{4}|\*{4})/i;

/* ---------- De aviso a movimento (tarefa 2) ---------- */

/**
 * Lê um aviso (título e texto já mascarados) e diz o que ele vira na planilha.
 * Devolve { movimentos: [...], limite: bool, apelidoNovo: '#xxxx' ou '', estorno: bool }.
 * Formatos confirmados: Pix enviado e entrada no Limite da Conta. Os outros são provisórios até chegarem exemplos.
 */
function lerAviso(aviso, ajustes) {
  var vazio = { movimentos: [], limite: false, apelidoNovo: '', estorno: false };
  var titulo = String(aviso.titulo || ''), texto = String(aviso.texto || '');
  if (ehAvisoDeSeguranca(titulo, texto)) return vazio;
  var junto = titulo + ' / ' + texto;
  var n = normalizar(junto);
  var id = chaveCurta(aviso.id);
  var dataMs = Date.parse(aviso.hora_itau);
  var descricao = umaLinha(limparDocumento(junto)).substr(0, 300);
  var base = { id: id, dataMs: dataMs, descricao: descricao, fonte: FONTE.AVISO };

  if (/entrou no limite da conta/.test(n)) return Object.assign({}, vazio, { limite: true });
  if (/\b(negad[ao]|recusad[ao]|nao (foi )?aprovad[ao]|nao autorizad[ao])\b/.test(n)) return vazio;

  var v = primeiroValor(texto) || primeiroValor(titulo);
  if (!v || v.centavos === 0) return vazio;
  var depois = (primeiroValor(texto) ? texto : titulo).substr(v.fim);

  if (/(voce enviou|pix enviado|transferencia enviada|voce transferiu)/.test(n)) {
    var para = limparDocumento(nomeDepois(depois, ['para']));
    if (ehMeuNome(para, ajustes)) return Object.assign({}, vazio, { movimentos: parDePassagem(base, MEIO_CONTA, MEIO_FORA, v.centavos, para) });
    return Object.assign({}, vazio, { movimentos: [movimento(Object.assign({}, base, { tipo: TIPO.SAIDA, meio: MEIO_CONTA, valor: -v.centavos, quem: para }))] });
  }

  if (/(voce recebeu|pix recebido|recebeu um pix|transferencia recebida)/.test(n)) {
    var de = limparDocumento(nomeDepois(depois, ['de', 'do', 'da']));
    if (ehMeuNome(de, ajustes)) return Object.assign({}, vazio, { movimentos: parDePassagem(base, MEIO_FORA, MEIO_CONTA, v.centavos, de) });
    return Object.assign({}, vazio, { movimentos: [movimento(Object.assign({}, base, { tipo: TIPO.ENTRADA, meio: MEIO_CONTA, valor: v.centavos, quem: de }))] });
  }

  var ap = RE_APELIDO.exec(texto) || RE_APELIDO.exec(titulo);
  var apelido = ap ? ap[1].toLowerCase() : '';
  var cartao = apelido ? meioDoCartao(apelido, ajustes) : null;
  var loja = limparDocumento((/,?\s+em\s+([^,]+?)\.?\s*$/i.exec(texto) || [])[1] || '');

  if (cartao && /estorn/.test(n)) {
    return {
      movimentos: [movimento(Object.assign({}, base, { tipo: TIPO.ENTRADA, meio: cartao.meio, valor: v.centavos, quem: loja }))],
      limite: false, apelidoNovo: cartao.novo ? apelido : '', estorno: true
    };
  }

  if (cartao && /\bcompra\b/.test(n)) {
    var px = /\b(\d{1,2})\s*x\b/.exec(n);
    var qtd = px ? Number(px[1]) : 1;
    var compra = Object.assign({}, base, { meio: cartao.meio, quem: loja });
    var movs;
    if (qtd >= 2) {
      var onde = junto.search(/\b\d{1,2}\s*x\s*de\s*R\$/i);
      var deCada = onde >= 0 ? primeiroValor(junto.substr(onde)) : null;
      var total = deCada ? deCada.centavos * qtd : v.centavos;
      movs = parcelar(compra, total, qtd, cartao.cartao);
    } else {
      movs = [movimento(Object.assign({}, compra, { tipo: TIPO.SAIDA, valor: -v.centavos }))];
    }
    return { movimentos: movs, limite: false, apelidoNovo: cartao.novo ? apelido : '', estorno: false };
  }

  // Aviso com valor que nenhuma regra reconhece: vai para a lista A classificar, sem sinal (o Isaac escolhe).
  return Object.assign({}, vazio, {
    movimentos: [movimento(Object.assign({}, base, {
      tipo: TIPO.DESCONHECIDO, meio: cartao ? cartao.meio : MEIO_CONTA, valor: v.centavos
    }))],
    apelidoNovo: cartao && cartao.novo ? apelido : ''
  });
}

/** Duas linhas de passagem ligadas: sai de "de", entra em "para". */
function parDePassagem(base, de, para, centavos, quem) {
  var a = movimento(Object.assign({}, base, { tipo: TIPO.PASSAGEM, meio: de, valor: -centavos, quem: quem, categoria: CAT_PASSAGEM }));
  var b = movimento(Object.assign({}, base, { id: base.id + ':p', tipo: TIPO.PASSAGEM, meio: para, valor: centavos, quem: quem, categoria: CAT_PASSAGEM, ligadoA: base.id }));
  a.ligadoA = b.id;
  return [a, b];
}

/* ---------- Parcelas (tarefa 3) ---------- */

/**
 * Data da parcela k (1 = primeira) de uma compra no cartão: o vencimento da fatura onde ela cai.
 * O dia de fechamento decide a fatura; o de vencimento dá a data. Sem os dois dias em Ajustes, usa o mesmo dia
 * da compra, k meses depois (aproximação, avisada em Ajustes).
 */
function dataDaParcela(compraMs, k, cartao) {
  var p = partesBrasil(compraMs);
  var fech = cartao && Number(cartao.fechamento), venc = cartao && Number(cartao.vencimento);
  if (!(fech >= 1 && fech <= 31 && venc >= 1 && venc <= 31)) return meioDiaBrasil(p.y, p.m + k, p.d);
  var mesFech = p.d <= fech ? p.m : p.m + 1;
  var mesVenc = venc > fech ? mesFech : mesFech + 1;
  return meioDiaBrasil(p.y, mesVenc + k - 1, venc);
}

function dataCurta(ms) { var p = partesBrasil(ms); return dois(p.d) + '/' + dois(p.m) + '/' + p.y; }

/**
 * Data que vale para saldo e conferência: numa parcela, a da compra (o limite usado do cartão já inclui as
 * parcelas futuras); nas outras linhas, a própria data.
 */
function dataEfetiva(x) {
  var m = /de (\d{2})\/(\d{2})\/(\d{4})$/.exec(String(x.parcela || ''));
  return m ? meioDiaBrasil(Number(m[3]), Number(m[2]), Number(m[1])) : x.dataMs;
}

/** Divide o total em qtd parcelas (a última leva a sobra dos centavos), cada uma na data da sua fatura. */
function parcelar(compra, totalCentavos, qtd, cartao) {
  var cada = Math.floor(totalCentavos / qtd);
  var lista = [];
  for (var k = 1; k <= qtd; k++) {
    var valor = k === qtd ? totalCentavos - cada * (qtd - 1) : cada;
    lista.push(movimento(Object.assign({}, compra, {
      id: k === 1 ? compra.id : compra.id + ':' + k,
      dataMs: dataDaParcela(compra.dataMs, k, cartao),
      tipo: TIPO.SAIDA, valor: -valor, parcela: k + '/' + qtd + ' de ' + dataCurta(compra.dataMs),
      ligadoA: k === 1 ? '' : compra.id
    })));
  }
  return lista;
}

/* ---------- Mês financeiro (tarefa 3, opcional 3) ---------- */

/**
 * Início do mês financeiro (y, m), como 'AAAA-MM-DD', pelo "Dia do salário" de Ajustes (limitado ao fim do mês).
 * Só vale antes do primeiro Salário classificado (ADR 0001). Sem dia: dia 1.
 */
function inicioDoMes(y, m, diaSalario) {
  var dia = Number(diaSalario) >= 1 && Number(diaSalario) <= 31 ? Number(diaSalario) : 1;
  return textoDia(partesBrasil(meioDiaBrasil(y, m, dia)));
}

/** Dias mínimos entre dois Salários para o segundo abrir um mês novo (um acerto ou erro de classificação não abre). */
var DIAS_ENTRE_SALARIOS = 20;
var DIAS_SEM_SALARIO_AVISO = 40;

function diasEntre(a, b) {
  var da = a.split('-'), db = b.split('-');
  return Math.round((Date.UTC(+da[0], +da[1] - 1, +da[2]) - Date.UTC(+db[0], +db[1] - 1, +db[2])) / DIA_MS);
}

/** Datas 'AAAA-MM-DD' que abrem um mês: os Salários em ordem, sem repetidos e sem os que caem a menos de 20 dias do anterior. */
function iniciosDeMes(diasDeSalario) {
  var ordenados = (diasDeSalario || []).slice().sort();
  var inicios = [];
  ordenados.forEach(function (d) {
    if (!inicios.length || diasEntre(d, inicios[inicios.length - 1]) >= DIAS_ENTRE_SALARIOS) inicios.push(d);
  });
  return inicios;
}

function proximoMes(mes) {
  var y = Number(mes.substr(0, 4)), m = Number(mes.substr(5, 2));
  return m === 12 ? (y + 1) + '-01' : y + '-' + dois(m + 1);
}

function mesAnterior(mes) {
  var y = Number(mes.substr(0, 4)), m = Number(mes.substr(5, 2));
  return m === 1 ? (y - 1) + '-12' : y + '-' + dois(m - 1);
}

/** Os ciclos de Salário: [{ inicio: 'AAAA-MM-DD', mes: 'AAAA-MM' }]. O rótulo é o ano-mês do início; se repetir, usa o mês seguinte. */
function ciclosDeSalario(diasDeSalario) {
  var ciclos = [];
  iniciosDeMes(diasDeSalario).forEach(function (d, i) {
    var mes = d.substr(0, 7);
    if (i > 0 && mes <= ciclos[i - 1].mes) mes = proximoMes(ciclos[i - 1].mes);
    ciclos.push({ inicio: d, mes: mes });
  });
  return ciclos;
}

/** Posição do ciclo que contém o dia 'AAAA-MM-DD', ou -1 se o dia é anterior ao primeiro Salário. */
function posicaoDoCiclo(dia, ciclos) {
  var pos = -1;
  ciclos.forEach(function (c, i) { if (c.inicio <= dia) pos = i; });
  return pos;
}

/**
 * Mês financeiro ('AAAA-MM') de um instante: o ciclo do Salário em vigor (ADR 0001). Antes do primeiro Salário, ou sem nenhum,
 * vale o dia de Ajustes (e o mês do calendário se ele estiver vazio). diasDeSalario: datas 'AAAA-MM-DD' das linhas de Salário.
 */
function mesFinanceiro(ms, diaSalario, diasDeSalario) {
  var p = partesBrasil(ms);
  var dia = textoDia(p);
  var ciclos = ciclosDeSalario(diasDeSalario);
  var pos = posicaoDoCiclo(dia, ciclos);
  if (pos >= 0) return ciclos[pos].mes;
  var prox = { y: p.m === 12 ? p.y + 1 : p.y, m: p.m === 12 ? 1 : p.m + 1 };
  var ant = { y: p.m === 1 ? p.y - 1 : p.y, m: p.m === 1 ? 12 : p.m - 1 };
  var mes;
  if (dia >= inicioDoMes(prox.y, prox.m, diaSalario)) mes = prox.y + '-' + dois(prox.m);
  else if (dia >= inicioDoMes(p.y, p.m, diaSalario)) mes = p.y + '-' + dois(p.m);
  else mes = ant.y + '-' + dois(ant.m);
  // Os dias antes do primeiro Salário são o período anterior a ele: nunca ganham o rótulo do primeiro ciclo.
  if (ciclos.length && mes >= ciclos[0].mes) mes = mesAnterior(ciclos[0].mes);
  return mes;
}

/**
 * Mês financeiro de uma linha. Igual a mesFinanceiro, menos para o que ainda vai vencer (parcela com data depois de hoje): o próximo
 * Salário é esperado um mês depois do último, e o que vence dele em diante já é dos meses seguintes. Sem isso, o ciclo em aberto
 * juntaria todas as parcelas futuras. Quando o dia chega e o Salário não caiu, a linha volta ao mês em aberto (ADR 0001).
 */
function mesDaLinha(ms, diaSalario, diasDeSalario, agora) {
  var mes = mesFinanceiro(ms, diaSalario, diasDeSalario);
  var dia = textoDia(partesBrasil(ms));
  var ultimo = ciclosDeSalario(diasDeSalario).pop();
  if (!ultimo || dia <= textoDia(partesBrasil(agora)) || dia < ultimo.inicio) return mes;
  var i = ultimo.inicio.split('-');
  for (var k = 1; textoDia(partesBrasil(meioDiaBrasil(Number(i[0]), Number(i[1]) + k, Number(i[2])))) <= dia; k++) mes = proximoMes(mes);
  return mes;
}

/** Datas 'AAAA-MM-DD' das linhas de Salário que contam (OK ou Histórico; as canceladas e ignoradas não). */
function diasDeSalario(movs) {
  return movs.filter(function (x) {
    return x.categoria === CAT_SALARIO && (x.situacao === SITUACAO.OK || x.situacao === SITUACAO.HISTORICO) && x.dataMs;
  }).map(function (x) { return textoDia(partesBrasil(x.dataMs)); });
}

/**
 * Dias desde o Salário mais recente, só quando passam de 40 (o Salário do mês provavelmente ficou sem classificar).
 * Sem nenhum Salário classificado não há de onde contar: devolve null (vale o dia de Ajustes).
 */
function diasSemSalario(movs, agora) {
  var dias = diasDeSalario(movs).sort();
  if (!dias.length) return null;
  var n = diasEntre(textoDia(partesBrasil(agora)), dias[dias.length - 1]);
  return n > DIAS_SEM_SALARIO_AVISO ? n : null;
}

/* ---------- Saldos ---------- */

/** Linhas que entram nos saldos: OK (e as que ainda esperam ser classificadas), desde o ponto de partida. */
function contaNoSaldo(x) { return x.situacao === SITUACAO.OK; }

/** Soma por meio, em centavos, das linhas que contam, até a data (inclusive). Sem data: todas. */
function saldosPorMeio(movs, ateMs) {
  var s = {};
  movs.forEach(function (x) {
    if (!contaNoSaldo(x) || !x.meio) return;
    if (typeof ateMs === 'number' && dataEfetiva(x) > ateMs) return;
    s[x.meio] = (s[x.meio] || 0) + x.valor;
  });
  return s;
}

/* ---------- Conferência (tarefa 4) ---------- */

/**
 * Fecha uma conferência. Entrada:
 *   dataMs, primeira (bool), diasDesdeAnterior,
 *   informado: { conta: centavos, cofrinhos: { nome: centavos }, cartoes: { nome: centavos do limite usado } },
 *   calculado: saldos por meio (saldosPorMeio), tetoPermilSemana (rendimento máximo por semana, em milésimos).
 * Devolve { movimentos, sairDoLimite, erro }. A soma das linhas de cada meio informado passa a ser o informado.
 */
function fecharConferencia(e) {
  if (typeof e.informado.conta !== 'number') return { erro: 'Falta o saldo da conta.', movimentos: [] };
  var idBase = 'cf:' + e.dataMs;
  var lista = [];
  var cof = e.informado.cofrinhos || {}, car = e.informado.cartoes || {};
  var calc = e.calculado || {};
  function linha(meio, tipo, valor, extra) {
    lista.push(movimento(Object.assign({
      id: idBase + ':' + lista.length, dataMs: e.dataMs, tipo: tipo, meio: meio, valor: valor, fonte: FONTE.CONFERENCIA
    }, extra || {})));
    return lista[lista.length - 1];
  }

  if (e.primeira) {
    linha(MEIO_CONTA, TIPO.INICIAL, e.informado.conta, { quem: 'Saldo inicial' });
    Object.keys(cof).forEach(function (c) { linha(PREFIXO_COFRINHO + c, TIPO.INICIAL, cof[c], { quem: 'Saldo inicial' }); });
    Object.keys(car).forEach(function (c) { linha(PREFIXO_CARTAO + c, TIPO.INICIAL, -car[c], { quem: 'Saldo inicial' }); });
    return { movimentos: lista, sairDoLimite: e.informado.conta >= 0 };
  }

  var ajConta = e.informado.conta - (calc[MEIO_CONTA] || 0);
  var nomes = Object.keys(cof);
  var variacao = {}, somaVar = 0;
  nomes.forEach(function (c) { variacao[c] = cof[c] - (calc[PREFIXO_COFRINHO + c] || 0); somaVar += variacao[c]; });
  var D = ajConta + somaVar;

  // Rendimento: só nos cofrinhos que mudaram e já tinham saldo, até o teto proporcional aos dias.
  var semanas = Math.max(1, (e.diasDesdeAnterior || 7) / 7);
  var elegiveis = nomes.filter(function (c) { return variacao[c] !== 0 && (calc[PREFIXO_COFRINHO + c] || 0) > 0; });
  var base = 0;
  elegiveis.forEach(function (c) { base += calc[PREFIXO_COFRINHO + c]; });
  var teto = Math.floor(base * (e.tetoPermilSemana || 0) / 1000 * semanas);
  var rend = {};
  if (D > 0 && D <= teto && elegiveis.length) {
    var resto = D;
    var maior = elegiveis.slice().sort(function (a, b) { return calc[PREFIXO_COFRINHO + b] - calc[PREFIXO_COFRINHO + a]; })[0];
    elegiveis.forEach(function (c) {
      rend[c] = Math.floor(D * calc[PREFIXO_COFRINHO + c] / base);
      resto -= rend[c];
    });
    rend[maior] += resto;
    D = 0;
  }
  nomes.forEach(function (c) {
    var r = rend[c] || 0;
    var passagem = variacao[c] - r;
    if (passagem !== 0) {
      var a = linha(MEIO_CONTA, TIPO.PASSAGEM, -passagem, { quem: PREFIXO_COFRINHO + c, categoria: CAT_PASSAGEM });
      var b = linha(PREFIXO_COFRINHO + c, TIPO.PASSAGEM, passagem, { quem: MEIO_CONTA, categoria: CAT_PASSAGEM, ligadoA: a.id });
      a.ligadoA = b.id;
    }
    if (r > 0) linha(PREFIXO_COFRINHO + c, TIPO.ENTRADA, r, { categoria: CAT_RENDIMENTO, quem: 'Rendimento' });
  });
  if (D !== 0) linha(MEIO_CONTA, TIPO.NAO_EXPLICADO, D, { id: idBase + ':ne:' + MEIO_CONTA, quem: 'Não explicado' });

  Object.keys(car).forEach(function (c) {
    var meio = PREFIXO_CARTAO + c;
    var dif = -car[c] - (calc[meio] || 0);
    if (dif !== 0) linha(meio, TIPO.NAO_EXPLICADO, dif, { id: idBase + ':ne:' + meio, quem: 'Não explicado' });
  });
  return { movimentos: lista, sairDoLimite: e.informado.conta >= 0 };
}

/**
 * Uma linha que chega com data já conferida (aviso atrasado, extrato) não pode mudar o saldo conferido.
 * conferencias: [{ dataMs, meios: [...] }] em ordem. Devolve o que fazer:
 *   { historico: true } se é de antes do ponto de partida;
 *   { ajustar: { id, valor } } para descontar do Não explicado ainda sem categoria daquela conferência;
 *   { criar: movimento } para compensar com um Não explicado novo; ou {} se a data ainda não foi conferida.
 */
function encaixarAtrasado(mov, conferencias, movsExistentes) {
  if (!conferencias || !conferencias.length || !contaNoSaldo(mov) || mov.valor === 0) return {};
  var quando = dataEfetiva(mov);
  if (quando < conferencias[0].dataMs) return { historico: true };
  var conf = null;
  for (var i = 0; i < conferencias.length; i++) {
    var c = conferencias[i];
    if (c.dataMs >= quando && (c.meios || []).indexOf(mov.meio) >= 0) { conf = c; break; }
  }
  if (!conf) return {};
  var idNe = 'cf:' + conf.dataMs + ':ne:' + mov.meio;
  var ne = (movsExistentes || []).filter(function (x) { return x.id === idNe && x.situacao === SITUACAO.OK && !x.categoria; })[0];
  if (ne) return { ajustar: { id: idNe, valor: ne.valor - mov.valor } };
  return {
    criar: movimento({
      id: 'cf:' + conf.dataMs + ':at:' + mov.id, dataMs: conf.dataMs, tipo: TIPO.NAO_EXPLICADO, meio: mov.meio,
      valor: -mov.valor, quem: 'Não explicado', fonte: FONTE.CONFERENCIA, ligadoA: mov.id,
      descricao: 'Compensa uma linha que chegou depois desta conferência'
    })
  };
}

/* ---------- Classificação (Conferência → Movimentos) ---------- */

/** Linhas que esperam o Isaac: sem categoria e de um tipo que precisa de categoria, ou possível repetido. */
function precisaClassificar(x) {
  if (x.situacao === SITUACAO.REPETIDO) return true;
  if (x.situacao !== SITUACAO.OK || x.categoria) return false;
  return x.tipo === TIPO.SAIDA || x.tipo === TIPO.ENTRADA || x.tipo === TIPO.NAO_EXPLICADO || x.tipo === TIPO.DESCONHECIDO;
}

/**
 * Aplica a escolha da lista A classificar. Devolve { linha: movimento atualizado, extra: movimento ou null }.
 * O sinal só é decidido pela categoria quando o aviso não dizia (tipo "?"); nos outros casos o valor não muda,
 * para o saldo conferido não mudar.
 */
function classificar(mov, escolha, ajustes) {
  var x = Object.assign({}, mov);
  var cat = escolha.categoria;
  x.motivo = escolha.motivo || x.motivo;
  if (x.situacao === SITUACAO.REPETIDO) x.situacao = SITUACAO.OK;
  if (cat === CAT_IGNORAR) { x.situacao = SITUACAO.IGNORADO; x.categoria = cat; return { linha: x, extra: null }; }
  var saida = (ajustes && ajustes.categoriasSaida || CATEGORIAS_SAIDA_PADRAO).indexOf(cat) >= 0;
  var entrada = (ajustes && ajustes.categoriasEntrada || CATEGORIAS_ENTRADA_PADRAO).indexOf(cat) >= 0;
  if (cat === CAT_PASSAGEM) {
    if (x.tipo === TIPO.DESCONHECIDO) x.valor = -Math.abs(x.valor);
    x.tipo = TIPO.PASSAGEM;
    x.categoria = cat;
    var par = movimento({
      id: x.id + ':p', dataMs: x.dataMs, tipo: TIPO.PASSAGEM, meio: MEIO_FORA, valor: -x.valor, quem: x.quem,
      categoria: cat, fonte: x.fonte, ligadoA: x.id, descricao: x.descricao
    });
    x.ligadoA = par.id;
    return { linha: x, extra: par };
  }
  if (!saida && !entrada) return { linha: mov, extra: null };
  if (x.tipo === TIPO.DESCONHECIDO) x.valor = saida ? -Math.abs(x.valor) : Math.abs(x.valor);
  if (x.tipo === TIPO.DESCONHECIDO || x.tipo === TIPO.NAO_EXPLICADO) x.tipo = x.valor < 0 ? TIPO.SAIDA : TIPO.ENTRADA;
  x.categoria = cat;
  x.reembolsoDe = cat === CAT_REEMBOLSO ? (escolha.reembolsoDe || '') : '';
  return { linha: x, extra: null };
}

/* ---------- Escolhas do app (script 0.10.0) ---------- */

/** Tira do ID o que marca parcela (":2") e par de passagem (":p"): o ID do aviso que gerou a linha. */
function idDoAviso(x) { return String(x.id).split(':')[0]; }

/**
 * A linha como estava antes de qualquer escolha, para uma escolha nova do app nunca depender da anterior.
 * sinal: o que o app leu no aviso ('nenhum' quando o aviso não dizia se entrou ou saiu). ponto: ms da primeira conferência (0 = nenhuma).
 */
function semEscolha(x, sinal, ponto) {
  var y = Object.assign({}, x, { categoria: '', reembolsoDe: '' });
  if (x.tipo === TIPO.PASSAGEM) {
    y.ligadoA = '';
    // Pix recebido de um dos "Meus nomes": a linha com o ID do aviso é o lado de fora; quem recebeu foi a conta.
    if (x.meio === MEIO_FORA) { y.meio = MEIO_CONTA; y.valor = -x.valor; }
  }
  if (x.situacao === SITUACAO.IGNORADO || x.situacao === SITUACAO.REPETIDO) {
    y.situacao = ponto && dataEfetiva(x) < ponto ? SITUACAO.HISTORICO : SITUACAO.OK;
  }
  // O app sabe se entrou ou saiu (leu no aviso, ou o Isaac disse); 'nenhum' deixa a categoria decidir.
  y.valor = sinal === 'saida' ? -Math.abs(x.valor) : Math.abs(x.valor);
  y.tipo = sinal === 'nenhum' ? TIPO.DESCONHECIDO : (sinal === 'saida' ? TIPO.SAIDA : TIPO.ENTRADA);
  return y;
}

/**
 * Aplica uma escolha do app às linhas de um aviso. escolha: { categoria ('' = devolver), reembolsoDe, sinal }.
 * Vale para todas as parcelas da compra. O estorno ligado a ela só acompanha se ainda está sem categoria: a dele o app manda à parte.
 * Devolve { mudar: [linhas novas, com o mesmo id], extras: [movimentos a acrescentar ou reativar] }.
 */
function aplicarEscolhaDoApp(idAviso, escolha, movs, ajustes, ponto) {
  var linhas = movs.filter(function (x) { return idDoAviso(x) === idAviso && !/:p$/.test(x.id); });
  if (!linhas.length) return null;
  var r = { mudar: [], extras: [] };
  function por(x, sinal) {
    // Parcela que o estorno cancelou: a categoria acompanha as outras, mas ela nunca volta às contas.
    if (x.situacao === SITUACAO.CANCELADA) {
      r.mudar.push(Object.assign({}, x, { categoria: escolha.categoria, reembolsoDe: '' }));
      return;
    }
    var y = semEscolha(x, sinal, ponto);
    if (escolha.categoria) {
      var c = classificar(y, escolha, ajustes);
      y = c.linha;
      if (c.extra) r.extras.push(c.extra);
    }
    r.mudar.push(y);
    // O par da passagem de antes não vale mais (se a escolha nova também é passagem, ele volta como extra).
    var par = movs.filter(function (p) { return p.id === x.id + ':p'; })[0];
    if (par && escolha.categoria !== CAT_PASSAGEM) r.mudar.push(Object.assign({}, par, { situacao: SITUACAO.CANCELADA }));
  }
  linhas.forEach(function (x) { por(x, escolha.sinal); });
  if (escolha.categoria !== CAT_PASSAGEM) {
    movs.forEach(function (e) {
      var estorno = e.tipo === TIPO.ENTRADA && e.ligadoA === linhas[0].id && e.fonte === FONTE.AVISO;
      if (estorno && !e.categoria) por(e, 'entrada');
    });
  }
  return r;
}

/** Toda categoria pedida existe? As do app, as de entrada e as do sistema. Uma desconhecida deixaria o gasto sem categoria, calado. */
function categoriasConhecidas(escolhas, categorias) {
  var todas = categorias.concat(CATEGORIAS_ENTRADA_PADRAO, [CAT_PASSAGEM, CAT_IGNORAR]);
  return escolhas.every(function (e) {
    return (e.categoria === '' || todas.indexOf(e.categoria) >= 0) &&
      (e.categoria === CAT_REEMBOLSO ? categorias.indexOf(e.reembolso_de) >= 0 : e.reembolso_de === '');
  });
}

/**
 * O movimento que não teve aviso: o salário lançado à mão (o sinal vem depois, da categoria) ou uma linha do extrato em PDF, que já nasce
 * com o sinal certo, porque uma data já conferida é compensada na hora em que a linha entra.
 */
function lancadoNoApp(id, lancar, sinal) {
  return movimento({
    id: id, dataMs: Date.parse(lancar.hora), meio: MEIO_CONTA, valor: sinal === 'saida' ? -lancar.centavos : lancar.centavos,
    tipo: sinal === 'saida' ? TIPO.SAIDA : sinal === 'entrada' ? TIPO.ENTRADA : TIPO.DESCONHECIDO,
    descricao: umaLinha(limparDocumento(lancar.descricao)), fonte: lancar.origem === 'extrato' ? FONTE.EXTRATO : FONTE.MANUAL
  });
}

/**
 * Liga um estorno à compra: mesmo cartão, mesmo valor, até 90 dias antes, ainda sem estorno. Devolve a compra ou
 * null. A categoria da compra passa para o estorno; numa parcelada, as parcelas futuras ficam canceladas.
 */
function acharCompraDoEstorno(estorno, movs) {
  var cands = movs.filter(function (x) {
    // Numa parcelada, só a 1ª parcela representa a compra, pela data da compra.
    var quando = dataEfetiva(x);
    var noPrazo = (!x.parcela || x.parcela.indexOf('1/') === 0) && quando <= estorno.dataMs &&
      estorno.dataMs - quando <= DIAS_ESTORNO * DIA_MS;
    return x.meio === estorno.meio && x.tipo === TIPO.SAIDA && x.situacao === SITUACAO.OK && noPrazo &&
      !movs.some(function (e) { return e.tipo === TIPO.ENTRADA && e.ligadoA === x.id; }) &&
      (x.parcela ? totalDaCompra(x, movs) === estorno.valor : -x.valor === estorno.valor);
  });
  cands.sort(function (a, b) { return b.dataMs - a.dataMs; });
  return cands[0] || null;
}

function totalDaCompra(primeira, movs) {
  var base = String(primeira.id).split(':')[0];
  var t = 0;
  movs.forEach(function (x) { if (String(x.id).split(':')[0] === base && x.parcela) t += -x.valor; });
  return t;
}

if (typeof module !== 'undefined') {
  module.exports = {
    TIPO: TIPO, SITUACAO: SITUACAO, FONTE: FONTE, MEIO_CONTA: MEIO_CONTA, MEIO_FORA: MEIO_FORA, DIA_MS: DIA_MS,
    PREFIXO_CARTAO: PREFIXO_CARTAO, PREFIXO_COFRINHO: PREFIXO_COFRINHO,
    CAT_PASSAGEM: CAT_PASSAGEM, CAT_IGNORAR: CAT_IGNORAR, CAT_REEMBOLSO: CAT_REEMBOLSO, CAT_RENDIMENTO: CAT_RENDIMENTO,
    CAT_SALARIO: CAT_SALARIO, CATEGORIAS_SAIDA_PADRAO: CATEGORIAS_SAIDA_PADRAO, CATEGORIAS_ENTRADA_PADRAO: CATEGORIAS_ENTRADA_PADRAO,
    normalizar: normalizar, primeiroValor: primeiroValor, nomeDepois: nomeDepois, limparDocumento: limparDocumento,
    partesBrasil: partesBrasil, meioDiaBrasil: meioDiaBrasil, textoDia: textoDia, movimento: movimento,
    cartaoDoApelido: cartaoDoApelido, lerAviso: lerAviso, dataDaParcela: dataDaParcela, parcelar: parcelar,
    inicioDoMes: inicioDoMes, mesFinanceiro: mesFinanceiro, mesDaLinha: mesDaLinha, diasDeSalario: diasDeSalario, diasSemSalario: diasSemSalario, diasEntre: diasEntre,
    iniciosDeMes: iniciosDeMes, ciclosDeSalario: ciclosDeSalario, posicaoDoCiclo: posicaoDoCiclo, mesAnterior: mesAnterior, DIAS_ENTRE_SALARIOS: DIAS_ENTRE_SALARIOS,
    contaNoSaldo: contaNoSaldo, saldosPorMeio: saldosPorMeio, fecharConferencia: fecharConferencia,
    encaixarAtrasado: encaixarAtrasado, precisaClassificar: precisaClassificar, classificar: classificar,
    mesmoNome: mesmoNome, aplicarEscolhaDoApp: aplicarEscolhaDoApp, semEscolha: semEscolha, lancadoNoApp: lancadoNoApp, categoriasConhecidas: categoriasConhecidas, idDoAviso: idDoAviso,
    acharCompraDoEstorno: acharCompraDoEstorno, totalDaCompra: totalDaCompra, dataEfetiva: dataEfetiva, dataCurta: dataCurta, DIAS_ESTORNO: DIAS_ESTORNO
  };
}
