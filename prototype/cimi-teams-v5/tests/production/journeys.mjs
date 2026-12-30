import assert from 'node:assert/strict'
import { readFile, writeFile } from 'node:fs/promises'
import { launch } from '../browser.mjs'
import { origin, results, api } from './session.mjs'
import { observe } from './observe.mjs'

assert.equal(origin, 'https://127.0.0.1:5444')
const { account, pass } = JSON.parse(await readFile(results + 'navigation.json', 'utf8'))
assert.ok(pass && /^nav[a-z0-9]+$/.test(account))
const report = { account, checks: [], errors: [], pass: false }
const browser = await launch()
const log = (name) => {
  report.checks.push(name)
  console.log('PASS', name)
}
const page = await browser.newPage({ ignoreHTTPSErrors: true, viewport: { width: 1366, height: 768 } })
page.setDefaultTimeout(3500)
const btn = (label, root = page.locator('main')) =>
  root.getByRole('button', { name: label, exact: true }).first()
const go = async (route) => {
  await page.goto(origin + '/#/' + route)
  await page.waitForURL(origin + '/#/' + route)
  await page.locator('main').waitFor()
}
const select = async (label) => {
  const b = btn(label)
  await b.click()
  assert.equal(await b.getAttribute('aria-pressed'), 'true', label)
  log(label + ' · ' + page.url().split('#/')[1])
}
const type = async (label) => {
  const field = page.getByPlaceholder(label, { exact: true })
  await field.fill('寻找归档的轮班手册')
  await field.press('Tab')
  assert.equal(await field.inputValue(), '寻找归档的轮班手册')
  await field.clear()
  await field.press('Tab')
  assert.equal(await field.inputValue(), '')
  log(label + '输入、失焦和清除')
}
const option = async (label) => {
  const field = page.getByLabel(label, { exact: true }).first()
  const choices = await field.locator('option').allTextContents()
  assert.ok(choices.length > 1, label)
  for (const i of [choices.length - 1, 0]) {
    await field.selectOption({ index: i })
    assert.equal(await field.evaluate((s) => s.selectedIndex), i)
  }
  log(label + '切换和还原')
}
try {
  await observe(page, account, results)
  page.on('pageerror', (e) => report.errors.push(e.message))
  await page.goto(origin)
  await page.getByLabel('账号').fill(account)
  const file = new URL(
    '../../../../.trellis/.runtime/teams-acceptance/initial/' + account + '.txt',
    import.meta.url,
  )
  await page.getByLabel('密码').fill((await readFile(file, 'utf8')).trim())
  await page.getByRole('button', { name: '登录', exact: true }).click()
  await page.locator('.team-switch summary').filter({ hasText: account }).waitFor()
  const before = await api(page, '/projects')
  assert.equal(before.length, 1)
  for (const r of ['bots', 'teams']) {
    await go(r)
    await select('列表视图')
    await select('卡片视图')
    await type(r === 'bots' ? '搜索名称、职责或技能' : '搜索团队名称或用途')
    for (const tab of (r === 'bots'
      ? ['收藏', 'Agent Hub', '草稿']
      : ['已加入', '收藏', '临时团队', '可用服务']
    ).concat(['模板', '已停用', '全部']))
      await select(tab)
    await btn('查看全部').click()
    assert.equal(await btn('全部').getAttribute('aria-pressed'), 'true')
  }
  await go('tasks')
  await type('搜索任务、成员、关联对象')
  for (const label of ['看板', '列表', '进行中', '需我处理', '已结束', '已归档', '全部']) await select(label)
  await option('参与范围')
  await btn('筛选').click()
  await btn('清空筛选').waitFor()
  await option('负责人')
  await btn('清空筛选').click()
  await page.getByText('没有匹配的任务', { exact: true }).waitFor()
  log('高级筛选清除后保留空状态')
  await btn('创建任务').click()
  await page.getByText('请先选择一位专家', { exact: true }).waitFor()
  await btn('前往 Bot 目录', page).click()
  await page.waitForURL(origin + '/#/bots')
  log('无执行者时引导补充 Bot')
  await go('attention')
  for (const tab of ['稍后提醒', '已处理', '全部']) await select(tab)
  await page.getByText('当前没有待处理事项', { exact: true }).waitFor()
  await go('routines')
  for (const tab of ['草稿', '已启用', '已暂停', '已归档', '全部']) await select(tab)
  await type('搜索自动化')
  await btn('新建自动化').click()
  const dialog = page.locator('dialog[open]').last()
  await dialog.locator('summary').first().click()
  await dialog.getByPlaceholder('每周用户反馈简报').fill('只检查取消')
  await btn('取消', dialog).click()
  await dialog.waitFor({ state: 'hidden' })
  assert.deepEqual(await api(page, '/projects/' + before[0].id + '/routines'), [])
  log('新建自动化取消后服务端仍然为空')
  await go('artifacts')
  for (const tab of ['全部版本', '待复核', '待验收', '已验收', '已驳回', '已撤回', '最新版本'])
    await select(tab)
  await option('成果分组')
  await btn('卡片').click()
  await btn('列表').click()
  await btn('已收藏').click()
  assert.match(await btn('已收藏').getAttribute('class'), /primary/)
  await btn('已收藏').click()
  await type('搜索成果、作者')
  await page.getByText('暂无对应成果', { exact: true }).waitFor()
  log('成果列表和卡片、收藏筛选与空状态')
  await go('workspaces')
  for (const tab of ['组织共享', '已归档', '我的工作空间']) await select(tab)
  await type('搜索工作空间')
  await btn('复制工作空间').click()
  await dialog.getByPlaceholder('例如，增长实验室').fill('应取消复制')
  await btn('取消', dialog).click()
  await btn('放弃修改', dialog).waitFor()
  await btn('取消', dialog).click()
  assert.equal(await dialog.getByPlaceholder('例如，增长实验室').inputValue(), '应取消复制')
  await btn('取消', dialog).click()
  await btn('放弃修改', dialog).click()
  await dialog.waitFor({ state: 'hidden' })
  await go('settings')
  await btn('编辑设置').click()
  await dialog.getByLabel('工作空间名称', { exact: true }).fill('不保存的名字')
  await btn('取消', dialog).click()
  await btn('放弃修改', dialog).click()
  await dialog.waitFor({ state: 'hidden' })
  await page.reload()
  await page.locator('.team-switch summary').filter({ hasText: account }).waitFor()
  assert.deepEqual(
    (await api(page, '/projects')).map((x) => [x.id, x.name]),
    before.map((x) => [x.id, x.name]),
  )
  log('复制和改名取消，重载后服务端仍为原空间')
  await go('assets')
  await type('搜索名称、来源或内容')
  await btn('新增资源').click()
  await btn('取消', page).click()
  await btn('新增资源').waitFor()
  await btn('文件').click()
  await type('搜索文件或目录')
  await btn('团队记忆').click()
  await btn('可复用能力').click()
  await btn('全部资源').click()
  await btn('新增资源').waitFor()
  assert.deepEqual(await api(page, '/projects/' + before[0].id + '/library'), [])
  log('资源各分类、搜索及取消发布均不写入资料')
  await page.screenshot({ path: results + 'journeys-empty.png' })
  assert.deepEqual(report.errors, [])
  report.pass = true
} finally {
  await writeFile(results + 'journeys.json', JSON.stringify(report, null, 2))
  await browser.close()
}
