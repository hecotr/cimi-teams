import { setTimeout as sleep } from 'node:timers/promises'

// macOS headless Chromium opens a native popup on arrow keys. Send text through Chromium's
// keyboard handler for type-ahead, including CJK characters missing from Playwright's US key map.
// A selectOption fallback is never counted as a trusted change by the event recorder.
const last = new WeakMap()
export async function chooseOption(locator, value, label) {
  if ((await locator.inputValue()) === value) return 'readback'
  const page = locator.page()
  const previous = last.get(page)
  if (previous?.id === (await locator.getAttribute('data-audit'))) {
    const remaining = 1100 - (Date.now() - previous.time)
    if (remaining > 0) await sleep(remaining)
  }
  await locator.focus()
  const client = await page.context().newCDPSession(page)
  try {
    for (const key of label.trim().slice(0, 12)) {
      await client.send('Input.dispatchKeyEvent', { type: 'keyDown', key, text: key, unmodifiedText: key })
      await client.send('Input.dispatchKeyEvent', { type: 'keyUp', key })
      if ((await locator.inputValue()) === value) return 'keyboard'
    }
  } finally {
    last.set(page, { id: await locator.getAttribute('data-audit'), time: Date.now() })
    await client.detach()
  }
  await locator.selectOption(value)
  return 'selectOption'
}
