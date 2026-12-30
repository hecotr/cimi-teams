import { SharedDirectory, JoinRequests } from './live/WorkspaceSharing'
import { RuntimeActivity } from './live/RuntimeActivity'
import { live, seeded, standalone } from './live/api'
import { ServiceStatus } from './live/ServiceStatus'
import { GovernanceMonitor } from './live/GovernanceMonitor'
import { GovernancePermissions } from './live/GovernancePermissions'
import React, { useState } from 'react'
import {
  Archive,
  Blocks,
  ChevronRight,
  Cloud,
  Copy,
  History,
  KeyRound,
  Laptop,
  Layers,
  LockKeyhole,
  Pencil,
  Plus,
  Search as SearchIcon,
  ShieldCheck,
  Star,
  UserPlus,
  Users,
  Workflow,
  CircleHelp,
  Network,
} from 'lucide-react'
import {
  useApp,
  commit,
  uid,
  now,
  go,
  toast,
  ask,
  newTeam,
  addDiscussion,
  openTeamTask,
  switchTeam,
  canSeeTask,
  person,
  openModal,
} from './store.js'
import { Avatar, Status, Empty, Btn, IconBtn, Tabs, Dialog, Field, Page, Search } from './ui.jsx'
import { createTask, launch, setStatus } from './workData.js'
import './admin.css'

export function adminSeed(team) {
  const design = team.id === 'design'
  return {
    maxParallel: 12,
    maxSteps: 20,
    groupAccess: '工作空间成员',
    defaultAuth: 'A1',
    shared: '工作空间公共资料',
    rules: '引用来源，外部发布前交由负责人确认。',
    calls: [],
    requests: [],
    services: design
      ? [
          {
            id: 'research-service',
            name: '用户反馈分析',
            target: 'insight',
            type: '小队',
            executor: 'insight',
            description: '按触点归类反馈，提炼重复问题，给出带来源的改进建议。',
            version: '1.2',
            input: '已脱敏的反馈摘要',
            output: '问题清单与建议',
            audience: 'Cimi Pack',
            status: '已发布',
          },
        ]
      : [],
    grants: design
      ? [
          {
            id: 'g01',
            subject: 'data',
            resource: '用户反馈 · 脱敏视图',
            scope: 'A1 · 只读',
            status: '已授权',
            until: '2027-01-31',
          },
          {
            id: 'g02',
            subject: 'sprint',
            resource: '工作台 · 隔离测试环境',
            scope: 'A2 · 可逆修改',
            status: '已授权',
            until: '本次迭代',
          },
        ]
      : [],
  }
}

const adminLinks = {
  settings: '工作空间设置',
  personal: '个人偏好',
  policies: '协作策略',
  services: '发布与分享',
  environments: '设备与连接',
  eval: '评测与回放',
  evolution: '持续进化',
  permissions: '权限与审计',
  monitor: '运行与效能',
}
const roles = { owner: '所有者', admin: '管理员', member: '成员', viewer: '观察员' }
const terminal = ['已完成', '已取消', '失败']
const active = (job) => !terminal.includes(job.status)
const hasAccess = (team, user) =>
  ['owner', 'admin'].includes(team.members.find((m) => m.id === user.id)?.role)
const pick = (list, val) => list.find((item) => item.id === val)
const changed = (job, text, actor) => {
  job.updated = now()
  ;(job.events ??= []).unshift({ id: uid(), time: job.updated, actor, text })
}

export function AdminNav() {
  const { page, t } = useApp()
  const [query, find] = useState('')
  const labels = {
    settings: '空间 成员 角色 交接 邀请 工作空间',
    personal: '消息 靠右 个人 字号 快捷键 通知 隐私 记忆 会话 偏好 外观',
    environments: '本地 云端 执行环境 设备 连接 配对',
    permissions: '审计 撤权 授权',
    monitor: '监控 恢复 治理 预算 效能 成本',
    policies: '模板 流程 编排',
    evolution: '改进 试用',
    services: '授权 委托',
  }
  const hits = Object.entries(adminLinks).filter(([key, title]) =>
    (title + ' ' + (labels[key] || '')).includes(query.trim()),
  )
  return (
    <nav aria-label="管理与设置" className="adm-nav">
      <div className="settings-search">
        <Search value={query} onChange={find} placeholder="搜索设置" />
      </div>
      {hits.map(([key, name]) => (
        <button key={key} aria-current={page === key ? 'page' : undefined} onClick={() => go(key)}>
          {name}
        </button>
      ))}
      {!hits.length && <small>没有匹配的设置</small>}
      <small className="scope-label">{page === 'personal' ? '当前用户' : '空间 · ' + t.name}</small>
    </nav>
  )
}

function Options({ values, value, onChange, label, disabled = false }) {
  return (
    <select aria-label={label} disabled={disabled} value={value} onChange={(e) => onChange(e.target.value)}>
      {Object.entries(Array.isArray(values) ? Object.fromEntries(values.map((v) => [v, v])) : values).map(
        ([v, text]) => (
          <option value={v} key={v}>
            {text}
          </option>
        ),
      )}
    </select>
  )
}
function Text({ value, onChange, multiline, ...props }) {
  const Input = multiline ? 'textarea' : 'input'
  return <Input value={value ?? ''} onChange={(e) => onChange(e.target.value)} {...props} />
}
function Info({ title, desc, children }) {
  return (
    <div className="adm-info">
      <div className="adm-title">
        {title}
        {children}
      </div>
      {desc && <div className="subtle">{desc}</div>}
    </div>
  )
}
function EmptyResults() {
  return <Empty title="没有匹配的记录" description="试试其他关键词或筛选条件。" icon={SearchIcon} />
}
function Section({ title, action, children }) {
  return (
    <section className="adm-section">
      <div className="between wrap">
        <h2 className="section-title">{title}</h2>
        {action}
      </div>
      {children}
    </section>
  )
}
function Note({ children }) {
  return (
    <div className="adm-note">
      <ShieldCheck size={16} />
      <div>{children}</div>
    </div>
  )
}
function NoAdmin() {
  return <Note>当前身份可查看获准信息。修改工作空间配置需由所有者或管理员操作。</Note>
}
function Actions({ close, onSave, label = '保存', disabled = false, danger = false }) {
  return (
    <>
      <Btn onClick={close}>取消</Btn>
      <Btn variant={danger ? 'danger' : 'primary'} disabled={disabled} onClick={onSave}>
        {label}
      </Btn>
    </>
  )
}
function useDiscard(value, close) {
  const [initial] = useState(() => JSON.stringify(value))
  return () =>
    initial === JSON.stringify(value)
      ? close()
      : ask('放弃未保存的修改？', '关闭后，本次编辑的内容不会保留。', close, '放弃修改', true)
}

