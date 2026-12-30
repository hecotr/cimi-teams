import { appendFileSync, mkdirSync } from 'node:fs'
import { basename } from 'node:path'

// Capture only action names, endpoints and response codes. Never collect input values or headers.
export async function observe(page, role, directory) {
  if (!process.env.CIMI_TRACE) return
  const name = basename(process.argv[1], '.mjs')
  const folder = directory + 'observations/'
  mkdirSync(folder, { recursive: true })
  const record = (row) =>
    appendFileSync(
      folder + name + '.jsonl',
      JSON.stringify({
        at: new Date().toISOString(),
        role,
        ...row,
      }) + '\n',
    )
  page.on('pageerror', (error) => record({ type: 'error', message: error.message.slice(0, 160) }))
  page.on('response', (response) => {
    const { pathname } = new URL(response.url())
    if (!pathname.startsWith('/api/v1/')) return
    const method = response.request().method()
    if (method !== 'GET' || response.status() >= 400)
      record({ type: 'response', method, pathname, status: response.status() })
  })
  await page.exposeBinding('__recordTeamsControl', (_, row) => record(row))
  await page.addInitScript(() => {
    function observe(event) {
      // A modal backdrop re-targets a native pointer event to the dialog itself.
      const el = event.target.matches('dialog[data-audit]')
        ? event.target
        : event.target.closest('button,summary,select,textarea,input,a,[role=button],[role=tab],[role=link]')
      if (!el || !event.isTrusted) return
      const field = el.matches('textarea,select,input')
      if (el.type === 'password' || (field && event.type === 'click')) return
      const title =
        el.getAttribute('aria-label') ||
        el.title ||
        el.labels?.[0]?.firstChild?.textContent ||
        el.placeholder ||
        (!field && el.innerText) ||
        el.tagName
      window.__recordTeamsControl({
        type: event.type,
        id: el.closest('[data-audit]')?.dataset.audit,
        route:
          location.hash.split('/')[1] || (document.querySelector('input[type=password]') ? 'login' : 'home'),
        control: el.tagName.toLowerCase(),
        caption: String(title).trim().replace(/\s+/g, ' ').slice(0, 72),
      })
    }
    for (const event of ['click', 'change']) document.addEventListener(event, observe, true)
  })
}
