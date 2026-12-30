import { attentionItems } from './live/attention.js'
import './theme.css'
import { live, seeded, api } from './live/api'
import { Accounts } from './live/Accounts'
import { useServerResults, useUnread } from './live/activity'
import React, { useState, useEffect } from 'react'
import { createRoot } from 'react-dom/client'
import {
  Bell,
  ChevronsUpDown,
  ChevronDown,
  ChevronRight,
  Search as Magnifier,
  PanelLeft,
  Settings2,
  Clock3,
  CircleHelp,
  Plus,
  LayoutGrid,
  ListChecks,
  Inbox,
  CalendarClock,
  FolderClosed,
  Files,
  Ellipsis,
  Building2,
  Check,
  PanelRight,
  FlaskConical,
  SquarePen,
  History,
  RefreshCcw,
  UserRoundCog,
  LayoutPanelTop,
  UsersRound,
  FileCheck2,
  MessageCircle,
  SquareCheckBig,
  ChevronsRight,
  BookOpen,
  ShieldCheck,
  FolderOpen,
  MessageSquare,
  Pin,
} from 'lucide-react'
import {
  uid,
  boot,
  createFirstWorkspace,
  flushWorkbench,
  go,
  openModal,
  closeModal,
  ask,
  toast,
  commit,
  toggleAside,
  switchTeam,
  person,
  useApp,
  canSeeTask,
  taskChatId,
  teamTasks,
  openTeamTask,
  allowedSession,
  roleLabel,
  switchUser,
  resetDatabase,
  getApp,
} from './store'
import { Btn, IconBtn, Avatar, Dialog, Confirmation, Tabs, Empty, Picker, Search } from './ui'
import Work, { TaskForm, needsAttention, pendingGrants } from './work'
import Resources, { RoutineForm } from './resources'
import Admin from './admin'
import Chat, { ChatDialog, newSession } from './chat'
import Directory, { Builder } from './directory'
import { Overview, goTask } from './activity'
import './shell.css'
import { House, MessageSquarePlus, PanelRightClose, PanelRightOpen } from 'lucide-react'
import Home, { Review, UserPreferences } from './home'
import { availableBot, noticeKey } from './store'
import './v5.css'

