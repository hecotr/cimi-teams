import { execFileSync } from 'node:child_process'
import { fileURLToPath } from 'node:url'
import { readFile, writeFile } from 'node:fs/promises'
import assert from 'node:assert/strict'
import { launch } from '../browser.mjs'
import { api, results, origin } from './session.mjs'
import { observe } from './observe.mjs'

assert.equal(origin, 'https://127.0.0.1:5444')
const started = new Date().toISOString()
const account = 'limit' + Date.now().toString(36)
const root = new URL('../../../../', import.meta.url)
execFileSync(
  fileURLToPath(new URL('scripts/production/account.sh', root)),
  ['acceptance', 'add', account, '交付排期验收'],
  { stdio: 'pipe' },
)
const browser = await launch()
const p = await browser.newPage({ ignoreHTTPSErrors: true, viewport: { width: 1440, height: 920 } })
p.setDefaultTimeout(6000)
const get = (path) => api(p, path)
const post = (path, body, key) =>
  api(p, path, 'POST', body, { Origin: origin, ...(key ? { 'Idempotency-Key': key } : {}) })
const report = { account, started, created: [], paused: [], pass: false, errors: [] }
const btn = (scope, label) => scope.getByRole('button', { name: label, exact: true }).first()
try {
  await observe(p, account, results)
  p.on('pageerror', (e) => report.errors.push(e.message))
  await p.goto(origin)
  await p.getByLabel('账号').fill(account)
  await p
    .getByLabel('密码')
    .fill(
      (
        await readFile(
          new URL('.trellis/.runtime/teams-acceptance/initial/' + account + '.txt', root),
          'utf8',
        )
      ).trim(),
    )
  await p.getByLabel('密码').press('Enter')
  await p.getByLabel('工作空间名称').fill('排期验收 ' + account)
  await btn(p, '创建工作空间').click()
  await p.locator('.team-switch summary').filter({ hasText: account }).waitFor()
  const [project] = await get('/projects')
  assert.ok(project.name.includes(account))
  const team = await post('/teams', {
    projectId: project.id,
    clientKey: account,
    name: '内部交接组',
    description: '核对容量与在途交付',
  })
  const me = await get('/me')
  const owner = (await get('/teams/' + team.id + '/members')).find((m) => m.userId === me.id)
  for (let i = 0; i < 14; i++) {
    const task = await post(
      '/tasks',
      {
        title: '排期交接单 ' + (i + 1),
        teamId: team.id,
        completionCriteria: '交接编号和清单齐全',
        businessOwnerMemberId: owner.id,
        acceptorMemberId: owner.id,
        priority: 'MEDIUM',
        acceptanceMode: 'MANUAL',
        autoStart: i < 13,
      },
      account + '-' + i,
    )
    report.created.push(task.id)
    if (i < 13) assert.equal(task.status, 'IN_PROGRESS')
    else report.waiting = task.status
  }
  console.log('API tasks', report.created.length, report.waiting)
  const visit = async (i) => {
    await p.goto('about:blank')
    await p.goto(origin + '/#/team/' + account + '/task-' + report.created[i])
    await p.locator('.wk-sidebar').waitFor()
  }
  const panel = p.locator('.wk-sidebar')
  const sheet = p.locator('.wk-sheet')
  await visit(13)
  assert.equal(report.waiting, 'READY')
  const running = async () =>
    (await get('/tasks?teamId=' + team.id)).filter((t) => t.status === 'IN_PROGRESS')
  assert.equal((await running()).length, 13)
  await btn(panel, '开始执行').click()
  await btn(panel, '提交成果').waitFor()
  const current = await get('/tasks/' + report.created[13])
  assert.equal(current.status, 'IN_PROGRESS')
  report.manualTasks = (await running()).length
  assert.equal(report.manualTasks, 14)
  report.startedFromUI = current.id
  await p.screenshot({ path: results + 'capacity-manual.png' })
  for (const i of [0, 1]) {
    await visit(i)
    await btn(panel, '提交成果').click()
    await sheet.getByLabel('成果名称').fill('交接单 ' + (i + 1))
    await sheet.getByLabel('成果内容').fill('交接编号 ' + report.created[i] + '，清单及日期已核对。')
    await sheet.getByLabel('检查记录与依据').fill('排班表与交接清单对应。')
    const check = sheet.getByRole('checkbox')
    if (await check.count()) await check.check()
    await btn(sheet, '提交验收').click()
    await panel.getByText('待验收', { exact: true }).first().waitFor()
    const [record] = await get('/tasks/' + report.created[i] + '/acceptance-records')
    assert.equal(record.status, 'PENDING')
    assert.equal(record.artifactVersionIds.length, 1)
    ;(report.versions ??= []).push(record.artifactVersionIds[0])
  }
  await visit(13)
  await btn(panel, '提交成果').waitFor()
  report.afterDeliveries = (await running()).length
  assert.equal(report.afterDeliveries, 12)
  await p.screenshot({ path: results + 'capacity-after-deliveries.png' })
  assert.deepEqual(report.errors, [])
  report.pass = true
  console.log(
    'PASS started the 14th manual task and submitted two deliveries independently of worker concurrency',
  )
} finally {
  try {
    for (const id of report.created) {
      const path = '/tasks/' + id
      const task = await get(path)
      if (task.status !== 'IN_PROGRESS') continue
      const paused = await post(path + ':pause', {
        expectedVersion: task.version,
        reason: '本次排期核对结束',
      })
      assert.equal(paused.status, 'PAUSED')
      report.paused.push(id)
    }
  } finally {
    report.finished = new Date().toISOString()
    await writeFile(results + 'capacity.json', JSON.stringify(report, null, 2))
    await browser.close()
  }
}
