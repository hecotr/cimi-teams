import { launch } from './observe.mjs'
import assert from 'node:assert/strict'
import { writeFileSync, readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { pathToFileURL } from 'node:url'

const dir = 'test-results/audit/'
const url = pathToFileURL(resolve(dir + 'offline/index.html')).href
const missing = new Set(
  readFileSync(dir + 'conversation-missing.psv', 'utf8')
    .trim()
    .split('\n')
    .map((x) => x.split('|')[1]),
)
process.env.V5_TRACE = dir + 'more-conversation.jsonl'
writeFileSync(process.env.V5_TRACE, '')
const results = [],
  scenarios = []
const scenario = (name, route, run, width = 1440) => scenarios.push({ name, route, run, width })
const file = (name, n = 48) => ({ name, mimeType: 'text/plain', buffer: Buffer.alloc(n, 65) })
const browser = await launch()
const checkPath = dir + 'more-conversation-check.json'
async function execute({ name, route, run, width }) {
  const p = await browser.newPage(
    { viewport: { width, height: width === 390 ? 844 : 860 } },
    '会话补验 ' + name,
  )
  const errors = [],
    touched = new Set()
  p.on('pageerror', (e) => errors.push(e.message))
  p.setDefaultTimeout(3100)
  const by = (id) => p.locator('[data-audit="' + id + '"]')
  const button = (text, base = p) => base.getByRole('button', { name: text, exact: true }).first()
  const fire = async (id, action = 'click', value) => {
    const target = by(id).first()
    await target[action](value)
    if (missing.has(id)) touched.add(id)
  }
  const fill = (id, v) => fire(id, 'fill', v)
  const after = (id) => touched.add(id)
  const go = async (route) => {
    await p.goto(url + '#/' + route)
    await p.locator('main').first().waitFor()
  }
  const has = async (s) => p.getByText(s, { exact: false }).first().waitFor()
  const send = async (text) => {
    await p.getByLabel('输入消息', { exact: true }).fill(text)
    await button('发送消息').click()
  }
  const wait = async (pattern) => p.waitForURL(pattern)
  const modal = p.locator('dialog[open]').last()
  try {
    await go(route)
    const actual = await run({ p, by, button, fire, fill, after, go, has, send, wait, modal })
    assert.deepEqual(errors, [])
    assert.ok(touched.size)
    results.push({ name, ok: true, actual, ids: [...touched] })
    console.log('PASS', name, ...touched)
  } catch (e) {
    console.error(
      name,
      e.message.slice(0, 420),
      (
        await p
          .locator('body')
          .innerText()
          .catch(() => '')
      ).slice(-360),
    )
    results.push({
      name,
      ok: false,
      actual:
        '未满足断言或指定入口未出现，停在 ' +
        p.url().split('#').at(-1) +
        '，' +
        (e.message.split('\n')[0] + ' ' + errors.join(' ')).slice(0, 165),
      ids: [...touched],
    })
  } finally {
    await p.close()
    writeFileSync(checkPath, JSON.stringify(results, null, 2) + '\n')
  }
}
scenario('附件移除与六份限制', 'home', async ({ p, by, fire, has }) => {
  await fire('home-251-17', 'setInputFiles', [file('清单.txt'), file('说明.md', 31000)])
  await has('本地附件已添加')
  assert.equal(await by('home-206-19').count(), 2)
  await fire(
    'home-251-17',
    'setInputFiles',
    Array.from({ length: 5 }, (_, i) => file('补充' + i + '.txt')),
  )
  await has('演示最多保留 6 份附件')
  assert.equal(await by('home-206-19').count(), 2)
  await fire('home-206-19')
  await p.reload()
  assert.deepEqual(await by('home-206-19').allTextContents(), ['说明.md'])
  return '小文件与 31000 字节文件均显示名称，追加五份时整批被拒绝，移除首份并刷新后仅留说明.md。'
})
scenario('会话多选附件超限', 'main', async ({ fire, by, has }) => {
  await fire('chat-581-11', 'setInputFiles', [file('工单.txt'), file('过大.txt', 1048577)])
  await has('单个附件限 1 MB')
  await has('工单.txt')
  assert.equal(await by('chat-506-5').count(), 1)
  assert.match(await by('chat-506-5').innerText(), /工单/)
  return '多选工单和超过 1 MiB 的文件，界面说明超限，输入区只留工单。'
})
scenario('接收方搜索装饰与焦点', 'home', async ({ p, by, button, after }) => {
  await button('自动选择').click()
  const icon = by('home-286-19'),
    input = by('home-287-19')
  await icon.waitFor()
  assert.equal(await icon.evaluate((e) => e.localName), 'svg')
  assert.ok(await input.evaluate((e) => document.activeElement === e))
  const [a, b] = await Promise.all([icon.boundingBox(), input.boundingBox()])
  assert.ok(a.x < b.x && Math.abs(a.y + a.height / 2 - b.y - b.height / 2) < 5)
  await icon.click()
  await input.fill('经营分析')
  await button('经营分析团队 · 公共讨论').waitFor()
  after('home-286-19')
  return '放大镜是与输入框垂直居中的图标，弹层初始焦点在输入框，点击图标没有提交，搜索经营分析显示团队。'
})
scenario(
  '移动导航遮罩与键盘关闭',
  'home',
  async ({ p, by, fire, button }) => {
    const f = p.getByLabel('输入工作内容')
    await f.fill('保留移动端草稿')
    await button('展开导航').click()
    await fire('main-300-17', 'click', { position: { x: 380, y: 320 } })
    await by('main-300-17').waitFor({ state: 'hidden' })
    await button('展开导航').click()
    await p.keyboard.press('Escape')
    await by('main-300-17').waitFor({ state: 'hidden' })
    assert.equal(await f.inputValue(), '保留移动端草稿')
    return '390 像素宽度下，点遮罩及按 Esc 均关闭侧栏，原工作台草稿完整保留。'
  },
  390,
)
scenario('搜索弹窗焦点与点击外部', 'home', async ({ p, button, by, after }) => {
  const op = button('全局搜索')
  await op.click()
  const d = by('ui-160-5')
  await d.waitFor()
  assert.ok(
    await d.evaluate((e) => e.contains(document.activeElement) && document.activeElement.tagName === 'INPUT'),
  )
  await p.keyboard.press('Tab')
  assert.ok(await d.evaluate((e) => e.contains(document.activeElement)))
  await p.keyboard.press('Escape')
  assert.ok(await op.evaluate((e) => document.activeElement === e))
  await op.click()
  await p.mouse.click(15, 15)
  await d.waitFor({ state: 'hidden' })
  after('ui-160-5')
  return '搜索弹窗自动聚焦输入框，Tab 留在窗口内，Esc 关闭后焦点回原按钮，再次打开点击遮罩可关闭。'
})
scenario('剪贴板不可用的手动复制入口', 'home', async ({ p, by, button, after }) => {
  // Emulate a browser with no clipboard support. Never call the system clipboard.
  await p.addInitScript(() => Object.defineProperty(navigator, 'clipboard', { value: undefined }))
  await p.reload()
  assert.ok(await p.evaluate(() => navigator.clipboard === undefined))
  await button('我的反馈').click()
  await by('home-413-9').fill('离线补验的反馈片段')
  await button('保存反馈').click()
  await button('复制全部').click()
  const f = by('home-458-22')
  await f.focus()
  assert.ok(
    await f.evaluate(
      (e) =>
        e.readOnly &&
        e.selectionStart === 0 &&
        e.selectionEnd === e.value.length &&
        e.value.includes('离线补验的反馈片段'),
    ),
  )
  after('home-458-22')
  return '隔离页模拟无剪贴板能力，触发备用文本框，反馈全文只读且聚焦后自动全选，未读写系统剪贴板。'
})
for (const task of [true, false])
  scenario(task ? '进度卡直达任务' : '进度卡进入任务中心', 'main', async ({ send, fire, by, wait, p }) => {
    await send('汇总一下我当前的协作进展')
    await by('chat-97-11').first().waitFor()
    const title = (await by('chat-97-11').first().innerText()).split('\n')[0].trim()
    await fire(task ? 'chat-97-11' : 'chat-108-11')
    if (task) {
      await wait(/(?:task-|#\/task\/)/)
      assert.ok((await p.locator('main').innerText()).includes(title), title)
      return '私人助理列出可见任务，点击第一项后进入该任务，标题匹配“' + title + '”。'
    }
    await wait(/#\/tasks$/)
    return '进度卡底部的全部协作任务进入任务中心，未打开新建表单。'
  })
for (const kind of ['私聊', '委托', '转交'])
  scenario('专家推荐与' + kind, 'main', async ({ p, by, fire, fill, send, wait, has }) => {
    const question = '我想评估数据库选型，帮我找一位专家'
    await send(question)
    await by('chat-119-9').waitFor()
    if (kind === '私聊') {
      await fire('chat-119-9')
      await wait(/#\/bot\/dbot/)
      assert.ok(!(await p.locator('.thread').innerText()).includes(question))
      return '开始对话进入数据库专家独立私聊，原助理问题没有自动带入。'
    }
    if (kind === '委托') {
      await fire('chat-122-9')
      await p.locator('.wk-sheet').waitFor()
      assert.match(await p.locator('.wk-sheet').innerText(), /数据库专家/)
      await p.keyboard.press('Escape')
      return '打开新建任务表单并显示数据库专家，未提交任务。'
    }
    await fire('chatV5Cards-64-11')
    assert.equal(await by('chatV5Cards-45-11').inputValue(), question)
    await fill('chatV5Cards-45-11', ' ')
    assert.ok(await by('chatV5Cards-52-13').isDisabled())
    await fire('chatV5Cards-59-13')
    assert.ok(p.url().includes('#/main'))
    await fire('chatV5Cards-64-11')
    await fill('chatV5Cards-45-11', '请比较迁移成本')
    await fire('chatV5Cards-52-13')
    await wait(/#\/bot\/dbot/)
    await has('请比较迁移成本')
    assert.ok(!(await p.locator('.thread').innerText()).includes(question))
    return '预填最近问题，空白禁止确认，取消留在助理对话。重新确认后专家只收到改写的迁移问题。'
  })
scenario('助理草稿取消及创建回链', 'main', async ({ p, send, fire, by, button, wait, has }) => {
  await send('帮我组建一个产品评审专家团，邀请产品、体验和架构成员')
  await fire('chat-167-13')
  await has('已取消')
  await send('创建一个负责竞品研究的 Bot')
  await fire('chat-164-13')
  await by('directory-594-9').first().fill('本地验收竞品助手')
  await button('预览配置').click()
  await button('确认创建 Bot').click()
  await wait(/#\/bot\//)
  const target = p.url()
  await p.goBack()
  await fire('chat-179-9')
  await wait(/#\/bot\//)
  assert.equal(p.url(), target)
  return '团队草稿取消后标明已取消，Bot 草稿改名并创建，回到助理点已创建卡片后进入相同 Bot。'
})
for (const kind of ['先讨论', '编辑详情', '取消'])
  scenario('自然语言任务' + kind, 'team/sales', async ({ p, send, by, fire, fill, has, wait }) => {
    await send('按品类找原因，明早给我一页报告')
    await fill('chatV5Cards-227-7', ' ')
    assert.ok(await by('chatV5Cards-255-13').isDisabled())
    const target = '按品类复核退货原因并出具报告'
    await fill('chatV5Cards-227-7', target)
    if (kind === '取消') {
      await fire('chatV5Cards-264-11')
      await has('已略过')
      assert.ok(p.url().endsWith('/sales'))
      return '修改任务建议后取消，卡片显示已略过并留在公共讨论。'
    }
    if (kind === '编辑详情') {
      await fire('chatV5Cards-260-13')
      assert.equal(await p.getByLabel('任务目标', { exact: true }).last().inputValue(), target)
      await p.locator('.wk-sheet').waitFor()
      return '清空目标后禁止先讨论，重新输入后进入手工任务表单并保留新目标。'
    }
    await fire('chatV5Cards-255-13')
    await wait(/#\/team\/sales\/task-/)
    await has('讨论中')
    await has(target)
    return '修改目标后选择先讨论，进入独立任务会话，任务状态为讨论中。'
  })
for (const cancel of [false, true])
  scenario(
    '转交团队' + (cancel ? '取消' : '选择性发送与回链'),
    'home',
    async ({ p, button, fire, fill, by, has, wait }) => {
      await fire('home-251-17', 'setInputFiles', [file('可共享.txt'), file('保留私聊.txt')])
      await has('可共享.txt')
      await button('引用资源').click()
      const ref = (await by('home-304-27').first().innerText()).trim()
      await by('home-304-27').first().click()
      await p.getByLabel('输入工作内容').fill('华东退货率本周是多少？仅限内部的备注')
      await button('发送').click()
      const compose = by('chatV5Cards-363-7')
      await compose.waitFor()
      assert.match(await compose.inputValue(), /仅限内部/)
      await fill('chatV5Cards-363-7', ' ')
      assert.ok(await by('chatV5Cards-378-9').isDisabled())
      await fill('chatV5Cards-363-7', '查询上周华东退货率')
      assert.equal(await by('chatV5Cards-372-11').count(), 2)
      assert.ok(!(await by('chatV5Cards-372-11').first().isChecked()))
      assert.ok(!(await by('chatV5Cards-366-11').isChecked()))
      await fire('chatV5Cards-366-11')
      await fire('chatV5Cards-372-11')
      if (cancel) {
        await fire('chatV5Cards-381-9')
        await has('已取消，内容仍在私人对话中')
        assert.ok(p.url().includes('#/main'))
        return '转交表单默认未勾选，选取资料和附件后取消，助理卡片提示内容留在私人对话。'
      }
      await fire('chatV5Cards-378-9')
      await wait(/#\/team\/sales/)
      const thread = p.locator('.thread')
      await thread.getByText('查询上周华东退货率', { exact: true }).waitFor()
      const text = await thread.innerText()
      assert.ok(
        text.includes('可共享.txt') &&
          text.includes(ref) &&
          !text.includes('保留私聊.txt') &&
          !text.includes('仅限内部'),
        text,
      )
      await p.goBack()
      await fire('chatV5Cards-342-7')
      await wait(/#\/team\/sales/)
      assert.equal(await thread.getByText('查询上周华东退货率', { exact: true }).count(), 1)
      return '空正文禁发，经营分析团队只看到修改的摘要、所选资料与一份附件，返回已发送链接无重复消息。仅离线示例。'
    },
  )
scenario('跨团队咨询插入提及', 'team/sprint', async ({ p, button, fire }) => {
  await button('查看成员').click()
  const f = p.getByLabel('输入消息', { exact: true })
  await f.fill('请复核 ')
  await fire('chatV5People-316-11')
  assert.equal(await f.inputValue(), '请复核 @平台研发团队 ')
  assert.ok(!(await p.locator('.thread').innerText()).includes('请复核 @平台研发团队'))
  return '研发小队点击固定的协作团队后在原草稿追加 @平台研发团队，没有直接发出。'
})
for (const accept of [true, false])
  scenario(
    '示例团队邀请' + (accept ? '接受' : '拒绝'),
    'team/sales',
    async ({ p, by, button, fire, after, go, wait, has }) => {
      await button('查看成员').click()
      await button('添加成员').click()
      const area = by('chatV5People-243-13')
      await area.locator('strong').first().click()
      await area.locator('.catalog-scroll button').filter({ hasText: '陈研' }).click()
      assert.match(await area.innerText(), /成员 · 4/)
      after('chatV5People-243-13')
      await button('确认更新成员').click()
      await has('待接受')
      await button('模拟环境').click()
      await by('main-463-13').filter({ hasText: '陈研' }).click()
      await wait(/#\/home/)
      await go('teams')
      await fire(accept ? 'directory-122-13' : 'directory-116-13')
      if (accept) {
        await wait(/#\/team\/sales/)
        await has('陈研 已加入团队')
        await p.reload()
        await has('陈研 已加入团队')
        return '经营分析团队添加陈研后进入待接受，切换到陈研接受，进入公共讨论看到加入消息，刷新仍可见。'
      }
      await p.reload()
      assert.equal(await by('directory-122-13').count(), 0)
      await by('directory-225-9').filter({ hasText: '已加入' }).click()
      assert.ok(!(await p.locator('main').innerText()).includes('经营分析团队'))
      return '添加陈研后切换模拟身份拒绝，刷新邀请消失，已加入中未出现经营分析团队。'
    },
  )
scenario('个人记忆迁移预览与删除', 'main', async ({ p, button, fire, send, has, by, go }) => {
  await send('记住交接材料使用两段摘要')
  await button('记住').click()
  await has('已记住，仅你可见')
  await go('personal')
  await p.getByLabel('私人助理来源').selectOption('ux')
  assert.ok(!(await by('home-546-13').isChecked()))
  await fire('home-546-13')
  await p.locator('li').filter({ hasText: '交接材料使用两段摘要' }).waitFor()
  await fire('home-546-13')
  await button('取消').click()
  await go('main')
  await button('协作详情').click()
  await fire('chatV5Cards-307-13')
  assert.match(await p.locator('.chat-memory').innerText(), /在聊天中说/)
  return '个人偏好确认后可从更换助理页勾选预览。取消迁移，回原助理删除最后一条记忆后显示空态。'
})
scenario('模拟试聊及模板另存复用', 'bots', async ({ p, button, fire, fill, has, by, go }) => {
  await button('添加 Bot').click()
  await by('directory-819-15').filter({ hasText: '手动创建' }).click()
  await by('directory-594-9').nth(0).fill('归档校对助手')
  await by('directory-594-9').nth(1).fill('校对交接清单')
  await button('预览配置').click()
  await fill('directory-1208-15', '检查交班记录')
  await fire('directory-1218-13')
  await has('未调用真实服务')
  await has('检查交班记录')
  await fill('directory-1208-15', '重新检查')
  assert.ok(!(await p.locator('main').innerText()).includes('未调用真实服务'))
  await fire('directory-1256-13')
  await has('已保存，可在')
  await button('返回修改').last().click()
  await button('取消').click()
  await go('bots')
  await p.reload()
  await by('directory-225-9').filter({ hasText: '模板' }).click()
  await fire('directory-324-28')
  assert.equal(await by('directory-594-9').first().inputValue(), '归档校对助手')
  assert.equal(await by('directory-594-9').nth(1).inputValue(), '校对交接清单')
  return '试聊标明模拟，改问题后隐藏旧回答。未创建 Bot 即保存模板，刷新后可套用并回填名称和职责。'
})
scenario(
  '团队表单成员职责资源与改进',
  'team/sales',
  async ({ p, button, by, fire, after, has, go, wait }) => {
    const edit = async () => {
      await button('查看成员').click()
      await button('团队设置').click()
    }
    const tab = async (text) => by('directory-921-15').filter({ hasText: text }).click()
    await edit()
    const area = by('directory-967-21')
    await area.locator('strong').first().click()
    const candidate = area.locator('.catalog-scroll button').filter({ hasText: '开发工程师' })
    await candidate.click()
    assert.match(await area.innerText(), /成员 · 4/)
    await candidate.click()
    assert.match(await area.innerText(), /成员 · 3/)
    after('directory-967-21')
    await tab('协作与资源')
    const roles = by('directory-1050-21')
    await fire('directory-1050-21', 'fill', '维护分析结论')
    await roles.nth(1).fill('复核数据口径')
    const asset = by('directory-864-11').first()
    const title = (await asset.innerText()).split('\n')[0]
    await asset.click()
    await tab('基础信息')
    await tab('协作与资源')
    assert.equal(await roles.first().inputValue(), '维护分析结论')
    assert.equal(await roles.nth(1).inputValue(), '复核数据口径')
    await button('预览配置').click()
    await button('保存新版本').click()
    await wait(/#\/team\/sales/)
    await p.reload()
    await by('chatPanels-420-7').filter({ hasText: '资源' }).click()
    await fire('chatPanels-441-15')
    await wait(/#\/assets\//)
    await has(title)
    await go('team/sales')
    await edit()
    await tab('协作与资源')
    assert.equal(await roles.first().inputValue(), '维护分析结论')
    await tab('持续改进')
    await fire('directory-1106-19')
    await wait(/#\/evolution/)
    return '在团队设置增减成员后计数恢复，分别修改两人职责并保存一项资源，刷新后可打开关联资料，职责仍保留，改进记录跳转成功。'
  },
)
scenario('停用专家与重新启用', 'bots', async ({ p, by, fire, button, modal, has, go }) => {
  const row = p.locator('.directory-row').filter({ hasText: '体验设计师' }).first()
  await button('详情', row).click()
  await by('directory-500-15').click()
  await button('停用', modal).click()
  await by('directory-225-9').filter({ hasText: '已停用' }).click()
  await fire('directory-140-11')
  await p.reload()
  await button('开始对话', row).waitFor()
  return '停用体验设计师后从已停用分类重新启用，刷新恢复开始对话入口。'
})
scenario('助理来源停用后的恢复入口', 'personal', async ({ p, button, by, fire, go, modal, wait }) => {
  await p.getByLabel('私人助理来源').selectOption('ux')
  await button('确认更换').click()
  await go('bots')
  await button('详情', p.locator('.directory-row').filter({ hasText: '体验设计师' }).first()).click()
  await by('directory-500-15').click()
  await button('停用', modal).click()
  await go('main')
  await fire('chat-848-15')
  await wait(/#\/personal/)
  assert.ok(await p.getByLabel('私人助理来源').isVisible())
  return '更换来源后停用体验设计师，私人助理出现更换 Bot 入口，点击直达可重选来源的个人偏好。'
})
scenario('公共讨论已分享成果回链', 'artifacts', async ({ p, by, button, fire, go, modal, has, wait }) => {
  await by('workDetail-1279-5').filter({ hasText: '已验收' }).first().click()
  await button('分享').click()
  const target = p.url()
  await p.getByLabel('接收 Team').selectOption('sales')
  await button('确认分享').click()
  await has('已分享至经营分析团队')
  await go('team/sales')
  await fire('chat-329-21')
  await wait(/#\/artifact\//)
  assert.equal(p.url(), target)
  return '示例已验收成果分享给经营分析团队，点击公共讨论中的打开成果返回同一版本的详情地址。'
})
scenario('滚动返回最新消息', 'main', async ({ p, send, fire, by }) => {
  await send('汇总一下我当前的协作进展')
  await by('chat-108-11').waitFor()
  await send('我参与的任务进展怎么样了？')
  await by('chat-108-11').nth(1).waitFor()
  const list = p.locator('.thread')
  await p.setViewportSize({ width: 1250, height: 560 })
  await list.evaluate((e) => {
    e.scrollTop = e.scrollHeight
  })
  await p.waitForFunction(() => document.querySelector('.thread').scrollTop > 120)
  await list.evaluate((e) => {
    e.scrollTop = 0
  })
  await fire('chat-413-11')
  await by('chat-413-11').waitFor({ state: 'hidden' })
  assert.ok(await list.evaluate((e) => e.scrollHeight - e.scrollTop - e.clientHeight < 3))
  return '长消息上滚后出现最新消息按钮，点击滚到底部并隐藏按钮。'
})
try {
  const queue = [...scenarios]
  await Promise.all(
    Array.from({ length: 4 }, async () => {
      while (queue.length) await execute(queue.shift())
    }),
  )
  results.sort(
    (a, b) => scenarios.findIndex((x) => x.name === a.name) - scenarios.findIndex((x) => x.name === b.name),
  )
  writeFileSync(checkPath, JSON.stringify(results, null, 2) + '\n')
  const checked = new Set(results.filter((x) => x.ok).flatMap((x) => x.ids))
  console.log(
    '通过场景',
    results.filter((x) => x.ok).length,
    '覆盖控件',
    checked.size,
    '待验证',
    [...missing].filter((x) => !checked.has(x)),
  )
  if (results.some((x) => !x.ok)) process.exitCode = 1
} finally {
  await browser.close()
}
