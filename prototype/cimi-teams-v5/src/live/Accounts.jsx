import React, { useEffect, useState } from 'react'
import { api, seeded, localUser } from './api'
import { flushWorkbench } from '../store'
import { Btn } from '../ui'

export function Accounts() {
  const [invites, setInvites] = useState([])
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  useEffect(() => {
    const controller = new AbortController()
    api('/project-invitations', { signal: controller.signal })
      .then(setInvites)
      .catch((e) => {
        if (!controller.signal.aborted) setError(e.message)
      })
    return () => controller.abort()
  }, [])
  async function change(action) {
    setBusy(true)
    try {
      await flushWorkbench()
      await action()
      history.replaceState(null, '', location.pathname + location.search)
      location.reload()
    } catch (e) {
      setError(e.message)
      setBusy(false)
    }
  }
  return (
    <>
      {invites.map((item) => (
        <div className="row wrap" key={item.id}>
          <strong>邀请你加入「{item.projectName}」</strong>
          {['accept', 'decline'].map((op) => (
            <Btn
              key={op}
              size="sm"
              disabled={busy}
              variant={op === 'accept' ? 'primary' : 'ghost'}
              onClick={() =>
                change(() => api('/project-invitations/' + item.id + ':' + op, { method: 'POST' }))
              }
            >
              {op === 'accept' ? '接受邀请' : '拒绝'}
            </Btn>
          ))}
        </div>
      ))}
      {!seeded && (
        <Btn
          disabled={busy}
          onClick={() =>
            change(async () => {
              const response = await fetch('/auth/logout', { method: 'POST' })
              if (!response.ok) throw new Error('退出失败，请重试')
              sessionStorage.clear()
            })
          }
        >
          退出登录
        </Btn>
      )}
      {seeded && (
        <label className="row">
          联调账号
          <select
            value={localUser || 'me'}
            disabled={busy}
            onChange={(e) => {
              const id = e.target.value
              change(() => sessionStorage.setItem('cimi.local.user', id))
            }}
          >
            <option value="me">林澈</option>
            <option value="yan">陈研</option>
            <option value="lu">陆辰</option>
            <option value="guest">顾言</option>
          </select>
        </label>
      )}
      {error && <span role="alert">{error}</span>}
    </>
  )
}
