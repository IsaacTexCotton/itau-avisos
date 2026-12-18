'use strict';
// A planilha de ponta a ponta: Codigo.js com o Sheets, o Gmail e as Propriedades imitados.
// Exemplos inventados: nenhum nome, valor ou documento real.
const test = require('node:test');
const assert = require('node:assert');
const { ambiente, AGORA, assuntoDe, corpoDe } = require('./ambiente.js');
const { avisoExemplo, envioExemplo } = require('./exemplos.js');
const P = require('../src/Planilha.js');

const id = (n) => String(n).padStart(4, '0') + 'b'.repeat(56) + 'a71b';
const pix = (n, valor) => avisoExemplo({
  id: id(n), sequencia: 200 + n, titulo: 'Feito. Pix enviado', texto: 'Você enviou R$ ' + valor + ' para LOJA EXEMPLO.'
});

function comPlanilha(opcoes) {
  const amb = ambiente(opcoes);
  amb.ctx.criarPlanilha();
  amb.planilha = () => amb.sheets.planilhas[amb.props.PLANILHA_ID];
  amb.movs = () => P.lerMovimentos(amb.planilha().ler(P.ABA.MOV)).movs;
  amb.fila = () => { let n = 0; for (let k = 0; k < P.FILA_BALDES; k++) n += JSON.parse(amb.props['FILA_PLANILHA_' + k] || '[]').length; return n; };
  amb.alertas = () => amb.inseridos.map(assuntoDe).filter((a) => /ITAU-ALERTA/.test(a));
  return amb;
}

test('criarPlanilha cria as 8 abas em pt_BR, com listas e caixa, e liga o script a ela', () => {
  const amb = comPlanilha();
  const pl = amb.planilha();
  assert.deepStrictEqual(Object.keys(pl.abas).sort(), ['Ajustes', 'Conferência', 'Importar', 'Lançar', 'Movimentos', 'Painel', 'Recentes', 'Resumo']);
  assert.strictEqual(pl.props.locale, 'pt_BR');
  assert.strictEqual(pl.props.timeZone, 'America/Sao_Paulo');
  assert.ok(amb.sheets.pedidos.some((q) => q.setDataValidation && q.setDataValidation.rule.condition.type === 'BOOLEAN'));
  assert.ok(amb.sheets.pedidos.some((q) => q.setDataValidation && q.setDataValidation.rule.condition.type === 'ONE_OF_LIST'));
  assert.ok(amb.sheets.pedidos.some((q) => q.addProtectedRange && q.addProtectedRange.protectedRange.warningOnly));
  assert.match(amb.registro.join('\n'), /Planilha criada: https:\/\/docs\.google\.com\/spreadsheets\/d\/planilha1\/edit/);
  // De novo: não cria outra por cima da que está em uso.
  amb.ctx.criarPlanilha();
  assert.strictEqual(amb.sheets.criadas, 1);
  assert.match(amb.registro.join('\n'), /Já existe uma planilha ligada/);
});

test('criarPlanilhaTeste: dois avisos inventados aparecem para classificar depois de uma passada', () => {
  const amb = ambiente();
  amb.ctx.criarPlanilhaTeste();
  amb.ctx.processar();
  const pl = amb.sheets.planilhas[amb.props.PLANILHA_ID];
  assert.strictEqual(P.lerMovimentos(pl.ler(P.ABA.MOV)).movs.length, 2);
  assert.strictEqual(P.lerConferencia(pl.ler(P.ABA.CONF)).lista.length, 2);
  assert.strictEqual(amb.props.PLANILHA_TESTE, '1');
  // A planilha de teste pode ser trocada pela de verdade.
  amb.ctx.criarPlanilha();
  assert.strictEqual(amb.props.PLANILHA_ID, 'planilha2');
  assert.strictEqual(amb.props.PLANILHA_TESTE, '0');
});

