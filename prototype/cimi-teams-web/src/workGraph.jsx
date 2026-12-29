import React, { useState } from 'react'
import {
  GitFork,
  Plus,
  Check,
  CircleDashed,
  CircleCheck,
  Clock3,
  LockKeyhole,
  ChevronRight,
  ArrowRightLeft,
  UserPlus,
} from 'lucide-react'
import { useApp, uid, commit, toast, person, ask } from './store.js'
import { Btn, Avatar, Field, Dialog, IconBtn } from './ui.jsx'
import { actorIds, active, event, setStatus, launch, terminal, guard } from './workData.js'

function lineage(nodes, id, visited = []) {
  if (visited.includes(id)) throw Error('依赖关系形成了环，请重新选择前置节点。')
  const n = nodes.find((x) => x.id === id)
  if (!n) return []
  let longest = []
  n.deps.forEach((d) => {
    const chain = lineage(nodes, d, [...visited, id])
    if (chain.length > longest.length) longest = chain
  })
  return [...longest, id]
}
const waiting = (q, n) => n.deps.filter((key) => !q.nodes.find((x) => x.id === key)?.done)
const statusOf = (q, n) =>
  n.done
    ? '已完成'
    : !n.assignee
      ? '待认领'
      : waiting(q, n).length
        ? '等待依赖'
        : q.status === '执行中'
          ? '可执行'
          : '未执行'
