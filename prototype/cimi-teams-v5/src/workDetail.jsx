import React, { useState, useEffect, useRef } from 'react'
import {
  Plus,
  X,
  Maximize2,
  Minimize2,
  Star,
  ArrowUpRight,
  ArrowLeft,
  ChevronRight,
  FileText,
  Inbox,
  CircleCheck,
  ShieldCheck,
  Pause,
  Play,
  RotateCcw,
  Download,
  Share2,
  SquarePen,
  FileCheck2,
  LockKeyhole,
  Archive,
  BookOpen,
  ArrowRight,
  MessagesSquare,
} from 'lucide-react'
import {
  useApp,
  commit,
  go,
  openModal,
  toast,
  ask,
  uid,
  person,
  canSeeTask,
  now,
  allowedSession,
  openTeamTask,
  postToTeam,
} from './store.js'
import { Sheet as Dialog, Inline } from './taskV5UI.jsx'
import { LiveAction, SyncState, useSnapshots } from './workLive.jsx'
import { Page, Field, Search, Btn, IconBtn, Avatar, Status, Empty, Tabs } from './ui.jsx'
import {
  connectedTask,
  queueTask,
  taskAction,
  active,
  waitingFor,
  usableTaskSource,
  sourceSnapshot,
  syncWaiting,
  announce,
  needsPlan,
  artifactSeries,
  updatePackage,
  ensureTaskConversation,
  coordinator,
  event,
  actorIds,
  issueFor,
  setStatus,
  launch,
  guard,
  terminal,
  currentArtifact,
  latestArtifacts,
  readySteps,
  isRoom,
  advance,
  today,
} from './workData.js'
import { FilePanel } from './resources.jsx'
import { Graph, People } from './workGraph.jsx'

const tabs = [
  ['', '概览'],
  ['graph', '任务图'],
  ['files', '文件与成果'],
  ['verify', '验证与验收'],
  ['activity', '活动记录'],
].map(([value, label]) => ({ value, label }))
const verifyStates = ['待复核', '待验收']
const exec = (q) => ['执行中', '已阻塞', '失败'].includes(q.status)
const reuse = (q, a) =>
  openModal('task', {
    title: '继续改进' + q.title,
    executor: q.executor,
    source: '成果复用',
    strategy: q.strategy,
    criteria: q.criteria,
    ref: a ? a.title + ' v' + a.version : q.ref,
    context: a?.content || '',
    secret: q.secret,
    allowed: q.allowed,
  })
const reason = (q) =>
  q.status === '待审批'
    ? '需要授权'
    : q.status === '已阻塞'
      ? '等待处理'
      : q.status === '已完成'
        ? '协作已验收'
        : q.status === '执行中'
          ? '下一步'
          : q.status