test('com planilha, a resposta ao app é a mesma de antes e o aviso entra na fila na mesma gravação do ID', () => {
  const sem = ambiente();
  const com = comPlanilha();
  const r1 = sem.post(envioExemplo({ avisos: [pix(1, '10,00')] }));
  const r2 = com.post(envioExemplo({ avisos: [pix(1, '10,00')] }));
  assert.deepStrictEqual(r2, r1);
  assert.strictEqual(com.fila(), 1);
  assert.ok(!('FILA_PLANILHA_0' in sem.props), 'sem planilha, nada de fila');
  const entrada = JSON.parse(com.props.FILA_PLANILHA_0)[0];
  assert.deepStrictEqual(Object.keys(entrada), ['i', 'h', 't', 'x']);
  com.ctx.processar();
  assert.strictEqual(com.fila(), 0);
  assert.strictEqual(com.movs().length, 1);
  assert.strictEqual(com.movs()[0].valor, -1000);
});

test('aviso de segurança entra na fila sem o conteúdo e não vira linha', () => {
  const amb = comPlanilha();
  amb.post(envioExemplo({ avisos: [avisoExemplo({ id: id(7), titulo: 'Itaú', texto: 'Seu código de verificação é 123456. Não compartilhe.' })] }));
  assert.ok(!/123456/.test(amb.props.FILA_PLANILHA_0));
  amb.ctx.processar();
  assert.strictEqual(amb.movs().length, 0);
  assert.strictEqual(amb.fila(), 0);
});

test('Sheets fora do ar: os e-mails continuam, a fila guarda e grava uma vez só quando volta', () => {
  const amb = comPlanilha();
  amb.sheets.falhar = true;
  const r = amb.post(envioExemplo({ avisos: [pix(1, '10,00'), pix(2, '20,00')] }));
  assert.strictEqual(r.ok, true);
  assert.strictEqual(amb.inseridos.length, 2);
  amb.ctx.processar();
  assert.strictEqual(amb.fila(), 2);
  assert.deepStrictEqual(amb.alertas(), [], 'menos de 1 hora: sem alerta');
  amb.relogio.agora += 2 * 3600000;
  amb.ctx.processar();
  assert.strictEqual(amb.alertas().length, 1);
  assert.match(amb.alertas()[0], /não consegue gravar na planilha/);
  amb.sheets.falhar = false;
  amb.ctx.processar();
  amb.ctx.processar();
  assert.strictEqual(amb.fila(), 0);
  assert.strictEqual(amb.movs().length, 2);
});

test('falha ao gravar o ID e a fila logo depois do e-mail: a entrada da fila não se perde', () => {
  const amb = comPlanilha();
  const original = amb.ctx.PropertiesService.getScriptProperties;
  let falhou = false;
  amb.ctx.PropertiesService.getScriptProperties = () => {
    const p = original();
    const gravar = p.setProperties;
    p.setProperties = (o, apagarOutras) => {
      if (!falhou && Object.keys(o).some((k) => k.indexOf('FILA_PLANILHA_') === 0)) {
        falhou = true;
        throw new Error('Propriedades ocupadas (simulado)');
      }
      return gravar(o, apagarOutras);
    };
    return p;
  };
  const r = amb.post(envioExemplo({ avisos: [pix(1, '10,00')] }));
  assert.strictEqual(falhou, true);
  assert.strictEqual(r.erro, 'falha_gmail');
  assert.strictEqual(r.resultados[0].situacao, 'criado', 'o e-mail existe: o app marca entregue');
  assert.strictEqual(amb.fila(), 1, 'a entrada da fila foi gravada junto com o ID no catch');
  amb.ctx.processar();
  assert.strictEqual(amb.movs().length, 1);
});

