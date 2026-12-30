import React, { useState } from 'react'
import { Check, ChevronRight, Plus, X, Plug, Settings2 } from 'lucide-react'
import { useApp, person, now, commit, go, toast, postToTeam, openModal, flushWorkbench } from './store'
import { live, seeded } from './live/api'
import { PinnedPartners } from './live/TeamHandoffConsult.jsx'
import { availableAgents, canManageAgents } from './live/directory'
import { Avatar, Btn, Search, Tabs, IconBtn, Status } from './ui'
import { isLive, canJoin, botVisible } from './conversation'

export const catalog = [
  ['顾客研究员', '设计访谈提纲，汇总调研结果', 'ux', ['访谈设计', '用户研究']],
  ['数据建模师', '评估数据库方案和查询效率', 'data', ['数据库设计', '性能评估']],
  ['交付审核员', '独立检查交付证据和验收条件', 'pm', ['证据复核', '交付检查']],
  ['技术文档编辑', '撰写功能文档和接入说明', 'dev', ['文档编写', '技术校对']],
  ['无障碍体验专家', '检查键盘操作与屏幕阅读器兼容性', 'ux', ['键盘测试', '可访问性']],
  ['Code Review Bot', '检查本地仓库中的代码变更', 'dev', ['代码评审', '差异对比'], true],
  ['本地测试 Bot', '在已授权的项目内运行测试', 'qa', ['测试执行', '回归验证'], true],
].map(([name, job, avatar, skills, local], i) => {
  const id = local ? 'local-cimicode-' + i : 'hub-agent-' + i
  return {
    id,
    agentId: id,
    name,
    job,
    avatar,
    skills,
    local: !!local,
    env: local ? '本地' : '云端',
    version: '1.' + (i + 1),
    status: '已启用',
    auth: 'A1',
    origin: local ? 'Cimi Code · 本地设备' : 'Agent Hub',
    instructions: '根据获准的资料' + job + '，明确给出可复核的证据。',
  }
})
function choices(t) {
  if (!live) return catalog
  const agents = availableAgents(t)
  if (
    seeded &&
    canManageAgents(t) &&
    ['owner', 'admin'].includes(t.members.find((m) => m.id === 'me')?.role)
  ) {
    agents.push(...catalog.filter((a) => !t.bots.some((b) => b.id === a.id)))
  }
  return agents
}

export function addAgent(t, agent, owner) {
  let existing = t.bots.find((b) => b.id === agent.id)
  if (existing) return existing
  const item = { ...agent, createdBy: owner, updated: now(), fav: true }
  t.bots.unshift(item)
  return item
}
export function findMember(t, key) {
  const p = person(t, key)
  if (p.name === '未指定') return choices(t).find((a) => a.id === key) || p
  return p
}
export function changeMemberIds(t, ids, owner, previous = []) {
  // Only agents are available immediately. New human collaborators decide on their own behalf.
  const members = [],
    invites = []
  for (const key of ids) {
    const x = findMember(t, key)
    if (x.role && !previous.includes(key) && key !== owner) {
      invites.push(key)
      continue
    }
    if (x.role || isLive(x)) {
      if (!x.role) addAgent(t, x, owner)
      members.push(key)
    }
  }
  return { members, invites }
}
export function MemberSearch({ value, onChange, compact = false }) {
  const { t, user } = useApp()
  const [tab, choose] = useState('全部'),
    [query, search] = useState('')
  const available = [
    ...t.members.filter((m) => m.role !== 'viewer'),
    ...t.bots.filter((b) => isLive(b) && botVisible(b, user.id) && b.id !== t.main),
    ...choices(t).filter((a) => !t.bots.some((b) => b.id === a.id)),
  ]
  const matches = available.filter(
    (a) =>
      (tab === '全部' ||
        (tab === '真人'
          ? a.role
          : tab === 'Bot'
            ? !a.role
            : tab === '本地'
              ? a.local
              : a.origin === 'Agent Hub')) &&
      [a.name, a.job, ...(a.skills || [])].join(' ').toLowerCase().includes(query.trim().toLowerCase()),
  )
  const toggle = (id) => onChange(value.includes(id) ? value.filter((a) => a !== id) : [...value, id])
  return (
    <section className="member-search stack">
      <div className="between">
        <strong>成员 · {value.length}</strong>
        {!compact && <small className="subtle">管理员 {user.name} 可不参与执行</small>}
      </div>
      {value.length > 0 && (
        <div className="row wrap selected-people">
          {value.map((id) => {
            const a = findMember(t, id)
            return (
              <button key={id} onClick={() => toggle(id)} title={'移除' + a.name}>
                <Avatar item={a} size={19} />
                {a.name}
                <X size={13} />
              </button>
            )
          })}
        </div>
      )}
      <Search
        value={query}
        onChange={search}
        placeholder={compact ? '搜索成员或专业能力' : '搜索真人、Bot、Agent Hub 或本地能力'}
      />
      <Tabs items={['全部', '真人', 'Bot', 'Agent Hub', '本地']} value={tab} onChange={choose} />
      <div className="catalog-scroll">
        {matches.map((a) => (
          <button
            type="button"
            key={a.id}
            aria-pressed={value.includes(a.id)}
            disabled={a.local && !t.localOnline && !value.includes(a.id)}
            onClick={() => toggle(a.id)}
          >
            <Avatar item={a} size={28} />
            <span className="grow">
              <strong>{a.name}</strong>
              <small className="truncate">
                {a.local && !t.localOnline
                  ? '本地设备离线'
                  : a.role
                    ? '真人 · ' + a.job
                    : (a.origin || 'Bot') + ' · ' + a.job}
              </small>
            </span>
            {value.includes(a.id) ? <Check size={16} /> : <Plus size={16} />}
          </button>
        ))}
        {!matches.length && <p className="subtle">没有匹配成员，试试按能力搜索。</p>}
      </div>
      {tab === '本地' && !t.localOnline && <p className="subtle">需要在设置中连接设备后才能邀请本地 Bot。</p>}
    </section>
  )
}

