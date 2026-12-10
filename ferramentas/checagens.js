#!/usr/bin/env node
// Checagens que rodam em todo envio ao GitHub. Sem dependências.
// 1. Nenhum número com cara de cartão escrito em arquivo do repositório.
// 2. Nenhum segredo (chave do script, token, senha) escrito em arquivo.
// 3. Nenhum arquivo que só deve existir na máquina (local.properties, .env, chaves).
'use strict';
const { execSync } = require('node:child_process');
const fs = require('node:fs');

const arquivos = execSync('git ls-files -z --cached --others --exclude-standard', { encoding: 'utf8' })
  .split('\0').filter(Boolean);

const BINARIOS = /\.(jar|png|jpg|jpeg|webp|gif|ico|apk|aab|keystore|jks|zip)$/i;
const PROIBIDOS = [/(^|\/)local\.properties$/, /(^|\/)\.env(\..*)?$/, /\.(jks|keystore|p12|pem)$/i, /(^|\/)\.clasprc\.json$/];

function luhnValido(d) {
  let soma = 0, dobra = false;
  for (let i = d.length - 1; i >= 0; i--) {
    let n = d.charCodeAt(i) - 48;
    if (dobra) { n *= 2; if (n > 9) n -= 9; }
    soma += n; dobra = !dobra;
  }
  return soma % 10 === 0;
}

// Cartões começam com 2 a 6 e têm 13 a 19 dígitos que passam no dígito verificador (Luhn).
// Carimbos de hora em milissegundos começam com 1 e não entram.
const NUMERO = /(?<![\d.])[2-6](?:[ -]?\d){12,18}(?![\d.])/g;
const SEGREDO = [
  /\b(chave|CHAVE|secret|SECRET|token|TOKEN|senha|SENHA|password|PASSWORD|api[_-]?key|API[_-]?KEY)\b\s*[:=]\s*["'][A-Za-z0-9+/_\-]{24,}["']/,
  /ghp_[A-Za-z0-9]{30,}/, /github_pat_[A-Za-z0-9_]{30,}/, /AIza[0-9A-Za-z_\-]{30,}/,
  /-----BEGIN [A-Z ]*PRIVATE KEY-----/,
  /script\.google\.com\/macros\/s\/[A-Za-z0-9_\-]{20,}/,
];

const problemas = [];
for (const arq of arquivos) {
  if (PROIBIDOS.some((r) => r.test(arq))) problemas.push(`${arq}: este arquivo não pode ir para o repositório`);
  if (BINARIOS.test(arq) || !fs.existsSync(arq)) continue;
  const texto = fs.readFileSync(arq, 'utf8');
  texto.split('\n').forEach((linha, i) => {
    for (const m of linha.matchAll(NUMERO)) {
      const d = m[0].replace(/\D/g, '');
      if (luhnValido(d)) problemas.push(`${arq}:${i + 1}: número com cara de cartão`);
    }
    for (const r of SEGREDO) if (r.test(linha)) problemas.push(`${arq}:${i + 1}: parece um segredo`);
  });
}

if (problemas.length) {
  console.error('Checagens falharam:\n' + problemas.map((p) => '  - ' + p).join('\n'));
  process.exit(1);
}
console.log(`Checagens ok: ${arquivos.length} arquivos sem número de cartão nem segredo.`);
