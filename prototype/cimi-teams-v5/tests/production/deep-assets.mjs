// Only the local acceptance instance. Every run owns its accounts, projects and team data.
import { chooseOption } from './key-selection.mjs'
import assert from 'node:assert/strict'
import { execFileSync } from 'node:child_process'
import {
  existsSync,
  mkdirSync,
  readFileSync,
  readdirSync,
  renameSync,
  unlinkSync,
  writeFileSync,
} from 'node:fs'
import { fileURLToPath } from 'node:url'
import { setTimeout as sleep } from 'node:timers/promises'
import { launch } from '../browser.mjs'
import { origin, results, api, fixture, serviceFetch } from './session.mjs'
import { observe } from './observe.mjs'

assert.equal(origin, 'https://127.0.0.1:5444')
assert.equal(process.env.CIMI_URL, origin)
assert.equal(process.env.CIMI_TRACE, '1')
const root = new URL('../../../../', import.meta.url)
const version = () =>
  readFileSync(new URL('.trellis/.runtime/teams-acceptance/ready', root), 'utf8').trim()
const batch = Date.now().toString(36)
const prefix = results + 'deep-assets'
const trace = results + 'observations/deep-assets.jsonl'
const archive = results + 'archive/deep-assets-' + batch + '/'
for (const old of [
  trace,
  ...readdirSync(results)
    .filter((f) => /^deep-assets(?:-.*)?\.(png|json|md)$/.test(f))
    .map((f) => results + f),
]) {
  if (!existsSync(old)) continue
  mkdirSync(archive, { recursive: true })
  renameSync(old, archive + old.split('/').at(-1))
}
const report = {
  pass: false,
  batch,
  origin,
  revision: version(),
  started: new Date().toISOString(),
  accounts: [],
  checks: [],
  receipts: [],
  selections: [],
  screens: [],
  errors: [],
  limitations: [],
  nonEditable: [],
  gaps: [],
}
const save = () => writeFileSync(prefix + '.json', JSON.stringify(report, null, 2) + '\n')
const diagnostic = (error) => String(error.message).split('\n')[0].slice(0, 420)
const fixedReasons = {
  'resourceAssets-228-15': '已保存的文件不能重新指定可见范围。编辑页只读，权限随所属小队成员关系变化。',
  'admin-395-17': '复制工作空间时初始配置固定为来源名称，输入框禁用。',
  'admin-405-15': '私人助理绑定由身份权限决定，工作空间创建表单禁用此字段。',
  'admin-397-17':
    '普通验收账号只有空白工作空间选项。平台身份可切换模板，单独核对 platform-ui 的选项回读。',
}
async function fixed(el, expected) {
  const row = await el.evaluate((x) => ({
    id: x.closest('[data-audit]')?.dataset.audit,
    readOnly: !!x.readOnly,
    disabled: x.disabled,
    value: x.value,
    optionLabels: x.options && Array.from(x.options, (o) => o.label),
  }))
  assert.ok(row.readOnly || row.disabled || row.optionLabels?.length === 1)
  if (expected) assert.equal(row.value, expected)
  row.reason = fixedReasons[row.id]
  report.nonEditable.push(row)
  report.gaps.push({
    id: row.id,
    kind: row.optionLabels ? '单选项' : row.disabled ? '禁用' : '只读',
    reason: row.reason,
  })
  return row
}
const browser = await launch()
const btn = (page, name) => page.getByRole('button', { name, exact: true }).first()
const click = (page, name) => btn(page, name).click()
const modal = (page) => page.locator('dialog[open]').last()
const pane = (page) => page.locator('.av5-pane')
const text = (page, name) => page.getByText(name, { exact: true }).first().waitFor()
const control = (page, label) => page.getByLabel(label).first()
const fill = async (page, label, value) => {
  const field = control(page, label)
  await field.fill(value)
  await field.press('Tab')
}
async function select(el, wanted) {
  await el.locator('option').first().waitFor({ state: 'attached' })
  const options = await el.locator('option').evaluateAll((a) => a.map((o) => [o.value, o.label]))
  const target = options.findIndex(([id, title]) => id === wanted || title === wanted)
  assert.ok(target >= 0, 'Missing option ' + wanted + ' in ' + JSON.stringify(options))
  const index = await el.evaluate((x) => x.selectedIndex)
  await el.focus()
  let method = target === index ? 'readback' : 'keyboard'
  if (target !== index) {
    const key = options[target][1][0]
    // Chromium supports type-ahead for the Latin initials of our team, user and task names.
    if (/^[A-Za-z0-9]$/.test(key)) await el.press(key.toLowerCase())

    if ((await el.inputValue()) !== options[target][0]) {
      method = await chooseOption(el, options[target][0], options[target][1])
    }
  }
  const row = await el.evaluate((x) => ({
    id: x.closest('[data-audit]')?.dataset.audit,
    field: x.getAttribute('aria-label') || x.labels?.[0]?.firstChild?.textContent,
    label: x.selectedOptions[0]?.label,
    value: x.value,
  }))
  assert.equal(row.value, options[target][0])
  assert.equal(row.label, options[target][1])
  report.selections.push({ ...row, method, changed: index !== target })
}
const choose = (page, label, wanted) => select(control(page, label), wanted)
async function shot(page, name) {
  const file = 'deep-assets-' + name + '.png'
  await page.screenshot({ path: results + file, animations: 'disabled' })
  report.screens.push(file)
}
async function until(read, label) {
  for (let i = 0; i < 70; i++) {
    const result = await read()
    if (result) return result
    await sleep(180)
  }
  throw Error('未回读到 ' + label)
}
async function go(page, route, reload = false) {
  await page.goto(origin + '/#/' + route)
  if (reload) await page.reload()
  await page.locator('.main-area').waitFor()
}
async function receipt(page, method, path, trigger) {
  const [res] = await Promise.all([
    page.waitForResponse(
      (r) => r.request().method() === method && r.url().startsWith(origin + '/api/v1' + path),
    ),
    trigger(),
  ])
  const body = await res.json()
  report.receipts.push({
    method,
    path: new URL(res.url()).pathname,
    status: res.status(),
    code: body.code,
    id: body.data?.id || body.data?.key,
    revision: body.data?.value?.revision,
  })
  assert.equal(body.code, 'OK', path + ' ' + res.status() + ' ' + body.message)
  return body.data
}
async function check(name, fn) {
  const item = { name, pass: false, started: new Date().toISOString() }
  report.checks.push(item)
  console.log('CHECK', name)
  try {
    item.evidence = await fn()
    item.pass = true
    console.log('PASS', name)
  } catch (e) {
    item.error = diagnostic(e)
    report.errors.push(name + ' ' + item.error)
    console.error('FAILED', name, item.error)
    await shot(p, 'failed-' + report.checks.length).catch(() => {})
  } finally {
    item.finished = new Date().toISOString()
    save()
  }
}
async function login(tag) {
  const account = 'assetsqa' + tag + batch
  execFileSync(
    fileURLToPath(new URL('scripts/production/account.sh', root)),
    ['acceptance', 'add', account, tag.toUpperCase() + '岗资料核对' + batch],
    { stdio: 'ignore' },
  )
  const page = await browser.newPage({
    viewport: { width: 1500, height: 1000 },
    ignoreHTTPSErrors: true,
    extraHTTPHeaders: { Origin: origin },
  })
  page.setDefaultTimeout(5800)
  await observe(page, account, results)
  page.on('pageerror', (e) => report.errors.push(diagnostic(e)))
  await page.goto(origin)
  await page.getByLabel('账号').fill(account)
  await page
    .getByLabel('密码')
    .fill(
      readFileSync(
        new URL('.trellis/.runtime/teams-acceptance/initial/' + account + '.txt', root),
        'utf8',
      ).trim(),
    )
  await click(page, '登录')
  await page.getByLabel('工作空间名称').waitFor({ timeout: 18000 })
  const me = await api(page, '/me')
  assert.equal(me.username, account)
  const status = await (await page.request.get(origin + '/auth/status')).json()
  assert.equal(status.mode, 'acceptance')
  assert.equal(status.revision, report.revision)
  report.accounts.push(account)
  return { page, me, account }
}
let p, reader, me, viewer, team, second, task, base, lib, member, agent
const post = (path, data) => api(p, path, 'POST', data)
const read = (path, page = p) => api(page, path)
const views = () => read('/me/workbench/views?projectId=' + report.project)
const rows = async (key, page = p) => (await read(lib, page)).filter((x) => x.key === key)
const summary = (page) => page.locator('.team-switch summary')
const space = '资料归档 ' + batch
const title = 'Q4 资料抽检 ' + batch
async function setup() {
  ;({ page: p, me } = await login('a'))
  ;({ page: reader, me: viewer } = await login('b'))
  await p.getByLabel('工作空间名称').fill(space)
  const project = await receipt(p, 'POST', '/projects', () => click(p, '创建工作空间'))
  await summary(p).filter({ hasText: space }).waitFor()
  report.project = project.id
  base = '/projects/' + project.id
  lib = base + '/library'
  assert.equal((await reader.request.get(origin + '/api/v1' + lib)).status(), 403)
  const admin = fixture().users.owner
  await post(base + '/members', {
    members: [
      { userId: viewer.id, role: 'VIEWER' },
      { userId: admin, role: 'ADMIN' },
    ],
  })
  let bot
  try {
    const res = await serviceFetch('/api/v1/agents', 'me', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        projectId: project.id,
        clientKey: 'assetcalc',
        name: '资料核算员',
        personal: false,
        providerCode: 'OPENCODE_ACP',
        model: 'teams-calculator',
        instructions: '核对退货明细',
        autoPostOutput: true,
      }),
    })
    const body = await res.json()
    assert.equal(body.code, 'OK', body.message)
    bot = body.data
  } finally {
    await api(p, base + '/members/' + admin, 'DELETE')
  }
  assert(!(await read(base + '/members')).some((m) => m.userId === admin && m.status === 'ACTIVE'))
  const create = (clientKey, name) =>
    post('/teams', { projectId: project.id, clientKey, name, description: '仅测试资料交付与权限' })
  team = await create('assetdesk', 'A 组 · 台账复核')
  second = await create('assetaux', 'B 组 · 资料分拣')
  const members = '/teams/' + team.id + '/members'
  await post(members, {
    members: [
      { type: 'AGENT', agentDefinitionId: bot.id, displayName: bot.name, responsibility: '核对台账' },
    ],
  })
  const roster = await read(members)
  member = roster.find((x) => x.userId === me.id)
  agent = roster.find((x) => x.agentDefinitionId === bot.id)
  if (!agent.leader) await post(members + '/' + agent.id + ':setLeader')
  task = await api(
    p,
    '/tasks',
    'POST',
    {
      teamId: team.id,
      title,
      businessOwnerMemberId: member.id,
      acceptorMemberId: member.id,
      acceptanceMode: 'MANUAL',
      autoStart: true,
    },
    { 'Idempotency-Key': 'asset-' + batch },
  )
  assert.equal(task.status, 'IN_PROGRESS')
  report.team = team.id
  report.task = task.id
  await go(p, 'assets', true)
  await btn(p, '新增资源').waitFor()
  return {
    workspace: project.id,
    team: team.id,
    bot: bot.id,
    member: member.id,
    task: task.id,
    guestLibrary: 403,
  }
}
const newAsset = async (type, name, body) => {
  await click(p, '新增资源')
  const box = pane(p)
  await choose(box, '类型', type)
  await fill(box, '名称', name)
  await fill(box, '来源', '归档核对手册')
  await fill(box, type === '经验' ? '可复用的结论' : '内容与适用条件', body)
  return box
}
const resource = (action, confirm) =>
  receipt(p, 'PUT', lib + '/RESOURCE/', async () => {
    await click(pane(p), action)
    if (confirm) await click(modal(p), confirm)
  })