const templates = [
  {
    name: '产品与研发协作',
    description: '专家圆桌、开发和验收。预置产品、设计与研发成员及协作小队。',
    template: 'design',
  },
  { name: '空白工作空间', description: '从一位负责人开始，自行选择专业 Bot、工作方式与共享资源。' },
]
function TeamCreator({ close, from, editing }) {
  const { db, user } = useApp()
  const [templateTeam] = useState(() => newTeam('产品与研发协作', 'design'))
  const [step, setStep] = useState(0)
  const [spec, set] = useState({
    name: editing ? from.name : from?.id ? from.name + ' 副本' : '',
    description: from?.description || '',
    template: from?.template || '',
    rules: from?.rules || '外部发布和扩大授权前，由负责人确认。',
    budget: from?.budget || 1200,
    shared: '工作空间公共资料',
    defaultAuth: editing ? from.defaultAuth : 'A1',
    main: 'cimi',
    groupAccess: '工作空间成员',
  })
  const [firstMember, invite] = useState(
    editing ? from.members.find((m) => m.id !== user.id)?.name || '' : '',
  )
  const cancel = useDiscard([spec, firstMember], close)
  const change = (key) => (value) => set((prev) => ({ ...prev, [key]: value }))
  const source = from?.id ? from : spec.template ? templateTeam : null
  const bots = live && !db.allowAgentCreation ? [] : (source?.bots || []).filter((b) => b.status === '已启用' && b.scope !== 'private')
  const duplicate = db.teams.some(
    (g) => g.name === spec.name.trim() && !g.removed && (!editing || g.id !== from.id),
  )
  const invalid =
    duplicate ||
    !spec.name.trim() ||
    firstMember.trim() === user.name ||
    Number(spec.budget) < 1 ||
    !Number.isInteger(Number(spec.budget))
  const create = (draft = false) => {
    if (invalid) return
    const group = newTeam(spec.name.trim())
    const me = { ...user, role: 'owner', temporary: false }
    Object.assign(group, {
      ...spec,
      name: spec.name.trim(),
      budget: Number(spec.budget),
      owner: user.id,
      members: [me],
      status: draft ? '草稿' : '已启用',
      main: 'cimi',
    })
    if (firstMember.trim()) {
      const invited = { id: uid(), name: firstMember.trim(), role: 'member', job: '协作成员' }
      if (live) group.invites = [invited]
      else group.members.push(invited)
    }
    group.bots = [...group.bots.filter((b) => b.id === 'cimi'), ...bots.filter((b) => b.id !== 'cimi')].map(
      (b) => ({
        id: b.id,
        name: b.name,
        job: b.job,
        skills: [],
        env: '云端',
        auth: 'A0',
        status: '已启用',
        version: '1.0',
        fav: b.fav,
      }),
    )
    const ids = new Set(bots.map((b) => b.id))
    group.rooms = (source?.rooms || [])
      .filter((r) => r.status === '已启用' && r.members.some((id) => ids.has(id)))
      .map((r) => ({
        id: r.id,
        name: r.name,
        job: r.job,
        strategy: r.strategy,
        members: [user.id, ...r.members.filter((id) => ids.has(id))],
        owner: user.id,
        leader: ids.has(r.leader) ? r.leader : '',
        status: '已启用',
        version: '1.0',
        fav: r.fav,
      }))
    for (const r of group.rooms) addDiscussion(group, r.id)
    group.logs.unshift({
      id: uid(),
      time: now(),
      actor: user.id,
      text: draft ? '保存工作空间草稿' : '创建工作空间',
    })
    commit((team, all) => {
      if (editing) {
        group.id = from.id
        group.logs.push(...from.logs)
        all.teams[all.teams.indexOf(from)] = group
      } else all.teams.push(group)
    })
    close()
    if (!draft) switchTeam(group.id)
    toast(draft ? '已保存到我的工作空间' : '已创建工作空间')
  }
  const suggest = () => {
    const desc = spec.description.trim()
    if (!desc) return toast('先写下工作空间要解决的问题')
    const research = /分析|调研|反馈|数据/.test(desc)
    set({
      ...spec,
      template: 'design',
      name: spec.name || (research ? '用户洞察组' : '产品交付组'),
      main: research ? 'data' : 'cimi',
      rules: research
        ? '使用脱敏数据，注明样本和观察范围，发布前人工复核。'
        : '先明确交付要求，重要改动独立评审。',
    })
  }
  return (
    <Dialog
      title={
        step ? '确认工作空间配置' : editing ? '编辑工作空间草稿' : from?.id ? '复制工作空间' : '创建工作空间'
      }
      onClose={cancel}
      width={580}
      footer={
        step ? (
          <>
            <Btn onClick={() => setStep(0)}>返回编辑</Btn>
            <Btn onClick={() => create(true)}>存为草稿</Btn>
            <Btn variant="primary" onClick={() => create()}>
              创建并进入
            </Btn>
          </>
        ) : (
          <Actions close={cancel} label="预览配置" disabled={invalid} onSave={() => setStep(1)} />
        )
      }
    >
      {!step ? (
        <div className="stack">
          <Field label="工作空间名称" hint={duplicate ? '该名称已在使用，请换一个名称。' : ''}>
            <Text
              autoFocus
              maxLength={40}
              value={spec.name}
              onChange={change('name')}
              placeholder="例如，增长实验室"
            />
          </Field>
          <Field label="工作空间用途">
            <Text
              multiline
              rows={3}
              value={spec.description}
              onChange={change('description')}
              placeholder="描述工作空间要处理的工作，可据此推荐初始配置"
            />
          </Field>
          {!from?.id && (!live || db.allowAgentCreation) && (
            <div className="between wrap">
              <div className="subtle">可编辑建议的名称、成员和规则</div>
              <Btn size="sm" onClick={suggest}>
                根据用途推荐
              </Btn>
            </div>
          )}
          <div className="grid2">
            <Field label="初始配置">
              {from?.id ? (
                <input disabled value={from.name} />
              ) : (
                <Options
                  values={live && !db.allowAgentCreation ? { '': '空白工作空间' } : { '': '空白工作空间', design: '产品与研发协作' }}
                  value={spec.template}
                  onChange={(v) => set({ ...spec, template: v, main: v ? 'cimi' : '' })}
                />
              )}
            </Field>
            <Field label="私人助理">
              <input disabled value={live && !db.allowAgentCreation ? '创建后按权限绑定' : 'Main Bot · 工作记录按空间隔离'} />
            </Field>
          </div>
          <Field label="工作空间规则">
            <Text value={spec.rules} onChange={change('rules')} />
          </Field>
          <Field
            label="邀请首位协作者（可选）"
            hint={firstMember.trim() === user.name ? '你已经是工作空间所有者。' : ''}
          >
            <Text
              value={firstMember}
              onChange={invite}
              maxLength={30}
              placeholder={standalone ? '输入账号或唯一姓名，也可稍后邀请' : '输入模拟成员姓名，也可稍后添加'}
            />
          </Field>
          <div className="grid2">
            <Field label="默认权限">
              <Options
                values={{ A0: 'A0 · 仅建议', A1: 'A1 · 已授权只读' }}
                value={spec.defaultAuth}
                onChange={change('defaultAuth')}
              />
            </Field>
            <Field label={standalone ? '工作空间规划额度（仅用于任务分配）' : '预算上限（模拟点）'}>
              <Text required type="number" min="1" value={spec.budget} onChange={change('budget')} />
            </Field>
          </div>
        </div>
      ) : (
        <div className="stack">
          <Info title={spec.name} desc={spec.description || '未填写用途'} />
          <dl className="adm-spec">
            <dt>所有者</dt>
            <dd>{user.name}</dd>
            <dt>成员</dt>
            <dd>
              {[firstMember.trim(), ...bots.map((b) => b.name)].filter(Boolean).join('、') ||
                '仅所有者，可稍后邀请成员'}
            </dd>
            <dt>Main Bot</dt>
            <dd>{live && !db.allowAgentCreation ? '不复制 Bot、团队、成员、消息或授权，创建后需重新绑定。' : '私人助理 · 保留个人偏好'}</dd>
            <dt>规则</dt>
            <dd>{spec.rules}</dd>
            <dt>可见范围</dt>
            <dd>
              成员可见 · {spec.defaultAuth} · {spec.budget} {standalone ? '规划额度' : '模拟点'}
            </dd>
          </dl>
          <Note>
            {source
              ? live && !db.allowAgentCreation ? '仅复制工作空间用途、规则和规划额度。私聊、任务、成员、授权和文件留在原空间。' : '仅复用职责与小队组合。私聊、任务、文件、原工作空间成员和个人授权不会复制。新 Bot 初始仅提供建议。'
              : '工作空间资料默认仅成员可见。可在工作空间设置中邀请成员。'}
          </Note>
        </div>
      )}
    </Dialog>
  )
}

function TeamHub() {
  const { db, t, user, viewer } = useApp()
  const [tab, setTab] = useState('我的工作空间'),
    [q, setQ] = useState(''),
    [form, setForm] = useState(null)
  const mine = db.teams.filter((g) => !g.removed && g.members.some((m) => m.id === user.id))
  const hidden = db.teams.filter(
    (g) => !g.removed && !mine.includes(g) && g.groupAccess === '组织内可申请' && g.status === '已启用',
  )
  const showing =
    tab === '模板'
      ? templates
      : tab === '组织共享'
        ? standalone ? hidden : [
            ...hidden,
            {
              id: 'catalog-legal',
              name: '合规与治理中心',
              description: '合规专家团 · v1.3 · 审阅已脱敏材料，仅支持受邀成员。',
              share: true,
            },
          ]
        : mine.filter((g) => (tab === '已归档' ? g.status === '已归档' : g.status !== '已归档'))
  const filtered = showing
    .filter((g) => (g.name + ' ' + g.description).toLowerCase().includes(q.trim().toLowerCase()))
    .sort((a, b) => Number(!!b.starred) - Number(!!a.starred))
  const [requested, setRequested] = useState(false)
  function restore(group) {
    ask(
      '启用工作空间',
      group.name + ' 将允许成员发起新工作。旧授权、已暂停的任务和自动化不会自动恢复。',
      () => {
        commit(() => {
          group.status = '已启用'
          delete group.deleteRequest
          group.logs.unshift({ id: uid(), time: now(), actor: user.id, text: '重新启用工作空间' })
        })
        setTab('我的工作空间')
      },
      '启用',
    )
  }
  return (
    <Page
      title="工作空间管理"
      desc="切换工作范围，或从已有配置开始。"
      actions={
        !viewer && (
          <Btn icon={Plus} variant="primary" onClick={() => setForm({})}>
            创建工作空间
          </Btn>
        )
      }
    >
      <div className="stack">
        <div className="adm-toolbar">
          <Tabs
            value={tab}
            onChange={setTab}
            items={[
              '我的工作空间',
              '组织共享',
              ...(!live || db.allowAgentCreation ? ['模板'] : []),
              '已归档',
            ]}
          />
          <Search value={q} onChange={setQ} placeholder="搜索工作空间" />
        </div>
        {standalone && tab === '组织共享' ? (
          <SharedDirectory query={q} />
        ) : (
          <>
            <div>
              {filtered.map((g) => {
                const shared = tab === '组织共享',
                  template = tab === '模板',
                  canManage = !template && !shared && hasAccess(g, user)
                const pending = t.requests?.some((r) => r.teamId === g.id && r.userId === user.id)
                const body = (
                  <>
                    <div className="adm-stamp">
                      {template ? <Layers size={21} /> : shared ? <LockKeyhole size={20} /> : <Users size={21} />}
                    </div>
                    <Info
                      title={g.name}
                      desc={
                        template || shared
                          ? g.description
                          : [
                              g.description || '未填写工作空间用途',
                              g.members.length + ' 人',
                              g.bots.length + ' 个 Bot',
                              g.rooms.length + ' 个小队',
                            ].join(' · ')
                      }
                    >
                      {g.id === t.id ? <span className="adm-current">当前工作空间</span> : null}
                      {!shared && !template && g.status !== '已启用' && <Status value={g.status} />}
                    </Info>
                  </>
                )
                return (
                  <div key={g.id || g.name} className="adm-line">
                    {template || shared || g.status !== '已启用' ? (
                      <div className="adm-row-main">{body}</div>
                    ) : (
                      <button
                        className="adm-row-main"
                        onClick={() => (g.id === t.id ? go('settings') : switchTeam(g.id))}
                      >
                        {body}
                      </button>
                    )}
                    <div className="row wrap">
                      {template ? (
                        !viewer &&
                        (!live || db.allowAgentCreation) && <Btn onClick={() => setForm(g)}>使用模板</Btn>
                      ) : shared ? (
                        <Btn
                          disabled={pending}
                          onClick={() =>
                            ask(
                              '申请受邀访问',
                              '只申请工作空间接入资格。审批通过后仍须逐项获得资源授权。此操作仅在本地记录。',
                              () => {
                                commit(
                                  (team) => team.requests.push({ teamId: g.id, userId: user.id, time: now() }),
                                  '申请访问共享工作空间',
                                )
                                setRequested(true)
                              },
                              '提交申请',
                            )
                          }
                        >
                          {pending ? '已申请' : '申请访问'}
                        </Btn>
                      ) : (
                        <>
                          <IconBtn
                            label={g.starred ? '取消收藏' : '收藏工作空间'}
                            icon={Star}
                            className={g.starred ? 'adm-star' : ''}
                            onClick={() =>
                              commit(() => {
                                g.starred = !g.starred
                              })
                            }
                          />
                          {!viewer && canManage && (
                            <IconBtn icon={Copy} label="复制工作空间" onClick={() => setForm(g)} />
                          )}
                          {g.status === '草稿' && canManage && (
                            <Btn onClick={() => setForm({ draft: g })}>继续编辑</Btn>
                          )}
                          {g.status !== '已启用' && canManage ? (
                            <Btn onClick={() => restore(g)}>启用</Btn>
                          ) : g.id === t.id ? (
                            <Btn onClick={() => go('settings')}>管理</Btn>
                          ) : (
                            <Btn onClick={() => switchTeam(g.id)}>进入</Btn>
                          )}
                        </>
                      )}
                    </div>
                  </div>
                )
              })}
              {!filtered.length && <EmptyResults />}
            </div>
            {tab === '组织共享' && (
              <Note>
                {requested ? '申请已保存在本地。外部审批服务尚未接入。' : '仅展示已允许在组织内申请的工作空间。'}
              </Note>
            )}
          </>
        )}
        {tab === '模板' && <Note>模板不携带会话、文件、密钥、成员授权和在途任务。</Note>}
      </div>
      {form && <TeamCreator close={() => setForm(null)} from={form.draft || form} editing={!!form.draft} />}
    </Page>
  )
}

