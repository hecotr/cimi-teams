import assert from 'node:assert/strict'
import { createHash } from 'node:crypto'
import { execFileSync } from 'node:child_process'
import { fstatSync, statSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { readFile, writeFile, rename, appendFile, mkdir, readdir } from 'node:fs/promises'
import { launch } from '../browser.mjs'
import { setTimeout as sleep } from 'node:timers/promises'
import { origin, results, api, fixture, serviceFetch } from './session.mjs'
import { observe } from './observe.mjs'

assert.equal(origin, 'https://127.0.0.1:5444')
assert.equal(process.env.CIMI_URL, origin)
assert.equal(process.env.CIMI_TRACE, '1')
const batch = Date.now().toString(36)
const trace = results + 'observations/suggestion-cards.jsonl'
const logPath = results + 'suggestion-cards.log'
const logMeta = statSync(logPath, { throwIfNoEntry: false })
const stdout = fstatSync(1)
const redirected = logMeta?.dev === stdout.dev && logMeta?.ino === stdout.ino
await mkdir(results + 'archive', { recursive: true })
for (const old of [
  trace,
  ...(await readdir(results))
    .filter((x) => /^suggestion-cards[.-]/.test(x) && !(redirected && x === 'suggestion-cards.log'))
    .map((x) => results + x),
])
  await rename(old, results + 'archive/' + batch + '-' + old.split('/').at(-1)).catch((e) => {
    if (e.code !== 'ENOENT') throw e
  })
const root = new URL('../../../../', import.meta.url)
const revision = async () =>
  (await readFile(new URL('.trellis/.runtime/teams-acceptance/ready', root), 'utf8')).trim()
const browser = await launch()
const output = results + 'suggestion-cards'
const report = {
  pass: false,
  batch,
  origin,
  startedAt: new Date().toISOString(),
  revision: await revision(),
  attachmentReads: [],
  screens: [],
  screenshots: [],
  accounts: [],
  mode: null,
  checks: [],
  errors: [],
  requests: [],
}
async function log(...args) {
  const line = new Date().toISOString() + ' ' + args.join(' ')
  console.log(line)
  if (!redirected) await appendFile(logPath, line + '\n')
}
const persist = () => writeFile(output + '.json', JSON.stringify(report, null, 2) + '\n')
const btn = (p, name) => p.getByRole('button', { name, exact: true })
const modal = (p) => p.locator('dialog[open]').last()
async function login(role) {
  assert.ok(['cardlead' + batch, 'cardpeer' + batch].includes(role))
  const script = fileURLToPath(new URL('../../../../scripts/production/account.sh', import.meta.url))
  execFileSync(
    'bash',
    [script, 'acceptance', 'add', role, (role.startsWith('cardlead') ? '交付主管 ' : '门店复核 ') + batch],
    { stdio: 'ignore' },
  )
  const context = await browser.newContext({
    viewport: { width: 1440, height: 940 },
    hasTouch: true,
    ignoreHTTPSErrors: true,
  })

  const p = await context.newPage()
  report.accounts.push(role)
  monitor(p, role)
  await p.goto(origin + '/')
  await p.getByLabel('账号', { exact: true }).fill(role)
  const password = await readFile(
    new URL('../../../../.trellis/.runtime/teams-acceptance/initial/' + role + '.txt', import.meta.url),
    'utf8',
  )
  await p
    .getByLabel('密码', { exact: true })
    .fill(password.trim())
    .catch(() => {
      throw Error('密码字段不可用')
    })
  const [logged, me] = await Promise.all([
    p.waitForResponse((r) => r.url() === origin + '/auth/login'),
    p.waitForResponse((r) => r.url() === origin + '/api/v1/me'),
    btn(p, '登录').click(),
  ])
  assert.equal(logged.status(), 303)
  const { data } = await me.json()
  const status = await (await p.request.get(origin + '/auth/status')).json()
  assert.equal(status.mode, 'acceptance')
  assert.equal(status.revision, report.revision)
  report.mode = status.mode
  await observe(p, role, results)
  await p.reload()
  assert.equal(data.username, role)
  assert.deepEqual(data.roles, ['USER'])
  await p.locator('.main-area,.start-workbench').first().waitFor()
  return { p, id: data.id, name: data.displayName }
}
function monitor(p, role) {
  p.setDefaultTimeout(9000)
  p.on('pageerror', (e) => report.errors.push(e.message.slice(0, 140)))
  p.on('response', (r) => {
    const path = new URL(r.url()).pathname,
      method = r.request().method()
    if (method === 'GET' && path.includes('/attachments/'))
      report.attachmentReads.push({ role, path, status: r.status() })
    if (path.startsWith('/api/v1/') && method !== 'GET')
      report.requests.push({ at: Date.now(), role, path, method, status: r.status() })
  })
}
const key = 'suggestion' + batch
const roomName = '东区退款小组' + batch
const projectName = '华东退款单稽核 ' + batch
const sendTo = (p, path, body) => api(p, path, 'POST', body, { Origin: origin })
const input = (p) => p.getByLabel('输入消息', { exact: true })
const views = (p) => api(p, '/me/workbench/views?projectId=' + report.project)
const digest = (body) => createHash('sha256').update(body).digest('hex')
const tags = (p, ref) => p.locator('.composer .draft-files button').filter({ hasText: ref })
const shot = async (p, label) => {
  const file = 'suggestion-cards-' + label + '.png'
  await p.screenshot({ path: results + file, animations: 'disabled' })
  report.screenshots.push(file)
  report.screens.push(file)
}
const reload = async (p) => {
  await p.reload({ waitUntil: 'domcontentloaded' })
  await input(p).waitFor()
}
async function setup(a, b) {
  const p = a.p,
    q = b.p
  assert.deepEqual(await api(p, '/projects'), [])
  assert.deepEqual(await api(q, '/projects'), [])
  const project = await sendTo(p, '/projects', { name: projectName, code: 'R' + batch.toUpperCase() })
  assert.equal(project.ownerUserId, a.id)
  report.project = project.id
  const admin = fixture().users.owner
  const base = '/projects/' + project.id
  await sendTo(p, base + '/members', { members: [{ userId: admin, role: 'ADMIN' }] })
  try {
    report.agent = (await attachAgent(project, 'cimi', '私人助理')).id
  } finally {
    await api(p, base + '/members/' + admin, 'DELETE', undefined, { Origin: origin })
  }
  assert.ok(!(await api(p, base + '/members')).some((m) => m.userId === admin))
  for (const [index, title] of refNames.entries()) {
    const value = {
      title,
      type: '知识',
      category: '知识库',
      scope: '工作空间',
      bindings: [],
      source: '门店结算',
      content: '按批次登记退货复核说明 ' + index,
      expiry: '',
      version: '1.0',
      status: '已发布',
    }
    await api(
      p,
      base + '/library/RESOURCE/' + batch + index,
      'PUT',
      { revision: 0, content: value },
      { Origin: origin },
    )
  }
  const invitation = await sendTo(p, '/projects/' + project.id + '/invitations', {
    userId: b.id,
    role: 'MEMBER',
  })
  await sendTo(q, '/project-invitations/' + invitation.id + ':accept')
  const team = await sendTo(p, '/teams', {
    projectId: project.id,
    clientKey: key,
    name: roomName,
    description: '交接门店净订单和退款原件',
  })
  report.team = team.id
  await sendTo(p, '/teams/' + team.id + '/members', { members: [{ type: 'HUMAN', userId: b.id }] })
  const roster = await api(q, '/teams/' + team.id + '/members')
  assert.deepEqual(roster.map((m) => m.userId).sort(), [a.id, b.id].sort())
  report.channel = (await api(p, '/conversations?teamId=' + team.id + '&type=TEAM_CHANNEL')).find(
    (c) => c.defaultChannel,
  ).id
  for (const page of [p, q]) {
    await page.reload()
    await page.locator('.team-switch summary').filter({ hasText: projectName }).waitFor()
    await page.goto(origin + '/#/room/' + key)
    await input(page).waitFor()
    assert.ok(await input(page).isEnabled())
  }
}
async function check(page, name, fn) {
  const item = { name, pass: false, started: new Date().toISOString() }
  report.checks.push(item)
  try {
    item.evidence = await fn()
    item.pass = true
    await log('PASS', name)
    return item.evidence
  } catch (e) {
    item.error = e.message.slice(0, 480)
    await shot(page, 'failed-' + report.checks.length).catch(() => {})
    await log('FAIL', name, item.error)
    throw e
  } finally {
    item.finished = new Date().toISOString()
    await persist()
  }
}
async function attachAgent(project, clientKey, name) {
  const res = await serviceFetch('/api/v1/agents', 'me', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({
      projectId: project.id,
      clientKey,
      name,
      personal: false,
      providerCode: 'OPENCODE_ACP',
      model: 'teams-calculator',
      instructions: '依据台账记录核对门店结算明细与退款率',
      description: '逐单核对发票与退货率',
      autoPostOutput: true,
    }),
  })
  const j = await res.json()
  assert.equal(j.code, 'OK', j.message)
  return j.data
}
const refNames = ['复核口径 ' + batch, '稽核旁注 ' + batch]
const files = [
  { name: 'suggestion-cards-' + batch + '-public.txt', body: '公开退款率为 5%，仅核对单据编号 ' + batch },
  { name: 'suggestion-cards-' + batch + '-private.txt', body: '私人降价额度不公开 ' + batch },
]
const shareText = '核对退款凭证后登记到账日期 ' + batch
const original = '私聊标记仅限主管 ' + batch
const message = (p, id) => p.locator('[data-message="' + id + '"]')
const card = (p, id) => message(p, id).locator('.chat-card')
const tasks = (p) => api(p, '/tasks?rootOnly=true')
const teamMessages = async (p) =>
  (await api(p, '/conversations/' + report.channel + '/messages?limit=200')).items
