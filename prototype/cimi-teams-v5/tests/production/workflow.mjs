import assert from 'node:assert/strict'
import { writeFile } from 'node:fs/promises'
import { setTimeout as sleep } from 'node:timers/promises'
import { launch } from '../browser.mjs'
import { actor, fixture, origin, results } from './session.mjs'

const { projectId, users } = await fixture()
const batch = 'wf-' + Date.now().toString(36)
const browser = await launch()
const report = { batch, versions: [], sessions: [], stages: [] }
const button = (page, name) => page.getByRole('button', { name, exact: true })
const field = (page, text) =>
  page.locator('label.field').filter({ hasText: text }).locator('input,textarea,select')
async function call(page, path, data, expected = 200, method = data === undefined ? 'GET' : 'POST') {
  const response = await page.request.fetch(origin + '/api/v1' + path, { method, data })
  const result = await response.json()
  assert.equal(
    response.status(),
    expected,
    [method, path, result.code, result.message, result.traceId].join(' '),
  )
  if (expected !== 200) return result
  assert.equal(result.code, 'OK', result.message)
  return result.data
}
async function eventually(read) {
  const end = Date.now() + 15000
  do {
    const result = await read()
    if (result) return result
    await sleep(200)
  } while (Date.now() < end)
  throw Error('等待服务记录超时 ' + read)
}
let page
try {
  page = await actor(browser, 'owner')
  const member = await actor(browser, 'dev')
  const guest = await actor(browser, 'guest')
  const errors = []
  page.on('pageerror', (e) => errors.push(e.message))
  const get = (path) => call(page, path)
  const post = (path, data) => call(page, path, data)
  const team = await post('/teams', { projectId, name: '发布交接 · ' + batch, clientKey: batch })
  const base = '/teams/' + team.id
  const path = base + '/collab-definition/versions'
  report.team = team.id
  const agents = []
  for (const [index, name] of ['交付工程师', '测试工程师'].entries()) {
    const bot = await post('/agents', {
      projectId,
      clientKey: batch + '-' + index,
      personal: false,
      name: name + ' · ' + batch,
      providerCode: 'OPENCODE_ACP',
      model: 'teams-calculator',
      instructions: '核对交付与回归清单，存在风险时说明依据。',
      autoPostOutput: true,
    })
    agents.push(bot)
  }
  const people = await post(base + '/members', {
    members: [
      { type: 'HUMAN', userId: users.dev, responsibility: '业务复核' },
      ...agents.map((bot, i) => ({
        type: 'AGENT',
        agentDefinitionId: bot.id,
        displayName: bot.name,
        responsibility: i ? '回归测试' : '编码交付',
      })),
    ],
  })
  const agentsInTeam = agents.map((a) => people.find((p) => p.agentDefinitionId === a.id))
  const owner = (await get(base + '/members')).find((m) => m.userId === users.owner)
  const open = async (p) => {
    await p.goto(origin + '/#/policies')
    await p.reload()
    await field(p, '适用团队').selectOption(team.id)
    await p.locator('.rs-policy').first().waitFor()
  }
  await open(page)
  const modal = page.locator('dialog[open]').last()
  const click = (name) => button(page, name).click()
  const service = async (method, route, action, expected = 200) => {
    const [res] = await Promise.all([
      page.waitForResponse(
        (r) => r.request().method() === method && new URL(r.url()).pathname === '/api/v1' + route,
      ),
      action(),
    ])
    const body = await res.json()
    assert.equal(res.status(), expected, [route, body.code, body.message, body.traceId].join(' '))
    return body.data
  }
  await click('团队模板')
  await click('将当前团队存为模板')
  await modal.getByRole('alert').filter({ hasText: '必须指定一名 Leader' }).waitFor()
  assert.ok(await button(modal, '保存模板').isDisabled())
  await button(modal, '打开团队设置').click()
  await field(page, 'Leader · 仅 Bot').waitFor()
  await button(page.locator('.v5-builder'), '取消').click()
  await post(base + '/members/' + agentsInTeam[0].id + ':setLeader', {})
  await open(page)
  report.leaderRequired = true
  const preview = () => service('POST', path + '/preview', () => click('预览与校验'))
  const publish = async (number, mode) => {
    await click('发布 v' + number)
    const result = await service('POST', path + '/draft/publish', () => click('确认发布'))
    assert.equal(result.versionNo, number)
    assert.equal(result.mode, mode)
    assert.equal((await get(path))[0].versionId, result.versionId)
    await call(page, path + '/draft', undefined, 404)
    await button(page, '版本').waitFor()
    report.versions.push([number, mode, result.versionId])
    return result
  }
  const task = (title) =>
    post('/tasks', {
      teamId: team.id,
      title: title + ' · ' + batch,
      businessOwnerMemberId: owner.id,
      acceptorMemberId: owner.id,
      autoStart: false,
    })
  const send = async (task, version, text) => {
    const thread = '/conversations/' + task.conversationId
    const message = await post(thread + '/messages', {
      clientMsgId: 'msg-' + task.id,
      type: 'TEXT',
      interactionMode: 'NORMAL',
      content: { text },
      mentions: [],
    })
    const route = await eventually(async () =>
      (await get(thread + '/route-decisions')).find((r) => r.messageId === message.id),
    )
    const session = (await get(base + '/sessions')).find((s) => s.id === route.teamSessionId)
    assert.equal(route.ruleVersion, 'v' + version.versionNo)
    assert.equal(session.rootTaskId, task.id)
    assert.equal(session.collabDefinitionVersionId, version.versionId)
    report.sessions.push({
      task: task.id,
      message: message.id,
      id: session.id,
      route: route.ruleCode,
      versionId: session.collabDefinitionVersionId,
    })
    return route
  }
  report.presets = []
  const template = async (kind) => {
    await field(modal, '套用分工模板').selectOption({ label: kind })
    report.presets.push({ name: kind, mode: await field(modal, '组织方式').inputValue() })
  }
  await click('新建策略')
  await field(modal, '策略名称').fill('代码与文档交接 · ' + batch)
  for (const kind of ['自动选择', 'Leader 协调', 'Swarm 自主协作']) {
    await template(kind)
    const result = await preview()
    if (kind === 'Swarm 自主协作') assert.deepEqual(result.autonomy.createSubtask, ['ANY_MEMBER'])
    if (kind === 'Leader 协调') assert.ok(result.autonomy.assignTask.includes('LEADER'))
    await button(modal, '编辑').click()
  }
  await modal.getByText('用自然语言生成规则', { exact: true }).click()
  await modal.getByLabel('描述协作规则').fill('人工复核需求 → 代码交接 → 文档验收')
  await click('生成候选')
  await field(modal, '默认完成条件').fill('交接文档包含回归结果')
  await field(modal, '阶段 3').fill('代码交接')
  await service('POST', path + '/preview', () => click('预览与校验'), 400)
  await modal.getByRole('alert').waitFor()
  await field(modal, '阶段 3').fill('文档验收')
  const saved = await service('PUT', path + '/draft', () => click('保存草稿'))
  const stored = await get(path + '/draft')
  assert.equal(stored.revision, saved.revision)
  assert.deepEqual(
    stored.input.stages.map((s) => s.name),
    ['人工复核需求', '代码交接', '文档验收'],
  )
  assert.equal(stored.input.stages[0].approvalRequired, true)
  await call(member, path + '/draft', undefined, 403)
  await call(member, path + '/preview', saved.input, 403)
  await call(guest, path, undefined, 403)
  await open(page)
  await click('继续编辑草稿')
  assert.equal(await field(modal, '阶段 2').inputValue(), '代码交接')
  const p1 = await preview()
  await modal.getByText('校验通过', { exact: true }).waitFor()
  await page.screenshot({ path: results + 'workflow-preview.png', animations: 'disabled' })
  report.draft = {
    revision: stored.revision,
    stages: stored.input.stages.map((x) => x.name),
    defaults: p1.defaults,
  }
  assert.equal(p1.defaults.acceptanceMode, 'MANUAL')
  const v1 = await publish(1, 'STAGED')
  const old = await task('客户端修复交接')
  assert.equal(old.completionCriteria, '交接文档包含回归结果')
  assert.equal(old.acceptanceMode, 'MANUAL')
  const oldStage = '/tasks/' + old.id + '/stage'
  const first = await get(oldStage)
  assert.equal(first.versionId, v1.versionId)
  await call(page, oldStage + '/ADVANCE?revision=' + first.progress.revision, {}, 409)
  await call(member, oldStage + '/APPROVE?revision=' + first.progress.revision, {}, 403)
  const copy = await service('POST', path + '/' + v1.versionId + '/copy', () => click('复制'))
  await call(page, path + '/draft?revision=' + saved.revision, stored.input, 409, 'PUT')
  assert.equal((await get(path + '/draft')).revision, copy.revision)
  report.blocked = {
    memberReadDraft: 403,
    memberPreview: 403,
    guestHistory: 403,
    unapprovedAdvance: 409,
    memberApprove: 403,
    staleDraft: 409,
  }
  await template('成员自主分工')
  await field(modal, '默认完成条件').fill('合并记录已核对')
  await field(modal, '默认验收').selectOption('SELF')
  await modal.getByText('分工与任务权限', { exact: true }).click()
  await modal.getByText('修改依赖', { exact: true }).locator('..').getByLabel('真人成员').uncheck()
  const p2 = await preview()
  assert.deepEqual(p2.autonomy.editDependency, [])
  const v2 = await publish(2, 'DIRECT')
  const newer = await task('合并记录检查')
  assert.equal(newer.completionCriteria, '合并记录已核对')
  assert.equal(newer.acceptanceMode, 'SELF')
  const original = await send(old, v1, '请核对本次修复的交接范围。')
  assert.deepEqual(original.targetMemberIds, [agentsInTeam[0].id])
  const direct = await send(newer, v2, '本次发布不涉及数据库变更。')
  assert.deepEqual(direct.targetMemberIds, [])
  await open(page)
  const move = async (name, action, pos) => {
    const summary = page.locator('summary').filter({ hasText: '任务与会话的锁定版本' })
    if (!(await button(page, name).isVisible())) await summary.click()
    await click(name)
    const view = await service('POST', oldStage + '/' + action, () => button(modal, name).click())
    assert.equal(view.versionId, v1.versionId)
    assert.equal(view.progress.position, pos)
    report.stages.push([action, view.progress.revision, pos])
    await button(page, '版本').waitFor()
  }
  await move('批准阶段', 'APPROVE', 0)
  await move('推进阶段', 'ADVANCE', 1)
  await move('退回上一阶段', 'ROLLBACK', 0)
  assert.equal((await get(oldStage)).progress.approved, false)
  const split = (parent, title, dependsOn = []) =>
    post('/tasks/' + parent.id + '/subtasks', { title, dependsOn })
  const a = await split(old, '修复发票导出')
  const b = await split(old, '复核交付说明', [a.id])
  assert.equal((await get('/tasks/' + b.id + '/stage')).versionId, v1.versionId)
  const c = await split(newer, '确认合并记录')
  await call(page, '/tasks/' + newer.id + '/subtasks', { title: '未获批准的依赖', dependsOn: [c.id] }, 403)
  report.inheritance = { upstream: a.id, dependent: b.id, versionId: v1.versionId, deniedDependency: 403 }
  await click('版本')
  await field(modal, '对比版本').selectOption(v1.versionId)
  const restored = await service('POST', path + '/' + v1.versionId + '/copy', () => click('载入历史版本'))
  assert.equal(restored.input.expectedVersion, 2)
  assert.deepEqual(restored.input.stages, stored.input.stages)
  await preview()
  const v3 = await publish(3, 'STAGED')
  const after = await task('历史模板重新启用')
  report.restored = { source: v1.versionId, published: v3.versionId, task: after.id }
  assert.equal((await get('/tasks/' + after.id + '/stage')).versionId, v3.versionId)
  assert.equal((await get(oldStage)).versionId, v1.versionId)
  assert.equal((await get('/tasks/' + newer.id)).acceptanceMode, 'SELF')
  await click('新建策略')
  await template('专家圆桌')
  await service('POST', path + '/preview', () => click('预览与校验'), 400)
  for (const bot of agents) await modal.getByLabel(bot.name, { exact: true }).first().check()
  await field(modal, '讨论轮数').fill('2')
  await preview()
  const v4 = await publish(4, 'ROUNDTABLE')
  const table = await task('可用性和兼容性联合评审')
  const route = await send(table, v4, '请按交付和回归顺序分别检查风险。')
  assert.equal(route.ruleCode, 'ROUNDTABLE_TURN')
  assert.deepEqual(route.targetMemberIds, [agentsInTeam[0].id])
  const state = '/team-sessions/' + route.teamSessionId + '/roundtable'
  await call(member, state + '/stop', {}, 403)
  await open(page)
  await page.locator('summary').filter({ hasText: '任务与会话的锁定版本' }).click()
  const running = await service('GET', state, () => click('查看圆桌'))
  let stopped = running
  if (running.status === 'RUNNING') {
    await click('终止圆桌')
    stopped = await service('POST', state + '/stop', () => click('确认终止'))
  }
  assert.ok(['STOPPED', 'COMPLETED'].includes(stopped.status))
  assert.deepEqual(await get(state), stopped)
  report.roundtable = stopped.status
  await click('复制')
  await button(modal, '取消').click()
  await click('删除团队草稿')
  await service('DELETE', path + '/draft', () => click('删除草稿'))
  await call(page, path + '/draft', undefined, 404)
  assert.equal((await get(path))[0].versionId, v4.versionId)
  report.draft.discardedCopy = true
  await open(member)
  assert.equal(await button(member, '新建策略').count(), 0)
  await button(member, '版本').click()
  assert.equal(await button(member, '载入历史版本').count(), 0)
  await click('团队模板')
  await click('将当前团队存为模板')
  const templateName = '交接岗位 · ' + batch
  await field(modal, '模板名称').fill(templateName)
  const structure = await service('POST', '/team-templates', () => click('保存模板'))
  assert.equal(structure.visibility, 'PRIVATE')
  const projectTemplates = '/projects/' + projectId + '/team-templates'
  assert.equal(
    (await call(member, projectTemplates)).some((t) => t.id === structure.id),
    false,
  )
  assert.equal(structure.draft.roles.length, 4)
  const raw = JSON.stringify(structure.draft)
  for (const privateValue of [
    users.owner,
    users.dev,
    ...people.map((m) => m.id),
    ...agents.map((a) => a.id),
    ...report.sessions.map((s) => s.message),
  ]) {
    assert.ok(!raw.includes('"' + privateValue + '"'), '模板不得复制原始成员或消息 ID')
  }
  await modal
    .getByText(templateName + ' · v1', { exact: true })
    .locator('..')
    .getByRole('button', { name: '使用模板' })
    .click()
  await field(modal, '新团队名称').fill('交接模板副本 · ' + batch)
  assert.ok(await button(modal, '创建团队').isDisabled())
  await field(modal, '业务复核').selectOption(users.reviewer)
  await field(modal, '编码交付').selectOption(agents[1].id)
  await field(modal, '回归测试').selectOption(agents[0].id)
  await click('创建团队')
  const clone = await service('POST', projectTemplates + '/' + structure.id + '/teams', () =>
    click('确认创建'),
  )
  const cloneRoster = await get('/teams/' + clone.id + '/members')
  assert.equal(cloneRoster.length, 4)
  assert.equal(cloneRoster.find((m) => m.leader).agentDefinitionId, agents[1].id)
  assert.ok(cloneRoster.some((m) => m.userId === users.reviewer))
  assert.ok(!cloneRoster.some((m) => m.userId === users.dev))
  const [rule] = await get('/teams/' + clone.id + '/collab-definition/versions')
  assert.equal(rule.mode, 'ROUNDTABLE')
  assert.deepEqual(
    rule.roundtable.participants,
    agents.toReversed().map((a) => cloneRoster.find((m) => m.agentDefinitionId === a.id).id),
  )
  assert.equal((await get('/teams/' + clone.id + '/sessions')).length, 0)
  assert.equal((await get('/tasks?teamId=' + clone.id)).length, 0)
  await click('刷新团队列表')
  await field(page, '适用团队').selectOption(clone.id)
  await button(page, '版本').waitFor()
  await page.setViewportSize({ width: 390, height: 844 })
  await click('版本')
  await modal.getByText('当前 v1', { exact: true }).waitFor()
  assert.ok(
    await modal.evaluate(
      (el) =>
        el.getBoundingClientRect().right <= window.innerWidth + 1 && el.scrollWidth <= el.clientWidth + 1,
    ),
    '手机版本对照超出视口',
  )
  await page.screenshot({ path: results + 'workflow-mobile.png', animations: 'disabled' })
  report.mobile = { width: 390, height: 844, dialogFits: true }
  assert.deepEqual(errors, [])
  report.template = { id: structure.id, team: clone.id, versionId: rule.versionId }
  await writeFile(results + 'workflow.json', JSON.stringify(report, null, 2) + '\n')
  console.log('PASS Cimi Teams workflow', JSON.stringify(report))
} catch (e) {
  console.error('FAIL workflow', JSON.stringify(report), await page?.locator('.rs-error').allTextContents())
  throw e
} finally {
  await browser.close()
}
