import { selectRequest, attentionId } from './live/attention.js'
import { live } from './live/api'
import { openWorkbench, rememberActiveWorkspace, rememberWorkbench, resumeDrafts, saveWorkbench, stashDrafts } from './live/views'
import { useSyncExternalStore } from 'react'
import { workSeed } from './work.jsx'
import { adminSeed } from './admin.jsx'
import { resourceSeed } from './resources.jsx'

const KEY = 'cimi.teams.prototype.5.0'
export const uid = () => Date.now().toString(36) + Math.random().toString(36).slice(2, 9)
const pad = (n) => String(n).padStart(2, '0')
export function now(d = new Date()) {
  if (!(d instanceof Date)) d = new Date(d)
  return pad(d.getMonth() + 1) + '-' + pad(d.getDate()) + ' ' + pad(d.getHours()) + ':' + pad(d.getMinutes())
}
const humans = [
  ['me', '林澈', 'owner', '产品负责人'],
  ['yan', '陈研', 'admin', '设计师'],
  ['lu', '陆辰', 'member', '工程师'],
  ['guest', '顾言', 'viewer', '观察员'],
]
const talent = [
  ['cimi', 'Cimi', '私人智能助理', '需求澄清、成员推荐、任务协调'],
  ['pm', '产品专家', '需求分析与产品规划', '需求文档、竞品研究、验收标准'],
  ['ux', '体验设计师', '用户研究与交互设计', '可用性测试、交互走查、无障碍'],
  ['dev', '开发工程师', '前端开发与接口实现', '代码分析、回归验证、接口测试'],
  ['data', '数据分析师', '指标定义、漏斗与趋势分析', '数据清洗、指标分析、报表'],
  ['arch', '架构师', '系统架构与技术选型', '接口设计、容量规划、方案评估'],
  ['qa', '测试工程师', '测试设计与独立复核', '测试用例、自动化验证'],
  ['safe', '安全专家', '访问边界与风险评审', '权限复核、隐私审查'],
  ['dbot', '数据库专家', '数据库选型与查询性能评估', '索引分析、迁移规划、数据建模'],
]
const groups = [
  [
    'studio',
    '产品设计专家团',
    '评审方案，协调产品、设计与工程取舍',
    ['pm', 'ux', 'arch', 'me', 'yan'],
    'pm',
    '专家圆桌',
  ],
  [
    'sprint',
    '研发小队',
    '从技术方案到代码交付与测试',
    ['arch', 'dev', 'qa', 'lu', 'me'],
    'arch',
    'Swarm 自主协作',
  ],
  ['insight', '用户研究组', '归纳用户访谈，分析体验问题', ['pm', 'data', 'ux', 'me'], 'ux', '成员自主分工'],
  [
    'platform',
    '平台研发团队',
    '用户偏好服务、接口契约与联调',
    ['dev', 'arch', 'qa', 'me'],
    'arch',
    'Leader 协调',
  ],
  ['sales', '经营分析团队', '经营分析、退货归因和周报', ['data', 'pm', 'me'], 'data', '自动选择'],
  ['secure', '安全评审组', '复核数据范围和访问权限', ['safe', 'arch', 'me'], 'safe', 'Leader 协调'],
]
export const strategies = ['自动选择', 'Leader 协调', '成员自主分工', '专家圆桌', 'Swarm 自主协作']
export const modes = ['协作', '自治', '咨询', '评审']
export const makeSession = (target, userId, title = '新对话', messages = []) => ({
  id: uid(),
  target,
  userId,
  title,
  updated: now(),
  messages: messages.map(([author, text, time]) => ({ id: uid(), author, text, time })),
  draft: '',
  mode: '协作',
  refs: [],
  guests: [],
})
// A Team has one permanent, member-only thread. Keep prior conversations
// separate when upgrading an existing browser or copying a workspace.
export const publicDiscussion = (t, target) =>
  t.sessions.find((s) => s.target === target && s.kind === 'public')