const links = {
  home: ['工作台', House],
  main: ['Main Bot', MessageSquare],
  overview: ['工作概览', LayoutGrid],
  attention: ['待我处理', Inbox],
  tasks: ['任务', ListChecks],
  routines: ['自动化', CalendarClock],
  assets: ['资源', FolderClosed],
  artifacts: ['成果中心', Files],
  settings: ['设置', Settings2],
}
const sections = {
  personal: 'settings',
  task: 'tasks',
  artifact: 'artifacts',
  goals: 'tasks',
  routine: 'tasks',
  routines: 'tasks',
  attention: 'tasks',
  bot: 'bots',
  room: 'rooms',
  services: 'settings',
  monitor: 'settings',
  permissions: 'settings',
  evolution: 'settings',
  policies: 'settings',
  eval: 'settings',
  environments: 'settings',
}
const names = {
  personal: '个人偏好',
  teams: '工作空间管理',
  task: '任务详情',
  artifact: '成果详情',
  goals: '目标与职责',
  routine: '运行详情',
  bots: '全部 Bot',
  rooms: '全部 Teams',
  services: '发布与分享',
  monitor: '运行与效能',
  permissions: '权限与审计',
  evolution: '持续进化',
  policies: '协作策略',
  eval: '评测与回放',
  environments: '设备与连接',
}
function TeamSwitch() {
  const { db, t, user } = useApp()
  return (
    <Picker
      className="team-switch"
      label={
        <>
          <span className="team-box">
            <Building2 size={16} />
          </span>
          <strong className="grow truncate">{t.name}</strong>
          <ChevronsUpDown size={15} />
        </>
      }
    >
      <small>切换工作空间</small>
      {db.teams
        .filter((g) => g.members.some((m) => m.id === user.id) && g.status !== '已归档')
        .map((g) => (
          <button key={g.id} onClick={() => switchTeam(g.id)}>
            <Building2 />
            <span className="grow truncate">{g.name}</span>
            {g === t && <Check />}
          </button>
        ))}
      <hr />
      <button onClick={() => go('teams')}>
        <LayoutPanelTop />
        管理或新建工作空间
      </button>
    </Picker>
  )
}
function TeamLinks({ team }) {
  const { t, sub } = useApp()
  const tasks = teamTasks(t, team.id).filter(
    (q) => !['已完成', '已取消'].includes(q.status) || sub === taskChatId(q),
  )
  const isPublic = !sub || t.sessions.some((s) => s.id === sub && s.kind === 'public')
  return (
    <div className="side-threads">
      <button aria-current={isPublic ? 'page' : undefined} onClick={() => go('room', team.id)}>
        <MessageCircle size={14} />
        公共讨论
      </button>
      {tasks.map((q) => (
        <button
          key={q.id}
          onClick={() => openTeamTask(q)}
          title={q.title + ' · ' + q.status}
          aria-current={sub === taskChatId(q) ? 'page' : undefined}
        >
          <SquareCheckBig size={14} />
          <span className="truncate grow">{q.title}</span>
          <span className="side-state">{q.status}</span>
        </button>
      ))}
    </div>
  )
}
function Pinned({ group }) {
  const { t, db, id, page, admin, viewer, user } = useApp(),
    [fold, setFold] = useState(false)
  const bot = group === 'bots',
    type = bot ? 'bot' : 'room',
    title = bot ? 'Bots' : 'Teams'
  const all = t[group].filter(
    (x) =>
      x.status === '已启用' &&
      (bot ? x.id !== t.main && availableBot(x, user) : x.owner === user.id || x.members.includes(user.id)),
  )
  const list = all
    .filter((x) => x.fav || (page === type && x.id === id) || t.visited?.[user.id]?.includes(x.id))
    .sort((a, b) => Number(b.fav) - Number(a.fav))
  const items = list.length ? list : all.slice(0, 3)
  return (
    <section className="pin-group">
      <div className="pin-head row">
        <button
          className="pin-link"
          aria-expanded={!fold}
          aria-label={(fold ? '展开' : '收起') + title}
          onClick={() => setFold(!fold)}
        >
          {title}
          {fold ? <ChevronRight size={13} /> : <ChevronDown size={13} />}
        </button>
        <span className="grow" />
        <button
          className="pin-all"
          aria-label={bot ? '全部 Bot' : '全部 Teams'}
          aria-current={page === group ? 'page' : undefined}
          onClick={() => go(group)}
        >
          全部
        </button>
        {!viewer && (!live || (bot ? db.allowAgentCreation : admin)) && (
          <IconBtn
            icon={Plus}
            size={16}
            label={bot ? '创建 Bot' : '创建 Team'}
            onClick={() => openModal(type)}
          />
        )}
      </div>
      {bot && !fold && t.main && (
        <button className={'side-link ' + (page === 'main' ? 'selected' : '')} onClick={() => go('main')}>
          <Avatar id={t.main} size={23} />
          <span className="grow">Main Bot</span>
          <Pin size={13} />
        </button>
      )}
      {!fold &&
        items.map((x) => (
          <React.Fragment key={x.id}>
            <button
              className={'side-link ' + (page === type && id === x.id ? 'selected' : '')}
              onClick={() => go(type, x.id)}
              title={x.name}
              aria-current={page === type && id === x.id ? 'page' : undefined}
            >
              <Avatar id={x.id} size={22} />
              <span className="truncate">{x.name}</span>
            </button>
            {!bot && page === type && id === x.id && <TeamLinks team={x} />}
          </React.Fragment>
        ))}
    </section>
  )
}
function Rail({ collapse }) {
  const { user, t, page, aside } = useApp()
  const count = attentionItems(t.tasks).filter(needsAttention).length + pendingGrants().length
  function nav(key) {
    const [label, Icon] = links[key]
    if (key === 'main' && !t.main) return null
    const selected = (sections[page] || page) === key
    return (
      <button
        className={'side-link ' + (selected ? 'selected' : '')}
        key={key}
        aria-current={selected ? 'page' : undefined}
        onClick={() => go(key)}
      >
        {key === 'main' ? <Avatar id={t.main} size={22} /> : <Icon size={18} />}
        <span className="grow truncate">{label}</span>
        {key === 'tasks' && !!count && (
          <span
            role="link"
            tabIndex={0}
            aria-label={'待我处理 ' + count}
            onKeyDown={(e) => {
              if (e.key === 'Enter') {
                e.stopPropagation()
                go('attention')
              }
            }}
            onClick={(e) => {
              e.stopPropagation()
              go('attention')
            }}
            className="count"
          >
            {count}
          </span>
        )}
      </button>
    )
  }
  return (
    <>
      {aside && <button className="nav-overlay" aria-label="关闭导航" onClick={toggleAside} />}
      <aside className={'rail ' + (aside ? 'open' : '')}>
        <div className="brand-line between">
          <button className="wordmark" onClick={() => go('home')}>
            <span className="v5brand">Cimi</span> Teams
          </button>
          <IconBtn icon={PanelLeft} label="收起导航" onClick={collapse} />
        </div>
        <TeamSwitch />
        <nav className="rail-scroll" aria-label="工作导航">
          <div className="nav-group">{['home', 'tasks', 'artifacts', 'assets'].map(nav)}</div>
          <Pinned group="bots" />
          <Pinned group="rooms" />
        </nav>
        <div className="rail-bottom">{nav('settings')}</div>
        <button className="identity" onClick={() => openModal('profile')}>
          <Avatar id={user.id} size={32} />
          <span className="grow">
            <strong>{user.name}</strong>
            <small>{roleLabel[user.role] || user.job}</small>
          </span>
          <Ellipsis size={18} />
        </button>
      </aside>
    </>
  )
}
function Bar({ collapse, collapsed }) {
  const { t, id, page, user, db, modal } = useApp()
  const isChat = !['bot', 'room'].includes(modal?.name) && ['bot', 'room', 'main'].includes(page)
  const target = page === 'main' ? t.main : id
  const subject = person(t, target)
  const label =
    modal?.name === 'bot' || modal?.name === 'room'
      ? (modal?.data?.id ? '编辑' : '创建') + (modal.name === 'bot' ? ' Bot' : '团队')
      : page === 'main'
        ? 'Main Bot'
        : isChat
          ? subject.name
          : links[page]?.[0] || names[page] || '工作概览'
  const backendUnread = useUnread(modal)
  const unread =
    backendUnread ||
    (t.alerts || []).some((a) => a.user === user.id && !a.read) ||
    [...pendingGrants(), ...attentionItems(t.tasks).filter(needsAttention)].some((q) => !t.read.includes(noticeKey(q)))
  useEffect(() => {
    document.title = label + ' · Cimi Teams V5.0'
  }, [label])
  return (
    <header className="topbar between">
      <div className="row grow">
        <IconBtn
          icon={PanelLeft}
          className={collapsed ? '' : 'nav-toggle'}
          label="展开导航"
          onClick={collapse}
        />
        {isChat && page !== 'main' && <Avatar id={target} size={25} />}
        {isChat && target ? (
          <button
            className="page-label row"
            title="查看详情"
            onClick={() => openModal('details', { id: target })}
          >
            <span className="truncate">{label}</span>
            <ChevronDown size={15} />
          </button>
        ) : (
          <span className="page-label truncate">{label}</span>
        )}
        {isChat && target && (
          <>
            <i className="sep" />
            {page !== 'room' && (
              <IconBtn icon={SquarePen} label="新对话" onClick={() => newSession(target)} />
            )}
            <IconBtn
              icon={History}
              label={page === 'room' ? '讨论记录' : '对话历史'}
              onClick={() => openModal('history', { target })}
            />
          </>
        )}
      </div>
      <div className="row right-tools">
        <IconBtn label="我的反馈" icon={MessageSquarePlus} onClick={() => openModal('review')} />
        <button
          className="demo-tag"
          aria-label={live ? '服务连接' : '模拟环境'}
          title={live ? '当前账号与服务连接' : '演示身份与重置'}
          onClick={() => openModal('profile')}
        >
          <FlaskConical size={14} />
          <span>{live ? (seeded ? '本地联调' : '服务连接') : '模拟环境'}</span>
        </button>
        <button className="global-search" aria-label="全局搜索" onClick={() => openModal('search')}>
          <Magnifier size={17} />
          <span>搜索</span>
          <kbd>Ctrl K</kbd>
        </button>
        <IconBtn
          icon={Bell}
          label="通知"
          className={unread && !t.quiet?.[user.id] ? 'has-dot' : ''}
          onClick={() => openModal('notify')}
        />
        <IconBtn icon={CircleHelp} label="使用帮助" className="help-btn" onClick={() => openModal('help')} />
        {page === 'home' && (
          <IconBtn
            icon={db.hideActivity ? PanelRightOpen : PanelRightClose}
            label={db.hideActivity ? '展开工作摘要' : '收起工作摘要'}
            onClick={() => commit(() => (db.hideActivity = !db.hideActivity))}
          />
        )}
      </div>
    </header>
  )
}
function Profile({ close }) {
  const { t, user } = useApp()
  if (live)
    return (
      <Dialog onClose={close} title="服务连接" width={440}>
        <div className="stack">
          <div className="row"><Avatar id={user.id} size={32} /><strong>{user.name}</strong><span>{t.name}</span></div>
          <p>当前账号已连接 Java 服务。新消息和任务以服务端记录为准。执行结果可以在运行与效能中查看。</p>
          {seeded && <div className="notice">当前环境含 V5 示例任务。带有“模拟”或“本地样例”的操作、数据和费用仅用于联调。</div>}
          <Accounts />
          <Btn onClick={() => go('monitor')}>查看运行记录</Btn>
          <Btn onClick={() => go('personal')}>个人偏好</Btn>
        </div>
      </Dialog>
    )
  return (
    <Dialog
      onClose={close}
      title="模拟环境"
      width={440}
      footer={
        <Btn
          variant="ghost"
          icon={RefreshCcw}
          onClick={() =>
            ask(
              '重置演示数据',
              '清除本浏览器 V5 的所有修改，包括反馈、草稿及上传副本。请先复制要保留的反馈。重置后恢复最初的两个示例工作空间。',
              resetDatabase,
              '重置数据',
              true,
            )
          }
        >
          重置演示数据
        </Btn>
      }
    >
      <div className="stack">
        <div className="notice">
          当前所有成员、运行、成本与证据均为模拟。数据只保存在此浏览器，未连接模型或企业系统。请使用非敏感示例资料。
        </div>
        <h3>切换体验身份</h3>
        <div>
          {t.members.map((m) => (
            <button key={m.id} className="menu-row" onClick={() => switchUser(m.id)}>
              <Avatar id={m.id} size={31} />
              <span className="grow">
                {m.name}　<span className="muted">{m.job}</span>
              </span>
              <span className="subtle">{roleLabel[m.role]}</span>
              {user.id === m.id && <Check size={16} color="var(--blue)" />}
            </button>
          ))}
        </div>
        <Btn icon={CircleHelp} onClick={() => openModal('help')}>
          演示指南
        </Btn>
      </div>
    </Dialog>
  )
}
function Help({ close }) {
  const { t } = useApp()
  const steps = [
    [
      '从需求找到专家',
      t.main ? '在 Main Bot 输入“帮我找一位数据库专家”。' : '从专业 Bot 目录选择当前工作空间已启用的专家。',
      t.main ? 'main' : 'bots',
    ],
    ['让小队协作', '进入 Teams 下的公共讨论，选择“创建任务”，确认要分享的摘要和验收条件。', 'rooms'],
    ['检查交付', live && !seeded ? '在任务会话提交成果与检查依据，由负责人验收指定版本。' : '在任务中推进模拟执行，提交证据，通过复核后验收指定版本。', 'tasks'],
    ['处理需要你决定的事', '查阅申请范围、查看成果，或将事项转给其他负责人。', 'attention'],
    ['验证新策略', '试运行、比较候选版本并决定是否发布。', 'eval'],
  ]
  return (
    <Dialog onClose={close} title={live && !seeded ? '使用指南' : '演示指南'} width={520}>
      <div className="stack">
        <div className="notice">
          {live && !seeded ? '本机服务支持台账核算、任务查询和成员协作。其他请求由团队处理。' : live ? '新对话由 Runtime 处理。标有模拟的操作仅用于体验。' : '这是本地交互原型。回复采用示例规则，执行和外部操作均为模拟。'}按 Ctrl K 搜索，Esc 关闭窗口，Shift
          Enter 在对话中换行。
        </div>
        {steps.map(([h, p, r], i) => (
          <button key={h} className="menu-row help-row" onClick={() => go(r)}>
            <span className="small muted">0{i + 1}</span>
            <span className="grow">
              <strong>{h}</strong>
              <div className="subtle">{p}</div>
            </span>
            <ChevronRight size={16} />
          </button>
        ))}
        <Btn onClick={() => openModal('profile')} icon={UserRoundCog}>
          {live ? '查看服务连接' : '切换身份与重置'}
        </Btn>
      </div>
    </Dialog>
  )
}
function Finder({ close, notify = false }) {
  const { t, user } = useApp(),
    [q, setQ] = useState(''),
    [tab, setTab] = useState('待处理')
  const results = useServerResults(notify, q, t)
  const hits = []
  const add = (type, label, desc, action, avatar) => {
    if ([type, label, desc].join(' ').toLowerCase().includes(q.trim().toLowerCase()))
      hits.push({ type, label, desc, action, avatar })
  }
  if (notify) {
    if (tab === '其他动态') hits.push(...results)
    if (tab === '待处理')
      pendingGrants().forEach((g) =>
        add(
          g.status,
          g.resource,
          g.scope,
          () => {
            commit(() => t.read.push(noticeKey(g)))
            go('permissions', g.id)
          },
          g.subject,
        ),
      )
    if (tab === '其他动态')
      (t.alerts || [])
        .filter((a) => a.user === user.id)
        .forEach((a) =>
          add('提醒', a.title, a.text, () => {
            commit(() => (a.read = true))
            go('routine', a.origin)
          }),
        )
    const items = tab === '待处理' ? attentionItems(t.tasks) : t.tasks
    items
      .filter(canSeeTask)
      .filter((x) => (tab === '待处理' ? needsAttention(x) : x.owner === user.id && !needsAttention(x)))
      .forEach((x) =>
        add(
          x.status,
          x.title,
          x.issue || x.criteria,
          () => {
            commit(() => t.read.push(noticeKey(x)))
            goTask(x)
          },
          x.executor,
        ),
      )
  } else {
    t.tasks
      .filter(canSeeTask)
      .forEach((x) =>
        add('任务', x.title, x.status + ' · ' + person(t, x.executor).name, () => goTask(x), x.executor),
      )
    t.bots
      .filter((x) => availableBot(x, user))
      .forEach((b) => add('Bot', b.name, b.job, () => go(b.id === t.main ? 'main' : 'bot', b.id), b.id))
    t.rooms
      .filter((x) => x.status === '已启用' && (x.members.includes(user.id) || x.owner === user.id))
      .forEach((x) => add('Team', x.name, '公共讨论 · ' + x.job, () => go('room', x.id), x.id))
    t.sessions
      .filter((s) => allowedSession(t, s) && !s.archived && s.messages.length)
      .forEach((s) => {
        const r = t.rooms.some((x) => x.id === s.target)
        add(
          s.taskId ? '任务会话' : '会话',
          s.taskId ? t.tasks.find((q) => q.id === s.taskId).title : s.title,
          person(t, s.target).name + (r ? ' · Team 成员可见' : ' · 私有'),
          () =>
            go(r ? 'room' : s.target === t.main ? 'main' : 'bot', s.target, s.kind === 'public' ? '' : s.id),
          s.target,
        )
      })
    t.artifacts
      .filter((a) => canSeeTask(t.tasks.find((x) => x.id === a.taskId)))
      .forEach((a) => {
        const task = t.tasks.find((q) => q.id === a.taskId)
        add('成果', a.title, 'v' + a.version + ' · ' + a.status + ' · ' + task.title, () => go('artifact', a.id))
      })
    t.assets
      .filter((x) => x.status === '已发布' && (x.scope !== '私有' || x.owner === user.id))
      .forEach((x) => add(x.type, x.title, x.source + ' · ' + x.scope, () => go('assets', x.id)))
    hits.push(...results)
    t.routines.forEach((x) => add('自动化', x.title, x.status, () => go('routine', x.id)))
    Object.entries({ ...names, ...Object.fromEntries(Object.entries(links).map(([k, v]) => [k, v[0]])) })
      .filter(([key]) => !['task', 'artifact', 'routine'].includes(key) && (key !== 'main' || !!t.main))
      .forEach(([key, v]) => add('页面', v, t.name, () => go(key)))
  }
  return (
    <Dialog
      title={notify ? '通知' : '搜索 · ' + t.name}
      onClose={close}
      width={580}
      footer={
        notify && (
          <>
            <Btn
              variant="ghost"
              onClick={async () => {
                if (live) {
                  try { await api('/me/notifications:readAll', { method: 'POST' }) }
                  catch (error) { return toast(error.message) }
                }
                commit(() => {
                  ;(t.alerts || []).filter((a) => a.user === user.id).forEach((a) => (a.read = true))
                  t.read = [
                    ...new Set([
                      ...t.read,
                      ...[...attentionItems(t.tasks).filter(needsAttention), ...pendingGrants()].map(noticeKey),
                    ]),
                  ]
                })
                close()
              }}
            >
              全部标为已读
            </Btn>
            <Btn onClick={() => go('attention')}>打开待办</Btn>
          </>
        )
      }
    >
      <div className="stack">
        {notify ? (
          <Tabs value={tab} onChange={setTab} items={['待处理', '其他动态']} />
        ) : (
          <Search
            value={q}
            data-focus
            onChange={setQ}
            placeholder="搜索 Bot、Team、对话、任务、成果与资产"
            onKeyDown={(e) => {
              if (e.key === 'Enter' && !e.nativeEvent.isComposing) {
                e.preventDefault()
                e.stopPropagation()
                hits[0]?.action()
              }
            }}
          />
        )}
        <div className="hits">
          {hits.map(({ type, label, desc, action, avatar }, i) => (
            <button key={i} className="menu-row" onClick={action}>
              {avatar ? <Avatar id={avatar} size={26} /> : <FileCheck2 size={18} />}
              <span className="grow">
                <strong className="truncate">{label}</strong>
                <span className="truncate subtle">{desc}</span>
              </span>
              <span className="small muted">{type}</span>
              <ChevronRight size={14} />
            </button>
          ))}
          {!hits.length && (
            <Empty
              title={notify ? '暂时没有新事项' : '未找到可查看的内容'}
              description={
                notify ? '需要你确认的事项会集中显示在这里。' : '换个关键词，或确认当前工作空间和身份。'
              }
            />
          )}
        </div>
      </div>
    </Dialog>
  )
}
function Globals() {
  const { modal, alertText } = useApp()
  const M =
    (modal &&
      {
        profile: Profile,
        review: Review,
        help: Help,
        notify: Finder,
        search: Finder,
        task: TaskForm,
        routine: RoutineForm,
        bot: Builder,
        room: Builder,
      }[modal.name]) ||
    ChatDialog
  return (
    <>
      {modal && !['room', 'bot'].includes(modal.name) && (
        <M
          key={modal.name}
          name={modal.name}
          notify={modal.name === 'notify'}
          data={modal.data}
          close={closeModal}
        />
      )}
      <Confirmation />
      {alertText && (
        <div className="toast" role="status">
          {alertText}
        </div>
      )}
    </>
  )
}
function App() {
  const { page, id, sub, user, t, saveError, aside, modal, db } = useApp(),
    [collapsed, setCollapsed] = useState(false)
  const collapse = () => (window.innerWidth <= 900 ? toggleAside() : setCollapsed(!collapsed))
  useEffect(() => {
    const hot = (e) => {
      if (document.querySelector('dialog[open]')) return
      if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'k') {
        e.preventDefault()
        openModal('search')
      }
      if (e.key === 'Escape' && getApp().aside) toggleAside()
    }
    document.addEventListener('keydown', hot)
    return () => document.removeEventListener('keydown', hot)
  }, [])
  useEffect(() => {
    if (!['bot', 'room'].includes(page) || !id) return
    const recent = t.visited?.[user.id] || []
    if (recent[0] !== id)
      commit(() => {
        ;(t.visited ??= {})[user.id] = [id, ...recent.filter((r) => r !== id)].slice(0, 4)
      })
  }, [t.id, user.id, page, id])
  const Component =
    page === 'home'
      ? Home
      : page === 'personal'
        ? UserPreferences
        : ['bot', 'room', 'main'].includes(page)
          ? Chat
          : ['bots', 'rooms'].includes(page)
            ? Directory
            : ['tasks', 'task', 'attention', 'goals', 'artifacts', 'artifact'].includes(page)
              ? Work
              : ['routines', 'routine', 'policies', 'eval', 'evolution', 'assets'].includes(page)
                ? Resources
                : ['teams', 'settings', 'monitor', 'permissions', 'services', 'environments'].includes(page)
                  ? Admin
                  : Overview
  return (
    <div
      className={
        'shell ' +
        (collapsed ? 'collapsed ' : '') +
        (db.preferences?.[user.id]?.dense ? 'dense ' : '') +
        (db.preferences?.[user.id]?.left ? 'same-side ' : '') +
        'page-' +
        page
      }
    >
      <Rail collapse={collapse} />
      <main className="main-area">
        <Bar collapse={collapse} collapsed={collapsed} />
        {saveError && (
          <div className="shell-warning" role="alert">
            {saveError}
            {live && <button className="link" onClick={() => flushWorkbench().catch(() => {})}>重试同步</button>}
          </div>
        )}
        {(user.role === 'viewer' || t.status !== '已启用') && (
          <div className="shell-warning">
            {user.role === 'viewer'
              ? '当前为观察员，仅能浏览获准内容。'
              : '工作空间' + t.status + '，新工作已暂停。'}
            <button
              className="link"
              onClick={() => (user.role === 'viewer' ? openModal('profile') : go('settings'))}
            >
              {user.role === 'viewer' ? '切换身份' : '查看设置'}
            </button>
          </div>
        )}
        {['room', 'bot'].includes(modal?.name) ? (
          <Builder key={modal.name} name={modal.name} data={modal.data} close={closeModal} />
        ) : (
          <Component key={[t.id, user.id, page, id, sub].join('/')} />
        )}
      </main>
      <Globals />
    </div>
  )
}
function Start({ error }) {
  const [name, setName] = useState('')
  const [failure, setFailure] = useState(error)
  const [pending, setPending] = useState(false)
  async function create(e) {
    e.preventDefault()
    setPending(true)
    try {
      await createFirstWorkspace(name.trim())
    } catch (e) {
      setFailure(e.message)
      setPending(false)
    }
  }
  return (
    <main className="start-workbench stack">
      <div className="wordmark"><span className="v5brand">Cimi</span> Teams</div>
      {!error && <Accounts />}
      {failure ? (
        <>
          <h2>暂时无法打开工作台</h2>
          <p role="alert">{failure}</p>
          <Btn onClick={() => location.reload()}>重新连接</Btn>
        </>
      ) : (
        <form className="stack" onSubmit={create}>
          <h2>创建第一个工作空间</h2>
          <input aria-label="工作空间名称" placeholder="工作空间名称" value={name} maxLength={64} onChange={(e) => setName(e.target.value)} />
          <button type="submit" className="btn primary" disabled={pending || !name.trim()}>创建工作空间</button>
        </form>
      )}
    </main>
  )
}

const root = createRoot(document.getElementById('root'))
boot().then((ready) => root.render(ready === false ? <Start /> : <App />))
  .catch((error) => root.render(<Start error={error.message} />))
