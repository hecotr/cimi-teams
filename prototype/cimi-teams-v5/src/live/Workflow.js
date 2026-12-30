import { api } from './api.js'

export const modes = {
  LEADER_CENTRALIZED: 'Leader 协调',
  DIRECT: '成员直接协作',
  STAGED: '分阶段交接',
  ROUNDTABLE: '专家圆桌',
}
export const actions = {
  createTask: '创建任务',
  createSubtask: '拆分任务',
  assignTask: '分派任务',
  claimTask: '认领任务',
  editDependency: '修改依赖',
}
export const roles = {
  HUMAN_MEMBER: '真人成员',
  AGENT: 'Bot',
  OWNER: '负责人',
  ADMIN: '管理员',
  LEADER: 'Leader',
  MEMBER: '普通成员',
  ANY_MEMBER: '全部成员',
}
export const stage = (name = '') => ({ name, approvalRequired: false, allChildrenCompleted: false })
export const versionPath = (team) => '/teams/' + team + '/collab-definition/versions'
export const revisionQuery = (revision) => (revision ? '?revision=' + encodeURIComponent(revision) : '')
export const failure = (e) =>
  [e.message, e.status === 409 && '请刷新后核对最新内容。', e.traceId].filter(Boolean).join(' · ')

export async function loadWorkflow(team, owner, signal) {
  const path = versionPath(team)
  const get = (url) => api(url, { signal })
  const history = await get(path)
  const [current, schema, draft, board, sessions] = await Promise.all([
    get('/teams/' + team + '/collab-definition'),
    owner && get(path + '/schema'),
    owner &&
      get(path + '/draft').catch((e) => {
        if (e.status === 404 && e.code === 'COMMON_4040') return null
        throw e
      }),
    get('/teams/' + team + '/workbench/stages'),
    get('/teams/' + team + '/sessions'),
  ])
  const expected = current.builtin ? 0 : current.versionNo
  if (
    (!current.builtin && history[0]?.versionId !== current.versionId) ||
    (owner && schema.expectedVersion !== expected)
  ) {
    throw new Error('读取期间策略已更新，请刷新后重试。')
  }
  return { current, history, draft, board, sessions, agents: schema?.agents || {}, expected }
}

export function newWorkflow({ current, history, expected }, room) {
  const { instructions, mode, stages, reviewers, autonomyPolicy, taskDefaults, roundtable } =
    history[0] || current
  return {
    name: current.builtin ? room.name.slice(0, 55) + ' · 协作策略' : current.name,
    expectedVersion: expected,
    instructions: instructions || '',
    mode,
    stages: stages || [],
    reviewers: reviewers || [],
    autonomyPolicy: autonomyPolicy || {},
    taskDefaults: taskDefaults || { completionCriteria: '', acceptanceMode: 'MANUAL' },
    roundtable: roundtable || null,
  }
}

// Translate templates into actual Java routing, stage and task permissions before preview.
export function candidate(kind, text, leader) {
  const parts = text
    .split(/→|->|\n/)
    .map((s) => s.trim())
    .filter(Boolean)
  const staged = parts.length > 1 || /阶段|交接|门禁/.test(text)
  const mode =
    kind === '专家圆桌'
      ? 'ROUNDTABLE'
      : kind === 'Leader 协调'
        ? 'LEADER_CENTRALIZED'
        : kind === '自动选择' && staged
          ? 'STAGED'
          : kind === '自动选择' && leader
            ? 'LEADER_CENTRALIZED'
            : 'DIRECT'
  const planners =
    kind === 'Swarm 自主协作'
      ? ['ANY_MEMBER']
      : mode === 'LEADER_CENTRALIZED'
        ? ['OWNER', 'ADMIN', 'LEADER']
        : ['HUMAN_MEMBER']
  return {
    instructions: text,
    mode,
    autonomyPolicy: {
      createTask: ['HUMAN_MEMBER'],
      createSubtask: planners,
      assignTask: planners,
      editDependency: planners,
      claimTask: ['ANY_MEMBER'],
    },
    stages:
      mode !== 'STAGED'
        ? []
        : (parts.length > 1 ? parts : ['分工', '交接', '验收']).map((name) => ({
            ...stage(name),
            approvalRequired: /批准|审批|人工复核/.test(name),
            allChildrenCompleted: /全部完成|等待子任务/.test(name),
          })),
    roundtable:
      mode === 'ROUNDTABLE' ? { participants: [], rounds: Number(text.match(/(\d+)\s*轮/)?.[1] || 1) } : null,
  }
}
