import assert from 'node:assert/strict'
import { execFileSync } from 'node:child_process'
import { mkdir, readFile, rename, writeFile } from 'node:fs/promises'
import { setTimeout as sleep } from 'node:timers/promises'
import { fileURLToPath } from 'node:url'
import { launch } from '../browser.mjs'
import { observe } from './observe.mjs'
import { coverage } from './deep-tasks-coverage.mjs'
import { api, origin, results, fixture, serviceFetch } from './session.mjs'

assert.equal(origin, 'https://127.0.0.1:5444')
assert.equal(process.env.CIMI_URL, origin)
assert.equal(process.env.CIMI_TRACE, '1')
const root = new URL('../../../../', import.meta.url)
const runtime = new URL('.trellis/.runtime/teams-acceptance/', root)
const revision = async () => (await readFile(new URL('ready', runtime), 'utf8')).trim()
const failure = (e) =>
  String(e.message)
    .split('Call log:')[0]
    .split(/cookie:|authorization:|__host-/i)[0]
    .trim()
    .slice(0, 480)
const now = () => new Date().toISOString()
const batch = Date.now().toString(36),
  out = results + 'deep-tasks',
  trace = results + 'observations/deep-tasks.jsonl'
const report = {
  batch,
  revision: await revision(),
  origin,
  started: now(),
  pass: false,
  checks: [],
  screenshots: [],
  selections: [],
  errors: [],
  requests: [],
  teams: [],
}
assert.ok(report.revision)
await mkdir(results + 'archive', { recursive: true })
for (const [path, ext] of [
  [out + '.json', '.json'],
  [trace, '.jsonl'],
]) {
  try {
    await rename(path, results + 'archive/deep-tasks-' + batch + ext)
  } catch (e) {
    if (e.code !== 'ENOENT') throw e
  }
}
const persist = () => writeFile(out + '.json', JSON.stringify(report, null, 2) + '\n')
const browser = await launch()
let p, peer, owner, project, source, provider, backup, me, other, agents, agentMembers
const btn = (scope, name) => scope.getByRole('button', { name, exact: true })
const click = (scope, name) => btn(scope, name).click()
const field = (scope, name) =>
  scope.locator('label.field').filter({ hasText: name }).locator('input,textarea,select')
const modal = (page = p) => page.locator('dialog[open], .wk-sheet, .wk-graph .wk-inline').last()
const article = (page, name) => page.getByRole('article', { name, exact: true })
const control = (scope, id) => scope.locator('[data-audit="' + id + '"]')
const text = (scope, label) => scope.getByText(label, { exact: true })
const get = (path, page = p) => api(page, path)
const post = (path, body, page = p) =>
  api(page, path, 'POST', body, { 'Idempotency-Key': crypto.randomUUID() })
const teams = (t) => '/teams/' + t.id
const tasks = (t) => '/tasks/' + t.id
const offers = (t) => teams(t) + '/handoff-services'
const handoffs = (t) => teams(t) + '/handoffs'
const policies = (t) => teams(t) + '/collab-definition/versions'
const resources = (t) => '/tasks?teamId=' + t.id
const panel = () => p.locator('.wk-sidebar')
async function shot(label, page = p) {
  const file = 'deep-tasks-' + batch + '-' + label + '.png'
  await page.screenshot({ path: results + file, animations: 'disabled', timeout: 3000 })
  report.screenshots.push(file)
}
async function eventually(read, expected, timeout = 5500) {
  const end = Date.now() + timeout
  let result
  do {
    result = await read()
    if (expected(result)) return result
    await sleep(90)
  } while (Date.now() < end)
  throw Error('服务回读未达预期 ' + expected + ' ' + JSON.stringify(result)?.slice(0, 260))
}
async function action(method, path, fn, page = p) {
  const [res] = await Promise.all([
    page.waitForResponse(
      (r) => r.request().method() === method && new URL(r.url()).pathname === '/api/v1' + path,
    ),
    fn(),
  ])
  const body = await res.json()
  assert.equal(body.code, 'OK', [method, path, res.status(), body.code, body.message].join(' '))
  return body.data
}
const send = (path, scope, name, method = 'POST', page = p) =>
  action(method, path, () => click(scope, name), page)
