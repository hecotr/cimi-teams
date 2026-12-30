import assert from 'node:assert/strict'
import { writeFile } from 'node:fs/promises'
import { setTimeout as delay } from 'node:timers/promises'
import { launch } from '../browser.mjs'
import { origin, actor, api, fixture, results } from './session.mjs'

const browser = await launch()
const { teamId, users } = fixture()
const run = 'scope-' + Date.now().toString(36)
const report = { run, messages: [] }
const button = (p, name) => p.getByRole('button', { name, exact: true }).first()
try {
  const owner = await actor(browser, 'owner')
  const members = await api(owner, '/teams/' + teamId + '/members')
  const member = members.find((m) => m.userId === users.owner)
  const root = await api(
    owner,
    '/tasks',
    'POST',
    {
      teamId,
      title: '上线交接范围 ' + run,
      description: '将变更与进度问题分开处理',
      completionCriteria: '提供核对记录',
      businessOwnerMemberId: member.id,
      acceptorMemberId: member.id,
      priority: 'MEDIUM',
      acceptanceMode: 'MANUAL',
      autoStart: false,
    },
    { 'Idempotency-Key': run },
  )
  report.task = root.id
  const base = '/tasks/' + root.id
  const path = '/conversations/' + root.conversationId
  await owner.goto('about:blank')
  await owner.goto(origin + '/#/team/sprint/task-' + root.id)
  const send = async (text) => {
    await button(owner, '发送消息').waitFor()
    await owner.getByLabel('输入消息', { exact: true }).fill(text)
    const [res] = await Promise.all([
      owner.waitForResponse(
        (r) => r.request().method() === 'POST' && r.url() === origin + '/api/v1' + path + '/messages',
      ),
      button(owner, '发送消息').click(),
    ])
    const { data: message, code } = await res.json()
    assert.equal(code, 'OK')
    await button(owner, '发送消息').waitFor()
    const decision = (await api(owner, path + '/route-decisions')).find((d) => d.messageId === message.id)
    assert.ok(decision)
    report.messages.push({ id: message.id, rule: decision.ruleCode, targets: decision.targetMemberIds })
    return decision
  }
  const note = await send('@研发成员 请收好这份发布说明。')
  assert.equal(note.targetMemberIds.length, 0)
  assert.equal((await api(owner, base)).version, root.version)
  const progress = await send('当前进度怎么样了？')
  assert.equal((await api(owner, base)).completionCriteria, root.completionCriteria)
  assert.ok(progress.targetMemberIds.length || progress.ruleCode.startsWith('FAST'))
  await send('当前进度怎么样了？另外增加移动端检查。')
  await button(owner, '暂不调整').waitFor()
  assert.equal((await api(owner, base)).completionCriteria, root.completionCriteria)
  await button(owner, '暂不调整').click()
  assert.equal((await api(owner, base)).completionCriteria, root.completionCriteria)
  await send('新增发布说明的归档编号')
  await button(owner, '本次加入').waitFor()
  const [updated] = await Promise.all([
    owner.waitForResponse((r) => r.request().method() === 'PATCH' && r.url().endsWith(base)),
    button(owner, '本次加入').click(),
  ])
  assert.ok(updated.ok())
  const other = await actor(browser, 'dev')
  const applied = await api(other, base)
  assert.match(applied.completionCriteria, /新增发布说明的归档编号/)
  assert.doesNotMatch(applied.completionCriteria, /移动端检查/)
  assert.ok(applied.version > root.version)
  const stale = await owner.request.patch(origin + '/api/v1' + base, {
    data: { expectedVersion: root.version, completionCriteria: '旧版编辑' },
  })
  assert.equal(stale.status(), 409)
  assert.equal((await api(other, base)).completionCriteria, applied.completionCriteria)
  report.applied = applied.completionCriteria
  report.concurrentConflict = stale.status()
  const log = await api(other, base + '/change-logs')
  assert.ok(log.some((x) => x.operation === 'UPDATE'))
  report.changeLog = log.map((x) => x.id)
  await delay(220)
  await owner.screenshot({ path: results + 'decisions.png' })
  await writeFile(results + 'decisions.json', JSON.stringify(report, null, 2))
  console.log('PASS', report)
} finally {
  await browser.close()
}