export function addDiscussion(t, target, seed) {
  const existing = publicDiscussion(t, target)
  if (existing) return existing
  const s = seed || makeSession(target, t.owner)
  if (seed) s.topic = seed.title
  s.kind = 'public'
  s.title = '公共讨论'
  if (!seed) t.sessions.push(s)
  return s
}
export function postToTeam(t, target, author, text, extras = {}) {
  return appendMessage(addDiscussion(t, target), author, text, extras)
}
export function appendMessage(s, author, text, extras = {}) {
  s.updated = now()
  s.messages.push({ id: uid(), author, time: s.updated, text, ...extras })
  return s
}
function teamBase(id, name, template, creator = 'me') {
  const design = template === 'design',
    ops = template === 'ops',
    demo = id === 'design' || id === 'ops'
  let t = {
    id,
    name,
    status: '已启用',
    description: design ? '负责产品设计、工程研发与体验验证' : ops ? '跟进反馈与经营数据' : '',
    owner: creator,
    main: 'cimi',
    budget: 3000,
    spent: demo ? (ops ? 126 : 386) : 0,
    localOnline: false,
    members: humans
      .filter(([key]) => demo || key === creator)
      .map(([key, name, role, job]) => ({ id: key, name, role: demo ? role : 'owner', job })),
    bots: talent
      .filter(([key]) => key === 'cimi' || design || (ops && ['pm', 'data', 'ux'].includes(key)))
      .map(([key, name, job, skills]) => ({
        id: key,
        name,
        job,
        skills: skills.split('、'),
        instructions: '负责' + job + '。优先引用获准资料，写明假设和仍需确认的事项。',
        env: '云端',
        auth: 'A1',
        version: '1.0',
        status: '已启用',
        fav: ['pm', 'ux', 'dev'].includes(key) || ops,
      })),
    rooms: groups
      .filter(([key]) => design || (ops && ['insight', 'sales'].includes(key)))
      .map(([key, name, job, members, leader, strategy]) => ({
        id: key,
        name,
        job,
        members: members.filter((x) => demo || !humans.some((h) => h[0] === x) || x === creator),
        leader,
        strategy,
        status: '已启用',
        owner: creator,
        partnerIds: key === 'sprint' ? ['platform'] : [],
        fav: ['studio', 'sprint', 'sales'].includes(key),
        temporary: key === 'secure',
        version: '1.0',
      })),
    tasks: [],
    artifacts: [],
    goals: [],
    sessions: [],
    routines: [],
    assets: [],
    policies: [],
    logs: [],
    templates: [],
    read: [],
    drafts: {},
  }
  if (id === 'design') {
    t.sessions = [
      makeSession('studio', 'me', '新手引导的第一步', [
        ['me', '第一次使用工作台的人需要先组建小队吗？访谈里有 4 位用户在这一步退出了。', '09:18'],
        ['pm', '建议让用户直接提交第一项工作。等到需要多个专业角色时，再邀请他们组建小队。', '09:19'],
        [
          'ux',
          '先展示可编辑的任务示例，保留跳过入口。可用性测试时记录首次发起是否成功、耗时以及返回修改的次数。',
          '09:20',
        ],
        ['arch', '团队内可以复用现有成员。若涉及共享资料，发起前单独确认可见范围。', '09:21'],
        ['yan', '先试一版直接输入目标的流程。我来安排下一轮 5 人测试。', '09:24'],
      ]),
      makeSession('sprint', 'me', '消息中心接口拆分', [
        ['lu', '消息列表和未读数现在共用一个接口。弱网下，列表一直在等计数结果。', '10:02'],
        ['arch', '把未读数拆成独立请求，保留现有列表返回结构。计数失败时显示上次更新时间。', '10:04'],
        ['dev', '我可以先在隔离环境替换调用。现有客户端继续使用兼容接口。', '10:05'],
        ['qa', '建议验收包含离线恢复、未读数一致性以及旧客户端回归。', '10:06'],
      ]),
      makeSession('insight', 'me', '访谈记录的归类', [
        ['ux', '我把首次使用的问题分成了三类，分别是找不到入口、不确定授权范围、看不到工作进度。', '11:17'],
      ]),
      makeSession('pm', 'me', '如何衡量首次体验？', [
        ['me', '想跟踪新手第一次完成工作的情况。', '10:45'],
        [
          'pm',
          '建议用首次提交到收到有效结果的时间衡量。把中途退出的人单独统计，避免只看到顺利走完的人。',
          '10:46',
        ],
      ]),
      makeSession('cimi', 'me', '本周工作安排', [
        ['me', '本周先安排哪些工作？', '09:30'],
        ['cimi', '先确认引导方案，再交给研发小队拆分任务。可用性测试可以和接口调整并行。', '09:32'],
      ]),
    ]
    t.sessions.at(-1).past = true
  }
  for (const r of t.rooms)
    addDiscussion(
      t,
      r.id,
      t.sessions.find((s) => s.target === r.id),
    )
  Object.assign(t, workSeed(t))
  if (id === 'design') {
    postToTeam(t, 'sprint', 'me', '', { taskLink: 'w4', time: '10:08' })
    const sampleChats = {
      w1: [
        ['me', '不少用户第一次配置就放弃了。帮我看看他们卡在哪一步。', '09:36'],
        ['ux', '有 8 份脱敏访谈可供核对。只需读取记录，不涉及原始录音或联系方式。', '09:38'],
        ['data', '我先整理分类标准。等你确认读取范围后，再给每类问题补上匿名样本编号。', '09:41'],
      ],
      w2: [
        ['pm', '这次重点走查新建、邀请和切换团队，共 12 条高频路径。', '09:25'],
        ['me', '上一版切换团队会丢掉没发出去的消息，这次记得验证。', '09:27'],
        ['ux', '重新走了一遍。切换回来时草稿还在，邀请失败也保留了已选成员。', '09:50'],
        [
          'pm',
          '12 条路径均已复核，未发现阻塞项。我把修订记录和剩下的小屏显示问题一起放进了 v2.0，请验收。',
          '10:02',
        ],
      ],
      w4: [
        [
          'arch',
          '接口契约已确认。@开发工程师 负责拆分未读数请求，@测试工程师 同步准备弱网回归。两项都通过后我来合并。',
          '10:09',
        ],
        ['dev', '已完成调用拆分。现在计数请求即使超时，用户也能先看到消息列表。', '10:26'],
        ['me', '再测一下断网期间收到新消息，恢复后未读数会不会重复累加。', '10:28'],
        ['qa', '我会覆盖断网、重连和多设备同时读取三个场景，测完把记录发在这里。', '10:29'],
      ],
      w5: [
        ['lu', '手机离线时，我已经在电脑上读了消息。手机重新联网以后还显示未读。', '10:11'],
        ['arch', '需要先确定合并顺序。我建议以服务端最近确认的已读位置为准，重连时去掉重复事件。', '10:13'],
      ],
    }
    for (const [id, messages] of Object.entries(sampleChats)) {
      const q = t.tasks.find((task) => task.id === id)
      t.sessions.push({
        ...makeSession(q.executor, q.owner, q.title, messages),
        id: taskChatId(q),
        kind: 'task',
        taskId: id,
        mode: q.mode,
        strategy: q.strategy,
      })
    }
  }
  Object.assign(t, resourceSeed(t))
  Object.assign(t, adminSeed(t))
  for (const q of t.tasks) {
    const room = t.rooms.find((x) => x.id === q.executor)
    if (!strategies.includes(q.strategy)) q.strategy = room?.strategy || '自动选择'
    if (q.policy) q.policy.name = q.strategy
  }
  return t
}
export function newTeam(name, template = '') {
  return teamBase(uid(), name, template, db?.userId || 'me')
}
function fresh() {
  return {
    teams: [teamBase('design', '产品研发中心', 'design'), teamBase('ops', '运营与分析团队', 'ops')],
    teamId: 'design',
    userId: 'me',
  }
}
let db,
  rev = 0,
  modal = null,
  confirmBox = null,
  alertText = '',
  noticeTimer,
  saveError = '',
  page = '',
  id = '',
  sub = '',
  aside = false
