// Only the worker in the disposable restore environment can be paused.
import { execFileSync } from 'node:child_process'
import { readFile, writeFile } from 'node:fs/promises'
import assert from 'node:assert/strict'
import { results, origin } from './session.mjs'

assert.equal(process.env.CIMI_DRILL, '1')
assert.equal(origin, 'https://127.0.0.1:5445')
assert.equal(process.env.CIMI_URL, origin)
const { api, room, endpoint, body, messages, sleep, verifyOutput, tasks } = await import('../runtime-api.mjs')
const location = new URL('../../../../.trellis/.runtime/teams-restore/', import.meta.url)
const read = async (name) => (await readFile(new URL(name, location), 'utf8')).trim()
const revision = await read('ready')
assert.match(revision, /^\d{8}-\d{6}\.\w+$/)
assert.match(await read('restored'), /teams-backups\/acceptance-/)
const parent = Number(await read('run.pid'))
assert.ok(Number.isInteger(parent) && parent > 1)
const ps = (...args) => execFileSync('ps', args, { encoding: 'utf8' }).trim()
assert.match(ps('-p', String(parent), '-o', 'command='), /production\/run.sh restore/)
const children = ps('-ax', '-o', 'ppid=,pid=,command=')
  .split('\n')
  .map((line) => line.trim().match(/^(\d+)\s+(\d+)\s+(.*)$/))
  .filter(
    (child) =>
      child && Number(child[1]) === parent && child[3].endsWith('/' + revision + '/worker/dist/main.js'),
  )
assert.equal(children.length, 1)
const pid = Number(children[0][2])
const before = (await tasks()).map((x) => x.id).sort()
const key = 'recovery-' + Date.now().toString(36)
const payload = body('核对交接单 ' + key + ' 的退货率\n门店,有效订单,退货单\n华东,120,6\n华南,80,2', key)
const report = { revision, origin, started: new Date().toISOString(), pass: false }
let accepted
process.kill(pid, 'SIGSTOP')
try {
  await sleep(200)
  assert.ok(ps('-p', String(pid), '-o', 'state=').includes('T'))
  accepted = await api(endpoint(), payload)
  report.accepted = accepted.id
  assert.equal((await api(endpoint(), payload)).id, accepted.id)
  await sleep(2400)
  const rows = await messages(room.id, accepted.seq - 1)
  assert.equal(rows.filter((x) => x.id === accepted.id).length, 1)
  assert.equal(rows.filter((x) => x.senderType === 'AGENT').length, 0)
  report.beforeResume = { copies: 1, replies: 0 }
} finally {
  process.kill(pid, 'SIGCONT')
  report.resumed = new Date().toISOString()
}
const { a, msg, triggers } = await verifyOutput(accepted)
assert.match(msg.contentText, /8 \/ 200，退货率 4.00%/)
assert.equal(triggers.length, 1)
await sleep(900)
const after = await messages(room.id, accepted.seq - 1)
assert.equal(after.filter((x) => x.senderType === 'AGENT').length, 1)
assert.equal(after.filter((x) => x.id === accepted.id).length, 1)
assert.deepEqual((await tasks()).map((x) => x.id).sort(), before)
report.afterResume = { copies: 1, replies: 1, id: msg.id, activation: a.id, rate: '4.00%', status: a.status }
report.finished = new Date().toISOString()
report.pass = true
await writeFile(results + 'interruption.json', JSON.stringify(report, null, 2))
console.log('PASS worker interruption, one reply after recovery')
