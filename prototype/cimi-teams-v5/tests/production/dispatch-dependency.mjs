import assert from 'node:assert/strict'
import { execFileSync } from 'node:child_process'
import { readFile, writeFile, mkdir, rename } from 'node:fs/promises'
import { setTimeout as sleep } from 'node:timers/promises'
import { fileURLToPath } from 'node:url'
import { launch } from '../browser.mjs'
import { api, origin, fixture, serviceFetch, results } from './session.mjs'
import { observe } from './observe.mjs'
assert.equal(origin, 'https://127.0.0.1:5444')
assert.equal(process.env.CIMI_URL, origin)
assert.equal(process.env.CIMI_TRACE, '1')
const root = fileURLToPath(new URL('../../../../', import.meta.url))
const runtime = root + '.trellis/.runtime/teams-acceptance/'
const read = async (name) => (await readFile(runtime + name, 'utf8')).trim()
const batch = 'dep' + Date.now().toString(36),
  revision = await read('ready')
const file = 'dispatch-dependency',
  now = () => new Date().toISOString()
const report = {
  batch,
  revision,
  origin,
  startedAt: now(),
  pass: false,
  checks: [],
  samples: [],
  receipts: [],
  errors: [],
  screens: [],
}
const save = () => writeFile(results + file + '.json', JSON.stringify(report, null, 2) + '\n')
await mkdir(results + 'archive', { recursive: true })
for (const [source, suffix] of [
  [file + '.json', '.json'],
  ['observations/' + file + '.jsonl', '.jsonl'],
]) {
  try {
    await rename(results + source, results + 'archive/' + file + '-before-' + batch + suffix)
  } catch (e) {
    if (e.code !== 'ENOENT') throw e
  }
}
const browser = await launch(),
  btn = (page, name) => page.getByRole('button', { name, exact: true })
let p, project, path, manager, t, current
const get = (url) => api(p, url)
const post = (url, data) => api(p, url, 'POST', data, { 'Idempotency-Key': crypto.randomUUID() })
const poll = async (label, fn, ms = 25000) => {
  const end = Date.now() + ms
  do {
    const result = await fn()
    if (result) return result
    await sleep(320)
  } while (Date.now() < end)
  throw Error('等待超时 ' + label)
}
async function check(name, fn) {
  const item = { name, started: now(), pass: false }
  report.checks.push(item)
  item.evidence = await fn()
  item.pass = true
  item.finished = now()
  await save()
  console.log('PASS', name)
}
async function sample(label) {
  const s = await get(path)
  report.samples.push({ label, ...s })
  await save()
  return s
}
async function limit(turns) {
  const s = await get(path)
  const updated = await api(p, path, 'PUT', { ...s.limits, turns, concurrency: 1 })
  assert.equal(updated.version, s.limits.version + 1)
  return updated
}
async function screenshot(label) {
  await p.goto(origin + '/#/monitor')
  await p.reload()
  const area = p.getByLabel('工作空间调度', { exact: true })
  await btn(area, '配额与队列').click()
  await btn(area, '收起调度详情').waitFor()
  await area.scrollIntoViewIfNeeded()
  const image = file + '-' + batch + '-' + label + '.png'
  await p.screenshot({ path: results + image, animations: 'disabled' })
  report.screens.push(image)
}

