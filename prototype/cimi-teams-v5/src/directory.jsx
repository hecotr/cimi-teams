import React, { useState } from 'react'
import { api, live, standalone } from './live/api'
import { canManageAgents, incomingInvitations, respondToTeamInvitation } from './live/directory'
import {
  ArrowRight,
  LayoutGrid,
  List,
  Archive,
  ChevronRight,
  ChevronDown,
  Copy,
  Play,
  Plus,
  Settings2,
  Star,
  BookOpen,
  History,
  Check,
  UploadCloud,
  Share2,
  ArrowLeft,
} from 'lucide-react'
import {
  Avatar,
  Avatars,
  Btn,
  Dialog,
  Field,
  Page,
  Search,
  Tabs,
  Status,
  Empty,
  IconBtn,
  Member,
  Picker,
} from './ui'
import {
  person,
  go,
  uid,
  now,
  useApp,
  commit,
  flushWorkbench,
  openModal,
  ask,
  toast,
  canSeeTask,
  strategies,
  addDiscussion,
  postToTeam,
} from './store'
import { isLive, isRoom, chatLink, canJoin, botVisible, fromHome } from './conversation'
import { AgentPicker, MemberSearch, Partners, changeMemberIds, findMember } from './chatV5People'
import './directory.css'

const toggle = (arr, value) => (arr.includes(value) ? arr.filter((k) => k !== value) : [...arr, value])
const labels = { bot: 'Bot', room: '团队' }

function canConfigure(t, room, x, admin) {
  if (room) return x ? x.canManage : admin
  return canManageAgents(t) && !x?.memberOnly && !x?.global && (!x || x.scope === 'private' || admin)
}