function TaskNode({ q, n, onClick, compact, style }) {
  const { t } = useApp(),
    status = statusOf(q, n),
    Symbol = n.done ? CircleCheck : status === '可执行' ? CircleDashed : Clock3
  return (
    <button
      style={style}
      className={compact ? 'wk-nrow' : 'wk-node' + (status === '可执行' ? ' ready' : '')}
      onClick={onClick}
    >
      <div className="row grow">
        <Symbol
          size={16}
          color={n.done ? 'var(--green)' : status === '可执行' ? 'var(--blue)' : 'var(--muted)'}
        />
        <strong className="truncate" title={n.title}>
          {n.title}
        </strong>
      </div>
      <div className="row subtle">
        {n.assignee ? (
          <>
            <Avatar id={n.assignee} size={20} />
            <span className="truncate">{person(t, n.assignee).name}</span>
          </>
        ) : (
          <span>未指定</span>
        )}
        <span className="wk-node-status">{status}</span>
        {compact && <ChevronRight size={14} />}
      </div>
    </button>
  )
}
export function People({ q, edit = false }) {
  const { t } = useApp(),
    [invite, select] = useState(null)
  const people = actorIds(t, q)
  const candidates = [...t.bots, ...t.members].filter(
    (p) =>
      active(p) &&
      p.role !== 'viewer' &&
      !people.includes(p.id) &&
      (!q.secret || !p.role || q.allowed.includes(p.id)),
  )
  const removable = (id) => q.invites.includes(id) && !q.nodes.some((n) => n.assignee === id && !n.done)
  return (
    <>
      <div className="between">
        <h3>本次参与者</h3>
        {edit && candidates.length > 0 && (
          <IconBtn label="邀请专家" icon={UserPlus} onClick={() => select('')} />
        )}
      </div>
      <div>
        {people.map((id) => (
          <div key={id} className="row wk-person">
            <Avatar id={id} size={24} />
            <div className="grow truncate">{person(t, id).name}</div>
            <span className="subtle">
              {id === q.owner
                ? '负责人'
                : q.nodes.filter((n) => !n.done && n.assignee === id).length + ' 项待办'}
            </span>
            {edit && removable(id) && (
              <Btn
                variant="ghost"
                size="sm"
                onClick={() =>
                  ask(
                    '移除临时成员？',
                    '该成员将退出后续工作，已完成的交付和授权记录保留。',
                    () =>
                      commit(() => {
                        q.invites = q.invites.filter((x) => x !== id)
                        event(q, '移除临时成员 ' + person(t, id).name)
                      }, '移除临时成员'),
                    '确认移除',
                    true,
                  )
                }
              >
                移除
              </Btn>
            )}
          </div>
        ))}
      </div>
      {invite !== null && (
        <Dialog
          title="邀请临时成员"
          onClose={() => select(null)}
          footer={
            <Btn
              variant="primary"
              disabled={!invite}
              onClick={() => {
                commit(() => {
                  q.invites.push(invite)
                  event(q, '邀请 ' + person(t, invite).name + ' 加入本次任务')
                }, '临时邀请')
                select(null)
              }}
            >
              确认邀请
            </Btn>
          }
        >
          <div className="stack">
            <Field label="可用成员">
              <select value={invite} onChange={(e) => select(e.target.value)}>
                <option value="">选择成员</option>
                {candidates.map((x) => (
                  <option value={x.id} key={x.id}>
                    {x.name} · {x.job}
                  </option>
                ))}
              </select>
            </Field>
            <div className="notice">仅在本次任务中共享目标和选定资料。小队定义和个人授权保持不变。</div>
          </div>
        </Dialog>
      )}
    </>
  )
}
export function Graph({ q, compact = false, vertical = false, expanded = false, edit }) {
  const { t, user } = useApp(),
    [draft, set] = useState(null),
    [error, show] = useState('')
  const rows = q.nodes
  const add = (d) => {
    set({ title: '', assignee: '', criteria: '', deps: [], ...d })
    show('')
  }
  const people = actorIds(t, q)
  const chains = rows.map((n) => lineage(rows, n.id))
  const longest = chains.reduce((l, c) => (l.length >= c.length ? l : c), [])
  const levels = rows.map((n, i) => chains[i].length - 1)
  const columns = Array.from({ length: Math.max(...levels) + 1 }, (_, level) =>
    rows.filter((n, i) => levels[i] === level),
  )
  const count = Math.max(...columns.map((c) => c.length))
  const w = vertical && !expanded ? 144 : 206,
    h = vertical ? 84 : 86,
    dx = vertical ? 12 : 48,
    dy = vertical ? 32 : 24
  const width = vertical ? (w + dx) * Math.max(2, count) - dx + 20 : columns.length * (w + dx) - dx + 40,
    height = vertical ? (h + dy) * columns.length - dy + 32 : (h + dy) * count - dy + 64
  const pos = {}
  columns.forEach((c, i) =>
    c.forEach((n, j) => {
      pos[n.id] = {
        left: vertical ? (width - w) / 2 + (j - (c.length - 1) / 2) * (w + dx) : 20 + i * (w + dx),
        top: vertical ? 16 + i * (h + dy) : 32 + ((count - c.length) / 2 + j) * (h + dy),
        width: w,
        height: h,
      }
    }),
  )
  function apply(next, finish = false) {
    const { handoff, ...n } = next
    if (!n.title.trim() || !n.criteria.trim()) return show('请填写节点目标和验收条件。')
    const existing = n.id && rows.find((r) => r.id === n.id)
    if (existing?.done || terminal(q)) return show('该节点已经结束，请重新查看任务。')
    if (!existing && rows.length >= (t.maxSteps || 20)) return show('已达到工作空间允许的步骤上限。')
    if (!n.id) n.id = uid()
    if (existing && !draft.previousAssignee && existing.assignee && existing.assignee !== n.assignee)
      return show('该节点已被认领，请刷新后再次查看。')
    const updated = existing ? rows.map((r) => (r.id === n.id ? n : r)) : [...rows, n]
    try {
      lineage(updated, n.id)
    } catch (e) {
      return show(e.message)
    }
    if (finish) {
      if (waiting(q, n).length || !n.assignee || q.status !== '执行中')
        return show('需要先完成依赖并分配执行者。')
      if (!n.output?.trim()) return show('请填写本节点的成果记录。')
      if (guard(t, q, true)) return show(guard(t, q, true))
      n.done = true
    }
    const transfer = !!(existing?.assignee && existing.assignee !== n.assignee)
    function save() {
      commit(() => {
        q.nodes = updated
        if (finish) {
          t.spent++
          q.spent++
        }
        if (q.status === '执行中') setStatus(q, '执行中')
        const verb = finish
          ? '完成'
          : transfer
            ? '交接'
            : !existing
              ? '新增'
              : !existing.assignee && n.assignee
                ? '认领'
                : '修改'
        event(
          q,
          verb +
            '节点「' +
            n.title +
            '」 · ' +
            (n.assignee ? person(t, n.assignee).name : '待认领') +
            (handoff ? ' · ' + handoff : ''),
        )
      }, '调整任务图')
      set(null)
    }
    if (transfer)
      ask(
        '交接节点「' + n.title + '」？',
        '将目标、当前进度与成果交给' +
          (n.assignee ? person(t, n.assignee).name : '下一位认领人') +
          '。原成员保留历史署名，个人权限不会转移。',
        save,
        '确认交接',
      )
    else save()
  }
  const editable = draft && edit && !draft.done
  const selected = draft && rows.find((x) => x.id === draft.id)
  return (
    <div className="stack wk-graph">
      <div className="between wrap">
        <h3>
          {q.status === '待开始' ? '分工预览' : '任务分工'}{' '}
          <span className="subtle">
            {rows.filter((n) => n.done).length} / {rows.length}
          </span>
        </h3>
        {edit && (
          <Btn size="sm" icon={Plus} onClick={() => add({ criteria: q.criteria })}>
            添加节点
          </Btn>
        )}
      </div>
      {compact ? (
        <div>
          {rows.map((n) => (
            <TaskNode
              key={n.id}
              compact
              q={q}
              n={n}
              onClick={() => add({ ...n, previousAssignee: n.assignee })}
            />
          ))}
        </div>
      ) : (
        <>
          <div className="wk-chart panel" tabIndex={0} aria-label="任务依赖图，可横向滚动">
            <div style={{ position: 'relative', width, height, margin: 'auto' }}>
              <svg width={width} height={height} aria-hidden="true">
                {rows.flatMap((n) =>
                  n.deps.map((id) => {
                    const a = pos[id],
                      b = pos[n.id],
                      x1 = a.left + (vertical ? w / 2 : w),
                      y1 = a.top + (vertical ? h : h / 2),
                      x2 = b.left + (vertical ? w / 2 : 0),
                      y2 = b.top + (vertical ? 0 : h / 2)
                    const curve = vertical
                      ? `M ${x1} ${y1} C ${x1} ${y1 + 20}, ${x2} ${y2 - 20}, ${x2} ${y2}`
                      : `M ${x1} ${y1} C ${x1 + 30} ${y1}, ${x2 - 30} ${y2}, ${x2} ${y2}`
                    const key = longest.includes(n.id) && longest.includes(id)
                    return (
                      <g key={id + n.id} stroke={key ? '#7c9eee' : '#abb5ca'} strokeWidth="1.5" fill="none">
                        <path d={curve} />
                        <path
                          d={vertical ? `M ${x2 - 4} ${y2 - 6} l4 5 4 -5` : `M ${x2 - 6} ${y2 - 4} l5 4 -5 4`}
                        />
                      </g>
                    )
                  }),
                )}
              </svg>
              {rows.map((n) => (
                <TaskNode
                  key={n.id}
                  q={q}
                  n={n}
                  style={pos[n.id]}
                  onClick={() => add({ ...n, previousAssignee: n.assignee })}
                />
              ))}
            </div>
          </div>
          <div className="row subtle">
            <GitFork size={16} />
            关键路径 · {longest.map((id) => rows.find((n) => n.id === id)?.title).join(' → ')}
          </div>
          {(!vertical || expanded) && <People q={q} edit={edit} />}
        </>
      )}
      {draft && (
        <Dialog
          title={draft.id ? '节点详情' : '添加节点'}
          width={540}
          onClose={() => set(null)}
          footer={
            <>
              {selected && edit && (
                <Btn variant="ghost" onClick={() => add({ deps: [draft.id], criteria: q.criteria })}>
                  拆分后续工作
                </Btn>
              )}
              {editable && selected && !draft.assignee && people.includes(user.id) && (
                <Btn onClick={() => apply({ ...draft, assignee: user.id })}>由我认领</Btn>
              )}
              {editable ? (
                <>
                  <Btn variant="primary" onClick={() => apply(draft)}>
                    保存节点
                  </Btn>
                  {selected && draft.assignee && !waiting(q, draft).length && q.status === '执行中' && (
                    <Btn onClick={() => apply(draft, true)}>完成节点</Btn>
                  )}
                </>
              ) : (
                <Btn onClick={() => set(null)}>关闭</Btn>
              )}
            </>
          }
        >
          <div className="stack">
            <Field label="节点目标">
              <input
                disabled={!editable}
                value={draft.title}
                onChange={(e) => set({ ...draft, title: e.target.value })}
              />
            </Field>
            <Field label="执行者">
              <select
                disabled={!editable}
                value={draft.assignee || ''}
                onChange={(e) => set({ ...draft, assignee: e.target.value })}
              >
                <option value="">等待认领</option>
                {people.map((id) => (
                  <option key={id} value={id}>
                    {person(t, id).name}
                  </option>
                ))}
              </select>
            </Field>
            <Field label="验收条件">
              <input
                disabled={!editable}
                value={draft.criteria}
                onChange={(e) => set({ ...draft, criteria: e.target.value })}
              />
            </Field>
            <Field label="前置依赖">
              <div className="stack wk-checks">
                {rows
                  .filter((n) => n.id !== draft.id)
                  .map((n) => (
                    <label key={n.id} className="row">
                      <input
                        type="checkbox"
                        disabled={!editable}
                        checked={draft.deps.includes(n.id)}
                        onChange={(e) =>
                          set({
                            ...draft,
                            deps: e.target.checked
                              ? [...draft.deps, n.id]
                              : draft.deps.filter((i) => i !== n.id),
                          })
                        }
                      />
                      {n.title}
                      <span className="subtle">{statusOf(q, n)}</span>
                    </label>
                  ))}
              </div>
            </Field>
            {selected && (
              <Field label="成果记录">
                <textarea
                  disabled={!editable}
                  rows={2}
                  placeholder="标为完成前填写结果和证据位置"
                  value={draft.output || ''}
                  onChange={(e) => set({ ...draft, output: e.target.value })}
                />
              </Field>
            )}
            {selected?.assignee && selected.assignee !== draft.assignee && (
              <Field label="交接说明">
                <textarea
                  placeholder="列出当前进展、未决问题和建议"
                  value={draft.handoff || ''}
                  onChange={(e) => set({ ...draft, handoff: e.target.value })}
                />
              </Field>
            )}
            {error && (
              <div className="wk-error" role="alert">
                {error}
              </div>
            )}
          </div>
        </Dialog>
      )}
    </div>
  )
}
