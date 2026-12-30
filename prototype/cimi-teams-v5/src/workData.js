import { live, standalone } from './live/api.js'
import {
  uid,
  now,
  getApp,
  canSeeTask,
  person,
  makeSession,
  taskChatId,
  appendMessage,
  commit,
} from './store.js'

export const terminal = (q) => ['已完成', '已取消'].includes(q.status)
export const connectedTask = (q) => live && !q.sample

export function queueTask(q, kind, fields = {}) {
  if (q.pendingTask) return
  q.pendingTask = { kind, ...fields }
  delete q.syncError
}

export function taskAction(q, kind, fields) {
  commit(() => queueTask(q, kind, fields))
}

export function queueCreation(q) {
  queueTask(q, 'create', {
    start: q.status === '执行中',
    approval: q.status === '待审批',
  })
  q.status = '创建中'
}

export const currentArtifact = (t, q) => t.artifacts.find((a) => a.taskId === q.id)

// Times in the prototype only include MM-DD and HH:mm. Handle the Dec/Jan boundary.
export function newestFirst() {
  const today = now().slice(0, 5)
  const key = ({ updated = '' }) => (updated.slice(0, 5) > today ? '0' : '1') + updated
  return (a, b) => key(b).localeCompare(key(a))
}

export const artifactSeries = (a) => a.series || a.taskId + ':' + a.title
export function latestArtifacts(t) {
  const ids = new Set(t.tasks.filter(canSeeTask).map((q) => q.id))
  const visible = new Map()
  for (const a of t.artifacts) {
    if (!ids.has(a.taskId)) continue
    const k = artifactSeries(a)
    if (!visible.has(k) || (visible.get(k).status === '已撤回' && a.status === '已验收')) visible.set(k, a)
  }
  return [...visible.values()].sort(newestFirst())
}

