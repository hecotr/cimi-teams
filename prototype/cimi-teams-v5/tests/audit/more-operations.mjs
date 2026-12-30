import { launch } from './observe.mjs'
import { writeFileSync, readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { pathToFileURL } from 'node:url'
import assert from 'node:assert/strict'

const dir = 'test-results/audit/'
const url = pathToFileURL(resolve(dir + 'offline/index.html')).href
const trace = (process.env.V5_TRACE = dir + 'more-operations.jsonl')
writeFileSync(trace, '')
const results = []
const browser = await launch()
const suite = []
function check(name, route, ids, actual, test, fixture) {
  suite.push(async () => {
    const errors = []
    const p = await browser.newPage({ viewport: { width: 1440, height: 960 } }, '运营补验 ' + name)
    p.setDefaultTimeout(2600)
    p.on('pageerror', (e) => errors.push(e.message))
    const el = (id) => p.locator('[data-audit="' + id + '"]').first()
    const dialog = p.locator('dialog[open]').last()
    const button = (name, root = p) => root.getByRole('button', { name, exact: true }).first()
    const click = (name) => button(name).click()
    const confirm = (name) => button(name, dialog).click()
    const hit = (id) => el(id).click()
    const see = (text) => p.getByText(text, { exact: false }).first().waitFor()
    const go = (route) => p.goto(url + '#/' + route)
    const state = () => p.evaluate(() => JSON.parse(localStorage['cimi.teams.prototype.5.0']).teams[0])
    const clicked = () => [
      ...new Set(
        readFileSync(trace, 'utf8')
          .trim()
          .split('\n')
          .filter(Boolean)
          .map((x) => JSON.parse(x))
          .filter((r) => r.kind !== 'visible' && r.case === '运营补验 ' + name && ids.includes(r.id))
          .map((r) => r.id),
      ),
    ]
    try {
      await go(route)
      if (fixture) {
        // Each page has a fresh local-only demo dataset. Seed prerequisites, never the outcome.
        const db = await p.evaluate(() => JSON.parse(localStorage['cimi.teams.prototype.5.0']))
        fixture(db.teams[0], db)
        await p.evaluate((d) => {
          localStorage['cimi.teams.prototype.5.0'] = JSON.stringify(d)
        }, db)
        await p.reload()
      }
      await test({ p, el, click, confirm, hit, see, go, state, dialog, button })
      assert.deepEqual(errors, [])
      results.push({ name, ok: true, actual, ids })
    } catch (e) {
      const msg = e.message.split('\n')[0].slice(0, 130)
      const context = (await p.locator('body').innerText()).trim().slice(-260)
      console.log(name, e.message.slice(0, 450), context)
      results.push({
        name,
        ok: false,
        actual: '离线核验未完成，' + msg + '。页面末段为 ' + context,
        ids: clicked(),
      })
    } finally {
      await p.close()
    }
  })
}

check(
  '工作空间只读字段',
  'workspaces',
  ['admin-391-17', 'admin-401-15'],
  '复制时显示来源空间名及 Main Bot 空间隔离提示，两个输入框均禁用，无法输入。',
  async ({ hit, el }) => {
    await hit('admin-608-25')
    for (const id of ['admin-391-17', 'admin-401-15']) assert.ok(await el(id).isDisabled())
    assert.ok((await el('admin-391-17').inputValue()).length)
    assert.match(await el('admin-401-15').inputValue(), /Main Bot.*空间隔离/)
  },
)
check(
  '归档后登记删除',
  'settings',
  ['admin-1098-17'],
  '离线空间停用并归档后可申请删除，提示保留 30 天，取消未登记。确认并刷新后禁止重复登记，历史任务仍在。',
  async ({ p, click, confirm, state, el, hit, see }) => {
    const count = (await state()).tasks.length
    await click('停用工作空间')
    await confirm('停用工作空间')
    await click('归档')
    await confirm('归档工作空间')
    await hit('admin-1098-17')
    await see('保留期为 30 天')
    await confirm('取消')
    assert.ok(!(await state()).deleteRequest)
    await hit('admin-1098-17')
    await confirm('登记删除请求')
    await p.reload()
    await see('已登记删除请求')
    assert.ok(await el('admin-1098-17').isDisabled())
    assert.equal((await state()).tasks.length, count)
  },
)
check(
  '授权转到关联任务',
  'permissions',
  ['admin-1416-27'],
  '离线样例授权预先关联研发任务，点击后打开研发小队对应的 Bot 收藏功能任务。',
  async ({ p, hit, see }) => {
    await hit('admin-1416-27')
    await p.waitForURL(/#\/team\/sprint\//)
    await see('Bot 收藏功能')
  },
  (t) => {
    t.grants[0].taskId = 'T-101'
  },
)
for (const [label, id, result] of [
  ['模拟失败', 'admin-1840-19', '受邀方无法读取指定摘要'],
  ['取消委托', 'admin-1841-19', '本次专项检查已取消'],
]) {
  check(
    '跨团队' + label,
    'services/w4',
    [id],
    '离线模拟委托先取消确认，委托保留。再次确认显示“' + result + '”，可重新委托，原任务消耗不变。',
    async ({ p, hit, click, see, confirm, state }) => {
      const budget = (await state()).tasks.find((x) => x.id === 'w4').spent
      await p.locator('textarea').first().fill('仅复查匿名统计摘要')
      await click('发起委托')
      await confirm('委托检查')
      await hit(id)
      await confirm('取消')
      await hit(id)
      await confirm(label)
      await see(result)
      await see('重新委托')
      assert.equal((await state()).tasks.find((x) => x.id === 'w4').spent, budget)
    },
  )
}
check(
  '发布团队模板',
  'services',
  ['admin-2014-21'],
  '离线发布模板后使用该模板，进入建队表单，退出后团队数量不变。',
  async ({ p, click, dialog, confirm, hit, state }) => {
    const count = (await state()).rooms.length
    await click('新建发布')
    await dialog.locator('select').first().selectOption('template')
    await confirm('检查并发布')
    await confirm('确认发布')
    await hit('admin-2014-21')
    await p.getByText('团队预览', { exact: true }).waitFor()
    assert.match(await p.locator('body').innerText(), /产品设计专家团 副本/)
    await click('取消')
    assert.equal((await state()).rooms.length, count)
  },
)
check(
  '模拟调用转入任务',
  'services',
  ['admin-2057-21'],
  '模拟调用选择委托任务，调用记录成功定位到用户研究组的新任务。',
  async ({ p, click, confirm, see, hit }) => {
    await click('模拟调用')
    await click('委托任务')
    await confirm('发起任务')
    await confirm('调用记录')
    await hit('admin-2057-21')
    await p.waitForURL(/#\/team\/insight\//)
    await see('按主题整理本周匿名反馈')
  },
)

check(
  '团队记忆回到讨论',
  'assets/memory',
  ['assetsV5-288-11'],
  '离线公共讨论中预置一张待确认建议卡，回到讨论打开原团队的公共会话。',
  async ({ hit, p, state }) => {
    const id = (await state()).sessions.find((s) => s.kind === 'public' && s.target === 'studio').id
    await hit('assetsV5-288-11')
    await p.waitForURL(/#\/team\/studio/)
    assert.ok(p.url().endsWith(id) || p.url().endsWith('/studio'))
    await p.getByText('记住团队复核规则', { exact: true }).first().waitFor()
  },
  (t) =>
    t.sessions
      .find((s) => s.kind === 'public' && s.target === 'studio')
      .messages.push({
        author: 'me',
        id: 'audit-memory',
        time: '12-30 10:00',
        text: '记住团队复核规则',
        card: { type: 'memory', question: '先复核依据', requester: 'me' },
      }),
)
check(
  '仅本次讨论',
  'assets/memory',
  ['assetsV5-294-13'],
  '手工提出建议后选择仅本次，显示仅保留本次讨论，刷新后待确认与长期记忆均为空。',
  async ({ p, hit, click, see }) => {
    await click('提议记住')
    await p.locator('textarea').fill('临时记录')
    await click('提交建议')
    await hit('assetsV5-294-13')
    await see('仅保留本次讨论')
    await p.reload()
    await see('还没有团队记忆')
  },
)
check(
  '记忆确认修订与停用',
  'assets/memory',
  ['assetsV5-297-13', 'assetsV5-304-13', 'assetsV5-307-13', 'assetsV5-386-11'],
  '离线提议经确认、修订后停用。刷新展开历史可见修订前及已停用的两条记录，折叠后旧文隐藏。',
  async ({ p, hit, click, see }) => {
    await click('提议记住')
    await p.locator('textarea').fill('移交需附依据')
    await click('提交建议')
    await hit('assetsV5-297-13')
    assert.equal(await p.locator('textarea').inputValue(), '移交需附依据')
    await click('确认记住')
    await hit('assetsV5-304-13')
    await p.locator('textarea').fill('移交需附版本和依据')
    await click('保存纠正')
    await hit('assetsV5-307-13')
    await p.reload()
    await hit('assetsV5-386-11')
    await see('已修订')
    await see('已停用')
    await see('移交需附版本和依据')
    await hit('assetsV5-386-11')
    assert.equal(await p.getByText('移交需附依据', { exact: true }).count(), 0)
  },
)
check(
  '上传与同名冲突',
  'assets/files',
  ['resourceAssets-203-11', 'resourceAssets-261-15', 'resourceAssets-265-17'],
  '离线内存文件超过 256 KB 被拒。上传同名文本时未确认禁止保存，保留上传内容显示选中，手工合并两次未重复拼接，保存后原版仍可追溯。',
  async ({ p, el, click, see, hit, state }) => {
    const upload = (buffer) =>
      el('resourceAssets-203-11').setInputFiles({ name: '验收.md', mimeType: 'text/plain', buffer })
    await click('上传文件')
    await upload(Buffer.alloc(262145))
    await see('仅保存 256 KB 以内')
    await upload(Buffer.from('原稿'))
    await el('resourceAssets-231-13').selectOption({ label: '私有' })
    await click('保存文件')
    await p.reload()
    await click('上传文件')
    await upload(Buffer.from('新稿'))
    await el('resourceAssets-231-13').selectOption({ label: '私有' })
    await click('保存文件')
    await see('请先确认如何处理')
    await hit('resourceAssets-261-15')
    await see('已选择保留上传内容')
    for (let i = 0; i < 2; i++) await hit('resourceAssets-265-17')
    assert.equal(await el('resourceAssets-248-11').inputValue(), '原稿\n\n新稿')
    await click('保存新版本')
    await p.reload()
    const f = (await state()).files.find((x) => x.title === '验收.md')
    assert.equal(f.history[0].content, '原稿')
    assert.equal(f.content, '原稿\n\n新稿')
  },
)

check(
  '修订后恢复资源版本',
  'assets/wiki01',
  ['resourceAssets-803-13', 'resourceAssets-851-11'],
  '修订离线知识库后切换历史版可对照正文，取消恢复保留新稿。再次确认后恢复初始内容，版本递增且两份旧稿均保留。',
  async ({ p, el, hit, confirm, see, state }) => {
    const asset = async () => (await state()).assets.find((x) => x.id === 'wiki01')
    const orig = await asset()
    await hit('resourceAssets-826-19')
    await el('resourceAssets-650-9').fill('验收临时修订正文')
    await hit('resourceAssets-631-11')
    await confirm('发布')
    await p.reload()
    await el('resourceAssets-851-11').selectOption({ index: 1 })
    await see('历史版本')
    await hit('resourceAssets-803-13')
    await confirm('取消')
    assert.equal((await asset()).content, '验收临时修订正文')
    await hit('resourceAssets-803-13')
    await confirm('确认恢复')
    const restored = await asset()
    assert.equal(restored.content, orig.content)
    assert.equal(restored.history.length, 2)
    assert.ok(Number(restored.version) > Number(restored.history[0].version))
  },
)
for (const [name, route, id] of [
  ['资源', 'assets/wiki01', 'resourceAssets-841-33'],
  ['策略', 'policies/pol0', 'resourceLab-229-11'],
]) {
  check(
    '观察员关闭' + name,
    route,
    [id],
    '离线观察员可查看并关闭' + name + '详情，未展示修订或发布操作，未写入版本。',
    async ({ hit, el, p, state }) => {
      const before = await state()
      await el(id).waitFor()
      assert.equal(await p.getByText(/^(修订|保存草稿|发布 v.*)$/).count(), 0)
      await hit(id)
      await el(id).waitFor({ state: 'hidden' })
      const after = await state()
      assert.deepEqual(after.assets, before.assets)
      assert.deepEqual(after.policies, before.policies)
    },
    (t, d) => {
      d.userId = 'guest'
    },
  )
}
check(
  '协作策略版本与试运行',
  'policies/pol0',
  ['resourceLab-208-15', 'resourceLab-311-15', 'resourceLab-366-17'],
  '离线发布新版本后可对比与载入旧版。载入只改编辑区，试运行指向已发布版并显示隔离模拟。',
  async ({ p, el, hit, click, see, confirm, state, go }) => {
    const original = (await state()).policies[0].rule
    await el('resourceLab-283-13').fill('验收新版本规则')
    await click('预览与校验')
    await hit('resourceLab-222-17')
    await confirm('确认发布')
    await go('policies/pol0')
    await click('版本')
    assert.ok(await el('resourceLab-208-15').isDisabled())
    await el('resourceLab-311-15').selectOption({ index: 1 })
    await see('对照 v')
    await hit('resourceLab-208-15')
    await see('已将历史规则载入草稿')
    assert.equal(await el('resourceLab-283-13').inputValue(), original)
    await click('预览与校验')
    await hit('resourceLab-366-17')
    await see('隔离模拟')
    assert.equal(await el('resourceLab-943-11').inputValue(), 'pol0')
    assert.equal((await state()).policies[0].rule, '验收新版本规则')
  },
)
for (const publish of [false, true]) {
  check(
    publish ? '观察发布后版本' : '回放与拒绝提案',
    'evolution/e01',
    publish ? ['resourceLab-806-48'] : ['resourceLab-716-19', 'resourceLab-734-19'],
    publish
      ? '模拟评测获批后发布 v1.1，观察新版本打开隔离模拟，预选核验规则 v1.1。'
      : '只读回放未新增评测记录，取消拒绝仍待审批，确认拒绝后评测证据仍保留。',
    async ({ click, hit, confirm, see, el, state, p }) => {
      await click('评测候选版本')
      await click('运行模拟评测')
      await click('查看改进提案')
      if (publish) {
        await click('批准测试版本')
        await confirm('批准测试版本')
        await click('发布 v1.1')
        await confirm('发布新版本')
        await hit('resourceLab-806-48')
        await see('隔离模拟')
        assert.equal(await el('resourceLab-943-11').inputValue(), 'verify01')
        assert.match(await el('resourceLab-943-11').locator('option:checked').innerText(), /v1\.1/)
      } else {
        const count = (await state()).evaluations.length
        await hit('resourceLab-716-19')
        await see('运行轨迹')
        await click('查看改进提案')
        await hit('resourceLab-734-19')
        await confirm('取消')
        await see('待审批')
        await hit('resourceLab-734-19')
        await confirm('拒绝提案')
        await p.reload()
        await see('已拒绝')
        await see('只读回放')
        assert.equal((await state()).evaluations.length, count)
      }
    },
  )
}
check(
  '评测空态引导',
  'eval',
  ['resourceLab-1139-19'],
  '离线空记录样例展示暂无评测记录，跳转到提案列表后仍无新增评测。',
  async ({ p, hit, see, state }) => {
    await see('暂无评测记录')
    await hit('resourceLab-1139-19')
    await p.waitForURL(/#\/evolution/)
    await see('提出改进')
    assert.equal((await state()).evaluations.length, 0)
  },
  (t) => {
    t.evaluations = []
  },
)
check(
  '自动化失效链接',
  'routine/no-such-audit-id',
  ['resources-476-9'],
  '失效链接显示找不到这项自动化，返回列表后仍是原有规则。',
  async ({ p, see, state, hit }) => {
    const before = (await state()).routines
    await see('找不到这项自动化')
    await hit('resources-476-9')
    await see('新建自动化')
    await p.waitForURL(/#\/routines/)
    assert.deepEqual((await state()).routines, before)
  },
)
check(
  '运行记录中的版本成果',
  'routine/routine1',
  ['resources-868-29'],
  '离线预置一条已有成果的任务关联，展开运行并点击版本后进入对应成果详情。',
  async ({ hit, p }) => {
    await hit('resources-826-17')
    await hit('resources-868-29')
    await p.waitForURL(/#\/artifact\/aw2/)
  },
  (t) => {
    t.routines[0].runs[0].taskId = 'w2'
  },
)
check(
  '排队和恢复',
  'routine/routine2',
  ['resources-888-25'],
  '离线连续运行两次，第二次排队。前次未结束时禁止继续，取消首项后沿用排队记录恢复派工，历史仍为两条。',
  async ({ hit, p, click, confirm, see, state }) => {
    await click('立即运行')
    await click('立即运行')
    await hit('resources-888-25')
    await see('仍有任务执行中')
    const rows = p.locator('[data-audit="resources-826-17"]')
    await rows.nth(1).click()
    await click('取消运行')
    await confirm('取消运行')
    await rows.first().click()
    await hit('resources-888-25')
    const runs = (await state()).routines[1].runs
    assert.equal(runs.length, 2)
    assert.ok(runs[0].taskId)
    assert.equal(runs[1].status, '已取消')
  },
)
check(
  '任务反馈转试用',
  'team/sprint/task-T-101',
  ['trials-253-15'],
  '离线任务反馈进入试用方案，启动后点击反馈来源，返回原任务管理页。',
  async ({ p, click, confirm, hit, state }) => {
    await p.locator('textarea[aria-label="输入消息"]').fill('以后交付前先检查键盘操作')
    await click('发送消息')
    await click('查看持续改进')
    await click('预览试用方案')
    await click('隔离对比')
    await click('确认试用')
    await confirm('开始试用')
    await hit('trials-253-15')
    await p.waitForURL(/#\/team\/sprint\/task-T-101/)
    assert.equal((await state()).tasks.find((x) => x.id === 'T-101').viewTab, 'manage')
  },
)
check(
  '记录试用效果与正式采用',
  'evolution',
  ['trials-259-17', 'trials-262-17', 'trials-289-19'],
  '离线试用满一项后可打分和撤销，误报及提前发现计数联动，显示样本不足。取消采用后仍待总结，确认后已采用，任务标题可回到原概览。',
  async ({ p, click, confirm, hit, el, see, state }) => {
    await click('试用一项改进')
    await p.getByRole('spinbutton').fill('1')
    await click('隔离对比')
    await click('确认试用')
    await confirm('开始试用')
    await click('创建试用任务')
    await p.getByLabel('任务目标', { exact: true }).fill('收藏按钮键盘自测')
    await click('创建任务')
    await click('概览')
    await click('查看试用')
    const rate = el('trials-262-17')
    for (const [value, label] of [
      ['提前发现问题', '提前发现 1 项'],
      ['误报', '误报 1 项'],
      ['', '已评价 0 项'],
    ]) {
      await rate.selectOption(value)
      await see(label)
    }
    await see('样本不足')
    await hit('trials-289-19')
    await confirm('取消')
    await see('待总结')
    await hit('trials-289-19')
    await confirm('确认')
    await see('已采用')
    await hit('trials-259-17')
    await p.waitForURL(/#\/team\/sprint\//)
    const t = await state()
    assert.equal(t.tasks.find((q) => q.id === t.improvements[0].uses[0]).viewTab, 'overview')
  },
)

try {
  const work = suite.slice()
  await Promise.all(
    Array.from({ length: 4 }, async () => {
      while (work.length) await work.shift()()
    }),
  )
} finally {
  writeFileSync(
    dir + 'more-operations-check.json',
    JSON.stringify(
      results.sort((a, b) => a.name.localeCompare(b.name, 'zh-CN')),
      null,
      2,
    ) + '\n',
  )
  console.log(
    '完成',
    results.length,
    '通过',
    results.filter((r) => r.ok).length,
    '覆盖',
    new Set(results.filter((r) => r.ok).flatMap((r) => r.ids)).size,
  )
  await browser.close()
}
if (results.some((r) => !r.ok)) process.exitCode = 1
