import React, { useRef, useEffect, useState, useLayoutEffect } from 'react'
import {
  ArrowUp,
  ArrowRight,
  ArrowUpRight,
  ChevronRight,
  ChevronDown,
  Plus,
  Paperclip,
  AtSign,
  FolderOpen,
  UsersRound,
  UserRoundPlus,
  PanelRight,
  Search as SearchIcon,
  Send,
  MessagesSquare,
  CornerDownLeft,
  UserRoundSearch,
  SquareCheckBig,
  ChartNoAxesCombined,
  Square,
  SquarePlus,
  SlidersHorizontal,
  Waypoints,
  Check,
  X,
  FileText,
  FileCheck2,
  Clock3,
  ClipboardList,
  Layers,
  MessageCircle,
  Quote,
  RotateCw,
  Share2,
  BookOpen,
  Ellipsis,
  UserPlus,
  Settings,
  LockKeyhole,
  ListFilter,
  Workflow,
  MousePointerClick,
  Files,
  ClipboardCheck,
  CheckCheck,
  Info,
  Headphones,
  Bot,
  LayoutGrid,
  NotebookPen,
  BriefcaseBusiness,
  Network,
} from 'lucide-react'
import {
  useApp,
  uid,
  commit,
  now,
  person,
  go,
  openModal,
  canSeeTask,
  makeSession,
  ask,
  modes,
  toast,
  teamTasks,
  taskChatId,
  openTeamTask,
  closeModal,
} from './store'
import {
  Btn,
  IconBtn,
  Status,
  Avatar,
  Avatars,
  Empty,
  Dialog,
  Picker,
  Member,
  Tabs,
  Field,
  Search,
} from './ui'
import { Landscape } from './art'
import { HomeActivity } from './activity'
import {
  canRead,
  isRoom,
  isLive,
  toSession,
  taskFrom,
  chatSummary,
  privateKey,
  ensureSession,
  respond,
  stop,
  examples,
  newSession,
} from './conversation'
import { ChatDialog, Inspector } from './chatPanels'
import './chat.css'
import { TeamThreads, TeamTaskPanel, TaskIntro, TaskLink } from './teamChat'
export { ChatDialog, newSession }

function Welcome({ children, start }) {
  const { user, viewer, t, admin } = useApp()
  const actions = [
    [UserRoundSearch, '寻找专家', () => start(examples[0][1])],
    [Bot, '创建 Bot', () => openModal('bot')],
    [UsersRound, '创建 Team', () => openModal('room')],
    [SquareCheckBig, '委托任务', () => openModal('task')],
    [ChartNoAxesCombined, '查看进展', () => start(examples[4][1])],
  ]
  return (
    <div className="home-scroll">
      <div className="home">
        <div className="home-hero">
          <div className="hello">
            <h1>你好，{user.name}</h1>
            <p>今天想和团队一起完成什么？</p>
          </div>
          <Landscape />
        </div>
        {children}
        {!viewer && (
          <div className={'quick-row ' + (admin ? '' : 'limited')}>
            {actions
              .filter(([, title]) => admin || title !== '创建 Bot')
              .map(([Icon, title, act]) => (
                <button key={title} onClick={act}>
                  <Icon size={16} />
                  {title}
                </button>
              ))}
          </div>
        )}
        <HomeActivity />
      </div>
    </div>
  )
}

