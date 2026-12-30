import { mkdir, writeFile } from 'node:fs/promises'

export const run = Date.now().toString(36)
export const evidence = 'test-results/business/' + run
export const results = []
await mkdir(evidence, { recursive: true })

export async function record(label, ids, page) {
  if (page) await page.screenshot({ path: evidence + '/' + label + '.png', animations: 'disabled' })
  results.push({ label, ...ids })
  await writeFile(evidence + '/results.json', JSON.stringify(results, null, 2))
  console.log('PASS', label, JSON.stringify(ids))
}
