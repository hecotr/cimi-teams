import { api } from './api.js'
import { addDiscussion } from '../store.js'

const post = (path, body) => api(path, { method: 'POST', body })
const patch = (path, body) => api(path, { method: 'PATCH', body })
const statuses = { ACTIVE: '已启用', ARCHIVED: '已归档', DISABLED: '已停用' }
const rosterFor = (teamId) => api('/teams/' + teamId + '/members')
const find = (list, id) => list.find((item) => item.id === id)
const byRemoteId = (list, id) => list.find((item) => item.remoteId === id)

function localMember(t, member) {
  if (member.memberType === 'HUMAN') return byRemoteId(t.members, member.userId)
  return byRemoteId(t.bots, member.agentDefinitionId)
}

function memberMap(t, roster) {
  return Object.fromEntries(
    roster
      .filter((member) => member.status === 'ACTIVE')
      .map((member) => [localMember(t, member)?.id, member.id])
      .filter(([id]) => id),
  )
}

export async function readAddress(state, id) {
  const { t } = state
  const room = state.rooms.get(id)
  const bot = !room && find(t.bots, id)
  const teamId = room?.team.id || bot?.teamId
  if (!teamId) throw new Error('该会话已不可用，请刷新工作空间')
  const roster = room?.roster || (await rosterFor(teamId))
  const members = memberMap(t, roster)
  if (!members.me) throw new Error('没有该团队的访问权限')
  return { teamId, conversationId: room?.channel?.id, members }
}

function snapshot(t, room) {
  return JSON.stringify([
    room.name,
    room.job,
    room.status,
    room.owner,
    room.leader,
    room.roles,
    room.members.map((id) => {
      const bot = find(t.bots, id)
      return [id, bot?.name, bot?.status]
    }),
  ])
}

function defaultChannel(channels, teamId) {
  const defaults = channels.filter((c) => c.teamId === teamId && c.defaultChannel)
  if (defaults.length > 1) throw new Error('团队存在多个默认讨论，请联系管理员')
  return defaults[0]
}

function bindDiscussion(t, room, channel, roster) {
  const session = addDiscussion(t, room.id)
  const members = memberMap(t, roster)
  Object.assign(session, { remoteId: channel.id, remoteTeamId: room.remoteId, remoteMembers: members })
  room.conversationId = channel.id
  return { teamId: room.remoteId, conversationId: channel.id, members }
}

export function bindRoom(state, team, roster, channels, previous) {
  const { t } = state
  const members = []
  const roles = {}
  let leader = ''
  for (const member of roster) {
    let local = localMember(t, member)
    if (!local && member.memberType === 'AGENT') {
      local = {
        id: member.agentDefinitionId,
        remoteId: member.agentDefinitionId,
        name: member.displayName,
        job: member.responsibility || '',
        scope: 'private',
        status: member.status === 'ACTIVE' ? '已启用' : '已停用',
        memberOnly: true,
      }
      t.bots.push(local)
    }
    if (!local) continue
    members.push(local.id)
    if (member.responsibility) roles[local.id] = member.responsibility
    if (member.leader && !local.role && member.status === 'ACTIVE') leader = local.id
  }
  const room = {
    id: team.clientKey || team.id,
    strategy: '自动选择',
    version: '1.0',
    partnerIds: [],
    ...previous,
    remoteId: team.id,
    name: team.name,
    job: team.description || '',
    status: statuses[team.status],
    owner: byRemoteId(t.members, team.ownerUserId)?.id,
    invites: [],
    canManage: roster.some(
      (m) =>
        m.userId === state.account.me.id && m.status === 'ACTIVE' && ['OWNER', 'ADMIN'].includes(m.teamRole),
    ),
    members: [
      ...(previous?.members || []).filter((id) => members.includes(id)),
      ...members.filter((id) => !previous?.members?.includes(id)),
    ],
    roles,
    leader,
  }
  const channel = defaultChannel(channels, team.id)
  if (channel) bindDiscussion(t, room, channel, roster)
  state.rooms.set(room.id, { team, roster, channel, saved: snapshot(t, room) })
  return room
}

async function ensureChannel(team, known) {
  const channel =
    known || defaultChannel(await api('/conversations?teamId=' + team.id + '&type=TEAM_CHANNEL'), team.id)
  if (!channel) throw new Error('没有可访问的团队公共讨论，请检查会话成员资格')
  return channel
}

export async function openPersonal({ t, account }, bot) {
  const team = await post('/teams/personal', {
    projectId: t.remoteId,
    agentDefinitionId: bot.remoteId,
    displayName: bot.name,
  })
  const roster = await rosterFor(team.id)
  const members = memberMap(t, roster)
  if (
    team.status !== 'ACTIVE' ||
    team.ownerUserId !== account.me.id ||
    team.directAgentId !== bot.remoteId ||
    roster.length !== 2 ||
    !members.me ||
    !members[bot.id]
  ) {
    throw new Error('私聊成员不符或已停用，请检查 Bot 和工作空间权限')
  }
  const channel = await ensureChannel(team)
  bot.teamId = team.id
  return { teamId: team.id, conversationId: channel.id, members }
}

