import assert from 'node:assert/strict'
import { createHash } from 'node:crypto'
import { readFile, writeFile } from 'node:fs/promises'
import { launch } from '../browser.mjs'
import { actor, api, fixture, origin, results, serviceFetch } from './session.mjs'

assert.equal(origin, 'https://127.0.0.1:5444')
const f = fixture()
const batch = (await readFile(results + 'batch.txt', 'utf8')).trim()
assert.match(batch, /^[a-z0-9]+$/)
const read = async (path) => JSON.parse(await readFile(results + path + '.json', 'utf8'))
const business = Object.fromEntries(
  (await read('../business/' + batch + '/results')).map((x) => [x.label, x]),
)
const handoff = await read('handoff')
const workflow = await read('workflow')
const evaluation = await read('evaluation')
const governance = await read('governance')
const run = 'ops-' + Date.now().toString(36)
const report = {
  run,
  origin,
  fixture: f.run,
  batch,
  startedAt: new Date().toISOString(),
  checks: [],
  screenshots: [],
  limitations: [
    'PR38 仅核对本次操作、审批重提、预算调整及撤权。未验证按任务持续授权、人工接管和交回。',
    'PR47 检查已持久化的执行与审计链。未注入未知写入及部分成功故障。',
  ],
}
const save = () => writeFile(results + 'operations.json', JSON.stringify(report, null, 2) + '\n')
const button = (p, name) => p.getByRole('button', { name, exact: true })
const modal = (p) => p.locator('dialog[open]').last()
const screenshot = async (p, name) => {
  const file = 'operations-' + name + '.png'
  await p.screenshot({ path: results + file, animations: 'disabled' })
  report.screenshots.push(file)
}

async function check(requirement, action, verify) {
  const row = { requirement, action }
  try {
    row.evidence = await verify()
    row.status = 'passed'
  } catch (err) {
    row.status = 'failed'
    row.error = err.message.slice(0, 450)
    console.error(err.stack?.split('\n').slice(0, 8).join('\n'))
    process.exitCode = 1
  }
  report.checks.push(row)
  await save()
  console.log(row.status, requirement, action)
}

// Keep privileged readback out of the owner's workbench.
async function get(path, user = 'me') {
  const res = await serviceFetch('/api/v1' + path, user)
  assert.equal(res.status, 200, path + ' ' + res.status)
  const body = await res.json()
  assert.equal(body.code, 'OK')
  return body.data
}

async function execution({ question, reply, activation }) {
  const detail = await get('/activations/' + activation)
  assert.equal(detail.activation.status, 'SUCCEEDED')
  assert.equal(detail.activation.finalMessageId, reply)
  const trigger = detail.triggers.find((x) => x.triggerRefId === question)
  assert.equal(trigger?.status, 'DONE')
  return { activation, trigger: trigger.id, question, reply }
}

