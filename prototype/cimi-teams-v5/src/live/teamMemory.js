import { api } from './api'

const histories = new WeakMap()
const asContent = (item, state) => ({
  title: '团队记忆',
  text: item.text,
  state,
  date: item.date || '',
  source: item.source || 'manual',
  scope: item.scope || '',
  expiry: item.expiry || '',
})

export function loadMemory(t, entries) {
  const rooms = new Map(t.rooms.map((room) => [room.remoteId, room]))
  for (const room of rooms.values()) {
    histories.set(room, new Map())
    room.memories = []
    room.memorySuggestions = []
    room.memoryHistory = []
  }
  for (const { kind, key, value, modifier } of entries) {
    if (kind !== 'MEMORY') continue
    const room = rooms.get(value.teamId)
    if (!room) continue
    const history = histories.get(room)
    const item = {
      ...value.content,
      id: key,
      actor: t.members.find((m) => m.remoteId === modifier)?.id || 'system',
    }
    if (history.has(key)) {
      if (item.state === '已确认')
        room.memoryHistory.push({ ...item, id: key + '-' + value.revision, state: '已修订' })
      continue
    }
    history.set(key, { revision: value.revision, content: asContent(item, item.state) })
    if (item.state === '已确认') room.memories.push(item)
    if (item.state === '待确认') room.memorySuggestions.push(item)
    if (item.state === '已停用') room.memoryHistory.push(item)
  }
}

export async function syncMemory(t, endpoint) {
  for (const room of t.rooms) {
    if (!room.remoteId || room.status !== '已启用') continue
    if (!histories.has(room)) histories.set(room, new Map())
    const previous = histories.get(room)
    const desired = new Map()
    for (const item of room.memories || []) desired.set(item.id, asContent(item, '已确认'))
    for (const item of room.memorySuggestions || []) desired.set(item.id, asContent(item, '待确认'))
    for (const [key, { content }] of previous) {
      if (desired.has(key)) continue
      if (content.state === '已确认') desired.set(key, { ...content, state: '已停用' })
      if (content.state === '待确认') desired.set(key, { ...content, state: '已拒绝' })
    }
    for (const [key, content] of desired) {
      const prior = previous.get(key)
      if (JSON.stringify(prior?.content) === JSON.stringify(content)) continue
      const { value } = await api(endpoint + '/MEMORY/' + encodeURIComponent(key), {
        method: 'PUT',
        body: { teamId: room.remoteId, content, revision: prior?.revision || 0 },
      })
      previous.set(key, { revision: value.revision, content })
    }
  }
}
