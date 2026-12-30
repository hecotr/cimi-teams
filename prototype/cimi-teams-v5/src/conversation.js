import { live } from './live/api'
import { sendMessage, stopWaiting } from './live/messages'
import { uid, now, go, commit, person, makeSession, getApp, allowedSession, toast, openModal } from './store'
export const isLive = (x) => x?.status === '已启用'
export const privateKey = (s, u) => s.id + '-' + u.id
export const canRead = (t, s) => allowedSession(t, s) && !s.archived
export const isRoom = (t, key) => t.rooms.some((x) => x.id === key)
export const chatLink = (t, key) => (isRoom(t, key) ? 'room' : key === t.main ? 'main' : 'bot')
export const toSession = (t, s) => go(chatLink(t, s.target), s.target, s.kind === 'public' ? '' : s.id)
export const canJoin = (r, u) => r?.members?.includes(u) || r?.owner === u || r?.createdBy === u
export const botVisible = (b, u) => b.scope !== 'private' || b.createdBy === u
export function assistantSource(t, userId) {
  const key = t.assistantSources?.[userId] || t.main
  return t.bots.find((b) => b.id === key && isLive(b) && botVisible(b, userId))
}
export function fromHome(target, text, draft) {
  const sent = enqueueMessage(target, text, draft)
  if (!sent) return false
  toSession(sent.t, sent.s)
  return true
}
export function enqueueMessage(target, text, draft = {}, clientId = uid()) {
  const { t, user, viewer } = getApp()
  const receiver = person(t, target)
  const room = isRoom(t, target)
  const problem = (message) => {
    toast(message)
    return false
  }
  if (
    viewer ||
    (target === t.main && !assistantSource(t, user.id)) ||
    !isLive(receiver) ||
    (room ? !canJoin(receiver, user.id) : !botVisible(receiver, user.id))
  )
    return problem('当前无法联系这位接收者，请重新选择')
  if (!text?.trim() && !draft.files?.length) return problem('请先描述想做的事')
  const s = room
    ? t.sessions.find((x) => x.target === target && x.kind === 'public' && canRead(t, x))
    : makeSession(target, user.id, text.trim().slice(0, 32) || '附件')
  if (!s || s.running) return problem('当前会话暂不可用，请稍后重试')
  const msg = {
    id: clientId,
    author: user.id,
    time: now(),
    text: text.trim() || '请查看附件',
    files: draft.files || [],
    refs: draft.refs || [],
  }
  commit(() => {
    ensureSession(t, s)
    s.messages.push(msg)
    s.updated = msg.time
  })
  respond(t, s, msg)
  return { t, s, msg }
}
export function newSession(target) {
  const { t, user, viewer } = getApp()
  if (viewer || !isLive(person(t, target))) return toast('当前只能浏览历史记录')
  if (isRoom(t, target)) {
    const s = t.sessions.find((x) => x.target === target && x.kind === 'public' && canRead(t, x))
    if (s) taskFrom(t, s, { status: '待开始', title: '', context: '' })
    return
  }
  const s = makeSession(target, user.id)
  commit(() => t.sessions.unshift(s))
  toSession(t, s)
}
export function ensureSession(t, s) {
  const i = t.sessions.indexOf(s)
  if (i >= 0) t.sessions.splice(i, 1)
  t.sessions.unshift(s)
}
export const chatSummary = (s) =>
  s.messages.findLast((x) => x.author !== 'system' && x.text && (!x.card || x.text.startsWith('综合')))
    ?.text || ''
