// Run against the standalone service only. Each rule owns its run receipts and any created task.
import assert from 'node:assert/strict'
import { writeFileSync } from 'node:fs'
import { setTimeout as wait } from 'node:timers/promises'
import { origin, results, fixture, serviceFetch } from './session.mjs'

assert.equal(origin, 'https://127.0.0.1:5444')
const f = fixture(),
  batch = 'triggers-' + Date.now().toString(36)
const endpoint = '/projects/' + f.projectId + '/routines'
const report = {
  batch,
  origin,
  fixture: f.run,
  team: f.teamId,
  started: new Date().toISOString(),
  checks: [],
  denials: [],
  rules: [],
  errors: [],
  unverified: ['仅提醒我的界面通知呈现。', '真实故障后的自动重试与定时漏跑补偿。'],
}
const save = () => writeFileSync(results + 'automation.json', JSON.stringify(report, null, 2) + '\n')
function pass(name, details = {}) {
  report.checks.push({ name, ...details })
  save()
  console.log('PASS', name)
}
async function step(name, fn) {
  try {
    await fn()
  } catch (error) {
    const reason = error.message.slice(0, 450)
    report.errors.push({ name, reason })
    save()
    console.error('FAIL', name, reason)
  }
}
async function call(path, data, { actor = 'me', method = data ? 'POST' : 'GET', status = 200, key } = {}) {
  const headers = {}
  let body
  if (data instanceof FormData) {
    const payload = new Response(data)
    body = Buffer.from(await payload.arrayBuffer())
    headers['Content-Type'] = payload.headers.get('Content-Type')
  } else if (data) {
    body = JSON.stringify(data)
    headers['Content-Type'] = 'application/json'
  }
  if (key) headers['Idempotency-Key'] = batch + '-' + key
  const res = await serviceFetch('/api/v1' + path, actor, { method, headers, body })
  const result = await res.json()
  const receipt = { actor, method, path, status: res.status, code: result.code, message: result.message }
  assert.equal(res.status, status, JSON.stringify(receipt))
  if (status === 200) {
    assert.equal(result.code, 'OK', JSON.stringify(receipt))
    return result.data
  }
  assert.notEqual(result.code, 'OK')
  report.denials.push(receipt)
  return result
}
async function eventually(read) {
  const end = Date.now() + 30000
  while (Date.now() < end) {
    const value = await read()
    if (value) return value
    await wait(600)
  }
  throw Error('未在 30 秒内收到匹配的系统运行凭据')
}
const roster = await call('/teams/' + f.teamId + '/members')
const leader = roster.find((m) => m.leader && m.memberType === 'AGENT' && m.status === 'ACTIVE')
assert.ok(leader)
assert.notEqual(f.teamId, f.salesTeamId)
const common = {
  goal: '按门店复核退货率\n门店,有效订单,退货单\n江北,140,7\n城西,60,3',
  executor: 'sprint',
  teamId: f.teamId,
  agentMemberId: leader.id,
  period: '每天',
  time: '09:00',
  zone: 'Asia/Shanghai',
  ref: batch,
  auth: 'A0',
  budget: 12,
  action: '只记录',
  overlap: '跳过',
  notification: '仅异常与待决策',
  retry: 0,
  cooldown: 1,
  missed: '跳过',
  continueId: null,
}
const managed = []
const ownTasks = async () =>
  (await call('/tasks?teamId=' + f.teamId)).filter((t) => t.title.startsWith(batch))
