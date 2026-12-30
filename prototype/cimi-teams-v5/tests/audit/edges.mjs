import { launch } from './observe.mjs'
import assert from 'node:assert/strict'
import { readFileSync, writeFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { pathToFileURL } from 'node:url'
const dir = 'test-results/audit/'
process.env.V5_TRACE = dir + 'edges.jsonl'
writeFileSync(process.env.V5_TRACE, '')
const b = await launch()
const reports = []
async function check(name, route, ids, fn) {
  const page = await b.newPage({ viewport: { width: 1440, height: 900 } }, '细节 ' + name)
  page.setDefaultTimeout(4200)
  try {
    await page.goto(pathToFileURL(resolve(dir + 'offline/index.html')).href + '#/' + route)
    await page.locator('.main-area').waitFor()
    const btn = (name) => page.getByRole('button', { name, exact: true }).first()
    const ctl = (id) => page.locator('[data-audit="' + id + '"]').first()
    const actual = await fn(page, btn, ctl)
    reports.push({ name, ids, actual, ok: true })
    console.log('PASS', name)
  } catch (e) {
    reports.push({ name, ids, actual: e.message.split('\n')[0], ok: false })
    console.error(name, e.message.slice(0, 270))
  } finally {
    await page.close()
  }
}
try {
  for (const [route, id] of [
    ['home', 'home-250-17'],
    ['team/sprint/task-T-101', 'chat-582-11'],
  ])
    await check((route === 'home' ? '工作台' : '会话') + '附件选择', route, [id], async (p, btn, ctl) => {
      const pick = p.waitForEvent('filechooser')
      await ctl(id).click()
      const chooser = await pick
      assert.ok(chooser.isMultiple())
      await chooser.setFiles([])
      assert.equal(
        await p
          .locator('input[type=file]')
          .first()
          .evaluate((e) => e.files.length),
        0,
      )
      return '触发浏览器多文件选择器，空选返回后未新增附件。'
    })
  await check('团队目录切回列表', 'teams', ['directory-251-17'], async (p, btn, ctl) => {
    const search = p.getByPlaceholder('搜索团队名称或用途')
    await search.fill('研发')
    await btn('卡片视图').click()
    await ctl('directory-251-17').click()
    assert.equal(await btn('列表视图').getAttribute('aria-pressed'), 'true')
    assert.equal(await search.inputValue(), '研发')
    return '卡片视图切回列表，选中态与搜索词保留。'
  })
  await check('恢复个人偏好', 'personal', ['home-624-11'], async (p, btn, ctl) => {
    const name = p.getByLabel('工作台称呼')
    await name.fill('偏好验收')
    await p.getByLabel('紧凑导航').check()
    await ctl('home-624-11').click()
    assert.equal(await name.inputValue(), '')
    assert.equal(await p.getByLabel('紧凑导航').isChecked(), false)
    return '自定义称呼清空，紧凑导航取消。'
  })
  await check(
    '文件筛选和原文下载',
    'assets/files',
    ['resourceAssets-228-15', 'resourceAssets-377-11', 'resourceAssets-501-13'],
    async (p, btn, ctl) => {
      const total = await p.locator('.rs-file').count()
      await p.locator('.rs-tree button').nth(1).click()
      assert.ok((await p.locator('.rs-file').count()) < total)
      await ctl('resourceAssets-501-13').click()
      assert.equal(await p.locator('.rs-file').count(), total)
      await p
        .getByRole('button', { name: /工作台信息架构\.md/ })
        .first()
        .click()
      const original = await p.locator('pre.rs-preview').first().textContent()
      const transfer = p.waitForEvent('download')
      await ctl('resourceAssets-377-11').click()
      const file = await transfer
      assert.equal(file.suggestedFilename(), '工作台信息架构.md')
      assert.equal(readFileSync(await file.path(), 'utf8'), original)
      await ctl('resourceAssets-370-13').click()
      const field = ctl('resourceAssets-228-15')
      await field.click()
      assert.ok(await field.evaluate((x) => x.readOnly))
      assert.ok((await field.inputValue()).includes('工作空间'))
      return '目录筛选清除后数量恢复，下载文件名和正文与预览逐字一致，编辑时可见范围只读。'
    },
  )
  await check('设置触发时刻', 'home', ['resources-244-13'], async (p, btn, ctl) => {
    await btn('安排自动化').click()
    const time = ctl('resources-244-13')
    await time.fill('18:43')
    await time.blur()
    assert.equal(await time.inputValue(), '18:43')
    return '时刻可改为 18:43，失焦后仍保留。未提交定时作业。'
  })
  await check('切换列表与清空筛选', 'tasks', ['work-632-15', 'work-644-13'], async (p, btn, ctl) => {
    await btn('看板').click()
    await ctl('work-632-15').click()
    assert.equal(await ctl('work-632-15').getAttribute('aria-pressed'), 'true')
    await btn('筛选').click()
    const select = p.locator('select[aria-label="状态"]').first()
    await select.selectOption({ index: 1 })
    assert.ok(await select.inputValue())
    await ctl('work-644-13').click()
    assert.equal(await select.inputValue(), '')
    return '从看板切回列表，按下态更新。选取非默认任务状态后清空，状态筛选恢复为空。'
  })
  await check('成果版本下载', 'overview', ['workDetail-1477-13'], async (p, btn, ctl) => {
    await p
      .getByRole('button', { name: /产品导航信息架构梳理.*已验收/ })
      .first()
      .click()
    const transfer = p.waitForEvent('download')
    await ctl('workDetail-1477-13').click()
    const file = await transfer
    assert.match(file.suggestedFilename(), /v1\.0\.txt/)
    const text = readFileSync(await file.path(), 'utf8')
    assert.ok(text.includes('验收条件') && text.includes('模拟证据'))
    return '下载文件名含 v1.0，文本含验收条件和模拟证据。'
  })
  await check('临时创建返回搜索', 'task/w4/graph', ['workGraph-214-13'], async (p, btn, ctl) => {
    await btn('邀请协助').click()
    await btn('创建临时 Bot').click()
    await ctl('workGraph-214-13').click()
    await p.getByPlaceholder('搜索真人、Bot 或专业能力').waitFor()
    assert.match(await ctl('workGraph-214-13').getAttribute('class'), /primary/)
    return '从临时 Bot 创建页返回，搜索成员按钮高亮，成员检索框可见。'
  })
} finally {
  writeFileSync(dir + 'edges-check.json', JSON.stringify(reports, null, 2))
  await b.close()
}
assert.ok(reports.every((x) => x.ok))
