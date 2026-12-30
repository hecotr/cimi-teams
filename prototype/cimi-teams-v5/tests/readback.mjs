import { origin, serviceFetch } from './production/session.mjs'
import assert from 'node:assert/strict'
import { readFile } from 'node:fs/promises'
import { pathToFileURL } from 'node:url'
import { app } from './delivery-steps.mjs'

async function get(path, user = 'me', binary = false) {
  assert.ok(path.startsWith('/'))
  const response =
    app === origin
      ? await serviceFetch('/api/v1' + path, user)
      : await fetch(app + '/api/v1' + path, { headers: { 'X-Cimi-Local-User': user } })
  assert.equal(response.status, 200, path)
  if (binary) return response.text()
  const result = await response.json()
  assert.equal(result.code, 'OK', path)
  return result.data
}

export async function verify(results) {
  const expected = [
    'library',
    'chat',
    'analytics',
    'approval',
    'coding',
    'handoff',
    'collaboration',
    'rework',
    'routine',
    'directory',
  ]
  assert.deepEqual(
    results.map((row) => row.label),
    expected,
  )
  const { library, chat, analytics, directory, routine, approval, handoff, rework } = Object.fromEntries(
    results.map((row) => [row.label, row]),
  )
  const versions = (await get(library.path, 'lu')).filter((row) => row.key === library.key)
  assert.deepEqual(
    versions.map((row) => row.value.revision),
    [2, 1],
  )
  const attachment = await get(
    '/conversations/' + chat.channel + '/messages/' + chat.messages[1] + '/attachments/0',
    'me',
    true,
  )
  assert.match(attachment, /09:12 积压归零/)
  const queried = (await get('/activations/' + analytics.activation)).activation
  assert.equal(queried.finalMessageId, analytics.reply)
  assert.equal(queried.status, 'SUCCEEDED')
  const tasks = results.filter((row) => row.task)
  assert.equal(new Set(tasks.map((row) => row.task)).size, 6)
  for (const row of tasks) {
    const base = '/tasks/' + row.task
    const current = await get(base)
    assert.equal(current.status, 'COMPLETED', row.label)
    const [latest] = await get(base + '/acceptance-records')
    assert.equal(latest.status, 'PASSED')
    assert.deepEqual(latest.artifactVersionIds, [row.version])
    const version = await get('/artifact-versions/' + row.version + ':content')
    assert.ok(version.content?.trim(), row.label)
    if (row === handoff) {
      const file = await get(
        '/conversations/' + current.conversationId + '/messages/' + handoff.file + '/attachments/0',
        'me',
        true,
      )
      assert.equal(file, version.content)
    }
    if (row === rework) {
      const old = await get('/artifact-versions/' + row.rejected + ':content')
      assert.ok(old.content && version.content.startsWith(old.content))
      assert.notEqual(old.content, version.content)
    }
    if (row === approval) {
      const graph = await get(base + '/graph')
      assert.equal(graph.tasks.length, 1 + row.nodes)
      assert.equal(graph.dependencies.length, row.dependencies)
      assert.ok(graph.tasks.every((item) => item.status === 'COMPLETED'))
    }
    if (row === routine) {
      const execution = (await get('/activations/' + row.activation)).activation
      assert.equal(execution.status, 'SUCCEEDED')
      assert.equal(execution.taskId, row.task)
      assert.match(version.content, /1 笔订单有多条成功支付记录/)
    }
  }
  assert.equal((await get('/projects/' + directory.project)).status, 'ARCHIVED')
  console.log(
    'PASS verified ten scenarios from persisted service records, including six completed tasks and seven artifact versions',
  )
}
if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  const run = process.argv[2]
  assert.ok(run && /^[a-z0-9]+$/.test(run), '请提供业务验收输出的批次编号')
  await verify(JSON.parse(await readFile('test-results/business/' + run + '/results.json', 'utf8')))
}
