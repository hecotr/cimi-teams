import { live, standalone } from './live/api'
import { attentionId, attentionItems } from './live/attention'
import React, { useRef, useState } from 'react'
import {
  ArrowUp,
  Paperclip,
  ChevronDown,
  ChevronRight,
  ListPlus,
  Search,
  FileText,
  PanelRightClose,
  Clock3,
  Check,
  X,
  Sparkles,
  FolderOpen,
  CalendarClock,
  ClipboardCheck,
  Activity,
  ShieldCheck,
  MessagesSquare,
  CheckCheck,
  NotebookPen,
  Plus,
  Copy,
  Trash2,
  ArrowRight,
  LayoutDashboard,
} from 'lucide-react'
import { Avatar, Btn, IconBtn, Dialog, Empty, Page, Tabs } from './ui'
import { AdminNav } from './admin'
import { Landscape } from './art'
import {
  availableBot,
  canSeeTask,
  commit,
  go,
  openModal,
  person,
  uid,
  now,
  toast,
  useApp,
  ask,
  openTeamTask,
} from './store'
import { needsAttention, newestFirst, terminal } from './workData'
import { pendingGrants } from './work'
import { goTask } from './activity'
import * as Conversation from './conversation'
import { readMessageFiles } from './chat'
function WorkDigest() {
  const { t, user } = useApp()
  const tasks = t.tasks.filter((q) => canSeeTask(q) && !q.archived).sort(newestFirst())
  const todo = [
    ...attentionItems(tasks).filter(needsAttention),
    ...pendingGrants().map((g) => ({ ...g, grant: true, executor: g.subject, title: g.resource })),
  ]
  const active = tasks.filter(
    (q) =>
      !terminal(q) &&
      !todo.some((x) => (x.attentionSource || x) === q) &&
      (q.owner === user.id ||
        q.allowed?.includes(user.id) ||
        q.nodes.some((n) => n.assignee === user.id) ||
        person(t, q.executor).members?.includes(user.id)),
  )
  return (
    <aside className="digest">
      <section>
        <div className="between">
          <h2>待我处理 {todo.length > 0 && <em>{todo.length}</em>}</h2>
          <button className="tiny-link" onClick={() => go('attention')}>
            全部 <ChevronRight size={13} />
          </button>
        </div>
        {todo.slice(0, 3).map((q) => (
          <button key={attentionId(q)} className="digest-line decision" onClick={() => goTask(q)}>
            <span className={'todo-badge ' + (q.status === '待验收' ? 'accept' : '')}>
              {q.status === '待验收' ? <ClipboardCheck size={17} /> : <ShieldCheck size={17} />}
            </span>
            <span className="grow">
              <b>{q.attentionSource ? q.approval.title : q.title}</b>
              <small>
                <span>{q.status}</span> · {person(t, q.executor).name}
              </small>
            </span>
            <ChevronRight size={14} />
          </button>
        ))}
        {!todo.length && (
          <p className="quiet">
            <CheckCheck size={17} /> 暂时没有待处理事项
          </p>
        )}
      </section>
      <section>
        <div className="between">
          <h2>继续工作</h2>
          <button className="tiny-link" onClick={() => go('tasks')}>
            全部 <ChevronRight size={13} />
          </button>
        </div>
        {active.slice(0, 5).map((q) => (
          <button key={q.id} className="digest-line" onClick={() => openTeamTask(q)}>
            <Avatar size={28} id={q.executor} />
            <span className="grow">
              <b>{q.title}</b>
              <small>
                {person(t, q.executor).name}　<i className={q.status === '执行中' ? 'live' : ''} />
                {q.status}
              </small>
            </span>
          </button>
        ))}
        {!active.length && <p className="quiet">新任务会在这里显示</p>}
      </section>
      <button className="digest-more" onClick={() => go('overview')}>
        <LayoutDashboard size={15} /> 工作概览 <ArrowRight size={14} />
      </button>
    </aside>
  )
}

