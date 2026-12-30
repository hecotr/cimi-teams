import { observe } from './observe.mjs'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'

export const origin = process.env.CIMI_DRILL === '1' ? 'https://127.0.0.1:5445' : 'https://127.0.0.1:5444'
export const results = fileURLToPath(new URL('../../test-results/production/', import.meta.url))
export const fixture = () => JSON.parse(readFileSync(results + 'fixture.json', 'utf8'))

export async function actor(browser, role) {
  assert.ok(['owner', 'dev', 'reviewer', 'guest'].includes(role))
  const path = new URL(
    '../../../../.trellis/.runtime/teams-acceptance/initial/' + role + '.txt',
    import.meta.url,
  )
  const page = await browser.newPage({
    viewport: { width: 1440, height: 940 },
    ignoreHTTPSErrors: true,
    extraHTTPHeaders: { Origin: origin },
  })
  page.setDefaultTimeout(18000)
  await observe(page, role, results)
  await page.goto(origin + '/')
  await page.getByLabel('账号', { exact: true }).fill(role)
  await page.getByLabel('密码', { exact: true }).fill(readFileSync(path, 'utf8').trim())
  const ready = page.waitForResponse((r) => r.url() === origin + '/api/v1/me')
  const posted = page.waitForResponse((r) => r.url() === origin + '/auth/login')
  await page.getByRole('button', { name: '登录', exact: true }).click()
  assert.equal((await posted).status(), 303, '登录应成功并跳转')
  const user = await ready
  assert.equal(user.status(), 200, role + ' /me status')
  const { data } = await user.json()
  assert.equal(data.username, role)
  assert.equal(data.roles.includes('SUPER_ADMIN'), role === 'owner')
  await page.locator('.main-area,.start-workbench').first().waitFor()
  if (role !== 'guest' && !process.argv[1].endsWith('/setup.mjs')) {
    const summary = page.locator('.team-switch summary')
    const name = 'Cimi Teams 交付验收'
    if ((await summary.count()) && (await summary.innerText()).trim() !== name) {
      await summary.click()
      await page.locator('.team-switch').getByRole('button', { name, exact: true }).click()
      await summary.filter({ hasText: name }).waitFor()
    }
  }
  return page
}

export async function api(page, path, method = 'GET', data, headers) {
  const response = await page.request.fetch(origin + '/api/v1' + path, { method, data, headers })
  const body = await response.json()
  assert.equal(
    body.code,
    'OK',
    method + ' ' + path + ' ' + response.status() + ' ' + JSON.stringify(body).slice(0, 300),
  )
  return body.data
}

// Use a fresh, isolated cookie jar for each role in the service readback tests.
const jars = new Map()
const aliases = { me: 'owner', lu: 'dev', yan: 'reviewer', guest: 'guest' }
export const serviceId = (id) => fixture().users[aliases[id]]
export async function serviceFetch(url, user, options = {}) {
  const target = new URL(url, origin)
  assert.equal(target.origin, origin)
  assert.ok(target.pathname.startsWith('/api/v1/'))
  if (!jars.has(user))
    jars.set(
      user,
      (async () => {
        const role = aliases[user]
        assert.ok(role)
        const path = new URL(
          '../../../../.trellis/.runtime/teams-acceptance/initial/' + role + '.txt',
          import.meta.url,
        )
        const { request } = await import('playwright-core')
        const jar = await request.newContext({
          ignoreHTTPSErrors: true,
          extraHTTPHeaders: { Origin: origin },
        })
        const logged = await jar.post(origin + '/auth/login', {
          form: {
            username: role,
            password: readFileSync(path, 'utf8').trim(),
          },
          maxRedirects: 0,
        })
        assert.equal(logged.status(), 303)
        const me = await (await jar.get(origin + '/api/v1/me')).json()
        assert.equal(me.data.id, serviceId(user))
        return jar
      })(),
    )
  const jar = await jars.get(user)
  const r = await jar.fetch(target.href, {
    method: options.method,
    headers: options.headers,
    data: options.body,
  })
  const body = await r.body()
  const result = new Response(body.length ? body : null, { status: r.status(), headers: r.headers() })
  await r.dispose()
  return result
}
