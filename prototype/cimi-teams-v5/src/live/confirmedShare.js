import { useRef, useState } from 'react'
import { enqueueMessage, canJoin, isLive } from '../conversation'
import { getApp, toast, uid } from '../store'
import { api, standalone } from './api'

// Attachments are scoped to a single message. Read only checked files as the
// sender and upload new copies. Never send a private attachment ID to a team.
async function copyFile(source, message, file) {
  const path = '/conversations/' + source.remoteId + '/messages/' + message.remoteId
  const blob = await api(path + '/attachments/' + encodeURIComponent(file.id), {
    binary: true,
  })
  if (blob.size > 1048576) throw Error('单个附件不能超过 1 MB')
  const bytes = await new Promise((resolve, reject) => {
    const reader = new FileReader()
    reader.onerror = () => reject(Error('读取附件失败，请重试'))
    reader.onload = () => resolve(reader.result.split(',')[1])
    reader.readAsDataURL(blob)
  })
  return { id: uid(), name: file.name, size: blob.size, bytes }
}

export function useConfirmedShare(t, source, message, card) {
  const locked = useRef(false)
  const [busy, setBusy] = useState(false)
  const destination = () => t.sessions.find((s) => s.target === card.executor && s.kind === 'public')
  const receipt = () => card.requestId && destination()?.messages.find((m) => m.id === card.requestId)
  const permitted = () => {
    const current = getApp()
    const room = t.rooms.find((r) => r.id === card.executor)
    return !!(
      current.t === t &&
      !current.viewer &&
      current.user.id === card.requester &&
      message.author === card.requester &&
      source.userId === card.requester &&
      source.target === t.main &&
      t.sessions.includes(source) &&
      source.messages.includes(message) &&
      message.card === card &&
      message.remoteId &&
      card.requestId &&
      !card.cancelled &&
      !source.deleted &&
      isLive(room) &&
      canJoin(room, current.user.id)
    )
  }
  const send = async (body, refs, fileIds) => {
    if (locked.current || receipt() || !permitted() || !body.trim()) return
    locked.current = true
    setBusy(true)
    try {
      const selected = (message.files || []).filter((file) => fileIds.includes(file.id))
      const references = (message.refs || []).filter((ref) => refs.includes(ref))
      if (selected.length !== fileIds.length || references.length !== refs.length)
        throw Error('原消息的资料已变更，请刷新后重新选择')
      if (selected.length > 8) throw Error('最多选择 8 个附件')
      const files = await Promise.all(selected.map((file) => copyFile(source, message, file)))
      if (files.reduce((n, file) => n + file.size, 0) > 2097152) throw Error('附件总计不能超过 2 MB')
      if (!permitted()) throw Error('原会话或目标团队已不可用，请重新确认')
      if (!receipt()) enqueueMessage(card.executor, body, { refs: references, files }, card.requestId)
    } catch (error) {
      toast(error.message)
    } finally {
      locked.current = false
      setBusy(false)
    }
  }
  if (!standalone) return { busy: false }
  return { busy, send, delivery: receipt(), unavailable: !permitted() }
}
