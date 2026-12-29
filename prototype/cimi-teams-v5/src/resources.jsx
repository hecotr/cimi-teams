import React, { useState } from 'react'
import {
  AlarmClock,
  AudioLines,
  Workflow,
  Activity,
  CalendarClock,
  ChevronRight,
  Clock3,
  Pause,
  Play,
  Plus,
  History,
  Archive,
  Trash2,
  Pencil,
  RotateCcw,
  Check,
  ArrowUpRight,
  FlaskConical,
  Repeat2,
  ClockArrowUp,
  FileCheck2,
} from 'lucide-react'
import {
  appendMessage,
  taskChatId,
  makeSession,
  openTeamTask,
  useApp,
  commit,
  uid,
  now,
  go,
  openModal,
  ask,
  toast,
  person,
  canSeeTask,
} from './store.js'
import { TaskTabs, Btn, IconBtn, Status, Page, Tabs, Dialog, Empty, Search, Field } from './ui.jsx'
import { createTask } from './work.jsx'
import { routineDefaults, examples, schedule, triggers, inferSchedule } from './resourceData.js'
import {
  Text,
  Pick,
  Fold,
  Owner,
  ErrorText,
  Meta,
  Back,
  useDraft,
  useGuard,
  searchable,
  validNumber,
} from './resourceCommon.jsx'
import { Assets } from './resourceAssets.jsx'
import { Lab, Policies } from './resourceLab.jsx'
import './resources.css'

export { resourceSeed } from './resourceData.js'
export { FilePanel } from './resourceAssets.jsx'

const triggerIcons = {
  定时: CalendarClock,
  事件: AudioLines,
  依赖: Workflow,
  条件: Clock3,
  指标: Activity,
  手动: Play,
}
const ruleText = (r) =>
  r.trigger === '定时'
    ? r.period +
      ' ' +
      r.time +
      ' · ' +
      r.zone
        .replace('Asia/Shanghai', '上海')
        .replace('America/New_York', '纽约')
        .replace('Europe/London', '伦敦')
    : r.condition
const runState = (t, run) =>
  run.taskId ? t.tasks.find((task) => task.id === run.taskId)?.status || '未找到任务' : run.status
const openRun = (t, run) =>
  !['已完成', '已提醒', '已记录', '已取消', '已跳过', '失败', '已去重', '未找到任务'].includes(
    runState(t, run),
  )
const executors = (t, member) =>
  [
    ...t.rooms.filter((r) => r.members.includes(member) || r.owner === member),
    ...t.bots.filter((b) => b.scope !== 'private' || b.createdBy === member),
  ].filter((p) => p.status === '已启用')

