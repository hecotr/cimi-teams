import { createHash } from 'node:crypto'
import assert from 'node:assert/strict'
import { readFile, writeFile } from 'node:fs/promises'
import { setTimeout as sleep } from 'node:timers/promises'
import { launch } from '../browser.mjs'
import { actor, api, fixture, origin, results, serviceFetch } from './session.mjs'

assert.equal(origin, 'https://127.0.0.1:5444')
const f = fixture()
const batch = 'dm' + Date.now().toString(36)
const browser = await launch()
const btn = (p, name) => p.getByRole('button', { name, exact: true })
const dialog = (p) => p.locator('dialog[open]').last()
const chat = (p) => p.getByLabel('输入消息', { exact: true })
const views = (p, id) => api(p, '/me/workbench/views' + (id ? '?projectId=' + id : ''))
const rows = []
const identities = new WeakMap()
const report = { origin, batch, at: new Date().toISOString(), rows, errors: [] }
const path = results + 'conversations'
const persist = () => writeFile(path + '.json', JSON.stringify(report, null, 2) + '\n')
// Transport errors can include request headers. Drop credentials before writing any failure record.
const safeError = (text) => String(text)
  .replace(/__Host-cimi-[a-zA-Z_-]+=[a-zA-Z0-9._~+/=-]+/g, '[session removed]')
  .replace(/(cookie|authorization|set-cookie):[^\n]*/gi, '[header removed]')

async function check(p, pr, name, fn) {
  const n = rows.length + 1
  const record = { pr, name, n, actor: identities.get(p), started: new Date().toISOString() }
  rows.push(record)
  console.log('CHECK', n, pr, name)
  try {
    await workspace(p, report.fixture.name)
    const evidence = await fn()
    Object.assign(record, { pass: true, evidence })
    console.log('PASS', n)
  } catch (error) {
    Object.assign(record, {
      pass: false,
      error: safeError(error.message).slice(0, 500),
      screenshot: 'conversations-failed-' + n + '.png',
    })
    process.exitCode = 1
    console.log('FAIL', n, safeError(error.stack).slice(0, 640))
    await p.screenshot({ path: path + '-failed-' + n + '.png' }).catch(() => {})
    await p.reload().catch(() => {})
  } finally {
    record.finished = new Date().toISOString()
    await persist()
  }
}
async function eventually(fn, label) {
  const end = Date.now() + 20000
  do {
    const x = await fn()
    if (x) return x
    await sleep(185)
  } while (Date.now() < end)
  throw Error('未收到服务回执 ' + label)
}
async function authenticatedPost(url, body) {
  const r = await serviceFetch('/api/v1' + url, 'me', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
  })
  const j = await r.json()
  assert.equal(j.code, 'OK', url + ' ' + j.message)
  return j.data
}
async function setup() {
  const name = '私聊验收 ' + batch
  const { id } = await authenticatedPost('/projects', { name, code: batch.toUpperCase() })
  await authenticatedPost('/projects/' + id + '/members', {
    members: ['dev', 'reviewer'].map((role) => ({ userId: f.users[role], role: 'MEMBER' })),
  })
  const bot = async (clientKey, name) =>
    authenticatedPost('/agents', {
      projectId: id,
      clientKey,
      name,
      personal: false,
      providerCode: 'OPENCODE_ACP',
      model: 'teams-calculator',
      instructions: '按账簿明细核对数额和退货率',
      autoPostOutput: true,
    })
  const main = await bot('cimi', '私人助理')
  const ledger = await bot('ledger', '门店核算专员')
  const team = await authenticatedPost('/teams', {
    projectId: id,
    clientKey: 'review',
    name: '门店交接组 ' + batch,
  })
  const members = await authenticatedPost('/teams/' + team.id + '/members', {
    members: [
      { type: 'HUMAN', userId: f.users.reviewer },
      { type: 'HUMAN', userId: f.users.dev },
      { type: 'AGENT', agentDefinitionId: ledger.id, displayName: ledger.name },
    ],
  })
  const assignee = members.find((m) => m.agentDefinitionId === ledger.id)
  await authenticatedPost('/teams/' + team.id + '/members/' + assignee.id + ':setLeader')
  return { project: id, name, main: main.id, agent: ledger.id, team: team.id, teamName: team.name }
}
async function workspace(p, name) {
  const summary = p.locator('.team-switch summary')
  if ((await summary.innerText()).trim() === name) return
  await summary.click()
  await btn(p.locator('.team-switch'), name).click()
  await p.locator('.team-switch summary').filter({ hasText: name }).waitFor()
  await p.locator('.home-main').waitFor()
}
async function reloadActive(p) {
  const workspaceName = report.fixture.name
  const start = Date.now()
  await p.reload()
  const actual = (await p.locator('.team-switch summary').innerText({ timeout: 18000 })).trim()
  ;(report.loads ??= []).push({ actor: identities.get(p), ms: Date.now() - start })
  assert.equal(actual, workspaceName, '刷新后工作空间已改变，停止当前操作')
}
async function open(p, route) {
  await p.goto(origin + '/#/' + route)
  await p.locator('.main-area').waitFor()
}
async function post(p, match, action) {
  const [res] = await Promise.all([
    p.waitForResponse((r) => r.request().method() === 'POST' && match.test(new URL(r.url()).pathname)),
    action(),
  ])
  const j = await res.json()
  assert.equal(j.code, 'OK', j.message)
  return j.data
}
async function denied(p, resource) {
  const r = await p.request.get(origin + '/api/v1' + resource)
  assert.ok([403, 404].includes(r.status()), resource + ' ' + r.status())
  return r.status()
}
const input = (tag, n) => tag + ' ' + batch + '\n门店,有效订单,退货单\n南桥,50,' + n
const send = (p, text) =>
  post(p, /\/conversations\/[^/]+\/messages(:withFiles)?$/, async () => {
    await chat(p).fill(text)
    await btn(p, '发送消息').click()
  })
