// Exercise only the two local offline builds. Actions never run against a remote service.
import { readFileSync, writeFileSync, appendFileSync } from 'node:fs'
import { pathToFileURL } from 'node:url'
import { resolve } from 'node:path'
import { launch } from '../browser.mjs'

const dir = 'test-results/audit/'
const reference = pathToFileURL(resolve('dist/index.html')).href
const marked = pathToFileURL(resolve(dir + 'offline/index.html')).href
const routes = [
  ...readFileSync('tests/check.mjs', 'utf8')
    .split('const routes = [')[1]
    .split(']')[0]
    .matchAll(/'([^']+)'/g),
].map((m) => m[1])
routes.push(
  'team/sprint',
  'team/sales',
  'task/T-101/graph',
  'task/w2/activity',
  'task/w2/workspace',
  'task/w2/graph',
  'task/w3/graph',
  'task/w1/graph',
  'assets/skills',
  'assets/tools',
  'assets/knowledge',
  'team/platform',
  'bot/ux',
)
const queue = routes.map((route) => ({ route, steps: [] })),
  seen = new Map(),
  scheduled = new Set(),
  counts = {}
const browser = await launch()
const log = dir + 'probes.jsonl'
writeFileSync(log, '')
const pairs = 3
const newPages = () =>
  Promise.all(
    Array.from({ length: pairs * 2 }, async () => {
      const p = await browser.newPage({ viewport: { width: 1440, height: 900 }, reducedMotion: 'reduce' })
      p.setDefaultTimeout(4500)
      await p.clock.setFixedTime(new Date('2026-12-29T07:00:00Z'))
      await p.addInitScript(() => {
        let seed = 71
        Math.random = () => (seed = (seed * 48271) % 2147483647) / 2147483647
        localStorage.clear()
        sessionStorage.clear()
        if (navigator.clipboard)
          navigator.clipboard.writeText = async (text) => {
            window.copied = text
          }
        window.failures = []
        window.addEventListener('error', (ev) => window.failures.push(ev.message))
        window.addEventListener('unhandledrejection', (ev) => window.failures.push(String(ev.reason)))
      })
      return p
    }),
  )
