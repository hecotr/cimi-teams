import assert from 'node:assert/strict'
import { readFile, writeFile } from 'node:fs/promises'
import { observe } from './observe.mjs'
import { launch } from '../browser.mjs'
import { origin, results, actor, fixture } from './session.mjs'

const browser = await launch()
const running = process.argv[2] === 'production'
const mode = running ? 'production' : process.env.CIMI_DRILL === '1' ? 'restore' : 'acceptance'
const url = running ? 'https://127.0.0.1:5443' : origin
const state = new URL('../../../../.trellis/.runtime/teams-' + mode + '/', import.meta.url)
const report = { mode, url }
try {
  const anonymous = await browser.newPage({ ignoreHTTPSErrors: true, viewport: { width: 390, height: 844 } })
  await observe(anonymous, mode + '-login', results)
  const read = async (p, path) => p.request.get(url + path)
  assert.equal((await read(anonymous, '/api/v1/me')).status(), 401)
  await anonymous.goto(url)
  await anonymous.getByRole('heading', { name: '登录工作区' }).waitFor()
  await anonymous.getByLabel('账号').focus()
  await anonymous.keyboard.press('Tab')
  assert.equal(
    await anonymous.locator('input[type=password]').evaluate((el) => document.activeElement === el),
    true,
  )
  await anonymous.screenshot({ path: results + 'login-' + mode + '.png' })
  report.anonymous = 401
  let owner
  if (running) {
    owner = anonymous
    const password = await readFile(new URL('initial/owner.txt', state), 'utf8')
    await owner.getByLabel('账号').fill('owner')
    await owner.getByLabel('密码').fill(password.trim())
    await owner.getByRole('button', { name: '登录' }).click()
    await owner.getByText('创建第一个工作空间').waitFor()
    const projects = (await (await read(owner, '/api/v1/projects')).json()).data
    assert.deepEqual(projects, [])
    report.initialProjects = projects.length
    const trial = await owner.evaluate(async () => {
      const response = await fetch('/api/v1/agents:draft-trial', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ text: '退货率\n门店,有效订单,退货单\n门店一,100,3' }),
      })
      return { status: response.status, result: await response.text() }
    })
    assert.equal(trial.status, 200, trial.result)
    assert.match(trial.result, /3.00%/)
    report.nativeTrial = trial.status
  } else {
    owner = await actor(browser, 'owner')
    assert.equal((await (await read(owner, '/api/v1/me')).json()).data.id, fixture().users.owner)
    const guest = await actor(browser, 'guest')
    const blocked = await read(guest, '/api/v1/conversations/' + fixture().channelId + '/route-decisions')
    assert.equal(blocked.status(), 403)
    report.guestRoutes = blocked.status()
    await owner.goto(url + '/#/environments')
    await owner.getByText('已连接', { exact: true }).first().waitFor()
    await owner.getByRole('button', { name: '重新检查' }).click()
    await owner.getByText('可用', { exact: true }).first().waitFor()
    await owner.getByRole('button', { name: '服务连接', exact: true }).click()
  }
  const status = await (await read(owner, '/auth/status')).json()
  assert.equal(status.mode, mode)
  assert.ok(status.health && status.worker)
  assert.equal(status.revision, (await readFile(new URL('ready', state), 'utf8')).trim())
  report.status = status
  assert.equal(await owner.getByText('联调账号', { exact: true }).count(), 0)
  await owner.getByRole('button', { name: '退出登录' }).click()
  await owner.getByRole('heading', { name: '登录工作区' }).waitFor()
  assert.equal((await read(owner, '/api/v1/me')).status(), 401)
  report.signedOut = 401
  await writeFile(results + 'access-' + mode + '.json', JSON.stringify(report, null, 2))
  console.log('PASS', report)
} finally {
  await browser.close()
}
