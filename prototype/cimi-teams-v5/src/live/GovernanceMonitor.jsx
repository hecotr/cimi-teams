import React, { useState } from 'react'
import { CircleHelp, Pencil } from 'lucide-react'
import { Btn, Dialog, Empty, Field, Search, Status, Tabs } from '../ui'
import { openTeamTask, canSeeTask } from '../store'
import { api } from './api'
import { Performance } from './GovernanceMetrics'
import { RuntimeActivity } from './RuntimeActivity'
import {
  GovernanceScope,
  Reading,
  useReads,
  Details,
  WriteDialog,
  number,
  matches,
  clock,
} from './Governance'
import { WorkspaceDispatch } from './WorkspaceDispatch'
const validLimit = (value) => /^[1-9][0-9]*$/.test(value) && Number.isSafeInteger(Number(value))
const positive = (value) => (value ? Number(value) : null)
const statuses = {
  BACKLOG: '待开始',
  READY: '待开始',
  IN_PROGRESS: '执行中',
  IN_REVIEW: '待验收',
  PAUSED: '已暂停',
  BLOCKED: '已阻塞',
  COMPLETED: '已完成',
  CANCELLED: '已取消',
  ARCHIVED: '已归档',
  FAILED: '失败',
}
const guardRules = {
  CHAIN_DEPTH: '链路深度',
  ROUND_TRIP: '往返轮次',
  TASK_FENCE: '任务状态限制',
  CONCURRENCY: '并发限制',
}

function exhaustedBy(usage, tokens, turns, activeMs) {
  return [
    usage.totalTokens >= tokens && 'Token',
    turns && usage.turnCount >= turns && '调用次数',
    activeMs && usage.totalActiveExecMs >= activeMs && '活跃执行时长',
  ]
    .filter(Boolean)
    .join('、')
}

function BudgetEditor({ path, limit, usage, label, close, done }) {
  const [tokens, set] = useState(String(limit?.tokens ?? ''))
  const [turns, setTurns] = useState(String(limit?.execution?.turns ?? ''))
  const [active, setActive] = useState(String(limit?.execution?.activeExecMs ?? ''))
  const valid = validLimit(tokens) && [turns, active].every((value) => value === '' || validLimit(value))
  const changed =
    Number(tokens) !== limit?.tokens ||
    positive(turns) !== (limit?.execution?.turns ?? null) ||
    positive(active) !== (limit?.execution?.activeExecMs ?? null)
  const exceeded = exhaustedBy(usage, Number(tokens), positive(turns), positive(active))
  async function save() {
    await api(path, {
      method: 'PUT',
      body: {
        tokens: Number(tokens),
        expectedVersion: limit?.version ?? 0,
        execution: { turns: positive(turns), activeExecMs: positive(active) },
      },
    })
    done()
  }
  return (
    <WriteDialog title="调整预算" submit="保存预算" disabled={!valid || !changed} save={save} close={close}>
      <p>
        {label} · 已用 {number(usage.totalTokens)} Token · {number(usage.turnCount)} 次 ·{' '}
        {number(usage.totalActiveExecMs)} ms
      </p>
      <Field label="累计预算（Token）" hint="仅接受正整数，包含本范围已使用的额度。">
        <input data-focus inputMode="numeric" value={tokens} onChange={(e) => set(e.target.value)} />
      </Field>
      <Field label="累计调用次数上限">
        <input inputMode="numeric" value={turns} onChange={(e) => setTurns(e.target.value)} />
      </Field>
      <Field
        label="累计活跃时长上限（毫秒）"
        hint="次数和时长可留空表示不限。按已结算用量检查下次派发，不中断在途执行。"
      >
        <input inputMode="numeric" value={active} onChange={(e) => setActive(e.target.value)} />
      </Field>
      {valid && exceeded && (
        <p className="adm-risk" role="alert">
          保存后，{exceeded}预算已用尽，将停止此范围内的新派发。
        </p>
      )}
      {limit?.todoId && valid && !exceeded && <p>追加后将一并处理待办 {limit.todoId}。</p>}
    </WriteDialog>
  )
}

function QuotaEditor({ quota, done, close }) {
  const [global, setGlobal] = useState(String(quota.globalTokens ?? ''))
  const [fallback, setFallback] = useState(String(quota.defaultTeamTokens ?? ''))
  const valid = [global, fallback].every((value) => value === '' || validLimit(value))
  const changed =
    positive(global) !== (quota.globalTokens ?? null) ||
    positive(fallback) !== (quota.defaultTeamTokens ?? null)
  async function save() {
    await api('/admin/quota', {
      method: 'PUT',
      body: { globalTokens: positive(global), defaultTeamTokens: positive(fallback), version: quota.version },
    })
    done()
  }
  return (
    <WriteDialog
      title="平台额度"
      submit="保存平台额度"
      disabled={!valid || !changed}
      save={save}
      close={close}
    >
      <p>平台总额影响所有团队。团队默认额度只适用于未设置团队预算的团队。</p>
      <Field label="平台总额（Token）">
        <input inputMode="numeric" value={global} onChange={(e) => setGlobal(e.target.value)} />
      </Field>
      <Field label="团队默认额度（Token）" hint="输入正整数。留空会解除该项限制。">
        <input inputMode="numeric" value={fallback} onChange={(e) => setFallback(e.target.value)} />
      </Field>
    </WriteDialog>
  )
}

