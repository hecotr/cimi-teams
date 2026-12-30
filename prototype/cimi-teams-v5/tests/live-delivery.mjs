import assert from 'node:assert/strict'
import { actor, fixture, origin } from './production/session.mjs'
import { launch } from './browser.mjs'

import { app } from './delivery-steps.mjs'
import { record } from './evidence.mjs'
const browser = await launch()
const roles = { me: 'owner', lu: 'dev' }
const expectedId = (id) => (app === origin ? fixture().users[roles[id]] : id)
const errors = []
async function openAs(user) {
  const page =
    app === origin
      ? await actor(browser, roles[user])
      : await browser.newPage({
          viewport: { width: 1440, height: 920 },
          extraHTTPHeaders: { 'x-cimi-local-user': user },
        })
  page.on('pageerror', (e) => errors.push(e.message))
  page.on('response', (response) => {
    if (response.status() >= 400) errors.push([user, response.status(), response.url()])
  })
  page.setDefaultTimeout(15000)
  return page
}
const me = await openAs('me'),
  lu = await openAs('lu')
let page, panel, sheet
function use(p) {
  page = p
  panel = p.locator('.wk-sidebar')
  sheet = p.locator('.wk-sheet')
}
use(me)
const button = (name, scope = page) => scope.getByRole('button', { name, exact: true }).first()
const click = async (name, scope = panel) => button(name, scope).click()
const read = async (path, user = page) => {
  const result = await (await user.request.get(app + '/api/v1' + path)).json()
  assert.equal(result.code, 'OK', JSON.stringify(result))
  return result.data
}
const title = '订单网关灰度发布与回滚预案 · ' + Date.now()
const criteria = '列出放量步骤、就绪探针、回滚阈值及回切后的订单验证方法。仅评审预案，禁止执行生产变更。'
const privateNote = '负责人未提交的交接备忘 ' + Date.now()
const plan = '订单网关 v3.7 灰度到 v3.8，先放量 5%，观察 15 分钟后扩到 25%，达标后再全量。保留 v3.7 实例。'
const feedback = '补充健康探针、触发回滚的阈值和回滚后复验步骤。'
const revised =
  plan +
  '\n每分钟检查 /health/ready，连续两次非 200 或 5xx 比例连续五分钟超过 1% 即停止放量，流量全部切回 v3.7。\n回滚后复验：确认探针成功，用演练订单核对下单、查询、取消并确认无重复扣款。观察十分钟 5xx 低于 0.1% 后关闭告警。'
const created = async () => {
  await page.goto(app + '/#/team/sprint')
  await click('创建任务', page)
  await click('先讨论', sheet)
  await page.getByLabel('任务目标', { exact: true }).fill(title)
  await sheet.getByLabel('成功条件').fill(criteria)
  await click('创建任务', sheet)
  await button('开始执行', panel).waitFor()
  const tasks = await read('/tasks?rootOnly=true')
  const created = tasks.filter((task) => task.title === title)
  assert.equal(created.length, 1)
  assert.equal(created[0].status, 'READY')
  assert.ok(created[0].conversationId)
  const graph = await read('/tasks/' + created[0].id + '/graph')
  assert.equal(graph.tasks.length, 1, '先讨论不能派发工作项')
  return created[0]
}

