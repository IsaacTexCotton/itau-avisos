/**
 * Prova da permissão mínima (tarefa 1 do plano da planilha). Roda num projeto SEPARADO do Apps Script,
 * nunca no projeto do Avisos Itaú. Só pede o escopo drive.file: o projeto enxerga apenas as planilhas que
 * ele mesmo criar. Não lê nem grava nada do Gmail nem de outros arquivos do Drive.
 *
 * 1. provarPlanilha: cria "Avisos Itaú (prova)", grava linhas de exemplo inventadas, lê de volta e confere.
 * 2. provarDeNovo: reabre a mesma planilha numa execução nova (o acesso continua) e confere de novo.
 * Depois: apague a planilha no Drive e o projeto de prova em script.google.com.
 */

var ABA = 'Teste';

function provarPlanilha() {
  var criada = Sheets.Spreadsheets.create({
    properties: { title: 'Avisos Itaú (prova)', locale: 'pt_BR', timeZone: 'America/Sao_Paulo' },
    sheets: [{ properties: { title: ABA, gridProperties: { rowCount: 50, columnCount: 6, frozenRowCount: 1 } } }]
  });
  var id = criada.spreadsheetId;
  var abaId = criada.sheets[0].properties.sheetId;
  PropertiesService.getScriptProperties().setProperty('PROVA_ID', id);

  // Data de 10/12/2026 14:32 (Brasília) como número de série; texto que começa com "=" tem de ficar texto.
  var serie = (Date.parse('2026-12-10T14:32:00-03:00') - 3 * 3600000) / 86400000 + 25569;
  Sheets.Spreadsheets.Values.update({ values: [['Data', 'Valor', 'Quem', 'Categoria']] }, id, ABA + '!A1:D1',
    { valueInputOption: 'RAW' });
  Sheets.Spreadsheets.Values.append({ values: [
    [serie, -45.9, '=NOME INVENTADO', ''],
    [serie + 1, 1200, 'Outro nome inventado', '']
  ] }, id, ABA + '!A1:D1', { valueInputOption: 'RAW', insertDataOption: 'INSERT_ROWS' });

  Sheets.Spreadsheets.batchUpdate({ requests: [
    { repeatCell: { range: { sheetId: abaId, startRowIndex: 1, startColumnIndex: 0, endColumnIndex: 1 },
      cell: { userEnteredFormat: { numberFormat: { type: 'DATE_TIME', pattern: 'dd/mm/yyyy hh:mm' } } },
      fields: 'userEnteredFormat.numberFormat' } },
    { repeatCell: { range: { sheetId: abaId, startRowIndex: 1, startColumnIndex: 1, endColumnIndex: 2 },
      cell: { userEnteredFormat: { numberFormat: { type: 'CURRENCY', pattern: '"R$" #,##0.00' } } },
      fields: 'userEnteredFormat.numberFormat' } },
    { setDataValidation: { range: { sheetId: abaId, startRowIndex: 1, endRowIndex: 50, startColumnIndex: 3, endColumnIndex: 4 },
      rule: { condition: { type: 'ONE_OF_LIST', values: [{ userEnteredValue: 'Mercado' }, { userEnteredValue: 'Transporte' }, { userEnteredValue: 'Outros' }] },
        showCustomUi: true, strict: true } } },
    { addProtectedRange: { protectedRange: { range: { sheetId: abaId, startRowIndex: 0, endRowIndex: 1 },
      description: 'Cabeçalho', warningOnly: true } } }
  ] }, id);

  conferir(id);
  console.log('Prova 1 passou. Abra a planilha pelo link abaixo, no celular, e escolha uma categoria na linha 2.');
  console.log('https://docs.google.com/spreadsheets/d/' + id + '/edit');
}

function provarDeNovo() {
  var id = PropertiesService.getScriptProperties().getProperty('PROVA_ID');
  if (!id) throw new Error('Rode provarPlanilha primeiro.');
  conferir(id);
  var cat = Sheets.Spreadsheets.Values.get(id, ABA + '!D2').values;
  console.log('Prova 2 passou. Categoria escolhida na linha 2: ' + (cat ? cat[0][0] : '(vazia)'));
}

function conferir(id) {
  var r = Sheets.Spreadsheets.Values.get(id, ABA + '!A1:C3',
    { valueRenderOption: 'UNFORMATTED_VALUE', dateTimeRenderOption: 'SERIAL_NUMBER' }).values;
  var serie = (Date.parse('2026-12-10T14:32:00-03:00') - 3 * 3600000) / 86400000 + 25569;
  if (r[0][2] !== 'Quem') throw new Error('Cabeçalho não confere');
  if (typeof r[1][0] !== 'number' || Math.abs(r[1][0] - serie) > 1e-6) throw new Error('A data não voltou como data');
  if (r[1][1] !== -45.9) throw new Error('O valor não voltou como número');
  if (r[1][2] !== '=NOME INVENTADO') throw new Error('O texto com "=" virou fórmula');
  if (r[2][1] !== 1200) throw new Error('A segunda linha não confere');
}
