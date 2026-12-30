import React, { useEffect, useState } from 'react'
import { Copy, History, Plus, RefreshCw, Trash2, Workflow } from 'lucide-react'
import { AdminNav } from '../admin.jsx'
import { ask, canSeeTask, toast, useApp } from '../store.js'
import { Btn, Dialog, Empty, Field, IconBtn, Page, Search, Status, Tabs } from '../ui.jsx'
import { ErrorText, Fold, searchable } from '../resourceCommon.jsx'
import { api } from './api.js'
import { failure, loadWorkflow, modes, newWorkflow, revisionQuery, versionPath } from './Workflow.js'
import { WorkflowEditor, WorkflowSummary } from './WorkflowEditor.jsx'
import { WorkflowTemplates } from './WorkflowTemplates.jsx'

const roundtableStatus = {
  RUNNING: '进行中',
  COMPLETED: '已完成',
  STOPPED: '已终止',
  GUARD_BLOCKED: '已被安全规则拦截',
  INACTIVE: '成员已停用',
}

function Roundtable({ session, owner, data }) {
  const [state, show] = useState(null)
  const [error, fail] = useState('')
  const [busy, wait] = useState(false)
  const read = async (stop) => {
    wait(true)
    fail('')
    try {
      const path = '/team-sessions/' + session.id + '/roundtable'
      show(await api(stop ? path + '/stop' : path, { method: stop ? 'POST' : 'GET' }))
    } catch (e) {
      fail(e.status === 404 ? '此会话还没有圆桌记录。' : failure(e))
    } finally {
      wait(false)
    }
  }
  return (
    <>
      <div className="row wrap">
        <Btn size="sm" disabled={busy} onClick={() => read(false)}>
          {state ? '刷新圆桌' : '查看圆桌'}
        </Btn>
        {state && (
          <span className="subtle" role="status">
            {roundtableStatus[state.status] || state.status} · 已发言 {state.completedTurns} 次
            {state.waitingFor && ' · 等待 ' + (data.agents[state.waitingFor] || '下一位成员')}
          </span>
        )}
        {owner && state?.status === 'RUNNING' && (
          <Btn
            size="sm"
            disabled={busy}
            onClick={() =>
              ask(
                '终止本次圆桌？',
                '后续发言将不再推进本次讨论。已发出的消息保留。',
                () => read(true),
                '确认终止',
              )
            }
          >
            终止圆桌
          </Btn>
        )}
      </div>
      <ErrorText value={error} />
    </>
  )
}

function TaskStages({ data, owner, run, busy }) {
  const { t } = useApp()
  const tasks = new Map(
    t.tasks
      .filter(canSeeTask)
      .flatMap((q) => [q, ...(q.nodes || [])])
      .filter((q) => q.remoteId)
      .map((q) => [q.remoteId, q]),
  )
  const staged = new Map(data.board.map((row) => [row.taskId, row]))
  const sessions = new Map(data.sessions.filter((s) => s.kind === 'TASK').map((s) => [s.rootTaskId, s]))
  const ids = [...new Set([...staged.keys(), ...sessions.keys()])].filter((id) => tasks.has(id))
  if (!ids.length) return null
  const move = (row, action, label) =>
    ask(
      label + '？',
      tasks.get(row.taskId).title + ' · ' + row.name,
      () =>
        run(async () => {
          const result = await api(
            '/tasks/' + row.taskId + '/stage/' + action + '?revision=' + row.revision,
            { method: 'POST' },
          )
          toast('当前阶段 · ' + result.stage.name)
        }),
      label,
    )
  return (
    <Fold title={'任务与会话的锁定版本 · ' + ids.length}>
      {ids.map((id) => {
        const row = staged.get(id)
        const session = sessions.get(id)
        const versionId = row?.versionId || session.collabDefinitionVersionId
        const version = data.history.find((v) => v.versionId === versionId)
        const stage = version?.stages?.[row?.position]
        return (
          <div className="rs-preview stack" key={id}>
            <div className="between wrap">
              <strong>{tasks.get(id).title}</strong>
              <Status value={version ? 'v' + version.versionNo : '内置策略'} />
            </div>
            {session && (
              <span className="subtle">
                {session.collabDefinitionVersionId === versionId
                  ? '会话沿用任务版本'
                  : '会话版本与阶段记录不一致'}
              </span>
            )}
            {session && version?.mode === 'ROUNDTABLE' && (
              <Roundtable session={session} owner={owner} data={data} />
            )}
            {row && (
              <>
                <span>
                  {row.position + 1} / {row.stageCount} · {row.name}
                </span>
                <span className="subtle">
                  {[
                    row.approvalSatisfied ? '审批条件已满足' : '等待负责人批准',
                    row.childrenSatisfied
                      ? '子任务条件已满足'
                      : '还有 ' + row.incompleteChildren + ' 项未完成',
                    stage?.exitHook,
                  ]
                    .filter(Boolean)
                    .join(' · ')}
                </span>
                {owner && (
                  <div className="row wrap">
                    {(!row.approvalSatisfied || (stage?.exitHook && !stage.approvalRequired)) && (
                      <Btn size="sm" disabled={busy} onClick={() => move(row, 'APPROVE', '批准阶段')}>
                        批准阶段
                      </Btn>
                    )}
                    {row.position + 1 < row.stageCount && (
                      <Btn
                        size="sm"
                        disabled={busy || !row.approvalSatisfied || !row.childrenSatisfied}
                        onClick={() => move(row, 'ADVANCE', '推进阶段')}
                      >
                        推进阶段
                      </Btn>
                    )}
                    {row.position > 0 && (
                      <Btn size="sm" disabled={busy} onClick={() => move(row, 'ROLLBACK', '退回上一阶段')}>
                        退回上一阶段
                      </Btn>
                    )}
                  </div>
                )}
              </>
            )}
          </div>
        )
      })}
    </Fold>
  )
}

