import { api, seeded, standalone } from './api'
import { connectDirectory, syncDirectory } from './directory'
import { loadLibrary, syncLibrary } from './library'
import { hydrateHistory } from './messages'
import { loadRoutines, syncRoutines } from './routines'
import { loadTasks, syncTasks } from './tasks'

const fields = {
  DIRECTORY: ['members', 'rooms', 'bots', 'botDrafts', 'tempBots', 'invites', 'requests', 'templates'],
  DRAFTS: ['drafts'],
  TASKS: ['tasks', 'artifacts', 'goals'],
  RESOURCES: ['assets', 'files', 'policies'],
  ROUTINES: ['routines', 'alerts'],
  REVIEWS: ['proposals', 'evaluations', 'improvements', 'feedback'],
  ACTIVITY: ['visited', 'read', 'logs', 'calls'],
}
const saved = new Map()
const endpoint = (project) =>
  '/me/workbench/views' + (project ? '?projectId=' + encodeURIComponent(project) : '')

async function load(project) {
  const sections = await api(endpoint(project))
  saved.set(
    project,
    Object.fromEntries(
      Object.entries(sections).map(([key, section]) => [
        key,
        { version: section.version, text: JSON.stringify(section.content) },
      ]),
    ),
  )
  return Object.assign({}, ...Object.values(sections).map(({ content }) => content))
}

function sectionsFor(t) {
  const { sessions, ...workspace } = t
  const result = {}
  for (const [section, keys] of Object.entries(fields)) {
    result[section] = {}
    for (const key of keys) {
      result[section][key] = t[key]
      delete workspace[key]
    }
  }
  if (standalone)
    result.DIRECTORY.rooms = t.rooms.map(({ memories, memoryHistory, memorySuggestions, ...rest }) => rest)
  result.RESOURCES.assets = t.assets.filter((x) => !x.libraryRevision)
  result.RESOURCES.files = t.files.filter((x) => !x.libraryRevision)
  result.TASKS.goals = (t.goals || []).filter((g) => !g.libraryRevision)
  result.TASKS.artifacts = t.artifacts.map((a) =>
    a.remoteId ? { id: a.id, taskId: a.taskId, remoteId: a.remoteId, starred: a.starred } : a,
  )
  result.WORKSPACE = workspace
  result.SESSIONS = {
    sessions: sessions.map(({ messages, ...session }) => ({
      ...session,
      // IM rechecks membership, recalls and message visibility on every reload.
      messages: messages.map((m) => (m.remoteId ? { id: m.id, remoteId: m.remoteId, card: m.card } : m)),
    })),
  }
  return result
}

async function write(project, values) {
  const previous = saved.get(project) || {}
  const changes = {}
  for (const [key, value] of Object.entries(values)) {
    const old = previous[key]
    const text = JSON.stringify(value)
    if (text !== old?.text) {
      changes[key] = { version: old?.version ?? 0, content: JSON.parse(text) }
    }
  }
  if (!Object.keys(changes).length) return
  if (project && !previous.WORKSPACE?.version) {
    for (const [key, value] of Object.entries(values))
      changes[key] = { version: previous[key]?.version || 0, content: JSON.parse(JSON.stringify(value)) }
  }
  const versions = await api(endpoint(project), { method: 'PUT', body: changes })
  for (const [key, change] of Object.entries(changes))
    previous[key] = { text: JSON.stringify(change.content), version: versions[key] }
  saved.set(project, previous)
}

const tabs = new WeakMap()
export function rememberActiveWorkspace(db) {
  const key = tabs.get(db)
  if (!key || !db.teamId) return
  try {
    sessionStorage.setItem(key, db.teamId)
  } catch {
    // Work without per-tab preferences when session storage is unavailable.
  }
}

