import assert from 'node:assert/strict'
import { createHash } from 'node:crypto'
import { execFileSync } from 'node:child_process'
import { fstatSync, statSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { readFile, writeFile, rename, appendFile, mkdir, readdir } from 'node:fs/promises'
import { launch } from '../browser.mjs'
import { origin, results, api } from './session.mjs'
import { observe } from './observe.mjs'

assert.equal(origin, 'https://127.0.0.1:5444')
assert.equal(process.env.CIMI_URL, origin)
assert.equal(process.env.CIMI_TRACE, '1')
const batch = Date.now().toString(36)
const trace = results + 'observations/refresh-conflict.jsonl'
const logPath = results + 'refresh-conflict.log'
const logMeta = statSync(logPath, { throwIfNoEntry: false })
const stdout = fstatSync(1)
const redirected = logMeta?.dev === stdout.dev && logMeta?.ino === stdout.ino
await mkdir(results + 'archive', { recursive: true })
for (const old of [
  trace,
  ...(await readdir(results))
    .filter((x) => /^refresh-conflict[.-]/.test(x) && !(redirected && x === 'refresh-conflict.log'))
    .map((x) => results + x),
])
  await rename(old, results + 'archive/' + batch + '-' + old.split('/').at(-1)).catch((e) => {
    if (e.code !== 'ENOENT') throw e
  })
const root = new URL('../../../../', import.meta.url)
const revision = async () =>
  (await readFile(new URL('.trellis/.runtime/teams-acceptance/ready', root), 'utf8')).trim()
const browser = await launch()
const output = results + 'refresh-conflict'
const report = {
  pass: false,
  batch,
  origin,
  startedAt: new Date().toISOString(),
  revision: await revision(),
  conflicts: [],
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
  assert.ok(['conflictlead' + batch, 'conflictpeer' + batch].includes(role))
  const script = fileURLToPath(new URL('../../../../scripts/production/account.sh', import.meta.url))
  execFileSync(
    'bash',
    [
      script,
      'acceptance',
      'add',
      role,
      (role.startsWith('conflictlead') ? '交付主管 ' : '门店复核 ') + batch,
    ],
    { stdio: 'ignore' },
  )
  const context = await browser.newContext({
    viewport: { width: 1440, height: 940 },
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
    if (path.startsWith('/api/v1/') && method !== 'GET')
      report.requests.push({ at: Date.now(), role, path, method, status: r.status() })
  })
}
const key = 'reload' + batch
const roomName = '华东订单归档 ' + batch
const projectName = '华东业绩核对 ' + batch
const sendTo = (p, path, body) => api(p, path, 'POST', body, { Origin: origin })
const input = (p) => p.getByLabel('输入消息', { exact: true })
const history = (p) => api(p, '/conversations/' + report.channel + '/messages?limit=200')
const clientIds = new Map()
const workbench = '/api/v1/me/workbench/views'
const sessionOf = (views) =>
  views.SESSIONS?.content.sessions.find((s) => s.target === key && s.kind === 'public')
const versions = (views) => Object.fromEntries(Object.entries(views).map(([k, v]) => [k, v.version]))
const views = (p) => api(p, '/me/workbench/views?projectId=' + report.project)
const digest = (body) => createHash('sha256').update(body).digest('hex')
const tags = (p, ref) => p.locator('.composer .draft-files button').filter({ hasText: ref })
const alert = (p) => p.locator('.shell-warning[role="alert"]')
const shot = async (p, label) => {
  const file = 'refresh-conflict-' + label + '.png'
  await p.screenshot({ path: results + file, animations: 'disabled' })
  report.screenshots.push(file)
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
async function attemptDetach(p, row) {
  const [r] = await Promise.all([
    p.waitForResponse((r) => {
      const request = r.request()
      if (new URL(r.url()).pathname !== workbench || request.method() !== 'PUT') return false
      const session = sessionOf(request.postDataJSON())
      return !!session && !session.ref
    }),
    tags(p, row.relation).click(),
  ])
  const result = await r.json()
  const attempt = {
    at: Date.now(),
    http: r.status(),
    code: result.code,
    base: versions(r.request().postDataJSON()),
  }
  attempt.session = sessionOf(r.request().postDataJSON())?.id
  row.detach.push(attempt)
  if (attempt.http === 409) {
    const warning = alert(p)
    await warning.waitFor()
    attempt.warning = await warning.innerText()
    await shot(p, 'conflict-' + row.run)
    report.conflicts.push({ run: row.run, ...attempt })
    assert.equal(result.code, 'COMMON_4090')
    assert.ok(attempt.warning.includes('工作台尚未同步') && attempt.warning.includes('请刷新后继续'))
    assert.ok(await btn(warning, '重试同步').isEnabled())
    return false
  }
  assert.equal(attempt.http, 200)
  assert.equal(result.code, 'OK')
  assert.ok(!sessionOf(await views(p)).ref)
  return true
}
async function verifyHistory(p, q, row) {
  const counts = []
  const audit = {}
  for (const person of [p, q]) {
    const page = await history(person)
    const matching = page.items.filter((x) => x.content?.text === row.text)
    const mapping = page.clientMessageIds || {}
    if (person === p) audit.senderExact = mapping[row.message] === clientIds.get(row.message)
    else audit.recipientExcluded = !Object.hasOwn(mapping, row.message)

    counts.push(matching.length)
    assert.equal(matching.length, 1)
    assert.equal(matching[0].id, row.message)
    assert.equal(matching[0].content.files.length, 1)
    assert.equal(matching[0].content.files[0].name, row.file)
  }
  ;(row.mappingChecks ??= []).push(audit)
  return counts
}
async function sendReload(p, q, row) {
  const n = row.run
  const body = Buffer.from(
    '门店,净订单,退款\r\n华东' + n + ',120,' + n * 3 + '\r\n单号,' + row.relation + '\r\n',
  )
  row.original = { bytes: body.length, sha256: digest(body) }
  const path = results + row.file
  await writeFile(path, body)
  const composer = p.locator('.composer')
  await btn(composer, '添加上下文').click()
  await modal(p).getByPlaceholder('项目、仓库、工单编号或文档地址').fill(row.relation)
  await btn(modal(p), '应用引用').click()
  await tags(p, row.relation).waitFor()
  const [chooser] = await Promise.all([p.waitForEvent('filechooser'), btn(composer, '添加附件').click()])
  await chooser.setFiles(path)
  await tags(p, row.file).waitFor()
  await input(p).fill(row.text)
  const endpoint = origin + '/api/v1/conversations/' + report.channel + '/messages:withFiles'
  const [res] = await Promise.all([
    p.waitForResponse((r) => r.request().method() === 'POST' && r.url() === endpoint),
    btn(composer, '发送消息').click(),
  ])
  row.sentAt = Date.now()
  const sent = await res.json()
  assert.equal(sent.code, 'OK')
  row.message = sent.data.id
  const msg = (page) => page.locator('[data-message="' + row.message + '"]')
  // Deliberately reload on the first persisted IM bubble, before checking any personal view or reply.
  await msg(p).waitFor({ state: 'visible' })
  row.visibleAt = Date.now()
  row.reloadAt = Date.now()
  await reload(p)
  row.reopenedAt = Date.now()
  row.visibleToReloadMs = row.reloadAt - row.visibleAt
  row.receiptToReloadMs = row.reloadAt - row.sentAt
  const clientId = res.request().postDataJSON().clientMsgId
  assert.ok(clientId)
  clientIds.set(row.message, clientId)
  row.clientIdDigest = digest(clientId)
  await msg(p).waitFor()
  const bubbles = (page) => page.locator('.thread .message-text:visible').filter({ hasText: row.text })
  const visibleCount = (page) => bubbles(page).count()
  const identities = (page) =>
    bubbles(page).evaluateAll(
      (nodes, id) =>
        nodes.map((el) => {
          const node = el.closest('article')
          return {
            persisted: node.hasAttribute('data-message'),
            matchesReceipt: node.getAttribute('data-message') === id,
            downloadControl: !!node.querySelector('button.file-tag'),
          }
        }),
      row.message,
    )
  row.afterReload = {
    senderVisible: await visibleCount(p),
    senderBubbles: await identities(p),
    attached: await tags(p, row.relation).isVisible(),
    continuedOffered: await btn(p, '继续').isVisible(),
  }
  const snapshot = await views(p)
  const current = sessionOf(snapshot)
  row.session = current?.id
  row.afterReload.version = snapshot.SESSIONS?.version
  row.afterReload.associated = current?.ref === row.relation
  row.afterReload.syncedId = current?.messages?.some((m) => m.remoteId === row.message)
  row.afterReload.clientOnlyCount = current?.messages.filter((m) => m.id === clientId && !m.remoteId).length
  await shot(p, 'sender-' + n)
  await reload(q)
  await msg(q).waitFor()
  row.afterReload.recipientVisible = await visibleCount(q)
  row.afterReload.recipientBubbles = await identities(q)
  row.messages = await verifyHistory(p, q, row)
  const resFile = await q.request.get(
    origin + '/api/v1/conversations/' + report.channel + '/messages/' + row.message + '/attachments/0',
  )
  assert.equal(resFile.status(), 200)
  const raw = await resFile.body()
  assert.deepEqual(raw, body)
  const [file] = await Promise.all([q.waitForEvent('download'), btn(msg(q), '下载 ' + row.file).click()])
  const readback = await readFile(await file.path())
  assert.deepEqual(readback, body)
  assert.equal(file.suggestedFilename(), row.file)
  row.download = {
    http: resFile.status(),
    bytes: readback.length,
    sha256: digest(readback),
    apiSha256: digest(raw),
  }
  await shot(q, 'recipient-' + n)
  assert.equal(row.afterReload.attached, true)
  assert.equal(row.afterReload.associated, true)
  assert.deepEqual(row.messages, [1, 1])
  assert.ok(row.mappingChecks.every((x) => x.senderExact && x.recipientExcluded))
  assert.equal(row.afterReload.senderVisible, 1)
  assert.equal(row.afterReload.recipientVisible, 1)
  assert.equal(row.afterReload.continuedOffered, false)
  assert.ok(row.session)
  return row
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
const sent = {
  run: 1,
  relation: 'RMA-' + batch,
  text: '本月渠道门店退款附件 ' + batch,
  file: 'refresh-conflict-' + batch + '.txt',
}
const newer = 'REVIEWED-' + batch
const viewSnapshot = async (p) => {
  const snapshot = await views(p)
  const session = sessionOf(snapshot)
  assert.equal(session?.id, sent.session)
  return {
    version: snapshot.SESSIONS.version,
    session: session.id,
    ref: session.ref || '',
    serverMessageCopies: session.messages.filter((m) => m.remoteId === sent.message).length,
  }
}
const assertBubble = async (p) => {
  const msg = p.locator('[data-message="' + sent.message + '"]')
  await msg.waitFor()
  assert.equal(await p.locator('.thread .message-text:visible').filter({ hasText: sent.text }).count(), 1)
  assert.equal(await msg.count(), 1)
  assert.equal(await btn(p, '继续').count(), 0)
  return msg
}
const download = async (p) => {
  const msg = await assertBubble(p)
  const [file] = await Promise.all([p.waitForEvent('download'), btn(msg, '下载 ' + sent.file).click()])
  assert.equal(file.suggestedFilename(), sent.file)
  const buf = await readFile(await file.path())
  assert.deepEqual(buf, await readFile(results + sent.file))
  return { bytes: buf.length, sha256: digest(buf) }
}
try {
  const sender = await login('conflictlead' + batch)
  const receiver = await login('conflictpeer' + batch)
  const a = sender.p,
    q = receiver.p
  await setup(sender, receiver)
  await log('START', report.revision, batch)
  await check(a, 'A 发送带附件消息，可见后立即刷新，双方只见一条且原件可下载', () => sendReload(a, q, sent))
  const b = await a.context().newPage()
  const role = report.accounts[0] + '-B'
  monitor(b, role)
  await observe(b, role, results)
  const edit = await check(b, '同账号标签 B 载入 A 的关联并在同一会话提交新版本', async () => {
    await b.goto(a.url())
    await input(b).waitFor()
    assert.equal((await api(b, '/me')).id, sender.id)
    await tags(b, sent.relation).waitFor()
    await assertBubble(b)
    const before = await viewSnapshot(b)
    assert.equal(before.version, sent.afterReload.version)
    assert.equal(before.ref, sent.relation)
    await btn(b.locator('.composer'), '添加上下文').click()
    const field = modal(b).getByPlaceholder('项目、仓库、工单编号或文档地址')
    assert.equal(await field.inputValue(), sent.relation)
    await field.fill(newer)
    const [response] = await Promise.all([
      b.waitForResponse(
        (r) =>
          new URL(r.url()).pathname === workbench &&
          r.request().method() === 'PUT' &&
          sessionOf(r.request().postDataJSON())?.ref === newer,
      ),
      btn(modal(b), '应用引用').click(),
    ])
    const result = await response.json()
    assert.equal(response.status(), 200)
    assert.equal(result.code, 'OK')
    const request = response.request().postDataJSON()
    assert.equal(request.SESSIONS.version, before.version)
    assert.equal(sessionOf(request).id, sent.session)
    const after = await viewSnapshot(b)
    assert.ok(after.version > before.version)
    assert.equal(after.ref, newer)
    assert.equal(after.serverMessageCopies, 1)
    await tags(b, newer).waitFor()
    await shot(b, 'newer')
    return { before, after, http: response.status(), sameAccount: true }
  })
  await check(a, 'A 使用旧版本解除关联，服务返回 409 并保留 B 的关联与版本', async () => {
    await a.bringToFront()
    await tags(a, sent.relation).waitFor()
    const record = { relation: sent.relation, run: 1, detach: [] }
    assert.equal(await attemptDetach(a, record), false)
    const failed = record.detach[0]
    assert.equal(failed.session, sent.session)
    assert.equal(failed.base.SESSIONS, edit.before.version)
    const after = await viewSnapshot(a)
    assert.deepEqual(after, edit.after)
    assert.deepEqual(await viewSnapshot(b), edit.after)
    return { failed, after, unchanged: true }
  })
  await check(a, 'A 按提示重新载入后解除 B 的新关联，重载双标签并核对接收方原件', async () => {
    await reload(a)
    await tags(a, newer).waitFor()
    assert.equal(await alert(a).count(), 0)
    const loaded = await viewSnapshot(a)
    assert.deepEqual(loaded, edit.after)
    await assertBubble(a)
    await shot(a, 'recovered')
    const record = { relation: newer, run: 2, detach: [] }
    assert.ok(await attemptDetach(a, record))
    const accepted = record.detach[0]
    assert.equal(accepted.session, sent.session)
    assert.equal(accepted.base.SESSIONS, edit.after.version)
    const final = await viewSnapshot(a)
    assert.equal(final.ref, '')
    assert.ok(final.version > edit.after.version)
    assert.equal(final.serverMessageCopies, 1)
    for (const tab of [a, b, q]) {
      await reload(tab)
      await assertBubble(tab)
      assert.equal(await alert(tab).count(), 0)
      assert.equal(await tags(tab, newer).count(), 0)
      assert.equal(await tags(tab, sent.relation).count(), 0)
    }
    assert.deepEqual(await viewSnapshot(a), final)
    assert.deepEqual(await viewSnapshot(b), final)
    const checked = { ...sent, mappingChecks: [] }
    const counts = await verifyHistory(a, q, checked)
    assert.ok(checked.mappingChecks.every((x) => x.senderExact && x.recipientExcluded))
    const senderFile = await download(a)
    const receiverFile = await download(q)
    assert.deepEqual(senderFile, sent.original)
    assert.deepEqual(receiverFile, sent.original)
    await shot(a, 'saved')
    await shot(q, 'received')
    return { loaded, accepted, final, counts, senderFile, receiverFile, mapping: checked.mappingChecks[0] }
  })
  assert.equal(report.revision, await revision())
  assert.equal((await (await a.request.get(origin + '/auth/status')).json()).revision, report.revision)
  const failed = report.requests.filter((r) => r.status >= 400)
  assert.ok(
    failed.length >= 1 &&
      failed.every(
        (x) =>
          x.role === report.accounts[0] && x.path === workbench && x.method === 'PUT' && x.status === 409,
      ),
  )
  assert.equal(report.requests.filter((x) => x.path.endsWith('/messages:withFiles')).length, 1)
  assert.equal(report.conflicts.length, 1)
  report.pass = !report.errors.length && report.checks.length === 4 && report.checks.every((x) => x.pass)
} catch (e) {
  report.errors.push(e.message.slice(0, 480))
  await log('ERROR', report.errors.at(-1))
} finally {
  await browser.close()
  report.finishedAt = new Date().toISOString()
  report.total = report.checks.length
  report.passed = report.checks.filter((t) => t.pass).length
  await persist()
  await log('RESULT', report.pass, report.passed + '/' + report.total)
  if (!report.pass) process.exitCode = 1
}
