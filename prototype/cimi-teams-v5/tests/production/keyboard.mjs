import assert from 'node:assert/strict'
import { readFile, writeFile } from 'node:fs/promises'
import { launch } from '../browser.mjs'
import { origin, results } from './session.mjs'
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

  const dialog = page.locator('dialog[open]').last()
  const search = page.getByPlaceholder('搜索 Bot、Team、对话、任务、成果与资产', { exact: true })
  const focused = async (el) => assert.ok(await el.evaluate((x) => x === document.activeElement))
  await page.goto(origin + '/#/home')
  const opener = btn('全局搜索')
  await opener.focus()
  await page.keyboard.press('Enter')
  await search.waitFor()
  await focused(search)
  const rect = await dialog.boundingBox()
  assert.ok(rect && rect.x > 4)
  const outside = { x: Math.floor(rect.x / 2), y: Math.floor(rect.y + rect.height / 2) }
  const heading = await dialog.locator('h2').boundingBox()
  await page.mouse.move(heading.x + 5, heading.y + 5)
  await page.mouse.down()
  await page.mouse.move(outside.x, outside.y)
  await page.mouse.up()
  assert.ok(await dialog.isVisible())
  await page.mouse.click(outside.x, outside.y)
  await dialog.waitFor({ state: 'hidden' })
  await focused(opener)
  await page.keyboard.press('Enter')
  await search.waitFor()
  await focused(search)
  log('真实点击模态框外侧关闭，焦点回到原按钮，回车可重新打开')
  await search.fill('不存在的检索目标' + account)
  await dialog.getByText('未找到可查看的内容', { exact: true }).waitFor()
  await search.press('Enter')
  await focused(search)
  await page.keyboard.press('Escape')
  await dialog.waitFor({ state: 'hidden' })
  await focused(opener)
  log('键盘打开搜索、焦点落入输入框、无结果回车保留、Esc 关闭后回到入口')
  await page.keyboard.press('Control+k')
  await search.fill('成果中心')
  await dialog.locator('.hits button').first().getByText('成果中心', { exact: true }).waitFor()
  await search.press('Enter')
  await page.waitForURL(origin + '/#/artifacts')
  await dialog.waitFor({ state: 'hidden' })
  log('Ctrl K 全局搜索并通过回车打开第一个匹配项')
  await btn('通知').focus()
  await page.keyboard.press('Space')
  await dialog.waitFor()
  for (const tab of ['其他动态', '待处理']) {
    const el = btn(tab, dialog)
    await el.focus()
    await page.keyboard.press('Space')
    assert.equal(await el.getAttribute('aria-pressed'), 'true')
    await dialog.getByText('暂时没有新事项', { exact: true }).waitFor()
  }
  await btn('打开待办', dialog).click()
  await page.waitForURL(origin + '/#/attention')
  log('空通知页签键盘切换，从通知进入个人待办')
  await btn('通知').click()
  const [response] = await Promise.all([
    page.waitForResponse(
      (r) => r.url() === origin + '/api/v1/me/notifications:readAll' && r.request().method() === 'POST',
    ),
    btn('全部标为已读', dialog).click(),
  ])
  assert.equal(response.status(), 200)
  await dialog.waitFor({ state: 'hidden' })
  await page.reload()
  await page.getByText('当前没有待处理事项', { exact: true }).waitFor()
  log('全部标为已读后回读待办空态')
  const openerFeedback = btn('我的反馈')
  await openerFeedback.focus()
  await page.keyboard.press('Enter')
  const textarea = dialog.locator('textarea').first()
  await textarea.waitFor()
  await focused(textarea)
  for (let i = 0; i < 8; i++) {
    await page.keyboard.press('Tab')
    assert.ok(
      await page.evaluate(
        () => !!document.activeElement.closest('dialog[open]') || document.activeElement === document.body,
      ),
    )
  }
  await page.keyboard.press('Escape')
  await dialog.waitFor({ state: 'hidden' })
  await focused(openerFeedback)
  log('反馈抽屉初始焦点、Tab 不触达背景操作，Esc 关闭恢复原焦点')
  assert.deepEqual(report.errors, [])
  report.pass = true
} finally {
  await writeFile(results + 'keyboard.json', JSON.stringify(report, null, 2))
  await browser.close()
}
