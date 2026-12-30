import { launch, url as defaultUrl } from './browser.mjs'
import { pathToFileURL } from 'node:url'
import { resolve } from 'node:path'
import assert from 'node:assert/strict'
import { writeFileSync, mkdirSync } from 'node:fs'
const url = process.env.CIMI_REBUILT ? pathToFileURL(resolve('test-results/offline/index.html')).href : defaultUrl
const browser = await launch(),
  results = [],
  errors = []
const v = browser.version()
mkdirSync('test-results', { recursive: true })
async function scenario(title, fn, w = 1366, h = 820) {
  const p = await browser.newPage({ viewport: { width: w, height: h } })
  p.setDefaultTimeout(5000)
  const issues = []
  p.on('pageerror', (e) => issues.push(e.message))
  p.on('console', (m) => {
    if (m.type() === 'error' || m.type() === 'warning') issues.push(m.text().slice(0, 300))
  })
  const $ = (s) => p.locator(s),
    dialog = $('dialog[open]').last()
  const btn = (name, el = p) => el.getByRole('button', { name, exact: true }).first()
  const click = (text, el = p) => el.getByText(text, { exact: true }).first().click()
  const confirm = async (label) => btn(label, dialog).click()
  const main = async () => await $('main').innerText()
  const has = async (text) => assert((await main()).includes(text), '页面应包含 ' + text)
  const to = async (route) => {
    await p.goto(url + '#/' + route)
    await p.locator('.main-area').waitFor()
    await p.waitForTimeout(90)
  }
  const send = async (text) => {
    await $('textarea[aria-label="输入消息"]').fill(text)
    await btn('发送消息').click()
    await $('.thread').waitFor()
  }
  const close = async () => {
    await p.keyboard.press('Escape')
    await p.waitForTimeout(60)
  }
  const profile = async (name) => {
    await click('模拟环境')
    await dialog.getByRole('button').filter({ hasText: name }).click()
  }
  try {
    await fn({ p, $, dialog, btn, click, confirm, main, has, to, send, close, profile })
    assert.deepEqual(issues, [])
    results.push(title)
    console.log('PASS', title)
  } catch (e) {
    await p.screenshot({ path: 'test-results/' + title.split(' ')[0] + '.png' })
    console.error(
      'FAIL',
      title,
      e.stack.slice(0, 720),
      issues,
      (await p.locator('body').innerText()).slice(-420),
    )
    errors.push(title)
  } finally {
    await p.close()
  }
}
const tests = [
  () =>
    scenario('A0 工作台自动选择与私人助理', async ({ $, btn, to, p }) => {
      await to('home')
      await btn('查进度').click()
      await btn('发送').click()
      await p.waitForURL(/#\/main/)
      await $('.thread')
        .getByText(/我参与的任务进展/)
        .waitFor()
      await btn('工作台').click()
      assert.equal(await $('.desk-box textarea').inputValue(), '')
    }),
  () =>
    scenario('A3 更换私人助理来源，保留历史和独立 Bot 会话', async ({ p, $, btn, to, send, has }) => {
      await to('main')
      await send('介绍一下')
      await $('.thread')
        .getByText(/你好，我可以/)
        .waitFor()
      await to('personal')
      await p.getByLabel('私人助理来源').selectOption('ux')
      assert(!(await p.getByRole('checkbox', { name: /带入当前助理/ }).isChecked()))
      await btn('确认更换').click()
      await to('main')
      await has('介绍一下')
      await send('你好')
      await $('.thread')
        .getByText(/我使用「体验设计师」/)
        .waitFor()
      await to('bot/ux')
      assert(!(await $('.thread').innerText()).includes('介绍一下'))
    }),
  () =>
    scenario('A1 指定团队无需助手转发，普通查询不建任务', async ({ p, $, btn, to, has }) => {
      await to('home')
      await btn('自动选择').click()
      await btn('经营分析团队 · 公共讨论').click()
      await $('.desk-box textarea').fill('上周华东退货率是多少？')
      await btn('发送').click()
      await p.waitForURL(/#\/team\/sales$/)
      await $('.thread').getByText(/4\.2%/).waitFor()
      assert.equal(await $('.team-task-link').count(), 0)
      await btn('Main Bot').click()
      assert(!(await $('main').innerText()).includes('上周华东退货率'))
    }),
  () =>
    scenario(
      'A2 首次发送、刷新中断、恢复与快捷搜索',
      async ({ p, $, click, btn, to, send, main }) => {
        await to('main')
        await send('找一位数据库专家')
        await p.reload()
        await click('继续')
        await p.getByText('开始对话', { exact: true }).waitFor()
        await btn('全局搜索').click()
        await $('dialog input').fill('数据库')
        await p.keyboard.press('Enter')
        await p.waitForURL(/#\/bot\/dbot$/)
        assert.equal(await $('dialog').count(), 0)
        await $('.composer textarea').fill('未发送的草稿')
        await to('tasks')
        await to('bot/dbot')
        assert.equal(await $('.composer textarea').inputValue(), '未发送的草稿')
        await p.reload()
        assert.equal(await $('.composer textarea').inputValue(), '未发送的草稿')
      },
      390,
      844,
    ),
  () =>
    scenario('B1 团队独立创建页与 Bot 的三种来源', async ({ p, $, btn, to, has }) => {
      await to('home')
      await btn('创建 Team').click()
      await has('团队名称')
      await has('预览配置')
      assert.equal(await $('dialog[open]').count(), 0)
      await btn('创建 Bot').click()
      await has('从 Agent Hub 添加')
      await has('手动创建')
    }),
  () =>
    scenario('B2 固定公共讨论与历史讨论入口', async ({ p, $, btn, to, close }) => {
      await to('team/sprint')
      assert.equal(await $('.side-threads').getByText('公共讨论').count(), 1)
      await btn('讨论记录').click()
      assert.equal(await btn('新建专题讨论').count(), 0)
      await close()
      await $('.composer textarea').fill('公共讨论草稿')
      await btn('经营分析团队').click()
      assert.equal(await $('.composer textarea').inputValue(), '')
      await to('team/sprint')
      assert.equal(await $('.composer textarea').inputValue(), '公共讨论草稿')
    }),
  () =>
    scenario('B3 开始讨论、确认执行和回到同一任务', async ({ p, $, to, btn, has }) => {
      await to('team/sales')
      await btn('创建任务').click()
      await btn('先讨论').click()
      await p.getByLabel('任务目标', { exact: true }).fill('整理经营趋势摘要')
      await btn('创建任务', $('.wk-sheet')).click()
      await has('讨论中')
      const original = p.url()
      await btn('开始执行').click()
      await has('执行中')
      await $('.public-link').click()
      await $('.team-task-link').filter({ hasText: '整理经营趋势摘要' }).click()
      assert.equal(p.url(), original)
    }),
  () =>
    scenario('B4 自然语言生成任务、查询进度和确认新增工作', async ({ p, $, to, send, btn, has }) => {
      await to('team/sales')
      await send('上周华东退货率是多少？')
      await $('.thread').getByText(/4\.2%/).waitFor()
      await send('按品类找原因，明早给我一页报告')
      await btn('立即执行').click()
      await p.waitForURL(/#\/team\/sales\/task-/)
      await send('现在到哪了？再补一个上周对比')
      await btn('本次加入').click()
      await has('上周对比')
      await btn('模拟执行并提交').click()
      await has('本次提交')
    }),
  () =>
    scenario('C1 项目委托、受理、独立子任务交付和回传', async ({ p, $, to, btn, click, has }) => {
      await to('team/sprint/task-T-101')
      await click('保存收藏顺序', $('.wk-sidebar'))
      await btn('拆分子任务或委托团队').click()
      await btn('确认委托').click()
      await has('待受理')
      await btn('模拟受理').click()
      await has('执行中')
      await btn('打开子任务').click()
      assert(p.url().endsWith('task-T-102'))
      for (const name of ['模拟执行并提交', '运行验证', '独立复核', '模拟复核通过', '验收通过', '确认验收'])
        await btn(name).click()
      await has('已完成')
      await to('team/sprint/task-T-101')
      await btn('接收结果').click()
      await has('执行中')
    }),
  () =>
    scenario('C2 预览指定成果同时撰写消息', async ({ p, $, to, btn, has }) => {
      await to('home')
      await $('.digest-line').filter({ hasText: '待验收' }).first().click()
      await has('本次提交')
      await has('走查结论')
      await $('.composer textarea').fill('保留前一版结论')
      await btn('上下文').click()
      await btn('文件与成果').click()
      assert.equal(await $('.composer textarea').inputValue(), '保留前一版结论')
      await has('走查结论')
    }),
  () =>
    scenario('C3 两个独立会话的草稿、查询和返回', async ({ p, $, to, send, has }) => {
      await to('team/sprint/task-w4')
      await send('现在进度如何？')
      await $('.thread').getByText('现在进度如何？', { exact: true }).waitFor()
      await $('.composer textarea').fill('接口兼容草稿')
      await $('.side-threads button').filter({ hasText: '未读数同步' }).click()
      assert.equal(await $('.composer textarea').inputValue(), '')
      assert(!(await $('.thread').innerText()).includes('现在进度如何'))
      await to('tasks')
      await $('.wk-trow').filter({ hasText: '接口重构' }).click()
      assert(p.url().endsWith('task-w4'))
      await p.reload()
      await $('main').waitFor()
      await has('现在进度如何')
      assert.equal(await $('.composer textarea').inputValue(), '接口兼容草稿')
    }),
  () =>
    scenario(
      'C4 手机展开任务图与返回输入框',
      async ({ p, $, to, btn }) => {
        await to('team/sprint/task-T-101')
        if (await btn('显示任务详情').isVisible()) await btn('显示任务详情').click()
        await $('.wk-sidebar').waitFor()
        await btn('关闭任务详情').click()
        await $('.composer textarea').fill('继续讨论')
      },
      390,
      844,
    ),
  () =>
    scenario('D1 机密内容隔离与搜索范围', async ({ p, $, btn, to, profile, main }) => {
      await to('home')
      await profile('顾言')
      await btn('全局搜索').click()
      await $('dialog input').fill('用户反馈周报 · 第 26 期')
      await $('dialog').getByText('未找到可查看的内容').waitFor()
      await $('dialog input').fill('受限数据导出审查')
      await $('dialog').getByText('未找到可查看的内容').waitFor()
      await p.keyboard.press('Escape')
      await to('team/secure/task-w10')
      assert(!(await main()).includes('受限数据导出审查'))
    }),
  () =>
    scenario('D2 已读不消除待办、批准后联动消除', async ({ p, $, btn, to, has }) => {
      await to('home')
      await btn('通知').click()
      await btn('全部标为已读').click()
      const pending = $('.digest-line.decision').filter({ hasText: '新手引导访谈记录授权' })
      await pending.click()
      await btn('处理审批').click()
      await btn('批准本次操作').click()
      await has('执行中')
      await to('home')
      assert.equal(await pending.count(), 0)
      assert.match(await $('.digest').innerText(), /新手引导访谈记录授权\s+用户研究组\s+执行中/)
    }),
  () =>
    scenario('D3 临时创建和共享预览', async ({ p, $, btn, to, has }) => {
      await to('team/sprint/task-T-101')
      await btn('成员').click()
      await btn('邀请协助').click()
      await has('对方会看到')
      await btn('创建临时 Bot').click()
      await p.getByLabel('临时 Bot 名称').fill('键盘体验专家')
      await p.getByLabel('参与职责').fill('核对星标交互')
      await btn('创建并加入').click()
      await has('临时成员')
      await to('team/sprint/task-w4')
      await btn('成员').click()
      assert(!(await $('.wk-sidebar').innerText()).includes('键盘体验专家'))
    }),
  () =>
    scenario('D4 工作空间切换保留个人偏好和私有草稿', async ({ p, $, to, btn, click, main }) => {
      await to('personal')
      await p.getByLabel('工作台称呼').fill('林越')
      await to('home')
      await $('.desk-box textarea').fill('只在研发中心')
      await click('产品研发中心')
      await click('运营与分析团队')
      assert((await main()).includes('林越'))
      assert.equal(await $('.desk-box textarea').inputValue(), '')
      assert(!(await main()).includes('新手引导访谈记录授权'))
      await click('运营与分析团队')
      await click('产品研发中心')
      assert.equal(await $('.desk-box textarea').inputValue(), '只在研发中心')
    }),
  () =>
    scenario('D5 邀请接受与治理统计', async ({ p, $, to, btn, click, has }) => {
      await to('settings')
      await btn('邀请成员').click()
      await $('dialog input').first().fill('沈清')
      await btn('发送邀请').click()
      await has('等待接受')
      await btn('模拟接受').click()
      await has('工作空间成员 · 5')
      await click('运行与效能')
      await click('交付效能')
      await has('目标交付成功率')
      await has('未知')
    }),
  () =>
    scenario('E 事件去重、门禁失败、自动化暂停和恢复', async ({ p, $, to, dialog, click, confirm, has }) => {
      await to('routines')
      await click('新增工单分类与分流')
      await click('模拟事件、重复触发与异常')
      await click('触发事件')
      await click('触发事件')
      await has('已去重')
      await click('模拟门禁失败')
      await has('失败')
      await click('暂停')
      if (await dialog.count()) await dialog.locator('.dialog-actions button').last().click()
      await has('已暂停')
      await $('main button')
        .filter({ hasText: /恢复|启用/ })
        .first()
        .click()
      if (await dialog.count()) await dialog.locator('.dialog-actions button').last().click()
      await has('已启用')
    }),
  () =>
    scenario('E1 设置搜索与本人消息位置', async ({ p, $, btn, to, has }) => {
      await to('settings')
      await p.getByPlaceholder('搜索设置').fill('会话')
      await $('.adm-nav').getByText('个人偏好', { exact: true }).click()
      await p.getByLabel('我的消息也显示在左侧').check()
      await to('team/sprint/task-T-101')
      assert.equal(
        await $('.same-side .message.mine')
          .first()
          .evaluate((e) => getComputedStyle(e).flexDirection),
        'row',
      )
      await has('保存收藏顺序')
    }),
  () =>
    scenario('E2 自动化仅提醒与原始事件', async ({ p, $, to, btn, click, has }) => {
      await to('routine/routine2')
      await btn('编辑').click()
      await $('dialog label')
        .filter({ hasText: '触发后' })
        .locator('select')
        .selectOption({ label: '只提醒我' })
      await $('dialog .dialog-actions button').last().click()
      await btn('立即运行').click()
      await has('已提醒')
      await btn('通知').click()
      await click('其他动态')
      assert((await $('dialog').innerText()).includes('新增工单分类与分流'))
    }),
  () =>
    scenario('F 服务调用、受限委托与交接', async ({ p, $, to, dialog, click, confirm, has }) => {
      await to('services')
      await click('模拟调用')
      await click('委托任务', dialog)
      await dialog.locator('textarea').fill('分析脱敏后的用户反馈')
      await confirm('发起任务')
      await confirm('查看任务')
      await click('概览')
      await has('Cimi Pack')
      await click('任务管理')
      await click('委托专项检查')
      await $('main textarea').first().fill('仅共享匿名标签示例')
      await click('发起委托')
      await confirm('委托检查')
      await click('模拟交接')
      await has('已完成')
    }),
  () =>
    scenario('G 等待本地环境与重新上线', async ({ p, $, to, dialog, click, confirm, has }) => {
      await to('task/w10')
      await has('等待中')
      await to('environments')
      await click('模拟上线')
      await confirm('模拟上线')
      await to('task/w10')
      await has('执行中')
    }),
  () =>
    scenario('H 评测、批准、灰度、发布与回滚', async ({ p, $, to, dialog, click, confirm, has }) => {
      await to('evolution')
      await click('让反馈分类保留原始出处')
      await click('评测候选版本')
      await click('运行模拟评测')
      await has('只读回放')
      await click('查看改进提案')
      for (const [op, action] of [
        ['批准测试版本', '批准测试版本'],
        ['隔离预演', '开始灰度'],
        ['发布 v1.1', '发布新版本'],
        ['回滚至 v1.0', '回滚版本'],
      ]) {
        await click(op)
        await confirm(action)
      }
      await has('已回滚')
    }),
  () =>
    scenario('H3 从任务反馈生成试用预览，不直接修改规则', async ({ p, $, to, btn, send, has }) => {
      await to('team/sprint/task-T-101')
      await send('以后交付前先检查键盘操作')
      await btn('查看持续改进').click()
      await btn('预览试用方案').click()
      await has('反馈来源 · Bot 收藏功能')
      assert.equal(await $('.pilot-box select').first().inputValue(), 'sprint')
      assert(await btn('确认试用').isDisabled())
    }),
  () =>
    scenario('H2 隔离评测、限量试用、自动到期和回退', async ({ p, $, to, btn, has, confirm }) => {
      await to('evolution')
      await btn('试用一项改进').click()
      await p.getByRole('spinbutton').fill('1')
      assert(await btn('确认试用').isDisabled())
      await btn('隔离对比').click()
      await btn('确认试用').click()
      await confirm('开始试用')
      await btn('创建试用任务').click()
      await p.getByLabel('任务目标', { exact: true }).fill('收藏按钮键盘自测')
      await btn('创建任务').click()
      await btn('概览').click()
      await has('试用中的提醒')
      await btn('查看试用').click()
      await has('已试用 1 / 1')
      await has('试用到期')
      await btn('恢复原做法').click()
      await confirm('确认')
      await has('已停止')
    }),
  () =>
    scenario('I 工作台反馈记录与重新打开', async ({ p, $, to, btn, main }) => {
      await to('home')
      await btn('我的反馈').click()
      await $('dialog textarea').fill('检查反馈是否保留')
      await btn('保存反馈').click()
      await p.reload()
      await btn('我的反馈').click()
      assert((await $('dialog').innerText()).includes('检查反馈是否保留'))
    }),
]
const layout = () =>
  scenario('J 桌面、短屏、平板与手机页面边界', async ({ p, $, to }) => {
    const routes = [
      'home',
      'personal',
      'team/sprint/task-T-101',
      'main',
      'bots',
      'teams',
      'bot/pm',
      'team/studio',
      'team/sprint/task-w4',
      'overview',
      'attention',
      'tasks',
      'task/w4/graph',
      'task/w2/verify',
      'artifacts',
      'artifact/aw2',
      'goals',
      'routines',
      'routine/routine1',
      'assets',
      'assets/files',
      'policies',
      'workspaces',
      'settings',
      'services',
      'environments',
      'permissions',
      'eval',
      'evolution',
      'monitor',
    ]
    const overflow = []
    for (const [width, height] of [
      [1440, 900],
      [1280, 720],
      [768, 1024],
      [390, 844],
      [320, 680],
    ]) {
      await p.setViewportSize({ width, height })
      for (const route of routes) {
        await to(route)
        const result = await p.evaluate(() => {
          const elements = [
            ...document.querySelectorAll(
              'main,.home-work,.home-scroll,.scroll-page,.thread,.thread-column,.page-body,.desk-box',
            ),
          ]
          return elements
            .filter((e) => e.scrollWidth - e.clientWidth > 2)
            .map((e) => e.className + ' +' + (e.scrollWidth - e.clientWidth))
        })
        if (result.length) overflow.push({ width, route, result })
        if (route === 'home' && width > 900)
          assert(
            await $('.rail-scroll').evaluate(
              (e) => e.lastChild.getBoundingClientRect().bottom <= e.getBoundingClientRect().bottom,
            ),
          )
      }
    }
    if (overflow.length) console.log(overflow)
    assert.deepEqual(overflow, [])
  })
const start = new Date()
try {
  for (let i = 0; i < tests.length; i += 3) await Promise.all(tests.slice(i, i + 3).map((fn) => fn()))
  if (!process.env.QUICK) await layout()
} finally {
  await browser.close()
}
const report = [
  '# Cimi Teams V5.0 · 原型回归检查记录',
  '',
  '运行环境为 Chromium ' + v + '，使用 Playwright 逐组建立独立浏览器上下文。',
  '',
  '运行时间为 ' +
    start.toLocaleString('zh-CN', { timeZone: 'Asia/Shanghai' }) +
    '（北京时间）' +
    '，用时 ' +
    Math.round((Date.now() - start.getTime()) / 1000) +
    ' 秒。',
  '',
  '通过 ' + results.length + ' 组，失败 ' + errors.length + ' 组。每组同时检查未捕获异常和控制台警告、错误。',
  '',
  ...results.sort().map((x) => '- 通过 · ' + x),
  ...errors.map((x) => '- 失败 · ' + x),
  '',
  '布局检查在 1440×900、1280×720、768×1024、390×844、320×680 五种窗口检查 30 个入口的正文滚动宽度，包含任务图、工作区和验收页。弹窗及状态变化由相应业务路径分别验证。',
  '',
  '这些检查验证本地交互和示例状态。真实模型、连接器、服务调用、授权执行、费用和产物质量均不在测试范围内。',
].join('\n')
if (!process.env.QUICK) writeFileSync(process.env.CIMI_REBUILT ? 'test-results/测试结果.md' : 'docs/测试结果.md', report)
if (errors.length) process.exitCode = 1
