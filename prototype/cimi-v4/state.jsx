import React, { useState as use, useEffect, useRef, useId } from 'react'
import { createRoot } from 'react-dom/client'
import * as Menu from '@radix-ui/react-dropdown-menu'
import {
  Search,
  PanelLeft,
  PanelRight,
  ChevronRight,
  ChevronDown,
  ChevronLeft,
  ChevronsUpDown,
  ChevronUp,
  ArrowUp,
  ArrowRight,
  ArrowLeft,
  Plus,
  Minus,
  Check,
  CheckCheck,
  X,
  Ellipsis,
  EllipsisVertical,
  AtSign,
  Paperclip,
  History,
  Clock3,
  Settings2,
  Settings,
  Bell,
  HelpCircle,
  MessageCircle,
  MessagesSquare,
  MessageSquare,
  SquarePen,
  PenLine,
  Send,
  Globe,
  UsersRound,
  UserRound,
  UserRoundPlus,
  LayoutDashboard,
  PanelsTopLeft,
  Folder,
  FolderOpen,
  FolderClosed,
  FileText,
  File,
  Files,
  FileCheck2,
  FileCode2,
  NotebookText,
  BookOpen,
  BookOpenCheck,
  BrainCircuit,
  Bot,
  Boxes,
  Box,
  Sparkles,
  WandSparkles,
  GraduationCap,
  ClipboardList,
  SquareCheckBig,
  ClipboardCheck,
  ListTodo,
  CalendarClock,
  CalendarDays,
  CalendarCheck,
  TimerReset,
  Inbox,
  Layers,
  Layers3,
  PackageOpen,
  Package,
  Shapes,
  ChartNoAxesCombined,
  ChartColumn,
  ChartPie,
  Waypoints,
  Workflow,
  GitBranch,
  GitMerge,
  GitFork,
  Network,
  Database,
  Server,
  Cpu,
  Smartphone,
  Cloud,
  Monitor,
  Terminal,
  Code2,
  CodeXml,
  ShieldCheck,
  ShieldAlert,
  Shield,
  KeyRound,
  LockKeyhole,
  LockOpen,
  Eye,
  EyeOff,
  ScanEye,
  ScanText,
  Palette,
  PenTool,
  Lightbulb,
  LayoutGrid,
  LayoutList,
  Columns3,
  ListFilter,
  SlidersHorizontal,
  RefreshCw,
  Repeat2,
  CirclePlay,
  Play,
  Pause,
  Square,
  StopCircle,
  RotateCcw,
  Undo2,
  Redo2,
  ArrowUpRight,
  ExternalLink,
  Download,
  Upload,
  SquareArrowOutUpRight,
  ZoomIn,
  Hash,
  Star,
  StarOff,
  Bookmark,
  Flag,
  Archive,
  Copy,
  Trash2,
  CircleCheck,
  CircleCheckBig,
  CircleDashed,
  CircleDot,
  CircleAlert,
  AlertTriangle,
  Loader2,
  Info,
  ArrowDown,
  ArrowLeftRight,
  Link2,
  Share2,
  CornerUpRight,
  Quote,
  Command,
  TrendingUp,
  Target,
  Compass,
  Building2,
  Blocks,
  FlaskConical,
  GraduationCap as School,
  Activity,
  BadgeCheck,
  Route,
  BookMarked,
  SendHorizontal,
  Table2,
  Tag,
  PanelLeftClose,
  CircleHelp,
  Zap,
  MousePointer2,
  Menu as MenuIcon,
  PanelRightClose,
  MoreHorizontal,
  FilePlus2,
  SquareStack,
  Milestone,
  MessageSquarePlus,
  Undo,
  UserCheck,
  CalendarRange,
  Expand,
  Minimize2,
  BriefcaseBusiness,
  ScanFace,
  ThumbsUp,
  Pin,
  TextQuote,
  Newspaper,
  AppWindow,
  ArrowDownToLine,
  PanelsTopLeft as WindowIcon,
} from 'lucide-react'
const KEY = 'cimi.teams.v4.demo.20261226',
  uid = () => Math.random().toString(36).slice(2, 10),
  copy = structuredClone
