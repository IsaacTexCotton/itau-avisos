'use strict';
// Tarefa 3.4: resumo diário e e-mails de alerta, com a situação que o app manda em cada envio (formato_envio 2).
const test = require('node:test');
const assert = require('node:assert');
const R = require('../src/Regras.js');
const {
  avisoExemplo, envioExemplo, situacaoExemplo, envioExemplo2, envioExemplo3, envioExemplo4, CONTADORES_ZERO, CONTADORES_FUNIL_ZERO
} = require('./exemplos.js');
const { ambiente, AGORA, corpoDe, assuntoDe } = require('./ambiente.js');

const HORA = 3600000;
const tipos = (amb) => amb.inseridos.map((m) => (/^tipo: (.*)$/m.exec(corpoDe(m)) || [])[1]);
const alertas = (amb) => amb.inseridos.filter((m) => m.labelIds.includes('INBOX'));

// ---------- contrato ----------

test('formato 2 exige a situação, com os tipos certos; formato 1 continua aceito', () => {
  const c = 'c'.repeat(128);
  assert.deepStrictEqual(R.validarEnvio(envioExemplo2(), c), { ok: true });
  assert.deepStrictEqual(R.validarEnvio(envioExemplo(), c), { ok: true });
  const sem = envioExemplo2();
  delete sem.situacao;
  assert.strictEqual(R.validarEnvio(sem, c).erro, 'formato_invalido');
  assert.strictEqual(R.validarEnvio(envioExemplo2({}, { acesso_notificacoes: 'sim' }), c).erro, 'formato_invalido');
  assert.strictEqual(R.validarEnvio(envioExemplo2({}, { hora_autoteste: 'ontem' }), c).erro, 'formato_invalido');
  assert.strictEqual(R.validarEnvio(envioExemplo2({}, { falhas_seguidas_autoteste: -1 }), c).erro, 'formato_invalido');
  assert.strictEqual(R.validarEnvio(envioExemplo2({ formato_envio: 3 }), c).erro, 'formato_invalido');
});

// ---------- alertas (regra pura) ----------

const registro = (sit, mudar) => Object.assign({ hora_ms: AGORA, versao_app: '0.3.7', pendentes_no_celular: 0, situacao: sit }, mudar || {});

test('acesso desligado gera alerta uma vez; continua desligado, não repete', () => {
  const antes = registro(situacaoExemplo());
  const agora = registro(situacaoExemplo({ acesso_notificacoes: false }));
  assert.deepStrictEqual(R.decidirAlertas(antes, agora, [], {}, AGORA).map((a) => a.tipo), ['acesso_desligado']);
  assert.deepStrictEqual(R.decidirAlertas(agora, agora, [], {}, AGORA + 30 * HORA), []);
  // Primeiro contato do app novo já sem acesso também é problema.
  assert.deepStrictEqual(R.decidirAlertas(null, agora, [], {}, AGORA).map((a) => a.tipo), ['acesso_desligado']);
});

test('bateria restrita gera alerta; ligar e desligar de novo no mesmo dia não manda outro', () => {
  const ok = registro(situacaoExemplo());
  const ruim = registro(situacaoExemplo({ bateria_liberada: false }));
  const a1 = R.decidirAlertas(ok, ruim, [], {}, AGORA);
  assert.deepStrictEqual(a1.map((a) => a.tipo), ['bateria_restrita']);
  const ultimos = { bateria_restrita: AGORA };
  assert.deepStrictEqual(R.decidirAlertas(ok, ruim, [], ultimos, AGORA + 2 * HORA), []);
  assert.deepStrictEqual(R.decidirAlertas(ok, ruim, [], ultimos, AGORA + 25 * HORA).map((a) => a.tipo), ['bateria_restrita']);
});

test('autoteste que falhou gera alerta só quando é uma falha nova', () => {
  const ok = registro(situacaoExemplo());
  const falha = registro(situacaoExemplo({ autoteste: 'falhou', hora_autoteste: '2026-12-10T14:00:00-03:00', falhas_seguidas_autoteste: 1 }));
  const a = R.decidirAlertas(ok, falha, [], {}, AGORA);
  assert.deepStrictEqual(a.map((x) => x.tipo), ['autoteste_falhou']);
  assert.strictEqual(a[0].falhas_seguidas, 1);
  assert.deepStrictEqual(R.decidirAlertas(falha, falha, [], {}, AGORA + 30 * HORA), []);
  // Sem acesso não é falha da leitura: o alerta é o do acesso.
  const semAcesso = registro(situacaoExemplo({ autoteste: 'sem_acesso', acesso_notificacoes: false }));
  assert.deepStrictEqual(R.decidirAlertas(ok, semAcesso, [], {}, AGORA).map((x) => x.tipo), ['acesso_desligado']);
});

test('aviso atrasado: entregue com mais de 24 horas ou ainda esperando no celular há mais de 24 horas', () => {
  const ok = registro(situacaoExemplo());
  const entregues = ['2026-12-09T10:00:00-03:00', '2026-12-09T09:00:00-03:00'];
  const a = R.decidirAlertas(ok, ok, entregues, {}, AGORA);
  assert.deepStrictEqual(a.map((x) => x.tipo), ['aviso_atrasado']);
  assert.strictEqual(a[0].entregues_com_atraso, 2);
  assert.strictEqual(a[0].mais_antigo, '2026-12-09T09:00:00-03:00');
  const esperando = registro(situacaoExemplo({ mais_antigo_esperando: '2026-12-09T08:00:00-03:00' }), { pendentes_no_celular: 3 });
  const b = R.decidirAlertas(ok, esperando, [], {}, AGORA);
  assert.deepStrictEqual(b.map((x) => x.tipo), ['aviso_atrasado']);
  assert.strictEqual(b[0].esperando_desde, '2026-12-09T08:00:00-03:00');
  const recente = registro(situacaoExemplo({ mais_antigo_esperando: '2026-12-10T08:00:00-03:00' }));
  assert.deepStrictEqual(R.decidirAlertas(ok, recente, [], {}, AGORA), []);
  assert.deepStrictEqual(R.decidirAlertas(ok, esperando, [], { aviso_atrasado: AGORA - HORA }, AGORA), []);
});