export function RoutineForm({ data = {}, close }) {
  const { t, user, admin, viewer } = useApp()
  const existing = t.routines.find((r) => r.id === data.id)
  const options = executors(t, existing?.owner || user.id)
  const [d, patch] = useDraft(
    existing || {
      ...routineDefaults,
      ...inferSchedule(data.title),
      owner: user.id,
      executor: options.find((o) => o.id === data.executor)?.id || options[0]?.id || '',
      title: data.title || '',
      goal: data.goal || data.title || '',
    },
  )
  const [error, setError] = useState(''),
    [preview, show] = useState(false)
  const guard = useGuard(t, admin, viewer)
  const canEdit = guard.write && (!existing || admin || existing.owner === user.id)
  const check = () => {
    if (!d.title.trim() || !d.goal.trim()) return '请填写自动化名称和交付目标。'
    if (t.routines.some((r) => r.title === d.title.trim() && r.id !== d.id && r.status !== '已归档'))
      return '已有同名的自动化，请修改名称。'
    if (!options.some((o) => o.id === d.executor)) return '请先添加一位可用的 Bot 或小队。'
    if (d.trigger === '定时' ? !d.time : d.trigger !== '手动' && !d.condition.trim())
      return '请说明何时触发自动化。'
    if (!validNumber(d.budget) || Number(d.budget) > t.budget)
      return '单次预算必须为正整数，且不可超过工作空间限额。'
    if (!validNumber(d.retry, 0, 5) || !validNumber(d.cooldown, 0, 1440))
      return '重试次数请填 0 到 5 的整数，冷却时间请填 0 到 1440 的整数。'
    if (
      d.action === '续办已有任务' &&
      !t.tasks.some(
        (q) =>
          q.id === d.continueId &&
          canSeeTask(q) &&
          q.executor === d.executor &&
          !q.archived &&
          !['已完成', '已取消'].includes(q.status),
      )
    )
      return '请选择执行者相同、尚未结束的任务。'
    if (!canEdit) return guard.reason || '该自动化仅允许创建者和管理员修改。'
    return ''
  }
  const submit = () => {
    const error = check()
    setError(error)
    if (error) return
    const record = {
      ...d,
      title: d.title.trim(),
      goal: d.goal.trim(),
      version: (existing?.version || 0) + 1,
      budget: +d.budget,
      retry: +d.retry,
      cooldown: +d.cooldown,
      id: d.id || uid(),
      updated: now(),
    }
    commit(
      (t) => {
        if (existing)
          Object.assign(
            t.routines.find((r) => r.id === record.id),
            record,
          )
        else t.routines.unshift(record)
      },
      (existing ? '更新' : '创建') + '自动化 · ' + record.title,
    )
    close()
    if (data.onCreated) data.onCreated(record)
    else go('routine', record.id)
  }
  const change = (fields) => {
    setError('')
    show(false)
    patch(fields)
  }
  const fields = { d, patch: change }
  return (
    <Dialog
      title={existing ? '编辑自动化' : '新建自动化'}
      onClose={close}
      width={620}
      footer={
        <>
          <Btn variant="ghost" onClick={close}>
            取消
          </Btn>
          <Btn
            icon={FlaskConical}
            onClick={() => {
              const e = check()
              setError(e)
              show(!e)
            }}
            disabled={!canEdit}
          >
            试运行
          </Btn>
          <Btn variant="primary" onClick={submit} disabled={!canEdit}>
            {existing ? '保存修改' : '创建并启用'}
          </Btn>
        </>
      }
    >
      <div className="stack">
        <Text {...fields} k="title" label="名称" placeholder="每周用户反馈简报" maxLength={60} />
        <div className="grid2">
          <Pick
            {...fields}
            k="executor"
            label="执行者"
            items={options.length ? options : [{ id: '', name: '暂时没有可用成员' }]}
          />
          <Pick
            {...fields}
            k="trigger"
            label="触发方式"
            items={triggers}
            patch={(f) => change({ ...f, condition: examples[f.trigger] })}
          />
        </div>
        {d.trigger === '定时' ? (
          <div className="rs-time">
            <Pick
              {...fields}
              k="period"
              label="频率"
              items={['每天', '工作日', ...'一二三四五六日'.split('').map((n) => '每周' + n)]}
            />
            <Text {...fields} k="time" type="time" label="时间" />
            <Pick
              {...fields}
              k="zone"
              label="时区"
              items={['Asia/Shanghai', 'America/New_York', 'Europe/London', 'UTC']}
            />
          </div>
        ) : (
          d.trigger !== '手动' && (
            <Text {...fields} k="condition" label="匹配条件" placeholder={examples[d.trigger]} />
          )
        )}
        <div className="row subtle">
          <ClockArrowUp size={15} />
          {d.trigger === '定时' ? '接下来两次运行 · ' + schedule(d) : '触发预览 · ' + schedule(d)}
        </div>
        <Text
          {...fields}
          k="goal"
          lines={3}
          label="交付目标"
          placeholder="说明要做的工作、交付内容和验收标准"
        />
        <Pick
          {...fields}
          k="action"
          label="触发后"
          items={['只记录', '只提醒我', '续办已有任务', '创建独立任务']}
        />
        {d.action === '续办已有任务' && (
          <Pick
            {...fields}
            k="continueId"
            label="继续哪项任务"
            items={[
              { id: '', name: '选择相同执行者的未结束任务' },
              ...t.tasks
                .filter(
                  (q) =>
                    canSeeTask(q) &&
                    q.executor === d.executor &&
                    !q.archived &&
                    !['已完成', '已取消'].includes(q.status),
                )
                .map((q) => ({ id: q.id, name: q.title })),
            ]}
          />
        )}
        <Text {...fields} k="ref" label="引用来源（可选）" placeholder="已授权的文件或工单" />
        <div className="grid2">
          <Pick
            {...fields}
            k="auth"
            label="授权上限"
            items={[
              { id: 'A0', name: 'A0 · 仅起草' },
              { id: 'A1', name: 'A1 · 已授权资料只读' },
              { id: 'A2', name: 'A2 · 隔离环境内操作' },
            ]}
          />
          <Text {...fields} k="budget" type="number" label="单次预算（点）" min="1" />
        </div>
        <Fold title="运行冲突、失败与通知">
          <div className="grid2">
            <Pick {...fields} k="overlap" label="任务重叠时" items={['跳过', '排队', '允许并行']} />
            <Pick
              {...fields}
              k="missed"
              label="错过定时触发"
              items={['仅补跑最近一次', '跳过', '全部补跑']}
            />
            <Text {...fields} k="retry" label="失败后重试次数" type="number" min="0" max="5" />
            <Text {...fields} k="cooldown" label="冷却时间（分钟）" type="number" min="0" max="1440" />
          </div>
          <Pick
            {...fields}
            k="notify"
            label="通知创建者"
            items={['仅异常与待决策', '每次结束', '仅预算异常']}
          />
          <p className="subtle">达到重试上限或超出预算时停止运行。相同事件编号只处理一次。</p>
        </Fold>
        {preview && (
          <div className="notice stack" ref={(el) => el?.scrollIntoView({ block: 'nearest' })}>
            <strong className="row">
              <Check size={16} />
              模拟试运行通过
            </strong>
            <Meta
              items={[
                ['触发', ruleText(d)],
                ['执行者', person(t, d.executor).name + ' · ' + d.auth],
                ['任务', d.goal],
                ['上限', d.budget + ' 点 · 重叠时' + d.overlap],
              ]}
            />
            <small>本次仅验证配置，不读取外部来源或创建任务。</small>
          </div>
        )}
        <ErrorText value={error || (!canEdit && guard.reason)} />
        <p className="subtle">仅本地模拟。保存后可手动触发，浏览器不会在后台定时运行。</p>
      </div>
    </Dialog>
  )
}