export function taskFrom(t, s, extra = {}) {
  const room = isRoom(t, s.target)
  const executor = extra.executor || s.target
  const qa =
    executor === s.target &&
    (!room || !s.messages.some((m) => m.author === getApp().user.id && m.text)) &&
    s.messages.findLast((m) => m.author === 'qa' && /验收|完成标准/.test(m.text))
  const subject =
    s.kind === 'public'
      ? s.messages.findLast((m) => m.author === getApp().user.id && m.text && !m.text.startsWith('@'))
          ?.text || s.topic
      : s.title
  const criteria = qa ? qa.text.replace(/^建议验收包含/, '覆盖') : null
  openModal('task', {
    title: s.messages.length ? (subject || '').slice(0, 70) : '',
    executor,
    source: room ? person(t, s.target).name : s.target === t.main ? 'Main Bot' : '独立对话',
    sessionId: s.id,
    context: executor === s.target ? chatSummary(s) : '',
    strategy: isRoom(t, executor)
      ? (s.target === executor && s.strategy) || person(t, executor).strategy || '自动选择'
      : '自动选择',
    mode: s.mode,
    ref: s.ref || '',
    ...(criteria ? { criteria } : {}),
    ...extra,
    onCreated: (task) => {
      if (!t.sessions.includes(s))
        commit(() => {
          s.title = task.title
          ensureSession(t, s)
        })
      extra.onCreated?.(task)
    },
  })
}
const promptFor = {
  pm: '把首次使用拆成三个可观察的动作。先记录用户从哪里进入，再看能否独立完成第一步，最后核对交付是否符合预期。建议把中途退出也计入样本。',
  ux: '先给用户一个可直接编辑的示例，把选择成员放到第二步。用五次独立试用观察停顿位置，尤其留意用户是否能找到返回和撤销。',
  arch: '保留原有入口，新流程读取独立的状态记录。先验证两条流程能否共用同一份数据，再逐步切换，出现异常时可以回到旧版本。',
  dev: '我建议先在隔离环境跑通主路径，再补失败和重试用例。旧接口保留到回归完成，避免影响现有客户端。',
  qa: '我会分别验证正常完成、中途取消和恢复三条路径。每条记录输入、预期结果与实际结果，失败项需要附复现步骤。',
  safe: '先列出本次需要读取的字段，把个人标识从共享摘要中移除。额外数据逐项申请，交付前复核可见范围。',
  data: '先以去重用户数为分母，按首次进入日期分组。分别报告完成率和中位耗时，再检查新老用户的差异，避免平均值掩盖个别群体。',
  dbot: '优先确认峰值写入、查询方式和一致性要求。多表关联与事务较多时，建议先用 PostgreSQL 做样本验证，记录典型查询的耗时，再评估是否需要额外的分析库。',
}
function exampleAnswer(raw, key, target) {
  if (/退货|退单|退款/.test(raw)) {
    if (/华东/.test(raw)) {
      const period = /上月/.test(raw) ? '上月' : /上周/.test(raw) ? '上周' : '本周'
      const sample =
        period === '上月'
          ? '1,600 单退货 ÷ 40,000 单有效订单，退货率为 4.0%'
          : period === '上周'
            ? '420 单退货 ÷ 10,000 单有效订单，退货率为 4.2%'
            : '480 单退货 ÷ 10,000 单有效订单，退货率为 4.8%，较上周上升 0.6 个百分点'
      return (
        period +
        '华东全部门店共 ' +
        sample +
        '。退货主要集中在服饰类目，常见原因是尺码不合适。\n\n来源为模拟经营台账 · 华东全部门店 · ' +
        period +
        '。可以继续按渠道或品类拆分。'
      )
    }
    return '可以按地区、渠道、品类和退货原因拆分。请指定要看的时间和区域，或引用已获准的退货明细。'
  }
  if (/收藏|星标|偏好服务/.test(raw)) {
    if (/接口|偏好服务/.test(raw))
      return '读取偏好可以复用现有服务，保存排序还需要增加接口。建议先约定按用户和工作空间保存的字段，再与平台组联调。'
    if (/键盘|无障碍/.test(raw))
      return '用 Tab 定位星标，按 Enter 或空格切换收藏状态。取消后焦点应留在原处，屏幕阅读器应能读出新状态。'
    if (/跨工作空间|共享/.test(raw))
      return '建议收藏仅在当前工作空间内生效。跨空间可以保留使用偏好，Bot 列表仍要按当前权限过滤。'
    return '建议在 Bot 名称旁放星标，点击即可收藏或取消。收藏列表支持拖动排序，刷新后保留顺序。需要覆盖重复点击、键盘操作和跨设备同步。'
  }
  if (/本地|Cimi Code/i.test(raw))
    return '先确认连接的设备、项目目录和允许的操作，再选择本地 Bot。当前没有读取或修改本地文件。'
  if (/日报|周报|月报|报表/.test(raw))
    return '建议先写结论和环比变化，再按区域或渠道列出异常，最后附上统计周期、数据来源及待确认事项。'
  if (/你好|在吗|怎么用|擅长什么|可以做什么|介绍一下/.test(raw))
    return '你好，我可以协助' + target.job + '。可以先问一个具体问题，或告诉我希望交付的结果。'
  if (/数据库|索引|首次|引导|调研|测试|设计|评审|方案|安全|指标/.test(raw)) return promptFor[key]
  return '关于「' + raw.slice(0, 36) + '」，你希望先了解哪些细节？可以在这里继续讨论，目标明确后再创建任务。'
}
export const examples = [
  ['找一位专家', '我想评估数据库选型，帮我找一位专家'],
  ['创建专业 Bot', '创建一个负责竞品研究的 Bot'],
  ['组建小队', '帮我组建一个产品评审专家团，邀请产品、体验和架构成员'],
  ['委托任务', '委托用户研究组整理本周产品反馈，交付一份分析报告'],
  ['查看进展', '汇总一下我当前的协作进展'],
]
function recommend(t, text) {
  const matches = [
    [/数据库|SQL|索引/i, 'dbot'],
    [/安全|隐私/, 'safe'],
    [/体验|设计|交互|界面/, 'ux'],
    [/架构|选型|接口|偏好服务/, 'arch'],
    [/开发|代码|重构|收藏|前端|后端/, 'dev'],
    [/测试|验证/, 'qa'],
    [/指标|分析|数据|经营|报表|退货|销量|周报|归因/, 'data'],
  ]
  return (
    t.bots.find(
      (b) => botVisible(b, getApp().user.id) && isLive(b) && text.includes(b.name) && b.id !== t.main,
    ) ||
    t.bots.find(
      (b) =>
        botVisible(b, getApp().user.id) && b.id === matches.find(([rx]) => rx.test(text))?.[1] && isLive(b),
    ) ||
    t.bots.find((b) => botVisible(b, getApp().user.id) && isLive(b) && b.id !== t.main) ||
    person(t, t.main)
  )
}
export function reply(t, s, msg) {
  const raw = msg.text.trim(),
    target = person(t, s.target),
    bot = recommend(t, raw)
  const main = s.target === t.main,
    room = isRoom(t, s.target),
    members = [...new Set([...(target.members || []), ...s.guests])]
  const assistant = main && assistantSource(t, msg.author)
  const author = room
    ? [target.leader, ...members].find(
        (id) => members.includes(id) && t.bots.some((b) => b.id === id && isLive(b)),
      ) || target.id
    : s.target
  const send = (text, card, by = author) => ({ id: uid(), author: by || 'system', text, time: now(), card })
  const data = (type, text, extra = {}) => [send(text, { type, ...extra })]
  const explicit = [...t.bots, ...(t.tempBots || [])].find(
    (x) => isLive(x) && botVisible(x, msg.author) && raw.includes('@' + x.name),
  )
  if (!s.taskId && /^(收到|好的|谢谢|了解|记录一下|仅记录|无需回复)[！!。\s]*$/.test(raw)) return []
  const scopedTask = t.tasks.find(
    (q) =>
      q.title &&
      raw.includes(q.title) &&
      !q.archived &&
      q.status !== '草稿' &&
      (!room ? main || q.executor === s.target : q.executor === s.target && !q.secret) &&
      (!q.secret || q.owner === msg.author || q.allowed?.includes(msg.author)),
  )
  const invitedTeam =
    room &&
    (target.partnerIds || []).map((id) => person(t, id)).find((r) => isLive(r) && raw.includes('@' + r.name))
  if (invitedTeam)
    return data('consult', '请确认要发给对方的问题。对方看不到本群其他消息、附件和资源。', {
      executor: invitedTeam.id,
      question: raw.replace('@' + invitedTeam.name, '').trim(),
      requester: msg.author,
    })
  if (!s.taskId && scopedTask && /补充|还要|增加|加上|调整|改成|追加/.test(raw)) {
    return data('append', '找到正在跟进的任务。确认后只会把下面的补充发到这个任务会话。', {
      taskId: scopedTask.id,
      question: raw,
      requester: msg.author,
    })
  }
  if (
    !s.taskId &&
    room &&
    !raw.includes('@') &&
    /进度|进展|有哪些任务|任务状态|谁在做|任务情况|工作情况|完成了|卡在哪/.test(raw)
  )
    return data('progress', '这些是当前可见的任务，点开可以继续讨论。', { taskId: scopedTask?.id })
  if (!s.taskId && /^(?:请)?记住[，,：:\s]*/.test(raw) && raw.length > 3)
    return data(
      'memory',
      room
        ? '可以把这条经验留给本团队。维护者确认后供后续任务参考。'
        : '确认后，这条偏好只用于你和我在当前工作空间的私聊。',
      { question: raw.replace(/^(?:请)?记住[，,：:\s]*/, ''), requester: msg.author },
    )
  if (s.taskId) {
    const task = t.tasks.find((q) => q.id === s.taskId && q.executor === s.target)
    if (!task || !allowedSession(t, s, msg.author)) return []
    const activeBots = (room ? [...members, ...(task.invites || [])] : [s.target]).filter((id) =>
      isLive(person(t, id)),
    )
    const speaker = explicit
      ? activeBots.includes(explicit.id) && explicit.id
      : activeBots.includes(target.leader)
        ? target.leader
        : activeBots[0]
    if (!speaker || (raw.includes('@') && !explicit)) return []
    if (/进度|进展|状态|到哪|谁在|完成了|卡在/.test(raw)) {
      const done = task.nodes.filter((n) => n.done).length
      const next = task.nodes.filter(
        (n) => !n.done && n.deps.every((id) => task.nodes.some((p) => p.id === id && p.done)),
      )
      const detail =
        task.issue ||
        (task.status === '执行中' && next.length
          ? '当前分工为' +
            next
              .map((n) => (n.assignee ? person(t, n.assignee).name : '待认领') + ' · ' + n.title)
              .join('、') +
            '。'
          : task.status === '待开始'
            ? '还在讨论，确认执行后会按协作策略分工。'
            : '可以打开任务详情查看最新记录。')
      return [
        send(
          '「' +
            task.title +
            '」' +
            task.status +
            '，已完成 ' +
            done +
            ' / ' +
            task.nodes.length +
            ' 项。' +
            detail,
          null,
          speaker,
        ),
      ]
    }
    if (explicit || /收藏|星标|退货|退款|偏好服务/.test(raw))
      return [send(exampleAnswer(raw, speaker, person(t, speaker)), null, speaker)]
    return [
      send(
        '已记录在「' +
          task.title +
          '」的任务会话中。' +
          (task.status === '待开始'
            ? '开始执行前，可以继续补充目标和验收条件。'
            : '如需变更目标或分工，请在任务详情中确认调整。'),
        null,
        speaker,
      ),
    ]
  }
  if (!room && !main && explicit && explicit.id !== s.target)
    return data('expert', '可以另开一段与' + explicit.name + '的对话。这段私聊不会自动转交。', {
      executor: explicit.id,
    })
  if (main && /自动化|每天|每周|每月|定时|工作日/.test(raw))
    return data('routine', '我整理了一条触发规则。启用前请核对执行身份和时区。', {
      title: raw,
      executor: bot.id,
    })
  if (
    main &&
    /(组建|创建|新建|组织|组个|召集|建个|成立).*(小队|专家团|teams?|room|团队|组)|组建小队/i.test(raw)
  ) {
    const dev = /开发|代码|工程|研发/.test(raw)
    const wantsResearch = /用户研究|调研|顾客|访谈|客户研究/.test(raw)
    const defaults = dev ? ['arch', 'dev', 'qa'] : wantsResearch ? ['ux', 'data', 'pm'] : ['pm', 'ux', 'arch']
    const available = t.bots.filter((b) => isLive(b) && botVisible(b, msg.author) && b.id !== t.main)
    const named = available
      .filter((b) => raw.includes(b.name) || (wantsResearch && /顾客|研究|调研/.test(b.name)))
      .map((b) => b.id)
    const ids = [
      ...new Set(
        [...named, ...defaults, ...available.filter((b) => b.id !== t.main).map((b) => b.id)].filter((id) =>
          available.some((b) => id === b.id),
        ),
      ),
    ].slice(0, Math.max(named.length, 3))
    if (!ids.length && available.length) ids.push(available[0].id)
    const requested = raw.match(
      /(?:组建|创建|新建|组织|组个|召集|建个|成立)(?:一个|一支|个|一组|一支由|由)?([^，。、“”「」\s]{1,16}?(?:专家团|小队|团队|小组))/,
    )?.[1]
    const group =
      raw.match(/(?:名叫|叫做|名为|叫)[“「]?([^，。、“”」\s]+)/)?.[1] ||
      requested ||
      (dev ? '工程交付组' : wantsResearch ? '顾客调研专家团' : '产品评审小队')
    return data(
      'room',
      ids.length < 2
        ? '已选择当前可用的专业成员。你可以在预览前补充真人或 Bot。'
        : '建议先让各位成员独立提出意见，再由协调者汇总分歧。可以在创建前调整人员。',
      {
        name: group,
        job: raw,
        members: ids,
        strategy: dev ? 'Swarm 自主协作' : ids.length > 1 ? '专家圆桌' : '自动选择',
      },
    )
  }
  if (
    main &&
    /(创建|新建|新增|建个|做个|造个|构建|增加|添加|设计).*(bot|助手|专家|智能体|机器人)/i.test(raw)
  ) {
    const name =
      raw.match(/(?:名叫|叫做|名为|叫)[“「]?([^，。、“”」\s]+)/)?.[1] ||
      raw
        .replace(/.*?(创建|新建|新增|构建|增加|添加|设计|建个|做个|造个)(一个|一位|个)?(负责)?/, '')
        .replace(/(的)?\s*(bot|机器人|智能体|助手).*$/i, '')
        .trim()
        .slice(0, 12) ||
      '专业'
    return data('bot', '根据职责整理了一个只读草稿，工具与额外资源需要单独授权。', {
      name: name.endsWith('专家') || name.endsWith('助手') ? name : name + '助手',
      job: raw,
      skills: ['资料检索', '摘要整理'],
    })
  }
  if (
    main &&
    !explicit &&
    !/进度|进展|在哪|状态|找.*专家|委托|发起任务|创建任务|直接执行|有哪些任务/.test(raw)
  ) {
    const selected =
      t.rooms.find((r) => isLive(r) && canJoin(r, msg.author) && raw.includes(r.name)) ||
      t.rooms.find(
        (r) =>
          isLive(r) &&
          canJoin(r, msg.author) &&
          r.id ===
            (/退货|华东|经营分析|销售额/.test(raw)
              ? 'sales'
              : /研发|开发.*功能|实现.*功能/.test(raw)
                ? 'sprint'
                : ''),
      )
    if (selected)
      return data('handoff', '建议交给' + selected.name + '。你可以先修改要公开讨论的内容。', {
        executor: selected.id,
        question: raw,
        requester: msg.author,
        files: msg.files || [],
        refs: msg.refs || [],
      })
  }
  if (
    !/[？?]$/.test(raw) &&
    /给我.*(?:报告|文档|表格|方案|总结|图表|清单)|整理.*(?:报告|文档|方案|清单)|按品类.*原因.*报告|生成.*报告|委托|发起任务|派个任务|创建任务|请完成|自主完成|交给|启动协作|执行任务|按这个方案|安排.*完成|帮我(?:们)?.*(?:做|写|完成|整理|分析|创建|生成|实现|开发|搭建|准备)|实现.*功能|开发.*功能|给.*加.*收藏|做出来|交付一份|生成一份/.test(
      raw,
    )
  ) {
    const matched = t.rooms.find((r) => isLive(r) && canJoin(r, msg.author) && raw.includes(r.name))
    const previous = s.messages.slice(0, s.messages.indexOf(msg)).findLast((m) => m.author === msg.author)
    const addRegion =
      /报告|品类|归因/.test(raw) && !/华东|退货/.test(raw) && /华东.*退货/.test(previous?.text)
    const title = addRegion
      ? (previous.text.match(/上周|本周|上月/) || [''])[0] + '华东退货分析 · ' + raw
      : raw
    return data('task', '我已整理好任务草稿。确认后会创建一个独立会话。', {
      requester: msg.author,
      title: title.replace(/^(委托|发起任务|创建任务|执行任务|请|帮我)/, '').slice(0, 70),
      executor: room ? s.target : matched?.id || explicit?.id || (main ? bot.id : s.target),
    })
  }
  if (!room && /进度|进展|待办|待处理|状态|审批|协作动态/.test(raw))
    return data('progress', '以下是你有权查看的进展。打开对应任务继续处理。', { taskId: scopedTask?.id })
  if (
    main &&
    !explicit &&
    bot.id !== t.main &&
    /找|推荐|专家|数据库|架构|选型|设计师|擅长|谁能|分析师/.test(raw)
  )
    return data(
      'expert',
      '推荐' +
        bot.name +
        '。' +
        (bot.id === 'dbot'
          ? '这位专家能帮你比较事务一致性、查询性能和迁移成本。'
          : '这位专家负责' + bot.job + '。'),
      { executor: bot.id },
    )
  if (main && !explicit && /你好|可以做什么|帮助|怎么用|有什么功能/.test(raw))
    return [
      send(
        (assistant && assistant.id !== t.main
          ? '我使用「' + assistant.name + '」的定义，擅长' + assistant.job + '。'
          : '') +
          '我可以帮你找专家、组建小队，或把讨论整理成可验收的任务。试试“帮我找数据库专家”，也可以直接告诉我期望的交付物。',
      ),
    ]
  if (main && explicit && explicit.id !== s.target)
    return data('expert', '可以把问题发送给' + explicit.name + '，仅带入你确认的内容。', {
      executor: explicit.id,
    })
  if (
    main &&
    bot.id !== s.target &&
    !explicit &&
    /华东|退货|周报|销售|经营|处理|整理|分析|准备|帮我|撰写|优化/.test(raw)
  )
    return data('expert', '建议让' + bot.name + '来处理。发送前可以修改共享内容。', { executor: bot.id })
  if (/来源|依据|口径|怎么算/.test(raw) && s.messages.slice(-5).some((m) => /华东.*退货/.test(m.text)))
    return [
      send(
        '来自「模拟经营台账 · 华东全部门店」。以所选周期内的退货订单数除以有效订单数，剔除取消订单。当前是演示数据，未连接真实业务系统。',
      ),
    ]
  let responders = room
    ? members.filter((k) => t.bots.some((b) => b.id === k && isLive(b)))
    : [explicit?.id || s.target]
  if (room && raw.includes('@')) responders = responders.filter((k) => raw.includes('@' + person(t, k).name))
  const rule = t.policies.find((p) => p.name === (s.strategy || target.strategy))
  const behavior = s.response || target.response || rule?.response
  if (room && !raw.includes('@') && behavior === '静默') responders = []
  if (!responders.length) return []
  const group =
    room &&
    !raw.includes('@') &&
    (s.strategy || target.strategy) === '专家圆桌' &&
    /讨论|分别|各自|评审|对比|大家|怎么看/.test(raw)
  if (room && !group && !raw.includes('@')) {
    const selected = [/退货|经营|指标|销售/.test(raw) ? 'data' : '', bot.id, target.leader].find((id) =>
      responders.includes(id),
    )
    if (selected) responders = [selected]
  }
  const multi = group || (room && raw.includes('@'))
  const people = multi ? responders.slice(0, 4) : responders.slice(0, 1)
  const replies = people.map((key, i) => {
    let prefix = i
      ? ''
      : msg.files?.length
        ? '已附上「' + msg.files[0].name + '」的本地引用。模拟回复未解析文件正文。\n'
        : msg.refs?.length
          ? '参考「' + msg.refs.join('、') + '」的授权范围。\n'
          : ''
    const calc = raw.match(/^\s*(\d+)\s*([+*×-])\s*(\d+)[？?]?$/)
    const body = calc
      ? String(
          calc[2] === '+' ? +calc[1] + +calc[3] : calc[2] === '-' ? calc[1] - calc[3] : calc[1] * calc[3],
        )
      : exampleAnswer(raw, assistant?.id || key, assistant || person(t, key)) ||
        '针对“' +
          raw.slice(0, 30) +
          '”，建议先选一份有代表性的样本，写下期望结果和判断标准，再用同一组条件检查交付。你希望先确认哪一部分？'
    const saved = !room && s.userId === msg.author && target.personalMemory?.[msg.author]
    const day = new Date().toLocaleDateString('sv-SE')
    const recent =
      room &&
      target.memories?.find(
        (a) =>
          (!a.expiry || a.expiry >= day) &&
          ['产品', '周报', '统计', '交付', '排版', '前端', '需求', '代码', '接口', '报告', '退货'].some(
            (k) => raw.includes(k) && a.text.includes(k),
          ),
      )
    const memory =
      saved?.enabled && saved.items?.length
        ? '已参考你的偏好「' + saved.items.at(-1) + '」。\n'
        : recent
          ? '已参考团队经验「' + recent.text + '」。\n'
          : ''
    return send(prefix + memory + body, null, key)
  })
  if (group && people.length > 1)
    replies.push(
      send(
        '综合' +
          people.map((id) => person(t, id).name).join('、') +
          '的意见，建议先用小范围样本验证，再决定是否扩大。还需确认样本范围与验收负责人。',
        null,
        people.includes(target.leader) ? target.leader : people[0],
      ),
    )
  return replies
}

const pending = new Map()
export function respond(t, s, msg) {
  if (live && !t.tasks.some((q) => q.id === s.taskId && q.sample)) return sendMessage(t, s, msg)
  const token = uid()
  commit(() => {
    s.running = token
    s.runningMessage = msg.id
    s.stopped = null
  })
  const timer = setTimeout(() => {
    const { db } = getApp()
    pending.delete(s.id)
    if (!db.teams.includes(t) || !t.sessions.includes(s) || s.running !== token) return
    if (
      !allowedSession(t, s, msg.author) ||
      !isLive(person(t, s.target)) ||
      (s.target === t.main && !s.taskId && !assistantSource(t, msg.author))
    )
      return commit(() => {
        s.running = null
      })
    commit(() => {
      s.running = null
      s.messages.push(...reply(t, s, msg))
      s.updated = now()
    })
  }, 1050)
  pending.set(s.id, timer)
}
export function stop(s) {
  if (live) stopWaiting(s)
  clearTimeout(pending.get(s.id))
  pending.delete(s.id)
  commit(() => {
    s.running = null
    s.stopped =
      s.runningMessage ||
      s.messages.findLast((x) => !x.card && x.author !== undefined && x.author !== 'system')?.id
  })
}