export default function Home() {
  const { t, user, db, viewer } = useApp(),
    dk = 'desk:' + user.id
  const draft = t.drafts[dk] || {},
    { body = '', target = '', refs = [], files = [] } = draft
  const [menu, popup] = useState(''),
    [filter, search] = useState(''),
    [kind, select] = useState('全部')
  const field = useRef(null), input = useRef(null)
  const [reading, setReading] = useState(false)
  const save = (patch) =>
    commit(() => {
      t.drafts[dk] = { ...t.drafts[dk], ...patch }
    })
  const bots = t.bots.filter((b) => availableBot(b, user)),
    teams = t.rooms.filter(
      (r) => r.status === '已启用' && (r.owner === user.id || r.members.includes(user.id)),
    )
  const room = teams.find((r) => r.id === target),
    chosen = room || bots.find((b) => b.id === target)
  const auto = Conversation.assistantSource(t, user.id) && bots.find((b) => b.id === t.main)
  const assets = t.assets.filter((x) => x.status === '已发布' && (x.scope !== '私有' || x.owner === user.id))
  const greeting =
    new Date().getHours() < 6
      ? '你好'
      : new Date().getHours() < 12
        ? '上午好'
        : new Date().getHours() < 18
          ? '下午好'
          : '晚上好'
  const changeMenu = (key) => {
    search('')
    select('全部')
    popup(key === menu ? '' : key)
  }
  function send() {
    if (!body.trim() || viewer || reading) return
    if (live && files.some((f) => f.bytes == null)) return toast('草稿缺少附件原件，请移除后重新添加')
    const receiver = target ? chosen : auto
    if (!receiver) return toast('当前接收方不可用，请重新选择 Bot 或 Team')
    if (Conversation.fromHome(receiver.id, body.trim(), { files, refs, auto: !target }))
      commit(() => delete t.drafts[dk])
  }
  function choose(key) {
    save({ target: key })
    popup('')
    field.current?.focus()
  }
  const list = (kind === 'Bots' ? bots : kind === 'Teams' ? teams : [...teams, ...bots]).filter((x) =>
    (x.name + x.job).toLowerCase().includes(filter.trim().toLowerCase()),
  )
  const assetList = assets.filter((x) => x.title.includes(filter.trim()))
  const greetingName = db.preferences?.[user.id]?.name || user.name
  return (
    <div className={'home-work ' + (db.hideActivity ? 'wide' : '')}>
      <div
        className="home-main"
        onKeyDown={(e) => {
          if (e.key === 'Escape') popup('')
        }}
      >
        <div className="home-stage">
          <div className="greeting">
            <h1>
              {greeting}，{greetingName}
            </h1>
            <p>今天想和团队一起做点什么？</p>
          </div>
          <div className="summit">
            <Landscape />
          </div>
          <div className="desk-box">
            {menu && <button className="desk-away" aria-label="关闭选择" onClick={() => popup('')} />}
            {(refs.length > 0 || files.length > 0) && (
              <div className="row wrap home-refs">
                {refs.map((x) => (
                  <button key={x} onClick={() => save({ refs: refs.filter((v) => v !== x) })}>
                    {x}
                    <X size={13} />
                  </button>
                ))}
                {files.map((x) => (
                  <button key={x.id} onClick={() => save({ files: files.filter((v) => v.id !== x.id) })}>
                    {x.name}
                    <X size={13} />
                  </button>
                ))}
              </div>
            )}
            <textarea
              ref={field}
              disabled={viewer}
              value={body}
              aria-label="输入工作内容"
              placeholder={
                room
                  ? '发送到' + room.name + '的公共讨论…'
                  : chosen
                    ? '向' + chosen.name + '发送消息…'
                    : '描述你的需求，或直接选择 Bot 和团队…'
              }
              onChange={(e) => save({ body: e.target.value })}
              onKeyDown={(e) => {
                if (
                  e.key === 'Enter' &&
                  !e.shiftKey &&
                  !e.nativeEvent.isComposing &&
                  (!db.preferences?.[user.id]?.ctrl || e.ctrlKey || e.metaKey)
                ) {
                  e.preventDefault()
                  send()
                }
              }}
            />
            <div className="between desk-tools">
              <div className="row">
                <button
                  className={'target-pick ' + (target ? 'chosen' : '')}
                  aria-expanded={menu === '选择接收方'}
                  onClick={() => changeMenu('选择接收方')}
                >
                  {chosen ? <Avatar id={target} size={20} /> : <Sparkles size={16} />}
                  <span className="truncate">{chosen?.name || (target ? '需重新选择' : '自动选择')}</span>
                  <ChevronDown size={14} />
                </button>
                <i />
                <IconBtn label="添加附件" icon={Paperclip} disabled={reading || viewer} onClick={() => input.current.click()} />
                <input
                  hidden
                  type="file"
                  ref={input}
                  multiple
                  disabled={reading || viewer}
                  onChange={async (e) => {
                    if (!live && e.target.files.length + files.length > 6) {
                      e.target.value = ''
                      return toast('演示最多保留 6 份附件')
                    }
                    setReading(true)
                    try {
                      const added = await readMessageFiles(e.target, files)
                      const remaining = t.drafts[dk]?.files || []
                      if (added.length) save({ files: [...remaining, ...added] })
                    } finally {
                      setReading(false)
                    }
                  }}
                />
                <IconBtn label="引用资源" icon={FolderOpen} onClick={() => changeMenu('引用资源')} />
              </div>
              <button
                aria-label="发送"
                onClick={send}
                disabled={viewer || reading || !body.trim()}
                className="desk-send"
              >
                <ArrowUp size={20} />
              </button>
            </div>
            {menu && (
              <div className="desk-pop">
                <div className="row">
                  <Search size={16} />
                  <input
                    autoFocus
                    placeholder={menu === '引用资源' ? '搜索可用资源' : '搜索 Bot 或团队'}
                    aria-label={menu}
                    value={filter}
                    onChange={(e) => search(e.target.value)}
                  />
                </div>
                {menu !== '引用资源' && (
                  <Tabs value={kind} onChange={select} items={['全部', 'Bots', 'Teams']} />
                )}
                <div className="desk-items">
                  {menu === '引用资源' ? (
                    <>
                      {assetList.map((x) => {
                        const ref = x.title + ' · v' + x.version + ' · ' + x.source
                        return (
                          <button
                            key={x.id}
                            onClick={() => {
                              save({
                                refs: refs.includes(ref) ? refs.filter((v) => v !== ref) : refs.concat(ref),
                              })
                              popup('')
                            }}
                          >
                            <FileText size={17} />
                            <span className="grow">{ref}</span>
                            {refs.includes(ref) && <Check size={15} />}
                          </button>
                        )
                      })}
                      {!assetList.length && <p className="quiet">没有匹配的资源</p>}
                    </>
                  ) : (
                    <>
                      {kind === '全部' && !filter && (
                        <button onClick={() => choose('')} disabled={!auto}>
                          <Sparkles size={19} />
                          <span className="grow">
                            自动选择 <small>交给 Main Bot 协调</small>
                          </span>
                          {!target && <Check size={16} />}
                        </button>
                      )}
                      {list.map((x) => (
                        <button key={x.id} onClick={() => choose(x.id)}>
                          <Avatar id={x.id} size={24} />
                          <span className="grow truncate">
                            {x.name}
                            <small>{x.members ? ' · 公共讨论' : ' · 私聊'}</small>
                          </span>
                          {x.id === target && <Check size={16} />}
                        </button>
                      ))}
                      {!list.length && <p className="quiet">没有匹配的 Bot 或团队</p>}
                    </>
                  )}
                </div>
              </div>
            )}
          </div>
          {target && (
            <small className="destination">
              {room ? '团队成员可见 · 公共讨论' : chosen ? '仅你与此 Bot 可见' : '接收方已不可用'}
            </small>
          )}
          <div className="quick-start">
            <button
              onClick={() => {
                save({ body: '我参与的任务进展怎么样了？' })
                field.current?.focus()
              }}
            >
              <Activity size={15} />
              查进度
            </button>
            <button
              disabled={viewer}
              onClick={() => openModal('task', { title: body, executor: target, context: refs.join('、') })}
            >
              <ListPlus size={16} />
              创建任务
            </button>
            <button disabled={viewer} onClick={() => openModal('routine', { title: body, executor: target })}>
              <CalendarClock size={15} />
              安排自动化
            </button>
          </div>
        </div>
      </div>
      {!db.hideActivity && <WorkDigest />}
    </div>
  )
}

