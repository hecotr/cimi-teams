import React, { useEffect, useState } from 'react'
import { api } from './api.js'
import { nativeHandoffs } from './TeamHandoff.jsx'
import { Btn, Dialog, Field } from '../ui.jsx'
import { go, toast } from '../store.js'

function usePartners(t, team) {
  const [partners, set] = useState([])
  useEffect(() => {
    if (!team) return
    const controller = new AbortController()
    const { signal } = controller
    Promise.all([
      api('/teams/' + team + '/handoff-services', { signal }),
      api('/teams?scope=PROJECT&status=ACTIVE&projectId=' + encodeURIComponent(t.remoteId), { signal }),
    ])
      .then(([offers, directory]) => {
        if (signal.aborted) return
        set(
          offers
            .filter((o) => o.callerId === team && o.status === 'ACTIVE')
            .flatMap((o) => {
              const item = directory.find((r) => r.id === o.providerId)
              if (!item) return []
              const room = t.rooms.find((r) => r.remoteId === item.id)
              return [{ id: room?.id || item.id, name: item.name, status: '已启用', offer: o }]
            })
            .sort((a, b) => Number(b.offer.pinned) - Number(a.offer.pinned)),
        )
      })
      .catch(() => {
        if (!signal.aborted) set([])
      })
    return () => controller.abort()
  }, [team, t.remoteId])
  return partners.filter((r) => r.offer.callerId === team)
}

export function PinnedPartners({ t, room, mention }) {
  const all = usePartners(t, room.canManage && room.remoteId)
  if (!room.canManage) return null
  const list = all.filter((r) => r.offer.pinned)
  return (
    <section className="stack">
      <div className="between">
        <h3>常用协作团队</h3>
        <Btn size="sm" onClick={() => go('services', room.id)}>
          管理协作团队
        </Btn>
      </div>
      {list.map((p) => (
        <button className="menu-row" key={p.id} onClick={() => mention(p)}>
          <span className="grow">{p.name}</span>
          <span className="subtle">@ 咨询</span>
        </button>
      ))}
      {!list.length && <p className="subtle">在服务目录中固定已授权的团队，即可用 @ 发起咨询。</p>}
    </section>
  )
}

const status = {
  SENT: '已送达，待答复',
  NEEDS_INFO: '待补充',
  RETURNED: '已答复',
  REJECTED: '已拒绝',
  CANCELLED: '已取消',
  CONFIRMED: '已确认',
  REVOKED: '已撤权',
}

function Answer({ team, id, room, remove }) {
  const [card, set] = useState(null)
  const [version, refresh] = useState(0)
  const [error, fail] = useState('')
  useEffect(() => {
    const controller = new AbortController()
    const { signal } = controller
    let timer
    api('/teams/' + team + '/handoffs/' + id, { signal })
      .then((row) => {
        if (signal.aborted) return
        set(row)
        fail('')
        if (row.status === 'SENT') timer = setTimeout(() => refresh((i) => i + 1), 10000)
      })
      .catch((e) => {
        if (signal.aborted) return
        set(null)
        if ([403, 404].includes(e.status)) remove()
        else fail(e.message)
      })
    return () => {
      controller.abort()
      clearTimeout(timer)
    }
  }, [team, id, version])
  return (
    <div className="notice" aria-label="团队咨询回执" style={{ overflowWrap: 'anywhere' }}>
      <div className="between wrap">
        <strong>{card ? card.title + ' · ' + status[card.status] : error || '正在核对回执…'}</strong>
        <div className="row wrap">
          <Btn size="sm" variant="ghost" onClick={() => refresh((i) => i + 1)}>
            查询答复
          </Btn>
          <Btn size="sm" variant="ghost" onClick={() => go('services', room.id, 'calls')}>
            调用记录
          </Btn>
          <Btn size="sm" variant="ghost" onClick={remove}>
            收起
          </Btn>
        </div>
      </div>
      {card && (
        <div style={{ maxHeight: 110, overflow: 'auto', whiteSpace: 'pre-wrap' }}>
          {card.history.at(-1)?.note}
        </div>
      )}
    </div>
  )
}

