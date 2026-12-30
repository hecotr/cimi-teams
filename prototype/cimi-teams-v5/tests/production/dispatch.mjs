import { chooseOption } from './key-selection.mjs'
import assert from 'node:assert/strict'
import { readFile, writeFile } from 'node:fs/promises'
import { once } from 'node:events'
import { execFileSync, spawn } from 'node:child_process'
import { fileURLToPath } from 'node:url'
import { setTimeout as sleep } from 'node:timers/promises'
import { launch } from '../browser.mjs'
import { api, origin, fixture, serviceFetch, results } from './session.mjs'
import { observe } from './observe.mjs'

assert.equal(origin, 'https://127.0.0.1:5444')
assert.equal(process.env.CIMI_URL, origin)
const root = fileURLToPath(new URL('../../../../', import.meta.url))
const runtime = root + '.trellis/.runtime/teams-acceptance/'
const read = async (name) => (await readFile(runtime + name, 'utf8')).trim()
const revision = await read('ready')
const parent = Number(await read('run.pid'))
const ps = (...args) => execFileSync('ps', args, { encoding: 'utf8' }).trim()
assert.match(ps('-p', String(parent), '-o', 'command='), /production\/run.sh acceptance/)
const candidates = ps('-ax', '-o', 'ppid=,pid=,command=')
  .split('\n')
  .map((row) => row.trim().match(/^(\d+)\s+(\d+)\s+(.*)$/))
  .filter(
    (child) =>
      child && Number(child[1]) === parent && child[3].endsWith('/' + revision + '/worker/dist/main.js'),
  )
assert.equal(candidates.length, 1)
const primary = Number(candidates[0][2])
const batch = 'quota' + Date.now().toString(36)
const report = {
  batch,
  revision,
  origin,
  primary,
  startedAt: new Date().toISOString(),
  pass: false,
  checks: [],
  screens: [],
  samples: [],
  receipts: [],
  errors: [],
  selections: [],
  conditions:
    '验收副节点仅在真实 RUNNING 回执后延长本批计算等待，故障场景终止该进程。主节点短暂停收，两个进程均使用发布包和正常 Kafka/gRPC。',
}
const browser = await launch()
const save = () => writeFile(results + 'dispatch.json', JSON.stringify(report, null, 2) + '\n')
const check = async (name, evidence) => {
  report.checks.push({ name, evidence, pass: true })
  await save()
  console.log('PASS', name)
}
const deadline = async (label, fn, ms = 23000) => {
  let end = Date.now() + ms
  while (Date.now() < end) {
    const match = await fn()
    if (match) return match
    await sleep(175)
  }
  throw Error('等待超时 ' + label)
}
const btn = (p, name) => p.getByRole('button', { name, exact: true })
let p,
  project,
  path,
  peer,
  replica,
  suspended = false,
  seq = 0
