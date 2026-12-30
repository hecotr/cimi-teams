import { launch } from '../browser.mjs'
import { writeFileSync } from 'node:fs'
import { pathToFileURL } from 'node:url'
import { resolve } from 'node:path'
import assert from 'node:assert/strict'

const dir = 'test-results/audit/'
const browser = await launch()
const checks = []
try {
  for (const file of ['dist/index.html', dir + 'offline/index.html']) {
    const p = await browser.newPage({ viewport: { width: 1440, height: 900 } })
    p.setDefaultTimeout(6000)
    await p.clock.setFixedTime(new Date('2026-12-29T07:00:00Z'))
    await p.addInitScript(() => {
      let seed = 71
      Math.random = () => (seed = (seed * 48271) % 2147483647) / 2147483647
    })
    const url = pathToFileURL(resolve(file)).href
    const btn = (name) => p.getByRole('button', { name, exact: true }).first()
    const modal = p.locator('dialog[open]').last()
    await p.goto(url + '#/home')
    const picker = p.locator('.target-pick')
    await picker.click()
    await btn('研发小队 · 公共讨论').click()
    assert.match(await picker.innerText(), /研发小队/)
    await picker.click()
    const open = await picker.getAttribute('aria-expanded')
    const option = await btn('研发小队 · 公共讨论').isVisible()
    assert.ok(open === 'true' && option)
    const text = await p.locator('main').innerText()
    await p.goto(url + '?stage=2#/assets/files')
    await p
      .getByRole('button', { name: /工作台信息架构\.md/ })
      .first()
      .click()
    await p.getByLabel('发布成果').last().selectOption({ label: '用户反馈周报 · 第 26 期' })
    await btn('提交复核').click()
    const detail = await modal.innerText()
    assert.match(detail, /提交候选成果/)
    assert.match(detail, /工作台信息架构\.md/)
    assert.match(detail, /用户反馈周报/)
    await modal.getByRole('button', { name: '取消' }).click()
    assert.equal(await p.locator('dialog[open]').count(), 0)
    checks.push({ open, option, text, detail, cancelled: true })
    await p.close()
  }
  assert.deepEqual(checks[0], checks[1])
  writeFileSync(dir + 'recheck.json', JSON.stringify(checks[0]))
  console.log('PASS target picker and file review confirmation, including cancellation')
} finally {
  await browser.close()
}