function Routines() {
  const { t, admin, viewer, user } = useApp()
  const { write, reason } = useGuard(t, admin, viewer)
  const [tab, select] = useState('全部')
  const [query, search] = useState('')
  const rows = searchable(
    t.routines.filter((r) => (tab === '全部' ? r.status !== '已归档' : r.status === tab)),
    query,
    'title',
    'goal',
    'condition',
    'trigger',
  )
  return (
    <Page
      title="自动化任务"
      desc="按时间或事件记录、提醒、继续工作或创建任务。当前为本地模拟。"
      actions={
        <Btn
          icon={Plus}
          variant="primary"
          disabled={!write}
          title={reason}
          onClick={() => openModal('routine')}
        >
          新建自动化
        </Btn>
      }
    >
      <TaskTabs />
      <div className="between wrap rs-tools">
        <Tabs items={['全部', '已启用', '已暂停', '已归档']} value={tab} onChange={select} />
        <Search value={query} onChange={search} placeholder="搜索自动化" />
      </div>
      <div className="rs-list">
        <div className="rs-row rs-head rs-routine">
          <span>自动化</span>
          <span>执行者</span>
          <span>最近运行</span>
          <span>状态</span>
          <span />
        </div>
        {rows.map((r) => {
          const Icon = triggerIcons[r.trigger] || AlarmClock,
            latest = r.runs[0]
          return (
            <button className="rs-row rs-routine" key={r.id} onClick={() => go('routine', r.id)}>
              <span className="row rs-title">
                <span className="rs-sigil">
                  <Icon size={19} />
                </span>
                <span className="grow">
                  <strong className="truncate">{r.title}</strong>
                  <span className="subtle truncate">{ruleText(r)}</span>
                </span>
              </span>
              <Owner t={t} id={r.executor} />
              <span className="rs-last">
                {latest ? (
                  <>
                    <span>{latest.time}</span>
                    <span className="subtle">{runState(t, latest)}</span>
                  </>
                ) : (
                  <span className="subtle">尚未运行</span>
                )}
              </span>
              <Status value={r.status} />
              <ChevronRight size={16} className="muted" />
            </button>
          )
        })}
        {!rows.length && (
          <Empty
            icon={CalendarClock}
            title={query ? '没有匹配的自动化' : '暂无' + (tab === '全部' ? '' : tab) + '自动化'}
          >
            {query && <Btn onClick={() => search('')}>清除搜索</Btn>}
          </Empty>
        )}
      </div>
    </Page>
  )
}

