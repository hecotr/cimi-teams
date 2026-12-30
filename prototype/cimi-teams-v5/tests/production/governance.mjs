// Run against the private production profile with tests/production/session.mjs.
import { chooseOption } from './key-selection.mjs'
import assert from 'node:assert/strict'
import { writeFile } from 'node:fs/promises'
import { setTimeout as sleep } from 'node:timers/promises'
import { launch } from '../browser.mjs'
import { origin, actor, api, fixture, results } from './session.mjs'

const f = fixture()
const batch = 'governance-' + Date.now().toString(36)
const browser = await launch()
const errors = []
const report = {
  batch,
  fixture: f.run,
  startedAt: new Date().toISOString(),
  access: [],
  receipts: [],
  controls: [],
}
const button = (p, name) => p.getByRole('button', { name, exact: true })
const field = (p, name) => p.locator('label.field').filter({ hasText: name }).locator('input,select')
const dialog = (p) => p.locator('dialog[open]').last()
const waitText = (p, text) => p.getByText(text, { exact: true }).first().waitFor()
const selectTeam = (p, id) => p.getByLabel('治理团队', { exact: true }).selectOption(id)
async function visit(p, path, team) {
  await p.goto(origin + '/#/' + path)
  await p.reload()
  await selectTeam(p, team)
}
async function eventually(label, read) {
  const end = Date.now() + 45000
  while (Date.now() < end) {
    const result = await read()
    if (result) return result
    await sleep(300)
  }
  throw Error('等待服务超时 ' + label)
}
async function rejected(p, role, path, expected = 403, method = 'GET', data) {
  const r = await p.request.fetch(origin + '/api/v1' + path, { method, data })
  const body = await r.json()
  assert.equal(r.status(), expected, [role, method, path, r.status(), body.code].join(' '))
  assert.notEqual(body.code, 'OK')
  report.access.push({ role, method, path, status: r.status(), code: body.code })
}
async function submitted(p, path, method, label, expected = 200) {
  const [response] = await Promise.all([
    p.waitForResponse((r) => r.url() === origin + '/api/v1' + path && r.request().method() === method),
    button(dialog(p), label).click(),
  ])
  const body = await response.json()
  assert.equal(response.status(), expected, [method, path, body.code, body.message].join(' '))
  if (expected === 200) {
    assert.equal(body.code, 'OK')
    await dialog(p).waitFor({ state: 'hidden' })
  }
  return body.data
}
async function screen(p, name) {
  await p.evaluate(() => document.fonts.ready)
  const file = 'governance-' + name + '.png'
  await p.screenshot({ path: results + file, animations: 'disabled' })
  assert.ok(
    await p.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth + 1),
    '页面发生横向滚动 ' + name,
  )
  ;(report.screens ??= []).push(file)
}

