// Isolated local acceptance only. All usage below comes from the normal calculator Worker.
import assert from 'node:assert/strict'
import { execFileSync } from 'node:child_process'
import { mkdir, readFile, rename, writeFile } from 'node:fs/promises'
import { setTimeout as sleep } from 'node:timers/promises'
import { fileURLToPath } from 'node:url'
import { launch } from '../browser.mjs'
import { api, fixture, origin, results, serviceFetch } from './session.mjs'
import { observe } from './observe.mjs'
import { chooseOption } from './key-selection.mjs'

assert.equal(origin, 'https://127.0.0.1:5444')
assert.equal(process.env.CIMI_URL, origin)
const root = fileURLToPath(new URL('../../../../', import.meta.url))
const state = root + '.trellis/.runtime/teams-acceptance/'
const revision = async () => (await readFile(state + 'ready', 'utf8')).trim()
const batch = 'bounds' + Date.now().toString(36)
const suite = 'dispatch-boundaries'
const file = results + suite + '.json'
const now = () => new Date().toISOString()
const report = {
  batch,
  revision: await revision(),
  origin,
  startedAt: now(),
  pass: false,
  checks: [],
  screens: [],
  samples: [],
  receipts: [],
  errors: [],
  selections: [],
}
const save = () => writeFile(file, JSON.stringify(report, null, 2) + '\n')
await mkdir(results + 'archive', { recursive: true })
await rename(
  results + 'observations/' + suite + '.jsonl',
  results + 'archive/' + suite + '-' + batch + '.jsonl',
).catch((e) => {
  if (e.code !== 'ENOENT') throw e
})
const browser = await launch()
const p = await browser.newPage({
  ignoreHTTPSErrors: true,
  viewport: { width: 1440, height: 1050 },
  extraHTTPHeaders: { Origin: origin },
})
p.setDefaultTimeout(12000)
await observe(p, batch, results)
const brief = (e) => e.message.split('\n')[0].slice(0, 250)
p.on('pageerror', (e) => report.errors.push(brief(e)))
const button = (page, name) => page.getByRole('button', { name, exact: true }).first()
const get = (url) => api(p, url)
const post = (url, data) => api(p, url, 'POST', data)
const put = (url, data) => api(p, url, 'PUT', data)
let manager,
  project,
  path,
  sequence = 0