const preview = endpoint + '/preview'
const previewSpec = {
  ...common,
  title: batch + '-preview',
  trigger: '事件',
  condition: '退货明细已入账',
  action: '创建独立任务',
}
async function previewChecks() {
  const ownRules = async () => (await call(endpoint)).filter((x) => x.rule.spec.title.startsWith(batch))
  const projected = await call(preview, previewSpec)
  assert.equal(projected.teamId, f.teamId)
  assert.equal(projected.agentMemberId, leader.id)
  assert.equal(projected.trigger, '事件')
  assert.equal(projected.action, '创建独立任务')
  assert.equal(projected.nextAt, null)
  const weekly = { ...previewSpec, trigger: '定时', condition: '', period: '每周一', time: '09:45' }
  const start = Date.now()
  const scheduled = await call(preview, weekly)
  const due = new Date(scheduled.nextAt)
  // At UTC+8, Monday 09:45 falls at Monday 01:45 UTC.
  assert.equal(due.getUTCDay(), 1)
  assert.equal(due.toISOString().slice(11, 19), '01:45:00')
  assert.ok(due.getTime() > start && due.getTime() <= Date.now() + 7 * 86400000)
  assert.equal(scheduled.trigger, '定时')
  await call(preview, { ...weekly, zone: 'Unrecognized/Zone' }, { status: 400 })
  await call(preview, { ...previewSpec, trigger: '指标', condition: '退货率异常' }, { status: 400 })
  assert.deepEqual(await ownTasks(), [])
  assert.deepEqual(await ownRules(), [])
  pass('预览返回绑定团队和执行者，上海时间每周一 09:45 正确换算，非法时区和指标被拒，无规则或任务落库', {
    projected,
    scheduled,
  })
  const members = await call('/teams/' + f.secondTeamId + '/members')
  const agent = members.find((m) => m.memberType === 'AGENT' && m.status === 'ACTIVE')
  assert.ok(agent)
  assert.ok(!members.some((m) => m.userId === f.users.dev && m.status === 'ACTIVE'))
  const other = { ...previewSpec, executor: 'studio', teamId: f.secondTeamId, agentMemberId: agent.id }
  assert.equal((await call(preview, other)).agentMemberId, agent.id)
  await call(preview, other, { actor: 'lu', status: 403 })
  await call(preview, { ...previewSpec, agentMemberId: agent.id }, { status: 403 })
  assert.deepEqual(await ownRules(), [])
  pass('同一份预览仅允许有权团队成员操作，跨队执行者不可绑定')
}
async function create(suffix, spec) {
  const clientKey = batch + '-' + suffix
  const draft = { clientKey, version: 0, spec: { ...common, ...spec, title: clientKey + ' 退货对账' } }
  const rule = await call(endpoint, draft)
  const path = endpoint + '/' + rule.id
  const state = { rule, path, read: async () => (await call(endpoint)).find((v) => v.rule.id === rule.id) }
  state.change = async (status, deny) => {
    const next = await call(
      path + '/status',
      { version: state.rule.version, status },
      { status: deny || 200 },
    )
    if (deny) return next
    state.rule = next
    assert.equal(next.status, status)
    assert.ok(!next.nextAt)
  }
  state.run = (data, opts) =>
    call(path + '/runs', { version: state.rule.version, kind: 'event', ...data }, opts)
  managed.push(state)
  assert.equal(rule.status, '草稿')
  assert.equal(rule.owner, f.users.owner)
  assert.equal(rule.spec.zone, 'Asia/Shanghai')
  assert.equal(rule.spec.teamId, f.teamId)
  assert.ok(!rule.nextAt)
  return state
}
try {
  await step('PR26 试运行与范围授权', previewChecks)
  await step('PR26/27 条件及规则版本', async () => {
    const r = await create('condition', { trigger: '条件', condition: '批次已核准', action: '只提醒我' })
    const event = { eventId: batch + '-approval', signal: '批次已核准' }
    await r.run(event, { status: 409 })
    assert.equal((await r.read()).runs.length, 0)
    await r.change('已启用')
    await r.run({ ...event, signal: '待核准' }, { status: 400 })
    await r.run(event, { actor: 'lu', status: 404 })
    assert.equal(
      (await call(endpoint, undefined, { actor: 'lu' })).some((v) => v.rule.id === r.rule.id),
      false,
    )
    assert.equal((await r.read()).runs.length, 0)
    pass('条件不匹配与其他成员触发均被拒，草稿及失败请求无运行凭据')
    const receipts = await Promise.all(Array.from({ length: 4 }, () => r.run(event)))
    assert.equal(new Set(receipts.map((o) => o.id)).size, 1)
    assert.equal(receipts.filter((o) => o.duplicate).length, 3)
    const [run] = (await r.read()).runs
    assert.equal(run.trigger, '条件触发')
    assert.equal(run.status, '已完成')
    assert.equal(run.action, '只提醒我')
    assert.ok(!run.taskId)
    assert.match(run.reason, /提醒/)
    pass('同一批次并发四次只有一条提醒凭据，无独立任务', { run: run.id })
    const previous = r.rule.version
    await r.change('已暂停')
    await r.run({ ...event, eventId: batch + '-late' }, { status: 409 })
    await r.change('已启用')
    await r.run({ ...event, version: previous }, { status: 409 })
    const replay = await r.run(event)
    assert.equal(replay.id, run.id)
    assert.equal(replay.duplicate, true)
    assert.equal((await r.read()).runs.length, 1)
    pass('暂停拒绝投递，恢复后旧版本被拒，同批次仍去重')
    await r.change('已归档')
    await r.change('已启用', 409)
    await r.run(event, { status: 409 })
    pass('归档后不能再次启用或接收迟到事件')
  })
  await step('PR26 指标边界', async () => {
    await call(
      endpoint,
      {
        version: 0,
        clientKey: batch + '-invalid',
        spec: { ...common, title: batch + '-invalid', trigger: '指标', condition: '退货率超标' },
      },
      { status: 400 },
    )
    const r = await create('metric', { trigger: '指标', condition: '退货率 >= 5.25' })
    await r.change('已启用')
    const threshold = { eventId: batch + '-threshold', signal: '退货率' }
    for (const data of [{}, { value: 5.2499 }, { signal: '次品率', value: 6 }])
      await r.run({ ...threshold, ...data }, { status: 400 })
    assert.equal((await r.read()).runs.length, 0)
    const first = await r.run({ ...threshold, value: 5.25 })
    const repeat = await r.run({ ...threshold, value: 5.26 })
    assert.equal(first.id, repeat.id)
    assert.equal(repeat.duplicate, true)
    await r.run({ ...threshold, eventId: batch + '-next', value: 5.26 })
    const runs = (await r.read()).runs
    assert.equal(runs.length, 2)
    assert.ok(
      runs.every(
        (x) => x.status === '已完成' && x.action === '只记录' && !x.taskId && x.trigger === '指标触发',
      ),
    )
    pass('指标格式、缺值、名称、阈值上下界和同批次值变更按规则处理', { runs: runs.map((x) => x.id) })
    await r.run({ kind: 'retry', runId: first.id }, { status: 409 })
    const previous = r.rule.version
    const update = {
      version: previous,
      clientKey: r.rule.clientKey,
      spec: { ...r.rule.spec, condition: '退货率 > 6.00' },
    }
    r.rule = await call(r.path, update, { method: 'PUT' })
    assert.equal(r.rule.status, '草稿')
    await call(r.path, update, { method: 'PUT', status: 409 })
    const fresh = { eventId: batch + '-fresh', signal: '退货率', value: 6 }
    await r.run(fresh, { status: 409 })
    await r.change('已启用')
    await r.run({ ...fresh, version: previous }, { status: 409 })
    await r.run(fresh, { status: 400 })
    const current = await r.run({ ...fresh, value: 6.01 })
    const history = (await r.read()).runs
    assert.equal(history.length, 3)
    assert.equal(history.find((x) => x.id === current.id).ruleVersion, r.rule.version)
    assert.equal(history.find((x) => x.id === first.id).ruleVersion, previous)
    pass('已成功记录不可重试，修改阈值后回到草稿，旧修订不可覆盖或投递，历史仍归属各自版本', {
      previous,
      current: r.rule.version,
    })
  })
  await step('PR26–28 事件派工和依赖', async () => {
    const e = await create('dispatch', { trigger: '事件', condition: '本批退货入账', action: '创建独立任务' })
    const event = { eventId: batch + '-batch01', signal: '本批退货入账' }
    await e.run(event, { status: 409 })
    assert.deepEqual(await ownTasks(), [])
    pass('独立任务规则存为草稿时拒绝执行，团队无新增同批任务')
    await e.change('已启用')
    await e.run({ ...event, signal: '物流未签收' }, { status: 400 })
    const order = await e.run(event)
    assert.equal((await e.run(event)).id, order.id)
    const first = (await e.read()).runs.find((x) => x.id === order.id)
    assert.equal(first.status, '执行中', first.reason)
    assert.ok(first.taskId)
    const task = '/tasks/' + first.taskId
    const upstream = await call(task)
    assert.ok(upstream.title.startsWith(batch))
    const next = await e.run({ ...event, eventId: batch + '-batch02' })
    const blocked = (await e.read()).runs.find((x) => x.id === next.id)
    assert.equal(blocked.status, '已跳过')
    assert.ok(!blocked.taskId)
    assert.equal((await ownTasks()).length, 1)
    pass('事件匹配只派一项任务，重叠批次按跳过策略处理', {
      task: upstream.id,
      run: first.id,
      skipped: blocked.id,
    })
    const dep = await create('upstream', { trigger: '依赖', condition: upstream.id })
    await dep.change('已启用')
    const stale = upstream.id + '@' + upstream.version
    await dep.run({ eventId: stale }, { status: 400 })
    assert.equal((await dep.read()).runs.length, 0)
    const activation = await eventually(async () =>
      (await call('/teams/' + f.teamId + '/activations')).find(
        (a) => a.taskId === upstream.id && a.status === 'SUCCEEDED' && a.finalMessageId,
      ),
    )
    assert.equal(activation.teamMemberId, leader.id)
    const messages = async () =>
      (await call('/conversations/' + upstream.conversationId + '/messages?limit=100&afterSeq=0')).items
    const answer = (await messages()).find((m) => m.id === activation.finalMessageId)
    assert.equal(answer.activationId, activation.id)
    assert.equal(answer.senderMemberId, leader.id)
    assert.ok(answer.contentText.includes('合计 10 / 200，退货率 5.00%'))
    assert.ok(answer.contentText.includes('江北 7 / 140') && answer.contentText.includes('城西 3 / 60'))
    pass('事件创建任务后核算 Worker 完成，任务会话回读精确匹配执行号和汇总明细', {
      task: upstream.id,
      activation: activation.id,
      reply: answer.id,
    })
    await step('PR26 续办试运行不投递', async () => {
      const before = (await messages()).map((m) => m.id)
      const state = await e.read()
      const draft = { ...previewSpec, action: '续办已有任务', continueId: upstream.id }
      const plan = await call(preview, draft)
      assert.equal(plan.action, '续办已有任务')
      assert.equal(plan.agentMemberId, leader.id)
      assert.deepEqual(
        (await messages()).map((m) => m.id),
        before,
      )
      assert.deepEqual((await e.read()).runs, state.runs)
      assert.equal((await ownTasks()).length, 1)
      pass('预览续办后目标任务的消息与运行凭据保持原样，无重复派工', { task: upstream.id, messages: before })
    })
    const file = batch + '.md',
      data = new FormData()
    data.append('file', new Blob([answer.contentText], { type: 'text/markdown' }), file)
    await call('/workspaces/' + upstream.workspaceId + '/files:upload?path=' + file, data, { actor: 'lu' })
    const published = await call(
      task + '/artifacts:publish',
      {
        teamId: f.teamId,
        rootTaskId: upstream.id,
        workspaceId: upstream.workspaceId,
        sourcePath: file,
        artifactName: '批次复核表 ' + batch,
        note: '退货率复核',
        visibility: 'TEAM',
      },
      { actor: 'lu', key: 'publish' },
    )
    assert.equal(
      (await call('/artifact-versions/' + published.version.id + ':content')).content,
      answer.contentText,
    )
    const submitted = await call(
      task + ':submit',
      {
        expectedVersion: (await call(task)).version,
        artifactVersionIds: [published.version.id],
        note: '已按入库门店核对',
      },
      { actor: 'lu', key: 'submit' },
    )
    const todo = '/todos/' + submitted.todoId
    const request = await call(todo)
    await call(
      todo + ':decide',
      { expectedVersion: request.version, decision: 'APPROVE', comment: '按汇总数复算通过' },
      { key: 'accept' },
    )
    const completed = await call(task)
    assert.equal(completed.status, 'COMPLETED')
    const source = completed.id + '@' + completed.version
    assert.notEqual(stale, source)
    await dep.run({ eventId: stale }, { status: 400 })
    const system = await eventually(async () => (await dep.read()).runs.find((x) => x.status === '已完成'))
    assert.equal(system.trigger, '依赖触发')
    assert.equal(system.actor, '系统')
    assert.equal(system.event, source)
    const again = await dep.run({ eventId: source })
    assert.equal(again.duplicate, true)
    assert.equal(again.id, system.id)
    assert.equal((await dep.read()).runs.length, 1)
    assert.equal((await e.read()).runs.find((r) => r.id === order.id).status, '已完成')
    pass('上游提交真实成果、另一账号验收，系统自动按完成版本触发一次，未完成和旧版本被拒', {
      source,
      artifact: published.version.id,
      todo: submitted.todoId,
      run: system.id,
    })
  })
  await step('PR27 运行队列取消', async () => {
    const r = await create('queue', {
      trigger: '事件',
      condition: '单据齐全',
      action: '创建独立任务',
      overlap: '排队',
    })
    await r.change('已启用')
    const first = { eventId: batch + '-Q1', signal: '单据齐全' }
    const running = await r.run(first)
    const waiting = await r.run({ ...first, eventId: batch + '-Q2' })
    const queue = (await r.read()).runs
    const active = queue.find((x) => x.id === running.id)
    assert.equal(active.status, '执行中', active.reason)
    assert.equal(queue.find((x) => x.id === waiting.id).status, '排队中')
    await r.run({ kind: 'cancel', runId: waiting.id })
    await r.run({ kind: 'cancel', runId: running.id })
    assert.equal((await call('/tasks/' + active.taskId)).status, 'CANCELLED')
    assert.equal((await r.run(first)).duplicate, true)
    const after = (await r.read()).runs
    assert.equal((await ownTasks()).filter((t) => t.title.startsWith(r.rule.clientKey)).length, 1)
    assert.equal(after.length, 2)
    assert.ok(after.every((x) => x.status === '已取消' && !x.dueAt))
    pass('重叠事件排队，取消待执行项与在途任务后重放同一事件不重启', {
      task: active.taskId,
      queue: waiting.id,
      run: running.id,
    })
  })
} finally {
  for (const r of managed.reverse())
    await step('归档 ' + r.rule.clientKey, async () => {
      const view = await r.read()
      for (const run of view.runs)
        if (run.dueAt || (run.status === '执行中' && run.action === '创建独立任务'))
          await r.run({ kind: 'cancel', runId: run.id })
      if (r.rule.status !== '已归档') await r.change('已归档')
      const saved = await r.read()
      assert.equal(saved.rule.status, '已归档')
      report.rules.push({
        id: r.rule.id,
        key: r.rule.clientKey,
        trigger: r.rule.spec.trigger,
        status: saved.rule.status,
        runs: saved.runs,
      })
    })
  report.finished = new Date().toISOString()
  save()
}
assert.equal(report.errors.length, 0, '详见 automation.json')
