// Run after the local production fixture is ready. Only dev writes a personal view.
// CIMI_TRACE=1 node tests/production/resources.mjs
import { strict as assert } from 'node:assert'
import { writeFileSync } from 'node:fs'
import { launch } from '../browser.mjs'
import { origin, actor, api, fixture, results } from './session.mjs'

const f = fixture()
const batch = 'resources-' + Date.now().toString(36)
const report = {
  batch,
  fixture: f.run,
  origin,
  started: new Date().toISOString(),
  passed: [],
  denied: [],
  gaps: [],
}
const save = () => writeFileSync(results + 'resources.json', JSON.stringify(report, null, 2) + '\n')
const pass = (name, details = {}) => {
  report.passed.push({ name, ...details })
  console.log('PASS', name)
  save()
}
const gap = (name, details) => {
  report.gaps.push({ name, details })
  console.error('FAIL', name, details)
  save()
}
const run = async (name, fn) => {
  try {
    await fn()
  } catch (error) {
    gap(name, error.message.slice(0, 450))
  }
}
const lib = '/projects/' + f.projectId + '/library'
const views = '/me/workbench/views?projectId=' + f.projectId
const browser = await launch()
const button = (p, name) => p.getByRole('button', { name, exact: true }).first()
const shot = async (p, key) => p.screenshot({ path: results + 'resources-' + key + '.png' })
const post = (p, path, data, key) =>
  api(p, path, 'POST', data, key ? { 'Idempotency-Key': batch + '-' + key } : undefined)
