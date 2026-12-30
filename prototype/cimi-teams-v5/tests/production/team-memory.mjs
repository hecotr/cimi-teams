import assert from 'node:assert/strict'
import { writeFile } from 'node:fs/promises'
import { fixture, results, serviceFetch } from './session.mjs'

const f = fixture()
const key = 'memory-' + Date.now().toString(36)
const path = '/api/v1/projects/' + f.projectId + '/library'
const checks = []
const save = async (user, revision, state, expect, extra = {}) => {
  const response = await serviceFetch(path + '/MEMORY/' + key, user, {
    method: 'PUT',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({
      revision,
      teamId: f.teamId,
      content: { title: '团队记忆', text: '退货采用实付口径', state, ...extra },
    }),
  })
  assert.equal(response.status, expect, JSON.stringify(await response.clone().json()).slice(0, 210))
  if (expect === 200) assert.equal((await response.json()).data.value.revision, revision + 1)
  checks.push({ user, revision, state, expect })
}
await save('lu', 0, '待确认', 200)
await save('lu', 1, '已确认', 403)
await save('guest', 1, '已确认', 403)
await save('me', 1, '已确认', 400, { expiry: '2027-02-30' })
await save('me', 1, '已确认', 200)
await save('me', 1, '已停用', 409)
await save('me', 2, '已确认', 200, { text: '按实付扣除运费' })
await save('me', 3, '已停用', 200, { text: '按实付扣除运费' })
const list = await (await serviceFetch(path, 'lu')).json()
const entries = list.data.filter((x) => x.kind === 'MEMORY' && x.key === key)
assert.deepEqual(
  entries.map((x) => x.value.content.state),
  ['已停用', '已确认', '已确认', '待确认'],
)
assert.equal(entries[1].value.content.text, '按实付扣除运费')
assert.equal((await serviceFetch(path, 'guest')).status, 403)
await writeFile(
  results + 'team-memory.json',
  JSON.stringify({ key, checks, versions: entries.length, guest: 403 }, null, 2),
)
console.log('PASS', key, entries.length, checks.length)
