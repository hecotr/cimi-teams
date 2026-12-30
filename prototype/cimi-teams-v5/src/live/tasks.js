import { isTaskApproval } from './attention.js'
import { api, loadInGroups } from './api.js'
import { participation, participationLabel } from './participation.js'
import { ensureTarget, readTarget } from './directory.js'
import { ensureTaskConversation, plan, setStatus } from '../workData.js'
import { loadDeliveries, submitDelivery } from './deliveries.js'

const statuses = {
  BACKLOG: '待开始',
  READY: '待开始',
  IN_PROGRESS: '执行中',
  IN_REVIEW: '待验收',
  PAUSED: '已暂停',
  BLOCKED: '已阻塞',
  FAILED: '失败',
  COMPLETED: '已完成',
  CANCELLED: '已取消',
  ARCHIVED: '已完成',
}
const priority = { 高: 'HIGH', 普通: 'MEDIUM', 低: 'LOW' }
const operations = {
  CREATE: '创建任务',
  PAUSE: '暂停任务',
  FAIL: '标记失败',
  RETRY: '核对后重试',
  RESUME: '恢复执行',
  CANCEL: '取消任务',
  UPDATE: '调整任务',
  ASSIGN: '改派任务',
  STATUS: '状态变更',
}
const post = (path, body, key) =>
  api(path, { method: 'POST', body, headers: key ? { 'Idempotency-Key': key } : {} })
const update = (task, body) =>
  api('/tasks/' + task.id, { method: 'PATCH', body: { ...body, expectedVersion: task.version } })
const transition = (task, verb, fields) =>
  post('/tasks/' + task.id + ':' + verb, { expectedVersion: task.version, ...fields })
const stamp = (time) => time?.slice(5, 16).replace('T', ' ') || ''
const localPerson = (members, remote) => Object.keys(members).find((id) => members[id] === remote)
const userId = (t, local) => t.members.find((m) => m.id === local)?.remoteId

function description(q) {
  return {
    title: q.title,
    description: [q.scope, q.context].filter(Boolean).join('\n\n'),
    completionCriteria: q.criteria,
    priority: priority[q.priority] || 'MEDIUM',
    dueAt: q.due ? q.due + 'T23:59:59' : null,
  }
}

async function createRoot(t, q, target, intent) {
  const owner = target.members[q.owner]
  if (!owner) throw Error('业务负责人不是承接团队成员，请调整负责人')
  if (q.secret && t.rooms.some((r) => r.id === q.executor))
    throw Error('当前团队的会话对所有团队成员开放。请使用独立 Bot 承接机密任务')
  const task = {
    ...description(q),
    teamId: target.teamId,
    businessOwnerMemberId: owner,
    participationMode: participation(q.mode),
    acceptorMemberId: owner,
    acceptanceMode: 'MANUAL',
    autoStart: intent.start,
  }
  const origin = t.sessions.find(
    (s) => s.id === q.sessionId && s.target === q.executor && s.kind === 'public',
  )
  const msg = origin?.messages.findLast(
    (m) => m.remoteId && m.author === 'me' && m.text && q.context?.includes(m.text),
  )
  const key = 'task-' + q.id
  const created =
    msg && !q.secret
      ? await post(
          '/messages:toTask',
          { task, conversationId: target.conversationId, messageIds: [msg.remoteId] },
          key,
        )
      : await post('/tasks', task, key)
  q.remoteId = created.id
  q.conversationId = created.conversationId
  q.workspaceId = created.workspaceId
  q.remoteVersion = created.version
  q.remoteTeamId = created.teamId
  q.linkedMessageId = msg?.remoteId
  q.previewPlan = !intent.start
}

const coordination = {
  INHERIT: '',
  AUTO: '自动选择',
  LEADER: 'Leader 协调',
  SELF_ORGANIZED: '成员自主分工',
  ROUNDTABLE: '专家圆桌',
  SWARM: 'Swarm 自主协作',
}
const stageMode = (node) =>
  Object.keys(coordination).find((key) => coordination[key] === node.strategy) || 'INHERIT'