function Timeline({ q }) {
  const { t } = useApp()
  return (
    <div className="wk-timeline">
      {q.events.map((e) => (
        <div key={e.id} className="row">
          <Avatar id={e.actor} size={28} />
          <div className="grow">
            <div className="between wrap">
              <strong>{person(t, e.actor).name}</strong>
              <span className="subtle">{e.time}</span>
            </div>
            <p>{e.text}</p>
          </div>
        </div>
      ))}
    </div>
  )
}
function DataList({ items }) {
  return (
    <dl className="wk-data">
      {items.map(
        ([k, v]) =>
          v !== '' &&
          v !== undefined &&
          v !== null && (
            <div key={k}>
              <dt>{k}</dt>
              <dd>{v}</dd>
            </div>
          ),
      )}
    </dl>
  )
}
function Notes({ q, close, mode }) {
  const { t, user } = useApp()
  const [value, set] = useState(''),
    [owner, select] = useState(q.owner)
  const change = mode === '交接任务'
  const save = () => {
    if (q.remoteId && change) {
      taskAction(q, 'owner', { owner, reason: value.trim() })
      close()
      return
    }
    if (q.remoteId && mode === '补充资料') {
      taskAction(q, 'edit', {
        fields: {
          title: q.title,
          scope: q.scope,
          context: [q.context, value].filter(Boolean).join('\n'),
          criteria: q.criteria,
          priority: q.priority,
          due: q.due,
        },
      })
      close()
      return
    }
    commit(() => {
      if (change) {
        q.owner = owner
        q.snooze = 0
        event(q, '转派任务至' + person(t, owner).name + ' · ' + value)
      } else if (mode === '等待事件') {
        setStatus(q, '等待中', '等待「' + value + '」事件到达。')
        q.waitReason = value
        event(q, '开始等待事件 · ' + value)
      } else {
        q.context = (q.context ? q.context + '\n' : '') + value
        event(q, '补充资料 · ' + value)
      }
    }, mode)
    close()
  }
  return (
    <Dialog
      title={mode}
      onClose={close}
      footer={
        <>
          <Btn onClick={close}>取消</Btn>
          <Btn variant="primary" disabled={!value.trim() || (change && owner === q.owner)} onClick={save}>
            确认
          </Btn>
        </>
      }
    >
      <div className="stack">
        {change && (
          <>
            <DataList
              items={[
                [q.status, q.title],
                ['已完成', q.nodes.filter((n) => n.done).length + ' / ' + q.nodes.length + ' 项'],
                ['当前范围', q.scope],
                ['验收人', q.remoteId && q.acceptor ? person(t, q.acceptor).name + '（交接后不变）' : ''],
                ['未决事项', q.issue || '无'],
              ]}
            />
            <Field label="接手人">
              <select value={owner} onChange={(e) => select(e.target.value)}>
                {t.members
                  .filter(
                    (m) =>
                      m.role !== 'viewer' &&
                      (!q.secret || m.id === q.owner || q.allowed.includes(m.id)) &&
                      (!q.remoteId || actorIds(t, q).includes(m.id)),
                  )
                  .map((m) => (
                    <option key={m.id} value={m.id}>
                      {m.name}
                    </option>
                  ))}
              </select>
            </Field>
          </>
        )}
        <Field label={change ? '未决问题与处理建议' : mode === '等待事件' ? '触发条件' : '补充内容'}>
          <textarea
            value={value}
            rows={3}
            onChange={(e) => set(e.target.value)}
            placeholder={mode === '等待事件' ? '例如 开发版本提交完成' : '填写说明'}
          />
        </Field>
        <div className="notice">
          {change
            ? '目标、进展和证据将同步交给接手人。原负责人的资源权限不会随之转移。'
            : mode === '等待事件'
              ? '等待期间暂停新执行。可以手动模拟条件匹配或取消订阅。'
              : '补充资料仅在当前任务内共享，不会写入其他会话。'}
        </div>
      </div>
    </Dialog>
  )
}
export function Approval({ q, close }) {
  const { t, user } = useApp()
  const [text, set] = useState(''),
    [err, show] = useState('')
  const [once, choose] = useState(true)
  const requestRef = React.useRef(q.decisionId)
  const resource = q.resource || q.ref || q.title
  function decide(choice) {
    if (
      q.status !== '待审批' ||
      q.decisionId !== requestRef.current ||
      (q.attentionUser || q.owner) !== user.id
    )
      return show('当前申请已更新。请返回任务会话处理最新请求。')
    if (choice !== '批准' && !text.trim()) return show('请写明原因，让执行者知道如何调整。')
    const run = () => {
      if (q.remoteId) {
        const todo = q.todos.find((x) => x.id === requestRef.current)
        if (!todo) return show('这项审批已更改。请刷新。')
        taskAction(q.attentionSource || q, 'decide', { todo, decision: choice === '批准' ? 'APPROVE' : 'REJECT', text })
        close()
        return
      }
      commit(() => {
        if (choice === '批准') {
          q.approved = true
          q.grantId = uid()
          q.denied = false
          q.nodes.forEach((n) => {
            if (n.block === '待授权') n.block = ''
          })
          ;(t.grants ??= []).unshift({
            id: q.grantId,
            once,
            subject: q.executor,
            resource,
            scope: q.auth + ' · ' + (q.auth === 'A1' ? '只读' : '任务授权'),
            taskId: q.id,
            status: '已授权',
            until: once ? '限本次操作' : '限本次任务',
          })
          launch(t, q)
        } else {
          q.approved = false
          q.denied = true
          setStatus(q, '已阻塞', choice + '授权 · ' + text)
        }
        announce(
          t,
          q,
          choice +
            '授权 · ' +
            resource +
            (choice === '批准' ? (once ? ' · 仅本次操作' : ' · 本任务内同类操作') : ' · ' + text),
        )
        event(q, choice + '授权 · ' + resource + (text ? ' · ' + text : ''))
      }, choice + '任务授权')
      close()
    }
    if (choice === '批准' && q.auth >= 'A3')
      ask(
        '批准高风险操作？',
        '仅允许 ' +
          person(t, q.executor).name +
          ' 在「' +
          resource +
          '」内执行本次请求。' +
          (q.remoteId ? '批准结果将写入审批记录。' : '模拟操作不会产生外部变更。'),
        run,
        '确认批准',
      )
    else run()
  }
  return (
    <Inline
      title="审批执行授权"
      onClose={close}
      footer={
        <>
          <Btn variant="ghost" onClick={() => decide('要求修改')}>
            要求修改
          </Btn>
          <Btn onClick={() => decide('拒绝')}>拒绝</Btn>
          <Btn variant="primary" onClick={() => decide('批准')}>
            {once ? '批准本次操作' : '本任务内允许同类操作'}
          </Btn>
        </>
      }
    >
      <div className="stack">
        <h3>{q.title}</h3>
        <p>{issueFor(q)}</p>
        <DataList
          items={[
            ['执行者', person(t, q.executor).name],
            ['资源', resource],
            [
              '动作',
              q.auth +
                ' · ' +
                { A0: '仅提出建议', A1: '只读分析', A2: '隔离验证', A3: '业务写入', A4: '外部发布' }[q.auth],
            ],
            ['生效范围', once ? '仅当前操作一次' : '仅本任务内同类操作' + (q.due ? '，截止 ' + q.due : '')],
            ['依据', q.criteria],
            ['上限', q.budget + ' 点 · ' + q.env],
          ]}
        />
        <div className="notice">
          批准后继续执行，可在权限管理中撤销后续授权。拒绝或要求修改将阻止本次操作。
        </div>
        {!q.remoteId && q.auth < 'A3' && (
          <label className="row">
            <input type="checkbox" checked={!once} onChange={(e) => choose(!e.target.checked)} />{' '}
            本任务内允许同一执行者对该资源重复同类操作
          </label>
        )}
        <Field label="处理意见">
          <textarea
            rows={2}
            placeholder="拒绝或要求修改时填写"
            value={text}
            onChange={(e) => set(e.target.value)}
          />
        </Field>
        {err && (
          <span className="wk-error" role="alert">
            {err}
          </span>
        )}
      </div>
    </Inline>
  )
}
function Action({ q, tab, change, readOnly }) {
  const { t, user, admin } = useApp(),
    [approval, show] = useState(false)
  if (connectedTask(q) && q.status !== '草稿')
    return <LiveAction q={q} tab={tab} change={change} readOnly={readOnly} />
  const a = currentArtifact(t, q),
    next = readySteps(q)
  const done = terminal(q),
    decision = q.status === '待审批' || verifyStates.includes(q.status)
  const restricted = (q.attentionUser || q.owner) !== user.id && decision
  const edit = () => openModal('task', { editId: q.id })
  const update = (fn, label) =>
    commit(() => {
      fn()
      event(q, label)
    }, label)
  const resume = () =>
    update(
      () => {
        q.planPending = !q.planPending && needsPlan(q)
        launch(t, q)
        announce(
          t,
          q,
          q.planPending
            ? '计划已生成，确认前不会派工。'
            : '已检查执行条件，当前' + q.status + '。' + issueFor(q),
        )
      },
      q.planPending ? '确认计划' : needsPlan(q) ? '生成计划' : '开始执行',
    )
  const trigger = () =>
    update(
      () => {
        if (q.waitReason === '本地离线') t.localOnline = true
        launch(t, q)
      },
      q.waitReason === '本地离线' ? '模拟设备重新联机' : '等待事件已匹配',
    )
  const failGate = () =>
    update(
      () => {
        if (q.policy.blocking) {
          q.gateFailed = true
          setStatus(q, '已阻塞', '阶段门禁未通过，缺少前一阶段的交接记录。')
        }
      },
      '模拟门禁失败 · ' + (q.policy?.blocking ? '已停止分配新工作' : '非阻塞，记录后继续执行'),
    )
  const retry = () => {
    if (q.gateFailed)
      return ask(
        '补齐交接记录并重新检查？',
        '按当前分工补齐上一阶段的验收记录，模拟检查通过后恢复工作。',
        () =>
          update(() => {
            q.gateFailed = false
            launch(t, q)
          }, '阶段门禁重新检查通过'),
        '补齐并重验',
      )
    if (q.denied || /撤销/.test(q.issue))
      return update(() => {
        q.denied = false
        setStatus(q, '待审批', q.request || '重新请求当前任务所需的授权。')
      }, '重新提交授权')
    if (q.unknown)
      return ask(
        '核对外部操作结果',
        '请确认已在来源系统核对本次写入未完成。重试将跳过已经完成的步骤。此处仅演示人工核对。',
        () =>
          update(() => {
            q.unknown = false
            launch(t, q)
          }, '已人工核对外部状态，保留已有成果并重试'),
        '确认未写入并重试',
      )
    update(() => launch(t, q), '恢复执行，保留有效成果')
  }
  const env = q.waitReason === '本地离线'
  const detail = tab === 'verify' || tab === 'files'
  if (verifyStates.includes(q.status) && detail) return null
  const primary = (label, fn, icon) => (
    <Btn variant="primary" icon={icon} onClick={fn}>
      {label}
    </Btn>
  )
  return (
    <div className={'wk-action ' + (done ? 'is-done' : '')}>
      <div className="grow stack">
        <strong>{q.status === '待开始' ? (q.planPending ? '等待确认' : '讨论中') : reason(q)}</strong>
        <p>
          {q.status === '执行中'
            ? next.length
              ? next.length > 1
                ? next.length + ' 项并行'
                : '处理「' + next[0].title + '」'
              : '分工已完成，等待提交成果。'
            : issueFor(q)}
          {q.status === '执行中' && q.nodes.some((n) => !n.done && waitingFor(q, n)) && ' · 部分工作等待中'}
        </p>
        {q.status === '待审批' && (
          <div className="subtle">
            {q.auth} · {q.resource || q.ref || q.scope} · 仅限本次
          </div>
        )}
        {q.delegation && (
          <span className="subtle">
            专项委托 · {q.delegation.name} · {q.delegation.status}
          </span>
        )}
        {restricted && <span className="subtle">需由{person(t, q.attentionUser || q.owner).name}处理</span>}
      </div>
      {!readOnly && !restricted && (
        <div className="row wrap">
          {q.status === '执行中' && (
            <>
              {['执行前检查', '阶段门禁'].includes(q.policy?.hook) && (
                <Btn variant="ghost" onClick={failGate}>
                  模拟门禁失败
                </Btn>
              )}
              {q.nodes.some((n) => !n.done) && (
                <Btn onClick={() => commit(() => advance(t, q, false), '模拟推进一个阶段')}>推进一步</Btn>
              )}
              {primary(
                '模拟执行并提交',
                () => {
                  commit(() => advance(t, q, true), '模拟执行并提交')
                  if (q.status === '待复核') change('verify')
                },
                Play,
              )}
            </>
          )}
          {q.status === '草稿' && primary('编辑并发起', edit)}
          {q.status === '待审批' && primary('处理审批', () => show(true), ShieldCheck)}
          {q.status === '已暂停' &&
            primary(
              '继续执行',
              () =>
                update(() => {
                  const prev = q.paused
                  q.paused = null
                  if (prev && prev.status !== '执行中') {
                    Object.assign(q, prev)
                  } else launch(t, q)
                }, '继续执行'),
              Play,
            )}
          {q.status === '待开始' &&
            primary(q.planPending ? '确认计划并执行' : needsPlan(q) ? '生成计划' : '开始执行', resume, Play)}
          {q.status === '等待中' &&
            q.waitReason === '专项委托' &&
            admin &&
            primary('查看专项委托', () => go('services', q.id))}
          {q.status === '等待中' && !['工作项', '专项委托'].includes(q.waitReason) && (
            <>
              {env ? (
                <Btn onClick={edit}>更换环境</Btn>
              ) : (
                <Btn
                  onClick={() =>
                    ask(
                      '取消等待？',
                      '停止订阅后，本次事件不会再触发执行。任务将保持暂停。',
                      () => update(() => setStatus(q, '已暂停'), '取消事件订阅'),
                      '取消订阅',
                    )
                  }
                >
                  取消订阅
                </Btn>
              )}
              {primary(env ? '模拟设备联机' : '模拟事件到达', trigger)}
            </>
          )}
          {verifyStates.includes(q.status) &&
            primary(q.status === '待复核' ? '核对证据' : '查看并验收', () => change('verify'), FileCheck2)}
          {['失败', '已阻塞'].includes(q.status) &&
            (q.delegation && ['失败', '已取消'].includes(q.delegation.status)
              ? admin && primary('重新委托', () => go('services', q.id))
              : /来源服务/.test(q.issue) && guard(t, q)
                ? admin && primary('查看服务', () => go('services'))
                : /预算|步骤上限|停用/.test(q.issue)
                  ? primary('调整任务', edit)
                  : primary(
                      q.denied || /撤销/.test(q.issue)
                        ? '重新申请'
                        : q.unknown
                          ? '核对并重试'
                          : q.gateFailed
                            ? '补齐并重验'
                            : '恢复执行',
                      retry,
                      RotateCcw,
                    ))}
          {done && a && <Btn onClick={() => change('files')}>查看成果</Btn>}
          {q.status === '已完成' && <Btn onClick={() => go('evolution')}>查看持续改进</Btn>}
          {done && primary('重新发起', () => reuse(q, a))}
        </div>
      )}
      {approval && <Approval q={q} close={() => show(false)} />}
    </div>
  )
}

