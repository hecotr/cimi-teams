import assert from 'node:assert/strict'
import { writeFile } from 'node:fs/promises'
import { fixture, origin, results, serviceFetch } from './session.mjs'

assert.equal(origin, 'https://127.0.0.1:5444')
const f = fixture()
const run = 'lifecycle-' + Date.now().toString(36)
const report = {
  origin,
  run,
  teamId: f.teamId,
  startedAt: new Date().toISOString(),
  checks: [],
  receipts: [],
  states: [],
  limitations: [
    '使用三个独立测试账号核对任务服务。未切换团队策略来验证用户确认、Leader Bot 决定及 Agent 局部或全局调整的权限矩阵。',
    '未核验 UI、个人草稿、独立子任务拆出、分支局部重验和外部事件等待。',
  ],
}
const save = () => writeFile(results + 'lifecycle.json', JSON.stringify(report, null, 2) + '\n')
const task = (t) => '/tasks/' + t.id
async function call(path, user = 'me', method = 'GET', data, key) {
  const response = await serviceFetch('/api/v1' + path, user, {
    method,
    headers: { 'Content-Type': 'application/json', ...(key ? { 'Idempotency-Key': run + '-' + key } : {}) },
    body: JSON.stringify(data),
  })
  const { code, data: value, message } = await response.json()
  if (method !== 'GET' || !response.ok)
    report.receipts.push({
      user,
      method,
      path,
      status: response.status,
      code,
      task: value?.task?.id || value?.id,
      version: value?.task?.version ?? value?.version,
    })
  return { status: response.status, code, value, message }
}
async function api(...args) {
  const result = await call(...args)
  assert.equal(result.code, 'OK', [args[0], result.status, result.code, result.message].join(' '))
  return result.value
}
const post = (path, data, user = 'me', key) => api(path, user, 'POST', data, key)
const action = (t, name, fields = {}, user) =>
  post(task(t) + ':' + name, { expectedVersion: t.version, ...fields }, user)
const state = (t, user = 'yan') => api(task(t), user)
const graph = (t) => api(task(t) + '/graph', 'lu')
const logs = (t) => api(task(t) + '/change-logs', 'yan')
function recordState(
  action,
  { id, version, status, paused, pausedAt, pausedReason, blockedReason, cancelReason },
) {
  report.states.push({
    action,
    id,
    version,
    status,
    paused,
    pausedAt,
    pausedReason,
    blockedReason,
    cancelReason,
  })
}
async function denied(path, data, code, user = 'me', method = 'POST') {
  const res = await call(path, user, method, data)
  assert.equal(res.code, code, path + ' ' + res.code + ' ' + res.message)
  assert.equal(res.status, Number(code.split('_')[1].slice(0, 3)))
  return res.code
}
async function check(pr, action, verify) {
  const row = { pr, action }
  try {
    row.evidence = await verify()
    row.status = 'passed'
  } catch (error) {
    row.status = 'failed'
    row.error = error.message.slice(0, 340)
    process.exitCode = 1
    console.error(error.stack.split('\n').slice(0, 8).join('\n'))
  }
  console.log(row.status, pr, action)
  report.checks.push(row)
  await save()
}

