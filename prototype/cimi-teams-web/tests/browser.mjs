import { chromium } from 'playwright-core'
import { existsSync } from 'node:fs'
import { resolve } from 'node:path'
import { pathToFileURL } from 'node:url'
export const url = process.env.CIMI_URL || pathToFileURL(resolve('dist/index.html')).href
export const launch = async () =>
  chromium.launch({
    executablePath: [
      process.env.CHROME_PATH,
      'C:/Program Files/Google/Chrome/Application/chrome.exe',
      'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe',
      '/usr/bin/chromium',
      '/usr/bin/google-chrome',
      '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome',
    ].find((x) => x && existsSync(x)),
    headless: true,
  })
export const shot = async (page, name) => {
  await page.evaluate(() => document.fonts.ready)
  await page.waitForTimeout(360)
  await page.screenshot({ path: 'docs/screens/' + name + '.png', animations: 'disabled' })
}
export async function display(p, route, width, height, name) {
  await p.setViewportSize({ width, height })
  await p.goto(url + '#/' + route)
  await p.waitForTimeout(150)
  await shot(p, name)
}
