import { appendFileSync } from 'node:fs'
import { launch as launchOriginal } from '../browser.mjs'

function watch() {
  const seen = new Set()
  const compact = (text) => (text || '').trim().replace(/\s+/g, ' ').slice(0, 94)
  const visible = (e) =>
    !!e?.getClientRects().length &&
    e.getBoundingClientRect().height > 0 &&
    getComputedStyle(e).visibility !== 'hidden'
  const dialog = () => Array.from(document.querySelectorAll('dialog[open]')).at(-1)
  const info = (e) => {
    const hint =
      e.getAttribute('aria-label') ||
      e.title ||
      e.placeholder ||
      e.labels?.[0]?.querySelector('span')?.innerText
    const label = compact(
      hint || (e.matches('input,select,textarea') ? e.labels?.[0]?.childNodes[0]?.textContent : e.innerText),
    )
    const state = e.matches('input[type=checkbox],input[type=radio]')
      ? e.checked
      : e.matches('summary')
        ? e.parentElement.open
        : e.getAttribute('aria-pressed')
    const options = e.matches('select') ? [...e.options].map((o) => compact(o.textContent)) : undefined
    const rect = e.getBoundingClientRect()
    return {
      id: e.dataset.audit,
      label,
      tag: e.localName,
      type: e.type,
      disabled: !!e.disabled,
      state,
      options,
      route: decodeURIComponent(location.hash.slice(2)) || 'home',
      panel: compact(e.closest('dialog')?.getAttribute('aria-label')),
      width: innerWidth,
      box: [rect.x, rect.y, rect.width, rect.height].map(Math.round),
    }
  }
  const output = (events) => {
    if (events.length) console.debug('__V5_AUDIT__' + JSON.stringify(events))
  }
  const collect = () => {
    const events = []
    const top = dialog() || document
    for (const e of top.querySelectorAll('[data-audit]')) {
      if (!visible(e)) continue
      const o = info(e)
      const key = JSON.stringify([o.id, o.route, o.label, o.disabled, o.state, o.options, o.width, o.panel])
      if (!seen.has(key)) {
        seen.add(key)
        events.push({ ...o, kind: 'visible' })
      }
    }
    output(events)
  }
  let pending = false
  const tick = () => {
    if (!pending) {
      pending = true
      requestAnimationFrame(() => {
        pending = false
        collect()
      })
    }
  }
  new MutationObserver(tick).observe(document, {
    subtree: true,
    childList: true,
    characterData: true,
    attributes: true,
    attributeFilter: ['open', 'disabled', 'aria-pressed', 'aria-label', 'class'],
  })
  addEventListener('resize', tick)
  addEventListener('load', tick)
  const act = (ev) => {
    const e = ev.target.closest?.('[data-audit]')
    if (!e || !visible(e) || e.disabled || (e.localName === 'dialog' && ev.target !== e)) return
    if (
      (ev.type === 'click' && e.matches('input,select,textarea')) ||
      (ev.type === 'input' && e.matches('select,input[type=radio],input[type=checkbox],input[type=file]'))
    )
      return
    if (ev.type === 'change' && !e.matches('select,input[type=radio],input[type=checkbox],input[type=file]'))
      return
    const o = info(e)
    if (e.matches('select')) o.selected = compact(e.selectedOptions[0]?.textContent)
    output([{ ...o, kind: ev.type }])
    tick()
  }
  for (const kind of ['click', 'change', 'input']) document.addEventListener(kind, act, true)
}

export async function launch() {
  const browser = await launchOriginal()
  const newPage = browser.newPage.bind(browser)
  browser.newPage = async (options, scenario) => {
    const page = await newPage(options)
    const account =
      Object.entries(options?.extraHTTPHeaders || {}).find(
        ([k]) => k.toLowerCase() === 'x-cimi-local-user',
      )?.[1] || 'me'
    const log = process.env.V5_TRACE
    page.on('console', (m) => {
      const t = m.text()
      if (!t.startsWith('__V5_AUDIT__')) return
      const rows = JSON.parse(t.slice('__V5_AUDIT__'.length)).map((r) => ({
        ...r,
        account,
        case: scenario || globalThis.auditCase || '业务',
      }))
      appendFileSync(log, rows.map((x) => JSON.stringify(x)).join('\n') + '\n')
    })
    await page.addInitScript(watch)
    return page
  }
  return browser
}