async function readback() {
  await check(
    'PR37/PR38/PR47',
    '重新申请产生新待办，首次驳回和再次批准分别关联原回执，批准后完成任务图',
    async () => {
      const { approval } = business
      const proof = await get('/artifact-versions/' + approval.version + ':content', 'lu')
      const first = proof.content.match(/首轮退回记录 ([a-z0-9]+)/)?.[1]
      assert.ok(first && first !== approval.approved)
      assert.ok(proof.content.includes('本次批准记录 ' + approval.approved))
      const ids = [first, approval.approved]
      for (const [index, id] of ids.entries()) {
        const todo = await get('/todos/' + id, 'lu')
        assert.equal(todo.taskId, approval.task)
        assert.equal(todo.assigneeUserId, f.users.dev)
        assert.equal(todo.status, 'DECIDED')
        assert.equal(todo.decision, ['REJECT', 'APPROVE'][index])
        assert.equal(todo.decidedBy, f.users.dev)
      }
      const graph = await get('/tasks/' + approval.task + '/graph', 'lu')
      assert.equal(graph.tasks.length, 1 + approval.nodes)
      assert.equal(graph.dependencies.length, approval.dependencies)
      assert.ok(graph.tasks.every((t) => t.status === 'COMPLETED'))
      return {
        task: approval.task,
        rejected: first,
        approved: approval.approved,
        version: approval.version,
        nodes: graph.tasks.map((x) => x.id),
      }
    },
  )
  await check('PR47', '逐一复查业务批次中已验收的六项任务、返工前后版本和正式执行回执', async () => {
    const rows = Object.values(business).filter((x) => x.task)
    assert.equal(new Set(rows.map((x) => x.task)).size, 6)
    const approvals = []
    for (const row of rows) {
      const base = '/tasks/' + row.task
      assert.equal((await get(base)).status, 'COMPLETED')
      const [current, previous] = await get(base + '/acceptance-records')
      assert.equal(current.status, 'PASSED')
      assert.deepEqual(current.artifactVersionIds, [row.version])
      if (row.label === 'rework') {
        assert.equal(previous.status, 'REJECTED')
        assert.deepEqual(previous.artifactVersionIds, [row.rejected])
        assert.notEqual(current.todoId, previous.todoId)
      }
      const version = await get('/artifact-versions/' + row.version + ':content')
      assert.ok(version.content.trim())
      approvals.push({ label: row.label, task: row.task, receipt: current.id, version: row.version })
    }
    return { approvals, analytics: await execution(business.analytics) }
  })
  await check('PR47', '重查运行预算拦截与恢复、两轮验收、授权和撤权日志', async () => {
    assert.equal(governance.fixture, f.run)
    const team = governance.team
    const logs = await get('/admin/audit-logs?teamId=' + team + '&limit=200')
    for (const { id, action, resourceId, result } of governance.audit)
      assert.ok(
        logs.some(
          (x) => x.id === id && x.action === action && x.result === result && x.resourceId === resourceId,
        ),
        id,
      )
    for (const action of ['grant.resource', 'grant.revokeResource'])
      assert.ok(
        logs.some(
          (x) =>
            x.actorId === f.users.owner &&
            x.resourceId === governance.grant &&
            x.action === action &&
            x.result === 'SUCCESS',
        ),
      )
    assert.ok(!(await get('/teams/' + team + '/resource-grants')).some((x) => x.id === governance.grant))
    const todos = [governance.budget.todo, governance.duration.todo]
    assert.notEqual(...todos)
    for (const id of todos) {
      const todo = await get('/todos/' + id)
      assert.equal(todo.status, 'DECIDED')
      assert.equal(todo.targetId, governance.budget.id)
      assert.equal(todo.decision, 'APPROVE')
    }
    const records = await get('/tasks/' + governance.task.id + '/acceptance-records')
    assert.deepEqual(
      records.map((r) => r.status),
      ['PASSED', 'REJECTED'],
    )
    assert.deepEqual(
      records.map((r) => ({ id: r.id, status: r.status, version: r.artifactVersionIds[0] })).reverse(),
      governance.metrics.records,
    )
    return {
      team,
      todos,
      logs: governance.audit.map((x) => x.id),
      executions: await Promise.all(governance.receipts.map(execution)),
    }
  })
  await check('PR38/PR47', '工作流策略发布后，既有会话保留原版，新任务使用恢复版', async () => {
    const path = '/teams/' + workflow.team
    const sessions = await get(path + '/sessions')
    const versions = await get(path + '/collab-definition/versions')
    for (const [no, , id] of workflow.versions)
      assert.ok(versions.some((v) => v.versionId === id && v.versionNo === no))
    for (const session of workflow.sessions) {
      const saved = sessions.find((s) => s.id === session.id)
      assert.equal(saved?.rootTaskId, session.task)
      assert.equal(saved.collabDefinitionVersionId, session.versionId)
      const task = await get('/tasks/' + session.task)
      const routes = await get('/conversations/' + task.conversationId + '/route-decisions')
      assert.ok(
        routes.some(
          (r) =>
            r.messageId === session.message && r.teamSessionId === session.id && r.ruleCode === session.route,
        ),
      )
    }
    assert.equal(
      (await get('/tasks/' + workflow.inheritance.dependent + '/stage')).versionId,
      workflow.inheritance.versionId,
    )
    assert.equal(
      (await get('/tasks/' + workflow.restored.task + '/stage')).versionId,
      workflow.restored.published,
    )
    return { team: workflow.team, sessions: workflow.sessions.map((s) => s.id), restored: workflow.restored }
  })
  await check('PR47', '限时规则到期后不再采样，已撤回规则保留原始评测与操作记录', async () => {
    assert.equal(evaluation.fixture, f.run)
    const path = '/teams/' + evaluation.team + '/evaluations'
    const { expiry } = evaluation
    const withdrawn = await get(path + '/' + evaluation.id, 'lu')
    assert.equal(withdrawn.record.status, 'WITHDRAWN')
    assert.deepEqual(
      withdrawn.trial.map((x) => x.messageId),
      [evaluation.trial.message],
    )
    const timed = await get(path + '/' + expiry.record, 'lu')
    assert.equal(timed.record.status, 'FINISHED')
    assert.deepEqual(
      timed.trial.map((x) => x.messageId),
      [expiry.included],
    )
    assert.equal(timed.record.trialEnd, expiry.endedAt)
    assert.ok(!timed.trial.some((x) => x.messageId === expiry.excluded))
    assert.ok(!(await get(path)).adoptedId)
    const logs = await get('/admin/audit-logs?teamId=' + evaluation.team + '&resourceType=EVALUATION')
    for (const record of evaluation.audit)
      assert.ok(
        logs.some(
          (x) =>
            x.id === record.id &&
            x.actorId === record.actorId &&
            x.action === record.action &&
            x.result === record.result,
        ),
      )
    return { withdrawn: evaluation.id, expiry, logs: evaluation.audit.map((x) => x.id) }
  })
}