const openAsset = async (name, page = p) => {
  await go(page, 'assets', true)
  await page.locator('button.rs-asset').filter({ hasText: name }).click()
  await pane(page).getByRole('heading', { name, exact: true }).waitFor()
}
async function instructions() {
  await go(p, 'assets', true)
  const name = '核对调拨记录'
  const box = await newAsset('指令', name, '逐条核对调拨单据')
  await click(box, '按当前描述生成指令')
  const generated = await control(box, '内容与适用条件').inputValue()
  await fill(box, '来源', ' ')
  await click(box, '保存草稿')
  await text(box, '请填写名称、内容和来源。')
  assert.equal((await read(lib)).filter((r) => r.kind === 'RESOURCE').length, 0)
  await fill(box, '来源', '归档核对手册')
  assert(generated.includes('逐条核对调拨单据') && generated.includes('独立成员复核'))
  const draft = await resource('保存草稿')
  const key = draft.key
  assert.equal(draft.value.content.status, '草稿')
  assert.equal((await rows(key, reader)).length, 0)
  const publish = await resource('发布', '发布')
  assert.equal(publish.value.content.status, '已发布')
  assert.equal((await rows(key, reader))[0].value.content.content, generated)
  await openAsset(name, reader)
  assert(!(await btn(pane(reader), '修订').count()))
  const denied = await reader.request.put(origin + '/api/v1' + lib + '/RESOURCE/' + key, {
    data: publish.value,
  })
  assert.equal(denied.status(), 403)
  await click(pane(reader), '关闭')
  assert.equal(await pane(reader).count(), 0)
  await choose(box, '绑定到成员', team.name)
  const bind = await resource('绑定', '确认绑定')
  assert.equal(bind.value.content.bindings.length, 1)
  await go(p, 'assets', true)
  await choose(p, '资源归属', team.name)
  await p.locator('button.rs-asset').filter({ hasText: name }).waitFor()
  await choose(p, '资源归属', second.name)
  assert.equal(await p.locator('button.rs-asset').filter({ hasText: name }).count(), 0)
  await openAsset(name)
  await text(box, team.name)
  const unbind = await resource('解除绑定', '解除绑定')
  assert.deepEqual(unbind.value.content.bindings, [])
  await click(box, '修订')
  await fill(box, '内容与适用条件', '只核对已归档的调拨单据')
  const revision = await resource('确认发布', '发布')
  assert.notEqual(revision.value.content.version, draft.value.content.version)
  await openAsset(name)
  await choose(box, '版本', draft.value.content.version)
  await text(box, '历史版本')
  await shot(p, 'compare')
  const rollback = await resource('恢复此版本', '确认恢复')
  assert.equal(rollback.value.content.content, generated)
  assert.notEqual(rollback.value.content.version, draft.value.content.version)
  const stale = await p.request.put(origin + '/api/v1' + lib + '/RESOURCE/' + key, { data: draft.value })
  assert.equal(stale.status(), 409)
  const stopped = await resource('停用', '停用')
  assert.equal(stopped.value.content.status, '已停用')
  assert.equal((await rows(key, reader)).length, 0)
  return {
    key,
    history: (await rows(key)).map((r) => [
      r.value.revision,
      r.value.content.status,
      r.value.content.version,
    ]),
    viewerEdit: 403,
    stale: 409,
  }
}
async function experience() {
  await go(p, 'assets', true)
  const name = '月底复核条件'
  const box = await newAsset('经验', name, '每组由两名协作者交叉检查')
  await fill(box, '名称', '核对调拨记录')
  await click(box, '提交审核')
  await text(box, '名称与已有资源相同，请在原条目上编辑版本或修改名称。')
  await fill(box, '名称', name)
  await fill(box, '有效期至', '2035-05-30')
  await control(box, '有效期至').press('ArrowUp')
  await control(box, '有效期至').press('Tab')
  const expiry = await control(box, '有效期至').inputValue()
  const pending = await resource('提交审核')
  assert.equal(pending.value.content.expiry, expiry)
  const states = [pending.value.content.status]
  const transition = async (a, b, s) => {
    const r = await resource(a, b)
    assert.equal(r.value.content.status, s)
    states.push(s)
  }
  await transition('拒绝', '拒绝', '已拒绝')
  await click(box, '修订')
  await fill(box, '可复用的结论', '跨小组核对，确认全部交接凭据')
  await transition('提交审核', null, '待审核')
  await transition('批准发布', '批准发布', '已发布')
  await openAsset(name)
  assert.equal((await rows(pending.key, reader))[0].value.content.status, '已发布')
  await choose(box, '仅用于这次任务', title)
  await fill(box, '用途或引用位置', '核对复核人')
  await click(box, '将 v' + (await rows(pending.key))[0].value.content.version + ' 加入上下文')
  await btn(box, title).waitFor()
  const ref = await until(
    async () =>
      (await views()).TASKS?.content.tasks
        .find((t) => t.remoteId === task.id)
        ?.sources?.find((s) => s.id === pending.key),
    '任务引用',
  )
  await openAsset(name)
  await click(box, title)
  await p.waitForURL(/#\/(team|task)/)
  await openAsset(name)
  await transition('标记过期', '标记过期', '已过期')
  assert.equal((await rows(pending.key, reader)).length, 0)
  await box.locator('summary').filter({ hasText: '撤回与删除请求' }).click()
  await transition('撤回经验', '撤回', '已撤回')
  await transition('申请删除', '申请删除', '申请删除')
  await shot(p, 'experience')
  return { key: pending.key, states, expiry, ref }
}
async function connector() {
  await go(p, 'assets', true)
  const name = '内网资料目录说明'
  await newAsset('本地目录', name, '此条只登记部门目录的用途，不接入外部服务')
  const saved = await resource('确认发布', '发布')
  assert.equal(saved.value.content.type, '工具')
  await openAsset(name)
  await text(pane(p), '外部工具未接入')
  await click(pane(p), '查看环境')
  await text(p, report.revision)
  await click(p, '查看执行记录')
  await control(p, '用量范围').waitFor()
  await openAsset(name)
  await click(pane(p), '管理授权')
  await btn(p, '新增授权').waitFor()
  await go(p, 'environments')
  await click(p, '查看授权')
  await btn(p, '新增授权').waitFor()
  await go(p, 'assets', true)
  const q = p.getByPlaceholder('搜索名称、来源或内容')
  await q.fill('不存在的资源' + batch)
  await click(p, '清除搜索')
  assert.equal(await q.inputValue(), '')
  await choose(p, '资源归属', '我维护的')
  const categories = []
  for (const key of [
    '知识库',
    '文档',
    '代码库',
    '数据连接',
    '本地目录',
    '全部',
    '指令',
    '技能',
    '经验',
  ]) {
    if (key === '指令') await click(p, '可复用能力')
    const filter = p.locator('.av5-filters button').filter({ hasText: key })
    await filter.click()
    assert.equal(await filter.getAttribute('aria-pressed'), 'true')
    const count = await p.locator('button.rs-asset').count()
    assert.equal(Number((await filter.innerText()).match(/\d+/)[0]), count)
    categories.push([key, count])
  }
  await click(p, '协作流程')
  await p.waitForURL(/#\/policies/)
  return { key: saved.key, categories, externalConnection: false }
}
const govern = async (route) => {
  await go(p, route, true)
  await choose(p, '治理团队', team.id)
}
async function permissions() {
  await govern('permissions')
  const path = '/teams/' + team.id + '/resource-grants'
  const name = 'catalogue-' + batch
  await choose(p, '治理团队', second.id)
  await text(p, '还没有授权')
  await choose(p, '治理团队', team.id)
  await click(p, '新增授权')
  const d = modal(p)
  await choose(d, '资源类型', '连接器')
  await fill(d, '资源标识', name)
  await fill(d, '操作', '无效操作')
  assert(await btn(d, '确认授权').isDisabled())
  await fill(d, '操作', 'catalogue.read')
  await d.getByLabel('使用前需审批').uncheck()
  await text(d, '团队中符合条件的执行成员将可直接使用该操作。')
  await receipt(p, 'POST', path, () => click(d, '确认授权'))
  const grant = (await read(path)).find((g) => g.resource === name)
  assert.equal(grant.kind, 'CONNECTOR')
  assert.equal(grant.operation, 'catalogue.read')
  assert.equal(grant.approvalRequired, false)
  const deny = await reader.request.get(origin + '/api/v1' + path)
  assert([403, 404].includes(deny.status()))
  await govern('permissions')
  await text(p, name)
  await choose(p, '按审批方式筛选', '使用前审批')
  await text(p, '没有匹配的记录')
  await choose(p, '按审批方式筛选', '直接使用')
  await text(p, name)
  await shot(p, 'grant')
  await click(p, '撤权')
  await receipt(p, 'DELETE', path + '/' + grant.id, () => click(d, '确认撤权'))
  assert(!(await read(path)).some((x) => x.id === grant.id))
  await govern('permissions')
  await text(p, '还没有授权')
  assert(!(await btn(p, '操作记录').count()))
  return { id: grant.id, kind: grant.kind, revoked: true, viewerRead: deny.status() }
}
async function memory() {
  await go(p, 'assets/memory', true)
  const label = '团队记忆所属团队'
  await choose(p, label, second.name)
  await choose(p, label, team.name)
  await click(p, '提议记住')
  await fill(p, '建议记住的内容', '请勿保存本条')
  await click(p.locator('.av5-memory-form'), '取消')
  assert(!(await read(lib)).some((x) => x.kind === 'MEMORY'))
  await click(p, '提议记住')
  const memo = '仅供今天复核的临时口径'
  await fill(p, '建议记住的内容', memo)
  await fill(p, '有效期至', '2034-04-16')
  await control(p, '有效期至').press('ArrowUp')
  await control(p, '有效期至').press('Tab')
  const expiry = await control(p, '有效期至').inputValue()
  const row = await receipt(p, 'PUT', lib + '/MEMORY/', () => click(p, '提交建议'))
  assert.equal(row.value.content.expiry, expiry)
  assert.equal(row.value.teamId, team.id)
  await go(p, 'assets/memory', true)
  await choose(p, label, team.name)
  await text(p, memo)
  await receipt(p, 'PUT', lib + '/MEMORY/', () => click(p, '仅本次'))
  assert.deepEqual(
    (await rows(row.key)).map((x) => x.value.content.state),
    ['已拒绝', '待确认'],
  )
  await go(p, 'assets/memory', true)
  await choose(p, label, team.name)
  assert.equal(await p.getByText(memo).count(), 0)
  assert.equal((await rows(row.key, reader)).length, 0)
  await shot(p, 'memory')
  return { id: row.key, expiry, state: '已拒绝', afterReload: 0 }
}
async function monitor() {
  await govern('monitor')
  const d = modal(p)
  await choose(p, '用量范围', title)
  await click(p, '运行活动')
  await choose(p, '工作成员或小队', member.id)
  await choose(p, '按更新时间筛选', '今天')
  const versions = await control(p, '按协作版本筛选')
    .locator('option')
    .evaluateAll((a) => a.map((o) => o.value).filter((v) => v && v !== 'unknown'))
  if (versions.length) {
    await choose(p, '按协作版本筛选', versions[0])
    const roots = (await read('/teams/' + team.id + '/sessions')).filter(
      (s) => s.collabDefinitionVersionId === versions[0] || s.teamVersionId === versions[0],
    )
    assert.equal(
      await p.locator('.adm-job').filter({ hasText: title }).count(),
      Number(roots.some((s) => s.rootTaskId === task.id)),
    )
  }
  await choose(p, '按协作版本筛选', '未记录版本')
  const unversioned = await p.locator('.adm-job').filter({ hasText: title }).count()
  await choose(p, '按协作版本筛选', '全部版本')
  await click(p, '交付效能')
  await p.locator('button.adm-job').filter({ hasText: '每项有效交付消耗' }).click()
  await text(d, title)
  await click(d, '打开任务')
  await p.waitForURL(/#\/(team|task)/)
  await govern('monitor')
  await click(p, '运行活动')
  await p.locator('button.adm-job').filter({ hasText: title }).click()
  await text(d, task.id)
  await shot(p, 'monitor')
  await click(d, '打开任务')
  await p.waitForURL(/#\/(team|task)/)
  return { task: task.id, unversioned, versions }
}
async function routine() {
  await go(p, 'routine/missing-' + batch, true)
  await click(p, '返回列表')
  await p.getByPlaceholder('搜索自动化').fill('不存在的规则' + batch)
  await click(p, '清除搜索')
  await click(p, '新建自动化')
  const d = modal(p)
  const name = '每周调拨复盘 ' + batch
  const target = base + '/routines'
  await d.getByPlaceholder('每周用户反馈简报').fill(name)
  await fill(d, '交付目标', '核对调拨清单')
  await choose(d, '执行者', second.name)
  await click(d, '试运行')
  await text(d, '请先在团队设置里选择已启用的 Leader Bot，或更换执行者。')
  await choose(d, '执行者', team.name)
  await choose(d, '触发方式', '指标')
  await fill(d, '匹配条件', '等待调拨')
  await click(d, '试运行')
  await text(d, '请填写指标名称、比较符号和阈值，例如“反馈数量 >= 20”。')
  await choose(d, '触发方式', '依赖')
  await click(d, '试运行')
  await text(d, '请说明何时触发自动化。')
  await choose(d, '上游任务', task.id)
  await choose(d, '触发后', '续办已有任务')
  await choose(d, '继续哪项任务', title)
  const preview = () => receipt(p, 'POST', target + '/preview', () => click(d, '试运行'))
  const projected = await preview()
  assert.equal(projected.action, '续办已有任务')
  assert.equal(projected.teamId, team.id)
  await choose(d, '触发后', '只记录')
  await choose(d, '触发方式', '定时')
  await choose(d, '频率', '工作日')
  await choose(d, '频率', '每周一')
  await choose(d, '时区', 'Europe/London')
  const clock = d.locator('input[type=time]')
  await clock.fill('12:30')
  await clock.press('ArrowUp')
  await clock.press('Tab')
  const time = await clock.inputValue()
  await choose(d, '授权上限', 'A0')
  await choose(d, '授权上限', 'A1')
  await d.locator('summary').filter({ hasText: '运行冲突' }).click()
  await choose(d, '任务重叠时', '允许并行')
  await choose(d, '错过定时触发', '全部补跑')
  await choose(d, '通知创建者', '每次结束')
  await fill(d, '失败后重试次数', '6')
  await click(d, '试运行')
  await text(d, '重试次数请填 0 到 5 的整数，冷却时间请填 0 到 1440 的整数。')
  await fill(d, '失败后重试次数', '5')
  await fill(d, '冷却时间', '1441')
  await click(d, '试运行')
  await text(d, '重试次数请填 0 到 5 的整数，冷却时间请填 0 到 1440 的整数。')
  await fill(d, '冷却时间', '1440')
  const timed = await preview()
  assert.equal(
    new Intl.DateTimeFormat('en-GB', {
      timeZone: 'Europe/London',
      hour: '2-digit',
      minute: '2-digit',
    }).format(new Date(timed.nextAt)),
    time,
  )
  assert.equal((await read(target)).length, 0)
  const draft = await receipt(p, 'POST', target, () => click(d, '保存草稿'))
  const spec = draft.spec
  assert.equal(spec.retry, 5)
  assert.deepEqual(
    [
      spec.period,
      spec.zone,
      spec.time,
      spec.cooldown,
      spec.notify ?? spec.notification,
      spec.overlap,
      spec.missed,
      spec.auth,
    ],
    ['每周一', 'Europe/London', time, 1440, '每次结束', '允许并行', '全部补跑', 'A1'],
  )
  await click(p, '自动化列表')
  await p.reload()
  await p.locator('button.rs-routine').filter({ hasText: name }).click()
  await click(p, '编辑')
  assert.equal(await control(d, '时间').inputValue(), time)
  assert.equal(await control(d, '冷却时间').inputValue(), '1440')
  await shot(p, 'routine')
  return {
    rule: draft.id,
    preview: projected.action,
    time,
    trigger: timed.trigger,
    cooldown: spec.cooldown,
  }
}
async function discussion() {
  await go(p, 'team/assetdesk', true)
  const msg = '记住：复核资料只使用当日快照 ' + batch
  const input = p.getByLabel('输入消息', { exact: true })
  await input.fill(msg)
  const row = await receipt(p, 'POST', '/conversations/', () => click(p, '发送消息'))
  assert.equal(row.content.text, msg)
  await p.locator('[data-message="' + row.id + '"]').waitFor()
  await go(p, 'assets/memory')
  await choose(p, '团队记忆所属团队', team.name)
  const card = p.locator('.av5-memory').filter({ hasText: batch })
  await click(card, '回到讨论')
  await p.locator('[data-message="' + row.id + '"]').waitFor()
  const path = '/conversations/' + row.conversationId + '/messages'
  assert((await read(path)).items.some((x) => x.id === row.id && x.content.text === msg))
  await go(p, 'assets/memory')
  await choose(p, '团队记忆所属团队', team.name)
  await click(card, '查看并确认')
  const result = await receipt(p, 'PUT', lib + '/MEMORY/', () => click(p, '确认记住'))
  assert.equal(result.value.content.state, '已确认')
  await go(p, 'assets/memory', true)
  await choose(p, '团队记忆所属团队', team.name)
  await text(card, '已生效')
  return { message: row.id, key: result.key, source: result.value.content.source }
}
async function dispatch() {
  const key = 'track' + batch
  const endpoint = base + '/routines'
  const spec = {
    title: 'WMS 库存差异追踪 ' + batch,
    goal: '按门店复核退货率\n门店,有效订单,退货单\n龙湖,140,7\n城西,60,3',
    trigger: '事件',
    condition: '已签收',
    executor: 'assetdesk',
    teamId: team.id,
    agentMemberId: agent.id,
    period: '每天',
    time: '09:00',
    zone: 'Asia/Shanghai',
    ref: batch,
    auth: 'A0',
    budget: 12,
    action: '创建独立任务',
    overlap: '跳过',
    notification: '每次结束',
    retry: 0,
    cooldown: 1,
    missed: '跳过',
    continueId: null,
  }
  const draft = await post(endpoint, { clientKey: key, version: 0, spec })
  const path = endpoint + '/' + draft.id
  const active = await post(path + '/status', { status: '已启用', version: draft.version })
  await go(p, 'routine/' + key, true)
  const fold = p.locator('summary').filter({ hasText: '提交触发事件' })
  await fold.click()
  assert(!(await p.getByLabel('事件编号').isVisible()))
  await fold.click()
  await fill(p, '事件编号', key)
  const fire = () => receipt(p, 'POST', path + '/runs', () => click(p, '触发事件'))
  const ticket = await fire()
  const first = (await read(endpoint))
    .find((r) => r.rule.id === draft.id)
    .runs.find((x) => x.id === ticket.id)
  assert(first.taskId, JSON.stringify(first))
  const execution = await until(
    async () =>
      (await read('/teams/' + team.id + '/activations')).find(
        (a) => a.taskId === first.taskId && a.status === 'SUCCEEDED' && a.finalMessageId,
      ),
    '核算完成',
  )
  const taskPath = '/tasks/' + first.taskId
  const job = await read(taskPath)
  const history = (await read('/conversations/' + job.conversationId + '/messages')).items
  const answer = history.find((x) => x.id === execution.finalMessageId)
  assert(answer.contentText.includes('合计 10 / 200'))
  assert.equal(answer.activationId, execution.id)
  await govern('monitor')
  await p
    .locator('button.adm-line')
    .filter({ hasText: execution.id.slice(0, 8) })
    .click()
  await text(modal(p), '任务编号 ' + job.id)
  await click(modal(p), job.title)
  await p.waitForURL(/#\/(task|team)/)
  const failed = await post(taskPath + ':fail', {
    expectedVersion: job.version,
    reason: '复核原始台账数量',
  })
  assert.equal(failed.status, 'FAILED')
  await govern('monitor')
  await click(p, '异常与恢复')
  await text(p, '团队防护事件')
  const events = await read('/teams/' + team.id + '/guard-events?limit=50')
  report.guardEvents = events.map((e) => ({ id: e.id, rule: e.rule, action: e.action }))
  if (!events.length) {
    await text(p, '暂无防护事件')
    report.gaps.push({
      id: 'GovernanceMonitor-286-9',
      kind: '无事件',
      reason:
        '已使真实任务失败，异常任务详情可查。该小队没有触发链式唤醒或并发防护，防护事件接口返回空列表，事件详情按钮未出现。',
      path: '/teams/' + team.id + '/guard-events?limit=50',
      count: events.length,
    })
    await shot(p, 'no-guard-events')
    report.limitations.push(
      'GovernanceMonitor-286 仅在小队有防护事件时可点击，真实接口和异常与恢复页均为空。',
    )
  } else {
    await p
      .locator('button.adm-job')
      .filter({ hasText: /告警|拦截/ })
      .first()
      .click()
    await text(modal(p), events[0].id)
    await text(modal(p), events[0].rule)
    await shot(p, 'guard-event')
    await p.keyboard.press('Escape')
  }
  await p.locator('button.adm-job').filter({ hasText: job.title }).click()
  await text(modal(p), job.id)
  await text(modal(p), '失败')
  await shot(p, 'failed-task')
  await go(p, 'routine/' + key, true)
  await p.locator('.rs-run-row').filter({ hasText: '失败' }).click()
  await click(p.locator('.rs-run-inner'), '重试')
  await p.waitForURL(/#\/(task|team)/)
  await p.locator('.task-intro').filter({ hasText: job.title }).waitFor()
  await shot(p, 'retry-entry')
  report.retryOpenedDirectly = await btn(p, '核对并重试').isVisible()
  if (!report.retryOpenedDirectly) {
    assert.equal(
      report.revision,
      '20261230-093550.avC4nB',
      '重试必须直接显示核对并重试，不应停留在任务管理页',
    )
    await click(p, '返回任务图')
    report.limitations.push('自动化历史的重试打开运行与权限，需再返回任务图才能核对并重试。')
  }
  if (report.retryOpenedDirectly) {
    report.retryWidths = []
    for (const width of [1024, 390]) {
      await p.setViewportSize({ width, height: width === 390 ? 844 : 850 })
      await go(p, 'routine/' + key, true)
      await p.locator('.rs-run-row').filter({ hasText: '失败' }).click()
      await click(p.locator('.rs-run-inner'), '重试')
      await p.waitForURL(/#\/(task|team)/)
      await p.locator('.task-intro').filter({ hasText: job.title }).waitFor()
      const action = btn(p, '核对并重试')
      const direct = await action.isVisible()
      if (width === 1024) report.retryOpenedNarrow = direct
      else report.retryOpenedMobile = direct
      await shot(p, width === 1024 ? 'retry-narrow' : 'retry-mobile')
      if (!direct) {
        assert.equal(
          report.revision,
          '20261230-100604.qNCqjM',
          width + 'px 窗口重试也必须直接显示核对并重试',
        )
        await click(p, '显示任务详情')
        report.limitations.push(width + 'px 窗口选择重试后需再点显示任务详情，才会显示核对并重试。')
      }
      await action.scrollIntoViewIfNeeded()
      const rect = await action.boundingBox()
      assert(rect.x >= -1 && rect.x + rect.width <= width + 1)
      report.retryWidths.push({ width, direct, rect })
    }
  }
  await click(p, '核对并重试')
  const sheet = p.locator('.wk-sheet').last()
  await fill(sheet, '核对结果', '原始台账已复核')
  await shot(p, 'retry-confirm')
  const retry = await receipt(p, 'POST', taskPath + ':retry', () => click(sheet, '已核对，恢复执行'))
  assert.equal(retry.status, 'IN_PROGRESS')
  assert.equal(retry.id, job.id)
  const again = await post(path + '/runs', {
    eventId: key,
    signal: spec.condition,
    version: active.version,
    kind: 'event',
  })
  assert.equal(again.id, first.id)
  assert.equal(again.duplicate, true)
  await shot(p, 'retry')
  await p.setViewportSize({ width: 1500, height: 1000 })
  report.dispatch = {
    key,
    task: job.id,
    title: job.title,
    execution: execution.id,
    rule: draft.id,
    receipt: first.id,
  }
  return report.dispatch
}
async function files() {
  await p.setViewportSize({ width: 1500, height: 1000 })
  const sample = 'deep-assets-' + batch + '.md'
  const source = '原始复核单 ' + batch
  const current = '变更后复核单 ' + batch
  const dest = report.dispatch || task
  const id = dest.task || dest.id
  await go(p, 'assets/files', true)
  await click(p, '上传文件')
  const box = pane(p)
  await click(box, '保存文件')
  await text(box, '文件名、目录和内容不能为空。')
  const oversize = results + 'deep-assets-oversize-' + batch + '.md'
  const bytes = 256 * 1024 + 1
  writeFileSync(oversize, 'x'.repeat(bytes))
  try {
    const [large] = await Promise.all([
      p.waitForEvent('filechooser'),
      box.locator('input[type=file]').click(),
    ])
    await large.setFiles(oversize)
    await text(box, '仅保存 256 KB 以内的文本、图片和 PDF 文件。')
    assert.equal((await read(lib)).filter((r) => r.kind === 'FILE').length, 0)
    await shot(p, 'file-limit')
  } finally {
    unlinkSync(oversize)
  }
  writeFileSync(results + sample, source)
  const [picker] = await Promise.all([
    p.waitForEvent('filechooser'),
    box.locator('input[type=file]').click(),
  ])
  await picker.setFiles(results + sample)
  await until(
    async () => (await box.getByPlaceholder('方案摘要.md').inputValue()) === sample,
    '浏览器文件选择',
  )
  const scope = box.locator('label.field').filter({ hasText: '可见范围' }).locator('select,input')
  await select(scope, team.name)
  await fill(box, '目录', '验收归档')
  const saveFile = (fn) => receipt(p, 'PUT', lib + '/FILE/', fn)
  const file = await saveFile(async () => {
    await click(box, '保存文件')
    await click(modal(p), '确认保存')
  })
  unlinkSync(results + sample)
  report.file = { key: file.key, sample, source, current, rejectedBytes: bytes }
  assert.equal(file.value.teamId, team.id)
  assert.equal(file.value.content.content, source)
  assert.equal((await rows(file.key, reader)).length, 0)
  await click(box, '编辑')
  assert((await fixed(scope)).readOnly)
  const immutable = await scope.inputValue()
  await fill(box, '文件内容', current)
  const updated = await saveFile(() => click(box, '保存新版本'))
  assert.equal(updated.value.revision, 2)
  await go(p, 'assets/files', true)
  await p.locator('button.rs-file').filter({ hasText: sample }).click()
  await choose(box, '文件版本', '1.0')
  await text(box, source)
  await choose(box, '发布成果', dest.title)
  await click(box, '提交复核')
  const submitted = await receipt(p, 'POST', '/tasks/' + id + ':submit', () =>
    click(modal(p), '提交复核'),
  )
  assert.equal((await read('/tasks/' + id)).status, 'IN_REVIEW')
  const [rec] = await read('/tasks/' + id + '/acceptance-records')
  const [versionId] = rec.artifactVersionIds
  assert.equal((await read('/artifact-versions/' + versionId + ':content')).content, source)
  if (report.dispatch) {
    await go(p, 'routine/' + report.dispatch.key, true)
    await p.locator('.rs-run-row').first().click()
    await p.locator('.rs-run-inner button').filter({ hasText: '成果 v' }).first().click()
    await p.waitForURL(/#\/artifact\//)
    await shot(p, 'artifact')
  }
  return {
    key: file.key,
    scope: immutable,
    task: id,
    versionId,
    todo: submitted.todoId,
    reviewerRead: '1.0',
  }
}
async function admin() {
  await go(p, 'workspaces', true)
  await p.locator('button.adm-row-main').filter({ hasText: space }).click()
  await click(p, '编辑设置')
  const d = modal(p)
  await choose(d, '默认权限', 'A0')
  await click(d, '保存')
  await click(d, '保存变更')
  await until(async () => (await views()).WORKSPACE?.content.defaultAuth === 'A0', '默认权限 A0')
  await go(p, 'settings', true)
  await text(p, 'A0 · 仅建议')
  const row = p.locator('.adm-line').filter({ hasText: viewer.displayName })
  await row.getByRole('button', { name: /管理 / }).click()
  await choose(d, '工作空间角色', '成员')
  await d.getByLabel('标记为临时成员').check()
  await receipt(p, 'PATCH', base + '/members/' + viewer.id, () => click(d, '保存'))
  assert.equal((await read(base + '/members')).find((x) => x.userId === viewer.id).role, 'MEMBER')
  await go(p, 'settings', true)
  await text(row, '临时 · 成员')
  await shot(p, 'temporary')
  if (report.file) assert.equal((await rows(report.file.key, reader)).length, 0)
  await post('/teams/' + team.id + '/members', { members: [{ type: 'HUMAN', userId: viewer.id }] })
  await go(reader, 'assets', true)
  await btn(reader, '新增资源').waitFor()
  if (report.file) {
    const { key, sample, source, current } = report.file
    const history = await rows(key, reader)
    assert.equal(history[0].value.content.content, current)
    await go(reader, 'assets/files', true)
    await reader.locator('button.rs-file').filter({ hasText: sample }).click()
    await text(pane(reader), current)
    await choose(pane(reader), '文件版本', '1.0')
    await text(pane(reader), source)
    await shot(reader, 'member-file')
  }
  return { user: viewer.id, role: 'MEMBER', defaultAuth: 'A0' }
}
async function evaluation() {
  const channel = (await read('/conversations?type=TEAM_CHANNEL&teamId=' + team.id)).find(
    (x) => x.defaultChannel,
  )
  const path = '/conversations/' + channel.id + '/messages'
  const question = await post(path, {
    clientMsgId: 'evaluation-' + batch,
    type: 'TEXT',
    interactionMode: 'NORMAL',
    content: { text: '核对台账\n门店,有效订单,退货单\n北门,100,3' },
    mentions: [{ targetType: 'MEMBER', memberId: agent.id }],
  })
  const reply = await until(
    async () =>
      (await read(path + '?afterSeq=' + question.seq)).items.find(
        (m) => m.activationId && m.contentText?.includes('合计 3 / 100'),
      ),
    '门店合计正式回复',
  )
  const info = await read('/activations/' + reply.activationId)
  assert.equal(info.activation.finalMessageId, reply.id)
  assert(info.triggers.some((t) => t.triggerRefId === question.id))
  const evaluations = '/teams/' + team.id + '/evaluations'
  const name = '复核账本 ' + batch
  const created = await api(
    reader,
    evaluations,
    'POST',
    {
      title: name,
      reason: '只有展示退货比例才通过',
      activationIds: [reply.activationId],
      baseline: { required: '尚待补充', forbidden: '', maxActiveMs: null },
      candidate: { required: '退货率', forbidden: '', maxActiveMs: null },
    },
    { 'Idempotency-Key': 'sample-' + batch },
  )
  assert.equal(created.original[0].candidate, 'PASS')
  assert.equal(created.original[0].baseline, 'MISSING_TEXT')
  const row = created.record
  const detail = evaluations + '/' + row.id
  await govern('eval')
  const record = p.locator('button.rs-proposal').filter({ hasText: name })
  await record.waitFor()
  const absent = 'missing-' + batch
  const missing = async (trigger) => {
    const [res] = await Promise.all([
      p.waitForResponse((r) => r.url().endsWith(evaluations + '/' + absent)),
      trigger(),
    ])
    assert([400, 404].includes(res.status()))
    const { code } = await res.json()
    assert.notEqual(code, 'OK')
    report.receipts.push({ path: evaluations + '/' + absent, method: 'GET', status: res.status(), code })
    return res.status()
  }
  const missingStatus = await missing(() => go(p, 'eval/' + absent + '/' + team.id))
  assert.equal(await missing(() => click(p, '重试')), missingStatus)
  await shot(p, 'missing')
  await click(p, '返回记录')
  await btn(p, '新建评测').waitFor()
  await govern('eval')
  await record.click()
  await text(p, '候选规则 · 通过')
  await click(p, '查看改进提案')
  await p.waitForURL(/#\/evolution/)
  await click(p, '查看评测')
  await p.waitForURL(/#\/eval/)
  await click(p, '批准检查规则')
  await fill(modal(p), '复核意见', '独立重算 3 / 100，确认通过')
  const confirm = () => receipt(p, 'POST', detail + '/actions', () => click(modal(p), '确认'))
  assert.equal((await confirm()).record.status, 'APPROVED')
  await click(p, '开始限量试用')
  const d = modal(p)
  await choose(d, '时长单位', '分钟')
  await fill(d, '有效时长', '10081')
  assert(await btn(d, '确认').isDisabled())
  await fill(d, '有效时长', '2')
  await fill(d, '试用次数', '2')
  const trial = (await confirm()).record
  assert.equal(trial.status, 'TRIAL')
  const remaining = Date.parse(trial.trialEnd + '+08:00') - Date.now()
  assert(remaining > 110000 && remaining <= 121000)
  await p.reload()
  await text(p, '试用中')
  await shot(p, 'trial')
  await click(p, '撤回改进')
  const ended = await confirm()
  assert.equal(ended.record.status, 'WITHDRAWN')
  assert.equal((await read(detail, reader)).record.status, 'WITHDRAWN')
  assert.equal((await read(evaluations)).adoptedId, null)
  return {
    record: row.id,
    activation: reply.activationId,
    reply: reply.id,
    missingStatus,
    trialEnd: trial.trialEnd,
    status: ended.record.status,
  }
}
async function workspace() {
  const another = await login('c')
  await go(p, 'workspaces', true)
  const d = modal(p)
  const name = '独立试验归档 ' + batch
  const directory = await receipt(p, 'GET', '/shared-projects', () => click(p, '组织共享'))
  await text(p, '仅展示已允许在组织内申请的工作空间。')
  await btn(p, '刷新目录').waitFor()
  assert.equal(await p.locator('[data-audit="admin-584-25"]').count(), 0)
  report.gaps.push({
    id: 'admin-584-25',
    kind: '非独立部署分支',
    reason: '独立部署的组织共享页由 SharedDirectory 从服务端读取目录。原型内仅本地登记的申请按钮未渲染。',
    path: '/shared-projects',
    count: directory.length,
  })
  await click(p, '我的工作空间')
  await click(p.locator('.adm-line').filter({ hasText: space }), '复制工作空间')
  assert((await fixed(control(d, '初始配置'), space)).disabled)
  await shot(p, 'copy-locked')
  await go(p, 'workspaces', true)
  await click(p, '创建工作空间')
  await fill(d, '工作空间名称', name)
  await fill(d, '工作空间用途', '归档月末审计记录')
  assert(!(await btn(d, '根据用途推荐').count()))
  const initial = control(d, '初始配置')
  assert.deepEqual((await fixed(initial)).optionLabels, ['空白工作空间'])
  assert((await fixed(control(d, '私人助理'), '创建后按权限绑定')).disabled)
  report.limitations.push(
    '本账号只能选择空白工作空间，复制的初始配置、私人助理、已保存文件的范围均不可编辑。',
  )
  report.limitations.push('独立部署的组织共享入口由 SharedDirectory 实现，未显示原型分支 admin-584。')
  await choose(d, '默认权限', 'A0')
  await fill(d, '邀请首位协作者', another.account)
  await click(d, '预览配置')
  await text(d, name)
  const project = await receipt(p, 'POST', '/projects', () => click(d, '创建并进入'))
  const id = project.id
  const endpoint = '/projects/' + id
  const saved = async () => (await read('/me/workbench/views?projectId=' + id)).WORKSPACE?.content
  await summary(p).filter({ hasText: name }).waitFor()
  await until(async () => (await saved())?.defaultAuth === 'A0', '新空间权限')
  const invite = await until(
    async () => (await read(endpoint + '/invitations')).find((x) => x.userId === another.me.id),
    '首位协作者邀请',
  )
  const received = (await read('/project-invitations', another.page)).find((x) => x.id === invite.id)
  assert.equal(received.projectId, id)
  await go(p, 'settings', true)
  await receipt(p, 'DELETE', endpoint + '/invitations/', () => click(p, '撤回邀请'))
  assert(!(await read('/project-invitations', another.page)).some((x) => x.id === invite.id))
  await post(endpoint + '/members', {
    members: [
      { userId: another.me.id, role: 'MEMBER' },
      { userId: viewer.id, role: 'MEMBER' },
    ],
  })
  await go(p, 'settings', true)
  const row = p.locator('.adm-line').filter({ hasText: another.me.displayName })
  await row.getByRole('button', { name: /管理 / }).click()
  await click(d, '移除并交接')
  await choose(d, '接收人', viewer.displayName)
  await click(d, '确认交接并移除')
  await receipt(p, 'DELETE', endpoint + '/members/' + another.me.id, () => click(d, '移除成员'))
  assert(!(await read(endpoint + '/members')).some((x) => x.userId === another.me.id))
  const status = async () => (await read('/projects')).find((x) => x.id === id)?.status
  await click(p, '停用工作空间')
  await receipt(p, 'POST', endpoint + ':disable', () => click(d, '停用工作空间'))
  assert.equal(await status(), 'DISABLED')
  await click(p, '归档')
  await receipt(p, 'POST', endpoint + ':archive', () => click(d, '归档工作空间'))
  assert.equal(await status(), 'ARCHIVED')
  await click(p, '申请删除')
  await click(d, '登记删除请求')
  const request = await until(async () => (await saved())?.deleteRequest, '删除申请记录')
  await go(p, 'settings', true)
  assert(await btn(p, '已登记删除请求').isDisabled())
  assert.equal(await status(), 'ARCHIVED')
  await shot(p, 'archive')
  return { id, invite: invite.id, role: 'A0', handoff: viewer.id, inFlight: 0, request, archived: true }
}
async function run() {
  await check('新建独立工作空间，非成员拒绝访问，管理员仅配置专用 Bot', setup)
  if (!report.checks[0].pass) return
  await check('指令草稿、发布、绑定、解绑、历史恢复、停用和观察员限制', instructions)
  await check('经验驳回、修订、发布、引用、过期、撤回与删除申请', experience)
  await check('外部目录声明、状态与权限入口、资源分类计数和搜索', connector)
  await check('团队授权校验、按审批方式过滤、观察员隔离与撤权', permissions)
  await check('记忆按小队隔离，取消不保存，提议后仅本次并复查历史', memory)
  await check('团队用量、成员、版本与日期过滤，样本和运行活动追溯同一任务', monitor)
  await check('依赖与续办预览、定时与冷却上限、列表搜索及草稿重载', routine)
  await check('公共讨论发起记忆，回到原消息并确认归档', discussion)
  await check('真实事件派工、运行追溯、失败重试及去重', dispatch)
  await check('团队专属文件，来源版本提交和自动化成果回链', files)
  await check('当前空间设置、成员角色调整及临时标记重载', admin)
  await check('正式执行样本、无效评测链接重试、评测与提案互跳、分钟上限与撤回', evaluation)
  await check('首位邀请、空任务交接、独立空间停用归档与删除请求重载', workspace)
}
try {
  await run()
  assert.equal(version(), report.revision)
  report.pass = !report.errors.length && report.checks.every((c) => c.pass)
} catch (e) {
  report.errors.push(diagnostic(e))
} finally {
  await browser.close()
  report.finished = new Date().toISOString()
  if (existsSync(trace)) {
    const events = readFileSync(trace, 'utf8').trim().split('\n').map(JSON.parse)
    report.ids = [
      ...new Set(events.filter((x) => x.id && ['click', 'change'].includes(x.type)).map((x) => x.id)),
    ].sort()
    report.selectionOnly = [
      ...new Set(
        report.selections.filter((s) => s.changed && !report.ids.includes(s.id)).map((s) => s.id),
      ),
    ]
    for (const id of report.selectionOnly) {
      const choices = report.selections.filter((s) => s.id === id && s.changed)
      report.gaps.push({
        id,
        kind: '选项回读',
        reason: '已切换并核对当前值和可见选项，浏览器未记录可信 change，未计入直接操作。',
        labels: [...new Set(choices.map((s) => s.label))],
      })
    }
  }
  save()
  console.log('RESULT', report.pass, report.ids?.length, report.selectionOnly)
  if (!report.pass) process.exitCode = 1
}