function MemberForm({ member, close }) {
  const { t, user } = useApp()
  const [edit, set] = useState(
    member ? { ...member } : { name: '', role: 'member', job: '', temporary: false },
  )
  const [removing, remove] = useState(false)
  const [handoff, transfer] = useState(t.owner)
  const canRemove = member && member.role !== 'owner' && member.id !== user.id
  const canPromote = user.role === 'owner'
  const [error, showError] = useState('')
  const change = (key) => (value) => set({ ...edit, [key]: value })
  const work = member ? t.tasks.filter((j) => active(j) && j.owner === member.id) : []
  const rooms = member ? t.rooms.filter((r) => r.members.includes(member.id)) : []
  const grants = member ? t.grants.filter((g) => g.subject === member.id && g.status === '已授权') : []
  const save = () => {
    if (!edit.name.trim()) return showError('请填写成员姓名。')
    if (!member && [...t.members, ...(t.invites || [])].some((m) => m.name === edit.name.trim()))
      return showError('工作空间中已有同名成员。')
    const apply = () => {
      commit(
        (team) => {
          if (member) Object.assign(member, edit)
          else
            (team.invites ??= []).push({
              ...edit,
              id: uid(),
              name: edit.name.trim(),
              sentAt: now(),
              by: user.id,
            })
        },
        (member ? '更改成员角色' : '发送工作空间邀请') + ' · ' + edit.name + ' · ' + roles[edit.role],
      )
      close()
    }
    if (edit.role === 'admin' && member?.role !== 'admin')
      ask(
        '授予管理员权限',
        edit.name + ' 可以调整工作空间规则、发布服务和批准资源申请。私聊与机密任务仍受单独限制。',
        apply,
        '授予权限',
      )
    else apply()
  }
  const removeAndTransfer = () =>
    ask(
      '确认移除成员',
      edit.name + ' 将失去空间与团队访问权，名下自动化暂停后交接。已执行的外部动作无法收回。',
      () => {
        commit(
          (team) => {
            for (const j of work) {
              j.owner = handoff
              changed(j, '原负责人离开工作空间，已交接给' + person(t, handoff).name, user.id)
            }
            for (const j of team.tasks)
              if (j.attentionUser === member.id) j.attentionUser = handoff || team.owner
            for (const r of team.rooms) if (r.owner === member.id) r.owner = handoff || team.owner
            for (const job of team.routines)
              if (job.owner === member.id) {
                job.status = '已暂停'
                job.owner = handoff || team.owner
              }
            for (const j of team.tasks) if (j.allowed) j.allowed = j.allowed.filter((id) => id !== member.id)
            for (const r of rooms) {
              r.members = r.members.filter((id) => id !== member.id)
              if (r.leader === member.id)
                r.leader = r.members.find((id) => team.bots.some((b) => b.id === id)) || ''
            }
            for (const g of grants) g.status = '已撤销'
            team.members = team.members.filter((m) => m.id !== member.id)
          },
          '移除成员 · ' + member.name + ' · 交接 ' + work.length + ' 项工作',
        )
        close()
      },
      '移除成员',
      true,
    )
  const transferOwner = () =>
    ask(
      '转移工作空间所有权',
      member.name + ' 将接管发布与高级权限审批。你的身份将改为管理员。',
      () => {
        commit((team) => {
          member.role = 'owner'
          member.temporary = false
          user.role = 'admin'
          team.owner = member.id
        }, '移交工作空间所有权 · ' + member.name)
        close()
      },
      '确认转移',
      true,
    )
  const roleChoices = { member: '成员', viewer: '观察员', ...(canPromote ? { admin: '管理员' } : {}) }
  return (
    <Dialog
      title={removing ? '交接未完成工作' : member ? '管理成员' : '邀请成员'}
      onClose={close}
      footer={
        <Actions
          close={close}
          onSave={removing ? removeAndTransfer : save}
          label={removing ? '确认交接并移除' : member ? '保存' : '发送邀请'}
          danger={removing}
        />
      }
    >
      <div className="stack">
        {removing ? (
          <>
            <Info
              title={member.name}
              desc={'将离开 ' + rooms.length + ' 个小队，撤销 ' + grants.length + ' 项授权。'}
            />
            <Field
              label={'接收人 · ' + work.length + ' 项在途工作'}
              hint="接手人需自行申请所需资源。机密任务正文会向新负责人开放。"
            >
              <Options
                value={handoff}
                onChange={transfer}
                values={Object.fromEntries(
                  t.members
                    .filter((m) => m.id !== member.id && m.role !== 'viewer')
                    .map((m) => [m.id, m.name]),
                )}
              />
            </Field>
            <Note>交接保留任务目标、现有证据和待决事项。移除后不再显示该成员的私聊。</Note>
          </>
        ) : (
          <>
            <div className="grid2">
              <Field label="姓名">
                <Text
                  autoFocus
                  maxLength={30}
                  disabled={!!member}
                  value={edit.name}
                  onChange={change('name')}
                  placeholder={live ? '输入唯一的姓名或工号' : '输入模拟成员姓名'}
                />
              </Field>
              <Field label="职责">
                <Text value={edit.job} onChange={change('job')} maxLength={40} placeholder="例如，产品经理" />
              </Field>
            </div>
            <Field label="工作空间角色">
              <Options value={edit.role} values={roleChoices} onChange={change('role')} />
            </Field>
            <label className="row">
              <input
                type="checkbox"
                checked={!!edit.temporary}
                onChange={(e) => change('temporary')(e.target.checked)}
              />
              标记为临时成员
            </label>
            <Note>
              {live
                ? !member && '对方接受工作空间邀请后才能加入。'
                : '此操作仅新增本地示例身份，不发送邀请。'}
              成员可使用获准的 Bot 与小队，观察员仅能阅读公开工作。
            </Note>
            {canRemove && (
              <div className="between wrap">
                {canPromote && <Btn onClick={transferOwner}>转移所有权</Btn>}
                <button className="adm-risk" onClick={() => remove(true)}>
                  移除并交接
                </button>
              </div>
            )}
          </>
        )}
        {error && (
          <div role="alert" className="adm-risk">
            {error}
          </div>
        )}
      </div>
    </Dialog>
  )
}

function SettingsForm({ close, initial = 'base' }) {
  const { t, db } = useApp()
  const [d, set] = useState({
    name: t.name,
    description: t.description,

    rules: t.rules,
    shared: t.shared,
    defaultAuth: t.defaultAuth,
    groupAccess: t.groupAccess,
  })
  const change = (k) => (v) => set({ ...d, [k]: v })
  const cancel = useDiscard(d, close)
  const errors = !d.name.trim()
    ? '请输入工作空间名称'
    : db.teams.some((g) => g.id !== t.id && g.name === d.name.trim())
      ? '已有同名工作空间'
      : ''
  const update = () => {
    if (errors) return
    const apply = () => {
      commit((team) => Object.assign(team, { ...d, name: d.name.trim() }), '更新工作空间设置 · ' + d.name)
      close()
      toast('新配置已保存')
    }
    if (d.groupAccess !== t.groupAccess || d.defaultAuth !== t.defaultAuth)
      ask(
        '确认变更工作空间配置',
        '' +
          '工作空间可见范围为“' +
          d.groupAccess +
          '”。新设置仅用于后续工作，不会共享历史对话或替代资源审批。',
        apply,
        '保存变更',
      )
    else apply()
  }
  return (
    <Dialog
      width={580}
      title="编辑工作空间设置"
      onClose={cancel}
      footer={<Actions close={cancel} disabled={!!errors} onSave={update} />}
    >
      <div className="stack">
        <Field label="工作空间名称" hint={errors}>
          <Text autoFocus={initial === 'base'} maxLength={40} value={d.name} onChange={change('name')} />
        </Field>
        <Field label="工作空间用途">
          <Text multiline rows={2} maxLength={160} value={d.description} onChange={change('description')} />
        </Field>
        <div className="grid2">
          <Field label="工作空间可见范围">
            <Options
              values={['工作空间成员', '组织内可申请']}
              value={d.groupAccess}
              onChange={change('groupAccess')}
            />
          </Field>
        </div>
        <Field label="工作空间规则">
          <Text multiline rows={2} value={d.rules} onChange={change('rules')} />
        </Field>
        <div className="grid2">
          <Field label="默认权限">
            <Options
              values={{ A0: 'A0 · 仅建议', A1: 'A1 · 已授权只读' }}
              value={d.defaultAuth}
              onChange={change('defaultAuth')}
            />
          </Field>
          <Field label="共享资料">
            <Text value={d.shared} onChange={change('shared')} placeholder="共享资料名称" />
          </Field>
        </div>
        <Note>默认权限提供工作范围建议。每次执行仍需核对成员身份、资源与动作。</Note>
      </div>
    </Dialog>
  )
}

