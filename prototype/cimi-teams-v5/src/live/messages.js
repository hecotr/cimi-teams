import { suggestion } from './suggestions'
import { api, seeded, loadInGroups } from './api'
import { participation } from './participation'
import { ensureTarget } from './directory'
import { commit, emit, flushWorkbench, now, toast } from '../store'
import { followTask } from './tasks'
import { assistantSource, reply } from '../conversation'
import { handleTaskMessage } from '../workData'

const active = new Map()
const cursors = new WeakMap()
const loading = new WeakMap()
const endpoint = (s) => '/conversations/' + s.remoteId + '/messages'

function target(t, s) {
  return s.target === t.main && !s.taskId ? assistantSource(t, s.userId)?.id : s.target
}

async function bind(t, s) {
  const destination = target(t, s)
  if (!s.taskId && s.target === t.main && s.boundTarget && s.boundTarget !== destination)
    throw new Error('助理来源已更换，请新建对话。原会话仅供查看。')
  const address = await ensureTarget(t, destination)
  if (s.taskId) {
    const task = t.tasks.find((q) => q.id === s.taskId)
    if (!task?.conversationId) throw new Error('任务会话尚未就绪，请稍后重试')
    s.remoteId = task.conversationId
  } else if (s.kind === 'public') {
    s.remoteId = address.conversationId
  } else if (!s.remoteId || s.boundTarget !== destination) {
    const channel = await api('/teams/' + address.teamId + '/conversations', {
      method: 'POST',
      body: { name: s.title.slice(0, 64), memberIds: Object.values(address.members) },
    })
    s.remoteId = channel.id
    s.boundTarget = destination
  }
  s.remoteTeamId = address.teamId
  s.remoteMembers = address.members
  return address
}

function toMessage(s, dto) {
  const author = Object.keys(s.remoteMembers || {}).find((id) => s.remoteMembers[id] === dto.senderMemberId)
  const recalled = dto.status === 'RECALLED'
  return {
    id: dto.id,
    remoteId: dto.id,
    seq: dto.seq,
    activationId: dto.activationId,
    author: recalled ? 'system' : author || 'system',
    text: recalled ? '消息已撤回' : dto.contentText || dto.content?.text || dto.content?.markdown || '',
    time: now(dto.createTime),
    quote: !recalled && dto.content?.quote,
    files: !recalled && Array.isArray(dto.content?.files) ? dto.content.files : [],
    refs: !recalled && Array.isArray(dto.content?.refs) ? dto.content.refs : [],
    ...(recalled && { card: null }),
  }
}

async function readNew(s) {
  const first = !cursors.has(s)
  let after = cursors.get(s) ?? 0
  const messages = []
  const receipts = new Map()
  for (;;) {
    const page = await api(endpoint(s) + '?limit=200&afterSeq=' + after)
    messages.push(...page.items)
    for (const [remote, local] of Object.entries(page.clientMessageIds || {})) receipts.set(remote, local)
    const previous = after
    after = page.nextSeq
    if (!page.hasMore || after <= previous) break
  }
  if (first || messages.length) {
    const visible = new Set(messages.map((x) => x.id))
    const stored = new Map(s.messages.filter((m) => m.remoteId).map((m) => [m.remoteId, m]))
    // A reload can fall between IM delivery and the workbench save. Never match by text or file name.
    const pending = new Map(s.messages.filter((m) => !m.remoteId && m.author === 'me').map((m) => [m.id, m]))
    const duplicates = new Set()
    if (first) s.messages = s.messages.filter((m) => !m.remoteId || visible.has(m.remoteId))
    for (const dto of messages) {
      const clientId = receipts.get(dto.id)
      const draft = pending.get(clientId)
      const previous = stored.get(dto.id)
      if (draft && previous) duplicates.add(previous)
      const local = draft || previous
      const message = toMessage(s, dto)
      if (local) Object.assign(local, message, { id: local.id })
      else s.messages.push(message)
      if (clientId && !active.has(s) && (s.running === clientId || (draft && s.stopped === clientId))) {
        s.running = null
        s.stopped = null
        delete s.sendError
      }
    }
    if (duplicates.size) s.messages = s.messages.filter((m) => !duplicates.has(m))
    if (messages.length) s.updated = now(messages.at(-1).createTime)
  }
  cursors.set(s, after)
  return messages.length
}

