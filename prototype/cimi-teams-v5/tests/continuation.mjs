import {
  assert,
  api,
  team,
  human,
  bot,
  call,
  messages,
  tasks,
  activations,
  verifyOutput,
} from './runtime-api.mjs'
const tag = 'continue-' + Date.now().toString(36)
const root = '/projects/' + team.projectId + '/routines'
const task = await api(
  '/tasks',
  {
    title: '等待补充订单数据 ' + tag,
    description: '等待第二批数据，仅核对补充批次',
    teamId: team.id,
    businessOwnerMemberId: human.id,
    acceptorMemberId: human.id,
    acceptanceMode: 'MANUAL',
    autoStart: true,
    completionCriteria: '按渠道汇总实际给出的订单数量',
    priority: 'MEDIUM',
  },
  'me',
  tag + '-task',
)
console.log('task', task.id, task.conversationId, task.status)
const spec = {
  title: '补充订单数据核算 ' + tag,
  goal: '计算补充数据退货率\n渠道,有效订单数,退货单数\n商超,179,11\n小店,41,2\n商超,30,3',
  executor: team.clientKey,
  teamId: team.id,
  agentMemberId: bot.id,
  period: '每天',
  trigger: '事件',
  time: '09:00',
  zone: 'Asia/Shanghai',
  condition: '二批数据已提交',
  ref: '补充批次' + tag,
  auth: 'A0',
  budget: 12,
  action: '续办已有任务',
  overlap: '跳过',
  notification: '仅异常与待决策',
  retry: 0,
  cooldown: 1,
  missed: '跳过',
  continueId: task.id,
}
const draft = await api(root, { version: 0, clientKey: tag, spec })
const path = root + '/' + draft.id
const find = async () => (await api(root)).find((v) => v.rule.id === draft.id)
const enabled = await api(path + '/status', { version: draft.version, status: '已启用' })
const trigger = { kind: 'event', eventId: tag, version: enabled.version, signal: spec.condition }
try {
  const pause = await api('/tasks/' + task.id + ':pause', {
    expectedVersion: task.version,
    reason: '确认数据批次',
  })
  const blocked = await call(path + '/runs', trigger)
  console.log('paused trigger', blocked.status, blocked.code)
  assert.equal(blocked.status, 400)
  assert.equal((await find()).runs.length, 0)
  const resumed = await api('/tasks/' + task.id + ':resume', { expectedVersion: pause.version })
  const receipt = await api(path + '/runs', trigger)
  const again = await api(path + '/runs', trigger)
  assert.equal(receipt.id, again.id)
  assert.equal(again.duplicate, true)
  const { runs } = await find()
  console.log('rule', draft.id, 'runs', runs)
  assert.equal(runs.length, 1)
  const [run] = runs
  assert.equal(run.taskId, task.id)
  const sent = (await messages(task.conversationId)).find((m) => m.causationId === run.id)
  console.log('continued message', sent?.id, sent?.causationType)
  assert.equal(sent.causationType, 'ROUTINE')
  const { a, msg } = await verifyOutput(sent)
  assert.equal(a.taskId, task.id)
  assert.equal(a.teamMemberId, bot.id)
  assert.ok(msg.contentText.includes('合计 16 / 250，退货率 6.40%'))
  assert.equal((await messages(task.conversationId)).filter((m) => m.causationId === run.id).length, 1)
  const stopped = await api('/tasks/' + task.id + ':cancel', {
    expectedVersion: resumed.version,
    reason: '本地验收结束',
  })
  const late = await call(path + '/runs', { ...trigger, eventId: tag + '-late' })
  console.log('late trigger', late.status, late.code)
  assert.equal(late.status, 400)
  assert.equal(stopped.status, 'CANCELLED')
  const history = await find()
  console.log(
    'history after cancel',
    history.runs.map((r) => [r.id, r.status]),
  )
  assert.equal(history.runs.length, 1)
  assert.equal(history.runs[0].status, '已取消')
  assert.equal((await tasks()).filter((t) => t.title.includes(tag)).length, 1)
  assert.equal((await activations()).filter((x) => x.taskId === task.id).length, 1)
  console.log('PASS continuation and late-event isolation')
} finally {
  console.log('archive', (await api(path + '/status', { version: enabled.version, status: '已归档' })).status)
}
