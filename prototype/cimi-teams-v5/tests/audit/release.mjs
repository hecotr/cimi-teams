import { launch } from './observe.mjs'
import assert from 'node:assert/strict'
import { writeFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { pathToFileURL } from 'node:url'

const dir = 'test-results/audit/'
process.env.V5_TRACE = dir + 'release.jsonl'
writeFileSync(process.env.V5_TRACE, '')
const browser = await launch()
const results = []
try {
  for (const width of [1440, 390]) {
    const p = await browser.newPage({ viewport: { width, height: width > 400 ? 900 : 844 } }, 'release')
    const errors = []
    p.setDefaultTimeout(8500)
    p.on('pageerror', (e) => errors.push(e.message))
    const url = pathToFileURL(resolve(dir + 'offline/index.html')).href
    const btn = (name, base = p) => base.getByRole('button', { name, exact: true }).first()
    const modal = p.locator('dialog[open]').last()
    await p.goto(url + '#/services')
    const edit = btn('发布新版本')
    await edit.click()
    assert.match(await modal.innerText(), /v1\.3/)
    const fields = modal.locator('select')
    assert.equal(await fields.nth(0).inputValue(), 'room')
    assert.equal(await fields.nth(1).inputValue(), 'insight')
    for (const i of [0, 1]) assert.ok(await fields.nth(i).isDisabled())
    await btn('检查并发布', modal).click()
    assert.match(await modal.innerText(), /已有任务保留原版本/)
    await btn('取消', modal).click()
    assert.equal(await p.locator('dialog[open]').count(), 1)
    await p.keyboard.press('Escape')
    assert.equal(await p.locator('dialog[open]').count(), 0)
    assert.ok(await edit.evaluate((x) => document.activeElement === x))
    assert.match(await p.locator('main').innerText(), /v1\.2/)
    await edit.click()
    await btn('检查并发布', modal).click()
    await btn('确认发布', modal).click()
    await p.reload()
    await edit.waitFor()
    assert.match(await p.locator('main').innerText(), /v1\.3/)
    await p.goto(url + '#/bot/unknown-audit-bot')
    await btn('返回工作台').click()
    assert.ok(p.url().endsWith('#/home'))
    assert.deepEqual(errors, [])
    results.push({
      width,
      from: '1.2',
      to: '1.3',
      origin: 'insight',
      cancelled: true,
      focusReturned: true,
      home: true,
    })
    await p.close()
  }
  writeFileSync(dir + 'release-check.json', JSON.stringify(results, null, 2))
  console.log('PASS', results)
} finally {
  await browser.close()
}
