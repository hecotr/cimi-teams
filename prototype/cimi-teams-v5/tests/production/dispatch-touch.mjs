// Inspect a real waiting item without releasing it. The recovery drill checks the same ID again.
import assert from 'node:assert/strict'
import { readFile, writeFile } from 'node:fs/promises'
import { launch } from '../browser.mjs'
import { api, origin, results } from './session.mjs'
import { observe } from './observe.mjs'

assert.equal(origin, 'https://127.0.0.1:5444')
assert.equal(process.env.CIMI_URL, origin)
const root = new URL('../../../../.trellis/.runtime/teams-acceptance/', import.meta.url)
const read = async (name) => (await readFile(new URL(name, root), 'utf8')).trim()
const revision = await read('ready')
const held = JSON.parse(await readFile(results + 'checks/queue-recovery.json', 'utf8'))
assert.equal(held.revision, revision)
assert.match(held.dispatchBatch, /^quota[a-z0-9]+$/)
assert(held.queueId && !held.pass && !held.snapshot)
const role = held.dispatchBatch + 'a'
const report = {
  revision,
  origin,
  queueId: held.queueId,
  startedAt: new Date().toISOString(),
  checks: [],
  errors: [],
  screens: [],
  pass: false,
}
const browser = await launch()
const b = (p, name) => p.getByRole('button', { name, exact: true })
const shot = async (p, key) => {
  const file = 'dispatch-touch-' + key + '.png'
  assert.ok(await p.evaluate(() => document.documentElement.scrollWidth <= innerWidth + 1))
  await p.screenshot({ path: results + file, animations: 'disabled' })
  report.screens.push(file)
}
const hit = async (el) => {
  await el.evaluate((x) => x.scrollIntoView({ block: 'center', inline: 'nearest' }))
  const box = await el.evaluate((x) => {
    const r = x.getBoundingClientRect()
    return {
      left: r.left,
      right: r.right,
      viewport: innerWidth,
      hit: x.contains(document.elementFromPoint(r.x + r.width / 2, r.y + r.height / 2)),
    }
  })
  assert.ok(box.hit && box.left >= -1 && box.right <= box.viewport + 1, JSON.stringify(box))
  return box
}
try {
  const p = await browser.newPage({
    ignoreHTTPSErrors: true,
    hasTouch: true,
    viewport: { width: 1366, height: 900 },
    extraHTTPHeaders: { Origin: origin },
  })
  await observe(p, role, results)
  p.setDefaultTimeout(18000)
  p.on('pageerror', (e) => report.errors.push(e.message.slice(0, 160)))
  await p.goto(origin)
  await p.getByLabel('账号', { exact: true }).fill(role)
  await p
    .getByLabel('密码', { exact: true })
    .fill(await read('initial/' + role + '.txt'))
    .catch(() => {
      throw Error('无法填写登录信息')
    })
  await b(p, '登录').click()
  const switcher = p.locator('.team-switch')
  const label = '派发验收 ' + held.dispatchBatch
  const summary = switcher.locator('summary')
  await summary.waitFor()
  if ((await summary.innerText()).trim() !== label) {
    await summary.tap()
    await b(switcher, label).tap()
    await summary.filter({ hasText: label }).waitFor()
  }
  await p.goto(origin + '/#/monitor')
  const panel = p.getByLabel('工作空间调度', { exact: true })
  const popup = p.locator('dialog[open]').last()
  const path = '/projects/' + held.project + '/dispatch'
  for (const width of [320, 390, 768]) {
    const started = new Date().toISOString()
    await p.setViewportSize({ width, height: width === 320 ? 640 : 844 })
    await b(panel, '刷新队列').tap()
    await b(panel, '配额与队列').tap()
    const cancel = b(panel, '取消排队')
    await cancel.waitFor()
    await panel.getByText(new RegExp(held.queueId.slice(0, 8))).waitFor()
    const queueButton = await hit(cancel)
    await shot(p, width + '-queue')
    await cancel.tap()
    await popup.getByText(new RegExp(held.queueId.slice(0, 8))).waitFor()
    const confirm = await hit(b(popup, '确认取消排队'))
    await shot(p, width + '-confirm')
    await b(popup, '取消').tap()
    await popup.waitFor({ state: 'hidden' })
    await b(panel, '调整空间配额').tap()
    const calls = popup.getByLabel('调用次数上限', { exact: true })
    assert.equal(await calls.inputValue(), '1')
    const field = await hit(calls)
    await calls.fill('0')
    assert.ok(await b(popup, '保存空间配额').isDisabled())
    await popup.getByRole('alert').filter({ hasText: '正整数' }).waitFor()
    await calls.fill('100')
    assert.ok(await b(popup, '保存空间配额').isEnabled())
    await hit(b(popup, '取消'))
    await shot(p, width + '-edit')
    await b(popup, '取消').tap()
    await popup.waitFor({ state: 'hidden' })
    await b(panel, '收起调度详情').tap()
    const after = await api(p, path)
    assert.deepEqual(after.queue, held.queued.queue)
    assert.deepEqual(after.limits, held.limited)
    report.checks.push({
      name: width + ' px 触屏刷新、展开排队、放弃取消、无效限额、放弃修改和收起，原项与配置保持不变',
      started,
      pass: true,
      evidence: { width, queueButton, confirm, field, waiting: after.waiting, version: after.limits.version },
    })
    console.log('PASS touch', width)
  }
  assert.deepEqual(report.errors, [])
  assert.equal(await read('ready'), revision)
  report.pass = true
} catch (e) {
  report.errors.push(e.message.slice(0, 320))
  console.error(e.message.slice(0, 320))
  process.exitCode = 1
} finally {
  await browser.close()
  await writeFile(results + 'dispatch-touch.json', JSON.stringify(report, null, 2))
}