function DirectoryRow({ x, type }) {
  const { admin, t, viewer, user } = useApp()
  const room = type === 'room',
    active = isLive(x)
  const qs = t.tasks.filter((v) => v.executor === x.id && canSeeTask(v) && v.status === '执行中')
  const join = room && !canJoin(x, user.id)
  const invited = !live && room && x.invites?.includes(user.id)
  return (
    <div className="directory-row">
      <button
        className="directory-name"
        title={x.name}
        onClick={() => (active && !join ? go(chatLink(t, x.id), x.id) : openModal('details', { id: x.id }))}
      >
        <Avatar id={x.id} size={38} />
        <div className="grow">
          <strong>{x.name}</strong>
          {x.id === t.main && <small>Main Bot</small>}
          {x.temporary && <small>临时</small>}
          {x.scope === 'private' && <small>仅自己</small>}
          {x.local && <small>本地</small>}
          <p className="subtle">{x.job}</p>
        </div>
      </button>
      <div className="directory-meta">
        {!active ? (
          <Status value={x.status} />
        ) : room ? (
          <>
            <Avatars ids={x.members} />
            <small className="muted">
              {x.strategy} · {qs.length} 项执行中
            </small>
          </>
        ) : (
          <span className="subtle">{x.skills?.slice(0, 2).join(' · ') || x.env}</span>
        )}
      </div>
      <div className="row directory-actions">
        {!viewer && (
          <IconBtn
            icon={Star}
            className={x.fav ? 'fav' : ''}
            label={x.fav ? '取消收藏' : '收藏'}
            onClick={() => commit(() => (x.fav = !x.fav))}
          />
        )}
        <Btn onClick={() => openModal('details', { id: x.id })}>详情</Btn>
        {active && invited && !viewer ? (
          <>
            <Btn
              size="sm"
              onClick={() => commit(() => (x.invites = x.invites.filter((id) => id !== user.id)))}
            >
              拒绝
            </Btn>
            <Btn
              variant="primary"
              size="sm"
              onClick={() => {
                commit(() => {
                  x.invites = x.invites.filter((id) => id !== user.id)
                  x.members = [...new Set([...x.members, user.id])]
                  postToTeam(t, x.id, 'system', user.name + ' 已加入团队')
                }, '接受团队邀请 · ' + x.name)
                go('room', x.id)
              }}
            >
              接受邀请
            </Btn>
          </>
        ) : active && !join ? (
          <Btn onClick={() => go(chatLink(t, x.id), x.id)}>{room ? '公共讨论' : '开始对话'}</Btn>
        ) : (
          <Btn
            disabled={viewer || !(live ? canConfigure(t, room, x, admin) : admin)}
            onClick={() =>
              active
                ? openModal(type, { id: x.id })
                : commit(() => (x.status = '已启用'), '重新启用' + x.name)
            }
          >
            {active ? '管理成员' : '重新启用'}
          </Btn>
        )}
      </div>
    </div>
  )
}
export default function Directory() {
  const { page, t, viewer, id, user, admin } = useApp()
  const [cards, layout] = useState(false)
  const [q, search] = useState(''),
    [tab, select] = useState(
      page === 'bots' && id === 'drafts' ? '草稿' : page === 'rooms' && id === 'joined' ? '已加入' : '全部',
    )
  const bots = page === 'bots',
    type = bots ? 'bot' : 'room'
  const invites = live && !bots ? incomingInvitations(t) : []
  const visibleInvites = ['全部', '邀请'].includes(tab)
    ? invites.filter((i) => i.teamName.toLowerCase().includes(q.toLowerCase()))
    : []
  const [responding, setResponding] = useState('')
  const respond = async (invite, accept) => {
    setResponding(invite.id)
    try {
      await flushWorkbench()
      await respondToTeamInvitation(invite.id, accept)
      location.reload()
    } catch (error) {
      setResponding('')
      toast(error.message)
    }
  }
  const objects = bots
    ? t.bots
        .filter((b) => botVisible(b, user.id))
        .sort((a, b) => Number(b.id === t.main) - Number(a.id === t.main))
    : t.rooms
  const list = objects.filter(
    (x) =>
      (x.name + ' ' + x.job + ' ' + (x.skills || []).join(' ')).toLowerCase().includes(q.toLowerCase()) &&
      (tab === '已停用'
        ? !isLive(x)
        : isLive(x) &&
          (tab === '全部' ||
            (tab === '已加入' && canJoin(x, user.id)) ||
            (tab === '邀请' && x.invites?.includes(user.id)) ||
            (tab === '收藏' && x.fav) ||
            (tab === '临时团队' && x.temporary))),
  )
  const create = !viewer && (!live || canConfigure(t, !bots, null, admin))
  return (
    <Page
      title={bots ? 'Bots' : 'Teams'}
      className="v5-directory"
      desc={
        bots
          ? '选择一位专家单独对话，也可以直接委托任务。'
          : '每个 Team 有一个公共讨论区。创建任务后，在独立会话里跟进进度和成果。'
      }
      actions={
        !viewer && (
          <>
            {bots && (
              <Btn icon={UploadCloud} onClick={() => select('Agent Hub')}>
                引用已有 Agent
              </Btn>
            )}
            {create && (
              <Btn variant="primary" icon={Plus} onClick={() => openModal(type)}>
                {bots ? '添加 Bot' : '创建团队'}
              </Btn>
            )}
          </>
        )
      }
    >
      <div className="directory-tabs between wrap">
        <Tabs
          value={tab}
          onChange={select}
          items={[
            '全部',
            ...(!bots
              ? [
                  '已加入',
                  ...(invites.length || t.rooms.some((r) => r.invites?.includes(user.id)) ? ['邀请'] : []),
                ]
              : []),
            '收藏',
            ...(bots ? ['Agent Hub', '草稿'] : ['临时团队', '可用服务']),
            '模板',
            '已停用',
          ]}
        />
        {!['Agent Hub', '草稿', '可用服务'].includes(tab) && (
          <div className="row directory-tools">
            <Search
              value={q}
              onChange={search}
              placeholder={bots ? '搜索名称、职责或技能' : '搜索团队名称或用途'}
            />
            {tab !== '模板' && (
              <div className="view-control">
                <IconBtn label="列表视图" icon={List} aria-pressed={!cards} onClick={() => layout(false)} />
                <IconBtn
                  label="卡片视图"
                  icon={LayoutGrid}
                  aria-pressed={cards}
                  onClick={() => layout(true)}
                />
              </div>
            )}
          </div>
        )}
      </div>
      {visibleInvites.map((invite) => (
        <div className="list-row" key={invite.id}>
          <Avatar item={{ name: invite.teamName }} type="room" size={36} />
          <div className="grow">
            <strong>{invite.teamName}</strong>
            <p className="subtle">接受后可以查看团队公共讨论。</p>
          </div>
          <Btn size="sm" disabled={!!responding} onClick={() => respond(invite, false)}>
            拒绝
          </Btn>
          <Btn size="sm" disabled={!!responding} variant="primary" onClick={() => respond(invite, true)}>
            接受邀请
          </Btn>
        </div>
      ))}
      {tab === '可用服务' ? (
        <section className="stack">
          <div className="notice">
            查看可调用的团队服务和可见范围。已获准的团队也可以在成员面板中固定为常用协作团队。
          </div>
          <div>
            <Btn variant="primary" icon={Share2} onClick={() => go('services')}>
              查看服务目录
            </Btn>
          </div>
        </section>
      ) : tab === '草稿' ? (
        <section className="stack">
          {(t.botDrafts || [])
            .filter((a) => a.creator === user.id)
            .map((a) => (
              <div className="list-row" key={a.draftId}>
                <Avatar item={a} size={30} />
                <span className="grow">
                  {a.name || '未命名草稿'}
                  <small className="subtle"> · {a.updated}</small>
                </span>
                <Btn onClick={() => openModal('bot', { initial: a })}>继续编辑</Btn>
              </div>
            ))}
          {!t.botDrafts?.some((a) => a.creator === user.id) && (
            <Empty title="还没有草稿" description="创建 Bot 时可保存为私人草稿。" />
          )}
        </section>
      ) : tab === 'Agent Hub' ? (
        <AgentPicker />
      ) : tab === '模板' ? (
        <div className="stack">
          <div className="notice">复用工作空间已保存的配置。创建后再选择资源和权限。</div>
          {t.templates
            .filter((a) => a.kind === type)
            .filter((x) => (x.name + x.job).includes(q))
            .map((x) => (
              <div className="list-row" key={x.id || x.name}>
                <Avatar item={x} type={type} size={36} />
                <div className="grow">
                  <strong>{x.name}</strong>
                  <p className="subtle">
                    {x.job} · {x.origin || x.version}
                  </p>
                </div>
                {create && <Btn onClick={() => openModal(type, { template: x, copy: true })}>套用模板</Btn>}
              </div>
            ))}
          {tab === '模板' && !t.templates.some((a) => a.kind === type) && (
            <Empty title="暂无保存的模板" description="打开详情，将常用配置保存成模板。">
              <Btn onClick={() => select('全部')}>浏览全部</Btn>
            </Empty>
          )}
        </div>
      ) : (
        <div className={cards && list.length ? 'directory-cards' : 'directory-list'}>
          {list.map((x) => (
            <DirectoryRow key={x.id} x={x} type={type} />
          ))}
          {!list.length && !visibleInvites.length && (
            <Empty
              title={q ? '未找到匹配的内容' : '这里暂时没有' + (bots ? ' Bot' : '团队')}
              description={q ? '可以尝试其他关键词。' : '切换筛选条件，或创建新的成员。'}
            >
              <Btn
                onClick={() => {
                  select('全部')
                  search('')
                }}
              >
                查看全部
              </Btn>
            </Empty>
          )}
        </div>
      )}
    </Page>
  )
}