function Budget({ team, base, owner, platform, root }) {
  const path = base + '/token-budget' + (root ? '?rootTaskId=' + encodeURIComponent(root.id) : '')
  const state = useReads(
    (root ? '/tasks/' + root.id : base) + '/usage',
    owner ? path : null,
    platform ? '/admin/quota' : null,
  )
  const [editor, edit] = useState('')
  const close = () => edit('')
  const done = () => {
    close()
    state.refresh()
  }
  if (!state.data) return <Reading state={state} />
  const [usage, limit, quota] = state.data
  const used = usage.totalTokens
  const cap = limit?.tokens ?? (!root && owner ? quota?.defaultTeamTokens : null)
  const execution = limit?.execution
  const exhausted = cap && exhaustedBy(usage, cap, execution?.turns, execution?.activeExecMs)
  const meter = [
    { used, cap, unit: 'Token', name: 'Token' },
    { used: usage.turnCount, cap: execution?.turns, unit: '次', name: '调用次数' },
    { used: usage.totalActiveExecMs, cap: execution?.activeExecMs, unit: 'ms', name: '活跃执行时长' },
  ]
    .filter((x) => x.cap)
    .sort((a, b) => b.used / b.cap - a.used / a.cap)[0]
  return (
    <section className="adm-section">
      <div className="between wrap">
        <h2 className="section-title">{root ? '任务消耗' : '团队消耗'}</h2>
        <div className="row wrap">
          {quota && (
            <Btn size="sm" variant="ghost" onClick={() => edit('quota')}>
              平台额度
            </Btn>
          )}
          {owner && (
            <Btn size="sm" icon={Pencil} onClick={() => edit('budget')}>
              调整预算
            </Btn>
          )}
        </div>
      </div>
      <div className="adm-budget">
        <div className="meter-meta">
          <span>
            输入 <b>{number(usage.totalInputTokens)}</b>
          </span>
          <span>
            输出 <b>{number(usage.totalOutputTokens)}</b>
          </span>
          <span>
            账本记录 <b>{number(usage.recordCount)}</b>
          </span>
          <span>
            调用{' '}
            <b>
              {number(usage.turnCount)}
              {execution?.turns ? ' / ' + number(execution.turns) : ''} 次
            </b>
          </span>
          <span>
            活跃执行{' '}
            <b>
              {number(usage.totalActiveExecMs)}
              {execution?.activeExecMs ? ' / ' + number(execution.activeExecMs) : ''} ms
            </b>
          </span>
        </div>
        <div className="between wrap">
          <div className="row wrap">
            {meter && <span className="subtle">{meter.name}用量</span>}
            <strong>{number(meter?.used ?? used)}</strong>
            <span className="subtle">
              {meter ? '/ ' + number(meter.cap) + ' ' + meter.unit + (limit ? '' : ' 默认') : 'Token'}
            </span>
          </div>
          {meter ? (
            exhausted ? (
              <Status value="预算超限" />
            ) : (
              <span className="subtle">
                剩余 {number(meter.cap - meter.used)} {meter.unit}
              </span>
            )
          ) : owner ? (
            <span className="subtle">未单独设置预算</span>
          ) : null}
        </div>
        {meter && (
          <div
            className="adm-meter"
            role="meter"
            aria-label="预算消耗"
            aria-valuetext={meter.name + ' ' + meter.used + ' / ' + meter.cap}
            aria-valuemin={0}
            aria-valuemax={meter.cap}
            aria-valuenow={Math.min(meter.cap, meter.used)}
          >
            <span
              style={{
                width: Math.min(100, (100 * meter.used) / meter.cap) + '%',
                background: exhausted ? 'var(--red)' : 'var(--blue)',
              }}
            />
          </div>
        )}
        {exhausted && (
          <p className="adm-risk" role="alert">
            {exhausted}预算已用尽，受限范围停止新派发。请调整预算后核对待办。
            {limit?.todoId && '待办编号 ' + limit.todoId}
          </p>
        )}
        <p className="subtle">
          Cimi Teams 用量账本 · 北京时间 {state.checked} 读取。累计值不随下方期间筛选变化。
          {meter && '进度条显示占比最高的限制。平台、团队和任务限额同时生效。'}
        </p>
      </div>
      {editor === 'budget' && (
        <BudgetEditor
          label={root?.title || team.name}
          path={path}
          limit={limit}
          usage={usage}
          close={close}
          done={done}
        />
      )}
      {editor === 'quota' && <QuotaEditor quota={quota} close={close} done={done} />}
    </section>
  )
}