async function teams(dev, reviewer) {
  const { sourceTeam, providerTeam, sourceTask, providerTask, request, artifactVersion, bot } = handoff
  const path = (team, id) => '/teams/' + team + '/handoffs/' + id
  const proof = '13 ÷ 400 × 100% = 3.25%，不含取消订单。'
  await check(
    'PR47',
    '委托双方独立核对九条往来记录、二次回传和成果内容，发起方不可读取承接方内部成果',
    async () => {
      assert.equal(handoff.projectId, f.projectId)
      const source = await api(dev, path(sourceTeam, request))
      const provider = await api(reviewer, path(providerTeam, request))
      assert.equal(source.status, 'CONFIRMED')
      assert.equal(provider.status, 'CONFIRMED')
      assert.deepEqual(source.actions, [])
      assert.deepEqual(provider.actions, [])
      assert.deepEqual(source.history, provider.history)
      assert.deepEqual(source.history, handoff.history)
      assert.deepEqual(
        source.history.map((x) => x.action),
        ['SEND', 'REQUEST_INFO', 'SUPPLEMENT', 'ACCEPT', 'PROGRESS', 'RETURN', 'REVISE', 'RETURN', 'CONFIRM'],
      )
      assert.equal(source.history[7].note, proof)
      assert.equal(source.localTaskId, sourceTask)
      assert.equal(provider.localTaskId, providerTask)
      assert.ok(!JSON.stringify(source).includes(providerTask))
      assert.ok(!JSON.stringify(provider).includes(sourceTask))
      assert.equal((await api(reviewer, '/tasks/' + providerTask)).status, 'COMPLETED')
      const content = '/artifact-versions/' + artifactVersion + ':content'
      assert.equal((await api(reviewer, content)).content, proof)
      const denied = await dev.request.get(origin + '/api/v1' + content)
      assert.ok([403, 404].includes(denied.status()))
      return {
        sourceTask,
        providerTask,
        request,
        artifactVersion,
        proof,
        callerAccess: denied.status(),
        revisions: source.history.map((r) => r.version),
      }
    },
  )
  await check('PR47', '按工作项编号核对增派 Bot 的执行、触发完成状态和原会话正式回复', async () => {
    const { activation, triggers } = await get('/activations/' + bot.activation)
    assert.equal(activation.status, 'SUCCEEDED')
    assert.equal(activation.finalMessageId, bot.message)
    const trigger = triggers.find((t) => t.triggerType === 'TASK_ASSIGNED' && t.triggerRefId === bot.node)
    assert.equal(trigger?.id, bot.trigger)
    assert.equal(trigger.status, 'DONE')
    const messages = await get('/conversations/' + bot.conversation + '/messages?afterSeq=' + bot.joinedSeq)
    assert.ok(
      messages.items.some(
        (m) => m.id === bot.message && m.activationId === activation.id && m.contentText === bot.result,
      ),
    )
    return { assignment: bot.node, activation: activation.id, trigger: trigger.id, reply: bot.message }
  })
  await check('PR38/PR49', '按请求编号查找已撤权委托，双方均无操作入口，已验收记录仍可展开', async () => {
    const [id] = handoff.alternatives.find(([, status]) => status === 'REVOKED')
    const revoked = await api(dev, path(sourceTeam, id))
    const other = await api(reviewer, path(providerTeam, id))
    assert.equal(revoked.status, 'REVOKED')
    assert.equal(other.status, 'REVOKED')
    assert.equal(revoked.history.at(-1).action, 'REVOKE')
    assert.deepEqual(revoked.actions, [])
    assert.deepEqual(other.actions, [])
    await dev.goto(origin + '/#/services')
    await dev
      .locator('label.field')
      .filter({ hasText: '当前团队' })
      .locator('select')
      .selectOption(sourceTeam)
    await button(dev, '新建发布').waitFor()
    await button(dev, '调用记录').click()
    const search = dev.getByPlaceholder('搜索目标、团队或请求编号')
    await search.fill(id)
    const card = dev.getByRole('article', { name: revoked.title, exact: true })
    await card.getByText('已撤权', { exact: true }).waitFor()
    await card.locator('summary').click()
    await card.getByText('请求编号 ' + id, { exact: true }).waitFor()
    assert.equal(await card.getByRole('button', { name: /回传结果|确认验收|受理委托|要求修订/ }).count(), 0)
    await screenshot(dev, 'revoked')
    await search.fill(request)
    const accepted = dev.getByRole('article', { name: '退货率接口核对 ' + handoff.run, exact: true })
    await accepted.getByText('已验收', { exact: true }).waitFor()
    await accepted.locator('summary').click()
    assert.ok((await accepted.innerText()).includes(proof))
    return { revoked: id, accepted: request }
  })
}