export function TaskDetail({ q }) {
  const { t, user, viewer, sub, admin } = useApp(),
    [modal, open] = useState('')
  const tab = tabs.some((x) => x.value === sub) ? sub : ''
  const change = (v) => go('task', q.id, v)
  const versions = t.artifacts.filter((a) => a.taskId === q.id)
  const a = versions[0]
  const done = terminal(q),
    readOnly = viewer || q.archived
  const canModify =
    !readOnly && !done && !q.pendingTask && (q.owner === user.id || admin || actorIds(t, q).includes(user.id))
  const edit = canModify && exec(q)
  const origin = t.sessions.find((s) => s.id === q.sessionId && allowedSession(t, s))
  const pause = () =>
    ask(
      '暂停执行？',
      '将停止安排新步骤。已完成 ' + q.nodes.filter((n) => n.done).length + ' 项，在途的外部操作仍可能完成。',
      () =>
        q.remoteId
          ? taskAction(q, 'pause')
          : commit(() => {
              q.paused = { status: q.status, issue: q.issue, waitReason: q.waitReason }
              setStatus(q, '已暂停')
              event(q, '暂停新步骤')
            }, '暂停任务'),
      '确认暂停',
    )
  const cancel = () =>
    ask(
      '取消任务？',
      '已完成 ' +
        q.nodes.filter((n) => n.done).length +
        ' / ' +
        q.nodes.length +
        ' 项。后续工作将停止，现有文件和历史保留，外部已完成的操作无法保证撤销。',
      () =>
        q.remoteId
          ? taskAction(q, 'cancel', { reason: '用户取消任务' })
          : commit(() => {
              setStatus(q, '已取消')
              if (a && verifyStates.includes(a.status)) a.status = '已取消'
              if (q.delegation?.status === '执行中') q.delegation.status = '已取消'
              event(q, '取消任务，保留已有记录')
            }, '取消协作任务'),
      '确认取消',
      true,
    )
  const back = () => go('tasks')
  const guarded = !canModify && !done && (q.attentionUser || q.owner) !== user.id
  return (
    <Page
      title={q.title}
      actions={
        <>
          <IconBtn label="返回协作任务" icon={ArrowLeft} onClick={back} />
          {isRoom(t, q.executor) &&
            person(t, q.executor).members.includes(user.id) &&
            q.status !== '草稿' && (
              <Btn icon={MessagesSquare} onClick={() => openTeamTask(q)}>
                任务会话
              </Btn>
            )}
          {canModify && (
            <>
              {q.status !== '草稿' && (!q.remoteId || ['待开始', '执行中'].includes(q.status)) && (
                <Btn icon={SquarePen} onClick={() => openModal('task', { editId: q.id })}>
                  调整任务
                </Btn>
              )}
              {['执行中', '等待中'].includes(q.status) && (
                <Btn icon={Pause} onClick={pause}>
                  暂停
                </Btn>
              )}
              <Btn variant="ghost" onClick={cancel}>
                取消任务
              </Btn>
            </>
          )}
          {done && !viewer && !(q.remoteId && q.archived) && (
            <Btn
              icon={Archive}
              onClick={() =>
                q.remoteId
                  ? taskAction(q, 'archive')
                  : commit(() => {
                      q.archived = !q.archived
                      event(q, q.archived ? '已归档' : '取消归档')
                    }, '更新归档状态')
              }
            >
              {q.archived ? '取消归档' : '归档'}
            </Btn>
          )}
        </>
      }
    >
      <div className="stack wk-detail">
        <SyncState q={q} />
        <div className="row wrap wk-meta">
          <Status value={q.status} />
          {q.secret && (
            <span className="row">
              <LockKeyhole size={14} />
              机密
            </span>
          )}
          <span className="row">
            <Avatar id={q.executor} size={22} />
            {person(t, q.executor).name}
          </span>
          <span>{person(t, q.owner).name}负责</span>
          <span>{q.strategy}</span>
          <span>{q.mode}模式</span>
          <span>{q.due} 截止</span>
        </div>
        <div className="row wk-criteria">
          <ShieldCheck size={16} />
          <span>{q.criteria}</span>
        </div>
        <Tabs items={tabs} value={tab} onChange={change} />
        {(tab === '' || tab === 'verify' || tab === 'graph') && (
          <Action q={q} tab={tab} change={change} readOnly={guarded || readOnly} />
        )}
        {tab === '' && (
          <div className="wk-split">
            <div className="stack wk-left">
              <Graph q={q} compact edit={edit} />
              <button className="link row" onClick={() => change('graph')}>
                查看依赖图
                <ArrowRight size={15} />
              </button>
              <section className="stack">
                <div className="between">
                  <h3>范围与资料</h3>
                  {edit && (
                    <Btn variant="ghost" size="sm" icon={Plus} onClick={() => open('补充资料')}>
                      补充资料
                    </Btn>
                  )}
                </div>
                <p>{q.scope}</p>
                {q.context && <p className="wk-plain notice">{q.context}</p>}
                {origin && (
                  <button
                    className="row link"
                    onClick={() =>
                      go(
                        isRoom(t, origin.target) ? 'room' : 'bot',
                        origin.target,
                        origin.kind === 'public' ? '' : origin.id,
                      )
                    }
                  >
                    <MessagesSquare size={16} />
                    返回讨论 · {origin.title}
                  </button>
                )}
                {q.routineId && (
                  <button className="row link" onClick={() => go('routine', q.routineId)}>
                    查看自动化来源 <ArrowUpRight size={15} />
                  </button>
                )}
              </section>
              <section className="stack">
                <div className="between">
                  <h3>近期活动</h3>
                  <button className="link" onClick={() => change('activity')}>
                    全部记录
                  </button>
                </div>
                <Timeline q={{ events: q.events.slice(0, 3) }} />
              </section>
            </div>
            <aside className="stack wk-facts">
              <h3>执行设置</h3>
              <DataList
                items={[
                  ['工作来源', q.source],
                  ['关联对象', q.ref || '无'],
                  ['优先级', q.priority],
                  ['授权', q.auth + (q.approved ? ' · 已批准' : '')],
                  ['环境', q.remoteId ? '本机 Teams 服务' : q.env + ' · 模拟'],
                  ['执行消耗', q.spent + ' / ' + q.budget + ' 点'],
                  ['策略版本', q.policy ? 'v' + q.policy.version : '初始定义'],
                  ['门禁', q.policy?.hook || '提交后验证'],
                  ['委托状态', q.delegation?.status],
                  ['业务来源', q.external],
                  ['回传状态', q.external ? (q.returned ? '已回传 · 业务验收待确认' : '未回传') : null],
                ]}
              />
              <People q={q} edit={edit} />
              {(canModify || done) && !readOnly && (
                <div className="stack wk-aux">
                  {canModify && (
                    <>
                      <Btn onClick={() => open('交接任务')}>交接任务</Btn>
                      {q.status === '执行中' && !q.remoteId && (
                        <Btn onClick={() => open('等待事件')}>等待事件</Btn>
                      )}
                      {exec(q) && !q.secret && admin && (
                        <Btn onClick={() => go('services', q.id)}>跨团队委托</Btn>
                      )}
                    </>
                  )}
                  {q.status === '已完成' && (
                    <>
                      <Btn onClick={() => go('evolution', q.id)}>查看改进提案</Btn>
                      {q.external && !q.returned && (
                        <Btn
                          onClick={() =>
                            ask(
                              '回传协作结果？',
                              '仅回传已验收版本的状态和成果引用。来源系统仍需完成业务验收。',
                              () =>
                                commit(() => {
                                  q.returned = true
                                  event(q, '已向' + q.external + '模拟回传版本和状态')
                                }, '模拟回传协作结果'),
                              '确认回传',
                            )
                          }
                        >
                          回传至 {q.external}
                        </Btn>
                      )}
                    </>
                  )}
                </div>
              )}
            </aside>
          </div>
        )}
        {tab === 'activity' && <Timeline q={q} />}
        {tab === 'graph' && <Graph q={q} edit={edit} />}
        {tab === 'files' && (
          <>
            <h3>成果版本</h3>
            {versions.length ? (
              <div>
                {versions.map((v) => (
                  <ArtifactRow key={v.id} a={v} />
                ))}
              </div>
            ) : (
              <p className="subtle">正式提交的成果将在这里保留版本和验收记录。</p>
            )}
            <h3>任务文件</h3>
            <FilePanel taskId={q.id} />
          </>
        )}
        {tab === 'verify' &&
          (a ? (
            <Verify q={q} a={a} edit={canModify && (q.attentionUser || q.owner) === user.id} />
          ) : (
            <Empty
              title="尚未提交候选成果"
              description="完成任务分工后提交候选版本，或从任务文件中选择交付内容。"
            />
          ))}
      </div>
      {modal && <Notes q={q} mode={modal} close={() => open('')} />}
    </Page>
  )
}