function Reliability({ base, platform }) {
  const state = useReads(base + '/guard-events?limit=50', platform ? '/ops/health-summary' : null)
  const [detail, inspect] = useState()
  if (!state.data) return <Reading state={state} />
  const [events, health] = state.data
  return (
    <div className="stack">
      {health && (
        <div className="adm-line">
          <strong>平台消息处理</strong>
          <span>
            {health.status === 'HEALTHY' ? '正常' : '需关注'} · 待处理死信 {health.newDeadLetterCount} ·{' '}
            {clock(health.checkedAt)}
          </span>
        </div>
      )}
      <h2 className="section-title">团队防护事件</h2>
      <p className="subtle">
        最近 50 条拦截、排队与告警。结果不明时，请先核对执行记录、审批和正式回复，再决定是否重试。
      </p>
      {events.map((x) => (
        <button className="adm-job" key={x.id} onClick={() => inspect(x)}>
          <span>
            {guardRules[x.rule] || x.rule} · {x.action === 'DEFER' ? '排队等待' : x.action === 'BLOCK' ? '拦截' : '告警'}
          </span>
          <time>{clock(x.createTime)}</time>
          <span>{x.action === 'DEFER' ? '自动重试' : x.resolved ? '已处理' : '待核对'}</span>
        </button>
      ))}
      {!events.length && <span className="subtle">暂无防护事件</span>}
      {detail && (
        <Dialog title="防护事件" onClose={() => inspect(null)}>
          <Details
            values={{
              命中规则: detail.rule,
              处置: detail.action === 'DEFER' ? '排队等待，释放名额后自动重试' : detail.action,
              时间: clock(detail.createTime),
              会话编号: detail.teamSessionId,
              待办编号: detail.todoId,
              事件编号: detail.id,
            }}
          />
        </Dialog>
      )}
    </div>
  )
}

function inPeriod(timestamp, days) {
  if (!days) return true
  const first = new Date(Date.now() + 8 * 3600000 - (Number(days) - 1) * 86400000).toISOString().slice(0, 10)
  return timestamp && timestamp.slice(0, 10) >= first
}

function TaskList({ tasks, t, issues }) {
  const [detail, inspect] = useState()
  const selected = detail && t.tasks.find((q) => q.remoteId === detail.id && canSeeTask(q))
  const rows = tasks.filter((x) => !issues || x.paused || ['PAUSED', 'BLOCKED', 'FAILED'].includes(x.status))
  return (
    <div>
      {rows.map((x) => (
        <button className="adm-job" key={x.id} onClick={() => inspect(x)}>
          <div className="adm-info">
            <strong>{x.title}</strong>
            <span className="subtle">{x.blockedReason || x.pausedReason || x.cancelReason || x.id}</span>
          </div>
          <Status value={statuses[x.status] || x.status} />
          <time>{clock(x.updateTime)}</time>
        </button>
      ))}
      {!rows.length && <Empty title={issues ? '没有匹配的异常工作' : '没有匹配的活动记录'} />}
      {detail && (
        <Dialog title="运行活动详情" onClose={() => inspect(null)}>
          <div className="stack">
            <Details
              values={{
                任务: detail.title,
                状态: statuses[detail.status] || detail.status,
                任务编号: detail.id,
                会话编号: detail.conversationId,
                最近更新: clock(detail.updateTime),
                阻塞或暂停原因: detail.blockedReason || detail.pausedReason || detail.cancelReason,
                验收方式: detail.acceptanceMode === 'MANUAL' ? '人工验收' : '自行验收',
              }}
            />
            {selected && <Btn onClick={() => openTeamTask(selected)}>打开任务</Btn>}
          </div>
        </Dialog>
      )}
    </div>
  )
}

