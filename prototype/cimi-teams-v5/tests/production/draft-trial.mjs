// CIMI_TRACE=1 node tests/production/draft-trial.mjs
import assert from 'node:assert/strict'
import { writeFileSync } from 'node:fs'
import { launch } from '../browser.mjs'
import { actor, api, fixture, origin, results } from './session.mjs'

const f = fixture()
const name = '支付试算员 ' + Date.now().toString(36)
const trial = origin + '/api/v1/agents:draft-trial'
const report = { fixture: f.run, origin, name, started: new Date().toISOString(), responses: [], pass: false }
const browser = await launch()
try {
  const anonymous = await browser.newContext({
    ignoreHTTPSErrors: true,
    extraHTTPHeaders: { Origin: origin },
  })
  const unauthorized = await anonymous.request.post(trial, { data: { text: '门店,有效订单,退货单\nA,15,3' } })
  assert.equal(unauthorized.status(), 401)
  report.unauthenticated = unauthorized.status()
  await anonymous.close()
  const page = await actor(browser, 'owner')
  const agents = () => api(page, '/agents?projectId=' + f.projectId)
  const current = async () => {
    const list = await agents()
    assert.ok(!list.some((a) => a.name === name))
    const original = list.find((a) => a.id === f.agentId)
    assert.ok(original)
    return { id: original.id, version: original.currentVersionNo, name: original.name }
  }
  const before = await current()
  const mutations = []
  page.on('request', (r) => {
    if (r.method() !== 'GET' && r.url().startsWith(origin + '/api/v1/') && r.url() !== trial)
      mutations.push({ method: r.method(), path: new URL(r.url()).pathname })
  })
  const button = (name) => page.getByRole('button', { name, exact: true }).first()
  await page.goto(origin + '/#/bots')
  await button('添加 Bot').click()
  await page.getByText('手动创建', { exact: true }).click()
  await page.getByLabel('Bot 名称', { exact: true }).fill(name)
  await page.getByLabel('专业职责').fill('核对来款和退货台账')
  await page.getByLabel('专业指令').fill('给出分店退货率和需要复核的流水')
  assert.equal(await page.getByLabel('执行服务').inputValue(), 'Teams 内置核算')
  await button('预览配置').click()
  const area = page.getByRole('region', { name: '草稿试聊' })
  const input = area.getByLabel('试聊明细')
  const send = button('开始试聊')
  await input.waitFor()
  await page.getByText('Teams 内置核算 · 本机 Teams 服务', { exact: false }).first().waitFor()
  assert.ok(await send.isDisabled())
  async function ask(text, status, expected) {
    await input.fill(text)
    assert.equal(await area.getByRole('status').count(), 0)
    const [response] = await Promise.all([
      page.waitForResponse((r) => r.request().method() === 'POST' && r.url() === trial),
      send.click(),
    ])
    assert.deepEqual(response.request().postDataJSON(), { text })
    assert.equal(response.status(), status)
    const body = await response.json()
    const output = area.getByRole(status === 200 ? 'status' : 'alert')
    await output.waitFor()
    const reply = status === 200 ? body.data.answer : body.message
    assert.equal(await output.textContent(), reply)
    for (const part of expected) assert.ok(reply.includes(part), reply)
    assert.equal(await input.inputValue(), text)
    report.responses.push({ status, reply })
  }
  await ask('退货统计', 422, ['未识别表头'])
  await ask('门店,有效订单,退货单\n湖滨,75,5\n城西,100,8\n湖滨,25,1', 200, [
    '合计 14 / 200，退货率 7.00%',
    '湖滨 6 / 100，退货率 6.00%',
    '城西 8 / 100，退货率 8.00%',
  ])
  await page.screenshot({ path: results + 'draft-trial-ledger.png' })
  await ask('订单号,支付流水号,支付状态\nA01,T1,成功\nA01,T1,成功\nA01,T2,成功\nA02,T3,失败', 200, [
    '去重后 3 条流水',
    '1 笔订单',
    '待复核订单 A01 · 成功流水 T1、T2',
  ])
  await page.screenshot({ path: results + 'draft-trial-payments.png' })
  await page.setViewportSize({ width: 390, height: 844 })
  await input.scrollIntoViewIfNeeded()
  const bounds = await area.boundingBox()
  assert.ok(bounds && bounds.x >= 0 && bounds.x + bounds.width <= 390)
  assert.ok((await area.getByRole('status').innerText()).includes('待复核订单 A01'))
  await page.screenshot({ path: results + 'draft-trial-narrow.png' })
  await page.setViewportSize({ width: 1440, height: 940 })
  assert.deepEqual(await current(), before)
  await button('返回修改').click()
  assert.equal(await page.getByLabel('Bot 名称', { exact: true }).inputValue(), name)
  await button('预览配置').click()
  assert.equal(await input.inputValue(), '')
  assert.equal(await area.getByRole('status').count(), 0)
  await button('返回修改').click()
  await button('取消').click()
  assert.deepEqual(mutations, [])
  await page.reload()
  await button('添加 Bot').waitFor()
  assert.deepEqual(await current(), before)
  assert.ok(!JSON.stringify(await api(page, '/me/workbench/views?projectId=' + f.projectId)).includes(name))
  report.original = before
  report.mutations = mutations
  report.pass = true
  console.log('PASS PR08 未登录拒绝、输入校验、退货汇总、支付去重、返回修改、取消与刷新均未发布')
} finally {
  report.finished = new Date().toISOString()
  writeFileSync(results + 'draft-trial.json', JSON.stringify(report, null, 2) + '\n')
  await browser.close()
}
