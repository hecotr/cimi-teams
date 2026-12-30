import assert from 'node:assert/strict'

export async function run(ctx) {
  const {
    p,
    q,
    team,
    project,
    sourceTitle,
    botName,
    reportTitle,
    batch,
    key,
    channel,
    saved,
    savedRoom,
    room,
    btn,
    click,
    modal,
    text,
    field,
    check,
    route,
    at,
    shot,
    incoming,
    message,
    input,
    history,
    send,
    choose,
    upload,
    reload,
    api,
    teamTask,
    confirmRead,
    origin,
  } = ctx
  const bar = p.locator('.topbar')
  const drawer = p.locator('.chat-inspector')
  const composer = p.locator('.composer')
  const toolbar = p.locator('.chat-actions')
  const thread = p.locator('.thread')
  const d = modal(p)
  const dm = 'bot/invoices'
  const relation = 'CASE-' + batch
  const fresh = async (path) => {
    await route(p, path)
    await click(bar, '新对话')
    await input(p).waitFor()
    assert.equal(await input(p).inputValue(), '')
  }
  const data = (i = 6) => '北区交接 ' + batch + '\n门店,有效订单,退货单\n北区,100,' + i
  const inspect = async (tab) => {
    await room()
    if (!(await drawer.isVisible())) await click(toolbar, '协作详情')
    await click(drawer, tab)
  }
  const settled = async (row) => {
    const result = await confirmRead(async () => {
      const replies = (await history(p, row.conversationId)).filter((x) => x.activationId && x.seq > row.seq)
      for (const answer of replies) {
        const r = await api(p, '/activations/' + answer.activationId)
        if (
          r.activation.status === 'SUCCEEDED' &&
          r.triggers.some((x) => x.triggerRefId === row.id && x.status === 'DONE')
        )
          return answer
      }
    }, '核算执行回执')
    await btn(p, '发送消息').waitFor()
    return result
  }
  await check(p, '切换讨论策略，放弃试选后应用静默为团队默认，刷新核对真实旁听消息', async () => {
    await room()
    const trigger = toolbar.getByRole('button', { name: /自动选择|Leader 协调|成员自主分工|专家圆桌|Swarm/ })
    const before = await trigger.innerText()
    await trigger.click()
    await choose(p, d.locator('select').first(), '专家圆桌')
    await click(d, '取消')
    assert.equal(await trigger.innerText(), before)
    await trigger.click()
    await choose(p, d.locator('select').first(), 'Swarm 自主协作')
    await choose(p, d.locator('select').last(), '静默')
    await d.getByLabel('同时设为团队默认值').check()
    await click(d, '应用模式')
    const snapshot = await savedRoom((r) => r.strategy === 'Swarm 自主协作' && r.response === '静默')
    await reload(p)
    await btn(toolbar, 'Swarm 自主协作').waitFor()
    const sent = await send(p, '已核算未开票差额，等待年审签字 ' + batch)
    assert.equal(sent.interactionMode, 'ASIDE')
    const remote = (await history(q, channel)).find((x) => x.id === sent.id)
    assert.equal(remote.interactionMode, 'ASIDE')
    return {
      strategy: snapshot.strategy,
      response: snapshot.response,
      id: sent.id,
      mode: remote.interactionMode,
    }
  })
  await check(p, '从团队资源打开原条目，前往团队记忆、任务中心和成果原件', async () => {
    await inspect('资源')
    await drawer.locator('button.menu-row').filter({ hasText: sourceTitle }).click()
    await at(p, 'assets')
    await p.locator('.main-area').getByText(sourceTitle, { exact: true }).first().waitFor()
    await inspect('资源')
    await click(drawer, '管理团队记忆')
    await p.waitForURL(/#\/assets\/memory/)
    await inspect('任务')
    await click(drawer, '前往任务中心')
    await at(p, 'tasks')
    await inspect('成果')
    await drawer.locator('button.menu-row').filter({ hasText: reportTitle }).click()
    await at(p, 'artifact')
    await p.locator('.main-area').getByText(reportTitle, { exact: true }).first().waitFor()
    assert.ok((await api(p, '/artifact-versions/' + ctx.version + ':content')).content.includes('5%'))
    return { resource: batch, task: ctx.review.id, version: ctx.version }
  })
  await check(p, '选择关联工作对象和知识，先取消再应用；撤下私有附件后向团队共享最终文件', async () => {
    await room()
    const tag = composer.locator('.draft-files button')
    const configure = async () => {
      await click(composer, '添加上下文')
      await d.getByPlaceholder('项目、仓库、工单编号或文档地址').fill(relation)
      const item = d.locator('button.menu-row').filter({ hasText: sourceTitle })
      await item.click()
      assert.equal(await item.getAttribute('aria-pressed'), 'true')
    }
    await configure()
    await click(d, '取消')
    assert.equal(await tag.count(), 0)
    await configure()
    await click(d, '应用引用')
    await tag.filter({ hasText: relation }).waitFor()
    const removed = '内部签字-' + batch + '.txt'
    const kept = '公开核对-' + batch + '.txt'
    const body = '结算审核覆盖各门店，无个人备注'
    await upload(p, btn(composer, '添加附件'), removed, '本人备注')
    await tag.filter({ hasText: removed }).click()
    await upload(p, btn(composer, '添加附件'), kept, body)
    await tag.filter({ hasText: kept }).waitFor()
    await shot(p, 'context')
    const sent = await send(p, '已按核算工作对象核对年审差异，详见附件 ' + batch)
    assert.ok(sent.content.refs.some((x) => x.includes(sourceTitle)))
    assert.deepEqual(
      sent.content.files.map((x) => x.name),
      [kept],
    )
    const publicItem = (await history(q, channel)).find((x) => x.id === sent.id)
    assert.ok(publicItem && !JSON.stringify(publicItem).includes(removed))
    const download = await q.request.get(
      origin + '/api/v1/conversations/' + channel + '/messages/' + sent.id + '/attachments/0',
    )
    assert.equal((await download.body()).toString(), body)
    const completed = await saved(
      (v) =>
        v.SESSIONS?.content.sessions.find(
          (x) =>
            x.target === key &&
            x.ref === relation &&
            !x.running &&
            x.messages.some((m) => m.remoteId === sent.id),
        ),
      '已写回消息回执和关联工作对象',
    )
    await reload(p)
    await tag.filter({ hasText: relation }).click()
    await saved(
      (v) => v.SESSIONS.content.sessions.find((x) => x.target === key && x.kind === 'public' && !x.ref),
      '解除关联',
    )
    return {
      id: sent.id,
      session: completed.id,
      kept,
      removed,
      ref: sent.content.refs,
      download: download.status(),
    }
  })
  await check(p, '讨论历史打开固定讨论，转为任务后从任务头返回原讨论并点击创建卡片', async () => {
    await room()
    await click(bar, '讨论记录')
    await d.locator('.session-entry button.grow').first().click()
    await input(p).waitFor()
    const title = '归档渠道签字材料 ' + batch
    const work = await teamTask(p, btn(toolbar, '创建任务'), title)
    assert.equal(work.team, team.id)
    await click(p, '返回公共讨论')
    const card = thread.locator('button.team-task-link').filter({ hasText: title })
    await card.waitFor()
    await card.click()
    await p.locator('.task-intro').getByText(title).waitFor()
    await shot(p, 'linked-task')
    await reload(p)
    await click(p, '返回公共讨论')
    await card.waitFor()
    return work
  })
  await check(p, '长讨论滚动离开底部再点击最新消息，跳回最后一条真实消息', async () => {
    await room()
    const body = Array.from(
      { length: 35 },
      (_, i) => '合同 ' + String(i + 1).padStart(2, '0') + ' · 已核验签收记录',
    ).join('\n')
    const sent = await send(p, body)
    await thread.hover()
    await p.mouse.wheel(0, -2600)
    await click(p, '最新消息')
    await btn(p, '最新消息').waitFor({ state: 'hidden' })
    const gap = await thread.evaluate((el) => el.scrollHeight - el.scrollTop - el.clientHeight)
    assert.ok(gap < 10)
    assert.equal((await history(q, channel)).find((x) => x.id === sent.id).content.text, body)
    return { id: sent.id, bottomDistance: gap }
  })
  await check(p, 'Main Bot 空态示例回填、专家推荐进入独立私聊，不自动发送私聊内容', async () => {
    await route(p, 'home')
    await click(p.locator('.pin-group'), 'Main Bot')
    await click(bar, '新对话')
    await click(p, '找一位专家')
    assert.match(await input(p).inputValue(), /数据库/)
    const question = '帮我找一位' + botName + '核对门店退货 ' + batch
    const row = await send(p, question)
    const card = message(p, row.id).locator('.chat-card')
    await settled(row)
    await click(card, '开始对话')
    await p.waitForURL(/#\/bot\/invoices/)
    await input(p).waitFor()
    assert.equal(await thread.getByText(question, { exact: true }).count(), 0)
    return { source: row.conversationId, assistant: row.id, destination: 'invoices' }
  })
  await check(p, '专家卡直接创建讨论任务，并从独立任务标题返回专家会话', async () => {
    await fresh('main')
    const row = await send(p, '请联系' + botName + '复核退货台账 ' + batch)
    await settled(row)
    const result = await teamTask(p, btn(message(p, row.id), '创建任务'), '复核优惠券分录 ' + batch)
    assert.notEqual(result.thread, row.conversationId)
    assert.equal((await api(p, '/teams/' + result.team)).directAgentId, ctx.calc.id)
    await p.locator('button.thread-title').filter({ hasText: result.title }).click()
    await p.waitForURL(/#\/bot\/invoices$/)
    await input(p).waitFor()
    return result
  })
  await check(p, '侧栏专家私聊，停止等待再继续，重试保留同一原始消息并可转任务', async () => {
    await route(p, 'home')
    await p.locator('.pin-group button').filter({ hasText: botName }).first().click()
    await click(bar, '新对话')
    const row = await send(p, data(7))
    await click(p, '停止等待')
    await click(p, '继续')
    const result = await settled(row)
    assert.match(result.contentText || result.content.text, /7\.00%/)
    const reply = message(p, result.id)
    await reply.waitFor()
    assert.equal(await btn(p, '继续').count(), 0)
    await reply.hover()
    await click(reply, '重试')
    await btn(p, '发送消息').waitFor()
    const after = await history(p, row.conversationId)
    assert.equal(after.filter((x) => x.content.text === row.content.text).length, 1)
    await reply.hover()
    const task = await teamTask(p, btn(reply, '转为任务'), '复审北区核算依据 ' + batch)
    assert.notEqual(task.thread, row.conversationId)
    assert.equal((await api(p, '/teams/' + task.team)).directAgentId, ctx.calc.id)
    return { row: row.id, activation: result.activationId, reply: result.id, task }
  })
  await check(p, '新会话仅停止等待，留在原页面自动收到已送达消息的后台结果', async () => {
    await fresh(dm)
    const row = await send(p, data(4))
    await click(p, '停止等待')
    const result = await settled(row)
    assert.match(result.contentText || result.content.text, /4\.00%/)
    const reply = message(p, result.id)
    await reply.waitFor({ timeout: 8500 })
    assert.equal(await reply.count(), 1)
    await shot(p, 'delayed')
    return { row: row.id, reply: result.id, activation: result.activationId }
  })
  await check(p, '更换分享目标，公开摘要和原始核算记录在两人账号回读互相隔离', async () => {
    await fresh(dm)
    const row = await send(p, data(9))
    await settled(row)
    await message(p, row.id).hover()
    await click(message(p, row.id), '分享到 Team')
    await choose(p, d.locator('select'), key)
    const summary = '北区清算差额待核对，请核对退货凭证 ' + batch
    await d.locator('textarea').fill(summary)
    const sent = await incoming(p, '/messages', () => click(d, '分享并开始讨论'))
    assert.equal(sent.conversationId, channel)
    const publicRows = await history(q, channel)
    assert.equal(publicRows.filter((x) => x.content.text === summary).length, 1)
    assert.ok(!JSON.stringify(publicRows).includes(row.content.text))
    const denied = await q.request.get(origin + '/api/v1/conversations/' + row.conversationId + '/messages')
    assert.ok([403, 404].includes(denied.status()))
    return { shared: sent.id, privateId: row.id, denied: denied.status() }
  })
  await check(p, '历史取消重命名，归档后删除独立对话与草稿，服务回读个人历史结果', async () => {
    await fresh(dm)
    const title = '待删除独立复核 ' + batch
    const row = await send(p, title)
    await settled(row)
    const draft = '不要发送 ' + batch
    await input(p).fill(draft)
    await saved((v) => JSON.stringify(v.DRAFTS).includes(draft), '临时会话草稿')
    await click(bar, '对话历史')
    const entry = d.locator('.session-entry').filter({ hasText: title })
    await click(entry, '重命名')
    await d.locator('input.grow').fill('不会生效')
    await click(d, '取消重命名')
    await click(entry, '归档对话')
    await click(modal(p), '归档')
    await saved(
      (v) => v.SESSIONS.content.sessions.find((x) => x.remoteId === row.conversationId && x.archived),
      '归档',
    )
    await click(bar, '对话历史')
    await click(d, '已归档')
    await click(entry, '删除对话')
    await click(modal(p), '删除')
    await saved(
      (v) =>
        !v.SESSIONS.content.sessions.some((x) => x.remoteId === row.conversationId) &&
        !JSON.stringify(v.DRAFTS).includes(draft),
      '删除个人历史',
    )
    await reload(p)
    await click(bar, '对话历史')
    await click(d, '已归档')
    assert.equal(await entry.count(), 0)
    await p.keyboard.press('Escape')
    return { deletedView: row.conversationId, removedDraft: true, scope: '个人历史和未发送草稿' }
  })
  await check(p, '专业 Bot 建议卡向普通所有者解释配置权限，返回后没有新建未授权 Bot', async () => {
    const agents = async () => (await api(p, '/agents?projectId=' + project.id)).map((a) => a.id).sort()
    const before = await agents()
    await fresh('main')
    const item = await send(p, '创建一位负责结算的 Bot ' + batch)
    await settled(item)
    await click(message(p, item.id), '编辑并确认Bot')
    await text(p, '没有配置权限').waitFor()
    await click(p, '返回')
    await input(p).waitFor()
    assert.deepEqual(await agents(), before)
    return { id: item.id, agentCount: before.length, unchanged: true }
  })
  await check(p, '已选私人助理停用，输入受限，切换备用来源后真实发送并回读核算结果', async () => {
    await route(p, 'personal')
    await choose(p, field(p, '私人助理来源'), 'alternate')
    await click(p, '确认更换')
    await saved((v) => v.WORKSPACE.content.assistantSources?.me === 'alternate', '备用来源')
    await ctx.disableStandby()
    await reload(p)
    await route(p, 'main')
    await btn(p, '更换 Bot').waitFor()
    assert.ok(await input(p).isDisabled())
    await shot(p, 'unavailable')
    await click(p, '更换 Bot')
    await at(p, 'personal')
    await choose(p, field(p, '私人助理来源'), 'cimi')
    await click(p, '确认更换')
    await saved((v) => v.WORKSPACE.content.assistantSources?.me === 'cimi', '重新绑定')
    await fresh('main')
    const row = await send(p, data(3))
    const answer = await settled(row)
    assert.match(answer.contentText || answer.content.text, /3\.00%/)
    return { disabled: ctx.standby.id, current: ctx.assistant.id, activation: answer.activationId }
  })
}
