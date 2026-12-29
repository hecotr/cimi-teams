import React, { useState } from 'react'
import {
  Plus,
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
import { Page, Field, Search, Btn, IconBtn, Dialog, Avatar, Status, Empty, Tabs } from './ui.jsx'
import {
  active,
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
                ['未决事项', q.issue || '无'],
              ]}
            />
            <Field label="接手人">
              <select value={owner} onChange={(e) => select(e.target.value)}>
                {t.members
                  .filter(
                    (m) => m.role !== 'viewer' && (!q.secret || m.id === q.owner || q.allowed.includes(m.id)),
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
  const resource = q.resource || q.ref || q.title
  function decide(choice) {
    if (choice !== '批准' && !text.trim()) return show('请写明原因，让执行者知道如何调整。')
    const run = () => {
      commit(() => {
        if (choice === '批准') {
          q.approved = true
          ;(t.grants ??= []).unshift({
            id: uid(),
            subject: q.executor,
            resource,
            scope: q.auth + ' · ' + (q.auth === 'A1' ? '只读' : '任务授权'),
            taskId: q.id,
            status: '已授权',
            until: '限本次任务',
          })
          launch(t, q)
        } else {
          q.approved = false
          q.denied = true
          setStatus(q, '已阻塞', choice + '授权 · ' + text)
        }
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
          '」内执行本次请求。模拟操作不会产生外部变更。',
        run,
        '确认批准',
      )
    else run()
  }
  return (
    <Dialog
      title="审批执行授权"
      onClose={close}
      footer={
        <>
          <Btn variant="ghost" onClick={() => decide('要求修改')}>
            要求修改
          </Btn>
          <Btn onClick={() => decide('拒绝')}>拒绝</Btn>
          <Btn variant="primary" onClick={() => decide('批准')}>
            批准本次操作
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
            ['生效范围', '仅本次任务，截止 ' + q.due],
            ['依据', q.criteria],
            ['上限', q.budget + ' 点 · ' + q.env],
          ]}
        />
        <div className="notice">
          批准后继续执行，可在权限管理中撤销后续授权。拒绝或要求修改将阻止本次操作。
        </div>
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
    </Dialog>
  )
}
function Action({ q, tab, change, readOnly }) {
  const { t, user, admin } = useApp(),
    [approval, show] = useState(false)
  const a = currentArtifact(t, q),
    next = readySteps(q)
  const done = terminal(q),
    decision = q.status === '待审批' || verifyStates.includes(q.status)
  const restricted = q.owner !== user.id && decision
  const edit = () => openModal('task', { editId: q.id })
  const update = (fn, label) =>
    commit(() => {
      fn()
      event(q, label)
    }, label)
  const resume = () => update(() => launch(t, q), '恢复执行')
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
  const detail = tab === 'verify'
  if (verifyStates.includes(q.status) && detail) return null
  const primary = (label, fn, icon) => (
    <Btn variant="primary" icon={icon} onClick={fn}>
      {label}
    </Btn>
  )
  return (
    <div className={'wk-action ' + (done ? 'is-done' : '')}>
      <div className="grow stack">
        <strong>{reason(q)}</strong>
        <p>
          {q.status === '执行中'
            ? next.length
              ? '处理' + next.map((n) => '「' + n.title + '」').join('、')
              : '分工已完成，等待提交成果。'
            : issueFor(q)}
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
        {restricted && <span className="subtle">需由{person(t, q.owner).name}处理</span>}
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
          {q.status === '待开始' && primary('启动', resume, Play)}
          {q.status === '等待中' &&
            q.waitReason === '专项委托' &&
            admin &&
            primary('查看专项委托', () => go('services', q.id))}
          {q.status === '等待中' && q.waitReason !== '专项委托' && (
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
          {done && a && <Btn onClick={() => go('artifact', a.id)}>查看成果</Btn>}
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
  const canModify = !readOnly && !done && (q.owner === user.id || admin || actorIds(t, q).includes(user.id))
  const edit = canModify && exec(q)
  const origin = t.sessions.find((s) => s.id === q.sessionId && allowedSession(t, s))
  const pause = () =>
    ask(
      '暂停执行？',
      '将停止安排新步骤。已完成 ' + q.nodes.filter((n) => n.done).length + ' 项，在途的外部操作仍可能完成。',
      () =>
        commit(() => {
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
        commit(() => {
          setStatus(q, '已取消')
          if (a && verifyStates.includes(a.status)) a.status = '已取消'
          if (q.delegation?.status === '执行中') q.delegation.status = '已取消'
          event(q, '取消任务，保留已有记录')
        }, '取消协作任务'),
      '确认取消',
      true,
    )
  const back = () => go('tasks')
  const guarded = !canModify && !done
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
              {q.status !== '草稿' && (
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
          {done && !viewer && (
            <Btn
              icon={Archive}
              onClick={() =>
                commit(() => {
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
                  ['环境', q.env + ' · 模拟'],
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
                      {q.status === '执行中' && <Btn onClick={() => open('等待事件')}>等待事件</Btn>}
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
            <Verify q={q} a={a} edit={canModify && q.owner === user.id} />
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
        验证证据 <span className="subtle">模拟结果</span>
      </h3>
      {a.evidence.length ? (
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
function Verify({ q, a, edit }) {
  const { t, user } = useApp()
  const [method, choose] = useState('交付清单'),
    [outcome, result] = useState('通过'),
    [modal, open] = useState(''),
    [text, set] = useState(''),
    [error, show] = useState('')
  const pool = t.bots.filter(
    (b) => active(b) && b.id !== a.author && b.id !== q.executor && !q.nodes.some((n) => n.assignee === b.id),
  )
  pool.sort((b, c) => Number(c.id === 'qa') - Number(b.id === 'qa'))
  const ruleOnly = !pool.length && !q.secret && q.auth < 'A3'
  const [reviewer, pick] = useState(pool[0]?.id || (ruleOnly ? 'rule' : ''))
  const reviewStep = ruleOnly ? '规则复核' : '独立复核'
  const valid = a.evidence.length > 0 && a.evidence.every((e) => e.ok)
  const eligible = edit && a.status === '待复核' && q.status === '待复核'
  const canAccept = edit && q.status === '待验收' && a.status === '待验收' && a.review && valid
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
    if (modal === '驳回返工' && !text.trim()) return show('请填写具体问题与返工要求。')
    if (modal === reviewStep && (!reviewer || !valid)) return show('必须选择独立复核者且全部检查通过。')
    if (modal === '附加证据' && !text.trim()) return show('请填写证据内容与来源。')
    if (modal === '验收并发布' && !canAccept) return show('请先核对本次验证与独立复核。')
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
          a.shared = q.secret ? '授权成员' : '工作空间内'
          a.records.unshift({ time: now(), text: '完成验收并发布到' + a.shared })
          setStatus(q, '已完成')
          event(q, '验收通过并发布 ' + version + ' · 业务验收保持独立')
        }
      },
      modal + ' · ' + a.version,
    )
    open('')
    if (modal === '驳回返工') go('task', q.id)
    if (modal === '验收并发布') go('artifact', a.id)
  }
  return (
    <div className="wk-split">
      <div className="stack wk-left">
        <div className="between wrap">
          <h3>交付候选 · v{a.version}</h3>
          <Btn size="sm" onClick={() => go('artifact', a.id)} icon={BookOpen}>
            查看版本
          </Btn>
        </div>
        <article className="wk-paper panel">
          <div className="row subtle">
            <FileText size={18} />
            {a.type} · {person(t, a.author).name} · 模拟交付
          </div>
          <h2>{a.title}</h2>
          <div className="wk-plain">{a.content}</div>
        </article>
      </div>
      <div className="stack wk-facts">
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
          <Btn variant="primary" icon={CircleCheck} onClick={() => begin('验收并发布')}>
            验收并发布
          </Btn>
        )}
        {(eligible || canAccept) && <Btn onClick={() => begin('驳回返工')}>驳回返工</Btn>}
        {verifyStates.includes(q.status) && !edit && (
          <p className="subtle">由 {person(t, q.owner).name} 处理。当前身份可查看本次证据。</p>
        )}
        {q.status === '已完成' && (
          <Btn variant="primary" onClick={() => go('artifact', a.id)}>
            查看已验收成果
          </Btn>
        )}
      </div>
      {modal && (
        <Dialog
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
            {modal === '验收并发布' && (
              <div className="notice">
                将按「{q.criteria}」验收本版本并发布到{q.secret ? '任务授权范围' : '工作空间内'}
                。此次确认不会改变业务系统的验收状态。
              </div>
            )}
            {modal === '驳回返工' && (
              <div className="notice">保留本版证据和意见，重新打开最后一个交付节点。下次提交生成新版本。</div>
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
        </Dialog>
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
  const { t, id } = useApp(),
    [query, search] = useState(''),
    [tab, set] = useState(id === 'latest' ? '最新版本' : '全部版本'),
    [type, pick] = useState('')
  const list =
    tab === '最新版本'
      ? latestArtifacts(t)
      : t.artifacts.filter((a) => canSeeTask(t.tasks.find((q) => q.id === a.taskId)))
  const items = list.filter(
    (a) =>
      (['最新版本', '全部版本'].includes(tab) || a.status === tab) &&
      (!type || a.type === type) &&
      [a.title, person(t, a.author).name, a.type].join(' ').toLowerCase().includes(query.toLowerCase()),
  )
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
        <div className="row wk-selects">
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
            items.map((a) => <ArtifactRow key={a.id} a={a} />)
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
  const versions = t.artifacts.filter((x) => x.taskId === q.id)
  const accepted = a.accept && a.status === '已验收'
  const canPublish = !viewer && (user.id === q.owner || admin)
  const revoke = a.status === '已验收'
  const related = !viewer && a.id === versions[0]?.id && verifyStates.includes(q.status)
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
          {accepted && (
            <Btn icon={Download} onClick={() => download(a)}>
              下载
            </Btn>
          )}
          {accepted && canPublish && !q.secret && options.length > 0 && (
            <Btn icon={Share2} onClick={() => open(true)}>
              分享
            </Btn>
          )}
          {related && (
            <Btn variant="primary" onClick={() => go('task', q.id, 'verify')}>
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
              v{a.version} · {a.type} · {person(t, a.author).name} · {a.updated} · 模拟成果
            </span>
          </div>
          <button className="link row" onClick={() => go('task', q.id)}>
            来源任务 · {q.title}
            <ArrowUpRight size={16} />
          </button>
          {a.status === '已撤回' ? (
            <Empty title="该版本已撤回" description="验收记录保留，暂停分享与下载。" />
          ) : (
            <article className="panel wk-paper wk-plain">{a.content}</article>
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
