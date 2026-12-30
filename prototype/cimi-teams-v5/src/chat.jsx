import { live } from './live/api'
import { nativeHandoffs } from './live/TeamHandoff.jsx'
import { useTeamConsult } from './live/TeamHandoffConsult.jsx'
import { downloadAttachment, watchConversation } from './live/messages'
import React, { useRef, useEffect, useState, useLayoutEffect } from 'react'
import {
  ArrowUp,
  ArrowUpRight,
  ChevronRight,
  ChevronDown,
  Paperclip,
  AtSign,
  PanelRight,
  SquareCheckBig,
  Square,
  SlidersHorizontal,
  Check,
  X,
  FileText,
  ClipboardList,
  Quote,
  RotateCw,
  Share2,
  BookOpen,
  UserPlus,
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
  modes,
  toast,
  teamTasks,
  taskChatId,
  openTeamTask,
} from './store'
import { Btn, IconBtn, Status, Avatar, Avatars, Empty, Picker, Member } from './ui'
import { TaskPanel } from './workDetail'
import { handleTaskMessage } from './workData'
import { LinkExpert, SuggestedAction, TeamHandoff } from './chatV5Cards'
import {
  canRead,
  assistantSource,
  canJoin,
  botVisible,
  isRoom,
  isLive,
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
import { TeamThreads, TaskIntro, TaskLink } from './teamChat'
export { ChatDialog, newSession }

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
    const tasks = (
      team
        ? teamTasks(t, s.target).filter((q) => !q.secret)
        : t.tasks.filter((q) => canSeeTask(q) && (s.target === t.main || q.executor === s.target))
    ).filter((q) => !c.taskId || q.id === c.taskId)
    return (
      <div className="chat-card">
        {!tasks.length && <p className="subtle">暂无可查看的任务</p>}
        {tasks.slice(0, team ? tasks.length : 5).map((q) => (
          <button className="menu-row" key={q.id} onClick={() => openTeamTask(q)}>
            <Avatar id={q.executor} size={22} />
            <span className="grow">
              <span className="truncate">{q.title}</span>
              <small className="subtle">{q.issue || q.nodes?.find((n) => !n.done)?.title || ''}</small>
            </span>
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
  if (c.type === 'handoff') return <TeamHandoff card={c} session={s} message={msg} />
  if (c.type === 'expert')
    return (
      <LinkExpert s={s} msg={msg} card={c}>
        <Btn onClick={() => go('bot', bot.id)} disabled={!isLive(bot)}>
          开始对话
        </Btn>
        <Btn
          variant="ghost"
          disabled={viewer || !isLive(bot)}
          onClick={() => taskFrom(t, s, { executor: bot.id, title: s.title, context: '' })}
        >
          创建任务
        </Btn>
      </LinkExpert>
    )
  if (['memory', 'append', 'consult'].includes(c.type) || (c.type === 'task' && !c.done))
    return <SuggestedAction s={s} card={c} />
  if (c.type === 'task' && c.done && (!canSeeTask(linkedTask) || (linkedTask.secret && isRoom(t, s.target))))
    return null
  if (linkedTask && linkedTask.executor === s.target && s.messages.some((m) => m.taskLink === c.done))
    return null
  const label = { room: '团队', bot: 'Bot', task: '任务', routine: '自动化' }[c.type]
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
            <p>{c.skills.join('、') || '未绑定技能'} · A1 只读</p>
          ) : (
            <div className="row">
              <span className="muted">执行方</span>
              <Member id={c.executor} />
            </div>
          )}
          <div className="row">
            <Btn size="sm" variant="primary" disabled={viewer} onClick={open}>
              {c.type === 'task' && s.kind === 'public' ? '查看建议' : '编辑并确认' + label}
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
  const scrollKey = ['v5-thread', t.id, user.id, s.id].join('.')
  useLayoutEffect(() => {
    const box = ref.current
    return () => {
      if (box)
        try {
          sessionStorage.setItem(
            scrollKey,
            JSON.stringify({ offset: box.scrollTop, last: s.messages.at(-1)?.id }),
          )
        } catch {}
    }
  }, [scrollKey])
  useLayoutEffect(() => {
    const box = ref.current
    if (!box) return
    const gap = box.scrollHeight - box.clientHeight
    const startAtTop =
      initial.current && !s.running && s.messages.length <= 5 && !s.taskId && isRoom(t, s.target)
    box.scrollTop = gap < 48 || startAtTop ? 0 : box.scrollHeight
    if (initial.current)
      try {
        const stored = JSON.parse(sessionStorage.getItem(scrollKey))
        if (stored?.last && s.messages.some((x) => x.id === stored.last)) box.scrollTop = stored.offset
      } catch {}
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
        {!s.messages.length && !task && s.target === t.main && (
          <div className="chat-start personal-greeting">
            <Avatar id={t.main} size={52} />
            <h2>我是{person(t, t.main).name}，你的私人助理</h2>
            <p>在{t.name}里，我可以帮你整理进度、联系专家或组建团队。</p>
            <div className="row wrap">
              {examples.map(([name, value]) => (
                <Btn
                  key={name}
                  size="sm"
                  onClick={() => {
                    update({ text: value })
                    focus()
                  }}
                  disabled={viewer}
                >
                  {name}
                </Btn>
              ))}
            </div>
            <small>仅你可见 · 向他人转发前会先请你确认</small>
          </div>
        )}
        {!s.messages.length && !task && s.target !== t.main && (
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
          const openTaskPane = (tab) => {
            task.viewTab = tab
            window.dispatchEvent(new CustomEvent('task-pane', { detail: tab }))
          }
          if (system && !m.taskPanel)
            return (
              <div className="thread-system" key={m.id}>
                {m.text}
              </div>
            )
          return (
            <article key={m.id} data-message={m.remoteId} className={'message ' + (me ? 'mine' : '')}>
              <Avatar id={m.author} size={32} />
              <div className="grow">
                <div className="message-meta row">
                  <strong>{me ? '我' : system ? '系统' : person(t, m.author).name}</strong>
                  {agent && <small>Bot</small>}
                  <time>{m.time?.slice(-5)}</time>
                </div>
                {m.quote && <blockquote>{m.quote}</blockquote>}
                <div className="message-text">{m.text}</div>
                {!!task && m.taskPanel && (
                  <button className="link" onClick={() => openTaskPane(m.taskPanel)}>
                    {m.taskAction || '查看详情'} <ArrowUpRight size={14} />
                  </button>
                )}
                {m.files?.map((f) =>
                  live && m.remoteId && Number.isInteger(f.id) ? (
                    <button
                      key={f.id}
                      type="button"
                      className="file-tag"
                      aria-label={'下载 ' + f.name}
                      onClick={() => downloadAttachment(s, m, f)}
                    >
                      <Paperclip size={14} />
                      {f.name}
                    </button>
                  ) : (
                    <span key={f.id} className="file-tag">
                      <Paperclip size={14} />
                      {f.name}
                    </span>
                  ),
                )}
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
                    <Btn
                      size="sm"
                      icon={FileText}
                      onClick={() => (task ? openTaskPane('files') : go('artifact', m.artifactId))}
                    >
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
                    {!task && !isRoom(t, s.target) && (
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
                    {!task &&
                      !m.card &&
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
            {s.sendError || (live ? '已停止等待，原消息已保留。' : '回复已中断，原消息已保留。')}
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
export async function readMessageFiles(input, attachments) {
  const items = Array.from(input.files)
  input.value = ''
  const arr = []
  for (const f of items) {
    if (f.size > 1024 * 1024) {
      toast('单个附件限 1 MB 以内，未添加 ' + f.name)
      continue
    }
    const selected = [...attachments, ...arr]
    if (live && (selected.length >= 8 || selected.reduce((n, item) => n + item.size, f.size) > 2097152)) {
      toast('单条消息最多 8 个附件，总计不超过 2 MB')
      continue
    }
    try {
      const bytes = live
        ? await new Promise((resolve, reject) => {
            const reader = new FileReader()
            reader.onload = () => resolve(reader.result.split(',')[1])
            reader.onerror = () => reject(reader.error)
            reader.readAsDataURL(f)
          })
        : undefined
      const text = /text|json/.test(f.type) ? (await f.text()).slice(0, 4096) : ''
      arr.push({ bytes, id: uid(), name: f.name, size: f.size, text })
    } catch {
      toast('无法读取附件 ' + f.name)
    }
  }
  return arr
}

function Composer({ s, draft, update, submit, input, home }) {
  const { t, user, viewer, db } = useApp(),
    file = useRef(null)
  const target = person(t, s.target),
    room = isRoom(t, s.target)
  const [menu, setMenu] = useState(false)
  const text = draft.text || ''
  const blocked =
    (s.target === t.main && !s.taskId && !assistantSource(t, user.id)) ||
    viewer ||
    !isLive(target) ||
    (s.taskId && t.tasks.find((q) => q.id === s.taskId)?.archived)
  const attachments = draft.files || [],
    refs = draft.refs || []
  const teamMembers = room
    ? [
        ...target.members,
        ...s.guests,
        ...(s.taskId ? t.tasks.find((q) => q.id === s.taskId)?.invites || [] : []),
      ]
    : []
  const consult = useTeamConsult(t, room ? target : null, s, draft, update)
  const partners = nativeHandoffs
    ? consult.partners
    : room ? t.rooms.filter((r) => target.partnerIds?.includes(r.id) && isLive(r)) : []
  const deliver = () => {
    if (!consult.route(text)) submit(text)
  }
  const members = (
    room
      ? [...t.members, ...t.bots, ...(t.tempBots || []), ...partners].filter(
          (x) => teamMembers.includes(x.id) || partners.includes(x),
        )
      : t.bots.filter((b) => botVisible(b, user.id))
  ).filter((x) => x.id !== s.target && x.id !== user.id && (!x.status || isLive(x)))
  const people = members.filter(
    (x) => !text.includes('@') || x.name.includes(text.split('@').at(-1).split(' ')[0]),
  )
  function change(val) {
    update({ text: val })
    setMenu(/@[^\s@]*$/.test(val))
  }
  function mention(a) {
    if (a.offer && nativeHandoffs) {
      update({ text: text.replace(/@[^\s@]*$/, '') + '@' + a.name + ' ', consultName: a.name })
      setMenu(false)
      input.current?.focus()
      return
    }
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
    const added = await readMessageFiles(e.target, attachments)
    if (added.length) update({ files: [...attachments, ...added] })
  }
  const removable = (title, remove) => (
    <button className="file-tag" key={title} onClick={remove} title={'移除 ' + title}>
      <span className="truncate">{title}</span>
      <X size={13} />
    </button>
  )
  return (
    <div className={'composer ' + (home ? 'composer-home' : '')}>
      {consult.panel}
      {menu && (
        <div className="mention-popup panel">
          {people.map((m) => (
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
              <span className="subtle truncate">
                {partners.includes(m) ? (m.offer && !m.offer.pinned ? '已授权团队 · 确认后咨询' : '常用协作团队 · 确认后咨询') : m.job}
              </span>
            </button>
          ))}
          {!people.length && <div className="pad subtle">未找到可提及的成员</div>}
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
          if (
            e.key === 'Enter' &&
            !e.shiftKey &&
            (!db.preferences?.[user.id]?.ctrl || e.ctrlKey || e.metaKey)
          ) {
            e.preventDefault()
            if (menu && people.length) mention(people[0])
            else if (!s.running) deliver()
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
                {s.mode === '协作'
                  ? '共同推进'
                  : s.mode === '自治'
                    ? '自动执行'
                    : s.mode === '咨询'
                      ? '只讨论'
                      : '仅评审'}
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
                  {['共同推进', '自动执行', '只讨论', '仅评审'][i]}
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
          title={s.running ? (live ? '停止等待' : '停止回复') : '发送消息'}
          aria-label={s.running ? (live ? '停止等待' : '停止回复') : '发送消息'}
          onClick={() => (s.running ? stop(s) : deliver())}
        >
          {s.running ? <Square size={14} fill="currentColor" /> : <ArrowUp size={21} strokeWidth={2.2} />}
        </button>
      </div>
    </div>
  )
}

export default function Chat() {
  const { t, user, page, id, sub, viewer, db } = useApp()
  const key = page === 'main' ? t.main : id
  const subject = person(t, key),
    room = isRoom(t, key)
  const task = sub
    ? t.tasks.find((q) => taskChatId(q) === sub && q.executor === key && q.status !== '草稿' && canSeeTask(q))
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
  const [panel, setPanel] = useState(() => {
    const prefs = db.preferences?.[user.id]?.panel
    if (
      task &&
      ((task.viewTab && task.viewTab !== 'graph') || ['待审批', '待验收', '待复核', '失败'].includes(task.status))
    )
      return '任务图'
    if (prefs === '收起' || (prefs !== '展开' && window.innerWidth <= 1220)) return ''
    return task ? '任务图' : room ? '任务' : prefs === '展开' ? '上下文' : ''
  })
  useEffect(() => {
    const reveal = () => setPanel('任务图')
    window.addEventListener('task-pane', reveal)
    return () => window.removeEventListener('task-pane', reveal)
  }, [])
  const input = useRef()
  const panelTrigger = useRef(null)
  const panelWasOpen = useRef(!!panel)
  useLayoutEffect(() => {
    if (!panel && panelWasOpen.current && document.activeElement === document.body)
      panelTrigger.current?.focus()
    panelWasOpen.current = !!panel
  }, [panel])
  const list = t.sessions.filter((x) => x.target === key && canRead(t, x))
  const otherSource = (session) =>
    live && key === t.main && !session.taskId && session.boundTarget &&
    session.boundTarget !== assistantSource(t, user.id)?.id
  const s = sub
    ? list.find((x) => x.id === sub && (!x.taskId || task)) ||
      (task && !t.sessions.some((x) => x.id === sub) && canRead(t, blank) ? blank : null)
    : room
      ? list.find((x) => x.kind === 'public')
      : list.find((x) => !x.past && !x.taskId && !otherSource(x)) || blank

  useEffect(() => {
    if (live) return watchConversation(t, s)
  }, [t, s, s?.remoteId, task?.conversationId])

  if (
    !key ||
    !subject.status ||
    (page === 'room' && !room) ||
    (page === 'bot' && room) ||
    !s ||
    (!room && !botVisible(subject, user.id)) ||
    (room && !canJoin(subject, user.id) && !s?.guests?.includes(user.id) && !task)
  )
    return (
      <Empty title="当前身份无法查看此对话" description="会话可能已归档，或你不在可见范围内。">
        <Btn onClick={() => go('home')}>返回工作台</Btn>
      </Empty>
    )
  const dk = privateKey(s, user),
    draft = t.drafts[dk] || {}
  const update = (patch) =>
    commit(() => {
      ensureSession(t, s)
      t.drafts[dk] = { ...t.drafts[dk], ...patch }
    })
  const submit = (text) => {
    if (
      otherSource(s) || (key === t.main && !task && !assistantSource(t, user.id)) ||
      viewer ||
      !isLive(subject) ||
      task?.archived ||
      s.running ||
      (!text.trim() && !draft.files?.length)
    )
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
    input.current?.focus()
    const partner =
      room &&
      t.rooms.find((r) => subject.partnerIds?.includes(r.id) && isLive(r) && msg.text.includes('@' + r.name))
    if (task && (!live || task.sample) && !partner && handleTaskMessage(t, task, s, msg)) return
    respond(t, s, msg)
  }
  const editor = <Composer s={s} draft={draft} update={update} submit={submit} input={input} home={false} />
  const members = room ? [...subject.members, ...s.guests] : []
  const show = (tab) => setPanel(panel === tab ? '' : tab)
  return (
    <div className="conversation">
      <div className="thread-column">
        <div className="chat-toolbar between">
          {task && !room ? (
            <button className="row thread-title" onClick={() => go(key === t.main ? 'main' : 'bot', key)}>
              <ChevronRight style={{ transform: 'rotate(180deg)' }} size={15} />
              <span className="truncate">{task.title}</span>
            </button>
          ) : room ? (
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
                <Btn
                  size="sm"
                  icon={ClipboardList}
                  onClick={() => {
                    task.viewTab = 'manage'
                    window.dispatchEvent(new CustomEvent('task-pane', { detail: 'manage' }))
                  }}
                >
                  任务管理
                </Btn>
                <IconBtn
                  ref={panelTrigger}
                  label={panel ? '收起任务详情' : '显示任务详情'}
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
                  创建任务
                </Btn>
                <IconBtn
                  ref={panelTrigger}
                  label="协作详情"
                  icon={PanelRight}
                  onClick={() => setPanel(panel ? '' : room ? '任务' : '上下文')}
                />
              </>
            )}
          </div>
        </div>
        <Thread task={task} s={s} update={update} draft={draft} focus={() => input.current?.focus()} />
        <div className="thread-bottom">
          {key === t.main && !task && !assistantSource(t, user.id) && (
            <div className="notice">
              当前助理不可用。
              <button className="link" onClick={() => go('personal')}>
                更换 Bot
              </button>{' '}
              或从工作台直接选择其他人。
            </div>
          )}
          {otherSource(s) ? (
            <div className="notice">此对话属于原助理 {person(t, s.boundTarget).name}，历史记录和草稿已保留。
              <Btn size="sm" onClick={() => newSession(key)}>与当前助理新建对话</Btn>
            </div>
          ) : editor}
          <div className="chat-foot">
            {task
              ? '仅在当前任务会话中讨论'
              : room
                ? s.kind === 'public'
                  ? '团队成员可见 · 创建任务前由你确认'
                  : '历史讨论'
                : otherSource(s) ? '私有对话 · 只读'
                : key === t.main && assistantSource(t, user.id)?.id !== t.main
                  ? '私有对话 · ' + (assistantSource(t, user.id)?.name || '助理不可用')
                  : '私有对话'}
            {' · '}
            {db.preferences?.[user.id]?.ctrl
              ? 'Ctrl / ⌘ + Enter 发送'
              : live && !task?.sample
                ? 'Shift + Enter 换行'
                : '模拟回复与执行'}
          </div>
        </div>
      </div>
      {panel && task && (
        <TaskPanel
          task={task}
          close={() => setPanel('')}
          quote={(text) => {
            update({ text: [draft.text, text].filter(Boolean).join('\n') })
            input.current?.focus()
          }}
        />
      )}
      {panel && !task && <Inspector s={s} tab={panel} setTab={setPanel} draft={draft} update={update} />}
    </div>
  )
}
