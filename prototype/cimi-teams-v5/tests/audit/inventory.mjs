import { parse } from '@babel/parser'
import { readFileSync, readdirSync, mkdirSync, writeFileSync } from 'node:fs'
import { basename } from 'node:path'
import { pathToFileURL } from 'node:url'

export const groupOf = (file) =>
  /^(activity|chat.*|directory|home|main|teamChat|ui|Accounts)$/.test(file)
    ? 'conversation'
    : /^(work.*|taskV5UI)$/.test(file)
      ? 'delivery'
      : 'operations'
const controls = new Set(
  'button Btn IconBtn input textarea select summary a Tabs Search Text Options Pick Fold Back Picker Actions MemberSearch'.split(
    ' ',
  ),
)
const shared = new Set([
  'ui:Btn',
  'ui:IconBtn',
  'ui:Tabs',
  'ui:Picker',
  'admin:Options',
  'admin:Text',
  'admin:Actions',
  'resourceCommon:Text',
  'resourceCommon:Pick',
  'resourceCommon:Fold',
  'resourceCommon:Back',
])
const files = ['src', 'src/live'].flatMap((dir) =>
  readdirSync(dir)
    .filter((f) => f.endsWith('.jsx'))
    .map((f) => dir + '/' + f),
)
function walk(node, stack, visit) {
  if (!node || typeof node !== 'object' || !node.type) return
  visit(node, stack)
  stack.push(node)
  for (const k of Object.keys(node)) {
    const item = node[k]
    if (Array.isArray(item)) for (const child of item) walk(child, stack, visit)
    else if (item && typeof item === 'object' && item.type) walk(item, stack, visit)
  }
  stack.pop()
}
export function inspect(src, file) {
  const key = basename(file, '.jsx')
  const ast = parse(src, { sourceType: 'module', plugins: ['jsx'] })
  const raw = (n) => (n ? src.slice(n.start, n.end).replace(/\s+/g, ' ').trim() : '')
  const props = (n) =>
    Object.fromEntries(
      (n?.openingElement?.attributes || [])
        .filter((a) => a.name)
        .map((a) => [a.name.name, raw(a.value) || 'true']),
    )
  const name = (n) => n?.openingElement?.name.name
  const items = []
  walk(ast, [], (n, stack) => {
    if (n.type !== 'JSXElement') return
    const col = n.loc.start.column + 1,
      line = n.loc.start.line
    const ancestors = [...stack].reverse(),
      fn = ancestors.find(
        (a) =>
          a.type === 'FunctionDeclaration' ||
          (a.type === 'VariableDeclarator' && a.id?.name?.[0]?.match(/[A-Z]/)),
      )
    const component = fn?.id?.name || 'App',
      tag = name(n),
      p = props(n)
    if (shared.has(key + ':' + component)) return
    if (!controls.has(tag) && !(tag?.match(/^[a-z]/) && (p.onClick || p.role?.match(/button|tab|switch/))))
      return
    if (key === 'ui' && component === 'Search' && tag === 'input') return
    const wrapper = ancestors.find((a) => ['Field', 'label', 'Dialog', 'Sheet'].includes(name(a)))
    const caption =
      p['aria-label'] ||
      p.label ||
      p.placeholder ||
      p.title ||
      p.items ||
      n.children.map(raw).join(' ') ||
      props(wrapper).label ||
      raw(wrapper)
    const click = p.onClick || p.onChange || p.onSave || p.onSelect || p.patch || p.k || ''
    const group = groupOf(key)
    items.push({
      id: key + '-' + line + '-' + col,
      file,
      line,
      col,
      group,
      component,
      tag,
      caption: caption.slice(0, 134),
      click: click.slice(0, 110),
      disabled: p.disabled || '',
      start: n.openingElement.name.end,
      source: raw(n).slice(0, 230),
    })
  })
  return items
}
export const all = () => files.flatMap((file) => inspect(readFileSync(file, 'utf8'), file))
if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  const list = all()
  const dir = 'test-results/audit/'
  mkdirSync(dir, { recursive: true })
  writeFileSync(dir + 'inventory.json', JSON.stringify(list, null, 2))
  for (const group of ['conversation', 'delivery', 'operations']) {
    const rows = list.filter((r) => r.group === group)
    writeFileSync(
      dir + group + '.tsv',
      rows.map((r) => [r.id, r.component, r.tag, r.caption, r.click, r.disabled].join('\t')).join('\n') +
        '\n',
    )
    console.log(group, rows.length, [...new Set(rows.map((r) => r.file))].join(' '))
  }
  console.log('all', list.length, new Set(list.map((r) => r.id)).size)
}