async function user(id) {
  const role = batch + id
  execFileSync(
    'bash',
    [root + 'scripts/production/account.sh', 'acceptance', 'add', role, '调度验收 ' + id + ' ' + batch],
    { stdio: 'ignore' },
  )
  const page = await browser.newPage({
    ignoreHTTPSErrors: true,
    viewport: { width: 1440, height: 975 },
    extraHTTPHeaders: { Origin: origin },
  })
  page.setDefaultTimeout(10000)
  page.on('pageerror', (e) => report.errors.push(e.message))
  await observe(page, role, results)
  await page.goto(origin + '/')
  await page.getByLabel('账号', { exact: true }).fill(role)
  await page.getByLabel('密码', { exact: true }).fill(await read('initial/' + role + '.txt'))
  const [me] = await Promise.all([
    page.waitForResponse((r) => r.url() === origin + '/api/v1/me'),
    btn(page, '登录').click(),
  ])
  assert.equal(me.status(), 200)
  const account = (await me.json()).data
  assert.equal(account.username, role)
  return { page, id: account.id }
}
async function addBot(space) {
  const owner = fixture().users.owner
  const members = '/projects/' + space + '/members'
  await post(members, { members: [{ userId: owner, role: 'ADMIN' }] })
  try {
    const res = await serviceFetch('/api/v1/agents', 'me', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        projectId: space,
        clientKey: 'cashier' + space.slice(0, 10),
        name: '退货台账核对员 ' + space.slice(0, 6),
        personal: false,
        providerCode: 'OPENCODE_ACP',
        model: 'teams-calculator',
        instructions: '根据明细计算退货率。',
        autoPostOutput: true,
      }),
    })
    const body = await res.json()
    assert.equal(body.code, 'OK', body.message)
    return body.data.id
  } finally {
    await api(p, members + '/' + owner, 'DELETE')
  }
}
async function team(space, bot, index) {
  const t = await post('/teams', {
    projectId: space,
    clientKey: batch + index,
    name: '对账台 ' + index + ' ' + batch,
  })
  const base = '/teams/' + t.id
  const [agent] = await post(base + '/members', {
    members: [
      {
        type: 'AGENT',
        agentDefinitionId: bot,
        displayName: '核算专员 ' + index,
        responsibility: '计算退货率',
      },
    ],
  })
  await post(base + '/members/' + agent.id + ':setLeader')
  const channel = (await get('/conversations?type=TEAM_CHANNEL&teamId=' + t.id)).find(
    (row) => row.defaultChannel,
  )
  const human = (await get(base + '/members')).find((row) => row.memberType === 'HUMAN')
  return {
    base,
    id: t.id,
    agent: agent.id,
    human: human.id,
    url: '/conversations/' + channel.id + '/messages',
    index,
  }
}

const task = (x) => '/tasks/' + x.id
const state = (x) => get(task(x))
const act = async (x, action, extra = {}) =>
  post(task(x) + ':' + action, { expectedVersion: (await state(x)).version, ...extra })
const rootTask = (title, extra = {}) =>
  post('/tasks', {
    teamId: t.id,
    title: batch + ' ' + title,
    completionCriteria: '确认订单退货率',
    businessOwnerMemberId: t.human,
    acceptorMemberId: t.human,
    priority: 'MEDIUM',
    acceptanceMode: 'SELF',
    autoStart: true,
    ...extra,
  })
const child = (title, n, deps = []) =>
  post(task(current) + '/subtasks', {
    title,
    description: '按明细计算退货率\n门店,有效订单,退货单\n南京,60,' + n + '\n苏州,40,3',
    assigneeMemberId: t.agent,
    completionCriteria: '计算退货单数占总单数的百分比',
    acceptanceMode: 'SELF',
    priority: 'MEDIUM',
    dependsOn: deps.map((x) => x.id),
  })
