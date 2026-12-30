import React, { useEffect, useState } from 'react'
import { ChevronRight, FlaskConical, Plus, RotateCcw } from 'lucide-react'
import { api } from './api'
import { useApp, go } from '../store'
import { Btn, Field, Empty, Page, Search, Status } from '../ui'
import {
  GovernanceScope,
  useReads,
  Reading,
  WriteDialog,
  Details,
  matches,
  clock,
  number,
} from './Governance'
import { ExecutionDetail } from './RuntimeActivity'

const states = {
  PENDING: '待复核',
  APPROVED: '已批准',
  REJECTED: '已拒绝',
  TRIAL: '试用中',
  FINISHED: '试用结束',
  ADOPTED: '已采用',
  WITHDRAWN: '已撤回',
}
const verdicts = {
  MISSING_TEXT: '缺少必需文本',
  FORBIDDEN_TEXT: '包含禁用文本',
  SLOW: '执行耗时超限',
  UNKNOWN: '时长未记录',
  PASS: '通过',
}
const actions = {
  APPROVE: '批准检查规则',
  REJECT: '拒绝提案',
  START: '开始限量试用',
  ADOPT: '采用为评测基准',
  WITHDRAW: '撤回改进',
}
const blank = { required: '', forbidden: '', maxActiveMs: '' }
const integer = (n, max) => /^[1-9][0-9]*$/.test(n) && Number(n) <= max
const normalize = (rule) => ({
  required: rule.required?.trim() || '',
  forbidden: rule.forbidden?.trim() || '',
  maxActiveMs: rule.maxActiveMs ? Number(rule.maxActiveMs) : null,
})
const valid = (rule) =>
  (rule.required || rule.forbidden || rule.maxActiveMs) &&
  (rule.maxActiveMs === null || (Number.isSafeInteger(rule.maxActiveMs) && rule.maxActiveMs > 0))
const explain = (rule) =>
  [
    rule.required && '包含「' + rule.required + '」',
    rule.forbidden && '排除「' + rule.forbidden + '」',
    rule.maxActiveMs && '活跃执行不超过 ' + number(rule.maxActiveMs) + ' ms',
  ]
    .filter(Boolean)
    .join(' · ')

function RuleFields({ label, rule, change }) {
  const input = (key) => ({
    value: rule[key] ?? '',
    onChange: (e) => change({ ...rule, [key]: e.target.value }),
  })
  return (
    <div className="stack">
      <strong>{label}</strong>
      <Field label={label + '必需文本'}>
        <input maxLength={128} {...input('required')} />
      </Field>
      <Field label={label + '禁用文本'}>
        <input maxLength={128} {...input('forbidden')} />
      </Field>
      <Field label={label + '耗时上限（毫秒）'}>
        <input inputMode="numeric" {...input('maxActiveMs')} />
      </Field>
    </div>
  )
}

