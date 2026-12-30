import { api, standalone } from './api.js'
import { addDiscussion, newTeam } from '../store.js'
import { bindRoom, openPersonal, readAddress, saveRoom } from './directoryTeams.js'

const accounts = new WeakMap()
const directories = new WeakMap()
const post = (path, body) => api(path, { method: 'POST', body })
const patch = (path, body) => api(path, { method: 'PATCH', body })
const ref = (t) => 'v5:' + t.id
const projectCode = (t) => 'V5_' + t.id.toUpperCase()
const scopedAgents = (project) => api('/agents?projectId=' + encodeURIComponent(project))
const byId = (items, id) => items.find((item) => item.id === id)
const orderLike = (items, previous) => {
  const rank = new Map(previous.map((item, i) => [item.id, i]))
  return items.sort((a, b) => (rank.get(a.id) ?? previous.length) - (rank.get(b.id) ?? previous.length))
}

function directory(t, db, project) {
  const state = {
    t,
    db,
    account: accounts.get(db),
    project,
    roles: new Map(),
    agents: new Map(),
    rooms: new Map(),
    targets: new Map(),
    invitations: new Map(),
    reenabled: new Set(),
  }
  directories.set(t, state)
  return state
}

function addPerson(state, member, profile, previous) {
  const isMe = profile.id === state.account.me.id
  const id = isMe ? 'me' : previous?.id || (profile.id === 'me' ? 'user-me' : profile.id)
  const role = member.role.toLowerCase()
  const person = {
    ...previous,
    id,
    remoteId: profile.id,
    role,
    name: profile.displayName || profile.username,
    job: previous?.job || profile.department || '协作成员',
  }
  state.roles.set(profile.id, member.role)
  return person
}

function botFields(bot) {
  return {
    name: bot.name.trim(),
    description: bot.job || '',
    model: bot.model || '通用模型',
    instructions: bot.instructions?.trim() || bot.job || bot.name,
  }
}

function loadBot(agent, previous) {
  const personal = !!agent.scope?.privateUserId
  const bot = {
    id: agent.scope?.clientKey || agent.id,
    skills: [],
    env: '云端',
    auth: 'A1',
    fav: false,
    ...previous,
    remoteId: agent.id,
    name: agent.name,
    job: agent.description || '',
    model: agent.model,
    instructions: agent.instructions,
    providerCode: agent.providerCode,
    origin: agent.scope ? previous?.origin || '工作空间' : 'Agent Hub',
    global: !agent.scope,
    version: agent.currentVersionNo + '.0',
    status: agent.status === 'ACTIVE' ? '已启用' : '已停用',
    scope: personal ? 'private' : 'workspace',
    createdBy: personal ? 'me' : previous?.createdBy,
  }
  delete bot.teamId
  return bot
}

export function availableAgents(t) {
  const state = directories.get(t)
  if (!state) return []
  return state.account.global.filter((a) => a.status === 'ACTIVE').map((a) => loadBot(a))
}

export function canManageAgents(t) {
  return !!directories.get(t)?.db.allowAgentCreation
}

export function incomingInvitations(t) {
  return directories.get(t)?.account.incoming.filter((item) => item.projectId === t.remoteId) || []
}

export async function respondToTeamInvitation(id, accept) {
  await post('/team-invitations/' + id + (accept ? ':accept' : ':decline'))
}

export async function refreshProjectInvitations(workspace) {
  const state = directories.get(workspace)
  if (state) await readInvitations(state)
}

async function readInvitations(state, room) {
  const { t, invitations } = state
  const path = room ? '/teams/' + room.remoteId : '/projects/' + t.remoteId
  const sent = await api(path + '/invitations')
  invitations.set(path, new Map(sent.map((invite) => [invite.userId, invite.id])))
  if (room) {
    room.invites = sent
      .map((invite) => t.members.find((m) => m.remoteId === invite.userId)?.id)
      .filter(Boolean)
  } else {
    t.invites = sent.map((invite) => ({
      id: invite.id,
      remoteId: invite.userId,
      name: invite.displayName,
      role: invite.role.toLowerCase(),
      by: invite.invitedBy,
      sentAt: invite.createTime,
    }))
  }
}