function nodeBody(node, members) {
  if (node.assignee && !members[node.assignee]) throw Error('工作项执行者不在承接团队中')
  return {
    title: node.title,
    completionCriteria: node.criteria,
    coordination: stageMode(node),
    description: node.output || '',
    assigneeMemberId: members[node.assignee] || null,
    acceptanceMode: 'SELF',
  }
}

async function createNodes(q, target, nodes) {
  const ids = new Map(q.nodes.filter((n) => n.remoteId).map((n) => [n.id, n.remoteId]))
  const pending = nodes.filter((n) => !n.remoteId)
  while (pending.length) {
    const i = pending.findIndex((n) => n.deps.every((id) => ids.has(id)))
    if (i < 0) throw Error('前置工作项缺失或存在循环依赖')
    const [n] = pending.splice(i, 1)
    const dto = await post(
      '/tasks/' + q.remoteId + '/subtasks',
      {
        ...nodeBody(n, target.members),
        dependsOn: n.deps.map((id) => ids.get(id)),
      },
      'node-' + q.id + '-' + n.id,
    )
    n.remoteId = dto.id
    ids.set(n.id, dto.id)
  }
}

async function editNode(q, target, intent) {
  const node = intent.node
  if (!node.remoteId) return createNodes(q, target, [node])
  const graph = await api('/tasks/' + q.remoteId + '/graph')
  let task = graph.tasks.find((x) => x.id === node.remoteId)
  if (!task) throw Error('工作项已移除，请刷新任务')
  if (intent.finish && task.status === 'COMPLETED' && task.description === node.output) return
  const body = nodeBody(node, target.members)
  if (task.version !== node.remoteVersion && task.version !== intent.updatedVersion)
    throw Error('工作项已有更新，请刷新后重新确认')
  if (
    task.title !== node.title ||
    task.completionCriteria !== node.criteria ||
    task.description !== body.description ||
    task.coordination !== body.coordination
  ) {
    task = await update(task, {
      title: node.title,
      coordination: body.coordination,
      description: body.description,
      completionCriteria: node.criteria,
    })
    intent.updatedVersion = task.version
  }
  if (body.assigneeMemberId !== (task.assigneeMemberId || null)) {
    if (!body.assigneeMemberId) throw Error('请指定另一位执行者进行交接')
    if (intent.handoff && task.assigneeMemberId) {
      // The handoff endpoint saves the note and assignment in the same transaction.
      await post('/tasks/' + task.id + '/handoffs', {
        version: task.version,
        targetMemberId: body.assigneeMemberId,
        summary: intent.handoff,
        progress: node.output?.trim() || '当前状态 · ' + statuses[task.status],
        artifactVersions: [],
      })
      task = await api('/tasks/' + task.id)
      if (task.assigneeMemberId !== body.assigneeMemberId) throw Error('执行者已变化，请刷新后确认交接')
    } else {
      task = await transition(task, 'assign', { assigneeMemberId: body.assigneeMemberId })
    }
    intent.updatedVersion = task.version
  }
  const deps = node.deps.map((id) => q.nodes.find((n) => n.id === id)?.remoteId)
  const edges = graph.dependencies.filter((e) => e.downstreamTaskId === task.id)
  for (const e of edges)
    if (!deps.includes(e.upstreamTaskId))
      await api('/tasks/' + task.id + '/dependencies/' + e.id, { method: 'DELETE' })
  for (const id of deps)
    if (!edges.some((e) => e.upstreamTaskId === id))
      await post('/tasks/' + task.id + '/dependencies', { upstreamTaskId: id })
  if (intent.finish) {
    if (task.status === 'READY') {
      task = await transition(task, 'start')
      intent.updatedVersion = task.version
    }
    await transition(task, 'submit', { note: node.output })
  }
}

async function savePlan(t, q, submit) {
  const { members } = await readTarget(t, q.executor)
  const pending = q.nodes.slice()
  const ready = new Set()
  const nodes = []
  while (pending.length) {
    const i = pending.findIndex((n) => n.deps.every((id) => ready.has(id)))
    if (i < 0) throw Error('请先修复计划中的循环依赖或缺少的工作项')
    const [n] = pending.splice(i, 1)
    nodes.push({
      key: n.id,
      title: n.title,
      criteria: n.criteria,
      assigneeMemberId: nodeBody(n, members).assigneeMemberId,
      coordination: stageMode(n),
      dependencies: n.deps,
    })
    ready.add(n.id)
  }
  const saved = await post('/tasks/' + q.remoteId + '/execution-plan', {
    version: q.remoteVersion,
    level: q.auth,
    scope: q.scope || '',
    reason: q.request || q.criteria || '',
    nodes,
    submit,
  })
  q.approval = saved.approval
  q.sharedPlan = true
}

