import React, { useState } from 'react'
import {
  ArrowRight,
  Archive,
  ChevronRight,
  ChevronDown,
  Copy,
  Play,
  Plus,
  Settings2,
  UsersRound,
  Star,
  BookOpen,
  PanelRight,
  History,
  Check,
  CirclePlus,
  CircleStop,
  UploadCloud,
  Share2,
  FileText,
  BadgeCheck,
  ArrowLeft,
  UserPlus,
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
  openModal,
  ask,
  toast,
  canSeeTask,
  strategies,
  addDiscussion,
  postToTeam,
} from './store'
import { isLive, isRoom, chatLink } from './conversation'
import './directory.css'

const imports = [
  ['顾客研究员', '设计访谈提纲，汇总调研结果', 'ux', ['访谈设计', '用户研究']],
  ['数据建模师', '评估数据库方案和查询效率', 'data', ['数据库设计', '性能评估']],
  ['交付审核员', '独立检查交付证据和验收条件', 'pm', ['证据复核', '交付检查']],
  ['技术文档编辑', '撰写功能文档和接入说明', 'dev', ['文档编写', '技术校对']],
].map(([name, job, avatar, skills], i) => ({
  name,
  job,
  avatar,
  skills,
  origin: 'Agent Hub · v1.' + (i + 1),
}))
const toggle = (arr, value) => (arr.includes(value) ? arr.filter((k) => k !== value) : [...arr, value])
const labels = { bot: 'Bot', room: '小队' }
function DirectoryRow({ x, type }) {
  const { admin, t, viewer, user } = useApp()
  const room = type === 'room',
    active = isLive(x)
  const qs = t.tasks.filter((v) => v.executor === x.id && canSeeTask(v) && v.status === '执行中')
  const join = room && !x.members.includes(user.id)
  return (
    <div className="directory-row">
      <button
        className="directory-name"
        title={x.name}
        onClick={() => (room && active && !join ? go('room', x.id) : openModal('details', { id: x.id }))}
      >
        <Avatar id={x.id} size={38} />
        <div className="grow">
          <strong>{x.name}</strong>
          {x.id === t.main && <small>Main Bot</small>}
          {x.temporary && <small>临时</small>}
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
        {active && !join ? (
          <Btn onClick={() => go(chatLink(t, x.id), x.id)}>{room ? '公共讨论' : '开始对话'}</Btn>
        ) : (
          <Btn
            disabled={!admin || viewer}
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
  const { page, t, admin, viewer, id, user } = useApp()
  const [q, search] = useState(''),
    [tab, select] = useState(page === 'rooms' && id === 'joined' ? '已加入' : '全部')
  const bots = page === 'bots',
    type = bots ? 'bot' : 'room'
  const objects = t[page]
  const list = objects.filter(
    (x) =>
      (x.name + ' ' + x.job + ' ' + (x.skills || []).join(' ')).toLowerCase().includes(q.toLowerCase()) &&
      (tab === '已停用'
        ? !isLive(x)
        : isLive(x) &&
          (tab === '全部' ||
            (tab === '已加入' && x.members.includes(user.id)) ||
            (tab === '收藏' && x.fav) ||
            (tab === '临时小队' && x.temporary))),
  )
  const create = !viewer && (!bots || admin)
  return (
    <Page
      title={bots ? '专业 Bot' : 'Teams'}
      desc={
        bots
          ? '选择一位专家单独对话，也可以直接委托任务。'
          : '每个 Team 有一个公共讨论区。创建任务后，在独立会话里跟进进度和成果。'
      }
      actions={
        create && (
          <>
            {bots && (
              <Btn icon={UploadCloud} onClick={() => select('Agent Hub')}>
                引用已有 Agent
              </Btn>
            )}
            <Btn variant="primary" icon={Plus} onClick={() => openModal(type)}>
              {bots ? '创建 Bot' : '创建 Team'}
            </Btn>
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
            ...(!bots ? ['已加入'] : []),
            '收藏',
            bots ? 'Agent Hub' : '临时小队',
            '模板',
            '已停用',
          ]}
        />
        <Search
          value={q}
          onChange={search}
          placeholder={bots ? '搜索名称、职责或技能' : '搜索 Team 名称或用途'}
        />
      </div>
      {tab === 'Agent Hub' || tab === '模板' ? (
        <div className="stack">
          <div className="notice">
            {tab === '模板'
              ? '复用工作空间已保存的配置。创建后再选择资源和权限。'
              : '来自 Cimi Harness 的示例定义。仅引用当前版本，不复制私有记忆和工具权限。'}
          </div>
          {(tab === '模板' ? t.templates.filter((a) => a.kind === type) : imports)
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
                {create && (
                  <Btn onClick={() => openModal(type, { template: x, copy: true })}>
                    {tab === '模板' ? '套用模板' : '引用并配置'}
                  </Btn>
                )}
              </div>
            ))}
          {tab === '模板' && !t.templates.some((a) => a.kind === type) && (
            <Empty title="暂无保存的模板" description="打开详情，将常用配置保存成模板。">
              <Btn onClick={() => select('全部')}>浏览全部</Btn>
            </Empty>
          )}
        </div>
      ) : (
        <div>
          {list.map((x) => (
            <DirectoryRow key={x.id} x={x} type={type} />
          ))}
          {!list.length && (
            <Empty
              title={q ? '未找到匹配的内容' : '这里暂时没有' + (bots ? ' Bot' : '小队')}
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
  const pending = t.tasks.filter(
    (q) => canSeeTask(q) && q.executor === x.id && !['已取消', '已完成'].includes(q.status),
  )
  const [versions, showVersions] = useState(false)
  const disable = () => {
    if (t.main === x.id) return toast('请先在工作空间设置中更换或移除 Main Bot')
    ask(
      room ? '归档这个小队？' : '停用这位 Bot？',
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
          {(admin || (room && user.id === x.createdBy)) && !viewer && (
            <Btn variant="ghost" icon={Settings2} onClick={() => openModal(type, { id: x.id })}>
              编辑配置
            </Btn>
          )}
          {!viewer && active && <Btn onClick={() => openModal('task', { executor: x.id })}>委托任务</Btn>}
          {active && (!room || x.members.includes(user.id)) && (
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
              默认采用{x.strategy}，由{person(t, x.leader).name}协调。{x.temporary ? '此小队临时使用。' : ''}
            </div>
          </>
        ) : (
          <>
            <div className="notice">{x.instructions || x.job}</div>
            <div className="subtle">
              {x.origin || '团队定义'} · v{x.version} · {x.env} · {x.auth || 'A1'}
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
          版本记录　v{x.version}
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
        {admin && !viewer && (
          <div className="row wrap">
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
            {active && (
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
export function Builder({ name: type, data, close }) {
  const { t, user, admin, viewer } = useApp()
  const room = type === 'room',
    group = room ? 'rooms' : 'bots'
  const x = t[group].find((i) => i.id === data.id)
  const template = data.template || data.initial || {}
  const base = x || template
  const [v, set] = useState(() => ({
    name: (base.name || '') + (data.copy && t[group].some((b) => b.name === base.name) ? ' 副本' : ''),
    job: base.job || '',
    version: x?.version || '1.0',
    avatar: base.avatar || base.id || (room ? 'room' : 'pm'),
    instructions: base.instructions || '',
    origin: base.origin || '',
    skills: base.skills || [],
    access: x?.access || [],
    env: x?.env || '云端',
    auth: x?.auth || 'A1',
    model: base.model || '通用模型',
    memory: x?.memory || '仅当前会话',
    strategy: base.strategy || '专家圆桌',
    members: [...new Set([...(base.members || []), ...(x ? [] : [user.id])])].filter(
      (id) => person(t, id).name !== '未指定',
    ),
    leader: base.leader || user.id,
    roles: base.roles || {},
    temporary: !!base.temporary,
    response: base.response || '保守',
  }))
  const [step, setStep] = useState(0),
    [error, fail] = useState(''),
    [advanced, expand] = useState(false),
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
          maxLength={key === 'name' ? 48 : 200}
        />
      )}
    </Field>
  )
  if (viewer || (!admin && !room))
    return (
      <Dialog title="没有配置权限" onClose={close}>
        <p>请联系工作空间负责人或管理员。你可以先使用已授权的专业成员。</p>
      </Dialog>
    )
  const valid = () => {
    if (!v.name.trim() || !v.job.trim()) return fail('请填写名称和' + (room ? 'Team 用途' : '专业职责'))
    if (t[group].some((a) => a !== x && a.name === v.name.trim())) return fail('名称已被使用，请换一个名称')
    if (room && (v.members.length < 2 || (!v.members.includes(user.id) && !x)))
      return fail('小队至少需要两位成员，请选择一位协作者并保留自己。')
    if (room && v.leader && !v.members.includes(v.leader)) return fail('协调者必须是当前小队成员')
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
    const apply = () => {
      const item = {
        ...v,
        name: v.name.trim(),
        job: v.job.trim(),
        status: x?.status || '已启用',
        fav: x?.fav ?? true,
        id: x?.id || uid(),
        version: x ? (Number(x.version) + 0.1).toFixed(1) : '1.0',
        createdBy: x?.createdBy || user.id,
        updated: now(),
      }
      if (!room) {
        delete item.members
        delete item.leader
        delete item.strategy
      } else if (!x) {
        item.createdBy = user.id
      }
      if (x) item.history = [{ ...x, history: undefined }, ...(x.history || [])]
      commit(
        () => {
          if (x) Object.assign(x, item)
          else t[group].unshift(item)
          if (room) {
            addDiscussion(t, item.id)
            if (data.shareText) postToTeam(t, item.id, user.id, data.shareText)
          }
        },
        (x ? '修改' : '创建') + labels[type] + ' ' + item.name,
      )
      close()
      data.onCreated?.(item)
      go(chatLink(t, item.id), item.id)
    }
    if ((x && room && x.members.some((k) => !v.members.includes(k))) || v.auth === 'A2')
      return ask(
        '确认配置影响',
        '访问范围限于已授权资源。移除的成员不能发起新的访问，已启动任务保留其配置快照。不会获得外部写入权限。',
        apply,
        '确认保存',
      )
    apply()
  }
  const choose = [...t.bots.filter(isLive), ...t.members.filter((m) => m.role !== 'viewer')]
  const skills = [
    ...new Set([
      '资料检索',
      '需求分析',
      '独立复核',
      ...t.assets.filter((x) => x.type === '技能' && x.status === '已发布').map((x) => x.title),
      ...v.skills,
    ]),
  ]
  return (
    <Dialog
      title={(x ? '编辑' : data.copy ? '复用' : '创建') + (room ? ' Team' : '专业 Bot')}
      width={604}
      onClose={close}
      footer={
        step ? (
          <>
            <Btn variant="ghost" onClick={() => saveTemplate(t, type, v)}>
              保存模板
            </Btn>
            <Btn onClick={() => setStep(0)}>返回修改</Btn>
            <Btn variant="primary" onClick={save}>
              {x ? '保存新版本' : '确认创建'}
            </Btn>
          </>
        ) : (
          <>
            <Btn variant="ghost" onClick={close}>
              取消
            </Btn>
            <Btn variant="primary" icon={ArrowRight} onClick={preview}>
              预览配置
            </Btn>
          </>
        )
      }
    >
      <div className="stack">
        {!step ? (
          <>
            {v.origin && (
              <div className="notice">{v.origin} · 修改只在当前工作空间生效。初始授权为只读。</div>
            )}
            <div className="row">
              {room ? (
                <Avatar item={v} type="room" size={42} />
              ) : (
                <Picker
                  label={
                    <>
                      <Avatar item={v} type="bot" size={40} />
                      <ChevronDown size={14} />
                    </>
                  }
                >
                  {['cimi', 'pm', 'ux', 'dev', 'data', 'arch', 'qa', 'safe', 'dbot'].map((a, i) => (
                    <button key={a} onClick={() => update('avatar', a)}>
                      <Avatar item={{ avatar: a }} size={24} />
                      {
                        [
                          '蓝色向导',
                          '橘猫',
                          '紫兔',
                          '绿甲虫',
                          '金色天线',
                          '蓝图',
                          '单眼镜',
                          '红盾',
                          '青色卷轴',
                        ][i]
                      }
                    </button>
                  ))}
                </Picker>
              )}
              <div className="grow">
                {field(
                  'name',
                  room ? 'Team 名称' : 'Bot 名称',
                  null,
                  room ? '例如，产品评审小队' : '例如，竞品研究员',
                )}
              </div>
            </div>
            {field(
              'job',
              room ? 'Team 用途' : '专业职责',
              null,
              room ? '这支小队要解决什么问题？' : '擅长的工作和交付要求',
            )}
            {room ? (
              <>
                <Field label={'成员 · 已选择 ' + v.members.length + ' 位'}>
                  <span className="row wrap member-pick">
                    {choose.map((a) => (
                      <button
                        type="button"
                        key={a.id}
                        aria-pressed={v.members.includes(a.id)}
                        onClick={() => {
                          update('members', toggle(v.members, a.id))
                          if (a.id === v.leader) update('leader', '')
                        }}
                      >
                        <Avatar id={a.id} size={19} />
                        {a.name}
                      </button>
                    ))}
                  </span>
                </Field>
                <div className="grid2">
                  <Field label="协调者">
                    <select value={v.leader} onChange={(e) => update('leader', e.target.value)}>
                      <option value="">不指定</option>
                      {v.members.map((a) => (
                        <option key={a} value={a}>
                          {person(t, a).name}
                        </option>
                      ))}
                    </select>
                  </Field>
                  {field('strategy', '默认协作策略', [
                    ...new Set([
                      ...strategies,
                      ...t.policies.filter((p) => p.status === '已发布').map((p) => p.name),
                    ]),
                  ])}
                </div>
                <label className="row subtle">
                  <input
                    type="checkbox"
                    checked={v.temporary}
                    onChange={(e) => update('temporary', e.target.checked)}
                  />
                  设为临时小队，可随时归档
                </label>
              </>
            ) : (
              <Field label="技能">
                <span className="row wrap member-pick">
                  {skills.map((a) => (
                    <button
                      type="button"
                      key={a}
                      aria-pressed={v.skills.includes(a)}
                      onClick={() => update('skills', toggle(v.skills, a))}
                    >
                      {v.skills.includes(a) && <Check size={14} />}
                      {a}
                    </button>
                  ))}
                </span>
              </Field>
            )}
            <button
              className="between advanced-head"
              aria-expanded={advanced}
              onClick={() => expand(!advanced)}
            >
              {room ? '成员职责、响应规则与共享资源' : '专业指令、模型、知识与授权'}
              <ChevronDown size={15} />
            </button>
            {advanced && (
              <>
                <Field label={room ? '协作规则' : '专业指令'}>
                  <textarea
                    rows={3}
                    value={v.instructions}
                    onChange={(e) => update('instructions', e.target.value)}
                    placeholder="说明工作边界、交付格式和例外处理方式"
                  />
                </Field>
                {room ? (
                  <>
                    {field('response', '发言规则', ['保守', '静默', '主动'])}
                    {v.members.map((a) => (
                      <Field key={a} label={person(t, a).name + '的职责'}>
                        <input
                          value={v.roles[a] ?? person(t, a).job}
                          onChange={(e) => update('roles', { ...v.roles, [a]: e.target.value })}
                        />
                      </Field>
                    ))}
                  </>
                ) : (
                  <>
                    <div className="grid2">
                      {field('model', '模型 · 模拟', ['通用模型', '分析模型', '代码模型'])}
                      {field('env', '执行环境', ['云端', '本地', '混合'])}
                    </div>
                    {field('memory', '记忆使用', ['仅当前会话', '使用经审核的团队经验', '允许私有记忆'])}
                    {v.env !== '云端' && !t.localOnline && (
                      <p className="notice">本地环境离线，涉及本地的任务需要等待设备上线。</p>
                    )}
                  </>
                )}
                {field('auth', '授权上限 · A0 建议 / A1 只读 / A2 隔离执行', [
                  'A0',
                  'A1',
                  ...(admin ? ['A2'] : []),
                ])}
                <Field label="共享知识和工具" hint="仅引用已获准的资源，原有权限保持不变。">
                  <span className="row wrap member-pick">
                    {t.assets
                      .filter((a) => a.status === '已发布')
                      .map((a) => (
                        <button
                          key={a.id}
                          type="button"
                          aria-pressed={v.access.includes(a.id)}
                          onClick={() => update('access', toggle(v.access, a.id))}
                        >
                          {a.title}
                        </button>
                      ))}
                  </span>
                </Field>
              </>
            )}
            {error && (
              <p className="form-err" role="alert">
                {error}
              </p>
            )}
          </>
        ) : (
          <>
            <div className="between">
              <div>
                <h2>{v.name}</h2>
                <p className="muted">{v.job}</p>
              </div>
              <Avatar item={v} type={type} size={42} />
            </div>
            {room ? (
              <>
                {!t.bots.some((b) => v.members.includes(b.id)) && (
                  <div className="notice">
                    已选择纯真人小队。消息会记录到讨论中，邀请 Bot 后才能获得自动回复。
                  </div>
                )}
                <div className="row wrap">
                  {v.members.map((m) => (
                    <Member id={m} key={m} />
                  ))}
                </div>
                <p>
                  {v.strategy} · {v.response}响应 ·{' '}
                  {v.leader ? person(t, v.leader).name + '协调' : '不指定协调者'}
                </p>
              </>
            ) : (
              <p>
                {v.env} · {v.model} · {v.skills.join('、') || '无附加技能'}
              </p>
            )}
            {v.instructions && <p>{v.instructions}</p>}
            <div className="notice">
              授权等级 {v.auth}，引用 {v.access.length}{' '}
              项已授权资源。配置仅影响后续工作，私有历史与个人授权不会被复制。
            </div>
            {data.shareText && <blockquote>{data.shareText}</blockquote>}
            <Btn variant="default" icon={Play} onClick={() => tryRun(true)}>
              试运行配置
            </Btn>
            {test && (
              <div className="notice">
                模拟检查 ·{' '}
                {v.env !== '云端' && !t.localOnline
                  ? '本地环境离线，等待恢复'
                  : room
                    ? v.members.map((m) => person(t, m).name).join('、') + '将按' + v.strategy + '协作'
                    : v.name + '可在' + v.env + '响应，按' + v.auth + '限制执行'}
                。未调用真实服务。
              </div>
            )}
          </>
        )}
      </div>
    </Dialog>
  )
}