test('só os avisos que chegaram ao celular há mais de 24 horas contam como atrasados', () => {
  const avisos = [
    avisoExemplo({ hora_chegada: '2026-12-09T14:32:00-03:00' }),
    avisoExemplo({ hora_chegada: '2026-12-09T14:34:00-03:00' })
  ];
  assert.deepStrictEqual(R.chegaramAtrasados(avisos, AGORA), ['2026-12-09T14:32:00-03:00']);
});

test('app antigo (formato 1) não gera alerta de acesso, bateria nem autoteste', () => {
  const r = registro(null);
  assert.deepStrictEqual(R.decidirAlertas(null, r, [], {}, AGORA), []);
});

// ---------- conteúdo dos e-mails ----------

test('e-mail de alerta de acesso: assunto, campos e o que fazer', () => {
  const r = registro(situacaoExemplo({ acesso_notificacoes: false }));
  const [a] = R.decidirAlertas(null, r, [], {}, AGORA);
  const e = R.montarEmailAlerta(a, r, AGORA);
  assert.strictEqual(e.assunto, '[ITAU-ALERTA] 10/12/2026 14:33 o app perdeu o acesso a notificações');
  const linhas = e.corpo.split('\r\n');
  assert.deepStrictEqual(linhas.slice(0, 5), [
    'tipo: acesso_desligado',
    'hora: 2026-12-10T14:33:00-03:00',
    'versao_app: 0.3.7',
    'versao_sistema: OS1.0.11.0.UNQMIXM',
    ''
  ]);
  assert.match(e.corpo, /O que fazer: .*Conferir os ajustes do celular/);
  assert.ok(e.corpo.endsWith('\r\n'));
});

test('cada tipo de alerta tem assunto e o que fazer', () => {
  const r = registro(situacaoExemplo());
  const casos = [
    [{ tipo: 'bateria_restrita' }, 'o app perdeu a liberação de bateria', /Abrir a liberação de bateria do Android/],
    [{ tipo: 'autoteste_falhou', hora_autoteste: '2026-12-10T14:00:00-03:00', falhas_seguidas: 2 }, 'o autoteste da leitura falhou', /Testar a leitura agora/],
    [{ tipo: 'aviso_atrasado', entregues_com_atraso: 1, mais_antigo: '2026-12-09T09:00:00-03:00', esperando_desde: '' }, 'aviso do Itaú com mais de 24 horas de atraso', /internet/]
  ];
  for (const [alerta, frase, oQueFazer] of casos) {
    const e = R.montarEmailAlerta(alerta, r, AGORA);
    assert.strictEqual(e.assunto, '[ITAU-ALERTA] 10/12/2026 14:33 ' + frase);
    assert.match(e.corpo, new RegExp('^tipo: ' + alerta.tipo + '\r\n'));
    assert.match(e.corpo, oQueFazer);
  }
  const at = R.montarEmailAlerta(casos[1][0], r, AGORA).corpo;
  assert.match(at, /^hora_autoteste: 2026-12-10T14:00:00-03:00$/m);
  assert.match(at, /^falhas_seguidas: 2$/m);
});

test('resumo diário com tudo certo', () => {
  const periodo = { desde_ms: AGORA - 20 * HORA, entregues: 12, seq_min: 120, seq_max: 131 };
  const e = R.montarEmailResumo(periodo, registro(situacaoExemplo()), AGORA, '0.3.0');
  assert.strictEqual(e.assunto, '[ITAU-RESUMO] 10/12/2026');
  assert.deepStrictEqual(e.corpo.split('\r\n'), [
    'tipo: resumo',
    'data: 2026-12-10',
    'desde: 2026-12-09T18:33:00-03:00',
    'avisos_entregues: 12',
    'sequencias: #000120 a #000131',
    'pendentes_no_celular: 0',
    'ultimo_contato: 2026-12-10T14:33:00-03:00',
    'acesso_notificacoes: ligado',
    'bateria_liberada: sim',
    'autoteste: passou',
    'hora_autoteste: 2026-12-10T10:00:00-03:00',
    'falhas_seguidas_autoteste: 0',
    'descartados_seguranca: sem_informacao',
    'valor_alterado: sem_informacao',
    'remascarados: sem_informacao',
    'retidos: sem_informacao',
    'repetidos_ignorados: sem_informacao',
    'versao_app: 0.3.7',
    'versao_sistema: OS1.0.11.0.UNQMIXM',
    'versao_script: 0.3.0',
    '',
    'Tudo certo.',
    ''
  ]);
});

