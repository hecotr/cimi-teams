// Run only against the disposable dispatch project created by the matching acceptance build.
import assert from 'node:assert/strict'
import { request } from 'playwright-core'
import { mkdir, readFile, rename, writeFile } from 'node:fs/promises'
import { setTimeout as sleep } from 'node:timers/promises'
import { origin, results } from './session.mjs'

const [action, snapshot] = process.argv.slice(2)
const restore = process.env.CIMI_DRILL === '1'
assert.equal(origin, process.env.CIMI_URL)
assert(['prepare', 'verify', '--readback'].includes(action))
assert(action === 'prepare' ? !restore && snapshot === undefined : !!snapshot)
const accountRoot = new URL('../../../../.trellis/.runtime/teams-acceptance/initial/', import.meta.url)
const output = results + 'checks/queue-recovery.json'
await mkdir(results + 'checks', { recursive: true })
const json = async (file) => JSON.parse(await readFile(file, 'utf8'))
const dispatch = await json(results + 'dispatch.json')
assert(dispatch.pass && dispatch.origin === 'https://127.0.0.1:5444')
assert.match(dispatch.batch, /^quota[a-z0-9]+$/)
const batch = (await readFile(results + 'batch.txt', 'utf8')).trim()
const { revision, project } = dispatch
const team = dispatch.receipts.at(-1).team
const username = dispatch.batch + 'a'
const path = '/projects/' + project + '/dispatch'
const key = restore ? 'restored' : 'restarted'
const now = () => new Date().toISOString()
const jar = await request.newContext({ ignoreHTTPSErrors: true, extraHTTPHeaders: { Origin: origin } })
const api = async (url, method = 'GET', data) => {
  const response = await jar.fetch(origin + '/api/v1' + url, { method, data })
  const body = await response.json()
  assert.equal(body.code, 'OK', method + ' ' + url + ' ' + response.status() + ' ' + body.code)
  return body.data
}
let evidence
const save = async () => {
  await writeFile(output + '.tmp', JSON.stringify(evidence, null, 2) + '\n')
  await rename(output + '.tmp', output)
}
async function until(label, read) {
  for (let i = 0; i < 120; i++) {
    const row = await read()
    if (row) return row
    await sleep(250)
  }
  throw Error('等待超时 ' + label)
}
const messages = async () =>
  (await api('/conversations/' + evidence.channel + '/messages?afterSeq=' + evidence.seq)).items.filter(
    (m) => m.senderType === 'AGENT',
  )