async function inspect(steps) {
  const compact = (x) => (x || '').trim().replace(/\s+/g, ' ').slice(0, 94)
  const wait = () => new Promise((resolve) => setTimeout(resolve, 20))
  const capture = () => {
    const modal = [...document.querySelectorAll('dialog[open]')].at(-1)
    const els = [
      ...(modal || document).querySelectorAll(
        'button,summary,input,textarea,select,[role="button"],[role="tab"],[role="link"]',
      ),
    ].filter(
      (e) =>
        e.getClientRects().length &&
        e.getBoundingClientRect().height > 0 &&
        e.checkVisibility({ visibilityProperty: true }),
    )
    const list = els.map((e, idx) => {
      const hint =
        e.getAttribute('aria-label') ||
        e.title ||
        e.placeholder ||
        e.labels?.[0]?.querySelector('span')?.innerText
      const label = compact(
        hint ||
          (e.matches('input,select,textarea') ? e.labels?.[0]?.childNodes[0]?.textContent : e.innerText),
      )
      const state = e.matches('[type=checkbox],[type=radio]')
        ? e.checked
        : e.matches('summary')
          ? e.parentElement.open
          : (e.getAttribute('aria-pressed') ?? e.getAttribute('aria-expanded'))
      const options = e.matches('select') ? [...e.options].map((o) => compact(o.textContent)) : undefined
      const val = e.matches('select')
        ? e.selectedOptions[0]?.textContent
        : e.matches('textarea,input')
          ? e.value
          : ''
      return {
        id: e.dataset.audit,
        idx,
        label,
        tag: e.localName,
        type: e.type,
        disabled: !!e.disabled,
        state,
        options,
        val,
      }
    })
    const route = decodeURIComponent(location.hash.slice(2)) || 'home'
    const panel = compact(
      modal?.querySelector('h2,h3,header')?.innerText || modal?.getAttribute('aria-label'),
    )
    const lines = document.body.innerText.split('\n').map(compact).filter(Boolean)
    const signature = JSON.stringify([
      route,
      panel,
      lines,
      list.map((x) => [x.label, x.state, x.disabled, x.val, x.options]),
    ])
    return { els, list, route, panel, lines, signature }
  }
  await wait()
  let before,
    after = capture(),
    action
  for (const step of steps) {
    before = after
    const x = before.list[step.idx]
    if (!x || x.disabled || x.label !== step.label || x.tag !== step.tag || (x.id && x.id !== step.id))
      return { error: '入口变动' }
    const e = before.els[step.idx]
    e.focus()
    if (x.tag === 'select') {
      e.selectedIndex = step.pick
      action = '选择「' + step.options[step.pick] + '」'
      e.dispatchEvent(new Event('change', { bubbles: true }))
    } else if (
      (x.tag === 'input' || x.tag === 'textarea') &&
      !['checkbox', 'radio', 'submit', 'button'].includes(x.type)
    ) {
      const input =
        {
          number: '2',
          date: '2026-12-30',
          'datetime-local': '2026-12-30T09:00',
          time: '09:00',
          email: 'audit@example.invalid',
          url: 'https://example.invalid/',
          range: '55',
        }[x.type] || '验收测试'
      action = '输入「' + input + '」'
      Object.getOwnPropertyDescriptor(Object.getPrototypeOf(e), 'value').set.call(e, input)
      e.dispatchEvent(new Event('input', { bubbles: true }))
      e.dispatchEvent(new Event('change', { bubbles: true }))
    } else {
      action = '点击'
      e.click()
    }
    await wait()
    after = capture()
  }
  const { list, route, panel, signature } = after
  let effect = ''
  if (before) {
    const y = list[steps.at(-1).idx]
    const x = before.list[steps.at(-1).idx]
    const added = after.lines
      .filter((line) => !before.lines.includes(line))
      .slice(0, 2)
      .join('，')
    if (before.route !== route) effect = '进入 ' + route
    else if (before.panel !== panel) effect = panel ? '弹出「' + panel + '」' : '关闭「' + before.panel + '」'
    else if (y && y.label === x.label && y.state !== null && y.state !== x.state)
      effect =
        (y.tag === 'summary' ? '展开状态' : '选中状态') +
        (y.state === true || y.state === 'true' ? '开启' : '关闭')
    else if (y && y.label === x.label && y.val !== x.val) effect = '字段变更为「' + compact(y.val) + '」'
    else if (added) effect = '新增可见文案「' + added + '」'
    else if (signature !== before.signature) effect = '页面内容或控件状态发生变化'
    else effect = '未捕获即时可见变化'
  }
  return {
    route,
    panel,
    list,
    signature,
    action,
    effect,
    errors: window.failures,
    changed: !!before && signature !== before.signature,
  }
}
async function run(p, url, job, n) {
  await p.goto(url + '?audit=' + n + '#/' + job.route, { waitUntil: 'domcontentloaded' })
  await p.locator('.main-area').waitFor({ state: 'attached' })
  return p.evaluate(inspect, job.steps)
}
function enqueue(job, row) {
  const { route, panel, list } = row
  for (const x of list) {
    if (!x.id) continue
    const basic = [x.id, x.label, x.disabled].join('|')
    if (!seen.has(basic)) seen.set(basic, { ...x, route, panel, kind: 'visible', width: 1440 })
    if (x.disabled || x.type === 'file' || x.type === 'hidden' || job.steps.length >= 6) continue
    const variants =
      x.tag === 'select'
        ? x.options
            .map((s, i) => i)
            .filter((i) => x.options[i] !== x.val)
            .slice(0, 14)
        : [null]
    for (const pick of variants) {
      const key = [x.id, x.label, pick === null ? '' : x.options[pick]].join('|')
      if (scheduled.has(key) || (counts[x.id] || 0) >= 20) continue
      scheduled.add(key)
      counts[x.id] = (counts[x.id] || 0) + 1
      queue.push({ route: job.route, steps: [...job.steps, { ...x, pick }] })
    }
  }
}
let index = 0,
  failed = 0,
  matched = 0
let pages = await newPages()
try {
  while (index < queue.length && index < 2400) {
    const jobs = queue.slice(index, index + pairs)
    await Promise.all(
      jobs.map(async (job, i) => {
        const step = job.steps.at(-1)
        const original = {
          route: job.route,
          path: job.steps
            .map((x) => x.label + (x.pick !== null ? '（' + x.options[x.pick] + '）' : ''))
            .join(' / '),
          id: step?.id,
          label: step?.label,
          pick: step?.options?.[step?.pick],
        }
        try {
          const [r, a] = await Promise.all([
            run(pages[i * 2], reference, job, index + i),
            run(pages[i * 2 + 1], marked, job, index + i),
          ])
          if (r.error || a.error) throw new Error(r.error || a.error)
          if (!r.errors.length) enqueue(job, a)
          const same = a.signature === r.signature && !r.errors.length && !a.errors.length
          if (same) matched++
          appendFileSync(
            log,
            JSON.stringify({
              ...original,
              same,
              action: a.action,
              changed: a.changed,
              effect: a.effect,
              expected: r.effect,
              errors: a.errors,
              referenceErrors: r.errors,
            }) + '\n',
          )
        } catch (e) {
          failed++
          appendFileSync(log, JSON.stringify({ ...original, error: e.message.slice(0, 100) }) + '\n')
        }
      }),
    )
    index += jobs.length
    if (index % 90 === 0) {
      console.log(index, queue.length, matched, failed, new Set([...seen.values()].map((x) => x.id)).size)
      await Promise.all(pages.map((p) => p.close()))
      pages = await newPages()
    }
  }
  writeFileSync(dir + 'seen.json', JSON.stringify([...seen.values()]))
  console.log({
    index,
    total: queue.length,
    failed,
    matched,
    controls: new Set([...seen.values()].map((x) => x.id)).size,
  })
} finally {
  await browser.close()
}