test('resumo diário lista o que olhar', () => {
  const periodo = { desde_ms: AGORA - 24 * HORA, entregues: 0, seq_min: 0, seq_max: 0 };
  const sit = situacaoExemplo({ acesso_notificacoes: false, autoteste: 'falhou', falhas_seguidas_autoteste: 2 });
  const e = R.montarEmailResumo(periodo, registro(sit, { hora_ms: AGORA - 30 * HORA, pendentes_no_celular: 4 }), AGORA, '0.3.0');
  assert.match(e.corpo, /^avisos_entregues: 0$/m);
  assert.match(e.corpo, /^sequencias: nenhuma$/m);
  assert.match(e.corpo, /^acesso_notificacoes: desligado$/m);
  assert.match(e.corpo, /Para olhar: o acesso a notificações está desligado; o autoteste falhou 2 vezes seguidas; 4 avisos esperam no celular; o celular não falou com o script nas últimas 24 horas\./);
});

test('resumo sem nada do celular (app antigo ou nenhum contato)', () => {
  const e = R.montarEmailResumo(null, null, AGORA, '0.3.0');
  assert.match(e.corpo, /^avisos_entregues: 0$/m);
  assert.match(e.corpo, /^ultimo_contato: nenhum$/m);
  assert.match(e.corpo, /^acesso_notificacoes: sem_informacao$/m);
  assert.match(e.corpo, /^versao_app: sem_informacao$/m);
  assert.match(e.corpo, /Para olhar: o celular não falou com o script nas últimas 24 horas\./);
});

test('a contagem do período junta as sequências entregues', () => {
  let p = R.somarEntregues(null, [5, 3], AGORA);
  p = R.somarEntregues(p, [9], AGORA + HORA);
  assert.deepStrictEqual(p, { desde_ms: AGORA, entregues: 3, seq_min: 3, seq_max: 9 });
  assert.deepStrictEqual(R.somarEntregues(p, [], AGORA + 2 * HORA), p);
});

// ---------- de ponta a ponta no script ----------