const change = async (limits, version) => {
  const saved = await api(path, 'PUT', { ...limits, version })
  assert.deepEqual(saved, { ...limits, version: version + 1 })
  return saved
}
function idle(state) {
  assert(state.canManage)
  assert.deepEqual(
    [state.waiting, state.usage.running, state.usage.reserved, state.queue.length],
    [0, 0, 0, 0],
  )
}
const activations = async () => (await api('/teams/' + team + '/activations?limit=200')).map((a) => a.id)
async function verifyHeld(state) {
  assert.equal(state.blocked, 'WORKSPACE_TURNS')
  assert.deepEqual(
    [state.waiting, state.usage.running, state.usage.reserved, state.queue.length],
    [1, 0, 0, 1],
  )
  assert.equal(state.queue[0].teamId, team)
  assert.equal(state.queue[0].cause, 'WORKSPACE_TURNS')
  assert.deepEqual(state.limits, evidence.limited)
  assert.deepEqual(state.usage, evidence.exhausted.usage)
  assert.deepEqual((await activations()).sort(), evidence.priorActivations)
  assert.equal((await messages()).length, 0)
}
async function prepare() {
  const before = await api(path)
  if (before.waiting) {
    // A browser check or a pre-backup restart can leave this exact request ready for the drill.
    evidence = await json(output)
    assert.deepEqual(
      [evidence.dispatchBatch, evidence.batch, evidence.revision, evidence.project, evidence.team],
      [dispatch.batch, batch, revision, project, team],
    )
    assert(!evidence.snapshot && !evidence.pass && evidence.queueId === before.queue[0].id)
    await verifyHeld(before)
    console.log('PASS rechecked queued request before backup', evidence.queueId)
    return
  }
  idle(before)
  assert.equal(before.blocked, null)
  assert.equal(before.limits.turns, null)
  const channel = (await api('/conversations?type=TEAM_CHANNEL&teamId=' + team)).find(
    (c) => c.defaultChannel,
  )
  const leader = (await api('/teams/' + team + '/members')).find(
    (m) => m.memberType === 'AGENT' && m.leader,
  )
  assert(channel && leader)
  const previous = await api('/activations/' + dispatch.receipts.at(-1).activation)
  assert.equal(previous.activation.status, 'SUCCEEDED')
  assert.equal(previous.activation.finalMessageId, dispatch.receipts.at(-1).reply)
  evidence = {
    pass: false,
    batch,
    revision,
    dispatchBatch: dispatch.batch,
    project,
    team,
    channel: channel.id,
    priorActivations: (await activations()).sort(),
    before,
    started: now(),
    expected: '合计 17 / 100，退货率 17.00%',
    checks: [],
    copies: {},
  }
  let held
  try {
    held = await change({ ...before.limits, period: 'TOTAL', turns: 1 }, before.limits.version)
    evidence.limited = held
    evidence.exhausted = await api(path)
    assert.equal(evidence.exhausted.blocked, 'WORKSPACE_TURNS')
    assert(evidence.exhausted.usage.settled.turns >= 1)
    idle(evidence.exhausted)
    const question = await api('/conversations/' + channel.id + '/messages', 'POST', {
      clientMsgId: 'recovery-' + dispatch.batch + '-' + Date.now().toString(36),
      type: 'TEXT',
      interactionMode: 'NORMAL',
      content: {
        text: '恢复演练 ' + dispatch.batch + ' 核算退货率\n门店,有效订单,退货单\n南湖,60,12\n东港,40,5',
      },
      mentions: [{ targetType: 'MEMBER', memberId: leader.id }],
    })
    evidence.question = question.id
    evidence.seq = question.seq
    const queued = await until('额度耗尽后的正式消息排队', async () => {
      const s = await api(path)
      return s.waiting === 1 && s
    })
    await verifyHeld(queued)
    evidence.queueId = queued.queue[0].id
    evidence.queued = queued
    evidence.checks.push({ name: '备份前仅一条消息排队，无执行占位和回复', at: now(), pass: true })
    await save()
    console.log('PASS queued before backup', evidence.queueId)
  } catch (error) {
    if (held) await change(before.limits, held.version)
    throw error
  }
}
async function verify() {
  evidence = await json(output)
  assert.deepEqual(
    [evidence.dispatchBatch, evidence.batch, evidence.revision, evidence.project, evidence.team],
    [dispatch.batch, batch, revision, project, team],
  )
  assert.equal(evidence.snapshot ?? snapshot, snapshot)
  if (restore) assert(evidence.copies.restarted?.pass)
  const saved = evidence.copies[key]
  if (action === '--readback') assert(evidence.pass && saved?.pass && evidence.snapshot === snapshot)
  const state = await api(path)
  let resumed
  if (!saved) {
    await verifyHeld(state)
    assert.equal(state.queue[0].id, evidence.queueId)
    assert.deepEqual(state.queue, evidence.queued.queue)
    resumed = await change(evidence.before.limits, state.limits.version)
  } else {
    assert(saved.pass)
    resumed = saved.resumed
  }
  const answer = await until('队列释放后正式回复', async () => (await messages())[0])
  assert(answer.activationId && answer.contentText?.includes(evidence.expected))
  const run = await until('正式执行成功', async () => {
    const d = await api('/activations/' + answer.activationId)
    return d.activation.status === 'SUCCEEDED' && d
  })
  const a = run.activation
  assert.equal(a.finalMessageId, answer.id)
  assert.equal(a.attempt, 1)
  assert.equal(a.teamId, team)
  assert(run.triggers.some((t) => t.id === evidence.queueId && t.triggerRefId === evidence.question))
  await sleep(600)
  const after = await api(path)
  idle(after)
  assert.deepEqual(after.limits, resumed)
  assert.deepEqual(resumed, { ...evidence.before.limits, version: evidence.limited.version + 1 })
  assert.equal((await messages()).length, 1)
  const newRuns = (await activations()).filter((id) => !evidence.priorActivations.includes(id))
  assert.deepEqual(newRuns, [a.id])
  const before = evidence.before
  if (
    before.limits.period === 'TOTAL' ||
    before.checkedAt.slice(0, 10) === after.checkedAt.slice(0, 10)
  ) {
    assert.equal(after.usage.settled.turns, before.usage.settled.turns + 1)
  }
  const receipt = {
    reply: answer.id,
    activation: a.id,
    worker: a.workerId,
    attempt: a.attempt,
    triggerId: evidence.queueId,
    question: evidence.question,
    expected: evidence.expected,
    executions: newRuns.length,
    replies: 1,
    status: a.status,
    activeMs: a.activeExecMs,
  }
  if (saved) {
    assert.deepEqual(saved.receipt, receipt)
    saved.readback = { at: now(), after, receipt }
  } else {
    evidence.snapshot = snapshot
    evidence.copies[key] = { pass: true, origin, at: now(), queued: state, resumed, after, receipt }
    evidence.checks.push({
      name: (restore ? '备份恢复后' : '重新登录后') + '核对同一队列与账本，恢复限额后只回复一次',
      pass: true,
      at: now(),
    })
  }
  evidence.pass = !!(evidence.copies.restarted?.pass && evidence.copies.restored?.pass)
  await save()
  console.log('PASS queue recovery', key, evidence.queueId, receipt.activation, action)
}
try {
  const password = (await readFile(new URL(username + '.txt', accountRoot), 'utf8')).trim()
  const login = await jar.post(origin + '/auth/login', { form: { username, password }, maxRedirects: 0 })
  assert.equal(login.status(), 303)
  const status = await (await jar.get(origin + '/auth/status')).json()
  assert.equal(status.mode, restore ? 'restore' : 'acceptance')
  assert.equal(status.revision, revision)
  const user = await api('/me')
  assert.equal(user.username, username)
  assert((await api('/projects')).some((x) => x.id === project && x.ownerUserId === user.id))
  assert(
    (await api('/teams?scope=MINE&projectId=' + project)).some(
      (t) => t.id === team && t.projectId === project,
    ),
  )
  if (action === 'prepare') await prepare()
  else await verify()
} catch (error) {
  console.error('FAIL queue recovery', action, key, error.message.split('\n')[0].slice(0, 200))
  process.exitCode = 1
} finally {
  await jar.post(origin + '/auth/logout').catch(() => {})
  await jar.dispose()
}