async function search(dev, reviewer) {
  const query = '请核查结算对账延迟 ' + batch
  const message = business.chat.messages[0]
  const path = (q) => '/search?q=' + encodeURIComponent(q)
  const find = async (page, q) => {
    if (await modal(page).isVisible()) await page.keyboard.press('Escape')
    await button(page, '全局搜索').click()
    const search = modal(page).getByPlaceholder('搜索 Bot、Team、对话、任务、成果与资产')
    const [response] = await Promise.all([
      page.waitForResponse((r) => r.url() === origin + '/api/v1' + path(q)),
      search.fill(q),
    ])
    const result = await response.json()
    assert.equal(result.code, 'OK')
    return result.data
  }
  await check('PR49', '用键盘打开和关闭全局搜索，再单击检索结果，定位并高亮本批次群聊原消息', async () => {
    await dev.keyboard.press('Control+k')
    await modal(dev).getByPlaceholder('搜索 Bot、Team、对话、任务、成果与资产').waitFor()
    await dev.keyboard.press('Escape')
    const hits = await find(dev, query)
    assert.ok(hits.some((x) => x.kind === 'MESSAGE' && x.id === message && x.conversationId === f.channelId))
    await modal(dev).getByRole('button').filter({ hasText: query }).click()
    const row = dev.locator('[data-message="' + message + '"].located')
    await row.waitFor({ timeout: 5000 })
    assert.ok((await row.innerText()).includes(query))
    assert.ok(
      await row.evaluate((el) => {
        const r = el.getBoundingClientRect()
        return r.top >= 0 && r.bottom <= innerHeight
      }),
    )
    await screenshot(dev, 'message')
    return { message, channel: f.channelId, location: dev.url() }
  })
  await check('PR39/PR49', '同词搜索，交付成员看见访谈任务，其他团队成员和未入组账号无结果', async () => {
    const task = await api(reviewer, '/tasks/' + business.handoff.task)
    const hits = await find(reviewer, task.title)
    assert.ok(hits.some((x) => x.kind === 'TASK' && x.id === task.id))
    await modal(reviewer)
      .getByRole('button')
      .filter({ hasText: task.title })
      .filter({ has: reviewer.getByText('任务', { exact: true }) })
      .click()
    await reviewer.waitForURL((url) => url.hash.includes(task.id))
    assert.deepEqual(await get(path(task.title), 'guest'), [])
    assert.deepEqual(await find(dev, task.title), [])
    await modal(dev).getByText('未找到可查看的内容').waitFor()
    assert.equal(await modal(dev).getByText(task.title, { exact: true }).count(), 0)
    await screenshot(dev, 'empty')
    await dev.keyboard.press('Escape')
    return { visible: 'reviewer', hidden: ['dev', 'guest'], task: task.id }
  })
  await check('PR49', '搜索并打开返工单的已驳回版本，核对版本号、驳回状态和原始内容', async () => {
    const name = '订单网关灰度发布与回滚清单'
    const { rejected, version } = business.rework
    const task = await api(dev, '/tasks/' + business.rework.task)
    const old = await api(dev, '/artifact-versions/' + rejected + ':content')
    const latest = await api(dev, '/artifact-versions/' + version + ':content')
    assert.notEqual(old.content, latest.content)
    await find(dev, name)
    const match = modal(dev).getByRole('button').filter({ hasText: name }).filter({ hasText: task.title })
    await match.filter({ hasText: 'v1.0 · 已驳回' }).click()
    await dev.waitForURL(origin + '/#/artifact/' + rejected)
    await dev.getByText(old.content, { exact: true }).first().waitFor()
    await dev.getByText('来源任务 · ' + task.title, { exact: true }).waitFor()
    await dev.getByText('已驳回', { exact: true }).first().waitFor()
    assert.equal(await dev.locator('article.wk-paper').innerText(), old.content)
    await screenshot(dev, 'rejected')
    await find(dev, name)
    await match.filter({ hasText: 'v2.0 · 已验收' }).click()
    await dev.waitForURL(origin + '/#/artifact/' + version)
    await dev.getByText(latest.content, { exact: true }).first().waitFor()
    await button(dev, '下载').waitFor()
    return { rejected, version, task: task.id }
  })
}

