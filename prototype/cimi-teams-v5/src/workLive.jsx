import React, { useState, useEffect } from 'react'
import { readSnapshot } from './live/deliveries.js'
import { useApp, ask, commit, uid, openModal } from './store.js'
import { taskAction, issueFor, terminal, readySteps, needsPlan, guard, waitingFor } from './workData.js'
import { Btn, Field } from './ui.jsx'
import { Sheet } from './taskV5UI.jsx'

export function useSnapshots(versions) {
  const [, render] = useState(0)
  useEffect(() => {
    const missing = versions.filter(
      (item) => item.remoteId && item.content === undefined && !item.contentError,
    )
    if (!missing.length) return
    let closed = false
    Promise.all(missing.map(readSnapshot)).then(() => {
      if (!closed) render((n) => n + 1)
    })
    return () => {
      closed = true
    }
  }, [versions[0]])
}

export function SyncState({ q }) {
  if (q.sample) return <div className="notice">示例任务 · 操作仅用于演示，不会派发给团队。</div>
  if (q.pendingTask)
    return (
      <p className="subtle" role="status">
        正在同步任务…
      </p>
    )
  if (!q.syncError) return null
  return (
    <div className="notice stack" role="alert">
      <strong>任务操作未确认</strong>
      <p>{q.syncError}</p>
      <div className="row wrap">
        {q.failedTask && <Btn onClick={() => taskAction(q, q.failedTask.kind, q.failedTask)}>重试</Btn>}
        {q.remoteId && <Btn onClick={() => taskAction(q, 'refresh')}>重新读取任务</Btn>}
      </div>
    </div>
  )
}

function DeliveryForm({ q, close, change }) {
  const { t } = useApp()
  const previous = t.artifacts.find((a) => a.taskId === q.id && a.status === '已驳回')
  const [items, setItems] = useState(
    () =>
      q.deliveryDraft?.items || [
        { id: uid(), title: previous?.title || q.title, content: previous?.content || '' },
      ],
  )
  const [note, setNote] = useState(q.deliveryDraft?.note || '')
  const [error, show] = useState('')
  const [complete, check] = useState(false)
  const remaining = q.nodes.filter((n) => !n.done)
  const edit = (id, fields) => setItems(items.map((i) => (i.id === id ? { ...i, ...fields } : i)))
  const save = () => {
    if (q.status !== '执行中' || q.pendingTask) return show('任务已更新，请重新打开提交窗口。')
    if (guard(t, q, true)) return show(guard(t, q, true))
    if (remaining.some((n) => waitingFor(q, n))) return show('请先处理暂停或委托中的工作项。')
    if (remaining.length && !complete) return show('请确认未关闭的工作项已经完成。')
    if (items.some((i) => !i.title.trim() || !i.content.trim())) return show('请填写每份成果的名称和内容。')
    if (new Set(items.map((i) => i.title.trim())).size !== items.length)
      return show('同一提交中的成果名称不能重复。')
    if (!note.trim()) return show('请填写检查记录和依据。')
    taskAction(q, 'submit', { items: items.map((i) => ({ ...i, title: i.title.trim() })), note: note.trim() })
    close()
    change('verify')
  }
  return (
    <Sheet
      title="提交成果"
      onClose={close}
      width={570}
      footer={
        <>
          <Btn
            onClick={() => {
              commit(() => {
                q.deliveryDraft = { items, note }
              })
              close()
            }}
          >
            保存草稿
          </Btn>
          <Btn variant="primary" onClick={save} disabled={!!q.pendingTask}>
            提交验收
          </Btn>
        </>
      }
    >
      <div className="stack">
        <p>{q.criteria}</p>
        {previous && <div className="notice">上次退回 · {previous.reason}</div>}
        {items.map((item, index) => (
          <div className="stack wk-block" key={item.id}>
            <div className="between">
              <h3>成果 {index + 1}</h3>
              {items.length > 1 && (
                <Btn size="sm" onClick={() => setItems(items.filter((i) => i.id !== item.id))}>
                  移除
                </Btn>
              )}
            </div>
            <Field label="成果名称">
              <input
                maxLength={256}
                value={item.title}
                onChange={(e) => edit(item.id, { title: e.target.value })}
              />
            </Field>
            <Field label="成果内容">
              <textarea
                rows={5}
                value={item.content}
                onChange={(e) => edit(item.id, { content: e.target.value })}
              />
            </Field>
          </div>
        ))}
        <Btn onClick={() => setItems([...items, { id: uid(), title: '', content: '' }])}>添加成果</Btn>
        <Field label="检查记录与依据">
          <textarea
            rows={3}
            value={note}
            onChange={(e) => setNote(e.target.value)}
            placeholder="列明检查方法、来源和仍未验证的内容"
          />
        </Field>
        {!!remaining.length && (
          <label className="row">
            <input type="checkbox" checked={complete} onChange={(e) => check(e.target.checked)} />
            已核对剩余的 {remaining.length} 项工作，提交时一并标为完成
          </label>
        )}
        <p className="subtle">同名成果会生成新版本。本次提交将锁定清单中的版本，只供任务内验收。</p>
        {error && (
          <p className="wk-error" role="alert">
            {error}
          </p>
        )}
      </div>
    </Sheet>
  )
}

