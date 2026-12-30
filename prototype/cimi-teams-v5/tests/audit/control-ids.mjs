import { inspect } from './inventory.mjs'

// Give each control a stable source location within this build. Props forwarded by the UI kit keep the ID at its call site.
export function mark(code, file) {
  if (!file.endsWith('.jsx') || !file.includes('/src/') || file.includes('node_modules')) return
  let changed = code
  for (const row of inspect(code, file).reverse()) {
    const key = ['Tabs', 'Picker', 'Fold', 'Actions', 'Back', 'Options', 'MemberSearch'].includes(row.tag)
      ? 'auditId'
      : 'data-audit'
    changed = changed.slice(0, row.start) + ' ' + key + '="' + row.id + '"' + changed.slice(row.start)
  }
  if (file.endsWith('/ui.jsx'))
    changed = changed
      .replace('function Tabs({', 'function Tabs({ auditId,')
      .replace(
        'key={key}\n            type="button"',
        'key={key} data-audit={auditId}\n            type="button"',
      )
      .replace('function Picker({', 'function Picker({ auditId,')
      .replace('<summary\n', '<summary data-audit={auditId}\n')
  if (file.endsWith('/admin.jsx'))
    changed = changed
      .replace('function Options({', 'function Options({ auditId,')
      .replace('<select aria-label={label}', '<select data-audit={auditId} aria-label={label}')
      .replace('function Actions({', 'function Actions({ auditId,')
      .replace('<Btn onClick={close}>取消</Btn>', '<Btn data-audit={auditId} onClick={close}>取消</Btn>')
      .replace('<Btn variant={danger', '<Btn data-audit={auditId} variant={danger')
  if (file.endsWith('/resourceCommon.jsx'))
    changed = changed
      .replace('function Fold({', 'function Fold({ auditId,')
      .replace('<summary>', '<summary data-audit={auditId}>')
      .replace('function Back({', 'function Back({ auditId,')
      .replace('<Btn icon={ArrowLeft}', '<Btn data-audit={auditId} icon={ArrowLeft}')
  if (file.endsWith('/chatV5People.jsx'))
    changed = changed
      .replace('function MemberSearch({', 'function MemberSearch({ auditId,')
      .replace(
        '<section className="member-search stack">',
        '<section data-audit={auditId} className="member-search stack">',
      )
  return changed
}