function participant(t, room, id) {
  const person = find(t.members, id)
  const bot = find(t.bots, id)
  if (!person?.remoteId && !bot?.remoteId) throw new Error('团队成员尚未同步，请检查成员资格')
  return {
    ...(person
      ? { type: 'HUMAN', userId: person.remoteId }
      : { type: 'AGENT', agentDefinitionId: bot.remoteId }),
    displayName: person?.name || bot.name,
    responsibility: room.roles?.[id] || bot?.job || '',
  }
}

async function updateRoster({ t, reenabled }, room, record) {
  const path = '/teams/' + room.remoteId
  const roster = await rosterFor(room.remoteId)
  const desired = new Set([...room.members, room.owner])
  const existing = new Map(roster.map((m) => [localMember(t, m)?.id, m]))
  const previous = new Map(record.roster.map((m) => [m.id, m]))
  const additions = []
  for (const id of desired) {
    const current = existing.get(id)
    const fields = participant(t, room, id)
    if (!current) {
      additions.push(fields)
      continue
    }
    if (current.status === 'PAUSED' && reenabled.has(id)) {
      const resumed = await post(path + '/members/' + current.id + ':resume')
      Object.assign(current, resumed)
    }
    if (
      (fields.type === 'AGENT' && current.displayName !== fields.displayName) ||
      (room.roles?.[id] ?? current.responsibility) !== current.responsibility
    ) {
      await patch(path + '/members/' + current.id, {
        displayName: fields.type === 'AGENT' ? fields.displayName : current.displayName,
        responsibility: fields.responsibility,
        expectedVersion: current.version,
      })
    }
  }
  if (additions.length) {
    for (const member of await post(path + '/members', { members: additions })) {
      existing.set(localMember(t, member).id, member)
    }
  }
  const oldLeader = roster.find((m) => m.leader)
  if (room.leader) {
    const leader = existing.get(room.leader)
    if (leader?.memberType !== 'AGENT' || leader.status !== 'ACTIVE' || !desired.has(room.leader)) {
      throw new Error('Leader 必须是团队内已启用的 Bot')
    }
    if (leader.id !== oldLeader?.id) await post(path + '/members/' + leader.id + ':setLeader')
  } else if (oldLeader) await post(path + ':clearLeader')
  for (const [id, member] of existing) {
    if (desired.has(id) || !previous.has(member.id) || member.teamRole === 'OWNER') continue
    await api(path + '/members/' + member.id, { method: 'DELETE' })
  }
  if (byRemoteId(t.members, record.team.ownerUserId)?.id !== room.owner) {
    const userId = find(t.members, room.owner)?.remoteId
    record.team = await post(
      path + ':transfer-owner?userId=' + encodeURIComponent(userId) + '&version=' + record.team.version,
    )
  }
  record.roster = await rosterFor(room.remoteId)
}

export async function saveRoom(state, room, ensure = false) {
  const { t } = state
  let record = state.rooms.get(room.id)
  const next = snapshot(t, room)
  if (record?.saved === next && !ensure) return
  if (!record) {
    const team = await post('/teams', {
      projectId: t.remoteId,
      clientKey: room.id,
      name: room.name,
      description: room.job,
    })
    room.remoteId = team.id
    room.canManage = true
    record = { team, roster: [] }
    state.rooms.set(room.id, record)
  }
  const path = '/teams/' + room.remoteId
  if (ensure) {
    // 新成员可能刚在另一个浏览器接受邀请。发送前按当前团队成员表刷新映射。
    record.roster = await rosterFor(room.remoteId)
    const pending = room.invites || []
    const latest = bindRoom(state, record.team, record.roster, record.channel ? [record.channel] : [], room)
    latest.invites = pending.filter((id) => !latest.members.includes(id))
    for (const id of latest.members) {
      state.invitations.get(path)?.delete(find(t.members, id)?.remoteId)
    }
    Object.assign(room, latest)
    record = state.rooms.get(room.id)
    if (!memberMap(t, record.roster).me) throw new Error('已不在该团队中，请刷新工作空间')
  } else if (record.saved !== next) {
    state.targets.delete(room.id)
    if (record.team.status === 'ARCHIVED' && room.status !== '已归档') {
      record.team = await post(path + ':unarchive?version=' + record.team.version)
      record.channel = null
    }
    if (record.team.status !== 'ARCHIVED') {
      if (room.name !== record.team.name || room.job !== (record.team.description || '')) {
        record.team = await patch(path, {
          name: room.name,
          description: room.job,
          expectedVersion: record.team.version,
        })
      }
      if (room.canManage) await updateRoster(state, room, record)
      if (room.status !== statuses[record.team.status]) {
        const action = { 已归档: 'archive', 已停用: 'disable', 已启用: 'enable' }[room.status]
        record.team = await post(path + ':' + action)
      }
    }
  }
  if (record.team.status === 'ACTIVE') {
    record.channel = await ensureChannel(record.team, record.channel)
    const address = bindDiscussion(t, room, record.channel, record.roster)
    state.targets.set(room.id, address)
  }
  record.saved = snapshot(t, room)
  return state.targets.get(room.id)
}