test('envio do app guarda a situação e o resumo das 23h sai uma vez por dia, só no marcador', () => {
  const amb = ambiente();
  const a2 = avisoExemplo({ id: 'b'.repeat(64), sequencia: 124 });
  assert.strictEqual(amb.post(envioExemplo2({ avisos: [avisoExemplo(), a2] })).ok, true);
  assert.strictEqual(amb.post(envioExemplo2({ avisos: [a2] })).ok, true); // repetido não conta duas vezes
  amb.relogio.agora = Date.parse('2026-12-10T23:05:00-03:00');
  amb.ctx.enviarResumo();
  amb.ctx.enviarResumo();
  assert.deepStrictEqual(tipos(amb), [undefined, undefined, 'resumo']);
  const resumo = amb.inseridos[2];
  assert.deepStrictEqual([...resumo.labelIds], ['Label_1', 'UNREAD']);
  assert.strictEqual(assuntoDe(resumo), '[ITAU-RESUMO] 10/12/2026');
  const c = corpoDe(resumo);
  assert.match(c, /^avisos_entregues: 2$/m);
  assert.match(c, /^sequencias: #000123 a #000124$/m);
  assert.match(c, /^versao_app: 0.3.7$/m);
  assert.match(c, /^versao_script: 0.11.0$/m);
  // O período recomeça: o resumo do dia seguinte não repete os dois avisos.
  amb.relogio.agora += 24 * HORA;
  amb.ctx.enviarResumo();
  assert.match(corpoDe(amb.inseridos[3]), /^avisos_entregues: 0$/m);
});

test('trava ocupada às 23h: o resumo não se perde, o gatilho de hora em hora o cria ainda no mesmo dia', () => {
  const amb = ambiente();
  amb.post(envioExemplo2({ avisos: [avisoExemplo()] }));
  amb.relogio.agora = Date.parse('2026-12-10T23:00:00-03:00');
  amb.trava.ocupada = true;
  amb.ctx.enviarResumo();
  assert.ok(!tipos(amb).includes('resumo'), 'com a trava ocupada, o resumo espera');
  amb.trava.ocupada = false;
  // Antes das 23h o gatilho de hora em hora não cria resumo.
  amb.relogio.agora = Date.parse('2026-12-10T22:40:00-03:00');
  amb.ctx.verificarSilencio();
  assert.ok(!tipos(amb).includes('resumo'));
  amb.relogio.agora = Date.parse('2026-12-10T23:40:00-03:00');
  amb.ctx.verificarSilencio();
  amb.ctx.verificarSilencio();
  amb.ctx.enviarResumo();
  assert.strictEqual(tipos(amb).filter((t) => t === 'resumo').length, 1);
  assert.strictEqual(assuntoDe(amb.inseridos[amb.inseridos.length - 1]), '[ITAU-RESUMO] 10/12/2026');
});

test('acesso perdido vira e-mail de alerta na caixa de entrada, uma vez só', () => {
  const amb = ambiente();
  amb.post(envioExemplo2({ avisos: [] }));
  assert.strictEqual(amb.inseridos.length, 0);
  amb.post(envioExemplo2({ avisos: [] }, { acesso_notificacoes: false }));
  amb.relogio.agora += HORA;
  amb.post(envioExemplo2({ avisos: [] }, { acesso_notificacoes: false }));
  assert.deepStrictEqual(tipos(amb), ['acesso_desligado']);
  assert.deepStrictEqual([...alertas(amb)[0].labelIds], ['INBOX', 'Label_1', 'UNREAD']);
  assert.strictEqual(assuntoDe(alertas(amb)[0]), '[ITAU-ALERTA] 10/12/2026 14:33 o app perdeu o acesso a notificações');
});

test('aviso entregue com atraso gera alerta junto com o e-mail do aviso', () => {
  const amb = ambiente();
  const velho = avisoExemplo({ hora_chegada: '2026-12-09T08:00:00-03:00' });
  const r = amb.post(envioExemplo2({ avisos: [velho] }));
  assert.strictEqual(r.ok, true);
  assert.deepStrictEqual(tipos(amb), [undefined, 'aviso_atrasado']);
  assert.match(corpoDe(amb.inseridos[1]), /^entregues_com_atraso: 1$/m);
});

test('falha ao criar o alerta não estraga a entrega e o alerta sai no envio seguinte', () => {
  const amb = ambiente({ falharNoInsert: 2 });
  const r = amb.post(envioExemplo2({ avisos: [avisoExemplo()] }, { acesso_notificacoes: false }));
  assert.strictEqual(r.ok, true);
  assert.deepStrictEqual(r.resultados.map((x) => x.situacao), ['criado']);
  assert.strictEqual(amb.inseridos.length, 1);
  amb.post(envioExemplo2({ avisos: [] }, { acesso_notificacoes: false }));
  assert.deepStrictEqual(tipos(amb), [undefined, 'acesso_desligado']);
  amb.post(envioExemplo2({ avisos: [] }, { acesso_notificacoes: false }));
  assert.strictEqual(amb.inseridos.length, 2);
});

// Revisão de 11/12/2026: o alerta de atraso recusado pelo Gmail se perdia, porque o aviso já tinha virado e-mail.
test('alerta de atraso recusado pelo Gmail sai no envio seguinte', () => {
  const amb = ambiente({ falharNoInsert: 2 });
  amb.post(envioExemplo2({ avisos: [avisoExemplo({ hora_chegada: '2026-12-09T08:00:00-03:00' })] }));
  amb.relogio.agora += HORA;
  amb.post(envioExemplo2({ avisos: [] }));
  assert.deepStrictEqual(tipos(amb), [undefined, 'aviso_atrasado']);
  assert.match(corpoDe(amb.inseridos[1]), /^entregues_com_atraso: 1$/m);
});

// Revisão de 11/12/2026: com alertas recusados, a situação do celular parava e o resumo mostrava a antiga.
test('a situação do celular é guardada mesmo quando o Gmail recusa o alerta', () => {
  const amb = ambiente();
  const insert = amb.ctx.Gmail.Users.Messages.insert;
  amb.ctx.Gmail.Users.Messages.insert = (m) => { if (m.labelIds.includes('INBOX')) throw new Error('falha simulada'); return insert(m); };
  amb.post(envioExemplo2({ avisos: [] }, { acesso_notificacoes: false }));
  amb.relogio.agora += 5 * HORA;
  amb.post(envioExemplo2({ avisos: [], pendentes_no_celular: 7 }, { acesso_notificacoes: false }));
  const guardada = JSON.parse(amb.props.SITUACAO);
  assert.strictEqual(guardada.hora_ms, amb.relogio.agora);
  assert.strictEqual(guardada.pendentes_no_celular, 7);
  assert.deepStrictEqual(JSON.parse(amb.props.ALERTAS_FALHOS).map((a) => a.tipo), ['acesso_desligado']);
});

test('alertas pendentes: um por tipo, o novo vale mais, e respeitam o limite de 24 horas', () => {
  const novos = [{ tipo: 'aviso_atrasado', entregues_com_atraso: 2 }];
  const pendentes = [{ tipo: 'aviso_atrasado', entregues_com_atraso: 1 }, { tipo: 'acesso_desligado' }, { tipo: 'inventado' }];
  assert.deepStrictEqual(R.juntarAlertas(novos, pendentes, {}, AGORA).map((a) => a.tipo + (a.entregues_com_atraso || '')),
    ['aviso_atrasado2', 'acesso_desligado']);
  assert.deepStrictEqual(R.juntarAlertas([], pendentes, { acesso_desligado: AGORA - HORA }, AGORA).map((a) => a.tipo), ['aviso_atrasado']);
  assert.deepStrictEqual(R.juntarAlertas([], null, {}, AGORA), []);
});

test('instalarGatilhos põe o resumo das 23h, o silêncio, a planilha e o e-mail semanal, sem duplicar', () => {
  const amb = ambiente();
  amb.ctx.instalarGatilhos();
  amb.ctx.instalarGatilhos();
  const quando = (g) => g.minutos ? 'cada ' + g.minutos + ' min' : g.dia ? g.dia + ' ' + g.hora : g.hora === undefined ? 'cada hora' : g.hora;
  assert.deepStrictEqual(amb.gatilhos.map((g) => g.nome + '@' + quando(g)).sort(),
    ['enviarResumo@23', 'lembrarSemana@SUNDAY 10', 'processar@cada 5 min', 'verificarSilencio@cada hora']);
});


// ---------- contrato versão 3: contadores (D2), alerta sem_avisos (E1) e resumo com contadores (E2) ----------

test('formato 3 exige os cinco contadores, inteiros e não negativos; 1 e 2 continuam aceitos', () => {
  const c = 'c'.repeat(128);
  assert.deepStrictEqual(R.validarEnvio(envioExemplo3(), c), { ok: true });
  assert.deepStrictEqual(R.validarEnvio(envioExemplo2(), c), { ok: true });
  assert.deepStrictEqual(R.validarEnvio(envioExemplo(), c), { ok: true });
  for (const k of R.CONTADORES) {
    const sem = envioExemplo3();
    delete sem.situacao[k];
    assert.strictEqual(R.validarEnvio(sem, c).erro, 'formato_invalido', 'sem ' + k);
    assert.strictEqual(R.validarEnvio(envioExemplo3({}, { [k]: -1 }), c).erro, 'formato_invalido', k + ' negativo');
    assert.strictEqual(R.validarEnvio(envioExemplo3({}, { [k]: 1.5 }), c).erro, 'formato_invalido', k + ' quebrado');
    assert.strictEqual(R.validarEnvio(envioExemplo3({}, { [k]: '2' }), c).erro, 'formato_invalido', k + ' texto');
  }
  // O formato 4 exige também o funil; o 5 não existe.
  assert.strictEqual(R.validarEnvio(envioExemplo3({ formato_envio: 4 }), c).erro, 'formato_invalido');
  assert.strictEqual(R.validarEnvio(envioExemplo4({ formato_envio: 5 }), c).erro, 'formato_invalido');
});

test('formato 4 exige os quatro contadores do funil, inteiros e não negativos; 3, 2 e 1 continuam aceitos', () => {
  const c = 'c'.repeat(128);
  assert.deepStrictEqual(R.validarEnvio(envioExemplo4(), c), { ok: true });
  assert.deepStrictEqual(R.validarEnvio(envioExemplo3(), c), { ok: true });
  assert.deepStrictEqual(R.CONTADORES_FUNIL, ['itau_vistas', 'itau_sem_texto', 'itau_resumo_ignorado', 'pacotes_parecidos']);
  for (const k of R.CONTADORES_FUNIL) {
    const sem = envioExemplo4();
    delete sem.situacao[k];
    assert.strictEqual(R.validarEnvio(sem, c).erro, 'formato_invalido', 'sem ' + k);
    assert.strictEqual(R.validarEnvio(envioExemplo4({}, { [k]: -1 }), c).erro, 'formato_invalido', k + ' negativo');
    assert.strictEqual(R.validarEnvio(envioExemplo4({}, { [k]: 1.5 }), c).erro, 'formato_invalido', k + ' quebrado');
    assert.strictEqual(R.validarEnvio(envioExemplo4({}, { [k]: '2' }), c).erro, 'formato_invalido', k + ' texto');
  }
  // Um dos cinco contadores antigos faltando também recusa no formato 4.
  const semAntigo = envioExemplo4();
  delete semAntigo.situacao.retidos;
  assert.strictEqual(R.validarEnvio(semAntigo, c).erro, 'formato_invalido');
});

test('alerta sem_avisos: depois de 72 horas, e no máximo um a cada 24 horas', () => {
  const reg = registro(situacaoExemplo());
  const ult = (h) => AGORA - h * HORA;
  assert.deepStrictEqual(R.decidirAlertas(reg, reg, [], {}, AGORA, ult(71)), []);
  const a = R.decidirAlertas(reg, reg, [], {}, AGORA, ult(73));
  assert.deepStrictEqual(a.map((x) => x.tipo), ['sem_avisos']);
  assert.strictEqual(a[0].horas_sem_avisos, 73);
  assert.strictEqual(a[0].ultimo_aviso, R.horaBrasilIso(ult(73)));
  assert.deepStrictEqual(R.decidirAlertas(reg, reg, [], { sem_avisos: AGORA - 2 * HORA }, AGORA, ult(73)), []);
  assert.deepStrictEqual(R.decidirAlertas(reg, reg, [], { sem_avisos: AGORA - 25 * HORA }, AGORA, ult(73)).map((x) => x.tipo), ['sem_avisos']);
  // Sem hora do último aviso (ainda não contou), não alerta.
  assert.deepStrictEqual(R.decidirAlertas(reg, reg, [], {}, AGORA, 0), []);
  const email = R.montarEmailAlerta(a[0], reg, AGORA);
  assert.match(email.assunto, /^\[ITAU-ALERTA\] 10\/12\/2026 14:33 nenhum aviso do Itaú há mais de 72 horas$/);
  assert.match(email.corpo, /^tipo: sem_avisos$/m);
  assert.match(email.corpo, /^horas_sem_avisos: 73$/m);
  assert.match(email.corpo, /^O que fazer: /m);
});

test('sem_avisos no script: conta desde o primeiro contato, alerta uma vez por dia e zera com um aviso novo', () => {
  const amb = ambiente();
  const vazio = () => amb.post(envioExemplo3({ avisos: [] }));
  vazio();
  assert.strictEqual(Number(amb.props.ULTIMO_AVISO), AGORA, 'o primeiro contato é o começo da contagem');
  // Nunca chegou aviso: o alerta sai em 24 horas (D10), e não em 72.
  amb.relogio.agora = AGORA + 23 * HORA;
  vazio();
  assert.deepStrictEqual(tipos(amb), []);
  amb.relogio.agora = AGORA + 25 * HORA;
  vazio();
  assert.deepStrictEqual(tipos(amb), ['sem_avisos']);
  assert.ok(alertas(amb).length === 1, 'o alerta vai para a caixa de entrada');
  amb.relogio.agora = AGORA + 30 * HORA;
  vazio();
  assert.deepStrictEqual(tipos(amb), ['sem_avisos'], 'no máximo um por dia');
  amb.relogio.agora = AGORA + 50 * HORA;
  vazio();
  assert.deepStrictEqual(tipos(amb), ['sem_avisos', 'sem_avisos']);
  // Um aviso criado recomeça a contagem, e dali em diante o limite é de 72 horas.
  amb.post(envioExemplo3({ avisos: [avisoExemplo({ hora_chegada: R.horaBrasilIso(amb.relogio.agora) })] }));
  assert.strictEqual(Number(amb.props.ULTIMO_AVISO), amb.relogio.agora);
  assert.strictEqual(amb.props.AVISO_JA_CHEGOU, '1');
  amb.relogio.agora += 50 * HORA;
  const antes = amb.inseridos.length;
  amb.post(envioExemplo3({ avisos: [] }));
  assert.strictEqual(amb.inseridos.length - antes, 0, 'com aviso anterior, 50 horas ainda não alertam');
  amb.relogio.agora += 30 * HORA;
  amb.post(envioExemplo3({ avisos: [] }));
  assert.strictEqual(amb.inseridos.length - antes, 1);
  assert.strictEqual(tipos(amb).pop(), 'sem_avisos');
});

test('R-2: script atualizado que já entregou avisos não é tratado como "nunca chegou aviso"', () => {
  // Antes da 0.6.0 não existia AVISO_JA_CHEGOU: o rastro dos avisos já entregues são os baldes IDS_*.
  const amb = ambiente();
  amb.props.ULTIMO_AVISO = String(AGORA - 5 * HORA);
  amb.props.IDS_a = JSON.stringify({ a1b2c3: [1, Math.floor((AGORA - 5 * HORA) / 60000)] }); // [número do Gmail, minuto]
  assert.strictEqual(amb.props.AVISO_JA_CHEGOU, undefined);
  amb.relogio.agora = AGORA + 25 * HORA;
  amb.post(envioExemplo3({ avisos: [] }));
  assert.deepStrictEqual(tipos(amb), [], '30 horas sem aviso, mas já houve aviso: o limite é de 72 horas');
  assert.strictEqual(amb.props.AVISO_JA_CHEGOU, '1', 'o rastro antigo vira a marca');
  amb.relogio.agora = AGORA + 80 * HORA;
  amb.post(envioExemplo3({ avisos: [] }));
  assert.deepStrictEqual(tipos(amb), ['sem_avisos']);
  // Instalação nova (sem marca e sem IDs) continua com 24 horas, e balde vazio não conta como rastro.
  const nova = ambiente();
  nova.props.IDS_0 = '{}';
  nova.post(envioExemplo3({ avisos: [] }));
  nova.relogio.agora = AGORA + 25 * HORA;
  nova.post(envioExemplo3({ avisos: [] }));
  assert.deepStrictEqual(tipos(nova), ['sem_avisos']);
  assert.strictEqual(nova.props.AVISO_JA_CHEGOU, undefined);
});

test('A-4: planejarAlertas decide tudo de um estado, sem Propriedades nem Gmail', () => {
  const sit = situacaoExemplo(CONTADORES_ZERO);
  const reg = registro(sit);
  const estado = { anterior: reg, ultimos: {}, pendentes: [], ultimoAvisoMs: AGORA - 25 * HORA, marcaAviso: null, ids: {} };
  // Instalação nova: 24 horas.
  let plano = R.planejarAlertas(estado, reg, [], AGORA);
  assert.strictEqual(plano.jaHouveAviso, false);
  assert.deepStrictEqual(plano.alertas.map((x) => x.tipo), ['sem_avisos']);
  // Rastro antigo (R-2) vira "já houve aviso": 72 horas.
  plano = R.planejarAlertas(Object.assign({}, estado, { ids: { a1: [1, 2] } }), reg, [], AGORA);
  assert.strictEqual(plano.jaHouveAviso, true);
  assert.deepStrictEqual(plano.alertas, []);
  // Alerta recusado pelo Gmail volta como pendente, mas só se o tipo não saiu nas últimas 24 horas.
  const pendente = { tipo: 'acesso_desligado' };
  plano = R.planejarAlertas(Object.assign({}, estado, { marcaAviso: '1', pendentes: [pendente] }), reg, [], AGORA);
  assert.deepStrictEqual(plano.alertas.map((x) => x.tipo), ['acesso_desligado']);
  plano = R.planejarAlertas(Object.assign({}, estado, { marcaAviso: '1', pendentes: [pendente], ultimos: { acesso_desligado: AGORA - HORA } }), reg, [], AGORA);
  assert.deepStrictEqual(plano.alertas, []);
});

test('A-4: fecharAlertas guarda a hora dos enviados e os recusados como pendentes', () => {
  const a = { tipo: 'acesso_desligado' };
  const b = { tipo: 'bateria_restrita' };
  const novo = R.fecharAlertas({ ultimos: { sem_avisos: 5 } }, [{ alerta: a, enviado: true }, { alerta: b, enviado: false }], AGORA);
  assert.deepStrictEqual(novo.ultimos, { sem_avisos: 5, acesso_desligado: AGORA });
  assert.deepStrictEqual(novo.falhos, [b]);
  assert.deepStrictEqual(R.fecharAlertas({ ultimos: null }, [], AGORA), { ultimos: {}, falhos: [] });
});

test('R-2: jaChegouAviso olha a marca e os baldes de IDs', () => {
  assert.strictEqual(R.jaChegouAviso('1', {}), true);
  assert.strictEqual(R.jaChegouAviso(null, { x: 1 }), true);
  assert.strictEqual(R.jaChegouAviso(null, {}), false);
  assert.strictEqual(R.jaChegouAviso(undefined, null), false);
  assert.strictEqual(R.jaChegouAviso('0', {}), false);
});

test('R-6: o primeiro resumo do formato 4 não mostra o total desde a instalação como se fosse do dia', () => {
  const sit = situacaoExemplo(Object.assign({}, CONTADORES_ZERO, { itau_vistas: 40, itau_sem_texto: 5, itau_resumo_ignorado: 3, pacotes_parecidos: 1 }));
  const anteriorF3 = Object.assign({}, CONTADORES_ZERO); // guardado pelo resumo do formato 3: sem o funil
  const dia = R.contadoresDoDia(sit, anteriorF3);
  assert.strictEqual(dia.itau_vistas, undefined, 'sem base de comparação, o funil do dia não existe');
  assert.strictEqual(dia.itau_sem_texto, undefined);
  assert.strictEqual(dia.pacotes_parecidos, 1, 'pacotes_parecidos é o número de agora e vale sempre');
  assert.strictEqual(dia.retidos, 0);
  const e = R.montarEmailResumo(null, registro(sit), AGORA, '0.6.1', anteriorF3);
  assert.match(e.corpo, /^itau_vistas: sem_informacao$/m);
  assert.match(e.corpo, /^itau_sem_texto: sem_informacao$/m);
  assert.match(e.corpo, /^itau_resumo_ignorado: sem_informacao$/m);
  assert.match(e.corpo, /^pacotes_parecidos: 1$/m);
  assert.doesNotMatch(e.corpo, /não viraram aviso|não viraram/, 'o "Para olhar" não usa o total desde a instalação');
  assert.match(e.corpo, /app com "itau" no nome que não é o esperado/);
  // O resumo seguinte já tem base (o app guardou o funil) e volta ao normal.
  const base = R.contadoresDe(sit);
  const sit2 = situacaoExemplo(Object.assign({}, CONTADORES_ZERO, { itau_vistas: 46, itau_sem_texto: 6, itau_resumo_ignorado: 3, pacotes_parecidos: 0 }));
  const e2 = R.montarEmailResumo(null, registro(sit2), AGORA, '0.6.1', base);
  assert.match(e2.corpo, /^itau_vistas: 6$/m);
  assert.match(e2.corpo, /^itau_sem_texto: 1$/m);
  // Sem nenhum resumo anterior (null), o total desde a instalação continua valendo, como nos demais contadores.
  assert.match(R.montarEmailResumo(null, registro(sit), AGORA, '0.6.1', null).corpo, /^itau_vistas: 40$/m);
});

test('alerta sem_avisos de quem nunca recebeu aviso: 24 horas, três causas e o funil do formato 4', () => {
  const sit = situacaoExemplo(Object.assign({}, CONTADORES_ZERO, CONTADORES_FUNIL_ZERO, { itau_vistas: 0, itau_sem_texto: 2, pacotes_parecidos: 1 }));
  const reg = registro(sit);
  const ult = (h) => AGORA - h * HORA;
  assert.deepStrictEqual(R.decidirAlertas(reg, reg, [], {}, AGORA, ult(23), false), []);
  const a = R.decidirAlertas(reg, reg, [], {}, AGORA, ult(25), false);
  assert.deepStrictEqual(a.map((x) => x.tipo), ['sem_avisos']);
  assert.strictEqual(a[0].ultimo_aviso, 'nenhum');
  assert.strictEqual(a[0].limite_horas, 24);
  assert.strictEqual(a[0].primeiro_contato, R.horaBrasilIso(ult(25)));
  // Com aviso anterior (ou sem a informação, como nos testes antigos) continua 72 horas.
  assert.deepStrictEqual(R.decidirAlertas(reg, reg, [], {}, AGORA, ult(25), true), []);
  assert.deepStrictEqual(R.decidirAlertas(reg, reg, [], {}, AGORA, ult(25)), []);
  assert.strictEqual(R.decidirAlertas(reg, reg, [], {}, AGORA, ult(73), true)[0].limite_horas, 72);
  const email = R.montarEmailAlerta(a[0], reg, AGORA);
  assert.match(email.assunto, /^\[ITAU-ALERTA\] 10\/12\/2026 14:33 nenhum aviso do Itaú chegou desde o primeiro contato do celular \(24 horas\)$/);
  assert.match(email.corpo, /^ultimo_aviso: nenhum$/m);
  assert.match(email.corpo, /^itau_vistas: 0$/m);
  assert.match(email.corpo, /^itau_sem_texto: 2$/m);
  assert.match(email.corpo, /^pacotes_parecidos: 1$/m);
  for (const causa of ['(1) as notificações do app do Itaú estão desligadas', '(2) o app do Itaú tem outro nome de pacote', '(3) o Itaú manda um formato']) {
    assert.ok(email.corpo.includes(causa), causa);
  }
  // Sem o funil (formato 3), o e-mail sai igual, sem as linhas novas.
  const sem = R.montarEmailAlerta(a[0], registro(situacaoExemplo(CONTADORES_ZERO)), AGORA);
  assert.doesNotMatch(sem.corpo, /^itau_vistas:/m);
});

test('formato 4: o resumo mostra o funil do dia e lista no "Para olhar" o que pede atenção', () => {
  const sit = situacaoExemplo(Object.assign({}, CONTADORES_ZERO, { itau_vistas: 10, itau_sem_texto: 3, itau_resumo_ignorado: 4, pacotes_parecidos: 1 }));
  const antes = Object.assign({}, CONTADORES_ZERO, { itau_vistas: 6, itau_sem_texto: 1, itau_resumo_ignorado: 4, pacotes_parecidos: 0 });
  const e = R.montarEmailResumo(null, registro(sit), AGORA, '0.6.0', antes);
  assert.match(e.corpo, /^itau_vistas: 4$/m);
  assert.match(e.corpo, /^itau_sem_texto: 2$/m, 'a soma vira o do dia');
  assert.match(e.corpo, /^itau_resumo_ignorado: 0$/m);
  assert.match(e.corpo, /^pacotes_parecidos: 1$/m, 'pacotes_parecidos é o número de agora, como retidos');
  assert.match(e.corpo, /Para olhar: .*2 notificações do Itaú chegaram sem texto e não viraram aviso/);
  assert.match(e.corpo, /app com "itau" no nome que não é o esperado/);
  // Formato 3: o resumo continua como era, sem as linhas do funil, e nada novo aparece no "Para olhar".
  const e3 = R.montarEmailResumo(null, registro(situacaoExemplo(CONTADORES_ZERO)), AGORA, '0.6.0', null);
  assert.doesNotMatch(e3.corpo, /^itau_vistas:/m);
  assert.match(e3.corpo, /^Tudo certo\.$/m);
  // O contador guardado para o resumo seguinte leva o funil.
  assert.deepStrictEqual(Object.keys(R.contadoresDe(sit)).sort(), R.CONTADORES.concat(R.CONTADORES_FUNIL).sort());
});

test('formato 4 no script: o envio é aceito e o resumo das 23h usa o funil', () => {
  const amb = ambiente();
  const r = amb.post(envioExemplo4({ avisos: [] }, { itau_vistas: 5, itau_sem_texto: 1 }));
  assert.strictEqual(r.ok, true);
  assert.strictEqual(JSON.parse(amb.props.SITUACAO).situacao.itau_sem_texto, 1);
});

test('resumo mostra os contadores do dia e lista no "Para olhar" os acima de zero', () => {
  const sit = situacaoExemplo(Object.assign({}, CONTADORES_ZERO, {
    descartados_seguranca: 3, valor_alterado: 1, remascarados: 2, retidos: 1, repetidos_ignorados: 4
  }));
  const periodo = { desde_ms: AGORA - 20 * HORA, entregues: 1, seq_min: 5, seq_max: 5 };
  const e = R.montarEmailResumo(periodo, registro(sit), AGORA, '0.4.0', null);
  for (const l of ['descartados_seguranca: 3', 'valor_alterado: 1', 'remascarados: 2', 'retidos: 1', 'repetidos_ignorados: 4']) {
    assert.ok(e.corpo.split('\r\n').includes(l), l);
  }
  const ultima = e.corpo.split('\r\n').filter(Boolean).pop();
  assert.match(ultima, /^Para olhar: /);
  assert.match(ultima, /3 avisos de segurança foram barrados/);
  assert.match(ultima, /1 valor em reais foi mexido pela máscara/);
  assert.match(ultima, /2 avisos foram mascarados de novo/);
  assert.match(ultima, /1 aviso está retido/);
  assert.match(ultima, /4 avisos repetidos foram ignorados/);
});

test('resumo: os quatro contadores somados são do dia (menos o resumo anterior); retidos é o de agora', () => {
  const sit = situacaoExemplo(Object.assign({}, CONTADORES_ZERO, { descartados_seguranca: 5, retidos: 2, repetidos_ignorados: 1 }));
  const antes = Object.assign({}, CONTADORES_ZERO, { descartados_seguranca: 5, retidos: 2, repetidos_ignorados: 1 });
  const e = R.montarEmailResumo(null, registro(sit), AGORA, '0.4.0', antes);
  const linhas = e.corpo.split('\r\n');
  assert.ok(linhas.includes('descartados_seguranca: 0'));
  assert.ok(linhas.includes('repetidos_ignorados: 0'));
  assert.ok(linhas.includes('retidos: 2'));
  const ultima = linhas.filter(Boolean).pop();
  assert.match(ultima, /^Para olhar: 2 avisos estão retidos no celular/);
  // Celular reinstalado (contador caiu): vale o número de agora.
  const e2 = R.montarEmailResumo(null, registro(situacaoExemplo(Object.assign({}, CONTADORES_ZERO, { descartados_seguranca: 1 }))), AGORA, '0.4.0', antes);
  assert.ok(e2.corpo.split('\r\n').includes('descartados_seguranca: 1'));
  // Tudo zerado: tudo certo.
  const e3 = R.montarEmailResumo(null, registro(situacaoExemplo(CONTADORES_ZERO)), AGORA, '0.4.0', null);
  assert.ok(e3.corpo.split('\r\n').includes('descartados_seguranca: 0'));
  assert.ok(!/Para olhar: .*(barrad|mascarad|retid|ignorad|mexid)/.test(e3.corpo));
});

test('enviarResumo guarda os contadores vistos, e o resumo seguinte mostra só o que mudou', () => {
  const amb = ambiente();
  amb.post(envioExemplo3({}, { descartados_seguranca: 2 }));
  amb.ctx.enviarResumo();
  assert.ok(corpoDe(amb.inseridos.slice(-1)[0]).split('\r\n').includes('descartados_seguranca: 2'));
  assert.deepStrictEqual(JSON.parse(amb.props.CONTADORES_RESUMO).descartados_seguranca, 2);
  amb.relogio.agora += 24 * HORA;
  amb.post(envioExemplo3({}, { descartados_seguranca: 3 }));
  amb.ctx.enviarResumo();
  const corpo = corpoDe(amb.inseridos.slice(-1)[0]);
  assert.ok(corpo.split('\r\n').includes('descartados_seguranca: 1'));
});
