import assert from 'node:assert/strict'
import { readFile, writeFile } from 'node:fs/promises'
import { api, origin, results } from './session.mjs'
import { observe } from './observe.mjs'

// The capacity suite leaves two deliveries and twelve paused tasks for its private operator.
export async function testTouchControls(browser) {
  assert.equal(origin, 'https://127.0.0.1:5444')
  const source = JSON.parse(await readFile(results + 'capacity.json', 'utf8'))
  assert.ok(source.pass && /^limit[a-z0-9]+$/.test(source.account))
  const profile = new URL('../../../../.trellis/.runtime/teams-acceptance/', import.meta.url)
  const password = new URL('initial/' + source.account + '.txt', profile)
  const page = await browser.newPage({
    ignoreHTTPSErrors: true,
    hasTouch: true,
    isMobile: true,
    viewport: { width: 320, height: 680 },
  })
  page.setDefaultTimeout(9000)
  const checks = []
  const errors = []
  const revision = (await readFile(new URL('ready', profile), 'utf8')).trim()
  page.on('pageerror', (e) => errors.push(e.message))
  await observe(page, '移动端交接员', results)
  const button = (name) => page.locator('main .wk-selects').getByRole('button', { name, exact: true })
  const pick = async (name, label) => {
    const select = page.getByLabel(name, { exact: true })
    await select.selectOption({ label })
    assert.equal(await select.locator('option:checked').innerText(), label)
  }
  async function snapshot(route, width) {
    const file = 'layout-touch-' + route + '-' + width + '.png'
    const nodes = await page.locator('main .wk-selects :is(button,select,input)').evaluateAll((all) =>
      all.map((el) => {
        const { x, y, width, height, right } = el.getBoundingClientRect()
        const center = document.elementFromPoint(x + width / 2, y + height / 2)
        return { x, y, width, height, inside: x >= 0 && right <= innerWidth, hit: el.contains(center) }
      }),
    )
    await page.screenshot({ path: results + file, animations: 'disabled' })
    checks.push({ route, width, file, nodes })
    assert.ok(nodes.length >= 4)
    assert.deepEqual(
      nodes.filter((el) => !el.inside || !el.hit),
      [],
    )
  }
  try {
    await page.goto(origin)
    await page.getByLabel('账号').fill(source.account)
    await page.getByLabel('密码').fill((await readFile(password, 'utf8')).trim())
    await page.getByRole('button', { name: '登录' }).tap()
    await page.locator('.main-area').waitFor()
    const team = (await api(page, '/tasks/' + source.created[0])).teamId
    const tasks = await api(page, '/tasks?teamId=' + team)
    assert.equal(tasks.filter((t) => t.status === 'PAUSED').length, 12)
    for (const [width, height] of [
      [320, 680],
      [390, 844],
    ]) {
      await page.setViewportSize({ width, height })
      await page.goto(origin + '/#/tasks')
      const rows = page.locator('main button.wk-trow')
      await rows.first().waitFor()
      assert.equal(await rows.count(), 14)
      await pick('参与范围', '我负责的')
      await pick('所有团队与 Bot', '内部交接组')
      await button('看板').tap()
      await page.locator('.wk-board').waitFor()
      await button('列表').tap()
      await rows.first().waitFor()
      assert.equal(await rows.count(), 14)
      await snapshot('tasks', width)
      await page.goto(origin + '/#/artifacts')
      await pick('按团队筛选成果', '内部交接组')
      await pick('成果分组', '按任务')
      const groups = page.locator('main .wk-result-group')
      await groups.first().waitFor()
      assert.equal(await groups.count(), 2)
      await button('卡片').tap()
      await page.locator('.wk-result-cards').first().waitFor()
      await button('列表').tap()
      await button('已收藏').tap()
      await page.getByText('暂无对应成果').waitFor()
      await button('已收藏').tap()
      const search = page.getByPlaceholder('搜索成果、作者')
      await search.fill('交接单 1')
      await groups.first().waitFor()
      assert.equal(await groups.count(), 1)
      await search.fill('')
      await groups.nth(1).waitFor()
      await snapshot('artifacts', width)
    }
    assert.deepEqual(errors, [])
    await writeFile(
      results + 'toolbar.json',
      JSON.stringify({ revision, checks, errors, pass: true }, null, 2),
    )
    console.log('PASS two mobile widths, task filters, board, grouped results, favorites and search')
  } finally {
    await page.close()
  }
}