const controls = [
  'chatV5Cards-257-13',
  'chatV5Cards-262-13',
  'chatV5Cards-344-7',
  'chatV5Cards-365-7',
  'chatV5Cards-368-11',
  'chatV5Cards-374-11',
  'chatV5Cards-380-9',
  'chatV5Cards-383-9',
]
async function until(read, label) {
  const end = Date.now() + 12500
  do {
    const value = await read()
    if (value) return value
    await sleep(100)
  } while (Date.now() < end)
  throw Error('未读到 ' + label)
}
async function recorded(p, row, predicate = () => true) {
  return until(async () => {
    const data = await views(p)
    const s = data.SESSIONS?.content.sessions.find((x) => x.remoteId === row.conversationId)
    const saved = s?.messages.find((m) => m.remoteId === row.id)
    if (saved && !s.running && predicate(saved.card)) return saved
  }, '私人会话写回')
}
async function fresh(p) {
  await p.goto(origin + '/#/main')
  await btn(p.locator('.topbar'), '新对话').click()
  await input(p).waitFor()
  assert.equal(await input(p).inputValue(), '')
}
async function sendPrivate(p, text, attachments = false) {
  await fresh(p)
  const composer = p.locator('.composer')
  if (attachments) {
    await btn(composer, '添加上下文').click()
    for (const name of refNames) {
      const item = modal(p).locator('button.menu-row').filter({ hasText: name })
      await item.click()
      assert.equal(await item.getAttribute('aria-pressed'), 'true')
    }
    await btn(modal(p), '应用引用').click()
    const [chooser] = await Promise.all([p.waitForEvent('filechooser'), btn(composer, '添加附件').click()])
    for (const f of files) await writeFile(results + f.name, f.body)
    await chooser.setFiles(files.map((f) => results + f.name))
    for (const name of [...refNames, ...files.map((f) => f.name)]) await tags(p, name).waitFor()
  }
  await input(p).fill(text)
  const [resp] = await Promise.all([
    p.waitForResponse((r) => r.request().method() === 'POST' && /\/messages(:withFiles)?$/.test(r.url())),
    btn(composer, '发送消息').click(),
  ])
  const value = await resp.json()
  assert.equal(value.code, 'OK')
  const row = value.data
  assert.equal(row.content.text, text)
  assert.notEqual(row.conversationId, report.channel)
  await message(p, row.id).waitFor()
  if (attachments) {
    assert.equal(row.content.refs.length, 2)
    assert.deepEqual(
      row.content.files.map((f) => f.name),
      files.map((f) => f.name),
    )
    assert.ok(refNames.every((name) => row.content.refs.some((x) => x.includes(name))))
  }
  await recorded(p, row)
  await btn(composer, '发送消息').waitFor()
  return row
}
const sharePrompt = '请转发给《' + roomName + '》 ' + original
const discussPrompt = '创建任务 复核净退款额 ' + batch
async function verifyPersonal(p, q, row) {
  const history = (await api(p, '/conversations/' + row.conversationId + '/messages?limit=100')).items
  assert.equal(history.filter((m) => m.id === row.id).length, 1)
  const forbidden = await q.request.get(origin + '/api/v1/conversations/' + row.conversationId + '/messages')
  assert.ok([403, 404].includes(forbidden.status()))
  assert.ok(!JSON.stringify(await teamMessages(q)).includes(row.content.text))
  return {
    id: row.id,
    conversation: row.conversationId,
    peerDenied: forbidden.status(),
    attachments: row.content.files?.length || 0,
    refs: row.content.refs?.length || 0,
  }
}
async function scenarios(p, q) {
  const source = await sendPrivate(p, sharePrompt, true)
  const sourceHash = new URL(p.url()).hash
  await check(p, '两份原件与两项知识引用只进入新建私人助理会话，另一成员无权查看', async () => {
    await shot(p, 'private')
    assert.equal((await tasks(p)).length, 0)
    assert.equal((await teamMessages(q)).length, 0)
    return verifyPersonal(p, q, source)
  })
  if (process.env.CIMI_PREFLIGHT === '1') {
    const task = await sendPrivate(p, discussPrompt)
    await shot(p, 'task-baseline')
    report.preflight = {
      handoff: !!(await recorded(p, source)).card,
      task: !!(await recorded(p, task)).card,
      taskMessage: task.id,
    }
    await verifyPersonal(p, q, task)
    assert.equal((await tasks(p)).length, 0)
    return
  }
  await verifyTouchPreview(p, q, source)
  await verifyForward(p, q, source, sourceHash)
  await verifyTasks(p, q)
  await verifyRevoked(p, q)
}
const checkbox = (scope, label) => scope.locator('label').filter({ hasText: label }).getByRole('checkbox')
const postedMessages = () =>
  report.requests.filter(
    (r) => r.method === 'POST' && r.path.startsWith('/api/v1/conversations/' + report.channel + '/messages'),
  )
