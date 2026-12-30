import { launch } from './observe.mjs'
import assert from 'node:assert/strict'
import { readFileSync, writeFileSync } from 'node:fs'

const base = 'http://127.0.0.1:5187'
const dir = 'test-results/audit/'
const trace = (process.env.V5_TRACE = dir + 'connected-operations.jsonl')
writeFileSync(trace, '')
const batch = process.argv[2] || 'my9bbwmm'
assert.match(batch, /^[a-z0-9]+$/)
const business = JSON.parse(readFileSync('test-results/business/' + batch + '/results.json')).find(
  (x) => x.label === 'routine',
)
const key = Date.now().toString(36)
const checks = []
const browser = await launch()
const options = { viewport: { width: 1440, height: 960 }, extraHTTPHeaders: { 'X-Cimi-Local-User': 'me' } }
const checked = (name, ids, actual) => {
  const events = readFileSync(trace, 'utf8')
    .trim()
    .split('\n')
    .filter(Boolean)
    .map((x) => JSON.parse(x))
  for (const id of ids)
    assert.ok(
      events.some((x) => x.id === id && x.kind !== 'visible'),
      id + ' 尚无操作事件',
    )
  checks.push({ name, ok: true, ids, actual })
  console.log(name, actual)
}
async function scenario(name, route, ids, test) {
  const p = await browser.newPage(options, '联调运营 ' + name)
  p.setDefaultTimeout(9000)
  const pageErrors = []
  p.on('pageerror', (e) => pageErrors.push(e.message))
  const el = (id) => p.locator('[data-audit="' + id + '"]')
  const button = (name, root = p) => root.getByRole('button', { name, exact: true }).first()
  const modal = p.locator('dialog[open]').last()
  const click = (name) => button(name).click()
  const confirm = (name) => button(name, modal).click()
  const see = (text) => p.getByText(text, { exact: false }).first().waitFor()
  const read = async (path) => {
    assert.match(path, /^\/api\/v1\//)
    const r = await p.request.get(base + path)
    const b = await r.json()
    assert.equal(b.code, 'OK', b.message)
    return b.data
  }
  async function send(buttonName, suffix, root = p) {
    const [r] = await Promise.all([
      p.waitForResponse(
        (r) =>
          r.request().method() === 'POST' &&
          r.url().startsWith(base + '/api/v1/') &&
          r.url().endsWith(suffix),
      ),
      button(buttonName, root).click(),
    ])
    const body = await r.json()
    return { ...body, path: new URL(r.url()).pathname, status: r.status() }
  }
  try {
    await p.goto(base + '/#/' + route)
    await p.locator('.main-area').waitFor()
    await test({ p, el, button, modal, click, confirm, see, read, send })
    assert.deepEqual(pageErrors, [])
  } catch (e) {
    const pending = ids.filter((id) => !checks.some((r) => r.ids.includes(id) && r.ok))
    const text = (await p.locator('body').innerText()).slice(-330)
    console.log(name, e.stack.slice(0, 560), p.url(), text)
    checks.push({
      name,
      ok: false,
      actual: '联调断言未完成，' + e.message.slice(0, 180) + '。' + text,
      ids: pending,
    })
  } finally {
    await p.close()
  }
}
try {
  await scenario(
    '执行记录检索与关联任务',
    'monitor',
    ['RuntimeActivity-71-9', 'RuntimeActivity-72-9', 'RuntimeActivity-128-26'],
    async ({ p, el, click, see, read, modal }) => {
      const activation = (await read('/api/v1/activations/' + business.activation)).activation
      const task = await read('/api/v1/tasks/' + business.task)
      assert.equal(activation.taskId, task.id)
      assert.equal(task.status, 'COMPLETED')
      await click('执行记录')
      const rows = el('RuntimeActivity-83-13')
      const search = el('RuntimeActivity-71-9')
      await rows.first().waitFor()
      const count = await rows.count()
      await search.fill('NO-MATCH-' + key)
      await see('没有匹配的执行记录')
      await search.fill('已完成')
      const completed = await rows.allInnerTexts()
      assert.ok(completed.length > 0 && completed.every((x) => x.includes('已完成')))
      await search.clear()
      assert.equal(await rows.count(), count)
      await search.fill(' ' + business.activation.toUpperCase() + ' ')
      assert.equal(await rows.count(), 1)
      assert.match(await rows.first().innerText(), new RegExp(business.activation.slice(0, 8)))
      checked(
        '执行编号与状态检索',
        ['RuntimeActivity-71-9'],
        '实际读取 ' +
          count +
          ' 项，已完成筛出 ' +
          completed.length +
          ' 项。无匹配展示空态，清空恢复。带空格的大写执行编号仅命中售后工单记录。',
      )
      const refresh = el('RuntimeActivity-72-9')
      await refresh.evaluate((b) => {
        window.refreshBusy = false
        new MutationObserver(() => {
          if (b.disabled) window.refreshBusy = true
        }).observe(b, { attributes: true, attributeFilter: ['disabled'] })
      })
      const [response] = await Promise.all([
        p.waitForResponse((r) => r.url().endsWith('/teams/' + activation.teamId + '/activations?limit=50')),
        refresh.click(),
      ])
      const fresh = await response.json()
      assert.equal(fresh.code, 'OK')
      assert.ok(fresh.data.some((x) => x.id === business.activation))
      assert.ok(fresh.data.length <= 50)
      await rows.first().waitFor()
      assert.equal(await rows.count(), 1)
      assert.ok(await p.evaluate(() => window.refreshBusy))
      await see('耗时来自 Runtime，不含排队时间')
      checked(
        '刷新执行记录',
        ['RuntimeActivity-72-9'],
        '刷新时禁用按钮，目标团队接口返回 ' +
          fresh.data.length +
          ' 条执行，刷新后保留搜索并继续命中 ' +
          business.activation +
          '。',
      )
      await rows.first().click()
      await modal.getByText('执行编号 ' + business.activation, { exact: true }).waitFor()
      const target = el('RuntimeActivity-128-26')
      assert.equal((await target.innerText()).trim(), task.title)
      await target.click()
      await p.waitForURL((u) => u.hash.includes(task.id))
      await see(task.title)
      assert.equal((await read('/api/v1/tasks/' + task.id)).status, task.status)
      checked(
        '从执行详情打开关联任务',
        ['RuntimeActivity-128-26'],
        '执行详情的任务名与服务端一致。进入售后任务 ' + task.id + '，业务状态保持已完成。',
      )
    },
  )
  await scenario(
    '依赖任务选择与取消',
    'routines',
    ['resources-253-11'],
    async ({ p, click, modal, el, confirm, read, see }) => {
      const task = await read('/api/v1/tasks/' + business.task)
      await click('新建自动化')
      await modal.getByLabel('名称', { exact: true }).fill('联调依赖选择取消 ' + key)
      await modal.getByLabel('交付目标').fill('验证选择，不派工')
      const executor = el('resources-212-11')
      await executor.selectOption('sprint')
      await modal.getByLabel('触发方式').selectOption('依赖')
      const upstream = el('resources-253-11')
      await upstream.selectOption(task.id)
      assert.equal(await upstream.locator('option:checked').innerText(), task.title)
      await confirm('试运行')
      await see('配置预览')
      await executor.selectOption('studio')
      assert.equal(await upstream.locator('option[value="' + task.id + '"]').count(), 0)
      await confirm('试运行')
      await see('请选择当前执行者的上游任务')
      await confirm('取消')
      await modal.waitFor({ state: 'hidden' })
      assert.equal(await p.getByText('联调依赖选择取消 ' + key).count(), 0)
      checked(
        '依赖选择与执行者隔离',
        ['resources-253-11'],
        '研发小队可选择已完成售后任务 ' +
          task.id +
          ' 并预览。切换到产品设计专家团后原项消失，预览提示重选上游，取消后未保存。',
      )
    },
  )

  await scenario(
    '指标阈值与运行凭据',
    'routines',
    ['resources-787-17', 'resources-812-13'],
    async ({ p, click, confirm, modal, el, send, see, read, button }) => {
      const title = '运营补验指标只记录 ' + key
      const actions = 'resources-812-13'
      await click('新建自动化')
      await modal.getByLabel('名称', { exact: true }).fill(title)
      await el('resources-212-11').selectOption('sprint')
      await modal.getByLabel('触发方式').selectOption('指标')
      await modal.getByLabel('匹配条件').fill('工单数量 >= 20')
      await modal.getByLabel('交付目标').fill('只记录专用验收指标，禁止派工')
      await el('resources-291-9').selectOption('只记录')
      await confirm('试运行')
      await see('配置预览')
      const draft = await send('保存草稿', '/routines', modal)
      assert.equal(draft.code, 'OK', draft.message)
      assert.equal(draft.data.status, '草稿')
      assert.equal(draft.data.spec.title, title)
      assert.equal(draft.data.spec.action, '只记录')
      const id = draft.data.id
      const state = async () => (await read(draft.path)).find((x) => x.rule.id === id)
      const waitReady = async () => {
        await p.getByText('正在同步自动化…').waitFor({ state: 'hidden' })
        await el(actions).waitFor()
        await p.waitForFunction(
          () => document.querySelector('[data-audit="resources-812-13"]')?.disabled === false,
        )
      }
      await click('授权并启用')
      const enabled = await send('启用', '/' + id + '/status', modal)
      assert.equal(enabled.data.status, '已启用')
      try {
        await button('触发事件').waitFor()
        const event = el('resources-778-17')
        const metric = el('resources-787-17')
        await event.fill(key + '-blank')
        await click('触发事件')
        await see('请填写本次指标值')
        assert.equal((await state()).runs.length, 0)
        const post = async (value) => {
          await event.fill(key + '-' + value)
          await metric.fill(String(value))
          const answer = await send('触发事件', '/' + id + '/runs')
          await waitReady()
          return answer
        }
        const below = await post(19)
        assert.notEqual(below.code, 'OK')
        assert.match(below.message, /事件与当前触发条件不匹配/)
        await see('事件与当前触发条件不匹配')
        assert.equal((await state()).runs.length, 0)
        const receiptIds = []
        for (const value of [20, 21]) {
          const accepted = await post(value)
          assert.equal(accepted.code, 'OK', accepted.message)
          assert.equal(accepted.data.duplicate, false)
          receiptIds.push(accepted.data.id)
          await see('运行凭据已保存')
        }
        const repeat = await post(21)
        assert.equal(repeat.data.duplicate, true)
        assert.equal(repeat.data.id, receiptIds[1])
        await see('同一事件已处理')
        const result = await state()
        assert.equal(result.runs.length, 2)
        assert.ok(result.runs.every((x) => x.status === '已完成' && !x.taskId && receiptIds.includes(x.id)))
        checked(
          '指标输入、阈值及去重',
          ['resources-787-17'],
          '专用规则 ' +
            id +
            ' 仅记录工单数量。缺值提示补填，19 未达到阈值且未生成记录，20 和 21 各形成一份凭据，重复提交 21 沿用原凭据，未派工。',
        )
        const [refresh] = await Promise.all([
          p.waitForResponse((r) => r.request().method() === 'GET' && r.url() === base + draft.path),
          el(actions).click(),
        ])
        assert.equal((await refresh.json()).code, 'OK')
        await waitReady()
        const rows = el('resources-826-17')
        assert.equal(await rows.count(), 2)
        for (let i = 0; i < 2; i++) {
          await rows.nth(i).click()
          await p.getByText(result.runs[i].id, { exact: true }).waitFor()
          await see('仅记录触发')
        }
        const events = readFileSync(trace, 'utf8')
          .trim()
          .split('\n')
          .map((x) => JSON.parse(x))
        assert.ok(events.some((x) => x.id === actions && x.disabled))
        checked(
          '刷新指标运行历史',
          ['resources-812-13'],
          '同步期间刷新按钮禁用。刷新后接口与两条历史明细逐一匹配，凭据为 ' +
            receiptIds.join(' 和 ') +
            '，均已完成且仅记录触发。',
        )
      } finally {
        await waitReady()
        const current = await state()
        assert.equal(current.rule.spec.title, title)
        assert.ok(p.url().endsWith('/routine/' + current.rule.clientKey))
        if (current.rule.status === '已启用') {
          await click('暂停')
          const paused = await send('暂停', '/' + id + '/status', modal)
          assert.equal(paused.data.status, '已暂停')
          await button('重新启用').waitFor()
          console.log('已暂停本轮专用规则', id)
        }
      }
    },
  )
} finally {
  writeFileSync(dir + 'connected-operations-check.json', JSON.stringify(checks, null, 2) + '\n')
  await browser.close()
}
if (checks.some((r) => !r.ok)) process.exitCode = 1