const attempts = async (node) => (await get(t.base + '/activations')).filter((a) => a.taskId === node.id)
async function receipt(node, expected) {
  const run = await poll('执行 ' + node.title, async () =>
    (await attempts(node)).find((a) => a.status === 'SUCCEEDED'),
  )
  const detail = await poll('执行确认 ' + node.title, async () => {
    const d = await get('/activations/' + run.id)
    return d.triggers.some((entry) => entry.status === 'DONE') && d
  })
  const messages = (await get('/conversations/' + node.conversationId + '/messages')).items.filter(
    (m) => m.activationId === run.id,
  )
  const refs = detail.triggers.filter((row) => row.triggerType === 'TASK_ASSIGNED')
  assert.deepEqual(
    refs.map((row) => row.triggerRefId),
    [node.id],
  )
  assert.equal(refs[0].status, 'DONE')
  assert.equal(messages.length, 1)
  assert.equal(messages[0].id, run.finalMessageId)
  assert.equal(messages[0].senderMemberId, t.agent)
  if (expected) assert.ok(messages[0].contentText.includes(expected), messages[0].contentText.slice(0, 130))
  assert.equal((await attempts(node)).length, 1)
  const r = {
    task: node.id,
    activation: run.id,
    session: run.teamSessionId,
    memberSession: run.memberSessionId,
    worker: run.workerId,
    trigger: refs[0].id,
    reply: run.finalMessageId,
    expected,
    claimed: run.claimedAt,
    ended: run.endedAt,
  }
  report.receipts.push(r)
  return r
}
async function setup() {
  manager = await user('owner')
  p = manager.page
  assert.deepEqual(await get('/projects'), [])
  await p.getByLabel('工作空间名称').fill('依赖和派发 ' + batch)
  const [created] = await Promise.all([
    p.waitForResponse((r) => r.request().method() === 'POST' && r.url().endsWith('/api/v1/projects')),
    btn(p, '创建工作空间').click(),
  ])
  project = (await created.json()).data.id
  assert.equal((await get('/projects')).find((r) => r.id === project).ownerUserId, manager.id)
  path = '/projects/' + project + '/dispatch'
  await p.locator('.team-switch summary').filter({ hasText: batch }).waitFor()
  t = await team(project, await addBot(project), 'A')
  assert.ok(
    !(await get('/projects/' + project + '/members')).some(
      (m) => m.userId === fixture().users.owner && m.status === 'ACTIVE',
    ),
  )
  const warmup = await rootTask('确认统计范围', { assigneeMemberId: t.agent })
  const r = await receipt(warmup)
  const s = await sample('独立空间首笔实际结算')
  assert.equal(s.usage.settled.turns, 1)
  await limit(1)
  return { project, team: t.id, bot: t.agent, receipt: r }
}
async function dependency() {
  current = await rootTask('收款退货交叉复核')
  const a = await child('核算南京收款', 4)
  const b = await child('复核南京退货', 5, [a])
  assert.equal(a.conversationId, b.conversationId)
  assert.equal(a.assigneeMemberId, b.assigneeMemberId)
  assert.equal(a.status, 'READY')
  assert.equal(b.status, 'BLOCKED')
  report.branch = { root: current.id, conversation: a.conversationId, a: a.id, b: b.id }
  await poll('两项均已入队', async () => (await get(path)).waiting === 2)
  await sample('限额已用尽，两个工作项在同一会话排队')
  await limit(2)
  const released = await poll('解除限额后重新核对依赖', async () => {
    const s = await get(path)
    return (s.usage.settled.turns === 2 || s.queue.some((q) => q.cause === 'TASK_BLOCKED')) && s
  })
  await sample('放开一个名额')
  await screenshot('dependency')
  const first = await receipt(a, '合计 7 / 100，退货率 7.00%')
  assert.equal((await attempts(b)).length, 0)
  assert.equal((await state(b)).status, 'BLOCKED')
  const waiting = await sample('前置项独立执行，下游仍须等待实际完成')
  assert.equal(waiting.waiting, 1)
  assert.equal(waiting.queue[0].cause, 'TASK_BLOCKED')
  assert.equal(waiting.usage.settled.turns, 2)
  await limit(null)
  await act(a, 'start')
  const saved = await act(a, 'submit', { note: '已核实 100 单中退货 7 单。' })
  assert.equal(saved.task.status, 'COMPLETED')
  const second = await receipt(b, '合计 8 / 100，退货率 8.00%')
  assert.ok(first.memberSession)
  assert.equal(first.memberSession, second.memberSession)
  assert.notEqual(first.activation, second.activation)
  assert.ok(first.ended <= second.claimed)
  const end = await sample('前置完成后自动重派下游')
  assert.equal(end.waiting, 0)
  assert.equal(end.usage.settled.turns, 3)
  return { first, second, afterRelease: released.waiting }
}
async function setBudget(url, turns, expectedVersion = 0) {
  const result = await api(p, url, 'PUT', { tokens: 100000, expectedVersion, execution: { turns } })
  assert.equal(result.execution.turns, turns)
  return result
}
async function pauseAndBudget() {
  const start = (await get(path)).usage.settled.turns
  await limit(start)
  current = await rootTask('同一会话多门店独立复核')
  const held = await child('待核实上海明细', 6)
  const paused = await act(held, 'pause', { reason: '原始凭证待补充' })
  assert.equal(paused.status, 'PAUSED')
  const next = await child('核算南京第一批', 8)
  const last = await child('核算南京第二批', 10)
  const teamPath = t.base + '/token-budget',
    rootPath = teamPath + '?rootTaskId=' + current.id
  const teamCap = await setBudget(teamPath, start)
  await poll('单个暂停项和两个空间限额项', async () => {
    const s = await get(path)
    return (
      s.queue.filter((row) => row.cause === 'TASK_PAUSED').length === 1 &&
      s.queue.filter((row) => row.cause === 'WORKSPACE_TURNS').length === 2
    )
  })
  const prior = await sample('同一成员会话内暂停与额度等待分别归因')
  await limit(null)
  await poll(
    '放开空间后仍受团队预算限制',
    async () => (await get(path)).queue.filter((row) => row.cause === 'TEAM_BUDGET').length === 2,
  )
  const blocked = await sample('空间限额解除，团队限额继续生效')
  assert.equal(blocked.blocked, null)
  assert.equal(blocked.usage.running, 0)
  assert.equal(blocked.usage.reserved, 0)
  const request = (await get(teamPath)).todoId
  assert.ok(request)
  assert.equal((await get('/todos/' + request)).status, 'OPEN')
  await screenshot('one-paused')
  await setBudget(teamPath, null, teamCap.version)
  assert.equal((await get('/todos/' + request)).decision, 'APPROVE')
  const first = await receipt(next, '合计 11 / 100，退货率 11.00%')
  const second = await receipt(last, '合计 13 / 100，退货率 13.00%')
  assert.equal(first.memberSession, second.memberSession)
  assert.ok(first.ended <= second.claimed)
  assert.equal(first.trigger, prior.queue[1].id)
  assert.equal(second.trigger, prior.queue[2].id)
  assert.equal((await attempts(held)).length, 0)
  const remaining = await sample('按同级到达顺序分别领取，暂停项未执行')
  assert.equal(remaining.waiting, 1)
  assert.equal(remaining.queue[0].id, prior.queue[0].id)
  assert.equal(remaining.queue[0].cause, 'TASK_PAUSED')
  assert.equal(remaining.usage.settled.turns, start + 2)
  const rootCap = await setBudget(rootPath, 2)
  assert.equal(rootCap.turnsUsed, 2)
  const resumed = await act(held, 'resume')
  assert.equal(resumed.status, 'READY')
  await poll('任务恢复后重新校验根任务预算', async () => (await get(path)).queue[0]?.cause === 'TEAM_BUDGET')
  const rootBlock = await sample('暂停解除，根任务预算仍约束同一编号')
  assert.equal(rootBlock.queue[0].id, remaining.queue[0].id)
  const rootRequest = (await get(rootPath)).todoId
  assert.ok(rootRequest)
  assert.notEqual(rootRequest, request)
  assert.equal((await attempts(held)).length, 0)
  await setBudget(rootPath, 3, rootCap.version)
  assert.equal((await get('/todos/' + rootRequest)).decision, 'APPROVE')
  const final = await receipt(held, '合计 9 / 100，退货率 9.00%')
  assert.equal(final.trigger, remaining.queue[0].id)
  assert.equal(final.memberSession, first.memberSession)
  const end = await sample('三个子项各执行一次，限额和预留均可回读')
  assert.equal(end.usage.settled.turns, start + 3)
  assert.equal((await get(rootPath)).turnsUsed, 3)
  assert.deepEqual([end.usage.running, end.usage.reserved, end.waiting], [0, 0, 0])
  return { first, second, final, request, rootRequest, root: current.id }
}
async function beyondBatch() {
  current = await rootTask('核算不同区域的退货率')
  const gate = await post(task(current) + '/subtasks', {
    title: '待取得分区授权',
    assigneeMemberId: t.human,
    completionCriteria: '分区负责人确认',
    priority: 'MEDIUM',
    acceptanceMode: 'SELF',
    dependsOn: [],
  })
  const blocked = []
  for (let i = 0; i < 20; i++) blocked.push(await child('待分区确认 ' + i, 1 + i, [gate]))
  assert.ok(blocked.every((item) => item.status === 'BLOCKED'))
  await poll('前 20 个工作项均在等待依赖', async () => (await get(path)).waiting === 20)
  const before = await sample('首个领取批次全部因前置未完成而等待')
  assert.ok(before.queue.every((entry) => entry.cause === 'TASK_BLOCKED'))
  const sibling = await child('已获独立授权的门店', 11)
  const result = await receipt(sibling, '合计 14 / 100，退货率 14.00%')
  const still = await sample('首批未领取时仍可执行其后的独立项')
  assert.equal(still.usage.settled.turns, before.usage.settled.turns + 1)
  assert.deepEqual(still.queue, before.queue)
  const ids = new Set(blocked.map((x) => x.id))
  assert.ok(!(await get(t.base + '/activations')).some((a) => ids.has(a.taskId)))
  const closed = await act(current, 'cancel', { reason: '停止尚未取得授权的分区核算' })
  assert.equal(closed.status, 'CANCELLED')
  const final = await sample('取消测试根任务，剩余前置等待项全部清理')
  assert.deepEqual([final.waiting, final.usage.running, final.usage.reserved], [0, 0, 0])
  return { root: current.id, gate: gate.id, blocked: [...ids], sibling: result }
}

