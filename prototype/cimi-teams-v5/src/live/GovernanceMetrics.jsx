import React, { useEffect, useState } from 'react'
import { api } from './api'
import { canSeeTask, openTeamTask } from '../store'
import { Btn, Dialog, Empty } from '../ui'
import { Reading, checkedAt, number, clock } from './Governance'

// Fetch only domain records for visible root tasks, with a bounded number of parallel requests.
function useEvidence(jobs) {
  const ids = JSON.stringify(jobs.map((x) => x.id))
  const [report, setReport] = useState()
  const [revision, retry] = useState(0)
  useEffect(() => {
    const controller = new AbortController()
    const queue = JSON.parse(ids)
    const results = new Map()
    const signal = AbortSignal.any([controller.signal, AbortSignal.timeout(60000)])
    async function collect() {
      while (queue.length && !signal.aborted) {
        const id = queue.shift()
        const path = '/tasks/' + id
        const [records, usage] = await Promise.all([
          api(path + '/acceptance-records', { signal }),
          api(path + '/usage', { signal }),
        ])
        const reviews = records
          .filter((x) => x.purpose === 'TASK_DELIVERY')
          .sort((a, b) => a.round - b.round || a.createTime.localeCompare(b.createTime))
        results.set(id, { usage, reviews })
      }
      signal.throwIfAborted()
    }
    Promise.all(Array.from({ length: Math.min(queue.length, 4) }, collect))
      .then(() => {
        if (!controller.signal.aborted) setReport({ ids, revision, results, checked: checkedAt() })
      })
      .catch((error) => {
        if (!controller.signal.aborted) {
          setReport({ ids, revision, error })
          controller.abort()
        }
      })
    return () => controller.abort()
  }, [ids, revision])
  return {
    ...(report?.ids === ids && report.revision === revision ? report : {}),
    refresh: () => retry((x) => x + 1),
  }
}

const rate = (n, d) => (d ? Math.round((100 * n) / d) + '%' : '未知')
const decisions = { PENDING: '待处理', PASSED: '通过', REJECTED: '驳回', SUPERSEDED: '已替换' }

function summarize(samples) {
  const terminal = samples.filter((x) => ['COMPLETED', 'FAILED'].includes(x.task.status))
  const accepted = terminal.filter(
    ({ task, reviews }) =>
      task.status === 'COMPLETED' && (task.acceptanceMode === 'SELF' || reviews.at(-1)?.status === 'PASSED'),
  )
  const first = samples.filter((x) => ['PASSED', 'REJECTED'].includes(x.reviews[0]?.status))
  const direct = first.filter((x) => x.reviews[0].status === 'PASSED')
  const missing = samples.filter((x) => !x.usage.recordCount).length
  const total = samples.reduce((sum, x) => sum + x.usage.totalTokens, 0)
  const durations = accepted
    .filter((x) => x.task.startedAt && x.task.completedAt)
    .map(({ task }) => Date.parse(task.completedAt) - Date.parse(task.startedAt))
    .filter((x) => Number.isFinite(x) && x >= 0)
  const elapsed = durations.reduce((sum, x) => sum + x, 0)
  return [
    [
      '目标交付成功率',
      rate(accepted.length, terminal.length),
      '已完成并满足验收条件 ' +
        accepted.length +
        ' / 已终结 ' +
        terminal.length +
        '，未纳入 ' +
        (samples.length - terminal.length) +
        ' 项',
      terminal,
    ],
    [
      '首次验收通过率',
      rate(direct.length, first.length),
      '首次提交通过 ' +
        direct.length +
        ' / 首次已判定 ' +
        first.length +
        '，未判定或无记录 ' +
        (samples.length - first.length) +
        ' 项',
      first,
    ],
    [
      '平均交付周期',
      durations.length ? number(Math.round(elapsed / durations.length)) + ' ms' : '未知',
      '启动至完成的总时长 ' + number(elapsed) + ' ms / 有起止记录 ' + durations.length + ' 项，包含等待',
      accepted,
    ],
    [
      '每项有效交付消耗',
      !missing && accepted.length ? number(Math.round(total / accepted.length)) + ' Token' : '未知',
      '已记录 ' + number(total) + ' Token / 有效交付 ' + accepted.length + ' 项，缺少账本 ' + missing + ' 项',
      samples,
    ],
    ['人工投入', '未知', '服务未记录人工主动处理时间'],
    ['自主解决率', '未知', '缺少可核对的人工介入记录'],
    ['成果复用率', '未知', '缺少跨任务成果引用记录'],
  ]
}

function Samples({ stat, t, close }) {
  const [label, value, rule, records] = stat
  return (
    <Dialog title={label} onClose={close}>
      <div className="stack runtime-detail">
        <strong>{value}</strong>
        <p>{rule}</p>
        {!records.length && <Empty title="暂无纳入的样本" />}
        {records.map(({ task, reviews, usage }) => {
          const target = t.tasks.find((x) => x.remoteId === task.id && canSeeTask(x))
          return (
            <div key={task.id} className="adm-line">
              <div className="adm-info">
                <strong>{task.title}</strong>
                <span className="subtle">任务编号 {task.id}</span>
                <span className="subtle">
                  {task.acceptanceMode === 'SELF' ? '自行验收' : '人工验收'} ·{' '}
                  {usage.recordCount ? number(usage.totalTokens) + ' Token' : '未记录用量'}
                </span>
                {reviews.map((x) => (
                  <span key={x.id}>
                    第 {x.round} 轮 · {decisions[x.status] || x.status} · {clock(x.decidedAt)} · 验收编号{' '}
                    {x.id}
                  </span>
                ))}
                <span className="subtle">
                  启动 {clock(task.startedAt)} · 完成 {clock(task.completedAt)}
                </span>
                {target && (
                  <Btn size="sm" onClick={() => openTeamTask(target)}>
                    打开任务
                  </Btn>
                )}
              </div>
            </div>
          )
        })}
      </div>
    </Dialog>
  )
}

export function Performance({ jobs, t }) {
  const report = useEvidence(jobs)
  const [selected, inspect] = useState()
  if (!report.results) return <Reading state={report} />
  const samples = jobs.map((task) => ({ task, ...report.results.get(task.id) }))
  const stats = summarize(samples)
  return (
    <div>
      <p className="subtle">
        已筛选 {jobs.length} 项根任务 · 已取消 {jobs.filter((x) => x.status === 'CANCELLED').length} 项 ·
        北京时间 {report.checked} 读取
      </p>
      {stats.map(([label, value, desc, rows], i) => {
        const content = (
          <>
            <div className="adm-info">
              <span className="adm-title">{label}</span>
              <span className="subtle">{desc}</span>
            </div>
            <strong>{value}</strong>
          </>
        )
        return rows ? (
          <button key={label} className="adm-line adm-job" onClick={() => inspect(i)}>
            {content}
          </button>
        ) : (
          <div key={label} className="adm-line">
            {content}
          </div>
        )
      })}
      {selected != null && <Samples stat={stats[selected]} t={t} close={() => inspect(null)} />}
    </div>
  )
}