try {
  const roster = await api('/teams/' + f.teamId + '/members')
  const member = (role) => roster.find((m) => m.userId === f.users[role]).id
  const create = (subject, autoStart, key) =>
    post(
      '/tasks',
      {
        teamId: f.teamId,
        title: run + ' ' + subject,
        description: '仅核对本机订单台账',
        completionCriteria: '差额归零',
        priority: 'MEDIUM',
        acceptanceMode: 'SELF',
        businessOwnerMemberId: member('owner'),
        acceptorMemberId: member('reviewer'),
        autoStart,
      },
      'me',
      key,
    )
  const root = await create('支付重复入账核对', false, 'reconcile')
  const side = await create('核对独立的运费差异', true, 'shipping')
  report.roots = [root.id, side.id]
  await check(
    'PR20/PR23',
    '先讨论和直接启动，两个任务分别使用独立会话及文件区，重复提交复用原任务',
    async () => {
      assert.equal(root.status, 'READY')
      assert.equal(side.status, 'IN_PROGRESS')
      assert.equal((await create('支付重复入账核对', false, 'reconcile')).id, root.id)
      assert.ok(root.workspaceId && side.workspaceId)
      assert.notEqual(root.workspaceId, side.workspaceId)
      assert.equal(new Set([root.conversationId, side.conversationId, f.channelId]).size, 3)
      const messages = []
      for (const t of [root, side]) {
        const path = '/conversations/' + t.conversationId + '/messages'
        const msg = await post(
          path,
          {
            clientMsgId: run + '-' + t.id,
            type: 'TEXT',
            interactionMode: 'NORMAL',
            mentions: [],
            content: { text: '本单复核范围 ' + t.title },
          },
          'lu',
        )
        messages.push(msg.id)
        assert.equal(msg.conversationId, t.conversationId)
      }
      for (const [i, t] of [root, side].entries()) {
        const data = await api('/conversations/' + t.conversationId + '/messages', 'yan')
        assert.ok(data.items.some((m) => m.id === messages[i] && m.contentText.includes(t.title)))
        assert.ok(!data.items.some((m) => m.id === messages[1 - i]))
      }
      return {
        messages,
        conversations: [root.conversationId, side.conversationId],
        workspaces: [root.workspaceId, side.workspaceId],
      }
    },
  )
  const started = await action(root, 'start')
  await check('PR20', '在途变更包含目标、范围、成功条件和优先级，其他成员回读前后差异及决定人', async () => {
    assert.equal(started.status, 'IN_PROGRESS')
    const patch = {
      title: root.title + '及对账签收',
      description: '包含退款批次，排除运费分支',
      completionCriteria: '差额归零且退款凭据完整',
      priority: 'HIGH',
    }
    const updated = await api(task(root), 'me', 'PATCH', { expectedVersion: started.version, ...patch })
    const saved = await state(root, 'lu')
    assert.equal(updated.version, started.version + 1)
    assert.equal(saved.version, updated.version)
    assert.equal(saved.businessOwnerMemberId, member('owner'))
    assert.equal(saved.acceptorMemberId, member('reviewer'))
    const log = (await logs(root)).find((l) => l.operation === 'UPDATE')
    assert.equal(log.actorId, f.users.owner)
    for (const [field, to] of Object.entries(patch)) {
      assert.equal(saved[field], to)
      assert.ok(
        log.changes.some((c) => c.field === field && c.from === started[field] && c.to === to),
        field,
      )
    }
    return { updated: updated.version, actor: log.actorId, change: log.id, differences: log.changes }
  })
  await check('PR20', '两名成员同版本并发变更，只接受一份，其余旧版写入不产生额外变更', async () => {
    const before = await state(root)
    const previous = (await logs(root)).filter((l) => l.operation === 'UPDATE').length
    const attempts = await Promise.all(
      ['me', 'lu'].map((user, i) =>
        call(task(root), user, 'PATCH', {
          expectedVersion: before.version,
          description: '复核范围 ' + ['退款批次', '付款批次'][i],
        }),
      ),
    )
    assert.deepEqual(attempts.map((r) => r.status).sort(), [200, 409])
    const winner = attempts.find((r) => r.status === 200).value
    assert.equal(attempts.find((r) => r.status === 409).code, 'COMMON_4090')
    await denied(
      task(root),
      { expectedVersion: before.version, description: '旧版口径' },
      'COMMON_4090',
      'yan',
      'PATCH',
    )
    const current = await state(root)
    assert.equal(current.description, winner.description)
    assert.equal(current.version, before.version + 1)
    assert.equal((await logs(root)).filter((l) => l.operation === 'UPDATE').length, previous + 1)
    return { results: attempts.map((r) => r.code), winner: current.description, version: current.version }
  })
  await check('PR22', '暂停后禁止提交，恢复至原进度，重复恢复不再写入', async () => {
    const paused = await action(await state(root), 'pause', { reason: '复核对账口径' })
    const frozen = await state(root, 'lu')
    recordState('pause', frozen)
    assert.equal(frozen.status, 'PAUSED')
    assert.equal(frozen.paused, true)
    assert.equal(frozen.pausedReason, '复核对账口径')
    await denied(task(root) + ':submit', { expectedVersion: paused.version, note: '尚未核准' }, 'TASK_4220')
    const back = await action(paused, 'resume')
    await denied(task(root) + ':resume', { expectedVersion: paused.version }, 'COMMON_4090')
    const current = await state(root)
    recordState('resume', current)
    assert.equal(current.status, 'IN_PROGRESS')
    assert.equal(current.paused, false)
    assert.equal(current.version, back.version)
    assert.equal((await logs(root)).filter((l) => l.operation === 'RESUME').length, 1)
    assert.ok(
      !current.pausedAt && !current.pausedReason,
      '恢复后仍显示暂停时间或原因 ' + current.pausedAt + ' ' + current.pausedReason,
    )
    return { paused: paused.version, resumed: current.version }
  })
  await check('PR22', '手工阻塞反馈原因，解除后重新启动', async () => {
    const blocked = await action(await state(side), 'block', { reason: '待账单明细' })
    assert.equal(blocked.status, 'BLOCKED')
    const waiting = await state(side)
    recordState('block', waiting)
    assert.equal(waiting.blockedReason, '待账单明细')
    const ready = await action(blocked, 'unblock')
    assert.equal(ready.status, 'READY')
    const released = await state(side)
    recordState('unblock', released)
    const active = await action(ready, 'start')
    assert.equal(active.status, 'IN_PROGRESS')
    const restarted = await state(side)
    recordState('restart', restarted)
    assert.ok(!released.blockedReason && !restarted.blockedReason, '解除阻塞后仍显示阻塞原因')
    return { blocked: blocked.version, ready: ready.version, restarted: active.version }
  })
  const split = (title, key, deps = []) =>
    post(
      task(root) + '/subtasks',
      { title: run + ' ' + title, acceptanceMode: 'SELF', dependsOn: deps },
      'me',
      key,
    )
  const left = await split('核对付款流水', 'payment')
  const right = await split('核对退款流水', 'refund')
  const merge = await split('汇总签收', 'merge', [left.id, right.id])
  report.nodes = [left.id, right.id, merge.id]
  await check(
    'PR21/PR23',
    '并行工作项共用根会话，汇合节点等待上游，拒绝成环与跨根依赖，重复连边只记一次',
    async () => {
      const init = await graph(root)
      assert.equal(init.tasks.length, 4)
      assert.ok(
        init.tasks.every(
          (t) => t.conversationId === root.conversationId && t.workspaceId === root.workspaceId,
        ),
      )
      assert.deepEqual(init.dependencies.map((e) => e.upstreamTaskId).sort(), [left.id, right.id].sort())
      assert.ok(init.dependencies.every((e) => e.downstreamTaskId === merge.id))
      assert.equal(merge.status, 'BLOCKED')
      await denied(task(merge) + ':start', { expectedVersion: merge.version }, 'TASK_4222')
      await denied(task(left) + '/dependencies', { upstreamTaskId: merge.id }, 'TASK_4221')
      await denied(task(left) + '/dependencies', { upstreamTaskId: side.id }, 'COMMON_4221')
      const duplicate = await post(task(merge) + '/dependencies', { upstreamTaskId: left.id })
      assert.ok(init.dependencies.some((e) => e.id === duplicate.id))
      assert.deepEqual((await graph(root)).dependencies, init.dependencies)
      return {
        conversation: root.conversationId,
        edges: init.dependencies.map((e) => e.id),
        duplicate: duplicate.id,
      }
    },
  )
  await check('PR22', '根任务失败时子任务不得启动或被认领，恢复后原图继续可用', async () => {
    const failed = await action(await state(root), 'fail', { reason: '先核对付款批次' })
    assert.equal(failed.status, 'FAILED')
    await denied(task(left) + ':claim', { expectedVersion: left.version }, 'TASK_4220')
    await denied(task(right) + ':start', { expectedVersion: right.version }, 'TASK_4220')
    assert.equal((await state(right)).version, right.version)
    assert.equal((await state(left)).version, left.version)
    const resumed = await action(failed, 'retry', { reason: '确认两笔业务没有重复入账' })
    assert.equal(resumed.status, 'IN_PROGRESS')
    return { root: root.id, blocked: [left.id, right.id], resumed: resumed.version }
  })
  await check('PR21', '两名成员并发认领只有一个成功，随后改派不更换负责人', async () => {
    const claims = await Promise.all(
      ['lu', 'yan'].map((user) =>
        call(task(left) + ':claim', user, 'POST', { expectedVersion: left.version }),
      ),
    )
    assert.deepEqual(claims.map((x) => x.status).sort(), [200, 409])
    assert.ok(['TASK_4091', 'COMMON_4090'].includes(claims.find((x) => x.status === 409).code))
    const winner = claims.findIndex((c) => c.status === 200)
    const expected = [member('dev'), member('reviewer')]
    const claimed = await state(left)
    assert.equal(claimed.assigneeMemberId, expected[winner])
    assert.equal(claimed.status, 'IN_PROGRESS')
    const reassigned = await action(claimed, 'assign', { assigneeMemberId: expected[1 - winner] })
    assert.equal((await state(left)).assigneeMemberId, expected[1 - winner])
    assert.equal(reassigned.businessOwnerMemberId, member('owner'))
    return {
      claims: claims.map((c) => c.code),
      claimed: claimed.assigneeMemberId,
      assigned: reassigned.assigneeMemberId,
    }
  })
  await check('PR21', '仅当前执行者能放弃认领，清除原执行者后另一成员重新认领', async () => {
    const current = await state(left)
    const assignee = current.assigneeMemberId === member('dev') ? 'lu' : 'yan'
    const next = assignee === 'lu' ? 'yan' : 'lu'
    const nextMember = member(next === 'lu' ? 'dev' : 'reviewer')
    await denied(task(left) + ':unclaim', { expectedVersion: current.version }, 'COMMON_4030', next)
    const released = await action(current, 'unclaim', {}, assignee)
    const saved = await state(left, next)
    const claimed = await call(task(left) + ':claim', next, 'POST', { expectedVersion: saved.version })
    const after = await state(left, assignee)
    report.reclaim = {
      task: left.id,
      original: current.assigneeMemberId,
      released: released.assigneeMemberId,
      persisted: saved.assigneeMemberId,
      claimant: nextMember,
      code: claimed.code,
      after: after.assigneeMemberId,
    }
    assert.equal(released.assigneeMemberId, null)
    assert.equal(saved.status, 'READY')
    assert.equal(saved.assigneeMemberId, null)
    assert.equal(claimed.code, 'OK')
    assert.equal(after.status, 'IN_PROGRESS')
    assert.equal(after.assigneeMemberId, nextMember)
    assert.equal(after.businessOwnerMemberId, member('owner'))
    const history = await logs(left)
    assert.equal(history.filter((r) => r.operation === 'UNCLAIM').length, 1)
    assert.equal(history.filter((r) => r.operation === 'CLAIM').length, 2)
    return { task: left.id, previous: current.assigneeMemberId, assigned: after.assigneeMemberId }
  })
  await check('PR21/PR22', '汇合工作项暂停后恢复时重新检查前置依赖，不能越过未完成分支', async () => {
    const frozen = await action(await state(merge), 'pause', { reason: '等待付款和退款流水' })
    assert.equal(frozen.status, 'PAUSED')
    const resumed = await action(frozen, 'resume')
    assert.equal(resumed.status, 'BLOCKED')
    const current = await state(merge)
    recordState('resume-dependent', current)
    assert.equal(current.status, 'BLOCKED')
    assert.equal(current.paused, false)
    await denied(task(merge) + ':start', { expectedVersion: current.version }, 'TASK_4222')
    assert.ok(!current.pausedAt && !current.pausedReason)
    return { id: merge.id, blocked: current.blockedReason }
  })
  await check('PR21', '先完成一个分支仍阻塞，两个分支都完成才允许汇合', async () => {
    let first = await state(left)
    if (first.status === 'READY') first = await action(first, 'start')
    const second = await action(right, 'start')
    assert.equal(first.status, 'IN_PROGRESS')
    assert.equal(second.status, 'IN_PROGRESS')
    assert.equal((await action(first, 'submit', { note: '付款核对完成' })).task.status, 'COMPLETED')
    const waiting = await state(merge)
    assert.equal(waiting.status, 'BLOCKED')
    await denied(task(merge) + ':start', { expectedVersion: waiting.version }, 'TASK_4222')
    assert.equal((await action(second, 'submit', { note: '退款核对完成' })).task.status, 'COMPLETED')
    const ready = await state(merge)
    recordState('dependencies-complete', ready)
    assert.equal(ready.status, 'READY')
    assert.equal((await action(ready, 'start')).status, 'IN_PROGRESS')
    assert.ok(!ready.blockedReason)
    return { completed: [left.id, right.id], join: merge.id, waiting: waiting.version, ready: ready.version }
  })
  await check('PR22', '执行失败停止调度，人工核对后原地重试，不重复执行已完成分支', async () => {
    const active = await state(root)
    const branches = async () =>
      (await graph(root)).tasks.filter((t) => t.id !== root.id).sort((a, b) => a.id.localeCompare(b.id))
    const before = await branches()
    const problem = '核算结果未确认'
    const reason = '已核对账单与回执，未发生重复入账'
    const failed = await action(active, 'fail', { reason: problem })
    const saved = await state(root)
    recordState('fail', saved)
    assert.equal(failed.version, saved.version)
    assert.equal(saved.status, 'FAILED')
    assert.equal(saved.paused, true)
    assert.equal(saved.blockedReason, problem)
    assert.deepEqual(await branches(), before)
    const allowed = await api(task(root) + '/allowed-actions', 'lu')
    assert.deepEqual(allowed.allowedActions.sort(), ['CANCEL', 'RETRY'])
    const retry = task(root) + ':retry'
    await denied(retry, { reason }, 'COMMON_4000')
    await denied(retry, { expectedVersion: saved.version, reason: ' ' }, 'COMMON_4000')
    await denied(retry, { expectedVersion: active.version, reason }, 'COMMON_4090')
    await denied(task(root) + ':resume', { expectedVersion: saved.version }, 'TASK_4220')
    await denied(task(root) + ':fail', { expectedVersion: saved.version, reason: problem }, 'TASK_4220')
    const retried = await action(saved, 'retry', { reason })
    const current = await state(root)
    recordState('retry', current)
    assert.equal(current.version, saved.version + 1)
    assert.equal(current.id, root.id)
    assert.equal(current.status, 'IN_PROGRESS')
    assert.equal(current.paused, false)
    assert.ok(!current.blockedReason)
    assert.equal(current.conversationId, root.conversationId)
    assert.equal(current.workspaceId, root.workspaceId)
    await denied(retry, { expectedVersion: saved.version, reason }, 'COMMON_4090')
    await denied(retry, { expectedVersion: retried.version, reason }, 'TASK_4220')
    assert.deepEqual(await branches(), before)
    const history = await logs(root)
    const audit = history.filter((l) => ['RETRY', 'FAIL'].includes(l.operation))
    assert.deepEqual(audit.map((l) => l.operation).sort(), ['FAIL', 'FAIL', 'RETRY', 'RETRY'])
    assert.ok(
      audit.some(
        (l) => l.operation === 'RETRY' && l.changes.some((c) => c.field === 'retryReason' && c.to === reason),
      ),
    )
    assert.ok(
      audit.some(
        (l) =>
          l.operation === 'FAIL' && l.changes.some((c) => c.field === 'blockedReason' && c.to === problem),
      ),
    )
    return {
      task: current.id,
      conversation: current.conversationId,
      failed: saved.version,
      retried: current.version,
      unchanged: before.map((t) => ({ id: t.id, version: t.version, status: t.status })),
      audit: audit.map((l) => l.id),
    }
  })
  await check('PR22/PR23', '取消只级联未完成的工作项，已完成分支与独立任务保留，迟到恢复被拒绝', async () => {
    const cancelled = await action(await state(root), 'cancel', { reason: '本批次结算撤销' })
    assert.equal(cancelled.status, 'CANCELLED')
    const snapshot = await graph(root)
    const status = Object.fromEntries(snapshot.tasks.map((t) => [t.id, t.status]))
    assert.deepEqual(status, {
      [root.id]: 'CANCELLED',
      [left.id]: 'COMPLETED',
      [right.id]: 'COMPLETED',
      [merge.id]: 'CANCELLED',
    })
    assert.equal((await state(side)).status, 'IN_PROGRESS')
    await denied(task(root) + ':resume', { expectedVersion: cancelled.version }, 'TASK_4220')
    const final = await state(root)
    recordState('cancel', final)
    assert.equal(final.version, cancelled.version)
    assert.equal(final.cancelReason, '本批次结算撤销')
    const audit = (await logs(root)).filter((l) => l.operation === 'CANCEL')
    assert.equal(audit.length, 1)
    return { status, independent: side.id }
  })
  await check('PR22', '重试重新核对新增依赖，失败可取消，取消后禁止重试', async () => {
    const prerequisite = await post(
      task(side) + '/subtasks',
      { title: run + ' 补齐运费核对回执', acceptanceMode: 'SELF' },
      'me',
      'receipt',
    )
    const failed = await action(await state(side), 'fail', { reason: '对账文件格式错误' })
    const current = await state(side)
    recordState('fail-independent', current)
    assert.equal(failed.status, 'FAILED')
    assert.equal(current.status, failed.status)
    assert.equal(current.blockedReason, '对账文件格式错误')
    const edge = await post(task(side) + '/dependencies', { upstreamTaskId: prerequisite.id })
    const reason = '运费格式已修正，核对既有回执'
    await denied(task(side) + ':retry', { expectedVersion: (await state(side)).version, reason }, 'TASK_4222')
    await api(task(side) + '/dependencies/' + edge.id, 'me', 'DELETE')
    const waiting = await state(side)
    assert.equal(waiting.status, 'FAILED')
    assert.equal(waiting.blockedReason, current.blockedReason)
    const cancelled = await action(waiting, 'cancel', { reason: '运费撤单' })
    assert.equal(cancelled.status, 'CANCELLED')
    await denied(task(side) + ':retry', { expectedVersion: cancelled.version, reason }, 'TASK_4220')
    const final = await state(side)
    recordState('cancel-failed', final)
    assert.equal(final.status, 'CANCELLED')
    assert.equal(final.version, cancelled.version)
    assert.equal(final.cancelReason, '运费撤单')
    assert.ok(!final.paused && !final.blockedReason)
    assert.equal((await logs(side)).filter((l) => l.operation === 'RETRY').length, 0)
    return {
      task: side.id,
      prerequisite: prerequisite.id,
      edge: edge.id,
      status: final.status,
      version: final.version,
    }
  })
} catch (e) {
  report.error = e.message.slice(0, 440)
  console.error(e)
  process.exitCode = 1
} finally {
  report.status = process.exitCode ? 'failed' : 'passed'
  report.finishedAt = new Date().toISOString()
  await save()
}