function NewEvaluation({ base, board, previous, close, done }) {
  const state = useReads(base + '/activations?status=SUCCEEDED&limit=200')
  const [key] = useState(() => crypto.randomUUID())
  const [title, name] = useState(previous?.title || '')
  const [reason, describe] = useState(previous?.reason || '')
  const [ids, select] = useState(previous?.activationIds || [])
  const [baseline, updateBase] = useState(previous?.baseline || board.defaultRule || blank)
  const [candidate, updateCandidate] = useState(previous?.candidate || blank)
  const definition = {
    title: title.trim(),
    reason: reason.trim(),
    activationIds: ids,
    baseline: normalize(baseline),
    candidate: normalize(candidate),
  }
  const same = JSON.stringify(definition.baseline) === JSON.stringify(definition.candidate)
  const allowed =
    definition.title &&
    definition.reason &&
    ids.length &&
    valid(definition.baseline) &&
    valid(definition.candidate) &&
    !same
  const options = (state.data?.[0] || []).filter((x) => x.finalMessageId)
  async function save() {
    const result = await api(base + '/evaluations', {
      method: 'POST',
      headers: { 'Idempotency-Key': key },
      body: definition,
    })
    done(result.record.id)
  }
  return (
    <WriteDialog
      title={previous ? '隔离重跑' : '新建评测'}
      submit="运行检查并保存"
      close={close}
      save={save}
      disabled={!allowed || !state.data}
    >
      <p className="subtle">选择同一批正式回复进行只读检查。不会再次派工、发送消息或调用模型。</p>
      <Field label="评测名称">
        <input data-focus maxLength={96} value={title} onChange={(e) => name(e.target.value)} />
      </Field>
      <Field label="改进依据">
        <textarea
          maxLength={512}
          value={reason}
          onChange={(e) => describe(e.target.value)}
          placeholder="哪个问题需要核对，预期有什么变化？"
        />
      </Field>
      <strong>评测案例 · {ids.length} / 10</strong>
      {!state.data ? (
        <Reading state={state} />
      ) : !options.length ? (
        <Empty title="还没有可回放的正式回复" />
      ) : (
        <div className="stack" style={{ maxHeight: 170, overflowY: 'auto' }}>
          {options.map((x) => (
            <label key={x.id} className="row">
              <input
                type="checkbox"
                value={x.id}
                checked={ids.includes(x.id)}
                disabled={!ids.includes(x.id) && ids.length >= 10}
                onChange={(e) => select(e.target.checked ? [...ids, x.id] : ids.filter((id) => id !== x.id))}
              />
              <span>
                {clock(x.claimedAt)} · {x.id.slice(0, 8)} · {number(x.activeExecMs)} ms
              </span>
            </label>
          ))}
        </div>
      )}
      <p className="subtle">每组至少填写一项，文本按原文匹配。仅展示最近 200 条成功执行。</p>
      <div className="grid2">
        <RuleFields label="对照规则" rule={baseline} change={updateBase} />
        <RuleFields label="候选规则" rule={candidate} change={updateCandidate} />
      </div>
      {same && valid(definition.baseline) && <p role="alert">请为候选规则设置不同的检查条件。</p>}
    </WriteDialog>
  )
}

function Change({ path, action, record, done, close }) {
  const [note, set] = useState('')
  const [count, limit] = useState('3')
  const [amount, duration] = useState('24')
  const [unit, setUnit] = useState('hours')
  const reviewing = ['REJECT', 'APPROVE'].includes(action)
  const trial = action === 'START'
  const disabled =
    (reviewing && !note.trim()) ||
    (trial && (!integer(count, 10) || !integer(amount, unit === 'hours' ? 168 : 10080)))
  async function save() {
    await api(path + '/actions', {
      method: 'POST',
      body: {
        action,
        version: record.version,
        note: reviewing ? note.trim() : null,
        count: trial ? Number(count) : null,
        ...(trial && { [unit]: Number(amount) }),
      },
    })
    done()
  }
  return (
    <WriteDialog
      title={actions[action]}
      close={close}
      save={save}
      submit="确认"
      disabled={disabled}
      danger={['REJECT', 'WITHDRAW'].includes(action)}
    >
      <strong>
        {record.title} · v{record.version}
      </strong>
      {reviewing && (
        <Field label="复核意见">
          <textarea data-focus value={note} onChange={(e) => set(e.target.value)} maxLength={512} />
        </Field>
      )}
      {trial && (
        <>
          <Field label="试用次数" hint="仅检查随后完成的 1 至 10 次新讨论执行。">
            <input inputMode="numeric" value={count} onChange={(e) => limit(e.target.value)} />
          </Field>
          <div className="grid2">
            <Field label="有效时长">
              <input inputMode="numeric" value={amount} onChange={(e) => duration(e.target.value)} />
            </Field>
            <Field label="时长单位">
              <select value={unit} onChange={(e) => setUnit(e.target.value)}>
                <option value="hours">小时</option>
                <option value="minutes">分钟</option>
              </select>
            </Field>
          </div>
          <p className="subtle">1 分钟至 7 天。达到次数或时长上限即结束，不影响已有任务和 Bot 配置。</p>
        </>
      )}
      {action === 'ADOPT' && (
        <p>将候选检查规则设为本团队后续新评测的默认基准。现有评测、Bot 及正式任务保持不变。</p>
      )}
      {action === 'WITHDRAW' && (
        <p>停止后续试用。如果这是当前基准，将恢复先前可用的基准。保留历史回放和复核记录。</p>
      )}
    </WriteDialog>
  )
}

