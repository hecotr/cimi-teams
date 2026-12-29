import React, { useState } from 'react'
import {
  ArrowUpRight,
  ChevronDown,
  ChevronRight,
  CircleCheck,
  ListChecks,
  MessagesSquare,
  Play,
  SquareCheckBig,
  X,
} from 'lucide-react'
import { useApp, canSeeTask, teamTasks, commit, go, openTeamTask, person, allowedSession } from './store'
import { Btn, IconBtn, Picker, Status, Avatar } from './ui'
import { launch, event, issueFor, actorIds } from './workData'
import { Graph } from './workGraph'
import { isLive } from './conversation'
import './teamChat.css'

export function TeamThreads({ s, team, task }) {
  const { t, user } = useApp()
  const tasks = teamTasks(t, team.id)
  const canEnter = team.members.includes(user.id)
  if (!canEnter) return <strong className="truncate">{s.title}</strong>
  return (
    <nav className="team-threads" aria-label="切换会话">
      <button
        className="public-link"
        aria-current={s.kind === 'public' ? 'page' : undefined}
        onClick={() => go('room', team.id)}
      >
        <MessagesSquare size={16} />
        公共讨论
      </button>
      <Picker
        className={'team-picker' + (task ? ' selected' : '')}
        label={
          <>
            <ListChecks size={17} />
            <span className="truncate">{task ? task.title : '任务会话'}</span>
            {!task && !!tasks.length && <span className="thread-count">{tasks.length}</span>}
            <ChevronDown size={14} />
          </>
        }
      >
        <small>{team.name} · 任务会话</small>
        {tasks.map((q) => (
          <button key={q.id} onClick={() => openTeamTask(q)} aria-current={task === q ? 'page' : undefined}>
            <SquareCheckBig />
            <span className="grow truncate">{q.title}</span>
            <Status value={q.status} />
          </button>
        ))}
        {!tasks.length && <p className="subtle">还没有任务，先在公共讨论里聊聊目标。</p>}
      </Picker>
      {s.kind !== 'public' && !task && <span className="truncate subtle">{s.title}</span>}
    </nav>
  )
}

export function TaskLink({ message, target }) {
  const { t } = useApp()
  const q = t.tasks.find((x) => x.id === message.taskLink && x.executor === target)
  if (!canSeeTask(q) || q.secret || q.status === '草稿') return null
  return (
    <button className="team-task-link" onClick={() => openTeamTask(q)}>
      <span className="team-task-icon">
        <SquareCheckBig size={18} />
      </span>
      <span className="grow">
        <small>
          {person(t, message.author).name} 创建了任务 · {message.time.slice(-5)}
        </small>
        <strong className="truncate">{q.title}</strong>
      </span>
      <Status value={q.status} />
      <ChevronRight size={16} />
    </button>
  )
}

export function TaskIntro({ task }) {
  const { t } = useApp()
  const team = person(t, task.executor)
  const source = t.sessions.find((s) => s.id === task.sessionId && allowedSession(t, s))
  return (
    <section className="task-intro">
      <div className="between">
        <span className="row">
          <SquareCheckBig size={16} />
          任务会话
        </span>
        <Status value={task.status} />
      </div>
      <h2>{task.title}</h2>
      {task.context && <p className="context-excerpt">{task.context}</p>}
      <div className="row wrap subtle">
        <span>{team.name}</span>
        <span>·</span>
        <span>{task.strategy}</span>
        {source && !source.archived && source.target === team.id && (
          <button
            className="link"
            onClick={() => go('room', team.id, source.kind === 'public' ? '' : source.id)}
          >
            {source.kind === 'public' ? '返回公共讨论' : '返回原讨论'} <ArrowUpRight size={13} />
          </button>
        )}
      </div>
    </section>
  )
}

export function TeamTaskPanel({ task, close }) {
  const { t, user, viewer, admin } = useApp()
  const [expanded, expand] = useState(false)
  const pending = task.status === '待开始'
  const allowStart =
    pending &&
    !viewer &&
    !task.archived &&
    isLive(person(t, task.executor)) &&
    (admin || actorIds(t, task).includes(user.id))
  const start = () => {
    if (!allowStart) return
    commit(() => {
      launch(t, task)
      event(task, '讨论后确认执行 · ' + task.status, user.id)
    }, '确认执行 ' + task.title)
  }
  const file = t.artifacts.find((a) => a.taskId === task.id)
  return (
    <aside className={'chat-inspector team-task-panel' + (expanded ? ' expanded' : '')} aria-label="任务信息">
      <div className="between">
        <h3>任务图</h3>
        <div className="row">
          <button className="link" aria-expanded={expanded} onClick={() => expand(!expanded)}>
            {expanded ? '收起' : '展开'} <ArrowUpRight size={14} />
          </button>
          <IconBtn icon={X} label="关闭任务图" onClick={close} />
        </div>
      </div>
      <div className="between">
        <span className="row">
          <Avatar id={task.owner} size={23} />
          {person(t, task.owner).name}负责
        </span>
        <Status value={task.status} />
      </div>
      {issueFor(task) && <p className="notice">{issueFor(task)}</p>}
      {allowStart && (
        <Btn variant="primary" icon={Play} onClick={start}>
          开始执行
        </Btn>
      )}
      <Graph
        q={task}
        vertical
        expanded={expanded}
        edit={
          expanded &&
          !viewer &&
          !task.archived &&
          ['执行中', '已阻塞', '失败'].includes(task.status) &&
          (admin || actorIds(t, task).includes(user.id))
        }
      />
      <div className="stack task-criteria">
        <h3>
          <CircleCheck size={15} />
          验收条件
        </h3>
        <p>{task.criteria}</p>
      </div>
      {file && <Btn onClick={() => go('artifact', file.id)}>查看成果 · v{file.version}</Btn>}
    </aside>
  )
}
