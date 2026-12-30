import assert from 'node:assert/strict'
import { writeFile } from 'node:fs/promises'
import { setTimeout as sleep } from 'node:timers/promises'
import { launch } from '../browser.mjs'
import { actor, api, fixture, origin, results } from './session.mjs'

const { projectId, agentId, users } = fixture()
const batch = 'part-' + Date.now().toString(36)
const browser = await launch()
const rows = []
const observations = { batch, rows }
const text = (i) => '核对本部第 ' + i + ' 批退货率\n门店,有效订单,退货单\n本部,50,' + i
const readOnly = ['CONSULT', 'REVIEW']
const mutating = ['create_subtask', 'claim_task', 'publish_artifact']
async function receipt(get, path, message, mode, i) {
  const end = Date.now() + 20000
  while (Date.now() < end) {
    const answers = (await get(path + '?afterSeq=' + message.seq)).items.filter((row) => row.activationId)
    for (const answer of answers) {
      const detail = await get('/activations/' + answer.activationId)
      const trigger = detail.triggers.find((t) => t.triggerRefId === message.id)
      if (!trigger) continue
      assert.equal(detail.activation.status, 'SUCCEEDED')
      assert.equal(trigger.status, 'DONE')
      assert.equal(detail.activation.finalMessageId, answer.id)
      assert.ok(answer.contentText.includes('退货率 ' + 2 * i + '.00%'), answer.contentText)
      assert.equal(answer.content.participationMode, mode)
      assert.equal(detail.participationMode, mode)
      assert.ok(detail.allowedTools.includes('read_messages'))
      assert.ok(detail.allowedTools.includes('post_message'))
      for (const op of mutating) assert.equal(detail.allowedTools.includes(op), !readOnly.includes(mode))
      return {
        message: message.id,
        mode,
        activation: answer.activationId,
        reply: answer.id,
        rate: 2 * i + '.00%',
        status: trigger.status,
        tools: detail.allowedTools,
      }
    }
    await sleep(180)
  }
  throw Error('等待回复超时 ' + message.id)
}
let page
try {
  page = await actor(browser, 'owner')
  const get = (path) => api(page, path)
  const post = (path, data) => api(page, path, 'POST', data)
  const team = await post('/teams', { projectId, clientKey: batch, name: '参与方式核对 · ' + batch })
  const base = '/teams/' + team.id
  const [agent] = await post(base + '/members', {
    members: [
      { type: 'AGENT', agentDefinitionId: agentId, displayName: '复核员', responsibility: '核算门店退货率' },
    ],
  })
  await post(base + '/members/' + agent.id + ':setLeader')
  const owner = (await get(base + '/members')).find((m) => m.userId === users.owner)
  const channel = (await get('/conversations?type=TEAM_CHANNEL&teamId=' + team.id)).find(
    (c) => c.defaultChannel,
  )
  const thread = '/conversations/' + channel.id + '/messages'
  observations.team = team.id
  observations.channel = channel.id
  await page.goto('about:blank')
  await page.goto(origin + '/#/team/' + batch)
  const button = (name) => page.getByRole('button', { name, exact: true })
  const picker = page.locator('.mode-switch')
  let n = 2
  for (const [label, mode] of [
    ['只讨论', 'CONSULT'],
    ['共同推进', 'COLLABORATE'],
    ['自动执行', 'AUTONOMOUS'],
    ['仅评审', 'REVIEW'],
  ]) {
    n++
    await button('发送消息').waitFor()
    await picker.locator('summary').click()
    await picker.getByRole('button', { name: new RegExp(label) }).click()
    await picker.locator('summary').filter({ hasText: label }).waitFor()
    await page.getByLabel('输入消息', { exact: true }).fill(text(n))
    const [res] = await Promise.all([
      page.waitForResponse((r) => r.request().method() === 'POST' && r.url() === origin + '/api/v1' + thread),
      button('发送消息').click(),
    ])
    const sent = await res.json()
    assert.equal(sent.code, 'OK')
    assert.equal(sent.data.content.participationMode, mode)
    const result = await receipt(get, thread, sent.data, mode, n)
    rows.push({ ...result, label })
    await page.locator('[data-message="' + result.reply + '"]').waitFor()
  }
  await page.screenshot({ path: results + 'participation.png', animations: 'disabled' })
  assert.equal((await get('/tasks?teamId=' + team.id)).length, 0)
  assert.equal((await get(base + '/resource-grants')).length, 0)
  const body = {
    teamId: team.id,
    businessOwnerMemberId: owner.id,
    acceptorMemberId: owner.id,
    title: '只评审本部清单 · ' + batch,
    acceptanceMode: 'MANUAL',
    participationMode: 'REVIEW',
    autoStart: false,
  }
  const task = await post('/tasks', body)
  assert.equal((await get('/tasks/' + task.id)).participationMode, 'REVIEW')
  const child = await post('/tasks/' + task.id + '/subtasks', {
    title: '人工补充复核清单',
    participationMode: 'AUTONOMOUS',
  })
  assert.equal(child.participationMode, 'REVIEW')
  const taskThread = '/conversations/' + task.conversationId + '/messages'
  const asked = await post(taskThread, {
    clientMsgId: batch + '-auto',
    type: 'TEXT',
    interactionMode: 'NORMAL',
    content: { text: text(7), participationMode: 'AUTONOMOUS' },
    mentions: [{ targetType: 'MEMBER', memberId: agent.id }],
  })
  const restricted = await receipt(get, taskThread, asked, 'REVIEW', 7)
  assert.equal((await get('/tasks/' + task.id + '/graph')).tasks.length, 2)
  observations.task = {
    id: task.id,
    child: child.id,
    inherited: child.participationMode,
    requested: asked.content.participationMode,
    restricted,
  }
  const converted = await api(
    page,
    '/messages:toTask',
    'POST',
    {
      task: { ...body, title: '咨询对账口径', participationMode: 'CONSULT' },
      conversationId: channel.id,
      messageIds: [rows[0].message],
    },
    { 'Idempotency-Key': batch + '-convert' },
  )
  assert.equal(converted.participationMode, 'CONSULT')
  observations.converted = { id: converted.id, mode: converted.participationMode }
  for (const [path, data] of [
    ['/tasks', { ...body, participationMode: 'UNRESTRICTED' }],
    [
      thread,
      {
        clientMsgId: batch + '-invalid',
        type: 'TEXT',
        content: { text: '无效模式', participationMode: 'UNRESTRICTED' },
        mentions: [],
      },
    ],
  ]) {
    const r = await page.request.post(origin + '/api/v1' + path, { data })
    assert.equal(r.status(), 400)
    assert.equal((await r.json()).code, 'COMMON_4000')
  }
  assert.equal((await get('/tasks?teamId=' + team.id + '&rootOnly=true')).length, 2)
  observations.invalidModesRejected = true
  await writeFile(results + 'participation.json', JSON.stringify(observations, null, 2) + '\n')
  console.log(
    'PASS Cimi Teams participation',
    batch,
    rows.map((x) => [x.mode, x.status, x.rate]),
    observations.task,
  )
} catch (e) {
  console.error(
    'FAIL',
    batch,
    observations.team,
    rows.map((x) => x.mode),
    await page?.locator('.rs-error').allTextContents(),
  )
  throw e
} finally {
  await browser.close()
}
