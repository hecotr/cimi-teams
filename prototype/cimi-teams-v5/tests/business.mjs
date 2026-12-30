import assert from 'node:assert/strict'
import { execFile } from 'node:child_process'
import { mkdtemp, readFile, rm, writeFile } from 'node:fs/promises'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { promisify } from 'node:util'
import { actor, fixture, origin } from './production/session.mjs'
import { launch } from './browser.mjs'

import { app, button, panel, sheet, get, visit, submit, review } from './delivery-steps.mjs'
import { run, evidence, record } from './evidence.mjs'

const production = app === origin
const roles = { me: 'owner', yan: 'reviewer', lu: 'dev', guest: 'guest' }
const expectedId = (id) => (production ? fixture().users[roles[id]] : id)
const ownerName = production ? '工作区管理员' : '林澈'
const devName = production ? '研发成员' : '陆辰'
const browser = await launch()
const issues = []
async function login(id) {
  const p = production
    ? await actor(browser, roles[id])
    : await browser.newPage({
        viewport: { width: 1440, height: 940 },
        extraHTTPHeaders: { 'X-Cimi-Local-User': id },
      })
  p.setDefaultTimeout(20000)
  p.on('pageerror', (e) => issues.push([id, e.message]))
  p.on('response', async (r) => {
    if (r.status() >= 400)
      issues.push([id, r.status(), r.url(), (await r.text().catch(() => '')).slice(0, 190)])
  })
  assert.equal((await get(p, '/me')).id, expectedId(id))
  return p
}

async function denied(p, path) {
  const r = await p.request.get(app + '/api/v1' + path)
  assert.ok([403, 404].includes(r.status()), path + ' returned ' + r.status())
}

async function check(p, label, ids) {
  await p.waitForTimeout(450)
  assert.deepEqual(issues, [])
  assert.doesNotMatch(await p.locator('body').innerText(), /工作台尚未同步|暂时无法打开工作台/)
  await record(label, ids, p)
}

async function send(p, text, file) {
  if (file) {
    await p.getByLabel('选择本地附件').setInputFiles({
      name: file.name,
      mimeType: 'text/plain',
      buffer: Buffer.from(file.body),
    })
    await p.locator('.draft-files').getByText(file.name, { exact: false }).first().waitFor()
  }
  await p.getByLabel('输入消息', { exact: true }).fill(text)
  const sent = p.waitForResponse(
    (r) => r.request().method() === 'POST' && /\/conversations\/[^/]+\/messages(:withFiles)?$/.test(r.url()),
  )
  await button(p, '发送消息').click()
  const response = await sent
  const result = await response.json()
  assert.equal(result.code, 'OK', JSON.stringify(result).slice(0, 350))
  const message = result.data
  const duplicate = await p.request.post(response.url(), { data: response.request().postDataJSON() })
  assert.equal((await duplicate.json()).data?.id, message.id, 'replayed clientMsgId')
  await p.locator('[data-message="' + message.id + '"]').waitFor()
  return message
}

async function receive(p, message, file) {
  const row = p.locator('[data-message="' + message.id + '"]')
  await row.waitFor()
  assert.equal(await row.count(), 1)
  assert.equal(await row.locator('.message-text').textContent(), message.content.text)
  if (!file) return
  const download = p.waitForEvent('download')
  await button(row, '下载 ' + file.name).click()
  const saved = await download
  assert.equal(saved.suggestedFilename(), file.name)
  const content = await readFile(await saved.path(), 'utf8')
  assert.equal(content, file.body)
  return content
}

async function create(p, room, name, criteria) {
  await visit(p, 'team/' + room)
  await button(p, '创建任务').click()
  await button(sheet(p), '先讨论').click()
  const title = name + ' · ' + run
  await sheet(p).getByLabel('任务目标', { exact: true }).fill(title)
  await sheet(p).getByLabel('成功条件').fill(criteria)
  await button(sheet(p), '创建任务').click()
  await button(panel(p), '开始执行').waitFor()
  const matches = (await get(p, '/tasks?rootOnly=true')).filter((q) => q.title === title)
  assert.equal(matches.length, 1)
  const root = matches[0]
  assert.equal(root.status, 'READY')
  assert.equal((await get(p, '/tasks/' + root.id + '/graph')).tasks.length, 1)
  await button(panel(p), '开始执行').click()
  await button(panel(p), '提交成果').waitFor()
  assert.equal((await get(p, '/tasks/' + root.id)).status, 'IN_PROGRESS')
  await p.waitForTimeout(400)
  return { ...root, link: 'team/' + room + '/task-' + root.id }
}

