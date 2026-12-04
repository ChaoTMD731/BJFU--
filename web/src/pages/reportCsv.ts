// 归档是标准 CSV，字段可以包含逗号、换行和成对的引号。
export function previewCsv(input: string, maxRows = 100) {
  const csv = input.replace(/^\uFEFF/, '');
  const rows: string[][] = [];
  let columns: string[] | undefined;
  let row: string[] = [];
  let field = '';
  let quoted = false;
  let total = 0;

  function finishRow() {
    row.push(field);
    if (!columns) {
      columns = row;
    } else {
      total++;
      if (rows.length < maxRows) rows.push(row);
    }
    field = '';
    row = [];
  }

  for (let index = 0; index < csv.length; index++) {
    const char = csv[index];
    if (char === '"' && (quoted || field === '')) {
      if (quoted && csv[index + 1] === '"') {
        field += '"';
        index++;
      } else {
        quoted = !quoted;
      }
    } else if (!quoted && char === ',') {
      row.push(field);
      field = '';
    } else if (!quoted && (char === '\n' || char === '\r')) {
      finishRow();
      if (char === '\r' && csv[index + 1] === '\n') index++;
    } else {
      field += char;
    }
  }
  if (row.length || field || (csv && !/[\r\n]$/.test(csv))) finishRow();
  return { columns: columns ?? [], rows, total };
}