export function Review({ close }) {
  const { t, user, page, id, sub } = useApp(),
    [body, write] = useState('')
  const context = t.tasks.find((x) => ('task-' + x.id === sub || x.id === id) && canSeeTask(x))
  const pane = {
    graph: '任务图',
    people: '成员',
    overview: '概览',
    verify: '文件与成果',
    files: '文件与成果',
    context: '上下文',
    manage: '任务管理',
    events: '动态',
  }
  const title = [
    t.name,
    document.title.replace(/ · Cimi Teams.*$/, ''),
    context?.title,
    context?.status,
    sub.startsWith('task-') && pane[context?.viewTab || 'graph'],
  ]
    .filter(Boolean)
    .join(' / ')
  const rows = (t.feedback || []).filter((x) => x.user === user.id)
  const content = rows.map((x) => x.time + '　' + x.at + '\n' + x.body).join('\n\n')
  const [fallback, show] = useState(false)
  return (
    <Dialog title="我的反馈" onClose={close} width={480} className="side-drawer">
      <div className="stack">
        <span className="subtle">{title}</span>
        <textarea
          data-focus
          value={body}
          onChange={(e) => write(e.target.value)}
          placeholder="这里用起来怎么样？记下问题或建议…"
        />
        <div className="between">
          <small className="muted">{standalone ? '保存到当前空间的个人反馈' : '仅保存在当前浏览器'}</small>
          <Btn
            disabled={!body.trim()}
            variant="primary"
            onClick={() => {
              commit(() =>
                (t.feedback ??= []).unshift({
                  id: uid(),
                  user: user.id,
                  time: now(),
                  at: title,
                  body: body.trim(),
                  path: location.hash,
                }),
              )
              write('')
            }}
          >
            保存反馈
          </Btn>
        </div>
        <div className="between">
          <h3>当前工作空间 · {rows.length}</h3>
          <Btn
            icon={Copy}
            disabled={!content}
            onClick={async () => {
              try {
                await navigator.clipboard.writeText(content)
                toast('已复制反馈')
              } catch {
                show(true)
              }
            }}
          >
            复制全部
          </Btn>
        </div>
        {fallback && <textarea value={content} readOnly onFocus={(e) => e.target.select()} />}
        {rows.map((r) => (
          <div className="review-item" key={r.id}>
            <div className="between">
              <small>
                {r.time}　{r.at}
              </small>
              <IconBtn
                label="移除反馈"
                icon={Trash2}
                onClick={() =>
                  ask(
                    '移除这条反馈？',
                    r.body,
                    () => commit(() => (t.feedback = t.feedback.filter((x) => x !== r))),
                    '移除',
                    true,
                  )
                }
              />
            </div>
            <p>{r.body}</p>
          </div>
        ))}
      </div>
    </Dialog>
  )
}

