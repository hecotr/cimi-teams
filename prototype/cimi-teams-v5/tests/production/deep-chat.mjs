import { chooseOption } from './key-selection.mjs'
import assert from 'node:assert/strict'
import { fstatSync, statSync } from 'node:fs'
import { createHash } from 'node:crypto'
import { execFileSync } from 'node:child_process'
import { fileURLToPath } from 'node:url'
import { readFile, writeFile, rename, appendFile, mkdir, readdir } from 'node:fs/promises'
import { setTimeout as sleep } from 'node:timers/promises'
import { launch } from '../browser.mjs'
import { origin, results, api, fixture, serviceFetch } from './session.mjs'
import { observe } from './observe.mjs'

assert.equal(origin, 'https://127.0.0.1:5444')
assert.equal(process.env.CIMI_URL, origin)
assert.equal(process.env.CIMI_TRACE, '1')
const batch = Date.now().toString(36)
const trace = results + 'observations/deep-chat.jsonl'
await mkdir(results + 'archive', { recursive: true })
const currentLog = statSync(results + 'deep-chat.log', { throwIfNoEntry: false })
const outputStat = fstatSync(1)
const redirected = currentLog?.dev === outputStat.dev && currentLog?.ino === outputStat.ino
for (const old of [
  trace,
  ...(await readdir(results))
    .filter((x) => /^deep-chat[.-]/.test(x) && !(redirected && x === 'deep-chat.log'))
    .map((x) => results + x),
])
  await rename(old, results + 'archive/' + batch + '-' + old.split('/').at(-1)).catch((e) => {
    if (e.code !== 'ENOENT') throw e
  })
const root = new URL('../../../../', import.meta.url)
const revision = async () =>
  (await readFile(new URL('.trellis/.runtime/teams-acceptance/ready', root), 'utf8')).trim()
const browser = await launch()
const output = results + 'deep-chat'
const report = {
  pass: false,
  batch,
  origin,
  startedAt: new Date().toISOString(),
  revision: await revision(),
  selections: [],
  screenshots: [],
  accounts: [],
  prerequisites: [],
  gaps: [],
  checks: [],
  errors: [],
  requests: [],
}
async function log(...args) {
  console.log(...args)
  await appendFile(output + '.log', new Date().toISOString() + ' ' + args.join(' ') + '\n')
}
const persist = () => writeFile(output + '.json', JSON.stringify(report, null, 2) + '\n')
const btn = (p, name) => p.getByRole('button', { name, exact: true })
const modal = (p) => p.locator('dialog[open]').last()
const summary = (p) => p.locator('.team-switch summary')
const projects = (p) => api(p, '/projects')
const build = async (p) =>
  createHash('sha256')
    .update(await (await p.request.get(origin + '/')).body())
    .digest('hex')
