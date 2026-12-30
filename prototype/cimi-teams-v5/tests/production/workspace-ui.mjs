import assert from 'node:assert/strict'
import { createHash } from 'node:crypto'
import { execFileSync } from 'node:child_process'
import { fileURLToPath } from 'node:url'
import { readFile, writeFile, rename } from 'node:fs/promises'
import { setTimeout as sleep } from 'node:timers/promises'
import { launch } from '../browser.mjs'
import { origin, results, api } from './session.mjs'
import { observe } from './observe.mjs'

assert.equal(origin, 'https://127.0.0.1:5444')
assert.equal(process.env.CIMI_URL, origin)
assert.equal(process.env.CIMI_TRACE, '1')
const batch = Date.now().toString(36)
const trace = results + 'observations/workspace-ui.jsonl'
await rename(trace, results + 'workspace-ui-before-' + batch + '.jsonl').catch((error) => {
  if (error.code !== 'ENOENT') throw error
})
const browser = await launch()
const output = results + 'workspace-ui'
const report = {
  pass: false,
  batch,
  origin,
  at: new Date().toISOString(),
  checks: [],
  errors: [],
  requests: [],
}
const persist = () => writeFile(output + '.json', JSON.stringify(report, null, 2) + '\n')
const btn = (p, name) => p.getByRole('button', { name, exact: true })
const modal = (p) => p.locator('dialog[open]').last()
const home = (p) => p.getByLabel('输入工作内容')
const summary = (p) => p.locator('.team-switch summary')
const views = (p, id) => api(p, '/me/workbench/views?projectId=' + id)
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
async function check(page, name, fn) {
  const row = { name, started: new Date().toISOString() }
  report.checks.push(row)
  console.log('CHECK', name)
  try {
    row.evidence = await fn()
    row.pass = true
    console.log('PASS', name)
  } catch (e) {
    row.error = e.message.slice(0, 460)
    row.pass = false
    await page.screenshot({ path: output + '-failed-' + report.checks.length + '.png' }).catch(() => {})
    throw e
  } finally {
    row.finished = new Date().toISOString()
    await persist()
  }
}
async function login(role) {
  assert.ok(['workspaceqa' + batch, 'observerqa' + batch].includes(role))
  const script = fileURLToPath(new URL('../../../../scripts/production/account.sh', import.meta.url))
  execFileSync(
    'bash',
    [
      script,
      'acceptance',
      'add',
      role,
      role.startsWith('workspace') ? '陈列主管 ' + batch : '空间观察员 ' + batch,
    ],
    { stdio: 'ignore' },
  )
  const p = await browser.newPage({ viewport: { width: 1440, height: 940 }, ignoreHTTPSErrors: true })
  await observe(p, role, results)
  p.setDefaultTimeout(6500)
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
  assert.equal(data.username, role)
  assert.deepEqual(data.roles, ['USER'])
  await p.locator('.main-area,.start-workbench').waitFor()
  return { p, id: data.id, name: data.displayName }
}
async function go(p, route) {
  await p.goto(origin + '/#/' + route)
  await p.locator('.main-area').waitFor()
}
async function refresh(p) {
  await p.reload()
  await p.locator('.main-area,.start-workbench').waitFor()
}
async function switchTo(p, name) {
  if ((await summary(p).innerText()).trim() !== name) {
    await summary(p).click()
    await btn(p.locator('.team-switch'), name).click()
  }
  await summary(p).filter({ hasText: name }).waitFor()
  await go(p, 'home')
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

const settings = async (p) => {
  await btn(p.locator('.rail-bottom'), '设置').click()
  await btn(p, '编辑设置').waitFor()
}
const directory = async (p) => {
  await summary(p).click()
  await btn(p, '管理或新建工作空间').click()
  await p.getByPlaceholder('搜索工作空间').waitFor()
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
let p
try {
  const start = '门店筹备 ' + batch
  const renamed = '陈列复核 ' + batch
  const description = '记录门店陈列位置、现场照片与交接进度'
  const rules = '按区域复核库存，线下确认后登记交接人。'
  const shared = '北区门店盘点手册'
  const lead = await bootstrap('workspaceqa' + batch, start)
  p = lead.p
  const first = lead.first
  report.build = await build(p)
  report.first = { name: start, id: first.id, user: lead.id, account: 'workspaceqa' + batch }
  const state = async (id) => (await views(p, id)).WORKSPACE?.content
  const saved = (id, fn) =>
    confirmRead(async () => {
      const w = await state(id)
      return w && fn(w) && w
    }, '配置回读 ' + id)
  const preferences = async () => (await api(p, '/me/workbench/views')).PREFERENCES.content
  const row = (name) => p.locator('.adm-line').filter({ hasText: name })
  const edit = async () => {
    await btn(p, '编辑设置').click()
    await modal(p).getByLabel('工作空间用途').waitFor()
    return modal(p)
  }
  await check(p, '首次登录创建空白空间，验证实际所有者、空目录和默认权限', async () => {
    const w = await saved(first.id, (w) => w.name === start)
    const roster = await api(p, '/projects/' + first.id + '/members')
    assert.deepEqual(
      roster.map((x) => x.userId),
      [lead.id],
    )
    assert.equal(roster[0].role, 'OWNER')
    assert.equal(w.defaultAuth, 'A1')
    assert.equal(w.groupAccess, '工作空间成员')
    assert.deepEqual(await api(p, '/agents?projectId=' + first.id), [])
    await settings(p)
    const filter = p.getByPlaceholder('搜索设置')
    await filter.fill('不存在的条目' + batch)
    await p.getByText('没有匹配的设置').waitFor()
    await filter.fill('消息')
    await btn(p.locator('.adm-nav'), '个人偏好').click()
    await btn(p, '返回设置').click()
    await btn(p, '编辑设置').waitFor()
    return { id: first.id, owner: lead.id, defaultAuth: w.defaultAuth, access: w.groupAccess }
  })
  await check(p, '编辑设置禁止空名称，取消丢弃确认可继续修改，放弃后版本不变', async () => {
    const d = await edit()
    await d.getByLabel(/工作空间名称/).fill(' ')
    assert.ok(await btn(d, '保存').isDisabled())
    await d.getByLabel(/工作空间名称/).fill('放弃修改 ' + batch)
    await btn(d, '取消').click()
    await btn(modal(p), '取消').click()
    assert.equal(await d.getByLabel(/工作空间名称/).inputValue(), '放弃修改 ' + batch)
    await btn(d, '取消').click()
    await btn(modal(p), '放弃修改').click()
    await modal(p).waitFor({ state: 'hidden' })
    const record = (await projects(p)).find((x) => x.id === first.id)
    assert.equal(record.name, start)
    assert.equal(record.version, first.version)
    return { version: record.version, name: record.name }
  })
  await check(p, '重命名、修改用途与规则、设置默认权限和共享资料，确认前后核对两类服务记录', async () => {
    const d = await edit()
    await d.getByLabel(/工作空间名称/).fill(renamed)
    await d.getByLabel('工作空间用途').fill(description)
    await d.getByLabel('工作空间规则').fill(rules)
    await d.getByLabel('默认权限').selectOption('A0')
    await d.getByLabel('共享资料').fill(shared)
    await d.getByLabel('工作空间可见范围').selectOption('组织内可申请')
    await btn(d, '保存').click()
    await btn(modal(p), '保存变更').waitFor()
    assert.ok((await modal(p).innerText()).includes('组织内可申请'))
    await p.screenshot({ path: output + '-permissions.png' })
    await btn(modal(p), '取消').click()
    assert.equal((await state(first.id)).defaultAuth, 'A1')
    assert.equal((await projects(p)).find((x) => x.id === first.id).name, start)
    await btn(d, '保存').click()
    const changed = await action(p, 'PATCH', new RegExp('/projects/' + first.id + '$'), () =>
      btn(modal(p), '保存变更').click(),
    )
    assert.equal(changed.name, renamed)
    assert.equal(changed.description, description)
    assert.ok(changed.version > first.version)
    const w = await saved(first.id, (w) => w.defaultAuth === 'A0' && w.groupAccess === '组织内可申请')
    assert.equal(w.shared, shared)
    assert.equal(w.rules, rules)
    await refresh(p)
    const table = await p.locator('.adm-spec').first().innerText()
    for (const expected of [shared, rules, 'A0', '仅建议', '组织内可申请'])
      assert.ok(table.includes(expected), expected)
    assert.ok((await summary(p).innerText()).includes(renamed))
    await p.screenshot({ path: output + '-settings.png' })
    return {
      projectVersion: changed.version,
      scope: w.groupAccess,
      defaultAuth: w.defaultAuth,
      shared: w.shared,
      rules: w.rules,
    }
  })
  await check(p, '从设置中的工作空间资源进入各自页面，返回时保留空间范围', async () => {
    const navigated = []
    for (const [label, route] of [
      ['专业 Bot', 'bots'],
      ['Teams', 'teams'],
      ['共享资产', 'assets'],
      ['预算与消耗', 'monitor'],
    ]) {
      await p.locator('.adm-links button').filter({ hasText: label }).click()
      await p.waitForURL(new RegExp('#/' + route))
      assert.ok((await summary(p).innerText()).includes(renamed))
      navigated.push(route)
      await settings(p)
    }
    await btn(p.locator('.adm-stack').first(), '个人偏好').click()
    await btn(p, '返回设置').click()
    await btn(p, '工作空间管理').click()
    return { navigated }
  })
  const secondName = '分区盘点 ' + batch
  let second
  await check(p, '创建预览校验预算和重名，保存草稿后可恢复，确认前不存在正式工作空间', async () => {
    await btn(p, '创建工作空间').click()
    const d = modal(p),
      name = d.getByLabel(/工作空间名称/),
      budget = d.getByLabel(/工作空间规划额度/)
    await name.fill(renamed)
    assert.ok(await btn(d, '预览配置').isDisabled())
    await name.fill(secondName)
    await d.getByLabel('工作空间用途').fill('分区盘点与异议处理')
    assert.equal(await d.getByLabel('初始配置').inputValue(), '')
    assert.ok(await d.getByLabel('私人助理').isDisabled())
    await d.getByLabel('工作空间规则').fill('分区复核，按时上报')
    await d.getByLabel('默认权限').selectOption('A0')
    await budget.fill('0')
    assert.ok(await btn(d, '预览配置').isDisabled())
    await budget.fill('400.5')
    assert.ok(await btn(d, '预览配置').isDisabled())
    await budget.fill('465')
    await btn(d, '预览配置').click()
    await btn(d, '返回编辑').click()
    assert.equal(await budget.inputValue(), '465')
    await btn(d, '预览配置').click()
    await btn(d, '存为草稿').click()
    const draft = await confirmRead(
      async () => (await preferences()).drafts?.find((x) => x.name === secondName),
      '用户草稿',
    )
    assert.equal(draft.status, '草稿')
    assert.equal(draft.budget, 465)
    assert.equal((await projects(p)).length, 1)
    await refresh(p)
    await row(secondName).waitFor()
    await p.screenshot({ path: output + '-draft.png' })
    return { draft: draft.id, budget: draft.budget, liveProjects: 1 }
  })
  await check(p, '继续编辑草稿、正式创建，清理草稿并回读权限、预算和工作规则', async () => {
    await btn(row(secondName), '继续编辑').click()
    const d = modal(p)
    assert.equal(await d.getByLabel('默认权限').inputValue(), 'A0')
    assert.equal(await d.getByLabel(/工作空间规划额度/).inputValue(), '465')
    await d.getByLabel('工作空间用途').fill('夜间分区交接及异常记录')
    await btn(d, '预览配置').click()
    second = await action(p, 'POST', /\/projects$/, () => btn(d, '创建并进入').click())
    assert.equal(second.ownerUserId, lead.id)
    await summary(p).filter({ hasText: secondName }).waitFor()
    const w = await saved(second.id, (w) => w.name === secondName)
    assert.equal(w.budget, 465)
    assert.equal(w.defaultAuth, 'A0')
    assert.equal(w.rules, '分区复核，按时上报')
    assert.equal(w.groupAccess, '工作空间成员')
    await confirmRead(
      async () => !(await preferences()).drafts.some((x) => x.name === secondName),
      '草稿已移除',
    )
    assert.equal((await projects(p)).length, 2)
    return { id: second.id, budget: w.budget, defaultAuth: w.defaultAuth, drafts: 0 }
  })
  await check(p, '搜索无匹配时显示空态，收藏置顶、刷新保留、取消收藏后恢复', async () => {
    await directory(p)
    const filter = p.getByPlaceholder('搜索工作空间')
    await filter.fill('查无名称 ' + batch)
    await p.getByText('没有匹配的记录').waitFor()
    await filter.fill('夜间分区')
    assert.equal(await p.locator('.adm-line').count(), 1)
    await btn(row(secondName), '收藏工作空间').click()
    await saved(second.id, (w) => w.starred)
    await refresh(p)
    assert.ok((await p.locator('.adm-line').first().innerText()).includes(secondName))
    await p.screenshot({ path: output + '-favorite.png' })
    await btn(row(secondName), '取消收藏').click()
    await saved(second.id, (w) => w.starred === false)
    await btn(row(renamed), '进入').click()
    await summary(p).filter({ hasText: renamed }).waitFor()
    await directory(p)
    await btn(row(renamed), '管理').click()
    await btn(p, '编辑设置').waitFor()
    return { first: renamed, second: secondName, starredAfterCancel: false }
  })
  await check(p, '个人偏好跟随账号，工作空间的显示规则独立保留', async () => {
    await btn(p.locator('.adm-nav'), '个人偏好').click()
    const greeting = '核查' + batch
    await p.getByLabel('工作台称呼').fill(greeting)
    await p.getByLabel('紧凑导航').check()
    await p.getByLabel('我的消息也显示在左侧').check()
    await p.getByLabel(/使用 Ctrl/).check()
    await p.getByLabel('桌面右侧详情').selectOption('收起')
    await confirmRead(async () => {
      const prefs = (await preferences()).preferences?.me
      return prefs?.panel === '收起' && prefs.dense && prefs.ctrl && prefs.left && prefs.name === greeting
    }, '个人偏好')
    await switchTo(p, secondName)
    await p.locator('h1').filter({ hasText: greeting }).waitFor()
    await settings(p)
    await btn(p.locator('.adm-nav'), '个人偏好').click()
    assert.equal(await p.getByLabel('桌面右侧详情').inputValue(), '收起')
    await btn(p, '恢复默认偏好').click()
    await confirmRead(async () => !(await preferences()).preferences?.me, '恢复默认')
    await refresh(p)
    assert.equal(await p.getByLabel('工作台称呼').inputValue(), '')
    assert.ok(!(await p.getByLabel('紧凑导航').isChecked()))
    await switchTo(p, renamed)
    await settings(p)
    return { retainedAcrossProjects: true, reset: true }
  })
  await check(p, '组织共享和归档筛选，私有空间不出现在共享列表', async () => {
    await btn(p, '工作空间管理').click()
    await btn(p, '组织共享').click()
    const search = p.getByPlaceholder('搜索工作空间')
    await search.fill(secondName)
    await p.getByText('没有匹配的记录').waitFor()
    await btn(p, '已归档').click()
    await p.getByText('没有匹配的记录').waitFor()
    await btn(p, '我的工作空间').click()
    await row(secondName).waitFor()
    await search.fill('')
    assert.equal(await p.locator('.adm-line').count(), 2)
    await btn(row(renamed), '管理').click()
    return { ownProjects: 2, privateInShared: false }
  })
  const observer = await bootstrap('observerqa' + batch, '观察办公室 ' + batch)
  const q = observer.p
  assert.notEqual(lead.id, observer.id)
  report.observer = { account: 'observerqa' + batch, project: observer.first.id }
  const discover = async () => {
    await refresh(q)
    await directory(q)
    await btn(q, '组织共享').click()
    await q.getByPlaceholder('搜索工作空间').fill(renamed)
    return q.locator('.adm-line').filter({ hasText: renamed })
  }
  await check(q, '独立账号的我的工作空间只含本人项目，私有空间不显示在组织共享', async () => {
    const list = await projects(q)
    assert.deepEqual(
      list.map((x) => x.id),
      [observer.first.id],
    )
    const own = await api(q, '/projects/' + observer.first.id + '/members')
    assert.deepEqual(
      own.map((x) => x.userId),
      [observer.id],
    )
    await directory(q)
    await btn(q, '组织共享').click()
    await q.getByPlaceholder('搜索工作空间').fill(secondName)
    assert.equal(await q.locator('.adm-line').count(), 0)
    return { visibleProjects: list.length, privateProjectVisible: false }
  })
  const showShared = async () => {
    const ownerSelection = (await state(first.id)).groupAccess
    const visible = await discover()
    await visible
      .first()
      .waitFor({ timeout: 4000 })
      .catch((error) => {
        if (error.name !== 'TimeoutError') throw error
      })
    const count = await visible.count()
    report.sharedDiscovery = { ownerSelection, nonMemberRows: count, requestedAccess: false }
    await q.screenshot({ path: output + '-shared.png' })
    assert.equal(ownerSelection, '组织内可申请')
    assert.equal(count, 1, '空间所有者已经保存组织内可申请，独立账号在组织共享检索不到此空间')
    assert.ok(!(await visible.innerText()).includes(shared), '目录不得泄露共享资料内容')
    return report.sharedDiscovery
  }
  // Always close visibility again, including when the observer could not discover it.
  await check(q, '组织内可申请应让独立非成员在组织共享找到指定空间', showShared).catch((error) =>
    console.log('FAIL', error.message.split('\n')[0]),
  )
  await check(p, '可见范围与默认权限恢复为仅工作空间成员和已授权只读，刷新后持久化', async () => {
    const d = await edit()
    await d.getByLabel('工作空间可见范围').selectOption('工作空间成员')
    await d.getByLabel('默认权限').selectOption('A1')
    await btn(d, '保存').click()
    await btn(modal(p), '保存变更').click()
    const w = await saved(first.id, (w) => w.defaultAuth === 'A1' && w.groupAccess === '工作空间成员')
    await refresh(p)
    const spec = await p.locator('.adm-spec').first().innerText()
    assert.ok(spec.includes('已授权只读') && spec.includes('工作空间成员'))
    assert.equal(await (await discover()).count(), 0)
    return { scope: w.groupAccess, defaultAuth: w.defaultAuth }
  })
  report.lastBuild = await build(p)
  assert.equal(report.build, report.lastBuild)
  report.pass =
    report.checks.every((x) => x.pass) &&
    report.errors.length === 0 &&
    report.requests.every((r) => r.status >= 200 && r.status < 300)
} finally {
  await browser.close()
  report.finished = new Date().toISOString()
  const events = (await readFile(trace, 'utf8').catch(() => ''))
    .trim()
    .split('\n')
    .filter(Boolean)
    .map(JSON.parse)
  report.controls = [...new Set(events.map((x) => x.id).filter(Boolean))]
  for (const row of report.checks)
    row.controls = [
      ...new Set(events.filter((e) => e.at >= row.started && e.at <= row.finished && e.id).map((e) => e.id)),
    ]
  report.failed = report.checks.filter((x) => !x.pass).map((x) => x.name)
  report.passed = report.checks.filter((x) => x.pass).length
  report.total = report.checks.length
  if (!report.pass) process.exitCode = 1
  await persist()
  console.log('RESULT', report.passed, report.total, report.errors)
}
