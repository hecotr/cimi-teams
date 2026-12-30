import { api, standalone } from './api'
import { loadMemory, syncMemory } from './teamMemory'

const versions = new WeakMap()
const endpoint = (t) => '/projects/' + t.remoteId + '/library'
const kinds = { FILE: 'files', RESOURCE: 'assets', GOAL: 'goals' }
const user = (t, id) => t.members.find((m) => m.remoteId === id)?.id || 'system'

function encode(item) {
  const { id, owner, modifier, reviewer, history, taskId, roomId, libraryRevision, ...content } = item
  return JSON.stringify(content)
}

export async function loadLibrary(t) {
  const baseline = new Map()
  t.goals = (t.goals || []).filter((g) => !g.libraryRevision)
  versions.set(t, baseline)
  for (const key of Object.values(kinds)) {
    for (const old of t[key]) baseline.set(key + '/' + old.id, encode(old))
  }
  const rows = await api(endpoint(t))
  if (standalone) loadMemory(t, rows)
  const latest = new Map()
  for (const { kind, key, owner, modifier, value } of rows) {
    const list = kinds[kind]
    if (!list) continue
    const task = value.taskId && t.tasks.find((q) => q.remoteId === value.taskId)
    const room = value.teamId && t.rooms.find((r) => r.remoteId === value.teamId)
    if (value.taskId ? !task : value.teamId && !room) continue
    const item = {
      ...value.content,
      id: key,
      owner: user(t, owner),
      modifier: user(t, modifier),
      taskId: task?.id,
      roomId: task ? undefined : room?.id,
      libraryRevision: value.revision,
    }
    if (kind === 'GOAL') {
      item.taskIds = item.taskIds.map((id) => t.tasks.find((q) => q.remoteId === id)?.id || id)
      item.routineIds = item.routineIds.map((id) => t.routines.find((r) => r.remoteId === id)?.id || id)
    }
    const ref = list + '/' + key
    const current = latest.get(ref)
    if (current) {
      if (current.version !== item.version && !current.history.some((v) => v.version === item.version))
        current.history.push(item)
    } else {
      latest.set(ref, { ...item, history: [] })
      t[list] = [latest.get(ref), ...t[list].filter((x) => x.id !== key)]
      baseline.set(ref, encode(item))
    }
  }
}

export async function syncLibrary(t) {
  if (t.status !== '已启用') return
  if (standalone) await syncMemory(t, endpoint(t))
  if (!versions.has(t)) versions.set(t, new Map())
  const baseline = versions.get(t)
  for (const [kind, list] of Object.entries(kinds)) {
    for (const item of t[list]) {
      if (item.scope === '私有') continue
      const ref = list + '/' + item.id
      const content = encode(item)
      if (content === baseline.get(ref)) continue
      const task = item.taskId && t.tasks.find((q) => q.id === item.taskId)
      const room = item.roomId && t.rooms.find((r) => r.id === item.roomId)
      if (task?.sample) continue
      if ((item.taskId && !task?.remoteId) || (item.roomId && !room?.remoteId))
        throw new Error('文件所属的任务或团队未同步，请先核对可见范围。')
      const body = JSON.parse(content)
      if (kind === 'GOAL') {
        body.taskIds = item.taskIds.map((id) => t.tasks.find((q) => q.id === id)?.remoteId || id)
        body.routineIds = item.routineIds.map((id) => t.routines.find((r) => r.id === id)?.remoteId || id)
      }
      const result = await api(endpoint(t) + '/' + kind + '/' + encodeURIComponent(item.id), {
        method: 'PUT',
        body: {
          content: body,
          revision: item.libraryRevision || 0,
          taskId: task?.remoteId,
          teamId: task?.remoteTeamId || room?.remoteId,
        },
      })
      item.libraryRevision = result.value.revision
      if (kind === 'GOAL') item.owner = user(t, result.owner)
      baseline.set(ref, content)
    }
  }
}
