import assert from 'node:assert/strict'
import { execFileSync } from 'node:child_process'
import { createHash } from 'node:crypto'
import { mkdir, readFile, rename, writeFile } from 'node:fs/promises'
import { setTimeout as sleep } from 'node:timers/promises'
import { fileURLToPath } from 'node:url'
import { launch } from '../browser.mjs'
import { observe } from './observe.mjs'
import { api, origin, results } from './session.mjs'

assert.equal(origin, 'https://127.0.0.1:5444')
assert.equal(process.env.CIMI_URL, origin)
assert.equal(process.env.CIMI_TRACE, '1')
const batch = Date.now().toString(36)
const archive = results + 'archive/task-ui-' + batch
const trace = results + 'observations/task-ui.jsonl'
const output = results + 'task-ui'
await mkdir(results + 'archive', { recursive: true })
for (const [file, ext] of [
  [trace, '.jsonl'],
  [output + '.json', '.json'],
]) {
  try {
    await rename(file, archive + ext)
  } catch (error) {
    if (error.code !== 'ENOENT') throw error
  }
}
const report = {
  batch,
  origin,
  startedAt: new Date().toISOString(),
  pass: false,
  accounts: {},
  checks: [],
  requests: [],
  screenshots: [],
  errors: [],
}
const persist = () => writeFile(output + '.json', JSON.stringify(report, null, 2) + '\n')
const browser = await launch()
const btn = (p, name) => p.getByRole('button', { name, exact: true })
const summary = (p) => p.locator('.team-switch summary')
const build = async (p) =>
  createHash('sha256')
    .update(await (await p.request.get(origin + '/')).body())
    .digest('hex')
const shot = async (p, label) => {
  const file = 'task-ui-' + batch + '-' + label + '.png'
  await p.screenshot({ path: results + file, animations: 'disabled' })
  report.screenshots.push(file)
}
async function check(page, label, fn) {
  const row = { name: label, started: new Date().toISOString(), pass: false }
  report.checks.push(row)
  try {
    row.evidence = await fn()
    row.pass = true
    console.log('PASS', label)
  } catch (e) {
    row.error = e.message.slice(0, 500)
    if (page) await shot(page, 'failed-' + batch + '-' + report.checks.length).catch(() => {})
    throw e
  } finally {
    row.finished = new Date().toISOString()
    await persist()
  }
}
async function action(p, method, path, click) {
  const [res] = await Promise.all([
    p.waitForResponse(
      (r) => r.request().method() === method && new URL(r.url()).pathname === '/api/v1' + path,
    ),
    click(),
  ])
  assert.ok(res.ok(), method + ' ' + path + ' HTTP ' + res.status())
  if (res.status() === 204 || path.endsWith(':accept')) return
  const data = await res.json()
  assert.equal(data.code, 'OK', method + ' ' + path + ' ' + data.message)
  return data.data
}
async function bootstrap(role, display, firstName) {
  const account = 'taskui' + role + batch
  const root = new URL('../../../../', import.meta.url)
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
  const p = await browser.newPage({
    ignoreHTTPSErrors: true,
    viewport: { width: 1440, height: 940 },
    extraHTTPHeaders: { Origin: origin },
  })
  await observe(p, account, results)
  p.setDefaultTimeout(5500)
  p.on('pageerror', (e) => report.errors.push({ account, message: e.message.slice(0, 160) }))
  p.on('response', (r) => {
    const path = new URL(r.url()).pathname,
      method = r.request().method()
    if (path.startsWith('/api/v1/') && (method !== 'GET' || !r.ok()))
      report.requests.push({ account, method, path, status: r.status() })
  })
  await p.goto(origin + '/')
  await p.getByLabel('账号', { exact: true }).fill(account)
  const secret = new URL('.trellis/.runtime/teams-acceptance/initial/' + account + '.txt', root)
  await p.getByLabel('密码', { exact: true }).fill((await readFile(secret, 'utf8')).trim())
  const user = await action(p, 'GET', '/me', () => btn(p, '登录').click())
  assert.equal(user.username, account)
  assert.deepEqual(user.roles, ['USER'])
  assert.deepEqual(await api(p, '/projects'), [])
  if (!firstName) {
    report.accounts[role] = { account, id: user.id }
    return { p, id: user.id, displayName: user.displayName }
  }
  await p.getByLabel('工作空间名称').fill(firstName)
  const first = await action(p, 'POST', '/projects', () => btn(p, '创建工作空间').click())
  assert.equal(first.name, firstName)
  assert.equal(first.ownerUserId, user.id)
  await summary(p).filter({ hasText: firstName }).waitFor()
  report.accounts[role] = { account, id: user.id, project: first.id }
  return { p, id: user.id, displayName: user.displayName, first }
}
const owner = await bootstrap('lead', '何主管', '门店日结 ' + batch)
const p = owner.p
const panel = p.locator('.wk-sidebar'),
  d = p.locator('dialog[open], .wk-sheet, .wk-graph .wk-inline').last(),
  page = p.locator('.page-body')
