import { api } from './api.js'

const post = (path, body, key) =>
  api(path, { method: 'POST', body, headers: key ? { 'Idempotency-Key': key } : {} })
const stamp = (time) => time?.slice(5, 16).replace('T', ' ') || ''

async function finishItems(q, note) {
  let graph = await api('/tasks/' + q.remoteId + '/graph')
  const submitted = new Set()
  for (;;) {
    const todo = graph.tasks.filter((x) => x.parentId && x.status !== 'COMPLETED')
    if (!todo.length) return
    const item = todo.find((x) => x.status === 'IN_PROGRESS' || x.status === 'READY')
    if (!item) throw Error('部分工作项尚未恢复，请检查暂停和阻塞状态')
    if (submitted.has(item.id)) throw Error('工作项未能完成，请刷新后核对进度')
    submitted.add(item.id)
    const base = '/tasks/' + item.id
    const active =
      item.status === 'READY' ? await post(base + ':start', { expectedVersion: item.version }) : item
    await post(base + ':submit', { expectedVersion: active.version, note })
    graph = await api('/tasks/' + q.remoteId + '/graph')
  }
}

export async function submitDelivery(t, q, intent) {
  const base = '/tasks/' + q.remoteId
  const current = await api(base)
  if (current.status === 'IN_REVIEW' && intent.submitted) {
    const records = await api(base + '/acceptance-records')
    if (
      records.some(
        (r) =>
          r.status === 'PENDING' &&
          r.purpose === 'TASK_DELIVERY' &&
          r.artifactVersionIds.length === intent.items.length &&
          intent.items.every((i) => r.artifactVersionIds.includes(i.versionId)),
      )
    )
      return
  }
  if (current.status !== 'IN_PROGRESS' || current.version !== q.remoteVersion)
    throw Error('任务已更新，请刷新后重新核对提交内容')
  for (const item of intent.items) {
    if (item.versionId) continue
    const key = 'file-' + item.id
    const body = new FormData()
    const path = key + (item.binary ? '.bin' : '.txt')
    const bytes = item.binary
      ? Uint8Array.from(atob(item.binary.split(',')[1]), (c) => c.charCodeAt(0))
      : item.content
    body.append(
      'file',
      new Blob([bytes], { type: item.binary ? item.mime || 'application/octet-stream' : 'text/plain' }),
      path,
    )
    await post('/workspaces/' + current.workspaceId + '/files:upload?path=' + path, body)
    const published = await post(
      base + '/artifacts:publish',
      {
        teamId: current.teamId,
        rootTaskId: current.id,
        workspaceId: current.workspaceId,
        sourcePath: path,
        artifactName: item.title,
        note: intent.note,
        visibility: 'TEAM',
      },
      key,
    )
    item.versionId = published.version.id
  }
  await finishItems(q, intent.note)
  intent.submitted = true
  await post(base + ':submit', {
    artifactVersionIds: intent.items.map((i) => i.versionId),
    note: intent.note,
    expectedVersion: current.version,
  })
  delete q.deliveryDraft
  q.viewArtifact = ''
}

function readVersion(t, q, artifact, version, records) {
  const record = records.find(
    (r) => r.purpose === 'TASK_DELIVERY' && r.artifactVersionIds.includes(version.id),
  )
  const actor = (id) => t.members.find((m) => m.remoteId === id)?.id || 'system'
  const old = t.artifacts.find((a) => a.remoteId === version.id)
  const item = {
    starred: old?.starred,
    content: old?.remoteHash === version.contentHash ? old?.content : undefined,
    binary: old?.remoteHash === version.contentHash ? old?.binary : undefined,
    id: version.id,
    taskId: q.id,
    series: artifact.id,
    remoteId: version.id,
    title: artifact.name,
    type: version.mimeType?.startsWith('text/') ? '文档' : '文件',
    author: actor(version.publishedByMemberId),
    updated: stamp(version.createTime),
    version: version.versionNo + '.0',
    criteria: q.criteria,
    remoteHash: version.contentHash,
    status:
      { ACCEPTED: '已验收', REJECTED: '已驳回' }[version.status] ||
      (record?.status === 'PENDING' ? '待验收' : record ? '已失效' : '已发布'),
    evidence: [],
    records: [],
  }
  if (record) {
    item.submissionId = record.id
    item.records.push({
      time: stamp(record.createTime),
      text: '第 ' + record.round + ' 轮提交 · ' + (record.submitNote || ''),
    })
    if (record.status === 'PASSED')
      item.accept = {
        actor: actor(record.decidedBy),
        time: stamp(record.decidedAt),
        text: record.reason || '已验收',
      }
    if (record.status === 'REJECTED') item.reason = record.reason
  }
  return item
}

export async function readSnapshot(item) {
  try {
    const result = await api('/artifact-versions/' + item.remoteId + ':content')
    item.content = result.content
    item.binary = result.binary
  } catch (error) {
    item.contentError = '无法读取版本内容。' + error.message
  }
}

export async function loadDeliveries(t, q) {
  const base = '/tasks/' + q.remoteId
  const [artifacts, records] = await Promise.all([
    api(base + '/artifacts?includeSubtasks=false'),
    api(base + '/acceptance-records'),
  ])
  const rows = []
  for (const artifact of artifacts) {
    const versions = await api('/artifacts/' + artifact.id + '/versions')
    rows.push(...versions.map((v) => readVersion(t, q, artifact, v, records)))
  }
  rows.sort(
    (a, b) =>
      Number(b.status === '待验收') - Number(a.status === '待验收') ||
      b.updated.localeCompare(a.updated) ||
      parseInt(b.version) - parseInt(a.version),
  )
  t.artifacts = [...rows, ...t.artifacts.filter((a) => a.taskId !== q.id)]
  return records
}
