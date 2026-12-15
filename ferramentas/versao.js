#!/usr/bin/env node
// Checagem de versão (docs/assinatura.md). Roda em todo envio ao GitHub, no job "Sem cartão nem segredo".
// O Android só atualiza por cima se o versionCode subir, e a publicação cria a tag vX.Y.Z uma vez só. Então:
// - se a versão atual JÁ foi publicada (a tag existe), o app não pode ter mudado desde a tag;
// - se ainda não foi, o versionCode tem que ser maior que o de todas as versões publicadas, e o CHANGELOG
//   precisa da seção "## [X.Y.Z]" (vira o texto da Release).
// Também serve à publicação: `node ferramentas/versao.js nome` imprime o versionName; `notas X.Y.Z` imprime a seção.
'use strict';
const { execFileSync } = require('node:child_process');
const fs = require('node:fs');

// O que muda o APK. Testes e documentos não contam.
const CAMINHOS_DO_APP = [
  'app/src/main', 'app/build.gradle.kts', 'core/src/main', 'core/build.gradle.kts',
  'build.gradle.kts', 'settings.gradle.kts', 'gradle.properties', 'gradle',
];

function lerVersao(textoGradle) {
  const codigo = /versionCode\s*=\s*\(findProperty\("versaoCodigoTeste"\)[^\n]*\?:\s*(\d+)|versionCode\s*=\s*(\d+)/.exec(textoGradle);
  const nome = /versionName\s*=\s*"([^"]+)"/.exec(textoGradle);
  if (!codigo || !nome) throw new Error('não achei versionCode e versionName em app/build.gradle.kts');
  return { codigo: Number(codigo[1] || codigo[2]), nome: nome[1] };
}

function secaoDoChangelog(texto, nome) {
  const linhas = texto.split('\n');
  const inicio = linhas.findIndex((l) => l.startsWith(`## [${nome}]`));
  if (inicio < 0) return null;
  let fim = linhas.findIndex((l, i) => i > inicio && l.startsWith('## ['));
  if (fim < 0) fim = linhas.length;
  return linhas.slice(inicio + 1, fim).join('\n').trim();
}

// atual: {codigo, nome}; publicadas: [{nome, codigo}]; mudouDesdeATag: o app mudou desde a tag da versão atual.
function avaliar({ atual, publicadas, mudouDesdeATag, changelog }) {
  const problemas = [];
  const mesma = publicadas.find((p) => p.nome === atual.nome);
  if (mesma) {
    if (mudouDesdeATag) {
      problemas.push(`o app mudou desde a versão ${atual.nome}, que já foi publicada: suba versionCode e versionName ` +
        'em app/build.gradle.kts e crie a seção dela no CHANGELOG.md');
    }
    return problemas;
  }
  const maior = publicadas.reduce((m, p) => Math.max(m, p.codigo), 0);
  if (atual.codigo <= maior) {
    problemas.push(`versionCode ${atual.codigo} não é maior que ${maior}, o da última versão publicada: ` +
      'o Android recusaria a atualização por cima');
  }
  if (secaoDoChangelog(changelog, atual.nome) === null) {
    problemas.push(`o CHANGELOG.md não tem a seção "## [${atual.nome}]", que vira o texto da Release`);
  }
  return problemas;
}

function git(...args) { return execFileSync('git', args, { encoding: 'utf8' }); }

function publicadasNoGit() {
  return git('tag', '--list', 'v*').split('\n').filter(Boolean).map((tag) => {
    const v = lerVersao(git('show', `${tag}:app/build.gradle.kts`));
    return { nome: tag.slice(1), codigo: v.codigo };
  });
}

function rodar() {
  const atual = lerVersao(fs.readFileSync('app/build.gradle.kts', 'utf8'));
  const publicadas = publicadasNoGit();
  let mudou = false;
  if (publicadas.some((p) => p.nome === atual.nome)) {
    mudou = git('diff', '--name-only', `v${atual.nome}`, 'HEAD', '--', ...CAMINHOS_DO_APP).trim() !== '';
  }
  const problemas = avaliar({ atual, publicadas, mudouDesdeATag: mudou, changelog: fs.readFileSync('CHANGELOG.md', 'utf8') });
  if (problemas.length) {
    console.error('Checagem de versão falhou:\n' + problemas.map((p) => '  - ' + p).join('\n'));
    process.exit(1);
  }
  const ja = publicadas.some((p) => p.nome === atual.nome);
  console.log(`Versão ok: ${atual.nome} (versionCode ${atual.codigo}), ${ja ? 'já publicada e sem mudança no app' : 'ainda não publicada'}; ` +
    `${publicadas.length} versão(ões) publicada(s).`);
}

if (require.main === module) {
  const [comando, arg] = process.argv.slice(2);
  if (comando === 'nome') {
    console.log(lerVersao(fs.readFileSync('app/build.gradle.kts', 'utf8')).nome);
  } else if (comando === 'notas') {
    const s = secaoDoChangelog(fs.readFileSync('CHANGELOG.md', 'utf8'), arg);
    if (s === null) { console.error(`CHANGELOG.md sem a seção [${arg}]`); process.exit(1); }
    console.log(s);
  } else {
    rodar();
  }
}
module.exports = { lerVersao, secaoDoChangelog, avaliar };