const postedTasks = () =>
  report.requests.filter(
    (r) => r.method === 'POST' && ['/api/v1/tasks', '/api/v1/messages:toTask'].includes(r.path),
  )
const sourcePage = async (p, hash, id) => {
  await p.goto(origin + '/' + hash)
  await reload(p)
  await message(p, id).waitFor()
}
async function touchTargets(p, scope, width) {
  const visible = () => scope.locator('button').evaluateAll((buttons) =>
    buttons.map((button) => {
      const r = button.getBoundingClientRect()
      const hit = document.elementFromPoint(r.x + r.width / 2, r.y + r.height / 2)
      return { name: button.innerText, accessible: button.contains(hit), latest: !!hit?.closest('.latest') }
    }),
  )
  const before = await visible()
  if (before.some((b) => !b.accessible)) {
    await shot(p, 'scroll-' + width)
    const session = await p.context().newCDPSession(p)
    try {
      // Perform a real upward finger swipe when a floating chat action overlaps the preview.
      const touch = (type, y) => session.send('Input.dispatchTouchEvent', {
        type, touchPoints: y ? [{ x: 24, y }] : [],
      })
      await touch('touchStart', 360)
      for (const y of [348, 328, 308, 288, 272]) {
        await sleep(50)
        await touch('touchMove', y)
      }
      await sleep(120)
      await touch('touchEnd')
      await sleep(150)
    } finally {
      await session.detach()
    }
  }
  const after = await visible()
  assert.ok(after.length === 2 && after.every((b) => b.accessible), JSON.stringify({before,after}))
  return { before, after }
}