function Comparison({ title, items, scope }) {
  const [selected, inspect] = useState()
  return (
    <div className="stack">
      <h3>
        {title} · {items.length} 条
      </h3>
      {!items.length && <p className="subtle">还没有符合条件的新讨论回执。</p>}
      {items.map((item) => (
        <section className="stack rs-diff" key={item.activationId}>
          <div className="between wrap">
            <strong>执行 {item.activationId.slice(0, 8)}</strong>
            <Btn size="sm" onClick={() => inspect(item.activationId)}>
              运行轨迹
            </Btn>
          </div>
          <p style={{ whiteSpace: 'pre-wrap', overflowWrap: 'anywhere' }}>{item.output}</p>
          <div className="grid2">
            <span>对照规则 · {verdicts[item.baseline]}</span>
            <span>候选规则 · {verdicts[item.candidate]}</span>
          </div>
          <span className="subtle">
            原执行 {number(item.activeMs)} ms · 输入 {number(item.inputTokens)} Token · 输出{' '}
            {number(item.outputTokens)} Token
          </span>
          <span className="subtle" style={{ overflowWrap: 'anywhere' }}>
            回复编号 {item.messageId}
          </span>
        </section>
      ))}
      {selected && (
        <ExecutionDetail id={selected} t={scope.t} teamName={scope.team.name} close={() => inspect(null)} />
      )}
    </div>
  )
}

function EvaluationDetail({ scope, board, id, back, refresh, rerun, evolution }) {
  const path = scope.base + '/evaluations/' + id
  const state = useReads(path)
  const [action, choose] = useState()
  const recordNow = state.data?.[0]?.record
  useEffect(() => {
    if (action || recordNow?.status !== 'TRIAL') return
    const end = Date.parse(recordNow.trialEnd + '+08:00')
    const timer = setTimeout(state.refresh, Math.max(1500, end - Date.now() + 500))
    return () => clearTimeout(timer)
  }, [action, recordNow, state.refresh])
  const done = () => {
    choose(null)
    refresh()
  }
  if (!state.data)
    return (
      <>
        <Btn onClick={back}>返回记录</Btn>
        <Reading state={state} />
      </>
    )
  const [{ record, definition, original, trial }] = state.data
  const { status } = record
  const author = record.author === scope.me.id
  const manageable = board.owner && board.writable
  return (
    <div className="stack runtime-detail">
      <div className="between wrap">
        <Btn variant="ghost" onClick={back}>
          返回记录
        </Btn>
        <div className="row wrap">
          <Btn onClick={() => go(evolution ? 'eval' : 'evolution', id, scope.team.id)}>
            {evolution ? '查看评测' : '查看改进提案'}
          </Btn>
          {board.writable && (
            <Btn icon={RotateCcw} onClick={() => rerun(definition)}>
              隔离重跑
            </Btn>
          )}
        </div>
      </div>
      <div className="row wrap">
        <h2>{record.title}</h2>
        <Status value={states[status]} />
      </div>
      <p className="subtle">
        只读回放 · {clock(record.created)} · 规则检查与人工复核 · 记录版本 {record.version}
      </p>
      <p>{definition.reason}</p>
      <div className="grid2">
        <div className="rs-diff">
          <strong>对照规则</strong>
          <p>{explain(definition.baseline)}</p>
        </div>
        <div className="rs-diff rs-new">
          <strong>候选规则</strong>
          <p>{explain(definition.candidate)}</p>
        </div>
      </div>
      <p className="notice">
        两套规则使用同一批已获授权的真实执行回执。未调用新模型，无法据此判断模型质量或实际费用。
      </p>
      <Comparison scope={scope} title="原始样本" items={original} />
      {record.trialCount && <Comparison scope={scope} title="试用样本" items={trial} />}
      <Details
        values={{
          提案人: record.author,
          复核人: record.reviewer,
          复核意见: record.reviewNote,
          ...(record.trialCount && {
            试用范围: trial.length + ' / ' + record.trialCount + ' 次 · 截至 ' + clock(record.trialEnd),
          }),
          最近更新: clock(record.updated),
          评测编号: record.id,
        }}
      />
      {status === 'PENDING' && author && <p className="subtle">等待另一位有协作权限的成员独立复核。</p>}
      {board.adoptedId === id && (
        <p className="notice">当前团队评测基准。只用于新建评测，不改变模型或线上任务。</p>
      )}
      <div className="row wrap">
        {board.writable && status === 'PENDING' && !author && (
          <>
            <Btn onClick={() => choose('REJECT')}>拒绝提案</Btn>
            <Btn variant="primary" onClick={() => choose('APPROVE')}>
              批准检查规则
            </Btn>
          </>
        )}
        {manageable && status === 'APPROVED' && (
          <Btn variant="primary" onClick={() => choose('START')}>
            开始限量试用
          </Btn>
        )}
        {manageable && status === 'FINISHED' && trial.length > 0 && (
          <Btn variant="primary" onClick={() => choose('ADOPT')}>
            采用为评测基准
          </Btn>
        )}
        {(manageable || (board.writable && author && status === 'PENDING')) &&
          !['WITHDRAWN', 'REJECTED'].includes(status) && (
            <Btn onClick={() => choose('WITHDRAW')}>撤回改进</Btn>
          )}
      </div>
      {action && (
        <Change record={record} path={path} action={action} close={() => choose(null)} done={done} />
      )}
    </div>
  )
}

