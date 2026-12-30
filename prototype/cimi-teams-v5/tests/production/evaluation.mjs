import assert from 'node:assert/strict'
import { writeFile } from 'node:fs/promises'
import { setTimeout as sleep } from 'node:timers/promises'
import { launch } from '../browser.mjs'
import { origin, actor, api, fixture, results } from './session.mjs'

const f = fixture()
const browser = await launch()
const batch = 'eval-' + Date.now().toString(36)
const report = {
  batch,
  fixture: f.run,
  startedAt: new Date().toISOString(),
  controls: [],
  checks: [],
  samples: [],
  screens: [],
}
const errors = []
const button = (p, name) => p.getByRole('button', { name, exact: true })
const dialog = (p) => p.locator('dialog[open]').last()
const fill = (p, label, value) =>
  dialog(p).locator('label.field').filter({ hasText: label }).locator('input,textarea').fill(value)
const text = (p, label) => p.getByText(label, { exact: true }).first().waitFor()
const click = (p, label) => button(p, label).click()
const shot = async (p, name) => {
  const file = 'evaluation-' + name + '.png'
  await p.evaluate(() => document.fonts.ready)
  await p.screenshot({ path: results + file, animations: 'disabled' })
  assert.ok(await p.evaluate(() => document.documentElement.scrollWidth <= innerWidth + 1))
  report.screens.push(file)
}
async function reject(p, path, status, data, headers) {
  const response = await p.request.fetch(origin + '/api/v1' + path, {
    method: data ? 'POST' : 'GET',
    data,
    headers,
  })
  const body = await response.json()
  assert.equal(response.status(), status, [path, body.message, body.code].join(' '))
  assert.notEqual(body.code, 'OK')
  report.checks.push({ path, code: body.code, status })
}
async function submit(p, path, label) {
  const [response] = await Promise.all([
    p.waitForResponse((r) => r.url() === origin + '/api/v1' + path && r.request().method() === 'POST'),
    click(dialog(p), label),
  ])
  const body = await response.json()
  assert.equal(body.code, 'OK', [path, body.message, body.traceId].join(' '))
  await dialog(p).waitFor({ state: 'hidden' })
  return { value: body.data, request: response.request() }
}
let owner, dev
try {
  owner = await actor(browser, 'owner')
  dev = await actor(browser, 'dev')
  const guest = await actor(browser, 'guest')
  for (const p of [owner, dev, guest]) p.on('pageerror', (error) => errors.push(error.message))
  const get = (path) => api(owner, path)
  const post = (path, data) => api(owner, path, 'POST', data)
  const team = await post('/teams', {
    projectId: f.projectId,
    name: '售后流程复盘 ' + batch,
    clientKey: batch,
  })
  const path = '/teams/' + team.id
  const base = path + '/evaluations'
  report.team = team.id
  const additions = await post(path + '/members', {
    members: [
      { type: 'HUMAN', userId: f.users.dev, responsibility: '提出改进' },
      {
        type: 'AGENT',
        agentDefinitionId: f.agentId,
        displayName: '核算员',
        responsibility: '核对门店退货明细',
      },
    ],
  })
  const agent = additions.find((x) => x.agentDefinitionId === f.agentId)
  await post(path + '/members/' + agent.id + ':setLeader')
  const channel = (await get('/conversations?type=TEAM_CHANNEL&teamId=' + team.id)).find(
    (x) => x.defaultChannel,
  )
  const messages = '/conversations/' + channel.id + '/messages'
  async function run(n) {
    const question = await post(messages, {
      clientMsgId: batch + '-' + n,
      type: 'TEXT',
      interactionMode: 'NORMAL',
      content: { text: '核对售后台账\n门店,有效订单,退货单\n新街口,100,' + n },
      mentions: [{ targetType: 'MEMBER', memberId: agent.id }],
    })
    const end = Date.now() + 45000
    while (Date.now() < end) {
      const reply = (await get(messages + '?afterSeq=' + question.seq)).items.find(
        (x) => x.activationId && x.contentText?.includes('合计 ' + n + ' / 100'),
      )
      if (reply) {
        const detail = await get('/activations/' + reply.activationId)
        assert.equal(detail.activation.status, 'SUCCEEDED')
        assert.equal(detail.activation.finalMessageId, reply.id)
        assert.ok(detail.triggers.some((x) => x.triggerRefId === question.id))
        report.samples.push({
          question: question.id,
          reply: reply.id,
          activation: reply.activationId,
          expected: n + '%',
        })
        return reply
      }
      await sleep(300)
    }
    throw Error('没有收到本次讨论的正式回复')
  }
  async function open(p, route) {
    await p.goto(origin + '/#/' + route)
    await p.reload()
    await p.getByLabel('治理团队').selectOption(team.id)
  }
  const initial = await run(5)
  const prior = await run(7)
  const title = '复核是否展示退货率 ' + batch
  const oldTaskCount = (await get('/tasks?teamId=' + team.id)).length
  const oldMessages = (await get(messages)).items.map((x) => x.id)
  await open(dev, 'eval')
  await click(dev, '新建评测')
  assert.ok(await button(dialog(dev), '运行检查并保存').isDisabled())
  await fill(dev, '评测名称', title)
  await fill(dev, '改进依据', '两批门店数据需要在同一答复中保留核算结果与比例。')
  for (const x of [initial, prior])
    await dialog(dev)
      .locator('input[type="checkbox"][value="' + x.activationId + '"]')
      .check()
  await fill(dev, '对照规则必需文本', '未记录比例')
  await fill(dev, '候选规则必需文本', '退货率')
  await fill(dev, '候选规则禁用文本', '示例估算')
  await fill(dev, '候选规则耗时上限', '60000')
  const { value: created, request } = await submit(dev, base, '运行检查并保存')
  const id = created.record.id
  const detail = base + '/' + id
  const actions = detail + '/actions'
  report.id = id
  assert.equal(created.record.author, f.users.dev)
  assert.equal(created.record.status, 'PENDING')
  assert.equal(created.original.length, 2)
  for (const original of created.original) {
    const message = [initial, prior].find((x) => x.activationId === original.activationId)
    assert.equal(original.messageId, message.id)
    assert.equal(original.output, message.contentText)
    assert.equal(original.baseline, 'MISSING_TEXT')
    assert.equal(original.candidate, 'PASS')
  }
  report.comparison = created.original.map(({ activationId, baseline, candidate, activeMs }) => ({
    activationId,
    baseline,
    candidate,
    activeMs,
  }))
  const headers = { 'Idempotency-Key': request.headers()['idempotency-key'] }
  assert.equal((await api(dev, base, 'POST', request.postDataJSON(), headers)).record.id, id)
  await reject(dev, base, 409, { ...request.postDataJSON(), title: title + '-不同' }, headers)
  await reject(dev, actions, 403, { version: 1, action: 'APPROVE', note: '不能自行批准' })
  await reject(guest, base, 403)
  await reject(guest, detail, 403)
  await reject(guest, actions, 403, { version: 1, action: 'START', count: 1, hours: 1 })
  await text(dev, '候选规则 · 通过')
  assert.equal(await button(dev, '批准检查规则').count(), 0)
  await button(dev, '运行轨迹').first().click()
  await text(dialog(dev), '回复编号 ' + initial.id)
  await click(dialog(dev), '关闭')
  await shot(dev, 'comparison')
  await dev.reload()
  await text(dev, '候选规则 · 通过')
  assert.deepEqual(
    (await get(messages)).items.map((x) => x.id),
    oldMessages,
  )
  assert.equal((await get('/tasks?teamId=' + team.id)).length, oldTaskCount)
  assert.equal((await get(path + '/activations')).length, 2)
  report.controls.push(
    '真实正式回复双规则检查',
    '只读回放与运行轨迹',
    '幂等重试和冲突',
    '复核人隔离',
    '非成员拒绝',
    '刷新后跨会话回读',
    '不新增消息任务或运行',
  )
  await open(owner, 'evolution')
  await owner.getByLabel('搜索结果或对象').fill(title)
  await owner.getByText(title, { exact: true }).first().click()
  const change = async (label, expected, fields = {}) => {
    await click(owner, label)
    for (const [k, v] of Object.entries(fields)) await fill(owner, k, v)
    const { value } = await submit(owner, actions, '确认')
    assert.equal(value.record.status, expected)
    report.controls.push(label)
    return value
  }
  await change('批准检查规则', 'APPROVED', { 复核意见: '已逐项核对两批退货结果，批准只读检查规则。' })
  await reject(owner, actions, 409, { action: 'START', version: 1, count: 2, hours: 1 })
  await reject(dev, actions, 403, { action: 'START', version: 2, count: 2, hours: 1 })
  await reject(owner, actions, 400, { action: 'START', version: 2, count: 11, hours: 1 })
  const trial = await change('开始限量试用', 'TRIAL', { 试用次数: '1', 有效时长: '2' })
  assert.equal(trial.trial.length, 0)
  await reject(owner, actions, 409, { action: 'ADOPT', version: 3 })
  const used = await run(9)
  await run(11)
  const complete = await get(detail)
  assert.equal(complete.record.status, 'FINISHED')
  assert.deepEqual(
    complete.trial.map((x) => x.messageId),
    [used.id],
  )
  assert.equal(complete.trial[0].candidate, 'PASS')
  assert.deepEqual(complete.original, created.original)
  report.trial = {
    limit: complete.record.trialCount,
    observed: complete.trial.length,
    end: complete.record.trialEnd,
    message: used.id,
  }
  await click(owner, '刷新数据')
  await button(owner, '采用为评测基准').waitFor()
  await shot(owner, 'trial')
  await change('采用为评测基准', 'ADOPTED')
  const adopted = await get(base)
  assert.equal(adopted.adoptedId, id)
  assert.equal(adopted.defaultRule.required, '退货率')
  await click(owner, '返回记录')
  await click(owner, '提出改进')
  assert.equal(await dialog(owner).getByLabel('对照规则必需文本').inputValue(), '退货率')
  await click(dialog(owner), '取消')
  await owner.getByText(title, { exact: true }).first().click()
  await change('撤回改进', 'WITHDRAWN')
  assert.ok(!(await get(base)).adoptedId)
  assert.equal((await get(detail)).trial.length, 1)
  await owner.setViewportSize({ width: 390, height: 844 })
  await text(owner, '已撤回')
  await shot(owner, 'mobile')
  await click(owner, '隔离重跑')
  await fill(owner, '评测名称', '规则复评 ' + batch)
  const second = (await submit(owner, base, '运行检查并保存')).value
  assert.notEqual(second.record.id, id)
  assert.deepEqual(second.original, created.original)
  await open(dev, 'evolution')
  await dev
    .getByText('规则复评 ' + batch, { exact: true })
    .first()
    .click()
  await click(dev, '拒绝提案')
  await fill(dev, '复核意见', '已保留原版本，请扩充样本后再提交。')
  const rejected = await submit(dev, base + '/' + second.record.id + '/actions', '确认')
  assert.equal(rejected.value.record.status, 'REJECTED')
  assert.equal((await get('/tasks?teamId=' + team.id)).length, oldTaskCount)
  assert.equal((await get(path + '/activations')).length, 4)
  const timed = await api(
    dev,
    base,
    'POST',
    { ...request.postDataJSON(), title: '限时复核 ' + batch },
    { 'Idempotency-Key': batch + '-time' },
  )
  const timedPath = base + '/' + timed.record.id
  await post(timedPath + '/actions', { action: 'APPROVE', version: 1, note: '限时检查下一批核算结果' })
  await open(owner, 'evolution')
  await owner
    .getByText('限时复核 ' + batch, { exact: true })
    .first()
    .click()
  await click(owner, '开始限量试用')
  await fill(owner, '试用次数', '3')
  await dialog(owner).getByLabel('时长单位').selectOption('minutes')
  await fill(owner, '有效时长', '1')
  const active = (await submit(owner, timedPath + '/actions', '确认')).value
  assert.equal(active.record.status, 'TRIAL')
  assert.equal(active.trial.length, 0)
  const expiry = Date.parse(active.record.trialEnd + '+08:00')
  assert.ok(expiry - Date.now() > 45000 && expiry - Date.now() <= 61000)
  await text(owner, '试用中')
  const beforeExpiry = await run(13)
  const observed = await get(timedPath)
  assert.equal(observed.record.status, 'TRIAL')
  assert.deepEqual(
    observed.trial.map((x) => x.messageId),
    [beforeExpiry.id],
  )
  await owner.getByText('试用结束', { exact: true }).first().waitFor({ timeout: 80000 })
  assert.ok(Date.now() >= expiry)
  await shot(owner, 'expired')
  const afterExpiry = await run(17)
  const expired = await get(timedPath)
  assert.equal(expired.record.status, 'FINISHED')
  assert.deepEqual(
    expired.trial.map((x) => x.messageId),
    [beforeExpiry.id],
  )
  assert.equal((await get(base)).records.find((x) => x.id === timed.record.id).status, 'FINISHED')
  assert.ok(!(await get(base)).adoptedId)
  assert.equal((await get('/tasks?teamId=' + team.id)).length, oldTaskCount)
  report.expiry = {
    record: timed.record.id,
    endedAt: active.record.trialEnd,
    observedAt: new Date().toISOString(),
    limit: 3,
    observed: 1,
    included: beforeExpiry.id,
    excluded: afterExpiry.id,
  }
  report.controls.push('一分钟真实自然到期', '到期自动更新', '过期后的新执行排除', '到期未自动采用')
  const logs = await get('/admin/audit-logs?teamId=' + team.id + '&resourceType=EVALUATION')
  report.audit = logs.map(({ id, actorId, resourceId, action, result }) => ({
    id,
    actorId,
    resourceId,
    action,
    result,
  }))
  assert.deepEqual(
    logs
      .filter((x) => x.resourceId === id)
      .map((x) => x.action)
      .sort(),
    [
      'evaluation.adopt',
      'evaluation.approve',
      'evaluation.create',
      'evaluation.start',
      'evaluation.withdraw',
    ],
  )
  assert.ok(logs.some((x) => x.action === 'evaluation.reject' && x.actorId === f.users.dev))
  report.controls.push(
    '试用次数硬上限',
    '先前运行保持原样',
    '采用后新评测默认基准生效',
    '撤回后默认基准恢复',
    '独立重跑与拒绝',
    '手机显示',
    '审计留痕',
  )
  assert.deepEqual(errors, [])
  report.status = 'passed'
  report.finishedAt = new Date().toISOString()
  await writeFile(results + 'evaluation.json', JSON.stringify(report, null, 2) + '\n')
  console.log('PASS evaluation', JSON.stringify(report))
} catch (error) {
  console.error('FAIL evaluation', report, errors)
  for (const p of [owner, dev])
    if (p)
      console.error(
        p.url(),
        (await p.locator('.main-area,dialog[open]').allTextContents()).join(' ').slice(-1100),
      )
  throw error
} finally {
  await browser.close()
}