async function approvals(dev, reviewer) {
  const people = await api(reviewer, '/teams/' + f.teamId + '/members')
  const member = people.find((m) => m.userId === f.users.dev)
  const task = await api(
    reviewer,
    '/tasks',
    'POST',
    {
      title: '发布证据双人复核 ' + run,
      teamId: f.teamId,
      businessOwnerMemberId: member.id,
      acceptorMemberId: member.id,
      completionCriteria: '版本和附件脱敏都完成复核后再申请发布。',
      acceptanceMode: 'MANUAL',
      priority: 'HIGH',
      autoStart: false,
    },
    { 'Idempotency-Key': run },
  )
  const base = '/tasks/' + task.id
  const ask = (subject) =>
    api(reviewer, base + '/approvals', 'POST', {
      teamId: f.teamId,
      assigneeUserId: f.users.dev,
      title: subject + ' ' + run,
      action: 'A3',
      scope: '仅当前操作',
      reason: subject + ' ' + run,
    })
  const version = await ask('核对版本编号')
  const masking = await ask('复核附件脱敏')
  const ids = [version.id, masking.id].sort()
  const open = async (p) =>
    (await api(p, '/me/todos?status=OPEN&limit=100')).items
      .filter((t) => t.taskId === task.id)
      .map((t) => t.id)
      .sort()
  const notices = async (p, requests = ids) =>
    (await api(p, '/me/notifications?limit=100')).items.filter(
      (n) => n.refType === 'TODO' && requests.includes(n.refId),
    )
  const readOne = async (page, todo) => {
    const notice = (await notices(page)).find((n) => n.refId === todo.id)
    assert.ok(notice && !notice.read)
    await button(page, '通知').click()
    await button(modal(page), '其他动态').click()
    const row = modal(page).getByRole('button').filter({ hasText: todo.title }).filter({ hasText: '未读' })
    await row.waitFor()
    const [res] = await Promise.all([
      page.waitForResponse((r) => r.url() === origin + '/api/v1/me/notifications/' + notice.id + ':read'),
      row.click(),
    ])
    assert.ok(res.ok())
    await modal(page).waitFor({ state: 'hidden', timeout: 3000 })
    assert.equal((await notices(page)).find((n) => n.id === notice.id).read, true)
    return notice.id
  }
  report.case = { task: task.id, version: version.id, masking: masking.id }
  await dev.goto(origin + '/#/home')
  await dev.reload()
  await dev.locator('.main-area').waitFor()
  await workspace(dev)
  await check('PR37', '同任务两项独立审批分别出现在当前处理人的待办与站内通知', async () => {
    assert.notEqual(version.id, masking.id)
    assert.deepEqual(await open(dev), ids)
    assert.deepEqual(await open(reviewer), [])
    const reminders = await notices(dev)
    assert.deepEqual(reminders.map((n) => n.refId).sort(), ids)
    assert.ok(reminders.every((n) => !n.read))
    return { task: task.id, requests: ids, notices: reminders.map((n) => n.id) }
  })
  await check('PR37', '工作台、通知待处理和个人待办可分辨同一任务的两个申请', async () => {
    const home = await dev
      .locator('.digest-line.decision, .activity-row[aria-description="待我处理"]')
      .allInnerTexts()
    await button(dev, '通知').click()
    const notice = await modal(dev).locator('.menu-row').allInnerTexts()
    await button(modal(dev), '打开待办').click()
    await dev.getByRole('heading', { name: '待我处理', exact: true }).waitFor()
    const rows = await dev.locator('.wk-item').allInnerTexts()
    await screenshot(dev, 'todos')
    const counts = { home, notice, rows }
    const found = Object.fromEntries(
      Object.entries(counts).map(([k, items]) => [k, items.filter((t) => t.includes(run)).length]),
    )
    assert.deepEqual(found, { home: 2, notice: 2, rows: 2 })
    for (const items of Object.values(counts)) {
      for (const item of [version, masking])
        assert.equal(items.filter((x) => x.includes(item.title)).length, 1)
    }
    return { task: task.id, counts: found }
  })
  await check('PR49', '仅将第一条通知标为已读，保留两条待办及另一条未读通知', async () => {
    const id = await readOne(dev, version)
    assert.deepEqual(await open(dev), ids)
    assert.equal((await notices(dev)).find((n) => n.refId === masking.id).read, false)
    return { notice: id, stillOpen: ids }
  })
  await check('PR49', '通知直达对应任务的具体申请，保留对应事由', async () => {
    await screenshot(dev, 'target')
    assert.ok(dev.url().includes(task.id), dev.url())
    await dev.getByText(version.title, { exact: false }).first().waitFor({ timeout: 3500 })
    return { request: version.id, location: dev.url() }
  })
  const row = (p, todo) => p.locator('.wk-item').filter({ hasText: todo.title })
  await check('PR37', '仅延后附件复核的提醒，恢复后两个申请均可处理且原期限不变', async () => {
    await dev.goto(origin + '/#/attention')
    await button(row(dev, masking), '1 小时后提醒').click()
    await row(dev, masking).waitFor({ state: 'hidden' })
    await row(dev, version).waitFor()
    await button(dev, '稍后提醒').click()
    assert.equal(await row(dev, version).count(), 0)
    await button(row(dev, masking), '恢复提醒').click()
    await button(dev, '全部').click()
    await row(dev, masking).waitFor()
    assert.deepEqual(await open(dev), ids)
    const current = await api(dev, '/todos/' + masking.id)
    assert.equal(current.dueAt, masking.dueAt)
    return { reminder: masking.id, retained: version.id, due: current.dueAt }
  })
  await check(
    'PR37/PR47',
    '转派其中一条，接手人断网后重新上线，核对两方收件箱、任务负责人和审计',
    async () => {
      await dev.goto(origin + '/#/attention')
      await button(row(dev, masking), '转派事项').click()
      const dialog = dev.getByRole('dialog', { name: '转派事项', exact: true })
      assert.ok(await button(dialog, '确认转派').isDisabled())
      await dialog.locator('select').selectOption({ label: '交付复核人' })
      await reviewer.context().setOffline(true)
      try {
        const [response] = await Promise.all([
          dev.waitForResponse((r) => r.url() === origin + '/api/v1/todos/' + masking.id + ':transfer'),
          button(dialog, '确认转派').click(),
        ])
        assert.equal((await response.json()).code, 'OK')
      } finally {
        await reviewer.context().setOffline(false)
      }
      await reviewer.goto(origin + '/#/attention')
      await reviewer.reload()
      await reviewer.locator('.main-area').waitFor()
      await workspace(reviewer)
      await reviewer.goto(origin + '/#/attention')
      await row(reviewer, masking).waitFor()
      assert.equal(await row(reviewer, version).count(), 0)
      await row(dev, masking).waitFor({ state: 'hidden' })
      await row(dev, version).waitFor()
      assert.deepEqual(await open(dev), [version.id])
      assert.deepEqual(await open(reviewer), [masking.id])
      const current = await api(reviewer, base)
      assert.equal(current.businessOwnerMemberId, member.id)
      assert.equal(current.assigneeMemberId, task.assigneeMemberId)
      const logs = await get('/admin/audit-logs?teamId=' + f.teamId + '&limit=200')
      const entry = logs.find((x) => x.resourceId === masking.id && x.action === 'todo.transfer')
      assert.equal(entry?.actorId, f.users.dev)
      assert.equal(entry.result, 'SUCCESS')
      await screenshot(reviewer, 'transfer')
      return {
        task: task.id,
        transferred: masking.id,
        retained: version.id,
        owner: member.id,
        audit: entry.id,
      }
    },
  )
  await check('PR37/PR49', '转交后旧通知不能让原处理人操作该申请，新处理人的通知直达附件复核', async () => {
    const moved = await api(reviewer, '/todos/' + masking.id)
    assert.equal(moved.assigneeUserId, f.users.reviewer)
    const old = await readOne(dev, masking)
    assert.equal(await row(dev, masking).count(), 0)
    assert.deepEqual(await open(dev), [version.id])
    const id = await readOne(reviewer, masking)
    await reviewer.waitForURL((url) => url.hash.includes(task.id))
    await button(reviewer.locator('.wk-sidebar'), '处理审批').click()
    const approval = reviewer.locator('.wk-sheet')
    await approval.getByText(masking.title, { exact: true }).waitFor()
    await button(approval, '批准本次操作').waitFor()
    assert.ok(await button(approval, '拒绝').isDisabled())
    await screenshot(reviewer, 'approval')
    await button(approval, '关闭').click()
    return { original: old, transferred: id, request: masking.id }
  })
  await check('PR37/PR38', '驳回本轮申请，再提交后生成新通知，不能沿用已处理的回执', async () => {
    const close = async (todo) => {
      const current = await api(reviewer, '/todos/' + todo.id)
      assert.equal(current.taskId, task.id)
      assert.equal(current.title, todo.title)
      const assignee = current.assigneeUserId === f.users.dev ? dev : reviewer
      const decided = await api(assignee, '/todos/' + todo.id + ':decide', 'POST', {
        expectedVersion: current.version,
        decision: 'REJECT',
        comment: '请补齐复核证据后再发起。',
      })
      assert.equal(decided.decision, 'REJECT')
      assert.equal(decided.status, 'DECIDED')
    }
    await close(masking)
    await close(version)
    const retry = await ask('核对版本编号')
    assert.ok(!ids.includes(retry.id))
    const [reminder] = await notices(dev, [retry.id])
    assert.ok(reminder && !reminder.read)
    assert.deepEqual(await open(dev), [retry.id])
    await close(retry)
    assert.deepEqual(await open(dev), [])
    assert.deepEqual(await open(reviewer), [])
    assert.equal((await api(dev, base)).businessOwnerMemberId, member.id)
    return { rejected: version.id, retry: retry.id, notification: reminder.id }
  })
}