async function verifyTouchPreview(p, q, source) {
  const scope = card(p, source.id)
  const previous = p.viewportSize()
  try {
    for (const width of [320, 390, 768]) {
      await check(p, width + ' 像素触屏逐项选择并撤回附件与引用，未确认前没有公开消息', async () => {
        await p.setViewportSize({ width, height: width === 320 ? 680 : 844 })
        const ref = checkbox(scope, refNames[0])
        const file = checkbox(scope, files[0].name)
        assert.equal(await scope.locator('input:checked').count(), 0)
        await ref.tap()
        await file.tap()
        assert.equal(await scope.locator('input:checked').count(), 2)
        const confirm = btn(scope, '确认发送')
        await confirm.scrollIntoViewIfNeeded()
        const boxes = await scope.locator('textarea, input, button').evaluateAll((controls) =>
          controls.map((control) => {
            const box = control.getBoundingClientRect()
            return { left: box.left, right: box.right, visible: box.width > 0 && box.height > 0 }
          }),
        )
        assert.equal(boxes.length, 7)
        assert.ok(boxes.every((b) => b.visible && b.left >= -1 && b.right <= width + 1), JSON.stringify(boxes))
        assert.ok(await p.evaluate(() => document.documentElement.scrollWidth <= innerWidth + 1))
        const hitTest = await touchTargets(p, scope, width)
        await shot(p, 'touch-' + width)
        await file.tap()
        await ref.tap()
        assert.equal(await scope.locator('input:checked').count(), 0)
        assert.equal(postedMessages().length, 0)
        assert.equal((await teamMessages(q)).length, 0)
        return { width, boxes, hitTest, selected: 2, after: 0, publicMessages: 0 }
      })
    }
  } finally {
    await p.setViewportSize(previous)
  }
}