async function saveInvitations(state, room) {
  const { t, invitations, account } = state
  const path = room ? '/teams/' + room.remoteId : '/projects/' + t.remoteId
  if (!invitations.has(path)) invitations.set(path, new Map())
  const sent = invitations.get(path)
  const desired = new Set()
  for (const item of (room || t).invites || []) {
    const invite = room ? byId(t.members, item) : item
    if (!invite) continue
    const userId = await resolveUser(invite, account)
    desired.add(userId)
    if (sent.has(userId)) continue
    const role = room ? 'MEMBER' : invite.role.toUpperCase()
    const result = await post(path + '/invitations', { userId, role })
    sent.set(userId, result.id)
    if (!room) invite.remoteId = userId
  }
  for (const [userId, id] of sent) {
    if (desired.has(userId)) continue
    await api(path + '/invitations/' + id, { method: 'DELETE' })
    sent.delete(userId)
  }
}

async function readProject(state, teams, channels, initialize) {
  const { t, project, account } = state
  const [members, agents] = await Promise.all([
    api('/projects/' + project.id + '/members'),
    scopedAgents(project.id),
  ])
  const prior = { members: t.members, bots: t.bots, rooms: t.rooms }
  t.remoteId = project.id
  t.name = project.name
  if (standalone) t.groupAccess = project.discoverable ? '组织内可申请' : '工作空间成员'
  t.description = project.description || ''
  t.status = { ACTIVE: '已启用', ARCHIVED: '已归档', DISABLED: '已停用' }[project.status]
  t.members = await Promise.all(
    members.map(async (m) => {
      if (!account.users.has(m.userId)) {
        account.users.set(m.userId, api('/users/' + encodeURIComponent(m.userId)))
      }
      const previous = prior.members.find((p) => (p.remoteId || p.id) === m.userId)
      return addPerson(state, m, await account.users.get(m.userId), previous)
    }),
  )
  if (!byId(t.members, 'me')) throw new Error('工作空间成员资格已失效，请刷新')
  t.owner =
    t.members.find((p) => p.remoteId === project.ownerUserId && p.role === 'owner')?.id ||
    t.members.find((p) => p.role === 'owner')?.id

  const mine = teams.filter((team) => team.projectId === project.id)
  const direct = mine.filter((team) => team.directAgentId)
  const rooms = mine.filter((team) => !team.directAgentId)
  const rosters = await Promise.all(rooms.map((team) => api('/teams/' + team.id + '/members')))
  const included = new Set([
    ...rosters.flat().map((m) => m.agentDefinitionId),
    ...direct.map((team) => team.directAgentId),
    ...prior.bots.map((b) => b.remoteId),
  ])
  t.bots = [...agents, ...account.global.filter((a) => included.has(a.id))].map((a) => {
    const previous = prior.bots.find((b) => b.remoteId === a.id || b.id === a.scope?.clientKey)
    state.agents.set(a.id, a)
    return loadBot(a, previous)
  })
  for (const team of direct) {
    const bot = t.bots.find((b) => b.remoteId === team.directAgentId)
    if (bot) bot.teamId = team.id
  }
  t.rooms = rooms.map((team, i) => {
    const previous = prior.rooms.find((r) => r.remoteId === team.id || r.id === team.clientKey)
    const room = bindRoom(state, team, rosters[i], channels, previous)
    if (initialize && previous && room.status === '已启用') {
      room.members = [...new Set([...previous.members, ...room.members])]
      room.leader ||= previous.leader
    }
    return room
  })
  t.invites = []
  await Promise.all([
    ...(['OWNER', 'ADMIN'].includes(project.myRole) ? [readInvitations(state)] : []),
    ...t.rooms.filter((room) => room.canManage).map((room) => readInvitations(state, room)),
  ])
  if (initialize) {
    for (const key of ['members', 'bots', 'rooms']) {
      for (const item of prior[key]) if (!byId(t[key], item.id)) t[key].push(item)
    }
    await syncDirectory(t, state.db)
  }
  for (const key of ['members', 'bots', 'rooms']) orderLike(t[key], prior[key])
  const available = new Set([...t.rooms, ...t.bots].map((item) => item.id))
  if (!available.has(t.main)) t.main = ''
  t.sessions = t.sessions.filter(
    (s) => available.has(s.target) && (s.kind === 'public' || s.taskId || s.userId === 'me'),
  )
  for (const r of t.rooms) addDiscussion(t, r.id)
}