test('alerta de Limite da Conta que o Gmail recusou é tentado de novo na passada seguinte', () => {
  const amb = comPlanilha();
  const limite = () => amb.alertas().filter((a) => /Limite da Conta/.test(a));
  amb.post(envioExemplo({ avisos: [avisoExemplo({ id: id(9), sequencia: 209, titulo: 'Limite da Conta', texto: 'Sua conta entrou no limite da conta.' })] }));
  const inserir = amb.ctx.Gmail.Users.Messages.insert;
  amb.ctx.Gmail.Users.Messages.insert = () => { throw new Error('Gmail fora do ar (simulado)'); };
  amb.ctx.processar();
  assert.deepStrictEqual(limite(), []);
  amb.ctx.Gmail.Users.Messages.insert = inserir;
  amb.relogio.agora += 5 * 60000;
  amb.ctx.processar();
  assert.strictEqual(limite().length, 1);
  amb.relogio.agora += 5 * 60000;
  amb.ctx.processar();
  assert.strictEqual(limite().length, 1, 'uma vez só');
});

test('linha digitada em Movimentos durante a passada não é apagada: a passada pula a vez e grava na seguinte', () => {
  const amb = comPlanilha();
  amb.post(envioExemplo({ avisos: [pix(1, '10,00')] }));
  const valores = amb.ctx.Sheets.Spreadsheets.Values;
  const ler = valores.batchGet;
  let editou = false;
  valores.batchGet = (planilhaId, o) => {
    const r = ler(planilhaId, o);
    if (!editou) {
      // O Isaac digita um lançamento manual na primeira linha livre logo depois de o script ler.
      editou = true;
      amb.planilha().escrever("'Movimentos'!A2", [['manual1', 46000, '', 'Saída', 'Conta', -5, 'Mercado', '', 'FEIRA', '', '', 'Manual', 'OK']]);
    }
    return r;
  };
  amb.ctx.processar();
  valores.batchGet = ler;
  assert.deepStrictEqual(amb.movs().map((x) => x.id), ['manual1'], 'a linha manual continua lá');
  assert.strictEqual(amb.fila(), 1, 'o aviso espera a próxima passada');
  assert.deepStrictEqual(amb.alertas(), []);
  amb.ctx.processar();
  assert.deepStrictEqual(amb.movs().map((x) => x.id), ['manual1', pix(1).id.substr(0, 32)]);
  assert.strictEqual(amb.fila(), 0);
});

test('script parado entre o e-mail e a planilha: o reenvio do app não repete nada', () => {
  const amb = comPlanilha();
  amb.post(envioExemplo({ avisos: [pix(1, '10,00')] }));
  amb.ctx.processar();
  // A passada gravou, mas a fila voltou (como se a limpeza da fila não tivesse sido salva).
  amb.props.FILA_PLANILHA_0 = JSON.stringify([JSON.parse(JSON.stringify({ i: pix(1).id, h: pix(1).hora_itau, t: 'Feito. Pix enviado', x: 'Você enviou R$ 10,00 para LOJA EXEMPLO.' }))]);
  amb.ctx.processar();
  amb.post(envioExemplo({ avisos: [pix(1, '10,00')] }));
  amb.ctx.processar();
  assert.strictEqual(amb.movs().length, 1);
  assert.strictEqual(amb.inseridos.filter((m) => /ITAU-AVISO/.test(assuntoDe(m))).length, 1);
});

test('cabeçalho renomeado na planilha: nada gravado, fila guardada e alerta dizendo a coluna', () => {
  const amb = comPlanilha();
  const pl = amb.planilha();
  pl.escrever("'Movimentos'!F1", [['valor R$']]);
  amb.post(envioExemplo({ avisos: [pix(1, '10,00')] }));
  amb.ctx.processar();
  assert.strictEqual(amb.fila(), 1);
  assert.strictEqual(amb.alertas().length, 1);
  assert.match(corpoDe(amb.inseridos[amb.inseridos.length - 1]), /faltando: Valor/);
  pl.escrever("'Movimentos'!F1", [['Valor']]);
  amb.ctx.processar();
  assert.strictEqual(amb.fila(), 0);
  assert.strictEqual(amb.movs().length, 1);
});