export function Partners({ value, change, exclude }) {
  const { t, user } = useApp()
  const [query, search] = useState('')
  const options = t.rooms.filter(
    (r) =>
      r.id !== exclude &&
      isLive(r) &&
      canJoin(r, user.id) &&
      [r.name, r.job].join(' ').includes(query.trim()),
  )
  return (
    <div className="stack partners-list">
      <Search value={query} onChange={search} placeholder="搜索可联系的团队" />
      {options.map((r) => (
        <button
          className="menu-row"
          key={r.id}
          aria-pressed={value.includes(r.id)}
          onClick={() => change(value.includes(r.id) ? value.filter((a) => a !== r.id) : [...value, r.id])}
        >
          <Avatar id={r.id} size={28} />
          <span className="grow">
            {r.name}
            <small className="subtle">{r.job}</small>
          </span>
          {value.includes(r.id) ? <Check size={16} /> : <Plus size={16} />}
        </button>
      ))}
      {!options.length && <p className="subtle">没有匹配的团队。</p>}
      <p className="subtle">固定后可用 @ 直接联系。只共享每次确认的内容，双方仍独立管理成员和资料。</p>
    </div>
  )
}

export function TeamRoster({ x, mention }) {
  const { t, admin, user, viewer } = useApp()
  const [panel, edit] = useState('')
  const [members, select] = useState([])
  const [partners, setPartners] = useState([])
  const manage = !viewer && (live ? x.canManage : admin || x.createdBy === user.id || x.owner === user.id)
  const [saving, setSaving] = useState(false)
  function start(mode) {
    select([...x.members, ...(x.invites || [])])
    setPartners(x.partnerIds || [])
    edit(mode)
  }
  async function finish() {
    if (!manage || saving) return
    if (panel === '成员') {
      if (!members.some((m) => !findMember(t, m).role && isLive(findMember(t, m))))
        return toast('请至少保留一位可用的 Bot')
      if (x.leader && !members.includes(x.leader)) return toast('请在团队设置中更换 Leader 后再移除')
      if (
        t.tasks.some(
          (q) =>
            q.executor === x.id &&
            !['已取消', '已完成'].includes(q.status) &&
            q.nodes?.some((n) => !n.done && x.members.includes(n.assignee) && !members.includes(n.assignee)),
        )
      )
        return toast('移除前请先交接正在执行的工作')
      commit(() => {
        Object.assign(x, changeMemberIds(t, members, user.id, x.members))
        postToTeam(t, x.id, 'system', '团队成员已更新。新邀请的真人接受后加入。')
      }, '更新团队成员 · ' + x.name)
    } else
      commit(() => {
        x.partnerIds = partners
      }, '更新常用协作团队 · ' + x.name)
    if (live) {
      setSaving(true)
      try {
        await flushWorkbench()
      } catch (error) {
        toast(error.message)
        return
      } finally {
        setSaving(false)
      }
    }
    edit('')
  }
  const outgoing = x.members.filter((m) => !members.includes(m))
  if (panel && manage)
    return (
      <div className="stack">
        {panel === '成员' ? (
          <>
            <MemberSearch value={members} onChange={select} compact />
            <p className="subtle">新增的 Bot 会成为固定成员，真人需接受邀请。独立任务和设备仍按范围授权。</p>
            {outgoing.length > 0 && (
              <p className="notice">
                {outgoing.map((id) => person(t, id).name).join('、')}{' '}
                将离开团队，停止读取公共讨论。未完成工作需先交接。
              </p>
            )}
          </>
        ) : (
          <Partners value={partners} change={setPartners} exclude={x.id} />
        )}
        <div className="row">
          <Btn disabled={saving} onClick={() => edit('')}>
            取消
          </Btn>
          <Btn variant="primary" disabled={saving} onClick={finish}>
            {saving ? '正在保存' : panel === '成员' ? '确认更新成员' : '保存常用团队'}
          </Btn>
        </div>
      </div>
    )
  return (
    <section className="team-roster stack">
      <div className="between">
        <h3>固定成员 · {x.members.length}</h3>
        {manage && (
          <Btn size="sm" icon={Plus} onClick={() => start('成员')}>
            添加成员
          </Btn>
        )}
      </div>
      <div>
        {x.members.map((id) => {
          const a = person(t, id)
          return (
            <div className="list-row" key={id}>
              <Avatar id={id} size={28} />
              <span className="grow">
                <strong>{a.name}</strong>
                {x.leader === id && <small className="leader-tag">Leader</small>}
                <small className="truncate subtle">{x.roles?.[id] || a.job}</small>
              </span>
              {!viewer && id !== user.id && (
                <Btn size="sm" variant="ghost" onClick={() => mention(a)}>
                  @
                </Btn>
              )}
              {!a.role && (
                <IconBtn icon={ChevronRight} label={'与' + a.name + '私聊'} onClick={() => go('bot', a.id)} />
              )}
            </div>
          )
        })}
        {x.invites?.map((id) => (
          <div key={id} className="list-row">
            <Avatar id={id} size={28} />
            <span className="grow">{person(t, id).name}</span>
            <Status value="待接受" />
          </div>
        ))}
      </div>
      {live && !seeded ? (
        <PinnedPartners t={t} room={x} mention={mention} />
      ) : (
        <>
          <div className="between">
            <h3>常用协作团队</h3>
            {manage && (
              <Btn size="sm" icon={Plus} onClick={() => start('团队')}>
                添加协作团队
              </Btn>
            )}
          </div>
          {x.partnerIds
            ?.filter((id) => isLive(person(t, id)))
            .map((id) => (
              <button key={id} className="menu-row" disabled={viewer} onClick={() => mention(person(t, id))}>
                <Avatar id={id} size={27} />
                <span className="grow">{person(t, id).name}</span>
                <span className="subtle">@ 咨询</span>
              </button>
            ))}
          {!x.partnerIds?.length && <p className="subtle">固定后可用 @ 联系，无需让对方加入团队。</p>}
        </>
      )}
      {manage && (
        <Btn icon={Settings2} onClick={() => openModal('room', { id: x.id })}>
          团队设置
        </Btn>
      )}
    </section>
  )
}

