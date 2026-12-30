// Acceptance only. Delay the second worker after its real RUNNING receipt. No request,
// response, authentication, Kafka delivery, calculation or persistence is replaced.
import { readFileSync } from 'node:fs'
import assert from 'node:assert/strict'
import { setTimeout as sleep } from 'node:timers/promises'
const { STATE, MODE, TEAMS_WORKER_ID, CIMI_DELAY_BATCH, ROOT } = process.env
assert.equal(MODE, 'acceptance')
assert.equal(TEAMS_WORKER_ID, 'teams-acceptance-dispatch')
assert.ok(CIMI_DELAY_BATCH && process.send)
const revision = readFileSync(STATE + '/ready', 'utf8').trim()
const { teamsDriver } = await import(
  ROOT + '/.trellis/.runtime/teams-releases/' + revision + '/worker/dist/local.js'
)
const actual = teamsDriver.execute.bind(teamsDriver)
let hold = true
const released = new Set()
process.on('message', (command) => {
  if (command === 'release') hold = false
  else if (command === 'hold') hold = true
  else released.add(command)
  process.send({ command })
})
process.on('disconnect', () => process.exit(1))
teamsDriver.execute = (input) =>
  actual({
    ...input,
    ready: async (session) => {
      await input.ready(session)
      const marker = CIMI_DELAY_BATCH + ' 延时核算'
      if (
        !hold ||
        !(
          input.context.task?.title?.includes(marker) ||
          input.context.deltaMessages.some((message) => message.text.includes(marker))
        )
      )
        return
      const id = input.activationId
      process.send({ running: id })
      const start = Date.now()
      while (hold && !released.has(id) && Date.now() - start < 65000)
        await sleep(35, undefined, { signal: input.signal })
    },
  })
