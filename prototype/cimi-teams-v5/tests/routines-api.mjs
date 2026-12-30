import { origin, serviceFetch } from './production/session.mjs'
const production = process.env.CIMI_URL === origin
async function serviceRequest(url, options) {
  if (!production) return fetch(url, options)
  const { 'X-Cimi-Local-User': user, ...headers } = options.headers
  return serviceFetch(url, user, { ...options, headers })
}
// Use the local or standalone acceptance gateway. Tests write only their own "只记录" rules and archive them.
import assert from 'node:assert/strict'
import { setTimeout as delay } from 'node:timers/promises'

const base = (process.env.CIMI_URL || 'http://127.0.0.1:5186') + '/api/v1'
async function api(path, body, code = 'OK') {
  const result = await (
    await serviceRequest(base + path, {
      method: body ? 'POST' : 'GET',
      headers: { 'X-Cimi-Local-User': 'lu', 'Content-Type': 'application/json' },
      body: JSON.stringify(body),
    })
  ).json()
  assert.equal(result.code, code, JSON.stringify(result))
  return result.data
}

const team = (await api('/teams')).find((t) => t.clientKey === 'sprint')
assert.ok(team, '请启动本地示例网关及研发小队。')
const endpoint = '/projects/' + team.projectId + '/routines'
const shared = {
  goal: '仅记录运行凭据，不派工。',
  executor: 'sprint',
  teamId: team.id,
  agentMemberId: null,
  continueId: null,
  period: '每天',
  zone: 'UTC',
  condition: '',
  ref: '',
  auth: 'A0',
  budget: 1,
  action: '只记录',
  overlap: '跳过',
  notification: '仅预算异常',
  retry: 0,
  cooldown: 1,
  missed: '跳过',
}

async function check(spec, test) {
  const draft = await api(endpoint, {
    version: 0,
    clientKey: 'routine-test-' + Date.now(),
    spec: { ...shared, ...spec },
  })
  const path = endpoint + '/' + draft.id
  let rule = draft
  const change = async (status) => {
    rule = await api(path + '/status', { status, version: rule.version })
    return rule
  }
  const runs = async () => (await api(endpoint)).find((v) => v.rule.id === rule.id)
  const request = (code) =>
    api(path + '/runs', { kind: 'manual', eventId: 'review-request', version: rule.version }, code)
  try {
    assert.equal(rule.status, '草稿')
    assert.ok(!rule.nextAt)
    await request('COMMON_4090')
    const current = await change('已启用')
    await test({ current, runs, request })
    await change('已暂停')
    await request('COMMON_4090')
    const history = (await runs()).runs
    assert.equal(history.length, 1)
    assert.equal(history[0].status, '已完成')
    assert.ok(!history[0].taskId)
    console.log('PASS', spec.title, JSON.stringify(history[0]))
  } finally {
    const archived = await change('已归档')
    assert.equal(archived.status, '已归档')
    assert.ok(!archived.nextAt)
  }
}

await check({ trigger: '手动', time: '09:00', title: '人工复核清单重复请求检查' }, async ({ request }) => {
  const receipts = await Promise.all(Array.from({ length: 8 }, () => request()))
  assert.equal(new Set(receipts.map((r) => r.id)).size, 1)
  assert.equal(receipts.filter((r) => r.duplicate).length, 7)
})

// Wait across two scanner polls in the local configuration so a duplicate tick would be visible.
const next = new Date(Math.ceil((Date.now() + 7000) / 60000) * 60000)
await check(
  { trigger: '定时', time: next.toISOString().slice(11, 16), title: '记录每日工单汇总检查' },
  async ({ current, runs }) => {
    console.log('Waiting for', current.id, current.nextAt)
    assert.equal(new Date(current.nextAt).valueOf(), next.valueOf())
    await delay(Math.max(0, next.valueOf() - Date.now()) + 21000)
    const item = await runs()
    assert.equal(item.runs.length, 1, JSON.stringify(item))
    assert.equal(item.runs[0].trigger, '定时触发')
    assert.equal(new Date(item.runs[0].event).valueOf(), next.valueOf())
    assert.equal(new Date(item.rule.nextAt) - next, 86400000)
  },
)
