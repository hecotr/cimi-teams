import assert from 'node:assert/strict'
import { writeFile } from 'node:fs/promises'
import { launch } from '../browser.mjs'
import { actor, api, fixture, origin, results, serviceFetch } from './session.mjs'

const f = fixture()
const browser = await launch()
const batch = 'retry-' + Date.now().toString(36)
const report = { batch, calls: [] }
const button = (p, name) => p.getByRole('button', { name, exact: true }).first()
try {
  const owner = await actor(browser, 'owner')
  const roster = await api(owner, '/teams/' + f.teamId + '/members')
  const member = roster.find((m) => m.userId === f.users.owner)
  const task = await api(
    owner,
    '/tasks',
    'POST',
    {
      title: '重传校验失败的结算附件 ' + batch,
      teamId: f.teamId,
      completionCriteria: '复核两列合计与原文件一致',
      businessOwnerMemberId: member.id,
      acceptorMemberId: member.id,
      priority: 'MEDIUM',
      acceptanceMode: 'MANUAL',
      autoStart: true,
    },
    { 'Idempotency-Key': batch },
  )
  report.task = task.id
  const base = '/tasks/' + task.id
  const get = async () => (await (await serviceFetch('/api/v1' + base, 'lu')).json()).data
  const url = origin + '/#/team/sprint/task-' + task.id
  await owner.goto('about:blank')
  await owner.goto(url)
  const sheet = owner.locator('.wk-sheet').last()
  const state = async (name, label, text, confirm, action, expected) => {
    await button(owner, name).click()
    await sheet.waitFor()
    assert.ok(await button(sheet, confirm).isDisabled())
    await sheet.getByLabel(label).fill(text)
    await button(sheet, '取消').click()
    await sheet.waitFor({ state: 'hidden' })
    const before = await get()
    assert.notEqual(before.status, expected)
    await button(owner, name).click()
    await sheet.getByLabel(label).fill(text)
    const [res] = await Promise.all([
      owner.waitForResponse((r) => r.url().endsWith(base + ':' + action)),
      button(sheet, confirm).click(),
    ])
    assert.equal(res.status(), 200, (await res.text()).slice(0, 240))
    const after = await get()
    assert.equal(after.id, task.id)
    assert.equal(after.conversationId, task.conversationId)
    assert.equal(after.workspaceId, task.workspaceId)
    assert.equal(after.status, expected)
    assert.equal(after.version, before.version + 1)
    report.calls.push({
      action,
      id: after.id,
      status: after.status,
      version: after.version,
      conversation: after.conversationId,
    })
    return after
  }
  const failed = await state('标记失败', '失败原因', '附件字段不齐', '确认标记失败', 'fail', 'FAILED')
  assert.match(failed.blockedReason, /附件字段不齐/)
  await button(owner, '核对并重试').waitFor()
  await owner.reload()
  await button(owner, '核对并重试').waitFor()
  await owner.screenshot({ path: results + 'failure.png' })
  const retried = await state(
    '核对并重试',
    '核对结果',
    '已补齐附件，确认尚未入账',
    '已核对，恢复执行',
    'retry',
    'IN_PROGRESS',
  )
  assert.ok(!retried.paused && !retried.blockedReason)
  await button(owner, '提交成果').waitFor()
  const stale = await serviceFetch('/api/v1' + base + ':retry', 'me', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ expectedVersion: failed.version, reason: '旧页面重复点击，不能再执行' }),
  })
  assert.equal(stale.status, 409)
  assert.equal((await get()).version, retried.version)
  report.stale = stale.status
  report.history = (await api(owner, base + '/change-logs')).map((x) => x.operation)
  for (const action of ['FAIL', 'RETRY']) assert.equal(report.history.filter((x) => x === action).length, 1)
  await api(owner, base + ':cancel', 'POST', { expectedVersion: retried.version, reason: '核对结束' })
  assert.equal((await get()).status, 'CANCELLED')
  report.pass = true
  console.log('PASS', report)
} finally {
  await writeFile(results + 'failure.json', JSON.stringify(report, null, 2))
  await browser.close()
}
