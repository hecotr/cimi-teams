import { readFileSync, writeFileSync, mkdirSync, readdirSync } from 'node:fs'
import { resolve } from 'node:path'
import { pathToFileURL } from 'node:url'
import assert from 'node:assert/strict'
const mode = process.argv[2]
process.argv.splice(2, 1)
assert.ok(['offline', 'live', 'session'].includes(mode))
const d = 'test-results/audit/replay/'
mkdirSync(d, { recursive: true })
process.env.V5_TRACE = resolve('test-results/audit/' + mode + '.jsonl')
writeFileSync(process.env.V5_TRACE, '')
const localUrl = process.env.CIMI_AUDIT_URL || 'http://127.0.0.1:5187'
assert.equal(new URL(localUrl).hostname, '127.0.0.1')
assert.notEqual(new URL(localUrl).port, '5186', '请使用隔离的验收实例')
process.env.CIMI_URL =
  mode === 'offline' ? pathToFileURL(resolve('test-results/audit/offline/index.html')).href : localUrl
delete process.env.CIMI_REBUILT
for (const file of readdirSync('tests').filter((f) => f.endsWith('.mjs'))) {
  let s = readFileSync('tests/' + file, 'utf8')
  if (file === 'browser.mjs')
    s = "export {launch} from '../../../tests/audit/observe.mjs'\nexport const url=process.env.CIMI_URL\n"
  s = s.replaceAll('http://127.0.0.1:5186', localUrl)
  if (file === 'check.mjs')
    s = s
      .replace('height: h } })', 'height: h } },title)')
      .replace("'docs/测试结果.md'", "'test-results/audit/check.md'")
  if (file === 'business.mjs')
    s = s.replace('await steps[name](actors)', 'globalThis.auditCase=name; await steps[name](actors)')
  if (file === 'live-directory.mjs') s = s.replace("new URL('../',", "new URL('../../../',")
  if (['live-directory.mjs', 'live-delivery.mjs', 'routines-live.mjs', 'session.mjs'].includes(file))
    s = "globalThis.auditCase='" + file.split('.')[0] + "'\n" + s
  writeFileSync(d + file, s)
}
await import(
  pathToFileURL(resolve(d + { offline: 'check', live: 'acceptance', session: 'session' }[mode] + '.mjs'))
)
