import { api } from './api.js'
import { ensureTarget, readTarget } from './directory.js'
import { loadTasks } from './tasks.js'

const endpoint = (t) => '/projects/' + encodeURIComponent(t.remoteId) + '/routines'
const localTask = (t, id) => id && t.tasks.find((q) => q.remoteId === id)
const remoteTask = (t, id) => id && t.tasks.find((q) => q.id === id)?.remoteId
const when = (time) => new Date(time).toLocaleString('zh-CN', { hour12: false })

// The server owns authorization, trigger receipts and task identity. Local samples can only be
// copied into drafts. Opening a saved workspace never replays a previous command.
function fromServer(t, { rule, runs }) {
  const spec = rule.spec
  const item = {
    ...spec,
    id: rule.clientKey,
    remoteId: rule.id,
    status: rule.status,
    owner: 'me',
    version: rule.version,
    nextAt: rule.nextAt,
    notify: spec.notification,
    continueId: localTask(t, spec.continueId)?.id,
  }
  item.runs = runs.map((run) => {
    const task = localTask(t, run.taskId)
    if (task && run.action === '创建独立任务') {
      Object.assign(task, { routineId: item.id, source: '自动化' })
      if (run.ruleVersion === rule.version) Object.assign(task, { auth: spec.auth, budget: spec.budget })
    }
    return {
      ...run,
      actor: run.actor === '系统' ? '系统' : 'me',
      time: when(run.occurredAt),
      taskId: task?.id || run.taskId,
      remoteTaskId: run.taskId,
    }
  })
  for (const run of item.runs.slice().reverse()) {
    const notify =
      (run.action === '只提醒我' && run.status === '已完成') ||
      (run.status === '失败' && (item.notify !== '仅预算异常' || run.reason.includes('预算'))) ||
      (item.notify === '每次结束' && ['已完成', '已取消', '已跳过'].includes(run.status))
    if (!notify) continue
    t.alerts ??= []
    const key = run.id + '/' + run.status
    if (!t.alerts.some((a) => a.receipt === key)) {
      t.alerts.unshift({
        receipt: key,
        user: 'me',
        origin: item.id,
        title: item.title + ' · ' + run.status,
        text: run.action === '只提醒我' && run.status === '已完成' ? item.goal : run.reason,
      })
    }
  }
  return item
}

function merge(t, data, opening) {
  const remote = data.map((entry) => fromServer(t, entry))
  const saved = new Set(remote.map((r) => r.id))
  const local = (t.routines || []).filter((r) => !r.remoteId && !saved.has(r.id))
  if (opening) {
    for (const r of local) {
      Object.assign(r, { status: '草稿', runs: [], version: 0, owner: 'me' })
      delete r.pendingRoutine
    }
  }
  t.routines = [...remote, ...local]
}

export async function loadRoutines(t, db) {
  merge(t, await api(endpoint(t)), true)
}

async function draft(t, r, preview = false) {
  const target = await (preview ? readTarget : ensureTarget)(t, r.executor)
  const room = t.rooms.find((item) => item.id === r.executor)
  const agentMemberId = target.members[room ? room.leader : r.executor]
  if (!agentMemberId) throw new Error('请先为小队选择可用的 Leader Bot。')
  const {
    title,
    goal,
    executor,
    trigger,
    period,
    time,
    zone,
    condition,
    ref,
    auth,
    budget,
    action,
    overlap,
    notify,
    retry,
    cooldown,
    missed,
  } = r
  const spec = {
    title,
    goal,
    executor,
    teamId: target.teamId,
    agentMemberId,
    trigger,
    period,
    time,
    zone,
    condition,
    ref,
    auth,
    budget,
    action,
    overlap,
    notification: notify,
    retry,
    cooldown,
    missed,
    continueId: action === '续办已有任务' ? remoteTask(t, r.continueId) : null,
  }
  return { clientKey: r.id, version: r.version || 0, spec }
}

export async function previewRoutine(t, rule) {
  const { spec } = await draft(t, rule, true)
  return api(endpoint(t) + '/preview', { method: 'POST', body: spec })
}

async function send(t, r, intent) {
  const base = endpoint(t)
  if (intent.kind === 'save') {
    const body = await draft(t, r)
    const rule = await api(base + (r.remoteId ? '/' + r.remoteId : ''), {
      method: r.remoteId ? 'PUT' : 'POST',
      body,
    })
    r.remoteId = rule.id
    return null
  }
  if (intent.kind === 'refresh') return null
  const path = base + '/' + r.remoteId
  if (intent.kind === 'status') {
    await api(path + '/status', { method: 'POST', body: { version: r.version, status: intent.status } })
    return null
  }
  return api(path + '/runs', { method: 'POST', body: { ...intent, version: r.version } })
}

export async function syncRoutines(t, db) {
  for (const r of t.routines || []) {
    const intent = r.pendingRoutine
    if (!intent) continue
    try {
      const receipt = await send(t, r, intent)
      const data = await api(endpoint(t))
      const old = new Map(t.routines.flatMap((item) => item.runs.map((run) => [run.id, run])))
      if (
        data.some(({ runs }) =>
          runs.some(
            (run) =>
              run.taskId &&
              (old.get(run.id)?.remoteTaskId !== run.taskId || old.get(run.id)?.status !== run.status),
          ),
        )
      ) {
        await loadTasks(t, db)
      }
      const pending = t.routines.filter((item) => item !== r && item.pendingRoutine)
      merge(t, data, false)
      for (const item of pending) {
        const index = t.routines.findIndex((x) => x.id === item.id)
        if (index >= 0) t.routines[index] = item
      }
      const result = t.routines.find((item) => item.id === r.id)
      if (result && receipt) {
        result.receipt = receipt.id
        result.runNotice = receipt.duplicate ? '同一事件已处理，沿用原运行凭据。' : '运行凭据已保存。'
      }
    } catch (error) {
      if (r.remoteId && intent.kind !== 'refresh') {
        // An edit that failed before the server accepted it must not make an active schedule
        // look paused. Reconcile ambiguous replies without replaying the original operation.
        const data = await api(endpoint(t)).catch(() => [])
        const current = data.find((entry) => entry.rule.id === r.remoteId)
        if (current) Object.assign(r, fromServer(t, current))
        else r.status = '未同步'
      }
      delete r.pendingRoutine
      r.syncError = error.message
      throw error
    }
  }
}
