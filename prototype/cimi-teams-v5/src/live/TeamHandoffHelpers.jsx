import React, { useEffect, useState } from 'react'
import { UserPlus } from 'lucide-react'
import { api } from './api.js'
import { Btn, Field, Dialog, Status } from '../ui.jsx'
import { toast } from '../store.js'
import { taskAction } from '../workData.js'

const state = {
  PENDING: '待接受',
  ACCEPTED: '协助中',
  DECLINED: '已拒绝',
  RETURNED: '已回传',
  ENDED: '已结束',
}
const action = { ACCEPT: '接受邀请', DECLINE: '拒绝邀请', END: '结束协助', RETURN: '提交说明' }
const rich = { whiteSpace: 'pre-wrap', overflowWrap: 'anywhere' }

export function TaskAssistance({ t, task }) {
  const path = task
    ? '/teams/' + task.remoteTeamId + '/tasks/' + task.remoteId + '/assistance'
    : '/projects/' + t.remoteId + '/task-assistance'
  const [modal, show] = useState(null)
  const [error, fail] = useState('')
  const [rows, set] = useState([])
  const [rev, refresh] = useState(0)
  const [busy, pending] = useState(false)
  const reload = () => refresh((n) => n + 1)
  useEffect(() => {
    const controller = new AbortController()
    const { signal } = controller
    pending(true)
    api(path, { signal })
      .then((items) => {
        if (signal.aborted) return
        set(items)
        fail('')
      })
      .catch((e) => {
        if (signal.aborted) return
        set([])
        show(null)
        fail(e.message)
      })
      .finally(() => {
        if (!signal.aborted) pending(false)
      })
    const timer = setInterval(() => {
      if (!document.hidden) reload()
    }, 15000)
    return () => {
      controller.abort()
      clearInterval(timer)
    }
  }, [path, rev])
  useEffect(() => {
    if (modal?.row && !rows.some((row) => row.id === modal.row.id && row.version === modal.row.version))
      show(null)
  }, [rows, modal])
  const active = task && !task.archived && ['待开始', '执行中', '已阻塞'].includes(task.status)
  const name = (id) => t.members.find((m) => m.remoteId === id)?.name || '已离开成员'
  return (
    <section className="stack" aria-label={task ? '临时协作' : '收到的协助邀请'}>
      <div className="between wrap">
        <h3>
          {task ? '临时协作' : '收到的协助邀请'} · {rows.length}
        </h3>
        <div className="row wrap">
          <Btn variant="ghost" size="sm" disabled={busy} onClick={reload}>
            刷新邀请
          </Btn>
          {active && (
            <Btn size="sm" icon={UserPlus} onClick={() => show({})}>
              邀请协助
            </Btn>
          )}
        </div>
      </div>
      {error && <span role="alert">{error}</span>}
      {rows.map((r) => {
        const choices = task
          ? ['PENDING', 'ACCEPTED', 'RETURNED'].includes(r.status)
            ? ['END']
            : []
          : r.status === 'PENDING'
            ? ['ACCEPT', 'DECLINE']
            : r.status === 'ACCEPTED'
              ? ['RETURN']
              : []
        return (
          <article key={r.id} className="adm-info" aria-label={r.duty}>
            <div className="between wrap">
              <strong>{r.duty}</strong>
              <Status value={state[r.status]} />
            </div>
            <span className="subtle">
              {task ? '邀请 ' + name(r.recipientId) : '来自 ' + name(r.createBy)} ·{' '}
              {r.createTime?.replace('T', ' ').slice(0, 16)}
            </span>
            <details>
              <summary>查看共享摘要</summary>
              <p style={rich}>{r.excerpt}</p>
            </details>
            {r.reply && (
              <div className="notice" style={rich}>
                {r.reply}
              </div>
            )}
            <div className="row wrap">
              {choices.map((a) => (
                <Btn size="sm" key={a} onClick={() => show({ row: r, verb: a })}>
                  {action[a]}
                </Btn>
              ))}
            </div>
          </article>
        )
      })}
      {modal && (
        <HelperDialog
          {...{ modal, t, path, task }}
          close={() => show(null)}
          done={() => {
            show(null)
            reload()
          }}
        />
      )}
    </section>
  )
}