function Evidence({ a }) {
  const { t } = useApp()
  return (
    <>
      <h3>
        验证证据 <span className="subtle">{a.remoteId ? '提交记录' : '模拟结果'}</span>
      </h3>
      {a.remoteId ? (
        <div className="stack">
          {a.records.map((r, i) => (
            <p className="subtle" key={i}>
              {r.text}
            </p>
          ))}
          <p className="subtle">
            {a.contentError ||
              (a.content === undefined
                ? '正在读取提交快照…'
                : '已读取提交快照。检查依据由提交人提供，未自动执行独立测试。')}
          </p>
        </div>
      ) : a.evidence.length ? (
        <div>
          {a.evidence.map((x, i) => (
            <div key={i} className="wk-evidence">
              <div className="between wrap">
                <span className="row">
                  <Status value={x.ok ? '通过' : '未通过'} />
                  <strong>{x.name}</strong>
                </span>
                <span className="subtle">{x.time}</span>
              </div>
              <p className="subtle">{x.text}</p>
            </div>
          ))}
        </div>
      ) : (
        <div className="notice">此版本尚无证据，验证通过后才可进入复核。</div>
      )}
      {a.review && (
        <section className="stack wk-review">
          <h3>{a.review.actor === 'rule' ? '规则复核' : '独立复核'}</h3>
          <div className="row">
            {a.review.actor === 'rule' ? (
              <>
                <ShieldCheck size={18} />
                交付门禁
              </>
            ) : (
              <>
                <Avatar id={a.review.actor} size={24} />
                <span>{person(t, a.review.actor).name}</span>
              </>
            )}
            <span className="subtle">{a.review.time}</span>
          </div>
          <p>{a.review.text}</p>
        </section>
      )}
      {a.reason && <div className="notice">处理意见 · {a.reason}</div>}
      {a.accept && (
        <div className="notice">
          {person(t, a.accept.actor).name} 验收了 v{a.version} · {a.accept.time}
          <br />
          {a.accept.text}
        </div>
      )}
    </>
  )
}
function Verify({ q, a, edit, inline = false, quote, onChange }) {
  const { t, user } = useApp()
  const [method, choose] = useState('交付清单'),
    [outcome, result] = useState('通过'),
    [modal, open] = useState(''),
    [text, set] = useState(''),
    [error, show] = useState('')
  const pool = t.bots.filter(
    (b) =>
      active(b) &&
      b.scope !== 'private' &&
      b.id !== t.main &&
      b.id !== a.author &&
      b.id !== q.executor &&
      !q.nodes.some((n) => n.assignee === b.id),
  )
  pool.sort((b, c) => Number(c.id === 'qa') - Number(b.id === 'qa'))
  const ruleOnly = !pool.length && !q.secret && q.auth < 'A3'
  const [reviewer, pick] = useState(pool[0]?.id || (ruleOnly ? 'rule' : ''))
  const reviewStep = ruleOnly ? '规则复核' : '独立复核'
  const valid = a.evidence.length > 0 && a.evidence.every((e) => e.ok)
  const eligible =
    edit && currentArtifact(t, q)?.id === a.id && a.status === '待复核' && q.status === '待复核'
  const delivery = q.delivery
  const activeDelivery = !!(q.acceptance && delivery?.artifactVersionIds.includes(a.remoteId))
  useSnapshots(
    activeDelivery ? t.artifacts.filter((x) => delivery.artifactVersionIds.includes(x.remoteId)) : [a],
  )
  const canAccept = q.remoteId
    ? activeDelivery &&
      q.status === '待验收' &&
      !q.pendingTask &&
      !q.syncError &&
      delivery.artifactVersionIds.every((id) =>
        t.artifacts.some(
          (item) =>
            item.id === id && item.content !== undefined && !item.contentError && item.status === '待验收',
        ),
      )
    : edit &&
      currentArtifact(t, q)?.id === a.id &&
      q.status === '待验收' &&
      a.status === '待验收' &&
      a.review &&
      valid
  const begin = (mode) => {
    set('')
    show('')
    open(mode)
  }
  const run = () => {
    commit(() => {
      a.evidence = [
        { name: method, ok: true, time: now(), text: '已逐项检查 v' + a.version + ' · ' + q.criteria },
        {
          name: '证据完整性',
          ok: outcome === '通过',
          time: now(),
          text: outcome === '通过' ? '交付文件与输入来源一致。' : '模拟缺少异常场景的复测记录。',
        },
      ]
      a.review = null
      q.issue = outcome === '通过' ? '' : '验证未通过，请补充证据或驳回返工。'
      event(q, '模拟验证 · ' + method + ' · ' + outcome)
    }, '模拟验证')
  }
  function decide() {
    if (q.remoteId) {
      if (!activeDelivery || q.pendingTask || q.status !== '待验收')
        return show('本次提交或待办已更新，请重新打开。')
      if (modal === '确认验收' && !canAccept) return show('请先核对所有成果版本。')
      if (modal === '驳回返工' && !text.trim()) return show('请填写具体问题与返工要求。')
      taskAction(q, 'decide', {
        todo: q.acceptance,
        decision: modal === '确认验收' ? 'APPROVE' : 'REJECT',
        text,
      })
      open('')
      return
    }
    if (currentArtifact(t, q)?.id !== a.id || !(eligible || canAccept))
      return show('当前版本或处理人已改变，请打开最新的待办。')
    if (modal === '驳回返工' && !text.trim()) return show('请填写具体问题与返工要求。')
    if (modal === reviewStep && (!reviewer || !valid)) return show('必须选择独立复核者且全部检查通过。')
    if (modal === '附加证据' && !text.trim()) return show('请填写证据内容与来源。')
    if (modal === '确认验收' && !canAccept) return show('请先核对本次验证与独立复核。')
    commit(
      () => {
        const version = 'v' + a.version
        if (modal === '附加证据') {
          a.evidence.push({ name: '人工补充', ok: true, text, time: now() })
          event(q, '为 ' + version + ' 添加证据说明')
        } else if (modal === reviewStep) {
          a.review = {
            actor: reviewer,
            time: now(),
            text: text || '已逐项核对成功条件和提交证据，建议验收。',
          }
          a.status = '待验收'
          setStatus(q, '待验收')
          event(q, reviewStep + '通过 · ' + version, ruleOnly ? user.id : reviewer)
        } else if (modal === '驳回返工') {
          a.reason = text
          a.status = '已驳回'
          q.attempts++
          const old = q.nodes.at(-1)
          old.done = false
          old.output = ''
          launch(t, q)
          q.context = (q.context ? q.context + '\n' : '') + '返工要求 · ' + text
          event(q, '驳回 ' + version + ' · ' + text)
        } else {
          a.accept = { actor: user.id, time: now(), text: text || '按本版成功条件验收通过。' }
          a.status = '已验收'
          a.records.unshift({ time: now(), text: '完成任务内验收，尚未对外分享' })
          setStatus(q, '已完成')
          event(q, '验收通过 ' + version + ' · 未对外发布')
          for (const parent of t.tasks.filter((p) => !terminal(p))) {
            for (const n of parent.nodes.filter((n) => !n.done && n.childId === q.id)) {
              n.result = { id: a.id, title: a.title, version: a.version }
              event(parent, '收到委托结果 · ' + n.title + ' · 等待接收', q.executor)
              announce(
                t,
                parent,
                '委托工作「' + n.title + '」已交付 ' + version + '，请接收后继续。',
                'graph',
                '查看回传',
                q.executor,
              )
            }
          }
        }
        updatePackage(t, a)
        announce(
          t,
          q,
          modal + ' · ' + a.title + ' ' + version + (text ? '。' + text : ''),
          modal === '驳回返工' ? 'graph' : 'files',
          modal === '驳回返工' ? '查看返工' : '查看本次提交',
          modal === reviewStep && !ruleOnly ? reviewer : user.id,
        )
      },
      modal + ' · ' + a.version,
    )
    open('')
    if (modal === '驳回返工') inline ? onChange?.('graph') : openTeamTask(q)
    if (!inline && modal === '确认验收') openTeamTask(q, 'files')
  }
  return (
    <div className="wk-split">
      <div className="stack wk-left">
        <div className="between wrap">
          <h3>
            {q.status === '已完成' ? '本次提交' : '交付候选'} · v{a.version}
          </h3>
          {inline ? (
            <Btn
              size="sm"
              onMouseDown={(e) => e.preventDefault()}
              onClick={() => {
                const selection = window.getSelection()
                const excerpt = selection?.anchorNode?.parentElement?.closest('.wk-paper')
                  ? selection.toString().trim().slice(0, 160)
                  : ''
                quote?.('「' + a.title + ' · v' + a.version + '」' + (excerpt ? ' “' + excerpt + '”' : ''))
              }}
            >
              引用到聊天
            </Btn>
          ) : (
            <Btn size="sm" onClick={() => go('artifact', a.id)} icon={BookOpen}>
              查看版本
            </Btn>
          )}
        </div>
        <article className="wk-paper panel">
          <div className="row subtle">
            <FileText size={18} />
            {a.type} · {person(t, a.author).name} · {a.remoteId ? '提交快照' : '模拟交付'}
          </div>
          <h2>{a.title}</h2>
          {a.contentError ? (
            <p role="alert">{a.contentError}</p>
          ) : a.binary ? (
            <Btn onClick={() => download(a)}>下载本版文件</Btn>
          ) : a.type === '代码变更' ? (
            <pre className="wk-code">{a.content}</pre>
          ) : (
            <div className="wk-plain">{a.content}</div>
          )}
        </article>
      </div>
      <div className="stack wk-facts">
        {activeDelivery && (
          <>
            <h3>第 {delivery.round} 轮验收清单</h3>
            {delivery.artifactVersionIds.map((id) => {
              const item = t.artifacts.find((x) => x.id === id)
              return item ? (
                <button className="link" key={id} onClick={() => go('artifact', id)}>
                  {item.title} · v{item.version}
                </button>
              ) : (
                <p role="alert" key={id}>
                  清单中的版本不可用
                </p>
              )
            })}
          </>
        )}
        <Evidence a={a} />
        {eligible && (
          <>
            <div className="wk-check-config">
              <Field label="验证方式">
                <select value={method} onChange={(e) => choose(e.target.value)}>
                  {['交付清单', 'Verify Skill · 来源追踪', '代码回归', '可用性走查', '数据口径核对'].map(
                    (x) => (
                      <option key={x}>{x}</option>
                    ),
                  )}
                </select>
              </Field>
              <Field label="模拟结果">
                <select value={outcome} onChange={(e) => result(e.target.value)}>
                  <option>通过</option>
                  <option>未通过</option>
                </select>
              </Field>
            </div>
            <Btn variant={!valid ? 'primary' : 'default'} icon={ShieldCheck} onClick={run}>
              {a.evidence.length ? '重新验证' : '运行验证'}
            </Btn>
            {a.evidence.length > 0 && (
              <Btn variant="ghost" size="sm" icon={Plus} onClick={() => begin('附加证据')}>
                附加证据
              </Btn>
            )}
            {valid && (
              <Btn variant="primary" onClick={() => begin(reviewStep)}>
                {reviewStep}
              </Btn>
            )}
          </>
        )}
        {canAccept && (
          <Btn variant="primary" icon={CircleCheck} onClick={() => begin('确认验收')}>
            验收通过
          </Btn>
        )}
        {(eligible || canAccept || (activeDelivery && !q.pendingTask)) && (
          <Btn onClick={() => begin('驳回返工')}>驳回返工</Btn>
        )}
        {verifyStates.includes(q.status) && !edit && (
          <p className="subtle">
            由 {person(t, q.attentionUser || q.owner).name} 处理。当前身份可查看本次证据。
          </p>
        )}
        {q.status === '已完成' && (
          <Btn variant="primary" onClick={() => go('evolution')}>
            查看持续改进
          </Btn>
        )}
      </div>
      {modal && (
        <Inline
          title={modal}
          onClose={() => open('')}
          footer={
            <>
              <Btn onClick={() => open('')}>取消</Btn>
              <Btn
                disabled={modal === reviewStep && !reviewer}
                variant={modal === '驳回返工' ? 'danger' : 'primary'}
                onClick={decide}
              >
                {modal === reviewStep
                  ? '模拟复核通过'
                  : modal === '驳回返工'
                    ? '确认驳回'
                    : modal === '附加证据'
                      ? '保存证据'
                      : '确认验收'}
              </Btn>
            </>
          }
        >
          <div className="stack">
            <h3>
              {a.title} · v{a.version}
            </h3>
            {modal === '规则复核' && (
              <div className="notice">
                当前工作空间暂无其他专家。此任务为普通风险，允许由模拟门禁检查全部验证项和交付文件，再交负责人验收。
              </div>
            )}
            {modal === '独立复核' &&
              (pool.length ? (
                <Field label="独立复核 Bot" hint="排除承担本次执行或交付的 Bot。">
                  <select value={reviewer} onChange={(e) => pick(e.target.value)}>
                    {pool.map((p) => (
                      <option value={p.id} key={p.id}>
                        {p.name}
                      </option>
                    ))}
                  </select>
                </Field>
              ) : (
                <div className="notice">
                  暂无可用的独立复核者。请先从 Bot 目录添加另一位专家。
                  <button className="link" onClick={() => go('bots')}>
                    前往 Bot 目录
                  </button>
                </div>
              ))}
            {modal === '确认验收' && (
              <div className="notice">
                将按「{q.criteria}」验收本次提交的{' '}
                {delivery?.artifactVersionIds.length || a.items?.length || 1}{' '}
                项成果。此次确认不会对外发布或改变业务系统的验收状态。
              </div>
            )}
            {modal === '驳回返工' && (
              <div className="notice">
                {q.remoteId
                  ? '本轮清单将退回，保留版本和意见。重新提交会生成新版本。'
                  : '保留本版证据和意见，重新打开最后一个交付节点。下次提交生成新版本。'}
              </div>
            )}
            <Field
              label={
                modal === '驳回返工'
                  ? '问题与返工要求'
                  : modal === '附加证据'
                    ? '证据内容与来源'
                    : '意见（选填）'
              }
            >
              <textarea rows={3} value={text} onChange={(e) => set(e.target.value)} />
            </Field>
            {error && (
              <p className="wk-error" role="alert">
                {error}
              </p>
            )}
          </div>
        </Inline>
      )}
    </div>
  )
}