function Activity({ jobs, t, base, platform, tab, members, sessions }) {
  const [q, search] = useState('')
  const [period, setPeriod] = useState('')
  const [version, setVersion] = useState('')
  const [member, setMember] = useState('')
  const versions = new Map(
    sessions
      .filter((x) => x.rootTaskId)
      .map((x) => [x.rootTaskId, x.collabDefinitionVersionId || x.teamVersionId || '']),
  )
  const filtered = jobs.filter(
    (job) =>
      matches(q, job.title, job.id, job.blockedReason, job.pausedReason, job.cancelReason) &&
      (!member ||
        [job.creatorMemberId, job.businessOwnerMemberId, job.assigneeMemberId, job.acceptorMemberId].includes(
          member,
        )) &&
      (!version || (versions.get(job.id) || 'unknown') === version) &&
      inPeriod(job.updateTime, period),
  )
  return (
    <>
      {tab === '异常与恢复' && <Reliability base={base} platform={platform} />}
      <div className="adm-toolbar">
        <Search value={q} onChange={search} placeholder="搜索任务或事件" />
        <select aria-label="工作成员或小队" value={member} onChange={(e) => setMember(e.target.value)}>
          <option value="">全部成员</option>
          {members.map((x) => (
            <option key={x.id} value={x.id}>
              {x.displayName}
            </option>
          ))}
        </select>
        <select aria-label="按协作版本筛选" value={version} onChange={(e) => setVersion(e.target.value)}>
          <option value="">全部版本</option>
          {[...new Set(versions.values())].filter(Boolean).map((x) => (
            <option key={x} value={x}>
              {x}
            </option>
          ))}
          <option value="unknown">未记录版本</option>
        </select>
        <select aria-label="按更新时间筛选" value={period} onChange={(e) => setPeriod(e.target.value)}>
          <option value="">全部时间</option>
          <option value="1">今天</option>
          <option value="7">近 7 天</option>
          <option value="30">近 30 天</option>
        </select>
      </div>
      {tab === '交付效能' ? (
        <Performance jobs={filtered} t={t} />
      ) : (
        <TaskList tasks={filtered} t={t} issues={tab === '异常与恢复'} />
      )}
    </>
  )
}

function Monitor(scope) {
  const { base, team } = scope
  const query = '/tasks?rootOnly=true&teamId=' + encodeURIComponent(team.id)
  const state = useReads(query, query + '&archived=true', base + '/members', base + '/sessions')
  const [tab, select] = useState('执行记录')
  const [task, choose] = useState('')
  const [refresh, requestBudget] = useState(0)
  const [help, explain] = useState(false)
  if (!state.data) return <Reading state={state} />
  const [active, archived, members, sessions] = state.data
  const roots = [...new Map([...active, ...archived].map((x) => [x.id, x])).values()].sort((a, b) =>
    b.updateTime.localeCompare(a.updateTime),
  )
  const root = roots.find((x) => x.id === task)
  return (
    <div className="adm-stack">
      <div className="stack">
        <div className="adm-toolbar">
          <select aria-label="用量范围" value={task} onChange={(e) => choose(e.target.value)}>
            <option value="">全部根任务与讨论</option>
            {roots.map((x) => (
              <option key={x.id} value={x.id}>
                {x.title}
              </option>
            ))}
          </select>
        </div>
        <BudgetAndDispatch scope={scope} root={root} revision={task + ':' + refresh} />
      </div>
      <div className="stack">
        <div className="between wrap monitor-tabs">
          <Tabs items={['执行记录', '运行活动', '异常与恢复', '交付效能']} value={tab} onChange={select} />
          <Btn icon={CircleHelp} variant="ghost" onClick={() => explain(true)}>
            统计口径
          </Btn>
        </div>
        {tab === '执行记录' ? (
          <RuntimeActivity
            key={task}
            t={scope.t}
            team={team}
            root={root}
            sessions={sessions}
            onRefresh={() => requestBudget((n) => n + 1)}
          />
        ) : (
          <Activity {...scope} jobs={root ? [root] : roots} tab={tab} members={members} sessions={sessions} />
        )}
      </div>
      {help && (
        <Dialog title="统计口径" onClose={() => explain(false)}>
          <Details
            values={{
              范围: team.name + ' · ' + (root?.title || '全部根任务与讨论'),
              时间: '根任务最近更新时间，按北京时间自然日筛选。账本统计对应任务的累计用量。',
              版本: '协作会话启动时绑定的协作定义版本，缺少时采用团队配置版本。',
              成员: '发起、负责、执行或验收该任务的成员。',
              交付: '目标交付统计已终结且完成必要验收的根任务。取消和未终结单列。首次验收仅统计通过或驳回的首次交付决定。',
              消耗: '输入与输出 Token 来自 Cimi Teams 用量账本。缺失用量或没有有效交付时，单项消耗显示未知。',
              执行: '执行耗时不含等待。防护事件和平台消息处理独立于任务筛选。',
            }}
          />
        </Dialog>
      )}
    </div>
  )
}

export function GovernanceMonitor() {
  return <GovernanceScope>{(scope) => <Monitor {...scope} />}</GovernanceScope>
}

function BudgetAndDispatch({ scope, root, revision }) {
  return (
    <>
      <Budget key={revision} {...scope} root={root} />
      <WorkspaceDispatch key={scope.t.remoteId} project={scope.t.remoteId} team={scope.team} />
    </>
  )
}