const questions = []
const until = async (label, fn) => {
  for (let i = 0; i < 120; i++) {
    const found = await fn()
    if (found) return found
    await sleep(200)
  }
  throw Error('未等到' + label)
}
async function check(name, run) {
  const row = { name, pass: false, startedAt: now() }
  report.checks.push(row)
  console.log('CHECK', name)
  try {
    row.evidence = await run()
    row.pass = true
    console.log('PASS', name)
  } catch (e) {
    row.error = brief(e)
    throw e
  } finally {
    row.finishedAt = now()
    await save()
  }
}
async function setup() {
  execFileSync(
    'bash',
    [root + 'scripts/production/account.sh', 'acceptance', 'add', batch, '独立预算验收 ' + batch],
    { stdio: 'ignore' },
  )
  await p.goto(origin)
  await p.getByLabel('账号', { exact: true }).fill(batch)
  const pass = (await readFile(state + 'initial/' + batch + '.txt', 'utf8')).trim()
  await p.getByLabel('密码', { exact: true }).fill(pass)
  await button(p, '登录').click()
  const input = p.getByLabel('工作空间名称')
  await input.waitFor()
  const status = await (await p.request.get(origin + '/auth/status')).json()
  assert.equal(status.mode, 'acceptance')
  assert.equal(status.revision, report.revision)
  manager = await get('/me')
  assert.equal(manager.username, batch)
  assert.equal((await get('/projects')).length, 0)
  const title = '预算分层核算 ' + batch
  await input.fill(title)
  const [res] = await Promise.all([
    p.waitForResponse((r) => r.request().method() === 'POST' && r.url() === origin + '/api/v1/projects'),
    button(p, '创建工作空间').click(),
  ])
  const workspace = (await res.json()).data
  assert.equal(workspace.ownerUserId, manager.id)
  assert.equal(workspace.name, title)
  project = workspace.id
  report.project = project
  path = '/projects/' + project + '/dispatch'
  await p.locator('.team-switch summary').filter({ hasText: title }).waitFor()
  const owner = fixture().users.owner
  const members = '/projects/' + project + '/members'
  await post(members, { members: [{ userId: owner, role: 'ADMIN' }] })
  let bot
  try {
    const result = await serviceFetch('/api/v1/agents', 'me', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        projectId: project,
        clientKey: 'check' + batch,
        name: '台账预算核对员 ' + batch,
        personal: false,
        providerCode: 'OPENCODE_ACP',
        model: 'teams-calculator',
        instructions: '只依据所提供的门店流水核算退货率。',
        autoPostOutput: true,
      }),
    })
    const body = await result.json()
    assert.equal(body.code, 'OK')
    bot = body.data
    assert.equal(bot.scope.projectId, project)
  } finally {
    await api(p, members + '/' + owner, 'DELETE')
  }
  assert.deepEqual(
    (await get(members)).map((m) => m.userId),
    [manager.id],
  )
  const initial = await get(path)
  assert.equal(initial.limits.version, 0)
  assert.equal(initial.usage.settled.turns, 0)
  const saved = await put(path, {
    period: 'TOTAL',
    concurrency: 1,
    turns: 20,
    activeMs: 600000,
    tokens: 500000,
    version: 0,
  })
  assert.deepEqual((await get(path)).limits, saved)
  report.bot = bot.id
  return { project, agent: bot.id, model: bot.model, limits: saved }
}
async function makeTeam(code) {
  const team = await post('/teams', {
    projectId: project,
    clientKey: batch + code,
    name: code + ' 组账单复核 ' + batch,
  })
  assert.equal(team.projectId, project)
  const base = '/teams/' + team.id
  const [bot] = await post(base + '/members', {
    members: [
      {
        type: 'AGENT',
        agentDefinitionId: report.bot,
        displayName: code + ' 组核算员',
        responsibility: '核对各店退货比例',
      },
    ],
  })
  await post(base + '/members/' + bot.id + ':setLeader')
  const human = (await get(base + '/members')).find((m) => m.userId === manager.id)
  const channel = (await get('/conversations?type=TEAM_CHANNEL&teamId=' + team.id)).find(
    (c) => c.defaultChannel,
  )
  return {
    id: team.id,
    name: team.name,
    base,
    agent: bot.id,
    human: human.id,
    channel: channel.id,
    budget: base + '/token-budget',
  }
}
async function cap(url, turns, activeExecMs = 120000) {
  const old = await get(url)
  const limit = await put(url, {
    tokens: 150000,
    execution: { turns, activeExecMs },
    expectedVersion: old?.version ?? 0,
  })
  assert.equal(limit.execution.turns, turns)
  assert.equal(limit.execution.activeExecMs, activeExecMs)
  assert.equal((await get(url)).id, limit.id)
  return limit
}
async function send(team, task) {
  const n = ++sequence
  const url = '/conversations/' + (task?.conversationId || team.channel) + '/messages'
  const payload = {
    clientMsgId: batch + '-' + n,
    type: 'TEXT',
    interactionMode: 'NORMAL',
    content: {
      text:
        '预算边界核算 ' +
        batch +
        ' 第 ' +
        n +
        ' 批\n门店,有效订单,退货单\n水岸,60,' +
        (n + 3) +
        '\n港口,40,2',
    },
    mentions: [{ targetType: 'MEMBER', memberId: team.agent }],
  }
  const sent = await post(url, payload)
  const question = {
    team,
    task: task?.id,
    url,
    payload,
    seq: sent.seq,
    id: sent.id,
    expected: '合计 ' + (n + 5) + ' / 100，退货率 ' + (n + 5) + '.00%',
  }
  questions.push(question)
  return question
}
const replies = async (q) =>
  (await get(q.url + '?afterSeq=' + q.seq)).items.filter(
    (x) => x.senderType === 'AGENT' && x.activationId && x.contentText?.includes(q.expected),
  )