export async function openWorkbench(makeSamples, attach) {
  const [me, preferences, projects] = await Promise.all([api('/me'), load(''), api('/projects')])
  const teams = (await Promise.all(projects.map((p) => load(p.id)))).filter((t) => t.remoteId)
  const samples = seeded && me.id === 'me'
  const db = samples ? makeSamples() : { teams: [] }
  for (const t of db.teams) {
    for (const q of t.tasks) q.sample = true
    for (const s of t.sessions) if (s.kind !== 'public') s.sample = true
  }
  for (const t of teams) {
    const i = db.teams.findIndex((other) => other.id === t.id)
    if (i < 0) db.teams.push(t)
    else db.teams[i] = t
  }
  db.teams.push(...(preferences.drafts || []))
  db.userId = 'me'
  db.preferences = preferences.preferences
  db.hideActivity = preferences.hideActivity
  db.teamId = preferences.teamId ?? db.teamId
  await connectDirectory(db, me, samples, projects)
  if (standalone) {
    const key = 'teams:selected:' + me.id
    tabs.set(db, key)
    try {
      const current = sessionStorage.getItem(key)
      if (db.teams.some((t) => t.id === current)) db.teamId = current
    } catch {
      // Keep the last saved workbench when the browser disallows storage.
    }
    rememberActiveWorkspace(db)
  }
  attach(db)
  for (const t of db.teams) {
    if (!t.remoteId) continue
    await loadTasks(t, db)
    await loadRoutines(t, db)
    await loadLibrary(t)
    await hydrateHistory(t)
  }
  return db
}

function globalPreferences(db) {
  const { teamId, preferences, hideActivity } = db
  const drafts = db.teams.filter((t) => !t.remoteId && t.status === '草稿')
  return { PREFERENCES: { teamId, preferences, hideActivity, drafts } }
}

function remember(project, values) {
  const previous = saved.get(project) || {}
  for (const [key, value] of Object.entries(values))
    previous[key] = { version: previous[key]?.version || 0, text: JSON.stringify(value) }
  saved.set(project, previous)
}

export function rememberWorkbench(db) {
  // Restoring server-authoritative tasks, rosters and IM history is a read, not a personal edit.
  for (const t of db.teams) if (t.remoteId) remember(t.remoteId, sectionsFor(t))
  remember('', globalPreferences(db))
}

export async function saveWorkbench(db) {
  for (const t of db.teams) {
    await syncDirectory(t, db)
    if (!t.remoteId) continue
    await syncTasks(t, db)
    await syncLibrary(t)
    await syncRoutines(t, db)
    await write(t.remoteId, sectionsFor(t))
  }
  await write('', globalPreferences(db))
}

// Only bridge an interrupted save in the same tab. Never reapply it over a newer server revision.
function draftKey(t) {
  const user = t.members.find((member) => member.id === 'me')?.remoteId
  return user && t.remoteId
    ? 'cimi.v5.drafts.' + encodeURIComponent(user) + ':' + encodeURIComponent(t.remoteId)
    : null
}

export function stashDrafts(db) {
  for (const t of db.teams) {
    const key = draftKey(t)
    if (!key) continue
    try {
      const section = saved.get(t.remoteId)?.DRAFTS
      const content = { drafts: t.drafts }
      if (JSON.stringify(content) === section?.text) sessionStorage.removeItem(key)
      else sessionStorage.setItem(key, JSON.stringify({ version: section?.version || 0, content }))
    } catch {
      // Storage may be unavailable or full. The in-memory draft still goes to the server.
    }
  }
}

export function resumeDrafts(db) {
  let changed = false
  for (const t of db.teams) {
    const key = draftKey(t)
    if (!key) continue
    try {
      const cached = sessionStorage.getItem(key)
      if (!cached) continue
      const { version, content } = JSON.parse(cached)
      const section = saved.get(t.remoteId)?.DRAFTS
      if (section?.version !== version || JSON.stringify(content) === section.text) {
        sessionStorage.removeItem(key)
        continue
      }
      if (content.drafts && typeof content.drafts === 'object' && !Array.isArray(content.drafts)) {
        t.drafts = content.drafts
        changed = true
      }
    } catch {
      /* Browsers can block sessionStorage. */
    }
  }
  return changed
}
