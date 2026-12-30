import React, { useState } from 'react'
import { nativeHandoffs } from './live/TeamHandoff.jsx'
import { useConfirmedShare } from './live/confirmedShare'
import {
  useApp,
  go,
  person,
  commit,
  toast,
  appendMessage,
  taskChatId,
  openTeamTask,
  makeSession,
  uid,
  now,
  allowedSession,
  canSeeTask,
} from './store'
import { Btn, Avatar, Status } from './ui'
import { isLive, canJoin, botVisible, isRoom, taskFrom, ensureSession, fromHome } from './conversation'
import { handleTaskMessage, createTask, today } from './workData'

function teamLeaderReady(t, r) {
  return r.members?.includes(r.leader) && t.bots.some((b) => b.id === r.leader && isLive(b))
}
export function LinkExpert({ s, msg, card, children }) {
  const { t, viewer, user } = useApp()
  const x = person(t, card.executor)
  const [sharing, edit] = useState(false)
  const [content, set] = useState(
    () => msg.author === user.id ? msg.text : s.messages.slice(0, s.messages.indexOf(msg)).findLast((m) => m.author === user.id)?.text || '',
  )
  return (
    <div className="chat-card stack">
      <div className="row">
        <Avatar id={x.id} size={36} />
        <div className="grow">
          <strong>{x.name}</strong>
          <p className="subtle">{x.job}</p>
        </div>
        <Status value={x.status || '不可用'} />
      </div>
      {sharing ? (
        <>
          <p className="subtle">只有以下文字会带入与{x.name}的独立对话。其他消息、文件和授权保留在此处。</p>
          <textarea
            aria-label="发送给专业 Bot 的内容"
            rows={3}
            value={content}
            onChange={(e) => set(e.target.value)}
          />
          <div className="row wrap">
            <Btn
              variant="primary"
              disabled={viewer || !isLive(x) || !content.trim()}
              onClick={() => fromHome(x.id, content)}
            >
              确认发送
            </Btn>
            <Btn onClick={() => edit(false)}>取消</Btn>
          </div>
        </>
      ) : (
        <div className="row wrap">
          <Btn variant="primary" disabled={viewer || !isLive(x)} onClick={() => edit(true)}>
            带上问题
          </Btn>
          {children}
        </div>
      )}
    </div>
  )
}