async function verifyForward(p, q, source, sourceHash) {
  await check(p, '选择两份材料后取消转交，重载后保持取消且成员未获得私聊或附件权限', async () => {
    const scope = card(p, source.id)
    await scope.getByText(roomName, { exact: true }).waitFor()
    assert.equal(await scope.getByRole('checkbox').count(), 4)
    assert.equal(await scope.locator('input:checked').count(), 0)
    await checkbox(scope, refNames[1]).check()
    await checkbox(scope, files[1].name).check()
    const previous = p.viewportSize()
    await p.setViewportSize({ width: 320, height: 680 })
    await btn(scope, '确认发送').scrollIntoViewIfNeeded()
    const cancellation = await touchTargets(p, scope, 320)
    await btn(scope, '取消').tap()
    await p.setViewportSize(previous)
    await message(p, source.id)
      .getByText(/已取消/)
      .waitFor()
    await recorded(p, source, (c) => c?.cancelled)
    await reload(p)
    await message(p, source.id)
      .getByText(/已取消/)
      .waitFor()
    await shot(p, 'cancelled')
    const info = await verifyPersonal(p, q, source)
    const denied = await q.request.get(
      origin + '/api/v1/conversations/' + source.conversationId + '/messages/' + source.id + '/attachments/1',
    )
    assert.ok([403, 404].includes(denied.status()))
    assert.equal((await teamMessages(q)).length, 0)
    assert.equal(postedMessages().length, 0)
    return { ...info, cancellation, publicMessages: 0, unsharedFileDenied: denied.status(), persisted: true }
  })
  const row = await sendPrivate(p, '请转发给 ' + roomName + ' ' + original + ' 不公开原件备注', true)
  const url = new URL(p.url()).hash
  assert.notEqual(sourceHash, url)
  const scope = card(p, row.id)
  await check(p, '重载另一条私人转交建议，正文可修改，勾选可撤销，空白禁止共享', async () => {
    const saved = await recorded(p, row, (c) => c?.type === 'handoff')
    assert.equal(saved.card.executor, key)
    await reload(p)
    await scope.getByText(roomName, { exact: true }).waitFor()
    const field = scope.getByLabel('发送到团队的内容')
    assert.ok((await field.inputValue()).includes(original))
    assert.equal(await scope.getByRole('checkbox').count(), 4)
    assert.equal(await scope.locator('input:checked').count(), 0)
    await field.fill('   ')
    assert.ok(await btn(scope, '确认发送').isDisabled())
    await field.fill(shareText)
    for (const name of [refNames[0], refNames[1], files[0].name, files[1].name]) {
      await checkbox(scope, name).check()
    }
    for (const name of [refNames[1], files[1].name]) {
      await checkbox(scope, name).uncheck()
    }
    assert.equal(await scope.locator('input:checked').count(), 2)
    assert.ok(await btn(scope, '确认发送').isEnabled())
    await shot(p, 'selection')
    assert.equal((await teamMessages(q)).length, 0)
    return {
      request: row.id,
      team: report.team,
      selected: [refNames[0], files[0].name],
      removed: [refNames[1], files[1].name],
      afterReload: true,
    }
  })
  const receipt = await check(
    p,
    '双击确认发送，团队只新增一条修改后的消息，成员实际下载所选原件',
    async () => {
      const [res] = await Promise.all([
        p.waitForResponse(
          (r) =>
            r.request().method() === 'POST' &&
            r.url() === origin + '/api/v1/conversations/' + report.channel + '/messages:withFiles',
        ),
        btn(scope, '确认发送').dblclick({ delay: 30 }),
      ])
      const body = await res.json()
      assert.equal(body.code, 'OK')
      const publicMsg = body.data
      assert.equal(publicMsg.content.text, shareText)
      assert.equal(publicMsg.conversationId, report.channel)
      const sourceCard = (await recorded(p, row)).card
      assert.equal(sourceCard.requestId, res.request().postDataJSON().clientMsgId)
      assert.equal(sourceCard.files, undefined)
      assert.equal(sourceCard.refs, undefined)
      await message(p, row.id)
        .getByRole('button', { name: /已发送.*返回/ })
        .waitFor()
      assert.equal(new URL(p.url()).hash, url)
      await until(async () => {
        const stored = (await views(p)).SESSIONS.content.sessions.find(
          (s) => s.target === key && s.kind === 'public',
        )
        return (
          stored &&
          !stored.running &&
          stored.messages.find((m) => m.id === sourceCard.requestId && m.remoteId === publicMsg.id)
        )
      }, '团队消息送达并关联到原确认卡')
      await reload(q)
      const actual = await teamMessages(q)
      assert.equal(actual.length, 1)
      const visible = actual[0]
      assert.equal(visible.id, publicMsg.id)
      assert.equal((await teamMessages(p)).filter((m) => m.id === visible.id).length, 1)
      assert.equal(visible.content.text, shareText)
      assert.deepEqual(visible.content.refs, [row.content.refs.find((x) => x.includes(refNames[0]))])
      assert.deepEqual(
        visible.content.files.map((x) => x.name),
        [files[0].name],
      )
      const sent = JSON.stringify(actual)
      for (const sensitive of [
        files[1].name,
        files[1].body,
        refNames[1],
        original,
        source.id,
        row.id,
        row.conversationId,
      ]) {
        assert.ok(!sent.includes(sensitive), '团队消息中出现未选信息')
      }
      const bubble = message(q, visible.id)
      await bubble.waitFor()
      assert.equal(await bubble.count(), 1)
      assert.ok((await bubble.innerText()).includes(refNames[0]))
      assert.equal(await q.getByText(original, { exact: false }).count(), 0)
      const [download] = await Promise.all([
        q.waitForEvent('download'),
        btn(bubble, '下载 ' + files[0].name).click(),
      ])
      const downloaded = await readFile(await download.path())
      assert.equal(download.suggestedFilename(), files[0].name)
      assert.deepEqual(downloaded, Buffer.from(files[0].body))
      const publicPath =
        '/api/v1/conversations/' + report.channel + '/messages/' + visible.id + '/attachments/'
      const selected = await q.request.get(origin + publicPath + '0')
      const absent = await q.request.get(origin + publicPath + '1')
      assert.equal(selected.status(), 200)
      assert.deepEqual(await selected.body(), downloaded)
      assert.ok([403, 404].includes(absent.status()))
      const privatePath =
        '/api/v1/conversations/' + row.conversationId + '/messages/' + row.id + '/attachments/1'
      const privatelyKept = await p.request.get(origin + privatePath)
      assert.equal((await privatelyKept.body()).toString(), files[1].body)
      const refused = await q.request.get(origin + privatePath)
      assert.ok([403, 404].includes(refused.status()))
      const copied = report.attachmentReads.filter(
        (e) => e.role === report.accounts[0] && e.path.includes('/' + row.id + '/attachments/'),
      )
      assert.equal(copied.length, 1)
      assert.ok(copied[0].path.endsWith('/0') && copied[0].status === 200)
      await shot(q, 'receipt')
      assert.equal(postedMessages().length, 1)
      return {
        id: visible.id,
        attempt: '双击',
        sourceCardLinked: true,
        published: actual.length,
        refs: visible.content.refs,
        file: download.suggestedFilename(),
        bytes: downloaded.length,
        digest: digest(downloaded),
        absentIndex: absent.status(),
        privateFileDenied: refused.status(),
        privateSource: await verifyPersonal(p, q, row),
      }
    },
  )
  await check(p, '完成卡片返回团队，刷新后仍只显示同一条公共消息', async () => {
    await sourcePage(p, url, row.id)
    const open = message(p, row.id).getByRole('button', { name: /已发送.*返回/ })
    await open.waitFor()
    assert.ok((await open.innerText()).includes(roomName))
    await shot(p, 'done')
    await open.click()
    await p.waitForURL((u) => u.hash === '#/team/' + key || u.hash === '#/room/' + key)
    await message(p, receipt.id).waitFor()
    await reload(p)
    await message(p, receipt.id).waitFor()
    assert.equal(postedMessages().length, 1)
    assert.equal((await teamMessages(q)).length, 1)
    return { publicMessage: receipt.id, team: report.team, posts: postedMessages().length }
  })
}
async function createWithCard(p, row, title, start) {
  const scope = card(p, row.id)
  await scope.getByLabel('任务目标', { exact: true }).fill(title)
  const [res] = await Promise.all([
    p.waitForResponse((r) => r.request().method() === 'POST' && /\/(tasks|messages:toTask)$/.test(r.url())),
    btn(scope, start ? '立即执行' : '先讨论').click(),
  ])
  const result = await res.json()
  assert.equal(result.code, 'OK')
  const posted = res.request().postDataJSON()
  assert.equal((posted.task || posted).autoStart, start)
  const item = await api(p, '/tasks/' + result.data.id)
  assert.equal(item.title, title)
  assert.equal(item.status, start ? 'IN_PROGRESS' : 'READY')
  assert.notEqual(item.conversationId, row.conversationId)
  assert.equal((await api(p, '/teams/' + item.teamId)).directAgentId, report.agent)
  const roots = await tasks(p)
  assert.equal(roots.filter((t) => t.title === title).length, 1)
  await p.locator('.task-intro').getByText(title, { exact: true }).first().waitFor()
  await shot(p, start ? 'executing' : 'discussion')
  const linked = await recorded(p, row, (c) => !!c?.done)
  assert.equal(linked.card.requestId, linked.card.done)
  const originalTaskPath = new URL(p.url()).hash
  await btn(p.locator('.task-intro'), '返回原讨论').click()
  await message(p, row.id).waitFor()
  await reload(p)
  await message(p, row.id).waitFor()
  assert.equal(await btn(message(p, row.id), '先讨论').count(), 0)
  const link = p.locator('button.team-task-link').filter({ hasText: title })
  await link.waitFor()
  assert.equal(await link.count(), 1)
  await link.click()
  await p.waitForURL((u) => u.hash === originalTaskPath)
  await p.locator('.task-intro').getByText(title, { exact: true }).first().waitFor()
  assert.equal((await tasks(p)).filter((t) => t.title === title).length, 1)
  return {
    id: item.id,
    status: item.status,
    executor: item.teamId,
    conversationId: item.conversationId,
    autoStart: start,
    reopenedSameDiscussion: true,
    title,
    source: row.id,
  }
}
async function verifyTasks(p, q) {
  const row = await sendPrivate(p, discussPrompt)
  const scope = card(p, row.id)
  const title = '核对净退款额与优惠抵扣 ' + batch
  await check(p, '私人任务建议可改目标，编辑详情保留预填值，取消不预建单', async () => {
    const field = scope.getByLabel('任务目标', { exact: true })
    await field.waitFor()
    assert.equal(await field.inputValue(), discussPrompt.slice('创建任务 '.length))
    await field.fill('  ')
    for (const name of ['编辑详情', '先讨论', '立即执行']) assert.ok(await btn(scope, name).isDisabled())
    await field.fill(title)
    await btn(scope, '编辑详情').click()
    const sheet = p.locator('.wk-sheet')
    await sheet.waitFor()
    assert.equal(await sheet.getByLabel('任务目标', { exact: true }).inputValue(), title)
    assert.equal(await sheet.getByLabel(/承接团队或 Bot/).inputValue(), 'cimi')
    assert.ok((await sheet.getByLabel('成功条件').inputValue()).length > 0)
    await shot(p, 'form')
    await sheet.getByLabel('任务目标', { exact: true }).fill('取消这次改动')
    await btn(sheet, '取消').click()
    await sheet.waitFor({ state: 'hidden' })
    assert.equal(await field.inputValue(), title)
    assert.equal((await tasks(p)).length, 0)
    assert.equal(postedTasks().length, 0)
    return { ...(await verifyPersonal(p, q, row)), preFilled: title, formCancelled: true, created: 0 }
  })
  await check(p, '先讨论创建唯一待开始任务，独立会话重载后不允许原卡再次建单', async () => {
    const evidence = await createWithCard(p, row, title, false)
    assert.equal(postedTasks().length, 1)
    return evidence
  })
  await check(p, '取消另一张建议，重载仍显示已略过，任务数量不变', async () => {
    const another = await sendPrivate(p, '创建任务 这份临时稽核指令将作废 ' + batch)
    await btn(card(p, another.id), '取消').click()
    await recorded(p, another, (c) => c?.cancelled)
    await reload(p)
    await message(p, another.id)
      .getByText(/已略过|已取消/)
      .waitFor()
    assert.equal((await tasks(p)).length, 1)
    assert.equal(postedTasks().length, 1)
    return { id: another.id, created: false, rootCount: 1 }
  })
  await check(p, '立即执行建立单独进行中任务，台账和收件人均无额外转发', async () => {
    const title = '执行东方门店对账 ' + batch
    const row = await sendPrivate(p, '创建任务 ' + title)
    const evidence = await createWithCard(p, row, title, true)
    assert.equal(postedTasks().length, 2)
    assert.equal((await tasks(p)).length, 2)
    assert.equal((await teamMessages(q)).length, 1)
    return evidence
  })
  await check(p, '团队简称与疑问表达不生成可执行卡片，不增加群消息或任务', async () => {
    const incomplete = await sendPrivate(p, '请转发给 东区退款小组 私人备忘 ' + batch)
    const question = await sendPrivate(p, '创建任务 可以撤回吗？')
    for (const entry of [incomplete, question]) assert.ok(!(await recorded(p, entry)).card)
    assert.equal((await teamMessages(q)).length, 1)
    assert.equal((await tasks(p)).length, 2)
    return { ambiguous: incomplete.id, question: question.id }
  })
}

