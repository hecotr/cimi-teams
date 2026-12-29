import React, { useState } from 'react'
import { ArrowRight, FlaskConical, RotateCcw, Play, Check, ChevronDown, History } from 'lucide-react'
import { useApp, commit, openTeamTask, canSeeTask, person, uid, toast, now, ask, openModal } from './store'
import { Btn, Field, Status } from './ui'

const checks = {
  自测提醒: [
    '交付前检查键盘操作',
    '交给测试人员前，用 Tab 聚焦操作按钮，用 Enter 或空格切换状态。',
    '鼠标点击正常，键盘无法聚焦',
    '键盘和鼠标均可使用',
    '仅修改后端接口',
  ],
  非强制提示: [
    '提交前核对引用',
    '提交前补充证据的来源和版本。',
    '报告缺少来源',
    '资料已含来源',
    '只讨论标题',
  ],
  报告展示: [
    '报告首页先给结论',
    '首页优先展示结论和行动建议，明细放在附录。',
    '首页仅有原始表格',
    '已有结论摘要',
    '不是报告',
  ],
}
function SampleDiff({ type }) {
  const samples = checks[type].slice(2)
  return (
    <div className="v5-diff">
      <div>
        <span>隔离样例</span>
        <span>原版</span>
        <span>候选版</span>
      </div>
      {samples.map((label, i) => (
        <div key={label}>
          <span>{label}</span>
          <span>{['无提示', '通过', '跳过'][i]}</span>
          <b>{['补充提醒', '通过', '跳过'][i]}</b>
        </div>
      ))}
      <p>预设样例仅验证提醒出现的位置。未运行真实工具或模型，实际收益需在新任务中观察。</p>
    </div>
  )
}

