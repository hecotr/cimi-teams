import { launch } from '../browser.mjs'
import { resolve } from 'node:path'
import { pathToFileURL } from 'node:url'
import { readFileSync } from 'node:fs'
import assert from 'node:assert/strict'
const url = pathToFileURL(
  resolve(process.argv[2] || '../../outputs/cimi-v5-20261230-0649/Cimi_Teams_V5_逐项验收.html'),
).href
const b = await launch()
try {
  for (const [width, height] of [
    [1440, 960],
    [390, 844],
    [320, 680],
  ]) {
    const p = await b.newPage({ viewport: { width, height } })
    const errors = []
    p.on('pageerror', (e) => errors.push(e.message))
    p.setDefaultTimeout(3800)
    await p.goto(url)
    const loc = (s) => p.locator(s).first()
    const click = (s) => loc(s).click()
    const nav = (v) => click('nav [data-go="' + v + '"]')
    const check = async (name) => {
      const excess = await p.evaluate(() => [
        document.documentElement.scrollWidth - innerWidth,
        document.querySelector('dialog').scrollWidth - document.querySelector('dialog').clientWidth,
      ])
      assert.ok(
        excess.every((v) => v < 2),
        JSON.stringify({ name, width, excess }),
      )
      assert.deepEqual(errors, [])
    }
    await loc('.stats').waitFor()
    await check('overview')
    assert.equal(await p.locator('button.mrow').count(), 15)
    await p.screenshot({ path: 'test-results/audit/report-' + width + '.png' })
    await click('button.mrow')
    assert.match(await loc('#result').innerText(), /60 \/ 824/)
    await click('#filters button')
    await loc('#query').fill('分享并开始讨论')
    await click('button.item')
    assert.match(await loc('#detail').innerText(), /双方刷新仍可读/)
    await check('分享')
    await p.keyboard.press('Escape')
    const download = p.waitForEvent('download')
    await click('#csv')
    const file = await download
    const csv = readFileSync(await (await file).path(), 'utf8')
    assert.match(csv, /分享并开始讨论/)
    assert.doesNotMatch(csv, /输入唯一的姓名或工号/)
    await click('#filters button')
    await click('button[data-page="1"]')
    assert.match(await loc('#pages').innerText(), /第 2 /)
    await loc('#query').fill('根本不存在的条件_abc123')
    assert.match(await loc('#body').innerText(), /没有匹配/)
    for (const v of [
      'controls',
      'variants',
      'confirms',
      'ui',
      'reqs',
      'common',
      'scenarios',
      'business',
      'focus',
      'revisions',
      'parity',
      'geometry',
      'attempts',
      'offlineCases',
    ]) {
      await nav(v)
      await check(v)
      assert.ok((await p.locator('[data-row]').count()) > 0)
      await click('[data-row]')
      assert.ok(await loc('#drawer').isVisible())
      assert.ok((await loc('#detail').innerText()).length > 5)
      await check(v + ' detail')
      if (v === 'parity' || v === 'business') {
        assert.ok(
          await loc('.shot').evaluate(async (i) => {
            await i.decode()
            return i.naturalWidth > 200
          }),
        )
        if (v === 'parity') {
          await click('[data-side="before"]')
          assert.match(await loc('#imageNote').innerText(), /原型基准/)
          await click('[data-side="after"]')
        }
      }
      await click('#close')
    }
    await nav('reqs')
    await click('button.item')
    await click('#detail [data-go=controls]')
    assert.match(await loc('#result').innerText(), /27 \/ 824/)
    assert.deepEqual(errors, [])
    if (width === 1440) {
      const count = await p.evaluate(async () => {
        let n = 0
        for (const url of Object.values(shots)) {
          const i = new Image()
          i.src = url
          await i.decode()
          if (i.naturalWidth > 200) n++
        }
        return n
      })
      assert.equal(count, 58)
    }
    console.log('PASS', width, 'all sections, drawers, links, search, export, screenshots')
    await p.close()
  }
} finally {
  await b.close()
}
