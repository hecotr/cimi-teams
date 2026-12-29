const settings = [
  ['personal', '个人偏好', SlidersHorizontal],
  ['members', '团队与权限', UsersRound],
  ['policy', '协作策略', Workflow],
  ['services', '发布与分享', Share2],
  ['env', '执行环境', Monitor],
  ['tests', '评测与回放', FlaskConical],
  ['evolve', '能力改进', Sparkles],
  ['audit', '审计记录', ShieldCheck],
  ['stats', '运行与预算', Activity],
]
function resetDemo() {
  ask(
    '重置演示数据',
    '清除当前浏览器的模拟记录和反馈，恢复两个示例团队。请先导出需要保留的反馈。',
    () => {
      D = seed()
      sync()
      prepareConversations()
      restoreError = false
      busy = {}
      persist()
      go('chat', 'main')
      flash('已恢复初始数据')
    },
    '重置演示',
    true,
  )
}
function connectivity() {
  T.online = !T.online
  T.tasks
    .filter((t) => t.env !== '云端')
    .forEach((t) => {
      if (T.online && t.state === '等待中' && t.wait === '本地上线') {
        t.wait = ''
        initialize(t)
        log('本地已上线，继续执行', t)
      } else if (!T.online && t.state === '执行中') {
        initialize(t)
        log('等待本地环境上线', t)
      }
    })
  commit(T.online ? '已模拟连接，符合条件的任务继续执行' : '已模拟离线，相关任务进入等待')
}
function auditEvents() {
  return T.log.filter((e) => !e.task || allowed(get(T.tasks, e.task)))
}
function Admin() {
  const tab = path().id || 'personal',
    section = settings.find((x) => x[0] === tab)
  const [q, set] = use(''),
    [kind, change] = use('全部'),
    [whoId, member] = use(''),
    [scope, to] = use('')
  const tasks = visibleTasks().filter((t) => !scope || t.agent === scope),
    items = tasks.filter((t) => t.state === '已完成')
  const pref = (n, key) => (
    <label className="field boolean">
      <span>{n}</span>
      <input
        type="checkbox"
        checked={!!prefs()[key]}
        onChange={() => {
          prefs()[key] = !prefs()[key]
          commit('偏好已保存', '')
        }}
      />
    </label>
  )
  function body() {
    if (tab === 'personal')
      return (
        <>
          <Row title={who(user)} lead={<Av id={user} size={47} />} desc={role + ' · ' + T.name} />
          <Block title="工作台">
            {pref('我的消息也靠左显示', 'left')}
            {pref('紧凑列表与导航', 'dense')}
            {pref('隐藏未读提醒圆点', 'mute')}
          </Block>
          <Block title="演示身份">
            <Select
              title="选择演示身份"
              value={user}
              options={Object.entries(T.members).map(([k, r]) => [k, who(k) + ' / ' + r])}
              on={(v) => switchTeam(T.id, v)}
            />
            <Hint>所有对话、执行与授权均为本地模拟。请使用样例资料。数据仅保存在当前浏览器中。</Hint>
            <div className="actions">
              <B i={HelpCircle} on={() => go('guide')}>
                体验指南
              </B>
              <B i={RotateCcw} tone="outline" on={resetDemo}>
                重置演示数据
              </B>
            </div>
          </Block>
        </>
      )
    if (tab === 'members')
      return (
        <>
          <Block
            title={T.name}
            action={
              <B tone="soft" on={() => manage('builder', { type: 'team', id: T.id })}>
                团队设置
              </B>
            }
          >
            {Object.entries(T.members).map(([k, r]) => (
              <Row
                key={k}
                lead={<Av id={k} />}
                title={who(k)}
                desc={humans[k][1]}
                tail={<small>{r}</small>}
              />
            ))}
          </Block>
          <Block title="任务授权">
            {tasks
              .filter((t) => t.grant && active(t))
              .map((t) => (
                <Row key={t.id} title={t.name} desc={t.access} on={() => openTask(t)}>
                  {editable(t) && <B on={() => revoke(t)}>撤回授权</B>}
                </Row>
              ))}
            <B i={ShieldCheck} on={() => go('inbox')}>
              查看授权申请
            </B>
          </Block>
          {manager &&
            T.tasks
              .filter((t) => t.secret && !allowed(t))
              .map((t, i) => <Row key={i} title="机密任务 · 正文受限" tail={<TagState s={t.state} />} />)}
        </>
      )
    if (tab === 'policy')
      return (
        <>
          <div className="toolbar">
            <Filter q={q} set={set} placeholder="搜索协作方式" />
            <B tone="primary" i={Plus} on={() => manage('policy')}>
              新建策略
            </B>
          </div>
          {search(T.policies, q).map((x) => (
            <Row
              key={x.id}
              title={x.name}
              desc={x.desc}
              lead={
                <DotIcon
                  i={x.style === 7 ? Network : x.style === 2 ? UsersRound : GitBranch}
                  tone={x.style % 2 ? 'violet' : 'azure'}
                />
              }
              tail={<small>v{x.v}</small>}
              on={() => manage('policy', { x })}
            >
              <B small i={Copy} title="复用策略" on={() => manage('policy', { from: x })} />
            </Row>
          ))}
        </>
      )
    if (tab === 'env')
      return (
        <>
          <Hint>模拟环境。仅共享明确选择的上下文与成果，不同步本机私有目录。</Hint>
          {envs.map((n, i) => (
            <Row
              key={n}
              lead={<DotIcon i={i ? Monitor : Cloud} />}
              title={n}
              desc={
                [
                  '团队可用 · 托管推理和验证',
                  '仅本人授权的代码工作区 · 本次租约',
                  '云端分析和本地构建 · 分别授权',
                ][i]
              }
              tail={<TagState s={!i || T.online ? '在线' : '离线'} />}
            >
              {i === 1 && manager && (
                <B tone="outline" on={connectivity}>
                  {T.online ? '模拟离线' : '模拟上线'}
                </B>
              )}
            </Row>
          ))}
          <Block title="使用本地环境的任务">
            {tasks
              .filter((t) => t.env !== '云端')
              .map((t) => (
                <TaskRow t={t} key={t.id} />
              ))}
          </Block>
        </>
      )
    if (!manager || viewer) return decline('需要团队管理权限才能打开此页。')
    if (tab === 'services')
      return (
        <>
          <Block title="服务入口" action={createBtn('service', {}, '发布服务')}>
            {T.services.map((x) => (
              <Row
                title={x.name}
                desc={x.scope + ' · v' + x.v}
                lead={<DotIcon i={Boxes} />}
                tail={<TagState s={x.state} />}
                key={x.id}
                on={() => panel('service', { x })}
              >
                {x.state === '已发布' && (
                  <B tone="soft" on={() => panel('call', { x })}>
                    模拟调用
                  </B>
                )}
              </Row>
            ))}
          </Block>
          <Block title="配置模板">
            {T.templates
              .filter((x) => x.live)
              .map((x) => (
                <Row key={x.id} title={x.name} desc={labelOf[x.type] + ' · v' + x.v}>
                  <B
                    small
                    on={() => {
                      x.live = false
                      commit('模板已撤回')
                    }}
                  >
                    撤回
                  </B>
                </Row>
              ))}
            <p>在团队、Bot 或 Room 的更多操作中选择「发布模板」。</p>
          </Block>
          <Block title="调用历史">
            {T.calls.map((x) => (
              <Row
                key={x.id}
                title={x.from + ' · ' + x.name}
                desc={x.time + ' · ' + x.ref}
                tail={<TagState s={x.state} />}
                on={() => panel('callDetail', { x })}
              />
            ))}
            {!T.calls.length && <Empty />}
          </Block>
        </>
      )
    if (tab === 'audit')
      return (
        <>
          <div className="toolbar">
            <Filter q={q} set={set} placeholder="筛选操作记录" />
            <Select value={whoId} on={member} options={[['', '全部成员'], ...humanOptions()]} />
          </div>
          <EventList
            list={search(
              auditEvents().filter((e) => !whoId || e.by === whoId),
              q,
            )}
          />
        </>
      )
    if (tab === 'stats')
      return (
        <>
          <Select
            title="执行主体"
            value={scope}
            options={[['', '当前团队'], ...opts(entities())]}
            on={to}
          />
          <div className="overviewGrid">
            {[
              ['已用点数', tasks.reduce((s, t) => s + t.used, 0)],
              ['执行中', tasks.filter((x) => x.state === '执行中').length],
              ['已完成', items.length],
            ].map(([n, v]) => (
              <button key={n} onClick={() => go('tasks')}>
                <span>{n}</span>
                <strong>{v}</strong>
              </button>
            ))}
          </div>
          <Line k="团队预算">
            {T.budget} 点 · 并发 {T.concurrency}{' '}
            <B small on={() => manage('builder', { type: 'team', id: T.id })}>
              调整预算
            </B>
          </Line>
          <Line k="完成比例">
            {tasks.length ? Math.round((items.length / tasks.length) * 100) + '%' : '无样本'}
          </Line>
          <Hint>
            当前身份可见的全部模拟任务，含取消记录。每推进一步消耗 320 点。真实耗时与费用暂无数据。
          </Hint>
          <Block title="异常与恢复">
            {tasks
              .filter((x) => x.reason)
              .map((t) => (
                <TaskRow t={t} key={t.id} />
              ))}
          </Block>
          <Block title="最近活动">
            <EventList list={auditEvents().slice(0, 8)} />
          </Block>
        </>
      )
    if (tab === 'tests')
      return (
        <>
          <B tone="primary" i={Play} on={() => panel('test', { id: path().tab })}>
            新建隔离评测
          </B>
          <Hint>使用样例测试集进行本地模拟，不调用真实工具和业务数据。</Hint>
          {T.tests.map((x) => (
            <Row
              key={x.id}
              title={x.name}
              desc={x.target + ' · ' + x.time}
              tail={<TagState s={x.state} />}
              on={() => panel('result', { x })}
            />
          ))}
          {!T.tests.length && <Empty title="还没有评测结果" />}
        </>
      )
    if (tab === 'evolve')
      return (
        <>
          <div className="toolbar">
            <Select options={['全部', '待评测', '待审批', '已发布', '已回滚']} value={kind} on={change} />
            <div className="fill" />
            {createBtn('proposal', {}, '提出改进')}
          </div>
          {T.proposals
            .filter((x) => kind === '全部' || x.state === kind)
            .map((x) => (
              <Row
                key={x.id}
                title={x.name}
                desc={get(T.assets, x.asset)?.name || '新增验证 Skill'}
                tail={<TagState s={x.state} />}
                on={() => panel('proposal', { x })}
              />
            ))}
        </>
      )
  }
  return (
    <Page title="管理与设置">
      <div className="settings">
        <nav>
          {settings.map(([id, n, I]) => (
            <button
              key={id}
              className={'navrow ' + (tab === id ? 'active' : '')}
              onClick={() => go('admin', id)}
            >
              <I size={17} />
              {n}
            </button>
          ))}
        </nav>
        <section>
          <h2>{section?.[1]}</h2>
          {body()}
        </section>
      </div>
    </Page>
  )
}
function ChildStatus({ t }) {
  const c = t.child
  return (
    <div className="paper">
      <div className="sectionhead">
        <h3>子委托 · {c.name}</h3>
        <TagState s={c.state} />
      </div>
      <Line k="分享范围">
        {c.scope} · 上限 {c.budget} 点
      </Line>
      {editable(t) && active(t) && (
        <div className="actions">
          {c.state === '执行中' ? (
            <>
              <B tone="soft" on={() => finishChild(t, '已通过')}>
                模拟返回
              </B>
              <B on={() => finishChild(t, '失败')}>模拟子委托失败</B>
              <B on={() => finishChild(t, '已取消')}>取消委托</B>
            </>
          ) : (
            <B on={() => panel('delegate', { t })}>更换方案</B>
          )}
          <B
            on={() => {
              log('已拒绝循环委托', t)
              commit('检测到回到源团队的委托，已拒绝', '')
            }}
          >
            模拟循环委托
          </B>
        </div>
      )}
    </div>
  )
}
function finishChild(t, state) {
  t.child.state = state
  endItems(t)
  if (state === '失败') blockTask(t, '子委托失败，等待更换方案')
  else if (state === '已通过') {
    t.used += Number(t.child.budget)
    initialize(t)
  } else stateOf(t, '已暂停', '子委托已取消')
  commit('子委托' + state, '子委托' + state, t)
}
function AdminPanel({ k, p }) {
  if (k === 'search') return <GlobalSearch />
  const { x, t, from } = p
  const target = [...entities(), ...usable(), ...T.policies],
    a = get(T.assets, x?.asset)
  const defaults = {
    policy: {
      style: 2,
      desc: '',
      speech: '保守',
      stages: '需求 / 实现 / 验收',
      gate: '审核证据',
      limit: 3,
      budget: 6000,
      ...from,
      name: from ? from.name + ' 副本' : '',
    },
    service: {
      name: '',
      scope: 'Cimi Pack',
      desc: '',
      agent: T.main || entities()[0]?.id,
      state: '已发布',
    },
    call: {
      from: x?.scope || 'Cimi Pack',
      name: '本周用户反馈趋势',
      mode: '简单问答',
      ref: '工单 #321',
      scope: '仅脱敏反馈摘要',
    },
    delegate: {
      name: '安全专项检查',
      target: D.teams.find((y) => y !== T)?.id,
      scope: '只分享待检查的脱敏摘要',
      budget: 300,
    },
    test: {
      id: p.id || target[0]?.id,
      name: '检查异常恢复',
      mode: '比较版本',
      version: '当前版本',
      result: '通过',
    },
    proposal: {
      name: '',
      asset: usable()[0]?.id || '',
      evidence: visibleTasks()[0]?.id,
      body: '',
      test: '异常恢复',
      state: '待评测',
    },
  }
  const [d, set, f] = useData(k === 'call' ? defaults.call : x || defaults[k] || {}),
    [preview, see] = use(false)
  const done = (label, fn) => (
    <B tone="primary" on={fn}>
      {label}
    </B>
  )
  if (k === 'policy') {
    const pol = () => {
      if (!d.name.trim() || d.limit < 1 || d.budget < 1) return flash('请填写名称与有效的预算和轮次')
      const obj = { ...d, style: Number(d.style) }
      if (x) version(x, obj)
      else T.policies.unshift({ ...obj, id: uid(), versions: [], v: 1 })
      onSave('策略已发布，在途任务继续使用原版本')
    }
    return (
      <Dock
        title="协作策略"
        large
        foot={
          preview ? (
            <>
              <B on={() => see(false)}>编辑</B>
              {done('发布策略', pol)}
            </>
          ) : (
            done('预览策略', () => see(true))
          )
        }
      >
        {preview ? (
          <>
            <h2>{d.name}</h2>
            <Line k="协作方式">{strategies[d.style]}</Line>
            <Line k="阶段">{d.stages}</Line>
            <Line k="放行条件">{d.gate}</Line>
            <Line k="限制">
              {d.limit} 轮 / {d.budget} 点
            </Line>
            <Line k="发言">{d.speech}</Line>
          </>
        ) : (
          <>
            {f('用一句话定义策略', 'desc', null, { area: true, placeholder: '先并行讨论，再评审汇总' })}
            <B
              i={Sparkles}
              tone="soft"
              on={() => {
                const style = [
                  /单人/,
                  /自由/,
                  /圆桌/,
                  /协调/,
                  /并行/,
                  /阶段/,
                  /评审/,
                  /自治/,
                  /混合/,
                ].findIndex((re) => re.test(d.desc))
                set({
                  style: style < 0 ? 2 : style,
                  name: d.name || d.desc.slice(0, 18) || '圆桌方案',
                  speech: /静默/.test(d.desc) ? '静默' : '保守',
                })
              }}
            >
              生成候选
            </B>
            {f('名称', 'name')}
            {f(
              '协作方式',
              'style',
              strategies.map((n, i) => [i, n]),
            )}
            {f('发言规则', 'speech', ['静默', '保守', '主动'])}
            {f('阶段（用 / 分开）', 'stages')}
            {f('放行与验证条件', 'gate')}
            <div className="pair">
              {f('轮次上限', 'limit', null, { type: 'number' })}
              {f('预算上限', 'budget', null, { type: 'number' })}
            </div>
            {x && (
              <Versions
                x={x}
                onRestore={(v) => {
                  version(x, v)
                  onSave('已恢复策略')
                }}
              />
            )}
          </>
        )}
      </Dock>
    )
  }
  if (k === 'service')
    return (
      <Dock
        title="发布服务"
        foot={
          <>
            {x && (
              <B
                on={() => {
                  x.state = x.state === '已发布' ? '已撤权' : '已发布'
                  onSave(x.state)
                }}
              >
                {x.state === '已发布' ? '撤回授权' : '恢复授权'}
              </B>
            )}
            {done('确认发布', () => {
              if (!d.name.trim() || !d.scope) return flash('请填写名称和受众')
              const value = { ...d, state: '已发布', v: (x?.v || 0) + 1 }
              if (x) Object.assign(x, value)
              else T.services.unshift({ ...value, id: uid() })
              onSave('服务已发布')
            })}
          </>
        }
      >
        {f('服务名称', 'name')}
        {f('执行入口', 'agent', [['team', T.name + '（团队）'], ...opts(entities())])}
        {f('用途与边界', 'desc', null, { area: true })}
        {f('授权应用', 'scope', ['Cimi Pack', 'Cimi One', '业务运营台'])}
        <Hint>仅回传可见状态和指定成果。内部对话、私有资源和分工不会回传。</Hint>
      </Dock>
    )
  if (k === 'call')
    return (
      <Dock
        title="模拟应用调用"
        foot={done('发起调用', () => {
          const actor = x.agent === 'team' ? T.main || entities()[0]?.id : x.agent
          if (!d.name.trim() || !actor || !entities().some((a) => a.id === actor) || x.state !== '已发布')
            return flash('执行主体不可用或请求为空')
          if (d.mode === '复杂分析' && capacity(6000)) return flash(capacity(6000))
          const c = { ...d, id: uid(), service: x.id, time: now(), state: '已回传' }
          if (d.mode === '简单问答') c.result = '本周主要反馈集中在搜索效率和权限提示。（模拟返回）'
          else {
            const task = rawTask(T, {
              agent: actor,
              name: d.name,
              call: c.id,
              ref: d.ref,
              policy: agent(actor)?.policy || 'p0',
              scope: d.scope,
              owner: user,
              reviewer: user,
            })
            c.task = task.id
            c.state = '执行中'
          }
          T.calls.unshift(c)
          commit('服务调用已记录')
          panel('callDetail', { x: c })
        })}
      >
        <Line k="授权应用">{d.from}</Line>
        {f('请求', 'name')}
        {f('调用类型', 'mode', ['简单问答', '复杂分析'])}
        {f('允许共享', 'scope')}
        {f('外部引用', 'ref')}
      </Dock>
    )
  if (k === 'callDetail')
    return (
      <Dock title="服务调用记录">
        <Block title="调用方可见内容">
          {get(T.services, x.service)?.state === '已发布' ? (
            <>
              <Line k="应用">{x.from}</Line>
              <Line k="外部引用">{x.ref}</Line>
              <Line k="状态">{x.state}</Line>
              <article className="paper">{x.result || '等待明确发布结果'}</article>
            </>
          ) : (
            <Hint warn>服务授权已撤回，调用方无法继续查看。</Hint>
          )}
        </Block>
        {get(visibleTasks(), x.task) && (
          <Block title="内部管理视图">
            <TaskRow t={get(visibleTasks(), x.task)} />
          </Block>
        )}
      </Dock>
    )
  if (k === 'delegate')
    return (
      <Dock
        title="跨团队委托"
        foot={done('确认委托', () => {
          if (!d.target || d.target === T.id) return flash('禁止循环委托')
          if (d.budget < 1 || Number(d.budget) + t.used > t.budget || !d.scope.trim())
            return flash('请核对剩余预算和明确共享范围')
          t.child = { ...d, state: '执行中' }
          endItems(t)
          stateOf(t, '已阻塞', '等待子委托返回')
          onSave('已发起模拟委托', '委托给 ' + get(D.teams, d.target).name, t)
        })}
      >
        {f(
          '服务方',
          'target',
          opts(D.teams.filter((y) => y !== T && y.services.some((s) => s.state === '已发布'))),
        )}
        {f('目标', 'name')}
        {f('共享范围', 'scope', null, { area: true })}
        {f('预算', 'budget', null, { type: 'number' })}
        <Hint>仅委托给已授权的团队服务。模拟只读检查，权限不超过父任务。</Hint>
      </Dock>
    )
  if (k === 'test') {
    const current = get(target, d.id)
    return (
      <Dock
        title="隔离评测"
        foot={done('运行模拟评测', () => {
          if (!current) return flash('请选择评测对象')
          const value = {
            ...d,
            id: uid(),
            target: current.name + ' · ' + d.version,
            time: now(),
            state: d.result === '通过' ? '已通过' : '失败',
            score: d.result === '通过' ? 5 : 3,
            object: current.id,
          }
          T.tests.unshift(value)
          commit('评测已记录')
          panel('result', { x: value })
        })}
      >
        {f('对象', 'id', opts(target))}
        {f('版本', 'version', ['当前版本', ...(current?.versions || []).map((v) => 'v' + v.v)])}
        {f('用例', 'name', ['异常恢复', '证据完整性', '权限边界'])}
        {f('运行模式', 'mode', ['比较版本', '隔离运行'])}
        {f('模拟结果', 'result', ['通过', '失败'])}
      </Dock>
    )
  }
  if (k === 'result')
    return (
      <Dock title="评测回放" foot={done('隔离重跑', () => panel('test', { id: x.object }))}>
        <TagState s={x.state} />
        <Line k="对象">{x.target}</Line>
        <Line k="用例">{x.name}</Line>
        <Line k="模拟结果">基线 3/5 · 候选 {x.score}/5</Line>
        <EventList
          list={['加载配置快照', '运行隔离用例', '检查结果 · ' + x.state].map((body) => ({
            body,
            time: x.time,
            by: user,
          }))}
        />
      </Dock>
    )
  if (k === 'proposal') {
    const run = () => {
      x.score = d.test === '失败用例' ? 2 : 5
      x.state = x.score < 4 ? '评测失败' : '待审批'
      commit('评测结果已更新')
    }
    const publish = () => {
      if (x.state !== '待审批') return
      if (a) {
        x.previous = copy({ ...a, versions: [] })
        version(a, { body: a.body + '\n' + x.body })
        x.version = a.v
      } else {
        const asset = {
          id: uid(),
          name: x.name,
          type: '验证 Skill',
          source: '能力改进',
          state: '已发布',
          author: user,
          scope: '团队',
          v: 1,
          body: x.body,
          versions: [],
        }
        T.assets.unshift(asset)
        x.asset = asset.id
        x.version = 1
      }
      x.state = '已发布'
      onSave('能力已发布，已有任务保持原配置')
    }
    return (
      <Dock
        title="能力改进"
        foot={
          !x ? (
            done('提交提案', () => {
              if (!d.name.trim() || !d.body.trim()) return flash('请补全名称与变更')
              T.proposals.unshift({ ...d, id: uid() })
              onSave('已提交改进提案')
            })
          ) : x.state === '已发布' ? (
            done('回滚版本', () => {
              if (a.v !== x.version) return flash('存在后续版本，请到资产详情核对')
              if (x.previous) version(a, { body: x.previous.body })
              else a.state = '候选'
              x.state = '已回滚'
              onSave('已回滚')
            })
          ) : x.state === '已回滚' ? null : (
            <>
              <B tone="outline" on={run}>
                模拟评测
              </B>
              {x.state === '待审批' && done('批准并发布', publish)}
            </>
          )
        }
      >
        {!x ? (
          <>
            {f('改进名称', 'name')}
            {f('目标资产', 'asset', [['', '新增验证 Skill'], ...opts(usable())])}
            {f('依据任务', 'evidence', opts(visibleTasks()))}
            {f('改进内容', 'body', null, { area: true })}
          </>
        ) : (
          <>
            <h3>{x.name}</h3>
            <TagState s={x.state} />
            {get(visibleTasks(), x.evidence) && <TaskRow t={get(visibleTasks(), x.evidence)} />}
            <Block title="版本差异">
              <p>{x.previous?.body || a?.body || '无原版本'}</p>
              <div className="hint">+ {x.body}</div>
            </Block>
            {f('评测用例', 'test', ['异常恢复', '证据完整性', '失败用例'])}
            {x.score && <Line k="模拟对比">已发布 3/5 · 候选 {x.score}/5</Line>}
            <Hint>仅修改能力定义，不增加可用权限。正在执行的任务保持原快照。</Hint>
          </>
        )}
      </Dock>
    )
  }
  return (
    <Dock title="工作区">
      <Empty />
    </Dock>
  )
}
function GlobalSearch() {
  const [q, set] = use(''),
    groups = [
      ['团队', D.teams.filter((t) => t.members[user]), (x) => switchTeam(x.id)],
      ['Bot 与 Room', entities().filter((x) => x.members || !viewer), (x) => roomGo(x.id)],
      ['会话', T.sessions.filter((x) => !x.archived && canSession(x)), (x) => roomGo(x.agent, x.id)],
      ['任务', visibleTasks(), openTask],
      ['成果', visibleArts(), (x) => panel('art', { id: x.id }, true)],
      ['资产', T.assets.filter(assetAllowed), (x) => panel('asset', { id: x.id }, true)],
      ['自动化', T.routines, (x) => go('routines', x.id)],
      ['设置', settings.map(([id, name]) => ({ id, name })), (x) => go('admin', x.id)],
    ]
  useEffect(() => {
    document.querySelector('.dock .filter input')?.focus()
  }, [])
  return (
    <Dock title="全局搜索">
      <Filter q={q} set={set} placeholder="搜索名称、内容或编号" />
      {groups.map(([n, list, open]) => {
        const result = search(list, q)
        return result.length ? (
          <Block key={n} title={n}>
            {result.slice(0, q ? 12 : 3).map((x) => (
              <Row key={x.id} title={x.name} on={() => open(x)} tail={<ChevronRight size={16} />} />
            ))}
          </Block>
        ) : null
      })}
      {groups.every(([, items]) => !search(items, q).length) && <Empty title="没有可见的结果" />}
    </Dock>
  )
}
const routes = [
  [
    '寻找专业专家',
    '在 Main Bot 点击「找专家」并发送。进入数据库专家私聊，试一个问题，选中回复下的分享按钮，发到指定 Room。',
    'chat/main',
    Search,
  ],
  [
    '产品设计专家团',
    '组建产品、架构和体验专家团，加入周岚。进入小队讨论工作台改版，确认结论并发布。',
    'chat/studio',
    Shapes,
  ],
  [
    '软件小队自主交付',
    '在软件开发小队的公共讨论中点「支付链路重构」。在聊天里询问进度，展开右侧任务图，模拟执行后驳回、复核并验收 v2。',
    'chat/dev',
    GitBranch,
  ],
  [
    '受限协作与授权',
    '处理供应商接入授权。切换到陈宇，在团队与权限中检查机密任务的可见范围。',
    'inbox',
    ShieldCheck,
  ],
  [
    '持续运营与自动化',
    '打开每周用户反馈分析，模拟触发和重复触发，再模拟失败，从运行记录重试。',
    'routines/weekly',
    CalendarClock,
  ],
  [
    '跨团队委托',
    '模拟调用产品洞察服务，选择复杂分析。进入任务的运行与权限，委托另一团队，模拟失败与恢复。',
    'admin/services',
    Network,
  ],
  ['本地与云端协作', '查看等待中的本地构建检查，模拟上线，回到任务继续执行。', 'admin/env', Monitor],
  [
    '能力改进',
    '检查变更的依据及差异，模拟评测、批准发布，再查看新版本并尝试回滚。',
    'admin/evolve',
    Sparkles,
  ],
]
function Guide() {
  function enter(route) {
    if (T.id !== 'product' || user !== 'lin') {
      D.team = 'product'
      D.user = 'lin'
      busy = {}
      sync()
      prepareConversations()
      persist()
    }
    go(...route.split('/'))
  }
  return (
    <Page
      title="体验指南"
      subtitle="使用产品与研发团队的林越身份体验。所有响应、执行、授权和外部调用均为本地模拟。"
      actions={
        <B i={RotateCcw} tone="outline" on={resetDemo}>
          重置演示数据
        </B>
      }
    >
      <div className="grid routes">
        {routes.map(([n, desc, link, I], i) => (
          <article className="tile" key={n}>
            <div className="sectionhead">
              <DotIcon i={I} tone={['azure', 'violet', 'green', 'amber'][i % 4]} />
              <small>场景 {String.fromCharCode(65 + i)}</small>
            </div>
            <h3>{n}</h3>
            <p>{desc}</p>
            <B tone="soft" on={() => enter(link)}>
              进入场景
              <ArrowRight size={16} />
            </B>
          </article>
        ))}
      </div>
    </Page>
  )
}
