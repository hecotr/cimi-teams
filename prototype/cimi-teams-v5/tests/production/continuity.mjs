// Concurrent read consistency for the local, dedicated QA accounts. No traffic leaves 5444.
import assert from 'node:assert/strict'
import { readFile, writeFile } from 'node:fs/promises'
import { setTimeout as wait } from 'node:timers/promises'
import { origin, results, fixture, serviceFetch, serviceId } from './session.mjs'

assert.equal(origin, 'https://127.0.0.1:5444')
assert.equal(process.env.CIMI_URL, origin)
const accounts = ['me', 'lu', 'yan', 'guest']
const started = new Date().toISOString()
const revision = (
  await readFile(new URL('../../../../.trellis/.runtime/teams-acceptance/ready', import.meta.url), 'utf8')
).trim()
const batch = (await readFile(results + 'batch.txt', 'utf8')).trim()
const data = JSON.parse(await readFile(results + '../business/' + batch + '/results.json', 'utf8'))
const { task, version } = data.find((row) => row.label === 'coding')
const { channel, messages } = data.find((row) => row.label === 'chat')
const f = fixture()
const timings = []
const stats = {}
async function query(actor, path, check, expected = 200) {
  const t = performance.now()
  const response = await serviceFetch('/api/v1' + path, actor)
  assert.equal(response.status, expected, path + ' ' + actor)
  if (expected === 200) {
    const result = await response.json()
    assert.equal(result.code, 'OK')
    check(result.data)
  }
  timings.push(performance.now() - t)
  stats[expected] = (stats[expected] || 0) + 1
}
const me = (actor) => query(actor, '/me', (r) => assert.equal(r.id, serviceId(actor)))
// Sign in separately from the concurrent reads. The gateway limits simultaneous authentications.
for (const account of accounts) await me(account)
timings.length = 0
for (const k of Object.keys(stats)) delete stats[k]
const base = '/projects/' + f.projectId
// Keep a small, bounded workload on the acceptance instance. No retries on a failed check.
const rounds = 120
const intervalMs = 1000
const firstRead = performance.now()
for (let i = 0; i < rounds; i++) {
  if (i > 0) await wait(intervalMs)
  await Promise.all([
    ...accounts.map(me),
    query('me', '/tasks/' + task, (r) => assert.equal(r.status, 'COMPLETED')),
    query('me', '/artifact-versions/' + version + ':content', (r) => assert.ok(r.content.trim())),
    query('lu', '/conversations/' + channel + '/messages?limit=100', (r) =>
      assert.ok(r.items.some((x) => messages.includes(x.id))),
    ),
    query('yan', base + '/members', (r) => assert.ok(r.some((x) => x.userId === f.users.reviewer))),
    query('guest', base + '/library', null, 403),
  ])
}
timings.sort((a, b) => a - b)
const percentile = (p) => Math.ceil(timings[Math.ceil(timings.length * p) - 1])
assert.deepEqual(stats, { 200: rounds * 8, 403: rounds })
assert.equal(timings.length, rounds * 9)
const output = {
  revision,
  batch,
  started,
  finished: new Date().toISOString(),
  pass: true,
  accounts: accounts.length,
  rounds,
  intervalMs,
  durationMs: Math.round(performance.now() - firstRead),
  readsPerRound: 9,
  responses: stats,
  p50ms: percentile(0.5),
  p95ms: percentile(0.95),
  maxms: percentile(1),
}
await writeFile(results + 'continuity.json', JSON.stringify(output, null, 2))
console.log('PASS', output)