function Settings() {
  const { t, user, admin, viewer } = useApp()
  const [modal, set] = useState(null)
  const canEdit = admin && !viewer
  const close = () => set(null)
  const openTasks = t.tasks.filter(active).length
  const lifecycle = (status) => {
    const start = status === '已启用',
      archive = status === '已归档'
    const label = start ? '重新启用' : archive ? '归档工作空间' : '停用工作空间'
    const impact = start
      ? '恢复创建和委托。已暂停的工作和已撤销的权限需单独检查。'
      : archive
        ? '成员仍可查看获准的历史记录。工作空间进入只读状态，管理员可以重新启用。'
        : '将停止新工作并暂停 ' + openTasks + ' 项在途工作中的执行。已完成的外部操作可能无法撤回。'
    ask(
      label,
      impact,
      () => {
        commit((team) => {
          team.status = status
          if (start) delete team.deleteRequest
          if (!start) {
            for (const j of team.tasks.filter((j) => j.status === '执行中')) {
              j.status = '已暂停'
              changed(j, '工作空间' + status + '，暂停后续执行', user.id)
            }
            for (const svc of team.services) if (svc.status === '已发布') svc.status = '已停用'
            for (const routine of team.routines) if (routine.status === '已启用') routine.status = '已暂停'
          }
        }, label)
        toast('工作空间' + status)
      },
      label,
      !start,
    )
  }
  const remove = () =>
    ask(
      '申请删除工作空间',
      '工作空间将保持归档且不可发起新工作。演示保留期为 30 天，此处仅登记删除请求，不执行永久清理。',
      () => {
        commit((team) => {
          team.deleteRequest = now()
        }, '提交删除请求')
      },
      '登记删除请求',
      true,
    )
  return (
    <div className="adm-columns">
      <div className="adm-stack">
        {!admin && <NoAdmin />}
        <Section
          title="基本资料"
          action={
            canEdit && (
              <Btn icon={Pencil} size="sm" onClick={() => set('base')}>
                编辑设置
              </Btn>
            )
          }
        >
          <div className="adm-line">
            <div className="adm-row-main">
              <div className="adm-stamp">
                <Layers size={24} />
              </div>
              <Info title={t.name} desc={t.description || '未填写用途'} />
            </div>
            <Status value={t.status} />
          </div>
          <div className="adm-line">
            <div className="adm-row-main">
              <Avatar id={t.main} size={34} />
              <Info title="Main Bot" desc="私人助理随你切换，当前空间的工作记忆独立保存。" />
            </div>
            <Btn size="sm" onClick={() => go('personal')}>
              个人偏好
            </Btn>
          </div>
          <dl className="adm-spec">
            <dt>可见范围</dt>
            <dd>{t.groupAccess}</dd>
            <dt>默认权限</dt>
            <dd>
              {t.defaultAuth} · {t.defaultAuth === 'A0' ? '仅建议' : '已授权只读'}
            </dd>
            <dt>共享资料</dt>
            <dd>{t.shared || '未指定'}</dd>
            <dt>工作空间规则</dt>
            <dd>{t.rules || '未设置'}</dd>
          </dl>
        </Section>
        {standalone && canEdit && t.remoteId && t.status === '已启用' && t.groupAccess === '组织内可申请' && (
          <JoinRequests key={t.remoteId} workspace={t} />
        )}
        <Section
          title={'工作空间成员 · ' + t.members.length}
          action={
            canEdit && (
              <Btn icon={UserPlus} size="sm" onClick={() => set({})}>
                邀请成员
              </Btn>
            )
          }
        >
          {canEdit &&
            (t.invites || []).map((m) => (
              <div className="adm-line" key={m.id}>
                <Info title={m.name} desc={roles[m.role] + ' · 等待接受'} />
                <div className="row wrap">
                  {(live ? ['撤回邀请'] : ['模拟接受', '撤回邀请']).map((action) => (
                    <Btn
                      key={action}
                      size="sm"
                      onClick={() =>
                        commit(
                          () => {
                            if (action === '模拟接受') t.members.push({ ...m, job: m.job || '受邀成员' })
                            t.invites = t.invites.filter((x) => x.id !== m.id)
                          },
                          action + ' · ' + m.name,
                        )
                      }
                    >
                      {action}
                    </Btn>
                  ))}
                </div>
              </div>
            ))}
          {t.members.map((m) => (
            <div key={m.id} className="adm-line">
              <div className="adm-row-main">
                <Avatar id={m.id} size={34} />
                <Info title={m.name + (m.id === user.id ? '（我）' : '')} desc={m.job || '职责未指定'} />
              </div>
              <div className="row">
                <span className="subtle">
                  {m.temporary ? '临时 · ' : ''}
                  {roles[m.role]}
                </span>
                {canEdit &&
                m.role !== 'owner' &&
                m.id !== user.id &&
                (m.role !== 'admin' || user.role === 'owner') ? (
                  <IconBtn icon={Pencil} label={'管理 ' + m.name} onClick={() => set({ member: m })} />
                ) : (
                  <span className="adm-space" />
                )}
              </div>
            </div>
          ))}
        </Section>
      </div>
      <aside className="adm-stack">
        <Section title="工作空间资源">
          <div className="adm-links">
            {[
              ['bots', '专业 Bot', t.bots.length],
              ['rooms', 'Teams', t.rooms.length],
              ['assets', '共享资产', ''],
              ['monitor', '预算与消耗', t.spent + ' / ' + t.budget],
            ].map(([key, label, n]) => (
              <button key={key} onClick={() => go(key)}>
                <span className="grow">{label}</span>
                <span className="subtle">{n}</span>
                <ChevronRight size={15} />
              </button>
            ))}
          </div>
        </Section>
        {admin && (
          <Section title="工作空间状态">
            <p className="subtle">
              {t.status === '已启用'
                ? '停用后将阻止新任务，并保留历史记录。'
                : t.status === '已归档'
                  ? '归档期间仅可查看已获准的内容。'
                  : '可以重新启用，或将工作空间归档。'}
            </p>
            <div className="row wrap">
              {t.status === '已启用' ? (
                <Btn onClick={() => lifecycle('已停用')}>停用工作空间</Btn>
              ) : (
                <Btn onClick={() => lifecycle('已启用')}>启用工作空间</Btn>
              )}
              {t.status === '已停用' && (
                <Btn icon={Archive} onClick={() => lifecycle('已归档')}>
                  归档
                </Btn>
              )}
              {t.status === '已归档' && user.role === 'owner' && (
                <Btn disabled={!!t.deleteRequest} onClick={remove}>
                  {t.deleteRequest ? '已登记删除请求' : '申请删除'}
                </Btn>
              )}
            </div>
          </Section>
        )}
      </aside>
      {typeof modal === 'string' ? (
        <SettingsForm close={close} initial={modal} />
      ) : modal ? (
        <MemberForm close={close} member={modal.member} />
      ) : null}
    </div>
  )
}

function GrantForm({ close }) {
  const { t, user, admin } = useApp()
  const [subject, subjectTo] = useState(user.id),
    [resource, setResource] = useState(''),
    [scope, setScope] = useState('A1 · 只读'),
    [until, setUntil] = useState('本次会话')
  const [parameters, describe] = useState(''),
    [version, setVersion] = useState('')
  const targeted = /^A[34]/.test(scope)
  const people = admin ? [...t.members, ...t.bots, ...t.rooms] : [user]
  const submit = () => {
    const details = targeted ? { version: version.trim(), parameters: parameters.trim() } : {}
    commit(
      (team) =>
        team.grants.unshift({
          id: uid(),
          subject,
          resource: resource.trim(),
          scope,
          until: targeted ? '仅一次' : until,
          requestedBy: user.id,
          status: '待审批',
          updated: now(),
          ...details,
        }),
      '提交资源授权申请',
    )
    close()
    toast('授权申请已登记')
  }
  const existing = t.grants.some(
    (g) =>
      g.subject === subject &&
      g.resource === resource.trim() &&
      g.scope === scope &&
      ['待审批', '已授权'].includes(g.status),
  )
  return (
    <Dialog
      title="申请资源授权"
      onClose={close}
      footer={
        <Actions
          close={close}
          onSave={submit}
          label="提交申请"
          disabled={!resource.trim() || existing || (targeted && (!parameters.trim() || !version.trim()))}
        />
      }
    >
      <div className="stack">
        <Field label="执行身份">
          <Options
            value={subject}
            onChange={subjectTo}
            values={Object.fromEntries(people.map((v) => [v.id, v.name]))}
          />
        </Field>
        <Field label="资源" hint={existing ? '该对象已有相同授权或待审申请。' : ''}>
          <Text
            autoFocus
            value={resource}
            onChange={setResource}
            maxLength={80}
            placeholder="例如，匿名访谈记录"
          />
        </Field>
        <div className="grid2">
          <Field label="允许的动作">
            <Options
              value={scope}
              onChange={setScope}
              values={['A1 · 只读', 'A2 · 隔离测试', 'A3 · 提交草稿', 'A4 · 指定版本发布']}
            />
          </Field>
          <Field label="有效期">
            <Options
              disabled={targeted}
              value={targeted ? '仅一次' : until}
              onChange={setUntil}
              values={['本次会话', '仅一次', '24 小时']}
            />
          </Field>
        </div>
        {targeted && (
          <>
            <Field label="目标版本">
              <Text value={version} onChange={setVersion} maxLength={40} placeholder="例如，报告 v1.2" />
            </Field>
            <Field label="动作范围与依据">
              <Text
                multiline
                rows={2}
                value={parameters}
                onChange={describe}
                maxLength={300}
                placeholder="注明目标位置、可见受众、影响与复核记录"
              />
            </Field>
          </>
        )}
        <Note>申请只在当前工作空间内有效。高风险动作还需由其他审批人核对具体版本和影响范围。</Note>
      </div>
    </Dialog>
  )
}
function Permissions() {
  const { t, user, admin, viewer, id } = useApp()
  const safeTask = (g) => !g.taskId || canSeeTask(pick(t.tasks, g.taskId))
  const canManage = admin && !viewer
  const list = t.grants.filter(
    (g) => safeTask(g) && (admin || g.subject === user.id || g.requestedBy === user.id),
  )
  const target = list.find((g) => g.id === id)
  const [tab, select] = useState(id === 'audit' ? '操作记录' : '资源授权'),
    [q, search] = useState(target?.resource || ''),
    [filter, setFilter] = useState('全部'),
    [form, setForm] = useState(false)
  const rows = list.filter(
    (g) =>
      (filter === '全部' || g.status === filter) &&
      [g.resource, g.scope, person(t, g.subject).name].join('').includes(q.trim()),
  )
  const decide = (g, status) => {
    const revoke = status === '已撤销',
      approve = status === '已授权'
    const label = revoke ? '撤销授权' : approve ? '批准申请' : '拒绝申请'
    const impact = revoke
      ? '立即停止相关访问，仅依赖此授权的工作需要等待。已下载的文件或已执行的外部操作可能无法收回。'
      : approve
        ? '只对当前资源与期限生效，不扩大到小队中的其他成员。'
        : '拒绝后不可使用该资源，可修正后重新申请。'
    const details = g.parameters ? '\n' + g.version + ' · ' + g.parameters + '\n' : ''
    ask(
      label,
      person(t, g.subject).name +
        ' · ' +
        g.resource +
        ' · ' +
        g.scope +
        ' · ' +
        g.until +
        '。' +
        details +
        impact,
      () => {
        commit(
          (team) => {
            g.status = status
            g.decidedBy = user.id
            g.updated = now()
            const job = pick(team.tasks, g.taskId)
            if (job && active(job) && (revoke || approve)) {
              const related = job.nodes.filter(
                (n) => !n.done && (g.nodeId ? n.id === g.nodeId : n.assignee === g.subject),
              )
              for (const n of related) {
                if (revoke) {
                  n.block = '待授权'
                  n.cancelledGrant = g.id
                } else if (n.block === '待授权') {
                  delete n.block
                  delete n.cancelledGrant
                }
              }
              if (related.length && job.nodes.some((n) => !n.done && !n.block && !related.includes(n))) {
                if (!['已暂停', '待复核', '待验收'].includes(job.status)) launch(team, job)
              } else if (revoke) {
                job.approved = false
                job.status = '已阻塞'
                job.issue = '资源授权已撤销，请重新核准工作范围'
              } else if (job.status === '已阻塞') launch(team, job)
              changed(job, g.resource + ' · ' + status + '。已核对受影响的工作项', user.id)
            }
          },
          label + ' · ' + g.scope,
        )
        toast(status)
      },
      label,
      !approve,
    )
  }
  const logRecords = t.logs.filter((l) => admin || l.actor === user.id)
  const logs = logRecords
    .map((l) => {
      const restricted = t.tasks.some((j) => !canSeeTask(j) && l.text?.includes(j.title))
      const text = restricted ? '已隐藏受限任务内容' : l.text
      return { ...l, text }
    })
    .filter((l) => (filter === '全部' || l.actor === filter) && [l.text, l.time].join(' ').includes(q.trim()))
  const grantsTab = tab === '资源授权'
  return (
    <div className="stack">
      <div className="between wrap">
        <Tabs
          value={tab}
          onChange={(v) => {
            select(v)
            search('')
            setFilter('全部')
          }}
          items={['资源授权', '操作记录', '隐私规则']}
        />
        {grantsTab && !viewer && (
          <Btn icon={KeyRound} onClick={() => setForm(true)}>
            申请授权
          </Btn>
        )}
      </div>
      {tab === '隐私规则' ? (
        <div className="adm-stack">
          <Section title="可见范围">
            <dl className="adm-spec">
              <dt>当前身份</dt>
              <dd>
                {user.name} · {roles[user.role]}
              </dd>
              <dt>私有对话</dt>
              <dd>仅限获准参与者。工作空间管理员不能直接查看。</dd>
              <dt>机密工作</dt>
              <dd>正文、验证材料与发布记录仅对指定负责人和获准身份开放。</dd>
              <dt>审计记录</dt>
              <dd>普通成员仅查看自己的记录，受限任务标题按身份隐藏。</dd>
              <dt>原型存储</dt>
              <dd>数据保留在本浏览器，可通过演示菜单重置。请勿输入真实敏感内容。</dd>
            </dl>
          </Section>
          <Note>角色与授权状态仅用于本地模拟。生产数据隔离、到期执行、企业审计和删除策略尚未接入。</Note>
        </div>
      ) : (
        <>
          <div className="adm-toolbar">
            <Search
              value={q}
              onChange={search}
              placeholder={grantsTab ? '搜索资源或身份' : '搜索操作或时间'}
            />
            <Options
              label={grantsTab ? '按状态筛选' : '按操作者筛选'}
              value={filter}
              onChange={setFilter}
              values={
                grantsTab
                  ? ['全部', '待审批', '已授权', '已撤销', '已拒绝']
                  : {
                      全部: '全部身份',
                      ...Object.fromEntries(
                        t.members.filter((m) => admin || m.id === user.id).map((m) => [m.id, m.name]),
                      ),
                    }
              }
            />
          </div>
          {!admin && <Note>仅展示当前身份的记录。审批和撤权需由管理员操作。</Note>}
          <div>
            {grantsTab
              ? rows.map((g) => {
                  const needsOther = g.requestedBy === user.id && /^A[34]/.test(g.scope)
                  return (
                    <div key={g.id} className="adm-line">
                      <div className="adm-row-main">
                        <Avatar id={g.subject} size={32} />
                        <Info
                          title={g.resource}
                          desc={
                            <>
                              {person(t, g.subject).name + ' · ' + g.scope + ' · ' + g.until}
                              {g.parameters && (
                                <div>
                                  {g.version} · {g.parameters}
                                </div>
                              )}
                            </>
                          }
                        />
                      </div>
                      <div className="row wrap">
                        <Status value={g.status} />
                        {canManage && g.status === '待审批' && (
                          <>
                            {needsOther ? (
                              <span className="subtle">等待其他审批人</span>
                            ) : (
                              <>
                                <Btn size="sm" onClick={() => decide(g, '已拒绝')}>
                                  拒绝
                                </Btn>
                                <Btn size="sm" onClick={() => decide(g, '已授权')}>
                                  批准
                                </Btn>
                              </>
                            )}
                          </>
                        )}
                        {canManage && g.status === '已授权' && (
                          <Btn size="sm" onClick={() => decide(g, '已撤销')}>
                            撤权
                          </Btn>
                        )}
                        {g.taskId && (
                          <IconBtn
                            label="关联任务"
                            icon={ChevronRight}
                            onClick={() => openTeamTask(t.tasks.find((q) => q.id === g.taskId))}
                          />
                        )}
                      </div>
                    </div>
                  )
                })
              : logs.map((l) => (
                  <div key={l.id} className="adm-log">
                    <time>{l.time}</time>
                    <span className="subtle">{person(t, l.actor).name}</span>
                    <span>{l.text}</span>
                  </div>
                ))}
            {!(grantsTab ? rows : logs).length && (
              <Empty
                title={
                  q || filter !== '全部' ? '没有匹配的记录' : grantsTab ? '还没有授权' : '还没有操作记录'
                }
                icon={grantsTab ? KeyRound : History}
              />
            )}
          </div>
          <Note>当前工作空间 · 本地模拟记录。资源上游的真实访问权限尚未接入。</Note>
        </>
      )}
      {form && <GrantForm close={() => setForm(false)} />}
    </div>
  )
}

