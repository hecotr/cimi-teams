import assert from 'node:assert/strict'
import { createHash } from 'node:crypto'
import { readFile, writeFile } from 'node:fs/promises'
import { setTimeout as sleep } from 'node:timers/promises'
import { launch } from '../browser.mjs'
import { origin, results, api } from './session.mjs'
import { observe } from './observe.mjs'

assert.equal(origin, 'https://127.0.0.1:5444')
const batch = 'shift-' + Date.now().toString(36)
const browser = await launch()
const output = results + 'onboarding'
const report = { batch, origin, at: new Date().toISOString(), checks: [], errors: [], requests: [] }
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
  if (r.url().endsWith(':accept')) {
    assert.equal(r.status(), 200)
    return
  }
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
  assert.ok(['oncall', 'porter'].includes(role))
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
  const project = await action(p, 'POST', /\/projects$/, () => btn(p, '创建工作空间').click())
  assert.equal(project.name, name)
  await summary(p).filter({ hasText: name }).waitFor()
  return project
}
try {
  const leader = await login('oncall')
  const member = await login('porter')
  const p = leader.p,
    q = member.p
  assert.notEqual(leader.id, member.id)
  report.build = await build(p)
  const firstName = '门店轮班运营'
  let first = (await projects(p)).find((x) => x.name === firstName)
  if (!first)
    await check(p, 'PR01 首登无空间，拒绝空名并创建首个工作空间', async () => {
      assert.equal((await projects(p)).length, 0)
      await p.getByText('创建第一个工作空间').waitFor()
      const field = p.getByLabel('工作空间名称')
      await field.fill('   ')
      assert.ok(await btn(p, '创建工作空间').isDisabled())
      await p.screenshot({ path: output + '-first.png' })
      await field.fill(firstName)
      first = await create(p, firstName)
      assert.equal(first.ownerUserId, leader.id)
      const receipt = { at: report.at, build: report.build, first: first.id, owner: leader.id }
      await writeFile(output + '-first.json', JSON.stringify(receipt, null, 2) + '\n')
      return receipt
    })
  else {
    report.reusedFirst = { id: first.id, name: first.name }
    const initial = await readFile(output + '-first.json', 'utf8')
      .then(JSON.parse)
      .catch(() => null)
    if (initial?.first === first.id && initial.owner === leader.id) report.firstLogin = initial
  }
  assert.equal(first.ownerUserId, leader.id)
  await switchTo(p, firstName)
  const draft = '未提交的交接差异 ' + batch
  const secondName = '夜班交接 ' + batch
  let second
  await check(p, 'PR01 空间所有者从原空间复制第二空间，名称查重、预览与隔离', async () => {
    await home(p).fill(draft)
    await confirmRead(
      async () => JSON.stringify((await views(p, first.id)).DRAFTS).includes(draft),
      '原空间草稿',
    )
    const source = (await views(p, first.id)).WORKSPACE.content
    await summary(p).click()
    await btn(p, '管理或新建工作空间').click()
    await p.getByPlaceholder('搜索工作空间').waitFor()
    const row = p.locator('.adm-line').filter({ hasText: firstName })
    const copy = btn(row, '复制工作空间')
    const allowed = await copy.isVisible()
    report.copyVisible = allowed
    await p.screenshot({ path: output + '-workspaces.png' })
    assert.ok(allowed, '空间所有者应有复制自身工作空间的入口')
    await copy.click()
    const d = modal(p),
      field = d.getByLabel(/工作空间名称/)
    assert.ok((await field.inputValue()).includes(firstName))
    assert.equal(await d.getByLabel('工作空间规则').inputValue(), source.rules)
    assert.equal(Number(await d.getByLabel(/工作空间规划额度/).inputValue()), source.budget)
    await field.fill(firstName)
    assert.ok(await btn(d, '预览配置').isDisabled())
    await field.fill(secondName)
    await d.getByLabel('工作空间用途').fill('接收夜班轮值清单')
    await btn(d, '预览配置').click()
    assert.ok(!(await projects(p)).some((x) => x.name === secondName))
    await p.screenshot({ path: output + '-copy-preview.png' })
    assert.match(await d.innerText(), /重新绑定|重新添加|不复制|不携带|另行绑定|不会复制/)
    await btn(d, '返回编辑').click()
    assert.equal(await field.inputValue(), secondName)
    await btn(d, '预览配置').click()
    second = await action(p, 'POST', /\/projects$/, () => btn(d, '创建并进入').click())
    await summary(p).filter({ hasText: secondName }).waitFor()
    assert.notEqual(first.id, second.id)
    assert.equal(second.ownerUserId, leader.id)
    assert.equal(await home(p).inputValue(), '')
    const copyState = await confirmRead(async () => {
      const v = await views(p, second.id)
      return v.WORKSPACE && v
    }, '新空间持久化')
    assert.ok(!JSON.stringify(copyState).includes(draft))
    assert.equal(copyState.WORKSPACE.content.rules, source.rules)
    assert.equal(copyState.WORKSPACE.content.budget, source.budget)
    assert.equal(copyState.SESSIONS.content.sessions.length, 0)
    const copiedMembers = await api(p, '/projects/' + second.id + '/members')
    const copiedAgents = await api(p, '/agents?projectId=' + second.id)
    assert.deepEqual(
      copiedMembers.map((x) => x.userId),
      [leader.id],
    )
    assert.deepEqual(copiedAgents, [])
    return {
      second: second.id,
      method: '复制',
      retainedRules: true,
      retainedBudget: true,
      copiesPrivateDraft: false,
      copiedMembers: copiedMembers.length,
      copiedBots: copiedAgents.length,
    }
  })
  const base = '/projects/' + second.id
  const members = () => api(p, base + '/members')
  const inbox = async () => (await api(q, '/project-invitations')).filter((x) => x.projectId === second.id)
  const invite = async () => {
    await btn(p, '邀请成员').click()
    await modal(p).getByPlaceholder('输入唯一的姓名或工号').fill('porter')
    await modal(p).getByLabel('职责').fill('门店夜班交接')
    await modal(p).getByLabel('工作空间角色').selectOption('member')
    return action(p, 'POST', /\/invitations$/, () => btn(modal(p), '发送邀请').click())
  }
  await check(p, 'PR01 双空间草稿分离，切换及刷新后分别恢复', async () => {
    const next = '夜班差异仅本人 ' + batch
    await home(p).fill(next)
    await confirmRead(
      async () => JSON.stringify((await views(p, second.id)).DRAFTS).includes(next),
      '夜班草稿',
    )
    await switchTo(p, firstName)
    assert.equal(await home(p).inputValue(), draft)
    await switchTo(p, secondName)
    assert.equal(await home(p).inputValue(), next)
    await confirmRead(
      async () =>
        (await api(p, '/me/workbench/views')).PREFERENCES.content.teamId === second.externalRef.slice(3),
      '最近空间',
    )
    await refresh(p)
    assert.equal(await home(p).inputValue(), next)
    assert.ok(!JSON.stringify((await views(p, first.id)).DRAFTS).includes(next))
    return { first: first.id, second: second.id, restored: true }
  })
  await check(p, 'PR02 发送邀请、被邀请人可见、未同意前无权进入、撤回后收件箱消失', async () => {
    await go(p, 'settings')
    const item = await invite()
    assert.equal(item.userId, member.id)
    assert.ok((await inbox()).some((i) => i.id === item.id))
    assert.ok(!(await projects(q)).some((x) => x.id === second.id))
    const denied = await q.request.get(origin + '/api/v1' + base + '/members')
    assert.ok([403, 404].includes(denied.status()))
    await action(p, 'DELETE', /\/invitations\/[^/]+$/, () => btn(p, '撤回邀请').click())
    assert.equal((await inbox()).length, 0)
    assert.equal((await members()).length, 1)
    return { invitation: item.id, unaccepted: denied.status(), remaining: 0 }
  })
  await check(q, 'PR02 重新邀请、本人接受并进入，成员无权管理或读取发起者草稿', async () => {
    const item = await invite()
    await refresh(q)
    if (await q.locator('.identity').isVisible()) await q.locator('.identity').click()
    const entry = q
      .locator('.row.wrap')
      .filter({ hasText: secondName })
      .filter({ has: btn(q, '接受邀请') })
      .last()
    await entry.waitFor()
    await q.screenshot({ path: output + '-invitation.png' })
    await action(q, 'POST', /\/project-invitations\/[^/]+:accept$/, () => btn(entry, '接受邀请').click())
    await entry.waitFor({ state: 'hidden' })
    await q.waitForLoadState('domcontentloaded')
    await summary(q).waitFor()
    await switchTo(q, secondName)
    const roster = await members()
    assert.equal(roster.find((m) => m.userId === member.id).role, 'MEMBER')
    assert.equal(await home(q).inputValue(), '')
    assert.ok(!JSON.stringify(await views(q, second.id)).includes('夜班差异仅本人 ' + batch))
    await go(q, 'settings')
    assert.equal(await btn(q, '邀请成员').count(), 0)
    await refresh(p)
    return { invitation: item.id, role: 'MEMBER', count: roster.length }
  })
  const manage = () => btn(p, '管理 ' + member.name)
  await check(p, 'PR02 成员降为观察员后只读，权限恢复后重新可写', async () => {
    const role = async (value, expected) => {
      await manage().click()
      await modal(p).getByLabel('工作空间角色').selectOption(value)
      await action(p, 'PATCH', /\/members\/[^/]+$/, () => btn(modal(p), '保存').click())
      await confirmRead(
        async () => (await members()).find((x) => x.userId === member.id)?.role === expected,
        '成员角色',
      )
      await refresh(q)
      await switchTo(q, secondName)
    }
    await role('viewer', 'VIEWER')
    assert.ok(await home(q).isDisabled())
    await q.screenshot({ path: output + '-observer.png' })
    await role('member', 'MEMBER')
    assert.ok(await home(q).isEnabled())
    return { roles: ['MEMBER', 'VIEWER', 'MEMBER'] }
  })
  await check(p, 'PR02 所有权交接，原所有者降为管理员，新所有者接管', async () => {
    await manage().click()
    await btn(modal(p), '转移所有权').click()
    const r = await action(p, 'POST', /:transfer-owner$/, () => btn(modal(p), '确认转移').click())
    assert.equal(r.ownerUserId, member.id)
    const roster = await members()
    assert.equal(roster.find((m) => m.userId === leader.id).role, 'ADMIN')
    assert.equal(roster.find((m) => m.userId === member.id).role, 'OWNER')
    await refresh(q)
    await switchTo(q, secondName)
    await go(q, 'settings')
    await btn(q, '管理 ' + leader.name).waitFor()
    await q.screenshot({ path: output + '-handover.png' })
    return { project: r.id, from: leader.id, to: member.id }
  })
  const lifecycle = async (trigger, ok, endpoint, state) => {
    await btn(q, trigger).click()
    const d = modal(q)
    if (state === 'DISABLED') assert.ok((await d.innerText()).includes('项在途工作'))
    const changed = await action(q, 'POST', new RegExp(base + ':' + endpoint + '$'), () => btn(d, ok).click())
    assert.equal(changed.status, state)
    const saved = (await projects(q)).find((x) => x.id === second.id)
    assert.equal(saved.status, state)
    return { status: changed.status, version: changed.version }
  }
  await check(q, 'PR02 停用与重新启用，跨账号只读，保留原草稿', async () => {
    const disabled = await lifecycle('停用工作空间', '停用工作空间', 'disable', 'DISABLED')
    await refresh(p)
    await switchTo(p, secondName)
    assert.ok(await home(p).isDisabled())
    await p.screenshot({ path: output + '-disabled.png' })
    const active = await lifecycle('启用工作空间', '重新启用', 'enable', 'ACTIVE')
    await refresh(p)
    await switchTo(p, secondName)
    assert.ok(await home(p).isEnabled())
    assert.equal(await home(p).inputValue(), '夜班差异仅本人 ' + batch)
    return { disabled, active }
  })
  await check(q, 'PR02 归档后移出普通入口，归档页恢复后仍保持所有权', async () => {
    await lifecycle('停用工作空间', '停用工作空间', 'disable', 'DISABLED')
    const archived = await lifecycle('归档', '归档工作空间', 'archive', 'ARCHIVED')
    await summary(q).click()
    assert.equal(await btn(q.locator('.team-switch'), secondName).count(), 0)
    await btn(q, '管理或新建工作空间').click()
    await btn(q, '已归档').click()
    const row = q.locator('.adm-line').filter({ hasText: secondName })
    await row.waitFor()
    await q.screenshot({ path: output + '-archived.png' })
    await btn(row, '启用').click()
    const r = await action(q, 'POST', /:unarchive$/, () => btn(modal(q), '启用').click())
    const saved = await confirmRead(
      async () => (await projects(q)).find((x) => x.id === second.id && x.status === 'ACTIVE'),
      '解除归档',
    )
    assert.equal(saved.ownerUserId, member.id)
    await refresh(q)
    await switchTo(q, secondName)
    assert.ok(await home(q).isEnabled())
    return { archived, restored: r.status, final: saved.status }
  })
  await check(q, 'PR02 所有者移除前任管理员，恢复空间后已撤销资格不会复活', async () => {
    await go(q, 'settings')
    await btn(q, '管理 ' + leader.name).click()
    await btn(modal(q), '移除并交接').click()
    const impact = await modal(q).innerText()
    assert.ok(impact.includes('项在途工作') && impact.includes('项授权'))
    await q.screenshot({ path: output + '-remove-impact.png' })
    await btn(modal(q), '确认交接并移除').click()
    await action(q, 'DELETE', new RegExp('/members/' + leader.id + '$'), () =>
      btn(modal(q), '移除成员').click(),
    )
    const denied = async () => {
      assert.ok(!(await projects(p)).some((x) => x.id === second.id))
      const r = await p.request.get(origin + '/api/v1' + base + '/members')
      assert.ok([403, 404].includes(r.status()))
      return r.status()
    }
    const before = await denied()
    await lifecycle('停用工作空间', '停用工作空间', 'disable', 'DISABLED')
    await lifecycle('启用工作空间', '重新启用', 'enable', 'ACTIVE')
    const after = await denied()
    await refresh(p)
    await switchTo(p, firstName)
    assert.equal(await home(p).inputValue(), draft)
    const remaining = await api(q, base + '/members')
    assert.deepEqual(
      remaining.map((m) => m.userId),
      [member.id],
    )
    return { before, after, retainedOwner: member.id }
  })
  await check(q, 'PR02 从身份页退出，原浏览器后续不再访问工作区', async () => {
    await q.locator('.identity').click()
    const [res] = await Promise.all([
      q.waitForResponse((r) => r.url() === origin + '/auth/logout'),
      btn(modal(q), '退出登录').click(),
    ])
    assert.ok(res.ok())
    await q.getByLabel('账号', { exact: true }).waitFor()
    const removed = await q.request.get(origin + '/api/v1/me', { maxRedirects: 0 })
    assert.equal(removed.status(), 401)
    return { logout: res.status(), subsequent: removed.status() }
  })
  report.lastBuild = await build(p)
  assert.equal(report.build, report.lastBuild)
} finally {
  await browser.close()
  report.finished = new Date().toISOString()
  if (process.env.CIMI_TRACE) {
    const events = (await readFile(results + 'observations/onboarding.jsonl', 'utf8'))
      .trim()
      .split('\n')
      .filter(Boolean)
      .map((x) => JSON.parse(x))
    if (report.firstLogin) {
      const creation = events.find(
        (event) =>
          event.at >= report.firstLogin.at &&
          event.role === 'oncall' &&
          event.method === 'POST' &&
          event.pathname === '/api/v1/projects',
      )
      if (creation && creation.at < report.at && creation.status === 200) {
        report.firstLogin.receipt = creation
        report.firstLogin.controls = events
          .filter(
            (event) =>
              event.role === 'oncall' &&
              event.at >= report.firstLogin.at &&
              event.at <= creation.at &&
              event.id,
          )
          .map((event) => event.id)
      }
    }
    for (const row of report.checks)
      row.controls = [
        ...new Set(
          events.filter((x) => x.at >= row.started && x.at <= row.finished && x.id).map((x) => x.id),
        ),
      ]
  }
  report.passed = report.checks.filter((row) => row.pass).length
  report.total = report.checks.length
  report.failed = report.checks.filter((row) => !row.pass).map((row) => row.name)
  if (report.errors.length) process.exitCode = 1
  await persist()
  console.log('RESULT', report.passed, report.checks.length, report.errors)
}
