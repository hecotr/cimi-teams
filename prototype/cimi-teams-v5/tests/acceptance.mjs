import { evidence, results, run } from './evidence.mjs'
import { writeFile } from 'node:fs/promises'
import { origin } from './production/session.mjs'
import { verify } from './readback.mjs'

// One batch, one local database. Each module closes its own browser before the next one starts.
await import('./business.mjs')
await import('./live-delivery.mjs')
await import('./routines-live.mjs')
await import('./live-directory.mjs')
await verify(results)
if (process.env.CIMI_URL === origin) {
  await writeFile('test-results/production/batch.txt', run + '\n')
}
console.log('PASS 10/10', evidence + '/results.json')
console.log('Repeat the read-only verification with npm run test:readback -- ' + run)