async function receipt(p, msg, n) {
  const read = async () => {
    const { items } = await api(p, '/conversations/' + msg.conversationId + '/messages?afterSeq=' + msg.seq)
    for (const row of items.filter((x) => x.activationId)) {
      const detail = await api(p, '/activations/' + row.activationId)
      const trigger = detail.triggers.find((t) => t.triggerRefId === msg.id)
      if (!trigger || detail.activation.status !== 'SUCCEEDED') continue
      assert.equal(trigger.status, 'DONE')
      assert.equal(detail.activation.finalMessageId, row.id)
      if (n) assert.ok(row.contentText.includes('退货率 ' + n * 2 + '.00%'), row.contentText)
      return {
        conversation: msg.conversationId,
        message: msg.id,
        reply: row.id,
        activation: row.activationId,
        status: trigger.status,
        rate: n && n * 2 + '%',
      }
    }
  }
  const evidence = await eventually(read, msg.id)
  await btn(p, '发送消息').waitFor()
  return evidence
}
async function newChat(p, route) {
  await open(p, route)
  await p.locator('.thread-title').click()
  await btn(dialog(p), '新对话').click()
  await dialog(p).waitFor({ state: 'hidden' })
  await chat(p).waitFor()
  assert.equal(await chat(p).inputValue(), '')
}
const attach = async (p, name, body) => {
  await p
    .getByLabel('选择本地附件')
    .setInputFiles({ name, mimeType: 'text/plain', buffer: Buffer.from(body) })
  await p.locator('.draft-files').filter({ hasText: name }).waitFor()
}
let p, peer, owner
const prior = new Map()
try {
  const env = (report.fixture = await setup())
  const { project, name, team, teamName } = env
  console.log('SETUP', project)
  async function login(role) {
    const page = await actor(browser, role)
    identities.set(page, role)
    page.setDefaultTimeout(9000)
    page.on('pageerror', (error) => report.errors.push({ role, message: safeError(error.message).slice(0, 192) }))
    const prev = (await page.locator('.team-switch summary').innerText()).trim()
    const defaultWorkspace = (await api(page, '/projects')).find((x) => x.id === f.projectId)?.name
    prior.set(page, /^私聊验收 dm/.test(prev) ? defaultWorkspace : prev)
    await workspace(page, name)
    return page
  }
  p = await login('reviewer')
  const build = async () =>
    createHash('sha256')
      .update(await (await p.request.get(origin + '/')).body())
      .digest('hex')
  report.build = await build()
  const channel = (await api(p, '/conversations?teamId=' + team + '&type=TEAM_CHANNEL')).find(
    (c) => c.defaultChannel,
  ).id
  env.channel = channel
  const room = '/conversations/' + channel + '/messages'
  const publicHistory = async () => (await api(p, room + '?limit=200')).items
  const privateTag = '待核对底稿 ' + batch
  const note = '交接材料使用两段摘要 ' + batch
  const title = '南桥交班 ' + batch
  const sentFile = '南桥复核-' + batch + '.md'
  const draftFile = '待审-' + batch + '.md'
  let first
  await check(p, 'PR09', '私聊上传后逐字回读附件，核对核算回复和触发记录', async () => {
    await newChat(p, 'bot/ledger')
    await attach(p, sentFile, privateTag)
    first = await send(p, input('南桥退货率', 3))
    assert.equal(first.content.files[0].name, sentFile)
    const download = '/conversations/' + first.conversationId + '/messages/' + first.id + '/attachments/0'
    const response = await p.request.get(origin + '/api/v1' + download)
    assert.equal(response.status(), 200)
    assert.equal((await response.body()).toString(), privateTag)
    const evidence = await receipt(p, first, 3)
    await p
      .locator('.thread')
      .getByText(/退货率 6.00%/)
      .first()
      .waitFor()
    assert.ok((await p.locator('.thread').innerText()).includes('执行 ' + evidence.activation.slice(0, 8)))
    const [browserDownload] = await Promise.all([
      p.waitForEvent('download'),
      btn(p, '下载 ' + sentFile).click(),
    ])
    assert.equal(browserDownload.suggestedFilename(), sentFile)
    assert.equal((await readFile(await browserDownload.path())).toString(), privateTag)
    await p.screenshot({ path: path + '-private.png' })
    return { ...evidence, download, bytes: Buffer.byteLength(privateTag) }
  })
  await check(p, 'PR30', '自然语言记忆候选必须经本人确认', async () => {
    await newChat(p, 'main')
    const original = '原拟交接材料用三段 ' + batch
    const result = await receipt(p, await send(p, '记住' + original))
    const before = JSON.stringify((await views(p, project)).DIRECTORY)
    assert.ok(!before.includes(note) && !before.includes(original))
    await p.getByLabel('确认内容').last().fill(note, { timeout: 3000 })
    await btn(p, '记住').last().click({ timeout: 3000 })
    await p.getByText('已记住，仅你可见').last().waitFor()
    const record = await eventually(
      async () =>
        (await views(p, project)).DIRECTORY.content.bots
          .find((b) => b.id === 'cimi')
          ?.personalMemory?.me?.items?.find((text) => text.includes(note)),
      '个人记忆',
    )
    assert.ok(!JSON.stringify((await views(p, project)).DIRECTORY).includes(original))
    return { ...result, record, editedBeforeConfirm: true }
  })
  await check(p, 'PR06', '自然语言起草团队，取消前后均不发布', async () => {
    await newChat(p, 'main')
    const teams = async () =>
      (await api(p, '/teams?scope=MINE&projectId=' + project))
        .filter((t) => !t.directAgentId)
        .map((t) => t.id)
    const initial = await teams()
    const result = await receipt(
      p,
      await send(p, '帮我组建一个产品评审专家团，邀请产品、体验和架构成员 ' + batch),
    )
    assert.deepEqual(await teams(), initial)
    await btn(p.locator('.thread'), '取消').last().click({ timeout: 3000 })
    await p.locator('.thread').getByText('已取消').last().waitFor()
    assert.deepEqual(await teams(), initial)
    return { ...result, teams: initial }
  })
  const saved = async (fn, label) => eventually(async () => fn(await views(p, project)), label)
  const entries = p.locator('.session-entry')
  const history = async (query) => {
    await p.locator('.thread-title').click()
    await p.getByPlaceholder('搜索会话标题与消息').fill(query)
  }
  async function findSession(query, archived = false) {
    await open(p, 'bot/ledger')
    await history(query)
    if (archived) await btn(dialog(p), '已归档').click()
    const row = entries.filter({ hasText: query })
    await row.waitFor()
    assert.equal(await row.count(), 1)
    return row
  }
  const storedSession = async (fn) =>
    saved(
      (v) => v.SESSIONS?.content.sessions.find((s) => s.remoteId === first?.conversationId && fn(s)),
      '会话状态',
    )
  await check(p, 'PR04', '搜索消息、重命名、收藏和刷新，草稿和附件按会话保存', async () => {
    assert.ok(first)
    await open(p, 'bot/ledger')
    await history('南桥退货率 ' + batch)
    const row = entries.filter({ hasText: '南桥退货率' })
    await btn(row, '重命名').click()
    await entries.locator('input').fill('  ')
    assert.ok(await btn(entries, '保存').isDisabled())
    await entries.locator('input').fill(title)
    await btn(entries, '保存').click()
    await btn(entries, '收藏对话').click()
    await btn(dialog(p), '收藏').click()
    await entries.filter({ hasText: title }).locator('button.grow').click()
    const stored = await storedSession((s) => s.title === title && s.star)
    await chat(p).fill(privateTag)
    await attach(p, draftFile, privateTag)
    const draft = await saved(
      (v) =>
        Object.values(v.DRAFTS.content.drafts).find(
          (x) => JSON.stringify(x).includes(privateTag) && x.files?.[0]?.name === draftFile,
        ),
      '工作台草稿',
    )
    await newChat(p, 'bot/ledger')
    assert.equal(await p.locator('.draft-files').count(), 0)
    const other = await receipt(p, await send(p, input('另一家门店', 4)), 4)
    assert.notEqual(other.conversation, first.conversationId)
    assert.ok(!(await p.locator('.thread').innerText()).includes(sentFile))
    await reloadActive(p)
    const original = await findSession(title)
    await original.locator('button.grow').click()
    await p.locator('.draft-files').filter({ hasText: draftFile }).waitFor()
    assert.equal(await chat(p).inputValue(), privateTag)
    assert.ok(!(await p.locator('.thread').innerText()).includes('另一家门店'))
    await p.screenshot({ path: path + '-draft.png' })
    await open(p, 'home')
    const home = await p.locator('.home-work').innerText()
    for (const forbidden of [draftFile, privateTag, sentFile, note])
      assert.ok(!home.includes(forbidden), forbidden)
    return { id: stored.id, title, draftFile: draft.files[0].name, other, homeRedacted: true }
  })
  await check(p, 'PR04', '归档和恢复会话，刷新后保留消息和草稿', async () => {
    const row = await findSession(title)
    await btn(row, '归档对话').click()
    await btn(dialog(p), '归档').click()
    await storedSession((s) => s.archived)
    await reloadActive(p)
    const archived = await findSession(title, true)
    assert.ok(await archived.locator('button.grow').isDisabled())
    await btn(archived, '恢复对话').click()
    await btn(dialog(p), '恢复').click()
    await storedSession((s) => !s.archived)
    await reloadActive(p)
    await (await findSession(title)).locator('button.grow').click()
    assert.equal(await chat(p).inputValue(), privateTag)
    const original = await api(p, '/conversations/' + first.conversationId + '/messages')
    assert.ok(original.items.find((m) => m.id === first.id))
    return { conversation: first.conversationId, serverMessages: original.items.length }
  })
  peer = await login('dev')
  await check(
    p,
    'PR09',
    '同一 Bot 两个账户分离，同事无法读取对方的消息、附件、草稿、记忆或执行记录',
    async () => {
      assert.ok(first)
      await newChat(peer, 'bot/ledger')
      const other = await receipt(peer, await send(peer, input('同事核验', 5)), 5)
      assert.notEqual(other.conversation, first.conversationId)
      const messages = '/conversations/' + first.conversationId + '/messages'
      const status = {
        messages: await denied(peer, messages),
        attachment: await denied(peer, messages + '/' + first.id + '/attachments/0'),
        other: await denied(p, '/conversations/' + other.conversation + '/messages'),
        activation: await denied(peer, '/activations/' + rows[0].evidence.activation),
      }
      const data = JSON.stringify(await views(peer, project))
      for (const forbidden of [title, note, privateTag, draftFile, sentFile, first.id])
        assert.ok(!data.includes(forbidden), forbidden)
      assert.ok(!(await peer.locator('.thread').innerText()).includes('南桥退货率'))
      return { other, status }
    },
  )
  await check(p, 'PR10', '取消邀请无副作用，确认摘要后仅转交一次，第二人刷新后可见', async () => {
    await open(peer, 'team/review')
    await peer.locator('.thread').waitFor()
    await (await findSession(title)).locator('button.grow').click()
    const invite = btn(p.locator('.chat-actions'), '邀请协作')
    await invite.click()
    const d = dialog(p)
    const sharing = btn(d, '分享并开始讨论')
    await d.locator('select').selectOption('review')
    assert.ok((await d.locator('textarea').inputValue()).includes('退货率'))
    const canceled = '撤销测试 ' + batch
    await d.locator('textarea').fill(canceled)
    const before = await publicHistory()
    await p.keyboard.press('Escape')
    await d.waitFor({ state: 'hidden' })
    assert.ok(await invite.evaluate((e) => e === document.activeElement))
    assert.deepEqual(
      (await publicHistory()).map((x) => x.id),
      before.map((x) => x.id),
    )
    await invite.click()
    await d.locator('select').selectOption('review')
    await d.locator('textarea').fill(' ')
    assert.ok(await sharing.isDisabled())
    const text = '门店退货率为 6%，请复核并留档 ' + batch
    await d.locator('textarea').fill(text)
    const sent = await post(p, new RegExp('/' + channel + '/messages$'), () => sharing.dblclick())
    assert.equal(sent.content.text, text)
    await peer.locator('[data-message="' + sent.id + '"]').waitFor()
    await reloadActive(peer)
    await peer.locator('.thread').getByText(text, { exact: true }).waitFor()
    const rows = (await api(peer, room)).items
    assert.equal(rows.filter((x) => x.content.text === text).length, 1)
    for (const forbidden of [title, privateTag, draftFile, sentFile, canceled, '南桥退货率', note, first.id])
      assert.ok(!JSON.stringify(rows).includes(forbidden), forbidden)
    await peer.screenshot({ path: path + '-handoff.png' })
    return { message: sent.id, channel, peerRead: true, confirmed: 1, canceled: 0 }
  })
  await check(p, 'PR05', '工作台指定公共团队，另一位成员接收同一条消息', async () => {
    await open(p, 'home')
    await p.locator('.target-pick').click()
    await p.locator('.desk-items button').filter({ hasText: teamName }).click()
    const box = p.getByLabel('输入工作内容')
    assert.ok((await box.getAttribute('placeholder')).includes('公共讨论'))
    const text = '已核对门店交接台账，请按明细归档 ' + batch
    await box.fill(text)
    const sent = await post(p, new RegExp('/' + channel + '/messages$'), () => btn(p, '发送').click())
    await peer.locator('[data-message="' + sent.id + '"]').waitFor()
    assert.equal((await publicHistory()).filter((x) => x.content.text === text).length, 1)
    return { channel, message: sent.id }
  })
  await check(p, 'PR09', '停止等待后保留原件；后台完成后能在同一会话查到结果', async () => {
    await newChat(p, 'bot/ledger')
    const msg = await send(p, input('等待核对', 6))
    await btn(p, '停止等待').click({ timeout: 1500 })
    await p.getByText(/已停止等待，原消息已保留/).waitFor()
    const result = await receipt(p, msg, 6)
    await reloadActive(p)
    await p
      .locator('.thread')
      .getByText(/退货率 12.00%/)
      .first()
      .waitFor()
    return result
  })
  await check(p, 'PR10', '私聊转独立待讨论任务，明确取消携带摘要，团队成员无权查看', async () => {
    await (await findSession(title)).locator('button.grow').click()
    await btn(p.locator('.chat-actions'), '创建任务').click()
    const d = p.locator('.wk-sheet')
    await btn(d, '先讨论').click()
    const taskTitle = '南桥复核任务 ' + batch
    await d.getByLabel('任务目标', { exact: true }).fill(taskTitle)
    const checkText = '核算退货率并发回复核结论'
    await d.getByLabel('成功条件').fill(checkText)
    const sharing = d.getByLabel(/分享以下内容/)
    assert.ok(await sharing.isChecked())
    await sharing.uncheck()
    const secret = d.getByLabel(/机密任务，仅限/)
    if (!(await secret.isVisible())) await d.locator('summary').filter({ hasText: '执行设置' }).click()
    await secret.check()
    const task = await post(p, /\/tasks$/, () => btn(d, '创建任务').click())
    assert.equal(task.title, taskTitle)
    assert.ok(['BACKLOG', 'READY'].includes(task.status), task.status)
    assert.equal(task.completionCriteria, checkText)
    assert.notEqual(task.conversationId, first.conversationId)
    const agentTeam = await api(p, '/teams/' + task.teamId)
    assert.equal(agentTeam.directAgentId, env.agent)
    const saved = await api(p, '/tasks/' + task.id)
    assert.ok(!JSON.stringify(saved).includes('退货率 6.00%'))
    assert.ok(!JSON.stringify(saved).includes(sentFile))
    const status = await denied(peer, '/tasks/' + task.id)
    const messageStatus = await denied(peer, '/conversations/' + task.conversationId + '/messages')
    await p.locator('main').getByText(taskTitle, { exact: true }).first().waitFor()
    await reloadActive(p)
    await p.locator('main').getByText(taskTitle, { exact: true }).first().waitFor()
    return {
      id: task.id,
      conversation: task.conversationId,
      team: task.teamId,
      status: task.status,
      denied: [status, messageStatus],
    }
  })
  await check(
    p,
    'PR07',
    '成员收藏与取消、列表和卡片切换、Agent Hub 复用已有定义，无定义编辑或复制权限',
    async () => {
      await open(p, 'bots')
      const row = p.locator('.directory-row').filter({ hasText: '门店核算专员' })
      await btn(p, '列表视图').click()
      await btn(row, '收藏').click()
      await saved((v) => v.DIRECTORY.content.bots.find((b) => b.id === 'ledger')?.fav, 'Bot 收藏')
      await reloadActive(p)
      await btn(row, '取消收藏').click()
      await btn(row, '详情').click()
      assert.ok((await dialog(p).innerText()).includes(env.agent))
      assert.equal(await btn(dialog(p), '复制').count(), 0)
      assert.equal(await btn(dialog(p), '编辑 Agent').count(), 0)
      await p.keyboard.press('Escape')
      await btn(p, '卡片视图').click()
      await btn(p, '引用已有 Agent').click()
      await p.getByPlaceholder('搜索 Agent 名称、职责').fill('门店核算专员')
      await btn(p.locator('.list-row').filter({ hasText: '门店核算专员' }), '打开').click()
      await p.waitForURL(/#\/bot\/ledger/)
      const ids = (await api(p, '/agents?projectId=' + project))
        .filter((b) => b.name === '门店核算专员')
        .map((b) => b.id)
      assert.deepEqual(ids, [env.agent])
      return { ids, canCopy: false }
    },
  )
  await check(p, 'PR03', '工作台称呼跨工作空间保留，私聊历史、记忆和未发草稿不串入其他空间', async () => {
    const alternate = (await api(p, '/projects')).find((x) => x.id === f.projectId).name
    await open(p, 'personal')
    const input = p.getByLabel('工作台称呼')
    const old = await input.inputValue()
    const nickname = '复核' + batch.slice(-7)
    const preference = async (val) =>
      eventually(
        async () => ((await views(p)).PREFERENCES?.content.preferences?.me?.name || '') === val,
        '工作台称呼',
      )
    try {
      await input.fill(nickname)
      await preference(nickname)
      await workspace(p, alternate)
      await p.locator('h1').filter({ hasText: nickname }).waitFor()
      const content =
        JSON.stringify(await views(p, f.projectId)) + (await p.locator('.main-area').innerText())
      for (const forbidden of [privateTag, sentFile, draftFile, note, title, first.id])
        assert.ok(!content.includes(forbidden), forbidden)
      await workspace(p, name)
      await p.locator('h1').filter({ hasText: nickname }).waitFor()
      await (await findSession(title)).locator('button.grow').click()
      assert.equal(await chat(p).inputValue(), privateTag)
      return { project, other: f.projectId, retained: true }
    } finally {
      await open(p, 'personal')
      await input.fill(old)
      await preference(old)
      await workspace(p, name)
    }
  })
  await check(p, 'PR03', '更换私人助理来源，默认不迁移，自动选择发往所选定义，不带入旧私聊', async () => {
    await open(p, 'personal')
    const select = p.getByLabel('私人助理来源')
    const change = async (to) => {
      await select.selectOption(to)
      assert.ok(!(await p.getByLabel(/带入当前助理/).isChecked()))
      await btn(p, '确认更换').click()
      await saved((v) => v.WORKSPACE.content.assistantSources?.me === to, '私人助理来源')
    }
    await change('ledger')
    await reloadActive(p)
    assert.equal(await select.inputValue(), 'ledger')
    await open(p, 'home')
    await p.getByLabel('输入工作内容').fill(input('助理复核', 7))
    const msg = await post(p, /\/conversations\/[^/]+\/messages$/, () => btn(p, '发送').click())
    const result = await receipt(p, msg, 7)
    const history = await saved(
      (v) => v.SESSIONS.content.sessions.find((s) => s.remoteId === msg.conversationId),
      '助理会话',
    )
    const personal = await api(p, '/teams/' + history.remoteTeamId)
    assert.equal(personal.directAgentId, env.agent)
    assert.notEqual(first.conversationId, msg.conversationId)
    assert.ok(!(await p.locator('.thread').innerText()).includes(sentFile))
    await open(p, 'personal')
    await change('cimi')
    return { ...result, source: personal.directAgentId, reset: 'cimi' }
  })
  await check(p, 'PR30', '记忆可纠错、仅本次和停止引用，迁移预览可取消，删除后刷新不再出现', async () => {
    await newChat(p, 'main')
    const oneOff = '当班先列日期 ' + batch
    const one = await receipt(p, await send(p, '记住' + oneOff))
    await btn(p, '仅本次').last().click({ timeout: 2500 })
    await p.getByText('已略过').last().waitFor()
    const source = async () =>
      (await views(p, project)).DIRECTORY.content.bots.find((b) => b.id === 'cimi').personalMemory?.me
    assert.ok(!JSON.stringify((await source()) || {}).includes(oneOff))
    await open(p, 'personal')
    await p.getByLabel('私人助理来源').selectOption('ledger')
    const carry = p.getByLabel(/带入当前助理/)
    assert.equal(await carry.isChecked(), false)
    await carry.check()
    await p.locator('li').filter({ hasText: note }).waitFor()
    await p.screenshot({ path: path + '-migration.png' })
    await btn(p.locator('.personal-fields'), '取消').click()
    assert.equal(await p.getByLabel('私人助理来源').inputValue(), 'cimi')
    await open(p, 'main')
    if (!(await p.locator('.chat-memory').isVisible())) await btn(p, '协作详情').click()
    const area = p.locator('.chat-memory')
    assert.ok((await area.innerText()).includes(note))
    await area.getByLabel('引用我的偏好').uncheck()
    await eventually(async () => (await source()).enabled === false, '停用偏好')
    await btn(area.locator('.row').filter({ hasText: note }), '删除').click()
    await eventually(async () => !(await source()).items.includes(note), '删除记忆')
    await reloadActive(p)
    if (!(await p.locator('.chat-memory').isVisible())) await btn(p, '协作详情').click()
    assert.ok(!(await area.innerText()).includes(note))
    return { oneOff: one, enabled: false, deleted: true }
  })
  owner = await login('owner')
  const agents = (page) => api(page, '/agents?projectId=' + project)
  const byName = (page, n) => page.locator('.directory-row').filter({ hasText: n })
  const assignTo = async (page, n) => page.getByLabel('Bot 名称', { exact: true }).fill(n)
  const adminName = '收款复核 ' + batch
  const description = '核对收款总额，列明差异'
  let published
  await check(owner, 'PR07', '用一句话创建并保存私人草稿，未确认没有可执行定义', async () => {
    await open(owner, 'bots')
    await btn(owner, '添加 Bot').click()
    await owner.getByText('用一句话创建', { exact: true }).click()
    await owner.locator('.builder-prompt textarea').fill('创建一位名叫交接单复核员的助手，负责账单复核')
    await btn(owner, '生成草稿').click()
    await assignTo(owner, adminName)
    await btn(owner, '保存草稿').click()
    const draft = await eventually(
      async () =>
        (await views(owner, project)).DIRECTORY?.content.botDrafts?.find((b) => b.name === adminName),
      '私人草稿',
    )
    await reloadActive(owner)
    await btn(owner.locator('.list-row').filter({ hasText: adminName }), '继续编辑').click()
    assert.equal(await owner.getByLabel('Bot 名称').inputValue(), adminName)
    assert.ok(!(await agents(owner)).some((a) => a.name === adminName))
    assert.ok(!JSON.stringify(await views(p, project)).includes(adminName))
    await btn(owner, '取消').click()
    return { draft: draft.draftId, published: false, otherVisible: false }
  })
  await check(
    owner,
    'PR07/08',
    '手动创建，检查服务与环境，预览不发布，确认后实有私人 Agent 和执行记录',
    async () => {
      await open(owner, 'bots')
      await btn(owner, '添加 Bot').click()
      await owner.getByText('手动创建', { exact: true }).click()
      await assignTo(owner, adminName)
      await owner.getByLabel('专业职责').fill(description)
      await owner.getByLabel('专业指令').fill('核对门店汇总明细，注明计算依据')
      assert.equal(await owner.getByLabel('Bot 可见范围').inputValue(), 'private')
      assert.equal(await owner.getByLabel('执行服务').inputValue(), 'Teams 内置核算')
      assert.equal(await owner.getByLabel('默认执行环境').inputValue(), '本机 Teams 服务')
      await btn(owner, '预览配置').click()
      assert.ok(!(await agents(owner)).some((a) => a.name === adminName))
      await owner.screenshot({ path: path + '-bot-preview.png' })
      const bot = (published = await post(owner, /\/agents$/, () => btn(owner, '确认创建 Bot').click()))
      assert.ok((await agents(owner)).some((a) => a.id === bot.id))
      assert.ok(!(await agents(p)).some((a) => a.id === bot.id))
      assert.equal(bot.description, description)
      assert.equal(bot.model, 'teams-calculator')
      assert.equal(bot.currentVersionNo, 1)
      await owner.waitForURL(/#\/bot\//)
      const result = await receipt(owner, await send(owner, input('发布后核对', 8)), 8)
      return { ...result, id: bot.id, model: bot.model, version: bot.currentVersionNo, private: true }
    },
  )
  await check(
    owner,
    'PR08',
    '编辑指令预览不改已发布定义，发布后生成新版本，既有团队成员关系保持',
    async () => {
      assert.ok(published)
      const roster = async () => (await api(owner, '/teams/' + team + '/members')).map((x) => x.id).sort()
      const previous = await roster()
      await open(owner, 'bots')
      await btn(byName(owner, adminName), '详情').click()
      await btn(dialog(owner), '编辑 Agent').click()
      const revised = '核对各门店汇总明细，注明数量口径及退货率'
      await owner.getByLabel('专业指令').fill(revised)
      await btn(owner, '预览配置').click()
      const preview = owner.locator('[aria-label="草稿试聊"]')
      const ask = preview.getByLabel('试聊明细')
      assert.ok(await btn(preview, '开始试聊').isDisabled())
      const chats = async () => (await views(owner, project)).SESSIONS.content.sessions.map((s) => s.remoteId)
      const before = await chats()
      await ask.fill('门店,有效订单,退货单\n城南,25,7')
      const trial = await post(owner, /\/agents:draft-trial$/, () => btn(preview, '开始试聊').click())
      assert.match(trial.answer, /退货率 28\.00%/)
      await preview.getByRole('status').filter({ hasText: '28.00%' }).waitFor()
      await owner.screenshot({ path: path + '-draft-trial.png' })
      await ask.fill('门店,有效订单,退货单\n城北,25,8')
      assert.equal(await preview.getByRole('status').count(), 0)
      assert.deepEqual(await chats(), before)
      const previousDefinition = (await agents(owner)).find((x) => x.id === published.id)
      assert.equal(previousDefinition.currentVersionNo, 1)
      assert.notEqual(previousDefinition.instructions, revised)
      const bot = await post(owner, new RegExp('/' + published.id + '/versions$'), () =>
        btn(owner, '保存新版本').click(),
      )
      assert.equal(bot.id, published.id)
      assert.equal(bot.currentVersionNo, 2)
      assert.equal((await agents(owner)).find((x) => x.id === bot.id).instructions, revised)
      assert.deepEqual(await roster(), previous)
      return {
        id: bot.id,
        before: 1,
        after: 2,
        rosterPreserved: true,
        trial: { input: '7/25', rate: '28.00%', savedConversations: 0, service: 'Teams 内置核算' },
      }
    },
  )
  await check(owner, 'PR07', '管理员复制预览、取消、停用后重新启用私人 Bot', async () => {
    assert.ok(published)
    await open(owner, 'bots')
    const item = byName(owner, adminName)
    await btn(item, '详情').click()
    await btn(dialog(owner), '复制').click()
    assert.equal(await owner.getByLabel('专业职责').inputValue(), description)
    await btn(owner, '取消').click()
    assert.equal((await agents(owner)).filter((b) => b.name === adminName).length, 1)
    await btn(item, '详情').click()
    await btn(dialog(owner), '停用').click()
    await post(owner, new RegExp('/' + published.id + ':disable$'), () => btn(dialog(owner), '停用').click())
    await btn(owner.locator('.directory-tabs'), '已停用').click()
    await post(owner, new RegExp('/' + published.id + ':enable$'), () => btn(item, '重新启用').click())
    const current = (await agents(owner)).find((b) => b.id === published.id)
    assert.equal(current.status, 'ACTIVE')
    return { id: published.id, restored: current.status }
  })
  await check(owner, 'PR06', '从助理对话修改、预览并确认私人 Bot，原对话可回链', async () => {
    await newChat(owner, 'main')
    const ask = await receipt(owner, await send(owner, '创建一个负责核对交接资料的 Bot ' + batch))
    const candidate = '交接资料助手 ' + batch
    await btn(owner, '编辑并确认Bot').click({ timeout: 3000 })
    await assignTo(owner, candidate)
    await btn(owner, '预览配置').click()
    assert.ok(!(await agents(owner)).some((a) => a.name === candidate))
    const bot = await post(owner, /\/agents$/, () => btn(owner, '确认创建 Bot').click())
    await owner.waitForURL(/#\/bot\//)
    const target = owner.url()
    await owner.goBack()
    await btn(owner, '打开Bot').click()
    await owner.waitForURL(target)
    assert.ok(!(await agents(p)).some((a) => a.id === bot.id))
    return { ...ask, id: bot.id, route: new URL(target).hash }
  })
  await check(
    owner,
    'PR30',
    '成员提交团队建议，管理员跨账号确认、纠正和停用，过期内容仅显示在历史记录',
    async () => {
      const library = '/projects/' + project + '/library'
      const note1 = '交班表先列退款 ' + batch
      const revision = '交班表先列异常订单 ' + batch
      const expired = '上季度台账口径 ' + batch
      const form = (page) => page.locator('.av5-memory-form')
      const row = (page, text) => page.locator('article').filter({ hasText: text })
      const section = async (page) => {
        await open(page, 'assets/memory/review')
        await reloadActive(page)
        await page.getByLabel('团队记忆所属团队').selectOption('review')
      }
      const read = async (text, state) =>
        eventually(
          async () =>
            (await api(peer, library)).find(
              (e) =>
                e.kind === 'MEMORY' &&
                e.value.teamId === team &&
                e.value.content.text === text &&
                e.value.content.state === state,
            ),
          '成员回读团队记忆 ' + state,
        )
      await section(p)
      await btn(p, '提议记住').click()
      await form(p).getByLabel('建议记住的内容').fill(note1)
      await form(p).getByLabel('有效期至（可选）').fill('2020-01-01')
      await btn(p, '提交建议').click()
      await p.getByText('请输入内容，并检查有效期。').waitFor()
      await form(p).getByLabel('有效期至（可选）').fill('2099-01-01')
      await form(p).getByLabel('适用场景（可选）').fill('门店结算')
      await btn(p, '提交建议').click()
      const pending = await read(note1, '待确认')
      assert.equal(pending.value.content.expiry, '2099-01-01')
      assert.equal(await btn(row(p, note1), '查看并确认').count(), 0)
      await section(owner)
      await btn(row(owner, note1), '查看并确认').click()
      await btn(form(owner), '确认记住').click()
      const approved = await read(note1, '已确认')
      await btn(row(owner, note1), '纠正').click()
      await form(owner).getByLabel('建议记住的内容').fill(revision)
      await btn(form(owner), '保存纠正').click()
      const corrected = await read(revision, '已确认')
      await section(peer)
      await row(peer, revision).filter({ hasText: '已生效' }).waitFor()
      await owner.screenshot({ path: path + '-memory.png' })
      await btn(row(owner, revision), '停用').click()
      const disabled = await read(revision, '已停用')
      const chain = [pending, approved, corrected, disabled]
      assert.equal(new Set(chain.map((x) => x.key)).size, 1)
      assert.deepEqual(
        chain.map((x) => x.value.revision),
        [1, 2, 3, 4],
      )
      const historical = await api(owner, library + '/MEMORY/old-' + batch, 'PUT', {
        revision: 0,
        teamId: team,
        content: {
          title: '团队记忆',
          source: 'manual',
          text: expired,
          state: '已确认',
          scope: '门店结算',
          date: '2020-01-01',
          expiry: '2020-02-01',
        },
      })
      await section(peer)
      assert.equal(await row(peer, expired).count(), 0)
      assert.equal(await row(peer, revision).count(), 0)
      await peer.getByRole('button', { name: /查看历史记录/ }).click()
      await row(peer, expired).filter({ hasText: '已过期' }).waitFor()
      await row(peer, revision).filter({ hasText: '已停用' }).waitFor()
      assert.ok(!JSON.stringify(await api(peer, library)).includes(note))
      return {
        key: pending.key,
        states: chain.map((x) => x.value.content.state),
        revisions: chain.map((x) => x.value.revision),
        past: historical.key,
        scope: team,
      }
    },
  )
  await check(p, 'PR05', '助理推荐专家后取消不发送，确认后仅向指定 Bot 新会话发送改写的问题', async () => {
    await open(p, 'home')
    const question = '帮我找一位门店核算专员处理本周门店退货 ' + batch
    const box = p.getByLabel('输入工作内容')
    await box.fill(question)
    const first = await post(p, /\/conversations\/[^/]+\/messages$/, () => btn(p, '发送').click())
    const ask = await receipt(p, first)
    assert.match(p.url(), /#\/main/)
    const conversations = async () =>
      (await views(p, project)).SESSIONS.content.sessions
        .filter((x) => x.target === 'ledger' && x.remoteId)
        .map((x) => x.remoteId)
        .sort()
    const original = await conversations()
    const messages = []
    const observe = (r) => {
      if (r.method() === 'POST' && /\/conversations\/[^/]+\/messages/.test(r.url()))
        messages.push(new URL(r.url()).pathname)
    }
    p.on('request', observe)
    try {
      const suggested = p.locator('.chat-card').filter({ hasText: '门店核算专员' })
      await btn(suggested, '带上问题').click()
      const prompt = p.getByLabel('发送给专业 Bot 的内容')
      assert.equal(await prompt.inputValue(), question)
      await prompt.fill('   ')
      assert.ok(await btn(suggested, '确认发送').isDisabled())
      await prompt.fill('不应发出 ' + batch)
      await btn(suggested, '取消').click()
      await btn(suggested, '带上问题').waitFor()
      assert.deepEqual(await conversations(), original)
      assert.deepEqual(messages, [])
      await btn(suggested, '带上问题').click()
      const selected = input('核算这批明细', 9)
      await prompt.fill(selected)
      const shared = await post(p, /\/conversations\/[^/]+\/messages$/, () =>
        btn(suggested, '确认发送').click(),
      )
      assert.match(p.url(), /#\/bot\/ledger/)
      const result = await receipt(p, shared, 9)
      assert.notEqual(first.conversationId, shared.conversationId)
      assert.equal(messages.length, 1)
      const data = (await api(p, '/conversations/' + shared.conversationId + '/messages')).items
      assert.deepEqual(
        data.filter((m) => !m.activationId).map((m) => m.content.text),
        [selected],
      )
      for (const forbidden of [question, '不应发出', note, sentFile, privateTag])
        assert.ok(!JSON.stringify(data).includes(forbidden))
      return { ask, result, posts: messages.length, cancelPosts: 0 }
    } finally {
      p.off('request', observe)
    }
  })
  await check(p, 'PR03', '更换来源后从侧栏继续发送，旧助理的私聊记录仍在历史中', async () => {
    await newChat(p, 'main')
    const oldTitle = '来源切换前 ' + batch
    const baseline = await receipt(p, await send(p, input('来源切换前', 10)), 10)
    const protectedDraft = '来源切换前未发 ' + batch
    await chat(p).fill(protectedDraft)
    await saved(
      (v) => Object.values(v.DRAFTS.content.drafts).some((d) => d.text === protectedDraft),
      '切换前草稿',
    )
    await open(p, 'personal')
    const change = async (value) => {
      await p.getByLabel('私人助理来源').selectOption(value)
      await btn(p, '确认更换').click()
      await saved((v) => v.WORKSPACE.content.assistantSources?.me === value, '切换来源')
    }
    await change('ledger')
    try {
      await open(p, 'main')
      assert.notEqual(await chat(p).inputValue(), protectedDraft)
      const sent = await send(p, input('来源切换后', 11))
      assert.notEqual(sent.conversationId, baseline.conversation)
      const changed = await saved(
        (v) => v.SESSIONS.content.sessions.find((s) => s.remoteId === sent.conversationId),
        '新来源会话',
      )
      const old = (await views(p, project)).SESSIONS.content.sessions.find(
        (s) => s.remoteId === baseline.conversation,
      )
      assert.ok(old, '发送后旧会话没有被保存 ' + baseline.conversation + ' -> ' + sent.conversationId)
      assert.notEqual(old.id, changed.id)
      const newer = await receipt(p, sent, 11)
      await reloadActive(p)
      await history(oldTitle)
      await entries.filter({ hasText: oldTitle }).locator('button.grow').click()
      const thread = await p.locator('.thread').innerText()
      assert.ok(thread.includes('退货率 20.00%'))
      assert.ok(!thread.includes('来源切换后'))
      assert.equal(await chat(p).count(), 0)
      await p.locator('.chat-foot').filter({ hasText: '只读' }).waitFor()
      await p.screenshot({ path: path + '-old-source.png' })
      await btn(p, '与当前助理新建对话').click()
      assert.equal(await chat(p).inputValue(), '')
      await open(p, 'personal')
      await change('cimi')
      await open(p, 'main')
      await history(oldTitle)
      await entries.filter({ hasText: oldTitle }).locator('button.grow').click()
      assert.equal(await chat(p).inputValue(), protectedDraft)
      return { baseline, newer, readOnly: true, restoredDraft: true }
    } finally {
      await reloadActive(p)
      await open(p, 'personal')
      if ((await p.getByLabel('私人助理来源').inputValue()) !== 'cimi') await change('cimi')
    }
  })
  await check(owner, 'PR07', '同名私人定义和工作空间定义按权限区分，详情显示独立 Agent ID', async () => {
    const sameName = '门店核算专员'
    const alternate = await api(owner, '/agents', 'POST', {
      name: sameName,
      projectId: project,
      clientKey: 'personal-' + batch,
      personal: true,
      providerCode: 'OPENCODE_ACP',
      model: 'teams-calculator',
      description: '只核对本人账单',
      instructions: '仅使用当前明细',
      autoPostOutput: true,
    })
    assert.notEqual(alternate.id, env.agent)
    await open(owner, 'bots')
    await reloadActive(owner)
    const rows = byName(owner, sameName)
    assert.equal(await rows.count(), 2)
    const privateDirectory = rows.filter({ hasText: '仅自己' })
    const shared = rows.filter({ hasNotText: '仅自己' })
    assert.equal(await privateDirectory.count(), 1)
    assert.equal(await shared.count(), 1)
    for (const [row, id] of [
      [privateDirectory, alternate.id],
      [shared, env.agent],
    ]) {
      await btn(row, '详情').click()
      assert.ok((await dialog(owner).innerText()).includes(id))
      await owner.keyboard.press('Escape')
    }
    const visible = (await agents(p)).filter((b) => b.name === sameName).map((x) => x.id)
    assert.deepEqual(visible, [env.agent])
    return { name: sameName, ownerIds: [alternate.id, env.agent], reviewerIds: visible }
  })
  await check(owner, 'PR03', '私人助理来源停用后保留工作入口，可直接选择团队发消息', async () => {
    assert.ok(published)
    await open(owner, 'personal')
    const select = owner.getByLabel('私人助理来源')
    const id = await select.locator('option').filter({ hasText: adminName }).getAttribute('value')
    const set = async (key) => {
      await select.selectOption(key)
      await btn(owner, '确认更换').click()
      await eventually(
        async () => (await views(owner, project)).WORKSPACE.content.assistantSources?.me === key,
        '管理员私人助理来源',
      )
    }
    await set(id)
    await open(owner, 'bots')
    const row = byName(owner, adminName)
    await btn(row, '详情').click()
    await btn(dialog(owner), '停用').click()
    await post(owner, new RegExp('/' + published.id + ':disable$'), () => btn(dialog(owner), '停用').click())
    try {
      await open(owner, 'main')
      await owner
        .getByText(/当前助理不可用/)
        .first()
        .waitFor()
      await open(owner, 'home')
      await owner.locator('.target-pick').click()
      assert.ok(await owner.locator('.desk-items button').filter({ hasText: '自动选择' }).isDisabled())
      await owner.locator('.desk-items button').filter({ hasText: teamName }).click()
      const text = '本周交班归档 ' + batch
      await owner.getByLabel('输入工作内容').fill(text)
      const msg = await post(owner, new RegExp('/' + channel + '/messages$'), () =>
        btn(owner, '发送').click(),
      )
      assert.equal(
        (await publicHistory()).filter((x) => x.id === msg.id && x.content.text === text).length,
        1,
      )
      return { disabled: published.id, channel, message: msg.id }
    } finally {
      await open(owner, 'personal')
      await set('cimi')
      await open(owner, 'bots')
      await btn(owner.locator('.directory-tabs'), '已停用').click()
      await post(owner, new RegExp('/' + published.id + ':enable$'), () => btn(row, '重新启用').click())
    }
  })
  report.lastBuild = await build()
  assert.equal(report.lastBuild, report.build, '运行期间产品包发生变化')
} finally {
  for (const [page, previous] of prior) {
    try {
      await page.reload()
      await workspace(page, previous)
      await eventually(async () => {
        const active = (await views(page)).PREFERENCES?.content.teamId
        return active !== report.fixture?.project
      }, '恢复原工作空间')
    } catch (e) {
      report.errors.push({ restore: safeError(e.message).slice(0, 200) })
    }
  }
  await browser.close()
  if (report.errors.length) process.exitCode = 1
  report.finished = new Date().toISOString()
  if (process.env.CIMI_TRACE) {
    const trace = await readFile(results + 'observations/conversations.jsonl', 'utf8')
    const events = trace
      .trim()
      .split('\n')
      .filter(Boolean)
      .map((line) => JSON.parse(line))
    for (const row of rows) {
      const actions = events.filter((e) => e.at >= row.started && e.at <= row.finished)
      row.controls = [...new Set(actions.map((e) => e.id).filter(Boolean))]
      row.receipts = actions
        .filter((e) => e.type === 'response' && e.method !== 'GET')
        .map(({ role, method, pathname, status }) => ({ role, method, pathname, status }))
    }
  }
  report.total = rows.length
  report.passed = rows.filter((row) => row.pass).length
  report.failed = rows.filter((row) => !row.pass).map((row) => row.n)
  await persist()
  console.log('RESULT', rows.filter((r) => r.pass).length, '/', rows.length, report.errors)
}
