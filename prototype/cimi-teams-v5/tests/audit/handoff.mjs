import { launch } from './observe.mjs'
import { writeFileSync, readFileSync } from 'node:fs'
import assert from 'node:assert/strict'
const dir = 'test-results/audit/'
const app = process.env.CIMI_AUDIT_URL || 'http://127.0.0.1:5187'
assert.equal(new URL(app).hostname, '127.0.0.1')
assert.notEqual(new URL(app).port, '5186')
const batch = process.argv[2]
const { channel, messages } = JSON.parse(
  readFileSync('test-results/business/' + batch + '/results.json'),
).find((x) => x.label === 'chat')
const value = '团队确认摘要 ' + batch + '-' + Date.now().toString(36)
process.env.V5_TRACE = dir + 'handoff.jsonl'
writeFileSync(process.env.V5_TRACE, '')
const b = await launch()
try {
  const login = async (id, path) => {
    const p = await b.newPage(
      { viewport: { width: 1440, height: 900 }, extraHTTPHeaders: { 'X-Cimi-Local-User': id } },
      'share',
    )
    p.setDefaultTimeout(25000)
    await p.goto(app + '/#/' + path)
    await p.locator('.main-area').waitFor()
    return p
  }
  const me = await login('me', 'bot/pm')
  const peer = await login('lu', 'team/sprint')
  const messagesFromServer = async () =>
    (await (await peer.request.get(app + '/api/v1/conversations/' + channel + '/messages')).json()).data.items
  const read = async () => JSON.stringify(await messagesFromServer())
  const before = await read()
  assert.ok(before.includes(messages[0]) && !before.includes(value))
  const posts = []
  me.on('request', (r) => {
    if (r.method() === 'POST') posts.push(new URL(r.url()).pathname)
  })
  const invite = me.getByRole('button', { name: '邀请协作', exact: true }).first()
  await invite.click()
  const dialog = me.locator('dialog[open]').last()
  await dialog.locator('select').selectOption('sprint')
  await dialog.locator('textarea').fill('撤销测试 ' + batch)
  await me.keyboard.press('Escape')
  await me.waitForTimeout(220)
  const cancel = {
    closed: (await dialog.count()) === 0,
    focus: await invite.evaluate((e) => e === document.activeElement),
    noMessage: !(await read()).includes('撤销测试 ' + batch),
  }
  await invite.click()
  await dialog.locator('select').selectOption('sprint')
  await dialog.locator('textarea').fill('   ')
  assert.ok(await dialog.getByRole('button', { name: '分享并开始讨论' }).isDisabled())
  await dialog.locator('textarea').fill(value)
  const receipt = me.waitForResponse(
    (r) => r.request().method() === 'POST' && r.url().endsWith('/' + channel + '/messages'),
    { timeout: 15000 },
  )
  await dialog.getByRole('button', { name: '分享并开始讨论' }).dblclick()
  const message = (await (await receipt).json()).data
  assert.equal(message.content.text, value)
  await peer.locator('[data-message="' + message.id + '"]').waitFor({ timeout: 20000 })
  const visible = async (p) => (await p.locator('body').innerText()).includes(value)
  const report = {
    batch,
    cancel,
    channel,
    posts,
    route: me.url().split('#').at(-1),
    sender: await visible(me),
    peer: await visible(peer),
  }
  await Promise.all([peer.reload(), me.reload()])
  await Promise.all([peer.locator('.main-area').waitFor(), me.locator('.main-area').waitFor()])
  await peer.waitForTimeout(1800)
  Object.assign(report, {
    reloadedPeer: await visible(peer),
    reloadedSender: await visible(me),
    persisted: (await read()).includes(value),
  })
  report.copies = (await messagesFromServer()).filter(
    (x) => x.type === 'TEXT' && x.content?.text === value,
  ).length
  report.message = message.id
  await me.goto(app + '/#/settings')
  await me.getByRole('button', { name: '邀请成员', exact: true }).first().click()
  report.inviteHelp =
    (await dialog.innerText()).includes('对方接受工作空间邀请后才能加入') &&
    (await dialog.getByPlaceholder('输入唯一的姓名或工号').count()) === 1
  await me.keyboard.press('Escape')
  await me.goto(app + '/#/bot/unknown-audit-bot')
  await me.getByRole('button', { name: '返回工作台', exact: true }).click()
  report.home = me.url().endsWith('#/home')
  writeFileSync(dir + 'handoff-check.json', JSON.stringify(report, null, 2))
  console.log(report)
  assert.deepEqual(cancel, { closed: true, focus: true, noMessage: true })
  assert.equal(report.copies, 1)
  assert.equal(posts.filter((url) => url.endsWith('/' + channel + '/messages')).length, 1)
  assert.ok(
    report.persisted &&
      report.sender &&
      report.peer &&
      report.reloadedPeer &&
      report.reloadedSender &&
      report.inviteHelp &&
      report.home,
  )
} finally {
  await b.close()
}
