import React, { useEffect, useState } from 'react'
import { ChevronDown, ChevronUp, RefreshCw } from 'lucide-react'
import { Btn, Field } from '../ui'
import { api } from './api'
import { WriteDialog, clock, number, readable } from './Governance'

const periods = { TOTAL: '累计', DAY: '每日', MONTH: '每月' }
const causes = {
  WORKSPACE_TURNS: '工作空间调用次数已用完',
  WORKSPACE_TIME: '工作空间活跃时长已用完',
  WORKSPACE_TOKENS: '工作空间 Token 已用完',
  WORKSPACE_CONCURRENCY: '工作空间并发已满',
  TEAM_CONCURRENCY: '团队并发已满',
  TEAM_BUDGET: '团队、任务或平台预算受限',
  QUEUE_ORDER: '等待优先级更高或更早的工作',
  TASK_BLOCKED: '等待任务就绪或解除依赖',
  TASK_PAUSED: '任务已暂停',
  ACCESS_CHANGED: '等待恢复成员、会话或工作空间权限',
}
const metrics = [
  ['concurrency', '同时执行上限', '并发'],
  ['turns', '调用次数上限', '调用'],
  ['activeMs', '活跃时长上限（毫秒）', '活跃时长（ms）'],
  ['tokens', 'Token 上限', 'Token'],
]
function Editor({ path, snapshot: { limits, usage }, close, done }) {
  const [draft, set] = useState(limits)
  const values = { period: draft.period, version: limits.version }
  let valid = true
  for (const [key] of metrics) {
    const text = String(draft[key] ?? '')
    const max = key === 'concurrency' ? 2147483647 : Number.MAX_SAFE_INTEGER
    if (text && (!/^[1-9]\d*$/.test(text) || Number(text) > max)) valid = false
    values[key] = text ? Number(text) : null
  }
  const changed = Object.keys(values).some((key) => values[key] !== (limits[key] ?? null))
  const tight = values.concurrency && values.concurrency <= usage.running
  return (
    <WriteDialog
      title="调整工作空间配额"
      submit="保存空间配额"
      close={close}
      disabled={!valid || !changed}
      save={async () => {
        await api(path, { method: 'PUT', body: values })
        done()
      }}
    >
      <Field label="结算周期" hint="按北京时间统计所有团队。切换周期会重新汇总已有账本。">
        <select
          aria-label="工作空间结算周期"
          value={draft.period}
          onChange={(e) => set({ ...draft, period: e.target.value })}
        >
          {Object.entries(periods).map(([key, label]) => (
            <option key={key} value={key}>
              {label}
            </option>
          ))}
        </select>
      </Field>
      {metrics.map(([key, label]) => (
        <Field key={key} label={label}>
          <input
            aria-label={label}
            inputMode="numeric"
            placeholder="留空表示空间不限"
            value={draft[key] ?? ''}
            onChange={(e) => set({ ...draft, [key]: e.target.value })}
          />
        </Field>
      ))}
      {!valid && (
        <p role="alert" className="adm-risk">
          请填写有效的正整数，或留空。
        </p>
      )}
      {!!tight && <p className="adm-risk">现有执行会继续，新请求要等到有可用名额。</p>}
      <p className="subtle">保存后影响所有团队的新派发。团队、任务及平台已有的更低限制仍然生效。</p>
    </WriteDialog>
  )
}

function quotaText(amount, limit) {
  return (
    number(amount) +
    (limit ? ' / ' + number(limit) + ' · 余 ' + number(Math.max(0, limit - amount)) : ' · 不限')
  )
}

