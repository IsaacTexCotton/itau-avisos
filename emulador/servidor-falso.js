#!/usr/bin/env node
'use strict';
// Servidor falso do Google para o emulador (etapa 2 da tarefa 3.6, docs/proposta-emulador.md).
// - Roda o Codigo.js e o Regras.js verdadeiros do script, com o Gmail imitado de script/test/ambiente.js.
// - Responde como o Apps Script: POST recebe 302 e a resposta vem no GET do endereço seguinte.
// - Um proxy leva script.google.com até aqui e repassa todo o resto de verdade (o Android valida a
//   rede por ele). O emulador usa o proxy por `settings put global http_proxy 10.0.2.2:PORTA`.
// Uso: CHAVE_TESTE=... node servidor-falso.js <certificado.pem> <chave-do-certificado.pem> <registro.log>
// Nenhuma chave nem endereço real: o certificado e a chave do script são sorteados a cada rodada.
const fs = require('node:fs');
const http = require('node:http');
const https = require('node:https');
const net = require('node:net');
const path = require('node:path');
const { ambiente, assuntoDe } = require(path.join(__dirname, '..', 'script', 'test', 'ambiente.js'));

const [certArq, chaveArq, logArq] = process.argv.slice(2);
const CHAVE = process.env.CHAVE_TESTE;
if (!certArq || !chaveArq || !logArq || !CHAVE) {
  console.error('uso errado: veja a linha "Uso" no começo deste arquivo');
  process.exit(2);
}
const PORTA_TLS = 8443;
const PORTA_PROXY = 8888;

const amb = ambiente();
amb.props.CHAVE = CHAVE;

function registrar(linha) {
  fs.appendFileSync(logArq, new Date().toISOString() + ' ' + linha + '\n');
}

const respostas = new Map();
let contador = 0;

const tls = https.createServer({ cert: fs.readFileSync(certArq), key: fs.readFileSync(chaveArq) }, (req, res) => {
  if (req.method === 'POST') {
    const partes = [];
    req.on('data', (c) => partes.push(c));
    req.on('end', () => {
      let resposta;
      let resumo = '';
      try {
        const corpo = JSON.parse(Buffer.concat(partes).toString('utf8'));
        amb.relogio.agora = Date.now();
        const antes = amb.inseridos.length;
        resposta = amb.post(corpo);
        const lote = Array.isArray(corpo.avisos) ? corpo.avisos.length : -1;
        // Avisos entregues (resultado "criado") e e-mails novos de qualquer tipo (o script também cria
        // e-mails de alerta, que não são avisos).
        const avisosCriados = (resposta.resultados || []).filter((r) => r.situacao === 'criado').length;
        const assuntos = amb.inseridos.slice(antes).map((m) => assuntoDe(m)).join(' | ');
        // Textos e pacotes de origem dos avisos do pedido (inventados no teste; já mascarados pelo app), numa linha só.
        const lista = Array.isArray(corpo.avisos) ? corpo.avisos : [];
        const textos = lista.map((a) => String(a.texto).replace(/\n/g, ' / ')).join(' || ');
        const origens = lista.map((a) => a.origem).join(',');
        resumo = `formato=${corpo.formato_envio} avisos=${lote} ok=${resposta.ok} erro=${resposta.erro || '-'} ` +
          `avisos_criados=${avisosCriados} autoteste=${(corpo.situacao && corpo.situacao.autoteste) || '-'} emails_novos=${amb.inseridos.length - antes} assuntos=[${assuntos}] origens=[${origens}] textos=[${textos}]`;
      } catch (e) {
        resposta = { ok: false, erro: 'formato_invalido' };
        resumo = 'corpo ilegível';
      }
      registrar('POST ' + resumo);
      const n = ++contador;
      respostas.set(n, JSON.stringify(resposta));
      res.writeHead(302, { Location: `/macros/echo?user_content_key=teste${n}` });
      res.end();
    });
  } else {
    const n = Number(new URL(req.url, 'https://script.google.com').searchParams.get('user_content_key').replace('teste', ''));
    registrar('GET resposta ' + n);
    res.writeHead(200, { 'Content-Type': 'application/json; charset=utf-8' });
    res.end(respostas.get(n) || '{}');
  }
});
tls.listen(PORTA_TLS, '127.0.0.1', () => registrar('servidor falso no ar'));

// Proxy: CONNECT para script.google.com vai ao servidor falso; o resto vai ao destino de verdade.
const proxy = http.createServer((req, res) => {
  const alvo = new URL(req.url);
  const saida = http.request(
    { host: alvo.hostname, port: alvo.port || 80, path: alvo.pathname + alvo.search, method: req.method, headers: req.headers },
    (r) => { res.writeHead(r.statusCode, r.headers); r.pipe(res); }
  );
  saida.on('error', () => { res.writeHead(502); res.end(); });
  req.pipe(saida);
});
proxy.on('connect', (req, socket, head) => {
  const [host, porta] = req.url.split(':');
  const destino = host === 'script.google.com'
    ? net.connect(PORTA_TLS, '127.0.0.1')
    : net.connect(Number(porta) || 443, host);
  destino.on('connect', () => {
    socket.write('HTTP/1.1 200 Connection Established\r\n\r\n');
    if (head && head.length) destino.write(head);
    destino.pipe(socket);
    socket.pipe(destino);
  });
  const fechar = () => { socket.destroy(); destino.destroy(); };
  destino.on('error', fechar);
  socket.on('error', fechar);
});
proxy.listen(PORTA_PROXY, '0.0.0.0', () => registrar('proxy no ar'));