function pull(s) {
  if (loading.has(s)) return loading.get(s)
  const request = readNew(s).finally(() => loading.delete(s))
  loading.set(s, request)
  return request
}

export async function hydrateHistory(t) {
  const sessions = t.sessions.filter((s) => s.remoteId)
  await loadInGroups(sessions, async (s) => {
    try {
      await pull(s)
    } catch (e) {
      if (e.status !== 403 && e.status !== 404) throw e
      t.sessions = t.sessions.filter((x) => x !== s)
    }
  })
}

export function watchConversation(t, s) {
  if (!s || (!s.remoteId && s.kind !== 'public' && !s.taskId)) return
  if (s.taskId && !t.tasks.find((q) => q.id === s.taskId)?.conversationId) return
  let closed = false
  let timer
  async function refresh() {
    try {
      if (closed || active.has(s)) return
      if (!s.remoteId) await bind(t, s)
      if (!closed && (await pull(s))) emit()
      if (!closed && s.taskId && (await followTask(t, s, () => closed || active.has(s)))) emit()
    } catch (e) {
      if (e.status === 403 || e.status === 404) {
        closed = true
        commit(() => {
          s.messages = []
          s.deleted = true
        })
      }
      toast(e.message)
    } finally {
      if (!closed) timer = setTimeout(refresh, document.hidden ? 12000 : 3000)
    }
  }
  refresh()
  return () => {
    closed = true
    clearTimeout(timer)
  }
}

function recipients(t, s, msg, members) {
  const room = t.rooms.find((r) => r.id === s.target)
  const bots = t.bots.filter((b) => b.status === '已启用' && members[b.id])
  if (/^(收到|好的|谢谢|了解|记录一下|仅记录|无需回复)[！!。\s]*$/.test(msg.text)) return []
  if (room && msg.text.includes('@')) return bots.filter((b) => msg.text.includes('@' + b.name))
  if (room && (s.response || room.response) === '静默') return []
  if (
    room &&
    (s.strategy || room.strategy) === '专家圆桌' &&
    /讨论|分别|各自|评审|对比|大家|怎么看/.test(msg.text)
  )
    return bots
  const preferred = room?.leader || target(t, s)
  return [bots.find((b) => b.id === preferred) ?? bots[0]].filter(Boolean)
}

async function routedToBot(s, msg, signal) {
  const path = '/conversations/' + s.remoteId + '/route-decisions?limit=100'
  for (const wait of [0, 120, 300, 700, 1500]) {
    if (wait) await new Promise((resolve) => setTimeout(resolve, wait))
    const decisions = await api(path, { signal })
    const route = decisions.find((item) => item.messageId === msg.remoteId)
    if (route) return route.targetMemberIds.length > 0
  }
  // Conversation polling also picks up delayed and fast-path replies.
  return false
}

async function awaitOutput(s, msg, signal) {
  const checked = new Set()
  const deadline = Date.now() + 90000
  while (Date.now() < deadline) {
    signal.throwIfAborted()
    await pull(s)
    for (const m of s.messages) {
      if (!m.activationId || m.seq <= msg.seq || checked.has(m.activationId)) continue
      const execution = await api('/activations/' + m.activationId, { signal })
      if (execution.triggers.some((item) => item.triggerRefId === msg.remoteId)) return m
      checked.add(m.activationId)
    }
    await new Promise((resolve) => setTimeout(resolve, 650))
  }
  throw new Error('消息已送达，暂未收到执行结果。可以继续等待或稍后返回。')
}

function markWaiting(s, msg) {
  commit(() => {
    s.running = msg.id
    s.runningMessage = msg.id
    s.stopped = null
    delete s.sendError
  })
}

