import assert from 'node:assert/strict'
import { readFile, writeFile } from 'node:fs/promises'
import { launch } from '../browser.mjs'
import { actor, api, fixture, origin, results } from './session.mjs'

const browser = await launch()
const batch = (await readFile(results + 'batch.txt', 'utf8')).trim()
const records = JSON.parse(await readFile('test-results/business/' + batch + '/results.json', 'utf8'))
const task = records.find((r) => r.label === 'coding').task
const path = '/projects/' + fixture().projectId + '/library'
const title = '库存交付持续复核 ' + Date.now().toString(36)
const button = (p, name) => p.getByRole('button', { name, exact: true }).first()
const report = { task, versions: [] }
try {
  const owner = await actor(browser, 'owner')
  const linked = await api(owner, '/tasks/' + task)
  const dialog = owner.getByRole('dialog')
  const save = async () => {
    const [res] = await Promise.all([
      owner.waitForResponse((r) => r.request().method() === 'PUT' && r.url().includes('/library/GOAL/')),
      button(dialog, '保存').click(),
    ])
    const result = await res.json()
    assert.equal(result.code, 'OK', result.message)
    report.versions.push(result.data.value.revision)
    return result.data
  }
  await owner.goto(origin + '/#/goals')
  await button(owner, '新建目标').click()
  await dialog.getByLabel('目标名称').fill(title)
  await dialog.locator('select').first().selectOption('长期职责')
  await dialog.getByLabel('衡量方式与目标值').fill('每周一复核，完成率目标 100%')
  await dialog.getByLabel('数据来源与观察窗口').fill('已验收的库存任务，上一个自然周')
  await dialog.getByText(linked.title, { exact: true }).click()
  const first = await save()
  report.id = first.key
  assert.deepEqual(first.value.content.taskIds, [task])
  const dev = await actor(browser, 'dev')
  await dev.goto(origin + '/#/goals')
  const card = dev.locator('.panel').filter({ hasText: title })
  await card.getByText('1 / 1 项已验收').first().waitFor()
  assert.equal(await button(card, '管理目标').count(), 0)
  const roleBlocked = await dev.request.put(origin + '/api/v1' + path + '/GOAL/' + first.key, {
    data: first.value,
  })
  assert.equal(roleBlocked.status(), 403)
  report.memberEdit = 403
  for (const status of ['已暂停', '进行中', '已结束']) {
    await button(owner.locator('.panel').filter({ hasText: title }), '管理目标').click()
    await dialog.locator('select').nth(1).selectOption(status)
    if (status === '进行中') await dialog.getByLabel('数据来源与观察窗口').fill('下一自然周')
    const entry = await save()
    assert.equal(entry.value.content.status, status)
    assert.equal((await api(dev, '/tasks/' + task)).status, 'COMPLETED')
  }
  const history = (await api(dev, path)).filter((x) => x.kind === 'GOAL' && x.key === first.key)
  assert.deepEqual(
    history.map((x) => x.value.revision),
    [4, 3, 2, 1],
  )
  assert.equal(history[0].value.content.source, '下一自然周')
  const stale = await owner.request.put(origin + '/api/v1' + path + '/GOAL/' + first.key, {
    data: first.value,
  })
  assert.equal(stale.status(), 409)
  report.stale = 409
  await owner.screenshot({ path: results + 'goal.png' })
  await writeFile(results + 'goal.json', JSON.stringify(report, null, 2))
  console.log('PASS', report)
} finally {
  await browser.close()
}
