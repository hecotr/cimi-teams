import { execFileSync } from 'node:child_process'
import { existsSync } from 'node:fs'
import { fileURLToPath } from 'node:url'

// Compare trusted browser events to this one historical export, never to a later run's totals.
const baseline = 'outputs/cimi-teams-20261230-093550.avC4nB/控件验收.csv'
const baselinePath = fileURLToPath(new URL('../../../../' + baseline, import.meta.url))

function missingReason(id) {
  const [source, line] = id.split('-')
  const n = Number(line)
  if (id === 'work-758-11')
    return '待我处理仅查询本地 t.grants。正式版使用服务端治理审批，资源申请入口受 !standalone 限制。见 work.jsx:74 和 resourceAssets.jsx:896。'
  if (source === 'workDetail') {
    if ([328, 331, 332, 361, 366].includes(n))
      return '正式非草稿任务使用 LiveAction，绕过本地 Approval。实测审批、转派及处理后回读。见 workDetail.jsx:385。'
    if ([500, 505, 541, 543, 579, 580].includes(n))
      return '正式非草稿任务使用 LiveAction，未进入本地模拟推进、设备及事件等待、完成后操作分支。见 workDetail.jsx:385。'
    if ([787, 1924].includes(n)) return '等待事件仅用于 !q.remoteId 的本地任务。正式任务具有服务端编号。'
    if (n === 798)
      return '依赖 q.external 和来源业务系统的回传能力。本轮范围仅为 Cimi Teams，未接外部业务服务。'
    if ([1140, 1149, 1155, 1159, 1164, 1224, 1235].includes(n))
      return '本地模拟验证要求任务与成果同时为待复核。正式交付使用待验收和真实版本清单。见 workDetail.jsx:946。'
    if ([1483, 1565, 1575, 1582].includes(n))
      return '本地发布流程的 canPublish 要求 !a.remoteId。正式成果有服务端版本编号。见 workDetail.jsx:1428。'
    if ([1712, 1768].includes(n))
      return '本地委托创建的 parentId 或 delegation 字段在正式任务不生成，正式分支使用任务图和 TeamHandoff 服务。见 workGraph.jsx:388、540。'
    if (n === 1813)
      return '依赖本地 t.improvements 生成的 q.pilot。正式版从 EvaluationLab 读取试验。见 store.js:497 和 resourceLab.jsx:1163。'
    if (n === 1890)
      return '依赖本地 improvementFeedback。已连接任务走独立会话建议处理分支。见 workData.js:744。'
  }
  if (source === 'workGraph') {
    if (n >= 224 && n <= 370)
      return '正式版禁用 ReviewPeople 的 edit，使用 TaskAssistance。已实测邀请、接受、回传及结束。见 workGraph.jsx:112。'
    if (n >= 481 && n <= 529)
      return '本地 ReviewDelegate 在正式版由 TeamHandoffServices 替代。已实测任务和单分支委托。见 workGraph.jsx:388。'
    if (n >= 593 && n <= 647)
      return '依赖本地 HandoffCard 的 childId 或 assignment。原生委托以服务记录和等待列表关联。见 workGraph.jsx:540、593。'
    if (n === 941)
      return '协同成员复选框要求 !q.remoteId。正式任务从 TaskAssistance 邀请协作者。见 workGraph.jsx:934。'
  }
  return '本轮未操作，仍需核对。'
}

export function coverage(report) {
  // Standalone installations lack the historical export. Its absence must never indicate a pass.
  if (!existsSync(baselinePath)) return { baseline, compared: false }
  const ids = JSON.parse(
    execFileSync(
      'python3',
      [
        '-c',
        `
import csv, json, sys
with open(sys.argv[1], encoding="utf-8-sig", newline="") as stream:
    print(json.dumps([r["控件编号"] for r in csv.DictReader(stream)
                      if r["次数"] == "0" and r["控件编号"].startswith(
                         ("work", "Workflow", "TeamHandoff", "taskV5"))]))
`,
        baselinePath,
      ],
      { encoding: 'utf8' },
    ),
  )
  const trusted = new Set(report.controls)
  const readOnly = new Set((report.readOnly || []).map((row) => row.id))
  return {
    baseline,
    compared: true,
    baselineMissing: ids.length,
    added: ids.filter((id) => trusted.has(id)),
    readOnlyChecked: ids.filter((id) => !trusted.has(id) && readOnly.has(id)),
    remaining: ids
      .filter((id) => !trusted.has(id) && !readOnly.has(id))
      .map((id) => ({ id, reason: missingReason(id) })),
    selectOptionFallbacks: report.selections.filter((row) => row.method === 'selectOption'),
  }
}
