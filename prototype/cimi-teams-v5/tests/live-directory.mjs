import { actor as signIn, origin as targetOrigin, serviceFetch, serviceId } from './production/session.mjs'
const production = process.env.CIMI_URL === targetOrigin
const actual = (id) => (production ? serviceId(id) : id)
import assert from 'node:assert/strict'
import { mkdir } from 'node:fs/promises'
import { fileURLToPath } from 'node:url'
import { createServer } from 'vite'
import { launch } from './browser.mjs'
import { record } from './evidence.mjs'

const origin = new URL(process.env.CIMI_URL || 'http://127.0.0.1:5186')
assert.ok(['localhost', '127.0.0.1'].includes(origin.hostname), '本脚本只使用本地联调服务')
const server = await createServer({
  root: fileURLToPath(new URL('../', import.meta.url)),
  server: { middlewareMode: true, hmr: false },
  appType: 'custom',
  configFile: false,
  optimizeDeps: { noDiscovery: true },
})
const fetchLive = globalThis.fetch
let browser
let archiveOnFailure
let actor = 'me'
let writes = 0
globalThis.fetch = (path, options) => {
  assert.ok(path.startsWith('/api/v1/') && !path.includes('/workbench/'))
  if (options.method !== 'GET') writes++
  if (production) return serviceFetch(path, actor, options)
  return fetchLive(new URL(path, origin), {
    ...options,
    headers: { ...options.headers, 'X-Cimi-Local-User': actor },
  })
}

