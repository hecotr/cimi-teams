import { launch } from './observe.mjs'
import { writeFileSync, readFileSync } from 'node:fs'
import assert from 'node:assert/strict'

const dir = 'test-results/audit/'
const base = 'http://127.0.0.1:5187'
const output = dir + 'connected-conversation-check.json'
process.env.V5_TRACE = dir + 'connected-conversation.jsonl'
writeFileSync(process.env.V5_TRACE, '')
const browser = await launch()
const results = []
const pause = (ms) => new Promise((done) => setTimeout(done, ms))
const reply = (route, data) => route.fulfill({ json: { code: 'OK', data } })
const error = (route, message) => route.fulfill({ status: 503, json: { code: 'AUDIT_UNAVAILABLE', message } })

// Mocked pages have their own in-memory project and receive no API responses from the server.
function isolatedApi(mode) {
  const project = {
    id: 'audit-workspace',
    name: '隔离补验空间',
    status: 'ACTIVE',
    description: '',
    ownerUserId: 'yan',
    myRole: 'OWNER',
  }
  const state = {
    views: new Map(),
    created: 0,
    updates: 0,
    declines: 0,
    invited: true,
    admin: mode === 'admin' || mode === 'stale',
  }
  state.handle = async (route, path, request, url) => {
    const get = request.method() === 'GET'
    if (get) {
      if (path === '/me')
        return reply(route, { id: 'yan', displayName: '陈研', roles: state.admin ? ['ADMIN'] : ['USER'] })
      if (path === '/projects') return reply(route, mode === 'first' && !state.created ? [] : [project])
      if (path === '/me/workbench/views')
        return reply(route, state.views.get(url.searchParams.get('projectId') || '') || {})
      if (path === '/projects/audit-workspace/members')
        return reply(route, [{ userId: 'yan', role: 'OWNER' }])
      if (path === '/me/todos') return reply(route, { items: [], nextCursor: null })
      if (path === '/me/notifications/unread-count') return reply(route, { unreadCount: 0 })
      if (path === '/team-invitations' && mode === 'invitation' && state.invited)
        return reply(route, [
          { id: 'audit-invitation', projectId: project.id, teamName: '补验组 · 仅页面样例' },
        ])
      if (
        [
          '/agents',
          '/teams',
          '/tasks',
          '/conversations',
          '/project-invitations',
          '/team-invitations',
          '/projects/audit-workspace/library',
          '/projects/audit-workspace/routines',
          '/projects/audit-workspace/invitations',
        ].includes(path)
      )
        return reply(route, [])
    }
    if (
      path === '/team-invitations/audit-invitation:decline' &&
      request.method() === 'POST' &&
      mode === 'invitation'
    ) {
      state.declines++
      await pause(350)
      if (state.declines === 1) return error(route, '本页模拟邀请处理失败')
      state.invited = false
      return reply(route, {})
    }
    if (path === '/projects' && request.method() === 'POST' && mode === 'first') {
      const body = request.postDataJSON()
      state.created++
      Object.assign(project, body)
      await pause(350)
      return reply(route, project)
    }
    if (path === '/me/workbench/views' && request.method() === 'PUT') {
      const key = url.searchParams.get('projectId') || ''
      state.updates++
      if (mode === 'sync' && state.updates === 1) return error(route, '本页模拟同步中断')
      const data = state.views.get(key) || {},
        versions = {}
      for (const [k, v] of Object.entries(request.postDataJSON())) {
        versions[k] = v.version + 1
        data[k] = { ...v, version: versions[k] }
      }
      state.views.set(key, data)
      return reply(route, versions)
    }
    if (path.startsWith('/projects/audit-workspace/library/') && request.method() === 'PUT')
      return reply(route, { value: { revision: 1 } })
    throw new Error('意外的页面模拟请求 ' + request.method() + ' ' + path)
  }
  state.workspace = () => state.views.get(project.id)
  state.project = project
  return state
}