const click = (scope, label) => btn(scope, label).click()
const field = (name, scope = d) => scope.getByLabel(name)
const shared = '/projects/' + owner.first.id
const key = 'ship' + batch
const post = (url, body, id) => api(p, url, 'POST', body, id ? { 'Idempotency-Key': batch + id } : undefined)
const task = (id) => '/tasks/' + id
const tab = async (scope, label) => {
  const b = btn(scope, label)
  await b.click()
  assert.equal(await b.getAttribute('aria-pressed'), 'true')
}
const choose = async (label, name) => {
  const control = d.getByRole('combobox', { name: label, exact: true })
  await control.focus()
  const c = await p.context().newCDPSession(p)
  await c.send('Input.dispatchKeyEvent', {
    type: 'char',
    key: name[0],
    text: name[0],
    unmodifiedText: name[0],
  })
  await control.press('Tab')
  await c.detach()
  assert.ok((await control.locator('option:checked').innerText()).includes(name), name)
}
const visit = async (id, user = p) => {
  await user.goto('about:blank')
  await user.goto(origin + '/#/team/' + key + '/task-' + id)
  await user.locator('.wk-sidebar').waitFor()
  await click(user.locator('.wk-sidebar'), '任务图')
  await user.locator('.team-switch summary').filter({ hasText: batch }).waitFor()
}
const manage = async () => {
  await click(p, '任务管理')
  await btn(panel, '返回任务图').waitFor()
}
const full = async () => {
  await manage()
  await click(panel, '查看完整运行记录')
  await p.locator('.wk-detail').waitFor()
}
const ui = (path, scope, label, method = 'POST') => action(p, method, path, () => click(scope, label))
const verify = async (read, expected) => {
  for (let i = 0; i < 35; i++) {
    const result = await read()
    if (expected(result)) return result
    await sleep(110)
  }
  throw Error('服务回读未达到预期 ' + expected)
}
let team, me, other, peer, root, side, first, second, base
const taskTitle = '核对退款清单及差额'
const nodeName = '逐笔对照退款流水',
  nextName = '复核差额凭证'
const state = (id = root.id, user = p) => api(user, task(id))
const graph = () => api(p, base + '/graph')
const node = (title) => panel.locator('.wk-graph button').filter({ hasText: title }).first()
const checkState = async (id, status, user = p) =>
  verify(
    () => state(id, user),
    (t) => t.status === status,
  )