function Versions({ data, close, copy, busy, error }) {
  const [selected, choose] = useState(data.history[1]?.versionId || data.current.versionId)
  const current = data.history[0] || data.current
  const old = data.history.find((item) => item.versionId === selected) || current
  return (
    <Dialog
      title={data.current.name}
      onClose={busy ? undefined : close}
      width={650}
      footer={
        <>
          <Btn onClick={close} disabled={busy}>
            关闭
          </Btn>
          {copy && (
            <Btn variant="primary" disabled={busy || !!data.draft} icon={History} onClick={() => copy(old)}>
              {old === current ? '复制为草稿' : '载入历史版本'}
            </Btn>
          )}
        </>
      }
    >
      <div className="stack">
        {data.history.length > 1 && (
          <Field label="对比版本">
            <select value={selected} onChange={(e) => choose(e.target.value)}>
              {data.history.map((v) => (
                <option key={v.versionId} value={v.versionId}>
                  v{v.versionNo} · {modes[v.mode]}
                </option>
              ))}
            </select>
          </Field>
        )}
        <div className={old === current ? 'stack' : 'grid2'}>
          {(old === current ? [current] : [current, old]).map((v) => (
            <div key={v.versionId} className="rs-preview stack">
              <strong>
                {v === current ? '当前' : '对照'} v{v.versionNo}
              </strong>
              <WorkflowSummary input={v} agents={data.agents} />
            </div>
          ))}
        </div>
        {copy && (
          <p className="subtle">
            {data.draft
              ? '已有团队草稿，请先处理再复制。'
              : '载入后生成团队草稿。发布新版本后，后续任务才使用这些规则。'}
          </p>
        )}
        <ErrorText value={error} />
      </div>
    </Dialog>
  )
}

