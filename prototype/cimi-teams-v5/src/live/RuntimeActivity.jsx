import React, { useState } from 'react'
import { Btn, Dialog, Empty, Search } from '../ui'
import { canSeeTask, openTeamTask } from '../store'
import { clock, matches, number, Reading, useReads } from './Governance'

const statuses = {
  CLAIMED: '已领取',
  SUBMITTED: '已提交',
  RUNNING: '执行中',
  SUCCEEDED: '已完成',
  FAILED: '失败',
  CANCELLED: '已取消',
  WAITING: '等待中',
  YIELDED: '已让出',
  TIMED_OUT: '超时',
  UNKNOWN: '等待核对',
}

export function ExecutionDetail({ id, teamName, t, close }) {
  const state = useReads('/activations/' + id)
  if (!state.data)
    return (
      <Dialog title="执行详情" onClose={close}>
        <Reading state={state} />
      </Dialog>
    )
  const [{ activation: x, triggers, timeline, toolCalls, permissionDecisions }] = state.data
  const task =
    x.taskId &&
    t.tasks.find(
      (q) => canSeeTask(q) && (q.remoteId === x.taskId || q.nodes?.some((n) => n.remoteId === x.taskId)),
    )
  return (
    <Dialog
      title="执行详情"
      width={530}
      onClose={close}
      footer={
        <>
          {task && <Btn onClick={() => openTeamTask(task)}>{task.title}</Btn>}
          <Btn onClick={state.refresh}>核对最新状态</Btn>
        </>
      }
    >
      <div className="stack runtime-detail">
        <strong>
          {teamName} · {statuses[x.status] || x.status}
        </strong>
        <span>执行编号 {x.id}</span>
        <span>请求编号 {x.requestId}</span>
        <span>Worker {x.workerId ?? '未记录'}</span>
        {x.taskId && <span>任务编号 {x.taskId}</span>}
        <span>
          开始于 {clock(x.startedAt)} · 第 {x.attempt} 次尝试
        </span>
        <span>
          执行 {number(x.activeExecMs)} ms · 等待 {number(x.waitDurationMs)} ms
        </span>
        <span>
          输入 {number(x.inputTokens)} Token · 输出 {number(x.outputTokens)} Token
        </span>
        {x.errorMessage && (
          <p role="alert">
            {x.errorCode} {x.errorMessage}
          </p>
        )}
        {x.stopReason && <span>停止原因 {x.stopReason}</span>}
        {triggers.map((item) => (
          <span key={item.id}>
            触发来源 {item.triggerType} · {item.triggerRefId}
          </span>
        ))}
        {x.finalMessageId && <span>回复编号 {x.finalMessageId}</span>}
        {x.status === 'UNKNOWN' && (
          <p role="alert" className="adm-risk">
            执行结果待核对，请先检查正式回复和工具回执，避免重复提交。
          </p>
        )}
        {timeline.map((item, i) => (
          <span className="subtle" key={i}>
            {clock(item.at)} · {statuses[item.status] || item.status}
          </span>
        ))}
        {toolCalls.map((item, i) => (
          <span key={i}>
            工具调用 {item.title || item.kind || item.toolCallId} · {item.status || '未记录'}
          </span>
        ))}
        {permissionDecisions.map((item, i) => (
          <span key={i}>
            权限决定 {item.title || item.toolKind} · {item.decision} · {item.decidedBy || item.source} ·{' '}
            {clock(item.decidedAt)}
          </span>
        ))}
      </div>
    </Dialog>
  )
}

export function RuntimeActivity({ t, team, root, sessions = [], onRefresh }) {
  const [search, setSearch] = useState('')
  const [selected, select] = useState(null)
  const teams = new Map(
    team
      ? [[team.id, team.name]]
      : [...t.rooms.map((r) => [r.remoteId, r.name]), ...t.bots.map((b) => [b.teamId, b.name])],
  )
  teams.delete(undefined)
  const state = useReads(...[...teams.keys()].map((id) => '/teams/' + id + '/activations?limit=50'))
  const sessionIds = new Set(sessions.filter((x) => x.rootTaskId === root?.id).map((x) => x.id))
  const rows = (state.data || [])
    .flat()
    .filter(
      (x) =>
        (!root || root.id === x.taskId || sessionIds.has(x.teamSessionId)) &&
        matches(
          search,
          x.id,
          x.requestId,
          x.taskId,
          x.finalMessageId,
          x.workerId,
          teams.get(x.teamId),
          x.errorMessage,
          x.status,
          statuses[x.status],
        ),
    )
    .sort((a, b) => b.claimedAt.localeCompare(a.claimedAt))
  return (
    <>
      <div className="between wrap">
        <Search value={search} onChange={setSearch} placeholder="搜索团队、执行编号或状态" />
        <Btn
          variant="ghost"
          disabled={!state.data && !state.error}
          onClick={() => {
            state.refresh()
            onRefresh?.()
          }}
        >
          刷新记录
        </Btn>
      </div>
      {state.error ? (
        <p role="alert">{state.error.message}</p>
      ) : !state.data ? (
        <p role="status">正在读取执行记录…</p>
      ) : rows.length ? (
        <div>
          {rows.map((x) => (
            <button type="button" key={x.id} className="adm-line" onClick={() => select(x)}>
              <span className="stack">
                <strong>
                  {teams.get(x.teamId)} · {x.id.slice(0, 8)}
                </strong>
                <span className="subtle">
                  {clock(x.claimedAt)} · {number(x.activeExecMs)} ms
                </span>
              </span>
              <span>{statuses[x.status] || x.status}</span>
            </button>
          ))}
        </div>
      ) : (
        <Empty title="没有匹配的执行记录" />
      )}
      <span className="subtle">每个团队最近 50 次执行。耗时来自 Runtime，不含排队时间。</span>
      {selected && (
        <ExecutionDetail
          key={selected.id}
          t={t}
          id={selected.id}
          teamName={teams.get(selected.teamId)}
          close={() => select(null)}
        />
      )}
    </>
  )
}
