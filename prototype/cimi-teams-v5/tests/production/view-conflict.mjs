import assert from 'node:assert/strict'
import { execFileSync } from 'node:child_process'
import { mkdir, readFile, rename, writeFile } from 'node:fs/promises'
import { fileURLToPath } from 'node:url'
import { launch } from '../browser.mjs'
import { observe } from './observe.mjs'
import { api, origin, results } from './session.mjs'

assert.equal(origin, 'https://127.0.0.1:5444')
assert.equal(process.env.CIMI_URL, origin)
assert.equal(process.env.CIMI_TRACE, '1')
const root = new URL('../../../../', import.meta.url)
const runtime = new URL('.trellis/.runtime/teams-acceptance/', root)
const revision = async () => (await readFile(new URL('ready', runtime), 'utf8')).trim()
const batch = Date.now().toString(36)
const output = results + 'view-conflict.json'
const trace = results + 'observations/view-conflict.jsonl'
const account = 'viewqa' + batch
const report = {
  revision: await revision(),
  origin,
  started: new Date().toISOString(),
  pass: false,
  checks: [],
  errors: [],
  writes: [],
  screenshots: [],
}
assert.ok(report.revision)
await mkdir(results + 'archive', { recursive: true })
for (const [file, ext] of [
  [output, '.json'],
  [trace, '.jsonl'],
]) {
  try {
    await rename(file, results + 'archive/view-conflict-' + batch + ext)
  } catch (e) {
    if (e.code !== 'ENOENT') throw e
  }
}
const browser = await launch()
const preferenceUrl = origin + '/api/v1/me/workbench/views'
const preferenceName = (p) => p.getByLabel('工作台称呼', { exact: true })
const alert = (p) => p.locator('.shell-warning[role="alert"]')
const button = (scope, name) => scope.getByRole('button', { name, exact: true })
const workspace = '门店轮班协作'
const labels = { first: '早班复核员', stale: '午班复核员', last: '晚班复核员' }
const message = '另一窗口已修改工作台，请刷新后继续'
const persist = () => writeFile(output, JSON.stringify(report, null, 2) + '\n')
const redact = (e) => String(e.message).replaceAll(account, '[验收账号]').slice(0, 360)

async function check(name, run) {
  const item = { name, pass: false, started: new Date().toISOString() }
  report.checks.push(item)
  try {
    item.evidence = await run()
    item.pass = true
    console.log('PASS', name)
  } catch (error) {
    item.error = redact(error)
    throw error
  } finally {
    item.finished = new Date().toISOString()
    await persist()
  }
}
async function capture(page, label) {
  // Only capture the preference panel after login. The side rail contains identity details.
  await preferenceName(page).waitFor()
  const file = 'view-conflict-' + label + '.png'
  await page.locator('.main-area').screenshot({ path: results + file, animations: 'disabled' })
  report.screenshots.push(file)
}

async function login(windowName) {
  const context = await browser.newContext({
    ignoreHTTPSErrors: true,
    viewport: { width: 1440, height: 940 },
  })
  const page = await context.newPage()
  page.setDefaultTimeout(10000)
  // Keep authentication outside observation. Never serialize browser state, request bodies or login fields.
  try {
    await page.goto(origin + '/')
    await page.getByLabel('账号', { exact: true }).fill(account)
    await page
      .getByLabel('密码', { exact: true })
      .fill((await readFile(new URL('initial/' + account + '.txt', runtime), 'utf8')).trim())
    const [logged, me] = await Promise.all([
      page.waitForResponse((r) => r.url() === origin + '/auth/login'),
      page.waitForResponse((r) => r.url() === origin + '/api/v1/me'),
      button(page, '登录').click(),
    ])
    assert.equal(logged.status(), 303)
    assert.equal(me.status(), 200)
    const { data } = await me.json()
    assert.equal(data.username, account)
    assert.deepEqual(data.roles, ['USER'])
    await page.locator('.main-area,.start-workbench').first().waitFor()
  } catch {
    throw Error('窗口 ' + windowName + ' 登录或普通账号身份核对失败')
  }
  await observe(page, windowName, results)
  page.on('pageerror', (error) => report.errors.push({ window: windowName, error: redact(error) }))
  page.on('response', (r) => {
    if (!r.url().startsWith(origin + '/api/v1/')) return
    if (r.status() < 400) return
    if (
      r.url() === preferenceUrl &&
      r.request().method() === 'PUT' &&
      windowName === 'B' &&
      r.status() === 409
    )
      return
    report.errors.push({ window: windowName, method: r.request().method(), status: r.status() })
  })
  return page
}

async function openPreferences(p) {
  await p.locator('.team-switch summary').filter({ hasText: workspace }).waitFor()
  await button(p.locator('.rail-bottom'), '设置').click()
  await button(p, '个人偏好').first().click()
  await preferenceName(p).waitFor()
}