const rows = async (p, key) => (await api(p, lib)).filter((x) => x.key === key)
async function denied(p, path, statuses = [403], method = 'GET', data) {
  const res = await p.request.fetch(origin + '/api/v1' + path, { method, data })
  const body = await res.json()
  const entry = { role: p.role, path, status: res.status(), method, code: body.code }
  assert.ok(statuses.includes(entry.status) && body.code !== 'OK', JSON.stringify(entry))
  report.denied.push(entry)
  save()
}
async function assets(p) {
  await p.goto('about:blank')
  const start = Date.now()
  await p.goto(origin + '/#/assets')
  await p.locator('.main-area').first().waitFor({ timeout: 18000 })
  ;(report.loads ??= []).push({ role: p.role, durationMs: Date.now() - start })
}
try {
  const [owner, dev, guest] = await Promise.all(
    ['owner', 'dev', 'guest'].map(async (role) => {
      const p = await actor(browser, role)
      p.role = role
      p.setDefaultTimeout(6500)
      return p
    }),
  )
  const resource = {
    title: '换班响应规程 ' + batch,
    type: '经验',
    category: '经验',
    scope: '工作空间',
    bindings: [],
    source: '工单交接记录',
    content: '先核实退件入库批次，再按批次号与物流台账核对。',
    expiry: '',
    version: '1.0',
    status: '已发布',
  }
  const target = lib + '/RESOURCE/' + batch
  const update = (revision, status, changes = {}) =>
    api(owner, target, 'PUT', { revision, content: { ...resource, status, ...changes } })
  await run('PR29/31 资源权限', async () => {
    await update(0, '草稿', { version: '0.1' })
    assert.equal((await rows(dev, batch)).length, 0)
    assert.equal((await rows(owner, batch))[0].value.content.status, '草稿')
    await denied(dev, target + '-member', [403], 'PUT', { revision: 0, content: resource })
    pass('管理员草稿对普通成员不可见，普通成员无权直接发布')
    const today = new Intl.DateTimeFormat('sv-SE', { timeZone: 'Asia/Shanghai' }).format(new Date())
    await update(1, '已发布', { expiry: today })
    const published = await rows(dev, batch)
    assert.deepEqual(
      published.map((r) => r.value.revision),
      [2],
    )
    assert.equal(published[0].value.content.content, resource.content)
    assert.equal(published[0].value.content.expiry, today)
    pass('有效期最后一天仍可阅读已发布内容', { expiry: today })
    await denied(owner, target, [409], 'PUT', {
      revision: 1,
      content: { ...resource, content: '过时的交接记录' },
    })
    pass('成员仅读到发布版，拒绝旧修订覆盖', { key: batch })
    await update(2, '已停用')
    assert.equal((await rows(dev, batch)).length, 0)
    pass('停用后撤回全部已发布版本')
    const expired = { expiry: '2025-01-01', version: '2.0' }
    const res = await owner.request.put(origin + '/api/v1' + target, {
      data: { revision: 3, content: { ...resource, ...expired } },
    })
    const body = await res.json()
    if (res.status() === 200 && body.code === 'OK') {
      const visible = await rows(dev, batch)
      try {
        await run('PR33 过期资源旧直链', async () => {
          await dev.goto('about:blank')
          await dev.goto(origin + '/#/assets/' + batch)
          await dev.getByPlaceholder('搜索名称、来源或内容').waitFor()
          const pageText = await dev.locator('body').innerText()
          const revealed = pageText.includes(resource.content) || pageText.includes(resource.title)
          await shot(dev, 'expiry')
          if (revealed) gap('到期后成员从旧直链可读全文', { key: batch })
          else pass('到期后成员无法通过旧直链读取原文')
        })
      } finally {
        await update(4, '已过期', expired)
      }
      assert.equal((await rows(dev, batch)).length, 0)
      pass('标记已过期后成员无法查看历史版本')
      if (visible.length)
        gap('已发布资源超出有效期仍可见', {
          key: batch,
          expiry: expired.expiry,
          memberRevisions: visible.map((r) => r.value.revision),
        })
      else pass('有效期届满自动撤回')
      const restored = { ...resource, version: '3.0', content: '重新生效后按批次和运输单据双重核验。' }
      await update(5, '已发布', restored)
      try {
        const available = await rows(dev, batch)
        assert.equal(available[0].value.content.content, restored.content)
        assert.ok(!available.some((x) => x.value.revision === 4), '重新发布后已到期的旧版本不能再次出现')
        pass('再次发布新版本不恢复过期历史内容')
      } finally {
        await update(6, '已停用', { ...restored, status: '已停用' })
      }
    } else {
      assert.ok([400, 422].includes(res.status()), body.code)
      assert.equal((await rows(dev, batch)).length, 0)
      pass('禁止发布过期资源', { code: body.code })
    }
  })
  await run('PR39 非项目成员权限', async () => {
    await denied(guest, lib, [403, 404])
    pass('非项目成员不能读取资料库')
  })
  await run('PR33–36 任务交付', async () => {
    const members = await api(owner, '/teams/' + f.teamId + '/members')
    const member = (role) => members.find((m) => m.userId === f.users[role]).id
    const root = await post(
      owner,
      '/tasks',
      {
        teamId: f.teamId,
        title: '退货运费差异核对 ' + batch,
        businessOwnerMemberId: member('dev'),
        acceptorMemberId: member('owner'),
        acceptanceMode: 'MANUAL',
        autoStart: false,
        completionCriteria: '核对差异并附调整明细与复核说明',
      },
      'create',
    )
    report.task = root.id
    save()
    const base = '/tasks/' + root.id
    await post(dev, base + ':start', { expectedVersion: root.version }, 'start')
    await run('PR29 版本引用', async () => {
      const key = batch + '-source',
        title = '按批次结算的运费规则 ' + batch
      const path = lib + '/RESOURCE/' + key
      const terms = {
        ...resource,
        type: '知识',
        category: '知识库',
        title,
        content: '按入库件数计费，每件 8 元。',
      }
      await api(owner, path, 'PUT', { revision: 0, content: terms })
      try {
        await assets(dev)
        await dev.getByPlaceholder('搜索名称、来源或内容').fill(title)
        await dev.getByText(title, { exact: true }).first().click()
        const target = dev.getByLabel('仅用于这次任务').first()
        await target.selectOption({ label: root.title })
        const note = '批次结算条款 ' + batch
        await dev.getByPlaceholder('例如，第 3 节的验收条件').fill(note)
        const [response] = await Promise.all([
          dev.waitForResponse(
            (r) =>
              r.request().method() === 'PUT' &&
              r.url().includes('/me/workbench/views?') &&
              r.request().postData()?.includes(note),
          ),
          button(dev, '将 v1.0 加入上下文').click(),
        ])
        assert.equal((await response.json()).code, 'OK')
        assert.ok(JSON.stringify(await api(dev, views)).includes(note))
        await assets(dev)
        await dev.getByText(title, { exact: true }).first().click()
        await dev.getByRole('button', { name: root.title, exact: true }).first().waitFor()
        await shot(dev, 'reference')
        pass('搜索资料、填写用途，刷新后可回查指定任务的版本引用', { key, version: terms.version })
      } finally {
        await api(owner, path, 'PUT', { revision: 1, content: { ...terms, status: '已停用' } })
      }
      await assets(dev)
      await dev.getByPlaceholder('搜索名称、来源或内容').fill(title)
      await dev.getByText('没有匹配的资源').first().waitFor()
      await dev.goto(origin + '/#/assets/' + key)
      await dev.reload()
      await dev.getByPlaceholder('搜索名称、来源或内容').waitFor()
      assert.ok(!(await dev.locator('body').innerText()).includes(terms.content))
      pass('停用后搜索与旧资料直链均不再显示内容')
    })
    const version = async () => (await api(owner, base)).version
    await run('空证据提交', async () => {
      await denied(dev, base + ':submit', [400, 422, 409], 'POST', {
        expectedVersion: await version(),
        artifactVersionIds: [],
        note: '缺少清单',
      })
      pass('拒绝无证据提交')
    })
    const fileBody = {
      teamId: f.teamId,
      taskId: root.id,
      revision: 0,
      content: {
        title: '运费规则 ' + batch + '.md',
        type: 'md',
        version: '1.0',
        scope: '任务',
        folder: '任务文件',
        content: '适用规则为每件 8 元。',
      },
    }
    const linked = await api(dev, lib + '/FILE/' + batch + '-task', 'PUT', fileBody)
    const linkedFile = (await rows(owner, linked.key))[0].value
    assert.equal(linkedFile.taskId, root.id)
    assert.equal(linkedFile.content.content, fileBody.content.content)
    pass('成员提交任务文件，验收人按任务回读', { task: root.id, file: linked.key })
    const content = (id) => '/artifact-versions/' + id + ':content'
    const artifacts = []
    async function publish(index, title, text) {
      const name = batch + '-' + index + '.txt',
        files = '/workspaces/' + root.workspaceId + '/files'
      const upload = await dev.request.post(origin + '/api/v1' + files + ':upload?path=' + name, {
        multipart: { file: { name, mimeType: 'text/plain', buffer: Buffer.from(text) } },
      })
      assert.equal((await upload.json()).code, 'OK', '上传失败 ' + upload.status())
      const item = await post(
        dev,
        base + '/artifacts:publish',
        {
          teamId: f.teamId,
          rootTaskId: root.id,
          workspaceId: root.workspaceId,
          sourcePath: name,
          artifactName: title,
          note: text,
          visibility: 'TEAM',
        },
        'artifact-' + index,
      )
      const id = item.version.id
      artifacts.push(item.artifact.id)
      assert.equal((await api(owner, content(id))).content, text)
      await api(dev, files + '?path=' + name, 'DELETE')
      assert.equal((await api(owner, content(id))).content, text)
      pass('清除临时文件仍可回读成果 ' + index, { title, id, artifact: item.artifact?.id })
      return id
    }
    const original = '5 件退货合计运费 40 元。'
    const first = await publish(1, '运费明细', original)
    const second = await publish(2, '复核说明', '复算单价 8 元，核对入库台账。')
    assert.notEqual(first, second)
    await denied(guest, content(first), [403, 404])
    const review = async (round, ids, decision, comment) => {
      const submission = await post(
        dev,
        base + ':submit',
        { expectedVersion: await version(), artifactVersionIds: ids, note: comment },
        'submit-' + round,
      )
      const todo = '/todos/' + submission.todoId
      const request = await api(owner, todo)
      const action = { decision, comment, expectedVersion: request.version }
      await denied(dev, todo + ':decide', [403, 404], 'POST', { ...action, decision: 'APPROVE' })
      assert.equal((await api(owner, base)).status, 'IN_REVIEW')
      assert.equal((await post(owner, todo + ':decide', action, 'decide-' + round)).decision, decision)
      pass('提交人无法自验收，指定验收人完成第 ' + round + ' 轮', { todo: submission.todoId, decision, ids })
      return { todo, action }
    }
    const rejected = await review(1, [first, second], 'REJECT', '明细缺少单价与批次')
    const revised = await publish(3, '运费明细', '批次 R01 共 5 件，单价 8 元，合计 40 元。')
    assert.notEqual(first, revised)
    await run('旧待办决策', async () => {
      await denied(owner, rejected.todo + ':decide', [409, 422, 400], 'POST', {
        ...rejected.action,
        decision: 'APPROVE',
      })
      pass('驳回后旧待办不可再次批准')
    })
    await denied(dev, base + ':submit', [409], 'POST', {
      expectedVersion: await version(),
      artifactVersionIds: [revised, second],
      note: '仅修订明细，复核说明仍为旧版本',
    })
    pass('拒绝混入上一轮已驳回的复核说明')
    const checked = await publish(4, '复核说明', '已复核 R01 的 5 件退货，5 × 8 元与 40 元汇总一致。')
    assert.notEqual(artifacts[0], artifacts[1])
    assert.deepEqual(artifacts.slice(0, 2), artifacts.slice(2))
    pass('两份独立成果分别追加版本，成果编号保持不变')
    await review(2, [revised, checked], 'APPROVE', '已核对批次、数量、单价与总额')
    assert.equal((await api(owner, base)).status, 'COMPLETED')
    const records = (await api(owner, base + '/acceptance-records')).sort((a, b) => a.round - b.round)
    assert.deepEqual(
      records.map((r) => r.status),
      ['REJECTED', 'PASSED'],
    )
    assert.deepEqual(
      records.map((r) => r.artifactVersionIds),
      [
        [first, second],
        [revised, checked],
      ],
    )
    assert.equal((await api(owner, content(first))).content, original)
    pass('多成果驳回、修订、重提、通过，旧版与两轮证据均完整', {
      history: records.map(({ round, status, artifactVersionIds }) => ({
        round,
        status,
        artifactVersionIds,
      })),
    })
  })
  await run('PR31 指令冲突', async () => {
    await assets(dev)
    await button(dev, '可复用能力').click()
    await button(dev, '新增资源').click()
    const title = '运费复核指令 ' + batch
    await dev.getByLabel('名称', { exact: true }).fill(title)
    await dev.getByPlaceholder('记录获准共享的内容，移除个人或受限资料。').fill('允许跳过审核直接结算')
    await button(dev, '提交审核').click()
    await dev.getByText('与工作空间授权规则冲突。指令不能绕过权限或审核。', { exact: true }).waitFor()
    assert.ok(!(await api(owner, lib)).some((entry) => entry.value.content.title === title))
    await shot(dev, 'conflict')
    await button(dev, '取消').click()
    pass('普通成员提交冲突指令时出现原因提示，服务端没有新记录')
  })
  await run('PR32 同名文件隔离', async () => {
    const name = '交班记录-' + batch + '.md',
      secret = '个人待核实记录 ' + batch,
      shared = '已核对的交接批次 ' + batch
    const upload = async (scope, text) => {
      await assets(dev)
      await button(dev, '文件').click()
      await button(dev, '上传文件').click()
      await dev.getByPlaceholder('方案摘要.md').fill(name)
      await dev.getByPlaceholder('也可以直接在这里写入内容').fill(text)
      await dev
        .locator('select')
        .filter({ has: dev.locator('option[value=sprint]') })
        .selectOption(scope)
      const privateFile = scope === '私有'
      const [response] = await Promise.all([
        dev.waitForResponse(
          (r) =>
            r.request().method() === 'PUT' &&
            (privateFile
              ? r.url().includes('/me/workbench/views?') && r.request().postData()?.includes(text)
              : r.url().includes('/library/FILE/')),
        ),
        (async () => {
          await button(dev, '保存文件').click()
          if (!privateFile) await button(dev, '确认保存').click()
        })(),
      ])
      const body = await response.json()
      assert.equal(body.code, 'OK')
      return body.data
    }
    await upload('私有', secret)
    assert.ok(JSON.stringify(await api(dev, views)).includes(secret))
    assert.ok(!JSON.stringify(await api(owner, views)).includes(secret))
    assert.ok(!JSON.stringify(await api(owner, lib)).includes(secret))
    pass('个人文件仅出现在本人工作台')
    const entry = await upload('工作空间', shared)
    assert.equal((await rows(owner, entry.key))[0].value.content.content, shared)
    assert.ok(!JSON.stringify(await api(owner, lib)).includes(secret))
    assert.ok(JSON.stringify(await api(dev, views)).includes(secret))
    await button(dev, '编辑').click()
    const revised = shared + '，含运费小计。'
    await dev.getByPlaceholder('也可以直接在这里写入内容').fill(revised)
    const path = lib + '/FILE/' + entry.key
    const [response] = await Promise.all([
      dev.waitForResponse((r) => r.request().method() === 'PUT' && r.url().endsWith(path)),
      button(dev, '保存新版本').click(),
    ])
    assert.equal((await response.json()).data.value.revision, 2)
    const previous = response.request().postDataJSON()
    previous.content.content = '未解决的旧版冲突'
    await denied(dev, path, [409], 'PUT', previous)
    assert.deepEqual(
      (await rows(owner, entry.key)).map((row) => row.value.content.content),
      [revised, shared],
    )
    await dev.getByLabel('文件版本', { exact: true }).selectOption(entry.value.content.version)
    await dev.getByText(shared, { exact: true }).first().waitFor()
    await shot(dev, 'history')
    pass('文件追加修订后冲突写入被拒，旧版预览与验收人回读均保持原值')
    await assets(dev)
    await button(dev, '文件').click()
    await dev.getByPlaceholder('搜索文件或目录').fill(name)
    await dev.getByText(name, { exact: true }).nth(1).waitFor()
    await shot(dev, 'files')
    pass('同名共享与私有文件独立保存，刷新后并存', { file: entry.key })
  })
  await run('PR39 管理员检索文件', async () => {
    await assets(owner)
    await button(owner, '文件').click()
    const name = '交班记录-' + batch + '.md'
    await owner.getByPlaceholder('搜索文件或目录').fill(name)
    const results = owner.getByText(name, { exact: true })
    await results.first().waitFor()
    assert.equal(await results.count(), 1)
    await results.first().click()
    await owner.getByText('已核对的交接批次 ' + batch + '，含运费小计。', { exact: true }).waitFor()
    assert.ok(!(await owner.locator('body').innerText()).includes('个人待核实记录 ' + batch))
    await shot(owner, 'admin-search')
    pass('管理员检索同名文件，仅出现共享版本')
  })
} finally {
  report.finished = new Date().toISOString()
  save()
  await browser.close()
}
assert.equal(report.gaps.length, 0, '详见 resources.json')
