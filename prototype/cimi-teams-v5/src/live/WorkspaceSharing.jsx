import React, { useEffect, useState } from 'react'
import { RefreshCw } from 'lucide-react'
import { ask, flushWorkbench, toast } from '../store'
import { Btn, Empty } from '../ui'
import { api } from './api'
import { refreshProjectInvitations } from './directory'

function useDirectory(path) {
  const [rows, setRows] = useState(null)
  const [error, setError] = useState('')
  const [version, refresh] = useState(0)
  const [busy, setBusy] = useState(false)
  const reload = () => refresh((n) => n + 1)
  useEffect(() => {
    const controller = new AbortController()
    setError('')
    setRows(null)
    api(path, { signal: controller.signal })
      .then((entries) => {
        if (!controller.signal.aborted) setRows(entries)
      })
      .catch((e) => {
        if (!controller.signal.aborted) setError(e.message)
      })
    return () => controller.abort()
  }, [path, version])
  async function perform(action) {
    if (busy) return
    setBusy(true)
    setError('')
    try {
      await flushWorkbench()
      await action()
      reload()
    } catch (e) {
      setError(e.message)
    } finally {
      setBusy(false)
    }
  }
  return { rows, error, reload, perform, busy }
}

function ReadState({ directory }) {
  if (directory.error) return <p role="alert">{directory.error}</p>
  if (!directory.rows)
    return (
      <p className="subtle" role="status">
        正在读取…
      </p>
    )
  return null
}

export function SharedDirectory({ query }) {
  const directory = useDirectory('/shared-projects')
  const entries = directory.rows?.filter((row) =>
    [row.name, row.description].join(' ').toLowerCase().includes(query.trim().toLowerCase()),
  )
  function request(row) {
    ask(
      '申请受邀访问',
      '向「' + row.name + '」的管理员提交申请。收到并接受邀请后才能加入工作空间。',
      () =>
        directory.perform(async () => {
          await api('/shared-projects/' + row.id + '/requests', {
            method: 'POST',
          })
          toast('申请已提交，请等待管理员邀请')
        }),
      '提交申请',
    )
  }
  return (
    <div>
      <div className="between wrap">
        <span className="subtle">仅展示已允许在组织内申请的工作空间。</span>
        <Btn size="sm" icon={RefreshCw} disabled={directory.busy} onClick={directory.reload}>
          刷新目录
        </Btn>
      </div>
      <ReadState directory={directory} />
      {entries?.map((row) => (
        <div key={row.id} className="adm-line">
          <div className="adm-row-main">
            <div className="adm-stamp">{row.name.slice(0, 1)}</div>
            <div className="adm-info">
              <div className="adm-title">{row.name}</div>
              <div className="subtle">{row.description || '未填写工作空间用途'}</div>
            </div>
          </div>
          <Btn disabled={directory.busy || row.requested} onClick={() => request(row)}>
            {row.requested ? '已申请' : '申请访问'}
          </Btn>
        </div>
      ))}
      {entries?.length === 0 && <Empty title="没有匹配的记录" description="试试其他关键词或筛选条件。" />}
    </div>
  )
}

export function JoinRequests({ workspace }) {
  const path = '/projects/' + workspace.remoteId + '/join-requests'
  const directory = useDirectory(path)
  function decide(row, invite) {
    ask(
      invite ? '同意并邀请' : '拒绝申请',
      invite
        ? '向「' + row.displayName + '」发送成员邀请，对方接受后加入。'
        : '拒绝「' + row.displayName + '」的本次申请。对方可以重新申请。',
      () =>
        directory.perform(async () => {
          await api(path + '/' + row.id + (invite ? ':approve' : ':decline'), {
            method: 'POST',
          })
          if (invite) {
            try {
              await refreshProjectInvitations(workspace)
            } catch {
              toast('邀请已发出，请刷新页面查看最新邀请')
              return
            }
          }
          toast(invite ? '邀请已发送，等待对方接受' : '已拒绝本次申请')
        }),
      invite ? '确认邀请' : '确认拒绝',
      !invite,
    )
  }
  return (
    <section className="adm-section">
      <div className="between wrap">
        <h2 className="section-title">加入申请</h2>
        <Btn size="sm" icon={RefreshCw} disabled={directory.busy} onClick={directory.reload}>
          刷新申请
        </Btn>
      </div>
      <ReadState directory={directory} />
      {directory.rows?.length === 0 && <p className="subtle">暂无待处理的申请</p>}
      {directory.rows?.map((row) => (
        <div className="adm-line" key={row.id}>
          <div className="adm-info">
            <div className="adm-title">{row.displayName}</div>
            <div className="subtle">账号编号 · {row.userId}</div>
          </div>
          <div className="row wrap">
            <Btn size="sm" disabled={directory.busy} onClick={() => decide(row, false)}>
              拒绝申请
            </Btn>
            <Btn size="sm" variant="primary" disabled={directory.busy} onClick={() => decide(row, true)}>
              同意并邀请
            </Btn>
          </div>
        </div>
      ))}
    </section>
  )
}
