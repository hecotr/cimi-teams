import { botVisible, canJoin, isLive, isRoom } from '../conversation'
import { uid } from '../store'

// Only an explicit instruction in the user's own private chat can offer a transfer.
// Match one full team name. A partial or ambiguous name must never select a destination.
function privateAction(t, s, msg, raw) {
  if (s.target !== t.main || s.userId !== msg.author || msg.author !== 'me') return
  const forward = raw.match(/^(?:请|帮我)?(?:转发|转交|分享|发送)(?:给|到|至)\s*(.+)$/s)
  if (forward) {
    const target = forward[1].trim()
    const choices = t.rooms.filter((r) => {
      if (!r.name || !isLive(r) || !canJoin(r, msg.author)) return false
      return [r.name, '《' + r.name + '》', '「' + r.name + '」', '“' + r.name + '”'].some(
        (name) =>
          target.startsWith(name) &&
          (!target.slice(name.length) || /^[\s,，:：。]/.test(target.slice(name.length))),
      )
    })
    if (choices.length !== 1) return
    return {
      type: 'handoff',
      requester: msg.author,
      executor: choices[0].id,
      requestId: uid(),
    }
  }
  const task = raw.match(/^(?:请|帮我)?(?:创建|新建|发起|派个)任务[\s:：,，]*(.+)$/s)
  if (!task?.[1]?.trim() || /^[\s:：,，]+$/.test(task[1]) || /[？?]$/.test(raw)) return
  return {
    type: 'task',
    requester: msg.author,
    executor: s.boundTarget || s.target,
    title: task[1].trim(),
    requestId: uid(),
  }
}

// Suggestions are edits local to the sender. Only confirmation can create a definition or publish a memory.
export function suggestion(t, s, msg) {
  if (s.taskId) return
  const raw = msg.text.trim()
  const memory = raw.match(/^(?:请)?记住[，,：:\s]*(.+)$/s)
  if (memory?.[1]?.trim())
    return {
      type: 'memory',
      question: memory[1].trim(),
      requester: msg.author,
    }
  if (isRoom(t, s.target) && /进度|进展|有哪些任务|谁在做/.test(raw)) return { type: 'progress' }
  if (s.target !== t.main) return
  const action = privateAction(t, s, msg, raw)
  if (action) return action
  const available = t.bots.filter(
    (b) => isLive(b) && b.id !== t.main && !b.memberOnly && botVisible(b, msg.author),
  )
  if (/找(?:一位|个|一下)?|推荐|转交|请教|咨询|联系/.test(raw)) {
    const expert = available
      .filter((b) => b.name && raw.includes(b.name))
      .sort((a, b) => b.name.length - a.name.length)[0]
    if (expert) return { type: 'expert', executor: expert.id }
  }
  const named = raw.match(/(?:名叫|叫做|名为|叫)[“「]?([^，。、“”」\s]+)/)?.[1]
  if (/(组建|创建|新建|组织|组个|召集|建个|成立).*(小队|专家团|teams?|团队|小组)/i.test(raw)) {
    const requested = raw.match(
      /(?:组建|创建|新建|组织|组个|召集|建个|成立)(?:一个|一支|个|一组|由)?([^，。、“”「」\s]{1,20}?(?:专家团|小队|团队|小组))/,
    )?.[1]
    const members = available.filter((b) => raw.includes(b.name)).map((b) => b.id)
    return {
      type: 'room',
      name: named || requested || '协作小队',
      job: raw,
      members,
      strategy: members.length > 1 ? '专家圆桌' : '自动选择',
    }
  }
  if (/(创建|新建|新增|建个|做个|构建|增加|添加|设计).*(bot|助手|专家|智能体|机器人)/i.test(raw)) {
    const topic = raw
      .replace(/^.*?(创建|新建|新增|构建|增加|添加|设计|建个|做个)(一个|一位|个)?(负责)?/, '')
      .replace(/(的)?\s*(bot|机器人|智能体|助手).*$/i, '')
      .trim()
      .slice(0, 16)
    return {
      type: 'bot',
      name: named || (topic || '专业') + '助手',
      job: raw,
      skills: [],
    }
  }
  if (/自动化|每天|每周|每月|定时|工作日/.test(raw))
    return {
      type: 'routine',
      title: raw,
      executor: available.find((b) => raw.includes(b.name))?.id || t.main,
    }
  if (/进度|进展|有哪些任务|任务状态/.test(raw)) return { type: 'progress' }
}
