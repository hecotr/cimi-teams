// Room history owns public and topic discussions. A task owns exactly one thread,
// so it never appears in the room history as a second, independently editable chat.
function publicSession(id) {
  return T.sessions.find((s) => s.agent === id && s.kind === 'public')
}
function ensurePublic(team, room) {
  let s = team.sessions.find((x) => x.agent === room.id && x.kind === 'public')
  if (!s) {
    s = {
      id: 'public-' + room.id,
      room: true,
      agent: room.id,
      user: null,
      kind: 'public',
      policy: room.policy,
      mode: '协作',
      msgs: [],
      refs: [],
      extra: [],
    }
    team.sessions.push(s)
  }
  s.name = '公共讨论'
  s.archived = false
  return s
}
function roomTasks(id) {
  return visibleTasks().filter((t) => t.agent === id && !t.archive)
}
function taskMembers(t) {
  return [
    ...new Set(
      [
        t.owner,
        t.reviewer,
        ...t.nodes.map((n) => n.who),
        ...(t.snapshot.agent?.members || [t.agent]),
        ...(t.extra || []),
      ].filter((id) => id && !agent(id)?.off),
    ),
  ]
}
function coordinator(t) {
  const bots = taskMembers(t).filter((id) => get(T.bots, id))
  return bots.includes(t.snapshot.agent?.lead) ? t.snapshot.agent.lead : bots[0] || 'system'
}
function workSummary(t, member) {
  const nodes = member ? t.nodes.filter((n) => n.who === member) : t.nodes
  return nodes
    .filter((n) => n.state !== '已完成' && ready(t, n))
    .map((n) => (member ? '' : who(n.who) + '负责') + '「' + n.name + '」')
    .join('，')
}
function taskProgress(t, member) {
  if (t.state === '待讨论') return '目标还在讨论中，确认要求后点「开始执行」，小队再分工。'
  const count = t.nodes.filter((n) => n.state === '已完成').length
  const progress = '当前' + t.state + '，完成 ' + count + ' / ' + t.nodes.length + ' 项。'
  if (t.reason && t.state !== '返工中') return progress + t.reason + '。'
  if (!['执行中', '返工中'].includes(t.state))
    return progress + (t.state === '已完成' ? '验收已通过，可以查看成果。' : '')
  const work = workSummary(t, member)
  return (
    progress +
    (work ? (member ? '我在处理' : '') + work + '。' : member ? '我目前没有可以开始的新工作。' : '')
  )
}
function postPlan(t) {
  const s = t.session
  const next = workSummary(t)
  if (!next) return
  s.planShown = true
  const team = t.snapshot.agent?.members
  const parallel = t.nodes.filter((n) => n.state !== '已完成' && ready(t, n)).length > 1
  say(
    s,
    coordinator(t),
    team
      ? (parallel ? '接下来并行推进以下工作。' : '按「' + roleOf(t) + '」分工。') + '\n' + next + '。'
      : '我来处理这项工作。完成后会在这里提交结果。',
  )
  const spokes = new Set([coordinator(t)])
  for (const n of t.nodes) {
    if (!ready(t, n) || n.state === '已完成' || spokes.has(n.who) || !get(T.bots, n.who)) continue
    const message =
      n.who === 'code' && n.name === '实现代码变更'
        ? '我会保留旧接口，先在隔离分支修改，再把变更交给测试。'
        : n.who === 'test' && n.name === '准备回归用例'
          ? '我先准备回归用例，等代码提交后再验证超时和重试。'
          : '我负责「' + n.name + '」，完成后在这里同步结果。'
    say(s, n.who, message)
    spokes.add(n.who)
  }
}
function ensureTaskSession(t) {
  if (t.session) return t.session
  const s = (t.session = {
    id: 'task-' + t.id,
    task: t.id,
    agent: t.agent,
    name: t.name,
    mode: t.mode,
    policy: t.policy,
    msgs: [],
    extra: [],
    refs: [],
  })
  say(s, 'system', '任务已创建', { brief: true, time: t.log.at(-1)?.time || now() })
  if (t.state === '待讨论')
    say(s, coordinator(t), '先一起确认目标和验收条件。确认好后，点击「开始执行」即可。')
  else if (t.state === '执行中') postPlan(t)
  else say(s, 'system', t.state + (t.reason ? ' · ' + t.reason : ''), { event: true })
  for (const note of t.notes || [])
    say(s, note.by, note.text, { id: note.id, time: note.time || '历史留言' })
  return s
}
function attachTaskCard(s, t, from) {
  if (!s || s.msgs.some((m) => m.card === 'taskLink' && m.data === t.id)) return
  say(s, from, '已创建任务，点击卡片进入独立会话。', { card: 'taskLink', data: t.id })
}
function prepareConversations() {
  const team = T
  for (const r of team.rooms) {
    const existing = team.sessions.filter((s) => s.room && s.agent === r.id)
    for (const s of existing) if (!s.kind) s.kind = 'topic'
    const pub = ensurePublic(team, r)
    const oldKey = slot(r.id) + '/new'
    if (D.drafts[oldKey] && !D.drafts[draftKey(r, pub)]) {
      D.drafts[draftKey(r, pub)] = D.drafts[oldKey]
      delete D.drafts[oldKey]
    }
  }
  for (const t of team.tasks) {
    if (!t.session) {
      if (t.state === '待讨论') t.nodes = []
      ensureTaskSession(t)
    }
  }
}
function changedState(t, old) {
  if (!t.session) return
  const art = T.arts.find((a) => a.task === t.id)
  const state = t.state
  const copy = {
    待验证: '已提交候选成果，请检查正文并补充验证记录。',
    待复核: '验证证据已提交，等待独立复核。',
    待验收: '独立复核已通过，等待' + who(t.reviewer) + '验收。',
    已完成: '成果已验收，任务完成。历史记录保留在这里。',
    返工中: '已退回相关工作。' + (t.reason || '请根据意见修订。'),
    已暂停: '任务已暂停，仍可在这里讨论。',
    已取消: '任务已取消，保留历史记录。',
    执行中: old === '待讨论' ? '已开始执行。' : '任务已恢复执行。',
  }
  const show = art && ['待验证', '待复核', '待验收', '已完成'].includes(state)
  say(
    t.session,
    show && state === '待验证' ? art.author : 'system',
    copy[state] || state + ' · ' + (t.reason || '等待进一步处理'),
    show ? { card: 'art', data: art.id } : { event: true },
  )
  if (state === '执行中' && !t.session.planShown) postPlan(t)
}
function taskIntent(t, body) {
  if (/进度|进展|完成多少|到哪|状态|谁在|做得怎样/.test(body)) return 'progress'
  if (/修改|改为|改成|调整|补充要求|变更|增加|追加/.test(body)) return 'change'
  return 'discussion'
}
function sendTaskMessage(t, a, s) {
  if (!requireWrite() || !allowed(t)) return
  const d = draft(a, s)
  const body = d.text.trim() || (d.files.length ? '请查看附件' : '')
  if (!body) return flash('请先输入消息或添加附件')
  const kind = taskIntent(t, body)
  const members = taskMembers(t)
  const target = members.find((id) => body.includes('@' + who(id)))
  const from = target || coordinator(t)
  const files = d.files.map((f) => saveFile({ task: t.id }, f).id)
  say(s, user, body, { kind, quote: d.quote, fileIds: files, refs: [...d.refs], workRef: d.workerRef })
  delete D.drafts[draftKey(a, s)]
  if (!humans[from]) {
    if (kind === 'progress') say(s, from, taskProgress(t, target))
    else if (kind === 'change' && active(t))
      say(s, from, '已记下这条建议。确认修改前，仍按原来的任务约定执行。', { change: body })
    else if (t.state === '待讨论')
      say(s, from, '已记入讨论。当前成功条件是「' + t.criteria + '」。可以继续补充，或确认后开始执行。')
    else if (target) say(s, from, taskProgress(t, target))
    else
      say(s, from, '收到，已记录在本任务会话中。' + (d.files.length ? '附件可在右侧「文件」中查看。' : ''))
  }
  commit('', '新增任务讨论', t)
}