const nameOf = (section) => section.content.preferences?.me?.name || ''
const read = async (p) => (await api(p, '/me/workbench/views')).PREFERENCES
async function reloadPreferences(p, expected) {
  const [response] = await Promise.all([
    p.waitForResponse((r) => r.request().method() === 'GET' && r.url() === preferenceUrl),
    p.reload(),
  ])
  const body = await response.json()
  assert.equal(body.code, 'OK')
  const stored = body.data.PREFERENCES
  assert.ok(Number.isInteger(stored.version) && stored.version > 0)
  assert.equal(nameOf(stored), expected)
  await preferenceName(p).waitFor()
  assert.equal(await preferenceName(p).inputValue(), expected)
  assert.equal(await alert(p).count(), 0)
  return stored
}
async function write(p, windowName, version, value, edit, conflict = false) {
  const [r] = await Promise.all([
    p.waitForResponse((r) => r.request().method() === 'PUT' && r.url() === preferenceUrl),
    edit(),
  ])
  const request = r.request().postDataJSON()
  assert.deepEqual(Object.keys(request), ['PREFERENCES'])
  assert.equal(request.PREFERENCES.version, version)
  assert.equal(nameOf(request.PREFERENCES), value)
  const result = await r.json()
  const record = { window: windowName, expectedVersion: version, http: r.status(), code: result.code }
  report.writes.push(record)
  if (conflict) {
    assert.equal(r.status(), 409)
    assert.equal(result.code, 'COMMON_4090')
    assert.equal(result.message, message)
    const warning = alert(p)
    await warning.waitFor({ state: 'visible' })
    assert.ok((await warning.innerText()).includes('工作台尚未同步。' + message))
    assert.ok(await button(warning, '重试同步').isEnabled())
    assert.equal(await preferenceName(p).inputValue(), value)
    record.visibleWarning = '工作台尚未同步。' + message
  } else {
    assert.equal(r.status(), 200)
    assert.equal(result.code, 'OK')
    assert.equal(result.data.PREFERENCES, version + 1)
    record.savedVersion = result.data.PREFERENCES
    assert.equal(await alert(p).count(), 0)
  }
  return record
}
async function change(p, label, version, value, conflict = false) {
  return write(
    p,
    label,
    version,
    value,
    async () => {
      await preferenceName(p).fill(value)
      await preferenceName(p).press('Tab')
    },
    conflict,
  )
}

let a, b, initial, first
try {
  await check('独立普通账号登录两个浏览器上下文，确认同一身份、工作空间和初始偏好版本', async () => {
    execFileSync(
      'bash',
      [
        fileURLToPath(new URL('scripts/production/account.sh', root)),
        'acceptance',
        'add',
        account,
        '门店复核员',
      ],
      { stdio: 'ignore' },
    )
    a = await login('A')
    assert.deepEqual(await api(a, '/projects'), [])
    await a.getByLabel('工作空间名称').fill(workspace)
    await button(a, '创建工作空间').click()
    await openPreferences(a)
    b = await login('B')
    assert.notEqual(a.context(), b.context())
    assert.equal((await api(a, '/me')).id, (await api(b, '/me')).id)
    await openPreferences(b)
    const projects = await api(a, '/projects')
    assert.equal(projects.length, 1)
    assert.equal((await api(b, '/projects'))[0].id, projects[0].id)
    const [left, right] = await Promise.all([reloadPreferences(a, ''), reloadPreferences(b, '')])
    assert.deepEqual(left, right)
    initial = left.version
    return {
      contexts: 2,
      sameAccount: true,
      sameWorkspace: true,
      versionA: left.version,
      versionB: right.version,
    }
  })
  await check('A 保存偏好，版本只增加一次，B 仍显示先前读取的内容', async () => {
    const response = await change(a, 'A', initial, labels.first)
    first = await read(a)
    assert.equal(first.version, initial + 1)
    assert.equal(nameOf(first), labels.first)
    assert.equal(await preferenceName(b).inputValue(), '')
    await capture(a, 'a-saved')
    return response
  })
  await check('B 提交旧版本被拒绝，显示未同步和刷新提示，保留本页待处理输入', async () => {
    const response = await change(b, 'B', initial, labels.stale, true)
    assert.deepEqual(await read(b), first)
    assert.deepEqual(await read(a), first)
    await capture(b, 'b-rejected')
    return { ...response, retainedVersion: first.version, olderWriteDiscarded: true }
  })
  await check('B 未刷新直接重试同步仍被拒绝，服务中的偏好和版本不变', async () => {
    const response = await write(
      b,
      'B',
      initial,
      labels.stale,
      () => button(alert(b), '重试同步').click(),
      true,
    )
    assert.deepEqual(await read(b), first)
    return { ...response, retainedVersion: first.version }
  })
  await check('刷新 B 后显示 A 已保存的称呼，未同步警告消失', async () => {
    const current = await reloadPreferences(b, labels.first)
    assert.deepEqual(current, first)
    await capture(b, 'b-reloaded')
    return { loadedVersion: current.version, matchesFirstWrite: true, warningCleared: true }
  })
  await check('B 基于最新版本重新保存，两边重载后均显示新值', async () => {
    const response = await change(b, 'B', first.version, labels.last)
    const [left, right] = await Promise.all([
      reloadPreferences(a, labels.last),
      reloadPreferences(b, labels.last),
    ])
    assert.deepEqual(left, right)
    assert.deepEqual(left, await read(b))
    assert.equal(left.version, initial + 2)
    await capture(b, 'b-saved')
    return { ...response, versionA: left.version, versionB: right.version, samePreferences: true }
  })
  assert.equal(await revision(), report.revision)
  assert.deepEqual(report.errors, [])
  report.pass = report.checks.every((row) => row.pass)
} catch (error) {
  report.errors.push({ error: redact(error) })
  console.error('FAIL', redact(error))
  process.exitCode = 1
} finally {
  await browser.close()
  report.finished = new Date().toISOString()
  report.passed = report.checks.filter((row) => row.pass).length
  report.total = report.checks.length
  const events = (await readFile(trace, 'utf8').catch(() => '')).split('\n').filter(Boolean).map(JSON.parse)
  report.controls = [...new Set(events.map((e) => e.id).filter(Boolean))]
  await persist()
  console.log('RESULT', report.revision, report.passed, report.total, report.pass)
}