const now = () =>
    new Date().toLocaleTimeString('zh-CN', { hour: '2-digit', minute: '2-digit', hour12: false }),
  day = (n) => {
    let d = new Date()
    d.setDate(d.getDate() + n)
    return [d.getFullYear(), d.getMonth() + 1, d.getDate()].map((x) => String(x).padStart(2, '0')).join('-')
  }
const humans = {
  lin: ['林越', '产品负责人', 1],
  zhou: ['周岚', '产品经理', 0],
  chen: ['陈宇', '组织管理员', 2],
  wu: ['吴越', '开发工程师', 4],
  guest: ['白露', '访客', 5],
}
const modes = ['协作', '自治', '咨询', '评审'],
  strategies = [
    '单人执行',
    '自由讨论',
    '专家圆桌',
    'Leader 协调',
    '并行协作',
    '阶段协作',
    '独立评审',
    'Swarm 自治',
    '混合协作',
  ]
const policyDetails = [
  '适合有明确答案的单项工作，由一位专业成员处理。',
  '成员自由交流，可只在被提及时参与。',
  '分别提出意见，交叉核对后再总结。',
  '由协调人拆解任务、组织分工与汇总。',
  '多个分支同时推进，汇总前须全部通过。',
  '按阶段推进，等待前置结果和放行条件。',
  '独立成员检查证据，标记问题并要求修订。',
  '小队根据目标自主分解、执行、验证与汇总。',
  '先圆桌对齐目标，再并行执行、独立评审。',
]
const levels = ['A0 仅建议', 'A1 只读', 'A2 隔离执行', 'A3 业务提交', 'A4 专项批准']
const envs = ['云端', '本地', '混合'],
  faces = ['blue', 'orange', 'purple', 'mint', 'rose', 'slate', 'teal', 'sky', 'indigo']