const serviceStatus = (team, s) => {
  const target = person(team, s.executor)
  if (s.type === '模板') return s.status
  return s.status === '已发布' && target.status !== '已启用' ? '不可用' : s.status
}
const nextVersion = (v) => {
  const [a, b] = String(v || '1.0').split('.')
  return a + '.' + (Number(b || 0) + 1)
}
function PublishForm({ service, close, source }) {
  const { t } = useApp()
  const live = [...t.bots, ...t.rooms].filter((x) => x.status === '已启用')
  const sourceObj = pick(live, source)
  const available = {
    team: [t],
    bot: t.bots.filter((x) => x.status === '已启用'),
    room: t.rooms.filter((x) => x.status === '已启用'),
    template: t.rooms.filter((x) => x.status === '已启用'),
  }
  const labels = { team: '工作空间', room: 'Team', bot: 'Bot', template: '模板' }
  const [d, set] = useState(
    service
      ? {
          ...service,
          version: nextVersion(service.version),
          kind:
            service.type === '小队' ? 'room' : Object.keys(labels).find((k) => labels[k] === service.type),
        }
      : {
          kind: sourceObj ? (sourceObj.members ? 'room' : 'bot') : 'team',
          target: sourceObj?.id || t.id,
          name: sourceObj?.name || t.name,
          executor: sourceObj?.id || t.main || live[0]?.id || '',
          input: '已脱敏的工作目标和材料摘要',
          output: '评审意见与建议',
          audience: 'Cimi Pack',
          description: sourceObj?.job || t.description || '',
          version: '1.0',
        },
  )
  const update = (k) => (v) => set({ ...d, [k]: v })
  const cancel = useDiscard(d, close)
  const target = (kind, id) => {
    const v = pick(available[kind], id)
    set({
      ...d,
      kind,
      target: id,
      name: v?.name || '',
      description: v?.job || v?.description || '',
      executor: kind === 'team' ? t.main || live[0]?.id || '' : id,
      audience: kind === 'template' ? '工作空间成员' : d.audience,
    })
  }
  const invalid =
    !d.name.trim() ||
    !d.description.trim() ||
    !pick(live, d.executor) ||
    !d.input.trim() ||
    !d.output.trim() ||
    t.services.some((s) => s.id !== service?.id && s.name === d.name.trim())
  const publish = () =>
    ask(
      '确认发布 v' + d.version,
      d.name +
        ' 将对 ' +
        d.audience +
        ' 开放。' +
        (d.kind === 'template'
          ? '仅公开配置，不复制私聊与资源授权。'
          : '调用者可以提交脱敏目标并查看获准结果，无权读取成员私聊或工作文件。') +
        (service ? '已有任务保留原版本。' : ''),
      () => {
        commit(
          (team) => {
            const data = { ...d, name: d.name.trim(), type: labels[d.kind], status: '已发布', updated: now() }
            if (service) Object.assign(service, data)
            else team.services.unshift({ ...data, id: uid() })
          },
          '发布' + labels[d.kind] + ' · ' + d.name + ' v' + d.version,
        )
        close()
      },
      '确认发布',
    )
  return (
    <Dialog
      title={service ? '发布新版本' : '发布与分享'}
      onClose={cancel}
      width={580}
      footer={<Actions close={cancel} onSave={publish} disabled={invalid} label="检查并发布" />}
    >
      <div className="stack">
        <div className="grid2">
          <Field label="发布类型">
            <Options
              disabled={!!service}
              value={d.kind}
              onChange={(kind) => target(kind, available[kind][0]?.id || '')}
              values={labels}
            />
          </Field>
          <Field label="来源对象">
            <Options
              disabled={!!service}
              value={d.target}
              onChange={(v) => target(d.kind, v)}
              values={Object.fromEntries(available[d.kind].map((v) => [v.id, v.name]))}
            />
          </Field>
        </div>
        {d.kind === 'team' && (
          <Field label="服务入口">
            <Options
              value={d.executor}
              onChange={update('executor')}
              values={Object.fromEntries(live.map((x) => [x.id, x.name]))}
            />
          </Field>
        )}
        <Field
          label="发布名称"
          hint={
            t.services.some((s) => s.id !== service?.id && s.name === d.name.trim()) ? '此名称已被占用。' : ''
          }
        >
          <Text maxLength={50} value={d.name} onChange={update('name')} />
        </Field>
        <Field label="用途">
          <Text multiline rows={2} maxLength={200} value={d.description} onChange={update('description')} />
        </Field>
        {d.kind !== 'template' && (
          <div className="grid2">
            <Field label="输入要求">
              <Text value={d.input} onChange={update('input')} />
            </Field>
            <Field label="输出格式">
              <Text value={d.output} onChange={update('output')} />
            </Field>
          </div>
        )}
        <Field label="授权受众">
          <Options
            value={d.audience}
            onChange={update('audience')}
            values={
              d.kind === 'template'
                ? ['工作空间成员']
                : ['Cimi Pack', 'Cimi One', '已授权工作空间', '工作空间成员']
            }
          />
        </Field>
        <Note>
          {!pick(live, d.executor)
            ? '请先启用可用的 Bot 或小队。'
            : 'v' +
              d.version +
              ' · ' +
              (d.kind === 'template'
                ? '仅复制成员组合和协作方式。'
                : 'A1 · 已授权只读。外部调用与发布均为本地模拟。')}
        </Note>
      </div>
    </Dialog>
  )
}

