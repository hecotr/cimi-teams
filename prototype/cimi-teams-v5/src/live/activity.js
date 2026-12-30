import { attentionItems } from './attention.js'
import { useEffect, useState } from 'react'
import { api, live } from './api'
import { allowedSession, canOpenInWorkspace, getApp, go, openTeamTask, switchTeam, toast } from '../store'

export function useUnread(modal) {
  const [count, setCount] = useState(0)
  useEffect(() => {
    if (!live) return
    let closed = false
    const check = () =>
      api('/me/notifications/unread-count')
        .then((result) => {
          if (!closed) setCount(result.unreadCount)
        })
        .catch(() => {
          if (!closed) setCount(0)
        })
    check()
    const timer = setInterval(check, 30000)
    return () => {
      closed = true
      clearInterval(timer)
    }
  }, [modal])
  return count > 0
}

function openMessage(t, session, id) {
  const room = t.rooms.some((r) => r.id === session.target)
  go(
    room ? 'room' : session.target === t.main ? 'main' : 'bot',
    session.target,
    session.kind === 'public' ? '' : session.id,
  )
  requestAnimationFrame(() => {
    const row = document.querySelector('[data-message="' + CSS.escape(id) + '"]')
    if (!row) return
    row.scrollIntoView({ block: 'center' })
    row.classList.add('located')
    setTimeout(() => row.classList.remove('located'), 2100)
  })
}

export function useServerResults(notify, query, t) {
  const [rows, setRows] = useState([])
  useEffect(() => {
    if (!live) return
    setRows([])
    if (!notify && !query.trim()) return
    const controller = new AbortController()
    const path = notify ? '/me/notifications' : '/search?q=' + encodeURIComponent(query.trim().slice(0, 128))
    const timer = setTimeout(
      async () => {
        try {
          const result = await api(path, { signal: controller.signal })
          if (controller.signal.aborted) return
          if (notify) {
            setRows(
              result.items.map((notice) => ({
                type: notice.read ? '已读' : '未读',
                label: notice.title,
                desc: notice.body,
                action: async () => {
                  try {
                    await api('/me/notifications/' + notice.id + ':read', { method: 'POST' })
                    for (const workspace of getApp().db.teams) {
                      const task =
                        notice.refType === 'TODO'
                          ? attentionItems(workspace.tasks).find(
                              (q) =>
                                q.decisionId === notice.refId &&
                                q.todos?.some((item) => item.id === notice.refId),
                            )
                          : workspace.tasks.find((q) => q.remoteId === notice.refId)
                      if (!task || !canOpenInWorkspace(workspace, task)) continue
                      if (workspace !== getApp().t) switchTeam(workspace.id)
                      openTeamTask(task, task.acceptance?.id === notice.refId ? 'verify' : 'graph')
                      return
                    }
                    go('attention')
                    if (notice.refType === 'TODO') toast('这条待办已变更。请刷新确认最新处理人和状态。')
                  } catch (error) {
                    toast(error.message)
                  }
                },
              })),
            )
          } else {
            const hits = []
            for (const item of result) {
              if (item.kind !== 'MESSAGE') continue
              const session = t.sessions.find(
                (s) => s.remoteId === item.conversationId && allowedSession(t, s),
              )
              if (session)
                hits.push({
                  type: '消息',
                  label: item.label,
                  desc: session.title,
                  avatar: session.target,
                  action: () => openMessage(t, session, item.id),
                })
            }
            setRows(hits)
          }
        } catch (error) {
          if (!controller.signal.aborted) toast(error.message)
        }
      },
      notify ? 0 : 240,
    )
    return () => {
      controller.abort()
      clearTimeout(timer)
    }
  }, [notify, query, t])
  return rows
}
