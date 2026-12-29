import React, { useState } from 'react'
import {
  Check,
  Star,
  Pencil,
  Archive,
  Trash2,
  History,
  ArrowRight,
  AtSign,
  FileText,
  Plus,
  X,
  MessagesSquare,
  BookOpen,
  UsersRound,
  UserPlus,
  Settings2,
  ShieldCheck,
  ArrowUpRight,
  FolderOpen,
  ClipboardCheck,
  LockKeyhole,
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
  postToTeam,
  openTeamTask,
  ask,
  toast,
  allowedSession,
  closeModal,
} from './store'
import { Btn, IconBtn, Status, Avatar, Empty, Dialog, Member, Tabs, Field, Search } from './ui'
import { InfoDialog } from './directory'
import { FilePanel } from './resources'
import { isRoom, isLive, toSession, chatLink, ensureSession, newSession } from './conversation'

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
          disabled={viewer || (teamChat && !person(t, target).members.includes(user.id))}
        >
          {teamChat ? '新建专题讨论' : '新对话'}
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
  const list = t.rooms.filter((r) => r.members.includes(user.id) && isLive(r))
  const [where, set] = useState(list[0]?.id || 'new'),
    [value, edit] = useState(text || '')
  const send = () => {
    if (where === 'new') return openModal('room', { initial: { members: [s.target] }, shareText: value })
    if (!list.some((r) => r.id === where)) return toast('请选择可访问的 Team')
    commit(() => postToTeam(t, where, user.id, value.trim()), '分享已确认摘要至 ' + person(t, where).name)
    go('room', where)
  }
  return (
    <Dialog
      title="分享到公共讨论"
      onClose={close}
      footer={
        <>
          <Btn onClick={close}>取消</Btn>
          <Btn variant="primary" onClick={send} disabled={!value.trim()}>
            {where === 'new' ? '配置 Team' : '分享并开始讨论'}
          </Btn>
        </>
      }
    >
      <div className="stack">
        <Field label="分享范围">
          <select value={where} onChange={(e) => set(e.target.value)}>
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
            onChange={(e) => edit(e.target.value)}
            placeholder="输入希望带入小队讨论的结论"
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
            aria-pressed={refs.includes(a.title)}
            onClick={() =>
              set(refs.includes(a.title) ? refs.filter((f) => f !== a.title) : [...refs, a.title])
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
            {refs.includes(a.title) && <Check size={18} color="var(--active)" />}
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
  const list = t.policies.filter((p) => p.status === '已发布')
  return (
    <Dialog
      title="切换协作策略"
      onClose={close}
      footer={
        <>
          <Btn onClick={close}>取消</Btn>
          <Btn
            variant="primary"
            disabled={viewer}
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
            应用策略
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
        <div className="notice">{list.find((p) => p.name === current)?.rule}</div>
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
            同时设为小队默认值
          </label>
        )}
        <p className="subtle">
          {save ? '新会话及当前会话采用本策略。' : '本次调整仅用于该会话。'}已有任务和操作权限保持不变。
        </p>
      </div>
    </Dialog>
  )
}
function InviteDialog({ data: { s }, close }) {
  const { t, user } = useApp(),
    x = person(t, s.target)
  const list = [...t.bots.filter(isLive), ...t.members.filter((m) => m.role !== 'viewer')].filter(
    (a) => !x.members.includes(a.id),
  )
  return (
    <Dialog title="临时成员" onClose={close}>
      <div className="stack">
        <div className="notice">
          仅对这次讨论生效。加入后可查看本次讨论中已共享的内容，任务和资源授权不变。
        </div>
        {list.map((m) => (
          <div key={m.id} className="between">
            <Member id={m.id} size={25} />
            <Btn
              size="sm"
              onClick={() => {
                commit(() => {
                  ensureSession(t, s)
                  const added = !s.guests.includes(m.id)
                  s.guests = added ? [...s.guests, m.id] : s.guests.filter((k) => k !== m.id)
                  s.messages.push({
                    id: uid(),
                    author: 'system',
                    text: m.name + (added ? ' 已加入本次讨论' : ' 已离开本次讨论'),
                    time: now(),
                  })
                }, '变更临时成员 ' + m.name)
              }}
            >
              {s.guests.includes(m.id) ? '移除' : '邀请'}
            </Btn>
          </div>
        ))}
        {!list.length && <Empty title="可用成员都在小队内" />}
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
    invite: InviteDialog,
  }[props.name]
  return Comp ? <Comp {...props} /> : null
}
export function Inspector({ s, tab, setTab, draft, update }) {
  const { t, user, viewer, admin } = useApp(),
    x = person(t, s.target),
    room = isRoom(t, s.target)
  const tasks = t.tasks.filter((q) => q.executor === s.target && canSeeTask(q))
  const assets = t.artifacts.filter((a) => tasks.some((q) => q.id === a.taskId))
  return (
    <aside className="chat-inspector">
      <div className="between">
        <h3>{room ? 'Team 详情' : '对话详情'}</h3>
        <IconBtn icon={X} label="关闭详情" onClick={() => setTab('')} />
      </div>
      <Tabs
        value={tab}
        onChange={setTab}
        items={room ? ['成员', '任务', '成果', '文件', '上下文', '事件'] : ['上下文', '任务', '成果']}
      />
      {tab === '成员' && (
        <div>
          <div className="stack">
            <p className="subtle">{x.job}</p>
            {s.kind === 'public' ? (
              <p className="subtle">公共讨论仅对当前 Team 成员开放。</p>
            ) : (
              <Btn size="sm" icon={UserPlus} disabled={viewer} onClick={() => openModal('invite', { s })}>
                邀请临时成员
              </Btn>
            )}
          </div>
          {[...x.members, ...s.guests].map((m) => {
            const a = person(t, m)
            return (
              <div className="list-row" key={m}>
                <Avatar id={m} size={25} />
                <div className="grow">
                  <span>{a.name}</span>
                  <p className="subtle">
                    {x.roles?.[m] || a.job} · {s.guests.includes(m) ? '临时' : a.role ? '真人' : 'Bot'}
                    {x.leader === m ? ' · 协调者' : ''}
                  </p>
                </div>
                {!viewer && m !== user.id && (
                  <IconBtn
                    icon={AtSign}
                    label={'提及' + a.name}
                    onClick={() => {
                      update({ text: (draft.text || '') + '@' + a.name + ' ' })
                      setTab('')
                    }}
                  />
                )}
                {!a.role && (
                  <IconBtn
                    icon={MessagesSquare}
                    label={'与' + a.name + '私聊'}
                    onClick={() => go('bot', m)}
                  />
                )}
              </div>
            )
          })}
          {(admin || x.createdBy === user.id) && !viewer && (
            <Btn icon={Settings2} onClick={() => openModal('room', { id: x.id })}>
              管理 Team
            </Btn>
          )}
        </div>
      )}
      {tab === '上下文' && (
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
            {room ? '小队共享资料仅对获准成员可见。' : '本对话仅你可见。'}引用资料不改变原有权限。
          </div>
        </div>
      )}
      {tab === '文件' && <FilePanel roomId={room ? x.id : undefined} />}
      {tab === '事件' && (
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
      {['任务', '成果'].includes(tab) && (
        <div>
          {(tab === '任务' ? tasks : assets).map((a) => (
            <button
              className="menu-row"
              key={a.id}
              onClick={() =>
                tab === '任务' && room ? openTeamTask(a) : go(tab === '任务' ? 'task' : 'artifact', a.id)
              }
            >
              <span className="grow">{a.title}</span>
              <Status value={a.status} />
            </button>
          ))}
          {!(tab === '任务' ? tasks : assets).length && <Empty title={'暂无' + tab} />}
        </div>
      )}
    </aside>
  )
}