export async function connectDirectory(db, me, seed = false, knownProjects) {
  const [projects, global, teams, channels, incoming, invited] = await Promise.all([
    knownProjects || api('/projects'),
    api('/agents'),
    api('/teams?scope=MINE'),
    api('/conversations?type=TEAM_CHANNEL'),
    api('/team-invitations'),
    api('/project-invitations'),
  ])
  db.workspaceInvitations = invited
  db.allowAgentCreation = !!me.roles?.some((role) =>
    ['SUPER_ADMIN', 'PLATFORM_ADMIN', 'ADMIN'].includes(role),
  )
  accounts.set(db, { me, global, incoming, users: new Map([[me.id, me]]) })
  const seedable = (t) => seed && me.id === 'me' && !t.remoteId && ['design', 'ops'].includes(t.id)
  const workspaces = []
  const remaining = new Set(projects)
  for (const t of db.teams) {
    const previousUser = byId(t.members, 'me')?.remoteId
    if (previousUser && previousUser !== me.id) continue
    if (t.status === '草稿' && !t.remoteId) {
      workspaces.push(t)
      continue
    }
    const initialize = seedable(t)
    const project = projects.find(
      (p) =>
        p.id === t.remoteId ||
        (initialize && p.externalRef === ref(t) && p.code === projectCode(t) && p.ownerUserId === me.id),
    )
    if (!project && !initialize) continue
    if (project) {
      remaining.delete(project)
      await readProject(directory(t, db, project), teams, channels, initialize && project.status === 'ACTIVE')
    } else await syncDirectory(t, db)
    workspaces.push(t)
  }
  for (const project of remaining) {
    const t = newTeam(project.name)
    t.id = project.externalRef?.startsWith('v5:') ? project.externalRef.slice(3) : project.id
    if (byId(workspaces, t.id)) t.id = project.id
    t.bots = []
    t.members = []
    await readProject(directory(t, db, project), teams, channels, false)
    workspaces.push(t)
  }
  db.teams = workspaces
  if (!byId(db.teams, db.teamId)) db.teamId = db.teams[0]?.id
}

async function resolveUser(member, account) {
  if (member.id === 'me') return account.me.id
  if (member.remoteId) return member.remoteId
  if (['yan', 'lu', 'guest'].includes(member.id)) return member.id
  const users = await api('/users?keyword=' + encodeURIComponent(member.name) + '&limit=100')
  const matches = users.filter((u) => u.username === member.name || u.displayName === member.name)
  if (matches.length !== 1) throw new Error('无法确认成员「' + member.name + '」，请输入唯一的姓名或工号')
  return matches[0].id
}

async function savePeople(state) {
  const { t, roles, account } = state
  const path = '/projects/' + t.remoteId + '/members'
  const desired = new Map()
  for (const m of t.members) {
    m.remoteId = await resolveUser(m, account)
    if (desired.has(m.remoteId)) throw new Error('该用户已在工作空间中 · ' + m.name)
    desired.set(m.remoteId, m.role.toUpperCase())
  }
  const members = [...desired].filter(([id]) => !roles.has(id)).map(([userId, role]) => ({ userId, role }))
  if (members.length) {
    const added = await post(path, { members })
    for (const m of added) roles.set(m.userId, m.role)
  }
  if (state.project.ownerUserId === account.me.id && t.owner !== 'me') {
    const userId = byId(t.members, t.owner)?.remoteId
    state.project = await post(
      '/projects/' +
        t.remoteId +
        ':transfer-owner?userId=' +
        encodeURIComponent(userId) +
        '&version=' +
        state.project.version,
    )
    roles.set(userId, 'OWNER')
    roles.set(account.me.id, 'ADMIN')
  }
  for (const [id, role] of [...desired].sort((a, b) => Number(b[1] === 'OWNER') - Number(a[1] === 'OWNER'))) {
    if (roles.get(id) === role) continue
    const updated = await patch(path + '/' + encodeURIComponent(id), { role })
    roles.set(id, updated.role)
  }
  for (const id of roles.keys()) {
    if (desired.has(id)) continue
    await api(path + '/' + encodeURIComponent(id), { method: 'DELETE' })
    roles.delete(id)
  }
}

