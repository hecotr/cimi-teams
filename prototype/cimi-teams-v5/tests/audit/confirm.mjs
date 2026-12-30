import { parse } from '@babel/parser'
import { readFileSync, readdirSync } from 'node:fs'
import { pathToFileURL } from 'node:url'
function text(x) {
  if (!x) return ''
  if (x.type === 'StringLiteral') return x.value.replaceAll('\n', ' ')
  if (x.type === 'BinaryExpression' && x.operator === '+') return text(x.left) + text(x.right)
  if (x.type === 'ConditionalExpression') return '〔' + text(x.consequent) + '／' + text(x.alternate) + '〕'
  return '〔当前对象〕'
}
export function confirmations() {
  const items = []
  for (const dir of ['src', 'src/live']) {
    for (const file of readdirSync(dir)
      .filter((x) => /\.jsx?$/.test(x))
      .sort()) {
      const path = dir + '/' + file,
        src = readFileSync(path, 'utf8')
      function visit(node, fn) {
        if (!node?.type) return
        if (
          node.type === 'FunctionDeclaration' ||
          (node.type === 'VariableDeclarator' && node.id?.name?.match(/^[A-Z]/))
        )
          fn = node.id?.name
        if (node.type === 'CallExpression' && node.callee.name === 'ask') {
          const [title, detail, callback, label, danger] = node.arguments
          const name = file.split('.')[0] + '-' + node.loc.start.line
          items.push({
            name,
            path,
            fn,
            title: text(title),
            detail: text(detail),
            ok: label ? text(label) : '确认',
            danger:
              danger?.value === true ? '高风险' : danger && danger.value === undefined ? '按条件' : '常规',
            raw: src.slice(node.start, node.end).replace(/\s+/g, ' ').slice(0, 136),
          })
        }
        for (const v of Object.values(node))
          if (Array.isArray(v)) v.forEach((x) => visit(x, fn))
          else if (v && typeof v === 'object') visit(v, fn)
      }
      visit(parse(src, { sourceType: 'module', plugins: ['jsx'] }))
    }
  }
  return items
}
if (import.meta.url === pathToFileURL(process.argv[1]).href)
  for (const r of confirmations()) console.log(r.name + '|' + r.title + '|' + r.ok + '|' + r.danger)