export function InfoDialog({ data, close }) {
  const { t, user, admin, viewer } = useApp()
  const x = person(t, data.id)
  const room = isRoom(t, x.id),
    type = room ? 'room' : 'bot',
    active = isLive(x)
  const manage = live
    ? canConfigure(t, room, x, admin)
    : admin || user.id === x.createdBy || user.id === x.owner
  const pending = t.tasks.filter(
    (q) => canSeeTask(q) && q.executor === x.id && !['已取消', '已完成'].includes(q.status),
  )
  const [versions, showVersions] = useState(false)
  const disable = () => {
    if (t.main === x.id) return toast('请先更换你的私人助理')
    ask(
      room ? '归档这个团队？' : '停用这位 Bot？',
      '新对话和任务将停止。' +
        (pending.length
          ? '仍有 ' + pending.length + ' 项工作，将暂停新的执行并保留已有证据。请在任务中心交接。'
          : '已有记录将保留。'),
      () => {
        commit(() => {
          x.status = room ? '已归档' : '已停用'
          pending.forEach((q) => {
            if (q.status === '执行中') {
              q.status = '已暂停'
              q.issue = '执行者停用，请交接后恢复。'
            }
          })
        }, x.name + ' 停用')
        close()
        go(type + 's')
      },
      room ? '归档' : '停用',
      true,
    )
  }
  return (
    <Dialog
      title={room ? 'Team 详情' : 'Bot 详情'}
      onClose={close}
      width={540}
      footer={
        <>
          {manage && !viewer && !x.local && !x.global && (
            <Btn variant="ghost" icon={Settings2} onClick={() => openModal(type, { id: x.id })}>
              {room ? '团队设置' : '编辑 Agent'}
            </Btn>
          )}
          {!viewer && active && <Btn onClick={() => openModal('task', { executor: x.id })}>委托任务</Btn>}
          {active && (!room || canJoin(x, user.id)) && (
            <Btn variant="primary" onClick={() => go(chatLink(t, x.id), x.id)}>
              {room ? '公共讨论' : '开始对话'}
            </Btn>
          )}
        </>
      }
    >
      <div className="stack">
        <div className="row">
          <Avatar id={x.id} size={48} />
          <div className="grow">
            <h2>{x.name}</h2>
            <p className="subtle">{x.job}</p>
          </div>
          <Status value={x.status} />
        </div>
        {room ? (
          <>
            <div className="row wrap">
              {x.members.map((id) => (
                <Member key={id} id={id} />
              ))}
            </div>
            <div className="notice">
              默认采用{x.strategy}，
              {x.leader ? '由' + person(t, x.leader).name + '协调。' : '未指定固定 Leader。'}
              {x.temporary ? '此团队临时使用。' : ''}
            </div>
          </>
        ) : (
          <>
            <div className="notice">{x.instructions || x.job}</div>
            <div className="subtle">
              {x.origin || 'Agent Hub'} · v{x.version} ·{' '}
              {x.providerCode || (x.env === '云端' ? 'Cimi Harness' : x.env)} · {x.auth || 'A1'}
              <p>Agent ID　{x.remoteId || x.agentId || x.id}</p>
              {x.local && <p>本地定义由 Cimi Code 维护，当前设备{t.localOnline ? '在线' : '离线'}。</p>}
            </div>
            <p>{x.skills?.join('　·　') || '未附加技能'}</p>
            <div className="row wrap">
              {t.rooms
                .filter((r) => r.members.includes(x.id))
                .map((r) => (
                  <Member key={r.id} id={r.id} />
                ))}
            </div>
          </>
        )}
        <button className="between notice" onClick={() => showVersions(!versions)}>
          版本与改进　v{x.version}
          <ChevronDown size={14} />
        </button>
        {versions && (
          <div>
            <strong>当前版本 · {x.job}</strong>
            {x.history?.length ? (
              x.history.map((h) => (
                <div className="list-row" key={h.version}>
                  <small>v{h.version}</small>
                  <span>
                    {h.job} · {h.strategy || h.instructions}
                  </span>
                </div>
              ))
            ) : (
              <p className="subtle">仅有初始版本</p>
            )}
          </div>
        )}
        {(live ? manage : admin || x.createdBy === user.id) && !viewer && (
          <div className="row wrap">
            <Btn size="sm" variant="ghost" onClick={() => go('evolution')}>
              改进记录
            </Btn>
            <Btn
              variant="ghost"
              size="sm"
              icon={Copy}
              onClick={() => openModal(type, { template: x, copy: true })}
            >
              复制
            </Btn>
            <Btn variant="ghost" size="sm" icon={BookOpen} onClick={() => saveTemplate(t, type, x)}>
              保存模板
            </Btn>
            <Btn variant="ghost" size="sm" icon={Share2} onClick={() => go('services', x.id)}>
              发布与分享
            </Btn>
            {active && !x.global && (
              <Btn variant="ghost" size="sm" icon={Archive} onClick={disable}>
                {room ? '归档' : '停用'}
              </Btn>
            )}
          </div>
        )}
      </div>
    </Dialog>
  )
}
function saveTemplate(t, type, x) {
  const { name, job, skills, instructions, strategy, members, version, leader, avatar } = x
  const saved = {
    name,
    job,
    skills,
    instructions,
    strategy,
    members,
    version,
    leader,
    avatar,
    kind: type,
    id: uid(),
  }
  commit(() => {
    const i = t.templates.findIndex((a) => a.name === name && a.kind === type)
    if (i >= 0) t.templates.splice(i, 1)
    t.templates.unshift(saved)
  }, '保存模板 ' + name)
  toast('已保存，可在' + (type === 'room' ? '全部 Teams' : '全部 Bot') + ' 的模板中复用')
}
const trialService = 'Teams 内置核算 · 本机 Teams 服务'