function ArtifactRow({ a }) {
  const { t } = useApp()
  return (
    <button className="wk-document list-row" onClick={() => go('artifact', a.id)}>
      <FileText size={21} />
      <div className="grow">
        <strong>{a.title}</strong>
        <p className="subtle">
          {a.type} · {person(t, a.author).name} · {a.updated}
        </p>
      </div>
      <span className="subtle">v{a.version}</span>
      <Status value={a.status} />
      <ChevronRight size={16} />
    </button>
  )
}
export function Artifacts() {
  const { t, id, user: getUser } = useApp(),
    [query, search] = useState(''),
    [tab, set] = useState('最新版本'),
    [team, teamPick] = useState(''),
    [showFav, setFav] = useState(false),
    [group, setGroup] = useState('按成果'),
    [cards, switchStyle] = useState(false),
    [type, pick] = useState('')
  const list =
    tab === '最新版本'
      ? latestArtifacts(t)
      : t.artifacts.filter((a) => canSeeTask(t.tasks.find((q) => q.id === a.taskId)))
  const items = list.filter(
    (a) =>
      (['最新版本', '全部版本'].includes(tab) || a.status === tab) &&
      (!team || t.tasks.find((q) => q.id === a.taskId)?.executor === team) &&
      (!showFav || a.starred?.includes(t.id + ':' + getUser.id)) &&
      (!type || a.type === type) &&
      [a.title, person(t, a.author).name, a.type].join(' ').toLowerCase().includes(query.toLowerCase()),
  )
  const grouped = items.reduce((map, item) => {
    const task = t.tasks.find((v) => v.id === item.taskId)
    const key = group === '按团队' ? task.executor : group === '按任务' ? item.taskId : 'all'
    if (!map.has(key))
      map.set(key, {
        title: group === '按团队' ? person(t, task.executor).name : group === '按任务' ? task.title : '',
        rows: [],
      })
    map.get(key).rows.push(item)
    return map
  }, new Map())
  return (
    <Page
      title="成果中心"
      actions={
        <Btn icon={Inbox} onClick={() => go('attention')}>
          待处理事项
        </Btn>
      }
    >
      <div className="stack">
        <div className="row wk-selects wrap">
          <select aria-label="按团队筛选成果" value={team} onChange={(e) => teamPick(e.target.value)}>
            <option value="">全部团队与 Bot</option>
            {[...t.rooms, ...t.bots].map((r) => (
              <option key={r.id} value={r.id}>
                {r.name}
              </option>
            ))}
          </select>
          <select aria-label="成果分组" value={group} onChange={(e) => setGroup(e.target.value)}>
            {['按成果', '按任务', '按团队'].map((v) => (
              <option key={v}>{v}</option>
            ))}
          </select>
          <Btn onClick={() => switchStyle(!cards)}>{cards ? '列表' : '卡片'}</Btn>
          <Btn icon={Star} variant={showFav ? 'primary' : 'default'} onClick={() => setFav(!showFav)}>
            已收藏
          </Btn>
          <Search placeholder="搜索成果、作者" value={query} onChange={search} />
          <select aria-label="成果类型" value={type} onChange={(e) => pick(e.target.value)}>
            <option value="">所有类型</option>
            {[...new Set(list.map((a) => a.type))].map((s) => (
              <option key={s}>{s}</option>
            ))}
          </select>
        </div>
        <Tabs
          value={tab}
          onChange={set}
          items={['最新版本', '全部版本', '待复核', '待验收', '已验收', '已驳回', '已撤回']}
        />
        <div>
          {items.length ? (
            [...grouped].map(([id, section]) => (
              <section className="wk-result-group" key={id}>
                {section.title && (
                  <h3>
                    {section.title} <small className="subtle">{section.rows.length} 项</small>
                  </h3>
                )}
                <div className={cards ? 'wk-result-cards' : ''}>
                  {section.rows.map((a) => (
                    <ArtifactRow key={a.id} a={a} />
                  ))}
                </div>
              </section>
            ))
          ) : (
            <Empty title="暂无对应成果" description="从任务提交交付内容后会在这里显示。" />
          )}
        </div>
      </div>
    </Page>
  )
}
function download(a) {
  const link = document.createElement('a')
  if (a.remoteId) {
    if (a.contentError) return toast(a.contentError)
    link.href = a.binary || URL.createObjectURL(new Blob([a.content], { type: 'text/plain;charset=utf-8' }))
    link.download = a.title
    link.click()
    if (!a.binary) setTimeout(() => URL.revokeObjectURL(link.href), 1000)
    return
  }
  link.href = URL.createObjectURL(
    new Blob(
      [
        'Cimi Teams · 模拟成果\n',
        a.title + ' v' + a.version + '\n\n',
        a.content,
        '\n\n验收条件\n',
        a.criteria,
        '\n\n模拟证据\n',
        a.evidence.map((e) => e.name + ' · ' + e.text).join('\n'),
      ],
      { type: 'text/plain;charset=utf-8' },
    ),
  )
  link.download = a.title + '-v' + a.version + '.txt'
  link.click()
  setTimeout(() => URL.revokeObjectURL(link.href), 1000)
}
export function RecordView({ q, a }) {
  const { t, user, admin, viewer } = useApp(),
    [modal, open] = useState(false),
    [to, pick] = useState('')
  const versions = t.artifacts.filter((x) => x.taskId === q.id && artifactSeries(x) === artifactSeries(a))
  useSnapshots(versions)
  const key = t.id + ':' + user.id,
    starred = a.starred?.includes(key)
  const accepted = a.accept && a.status === '已验收'
  const canPublish = !a.remoteId && !viewer && (user.id === q.owner || admin)
  const revoke = a.status === '已验收'
  const related = !viewer && a.id === currentArtifact(t, q)?.id && verifyStates.includes(q.status)
  const options = t.rooms.filter((r) => active(r) && r.members.includes(user.id))
  const deliver = () => {
    const room = options.find((r) => r.id === to)
    if (!room || q.secret) return toast('无法分享到此公共讨论')
    commit(() => {
      a.shared = room.name
      a.records.unshift({ time: now(), text: '模拟分享到 ' + room.name })
      postToTeam(t, to, user.id, '已分享成果「' + a.title + '」v' + a.version + '，可在成果中心查看。', {
        artifactId: a.id,
      })
      event(q, '分享 v' + a.version + ' 至 ' + room.name)
    }, '分享到小队公共讨论')
    open(false)
    toast('已分享至' + room.name + '的公共讨论')
  }
  const toggle = () =>
    ask(
      revoke ? '撤回此版本？' : '重新发布此版本？',
      revoke
        ? '停止新的分享和下载。无法收回已下载的外部副本，既有验收记录保留。'
        : '按原验收范围恢复本版分享和下载，不扩大授权。',
      () =>
        commit(() => {
          a.status = revoke ? '已撤回' : '已验收'
          a.records.unshift({ time: now(), text: revoke ? '撤回版本' : '恢复发布' })
          event(q, (revoke ? '撤回' : '重新发布') + ' v' + a.version)
        }, '调整成果发布状态'),
      revoke ? '确认撤回' : '确认发布',
      revoke,
    )
  return (
    <Page
      title={a.title}
      actions={
        <>
          <IconBtn label="返回成果中心" icon={ArrowLeft} onClick={() => go('artifacts')} />
          <Btn
            icon={Star}
            onClick={() =>
              commit(() => {
                a.starred = starred ? a.starred.filter((v) => v !== key) : [...(a.starred || []), key]
              })
            }
          >
            {starred ? '取消收藏' : '收藏'}
          </Btn>
          {accepted && (
            <Btn icon={Download} disabled={a.remoteId && a.content === undefined} onClick={() => download(a)}>
              下载
            </Btn>
          )}
          {accepted && canPublish && !q.secret && options.length > 0 && (
            <Btn icon={Share2} onClick={() => open(true)}>
              分享
            </Btn>
          )}
          {related && (
            <Btn variant="primary" onClick={() => openTeamTask(q, 'verify')}>
              前往{q.status.slice(1)}
            </Btn>
          )}
          {accepted && !viewer && (
            <Btn icon={Plus} variant="primary" onClick={() => reuse(q, a)}>
              复用至新任务
            </Btn>
          )}
        </>
      }
    >
      <div className="wk-split">
        <div className="stack wk-left">
          <div className="row wrap">
            <Status value={a.status} />
            <span className="subtle">
              v{a.version} · {a.type} · {person(t, a.author).name} · {a.updated} ·{' '}
              {a.remoteId ? '提交快照' : '模拟成果'}
            </span>
          </div>
          <button
            className="link row"
            onClick={() => {
              q.viewArtifact = a.id
              openTeamTask(q, 'files')
            }}
          >
            来源任务 · {q.title}
            <ArrowUpRight size={16} />
          </button>
          {a.status === '已撤回' ? (
            <Empty title="该版本已撤回" description="验收记录保留，暂停分享与下载。" />
          ) : (
            <article className="panel wk-paper wk-plain">
              {a.contentError || a.content || (a.binary && '文件可下载查看')}
            </article>
          )}
          {versions.length > 1 && (
            <details>
              <summary>比较版本</summary>
              {versions
                .filter((x) => x !== a && x.status !== '已撤回')
                .map((x) => (
                  <div className="wk-inline wk-plain" key={x.id}>
                    <b>
                      v{x.version} · {x.status}
                    </b>
                    <p>{x.content}</p>
                    {x.reason && <p>{x.reason}</p>}
                  </div>
                ))}
            </details>
          )}
          <h3>版本历史</h3>
          <div>
            {versions.map((v) => (
              <ArtifactRow key={v.id} a={v} />
            ))}
          </div>
        </div>
        <aside className="stack wk-facts">
          <h3>本版验收条件</h3>
          <p>{a.criteria}</p>
          <Evidence a={a} />
          {a.accept && (
            <>
              <p className="subtle">
                协作验收和来源系统的业务验收分别记录。{q.external ? '来源系统为 ' + q.external + '。' : ''}
              </p>
              <h3>发布记录</h3>
              <div className="subtle">{q.secret ? '仅任务授权成员' : '工作空间内可见'}</div>
              {a.records.map((r, i) => (
                <div key={i} className="subtle">
                  {r.time} · {r.text}
                </div>
              ))}
              {canPublish && <Btn onClick={toggle}>{revoke ? '撤回发布' : '重新发布'}</Btn>}
            </>
          )}
        </aside>
      </div>
      {modal && (
        <Dialog
          title="分享成果至公共讨论"
          onClose={() => open(false)}
          footer={
            <Btn variant="primary" disabled={!to} onClick={deliver}>
              确认分享
            </Btn>
          }
        >
          <div className="stack">
            <Field label="接收 Team">
              <select value={to} onChange={(e) => pick(e.target.value)}>
                <option value="">请选择 Team</option>
                {options.map((r) => (
                  <option key={r.id} value={r.id}>
                    {r.name}
                  </option>
                ))}
              </select>
            </Field>
            <div className="notice">
              仅分享「{a.title}」v{a.version} 的引用。不会分享原讨论或成员私有文件。
            </div>
          </div>
        </Dialog>
      )}
    </Page>
  )
}
const panelTabs = [
  ['graph', '任务图'],
  ['overview', '概览'],
  ['people', '成员'],
  ['context', '上下文'],
  ['files', '文件与成果'],
  ['activity', '动态'],
].map(([value, label]) => ({ value, label }))

