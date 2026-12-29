const labelOf = { team: '团队', bot: 'Bot', room: 'Room' }
function version(obj, patch) {
  const { versions = [], ...before } = copy(obj)
  Object.assign(obj, patch, { versions: [before, ...versions], v: (obj.v || 1) + 1 })
}
function Versions({ x, onRestore }) {
  return (
    <Block title={'版本记录 · v' + x.v}>
      {x.versions?.map((v) => (
        <Row key={v.v} title={'v' + v.v + ' · ' + v.name} desc={v.desc || v.body}>
          {manager && !viewer && (
            <B
              small
              i={RotateCcw}
              on={() =>
                ask(
                  '恢复到 v' + v.v,
                  '保留当前历史。进行中的任务继续使用启动时的快照。',
                  () => onRestore(v),
                  '恢复',
                )
              }
            >
              恢复
            </B>
          )}
        </Row>
      ))}
      {!x.versions?.length && <p>仅当前版本</p>}
    </Block>
  )
}
function Hub({ type }) {
  const team = type === 'team',
    room = type === 'room',
    label = labelOf[type],
    table = type + 's'
  const [q, set] = use(''),
    [tab, pick] = use('全部'),
    [view, show] = use('卡片')
  const arr = team
    ? D.teams.filter((x) => x.members[user])
    : room
      ? T.rooms.filter((x) => !x.restricted || x.members.includes(user))
      : T.bots
  const template = tab === '模板' || tab === '共享',
    hub = tab === 'Agent Hub'
  const samples = team
    ? [
        { name: '产品协作团队', desc: '产品、研究与工程协作', main: 'main' },
        { name: '运营团队', desc: '反馈归纳与洞察' },
      ]
    : room
      ? roomPresets.map(([id, name, desc, members, i, lead]) => ({
          id,
          name,
          desc,
          members,
          policy: 'p' + i,
          lead,
        }))
      : botPresets.slice(1).map(([id, name, desc, color]) => ({ id, name, desc, color }))
  const list = search(
    template || hub
      ? [...samples, ...T.templates.filter((x) => x.type === type && x.live)]
      : arr.filter((x) =>
          tab === '已归档'
            ? x.off || x.archived || (team && x.state !== '已启用')
            : !x.off &&
              !x.archived &&
              (!team || x.state === '已启用') &&
              (tab === '全部' ||
                (tab === '收藏' && x.star) ||
                (tab === '临时' && x.temp) ||
                (tab === '固定' && !x.temp)),
        ),
    q,
  )
  const build = (p) => (team ? panel('builder', { type, ...p }) : manage('builder', { type, ...p }))
  const duplicate = (x) =>
    build({
      init: {
        name: x.name + (template || hub ? '' : ' 副本'),
        desc: x.desc,
        color: x.color || 'blue',
        source: hub ? 'Agent Hub / ' + x.name : '模板',
        policy: x.policy,
        main: team && x.main ? 'main' : '',
        members: room
          ? [user, ...(x.members || []).filter((k) => get(T.bots, k) && !agent(k).off)]
          : undefined,
        instruction: x.instruction,
        rule: x.rule,
      },
    })
  function lifecycle(x) {
    const restoring = x.archived || x.off
    ask(
      restoring ? '恢复使用' : room ? '归档 Room' : '停用 Bot',
      restoring ? '恢复入口与历史记录。' : '将隐藏协作入口。历史记录保留，相关任务需重新确认执行主体。',
      () => {
        x[room ? 'archived' : 'off'] = !restoring
        if (!restoring) {
          if (T.main === x.id) T.main = ''
          T.tasks
            .filter((t) => t.agent === x.id && t.state === '执行中')
            .forEach((t) => {
              stateOf(t, '已暂停', '执行主体已停用')
            })
        }
        commit(restoring ? '已恢复' : '已停用', x.name + ' 使用状态变更')
      },
    )
  }
  const open = (x) =>
    template || hub
      ? duplicate(x)
      : team
        ? x.state === '已启用'
          ? switchTeam(x.id)
          : panel('builder', { type, id: x.id })
        : roomGo(x.id)
  return (
    <Page
      title={pageNames[table]}
      subtitle={
        team
          ? '切换团队后，工作记录、成员和权限随之切换。'
          : room
            ? '与真人和 Bot 一起讨论，同一小队可以并行处理多个任务。'
            : '选择一位专家，开始一段独立对话。'
      }
      actions={
        <B tone="primary" i={Plus} on={() => build({})}>
          创建{label}
        </B>
      }
    >
      <Tabs
        items={[
          '全部',
          ...(team ? ['共享'] : room ? ['收藏', '固定', '临时'] : ['收藏', 'Agent Hub']),
          '模板',
          '已归档',
        ]}
        value={tab}
        on={pick}
      />
      <div className="toolbar">
        <Filter q={q} set={set} placeholder={'搜索' + label + '名称或用途'} />
        <Tabs seg items={['卡片', '列表']} value={view} on={show} />
      </div>
      {template && <Hint>只复用公开配置。私聊、工作文件、角色和授权均不会复制。</Hint>}
      <div className={view === '卡片' ? 'grid' : ''}>
        {list.map((x, i) => {
          const sample = template || hub,
            disabled = x.off || x.archived,
            config = team
              ? x.members?.[user] === 'Owner' || x.members?.[user] === '管理员'
              : manager && !viewer
          const lead = team ? <DotIcon i={Building2} /> : <Av id={x.id} obj={x} size={42} />
          const more = !sample && (
            <Drop
              items={[
                !team && ['配置详情', () => panel('profile', { id: x.id }), Settings2],
                config && ['编辑' + label, () => build({ id: x.id }), PenLine],
                ['复制' + label, () => duplicate(x), Copy],
                config && (!team || T === x) && ['发布模板', () => publishTemplate(type, x), Share2],
                !team &&
                  config && [disabled ? '恢复' : room ? '归档' : '停用', () => lifecycle(x), Archive],
              ]}
            />
          )
          const state = team ? x.state : room ? get(T.policies, x.policy)?.name : x.model
          const control = (
            <>
              {!sample && !team && (
                <B
                  i={Star}
                  title={x.star ? '取消收藏' : '收藏'}
                  cl={x.star ? 'favorite' : ''}
                  on={() => {
                    x.star = !x.star
                    commit(x.star ? '已收藏' : '已移除收藏', '')
                  }}
                />
              )}
              {more}
            </>
          )
          const btn = (
            <B tone="soft" small on={() => open(x)} disabled={disabled}>
              {sample
                ? hub
                  ? '引用并配置'
                  : '使用模板'
                : team
                  ? x.state !== '已启用'
                    ? '查看配置'
                    : T === x
                      ? '当前团队'
                      : '切换团队'
                  : room
                    ? '进入小队'
                    : '开始对话'}
            </B>
          )
          return view === '列表' ? (
            <Row key={i} title={x.name} desc={x.desc} lead={lead} on={!disabled ? () => open(x) : null}>
              {control}
              {btn}
            </Row>
          ) : (
            <article className="tile" key={i}>
              <div className="sectionhead">
                {lead}
                <div className="actions">{control}</div>
              </div>
              <h3>{x.name}</h3>
              <p>{x.desc || '尚未填写用途'}</p>
              {state && (
                <small>
                  {state}
                  {room && !sample
                    ? ' · ' +
                      visibleTasks().filter((t) => t.agent === x.id && active(t)).length +
                      ' 项进行中'
                    : ''}
                </small>
              )}
              <div className="actions">
                {x.members && !sample && <Stack ids={team ? Object.keys(x.members) : x.members} />}
                <div className="fill" />
                {tab === '共享' ? (
                  <B small on={() => panel('request', { object: x.name })}>
                    申请加入
                  </B>
                ) : (
                  btn
                )}
              </div>
            </article>
          )
        })}
      </div>
      {!list.length && <Empty />}
    </Page>
  )
}
function publishTemplate(type, x) {
  const temp = { type, id: uid(), name: x.name, desc: x.desc, policy: x.policy, live: true, v: 1 }
  T.templates.unshift(temp)
  commit('模板已发布，仅复用公开定义')
}
const usable = () =>
  T.assets.filter((a) => assetAllowed(a) && a.state === '已发布' && (!a.expires || a.expires >= day(0)))
