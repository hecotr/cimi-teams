import assert from 'node:assert/strict'
import { execFileSync } from 'node:child_process'
import { readFileSync, writeFileSync, existsSync, renameSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { launch } from '../browser.mjs'
import { origin, results, api, fixture, serviceFetch } from './session.mjs'
import { observe } from './observe.mjs'

assert.equal(origin, 'https://127.0.0.1:5444')
const root = new URL('../../../../', import.meta.url)
const account = 'autoqa' + Date.now().toString(36)
const trace = results + 'observations/routine-ui.jsonl'
if (existsSync(trace)) renameSync(trace, results + 'routine-ui-archive-' + Date.now() + '.jsonl')
const report = {
  account,
  origin,
  started: new Date().toISOString(),
  pass: false,
  checks: [],
  errors: [],
  preparation: '独立 USER 账号自建空间并管理小队。仅创建专用核算 Bot 需要验收管理员服务端授权。',
}
const save = () => writeFileSync(results + 'routine-ui.json', JSON.stringify(report, null, 2) + '\n')
function log(s) {
  report.checks.push(s)
  console.log('PASS', s)
  save()
}
execFileSync(
  fileURLToPath(new URL('scripts/production/account.sh', root)),
  ['acceptance', 'add', account, '自动化验收'],
  { stdio: 'pipe' },
)
const browser = await launch()
const p = await browser.newPage({
  ignoreHTTPSErrors: true,
  viewport: { width: 1440, height: 940 },
  extraHTTPHeaders: { Origin: origin },
})
p.setDefaultTimeout(4500)
await observe(p, account, results)
p.on('pageerror', (e) => report.errors.push(e.message))
const dialog = p.locator('dialog[open]').last()
const btn = (name, scope = p) => scope.getByRole('button', { name, exact: true }).first()
const click = (name, scope) => btn(name, scope).click()
const field = (label) => dialog.getByLabel(label).first()
const text = (s, scope = p) => scope.getByText(s, { exact: true }).first().waitFor()
const post = (path, body) => api(p, path, 'POST', body)
const shot = (name) => p.screenshot({ path: results + 'routine-ui-' + name + '.png' })
async function submit(path, trigger, method = 'POST') {
  const [res] = await Promise.all([
    p.waitForResponse((r) => r.request().method() === method && r.url() === origin + '/api/v1' + path),
    trigger(),
  ])
  const body = await res.json()
  assert.equal(body.code, 'OK', body.message)
  return body.data
}
try {
  await p.goto(origin)
  await p.getByLabel('账号').fill(account)
  await p
    .getByLabel('密码')
    .fill(
      readFileSync(
        new URL('.trellis/.runtime/teams-acceptance/initial/' + account + '.txt', root),
        'utf8',
      ).trim(),
    )
  await click('登录')
  const title = '自动化专用 ' + account
  await p.getByLabel('工作空间名称').fill(title)
  await click('创建工作空间')
  await p.locator('.team-switch summary').filter({ hasText: title }).waitFor()
  const project = (await api(p, '/projects')).find((x) => x.name === title)
  assert.ok(project)
  report.project = project.id
  const base = '/projects/' + project.id
  const endpoint = base + '/routines'
  const actor = await api(p, '/me')
  assert.equal(actor.username, account)
  const admin = fixture().users.owner
  await post(base + '/members', { members: [{ userId: admin, role: 'ADMIN' }] })
  let bot
  try {
    const res = await serviceFetch('/api/v1/agents', 'me', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        projectId: project.id,
        clientKey: 'autocalc',
        name: '自动化核算员',
        personal: false,
        providerCode: 'OPENCODE_ACP',
        model: 'teams-calculator',
        instructions: '仅核算收到的明细',
        autoPostOutput: true,
      }),
    })
    const b = await res.json()
    assert.equal(b.code, 'OK', b.message)
    bot = b.data
  } finally {
    await api(p, base + '/members/' + admin, 'DELETE')
  }
  assert.ok(!(await api(p, base + '/members')).some((m) => m.userId === admin && m.status === 'ACTIVE'))
  const team = await post('/teams', {
    projectId: project.id,
    clientKey: 'autoteam',
    name: '工单核算小队',
    description: '仅验收独立自动化',
  })
  const members = '/teams/' + team.id + '/members'
  await post(members, {
    members: [
      { type: 'AGENT', agentDefinitionId: bot.id, displayName: bot.name, responsibility: '工单核算' },
    ],
  })
  const roster = await api(p, members)
  const agent = roster.find((m) => m.agentDefinitionId === bot.id)
  if (!agent.leader) await post(members + '/' + agent.id + ':setLeader')
  report.team = team.id
  const user = roster.find((m) => m.userId === actor.id)
  const task = await api(
    p,
    '/tasks',
    'POST',
    {
      title: '核对上游工单',
      teamId: team.id,
      acceptanceMode: 'MANUAL',
      businessOwnerMemberId: user.id,
      acceptorMemberId: user.id,
      autoStart: true,
    },
    { 'Idempotency-Key': account + '-upstream' },
  )
  log('独立账号创建工作空间、绑定核算小队，管理员仅创建专用 Bot 后退出空间')
  await p.goto(origin + '/#/routines')
  await p.reload()
  const open = async () => {
    await click('新建自动化')
    await dialog.waitFor()
  }
  const choose = async (label, value) => {
    const select = field(label)
    const options = await select.locator('option').evaluateAll((rows) => rows.map((r) => [r.value, r.label]))
    const wanted = options.findIndex(([id, title]) => id === value || title === value)
    assert.ok(wanted >= 0, label)
    await select.selectOption(options[wanted][0])
    assert.equal(await select.inputValue(), options[wanted][0])
    // Playwright selectOption generates a DOM change, separate from the trusted-event observer.
    const selected = await select.evaluate((el) => ({
      id: el.closest('[data-audit]')?.dataset.audit,
      label: el.selectedOptions[0].label,
      value: el.value,
    }))
    assert.equal(selected.label, options[wanted][1])
    report.selections ??= []
    report.selections.push({ field: label, ...selected })
  }
  const fill = async (label, value) => field(label).fill(value)
  const rules = () => api(p, endpoint)
  const name = '复核异常工单 ' + account
  const goal = '请核查超过阈值的退货记录'
  await open()
  await click('试运行', dialog)
  await text('请填写自动化名称和交付目标。', dialog)
  await dialog.getByPlaceholder('每周用户反馈简报').fill(name)
  await fill('交付目标', goal)
  await choose('执行者', team.name)
  await choose('触发后', '只记录')
  const preview = async (trigger) => {
    const data = await submit(endpoint + '/preview', () => click('试运行', dialog))
    assert.equal(data.trigger, trigger)
    assert.equal(data.teamId, team.id)
    assert.equal(data.agentMemberId, agent.id)
    await text('配置预览', dialog)
    return data
  }
  await choose('触发方式', '定时')
  await choose('频率', '每周一')
  await fill('时间', '10:15')
  await choose('时区', 'Europe/London')
  const timed = await preview('定时')
  assert.equal(
    new Intl.DateTimeFormat('en-GB', {
      timeZone: 'Europe/London',
      hour: '2-digit',
      minute: '2-digit',
    }).format(new Date(timed.nextAt)),
    '10:15',
  )
  log('空白试运行被拦截，切换定时、频率、时间和伦敦时区并回读服务计算结果')
  await choose('触发方式', '手动')
  await preview('手动')
  for (const trigger of ['事件', '条件']) {
    await choose('触发方式', trigger)
    await fill('匹配条件', trigger === '事件' ? '退货已入账' : '批次确认完成')
    await preview(trigger)
  }
  await choose('触发方式', '依赖')
  await choose('上游任务', task.id)
  await choose('触发后', '续办已有任务')
  await choose('继续哪项任务', task.title)
  await preview('依赖')
  await choose('触发后', '创建独立任务')
  await preview('依赖')
  assert.equal((await rules()).length, 0)
  assert.equal((await api(p, '/tasks?teamId=' + team.id)).length, 1)
  log('手动、事件、条件与任务依赖试运行通过，选择续办及独立任务均未新增规则或任务')
  await choose('触发方式', '指标')
  await fill('匹配条件', '数量过多')
  await click('试运行', dialog)
  await text('请填写指标名称、比较符号和阈值，例如“反馈数量 >= 20”。', dialog)
  await fill('匹配条件', '退货数 >= 10')
  await choose('触发后', '只提醒我')
  await fill('引用来源', '退货登记单')
  await choose('授权上限', 'A1')
  await fill('单次预算', '8')
  await dialog.locator('summary').filter({ hasText: '运行冲突、失败与通知' }).click()
  for (const [label, options] of [
    ['任务重叠时', ['允许并行', '跳过', '排队']],
    ['错过定时触发', ['全部补跑', '跳过', '仅补跑最近一次']],
    ['通知创建者', ['仅预算异常', '仅异常与待决策', '每次结束']],
  ])
    for (const value of options) await choose(label, value)
  await fill('失败后重试次数', '6')
  await click('试运行', dialog)
  await text('重试次数请填 0 到 5 的整数，冷却时间请填 0 到 1440 的整数。', dialog)
  await fill('失败后重试次数', '2')
  await fill('冷却时间', '15')
  await preview('指标')
  await shot('preview')
  log('指标格式和重试上限校验，三种冲突、错过任务和通知策略可切换，配置预览成功')
  const draft = await submit(endpoint, () => click('保存草稿', dialog))
  assert.equal(draft.status, '草稿')
  assert.deepEqual(
    [
      draft.spec.overlap,
      draft.spec.missed,
      draft.spec.notification,
      draft.spec.retry,
      draft.spec.cooldown,
      draft.spec.budget,
      draft.spec.auth,
    ],
    ['排队', '仅补跑最近一次', '每次结束', 2, 15, 8, 'A1'],
  )
  const path = endpoint + '/' + draft.id
  const read = async () => (await rules()).find((r) => r.rule.id === draft.id)
  await click('编辑')
  await dialog.getByPlaceholder('每周用户反馈简报').fill('取消本次修改')
  await click('取消', dialog)
  assert.equal((await read()).rule.spec.title, name)
  log('保存草稿后服务端配置一致，编辑取消未覆盖已保存内容')
  const change = async (button, confirm, status) => {
    await click(button)
    const rule = await submit(path + '/status', () => click(confirm, dialog))
    assert.equal(rule.status, status)
  }
  await change('授权并启用', '启用', '已启用')
  await click('触发事件')
  await text('请填写事件编号。')
  await p.getByLabel('事件编号').fill(account + '-E1')
  await click('触发事件')
  await text('请填写本次指标值。')
  await p.getByLabel('本次指标值').fill('10')
  const fire = () => submit(path + '/runs', () => click('触发事件'))
  const first = await fire()
  await text('运行凭据已保存。')
  const again = await fire()
  assert.equal(again.id, first.id)
  assert.equal(again.duplicate, true)
  await text('同一事件已处理，沿用原运行凭据。')
  assert.equal((await read()).runs.length, 1)
  await p.locator('.rs-run-row').first().click()
  await text('已生成站内提醒。')
  await shot('receipt')
  log('启用后事件编号和本次指标值必填，边界值触发，重复编号共用运行记录')
  await click('通知')
  await click('其他动态', dialog)
  await text(goal, dialog)
  await shot('notice')
  await p.keyboard.press('Escape')
  log('通知中心的其他动态显示同一规则的提醒内容')
  await change('暂停', '暂停', '已暂停')
  await change('重新启用', '启用', '已启用')
  await submit(endpoint, () => click('刷新运行记录'), 'GET')
  await click('编辑')
  await choose('触发方式', '手动')
  await choose('触发后', '创建独立任务')
  await fill('交付目标', '按工单核对退货率\n门店,有效订单,退货单\n西城,250,10')
  const updated = await submit(path, () => click('保存草稿', dialog), 'PUT')
  assert.equal(updated.status, '草稿')
  assert.equal(updated.spec.action, '创建独立任务')
  assert.equal(updated.spec.trigger, '手动')
  assert.ok(updated.version > draft.version)
  await change('授权并启用', '启用', '已启用')
  const running = await submit(path + '/runs', () => click('立即运行'))
  const entry = p.locator('.rs-run-row').filter({ hasText: '手动运行' }).first()
  await entry.click()
  const active = (await read()).runs.find((x) => x.id === running.id)
  assert.equal(active.status, '执行中')
  assert.ok(active.taskId)
  assert.equal((await api(p, '/tasks/' + active.taskId)).teamId, team.id)
  await shot('running')
  log('编辑已启用规则时恢复草稿，重新授权并立即运行后创建真实独立任务')
  await click('取消运行')
  await click('取消', dialog)
  assert.equal((await read()).runs.find((x) => x.id === running.id).status, '执行中')
  await click('取消运行')
  await submit(path + '/runs', () => click('取消运行', dialog))
  assert.equal((await read()).runs.find((x) => x.id === running.id).status, '已取消')
  assert.equal((await api(p, '/tasks/' + active.taskId)).status, 'CANCELLED')
  await entry.filter({ hasText: '已取消' }).waitFor()
  await shot('cancelled')
  report.executions = {
    metric: first.id,
    duplicate: again.id,
    manual: running.id,
    cancelledTask: active.taskId,
    rule: draft.id,
  }
  log('取消运行先撤回确认，再确认取消，运行凭据和独立任务状态均已取消')
  await change('归档自动化', '归档', '已归档')
  assert.equal((await read()).rule.status, '已归档')
  log('暂停、重新启用、刷新与归档在服务端生效')
  assert.deepEqual(report.errors, [])
  report.pass = true
} catch (error) {
  report.failure = error.message.slice(0, 550)
  await shot('failure')
  throw error
} finally {
  report.finished = new Date().toISOString()
  save()
  await browser.close()
}