try {
  const { newTeam, uid } = await server.ssrLoadModule('/src/store.js')
  const { api } = await server.ssrLoadModule('/src/live/api.js')
  const {
    connectDirectory,
    syncDirectory,
    ensureTarget,
    readTarget,
    incomingInvitations,
    respondToTeamInvitation,
  } = await server.ssrLoadModule('/src/live/directory.js')
  const post = (path, body) => api(path, { method: 'POST', body })
  const load = async (user, db = { userId: 'me', teams: [] }) => {
    actor = user
    const me = await api('/me')
    assert.equal(me.id, actual(user))
    const before = writes
    await connectDirectory(db, me, false)
    assert.equal(writes, before, '关闭示例初始化时，读取目录不得改动服务端数据')
    return db
  }
  const forbidden = (path) => assert.rejects(api(path), (error) => [403, 404].includes(error.status))
  const messages = (channel) => '/conversations/' + channel + '/messages'
  const send = (channel, text) =>
    post(messages(channel), {
      type: 'TEXT',
      clientMsgId: uid(),
      interactionMode: 'ASIDE',
      content: { text },
    })
  const owner = await load('me')
  assert.equal(owner.allowAgentCreation, true)
  const t = newTeam('顾言入职验收 ' + uid())
  owner.teams.push(t)
  t.bots.push(
    {
      id: 'mentor',
      name: '入职导师',
      job: '解答研发流程问题',
      instructions: '给出入职检查清单。',
      status: '已启用',
    },
    { id: 'notes', name: '个人笔记', job: '私人备忘', scope: 'private', createdBy: 'me', status: '已启用' },
  )
  const room = {
    id: 'orientation',
    name: '新人入职',
    job: '安排首周工作',
    owner: 'me',
    members: ['mentor'],
    leader: '',
    status: '已启用',
  }
  t.rooms.push(room)
  archiveOnFailure = async () => {
    if (!t.remoteId) return
    actor = 'me'
    const created = await api('/projects/' + t.remoteId)
    assert.equal(created.externalRef, 'v5:' + t.id)
    if (created.status === 'ARCHIVED') return
    if (room.remoteId) {
      const team = await api('/teams/' + room.remoteId)
      assert.equal(team.projectId, created.id)
      if (team.status !== 'ARCHIVED') await post('/teams/' + room.remoteId + ':archive')
    }
    assert.ok(['me', 'guest'].map(actual).includes(created.ownerUserId))
    actor = created.ownerUserId === actual('me') ? 'me' : 'guest'
    await post('/projects/' + t.remoteId + ':archive')
  }
  await syncDirectory(t, owner)
  const project = t.remoteId
  const select = (db) => db.teams.find((item) => item.remoteId === project)
  const mentor = t.bots.find((b) => b.id === 'mentor')
  const notes = t.bots.find((b) => b.id === 'notes')
  const group = await ensureTarget(t, room.id)
  const roster = () => api('/teams/' + group.teamId + '/members')
  assert.equal(
    (await roster()).some((m) => m.leader),
    false,
  )
  assert.ok((await api('/agents/' + mentor.remoteId)).autoPostOutput)
  t.description = '新同事第一周'
  mentor.instructions = '先确认工作岗位，再给出入职检查清单。'
  room.name = '研发新人入职'
  room.leader = 'mentor'
  room.roles = { mentor: '讲解工作流程' }
  await syncDirectory(t, owner)
  assert.equal((await api('/projects/' + project)).description, t.description)
  assert.equal((await api('/agents/' + mentor.remoteId)).instructions, mentor.instructions)
  assert.equal((await api('/teams/' + group.teamId)).name, room.name)
  assert.equal((await roster()).find((m) => m.leader)?.id, group.members.mentor)
  const before = writes
  await syncDirectory(t, owner)
  assert.equal(writes, before)
  console.log('PASS 工作空间、Bot 版本、职责、Leader 与重复保存', project)

  const invite = () => ({ id: uid(), name: production ? '待邀请成员' : '顾言', role: 'member' })
  t.invites = [invite()]
  await syncDirectory(t, owner)
  const pending = async () => (await api('/project-invitations')).find((i) => i.projectId === project)
  const guest = await load('guest')
  assert.equal(guest.allowAgentCreation, false)
  assert.equal(select(guest), undefined)
  const first = await pending()
  assert.ok(first && guest.workspaceInvitations.some((i) => i.id === first.id))
  await forbidden('/projects/' + project)
  actor = 'me'
  t.invites = []
  await syncDirectory(t, owner)
  actor = 'guest'
  await assert.rejects(post('/project-invitations/' + first.id + ':accept'), { code: 'COMMON_4090' })
  actor = 'me'
  t.invites = [invite()]
  await syncDirectory(t, owner)
  actor = 'guest'
  const accepted = '/project-invitations/' + (await pending()).id + ':accept'
  browser = await launch()
  const page = production
    ? await signIn(browser, 'guest')
    : await browser.newPage({
        viewport: { width: 1440, height: 940 },
        extraHTTPHeaders: { 'X-Cimi-Local-User': 'guest' },
      })
  page.setDefaultTimeout(15000)
  const issues = []
  page.on('pageerror', (error) => issues.push(error.message))
  page.on('response', (response) => {
    if (response.status() >= 400) issues.push(response.status() + ' ' + response.url())
  })
  if (!production) await page.addInitScript(() => sessionStorage.setItem('cimi.local.user', 'guest'))
  const evidence = 'test-results/directory/' + project
  await mkdir(evidence, { recursive: true })
  const button = (item, name) => item.getByRole('button', { name, exact: true })
  const picker = page.locator('.team-switch')
  const accept = async (row, path, shot) => {
    const confirm = button(row, '接受邀请')
    await confirm.waitFor()
    await page.screenshot({ path: evidence + '/' + shot + '.png' })
    const [response] = await Promise.all([
      page.waitForResponse((r) => r.request().method() === 'POST' && r.url().endsWith(path)),
      page.waitForEvent('load'),
      confirm.click(),
    ])
    assert.equal(response.status(), 200)
    await picker.waitFor()
  }
  if (production) await page.goto('about:blank')
  await page.goto(origin.href)
  await page.locator('.main-area, .start-workbench').waitFor()
  const connection = button(page, '服务连接')
  if (await connection.isVisible()) await connection.click()
  await accept(page.locator('.row.wrap').filter({ hasText: t.name }), accepted, 'workspace-invite')
  await post(accepted)
  const joined = select(await load('guest'))
  assert.equal(joined.members.find((m) => m.id === 'me').remoteId, actual('guest'))
  assert.equal(joined.rooms.length, 0)
  assert.ok(!joined.bots.some((b) => b.remoteId === notes.remoteId))
  await forbidden('/agents/' + notes.remoteId)
  await forbidden(messages(group.conversationId))
  console.log('PASS 撤回与接受工作空间邀请，待加入者无权读取私有定义和公共讨论')

  const refreshed = await load('me', owner)
  const workspace = select(refreshed)
  const team = workspace.rooms.find((r) => r.id === room.id)
  const newHire = workspace.members.find((m) => m.remoteId === actual('guest'))
  const pinned = workspace.bots.find((b) => b.id === 'mentor')
  pinned.fav = true
  workspace.bots = [pinned, ...workspace.bots.filter((b) => b !== pinned)]
  team.invites = [newHire.id]
  await syncDirectory(workspace, refreshed)
  const waiting = select(await load('guest'))
  const teamInvite = incomingInvitations(waiting).find((i) => i.teamId === group.teamId)
  assert.ok(teamInvite)
  await forbidden(messages(group.conversationId))
  await page.reload()
  const current = picker.locator('summary')
  const previous = (await current.innerText()).trim()
  if (previous !== t.name) {
    await current.click()
    await button(picker, t.name).click()
  }
  await button(page, '全部 Teams').click()
  await page.locator('.v5-directory .list-row').filter({ hasText: room.name }).waitFor()
  assert.equal(await button(page, '创建团队').count(), 0)
  assert.equal(await page.getByText('这里暂时没有团队').count(), 0)
  await accept(
    page.locator('.v5-directory .list-row').filter({ hasText: room.name }),
    '/team-invitations/' + teamInvite.id + ':accept',
    'team-invite',
  )
  await respondToTeamInvitation(teamInvite.id, true)
  const onboarded = select(await load('guest'))
  const shared = await ensureTarget(onboarded, room.id)
  assert.equal(shared.conversationId, group.conversationId)
  assert.notEqual(shared.members.me, group.members.me)
  const hello = await send(shared.conversationId, '顾言已完成开发环境配置，请安排代码走查。')
  assert.equal(hello.senderMemberId, shared.members.me)
  const mine = await ensureTarget(onboarded, 'mentor')
  const privateNote = await send(mine.conversationId, '我希望先熟悉接口约定。')
  actor = 'me'
  assert.equal((await ensureTarget(workspace, room.id)).members[newHire.id], shared.members.me)
  await syncDirectory(workspace, owner)
  const manager = select(await load('me', owner))
  assert.equal(manager.bots[0].id, 'mentor')
  assert.ok(manager.bots[0].fav)
  const updated = await ensureTarget(manager, room.id)
  assert.equal(updated.members[newHire.id], shared.members.me)
  assert.ok((await api(messages(group.conversationId))).items.some((m) => m.id === hello.id))
  const reply = await send(group.conversationId, '明早十点一起走查接口。')
  await button(page.locator('.directory-row').filter({ hasText: room.name }), '公共讨论').click()
  for (const message of [hello, reply]) {
    const row = page.locator('[data-message="' + message.id + '"]')
    await row.waitFor()
    assert.equal(await row.locator('.message-text').textContent(), message.content.text)
  }
  assert.deepEqual(issues, [])
  await page.screenshot({ path: evidence + '/conversation.png' })
  if (previous !== t.name) {
    await current.click()
    const saved = button(picker, previous)
    if (await saved.isVisible()) {
      await Promise.all([
        page.waitForResponse(
          (r) => r.request().method() === 'PUT' && r.url().endsWith('/me/workbench/views'),
        ),
        saved.click(),
      ])
    }
  }
  await browser.close()
  browser = null
  console.log('PASS 顾言在 Chrome 接受工作空间和团队邀请后打开公共讨论', evidence)
  const theirs = await ensureTarget(manager, 'mentor')
  assert.notEqual(theirs.teamId, mine.teamId)
  assert.deepEqual(Object.keys(theirs.members).sort(), ['me', 'mentor'])
  await forbidden(messages(mine.conversationId))
  await forbidden('/teams/' + mine.teamId)
  const restored = select(await load('guest'))
  assert.deepEqual(await ensureTarget(restored, 'mentor'), mine)
  await forbidden(messages(theirs.conversationId))
  assert.ok((await api(messages(mine.conversationId))).items.some((m) => m.id === privateNote.id))
  assert.ok((await api(messages(group.conversationId))).items.some((m) => m.id === reply.id))
  const channels = await api('/conversations?teamId=' + shared.teamId)
  assert.equal(channels.filter((c) => c.defaultChannel).length, 1)
  console.log(
    'PASS 团队邀请、公共讨论双向发言、同 Bot 双账号私聊隔离和刷新恢复',
    shared.teamId,
    shared.conversationId,
  )

  actor = 'me'
  const person = (t, remoteId) => t.members.find((item) => item.remoteId === actual(remoteId))
  person(manager, 'guest').role = 'viewer'
  await syncDirectory(manager, owner)
  const readOnly = select(await load('guest'))
  assert.equal(person(readOnly, 'guest').role, 'viewer')
  await assert.rejects(send(group.conversationId, '观察员不能发表消息'), { status: 403 })
  await assert.rejects(
    post('/teams/personal', {
      projectId: project,
      agentDefinitionId: mentor.remoteId,
      displayName: mentor.name,
    }),
    { status: 403 },
  )
  const transfer = async (db, t, from, to) => {
    person(t, from).role = 'admin'
    person(t, to).role = 'owner'
    t.owner = person(t, to).id
    await syncDirectory(t, db)
    assert.equal((await api('/projects/' + project)).ownerUserId, actual(to))
  }
  actor = 'me'
  person(manager, 'guest').role = 'member'
  await syncDirectory(manager, owner)
  await transfer(owner, manager, 'me', 'guest')
  const successor = await load('guest')
  assert.equal(select(successor).owner, 'me')
  await transfer(successor, select(successor), 'guest', 'me')
  const returned = select(await load('me', owner))
  assert.equal(returned.owner, 'me')
  assert.equal(person(returned, 'guest').role, 'admin')
  console.log('PASS 观察员只读限制和负责人双向交接，原负责人保留管理员身份')

  const roleBot = returned.bots.find((b) => b.id === 'mentor')
  const archive = returned.rooms.find((r) => r.id === room.id)
  roleBot.status = '已停用'
  await syncDirectory(returned, owner)
  assert.equal((await roster()).find((m) => m.id === group.members.mentor).status, 'PAUSED')
  const noMutation = writes
  assert.equal((await readTarget(returned, 'mentor')).teamId, theirs.teamId)
  assert.equal(writes, noMutation)
  await assert.rejects(ensureTarget(returned, 'mentor'), /接收者不可用/)
  roleBot.status = '已启用'
  await syncDirectory(returned, owner)
  assert.equal((await roster()).find((m) => m.id === group.members.mentor).status, 'ACTIVE')
  assert.deepEqual(await ensureTarget(returned, 'mentor'), theirs)
  console.log('PASS 停用及重新启用 Bot，恢复原私聊和团队成员')

  archive.status = '已归档'
  await syncDirectory(returned, owner)
  archive.status = '已启用'
  await syncDirectory(returned, owner)
  assert.equal((await ensureTarget(returned, room.id)).conversationId, group.conversationId)
  archive.status = '已归档'
  await syncDirectory(returned, owner)
  returned.status = '已停用'
  await syncDirectory(returned, owner)
  assert.equal((await api('/projects/' + project)).status, 'DISABLED')
  await assert.rejects(send(theirs.conversationId, '工作空间已停用'), (error) =>
    [403, 409, 422].includes(error.status),
  )
  returned.status = '已归档'
  await syncDirectory(returned, owner)
  assert.equal((await api('/projects/' + project)).status, 'ARCHIVED')
  archiveOnFailure = null
  await record('directory', {
    project,
    team: shared.teamId,
    channel: shared.conversationId,
    screenshots: evidence,
  })
} finally {
  try {
    await browser?.close()
    await archiveOnFailure?.()
  } finally {
    globalThis.fetch = fetchLive
    await server.close()
  }
}