async function verifyRevoked(p, q) {
  await check(p, '待确认的团队被停用后无法继续分享，恢复团队后仍须本人确认', async () => {
    const row = await sendPrivate(p, '请转发给《' + roomName + '》 待授权事项 ' + batch, true)
    const scope = card(p, row.id)
    await btn(scope, '确认发送').waitFor()
    const previous = (await teamMessages(q)).map((m) => m.id)
    assert.equal(previous.length, 1)
    const path = '/teams/' + report.team
    const before = await api(p, path)
    assert.equal(before.projectId, report.project)
    assert.equal(before.status, 'ACTIVE')
    const disabled = await sendTo(p, path + ':disable')
    try {
      assert.equal(disabled.status, 'DISABLED')
      await reload(p)
      await message(p, row.id)
        .getByText(/团队或原消息不可用/)
        .waitFor()
      assert.equal(await btn(message(p, row.id), '确认发送').count(), 0)
      assert.equal(postedMessages().length, 1)
      await shot(p, 'disabled')
    } finally {
      await sendTo(p, path + ':enable')
    }
    await reload(p)
    await btn(scope, '确认发送').waitFor()
    assert.equal(await scope.locator('input:checked').count(), 0)
    await btn(scope, '取消').click()
    await recorded(p, row, (c) => c?.cancelled)
    assert.deepEqual(
      (await teamMessages(q)).map((m) => m.id),
      previous,
    )
    return {
      id: row.id,
      before: before.status,
      disabled: disabled.status,
      restored: (await api(p, path)).status,
      messagesUnchanged: true,
    }
  })
}