const botPresets = [
  ['main', 'Main Bot', '协调团队、推荐专家和跟踪进度', 'blue'],
  ['pm', '产品专家', '产品规划、需求分析与优先级', 'orange'],
  ['arch', '架构专家', '系统边界、接口与架构评审', 'purple'],
  ['ux', '体验设计师', '交互设计、流程与可用性', 'rose'],
  ['data', '数据分析师', '指标核对与经营分析', 'mint'],
  ['db', '数据库专家', '数据库选型、索引与数据治理', 'slate'],
  ['code', '开发工程师', '实现功能、重构与构建', 'sky'],
  ['test', '测试专家', '独立测试与交付验证', 'teal'],
  ['safe', '安全专家', '访问边界与脱敏评审', 'indigo'],
  ['echo', '内容编辑', '文档整理和报告写作', 'orange'],
]
const roomPresets = [
  ['studio', '产品设计专家团', '讨论需求、体验和设计取舍', ['pm', 'arch', 'ux', 'lin', 'zhou'], 2, 'pm'],
  ['dev', '软件开发小队', '从需求澄清到代码交付', ['arch', 'code', 'test', 'lin', 'wu'], 7, 'arch'],
  ['ops', '增长分析小组', '汇总客户反馈并分析变化', ['data', 'pm', 'echo', 'lin'], 4, 'data'],
  ['secure', '安全评审组', '受限资料的访问评审', ['safe', 'arch', 'lin'], 6, 'safe'],
]
const catalog = [
  ['反馈分类规范', '知识', '依据用户意图归类，合并同一工单的重复反馈。保留原始渠道和时间范围。'],
  ['产品设计准则', '指令', '关键操作可撤销。任务失败要说明原因，并提供恢复路径。'],
  ['需求完整性检查', 'Skill', '核对目标、验收条件、异常流程与证据来源。'],
  ['回归验证', '验证 Skill', '检查正常路径、异常恢复和受限角色的访问范围。'],
  ['代码仓库', '工具', '仓库 cimi/console，在隔离分支读取和验证代码。'],
  ['十二月用户访谈.md', '文件', '用户希望一眼看到谁在处理任务、何时需要确认，以及最终交付了什么。'],
  ['验收前核对误差范围', '记忆', '分析报告标注统计口径和样本范围，避免将相关性当作原因。'],
]
const roles = ['Owner', '管理员', '成员', '复核人', '观察者']
function makeTeam(name, secondary = false, blank = false) {
  const team = {
    id: secondary ? 'growth' : 'product',
    name,
    desc: secondary ? '运营策略与数据洞察' : '产品、设计与工程协作',
    main: secondary || blank ? '' : 'main',
    state: '已启用',
    members: blank
      ? { lin: 'Owner' }
      : { lin: 'Owner', zhou: '复核人', chen: '管理员', wu: '成员', guest: '观察者' },
    budget: 60000,
    concurrency: 4,
    rule: '共享前明确范围，重要交付需独立复核。',
    access: levels[1],
    bots: [],
    rooms: [],
    sessions: [],
    tasks: [],
    assets: [],
    files: [],
    arts: [],
    items: [],
    runs: [],
    goals: [],
    routines: [],
    services: [],
    calls: [],
    log: [],
    tests: [],
    proposals: [],
    templates: [],
    online: true,
    policies: strategies.map((name, i) => ({
      id: 'p' + i,
      name,
      style: i,
      desc: policyDetails[i],
      speech: i === 1 ? '静默' : '保守',
      stages: i === 5 ? '需求确认 / 开发 / 独立测试' : '',
      gate: '提交前检查证据',
      budget: 8000,
      limit: 3,
      v: 1,
      versions: [],
    })),
  }
  if (blank) return team
  team.bots = botPresets
    .filter(([k]) => !secondary || ['data', 'pm', 'echo', 'safe', 'db'].includes(k))
    .map(([id, name, desc, color], i) => ({
      id,
      name,
      desc,
      color,
      v: 1,
      model: '通用推理模型',
      env: id === 'code' ? '本地' : '云端',
      instruction: '围绕' + desc + '给出可核对的建议，明确未决条件。',
      assets: [id === 'test' ? 'a3' : 'a2'],
      memory: '仅个人会话',
      access: levels[1],
      star: i < 5,
      versions: [],
    }))
  team.rooms = roomPresets
    .filter(([k]) => !secondary || k === 'ops')
    .map(([id, name, desc, members, style, lead], i) => ({
      id,
      name: secondary ? '业务分析小队' : name,
      desc,
      members,
      policy: 'p' + style,
      lead,
      v: 1,
      star: i < 3,
      temp: id === 'secure',
      roles: {},
      rule: '只分享核准的结论与资料',
      access: levels[1],
      assets: ['a0'],
      versions: [],
    }))
  team.assets = catalog.map(([name, type, body], i) => ({
    id: 'a' + i,
    name,
    type,
    body,
    scope: '团队',
    source: i === 0 ? 'Cimi Wiki' : '团队工作区',
    v: 1,
    versions: [],
    state: i === 6 ? '候选' : '已发布',
    expires: day(90),
    author: 'lin',
  }))
  team.goals = [
    {
      id: 'g1',
      type: '长期职责',
      name: '持续改善用户体验',
      target: '每周提交一份反馈摘要',
      source: '授权反馈记录',
      state: '进行中',
    },
    {
      id: 'g2',
      type: '有限目标',
      name: '季度核心流程交付',
      target: '关键流程通过复核',
      due: day(15),
      source: '任务验收记录',
      state: '进行中',
    },
  ]
  team.routines = [
    ['weekly', '每周用户反馈分析', '定时', '每周一 09:00'],
    ['event', '新增工单分类', '事件', '工单创建'],
  ].map(([id, name, trigger, rule]) => ({
    id,
    name,
    trigger,
    rule,
    tz: 'Asia/Shanghai',
    agent: 'ops',
    access: levels[1],
    overlap: '跳过',
    budget: 3000,
    goal: 'g1',
    notify: '仅异常和待确认',
    state: '已启用',
    limit: 2,
  }))
  team.services = [
    {
      id: 'svc',
      name: secondary ? '经营洞察服务' : '产品洞察服务',
      agent: 'ops',
      scope: 'Cimi Pack',
      desc: '分析已脱敏的客户反馈',
      state: '已发布',
      v: 1,
    },
  ]
  return team
}
function node(name, who, dep = [], state = '待开始') {
  return { id: uid(), name, who, dep, state: who ? state : '待认领', evidence: '' }
}
function plan(team, t) {
  const room = team.rooms.find((r) => r.id === t.agent),
    bots = room ? room.members.filter((k) => team.bots.some((b) => b.id === k && !b.off)) : [t.agent]
  const style = team.policies.find((p) => p.id === t.policy)?.style ?? 0
  const list = [],
    add = (n, k, dep = []) => {
      const a = node(n, k, dep, dep.length ? '等待中' : '执行中')
      list.push(a)
      return a.id
    }
  const lead = room?.lead && room.members.includes(room.lead) ? room.lead : bots[0]
  if (!room || style === 0) add(t.name, lead)
  else if (style === 2 || style === 4 || style === 1) {
    const ids = bots.map((b) =>
      add((style === 2 ? '独立意见' : '并行核对') + ' / ' + team.bots.find((x) => x.id === b).name, b),
    )
    add(style === 2 ? '交叉论证与总结' : '合并各分支结果', lead, ids)
  } else if (style === 6) {
    add('检查风险与证据', lead)
    add(
      '独立复核结论',
      bots.find((x) => x !== lead),
      [list[0].id],
    )
  } else if (style === 5) {
    const names = team.policies
      .find((p) => p.id === t.policy)
      .stages.split(/[/、，\n]/)
      .map((x) => x.trim())
      .filter(Boolean)
    ;(names.length ? names : ['确认范围', '执行', '检查']).forEach((n, i) =>
      add(n, bots[i % bots.length], i ? [list[i - 1].id] : []),
    )
  } else {
    const dev = bots.includes('code'),
      a = add(style === 3 ? '协调分工' : style === 8 ? '圆桌确认目标' : '拆解目标与依赖', lead)
    const b = add(dev ? '实现代码变更' : '完成方案与材料', dev ? 'code' : bots[1] || lead, [a])
    const c = add(dev ? '准备回归用例' : '核对约束与来源', dev ? 'test' : bots[2] || lead, [a])
    add(dev ? '运行独立测试' : '汇总并提交验证', dev ? 'test' : lead, [b, c])
  }
  return list
}
function rawTask(team, opts) {
  const t = {
    id: uid(),
    number: Math.max(100, ...team.tasks.map((x) => x.number)) + 1,
    owner: 'lin',
    reviewer: 'lin',
    priority: '普通',
    due: day(3),
    scope: '仅使用本次授权的资料',
    criteria: '交付完整方案，附验证记录与依据',
    output: '交付报告',
    access: levels[1],
    budget: 6000,
    used: 0,
    env: '云端',
    mode: '协作',
    state: '执行中',
    policy: 'p0',
    ref: '',
    log: [],
    history: [],
    notes: [],
    created: day(0),
    ...opts,
  }
  const policy = team.policies.find((p) => p.id === t.policy)
  const actor = [...team.rooms, ...team.bots].find((x) => x.id === t.agent)
  const refs = new Set([
    ...(t.assets || []),
    ...(actor?.assets || []),
    ...(team.links || []),
    ...team.bots.filter((b) => actor?.members?.includes(b.id)).flatMap((b) => b.assets || []),
  ])
  t.snapshot = {
    policy: copy(policy),
    agent: copy(actor),
    skills: team.assets
      .filter(
        (a) =>
          a.state === '已发布' &&
          (!a.expires || a.expires >= day(0)) &&
          refs.has(a.id) &&
          (a.scope !== '指定人员' || a.author === t.owner || a.allowed?.includes(t.owner)),
      )
      .map((a) => a.name + ' v' + a.v),
  }
  t.nodes = plan(team, t)
  t.log = [{ time: now(), body: '任务已建立，采用' + (policy?.name || '单人执行') + '策略。' }]
  team.tasks.unshift(t)
  return t
}
function artifact(team, t, body, state = '待复核', author) {
  const prev = team.arts.find((a) => a.task === t.id)
  const a = {
    id: uid(),
    task: t.id,
    name:
      t.name + (t.output === '交付报告' ? (/方案$|报告$/.test(t.name) ? '' : ' · 报告') : ' / ' + t.output),
    v: (prev?.v || 0) + 1,
    author: author || t.nodes.find((x) => x.who === 'code')?.who || t.nodes[0]?.who || t.owner,
    body,
    state,
    created: day(0),
    scope: '任务成员',
    proof: [],
    source: t.agent,
  }
  team.arts.unshift(a)
  return a
}
function attention(team, t, type, title, extra = {}) {
  const exists = team.items.find((i) => i.task === t.id && i.type === type && !i.done)
  if (exists) return exists
  const a = {
    id: uid(),
    task: t.id,
    type,
    title,
    who: t.reviewer || t.owner,
    priority: t.priority,
    time: now(),
    due: t.due,
    ...extra,
  }
  team.items.unshift(a)
  return a
}
function seed() {
  const a = makeTeam('产品与研发团队'),
    b = makeTeam('业务分析与运营团队', true)
  for (const team of [a, b]) {
    const small = team === b
    const sample = (name, agent, state, policy, options = {}) => {
      const t = rawTask(team, { name, agent, state, policy, ...options })
      t.used = 1280
      if (['已完成', '待验收', '待复核'].includes(state)) {
        for (const n of t.nodes) {
          n.state = '已完成'
          n.evidence = n.name + '检查通过'
        }
        const art = artifact(
          team,
          t,
          '本次核对了用户反馈和需求范围。\n\n一、优先处理高频阻塞项，保留用户原来的工作内容。\n二、将授权提醒与普通通知分开，并为待验收事项保留直接入口。\n三、下一轮通过访谈和任务完成情况验证改善效果。',
          state === '已完成' ? '已验收' : state,
        )
        art.proof = ['需求范围、异常路径与访问边界已逐项核对（模拟）']
        if (state !== '待复核') art.review = '独立复核通过'
        if (state === '待验收') attention(team, t, '验收', '验收' + name, { art: art.id })
      }
      return t
    }
    sample('旧版反馈表迁移', 'ops', '已取消', 'p3')
    sample('周报分类规则核对', 'ops', '失败', 'p4', { reason: '反馈来源暂不可用' })
    sample('客户反馈趋势分析', 'ops', '已完成', 'p4', { goal: 'g1' })
    if (!small) {
      const rejected = sample('筛选器异常路径检查', 'studio', '返工中', 'p2', {
        issue: '未覆盖断网重试',
        reason: '验证失败，修订后重新交付',
      })
      const prior = artifact(team, rejected, '初稿未保留上次筛选。', '已驳回')
      prior.issue = rejected.issue
      const check = sample('组件库无障碍检查', 'ux', '待复核', 'p0')
      const current = team.arts.find((x) => x.task === check.id)
      current.v = 2
      team.arts.push({
        ...current,
        id: uid(),
        state: '已驳回',
        v: 1,
        issue: '需要补充键盘操作检查',
        proof: [],
      })
      const x = sample('供应商接入评审', 'secure', '已阻塞', 'p6', {
        secret: true,
        reason: '等待只读授权',
        priority: '高',
      })
      attention(team, x, '授权', '批准读取脱敏字段', {
        who: 'lin',
        detail: '仅本次核验使用，有效期 1 小时。',
      })
      sample('消息队列重试策略', 'dev', '已暂停', 'p7', { mode: '自治' })
      const local = sample('本地构建检查', 'dev', '等待中', 'p7', {
        env: '混合',
        reason: '等待本地环境连接',
        wait: '本地上线',
      })
      team.online = false
      sample('搜索体验优化', 'studio', '已完成', 'p2', { goal: 'g2' })
      const dev = sample('支付链路重构', 'dev', '执行中', 'p7', {
        priority: '高',
        mode: '自治',
        ref: 'cimi/pay',
        goal: 'g2',
      })
      dev.nodes[0].state = '已完成'
      dev.nodes[0].evidence = '确定回归范围'
      dev.nodes[1].state = dev.nodes[2].state = '执行中'
      const r = sample('工作台交互方案', 'studio', '待验收', 'p2', { goal: 'g2' })
      team.proposals.push({
        id: uid(),
        name: '补齐空态与失败恢复检查',
        asset: 'a2',
        evidence: r.id,
        body: '在交付前增加空态、断线与恢复路径的检查。',
        state: '待评测',
      })
    } else sample('续约原因归类', 'ops', '执行中', 'p4')
    team.sessions = team.rooms.map((r, i) => ({
      id: 's' + i,
      name: '公共讨论',
      kind: 'public',
      agent: r.id,
      user: 'lin',
      room: true,
      policy: r.policy,
      mode: '协作',
      msgs: [
        {
          id: uid(),
          from: r.lead,
          body: [
            '建议把常用入口放在左侧，任务进展和成果放在同一个工作区。',
            '先对齐旧接口的兼容范围，再拆分实现和独立验证。',
            '本周新增反馈主要集中在搜索、通知和权限提示。',
            '请只引用已脱敏的内容，确认本次评审范围。',
          ][roomPresets.findIndex((x) => x[0] === r.id)],
          time: '09:42',
        },
      ],
      refs: [],
      extra: [],
    }))
    // These examples start in public discussion, as a real room task would.
    for (const t of team.tasks.filter((x) =>
      ['支付链路重构', '工作台交互方案', '续约原因归类'].includes(x.name),
    )) {
      const source = team.sessions.find((s) => s.agent === t.agent)
      t.origin = source.id
      source.msgs.push({
        id: uid(),
        from: 'lin',
        body: '请大家一起跟进这项任务。',
        card: 'taskLink',
        data: t.id,
        time: '09:45',
      })
    }
    team.log.push({ time: '09:42', date: day(0), by: 'lin', body: '启用团队配置' })
  }
  return {
    teams: [a, b],
    team: a.id,
    user: 'lin',
    drafts: {},
    filters: {},
    saved: [],
    notes: [],
    prefs: {},
    last: {},
    forms: {},
  }
}
const get = (arr, id) => arr?.find((x) => x.id === id)
let D,
  restoreError = false,
  saveError = false
