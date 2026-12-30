import assert from 'node:assert/strict'
import { createHash } from 'node:crypto'
import { mkdir, readFile, writeFile } from 'node:fs/promises'
import { results } from './session.mjs'

export async function sample(report) {
  const directory = results + 'archive/refresh-chat-' + report.revision + '-' + report.batch + '/'
  await mkdir(directory, { recursive: true })
  const digest = (value) => createHash('sha256').update(value).digest('hex')
  const redacted = {
    pass: report.pass,
    revision: report.revision,
    startedAt: report.startedAt,
    finishedAt: report.finishedAt,
    writeConflicts: report.requests.filter((r) => r.status === 409).length,
    checked: [],
  }
  for (const { pass, evidence: item } of report.checks) {
    const source = await readFile(results + item.file).catch(() => null)
    const sent = digest(source ?? Buffer.alloc(0))
    if (item.original) assert.equal(item.original.sha256, sent)
    const screenshot = report.screenshots.find((name) => name === 'refresh-chat-sender-' + item.run + '.png')
    const screenHash = screenshot ? digest(await readFile(results + screenshot)) : null
    redacted.checked.push({
      run: item.run,
      pass,
      receiptToReloadMs: item.reloadAt - item.sentAt,
      visibleToReloadMs: item.reloadAt - item.visibleAt,
      senderVisible: item.afterReload?.senderVisible,
      recipientVisible: item.afterReload?.recipientVisible,
      afterDetachVisible: item.final?.senderVisible,
      messageCountsByAccount: item.messages,
      downloadStatus: item.download?.http,
      originalBytes: item.original?.bytes,
      hashMatches: !!source && sent === item.download?.sha256 && sent === item.download?.apiSha256,
      relationLoaded: item.afterReload?.associated,
      relationRemoved: item.final?.detached,
      removalStatuses: item.detach.map((x) => x.http),
      promptedToContinue: item.afterReload?.continuedOffered,
      hasRemoteIdInView: item.afterReload?.syncedId,
      senderMappingExact: item.sender?.bothExact ?? item.mappingChecks?.every((it) => it.senderExact),
      recipientMappingExcluded:
        item.recipient?.bothExcluded ?? item.mappingChecks?.every((it) => it.recipientExcluded),
      initialSenderPersistedCount: item.afterReload?.senderBubbles?.filter((b) => b.persisted).length,
      localOnlyCountAfterDetach: item.final?.clientOnlyCount,
      senderScreenshotHash: screenHash,
    })
  }
  const text = JSON.stringify(redacted, null, 2) + '\n'
  const omit = [
    report.project,
    report.channel,
    report.team,
    report.batch,
    ...report.accounts,
    ...report.checks.flatMap(({ evidence: x }) => [x.text, x.message, x.relation, x.file]),
  ]
  assert.ok(!omit.filter(Boolean).some((x) => text.includes(x)), '脱敏汇总不应包含业务内容、账号或对象编号')
  assert.ok(!/(?:password|authorization|cookie|bearer|secret|token)/i.test(text))
  await writeFile(directory + 'summary.json', text)
  return directory.slice(results.length) + 'summary.json'
}