function AssistantPreference() {
  const { t, user } = useApp()
  const options = t.bots.filter((b) => availableBot(b, user))
  const bot = t.bots.find((b) => b.id === t.main)
  const current = t.assistantSources?.[user.id] || t.main
  const [selected, select] = useState(current)
  const [carry, include] = useState(false)
  const dest = options.find((b) => b.id === selected)
  const memory = bot?.personalMemory?.[user.id]
  const count = memory?.items?.length || 0
  if (!bot) return null
  function change() {
    if (!dest || current === selected) return
    commit(() => {
      const backup = ((t.assistantNotes ??= {})[user.id] ??= {})
      backup[current] = memory || { enabled: false, items: [] }
      const saved = backup[selected] || { enabled: false, items: [] }
      const next =
        carry && count
          ? { enabled: memory.enabled, items: [...new Set([...saved.items, ...memory.items])] }
          : saved
      ;(bot.personalMemory ??= {})[user.id] = next
      for (const session of t.sessions) {
        if (session.target === t.main && session.userId === user.id && !session.taskId)
          session.boundTarget ??= current
      }
      ;(t.assistantSources ??= {})[user.id] = selected
    })
    include(false)
    toast('私人助理已更换，原会话和任务保持不变')
  }
  return (
    <div className="stack">
      <label className="field">
        Main Bot 使用的 Bot · {t.name}
        <select
          aria-label="私人助理来源"
          value={selected}
          onChange={(e) => {
            select(e.target.value)
            include(false)
          }}
        >
          {!options.some((b) => b.id === current) && (
            <option value={current} disabled>
              原 Bot 不可用，请重新选择
            </option>
          )}
          {options.map((b) => (
            <option key={b.id} value={b.id}>
              {b.name} · {b.job}
            </option>
          ))}
        </select>
      </label>
      {selected !== current ? (
        <div className="notice stack">
          <strong>更换为{dest?.name}</strong>
          <p>
            原有会话和任务留在私人助理中。只使用所选 Bot
            的定义，不会读取它的独立对话或继承工具授权。切回时可恢复之前的记忆。
          </p>
          <label className="row">
            <input
              type="checkbox"
              checked={carry}
              disabled={!count}
              onChange={(e) => include(e.target.checked)}
            />
            带入当前助理的 {count} 条个人记忆
          </label>
          {carry && (
            <ul>
              {memory.items.map((text, i) => (
                <li key={i}>{text}</li>
              ))}
            </ul>
          )}
          <div className="row">
            <Btn variant="primary" onClick={change}>
              确认更换
            </Btn>
            <Btn
              onClick={() => {
                select(current)
                include(false)
              }}
            >
              取消
            </Btn>
          </div>
        </div>
      ) : (
        <p className="subtle">只影响我在本工作空间的私人助理。手动指定 Bot 或 Team 仍会直接发送。</p>
      )}
    </div>
  )
}
export function UserPreferences() {
  const { db, user, t } = useApp(),
    prefs = db.preferences?.[user.id] || {}
  const set = (p) =>
    commit(() => {
      ;(db.preferences ??= {})[user.id] = { ...prefs, ...p }
    })
  return (
    <Page
      title="个人偏好"
      desc="显示偏好跟随当前身份。会话、资源与通知按工作空间分别保存。"
      actions={<Btn onClick={() => go('settings')}>返回设置</Btn>}
    >
      <AdminNav />
      <div className="personal-fields stack">
        <h2>外观与会话</h2>
        <label className="field">
          工作台称呼
          <input
            value={prefs.name || ''}
            placeholder={user.name}
            onChange={(e) => set({ name: e.target.value.slice(0, 12) })}
          />
        </label>
        {Object.entries({
          left: '我的消息也显示在左侧',
          dense: '紧凑导航',
          ctrl: '使用 Ctrl / ⌘ + Enter 发送消息',
        }).map(([k, l]) => (
          <label className="row" key={k}>
            <input type="checkbox" checked={!!prefs[k]} onChange={() => set({ [k]: !prefs[k] })} />
            {l}
          </label>
        ))}
        <label className="field">
          桌面右侧详情
          <select value={prefs.panel || '跟随屏幕'} onChange={(e) => set({ panel: e.target.value })}>
            {['跟随屏幕', '展开', '收起'].map((x) => (
              <option key={x}>{x}</option>
            ))}
          </select>
        </label>
        <div className="row">
          <Btn
            onClick={() =>
              commit(() => {
                if (db.preferences) delete db.preferences[user.id]
              })
            }
          >
            恢复默认偏好
          </Btn>
        </div>
        <hr />
        <h2>通知与私人助理</h2>
        <AssistantPreference key={t.id + user.id} />
        <label className="row">
          <input
            type="checkbox"
            checked={!!t.quiet?.[user.id]}
            onChange={() => commit(() => ((t.quiet ??= {})[user.id] = !t.quiet?.[user.id]))}
          />
          免打扰 · 仅关闭通知红点，仍保留待办
        </label>
        <label className="field">
          私人助理的工作摘要 · {t.name}
          <select
            value={t.briefs?.[user.id] || '关闭'}
            onChange={(e) => commit(() => ((t.briefs ??= {})[user.id] = e.target.value))}
          >
            {['关闭', '每天', '每周'].map((x) => (
              <option key={x}>{x}</option>
            ))}
          </select>
        </label>
        {t.briefs?.[user.id] && t.briefs[user.id] !== '关闭' && (
          <Btn onClick={() => Conversation.fromHome(t.main, '我参与的任务进展怎么样了？', {})}>
            预览工作摘要
          </Btn>
        )}
        <Btn icon={NotebookPen} onClick={() => openModal('review')}>
          查看我的反馈
        </Btn>
      </div>
    </Page>
  )
}