let owner
try {
  owner = await actor(browser, 'owner')
  const developer = await actor(browser, 'dev')
  const guest = await actor(browser, 'guest')
  for (const page of [owner, developer, guest]) page.on('pageerror', (e) => errors.push(e.message))
  const get = (path) => api(owner, path)
  const post = (path, data) => api(owner, path, 'POST', data)
  const team = await post('/teams', { projectId: f.projectId, clientKey: batch, name: '零售核算 · ' + batch })
  report.team = team.id
  const base = '/teams/' + team.id
  const budget = base + '/token-budget'
  const grants = base + '/resource-grants'
  const [agent] = await post(base + '/members', {
    members: [
      {
        type: 'AGENT',
        agentDefinitionId: f.agentId,
        displayName: '门店核算员',
        responsibility: '核对每批台账汇总',
      },
    ],
  })
  await post(base + '/members/' + agent.id + ':setLeader')
  const channel = (await get('/conversations?type=TEAM_CHANNEL&teamId=' + team.id)).find(
    (x) => x.defaultChannel,
  )
  assert.ok(channel && channel.teamId === team.id)
  const messages = '/conversations/' + channel.id + '/messages'
  const send = (n, returns) =>
    post(messages, {
      clientMsgId: batch + '-' + n,
      type: 'TEXT',
      interactionMode: 'NORMAL',
      content: {
        text: '请核对第 ' + n + ' 批退货率\n门店,有效订单,退货单\n南京,60,' + returns + '\n苏州,40,3',
      },
      mentions: [{ targetType: 'MEMBER', memberId: agent.id }],
    })
  async function receipt(message, total) {
    const reply = await eventually('核对回复 ' + message.id, async () =>
      (await get(messages + '?afterSeq=' + message.seq)).items.find(
        (x) =>
          x.activationId && x.contentText?.includes('合计 ' + total + ' / 100，退货率 ' + total + '.00%'),
      ),
    )
    const { activation, triggers, timeline } = await get('/activations/' + reply.activationId)
    assert.equal(activation.finalMessageId, reply.id)
    assert.equal(activation.status, 'SUCCEEDED')
    assert.ok(triggers.some((x) => x.triggerRefId === message.id))
    report.receipts.push({
      question: message.id,
      reply: reply.id,
      activation: activation.id,
      expected: total + '%',
      activeExecMs: activation.activeExecMs,
      timeline: timeline.map((x) => x.status),
    })
    return activation
  }
  await visit(owner, 'monitor', team.id)
  const modal = dialog(owner)
  const click = (label) => button(owner, label).click()
  const openBudget = () => click('调整预算')
  const saveBudget = (path = budget, status) => submitted(owner, path, 'PUT', '保存预算', status)
  const setCaps = async (tokens, turns, ms) => {
    await openBudget()
    await field(modal, '累计预算').fill(String(tokens))
    await field(modal, '累计调用次数').fill(String(turns))
    await field(modal, '累计活跃时长').fill(String(ms))
  }
  const quota = await get('/admin/quota')
  const high = Math.max(1000000000, quota.globalTokens ?? 0) + 1
  try {
    await click('平台额度')
    await field(modal, '平台总额').fill(String(high))
    const fallback = Math.max(900000000, quota.defaultTeamTokens ?? 0) + 1
    await field(modal, '团队默认额度').fill(String(fallback))
    const changed = await submitted(owner, '/admin/quota', 'PUT', '保存平台额度')
    assert.equal((await get('/admin/quota')).globalTokens, high)
    assert.equal((await get('/admin/quota')).defaultTeamTokens, fallback)
    assert.equal(changed.version, quota.version + 1)
    await rejected(owner, 'owner', '/admin/quota', 409, 'PUT', quota)
    await click('平台额度')
    await field(modal, '平台总额').fill(String(quota.globalTokens ?? ''))
    await field(modal, '团队默认额度').fill(String(quota.defaultTeamTokens ?? ''))
    await submitted(owner, '/admin/quota', 'PUT', '保存平台额度')
  } finally {
    const latest = await get('/admin/quota')
    if (latest.globalTokens === high && latest.version === quota.version + 1)
      await api(owner, '/admin/quota', 'PUT', { ...quota, version: latest.version })
  }
  const restored = await get('/admin/quota')
  assert.equal(restored.globalTokens ?? null, quota.globalTokens ?? null)
  assert.equal(restored.defaultTeamTokens ?? null, quota.defaultTeamTokens ?? null)
  report.quota = { before: quota.version, after: restored.version, restored: true }
  await setCaps(9000, 0, 60000)
  assert.ok(await button(modal, '保存预算').isDisabled())
  await field(modal, '累计调用次数').fill('1')
  const first = await saveBudget()
  assert.equal(first.execution.turns, 1)
  assert.equal(first.execution.activeExecMs, 60000)
  await openBudget()
  await field(modal, '累计预算').fill('9200')
  const concurrent = await api(owner, budget, 'PUT', { tokens: 9100, expectedVersion: first.version })
  assert.equal(concurrent.execution.turns, 1, '仅修改 Token 不得清除调用次数限制')
  await saveBudget(budget, 409)
  await modal.getByText(/预算版本已变更/).waitFor()
  assert.ok(await button(modal, '保存预算').isDisabled())
  await button(modal, '取消').click()
  assert.equal((await get(budget)).tokens, 9100)
  await rejected(owner, 'owner', budget, 400, 'PUT', {
    tokens: 1,
    execution: { turns: 0 },
    expectedVersion: concurrent.version,
  })
  const firstRun = await receipt(await send(1, 2), 5)
  const waiting = await send(2, 7)
  const blocked = await eventually('派发被拦截并产生预算待办', async () => {
    const v = await get(budget)
    return v.todoId && v
  })
  assert.equal(blocked.turnsUsed, 1)
  assert.equal((await get(base + '/usage')).turnCount, 1)
  assert.equal((await get(base + '/activations')).length, 1)
  const todo = await get('/todos/' + blocked.todoId)
  assert.equal(todo.status, 'OPEN')
  assert.equal(todo.targetId, blocked.id)
  assert.equal(todo.assigneeUserId, f.users.owner)
  await click('刷新数据')
  await owner.getByText(/调用次数预算已用尽/).waitFor()
  await owner.getByText(new RegExp(blocked.todoId)).waitFor()
  assert.match(await owner.getByRole('meter').getAttribute('aria-valuetext'), /调用次数 1 \/ 1/)
  await screen(owner, 'blocked')
  await setCaps(9100, 5, 60000)
  const expanded = await saveBudget()
  assert.ok(!expanded.todoId)
  assert.equal((await get('/todos/' + blocked.todoId)).decision, 'APPROVE')
  const resumed = await receipt(waiting, 10)
  assert.notEqual(resumed.id, firstRun.id)
  const usage = await get(base + '/usage')
  assert.equal(usage.turnCount, 2)
  assert.equal(usage.totalTokens, usage.totalInputTokens + usage.totalOutputTokens)
  assert.equal(usage.totalActiveExecMs, firstRun.activeExecMs + resumed.activeExecMs)
  report.budget = {
    id: blocked.id,
    todo: todo.id,
    turnsBefore: blocked.turnsUsed,
    turnsAfter: usage.turnCount,
    version: expanded.version,
    usage,
  }
  report.controls.push(
    '平台额度写入与恢复',
    '预算正整数校验',
    '预算版本冲突与旧客户端兼容',
    '已结算调用上限',
    '拦截待办',
    '增额后原消息自动恢复',
  )
  assert.ok(usage.totalActiveExecMs > 0)
  await setCaps(9100, 5, usage.totalActiveExecMs)
  await saveBudget()
  const third = await send(3, 10)
  const timeBlock = await eventually('活跃执行时长拦截', async () => {
    const current = await get(budget)
    return current.todoId && current
  })
  assert.equal(timeBlock.activeMsUsed, usage.totalActiveExecMs)
  assert.equal(timeBlock.turnsUsed, 2)
  await click('刷新数据')
  await owner.getByText(/活跃执行时长预算已用尽/).waitFor()
  await setCaps(9400, 6, usage.totalActiveExecMs)
  const stillBlocked = await saveBudget()
  assert.equal(stillBlocked.todoId, timeBlock.todoId)
  assert.equal((await get('/todos/' + timeBlock.todoId)).status, 'OPEN')
  await setCaps(9400, 6, 60000)
  await saveBudget()
  assert.equal((await get('/todos/' + timeBlock.todoId)).decision, 'APPROVE')
  await receipt(third, 13)
  const finalUsage = await get(base + '/usage')
  assert.equal(finalUsage.turnCount, 3)
  report.duration = { ms: timeBlock.activeMsUsed, todo: timeBlock.todoId, after: finalUsage }
  report.controls.push('活跃执行时长硬上限', '调整非受限维度不能放行', '解除时长限制后恢复')
  await click('刷新记录')
  const search = owner.getByLabel('搜索团队、执行编号或状态')
  await search.fill(resumed.id)
  await owner
    .locator('button.adm-line')
    .filter({ hasText: resumed.id.slice(0, 8) })
    .click()
  await waitText(modal, '回复编号 ' + resumed.finalMessageId)
  await button(modal, '核对最新状态').click()
  await waitText(modal, '回复编号 ' + resumed.finalMessageId)
  await screen(owner, 'execution')
  await button(modal, '关闭').click()
  const members = await get(base + '/members')
  const me = members.find((x) => x.userId === f.users.owner)
  const root = await post('/tasks', {
    teamId: team.id,
    title: '复核两批退货率 ' + batch,
    businessOwnerMemberId: me.id,
    acceptorMemberId: me.id,
    acceptanceMode: 'MANUAL',
    autoStart: false,
  })
  await click('刷新数据')
  await owner.getByLabel('用量范围').selectOption(root.id)
  await waitText(owner, '任务消耗')
  await setCaps(1000, 4, 50000)
  const taskPath = budget + '?rootTaskId=' + root.id
  const taskBudget = await saveBudget(taskPath)
  assert.equal((await get(taskPath)).id, taskBudget.id)
  assert.equal((await get(budget)).id, first.id)
  assert.notEqual(taskBudget.id, first.id)
  assert.equal((await get('/tasks/' + root.id + '/usage')).scopeId, root.id)
  await click('运行活动')
  await owner.getByLabel('搜索任务或事件').fill(root.id)
  await owner.locator('button.adm-job').filter({ hasText: root.title }).click()
  await waitText(modal, root.id)
  await button(modal, '关闭').click()
  await click('异常与恢复')
  await waitText(owner, '平台消息处理')
  await waitText(owner, '团队防护事件')
  await click('交付效能')
  await owner.getByLabel('按更新时间筛选').selectOption('7')
  await owner.getByLabel('工作成员或小队').selectOption(me.id)
  await waitText(owner, '目标交付成功率')
  await owner.getByText(/已筛选 1 项根任务/).waitFor()
  assert.match(await owner.locator('.adm-line').filter({ hasText: '目标交付成功率' }).innerText(), /未知/)
  await click('统计口径')
  await modal.getByText(/仅统计通过或驳回/).waitFor()
  await button(modal, '关闭').click()
  const taskBase = '/tasks/' + root.id
  await post(taskBase + ':start', { expectedVersion: root.version })
  async function review(round, decision, note) {
    const file = batch + '-' + round + '.txt'
    const upload = await owner.request.post(
      origin + '/api/v1/workspaces/' + root.workspaceId + '/files:upload?path=' + file,
      { multipart: { file: { name: file, mimeType: 'text/plain', buffer: Buffer.from(note) } } },
    )
    assert.equal((await upload.json()).code, 'OK')
    const item = await api(
      owner,
      taskBase + '/artifacts:publish',
      'POST',
      {
        teamId: team.id,
        rootTaskId: root.id,
        workspaceId: root.workspaceId,
        sourcePath: file,
        artifactName: '退货率复核',
        note,
        visibility: 'TEAM',
      },
      { 'Idempotency-Key': batch + '-delivery-' + round },
    )
    assert.equal((await get('/artifact-versions/' + item.version.id + ':content')).content, note)
    const current = await get(taskBase)
    const submitted = await post(taskBase + ':submit', {
      expectedVersion: current.version,
      artifactVersionIds: [item.version.id],
      note,
    })
    const request = await get('/todos/' + submitted.todoId)
    const result = await post('/todos/' + request.id + ':decide', {
      decision,
      comment: decision === 'REJECT' ? '缺少第二批复核数据' : '已复算两批退货率',
      expectedVersion: request.version,
    })
    assert.equal(result.decision, decision)
    return item.version.id
  }
  const firstVersion = await review(1, 'REJECT', '第一批合计 5 / 100 = 5%')
  const secondVersion = await review(2, 'APPROVE', '第一批合计 5 / 100 = 5%，第二批合计 10 / 100 = 10%')
  assert.notEqual(firstVersion, secondVersion)
  assert.equal((await get(taskBase)).status, 'COMPLETED')
  const records = (await get(taskBase + '/acceptance-records')).sort((a, b) => a.round - b.round)
  assert.deepEqual(
    records.map((x) => x.status),
    ['REJECTED', 'PASSED'],
  )
  await click('刷新数据')
  await owner.getByLabel('用量范围').selectOption(root.id)
  await click('交付效能')
  const success = owner.locator('button.adm-line').filter({ hasText: '目标交付成功率' })
  assert.match(await success.innerText(), /100%/)
  assert.match(
    await owner.locator('button.adm-line').filter({ hasText: '首次验收通过率' }).innerText(),
    /\b0%/,
  )
  await screen(owner, 'metrics')
  await success.click()
  for (const item of records) await modal.getByText(new RegExp(item.id)).waitFor()
  await screen(owner, 'samples')
  await button(modal, '关闭').click()
  report.metrics = {
    success: '100%',
    first: '0%',
    records: records.map((x) => ({ id: x.id, status: x.status, version: x.artifactVersionId })),
  }
  report.controls.push(
    '首轮驳回与二次验收',
    '终结任务成功率分母',
    '首次验收率按首次决定',
    '查看纳入样本与逐轮验收编号',
  )
  report.task = { id: root.id, budget: taskBudget.id }
  report.controls.push(
    '正式回复与触发记录核对',
    '最新执行状态',
    '根任务预算隔离',
    '活动检索及详情',
    '异常与恢复',
    '成员与期间筛选',
    '统计口径与缺样本',
  )
  await visit(owner, 'permissions', team.id)
  await click('新增授权')
  assert.ok(await button(modal, '确认授权').isDisabled())
  const resource = 'returns-' + batch
  await field(modal, '资源标识').fill(resource)
  await field(modal, '操作').fill('read')
  const grant = await submitted(owner, grants, 'POST', '确认授权')
  assert.ok((await get(grants)).some((x) => x.id === grant && x.approvalRequired && x.resource === resource))
  await owner.getByLabel('搜索资源或操作').fill(resource)
  await click('撤权')
  await button(modal, '取消').click()
  assert.ok((await get(grants)).some((x) => x.id === grant))
  await click('撤权')
  await submitted(owner, grants + '/' + grant, 'DELETE', '确认撤权')
  assert.ok(!(await get(grants)).some((x) => x.id === grant))
  await click('操作记录')
  const auditSearch = owner.getByLabel('搜索操作或时间')
  async function choose(locator, index) {
    const opt = locator.locator('option').nth(index)
    await opt.waitFor({ state: 'attached' })
    const value = await opt.getAttribute('value')
    const label = await opt.innerText()
    await locator.focus()
    if (!index) await locator.press('Home')
    else if (index === (await locator.locator('option').count()) - 1) await locator.press('End')
    const method = await chooseOption(locator, value, label)
    assert.equal(await locator.inputValue(), value)
    ;(report.selections ??= []).push({ id: await locator.getAttribute('data-audit'), value, label, method })
  }
  const actors = owner.getByLabel('按操作者筛选')
  await choose(actors, 1)
  await choose(actors, 0)
  await auditSearch.fill(grant)
  await owner.locator('button.adm-job').filter({ hasText: '撤销授权' }).click()
  await waitText(modal, 'grant.revokeResource')
  await waitText(modal, grant)
  await screen(owner, 'audit')
  await button(modal, '关闭').click()
  await auditSearch.fill(todo.id)
  const resultPicker = owner.getByLabel('按审计结果筛选')
  const deniedIndex = (
    await resultPicker.locator('option').evaluateAll((xs) => xs.map((x) => x.value))
  ).indexOf('DENIED')
  assert.ok(deniedIndex > 0)
  await choose(resultPicker, deniedIndex)
  await owner.locator('button.adm-job').filter({ hasText: '预算拦截' }).click()
  await modal.getByText(new RegExp(todo.id)).waitFor()
  await button(modal, '关闭').click()
  await owner.getByLabel('按审计结果筛选').selectOption('')
  await choose(owner.getByLabel('审计范围'), 1)
  await owner.locator('button.adm-job').filter({ hasText: '调整平台额度' }).first().waitFor()
  const audit = await get('/admin/audit-logs?teamId=' + team.id + '&limit=200')
  assert.equal(audit.filter((x) => x.action === 'budget.blocked' && x.resourceId === blocked.id).length, 2)
  for (const name of ['grant.resource', 'grant.revokeResource'])
    assert.ok(audit.some((x) => x.action === name && x.actorId === f.users.owner && x.resourceId === grant))
  report.grant = grant
  report.audit = audit
    .filter((x) => [grant, blocked.id, taskBudget.id].includes(x.resourceId))
    .map(({ id, action, resourceId, result }) => ({ id, action, resourceId, result }))
  report.controls.push(
    '新增团队授权',
    '取消及确认撤权',
    '审计结果与操作查询',
    '撤权与预算待办详情',
    '平台额度审计',
  )
  await click('隐私规则')
  await waitText(owner, '当前身份')
  for (const path of [
    base + '/usage',
    '/tasks/' + root.id + '/usage',
    base + '/sessions',
    base + '/guard-events',
    '/member-sessions/' + resumed.memberSessionId,
    '/activations/' + resumed.id,
    grants,
    budget,
    '/admin/quota',
    '/admin/audit-logs',
  ])
    await rejected(guest, 'guest', path)
  const shared = '/teams/' + f.teamId
  assert.equal((await api(developer, shared + '/usage')).scopeId, f.teamId)
  for (const path of [
    shared + '/token-budget',
    shared + '/resource-grants',
    '/admin/quota',
    '/admin/audit-logs',
  ])
    await rejected(developer, 'dev', path)
  await rejected(developer, 'dev', shared + '/token-budget', 403, 'PUT', { tokens: 500, expectedVersion: 0 })
  await visit(developer, 'monitor', f.teamId)
  await waitText(developer, '团队消耗')
  for (const name of ['平台额度', '调整预算']) assert.equal(await button(developer, name).count(), 0)
  assert.doesNotMatch(await developer.locator('.adm-page').innerText(), /模拟点|本地模拟|外部费用|¥|￥/)
  await developer.setViewportSize({ width: 390, height: 844 })
  await screen(developer, 'member-mobile')
  await visit(developer, 'permissions', f.teamId)
  await waitText(developer, '仅团队所有者可管理资源授权')
  for (const name of ['新增授权', '操作记录', '撤权']) assert.equal(await button(developer, name).count(), 0)
  assert.deepEqual(errors, [])
  report.controls.push('普通成员用量可读', '普通成员管理入口隐藏', '非成员数据隔离', '移动端页面宽度')
  report.finishedAt = new Date().toISOString()
  report.status = 'passed'
  await writeFile(results + 'governance.json', JSON.stringify(report, null, 2) + '\n')
  console.log('PASS governance', JSON.stringify(report))
} catch (error) {
  console.error(
    'FAIL governance',
    JSON.stringify(report),
    errors,
    await owner
      ?.locator('.adm-page,dialog[open]')
      .allTextContents()
      .catch(() => []),
  )
  throw error
} finally {
  await browser.close()
}