function Builder({ p }) {
  const { type, id, init, card } = p,
    team = type === 'team',
    room = type === 'room',
    old = team ? get(D.teams, id) : agent(id),
    label = labelOf[type]
  const [q, filter] = use(''),
    [tab, pick] = use('基本资料'),
    [preview, see] = use(false)
  const defaults = team
    ? {
        main: '',
        state: '已启用',
        members: { [user]: 'Owner' },
        budget: 60000,
        concurrency: 4,
        rule: T.rule,
      }
    : room
      ? {
          members: [user],
          roles: {},
          lead: '',
          policy: 'p2',
          tone: T.rooms.length % 4,
          rule: '先独立思考，再汇总结论。',
        }
      : {
          color: 'purple',
          model: '通用推理模型',
          env: '云端',
          memory: '仅个人会话',
          instruction: '明确需求边界，提供可验证的建议。',
        }
  const key = slot('builder') + type + (id || card?.id || JSON.stringify(init) || '')
  const [d, set, f] = useData(
    {
      ...defaults,
      name: '',
      desc: '',
      access: levels[0],
      assets: [],
      ...Object.fromEntries(
        Object.entries(init || {}).filter(([k, v]) => v != null && (!team || k !== 'members')),
      ),
      ...(old &&
        Object.fromEntries(
          Object.entries(old).filter(
            ([k]) =>
              !team ||
              [
                'name',
                'desc',
                'rules',
                'members',
                'rule',
                'main',
                'budget',
                'concurrency',
                'access',
                'state',
                'links',
              ].includes(k),
          ),
        )),
    },
    key,
  )
  if ((team && old && !['Owner', '管理员'].includes(old.members[user])) || (!team && (!manager || viewer)))
    return <Dock title="配置">{decline()}</Dock>
  const tabs = [
    '基本资料',
    team ? '成员与角色' : room ? '成员与职责' : '专业能力',
    team ? '规则与预算' : room ? '协作策略' : '权限与记忆',
  ]
  const people = Object.entries(humans).filter(([k, h]) => !q || h.join('').includes(q))
  const options = team
    ? old
      ? opts(old.bots.filter((x) => !x.off))
      : [['main', 'Main Bot']]
    : botOptions()
  function save() {
    if (!d.name.trim()) return flash('请先填写名称')
    if (room && (!d.members.length || !d.members.some((k) => get(T.bots, k))))
      return flash('至少选择一位可参与协作的 Bot')
    if (
      team &&
      (Object.values(d.members).filter((r) => r === 'Owner').length !== 1 ||
        d.budget < 1 ||
        d.concurrency < 1)
    )
      return flash('需要一位团队所有者，预算与并发须为正数')
    if (!preview) return see(true)
    const x = copy(d)
    delete D.forms[key]
    if (team) {
      const y = old || makeTeam(x.name, false, true)
      if (!old) {
        y.id = uid()
        if (x.main) y.bots.push({ ...copy(get(makeTeam('').bots, 'main')), assets: [], access: levels[0] })
        D.teams.push(y)
      }
      Object.assign(y, x)
      if (!y.members[user]) y.members[user] = '成员'
      if (y === T) {
        T.rooms.forEach((a) => (a.members = a.members.filter((k) => !!agent(k) || !!T.members[k])))
        sync()
      }
      hide()
      persist()
      if (y.state === '已启用') switchTeam(y.id)
      else go('teams')
      commit('团队配置已保存')
      return
    }
    if (room) x.temp = String(x.temp) === 'true'
    if (room && !x.members.includes(x.lead)) x.lead = ''
    if (old) version(old, x)
    else {
      Object.assign(x, { id: uid(), star: true, v: 1, versions: [] })
      T[type + 's'].unshift(x)
    }
    if (card) card.created = x.id
    if (room && !old) ensurePublic(T, x)
    if (p.share && room) say(publicSession(x.id), user, p.share)
    commit(label + '已保存', label + ' 配置 v' + x.v + ' · ' + x.name)
    if (old) hide()
    else roomGo(x.id)
  }
  return (
    <Dock
      large
      title={(old ? '编辑' : '创建') + label}
      foot={
        <>
          <B on={() => (preview ? see(false) : close())}>{preview ? '继续编辑' : '取消'}</B>
          <B tone="primary" on={save}>
            {preview ? (old ? '确认保存' : '确认创建') : '预览配置'}
          </B>
        </>
      }
    >
      {preview ? (
        <>
          <Row
            title={d.name}
            desc={d.desc}
            lead={team ? <DotIcon i={Building2} /> : <Av obj={d} size={48} />}
          />
          {(room || team) && (
            <Line k="参与成员">{(team ? Object.keys(d.members) : d.members).map(who).join('、')}</Line>
          )}
          <Line k={team ? 'Main Bot' : room ? '协作策略' : '运行环境'}>
            {team
              ? d.main
                ? options.find((x) => x[0] === d.main)?.[1]
                : '不设置'
              : room
                ? get(T.policies, d.policy)?.name
                : d.model + ' · ' + d.env}
          </Line>
          <Line k="规则">{d.rule || d.instruction}</Line>
          <Line k="权限">{d.access}</Line>
          <Line k="资源">
            {(team ? d.links || [] : d.assets).map((k) => get(T.assets, k)?.name).join('、') || '无'}
          </Line>
          {team && (
            <Line k="状态">
              {d.state} · 并发 {d.concurrency} · 预算 {d.budget}
            </Line>
          )}
          <Hint>
            仅保存已选择的配置。私聊与文件不会自动共享。
            {team && d.state !== '已启用' ? '停用期间仅保留历史，恢复后可继续使用。' : ''}
          </Hint>
          {p.share && <blockquote>{p.share}</blockquote>}
        </>
      ) : (
        <>
          <Tabs items={tabs} value={tab} on={pick} />
          {tab === tabs[0] && (
            <>
              {f('名称', 'name', null, { required: true })}
              {f('用途说明', 'desc', null, { area: true })}
              {team ? (
                <>
                  {f('Main Bot', 'main', [['', '不设置'], ...options])}
                  {old && f('团队状态', 'state', ['已启用', '已停用', '已归档'])}
                </>
              ) : room ? (
                <>
                  {f('使用方式', 'temp', [
                    [false, '固定小队'],
                    [true, '临时协作'],
                  ])}
                  {f('仅成员可进入', 'restricted', null, { check: true })}
                </>
              ) : (
                <>
                  {f('专业指令', 'instruction', null, { area: 5 })}
                  <div className="pick">
                    {faces.map((color) => (
                      <button
                        key={color}
                        className={d.color === color ? 'chosen' : ''}
                        onClick={() => set('color', color)}
                        aria-label={color}
                      >
                        <Robot color={color} />
                      </button>
                    ))}
                  </div>
                </>
              )}
              {d.source && <Hint>来源 · {d.source}</Hint>}
            </>
          )}
          {tab === tabs[1] &&
            (team || room ? (
              <>
                <Filter q={q} set={filter} placeholder={team ? '搜索组织成员' : '搜索人员或 Bot'} />
                {team ? (
                  people.map(([k, h]) => (
                    <Row key={k} title={h[0]} desc={h[1]} lead={<Av id={k} />}>
                      {d.members[k] ? (
                        d.members[k] === 'Owner' ? (
                          <small>所有者</small>
                        ) : (
                          <>
                            <Select
                              value={d.members[k]}
                              title={h[0] + '的角色'}
                              options={roles.slice(old && old.members[user] !== 'Owner' ? 1 : 0)}
                              on={(v) => {
                                const next = { ...d.members }
                                if (v === 'Owner')
                                  next[Object.keys(next).find((i) => next[i] === 'Owner')] = '管理员'
                                next[k] = v
                                set('members', next)
                              }}
                            />
                            {user !== k && (
                              <B
                                small
                                i={X}
                                title="移除成员"
                                on={() => {
                                  const m = { ...d.members }
                                  delete m[k]
                                  set('members', m)
                                }}
                              />
                            )}
                          </>
                        )
                      ) : (
                        <B small on={() => set('members', { ...d.members, [k]: '成员' })}>
                          添加
                        </B>
                      )}
                    </Row>
                  ))
                ) : (
                  <>
                    <Block title="真人与专业 Bot">
                      <Pick
                        options={[...humanOptions(), ...botOptions()].filter(([, n]) => n.includes(q))}
                        values={d.members}
                        on={(m) => set('members', m)}
                      />
                    </Block>
                    {f('协调人（可选）', 'lead', [
                      ['', '按策略分工'],
                      ...d.members.map((k) => [k, who(k)]),
                    ])}
                    {d.members.map((k) => (
                      <label className="field" key={k}>
                        <span>{who(k)}的职责</span>
                        <input
                          value={d.roles[k] || ''}
                          placeholder={agent(k)?.desc || '目标确认与验收'}
                          onChange={(e) => set('roles', { ...d.roles, [k]: e.target.value })}
                        />
                      </label>
                    ))}
                  </>
                )}
              </>
            ) : (
              <>
                {f('模型', 'model', ['通用推理模型', '快速响应模型', '代码模型'])}
                {f('执行环境', 'env', envs)}
                <AssetPick d={d} set={set} />
              </>
            ))}
          {tab === tabs[2] && (
            <>
              {room && f('默认协作策略', 'policy', opts(T.policies))}
              {team && (
                <div className="pair">
                  {f('团队预算', 'budget', null, { type: 'number' })}
                  {f('并发上限', 'concurrency', null, { type: 'number' })}
                </div>
              )}
              {team || room
                ? f('共享规则', 'rule', null, { area: true })
                : f('记忆范围', 'memory', ['仅个人会话', '经确认的团队记忆', '不记录'])}
              {f('默认授权级别', 'access', levels)}
              {(room || (team && old === T)) && (
                <AssetPick d={d} set={set} field={team ? 'links' : 'assets'} />
              )}
              <Hint>执行前仍需核对任务、本人与资源权限。更换模式不会提升权限。</Hint>
            </>
          )}
        </>
      )}
    </Dock>
  )
}
function AssetPick({ d, set, field = 'assets' }) {
  return (
    <Block title="引用已发布的资源">
      {usable().length ? (
        <Pick
          options={usable().map((a) => [a.id, a.type + ' · ' + a.name])}
          values={d[field]}
          on={(v) => set(field, v)}
        />
      ) : (
        <p>当前没有可用的共享资源。</p>
      )}
    </Block>
  )
}
function AgentPanel({ k, p }) {
  const a = p.a || agent(p.id),
    s = p.s || get(T.sessions, p.sid),
    [q, set] = use(''),
    [title, rename] = use(''),
    [focus, edit] = use(null),
    [scope, to] = use('当前会话'),
    [members, change] = use(s?.extra || [])
  if (k === 'sessions') {
    const list = search(
      T.sessions.filter((x) => x.agent === p.id && canSession(x)),
      q,
    ).sort((x, y) => !!y.pin - !!x.pin)
    return (
      <Dock
        title="会话历史"
        foot={
          !viewer && (
            <B tone="primary" i={Plus} on={() => newSession(p.id)}>
              {a.members ? '新建专题讨论' : '新建会话'}
            </B>
          )
        }
      >
        <Filter q={q} set={set} placeholder="搜索会话" />
        {list.map((x) =>
          focus === x ? (
            <div className="toolbar" key={x.id}>
              <input className="entry" value={title} onChange={(e) => rename(e.target.value)} />
              <B
                on={() => {
                  if (a.members && title.trim() === '公共讨论')
                    return flash('公共讨论为小队固定会话，请换一个专题名称')
                  x.name = title.trim() || x.name
                  edit(null)
                  commit('已重命名', '')
                }}
              >
                保存
              </B>
            </div>
          ) : (
            <Row
              key={x.id}
              lead={<DotIcon i={x.archived ? Archive : x.pin ? Pin : MessageCircle} />}
              title={x.name}
              desc={(x.archived ? '已归档 · ' : '') + x.msgs.length + ' 条消息'}
              on={
                !x.archived
                  ? () => {
                      D.last[slot(p.id)] = x.id
                      persist()
                      roomGo(p.id, x.id)
                    }
                  : null
              }
            >
              {!viewer && x.kind !== 'public' && (
                <Drop
                  items={[
                    [
                      '重命名',
                      () => {
                        edit(x)
                        rename(x.name)
                      },
                      PenLine,
                    ],
                    [
                      x.pin ? '取消置顶' : '置顶',
                      () => {
                        x.pin = !x.pin
                        commit('已更新', '')
                      },
                      Pin,
                    ],
                    [
                      x.archived ? '恢复' : '归档',
                      () => {
                        x.archived = !x.archived
                        if (x.archived && path().tab === x.id) roomGo(a.id)
                        commit('历史已更新', '')
                      },
                      Archive,
                    ],
                  ]}
                />
              )}
            </Row>
          ),
        )}
        {!list.length && <Empty title="还没有会话历史" />}
      </Dock>
    )
  }
  if (k === 'people')
    return (
      <Dock
        title="会话成员"
        foot={
          <>
            <B on={() => manage('builder', { type: 'room', id: a.id }, true)}>管理固定成员</B>
            <B
              tone="primary"
              on={() => {
                if (!requireWrite()) return
                const b = s || newSession(a.id, true)
                b.extra = members
                onSave('本会话的成员已更新')
              }}
            >
              保存临时成员
            </B>
          </>
        }
      >
        {a.members.map((id) => (
          <Row
            key={id}
            lead={<Av id={id} />}
            title={who(id)}
            desc={a.roles[id] || agent(id)?.desc || T.members[id]}
            tail={a.lead === id && <small>协调人</small>}
          />
        ))}
        <Block title="临时邀请">
          <Filter q={q} set={set} placeholder="搜索人员或 Bot" />
          <Pick
            options={[...humanOptions(), ...botOptions()].filter(
              ([id, name]) => !a.members.includes(id) && name.includes(q),
            )}
            values={members}
            on={change}
          />
          <Hint>临时成员只参与当前会话，不影响其他讨论和任务。</Hint>
        </Block>
      </Dock>
    )
  if (k === 'switchPolicy') {
    const pol = get(T.policies, p.policy)
    return (
      <Dock
        title={pol.name}
        desc={pol.desc}
        foot={
          <B
            tone="primary"
            on={() => {
              if (!requireWrite()) return
              const b = s || newSession(a.id, true)
              b.policy = p.policy
              if (scope === '设为小队默认') version(a, { policy: p.policy })
              onSave('已应用策略，在途任务保持原配置')
            }}
          >
            应用策略
          </B>
        }
      >
        <Tabs seg items={manager ? ['当前会话', '设为小队默认'] : ['当前会话']} value={scope} on={to} />
        <Line k="发言规则">{pol.speech}</Line>
        <Line k="验证条件">{pol.gate}</Line>
        <Hint>任务执行时按当时的策略版本分工。</Hint>
      </Dock>
    )
  }
  return (
    <Dock
      title={a.members ? '小队详情' : 'Bot 详情'}
      foot={
        <>
          <B i={PenLine} on={() => manage('builder', { type: a.members ? 'room' : 'bot', id: a.id }, true)}>
            编辑配置
          </B>
          <B tone="primary" on={() => roomGo(a.id)}>
            进入对话
          </B>
        </>
      }
    >
      <Row lead={<Av id={a.id} size={48} />} title={a.name} desc={a.desc} />
      <Line k="职责">{a.instruction || a.rule}</Line>
      <Line k="权限">{a.access}</Line>
      {a.members ? (
        <>
          <Line k="成员">
            <Stack ids={a.members} />
          </Line>
          <Line k="策略">{roomPolicy(null, a)?.name}</Line>
        </>
      ) : (
        <>
          <Line k="模型">
            {a.model} · {a.env}
          </Line>
          <Line k="记忆">{a.memory}</Line>
        </>
      )}
      <Line k="资源">
        {usable()
          .filter((x) => a.assets.includes(x.id))
          .map((x) => x.name)
          .join('、')}
      </Line>
      {manager && (
        <>
          <B i={FlaskConical} tone="soft" on={() => go('admin', 'tests', a.id)}>
            隔离试运行
          </B>
          <Versions
            x={a}
            onRestore={(v) => {
              version(a, { ...v, access: a.access, members: a.members, assets: a.assets })
              commit('配置已恢复')
            }}
          />
        </>
      )}
    </Dock>
  )
}
function ContextSide({ a, t }) {
  const s = a && session(a.id),
    agentId = a?.id || t.agent
  const key = 'tab/' + slot(t?.id || agentId)
  const [wide, expand] = use(false)
  const tab = D.last[key] || (t ? '任务图' : '任务')
  const pick = (v) => {
    D.last[key] = v
    persist()
    draw()
  }
  const list = t ? [t] : visibleTasks().filter((x) => x.agent === agentId && !x.archive)
  const arts = visibleArts().filter((x) => (t ? x.task === t.id : x.source === agentId))
  const ids = t ? taskMembers(t) : a.members ? roomMembers(s, a) : [user, a.id]
  const refs = t
    ? [...(t.assets || []), ...t.session.msgs.flatMap((m) => m.refs || [])]
    : [...a.assets, ...draft(a, s).refs, ...(s?.msgs.flatMap((m) => m.refs || []) || [])]
  return (
    <aside className={'contextSide' + (t ? ' taskSide' : '') + (wide ? ' expanded' : '')}>
      <header>
        <h2 className="fill">{t ? '任务详情' : a.members ? '小队详情' : '对话详情'}</h2>
        {t && (
          <B
            i={wide ? Minimize2 : Expand}
            title={wide ? '还原面板' : '展开面板'}
            on={() => expand(!wide)}
          />
        )}
        <B i={X} title="收起详情" on={() => toggleSide(a, t)} />
      </header>
      <Tabs
        items={
          t
            ? ['任务图', '概览', '成员', '上下文', '文件', '成果', '动态']
            : ['任务', '成员', '上下文', '文件', '成果']
        }
        value={tab}
        on={pick}
      />
      <div className="scroll" key={tab}>
        {t && tab === '任务图' && <TaskGraph t={t} />}
        {t && tab === '动态' && (
          <Block title="任务动态">
            <EventList list={t.log} />
          </Block>
        )}
        {tab === '概览' && (
          <>
            <Block
              title="任务约定"
              action={
                editable(t) &&
                active(t) && <B small i={PenLine} title="变更任务" on={() => panel('contract', { t })} />
              }
            >
              <Line k="任务目标">{t.name}</Line>
              <Line k="约定变更">{t.history.join('\n') || '暂无变更'}</Line>
              <Line k="责任人">{who(t.owner)}</Line>
              <Line k="验收人">{who(t.reviewer)}</Line>
              <Line k="成功条件">{t.criteria}</Line>
              <Line k="工作范围">{t.scope}</Line>
              <Line k="交付物">{t.output}</Line>
              <Line k="关联对象">{t.ref || '无'}</Line>
              <Line k="截止日期">{t.due}</Line>
            </Block>
            <Block title="运行信息">
              <Line k="授权">{t.access}</Line>
              <Line k="环境">{t.env}</Line>
              <Line k="用量">
                {t.used} / {t.budget} 点
              </Line>
              <Line k="策略快照">
                {t.snapshot.policy?.name} v{t.snapshot.policy?.v}
              </Line>
              <Line k="来源">
                {t.routine ? '自动化' : t.origin ? '会话' : t.call ? '服务调用' : '手动创建'}
              </Line>
            </Block>
          </>
        )}
        {tab === '任务' && (
          <>
            <Block
              title="协作任务"
              action={
                !viewer && (
                  <B
                    small
                    i={Plus}
                    on={() => panel('newTask', { agent: a.id, origin: s?.id, policy: s?.policy })}
                  >
                    发起任务
                  </B>
                )
              }
            >
              {list.map((t) => (
                <TaskRow key={t.id} t={t} />
              ))}
              {!list.length && <p>当前还没有关联任务。</p>}
            </Block>
            <Block
              title="参与成员"
              action={
                a.members && <B i={UserRoundPlus} title="邀请成员" on={() => panel('people', { a, s })} />
              }
            >
              <Stack ids={ids} size={34} max={7} />
            </Block>
            <Block title="最近成果">
              {arts.slice(0, 3).map((x) => (
                <ArtRow a={x} key={x.id} />
              ))}
              {!arts.length && <p>完成的成果将在这里展示。</p>}
            </Block>
          </>
        )}
        {tab === '成员' && (
          <Block
            title="参与成员"
            action={
              !viewer &&
              (t
                ? editable(t) && (
                    <B small on={() => panel('control', { t, add: true })}>
                      邀请与交接
                    </B>
                  )
                : a.members && (
                    <B small on={() => panel('people', { a, s })}>
                      邀请成员
                    </B>
                  ))
            }
          >
            {ids.map((x) => (
              <Row
                key={x}
                lead={<Av id={x} />}
                title={who(x)}
                desc={
                  t
                    ? t.nodes
                        .filter((n) => n.who === x)
                        .map((n) => n.name)
                        .join('、') || '确认与验收'
                    : a.roles?.[x] || agent(x)?.desc || T.members[x]
                }
              />
            ))}
          </Block>
        )}
        {tab === '上下文' && (
          <Block
            title="引用与依据"
            action={
              a &&
              !viewer && (
                <B small on={() => panel('context', { a, s })}>
                  管理引用
                </B>
              )
            }
          >
            {t?.quote && <blockquote>{t.quote}</blockquote>}
            {t?.snapshot.skills.map((x) => (
              <p key={x}>{x}</p>
            ))}
            {usable()
              .filter((x) => refs.includes(x.id))
              .map((x) => (
                <Row
                  key={x.id}
                  title={x.name}
                  desc={x.source + ' · v' + x.v}
                  on={() => panel('asset', { id: x.id })}
                />
              ))}
            {!refs.length && !t?.snapshot.skills.length && <p>暂无引用。</p>}
          </Block>
        )}
        {tab === '文件' && <FilesPanel scope={t ? { task: t.id } : { session: s?.id, agent: a.id }} />}
        {tab === '成果' && (
          <Block title="相关成果">
            {arts.map((x) => (
              <ArtRow a={x} key={x.id} />
            ))}
            {!arts.length && <Empty />}
          </Block>
        )}
      </div>
    </aside>
  )
}
