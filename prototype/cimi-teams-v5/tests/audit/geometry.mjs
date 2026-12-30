import { actor, api, origin, fixture } from '../production/session.mjs'
import { launch as realBrowser } from '../browser.mjs'
import { launch } from './observe.mjs'
import { readFileSync, writeFileSync } from 'node:fs'
import assert from 'node:assert/strict'
const app = process.env.CIMI_AUDIT_URL || 'http://127.0.0.1:5187'
assert.equal(new URL(app).hostname, '127.0.0.1')
assert.notEqual(new URL(app).port, '5186')
const standalone = app === origin
const dir = standalone ? 'test-results/production/' : 'test-results/audit/',
  batch = process.argv[2]
const data = JSON.parse(readFileSync('test-results/business/' + batch + '/results.json'))
const task = data.find((x) => x.label === 'coding').task
const rule = data.find((x) => x.label === 'routine').rule
const routes = [
  'home',
  'main',
  'personal',
  'bots',
  'teams',
  standalone ? 'bot/ledger' : 'bot/pm',
  'team/sprint',
  'team/studio',
  'team/sales',
  'team/sprint/task-' + task,
  'overview',
  'attention',
  'tasks',
  'task/' + task + '/graph',
  'task/' + task + '/verify',
  'artifacts',
  'goals',
  'routines',
  'routine/' + rule,
  'assets',
  'assets/files',
  'policies',
  'workspaces',
  'settings',
  'services',
  'environments',
  'permissions',
  'eval',
  'evolution',
  'monitor',
]
process.env.V5_TRACE = dir + 'geometry.jsonl'
writeFileSync(process.env.V5_TRACE, '')
const browser = await (standalone ? realBrowser() : launch())
const issues = [],
  results = []
try {
  const p = standalone
    ? await actor(browser, 'owner')
    : await browser.newPage(
        { viewport: { width: 1440, height: 900 }, extraHTTPHeaders: { 'X-Cimi-Local-User': 'me' } },
        'geometry',
      )
  if (standalone) {
    const runs = await api(p, '/projects/' + fixture().projectId + '/routines')
    const key = runs.find((r) => r.rule.id === rule).rule.clientKey
    routes[routes.indexOf('routine/' + rule)] = 'routine/' + key
  }
  p.setDefaultTimeout(18000)
  p.on('pageerror', (e) => issues.push(e.message))
  await p.goto(app + '/#/home')
  await p.locator('.main-area').waitFor()
  await p.evaluate(() => document.fonts.ready)
  for (const [width, height] of [
    [1440, 900],
    [1280, 720],
    [768, 1024],
    [390, 844],
    [320, 680],
  ]) {
    await p.setViewportSize({ width, height })
    for (const route of routes) {
      await p.goto(app + '/#/' + route)
      await p.locator('.main-area').waitFor()
      await p.waitForTimeout(155)
      const row = await p.evaluate(() => {
        const visible = (e) => e.getClientRects().length && e.checkVisibility({ visibilityProperty: true })
        const overflow = [
          ...document.querySelectorAll(
            'main,.home-work,.home-scroll,.scroll-page,.thread,.thread-column,.page-body,.desk-box',
          ),
        ]
          .filter(visible)
          .filter((e) => e.scrollWidth - e.clientWidth > 2)
          .map((e) => e.className + ' +' + (e.scrollWidth - e.clientWidth))
        const btns = [...document.querySelectorAll('button')].filter(visible)
        const missing = btns
          .filter(
            (b) =>
              !(
                b.innerText.trim() ||
                b.title ||
                b.getAttribute('aria-label') ||
                b.getAttribute('aria-labelledby') ||
                b.querySelector('img[alt]')
              ),
          )
          .map((b) => b.dataset.audit || b.className)
        const text = document.querySelector('main')?.innerText || ''
        const controls = {}
        for (const node of document.querySelectorAll('[data-audit]')) {
          if (!visible(node)) continue
          const key = node.dataset.audit
          const sample = (controls[key] ??= { count: 0, disabled: 0 })
          sample.count++
          if (node.matches(':disabled,[aria-disabled=true]')) sample.disabled++
        }
        const toolbar = [...document.querySelectorAll('main .wk-selects :is(select,button,input)')]
          .filter(visible)
          .map((node) => {
            const { x, y, width, height, right } = node.getBoundingClientRect()
            const target = document.elementFromPoint(x + width / 2, y + height / 2)
            return {
              id: node.dataset.audit,
              x, y, width, height,
              inBounds: x >= 0 && right <= window.innerWidth && width > 0,
              reachable: node.contains(target),
            }
          })
        return {
          controls,
          toolbar,
          overflow,
          missing,
          buttons: btns.length,
          actual: decodeURIComponent(location.hash.slice(2)),
          title: text.trim().split('\n')[0] || '',
          problem: /暂时无法打开工作台|工作台尚未同步|当前身份无法查看|已被删除|没有找到该/.test(text),
        }
      })
      if (standalone) {
        row.screenshot = 'layout-' + route.replaceAll('/', '-') + '-' + width + '.png'
        await p.screenshot({ path: dir + row.screenshot, animations: 'disabled' })
      }
      results.push({ width, height, route, ...row })
    }
  }
  writeFileSync(dir + 'geometry.json', JSON.stringify({ batch, issues, results }))
  console.log({
    items: results.length,
    errors: issues.length,
    routeChanges: results.filter((r) => r.route !== r.actual).length,
    overflow: results.filter((r) => r.overflow.length).length,
    warning: results.filter((r) => r.problem).length,
    unnamed: [...new Set(results.flatMap((r) => r.missing))],
  })
  assert.deepEqual(issues, [])
  if (standalone) {
    const responsive = results.filter((r) => ['tasks', 'artifacts'].includes(r.route) && r.width <= 390)
    assert.equal(responsive.length, 4)
    for (const row of responsive) {
      assert.ok(row.toolbar.length >= 4, row.route + ' ' + row.width)
      assert.deepEqual(row.toolbar.filter((node) => !node.inBounds || !node.reachable), [])
    }
    const { testTouchControls } = await import('../production/toolbar.mjs')
    await testTouchControls(browser)
  }
  if (standalone)
    assert.deepEqual(
      results.filter((r) => r.overflow.length || r.problem || r.missing.length || r.actual !== r.route),
      [],
    )
} finally {
  await browser.close()
}
