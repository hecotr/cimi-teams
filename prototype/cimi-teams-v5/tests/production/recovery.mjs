import assert from 'node:assert/strict'
import { readFile } from 'node:fs/promises'
import { origin, results, fixture, serviceFetch } from './session.mjs'
import { verify } from '../readback.mjs'

assert.equal(origin, process.env.CIMI_URL)
const batch = (await readFile(results + 'batch.txt', 'utf8')).trim()
assert.match(batch, /^[a-z0-9]+$/)
const read = async (name) => JSON.parse(await readFile(results + name + '.json', 'utf8'))
const get = async (path, who = 'me') => {
  const response = await serviceFetch('/api/v1' + path, who)
  assert.equal(response.status, 200, path)
  const { code, data } = await response.json()
  assert.equal(code, 'OK')
  return data
}
await verify(await read('../business/' + batch + '/results'))
const failure = await read('failure')
const operations = (await get('/tasks/' + failure.task + '/change-logs')).map((x) => x.operation)
for (const key of ['FAIL', 'RETRY']) assert.equal(operations.filter((op) => op === key).length, 1)
const library = '/projects/' + fixture().projectId + '/library'
const rows = await get(library, 'lu')
const goal = await read('goal')
const revisions = rows.filter((x) => x.kind === 'GOAL' && x.key === goal.id).map((x) => x.value.revision)
assert.deepEqual(revisions, [4, 3, 2, 1])
const memory = await read('team-memory')
const states = rows
  .filter((x) => x.kind === 'MEMORY' && x.key === memory.key)
  .map((x) => x.value.content.state)
assert.deepEqual(states, ['已停用', '已确认', '已确认', '待确认'])
assert.equal((await serviceFetch('/api/v1' + library, 'guest')).status, 403)
console.log(
  'PASS',
  JSON.stringify({
    origin,
    batch,
    task: failure.task,
    operations,
    goal: goal.id,
    revisions,
    memory: memory.key,
    states,
    guest: 403,
  }),
)
