import {
  assert,
  sleep,
  api,
  team,
  room,
  roster,
  bot,
  call,
  body,
  endpoint,
  messages,
  tasks,
  activations,
  verifyOutput,
} from './runtime-api.mjs'
const run = Date.now().toString(36)
const agent = roster.find((m) => m.displayName === '测试工程师') || bot
assert.ok(agent?.id)
const initial = (await tasks()).map((t) => t.id).sort()
const text =
  '复核渠道' + run + '的口径，请保留原始分子分母。\n渠道,有效订单,退货单\n零售,130,9\n批发,46,1\n零售,70,1'
const payload = body(text, 'concurrent-' + run, agent)
console.log('team', team.id, 'conversation', room.id, 'clientMsgId', payload.clientMsgId)
const receipts = await Promise.all(Array.from({ length: 5 }, () => call(endpoint(), payload)))
console.log(
  'receipts',
  JSON.stringify(receipts.map((r) => [r.status, r.code, r.data?.id, r.data?.seq, r.traceId])),
)
const sent = receipts.find((r) => r.code === 'OK')?.data
assert.ok(sent)
const replay = await api(endpoint(), payload)
assert.equal(replay.id, sent.id)
assert.equal(replay.seq, sent.seq)
const { a, msg, triggers } = await verifyOutput(sent)
assert.equal(a.teamMemberId, agent.id)
assert.equal(a.taskId, null)
assert.ok(
  msg.contentText.includes(
    '合计 11 / 246，退货率 4.47%。\n零售 10 / 200，退货率 5.00%\n批发 1 / 46，退货率 2.17%',
  ),
)
await sleep(950)
assert.deepEqual((await tasks()).map((t) => t.id).sort(), initial)
const recent = await messages(room.id, sent.seq - 1)
assert.equal(recent.filter((m) => m.contentText === text).length, 1)
assert.equal(recent.filter((m) => m.senderType === 'AGENT').length, 1)
assert.equal(triggers.length, 1)
const matching = (await activations()).filter((x) => x.id === a.id)
assert.equal(matching.length, 1)
assert.ok(
  receipts.every(
    (r) => r.status === 200 && r.code === 'OK' && r.data.id === sent.id && r.data.seq === sent.seq,
  ),
)
console.log(
  'PASS concurrent and serial replay share one persisted message, one reply and one acknowledgment. No task created.',
)
