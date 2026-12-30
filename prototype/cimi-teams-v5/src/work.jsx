import { attentionItems, attentionId, remind, selectRequest } from './live/attention.js'
import { standalone } from './live/api'
import React, { useState } from 'react'
import {
  Plus,
  List,
  Columns3,
  Filter,
  Target,
  ChevronRight,
  BellRing,
  Clock3,
  LockKeyhole,
  UserRoundCog,
} from 'lucide-react'
import {
  useApp,
  getApp,
  openTeamTask,
  appendMessage,
  commit,
  go,
  openModal,
  ask,
  uid,
  person,
  canSeeTask,
  now,
  modes,
  strategies,
} from './store.js'
import { Sheet as Dialog } from './taskV5UI.jsx'
import { Page, Field, Search, Btn, IconBtn, TaskTabs, Avatar, Status, Empty, Tabs } from './ui.jsx'
import {
  connectedTask,
  queueCreation,
  queueTask,
  createTask,
  usableTaskSource,
  needsPlan,
  ensureTaskConversation,
  announce,
  needsAttention,
  active,
  actorIds,
  event,
  issueFor,
  setStatus,
  launch,
  plan,
  terminal,
  currentArtifact,
  isRoom,
  today,
} from './workData.js'
import { TaskDetail, RecordView, Artifacts } from './workDetail.jsx'
import './work.css'
export { createTask, needsAttention, submitFile, workSeed } from './workData.js'

const titles = ['全部', '进行中', '需我处理', '已结束', '已归档']
const auths = [
  'A0 · 仅建议',
  'A1 · 已授权只读',
  'A2 · 隔离环境测试',
  'A3 · 业务写入需审批',
  'A4 · 外部发布需审批',
]
const available = (t, id) =>
  [
    ...t.rooms.filter((r) => r.members.includes(id) || (r.owner || t.owner) === id),
    ...t.bots.filter((b) => b.scope !== 'private' || b.createdBy === id),
  ].filter(active)
const members = (t) => t.members.filter((x) => x.role !== 'viewer')
export function pendingGrants() {
  const { t, user, admin, viewer } = getApp()
  return admin && !viewer
    ? (t.grants || []).filter(
        (g) =>
          g.status === '待审批' &&
          (!g.taskId || canSeeTask(t.tasks.find((q) => q.id === g.taskId))) &&
          !(g.requestedBy === user.id && /^A[34]/.test(g.scope)),
      )
    : []
}
function options(values) {
  return values.map((x) => (
    <option key={x.id || x} value={x.id || x}>
      {x.name || x}
    </option>
  ))
}