export function SuggestedAction({ card: c, s }) {
  const { t, user, viewer, admin } = useApp()
  const [value, edit] = useState(c.question || c.title || '')
  const room = isRoom(t, s.target)
  const target = person(t, s.target)
  const recipient = person(t, c.executor)
  const q = t.tasks.find((a) => a.id === c.taskId)
  const manager = admin || target.owner === user.id || target.createdBy === user.id
  const memory = c.type === 'memory'
  const consult = c.type === 'consult'
  const draft = c.type === 'task'
  const actor = memory && room ? manager : c.requester === user.id || !c.requester
  if (c.type === 'append' && (!canSeeTask(q) || (room && q.secret))) return null
  if (c.cancelled || c.done)
    return <small className="subtle">{c.cancelled ? '已略过' : c.result || '已处理'}</small>
  const protect = () => {
    if (!actor || viewer || c.done || c.cancelled || !value.trim()) return false
    return true
  }
  const save = (state) => {
    c.done = true
    c.result = state
    c.question = value
  }
  const confirm = (status) => {
    if (!protect()) return
    if (draft) {
      if (!isLive(recipient)) return toast('承接方已停用，请重新选择')
      const team = isRoom(t, c.executor)
      if (team ? !canJoin(recipient, user.id) : !botVisible(recipient, user.id)) return toast('你已无法访问这个接收方')
      const plan = {
        ...(c.requestId && { id: c.requestId }),
        title: value.trim().slice(0, 70),
        context: value.trim(),
        executor: c.executor,
        criteria: /退货|品类/.test(value)
          ? '按品类列出退货原因、对应样本和统计口径，提交一页报告。'
          : /收藏/.test(value)
            ? '完成收藏和取消，刷新后保留，键盘可操作。'
            : '覆盖约定范围，附来源说明并通过独立复核。',
        format: /开发|功能|代码/.test(value) ? '代码变更' : '报告',
        leader: team ? recipient.leader || '' : '',
        strategy: team
          ? (recipient.id === s.target && s.strategy) || recipient.strategy || '自动选择'
          : '直接执行',
        owner: user.id,
        mode: s.mode,
        sessionId: s.id,
        source: room ? target.name + ' · 公共讨论' : s.target === t.main ? 'Main Bot' : '独立对话',
        env: nativeHandoffs ? '本机 Teams 服务' : recipient.env || '云端',
        budget: 60,
        ref: recipient.id === s.target ? s.ref || '' : '',
        due: /明天|明早|明日/.test(value) ? today(1) : '',
        auth: 'A1',
      }
      if (
        status === 'form' ||
        (plan.strategy === 'Leader 协调' && !teamLeaderReady(t, recipient)) ||
        t.budget - t.spent < 60
      ) {
        return taskFrom(t, s, {
          ...plan,
          status: status === '待开始' ? '待开始' : '执行中',
          onCreated: (item) =>
            commit(() => {
              c.done = item.id
              c.result = item.title
            }),
        })
      }
      let q
      commit(() => {
        q = createTask(t, { ...plan, status })
        c.done = q.id
        c.result = q.title
        if (recipient.id === s.target && !s.messages.some((m) => m.taskLink === q.id))
          appendMessage(s, user.id, '', { taskLink: q.id })
      }, '从会话创建任务 · ' + recipient.name)
      return openTeamTask(q)
    }
    if (memory) {
      commit(
        () => {
          if (room) {
            target.memories ??= []
            target.memories.unshift({ id: uid(), text: value, source: s.id, date: now(), actor: user.id })
            save('已记入团队经验')
          } else {
            target.personalMemory ??= {}
            const p = (target.personalMemory[user.id] ??= { enabled: true, items: [] })
            p.items = [...new Set([...p.items, value])]
            save(p.enabled ? '已记住，仅你可见' : '已保存，当前未开启偏好引用')
          }
        },
        room ? '已更新本团队的经验' : '更新个人偏好',
      )
      return
    }
    if (consult) {
      if (nativeHandoffs) return go('services', target.id)
      if (!target.partnerIds?.includes(recipient.id) || !isLive(recipient)) return toast('该团队当前不可联系')
      const answer = /收藏|排序|偏好/.test(value)
        ? '现有偏好接口可保存配置，尚未提供收藏排序接口。需要支持排序时，请在对应工作项委托我们开发。'
        : '收到你的咨询。建议先明确使用场景和期望结果，独立交付可以通过任务图委托。'
      commit(
        () => {
          save('已咨询 ' + recipient.name + ' · 仅发送所选文字')
          s.messages.push({ id: uid(), time: now(), author: recipient.id, quote: value, text: answer })
        },
        '发送咨询到 ' + recipient.name + ' · 未附带群聊历史',
      )
      return
    }
    if (!q || q.archived || ['已取消', '已完成'].includes(q.status))
      return toast('目标任务已结束，请另建任务')
    const session = t.sessions.find((a) => a.id === taskChatId(q)) || {
      ...makeSession(q.executor, user.id, q.title),
      kind: 'task',
      taskId: q.id,
      id: taskChatId(q),
      strategy: q.strategy,
    }
    if (!allowedSession(t, session, user.id)) return toast('没有权限向该会话补充信息')
    const m = { id: uid(), author: user.id, time: now(), text: value }
    commit(() => {
      save('已补充到「' + q.title + '」')
      ensureSession(t, session)
      session.updated = m.time
      session.messages.push(m)
    })
    handleTaskMessage(t, q, session, m)
    openTeamTask(q)
  }
  return (
    <div className="chat-card stack suggest-action">
      <div className="between">
        <strong>
          {memory
            ? room
              ? '团队记忆'
              : '个人记忆'
            : consult
              ? '咨询 ' + recipient.name
              : draft
                ? '创建任务'
                : '补充到「' + q.title + '」'}
        </strong>
        {draft && (
          <span className="subtle row">
            <Avatar id={recipient.id} size={22} />
            {recipient.name}
          </span>
        )}
      </div>
      <textarea
        rows={2}
        aria-label={draft ? '任务目标' : '确认内容'}
        value={value}
        onChange={(e) => edit(e.target.value)}
        disabled={!actor || viewer}
      />
      {draft && (
        <p className="subtle">
          {recipient.id === s.target
            ? '任务详情保留在独立会话。'
            : '仅带入以上目标。历史消息、附件与权限保留在本次对话。'}{' '}
          预算上限 60 点 · 仅使用获准资料
        </p>
      )}
      {!actor ? (
        <p className="subtle">{memory ? '等待维护者确认' : '等待发起人确认'}</p>
      ) : (
        <div className="row wrap">
          <Btn
            size="sm"
            variant="primary"
            disabled={viewer || !value.trim()}
            onClick={() => confirm('执行中')}
          >
            {memory ? '记住' : consult ? '发送咨询' : draft ? '立即执行' : '确认补充'}
          </Btn>
          {draft && (
            <Btn size="sm" disabled={viewer || !value.trim()} onClick={() => confirm('待开始')}>
              先讨论
            </Btn>
          )}
          {draft && (
            <Btn size="sm" variant="ghost" disabled={viewer || !value.trim()} onClick={() => confirm('form')}>
              编辑详情
            </Btn>
          )}
          <Btn size="sm" variant="ghost" disabled={viewer} onClick={() => commit(() => (c.cancelled = true))}>
            {memory ? '仅本次' : '取消'}
          </Btn>
        </div>
      )}
    </div>
  )
}

