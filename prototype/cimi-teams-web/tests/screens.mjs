import { launch, display, shot, url } from './browser.mjs'
const browser = await launch()
const p = await browser.newPage()
p.on('pageerror', (e) => {
  console.error(e.stack)
  process.exitCode = 1
})
try {
  const screens = [
    ['main', 1440, 900, 'home'],
    ['main', 390, 844, 'phone'],
    ['main', 1280, 720, 'compact'],
    ['main', 1388, 1255, 'after-home'],
    ['main', 320, 680, 'home-narrow'],
    ['overview', 1388, 1050, 'overview'],
    ['overview', 1280, 720, 'overview-compact'],
    ['overview', 390, 844, 'overview-phone'],
    ['team/studio', 1366, 820, 'discussion'],
    ['team/sprint', 1440, 900, 'team-public'],
    ['team/sprint/task-w4', 1440, 900, 'team-task'],
    ['teams', 1366, 820, 'teams'],
    ['task/w4', 1440, 900, 'task'],
    ['tasks', 1366, 820, 'tasks'],
    ['bots', 1366, 820, 'bots'],
    ['settings', 1366, 820, 'settings'],
    ['assets', 1366, 820, 'assets'],
    ['task/w2/verify', 1366, 820, 'accept'],
    ['task/w4/graph', 1380, 840, 'graph'],
    ['team/studio', 390, 844, 'chat-phone'],
    ['routines', 1366, 820, 'routines'],
    ['evolution', 1366, 820, 'evolution'],
  ]
  for (const row of screens) await display(p, ...row)
  await display(p, 'main', 1440, 900, 'home')
  await p.getByText('寻找专家', { exact: true }).click()
  await p.getByText('开始对话', { exact: true }).waitFor()
  await shot(p, 'expert')
  await p.goto(url + '#/team/sprint')
  await p.getByText('创建任务', { exact: true }).click()
  await shot(p, 'handoff')
} finally {
  await browser.close()
}