async function confirmRead(read, label) {
  for (let i = 0; i < 48; i++) {
    const result = await read()
    if (result) return result
    await sleep(145)
  }
  throw Error('未读到 ' + label)
}
async function action(p, method, pattern, click) {
  const [r] = await Promise.all([
    p.waitForResponse((r) => r.request().method() === method && pattern.test(new URL(r.url()).pathname)),
    click(),
  ])
  const j = await r.json()
  assert.equal(j.code, 'OK', method + ' ' + r.status() + ' ' + j.message)
  return j.data
}
async function check(page, name, fn, critical = false) {
  const row = { name, started: new Date().toISOString() }
  report.checks.push(row)
  await log('CHECK', name)
  try {
    row.evidence = await fn()
    row.pass = true
    await log('PASS', name)
  } catch (e) {
    row.error = e.message.slice(0, 460)
    row.pass = false
    await page.screenshot({ path: output + '-failed-' + report.checks.length + '.png' }).catch(() => {})
    row.view = (
      await page
        .locator('body')
        .innerText()
        .catch(() => '')
    ).slice(-680)
    report.errors.push({ name, error: row.error })
    await log('FAIL', name, row.error)
    if (critical) throw e
    if (
      await modal(page)
        .isVisible()
        .catch(() => false)
    )
      await page.keyboard.press('Escape').catch(() => {})
    await page.setViewportSize({ width: 1440, height: 940 }).catch(() => {})
    await page.keyboard.press('Escape').catch(() => {})
    await page.goto(origin + '/#/home').catch(() => {})
    await page.reload().catch(() => {})
  } finally {
    row.finished = new Date().toISOString()
    await persist()
  }
}
async function login(role) {
  assert.ok(['deepteam' + batch, 'deeppartner' + batch].includes(role))
  const script = fileURLToPath(new URL('../../../../scripts/production/account.sh', import.meta.url))
  execFileSync(
    'bash',
    [script, 'acceptance', 'add', role, (role.startsWith('deepteam') ? '交付主管 ' : '门店复核 ') + batch],
    { stdio: 'ignore' },
  )
  const p = await browser.newPage({
    viewport: { width: 1440, height: 940 },
    ignoreHTTPSErrors: true,
  })
  await observe(p, role, results)
  report.accounts.push(role)
  p.setDefaultTimeout(4800)
  p.on('pageerror', (e) => report.errors.push(e.message.slice(0, 140)))
  p.on('response', (r) => {
    const path = new URL(r.url()).pathname,
      method = r.request().method()
    if (path.startsWith('/api/v1/') && method !== 'GET')
      report.requests.push({ role, path, method, status: r.status() })
  })
  await p.goto(origin + '/')
  await p.getByLabel('账号', { exact: true }).fill(role)
  const password = await readFile(
    new URL('../../../../.trellis/.runtime/teams-acceptance/initial/' + role + '.txt', import.meta.url),
    'utf8',
  )
  await p.getByLabel('密码', { exact: true }).fill(password.trim())
  const [logged, me] = await Promise.all([
    p.waitForResponse((r) => r.url() === origin + '/auth/login'),
    p.waitForResponse((r) => r.url() === origin + '/api/v1/me'),
    btn(p, '登录').click(),
  ])
  assert.equal(logged.status(), 303)
  const { data } = await me.json()
  const status = await (await p.request.get(origin + '/auth/status')).json()
  assert.equal(status.mode, 'acceptance')
  assert.equal(status.revision, report.revision)
  report.mode = status.mode
  assert.equal(data.username, role)
  assert.deepEqual(data.roles, ['USER'])
  await p.locator('.main-area,.start-workbench').waitFor()
  return { p, id: data.id, name: data.displayName }
}
async function create(p, name) {
  const [res] = await Promise.all([
    p.waitForResponse((r) => r.request().method() === 'POST' && r.url().endsWith('/api/v1/projects')),
    btn(p, '创建工作空间').click(),
  ])
  assert.equal(res.status(), 200)
  const project = await confirmRead(
    async () => (await projects(p)).find((x) => x.name === name),
    '首个工作空间',
  )
  assert.equal(project.name, name)
  await summary(p).filter({ hasText: name }).waitFor()
  return project
}

async function bootstrap(role, projectName) {
  const actor = await login(role)
  const { p } = actor
  assert.deepEqual(await projects(p), [])
  await p.getByText('创建第一个工作空间').waitFor()
  const field = p.getByLabel('工作空间名称')
  await field.fill(' ')
  assert.ok(await btn(p, '创建工作空间').isDisabled())
  await field.fill(projectName)
  actor.first = await create(p, projectName)
  assert.equal(actor.first.ownerUserId, actor.id)
  return actor
}
const teamName = 'C区合同核对小组 ' + batch
const supportName = '售后复核小组 ' + batch
const projectName = '渠道签约与核算 ' + batch
const sourceTitle = '促销结算审核口径 ' + batch
const botName = 'AP账单核算员'
const partnerName = 'BI明细校对员'
const reportTitle = '退货核算验收表 ' + batch
const key = 'deepteam' + batch
const supportKey = 'deepecho' + batch
const sectionIDs = /^(home|directory|chat|chatPanels|chatV5People|chatV5Cards|teamChat|main|activity)-/
const click = (p, name) => btn(p, name).click()
const text = (p, value) => p.getByText(value, { exact: true })
const field = (p, name) => p.getByLabel(name, { exact: true })
const runWith = (p, path, method = 'POST', body, id) =>
  api(p, path, method, body, { Origin: origin, ...(id ? { 'Idempotency-Key': batch + '-' + id } : {}) })
