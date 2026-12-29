import assert from 'node:assert/strict'
import { createHash } from 'node:crypto'
import { chromium } from 'playwright-core'
import { mkdirSync, writeFileSync, readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
process.chdir(fileURLToPath(new URL('.', import.meta.url)))
mkdirSync('shots', { recursive: true })
const b = await chromium.launch({ channel: process.env.CHANNEL || 'msedge', headless: true })
const url = new URL('../Cimi-Teams-V4.html', import.meta.url).href
const key = 'cimi.teams.v4.demo.20261226'
const errors = [],
  results = []
let p, last
const sleep = (n = 120) => p.waitForTimeout(n)
async function fresh(width = 1440, height = 900) {
  if (p) await p.close()
  p = await b.newPage({ viewport: { width, height }, locale: 'zh-CN', offline: true })
  p.setDefaultTimeout(2600)
  p.on('pageerror', (e) => {
    errors.push(e.message)
    console.error(e.message, e.stack.slice(0, 240))
  })
  p.on('console', (m) => {
    if (m.type() === 'error') errors.push(m.text())
  })
  p.on('request', (r) => {
    if (/^https?:/.test(r.url())) errors.push('联网请求 ' + r.url())
  })
  await p.goto(url)
  await p.locator('.main').waitFor()
}
const route = async (path) => {
  await p.evaluate((hash) => (location.hash = hash), path)
  await sleep(90)
  await p.locator('.stage>*').first().waitFor()
}
const state = () => p.evaluate((k) => JSON.parse(localStorage.getItem(k)), key)
const team = async () => {
  const d = await state()
  return d.teams.find((x) => x.id === d.team)
}
const shot = async (n) => {
  await sleep(130)
  await p.screenshot({ path: 'shots/' + n + '.png', animations: 'disabled' })
}
const loc = (s) => p.locator(s)
const cmd = (name, sel = 'body') => loc(sel).getByRole('button', { name, exact: true }).first()
const click = async (name, sel) => {
  last = name
  await cmd(name, sel).click()
}
const text = (name, sel = 'body') => loc(sel).getByText(name, { exact: true }).first()
const hit = async (name, sel) => {
  last = name
  await text(name, sel).click()
}
const field = (label) => loc('.dock').getByLabel(label, { exact: true }).first()
const fill = (label, v) => field(label).fill(v)
const choose = (label, v) => field(label).selectOption({ label: v })
const close = () => click('收起面板')
const send = async (v) => {
  if (v) await loc('.prompt textarea').fill(v)
  await click('发送')
  await sleep(850)
}
const menu = async (n) => {
  last = n
  await p.getByRole('menuitem', { name: n, exact: true }).click()
}
const ok = (msg) => {
  assert.deepEqual(errors, [])
  console.log('PASS ' + msg)
  results.push(msg)
}
const layout = async () => {
  const bad = await p.evaluate(() =>
    [
      ...document.querySelectorAll(
        'body,.bar,.sidebar,.page,.start,.dock,.dockbody,.stage,.chatline,.composebar,.main,.contextSide,.feed,.pagehead,.prompt,.taskBar,.graphTab,.threadTree',
      ),
    ]
      .filter((x) => x.clientWidth > 0 && x.scrollWidth > x.clientWidth + 3)
      .map((x) => x.className + ' ' + x.clientWidth + ' / ' + x.scrollWidth),
  )
  assert.deepEqual(bad, [], p.url() + ' ' + bad)
}
async function smoke() {
  await fresh()
  await shot('home')
  assert.equal(await loc('nav.scroll').evaluate((e) => e.scrollHeight - e.clientHeight), 0)
  for (const path of [
    'teams',
    'overview',
    'bots',
    'chat/pm',
    'rooms',
    'chat/studio',
    'tasks',
    'routines',
    'inbox',
    'assets',
    'arts',
    'guide',
    ...['personal', 'members', 'policy', 'services', 'tests', 'env', 'evolve', 'audit', 'stats'].map(
      (x) => 'admin/' + x,
    ),
  ]) {
    await route(path)
    await layout()
  }
  await route('chat/studio')
  await send('大家觉得工作台改版怎么样？')
  await shot('room')
  await route('tasks')
  await hit('支付链路重构')
  await layout()
  await shot('task')
  await send('@开发工程师，进度怎么样了？')
  await shot('task-chat')
  await route('tasks')
  await click('看板')
  await shot('board')
  await route('chat/studio')
  await click('成果', '.contextSide')
  await hit('工作台交互方案', '.contextSide')
  await loc('.prompt textarea').fill('能再补充一下失败恢复的方案吗？')
  await layout()
  await shot('preview')
  await close()
  await fresh(390, 844)
  await layout()
  await shot('mobile')
  for (const path of [
    'chat/dev',
    'tasks',
    'admin/policy',
    'guide',
    'rooms',
    'overview',
    'assets',
    'arts',
    'inbox',
  ]) {
    await route(path)
    await layout()
  }
  await route('chat/dev')
  await click('发起任务', '.stage')
  await layout()
  await shot('check-form')
  await fresh(1280, 720)
  await layout()
  await shot('check-small')
  await route('chat/dev')
  await layout()
  await shot('check-dev')
  ok('主页面导航、桌面及手机布局、禁网加载')
}
async function scenarioA() {
  await fresh()
  await click('找专家')
  await send()
  await click('开始对话', '.inlinecard')
  await click('新建会话')
  await loc('.prompt input[type=file]').setInputFiles({
    name: '订单示例.txt',
    mimeType: 'text/plain',
    buffer: Buffer.from('示例数据，不包含原始信息'),
  })
  await click('引用上下文')
  await click('引用', '.dock')
  await click('应用引用')
  await send('索引设计怎么做？')
  assert.equal((await team()).files.length, 1)
  const privateRoute = p.url().split('#')[1]
  await loc('.msgtools').last().getByTitle('分享所选消息').click()
  await fill('分享内容', '仅分享查询计划建议')
  await click('确认分享')
  await text('仅分享查询计划建议', '.feed').waitFor()
  assert(!(await loc('.feed').getByText('索引设计怎么做？').count()))
  await click('切换演示身份')
  await menu('陈宇 / 管理员')
  await route(privateRoute)
  await text('访问受限').waitFor()
  await route('assets')
  assert(!(await loc('.main').getByText('订单示例.txt').count()))
  ok('A 专家推荐、附件与引用、选择性分享、私聊与文件隔离')
}
async function scenarioB() {
  await fresh()
  await click('组建专家团')
  await send()
  await click('组建小队', '.inlinecard')
  await fill('名称', '产品方案圆桌')
  await click('成员与职责')
  assert((await field('协调人（可选）').locator('option').count()) >= 5)
  await click('预览配置')
  await click('确认创建')
  await send('讨论一下新工作台')
  await click('确认结论并发布')
  await click('确认发布')
  await text('成果预览 · v1').waitFor()
  await close()
  await click('新建专题讨论')
  assert.equal(await loc('.message').count(), 0)
  await loc('.prompt textarea').fill('保留我的草稿')
  await p.reload()
  assert.equal(await loc('.prompt textarea').inputValue(), '保留我的草稿')
  assert((await team()).rooms.some((x) => x.name === '产品方案圆桌'))
  ok('B 生成可编辑小队、圆桌讨论、发布方案、新会话与草稿恢复')
}
async function scenarioC() {
  await fresh()
  await route('chat/dev')
  await send('先讨论结算重构范围')
  await click('发起任务', '.stage')
  await fill('任务目标', '结算重构验收')
  await choose('工作模式', '自治')
  assert.equal(await field('协作策略').inputValue(), 'p7')
  await click('下一步')
  await fill('工作对象（可选）', 'cimi/test')
  await click('下一步')
  await click('确认创建任务')
  await click('推进一步')
  await click('暂停')
  await click('恢复执行')
  await click('添加工作')
  await fill('工作内容', '核对范围')
  await click('我来认领')
  await click('保存分工')
  await loc('.dock').waitFor({ state: 'hidden' })
  await loc('.node').filter({ hasText: '实现代码变更' }).click()
  await hit('运行独立测试', '.dock')
  await click('保存分工')
  assert.match(await loc('.toast').innerText(), /循环/)
  await close()
  await click('模拟执行')
  await click('查看验证与验收')
  await click('提交验证证据')
  assert.match(await loc('.toast').innerText(), /证据/)
  await field('模拟检查正常和异常路径').check()
  await click('提交验证证据')
  await fill('返工原因', '缺少超时检查')
  await click('驳回返工')
  assert.equal((await team()).tasks[0].state, '返工中')
  assert.equal((await team()).tasks[0].nodes[2].state, '已完成')
  await click('模拟执行')
  await click('查看验证与验收')
  await fill('验证记录', '重试超时用例通过')
  await click('提交验证证据')
  await click('独立复核通过')
  await sleep(2700)
  await shot('review')
  await click('验收 v2')
  await click('管理发布')
  await click('发布成果')
  assert.equal((await team()).tasks[0].state, '已完成')
  assert((await team()).arts[0].published)
  assert.equal((await team()).tasks.find((t) => t.name === '支付链路重构').state, '执行中')
  await click('复用')
  assert.match(await field('任务目标').inputValue(), /结算重构/)
  ok('C 讨论转自治任务、并行、环依赖拒绝、返工、v2 复核验收与复用')
}
async function scenarioD() {
  await fresh()
  await route('inbox')
  await hit('批准读取脱敏字段')
  await click('拒绝')
  await route('tasks')
  await hit('供应商接入评审')
  await click('恢复执行')
  await click('处理授权')
  await click('批准')
  assert.equal((await team()).tasks.find((x) => x.secret).state, '执行中')
  await click('运行与权限', '.stage')
  await click('撤回授权')
  assert.equal((await team()).tasks.find((x) => x.secret).state, '已阻塞')
  const hash = p.url().split('#')[1]
  await click('切换演示身份')
  await menu('陈宇 / 管理员')
  await route(hash)
  await text('访问受限').waitFor()
  await click('全局搜索')
  await loc('.dock input').first().fill('供应商接入')
  assert(!(await text('供应商接入评审', '.dock').count()))
  await close()
  await route('admin/members')
  await text('机密任务 · 正文受限').waitFor()
  ok('D 拒绝、重新申请、批准、撤权、机密任务与管理员隔离')
}
async function scenarioE() {
  await fresh()
  await route('routines/weekly')
  await click('模拟触发')
  await close()
  await click('重复触发')
  assert.match(await loc('.toast').innerText(), /未重复/)
  assert.equal((await team()).runs.length, 1)
  await click('模拟失败')
  await click('重试运行')
  await close()
  assert.equal((await team()).runs.length, 3)
  await click('暂停计划')
  await click('启用计划')
  await click('试运行')
  assert.equal((await team()).runs[0].state, '已通过')
  ok('E 运行历史、去重、失败重试、并发跳过、试运行与启停')
}
async function scenarioF() {
  await fresh()
  await route('admin/services')
  await click('模拟调用')
  await click('发起调用')
  assert.equal((await team()).calls[0].state, '已回传')
  await close()
  await click('模拟调用')
  await choose('调用类型', '复杂分析')
  await click('发起调用')
  await hit('本周用户反馈趋势', '.dock')
  await click('运行与权限', '.stage')
  await click('跨团队委托')
  await click('确认委托')
  await click('模拟循环委托')
  assert.match(await loc('.toast').innerText(), /已拒绝/)
  await click('模拟子委托失败')
  assert.equal((await team()).tasks[0].state, '已阻塞')
  await click('更换方案')
  await click('确认委托')
  await click('模拟返回')
  assert.equal((await team()).tasks[0].state, '执行中')
  ok('F 简单与复杂调用、跨团队委托、循环拒绝、子任务失败与恢复')
}
async function scenarioG() {
  await fresh()
  await route('admin/env')
  await click('模拟上线')
  await hit('本地构建检查')
  assert.equal((await team()).tasks.find((x) => x.name === '本地构建检查').state, '执行中')
  await click('运行与权限', '.stage')
  await fill('等待事件名称', '构建成功')
  await click('开始等待')
  await loc('input[placeholder*="等待事件"]').fill('错误事件')
  await click('发送模拟事件')
  assert.match(await loc('.toast').innerText(), /继续等待/)
  await click('模拟条件满足')
  await click('推进一步')
  await route('admin/env')
  await click('模拟离线')
  assert.equal((await team()).tasks.find((x) => x.name === '本地构建检查').state, '等待中')
  ok('G 本地离线与恢复、等待事件匹配和错误事件拦截')
}
async function scenarioH() {
  await fresh()
  await route('admin/evolve')
  await hit('补齐空态与失败恢复检查')
  await choose('评测用例', '失败用例')
  await click('模拟评测')
  assert.equal((await team()).proposals[0].state, '评测失败')
  await choose('评测用例', '证据完整性')
  await click('模拟评测')
  await click('批准并发布')
  assert.equal((await team()).assets[2].v, 2)
  await hit('补齐空态与失败恢复检查')
  await click('回滚版本')
  assert.equal((await team()).assets[2].v, 3)
  await route('admin/tests')
  await click('新建隔离评测')
  await click('运行模拟评测')
  await click('隔离重跑')
  await click('运行模拟评测')
  assert.equal((await team()).tests.length, 2)
  ok('H 能力改进、评测失败与通过、审批、版本回滚、隔离重跑')
}
async function creation() {
  await fresh()
  await click('切换团队')
  await menu('创建团队')
  await fill('名称', '研究工作室')
  await choose('Main Bot', 'Main Bot')
  await click('成员与角色')
  await loc('.dock input[type=search]').fill('周岚')
  await click('添加', '.dock')
  await click('预览配置')
  await click('确认创建')
  await text('研究工作室', '.sidebar').waitFor()
  assert.equal((await team()).tasks.length, 0)
  assert.equal((await team()).main, 'main')
  await click('创建 Bot')
  await send()
  await click('创建 Bot', '.inlinecard')
  await fill('名称', '行业研究员')
  await click('预览配置')
  await click('确认创建')
  await send('帮我整理行业事件')
  await click('新建 Room')
  await fill('名称', '联合研究')
  await click('成员与职责')
  await click('行业研究员', '.pick')
  await click('周岚', '.pick')
  await click('预览配置')
  await click('确认创建')
  assert.equal((await team()).rooms[0].members.length, 3)
  await send('启动本周研究讨论')
  await click('发起任务', '.stage')
  await fill('任务目标', '联合研究任务')
  await choose('启动方式', '先讨论')
  await click('确认', '.dock .tabs')
  await click('确认创建任务')
  await click('开始执行')
  await click('模拟执行')
  await click('查看验证与验收')
  await fill('验证记录', '已核验')
  await click('提交验证证据')
  await click('独立复核通过')
  await click('验收 v1')
  assert.equal((await team()).tasks[0].state, '已完成')
  await click('切换团队')
  await menu('业务分析与运营团队')
  await text('工作概览', '.sidebar').waitFor()
  assert.equal((await team()).main, '')
  assert(!(await text('联合研究任务').count()))
  await route('guide')
  await click('重置演示数据')
  await click('重置演示')
  assert.equal((await state()).teams.length, 2)
  ok('从空白团队到指定主 Bot、创建专家和小队、先讨论、交付与重置')
}
async function more() {
  await fresh()
  await click('我的反馈')
  await loc('.dock textarea').fill('若是待办，请在消息里说明。')
  await click('保存反馈')
  await close()
  assert.equal((await state()).notes.length, 1)
  await click('新建会话')
  await loc('.prompt textarea').fill('查询本周进度')
  await click('发送')
  await click('停止响应')
  await click('继续响应')
  await sleep(850)
  await text('全部协作任务').waitFor()
  await route('admin/policy')
  await click('新建策略')
  await fill('用一句话定义策略', '分阶段检查')
  await click('生成候选')
  await click('预览策略')
  await click('发布策略')
  assert.equal((await team()).policies[0].style, 5)
  await route('tasks/goals')
  await click('新建目标')
  await fill('名称', '新目标')
  await fill('指标', '提交两份总结')
  await click('保存目标')
  await route('assets')
  await click('添加资产')
  await fill('名称', '复核规则')
  await fill('内容', '核查验收指标')
  await click('确认发布')
  await hit('复核规则')
  await click('编辑新版本')
  await fill('内容', '增加交叉验证')
  await click('确认发布')
  assert.equal((await team()).assets[0].v, 2)
  await route('chat/dev')
  await click('文件', '.contextSide')
  await click('新建过程文件')
  await fill('文件名', '草案')
  await fill('正文', '演示资料')
  await choose('权限', '指定人员')
  await click('保存文件')
  await hit('草案', '.contextSide')
  await text('演示资料', '.dock').waitFor()
  await close()
  await click('切换演示身份')
  await menu('白露 / 观察者')
  await route('chat/dev')
  await click('文件', '.contextSide')
  assert(!(await text('草案', '.contextSide').count()))
  await route('tasks')
  assert(!(await cmd('发起任务').count()))
  ok('停止与继续、策略、目标、资产版本、指定文件与只读身份')
}
async function conversations() {
  await fresh()
  await route('chat/dev')
  await text('公共讨论', '.chatline').waitFor()
  await shot('public')
  await send('小队现在有哪些任务进展？')
  assert.equal(await loc('.inlinecard').last().getByText('支付链路重构', { exact: true }).count(), 1)
  assert.equal(await text('工作台交互方案', '.feed').count(), 0)
  const message = '请完成结算对账报告'
  await send(message)
  await click('发起任务', '.inlinecard')
  await fill('任务目标', '本月对账')
  await choose('启动方式', '先讨论')
  await click('确认', '.dock .tabs')
  await click('确认创建任务')
  const t = (await team()).tasks[0]
  const id = t.id
  const pub = (await team()).sessions.filter((x) => x.agent === 'dev' && x.kind === 'public')
  assert.equal(pub.length, 1)
  assert.equal(t.origin, pub[0].id)
  assert.equal(pub[0].msgs.filter((m) => m.card === 'taskLink' && m.data === id).length, 1)
  assert.equal(t.nodes.length, 0)
  assert.equal(await loc('.node').count(), 0)
  assert(!(await loc('.feed').getByText('小队现在有哪些').count()))
  await send('先确认财务核对口径')
  await click('开始执行')
  assert.equal(await loc('.stage .flow').count(), 0)
  assert.equal(await loc('.contextSide .node').count(), 4)
  await send('请问当前的进度？')
  assert.match(await loc('.feed').innerText(), /完成 0 \/ 4 项/)
  await click('推进一步')
  await loc('.prompt input[type=file]').setInputFiles({
    name: '对账材料.txt',
    mimeType: 'text/plain',
    buffer: Buffer.from('仅本任务可见'),
  })
  await send('@开发工程师 进度如何？')
  assert.equal(await loc('.message .meta b').last().innerText(), '开发工程师')
  assert.equal((await team()).files[0].task, t.id)
  await loc('.prompt textarea').fill('任务草稿 A')
  await click('展开面板')
  await layout()
  await sleep(2200)
  await shot('expanded')
  await click('还原面板')
  await click('收起详情')
  await click('打开任务图')
  assert.equal(await loc('.prompt textarea').inputValue(), '任务草稿 A')
  await hit('支付链路重构', '.threadTree')
  await loc('.prompt textarea').fill('任务草稿 B')
  assert(!(await loc('.feed').getByText('财务核对口径').count()))
  await click('文件', '.contextSide')
  assert.equal(await text('对账材料.txt', '.contextSide').count(), 0)
  await click('返回公共讨论')
  await loc('.prompt textarea').fill('公共讨论草稿')
  assert.equal(await loc('.feed').getByText('先确认财务核对口径').count(), 0)
  await hit('本月对账', '.feed')
  assert.equal(p.url().split('#')[1], 'task/' + id)
  assert.equal(await loc('.prompt textarea').inputValue(), '任务草稿 A')
  await click('公共讨论', '.threadTree')
  assert.equal(await loc('.prompt textarea').inputValue(), '公共讨论草稿')
  await hit('本月对账', '.threadTree')
  await p.reload()
  assert.equal(await loc('.prompt textarea').inputValue(), '任务草稿 A')
  await route('tasks')
  await hit('本月对账', '.stage')
  assert.equal(p.url().split('#')[1], 'task/' + id)
  await text('先确认财务核对口径', '.feed').waitFor()
  assert.equal((await team()).tasks.filter((x) => x.session.id === t.session.id).length, 1)
  await send('补充要求，增加对账时间')
  await click('查看并确认变更')
  await click('保存变更')
  assert.match((await team()).tasks[0].scope, /增加对账时间/)
  await click('返回公共讨论')
  await click('会话历史')
  assert.equal(
    await loc('.dock .row')
      .filter({ hasText: '公共讨论' })
      .locator('button[aria-label="更多操作"]')
      .count(),
    0,
  )
  await close()
  await click('新建专题讨论')
  await send('专题里的独立内容')
  await click('发起任务', '.stage')
  await fill('任务目标', '专题创建的任务')
  await click('确认', '.dock .tabs')
  await click('确认创建任务')
  await click('回到来源会话')
  await text('专题里的独立内容', '.feed').waitFor()
  await click('公共讨论', '.threadTree')
  assert.equal(await text('专题里的独立内容', '.feed').count(), 0)
  assert.equal((await team()).sessions.filter((s) => s.agent === 'dev' && s.kind === 'public').length, 1)
  ok('一队一公共讨论，专题与群卡回链，任务独立聊天、分工、附件、草稿、@ 和进度')
}
async function migration() {
  await fresh()
  await route('chat/dev')
  await loc('.prompt textarea').fill('旧版会话草稿')
  const old = await state()
  const current = old.teams.find((x) => x.id === old.team)
  const oldSession = current.sessions.find((s) => s.agent === 'dev')
  delete oldSession.kind
  oldSession.name = '旧接口重构讨论'
  oldSession.msgs.push({ id: 'legacyMsg', from: 'lin', body: '旧消息', time: '10:03' })
  const task = current.tasks.find((t) => t.name === '支付链路重构')
  delete task.session
  task.notes = [{ id: 'note1', by: 'zhou', text: '旧版任务留言' }]
  old.notes.push({ user: 'lin', team: 'product', context: '产品测试', body: '旧版反馈', id: 'n' })
  await p.evaluate(([k, d]) => localStorage.setItem(k, JSON.stringify(d)), [key, old])
  await p.reload()
  await text('公共讨论', '.chatline').waitFor()
  assert.equal(await text('旧消息', '.feed').count(), 0)
  await hit('旧接口重构讨论', '.threadTree')
  assert.equal(await loc('.prompt textarea').inputValue(), '旧版会话草稿')
  await text('旧消息', '.feed').waitFor()
  await hit('支付链路重构', '.threadTree')
  await text('旧版任务留言', '.feed').waitFor()
  await send('迁移后补充')
  await p.reload()
  await text('迁移后补充', '.feed').waitFor()
  assert.equal(await text('旧版任务留言', '.feed').count(), 1)
  assert.equal((await state()).notes.at(-1).body, '旧版反馈')
  assert.equal((await team()).sessions.filter((x) => x.agent === 'dev' && x.kind === 'public').length, 1)
  ok('旧版命名会话、草稿、留言和反馈保留，重复加载不重复迁入')
}
async function smallIM() {
  for (const [w, h] of [
    [1280, 720],
    [1024, 768],
    [390, 844],
    [360, 760],
  ]) {
    await fresh(w, h)
    await route('chat/dev')
    await click('进入任务会话', '.feed')
    await loc('.taskThread').waitFor()
    await layout()
    if (w === 390) await shot('mobile-task')
    if (w < 1040) await click('打开任务图')
    await loc('.contextSide .node').first().waitFor()
    await layout()
    if (w === 390) await shot('mobile-graph')
    await click('收起详情')
    await loc('.prompt textarea').fill('消息仍可输入')
    assert.equal(await loc('.prompt textarea').inputValue(), '消息仍可输入')
  }
  ok('四种窗口宽度切换任务会话、右侧图和输入区')
}
try {
  const cases = {
    conversations,
    migration,
    smallIM,
    creation,
    more,
    smoke,
    A: scenarioA,
    B: scenarioB,
    C: scenarioC,
    D: scenarioD,
    E: scenarioE,
    F: scenarioF,
    G: scenarioG,
    H: scenarioH,
  }
  for (const [id, fn] of Object.entries(cases))
    if (!process.argv[2] || process.argv[2].split(',').includes(id)) await fn()
  if (!process.argv[2]) {
    const sha = createHash('sha256').update(readFileSync('../Cimi-Teams-V4.html')).digest('hex')
    writeFileSync(
      'TESTS.md',
      [
        '# V4 离线原型回归',
        '',
        '本轮在 ' +
          (process.env.CHANNEL || 'Microsoft Edge') +
          ' ' +
          b.version() +
          ' 使用 Playwright 运行。每组从独立浏览器上下文进入本地 HTML，关闭网络。',
        '',
        '文件 SHA-256 为 `' + sha + '`。',
        '',
        ...results.map((s, i) => i + 1 + '. 通过 · ' + s),
        '',
        '## 检查范围',
        '',
        '桌面及平板窗口为 1440 × 900、1280 × 720 和 1024 × 768，手机窗口为 390 × 844 和 360 × 760。检查选定容器的横向溢出、页面异常、控制台错误与网络请求。任务图、看板、会话和成果预览分别留有[截图](./shots/)。',
        '',
        '执行 `npm run build` 和 `npm test` 可以重新生成本记录。可使用 `node verify.mjs A,C` 单独复测。用例检查原型状态和页面联动，不覆盖全部角色组合、真实系统接入、无障碍合规或生产安全。',
        '',
      ].join('\n'),
    )
  }
} catch (e) {
  console.log('FAIL', last, p.url(), errors)
  console.log((await loc('body').innerText()).slice(-600))
  await shot('check-failure')
  throw e
} finally {
  await b.close()
}