async function askApproval(t, q) {
  if (q.approval?.status === 'OPEN') return
  if (q.auth >= 'A3' && (q.previewPlan || q.remoteStatus === 'READY')) return savePlan(t, q, true)
  q.approval = await post('/tasks/' + q.remoteId + '/approvals', {
    teamId: q.remoteTeamId,
    assigneeUserId: userId(t, q.owner),
    title: '执行授权 · ' + q.title,
    action: q.auth,
    scope: q.scope,
    reason: q.request || q.criteria,
  })
}

async function startTask(q, target, intent, task) {
  if (!intent.started) {
    const dto = await transition(task, 'start')
    q.remoteVersion = dto.version
    intent.started = true
  }
  if (q.previewPlan) {
    await createNodes(q, target, q.nodes)
    q.previewPlan = false
  }
}

async function extendScope(q, target, intent, task) {
  if (!intent.updatedVersion) {
    const updated = await update(task, { completionCriteria: intent.criteria })
    intent.updatedVersion = updated.version
  }
  if (q.previewPlan) {
    if (!q.nodes.some((n) => n.id === intent.node.id)) q.nodes.push(intent.node)
  } else await createNodes(q, target, [intent.node])
  q.changeProposal = null
}

async function execute(t, q, target, intent) {
  const task = { id: q.remoteId, version: q.remoteVersion }
  switch (intent.kind) {
    case 'retry':
    case 'fail':
      return transition({ ...task, version: intent.expectedVersion }, intent.kind, { reason: intent.reason })
    case 'create':
      if (!q.remoteId) await createRoot(t, q, target, intent)
      if (intent.start) await createNodes(q, target, q.nodes)
      if (intent.approval) await askApproval(t, q)
      else if (!intent.start && q.auth >= 'A3') await savePlan(t, q, false)
      return
    case 'node':
      return editNode(q, target, intent)
    case 'extend':
      return extendScope(q, target, intent, task)
    case 'nodeStatus':
      return transition({ id: intent.node.remoteId, version: intent.node.remoteVersion }, intent.verb)
    case 'edit':
      await update(task, description(intent.fields))
      Object.assign(q, intent.fields)
      return
    case 'owner': {
      const owner = target.members[intent.owner]
      if (!owner) throw Error('接手人不在承接团队中')
      if (!intent.handoff) {
        intent.handoff = await transition(task, 'changeOwner', { businessOwnerMemberId: owner })
      }
      if (intent.reason) {
        const context = [q.context, '交接意见 · ' + intent.reason].filter(Boolean).join('\n')
        await update(intent.handoff, { description: [q.scope, context].filter(Boolean).join('\n\n') })
        q.context = context
      }
      return
    }
    case 'start':
      q.planPending = false
      if (q.auth >= 'A3' && !q.approved) return askApproval(t, q)
      return startTask(q, target, intent, task)
    case 'approval':
      return askApproval(t, q)
    case 'decide': {
      const todo = intent.todo
      const decided =
        intent.decided ||
        (await post('/todos/' + todo.id + ':decide', {
          decision: intent.decision,
          comment: intent.text,
          via: 'IM_CARD',
          expectedVersion: todo.version,
        }))
      intent.decided = decided
      if (decided.id === q.approval?.id) {
        q.approval = decided
        if (!q.sharedPlan && decided.decision === 'APPROVE' && q.remoteStatus === 'READY' && q.auth >= 'A3'
            && !q.todos.some((item) => isTaskApproval(item) && item.id !== decided.id))
          await startTask(q, target, intent, task)
      }
      return
    }
    case 'transfer':
      await post('/todos/' + intent.todo.id + ':transfer', {
        version: intent.todo.version,
        assigneeUserId: userId(t, intent.owner),
        reason: '转派任务待办',
      })
      if (intent.todo.requestedByMemberId !== userId(t, 'me')) delete q.approval
      return
    case 'submit':
      return submitDelivery(t, q, intent)
    case 'refresh':
      return
    default:
      return transition(task, intent.kind, { reason: intent.reason })
  }
}

