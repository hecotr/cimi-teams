import { chooseOption } from './key-selection.mjs'
import assert from 'node:assert/strict'
import { existsSync, mkdirSync, readFileSync, readdirSync, renameSync, writeFileSync } from 'node:fs'
import { setTimeout as sleep } from 'node:timers/promises'
import { launch } from '../browser.mjs'
import { actor, api, fixture, origin, results } from './session.mjs'

assert.equal(origin, 'https://127.0.0.1:5444')
assert.equal(process.env.CIMI_URL, origin)
assert.equal(process.env.CIMI_TRACE, '1')
const batch = Date.now().toString(36)
const output = results + 'platform-ui'
const archive = results + 'archive/platform-ui-' + batch + '/'
for (const file of [
  'observations/platform-ui.jsonl',
  ...readdirSync(results).filter((f) => /^platform-ui(?:-.*)?\.(png|json)$/.test(f)),
]) {
  if (!existsSync(results + file)) continue
  mkdirSync(archive, { recursive: true })
  renameSync(results + file, archive + file.split('/').at(-1))
}
const report = {
  pass: false,
  batch,
  origin,
  started: new Date().toISOString(),
  checks: [],
  errors: [],
  requests: [],
  selections: [],
  nonEditable: [],
  gaps: [],
  screens: [],
}
const persist = () => writeFileSync(output + '.json', JSON.stringify(report, null, 2) + '\n')
const diagnostic = (error) => String(error.message).split('\n')[0].slice(0, 420)
const browser = await launch()
const original = 'Cimi Teams 交付验收'
const name = '洞察模板验证 ' + batch
let p
const read = (path) => api(p, path)
const click = (root, name) => root.getByRole('button', { name, exact: true }).first().click()
const text = (root, name) => root.getByText(name, { exact: true }).first().waitFor()
const summary = () => p.locator('.team-switch summary')
const modal = () => p.locator('dialog[open]').last()
const field = (label) => modal().getByLabel(label).first()
async function shot(label) {
  const file = 'platform-ui-' + label + '.png'
  await p.screenshot({ path: results + file, animations: 'disabled' })
  report.screens.push(file)
}
async function check(name, run) {
  const row = { name, pass: false, started: new Date().toISOString() }
  report.checks.push(row)
  console.log('CHECK', name)
  try {
    row.evidence = await run()
    row.pass = true
    console.log('PASS', name)
  } catch (error) {
    row.error = diagnostic(error)
    throw error
  } finally {
    row.finished = new Date().toISOString()
    persist()
  }
}
async function until(run, label) {
  for (let i = 0; i < 100; i++) {
    const out = await run()
    if (out) return out
    await sleep(190)
  }
  throw Error(
    '等待服务回读超时 ' + label + ' ' + JSON.stringify(report.requests.filter((r) => r.status >= 400)),
  )
}
const selectConfig = (value, label) => choose(field('初始配置'), '初始配置', value, label)
async function choose(el, fieldName, value, label) {
  const before = await el.inputValue()
  const method = await chooseOption(el, value, label)
  const row = await el.evaluate((x) => ({
    id: x.closest('[data-audit]')?.dataset.audit,
    field: x.labels?.[0]?.firstChild?.textContent,
    label: x.selectedOptions[0].label,
    value: x.value,
  }))
  assert.equal(row.field, fieldName)
  assert.equal(row.value, value)
  assert.equal(row.label, label)
  report.selections.push({ ...row, method, changed: before !== value })
}
async function submit(method, path, action) {
  const [res] = await Promise.all([
    p.waitForResponse(
      (r) => r.request().method() === method && new URL(r.url()).pathname.startsWith('/api/v1' + path),
    ),
    action(),
  ])
  const body = await res.json()
  assert.equal(body.code, 'OK', method + ' ' + path + ' ' + body.code)
  return body.data
}
async function botResource() {
  const title = '退货明细复核规范 ' + batch
  const content = '按门店汇总有效订单，列明退货单数和核对口径。'
  const library = '/projects/' + report.project + '/library'
  await p.goto(origin + '/#/assets')
  await click(p, '新增资源')
  const box = p.locator('.av5-pane')
  await box.getByLabel('名称').first().fill(title)
  await box.getByLabel('来源').first().fill('验收样例')
  await box.getByLabel('内容与适用条件').fill(content)
  await click(box, '确认发布')
  const entry = await submit('PUT', library + '/RESOURCE/', () => click(modal(), '发布'))
  const saved = (await read(library)).find((x) => x.key === entry.key)
  assert.equal(saved.value.content.title, title)
  assert.equal(saved.value.content.content, content)
  assert.equal(saved.value.content.status, '已发布')
  report.resource = { key: entry.key, title }
  return report.resource
}
async function createBot() {
  const title = '门店复核员 ' + batch
  const job = '核对有效订单和退货单，解释差异'
  const instructions = '只按获准的门店明细核算，将退货单数和分母分列。'
  const list = () => read('/agents?projectId=' + report.project)
  const before = await list()
  const page = p.locator('.v5-builder')
  const input = (label) => page.getByLabel(label).first()
  const preview = () => click(page, '预览配置')
  await p.goto(origin + '/#/bots')
  await click(p, '添加 Bot')
  await page.getByText('用一句话创建', { exact: true }).click()
  await page.locator('.builder-prompt textarea').fill('临时描述，返回时尚未生成')
  await click(page, '返回')
  await text(page, '手动创建')
  await click(page, '返回')
  await p.locator('.v5-directory').waitFor()
  assert.equal((await list()).length, before.length)
  await click(p, '添加 Bot')
  await page.getByText('手动创建', { exact: true }).click()
  await preview()
  await text(page, '请填写名称和专业职责')
  await input('Bot 名称').fill('数据分析师')
  await input('专业职责').fill(job)
  await preview()
  await text(page, '名称已被使用，请换一个名称')
  await input('Bot 名称').fill(title)
  await input('专业指令').fill(instructions)
  const picker = page.locator('.builder-fields .picker')
  const picture = picker.locator('summary .avatar svg')
  const originalAvatar = await picture.innerHTML()
  await picker.locator('summary').click()
  const choice = picker.locator('button').filter({ hasText: '数据分析师' })
  const icon = await choice.locator('.avatar svg').innerHTML()
  await choice.click()
  assert.notEqual(icon, originalAvatar)
  assert.equal(await picture.innerHTML(), icon)
  assert.equal(await picker.getAttribute('open'), null)
  const scope = input('Bot 可见范围')
  assert.equal(await scope.inputValue(), 'private')
  await choose(scope, 'Bot 可见范围', 'workspace', '工作空间成员')
  await choose(scope, 'Bot 可见范围', 'private', '仅自己')
  await choose(scope, 'Bot 可见范围', 'workspace', '工作空间成员')
  for (const [field, value] of [
    ['执行服务', 'Teams 内置核算'],
    ['默认执行环境', '本机 Teams 服务'],
  ]) {
    const row = await input(field).evaluate((x) => ({
      id: x.closest('[data-audit]')?.dataset.audit,
      value: x.value,
      readOnly: x.readOnly,
      disabled: x.disabled,
    }))
    assert.equal(row.value, value)
    assert(row.readOnly)
    const reason = '独立部署固定' + field + '为“' + value + '”，创建页为只读输入框。'
    report.nonEditable.push({ ...row, field, reason })
    report.gaps.push({ id: row.id, kind: '只读', reason })
  }
  const skills = ['资料检索', '独立复核']
  for (const label of skills) {
    const skill = page.getByRole('button', { name: label, exact: true })
    assert.equal(await skill.getAttribute('aria-pressed'), 'false')
    await skill.click()
    assert.equal(await skill.getAttribute('aria-pressed'), 'true')
  }
  const source = page.locator('.resource-choices button').filter({ hasText: report.resource.title })
  await source.click()
  assert.equal(await source.getAttribute('aria-pressed'), 'true')
  await shot('bot-fields')
  await preview()
  await text(page, skills.join('、'))
  await text(page, '授权上限 A1 · ' + report.resource.title)
  await text(page, instructions)
  assert.equal((await list()).length, before.length)
  await click(page.locator('.builder-footer'), '返回修改')
  assert.equal(await scope.inputValue(), 'workspace')
  assert.equal(await picture.innerHTML(), icon)
  assert.equal(await source.getAttribute('aria-pressed'), 'true')
  await preview()
  await shot('bot-preview')
  const bot = await submit('POST', '/agents', () => click(page, '确认创建 Bot'))
  await p.waitForURL(/#\/bot\//)
  const agents = await list()
  assert.equal(agents.length, before.length + 1)
  const actual = agents.find((x) => x.id === bot.id)
  assert.equal(actual.scope.projectId, report.project)
  assert.equal(actual.scope.privateUserId, null)
  assert.equal(actual.name, title)
  assert.equal(actual.description, job)
  assert.equal(actual.instructions, instructions)
  assert.equal(actual.model, 'teams-calculator')
  assert.equal(actual.status, 'ACTIVE')
  assert(!(await read('/agents?projectId=' + fixture().projectId)).some((x) => x.id === bot.id))
  const directory = (await read('/me/workbench/views?projectId=' + report.project)).DIRECTORY.content
  const entry = directory.bots.find((x) => x.remoteId === bot.id)
  assert.equal(entry.avatar, 'data')
  assert.equal(entry.scope, 'workspace')
  assert.deepEqual(entry.skills, skills)
  assert.deepEqual(entry.access, [report.resource.key])
  await p.goto(origin + '/#/bots')
  await p.reload()
  await summary().filter({ hasText: name }).waitFor()
  const row = p.locator('.directory-row').filter({ hasText: title })
  await text(row, skills.join(' · '))
  assert.equal(await row.locator('.directory-name .avatar svg').innerHTML(), icon)
  assert.equal(await row.getByText('仅自己', { exact: true }).count(), 0)
  await click(row, '详情')
  await click(modal(), '编辑 Agent')
  assert.equal(await input('专业指令').inputValue(), instructions)
  assert.equal(await picture.innerHTML(), icon)
  assert.equal(await source.getAttribute('aria-pressed'), 'true')
  assert.equal(await scope.count(), 0)
  await shot('bot-reloaded')
  await click(page.locator('.builder-footer'), '取消')
  await p.locator('.v5-directory').waitFor()
  return {
    id: bot.id,
    projectId: actual.scope.projectId,
    privateUserId: actual.scope.privateUserId,
    model: actual.model,
    version: actual.currentVersionNo,
    skills,
    resource: report.resource.key,
    avatar: entry.avatar,
    scope: entry.scope,
    agentsBefore: before.length,
    agentsAfter: agents.length,
  }
}
const status = async () => (await p.request.get(origin + '/auth/status')).json()
const prefs = async () => (await read('/me/workbench/views')).PREFERENCES?.content
async function restore() {
  await summary().waitFor()
  if ((await summary().innerText()).trim() !== original) {
    await summary().click()
    await click(p.locator('.team-switch'), original)
  }
  await summary().filter({ hasText: original }).waitFor()
  if (report.project)
    await until(async () => (await prefs())?.teamId === report.startKey, '回切原验收项目')
  await p.reload()
  await summary().filter({ hasText: original }).waitFor()
  assert.equal((await status()).revision, report.revision)
  return { projectId: fixture().projectId, name: original }
}
try {
  p = await actor(browser, 'owner')
  p.setDefaultTimeout(18000)
  p.on('pageerror', (e) => report.errors.push(diagnostic(e)))
  p.on('response', (r) => {
    const path = new URL(r.url()).pathname
    const method = r.request().method()
    if (path.startsWith('/api/v1/') && (method !== 'GET' || r.status() >= 400))
      report.requests.push({ path, method, status: r.status() })
  })
  const release = await status()
  assert.equal(release.mode, 'acceptance')
  report.revision = release.revision
  await check('平台权限、原验收空间和新项目重名校验', async () => {
    const me = await read('/me')
    assert(me.roles.includes('SUPER_ADMIN'))
    assert.equal(me.id, fixture().users.owner)
    const projects = await read('/projects')
    const start = projects.find((pr) => pr.id === fixture().projectId)
    assert.equal(start.name, original)
    assert(!projects.some((pr) => pr.name === name))
    report.startKey = start.externalRef?.startsWith('v5:') ? start.externalRef.slice(3) : start.id
    await summary().filter({ hasText: original }).waitFor()
    return { role: 'SUPER_ADMIN', original: start.id }
  })
  await check('产品与研发协作模板、空白配置和按用途推荐两种规则', async () => {
    await p.goto(origin + '/#/workspaces')
    await click(p, '模板')
    const card = p.locator('.adm-line').filter({ hasText: '产品与研发协作' })
    await click(card, '使用模板')
    assert.equal(await field('初始配置').inputValue(), 'design')
    assert(await field('私人助理').isDisabled())
    await selectConfig('', '空白工作空间')
    await selectConfig('design', '产品与研发协作')
    await selectConfig('', '空白工作空间')
    await field('工作空间名称').fill(original)
    assert(await modal().getByRole('button', { name: '预览配置' }).isDisabled())
    await field('工作空间名称').fill('')
    await field('工作空间用途').fill('核对交付里程碑和上线范围')
    await click(modal(), '根据用途推荐')
    assert.equal(await field('工作空间名称').inputValue(), '产品交付组')
    assert.equal(await field('工作空间规则').inputValue(), '先明确交付要求，重要改动独立评审。')
    await field('工作空间名称').fill('')
    await field('工作空间用途').fill('分析脱敏的用户反馈数据')
    await click(modal(), '根据用途推荐')
    assert.equal(await field('工作空间名称').inputValue(), '用户洞察组')
    assert.equal(await field('初始配置').inputValue(), 'design')
    report.rules = await field('工作空间规则').inputValue()
    assert.equal(report.rules, '使用脱敏数据，注明样本和观察范围，发布前人工复核。')
    await field('工作空间名称').fill(name)
    await field('工作空间规划额度').fill('780')
    await click(modal(), '预览配置')
    await text(modal(), name)
    await text(modal(), report.rules)
    await text(modal(), '成员可见 · A1 · 780 规划额度')
    const names = (await modal().locator('dd').nth(1).innerText()).split('、')
    assert(names.includes('产品专家') && names.includes('体验设计师') && names.includes('开发工程师'))
    report.preview = names
    await shot('preview')
    return { name, rules: report.rules, template: 'design', bots: names }
  })
  await check('确认创建并核对服务端项目、成员、Bot、小队和权限', async () => {
    const [res] = await Promise.all([
      p.waitForResponse(
        (r) => r.url() === origin + '/api/v1/projects' && r.request().method() === 'POST',
      ),
      click(modal(), '创建并进入'),
    ])
    const body = await res.json()
    assert.equal(body.code, 'OK')
    const project = body.data
    report.project = project.id
    assert.equal(project.ownerUserId, fixture().users.owner)
    assert.equal(project.name, name)
    assert.equal(project.description, '分析脱敏的用户反馈数据')
    await summary().filter({ hasText: name }).waitFor()
    const key = project.externalRef.slice(3)
    await until(async () => (await prefs())?.teamId === key, '当前工作空间')
    const saved = await read('/me/workbench/views?projectId=' + project.id)
    const visible = saved.WORKSPACE.content
    assert.equal(visible.rules, report.rules)
    assert.equal(visible.budget, 780)
    assert.equal(visible.defaultAuth, 'A1')
    const members = await read('/projects/' + project.id + '/members')
    assert.deepEqual(
      members.map((m) => [m.userId, m.role]),
      [[fixture().users.owner, 'OWNER']],
    )
    const agents = (await read('/agents?projectId=' + project.id)).filter(
      (b) => b.scope?.projectId === project.id,
    )
    assert.deepEqual(agents.map((b) => b.name).sort(), [...report.preview].sort())
    const teams = (await read('/teams?scope=MINE&projectId=' + project.id)).filter(
      (t) => t.projectId === project.id,
    )
    assert.deepEqual(
      teams.map((t) => t.name).sort(),
      ['产品设计专家团', '研发小队', '用户研究组', '平台研发团队', '经营分析团队', '安全评审组'].sort(),
    )
    const roster = []
    for (const team of teams) {
      const [members, grants, jobs] = await Promise.all([
        read('/teams/' + team.id + '/members'),
        read('/teams/' + team.id + '/resource-grants'),
        read('/tasks?rootOnly=true&teamId=' + team.id),
      ])
      const leader = members.find((m) => m.leader)
      assert(leader && agents.some((a) => a.id === leader.agentDefinitionId))
      assert.equal(grants.length, 0)
      assert.equal(jobs.length, 0)
      roster.push({
        id: team.id,
        name: team.name,
        leader: leader.id,
        members: members.length,
        grants: grants.length,
        tasks: jobs.length,
      })
    }
    assert.equal((await read('/projects/' + project.id + '/library')).length, 0)
    await p.reload()
    await summary().filter({ hasText: name }).waitFor()
    await p.goto(origin + '/#/settings')
    await text(p, report.rules)
    await shot('saved')
    return {
      project: project.id,
      bots: agents.map((b) => b.id),
      teams: roster,
      members: members.length,
      library: 0,
    }
  })
  await check('在独立项目发布并回读 Bot 可引用的复核规范', botResource)
  await check('返回创建方式、头像与技能、资料引用、范围切换及工作空间 Bot 发布重载', createBot)
} catch (e) {
  report.errors.push(diagnostic(e))
  console.error(diagnostic(e))
  if (p) await shot('failed').catch(() => {})
} finally {
  if (p)
    try {
      await check('切回原验收项目并重载', restore)
    } catch (e) {
      report.errors.push(diagnostic(e))
    }
  await browser.close()
  report.finished = new Date().toISOString()
  const observations = results + 'observations/platform-ui.jsonl'
  if (existsSync(observations)) {
    const events = readFileSync(observations, 'utf8').trim().split('\n').filter(Boolean).map(JSON.parse)
    report.ids = [
      ...new Set(events.filter((e) => e.id && ['click', 'change'].includes(e.type)).map((e) => e.id)),
    ].sort()
    report.selectionOnly = [
      ...new Set(
        report.selections.filter((s) => s.changed && !report.ids.includes(s.id)).map((s) => s.id),
      ),
    ]
    for (const id of report.selectionOnly) {
      report.gaps.push({
        id,
        kind: '选项回读',
        reason: '已切换并核对选中值与选项文字，观察器没有记录可信 change。',
        labels: [...new Set(report.selections.filter((s) => s.id === id).map((s) => s.label))],
      })
    }
  }
  report.pass =
    report.checks.length === 6 &&
    !report.errors.length &&
    report.checks.every((c) => c.pass) &&
    !report.requests.some((r) => r.status >= 400)
  persist()
  console.log(
    'RESULT',
    report.pass,
    report.revision,
    report.errors,
    report.requests.filter((r) => r.status >= 400),
  )
  if (!report.pass) process.exitCode = 1
}
