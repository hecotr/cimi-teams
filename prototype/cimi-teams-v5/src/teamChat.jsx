import React from 'react'
import {
  ArrowUpRight,
  ChevronDown,
  ChevronRight,
  ListChecks,
  MessagesSquare,
  SquareCheckBig,
} from 'lucide-react'
import { useApp, canSeeTask, teamTasks, go, openTeamTask, person, allowedSession } from './store'
import { Picker, Status } from './ui'

import { canJoin } from './conversation'
import './teamChat.css'

export function TeamThreads({ s, team, task }) {
  const { t, user } = useApp()
  const tasks = teamTasks(t, team.id)
  const canEnter = canJoin(team, user.id)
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
      {task.context && task.context !== task.title && <p className="context-excerpt">{task.context}</p>}
      <div className="row wrap subtle">
        <span>{team.name}</span>
        <span>·</span>
        <span>{task.strategy}</span>
        {source && !source.archived && source.target === team.id && (
          <button
            className="link"
            onClick={() =>
              go(team.members ? 'room' : 'bot', team.id, source.kind === 'public' ? '' : source.id)
            }
          >
            {source.kind === 'public' ? '返回公共讨论' : '返回原讨论'} <ArrowUpRight size={13} />
          </button>
        )}
      </div>
    </section>
  )
}
