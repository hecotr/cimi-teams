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
const archive = results + 'archive/sharing-' + batch
const trace = results + 'observations/sharing.jsonl'
const output = results + 'sharing'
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
const modal = (p) => p.getByRole('dialog').last()
const summary = (p) => p.locator('.team-switch summary')
const name = '联合交付复核 ' + batch
const description = '跨组核对发货批次和到店差异'
const privateNote = '仅成员可见的复核清单 ' + batch
const build = async (p) =>
  createHash('sha256')
    .update(await (await p.request.get(origin + '/')).body())
    .digest('hex')
const shot = async (p, label) => {
  const file = 'sharing-' + label + '.png'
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
  const account = 'sharing' + role + batch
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
  p.setDefaultTimeout(8500)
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
  await p.getByLabel('工作空间名称').fill(firstName)
  const first = await action(p, 'POST', '/projects', () => btn(p, '创建工作空间').click())
  assert.equal(first.name, firstName)
  assert.equal(first.ownerUserId, user.id)
  await summary(p).filter({ hasText: firstName }).waitFor()
  report.accounts[role] = { account, id: user.id, project: first.id }
  return { p, id: user.id, displayName: user.displayName, first }
}
async function refresh(p) {
  await p.reload()
  await summary(p).waitFor()
}
async function settings(p) {
  await refresh(p)
  await summary(p).filter({ hasText: name }).waitFor()
  await btn(p.locator('.rail-bottom'), '设置').click()
  await p.locator('.adm-spec').first().waitFor()
}
async function catalog(p, visible) {
  await refresh(p)
  await summary(p).click()
  await btn(p, '管理或新建工作空间').click()
  await btn(p, '组织共享').click()
  await p.getByPlaceholder('搜索工作空间').fill(name)
  const row = p.locator('.adm-line').filter({ hasText: name })
  if (!visible) {
    await p.getByText('没有匹配的记录', { exact: true }).waitFor()
    assert.equal(await row.count(), 0)
    return
  }
  await row.waitFor()
  assert.equal(await row.count(), 1)
  assert.ok((await row.innerText()).includes(description))
  assert.ok(!(await row.innerText()).includes(privateNote))
  assert.equal(await btn(row, '进入').count(), 0)
  assert.equal(await btn(row, '管理').count(), 0)
  return row
}
let owner, applicant, stranger, project, base
const directory = async (p) => (await api(p, '/shared-projects')).filter((x) => x.id === project)
const roster = (p) => api(p, base + '/members')
const inbox = async (p) => (await api(p, '/project-invitations')).filter((x) => x.projectId === project)
const pending = () => api(owner.p, base + '/join-requests')
const sent = () => api(owner.p, base + '/invitations')
async function listed(p, requested) {
  const rows = await directory(p)
  assert.deepEqual(rows, [{ id: project, name, description, requested }])
  return rows[0]
}
async function denied(p, path) {
  const response = await p.request.get(origin + '/api/v1' + path)
  assert.ok([403, 404].includes(response.status()), path + ' HTTP ' + response.status())
  const data = await response.json()
  assert.notEqual(data.code, 'OK')
  assert.ok(!data.data)
  return response.status()
}
async function nonMember(actor) {
  const { p, id } = actor
  assert.deepEqual(
    (await api(p, '/projects')).map((x) => x.id),
    [actor.first.id],
  )
  const members = await roster(owner.p)
  assert.ok(!members.some((m) => m.userId === id))
  assert.equal(members.find((m) => m.userId === owner.id).role, 'OWNER')
  const permissions = {}
  for (const path of ['', '/members', '/library', '/join-requests'])
    permissions[path || 'project'] = await denied(p, base + path)
  return { permissions, members: members.length }
}
async function admitted() {
  const p = applicant.p
  const scope = (await api(p, '/projects')).find((x) => x.id === project)
  assert.equal(scope?.myRole, 'MEMBER')
  assert.equal((await api(p, base)).myRole, 'MEMBER')
  const members = await roster(p)
  assert.equal(members.length, 2)
  const member = members.find((m) => m.userId === applicant.id)
  assert.equal(member.role, 'MEMBER')
  assert.ok(member.joinedAt)
  assert.equal(members.find((m) => m.userId === owner.id).role, 'OWNER')
  assert.deepEqual(await roster(owner.p), members)
  assert.deepEqual(await directory(p), [])
  assert.deepEqual(await inbox(p), [])
  assert.deepEqual(await sent(), [])
  assert.deepEqual(await pending(), [])
  assert.ok(Array.isArray(await api(p, base + '/library')))
  return {
    role: member.role,
    joinedAt: member.joinedAt,
    count: members.length,
    requests: await denied(p, base + '/join-requests'),
    invitations: await denied(p, base + '/invitations'),
  }
}
async function visibility(enabled) {
  const p = owner.p
  const scope = enabled ? '组织内可申请' : '工作空间成员'
  await settings(p)
  const before = await api(p, base)
  assert.equal(before.discoverable, !enabled)
  await btn(p, '编辑设置').click()
  const form = modal(p)
  if (enabled) {
    await form.getByLabel('工作空间用途').fill(description)
    await form.getByLabel('共享资料').fill(privateNote)
  }
  const select = form.getByLabel('工作空间可见范围')
  await select.focus()
  const keyboard = await p.context().newCDPSession(p)
  await keyboard.send('Input.dispatchKeyEvent', {
    type: 'char',
    key: scope[0],
    text: scope[0],
    unmodifiedText: scope[0],
  })
  await select.press('Tab')
  await keyboard.detach()
  assert.equal(await select.inputValue(), scope)
  await btn(form, '保存').click()
  await btn(modal(p), '保存变更').waitFor()
  assert.ok((await modal(p).innerText()).includes(scope))
  await btn(modal(p), '取消').click()
  assert.equal((await api(p, base)).version, before.version)
  await btn(form, '保存').click()
  const updated = await action(p, 'PATCH', base, () => btn(modal(p), '保存变更').click())
  assert.equal(updated.discoverable, enabled)
  assert.ok(updated.version > before.version)
  assert.equal(updated.description, description)
  const saved = await api(p, base)
  assert.equal(saved.version, updated.version)
  assert.equal(saved.discoverable, enabled)
  for (let i = 0; i < 40; i++) {
    const view = (await api(p, '/me/workbench/views?projectId=' + project)).WORKSPACE?.content
    if (view?.groupAccess === scope && view.shared === privateNote) break
    if (i === 39) throw Error('工作空间设置回读失败 ' + scope)
    await sleep(150)
  }
  await refresh(p)
  await p.locator('.adm-spec').first().filter({ hasText: scope }).waitFor()
  await shot(p, enabled ? 'discoverable' : 'private')
  return { discoverable: saved.discoverable, version: saved.version }
}
async function apply() {
  const p = applicant.p
  const row = await catalog(p, true)
  await listed(p, false)
  await action(p, 'GET', '/shared-projects', () => btn(p, '刷新目录').click())
  await btn(row, '申请访问').click()
  await btn(modal(p), '提交申请').waitFor()
  await btn(modal(p), '取消').click()
  assert.deepEqual(await pending(), [])
  await listed(p, false)
  await btn(row, '申请访问').click()
  await action(p, 'POST', '/shared-projects/' + project + '/requests', () =>
    btn(modal(p), '提交申请').click(),
  )
  await btn(row, '已申请').waitFor()
  assert.ok(await btn(row, '已申请').isDisabled())
  await listed(p, true)
  const savedRow = await catalog(p, true)
  assert.ok(await btn(savedRow, '已申请').isDisabled())
  assert.deepEqual(await inbox(p), [])
  const requests = await pending()
  assert.equal(requests.length, 1)
  assert.equal(requests[0].userId, applicant.id)
  assert.equal(requests[0].displayName, applicant.displayName)
  assert.ok(requests[0].id)
  await shot(p, 'requested')
  return { request: requests[0].id, ...(await nonMember(applicant)) }
}
async function decide(id, approve) {
  const p = owner.p
  await settings(p)
  await p.getByText('加入申请', { exact: false }).first().waitFor()
  const label = approve ? '同意并邀请' : '拒绝申请'
  const confirm = approve ? '确认邀请' : '确认拒绝'
  await btn(p, label).waitFor()
  await action(p, 'GET', base + '/join-requests', () => btn(p, '刷新申请').click())
  const row = p
    .locator('.adm-line')
    .filter({ hasText: applicant.displayName })
    .filter({ has: btn(p, label) })
  await row.waitFor()
  assert.ok((await row.innerText()).includes(applicant.id))
  await btn(p, label).click()
  await btn(modal(p), confirm).waitFor()
  await shot(p, approve ? 'approve' : 'decline')
  await btn(modal(p), '取消').click()
  assert.deepEqual(
    (await pending()).map((x) => x.id),
    [id],
  )
  assert.deepEqual(await sent(), [])
  await btn(p, label).click()
  await action(p, 'POST', base + '/join-requests/' + id + (approve ? ':approve' : ':decline'), () =>
    btn(modal(p), confirm).click(),
  )
  await p.getByText('暂无待处理的申请', { exact: true }).waitFor()
  assert.deepEqual(await pending(), [])
}
let declined, approved, invite
try {
  await check(null, '创建三个独立普通账号，每人拥有自己的首个私有空间', async () => {
    owner = await bootstrap('owner', '交付负责人', name)
    project = owner.first.id
    base = '/projects/' + project
    report.build = await build(owner.p)
    applicant = await bootstrap('candidate', '门店复核员', '复核台账 ' + batch)
    stranger = await bootstrap('visitor', '独立观察员', '其他业务 ' + batch)
    assert.equal(new Set([owner.id, applicant.id, stranger.id]).size, 3)
    assert.equal(new Set([project, applicant.first.id, stranger.first.id]).size, 3)
    assert.equal(owner.first.discoverable, false)
    assert.deepEqual(await directory(applicant.p), [])
    assert.deepEqual(await directory(stranger.p), [])
    await catalog(applicant.p, false)
    return { project, ...(await nonMember(applicant)) }
  })
  await check(owner.p, '二次确认开启组织共享，仅公布空间名称和用途，陌生用户不能直接进入', async () => {
    const change = await visibility(true)
    await listed(applicant.p, false)
    await listed(stranger.p, false)
    assert.deepEqual(await directory(owner.p), [])
    assert.deepEqual(await pending(), [])
    assert.deepEqual(await sent(), [])
    await catalog(stranger.p, true)
    return { ...change, ...(await nonMember(stranger)) }
  })
  await check(applicant.p, '取消申请不落库，确认后显示已申请，重载保留且仍非成员', async () => {
    const state = await apply()
    declined = state.request
    return state
  })
  await check(owner.p, '取消拒绝保留申请，确认拒绝后不发邀请且可重新申请', async () => {
    await decide(declined, false)
    assert.deepEqual(await inbox(applicant.p), [])
    assert.deepEqual(await sent(), [])
    await listed(applicant.p, false)
    const row = await catalog(applicant.p, true)
    assert.ok(await btn(row, '申请访问').isEnabled())
    return { declined, ...(await nonMember(applicant)) }
  })
  await check(applicant.p, '重新提交申请，第三人仍是未申请且无访问权限', async () => {
    const state = await apply()
    approved = state.request
    await listed(stranger.p, false)
    assert.deepEqual(await inbox(stranger.p), [])
    return state
  })
  await check(owner.p, '取消邀请保留申请，确认审批后生成唯一成员邀请，接受前不能访问', async () => {
    await decide(approved, true)
    const incoming = await inbox(applicant.p)
    assert.equal(incoming.length, 1)
    invite = incoming[0]
    assert.equal(invite.projectName, name)
    assert.equal(invite.userId, applicant.id)
    assert.equal(invite.invitedBy, owner.id)
    assert.equal(invite.role, 'MEMBER')
    assert.equal(invite.status, 'PENDING')
    assert.deepEqual(
      (await sent()).map((x) => x.id),
      [invite.id],
    )
    assert.deepEqual(await inbox(stranger.p), [])
    await btn(owner.p, '撤回邀请').waitFor()
    return { approved, invitation: invite.id, status: invite.status, ...(await nonMember(applicant)) }
  })
  await check(
    applicant.p,
    '从个人资料接受邀请，切换至目标工作空间，成员可读但没有邀请和审批权限',
    async () => {
      const p = applicant.p
      await refresh(p)
      await p.locator('.identity').click()
      const entry = p
        .locator('.row.wrap')
        .filter({ hasText: name })
        .filter({ has: btn(p, '接受邀请') })
        .last()
      await entry.waitFor()
      await shot(p, 'invitation')
      await action(p, 'POST', '/project-invitations/' + invite.id + ':accept', () =>
        btn(entry, '接受邀请').click(),
      )
      await entry.waitFor({ state: 'hidden' })
      await summary(p).waitFor()
      if ((await summary(p).innerText()).trim() !== name) {
        await summary(p).click()
        await btn(p.locator('.team-switch'), name).click()
      }
      await summary(p).filter({ hasText: name }).waitFor()
      const result = await admitted()
      await settings(p)
      for (const label of ['编辑设置', '邀请成员', '同意并邀请', '刷新申请'])
        assert.equal(await btn(p, label).count(), 0)
      await shot(p, 'member')
      return { invitation: invite.id, ...result }
    },
  )
  await check(stranger.p, '关闭共享后第三人刷新目录看不到空间，已接受成员继续有权访问', async () => {
    const p = stranger.p
    const row = await catalog(p, true)
    await btn(row, '申请访问').waitFor()
    const change = await visibility(false)
    await action(p, 'GET', '/shared-projects', () => btn(p, '刷新目录').click())
    await p.getByText('没有匹配的记录', { exact: true }).waitFor()
    assert.equal(await row.count(), 0)
    assert.deepEqual(await directory(p), [])
    await catalog(p, false)
    await shot(p, 'hidden')
    const outsider = await nonMember(stranger)
    await refresh(applicant.p)
    await summary(applicant.p).filter({ hasText: name }).waitFor()
    return { ...change, outsider, member: await admitted() }
  })
  report.lastBuild = await build(owner.p)
  assert.equal(report.build, report.lastBuild)
  assert.deepEqual(report.errors, [])
  assert.deepEqual(
    report.requests.filter((r) => r.status < 200 || r.status >= 300),
    [],
  )
  report.pass = report.checks.every((row) => row.pass)
} catch (error) {
  report.error = error.message.slice(0, 500)
  console.error(error)
} finally {
  // Restore only the workspace this run created if a UI assertion interrupted the test.
  if (!report.pass && project && owner?.first.ownerUserId === owner.id) {
    try {
      const current = await api(owner.p, base)
      if (current.discoverable && current.ownerUserId === owner.id) {
        const reset = await api(owner.p, base, 'PATCH', {
          name: current.name,
          description: current.description,
          discoverable: false,
          expectedVersion: current.version,
        })
        report.restoredPrivate = reset.discoverable === false
      }
    } catch (error) {
      report.cleanupError = error.message.slice(0, 250)
    }
  }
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
  console.log('RESULT', report.passed, report.total, report.pass)
}