try {
  D = JSON.parse(localStorage.getItem(KEY)) || seed()
} catch {
  D = seed()
  restoreError = true
}
let T, user, role, manager, viewer
function sync() {
  T = get(D.teams, D.team)
  user = D.user
  role = T.members[user] || '观察者'
  manager = ['Owner', '管理员'].includes(role)
  viewer = role === '观察者' || T.state !== '已启用'
}
sync()
const who = (k) => humans[k]?.[0] || agent(k)?.name || '待认领',
  agent = (k) => get(T.bots, k) || get(T.rooms, k)
const active = (x) => x && !['已完成', '已取消', '失败'].includes(x.state)
const editable = (x) => !viewer && (!x || x.owner === user || x.reviewer === user || manager)
const allowed = (t) =>
  t &&
  (!t.secret || [t.owner, t.reviewer, ...(t.allowed || [])].includes(user)) &&
  (!t.private || t.owner === user) &&
  (!get(T.rooms, t.agent)?.restricted ||
    get(T.rooms, t.agent).members.includes(user) ||
    [t.owner, t.reviewer, ...(t.allowed || [])].includes(user))
const visibleTasks = () => T.tasks.filter(allowed)
const visibleRooms = () =>
  T.rooms.filter((r) => !r.archived && !r.off && (!r.restricted || r.members.includes(user)))