export function TaskForm({ data = {}, close }) {
  const { t, user, viewer } = useApp()
  const original = t.tasks.find((x) => x.id === data.editId && canSeeTask(x))
  const choices = available(t, user.id)
  const first = data.executor || original?.executor || choices[0]?.id || ''
  const [f, set] = useState(() => ({
    title: '',
    executor: first,
    owner: user.id,
    criteria: '交付可复用的成果，注明来源与适用范围，并通过独立复核。',
    scope: '使用已授权资料，完成后仅在工作空间内交付。',
    strategy: isRoom(t, first) ? person(t, first).strategy : '直接执行',
    mode: '协作',
    env: person(t, first).env || '云端',
    budget: 60,
    auth: 'A1',
    priority: '普通',
    due: '',
    planning: '自动判断',
    adjust: '用户确认',
    template: '',
    leader: person(t, first).leader || '',
    resourceMode: '按需选择已授权资料',
    sourceIds: [],
    ref: '',
    context: '',
    format: '报告',
    ...original,
    ...data,
  }))
  const [discuss, setDiscuss] = useState((original || data)?.status === '待开始' && !original?.planPending)
  const teamTask = isRoom(t, f.executor)
  const chooseStart = !original || ['草稿', '待开始'].includes(original.status)
  const [share, setShare] = useState(!!f.context)
  const [err, error] = useState('')
  const field = (k, label, list, attr = {}) => (
    <Field label={label}>
      {list ? (
        <select value={f[k]} onChange={(e) => update(k, e.target.value)} {...attr}>
          {options(list)}
        </select>
      ) : (
        <input value={f[k] || ''} onChange={(e) => update(k, e.target.value)} {...attr} />
      )}
    </Field>
  )
  const update = (k, v) => {
    let next = { ...f, [k]: v }
    if (k === 'executor') {
      next.strategy = isRoom(t, v) ? person(t, v).strategy : '直接执行'
      next.leader = person(t, v).leader || ''
      next.adjust = '用户确认'
      next.env = person(t, v).env || '云端'
    }
    if (k === 'mode' && ['咨询', '评审'].includes(v) && next.auth > 'A1') next.auth = 'A1'
    set(next)
    error('')
  }
  const authRestricted = ['咨询', '评审'].includes(f.mode)
  const remote = ['混合', '本地'].includes(f.env)
  const check = (draft) => {
    if (viewer) return error('当前身份只读')
    const title = f.title.trim()
    if (!title) return error('请写下本次任务的目标')
    if (connectedTask(f) && !draft) {
      if (f.secret && teamTask) return error('团队任务对全队开放。机密任务请使用独立 Bot，或取消机密设置。')
      if (teamTask ? !person(t, f.executor).members.includes(f.owner) : f.owner !== user.id)
        return error('请选择承接团队内的业务负责人。独立 Bot 任务由本人负责。')
      if (original?.remoteId && original.due && !f.due) return error('修改截止日期时请选择新的日期。')
    }
    if (!choices.find((x) => x.id === f.executor)) return error('请选择可用的执行者')
    if (!f.criteria.trim()) return error('请填写成功条件')
    if (
      !draft &&
      (!Number.isInteger(Number(f.budget)) ||
        f.budget <= 0 ||
        f.budget > t.budget - t.spent + (original?.spent || 0) ||
        Number(f.budget) <= (original?.spent || 0))
    )
      return error('预算超出可用范围，请在执行设置中调整')
    if (!draft && f.due && f.due < today()) return error('截止日期已过，请在执行设置中重新选择')
    if (!members(t).some((m) => m.id === f.owner)) return error('请选择有效的负责人')
    if (f.auth > 'A1' && authRestricted) return error('咨询和评审模式只允许建议或只读')
    if (!draft && f.resourceMode === '仅使用我指定的资料' && !f.sourceIds?.length && !share)
      return error('请在任务资源中指定至少一份资料。')
    const pending = !draft && chooseStart && discuss
    if (
      teamTask &&
      (f.strategy === 'Leader 协调' || f.adjust === 'Leader Bot 决定') &&
      !t.bots.some((b) => active(b) && b.id === f.leader && person(t, f.executor).members.includes(b.id))
    )
      return error('请先选择一位可用的 Leader Bot')
    const sources = (f.sourceIds || [])
      .map((id) => t.assets.find((a) => a.id === id && usableTaskSource(a)))
      .filter(Boolean)
      .map((a) => ({ id: a.id, title: a.title, version: a.version, why: '创建任务时指定' }))
    const { onCreated, editId, ...payload } = {
      ...f,
      title,
      budget: Number(f.budget),
      context: share ? f.context : '',
      sources: [
        ...sources,
        ...(original?.sources || []).filter(
          (item) => !original.sourceIds?.includes(item.id) && !sources.some((x) => item.id === x.id),
        ),
      ],
      status: draft ? '草稿' : pending ? '待开始' : '执行中',
    }
    const save = () => {
      let q
      commit(
        (team) => {
          if (original) {
            q = original
            if (q.remoteId) {
              const {
                title,
                criteria,
                scope,
                context,
                due,
                priority,
                ref,
                format,
                budget,
                sources,
                sourceIds,
                resourceMode,
              } = payload
              queueTask(q, 'edit', {
                fields: {
                  title,
                  criteria,
                  scope,
                  context,
                  due,
                  priority,
                  ref,
                  format,
                  budget,
                  sources,
                  sourceIds,
                  resourceMode,
                },
              })
              return
            }
            const replan =
              payload.executor !== q.executor ||
              payload.strategy !== q.strategy ||
              payload.template !== q.template
            const before = q.title,
              criteria = q.criteria
            const a = currentArtifact(t, q)
            if (a && ['待复核', '待验收'].includes(a.status)) {
              a.status = '已失效'
              a.reason = '任务契约已修改，需重新验证。'
            }
            Object.assign(q, payload, { approved: false })
            const pol = t.policies.find((p) => p.name === q.strategy)
            if (pol)
              q.policy = {
                name: pol.name,
                version: pol.version,
                hook: pol.hook,
                blocking: pol.blocking,
                rule: pol.rule,
              }
            if (replan) {
              ;(q.priorPlans ??= []).push({ time: now(), nodes: q.nodes })
              q.nodes = plan(t, q)
              event(q, '执行者或策略变更，保留原计划并重新分工')
            }
            q.planPending = !pending && !draft && needsPlan(q)
            if (pending || draft) setStatus(q, payload.status)
            else launch(t, q)
            event(
              q,
              '更新工作契约 · ' +
                (before === title ? '' : before + ' → ' + title + ' · ') +
                (criteria === f.criteria ? '' : '原标准为「' + criteria + '」 · ') +
                '需要重新验证',
            )
          } else q = createTask(team, payload)
          if (original && !draft) {
            if (connectedTask(q)) queueCreation(q)
            let session = ensureTaskConversation(team, q)
            Object.assign(session, { title: q.title, target: q.executor, mode: q.mode, strategy: q.strategy })
            if (!connectedTask(q)) announce(team, q, '已更新当前任务。' + issueFor(q))
          }
          const origin = team.sessions.find(
            (s) => s.id === q.sessionId && !s.taskId && isRoom(team, s.target),
          )
          if (
            origin &&
            origin.target === q.executor &&
            !q.secret &&
            !draft &&
            !origin.messages.some((m) => m.taskLink === q.id)
          ) {
            appendMessage(origin, user.id, '', { taskLink: q.id })
          }
        },
        draft ? '保存任务草稿' : original ? '调整任务契约' : '发起协作任务',
      )
      onCreated?.(q)
      close()
      if (!draft) openTeamTask(q)
      else go('task', q.id)
    }
    if (original?.remoteId) save()
    else if (original && original.status !== '草稿')
      ask(
        '更新这份工作契约？',
        '已提交的候选成果将失效。调整策略或执行者时将重新分工，历史记录保留。变更后重新核对权限和证据。',
        save,
        '确认并重验',
      )
    else if (!draft && (f.auth > 'A1' || (share && f.context && f.executor !== first)))
      ask(
        '确认执行范围',
        person(t, f.executor).name +
          ' 将收到已勾选的资料，范围为 ' +
          f.auth +
          '。业务写入和外部发布还需单独审批。',
        save,
        '确认发起',
      )
    else save()
  }
  if (!choices.length)
    return (
      <Dialog title="发起任务" onClose={close}>
        <Empty title="请先选择一位专家" description="添加 Bot 后就可以委托工作。">
          <Btn onClick={() => go('bots')}>前往 Bot 目录</Btn>
        </Empty>
      </Dialog>
    )
  const policy = t.policies.find((p) => p.name === f.strategy)
  return (
    <Dialog
      title={original ? '调整任务' : '创建任务'}
      onClose={close}
      width={640}
      footer={
        <>
          {!original && (
            <Btn variant="ghost" onClick={() => check(true)}>
              保存草稿
            </Btn>
          )}
          <Btn onClick={close}>取消</Btn>
          <Btn variant="primary" onClick={() => check(false)}>
            {original && original.status !== '草稿' ? '保存变更' : '创建任务'}
          </Btn>
        </>
      }
    >
      <div className="stack wk-form">
        {chooseStart && (
          <div className="team-start">
            <Tabs
              items={['先讨论', '立即执行']}
              value={discuss ? '先讨论' : '立即执行'}
              onChange={(v) => setDiscuss(v === '先讨论')}
            />
            <p className="subtle">
              {discuss
                ? '先在独立会话里讨论，确认后再执行。'
                : '创建独立会话，按所选协作策略分工并检查授权。'}
            </p>
          </div>
        )}
        {field('title', '任务目标', null, { placeholder: '希望团队交付什么？', autoFocus: true })}
        <div className="grid2">
          {field('executor', '承接团队或 Bot', choices, {
            disabled: !!original && original.status !== '草稿',
          })}
          {field('owner', '业务负责人', members(t), { disabled: !!original?.remoteId })}
        </div>
        <Field label="成功条件">
          <textarea rows={2} value={f.criteria} onChange={(e) => update('criteria', e.target.value)} />
        </Field>
        {!original?.remoteId && (
          <details>
            <summary>
              分工与流程
              <span>
                {teamTask ? f.strategy : 'Bot 独立执行'} · {f.planning}
              </span>
            </summary>
            <div className="stack">
              {field('planning', '规划方式', ['自动判断', '先规划，确认后执行', '直接执行，动态规划'])}
              {teamTask && field('strategy', '协作模式', strategies)}
              {teamTask && (f.strategy === 'Leader 协调' || f.adjust === 'Leader Bot 决定') && (
                <Field label="Leader Bot">
                  <select value={f.leader || ''} onChange={(e) => update('leader', e.target.value)}>
                    <option value="">请选择</option>
                    {options(t.bots.filter((b) => active(b) && person(t, f.executor).members.includes(b.id)))}
                  </select>
                </Field>
              )}
              <Field label="流程模板">
                <select value={f.template || ''} onChange={(e) => update('template', e.target.value)}>
                  <option value="">按目标安排工作项</option>
                  {options(t.policies.filter((p) => p.status === '已发布').map((p) => p.name))}
                </select>
              </Field>
              {field(
                'adjust',
                '执行过程中谁可以调整编排',
                teamTask
                  ? ['用户确认', 'Leader Bot 决定', 'Agent 局部自主调整', 'Agent 自主调整整个任务的编排']
                  : ['用户确认', 'Agent 局部自主调整'],
              )}
              {field('mode', '工作模式', modes, { disabled: !!original?.remoteId })}
              <p className="subtle">
                承接方根据职责分配工作，业务负责人负责决策与验收。改变授权范围仍需另行确认。
              </p>
            </div>
          </details>
        )}
        <details>
          <summary>
            任务资源
            <span>{f.sourceIds?.length ? '已指定 ' + f.sourceIds.length + ' 项' : f.resourceMode}</span>
          </summary>
          <div className="stack">
            {field('resourceMode', '选择范围', [
              '按需选择已授权资料',
              '优先使用我指定的资料',
              '仅使用我指定的资料',
            ])}
            {t.assets.filter(usableTaskSource).map((a) => (
              <label className="row" key={a.id}>
                <input
                  type="checkbox"
                  checked={f.sourceIds?.includes(a.id) || false}
                  onChange={(e) =>
                    update(
                      'sourceIds',
                      e.target.checked
                        ? [...(f.sourceIds || []), a.id]
                        : f.sourceIds.filter((id) => id !== a.id),
                    )
                  }
                />
                {a.title} · v{a.version}
              </label>
            ))}
          </div>
        </details>
        {(f.context || data.context) && (
          <div className="stack wk-block">
            <label className="row">
              <input type="checkbox" checked={share} onChange={(e) => setShare(e.target.checked)} />
              分享以下内容给{person(t, f.executor).name}和任务可见成员
            </label>
            {share && (
              <textarea rows={3} value={f.context} onChange={(e) => update('context', e.target.value)} />
            )}
            <p className="subtle">其余会话内容和私有附件不会自动共享。</p>
          </div>
        )}
        <details open={!!original || !!err || f.auth > 'A1' || remote}>
          <summary>
            执行设置
            <span>
              {f.auth} · {standalone ? '本机 Teams 服务' : f.env} · {f.budget} 点
            </span>
          </summary>
          <div className="stack">
            <div className="grid2">
              <Field label="授权范围">
                <select
                  disabled={!!original?.remoteId}
                  value={f.auth}
                  onChange={(e) => update('auth', e.target.value)}
                >
                  {auths.map((s, i) => (
                    <option key={i} value={'A' + i} disabled={authRestricted && i > 1}>
                      {s}
                    </option>
                  ))}
                </select>
              </Field>
              {standalone ? <Field label="执行环境"><input readOnly value="本机 Teams 服务" /></Field> : field('env', '执行环境', ['云端', '本地', '混合'], { disabled: !!original?.remoteId })}
              {field('budget', '预算上限 · 剩余 ' + (t.budget - t.spent) + ' 点', null, {
                type: 'number',
                min: 1,
              })}
              {field('due', '截止日期', null, { type: 'date' })}
              {field('priority', '优先级', ['高', '普通', '低'])}
              {field('format', '预期成果', ['报告', '文档', '代码变更', '原型', '数据结果'])}
            </div>
            {field('scope', '工作范围与限制')}
            {field('ref', '关联对象（可选）', null, { placeholder: '文档、项目、工单或仓库' })}
            <label className="row">
              <input
                type="checkbox"
                checked={!!f.secret}
                disabled={!!original?.remoteId}
                onChange={(e) => update('secret', e.target.checked)}
              />
              机密任务，仅限负责人和明确指定的成员查看
            </label>
            {f.secret && (
              <div className="row wrap">
                {members(t)
                  .filter((m) => m.id !== f.owner)
                  .map((m) => (
                    <label key={m.id} className="row">
                      <input
                        type="checkbox"
                        checked={f.allowed?.includes(m.id) || false}
                        onChange={(e) =>
                          update(
                            'allowed',
                            e.target.checked
                              ? [...(f.allowed || []), m.id]
                              : f.allowed.filter((id) => id !== m.id),
                          )
                        }
                      />
                      {m.name}
                    </label>
                  ))}
              </div>
            )}
          </div>
        </details>
        {remote && !t.localOnline && (
          <div className="notice">本地设备离线，发起后将等待恢复。私有资料不会上传云端。</div>
        )}
        <p className="subtle">
          {f.secret ? '仅授权成员可见' : '工作空间成员可见'} · {policy?.hook || '提交后验证'} ·{' '}
          {f.auth >= 'A3' ? '启动前需审批' : '切换模式不扩大权限'}
        </p>
        {err && (
          <div role="alert" className="wk-error">
            {err}
          </div>
        )}
      </div>
    </Dialog>
  )
}