async function receipt(q, item) {
  const answer = await until('门店核算回复 ' + q.id, async () => (await replies(q))[0])
  const { activation: a, triggers } = await until('正式执行成功', async () => {
    const d = await get('/activations/' + answer.activationId)
    return d.activation.status === 'SUCCEEDED' && d
  })
  assert.equal(a.finalMessageId, answer.id)
  assert.equal(a.teamId, q.team.id)
  assert.equal(a.taskId || null, q.task || null)
  assert.equal(a.attempt, 1)
  const trigger = triggers.find((t) => t.triggerRefId === q.id)
  assert.equal(trigger.status, 'DONE')
  if (item) assert.equal(trigger.id, item)
  assert.equal((await replies(q)).length, 1)
  const record = {
    team: q.team.id,
    task: q.task,
    question: q.id,
    expected: q.expected,
    reply: answer.id,
    queueId: trigger.id,
    activation: a.id,
    worker: a.workerId,
    attempt: a.attempt,
    claimed: a.claimedAt,
    ended: a.endedAt,
    ms: a.activeExecMs,
  }
  report.receipts.push(record)
  return record
}
async function sample(label, waiting) {
  const state = await until(label, async () => {
    const s = await get(path)
    return s.waiting === waiting && !s.usage.running && !s.usage.reserved && s
  })
  assert.equal(state.queue.length, waiting)
  assert.equal(state.blocked, null)
  assert(state.limits.turns > state.usage.settled.turns)
  assert.equal(state.usage.settled.turns, report.receipts.length)
  report.samples.push({ label, ...state })
  return state
}
async function blocked(q, url, label, previous) {
  const snapshot = await sample(label, 1)
  const [item] = snapshot.queue
  assert.equal(item.teamId, q.team.id)
  assert.equal(item.cause, 'TEAM_BUDGET')
  const limit = await get(url)
  assert(limit.todoId)
  const todo = await get('/todos/' + limit.todoId)
  assert.equal(todo.targetId, limit.id)
  assert.equal(todo.assigneeUserId, manager.id)
  assert.equal(todo.status, 'OPEN')
  if (previous) {
    assert.equal(item.id, previous.item.id)
    assert.equal(limit.todoId, previous.limit.todoId)
  }
  assert.equal((await replies(q)).length, 0)
  const attempts = await get(q.team.base + '/activations?limit=200')
  assert.equal(attempts.length, report.receipts.filter((x) => x.team === q.team.id).length)
  return {
    question: q.id,
    item,
    limit,
    workspaceRemaining: snapshot.limits.turns - snapshot.usage.settled.turns,
  }
}
async function unblocked(q, held, url, turns) {
  const resumed = await cap(url, turns)
  assert(!resumed.todoId)
  assert.equal((await get('/todos/' + held.limit.todoId)).decision, 'APPROVE')
  const run = await receipt(q, held.item.id)
  await sample('追加额度后排队释放 ' + q.id, 0)
  return run
}
async function select(label, value) {
  const el = p.getByLabel(label, { exact: true })
  const option = el.locator('option').filter({ hasText: value })
  await option.first().waitFor({ state: 'attached' })
  const wanted = await option.first().getAttribute('value')
  const method = await chooseOption(el, wanted, value)
  assert.equal(await el.inputValue(), wanted)
  const data = await el.evaluate((x) => ({
    id: x.closest('[data-audit]')?.dataset.audit,
    label: x.selectedOptions[0].label,
  }))
  assert.equal(data.label, value)
  report.selections.push({ ...data, method })
}
async function screen(label, team, held, task) {
  await p.goto(origin + '/#/monitor')
  await p.reload()
  await select('治理团队', team.name)
  if (task) await select('用量范围', task.title)
  await p.getByText(new RegExp(held.limit.todoId)).first().waitFor()
  const area = p.getByLabel('工作空间调度')
  await button(area, '配额与队列').click()
  await area.getByText(new RegExp(held.item.id.slice(0, 8))).waitFor()
  await area.getByText('团队、任务或平台预算受限', { exact: true }).waitFor()
  await area.evaluate((el) => el.scrollIntoView({ block: 'center' }))
  const file = suite + '-' + label + '.png'
  await p.screenshot({ path: results + file, animations: 'disabled' })
  report.screens.push(file)
}
async function tests() {
  await check('独立空间与真实核算服务，空间配额首次保存并回读', setup)
  const a = await makeTeam('A')
  const b = await makeTeam('B')
  report.teams = [a.id, b.id]
  await check('工作空间尚有余量，团队触及 1 次上限后仅该队排队', async () => {
    const budget = await cap(a.budget, 1)
    const first = await receipt(await send(a))
    const question = await send(a)
    const held = await blocked(question, a.budget, '团队调用达到 1 次')
    assert.equal(held.limit.turnsUsed, 1)
    assert.equal(held.limit.id, budget.id)
    assert.equal((await get(a.base + '/usage')).turnCount, 1)
    await screen('team', a, held)
    const expanded = await put(path, { ...(await get(path)).limits, turns: 30 })
    const other = await receipt(await send(b))
    const still = await blocked(question, a.budget, '扩大空间额度、另一团队取得真实回复', held)
    const resumed = await unblocked(question, held, a.budget, 10)
    return { first, held, expanded, other, still, resumed }
  })
  const task = await post('/tasks', {
    teamId: a.id,
    title: 'Q4 退货率复核 ' + batch,
    businessOwnerMemberId: a.human,
    acceptorMemberId: a.human,
    acceptanceMode: 'MANUAL',
    autoStart: true,
  })
  report.root = task.id
  const root = a.budget + '?rootTaskId=' + task.id
  await check('根任务调用额度独立，团队扩容和公共讨论不释放该任务', async () => {
    const initial = await cap(root, 1)
    assert.notEqual(initial.id, (await get(a.budget)).id)
    const first = await receipt(await send(a, task))
    const usage = await get('/tasks/' + task.id + '/usage')
    assert.equal(usage.turnCount, 1)
    const question = await send(a, task)
    const held = await blocked(question, root, '根任务调用达到 1 次')
    const parent = await get(a.budget)
    assert(parent.execution.turns > parent.turnsUsed && !parent.todoId)
    assert.equal(held.limit.turnsUsed, 1)
    assert.equal(held.limit.id, initial.id)
    await screen('task', a, held, task)
    const expanded = await cap(a.budget, 15)
    const bypass = await receipt(await send(a))
    const still = await blocked(question, root, '提高团队额度、同团队公共讨论正常执行', held)
    const resumed = await unblocked(question, held, root, 8)
    return { first, parent, held, expanded, bypass, still, resumed }
  })
  await check('根任务活跃时长等于已结算值，增加调用次数仍等待，补时后沿原队列执行', async () => {
    const usage = await get('/tasks/' + task.id + '/usage')
    assert.equal(usage.turnCount, 2)
    assert(usage.totalActiveExecMs > 0)
    const millis = usage.totalActiveExecMs
    const limit = await cap(root, 8, millis)
    const question = await send(a, task)
    const held = await blocked(question, root, '活跃时长用尽')
    assert.equal(held.limit.activeMsUsed, millis)
    assert(held.limit.turnsUsed < held.limit.execution.turns)
    const changed = await cap(root, 9, millis)
    const still = await blocked(question, root, '只增加调用次数仍然受限', held)
    await screen('time', a, held, task)
    const resumed = await unblocked(question, held, root, 9)
    const replay = await post(question.url, question.payload)
    assert.equal(replay.id, question.id)
    return { limit, held, changed, still, resumed, repeatMessage: replay.id }
  })
  await check('核对每条消息只回复一次，团队、任务和空间账本逐层对齐', async () => {
    await sleep(800)
    const after = await sample('完成后并发、预留与等待归零', 0)
    const sum = (items) => items.reduce((n, r) => n + r.ms, 0)
    const levels = []
    for (const [url, runs] of [
      [a.base + '/usage', report.receipts.filter((r) => r.team === a.id)],
      [b.base + '/usage', report.receipts.filter((r) => r.team === b.id)],
      ['/tasks/' + task.id + '/usage', report.receipts.filter((r) => r.task === task.id)],
    ]) {
      const usage = await get(url)
      assert.equal(usage.turnCount, runs.length)
      assert.equal(usage.totalActiveExecMs, sum(runs))
      levels.push({ url, usage })
    }
    assert.equal(after.usage.settled.activeMs, sum(report.receipts))
    for (const q of questions) assert.equal((await replies(q)).length, 1)
    assert.equal(new Set(report.receipts.map((r) => r.activation)).size, questions.length)
    return { levels, usage: after.usage, replies: questions.length }
  })
  assert.equal(await revision(), report.revision)
  report.pass = !report.errors.length && report.checks.every((c) => c.pass)
}
try {
  await tests()
} catch (e) {
  report.errors.push(brief(e))
  console.error(
    'FAILED',
    brief(e),
    e.stack
      ?.split('\n')
      .filter((l) => l.includes('dispatch-boundaries.mjs:'))
      .slice(0, 3),
  )
  await p.screenshot({ path: results + suite + '-failed.png' }).catch(() => {})
} finally {
  await browser.close()
  report.finishedAt = now()
  await save()
  if (!report.pass) process.exitCode = 1
}
