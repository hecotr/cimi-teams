import { launch } from './observe.mjs'
import assert from 'node:assert/strict'
import { writeFileSync } from 'node:fs'

const app = 'http://127.0.0.1:5187'
const dir = 'test-results/audit/'
process.env.V5_TRACE = dir + 'connected-delivery.jsonl'
writeFileSync(process.env.V5_TRACE, '')
const browser = await launch()
const checks = []
try {
  for (const [name, id, failures] of [
    ['重试', 'workLive-39-26', 2],
    ['重新读取任务', 'workLive-40-24', 1],
  ]) {
    const label = '联调补验 · ' + name + '（模拟读取失败，真实恢复）'
    const page = await browser.newPage(
      {
        viewport: { width: 1440, height: 920 },
        extraHTTPHeaders: { 'x-cimi-local-user': 'lu' },
      },
      label,
    )
    page.setDefaultTimeout(10000)
    let actual = '',
      ok = false
    const errors = [],
      ids = new Set(),
      writes = []
    page.on('pageerror', (e) => errors.push(e.message))
    page.on('console', (m) => {
      const prefix = '__V5_AUDIT__'
      if (m.text().startsWith(prefix))
        for (const e of JSON.parse(m.text().slice(prefix.length))) {
          if (e.kind === 'click' && e.id.startsWith('workLive-')) ids.add(e.id)
        }
    })
    const get = async (path) => {
      const res = await page.request.get(app + '/api/v1' + path)
      assert.equal(res.status(), 200)
      const body = await res.json()
      assert.equal(body.code, 'OK')
      return body.data
    }
    try {
      assert.equal((await get('/me')).id, 'lu')
      const sample = (await get('/tasks?rootOnly=true')).find(
        (q) => q.title.startsWith('验收补测 ') && q.status === 'IN_REVIEW',
      )
      assert.ok(sample, '未找到处于待验收的专用补测任务')
      const path = '/tasks/' + sample.id
      const graphUrl = app + '/api/v1' + path + '/graph'
      const records = await get(path + '/acceptance-records')
      assert.equal(records[0].artifactVersionIds.length, 2)
      const original = await get(path + '/graph')
      const signature = (graph) => graph.tasks.map((t) => [t.id, t.version, t.status]).sort()
      await page.route('**/*', async (route) => {
        const req = route.request()
        const address = new URL(req.url())
        if (address.origin !== app) return route.abort()
        if (
          address.pathname.startsWith('/api/v1/') &&
          !['GET', 'HEAD', 'OPTIONS'].includes(req.method()) &&
          !address.pathname.startsWith('/api/v1/me/workbench/views')
        ) {
          writes.push(req.method() + ' ' + address.pathname)
          return route.abort()
        }
        await route.continue()
      })
      await page.goto(app + '/#/task/' + sample.id + '/graph')
      const button = (title) => page.getByRole('button', { name: title, exact: true }).first()
      const refresh = button('刷新进展')
      await refresh.waitFor()
      const message = '联调补验模拟任务图暂不可读'
      let count = 0
      await page.route(graphUrl, async (route) => {
        if (route.request().method() !== 'GET') return route.fallback()
        count++
        if (count <= failures)
          return route.fulfill({ status: 503, json: { code: 'TEST_UNAVAILABLE', message } })
        await route.fallback()
      })
      const error = page.getByRole('alert').filter({ hasText: '任务操作未确认' }).first()
      const pending = page.getByText('正在同步任务…', { exact: true }).first()
      for (let i = 0; i < failures; i++) {
        await (i === 0 ? refresh : button(name)).click()
        await pending.waitFor()
        await error.waitFor()
        assert.match(await error.innerText(), new RegExp(message))
        assert.equal(await refresh.count(), 0)
        assert.ok(await button('重试').isVisible())
        assert.ok(await button('重新读取任务').isVisible())
        assert.equal(count, i + 1)
      }
      assert.equal(await button(name).getAttribute('data-audit'), id)
      const resumed = page.waitForResponse((res) => res.url() === graphUrl && res.status() === 200)
      await button(name).click()
      await pending.waitFor()
      const result = await (await resumed).json()
      assert.equal(result.code, 'OK')
      assert.deepEqual(signature(result.data), signature(original))
      await refresh.waitFor()
      await error.waitFor({ state: 'hidden' })
      assert.equal(await button('重试').count(), 0)
      assert.equal(await button('重新读取任务').count(), 0)
      assert.equal(count, failures + 1)
      assert.match(await page.locator('main').innerText(), /待验收/)
      assert.deepEqual(await get(path + '/acceptance-records'), records)
      assert.deepEqual(signature(await get(path + '/graph')), signature(original))
      assert.deepEqual(writes, [])
      assert.deepEqual(errors, [])
      assert.ok(ids.has(id))
      actual =
        (failures === 2
          ? '本页模拟两次任务图读取失败。首次重试仍失败，原因和两个恢复入口保留。再次重试'
          : '本页模拟一次任务图读取失败，显示原因和两个恢复入口。点击重新读取任务') +
        '后显示同步中，服务端实际返回成功，错误和恢复入口消失。任务仍待验收，工作项版本、状态及两份成果的验收记录未变。'
      ok = true
      console.log('PASS', label, actual)
    } catch (e) {
      actual = '未通过。' + e.message.split('\n')[0]
      console.log(
        'FAIL',
        label,
        e.stack.slice(0, 690),
        writes,
        errors,
        (await page.locator('body').innerText()).slice(-540),
      )
    } finally {
      await page.close()
      checks.push({ name: label, ok, actual, ids: [...ids] })
    }
  }
} finally {
  await browser.close()
  writeFileSync(dir + 'connected-delivery-check.json', JSON.stringify(checks, null, 2) + '\n')
}
if (checks.some((x) => !x.ok)) process.exitCode = 1
