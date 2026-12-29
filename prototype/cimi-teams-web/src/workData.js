import { uid, now, getApp, canSeeTask, person } from './store.js'

export const terminal = (q) => ['已完成', '已取消'].includes(q.status)
export const currentArtifact = (t, q) => t.artifacts.find((a) => a.taskId === q.id)

// Times in the prototype only include MM-DD and HH:mm. Handle the Dec/Jan boundary.
export function newestFirst() {
  const today = now().slice(0, 5)
  const key = ({ updated = '' }) => (updated.slice(0, 5) > today ? '0' : '1') + updated
  return (a, b) => key(b).localeCompare(key(a))
}

export function latestArtifacts(t) {
  // New submissions are prepended, as in currentArtifact and the version history.
  const pending = new Set(t.tasks.filter(canSeeTask).map((q) => q.id))
  return t.artifacts.filter((a) => pending.delete(a.taskId)).sort(newestFirst())
}

export function readySteps(q) {
  const done = new Set(q.nodes.filter((n) => n.done).map((n) => n.id))
  return q.nodes.filter((n) => !n.done && n.deps.every((id) => done.has(id)))
}
export const today = (offset = 0) => {
  let d = new Date()
  d.setDate(d.getDate() + offset)
  return [
    d.getFullYear(),
    String(d.getMonth() + 1).padStart(2, '0'),
    String(d.getDate()).padStart(2, '0'),
  ].join('-')
}
export const active = (x) => !x.status || x.status === '已启用'
export const isRoom = (t, id) => t.rooms.some((x) => x.id === id)
export const actorIds = (t, q) =>
  [...new Set([...(person(t, q.executor).members || [q.executor]), q.owner, ...(q.invites || [])])].filter(
    (id) =>
      t.members.some((x) => x.id === id && x.role !== 'viewer') ||
      t.bots.some((x) => x.id === id && active(x)),
  )
export const issueFor = (q) =>
  q.issue ||
  {
    待验收: '核对成果版本和独立复核意见，决定是否交付。',
    待审批: '执行者需要获得指定范围的一次性授权。',
    待复核: '核对验证证据，安排独立复核。',
    已暂停: '后续步骤已暂停，已发出的外部操作可能仍在进行。',
    已阻塞: '需要补充执行资料或调整执行范围。',
    等待中: '等待上游文件发布。',
    失败: '执行中断，可在核对外部状态后重试。',
    已完成: '已完成协作验收，成果可复用。',
    已取消: '工作已终止，历史记录仍可查阅。',
    待开始: '在任务会话中讨论，确认后开始执行。',
    草稿: '确认工作目标和授权范围后即可启动。',
  }[q.status] ||
  ''
