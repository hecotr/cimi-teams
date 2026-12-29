import { launch, url } from './browser.mjs'
import assert from 'node:assert/strict'
import { writeFileSync, mkdirSync } from 'node:fs'
const browser = await launch(),
  results = [],
  errors = []
const v = browser.version()
mkdirSync('test-results', { recursive: true })
async function scenario(title, fn, w = 1366, h = 820) {
  const p = await browser.newPage({ viewport: { width: w, height: h } })
  p.setDefaultTimeout(3500)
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
    await p.waitForTimeout(80)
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
    scenario(
      'T6 同一小队的机密任务在群内、搜索及直达链接都按身份过滤',
      async ({ p, $, btn, to, confirm, dialog, has, profile }) => {
        await to('team/sprint')
        await btn('创建任务').click()
        await dialog.locator('input').first().fill('仅本人核对的测试任务')
        await dialog.locator('details summary').first().click()
        await dialog.getByRole('checkbox', { name: /机密任务/ }).check()
        await confirm('创建任务')
        const link = p.url()
        await has('仅本人核对的测试任务')
        await $('.public-link').click()
        assert(!(await $('.thread').innerText()).includes('仅本人核对的测试任务'))
        await profile('陆辰')
        await to('team/sprint')
        assert(!(await $('.side-threads').innerText()).includes('仅本人核对的测试任务'))
        await btn('全局搜索').click()
        await dialog.locator('input').fill('仅本人核对的测试任务')
        await dialog.getByText('未找到可查看的内容').waitFor()
        await p.keyboard.press('Escape')
        await p.goto(link)
        await has('无法查看')
      },
    ),
  () =>
    scenario(
      'T7 专题与公共讨论独立，分享摘要始终回到公共讨论',
      async ({ p, $, btn, to, confirm, dialog, has, send }) => {
        await to('team/studio')
        await btn('讨论记录').click()
        await confirm('新建专题讨论')
        await send('只在专题讨论的三月方案')
        const topic = p.url()
        await to('bot/pm')
        await btn('邀请协作').click()
        await dialog.locator('textarea').fill('公开可读的核对摘要')
        await confirm('分享并开始讨论')
        assert(p.url().endsWith('#/team/studio'))
        await has('公开可读的核对摘要')
        assert(!(await $('.thread').innerText()).includes('三月方案'))
        await p.goto(topic)
        await has('只在专题讨论的三月方案')
        assert(!(await $('.thread').innerText()).includes('公开可读的核对摘要'))
        await $('.pin-group .side-link').filter({ hasText: '产品设计专家团' }).click()
        await has('公开可读的核对摘要')
      },
    ),
  () =>
    scenario(
      'T1 固定公共讨论、普通消息、限定进度和跨团队草稿隔离',
      async ({ p, $, btn, dialog, to, send, close, has }) => {
        await to('main')
        await $('.pin-group .side-link').filter({ hasText: '研发小队' }).click()
        assert(p.url().endsWith('#/team/sprint'))
        assert.equal(await $('.side-threads button').count(), 3)
        await btn('讨论记录').click()
        assert.equal(await dialog.locator('.session-entry').count(), 1)
        assert.equal(await dialog.getByRole('button', { name: /重命名|归档对话|删除对话/ }).count(), 0)
        await close()
        await send('仅记录')
        await p.getByText('已记录，没有触发执行。').waitFor()
        assert.equal(await $('.side-threads button').count(), 3)
        await send('团队进展如何？')
        await $('.chat-card').waitFor()
        assert.equal(await $('.chat-card .menu-row').count(), 2)
        assert(!(await $('.chat-card').innerText()).includes('访谈记录'))
        await $('.composer textarea').fill('只属于公共讨论的草稿')
        await $('.pin-group .side-link').filter({ hasText: '用户研究组' }).click()
        assert.equal(await $('.composer textarea').inputValue(), '')
        await to('room/sprint')
        await p.reload()
        await has('仅记录')
        assert.equal(await $('.composer textarea').inputValue(), '只属于公共讨论的草稿')
        await btn('全部 Teams').click()
        await $('.directory-name').filter({ hasText: '研发小队' }).click()
        await has('仅记录')
      },
    ),
  () =>
    scenario(
      'T2 独立任务会话、草稿、图与进度，群卡和任务中心回到同一会话',
      async ({ p, $, to, send, has }) => {
        await to('team/sprint')
        await $('.team-task-link').click()
        const dest = p.url()
        assert(dest.endsWith('#/team/sprint/task-w4'))
        await send('现在进度如何？')
        await p.getByText(/已完成 2 \/ 4 项/).waitFor()
        await $('.composer textarea').fill('接口兼容草稿')
        await $('.side-threads button').filter({ hasText: '未读数同步' }).click()
        assert.equal(await $('.composer textarea').inputValue(), '')
        assert(!(await $('.thread').innerText()).includes('现在进度如何'))
        await $('.team-threads .public-link').click()
        assert(!(await $('.thread').innerText()).includes('现在进度如何'))
        await to('tasks')
        await $('.wk-trow').filter({ hasText: '接口重构' }).click()
        assert.equal(p.url(), dest)
        await p.reload()
        await has('现在进度如何')
        assert.equal(await $('.composer textarea').inputValue(), '接口兼容草稿')
      },
    ),
  () =>
    scenario('T3 先讨论、确认执行与公共讨论任务卡同步', async ({ p, $, btn, to, confirm, dialog, has }) => {
      await to('team/insight')
      await btn('创建任务').click()
      await btn('先讨论', dialog).click()
      await dialog.locator('input').first().fill('汇总五次访谈')
      await confirm('创建任务')
      const dest = p.url()
      await has('待开始')
      await btn('开始执行').click()
      await has('执行中')
      await $('.team-threads .public-link').click()
      const card = $('.team-task-link').filter({ hasText: '汇总五次访谈' })
      assert((await card.innerText()).includes('执行中'))
      await card.click()
      assert.equal(p.url(), dest)
    }),
  () =>
    scenario(
      'T4 升级保留原讨论，公共区与专题互不合并，切换身份后限制访问',
      async ({ p, $, to, btn, dialog, has, profile, main }) => {
        await to('room/studio')
        await p.evaluate(() => {
          const key = 'cimi.teams.prototype.4.3'
          const state = JSON.parse(localStorage.getItem(key))
          const old = state.teams[0].sessions.find((s) => s.target === 'studio' && s.kind === 'public')
          old.title = '原有的讨论'
          delete old.kind
          localStorage.setItem(key, JSON.stringify(state))
        })
        await p.reload()
        await p.reload()
        await has('公共讨论区')
        assert(!(await main()).includes('第一次使用工作台'))
        await btn('讨论记录').click()
        assert.equal(await dialog.locator('.session-entry').count(), 2)
        await dialog.getByText('原有的讨论').click()
        await has('第一次使用工作台')
        await $('.team-threads .public-link').click()
        await has('公共讨论区')
        await profile('陆辰')
        await to('team/studio')
        await has('无法查看')
        await to('team/studio/task-w2')
        await has('无法查看')
      },
    ),
  () =>
    scenario(
      'T5 手机切换任务与展开收起任务图',
      async ({ $, to, btn, has }) => {
        await to('team/sprint')
        await $('.team-picker summary').click()
        await $('.team-picker .popover button').filter({ hasText: '未读数同步' }).click()
        await has('已阻塞')
        assert.equal(await $('.team-task-panel').count(), 0)
        await btn('显示任务图').click()
        await $('.team-task-panel .wk-chart').waitFor()
        await btn('关闭任务图').click()
        await $('.public-link').click()
        await $('.team-task-link').waitFor()
      },
      390,
      844,
    ),
  () =>
    scenario(
      'K1 首页与概览的任务标题、状态、键盘操作和审批联动',
      async ({ p, $, btn, to, click, dialog, confirm, close, profile }) => {
        await to('main')
        assert.equal(await $('.pin-group .team-symbol').count(), 3)
        await btn('收起Teams').click()
        assert.equal(await $('.pin-group .team-symbol').count(), 0)
        await btn('展开Teams').click()
        assert.equal(await $('.activity-row').count(), 4)
        assert.equal(await $('.activity-row svg, .activity-row .avatar, .activity-row .act-icon').count(), 0)
        assert.deepEqual(await $('.activity-row .status-attention').allTextContents(), ['待审批', '待验收'])
        const x = await $('.activity-tab')
          .first()
          .evaluate((el) => el.getBoundingClientRect().x)
        const columns = await $('.activity-row .task-title').evaluateAll((items) =>
          items.map((el) => el.getBoundingClientRect().x),
        )
        assert(columns.every((left) => Math.abs(left - x) < 1))
        await $('.activity-tab').last().click()
        assert.equal(await $('.activity-row').count(), 2)
        await to('overview')
        assert.equal(await $('.overview .panel,.overview .status svg,.detail-line .avatar').count(), 0)
        assert.deepEqual(await $('.step-progress').allTextContents(), ['1 / 2 步', '2 / 4 步'])
        const h = await $('.overview-section h2').evaluateAll((xs) =>
          xs.map((el) => el.getBoundingClientRect().bottom),
        )
        assert(Math.abs(h[0] - h[2]) < 1 && Math.abs(h[1] - h[3]) < 1)
        await $('.overview-attention .detail-line').first().press('Enter')
        assert((await dialog.innerText()).includes('8 份脱敏访谈记录'))
        await close()
        assert.equal(await $('.detail-line:focus').count(), 1)
        await click('去审批')
        await confirm('批准本次操作')
        await $('.overview-tasks .detail-line').nth(2).waitFor()
        assert.equal(await $('.overview-attention .detail-line').count(), 1)
        assert.equal(await $('.rail .count').innerText(), '1')
        await to('main')
        assert.deepEqual(await $('.activity-row .status-attention').allTextContents(), ['待验收'])
        await profile('顾言')
        await to('overview')
        assert.equal(await $('.task-action').count(), 0)
        await to('main')
        assert.equal(await $('.status-attention').count(), 0)
      },
    ),
  () =>
    scenario('K2 概览分区计数、状态筛选、版本归并与历史追溯', async ({ p, $, btn, to, click, has }) => {
      await to('overview')
      await btn('查看正在推进').click()
      assert.equal(await $('.wk-selects select').first().inputValue(), '执行中')
      assert.deepEqual(await $('button.wk-trow .status').allTextContents(), ['执行中', '执行中'])
      await click('清空筛选')
      assert.equal(await $('button.wk-trow').count(), 10)
      await to('overview')
      await $('.overview-tasks .detail-line').first().press('Enter')
      assert(p.url().endsWith('#/task/w3/graph'))
      await to('overview')
      assert.equal(await $('.release-row').count(), 3)
      assert.equal(await $('.release-row').filter({ hasText: '工作台 V2.4' }).count(), 1)
      assert.equal(await $('.release-row .release-version').first().innerText(), 'v2.0')
      assert.equal(await $('.release-row').filter({ hasText: '已驳回' }).count(), 0)
      await $('.release-row').first().click()
      assert(p.url().endsWith('#/task/w2/verify'))
      await click('查看版本')
      await has('版本历史')
      await has('已驳回')
      await to('overview')
      await btn('查看最近成果').click()
      assert.equal(await $('.wk-document').count(), 3)
      await click('全部版本')
      assert.equal(await $('.wk-document').count(), 4)
      await to('overview')
      const joined = await $('.team-row').count()
      await btn('查看已加入的 Teams').click()
      assert.equal(await $('.directory-row').count(), joined)
      assert.equal(await btn('已加入').getAttribute('aria-pressed'), 'true')
    }),
  () =>
    scenario(
      'K3 窄屏长内容、授权定位及处理后待办同步',
      async ({ p, $, btn, to, click, dialog, confirm }) => {
        await to('main')
        const title = $('.topbar .page-label > span').first()
        assert(await title.evaluate((el) => el.scrollWidth <= el.clientWidth + 1))
        await to('permissions')
        await click('申请授权')
        const resource = '移动端协作数据归档与用户访谈样本补充'.repeat(4)
        await dialog.locator('input').first().fill(resource)
        await confirm('提交申请')
        await to('overview')
        assert.equal(await $('.overview-attention .detail-line').count(), 3)
        const first = $('.overview-attention .detail-line').first()
        assert((await first.innerText()).includes(resource.slice(0, 10)))
        assert((await first.boundingBox()).height < 140)
        assert(await $('.scroll-page').evaluate((el) => el.scrollWidth <= el.clientWidth + 1))
        await first.click()
        assert((await $('main .search-input input').inputValue()).startsWith(resource.slice(0, 10)))
        await btn('批准').click()
        await confirm('批准申请')
        await to('main')
        assert.equal(await $('.activity-row .status-attention').count(), 2)
      },
      320,
      680,
    ),
  () =>
    scenario(
      'A1 推荐专家、私聊、仅分享手工摘要与身份隔离',
      async ({ p, $, dialog, click, confirm, has, to, send, profile, main }) => {
        await to('main')
        await click('寻找专家')
        await click('开始对话')
        await has('数据库专家')
        await send('请检查这份仅限我的选型记录')
        await p.getByText('优先确认峰值', { exact: false }).waitFor()
        await click('邀请协作')
        await dialog.locator('textarea').fill('仅共享只读样本结论')
        await confirm('分享并开始讨论')
        await has('仅共享只读样本结论')
        const roomUrl = p.url()
        assert(!(await main()).includes('仅限我的'))
        await profile('陈研')
        await p.goto(roomUrl)
        await has('仅共享只读样本结论')
        await to('bot/dbot')
        assert(!(await main()).includes('仅限我的'))
        await profile('陆辰')
        await p.goto(roomUrl)
        await has('无法查看')
      },
    ),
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
    scenario(
      'B1 空白工作空间、引用专家、指定主入口、自然语言组队与委托',
      async ({ p, $, to, send, dialog, confirm, btn, click, has }) => {
        await to('workspaces')
        await click('创建工作空间')
        await dialog.locator('input').first().fill('北岸研究组')
        await confirm('预览配置')
        await confirm('创建并进入')
        await has('尚未指定 Main Bot')
        await click('找专家')
        await click('引用已有 Agent')
        await click('引用并配置')
        await confirm('预览配置')
        await confirm('确认创建')
        await has('顾客研究员')
        await click('管理与设置')
        await click('指定 Main Bot')
        await dialog.locator('select').first().selectOption({ label: '顾客研究员' })
        await confirm('保存')
        await confirm('保存变更')
        await click('Main Bot', $('nav').first())
        await send('组建一个顾客调研专家团')
        await click('编辑并确认 Team')
        await confirm('预览配置')
        assert((await dialog.innerText()).includes('顾客研究员'))
        await confirm('确认创建')
        await has('顾客调研专家团')
        await send('调研本周新增意见')
        await $('.message').nth(1).waitFor()
        await click('创建任务')
        await confirm('创建任务')
        await has('执行中')
        await p.reload()
        await btn('任务详情').click()
        await click('模拟执行并提交')
        await has('待复核')
      },
    ),
  () =>
    scenario(
      'B2 创建 Bot、预览、小队圆桌、指定发言与独立任务',
      async ({ p, $, to, send, dialog, confirm, btn, click, has }) => {
        await to('main')
        await send('创建一个负责竞品研究的 Bot')
        await click('编辑并确认Bot')
        await confirm('预览配置')
        await confirm('确认创建')
        await has('竞品研究助手')
        await to('team/studio')
        assert.equal(await btn('新对话').count(), 0)
        assert.equal(await btn('公共讨论', $('main')).getAttribute('aria-current'), 'page')
        const before = await $('.message').count()
        await send('新手引导是否需要先选择成员？')
        await $('.chat-card').waitFor()
        assert.equal(await $('.message').count(), before + 5)
        await send('@体验设计师 说说依据')
        await $('.message')
          .nth(before + 6)
          .waitFor()
        assert.equal(await $('.message').count(), before + 7)
        await click('创建任务')
        await dialog.locator('input').first().fill('新手方案复核')
        await confirm('创建任务')
        await has('新手方案复核')
        await $('.team-task-panel .wk-chart').waitFor()
        await click('展开', $('.team-task-panel'))
        await has('添加节点')
        assert.equal(await $('.composer textarea').count(), 1)
        await btn('任务详情').click()
        await $('button').filter({ hasText: '返回讨论' }).first().click()
        await has('新手引导是否需要先选择成员')
      },
    ),
  () =>
    scenario('B3 主助手委托保留真实目标与来源', async ({ $, dialog, click, to, send, confirm, has }) => {
      await to('main')
      const prompt = '委托用户研究组整理本周产品反馈，交付一份分析报告'
      await send(prompt)
      await click('编辑并确认任务')
      assert.equal(await dialog.locator('textarea').nth(1).inputValue(), prompt)
      await confirm('创建任务')
      await has(prompt)
    }),
  () =>
    scenario(
      'C1 暂停恢复、失败重验、独立复核、验收和成果复用',
      async ({ p, $, to, dialog, click, confirm, btn, has }) => {
        await to('task/w4')
        await click('暂停')
        await confirm('确认暂停')
        await p.reload()
        await click('继续执行')
        await click('模拟执行并提交')
        await has('此版本尚无证据')
        assert.equal(await btn('验收并发布').count(), 0)
        await $('main select').last().selectOption({ label: '未通过' })
        await click('运行验证')
        assert.equal(await btn('独立复核').count(), 0)
        await $('main select').last().selectOption({ label: '通过' })
        await click('重新验证')
        await btn('独立复核').click()
        await confirm('模拟复核通过')
        await click('验收并发布')
        await confirm('确认验收')
        await has('已验收')
        await click('复用至新任务')
        assert((await dialog.innerText()).includes('成功条件'))
      },
    ),
  () =>
    scenario('C2 驳回返工，上一版与再次交付分离', async ({ p, $, to, dialog, click, confirm, has }) => {
      await to('task/w2/verify')
      await click('驳回返工')
      await dialog.locator('textarea').fill('补充离线用例')
      await confirm('确认驳回')
      await click('模拟执行并提交')
      await has('v3.0')
      await has('尚无证据')
      await click('查看版本')
      await has('v2.0')
    }),
  () =>
    scenario(
      'D1 机密任务、拒绝授权、切换身份与只读状态',
      async ({ p, $, btn, dialog, click, to, confirm, profile, main, has }) => {
        await to('task/w1')
        await click('处理审批')
        await dialog.locator('textarea').fill('请缩小读取范围')
        await confirm('拒绝')
        await has('已阻塞')
        await profile('陈研')
        await to('task/w10')
        assert(!(await main()).includes('受限数据导出审查'))
        await btn('全局搜索').click()
        await $('dialog input').fill('受限数据导出审查')
        assert((await dialog.innerText()).includes('未找到'))
        await p.keyboard.press('Escape')
        await profile('顾言')
        await to('tasks')
        assert.equal(await btn('发起任务').count(), 0)
      },
    ),
  () =>
    scenario(
      'D2 手机端审批、验收及通知同步',
      async ({ p, $, btn, click, to, confirm, has }) => {
        await to('main')
        await click('新手引导访谈记录授权')
        await click('处理审批')
        await confirm('批准本次操作')
        await btn('通知').click()
        await click('工作台 V2.4 交互走查', $('dialog'))
        await click('验收并发布')
        await confirm('确认验收')
        await has('已验收')
        await btn('通知').click()
        await $('dialog').getByText('暂时没有新事项').waitFor()
      },
      390,
      844,
    ),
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
    scenario('F 服务调用、受限委托与交接', async ({ p, $, to, dialog, click, confirm, has }) => {
      await to('services')
      await click('模拟调用')
      await click('委托任务', dialog)
      await dialog.locator('textarea').fill('分析脱敏后的用户反馈')
      await confirm('发起任务')
      await confirm('查看任务')
      await has('Cimi Pack')
      await click('跨团队委托')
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
        ['灰度验证', '开始灰度'],
        ['发布 v1.1', '发布新版本'],
        ['回滚至 v1.0', '回滚版本'],
      ]) {
        await click(op)
        await confirm(action)
      }
      await has('已回滚')
    }),
  () =>
    scenario(
      'I 无默认助手的团队、搜索范围与重置',
      async ({ p, $, to, dialog, click, confirm, has, btn, main }) => {
        await to('main')
        await click('产品研发中心')
        await click('运营与分析团队')
        await has('尚未指定 Main Bot')
        assert(!(await main()).includes('新手引导访谈记录授权'))
        await btn('全局搜索').click()
        await $('dialog input').fill('Main Bot')
        await dialog.getByText('未找到可查看的内容').waitFor()
        await p.keyboard.press('Escape')
        await click('模拟环境')
        await confirm('重置演示数据')
        await confirm('重置数据')
        await $('.composer-home').waitFor()
        await has('新手引导访谈记录授权')
      },
    ),
]
const layout = () =>
  scenario('J 桌面、短屏、平板与手机页面边界', async ({ p, $, to }) => {
    const routes = [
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
            ...document.querySelectorAll('main,.home-scroll,.scroll-page,.thread,.thread-column,.page-body'),
          ]
          return elements
            .filter((e) => e.scrollWidth - e.clientWidth > 2)
            .map((e) => e.className + ' +' + (e.scrollWidth - e.clientWidth))
        })
        if (result.length) overflow.push({ width, route, result })
        if (route === 'main' && width > 900)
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
  await layout()
} finally {
  await browser.close()
}
const report = [
  '# 原型回归检查记录',
  '',
  '运行环境为 Chromium ' + v + '，使用 Playwright 逐组建立独立浏览器上下文。',
  '',
  '运行时间为 ' +
    start.toISOString() +
    '，用时 ' +
    Math.round((Date.now() - start.getTime()) / 1000) +
    ' 秒。',
  '',
  '通过 ' + results.length + ' 组，失败 ' + errors.length + ' 组。每组同时检查未捕获异常和控制台警告、错误。',
  '',
  ...results.sort().map((x) => '- 通过 · ' + x),
  ...errors.map((x) => '- 失败 · ' + x),
  '',
  '布局检查在 1440×900、1280×720、768×1024、390×844、320×680 五种窗口检查 27 个入口的正文滚动宽度，包含任务图、工作区和验收页。弹窗及状态变化由相应业务路径分别验证。',
  '',
  '这些检查验证本地交互和示例状态。真实模型、连接器、服务调用、授权执行、费用和产物质量均不在测试范围内。',
].join('\n')
writeFileSync('docs/测试结果.md', report)
if (errors.length) process.exitCode = 1