function CallForm({ service: s, close, onHistory }) {
  const { t, user } = useApp()
  const [complex, choose] = useState(false)
  const [question, write] = useState('能处理哪些材料？')
  const [budget, setBudget] = useState(40)
  const [result, answer] = useState(null)
  const invalid =
    Number(budget) < 1 || !Number.isInteger(Number(budget)) || Number(budget) > t.budget - t.spent
  const run = () => {
    if (!question.trim() || (complex && invalid)) return
    let call = {
      id: uid(),
      actor: user.id,
      serviceId: s.id,
      name: s.name,
      version: s.version,
      source: s.audience,
      question: question.trim(),
      time: now(),
    }
    commit(
      (team) => {
        if (complex) {
          const job = createTask(team, {
            title: question.trim(),
            source: s.audience + ' · ' + s.name,
            executor: s.executor,
            serviceId: s.id,
            external: s.audience,
            ref: s.name + ' v' + s.version,
            owner: user.id,
            criteria: s.output + '，附脱敏来源及复核记录。',
            budget: Number(budget),
            auth: 'A1',
          })
          call.taskId = job.id
        } else call.answer = '可接收' + s.input + '。交付内容为' + s.output + '，处理范围仅限提交的摘要。'
        team.calls.unshift(call)
      },
      '模拟调用 · ' + s.name + ' v' + s.version,
    )
    answer(call)
  }
  return (
    <Dialog
      title="模拟服务调用"
      onClose={close}
      footer={
        result ? (
          <>
            <Btn onClick={onHistory}>调用记录</Btn>
            {result.taskId ? (
              <Btn
                variant="primary"
                onClick={() => openTeamTask(t.tasks.find((q) => q.id === result.taskId))}
              >
                查看任务
              </Btn>
            ) : (
              <Btn variant="primary" onClick={close}>
                完成
              </Btn>
            )}
          </>
        ) : (
          <Actions
            close={close}
            onSave={run}
            label={complex ? '发起任务' : '提交问题'}
            disabled={!question.trim() || (complex && invalid)}
          />
        )
      }
    >
      <div className="stack">
        <Info title={s.name + ' · v' + s.version} desc={s.description} />
        <dl className="adm-spec">
          <dt>调用方</dt>
          <dd>{s.audience}</dd>
          <dt>执行入口</dt>
          <dd>{person(t, s.executor).name} · A1</dd>
          <dt>输入</dt>
          <dd>{s.input}</dd>
          <dt>交付</dt>
          <dd>{s.output}</dd>
        </dl>
        {result ? (
          <div className="notice">
            {result.answer || '已建立独立任务。调用方可查看进度和获准的交付结果。'}
          </div>
        ) : (
          <>
            <Tabs
              items={['直接问答', '委托任务']}
              value={complex ? '委托任务' : '直接问答'}
              onChange={(v) => {
                choose(v === '委托任务')
                write(v === '委托任务' ? '按主题整理本周匿名反馈并给出处理建议' : '能处理哪些材料？')
              }}
            />
            <Field label={complex ? '工作目标' : '提问'}>
              <Text multiline maxLength={120} rows={3} value={question} onChange={write} />
            </Field>
            {complex && (
              <Field
                label="任务预算（模拟点）"
                hint={
                  invalid
                    ? '预算需为正整数且不超过当前可用额度。'
                    : '可用 ' + Math.max(0, t.budget - t.spent) + ' 点'
                }
              >
                <Text type="number" min={1} value={budget} onChange={setBudget} />
              </Field>
            )}
            <Note>只共享上方输入。此处不向真实业务系统发送请求。</Note>
          </>
        )}
      </div>
    </Dialog>
  )
}

const partnerServices = [
  { id: 'out-redact', name: '隐私审阅 · 数据合规组', job: '核对材料中的个人字段，提交脱敏清单。' },
  { id: 'out-policy', name: '政策复核 · 业务支持组', job: '核对授权说明和可见范围，提交复核意见。' },
]
function Delegation({ job }) {
  const { t, user, viewer } = useApp()
  const prev = job.delegation
  const running = prev?.status === '执行中'
  const [target, setTarget] = useState(partnerServices[0].id)
  const [summary, write] = useState('')
  const [budget, setBudget] = useState(10)
  const current = pick(partnerServices, target)
  const left = Math.min(job.budget - job.spent, t.budget - t.spent)
  const duplicate = target === t.id || !!job.parentId
  const invalid = Number(budget) < 1 || !Number.isInteger(Number(budget)) || Number(budget) > left
  const submit = () =>
    ask(
      '委托专项检查',
      current.name + ' 将只收到上方摘要，预算上限 ' + budget + ' 点。仅依赖此结果的工作等待交接。',
      () => {
        commit(() => {
          if (prev) (job.delegationHistory ??= []).unshift(prev)
          job.delegation = {
            id: uid(),
            name: current.name,
            status: '执行中',
            summary: summary.trim(),
            budget: Number(budget),
            time: now(),
            depth: 1,
          }
          launch(t, job)
          changed(job, '向 ' + current.name + ' 委托专项检查，限共享手工填写的摘要', user.id)
        }, '发起跨团队委托')
      },
      '委托检查',
    )
  const settle = (status) => {
    const done = status === '已完成'
    const act = () => {
      commit((team) => {
        prev.status = status
        prev.result = done
          ? '审阅通过。仅保留匿名分组，已排除直接标识字段。'
          : status === '失败'
            ? '受邀方无法读取指定摘要，请缩小范围或更换服务。'
            : '本次专项检查已取消。'
        if (done) {
          const cost = Math.min(
            3,
            prev.budget,
            Math.max(0, t.budget - t.spent),
            Math.max(0, job.budget - job.spent),
          )
          job.spent += cost
          team.spent += cost
          launch(team, job)
        } else {
          launch(team, job)
        }
        changed(job, prev.name + ' · ' + status + ' · ' + prev.result, user.id)
      }, '专项委托 · ' + status)
    }
    if (done) act()
    else
      ask(
        status === '已取消' ? '取消专项委托' : '模拟交接失败',
        '依赖此交付的工作将等待处理。已完成的操作和产生的用量将保留。',
        act,
        status === '已取消' ? '取消委托' : '模拟失败',
        true,
      )
  }
  const available =
    !viewer &&
    (job.status === '执行中' || (job.status === '已阻塞' && ['已取消', '失败'].includes(prev?.status)))
  return (
    <div className="adm-columns">
      <div className="adm-stack">
        <Section
          title="跨团队委托"
          action={<Btn onClick={() => openTeamTask(t.tasks.find((q) => q.id === job.id))}>返回任务</Btn>}
        >
          <Info title={job.title} desc={person(t, job.executor).name + ' · ' + job.status} />
          {prev && (
            <div className="panel pad stack">
              <div className="between wrap">
                <b>{prev.name}</b>
                <Status value={prev.status} />
              </div>
              <p>{prev.summary}</p>
              <p className="subtle">
                预算 {prev.budget} 点 · {prev.time} · 第 1 层
              </p>
              {prev.result && <div className="notice">{prev.result}</div>}
              {running && !viewer && !terminal.includes(job.status) && (
                <div className="row wrap">
                  <Btn variant="primary" onClick={() => settle('已完成')}>
                    模拟交接
                  </Btn>
                  <Btn onClick={() => settle('失败')}>模拟失败</Btn>
                  <Btn variant="ghost" onClick={() => settle('已取消')}>
                    取消委托
                  </Btn>
                </div>
              )}
            </div>
          )}
          {!running && available && (
            <>
              <Field
                label="受邀服务"
                hint={
                  duplicate
                    ? '已阻止循环委托。当前工作空间不能将工作重新委托给自己，受邀方也不能继续转授。'
                    : current?.job
                }
              >
                <Options
                  value={target}
                  onChange={setTarget}
                  values={{
                    ...Object.fromEntries(partnerServices.map((p) => [p.id, p.name])),
                    [t.id]: t.name + ' · 当前工作空间（模拟循环）',
                  }}
                />
              </Field>
              <Field label="共享摘要" hint="仅下方文字会交给受邀方，不附加原任务、历史信息或任何文件。">
                <Text
                  multiline
                  rows={3}
                  value={summary}
                  onChange={write}
                  placeholder="写明需要专项检查的脱敏信息"
                />
              </Field>
              <Field
                label="专项预算（模拟点）"
                hint={invalid ? '超出当前任务可用预算。' : '原任务剩余 ' + left + ' 点，按实际消耗扣除。'}
              >
                <Text type="number" min={1} value={budget} onChange={setBudget} />
              </Field>
              <div>
                <Btn variant="primary" disabled={invalid || duplicate || !summary.trim()} onClick={submit}>
                  {prev ? '重新委托' : '发起委托'}
                </Btn>
              </div>
            </>
          )}
          {!running && !available && (
            <Note>只有执行中的任务或需要重新指派的任务，才可以发起新的专项委托。</Note>
          )}
        </Section>
      </div>
      <aside className="adm-stack">
        <Section title="委托边界">
          <dl className="adm-spec">
            <dt>执行身份</dt>
            <dd>受邀服务 · A1 只读</dd>
            <dt>递归限制</dt>
            <dd>最多 1 层</dd>
            <dt>失败处理</dt>
            <dd>原任务阻塞，等待重新指派</dd>
          </dl>
          <Note>独立工作空间与交接记录为本地模拟，不会向其他工作空间传输真实数据。</Note>
        </Section>
      </aside>
    </div>
  )
}
import { nativeHandoffs, TeamHandoffServices } from './live/TeamHandoff.jsx'
import { TaskAssistance } from './live/TeamHandoffHelpers.jsx'

function Services() {
  const { t, id, viewer } = useApp()
  if (!nativeHandoffs) return <ReviewServices />
  const job = pick(t.tasks, id)
  return (
    <div className="stack">
      {!job && !viewer && t.remoteId && <TaskAssistance key={t.remoteId} t={t} />}
      <TeamHandoffServices key={id} t={t} job={job} roomId={id} />
    </div>
  )
}

