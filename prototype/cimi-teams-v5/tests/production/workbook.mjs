// Run with sh tests/production/workbook.sh REPORT_DIRECTORY after report.py.
import assert from 'node:assert/strict'
import { copyFile, readFile } from 'node:fs/promises'
import { join } from 'node:path'
import { FileBlob, SpreadsheetFile, Workbook } from '@oai/artifact-tool'

const dir = process.argv[2]
const html = await readFile(join(dir, '验收报告.html'), 'utf8')
const packet = html.match(/^const data=(\{.*\});?$/m)
assert(packet, 'Missing acceptance data in 验收报告.html')
const { files, headers, tables } = JSON.parse(packet[1])
const book = Workbook.create({ defaultFont: 'Helvetica Neue' })
// Keep the exporter's diagnostic files out of the evidence packet.
const filename = 'Cimi-Teams-逐项验收.xlsx'
const output = join(process.argv[3] ?? dir, filename)

// Pixel widths follow the report's field order. Keep the IDs as text.
const widths = {
  蓝图逐项: [90, 160, 155, 335, 130, 360, 290, 210],
  界面与交互: [90, 170, 240, 300, 235, 110, 120, 95, 340],
  控件验收: [
    225, 85, 85, 180, 210, 115, 220, 265, 245, 165, 85, 305, 305, 260, 275, 170, 345, 125, 240, 390, 145,
  ],
  浏览器操作: [130, 210, 195, 92, 115, 105, 225, 265],
  十个场景: [85, 215, 145, 95, 570],
  布局采样: [260, 85, 85, 130, 115, 135, 120, 115, 115, 260],
  补测分支: [150, 85, 430, 90, 200, 340, 175],
  未直接操作: [225, 85, 85, 220, 205, 395, 345, 170, 300, 335],
}
assert.deepEqual(files, Object.keys(widths))

function lines(value, width) {
  return String(value ?? '')
    .split('\n')
    .reduce((sum, line) => {
      const pixels = Array.from(line).reduce((n, char) => n + (char.charCodeAt(0) < 128 ? 8 : 15), 0)
      return sum + Math.max(1, Math.ceil(pixels / (width - 16)))
    }, 0)
}

function cell(value, header) {
  if (header === '时间 UTC' && value) {
    const time = Date.parse(value)
    assert(Number.isFinite(time), 'Invalid UTC timestamp')
    return time / 86400000 + 25569
  }
  return typeof value === 'string' && value.startsWith('=') ? "'" + value : value
}

for (const [index, name] of files.entries()) {
  const sheet = book.worksheets.add(name)
  const fields = headers[index]
  const rows = tables[index]
  const sizes = widths[name]
  assert(rows.length && rows.every((row) => row.length === fields.length), name)
  const grid = sheet.getRangeByIndexes(0, 0, rows.length + 1, fields.length)
  grid.values = [fields, ...rows.map((row) => row.map((v, i) => cell(v, fields[i])))]
  const table = sheet.tables.add(grid, true, 'Acceptance' + (index + 1))
  table.style = 'TableStyleLight1'
  table.showFilterButton = true
  table.showBandedRows = true
  grid.format = {
    font: { name: 'Helvetica Neue', size: 10, color: '#22354B' },
    verticalAlignment: 'center',
    wrapText: true,
  }
  grid.getRow(0).format = {
    fill: '#DBEAF5',
    font: { name: 'Helvetica Neue', size: 10, bold: true, color: '#163653' },
    horizontalAlignment: 'center',
    verticalAlignment: 'center',
    rowHeight: 28,
  }
  fields.forEach((field, i) => {
    const column = sheet.getRangeByIndexes(1, i, rows.length, 1)
    column.format.columnWidthPx = sizes[i] ?? 240
    if (field === '时间 UTC' || rows.some((row) => typeof row[i] === 'number')) {
      column.setNumberFormat(field === '时间 UTC' ? 'yyyy-mm-dd hh:mm:ss.000' : '#,##0')
      column.format.horizontalAlignment = 'right'
    }
    if (name === '补测分支' && field === '结果') {
      column.conditionalFormats.add('containsText', {
        text: '滑动后通过',
        format: { fill: '#FFF1CA', font: { color: '#77410A' } },
      })
    }
    if (field === '直接证据' || field === '证据范围') {
      const gaps = field === '证据范围' ? ['范围限定'] : ['未记录操作', '已呈现未操作', '制品未含编号']
      for (const text of gaps) {
        column.conditionalFormats.add('containsText', {
          text,
          format: { fill: '#FFF1CA', font: { color: '#77410A' } },
        })
      }
    }
  })
  rows.forEach((row, i) => {
    const count = Math.max(...row.map((v, j) => lines(v, sizes[j] ?? 240)))
    grid.getRow(i + 1).format.rowHeight = Math.min(409, 6 + 16 * count)
  })
  sheet.freezePanes.freezeRows(1)
  sheet.freezePanes.freezeColumns(1)
}

book.recalculate()
await (await SpreadsheetFile.exportXlsx(book)).save(output)
const saved = await SpreadsheetFile.importXlsx(await FileBlob.load(output))
for (const [index, name] of files.entries()) {
  const sheet = saved.worksheets.getItemAt(index)
  assert.equal(sheet.name, name)
  const [table] = sheet.tables.items
  assert(table.showFilterButton, name)
  const values = table.getRange().values
  assert.deepEqual(values[0], headers[index])
  assert.equal(values.length, tables[index].length + 1)
  tables[index].forEach((row, i) =>
    row.forEach((value, j) => {
      const actual = values[i + 1][j]
      const where = name + ' row ' + (i + 2) + ' ' + headers[index][j]
      if (headers[index][j] === '时间 UTC' && value) {
        assert.equal(Math.round((actual - 25569) * 86400000), Date.parse(value), where)
      } else {
        assert.equal(actual ?? '', value ?? '', where)
      }
    }),
  )
  console.log(name, table.address, values.length - 1)
}
if (process.argv[3]) await copyFile(output, join(dir, filename))
console.log(join(dir, filename))
