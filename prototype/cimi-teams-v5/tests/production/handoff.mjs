import assert from 'node:assert/strict'
import { writeFile } from 'node:fs/promises'
import { launch } from '../browser.mjs'
import { actor, api, fixture, origin, results } from './session.mjs'

const { projectId, users, teamId, agentId } = fixture()
const run = 'ho-' + Date.now().toString(36)
const browser = await launch()
const evidence = { run, projectId, origin, checks: [], transitions: [], expectedDenials: [], screenshots: [] }
const button = (p, name) => p.getByRole('button', { name, exact: true })
const field = (p, label) =>
  p.locator('label.field').filter({ hasText: label }).locator('input,textarea,select')
const dialog = (p) => p.locator('dialog[open]').last()
const route = (t) => '/teams/' + t.id
const requests = (t) => route(t) + '/handoffs'
const offers = (t) => route(t) + '/handoff-services'
const put = (p, path, body) => api(p, path, 'PUT', body)
const post = (p, path, body) => api(p, path, 'POST', body)
const check = (name) => {
  evidence.checks.push(name)
  console.log('PASS', name)
}
async function screenshot(page, name) {
  const file = 'handoff-' + name + '.png'
  await page.screenshot({ path: results + file, animations: 'disabled' })
  evidence.screenshots.push(file)
}
async function denied(p, path, status, body, method = body ? 'POST' : 'GET') {
  const res = await p.request.fetch(origin + '/api/v1' + path, { method, data: body })
  const result = await res.json()
  assert.ok(
    [status].flat().includes(res.status()),
    [method, path, res.status(), result.code, result.message].join(' '),
  )
  assert.notEqual(result.code, 'OK')
  evidence.expectedDenials.push([method, path, res.status(), result.code])
}
async function ui(p, path, method, click) {
  const [res] = await Promise.all([
    p.waitForResponse(
      (r) => r.request().method() === method && new URL(r.url()).pathname === '/api/v1' + path,
    ),
    click(),
  ])
  const body = await res.json()
  assert.equal(body.code, 'OK', [method, path, res.status(), body.code, body.message, body.traceId].join(' '))
  return { value: body.data, body: res.request().postDataJSON() }
}
async function open(p, team) {
  await p.goto(origin + '/#/services')
  await p.reload()
  await field(p, '当前团队').selectOption(team.id)
  await button(p, '新建发布').waitFor()
}
let debug
try {
  const owner = await actor(browser, 'owner')
  const oldTeams = await api(owner, '/teams?scope=PROJECT&projectId=' + projectId)
  async function team(key, name, role) {
    const t =
      oldTeams.find((r) => r.clientKey === key) ||
      (await post(owner, '/teams', { projectId, name, clientKey: key }))
    const roster = await api(owner, route(t) + '/members')
    if (!roster.some((m) => m.userId === users[role])) {
      await post(owner, route(t) + '/members', {
        members: [{ type: 'HUMAN', userId: users[role], teamRole: 'ADMIN' }],
      })
    }
    return t
  }
  const source = await team('handoff-fulfillment', '订单履约组', 'dev')
  const provider = await team('handoff-provider', '接口交付组', 'reviewer')
  evidence.sourceTeam = source.id
  evidence.providerTeam = provider.id
  const sender = await actor(browser, 'dev')
  const receiver = await actor(browser, 'reviewer')
  const guest = await actor(browser, 'guest')
  const errors = []
  for (const p of [owner, sender, receiver]) p.on('pageerror', (e) => errors.push(e.message))
  const title = '退货率接口核对 ' + run
  const makeTask = (name) =>
    api(
      sender,
      '/tasks',
      'POST',
      {
        teamId: source.id,
        title: name,
        description: '内部订单账单，不外发 ' + run,
        completionCriteria: '核对退货率口径',
        acceptanceMode: 'SELF',
        autoStart: true,
        priority: 'MEDIUM',
      },
      { 'Idempotency-Key': run + '-' + encodeURIComponent(name).slice(-18) + '-' + crypto.randomUUID() },
    )
  const parent = await makeTask('订单看板联调 ' + run)
  evidence.sourceTask = parent.id
  const purpose = '按汇总量核实订单退货率，仅返回计算依据和口径说明'
  debug = receiver
  await open(receiver, provider)
  const previous = (await api(receiver, offers(provider))).find((s) => s.callerId === source.id)
  if (previous) {
    if (previous.status === 'ACTIVE') {
      await put(receiver, offers(provider), { ...previous, status: 'PAUSED' })
      await open(receiver, provider)
    }
    await button(
      receiver.getByRole('article', { name: source.name + '的服务', exact: true }),
      '重新发布',
    ).click()
  } else {
    await button(receiver, '新建发布').click()
    await field(dialog(receiver), '授权团队').selectOption(source.id)
  }
  await field(dialog(receiver), '服务用途与交付范围').fill(purpose)
  const offer = (
    await ui(receiver, offers(provider), 'PUT', () =>
      button(dialog(receiver), previous ? '确认重新发布' : '确认发布').click(),
    )
  ).value
  evidence.offer = offer.id
  assert.equal(offer.status, 'ACTIVE')
  assert.equal(offer.callerId, source.id)
  await denied(guest, offers(provider), 403)
  await denied(sender, offers(provider), 403)
  await denied(receiver, offers(source), 403)
  await denied(sender, '/teams/' + teamId + '/handoff-services', 403)
  await denied(
    receiver,
    offers(provider),
    400,
    { callerId: provider.id, purpose, status: 'ACTIVE', version: 0 },
    'PUT',
  )
  check('按团队发布，非管理成员和第三方无权查看，拒绝向自己发布')
  debug = sender
  await open(sender, source)
  await button(
    sender.getByRole('article', { name: provider.name + '的服务', exact: true }),
    '委托任务',
  ).click()
  const form = dialog(sender)
  await field(form, '来源任务').selectOption(parent.id)
  await field(form, '独立交付目标').fill(title)
  await field(form, '将共享的摘要').fill('已支付订单 400 笔，其中退货 13 笔。请核实退货率。')
  await field(form, '允许回传与验收条件').fill('给出算式和结果，保留两位小数，无客户明细。')
  await field(form, '分配预算').fill('12.5')
  await button(form, '预览共享内容').click()
  assert.ok(!(await form.innerText()).includes('内部订单账单'))
  await screenshot(sender, 'preview')
  const sent = await ui(sender, requests(source), 'POST', () => button(form, '确认委托').click())
  const id = sent.value.id
  evidence.request = id
  assert.equal(sent.value.status, 'SENT')
  assert.equal(sent.value.budget, 12.5)
  assert.equal((await post(sender, requests(source), sent.body)).id, id)
  await denied(sender, requests(source), 409, { ...sent.body, title: '改变内容' })
  await denied(sender, requests(source), 409, { ...sent.body, clientKey: crypto.randomUUID() })
  await denied(guest, requests(source) + '/' + id, 403)
  await denied(sender, requests(provider) + '/' + id, 403)
  const incoming = await api(receiver, requests(provider) + '/' + id)
  assert.equal(incoming.localTaskId, null)
  assert.ok(!JSON.stringify(incoming).includes(parent.id))
  assert.ok(!JSON.stringify(incoming).includes('内部订单账单'))
  await denied(receiver, '/tasks/' + parent.id, [403, 404])
  await denied(sender, requests(source) + '/' + id + '/actions', 409, {
    version: 1,
    action: 'ACCEPT',
    note: '错误操作方',
  })
  check('逐项预览并送达，重试复用原记录，拒绝跨团队操作，隔离内部任务与资料')

  async function decide(p, t, label, note, expected) {
    debug = p
    await button(p, '调用记录').click()
    const card = p.getByRole('article', { name: title, exact: true })
    await button(card, label).click()
    await field(dialog(p), '与对方共享的说明').fill(note)
    const path = requests(t) + '/' + id + '/actions'
    const saved = await ui(p, path, 'POST', () =>
      button(dialog(p), label === '确认验收' ? label : '确认' + label).click(),
    )
    assert.equal(saved.value.status, expected)
    const replay = await post(p, path, saved.body)
    assert.equal(replay.version, saved.value.version)
    assert.equal(replay.localTaskId, saved.value.localTaskId)
    assert.equal(replay.history.length, replay.version)
    assert.equal(replay.history.at(-1).note, note)
    evidence.transitions.push([t.id, label, expected, replay.version])
    return saved.value
  }
  await decide(receiver, provider, '要求补充', '请确认已取消订单是否计入分母。', 'NEEDS_INFO')
  await decide(sender, source, '补充资料', '400 笔均已支付，不含取消订单。', 'SENT')
  const accepted = await decide(receiver, provider, '受理委托', '以已支付订单为分母。', 'ACCEPTED')
  const task = await api(receiver, '/tasks/' + accepted.localTaskId)
  evidence.providerTask = task.id
  assert.equal(task.teamId, provider.id)
  assert.equal(task.status, 'READY')
  assert.notEqual(task.conversationId, parent.conversationId)
  assert.equal(
    (await api(receiver, '/tasks?teamId=' + provider.id)).filter((t) => t.title === title).length,
    1,
  )
  await denied(sender, '/tasks/' + task.id, [403, 404])
  await denied(sender, '/conversations/' + task.conversationId + '/messages', [403, 404])
  assert.ok(!JSON.stringify(await api(sender, requests(source) + '/' + id)).includes(task.id))
  const back = (await api(sender, offers(source))).find((s) => s.callerId === provider.id)
  const reverse =
    back?.status === 'ACTIVE'
      ? back
      : await put(sender, offers(source), {
          callerId: provider.id,
          version: back?.version || 0,
          status: 'ACTIVE',
          purpose: '检查接口调用方',
        })
  await denied(receiver, requests(provider), 409, {
    ...sent.body,
    offerId: reverse.id,
    offerVersion: reverse.version,
    sourceTaskId: task.id,
  })
  check('双向补充后受理，独立任务只创建一次，双方私有会话隔离，禁止再委托')
  const started = await post(receiver, '/tasks/' + task.id + ':start', { expectedVersion: task.version })
  assert.equal(started.status, 'IN_PROGRESS')
  await decide(receiver, provider, '同步进度', '已核对已支付和退货单量，正在复核计算公式。', 'ACCEPTED')
  await decide(receiver, provider, '回传结果', '第一版计算结果为 3.25%。', 'RETURNED')
  await decide(sender, source, '要求修订', '请附完整计算式。', 'ACCEPTED')
  const note = '13 ÷ 400 × 100% = ' + ((13 / 400) * 100).toFixed(2) + '%，不含取消订单。'
  const file = 'return-rate-' + run + '.txt'
  const upload = await receiver.request.post(
    origin + '/api/v1/workspaces/' + task.workspaceId + '/files:upload?path=' + file,
    { multipart: { file: { name: file, mimeType: 'text/plain', buffer: Buffer.from(note) } } },
  )
  assert.equal((await upload.json()).code, 'OK')
  const published = await api(
    receiver,
    '/tasks/' + task.id + '/artifacts:publish',
    'POST',
    {
      teamId: provider.id,
      rootTaskId: task.id,
      workspaceId: task.workspaceId,
      sourcePath: file,
      artifactName: '退货率核算说明',
      note,
      visibility: 'TEAM',
    },
    { 'Idempotency-Key': run + '-artifact' },
  )
  evidence.artifactVersion = published.version.id
  const contentPath = '/artifact-versions/' + published.version.id + ':content'
  assert.equal((await api(receiver, contentPath)).content, note)
  await denied(sender, contentPath, [403, 404])
  const done = await post(receiver, '/tasks/' + task.id + ':submit', {
    expectedVersion: started.version,
    artifactVersionIds: [published.version.id],
    note,
  })
  assert.equal(done.task.status, 'COMPLETED')
  await decide(receiver, provider, '回传结果', note, 'RETURNED')
  await decide(sender, source, '确认验收', '已复算退货率并确认口径。', 'CONFIRMED')
  await open(sender, source)
  await button(sender, '调用记录').click()
  const card = sender.getByRole('article', { name: title, exact: true })
  await card.getByText('已验收', { exact: true }).waitFor()
  await card.locator('summary').click()
  assert.ok((await card.innerText()).includes(note))
  const closed = await api(sender, requests(source) + '/' + id)
  const other = await api(receiver, requests(provider) + '/' + id)
  assert.deepEqual(closed.history, other.history)
  assert.equal(closed.status, 'CONFIRMED')
  assert.equal(closed.actions.length, 0)
  assert.equal((await api(sender, '/tasks/' + parent.id)).status, 'IN_PROGRESS')
  evidence.history = closed.history
  await screenshot(sender, 'receipt')
  await sender.setViewportSize({ width: 390, height: 844 })
  await card.scrollIntoViewIfNeeded()
  assert.ok(await sender.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth + 2))
  await screenshot(sender, 'mobile')
  check('任务真实执行、成果提交与内容回读、进度回传、修订再验收，刷新后双方回执一致')
  const sendAgain = (suffix, question = false) =>
    post(sender, requests(source), {
      ...sent.body,
      title: suffix + ' ' + run,
      clientKey: crypto.randomUUID(),
      ...(question ? { sourceTaskId: null, budget: 0 } : {}),
    })
  const act = (p, t, r, action, note) =>
    post(p, requests(t) + '/' + r.id + '/actions', { action, version: r.version, note })
  const ask = await sendAgain('快速确认口径', true)
  const count = (await api(receiver, '/tasks?teamId=' + provider.id)).length
  const answered = await act(receiver, provider, ask, 'RETURN', '分母为已支付交易。')
  assert.equal(answered.localTaskId, null)
  assert.equal((await api(receiver, '/tasks?teamId=' + provider.id)).length, count)
  assert.equal((await act(sender, source, answered, 'CONFIRM', '收到')).status, 'CONFIRMED')
  const rejected = await act(
    receiver,
    provider,
    await sendAgain('拒绝重复核算'),
    'REJECT',
    '已提供核算明细。',
  )
  assert.equal(rejected.status, 'REJECTED')
  const cancelled = await act(sender, source, await sendAgain('撤回额外需求'), 'CANCEL', '业务需求已取消。')
  assert.equal(cancelled.status, 'CANCELLED')
  const working = await act(receiver, provider, await sendAgain('异常订单明细'), 'ACCEPT', '核对异常数据。')
  const failed = await act(receiver, provider, working, 'FAIL', '缺少授权的明细字段。')
  assert.equal(failed.status, 'FAILED')
  await denied(receiver, requests(provider) + '/' + failed.id + '/actions', 409, {
    action: 'RETURN',
    note: '迟到的回传',
    version: failed.version,
  })
  evidence.alternatives = [answered, rejected, cancelled, failed].map((r) => [r.id, r.status])
  check('咨询不建任务，验证拒绝、取消、异常终止和迟到回执')
  await sender.setViewportSize({ width: 1440, height: 940 })
  const taskPage = async () => {
    await sender.goto(origin + '/#/task/' + parent.id)
    await sender.reload()
    await button(sender, '邀请协助').first().waitFor()
  }
  await taskPage()
  const assistURL = route(source) + '/tasks/' + parent.id + '/assistance'
  const inbox = '/projects/' + projectId + '/task-assistance'
  const duty = '交叉核算退款率 ' + run
  const excerpt = '只提供总量 400 和退款量 13，独立复算。'
  await button(sender, '邀请协助').first().click()
  await field(dialog(sender), '协助人').selectOption(users.reviewer)
  await field(dialog(sender), '参与职责').fill(duty)
  await field(dialog(sender), '将共享的摘要').fill(excerpt)
  const issued = await ui(sender, assistURL, 'POST', () => button(dialog(sender), '确认邀请').click())
  const invited = issued.value
  assert.equal(invited.status, 'PENDING')
  assert.equal((await post(sender, assistURL, issued.body)).id, invited.id)
  await denied(sender, assistURL, 409, { ...issued.body, clientKey: crypto.randomUUID() })
  await denied(sender, assistURL, 403, {
    ...issued.body,
    clientKey: crypto.randomUUID(),
    recipientId: users.guest,
  })
  await denied(guest, inbox, 403)
  await denied(receiver, assistURL, 403)
  await denied(sender, inbox + '/' + invited.id, 403, { version: 1, action: 'ACCEPT' })
  const item = (await api(receiver, inbox)).find((v) => v.id === invited.id)
  assert.equal(item.excerpt, excerpt)
  for (const secret of [
    '内部订单账单',
    parent.id,
    parent.title,
    source.id,
    parent.conversationId,
    parent.workspaceId,
  ])
    assert.ok(!JSON.stringify(item).includes(secret))
  await denied(receiver, '/tasks/' + parent.id, [403, 404])
  debug = receiver
  await open(receiver, provider)
  const invitation = receiver.getByRole('article', { name: duty, exact: true })
  await button(invitation, '接受邀请').click()
  await screenshot(receiver, 'assistance')
  const acceptedHelp = await ui(receiver, inbox + '/' + item.id, 'POST', () =>
    button(dialog(receiver), '确认接受邀请').click(),
  )
  assert.equal(acceptedHelp.value.status, 'ACCEPTED')
  await denied(receiver, '/tasks/' + parent.id, [403, 404])
  await button(invitation, '提交说明').click()
  await field(dialog(receiver), '协助说明').fill(note)
  const help = await ui(receiver, inbox + '/' + item.id, 'POST', () =>
    button(dialog(receiver), '确认提交说明').click(),
  )
  assert.equal(help.value.status, 'RETURNED')
  debug = sender
  await button(sender, '刷新邀请').first().click()
  const own = sender.getByRole('article', { name: duty, exact: true }).first()
  await own.getByText(note, { exact: true }).waitFor()
  await button(own, '结束协助').click()
  const end = await ui(sender, assistURL + '/' + item.id, 'POST', () =>
    button(dialog(sender), '确认结束协助').click(),
  )
  assert.equal(end.value.status, 'ENDED')
  assert.equal(end.value.reply, note)
  assert.ok(!(await api(receiver, inbox)).some((x) => x.id === item.id))
  await denied(receiver, inbox + '/' + item.id, 409, { action: 'RETURN', reply: '迟到的回复', version: 4 })
  const another = await post(sender, assistURL, {
    ...issued.body,
    clientKey: crypto.randomUUID(),
    duty: '重复验证',
  })
  const decline = await post(receiver, inbox + '/' + another.id, {
    action: 'DECLINE',
    reply: '已核对过',
    version: 1,
  })
  assert.equal(decline.status, 'DECLINED')
  evidence.assistance = [item, acceptedHelp.value, help.value, end.value, decline]
  check('真实任务协助邀请、接收、回传、拒绝与结束，任务及会话资料不出团队')

  await open(sender, source)
  const service = sender.getByRole('article', { name: provider.name + '的服务', exact: true })
  const current = (await api(sender, offers(source))).find((s) => s.id === offer.id)
  const pinPath = offers(source) + '/' + offer.id + '/pin'
  if (!current.pinned) await ui(sender, pinPath, 'PUT', () => button(service, '固定为常用').click())
  await button(service, '移除常用').waitFor()
  assert.ok((await api(sender, offers(source))).find((s) => s.id === offer.id).pinned)
  await denied(receiver, offers(provider) + '/' + offer.id + '/pin', 403, { pinned: false }, 'PUT')
  await sender.goto(origin + '/#/team/' + source.id)
  const input = sender.getByLabel('输入消息', { exact: true })
  await input.fill('@')
  await sender.locator('.mention-popup .menu-row').filter({ hasText: provider.name }).click()
  const question = '退款口径是否含已撤销交易 ' + run + '？'
  await input.fill('@' + provider.name + ' ' + question)
  await button(sender, '发送消息').click()
  assert.equal(await field(dialog(sender), '将共享的问题').inputValue(), question)
  const consultation = await ui(sender, requests(source), 'POST', () =>
    button(dialog(sender), '发送咨询').click(),
  )
  assert.equal(consultation.value.question, true)
  assert.equal(consultation.value.summary, question)
  const answer = '不含已撤销的交易。'
  const answeredChat = await act(receiver, provider, consultation.value, 'RETURN', answer)
  await button(sender, '查询答复').click()
  await sender.getByText(answer, { exact: true }).waitFor()
  await sender.reload()
  await sender.getByText(answer, { exact: true }).waitFor()
  await screenshot(sender, 'chat')
  await act(sender, source, answeredChat, 'CONFIRM', '已核实退款口径。')
  await open(sender, source)
  await ui(sender, pinPath, 'PUT', () => button(service, '移除常用').click())
  assert.ok(!(await api(sender, offers(source))).find((s) => s.id === offer.id).pinned)
  evidence.chatRequest = consultation.value.id
  check('固定协作团队、公共讨论 @ 咨询、预览、真实回传、刷新回查、移除固定')

  const roster = await api(sender, route(source) + '/members')
  const member = roster.find((m) => m.userId === users.dev)
  const makeNode = (title) =>
    post(sender, '/tasks/' + parent.id + '/subtasks', {
      title,
      assigneeMemberId: member.id,
      completionCriteria: '验证计算口径',
      priority: 'MEDIUM',
      acceptanceMode: 'SELF',
      dependsOn: [],
    })
  const node = await makeNode('核对计算公式 ' + run)
  const sibling = await makeNode('准备发布清单 ' + run)
  await taskPage()
  await sender.locator('button').filter({ hasText: node.title }).first().click()
  await button(sender, '委托团队').first().click()
  await button(sender, '发起委托').first().click()
  await field(dialog(sender), '独立交付目标').fill('委托工作项 ' + run)
  await field(dialog(sender), '将共享的摘要').fill('验证百分比四舍五入口径。')
  await field(dialog(sender), '允许回传与验收条件').fill('仅回传小数位数量。')
  await button(dialog(sender), '预览共享内容').click()
  const local = await ui(sender, requests(source), 'POST', () => button(dialog(sender), '确认委托').click())
  assert.equal(local.value.localTaskId, node.id)
  const waiting = await api(sender, requests(source) + '/waiting')
  assert.ok(waiting.some((w) => w.taskId === node.id))
  assert.ok(!waiting.some((w) => w.taskId === sibling.id))
  await sender.getByText('等待委托', { exact: true }).first().waitFor()
  const otherNode = await post(sender, '/tasks/' + sibling.id + ':start', {
    expectedVersion: sibling.version,
  })
  assert.equal(otherNode.status, 'IN_PROGRESS')
  await act(sender, source, local.value, 'CANCEL', '恢复本队处理。')
  assert.ok(!(await api(sender, requests(source) + '/waiting')).some((w) => w.taskId === node.id))
  evidence.node = { node: node.id, sibling: sibling.id, request: local.value.id }
  check('任务图发起委托且仅对应工作项提示等待，其他工作项独立启动，取消后等待消除')
  const openRequest = await sendAgain('授权变更后停止调用')
  const paused = await put(receiver, offers(provider), {
    callerId: source.id,
    purpose,
    status: 'PAUSED',
    version: offer.version,
  })
  await denied(sender, requests(source), 409, {
    ...sent.body,
    clientKey: crypto.randomUUID(),
    sourceTaskId: null,
    budget: 0,
    offerVersion: paused.version,
  })
  assert.equal((await api(receiver, requests(provider) + '/' + openRequest.id)).status, 'SENT')
  const revoked = await put(receiver, offers(provider), {
    callerId: source.id,
    purpose,
    status: 'REVOKED',
    version: paused.version,
  })
  assert.equal(revoked.status, 'REVOKED')
  const revokedCard = await api(sender, requests(source) + '/' + openRequest.id)
  assert.equal(revokedCard.status, 'REVOKED')
  assert.equal(revokedCard.history.at(-1).action, 'REVOKE')
  assert.equal((await api(sender, requests(source) + '/' + id)).status, 'CONFIRMED')
  await denied(receiver, requests(provider) + '/' + openRequest.id + '/actions', 409, {
    action: 'ACCEPT',
    note: '撤权后尝试受理',
    version: revokedCard.version,
  })
  evidence.alternatives.push([revokedCard.id, revokedCard.status])
  check('停用阻止新请求，撤权关闭在途请求，已验收记录可追溯')
  debug = owner
  const lateTeam = await post(owner, '/teams', {
    projectId,
    clientKey: run + '-bot',
    name: '专项复算组 ' + run,
  })
  const makeRoot = (title) =>
    post(owner, '/tasks', {
      teamId: lateTeam.id,
      title,
      acceptanceMode: 'SELF',
      completionCriteria: '按已支付单数复算',
      priority: 'MEDIUM',
      autoStart: true,
    })
  const lateRoot = await makeRoot('核算复查 ' + run)
  const unrelated = await makeRoot('独立工作（无共享） ' + run)
  const path = '/conversations/' + lateRoot.conversationId
  const history = await post(owner, path + '/messages', {
    clientMsgId: run + '-previous',
    type: 'TEXT',
    content: { text: '内部草稿，派工前的信息 ' + run },
    mentions: [],
    interactionMode: 'NORMAL',
  })
  const [specialist] = await post(owner, route(lateTeam) + '/members', {
    members: [
      {
        type: 'AGENT',
        agentDefinitionId: agentId,
        displayName: '复算专员',
        responsibility: '复算授权工作项的退货率',
      },
    ],
  })
  const inThread = async (task) =>
    (await api(owner, '/conversations/' + task.conversationId + '/members')).find(
      (m) => m.teamMemberId === specialist.id,
    )
  assert.ok(!(await inThread(lateRoot)))
  assert.ok(!(await inThread(unrelated)))
  await owner.goto(origin + '/#/task/' + lateRoot.id)
  await owner.reload()
  await button(owner, '邀请协助').first().click()
  const assignment = dialog(owner)
  await field(assignment, '协助人').selectOption(specialist.id)
  await field(assignment, '参与职责').fill('为本次工作项核算退货率')
  await field(assignment, '本次工作资料').fill('本期门店台账\n门店,有效订单,退货单\n杭州,300,10\n上海,100,3')
  await field(assignment, '工作项验收条件').fill('核实有效单 400、退货单 13，计算百分比并保留两位小数。')
  await screenshot(owner, 'bot-assignment')
  const dispatch = await ui(owner, '/tasks/' + lateRoot.id + '/subtasks', 'POST', () =>
    button(assignment, '确认派工').click(),
  )
  assert.equal(dispatch.value.assigneeMemberId, specialist.id)
  const participant = await inThread(lateRoot)
  assert.ok(participant && participant.joinedSeq >= history.seq)
  assert.ok(!(await inThread(unrelated)))
  let receipt
  const deadline = Date.now() + 25000
  while (!receipt && Date.now() < deadline) {
    const messages = (await api(owner, path + '/messages?afterSeq=' + history.seq)).items
    for (const msg of messages.filter((m) => m.activationId && m.senderMemberId === specialist.id)) {
      const detail = await api(owner, '/activations/' + msg.activationId)
      const trigger = detail.triggers.find(
        (t) => t.triggerType === 'TASK_ASSIGNED' && t.triggerRefId === dispatch.value.id,
      )
      if (!trigger || trigger.status !== 'DONE') continue
      assert.equal(detail.activation.status, 'SUCCEEDED')
      assert.equal(detail.activation.finalMessageId, msg.id)
      assert.ok(!msg.contentText.includes('内部草稿'))
      assert.ok(msg.contentText.includes('合计 13 / 400，退货率 3.25%'), msg.contentText)
      receipt = {
        team: lateTeam.id,
        root: lateRoot.id,
        node: dispatch.value.id,
        conversation: lateRoot.conversationId,
        joinedSeq: participant.joinedSeq,
        priorSeq: history.seq,
        unrelated: unrelated.id,
        activation: msg.activationId,
        worker: detail.activation.workerId,
        trigger: trigger.id,
        status: trigger.status,
        message: msg.id,
        result: msg.contentText,
      }
    }
    if (!receipt) await owner.waitForTimeout(200)
  }
  assert.ok(receipt, '未收到任务分配对应的执行及 DONE 回执')
  evidence.bot = receipt
  check('任务开始后补入本队 Bot，限当前任务且从加入序号后读取，按工作项台账核算并回查真实 Worker 回执')
  assert.deepEqual(errors, [])
  // Stop the three long-lived QA tasks once evidence is collected. Retain all artifacts and history.
  evidence.pausedFixtures = []
  for (const [page, fixtureTask] of [[sender, parent], [owner, lateRoot], [owner, unrelated]]) {
    const path = '/tasks/' + fixtureTask.id
    const current = await api(page, path)
    if (current.status !== 'IN_PROGRESS') continue
    const saved = await post(page, path + ':pause', {
      expectedVersion: current.version, reason: '本批委托已核验，保留测试记录并释放并发名额',
    })
    assert.equal(saved.status, 'PAUSED')
    evidence.pausedFixtures.push(saved.id)
  }
  evidence.completedAt = new Date().toISOString()
  await writeFile(results + 'handoff.json', JSON.stringify(evidence, null, 2) + '\n')
  console.log('PASS', run, evidence.request)
} catch (e) {
  if (debug)
    console.error(
      (
        await debug
          .locator('[role=alert]')
          .first()
          .innerText({ timeout: 500 })
          .catch(() => '')
      ).slice(-850),
    )
  throw e
} finally {
  await browser.close()
}