export function needsAttention(q) {
  const { user, viewer } = getApp()
  return (
    !!user &&
    !viewer &&
    canSeeTask(q) &&
    !q.archived &&
    (!q.snooze || q.snooze < Date.now()) &&
    ['待审批', '待复核', '待验收', '已阻塞', '失败'].includes(q.status) &&
    (!q.owner || q.owner === user.id)
  )
}
export function event(q, text, actor) {
  q.updated = now()
  q.events.unshift({ id: uid(), time: q.updated, actor: actor || getApp().user.id, text })
}
export function setStatus(q, status, issue = '') {
  q.status = status
  q.issue = issue
  q.snooze = 0
  q.waitReason = ''
  q.progress =
    status === '已完成'
      ? 100
      : status === '待验收'
        ? 95
        : status === '待复核'
          ? 88
          : Math.round((q.nodes.filter((n) => n.done).length / Math.max(q.nodes.length, 1)) * 80)
}
export function guard(t, q, step = false) {
  if (t.status !== '已启用') return '工作空间已停用，无法启动新工作'
  if (q.serviceId && !t.services.some((s) => s.id === q.serviceId && s.status === '已发布'))
    return '来源服务已停用，请在发布与分享中重新授权'
  if (q.delegation?.status === '执行中') return '专项委托尚未结束'
  if (q.gateFailed) return '阶段门禁未通过，请先核对缺失的交付条件'
  if (![...t.bots, ...t.rooms].some((x) => x.id === q.executor && active(x)))
    return '执行者已停用，请选择可用成员'
  if (['失败', '已取消'].includes(q.delegation?.status)) return '子委托需要重新指派'
  if (
    (t.grants || []).some((x) => x.taskId === q.id && x.status === '已撤销') &&
    !t.grants.some((x) => x.taskId === q.id && x.status === '已授权')
  )
    return '原有授权已撤销，请重新申请'
  if (
    (q.budget || 0) <= (q.spent || 0) ||
    t.spent >= t.budget ||
    (!step && q.budget - q.spent > t.budget - t.spent)
  )
    return '可用预算不足，请调整任务或工作空间预算'
  if ((t.maxSteps && q.nodes.length > t.maxSteps) || q.attempts > (t.maxSteps || 20))
    return '已达到工作空间步骤上限，请调整计划'
  if (t.maxParallel && t.tasks.filter((x) => x.id !== q.id && x.status === '执行中').length >= t.maxParallel)
    return '已达到工作空间并发上限'
  return ''
}
export function launch(t, q) {
  if (q.delegation?.status === '执行中') {
    setStatus(q, '等待中', '等待 ' + q.delegation.name + ' 交接')
    q.waitReason = '专项委托'
    return
  }
  const stopped = guard(t, q)
  if (stopped) setStatus(q, '已阻塞', stopped)
  else if (q.unknown) setStatus(q, '失败', '外部写入结果未知，请核对后重试。')
  else if ((['A3', 'A4'].includes(q.auth) || q.denied || q.request) && !q.approved)
    setStatus(q, '待审批', q.request || '需要负责人确认本次写入范围。')
  else if (['混合', '本地'].includes(q.env) && !t.localOnline) {
    setStatus(q, '等待中', '本地执行环境离线，私有文件仍留在本地。')
    q.waitReason = '本地离线'
  } else setStatus(q, '执行中')
}
export function plan(t, q) {
  const ids = actorIds(t, q).filter((id) => t.bots.some((b) => b.id === id))
  const dev = q.executor === 'sprint'
  const policy = t.policies?.find((x) => x.name === q.strategy)
  const kind = policy?.kind || q.strategy
  let titles = dev
    ? ['确认接口契约', '实现变更', '补齐回归用例', '合并并运行测试']
    : ['梳理范围与输入', '整理方案', '检查遗漏与风险', '汇总候选稿']
  if (kind === '专家圆桌') titles = ['提出议题', '评估用户价值', '核对可行性', '交叉复核并汇总']
  if (kind === '独立评审') titles = ['确认评审对象', '独立检查证据', '汇总问题清单']
  if (kind === '阶段协作' && typeof policy?.stages === 'string') {
    const stages = policy.stages
      .split(/[、，,→\n]/g)
      .map((s) => s.trim())
      .filter(Boolean)
    if (stages.length > 1) titles = stages
  }
  if (kind === '直接执行' || ids.length < 2) titles = ['核对输入', '整理交付内容']
  const nodes = []
  const parallel = ['Swarm 自治', '并行协作', '混合协作', '专家圆桌'].includes(kind)
  titles.forEach((title, i) =>
    nodes.push({
      id: uid(),
      title,
      assignee: ids[i % ids.length] || q.executor,
      criteria: i === titles.length - 1 ? q.criteria : '形成可追溯的' + title + '记录',
      done: false,
      deps: !i
        ? []
        : parallel && i === 2
          ? [nodes[0].id]
          : parallel && i === 3
            ? [nodes[1].id, nodes[2].id]
            : [nodes[i - 1].id],
    }),
  )
  return nodes
}
export function createTask(t, data) {
  const executor = data.executor || t.main || t.bots.find(active)?.id
  const strategy = data.strategy || (isRoom(t, executor) ? person(t, executor).strategy : '直接执行')
  const policy = t.policies?.find((x) => x.name === strategy)
  const q = {
    id: uid(),
    executor,
    title: data.title || '整理交付建议',
    owner: data.owner || t.owner,
    source: '任务中心',
    sessionId: '',
    ref: '',
    context: '',
    criteria: '覆盖约定范围，附来源说明并通过独立复核。',
    scope: '仅使用已授权资料，禁止公开发布',
    strategy,
    mode: '协作',
    auth: 'A1',
    env: '云端',
    secret: false,
    budget: 60,
    spent: 0,
    attempts: 0,
    priority: '普通',
    due: today(3),
    progress: 0,
    updated: now(),
    events: [],
    approved: false,
    allowed: [],
    invites: [],
    ...Object.fromEntries(Object.entries(data).filter(([, v]) => v !== undefined && typeof v !== 'function')),
  }
  q.policy = policy && {
    name: policy.name,
    version: policy.version,
    hook: policy.hook,
    blocking: policy.blocking,
    rule: policy.rule,
  }
  q.nodes = plan(t, q)
  if (!['待开始', '草稿'].includes(data.status)) launch(t, q)
  if (data.status && ['草稿', '待开始', '已取消', '失败', '已阻塞', '等待中'].includes(data.status))
    setStatus(q, data.status, data.issue)
  event(q, '从' + q.source + '创建任务 · ' + q.status, q.owner || t.owner)
  t.tasks.unshift(q)
  return q
}
export function submitFile(t, taskId, data = {}) {
  const q = t.tasks.find((x) => x.id === taskId)
  if (!q || q.status !== '执行中' || guard(t, q, true)) return null
  const prev = currentArtifact(t, q)
  const version = prev ? parseInt(prev.version) + 1 + '.0' : '1.0'
  const body =
    q.id === 'w3'
      ? '本周观察\n84 条脱敏反馈中，26 条涉及初次加入团队，17 条涉及通知过多，12 条关注导出格式。\n\n建议\n优先简化邀请步骤，补充链接失效后的重发入口。\n\n样本\nF-124 · 邀请过期后成员无法重新申请。\nF-167 · 用户希望将常规进度收拢为每日摘要。'
      : q.id === 'w2' && prev
        ? prev.content + '\n\n本次补充\n已对照上版意见复测。'
        : q.executor === 'sprint'
          ? '变更说明\n列表和计数拆成独立请求。保留旧版返回字段，弱网时展示计数的上次更新时间。\n\n回归记录\n弱网重连、离线恢复、旧版兼容均已纳入模拟用例。'
          : '分工记录\n' + q.nodes.map((n) => n.title + ' · ' + (n.output || '已核对')).join('\n')
  const art = {
    id: uid(),
    taskId,
    title: data.title || q.title,
    type: data.type || q.format || '报告',
    content:
      data.content || body + '\n\n验收依据\n' + q.criteria + (q.context ? '\n\n引用摘要\n' + q.context : ''),
    version,
    sourceFile: data.sourceFile,
    author: q.executor,
    updated: now(),
    status: '待复核',
    criteria: q.criteria,
    evidence: [],
    records: [],
  }
  q.nodes.forEach((n) => {
    n.done = true
    n.output = n.output || '已并入 v' + version
  })
  t.artifacts.unshift(art)
  setStatus(q, '待复核')
  event(q, '已提交候选成果 v' + version + '，等待验证。', q.executor)
  return art
}
export function advance(t, q, all = false) {
  const blocked = guard(t, q, true)
  if (blocked) {
    setStatus(q, '已阻塞', blocked)
    event(q, blocked)
    return
  }
  if (['混合', '本地'].includes(q.env) && !t.localOnline) {
    launch(t, q)
    event(q, q.issue)
    return
  }
  const ready = readySteps(q)
  const pending = q.nodes.filter((n) => !n.done)
  if ((all ? pending : ready).some((n) => !n.assignee || !actorIds(t, q).includes(n.assignee))) {
    setStatus(q, '已阻塞', '请先在任务图中分配未认领或已停用的节点。')
    event(q, q.issue)
    return
  }
  const delta = Math.min((all ? pending : ready).length * 3 + 1, q.budget - q.spent, t.budget - t.spent)
  t.spent += delta
  q.spent += delta
  for (const n of all ? pending : ready) {
    n.done = true
    n.output = '已完成' + n.title + '，记录已附本次交付。'
    event(q, n.title + ' · 完成', n.assignee)
  }
  if (q.policy?.hook === '阶段门禁')
    event(q, '模拟阶段门禁通过 · ' + q.nodes.filter((n) => n.done).length + ' 个节点已交接')
  setStatus(q, '执行中')
  if (q.nodes.every((n) => n.done) && !submitFile(t, q.id)) {
    setStatus(q, '已阻塞', '可用预算不足，请调整预算后重新提交。')
    event(q, q.issue)
  }
}
export function workSeed(t) {
  const out = { tasks: [], artifacts: [], goals: [] }
  if (!['design', 'ops'].includes(t.id)) return out
  const x = { ...t, ...out }
  const base = t.id === 'design' ? 'w' : 'o'
  const set =
    base === 'w'
      ? [
          [
            '新手引导访谈记录授权',
            'insight',
            '待审批',
            'me',
            '申请读取 8 份脱敏访谈记录，用于核对新用户首次配置时的困难。',
            '归纳首次配置的三类阻碍，每项附匿名样本编号。',
          ],
          [
            '工作台 V2.4 交互走查',
            'studio',
            '待验收',
            'me',
            '',
            '覆盖 12 条高频路径，严重阻塞项清零，保留走查证据。',
          ],
          ['用户反馈周报 · 第 26 期', 'data', '执行中', 'me', '', '按反馈频次归类，附典型工单与处理建议。'],
          ['消息中心接口重构', 'sprint', '执行中', 'me', '', '兼容已有订阅，完成核心接口回归并附变更记录。'],
          [
            '消息中心未读数同步',
            'sprint',
            '已阻塞',
            'lu',
            '等待确认移动端离线重连时的合并顺序。',
            '验证离线重连后两端计数一致。',
          ],
          [
            '邀请成员流程可用性测试',
            'ux',
            '待复核',
            'yan',
            '移动端证据缺失，请补充或驳回返工。',
            '覆盖移动端与桌面端两种邀请方式。',
          ],
          ['产品导航信息架构梳理', 'studio', '已完成', 'me', '', '确认导航分组和权限提示文案。'],
          [
            '补录旧版引导数据',
            'dev',
            '失败',
            'lu',
            '外部写入结果未知，请核对后再试。',
            '确认导入无重复记录。',
          ],
          ['历史工单分类试验', 'pm', '已取消', 'me', '', '复核旧分类。'],
          [
            '受限数据导出审查',
            'secure',
            '等待中',
            'me',
            '本地执行环境离线，等待设备恢复。',
            '提交脱敏评审意见。',
          ],
        ]
      : [
          ['渠道转化月度分析', 'data', '执行中', 'me', '', '按渠道拆解新增和留存。'],
          ['客服工单抽样复核', 'insight', '待验收', 'me', '', '每个类别保留两条脱敏案例。'],
        ]
  set.forEach(([title, executor, status, owner, issue, criteria], i) => {
    const id = base + (i + 1),
      time = now(new Date(Date.now() - [7, 22, 54, 125, 280, 512, 1400, 2200, 3000, 4500][i] * 60000))
    let q = createTask(x, {
      title,
      executor,
      owner,
      criteria,
      source: person(t, executor).name,
      priority: i === 0 ? '高' : '普通',
      due: today(i % 4),
      secret: i === 9,
      env: i === 9 ? '混合' : '云端',
      ref: i === 3 ? 'Cimi Pack · MSG-24' : '',
      auth: i === 3 ? 'A2' : 'A1',
      mode: i === 3 ? '自治' : '协作',
      external: i === 3 ? 'Cimi Pack' : '',
      spent: i === 0 ? 0 : i * 3,
    })
    q.id = id
    q.policy = { name: q.strategy, version: '1.0', hook: '提交后验证', blocking: true }
    q.sessionId = t.sessions.find((s) => s.target === executor)?.id || ''
    if (i === 2) {
      q.routineId = 'routine1'
      q.source = '自动化'
      q.nodes[0].title = '整理本周脱敏工单'
      q.nodes[1].title = '汇总高频反馈与建议'
    }
    q.events = [{ id: uid(), time, actor: owner, text: '确认任务目标与验收条件' }]
    q.nodes.forEach((n, j) => (n.done = j < Math.min(q.nodes.length - 1, i % 3) && i !== 0))
    if (['待验收', '待复核', '已完成'].includes(status)) {
      const a = submitFile(x, q.id, {
        content:
          i === 1 && base === 'w'
            ? '走查结论\n12 条核心路径已逐项复核。新建、邀请与切换团队均能在当前页面完成。\n\n修订记录\n01   输入框保留用户未发出的内容。\n02   邀请失败后保留已选择的成员。\n03   收起详情面板后将焦点交还原按钮。\n\n遗留事项\n小屏设备上的长文件名展示可在下一轮优化。'
            : title + '\n\n' + criteria + '\n\n核对项目\n' + q.nodes.map((n) => '· ' + n.title).join('\n'),
      })
      if (a) {
        a.id = 'a' + id
        a.version = i === 1 ? '2.0' : '1.0'
        q.nodes.forEach((n) => (n.output = '已并入 v' + a.version))
        q.events.forEach((e) => (e.text = e.text.replace('v1.0', 'v' + a.version)))
        a.updated = time
        a.status = status === '已完成' ? '已验收' : status
        a.evidence = [
          { name: '范围与来源核对', ok: true, time, text: '输入材料可追踪，已覆盖约定范围。' },
          {
            name: '交付完整性',
            ok: status !== '待复核',
            time,
            text: issue || '清单全部通过，未发现阻塞项。',
          },
        ]
        if (status !== '待复核')
          a.review = { actor: base === 'w' ? 'qa' : 'pm', time, text: '逐项核验，符合本版交付条件。' }
        if (status === '已完成') {
          a.accept = { actor: owner, time, text: '已验收并发布' }
          a.records.push({ time, text: '已发布至工作空间内' })
        }
        if (i === 1)
          x.artifacts.push({
            ...a,
            id: a.id + '-old',
            version: '1.0',
            status: '已驳回',
            review: null,
            reason: '补齐遗漏的异常场景。',
            evidence: [],
            content: '首稿 · 尚缺异常场景记录。',
          })
      }
    }
    setStatus(q, status, issue)
    if (i === 9) q.waitReason = '本地离线'
    if (i === 7) q.unknown = true
    if (status === '待审批') {
      q.request = issue
      q.resource = '研究资料库 / 新手引导 · 脱敏访谈'
      q.auth = 'A1'
    }
    if (i === 3) {
      q.nodes[0].done = true
      q.nodes[1].done = true
      q.progress = 50
    }
    q.events.forEach((e) => (e.time = time))
    q.updated = time
    q.created = time
  })
  x.tasks.reverse()
  x.goals = [
    {
      id: base + 'g',
      title: base === 'w' ? '持续改善首次上手体验' : '跟踪渠道转化质量',
      kind: '长期职责',
      taskIds: [base + '1', base + '2'],
      routineIds: [],
      metric: '每月核验至少 2 项改进',
      source: '任务验收记录 · 按自然月统计',
      status: '进行中',
    },
  ]
  return out
}
