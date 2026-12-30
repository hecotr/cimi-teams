import assert from 'node:assert/strict'
import { actor, origin } from './production/session.mjs'
import { launch } from './browser.mjs'
import { record } from './evidence.mjs'

import { app, visit, submit, review } from './delivery-steps.mjs'
import { setTimeout as sleep } from 'node:timers/promises'
const browser = await launch()
const page =
  app === origin
    ? await actor(browser, 'owner')
    : await browser.newPage({
        viewport: { width: 1440, height: 920 },
        extraHTTPHeaders: { 'x-cimi-local-user': 'me' },
      })
const errors = []
page.on('pageerror', (error) => errors.push(error.message))
page.on('response', async (response) => {
  if (response.status() >= 400)
    errors.push([response.status(), response.url(), (await response.text().catch(() => '')).slice(0, 240)])
})
page.setDefaultTimeout(15000)
const dialog = page.getByRole('dialog')
const button = (name, root = page) => root.getByRole('button', { name, exact: true }).first()
const read = async (url) => {
  const result = await (await page.request.get(url)).json()
  assert.equal(result.code, 'OK', JSON.stringify(result))
  return result.data
}
async function send(name, suffix, root = page) {
  const response = page.waitForResponse((r) => r.request().method() === 'POST' && r.url().endsWith(suffix))
  await button(name, root).click()
  const reply = await response
  const result = await reply.json()
  assert.equal(result.code, 'OK', JSON.stringify(result))
  return { data: result.data, url: reply.url() }
}
const key = Date.now()
const title = '售后工单升级与复核 · ' + key
const order = 'ORD-' + key
const goal = [
  '核对售后流水，标出同一订单出现多条成功支付的情况，提交复核清单。不得发起退款。',
  '订单号,支付流水号,支付状态',
  order + ',A01,成功',
  'ORD-2,B01,成功',
  order + ',A01,成功',
  'ORD-2,B02,失败',
  order + ',A02,成功',
  'ORD-2,B03,已撤销',
].join('\n')
const eventId = 'refund-review-' + key
try {
  await page.goto(app + '/#/team/sprint')
  await button('创建任务').waitFor()
  await page.goto(app + '/#/routines')
  await button('新建自动化').click()
  await dialog.getByLabel('名称', { exact: true }).fill(title)
  await dialog.getByLabel('执行者').selectOption('sprint')
  await dialog.getByLabel('触发方式').selectOption('事件')
  await dialog.getByLabel('匹配条件').fill('退款工单升级')
  await dialog.getByLabel('交付目标').fill(goal)
  const dryRun = app === origin && page.waitForResponse((r) => r.url().endsWith('/routines/preview'))
  await button('试运行', dialog).click()
  if (dryRun) {
    const response = await dryRun
    assert.equal(response.status(), 200)
    const data = (await response.json()).data
    assert.equal(data.trigger, '事件')
    assert.ok(data.agentMemberId)
    await dialog.getByText(/服务已核对执行者与权限/).waitFor()
  }
  await dialog.getByText('配置预览', { exact: true }).waitFor()
  const draft = await send('保存草稿', '/routines', dialog)
  assert.equal(draft.data.status, '草稿')
  assert.equal(draft.data.nextAt ?? null, null)
  const state = async () => (await read(draft.url)).find(({ rule }) => rule.id === draft.data.id)
  assert.deepEqual((await state()).runs, [])
  await button('授权并启用').click()
  const enabled = await send('启用', '/status', dialog)
  assert.equal(enabled.data.status, '已启用')
  await page.getByLabel('事件编号').fill(eventId)
  const first = await send('触发事件', '/runs')
  assert.equal(first.data.duplicate, false)
  await page.getByText('运行凭据已保存。').waitFor()
  const duplicate = await send('触发事件', '/runs')
  assert.equal(duplicate.data.duplicate, true)
  assert.equal(first.data.id, duplicate.data.id)
  await page.getByText('同一事件已处理，沿用原运行凭据。').waitFor()
  const { runs } = await state()
  assert.equal(runs.length, 1, JSON.stringify(runs))
  const run = runs[0]
  assert.equal(run.id, first.data.id)
  assert.equal(run.event, eventId)
  assert.ok(run.taskId, JSON.stringify(run))
  const tasks = await read(app + '/api/v1/tasks?rootOnly=true')
  const linked = tasks.filter((t) => t.title === title + ' · ' + eventId)
  assert.equal(linked.length, 1)
  assert.equal(linked[0].id, run.taskId)
  const task = await read(app + '/api/v1/tasks/' + run.taskId)
  assert.equal(task.completionCriteria, goal)
  assert.ok(task.description.includes(run.id))
  assert.ok(task.conversationId)
  await button('暂停').click()
  await send('暂停', '/status', dialog)
  await button('重新启用').waitFor()
  await page.reload()
  await button('重新启用').waitFor()
  assert.equal(await page.locator('.rs-run-row').count(), 1)
  await page.locator('.rs-run-row').click()
  await page.getByText(run.id, { exact: true }).waitFor()
  await button('查看任务').click()
  await page.waitForURL((url) => url.hash.includes(task.id))
  await page.getByText(task.title, { exact: true }).first().waitFor()
  const lu =
    app === origin
      ? await actor(browser, 'dev')
      : await browser.newPage({ extraHTTPHeaders: { 'X-Cimi-Local-User': 'lu' } })
  lu.on('pageerror', (error) => errors.push(error.message))
  lu.on('response', (r) => {
    if (r.status() >= 400) errors.push([r.url(), r.status()])
  })
  const link = 'team/sprint/task-' + task.id
  await visit(lu, link)
  const flagged = '待复核订单 ' + order + ' · 成功流水 A01、A02'
  await lu.locator('.message-text').filter({ hasText: flagged }).first().waitFor({ timeout: 20000 })
  const history = await read(app + '/api/v1/conversations/' + task.conversationId + '/messages?afterSeq=0')
  const reply = history.items.find((m) => m.senderType === 'AGENT' && m.contentText?.includes(flagged))
  assert.ok(reply?.activationId)
  assert.match(reply.contentText, /去重后 5 条流水，1 笔订单/)
  assert.doesNotMatch(reply.contentText, /待复核订单 ORD-2/)
  const execution = await read(app + '/api/v1/activations/' + reply.activationId)
  assert.equal(execution.activation.status, 'SUCCEEDED')
  assert.equal(execution.activation.finalMessageId, reply.id)
  const reviewed = reply.contentText + '\n已核对事件 ' + eventId + '。请售后确认该订单是否拆分支付。'
  const version = await submit(
    lu,
    task,
    '售后复核清单.md',
    reviewed,
    '6 条记录中有 1 条重复通知，已核对失败与撤销记录。',
  )
  await review(page, { ...task, link }, version, reviewed)
  let current = await state()
  for (let i = 0; i < 20 && current.runs[0]?.status !== '已完成'; i++) {
    await sleep(300)
    current = await state()
  }
  assert.equal(current.runs.length, 1)
  assert.equal(current.runs[0].status, '已完成')
  assert.deepEqual(errors, [])
  await record(
    'routine',
    {
      scenario: '售后工单升级与复核',
      rule: draft.data.id,
      eventId,
      receipt: run.id,
      task: task.id,
      status: (await read(app + '/api/v1/tasks/' + task.id)).status,
      activation: reply.activationId,
      version,
      duplicate: duplicate.data.duplicate,
      runs: runs.length,
      url: page.url(),
    },
    page,
  )
} catch (error) {
  console.error(page.url(), (await page.locator('body').innerText()).slice(-1050), errors)
  throw error
} finally {
  await browser.close()
}
