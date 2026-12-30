import { launch } from './observe.mjs'
import assert from 'node:assert/strict'
import { readFileSync, writeFileSync } from 'node:fs'
process.env.CIMI_URL = process.env.CIMI_AUDIT_URL || 'http://127.0.0.1:5187'
assert.equal(new URL(process.env.CIMI_URL).hostname, '127.0.0.1')
assert.notEqual(new URL(process.env.CIMI_URL).port, '5186')
const { visit, panel, sheet, button, get } = await import('../delivery-steps.mjs')
const dir = 'test-results/audit/',
  batch = process.argv[2]
const base = JSON.parse(readFileSync('test-results/business/' + batch + '/results.json')).find(
  (x) => x.label === 'coding',
)
process.env.V5_TRACE = dir + 'task-extra.jsonl'
writeFileSync(process.env.V5_TRACE, '')
const b = await launch()
const done = []
try {
  const p = await b.newPage(
    { viewport: { width: 1440, height: 920 }, extraHTTPHeaders: { 'X-Cimi-Local-User': 'me' } },
    'extra',
  )
  p.setDefaultTimeout(8500)
  const click = (name) => button(panel(p), name).click()
  const results = (name, ids, actual) => {
    done.push({ name, ok: true, ids, actual })
    console.log(name, actual)
  }
  const total = async () => (await get(p, '/tasks?rootOnly=true')).length
  await visit(p, 'task/' + base.task + '/graph')
  const n = await total()
  await button(p, '刷新进展').click()
  await button(p, '查看成果').waitFor()
  await button(p, '查看成果').click()
  await p.waitForURL(/\/files$/)
  assert.equal((await get(p, '/tasks/' + base.task)).status, 'COMPLETED')
  results(
    '已完成任务',
    ['workLive-234-13', 'workLive-223-34'],
    '刷新后仍为已完成，查看成果打开库存任务对应内容',
  )
  await visit(p, 'task/' + base.task + '/graph')
  await button(p, '重新发起').click()
  const create = sheet(p)
  const initial = await create.getByLabel('任务目标', { exact: true }).inputValue()
  assert.ok(initial.includes('库存'))
  await p.keyboard.press('Escape')
  await create.waitFor({ state: 'hidden' })
  assert.equal(await total(), n)
  results('重新发起取消', ['workLive-225-13'], '回填原库存任务目标，按 Esc 后任务总数不变')
  await visit(p, 'team/sprint')
  await button(p, '创建任务').click()
  await button(create, '先讨论').click()
  const title = '验收补测 ' + Date.now().toString(36)
  await create.getByLabel('任务目标', { exact: true }).fill(title)
  await create.getByLabel('成功条件').fill('核对多份成果在删除中间项后内容和顺序不变')
  await button(create, '创建任务').click()
  await button(panel(p), '开始执行').waitFor()
  const task = (await get(p, '/tasks?rootOnly=true')).find((q) => q.title === title)
  await click('开始执行')
  await click('提交成果')
  await button(create, '添加成果').click()
  await button(create, '添加成果').click()
  const titles = create.getByLabel('成果名称')
  const texts = create.getByLabel('成果内容')
  for (let i = 0; i < 3; i++) {
    await titles.nth(i).fill('文件 ' + (i + 1))
    await texts.nth(i).fill('内容 ' + (i + 1))
  }
  await create.getByRole('button', { name: '移除' }).nth(1).click()
  assert.deepEqual(await titles.evaluateAll((els) => els.map((e) => e.value)), ['文件 1', '文件 3'])
  assert.deepEqual(await texts.evaluateAll((els) => els.map((e) => e.value)), ['内容 1', '内容 3'])
  results(
    '多份成果',
    ['workLive-104-17', 'workLive-125-9'],
    '从一份增加到三份，移除中间项后第一和第三份名称、正文、顺序均正确',
  )
  await create.getByLabel('检查记录与依据').fill('已逐份核对内容、顺序与名称。')
  if (await create.getByRole('checkbox').count()) await create.getByRole('checkbox').check()
  await button(create, '提交验收').click()
  await panel(p).getByText('待验收', { exact: true }).first().waitFor()
  const [record] = await get(p, '/tasks/' + task.id + '/acceptance-records')
  assert.equal(record.artifactVersionIds.length, 2)
  await visit(p, 'task/' + task.id + '/graph')
  await button(p, '查看并验收').or(button(p, '查看提交')).first().click()
  await p.getByText('文件 3', { exact: false }).first().waitFor()
  results(
    '打开提交清单',
    ['workLive-219-13'],
    '重新进入待验收任务后清单展示保留的文件，服务端记录正好两个版本',
  )
} finally {
  writeFileSync(dir + 'task-extra-check.json', JSON.stringify(done, null, 2))
  await b.close()
}