function TeamWorkflow({ room, rooms, select }) {
  const { t } = useApp()
  const owner = t.status === '已启用' && room.status === '已启用' && room.owner === 'me'
  const [data, set] = useState(null)
  const [error, fail] = useState('')
  const [busy, wait] = useState(false)
  const [editor, edit] = useState(null)
  const [versions, compare] = useState(false)
  const [tab, filter] = useState('全部')
  const [query, search] = useState('')
  const [refresh, bump] = useState(0)
  const path = versionPath(room.remoteId)
  const reload = () => {
    set(null)
    edit(null)
    compare(false)
    fail('')
    bump((x) => x + 1)
  }
  useEffect(() => {
    const controller = new AbortController()
    const { signal } = controller
    loadWorkflow(room.remoteId, owner, signal)
      .then((value) => {
        if (!signal.aborted) set(value)
      })
      .catch((e) => {
        if (!signal.aborted) fail(failure(e))
      })
    return () => controller.abort()
  }, [refresh, room.remoteId, owner])
  const run = async (fn, reset = true) => {
    if (busy) return
    wait(true)
    fail('')
    try {
      await fn()
      if (reset) reload()
    } catch (e) {
      fail(failure(e))
    } finally {
      wait(false)
    }
  }
  const copy = (source) =>
    run(async () => {
      const draft = await api(path + '/' + source.versionId + '/copy', { method: 'POST' })
      set({ ...data, draft })
      compare(false)
      edit(draft)
      toast('已将 v' + source.versionNo + ' 复制为团队草稿')
    }, false)
  const discard = () =>
    ask(
      '删除团队草稿？',
      '此操作不会更改已发布的版本。',
      () => run(() => api(path + '/draft' + revisionQuery(data.draft.revision), { method: 'DELETE' })),
      '删除草稿',
      true,
    )
  const create = () => edit(data.draft || { input: newWorkflow(data, room) })
  const rows = data
    ? searchable(
        [
          ...(data.draft ? [{ ...data.draft.input, state: '草稿' }] : []),
          { ...data.current, state: '已发布' },
        ].filter((p) => tab === '全部' || p.state === tab),
        query,
        'name',
        'instructions',
      )
    : []
  return (
    <Page
      title="协作策略"
      actions={
        <>
          <IconBtn icon={RefreshCw} label="刷新团队策略" disabled={busy} onClick={reload} />
          <WorkflowTemplates room={owner ? room : null} />
          {owner && data && (
            <Btn variant="primary" icon={Plus} disabled={busy} onClick={create}>
              {data.draft ? '继续编辑草稿' : '新建策略'}
            </Btn>
          )}
        </>
      }
    >
      <AdminNav />
      <Field
        label="适用团队"
        hint={
          owner
            ? '每个团队保留一份共享草稿。发布后只影响新任务与新会话。'
            : '可查看团队已发布的策略，仅启用团队的负责人可以编辑。'
        }
      >
        <select value={room.remoteId} disabled={busy} onChange={(e) => select(e.target.value)}>
          {rooms.map((r) => (
            <option key={r.remoteId} value={r.remoteId}>
              {r.name}
            </option>
          ))}
        </select>
      </Field>
      <ErrorText value={error} />
      {!data && !error && (
        <p role="status" className="subtle">
          正在读取团队策略…
        </p>
      )}
      {data && (
        <>
          <div className="between wrap rs-tools">
            <Tabs items={owner ? ['全部', '已发布', '草稿'] : ['全部']} value={tab} onChange={filter} />
            <Search value={query} onChange={search} placeholder="搜索策略或规则" />
          </div>
          <div className="rs-list">
            {rows.map((p) => {
              const draft = p.state === '草稿'
              const open = draft ? create : () => compare(true)
              return (
                <div className="rs-policy" key={p.state}>
                  <button className="rs-title row grow" onClick={open} disabled={busy}>
                    <span className="rs-sigil">
                      <Workflow size={19} />
                    </span>
                    <span className="grow">
                      <span className="row">
                        <strong className="truncate">{p.name || '未命名草稿'}</strong>
                        <span className="subtle">
                          {p.builtin ? '内置' : 'v' + (draft ? p.expectedVersion + 1 : p.versionNo)}
                        </span>
                      </span>
                      <span className="subtle truncate">{p.instructions || '尚无额外说明'}</span>
                    </span>
                  </button>
                  <span className="rs-policy-meta subtle">{modes[p.mode]}</span>
                  <Status value={p.state} />
                  <div className="row">
                    {draft && (
                      <IconBtn icon={Trash2} label="删除团队草稿" disabled={busy} onClick={discard} />
                    )}
                    {!draft && owner && !p.builtin && !data.draft && (
                      <Btn icon={Copy} size="sm" variant="ghost" disabled={busy} onClick={() => copy(p)}>
                        复制
                      </Btn>
                    )}
                    <Btn size="sm" disabled={busy} onClick={open}>
                      {draft ? '编辑' : p.builtin ? '查看' : '版本'}
                    </Btn>
                  </div>
                </div>
              )
            })}
            {!rows.length && <Empty title="没有匹配的协作策略" icon={Workflow} />}
          </div>
          <TaskStages data={data} owner={owner} busy={busy} run={run} />
          {versions && (
            <Versions
              data={data}
              close={() => compare(false)}
              copy={owner && !data.current.builtin ? copy : null}
              busy={busy}
              error={error}
            />
          )}
          {owner && editor && (
            <WorkflowEditor
              room={room}
              data={data}
              initial={editor}
              close={() => edit(null)}
              reload={reload}
            />
          )}
        </>
      )}
    </Page>
  )
}

export function WorkflowPolicies() {
  const { t } = useApp()
  const [team, select] = useState('')
  const rooms = t.rooms.filter((room) => room.remoteId)
  const room = rooms.find((r) => r.remoteId === team) || rooms[0]
  return room ? (
    <TeamWorkflow key={room.remoteId + '/' + room.owner} room={room} rooms={rooms} select={select} />
  ) : (
    <Page title="协作策略" actions={<WorkflowTemplates />}>
      <AdminNav />
      <Empty icon={Workflow} title="暂无可用团队" description="请先创建或加入一个团队。" />
    </Page>
  )
}