function Card({ card: c, s, msg }) {
  const { t, viewer, user, admin } = useApp()
  const closed = c.cancelled || c.done
  function linkCard(item) {
    commit(() => {
      c.done = item.id
      c.result = item.name || item.title
    })
  }
  const bot = person(t, c.executor)
  const linkedTask = c.type === 'task' && c.done && t.tasks.find((q) => q.id === c.done)
  const open = () => {
    if (linkedTask) return openTeamTask(linkedTask)
    if (c.done) return go(c.type, c.done)
    if (c.type === 'task')
      return taskFrom(t, s, { title: c.title, executor: c.executor, onCreated: linkCard })
    if (c.type === 'routine')
      return openModal('routine', { title: c.title, executor: c.executor, onCreated: linkCard })
    openModal(c.type, { initial: c, onCreated: linkCard })
  }
  if (c.type === 'progress') {
    const team = isRoom(t, s.target)
    const tasks = team ? teamTasks(t, s.target) : t.tasks.filter(canSeeTask)
    return (
      <div className="chat-card">
        {!tasks.length && <p className="subtle">暂无可查看的任务</p>}
        {tasks.slice(0, team ? tasks.length : 5).map((q) => (
          <button className="menu-row" key={q.id} onClick={() => openTeamTask(q)}>
            <Avatar id={q.executor} size={22} />
            <span className="truncate grow">{q.title}</span>
            <Status value={q.status} />
            <ChevronRight size={15} />
          </button>
        ))}
        {!team && (
          <Btn variant="link" onClick={() => go('tasks')}>
            全部协作任务
          </Btn>
        )}
      </div>
    )
  }
  if (c.type === 'expert')
    return (
      <div className="chat-card stack">
        <div className="row">
          <Avatar id={c.executor} size={38} />
          <div className="grow">
            <strong>{bot.name}</strong>
            <p className="subtle">{bot.job}</p>
          </div>
          <Status value={bot.status || '不可用'} />
        </div>
        <div className="row wrap">
          <Btn variant="primary" disabled={!isLive(bot)} onClick={() => go('bot', bot.id)}>
            开始对话
          </Btn>
          <Btn
            disabled={viewer || !isLive(bot)}
            onClick={() => taskFrom(t, s, { executor: bot.id, title: s.title })}
          >
            委托任务
          </Btn>
          <Btn variant="ghost" onClick={() => openModal('details', { id: bot.id })}>
            查看详情
          </Btn>
        </div>
      </div>
    )
  if (c.type === 'task' && c.done && (!canSeeTask(linkedTask) || (linkedTask.secret && isRoom(t, s.target))))
    return null
  if (linkedTask && linkedTask.executor === s.target && s.messages.some((m) => m.taskLink === c.done))
    return null
  const label = { room: ' Team', bot: 'Bot', task: '任务', routine: '自动化' }[c.type]
  return (
    <div className="chat-card stack">
      <div className="between">
        <strong>{c.result || c.name || c.title}</strong>
        <span className="subtle">
          {c.cancelled ? '已取消' : c.done ? '已创建' : c.type === 'task' ? '下一步建议' : label + '草稿'}
        </span>
      </div>
      {!closed && (
        <>
          {c.members ? (
            <div className="row wrap">
              {c.members.map((id) => (
                <Member key={id} id={id} />
              ))}
              <span className="muted"> · {c.strategy}</span>
            </div>
          ) : c.type === 'bot' ? (
            <p>{c.skills.join('、')} · A1 只读</p>
          ) : (
            <div className="row">
              <span className="muted">执行方</span>
              <Member id={c.executor} />
            </div>
          )}
          <div className="row">
            <Btn size="sm" variant="primary" disabled={viewer || (c.type === 'bot' && !admin)} onClick={open}>
              {c.type === 'bot' && !admin
                ? '需要管理员创建'
                : c.type === 'task' && s.kind === 'public'
                  ? '查看建议'
                  : '编辑并确认' + label}
            </Btn>
            <Btn
              size="sm"
              variant="ghost"
              disabled={viewer}
              onClick={() => commit(() => (c.cancelled = true))}
            >
              取消
            </Btn>
          </div>
        </>
      )}
      {c.done && (
        <Btn size="sm" onClick={open}>
          打开{label}
          <ArrowUpRight size={14} />
        </Btn>
      )}
    </div>
  )
}
function Thread({ s, task, draft, update, focus }) {
  const { t, user, viewer } = useApp(),
    ref = useRef(),
    initial = useRef(true)
  const [showLatest, setLatest] = useState(false)
  useLayoutEffect(() => {
    const box = ref.current
    if (!box) return
    const gap = box.scrollHeight - box.clientHeight
    const startAtTop =
      initial.current && !s.running && s.messages.length <= 5 && !s.taskId && isRoom(t, s.target)
    box.scrollTop = gap < 48 || startAtTop ? 0 : box.scrollHeight
    setLatest(gap - box.scrollTop > 120)
    initial.current = false
  }, [s.id, s.messages.length, s.running])
  return (
    <div
      className="thread"
      ref={ref}
      onScroll={(e) => {
        const b = e.currentTarget
        setLatest(b.scrollHeight - b.scrollTop - b.clientHeight > 120)
      }}
    >
      <div className="thread-inner" aria-live="polite">
        {task && <TaskIntro task={task} />}
        {!s.messages.length && task && (
          <div className="thread-system">这是独立任务会话，消息仅在这里显示。试试问「现在进度如何？」</div>
        )}
        {!s.messages.length && !task && (
          <div className="chat-start">
            <Avatar id={s.target} size={52} />
            <h2>{person(t, s.target).name}</h2>
            <p>{person(t, s.target).job}</p>
            <small>
              {isRoom(t, s.target)
                ? '这里是 Team 的公共讨论区。直接聊天或 @ 成员，确定目标后再创建任务。'
                : '仅你可见。对话转为任务时可选择共享内容。'}
            </small>
          </div>
        )}
        {s.messages.map((m, i) => {
          if (m.taskLink) return <TaskLink key={m.id} message={m} target={s.target} />
          const me = m.author === user.id,
            system = m.author === 'system',
            agent = t.bots.some((b) => b.id === m.author)
          if (system)
            return (
              <div className="thread-system" key={m.id}>
                {m.text}
              </div>
            )
          return (
            <article key={m.id} className={'message ' + (me ? 'mine' : '')}>
              <Avatar id={m.author} size={32} />
              <div className="grow">
                <div className="message-meta row">
                  <strong>{me ? '我' : person(t, m.author).name}</strong>
                  {agent && <small>Bot</small>}
                  <time>{m.time?.slice(-5)}</time>
                </div>
                {m.quote && <blockquote>{m.quote}</blockquote>}
                <div className="message-text">{m.text}</div>
                {m.files?.map((f) => (
                  <span key={f.id} className="file-tag">
                    <Paperclip size={14} />
                    {f.name}
                  </span>
                ))}
                {m.refs?.map((f) => (
                  <span key={f} className="file-tag">
                    <BookOpen size={14} />
                    {f}
                  </span>
                ))}
                {m.artifactId &&
                  t.artifacts.some(
                    (a) => a.id === m.artifactId && canSeeTask(t.tasks.find((q) => q.id === a.taskId)),
                  ) && (
                    <Btn size="sm" icon={FileText} onClick={() => go('artifact', m.artifactId)}>
                      打开成果
                    </Btn>
                  )}
                {m.card && <Card card={m.card} s={s} msg={m} />}
                {!viewer && (
                  <div className="message-tools row">
                    <button
                      onClick={() => {
                        update({ quote: m.text })
                        focus()
                      }}
                    >
                      <Quote size={13} />
                      引用
                    </button>
                    {!isRoom(t, s.target) && (
                      <button onClick={() => openModal('share', { s, text: m.text })}>
                        <Share2 size={13} />
                        分享到 Team
                      </button>
                    )}
                    {!task && !m.card && agent && (
                      <button onClick={() => taskFrom(t, s, { context: m.text })}>
                        <SquareCheckBig size={13} />
                        转为任务
                      </button>
                    )}
                    {!m.card &&
                      !s.running &&
                      agent &&
                      i === s.messages.length - 1 &&
                      s.messages.some((x) => x.author === user.id) && (
                        <button
                          onClick={() =>
                            respond(
                              t,
                              s,
                              s.messages.findLast((x) => x.author === user.id),
                            )
                          }
                        >
                          <RotateCw size={13} />
                          重试
                        </button>
                      )}
                  </div>
                )}
              </div>
            </article>
          )
        })}
        {s.running && (
          <div className="row muted">
            <RotateCw size={15} className="spin" />
            正在整理回复…
          </div>
        )}
        {s.stopped && (
          <div className="row muted">
            回复已中断，原消息已保留。
            <Btn
              size="sm"
              disabled={viewer}
              onClick={() =>
                respond(
                  t,
                  s,
                  s.messages.find((m) => m.id === s.stopped),
                )
              }
            >
              继续
            </Btn>
          </div>
        )}
      </div>
      {showLatest && (
        <div className="latest">
          <button onClick={() => (ref.current.scrollTop = ref.current.scrollHeight)}>
            <ArrowUp size={14} />
            最新消息
          </button>
        </div>
      )}
    </div>
  )
}
function Composer({ s, draft, update, submit, input, home }) {
  const { t, user, viewer } = useApp(),
    file = useRef(null)
  const target = person(t, s.target),
    room = isRoom(t, s.target)
  const [menu, setMenu] = useState(false)
  const text = draft.text || ''
  const blocked = viewer || !isLive(target) || (s.taskId && t.tasks.find((q) => q.id === s.taskId)?.archived)
  const attachments = draft.files || [],
    refs = draft.refs || []
  const members = (
    room ? [...t.members, ...t.bots].filter((x) => [...target.members, ...s.guests].includes(x.id)) : t.bots
  ).filter((x) => x.id !== s.target && x.id !== user.id && (!x.status || isLive(x)))
  const people = members.filter(
    (x) => !text.includes('@') || x.name.includes(text.split('@').at(-1).split(' ')[0]),
  )
  function change(val) {
    update({ text: val })
    setMenu(/@[^\s@]*$/.test(val))
  }
  function mention(a) {
    change(text.replace(/@[^\s@]*$/, '') + '@' + a.name + ' ')
    input.current?.focus()
  }
  useLayoutEffect(() => {
    const ta = input.current
    if (ta) {
      ta.style.height = 'auto'
      ta.style.height = Math.min(150, ta.scrollHeight) + 'px'
    }
  }, [text, home])
  const attach = async (e) => {
    const items = Array.from(e.target.files)
    e.target.value = ''
    const arr = []
    for (const f of items) {
      if (f.size > 1024 * 1024) {
        toast('示例附件限 1 MB 以内，未添加 ' + f.name)
        continue
      }
      arr.push({
        id: uid(),
        name: f.name,
        size: f.size,
        text: /text|json/.test(f.type) ? (await f.text()).slice(0, 4096) : '',
      })
    }
    update({ files: [...attachments, ...arr] })
  }
  const removable = (title, remove) => (
    <button className="file-tag" key={title} onClick={remove} title={'移除 ' + title}>
      <span className="truncate">{title}</span>
      <X size={13} />
    </button>
  )
  return (
    <div className={'composer ' + (home ? 'composer-home' : '')}>
      {menu && (
        <div className="mention-popup panel">
          {(people.length ? people : members).map((m) => (
            <button
              key={m.id}
              className="menu-row"
              onMouseDown={(e) => {
                e.preventDefault()
              }}
              onClick={() => mention(m)}
            >
              <Avatar id={m.id} size={22} />
              {m.name}
              <span className="subtle truncate">{m.job}</span>
            </button>
          ))}
          {!members.length && <div className="pad subtle">暂无可邀请的成员</div>}
        </div>
      )}
      {(draft.quote || refs.length > 0 || attachments.length > 0 || s.ref) && (
        <div className="draft-files row wrap">
          {draft.quote && removable('引用 · ' + draft.quote, () => update({ quote: '' }))}
          {attachments.map((f) =>
            removable(f.name, () => update({ files: attachments.filter((x) => x !== f) })),
          )}
          {refs.map((f) => removable(f, () => update({ refs: refs.filter((x) => x !== f) })))}
          {s.ref && removable(s.ref, () => commit(() => (s.ref = '')))}
        </div>
      )}
      <textarea
        rows={1}
        ref={input}
        aria-label="输入消息"
        placeholder={
          blocked
            ? '当前身份或工作区为只读'
            : home
              ? '描述目标，或输入 @ 指定成员…'
              : room
                ? s.taskId
                  ? '在本任务中发消息，或询问进度…'
                  : s.kind === 'public'
                    ? '发到公共讨论，输入 @ 提及成员…'
                    : '发送消息，输入 @ 邀请成员…'
                : '发消息给 ' + target.name + '…'
        }
        value={text}
        disabled={blocked}
        onChange={(e) => change(e.target.value)}
        onBlur={() => setMenu(false)}
        onKeyDown={(e) => {
          if (e.nativeEvent.isComposing || e.keyCode === 229) return
          if (e.key === 'Escape') setMenu(false)
          if (e.key === 'Enter' && !e.shiftKey) {
            e.preventDefault()
            if (menu && people.length) mention(people[0])
            else if (!s.running) submit(text)
          }
        }}
      />
      <div className="composer-tools between">
        <div className="row tool-group">
          <input type="file" ref={file} hidden multiple onChange={attach} aria-label="选择本地附件" />
          <IconBtn
            label="添加附件"
            icon={Paperclip}
            size={18}
            disabled={blocked}
            onClick={() => file.current.click()}
          />
          <IconBtn
            label="提及成员"
            icon={AtSign}
            size={18}
            disabled={blocked}
            onClick={() => {
              input.current.focus()
              change(text.replace(/@$/, '') + '@')
            }}
          />
          <IconBtn
            label="添加上下文"
            icon={BookOpen}
            size={18}
            disabled={blocked}
            onClick={() => openModal('context', { s, draft, update })}
          />
          <i className="tool-divider" />
          <Picker
            up={!home}
            className="mode-switch"
            label={
              <>
                <SlidersHorizontal size={15} />
                {s.mode}模式
                <ChevronDown size={13} />
              </>
            }
          >
            {modes.map((m, i) => (
              <button
                key={m}
                disabled={blocked}
                onClick={() =>
                  commit(() => {
                    ensureSession(t, s)
                    s.mode = m
                  })
                }
              >
                <span className="grow">
                  {m}模式
                  <div className="subtle">
                    {['与 Bot 共同完善', '在授权范围内推进', '仅给出分析和建议', '复核已有成果'][i]}
                  </div>
                </span>
                {m === s.mode && <Check />}
              </button>
            ))}
          </Picker>
        </div>
        <button
          className="send"
          disabled={blocked || (!s.running && !text.trim() && !attachments.length)}
          title={s.running ? '停止回复' : '发送消息'}
          aria-label={s.running ? '停止回复' : '发送消息'}
          onClick={() => (s.running ? stop(s) : submit(text))}
        >
          {s.running ? <Square size={14} fill="currentColor" /> : <ArrowUp size={21} strokeWidth={2.2} />}
        </button>
      </div>
    </div>
  )
}

