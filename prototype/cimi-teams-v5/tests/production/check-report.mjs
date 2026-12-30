import { access, readFile } from 'node:fs/promises'
import { pathToFileURL, fileURLToPath } from 'node:url'
import { resolve } from 'node:path'
import assert from 'node:assert/strict'
import { launch } from '../browser.mjs'

const dir = resolve(process.argv[2])
const info = JSON.parse(await readFile(resolve(dir, 'summary.json'), 'utf8'))
const browser = await launch()
const errors = []
try {
  const p = await browser.newPage({ viewport: { width: 1440, height: 900 } })
  p.setDefaultTimeout(5000)
  p.on('pageerror', (e) => errors.push(e.message))
  await p.goto(pathToFileURL(resolve(dir, '验收报告.html')).href)
  const rows = p.locator('tbody tr')
  assert.equal(await rows.count(), 52)
  assert.equal(await p.locator('nav button').count(), 8)
  const checkLinks = async () => {
    const links = await p.locator('a[href]:not([hidden])').evaluateAll((list) => list.map((a) => a.href))
    for (const href of links) {
      const path = fileURLToPath(href)
      assert.ok(path.startsWith(dir + '/'))
      if (
        dir.endsWith('/.trellis/.runtime/report-draft') &&
        /\/(interruption|access-restore|recovery|queue-recovery)\.json$/.test(path)
      )
        continue
      await access(path)
    }
    return links.length
  }
  const links = await checkLinks()
  if (await p.locator('#visuals summary').isVisible()) {
    await p.locator('#visuals summary').click()
    assert.equal(await p.locator('#visuals img').count(), 6)
    await p.locator('#visuals img').evaluateAll((imgs) => Promise.all(imgs.map((img) => img.decode())))
    assert.ok(
      await p.locator('#visuals img').evaluateAll((imgs) => imgs.every((img) => img.naturalWidth === 390)),
    )
    await p.locator('#visuals summary').click()
  }
  if (info.notices) {
    assert.equal(await p.locator('#notices p').count(), info.notices)
    assert.equal(await p.locator('#notices a').count(), 2 * info.notices)
    for (const file of await p.locator('#notices a').evaluateAll((links) => links.map((e) => e.href))) {
      if (file.endsWith('.png')) await p.evaluate(async (src) => {
        const image = new Image()
        image.src = src
        await image.decode()
      }, file)
    }
  }
  const choose = async (label) => p.getByRole('button', { name: label, exact: true }).click()
  const openChildren = async (key) => {
    const link = p.locator('button.drill[aria-label^="' + key + ' "]')
    const count = Number((await link.innerText()).match(/\d+/)[0])
    await link.click()
    assert.equal(await rows.count(), Math.min(count, 80))
    assert.ok((await p.locator('#scope').innerText()).includes(key))
  }
  await openChildren('PR15')
  assert.ok((await rows.locator('td:nth-child(3)').allInnerTexts()).every((x) => x === 'PR15'))
  await choose('返回上一级')
  assert.equal(await rows.count(), 52)
  await choose('界面与交互')
  assert.equal(await rows.count(), 29)
  await openChildren('UI01')
  await openChildren('login-submit')
  assert.ok((await rows.locator('td:nth-child(7)').allInnerTexts()).every((x) => x === 'login-submit'))
  await choose('返回上一级')
  await choose('返回上一级')
  assert.equal(await rows.count(), 29)
  await checkLinks()
  await choose('控件验收')
  await checkLinks()
  assert.equal(await rows.count(), 80)
  await p.locator('tbody details summary').first().click()
  assert.ok((await p.locator('tbody details[open] a').count()) > 0)
  await choose('下一页')
  await choose('上一页')
  await p.getByLabel('搜索', { exact: true }).fill('PR22')
  assert.ok((await rows.count()) > 0)
  await choose('清空')
  await p.getByLabel('筛选证据范围').selectOption('实际操作')
  assert.ok((await p.locator('#found').innerText()).includes('共 ' + info.operated + ' 条'))
  for (const [filter, count] of [
    ['@added', info.added],
    ['@remaining', info.packaged - info.operated],
  ]) {
    await p.getByLabel('筛选证据范围').selectOption(filter)
    assert.ok((await p.locator('#found').innerText()).includes('共 ' + count + ' 条'))
  }
  await choose('浏览器操作')
  await checkLinks()
  assert.equal(await rows.count(), 80)
  await choose('十个场景')
  assert.equal(await rows.count(), 10)
  await choose('补测分支')
  assert.equal(await rows.count(), Math.min(info.branches, 80))
  if (info.afterScroll) {
    await p.getByLabel('筛选证据范围').selectOption('suggestion-cards')
    assert.equal(await rows.locator('td.caution').count(), info.afterScroll)
    assert.match(await rows.locator('td.caution').first().innerText(), /滑动后通过/)
  }
  await p.getByLabel('筛选证据范围').selectOption('dispatch')
  assert.ok((await rows.count()) >= 7)
  await checkLinks()
  await choose('未直接操作')
  assert.equal(await rows.count(), Math.min(80, info.packaged - info.operated))
  await checkLinks()
  await p.getByLabel('筛选证据范围').selectOption('只读或禁用已核对')
  assert.equal(await rows.count(), info.remaining['只读或禁用已核对'])
  await rows.locator('button.drill').first().click()
  assert.equal(await rows.count(), 1)
  await choose('返回上一级')
  assert.equal(await rows.count(), info.remaining['只读或禁用已核对'])
  await p.getByLabel('筛选证据范围').selectOption('同功能其他入口')
  assert.equal(await rows.count(), info.remaining['同功能其他入口'])
  const alternate = rows.locator('td:last-child button.drill').first()
  const relatedId = (await alternate.innerText()).replace('查看 ', '')
  await alternate.click()
  assert.equal(await rows.count(), 1)
  assert.ok((await rows.first().innerText()).includes(relatedId))
  await rows.locator('button.drill').first().click()
  assert.ok((await rows.count()) > 0)
  assert.ok((await rows.locator('td:nth-child(7)').allInnerTexts()).every((v) => v === relatedId))
  await choose('返回上一级')
  await choose('返回上一级')
  assert.equal(await rows.count(), info.remaining['同功能其他入口'])
  await choose('布局采样')
  await p.getByLabel('筛选证据范围').selectOption('390')
  assert.equal(await rows.count(), 30)
  await checkLinks()
  await p.locator('#photos summary').click()
  await p.locator('#media img').first().waitFor()
  const images = await p.locator('#media img').count()
  assert.ok(images > 15)
  await checkLinks()
  await p.setViewportSize({ width: 390, height: 844 })
  await choose('蓝图逐项')
  const overflow = await p.evaluate(() => document.documentElement.scrollWidth - innerWidth)
  assert.ok(overflow < 2, '窄屏报告整体横向溢出 ' + overflow)
  assert.deepEqual(errors, [])
  console.log('PASS HTML', { links, images, overflow, ...info })
} finally {
  await browser.close()
}