export function AgentPicker({ close }) {
  const { t, user, viewer } = useApp()
  const [q, change] = useState(''),
    [tab, select] = useState('Agent Hub')
  const [adding, setAdding] = useState('')
  const workspaceBots = live
    ? t.bots.filter((b) => b.remoteId && !b.global && b.scope !== 'private' && isLive(b))
    : []
  const list = [...workspaceBots, ...choices(t)].filter(
    (a) =>
      (tab === '本地 Cimi Code' ? a.local : !a.local) &&
      [a.name, a.job].join(' ').toLowerCase().includes(q.trim().toLowerCase()),
  )
  return (
    <div className="stack">
      <Tabs items={['Agent Hub', '本地 Cimi Code']} value={tab} onChange={select} />
      <Search value={q} onChange={change} placeholder="搜索 Agent 名称、职责" />
      {tab === '本地 Cimi Code' && !t.localOnline && (
        <div className="notice between wrap">
          本地设备离线
          <Btn onClick={() => go('environments')} icon={Plug}>
            设备与连接
          </Btn>
        </div>
      )}
      {list.map((a) => {
        const existing = t.bots.find((b) => b.id === a.id)
        return (
          <div className="list-row" key={a.id}>
            <Avatar item={a} size={33} />
            <span className="grow">
              <strong>{a.name}</strong>
              <p className="subtle">
                {a.job} · v{a.version}
                {live && !a.remoteId && ' · 示例模板'}
              </p>
            </span>
            <Btn
              disabled={viewer || !!adding || (!existing && a.local && !t.localOnline)}
              onClick={async () => {
                if (!existing) commit(() => addAgent(t, a, user.id), '引用 ' + a.origin + ' · ' + a.name)
                if (live) {
                  setAdding(a.id)
                  try {
                    await flushWorkbench()
                  } catch (error) {
                    toast(error.message)
                    return
                  } finally {
                    setAdding('')
                  }
                }
                close?.()
                if (existing && !isLive(existing)) openModal('details', { id: a.id })
                else go('bot', a.id)
              }}
            >
              {adding === a.id ? '正在添加' : existing ? '打开' : '添加'}
            </Btn>
          </div>
        )
      })}
      {!list.length && <p className="subtle">没有匹配的 Agent。</p>}
      <p className="subtle">
        按来源与 Agent ID 引用同一份定义。不会复制私有记忆和工具权限。
        {!live && '当前为本地模拟。'}
        {seeded && canManageAgents(t) && '添加示例模板会在工作空间中创建 Agent 定义。'}
      </p>
    </div>
  )
}