function Records({ scope, evolution }) {
  const { page, id, sub } = useApp()
  const state = useReads(scope.base + '/evaluations')
  const [query, search] = useState('')
  const [draft, edit] = useState()
  if (!state.data) return <Reading state={state} />
  const [board] = state.data
  const selected = sub === scope.team.id && id
  const rows = board.records.filter((r) => matches(query, r.title, r.id, states[r.status], r.reviewNote))
  const open = (key) => go(page, key, scope.team.id)
  return (
    <>
      {selected ? (
        <EvaluationDetail
          key={selected}
          scope={scope}
          board={board}
          id={selected}
          back={() => go(page)}
          refresh={state.refresh}
          rerun={edit}
          evolution={evolution}
        />
      ) : (
        <>
          <div className="between wrap rs-tools">
            <Search value={query} onChange={search} placeholder="搜索结果或对象" />
            {board.writable && (
              <Btn icon={Plus} variant="primary" onClick={() => edit({})}>
                {evolution ? '提出改进' : '新建评测'}
              </Btn>
            )}
          </div>
          <p className="subtle">
            本团队最近 200 项检查规则评测。限量试用只比对新讨论的正式回复，不派发任务或修改 Bot。
          </p>
          {board.defaultRule && <p className="notice">当前评测基准 · {explain(board.defaultRule)}</p>}
          <div className="rs-list">
            {rows.map((r) => (
              <button key={r.id} className="rs-row rs-proposal" onClick={() => open(r.id)}>
                <span className="rs-title row">
                  <span className="rs-sigil">
                    <FlaskConical size={18} />
                  </span>
                  <span className="grow">
                    <strong className="truncate">{r.title}</strong>
                    <span className="subtle truncate">
                      {r.id === board.adoptedId ? '当前评测基准' : '检查规则'} · v{r.version}
                    </span>
                  </span>
                </span>
                <span className="rs-last subtle">{clock(r.updated)}</span>
                <Status value={states[r.status]} />
                <ChevronRight size={16} />
              </button>
            ))}
            {!rows.length && (
              <Empty
                icon={FlaskConical}
                title={query ? '没有匹配的记录' : evolution ? '暂无改进提案' : '暂无评测记录'}
                description="可选择真实的执行回执，检查原规则和候选规则在同一批样本上的表现。"
              />
            )}
          </div>
        </>
      )}
      {draft && (
        <NewEvaluation
          base={scope.base}
          board={board}
          previous={draft}
          close={() => edit(null)}
          done={(key) => {
            edit(null)
            state.refresh()
            open(key)
          }}
        />
      )}
    </>
  )
}

export function EvaluationLab({ children }) {
  const { page, sub, t } = useApp()
  const evolution = page === 'evolution'
  return (
    <Page title={evolution ? '持续进化' : '评测与回放'}>
      {children}
      <GovernanceScope key={t.id} initialTeam={sub} onTeamChange={() => go(page)}>
        {(scope) => <Records scope={scope} evolution={evolution} />}
      </GovernanceScope>
    </Page>
  )
}