async function openTodos() {
  const items = []
  let cursor = ''
  do {
    const page = await api('/me/todos?status=OPEN&limit=100&cursor=' + encodeURIComponent(cursor))
    items.push(...page.items)
    cursor = page.nextCursor
  } while (cursor)
  return items
}

function readNodes(q, graph, members) {
  const children = graph.tasks.filter((x) => x.id !== q.remoteId)
  const ids = new Map(children.map((x) => [x.id, q.nodes.find((n) => n.remoteId === x.id)?.id || x.id]))
  return children.map((dto) => ({
    ...q.nodes.find((n) => n.remoteId === dto.id),
    id: ids.get(dto.id),
    remoteId: dto.id,
    remoteVersion: dto.version,
    title: dto.title,
    criteria: dto.completionCriteria || '',
    strategy: coordination[dto.coordination] || '',
    output: dto.description || '',
    assignee: localPerson(members, dto.assigneeMemberId) || '',
    done: dto.status === 'COMPLETED',
    block: dto.status === 'FAILED' ? '失败' : dto.paused ? '已暂停' : dto.status === 'CANCELLED' ? '已取消' : '',
    deps: graph.dependencies
      .filter((e) => e.downstreamTaskId === dto.id)
      .map((e) => ids.get(e.upstreamTaskId))
      .filter(Boolean),
  }))
}

