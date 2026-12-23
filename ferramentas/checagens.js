#!/usr/bin/env node
// Checagens que rodam em todo envio ao GitHub. Sem dependências.
// 1. Nenhum número com cara de cartão escrito em arquivo do repositório.
// 2. Nenhum segredo (chave do script, token, senha) escrito em arquivo.
// 3. Nenhum arquivo que só deve existir na máquina (local.properties, .env, chaves).
// 4. Nenhum Logger.log / console.log que escreva a chave (o registro de execuções do Google guarda tudo).
'use strict';
const { execSync } = require('node:child_process');
const fs = require('node:fs');

const BINARIOS = /\.(jar|png|jpg|jpeg|webp|gif|ico|apk|aab|keystore|jks|zip)$/i;
const PROIBIDOS = [/(^|\/)local\.properties$/, /(^|\/)\.env(\..*)?$/, /\.(jks|keystore|p12|pem)$/i, /(^|\/)\.clasp(rc)?\.json$/];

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
  // Publicação do script (docs/publicar-script.md): ID da implantação e autorizações do Google.
  /\bAKfyc[A-Za-z0-9_\-]{30,}/, /\b1\/\/0[A-Za-z0-9_\-]{30,}/, /\bya29\.[A-Za-z0-9_\-]{20,}/, /\bGOCSPX-[A-Za-z0-9_\-]{20,}/,
];

function pareceSegredo(linha) { return SEGREDO.some((r) => r.test(linha)); }

// Linha que escreve no registro (Logger.log, console.log/info/warn/error/debug) e cita a chave.
const LOG_COM_CHAVE = /\b(Logger\.log|console\.(log|info|warn|error|debug))\s*\(.*chave/i;

function logaChave(linha) { return LOG_COM_CHAVE.test(linha); }

function rodar() {
const arquivos = execSync('git ls-files -z --cached --others --exclude-standard', { encoding: 'utf8' })
  .split('\0').filter(Boolean);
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
    if (pareceSegredo(linha)) problemas.push(`${arq}:${i + 1}: parece um segredo`);
    if (!/(^|\/)checagens(\.test)?\.js$/.test(arq) && logaChave(linha)) problemas.push(`${arq}:${i + 1}: escreve a chave no registro (Logger.log/console.log)`);
  });
}

if (problemas.length) {
  console.error('Checagens falharam:\n' + problemas.map((p) => '  - ' + p).join('\n'));
  process.exit(1);
}
console.log(`Checagens ok: ${arquivos.length} arquivos sem número de cartão nem segredo.`);
}

if (require.main === module) rodar();
module.exports = { logaChave, pareceSegredo };