function DraftTrial() {
  const [text, setText] = useState('')
  const [answer, setAnswer] = useState('')
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  async function run() {
    if (busy || !text.trim()) return
    setBusy(true)
    setAnswer('')
    setError('')
    try {
      const result = await api('/agents:draft-trial', { method: 'POST', body: { text } })
      setAnswer(result.answer)
    } catch (e) {
      setError(e.status ? e.message : '试聊服务暂时不可用，明细已保留，请重试。')
    } finally {
      setBusy(false)
    }
  }
  return (
    <section className="stack" aria-label="草稿试聊">
      <Field label="试聊" hint="首行填写「门店,有效订单,退货单」或「订单号,支付流水号,支付状态」，每条明细另起一行。">
        <textarea
          aria-label="试聊明细"
          rows={4}
          maxLength={8192}
          placeholder="粘贴带表头的退货台账或支付流水"
          value={text}
          disabled={busy}
          onChange={(e) => {
            setText(e.target.value)
            setAnswer('')
            setError('')
          }}
        />
      </Field>
      <div className="row wrap">
        <Btn icon={Play} onClick={run} disabled={busy || !text.trim()}>
          {busy ? '核算中' : '开始试聊'}
        </Btn>
        <span className="subtle">仅用本次明细进行 Teams 内置核算，不读取指令或资源，不保存会话或发布配置。</span>
      </div>
      {error && <p role="alert" className="form-err">{error}</p>}
      {answer && (
        <div role="status" className="notice" style={{ whiteSpace: 'pre-wrap', overflowWrap: 'anywhere' }}>
          {answer}
        </div>
      )}
    </section>
  )
}

