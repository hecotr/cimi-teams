import { launch, display, shot, url } from './browser.mjs'
import { mkdirSync } from 'node:fs'
mkdirSync('docs/screens', { recursive: true })
const browser = await launch()
const p = await browser.newPage()
p.on('pageerror', (e) => {
  console.error(e.stack)
  process.exitCode = 1
})
try {
  const screens = [
    ['home', 1440, 900, 'home'],
    ['team/sprint', 1440, 900, 'public'],
    ['team/sprint/task-T-101', 1440, 900, 'task'],
    ['tasks', 1440, 900, 'tasks'],
    ['assets', 1440, 900, 'resources'],
    ['teams', 1440, 900, 'teams'],
    ['monitor', 1440, 900, 'monitor'],
    ['home', 390, 844, 'phone'],
    ['team/sprint/task-T-101', 390, 844, 'task-phone'],
  ]
  for (const row of screens) {
    const view = await browser.newPage()
    view.on('pageerror', (e) => {
      console.error(e.stack)
      process.exitCode = 1
    })
    try {
      await display(view, ...row)
    } finally {
      await view.close()
    }
  }
  await p.setViewportSize({ width: 1440, height: 900 })
  await p.goto(url + '#/home')
  await p.locator('.digest-line.decision').filter({ hasText: '待验收' }).first().click()
  await p.getByText('本次提交', { exact: true }).waitFor()
  await shot(p, 'accept')
  await p.goto(url + '#/evolution')
  await p.getByText('试用一项改进', { exact: true }).click()
  await p.getByText('隔离对比', { exact: true }).click()
  await shot(p, 'trials')
} finally {
  await browser.close()
}
