'use strict';
// Tarefa 3.4: resumo diário e e-mails de alerta, com a situação que o app manda em cada envio (formato_envio 2).
const test = require('node:test');
const assert = require('node:assert');
const R = require('../src/Regras.js');
const { avisoExemplo, envioExemplo, situacaoExemplo, envioExemplo2 } = require('./exemplos.js');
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
  assert.match(c, /^versao_script: 0.3.1$/m);
  // O período recomeça: o resumo do dia seguinte não repete os dois avisos.
  amb.relogio.agora += 24 * HORA;
  amb.ctx.enviarResumo();
  assert.match(corpoDe(amb.inseridos[3]), /^avisos_entregues: 0$/m);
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

// Revisão de 11/12/2026: uma quebra de linha num valor vindo do celular criava um campo falso no e-mail.
test('valor do celular com quebra de linha fica numa linha só no alerta e no resumo', () => {
  const r = registro(situacaoExemplo({ acesso_notificacoes: false, versao_sistema: 'OS1\ntipo: resumo' }), { versao_app: '0.3.7\nx: y' });
  const alerta = R.montarEmailAlerta({ tipo: 'acesso_desligado' }, r, AGORA).corpo;
  assert.strictEqual((alerta.match(/^tipo: /mg) || []).length, 1);
  assert.match(alerta, /^versao_sistema: OS1 \/ tipo: resumo$/m);
  const resumo = R.montarEmailResumo(null, r, AGORA, '0.3.1').corpo;
  assert.strictEqual((resumo.match(/^tipo: /mg) || []).length, 1);
  assert.match(resumo, /^versao_app: 0.3.7 \/ x: y$/m);
});

test('instalarGatilhos põe o resumo das 23h e o silêncio, sem duplicar', () => {
  const amb = ambiente();
  amb.ctx.instalarGatilhos();
  amb.ctx.instalarGatilhos();
  assert.deepStrictEqual(amb.gatilhos.map((g) => g.nome + '@' + (g.hora === undefined ? 'cada hora' : g.hora)).sort(),
    ['enviarResumo@23', 'verificarSilencio@cada hora']);
});