try {
  await check('新账号与专属核算团队产生实际用量，空间限额按已结算调用收紧', setup)
  await check('同一 Bot 同会话的下游不得拖住可执行前置，完成前置后仅唤醒一次下游', dependency)
  await check('同一会话暂停一项、其余两项按顺序核算，空间与团队和根任务预算分别重检', pauseAndBudget)
  await check('同一成员前 20 项等待依赖，下一批的独立工作项仍可领取', beyondBatch)
  assert.equal(await read('ready'), revision)
  assert.deepEqual(report.errors, [])
  report.pass = true
} catch (e) {
  const err = String(e.message)
    .split(/Call log:|cookie:|authorization:|__host-/i)[0]
    .slice(0, 380)
  report.errors.push(err)
  if (report.checks.length) report.checks.at(-1).error = err
  console.error(
    'FAIL',
    err,
    String(e.stack)
      .split('\n')
      .filter((x) => x.includes('dispatch-dependency.mjs'))
      .slice(0, 2),
  )
  if (path) await sample('失败现场').catch(() => {})
  if (current) {
    const [a, b] = await Promise.all(
      [report.branch?.a, report.branch?.b].map(async (id) =>
        id ? { status: (await state({ id })).status, activations: (await attempts({ id })).length } : null,
      ),
    ).catch(() => [])
    report.blockingEvidence = { a, b }
    await act(current, 'cancel', { reason: '保留排队证据后关闭本轮验收项目任务' })
      .then((s) => (report.cleanup = s.status))
      .catch(() => {})
  }
  process.exitCode = 1
} finally {
  await browser.close()
  report.finishedAt = now()
  await save()
  if (!report.pass)
    await writeFile(
      results + 'archive/' + file + '-' + revision + '-' + batch + '.json',
      JSON.stringify(report, null, 2) + '\n',
    )
}