async function choose(locator, value, reset = false) {
  await locator.waitFor()
  const option = locator.locator('option[value="' + value + '"]')
  const label = (await option.count()) ? await option.first().textContent() : value
  const previous = await locator.inputValue()
  const id =
    (await locator.getAttribute('data-audit')) ||
    (await locator.locator('xpath=ancestor::*[@data-audit][1]').getAttribute('data-audit'))
  if (value === previous && !reset) return
  await locator.focus()
  const page = locator.page()
  const c = await page.context().newCDPSession(page)
  try {
    const letters = await locator.locator('option').allTextContents()
    let prefix = label[0]
    while (letters.filter((l) => l.startsWith(prefix)).length > 1 && prefix.length < label.length)
      prefix = label.slice(0, prefix.length + 1)
    for (const key of prefix)
      await c.send('Input.dispatchKeyEvent', { type: 'char', key, text: key, unmodifiedText: key })
  } finally {
    await c.detach()
  }
  await locator.press('Tab')
  let method = 'keyboard'
  if (!reset && (await locator.inputValue()) !== value) {
    await locator.selectOption(value)
    method = 'selectOption'
  }
  if (!reset) assert.equal(await locator.inputValue(), value)
  report.selections.push({ id, label, method, changed: previous !== value })
}
async function switchTeam(label, team) {
  const f = field(p, label)
  await f.waitFor()
  if ((await f.inputValue()) !== team.id) await choose(f, team.id)
  assert.equal(await f.inputValue(), team.id)
}
async function navigate(route, page = p) {
  await page.goto('about:blank')
  await page.goto(origin + '/#/' + route)
  await page.locator('.team-switch summary').filter({ hasText: project.name }).waitFor()
}
async function visit(task, t = source, page = p) {
  await navigate('team/' + t.clientKey + '/task-' + task.id, page)
  const pane = page.locator('.wk-sidebar')
  await pane.waitFor()
  await click(pane, '任务图')
}
async function manage() {
  await click(p, '任务管理')
  await btn(panel(), '返回任务图').waitFor()
}
async function full(task) {
  await visit(task)
  await manage()
  await click(panel(), '查看完整运行记录')
  await p.locator('.wk-detail').waitFor()
}
async function readTrace() {
  const data = await readFile(trace, 'utf8').catch((e) => {
    if (e.code !== 'ENOENT') throw e
    return ''
  })
  return data
    .trim()
    .split('\n')
    .filter(Boolean)
    .map((x) => JSON.parse(x))
}
async function check(name, fn) {
  const start = (await readTrace()).length
  const row = { name, started: now(), pass: false }
  report.checks.push(row)
  try {
    assert.equal(await revision(), report.revision)
    row.evidence = await fn()
    row.pass = true
    console.log('PASS', name)
  } catch (e) {
    row.error = failure(e)
    report.errors.push({ name, error: row.error })
    if (p && !p.isClosed() && (await p.locator('.team-switch').count())) {
      await shot('failed-' + report.checks.length).catch(() => {})
      console.error(
        (await p.locator('dialog[open],.wk-sheet,[role=alert],.rs-error').allInnerTexts())
          .join(' ')
          .slice(-500),
      )
    }
    console.error(
      'FAIL',
      name,
      failure(e),
      String(e.stack)
        .split('\n')
        .filter((line) => line.trimStart().startsWith('at '))
        .slice(0, 3),
    )
    throw e
  } finally {
    row.finished = now()
    row.controls = [
      ...new Set(
        (await readTrace())
          .slice(start)
          .map((r) => r.id)
          .filter(Boolean),
      ),
    ]
    await persist()
  }
}
async function user(role, display) {
  const account = 'deeptask' + role + batch
  execFileSync(
    'bash',
    [
      fileURLToPath(new URL('scripts/production/account.sh', root)),
      'acceptance',
      'add',
      account,
      display + ' ' + batch,
    ],
    { stdio: 'ignore' },
  )
  const page = await browser.newPage({
    ignoreHTTPSErrors: true,
    viewport: { width: 1480, height: 980 },
    extraHTTPHeaders: { Origin: origin },
  })
  page.setDefaultTimeout(4800)
  await page.goto(origin + '/')
  await page.getByLabel('账号', { exact: true }).fill(account)
  await page
    .getByLabel('密码', { exact: true })
    .fill((await readFile(new URL('initial/' + account + '.txt', runtime), 'utf8')).trim())
  const current = await action('GET', '/me', () => click(page, '登录'), page)
  assert.equal(current.username, account)
  assert.deepEqual(current.roles, ['USER'])
  assert.deepEqual(await get('/projects', page), [])
  await observe(page, role, results)
  page.on('pageerror', (e) => report.errors.push({ role, error: failure(e) }))
  page.on('response', (r) => {
    const method = r.request().method(),
      path = new URL(r.url()).pathname
    if (path.startsWith('/api/v1/') && (method !== 'GET' || r.status() >= 400))
      report.requests.push({ role, method, path, status: r.status() })
  })
  return { ...current, p: page }
}
async function team(key, name) {
  const team = await post('/teams', { projectId: project.id, clientKey: key + batch, name })
  report.teams.push({ id: team.id, name: team.name })
  return team
}
async function bots() {
  const admin = fixture().users.owner
  const path = '/projects/' + project.id + '/members'
  await post(path, { members: [{ userId: admin, role: 'ADMIN' }] })
  agents = []
  try {
    for (const [i, name] of ['账款计算员', '数据复核员'].entries()) {
      const res = await serviceFetch('/api/v1/agents', 'me', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          projectId: project.id,
          clientKey: 'deepbot' + i + batch,
          name,
          personal: false,
          providerCode: 'OPENCODE_ACP',
          model: 'teams-calculator',
          instructions: '只计算本次订单汇总金额。',
          autoPostOutput: true,
        }),
      })
      const body = await res.json()
      assert.equal(body.code, 'OK', body.message)
      agents.push(body.data)
    }
  } finally {
    await api(p, path + '/' + admin, 'DELETE')
  }
  assert.ok(!(await get(path)).some((m) => m.userId === admin && m.status === 'ACTIVE'))
}
async function setup() {
  owner = await user('lead', '陈主管')
  p = owner.p
  peer = await user('peer', '王复核')
  await p.getByLabel('工作空间名称').fill('对账协同 ' + batch)
  project = await send('/projects', p, '创建工作空间')
  assert.equal(project.ownerUserId, owner.id)
  await p.locator('.team-switch summary').filter({ hasText: batch }).waitFor()
  const invite = await post('/projects/' + project.id + '/invitations', { userId: peer.id, role: 'MEMBER' })
  await post('/project-invitations/' + invite.id + ':accept', undefined, peer.p)
  await bots()
  source = await team('close', '对账处理组')
  provider = await team('review', '质检复核组')
  backup = await team('accounting', '财务内审组')
  const path = teams(source) + '/members'
  await post(path, {
    members: [
      { type: 'HUMAN', userId: peer.id, responsibility: '财务复核' },
      ...agents.map((bot, i) => ({
        type: 'AGENT',
        agentDefinitionId: bot.id,
        displayName: bot.name,
        responsibility: i ? '复核计算' : '核对账单',
      })),
    ],
  })
  const people = await get(path)
  me = people.find((m) => m.userId === owner.id)
  other = people.find((m) => m.userId === peer.id)
  agentMembers = agents.map((a) => people.find((m) => m.agentDefinitionId === a.id))
  assert.ok(me && other && agentMembers.every(Boolean))
  await post(path + '/' + agentMembers[0].id + ':setLeader', {})
  assert.equal((await get(path)).find((m) => m.leader).id, agentMembers[0].id)
  return {
    project: project.id,
    teams: report.teams,
    leader: agentMembers[0].id,
    temporaryAdministratorRemoved: true,
    actors: [owner.id, peer.id],
  }
}
async function task(title, extra = {}) {
  return post('/tasks', {
    teamId: source.id,
    title,
    description: '内部结算清单，不转发原始记录',
    completionCriteria: '核对订单、金额及金额差异',
    businessOwnerMemberId: me.id,
    acceptorMemberId: me.id,
    priority: 'MEDIUM',
    acceptanceMode: 'MANUAL',
    autoStart: true,
    ...extra,
  })
}
async function policy(t = source) {
  await navigate('policies')
  await switchTeam('适用团队', t)
  await p.locator('.rs-policy').first().waitFor()
}
async function publish(number, mode) {
  const path = policies(source)
  const preview = await send(path + '/preview', modal(), '预览与校验')
  await text(modal(), '校验通过').waitFor()
  await click(modal(), '发布 v' + number)
  const result = await send(path + '/draft/publish', modal(), '确认发布')
  assert.equal(result.versionNo, number)
  assert.equal(result.mode, mode)
  assert.equal((await get(path))[0].versionId, result.versionId)
  await modal().waitFor({ state: 'hidden' })
  await btn(p, '已发布').first().click()
  await btn(p, '版本').waitFor()
  return { preview, result }
}
let delivery, stagedTask, caseTask, offer, extraOffer, receipt, delegated
async function workflow() {
  const path = policies(source)
  await policy(provider)
  await switchTeam('适用团队', source)
  await action('GET', path, () => click(p, '刷新团队策略'))
  await click(p, '新建策略')
  const d = modal()
  await field(d, '策略名称').fill('分期结算复核 ' + batch)
  await choose(field(d, '套用分工模板'), '成员自主分工', true)
  assert.equal(await field(d, '组织方式').inputValue(), 'DIRECT')
  await choose(field(d, '组织方式'), 'STAGED')
  await choose(field(d, '默认验收'), 'SELF')
  await field(d, '协作规则与成员职责').fill('对账处理组汇总订单，业务负责人批准后才能执行复核。')
  await field(d, '阶段 1').fill('订单核验')
  await field(d, '阶段 2').fill('归档发票')
  await click(d, '添加阶段')
  await field(d, '阶段 3').fill('作废阶段')
  await click(d, '移除阶段 3')
  assert.equal(await field(d, '阶段 3').count(), 0)
  await click(d, '添加阶段')
  await field(d, '阶段 3').fill('复核结算')
  await d.getByLabel('需要负责人批准').first().check()
  await d.getByLabel('等待全部子任务完成').first().check()
  await field(d, '附加退出条件').first().fill('approved && openChildren == 0')
  await field(d, '默认完成条件').fill('结算金额差异为零')
  await d.locator('summary').filter({ hasText: '参与复核的 Bot' }).click()
  await d.getByLabel(agents[1].name, { exact: true }).last().check()
  const saved = await send(path + '/draft', d, '保存草稿', 'PUT')
  const stored = await get(path + '/draft')
  assert.equal(stored.revision, saved.revision)
  assert.equal(stored.input.mode, 'STAGED')
  assert.equal(stored.input.taskDefaults.acceptanceMode, 'SELF')
  assert.deepEqual(
    stored.input.stages.map((s) => s.name),
    ['订单核验', '归档发票', '复核结算'],
  )
  assert.equal(stored.input.stages[0].approvalRequired, true)
  assert.equal(stored.input.stages[0].allChildrenCompleted, true)
  assert.equal(stored.input.stages[0].exitHook, 'approved && openChildren == 0')
  assert.deepEqual(stored.input.reviewers, [agentMembers[1].id])
  await policy()
  await click(p, '草稿')
  const search = p.getByPlaceholder('搜索策略或规则')
  await search.fill('不存在的结算策略')
  await search.press('Tab')
  await text(p, '没有匹配的协作策略').waitFor()
  await search.fill('分期结算')
  await search.press('Tab')
  const row = p.locator('.rs-policy .rs-title')
  await row.click()
  assert.equal(await field(d, '阶段 3').inputValue(), '复核结算')
  await shot('workflow')
  const { result: v1 } = await publish(1, 'STAGED')
  stagedTask = await task('结算准入及付款核验', { autoStart: false })
  const stage = await get(tasks(stagedTask) + '/stage')
  assert.equal(stage.versionId, v1.versionId)
  return {
    draft: saved.revision,
    version: v1.versionId,
    stages: stored.input.stages,
    reviewers: stored.input.reviewers,
    task: stagedTask.id,
  }
}
async function run() {
  await check('隔离普通账号、三支团队、协作成员、两位本机核算 Bot 和独立工作空间', setup)
  await check('自动化事件派单，任务概览、完整记录和长期目标均可回到同一规则', automaticSource)
  await check('公共讨论建立独立任务，从完整记录返回来源讨论与原始消息', sourceConversation)
  await check('并发旧版编辑拒绝，真实重试仍受版本保护，重新读取后可修改', staleTask)
  await check('任务上下文选择资料并引用到聊天，刷新后保留版本，可移除并回读，团队经验可展开', contextTest)
  await check('私密草稿保存及实际发起，工作空间记住分工、来源与资料，团队机密保护生效', draft)
  await check('任务会话变更建议另建独立任务，核对原始任务不受影响', separate)
  await check('待办按事项转派，接手人处理审批，负责人和另一项审批保持不变', approval)
  await check('完整记录调整目标、补充资料、暂停恢复及跨账号交接负责人，验收人不变', transfer)
  await check('新建工作项及并行依赖，引用工作项到聊天并核实落库及重载', graphTest)
  await check('两轮成果交付、驳回重提、独立快照、审批链接、版本比对与下载', deliver)
  await check('390 像素按团队及成果类型筛选，收藏与取消收藏持久化，来源与复用指向正确任务', records)
  await check('二进制版本原件下载并按字节核对', binary)
  await check('起草三阶段策略，添加与移除阶段，保存审批、依赖和退出条件，搜索后重载发布', workflow)
  await check('负责人审批仍受未完成子任务限制，完成后推进并回退，原审批失效', stageProof)
  await check('新旧协作策略并存，比较历史版本并核对任务绑定版本', secondPolicy)
  await check('发布工作空间模板，另一账号回读后重新绑定岗位，复制团队无历史任务', templateClone)
  await check('发布两项服务，取消预览不落库，重新发布后可见并固定常用团队', publishOffers)
  await check('选接收团队、来源任务及期限，预览后修订并送达，本队独立受理和任务跳转', delegateWork)
  await check('直接问答、常用团队会话咨询及回执，在两个团队核对回答', consultation)
  await check('从任务详情邀请真人协助，确认摘要、接受和回传，结束后回读', assistance)
  await check('单个分支委托、等待和撤销，平行分支可独立运行且未被取消', delegateBranch)
  await check('服务调用历史前后翻页，撤销授权后新问题不可发送', paging)
  await check('真实消息启动双 Bot 圆桌，按运行状态验证人工终止或已完成回执', roundtable)
}
try {
  await run()
  await check('同项目两队与独立项目可同名发布，历史互相隔离，平台保留名称与旧版本仍拒绝', sameNames)
  await check('工作项单独协作模式在重载后保持，改回跟随任务时能够清除', async () => {
    assert.ok(
      report.nodeStrategy.retained && report.nodeStrategy.cleared,
      JSON.stringify(report.nodeStrategy),
    )
    return report.nodeStrategy
  })
  assert.equal(await revision(), report.revision)
  assert.deepEqual(report.errors, [])
  report.pass = true
} catch (e) {
  if (!report.errors.length) report.errors.push({ error: failure(e) })
  process.exitCode = 1
} finally {
  await browser.close()
  report.finished = now()
  report.total = report.checks.length
  report.passed = report.checks.filter((c) => c.pass).length
  const events = await readTrace()
  report.controls = [...new Set(events.map((e) => e.id).filter(Boolean))]
  report.actions = events.filter((e) => e.id).length
  const { remaining, ...measures } = coverage(report)
  report.gaps = remaining ?? null
  report.coverage = measures
  await persist()
  console.log('RESULT', report.revision, report.passed, report.total, report.controls.length, report.pass)
}