const route = async (p, path) => {
  await p.goto(origin + '/#/' + path)
  await p.locator('.main-area').waitFor()
  await p.waitForURL((u) => u.hash === '#/' + path)
}
const at = async (p, target) =>
  p.waitForURL((u) => u.hash.split('/')[1] === ({ room: 'team', rooms: 'teams' }[target] || target))
const shot = async (p, label) => {
  const file = 'deep-chat-' + label + '.png'
  await p.screenshot({ path: results + file, animations: 'disabled' })
  report.screenshots.push(file)
}
const incoming = async (p, path, fn) => {
  if (!path.includes('team-invitations/')) return action(p, 'POST', new RegExp(path + '$'), fn)
  const [r] = await Promise.all([
    p.waitForResponse((r) => r.request().method() === 'POST' && new URL(r.url()).pathname.endsWith(path)),
    p.waitForEvent('domcontentloaded'),
    fn(),
  ])
  assert.equal(r.status(), 200)
  await p.locator('.main-area').waitFor()
}
const message = (p, id) => p.locator('[data-message="' + id + '"]')
const input = (p) => field(p, '输入消息')
const history = async (p, id) => (await api(p, '/conversations/' + id + '/messages?limit=200')).items
const send = async (p, value) => {
  await input(p).fill(value)
  const row = await incoming(p, '/messages(:withFiles)?', () => click(p, '发送消息'))
  assert.equal(row.content.text, value)
  await message(p, row.id).waitFor()
  return row
}
async function choose(p, control, target) {
  const options = await control
    .locator('option')
    .evaluateAll((list) => list.map((o) => ({ name: o.label, value: o.value })))
  const wanted = options.findIndex(
    (x) => x.name === target || x.value === target || x.name.startsWith(target + ' ·'),
  )
  assert.ok(wanted >= 0, '找不到选项 ' + target + ': ' + options.map((x) => x.name))
  const id = await control.evaluate((el) => el.closest('[data-audit]')?.dataset.audit)
  const before = await control.inputValue()
  let method = 'keyboard'
  await control.focus()
  if (wanted === 0 || wanted === options.length - 1) await control.press(wanted === 0 ? 'Home' : 'End')
  if ((await control.inputValue()) !== options[wanted].value && /^[A-Za-z]/.test(options[wanted].name))
    await control.press(options[wanted].name[0].toLowerCase())
  if ((await control.inputValue()) !== options[wanted].value) {
    method = await chooseOption(control, options[wanted].value, options[wanted].name)
  }
  await control.press('Tab')
  assert.equal(await control.inputValue(), options[wanted].value)
  const selected = await control.locator('option:checked').textContent()
  assert.equal(selected, options[wanted].name)
  report.selections.push({
    id,
    selected,
    value: options[wanted].value,
    method,
    changed: before !== options[wanted].value,
  })
  return options[wanted].value
}
async function upload(p, button, name, content) {
  const [chooser] = await Promise.all([p.waitForEvent('filechooser'), button.click()])
  const directory = results + 'deep-chat-uploads/'
  await mkdir(directory, { recursive: true })
  await writeFile(directory + name, content)
  await chooser.setFiles(directory + name)
}
async function reload(p) {
  await p.reload()
  await p.locator('.main-area').waitFor()
}
async function teamTask(p, trigger, title) {
  await trigger.click()
  const d = p.locator('.wk-sheet')
  await click(d, '先讨论')
  await field(d, '任务目标').fill(title)
  await d.getByLabel('成功条件').fill('核对明细无差异并留档')
  const task = await incoming(p, '/(tasks|messages:toTask)', () => click(d, '创建任务'))
  assert.equal(task.title, title)
  assert.equal((await api(p, '/tasks/' + task.id)).title, title)
  await d.waitFor({ state: 'hidden' })
  return { task: task.id, title, team: task.teamId, thread: task.conversationId }
}
async function attachAgent(project, clientKey, name) {
  const res = await serviceFetch('/api/v1/agents', 'me', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({
      projectId: project.id,
      clientKey,
      name,
      personal: false,
      providerCode: 'OPENCODE_ACP',
      model: 'teams-calculator',
      instructions: '依据台账记录核对门店结算明细与退款率',
      description: '逐单核对发票与退货率',
      autoPostOutput: true,
    }),
  })
  const j = await res.json()
  assert.equal(j.code, 'OK', j.message)
  return j.data
}
async function settingsFor(p) {
  await click(p.locator('.adm-line'), '个人偏好')
  await field(p, '工作台称呼').waitFor()
}
async function compare() {
  const entries = (
    await readFile(trace, 'utf8').catch((e) => {
      if (e.code !== 'ENOENT') throw e
      return ''
    })
  )
    .trim()
    .split('\n')
    .filter(Boolean)
    .map((d) => JSON.parse(d))
  const seen = new Set(entries.map((x) => x.id).filter(Boolean))
  const baseline = new URL('outputs/cimi-teams-20261230-093550.avC4nB/控件验收.csv', root)
  const lines = (
    await readFile(baseline, 'utf8').catch((e) => {
      if (e.code === 'ENOENT') return ''
      throw e
    })
  ).split(/\r?\n/)
  const inScope = lines.filter((x) => sectionIDs.test(x))
  const ids = inScope.filter((x) => !x.includes(',实际操作,')).map((x) => x.split(',')[0])
  report.coverage = {
    baseline: '20261230-093550.avC4nB',
    scope: inScope.length,
    previouslyObserved: inScope.length - ids.length,
    available: ids.length,
    events: entries.filter((x) => x.id).length,
    observed: [...seen].sort(),
    new: ids.filter((x) => seen.has(x)),
    remaining: ids.filter((x) => !seen.has(x)),
  }
  report.controls = report.coverage.observed
  report.total = report.checks.length
  report.passed = report.checks.filter((t) => t.pass).length
  report.coverage.untrustedSelections = [
    ...new Set(
      report.selections.filter((x) => x.method === 'selectOption' && !seen.has(x.id)).map((x) => x.id),
    ),
  ]
  const reasons = [
    [
      /^(activity-(141|147)|directory-(116|122|1263|1280)|main-(440|464|474)|chatV5People-(313|321))-/,
      '基线正式制品未包含这一编号。演示入口或旧版分支不计入真实操作。',
    ],
    [
      /^directory-(861|988|997|1055|1075)-/,
      '新建或编辑 Bot 需要平台管理员权限。本轮普通账号已验证权限提示，平台管理员仅经 API 准备资源。',
    ],
    [/^directory-(1062|1067)-/, '内置核算服务与环境为 Bot 编辑器的只读字段，普通账号没有编辑器访问权。'],
    [
      /^(directory-1021|chatV5People-244)-/,
      '成员选择容器。选择、移除和邀请的真实动作使用内部按钮的独立编号。',
    ],
    [/^(home-253|chat-596)-/, '隐藏的文件输入框由浏览器文件选择器更新，独立核验消息附件和接收端下载原件。'],
    [/^home-288-/, '搜索框的装饰图标本身没有点击处理函数。'],
    [/^home-460-/, '拒绝剪贴板权限时呈现的只读全文，禁止更改。'],
    [/^chat-298-/, '已连接的正式任务不会插入演示任务消息的 taskPanel 字段，任务详情从正式任务卡进入。'],
    [/^chat-331-/, '本机真实消息不携带演示分享的 artifactId，已通过团队成果抽屉回读正式版本。'],
    [/^chatV5Cards-(257|262)-/, '私人任务卡由独立用例 suggestion-cards 操作并核对服务端任务。'],
    [
      /^chatV5Cards-(344|365|368|374|380|383)-/,
      '私人转发卡由独立用例 suggestion-cards 操作，核对确认后的公共附件和私聊隔离。',
    ],
    [/^chat-(358|369)-/, '未完成对指定回复的重试或转为任务，请查阅对应检查结果。'],
  ]
  report.gaps = report.coverage.remaining.map((id) => ({
    id,
    reason: report.coverage.untrustedSelections.includes(id)
      ? '已选择并核对选项，浏览器未记录可信 change 事件，详见 selections。'
      : reasons.find(([pattern]) => pattern.test(id))?.[1] || '本轮未记录该编号的直接操作。',
  }))
}
const common = {
  btn,
  click,
  modal,
  text,
  field,
  check,
  runWith,
  route,
  at,
  shot,
  incoming,
  action,
  message,
  input,
  history,
  send,
  choose,
  upload,
  reload,
  api,
  teamTask,
  confirmRead,
  report,
  batch,
  teamName,
  supportName,
  sourceTitle,
  botName,
  partnerName,
  reportTitle,
  key,
  supportKey,
  origin,
  sleep,
}
try {
  const owner = await login('deepteam' + batch)
  const peer = await bootstrap('deeppartner' + batch, '未配置助理 ' + batch)
  const p = owner.p,
    q = peer.p
  report.build = await build(p)
  await log('BUILD', report.mode, report.revision, report.batch)
  await check(q, '未配置 Main Bot 的空间从工作概览进入配置与个人偏好', async () => {
    await click(q, '工作概览')
    await click(q, '设置 Main Bot')
    await at(q, 'settings')
    await settingsFor(q)
    assert.equal(await field(q, '私人助理来源').count(), 0)
    await shot(q, 'empty-assistant')
    return { project: peer.first.id, user: peer.id, mode: '尚未绑定' }
  })
  assert.deepEqual(await projects(p), [])
  const project = await runWith(p, '/projects', 'POST', {
    name: projectName,
    code: 'D' + batch.toUpperCase(),
  })
  report.project = project.id
  const base = '/projects/' + project.id
  const post = (path, body, id) => runWith(p, path, 'POST', body, id)
  const admin = fixture().users.owner
  let assistant, calc, auditor, standby
  await check(
    p,
    '隔离空间授权本机核算 Bot，撤除准备权限，成员独立验证已发布资源',
    async () => {
      await post(base + '/members', { members: [{ userId: admin, role: 'ADMIN' }] })
      try {
        assistant = await attachAgent(project, 'cimi', '私人助理')
        calc = await attachAgent(project, 'invoices', botName)
        auditor = await attachAgent(project, 'auditline', partnerName)
        standby = await attachAgent(project, 'alternate', '临时年审助理')
      } finally {
        await runWith(p, base + '/members/' + admin, 'DELETE')
      }
      const invite = await post(base + '/invitations', { userId: peer.id, role: 'MEMBER' })
      await runWith(q, '/project-invitations/' + invite.id + ':accept')
      const members = await api(p, base + '/members')
      assert.ok(!members.some((x) => x.userId === admin))
      assert.ok(members.some((x) => x.userId === peer.id))
      const resource = {
        title: sourceTitle,
        type: '知识',
        category: '知识库',
        scope: '工作空间',
        bindings: [],
        source: '渠道年审',
        content: '按净订单口径核算门店退款，优惠券单列。',
        expiry: '',
        version: '1.0',
        status: '已发布',
      }
      await runWith(p, base + '/library/RESOURCE/' + batch, 'PUT', { revision: 0, content: resource })
      assert.ok(
        (await api(q, base + '/library')).some(
          (x) => x.key === batch && x.value.content.title === sourceTitle,
        ),
      )
      return {
        project: project.id,
        peer: peer.id,
        adminRemoved: true,
        agents: [assistant.id, calc.id, auditor.id, standby.id],
        resource: batch,
      }
    },
    true,
  )
  const support = await post('/teams', {
    projectId: project.id,
    clientKey: supportKey,
    name: supportName,
    description: '独立复核年度退货单据',
  })
  await post('/teams/' + support.id + '/members', {
    members: [
      { type: 'HUMAN', userId: peer.id },
      { type: 'AGENT', agentDefinitionId: auditor.id, displayName: partnerName, responsibility: '对账复核' },
    ],
  })
  const team = await post('/teams', {
    projectId: project.id,
    clientKey: key,
    name: teamName,
    description: '按渠道核对门店合同',
  })
  await post('/teams/' + team.id + '/members', {
    members: [
      { type: 'AGENT', agentDefinitionId: calc.id, displayName: botName, responsibility: '核算明细' },
    ],
  })
  const roster = () => api(p, '/teams/' + team.id + '/members')
  const channel = (await api(p, '/conversations?teamId=' + team.id + '&type=TEAM_CHANNEL')).find(
    (x) => x.defaultChannel,
  ).id
  const views = () => api(p, '/me/workbench/views?projectId=' + project.id)
  const saved = async (fn, label) => confirmRead(async () => fn(await views()), label)
  const room = async () => route(p, 'room/' + key)
  const savedRoom = async (fn) =>
    saved((v) => v.DIRECTORY?.content.rooms.filter((x) => x.id === key).find(fn), '团队配置')
  await reload(p)
  await reload(q)
  if (!(await summary(q).innerText()).includes(projectName)) {
    await summary(q).click()
    await click(q.locator('.team-switch'), projectName)
  }
  await summary(q).filter({ hasText: projectName }).waitFor()
  await summary(p).filter({ hasText: projectName }).waitFor()
  const disableStandby = async () => {
    await post(base + '/members', { members: [{ userId: admin, role: 'ADMIN' }] })
    try {
      const res = await serviceFetch('/api/v1/agents/' + standby.id + ':disable', 'me', { method: 'POST' })
      const value = await res.json()
      assert.equal(value.code, 'OK', value.message)
      assert.notEqual(value.data.status, 'ACTIVE')
    } finally {
      await runWith(p, base + '/members/' + admin, 'DELETE')
    }
    assert.ok(!(await api(p, base + '/members')).some((m) => m.userId === admin))
  }
  const ctx = {
    ...common,
    p,
    q,
    owner,
    peer,
    project,
    base,
    post,
    assistant,
    calc,
    auditor,
    standby,
    disableStandby,
    team,
    support,
    channel,
    roster,
    views,
    saved,
    room,
    savedRoom,
  }
  await (await import('./deep-chat-directory.mjs')).run(ctx)
  await (await import('./deep-chat-home.mjs')).run(ctx)
  await (await import('./deep-chat-messages.mjs')).run(ctx)
  await (await import('./deep-chat-access.mjs')).run(ctx)
  assert.equal(await revision(), report.revision)
  assert.equal(await build(p), report.build)
  assert.deepEqual(
    report.requests.filter((x) => x.status >= 400),
    [],
  )
  report.pass = report.errors.length === 0 && report.checks.every((x) => x.pass)
} catch (e) {
  report.fatal = e.message.slice(0, 640)
  await log('FATAL', report.fatal)
} finally {
  await browser.close()
  await compare()
  report.finishedAt = new Date().toISOString()
  await persist()
  await log(
    'RESULT',
    report.pass,
    report.checks.filter((x) => x.pass).length + '/' + report.checks.length,
    'new',
    report.coverage.new.length,
  )
  if (!report.pass) process.exitCode = 1
}
