import assert from 'node:assert/strict'
import { mkdir, writeFile } from 'node:fs/promises'
import { launch } from '../browser.mjs'
import { actor, api, origin, results } from './session.mjs'

await mkdir(results, { recursive: true })
const browser = await launch()
try {
  const run = Date.now().toString(36)
  const pages = {},
    users = {}
  for (const role of ['owner', 'dev', 'reviewer', 'guest']) {
    const page = (pages[role] = await actor(browser, role))
    users[role] = (await api(page, '/me')).id
  }
  assert.equal(new Set(Object.values(users)).size, 4)
  const { owner, guest } = pages
  const post = (path, body) => api(owner, path, 'POST', body)
  const get = (path) => api(owner, path)
  const name = 'Cimi Teams 交付验收'
  if (!(await get('/projects')).length) {
    await owner.getByLabel('工作空间名称').fill(name)
    await owner.getByRole('button', { name: '创建工作空间' }).click()
    await owner.locator('.main-area').waitFor()
    await owner.screenshot({ path: results + 'first-workspace.png' })
  }
  const project = (await get('/projects')).find((p) => p.name === name)
  assert.ok(project)
  const projectId = project.id
  const base = '/projects/' + projectId
  for (const role of ['dev', 'reviewer']) {
    if ((await get(base + '/members')).some((m) => m.userId === users[role])) continue
    const prior = (await api(pages[role], '/project-invitations')).find((i) => i.projectId === projectId)
    const invitation = prior || (await post(base + '/invitations', { userId: users[role], role: 'MEMBER' }))
    await api(pages[role], '/project-invitations/' + invitation.id + ':accept', 'POST')
    assert.ok((await api(pages[role], '/projects')).some((p) => p.id === projectId))
  }
  assert.ok(!(await api(guest, '/projects')).some((p) => p.id === projectId))
  const agents = await get('/agents?projectId=' + projectId)
  const agent =
    agents.find((a) => (a.scope?.clientKey || a.clientKey) === 'ledger') ||
    (await post('/agents', {
      projectId,
      clientKey: 'ledger',
      name: '核算专员',
      personal: false,
      providerCode: 'OPENCODE_ACP',
      model: 'teams-calculator',
      instructions: '仅依据本次发送的明细计算退货率和对账差异。',
      autoPostOutput: true,
    }))
  const agentId = agent.id
  async function team(clientKey, name, roles) {
    const team =
      (await get('/teams?scope=MINE&projectId=' + projectId)).find((t) => t.clientKey === clientKey) ||
      (await post('/teams', { projectId, clientKey, name, description: '独立环境内的协作验收' }))
    const base = '/teams/' + team.id
    const roster = await get(base + '/members')
    const members = roles
      .filter((r) => !roster.some((m) => m.userId === users[r]))
      .map((r) => ({ type: 'HUMAN', userId: users[r] }))
    if (!roster.some((m) => m.agentDefinitionId === agentId))
      members.push({
        type: 'AGENT',
        agentDefinitionId: agentId,
        displayName: agent.name,
        responsibility: '核算与复核',
      })
    if (members.length) await post(base + '/members', { members })
    const latest = await get(base + '/members')
    if (['sprint', 'sales'].includes(clientKey) && !latest.some((m) => m.leader))
      await post(base + '/members/' + latest.find((m) => m.agentDefinitionId === agentId).id + ':setLeader')
    for (const role of roles)
      assert.ok((await api(pages[role], base + '/members')).some((m) => m.userId === users[role]))
    return team
  }
  const first = await team('sprint', '研发小队', ['dev', 'reviewer'])
  const second = await team('studio', '交付团队', ['reviewer'])
  const sales = await team('sales', '经营核算组', ['reviewer'])
  const teamId = first.id,
    secondTeamId = second.id
  const channelId = (await get('/conversations?teamId=' + teamId + '&type=TEAM_CHANNEL')).find(
    (c) => c.defaultChannel,
  ).id
  const disclosure = await guest.request.get(origin + '/api/v1/conversations/' + channelId + '/messages')
  assert.ok([403, 404].includes(disclosure.status()))
  const ownerMember = (await get('/teams/' + teamId + '/members')).find((m) => m.userId === users.owner)
  const task = await api(
    owner,
    '/tasks',
    'POST',
    {
      teamId,
      title: '核对发布单 ' + run,
      description: '核对交付证据',
      completionCriteria: '交接清单和测试通过',
      businessOwnerMemberId: ownerMember.id,
      acceptorMemberId: ownerMember.id,
      acceptanceMode: 'MANUAL',
      priority: 'MEDIUM',
      autoStart: false,
    },
    { 'Idempotency-Key': 'check-' + run },
  )
  const snapshot = {
    run,
    projectId,
    teamId,
    secondTeamId,
    salesTeamId: sales.id,
    channelId,
    agentId,
    taskId: task.id,
    users,
    teamName: first.name,
    secondTeamName: second.name,
  }
  await writeFile(results + 'fixture.json', JSON.stringify(snapshot, null, 2) + '\n')
  console.log('PASS', snapshot)
} finally {
  await browser.close()
}