async function workspace(p) {
  const name = (await api(p, '/projects/' + f.projectId)).name
  const summary = p.locator('.team-switch summary')
  if ((await summary.innerText()).trim() !== name) {
    await summary.click()
    await button(p.locator('.team-switch'), name).click()
    await summary.filter({ hasText: name }).waitFor()
  }
}

const browser = await launch()
try {
  const dev = await actor(browser, 'dev')
  const reviewer = await actor(browser, 'reviewer')
  const errors = []
  const build = async () =>
    createHash('sha256')
      .update(await (await dev.request.get(origin + '/')).body())
      .digest('hex')
  report.build = await build()
  for (const p of [dev, reviewer]) {
    p.on('pageerror', (error) => errors.push(error.message))
    p.setDefaultTimeout(9000)
    await workspace(p)
  }
  if (!process.argv.includes('--read-only')) await approvals(dev, reviewer)
  await readback()
  await teams(dev, reviewer)
  await search(dev, reviewer)
  report.lastBuild = await build()
  assert.equal(report.build, report.lastBuild, '验收期间应用包已更换')
  assert.deepEqual(errors, [])
} catch (err) {
  report.error = err.message.slice(0, 500)
  console.error(err)
  process.exitCode = 1
} finally {
  report.finishedAt = new Date().toISOString()
  report.status = process.exitCode ? 'failed' : 'passed'
  await save()
  await browser.close()
}
