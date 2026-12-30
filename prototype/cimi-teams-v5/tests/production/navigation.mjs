import assert from 'node:assert/strict'
import { execFileSync } from 'node:child_process'
import { readFile, writeFile } from 'node:fs/promises'
import { fileURLToPath } from 'node:url'
import { launch } from '../browser.mjs'
import { origin, results } from './session.mjs'
import { observe } from './observe.mjs'

assert.equal(origin, 'https://127.0.0.1:5444')
const root = new URL('../../../../', import.meta.url)
const account = 'nav' + Date.now().toString(36)
const provisioning = (mode) =>
  execFileSync(
    fileURLToPath(new URL('scripts/production/account.sh', root)),
    ['acceptance', mode, account, '本机操作验收'],
    { stdio: 'pipe' },
  )
const password = new URL('.trellis/.runtime/teams-acceptance/initial/' + account + '.txt', root)
const report = { account, started: new Date().toISOString(), checks: [], errors: [] }
provisioning('add')
const browser = await launch()
try {
  const p = await browser.newPage({ ignoreHTTPSErrors: true, viewport: { width: 1440, height: 900 } })
  p.setDefaultTimeout(7500)
  await observe(p, account, results)
  p.on('pageerror', (e) => report.errors.push(e.message))
  const button = (name, parent = p) => parent.getByRole('button', { name, exact: true }).first()
  const dialog = p.locator('dialog[open]').last()
  const login = async () => {
    await p.goto(origin + '/')
    await p.getByLabel('账号').fill(account)
    await p.getByLabel('密码').fill((await readFile(password, 'utf8')).trim())
    await p.getByLabel('密码').press('Enter')
    await p.locator('.main-area,.start-workbench').first().waitFor()
  }
  const saved = (section) =>
    p.waitForResponse(
      (r) =>
        r.request().method() === 'PUT' &&
        r.url().includes('/me/workbench/views') &&
        r.ok() &&
        (!section || Object.hasOwn(r.request().postDataJSON(), section)),
    )
  const close = async () => {
    await p.keyboard.press('Escape')
    await dialog.waitFor({ state: 'hidden' })
  }
  await login()
  const title = '轮班核验 ' + account
  await p.getByLabel('工作空间名称').fill('   ')
  assert.ok(await button('创建工作空间').isDisabled())
  await p.getByLabel('工作空间名称').fill(title)
  await button('创建工作空间').click()
  await p.locator('.team-switch summary').filter({ hasText: title }).waitFor()
  report.checks.push('键盘提交登录、空白名拦截、创建首个空间')
  await button('收起导航').click()
  await button('展开导航').click()
  for (const label of ['Bots', 'Teams']) {
    await button('收起' + label).click()
    assert.equal(await button('展开' + label).getAttribute('aria-expanded'), 'false')
    await button('展开' + label).click()
    assert.equal(await button('收起' + label).getAttribute('aria-expanded'), 'true')
  }
  await button('收起工作摘要').click()
  assert.equal(await p.locator('.digest').count(), 0)
  await button('展开工作摘要').click()
  await p.locator('.digest').waitFor()
  for (const [name, route] of Object.entries({
    '全部 Bot': 'bots',
    '全部 Teams': 'teams',
    任务: 'tasks',
    成果中心: 'artifacts',
    资源: 'assets',
    设置: 'settings',
  })) {
    await button(name, p.locator('.rail')).click()
    await p.waitForURL(origin + '/#/' + route)
    report.checks.push('侧栏进入' + name)
  }
  await button('个人偏好').click()
  await p.getByLabel('工作台称呼').fill('验收同事')
  for (const s of ['我的消息也显示在左侧', '紧凑导航', '使用 Ctrl', '免打扰']) await p.getByLabel(s).check()
  await p.getByLabel('桌面右侧详情').selectOption('收起')
  await Promise.all([saved(), p.getByLabel('私人助理的工作摘要').selectOption('每周')])
  await p.reload()
  assert.equal(await p.getByLabel('工作台称呼').inputValue(), '验收同事')
  for (const s of ['我的消息也显示在左侧', '紧凑导航', '使用 Ctrl', '免打扰'])
    assert.ok(await p.getByLabel(s).isChecked())
  assert.equal(await p.getByLabel('桌面右侧详情').inputValue(), '收起')
  assert.equal(await p.getByLabel('私人助理的工作摘要').inputValue(), '每周')
  await p.screenshot({ path: results + 'navigation-prefs.png' })
  await Promise.all([saved(), button('恢复默认偏好').click()])
  assert.equal(await p.getByLabel('工作台称呼').inputValue(), '')
  assert.equal(await p.getByLabel('桌面右侧详情').inputValue(), '跟随屏幕')
  assert.ok(await p.getByLabel('免打扰').isChecked())
  await p.getByLabel('私人助理的工作摘要').selectOption('关闭')
  await p.getByLabel('免打扰').uncheck()
  report.checks.push('个人偏好重载一致、恢复默认不清空工作空间独立设置')
  await button('查看我的反馈').click()
  await dialog.waitFor()
  await dialog.getByText('保存到当前空间的个人反馈', { exact: true }).waitFor()
  assert.ok(await button('保存反馈', dialog).isDisabled())
  const note = '轮班交接时保留待办排序 ' + account
  await dialog.locator('textarea').first().fill(note)
  await Promise.all([saved('REVIEWS'), button('保存反馈', dialog).click()])
  await close()
  await p.reload()
  await button('我的反馈').click()
  await dialog.getByText(note, { exact: true }).waitFor()
  await button('移除反馈', dialog).click()
  await button('取消', dialog).click()
  await dialog.getByText(note, { exact: true }).waitFor()
  await button('移除反馈', dialog).click()
  await Promise.all([saved('REVIEWS'), button('移除', dialog).click()])
  assert.equal(await dialog.getByText(note, { exact: true }).count(), 0)
  await close()
  report.checks.push('反馈新增、重载、移除取消、确认移除')
  await button('返回设置').click()
  await p.locator('.wordmark').click()
  await button('使用帮助').click()
  await dialog.getByText('使用指南', { exact: true }).waitFor()
  await button('查看服务连接', dialog).click()
  await button('退出登录', dialog).waitFor()
  await close()
  await p.keyboard.press('Control+k')
  await dialog.waitFor()
  await close()
  report.checks.push('使用指南、服务连接、Ctrl K 与 Esc')
  await p.setViewportSize({ width: 320, height: 690 })
  await button('展开导航').click()
  await p.locator('.rail.open').waitFor()
  await p.keyboard.press('Escape')
  await p.locator('.rail.open').waitFor({ state: 'hidden' })
  await button('展开导航').click()
  await button('任务', p.locator('.rail')).click()
  await p.waitForURL(origin + '/#/tasks')
  assert.equal(await p.locator('.rail.open').count(), 0)
  await p.screenshot({ path: results + 'navigation-mobile.png' })
  report.checks.push('320 像素抽屉键盘关闭与导航自动收起')
  assert.equal((await p.request.get(origin + '/api/v1/me')).status(), 200)
  provisioning('rotate')
  assert.equal((await p.request.get(origin + '/api/v1/me')).status(), 401)
  await p.setViewportSize({ width: 1440, height: 900 })
  await login()
  await p.locator('.team-switch summary').filter({ hasText: title }).waitFor()
  report.checks.push('轮换专用验收账号密码后原会话失效，重新登录仍可访问原空间')
  await p.locator('.identity').click()
  await button('退出登录', dialog).click()
  await p.getByRole('heading', { name: '登录工作区' }).waitFor()
  assert.deepEqual(report.errors, [])
  report.pass = true
  console.log('PASS', report.checks.length)
} finally {
  await writeFile(results + 'navigation.json', JSON.stringify(report, null, 2))
  await browser.close()
}
