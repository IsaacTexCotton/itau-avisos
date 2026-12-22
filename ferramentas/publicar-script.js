#!/usr/bin/env node
// Publica o script do Google (script/src) sozinho, pela API do Apps Script. Guia: docs/publicar-script.md.
// Usado só pelo workflow "Publicar script". Sem dependências: a autorização do Isaac não passa por código de terceiros.
//
// Ordem: lê o que está no Google, para antes de mexer se algo não bate, troca os arquivos, cria uma versão, atualiza a MESMA
// implantação (o endereço do app não muda) e confere. Se algo falhar depois de mexer, volta ao que estava.
//
// O registro do GitHub é público: nada do que o Google responde é escrito nele, só números de versão e textos daqui.
'use strict';
const fs = require('node:fs');
const path = require('node:path');

const ESCOPOS = ['https://www.googleapis.com/auth/script.projects', 'https://www.googleapis.com/auth/script.deployments'];
const TOLERADOS = ['openid', 'https://www.googleapis.com/auth/userinfo.email', 'https://www.googleapis.com/auth/userinfo.profile'];
const API = 'https://script.googleapis.com/v1/projects/';
const GUIA = 'Veja docs/publicar-script.md.';

/** Falha com texto nosso, que pode ir para o registro público. */
class Falha extends Error {}

/* ---------- Segredos ---------- */

function lerAutorizacao(texto) {
  const falha = new Falha(`O segredo SCRIPT_AUTORIZACAO não tem o conteúdo esperado: cole nele tudo o que o comando mostrou, de { a }. ${GUIA}`);
  let c;
  try {
    // O terminal pode ter quebrado uma linha comprida no meio; nenhum valor daqui tem quebra de linha.
    const j = JSON.parse(String(texto).replace(/[\r\n]/g, ''));
    c = (j.tokens && j.tokens.default) || j;
  } catch { throw falha; }
  if (!['client_id', 'client_secret', 'refresh_token'].every((k) => typeof c[k] === 'string' && /^[\x21-\x7e]+$/.test(c[k]))) throw falha;
  return { client_id: c.client_id, client_secret: c.client_secret, refresh_token: c.refresh_token };
}