export function waitingFor(q, n) {
  if (n.block) return n.block
  if (n.childId && !n.done) return '等待子任务'
  if (n.assignment && !n.done) return '等待受理'
  if (
    q.delegation &&
    q.delegation.status !== '已完成' &&
    (q.delegation.nodeId || q.nodes.at(-1)?.id) === n.id
  )
    return '委托' + q.delegation.status
  return ''
}
export function readySteps(q) {
  const done = new Set(q.nodes.filter((n) => n.done).map((n) => n.id))
  return q.nodes.filter((n) => !n.done && !waitingFor(q, n) && n.deps.every((id) => done.has(id)))
}
export function syncWaiting(q) {
  const blocked = q.nodes.filter((n) => !n.done && waitingFor(q, n))
  if (!blocked.length || readySteps(q).length) return
  const message = blocked.map((n) => n.title + ' · ' + waitingFor(q, n)).join('，')
  setStatus(q, /失败|取消|授权|拒绝/.test(message) ? '已阻塞' : '等待中', message)
  q.waitReason = q.delegation && q.delegation.status !== '已完成' ? '专项委托' : '工作项'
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
      [...t.bots, ...(t.tempBots || [])].some((x) => x.id === id && active(x)),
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
  if (q.remoteId && ['待审批', '待验收'].includes(q.status) && !q.attentionUser) return false
  return (
    !!user &&
    !viewer &&
    canSeeTask(q) &&
    !q.archived &&
    (!q.snooze || q.snooze < Date.now()) &&
    ['待审批', '待复核', '待验收', '已阻塞', '失败'].includes(q.status) &&
    (!q.owner || (q.attentionUser || q.owner) === user.id)
  )
}
export function event(q, text, actor) {
  q.updated = now()
  q.events.unshift({ id: uid(), time: q.updated, actor: actor || getApp().user.id, text })
}
export function setStatus(q, status, issue = '') {
  if (q.status !== status) {
    q.attentionUser = ''
    q.decisionId = uid()
  }
  q.status = status
  if (terminal(q)) expireInvites(q)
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
  if (q.gateFailed) return '阶段门禁未通过，请先核对缺失的交付条件'
  if (![...t.bots, ...t.rooms].some((x) => x.id === q.executor && active(x)))
    return '执行者已停用，请选择可用成员'
  if (
    (t.grants || []).some((x) => x.taskId === q.id && !x.nodeId && x.status === '已撤销') &&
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
  // The prototype counts open tasks. In production the scheduler counts active turns at dispatch.
  if (
    !standalone &&
    !step &&
    t.maxParallel &&
    t.tasks.filter((x) => x.id !== q.id && x.status === '执行中').length >= t.maxParallel
  )
    return '已达到工作空间并发上限'
  return ''
}
export function launch(t, q) {
  if (q.planPending) {
    setStatus(q, '待开始', '执行计划已就绪，确认后再分派工作。')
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
  } else {
    setStatus(q, '执行中')
    syncWaiting(q)
  }
}
export function plan(t, q) {
  const ids = actorIds(t, q).filter((id) => t.bots.some((b) => b.id === id))
  const dev = q.executor === 'sprint'
  const star = dev && /收藏/.test(q.title)
  const policy = t.policies?.find((x) => x.name === (q.template || q.strategy))
  const kind = policy?.kind || q.strategy
  let titles = dev
    ? ['确认接口契约', '实现变更', '补齐回归用例', '合并并运行测试']
    : ['梳理范围与输入', '整理方案', '检查遗漏与风险', '汇总候选稿']
  if (q.executor === 'sales')
    titles = ['确认口径与时段', '拆分品类与渠道', '核对样本与原因', '整理一页分析报告']
  if (q.executor === 'platform' && /服务|接口/.test(q.title))
    titles = ['核对接口约定', '实现偏好读写', '准备接口测试', '交付文档和测试结果']
  if (kind === '专家圆桌') titles = ['提出议题', '评估用户价值', '核对可行性', '交叉复核并汇总']
  if (kind === '独立评审') titles = ['确认评审对象', '独立检查证据', '汇总问题清单']
  if ((kind === '阶段协作' || q.template) && typeof policy?.stages === 'string') {
    const stages = policy.stages
      .split(/[、，,→\n]/g)
      .map((s) => s.trim())
      .filter(Boolean)
    if (stages.length > 1) titles = stages
  }
  if (kind === '直接执行' || ids.length < 2) titles = ['核对输入', '整理交付内容']
  if (star && ids.length >= 2 && !q.template) {
    const parts = [
      ['约定收藏接口', 'arch', []],
      ['实现收藏交互', 'dev', [0]],
      ['保存收藏顺序', 'arch', [0]],
      ['准备回归用例', 'qa', [0]],
      ['联调与回归验证', 'dev', [1, 2, 3]],
    ]
    const keys = parts.map(() => uid())
    return parts.map(([title, who, deps], i) => ({
      id: keys[i],
      title,
      assignee: ids.includes(who) ? who : ids[i % ids.length],
      deps: deps.map((n) => keys[n]),
      done: false,
      criteria: [
        '明确首次收藏和取消方式',
        '星标可通过鼠标和键盘操作',
        '刷新后顺序不变，用户偏好隔离',
        '覆盖取消、刷新和重复点击',
        q.criteria,
      ][i],
    }))
  }
  const nodes = []
  const parallel = ['Swarm 自主协作', '专家圆桌'].includes(kind) || (dev && !q.template)
  titles.forEach((title, i) =>
    nodes.push({
      id: uid(),
      title,
      assignee: ids[i % ids.length] || (isRoom(t, q.executor) ? q.owner : q.executor),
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
  const policy = t.policies?.find((x) => x.name === (data.template || strategy))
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
    planning: '自动判断',
    adjust: '用户确认',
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
  if (live && (t.seedWork || t.tasks.some((parent) => parent.id === q.parentId && parent.sample)))
    q.sample = true
  q.planPending = data.status !== '待开始' && data.status !== '草稿' && needsPlan(q)
  if (!['待开始', '草稿'].includes(data.status)) launch(t, q)
  if (data.status && ['草稿', '待开始', '已取消', '失败', '已阻塞', '等待中'].includes(data.status))
    setStatus(q, data.status, data.issue)
  if (connectedTask(q) && q.status !== '草稿') queueCreation(q)
  else event(q, '从' + q.source + '创建任务 · ' + q.status, q.owner || t.owner)
  t.tasks.unshift(q)
  if (!t.seedWork && q.status !== '草稿') ensureTaskConversation(t, q)
  return q
}
export function submitFile(t, taskId, data = {}) {
  const q = t.tasks.find((x) => x.id === taskId)
  if (!q || q.status !== '执行中' || guard(t, q, true)) return null
  if (q.nodes.some((n) => !n.done && waitingFor(q, n))) return null
  if (connectedTask(q)) {
    if (q.pendingTask || (!data.content && !data.binary) || !q.remoteId) return null
    const item = { ...data, id: uid(), title: data.title || q.title }
    queueTask(q, 'submit', { items: [item], note: data.sourceFile || q.criteria })
    return item
  }
  const prev = currentArtifact(t, q)
  const series = taskId + ':' + (data.title || 'main')
  const prior = t.artifacts.find(
    (a) => a.taskId === taskId && (a.series === series || (!a.series && a.title === (data.title || q.title))),
  )
  const version = prior ? parseInt(prior.version) + 1 + '.0' : '1.0'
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
    series,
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
  if (!t.seedWork && q.executor === 'sprint' && !data.content) preparePackage(t, q, art)
  if (!t.seedWork && q.executor === 'sales' && !data.content) {
    const scope = [q.title, q.context, q.criteria].join(' ')
    art.title = q.title + ' · 分析报告'
    art.type = '报告'
    let body =
      '分析范围\n' +
      (q.context || q.title) +
      '\n\n检查步骤\n' +
      q.nodes.map((n) => '· ' + n.title).join('\n') +
      '\n\n仍需确认\n未接入真实数据源，当前报告仅示范分析结构。'
    if (
      /华东/.test(scope) &&
      /退货|退单|退款/.test(scope) &&
      !/仅使用/.test(q.resourceMode || '') &&
      !/直营|指定门店|本月|上月/.test(scope)
    ) {
      const last = /上周/.test(q.title) && !/本周|对比/.test(q.title)
      body =
        (last
          ? '上周华东全门店的退货率为 4.2%，共 420 单。'
          : '本周华东全门店的退货率为 4.8%，较上周上升 0.6 个百分点。') +
        '\n\n按品类拆分\n' +
        (last ? '服饰 231 单，家居 105 单，其他 84 单。' : '服饰 264 单，家居 120 单，其他 96 单。') +
        '\n\n重点观察\n服饰占全部退货的 55%。示例工单 F-031 提到尺码偏小，F-042 提到商品尺寸与描述不符。建议优先检查尺码表，并分渠道核实。\n\n统计口径\n模拟经营台账 · 华东全部门店。退货单数除以当期有效订单数，两周有效订单数均为 10,000 单。' +
        (last ? '上周退货 420 单。' : '本周退货 480 单，上周退货 420 单。')
    }
    art.content = body
  }
  if (!t.seedWork && q.executor === 'platform' && !data.content && /服务|接口/.test(q.title)) {
    art.type = '接口文档'
    art.content =
      '交付版本 · v' +
      art.version +
      '（模拟）\n\nGET /preferences/favorites\n获取当前用户的收藏顺序。\n\nPUT /preferences/favorites\n保存排序后的 Bot 标识。重复保存覆盖当前用户的旧值。\n\n回归结论\n已验证写入与读取一致、取消后刷新不恢复、用户数据互不覆盖。\n\n未验证\n生产环境与外部客户端。'
  }
  t.artifacts.unshift(art)
  setStatus(q, '待复核')
  event(q, '已提交候选成果 v' + version + '，等待验证。', q.executor)
  if (!t.seedWork)
    announce(
      t,
      q,
      '已提交「' + art.title + '」v' + version + '，请查看本次变化和验收证据。',
      'verify',
      '查看本次提交',
    )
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
  if (q.status !== '执行中') return
  do {
    const ready = readySteps(q)
    if (!ready.length) break
    const allowed = ready.filter((n) => n.assignee && actorIds(t, q).includes(n.assignee))
    if (!allowed.length) {
      setStatus(q, '已阻塞', '请先在任务图中分配未认领或已停用的工作项。')
      event(q, q.issue)
      return
    }
    const cost = allowed.length * 3
    if (q.spent + cost > q.budget || t.spent + cost > t.budget) {
      setStatus(q, '已阻塞', '可用预算不足，请调整预算后继续。')
      event(q, q.issue)
      return
    }
    t.spent += cost
    q.spent += cost
    for (const n of allowed) {
      n.done = true
      n.output = '已完成' + n.title + '，记录已附本次交付。'
      event(q, n.title + ' · 完成', n.assignee)
      announce(t, q, '已完成「' + n.title + '」。', 'graph', '查看工作项', n.assignee)
      if (q.approved && q.grantId) {
        const grant = t.grants.find((g) => g.id === q.grantId && g.once && g.status === '已授权')
        if (grant) {
          grant.status = '已使用'
          q.approved = false
          q.grantId = ''
          q.request = ''
          q.lastApprovedOperation = grant.id
        }
      }
    }
  } while (all)
  if (q.policy?.hook === '阶段门禁')
    event(q, '模拟阶段门禁通过 · ' + q.nodes.filter((n) => n.done).length + ' 个节点已交接')
  setStatus(q, '执行中')
  syncWaiting(q)
  if (q.nodes.every((n) => n.done) && !submitFile(t, q.id)) {
    setStatus(q, '已阻塞', '可用预算不足，请调整预算后重新提交。')
    event(q, q.issue)
  }
}
export function workSeed(t) {
  const out = { tasks: [], artifacts: [], goals: [] }
  if (!['design', 'ops'].includes(t.id)) return out
  const x = { ...t, ...out, seedWork: true }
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
  if (base === 'w') {
    const q = createTask(x, {
      id: 'T-101',
      title: 'Bot 收藏功能',
      executor: 'sprint',
      owner: 'me',
      format: '代码变更',
      source: '研发小队 · 公共讨论',
      criteria: '支持收藏、取消和排序，刷新后保持状态。提供交互设计、代码变更与测试报告。',
      context: '交互定义 · 星标放在 Bot 名称右侧。键盘用户可通过 Tab 和 Enter 完成收藏。',
      env: '云端',
      spent: 6,
      sessionId: t.sessions.find((s) => s.target === 'sprint' && s.kind === 'public')?.id || '',
      ref: '工作台交互规范 · v2.4',
    })
    q.nodes[0].done = true
    q.nodes[0].output = '约定读取和保存用户收藏顺序，按用户隔离。'
    setStatus(q, '执行中')
    q.sources = [{ id: 'wiki01', title: '工作台交互规范', version: '2.4', why: '用于核对操作文案与错误提示' }]
    const s = ensureTaskConversation(t, q)
    s.messages[0].text = '给 Bot 加个收藏功能，常用的可以放在前面。'
    s.messages[1].text =
      '收藏接口已经定好。我来处理排序保存，开发工程师接入星标，测试工程师同步准备回归用例。三项完成后一起联调。'
    appendMessage(s, 'dev', '星标按钮已接入，下一步检查键盘聚焦和取消后的状态。')
    appendMessage(s, 'me', '刷新后要能保留收藏顺序。平台组有现成的服务吗？')
    appendMessage(
      s,
      'arch',
      '现有接口还需扩展。可以把「保存收藏顺序」委托给平台研发团队，界面开发和用例准备继续。',
      { taskPanel: 'graph', taskAction: '查看分工' },
    )
    const origin = t.sessions.find((s) => s.id === q.sessionId)
    s.messages.forEach((m, i) => (m.time = ['10:07', '10:10', '10:16', '10:18', '10:19'][i] || m.time))
    if (origin) appendMessage(origin, 'me', '', { taskLink: q.id, time: '10:07' })
  }
  return out
}

export const needsPlan = (q) =>
  q.planning === '先规划，确认后执行' ||
  (q.planning !== '直接执行，动态规划' && (q.auth >= 'A3' || /先规划|先确认方案|上线发布/.test(q.title)))
export function coordinator(t, q) {
  const room = t.rooms.find((r) => r.id === q.executor)
  return room
    ? [q.leader, room.leader, ...room.members].find((id) => t.bots.some((b) => b.id === id && active(b))) ||
        room.id
    : q.executor
}
export function ensureTaskConversation(t, q) {
  let s = t.sessions.find((s) => s.taskId === q.id)
  if (!s) {
    s = {
      ...makeSession(q.executor, q.owner, q.title),
      id: taskChatId(q),
      kind: 'task',
      taskId: q.id,
      strategy: q.strategy,
      mode: q.mode,
    }
    t.sessions.push(s)
    if (connectedTask(q)) return s
    appendMessage(s, q.owner, q.title)
    const plan = q.nodes.map((n) => person(t, n.assignee).name + '负责' + n.title).join('，')
    appendMessage(
      s,
      coordinator(t, q),
      q.status === '待开始' && !q.planPending
        ? '先在这里明确需求，确认后再分工执行。'
        : (q.planPending ? '这是待确认的分工建议。' : '任务已登记。') + plan + '。' + issueFor(q),
      { taskPanel: 'graph', taskAction: q.status === '待审批' ? '核对申请' : '查看任务图' },
    )
  }
  return s
}
export function announce(
  t,
  q,
  text,
  taskPanel = 'graph',
  taskAction = '查看进展',
  author = coordinator(t, q),
) {
  const s = ensureTaskConversation(t, q)
  appendMessage(s, author, text, { taskPanel, taskAction })
}
export function expireInvites(q) {
  if (q.invites?.length) {
    q.formerInvites = [...new Set([...(q.formerInvites || []), ...q.invites])]
    q.invites = []
  }
  for (const i of q.inviteInfo || []) if (!i.ended) i.ended = now()
}
export function handleTaskMessage(t, q, s, m) {
  const text = m.text.trim()
  const { user, admin, viewer } = getApp()
  if (viewer || !text || s.taskId !== q.id) return false
  const mayEdit = admin || q.owner === user.id
  const progress = /到哪|进度|进展|做到哪|到哪了|完成多少|什么状态|怎么样了|还要等|还差/.test(text)
  const changes =
    text.match(
      /(?:另外|还要|再加|再补|补充需求|新增|增加|改成|改为|顺便|还需要|顺带|需要加|追加)(.+)/,
    )?.[0] || (/刷新.{0,6}又出现/.test(text) ? text : '')
  const ctrl = /^(暂停|恢复|继续执行|开始执行|立即执行|确认计划|同意计划|停止执行|批准|授权)/.test(text)
  const help = /找.{0,12}专家|请.{0,10}帮忙|邀请.{1,10}(协助|加入)/.test(text)
  const split = /拆为子任务|拆成子任务|委托.{0,8}团队|交给平台/.test(text)
  const improve = /以后|下次|记住|别再/.test(text)
  if (!progress && !changes && !ctrl && !help && !split && !improve) return false
  if (connectedTask(q)) {
    if (changes && !terminal(q))
      commit(() => {
        q.changeProposal = { id: m.id, text: changes, by: user.id, time: now() }
      })
    if (!mayEdit || !ctrl) return !!changes
    if (/^(暂停|停止执行)$/.test(text) && q.status === '执行中') taskAction(q, 'pause')
    else if (/^(恢复|继续执行)$/.test(text) && q.status === '已暂停') taskAction(q, 'resume')
    else if (/^(开始执行|立即执行|确认计划|同意计划)$/.test(text) && q.status === '待开始') {
      if (needsPlan(q) && !q.planPending)
        commit(() => {
          q.planPending = true
        })
      else taskAction(q, 'start')
    } else return false
    return true
  }
  commit(() => {
    const answer = (msg, tab = 'graph', action = '查看任务图') => announce(t, q, msg, tab, action)
    if (progress) {
      const completed = q.nodes.filter((n) => n.done).length
      const next = readySteps(q)
        .map((n) => n.title)
        .join('、')
      answer(
        '当前' +
          (q.status === '待开始' ? '还没有派工' : q.status) +
          '，已完成 ' +
          completed +
          ' / ' +
          q.nodes.length +
          ' 项。' +
          (q.status === '执行中' && next ? '接下来处理' + next + '。' : issueFor(q)) +
          q.nodes
            .filter((n) => !n.done && waitingFor(q, n))
            .map((n) => n.title + '正在' + waitingFor(q, n) + '。')
            .join(''),
      )
    }
    if (improve) {
      if (!q.secret) q.improvementFeedback = { text, by: user.id, time: now(), messageId: m.id }
      return answer(
        '可以把这条反馈作为改进建议。先核对范围和证据，再决定是否试用。',
        'manage',
        '查看持续改进',
      )
    }
    if (split)
      return answer('请选择需要独立交付的工作项，确认接收方、摘要和验收条件后再派发。', 'graph', '查看工作项')
    if (help) return answer('可以临时邀请专家参与本次工作。请先核对共享资料和期限。', 'people', '查找专家')
    if (ctrl) {
      if (/^(批准|授权)/.test(text) || q.status === '待审批')
        return answer('请在授权卡中核对具体资源和操作范围，我会等有权限的人确认。', 'graph', '查看授权')
      if (!mayEdit) return answer('已记录你的建议，等待任务负责人处理。')
      if (!q.planPending && q.status === '待开始' && /^(开始|立即执行)/.test(text)) {
        q.planPending = needsPlan(q)
        launch(t, q)
        event(q, '从讨论进入' + (q.planPending ? '计划确认' : q.status))
        answer(q.planPending ? '计划已生成，确认后开始执行。' : '已结束讨论。当前状态为' + q.status + '。')
      } else if (q.status === '待开始' && q.planPending && /^(确认计划|同意计划)/.test(text)) {
        q.planPending = false
        launch(t, q)
        event(q, '确认执行计划')
        answer('已确认执行计划，当前状态为' + q.status + '。')
      } else if (/^(暂停|停止执行)/.test(text) && q.status === '执行中') {
        const part = q.nodes.find(
          (n) => !n.done && (text.includes(n.title) || (/前端/.test(text) && /界面|交互|前端/.test(n.title))),
        )
        if (part) {
          part.block = '已暂停'
          syncWaiting(q)
          event(q, '暂停工作项 · ' + part.title)
          answer('已暂停「' + part.title + '」，其他独立工作按原计划继续。')
        } else {
          q.paused = { status: q.status }
          setStatus(q, '已暂停')
          event(q, '从会话暂停任务')
          answer('已停止后续派工，保留现有结果。')
        }
      } else if (/^(继续执行|恢复)/.test(text) && ['已暂停', '等待中', '执行中'].includes(q.status)) {
        q.nodes.forEach((n) => {
          if (n.block === '已暂停') n.block = ''
        })
        if (q.waitReason && q.waitReason !== '工作项') return answer('还有条件没有满足。' + issueFor(q))
        launch(t, q)
        event(q, '重新检查恢复条件 · ' + q.status)
        answer('当前状态为' + q.status + '。' + issueFor(q))
      } else answer('当前状态为' + q.status + '。' + issueFor(q))
    }
    if (changes) {
      if (terminal(q))
        return answer('原交付记录会保留，可在任务管理里重新发起关联任务。', 'manage', '查看任务管理')
      q.changeProposal = { id: m.id, text: changes, by: user.id, time: now() }
      answer(
        '新增要求「' + changes + '」会影响实现和关联验证，其他已通过的工作可保留。尚未开工，额外耗时待确认。',
        'graph',
        '查看影响和确认',
      )
    }
  })
  return true
}
export function preparePackage(t, q, art) {
  const star = /收藏/.test(q.title)
  const ref = 'demo-' + art.id.slice(-6)
  art.type = '代码变更'
  art.title = q.title + ' · 代码变更'
  art.content =
    '提交 ' +
    ref +
    ' · 模拟补丁\n\n' +
    (star
      ? 'src/BotList.tsx\n+ <button aria-pressed={saved}>★</button>\n+ await preferences.save(order)\n\n使用用户偏好保存排序，取消后同步清理已保存的收藏记录。'
      : q.nodes.map((n) => n.title + ' · ' + (n.output || '已覆盖')).join('\n')) +
    '\n\n验收标准\n' +
    q.criteria
  const previous = t.artifacts.filter((a) => a.taskId === q.id)
  const rows = [
    [
      '设计说明',
      '设计稿',
      star
        ? '收藏星标靠近 Bot 名称。\n键盘 Tab 进入，Enter 和空格切换状态。\n取消后焦点返回原处。'
        : q.criteria,
    ],
    [
      '回归记录',
      '测试报告',
      '覆盖提交 ' +
        ref +
        '\n\n' +
        q.nodes.map((n) => '✓ ' + n.title).join('\n') +
        '\n\n基于本次模拟执行，外部系统未验证。',
    ],
  ]
  const copies = rows.map(([title, type, content]) => {
    const key = q.id + ':' + type
    const old = previous.find((a) => a.series === key)
    if (old && old.content === content && old.status !== '已撤回') return old
    const piece = {
      ...art,
      title: q.title + ' · ' + title,
      id: uid(),
      series: key,
      type,
      content,
      version: old ? parseInt(old.version) + 1 + '.0' : '1.0',
      evidence: [],
      records: [],
    }
    t.artifacts.unshift(piece)
    return piece
  })
  art.items = [art.id, ...copies.map((a) => a.id)]
  art.kept = copies.filter((a) => previous.includes(a)).map((a) => a.id)
}
export function updatePackage(t, art) {
  for (const id of art.items || []) {
    const piece = t.artifacts.find((a) => a.id === id)
    if (!piece || piece === art || piece.status === '已撤回') continue
    piece.status = art.status
    piece.evidence = art.evidence.map((e) => ({ ...e }))
    piece.review = art.review
    piece.accept = art.accept
    piece.reason = art.reason
    piece.records = [...art.records]
  }
}

export function usableTaskSource(asset) {
  return (
    !!asset &&
    asset.status === '已发布' &&
    asset.scope === '工作空间' &&
    ['知识', '经验'].includes(asset.type) &&
    (!asset.expiry || asset.expiry >= today())
  )
}
export function sourceSnapshot(t, s) {
  const asset = t.assets.find((a) => a.id === s.id && usableTaskSource(a))
  if (!asset) return null
  return (
    [asset, ...(asset.history || [])].find(
      (v) => v.version === s.version && v.status === '已发布' && (!v.expiry || v.expiry >= today()),
    ) || null
  )
}
