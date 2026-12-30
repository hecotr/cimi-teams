import assert from 'node:assert/strict'
import { execFileSync } from 'node:child_process'
import { mkdir, readFile, rename, writeFile } from 'node:fs/promises'
import { fileURLToPath } from 'node:url'
import { launch } from '../browser.mjs'
import { api, origin, results } from './session.mjs'
import { observe } from './observe.mjs'

assert.equal(origin, 'https://127.0.0.1:5444')
assert.equal(process.env.CIMI_URL, origin)
assert.equal(process.env.CIMI_TRACE, '1')
const account = 'goal' + Date.now().toString(36)
const root = new URL('../../../../', import.meta.url)
const trace = results + 'observations/goal-ui.jsonl'
const output = results + 'goal-ui'
await mkdir(results + 'archive', { recursive: true })
for (const file of [trace, output + '.json']) {
  try {
    await rename(file, results + 'archive/goal-ui-' + account + (file === trace ? '.jsonl' : '.json'))
  } catch (e) {
    if (e.code !== 'ENOENT') throw e
  }
}
const report = {
  account,
  origin,
  startedAt: new Date().toISOString(),
  pass: false,
  checks: [],
  writes: [],
  screenshots: [],
  errors: [],
}
const saveReport = () => writeFile(output + '.json', JSON.stringify(report, null, 2) + '\n')
const browser = await launch()
const page = await browser.newPage({
  ignoreHTTPSErrors: true,
  viewport: { width: 1440, height: 940 },
  extraHTTPHeaders: { Origin: origin },
})
page.setDefaultTimeout(5500)
await observe(page, account, results)
page.on('pageerror', (e) => report.errors.push(e.message.slice(0, 220)))
page.on('response', (r) => {
  const path = new URL(r.url()).pathname,
    method = r.request().method()
  if (path.startsWith('/api/v1/') && (method !== 'GET' || !r.ok()))
    report.writes.push({ path, method, status: r.status() })
})
const shot = async (name) => {
  const file = 'goal-ui-' + name + '.png'
  await page.screenshot({ path: results + file, animations: 'disabled' })
  report.screenshots.push(file)
}
async function check(name, fn) {
  const row = { name, pass: false }
  report.checks.push(row)
  try {
    row.evidence = await fn()
    row.pass = true
    console.log('PASS', name)
  } catch (e) {
    row.error = e.message.slice(0, 520)
    throw e
  } finally {
    await saveReport()
  }
}
const button = (name, parent = page) => parent.getByRole('button', { name, exact: true })
const text = (name, parent = page) => parent.getByText(name, { exact: true })
const dialog = page.getByRole('dialog').last()
const field = (name, parent = dialog) => parent.getByLabel(name, { exact: true })
// Chromium on macOS opens a native popup for arrow keys. Use native keyboard type-ahead instead.
const keyboard = await page.context().newCDPSession(page)
const select = async (name, value, scope = dialog) => {
  const control = scope.getByRole('combobox', { name, exact: true })
  const options = await control
    .locator('option')
    .evaluateAll((list) => list.map((o) => ({ text: o.textContent, value: o.value })))
  const key = options.find((o) => o.value === value).text[0]
  await control.focus()
  for (let i = 0; i < options.length && (await control.inputValue()) !== value; i++)
    await keyboard.send('Input.dispatchKeyEvent', { type: 'char', key, text: key, unmodifiedText: key })
  assert.equal(await control.inputValue(), value, name)
  await control.press('Tab')
}
const setDue = async (due) => {
  const control = field('期限')
  await control.fill(due)
  await control.press('ArrowUp')
  await control.press('ArrowDown')
  assert.equal(await control.inputValue(), due)
}
const close = async (esc = false) => {
  if (esc) await page.keyboard.press('Escape')
  else await button('关闭', dialog).click()
  await dialog.waitFor({ state: 'hidden' })
}
const request = async (method, path, click) => {
  const [r] = await Promise.all([
    page.waitForResponse((r) => r.request().method() === method && path.test(new URL(r.url()).pathname)),
    click(),
  ])
  const body = await r.json()
  assert.equal(body.code, 'OK', body.message)
  return body.data
}
const title = '门店退货日结复核'
const card = page.locator('.panel').filter({ has: page.getByRole('heading', { name: title, exact: true }) })
const edit = () => button('管理目标', card).click()
const submit = button('保存', dialog)
const projectName = '日结复核 ' + account
const fields = {
  title,
  kind: '有限目标',
  status: '进行中',
  due: '2031-03-31',
  metric: '差异订单核对率 100%',
  source: '交易流水和退款明细，最近 7 天',
  taskIds: [],
  routineIds: [],
}
const history = async () =>
  (await api(page, '/projects/' + report.project + '/library')).filter((row) => row.kind === 'GOAL')