export default function Chat() {
  const { t, user, page, id, sub, viewer } = useApp()
  const key = page === 'main' ? t.main : id
  const subject = person(t, key),
    room = isRoom(t, key)
  const task =
    room && sub
      ? t.tasks.find(
          (q) => taskChatId(q) === sub && q.executor === key && q.status !== '草稿' && canSeeTask(q),
        )
      : null
  const [blank] = useState(() =>
    task
      ? {
          ...makeSession(key, user.id, task.title),
          kind: 'task',
          taskId: task.id,
          id: taskChatId(task),
          strategy: task.strategy,
          mode: task.mode,
        }
      : makeSession(key, user.id),
  )
  const [panel, setPanel] = useState(() => (task && window.innerWidth > 1220 ? '任务图' : ''))
  const input = useRef()
  const list = t.sessions.filter((x) => x.target === key && canRead(t, x))
  const s = sub
    ? list.find((x) => x.id === sub && (!x.taskId || task)) || (task ? blank : null)
    : room
      ? list.find((x) => x.kind === 'public')
      : list.find((x) => !x.past) || blank

  if (
    !key ||
    !subject.status ||
    (page === 'room' && !room) ||
    (page === 'bot' && room) ||
    !s ||
    (room && !subject.members.includes(user.id) && !s?.guests?.includes(user.id))
  )
    return (
      <Empty title="当前身份无法查看此对话" description="会话可能已归档，或你不在可见范围内。">
        <Btn onClick={() => go('overview')}>返回工作概览</Btn>
      </Empty>
    )
  const home = page === 'main' && !s.messages.length
  const dk = privateKey(s, user),
    draft = t.drafts[dk] || {}
  const update = (patch) =>
    commit(() => {
      ensureSession(t, s)
      t.drafts[dk] = { ...t.drafts[dk], ...patch }
    })
  const submit = (text) => {
    if (viewer || !isLive(subject) || task?.archived || s.running || (!text.trim() && !draft.files?.length))
      return
    const msg = { ...draft, id: uid(), author: user.id, time: now(), text: text.trim() || '请查看附件' }
    commit(() => {
      ensureSession(t, s)
      s.messages.push(msg)
      s.updated = now()
      s.past = false
      if (!task && (s.title === '新对话' || s.title === '新专题')) s.title = msg.text.slice(0, 32)
      delete t.drafts[dk]
    })
    respond(t, s, msg)
    input.current?.focus()
  }
  const editor = <Composer s={s} draft={draft} update={update} submit={submit} input={input} home={home} />
  if (home)
    return (
      <Welcome
        start={(prompt) => {
          if (draft.text || draft.files?.length || draft.refs?.length) {
            update({ text: [draft.text, prompt].filter(Boolean).join('\n') })
            input.current?.focus()
          } else submit(prompt)
        }}
      >
        {editor}
      </Welcome>
    )
  const members = room ? [...subject.members, ...s.guests] : []
  const show = (tab) => setPanel(panel === tab ? '' : tab)
  return (
    <div className="conversation">
      <div className="thread-column">
        <div className="chat-toolbar between">
          {room ? (
            <TeamThreads s={s} team={subject} task={task} />
          ) : (
            <button className="row thread-title" onClick={() => openModal('history', { target: key })}>
              <span className="truncate">{s.title}</span>
              <ChevronDown size={14} />
            </button>
          )}
          <div className="row chat-actions">
            {task ? (
              <>
                <Btn size="sm" icon={ClipboardList} onClick={() => go('task', task.id)}>
                  任务详情
                </Btn>
                <IconBtn
                  label={panel ? '收起任务图' : '显示任务图'}
                  icon={PanelRight}
                  onClick={() => show('任务图')}
                />
              </>
            ) : (
              <>
                {room ? (
                  <>
                    <button className="room-people" aria-label="查看成员" onClick={() => show('成员')}>
                      <Avatars ids={members} max={3} size={21} />
                    </button>
                    <Btn variant="ghost" size="sm" onClick={() => openModal('strategy', { s })}>
                      {s.strategy || subject.strategy}
                      <ChevronDown size={13} />
                    </Btn>
                  </>
                ) : (
                  <Btn
                    variant="ghost"
                    icon={UserPlus}
                    size="sm"
                    onClick={() => openModal('share', { s, text: chatSummary(s) })}
                    disabled={viewer}
                  >
                    邀请协作
                  </Btn>
                )}
                <Btn
                  size="sm"
                  icon={SquareCheckBig}
                  disabled={viewer || !isLive(subject)}
                  onClick={() => taskFrom(t, s)}
                >
                  {room ? '创建任务' : '发起任务'}
                </Btn>
                <IconBtn
                  label="协作详情"
                  icon={PanelRight}
                  onClick={() => setPanel(panel ? '' : room ? '成员' : '上下文')}
                />
              </>
            )}
          </div>
        </div>
        <Thread task={task} s={s} update={update} draft={draft} focus={() => input.current?.focus()} />
        <div className="thread-bottom">
          {editor}
          <div className="chat-foot">
            {task
              ? '仅在当前任务会话中讨论'
              : room
                ? s.kind === 'public'
                  ? '仅本小队成员可见 · 聊天不会自动创建任务'
                  : '专题讨论'
                : '私有对话'}
            　·　模拟回复与执行
          </div>
        </div>
      </div>
      {panel && task && <TeamTaskPanel task={task} close={() => setPanel('')} />}
      {panel && !task && <Inspector s={s} tab={panel} setTab={setPanel} draft={draft} update={update} />}
    </div>
  )
}
