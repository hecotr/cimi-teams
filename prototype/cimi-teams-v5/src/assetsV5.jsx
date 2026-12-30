import React, { useState, useRef, useLayoutEffect } from 'react'
import { ArrowRight, Check, Clock3, History, Plus, X } from 'lucide-react'
import { Btn, Empty, Field, IconBtn, Status } from './ui.jsx'
import { useApp, commit, uid, now, person, toast, canSeeTask, openTeamTask, go } from './store.js'
import { actorIds, today, event } from './workData.js'
import './assetsV5.css'

export const sourceKinds = ['知识库', '文档', '代码库', '数据连接', '本地目录']
export const kindOf = (x) => {
  if (x.category) return x.category
  const text = x.source + ' ' + x.title
  if (x.id === 'tool02' || (x.type === '工具' && /本地|Cimi Code/i.test(text))) return '本地目录'
  if (x.type === '工具') return '数据连接'
  if (x.type !== '知识') return x.type
  if (/仓库|代码库|github|gitlab|\.git\b/i.test(text)) return '代码库'
  if (/工作区 · |纪要|文档|报告|通知|\.md\b|\.pdf\b/.test(text)) return '文档'
  return '知识库'
}

export function ResourcePane({ title, onClose, children, footer }) {
  const pane = useRef()
  useLayoutEffect(() => {
    const former = document.activeElement
    pane.current.focus({ preventScroll: true })
    const rect = pane.current.getBoundingClientRect()
    const viewport = pane.current.closest('.scroll-page')?.getBoundingClientRect()
    if (rect.top < (viewport?.top || 0) || rect.top + 120 > (viewport?.bottom || innerHeight))
      pane.current.scrollIntoView({ block: 'start' })
    return () => {
      if (former?.isConnected) former.focus({ preventScroll: true })
    }
  }, [])
  return (
    <aside
      className="av5-pane"
      aria-label={title}
      tabIndex={-1}
      ref={pane}
      onKeyDown={(e) => {
        if (e.key === 'Escape' && !e.defaultPrevented && e.target.tagName !== 'SELECT') {
          e.stopPropagation()
          onClose()
        }
      }}
    >
      <header className="between">
        <h2>{title}</h2>
        <IconBtn icon={X} label="关闭详情" onClick={onClose} />
      </header>
      <div className="av5-body">{children}</div>
      <footer className="row wrap">{footer}</footer>
    </aside>
  )
}

const eligible = (q, t, user) =>
  canSeeTask(q) &&
  !q.archived &&
  !['草稿', '已取消', '已完成', '已归档', '已结束', '失败', '待验收', '待复核'].includes(q.status) &&
  actorIds(t, q).includes(user.id)

// This references a published version, never the underlying connection or a personal grant.
export function UseInTask({ resource, version }) {
  const { t, user, viewer } = useApp()
  const [taskId, choose] = useState('')
  const [note, describe] = useState('')
  const candidates = t.tasks.filter(
    (q) => eligible(q, t, user) && !q.sources?.some((s) => s.id === resource.id),
  )
  const q = candidates.find((q) => q.id === taskId)
  const related = t.tasks.filter(
    (item) =>
      canSeeTask(item) &&
      actorIds(t, item).includes(user.id) &&
      item.sources?.some((s) => s.id === resource.id && s.version === version.version),
  )
  const usable =
    !viewer &&
    resource.status === '已发布' &&
    version.status === '已发布' &&
    resource.scope === '工作空间' &&
    ['知识', '经验'].includes(resource.type) &&
    (!version.expiry || version.expiry >= today()) &&
    (!resource.expiry || resource.expiry >= today())
  const attach = () => {
    if (!usable || !q || q.sources?.some((s) => s.id === resource.id) || !eligible(q, t, user)) return
    commit(
      () => {
        ;(q.sources ??= []).push({
          id: resource.id,
          title: version.title,
          version: version.version,
          why: note.trim() || '手动选择，限本次任务',
        })
        event(q, '引用资料 · ' + version.title + ' v' + version.version)
      },
      '添加任务依据 · ' + resource.title + ' v' + version.version,
    )
    choose('')
    describe('')
    toast('已加入任务上下文，保留所选版本')
  }
  if (!usable && !related.length) return null
  return (
    <section className="av5-section stack">
      <strong>任务引用 · v{version.version}</strong>
      {related.map((item) => (
        <Btn key={item.id} variant="link" size="sm" onClick={() => openTeamTask(item, 'context')}>
          {item.title}
          <ArrowRight size={14} />
        </Btn>
      ))}
      {usable &&
        (candidates.length ? (
          <>
            <Field label="仅用于这次任务">
              <select value={taskId} onChange={(e) => choose(e.target.value)}>
                <option value="">选择正在参与的任务</option>
                {candidates.map((a) => (
                  <option key={a.id} value={a.id}>
                    {a.title}
                  </option>
                ))}
              </select>
            </Field>
            {q && (
              <>
                <Field label="用途或引用位置（可选）">
                  <input
                    value={note}
                    onChange={(e) => describe(e.target.value)}
                    maxLength={120}
                    placeholder="例如，第 3 节的验收条件"
                  />
                </Field>
                <p className="subtle">
                  仅加入「{q.title}」的上下文，任务参与者可见该版本的共享内容，不附带原始来源的访问权。
                </p>
                <Btn variant="primary" onClick={attach}>
                  将 v{version.version} 加入上下文
                </Btn>
              </>
            )}
          </>
        ) : (
          <p className="subtle">没有可添加此资料的任务。已引用同一资料的任务请先在原上下文移除旧引用。</p>
        ))}
    </section>
  )
}