export function TaskPanel({ task: q, close, quote }) {
  const { user, t, admin, viewer } = useApp()
  const [tab, select] = useState(q.viewTab || 'graph'),
    [wide, expand] = useState(false),
    [note, open] = useState(''),
    [selected, pick] = useState(q.viewArtifact || '')
  const body = useRef()
  const change = (v) => {
    q.viewTab = v
    if (v === 'verify') {
      pick('')
      q.viewArtifact = ''
    }
    select(v)
    if (body.current) body.current.scrollTop = 0
  }
  useEffect(() => {
    const listener = (e) => change(e.detail || 'graph')
    window.addEventListener('task-pane', listener)
    return () => window.removeEventListener('task-pane', listener)
  }, [q.id])
  const readonly = viewer || q.archived,
    done = terminal(q),
    belongs = admin || q.owner === user.id || actorIds(t, q).includes(user.id)
  const adminTask = (q.owner === user.id || admin) && !readonly
  const canEdit = !readonly && belongs && !done && !q.pendingTask
  const reviewing = (q.attentionUser || q.owner) === user.id && !readonly
  const parent = t.tasks.find((x) => x.id === q.parentId && canSeeTask(x))
  const a = currentArtifact(t, q)
  const artifact = t.artifacts.find((x) => x.id === selected && x.taskId === q.id) || a
  const files = tab === 'verify' || tab === 'files'
  const mutate = (label, fn) =>
    commit(() => {
      fn()
      event(q, label)
    }, label)
  const proposal = q.changeProposal
  const applyChange = () =>
    mutate('确认调整任务范围', () => {
      const n = {
        id: uid(),
        title: proposal.text,
        criteria: proposal.text,
        assignee: q.nodes.find((x) => x.assignee === 'dev')?.assignee || coordinator(t, q),
        deps: [],
        done: false,
        added: true,
      }
      if (q.remoteId) {
        if (n.assignee === q.executor && isRoom(t, q.executor)) n.assignee = q.owner
        queueTask(q, 'extend', { node: n, criteria: q.criteria + '；' + n.title })
        return
      }
      q.priorPlans = [...(q.priorPlans || []), { time: now(), nodes: structuredClone(q.nodes) }]
      const last = q.nodes.at(-1)
      if (last && !last.childId) {
        last.deps = [...last.deps, n.id]
        last.done = false
        last.output = ''
        last.recheck = true
        q.nodes.splice(-1, 0, n)
      } else q.nodes.push(n)
      q.criteria += '；' + n.title
      if (a && verifyStates.includes(a.status)) {
        a.status = '已失效'
        updatePackage(t, a)
      }
      if (['待复核', '待验收', '执行中'].includes(q.status)) launch(t, q)
      announce(t, q, '已补充「' + n.title + '」，保留已有工作并复验相关交付。')
      q.changeProposal = null
    })
  const pause = () =>
    q.remoteId
      ? taskAction(q, 'pause')
      : mutate('暂停后续工作', () => {
          q.paused = { status: q.status, issue: q.issue, waitReason: q.waitReason }
          setStatus(q, '已暂停')
          announce(t, q, '已暂停新工作，已发出的操作仍需核对。')
          change('graph')
        })
  return (
    <aside className={'chat-inspector wk-sidebar' + (wide ? ' wk-expanded' : '')} aria-label="任务信息">
      <div className="wk-top">
        <div className="between">
          <div className="row">
            <strong>任务详情</strong>
            <Status value={q.planPending ? '待确认计划' : q.status === '待开始' ? '讨论中' : q.status} />
          </div>
          <div className="row">
            {tab === 'manage' && (
              <button className="link" onClick={() => change('graph')}>
                返回任务图
              </button>
            )}
            <IconBtn
              label={wide ? '收起' : '展开'}
              icon={wide ? Minimize2 : Maximize2}
              onClick={() => expand(!wide)}
            />
            <IconBtn label="关闭任务详情" icon={X} onClick={close} />
          </div>
        </div>
        {parent && (
          <button className="link row" onClick={() => openTeamTask(parent)}>
            <ArrowLeft size={14} />
            返回父任务 · {parent.title}
          </button>
        )}
        <Tabs items={panelTabs} value={files ? 'files' : tab} onChange={change} />
      </div>
      <div className="wk-scroll stack" ref={body}>
        <SyncState q={q} />
        {tab === 'graph' && (
          <>
            {proposal && (
              <div className="wk-inline stack">
                <h3>变更建议</h3>
                <p>{proposal.text}</p>
                <p className="subtle">补充工作项并复验关联交付。其余有效记录保留，额外耗时仍需核对。</p>
                {adminTask && (
                  <div className="row wrap">
                    <Btn
                      size="sm"
                      variant="primary"
                      onClick={applyChange}
                      disabled={q.remoteId && (q.pendingTask || !['待开始', '执行中'].includes(q.status))}
                    >
                      本次加入
                    </Btn>
                    <Btn
                      size="sm"
                      onClick={() =>
                        openModal('task', {
                          title: proposal.text,
                          executor: q.executor,
                          ref: q.title,
                          source: '相关任务',
                          onCreated: () => {
                            q.changeProposal = null
                          },
                        })
                      }
                    >
                      另建任务
                    </Btn>
                    <Btn size="sm" onClick={() => mutate('保留原计划', () => (q.changeProposal = null))}>
                      暂不调整
                    </Btn>
                  </div>
                )}
              </div>
            )}
            <Action q={q} tab={tab} change={change} readOnly={readonly || (!belongs && !reviewing)} />
            {q.delegation && (
              <div className="notice stack">
                <strong>
                  {q.delegation.name} · {q.delegation.status}
                </strong>
                <p>{q.delegation.result || q.delegation.summary}</p>
                {admin && <Btn onClick={() => go('services', q.id)}>查看委托</Btn>}
              </div>
            )}
            <Graph
              q={q}
              vertical
              expanded={wide}
              edit={canEdit && !verifyStates.includes(q.status) && q.status !== '待审批'}
              quote={quote}
            />
            <h3>验收条件</h3>
            <p>{q.criteria}</p>
          </>
        )}
        {tab === 'overview' && (
          <>
            <h2>{q.title}</h2>
            <DataList
              items={[
                ['任务编号', q.id],
                ['执行方', person(t, q.executor).name],
                ['负责人', person(t, q.owner).name],
                ['来源', q.source],
                ['协作模式', q.strategy],
                ['任务进度', q.nodes.filter((n) => n.done).length + ' / ' + q.nodes.length + ' 项'],
                [
                  '下一步',
                  issueFor(q) ||
                    readySteps(q)
                      .map((n) => n.title)
                      .join('、'),
                ],
                ['工作范围', q.scope],
                ['验收条件', q.criteria],
                ['截止日期', q.due || '未设置'],
                ['关联对象', q.ref],
                ['可见范围', q.secret ? '指定成员' : '已授权成员'],
              ]}
            />
            {q.pilot && (
              <div className="notice">
                <b>
                  {q.pilot.permanent ? '已采用的改进' : '试用中的提醒'} · v{q.pilot.version}
                </b>
                <p>{q.pilot.text}</p>
                <Btn size="sm" onClick={() => go('evolution')}>
                  查看试用
                </Btn>
              </div>
            )}
            {q.routineId && <Btn onClick={() => go('routine', q.routineId)}>查看自动化来源</Btn>}
            {a && <Btn onClick={() => change('verify')}>查看本次提交</Btn>}
          </>
        )}
        {tab === 'people' && <People q={q} edit={canEdit} />}
        {tab === 'activity' && <Timeline q={q} />}
        {tab === 'context' && (
          <ContextPanel q={q} edit={canEdit} quote={quote} add={() => open('补充资料')} />
        )}
        {files && (
          <>
            <div className="between">
              <h3>本次提交</h3>
              {a && (
                <span className="subtle">
                  {q.delivery?.artifactVersionIds.length || a.items?.length || 1} 项 · {a.status}
                </span>
              )}
            </div>
            {a ? (
              <>
                <div className="wk-items">
                  {t.artifacts
                    .filter((x) => x.taskId === q.id)
                    .map((x) => (
                      <button
                        key={x.id}
                        className={'row ' + (artifact === x ? 'is-active' : '')}
                        onClick={() => {
                          q.viewArtifact = x.id
                          pick(x.id)
                        }}
                      >
                        <FileText size={16} />
                        <span className="grow truncate">{x.title}</span>v{x.version}
                        <small>{a.kept?.includes(x.id) ? '沿用' : x.status}</small>
                      </button>
                    ))}
                </div>
                {artifact.status === '已撤回' ? (
                  <p className="notice">当前版本已撤回，保留验收记录。</p>
                ) : (
                  <>
                    <Verify
                      key={artifact.id}
                      q={q}
                      a={artifact}
                      edit={reviewing && artifact === a}
                      quote={quote}
                      inline
                      onChange={change}
                    />
                    {artifact !== a && <Btn onClick={() => change('verify')}>回到最新提交</Btn>}
                    <button className="link" onClick={() => go('artifact', artifact.id)}>
                      查看版本记录与分享
                    </button>
                  </>
                )}
              </>
            ) : (
              <p className="subtle">目前还没有正式提交。工作中的文件可以保存在下方。</p>
            )}
            <h3>工作文件</h3>
            <FilePanel taskId={q.id} />
          </>
        )}
        {tab === 'manage' && (
          <>
            {q.improvementFeedback && !q.secret && (
              <div className="notice">
                <strong>来自任务会话的建议</strong>
                <p>{q.improvementFeedback.text}</p>
                <Btn onClick={() => go('evolution', 'trial', q.id)}>预览试用方案</Btn>
              </div>
            )}
            <h3>运行与权限</h3>
            <DataList
              items={[
                ['执行环境', q.remoteId ? '本机 Teams 服务' : q.env + ' · 模拟'],
                ['额度', q.spent + ' / ' + q.budget + ' 点'],
                ['操作范围', q.scope],
                [
                  '授权记录',
                  q.approved
                    ? t.grants.find((g) => g.id === q.grantId)?.until || '已批准'
                    : q.request || '沿用已有权限',
                ],
                ['编排调整', q.adjust || '用户确认'],
                ['流程版本', q.policy ? q.policy.name + ' · v' + q.policy.version : '按目标生成'],
              ]}
            />
            {canEdit && (
              <>
                <div className="row wrap">
                  {(!q.remoteId || ['待开始', '执行中'].includes(q.status)) && (
                    <Btn onClick={() => openModal('task', { editId: q.id })}>调整任务</Btn>
                  )}
                  {(!q.remoteId || !['待验收', '待审批'].includes(q.status)) && (
                    <Btn onClick={() => open('交接任务')}>交接任务</Btn>
                  )}
                  {q.status === '执行中' && (
                    <Btn icon={Pause} onClick={pause}>
                      暂停
                    </Btn>
                  )}
                  {q.status === '执行中' && !q.remoteId && (
                    <Btn onClick={() => open('等待事件')}>等待事件</Btn>
                  )}
                  {admin && !q.secret && exec(q) && (
                    <Btn onClick={() => go('services', q.id)}>委托专项检查</Btn>
                  )}
                  {adminTask && (
                    <Btn
                      variant="ghost"
                      onClick={() =>
                        ask(
                          '确认结束任务？',
                          '将停止后续派工，核对在途操作。已受理的独立任务及交付记录保留。',
                          () =>
                            q.remoteId
                              ? taskAction(q, 'cancel', { reason: '用户取消任务' })
                              : mutate('停止本次任务', () => {
                                  setStatus(q, '已取消')
                                  if (a && verifyStates.includes(a.status)) {
                                    a.status = '已取消'
                                    updatePackage(t, a)
                                  }
                                  change('graph')
                                }),
                          '确认结束',
                          true,
                        )
                      }
                    >
                      {q.status === '待开始' ? '结束讨论' : '取消任务'}
                    </Btn>
                  )}
                </div>
              </>
            )}
            {done && !viewer && !(q.remoteId && q.archived) && (
              <Btn
                icon={Archive}
                onClick={() =>
                  q.remoteId
                    ? taskAction(q, 'archive')
                    : mutate('切换归档状态', () => (q.archived = !q.archived))
                }
              >
                {q.archived ? '恢复任务' : '归档任务'}
              </Btn>
            )}
            <Btn onClick={() => go('task', q.id)}>查看完整运行记录</Btn>
            <Btn onClick={() => go('evolution')}>查看持续改进</Btn>
          </>
        )}
      </div>
      {note && <Notes q={q} mode={note} close={() => open('')} />}
    </aside>
  )
}

