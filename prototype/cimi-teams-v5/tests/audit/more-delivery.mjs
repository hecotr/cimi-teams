import { launch } from './observe.mjs'
import assert from 'node:assert/strict'
import { writeFileSync, readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { pathToFileURL } from 'node:url'

const dir = 'test-results/audit/'
process.env.V5_TRACE = dir + 'more-delivery.jsonl'
writeFileSync(process.env.V5_TRACE, '')
const url = pathToFileURL(resolve(dir + 'offline/index.html')).href + '#/'
const browser = await launch()
const checks = []
const sprint = 'team/sprint/task-T-101'
const storage = 'cimi.teams.prototype.5.0'
const cases = []
function test(name, route, fn, setup) {
  cases.push(async () => {
    const title = (setup ? '独立离线样例 · ' : '默认示例 · ') + name
    const p = await browser.newPage({ viewport: { width: 1440, height: 900 } }, '交付补验 ' + title)
    p.setDefaultTimeout(2400)
    const errors = []
    const ids = new Set()
    p.on('pageerror', (e) => errors.push(e.message))
    p.on('console', (m) => {
      if (!m.text().startsWith('__V5_AUDIT__')) return
      for (const e of JSON.parse(m.text().slice('__V5_AUDIT__'.length)))
        if (e.kind !== 'visible' && /^work/.test(e.id)) ids.add(e.id)
    })
    const to = async (x) => {
      await p.goto(url + x)
      await p.locator('main').waitFor()
      await p.waitForTimeout(80)
    }
    const id = (s, base = p) => base.locator('[data-audit="' + s + '"]')
    const btn = (name, base = p) => base.getByRole('button', { name, exact: true }).first()
    const click = async (name, base) => btn(name, base).click()
    const modal = p.getByRole('dialog').last()
    const team = async () =>
      p.evaluate((key) => {
        const d = JSON.parse(localStorage.getItem(key))
        return d.teams.find((t) => t.id === d.teamId)
      }, storage)
    const task = async (i = 'T-101') => (await team()).tasks.find((q) => q.id === i)
    const main = () => p.locator('main').innerText()
    const has = async (text) => p.getByText(text, { exact: false }).first().waitFor()
    let actual,
      ok = false
    try {
      // Only per-page sample data. There is no service or shared browser profile.
      if (setup) {
        await to('home')
        const data = await p.evaluate((key) => JSON.parse(localStorage.getItem(key)), storage)
        setup(data.teams.find((t) => t.id === data.teamId))
        await p.evaluate(([key, value]) => localStorage.setItem(key, JSON.stringify(value)), [storage, data])
        await p.reload()
      }
      await to(route)
      actual = await fn({ p, id, btn, click, modal, team, task, main, has, to })
      assert.equal(errors.length, 0, errors.join(','))
      ok = true
    } catch (e) {
      actual = e.message.split('\n')[0]
      console.log('FAIL', name, e.message.slice(0, 360), (await p.locator('body').innerText()).slice(-380))
    } finally {
      await p.close()
      const observed = [...ids]
      checks.push({ name: title, ok, actual: (setup ? '独立离线样例。' : '') + actual, ids: observed })
      if (ok) console.log('PASS', name)
    }
  })
}

test('目标创建、撤销修改、关联跳转与刷新', 'goals', async ({ p, id, click, modal, to, team }) => {
  await click('新建目标')
  const save = id('work-968-13')
  const field = (label) => modal.getByLabel(label, { exact: true })
  await field('目标名称').fill('改进验收交接')
  assert.ok(await save.isDisabled())
  await field('衡量方式与目标值').fill('交接记录完整率 100%')
  assert.ok(await save.isDisabled())
  await field('期限').fill('2030-06-01')
  await modal.getByText('Bot 收藏功能', { exact: true }).click()
  await modal.getByText('每周用户反馈简报', { exact: true }).click()
  await save.click()
  await p.reload()
  await id('work-934-29').first().click()
  assert.equal(await field('目标名称').inputValue(), '改进验收交接')
  await field('目标名称').fill('取消本次修改')
  await p.keyboard.press('Escape')
  await id('work-934-29').first().click()
  assert.equal(await field('目标名称').inputValue(), '改进验收交接')
  await field('目标名称').fill('验收交接复盘')
  await save.click()
  await id('work-947-19').first().click()
  await p.waitForURL(/task-T-101/)
  await to('goals')
  await id('work-953-19').first().click()
  await p.waitForURL(/routine\/routine1/)
  assert.equal((await team()).goals.filter((g) => g.title === '验收交接复盘').length, 1)
  return '有限目标缺衡量值或日期时不可保存。刷新后关联保留，Esc 放弃改名，保存改名后未复制目标，两个链接均到对应任务与自动化。'
})

test('不存在的任务返回任务中心', 'task/does-not-exist', async ({ p, id, main }) => {
  assert.doesNotMatch(await main(), /Bot 收藏功能/)
  await id('work-1040-11').click()
  await p.waitForURL(/#\/tasks$/)
  return '失效任务页未显示示例任务标题，返回后进入任务中心。'
})

test('取消事件订阅的确认与放弃', 'task/T-101', async ({ id, click, modal, task, p }) => {
  await click('等待事件')
  await modal.locator('textarea').fill('研发联调完成')
  await click('确认', modal)
  await id('workDetail-542-17').click()
  await click('取消', modal)
  assert.equal((await task()).status, '等待中')
  await id('workDetail-542-17').click()
  await click('取消订阅', modal)
  await p.reload()
  assert.equal((await task()).status, '已暂停')
  assert.equal(await id('workDetail-542-17').count(), 0)
  return '取消确认保留等待，确认取消订阅后刷新仍为已暂停，取消订阅入口消失。'
})

test('已完成任务查看改进提案', 'task/w7', async ({ p, id }) => {
  await id('workDetail-795-23').click()
  await p.waitForURL(/evolution\/w7/)
  return '已完成任务跳转持续改进页，地址保留来源任务 w7。'
})

test('变更另建草稿、取消并保留原计划', sprint, async ({ p, id, click, task, modal }) => {
  const q = await task()
  await p.locator('.composer textarea').fill('现在到哪了？再补一个上周对比')
  await click('发送消息')
  await id('workDetail-1737-21').click()
  assert.match(await modal.getByLabel('任务目标').inputValue(), /上周对比/)
  await click('取消', modal)
  assert.ok((await task()).changeProposal)
  await id('workDetail-1753-21').click()
  await p.reload()
  const after = await task()
  assert.equal(after.changeProposal, null)
  assert.deepEqual(after.nodes, q.nodes)
  assert.equal(after.criteria, q.criteria)
  assert.ok(after.events.some((e) => e.text === '保留原计划'))
  return '另建表单带入新增要求，取消后仍可处理建议。暂不调整后刷新，建议消失，原节点和验收条件未变，保留原计划已记录。'
})

test('自动化来源定位', 'tasks', async ({ p, id, click }) => {
  await id('work-689-15').filter({ hasText: '用户反馈周报' }).click()
  await click('概览')
  await id('workDetail-1817-29').click()
  await p.waitForURL(/routine\/routine1/)
  return '自动化任务概览返回对应的每周用户反馈简报规则。'
})

test('任务概览返回当前提交', 'team/studio/task-w2', async ({ id, click, main }) => {
  await click('概览')
  await id('workDetail-1818-19').click()
  assert.match(await main(), /本次提交/)
  assert.match(await main(), /走查结论/)
  return '概览中的查看本次提交打开工作台走查成果，展示本次提交区和走查结论。'
})

test('已完成任务归档与恢复', 'team/studio/task-w7', async ({ p, id, click, task }) => {
  await click('任务管理')
  await id('workDetail-1958-15').click()
  assert.equal((await task('w7')).archived, true)
  await p.reload()
  await click('任务管理')
  await click('恢复任务')
  const q = await task('w7')
  assert.equal(q.archived, false)
  assert.equal(q.status, '已完成')
  return '归档后刷新可恢复，恢复只取消归档，任务保持已完成。'
})

for (const accept of [true, false])
  test('真人邀请' + (accept ? '接受' : '拒绝'), sprint, async ({ p, id, click, task }) => {
    await click('成员')
    await click('邀请协助')
    await p.locator('.wk-invite-list button').filter({ hasText: '陈研' }).click()
    await click('确认邀请')
    assert.ok(!(await task()).invites.includes('yan'))
    await id(accept ? 'workGraph-340-15' : 'workGraph-352-15').click()
    const q = await task()
    assert.equal(q.invites.includes('yan'), accept)
    assert.equal(await id('workGraph-340-15').count(), 0)
    return (
      '待接受时陈研不在已加入名单，模拟' +
      (accept ? '接受后成为临时成员' : '拒绝后未加入任务') +
      '，待处理按钮消失。'
    )
  })

test('单项暂停并恢复', sprint, async ({ p, id, click, task }) => {
  const item = id('workGraph-72-5').filter({ hasText: '保存收藏顺序' })
  await item.click()
  await click('暂停此项')
  await item.getByText('已暂停').waitFor()
  await item.click()
  await id('workGraph-1003-15').click()
  await p.reload()
  await item.getByText('可执行').waitFor()
  assert.equal((await task()).nodes.filter((n) => n.done).length, 1)
  return '暂停标志出现，恢复后刷新该项回到可执行，已完成工作仍为一项。'
})

test('两笔委托依次受理导致额度不足', sprint, async ({ id, click, task, team, has }) => {
  const q = await task(),
    t = await team()
  const budget = Math.min(q.budget - q.spent, t.budget - t.spent)
  for (const title of ['保存收藏顺序', '实现收藏交互']) {
    await id('workGraph-72-5').filter({ hasText: title }).click()
    await click('拆分子任务或委托团队')
    await id('workGraph-489-13').fill(String(budget))
    await click('确认委托')
  }
  await id('workGraph-570-13').first().click()
  const before = await task()
  assert.equal(before.budget, before.spent)
  const n = before.events.filter((e) => e.text === '接收委托').length
  await id('workGraph-570-13').first().click()
  await has('剩余额度不足，请收回后调整。')
  const after = await task()
  assert.equal(after.nodes.filter((x) => x.childId).length, 1)
  assert.equal(after.nodes.filter((x) => x.assignment?.status === '待受理').length, 1)
  assert.equal(
    after.events.filter((e) => e.text === '接收委托').length,
    n,
    '第一笔用尽额度，第二笔已提示余额不足并保持待受理，未新建子任务，但“接收委托”活动由 1 条增至 2 条。',
  )
  return '第二笔因余额不足仍待受理，未创建子任务，活动未重复记为受理。'
})

test(
  '无可用承接者时转到 Bot 目录',
  'tasks',
  async ({ p, id, click, team }) => {
    const n = (await team()).tasks.length
    await click('创建任务')
    await id('work-326-11').click()
    await p.waitForURL(/#\/bots/)
    assert.equal((await team()).tasks.length, n)
    return '停用全部可用承接方时，创建入口展示选择专家空态，可转到 Bots，未产生任务。'
  },
  (t) => [...t.rooms, ...t.bots].forEach((x) => (x.status = '已停用')),
)

test(
  '资源待批入口与禁止高权限自批',
  'attention',
  async ({ p, id, main }) => {
    assert.match(await main(), /1 项资源授权申请/)
    await id('work-756-11').click()
    await p.waitForURL(/#\/permissions/)
    return '两件待批中仅计入他人申请，排除本人发起的 A3，点击进入授权管理。'
  },
  (t) =>
    t.grants.forEach((g, i) =>
      Object.assign(g, { requestedBy: i ? 'me' : 'yan', status: '待审批', scope: 'A3 · 授权' }),
    ),
)

test(
  '完成后来源回传确认和防重复',
  'task/w7',
  async ({ id, p, click, task }) => {
    const send = id('workDetail-797-25')
    await send.click()
    await click('取消')
    assert.ok(!(await task('w7')).returned)
    await send.click()
    await click('确认回传')
    await p.reload()
    assert.equal((await task('w7')).returned, true)
    assert.equal(await send.count(), 0)
    assert.equal((await task('w7')).events.filter((e) => e.text.includes('模拟回传版本')).length, 1)
    return '回传取消未写入，确认后仅记录一次模拟回传，刷新不再显示入口，不代表真实外部回执。'
  },
  (t) => (t.tasks.find((x) => x.id === 'w7').external = '工单系统'),
)

test(
  '二进制快照下载内容',
  'task/w2/verify',
  async ({ p, id }) => {
    const [download] = await Promise.all([p.waitForEvent('download'), id('workDetail-1108-13').click()])
    assert.equal(download.suggestedFilename(), '审阅附件.bin')
    assert.deepEqual(readFileSync(await download.path()), Buffer.from([0, 1, 2, 255]))
    return '下载文件名为审阅附件.bin，全部四个字节与预置快照一致，未访问外部服务。'
  },
  (t) =>
    Object.assign(
      t.artifacts.find((a) => a.id === 'aw2'),
      {
        title: '审阅附件.bin',
        remoteId: 'aw2',
        binary: 'data:application/octet-stream;base64,AAEC/w==',
        content: '',
      },
    ),
)

test(
  '固定清单按版本定位',
  'task/w2/verify',
  async ({ id, p }) => {
    await id('workDetail-1123-17').click()
    await p.waitForURL(/artifact\/aw2/)
    return '预置固定清单中的条目打开指定版本 aw2，仅验证版本导航。'
  },
  (t) => {
    Object.assign(
      t.artifacts.find((a) => a.id === 'aw2'),
      { remoteId: 'aw2' },
    )
    Object.assign(
      t.tasks.find((q) => q.id === 'w2'),
      { acceptance: { id: 'example' }, delivery: { artifactVersionIds: ['aw2'], round: 2 } },
    )
  },
)

test(
  '高风险任务缺独立复核者',
  'task/w6/verify',
  async ({ id, click, btn, p, task }) => {
    if (!(await btn('独立复核').count())) await click('重新验证')
    await click('独立复核')
    assert.ok(await btn('模拟复核通过').isDisabled())
    await id('workDetail-1234-19').click()
    await p.waitForURL(/#\/bots/)
    assert.equal((await task('w6')).status, '待复核')
    return '缺独立复核者时通过按钮不可用，转到 Bot 目录后原任务仍待复核。'
  },
  (t) => {
    Object.assign(
      t.tasks.find((q) => q.id === 'w6'),
      { auth: 'A3', owner: 'me', attentionUser: 'me' },
    )
    t.bots.filter((b) => b.id !== 'ux').forEach((b) => (b.status = '已停用'))
  },
)

test(
  '专项委托进入服务页',
  sprint,
  async ({ p, id }) => {
    await id('workDetail-1767-27').click()
    await p.waitForURL(/services\/T-101/)
    return '任务图专项委托可转到服务页，地址保留来源任务编号，未向真实团队发送请求。'
  },
  (t) =>
    (t.tasks.find((q) => q.id === 'T-101').delegation = {
      name: '交付复核',
      status: '待受理',
      summary: '仅供离线预览',
    }),
)

test(
  '经验范围和过期过滤',
  sprint,
  async ({ id, click, main }) => {
    await click('上下文')
    const summary = id('workDetail-2043-11')
    assert.match(await summary.innerText(), /1/)
    await summary.click()
    assert.match(await main(), /记录交付版本/)
    assert.doesNotMatch(await main(), /过期经验/)
    await summary.click()
    assert.ok(!(await summary.evaluate((e) => e.parentElement.open)))
    return '两条团队经验仅计入一条有效记录，可展开核对并收起，过期记录不展示。'
  },
  (t) =>
    (t.rooms.find((r) => r.id === 'sprint').memories = [
      { id: 'now', text: '记录交付版本', scope: '研发小队' },
      { id: 'past', text: '过期经验', scope: '研发小队', expiry: '2020-01-01' },
    ]),
)

test(
  '自动招募消费与人数上限',
  sprint,
  async ({ click, id, task, team, has }) => {
    await click('成员')
    await click('邀请协助')
    const q = await task(),
      t = await team()
    await id('workGraph-285-15').click()
    assert.equal((await task()).spent, q.spent + 1)
    assert.equal((await team()).spent, t.spent + 1)
    await click('邀请协助')
    await id('workGraph-285-15').click()
    await has('已达上限')
    assert.equal((await task()).invites.length, 1)
    assert.equal((await team()).spent, t.spent + 1)
    return '首次自动招募使任务与空间各增加一点消耗，第二次提示人数上限，成员与消耗无重复。'
  },
  (t) =>
    Object.assign(
      t.rooms.find((r) => r.id === 'sprint'),
      { recruit: true, recruitBudget: 1, recruitLimit: 1 },
    ),
)

try {
  for (let start = 0; start < cases.length; start += 4) {
    await Promise.all(cases.slice(start, start + 4).map((run) => run()))
  }
} finally {
  await browser.close()
  writeFileSync(dir + 'more-delivery-check.json', JSON.stringify(checks, null, 2) + '\n')
}
