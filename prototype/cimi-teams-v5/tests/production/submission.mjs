import assert from 'node:assert/strict'
import { api, origin } from './session.mjs'

// Run only in the isolated team created by the channel UI suite.
export async function verifySubmission(page, { team, channel, actor, batch, first, reply, history }) {
  assert.equal(origin, 'https://127.0.0.1:5444')
  const get = (path) => api(page, path)
  const owner = (await get('/teams/' + team.id + '/members')).find((m) => m.userId === actor.id)
  const list = () => get('/tasks?teamId=' + team.id)
  const baseline = await list()
  const checks = []
  for (const fromMessage of [false, true]) {
    const path = fromMessage ? '/messages:toTask' : '/tasks'
    const key = 'publish-' + batch + (fromMessage ? '-message' : '-form')
    const task = {
      title: (fromMessage ? '讨论转任务' : '表单建单') + ' 复核发版记录 ' + batch,
      teamId: team.id,
      businessOwnerMemberId: owner.id,
      acceptorMemberId: owner.id,
      acceptanceMode: 'MANUAL',
      completionCriteria: '发版清单与值班签字相符',
      priority: 'MEDIUM',
      autoStart: false,
    }
    async function submit(input) {
      const response = await page.request.post(origin + '/api/v1' + path, {
        headers: { Origin: origin, 'Idempotency-Key': key },
        data: fromMessage ? { task: input, conversationId: channel, messageIds: [first.id] } : input,
      })
      const body = await response.json()
      return { http: response.status(), code: body.code, id: body.data?.id }
    }
    const attempts = await Promise.all(Array.from({ length: 4 }, () => submit(task)))
    const receipt = await submit(task)
    assert.equal(receipt.code, 'OK')
    assert.ok(receipt.id && attempts.some((x) => x.id === receipt.id))
    for (const attempt of attempts) {
      if (attempt.code === 'COMMON_4091') assert.equal(attempt.http, 409)
      else assert.deepEqual(attempt, receipt)
    }
    const changed = await submit({ ...task, title: task.title + ' 已修改' })
    assert.equal(changed.http, 409)
    assert.equal(changed.code, 'COMMON_4092')
    const created = (await list()).filter((t) => t.title.startsWith(task.title))
    assert.deepEqual(
      created.map((t) => t.id),
      [receipt.id],
    )
    const [record] = created
    assert.equal(record.title, task.title)
    assert.equal(record.status, 'READY')
    assert.ok(record.conversationId && record.conversationId !== channel)
    const evidence = {
      path,
      attempts,
      receipt,
      changed,
      matches: created.length,
      thread: record.conversationId,
    }
    if (fromMessage) {
      const cards = (await history(channel)).filter((m) => m.content?.taskId === record.id)
      assert.equal(cards.length, 1)
      assert.equal(cards[0].content.taskConversationId, record.conversationId)
      const sources = await get('/tasks/' + record.id + '/source-messages')
      assert.deepEqual(
        sources.map((s) => s.messageId),
        [first.id],
      )
      assert.equal(sources[0].contentText, first.content.text)
      const link = () =>
        api(
          page,
          '/messages:linkTask',
          'POST',
          {
            taskId: record.id,
            conversationId: channel,
            messageIds: [reply.id],
          },
          { Origin: origin },
        )
      const [related] = await link()
      assert.ok(related.id)
      assert.equal(related.linkType, 'RELATED')
      assert.equal(related.taskId, record.id)
      assert.equal(related.messageId, reply.id)
      assert.equal((await link())[0].id, related.id)
      Object.assign(evidence, {
        card: cards[0].id,
        source: first.id,
        related: related.id,
        linkedMessage: reply.id,
      })
    }
    checks.push(evidence)
  }
  const after = await list()
  assert.equal(after.length, baseline.length + 2)
  assert.equal(new Set(after.map((t) => t.conversationId)).size, after.length)
  return { before: baseline.length, after: after.length, checks }
}