async function stageProof() {
  const base = tasks(stagedTask)
  const child = await post(base + '/subtasks', {
    title: '清点差异订单',
    acceptanceMode: 'SELF',
    dependsOn: [],
  })
  const childBase = tasks(child)
  const row = p.locator('.rs-preview').filter({ hasText: stagedTask.title })
  async function expose() {
    await policy()
    await p.locator('summary').filter({ hasText: '任务与会话的锁定版本' }).click()
    await row.waitFor()
  }
  async function move(label, action, pos) {
    await click(row, label)
    const saved = await send(base + '/stage/' + action, modal(), label)
    assert.equal(saved.progress.position, pos)
    const stored = await get(base + '/stage')
    assert.equal(stored.progress.revision, saved.progress.revision)
    return stored.progress
  }
  await expose()
  assert.ok(await btn(row, '推进阶段').isDisabled())
  const approved = await move('批准阶段', 'APPROVE', 0)
  assert.equal(approved.approved, true)
  await expose()
  assert.ok(await btn(row, '推进阶段').isDisabled())
  await row.getByText(/还有 1 项未完成/).waitFor()
  await shot('stage-blocked')
  const started = await post(childBase + ':start', { expectedVersion: child.version })
  assert.equal(started.status, 'IN_PROGRESS')
  const childGates = []
  for (const step of ['APPROVE', 'ADVANCE', 'ADVANCE']) {
    const prior = await get(childBase + '/stage')
    const next = await post(childBase + '/stage/' + step + '?revision=' + prior.progress.revision, {})
    childGates.push([step, next.progress.position])
  }
  const done = await post(childBase + ':submit', {
    expectedVersion: (await get(childBase)).version,
    note: '复核订单数量相符',
  })
  assert.equal(done.task.status, 'COMPLETED')
  await expose()
  const advanced = await move('推进阶段', 'ADVANCE', 1)
  await expose()
  const rolled = await move('退回上一阶段', 'ROLLBACK', 0)
  assert.equal(rolled.approved, false)
  return { child: child.id, childGates, approved, blockedWhileOpen: true, advanced, rolled }
}
async function secondPolicy() {
  const d = modal()
  await policy()
  await click(p, '新建策略')
  await field(d, '策略名称').fill('直接复核结算 ' + batch)
  await choose(field(d, '组织方式'), 'DIRECT')
  await choose(field(d, '默认验收'), 'MANUAL')
  const { result: next } = await publish(2, 'DIRECT')
  await click(p, '版本')
  const versions = await get(policies(source))
  assert.equal(versions.length, 2)
  const lookup = field(d, '对比版本')
  const current = await lookup.inputValue()
  await choose(lookup, current === versions[0].versionId ? versions[1].versionId : versions[0].versionId)
  await choose(lookup, versions[1].versionId)
  await text(d, '对照 v1').waitFor()
  await text(d, '当前 v2').waitFor()
  await shot('compare')
  await control(d, 'WorkflowPolicies-180-11').click()
  await d.waitFor({ state: 'hidden' })
  const newer = await task('按新策略复核核销单', { autoStart: false })
  const old = await get(tasks(stagedTask) + '/stage')
  assert.equal(old.versionId, versions[1].versionId)
  assert.equal((await get(policies(source)))[0].versionId, next.versionId)
  return { oldPinned: old.versionId, current: next.versionId, newer: newer.id }
}
async function templateClone() {
  const d = modal()
  await click(p, '团队模板')
  await click(d, '将当前团队存为模板')
  await click(d, '返回')
  await control(d, 'WorkflowTemplates-127-11').click()
  assert.equal((await get('/projects/' + project.id + '/team-templates')).length, 0)
  await click(p, '团队模板')
  await click(d, '将当前团队存为模板')
  await field(d, '模板名称').fill('日结协作结构 ' + batch)
  await choose(field(d, '可见范围'), 'PROJECT')
  const saved = await send('/team-templates', d, '保存模板')
  assert.equal(saved.visibility, 'PROJECT')
  const path = '/projects/' + project.id + '/team-templates'
  assert.ok((await get(path, peer.p)).some((t) => t.id === saved.id))
  await click(d, '使用模板')
  assert.ok(await btn(d, '创建团队').isDisabled())
  await field(d, '新团队名称').fill('月末复核组')
  await choose(field(d, '财务复核'), peer.id)
  await choose(field(d, '核对账单'), agents[1].id)
  await choose(field(d, '复核计算'), agents[0].id)
  await click(d, '创建团队')
  const clone = await send(path + '/' + saved.id + '/teams', modal(), '确认创建')
  const roster = await get(teams(clone) + '/members')
  assert.equal(roster.find((m) => m.leader).agentDefinitionId, agents[1].id)
  assert.ok(roster.some((m) => m.userId === peer.id))
  assert.equal((await get(resources(clone))).length, 0)
  assert.equal((await get(policies(clone)))[0].mode, 'DIRECT')
  await click(d, '刷新团队列表')
  await switchTeam('适用团队', clone)
  await btn(p, '版本').waitFor()
  return { template: saved.id, clone: clone.id, members: roster.length, mode: 'DIRECT', tasks: 0 }
}
async function roundtable() {
  await policy()
  await click(p, '新建策略')
  const d = modal()
  await choose(field(d, '组织方式'), 'ROUNDTABLE')
  await field(d, '策略名称').fill('双人核算复核 ' + batch)
  for (const agent of agents) await d.getByLabel(agent.name, { exact: true }).first().check()
  await field(d, '讨论轮数').fill('4')
  const { result: record } = await publish(3, 'ROUNDTABLE')
  const item = await task('核查支付差异', { autoStart: false })
  const path = '/conversations/' + item.conversationId
  await policy()
  const msg = await post(path + '/messages', {
    clientMsgId: crypto.randomUUID(),
    type: 'TEXT',
    interactionMode: 'NORMAL',
    content: { text: '订单金额 80 元、退款 8 元，核对实收金额 72 元。' },
    mentions: [],
  })
  const route = await eventually(
    async () => (await get(path + '/route-decisions')).find((r) => r.messageId === msg.id),
    Boolean,
  )
  assert.equal(route.ruleCode, 'ROUNDTABLE_TURN')
  const channel = '/team-sessions/' + route.teamSessionId + '/roundtable'
  await click(p, '刷新团队策略')
  await p.locator('summary').filter({ hasText: '任务与会话的锁定版本' }).click()
  const row = p.locator('.rs-preview').filter({ hasText: item.title })
  const state = await send(channel, row, '查看圆桌', 'GET')
  if (state.status === 'RUNNING') {
    await click(row, '终止圆桌')
    const stopped = await send(channel + '/stop', modal(), '确认终止')
    assert.equal(stopped.status, 'STOPPED')
  }
  const final = await get(channel)
  assert.ok(['STOPPED', 'COMPLETED'].includes(final.status))
  await shot('roundtable')
  return {
    version: record.versionId,
    session: route.teamSessionId,
    initial: state.status,
    final: final.status,
    completed: final.completedTurns,
  }
}
async function services(t, tab) {
  await navigate('services')
  await switchTeam('当前团队', t)
  await btn(p, '新建发布').waitFor()
  if (tab) await click(p, tab)
}
async function publishOffers() {
  caseTask = await task('汇总月末收款凭证')
  const d = modal()
  await services(provider)
  const purpose = '核对门店收款凭证与汇总金额，禁止转发客户原始记录'
  await click(p, '新建发布')
  assert.ok(await btn(d, '确认发布').isDisabled())
  await choose(field(d, '授权团队'), source.id)
  await field(d, '服务用途与交付范围').fill('待删除的服务草案')
  await control(d, 'TeamHandoff-532-11').click()
  assert.equal((await get(offers(provider))).length, 0)
  await click(p, '新建发布')
  await choose(field(d, '授权团队'), source.id)
  await field(d, '服务用途与交付范围').fill(purpose)
  offer = await send(offers(provider), d, '确认发布', 'PUT')
  assert.equal(offer.callerId, source.id)
  assert.equal(offer.status, 'ACTIVE')
  assert.equal(offer.purpose, purpose)
  extraOffer = await api(p, offers(backup), 'PUT', {
    callerId: source.id,
    purpose: '内部账单口径确认',
    status: 'ACTIVE',
    version: 0,
  })
  await services(source)
  await send(offers(source), p, '刷新记录', 'GET')
  const card = article(p, provider.name + '的服务')
  await send(offers(source) + '/' + offer.id + '/pin', card, '固定为常用', 'PUT')
  const list = await get(offers(source))
  assert.ok(list.find((s) => s.id === offer.id).pinned)
  assert.equal(list.length, 2)
  await services(source)
  await btn(article(p, provider.name + '的服务'), '移除常用').waitFor()
  return { provider: provider.id, offer: offer.id, also: extraOffer.id, caller: source.id, pinned: true }
}
async function delegateWork() {
  const d = modal()
  await full(caseTask)
  await control(p, 'workDetail-790-25').click()
  await btn(p, '发起委托').waitFor()
  await services(source, '跨团队委托')
  await click(p, '发起委托')
  const service = field(d, '接收团队')
  const original = await service.inputValue()
  if (original === offer.id) await choose(service, extraOffer.id)
  await choose(service, offer.id)
  const sourceTask = field(d, '来源任务')
  if ((await sourceTask.inputValue()) === caseTask.id) await choose(sourceTask, stagedTask.id)
  await choose(sourceTask, caseTask.id)
  const title = '月末质检专项对账'
  const summary = '收款 43 笔，退款 3 笔，请按笔数核实净额。'
  await field(d, '独立交付目标').fill(title)
  await field(d, '将共享的摘要').fill(summary)
  await field(d, '允许回传与验收条件').fill('说明计算公式和净额')
  await field(d, '分配预算').fill('6.50')
  const when = field(d, '期限')
  await when.fill('2031-01-03T14:20')
  await when.press('ArrowUp')
  await when.press('ArrowDown')
  await when.press('Tab')
  assert.equal(await when.inputValue(), '2031-01-03T14:20')
  await click(d, '预览共享内容')
  await btn(d, '返回修改').waitFor()
  assert.ok(!(await d.innerText()).includes('内部结算清单'))
  await click(d, '返回修改')
  assert.equal(await field(d, '期限').inputValue(), '2031-01-03T14:20')
  const corrected = summary + '仅统计已入账。'
  await field(d, '将共享的摘要').fill(corrected)
  await click(d, '预览共享内容')
  await shot('handoff-preview')
  receipt = await send(handoffs(source), d, '确认委托')
  assert.equal(receipt.status, 'SENT')
  assert.equal(receipt.localTaskId, caseTask.id)
  assert.equal(receipt.offerId, offer.id)
  assert.equal(receipt.budget, 6.5)
  assert.equal(receipt.summary, corrected)
  assert.ok(receipt.dueAt.startsWith('2031-01-03T14:20'))
  const path = handoffs(provider) + '/' + receipt.id
  const sent = await get(path)
  assert.equal(sent.localTaskId, null)
  assert.ok(!JSON.stringify(sent).includes(caseTask.id))
  await services(provider, '调用记录')
  const card = article(p, title)
  await click(card, '受理委托')
  await field(d, '与对方共享的说明').fill('仅按汇总数量核算。')
  const accepted = await send(path + '/actions', d, '确认受理委托')
  assert.equal(accepted.status, 'ACCEPTED')
  delegated = await get('/tasks/' + accepted.localTaskId)
  assert.equal(delegated.teamId, provider.id)
  assert.notEqual(delegated.conversationId, caseTask.conversationId)
  await card.getByText('已受理', { exact: true }).waitFor()
  const reload = btn(card, '重新载入本队任务')
  const needsReload = await reload.isVisible()
  if (needsReload) {
    await Promise.all([p.waitForEvent('load'), reload.click()])
    await switchTeam('当前团队', provider)
    await click(p, '调用记录')
  }
  await click(card, '查看本队任务')
  await panel().waitFor()
  assert.ok(p.url().includes(delegated.id))
  await shot('handoff-local')
  const sourceView = await get(handoffs(source) + '/' + receipt.id)
  assert.equal(sourceView.localTaskId, caseTask.id)
  assert.deepEqual(sourceView.history, (await get(path)).history)
  return {
    source: caseTask.id,
    delegation: receipt.id,
    accepted: delegated.id,
    needsReload,
    due: receipt.dueAt,
    version: sourceView.version,
    shared: corrected,
  }
}
async function consultation() {
  const d = modal()
  await services(source)
  const count = (await get(resources(provider))).length
  await click(article(p, provider.name + '的服务'), '直接问答')
  await field(d, '咨询主题').fill('收款统计口径')
  await field(d, '将共享的问题').fill('撤单计入已入账笔数吗？')
  await field(d, '允许回传与验收条件').fill('仅回答统计口径')
  await click(d, '预览共享内容')
  const question = await send(handoffs(source), d, '确认提问')
  assert.equal(question.question, true)
  assert.equal(question.localTaskId, null)
  const answer = async (q, note) => {
    const res = await post(handoffs(provider) + '/' + q.id + '/actions', {
      version: q.version,
      action: 'RETURN',
      note,
    })
    assert.equal(res.status, 'RETURNED')
    assert.equal(res.localTaskId, null)
    return res
  }
  const answered = await answer(question, '不计入撤单。')
  await post(handoffs(source) + '/' + question.id + '/actions', {
    action: 'CONFIRM',
    note: '已核实',
    version: answered.version,
  })
  const openRoster = async () => {
    await navigate('team/' + source.clientKey)
    await click(p, '查看成员')
  }
  await openRoster()
  await click(p, '管理协作团队')
  await btn(article(p, provider.name + '的服务'), '直接问答').waitFor()
  await openRoster()
  await control(p, 'TeamHandoffConsult-52-9').filter({ hasText: provider.name }).click()
  const input = p.getByLabel('输入消息', { exact: true })
  assert.ok((await input.inputValue()).includes('@' + provider.name))
  await input.fill('@' + provider.name + ' 已入账是否含退款？')
  await click(p, '发送消息')
  await field(d, '将共享的问题').fill('放弃本条编辑')
  await control(d, 'TeamHandoffConsult-217-11').click()
  assert.equal((await get(handoffs(source))).filter((s) => s.question).length, 1)
  await click(p, '发送消息')
  const prompt = '净收款笔数是否需扣除已入账的 3 笔退款？'
  await field(d, '将共享的问题').fill(prompt)
  const asked = await send(handoffs(source), d, '发送咨询')
  assert.equal(asked.summary, prompt)
  const reply = '需要扣除，净额为 40 笔。'
  const result = await answer(asked, reply)
  await click(p, '查询答复')
  await text(p, reply).first().waitFor()
  await p.reload()
  await text(p, reply).first().waitFor()
  await shot('thread-answer')
  await control(p, 'TeamHandoffConsult-106-11').click()
  await article(p, asked.title).waitFor()
  await navigate('team/' + source.clientKey)
  await control(p, 'TeamHandoffConsult-109-11').click()
  await p.reload()
  await input.waitFor()
  assert.equal(await p.locator('[aria-label="团队咨询回执"]').count(), 0)
  assert.equal((await get(handoffs(source) + '/' + asked.id)).history.at(-1).note, reply)
  assert.equal((await get(resources(provider))).length, count)
  return {
    direct: question.id,
    chat: asked.id,
    reply: result.status,
    retainedAfterCollapse: true,
    tasksBeforeAndAfter: count,
  }
}
async function assistance() {
  await full(caseTask)
  const d = modal(),
    otherPage = peer.p
  const path = teams(source) + tasks(caseTask) + '/assistance'
  const inbox = '/projects/' + project.id + '/task-assistance'
  const duty = '复核净收款笔数'
  const excerpt = '收款43笔，已入账退款3笔。'
  await btn(p, '邀请协助').first().click()
  await choose(field(d, '协助人'), peer.id)
  await field(d, '参与职责').fill('取消的草案')
  await control(d, 'TeamHandoffHelpers-198-11').click()
  assert.equal((await get(path)).length, 0)
  await btn(p, '邀请协助').first().click()
  await choose(field(d, '协助人'), peer.id)
  await field(d, '参与职责').fill(duty)
  await field(d, '将共享的摘要').fill(excerpt)
  const invite = await send(path, d, '确认邀请')
  assert.equal(invite.status, 'PENDING')
  const invitation = (await get(inbox, otherPage)).find((r) => r.id === invite.id)
  assert.equal(invitation.excerpt, excerpt)
  await navigate('services', otherPage)
  const card = article(otherPage, duty)
  await card.locator('summary').click()
  await text(card, excerpt).waitFor()
  await click(card, '接受邀请')
  const update = inbox + '/' + invite.id
  const accept = await send(update, modal(otherPage), '确认接受邀请', 'POST', otherPage)
  assert.equal(accept.status, 'ACCEPTED')
  await click(card, '提交说明')
  await field(modal(otherPage), '协助说明').fill('净收款 40 笔。')
  const reply = await send(update, modal(otherPage), '确认提交说明', 'POST', otherPage)
  assert.equal(reply.status, 'RETURNED')
  await full(caseTask)
  const own = article(p, duty).first()
  await text(own, reply.reply).waitFor()
  await shot('help-return')
  await click(own, '结束协助')
  await send(path + '/' + invite.id, d, '确认结束协助')
  const saved = (await get(path)).find((r) => r.id === invite.id)
  assert.equal(saved.status, 'ENDED')
  assert.equal(saved.reply, '净收款 40 笔。')
  assert.ok(!(await get(inbox, otherPage)).some((r) => r.id === invite.id))
  await otherPage.goto('about:blank')
  return { invitation: invite.id, reply: saved.reply, state: saved.status }
}
async function optionValue(select, content) {
  const opt = select.locator('option').filter({ hasText: content }).first()
  await opt.waitFor({ state: 'attached' })
  return (await opt.getAttribute('value')) ?? (await opt.textContent())
}
async function selectLabel(scope, fieldName, label) {
  const select = field(scope, fieldName)
  return choose(select, await optionValue(select, label))
}
async function approval() {
  const item = await task('付款与退款授权分审', { autoStart: false })
  const base = tasks(item)
  const ask = (title) =>
    post(
      base + '/approvals',
      {
        teamId: source.id,
        assigneeUserId: owner.id,
        title,
        action: 'A3',
        scope: '只核对收据',
        reason: title,
      },
      peer.p,
    )
  const first = await ask('付款收据检查')
  const second = await ask('退款凭证审批')
  const row = (who, t) => who.locator('.wk-item').filter({ hasText: t.title })
  await navigate('attention')
  await control(row(p, first), 'work-769-17').click()
  await panel().waitFor()
  assert.ok(p.url().includes(item.id))
  await navigate('attention')
  await click(row(p, second), '转派事项')
  const dialog = p.getByRole('dialog', { name: '转派事项' })
  await selectLabel(dialog, '本次事项处理人', peer.displayName)
  await send('/todos/' + second.id + ':transfer', dialog, '确认转派')
  const before = await get('/todos/' + second.id, peer.p)
  assert.equal(before.assigneeUserId, peer.id)
  assert.equal((await get('/todos/' + first.id)).assigneeUserId, owner.id)
  await navigate('attention', peer.p)
  await control(row(peer.p, second), 'work-806-15').click()
  const side = peer.p.locator('.wk-sidebar')
  await click(side, '处理审批')
  const review = peer.p.locator('.wk-sheet')
  await text(review, second.title).waitFor()
  assert.ok(await btn(review, '拒绝').isDisabled())
  await field(review, '处理意见').fill('缺少退款流水号。')
  await send('/todos/' + second.id + ':decide', review, '拒绝', 'POST', peer.p)
  const rejected = await get('/todos/' + second.id, peer.p)
  assert.equal(rejected.decision, 'REJECT')
  assert.equal(rejected.decisionComment, '缺少退款流水号。')
  assert.equal((await get('/todos/' + first.id)).status, 'OPEN')
  await navigate('attention')
  await click(row(p, first), '去审批')
  await click(panel(), '处理审批')
  await text(modal(), first.title).waitFor()
  await field(modal(), '处理意见').fill('收据编号按汇总金额核对。')
  await click(modal(), '批准本次操作')
  await shot('approval')
  await send('/todos/' + first.id + ':decide', p, '确认批准')
  const original = await get('/todos/' + first.id)
  assert.equal(original.decision, 'APPROVE')
  assert.equal((await get(base)).businessOwnerMemberId, me.id)
  await navigate('attention')
  assert.equal(await row(p, first).count(), 0)
  await peer.p.goto('about:blank')
  return {
    task: item.id,
    rejected: second.id,
    approved: first.id,
    owner: me.id,
    recipient: peer.id,
    rejection: rejected.decisionComment,
  }
}
async function transfer() {
  const t = await task('盘点凭证交付')
  const base = tasks(t),
    d = modal()
  await full(t)
  await control(p, 'workDetail-654-17').click()
  const title = '盘点已付款凭证'
  await field(d, '任务目标').fill(title)
  await send(base, d, '保存变更', 'PATCH')
  await visit(t)
  await click(panel(), '上下文')
  await click(panel(), '补充资料')
  await field(d, '补充内容').fill('汇总表日期为月末最后一日。')
  await send(base, d, '确认', 'PATCH')
  await visit(t)
  await manage()
  await send(base + ':pause', panel(), '暂停')
  assert.equal((await get(base)).status, 'PAUSED')
  await visit(t)
  await send(base + ':resume', panel(), '继续执行')
  assert.equal((await get(base)).status, 'IN_PROGRESS')
  await full(t)
  await control(p, 'workDetail-785-23').click()
  await selectLabel(d, '接手人', peer.displayName)
  await field(d, '未决问题与处理建议').fill('完成凭证签字复核。')
  await send(base, d, '确认', 'PATCH')
  const saved = await get(base, peer.p)
  assert.equal(saved.businessOwnerMemberId, other.id)
  assert.equal(saved.acceptorMemberId, me.id)
  assert.equal(saved.conversationId, t.conversationId)
  assert.equal(saved.title, title)
  assert.match(saved.description, /最后一日/)
  assert.match(saved.description, /完成凭证签字复核/)
  await visit(t, source, peer.p)
  await click(peer.p.locator('.wk-sidebar'), '上下文')
  await peer.p
    .locator('.wk-sidebar')
    .getByText(/完成凭证签字复核/)
    .waitFor()
  await shot('handover', peer.p)
  await peer.p.goto('about:blank')
  return { task: t.id, owner: other.id, acceptor: me.id, version: saved.version }
}
async function workspaceState() {
  return (await get('/me/workbench/views?projectId=' + project.id)).TASKS.content
}
async function quoteToChat(t, token, dialog = false) {
  const input = p.getByLabel('输入消息', { exact: true })
  if (dialog) await btn(panel().locator('.wk-graph .wk-inline').last(), '关闭').first().click()
  assert.ok((await input.inputValue()).includes(token))
  const note = (await input.inputValue()) + ' 请复核这份依据。'
  await input.fill(note)
  const path = '/conversations/' + t.conversationId + '/messages'
  const message = await send(path, p, '发送消息')
  const saved = (await get(path, peer.p)).items.find((m) => m.id === message.id)
  assert.ok(JSON.stringify(saved).includes(token))
  await visit(t)
  await p.locator('[data-message="' + message.id + '"]').waitFor()
  return message.id
}
async function graphTest() {
  const t = await task('按收款和退款拆分复核')
  const base = tasks(t),
    d = modal()
  const node = (title) => panel().locator('.wk-graph button').filter({ hasText: title }).first()
  const add = async (title, deps = []) => {
    await visit(t)
    await click(panel(), '添加工作项')
    await field(d, '工作内容').fill(title)
    await field(d, '验收条件').fill('核对所有凭证和金额')
    await selectLabel(d, '执行者', owner.displayName)
    if (!deps.length) await choose(field(d, '本阶段协作模式'), '成员自主分工')
    for (const dep of deps)
      await d.locator('.wk-checks label').filter({ hasText: dep.title }).locator('input').check()
    return await send(base + '/subtasks', d, '保存工作项')
  }
  const a = await add('核算收款凭证')
  const b = await add('核算退款凭证')
  const c = await add('合并结算数据', [a, b])
  assert.equal(c.status, 'BLOCKED')
  await visit(t)
  await node(a.title).click()
  const strategy = await field(d, '本阶段协作模式').inputValue()
  report.nodeStrategy = {
    id: 'workGraph-960-15',
    chosen: '成员自主分工',
    afterReload: strategy,
    retained: strategy === '成员自主分工',
  }
  if (report.nodeStrategy.retained) {
    assert.equal((await get(tasks(a), peer.p)).coordination, 'SELF_ORGANIZED')
    await choose(field(d, '本阶段协作模式'), '')
    const cleared = await send(tasks(a), d, '保存工作项', 'PATCH')
    assert.equal(cleared.coordination, 'INHERIT')
    assert.equal((await get(tasks(a), peer.p)).coordination, 'INHERIT')
    assert.equal((await get(tasks(b), peer.p)).coordination, 'SELF_ORGANIZED')
    await btn(panel(), '刷新进展').waitFor()
    await eventually(
      async () =>
        (await workspaceState()).tasks
          .find((item) => item.remoteId === t.id)
          ?.nodes.find((item) => item.remoteId === a.id),
      (n) => n && !n.strategy,
    )
    await visit(t)
    await node(a.title).click()
    const reset = await field(d, '本阶段协作模式').inputValue()
    assert.equal(reset, '')
    report.nodeStrategy.cleared = true
  } else console.error('OBSERVED strategy', JSON.stringify(report.nodeStrategy))
  await click(d, '引用到聊天')
  const message = await quoteToChat(t, a.title, true)
  const finish = async (item, note) => {
    await node(item.title).click()
    await field(d, '成果记录').fill(note)
    await send(tasks(item) + ':submit', d, '完成工作项')
    assert.equal((await get(tasks(item))).status, 'COMPLETED')
    await visit(t)
  }
  await finish(a, '收款43笔')
  assert.equal((await get(tasks(c))).status, 'BLOCKED')
  await node(a.title).click()
  assert.equal(await field(d, '成果记录').inputValue(), '收款43笔')
  await control(d, 'workGraph-905-17').click()
  await finish(b, '退款3笔')
  assert.equal((await get(tasks(c))).status, 'READY')
  const graph = await get(base + '/graph')
  assert.equal(graph.dependencies.length, 2)
  await shot('parallel')
  return { task: t.id, branches: [a.id, b.id], merge: c.id, dependencies: graph.dependencies.length, message }
}
async function contextTest() {
  const t = await task('对账口径和凭证说明')
  const lib = '/projects/' + project.id + '/library',
    key = 'settlement' + batch
  const title = '凭证确认规则'
  const rules = '月末净额须扣除退款'
  await api(p, lib + '/RESOURCE/' + key, 'PUT', {
    revision: 0,
    content: {
      title,
      type: '经验',
      category: '经验',
      scope: '工作空间',
      bindings: [],
      source: '核账清单',
      content: rules,
      expiry: '',
      version: '1.0',
      status: '已发布',
    },
  })
  await api(p, lib + '/MEMORY/' + key + 'note', 'PUT', {
    revision: 0,
    teamId: source.id,
    content: { title: '凭证核算', text: '凭证号码以到账日期为准', state: '已确认' },
  })
  const side = panel()
  await visit(t)
  await click(side, '上下文')
  await side.locator('summary').filter({ hasText: '本团队可用经验' }).click()
  await side.getByText(/凭证号码以到账日期/).waitFor()
  await choose(field(side, '从资源中选择'), key)
  await click(side, '加入上下文')
  const sources = async () => (await workspaceState()).tasks.find((q) => q.remoteId === t.id)?.sources
  const refs = await eventually(sources, (v) => v?.some((r) => r.id === key))
  assert.equal(refs[0].version, '1.0')
  await visit(t)
  await click(side, '上下文')
  await text(side, rules).waitFor()
  await shot('task-reference')
  await click(side, '引用到聊天')
  const message = await quoteToChat(t, title)
  await click(side, '上下文')
  await click(side, '移除本次引用')
  await eventually(sources, (v) => v?.length === 0)
  await visit(t)
  await click(side, '上下文')
  assert.equal(await text(side, rules).count(), 0)
  return { task: t.id, reference: key, version: refs[0].version, message, removed: true }
}
async function deliver() {
  const t = await task('日结核实与金额对账')
  const base = tasks(t),
    d = modal(),
    side = panel()
  const name = '日结签收凭证'
  const v1 = '已复核收款共计 43 笔。'
  const v2 = '收款 43 笔，退款 3 笔，实收笔数为 40。'
  const review = base + '/acceptance-records'
  async function submit(body, round) {
    await visit(t)
    await click(side, '提交成果')
    await field(d, '成果名称').fill(name)
    await field(d, '成果内容').fill(body)
    await field(d, '检查记录与依据').fill('以门店结算表为核对依据。')
    await send(base + ':submit', d, '提交验收')
    const saved = (await get(review, peer.p)).find((item) => item.round === round)
    assert.equal(saved.status, 'PENDING')
    assert.equal(
      (await get('/artifact-versions/' + saved.artifactVersionIds[0] + ':content', peer.p)).content,
      body,
    )
    return saved
  }
  const one = await submit(v1, 1)
  await visit(t)
  await click(side, '查看并验收')
  await control(side, 'workDetail-1124-17').click()
  await control(p, 'workDetail-1488-13').click()
  await btn(side, '驳回返工').waitFor()
  await click(side, '驳回返工')
  await control(side, 'taskV5UI-78-9').click()
  assert.equal((await get(review))[0].status, 'PENDING')
  await click(side, '驳回返工')
  await field(side, '问题与返工要求').fill('请补充退款及实收笔数。')
  await send('/todos/' + one.todoId + ':decide', side, '确认驳回')
  assert.equal((await get(review))[0].status, 'REJECTED')
  const two = await submit(v2, 2)
  assert.notEqual(one.artifactVersionIds[0], two.artifactVersionIds[0])
  await visit(t)
  await click(side, '查看并验收')
  await side.locator('.wk-items button').filter({ hasText: '已驳回' }).click()
  await text(side, v1).waitFor()
  await click(side, '回到最新提交')
  await text(side, v2).waitFor()
  await click(side, '引用到聊天')
  const message = await quoteToChat(t, name)
  await click(side, '查看并验收')
  await click(side, '验收通过')
  await field(side, '意见（选填）').fill('退款及实收笔数与汇总表相符。')
  await send('/todos/' + two.todoId + ':decide', side, '确认验收')
  const final = await get(base, peer.p)
  assert.equal(final.status, 'COMPLETED')
  const history = await get(review)
  assert.deepEqual(history.map((r) => r.status).sort(), ['PASSED', 'REJECTED'])
  await full(t)
  await click(p.locator('.wk-detail'), '验证与验收')
  await text(p, v2).first().waitFor()
  await control(p, 'workDetail-1095-13').click()
  await p.locator('summary').filter({ hasText: '比较版本' }).click()
  await text(p, v1).first().waitFor()
  await shot('compare-versions')
  const [download] = await Promise.all([p.waitForEvent('download'), click(p.locator('.page-body'), '下载')])
  assert.equal(await readFile(await download.path(), 'utf8'), v2)
  await download.delete()
  delivery = { t, name, v2, id: two.artifactVersionIds[0] }
  return {
    task: t.id,
    review: history.map((r) => [r.id, r.round, r.status]),
    original: one.artifactVersionIds[0],
    version: two.artifactVersionIds[0],
    message,
    downloadBytes: Buffer.byteLength(v2),
  }
}
async function records() {
  const { t, id, name, v2 } = delivery
  const d = modal()
  const favorite = async () =>
    (await workspaceState()).artifacts.find((a) => a.remoteId === id)?.starred?.length || 0
  await click(p, '收藏')
  await eventually(favorite, (n) => n === 1)
  await p.reload()
  await btn(p, '取消收藏').waitFor()
  await click(p, '返回成果中心')
  await p.setViewportSize({ width: 390, height: 844 })
  try {
    const filter = p.getByLabel('按团队筛选成果')
    await choose(filter, source.clientKey)
    await choose(p.getByLabel('成果分组'), '按任务')
    const type = p.getByLabel('成果类型')
    const kind = (await type.locator('option').nth(1).textContent()).trim()
    await choose(type, kind)
    await click(p, '已收藏')
    await p.locator('.wk-result-group h3').filter({ hasText: t.title }).waitFor()
    const row = p.locator('.wk-result-group .wk-document')
    assert.equal(await row.count(), 1)
    assert.ok((await row.innerText()).includes(name))
    const bounds = await p.locator('.wk-selects').boundingBox()
    assert.ok(bounds.x >= -1 && bounds.x + bounds.width <= 391)
    await shot('filters-390')
    await row.click()
  } finally {
    await p.setViewportSize({ width: 1480, height: 980 })
  }
  await text(p, v2).first().waitFor()
  assert.ok(p.url().includes(id))
  await click(p, '取消收藏')
  await eventually(favorite, (n) => n === 0)
  await control(p, 'workDetail-1509-11').click()
  await text(panel(), v2).waitFor()
  await visit(t)
  await click(panel(), '刷新进展')
  await btn(panel(), '查看成果').waitFor()
  await click(panel(), '查看成果')
  await control(panel(), 'workDetail-1184-11').click()
  await p.waitForURL((url) => url.hash.includes('evolution'))
  await full(t)
  await click(p, '查看改进提案')
  await p.waitForURL((url) => url.hash.includes('evolution'))
  await navigate('artifacts')
  await click(p, '待处理事项')
  await p.waitForURL((url) => url.hash.includes('attention'))
  await navigate('artifact/' + id)
  await text(p, v2).first().waitFor()
  await click(p, '复用至新任务')
  const context = control(d, 'work-453-15')
  assert.equal(await context.inputValue(), v2)
  await context.fill(v2 + ' 本轮补充核对收款渠道。')
  const title = '复查门店收款渠道'
  await field(d, '任务目标').fill(title)
  await click(d, '先讨论')
  await click(d, '创建任务')
  const create = await eventually(
    () => get(resources(source)),
    (list) => list.some((item) => item.title === title),
  )
  const copy = create.find((task) => task.title === title)
  assert.equal(copy.status, 'READY')
  assert.ok(copy.description.includes('本轮补充核对收款渠道'))
  assert.notEqual(copy.id, t.id)
  assert.equal((await get(tasks(t))).status, 'COMPLETED')
  await visit(t)
  await click(panel(), '重新发起')
  const secondTitle = '重新核算上月渠道'
  assert.equal(await field(d, '任务目标').inputValue(), t.title)
  await field(d, '任务目标').fill(secondTitle)
  await click(d, '先讨论')
  await click(d, '创建任务')
  const again = (
    await eventually(
      () => get(resources(source)),
      (list) => list.some((v) => v.title === secondTitle),
    )
  ).find((v) => v.title === secondTitle)
  assert.notEqual(again.id, t.id)
  return {
    favoriteRoundTrip: true,
    filterWidth: 390,
    artifacts: 1,
    source: t.id,
    reused: copy.id,
    reissued: again.id,
  }
}
async function binary() {
  const t = await task('核查收银终端二进制导出')
  const payload = Buffer.from([0, 25, 255, 12, 0, 3, 241, 128, 63, 0, 0, 16])
  const file = 'settlement.bin'
  const base = tasks(t)
  const upload = await p.request.post(
    origin + '/api/v1/workspaces/' + t.workspaceId + '/files:upload?path=' + file,
    { multipart: { file: { name: file, mimeType: 'application/octet-stream', buffer: payload } } },
  )
  assert.equal((await upload.json()).code, 'OK')
  const saved = await post(base + '/artifacts:publish', {
    teamId: source.id,
    rootTaskId: t.id,
    workspaceId: t.workspaceId,
    sourcePath: file,
    artifactName: '终端汇总导出.bin',
    note: '核查原始二进制版本',
    visibility: 'TEAM',
  })
  await post(base + ':submit', {
    expectedVersion: t.version,
    artifactVersionIds: [saved.version.id],
    note: '核对原件',
  })
  await visit(t)
  await click(panel(), '查看并验收')
  const [download] = await Promise.all([p.waitForEvent('download'), click(panel(), '下载本版文件')])
  assert.deepEqual(await readFile(await download.path()), payload)
  await download.delete()
  const snapshot = await get('/artifact-versions/' + saved.version.id + ':content', peer.p)
  assert.deepEqual(Buffer.from(snapshot.binary.split(',')[1], 'base64'), payload)
  return { task: t.id, file, bytes: payload.length, snapshot: saved.version.id }
}
async function staleTask() {
  const t = await task('盘点月末发票')
  const base = tasks(t)
  await full(t)
  await click(p, '调整任务')
  await field(modal(), '任务目标').fill('滞后的本地修改')
  const current = await api(p, base, 'PATCH', { expectedVersion: t.version, title: '先保存的新版本' })
  const reject = async (clickAction) => {
    const [r] = await Promise.all([
      p.waitForResponse((r) => r.url() === origin + '/api/v1' + base && r.request().method() === 'PATCH'),
      clickAction(),
    ])
    assert.equal(r.status(), 409)
    const b = await r.json()
    assert.equal(b.code, 'COMMON_4090')
    assert.equal((await get(base)).title, current.title)
    return b.code
  }
  const first = await reject(() => click(modal(), '保存变更'))
  await text(p, '任务操作未确认').waitFor()
  const retried = await reject(() => control(p, 'workLive-39-26').click())
  await shot('stale-edit')
  await control(p, 'workLive-40-24').click()
  await p.getByRole('heading', { name: current.title, exact: true }).first().waitFor()
  await manage()
  await click(panel(), '调整任务')
  await field(modal(), '任务目标').fill('发票月末核对定稿')
  const latest = await send(base, modal(), '保存变更', 'PATCH')
  await visit(t)
  assert.equal((await get(base, peer.p)).title, '发票月末核对定稿')
  await manage()
  await click(panel(), '委托专项检查')
  await p.waitForURL((url) => url.hash.includes('services'))
  await visit(t)
  await manage()
  await click(panel(), '查看持续改进')
  await p.waitForURL((url) => url.hash.includes('evolution'))
  await navigate('task/no-such-task-' + batch)
  await click(p, '返回协作任务')
  await p.waitForURL((url) => url.hash.includes('tasks'))
  return { task: t.id, first, retried, before: t.version, after: latest.version }
}
async function draft() {
  const title = '补齐门店日结草稿'
  const d = modal()
  await navigate('tasks')
  await click(p, '创建任务')
  await field(d, '任务目标').fill(title)
  await selectLabel(d, '承接团队或 Bot', source.name)
  await field(d, '成功条件').fill('核对收款差额并确认付款凭证。')
  await d.locator('summary').filter({ hasText: '分工与流程' }).click()
  await choose(field(d, '协作模式'), 'Leader 协调')
  await choose(
    field(d, 'Leader Bot').first(),
    await optionValue(field(d, 'Leader Bot').first(), agents[1].name),
  )
  const templates = field(d, '流程模板')
  const templateOptions = await templates.locator('option').allTextContents()
  if (templateOptions.length > 1) await choose(templates, templateOptions[1])
  await choose(field(d, '规划方式'), '先规划，确认后执行')
  await d.locator('summary').filter({ hasText: '任务资源' }).click()
  await choose(field(d, '选择范围'), '优先使用我指定的资料')
  await d.getByRole('checkbox', { name: /凭证确认规则/ }).check()
  if (!(await field(d, '授权范围').isVisible()))
    await d.locator('summary').filter({ hasText: '执行设置' }).click()
  await choose(field(d, '授权范围'), 'A0')
  assert.ok((await field(d, '执行环境').getAttribute('readonly')) !== null)
  const secret = d.getByRole('checkbox', { name: /机密任务/ })
  if (!(await secret.isVisible())) await d.locator('summary').filter({ hasText: '执行设置' }).click()
  await field(d, '执行环境').click()
  assert.equal(await field(d, '执行环境').inputValue(), '本机 Teams 服务')
  report.readOnly = [{ id: 'work-480-49', action: 'click', readOnly: true, text: '本机 Teams 服务' }]
  await secret.check()
  await d.getByRole('checkbox', { name: new RegExp(peer.displayName) }).check()
  await click(d, '创建任务')
  await d.getByText(/机密任务请使用独立 Bot/).waitFor()
  await click(d, '保存草稿')
  const stored = await eventually(
    async () => (await workspaceState()).tasks.find((q) => q.title === title),
    Boolean,
  )
  assert.equal(stored.status, '草稿')
  assert.equal(stored.auth, 'A0')
  assert.equal(stored.secret, true)
  assert.equal(stored.strategy, 'Leader 协调')
  assert.equal(stored.sources[0].title, '凭证确认规则')
  assert.equal(stored.sources[0].version, '1.0')
  assert.ok(!(await get(resources(source))).some((t) => t.title === title))
  await p.reload()
  await click(p, '编辑并发起')
  assert.equal(await field(d, '任务目标').inputValue(), title)
  await secret.uncheck()
  await click(d, '先讨论')
  await click(d, '创建任务')
  const created = await eventually(
    async () => (await get(resources(source))).find((q) => q.title === title),
    Boolean,
  )
  assert.equal(created.status, 'READY')
  await eventually(
    async () => (await workspaceState()).tasks.find((q) => q.title === title),
    (s) => s?.remoteId === created.id,
  )
  await navigate('tasks')
  await p.locator('.wk-trow').filter({ hasText: title }).click()
  await click(panel(), '上下文')
  await text(panel(), '月末净额须扣除退款').waitFor()
  await shot('from-draft')
  return {
    draft: stored.id,
    task: created.id,
    selected: stored.sources[0],
    leader: stored.leader,
    templateOptions,
    blockedSecret: true,
  }
}
async function separate() {
  const t = await task('核对结算时点')
  await visit(t)
  const text = '新增一份按收款渠道拆分的汇总'
  await p.getByLabel('输入消息', { exact: true }).fill(text)
  const message = await send('/conversations/' + t.conversationId + '/messages', p, '发送消息')
  await click(panel(), '另建任务')
  const title = await field(modal(), '任务目标').inputValue()
  assert.ok(title.includes('收款渠道'))
  await click(modal(), '先讨论')
  await click(modal(), '创建任务')
  const next = await eventually(
    async () => (await get(resources(source))).find((q) => q.title === title),
    Boolean,
  )
  assert.equal(next.status, 'READY')
  assert.notEqual(next.id, t.id)
  assert.equal((await get(tasks(t))).completionCriteria, t.completionCriteria)
  await visit(next)
  await panel().waitFor()
  return { original: t.id, message: message.id, separate: next.id }
}
async function paging() {
  const path = handoffs(source)
  const before = await get(path)
  for (let i = before.length; i < 101; i++) {
    const title = '门店月结收款口径核查 第' + String(i + 1).padStart(3, '0') + '组'
    await post(path, {
      offerId: extraOffer.id,
      offerVersion: extraOffer.version,
      clientKey: crypto.randomUUID(),
      title,
      summary: '核对门店 ' + (i + 1) + ' 的退款是否计入净额',
      returnScope: '仅返回本次核查结论',
      budget: 0,
      sourceTaskId: null,
    })
  }
  const front = await get(path + '?offset=0'),
    back = await get(path + '?offset=100')
  assert.equal(front.length, 100)
  assert.equal(back.length, 1)
  assert.ok(!front.some((r) => r.id === back[0].id))
  await services(source, '调用记录')
  await article(p, front[0].title).waitFor()
  await click(p, '下一页')
  await article(p, back[0].title).waitFor()
  assert.equal(await article(p, front[0].title).count(), 0)
  await shot('page-two')
  await click(p, '上一页')
  await article(p, front[0].title).waitFor()
  assert.equal(await article(p, back[0].title).count(), 0)
  await services(backup)
  await click(article(p, source.name + '的服务'), '撤销授权')
  const result = await send(offers(backup), modal(), '确认撤销授权', 'PUT')
  assert.equal(result.status, 'REVOKED')
  await services(source)
  await article(p, provider.name + '的服务').waitFor()
  assert.equal(await btn(article(p, backup.name + '的服务'), '直接问答').count(), 0)
  assert.ok((await get(offers(source))).every((s) => s.id !== extraOffer.id || s.status === 'REVOKED'))
  return {
    pageOne: front.length,
    pageTwo: back.length,
    first: front[0].id,
    last: back[0].id,
    revoked: result.id,
  }
}
async function sameNames() {
  const title = '门店结算复核策略 ' + batch
  const newProject = await post(
    '/projects',
    { name: '对账系统对照组 ' + batch, code: 'SCOPE' + batch.toUpperCase() },
    peer.p,
  )
  assert.notEqual(newProject.id, project.id)
  const third = await post(
    '/teams',
    { projectId: newProject.id, name: '异地门店复核', clientKey: 'other' + batch },
    peer.p,
  )
  const input = {
    name: title,
    expectedVersion: 0,
    instructions: '独立项目只核算自己的门店数据。',
    stages: [],
    mode: 'DIRECT',
    reviewers: [],
    autonomyPolicy: {},
    roundtable: null,
    taskDefaults: { acceptanceMode: 'MANUAL', completionCriteria: '核查数据' },
  }
  const reserved = await get(teams(provider) + '/collab-definition')
  assert.equal(reserved.builtin, true)
  const outputs = []
  for (const [team, page] of [
    [provider, p],
    [backup, p],
    [third, peer.p],
  ]) {
    const path = policies(team)
    const scoped = { ...input, instructions: team.name + '只核算本队的门店数据。' }
    const preview = await post(path + '/preview', scoped, page)
    assert.equal(preview.defaults.acceptanceMode, 'MANUAL')
    const published = await post(path, scoped, page)
    assert.equal(published.name, title)
    assert.equal(published.versionNo, 1)
    const history = await get(path, page)
    assert.equal(history.length, 1)
    assert.equal(history[0].instructions, scoped.instructions)
    outputs.push({ team: team.id, version: published.versionId })
  }
  assert.equal(new Set(outputs.map((s) => s.version)).size, 3)
  const second = await post(policies(provider), {
    ...input,
    expectedVersion: 1,
    instructions: '对照门店新增核验退款信息。',
  })
  assert.equal(second.versionNo, 2)
  const denied = []
  for (const spec of [input, { ...input, name: reserved.name, expectedVersion: 2 }]) {
    const res = await p.request.post(origin + '/api/v1' + policies(provider), { data: spec })
    const result = await res.json()
    assert.equal(res.status(), 409)
    assert.equal(result.code, 'COMMON_4090')
    denied.push({ expectedVersion: spec.expectedVersion, code: result.code, status: res.status() })
  }
  assert.equal((await get(policies(provider))).length, 2)
  assert.equal((await get(policies(backup))).length, 1)
  assert.equal((await get(policies(third), peer.p)).length, 1)
  await policy(provider)
  await text(p, title).waitFor()
  await shot('same-private-name')
  return {
    name: title,
    projects: [project.id, newProject.id],
    published: outputs,
    newVersion: second.versionId,
    denied,
  }
}
async function automaticSource() {
  const path = '/projects/' + project.id + '/routines'
  const clientKey = 'settle' + batch
  const title = '门店退货率复核'
  const condition = '商户本期收款已入账'
  const spec = {
    title,
    goal: '按门店复核退货率\n门店,有效订单,退货单\n江北,140,7\n城西,60,3',
    executor: source.clientKey,
    teamId: source.id,
    agentMemberId: agentMembers[0].id,
    period: '每天',
    time: '09:00',
    zone: 'Asia/Shanghai',
    ref: batch,
    auth: 'A0',
    budget: 12,
    action: '创建独立任务',
    overlap: '跳过',
    notification: '仅异常与待决策',
    retry: 0,
    cooldown: 1,
    missed: '跳过',
    continueId: null,
    trigger: '事件',
    condition,
  }
  const created = await post(path, { clientKey, version: 0, spec })
  const base = path + '/' + created.id
  const enabled = await post(base + '/status', { version: created.version, status: '已启用' })
  try {
    const receipt = await post(base + '/runs', {
      version: enabled.version,
      kind: 'event',
      eventId: batch + 'posted',
      signal: condition,
    })
    const current = await eventually(
      async () =>
        (await get(path)).find((v) => v.rule.id === created.id).runs.find((r) => r.id === receipt.id),
      (r) => !!r.taskId,
    )
    const job = await get('/tasks/' + current.taskId)
    assert.equal(job.teamId, source.id)
    const destination = () => p.waitForURL((url) => url.hash.includes('/routine/' + clientKey))
    await visit(job)
    await click(panel(), '概览')
    await click(panel(), '查看自动化来源')
    await destination()
    await full(job)
    await click(p, '查看自动化来源')
    await destination()
    await navigate('goals')
    await click(p, '新建目标')
    const d = modal()
    const name = '月末退货率监控'
    await field(d, '目标名称').fill(name)
    await choose(field(d, '类别'), '长期职责')
    await field(d, '衡量方式与目标值').fill('逐月核对退货笔数')
    await d.locator('.wk-checks label').filter({ hasText: title }).last().locator('input').check()
    await click(d, '保存')
    const goal = await eventually(
      async () =>
        (await get('/projects/' + project.id + '/library')).find(
          (r) => r.kind === 'GOAL' && r.value.content.title === name,
        ),
      Boolean,
    )
    assert.deepEqual(goal.value.content.routineIds, [created.id])
    await p.reload()
    await p.locator('.wk-goal').filter({ hasText: title }).click()
    await destination()
    await shot('automatic-source')
    return { rule: created.id, task: job.id, run: receipt.id, goal: goal.key, threeEntrances: true }
  } finally {
    await post(base + '/status', { version: enabled.version, status: '已归档' })
  }
}
async function sourceConversation() {
  await navigate('team/' + source.clientKey)
  const body = '请核实渠道日报草案中的退款笔数。'
  const input = p.getByLabel('输入消息', { exact: true })
  await input.fill(body)
  await click(p, '发送消息')
  await p.locator('.thread').getByText(body, { exact: true }).waitFor()
  await click(p, '创建任务')
  const d = modal()
  const title = '从日报讨论创建对账任务'
  await field(d, '任务目标').fill(title)
  await click(d, '先讨论')
  await click(d, '创建任务')
  const saved = await eventually(
    async () => (await get(resources(source))).find((q) => q.title === title),
    Boolean,
  )
  assert.equal(saved.status, 'READY')
  await btn(panel(), '任务图').waitFor()
  await manage()
  await click(panel(), '查看完整运行记录')
  const originLink = p.locator('.wk-detail button').filter({ hasText: '返回讨论' })
  await originLink.waitFor()
  await originLink.click()
  await p.locator('.thread').getByText(body, { exact: true }).waitFor()
  assert.ok(!p.url().includes('task-'))
  return { task: saved.id, origin: source.id, originalMessageVisible: true }
}
async function delegateBranch() {
  const job = await task('门店返现对账及复核')
  const split = (title) =>
    post(tasks(job) + '/subtasks', {
      title,
      assigneeMemberId: me.id,
      completionCriteria: '锁定返现口径',
      priority: 'MEDIUM',
      acceptanceMode: 'SELF',
      dependsOn: [],
    })
  const child = await split('核算实际返现金额')
  const sibling = await split('准备返现提交清单')
  await visit(job)
  await panel().locator('.wk-graph button').filter({ hasText: child.title }).first().click()
  await click(panel(), '委托团队')
  await click(panel(), '发起委托')
  const d = p.locator('dialog[open]').last()
  const name = '外部核验返现金额'
  if ((await field(d, '接收团队').inputValue()) !== offer.id) await choose(field(d, '接收团队'), offer.id)
  assert.equal(await field(d, '来源任务').inputValue(), child.id)
  await field(d, '独立交付目标').fill(name)
  await field(d, '将共享的摘要').fill('本次共 10 笔订单，每单返现 2 元。')
  await field(d, '允许回传与验收条件').fill('核对返现合计金额。')
  await click(d, '预览共享内容')
  const request = await send(handoffs(source), d, '确认委托')
  assert.equal(request.localTaskId, child.id)
  await article(p, name).waitFor()
  await click(panel(), '关闭委托')
  await btn(panel(), '关闭委托').waitFor({ state: 'hidden' })
  const receipts = await get(handoffs(source) + '/waiting')
  assert.ok(receipts.some((r) => r.taskId === child.id))
  assert.ok(!receipts.some((r) => r.taskId === sibling.id))
  await visit(job)
  await text(panel(), '等待委托').first().waitFor()
  const active = await post(tasks(sibling) + ':start', { expectedVersion: sibling.version })
  assert.equal(active.status, 'IN_PROGRESS')
  await shot('branch-waiting')
  await services(source, '调用记录')
  await click(article(p, name), '取消委托')
  await field(d, '与对方共享的说明').fill('已与财务确认，本次由门店内部完成。')
  const saved = await send(handoffs(source) + '/' + request.id + '/actions', d, '确认取消委托')
  assert.equal(saved.status, 'CANCELLED')
  assert.ok(!(await get(handoffs(source) + '/waiting')).some((r) => r.taskId === child.id))
  assert.equal((await get(tasks(sibling))).status, 'IN_PROGRESS')
  await visit(job)
  await panel().locator('.wk-graph button').filter({ hasText: child.title }).first().waitFor()
  assert.equal(await text(panel(), '等待委托').count(), 0)
  return {
    task: job.id,
    source: child.id,
    sibling: sibling.id,
    siblingStatus: active.status,
    request: request.id,
    final: saved.status,
  }
}