export function TeamMemory() {
  const { t, user, sub } = useApp()
  const options = t.rooms.filter((x) => x.members.includes(user.id))
  const [id, choose] = useState(sub || options[0]?.id)
  const room = options.find((x) => x.id === id)
  if (!options.length)
    return <Empty title="暂无已加入的团队" description="参与团队后，可以在这里维护获准共享的经验。" />
  return (
    <div className="stack">
      <div className="between wrap av5-room">
        <select aria-label="团队记忆所属团队" value={room?.id || ''} onChange={(e) => choose(e.target.value)}>
          {!room && <option value="">选择可访问的团队</option>}
          {options.map((x) => (
            <option key={x.id} value={x.id}>
              {x.name}
            </option>
          ))}
        </select>
        <span className="subtle">仅当前团队可见 · 私人对话与个人记忆独立</span>
      </div>
      {room ? <MemoryEditor key={room.id} room={room} /> : <Empty title="该团队当前不可访问" />}
    </div>
  )
}

function MemoryEditor({ room }) {
  const { t, user, admin, viewer } = useApp()
  const [draft, edit] = useState(null)
  const [error, fail] = useState('')
  const [showPast, reveal] = useState(false)
  const write = !viewer && room.status === '已启用'
  const manage = write && (admin || room.owner === user.id || room.createdBy === user.id)
  const chat = t.sessions.find((s) => s.target === room.id && s.kind === 'public')
  const cards = (chat?.messages || [])
    .filter((m) => m.card?.type === 'memory' && !m.card.suggestionId && !m.card.cancelled && !m.card.done)
    .map((m) => ({
      id: m.id,
      source: chat.id,
      text: m.card.question || m.card.title,
      card: m.card,
      date: m.time,
      actor: m.card.requester,
    }))
  const pending = [...cards, ...(room.memorySuggestions || [])]
  const expired = (m) => m.expiry && m.expiry < today()
  const active = (room.memories || []).filter((m) => !expired(m))
  const past = [
    ...(room.memories || []).filter(expired).map((m) => ({ ...m, state: '已过期' })),
    ...(room.memoryHistory || []),
  ]
  const begin = (mode, m = {}) => {
    edit({ text: m.text || '', scope: m.scope || '', expiry: m.expiry || '', item: m, mode })
    fail('')
  }
  const update = (k, value) => {
    edit({ ...draft, [k]: value })
    fail('')
  }
  const apply = (mode, m, form) => {
    if (!write || (!manage && mode !== '提议')) return
    const text = form?.text.trim() || m.text
    const entry = {
      text,
      scope: form?.scope.trim() || '',
      source: m.source || 'manual',
      expiry: form?.expiry || '',
      date: now(),
      actor: user.id,
      id: m.id || uid(),
    }
    if (form && (!form.text.trim() || expired(entry))) return fail('请输入内容，并检查有效期。')
    if (form && [...active, ...pending].some((x) => x.id !== m.id && x.text === text))
      return fail('相同内容已存在，请查看原记录。')
    const reject = mode === '仅本次',
      stop = mode === '停用',
      correcting = mode === '纠正'
    if ((stop || correcting) && !active.includes(m)) return toast('记录已变更，请重新选择')
    if ((reject || mode === '确认') && !pending.some((p) => p.id === m.id)) return toast('待确认建议已处理')
    commit(() => {
      if (mode === '提议') {
        ;(room.memorySuggestions ??= []).unshift(entry)
        return
      }
      if (m.card) {
        if (reject) m.card.cancelled = true
        else {
          m.card.done = true
          m.card.question = text
          m.card.result = '已记入团队经验'
        }
      }
      if (reject || mode === '确认')
        room.memorySuggestions = (room.memorySuggestions || []).filter((x) => x.id !== m.id)
      if (stop || correcting) {
        room.memories = room.memories.filter((x) => x.id !== m.id)
        ;(room.memoryHistory ??= []).unshift({
          ...m,
          id: uid(),
          state: stop ? '已停用' : '已修订',
          closed: now(),
        })
      }
      if (!reject && !stop) (room.memories ??= []).unshift(entry)
    }, mode + '团队记忆')
    edit(null)
    toast(
      reject
        ? '仅保留本次讨论'
        : stop
          ? '已停用，后续工作不再采用'
          : mode === '提议'
            ? '已提交给团队维护者'
            : '已更新团队记忆',
    )
  }
  const render = (m, state) => (
    <article className="av5-memory" key={m.id}>
      <div className="stack">
        <div className="row wrap">
          <Status value={state} />
          <span className="subtle">
            {m.source === chat?.id ? '公共讨论' : '团队维护'} ·{' '}
            {m.actor ? person(t, m.actor).name + ' · ' : ''}
            {m.closed || m.date}
          </span>
        </div>
        <strong>{m.text}</strong>
        {(m.scope || m.expiry) && (
          <p className="subtle">
            {m.scope || '本团队'}
            {m.expiry ? ' · 有效期至 ' + m.expiry : ''}
          </p>
        )}
      </div>
      <div className="row wrap">
        {chat && m.source === chat.id && (
          <Btn variant="link" size="sm" onClick={() => go('room', room.id, chat.id)}>
            回到讨论
          </Btn>
        )}
        {manage && state === '待确认' && (
          <>
            <Btn size="sm" onClick={() => apply('仅本次', m)}>
              仅本次
            </Btn>
            <Btn size="sm" variant="primary" onClick={() => begin('确认', m)}>
              查看并确认
            </Btn>
          </>
        )}
        {manage && state === '已生效' && (
          <>
            <Btn size="sm" onClick={() => begin('纠正', m)}>
              纠正
            </Btn>
            <Btn size="sm" onClick={() => apply('停用', m)}>
              停用
            </Btn>
          </>
        )}
      </div>
    </article>
  )
  return (
    <section className="stack">
      <div className="between wrap">
        <div>
          <h3>团队记忆</h3>
          <p className="subtle">记录可复用的经验。任务临时要求和个人凭据请留在原处。</p>
        </div>
        {write && !draft && (
          <Btn icon={Plus} onClick={() => begin('提议')}>
            提议记住
          </Btn>
        )}
      </div>
      {draft && (
        <div className="av5-memory-form stack">
          <Field label="建议记住的内容">
            <textarea
              value={draft.text}
              rows={3}
              autoFocus
              onChange={(e) => update('text', e.target.value)}
              maxLength={600}
              placeholder="例如，周报先列异常门店，再附趋势表。"
            />
          </Field>
          <div className="grid2">
            <Field label="适用场景（可选）">
              <input
                maxLength={80}
                value={draft.scope}
                onChange={(e) => update('scope', e.target.value)}
                placeholder="例如，经营周报"
              />
            </Field>
            <Field label="有效期至（可选）">
              <input
                type="date"
                min={today()}
                value={draft.expiry}
                onChange={(e) => update('expiry', e.target.value)}
              />
            </Field>
          </div>
          <p className="subtle">
            仅在「{room.name}」中共享。
            {draft.mode === '提议' ? '由维护者确认后生效。' : '修改只影响后续工作。'}
          </p>
          {error && (
            <p role="alert" className="rs-error">
              {error}
            </p>
          )}
          <div className="row">
            <Btn variant="primary" icon={Check} onClick={() => apply(draft.mode, draft.item, draft)}>
              {draft.mode === '提议' ? '提交建议' : draft.mode === '确认' ? '确认记住' : '保存纠正'}
            </Btn>
            <Btn onClick={() => edit(null)}>取消</Btn>
          </div>
        </div>
      )}
      {pending.length > 0 && <div>{pending.map((m) => render(m, '待确认'))}</div>}
      {active.length > 0 && <div>{active.map((m) => render(m, '已生效'))}</div>}
      {!pending.length && !active.length && !draft && (
        <Empty
          icon={Clock3}
          title="还没有团队记忆"
          description="在公共讨论里说「记住…」，或在这里提出建议。"
        />
      )}
      {past.length > 0 && (
        <div>
          <Btn variant="ghost" icon={History} onClick={() => reveal(!showPast)}>
            {showPast ? '收起' : '查看'}历史记录 · {past.length}
          </Btn>
          {showPast && past.map((m) => render(m, m.state))}
        </div>
      )}
    </section>
  )
}