export function MemoryList({ x, room }) {
  const { user, viewer, admin } = useApp()
  const p = x.personalMemory?.[user.id] || { items: [], enabled: true }
  const day = new Date().toLocaleDateString('sv-SE')
  const items = room ? (x.memories || []).filter((a) => !a.expiry || a.expiry >= day) : p.items
  const manage = !viewer && (!room || admin || x.owner === user.id || x.createdBy === user.id)
  return (
    <section className="stack chat-memory">
      <div className="between">
        <h3>{room ? '团队记忆' : '个人记忆'}</h3>
        {!room && (
          <label className="row subtle">
            <input
              type="checkbox"
              checked={p.enabled}
              disabled={viewer}
              onChange={() =>
                commit(() => {
                  x.personalMemory ??= {}
                  x.personalMemory[user.id] = { ...p, enabled: !p.enabled }
                })
              }
            />
            引用我的偏好
          </label>
        )}
      </div>
      {items.map((a, i) => (
        <div className="row" key={a.id || i}>
          <span className="grow">
            {a.text || a}
            {room && <small className="subtle"> · {a.date}</small>}
          </span>
          {manage && (
            <Btn
              size="sm"
              variant="ghost"
              onClick={() =>
                commit(() => {
                  if (room) x.memories = x.memories.filter((k) => k.id !== a.id)
                  else items.splice(i, 1)
                })
              }
            >
              删除
            </Btn>
          )}
        </div>
      ))}
      {room && (
        <Btn size="sm" onClick={() => go('assets', 'memory', x.id)}>
          管理团队记忆
        </Btn>
      )}
      {!items.length && <p className="subtle">在聊天中说「记住…」，确认后可以在这里查看和删除。</p>}
    </section>
  )
}

export function TeamHandoff({ card: c, session, message }) {
  const { t, user, viewer } = useApp()
  const r = person(t, c.executor)
  const [body, set] = useState(c.question ?? message.text)
  const [refs, select] = useState([]), [files, pick] = useState([])
  const { busy, send: share, delivery, unavailable } = useConfirmedShare(t, session, message, c)
  const toggle = (arr, item) => (arr.includes(item) ? arr.filter((it) => it !== item) : [...arr, item])
  if (c.cancelled) return <small className="subtle">已取消，内容仍在私人对话中。</small>
  if (c.done || delivery)
    return (
      <Btn size="sm" disabled={unavailable} onClick={() => go('room', r.id)}>
        {c.done || delivery?.remoteId ? '已发送 · 返回' : '查看发送进度 · 前往'}{r.name}
      </Btn>
    )
  const send = () => {
    if (c.done || c.cancelled || !body.trim() || viewer || c.requester !== user.id) return
    if (!canJoin(r, user.id) || !isLive(r)) return toast('团队不可用，请重新选择')
    if (share) return share(body, refs, files)
    if (fromHome(r.id, body, { refs, files: c.files.filter((f) => files.includes(f.id)) }))
      commit(() => (c.done = true), '经确认分享至 ' + r.name)
  }
  if (unavailable) return <small className="subtle">团队或原消息不可用，未分享新内容。</small>
  return (
    <div className="chat-card stack">
      <div className="row">
        <Avatar id={r.id} size={31} />
        <div className="grow">
          <strong>{r.name}</strong>
          <p className="subtle">公共讨论 · 团队成员可见</p>
        </div>
      </div>
      <textarea aria-label="发送到团队的内容" rows={3} disabled={busy} value={body} onChange={(e) => set(e.target.value)} />
      {(c.refs || message.refs || []).map((a) => (
        <label className="row" key={a}>
          <input type="checkbox" disabled={busy} checked={refs.includes(a)} onChange={() => select(toggle(refs, a))} />
          {a}
        </label>
      ))}
      {(c.files || message.files || []).map((f) => (
        <label className="row" key={f.id}>
          <input type="checkbox" disabled={busy} checked={files.includes(f.id)} onChange={() => pick(toggle(files, f.id))} />
          {f.name}
        </label>
      ))}
      <p className="subtle">只发送上面的文字和勾选的资料，私人对话和其他内容不共享。</p>
      <div className="row wrap">
        <Btn size="sm" variant="primary" disabled={viewer || busy || !body.trim()} onClick={send}>
          {busy ? '准备附件…' : '确认发送'}
        </Btn>
        <Btn size="sm" onClick={() => commit(() => (c.cancelled = true))} disabled={viewer || busy}>
          取消
        </Btn>
      </div>
    </div>
  )
}
