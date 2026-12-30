import React, { useCallback, useEffect, useState } from 'react'
import { api } from './api'
import { useApp } from '../store'
import { Btn, Dialog, Empty } from '../ui'

export const clock = (value) => value?.replace('T', ' ').slice(0, 19) || '未知'
export const checkedAt = () =>
  new Date().toLocaleString('zh-CN', { timeZone: 'Asia/Shanghai', hour12: false })
export const matches = (query, ...values) =>
  values.join(' ').toLowerCase().includes(query.trim().toLowerCase())
export const number = (value) => (Number.isFinite(value) ? value.toLocaleString('zh-CN') : '未知')
export const readable = (error) => error.message + (error.traceId ? ' · 追踪编号 ' + error.traceId : '')

// Discard the previous scope synchronously, including while another account or team loads.
export function useReads(...paths) {
  const [revision, setRevision] = useState(0)
  const [snapshot, set] = useState()
  const key = JSON.stringify(paths)
  useEffect(() => {
    const controller = new AbortController()
    const signal = AbortSignal.any([controller.signal, AbortSignal.timeout(30000)])
    Promise.all(JSON.parse(key).map((path) => (path ? api(path, { signal }) : null)))
      .then((data) => {
        if (!controller.signal.aborted) set({ key, revision, data, checked: checkedAt() })
      })
      .catch((error) => {
        if (!controller.signal.aborted) set({ key, revision, error })
      })
    return () => controller.abort()
  }, [key, revision])
  const refresh = useCallback(() => setRevision((n) => n + 1), [])
  return {
    ...(snapshot?.key === key && snapshot.revision === revision ? snapshot : {}),
    refresh,
  }
}

export function Reading({ state }) {
  return state.error ? (
    <div className="between wrap">
      <p role="alert" className="adm-risk">
        {readable(state.error)}
      </p>
      <Btn size="sm" onClick={state.refresh}>
        重试
      </Btn>
    </div>
  ) : (
    <p role="status">正在读取服务记录…</p>
  )
}

export function GovernanceScope({ children, initialTeam = '', onTeamChange }) {
  const { t } = useApp()
  const [choice, choose] = useState(initialTeam)
  const scope = useReads('/me', '/teams?scope=MINE&projectId=' + encodeURIComponent(t.remoteId))
  useEffect(() => {
    window.addEventListener('online', scope.refresh)
    return () => window.removeEventListener('online', scope.refresh)
  }, [scope.refresh])
  if (!scope.data) return <Reading state={scope} />
  const [me, teams] = scope.data
  const team = teams.find((item) => item.id === choice) || teams[0]
  const platform = me.roles.includes('SUPER_ADMIN')
  const auditor = platform || me.roles.includes('AUDITOR')
  return (
    <div className="stack">
      <div className="adm-toolbar">
        {team ? (
          <select
            aria-label="治理团队"
            value={team.id}
            onChange={(e) => {
              choose(e.target.value)
              onTeamChange?.(e.target.value)
            }}
          >
            {teams.map((x) => (
              <option key={x.id} value={x.id}>
                {x.name}
              </option>
            ))}
          </select>
        ) : (
          <span className="subtle">当前工作空间还没有可访问的团队</span>
        )}
        <Btn variant="ghost" onClick={scope.refresh}>
          刷新数据
        </Btn>
      </div>
      {team ? (
        <React.Fragment key={me.id + ':' + team.id}>
          {children({
            t,
            team,
            me,
            platform,
            auditor,
            owner: team.ownerUserId === me.id && team.status === 'ACTIVE',
            base: '/teams/' + team.id,
          })}
        </React.Fragment>
      ) : (
        <Empty title="暂无团队记录" />
      )}
    </div>
  )
}

export function Details({ values }) {
  return (
    <dl className="adm-spec" style={{ overflowWrap: 'anywhere' }}>
      {Object.entries(values).map(([name, value]) => (
        <React.Fragment key={name}>
          <dt>{name}</dt>
          <dd>{value ?? '未记录'}</dd>
        </React.Fragment>
      ))}
    </dl>
  )
}

export function WriteDialog({ title, submit, close, save, danger, disabled, children }) {
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState()
  const [uncertain, setUncertain] = useState(false)
  async function send() {
    if (busy || uncertain || disabled) return
    setBusy(true)
    try {
      await save()
    } catch (e) {
      const stale = e.status === 409
      const unknown = !e.status || e.status >= 500
      setError(
        readable(e) +
          (stale
            ? '。请关闭后刷新数据，再核对最新版本。'
            : unknown
              ? '。结果待核对，请关闭后刷新数据确认，避免重复提交。'
              : ''),
      )
      setUncertain(stale || unknown || [401, 403].includes(e.status))
    } finally {
      setBusy(false)
    }
  }
  return (
    <Dialog
      title={title}
      onClose={busy ? undefined : close}
      footer={
        <>
          <Btn disabled={busy} onClick={close}>
            取消
          </Btn>
          <Btn
            variant={danger ? 'danger' : 'primary'}
            disabled={busy || uncertain || disabled}
            onClick={send}
          >
            {busy ? '正在提交…' : submit}
          </Btn>
        </>
      }
    >
      <div className="stack">
        {children}
        {error && (
          <p className="adm-risk" role="alert">
            {error}
          </p>
        )}
      </div>
    </Dialog>
  )
}