async function refresh(t, q, target, todos) {
  const base = '/tasks/' + q.remoteId
  const [graph, logs, approvals, requests] = await Promise.all([
    api(base + '/graph'),
    api(base + '/change-logs'),
    loadDeliveries(t, q),
    todos || openTodos(),
  ])
  const dto = graph.tasks.find((x) => x.id === q.remoteId)
  const { members } = target
  const owner = localPerson(members, dto.businessOwnerMemberId)
  const previous = q.status
  if ((dto.description || '') !== description(q).description) {
    const [scope, ...context] = (dto.description || '').split('\n\n')
    q.scope = scope
    q.context = context.join('\n\n')
  }
  q.previewPlan = dto.status === 'READY' && graph.tasks.length === 1
  Object.assign(q, {
    conversationId: dto.conversationId,
    workspaceId: dto.workspaceId,
    remoteVersion: dto.version,
    mode: participationLabel(dto.participationMode) || q.mode,
    remoteTeamId: dto.teamId,
    remoteStatus: dto.status,
    currentRound: dto.currentRound,
    title: dto.title,
    criteria: dto.completionCriteria || '',
    owner: owner || '',
    acceptor: localPerson(members, dto.acceptorMemberId) || owner,
    due: dto.dueAt?.slice(0, 10) || '',
    archived: dto.archived,
    updated: stamp(dto.updateTime),
    priority: dto.priority === 'LOW' ? '低' : dto.priority === 'MEDIUM' ? '普通' : '高',
    nodes: q.previewPlan ? q.nodes : readNodes(q, graph, members),
    events: logs.map((e) => ({
      id: e.id,
      time: stamp(e.createTime),
      actor:
        t.members.find((m) => m.remoteId === e.actorId)?.id || localPerson(members, e.actorId) || 'system',
      text:
        e.changes
          .map((c) => (c.field === 'status' ? statuses[c.to] : ''))
          .filter(Boolean)
          .join(' · ') ||
        operations[e.operation] ||
        e.operation,
    })),
  })
  if (q.previewPlan || q.sharedPlan) {
    const shared = await api(base + '/execution-plan')
    if (shared) {
      const { proposal, requester, approval } = shared
      q.auth = proposal.level
      q.approval = approval
      q.sharedPlan = true
      q.canPropose = requester === userId(t, 'me')
      q.request = proposal.reason
      q.planPending = !approval && q.planPending
      if (q.previewPlan)
        q.nodes = proposal.nodes.map((n) => ({
          id: n.key,
          title: n.title,
          criteria: n.criteria,
          done: false,
          assignee: localPerson(members, n.assigneeMemberId) || '',
          strategy: coordination[n.coordination] || '',
          deps: n.dependencies,
        }))
    } else if (q.previewPlan && !q.nodes.length) q.nodes = plan(t, q)
  }
  for (const record of approvals) {
    if (record.purpose !== 'TASK_DELIVERY' || !record.decidedBy) continue
    q.events.push({
      id: record.id,
      time: stamp(record.decidedAt),
      actor: t.members.find((m) => m.remoteId === record.decidedBy)?.id || 'system',
      text:
        '第 ' +
        record.round +
        ' 轮' +
        (record.status === 'PASSED' ? '验收通过' : '驳回返工') +
        (record.reason ? ' · ' + record.reason : ''),
    })
  }
  const delivery = approvals.find(
    (r) => r.purpose === 'TASK_DELIVERY' && r.round === dto.currentRound && r.status === 'PENDING',
  )
  q.todos = requests.filter((x) => x.taskId === dto.id)
  q.delivery = delivery
  q.acceptance = q.todos.find((x) => x.id === delivery?.todoId)
  const approvalsForMe = q.todos.filter(isTaskApproval)
  const approval = approvalsForMe.find((x) => x.id === q.decisionId) || approvalsForMe[0]
  if (approval) {
    q.approval = approval
    const context = JSON.parse(approval.contentJson || '{}')
    if (['A3', 'A4'].includes(context.action)) q.auth = context.action
    q.request = context.reason || ''
  } else if (!q.sharedPlan && q.approval?.status === 'OPEN') {
    try {
      q.approval = await api('/todos/' + q.approval.id)
    } catch (error) {
      if (error.status !== 403 && error.status !== 404) throw error
      delete q.approval
    }
  }
  q.approved = q.approval?.decision === 'APPROVE'
  q.denied = q.approval?.decision === 'REJECT'
  const pendingApproval = q.approval?.status === 'OPEN'
  if (q.approval?.decidedBy)
    q.events.unshift({
      id: q.approval.id,
      time: stamp(q.approval.decidedAt),
      actor: t.members.find((m) => m.remoteId === q.approval.decidedBy)?.id || 'system',
      text:
        (q.approved ? '批准执行' : '拒绝授权') +
        (q.approval.decisionComment ? ' · ' + q.approval.decisionComment : ''),
    })
  q.events.sort((a, b) => b.time.localeCompare(a.time))
  let status = statuses[dto.status]
  if (dto.status === 'READY' && (pendingApproval || q.denied)) status = pendingApproval ? '待审批' : '已阻塞'
  if (dto.status === 'ARCHIVED' && dto.cancelReason) status = '已取消'
  let issue = ['BLOCKED', 'FAILED'].includes(dto.status) ? dto.blockedReason : dto.status === 'PAUSED' ? dto.pausedReason : ''
  if (status === '待审批') issue = q.request || '请确认本次操作的资源和授权范围。'
  if (q.denied && status === '已阻塞') issue = '授权被拒绝 · ' + q.approval.decisionComment
  if (status === '待验收')
    issue = '核对本轮提交的 ' + (delivery?.artifactVersionIds.length || 0) + ' 项成果及其版本。'
  const snooze = q.snooze
  setStatus(q, status, issue || '')
  if (approval) q.snooze = q.reminders?.[approval.id] || 0
  else if (previous === status) q.snooze = snooze
  q.attentionUser = q.acceptance || q.todos.some((x) => x.id === q.approval?.id) ? 'me' : ''
  q.decisionId = q.acceptance?.id || q.approval?.id || q.remoteVersion
  const s = ensureTaskConversation(t, q)
  Object.assign(s, {
    title: q.title,
    remoteId: dto.conversationId,
    remoteTeamId: dto.teamId,
    remoteMembers: members,
  })
}