const files = [
  ['差额核对表', '订单 A 退款 85 元，订单 B 退款 15 元，合计 100 元。'],
  ['日结交接记录', '退款金额 100 元，支付渠道已确认到账 100 元，差额 0 元。'],
]
try {
  report.build = await build(p)
  await check(p, '创建隔离工作空间、两名普通用户、团队和两项执行中任务', async () => {
    peer = await bootstrap('peer', '郑复核')
    const invite = await post(shared + '/invitations', { userId: peer.id, role: 'MEMBER' })
    await api(peer.p, '/project-invitations/' + invite.id + ':accept', 'POST')
    team = await post('/teams', {
      projectId: owner.first.id,
      clientKey: key,
      name: '收款核对组',
      description: '门店退款日结',
    })
    const teamBase = '/teams/' + team.id
    await post(teamBase + '/members', { members: [{ type: 'HUMAN', userId: peer.id }] })
    const members = await api(p, teamBase + '/members')
    me = members.find((m) => m.userId === owner.id)
    other = members.find((m) => m.userId === peer.id)
    assert.ok(me && other)
    const make = (title, key) =>
      post(
        '/tasks',
        {
          teamId: team.id,
          title,
          description: '门店逐笔核对',
          completionCriteria: '差额归零',
          businessOwnerMemberId: me.id,
          acceptorMemberId: other.id,
          priority: 'MEDIUM',
          acceptanceMode: 'MANUAL',
          autoStart: true,
        },
        key,
      )
    root = await make('门店退款日结', 'main')
    side = await make('取消补发批次', 'side')
    base = task(root.id)
    assert.equal(root.status, 'IN_PROGRESS')
    assert.equal((await state(side.id, peer.p)).status, 'IN_PROGRESS')
    await visit(root.id)
    return { team: team.id, root: root.id, side: side.id, owner: me.id, acceptor: other.id }
  })
  await check(p, '会话右侧六个标签、展开收起、关闭重开、任务管理及完整运行记录', async () => {
    await click(panel, '展开')
    await p.locator('.wk-expanded').waitFor()
    await click(panel, '收起')
    for (const label of ['概览', '成员', '上下文', '文件与成果', '动态', '任务图']) await tab(panel, label)
    await click(panel, '关闭任务详情')
    await panel.waitFor({ state: 'hidden' })
    await click(p, '显示任务详情')
    await panel.waitFor()
    await manage()
    await panel.getByText('本机 Teams 服务', { exact: true }).first().waitFor()
    await click(panel, '返回任务图')
    await btn(panel, '提交成果').waitFor()
    await full()
    for (const label of ['任务图', '文件与成果', '验证与验收', '活动记录', '概览']) await tab(page, label)
    await page.getByText('本机 Teams 服务', { exact: true }).first().waitFor()
    await click(page, '查看依赖图')
    await tab(page, '概览')
    await click(page, '全部记录')
    await tab(page, '概览')
    await shot(p, 'detail')
    await click(page, '返回协作任务')
    await p.locator('.wk-trow').filter({ hasText: root.title }).click()
    await panel.waitFor()
  })
  await check(p, '调整任务取消、空白校验、保存后服务回读标题和验收条件', async () => {
    await manage()
    await click(panel, '调整任务')
    await field('任务目标').fill('预览内容')
    await click(d, '取消')
    assert.equal((await state()).title, root.title)
    await click(panel, '调整任务')
    await field('任务目标').fill('  ')
    await click(d, '保存变更')
    await d.getByText('请写下本次任务的目标').waitFor()
    await field('任务目标').fill(taskTitle)
    await field('成功条件').fill('核对合计 100 元，差额归零')
    await ui(base, d, '保存变更', 'PATCH')
    const task = await state(root.id, peer.p)
    assert.equal(task.title, taskTitle)
    assert.ok(task.completionCriteria.includes('100 元'))
    await visit(root.id)
    return { version: task.version, title: task.title }
  })
  await check(p, '补充资料取消与保存，交接任务不改变验收人，接手账号独立回读', async () => {
    await full()
    await click(page, '补充资料')
    assert.ok(await btn(d, '确认').isDisabled())
    await field('补充内容').fill('待丢弃')
    await click(d, '取消')
    await click(page, '补充资料')
    await field('补充内容').fill('凭证编号 R100')
    await ui(base, d, '确认', 'PATCH')
    assert.match((await state()).description, /R100/)
    await visit(root.id)
    await manage()
    await click(panel, '交接任务')
    assert.ok(await btn(d, '确认').isDisabled())
    await choose('接手人', peer.displayName)
    await field('未决问题与处理建议').fill('请查付款回单')
    await click(d, '取消')
    assert.equal((await state()).businessOwnerMemberId, me.id)
    await click(panel, '交接任务')
    await choose('接手人', peer.displayName)
    await field('未决问题与处理建议').fill('请查付款回单')
    await ui(base, d, '确认', 'PATCH')
    const t = await state(root.id, peer.p)
    assert.equal(t.businessOwnerMemberId, other.id)
    assert.equal(t.acceptorMemberId, other.id)
    assert.match(t.description, /请查付款回单/)
    assert.match(t.description, /R100/)
    assert.equal(t.conversationId, root.conversationId)
    await visit(root.id)
    return { owner: t.businessOwnerMemberId, acceptor: t.acceptorMemberId, version: t.version }
  })
  await check(p, '任务图添加工作项、空标题拦截、本人认领、添加后续依赖', async () => {
    await click(panel, '添加工作项')
    await click(d, '保存工作项')
    await d.getByText('请填写工作项目标和验收条件。').waitFor()
    await field('工作内容').fill(nodeName)
    await field('验收条件').fill('两笔退款合计100元')
    first = await ui(base + '/subtasks', d, '保存工作项')
    await node(nodeName).click()
    await ui(task(first.id) + ':assign', d, '由我认领')
    assert.equal((await state(first.id)).assigneeMemberId, me.id)
    await visit(root.id)
    await node(nodeName).click()
    await click(d, '新增后续工作项')
    await field('工作内容').fill(nextName)
    const edge = d.getByRole('checkbox', { name: new RegExp(nodeName) })
    assert.ok(await edge.isChecked())
    await edge.uncheck()
    await edge.check()
    second = await ui(base + '/subtasks', d, '保存工作项')
    assert.equal(second.status, 'BLOCKED')
    const g = await graph()
    assert.ok(g.dependencies.some((e) => e.upstreamTaskId === first.id && e.downstreamTaskId === second.id))
    await visit(root.id)
    await shot(p, 'graph')
    return { first: first.id, second: second.id, blocked: second.status }
  })
  await check(p, '工作项暂停恢复、改派二次确认、完成后解除依赖', async () => {
    const path = task(first.id)
    await node(nodeName).click()
    await ui(path + ':pause', d, '暂停此项')
    await checkState(first.id, 'PAUSED')
    await visit(root.id)
    await node(nodeName).click()
    await ui(path + ':resume', d, '恢复工作项')
    await visit(root.id)
    await node(nodeName).click()
    await choose('执行者', peer.displayName)
    await field('交接说明').fill('核对第二张退款单')
    await click(d, '保存工作项')
    await click(d, '取消')
    assert.equal((await state(first.id)).assigneeMemberId, me.id)
    await click(d, '保存工作项')
    assert.deepEqual(await api(p, path + '/handoffs'), [])
    await ui(path + '/handoffs', d, '确认交接')
    const reassigned = await state(first.id, peer.p)
    assert.equal(reassigned.assigneeMemberId, other.id)
    const history = await api(peer.p, path + '/handoffs')
    assert.equal(history.length, 1)
    assert.equal(history[0].summary, '核对第二张退款单')
    assert.equal(history[0].fromMember, me.id)
    assert.equal(history[0].toMember, other.id)
    await visit(root.id, peer.p)
    await peer.p.locator('.wk-sidebar .wk-graph button').filter({ hasText: nodeName }).first().click()
    const record = peer.p.getByRole('region', { name: '工作项交接记录' })
    await record.getByText('核对第二张退款单', { exact: true }).waitFor()
    await shot(peer.p, 'recipient')
    report.nodeHandoff = {
      id: first.id,
      receipt: history[0].id,
      persistedInHistory: true,
      visibleAfterReload: true,
    }
    await peer.p.goto('about:blank')
    await visit(root.id)
    await node(nodeName).click()
    await click(d, '完成工作项')
    await d.getByText('请填写本工作项的成果记录。').waitFor()
    await field('成果记录').fill('两笔合计 100 元，退款回单 R100')
    await ui(path + ':submit', d, '完成工作项')
    const done = await checkState(first.id, 'COMPLETED')
    assert.match(done.description, /R100/)
    await checkState(second.id, 'READY')
    await visit(root.id)
    return { closed: first.id, ready: second.id, assignee: done.assigneeMemberId }
  })

  await check(p, '交付草稿保存与恢复、增删成果、空值和同名禁止提交、双份清单入库', async () => {
    await click(panel, '提交成果')
    await click(d, '提交验收')
    await d.getByText('请确认未关闭的工作项已经完成。').waitFor()
    await d.getByRole('checkbox').check()
    await click(d, '提交验收')
    await d.getByText('请填写每份成果的名称和内容。').waitFor()
    const title = field('成果名称'),
      contents = field('成果内容')
    await title.fill(files[0][0])
    await contents.fill(files[0][1])
    await click(d, '保存草稿')
    await d.waitFor({ state: 'hidden' })
    await click(panel, '提交成果')
    assert.equal(await contents.inputValue(), files[0][1])
    await d.getByRole('checkbox').check()
    await click(d, '添加成果')
    await btn(d, '移除').last().click()
    assert.equal(await title.count(), 1)
    await click(d, '添加成果')
    await title.last().fill(files[0][0])
    await contents.last().fill(files[1][1])
    await click(d, '提交验收')
    await d.getByText('同一提交中的成果名称不能重复。').waitFor()
    await title.last().fill(files[1][0])
    await click(d, '提交验收')
    await d.getByText('请填写检查记录和依据。').waitFor()
    assert.deepEqual(await api(p, base + '/acceptance-records'), [])
    await field('检查记录与依据').fill('退款渠道回单 R100，按两笔金额复算 85 + 15 = 100')
    await shot(p, 'submit')
    await ui(base + ':submit', d, '提交验收')
    await checkState(root.id, 'IN_REVIEW', peer.p)
    const [record] = await api(peer.p, base + '/acceptance-records')
    assert.equal(record.status, 'PENDING')
    assert.equal(new Set(record.artifactVersionIds).size, 2)
    const texts = await Promise.all(
      record.artifactVersionIds.map(
        async (id) => (await api(peer.p, '/artifact-versions/' + id + ':content')).content,
      ),
    )
    assert.deepEqual(texts.sort(), files.map((x) => x[1]).sort())
    assert.equal((await state(second.id)).status, 'COMPLETED')
    return { receipt: record.id, versions: record.artifactVersionIds, contents: texts }
  })
  await check(peer.p, '第二账号核对提交与两份快照，取消驳回，正式验收并回读状态', async () => {
    const user = peer.p,
      scope = user.locator('.wk-sidebar')
    await visit(root.id, user)
    await tab(scope, '概览')
    await click(scope, '查看本次提交')
    for (const [name, text] of files) {
      await scope.locator('.wk-items button').filter({ hasText: name }).click()
      await scope.locator('.wk-paper').getByText(text, { exact: true }).waitFor()
    }
    await click(scope, '驳回返工')
    await click(scope, '确认驳回')
    await scope.getByText('请填写具体问题与返工要求。').waitFor()
    await click(scope, '取消')
    await shot(user, 'verify')
    await click(scope, '验收通过')
    await scope.getByLabel('意见（选填）').fill('两份清单合计和回执相符')
    await click(scope, '确认验收')
    const closed = await checkState(root.id, 'COMPLETED')
    const [record] = await api(p, base + '/acceptance-records')
    assert.equal(record.status, 'PASSED')
    assert.equal(record.artifactVersionIds.length, 2)
    return { task: closed.id, receipt: record.id, versions: record.artifactVersionIds, status: record.status }
  })
  await check(p, '已完成任务查看成果和版本记录，归档后保留签收记录', async () => {
    await visit(root.id)
    await click(panel, '查看成果')
    await click(panel, '查看版本记录与分享')
    await btn(p, '返回成果中心').waitFor()
    await click(p, '返回成果中心')
    await visit(root.id)
    await manage()
    await ui(base + ':archive', panel, '归档任务')
    const archived = await state()
    assert.ok(archived.archived)
    assert.equal((await api(p, base + '/acceptance-records'))[0].status, 'PASSED')
    return { id: archived.id, status: archived.status, archived: archived.archived }
  })
  await check(p, '独立任务暂停前取消、暂停和继续执行、取消任务前撤回并正式取消，归档回读', async () => {
    await visit(side.id)
    const path = task(side.id)
    await full()
    await click(page, '暂停')
    await click(d, '取消')
    assert.equal((await state(side.id)).status, 'IN_PROGRESS')
    await click(page, '暂停')
    await ui(path + ':pause', d, '确认暂停')
    await checkState(side.id, 'PAUSED')
    await ui(path + ':resume', page, '继续执行')
    await checkState(side.id, 'IN_PROGRESS')
    await click(page, '取消任务')
    await click(d, '取消')
    assert.equal((await state(side.id)).status, 'IN_PROGRESS')
    await click(page, '任务会话')
    await manage()
    await click(panel, '取消任务')
    await ui(path + ':cancel', d, '确认结束')
    const cancelled = await checkState(side.id, 'CANCELLED')
    assert.equal(cancelled.cancelReason, '用户取消任务')
    await visit(side.id)
    await full()
    await ui(path + ':archive', page, '归档')
    const final = await state(side.id, peer.p)
    assert.equal(final.archived, true)
    return { task: side.id, cancelReason: cancelled.cancelReason, archived: final.archived }
  })
  report.lastBuild = await build(p)
  assert.equal(report.lastBuild, report.build)
  assert.deepEqual(report.errors, [])
  assert.deepEqual(
    report.requests.filter((r) => r.status >= 400),
    [],
  )
  report.pass = report.checks.every((c) => c.pass)
} catch (error) {
  report.error = error.message.slice(0, 500)
  console.error(error)
} finally {
  await browser.close()
  report.finishedAt = new Date().toISOString()
  const events = (await readFile(trace, 'utf8').catch(() => '')).split('\n').filter(Boolean).map(JSON.parse)
  const ids = (rows) => [...new Set(rows.map((e) => e.id).filter(Boolean))]
  report.controls = ids(events)
  for (const row of report.checks)
    row.controls = ids(events.filter((e) => e.at >= row.started && e.at <= row.finished))
  report.passed = report.checks.filter((row) => row.pass).length
  report.total = report.checks.length
  if (!report.pass) process.exitCode = 1
  await persist()
  console.log('RESULT', report.startedAt, report.finishedAt, report.passed, report.total, report.pass)
}