function Tasks() {
  const { t, viewer, id, user } = useApp()
  const running = id === 'running'
  const [relation, relate] = useState('全部可见')
  const [tab, change] = useState(titles[0]),
    [query, search] = useState(''),
    [filters, setFilters] = useState(
      running ? { status: '执行中' } : t.rooms.some((r) => r.id === id) ? { executor: id } : {},
    ),
    [extra, more] = useState(running),
    [board, switchView] = useState(false)
  const all = t.tasks.filter(canSeeTask),
    num = Object.values(filters).filter(Boolean).length
  const visible = all
    .filter(
      (q) =>
        relation === '全部可见' ||
        (relation === '我负责的'
          ? q.owner === user.id
          : relation === '我参与的'
            ? q.nodes.some((n) => n.assignee === user.id || n.helpers?.includes(user.id)) ||
              q.invites?.includes(user.id)
            : relation === '子任务'
              ? q.parentId
              : q.owner === user.id || actorIds(t, q).includes(user.id) || q.attentionUser === user.id),
    )
    .filter((q) =>
      tab === '已归档'
        ? q.archived
        : !q.archived &&
          (tab === '全部' ||
            (tab === '需我处理'
              ? needsAttention(q)
              : tab === '已结束'
                ? terminal(q)
                : !terminal(q) && q.status !== '草稿')),
    )
    .filter(
      (q) =>
        [q.title, q.ref, q.source, person(t, q.owner).name, person(t, q.executor).name]
          .join(' ')
          .toLowerCase()
          .includes(query.toLowerCase()) && Object.entries(filters).every(([key, v]) => !v || q[key] === v),
    )
  const selector = (key, text, list) => (
    <select
      aria-label={text}
      value={filters[key] || ''}
      onChange={(e) => setFilters({ ...filters, [key]: e.target.value })}
    >
      <option value="">{text}</option>
      {options(list || [...new Set([filters[key], ...all.map((q) => q[key])].filter(Boolean))])}
    </select>
  )
  const grouped = [
    ['未开始', ['草稿', '待开始', '创建中', '同步失败']],
    ['执行中', ['执行中']],
    ['已暂停或等待', ['已暂停', '等待中', '失败', '已阻塞']],
    ['等待确认', ['待复核', '待审批', '待验收']],
    ['已结束', ['已完成', '已取消']],
  ]
  return (
    <Page
      title="任务中心"
      actions={
        <>
          <Btn icon={Target} onClick={() => go('goals')}>
            目标与职责
          </Btn>
          {!viewer && (
            <Btn variant="primary" icon={Plus} onClick={() => openModal('task')}>
              创建任务
            </Btn>
          )}
        </>
      }
    >
      <TaskTabs />
      <div className="stack">
        <div className="between wrap">
          <div className="row wk-tools">
            <Search value={query} onChange={search} placeholder="搜索任务、成员、关联对象" />
            <Btn icon={Filter} onClick={() => more(!extra)}>
              筛选{num > 0 ? ' · ' + num : ''}
            </Btn>
          </div>
          <div className="row wk-selects">
            <select value={relation} aria-label="参与范围" onChange={(e) => relate(e.target.value)}>
              {options(['全部可见', '与我有关', '我负责的', '我参与的', '子任务'])}
            </select>
            {selector('executor', '所有团队与 Bot', available(t, user.id))}
            <div className="row wk-toggle">
              <IconBtn label="列表" icon={List} aria-pressed={!board} onClick={() => switchView(false)} />
              <IconBtn label="看板" icon={Columns3} aria-pressed={board} onClick={() => switchView(true)} />
            </div>
          </div>
        </div>
        {extra && (
          <div className="row wrap wk-selects">
            {selector('status', '状态')}
            {selector('owner', '负责人', members(t))}
            {selector('ref', '关联对象')}
            {selector('source', '来源')}
            {selector('due', '截止日期')}
            <button className="link" onClick={() => (running ? go('tasks') : setFilters({}))}>
              清空筛选
            </button>
          </div>
        )}
        <Tabs items={titles} value={tab} onChange={change} />
        {!visible.length ? (
          <Empty
            title="没有匹配的任务"
            description={all.length ? '切换状态或清除筛选条件。' : '发起一项工作，或从讨论中委托。'}
          />
        ) : board ? (
          <div className="wk-board">
            {grouped.map(([name, states]) => {
              const rows = visible.filter((q) => states.includes(q.status))
              return (
                <div key={name}>
                  <div className="between">
                    {name}
                    <span className="subtle">{rows.length}</span>
                  </div>
                  {rows.map((q) => (
                    <button className="panel" key={q.id} onClick={() => openTeamTask(q)}>
                      <Status value={q.status} />
                      <strong>{q.title}</strong>
                      <div className="between subtle">
                        <span>{q.due?.slice(5) || '未指定'}</span>
                        <Avatar id={q.executor} size={22} />
                      </div>
                    </button>
                  ))}
                </div>
              )
            })}
          </div>
        ) : (
          <div className="wk-table">
            <div className="wk-trow subtle">
              <span>任务名称</span>
              <span>状态</span>
              <span>执行者</span>
              <span>负责人</span>
              <span>截止日期</span>
            </div>
            {visible.map((q) => (
              <button className="wk-trow" key={q.id} onClick={() => openTeamTask(q)}>
                <span title={q.title} className="truncate">
                  {q.secret && <LockKeyhole size={13} />}{' '}
                  {q.parentId && <small className="wk-tag">子任务</small>} {q.title}
                  <small className="wk-row-meta truncate">
                    {q.status === '执行中'
                      ? q.nodes.filter((n) => n.done).length +
                        ' / ' +
                        q.nodes.length +
                        ' 项已完成' +
                        (q.nodes.some((n) => !n.done && (n.childId || n.assignment || n.block))
                          ? ' · 部分等待'
                          : '')
                      : issueFor(q)}
                  </small>
                </span>
                <Status value={q.status} attention={needsAttention(q)} />
                <span className="row">
                  <Avatar id={q.executor} size={22} />
                  <span className="truncate">{person(t, q.executor).name}</span>
                </span>
                <span className="truncate">{person(t, q.owner).name}</span>
                <span className="subtle">{q.due || '未指定'}</span>
              </button>
            ))}
          </div>
        )}
      </div>
    </Page>
  )
}
function Attention() {
  const { t, user } = useApp()
  const [tab, set] = useState('全部'),
    [transfer, edit] = useState(null),
    [next, pick] = useState('')
  const all = attentionItems(t.tasks.filter((q) => canSeeTask(q) && !q.archived))
  const tasks = all
    .filter((q) =>
      tab === '稍后提醒'
        ? q.snooze > Date.now() && (q.attentionUser || q.owner) === user.id
        : tab === '已处理'
          ? q.events.some(
              (e) => e.actor === user.id && /批准|驳回|拒绝|验收通过|转派|复核通过/.test(e.text),
            ) && !needsAttention(q)
          : needsAttention(q) && (tab === '全部' || q.status === tab),
    )
    .sort((a, b) => Number(b.priority === '高') - Number(a.priority === '高') || a.due.localeCompare(b.due))
  const grants = pendingGrants()
  return (
    <Page
      title="待我处理"
      desc={
        '共 ' +
        (all.filter(needsAttention).length + grants.length) +
        ' 项需要你处理，已按优先级和截止日期排列。'
      }
    >
      <TaskTabs />
      <Tabs
        value={tab}
        onChange={set}
        items={['全部', ...new Set(all.filter(needsAttention).map((q) => q.status)), '稍后提醒', '已处理']}
      />
      {grants.length > 0 && ['全部', '待审批'].includes(tab) && (
        <div className="between notice">
          <span>{grants.length} 项资源授权申请等待你审批。</span>
          <Btn size="sm" onClick={() => go('permissions')}>
            核对授权范围
          </Btn>
        </div>
      )}
      {tasks.length ? (
        tasks.map((q) => (
          <div className="list-row wk-item" key={attentionId(q)}>
            <Avatar id={q.executor} size={36} />
            <div className="stack grow">
              <div className="row wrap">
                <button className="wk-title" onClick={() => openTeamTask(q)}>
                  {q.title}
                </button>
                <Status value={q.status} />
                {q.priority === '高' && <span className="small wk-error">高优先级</span>}
              </div>
              <p>{issueFor(q)}</p>
              <p className="subtle">
                {t.name} / {person(t, q.executor).name} · {person(t, q.owner).name}负责 ·{' '}
                {q.due ? q.due + ' 截止' : '无截止日期'}{' '}
                {q.snooze > Date.now() ? ' · ' + now(new Date(q.snooze)) + ' 提醒' : ''}
              </p>
            </div>
            <div className="row">
              {tab !== '已处理' && (
                <>
                  <IconBtn
                    label={tab === '稍后提醒' ? '恢复提醒' : '1 小时后提醒'}
                    icon={Clock3}
                    onClick={() =>
                      commit(() => {
                        remind(q, tab === '稍后提醒' ? 0 : Date.now() + 3600000)
                      }, '更新待办提醒')
                    }
                  />
                  {(!q.remoteId || (q.status === '待审批' && q.approval?.kind === 'GENERAL_APPROVAL')) && (
                    <IconBtn
                      label="转派事项"
                      icon={UserRoundCog}
                      onClick={() => {
                        edit(q)
                        pick('')
                      }}
                    />
                  )}
                </>
              )}
              <Btn
                onClick={() => openTeamTask(q, ['待验收', '待复核'].includes(q.status) ? 'verify' : 'graph')}
              >
                {tab === '已处理'
                  ? '查看详情'
                  : q.status.startsWith('待')
                    ? '去' + q.status.slice(1)
                    : '处理'}
              </Btn>
            </div>
          </div>
        ))
      ) : (
        <Empty title="当前没有待处理事项" icon={BellRing} />
      )}
      {transfer && (
        <Dialog
          title="转派事项"
          onClose={() => edit(null)}
          footer={
            <Btn
              variant="primary"
              disabled={!next}
              onClick={() => {
                commit(() => {
                  if (transfer.remoteId) {
                    queueTask(selectRequest(transfer), 'transfer', { todo: transfer.approval, owner: next })
                    return
                  }
                  transfer.attentionUser = next
                  transfer.snooze = 0
                  event(transfer, '转派至' + person(t, next).name)
                }, '转派待办事项')
                edit(null)
              }}
            >
              确认转派
            </Btn>
          }
        >
          <div className="stack">
            <p>{transfer.title}</p>
            <Field label="本次事项处理人">
              <select value={next} onChange={(e) => pick(e.target.value)}>
                <option value="">选择成员</option>
                {options(
                  members(t).filter(
                    (m) =>
                      m.id !== user.id &&
                      (!transfer.secret || transfer.allowed?.includes(m.id)) &&
                      (!transfer.remoteId || person(t, transfer.executor).members?.includes(m.id)),
                  ),
                )}
              </select>
            </Field>
            <div className="notice">只转交本次待办。任务负责人保持不变，接手人不继承个人权限。</div>
          </div>
        </Dialog>
      )}
    </Page>
  )
}
function Goals() {
  const { t, viewer, admin, user } = useApp()
  const [draft, set] = useState(null)
  const group = t.goals
  const related = (f, list, label) => (
    <Field label={label}>
      <div className="stack wk-checks">
        {list.map((x) => (
          <label className="row" key={x.id}>
            <input
              type="checkbox"
              checked={draft[f].includes(x.id)}
              onChange={(e) =>
                set({
                  ...draft,
                  [f]: e.target.checked ? [...draft[f], x.id] : draft[f].filter((id) => id !== x.id),
                })
              }
            />
            {x.title}
          </label>
        ))}
        {!list.length && <span className="subtle">暂无可选记录</span>}
      </div>
    </Field>
  )
  return (
    <Page
      title="目标与职责"
      actions={
        <>
          <Btn onClick={() => go('tasks')}>协作任务</Btn>
          {!viewer && (
            <Btn
              variant="primary"
              icon={Plus}
              onClick={() =>
                set({
                  title: '',
                  kind: '有限目标',
                  taskIds: [],
                  routineIds: [],
                  metric: '',
                  source: '任务记录',
                  status: '进行中',
                })
              }
            >
              新建目标
            </Btn>
          )}
        </>
      }
    >
      <div className="stack">
        {!group.length && <Empty title="还没有目标或长期职责" />}
        {group.map((g) => {
          const qs = t.tasks.filter((q) => g.taskIds.includes(q.id) && canSeeTask(q)),
            rs = t.routines.filter((r) => g.routineIds.includes(r.id))
          return (
            <div key={g.id} className="panel stack pad">
              <div className="between wrap">
                <div>
                  <p className="subtle">
                    {g.kind} · {g.due || '长期'} · {g.status}
                    {standalone && g.owner && <> · 负责人 {person(t,g.owner).name} · v{g.libraryRevision}</>}
                  </p>
                  <h2>{g.title}</h2>
                </div>
                {!viewer && (!standalone || admin || !g.owner || g.owner === user.id) && <Btn onClick={() => set({ ...g })}>管理目标</Btn>}
              </div>
              <div className="between wrap">
                <div>
                  {g.metric}
                  <p className="subtle">{g.source}</p>
                </div>
                <strong>
                  {qs.filter((q) => q.status === '已完成').length} / {qs.length} 项已验收
                </strong>
              </div>
              <div>
                {qs.map((q) => (
                  <button key={q.id} className="between wk-goal" onClick={() => openTeamTask(q)}>
                    <span>{q.title}</span>
                    <Status value={q.status} />
                  </button>
                ))}
                {rs.map((r) => (
                  <button key={r.id} className="between wk-goal" onClick={() => go('routine', r.id)}>
                    自动化 · {r.title}
                    <ChevronRight size={16} />
                  </button>
                ))}
              </div>
            </div>
          )
        })}
      </div>
      {draft && (
        <Dialog
          title="管理目标与职责"
          onClose={() => set(null)}
          footer={
            <Btn
              variant="primary"
              disabled={
                !draft.title.trim() || !draft.metric.trim() || (!draft.due && draft.kind === '有限目标')
              }
              onClick={() => {
                commit(() => {
                  draft.id
                    ? Object.assign(
                        group.find((x) => x.id === draft.id),
                        draft,
                      )
                    : group.unshift({ ...draft, id: uid() })
                }, '保存目标与职责')
                set(null)
              }}
            >
              保存
            </Btn>
          }
        >
          <div className="stack">
            <Field label="目标名称">
              <input value={draft.title} onChange={(e) => set({ ...draft, title: e.target.value })} />
            </Field>
            <div className="grid2">
              <Field label="类别">
                <select value={draft.kind} onChange={(e) => set({ ...draft, kind: e.target.value, due: '' })}>
                  {options(['有限目标', '长期职责'])}
                </select>
              </Field>
              <Field label="状态">
                <select value={draft.status} onChange={(e) => set({ ...draft, status: e.target.value })}>
                  {options(['进行中', '已暂停', '已结束'])}
                </select>
              </Field>
            </div>
            {draft.kind === '有限目标' && (
              <Field label="期限">
                <input
                  type="date"
                  value={draft.due || ''}
                  onChange={(e) => set({ ...draft, due: e.target.value })}
                />
              </Field>
            )}
            <Field label="衡量方式与目标值">
              <input value={draft.metric} onChange={(e) => set({ ...draft, metric: e.target.value })} />
            </Field>
            <Field label="数据来源与观察窗口">
              <input value={draft.source} onChange={(e) => set({ ...draft, source: e.target.value })} />
            </Field>
            {standalone && <p className="notice">工作空间成员可见，仅有权查看全部关联任务的成员可读取目标。自动化按各自权限打开。完成单期任务不会结束长期职责。</p>}
            {related('taskIds', t.tasks.filter(q => canSeeTask(q) && (!standalone || q.remoteId)), '关联任务')}
            {related('routineIds', t.routines.filter(r=>!standalone || r.remoteId), '关联自动化')}
          </div>
        </Dialog>
      )}
    </Page>
  )
}
export default function Work() {
  const { page, t, id } = useApp()
  if (page === 'tasks') return <Tasks />
  if (page === 'attention') return <Attention />
  if (page === 'goals') return <Goals />
  if (page === 'artifacts') return <Artifacts />
  const artifact = page === 'artifact' ? t.artifacts.find((a) => a.id === id) : null
  const q = t.tasks.find((x) => x.id === (artifact?.taskId || id) && canSeeTask(x))
  if (!q || (page === 'artifact' && !artifact))
    return (
      <Page title="无法访问">
        <Empty title="记录不存在或当前身份无权查看" icon={LockKeyhole}>
          <Btn onClick={() => go('tasks')}>返回协作任务</Btn>
        </Empty>
      </Page>
    )
  return artifact ? <RecordView q={q} a={artifact} /> : <TaskDetail q={q} />
}