// A decision may change the shared approval without bumping the root task version.
export async function followTask(t, session, closed) {
  const q = t.tasks.find((item) => item.id === session.taskId)
  if (!q?.remoteId || q.sample || q.syncError || q.pendingTask) return false
  const before = { ...q }
  const stale = () =>
    closed() ||
    q.pendingTask ||
    q.syncError ||
    q.remoteVersion !== before.remoteVersion ||
    q.approval !== before.approval ||
    q.executor !== before.executor
  const base = '/tasks/' + q.remoteId
  const graph = await api(base + '/graph')
  if (stale()) return false
  const known = new Map(q.nodes.filter((n) => n.remoteId).map((n) => [n.remoteId, n.remoteVersion]))
  known.set(q.remoteId, q.remoteVersion)
  if (graph.tasks.length === known.size && graph.tasks.every((task) => known.get(task.id) === task.version)) {
    if (!q.previewPlan) return false
    const approval = (await api(base + '/execution-plan'))?.approval
    if (approval?.id === q.approval?.id && approval?.status === q.approval?.status) return false
  }
  if (stale()) return false
  // Stage the read separately. A local command or a navigation can finish while requests are in flight.
  const next = { ...before }
  const target = await readTarget(t, q.executor)
  const snapshot = { ...t, sessions: [{ ...session }] }
  await refresh(snapshot, next, target)
  if (stale()) return false
  for (const key of Object.keys(next)) if (next[key] !== before[key]) q[key] = next[key]
  t.artifacts = [
    ...snapshot.artifacts.filter((a) => a.taskId === q.id),
    ...t.artifacts.filter((a) => a.taskId !== q.id),
  ]
  session.title = q.title
  session.remoteMembers = target.members
  return true
}

export async function loadTasks(t, db) {
  const targets = new Map([...t.rooms.map((r) => [r.remoteId, r.id]), ...t.bots.map((b) => [b.teamId, b.id])])
  targets.delete(undefined)
  const all = await Promise.all([
    api('/tasks?rootOnly=true'),
    api('/tasks?rootOnly=true&archived=true'),
    openTodos(),
  ])
  const roots = [...all[0], ...all[1]].filter((dto) => targets.has(dto.teamId))
  const ids = new Set(roots.map((r) => r.id))
  t.tasks = t.tasks.filter((q) => !q.remoteId || ids.has(q.remoteId))
  const visible = new Set(t.tasks.map((q) => q.id))
  t.sessions = t.sessions.filter((s) => !s.taskId || visible.has(s.taskId))
  t.artifacts = t.artifacts.filter((a) => visible.has(a.taskId))
  const addresses = new Map()
  const reads = []
  for (const dto of roots) {
    const executor = targets.get(dto.teamId)
    if (!addresses.has(executor)) addresses.set(executor, await readTarget(t, executor))
    const target = addresses.get(executor)
    let q = t.tasks.find((item) => item.remoteId === dto.id)
    if (!q) {
      q = {
        id: dto.id,
        remoteId: dto.id,
        executor,
        source: '团队任务',
        criteria: dto.completionCriteria || '',
        owner: localPerson(target.members, dto.businessOwnerMemberId) || '',
        mode: '协作',
        strategy: '自动选择',
        auth: 'A1',
        env: '云端',
        nodes: [],
        events: [],
        allowed: [],
        invites: [],
        budget: 60,
        spent: 0,
      }
      t.tasks.push(q)
    }
    reads.push({ q, target })
  }
  await loadInGroups(reads, ({ q, target }) => refresh(t, q, target, all[2]))
  const order = new Map(reads.map(({ q }, index) => [q.id, index]))
  t.artifacts.sort((a, b) => (order.get(b.taskId) ?? -1) - (order.get(a.taskId) ?? -1))
}

export async function syncTasks(t, db) {
  for (const q of t.tasks) {
    const intent = q.pendingTask
    if (q.sample || !intent || q.status === '草稿') continue
    try {
      const target = await ensureTarget(t, q.executor)
      if (q.remoteTeamId && q.remoteTeamId !== target.teamId) throw Error('任务所属团队已变更，请刷新')
      await execute(t, q, target, intent)
      q.pendingTask = { kind: 'refresh' }
      await refresh(t, q, target)
      delete q.pendingTask
      delete q.failedTask
      delete q.syncError
    } catch (error) {
      q.failedTask = q.pendingTask
      delete q.pendingTask
      q.syncError = error.message
      if (intent.kind === 'create') q.status = '同步失败'
      throw error
    }
  }
}
