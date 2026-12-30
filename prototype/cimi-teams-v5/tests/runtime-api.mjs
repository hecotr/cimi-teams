import { origin, serviceFetch, serviceId } from './production/session.mjs'
const production = process.env.CIMI_URL === origin
async function serviceRequest(url, options) {
  if (!production) return fetch(url, options)
  const { 'X-Cimi-Local-User': user, ...headers } = options.headers
  return serviceFetch(url, user, { ...options, headers })
}
// Verify the complete local path through the Java API and the worker acknowledgment.
import assert from 'node:assert/strict'
import { readFile } from 'node:fs/promises'
import { setTimeout as sleep } from 'node:timers/promises'
export { assert, sleep }
const base = (process.env.CIMI_URL || 'http://127.0.0.1:5186') + '/api/v1'
export async function call(path, body, user = 'me', key) {
  const response = await serviceRequest(base + path, {
    method: body ? 'POST' : 'GET',
    headers: {
      'X-Cimi-Local-User': user,
      'Content-Type': 'application/json',
      ...(key ? { 'Idempotency-Key': key } : {}),
    },
    body: body && JSON.stringify(body),
  })
  const { code, message, data, traceId } = await response.json()
  return { status: response.status, code, message, traceId, data }
}
export async function api(path, body, user, key) {
  const res = await call(path, body, user, key)
  assert.equal(res.code, 'OK', path + ' ' + JSON.stringify(res).slice(0, 240))
  return res.data
}
export async function waitFor(check, timeout = 20000) {
  const deadline = Date.now() + timeout
  while (Date.now() < deadline) {
    const found = await check()
    if (found) return found
    await sleep(320)
  }
  throw Error('timed out ' + check)
}
export const team = (await api('/teams')).find((t) => t.clientKey === (production ? 'sales' : 'platform'))
assert.ok(team, '请先运行 test:business 初始化本地团队')
const rooms = (await api('/conversations?teamId=' + team.id + '&type=TEAM_CHANNEL')).filter(
  (c) => c.defaultChannel,
)
assert.equal(rooms.length, 1)
export const room = rooms[0]
export const roster = await api('/teams/' + team.id + '/members')
export const human = roster.find((m) => m.userId === (production ? serviceId('me') : 'me'))
export const bot = roster.find((m) => m.leader)
export const tasks = () => api('/tasks?teamId=' + team.id)
export const activations = () => api('/teams/' + team.id + '/activations')
export const endpoint = (cid = room.id) => '/conversations/' + cid + '/messages'
export const messages = async (cid = room.id, seq = 0) =>
  (await api(endpoint(cid) + '?limit=200&afterSeq=' + seq)).items
export const body = (text, id, agent = bot) => ({
  clientMsgId: id,
  type: 'TEXT',
  interactionMode: agent ? 'NORMAL' : 'ASIDE',
  content: { text },
  mentions: agent ? [{ targetType: 'MEMBER', memberId: agent.id }] : [],
})
export async function verifyAck(id) {
  const d = await waitFor(async () => {
    const d = await api('/activations/' + id)
    return d.triggers.length && d.triggers.every((t) => t.status === 'DONE') && d
  })
  const { activation: a, timeline, triggers } = d
  assert.equal(a.status, 'SUCCEEDED')
  assert.deepEqual(
    timeline.map((x) => x.status),
    ['CLAIMED', 'SUBMITTED', 'RUNNING', 'SUCCEEDED'],
  )
  assert.ok(triggers.length)
  assert.ok(triggers.every((t) => t.activationId === a.id && t.teamMemberId === a.teamMemberId))
  const logged = await waitFor(async () => {
    const text = await readFile(
      new URL(
        '../../../.trellis/.runtime/' + (production ? (process.env.CIMI_DRILL === '1' ? 'teams-restore/logs' : 'teams-acceptance/logs') : 'v5-local') + '/worker.log',
        import.meta.url,
      ),
      'utf8',
    )
    return text.split('\n').find((line) => line.includes(id) && line.includes('turn.acked'))
  })
  const log = JSON.parse(logged)
  assert.equal(log.ack, 'DONE')
  assert.equal(log.driver, production ? 'teams' : 'local')
  assert.equal(log.finalMessageId, a.finalMessageId)
  const msg = (await messages(a.taskId ? (await api('/tasks/' + a.taskId)).conversationId : room.id)).find(
    (m) => m.id === a.finalMessageId,
  )
  assert.equal(msg.activationId, a.id)
  assert.equal(msg.senderMemberId, a.teamMemberId)
  assert.equal(msg.draftId, a.draftId)
  assert.equal(msg.attempt, a.attempt)
  console.log(
    JSON.stringify({
      ack: log,
      taskId: a.taskId,
      agent: a.teamMemberId,
      triggers: triggers.map((t) => [t.id, t.triggerType, t.triggerRefId]),
      contentText: msg.contentText,
    }),
  )
  return { a, msg, triggers }
}
export async function verifyOutput(sent) {
  const out = await waitFor(async () => {
    for (const m of await messages(sent.conversationId, sent.seq)) {
      if (m.senderType !== 'AGENT' || !m.activationId) continue
      const info = await api('/activations/' + m.activationId)
      if (info.triggers.some((t) => t.triggerRefId === sent.id)) return m
    }
  })
  const ack = await verifyAck(out.activationId)
  assert.ok(ack.triggers.some((t) => t.triggerRefId === sent.id))
  return ack
}
