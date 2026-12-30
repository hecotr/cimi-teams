import { attentionItems, attentionId } from './live/attention.js'
import React, { useState, useRef } from 'react'
import { ArrowRight, ChevronRight, Plus, CalendarRange, Monitor } from 'lucide-react'
import { useApp, canSeeTask, person, now, go, openTeamTask, openModal, toast } from './store'
import { Avatar, Btn, Status, Empty, Page } from './ui'
import { pendingGrants } from './work'
import {
  needsAttention,
  currentArtifact,
  issueFor,
  latestArtifacts,
  newestFirst,
  readySteps,
} from './workData'
import { Approval } from './workDetail'
import './activity.css'

function summary(t) {
  const tasks = t.tasks.filter((q) => canSeeTask(q) && !q.archived).sort(newestFirst())
  const grants = pendingGrants().map((g) => ({
    id: g.id,
    grant: true,
    status: g.status,
    executor: g.subject,
    title: g.resource + ' · 资源授权',
    issue: g.scope,
    updated: g.updated,
  }))
  const todo = [...grants, ...attentionItems(tasks).filter(needsAttention)]
  return { tasks, todo }
}

export function goTask(q) {
  if (q.grant) return go('permissions', q.id)
  openTeamTask(q, ['待验收', '待复核'].includes(q.status) ? 'verify' : 'graph')
}

function taskNote(t, q) {
  if (q.status === '执行中') {
    const ready = readySteps(q)
    return ready.length > 1
      ? ready[0].title + ' 等 ' + ready.length + ' 步并行'
      : ready[0]?.title || (q.nodes.every((n) => n.done) ? '准备提交成果' : '等待前置步骤')
  }
  if (q.status === '待审批') return issueFor(q).split('，用于')[0]
  const a = currentArtifact(t, q)
  if (q.status === '待验收' && a?.review) {
    const who = a.review.actor
    return 'v' + a.version + (who === 'rule' ? ' 已通过规则复核' : ' 已由' + person(t, who).name + '复核')
  }
  return issueFor(q)
}

const actionLabel = {
  待审批: '去审批',
  待验收: '去验收',
  待复核: '去复核',
  已阻塞: '处理阻塞',
  失败: '查看失败原因',
}

function StepProgress({ nodes }) {
  const done = nodes.filter((n) => n.done).length
  const count = nodes.length
  if (!count) return <Status value="执行中" />
  return (
    <span className="step-progress" aria-label={'已完成 ' + done + ' 步，共 ' + count + ' 步'} role="img">
      <span className="step-scale">
        {count <= 10 ? (
          nodes.map((n) => <i key={n.id} className={n.done ? 'done' : ''} />)
        ) : (
          <i className="continuous" style={{ '--amount': (100 * done) / count + '%' }} />
        )}
      </span>
      <span>
        {done} / {count} 步
      </span>
    </span>
  )
}

function TaskLine({ task: q, detailed = false, onReview }) {
  const { t } = useApp()
  const owner = person(t, q.executor).name
  const time = q.updated || ''
  const working = q.status === '执行中'
  const mine = q.grant || needsAttention(q)
  const note = detailed ? taskNote(t, q) : ''
  function open() {
    if (detailed && working) return go('task', q.id, 'graph')
    if (onReview && !q.grant && q.status === '待审批') return onReview(attentionId(q))
    goTask(q)
  }
  return (
    <button
      className={'summary-line ' + (detailed ? 'detail-line' : 'activity-row')}
      aria-description={mine ? '待我处理' : undefined}
      onClick={open}
    >
      <span className="task-title" title={q.title}>
        {q.attentionSource && !detailed ? q.approval.title : q.title}
      </span>
      <span className="task-owner" title={detailed ? owner + ' · ' + (q.issue || note) : owner}>
        {owner}
        {detailed && (
          <>
            <span className="task-divider"> · </span>
            {note}
          </>
        )}
      </span>
      {detailed ? (
        working ? (
          <StepProgress nodes={q.nodes} />
        ) : (
          <span className="task-action">{actionLabel[q.status]}</span>
        )
      ) : (
        <>
          <Status value={q.status} attention={mine} />
          <time title={time}>
            {time.slice(0, 5) === now().slice(0, 5) ? time.slice(6) : time.slice(0, 5)}
          </time>
        </>
      )}
    </button>
  )
}