const listeners = new Set()
export function emit() {
  rev++
  for (const f of listeners) f()
}
const subscribe = (f) => {
  listeners.add(f)
  return () => listeners.delete(f)
}
const getRev = () => rev
let waiting, saving, dirty = false
export async function flushWorkbench({ changed = false } = {}) {
  if (!live) return
  if (changed) dirty = true
  clearTimeout(waiting)
  if (saving || !dirty) return saving
  saving = (async () => {
    try {
      while (dirty) {
        dirty = false
        await saveWorkbench(db)
        stashDrafts(db)
      }
      saveError = ''
    } catch (error) {
      dirty = true
      stashDrafts(db)
      saveError = '工作台尚未同步。' + error.message
      throw error
    } finally {
      saving = null
      emit()
    }
  })()
  return saving
}
function persist() {
  if (live) {
    rememberActiveWorkspace(db)
    dirty = true
    clearTimeout(waiting)
    waiting = setTimeout(() => flushWorkbench().catch(() => {}), 180)
    return
  }
  try {
    localStorage.setItem(KEY, JSON.stringify(db))
    saveError = ''
  } catch {
    saveError = '浏览器存储空间不足或不可用，当前更改暂存于本页。请下载重要成果。'
  }
}
function route(event) {
  let parts = location.hash
    .replace(/^#\/?/, '')
    .split('/')
    .map((x) => {
      try {
        return decodeURIComponent(x)
      } catch {
        return ''
      }
    })
  // Keep the previous room links readable while sharing the new Team URLs.
  page = { team: 'room', teams: 'rooms', workspaces: 'teams' }[parts[0]] || parts[0] || 'home'
  id = parts[1] || ''
  sub = parts[2] || ''
  if (live && id && ['room', 'task', 'artifact', 'bot', 'routine'].includes(page)) {
    const collection = { room: 'rooms', task: 'tasks', artifact: 'artifacts', bot: 'bots', routine: 'routines' }[page]
    const visible = db.teams.filter((group) => group[collection]?.some((x) => x.id === id || x.remoteId === id))
    if (visible.length === 1 && visible[0] !== team()) {
      db.teamId = visible[0].id
      persist()
    }
    const match = team()?.[collection]?.find((item) => item.remoteId === id)
    if (match) id = match.id
    if (page === 'room' && sub.startsWith('task-')) {
      const work = team()?.tasks.find((q) => q.remoteId === sub.slice(5))
      if (work) sub = 'task-' + work.id
      // A teammate can create a task after this tab has loaded its directory.
      else if (event?.type === 'hashchange' && !team()?.tasks.some((q) => q.id === sub.slice(5))) {
        const requested = location.hash
        flushWorkbench().then(() => {
          if (location.hash === requested) location.reload()
        }).catch(() => toast('请先保存当前更改，再打开任务。'))
        return
      }
    }
  }
  aside = false
  modal = null
  confirmBox = null
  emit()
}
export async function boot() {
  if (live) {
    db = await openWorkbench(fresh, (value) => { db = value })
    if (!db.teams.length) return false
  } else {
    try {
      db = JSON.parse(localStorage.getItem(KEY))
    } catch {}
    if (!db?.teams?.length) db = fresh()
  }
  if (!team()) db.teamId = db.teams[0].id
  for (const t of db.teams) {
    if (t.groupAccess === '团队成员') t.groupAccess = '工作空间成员'
    for (const item of [...t.assets, ...t.files]) {
      if (item.scope === '团队') item.scope = '工作空间'
    }
    for (const r of t.rooms) addDiscussion(t, r.id)
    for (const s of t.sessions)
      if (s.running) {
        s.stopped = s.runningMessage || s.messages.at(-1)?.id
        s.running = null
      }
  }
  if (!live) persist()
  route()
  window.addEventListener('hashchange', route)
  if (live) {
    rememberWorkbench(db)
    if (resumeDrafts(db)) persist()
    window.addEventListener('pagehide', () => {
      if (dirty || saving) stashDrafts(db)
      if (dirty) flushWorkbench().catch(() => {})
    })
    window.addEventListener('online', () => {
      if (dirty) flushWorkbench().catch(() => {})
    })
    return true
  }
  window.addEventListener('storage', (e) => {
    if (e.key === KEY && e.newValue) {
      try {
        db = JSON.parse(e.newValue)
        emit()
      } catch {}
    }
  })
}
export async function createFirstWorkspace(name) {
  if (!live || db.teams.length) return
  const t = newTeam(name)
  db.teams.push(t)
  db.teamId = t.id
  persist()
  await flushWorkbench()
  location.reload()
}
export const team = () => db.teams.find((t) => t.id === db.teamId)
export function person(t, key) {
  return (
    [...t.bots, ...t.members, ...t.rooms, ...(t.tempBots || [])].find((x) => x.id === key) || {
      id: key,
      name: '未指定',
    }
  )
}
export function getApp() {
  const t = team(),
    user = t.members.find((m) => m.id === db.userId) || { id: db.userId, name: '访客', role: 'viewer' }
  return {
    t,
    db,
    user,
    admin: ['owner', 'admin'].includes(user.role),
    viewer: user.role === 'viewer' || ['已归档', '已停用', '草稿'].includes(t.status),
    page,
    id,
    sub,
    modal,
    confirmBox,
    alertText,
    aside,
    saveError,
  }
}
export function useApp() {
  useSyncExternalStore(subscribe, getRev)
  return getApp()
}
function taskVisibleTo(task, userId, workspace = team()) {
  if (!task) return false
  if (task.owner === userId || task.allowed?.includes(userId)) return true
  if (task.secret || task.status === '草稿') return false
  if (
    task.attentionUser === userId ||
    task.invites?.includes(userId) ||
    task.nodes?.some((n) => n.assignee === userId)
  )
    return true
  const room = workspace.rooms.find((r) => r.id === task.executor)
  return !!room && (room.owner === userId || room.members.includes(userId))
}
export function canSeeTask(task) {
  return taskVisibleTo(task, db.userId)
}
export function canOpenInWorkspace(workspace, task) {
  return workspace.members.some((m) => m.id === db.userId) && taskVisibleTo(task, db.userId, workspace)
}
export function allowedSession(t, s, u = db.userId) {
  if (!s || s.deleted) return false
  const room = t.rooms.find((r) => r.id === s.target)
  const member = room?.members.includes(u) || room?.owner === u
  const bot = t.bots.find((b) => b.id === s.target)
  if (bot?.scope === 'private' && bot.createdBy !== u) return false
  if (s.taskId) {
    const q = t.tasks.find((q) => q.id === s.taskId && q.executor === s.target)
    return taskVisibleTo(q, u, t)
  }
  if (s.kind === 'public') return !!member
  return room ? member || s.guests?.includes(u) : s.userId === u
}
export const availableBot = (b, user) =>
  b && b.status === '已启用' && (b.scope !== 'private' || b.createdBy === user.id)
export function noticeKey(x) {
  return [db.userId, attentionId(x), x.status, x.events?.[0]?.id || x.updated || '', x.attentionUser || ''].join('|')
}
export function commit(mutate, log) {
  const t = team()
  const before = new Set(t.tasks.filter((q) => q.status !== '草稿').map((q) => q.id))
  mutate(t, db)
  for (const q of t.tasks)
    if (q.status !== '草稿' && !before.has(q.id) && !q.pilot) {
      for (const rule of t.improvements || []) {
        if (
          rule.target !== q.executor ||
          !['试用中', '已采用'].includes(rule.status) ||
          (rule.filter && !q.title.includes(rule.filter))
        )
          continue
        if (rule.status === '试用中' && (Date.now() >= rule.expires || rule.uses.length >= rule.limit)) {
          rule.status = '待总结'
          continue
        }
        const who = person(t, q.executor)
        if (
          rule.pre &&
          rule.status === '试用中' &&
          (!who.allowTrial || !who.trialScope?.includes(rule.scope) || rule.uses.length >= who.trialLimit)
        ) {
          rule.status = '待总结'
          continue
        }
        q.pilot = {
          id: rule.id,
          title: rule.title,
          text: rule.text,
          version: rule.version,
          permanent: rule.status === '已采用',
        }
        rule.uses.push(q.id)
        if (rule.status === '试用中' && rule.uses.length >= rule.limit) rule.status = '待总结'
        break
      }
    }
  if (log) t.logs.unshift({ id: uid(), time: now(), actor: db.userId, text: log })
  persist()
  emit()
}
export function go(p, key = '', extra = '') {
  const path =
    '#/' +
    [{ room: 'team', rooms: 'teams', teams: 'workspaces' }[p] || p, key, extra]
      .map((x) => encodeURIComponent(x || ''))
      .join('/')
      .replace(/\/+$/, '')
  if (location.hash !== path) history.pushState(null, '', path)
  route()
}
export const teamTasks = (t, target) =>
  t.tasks.filter((q) => q.executor === target && canSeeTask(q) && !q.archived && q.status !== '草稿')
export const taskChatId = (q) => 'task-' + q.id
export function openTeamTask(q, tab = 'graph') {
  const { t, user } = getApp()
  if (!q || !canSeeTask(q)) return toast('当前身份无法查看这项任务')
  q = selectRequest(q)
  const r = t.rooms.find((r) => r.id === q.executor)
  if (q.status === '草稿' || (!r && !t.bots.some((b) => availableBot(b, user) && b.id === q.executor)))
    return go('task', q.id)
  const chatId = taskChatId(q)
  const session = t.sessions.find((s) => s.id === chatId) || {
    ...makeSession(q.executor, q.owner, q.title),
    id: chatId,
    kind: 'task',
    taskId: q.id,
    mode: q.mode,
    strategy: q.strategy,
  }
  if (!allowedSession(t, session)) return go('task', q.id)
  q.viewTab = tab
  if (!t.sessions.includes(session)) {
    appendMessage(session, r?.leader || q.executor, q.criteria || q.title)
    t.sessions.push(session)
  }
  persist()
  go(r ? 'room' : q.executor === t.main ? 'main' : 'bot', q.executor, chatId)
}
export function switchTeam(key) {
  const t = db.teams.find((t) => t.id === key)
  if (!t || !t.members.some((m) => m.id === db.userId)) return toast('当前身份没有此工作空间的访问权限')
  db.teamId = key
  persist()
  go('home')
}
export function switchUser(key) {
  if (live) return
  if (!team().members.some((m) => m.id === key)) return
  db.userId = key
  persist()
  go('home')
}
export function openModal(name, data = {}) {
  modal = { name, data }
  emit()
}
export function closeModal() {
  modal = null
  emit()
}
export function toggleAside() {
  aside = !aside
  emit()
}
export function toast(text) {
  alertText = String(text)
  clearTimeout(noticeTimer)
  emit()
  noticeTimer = setTimeout(() => {
    alertText = ''
    emit()
  }, 3100)
}
export function ask(title, description, callback, actionText = '确认', danger = false) {
  confirmBox = { title, description, callback, actionText, danger }
  emit()
}
export function answer(ok) {
  const cb = confirmBox?.callback
  confirmBox = null
  emit()
  if (ok) cb?.()
}
export function resetDatabase() {
  if (live) return
  db = fresh()
  persist()
  history.replaceState(null, '', '#/home')
  route()
  location.reload()
}
export const roleLabel = { owner: '负责人', admin: '管理员', member: '成员', viewer: '观察员' }