function ReviewServices() {
  const { t, user, admin, viewer, id } = useApp()
  const job = pick(t.tasks, id)
  const [tab, select] = useState('已发布入口')
  const [modal, show] = useState(() =>
    !viewer && admin && id && !job && person(t, id).status === '已启用'
      ? { kind: 'publish', source: id }
      : null,
  )
  const [q, search] = useState('')
  const close = () => show(null)
  const manage = admin && !viewer
  if (job)
    return canSeeTask(job) && !job.secret && admin ? (
      <Delegation job={job} />
    ) : (
      <Empty title="此任务不允许跨团队委托" description="仅管理员可委托非机密任务。" icon={LockKeyhole} />
    )
  const serviceToggle = (s) => {
    const stop = s.status === '已发布'
    const label = stop ? '撤销发布' : '重新发布'
    const jobs = t.tasks.filter((j) => j.serviceId === s.id && active(j))
    ask(
      label,
      stop
        ? '将阻止新调用，暂停 ' + jobs.length + ' 项仍在执行的工作。此前获准下载的副本可能仍会保留。'
        : '授权范围恢复至 ' + s.audience + '。已暂停任务需要重新检查授权。',
      () => {
        commit(
          (team) => {
            s.status = stop ? '已停用' : '已发布'
            if (stop)
              for (const j of jobs)
                if (j.status === '执行中') {
                  j.status = '已暂停'
                  j.issue = '来源服务已停用，请先核对新的执行授权。'
                  changed(j, j.issue, user.id)
                }
          },
          label + ' · ' + s.name,
        )
      },
      label,
      stop,
    )
  }
  const list = t.services.filter((s) =>
    [s.name, s.type, s.description, s.audience].join(' ').includes(q.trim()),
  )
  const eligible = t.tasks.filter(
    (j) =>
      admin &&
      !j.secret &&
      canSeeTask(j) &&
      (j.status === '执行中' || j.delegation) &&
      j.title.includes(q.trim()),
  )
  const history = t.calls.filter(
    (c) =>
      (admin || c.actor === user.id) &&
      (!c.taskId || canSeeTask(pick(t.tasks, c.taskId))) &&
      [c.name, c.source, c.question].join(' ').includes(q.trim()),
  )
  return (
    <div className="stack">
      <div className="between wrap">
        <Tabs
          value={tab}
          onChange={(v) => {
            select(v)
            search('')
          }}
          items={['已发布入口', '调用记录', '跨团队委托']}
        />
        {manage && (
          <Btn variant="primary" icon={Plus} onClick={() => show({ kind: 'publish' })}>
            新建发布
          </Btn>
        )}
      </div>
      <div className="adm-toolbar">
        <Search
          value={q}
          onChange={search}
          placeholder={tab === '跨团队委托' ? '搜索来源任务' : '搜索名称或调用方'}
        />
      </div>
      {tab === '已发布入口' ? (
        <div>
          {list.map((s) => (
            <div key={s.id} className="adm-line">
              <div className="adm-row-main">
                <Avatar id={s.executor} size={36} />
                <Info
                  title={s.name}
                  desc={s.type + ' · v' + s.version + ' · ' + s.audience + ' · ' + s.description}
                >
                  <Status value={serviceStatus(t, s)} />
                </Info>
              </div>
              <div className="row wrap">
                {!viewer &&
                  serviceStatus(t, s) === '已发布' &&
                  (s.type === '模板' ? (
                    <Btn
                      size="sm"
                      onClick={() => openModal('room', { template: pick(t.rooms, s.target), copy: true })}
                    >
                      使用模板
                    </Btn>
                  ) : (
                    <Btn size="sm" onClick={() => show({ kind: 'call', s })}>
                      模拟调用
                    </Btn>
                  ))}
                {manage && (
                  <>
                    <IconBtn icon={Pencil} label="发布新版本" onClick={() => show({ kind: 'publish', s })} />
                    <Btn variant="ghost" size="sm" onClick={() => serviceToggle(s)}>
                      {s.status === '已发布' ? '撤销发布' : '重新发布'}
                    </Btn>
                  </>
                )}
              </div>
            </div>
          ))}
          {!list.length && (
            <Empty
              title={q ? '没有匹配的入口' : '还没有服务入口'}
              icon={Blocks}
              description={manage ? '可以发布获准的工作空间、小队、Bot 或模板。' : '请联系工作空间管理员。'}
            />
          )}
        </div>
      ) : tab === '调用记录' ? (
        <div>
          {history.map((c) => {
            const j = pick(t.tasks, c.taskId)
            return (
              <div className="adm-line" key={c.id}>
                <Info
                  title={c.name + ' · v' + c.version}
                  desc={c.source + ' · ' + c.time + ' · ' + c.question}
                />
                {j ? (
                  <div className="row">
                    <Status value={j.status} />
                    <Btn size="sm" onClick={() => openTeamTask(t.tasks.find((q) => q.id === j.id))}>
                      查看任务
                    </Btn>
                  </div>
                ) : (
                  <span className="subtle">{c.answer}</span>
                )}
              </div>
            )
          })}
          {!history.length && (
            <Empty
              icon={History}
              title="还没有匹配的调用"
              description="在服务入口提交问题或委托任务后，可在这里查看调用结果。"
            />
          )}
        </div>
      ) : (
        <div>
          {eligible.map((j) => (
            <div key={j.id} className="adm-line">
              <Info
                title={j.title}
                desc={
                  j.delegation
                    ? j.delegation.name + ' · ' + j.delegation.status
                    : person(t, j.executor).name + ' · ' + j.status
                }
              />
              <Btn size="sm" onClick={() => go('services', j.id)}>
                {j.delegation ? '查看委托' : '专项委托'}
              </Btn>
            </div>
          ))}
          {!eligible.length && (
            <Empty
              title={admin ? '没有匹配的任务' : '当前身份无权委托'}
              icon={Network}
              description="管理员可以把执行中的非机密任务委托给已授权服务。"
            />
          )}
        </div>
      )}
      <Note>调用方仅能访问授权范围内的状态与结果。发布、调用与跨团队交接均在本地模拟。</Note>
      {modal?.kind === 'publish' && <PublishForm service={modal.s} source={modal.source} close={close} />}
      {modal?.kind === 'call' && (
        <CallForm
          service={modal.s}
          close={close}
          onHistory={() => {
            close()
            select('调用记录')
            search('')
          }}
        />
      )}
    </div>
  )
}

function Environments() {
  const { t, admin, viewer, user } = useApp()
  const local = t.tasks.filter((j) => ['本地', '混合'].includes(j.env) && canSeeTask(j) && active(j))
  const affected = local.filter((j) =>
    t.localOnline ? j.status === '执行中' : j.status === '等待中' && j.waitReason === '本地离线',
  )
  const changeState = () => {
    const on = !t.localOnline
    ask(
      on ? '模拟本地恢复连接' : '模拟本地断开连接',
      (on
        ? '将重新核对等待任务的预算和授权，满足条件后恢复。'
        : '正在本地执行的工作将进入等待，已写入的修改会保留。') +
        '当前可见的受影响任务有 ' +
        affected.length +
        ' 项。私有文件不会自动上传。',
      () => {
        commit(
          (team) => {
            team.localOnline = on
            team.localChanged = now()
            for (const j of team.tasks.filter((j) => ['本地', '混合'].includes(j.env))) {
              if (on && j.status === '等待中' && j.waitReason === '本地离线') {
                launch(team, j)
                changed(j, '本地恢复连接，重新检查执行条件 · ' + j.status, user.id)
              } else if (!on && j.status === '执行中') {
                setStatus(j, '等待中', '本地环境离线，等待重新连接。')
                j.waitReason = '本地离线'
                changed(j, '本地环境断开，保留已完成的工作。', user.id)
              }
            }
          },
          '模拟本地设备' + (on ? '上线' : '离线'),
        )
        toast(on ? '已重新核对待恢复工作' : '已暂停本地执行')
      },
      on ? '模拟上线' : '模拟离线',
      !on,
    )
  }
  const pending = t.grants.find(
    (g) => g.subject === user.id && g.resource === '合作方沙箱' && ['待审批', '已授权'].includes(g.status),
  )
  const request = () =>
    ask(
      '申请沙箱访问',
      '仅以当前身份申请 A1 只读范围，原始文件留在来源系统。',
      () => {
        commit(
          (team) =>
            team.grants.unshift({
              id: uid(),
              subject: user.id,
              resource: '合作方沙箱',
              scope: 'A1 · 只读',
              until: '本次会话',
              requestedBy: user.id,
              status: '待审批',
              updated: now(),
            }),
          '申请合作方沙箱访问',
        )
        toast('申请已转交管理员')
      },
      '提交申请',
    )
  return (
    <div className="adm-stack">
      <Section title="运行环境" action={<span className="subtle">模拟状态</span>}>
        <div className="adm-line">
          <div className="adm-row-main">
            <div className="adm-stamp">
              <Cloud size={22} />
            </div>
            <Info title="Cimi Harness · 云端" desc="可处理已授权的工作空间资料、对话摘要与公开引用。" />
          </div>
          <div className="row wrap">
            <Status value="在线" />
            {!viewer && (
              <Btn size="sm" onClick={() => openModal('task', { env: '云端' })}>
                新建云端任务
              </Btn>
            )}
          </div>
        </div>
        <div className="adm-line">
          <div className="adm-row-main">
            <div className="adm-stamp">
              <Laptop size={22} />
            </div>
            <Info
              title="Cimi Code 2.0 · 本地"
              desc={
                '本地文件保留在设备内，只允许经确认的成果交接。' +
                (t.localChanged ? '状态变更于 ' + t.localChanged : '')
              }
            />
          </div>
          <div className="row wrap">
            <Status value={t.localOnline ? '在线' : '离线'} />
            {!viewer && admin && (
              <Btn size="sm" onClick={changeState}>
                {t.localOnline ? '模拟离线' : '模拟上线'}
              </Btn>
            )}
            {!viewer && (
              <Btn size="sm" onClick={() => openModal('task', { env: '混合' })}>
                新建混合任务
              </Btn>
            )}
          </div>
        </div>
        <div className="adm-line">
          <div className="adm-row-main">
            <div className="adm-stamp">
              <Network size={22} />
            </div>
            <Info
              title="合作方沙箱"
              desc={
                pending?.status === '已授权'
                  ? '模拟授权已通过。合作方适配器未接入，暂不可执行。'
                  : '仅限授权身份查看脱敏摘要，禁止工作目录同步。'
              }
            />
          </div>
          <div className="row wrap">
            <Status value={pending?.status === '已授权' ? '不可用' : pending ? '待审批' : '待授权'} />
            {!viewer &&
              (!pending ? (
                <Btn size="sm" onClick={request}>
                  申请访问
                </Btn>
              ) : (
                <Btn size="sm" onClick={() => go('permissions')}>
                  查看授权
                </Btn>
              ))}
          </div>
        </div>
      </Section>
      <Section title="本地与混合工作">
        {local.map((j) => (
          <button
            key={j.id}
            className="adm-job"
            onClick={() => openTeamTask(t.tasks.find((q) => q.id === j.id))}
          >
            <Avatar id={j.executor} size={30} />
            <Info title={j.title} desc={j.issue || j.env + ' · ' + person(t, j.executor).name} />
            <Status value={j.status} />
            <ChevronRight size={16} />
          </button>
        ))}
        {!local.length && <p className="subtle">没有等待本地设备的工作。</p>}
      </Section>
      <Note>
        混合执行中，云端读取授权资料，本地处理私有文件。上线只恢复符合条件的工作，不提升授权。这里不会连接真实设备。
      </Note>
    </div>
  )
}

