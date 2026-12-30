import React, { useEffect, useState } from 'react'
import {
  Check,
  Star,
  Pencil,
  Archive,
  Trash2,
  History,
  FileText,
  Plus,
  X,
  BookOpen,
  Settings2,
  ArrowUpRight,
} from 'lucide-react'
import {
  useApp,
  commit,
  person,
  go,
  openModal,
  canSeeTask,
  postToTeam,
  openTeamTask,
  ask,
  toast,
  allowedSession,
} from './store'
import { Btn, IconBtn, Status, Empty, Dialog, Member, Tabs, Field, Search } from './ui'
import { InfoDialog } from './directory'
import { TeamRoster } from './chatV5People'
import { MemoryList } from './chatV5Cards'
import { strategies } from './store'
import { FilePanel } from './resources'
import {
  isRoom,
  isLive,
  toSession,
  chatLink,
  ensureSession,
  newSession,
  canJoin,
  enqueueMessage,
} from './conversation'
import { live } from './live/api'

function HistoryDialog({ data: { target }, close }) {
  const { t, user, sub, viewer, admin } = useApp()
  const [q, filter] = useState(''),
    [tab, select] = useState('最近'),
    [edit, rename] = useState(''),
    [title, setTitle] = useState('')
  const teamChat = isRoom(t, target)
  const list = t.sessions.filter(
    (s) =>
      s.target === target &&
      !s.taskId &&
      allowedSession(t, s) &&
      (tab === '已归档' ? s.archived : !s.archived && (tab === '最近' || s.star)) &&
      (s.title + ' ' + s.messages.map((m) => m.text).join(' ')).includes(q),
  )
  const act = (s, del) =>
    ask(
      del ? '删除这段会话？' : s.archived ? '恢复对话？' : '归档对话？',
      del
        ? '此操作会移除当前演示中的会话内容和未发送草稿。已创建的独立任务与成果仍然保留。'
        : '本次变更对所有会话参与者生效，不会中断已发起的任务。',
      () => {
        commit(() => {
          if (del) {
            t.sessions = t.sessions.filter((a) => a.id !== s.id)
            Object.keys(t.drafts)
              .filter((k) => k.startsWith(s.id + '-'))
              .forEach((k) => delete t.drafts[k])
          } else s.archived = !s.archived
        })
        go(chatLink(t, target), target)
      },
      del ? '删除' : s.archived ? '恢复' : '归档',
      del,
    )
  return (
    <Dialog
      title={person(t, target).name + (teamChat ? ' · 讨论记录' : ' · 对话历史')}
      onClose={close}
      width={620}
      footer={
        <Btn
          variant="primary"
          icon={Plus}
          onClick={() => newSession(target)}
          disabled={viewer || (teamChat && !canJoin(person(t, target), user.id))}
        >
          {teamChat ? '创建任务 · 先讨论' : '新对话'}
        </Btn>
      }
    >
      <div className="stack">
        <Search value={q} onChange={filter} placeholder="搜索会话标题与消息" data-focus />
        <Tabs items={['最近', '收藏', '已归档']} value={tab} onChange={select} />
        {list.length ? (
          <div>
            {list.map((s) => (
              <div key={s.id} className="list-row session-entry">
                {edit === s.id ? (
                  <>
                    <input className="grow" value={title} onChange={(e) => setTitle(e.target.value)} />
                    <Btn
                      disabled={!title.trim()}
                      onClick={() => {
                        commit(() => (s.title = title.trim()))
                        rename('')
                      }}
                    >
                      保存
                    </Btn>
                    <IconBtn label="取消重命名" icon={X} onClick={() => rename('')} />
                  </>
                ) : (
                  <>
                    <button className="grow" disabled={s.archived} onClick={() => toSession(t, s)}>
                      <span className="grow">
                        <strong className="truncate">{s.title}</strong>
                        <span className="subtle truncate">
                          {s.kind === 'public' ? '固定 · ' : ''}
                          {s.updated} · {s.messages.length} 条消息
                        </span>
                      </span>
                    </button>
                    {!viewer && s.kind !== 'public' && (s.userId === user.id || admin) && (
                      <div className="row">
                        {!s.archived && (
                          <>
                            <IconBtn
                              label={s.star ? '取消收藏' : '收藏对话'}
                              icon={Star}
                              className={s.star ? 'fav' : ''}
                              onClick={() => commit(() => (s.star = !s.star))}
                            />
                            <IconBtn
                              label="重命名"
                              icon={Pencil}
                              onClick={() => {
                                rename(s.id)
                                setTitle(s.title)
                              }}
                            />
                          </>
                        )}
                        <IconBtn
                          label={s.archived ? '恢复对话' : '归档对话'}
                          icon={s.archived ? History : Archive}
                          onClick={() => act(s, false)}
                        />
                        <IconBtn label="删除对话" icon={Trash2} onClick={() => act(s, true)} />
                      </div>
                    )}
                  </>
                )}
              </div>
            ))}
          </div>
        ) : (
          <Empty title="没有匹配的对话" description="试试其他关键词。" />
        )}
      </div>
    </Dialog>
  )
}
function ShareDialog({ data: { s, text }, close }) {
  const { t, user } = useApp()
  const list = t.rooms.filter((r) => canJoin(r, user.id) && isLive(r))
  const [where, set] = useState(list[0]?.id || 'new'),
    [value, edit] = useState(text || '')
  const [pending, setPending] = useState(null)
  // Keep the modal over the destination until the message is acknowledged or available for retry.
  const ready = pending && (pending.msg.remoteId || !pending.s.running)
  useEffect(() => {
    if (ready && pending.t === t) toSession(t, pending.s)
  }, [ready, pending, t])
  const send = () => {
    if (pending) return
    if (where === 'new') return openModal('room', { initial: { members: [s.target] }, shareText: value })
    if (!list.some((r) => r.id === where)) return toast('请选择可访问的 Team')
    if (live) return setPending(enqueueMessage(where, value))
    commit(() => postToTeam(t, where, user.id, value.trim()), '分享已确认摘要至 ' + person(t, where).name)
    go('room', where)
  }
  return (
    <Dialog
      title="分享到公共讨论"
      onClose={pending ? () => toSession(t, pending.s) : close}
      footer={
        <>
          <Btn onClick={close} disabled={!!pending}>
            取消
          </Btn>
          <Btn variant="primary" onClick={send} disabled={!!pending || !value.trim()}>
            {pending ? '正在分享…' : where === 'new' ? '配置 Team' : '分享并开始讨论'}
          </Btn>
        </>
      }
    >
      <div className="stack">
        <Field label="分享范围">
          <select disabled={!!pending} value={where} onChange={(e) => set(e.target.value)}>
            {list.map((x) => (
              <option key={x.id} value={x.id}>
                {x.name} · {x.members.length} 位成员
              </option>
            ))}
            <option value="new">创建新 Team</option>
          </select>
        </Field>
        {where !== 'new' && (
          <div className="row wrap">
            {person(t, where).members.map((m) => (
              <Member id={m} key={m} />
            ))}
          </div>
        )}
        <Field label="共享摘要">
          <textarea
            rows={5}
            value={value}
            disabled={!!pending}
            onChange={(e) => edit(e.target.value)}
            placeholder="输入希望带入团队讨论的结论"
          />
        </Field>
        <div className="notice">
          只有上面的文字会发到所选 Team 的公共讨论，所有成员可见。原始私聊、附件和授权保持私有。
        </div>
      </div>
    </Dialog>
  )
}
function ContextDialog({ data: { s, draft, update }, close }) {
  const { t } = useApp(),
    assets = t.assets.filter((a) => a.status === '已发布' && ['知识', '经验', '指令'].includes(a.type))
  const [refs, set] = useState(draft.refs || []),
    [ref, edit] = useState(s.ref || '')
  return (
    <Dialog
      title="选择上下文"
      onClose={close}
      footer={
        <>
          <Btn onClick={close}>取消</Btn>
          <Btn
            variant="primary"
            onClick={() => {
              update({ refs })
              commit(() => (s.ref = ref))
              close()
            }}
          >
            应用引用
          </Btn>
        </>
      }
    >
      <div className="stack">
        <Field label="关联工作对象（可选）">
          <input
            value={ref}
            onChange={(e) => edit(e.target.value)}
            placeholder="项目、仓库、工单编号或文档地址"
          />
        </Field>
        <h3>工作空间可见的资料</h3>
        {assets.map((a) => (
          <button
            key={a.id}
            className="menu-row"
            aria-pressed={refs.includes(a.title + ' · v' + a.version + ' · ' + a.source)}
            onClick={() =>
              set(
                refs.includes(a.title + ' · v' + a.version + ' · ' + a.source)
                  ? refs.filter((f) => f !== a.title + ' · v' + a.version + ' · ' + a.source)
                  : [...refs, a.title + ' · v' + a.version + ' · ' + a.source],
              )
            }
          >
            <BookOpen size={17} />
            <span className="grow">
              <strong>
                {a.title} · v{a.version}
              </strong>
              <p className="subtle">
                {a.source} · {a.scope} · {a.updated}
              </p>
            </span>
            {refs.includes(a.title + ' · v' + a.version + ' · ' + a.source) && (
              <Check size={18} color="var(--active)" />
            )}
          </button>
        ))}
        {!assets.length && <Empty title="没有可引用的已发布知识" />}
        <div className="notice">
          工作对象与当前会话关联。下一条消息只附带勾选的资料引用，查看正文仍需原有权限。
        </div>
      </div>
    </Dialog>
  )
}
function StrategyDialog({ data: { s }, close }) {
  const { t, admin, viewer } = useApp(),
    x = person(t, s.target)
  const [current, set] = useState(s.strategy || x.strategy),
    [save, saveDefault] = useState(false),
    [response, setResponse] = useState(s.response || x.response || '保守')
  const list = strategies.map(
    (name) => t.policies.find((p) => p.name === name && p.status === '已发布') || { id: name, name },
  )
  return (
    <Dialog
      title="协作模式"
      onClose={close}
      footer={
        <>
          <Btn onClick={close}>取消</Btn>
          <Btn
            variant="primary"
            disabled={viewer || (current === 'Leader 协调' && !x.leader)}
            onClick={() => {
              commit(
                () => {
                  ensureSession(t, s)
                  s.strategy = current
                  s.response = response
                  if (save) {
                    x.strategy = current
                    x.response = response
                  }
                },
                '更换' + (save ? '小队默认' : '本次讨论') + '策略为' + current,
              )
              close()
            }}
          >
            应用模式
          </Btn>
        </>
      }
    >
      <div className="stack">
        <Field label={'当前会话 · 默认采用' + x.strategy}>
          <select
            value={current}
            onChange={(e) => {
              set(e.target.value)
              setResponse(list.find((p) => p.name === e.target.value)?.response || '保守')
            }}
          >
            {list.map((p) => (
              <option key={p.id}>{p.name}</option>
            ))}
          </select>
        </Field>
        <div className="notice">
          {current === 'Leader 协调' && !x.leader
            ? '请在团队设置中先指定 Leader Bot。'
            : list.find((p) => p.name === current)?.rule || '按当前参与成员及授权安排分工。'}
        </div>
        <Field label="发言规则">
          <select value={response} onChange={(e) => setResponse(e.target.value)}>
            {['静默', '保守', '主动'].map((k) => (
              <option key={k}>{k}</option>
            ))}
          </select>
        </Field>
        {admin && (
          <label className="row">
            <input type="checkbox" checked={save} onChange={(e) => saveDefault(e.target.checked)} />
            同时设为团队默认值
          </label>
        )}
        <p className="subtle">
          {save ? '当前讨论和新任务采用该模式。' : '仅本次讨论采用该模式。'}已有任务和操作权限保持不变。
        </p>
      </div>
    </Dialog>
  )
}
export function ChatDialog(props) {
  const Comp = {
    details: InfoDialog,
    history: HistoryDialog,
    context: ContextDialog,
    share: ShareDialog,
    strategy: StrategyDialog,
  }[props.name]
  return Comp ? <Comp {...props} /> : null
}
export function Inspector({ s, tab, setTab, draft, update }) {
  const { t, user, viewer, admin } = useApp(),
    x = person(t, s.target),
    room = isRoom(t, s.target)
  const tasks = t.tasks.filter(
    (q) => q.executor === s.target && canSeeTask(q) && !q.archived && q.status !== '草稿',
  )
  const [archive, showArchive] = useState(false)
  const list = tasks.filter((q) => archive === ['已完成', '已取消', '已归档'].includes(q.status))
  const assets = t.artifacts.filter((a) => tasks.some((q) => q.id === a.taskId))
  return (
    <aside className="chat-inspector">
      <div className="between">
        <h3>{room ? '团队详情' : '对话详情'}</h3>
        {room && !viewer && (admin || x.owner === user.id || x.createdBy === user.id) && (
          <IconBtn
            className="manage-room"
            icon={Settings2}
            label="团队设置"
            onClick={() => openModal('room', { id: x.id })}
          />
        )}
        <IconBtn icon={X} label="关闭详情" onClick={() => setTab('')} />
      </div>
      <Tabs
        value={tab}
        onChange={setTab}
        items={room ? ['任务', '成员', '资源', '成果', '动态'] : ['上下文', '任务', '成果']}
      />
      {tab === '成员' && (
        <TeamRoster
          x={x}
          mention={(a) => {
            update({ text: (draft.text || '') + '@' + a.name + ' ' })
            if (window.innerWidth <= 1220) setTab('')
            document.querySelector('.conversation textarea[aria-label="输入消息"]')?.focus()
          }}
        />
      )}
      {tab === '资源' && (
        <div className="stack">
          <h3>团队资源</h3>
          {t.assets
            .filter((a) => x.access?.includes(a.id) && a.status === '已发布')
            .map((a) => (
              <button className="menu-row" onClick={() => go('assets', a.id)} key={a.id}>
                <BookOpen size={16} />
                <span className="grow">
                  {a.title} · v{a.version}
                  <small className="subtle">{a.source}</small>
                </span>
              </button>
            ))}
          {!x.access?.length && <p className="subtle">可在团队设置中关联文档、代码库和团队知识。</p>}
          <FilePanel roomId={x.id} />
        </div>
      )}
      {['资源', '上下文'].includes(tab) && (
        <div className="stack">
          <Btn icon={Plus} disabled={viewer} onClick={() => openModal('context', { s, draft, update })}>
            选择资料与工作对象
          </Btn>
          <p className="subtle">{s.ref || '未关联工作对象'}</p>
          {[...new Set([...(draft.refs || []), ...s.messages.flatMap((m) => m.refs || [])])].map((r) => (
            <div key={r} className="row">
              <BookOpen size={15} />
              {r}
            </div>
          ))}
          <div className="notice">
            {room ? '团队共享资料仅对获准成员可见。' : '本对话仅你可见。'}引用资料不改变原有权限。
          </div>
        </div>
      )}
      {['资源', '上下文'].includes(tab) && <MemoryList x={x} room={room} />}
      {tab === '动态' && (
        <div className="stack">
          {s.messages
            .filter((m) => m.author === 'system' || m.card || m.artifactId)
            .map((m) => (
              <p key={m.id}>{m.text}</p>
            ))}
          {tasks
            .filter((q) => q.sessionId === s.id)
            .flatMap((q) => q.events.slice(0, 3))
            .map((e) => (
              <div key={e.id}>
                <p>{e.text}</p>
                <small>{e.time}</small>
              </div>
            ))}
          <p className="subtle">只显示当前讨论与关联任务的关键事件。</p>
        </div>
      )}
      {tab === '任务' && (
        <section className="stack v5-team-tasks">
          <div className="between">
            <h3>
              {archive ? '已结束' : '进行中'} · {list.length}
            </h3>
            <button className="link" onClick={() => showArchive(!archive)}>
              {archive ? '查看进行中' : '查看已结束'}
            </button>
          </div>
          {list.map((q) => {
            const done = q.nodes?.filter((n) => n.done).length || 0,
              count = q.nodes?.length || 0
            const note = q.issue || q.nodes?.find((n) => !n.done)?.title || q.criteria || ''
            return (
              <button className="v5-work-row" key={q.id} onClick={() => openTeamTask(q)}>
                <span className="between">
                  <strong className="truncate">{q.title}</strong>
                  <Status value={q.status} />
                </span>
                <span className="subtle truncate">{note}</span>
                {count > 0 && (
                  <span className="row">
                    <span className="bar-track grow">
                      <i style={{ width: (100 * done) / count + '%' }} />
                    </span>
                    <small>
                      {done} / {count} 项
                    </small>
                  </span>
                )}
              </button>
            )
          })}
          {!list.length && (
            <Empty
              title={archive ? '暂无已结束任务' : '当前没有进行中的任务'}
              description={
                archive ? '已完成和已取消的任务会保留在这里。' : '在聊天里描述目标，或点击创建任务。'
              }
            />
          )}
          {!!tasks.length && (
            <button className="link" onClick={() => go('tasks')}>
              前往任务中心 <ArrowUpRight size={14} />
            </button>
          )}
        </section>
      )}
      {tab === '成果' && (
        <section className="stack">
          {assets.map((a) => (
            <button className="menu-row" key={a.id} onClick={() => go('artifact', a.id)}>
              <FileText size={16} />
              <span className="grow">
                {a.title} · v{a.version}
              </span>
              <Status value={a.status} />
            </button>
          ))}
          {!assets.length && <Empty title="暂无成果" />}
        </section>
      )}
    </aside>
  )
}
