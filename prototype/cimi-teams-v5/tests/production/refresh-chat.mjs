import assert from 'node:assert/strict'
import { createHash } from 'node:crypto'
import { execFileSync } from 'node:child_process'
import { fstatSync, statSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { readFile, writeFile, rename, appendFile, mkdir, readdir } from 'node:fs/promises'
import { sample } from './refresh-chat-evidence.mjs'
import { launch } from '../browser.mjs'
import { origin, results, api } from './session.mjs'
import { observe } from './observe.mjs'

assert.equal(origin, 'https://127.0.0.1:5444')
assert.equal(process.env.CIMI_URL, origin)
assert.equal(process.env.CIMI_TRACE, '1')
const batch = Date.now().toString(36)
const trace = results + 'observations/refresh-chat.jsonl'
const logPath = results + 'refresh-chat.log'
const logMeta = statSync(logPath, { throwIfNoEntry: false })
const stdout = fstatSync(1)
const redirected = logMeta?.dev === stdout.dev && logMeta?.ino === stdout.ino
await mkdir(results + 'archive', { recursive: true })
for (const old of [
  trace,
  ...(await readdir(results))
    .filter((x) => /^refresh-chat[.-]/.test(x) && !(redirected && x === 'refresh-chat.log'))
    .map((x) => results + x),
])
  await rename(old, results + 'archive/' + batch + '-' + old.split('/').at(-1)).catch((e) => {
    if (e.code !== 'ENOENT') throw e
  })
const root = new URL('../../../../', import.meta.url)
const revision = async () =>
  (await readFile(new URL('.trellis/.runtime/teams-acceptance/ready', root), 'utf8')).trim()
const browser = await launch()
const output = results + 'refresh-chat'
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
  assert.ok(['refreshlead' + batch, 'refreshpeer' + batch].includes(role))
  const script = fileURLToPath(new URL('../../../../scripts/production/account.sh', import.meta.url))
  execFileSync(
    'bash',
    [script, 'acceptance', 'add', role, (role.startsWith('refreshlead') ? '交付主管 ' : '门店复核 ') + batch],
    { stdio: 'ignore' },
  )
  const p = await browser.newPage({
    viewport: { width: 1440, height: 940 },
    ignoreHTTPSErrors: true,
  })

  report.accounts.push(role)
  p.setDefaultTimeout(9000)
  p.on('pageerror', (e) => report.errors.push(e.message.slice(0, 140)))
  p.on('response', (r) => {
    const path = new URL(r.url()).pathname,
      method = r.request().method()
    if (path.startsWith('/api/v1/') && method !== 'GET')
      report.requests.push({ at: Date.now(), role, path, method, status: r.status() })
  })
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
  const file = 'refresh-chat-' + label + '.png'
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
function timeline(p, stage) {
  const requests = new Map()
  const start = (r) => {
    const u = new URL(r.url())
    if (u.pathname !== workbench || u.searchParams.get('projectId') !== report.project) return
    const x = { method: r.method(), start: Date.now() }
    if (x.method === 'PUT') x.base = versions(r.postDataJSON())
    requests.set(r, x)
    stage.timeline.push(x)
  }
  const finish = async (r) => {
    const x = requests.get(r.request())
    if (!x) return
    x.received = Date.now()
    x.status = r.status()
    try {
      const j = await r.json()
      if (j.code === 'OK') x.result = x.method === 'GET' ? versions(j.data) : j.data
      else x.code = j.code
    } catch {
      x.navigationInterrupted = true
    }
  }
  const failed = (r) => {
    const x = requests.get(r)
    if (x) x.aborted = r.failure()?.errorText
  }
  p.on('request', start)
  p.on('response', finish)
  p.on('requestfailed', failed)
  return () => {
    p.off('request', start)
    p.off('response', finish)
    p.off('requestfailed', failed)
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
  row.detach.push(attempt)
  if (attempt.http === 409) {
    const warning = alert(p)
    await warning.waitFor()
    attempt.warning = await warning.innerText()
    await shot(p, 'conflict-' + row.run)
    report.conflicts.push({ run: row.run, ...attempt })
    assert.equal(result.code, 'COMMON_4090')
    assert.ok(attempt.warning.includes('请刷新后继续'))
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
async function run(p, q, row) {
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
  if (!(await attemptDetach(p, row))) {
    await reload(p)
    await tags(p, row.relation).waitFor()
    assert.equal(await alert(p).count(), 0)
    assert.equal(sessionOf(await views(p))?.ref, row.relation)
    row.recovered = await attemptDetach(p, row)
    assert.ok(row.recovered)
  }
  await reload(p)
  await msg(p).waitFor()
  assert.equal(await alert(p).count(), 0)
  const final = sessionOf(await views(p))
  row.final = {
    messages: await verifyHistory(p, q, row),
    senderBubbles: await identities(p),
    clientOnlyCount: final?.messages.filter((m) => m.id === clientId && !m.remoteId).length,
    continueOffered: await btn(p, '继续').isVisible(),
    detached: !!final && !final.ref && !(await tags(p, row.relation).count()),
    senderVisible: await visibleCount(p),
    recipientVisible: await visibleCount(q),
  }
  assert.ok(row.final.detached)
  assert.equal(row.final.clientOnlyCount, 0, '解除关联回写后的工作台不应保留已送达的重复本地消息')
  assert.equal(row.final.senderVisible, 1, '解除关联并重载后发送者页面应只展示一条消息')
  assert.ok(row.final.senderBubbles[0]?.matchesReceipt, '发送者消息编号必须与 IM 回执一致')
  assert.equal(row.final.recipientVisible, 1)
  assert.equal(row.afterReload.senderVisible, 1, '首次立即刷新后发送者页面应只展示一条消息')
  assert.equal(row.afterReload.recipientVisible, 1)
  assert.ok(
    row.mappingChecks.every((a) => a.senderExact && a.recipientExcluded),
    '仅发送者可通过服务映射查到此消息的准确 clientMsgId',
  )
  assert.ok(
    !row.afterReload.continuedOffered && !row.final.continueOffered,
    '无人需回复的已送达群聊不应显示继续等待',
  )
}
async function repeated(p, q, previous, row) {
  const composer = p.locator('.composer')
  const [chooser] = await Promise.all([p.waitForEvent('filechooser'), btn(composer, '添加附件').click()])
  await chooser.setFiles(results + previous.file)
  await tags(p, previous.file).waitFor()
  await input(p).fill(previous.text)
  const endpoint = origin + '/api/v1/conversations/' + report.channel + '/messages:withFiles'
  const [r] = await Promise.all([
    p.waitForResponse((r) => r.request().method() === 'POST' && r.url() === endpoint),
    btn(composer, '发送消息').click(),
  ])
  row.sentAt = Date.now()
  const sent = await r.json()
  assert.equal(sent.code, 'OK')
  row.message = sent.data.id
  await p.locator('[data-message="' + row.message + '"]').waitFor()
  row.visibleAt = Date.now()
  row.reloadAt = Date.now()
  await reload(p)
  await reload(q)
  row.visibleToReloadMs = row.reloadAt - row.visibleAt
  row.receiptToReloadMs = row.reloadAt - row.sentAt
  const client = r.request().postDataJSON().clientMsgId
  assert.ok(client)
  assert.notEqual(row.message, previous.message)
  assert.notEqual(client, clientIds.get(previous.message))
  row.previous = previous.message
  row.clientIdDigest = digest(client)
  row.sameText = sent.data.content.text === previous.text
  row.sameFile = sent.data.content.files[0].name === previous.file
  assert.ok(row.sameText && row.sameFile)
  const expected = [previous.message, row.message]
  for (const [role, page] of [
    ['sender', p],
    ['recipient', q],
  ]) {
    const list = await history(page)
    const ids = list.items.filter((x) => x.content?.text === previous.text).map((x) => x.id)
    const mapping = list.clientMessageIds || {}
    const evidence = (row[role] = {
      visible: await page.locator('.thread .message-text:visible').filter({ hasText: previous.text }).count(),
      ids,
    })
    assert.deepEqual(ids, expected)
    assert.equal(evidence.visible, 2)
    for (const id of expected)
      assert.equal(await page.locator('[data-message="' + id + '"]:visible').count(), 1)
    if (role === 'sender') {
      evidence.bothExact =
        mapping[previous.message] === clientIds.get(previous.message) && mapping[row.message] === client
      assert.ok(evidence.bothExact)
    } else {
      evidence.bothExcluded = expected.every((id) => !Object.hasOwn(mapping, id))
      assert.ok(evidence.bothExcluded)
    }
  }
  const attachment = await q.request.get(
    origin + '/api/v1/conversations/' + report.channel + '/messages/' + row.message + '/attachments/0',
  )
  assert.equal(attachment.status(), 200)
  const bytes = await attachment.body()
  const [file] = await Promise.all([
    q.waitForEvent('download'),
    btn(q.locator('[data-message="' + row.message + '"]'), '下载 ' + previous.file).click(),
  ])
  const downloaded = await readFile(await file.path())
  assert.deepEqual(downloaded, bytes)
  row.messages = [row.sender.ids.length, row.recipient.ids.length]
  row.original = previous.original
  row.download = {
    bytes: bytes.length,
    http: attachment.status(),
    sha256: digest(downloaded),
    apiSha256: digest(bytes),
  }
  assert.equal(row.download.sha256, previous.original.sha256)
  row.afterReload = { senderVisible: row.sender.visible, recipientVisible: row.recipient.visible }
  await shot(p, 'sender-' + row.run)
  await shot(q, 'recipient-' + row.run)
}
try {
  const a = await login('refreshlead' + batch)
  const b = await login('refreshpeer' + batch)
  const p = a.p,
    q = b.p
  await setup(a, b)
  await log('START', report.revision, report.project, report.channel)
  for (let i = 1; i <= 4; i++) {
    const item = {
      name:
        i === 4
          ? '正文和附件相同，再次实际发送后双方应各保留两个不同的消息'
          : '附件发送后立即刷新，第 ' + i + ' 轮',
      pass: false,
      started: new Date().toISOString(),
      evidence: {
        run: i,
        relation: 'RMA-' + batch + '-' + i,
        text: '归档华东门店退款凭证 ' + batch + ' ' + i,
        file: 'refresh-chat-' + batch + '-' + i + '.txt',
        timeline: [],
        detach: [],
      },
    }
    report.checks.push(item)
    const stop = timeline(p, item.evidence)
    try {
      if (i === 4) {
        const previous = report.checks[2].evidence
        item.evidence.file = previous.file
        item.evidence.text = previous.text
        await repeated(p, q, previous, item.evidence)
      } else await run(p, q, item.evidence)
      item.pass = true
      await log('PASS', i, JSON.stringify(item.evidence.detach.map((x) => x.http)))
    } catch (e) {
      item.error = e.message.slice(0, 440)
      report.errors.push({ run: i, message: item.error })
      await log('FAIL', i, item.error)
      await shot(p, 'failed-' + i).catch(() => {})
      await reload(p).catch(() => {})
    } finally {
      stop()
      item.finished = new Date().toISOString()
      await persist()
    }
  }
  assert.equal(report.revision, await revision())
  assert.equal((await (await p.request.get(origin + '/auth/status')).json()).revision, report.revision)
  const failures = report.requests.filter((r) => r.status >= 400)
  assert.equal(failures.length, report.conflicts.length)
  assert.ok(failures.every((x) => x.status === 409 && x.path === workbench))
  assert.equal(report.requests.filter((r) => r.path.endsWith('/messages:withFiles')).length, 4)
  report.pass = !report.errors.length && report.checks.length === 4 && report.checks.every((x) => x.pass)
} catch (e) {
  report.fatal = e.message.slice(0, 450)
  report.errors.push({ stage: 'suite', message: report.fatal })
  await log('FATAL', report.fatal)
} finally {
  await browser.close()
  report.finishedAt = new Date().toISOString()
  report.passed = report.checks.filter((x) => x.pass).length
  report.total = report.checks.length
  report.firstAttemptPass = report.pass && !report.conflicts.length
  report.recovered = report.checks.filter((x) => x.evidence.recovered).length
  await persist()
  report.redactedSample = await sample(report)
  await persist()
  await log('RESULT', report.pass, report.passed + '/' + report.total, 'conflicts', report.conflicts.length)
  if (!report.pass) process.exitCode = 1
}
