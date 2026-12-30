import assert from 'node:assert/strict'
import { mkdir, writeFile } from 'node:fs/promises'
import { resolve } from 'node:path'
import { pathToFileURL } from 'node:url'
import { launch } from './browser.mjs'

const reference = pathToFileURL(resolve('dist/index.html')).href
const rebuilt = pathToFileURL(resolve('test-results/offline/index.html')).href
const surfaces = [
  'home',
  'team/sprint',
  'team/sprint/task-T-101',
  'tasks',
  'assets',
  'teams',
  'monitor',
  'bots',
  'routines',
  'settings',
  'artifacts',
  'evolution',
]
const dir = 'test-results/parity'
await mkdir(dir, { recursive: true })
const browser = await launch()
const errors = []
const rows = []
async function shot(url, route, viewport, filename) {
  const page = await browser.newPage({ viewport, reducedMotion: 'reduce' })
  page.on('pageerror', (e) => errors.push(e.message))
  try {
    await page.addInitScript(() => {
      let n = 71
      Math.random = () => (n = (n * 48271) % 2147483647) / 2147483647
    })
    await page.clock.setFixedTime(new Date('2026-12-29T07:00:00Z'))
    await page.goto(url + '#/' + route)
    await page.locator('.main-area').waitFor()
    await page.evaluate(() => document.fonts.ready)
    await page.waitForTimeout(330)
    const structure = await page.locator('body').evaluate((body) => [
      body.innerText,
      Array.from(body.querySelectorAll('button,input,textarea,select,[role=tab]'))
        .filter((el) => el.getClientRects().length)
        .map((el) => {
          const { x, y, width, height } = el.getBoundingClientRect()
          return [el.getAttribute('aria-label'), el.textContent, x, y, width, height]
        }),
    ])
    const bytes = await page.screenshot({ path: dir + '/' + filename + '.png', animations: 'disabled' })
    return { pixels: bytes.toString('base64'), structure }
  } finally {
    await page.close()
  }
}
try {
  const diff = await browser.newPage()
  for (const viewport of [
    { width: 1440, height: 900 },
    { width: 390, height: 844 },
  ]) {
    for (const route of surfaces) {
      const key = route.replaceAll('/', '_') + '-' + viewport.width
      const png = await Promise.all(
        [reference, rebuilt].map((url, i) => shot(url, route, viewport, key + (i ? '-after' : '-before'))),
      )
      // Finish collecting all viewports, even when the first layout differs.
      const [before, after] = png.map((shot) => shot.structure)
      const controls = []
      for (let index = 0; index < Math.max(before[1].length, after[1].length); index++) {
        const a = before[1][index]
        const b = after[1][index]
        if (JSON.stringify(a) !== JSON.stringify(b)) controls.push({ index, before: a, after: b })
      }
      const textChanged = before[0] !== after[0]
      const compare = async (pair) =>
        diff.evaluate(
          async (images) => {
            const data = await Promise.all(
              images.map(async (value) => {
                const img = new Image()
                img.src = 'data:image/png;base64,' + value
                await img.decode()
                const context = new OffscreenCanvas(img.width, img.height).getContext('2d')
                context.drawImage(img, 0, 0)
                return context.getImageData(0, 0, img.width, img.height).data
              }),
            )
            let delta = 0,
              peak = 0
            for (let n = 0; n < data[0].length; n += 4) {
              let changed = false
              for (let i = n; i < n + 4; i++) {
                const distance = Math.abs(data[0][i] - data[1][i])
                if (distance) changed = true
                peak = Math.max(peak, distance)
              }
              if (changed) delta++
            }
            return { pixels: delta, peak }
          },
          pair.map((view) => view.pixels),
        )
      const { pixels, peak } = await compare(png)
      let repeated = null
      if (pixels) {
        const second = await shot(reference, route, viewport, key + '-control')
        assert.deepEqual(second.structure, before, key)
        repeated = await compare([second, png[1]])
      }
      rows.push({ key, pixels, peak, repeated, textChanged, controls })
      console.log(key, pixels, peak, repeated)
    }
  }
  assert.deepEqual(errors, [])
  await writeFile(dir + '/results.json', JSON.stringify(rows, null, 2))
  // Repeated captures of the reference itself vary slightly along antialiased edges.
  const changed = (pair) => pair.pixels > 20 || pair.peak > 12
  assert.deepEqual(
    rows.filter((x) => x.textChanged || x.controls.length || (changed(x) && changed(x.repeated))),
    [],
  )
} finally {
  await browser.close()
}