async function check(name, mode, route, run) {
  const p = await browser.newPage(
    {
      viewport: { width: 1440, height: 900 },
      serviceWorkers: 'block',
      extraHTTPHeaders: { 'X-Cimi-Local-User': 'yan' },
    },
    '会话补验 ' + name,
  )
  const ids = new Set(),
    errors = [],
    profiles = []
  const mock = ['real', 'reconnect'].includes(mode) ? null : isolatedApi(mode)
  let retry = false
  p.setDefaultTimeout(6500)
  p.on('pageerror', (e) => errors.push(e.message))
  await p.addInitScript(() => {
    if (!sessionStorage.getItem('cimi.local.user')) sessionStorage.setItem('cimi.local.user', 'yan')
  })
  // Never forward a write, or any request outside the dedicated local application.
  await p.route('**/*', async (r) => {
    const request = r.request(),
      url = new URL(request.url())
    try {
      assert.equal(url.origin, base)
      if (!url.pathname.startsWith('/api/')) {
        assert.equal(request.method(), 'GET')
        return await r.continue()
      }
      assert.ok(url.pathname.startsWith('/api/v1/'))
      const path = url.pathname.slice(7)
      if (mock) return await mock.handle(r, path, request, url)
      const account = request.headers()['x-cimi-local-user']
      assert.ok(['yan', 'guest'].includes(account), '账号不在本次测试范围')
      assert.equal(request.method(), 'GET', '只允许只读接口')
      if (path === '/me') {
        if (mode === 'reconnect' && !retry) {
          retry = true
          return await error(r, '本页模拟首次连接失败')
        }
        profiles.push(account)
      }
      await r.continue()
    } catch (e) {
      if (!p.isClosed()) errors.push(e.message)
      await r.abort().catch(() => {})
    }
  })
  const by = (id) => p.locator('[data-audit="' + id + '"]')
  const btn = (label) => p.getByRole('button', { name: label, exact: true }).first()
  const has = (text) => p.getByText(text, { exact: false }).first().waitFor()
  const act = async (id, kind = 'click', value) => {
    await by(id).first()[kind](value)
    ids.add(id)
  }
  const view = async (route) => {
    await p.goto(base + '/#/' + route)
    await p.locator('main').first().waitFor()
  }
  const expectText = async (selector, re) => assert.match(await p.locator(selector).first().innerText(), re)
  try {
    await view(route)
    const actual = await run({ p, by, btn, act, has, mock, profiles, expectText, view })
    assert.ok(ids.size)
    assert.deepEqual(errors, [])
    results.push({ name, ok: true, actual, ids: [...ids] })
    console.log('PASS', name, [...ids])
  } catch (e) {
    const details = [...errors, e.message].join(' ').slice(0, 375)
    console.error(
      'FAIL',
      name,
      details,
      (
        await p
          .locator('body')
          .innerText()
          .catch(() => '')
      ).slice(-200),
    )
    results.push({ name, ok: false, actual: name + '未达到预期，' + details.split('\n')[0], ids: [...ids] })
  } finally {
    await p.close()
    writeFileSync(output, JSON.stringify(results, null, 2) + '\n')
  }
}
try {
  await check('服务连接 · 运行记录', 'real', 'home', async ({ p, act, btn, has, profiles }) => {
    await btn('服务连接').click()
    await has('当前账号已连接 Java 服务')
    await act('main-428-11')
    await p.waitForURL(/#\/monitor$/)
    await has('运行与效能')
    assert.deepEqual(profiles, ['yan'])
    return '陈研通过真实联调页面打开服务连接，查看运行记录跳到运行与效能，账号与空间未切换。仅验证入口。'
  })
  await check('服务连接 · 个人偏好', 'real', 'home', async ({ p, act, btn, has, profiles }) => {
    await btn('服务连接').click()
    await act('main-429-11')
    await p.waitForURL(/#\/personal$/)
    await has('外观与会话')
    await has('通知与私人助理')
    assert.deepEqual(profiles, ['yan'])
    return '真实联调页从服务连接进入个人偏好，可见外观、会话、通知和私人助理设置，未修改任何选项。'
  })
  await check('本地联调账号切换', 'real', 'personal', async ({ p, by, btn, act, profiles, expectText }) => {
    await expectText('.identity', /陈研/)
    await btn('服务连接').click()
    assert.equal(await by('Accounts-54-11').inputValue(), 'yan')
    // Let the application provide its selected account header after the reload.
    await p.context().setExtraHTTPHeaders({})
    await act('Accounts-54-11', 'selectOption', 'guest')
    await p.locator('.identity').filter({ hasText: '顾言' }).waitFor()
    assert.equal(new URL(p.url()).hash, '')
    await btn('服务连接').click()
    assert.equal(await by('Accounts-54-11').inputValue(), 'guest')
    assert.deepEqual(profiles, ['yan', 'guest'])
    return '真实联调页从陈研切换到顾言，重载时重新读取顾言账号，旧个人偏好地址清除，头像姓名及联调账号同步更新。'
  })
  await check(
    '首次连接故障模拟 · 恢复真实读取',
    'reconnect',
    'home',
    async ({ p, has, act, profiles, expectText }) => {
      await has('暂时无法打开工作台')
      await has('本页模拟首次连接失败')
      await act('main-821-11')
      await p.locator('.identity').filter({ hasText: '陈研' }).waitFor()
      assert.deepEqual(profiles, ['yan'])
      await expectText('main', /今天想和团队一起做点什么/)
      return '仅在此页模拟首次身份读取 503，界面显示具体原因。点重新连接后恢复真实只读请求并进入陈研工作台。'
    },
  )
  await check('页面模拟 · 无私人助理的空间', 'missing', 'overview', async ({ p, act, has }) => {
    await has('尚未指定 Main Bot')
    await act('activity-220-13')
    await p.waitForURL(/#\/settings$/)
    await has('个人偏好')
    return '页面模拟无 Bot 的工作空间，概览显示尚未指定 Main Bot，点击设置 Main Bot 后到达设置页，可见个人偏好入口。未创建助理。'
  })
  await check(
    '页面模拟 · 团队邀请拒绝失败与重试',
    'invitation',
    'teams',
    async ({ p, act, by, has, mock }) => {
      await has('补验组 · 仅页面样例')
      await act('directory-270-11')
      assert.ok(await by('directory-273-11').isDisabled())
      assert.ok(await by('directory-270-11').isDisabled())
      await has('本页模拟邀请处理失败')
      assert.ok(await by('directory-270-11').isEnabled())
      const reload = p.waitForEvent('load')
      await act('directory-270-11')
      await reload
      await by('directory-225-9').first().waitFor()
      assert.equal(mock.declines, 2)
      assert.equal(await by('directory-270-11').count(), 0)
      assert.ok(!(await p.locator('main').innerText()).includes('补验组'))
      return '页面模拟一条邀请和首次拒绝失败。等待时两个按钮均禁用，失败显示原因且可重试，第二次拒绝后刷新邀请消失。未创建或处理真实邀请。'
    },
  )
  await check('页面模拟 · 首次创建工作空间', 'first', 'home', async ({ p, by, act, mock, has }) => {
    await has('创建第一个工作空间')
    await act('main-826-11', 'fill', '   ')
    assert.ok(await by('main-827-11').isDisabled())
    await act('main-826-11', 'fill', '字'.repeat(69))
    assert.equal((await by('main-826-11').inputValue()).length, 64)
    await act('main-826-11', 'fill', '  离线交接验收空间  ')
    const reload = p.waitForEvent('load')
    await act('main-827-11')
    assert.ok(await by('main-827-11').isDisabled())
    await reload
    await p.locator('.team-switch').filter({ hasText: '离线交接验收空间' }).waitFor()
    assert.equal(mock.created, 1)
    assert.equal(mock.project.name, '离线交接验收空间')
    return '在页面内模拟空空间列表及创建响应。空格禁止提交，长度截到 64，提交时禁用，收到一次去除首尾空格的名称，刷新后显示新空间。真实服务未创建空间。'
  })
  await check('页面模拟 · 工作台同步失败后重试', 'sync', 'home', async ({ p, by, btn, act, has, mock }) => {
    await btn('收起工作摘要').click()
    await has('本页模拟同步中断')
    await act('main-773-22')
    await by('main-773-22').waitFor({ state: 'hidden' })
    assert.equal(mock.updates, 2)
    await p.reload()
    await btn('展开工作摘要').waitFor()
    assert.equal(await p.locator('.digest').count(), 0)
    return '仅页面模拟工作台写入，第一次保存摘要折叠状态失败并提示，点重试同步后警告消失，刷新仍折叠。没有修改服务端偏好。'
  })
  await check('页面模拟 · 管理员新建 Bot 可见范围', 'admin', 'bots', async ({ p, by, act, btn, mock }) => {
    await btn('添加 Bot').click()
    await by('directory-819-15').filter({ hasText: '手动创建' }).click()
    assert.equal(await by('directory-1001-25').inputValue(), 'private')
    await act('directory-1001-25', 'selectOption', 'workspace')
    assert.equal(await by('directory-1001-25').inputValue(), 'workspace')
    await act('directory-1001-25', 'selectOption', 'private')
    assert.equal(await by('directory-1001-25').inputValue(), 'private')
    await btn('取消').click()
    assert.equal(await by('directory-1001-25').count(), 0)
    assert.equal(mock.updates, 0)
    return '所有接口均为页面模拟。新建 Bot 默认为仅自己，可切换至工作空间成员再切回，取消退出。未保存新 Bot，未验证跨账号可见性。'
  })
  await check(
    '页面模拟 · 失去创建资格后再开草稿',
    'stale',
    'bots',
    async ({ p, by, act, btn, has, mock }) => {
      await btn('添加 Bot').click()
      await by('directory-819-15').filter({ hasText: '手动创建' }).click()
      await by('directory-594-9').first().fill('仅本页的未发布草稿')
      const saved = p.waitForResponse(
        (resp) => resp.url().includes('/me/workbench/views?') && resp.request().method() === 'PUT',
      )
      await btn('保存草稿').click()
      await saved
      assert.equal(mock.workspace().DIRECTORY.content.botDrafts.length, 1)
      mock.admin = false
      await p.reload()
      await btn('继续编辑').click()
      await has('没有配置权限')
      await act('directory-608-37')
      await btn('继续编辑').waitFor()
      assert.equal(await by('directory-594-9').count(), 0)
      return '页面模拟先保存未发布草稿，再撤去该页面样例的创建资格。重开草稿显示没有配置权限，点击返回回到草稿列表且未开放编辑。'
    },
  )
  const hits = readFileSync(process.env.V5_TRACE, 'utf8')
    .trim()
    .split('\n')
    .map((x) => JSON.parse(x))
    .filter((x) => x.kind !== 'visible')
  const ids = new Set(results.filter((r) => r.ok).flatMap((r) => r.ids))
  console.log(
    '通过场景',
    results.filter((r) => r.ok).length,
    '覆盖控件',
    ids.size,
    '无直接交互记录',
    [...ids].filter((i) => !hits.some((h) => h.id === i)),
  )
  if (results.some((r) => !r.ok)) process.exitCode = 1
} finally {
  await browser.close()
}
