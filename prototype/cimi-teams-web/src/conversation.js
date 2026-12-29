import { uid, now, go, commit, person, makeSession, getApp, allowedSession, toast, openModal } from './store'
export const isLive = (x) => x?.status === '已启用'
export const privateKey = (s, u) => s.id + '-' + u.id
export const canRead = (t, s) => allowedSession(t, s) && !s.archived
export const isRoom = (t, key) => t.rooms.some((x) => x.id === key)
export const chatLink = (t, key) => (isRoom(t, key) ? 'room' : key === t.main ? 'main' : 'bot')
export const toSession = (t, s) => go(chatLink(t, s.target), s.target, s.kind === 'public' ? '' : s.id)
export function newSession(target) {
  const { t, user, viewer } = getApp()
  if (viewer || !isLive(person(t, target))) return toast('当前只能浏览历史记录')
  const topic = isRoom(t, target)
  if (topic && !person(t, target).members.includes(user.id)) return toast('仅 Team 成员可新建专题')
  const s = makeSession(target, user.id, topic ? '新专题' : '新对话')
  if (topic) s.kind = 'topic'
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
  const qa = s.messages.findLast((m) => m.author === 'qa' && /验收|完成标准/.test(m.text))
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
    context: chatSummary(s),
    strategy: isRoom(t, executor) ? s.strategy || person(t, executor).strategy : '直接执行',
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
    [/架构|选型/, 'arch'],
    [/开发|代码|重构/, 'dev'],
    [/测试|验证/, 'qa'],
    [/指标|分析|数据/, 'data'],
  ]
  return (
    t.bots.find((b) => isLive(b) && text.includes(b.name) && b.id !== t.main) ||
    t.bots.find((b) => b.id === matches.find(([rx]) => rx.test(text))?.[1] && isLive(b)) ||
    t.bots.find((b) => isLive(b) && b.id !== t.main) ||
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
  const author = room ? members.find((id) => t.bots.some((b) => b.id === id && isLive(b))) : s.target
  const send = (text, card, by = author) => ({ id: uid(), author: by || 'system', text, time: now(), card })
  const data = (type, text, extra = {}) => [send(text, { type, ...extra })]
  const explicit = t.bots.find((x) => isLive(x) && raw.includes('@' + x.name))
  if (s.taskId) {
    const task = t.tasks.find((q) => q.id === s.taskId && q.executor === s.target)
    if (!task || !allowedSession(t, s, msg.author)) return []
    const activeBots = members.filter((id) => t.bots.some((b) => b.id === id && isLive(b)))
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
    if (explicit && promptFor[speaker]) return [send(promptFor[speaker], null, speaker)]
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
  if (/^(收到|好的|谢谢|了解|记录一下|仅记录|无需回复)[！!。\s]*$/.test(raw))
    return [send('已记录，没有触发执行。', null, 'system')]
  if (room && !raw.includes('@') && /进度|进展|有哪些任务|任务状态|谁在做/.test(raw))
    return data('progress', '可以打开任务会话，查看分工和最新进度。')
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
    const available = t.bots.filter(isLive)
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
        strategy: dev ? 'Swarm 自治' : ids.length > 1 ? '专家圆桌' : '自由讨论',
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
    /委托|发起任务|派个任务|创建任务|请完成|自主完成|交给|启动协作|执行任务|按这个方案|安排.*完成/.test(raw)
  ) {
    const matched = t.rooms.find((r) => isLive(r) && r.members.includes(msg.author) && raw.includes(r.name))
    return data('task', '启动前请检查成功条件和资料范围。确认后我会保留这段讨论。', {
      title: raw.replace(/^(委托|发起任务|创建任务|执行任务|请|帮我)/, '').slice(0, 70),
      executor: room ? s.target : matched?.id || explicit?.id || (main ? bot.id : s.target),
    })
  }
  if (main && /进度|进展|待办|待处理|状态|审批|验收|协作动态/.test(raw))
    return data('progress', '以下任务按当前身份筛选。打开任务可以核对证据或处理申请。')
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
        '我可以帮你找专家、组建小队，或把讨论整理成可验收的任务。试试“帮我找数据库专家”，也可以直接告诉我期望的交付物。',
      ),
    ]
  let responders = room
    ? members.filter((k) => t.bots.some((b) => b.id === k && isLive(b)))
    : [explicit?.id || s.target]
  if (room && raw.includes('@')) responders = responders.filter((k) => raw.includes('@' + person(t, k).name))
  const rule = t.policies.find((p) => p.name === (s.strategy || target.strategy))
  const behavior = s.response || target.response || rule?.response
  if (room && !raw.includes('@') && behavior === '静默') responders = []
  if (!responders.length) return [send('已记录。当前没有需要回应的 Bot。', null, 'system')]
  const group =
    room &&
    !raw.includes('@') &&
    ['专家圆桌', '并行协作', 'Swarm 自治', '混合协作', '独立评审'].includes(
      rule?.kind || s.strategy || target.strategy,
    )
  const multi = group || (room && raw.includes('@')) || (room && behavior === '主动')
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
      : promptFor[key] ||
        '针对“' +
          raw.slice(0, 30) +
          '”，建议先选一份有代表性的样本，写下期望结果和判断标准，再用同一组条件检查交付。你希望先确认哪一部分？'
    return send(prefix + body, null, key)
  })
  if (group && people.length > 1)
    replies.push(
      send(
        '综合' +
          people.map((id) => person(t, id).name).join('、') +
          '的意见，建议先用小范围样本验证，再决定是否扩大。还需确认样本范围与验收负责人。',
        { type: 'task', title: '验证' + raw.slice(0, 28).replace(/[。？]$/, ''), executor: target.id },
        people.includes(target.leader) ? target.leader : people[0],
      ),
    )
  return replies
}

const pending = new Map()
export function respond(t, s, msg) {
  const token = uid()
  commit(() => {
    s.running = token
    s.runningMessage = msg.id
    s.stopped = null
  })
  const timer = setTimeout(() => {
    const { db } = getApp()
    if (!db.teams.includes(t) || !t.sessions.includes(s) || s.running !== token) return
    pending.delete(s.id)
    commit(() => {
      s.running = null
      s.messages.push(...reply(t, s, msg))
      s.updated = now()
    })
  }, 1050)
  pending.set(s.id, timer)
}
export function stop(s) {
  clearTimeout(pending.get(s.id))
  pending.delete(s.id)
  commit(() => {
    s.running = null
    s.stopped =
      s.runningMessage ||
      s.messages.findLast((x) => !x.card && x.author !== undefined && x.author !== 'system')?.id
  })
}
