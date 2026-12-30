export const isTaskApproval = (item) =>
  item.kind === 'GENERAL_APPROVAL' && item.targetType === 'TASK' && !item.activationId

function fields(task, approval) {
  const context = JSON.parse(approval.contentJson || '{}')
  const request = context.reason || approval.title || ''
  return {
    approval,
    request,
    auth: ['A3', 'A4'].includes(context.action) ? context.action : task.auth,
    issue: request,
    status: '待审批',
    attentionUser: 'me',
    decisionId: approval.id,
    snooze: task.reminders?.[approval.id] || 0,
  }
}

// Multiple inbox rows can refer to a single task. Keep mutations on the original task.
export function attentionItems(tasks) {
  return tasks.flatMap((task) => {
    const approvals = task.remoteId && task.todos?.filter(isTaskApproval)
    if (!approvals?.length) return [task]
    const rows = approvals.map((item) => ({
      ...task,
      ...fields(task, item),
      attentionSource: task,
    }))
    return task.acceptance ? [task, ...rows] : rows
  })
}

export const attentionId = (row) => (row.attentionSource ? row.decisionId : row.id)

export function selectRequest(row) {
  const task = row.attentionSource
  if (!task) return row
  const current = task.todos.find((x) => x.id === row.decisionId && isTaskApproval(x))
  if (current) Object.assign(task, fields(task, current))
  return task
}

export function remind(row, time) {
  if (!row.attentionSource) {
    row.snooze = time
    return
  }
  const task = row.attentionSource
  const reminders = (task.reminders ??= {})
  if (time) reminders[row.decisionId] = time
  else delete reminders[row.decisionId]
  if (task.decisionId === row.decisionId) task.snooze = time
}
