import assert from 'node:assert/strict'

export async function run(ctx) {
  const {
    p,
    q,
    owner,
    peer,
    base,
    key,
    team,
    teamName,
    channel,
    sourceTitle,
    reportTitle,
    botName,
    partnerName,
    route,
    at,
    click,
    btn,
    field,
    text,
    modal,
    check,
    api,
    runWith,
    shot,
    batch,
    origin,
    roster,
    saved,
    confirmRead,
    reload,
    choose,
    upload,
    incoming,
    input,
    message,
    history,
    teamTask,
    room,
  } = ctx
  const main = p.locator('.home-main')
  const bar = p.locator('.topbar')
  const digest = p.locator('.digest')
  const home = async () => {
    await route(p, 'home')
    await main.waitFor()
  }
  const desk = field(p, '输入工作内容')
  const options = main.locator('.desk-pop')
  async function overlay(control) {
    await control.waitFor()
    const position = await control.evaluate((el) => {
      const r = el.getBoundingClientRect()
      for (let y = 80; y < innerHeight; y += 40)
        for (let x = innerWidth - 35; x > 0; x -= 50) {
          if (document.elementFromPoint(x, y) === el) return { x: x - r.left, y: y - r.top }
        }
    })
    assert.ok(position, '遮罩上找不到可点击位置')
    await control.click({ position })
  }
  const selectTarget = async (name, kind) => {
    await main.locator('.target-pick').click()
    await click(options, kind)
    await options.getByPlaceholder('搜索 Bot 或团队').fill(name)
    await options.locator('.desk-items button').filter({ hasText: name }).click()
    await main.locator('.target-pick').filter({ hasText: name }).waitFor()
  }
  const running = '复核华东日结 ' + batch
  const pending = '审核退货扣减单 ' + batch
  let active, review, version
  await check(p, '核对任务、发布附件、提交指定成果版本，接收者回读验收单', async () => {
    const members = await roster()
    const leader = members.find((x) => x.userId === owner.id).id
    const partner = members.find((x) => x.userId === peer.id).id
    const create = (who, title, assigned, id) =>
      runWith(
        who,
        '/tasks',
        'POST',
        {
          teamId: team.id,
          title,
          completionCriteria: '复核原始明细并签字',
          businessOwnerMemberId: assigned,
          acceptorMemberId: leader,
          acceptanceMode: 'MANUAL',
          autoStart: true,
        },
        id,
      )
    active = await create(p, running, leader, 'active')
    review = await create(p, pending, partner, 'review')
    assert.equal(active.status, 'IN_PROGRESS')
    const note = '东门店有效订单 120，退货 6 单，实际退货率 5%'
    const name = 'report-' + batch + '.txt'
    const uploaded = await q.request.post(
      origin + '/api/v1/workspaces/' + review.workspaceId + '/files:upload?path=' + name,
      {
        headers: { Origin: origin },
        multipart: { file: { name, mimeType: 'text/plain', buffer: Buffer.from(note) } },
      },
    )
    assert.equal((await uploaded.json()).code, 'OK')
    const path = '/tasks/' + review.id
    const item = await runWith(
      q,
      path + '/artifacts:publish',
      'POST',
      {
        teamId: team.id,
        rootTaskId: review.id,
        workspaceId: review.workspaceId,
        sourcePath: name,
        artifactName: reportTitle,
        note,
        visibility: 'TEAM',
      },
      'report',
    )
    version = item.version.id
    assert.equal((await api(p, '/artifact-versions/' + version + ':content')).content, note)
    const done = await runWith(
      q,
      path + ':submit',
      'POST',
      { expectedVersion: (await api(q, path)).version, artifactVersionIds: [version], note },
      'submit',
    )
    assert.equal((await api(p, path)).status, 'IN_REVIEW')
    assert.ok((await api(p, '/todos/' + done.todoId)).id)
    await reload(p)
    Object.assign(ctx, { active, review, version })
    return { running: active.id, review: review.id, version, todo: done.todoId }
  })
  await check(p, '工作台待我处理、继续工作、侧栏待办计数与全部入口不改变审批状态', async () => {
    await home()
    await digest.locator('.digest-line.decision').filter({ hasText: pending }).click()
    await p.locator('.main-area').getByText(pending, { exact: true }).first().waitFor()
    await home()
    await digest.locator('.digest-line').filter({ hasText: running }).click()
    await p.locator('.task-intro').getByText(running).waitFor()
    await home()
    await digest.locator('.tiny-link').first().click()
    await at(p, 'attention')
    await home()
    await digest.locator('.tiny-link').last().click()
    await at(p, 'tasks')
    const countLink = p.getByRole('link', { name: /待我处理/ })
    const badge = await countLink.evaluate((el) => ({
      id: el.dataset.audit,
      parent: el.closest('button')?.dataset.audit,
      text: el.innerText,
    }))
    assert.equal(badge.id, 'main-277-11')
    assert.notEqual(badge.parent, badge.id)
    await countLink.click()
    await at(p, 'attention')
    await home()
    await countLink.press('Enter')
    await at(p, 'attention')
    assert.equal((await api(p, '/tasks/' + review.id)).status, 'IN_REVIEW')
    return { running: active.id, review: review.id, decisionChanged: false, badge, keyboard: 'Enter' }
  })
  await check(p, '工作概览四个分类入口、执行中任务、团队、最近成果、目标和运行观测', async () => {
    const overview = async () => {
      await route(p, 'overview')
      await p.locator('.overview-page').waitFor()
    }
    for (const [from, to] of [
      ['查看待我处理', 'attention'],
      ['查看正在推进', 'tasks'],
      ['查看最近成果', 'artifacts'],
      ['查看已加入的 Teams', 'rooms'],
      ['目标与职责', 'goals'],
      ['运行观测与效能指标', 'monitor'],
      ['找专家', 'bots'],
    ]) {
      await overview()
      await click(p, from)
      await at(p, to)
    }
    await overview()
    await p.locator('.overview-tasks button').filter({ hasText: running }).first().click()
    await p.locator('.main-area').getByText(running, { exact: true }).first().waitFor()
    await overview()
    await p.locator('.overview-rooms button').filter({ hasText: teamName }).click()
    await input(p).waitFor()
    await overview()
    await shot(p, 'overview')
    await p.locator('.release-row').filter({ hasText: reportTitle }).click()
    await p.locator('.main-area').getByText(reportTitle, { exact: true }).first().waitFor()
    assert.equal((await api(p, '/tasks/' + review.id)).status, 'IN_REVIEW')
    return { review: review.id, version, categoryCount: 4 }
  })
  await check(p, '工作台搜索接收方，移除附件和知识引用后再选，确认公共频道仅收到保留项', async () => {
    await home()
    await main.locator('.target-pick').click()
    await overlay(btn(main, '关闭选择'))
    await options.waitFor({ state: 'hidden' })
    await selectTarget(botName, 'Bots')
    await main.locator('.target-pick').click()
    await options.locator('.desk-items button').filter({ hasText: '交给 Main Bot 协调' }).click()
    assert.equal(await main.locator('.target-pick').innerText(), '自动选择')
    await selectTarget(teamName, 'Teams')
    const chooseResource = async () => {
      await click(main, '引用资源')
      await options.getByPlaceholder('搜索可用资源').fill(sourceTitle)
      await options.locator('.desk-items button').filter({ hasText: sourceTitle }).click()
    }
    await chooseResource()
    await main.locator('.home-refs button').filter({ hasText: sourceTitle }).click()
    await chooseResource()
    const rejected = '撤下-' + batch + '.txt'
    await upload(p, btn(main, '添加附件'), rejected, '临时草稿不得发布')
    await main.locator('.home-refs button').filter({ hasText: rejected }).click()
    const kept = '公开结算-' + batch + '.txt'
    await upload(p, btn(main, '添加附件'), kept, '退款明细按净订单核对')
    const body = '请按引用的结算规则复核折扣，不包含内部注释 ' + batch
    await desk.fill(body)
    await saved((v) => JSON.stringify(v.DRAFTS).includes(kept), '公开工作台草稿')
    await shot(p, 'desk')
    const sent = await incoming(p, '/messages(:withFiles)?', () => click(main, '发送'))
    assert.equal(sent.conversationId, channel)
    const row = await confirmRead(
      async () => (await history(q, channel)).find((x) => x.id === sent.id),
      '复核方可见消息',
    )
    assert.equal(row.content.text, body)
    assert.ok(row.content.refs[0].includes(sourceTitle))
    assert.equal(row.content.files[0].name, kept)
    assert.ok(!JSON.stringify(row).includes(rejected))
    ctx.deskMessage = row
    return {
      id: row.id,
      refs: row.content.refs,
      file: row.content.files[0].name,
      attachmentId: row.content.files[0].id,
    }
  })
  await check(q, '接收端刷新后可下载工作台所发原件，逐字比对附件，检查撤下文件未送达', async () => {
    const row = ctx.deskMessage
    assert.ok(row)
    const file = row.content.files[0]
    const path = '/conversations/' + channel + '/messages/' + row.id + '/attachments/0'
    const response = await q.request.get(origin + '/api/v1' + path)
    assert.equal(response.status(), 200, '接收者只有文件名，未获取到工作台发送的原件')
    const bytes = await response.body()
    assert.equal(bytes.toString(), '退款明细按净订单核对')
    assert.equal(file.id, 0)
    await route(q, 'room/' + key)
    await reload(q)
    const [download] = await Promise.all([
      q.waitForEvent('download'),
      click(message(q, row.id), '下载 ' + file.name),
    ])
    const downloaded = await (await import('node:fs/promises')).readFile(await download.path())
    assert.deepEqual(downloaded, bytes)
    assert.equal(download.suggestedFilename(), file.name)
    await shot(q, 'received')
    return {
      message: row.id,
      attachment: path,
      bytes: bytes.length,
      status: response.status(),
      recipient: peer.id,
    }
  })
  await check(p, '工作台附件限制，单件超过 1 MB、总计超过 2 MB 或第九件均被拦截', async () => {
    await home()
    const add = btn(main, '添加附件')
    const refs = main.locator('.home-refs button')
    const file = (name, size) => ({
      name: name + '.bin',
      mimeType: 'application/octet-stream',
      buffer: Buffer.alloc(size, 13),
    })
    const offer = async (files) => {
      const [chooser] = await Promise.all([p.waitForEvent('filechooser'), add.click()])
      await chooser.setFiles(files)
      await p.locator('.desk-tools input[type=file]:enabled').waitFor({ state: 'attached' })
    }
    await offer([file('oversize', 1048577)])
    await p
      .getByText(/单个附件限 1 MB/)
      .first()
      .waitFor()
    assert.equal(await refs.count(), 0)
    await offer([file('a', 1048576), file('b', 1048576), file('excess', 1)])
    await refs.filter({ hasText: 'b.bin' }).waitFor()
    assert.equal(await refs.count(), 2)
    await saved((v) => v.DRAFTS?.content?.drafts?.['desk:me']?.files?.length === 2, '两件附件草稿')
    await refs.first().click()
    await refs.first().click()
    await offer(Array.from({ length: 9 }, (_, i) => file('sample' + i, 40)))
    await refs.filter({ hasText: 'sample7.bin' }).waitFor()
    assert.equal(await refs.count(), 8)
    assert.equal(await refs.filter({ hasText: 'sample8.bin' }).count(), 0)
    await shot(p, 'limits')
    for (let i = 0; i < 8; i++) await refs.first().click()
    await saved((v) => !v.DRAFTS?.content?.drafts?.['desk:me']?.files?.length, '清空附件')
    return { maxFiles: 8, maxBytes: 2097152, maxFile: 1048576 }
  })
  await check(p, '工作台自动化入口传入名称和执行者，手动试运行后保存并回读草稿', async () => {
    await home()
    await selectTarget(teamName, 'Teams')
    const title = '核对签约台账 ' + batch
    await desk.fill(title)
    await click(main, '安排自动化')
    const d = modal(p)
    const name = d.getByPlaceholder('每周用户反馈简报')
    assert.equal(await name.inputValue(), title)
    await d.getByPlaceholder('说明要做的工作、交付内容和验收标准').fill('核对退货单数并仅返回异常行')
    await choose(p, d.getByLabel('触发方式').first(), '手动')
    const preview = await incoming(p, '/routines/preview', () => click(d, '试运行'))
    assert.equal(preview.teamId, team.id)
    const draft = await incoming(p, '/routines', () => click(d, '保存草稿'))
    assert.equal(draft.status, '草稿')
    assert.ok((await api(p, base + '/routines')).some((x) => x.rule.id === draft.id))
    return { team: team.id, id: draft.id, status: draft.status }
  })
  await check(p, '工作台创建任务，概览发起任务和详情委托，分别回读独立任务编号', async () => {
    await home()
    await selectTarget(teamName, 'Teams')
    await desk.fill('汇总年度扣款')
    const a = await teamTask(p, btn(main, '创建任务'), '汇总年度扣款 ' + batch)
    await route(p, 'overview')
    const b = await teamTask(p, btn(p, '发起任务'), '确认稽核清单 ' + batch)
    await room()
    await bar.locator('button.page-label').click()
    const c = await teamTask(p, btn(modal(p), '委托任务'), '退款凭证检查 ' + batch)
    assert.equal(new Set([a.task, b.task, c.task]).size, 3)
    assert.equal(a.team, team.id)
    assert.equal(c.team, team.id)
    return [a, b, c]
  })
  await check(p, '服务连接、偏好、摘要频率和助理来源，刷新后预览摘要并核对私聊', async () => {
    await home()
    await click(bar, '服务连接')
    await click(modal(p), '查看运行记录')
    await at(p, 'monitor')
    await click(bar, '服务连接')
    await click(modal(p), '个人偏好')
    await field(p, '工作台称呼').waitFor()
    await choose(p, p.getByLabel('桌面右侧详情'), '收起')
    await choose(p, p.getByLabel(/私人助理的工作摘要/), '每周')
    await choose(p, field(p, '私人助理来源'), partnerName)
    await click(p, '确认更换')
    await saved(
      (v) =>
        v.WORKSPACE?.content.briefs?.me === '每周' &&
        v.WORKSPACE.content.assistantSources?.me === 'auditline',
      '摘要与来源',
    )
    await reload(p)
    assert.equal(await field(p, '私人助理来源').inputValue(), 'auditline')
    assert.equal(await p.getByLabel('桌面右侧详情').inputValue(), '收起')
    await choose(p, field(p, '私人助理来源'), 'cimi')
    await click(p, '确认更换')
    await choose(p, p.getByLabel('桌面右侧详情'), '跟随屏幕')
    await saved((v) => v.WORKSPACE.content.assistantSources?.me === 'cimi', '恢复助理')
    const sent = await incoming(p, '/messages', () => click(p, '预览工作摘要'))
    assert.ok(sent.content.text.includes('进展'))
    await message(p, sent.id).waitFor()
    await click(p, '全部协作任务')
    await at(p, 'tasks')
    return { message: sent.id, frequency: '每周', restored: 'cimi' }
  })
  await check(p, '工作台查进度自动填入并发送，打开任务卡后核对任务会话', async () => {
    await home()
    await main.locator('.target-pick').click()
    await options.locator('.desk-items button').filter({ hasText: '交给 Main Bot 协调' }).click()
    await click(main, '查进度')
    assert.equal(await desk.inputValue(), '我参与的任务进展怎么样了？')
    const sent = await incoming(p, '/messages', () => click(main, '发送'))
    const card = message(p, sent.id).locator('.chat-card')
    await card.locator('button.menu-row').first().waitFor()
    const name = await card.locator('button.menu-row .truncate').first().innerText()
    await card.locator('button.menu-row').first().click()
    await p.locator('.task-intro').getByText(name, { exact: true }).waitFor()
    return { message: sent.id, name }
  })
  await check(p, '帮助入口、移动端导航、错误会话安全返回以及反馈复制', async () => {
    await home()
    await click(bar, '使用帮助')
    await modal(p).locator('.help-row').filter({ hasText: '让小队协作' }).click()
    await at(p, 'rooms')
    await p.setViewportSize({ width: 390, height: 830 })
    await click(bar, '展开导航')
    await overlay(btn(p, '关闭导航'))
    await btn(p, '关闭导航').waitFor({ state: 'hidden' })
    await p.setViewportSize({ width: 1440, height: 940 })
    await route(p, 'room/absent' + batch)
    await click(p, '返回工作台')
    await main.waitFor()
    await click(bar, '我的反馈')
    const body = '页面建议以净订单展示退货比例 ' + batch
    await modal(p).locator('textarea').first().fill(body)
    await click(modal(p), '保存反馈')
    await saved((v) => v.REVIEWS?.content.feedback?.some((x) => x.body === body), '反馈')
    const clipboardContext = p.context()
    try {
      await clipboardContext.grantPermissions(['clipboard-read', 'clipboard-write'], { origin })
      await click(modal(p), '复制全部')
      await modal(p).getByText('已复制反馈', { exact: true }).waitFor()
      assert.ok((await p.evaluate(() => navigator.clipboard.readText())).includes(body))
    } finally {
      await clipboardContext.clearPermissions()
    }
    await p.keyboard.press('Escape')
    await reload(p)
    await click(bar, '我的反馈')
    await text(modal(p), body).waitFor()
    const fallback = modal(p).locator('textarea[readonly]')
    let fallbackId
    try {
      await clipboardContext.grantPermissions([], { origin })
      await click(modal(p), '复制全部')
      await fallback.waitFor()
      assert.ok((await fallback.inputValue()).includes(body))
      await fallback.focus()
      fallbackId = await fallback.getAttribute('data-audit')
      assert.ok(
        await fallback.evaluate((el) => el.selectionStart === 0 && el.selectionEnd === el.value.length),
      )
      await shot(p, 'copy-fallback')
    } finally {
      await clipboardContext.clearPermissions()
    }
    await p.keyboard.press('Escape')
    return { feedback: body, viewport: 390, copied: true, fallbackId }
  })
}
