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
import { live, seeded } from './live/api.js'
import { previewRoutine } from './live/routines.js'
import { WorkflowPolicies } from './live/WorkflowPolicies.jsx'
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
  !['已完成', '已提醒', '已记录', '已取消', '已归档', '已跳过', '失败', '已去重', '未找到任务'].includes(
    runState(t, run),
  )
const executors = (t, member) =>
  [
    ...t.rooms.filter((r) => r.members.includes(member) || r.owner === member),
    ...t.bots.filter((b) => (!live || !b.memberOnly) && (b.scope !== 'private' || b.createdBy === member)),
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
  const generation = React.useRef(0)
  const guard = useGuard(t, admin, viewer)
  const canEdit = guard.write && (!existing || admin || existing.owner === user.id)
  const eligibleTask = (q) =>
    canSeeTask(q) && q.executor === d.executor && !q.archived && (!live || q.remoteId)
  const check = () => {
    if (!d.title.trim() || !d.goal.trim()) return '请填写自动化名称和交付目标。'
    if (t.routines.some((r) => r.title === d.title.trim() && r.id !== d.id && r.status !== '已归档'))
      return '已有同名的自动化，请修改名称。'
    if (!options.some((o) => o.id === d.executor)) return '请先添加一位可用的 Bot 或小队。'
    const room = live && t.rooms.find((r) => r.id === d.executor)
    if (room && !t.bots.some((b) => b.id === room.leader && b.status === '已启用' && room.members.includes(b.id)))
      return '请先在团队设置里选择已启用的 Leader Bot，或更换执行者。'
    if (d.trigger === '定时' ? !d.time : d.trigger !== '手动' && !d.condition.trim())
      return '请说明何时触发自动化。'
    if (
      live &&
      d.trigger === '指标' &&
      !/^.{1,100}?(>=|<=|>|<|=)\s*-?\d{1,14}(?:\.\d{1,8})?$/.test(d.condition.trim())
    )
      return '请填写指标名称、比较符号和阈值，例如“反馈数量 >= 20”。'
    if (live && d.trigger === '依赖' && !t.tasks.some((q) => eligibleTask(q) && q.remoteId === d.condition))
      return '请选择当前执行者的上游任务。'
    if (!validNumber(d.budget) || Number(d.budget) > t.budget)
      return '单次预算必须为正整数，且不可超过工作空间限额。'
    if (!validNumber(d.retry, 0, 5) || !validNumber(d.cooldown, 0, 1440))
      return '重试次数请填 0 到 5 的整数，冷却时间请填 0 到 1440 的整数。'
    if (
      d.action === '续办已有任务' &&
      !t.tasks.some(
        (q) => q.id === d.continueId && eligibleTask(q) && !['已完成', '已取消', '已暂停', '失败'].includes(q.status),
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
      version: (existing?.version || 0) + (live ? 0 : 1),
      budget: +d.budget,
      retry: +d.retry,
      cooldown: +d.cooldown,
      id: d.id || uid(),
      updated: now(),
      ...(live && { condition: d.condition.trim(), status: '草稿', pendingRoutine: { kind: 'save' } }),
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
    generation.current++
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
            onClick={async () => {
              const e = check()
              setError(e)
              if (e || !live) return show(!e)
              const request = ++generation.current
              show('pending')
              try {
                const result = await previewRoutine(t, {
                  ...d, title: d.title.trim(), goal: d.goal.trim(), condition: d.condition.trim(),
                  retry: +d.retry, cooldown: +d.cooldown, budget: +d.budget,
                })
                if (request === generation.current) show(result)
              } catch (error) {
                if (request !== generation.current) return
                show(false)
                setError(error.message)
              }
            }}
            disabled={!canEdit || preview === 'pending'}
          >
            试运行
          </Btn>
          <Btn variant="primary" onClick={submit} disabled={!canEdit}>
            {live ? '保存草稿' : existing ? '保存修改' : '创建并启用'}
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
            patch={(f) =>
              change({
                ...f,
                condition:
                  live && f.trigger === '依赖'
                    ? ''
                    : live && f.trigger === '指标'
                      ? '反馈数量 >= 20'
                      : examples[f.trigger],
              })
            }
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
        ) : live && d.trigger === '依赖' ? (
          <Pick
            {...fields}
            k="condition"
            label="上游任务"
            hint="收到完成事件后，核对上游任务的状态和版本。"
            items={[
              { id: '', name: '选择同一执行者的任务' },
              ...t.tasks.filter(eligibleTask).map((q) => ({ id: q.remoteId, name: q.title })),
            ]}
          />
        ) : (
          d.trigger !== '手动' && (
            <Text
              {...fields}
              k="condition"
              label="匹配条件"
              placeholder={examples[d.trigger]}
              hint={
                live
                  ? d.trigger === '指标'
                    ? '填写指标比较式，例如“反馈数量 >= 20”。'
                    : '授权来源提交的事件名或已满足条件须与此处完全一致。'
                  : ''
              }
            />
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
                .filter((q) => eligibleTask(q) && !['已完成', '已取消', '已暂停', '失败'].includes(q.status))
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
        {preview === 'pending' && <p role="status">正在核对规则和执行权限…</p>}
        {preview && preview !== 'pending' && (
          <div className="notice stack" ref={(el) => el?.scrollIntoView({ block: 'nearest' })}>
            <strong className="row">
              <Check size={16} />
              {live ? '配置预览' : '模拟试运行通过'}
            </strong>
            <Meta
              items={[
                ['触发', ruleText(d)],
                ['执行者', person(t, d.executor).name + ' · ' + d.auth],
                ['任务', d.goal],
                ['上限', d.budget + ' 点 · 重叠时' + d.overlap],
              ]}
            />
            {live && <small>服务已核对执行者与权限 · {preview.action}{preview.nextAt ? ' · 下次触发 ' + new Date(preview.nextAt).toLocaleString('zh-CN', { timeZone: d.zone }) + ' ' + d.zone : ''}</small>}
            <small>本次仅验证配置，不读取外部来源或创建任务。</small>
          </div>
        )}
        <ErrorText value={error || (!canEdit && guard.reason)} />
        <p className="subtle">
          {live
            ? '保存后为草稿。确认启用后才会接收事件或按计划运行，编辑后需要重新授权。'
            : '仅本地模拟。保存后可手动触发，浏览器不会在后台定时运行。'}
        </p>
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
      desc={
        live
          ? '按时间或事件记录、提醒、续办或创建任务。只有明确启用的规则才会运行。'
          : '按时间或事件记录、提醒、继续工作或创建任务。当前为本地模拟。'
      }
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
        <Tabs
          items={['全部', ...(live ? ['草稿'] : []), '已启用', '已暂停', '已归档']}
          value={tab}
          onChange={select}
        />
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
    [eventKey, setKey] = useState(live ? '' : 'sample-01'),
    [metric, setMetric] = useState(''),
    [hint, setHint] = useState('')
  const { write, reason } = useGuard(t, admin, viewer)
  if (!r)
    return (
      <Page title="找不到这项自动化">
        <Back onClick={() => go('routines')}>返回列表</Back>
      </Page>
    )
  const busy = live && !!r.pendingRoutine
  const upstream = live && r.trigger === '依赖' && t.tasks.find((q) => q.remoteId === r.condition)
  const allowed = write && (admin || r.owner === user.id) && !busy,
    canRun = allowed && r.status === '已启用'
  const request = (intent) => {
    setHint('')
    commit((team) => {
      const item = team.routines.find((x) => x.id === id)
      if (item.pendingRoutine) return
      delete item.syncError
      delete item.runNotice
      item.pendingRoutine = intent
    }, '自动化 · ' + r.title)
  }
  const change = (status) => {
    const close = status !== '已启用'
    ask(
      status === '已归档'
        ? '归档这项自动化？'
        : close
          ? '暂停新的触发？'
          : live
            ? '授权并启用自动化？'
            : '恢复自动化？',
      close
        ? '新事件将停止触发，已经创建的任务仍可单独处理。'
        : live
          ? '授权' +
            person(t, r.executor).name +
            '按当前规则' +
            r.action +
            '。定时规则在浏览器关闭后仍会运行，不补跑暂停期间的事件。'
          : '后续可按原规则模拟触发，不会补跑暂停期间的事件。',
      () => {
        if (live) return request({ kind: 'status', status })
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
    if (live) {
      if (trigger === '手动运行') return request({ kind: 'manual', eventId: uid() })
      if (trigger === '失败重试') return request({ kind: 'retry', runId: queueId })
      if (r.trigger === '依赖') {
        if (!upstream?.remoteVersion) return setHint('请刷新并检查上游任务。')
        return request({ kind: 'event', eventId: upstream.remoteId + '@' + upstream.remoteVersion })
      }
      if (!event.trim()) return setHint('请填写事件编号。')
      if (r.trigger === '指标') {
        if (metric === '' || !Number.isFinite(+metric)) return setHint('请填写本次指标值。')
        return request({
          kind: 'event',
          eventId: event,
          signal: r.condition.split(/[<>=]/)[0].trim(),
          value: +metric,
        })
      }
      return request({ kind: 'event', eventId: event, signal: r.condition })
    }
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
        if (live) return request({ kind: 'cancel', runId: run.id })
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
          {allowed && (!live || (r.remoteId && !['已归档', '未同步'].includes(r.status))) && (
            <Btn icon={canRun ? Pause : Play} onClick={() => change(canRun ? '已暂停' : '已启用')}>
              {canRun ? '暂停' : live && r.status === '草稿' ? '授权并启用' : '重新启用'}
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
              <strong>{upstream ? '上游任务 · ' + upstream.title : ruleText(r)}</strong>
            </div>
            <p className="subtle">
              {r.status === '未同步'
                ? '无法确认运行状态，请刷新运行记录。'
                : r.status !== '已启用'
                  ? '新的触发已停止'
                  : r.trigger === '定时'
                    ? '下两次计划 · ' + schedule(r)
                    : '触发类型 · ' + r.trigger}{' '}
              {live
                ? r.nextAt
                  ? ' · 下次触发 ' +
                    new Date(r.nextAt).toLocaleString('zh-CN', { timeZone: r.zone, timeZoneName: 'short' })
                  : ''
                : '· 模拟运行'}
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
        {live && busy && (
          <p className="subtle" role="status">
            正在同步自动化…
          </p>
        )}
        {live && !r.remoteId && !busy && <p className="subtle">此草稿仅保存在工作台，请先编辑并保存规则。</p>}
        {live && r.runNotice && (
          <p className="subtle" role="status">
            {r.runNotice}
          </p>
        )}
        {canRun && (!live || !['定时', '手动'].includes(r.trigger)) && (
          <Fold title={live ? '提交触发事件' : '模拟事件、重复触发与异常'} open={live || undefined}>
            <div className="row wrap">
              {live && r.trigger === '依赖' ? (
                <span className="subtle">
                  {upstream?.title || '上游任务不可用'} · v{upstream?.remoteVersion || '—'}
                </span>
              ) : (
                <input
                  aria-label="事件编号"
                  className="rs-event"
                  value={eventKey}
                  onChange={(e) => setKey(e.target.value)}
                  placeholder="事件编号"
                />
              )}
              {live && r.trigger === '指标' && (
                <input
                  type="number"
                  aria-label="本次指标值"
                  placeholder="本次指标值"
                  value={metric}
                  onChange={(e) => setMetric(e.target.value)}
                />
              )}
              <Btn icon={Repeat2} onClick={() => start(live ? '事件' : '模拟事件', eventKey.trim())}>
                触发事件
              </Btn>
              {!live && <Btn onClick={() => start('模拟异常', '', true)}>模拟门禁失败</Btn>}
            </div>
            <p className="subtle">
              {live
                ? '提交即确认触发条件已满足。相同编号或同一上游版本共用一份运行凭据。'
                : '连续提交相同编号可检查事件去重。此处只模拟已满足触发条件的事件。'}
            </p>
          </Fold>
        )}
        {!allowed && !busy && <p className="subtle">{reason || '只有创建者与管理员可修改此自动化。'}</p>}
        <ErrorText value={hint || r.syncError} />
        <div className="between">
          <h3>运行历史</h3>
          {live && r.remoteId && (
            <Btn size="sm" icon={RotateCcw} disabled={busy} onClick={() => request({ kind: 'refresh' })}>
              刷新运行记录
            </Btn>
          )}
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
                        ...(live
                          ? [
                              ['运行凭据', run.id],
                              ['规则版本', 'v' + run.ruleVersion],
                              ...(run.dueAt
                                ? [['下次检查', new Date(run.dueAt).toLocaleString('zh-CN')]]
                                : []),
                            ]
                          : [['消耗', (task?.spent ?? run.cost) + ' 点 · 模拟']]),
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
                      {canRun &&
                        state === '失败' &&
                        (!live || (!run.dueAt && run.ruleVersion === r.version)) && (
                          <Btn
                            icon={RotateCcw}
                            onClick={() =>
                              task && visible
                                ? openTeamTask(task, 'graph')
                                : start('失败重试', run.event || '', false, live ? run.id : '')
                            }
                          >
                            重试
                          </Btn>
                        )}
                      {!live && canRun && state === '排队中' && (
                        <Btn icon={Play} onClick={() => start('队列恢复', run.event, false, run.id)}>
                          继续排队任务
                        </Btn>
                      )}
                      {allowed &&
                        visible &&
                        ((run.action !== '续办已有任务' && openRun(t, run)) || (live && run.dueAt)) && (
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
        {allowed && r.status !== '已归档' && (!live || r.remoteId) && (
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
    live && !seeded ? <WorkflowPolicies /> : <Policies />
  ) : (
    <Lab />
  )
}