const canSession = (s) =>
  s &&
  (s.task
    ? allowed(get(T.tasks, s.task))
    : s.room
      ? visibleRooms().some((r) => r.id === s.agent)
      : s.user === user && !viewer)
function visibleArts() {
  return T.arts.flatMap((a) => {
    const t = get(T.tasks, a.task),
      readable = a.task ? allowed(t) : visibleRooms().some((r) => r.id === a.source)
    if (readable && (!viewer || (a.published && !t?.secret && !t?.private))) return [a]
    if (a.published && a.scope === '脱敏摘要' && a.summary)
      return [
        {
          id: a.id,
          body: a.summary,
          name: '已发布的脱敏报告',
          state: '已发布',
          summaryOnly: true,
          v: a.v,
          source: 'system',
          created: a.created,
          proof: [],
          scope: '脱敏摘要',
        },
      ]
    return []
  })
}
const visibleItems = () =>
  T.items.filter(
    (i) => !i.done && (!i.task || allowed(get(T.tasks, i.task))) && (i.who === user || manager) && !viewer,
  )
const prefs = () => (D.prefs[user] ??= {})
const entities = () => [...T.bots.filter((x) => !x.off), ...visibleRooms()]
const log = (body, task) => {
  const e = { body, by: user, time: now(), date: day(0), task: task?.id }
  T.log.unshift(e)
  if (task) task.log.unshift(e)
}
function persist() {
  try {
    if (restoreError) return
    for (const t of T.tasks) if (!t.session) ensureTaskSession(t)
    localStorage.setItem(KEY, JSON.stringify(D))
    saveError = false
  } catch {
    saveError = true
  }
}
