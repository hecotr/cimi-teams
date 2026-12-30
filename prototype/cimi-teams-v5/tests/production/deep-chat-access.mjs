import assert from 'node:assert/strict'
export async function run(ctx) {
  const {
    p,
    q,
    peer,
    base,
    check,
    runWith,
    route,
    field,
    btn,
    click,
    modal,
    reload,
    shot,
    api,
    origin,
    project,
  } = ctx
  await check(q, '独立复核人切为观察员后，告警入口打开真实账号面板，恢复权限后再次可写', async () => {
    const path = base + '/members/' + peer.id
    await route(q, 'home')
    try {
      await runWith(p, path, 'PATCH', { role: 'VIEWER' })
      await reload(q)
      assert.ok(await field(q, '输入工作内容').isDisabled())
      await click(q.locator('.shell-warning'), '切换身份')
      await modal(q).getByText(peer.name, { exact: true }).waitFor()
      assert.equal((await api(q, '/me')).id, peer.id)
      await shot(q, 'viewer')
    } finally {
      await runWith(p, path, 'PATCH', { role: 'MEMBER' })
      await reload(q)
    }
    assert.ok(await field(q, '输入工作内容').isEnabled())
    return { project: project.id, account: peer.id, roles: ['MEMBER', 'VIEWER', 'MEMBER'] }
  })
  await check(q, '仅断开本浏览器网络，启动真实工作台失败后重新连接并核对空间身份', async () => {
    const offline = []
    const failure = (r) => {
      if (r.failure()?.errorText?.includes('INTERNET_DISCONNECTED')) offline.push(new URL(r.url()).pathname)
    }
    let dropped = false
    const drop = async (r) => {
      if (!dropped && r.url() === origin + '/api/v1/me' && r.ok()) {
        dropped = true
        await q.context().setOffline(true)
      }
    }
    q.on('requestfailed', failure)
    q.on('response', drop)
    try {
      await q.reload({ waitUntil: 'domcontentloaded' })
      await btn(q, '重新连接').waitFor()
      assert.ok(offline.length)
      await shot(q, 'offline')
    } finally {
      q.off('response', drop)
      q.off('requestfailed', failure)
      await q.context().setOffline(false)
    }
    await click(q, '重新连接')
    await q.locator('.main-area').waitFor()
    assert.equal((await api(q, '/me')).id, peer.id)
    assert.ok((await api(q, '/projects')).some((x) => x.id === project.id))
    return { offlinePaths: offline, project: project.id, actor: peer.id }
  })
}