// Keep only the request pointer per user and conversation. Reload shared content via the authorized API.
export function useTeamConsult(t, room, s, draft, update) {
  const team = nativeHandoffs && room?.canManage && room.remoteId
  const scope =
    team && ['cimi-question', t.members.find((m) => m.id === 'me')?.remoteId, team, s.id].join(':')
  const partners = usePartners(t, team)
  const [prompt, show] = useState(null)
  const [tracked, track] = useState(null)
  useEffect(() => {
    show(null)
    if (!scope) return
    const id = sessionStorage.getItem(scope)
    track(id ? { scope, id } : null)
  }, [scope])
  const route = (text) => {
    if (!team || !text.includes('@')) return false
    const mentions = partners.filter((p) => text.includes('@' + p.name + ' ') || text.endsWith('@' + p.name))
    if (mentions.length > 1) {
      toast('每次只能向一个团队发起咨询。')
      return true
    }
    const partner = mentions[0]
    if (!partner) {
      if (draft.consultName && text.includes('@' + draft.consultName)) {
        toast('此团队已不可用，请先核对服务授权。')
        return true
      }
      return false
    }
    show({
      scope,
      partner,
      summary: text.replace('@' + partner.name, '').trim(),
      clientKey: crypto.randomUUID(),
    })
    return true
  }
  const remove = () => {
    sessionStorage.removeItem(scope)
    track(null)
  }
  const panel = scope && (
    <>
      {tracked?.scope === scope && <Answer key={tracked.id} {...{ team, room, remove }} id={tracked.id} />}
      {prompt?.scope === scope && (
        <Question
          {...{ team, prompt }}
          close={() => show(null)}
          sent={(result) => {
            sessionStorage.setItem(scope, result.id)
            track({ scope, id: result.id })
            show(null)
            update({ text: '', consultName: '' })
          }}
        />
      )}
    </>
  )
  return { partners, route, panel }
}

function Question({ team, prompt, close, sent }) {
  const [summary, edit] = useState(prompt.summary)
  const [busy, pending] = useState(false)
  const [error, fail] = useState('')
  const { partner } = prompt
  const submit = async () => {
    pending(true)
    try {
      const result = await api('/teams/' + team + '/handoffs', {
        method: 'POST',
        body: {
          title: '咨询 ' + partner.name,
          summary: summary.trim(),
          budget: 0,
          clientKey: prompt.clientKey,
          offerId: partner.offer.id,
          offerVersion: partner.offer.version,
          returnScope: '仅回传本次问题的答复',
        },
      })
      sent(result)
    } catch (e) {
      fail(e.message)
    } finally {
      pending(false)
    }
  }
  return (
    <Dialog
      title={'咨询 ' + partner.name}
      onClose={() => !busy && close()}
      footer={
        <>
          <Btn disabled={busy} onClick={close}>
            取消
          </Btn>
          <Btn variant="primary" disabled={busy || !summary.trim()} onClick={submit}>
            发送咨询
          </Btn>
        </>
      }
    >
      <div className="stack">
        <span>
          服务 v{partner.offer.version} · {partner.offer.purpose}
        </span>
        <Field label="将共享的问题">
          <textarea rows={4} value={summary} maxLength={4000} onChange={(e) => edit(e.target.value)} />
        </Field>
        <p className="notice">
          仅向对方发送上方问题和发送人信息，不转发引用、附件或群聊记录。咨询不创建任务。
        </p>
        {error && <p role="alert">{error}</p>}
      </div>
    </Dialog>
  )
}

export function useHandoffWaiting(team, revision) {
  const [rows, set] = useState({})
  useEffect(() => {
    if (!team) return
    const controller = new AbortController()
    const { signal } = controller
    const load = () =>
      api('/teams/' + team + '/handoffs/waiting', { signal })
        .then((items) => {
          if (!signal.aborted) set({ team, items })
        })
        .catch(() => {
          if (!signal.aborted) set({})
        })
    load()
    const timer = setInterval(() => {
      if (!document.hidden) load()
    }, 15000)
    window.addEventListener('cimi-handoff-changed', load)
    return () => {
      controller.abort()
      clearInterval(timer)
      window.removeEventListener('cimi-handoff-changed', load)
    }
  }, [team, revision])
  if (!team || rows.team !== team) return new Map()
  return new Map(
    rows.items.map((r) => [
      r.taskId,
      r.status === 'RETURNED' ? '待验收回传' : r.status === 'NEEDS_INFO' ? '待补充' : '等待委托',
    ]),
  )
}