export function Builder({ name: type, data, close }) {
  const { t, user, admin, viewer } = useApp()
  const room = type === 'room',
    group = room ? 'rooms' : 'bots'
  const [saving, setSaving] = useState(false)
  const [pendingId, setPendingId] = useState(data.id)
  const x = t[group].find((i) => i.id === pendingId)
  const template = data.template || data.initial || {}
  const base = x || template
  const [method, methodTo] = useState(room || x || data.template || data.initial ? 'manual' : '')
  const [brief, describe] = useState('')
  const [sample, tryPrompt] = useState('请介绍一下你能完成的工作')
  const [section, setSection] = useState('基础信息')
  const [v, set] = useState(() => ({
    name: (base.name || '') + (data.copy && t[group].some((b) => b.name === base.name) ? ' 副本' : ''),
    job: base.job || '',
    version: x?.version || '1.0',
    avatar: base.avatar || base.id || (room ? 'room' : 'pm'),
    instructions: base.instructions || '',
    origin: base.origin || '',
    skills: base.skills || [],
    access: x?.access || (base.draftId ? base.access : []) || [],
    env: base.env || '云端',
    auth: x?.auth || 'A1',
    model: base.model || (standalone ? 'teams-calculator' : '通用模型'),
    scope: !room && live && (x || admin) ? base.scope || 'private' : 'private',
    memory: x?.memory || (base.draftId ? base.memory : '') || '仅当前会话',
    strategy: strategies.includes(base.strategy) ? base.strategy : '自动选择',
    partnerIds: x?.partnerIds || [],
    recruit: !!x?.recruit,
    createTemporary: !!x?.createTemporary,
    recruitLimit: x?.recruitLimit ?? 3,
    recruitBudget: x?.recruitBudget ?? 20,
    autoReview: x?.autoReview !== false,
    allowTrial: !!x?.allowTrial,
    trialLimit: x?.trialLimit ?? 3,
    trialBudget: x?.trialBudget ?? 10,
    trialScope: x?.trialScope || ['自测提醒'],
    members: [...new Set([...(base.members || []), ...(x?.invites || [])])].filter(
      (id) => findMember(t, id).name !== '未指定' && id !== t.main,
    ),
    leader: t.bots.some((b) => b.id === base.leader && b.id !== t.main && isLive(b)) ? base.leader : '',
    roles: base.roles || {},
    temporary: !!base.temporary,
    response: base.response || '保守',
  }))
  const [step, setStep] = useState(0),
    [error, fail] = useState(''),
    [test, tryRun] = useState(false)
  const update = (k, val) => {
    set((p) => ({ ...p, [k]: val }))
    fail('')
  }
  const field = (key, label, opts, placeholder = '') => (
    <Field label={label}>
      {opts ? (
        <select value={v[key]} onChange={(e) => update(key, e.target.value)}>
          {opts.map((a) => (
            <option key={a}>{a}</option>
          ))}
        </select>
      ) : (
        <input
          placeholder={placeholder}
          value={v[key]}
          onChange={(e) => update(key, e.target.value)}
          maxLength={key === 'name' ? 48 : live && key === 'model' ? 128 : 200}
        />
      )}
    </Field>
  )
  const manage = live
    ? canConfigure(t, room, x, admin)
    : !x || admin || x.owner === user.id || x.createdBy === user.id
  if (viewer || !manage || x?.local || x?.global)
    return (
      <Page title="没有配置权限" actions={<Btn onClick={close}>返回</Btn>}>
        <p>请联系定义维护者，或到 Cimi Code 管理本地定义。</p>
      </Page>
    )
  const valid = () => {
    if (!v.name.trim() || !v.job.trim()) return fail('请填写名称和' + (room ? 'Team 用途' : '专业职责'))
    if (!room && live && !v.model.trim()) return fail('请填写模型标识')
    if (t[group].some((a) => a !== x && a.name === v.name.trim())) return fail('名称已被使用，请换一个名称')
    if (room && !v.members.some((id) => !findMember(t, id).role && isLive(findMember(t, id))))
      return fail('请至少选择一位可用的 Bot')
    if (
      room &&
      v.leader &&
      (!v.members.includes(v.leader) || findMember(t, v.leader).role || !isLive(findMember(t, v.leader)))
    )
      return fail('Leader 必须是当前团队内可用的 Bot')
    if (room && v.strategy === 'Leader 协调' && !v.leader) return fail('当前模式需要选择一位 Leader Bot')
    if (room && v.allowTrial && (!v.trialScope.length || !v.trialLimit))
      return fail('请指定允许试用的类型和数量')
    if (
      x &&
      room &&
      x.members.some(
        (k) =>
          !v.members.includes(k) &&
          t.tasks.some(
            (q) =>
              q.executor === x.id &&
              !['已取消', '已完成'].includes(q.status) &&
              q.nodes?.some((n) => !n.done && n.assignee === k),
          ),
      )
    )
      return fail('移除的成员仍有工作，请先在任务图中交接相关节点')
    return true
  }
  const preview = () => {
    if (valid()) setStep(1)
  }
  const save = () => {
    const apply = async () => {
      const item = {
        ...v,
        name: v.name.trim(),
        job: v.job.trim(),
        status: x?.status || '已启用',
        fav: x?.fav ?? true,
        id: x?.id || uid(),
        version: x ? (Number(x.version) + 0.1).toFixed(1) : '1.0',
        createdBy: x?.createdBy || x?.owner || user.id,
        updated: now(),
      }
      if (!room) {
        delete item.members
        delete item.leader
        delete item.strategy
        item.origin = x?.origin || (live ? '工作空间' : 'Agent Hub')
        item.agentId = x?.agentId || item.id
        item.scope = x ? x.scope : live ? v.scope : 'private'
      } else {
        delete item.scope
        item.owner = x?.owner || x?.createdBy || user.id
        if (live && !x) item.canManage = true
      }
      if (x) item.history = [{ ...x, history: undefined }, ...(x.history || [])]
      commit(
        () => {
          if (room) Object.assign(item, changeMemberIds(t, v.members, user.id, x?.members || []))
          if (!room && base.draftId)
            t.botDrafts = (t.botDrafts || []).filter((d) => d.draftId !== base.draftId)
          if (x) Object.assign(x, item)
          else t[group].unshift(item)
          if (room) {
            const pub = addDiscussion(t, item.id)
            if (x && x.members) {
              pub.strategy = item.strategy
              pub.response = item.response
            }
            if (!live && data.shareText) postToTeam(t, item.id, user.id, data.shareText)
          }
        },
        (x ? '修改' : '创建') + labels[type] + ' ' + item.name,
      )
      if (live) {
        setPendingId(item.id)
        setSaving(true)
        try {
          await flushWorkbench()
        } catch (error) {
          fail(error.message)
          return
        } finally {
          setSaving(false)
        }
      }
      close()
      data.onCreated?.(x || item)
      if (live && room && data.shareText && fromHome(item.id, data.shareText)) return
      go(chatLink(t, item.id), item.id)
    }
    if (!saving && valid()) apply()
  }
  const skills = [
    ...new Set([
      '资料检索',
      '需求分析',
      '独立复核',
      ...t.assets.filter((a) => a.type === '技能' && a.status === '已发布').map((a) => a.title),
      ...v.skills,
    ]),
  ]
  const resourceList = t.assets.filter((a) => a.status === '已发布' && a.type !== '技能')
  const title = room
    ? x
      ? '团队设置'
      : '创建团队'
    : x
      ? '编辑 Agent'
      : !method
        ? '添加 Bot'
        : method === 'hub'
          ? '引用已有 Agent'
          : '创建 Bot'
  const teamBots = v.members.map((k) => findMember(t, k)).filter((b) => !b.role && isLive(b))
  const existing = !!x
  const gen = () => {
    const request = brief.trim()
    if (!request) return
    const dev = /代码|研发|开发|工程/.test(request)
    const name =
      request.match(/(?:叫做|叫|名称|名为)[「“]?([^\s，,。！」”]{2,20})/)?.[1] ||
      request
        .replace(/^(?:请)?(?:帮我)?(?:创建|组建|建个|新增|添加|我需要)?(?:一个|一位|一支)?(?:负责)?/, '')
        .split(/[，。,！]/)[0]
        .slice(0, 16)
    const picks = t.bots.filter((b) => b.id !== t.main && isLive(b) && botVisible(b, user.id))
    const preferred = dev
      ? ['arch', 'dev', 'qa']
      : /分析|数据/.test(request)
        ? ['data', 'pm']
        : ['pm', 'ux', 'arch']
    const ids = [
      ...new Set([
        ...picks.filter((b) => request.includes(b.name)).map((b) => b.id),
        ...preferred,
        ...picks.map((b) => b.id),
      ]),
    ]
      .filter((id) => picks.some((b) => b.id === id))
      .slice(0, 3)
    set({
      ...v,
      name,
      job: request.slice(0, 200),
      ...(room
        ? { members: ids, leader: '', strategy: '自动选择' }
        : {
            instructions: '专注于' + request + '。使用获准的材料，列出结论、依据和后续建议。',
            skills: dev ? ['需求分析', '独立复核'] : ['资料检索', '需求分析'],
          }),
    })
    methodTo('manual')
    fail('')
    describe('')
  }
  const draft = () => {
    const record = { ...v, creator: user.id, updated: now(), draftId: base.draftId || uid() }
    commit(() => {
      t.botDrafts = [record, ...(t.botDrafts || []).filter((a) => a.draftId !== record.draftId)]
    }, '保存个人 Agent 草稿')
    close()
    go('bots', 'drafts')
    toast('已保存到 Bots · 草稿，仅你可见')
  }
  const generate = (
    <div className="builder-prompt">
      <textarea
        placeholder={
          room
            ? '例如，组建 Cimi Teams 研发组，负责需求、开发和测试'
            : '例如，创建一位竞品研究专家，每周整理市场动态'
        }
        rows={2}
        value={brief}
        onChange={(e) => describe(e.target.value)}
      />
      <Btn icon={ArrowRight} disabled={!brief.trim()} onClick={gen}>
        生成草稿
      </Btn>
    </div>
  )
  const back = () => methodTo('')
  if (!room && (method === '' || method === 'hub' || method === 'prompt'))
    return (
      <Page
        title={title}
        desc="沿用 Agent 的身份、专业知识和执行配置。"
        className="v5-builder"
        actions={
          <Btn icon={ArrowLeft} onClick={method ? back : close}>
            返回
          </Btn>
        }
      >
        {!method ? (
          <div className="bot-options">
            {[
              ['prompt', '用一句话创建', '描述工作目标，生成一份可以继续编辑和试聊的草稿。', 'cimi'],
              ['hub', '从 Agent Hub 添加', '选择已有 Agent，或接入本地 Cimi Code 的 Bot。', 'data'],
              ['manual', '手动创建', '在 Agent Hub 创建流程中设置职责、技能和知识。', 'dev'],
            ].map(([id, name, desc, avatar]) => (
              <button key={id} onClick={() => methodTo(id)}>
                <Avatar item={{ avatar }} size={46} />
                <strong>{name}</strong>
                <p>{desc}</p>
                <ArrowRight size={18} />
              </button>
            ))}
          </div>
        ) : method === 'hub' ? (
          <AgentPicker close={close} />
        ) : (
          <div className="stack">
            <h3>希望这位 Bot 帮你做什么？</h3>
            {generate}
          </div>
        )}
      </Page>
    )
  const check = (key, name, desc) => (
    <label className="builder-check">
      <span className="grow">
        {name}
        <small>{desc}</small>
      </span>
      <input type="checkbox" checked={!!v[key]} onChange={(e) => update(key, e.target.checked)} />
    </label>
  )
  const number = (key, label, min = 0) => (
    <Field label={label}>
      <input
        type="number"
        value={v[key]}
        min={min}
        max={10000}
        step={1}
        onChange={(e) => update(key, Math.min(10000, Math.max(min, Math.floor(+e.target.value))))}
      />
    </Field>
  )
  const scope = (
    <div className="stack">
      <h3>{room ? '团队资源' : '专业知识与工具'}</h3>
      <p className="subtle">仅引用已有访问权限的资源。成员不会自动获得个人设备、资料或工具权限。</p>
      <div className="resource-choices">
        {resourceList.map((a) => (
          <button
            className="menu-row"
            key={a.id}
            aria-pressed={v.access.includes(a.id)}
            onClick={() => update('access', toggle(v.access, a.id))}
          >
            <BookOpen size={17} />
            <span className="grow">
              {a.title}
              <small>
                {a.type} · {a.source} · v{a.version}
              </small>
            </span>
            {v.access.includes(a.id) ? <Check size={15} /> : <Plus size={15} />}
          </button>
        ))}
      </div>
      {!resourceList.length && <p className="subtle">当前工作空间还没有可用资源。</p>}
      {field('auth', '授权上限 · A0 建议 / A1 只读 / A2 隔离执行', ['A0', 'A1', ...(admin ? ['A2'] : [])])}
    </div>
  )
  return (
    <Page
      title={title}
      className="v5-builder"
      desc={
        room
          ? x
            ? x.name
            : '创建后直接进入公共讨论。成员按任务需要参与。'
          : live
            ? '确认后保存到工作空间。个人创建的 Bot 默认仅自己可用。'
            : 'Agent Hub · 当前为本地模拟。个人创建的 Bot 默认仅自己可用。'
      }
      actions={
        <Btn
          icon={ArrowLeft}
          disabled={saving}
          onClick={
            step
              ? () => {
                  setStep(0)
                  tryRun(false)
                }
              : !room && !x && !data.initial && !data.template
                ? back
                : close
          }
        >
          {step ? '返回修改' : '返回'}
        </Btn>
      }
    >
      {!step ? (
        <div className="builder-layout">
          <section className="builder-fields stack">
            {room && (
              <Tabs
                items={['基础信息', '协作与资源', '成员与招募', '持续改进']}
                value={section}
                onChange={setSection}
              />
            )}
            {section === '基础信息' && (
              <>
                {room && !existing && generate}
                <div className="row">
                  {room ? (
                    <Avatar item={v} type="room" size={43} />
                  ) : (
                    <Picker
                      label={
                        <>
                          <Avatar item={v} size={42} />
                          <ChevronDown size={15} />
                        </>
                      }
                    >
                      {['cimi', 'ux', 'pm', 'arch', 'dev', 'data', 'dbot'].map((a) => (
                        <button key={a} onClick={() => update('avatar', a)}>
                          <Avatar item={{ avatar: a }} size={26} />
                          {person(t, a).name}
                        </button>
                      ))}
                    </Picker>
                  )}
                  <div className="grow">
                    {field(
                      'name',
                      room ? '团队名称' : 'Bot 名称',
                      null,
                      room ? '例如，产品体验团队' : '例如，竞品研究员',
                    )}
                  </div>
                </div>
                {field(
                  'job',
                  room ? '团队用途' : '专业职责',
                  null,
                  room ? '这支团队要完成什么工作？' : '擅长的工作和交付要求',
                )}
                {room ? (
                  <>
                    <MemberSearch
                      value={v.members}
                      onChange={(ids) => {
                        update('members', ids)
                        if (!ids.includes(v.leader)) update('leader', '')
                      }}
                    />
                    <div className="grid2">
                      {field('strategy', '默认协作模式', strategies)}
                      <Field label="Leader · 仅 Bot">
                        <select value={v.leader} onChange={(e) => update('leader', e.target.value)}>
                          <option value="">不指定</option>
                          {teamBots.map((a) => (
                            <option key={a.id} value={a.id}>
                              {a.name}
                            </option>
                          ))}
                        </select>
                      </Field>
                    </div>
                    {check('temporary', '临时团队', '完成这项工作后可以归档。')}
                  </>
                ) : (
                  <>
                    <Field label="专业指令">
                      <textarea
                        rows={3}
                        placeholder="工作边界、预期格式及例外处理"
                        value={v.instructions}
                        onChange={(e) => update('instructions', e.target.value)}
                      />
                    </Field>
                    {live && !x && admin && (
                      <Field label="Bot 可见范围">
                        <select value={v.scope} onChange={(event) => update('scope', event.target.value)}>
                          <option value="private">仅自己</option>
                          <option value="workspace">工作空间成员</option>
                        </select>
                      </Field>
                    )}
                    <div className="grid2">
                      {standalone ? <Field label="执行服务"><input readOnly value="Teams 内置核算" /></Field> : field(
                        'model',
                        live ? '模型标识' : '模型 · 模拟',
                        live ? null : ['通用模型', '分析模型', '代码模型'],
                      )}
                      {standalone ? <Field label="默认执行环境"><input readOnly value="本机 Teams 服务" /></Field> : field('env', '默认执行环境', ['云端', '本地', '混合'])}
                    </div>
                    {!standalone && v.env !== '云端' && !t.localOnline && (
                      <p className="notice">本地设备离线。执行时需要等待设备上线并核对授权。</p>
                    )}
                    <h3>技能</h3>
                    <div className="member-pick row wrap">
                      {skills.map((a) => (
                        <button
                          key={a}
                          aria-pressed={v.skills.includes(a)}
                          onClick={() => update('skills', toggle(v.skills, a))}
                        >
                          {v.skills.includes(a) && <Check size={13} />}
                          {a}
                        </button>
                      ))}
                    </div>
                    {field('memory', '记忆策略', ['仅当前会话', '使用经审核的团队经验', '允许私有记忆'])}
                    {scope}
                  </>
                )}
              </>
            )}
            {room && section === '协作与资源' && (
              <>
                {field('response', '发言规则', ['保守', '静默', '主动'])}
                <Field label="团队工作规范">
                  <textarea
                    rows={3}
                    value={v.instructions}
                    onChange={(e) => update('instructions', e.target.value)}
                    placeholder="约定适用范围、交付标准和需要人工确认的事项"
                  />
                </Field>
                {v.members.map((id) => (
                  <Field key={id} label={findMember(t, id).name + '的职责'}>
                    <input
                      value={v.roles[id] ?? findMember(t, id).job ?? ''}
                      onChange={(e) => update('roles', { ...v.roles, [id]: e.target.value })}
                    />
                  </Field>
                ))}
                {scope}
              </>
            )}
            {room && section === '成员与招募' && (
              <>
                <h3>常用协作团队</h3>
                <Partners value={v.partnerIds} change={(ids) => update('partnerIds', ids)} exclude={x?.id} />
                <h3>任务临时成员</h3>
                <p className="subtle">默认支持人工添加和 Bot 推荐，邀请前核对可共享的内容。</p>
                {check('recruit', '允许自主招募', '限已获准的已有 Bot，仅在当前任务中参与。')}
                {check(
                  'createTemporary',
                  '允许动态创建 Bot',
                  '缺少合适的现有专家时才创建。结束后回收临时权限。',
                )}
                {(v.recruit || v.createTemporary) && (
                  <div className="grid2">
                    {number('recruitLimit', '每个任务最多招募人数', 1)}
                    {number('recruitBudget', '额外预算上限（元）')}
                  </div>
                )}
              </>
            )}
            {room && section === '持续改进' && (
              <>
                {check('autoReview', '自动复盘', '在任务结束后整理有依据的改进建议。')}
                {check('allowTrial', '允许团队限量试用', '通过隔离评测后，只影响限定数量的新任务。')}
                {v.allowTrial && (
                  <>
                    <div className="row wrap member-pick">
                      {['自测提醒', '非强制提示', '报告展示'].map((a) => (
                        <button
                          key={a}
                          aria-pressed={v.trialScope.includes(a)}
                          onClick={() => update('trialScope', toggle(v.trialScope, a))}
                        >
                          {a}
                        </button>
                      ))}
                    </div>
                    <div className="grid2">
                      {number('trialLimit', '最多试用任务数', 1)}
                      {number('trialBudget', '额外预算上限（元）')}
                    </div>
                  </>
                )}
                <p className="notice">
                  试用到期自动恢复原规则。正式发布、修改强制检查或扩大授权需由有权者决定。
                </p>
                {existing && (
                  <Btn icon={History} onClick={() => go('evolution')}>
                    改进记录
                  </Btn>
                )}
              </>
            )}
          </section>
          <aside className="builder-summary stack">
            <small>{room ? '团队预览' : 'Agent 预览'}</small>
            <Avatar item={v} type={type} size={46} />
            <h2>{v.name || title}</h2>
            <p className="subtle">{v.job || '填写用途后可在这里预览'}</p>
            {room ? (
              <>
                <span>
                  {v.members.length} 位成员 · {teamBots.length} 位 Bot
                </span>
                <div className="row wrap">
                  {v.members.map((id) => (
                    <Avatar item={findMember(t, id)} key={id} size={26} />
                  ))}
                </div>
                <p>
                  {v.strategy} · {v.leader ? findMember(t, v.leader).name + ' 协调' : '无固定 Leader'}
                </p>
                <button className="menu-row" onClick={() => setSection('协作与资源')}>
                  <BookOpen size={15} />
                  <span className="grow">团队资源 · {v.access.length}</span>
                  <ChevronRight size={14} />
                </button>
              </>
            ) : (
              <p>
                {standalone ? trialService : (v.env === '云端' ? 'Cimi Harness' : v.env) + ' · ' + v.model} ·{' '}
                {v.skills.length} 项技能
              </p>
            )}
            <div className="subtle">保存前可试运行检查，私聊和个人权限不会随配置共享。</div>
          </aside>
        </div>
      ) : (
        <section className="builder-fields stack">
          <div className="row">
            <Avatar item={v} type={type} size={48} />
            <div className="grow">
              <h2>{v.name}</h2>
              <p>{v.job}</p>
            </div>
          </div>
          {room ? (
            <>
              <div className="row wrap">
                {v.members.map((id) => (
                  <span key={id} className="row">
                    <Avatar item={findMember(t, id)} size={21} />
                    {findMember(t, id).name}
                  </span>
                ))}
              </div>
              <p>
                {v.strategy} · {v.leader ? findMember(t, v.leader).name + ' 担任 Leader' : '无固定 Leader'} ·{' '}
                {v.partnerIds.length} 个常用协作团队
              </p>
              {v.members.some(
                (id) => findMember(t, id).role && id !== user.id && !x?.members.includes(id),
              ) && <p className="notice">新邀请的真人需接受后加入。你可以在成员面板查看等待中的邀请。</p>}
              {v.members.some((id) => findMember(t, id).scope === 'private') && (
                <p className="notice">确认后允许团队使用选中的私人 Bot。该 Bot 的个人记忆和历史不共享。</p>
              )}
              {x?.members.some((id) => !v.members.includes(id)) && (
                <p className="notice">
                  移除{' '}
                  {x.members
                    .filter((id) => !v.members.includes(id))
                    .map((id) => person(t, id).name)
                    .join('、')}
                  。后续访问将被回收，原任务保留历史记录。
                </p>
              )}
              <p>
                自主招募{v.recruit ? '已启用' : '已关闭'} · 动态创建{v.createTemporary ? '已启用' : '已关闭'}{' '}
                · {v.allowTrial ? '允许试用 ' + v.trialLimit + ' 个新任务' : '试用前确认'}
              </p>
            </>
          ) : (
            <>
              <p>
                {standalone ? trialService : v.model + ' · ' + v.env} · {v.memory}
              </p>
              <p>{v.skills.join('、') || '未附加技能'}</p>
            </>
          )}
          {v.instructions && <p>{v.instructions}</p>}
          <p>
            授权上限 {v.auth} ·{' '}
            {resourceList
              .filter((a) => v.access.includes(a.id))
              .map((a) => a.title)
              .join('、') || '未引用额外资源'}
          </p>
          {data.shareText && <blockquote>{data.shareText}</blockquote>}
          {!standalone && !room && (
            <Field label="试聊">
              <input
                value={sample}
                onChange={(e) => {
                  tryPrompt(e.target.value)
                  tryRun(false)
                }}
              />
            </Field>
          )}
          {standalone ? (
            room ? (
              <p className="notice">保存后可进入公共讨论提交真实数据，核对本次执行的记录与回复。当前服务支持退货率计算、支付对账和任务查询。</p>
            ) : (
              <DraftTrial />
            )
          ) : (
            <div>
              <Btn icon={Play} onClick={() => tryRun(true)}>
                {room ? '试运行配置' : '开始试聊'}
              </Btn>
            </div>
          )}
          {!standalone && test && (
            <div className="notice">
              本地模拟 ·{' '}
              {v.env !== '云端' && !t.localOnline
                ? '设备离线，等待恢复'
                : room
                  ? '可由' + teamBots.map((a) => a.name).join('、') + '按' + v.strategy + '协作'
                  : '关于「' +
                    sample +
                    '」，我的职责是' +
                    v.job +
                    '。我可以使用' +
                    (v.skills.join('、') || '本次提供的资料') +
                    '来处理。'}
              未调用真实服务。
            </div>
          )}
        </section>
      )}
      <footer className="builder-footer between wrap">
        {error ? (
          <p className="form-err" role="alert">
            {error}
          </p>
        ) : (
          <p className="subtle">{step ? '预览并确认影响范围' : '填写基础信息后，其他选项可稍后调整。'}</p>
        )}
        <div className="row wrap">
          {!step && !room && !x && (
            <Btn onClick={draft} variant="ghost">
              保存草稿
            </Btn>
          )}
          {!!step && admin && (
            <Btn variant="ghost" onClick={() => saveTemplate(t, type, v)}>
              保存模板
            </Btn>
          )}
          <Btn
            disabled={saving}
            onClick={
              step
                ? () => {
                    setStep(0)
                    tryRun(false)
                  }
                : close
            }
          >
            {step ? '返回修改' : '取消'}
          </Btn>
          <Btn variant="primary" disabled={saving} onClick={step ? save : preview}>
            {saving
              ? '正在保存'
              : step
                ? x
                  ? '保存新版本'
                  : room
                    ? '确认创建'
                    : '确认创建 Bot'
                : '预览配置'}
          </Btn>
        </div>
      </footer>
    </Page>
  )
}