function Routine() {
  const { t, user, admin, viewer, id } = useApp()
  const r = t.routines.find((x) => x.id === id)
  const [detail, showDetail] = useState(''),
    [eventKey, setKey] = useState('sample-01'),
    [hint, setHint] = useState('')
  const { write, reason } = useGuard(t, admin, viewer)
  if (!r)
    return (
      <Page title="找不到这项自动化">
        <Back onClick={() => go('routines')}>返回列表</Back>
      </Page>
    )
  const allowed = write && (admin || r.owner === user.id),
    canRun = allowed && r.status === '已启用'
  const change = (status) => {
    const close = status !== '已启用'
    ask(
      status === '已归档' ? '归档这项自动化？' : close ? '暂停新的触发？' : '恢复自动化？',
      close
        ? '新事件将停止触发，已经创建的任务仍可单独处理。'
        : '后续可按原规则模拟触发，不会补跑暂停期间的事件。',
      () => {
        commit(
          (t) => {
            t.routines.find((x) => x.id === id).status = status
          },
          r.title + ' · ' + status,
        )
        setHint('')
      },
      status.replace('已', ''),
      status === '已归档',
    )
  }
  const start = (trigger, event = '', fail = false, queueId = '') => {
    if (!canRun) return
    if (trigger === '模拟事件' && !event.trim()) {
      setHint('请填写事件编号。')
      return
    }
    const duplicate =
      event &&
      r.runs.some(
        (run) =>
          run.id !== queueId && run.event === event && !['已跳过', '已去重', '失败'].includes(run.status),
      )
    const overlap = r.runs.some((run) => run.taskId && openRun(t, run))
    let status = '执行中',
      reason = ''
    if (duplicate) {
      status = '已去重'
      reason = '同一事件已处理，未重复创建任务。'
    } else if (fail) {
      status = '失败'
      reason = '模拟门禁失败，输入材料缺少必需的来源编号。修正后可重试。'
    } else if (
      !executors(t, r.owner).some((o) => o.id === r.executor) ||
      !t.members.some((m) => m.id === r.owner && m.role !== 'viewer')
    ) {
      status = '失败'
      reason = '执行身份或执行者当前不可用，请核对成员和授权。'
    } else if (+t.spent + +r.budget > +t.budget) {
      status = '失败'
      reason = '工作空间可用预算低于本次上限，请调整配置。'
    } else if ((!r.action || r.action === '创建独立任务') && overlap && r.overlap !== '允许并行') {
      if (queueId) {
        setHint('仍有任务执行中，完成后再继续。')
        return
      }
      status = r.overlap === '排队' ? '排队中' : '已跳过'
      reason = status === '排队中' ? '等待前一个任务结束后继续。' : '已有运行中的任务，已按重叠规则跳过。'
    }
    const run = {
      id: queueId || uid(),
      ruleVersion: r.version || 1,
      action: r.action || '创建独立任务',
      time: now(),
      trigger,
      status,
      actor: user.id,
      event,
      reason,
      cost: 0,
      executor: r.executor,
      auth: r.auth,
    }
    commit(
      (t) => {
        const item = t.routines.find((x) => x.id === id)
        if (status === '执行中') {
          if (r.action === '只记录') {
            run.status = '已记录'
            run.reason = '事件已记录，没有派工。'
          } else if (r.action === '只提醒我') {
            run.status = '已提醒'
            ;(t.alerts ??= []).unshift({ title: r.title, text: r.goal, user: r.owner, origin: r.id })
          } else if (r.action === '续办已有任务') {
            const q = t.tasks.find(
              (q) =>
                q.id === r.continueId &&
                canSeeTask(q) &&
                q.executor === r.executor &&
                !q.archived &&
                !['已完成', '已取消'].includes(q.status),
            )
            if (!q) {
              run.status = '失败'
              run.reason = '原任务已结束或不可访问，未创建替代任务。'
            } else {
              let s = t.sessions.find((x) => x.id === taskChatId(q))
              if (!s) {
                s = {
                  ...makeSession(q.executor, q.owner, q.title),
                  kind: 'task',
                  taskId: q.id,
                  id: taskChatId(q),
                }
                t.sessions.push(s)
              }
              appendMessage(
                s,
                person(t, q.executor).leader || q.executor,
                '自动化 · ' + r.title + '\\n' + r.goal,
              )
              run.taskId = q.id
              q.events.unshift({
                id: uid(),
                time: run.time,
                actor: user.id,
                text: '收到自动化补充 · ' + r.title,
              })
              run.reason = '补充已写入原会话。保留原计划、暂停状态及授权范围。'
            }
          } else {
            const task = createTask(t, {
              title: r.title + ' · ' + (event || run.time),
              executor: r.executor,
              owner: r.owner,
              source: '自动化',
              routineId: id,
              criteria: r.goal,
              context: r.goal,
              ref: r.ref,
              budget: +r.budget,
              auth: r.auth,
            })
            if (task) run.taskId = task.id
            else {
              run.status = '失败'
              run.reason = '任务未能创建，请检查预算与当前授权。'
            }
          }
        }
        item.runs = [run, ...item.runs.filter((x) => x.id !== run.id)]
      },
      trigger + ' · ' + r.title + ' · ' + run.status,
    )
    showDetail(run.id)
    setHint('')
  }
  const cancel = (run) =>
    ask(
      '取消本次运行？',
      '将停止本次运行的后续步骤。已生成的内容仍会保留，外部在途操作可能无法撤回。',
      () => {
        commit((t) => {
          const record = t.routines.find((x) => x.id === id).runs.find((x) => x.id === run.id)
          record.status = '已取消'
          record.reason = '创建者或管理员已取消本次运行。'
          const task = t.tasks.find((x) => x.id === run.taskId)
          if (task) {
            task.status = '已取消'
            task.issue = ''
            task.waitReason = ''
            task.updated = now()
            task.events?.unshift({ id: uid(), time: now(), actor: user.id, text: '自动化运行取消' })
          }
        }, '取消自动化运行 · ' + r.title)
      },
      '取消运行',
      true,
    )
  return (
    <Page
      title={r.title}
      desc={r.goal}
      actions={
        <div className="row wrap">
          <Back onClick={() => go('routines')}>自动化列表</Back>
          {allowed && r.status !== '已归档' && (
            <Btn icon={Pencil} onClick={() => openModal('routine', { id })}>
              编辑
            </Btn>
          )}
          {allowed && (
            <Btn icon={canRun ? Pause : Play} onClick={() => change(canRun ? '已暂停' : '已启用')}>
              {canRun ? '暂停' : '重新启用'}
            </Btn>
          )}
          {canRun && (
            <Btn icon={Play} variant="primary" onClick={() => start('手动运行')}>
              立即运行
            </Btn>
          )}
        </div>
      }
    >
      <div className="stack">
        <div className="rs-summary">
          <div className="stack">
            <div className="row">
              <Status value={r.status} />
              <strong>{ruleText(r)}</strong>
            </div>
            <p className="subtle">
              {r.status !== '已启用'
                ? '新的触发已停止'
                : r.trigger === '定时'
                  ? '下两次计划 · ' + schedule(r)
                  : '触发类型 · ' + r.trigger}{' '}
              · 模拟运行
            </p>
            <div className="row wrap">
              <Owner t={t} id={r.executor} />
              <span className="subtle">
                {r.auth} · 每次最多 {r.budget} 点
              </span>
            </div>
          </div>
          <Meta
            items={[
              ['执行方式', r.action || '创建独立任务'],
              ['创建者', person(t, r.owner).name],
              ['引用', r.ref || '无外部来源'],
              ['重叠时', r.overlap],
              ['异常时', '重试 ' + r.retry + ' 次 · 冷却 ' + r.cooldown + ' 分钟'],
              ['通知', r.notify],
            ]}
          />
        </div>
        {canRun && (
          <Fold title="模拟事件、重复触发与异常">
            <div className="row wrap">
              <input
                aria-label="事件编号"
                className="rs-event"
                value={eventKey}
                onChange={(e) => setKey(e.target.value)}
                placeholder="事件编号"
              />
              <Btn icon={Repeat2} onClick={() => start('模拟事件', eventKey.trim())}>
                触发事件
              </Btn>
              <Btn onClick={() => start('模拟异常', '', true)}>模拟门禁失败</Btn>
            </div>
            <p className="subtle">连续提交相同编号可检查事件去重。此处只模拟已满足触发条件的事件。</p>
          </Fold>
        )}
        {!allowed && <p className="subtle">{reason || '只有创建者与管理员可修改此自动化。'}</p>}
        <ErrorText value={hint} />
        <div className="between">
          <h3>运行历史</h3>
          <span className="subtle">共 {r.runs.length} 次</span>
        </div>
        <div className="rs-list">
          {r.runs.map((run) => {
            const task = t.tasks.find((x) => x.id === run.taskId),
              visible = !task || canSeeTask(task)
            const state = runState(t, run),
              open = detail === run.id
            return (
              <div key={run.id} className="rs-run">
                <button
                  className="rs-run-row"
                  aria-expanded={open}
                  onClick={() => showDetail(open ? '' : run.id)}
                >
                  <span className="row">
                    <ChevronRight size={16} className={open ? 'rs-turn' : ''} />
                    {run.trigger}
                  </span>
                  <span className="subtle">{run.time}</span>
                  <Status value={state} />
                </button>
                {open && (
                  <div className="rs-run-inner stack">
                    <Meta
                      items={[
                        ['触发者', run.actor === '系统' ? '系统' : person(t, run.actor).name],
                        ['执行者', person(t, run.executor || r.executor).name + ' · ' + (run.auth || r.auth)],
                        ...(run.event ? [['事件编号', run.event]] : []),
                        ['消耗', (task?.spent ?? run.cost) + ' 点 · 模拟'],
                      ]}
                    />
                    {run.reason && <p className="subtle">{run.reason}</p>}
                    <div className="row wrap">
                      {task && visible && (
                        <Btn icon={ArrowUpRight} onClick={() => openTeamTask(task)}>
                          查看任务
                        </Btn>
                      )}
                      {task &&
                        visible &&
                        t.artifacts
                          .filter((a) => a.taskId === task.id)
                          .map((a) => (
                            <Btn key={a.id} icon={FileCheck2} onClick={() => go('artifact', a.id)}>
                              成果 v{a.version}
                            </Btn>
                          ))}
                      {!visible && <span className="muted">无权查看关联任务</span>}
                      {canRun && state === '失败' && (
                        <Btn
                          icon={RotateCcw}
                          onClick={() =>
                            task && visible
                              ? openTeamTask(task, 'manage')
                              : start('失败重试', run.event || '')
                          }
                        >
                          重试
                        </Btn>
                      )}
                      {canRun && state === '排队中' && (
                        <Btn icon={Play} onClick={() => start('队列恢复', run.event, false, run.id)}>
                          继续排队任务
                        </Btn>
                      )}
                      {allowed && visible && run.action !== '续办已有任务' && openRun(t, run) && (
                        <Btn onClick={() => cancel(run)}>取消运行</Btn>
                      )}
                    </div>
                  </div>
                )}
              </div>
            )
          })}
          {!r.runs.length && (
            <Empty
              icon={History}
              title="暂无记录"
              description="启用后点击立即运行，或用事件编号测试触发规则。"
            />
          )}
        </div>
        {allowed && r.status !== '已归档' && (
          <div className="row">
            <Btn variant="ghost" size="sm" icon={Archive} onClick={() => change('已归档')}>
              归档自动化
            </Btn>
          </div>
        )}
      </div>
    </Page>
  )
}
export default function Resources() {
  const { page } = useApp()
  return page === 'routine' ? (
    <Routine />
  ) : page === 'routines' ? (
    <Routines />
  ) : page === 'assets' ? (
    <Assets />
  ) : page === 'policies' ? (
    <Policies />
  ) : (
    <Lab />
  )
}