const refresh = async () => {
  await page.reload()
  await page.locator('.team-switch summary').filter({ hasText: projectName }).waitFor()
}
const persist = async (revision) => {
  const write = await request('PUT', /\/library\/GOAL\//, () => submit.click())
  if (!report.goal) report.goal = write.key
  assert.equal(write.key, report.goal)
  assert.equal(write.value.revision, revision)
  const records = await history()
  assert.equal(records.length, revision)
  assert.ok(records.every((row) => row.key === report.goal))
  assert.equal(records[0].value.revision, revision)
  for (const [key, value] of Object.entries(fields))
    assert.deepEqual(records[0].value.content[key], value, key)
  await refresh()
  await card.getByText('0 / ' + fields.taskIds.length + ' 项已验收', { exact: true }).waitFor()
  const shown = await card.innerText()
  for (const x of [
    fields.kind,
    fields.due || '长期',
    fields.status,
    fields.source,
    fields.metric,
    'v' + revision,
  ])
    assert.ok(shown.includes(x), shown + ' 缺少 ' + x)
  return { revision, ...fields }
}
try {
  await check('独立普通账号登录并创建首个工作空间', async () => {
    execFileSync(
      fileURLToPath(new URL('scripts/production/account.sh', root)),
      ['acceptance', 'add', account, '目标核对员'],
      { stdio: 'pipe' },
    )
    await page.goto(origin + '/')
    await field('账号', page).fill(account)
    await field('密码', page).fill(
      (
        await readFile(
          new URL('.trellis/.runtime/teams-acceptance/initial/' + account + '.txt', root),
          'utf8',
        )
      ).trim(),
    )
    const me = await request('GET', /\/api\/v1\/me$/, () => button('登录').click())
    assert.equal(me.username, account)
    assert.deepEqual(me.roles, ['USER'])
    report.user = me.id
    assert.deepEqual(await api(page, '/projects'), [])
    await field('工作空间名称', page).fill(projectName)
    const project = await request('POST', /\/api\/v1\/projects$/, () => button('创建工作空间').click())
    assert.equal(project.name, projectName)
    report.project = project.id
    await page.locator('.team-switch summary').filter({ hasText: projectName }).waitFor()
    return project.id
  })
  const tasks = () => button('任务', page.locator('.rail')).click()
  await check('任务中心空态、参与范围、搜索清空、列表和看板、五个状态标签', async () => {
    await tasks()
    await text('没有匹配的任务').waitFor()
    await text('发起一项工作，或从讨论中委托。').waitFor()
    for (const value of ['与我有关', '我负责的', '我参与的', '子任务', '全部可见']) {
      const rel = field('参与范围', page)
      await select('参与范围', value, page)
      assert.equal(await rel.inputValue(), value)
      assert.equal(await page.locator('.wk-trow').count(), 0)
    }
    const query = field('搜索任务、成员、关联对象', page)
    await query.fill('退款')
    await button('清空', page.locator('.wk-tools')).click()
    assert.equal(await query.inputValue(), '')
    for (const name of ['看板', '列表', '进行中', '需我处理', '已结束', '已归档', '全部']) {
      const control = button(name, page.locator('.page-body'))
      await control.click()
      assert.equal(await control.getAttribute('aria-pressed'), 'true')
      assert.ok(await text('没有匹配的任务').isVisible())
    }
    await shot('empty-tasks')
  })
  await check('待处理、稍后提醒及已处理空态，回到任务中心', async () => {
    await button('待我处理', page.locator('.task-v5-tabs')).click()
    for (const tab of ['稍后提醒', '已处理', '全部']) {
      await button(tab, page.locator('.page-body')).click()
      await text('当前没有待处理事项').waitFor()
    }
    await button('任务中心', page.locator('.task-v5-tabs')).click()
  })
  await check('目标入口、两项空关联、必填、空白拦截、类别切换清空日期及取消不落库', async () => {
    await button('目标与职责').click()
    await text('还没有目标或长期职责').waitFor()
    await button('新建目标').click()
    assert.ok(await submit.isDisabled())
    assert.equal(await text('暂无可选记录', dialog).count(), 2)
    assert.equal(await field('数据来源与观察窗口').inputValue(), '任务记录')
    await field('目标名称').fill('  ')
    await setDue(fields.due)
    await field('衡量方式与目标值').fill(fields.metric)
    assert.ok(await submit.isDisabled())
    await field('目标名称').fill(title)
    await field('衡量方式与目标值').fill('   ')
    assert.ok(await submit.isDisabled())
    await field('衡量方式与目标值').fill(fields.metric)
    assert.ok(await submit.isEnabled())
    await select('类别', '长期职责')
    assert.equal(await field('期限').count(), 0)
    assert.ok(await submit.isEnabled())
    await select('类别', '有限目标')
    assert.equal(await field('期限').inputValue(), '')
    assert.ok(await submit.isDisabled())
    await shot('required')
    await close()
    assert.deepEqual(await history(), [])
    await text('还没有目标或长期职责').waitFor()
  })
  await check('有限目标首次保存，重载后 0 / 0 项已验收', async () => {
    await button('新建目标').click()
    assert.equal(await field('目标名称').inputValue(), '')
    await field('目标名称').fill(title)
    await setDue(fields.due)
    await field('衡量方式与目标值').fill(fields.metric)
    await field('数据来源与观察窗口').fill(fields.source)
    return persist(1)
  })
  await check('编辑后按 Esc 丢弃更改，重新打开保留原值与原版本', async () => {
    await edit()
    await field('目标名称').fill('取消的编辑')
    await setDue('2032-01-01')
    await close(true)
    await refresh()
    await edit()
    assert.equal(await field('目标名称').inputValue(), title)
    assert.equal(await field('期限').inputValue(), fields.due)
    assert.equal((await history()).length, 1)
    await close()
  })
  await check('修改期限、衡量方式、数据来源与观察窗口，暂停后重载', async () => {
    await edit()
    Object.assign(fields, {
      due: '2031-04-15',
      metric: '差额归零，退款单覆盖率 100%',
      source: '近 14 天的已支付及退款记录',
      status: '已暂停',
    })
    await setDue(fields.due)
    await field('衡量方式与目标值').fill(fields.metric)
    await field('数据来源与观察窗口').fill(fields.source)
    await select('状态', fields.status)
    await shot('edit')
    return persist(2)
  })
  await check('恢复进行中并转为长期职责，期限不保留', async () => {
    await edit()
    Object.assign(fields, { kind: '长期职责', status: '进行中', due: '' })
    await select('类别', fields.kind)
    await select('状态', fields.status)
    return persist(3)
  })
  await check('结束长期职责并回到协作任务', async () => {
    await edit()
    assert.equal(await field('期限').count(), 0)
    fields.status = '已结束'
    await select('状态', fields.status)
    const receipt = await persist(4)
    await shot('ended')
    await button('协作任务').click()
    await text('没有匹配的任务').waitFor()
    return receipt
  })
  const taskName = '逐笔核对退款回执'
  const openTask = async (target) => {
    await target.click()
    await page.waitForURL((url) => url.hash.includes('task-' + report.task))
    const read = await api(page, '/tasks/' + report.task)
    assert.equal(read.title, taskName)
    assert.equal(read.status, 'READY')
    return read.id
  }
  await check('独立空间以真实团队和任务核对列表、筛选和看板定位', async () => {
    const team = await api(page, '/teams', 'POST', {
      projectId: report.project,
      clientKey: account,
      name: '日结复核组',
      description: '只核对当前空间的订单',
    })
    const owner = (await api(page, '/teams/' + team.id + '/members')).find((m) => m.userId === report.user)
    const task = await api(
      page,
      '/tasks',
      'POST',
      {
        teamId: team.id,
        title: taskName,
        completionCriteria: '差额归零',
        priority: 'MEDIUM',
        businessOwnerMemberId: owner.id,
        acceptorMemberId: owner.id,
        acceptanceMode: 'SELF',
        autoStart: false,
      },
      { 'Idempotency-Key': account },
    )
    report.task = task.id
    await refresh()
    const list = page.locator('button.wk-trow').filter({ hasText: taskName })
    await list.waitFor()
    const body = page.locator('.page-body')
    await button('筛选', body).click()
    await select('状态', '待开始', body)
    await button('清空筛选', body).click()
    assert.equal(await field('状态', body).inputValue(), '')
    await select('参与范围', '子任务', page)
    await text('切换状态或清除筛选条件。').waitFor()
    await select('参与范围', '我负责的', page)
    await openTask(list)
    await tasks()
    await button('看板', body).click()
    await openTask(page.locator('.wk-board button').filter({ hasText: taskName }))
    return { team: team.id, task: task.id, conversation: task.conversationId }
  })
  await check('重新关联任务，选中、取消勾选、保存后回读并从目标卡片直达原任务', async () => {
    await tasks()
    await button('目标与职责').click()
    await edit()
    const option = text(taskName, dialog)
    await option.click()
    await option.click()
    await option.click()
    fields.taskIds = [report.task]
    const receipt = await persist(5)
    await shot('linked')
    await openTask(card.locator('.wk-goal').filter({ hasText: taskName }))
    return receipt
  })
  assert.deepEqual(report.errors, [])
  report.pass = true
} catch (e) {
  report.error = e.message.slice(0, 550)
  console.error(e)
  await shot('failed').catch(() => {})
  process.exitCode = 1
} finally {
  await browser.close()
  report.finishedAt = new Date().toISOString()
  await saveReport()
  console.log(report.startedAt, report.finishedAt, report.pass, report.checks.length)
}