function BudgetForm({ close }) {
  const { t } = useApp()
  const [d, set] = useState({ budget: t.budget, maxSteps: t.maxSteps, maxParallel: t.maxParallel })
  const field = (key, label) => (
    <Field label={label}>
      <Text type="number" min={1} value={d[key]} onChange={(v) => set({ ...d, [key]: v })} />
    </Field>
  )
  const invalid = Object.values(d).some((v) => Number(v) < 1 || !Number.isInteger(Number(v)))
  const apply = () =>
    ask(
      '调整工作限制',
      '预算更改为 ' +
        d.budget +
        ' 模拟点。已消耗部分保留，达到新限制会阻止新的执行。已完成的外部操作不能撤回。',
      () => {
        commit(
          (team) => {
            for (const [key, value] of Object.entries(d)) team[key] = Number(value)
          },
          '更新预算与工作限制 · ' + d.budget + ' 模拟点',
        )
        close()
      },
      '确认调整',
    )
  return (
    <Dialog
      title="预算与执行限制"
      onClose={close}
      footer={<Actions close={close} onSave={apply} disabled={invalid} />}
    >
      <div className="stack">
        {field('budget', standalone ? '工作空间规划额度' : '工作空间预算上限（模拟点）')}
        <div className="grid2">
          {field('maxParallel', '最大并发工作数')}
          {field('maxSteps', '任务步骤与重试上限')}
        </div>
        {invalid ? (
          <p className="adm-risk">各项限制需为正整数。</p>
        ) : Number(d.budget) <= t.spent ? (
          <p className="adm-risk">预算已耗尽，调整后将无法开始新执行。</p>
        ) : null}
        <Note>现已使用 {t.spent} 点。额度只用于演示，未接入实际计费或调度系统。</Note>
      </div>
    </Dialog>
  )
}

function inRange(date, range) {
  if (!range || range === '全部时间') return true
  if (!date) return false
  const base = new Date()
  const d = new Date(base.getFullYear() + '-' + date.slice(0, 5) + 'T00:00:00')
  if (d > base) d.setFullYear(d.getFullYear() - 1)
  const days = range === '今天' ? 1 : range === '近 7 天' ? 7 : 30
  return base - d < days * 86400000
}

function Monitor() {
  const { t, viewer, admin } = useApp()
  const [budget, setBudget] = useState(false)
  const [tab, change] = useState(live ? '执行记录' : '运行活动')
  const [filter, choose] = useState('全部成员'),
    [q, search] = useState(''),
    [period, range] = useState('全部时间')
  const [explain, help] = useState(false)
  const visible = t.tasks.filter(canSeeTask)
  const [version, setVersion] = useState('全部版本')
  const used = t.spent,
    cap = t.budget,
    blocked = used >= cap
  const jobs = visible.filter(
    (j) =>
      (filter === '全部成员' || [j.executor, j.owner, ...j.nodes.map((n) => n.assignee)].includes(filter)) &&
      inRange(j.updated, period) &&
      (version === '全部版本' || 'v' + (j.policy?.version || '1.0') === version) &&
      [j.title, j.issue || '', ...j.events.map((e) => e.text)].join(' ').includes(q.trim()),
  )
  const errors = ['已阻塞', '失败', '等待中']
  const cases = jobs.filter((j) => errors.includes(j.status))
  const list = tab === '异常与恢复' ? cases : jobs
  const delivered = jobs.filter((j) => j.status === '已完成'),
    failed = jobs.filter((j) => j.status === '失败')
  const attempts = delivered.length + failed.length
  const pct = (a, b) => (b ? Math.round((100 * a) / b) + '%' : '未知')
  const stats = [
    [
      '目标交付成功率',
      pct(delivered.length, attempts),
      '已验收 ' +
        delivered.length +
        ' 项，失败 ' +
        failed.length +
        ' 项。取消 ' +
        jobs.filter((j) => j.status === '已取消').length +
        ' 项，单列。',
    ],
    [
      '每项有效交付消耗',
      delivered.length
        ? (jobs.reduce((sum, j) => sum + (j.spent || 0), 0) / delivered.length).toFixed(1) + ' 点'
        : '未知',
      '模拟消耗合计 ' +
        jobs.reduce((s, j) => s + (j.spent || 0), 0) +
        ' 点 / 已验收 ' +
        delivered.length +
        ' 项。',
    ],
    ['首次验收通过率', '未知', '首次通过数除以已首次提交数。现有记录缺少完整的首次提交标记。'],
    ['人工投入', '未知', '仅统计人主动处理的时间。尚未接入工时来源。'],
    ['自主解决率', '未知', '授权范围内无人工介入的解决数除以纳入问题数。尚无完整的问题记录。'],
  ]
  return (
    <div className="adm-stack">
      <Section
        title="工作空间消耗"
        action={
          admin &&
          !viewer && (
            <Btn icon={Pencil} size="sm" onClick={() => setBudget(true)}>
              调整预算
            </Btn>
          )
        }
      >
        <div className="adm-budget">
          <div className="meter-meta">
            <span>
              执行中{' '}
              <b>
                {visible.filter((j) => j.status === '执行中').length} / {t.maxParallel}
              </b>
            </span>
            <span>
              异常与等待 <b>{cases.length}</b>
            </span>
            <span>
              单任务步骤上限 <b>{t.maxSteps}</b>
            </span>
          </div>
          <div className="between wrap">
            <div className="row wrap">
              <strong>{used.toLocaleString()}</strong>
              <span className="subtle">/ {cap.toLocaleString()} 模拟点</span>
            </div>
            {blocked ? (
              <Status value="预算超限" />
            ) : (
              <span className="subtle">剩余 {(cap - used).toLocaleString()} 点</span>
            )}
          </div>
          <div
            className="adm-meter"
            role="meter"
            aria-label="预算消耗"
            aria-valuemin={0}
            aria-valuemax={cap}
            aria-valuenow={Math.min(cap, used)}
          >
            <span
              style={{
                width: Math.min((used * 100) / cap, 100) + '%',
                background: blocked ? 'var(--red)' : 'var(--blue)',
              }}
            />
          </div>
          <p className="subtle">
            最多并行 {t.maxParallel} 项工作 · 步骤与重试上限 {t.maxSteps} · 工作空间总额不随下方筛选变化
          </p>
        </div>
        {blocked && (
          <div role="alert" className="adm-risk">
            总额度已用尽。请调整工作空间预算，再重试受影响的任务。
          </div>
        )}
      </Section>
      <div className="stack">
        <div className="between wrap monitor-tabs">
          <Tabs
            value={tab}
            onChange={change}
            items={[...(live ? ['执行记录'] : []), '运行活动', '异常与恢复', '交付效能']}
          />
          <Btn icon={CircleHelp} variant="ghost" onClick={() => help(true)}>
            统计口径
          </Btn>
        </div>
        {tab === '执行记录' ? (
          <RuntimeActivity t={t} />
        ) : (
          <>
            <div className="adm-toolbar">
              <Search value={q} onChange={search} placeholder="搜索任务或事件" />
              <div className="adm-options">
                <Options
                  label="工作成员或小队"
                  value={filter}
                  onChange={choose}
                  values={{
                    全部成员: '全部成员与小队',
                    ...Object.fromEntries([...t.members, ...t.rooms, ...t.bots].map((x) => [x.id, x.name])),
                  }}
                />
                <Options
                  label="按协作版本筛选"
                  value={version}
                  onChange={setVersion}
                  values={['全部版本', ...new Set(visible.map((j) => 'v' + (j.policy?.version || '1.0')))]}
                />
                <Options
                  label="按更新时间筛选"
                  value={period}
                  onChange={range}
                  values={['全部时间', '今天', '近 7 天', '近 30 天']}
                />
              </div>
            </div>
            {tab === '交付效能' ? (
              <div>
                {stats.map(([k, v, d]) => (
                  <div className="adm-line" key={k}>
                    <Info title={k} desc={d} />
                    <strong>{v}</strong>
                  </div>
                ))}
              </div>
            ) : (
              <div>
                {list.map((j) => (
                  <button
                    className="adm-job"
                    key={j.id}
                    onClick={() => openTeamTask(t.tasks.find((q) => q.id === j.id))}
                  >
                    <Avatar id={j.executor} size={30} />
                    <Info title={j.title} desc={j.issue || j.events[0]?.text || person(t, j.executor).name} />
                    <div className="adm-job-info">
                      <Status value={j.status} />
                      <span className="subtle">{j.spent ?? '未知'} 点</span>
                      <time>{j.updated}</time>
                    </div>
                    <ChevronRight size={16} />
                  </button>
                ))}
                {!list.length && (
                  <Empty
                    title={tab === '异常与恢复' ? '没有匹配的异常工作' : '没有匹配的活动记录'}
                    icon={ShieldCheck}
                  />
                )}
              </div>
            )}
            <Note>
              基于当前身份可见的 {jobs.length} 项{live ? '' : '模拟'}
              任务，按最近更新时间筛选。记录缺失时显示未知，执行耗时与实际外部费用未接入。
            </Note>
          </>
        )}
      </div>
      {budget && <BudgetForm close={() => setBudget(false)} />}
      {explain && (
        <Dialog title="统计口径" onClose={() => help(false)}>
          <div className="stack">
            <p>
              筛选范围 · {t.name} · {period} · {jobs.length} 项可见工作
            </p>
            {stats.map(([k, v, d]) => (
              <Info key={k} title={k + ' · ' + v} desc={d} />
            ))}
            <Note>
              模拟点来自本地任务记录，工作空间累计用量包含此前活动。真实计费和生产效率数据尚未提供。
            </Note>
          </div>
        </Dialog>
      )}
    </div>
  )
}

export default function Admin() {
  const { page, t } = useApp()
  if (page === 'teams') return <TeamHub />
  const View =
    {
      settings: Settings,
      permissions: live && !seeded ? GovernancePermissions : Permissions,
      services: Services,
      environments: standalone ? ServiceStatus : Environments,
      monitor: live && !seeded ? GovernanceMonitor : Monitor,
    }[page] || Settings
  return (
    <Page
      title={page === 'settings' ? '设置' : adminLinks[page]}
      className="adm-page"
      actions={
        <Btn icon={Layers} variant="ghost" onClick={() => go('teams')}>
          工作空间管理
        </Btn>
      }
    >
      <AdminNav />
      <View key={t.id} />
    </Page>
  )
}