export function ImprovementTrials() {
  const { t, admin, viewer, user, id, sub } = useApp()
  const targets = [
    ...t.rooms.filter((r) => r.members.includes(user.id) || r.owner === user.id),
    ...t.bots.filter((b) => b.scope !== 'private' || b.createdBy === user.id),
  ].filter((x) => x.status === '已启用')
  const origin =
    id === 'trial' &&
    t.tasks.find(
      (q) =>
        q.id === sub &&
        !q.secret &&
        canSeeTask(q) &&
        q.improvementFeedback &&
        targets.some((x) => x.id === q.executor),
    )
  const kind = /报告|结论|排版/.test(origin?.improvementFeedback?.text)
    ? '报告展示'
    : /来源|证据|引用/.test(origin?.improvementFeedback?.text)
      ? '非强制提示'
      : '自测提醒'
  const [target, setTarget] = useState(
    origin?.executor || targets.find((x) => x.id === 'sprint')?.id || targets[0]?.id,
  )
  const [scope, setScope] = useState(kind),
    [note, setNote] = useState(checks[kind][1])
  const [filter, search] = useState(''),
    [count, limit] = useState(3),
    [tested, stage] = useState(false)
  const [open, expand] = useState(!!origin)
  const owner = targets.find((x) => x.id === target)
  const records = (t.improvements || []).filter((r) => targets.some((x) => x.id === r.target))
  const pre =
    owner?.allowTrial &&
    owner.trialScope?.includes(scope) &&
    count <= Number(owner.trialLimit) &&
    +owner.trialBudget >= 0 &&
    note === checks[scope][1]
  const manage = !viewer && (admin || owner?.owner === user.id || owner?.createdBy === user.id)
  const valid =
    note.trim() &&
    Number.isInteger(+count) &&
    +count > 0 &&
    +count <= 10 &&
    !/(绕过|跳过|允许访问|删除|推送|批准|凭据|免审|自动发布)/.test(note)
  function begin() {
    if (!manage || !tested || !valid || !owner) return
    if (records.some((x) => x.target === target && ['已采用', '试用中', '待总结'].includes(x.status)))
      return toast('该对象已有生效或待总结的改进，请先处理上一项。')
    const next = {
      id: uid(),
      title: checks[scope][0],
      text: note.trim(),
      target,
      filter: filter.trim(),
      status: '试用中',
      scope,
      limit: +count,
      expires: Date.now() + 7 * 86400000,
      uses: [],
      version: '1.' + (records.length + 1),
      time: now(),
      by: user.id,
      pre,
      feedback: {},
      sourceTask: origin?.executor === target ? origin.id : null,
      evaluated: true,
    }
    const start = () => {
      commit(() => (t.improvements ??= []).unshift(next), '启用限量提醒 · ' + next.title)
      expand(false)
      stage(false)
      toast('试用已开始，现有任务保持原安排')
    }
    if (pre) start()
    else
      ask(
        '确认限量试用？',
        owner.name +
          ' · 接下来最多 ' +
          count +
          ' 个符合条件的新任务，最长 7 天。仅增加提示，不追加费用，不改变原有检查及授权。',
        start,
        '开始试用',
      )
  }
  if (!owner) return null
  return (
    <section className="pilot-box stack">
      <div className="between wrap">
        <div>
          <h3>新任务试用</h3>
          <p className="subtle">先比较样例，再让少量新任务使用提醒。已有任务保持原版本。</p>
        </div>
        <Btn icon={open ? ChevronDown : FlaskConical} onClick={() => expand(!open)}>
          {open ? '收起' : '试用一项改进'}
        </Btn>
      </div>
      {open && (
        <div className="stack" onChange={() => stage(false)}>
          {origin && (
            <div className="notice">
              <strong>反馈来源 · {origin.title}</strong>
              <p>{origin.improvementFeedback.text}</p>
              <small>下方是可修改的示例建议。原消息仅供核对，不会写入团队提醒。</small>
            </div>
          )}
          <div className="grid2">
            <Field label="试用对象">
              <select value={target} onChange={(e) => setTarget(e.target.value)}>
                {targets.map((x) => (
                  <option value={x.id} key={x.id}>
                    {x.name}
                  </option>
                ))}
              </select>
            </Field>
            <Field label="改进类型">
              <select
                value={scope}
                onChange={(e) => {
                  setScope(e.target.value)
                  setNote(checks[e.target.value][1])
                }}
              >
                {Object.keys(checks).map((x) => (
                  <option key={x}>{x}</option>
                ))}
              </select>
            </Field>
          </div>
          <Field label="新增提示">
            <input value={note} onChange={(e) => setNote(e.target.value)} />
          </Field>
          <div className="grid2">
            <Field label="任务标题包含">
              <input
                placeholder="留空表示全部新任务"
                value={filter}
                onChange={(e) => search(e.target.value)}
              />
            </Field>
            <Field label="试用数量 · 最长 7 天">
              <input type="number" min="1" max="10" value={count} onChange={(e) => limit(e.target.value)} />
            </Field>
          </div>
          <small>
            {pre ? '已在团队预授权范围内。' : '试用需要负责人确认。'} 额外费用 0 点，仅展示提醒。
            {!valid && '请确认提示文字及数量（1–10），不得包含授权或敏感操作。'}
          </small>
          {tested && <SampleDiff type={scope} />}
          <div className="row">
            <Btn icon={FlaskConical} disabled={!valid} onClick={() => stage(true)}>
              隔离对比
            </Btn>
            <Btn disabled={!manage || !tested || !valid} variant="primary" onClick={begin}>
              {pre ? '按预授权试用' : '确认试用'}
            </Btn>
          </div>
        </div>
      )}
      {records.map((row) => {
        const end = row.status === '试用中' && row.expires < Date.now() ? '待总结' : row.status
        const can =
          !viewer &&
          (admin || [person(t, row.target).owner, person(t, row.target).createdBy].includes(user.id))
        const source = t.tasks.find((q) => q.id === row.sourceTask && !q.secret && canSeeTask(q))
        const active = ['试用中', '待总结'].includes(end),
          samples = row.uses.map((id) => t.tasks.find((q) => q.id === id)).filter((q) => q && canSeeTask(q))
        const scored = samples.map((q) => row.feedback[q.id]).filter(Boolean)
        function update(status) {
          ask(
            status === '已采用' ? '正式采用此版本？' : '恢复原做法？',
            '仅影响后续新任务。保留已开始任务、历史结果及原有权限。',
            () =>
              commit(
                () => {
                  row.status = status
                  row.decision = now()
                  row.decidedBy = user.id
                },
                row.title + ' · ' + status,
              ),
            '确认',
          )
        }
        return (
          <div className="pilot-record stack" key={row.id}>
            <div className="between wrap">
              <strong>
                {row.title} · v{row.version}
              </strong>
              <Status value={end} />
            </div>
            <div>{row.text}</div>
            <small className="muted">
              {person(t, row.target).name} · {row.filter || '全部新任务'} · {row.time} ·{' '}
              {row.pre ? '预授权' : '手动确认'} ·{' '}
              {active
                ? '已试用 ' + row.uses.length + ' / ' + row.limit + ' 项'
                : '命中 ' + row.uses.length + ' 项'}
            </small>
            {source && (
              <button className="link" onClick={() => openTeamTask(source, 'manage')}>
                反馈来源 · {source.title}
              </button>
            )}
            {samples.map((q) => (
              <div className="between wrap" key={q.id}>
                <button className="link" onClick={() => openTeamTask(q, 'overview')}>
                  {q.title} <ArrowRight size={14} />
                </button>
                <select
                  style={{ width: 135 }}
                  aria-label={'记录效果 ' + q.title}
                  disabled={!can}
                  value={row.feedback[q.id] || ''}
                  onChange={(e) => commit(() => (row.feedback[q.id] = e.target.value), '记录试用效果')}
                >
                  <option value="">未评价</option>
                  <option>提前发现问题</option>
                  <option>没有影响</option>
                  <option>误报</option>
                </select>
              </div>
            ))}
            <p className="subtle">
              已评价 {scored.length} 项 · 提前发现 {scored.filter((x) => x === '提前发现问题').length} 项 ·
              误报 {scored.filter((x) => x === '误报').length} 项。{scored.length < 3 ? '样本不足。' : ''}
              {end === '待总结' ? '试用到期，新任务已恢复原版。' : ''}
            </p>
            {can && (
              <div className="row wrap">
                {end === '试用中' && (
                  <Btn onClick={() => openModal('task', { executor: row.target, title: row.filter })}>
                    创建试用任务
                  </Btn>
                )}
                {active && (
                  <Btn icon={Check} disabled={!samples.length} onClick={() => update('已采用')}>
                    正式采用
                  </Btn>
                )}
                {(active || end === '已采用') && (
                  <Btn icon={RotateCcw} onClick={() => update('已停止')}>
                    恢复原做法
                  </Btn>
                )}
              </div>
            )}
          </div>
        )
      })}
    </section>
  )
}