function lerIdScript(texto) {
  const t = String(texto).trim();
  const id = (/^https:\/\/script\.google\.com\/(?:.*\/)?(?:projects|d)\/([\w-]{30,})(?:[/?#]|$)/.exec(t) || /^([\w-]{30,})$/.exec(t) || [])[1];
  if (!id || id.startsWith('AKfyc')) throw new Falha(`O segredo SCRIPT_ID não parece o endereço do editor nem o ID do script. ${GUIA}`);
  return id;
}

function lerIdImplantacao(texto) {
  const t = String(texto).trim();
  const id = (/^https:\/\/script\.google\.com\/macros\/(?:.*\/)?s\/(AKfyc[\w-]{20,})\/exec$/.exec(t) || /^(AKfyc[\w-]{20,})$/.exec(t) || [])[1];
  if (!id) throw new Falha(`O segredo SCRIPT_IMPLANTACAO não parece o endereço do app da Web (termina em /exec). ${GUIA}`);
  return id;
}

/* ---------- Arquivos ---------- */

/** Os arquivos do projeto, no formato da API (nome sem extensão). */
function lerArquivos(pasta) {
  return fs.readdirSync(pasta).filter((n) => n.endsWith('.js') || n === 'appsscript.json').sort().map((n) => ({
    name: n.replace(/\.(js|json)$/, ''),
    type: n.endsWith('.js') ? 'SERVER_JS' : 'JSON',
    source: fs.readFileSync(path.join(pasta, n), 'utf8'),
  }));
}

/** "Código" (o nome que o editor em português dá ao primeiro arquivo) é o mesmo arquivo que "Codigo". */
const nomeSimples = (n) => String(n).normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase();
const texto = (s) => String(s).replace(/\r\n?/g, '\n').trimEnd();

/** JSON em ordem fixa, para comparar o manifesto sem ligar para espaço nem ordem. */
function ordenado(v) {
  if (Array.isArray(v)) return v.map(ordenado).sort((a, b) => (JSON.stringify(a) < JSON.stringify(b) ? -1 : 1));
  if (v && typeof v === 'object') return Object.fromEntries(Object.keys(v).sort().map((k) => [k, ordenado(v[k])]));
  return v;
}

function manifesto(arquivos) {
  const f = arquivos.find((a) => a.type === 'JSON');
  try { return JSON.parse(f.source); } catch { throw new Falha('O appsscript.json não pôde ser lido.'); }
}

const forma = (f) => `${nomeSimples(f.name)}\n${f.type}\n${f.type === 'JSON' ? JSON.stringify(ordenado(manifesto([f]))) : texto(f.source)}`;
const iguais = (a, b) => JSON.stringify(a.map(forma).sort()) === JSON.stringify(b.map(forma).sort());

function versaoDoScript(arquivos) {
  const m = arquivos.map((f) => /^var VERSAO_SCRIPT = '(\d+\.\d+\.\d+)';/m.exec(f.source)).find(Boolean);
  if (!m) throw new Falha('Não achei VERSAO_SCRIPT em script/src/Codigo.js.');
  return m[1];
}

/** Para antes de mexer se a troca apagaria um arquivo ou pediria uma permissão que só o Isaac pode aceitar. */
function conferirAntes(noGoogle, novos) {
  const nossos = new Set(novos.map((f) => nomeSimples(f.name)));
  const vistos = new Set();
  let estranhos = 0;
  for (const f of noGoogle) {
    const n = nomeSimples(f.name);
    if (!nossos.has(n) || vistos.has(n)) estranhos++;
    vistos.add(n);
  }
  if (estranhos) {
    throw new Falha(`O projeto no Google tem ${estranhos} arquivo(s) que não estão no repositório, e publicar os apagaria. ` +
      `No editor do script deve haver só: ${novos.map((f) => f.name).join(', ')}. Apague ou guarde o que sobra e rode de novo. Nada foi mudado.`);
  }
  const tem = new Set(manifesto(noGoogle).oauthScopes || []);
  if ((manifesto(novos).oauthScopes || []).some((e) => !tem.has(e))) {
    throw new Falha('Esta versão do script pede uma permissão nova do Google, que só o Isaac pode aceitar, no editor. ' +
      `${GUIA} (parte "Permissão nova"). Nada foi mudado.`);
  }
}

/* ---------- Conversa com o Google ---------- */

/** Pede e devolve {status, corpo}. Repete só o que pode ser repetido sem efeito (429, erro 5xx ou queda da rede). */
async function pedir({ fetch, dormir }, url, opcoes, repetir) {
  for (let i = 0; ; i++) {
    let status = 0, corpo = null;
    try {
      const r = await fetch(url, { ...opcoes, signal: AbortSignal.timeout(60000) });
      status = r.status;
      const t = await r.text();
      try { corpo = JSON.parse(t); } catch { /* resposta que não é JSON fica como null */ }
    } catch { status = 0; }
    const passageiro = status === 0 || status === 429 || status >= 500;
    if (!passageiro || !repetir || i === 2) return { status, corpo };
    await dormir(3000 * (i + 1));
  }
}

async function entrar(meios, cred) {
  const { status, corpo } = await pedir(meios, 'https://oauth2.googleapis.com/token', {
    method: 'POST',
    headers: { 'content-type': 'application/x-www-form-urlencoded' },
    body: new URLSearchParams({ ...cred, grant_type: 'refresh_token' }).toString(),
  }, true);
  if (corpo && corpo.error === 'invalid_grant') throw new Falha(`A autorização do Google venceu ou foi cancelada: faça a autorização de novo. ${GUIA}`);
  if (status !== 200 || !corpo || !corpo.access_token) throw new Falha(`O Google não aceitou a autorização (resposta ${status}). ${GUIA}`);
  meios.mascarar(corpo.access_token);
  const dados = String(corpo.scope || '').split(' ').filter(Boolean);
  if (!ESCOPOS.every((e) => dados.includes(e))) throw new Falha(`A autorização não tem as duas permissões pedidas: refaça e marque as duas caixas na tela do Google. ${GUIA}`);
  if (dados.some((e) => !ESCOPOS.includes(e) && !TOLERADOS.includes(e))) throw new Falha(`A autorização permite mais do que o necessário: refaça com o comando do guia. ${GUIA}`);
  return corpo.access_token;
}

function cliente(meios, acesso, idScript) {
  return async (metodo, caminho, dados, { repetir = true } = {}) => {
    const { status, corpo } = await pedir(meios, API + idScript + caminho, {
      method: metodo,
      headers: { authorization: `Bearer ${acesso}`, 'content-type': 'application/json' },
      body: dados && JSON.stringify(dados),
    }, repetir);
    if (status === 200 && corpo) return corpo;
    const mensagem = String((corpo && corpo.error && corpo.error.message) || '');
    if (/has not enabled the Apps Script API/i.test(mensagem)) throw new Falha(`A opção "API do Google Apps Script" está desligada na conta: ligue em script.google.com/home/usersettings. ${GUIA}`);
    if (status === 404) throw new Falha(`O Google não achou o projeto ou a implantação: confira SCRIPT_ID e SCRIPT_IMPLANTACAO. ${GUIA}`);
    if (status === 403) throw new Falha(`A conta autorizada não pode mexer neste projeto: confira se é a conta dona do script. ${GUIA}`);
    throw new Falha(`O Google respondeu ${status || 'nada'} ao pedido (${metodo} ${caminho.split(/[/?]/)[1]}).`);
  };
}

/** O endereço do app responde? Manda um pedido vazio, sem chave: o script recusa antes de ler ou gravar qualquer coisa. */
async function responde(meios, idImplantacao) {
  for (let i = 0; i < 3; i++) {
    if (i) await meios.dormir(5000);
    const { corpo } = await pedir(meios, `https://script.google.com/macros/s/${idImplantacao}/exec`, {
      method: 'POST', headers: { 'content-type': 'application/json' }, body: '{}',
    }, false);
    if (corpo && corpo.ok === false && typeof corpo.erro === 'string') return true;
  }
  return false;
}

/* ---------- Publicação ---------- */

/**
 * Esta versão do script já foi enviada e não ficou no ar (desfeita sozinha, desfeita à mão ou cortada no meio)? Então ela não volta ao ar sozinha
 * no próximo envio à main, que pode nem ser do script: só pelo botão.
 */
async function jaDesfeita(api, script, noAr) {
  let pagina = '';
  do {
    const r = await api('GET', `/versions?pageSize=200${pagina && `&pageToken=${encodeURIComponent(pagina)}`}`);
    if ((r.versions || []).some((v) => v.versionNumber !== noAr && String(v.description || '').startsWith(`Script ${script} (`))) return true;
    pagina = r.nextPageToken;
  } while (pagina);
  return false;
}

async function publicar({ env, arquivos, commit, peloBotao = false, fetch, dormir, registrar, mascarar }) {
  const faltam = ['SCRIPT_AUTORIZACAO', 'SCRIPT_ID', 'SCRIPT_IMPLANTACAO'].filter((n) => !String(env[n] || '').trim());
  if (faltam.length) throw new Falha(`O script não foi publicado: falta guardar no GitHub ${faltam.join(', ')}. ${GUIA}`);
  const cred = lerAutorizacao(env.SCRIPT_AUTORIZACAO);
  const idScript = lerIdScript(env.SCRIPT_ID);
  const idImplantacao = lerIdImplantacao(env.SCRIPT_IMPLANTACAO);
  [cred.refresh_token, cred.client_secret, idScript, idImplantacao].forEach(mascarar);

  const meios = { fetch, dormir, mascarar };
  const api = cliente(meios, await entrar(meios, cred), idScript);
  const script = versaoDoScript(arquivos);
  const caminhoImplantacao = `/deployments/${idImplantacao}`;
  const implantar = (versao, descricao) => api('PUT', caminhoImplantacao, {
    deploymentConfig: { scriptId: idScript, versionNumber: versao, manifestFileName: 'appsscript', description: descricao },
  });

  const implantacao = await api('GET', caminhoImplantacao);
  const config = implantacao.deploymentConfig || {};
  const anterior = config.versionNumber;
  if (!anterior || !(implantacao.entryPoints || []).some((p) => p.entryPointType === 'WEB_APP')) {
    throw new Falha(`SCRIPT_IMPLANTACAO não é a implantação do app da Web: use o endereço que termina em /exec. ${GUIA}`);
  }
  const noEditor = (await api('GET', '/content')).files || [];
  const noAr = (await api('GET', `/content?versionNumber=${anterior}`)).files || [];
  if (iguais(noEditor, arquivos) && iguais(noAr, arquivos)) {
    registrar(`::notice::Nada a publicar: o script ${script} já está no ar (versão ${anterior} no Google).`);
    if (!(await responde(meios, idImplantacao))) registrar('::warning::O endereço do app não respondeu daqui: abra a tela Gastos no app para conferir.');
    return { publicado: false, script, versao: anterior };
  }
  conferirAntes(noEditor, arquivos);
  if (!peloBotao && await jaDesfeita(api, script, anterior)) {
    throw new Falha(`O script ${script} já foi enviado antes e não ficou no ar, então não volta sozinho. Para tentar de novo, use o botão ` +
      `"Run workflow"; se ele tem um erro, corrija e suba o número da versão. Nada foi mudado agora` +
      `${iguais(noEditor, noAr) ? '' : ', mas o código do editor está diferente do que está no ar: resolva logo, porque os gatilhos usam o do editor'}. ${GUIA}`);
  }

  const respondiaAntes = await responde(meios, idImplantacao);
  if (!iguais(noEditor, noAr)) {
    const copia = await api('POST', '/versions', { description: 'Cópia do editor antes da publicação automática' }, { repetir: false });
    registrar(`O editor tinha mudanças que não estavam em nenhuma versão: guardei uma cópia (versão ${copia.versionNumber}).`);
  }

  let nova;
  try {
    await api('PUT', '/content', { files: arquivos });
    nova = (await api('POST', '/versions', { description: `Script ${script} (${commit})` }, { repetir: false })).versionNumber;
    await implantar(nova, `Script ${script}`);
    const depois = await api('GET', caminhoImplantacao);
    const gravado = (await api('GET', `/content?versionNumber=${nova}`)).files || [];
    if ((depois.deploymentConfig || {}).versionNumber !== nova || !iguais(gravado, arquivos)) throw new Falha('O que ficou no Google não é o que foi enviado.');
    await dormir(10000); // o Google pode servir a versão antiga por alguns segundos, e ela responderia bem
    if (respondiaAntes && !(await responde(meios, idImplantacao))) throw new Falha('O endereço do app parou de responder depois da troca.');
  } catch (e) {
    const motivo = e instanceof Falha ? e.message : 'Erro inesperado.';
    // Primeiro o endereço que o app usa, depois o editor (os gatilhos rodam o que está nele); um não impede o outro.
    // Se o editor já tinha o código novo (uma publicação cortada no meio), o que volta é o que estava no ar.
    const antigos = (iguais(noEditor, arquivos) ? noAr : noEditor).map(({ name, type, source }) => ({ name, type, source }));
    const presos = [];
    await implantar(anterior, config.description || '').catch(() => presos.push('o endereço do app'));
    await api('PUT', '/content', { files: antigos }).catch(() => presos.push('os arquivos do editor'));
    if (presos.length) throw new Falha(`${motivo} E não consegui desfazer ${presos.join(' nem ')}: volte à mão para a versão ${anterior}. ${GUIA} (parte "Voltar atrás").`);
    throw new Falha(`${motivo} O script voltou ao que estava (versão ${anterior}).`);
  }
  if (!respondiaAntes) registrar('::warning::Publicado, mas o endereço não respondeu daqui nem antes nem depois da troca: abra a tela Gastos no app para conferir.');
  registrar(`::notice::Script ${script} publicado (versão ${nova} no Google; a anterior era a ${anterior}). O endereço do app é o mesmo.`);
  return { publicado: true, script, versao: nova, anterior };
}

if (require.main === module) {
  const noGithub = process.env.GITHUB_ACTIONS === 'true';
  publicar({
    env: process.env,
    arquivos: lerArquivos(path.join(__dirname, '../script/src')),
    commit: String(process.env.SHA || 'local').slice(0, 7),
    peloBotao: process.env.GITHUB_EVENT_NAME === 'workflow_dispatch',
    fetch: globalThis.fetch,
    dormir: (ms) => new Promise((r) => { setTimeout(r, ms); }),
    registrar: (l) => console.log(l),
    mascarar: (v) => { if (noGithub) console.log(`::add-mask::${v}`); },
  }).catch((e) => {
    // Só os nossos textos: a mensagem de um erro qualquer poderia trazer um endereço ou uma resposta do Google.
    console.log(`::error::${e instanceof Falha ? e.message : `Erro inesperado (${e && e.name}).`}`);
    process.exitCode = 1;
  });
}

module.exports = { publicar, lerAutorizacao, lerIdScript, lerIdImplantacao, lerArquivos, ESCOPOS };
