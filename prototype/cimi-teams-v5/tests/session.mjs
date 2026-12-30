import assert from 'node:assert/strict'
import { launch } from './browser.mjs'

const browser = await launch()
const page = await browser.newPage()
const app = 'http://127.0.0.1:5186'
const input = page.getByLabel('输入消息', { exact: true })
const draft = '临时库存对账草稿 ' + Date.now().toString(36)
const errors = []
page.on('pageerror', (error) => errors.push(error.message))
const view = '**/api/v1/me/workbench/views?*'
const saved = () =>
  page.waitForResponse(
    (r) =>
      r.request().method() === 'PUT' &&
      r.url().includes('/me/workbench/views?') &&
      r.request().postDataJSON().DRAFTS &&
      r.ok(),
  )
async function open(user) {
  if (page.url() !== 'about:blank') await page.goto('about:blank')
  await page.setExtraHTTPHeaders({ 'X-Cimi-Local-User': user })
  await page.goto(app + '/#/team/sprint')
  await input.waitFor()
}
try {
  await open('me')
  const initial = await input.inputValue()
  await page.route(view, (route) =>
    route.request().method() === 'PUT' ? route.abort('internetdisconnected') : route.continue(),
  )
  await input.fill(draft)
  await page.getByText('工作台尚未同步', { exact: false }).waitFor()
  await open('lu')
  await page.unroute(view)
  assert.notEqual(await input.inputValue(), draft)
  const restored = saved()
  await open('me')
  assert.equal(await input.inputValue(), draft)
  await restored
  await open('me')
  assert.equal(await input.inputValue(), draft)
  const cleared = saved()
  await input.fill(initial)
  await cleared
  await open('me')
  assert.equal(await input.inputValue(), initial)
  assert.deepEqual(errors, [])
  console.log('PASS interrupted draft recovered, isolated by account, persisted, then cleared')
} finally {
  await browser.close()
}