const get = (url, page = p) => api(page, url)
const post = (url, data, page = p) => api(page, url, 'POST', data)
const reject = async (page, url, method, data, status) => {
  const r = await page.request.fetch(origin + '/api/v1' + url, { method, data })
  assert.equal(r.status(), status, method + ' ' + url + ' ' + r.status())
  const body = await r.json()
  assert.notEqual(body.code, 'OK')
  return { status, code: body.code }
}
const snapshot = () => get(path)
const capture = async (label, match, ms) => {
  const state = await deadline(
    label,
    async () => {
      const s = await snapshot()
      return match(s) && s
    },
    ms,
  )
  report.samples.push({ label, ...state })
  return state
}
async function screen(key) {
  await p.getByLabel('工作空间调度').evaluate((el) => el.scrollIntoView({ block: 'center' }))
  const file = 'dispatch-' + key + '.png'
  assert.ok(await p.evaluate(() => document.documentElement.scrollWidth <= innerWidth + 1), '页面横向滚动')
  await p.screenshot({ path: results + file, animations: 'disabled' })
  report.screens.push(file)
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
async function send(t, n, delay = false) {
  const m = await post(t.url, {
    clientMsgId: batch + '-' + ++seq,
    type: 'TEXT',
    interactionMode: 'NORMAL',
    content: {
      text:
        batch +
        (delay ? ' 延时核算' : '') +
        ' 核算退货率 ' +
        seq +
        '\n门店,有效订单,退货单\n南京,60,' +
        n +
        '\n苏州,40,3',
    },
    mentions: [{ targetType: 'MEMBER', memberId: t.agent }],
  })
  return {
    team: t,
    question: m.id,
    seq: m.seq,
    expected: '合计 ' + (n + 3) + ' / 100，退货率 ' + (n + 3) + '.00%',
  }
}
const replies = async (q) =>
  (await get(q.team.url + '?afterSeq=' + q.seq)).items.filter(
    (row) => row.senderType === 'AGENT' && row.activationId && row.contentText?.includes(q.expected),
  )
async function receipt(q, ms) {
  const msg = await deadline('回复 ' + q.expected, async () => (await replies(q))[0], ms)
  const detail = await deadline('终态', async () => {
    const d = await get('/activations/' + msg.activationId)
    return d.activation.status === 'SUCCEEDED' && d
  })
  const a = detail.activation
  assert.equal(a.finalMessageId, msg.id)
  assert.ok(detail.triggers.some((t) => t.triggerRefId === q.question))
  assert.equal((await replies(q)).length, 1)
  const r = {
    team: q.team.id,
    question: q.question,
    expected: q.expected,
    reply: msg.id,
    activation: a.id,
    worker: a.workerId,
    attempt: a.attempt,
    claimed: a.claimedAt,
    ended: a.endedAt,
    ms: a.activeExecMs,
  }
  report.receipts.push(r)
  return r
}
const configure = async (values) => {
  const current = await snapshot()
  const saved = await api(p, path, 'PUT', { ...current.limits, ...values })
  assert.equal(saved.version, current.limits.version + 1)
  return saved
}
const gate = []
const commands = []
async function standby() {
  const hook = new URL('./dispatch-latency.mjs', import.meta.url)
  replica = spawn('bash', [root + 'scripts/production/replica.sh', 'acceptance', 'dispatch'], {
    cwd: root,
    stdio: ['ignore', 'pipe', 'pipe', 'ipc'],
    env: { ...process.env, NODE_OPTIONS: '--import=' + hook.href, CIMI_DELAY_BATCH: batch },
  })
  let ready = false
  replica.on('message', (msg) => {
    if (msg.running) gate.push(msg.running)
    else if (msg.command) commands.push(msg.command)
  })
  replica.stdout.on('data', (b) => {
    if (b.toString().includes('"worker.ready"')) ready = true
  })
  replica.stderr.on('data', (b) => console.error(b.toString().slice(0, 220)))
  await deadline(
    '真实副节点加入 Kafka',
    async () => {
      assert.equal(replica.exitCode, null)
      return ready
    },
    50000,
  )
  report.replica = replica.pid
  assert.notEqual(primary, replica.pid)
  await sleep(700)
}
async function instruction(command) {
  const len = commands.length
  replica.send(command)
  await deadline('控制验收等待', async () => commands.length > len && commands.at(-1) === command)
}
function resume() {
  if (suspended) {
    process.kill(primary, 'SIGCONT')
    suspended = false
  }
}
process.on('exit', resume)
async function viaReplica(action) {
  assert.match(ps('-p', String(primary), '-o', 'command='), /worker\/dist\/main.js/)
  process.kill(primary, 'SIGSTOP')
  suspended = true
  const safety = setTimeout(resume, 13000)
  try {
    return await action()
  } finally {
    clearTimeout(safety)
    resume()
  }
}
const modal = () => p.locator('dialog[open]').last()
async function clickWrite(label, method, url, status = 200) {
  const [response] = await Promise.all([
    p.waitForResponse((r) => r.request().method() === method && r.url() === origin + '/api/v1' + url),
    btn(modal(), label).click(),
  ])
  assert.equal(response.status(), status)
  if (status === 200) await modal().waitFor({ state: 'hidden' })
  return (await response.json()).data
}
async function refresh() {
  await Promise.all([
    p.waitForResponse((r) => r.url() === origin + '/api/v1' + path && r.request().method() === 'GET'),
    btn(p, '刷新队列').click(),
  ])
}
async function assigned(t, label, dueAt) {
  return post('/tasks', {
    teamId: t.id,
    title: batch + ' ' + label,
    completionCriteria: '核对单据并逐项确认',
    businessOwnerMemberId: t.human,
    acceptorMemberId: t.human,
    acceptanceMode: 'MANUAL',
    assigneeMemberId: t.agent,
    autoStart: true,
    dueAt,
  })
}
const attempts = async (t, task) => (await get(t.base + '/activations')).filter((a) => a.taskId === task.id)
async function verifyTask(t, task) {
  const run = await deadline('任务执行回执 ' + task.title, async () =>
    (await attempts(t, task)).find((a) => a.status === 'SUCCEEDED'),
  )
  assert.equal((await attempts(t, task)).length, 1)
  const detail = await get('/activations/' + run.id)
  assert.ok(detail.activation.finalMessageId)
  assert.ok(detail.triggers.some((x) => x.triggerRefId === task.id))
  return {
    task: task.id,
    activation: run.id,
    reply: run.finalMessageId,
    worker: run.workerId,
    claimed: run.claimedAt,
    ended: run.endedAt,
  }
}
async function teamLimit(t, independentPath) {
  await instruction('hold')
  const start = gate.length
  const jobs = []
  const busy = await viaReplica(async () => {
    for (let i = 0; i < 5; i++) jobs.push(await assigned(t, '延时核算 ' + i))
    return deadline(
      '同队四个名额用完',
      async () => {
        const s = await get(independentPath)
        return s.usage.running === 4 && s.queue.some((x) => x.cause === 'TEAM_CONCURRENCY') && s
      },
      11000,
    )
  })
  assert.equal(busy.waiting, 1)
  assert.equal(busy.queue[0].priority, 3)
  await deadline('四个独立任务同时执行', () => gate.length === start + 4)
  await instruction('release')
  const completed = await Promise.all(jobs.map((task) => verifyTask(t, task)))
  assert.equal(new Set(completed.map((row) => row.activation)).size, 5)
  const end = await get(independentPath)
  assert.equal(end.usage.running, 0)
  assert.equal(end.waiting, 0)
  await check('同团队四个实际执行满载，第五项等待后完成', { busy, completed })
  return busy.queue[0].id
}

async function checkTeamGuard(t, id) {
  const events = await get(t.base + '/guard-events?limit=50')
  const matching = events.filter(
    (event) => event.action === 'DEFER' && JSON.parse(event.subjectJson).queueItemId === id,
  )
  assert.equal(matching.length, 1)
  const [event] = matching
  assert.equal(event.rule, 'CONCURRENCY')
  assert.equal(event.teamId, t.id)
  assert.ok(!event.todoId)
  const detail = JSON.parse(event.subjectJson)
  assert.equal(detail.reason, 'TEAM_CONCURRENCY')
  assert.equal(detail.activeConcurrentTurns, 4)
  assert.equal(detail.maxConcurrentTurnsPerTeam, 4)
  const switcher = p.locator('.team-switch')
  await switcher.locator('summary').click()
  await btn(switcher, '独立额度 ' + batch).click()
  await switcher
    .locator('summary')
    .filter({ hasText: '独立额度 ' + batch })
    .waitFor()
  await p.goto(origin + '/#/monitor')
  const teamPicker = p.getByLabel('治理团队')
  await teamPicker.selectOption(t.id)
  await btn(p, '异常与恢复').click()
  const row = p.locator('button.adm-job').filter({ hasText: '并发限制 · 排队等待' })
  await row.click()
  const box = modal()
  for (const expected of [event.id, event.teamSessionId, 'CONCURRENCY', '排队等待，释放名额后自动重试']) {
    await box.getByText(expected, { exact: true }).waitFor()
  }
  const file = 'dispatch-guard.png'
  await p.screenshot({ path: results + file, animations: 'disabled' })
  report.screens.push(file)
  await p.keyboard.press('Escape')
  await box.waitFor({ state: 'hidden' })
  assert.equal(await row.count(), 1)
  await check('团队满载生成一条排队防护记录，打开详情核对会话和事件编号，关闭后仍只有一条', { event, detail })
}
async function taskQueue(a, b, c, d) {
  const settled = (await snapshot()).usage.settled.turns
  await configure({ turns: settled })
  const low = await send(b, 21)
  const urgent = await assigned(a, '先行复核账单')
  const cancelled = await assigned(c, '撤回核对任务')
  const soon = new Date(Date.now() + 8000 + 8 * 3600000).toISOString().slice(0, 19)
  const expired = await assigned(d, '有截止时间的核对', soon)
  const blocked = await capture('任务分级', (s) => s.waiting === 4)
  assert.deepEqual(
    blocked.queue.map((q) => q.priority),
    [3, 3, 3, 5],
  )
  await post('/tasks/' + cancelled.id + ':cancel', {
    expectedVersion: cancelled.version,
    reason: '停止本次对账',
  })
  await capture('取消任务立即停止派发', (s) => s.waiting === 3 && !s.queue.some((q) => q.teamId === c.id))
  const ready = await capture(
    '期限已过不再派发',
    (s) => s.waiting === 2 && !s.queue.some((q) => q.teamId === d.id),
  )
  assert.deepEqual(
    ready.queue.map((q) => q.teamId),
    [a.id, b.id],
  )
  await configure({ turns: settled + 1 })
  const ahead = await verifyTask(a, urgent)
  await capture(
    '先派发任务，低优先级继续等待',
    (s) => s.waiting === 1 && s.usage.settled.turns === settled + 1,
  )
  assert.equal((await replies(low)).length, 0)
  await configure({ turns: null })
  const after = await receipt(low)
  assert.ok(ahead.ended <= after.claimed)
  assert.equal((await attempts(c, cancelled)).length, 0)
  assert.equal((await attempts(d, expired)).length, 0)
  const done = await capture('期限与取消核对完毕', (s) => s.waiting === 0 && s.usage.running === 0)
  assert.equal(done.usage.settled.turns, settled + 2)
  await check('混合优先级、等待期间任务取消与期限到达、额度释放后只派发合法工作', {
    blocked,
    cancelled: cancelled.id,
    expired: expired.id,
    deadline: soon,
    ready,
    ahead,
    after,
    done,
  })
}
async function tests() {
  const manager = await user('a')
  p = manager.page
  const other = await user('b')
  peer = other.page
  await p.getByLabel('工作空间名称').fill('派发验收 ' + batch)
  const [r] = await Promise.all([
    p.waitForResponse((r) => r.request().method() === 'POST' && r.url().endsWith('/api/v1/projects')),
    btn(p, '创建工作空间').click(),
  ])
  project = (await r.json()).data.id
  report.project = project
  path = '/projects/' + project + '/dispatch'
  await p.locator('.team-switch summary').filter({ hasText: batch }).waitFor()
  const bot = await addBot(project)
  const [a, b, c, d, e] = await Promise.all(['A', 'B', 'C', 'D', 'E'].map((i) => team(project, bot, i)))
  const separate = await post('/projects', { name: '独立额度 ' + batch, code: 'B' + batch.toUpperCase() })
  const isolated = await team(separate.id, await addBot(separate.id), 'F')
  const outsider = await reject(peer, path, 'GET', undefined, 403)
  const invitation = await post('/projects/' + project + '/invitations', { userId: other.id, role: 'MEMBER' })
  await post('/project-invitations/' + invitation.id + ':accept', undefined, peer)
  assert.equal((await get(path, peer)).canManage, false)
  const initial = await snapshot()
  assert.equal(initial.usage.running, 0)
  assert.equal(initial.limits.version, 0)
  const denied = await reject(peer, path, 'PUT', { ...initial.limits, concurrency: 8 }, 403)
  const invalid = await reject(p, path, 'PUT', { ...initial.limits, concurrency: 0 }, 400)
  await p.goto(origin + '/#/monitor')
  await p.reload()
  const summary = p.locator('.team-switch summary')
  if (!(await summary.innerText()).includes('派发验收')) {
    await summary.click()
    await btn(p, '派发验收 ' + batch).click()
    await p.goto(origin + '/#/monitor')
    await p.reload()
  }
  await p.getByLabel('治理团队').selectOption(a.id)
  await btn(p, '调整空间配额').click()
  const box = modal()
  const field = (name) => box.getByLabel(name, { exact: true })
  const edit = async (name, v) => {
    await field(name).fill(String(v))
    await field(name).press('Tab')
  }
  await edit('同时执行上限', 0)
  assert.ok(await btn(box, '保存空间配额').isDisabled())
  await edit('同时执行上限', 1)
  await edit('调用次数上限', 1000)
  await edit('活跃时长上限（毫秒）', 600000)
  await edit('Token 上限', 90000)
  const period = field('工作空间结算周期')
  const periodId = await period.getAttribute('data-audit')
  await period.focus()
  await period.press('End')
  const method = await chooseOption(period, 'MONTH', '每月')
  const saved = await clickWrite('保存空间配额', 'PUT', path)
  assert.deepEqual(
    [saved.period, saved.concurrency, saved.turns, saved.activeMs, saved.tokens],
    ['MONTH', 1, 1000, 600000, 90000],
  )
  const confirmed = await snapshot()
  assert.deepEqual(confirmed.limits, saved)
  report.selections.push({ id: periodId, label: '每月', method })
  await btn(p, '调整空间配额').click()
  await edit('同时执行上限', 5)
  const newLimit = await configure({ period: 'DAY' })
  await clickWrite('保存空间配额', 'PUT', path, 409)
  assert.ok(await btn(box, '保存空间配额').isDisabled())
  await btn(box, '取消').click()
  await refresh()
  assert.equal(newLimit.concurrency, 1)
  await btn(p, '配额与队列').click()
  await check('周期与四类配额保存回读、无效值、成员只读、跨空间拒绝、过期表单冲突', {
    saved,
    newLimit,
    outsider,
    denied,
    invalid,
  })
  await standby()
  const first = await viaReplica(async () => {
    const q = await send(a, 5, true)
    await deadline('进入在途', () => gate.length, 10000)
    return q
  })
  const inflight = await capture(
    '副节点占满',
    (s) => s.usage.running === 1 && s.blocked === 'WORKSPACE_CONCURRENCY',
  )
  assert.equal(inflight.usage.reserved, 1)
  const firstDetail = await get('/activations/' + gate[0])
  assert.equal(firstDetail.activation.workerId, 'teams-acceptance-dispatch')
  const next = await send(b, 6)
  const cancelled = await send(c, 8)
  const paused = await send(d, 9)
  const otherSpace = await receipt(await send(isolated, 10))
  const full = await capture(
    '不同团队在同一空间等待',
    (s) => s.waiting === 3 && s.queue.every((x) => x.cause === 'WORKSPACE_CONCURRENCY'),
  )
  assert.equal(full.usage.running, 1)
  assert.deepEqual(
    full.queue.map((q) => q.teamId),
    [b.id, c.id, d.id],
  )
  assert.ok(full.queue.every((q) => q.priority === 5))
  assert.equal((await get(path, peer)).queue.length, 0)
  const row = full.queue[1]
  const remove = path + '/queue/' + row.id + ':cancel'
  await reject(peer, remove, 'POST', { version: row.version }, 403)
  await refresh()
  const target = p
    .locator('section[aria-label="工作空间调度"] div.between')
    .filter({ hasText: row.id.slice(0, 8) })
  await btn(target, '取消排队').waitFor()
  await screen('full')
  await p.setViewportSize({ width: 1024, height: 810 })
  await screen('narrow')
  await btn(target, '取消排队').click()
  await btn(modal(), '取消').click()
  assert.equal((await snapshot()).waiting, 3)
  await btn(target, '取消排队').click()
  await clickWrite('确认取消排队', 'POST', remove)
  await reject(p, remove, 'POST', { version: row.version }, 409)
  await p.setViewportSize({ width: 1440, height: 975 })
  await post(d.base + '/members/' + d.agent + ':pause', { reason: batch })
  await check('真实并发占位、同级先到先排、跨工作空间独立执行、确认与撤销、重复取消和权限校验', {
    full,
    otherSpace,
    cancelled: cancelled.question,
  })
  await instruction('release')
  const firstReceipt = await receipt(first)
  const secondReceipt = await receipt(next)
  assert.ok(firstReceipt.ended <= secondReceipt.claimed)
  assert.equal((await replies(cancelled)).length, 0)
  assert.equal((await replies(paused)).length, 0)
  const suspended = await capture('派发前重查成员资格', (s) =>
    s.queue.some((q) => q.teamId === d.id && q.cause === 'ACCESS_CHANGED'),
  )
  await post(d.base + '/members/' + d.agent + ':resume', { reason: batch })
  const resumed = await receipt(paused)
  await check('真实释放与重新派发、暂停成员不得执行、恢复权限重新核对', {
    firstReceipt,
    secondReceipt,
    suspended,
    resumed,
  })
  const before = await capture('完全释放', (s) => s.usage.running === 0 && s.waiting === 0)
  assert.equal(before.usage.settled.turns, 3)
  assert.ok(before.usage.settled.activeMs > 0)
  await configure({ turns: 3, concurrency: 4 })
  await api(p, b.base + '/token-budget', 'PUT', {
    tokens: 1000000,
    expectedVersion: 0,
    execution: { turns: 10000 },
  })
  const held = await send(b, 11)
  await capture('提高团队预算不能越过空间限额', (s) => s.queue[0]?.cause === 'WORKSPACE_TURNS')
  await configure({ turns: 6, activeMs: before.usage.settled.activeMs })
  await capture('活跃时长仍然超限', (s) => s.queue[0]?.cause === 'WORKSPACE_TIME')
  assert.equal((await replies(held)).length, 0)
  await configure({ activeMs: 500000, turns: 4, concurrency: 1 })
  await receipt(held)
  await check(
    '累计调用和活跃时长逐层生效、独立调整后仅一次回复',
    await capture('结算回读', (s) => s.usage.settled.turns === 4),
  )
  await configure({ turns: 5, concurrency: 3 })
  const race = await Promise.all([send(a, 13), send(b, 14), send(c, 15)])
  const competition = await capture(
    '两个节点竞争最后一次调用',
    (s) => s.usage.settled.turns === 5 && s.waiting === 2,
  )
  assert.equal(competition.usage.running, 0)
  assert.equal(competition.queue.filter((q) => q.cause === 'WORKSPACE_TURNS').length, 2)
  await configure({ turns: 1000, concurrency: 1 })
  const ordered = (await Promise.all(race.map((q) => receipt(q)))).sort((a, b) =>
    a.claimed.localeCompare(b.claimed),
  )
  for (let i = 1; i < ordered.length; i++) assert.ok(ordered[i - 1].ended <= ordered[i].claimed)
  assert.deepEqual(
    ordered.slice(1).map((q) => q.team),
    competition.queue.map((q) => q.teamId),
  )
  await check('多节点争抢最后一个名额，提升后按顺序单路执行且无重叠', { competition, ordered })
  const queued = await teamLimit(isolated, '/projects/' + separate.id + '/dispatch')
  const gateCount = gate.length
  await instruction('hold')
  const last = await viaReplica(async () => {
    const q = await send(e, 16, true)
    await deadline('故障前的真实在途执行', () => gate.length > gateCount, 10000)
    return q
  })
  const lost = gate.at(-1)
  const lostRecord = (await get('/activations/' + lost)).activation
  assert.equal(lostRecord.workerId, 'teams-acceptance-dispatch')
  const successor = await send(a, 17)
  await capture('故障前排队', (s) => s.usage.running === 1 && s.waiting === 1)
  replica.kill('SIGKILL')
  await once(replica, 'exit')
  console.log('Waiting for real lease expiry and recovery')
  const takeover = await receipt(last, 127000)
  const released = await receipt(successor)
  const failure = (await get('/activations/' + lost)).activation
  assert.equal(failure.status, 'FAILED')
  assert.equal(failure.errorCode, 'WORKER_LOST')
  assert.equal(takeover.worker, 'teams-acceptance')
  assert.notEqual(takeover.activation, lost)
  assert.equal(takeover.attempt, 2)
  assert.equal(released.worker, 'teams-acceptance')
  await check('副节点退出、过期租约回收、主节点接管且只有一次回复', {
    interrupted: lost,
    error: failure.errorCode,
    takeover,
    released,
  })
  const end = await capture('全部释放', (s) => s.waiting === 0 && s.usage.running === 0)
  assert.equal(end.usage.reserved, 0)
  assert.equal(end.usage.settled.turns, 9)
  assert.equal((await replies(cancelled)).length, 0)
  for (const q of [first, next, paused, held, ...race, last, successor])
    assert.equal((await replies(q)).length, 1)
  assert.deepEqual(
    new Set(report.receipts.map((x) => x.worker)),
    new Set(['teams-acceptance', 'teams-acceptance-dispatch']),
  )
  await refresh()
  await p.getByText('没有等待派发的工作').waitFor()
  await screen('recovered')
  await btn(p, '收起调度详情').click()
  assert.deepEqual(report.errors, [])
  assert.equal(revision, await read('ready'))
  await taskQueue(a, b, c, d)
  await checkTeamGuard(isolated, queued)
  assert.deepEqual(report.errors, [])
  await check('所有占位归零、等待清空、各原始触发只出现一条正确回复', { end })
  report.pass = true
}
try {
  await tests()
} catch (e) {
  report.errors.push(e.message)
  throw e
} finally {
  resume()
  if (replica && replica.exitCode == null && replica.signalCode == null) {
    if (replica.connected) replica.send('release')
    await sleep(300)
    replica.kill('SIGTERM')
    await Promise.race([once(replica, 'exit'), sleep(1700)])
    if (replica.exitCode == null && replica.signalCode == null) replica.kill('SIGKILL')
  }
  report.finishedAt = new Date().toISOString()
  if (!report.pass && p) await p.screenshot({ path: results + 'dispatch-failed.png' }).catch(() => {})
  await save()
  await browser.close()
}