async function runTests(files, count) {
  const dir = await mkdtemp(join(tmpdir(), 'cimi-review-'))
  try {
    for (const [filename, source] of Object.entries(files)) await writeFile(join(dir, filename), source)
    const { stdout } = await promisify(execFile)(
      process.execPath,
      ['--test', '--test-reporter=tap', 'review.test.mjs'],
      { cwd: dir, timeout: 15000 },
    )
    assert.match(stdout, new RegExp('# pass ' + count + '\\b'))
    assert.match(stdout, /# fail 0/)
    await writeFile(evidence + '/' + Object.keys(files)[0] + '.tap', stdout)
  } finally {
    await rm(dir, { recursive: true, force: true })
  }
}

const steps = {
  async library({ me, lu, guest }) {
    const name = '交班运行手册-' + run + '.md'
    const content = '接班时核对夜间同步批次和未完成告警。'
    const edited = content + '补充每个失败批次的重试编号。'
    const select = async (p) => {
      await visit(p, 'team/sprint')
      await p.goto(app + '/#/assets')
      await button(p, '文件').click()
    }
    await select(me)
    await button(me, '上传文件').click()
    await me.getByPlaceholder('方案摘要.md').fill(name)
    await me.getByPlaceholder('也可以直接在这里写入内容').fill(content)
    await me
      .locator('select')
      .filter({ has: me.locator('option[value=sprint]') })
      .selectOption('sprint')
    const saved = () =>
      me.waitForResponse((r) => r.request().method() === 'PUT' && r.url().includes('/library/FILE/'))
    const first = saved()
    await button(me, '保存文件').click()
    await button(me, '确认保存').click()
    const initial = await (await first).json()
    assert.equal(initial.code, 'OK')
    assert.equal(initial.data.value.revision, 1)
    await button(me, '编辑').click()
    await me.getByPlaceholder('也可以直接在这里写入内容').fill(edited)
    const second = saved()
    await button(me, '保存新版本').click()
    const result = await second
    const version = await result.json()
    assert.equal(version.data.value.revision, 2)
    const path = result
      .url()
      .slice((app + '/api/v1').length)
      .split('/FILE/')[0]
    const rows = async (p) => (await get(p, path)).filter((x) => x.key === initial.data.key)
    assert.deepEqual(
      (await rows(lu)).map((x) => x.value.content.content),
      [edited, content],
    )
    if (production) await denied(guest, path)
    else assert.deepEqual(await rows(guest), [])
    const payload = result.request().postDataJSON()
    payload.content.content = '此并发修改不应覆盖最新版本'
    const stale = await me.request.put(result.url(), { data: payload })
    assert.equal(stale.status(), 409)
    const rejected = await lu.request.put(result.url(), { data: { ...payload, revision: 2 } })
    assert.equal(rejected.status(), 403)
    await select(lu)
    await lu.getByText(name, { exact: true }).first().click()
    await lu.getByText(edited, { exact: true }).waitFor()
    await check(lu, 'library', { path, key: initial.data.key, versions: 2, scope: 'sprint' })
  },

  async chat({ me, lu, guest }) {
    await Promise.all([visit(me, 'team/sprint'), visit(lu, 'team/sprint')])
    const notice = await send(me, '@' + devName + ' 请核查结算对账延迟 ' + run + '，附上排查时间线。')
    await receive(lu, notice)
    const file = {
      name: '排查记录-' + run + '.md',
      body: '# 结算服务排查\n09:02 对账队列积压 128 条。\n09:06 消费恢复。\n09:12 积压归零，复核未出现重复入账。',
    }
    const response = await send(lu, '@' + ownerName + ' 已完成核对，详情见附件，编号 ' + run, file)
    assert.notEqual(response.senderMemberId, notice.senderMemberId)
    assert.equal(response.conversationId, notice.conversationId)
    await receive(me, response, file)
    await me.reload()
    await receive(me, response, file)
    const path = '/conversations/' + notice.conversationId + '/messages'
    await denied(guest, path)
    await denied(guest, path + '/' + response.id + '/attachments/0')
    const same = {
      clientMsgId: 'simultaneous-' + run,
      type: 'TEXT',
      interactionMode: 'ASIDE',
      content: { text: '对账检查完成 ' + run },
    }
    const receipts = await Promise.all(
      Array.from({ length: 5 }, async () => {
        const res = await me.request.post(app + '/api/v1' + path, { data: same })
        assert.equal(res.status(), 200)
        return (await res.json()).data
      }),
    )
    assert.equal(new Set(receipts.map((x) => x.id)).size, 1)
    assert.equal(new Set(receipts.map((x) => x.seq)).size, 1)
    await check(me, 'chat', { channel: notice.conversationId, messages: [notice.id, response.id] })
  },

  async analytics({ me, guest }) {
    await visit(me, 'team/sales')
    const before = await get(me, '/tasks?rootOnly=true')
    const n = Number.parseInt(run.slice(-2), 36) + 200
    const query =
      '请核算这批门店的退货率，批次 ' +
      run +
      '\n门店,有效订单,退货单\n虹桥,' +
      n +
      ',12\n静安,114,7\n虹桥,72,4'
    const msg = await send(me, query)
    const expected = '合计 23 / ' + (n + 186) + '，退货率 ' + (2300 / (n + 186)).toFixed(2) + '%'
    const output = me.locator('.message-text').filter({ hasText: expected }).last()
    await output.waitFor()
    assert.match(await output.textContent(), /消息内台账/)
    const page = await get(me, '/conversations/' + msg.conversationId + '/messages?afterSeq=' + msg.seq)
    const result = page.items.find((x) => x.contentText?.includes(expected))
    assert.ok(result?.activationId)
    const data = await get(me, '/activations/' + result.activationId)
    assert.equal(data.activation.status, 'SUCCEEDED')
    assert.equal(data.activation.finalMessageId, result.id)
    assert.ok(data.triggers.some((t) => t.triggerRefId === msg.id))
    await denied(guest, '/activations/' + result.activationId)
    assert.equal((await get(me, '/tasks?rootOnly=true')).length, before.length)
    await me.reload()
    await output.waitFor()
    await check(me, 'analytics', {
      question: msg.id,
      reply: result.id,
      activation: result.activationId,
      expected,
    })
    await visit(me, 'monitor')
    if (production) await me.getByLabel('治理团队', { exact: true }).selectOption(fixture().salesTeamId)
    await me
      .getByText(new RegExp(result.activationId.slice(0, 8)))
      .first()
      .click()
    await me.getByText('回复编号 ' + result.id).waitFor()
  },

  async approval({ me, lu }) {
    await visit(me, 'team/sprint')
    await button(me, '创建任务').click()
    const form = sheet(me)
    await button(form, '立即执行').click()
    const title = '发布包签收前的权限复核 · ' + run
    await form.getByLabel('任务目标', { exact: true }).fill(title)
    await form.getByLabel('业务负责人').selectOption({ label: devName })
    await form.getByLabel('成功条件').fill('确认发布包的复核记录，仅在本机检查，不部署。')
    await form.locator('summary').filter({ hasText: '执行设置' }).click()
    await form.getByLabel('授权范围').selectOption('A4')
    await form.getByLabel('工作范围与限制').fill('仅检查沙箱中的发布记录。')
    await button(form, '创建任务').click()
    await button(me, '确认发起').click()
    await button(panel(me), '确认计划并执行').click()
    await panel(me).getByText('待审批', { exact: true }).first().waitFor()
    const task = (await get(me, '/tasks?rootOnly=true')).find((q) => q.title === title)
    const link = 'team/sprint/task-' + task.id
    const base = '/tasks/' + task.id
    const plan = await get(me, base + '/execution-plan')
    assert.equal(plan.proposal.level, 'A4')
    assert.equal(plan.approval.assigneeUserId, expectedId('lu'))
    assert.equal((await get(me, base + '/graph')).tasks.length, 1)
    await visit(lu, link)
    assert.deepEqual((await get(lu, base + '/execution-plan')).proposal.nodes, plan.proposal.nodes)
    const blocked = await me.request.post(app + '/api/v1' + base + ':start', {
      data: { expectedVersion: task.version },
    })
    assert.equal(blocked.status(), 409)
    assert.equal((await get(me, base)).status, 'READY')
    await button(panel(lu), '处理审批').click()
    assert.equal(await button(sheet(lu), '拒绝').isDisabled(), true)
    await sheet(lu).getByLabel('处理意见').fill('先补齐回归结果和版本编号。')
    await button(sheet(lu), '拒绝').click()
    await panel(lu).getByText('已阻塞', { exact: true }).first().waitFor()
    await button(panel(me), '重新申请').click()
    await panel(me).getByText('待审批', { exact: true }).first().waitFor()
    await button(panel(lu), '处理审批').waitFor()
    const approvedPlan = await get(lu, base + '/execution-plan')
    assert.notEqual(approvedPlan.approval.id, plan.approval.id)
    await button(panel(lu), '处理审批').click()
    await button(sheet(lu), '批准本次操作').click()
    await button(lu, '确认批准').click()
    await button(panel(lu), '提交成果').waitFor()
    const graph = await get(me, base + '/graph')
    assert.equal(graph.tasks.length, approvedPlan.proposal.nodes.length + 1)
    assert.equal(
      graph.dependencies.length,
      approvedPlan.proposal.nodes.reduce((sum, item) => sum + item.dependencies.length, 0),
    )
    for (const item of approvedPlan.proposal.nodes) {
      assert.equal(graph.tasks.find((x) => x.title === item.title).assigneeMemberId, item.assigneeMemberId)
    }
    assert.equal((await get(me, base)).status, 'IN_PROGRESS')
    await button(panel(me), '提交成果').waitFor()
    const report = [
      '发布复核单 ' + run,
      '首轮退回记录 ' + plan.approval.id,
      '本次批准记录 ' + approvedPlan.approval.id,
      '逐项复核了 ' +
        (graph.tasks.length - 1) +
        ' 个工作项和 ' +
        graph.dependencies.length +
        ' 项依赖。仅在本机验收，无发布操作。',
      ...approvedPlan.proposal.nodes.map((n) => n.title + ' · ' + n.assigneeMemberId),
    ].join('\n')
    const version = await submit(
      me,
      task,
      '发布复核单.md',
      report,
      '已回读任务图，分工和依赖与批准的计划相符。',
    )
    await review(lu, { ...task, link }, version, report)
    assert.ok((await get(me, base + '/graph')).tasks.every((item) => item.status === 'COMPLETED'))
    await check(lu, 'approval', {
      version,
      dependencies: graph.dependencies.length,
      task: task.id,
      approved: approvedPlan.approval.id,
      nodes: graph.tasks.length - 1,
    })
  },

  async coding({ me, lu, guest }) {
    const task = await create(
      me,
      'sprint',
      '实现库存预警的可售量计算',
      '扣除冻结与预留库存，下限为零，拒绝非整数及负数。',
    )
    const source = [
      'export function available(total, reserved, frozen) {',
      '  if (![total, reserved, frozen].every((n) => Number.isSafeInteger(n) && n >= 0)) throw new RangeError("库存必须为非负整数")',
      '  return Math.max(0, total - reserved - frozen)',
      '}',
    ].join('\n')
    const tests = [
      "import {test} from 'node:test'",
      "import assert from 'node:assert/strict'",
      "import {available} from './inventory.mjs'",
      "test('冻结和预留',()=>assert.equal(available(48,11,9),28))",
      "test('欠货',()=>assert.equal(available(4,2,4),0))",
      "test('负数',()=>assert.throws(()=>available(4,-1,0),RangeError))",
      "test('小数',()=>assert.throws(()=>available(3.5,1,1),RangeError))",
    ].join('\n')
    await visit(lu, task.link)
    const id = await submit(lu, task, 'inventory.mjs', source, '按库存、冻结、预留三个字段核对，以件为单位。')
    await denied(guest, '/artifact-versions/' + id + ':content')
    await review(me, task, id, source, (actual) =>
      runTests({ 'inventory.mjs': actual, 'review.test.mjs': tests }, 4),
    )
    await check(me, 'coding', { task: task.id, version: id, tests: 4 })
  },

  async handoff({ me, yan }) {
    const task = await create(
      me,
      'studio',
      '交接移动端试点可用性访谈',
      '列出已定范围、待确认事项和接手人。不得包含参与者个人信息。',
    )
    await visit(yan, task.link)
    const body =
      '# 移动端试点访谈交接\n已完成 8 场，6 人在任务会话内找到成果，另 2 人从工作台打开。\n未决事项\n在 390px 屏幕复核长文件名与验收按钮。\n接手人 ' +
      ownerName +
      '，周四前将复核结果回填到任务。'
    const file = { name: '试点访谈交接-' + run + '.md', body }
    const note = await send(yan, '@' + ownerName + ' 交接访谈汇总和待复核事项。', file)
    const received = await receive(me, note, file)
    assert.equal(received, body)
    const id = await submit(yan, task, '移动端试点访谈交接.md', body, '已移除参与者标识，核对 6 + 2 = 8。')
    await review(me, task, id, received)
    await yan.reload()
    await yan.locator('.main-area').waitFor()
    assert.equal((await get(yan, '/tasks/' + task.id)).status, 'COMPLETED')
    await check(me, 'handoff', { task: task.id, file: note.id, version: id })
  },

  async collaboration({ me, lu }) {
    const task = await create(
      me,
      'sprint',
      '联调订单事件去重与重放',
      '开发者按事件 ID 去重，复核者交付回归用例。相同订单不同状态必须保留。',
    )
    await visit(lu, task.link)
    const suite = {
      name: 'review.test.mjs',
      body: [
        "import {test} from 'node:test'",
        "import assert from 'node:assert/strict'",
        "import {reduceEvents} from './replay.mjs'",
        "const paid = {id:'A', order:701, state:'PAID'}",
        "const shipped = {id:'B', order:701, state:'SHIPPED'}",
        "test('重发',()=>assert.deepEqual(reduceEvents([paid,{...paid}]),[paid]))",
        "test('同单不同事件',()=>assert.deepEqual(reduceEvents([paid,shipped,paid]),[paid,shipped]))",
        "test('空批次',()=>assert.deepEqual(reduceEvents([]),[]))",
      ].join('\n'),
    }
    const first = await send(me, '@' + devName + ' 这里是重放回归测试，请按这个接口补齐实现。', suite)
    const tests = await receive(lu, first, suite)
    const impl = {
      name: 'replay.mjs',
      body: [
        'export function reduceEvents(batch) {',
        '  const first = new Map()',
        '  for (const event of batch) if (!first.has(event.id)) first.set(event.id, event)',
        '  return [...first.values()]',
        '}',
      ].join('\n'),
    }
    const second = await send(lu, '@' + ownerName + ' 按首次出现顺序保留事件，请联调。', impl)
    const source = await receive(me, second, impl)
    assert.notEqual(first.senderMemberId, second.senderMemberId)
    assert.equal(first.conversationId, task.conversationId)
    assert.equal(second.conversationId, task.conversationId)
    await runTests({ 'replay.mjs': source, 'review.test.mjs': tests }, 3)
    const id = await submit(
      lu,
      task,
      'replay.mjs',
      source,
      '接口回归 3 项通过，覆盖重复、空批次、同单不同事件。',
    )
    await review(me, task, id, source)
    await check(me, 'collaboration', { task: task.id, inputs: [first.id, second.id], version: id, tests: 3 })
  },
}

try {
  const actors = {}
  for (const id of ['me', 'yan', 'lu', 'guest']) actors[id] = await login(id)
  try {
    const selected = process.argv.slice(2)
    for (const name of selected.length ? selected : Object.keys(steps)) {
      console.log('RUN', name, run)
      await steps[name](actors)
    }
  } catch (e) {
    console.error(JSON.stringify(issues.slice(-6)))
    for (const [id, p] of Object.entries(actors)) {
      if (p.url() === 'about:blank') continue
      console.error(id, p.url(), (await p.locator('body').innerText()).slice(-320))
      await p.screenshot({ path: evidence + '/failed-' + id + '.png' })
    }
    throw e
  }
} finally {
  await browser.close()
}
