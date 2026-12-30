import assert from 'node:assert/strict'
import { writeFile } from 'node:fs/promises'
import { evidence } from './evidence.mjs'

const pageLoads = []

export const app = process.env.CIMI_URL || 'http://127.0.0.1:5186'
assert.equal(new URL(app).hostname, '127.0.0.1', '业务验收仅限本地专用联调环境')
const button = (target, name) => target.getByRole('button', { name, exact: true }).first()
const panel = (p) => p.locator('.wk-sidebar')
const sheet = (p) => p.locator('.wk-sheet')

async function get(p, path) {
  const r = await p.request.get(app + '/api/v1' + path)
  const result = await r.json()
  assert.equal(result.code, 'OK', JSON.stringify(result).slice(0, 260))
  return result.data
}

async function visit(p, path) {
  if (p.url() !== 'about:blank') await p.goto('about:blank')
  const start = Date.now()
  const load = { route: path.split('/')[0], started: new Date(start).toISOString(), requests: 0, ready: false }
  const count = (r) => {
    if (r.url().startsWith(app + '/api/v1/')) load.requests++
  }
  p.on('request', count)
  try {
    await p.goto(app + '/#/' + path)
    await p.locator('.main-area').waitFor()
    await p.evaluate(() => document.fonts.ready)
    load.ready = true
  } finally {
    p.off('request', count)
    pageLoads.push({ ...load, ms: Date.now() - start })
    await writeFile(evidence + '/page-loads.json', JSON.stringify(pageLoads, null, 2))
  }
}

async function submit(p, task, title, content, note) {
  await button(panel(p), '提交成果').click()
  await sheet(p).getByLabel('成果名称').fill(title)
  await sheet(p).getByLabel('成果内容').fill(content)
  await sheet(p).getByLabel('检查记录与依据').fill(note)
  const confirm = sheet(p).getByRole('checkbox')
  if (await confirm.count()) await confirm.check()
  await button(sheet(p), '提交验收').click()
  await panel(p).getByText('待验收', { exact: true }).first().waitFor()
  const [record] = await get(p, '/tasks/' + task.id + '/acceptance-records')
  assert.equal(record.status, 'PENDING')
  assert.equal(record.artifactVersionIds.length, 1)
  assert.equal(await button(panel(p), '验收通过').count(), 0)
  await p.waitForTimeout(400)
  return record.artifactVersionIds[0]
}

async function review(p, task, id, expected, validate) {
  await visit(p, task.link)
  await button(panel(p), '文件与成果').click()
  await button(panel(p), '验收通过').waitFor()
  await panel(p).getByText(expected.split('\n')[0], { exact: false }).first().waitFor()
  const { content } = await get(p, '/artifact-versions/' + id + ':content')
  assert.equal(content, expected)
  if (validate) await validate(content)
  await button(panel(p), '验收通过').click()
  await button(panel(p), '确认验收').click()
  await panel(p)
    .getByText(/验收了 v1/)
    .first()
    .waitFor()
  assert.equal((await get(p, '/tasks/' + task.id)).status, 'COMPLETED')
  assert.equal((await get(p, '/tasks/' + task.id + '/acceptance-records'))[0].status, 'PASSED')
}

export { button, panel, sheet, get, visit, submit, review }
