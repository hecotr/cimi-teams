import assert from 'node:assert/strict'
import { execFileSync } from 'node:child_process'
import { createHash } from 'node:crypto'
import { readFileSync, writeFileSync, existsSync, renameSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { launch } from '../browser.mjs'
import { origin, results, api } from './session.mjs'
import { observe } from './observe.mjs'

assert.equal(origin, 'https://127.0.0.1:5444')
const root = new URL('../../../../', import.meta.url),
  batch = Date.now().toString(36)
const prefix = results + 'files-ui'
const trace = results + 'observations/files-ui.jsonl'
if (existsSync(trace)) renameSync(trace, prefix + '-archive-' + batch + '.jsonl')
const report = {
  origin,
  batch,
  started: new Date().toISOString(),
  accounts: [],
  pass: false,
  checks: [],
  errors: [],
  downloads: [],
  selections: [],
  pending: [],
}
const save = () => writeFileSync(prefix + '.json', JSON.stringify(report, null, 2) + '\n')
const log = (s) => {
  report.checks.push(s)
  console.log('PASS', s)
  save()
}
const shot = (p, name) => p.screenshot({ path: prefix + '-' + name + '.png' })
const browser = await launch()
const btn = (p, name) => p.getByRole('button', { name, exact: true }).first()
const click = (p, name) => btn(p, name).click()
const text = (p, s) => p.getByText(s, { exact: true }).first().waitFor()
const post = (p, path, data) => api(p, path, 'POST', data)
async function newUser(tag) {
  const account = 'fileqa' + tag + batch
  execFileSync(
    fileURLToPath(new URL('scripts/production/account.sh', root)),
    ['acceptance', 'add', account, '文件验收' + tag],
    { stdio: 'pipe' },
  )
  const p = await browser.newPage({
    ignoreHTTPSErrors: true,
    viewport: { width: 1440, height: 940 },
    extraHTTPHeaders: { Origin: origin },
    acceptDownloads: true,
  })
  p.setDefaultTimeout(4200)
  await observe(p, account, results)
  p.on('pageerror', (e) => report.errors.push(e.message))
  await p.goto(origin)
  await p.getByLabel('账号').fill(account)
  await p
    .getByLabel('密码')
    .fill(
      readFileSync(
        new URL('.trellis/.runtime/teams-acceptance/initial/' + account + '.txt', root),
        'utf8',
      ).trim(),
    )
  await click(p, '登录')
  await p.getByLabel('工作空间名称').waitFor()
  const me = await api(p, '/me')
  assert.equal(me.username, account)
  report.accounts.push(account)
  return { p, me }
}
async function files(p) {
  await p.goto(origin + '/#/assets')
  await p.reload()
  await click(p, '文件')
  await btn(p, '上传文件').waitFor()
}
const fileRow = (p, name) => p.locator('.rs-file').filter({ hasText: name })
const hash = (b) => createHash('sha256').update(b).digest('hex')
async function download(p, name, expected, label) {
  const [item] = await Promise.all([p.waitForEvent('download'), click(p, '下载')])
  assert.equal(item.suggestedFilename(), name)
  const actual = readFileSync(await item.path())
  const bytes = Buffer.from(expected)
  const check = {
    name,
    label,
    bytes: actual.length,
    sha256: hash(actual),
    original: hash(bytes),
    identical: actual.equals(bytes),
  }
  report.downloads.push(check)
  save()
  assert.ok(check.identical, '下载字节不符 ' + label)
  await item.delete()
}
async function choose(field, wanted) {
  await field.selectOption(wanted)
  const row = await field.evaluate((el) => ({
    id: el.closest('[data-audit]')?.dataset.audit,
    name: el.labels?.[0]?.firstChild?.textContent || el.getAttribute('aria-label'),
    value: el.value,
    option: el.selectedOptions[0].label,
  }))
  assert.equal(
    typeof wanted === 'string' ? row.value : row.option,
    typeof wanted === 'string' ? wanted : wanted.label,
  )
  report.selections.push(row)
}
let p
try {
  const owner = await newUser('a')
  p = owner.p
  const member = await newUser('b'),
    other = member.p
  const name = '仓库交接单.md',
    folder = '仓库日结',
    space = '文件验收 ' + batch
  const original = Buffer.from('# 仓库交接单\r\n批次 ' + batch + '\r\n入库 120 件，复核 118 件。\r\n')
  const second = '复核剩余两件，入库合计 120 件。'
  const append = '新班次已确认交接。'
  await p.getByLabel('工作空间名称').fill(space)
  await click(p, '创建工作空间')
  await p.locator('.team-switch summary').filter({ hasText: space }).waitFor()
  const project = (await api(p, '/projects')).find((x) => x.name === space)
  report.project = project.id
  const base = '/projects/' + project.id,
    lib = base + '/library',
    views = '/me/workbench/views?projectId=' + project.id
  await post(p, base + '/members', { members: [{ userId: member.me.id, role: 'MEMBER' }] })
  const team = await post(p, '/teams', {
    projectId: project.id,
    clientKey: 'inventory',
    name: '仓库验收小队',
    description: '专用于文件可见范围验收',
  })
  const rows = async (key, actor = p) => (await api(actor, lib)).filter((x) => x.key === key)
  const dialog = p.locator('dialog[open]').last()
  const filename = p.getByPlaceholder('方案摘要.md'),
    directory = p.getByLabel('目录', { exact: true }),
    content = p.getByPlaceholder('也可以直接在这里写入内容')
  const scope = p.locator('label.field').filter({ hasText: '可见范围' }).locator('select,input'),
    versions = p.getByLabel('文件版本', { exact: true })
  const upload = () => click(p, '上传文件')
  const source = async (name, buffer, mimeType = 'text/plain') => {
    const [chooser] = await Promise.all([
      p.waitForEvent('filechooser'),
      p.locator('input[type=file]').click(),
    ])
    await chooser.setFiles({ name, buffer, mimeType })
    if (name.endsWith('.md') || name.endsWith('.pdf') || name.endsWith('.png'))
      await p.waitForFunction(
        (name) => document.querySelector('input[placeholder="方案摘要.md"]')?.value === name,
        name,
      )
  }
  const saveFile = async (label, confirm = false, kind = 'FILE') => {
    const [res] = await Promise.all([
      p.waitForResponse((r) => r.request().method() === 'PUT' && r.url().includes(lib + '/' + kind + '/')),
      (async () => {
        await click(p, label)
        if (confirm) await click(dialog, '确认保存')
      })(),
    ])
    const body = await res.json()
    assert.equal(body.code, 'OK', body.message)
    return body.data
  }
  const writeText = async (title, body, where = folder) => {
    await upload()
    await filename.fill(title)
    await directory.fill(where)
    await content.fill(body)
  }
  await files(p)
  const controls = await p.locator('.rs-workspace button').allTextContents()
  if (!controls.some((x) => x.includes('新建目录')))
    report.pending.push('没有创建空目录的独立按钮，目录在保存首个文件后出现。')
  await shot(p, 'empty')
  await upload()
  await click(p, '保存文件')
  await text(p, '文件名、目录和内容不能为空。')
  await source('超限.txt', Buffer.alloc(256 * 1024 + 1, 65))
  await text(p, '仅保存 256 KB 以内的文本、图片和 PDF 文件。')
  await source('库存.bin', Buffer.from([10, 99, 20]), 'application/octet-stream')
  await text(p, '该文件类型暂不能预览，请选择文本、PNG、JPEG、WebP 或 PDF。')
  await click(p, '取消')
  assert.deepEqual(await api(p, lib), [])
  log('独立账号进入资源文件，空内容、超出 256 KB 和不支持的类型被拦截，取消后服务端无文件')
  await upload()
  await source(name, original, 'text/markdown')
  await directory.fill(folder)
  assert.equal(await filename.inputValue(), name)
  await choose(scope, '工作空间')
  await click(p, '保存文件')
  await text(dialog, '确认文件可见范围？')
  await click(dialog, '取消')
  assert.equal((await api(p, lib)).length, 0)
  const initial = await saveFile('保存文件', true)
  report.file = initial.key
  assert.equal(initial.value.content.folder, folder)
  assert.equal(initial.value.content.content, original.toString())
  await files(p)
  await click(p, folder)
  await fileRow(p, name).click()
  await download(p, name, original, '服务刷新后初版')
  await shot(p, 'download')
  log('设备选择真实 UTF-8 文件，撤回共享确认后再保存，新目录可筛选，刷新并下载后包括 CRLF 在内逐字节相同')
  await click(p, '编辑')
  assert.ok(await scope.evaluate((el) => el.readOnly))
  await content.fill('取消编辑的临时内容')
  await click(p, '取消')
  assert.equal((await rows(initial.key)).length, 1)
  await click(p, '编辑')
  await content.fill(second)
  const edited = await saveFile('保存新版本')
  assert.equal(edited.value.revision, 2)
  await choose(versions, '1.0')
  await download(p, name, original, '历史 1.0')
  await click(p, '从此版本编辑')
  assert.equal(await content.inputValue(), original.toString().replaceAll('\r\n', '\n'))
  await click(p, '取消')
  await choose(versions, '1.1')
  await download(p, name, second, '修订版 1.1')
  log('编辑范围只读、取消未新增版本，保存修订后历史版可回读并从旧版继续编辑')
  await click(p, '关闭详情')
  await writeText(name, append)
  await text(p, '同名冲突 · 当前版本 v1.1')
  await click(p, '保存文件')
  await text(p, '同名文件已有其他版本，请先确认如何处理。')
  await click(p, '使用上传内容')
  await text(p, '保存为新版本，原内容保留在历史中。')
  await shot(p, 'collision')
  await click(p, '取消')
  assert.equal((await rows(initial.key)).length, 2)
  await writeText(name, append)
  await click(p, '手工合并')
  await click(p, '手工合并')
  const merged = second + '\n\n' + append
  assert.equal(await content.inputValue(), merged)
  const third = await saveFile('保存新版本', true)
  assert.equal(third.key, initial.key)
  assert.equal(third.value.revision, 3)
  await files(p)
  await fileRow(p, name).click()
  await download(p, name, merged, '手工合并 1.2')
  log('同名冲突拒绝静默覆盖，撤回替换不写入，手工合并两次只拼接一次并作为同一文件新版本')
  const png = await p.locator('pre.rs-preview').screenshot()
  const pageForPdf = await browser.newPage()
  await pageForPdf.setContent('<h2>Warehouse handoff ' + batch + '</h2><pre>' + merged + '</pre>')
  const pdf = await pageForPdf.pdf({ format: 'A4' })
  await pageForPdf.close()
  assert.ok(pdf.length < 256 * 1024)
  const pdfName = '交接单原件.pdf'
  await click(p, '关闭详情')
  await upload()
  await source(pdfName, pdf, 'application/pdf')
  await directory.fill('原件留档')
  const attachment = await saveFile('保存文件', true)
  assert.equal(attachment.value.content.mime, 'application/pdf')
  await files(p)
  await fileRow(p, pdfName).click()
  await text(p, 'PDF 可下载到本机查看。')
  await download(p, pdfName, pdf, 'PDF 原件')
  await click(p, '关闭详情')
  log('上传交接单 PDF，刷新后下载文件名、长度和所有字节均相同')
  const pngName = '交班截图.png'
  await upload()
  await source(pngName, png, 'image/png')
  await directory.fill('原件留档')
  await saveFile('保存文件', true)
  await files(p)
  await fileRow(p, pngName).click()
  await p.getByRole('img', { name: pngName }).waitFor()
  assert.ok(await p.getByRole('img', { name: pngName }).evaluate((el) => el.naturalWidth > 0))
  await download(p, pngName, png, 'PNG 原件')
  await shot(p, 'image')
  await click(p, '关闭详情')
  log('上传真实交接文件截图，刷新后图像解码、预览及字节回读正确')
  const privateText = '个人未核对备注 ' + batch
  await writeText(name, privateText)
  await choose(scope, '私有')
  const [privateResult] = await Promise.all([
    p.waitForResponse(
      (r) =>
        r.request().method() === 'PUT' &&
        r.url().includes(views) &&
        r.request().postData()?.includes(privateText),
    ),
    click(p, '保存文件'),
  ])
  assert.equal(privateResult.status(), 200)
  assert.ok(JSON.stringify(await api(p, views)).includes(privateText))
  assert.ok(!JSON.stringify(await api(p, lib)).includes(privateText))
  await click(p, '关闭详情')
  const restricted = '小队专用.md'
  await writeText(restricted, '仅盘点人员可查看')
  await choose(scope, { label: team.name })
  const teamEntry = await saveFile('保存文件', true)
  assert.equal(teamEntry.value.teamId, team.id)
  assert.equal((await rows(teamEntry.key, other)).length, 0)
  await files(p)
  const search = p.getByPlaceholder('搜索文件或目录')
  await search.fill(name)
  assert.equal(await fileRow(p, name).count(), 2)
  await shot(p, 'scope')
  await search.fill('原件留档')
  assert.equal(await fileRow(p, pdfName).count(), 1)
  await search.fill('')
  await click(p, '全部文件')
  await files(other)
  await other.getByPlaceholder('搜索文件或目录').fill(name)
  assert.equal(await fileRow(other, name).count(), 1)
  await fileRow(other, name).click()
  assert.equal(await btn(other, '编辑').count(), 0)
  await download(other, name, merged, '其他工作空间成员')
  assert.ok(!JSON.stringify(await api(other, views)).includes(privateText))
  log('同名私有与工作空间文件隔离，搜索文件和目录生效，其他成员只能下载共享版，不能编辑或读取小队文件')
  await fileRow(p, name).filter({ hasText: '工作空间' }).click()
  await choose(versions, '1.0')
  await click(p, '加入工作空间知识引用')
  await click(dialog, '取消')
  assert.equal((await api(p, lib)).filter((x) => x.kind === 'RESOURCE').length, 0)
  await click(p, '加入工作空间知识引用')
  const ref = await saveFile('创建引用', false, 'RESOURCE')
  assert.equal(ref.value.content.content, original.toString())
  assert.equal(ref.value.content.title, name + ' · v1.0')
  assert.equal((await rows(ref.key, other))[0].value.content.content, original.toString())
  await shot(p, 'reference')
  log('加入知识引用前可撤回，确认后其他成员回读的是指定历史版本')
  await files(p)
  const revised = '复核人清点记录已齐全。'
  await writeText(name, revised)
  await click(p, '使用上传内容')
  const replacement = await saveFile('保存新版本', true)
  assert.equal(replacement.key, initial.key)
  assert.equal(replacement.value.revision, 4)
  assert.deepEqual(
    (await rows(initial.key, other)).map((r) => r.value.content.content),
    [revised, merged, second, original.toString()],
  )
  assert.equal((await rows(ref.key, other))[0].value.content.content, original.toString())
  log('同名替换产生第四个版本，旧版和先前的知识引用内容保持不变')
  const delivery = await post(p, '/teams', {
    projectId: project.id,
    clientKey: 'receipts',
    name: '交接验收小队',
    description: '交接单提交和复核',
  })
  const members = '/teams/' + delivery.id + '/members'
  await post(p, members, { members: [{ type: 'HUMAN', userId: member.me.id }] })
  const roster = await api(p, members)
  const task = await api(
    p,
    '/tasks',
    'POST',
    {
      teamId: delivery.id,
      title: '接收上班次交接单',
      businessOwnerMemberId: roster.find((m) => m.userId === owner.me.id).id,
      acceptorMemberId: roster.find((m) => m.userId === member.me.id).id,
      acceptanceMode: 'MANUAL',
      autoStart: true,
    },
    { 'Idempotency-Key': 'handover-' + batch },
  )
  await files(p)
  await fileRow(p, name).filter({ hasText: '工作空间' }).click()
  await choose(versions, '1.2')
  await choose(p.getByLabel('发布成果').first(), { label: task.title })
  await click(p, '提交复核')
  await click(dialog, '取消')
  const taskPath = '/tasks/' + task.id
  assert.equal((await api(p, taskPath)).status, 'IN_PROGRESS')
  await click(p, '提交复核')
  const [submitted] = await Promise.all([
    p.waitForResponse((r) => r.url().endsWith(taskPath + ':submit') && r.request().method() === 'POST'),
    click(dialog, '提交复核'),
  ])
  assert.equal((await submitted.json()).code, 'OK')
  assert.equal((await api(other, taskPath)).status, 'IN_REVIEW')
  const records = await api(other, taskPath + '/acceptance-records')
  assert.equal(records.length, 1)
  const evidence = records[0].artifactVersionIds
  assert.equal(evidence.length, 1)
  assert.equal((await api(other, '/artifact-versions/' + evidence[0] + ':content')).content, merged)
  report.delivery = { task: task.id, artifactVersion: evidence[0], selectedVersion: '1.2' }
  log('提交复核先取消再确认，验收人从真实待验收任务回读的是选择的历史版本')
  assert.deepEqual(report.errors, [])
  report.pass = true
} catch (error) {
  report.failure = error.message.slice(0, 550)
  if (p) await shot(p, 'failure')
  throw error
} finally {
  report.finished = new Date().toISOString()
  save()
  await browser.close()
}