export function WorkspaceDispatch({ project, team }) {
  const path = '/projects/' + encodeURIComponent(project) + '/dispatch'
  const [snapshot, set] = useState()
  const [dialog, show] = useState()
  const [open, expand] = useState(false)
  const [revision, refresh] = useState(0)
  const [error, fail] = useState()
  const reload = () => refresh((n) => n + 1)
  useEffect(() => {
    const controller = new AbortController()
    let timer
    const read = async () => {
      try {
        const result = await api(path, {
          signal: AbortSignal.any([controller.signal, AbortSignal.timeout(15000)]),
        })
        if (!controller.signal.aborted) {
          set(result)
          fail(null)
        }
      } catch (e) {
        if (!controller.signal.aborted) {
          fail(readable(e))
          set(null)
        }
      } finally {
        if (!controller.signal.aborted) timer = setTimeout(read, open ? 4000 : 15000)
      }
    }
    read()
    return () => {
      clearTimeout(timer)
      controller.abort()
    }
  }, [path, open, revision])
  const done = () => {
    show(null)
    reload()
  }
  const { limits, usage, blocked, waiting, queue, canManage, checkedAt } = snapshot || {}
  return (
    <section className="adm-section" aria-label="工作空间调度">
      <div className="between wrap">
        <h2 className="section-title">工作空间调度</h2>
        <div className="row wrap">
          <Btn size="sm" icon={RefreshCw} variant="ghost" onClick={reload}>
            刷新队列
          </Btn>
          {canManage && (
            <Btn size="sm" onClick={() => show({ edit: snapshot })}>
              调整空间配额
            </Btn>
          )}
        </div>
      </div>
      {error ? (
        <p role="alert" className="adm-risk">
          {error}
        </p>
      ) : !snapshot ? (
        <p role="status">正在核对调度…</p>
      ) : (
        <>
          <div className="between wrap">
            <div className="row wrap">
              <span>
                执行中{' '}
                <b>
                  {number(usage.running)}
                  {limits.concurrency ? ' / ' + number(limits.concurrency) : ''}
                </b>
              </span>
              <span>
                排队 <b>{waiting}</b>
              </span>
              {blocked && (
                <span className="adm-risk" role="status">
                  {causes[blocked]}
                </span>
              )}
            </div>
            <Btn
              size="sm"
              icon={open ? ChevronUp : ChevronDown}
              variant="ghost"
              aria-expanded={open}
              onClick={() => expand(!open)}
            >
              {open ? '收起调度详情' : '配额与队列'}
            </Btn>
          </div>
          {open && (
            <div className="stack">
              <dl className="adm-spec">
                {metrics.map(([key, , label]) => (
                  <React.Fragment key={key}>
                    <dt>{label}</dt>
                    <dd>
                      {quotaText(
                        key === 'concurrency'
                          ? usage.running
                          : usage.settled[key] + (key === 'turns' ? usage.reserved : 0),
                        limits[key],
                      )}
                      {key === 'turns' &&
                        '（已结算 ' +
                          number(usage.settled.turns) +
                          '，已预留 ' +
                          number(usage.reserved) +
                          '）'}
                    </dd>
                  </React.Fragment>
                ))}
              </dl>
              <p className="subtle">
                Teams 执行记录与用量账本 · {periods[limits.period]} · 北京时间 {clock(checkedAt)}。
                并发实时统计，Token 和时长在执行结束后结算。未结算用量和外部费用未知。
              </p>
              {waiting === 0 ? (
                <p className="subtle">没有等待派发的工作</p>
              ) : !canManage ? (
                <p className="subtle">管理员可以查看和取消排队项。</p>
              ) : (
                <>
                  <p className="subtle">
                    优先级数字越小越先执行，同级按到达时间排序。派发前重新核对权限、期限及任务状态。
                    {waiting > 100 ? '列出前 100 项。' : ''}
                  </p>
                  {queue.map((item) => (
                    <div className="between wrap" key={item.id}>
                      <div>
                        <strong>{causes[item.cause] || '等待重新检查'}</strong>
                        <p className="subtle">
                          {team.id === item.teamId ? team.name : '团队 ' + item.teamId.slice(0, 8)} · 优先级{' '}
                          {item.priority} · {clock(item.since)} · 编号 {item.id.slice(0, 8)}
                        </p>
                      </div>
                      <Btn size="sm" variant="ghost" onClick={() => show({ cancel: item })}>
                        取消排队
                      </Btn>
                    </div>
                  ))}
                </>
              )}
            </div>
          )}
        </>
      )}
      {dialog?.edit && <Editor path={path} snapshot={dialog.edit} close={() => show(null)} done={done} />}
      {dialog?.cancel && (
        <WriteDialog
          title="取消这次排队？"
          submit="确认取消排队"
          close={() => show(null)}
          danger
          save={async () => {
            await api(path + '/queue/' + dialog.cancel.id + ':cancel', {
              method: 'POST',
              body: { version: dialog.cancel.version },
            })
            done()
          }}
        >
          <p>排队编号 {dialog.cancel.id.slice(0, 8)} 将停止派发。原消息、任务和正在执行的工作会保留。</p>
        </WriteDialog>
      )}
    </section>
  )
}
