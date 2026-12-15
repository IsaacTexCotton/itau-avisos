'use strict';
// Planilha imitada para os testes: abas como matrizes de valores, gravação e leitura por faixa A1,
// com o mesmo corte das linhas e células vazias do fim que a API do Sheets faz ao ler.

function colunaDe(letras) {
  let n = 0;
  for (const c of letras) n = n * 26 + (c.charCodeAt(0) - 64);
  return n;
}

/** "'Aba'!A2:H32", "'Aba'!A2:A", "Aba!B5" → { aba, c1, l1, c2, l2 } (l2 Infinity quando aberta). */
function lerFaixa(faixa) {
  const m = /^(?:'((?:[^']|'')+)'|([^!]+))!([A-Z]+)(\d*)(?::([A-Z]+)(\d*))?$/.exec(faixa);
  if (!m) throw new Error('faixa inválida: ' + faixa);
  const aba = (m[1] || m[2]).replace(/''/g, "'");
  const c1 = colunaDe(m[3]), l1 = m[4] ? Number(m[4]) : 1;
  const c2 = m[5] ? colunaDe(m[5]) : c1;
  const l2 = m[5] ? (m[6] ? Number(m[6]) : Infinity) : l1;
  return { aba, c1, l1, c2, l2 };
}

function criarPlanilhaFalsa(abasIniciais, linhasGrade = 5000) {
  const abas = {};
  const grade = {};
  for (const [nome, valores] of Object.entries(abasIniciais || {})) {
    abas[nome] = valores.map((r) => r.slice());
    grade[nome] = linhasGrade;
  }
  function escrever(faixa, valores) {
    const f = lerFaixa(faixa);
    if (!abas[f.aba]) throw new Error('aba não existe: ' + f.aba);
    const linhas = valores.length;
    if (f.l1 + linhas - 1 > grade[f.aba]) throw new Error('Range exceeds grid limits');
    for (let i = 0; i < linhas; i++) {
      const r = f.l1 - 1 + i;
      while (abas[f.aba].length <= r) abas[f.aba].push([]);
      const row = abas[f.aba][r];
      valores[i].forEach((v, j) => {
        const c = f.c1 - 1 + j;
        while (row.length <= c) row.push('');
        row[c] = v;
      });
    }
  }
  function limpar(faixa) {
    const f = lerFaixa(faixa);
    const rows = abas[f.aba];
    for (let r = f.l1 - 1; r < Math.min(rows.length, f.l2); r++) {
      for (let c = f.c1 - 1; c < Math.min(rows[r].length, f.c2); c++) rows[r][c] = '';
    }
  }
  function ler(faixa) {
    const f = lerFaixa(faixa.includes('!') ? faixa : "'" + faixa + "'!A1:ZZ");
    const rows = abas[f.aba] || [];
    const saida = [];
    for (let r = f.l1 - 1; r < Math.min(rows.length, f.l2); r++) {
      const row = (rows[r] || []).slice(f.c1 - 1, f.c2);
      while (row.length && (row[row.length - 1] === '' || row[row.length - 1] === undefined)) row.pop();
      saida.push(row);
    }
    while (saida.length && saida[saida.length - 1].length === 0) saida.pop();
    return saida;
  }
  function aplicar(r) {
    (r.gravar || []).forEach((g) => escrever(g.range, g.values));
    (r.limpar || []).forEach(limpar);
  }
  return { abas, grade, escrever, limpar, ler, aplicar, lerFaixa };
}

module.exports = { criarPlanilhaFalsa, lerFaixa, colunaDe };