export function LiveAction({ q, tab, change, readOnly }) {
  const { t } = useApp()
  const [deliver, open] = useState(false)
  const [approval, review] = useState(false)
  const [text, setText] = useState('')
  const decision = q.todos?.find((x) => x.id === q.approval?.id)
  const next = readySteps(q)
  const start = () => {
    if (!q.planPending && needsPlan(q))
      return commit(() => {
        q.planPending = true
      })
    const reason = guard(t, q)
    if (reason)
      return commit(() => {
        q.syncError = reason
      })
    taskAction(q, 'start')
  }
  const decide = (value) => {
    const send = () => {
      taskAction(q, 'decide', { todo: decision, decision: value, text })
      review(false)
    }
    if (value === 'APPROVE')
      ask('批准本次操作？', q.scope + '。本次仅记录授权，不执行外部业务写入。', send, '确认批准')
    else send()
  }
  return (
    <div className={'wk-action ' + (terminal(q) ? 'is-done' : '')}>
      <div className="grow stack">
        <strong>{q.planPending ? '等待确认' : q.status === '待开始' ? '讨论中' : q.status}</strong>
        <p>
          {q.status === '执行中'
            ? next.length
              ? '下一步 · ' + next.map((n) => n.title).join('、')
              : '请核对工作项和交付内容。'
            : issueFor(q)}
        </p>
      </div>
      {!readOnly && !q.pendingTask && !q.syncError && (
        <div className="row wrap">
          {q.status === '待开始' && q.canPropose !== false && (
            <Btn variant="primary" onClick={start}>
              {q.planPending ? '确认计划并执行' : needsPlan(q) ? '生成计划' : '开始执行'}
            </Btn>
          )}
          {q.status === '执行中' && (
            <Btn variant="primary" onClick={() => open(true)}>
              提交成果
            </Btn>
          )}
          {q.remoteId && ['执行中', '失败'].includes(q.status) && <Recovery key={q.id + q.status} q={q} />}
          {q.status === '已暂停' && (
            <Btn variant="primary" onClick={() => taskAction(q, 'resume')}>
              继续执行
            </Btn>
          )}
          {q.status === '已阻塞' && (!q.denied || q.canPropose !== false) && (
            <Btn variant="primary" onClick={() => taskAction(q, q.denied ? 'approval' : 'unblock')}>
              {q.denied ? '重新申请' : '解除阻塞'}
            </Btn>
          )}
          {q.status === '待审批' && decision && (
            <Btn variant="primary" onClick={() => review(true)}>
              处理审批
            </Btn>
          )}
          {q.status === '待验收' && tab !== 'verify' && (
            <Btn variant="primary" onClick={() => change('verify')}>
              {q.acceptance ? '查看并验收' : '查看提交'}
            </Btn>
          )}
          {q.status === '已完成' && <Btn onClick={() => change('files')}>查看成果</Btn>}
          {terminal(q) && (
            <Btn
              onClick={() =>
                openModal('task', { title: q.title, executor: q.executor, criteria: q.criteria })
              }
            >
              重新发起
            </Btn>
          )}
          {q.remoteId && (
            <Btn size="sm" variant="ghost" onClick={() => taskAction(q, 'refresh')}>
              刷新进展
            </Btn>
          )}
        </div>
      )}
      {deliver && <DeliveryForm q={q} close={() => open(false)} change={change} />}
      {approval && decision && (
        <Sheet
          title="审批执行授权"
          onClose={() => review(false)}
          footer={
            <>
              <Btn onClick={() => decide('REJECT')} disabled={!text.trim()}>
                拒绝
              </Btn>
              <Btn variant="primary" onClick={() => decide('APPROVE')}>
                批准本次操作
              </Btn>
            </>
          }
        >
          <div className="stack">
            <h3>{decision.title}</h3>
            <p>
              {q.auth} · {q.scope}
            </p>
            <p>{q.criteria}</p>
            <Field label="处理意见">
              <textarea
                value={text}
                rows={3}
                onChange={(e) => setText(e.target.value)}
                placeholder="拒绝时请填写原因"
              />
            </Field>
          </div>
        </Sheet>
      )}
    </div>
  )
}

function Recovery({ q }) {
  const [version, open] = useState(null)
  const [reason, edit] = useState('')
  const retry = q.status === '失败'
  const label = retry ? '核对并重试' : '标记失败'
  const changed = q.remoteVersion !== version
  function confirm() {
    if (changed || !reason.trim() || q.pendingTask) return
    taskAction(q, retry ? 'retry' : 'fail', { reason: reason.trim(), expectedVersion: version })
    open(null)
  }
  return (
    <>
      <Btn variant={retry ? 'primary' : 'ghost'} onClick={() => { edit(''); open(q.remoteVersion) }}>
        {label}
      </Btn>
      {version !== null && (
        <Sheet
          title={label}
          onClose={() => open(null)}
          footer={
            <>
              <Btn onClick={() => open(null)}>取消</Btn>
              <Btn variant={retry ? 'primary' : 'danger'} disabled={changed || !reason.trim()} onClick={confirm}>
                {retry ? '已核对，恢复执行' : '确认标记失败'}
              </Btn>
            </>
          }
        >
          <div className="stack">
            <h3>{q.title}</h3>
            {retry && <p>{q.issue}</p>}
            <p className="subtle">
              {retry
                ? '请先核对在途操作与已有成果。恢复后沿用当前任务和会话，已完成的工作不会重复提交。'
                : '停止新的派发，保留当前任务和已有成果。修复原因后可核对并重试。'}
            </p>
            <Field label={retry ? '核对结果' : '失败原因'}>
              <textarea required rows={3} maxLength={320} value={reason} onChange={(e) => edit(e.target.value)} />
            </Field>
            {changed && <p role="alert">任务已更新，请关闭后重新核对。</p>}
          </div>
        </Sheet>
      )}
    </>
  )
}