export async function sendMessage(t, s, msg) {
  if (!msg) return
  const current = active.get(s)
  if (current) {
    // An interrupted wait can still be binding a channel or receiving a send receipt.
    // Resume after it settles so the same draft cannot create two conversations.
    if (current.controller.signal.aborted && !current.next) {
      current.next = msg
      markWaiting(s, msg)
    }
    return
  }
  const operation = new AbortController()
  const pending = { controller: operation, next: null }
  active.set(s, pending)
  markWaiting(s, msg)
  try {
    await flushWorkbench()
    const before = s.remoteId
    const { members } = await bind(t, s)
    if (before !== s.remoteId) {
      // Persist the conversation address before a first send can outlive this page.
      await flushWorkbench({ changed: true })
    }
    const room = t.rooms.find((r) => r.id === s.target)
    const addressed = /@[^\s@]+/.test(msg.text)
    const aside = /^(收到|好的|谢谢|了解|记录一下|仅记录|无需回复)[！!。\s]*$/.test(msg.text)
    const explicit = !room || addressed || seeded
    const mentions = (explicit ? recipients(t, s, msg, members) : []).map((b) => ({
      targetType: 'MEMBER',
      memberId: members[b.id],
    }))
    const silent =
      !mentions.length &&
      (seeded ? !s.taskId : aside || addressed || (s.response || room?.response) === '静默')
    if (!seeded && addressed) {
      for (const person of t.members) {
        if (person.id !== 'me' && members[person.id] && msg.text.includes('@' + person.name)) {
          mentions.push({ targetType: 'MEMBER', memberId: members[person.id] })
        }
      }
    }
    operation.signal.throwIfAborted()
    if (!msg.remoteId) {
      const uploads = msg.files?.filter((f) => f.bytes != null).map(({ name, bytes }) => ({ name, bytes }))
      const sent = await api(endpoint(s) + (uploads?.length ? ':withFiles' : ''), {
        method: 'POST',
        body: {
          clientMsgId: msg.id,
          type: 'TEXT',
          interactionMode: silent && !s.taskId ? 'ASIDE' : 'NORMAL',
          content: {
            text: msg.text,
            ...(!seeded && { participationMode: participation(s.mode) }),
            quote: msg.quote,
            refs: msg.refs,
            files: uploads?.length ? undefined : msg.files?.map(({ id, name, size }) => ({ id, name, size })),
          },
          mentions,
          uploads,
        },
      })
      commit(() => {
        msg.remoteId = sent.id
        msg.seq = sent.seq
        if (!seeded && !msg.card) {
          msg.card = suggestion(t, s, msg)
          if (msg.card?.type === 'memory' && room) {
            const author = t.members.find((item) => item.id === msg.author)
            if (!['owner', 'admin'].includes(author?.role) && room.owner !== msg.author && room.createdBy !== msg.author) {
              msg.card.suggestionId = sent.id
              room.memorySuggestions ??= []
              room.memorySuggestions.unshift({
                id: sent.id, source: s.id, actor: msg.author, text: msg.card.question,
              })
            }
          }
        }
        if (uploads?.length) msg.files = sent.content.files
      })
    }
    if (silent) return
    if (!seeded && s.taskId && !msg.handled) {
      const task = t.tasks.find((q) => q.id === s.taskId)
      if (task) msg.handled = handleTaskMessage(t, task, s, msg)
    }
    if (seeded ? !mentions.length : !(await routedToBot(s, msg, operation.signal))) return
    const output = await awaitOutput(s, msg, operation.signal)
    operation.signal.throwIfAborted()
    if (!seeded) return
    if (s.taskId) {
      const task = t.tasks.find((q) => q.id === s.taskId)
      if (task && !msg.handled) msg.handled = handleTaskMessage(t, task, s, msg)
    } else if (!output.card) {
      output.card = reply(t, s, msg).find((suggestion) => suggestion.card)?.card
    }
  } catch (e) {
    if (!operation.signal.aborted) {
      s.stopped = msg.id
      s.sendError = e.message
    }
  } finally {
    active.delete(s)
    if (pending.next) await sendMessage(t, s, pending.next)
    else commit(() => {
      s.running = null
    })
  }
}

export function stopWaiting(s) {
  const pending = active.get(s)
  if (!pending) return
  pending.next = null
  pending.controller.abort()
}

export async function downloadAttachment(s, message, file) {
  try {
    const blob = await api(endpoint(s) + '/' + message.remoteId + '/attachments/' + file.id, { binary: true })
    const link = document.createElement('a')
    link.href = URL.createObjectURL(blob)
    link.download = file.name
    link.click()
    setTimeout(() => URL.revokeObjectURL(link.href), 1000)
  } catch (error) {
    toast(error.message)
  }
}