export function HomeActivity() {
  const { t } = useApp()
  const [view, setView] = useState('任务动态')
  const { tasks, todo } = summary(t)
  const mine = view === '待我处理'
  const items = mine ? todo : [...todo, ...tasks.filter((q) => !todo.some((x) => (x.attentionSource || x) === q))]
  return (
    <section className="activity" aria-label="任务摘要">
      <div className="between activity-header">
        <div className="row">
          {['任务动态', '待我处理'].map((k) => (
            <button className="activity-tab" key={k} onClick={() => setView(k)} aria-pressed={view === k}>
              {k}
              {k === '待我处理' && todo.length > 0 && <span>{todo.length}</span>}
            </button>
          ))}
        </div>
        <button className="see-all" onClick={() => go(mine ? 'attention' : 'tasks')}>
          查看全部
          <ArrowRight size={14} />
        </button>
      </div>
      {items.slice(0, 4).map((q) => (
        <TaskLine key={attentionId(q)} task={q} />
      ))}
      {!items.length && (
        <Empty
          title={mine ? '没有需要你处理的事项' : '尚无任务'}
          description="新任务和需要确认的事项都会显示在这里。"
        />
      )}
    </section>
  )
}

function Section({ title, route, filter, items, children, empty, headingRef }) {
  return (
    <section className={'overview-section overview-' + route} aria-label={title}>
      <h2>
        <button
          ref={headingRef}
          aria-label={'查看' + title}
          aria-description={'共 ' + items.length + ' 项'}
          onClick={() => go(route, filter)}
        >
          {title}
          <span>{items.length}</span>
          <ChevronRight size={15} />
        </button>
      </h2>
      {items.length ? items.slice(0, 5).map(children) : <p className="section-empty">{empty}</p>}
    </section>
  )
}

export function Overview() {
  const { t, admin, viewer, user } = useApp()
  const { tasks, todo } = summary(t)
  const [reviewId, setReviewId] = useState('')
  const attentionLink = useRef(null)
  const review = todo.find((q) => attentionId(q) === reviewId && q.status === '待审批' && !q.grant)
  function closeReview() {
    setReviewId('')
    if (review && review.status !== '待审批') {
      toast(review.title + ' · ' + review.status)
      requestAnimationFrame(() => attentionLink.current?.focus({ preventScroll: true }))
    }
  }
  const running = tasks.filter((x) => x.status === '执行中')
  const latest = latestArtifacts(t)
  const rooms = t.rooms.filter((x) => x.status === '已启用' && x.members.includes(user.id))
  return (
    <Page
      className="overview-page"
      title={t.name}
      desc={t.description}
      actions={
        !viewer && (
          <>
            <Btn onClick={() => go('bots')}>找专家</Btn>
            <Btn variant="primary" icon={Plus} onClick={() => openModal('task')}>
              发起任务
            </Btn>
          </>
        )
      }
    >
      {!t.main && (
        <div className="notice between wrap">
          尚未指定 Main Bot，仍可直接联系专业 Bot 或进入小队。
          {admin && (
            <Btn size="sm" onClick={() => go('settings')}>
              设置 Main Bot
            </Btn>
          )}
        </div>
      )}
      <div className="overview">
        <div className="overview-work">
          <Section
            title="待我处理"
            headingRef={attentionLink}
            route="attention"
            items={todo}
            empty="没有需要你处理的事项"
          >
            {(q) => <TaskLine key={attentionId(q)} task={q} detailed onReview={setReviewId} />}
          </Section>
          <Section
            title="正在推进"
            route="tasks"
            filter="running"
            items={running}
            empty="当前没有执行中的任务"
          >
            {(q) => <TaskLine key={attentionId(q)} task={q} detailed />}
          </Section>
        </div>
        <div className="overview-index">
          <Section
            title="最近成果"
            route="artifacts"
            filter="latest"
            items={latest}
            empty="提交的成果会显示在这里"
          >
            {(a) => {
              const task = tasks.find((q) => q.id === a.taskId)
              return (
                <button
                  className="summary-line release-row"
                  key={a.id}
                  onClick={() =>
                    task && needsAttention(task) && ['待验收', '待复核'].includes(a.status)
                      ? goTask(task)
                      : go('artifact', a.id)
                  }
                >
                  <span className="task-title" title={a.title}>
                    {a.title}
                  </span>
                  <span className="release-version">v{a.version}</span>
                  <Status value={a.status} />
                </button>
              )
            }}
          </Section>
          <Section
            title="已加入的 Teams"
            route="rooms"
            filter="joined"
            items={rooms}
            empty="你还没有加入 Team"
          >
            {(r) => (
              <button className="summary-line team-row" key={r.id} onClick={() => go('room', r.id)}>
                <Avatar id={r.id} size={22} />
                <span className="truncate">{r.name}</span>
                <span className="subtle">{r.members.length} 位成员</span>
              </button>
            )}
          </Section>
          <nav className="overview-links" aria-label="工作空间管理">
            <button onClick={() => go('goals')}>
              <CalendarRange size={15} />
              目标与职责
            </button>
            <button onClick={() => go('monitor')} aria-label="运行观测与效能指标">
              <Monitor size={15} />
              运行观测
            </button>
          </nav>
        </div>
      </div>
      {review && <Approval q={review} close={closeReview} />}
    </Page>
  )
}