test('trava ocupada (envio do celular chegando): a passada pula a vez', () => {
  const amb = comPlanilha();
  amb.post(envioExemplo({ avisos: [pix(1, '10,00')] }));
  amb.trava.ocupada = true;
  amb.ctx.processar();
  assert.strictEqual(amb.fila(), 1);
  amb.trava.ocupada = false;
  amb.ctx.processar();
  assert.strictEqual(amb.fila(), 0);
});

test('Movimentos ganha linhas quando faltam menos de 200 livres', () => {
  const amb = comPlanilha();
  amb.planilha().grade.Movimentos = 150;
  amb.post(envioExemplo({ avisos: [pix(1, '10,00')] }));
  amb.ctx.processar();
  assert.ok(amb.sheets.pedidos.some((q) => q.appendDimension && q.appendDimension.length >= 2000));
  assert.strictEqual(amb.movs().length, 1);
});

test('categoria nova em Ajustes atualiza as listas da Conferência', () => {
  const amb = comPlanilha();
  amb.ctx.processar();
  const antes = amb.sheets.pedidos.length;
  amb.planilha().escrever("'Ajustes'!A10", [['Pets']]);
  amb.ctx.processar();
  const novos = amb.sheets.pedidos.slice(antes).filter((q) => q.setDataValidation);
  assert.ok(novos.some((q) => q.setDataValidation.rule.condition.values.some((v) => v.userEnteredValue === 'Pets')));
});

test('lembrarSemana: e-mail na caixa de entrada com o link; na 1ª semana do mês, o lembrete do extrato', () => {
  const amb = comPlanilha({ agora: Date.parse('2027-01-03T10:00:00-03:00') });
  amb.ctx.lembrarSemana();
  const m = amb.inseridos[amb.inseridos.length - 1];
  assert.ok([...m.labelIds].includes('INBOX'));
  assert.match(assuntoDe(m), /^\[ITAU-SEMANA\]/);
  const c = corpoDe(m);
  assert.match(c, /https:\/\/docs\.google\.com\/spreadsheets\/d\/planilha1\/edit/);
  assert.match(c, /Primeira semana do mês/);
  amb.relogio.agora = Date.parse('2027-01-17T10:00:00-03:00');
  amb.ctx.lembrarSemana();
  assert.doesNotMatch(corpoDe(amb.inseridos[amb.inseridos.length - 1]), /Primeira semana/);
});

test('sem planilha criada, processar e lembrarSemana não fazem nada', () => {
  const amb = ambiente();
  amb.ctx.processar();
  amb.ctx.lembrarSemana();
  assert.strictEqual(amb.inseridos.length, 0);
});

test('fila acima da metade avisa uma vez por dia', () => {
  const amb = comPlanilha();
  amb.sheets.falhar = true;
  const grande = 'Você enviou R$ 1,00 para ' + 'LOJA EXEMPLO '.repeat(55) + '.';
  for (let n = 0; n < 160; n++) amb.post(envioExemplo({ avisos: [avisoExemplo({ id: id(1000 + n), sequencia: 1000 + n, titulo: 'Feito. Pix enviado', texto: grande })] }));
  amb.ctx.processar();
  assert.ok(amb.alertas().some((a) => /fila da planilha passou da metade/.test(a)));
});

test('guardarEstado conta bytes, não caracteres: o estado com acentos cabe nos 9 KB da Propriedade', () => {
  const amb = comPlanilha();
  const estado = P.estadoNovo();
  for (let i = 0; i < 60; i++) estado.conferencias.push({ dataMs: i, meios: ['Cartão Crédito Ação', 'Cofrinho Poupança'], x: 'ãõç'.repeat(15) });
  const t = amb.ctx.guardarEstado(estado);
  assert.ok(Buffer.byteLength(t, 'utf8') <= 8500, 'bytes: ' + Buffer.byteLength(t, 'utf8'));
  assert.ok(JSON.parse(t).conferencias.length >= 2);
});