async function saveBot({ t, agents, targets, reenabled }, bot) {
  if (bot.memberOnly || bot.global) return
  const fields = botFields(bot)
  let agent = agents.get(bot.remoteId)
  if (!agent) {
    agent = await post('/agents', {
      projectId: t.remoteId,
      clientKey: bot.id,
      personal: bot.scope === 'private',
      providerCode: 'OPENCODE_ACP',
      ...fields,
      autoPostOutput: true,
    })
    bot.remoteId = agent.id
    bot.providerCode = agent.providerCode
    agents.set(agent.id, agent)
  }
  const path = '/agents/' + agent.id
  if (fields.name !== agent.name || fields.description !== (agent.description || '')) {
    agent = await patch(path, {
      name: fields.name,
      description: fields.description,
      expectedVersion: agent.version,
    })
    agents.set(agent.id, agent)
  }
  if (fields.instructions !== agent.instructions || fields.model !== agent.model) {
    agent = await post(path + '/versions', {
      model: fields.model,
      instructions: fields.instructions,
      autoPostOutput: true,
      toolPolicyJson: agent.toolPolicyJson,
      extraMcpServersJson: agent.extraMcpServersJson,
      limitsJson: agent.limitsJson,
      expectedVersion: agent.version,
      changeNote: '在工作空间编辑 Bot',
    })
    agents.set(agent.id, agent)
  }
  const active = bot.status === '已启用'
  if (active !== (agent.status === 'ACTIVE')) {
    agent = await post(path + (active ? ':enable' : ':disable'))
    agents.set(agent.id, agent)
    targets.delete(bot.id)
    if (active) reenabled.add(bot.id)
    else {
      reenabled.delete(bot.id)
      for (const room of t.rooms) {
        if (room.leader === bot.id && room.canManage) room.leader = ''
      }
    }
  }
  bot.version = agent.currentVersionNo + '.0'
}

async function saveDirectory(state) {
  const { t, account } = state
  if (!state.project) {
    if (!canManageAgents(t)) {
      if (t.bots.some((b) => !b.global && b.id !== 'cimi')) {
        throw new Error('复制 Bot 需要平台管理员权限，请从空白工作空间开始')
      }
      t.bots = t.bots.filter((b) => b.global)
      if (!byId(t.bots, t.main)) t.main = ''
    }
    state.project = await post('/projects', {
      code: projectCode(t),
      name: t.name,
      description: t.description,
      externalRef: ref(t),
    })
    t.remoteId = state.project.id
    const owner = byId(t.members, 'me')
    Object.assign(owner, addPerson(state, { role: 'OWNER' }, account.me, owner))
  }
  const path = '/projects/' + state.project.id
  if (state.project.status === 'ARCHIVED') {
    if (t.status === '已归档') return
    state.project = await post(path + ':unarchive')
  }
  if (state.project.status === 'DISABLED') {
    if (t.status === '已停用') return
    if (t.status === '已归档') {
      try {
        state.project = await post(path + ':archive')
      } catch (error) {
        t.status = '已停用'
        throw error
      }
      return
    }
    state.project = await post(path + ':enable?version=' + state.project.version)
  }
  const discoverable = t.groupAccess === '组织内可申请'
  if (
    t.name !== state.project.name ||
    t.description !== (state.project.description || '') ||
    (standalone && discoverable !== !!state.project.discoverable)
  ) {
    state.project = await patch(path, {
      name: t.name,
      description: t.description,
      ...(standalone ? { discoverable } : {}),
      expectedVersion: state.project.version,
    })
  }
  await savePeople(state)
  await saveInvitations(state)
  for (const bot of t.bots) await saveBot(state, bot)
  for (const room of t.rooms) {
    await saveRoom(state, room)
    if (room.canManage) await saveInvitations(state, room)
  }
  state.reenabled.clear()
  if (t.status === '已停用') state.project = await post(path + ':disable?version=' + state.project.version)
  if (t.status === '已归档') state.project = await post(path + ':archive')
}

export async function syncDirectory(t, db) {
  if (t.status === '草稿') return
  const state = directories.get(t) || directory(t, db)
  if (!state.account) throw new Error('请登录后再同步工作空间')
  if (state.saving) return state.saving
  state.saving = saveDirectory(state).finally(() => {
    state.saving = null
  })
  return state.saving
}

export async function readTarget(t, id) {
  return readAddress(directories.get(t), id)
}

export async function ensureTarget(t, target) {
  const state = directories.get(t)
  if (!state) throw new Error('工作空间尚未同步，请稍后重试')
  await syncDirectory(t, state.db)
  const id = typeof target === 'string' ? target : target?.id
  const room = byId(t.rooms, id)
  const bot = byId(t.bots, id)
  if (t.status !== '已启用' || !(room || bot) || (room || bot).status !== '已启用' || bot?.memberOnly) {
    throw new Error('接收者不可用，请重新选择')
  }
  if (room) return saveRoom(state, room, true)
  if (!state.targets.has(id)) state.targets.set(id, openPersonal(state, bot))
  try {
    return await state.targets.get(id)
  } catch (error) {
    state.targets.delete(id)
    throw error
  }
}