try {
  const a = await login('cardlead' + batch)
  const b = await login('cardpeer' + batch)
  await setup(a, b)
  await log('START', report.revision, batch)
  await scenarios(a.p, b.p)
  assert.equal(report.revision, await revision())
  assert.equal((await (await a.p.request.get(origin + '/auth/status')).json()).revision, report.revision)
  assert.deepEqual(
    report.requests.filter((r) => r.status >= 400),
    [],
  )
} catch (e) {
  report.errors.push(e.message.slice(0, 480))
  await log('ERROR', report.errors.at(-1))
} finally {
  await browser.close()
  const entries = (await readFile(trace, 'utf8').catch(() => ''))
    .split('\n')
    .filter(Boolean)
    .map((x) => JSON.parse(x))
  report.controls = [...new Set(entries.map((x) => x.id).filter(Boolean))]
  report.targetControls = controls.filter((id) => report.controls.includes(id))
  report.missing = controls.filter((id) => !report.controls.includes(id))
  report.passed = report.checks.filter((t) => t.pass).length
  report.total = report.checks.length
  report.finishedAt = new Date().toISOString()
  report.pass =
    !report.preflight &&
    !report.errors.length &&
    report.total > 1 &&
    report.passed === report.total &&
    !report.missing.length
  await persist()
  await log(
    'RESULT',
    report.pass,
    report.passed + '/' + report.total,
    report.targetControls.length + '/8',
    report.preflight ? 'preflight' : 'full',
  )
  if (!report.pass) process.exitCode = 1
}