try {
  const root = await created()
  const base = '/tasks/' + root.id
  const url = page.url()
  await click('开始执行')
  await button('提交成果', panel).waitFor()
  const graph = await read(base + '/graph')
  assert.ok(graph.dependencies.length)
  assert.ok(graph.tasks.every((x) => x.conversationId === root.conversationId))
  assert.equal((await read(base)).status, 'IN_PROGRESS')
  await page.goto(app + '/#/task/' + url.split('task-').at(-1))
  await click('暂停', page)
  await click('确认暂停', page)
  await click('继续执行', page)
  await button('提交成果').waitFor()
  assert.equal((await read(base)).status, 'IN_PROGRESS')
  await page.goto(url)
  await button('提交成果', panel).waitFor()
  console.log('PASS discussion, isolated thread, graph, pause, resume', root.id)
  await click('提交成果')
  await sheet.getByLabel('成果内容').fill(privateNote)
  const saved = me.waitForResponse(
    (response) =>
      response.request().method() === 'PUT' &&
      response.url().includes('/me/workbench/views') &&
      response.request().postData()?.includes(privateNote),
  )
  await click('保存草稿', sheet)
  assert.ok((await saved).ok())
  const team = await read('/teams/' + root.teamId)
  const views = '/me/workbench/views?projectId=' + encodeURIComponent(team.projectId)
  assert.ok(JSON.stringify(await read(views)).includes(privateNote))
  use(lu)
  assert.equal((await read('/me')).id, expectedId('lu'))
  const members = await read('/teams/' + root.teamId + '/members')
  assert.notEqual(members.find((m) => m.userId === expectedId('lu')).id, root.businessOwnerMemberId)
  assert.equal(members.find((m) => m.userId === expectedId('me')).id, root.businessOwnerMemberId)
  await lu.goto(app + '/#/team/sprint/task-' + root.id)
  await button('提交成果', panel).waitFor()
  assert.ok(!JSON.stringify(await read(views)).includes(privateNote))
  const deliver = async (round) => {
    await click('提交成果')
    if (round === 1) assert.equal(await sheet.getByLabel('成果内容').inputValue(), '')
    if (round === 2) await sheet.getByText(feedback, { exact: false }).waitFor()
    await sheet.getByLabel('成果名称').fill('订单网关灰度发布与回滚清单')
    await sheet.getByLabel('成果内容').fill(round === 1 ? plan : revised)
    await sheet
      .getByLabel('检查记录与依据')
      .fill(
        round === 1
          ? '已核对放量比例和稳定版本，未执行生产操作。'
          : '按故障演练流程逐项核对回切条件和订单回归步骤，未执行生产操作。',
      )
    if (round === 1) await sheet.getByRole('checkbox').check()
    await click('提交验收', sheet)
    await panel.getByText('待验收', { exact: true }).first().waitFor()
    assert.equal(await button('验收通过', panel).count(), 0)
    assert.equal((await read(base)).status, 'IN_REVIEW')
    const [record] = await read(base + '/acceptance-records')
    assert.equal(record.round, round)
    assert.equal(record.status, 'PENDING')
    assert.ok((await read('/me/todos?status=OPEN', me)).items.some((r) => r.id === record.todoId))
    assert.ok(!(await read('/me/todos?status=OPEN', lu)).items.some((r) => r.id === record.todoId))
    use(me)
    await me.reload()
    await click('文件与成果')
    await button('验收通过', panel).waitFor()
    await panel
      .getByText(round === 1 ? plan : revised, { exact: true })
      .first()
      .waitFor()
    return record
  }
  const first = await deliver(1)
  await click('驳回返工')
  await panel.getByLabel('问题与返工要求').fill(feedback)
  await click('确认驳回')
  await panel.getByText('处理意见', { exact: false }).first().waitFor()
  assert.equal((await read(base)).status, 'IN_PROGRESS')
  use(lu)
  await lu.reload()
  await click('任务图')
  await button('提交成果', panel).waitFor()
  const second = await deliver(2)
  assert.notEqual(first.artifactVersionIds[0], second.artifactVersionIds[0])
  await page.reload()
  await click('文件与成果')
  await click('验收通过')
  await click('确认验收')
  await panel
    .getByText(/验收了 v2/)
    .first()
    .waitFor()
  const task = await read(base)
  assert.equal(task.status, 'COMPLETED')
  const records = await read(base + '/acceptance-records')
  assert.deepEqual(
    records.map((r) => r.status),
    ['PASSED', 'REJECTED'],
  )
  const [artifact] = await read(base + '/artifacts')
  const versions = await read('/artifacts/' + artifact.id + '/versions')
  assert.deepEqual(
    versions.map((r) => r.status),
    ['ACCEPTED', 'REJECTED'],
  )
  assert.equal((await read('/artifact-versions/' + versions[1].id + ':content')).content, plan)
  assert.equal((await read('/artifact-versions/' + versions[0].id + ':content')).content, revised)
  assert.ok(versions.every((v) => v.publishedByMemberId === expectedId('lu')))
  assert.ok(records.every((r) => r.decidedBy === expectedId('me')))
  assert.ok(!JSON.stringify(await read(views)).includes(revised), '快照原文不可写回个人视图')
  use(lu)
  await lu.reload()
  await click('文件与成果')
  await panel
    .getByText(/验收了 v2/)
    .first()
    .waitFor()
  assert.deepEqual(errors, [])
  await record('rework', { task: task.id, version: versions[0].id, rejected: versions[1].id }, page)
} catch (error) {
  console.error(errors, (await page.locator('body').innerText()).slice(-1300))
  throw error
} finally {
  await browser.close()
}
