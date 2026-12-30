import React, { useEffect, useState } from 'react'
import { api } from './live/api'
import { nativeHandoffs, TeamHandoffServices } from './live/TeamHandoff.jsx'
import { useHandoffWaiting } from './live/TeamHandoffConsult.jsx'
import { TaskAssistance } from './live/TeamHandoffHelpers.jsx'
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
import {
  useApp,
  uid,
  commit,
  toast,
  person,
  ask,
  now,
  strategies,
  canSeeTask,
  openTeamTask,
} from './store.js'
import { Inline as Dialog } from './taskV5UI.jsx'
import { Btn, Avatar, Field, Search, IconBtn } from './ui.jsx'
import {
  actorIds,
  active,
  event,
  setStatus,
  launch,
  terminal,
  guard,
  waitingFor,
  syncWaiting,
  createTask,
  taskAction,
  announce,
  sourceSnapshot,
} from './workData.js'

function lineage(nodes, id, visited = []) {
  if (visited.includes(id)) throw Error('依赖关系形成了环，请重新选择前置工作项。')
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
    : waitingFor(q, n) ||
      (!n.assignee
        ? '待认领'
        : waiting(q, n).length
          ? '等待依赖'
          : q.status === '执行中'
            ? '可执行'
            : '未执行')
function TaskNode({ q, n, onClick, compact, style, handoff }) {
  const { t } = useApp(),
    status = (!n.done && handoff) || statusOf(q, n),
    Symbol = n.done ? CircleCheck : status === '可执行' ? CircleDashed : Clock3
  return (
    <button
      style={style}
      title={n.title + ' · ' + status}
      data-density={style?.width < 93 ? 'small' : style?.width < 140 ? 'medium' : 'normal'}
      className={
        compact ? 'wk-nrow' : 'wk-node' + (n.done ? ' done' : status === '可执行' ? ' ready' : ' check')
      }
      onClick={onClick}
    >
      <div className="row grow">
        <Symbol
          size={16}
          color={n.done ? 'var(--green)' : status === '可执行' ? 'var(--blue)' : 'var(--muted)'}
        />
        <strong className="truncate" title={n.title}>
          {n.added ? '新增 · ' : n.recheck ? '复验 · ' : ''}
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
  const { t, viewer } = useApp()
  if (!nativeHandoffs) return <ReviewPeople q={q} edit={edit} />
  const room = t.rooms.find((r) => r.remoteId === q.remoteTeamId)
  return (
    <>
      <ReviewPeople q={q} edit={false} />
      {!viewer && room?.canManage && q.remoteId && !q.secret && canSeeTask(q) && (
        <TaskAssistance key={q.remoteId} t={t} task={q} />
      )}
    </>
  )
}

function ReviewPeople({ q, edit = false }) {
  const { t, user } = useApp()
  const [show, set] = useState(false),
    [key, search] = useState(''),
    [id, pick] = useState(''),
    [job, type] = useState('参与当前任务的专项检查'),
    [name, rename] = useState(''),
    [share, select] = useState(['目标', '验收条件']),
    [creating, toggle] = useState(false)
  const room = person(t, q.executor)
  const participants = actorIds(t, q)
  const pending = (q.inviteInfo || []).filter((i) => i.pending && !i.ended)
  const candidates = [...t.bots, ...t.members].filter(
    (x) =>
      active(x) &&
      (x.scope !== 'private' || x.createdBy === user.id) &&
      x.role !== 'viewer' &&
      !participants.includes(x.id) &&
      !pending.some((i) => i.id === x.id) &&
      (!q.secret || !x.role || q.allowed.includes(x.id)),
  )
  const visible = candidates.filter((x) =>
    [x.name, x.job, x.skills?.join(' '), x.role ? '真人' : 'Agent Hub Bot']
      .join(' ')
      .toLowerCase()
      .includes(key.toLowerCase()),
  )
  const mats = [
    ['目标', q.title],
    ['验收条件', q.criteria],
    ...(q.context ? [['任务摘要', q.context]] : []),
    ...(q.sources || []).filter((s) => sourceSnapshot(t, s)).map((s) => [s.id, s.title + ' v' + s.version]),
  ]
  const remove = (i) =>
    commit(() => {
      q.invites = q.invites.filter((v) => v !== i.id)
      for (const n of q.nodes) n.helpers = n.helpers?.filter((v) => v !== i.id)
      i.ended = now()
      event(q, '结束临时协作 · ' + person(t, i.id).name)
      announce(t, q, person(t, i.id).name + ' 已结束本次协作。', 'people', '查看成员')
    }, '结束临时参与')
  function invite(target, auto = false) {
    if (!edit || !job.trim() || !share.includes('目标')) return
    if (
      auto &&
      (!room.recruit ||
        Number(room.recruitBudget || 0) < 1 ||
        q.invites.length >= Number(room.recruitLimit || 1) ||
        q.budget - q.spent < 1 ||
        t.budget - t.spent < 1)
    )
      return toast('当前未授权自动招募或已达上限，请手动核对。')
    let actor = candidates.find((a) => a.id === target)
    if (creating && name.trim())
      actor = {
        id: uid(),
        name: name.trim(),
        job: job.trim(),
        skills: [job.trim()],
        status: '已启用',
        version: '0.1',
        env: q.env,
        taskId: q.id,
      }
    if (!actor) return
    commit(() => {
      if (creating) (t.tempBots ??= []).push(actor)
      const request = {
        id: actor.id,
        pending: !!actor.role,
        job: job.trim(),
        shared: mats.filter(([k]) => share.includes(k)).map(([, v]) => v),
        time: now(),
        created: creating,
      }
      ;(q.inviteInfo ??= []).push(request)
      if (!request.pending) q.invites.push(actor.id)
      if (auto) {
        q.spent++
        t.spent++
      }
      const result =
        (auto ? '已按授权招募 ' : creating ? '已创建临时 Bot · ' : '已邀请 ') +
        actor.name +
        ' · ' +
        job.trim() +
        (request.pending ? '，等待接受。' : '，仅本次任务。')
      event(q, result)
      announce(t, q, result, 'people', '查看成员')
    }, '本任务临时邀请')
    set(false)
    pick('')
    toggle(false)
  }
  const recommend = visible.find((x) => !x.role && x.id === 'ux') || visible.find((x) => !x.role)
  return (
    <>
      <div className="between">
        <h3>成员与分工</h3>
        {edit && (
          <Btn size="sm" icon={UserPlus} onClick={() => set(!show)}>
            {show ? '收起邀请' : '邀请协助'}
          </Btn>
        )}
      </div>
      {show && (
        <div className="wk-inline stack">
          <div className="row wrap">
            <Btn size="sm" variant={!creating ? 'primary' : 'default'} onClick={() => toggle(false)}>
              搜索成员
            </Btn>
            <Btn size="sm" variant={creating ? 'primary' : 'default'} onClick={() => toggle(true)}>
              创建临时 Bot
            </Btn>
          </div>
          {!creating ? (
            <>
              <Search value={key} onChange={search} placeholder="搜索真人、Bot 或专业能力" />
              {recommend && (
                <button className="link" onClick={() => pick(recommend.id)}>
                  推荐 {recommend.name} · {recommend.job}
                </button>
              )}
              <div className="wk-invite-list">
                {visible.map((x) => (
                  <button key={x.id} className={id === x.id ? 'is-active' : ''} onClick={() => pick(x.id)}>
                    <Avatar id={x.id} />
                    <span className="grow">
                      {x.name}
                      <small>
                        {x.role ? '真人' : x.env === '本地' ? 'Cimi Code' : 'Agent Hub'} · {x.job}
                      </small>
                    </span>
                    {id === x.id && <Check size={16} />}
                  </button>
                ))}
                {!visible.length && <p className="subtle">没有匹配项，可调整关键词或创建临时 Bot。</p>}
              </div>
            </>
          ) : (
            <>
              <Field label="临时 Bot 名称">
                <input
                  value={name}
                  placeholder="例如，键盘体验专家"
                  onChange={(e) => rename(e.target.value)}
                />
              </Field>
              <p className="subtle">
                定义仅用于当前任务，沿用 {q.env} 环境，不获得额外权限。
                {room.createTemporary ? '团队允许按授权动态创建。' : '当前由你确认后创建。'}
              </p>
            </>
          )}
          <Field label="参与职责">
            <textarea value={job} rows={2} onChange={(e) => type(e.target.value)} />
          </Field>
          <b>对方会看到</b>
          {mats.map(([k, v]) => (
            <label key={k} className="row">
              <input
                type="checkbox"
                disabled={k === '目标'}
                checked={share.includes(k)}
                onChange={(e) => select(e.target.checked ? [...share, k] : share.filter((x) => x !== k))}
              />
              <span>{v}</span>
            </label>
          ))}
          <p className="subtle">仅此任务，结束时回收临时权限。其他会话、个人设备和凭据不会共享。</p>
          <div className="row wrap">
            <Btn
              variant="primary"
              disabled={!job.trim() || !(creating ? name.trim() : id)}
              onClick={() => invite(id)}
            >
              {creating ? '创建并加入' : '确认邀请'}
            </Btn>
            {!creating && room.recruit && recommend && (
              <Btn onClick={() => invite(recommend.id, true)}>按规则自动招募</Btn>
            )}
          </div>
        </div>
      )}
      {participants.map((id) => {
        const info = q.inviteInfo?.find((i) => i.id === id && !i.ended)
        const items = q.nodes.filter((n) => n.assignee === id || n.helpers?.includes(id))
        return (
          <div key={id} className="row wk-person">
            <Avatar id={id} size={30} />
            <div className="grow">
              <strong>{person(t, id).name}</strong>{' '}
              <small className="subtle">
                {id === q.owner
                  ? '负责人'
                  : info
                    ? '临时成员'
                    : (q.leader || room.leader) === id
                      ? 'Leader'
                      : '固定成员'}
              </small>
              <p className="subtle">
                {items.map((n) => n.title).join('、') || info?.job || person(t, id).job}
              </p>
              {info && (
                <details>
                  <summary className="subtle">已共享 {info.shared.length} 项</summary>
                  {info.shared.map((m, i) => (
                    <p key={i}>{m}</p>
                  ))}
                </details>
              )}
            </div>
            {edit && info && (
              <Btn
                size="sm"
                onClick={() =>
                  items.some((n) => !n.done && n.assignee === id)
                    ? toast('请先在任务图交接未完成的工作项')
                    : remove(info)
                }
              >
                移除
              </Btn>
            )}
          </div>
        )
      })}
      {pending.map((i) => (
        <div key={i.id} className="stack wk-inline">
          <b>{person(t, i.id).name} · 待接受</b>
          <p>{i.job}</p>
          {edit && (
            <div className="row">
              <Btn
                size="sm"
                onClick={() =>
                  commit(() => {
                    i.pending = false
                    q.invites.push(i.id)
                    event(q, person(t, i.id).name + ' 接受临时邀请', i.id)
                  }, '临时邀请已接受')
                }
              >
                模拟接受
              </Btn>
              <Btn size="sm" onClick={() => remove(i)}>
                模拟拒绝
              </Btn>
            </div>
          )}
        </div>
      ))}
      {q.formerInvites?.map((id) => (
        <div key={id} className="row">
          <Avatar id={id} /> {person(t, id).name} <span className="subtle">本次协作已结束</span>
        </div>
      ))}
    </>
  )
}

function Delegate(props) {
  const { t } = useApp()
  if (!nativeHandoffs) return <ReviewDelegate {...props} />
  return (
    <div className="wk-inline stack">
      <TeamHandoffServices t={t} job={props.q} node={props.n} />
      <Btn onClick={props.close}>关闭委托</Btn>
    </div>
  )
}

function ReviewDelegate({ q, n, close }) {
  const { t, user } = useApp()
  const choices = t.rooms.filter((x) => active(x) && x.id !== q.executor)
  const [mode, setMode] = useState('委托团队'),
    [target, choose] = useState(choices.find((x) => x.id === 'platform')?.id || choices[0]?.id || ''),
    [title, rename] = useState(/收藏顺序/.test(n.title) ? '用户偏好服务' : n.title),
    [summary, describe] = useState(n.criteria),
    [budget, setBudget] = useState(Math.min(20, q.budget - q.spent)),
    [existing, select] = useState('')
  const reaches = (task, target, seen = new Set()) => {
    if (!task || seen.has(task.id)) return false
    if (task.id === target) return true
    seen.add(task.id)
    return task.nodes.some(
      (item) =>
        item.childId &&
        reaches(
          t.tasks.find((v) => v.id === item.childId),
          target,
          seen,
        ),
    )
  }
  const available = t.tasks.filter(
    (x) =>
      !reaches(x, q.id) &&
      x !== q &&
      x.id !== q.parentId &&
      !x.parentId &&
      !x.archived &&
      canSeeTask(x) &&
      !x.secret &&
      !['草稿', '已取消'].includes(x.status),
  )
  const submit = () => {
    if (n.done || n.childId || n.assignment || q.parentId || terminal(q))
      return toast('该工作已有安排，或当前任务不能继续拆分。')
    const other = available.find((x) => x.id === existing)
    const local = mode === '独立子任务'
    const link = mode === '关联已有任务'
    if (link && q.nodes.some((item) => item.childId === existing))
      return toast('已关联同一项任务，请勿重复派工。')
    if (link && !other) return toast('请选择一个可访问的已有任务。')
    if (
      !link &&
      (!title.trim() ||
        !summary.trim() ||
        !Number.isInteger(+budget) ||
        +budget <= 0 ||
        +budget > Math.min(q.budget - q.spent, t.budget - t.spent))
    )
      return toast('请补充目标和摘要，预算不能超过剩余额度。')
    if (!link && !local && (!target || q.secret)) return toast('请确认可用的接收方和共享范围。')
    commit(() => {
      if (link) {
        n.childId = other.id
        n.linked = true
      } else {
        n.assignment = {
          summary: summary.trim(),
          title: title.trim(),
          executor: local ? q.executor : target,
          budget: +budget,
          by: user.id,
          status: '待受理',
        }
        if (local) acceptAssignment(t, q, n)
      }
      syncWaiting(q)
      const message =
        '「' +
        n.title +
        '」' +
        (link ? '已关联现有任务' : local ? '已拆为独立子任务' : '已送达，等待对方受理') +
        '。'
      event(q, message)
      announce(t, q, message, 'graph', '查看委托')
    }, mode)
    close()
  }
  return (
    <div className="wk-inline stack">
      <b>交接与依赖</b>
      <Field label="处理方式">
        <select value={mode} onChange={(e) => setMode(e.target.value)}>
          {['委托团队', '独立子任务', '关联已有任务'].map((v) => (
            <option key={v}>{v}</option>
          ))}
        </select>
      </Field>
      {mode === '关联已有任务' ? (
        <Field label="已有任务">
          <select value={existing} onChange={(e) => select(e.target.value)}>
            <option value="">选择已有交付</option>
            {available.map((x) => (
              <option value={x.id} key={x.id}>
                {x.title}
              </option>
            ))}
          </select>
        </Field>
      ) : (
        <>
          {mode === '委托团队' && (
            <Field label="接收方">
              <select value={target} onChange={(e) => choose(e.target.value)}>
                {choices.map((x) => (
                  <option value={x.id} key={x.id}>
                    {x.name}
                  </option>
                ))}
              </select>
            </Field>
          )}
          <Field label="独立交付目标">
            <input value={title} onChange={(e) => rename(e.target.value)} />
          </Field>
          <Field label="将共享的摘要及验收标准">
            <textarea rows={3} value={summary} onChange={(e) => describe(e.target.value)} />
          </Field>
          <Field label="分配预算（点）">
            <input type="number" min={1} value={budget} onChange={(e) => setBudget(e.target.value)} />
          </Field>
        </>
      )}
      <p className="subtle">
        本工作项等待交付，独立工作继续。仅共享目标与摘要，双方各自管理会话、资源与授权。
      </p>
      <div className="row">
        <Btn variant="primary" onClick={submit}>
          {mode === '委托团队' ? '确认委托' : mode === '独立子任务' ? '创建子任务' : '确认关联'}
        </Btn>
        <Btn onClick={close}>取消</Btn>
      </div>
    </div>
  )
}
function acceptAssignment(t, q, n) {
  const req = n.assignment
  if (!req || n.childId || terminal(q)) return
  const id = q.id === 'T-101' && !t.tasks.some((x) => x.id === 'T-102') ? 'T-102' : uid()
  const child = createTask(t, {
    id,
    parentId: q.id,
    owner: req.by,
    executor: req.executor,
    title: req.title,
    criteria: req.summary,
    context: req.summary,
    source: '任务委托',
    budget: req.budget,
    secret: q.secret,
    allowed: q.secret ? [req.by] : [],
  })
  n.childId = child.id
  n.assignment.status = '已受理'
  q.budget -= req.budget
  event(q, '已受理 · ' + req.title, req.executor)
  announce(t, q, '已受理「' + req.title + '」，完成后将回传验收结果。', 'graph', '查看委托', req.executor)
}
function HandoffCard({ q, n, edit }) {
  const { t } = useApp()
  const [more, set] = useState('')
  const req = n.assignment,
    child = t.tasks.find((x) => x.id === n.childId && canSeeTask(x))
  const accepted = child && child.status === '已完成'
  const act = (label, fn) =>
    commit(() => {
      fn()
      event(q, label)
    }, label)
  const release = () => {
    if (req) req.status = '已收回'
    n.assignment = null
    delete n.childId
    if (q.waitReason === '工作项') launch(t, q)
  }
  return (
    <div className="wk-inline stack">
      <div className="between">
        <b>{n.title}</b>
        <span className="wk-tag">{child?.status || req?.status || '仅可见委托结果'}</span>
      </div>
      <p>
        {child?.title || req?.title} · {person(t, child?.executor || req?.executor).name}
      </p>
      {req && (
        <p className="subtle">
          {req.summary} · {req.budget} 点
        </p>
      )}
      {accepted && (
        <p className="notice">已回传{n.result ? ' v' + n.result.version : ''}，可接收并继续联调。</p>
      )}
      <div className="row wrap">
        {child && (
          <Btn size="sm" onClick={() => openTeamTask(child)}>
            打开子任务
          </Btn>
        )}
        {edit && req && !n.childId && (
          <>
            <Btn
              variant="primary"
              size="sm"
              onClick={() => {
                const remaining = Math.min(q.budget - q.spent, t.budget - t.spent)
                if (req.budget > remaining) {
                  return toast('剩余额度不足，请收回后调整。')
                }
                act('接收委托', () => acceptAssignment(t, q, n))
              }}
            >
              模拟受理
            </Btn>
            <Btn size="sm" onClick={() => act('对方拒绝，收回本项工作', release)}>
              模拟拒绝
            </Btn>
          </>
        )}
        {edit && accepted && !n.done && (
          <Btn
            variant="primary"
            size="sm"
            onClick={() =>
              act('接收子任务结果 · ' + n.title, () => {
                n.output = '已接收 ' + child.title + ' ' + (n.result ? 'v' + n.result.version : '')
                n.done = true
                if (q.status === '执行中' || q.waitReason === '工作项') launch(t, q)
                announce(t, q, '已接收「' + n.title + '」的结果，可继续联调。')
              })
            }
          >
            接收结果
          </Btn>
        )}
        {edit && child && !n.done && (
          <Btn size="sm" onClick={() => act('已解除依赖，保留独立工作', release)}>
            解除依赖
          </Btn>
        )}
      </div>
      {edit && child && !terminal(child) && !n.done && (
        <div className="row">
          <input
            aria-label="补充共享说明"
            value={more}
            placeholder="仅发送这次补充"
            onChange={(e) => set(e.target.value)}
          />
          <Btn
            disabled={!more.trim()}
            size="sm"
            onClick={() =>
              act('已补充委托说明', () => {
                announce(t, child, '委托方补充 · ' + more, 'context', '查看资料', q.executor)
                child.context += '\n' + more
                set('')
              })
            }
          >
            补充要求
          </Btn>
        </div>
      )}
    </div>
  )
}
export function Graph({ q, compact = false, vertical = false, expanded = false, edit, quote }) {
  const { t, user } = useApp(),
    [draft, set] = useState(null),
    [error, show] = useState(''),
    [delegate, offer] = useState(false)
  const rows = q.nodes
  const waitingForTeam = useHandoffWaiting(
    nativeHandoffs && rows.length && t.rooms.find((r) => r.id === q.executor)?.remoteId,
    q.remoteId,
  )
  edit = edit && !q.pendingTask
  const add = (d) => {
    set({ title: '', assignee: '', criteria: '', deps: [], ...d })
    show('')
    offer(false)
  }
  const people = actorIds(t, q)
  const chains = rows.map((n) => lineage(rows, n.id))
  const longest = chains.reduce((l, c) => (l.length >= c.length ? l : c), [])
  const levels = rows.map((n, i) => chains[i].length - 1)
  const columns = Array.from({ length: Math.max(...levels) + 1 }, (_, level) =>
    rows.filter((n, i) => levels[i] === level),
  )
  const count = Math.max(1, ...columns.map((c) => c.length))
  const chartRef = React.useRef(null)
  const [chartWidth, resize] = React.useState(338)
  React.useLayoutEffect(() => {
    const element = chartRef.current
    if (!vertical || compact || !element) return
    resize(element.clientWidth)
    const observer = new ResizeObserver(() => resize(element.clientWidth))
    observer.observe(element)
    return () => observer.disconnect()
  }, [compact, vertical])
  const dx = vertical ? 8 : 48
  const h = vertical ? 78 : 86,
    dy = vertical ? 27 : 24
  const width = vertical ? Math.max(244, chartWidth, Math.min(count, 20) * 84) : columns.length * 243 - 8
  const height = vertical ? (h + dy) * Math.max(1, columns.length) - dy + 28 : (h + dy) * count - dy + 64
  const pos = {}
  columns.forEach((c, i) =>
    c.forEach((n, j) => {
      const w = vertical
        ? Math.min(expanded ? 210 : 162, Math.floor((width - 16 - dx * (c.length - 1)) / c.length))
        : 195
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
    if (!n.title.trim() || !n.criteria.trim()) return show('请填写工作项目标和验收条件。')
    const existing = n.id && rows.find((r) => r.id === n.id)
    if (existing?.done || existing?.assignment || existing?.childId || terminal(q))
      return show('该工作项已经结束，请重新查看任务。')
    if (!existing && rows.length >= (t.maxSteps || 20)) return show('已达到工作空间允许的步骤上限。')
    if (!n.id) n.id = uid()
    if (existing && !draft.previousAssignee && existing.assignee && existing.assignee !== n.assignee)
      return show('该工作项已被认领，请刷新后再次查看。')
    const updated = existing ? rows.map((r) => (r.id === n.id ? n : r)) : [...rows, n]
    try {
      lineage(updated, n.id)
    } catch (e) {
      return show(e.message)
    }
    if (finish) {
      if (waitingForTeam.has(n.remoteId)) return show('请先验收或收回该工作项的团队委托。')
      if (waitingFor(q, n) || waiting(q, n).length || !n.assignee || q.status !== '执行中')
        return show('需要先完成依赖并分配执行者。')
      if (!n.output?.trim()) return show('请填写本工作项的成果记录。')
      if (guard(t, q, true)) return show(guard(t, q, true))
      n.done = true
    }
    const transfer = !!(existing?.assignee && existing.assignee !== n.assignee)
    function save() {
      if (q.remoteId && !q.previewPlan) {
        taskAction(q, 'node', { node: n, finish, handoff: transfer ? handoff?.trim() : undefined })
        set(null)
        return
      }
      commit(() => {
        q.nodes = updated
        if (finish) {
          t.spent++
          q.spent++
        }
        if (q.status === '执行中') {
          setStatus(q, '执行中')
          syncWaiting(q)
        }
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
            '工作项「' +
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
        '交接工作项「' + n.title + '」？',
        '将目标、当前进度与成果交给' +
          (n.assignee ? person(t, n.assignee).name : '下一位认领人') +
          '。原成员保留历史署名，个人权限不会转移。',
        save,
        '确认交接',
      )
    else save()
  }
  const editable = draft && edit && !draft.done && !draft.childId && !draft.assignment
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
            添加工作项
          </Btn>
        )}
      </div>
      {!rows.length ? (
        <p className="subtle">尚未添加工作项。</p>
      ) : compact ? (
        <div>
          {rows.map((n) => (
            <TaskNode
              key={n.id}
              compact
              q={q}
              n={n}
              handoff={waitingForTeam.get(n.remoteId)}
              onClick={() => add({ ...n, previousAssignee: n.assignee })}
            />
          ))}
        </div>
      ) : (
        <>
          <div className="wk-chart panel" ref={chartRef} tabIndex={0} aria-label="任务依赖图，可横向滚动">
            <div style={{ position: 'relative', width, height, margin: 'auto' }}>
              <svg width={width} height={height} aria-hidden="true">
                {rows.flatMap((n) =>
                  n.deps.map((id) => {
                    const a = pos[id],
                      b = pos[n.id],
                      x1 = a.left + (vertical ? a.width / 2 : a.width),
                      y1 = a.top + (vertical ? h : h / 2),
                      x2 = b.left + (vertical ? b.width / 2 : 0),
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
                  handoff={waitingForTeam.get(n.remoteId)}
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
          {!vertical && <People q={q} edit={edit} />}
        </>
      )}
      {rows
        .filter((n) => n.childId || n.assignment)
        .map((n) => (
          <HandoffCard q={q} n={n} edit={edit} key={n.id} />
        ))}
      {draft && (
        <Dialog
          title={draft.id ? '工作项详情' : '添加工作项'}
          width={540}
          onClose={() => set(null)}
          footer={
            <>
              {selected && quote && (
                <Btn size="sm" onClick={() => quote('「工作项 · ' + selected.title + '」')}>
                  引用到聊天
                </Btn>
              )}
              {selected && edit && (
                <Btn variant="ghost" onClick={() => add({ deps: [draft.id], criteria: q.criteria })}>
                  新增后续工作项
                </Btn>
              )}
              {editable && selected && !draft.assignee && people.includes(user.id) && (
                <Btn onClick={() => apply({ ...draft, assignee: user.id })}>由我认领</Btn>
              )}
              {editable ? (
                <>
                  <Btn variant="primary" onClick={() => apply(draft)}>
                    保存工作项
                  </Btn>
                  {selected && draft.assignee && !waiting(q, draft).length && q.status === '执行中' && (
                    <Btn onClick={() => apply(draft, true)}>完成工作项</Btn>
                  )}
                </>
              ) : (
                <Btn onClick={() => set(null)}>关闭</Btn>
              )}
            </>
          }
        >
          <div className="stack">
            <Field label="工作内容">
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
                <option value="" disabled={!!selected?.remoteId && !!selected.assignee}>
                  等待认领
                </option>
                {people.map((id) => (
                  <option key={id} value={id}>
                    {person(t, id).name}
                  </option>
                ))}
              </select>
            </Field>
            {editable && !q.remoteId && (
              <Field label="协同成员">
                <div className="row wrap">
                  {people
                    .filter((id) => id !== draft.assignee)
                    .map((id) => (
                      <label key={id} className="row">
                        <input
                          type="checkbox"
                          checked={draft.helpers?.includes(id) || false}
                          onChange={(e) =>
                            set({
                              ...draft,
                              helpers: e.target.checked
                                ? [...(draft.helpers || []), id]
                                : draft.helpers.filter((k) => k !== id),
                            })
                          }
                        />
                        {person(t, id).name}
                      </label>
                    ))}
                </div>
              </Field>
            )}
            <Field label="本阶段协作模式">
              <select
                disabled={!editable}
                value={draft.strategy || ''}
                onChange={(e) => set({ ...draft, strategy: e.target.value })}
              >
                <option value="">跟随任务 · {q.strategy}</option>
                {strategies
                  .filter((v) => v !== 'Leader 协调' || q.leader || person(t, q.executor).leader)
                  .map((v) => (
                    <option key={v}>{v}</option>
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
            {selected?.remoteId &&
              (selected.assignee === user.id || t.rooms.find((r) => r.id === q.executor)?.owner === user.id) && (
                <NodeHandoffs key={selected.remoteId} taskId={selected.remoteId} />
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
            {selected && waitingForTeam.has(selected.remoteId) && (
              <span className="notice">{waitingForTeam.get(selected.remoteId)} · 其他独立工作可以继续。</span>
            )}
            {editable && selected && !q.parentId && q.status === '执行中' && (
              <Btn onClick={() => offer(!delegate)}>{delegate ? '收起委托' : nativeHandoffs ? '委托团队' : '拆分子任务或委托团队'}</Btn>
            )}
            {delegate && selected && (
              <Delegate
                q={q}
                n={selected}
                close={() => {
                  offer(false)
                  set(null)
                }}
              />
            )}
            {editable && selected && draft.block === '已暂停' && (
              <Btn
                onClick={() => {
                  if (q.remoteId) {
                    taskAction(q, 'nodeStatus', { node: selected, verb: 'resume' })
                    set(null)
                    return
                  }
                  commit(() => {
                    selected.block = ''
                    if (q.waitReason === '工作项') launch(t, q)
                    event(q, '继续工作项 · ' + selected.title)
                  }, '恢复工作项')
                  set(null)
                }}
              >
                恢复工作项
              </Btn>
            )}
            {editable && selected && !draft.block && q.status === '执行中' && (
              <Btn
                onClick={() => {
                  if (q.remoteId) {
                    taskAction(q, 'nodeStatus', { node: selected, verb: 'pause' })
                    set(null)
                    return
                  }
                  commit(() => {
                    selected.block = '已暂停'
                    syncWaiting(q)
                    event(q, '暂停工作项 · ' + selected.title)
                  }, '暂停工作项')
                  set(null)
                }}
              >
                暂停此项
              </Btn>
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

function NodeHandoffs({ taskId }) {
  const [entries, setEntries] = useState([])
  const [error, setError] = useState('')
  useEffect(() => {
    const controller = new AbortController()
    api('/tasks/' + taskId + '/handoffs', { signal: controller.signal })
      .then((items) => {
        if (!controller.signal.aborted) setEntries(items)
      })
      .catch((e) => {
        if (!controller.signal.aborted) setError(e.message)
      })
    return () => controller.abort()
  }, [taskId])
  if (error) return <p role="alert">交接记录读取失败，{error}</p>
  if (!entries.length) return null
  return (
    <section className="stack" aria-label="工作项交接记录">
      <strong>交接记录</strong>
      {entries.slice().reverse().map((item) => (
        <div className="notice" key={item.id}>
          <div style={{ whiteSpace: 'pre-wrap', overflowWrap: 'anywhere' }}>{item.summary}</div>
          <small className="subtle">{item.progress}</small>
        </div>
      ))}
    </section>
  )
}