function HelperDialog({ modal, t, path, task, close, done }) {
  const { row, verb } = modal
  const [clientKey] = useState(() => crypto.randomUUID())
  const [roster, load] = useState([])
  const [busy, pending] = useState(false)
  const [error, fail] = useState('')
  const [selected, choose] = useState('')
  const [duty, setDuty] = useState('')
  const [materials, setMaterials] = useState('')
  const [note, setNote] = useState('')
  const human = t.members.filter((m) => m.remoteId && m.id !== 'me' && m.role !== 'viewer')
  const bot = roster.find((m) => m.id === selected)
  useEffect(() => {
    if (row) return
    const controller = new AbortController()
    const { signal } = controller
    api('/teams/' + task.remoteTeamId + '/members', { signal })
      .then((members) => {
        if (!signal.aborted) load(members.filter((m) => m.memberType === 'AGENT' && m.status === 'ACTIVE'))
      })
      .catch((e) => {
        if (!signal.aborted) fail(e.message)
      })
    return () => controller.abort()
  }, [task?.remoteTeamId, row])
  const valid = row ? ['END', 'ACCEPT'].includes(verb) || note.trim() : selected && duty.trim() && note.trim()
  async function submit() {
    if (!valid || busy) return
    pending(true)
    try {
      if (bot) {
        await api('/tasks/' + task.remoteId + '/subtasks', {
          method: 'POST',
          headers: { 'Idempotency-Key': clientKey },
          body: {
            title: duty.trim(),
            description: materials.trim() || null,
            completionCriteria: note.trim(),
            assigneeMemberId: bot.id,
            acceptanceMode: 'SELF',
            priority: 'MEDIUM',
            dependsOn: [],
          },
        })
        taskAction(task, 'refresh')
        toast('已为本队 Bot 创建工作项')
      } else {
        const body = row
          ? { version: row.version, action: verb, reply: note.trim() }
          : { recipientId: selected, clientKey, duty: duty.trim(), excerpt: note.trim() }
        await api(row ? path + '/' + row.id : path, { method: 'POST', body })
        toast(row ? '协助记录已更新' : '邀请已送达，等待对方接受')
      }
      done()
    } catch (e) {
      fail(e.message)
    } finally {
      pending(false)
    }
  }
  return (
    <Dialog
      title={row ? action[verb] : '邀请协助'}
      onClose={() => !busy && close()}
      footer={
        <>
          <Btn disabled={busy} onClick={close}>
            取消
          </Btn>
          <Btn variant="primary" disabled={busy || !valid} onClick={submit}>
            {row ? '确认' + action[verb] : bot ? '确认派工' : '确认邀请'}
          </Btn>
        </>
      }
    >
      <div className="stack">
        {row ? (
          <>
            <strong style={rich}>{row.duty}</strong>
            <p style={rich}>{row.excerpt}</p>
            {verb === 'END' && (
              <p className="notice">结束后对方无法再从邀请入口读取摘要或回传，已提交的说明保留在发起团队。</p>
            )}
            {['DECLINE', 'RETURN'].includes(verb) && (
              <Field label={verb === 'DECLINE' ? '拒绝原因' : '协助说明'}>
                <textarea rows={4} maxLength={4000} value={note} onChange={(e) => setNote(e.target.value)} />
              </Field>
            )}
          </>
        ) : (
          <>
            <Field label="协助人">
              <select value={selected} onChange={(e) => choose(e.target.value)}>
                <option value="">请选择真人或本队 Bot</option>
                {human.map((m) => (
                  <option key={m.remoteId} value={m.remoteId}>
                    {m.name} · 真人
                  </option>
                ))}
                {roster.map((m) => (
                  <option key={m.id} value={m.id}>
                    {m.displayName} · 本队 Bot
                  </option>
                ))}
              </select>
            </Field>
            <Field label="参与职责">
              <input maxLength={256} value={duty} onChange={(e) => setDuty(e.target.value)} />
            </Field>
            {bot && (
              <Field label="本次工作资料" hint="仅填写获准供本队 Bot 处理的内容。">
                <textarea
                  rows={4}
                  maxLength={4000}
                  value={materials}
                  onChange={(e) => setMaterials(e.target.value)}
                />
              </Field>
            )}
            <Field label={bot ? '工作项验收条件' : '将共享的摘要'}>
              <textarea rows={4} maxLength={4000} value={note} onChange={(e) => setNote(e.target.value)} />
            </Field>
            <p className="notice">
              {bot
                ? '使用已获授权的团队成员，在任务图中创建工作项。'
                : '仅分享以上两项和邀请人信息。对方在「发布与分享」中独立接受或拒绝，无需加入原团队。'}
            </p>
          </>
        )}
        {error && <span role="alert">{error}</span>}
      </div>
    </Dialog>
  )
}