function ContextPanel({ q, edit, quote, add }) {
  const { t } = useApp()
  const [pick, set] = useState('')
  const choices = t.assets.filter((a) => usableTaskSource(a) && !q.sources?.some((s) => s.id === a.id))
  const { user } = useApp()
  const room = t.rooms.find(
    (r) => r.id === q.executor && (r.owner === user.id || r.members.includes(user.id)),
  )
  const memory =
    q.resourceMode === '仅使用我指定的资料'
      ? []
      : (room?.memories || []).filter((m) => !m.expiry || m.expiry >= today())
  return (
    <>
      <div className="between">
        <h3>任务依据</h3>
        {edit && (
          <Btn size="sm" icon={Plus} onClick={add}>
            补充资料
          </Btn>
        )}
      </div>
      <p className="subtle">{q.resourceMode || '按需选择已授权资料'} · 直接引用的资料保留原版本。</p>
      {q.context && <div className="wk-inline wk-plain">{q.context}</div>}
      {q.ref && <p>{q.ref}</p>}
      {!q.context && !q.ref && !q.sources?.length && (
        <p className="notice">尚未引用资料。可从已授权资源选择，或补充说明。</p>
      )}
      {(q.sources || []).map((s) => {
        const data = sourceSnapshot(t, s)
        return (
          <article key={s.id} className="stack wk-inline">
            <b>
              {data ? s.title : '受限或过期资料'} · v{s.version}
            </b>
            {data && <p className="subtle">{s.why}</p>}
            {data ? (
              <>
                <p>{data.content}</p>
                <button className="link" onClick={() => quote?.('「' + s.title + ' · v' + s.version + '」')}>
                  引用到聊天
                </button>
              </>
            ) : (
              <p className="subtle">版本或访问权限已改变，需要重新核对。</p>
            )}
            {edit && (
              <button
                className="link"
                onClick={() =>
                  commit(() => {
                    q.sources = q.sources.filter((x) => x.id !== s.id)
                    event(q, '移除任务引用 · ' + s.title)
                  }, '更新任务依据')
                }
              >
                移除本次引用
              </button>
            )}
          </article>
        )
      })}
      {memory.length > 0 && (
        <details className="wk-inline">
          <summary>本团队可用经验 · {memory.length}</summary>
          {memory.map((m) => (
            <p key={m.id}>
              {m.text}{' '}
              <small>
                {m.scope} · {m.expiry || '长期有效'}
              </small>
            </p>
          ))}
        </details>
      )}
      {edit && choices.length > 0 && (
        <div className="stack">
          <Field label="从资源中选择">
            <select value={pick} onChange={(e) => set(e.target.value)}>
              <option value="">请选择资料</option>
              {choices.map((a) => (
                <option key={a.id} value={a.id}>
                  {a.title} · v{a.version}
                </option>
              ))}
            </select>
          </Field>
          <Btn
            disabled={!pick}
            onClick={() => {
              const a = choices.find((x) => x.id === pick)
              if (!a) return
              commit(() => {
                ;(q.sources ??= []).push({
                  id: a.id,
                  title: a.title,
                  version: a.version,
                  why: '手动加入本次任务',
                })
                event(q, '添加依据 · ' + a.title + ' v' + a.version)
              }, '补充任务依据')
              set('')
            }}
          >
            加入上下文
          </Btn>
        </div>
      )}
    </>
  )
}
