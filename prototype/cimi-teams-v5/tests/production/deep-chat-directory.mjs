import assert from 'node:assert/strict'

export async function run(ctx) {
  const {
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
    input,
    choose,
    reload,
    api,
    confirmRead,
    report,
    batch,
    teamName,
    supportName,
    sourceTitle,
    botName,
    partnerName,
    key,
    supportKey,
    p,
    q,
    peer,
    post,
    calc,
    team,
    roster,
    saved,
    room,
    savedRoom,
  } = ctx
  const drawer = p.locator('.chat-inspector')
  const bar = p.locator('.topbar')
  const catalog = p.locator('.member-search')
  const teamRow = p.locator('.directory-row').filter({ hasText: teamName })
  const selected = async (el) => assert.equal(await el.getAttribute('aria-pressed'), 'true')
  const memberButtons = catalog.locator('.catalog-scroll button')
  const rosterScreen = async () => {
    await room()
    if (!(await drawer.locator('.team-roster').isVisible())) await click(p, '查看成员')
    await drawer.locator('.team-roster').waitFor()
  }
  const detail = async () => {
    await room()
    await bar.locator('button.page-label').click()
    await modal(p).getByRole('heading', { name: teamName, exact: true }).waitFor()
  }
  await check(p, '目录模板空态回到全部，团队名称进入公共讨论，版本记录与分享服务入口', async () => {
    await click(p, '全部 Teams')
    await click(p, '模板')
    await click(p, '浏览全部')
    await teamRow.locator('.directory-name').click()
    await at(p, 'room')
    await detail()
    await modal(p)
      .getByRole('button', { name: /版本与改进/ })
      .click()
    await text(modal(p), '仅有初始版本').waitFor()
    await click(modal(p), '发布与分享')
    await at(p, 'services')
    await route(p, 'rooms')
    await click(p, '可用服务')
    await click(p, '查看服务目录')
    await at(p, 'services')
    return { team: team.id, service: true, version: '初始版本' }
  })
  await check(p, 'Agent Hub 切换本地设备、离线入口与未授权编辑边界', async () => {
    await route(p, 'bots')
    await click(p, '引用已有 Agent')
    await p.getByPlaceholder('搜索 Agent 名称、职责').fill(botName)
    await p.locator('.list-row').filter({ hasText: botName }).waitFor()
    await click(p, '本地 Cimi Code')
    await p
      .getByText(/本地设备离线/)
      .first()
      .waitFor()
    await click(p, '设备与连接')
    await at(p, 'environments')
    await route(p, 'bots')
    await p.locator('.directory-row').filter({ hasText: botName }).locator('.directory-name').click()
    await bar.locator('button.page-label').click()
    assert.equal(await btn(modal(p), '编辑 Agent').count(), 0)
    await click(modal(p), '开始对话')
    await input(p).waitFor()
    return { agent: calc.id, editor: false }
  })
  await check(p, '编辑团队成员职责、Leader、资源、招募预算、限量试用范围并回读新版本', async () => {
    await room()
    if (!(await drawer.isVisible())) await click(p, '协作详情')
    await click(drawer.locator('.manage-room').locator('..'), '团队设置')
    await field(p, '团队名称').waitFor()
    await choose(p, p.getByLabel(/Leader · 仅 Bot/), botName)
    await choose(p, p.getByLabel(/默认协作模式/), 'Leader 协调')
    await p.getByLabel(/临时团队/).check()
    await p.locator('.builder-summary button').filter({ hasText: '团队资源' }).click()
    const policy = '退货明细必须包含渠道编号，复核后归档'
    const duty = '核查门店日结与优惠券冲抵'
    await field(p, '团队工作规范').fill(policy)
    await field(p, botName + '的职责').fill(duty)
    await choose(p, p.getByLabel(/发言规则/), '主动')
    const resource = p.locator('.resource-choices button').filter({ hasText: sourceTitle })
    await resource.click()
    await selected(resource)
    await click(p, '成员与招募')
    await p.getByPlaceholder('搜索可联系的团队').fill(supportName)
    const link = p.locator('.partners-list button').filter({ hasText: supportName })
    await link.click()
    await selected(link)
    await p.getByLabel(/允许自主招募/).check()
    await p.getByLabel(/允许动态创建 Bot/).check()
    await field(p, '每个任务最多招募人数').fill('2')
    await field(p, '额外预算上限（元）').fill('18')
    await click(p, '持续改进')
    await p.getByLabel(/自动复盘/).uncheck()
    await p.getByLabel(/允许团队限量试用/).check()
    await click(p, '报告展示')
    await click(p, '非强制提示')
    await field(p, '最多试用任务数').fill('2')
    await field(p, '额外预算上限（元）').fill('7')
    await shot(p, 'trial')
    await click(p, '预览配置')
    await click(p, '保存模板')
    await saved((v) => v.DIRECTORY?.content.templates.some((x) => x.name === teamName), '保存配置模板')
    await click(p, '保存新版本')
    await input(p).waitFor()
    const member = await confirmRead(
      async () =>
        (await roster()).find(
          (x) => x.agentDefinitionId === calc.id && x.leader && x.responsibility === duty,
        ),
      '项目角色',
    )
    const record = await savedRoom((x) => x.instructions === policy && x.allowTrial)
    assert.deepEqual(
      [record.recruitLimit, record.recruitBudget, record.trialLimit, record.trialBudget],
      [2, 18, 2, 7],
    )
    assert.ok(
      record.trialScope.includes('报告展示') &&
        record.access.includes(batch) &&
        record.partnerIds.includes(supportKey),
    )
    assert.equal(record.autoReview, false)
    assert.equal(record.temporary, true)
    await reload(p)
    await input(p).waitFor()
    await detail()
    await modal(p)
      .getByText(/版本与改进/)
      .click()
    await modal(p)
      .getByText(new RegExp('由' + botName + '协调'))
      .waitFor()
    await click(modal(p), '保存模板')
    await click(modal(p), '改进记录')
    await at(p, 'evolution')
    return {
      member: member.id,
      trial: record.trialScope,
      budget: record.trialBudget,
      leader: member.leader,
      version: record.version,
      resource: record.access,
      partners: record.partnerIds,
    }
  })
  await check(p, '通过已保存模板创建独立副本，移除再选回成员并回读新团队', async () => {
    await route(p, 'rooms')
    await click(p, '模板')
    await click(p.locator('.list-row').filter({ hasText: teamName }), '套用模板')
    const clone = '月结独立验收 ' + batch
    await field(p, '团队名称').fill(clone)
    await catalog.locator('.selected-people button').filter({ hasText: botName }).click()
    await click(catalog, 'Bot')
    await memberButtons.filter({ hasText: botName }).click()
    await choose(p, p.getByLabel(/Leader · 仅 Bot/), botName)
    await click(p, '预览配置')
    const created = await incoming(p, '/teams', () => click(p, '确认创建'))
    await input(p).waitFor()
    assert.notEqual(created.id, team.id)
    assert.equal(created.name, clone)
    const members = await api(p, '/teams/' + created.id + '/members')
    assert.ok(members.some((x) => x.agentDefinitionId === calc.id))
    const source = await api(p, '/teams/' + team.id)
    assert.equal(source.name, teamName)
    return { source: team.id, created: created.id, memberCount: members.length }
  })
  await check(p, '从侧栏创建 Team，填写用途和核算成员，确认入库', async () => {
    await route(p, 'home')
    await click(p, '创建 Team')
    const name = '年审发票归档 ' + batch
    await field(p, '团队名称').fill(name)
    await field(p, '团队用途').fill('年审归档及发票复核')
    await memberButtons.filter({ hasText: partnerName }).click()
    await click(p, '预览配置')
    const created = await incoming(p, '/teams', () => click(p, '确认创建'))
    await input(p).waitFor()
    assert.equal((await api(p, '/teams/' + created.id)).name, name)
    return { team: created.id }
  })
  await check(p, '成员抽屉邀请真人，复核人拒绝不入组，再邀请后接受且双方可见', async () => {
    await rosterScreen()
    await click(drawer, '添加成员')
    await click(catalog, '真人')
    await memberButtons.filter({ hasText: peer.name }).click()
    await click(drawer, '确认更新成员')
    const invite = await confirmRead(
      async () => (await api(q, '/team-invitations')).find((x) => x.teamId === team.id),
      '团队邀请',
    )
    await route(q, 'rooms')
    await reload(q)
    const row = q.locator('.list-row').filter({ hasText: teamName })
    await incoming(q, '/team-invitations/' + invite.id + ':decline', () => click(row, '拒绝'))
    await row.waitFor({ state: 'hidden' })
    assert.ok(!(await roster()).some((x) => x.userId === peer.id))
    assert.ok(!(await api(q, '/team-invitations')).some((x) => x.id === invite.id))
    const again = await post('/teams/' + team.id + '/invitations', { userId: peer.id, role: 'MEMBER' })
    await reload(q)
    await incoming(q, '/team-invitations/' + again.id + ':accept', () => click(row, '接受邀请'))
    const joined = await confirmRead(
      async () => (await roster()).find((x) => x.userId === peer.id),
      '确认加入',
    )
    await reload(p)
    await rosterScreen()
    await drawer.locator('.list-row').filter({ hasText: peer.name }).waitFor()
    await route(q, 'room/' + key)
    await input(q).waitFor()
    await shot(p, 'members')
    return { declined: invite.id, accepted: again.id, member: joined.id }
  })
  if (!(await roster()).some((x) => x.userId === peer.id)) {
    await post('/teams/' + team.id + '/members', { members: [{ type: 'HUMAN', userId: peer.id }] })
    report.prerequisites.push('前序邀请失败后为独立功能检查补充成员')
    await reload(q)
    await reload(p)
  }
  await check(p, '成员面板进入团队设置，限量试用和核算员变更回读，跳转改进记录', async () => {
    await rosterScreen()
    await click(drawer.locator('.team-roster'), '团队设置')
    await click(p, '持续改进')
    assert.ok(await p.getByLabel(/允许团队限量试用/).isChecked())
    assert.equal(await field(p, '最多试用任务数').inputValue(), '2')
    await click(p, '改进记录')
    await at(p, 'evolution')
    return { reopened: true }
  })
}
