function TaskRow({ t, full = false }) {
  return (
    <Row
      title={t.name}
      desc={
        'T-' +
        t.number +
        ' · ' +
        who(t.agent) +
        (full ? ' · ' + who(t.owner) + '负责 · ' + t.due + ' 截止' : '')
      }
      lead={full ? <Av id={t.agent} size={38} /> : null}
      tail={<TagState s={t.state} />}
      on={() => openTask(t)}
    >
      {full && <B i={ChevronRight} title="任务详情" on={() => openTask(t)} />}
    </Row>
  )
}
function Tasks() {
  const [q, set] = use(''),
    [tab, pick] = use(path().id === 'goals' ? '目标与职责' : '列表'),
    [filters, change] = use({})
  const filter = (k, label, options) => (
    <Select
      title={label}
      value={filters[k] || ''}
      options={[['', label], ...options]}
      on={(v) => change({ ...filters, [k]: v })}
    />
  )
  const list = search(visibleTasks(), q).filter((t) =>
    Object.keys(filters).every(
      (k) =>
        !filters[k] ||
        (k === 'due'
          ? filters[k] === '本周内'
            ? t.due <= day(7)
            : t.due < day(0)
          : k === 'source'
            ? source(t) === filters[k]
            : t[k] === filters[k]),
    ),
  )
  function source(t) {
    return t.routine ? '自动化' : t.origin ? '会话' : t.call ? '服务' : '手动创建'
  }
  const cols = [
    ['未开始', '等待中', '待讨论'],
    ['执行中', '执行中', '返工中'],
    ['需关注', '已暂停', '已阻塞', '失败'],
    ['待确认', '待验证', '待复核', '待验收'],
    ['已结束', '已完成', '已取消'],
  ]
  return (
    <Page
      wide
      title="协作任务"
      subtitle={'当前团队有 ' + visibleTasks().filter(active).length + ' 项任务尚未结束'}
      actions={
        !viewer &&
        (tab === '目标与职责' ? createBtn('goal', {}, '新建目标') : createBtn('newTask', {}, '发起任务'))
      }
    >
      <Tabs items={['列表', '看板', '目标与职责']} value={tab} on={pick} />
      {tab === '目标与职责' ? (
        <div className="grid">
          {T.goals.map((x) => (
            <article className="tile" key={x.id}>
              <div className="sectionhead">
                <DotIcon i={Target} />
                <TagState s={x.state} />
              </div>
              <h3>{x.name}</h3>
              <p>
                {x.type} · {x.target}
              </p>
              <B tone="soft" on={() => panel('goal', { x })}>
                查看关联工作
              </B>
            </article>
          ))}
          {!T.goals.length && <Empty />}
        </div>
      ) : (
        <>
          <div className="toolbar">
            <Filter q={q} set={set} placeholder="搜索任务、编号或关联对象" />
            {filter('state', '全部状态', [...new Set(visibleTasks().map((x) => x.state))])}
            {filter('source', '全部来源', ['自动化', '会话', '服务', '手动创建'])}
            {filter('owner', '责任人', humanOptions())}
            {filter('agent', 'Bot 或 Room', opts(entities()))}
            {filter('due', '截止时间', ['本周内', '已逾期'])}
            {filter('ref', '关联对象', [
              ...new Set(
                visibleTasks()
                  .map((t) => t.ref)
                  .filter(Boolean),
              ),
            ])}
            <B
              i={RotateCcw}
              title="清空筛选"
              on={() => {
                change({})
                set('')
              }}
            />
          </div>
          {!list.length ? (
            <Empty title="没有匹配的任务" />
          ) : tab === '列表' ? (
            list.map((t) => <TaskRow t={t} key={t.id} full />)
          ) : (
            <div className="board">
              {cols.map(([n, ...states]) => {
                const arr = list.filter((x) => states.includes(x.state))
                return (
                  <section key={n}>
                    <div className="sectionhead">
                      <h3>{n}</h3>
                      <small>{arr.length}</small>
                    </div>
                    {arr.map((x) => (
                      <button className="boardcard" key={x.id} onClick={() => openTask(x)}>
                        <small>T-{x.number}</small>
                        <b>{x.name}</b>
                        <TagState s={x.state} />
                        <div className="sectionhead">
                          <Av id={x.agent} />
                          <small>{x.due.slice(5)} 截止</small>
                        </div>
                      </button>
                    ))}
                  </section>
                )
              })}
            </div>
          )}
        </>
      )}
    </Page>
  )
}
const approvalNeeded = (d) => levels.indexOf(d.access) > 1
function capacity(budget) {
  if (Number(budget) < 1) return '请填写有效预算'
  if (T.tasks.filter((t) => ['执行中', '返工中'].includes(t.state)).length >= Number(T.concurrency))
    return '已达并发上限，请暂停其他任务或调整团队设置'
  if (T.tasks.reduce((n, t) => n + t.used, 0) >= Number(T.budget)) return '团队预算不足，请调整团队设置'
}
function NewTask({ p }) {
  const a = agent(p.agent) || visibleRooms()[0] || entities()[0],
    s = get(T.sessions, p.origin)
  const key = slot('task') + (p.card?.id || p.origin || p.agent || '') + (p.quote || p.name || '')
  const [tab, pick] = use('目标')
  const [d, set, f] = useData(
    {
      name: p.name || '',
      agent: a?.id,
      policy: p.policy || a?.policy || 'p0',
      origin: p.origin,
      quote: p.quote || '',
      ref: p.ref || '',
      owner: user,
      reviewer: user,
      mode: p.mode || '协作',
      due: day(3),
      priority: '普通',
      goal: p.goal || '',
      criteria: p.criteria || '目标场景通过，给出可复核的证据和风险说明',
      scope: '限定在授权资料内，不修改生产数据',
      output: '交付报告',
      access: levels[1],
      env: '云端',
      budget: 6000,
      assets: p.assets || [],
      start: '立即执行',
      allowed: [],
      private: !!s && !s.room,
      secret: false,
    },
    key,
  )
  const actor = agent(d.agent),
    readOnly = ['咨询', '评审'].includes(d.mode)
  function start() {
    if (!requireWrite()) return
    if (p.card?.created) return openTask(get(T.tasks, p.card.created))
    if (d.secret && !d.allowed.includes(user)) d.allowed = [...d.allowed, user]
    if (!d.name.trim() || !d.criteria.trim() || !d.scope.trim() || !d.due)
      return flash('请补全目标、成功条件、范围与截止日期')
    if (!actor || actor.off || actor.archived) return flash('请先选择可用的 Bot 或 Room')
    if (readOnly && approvalNeeded(d)) return flash('当前模式仅允许建议或只读')
    const issue = capacity(d.budget)
    if (d.start === '立即执行' && issue) return flash(issue)
    const t = rawTask(T, {
      ...d,
      budget: Number(d.budget),
      private: d.private && !actor.members,
      policy: actor.members ? d.policy : 'p0',
      owner: d.private && !actor.members ? user : d.owner,
      reviewer: d.private && !actor.members ? user : d.reviewer,
    })
    if (t.secret) t.allowed = [...new Set([user, ...t.allowed])]
    if (t.start === '先讨论') {
      t.state = '待讨论'
      t.nodes = []
    } else initialize(t)
    const source = s || (!p.origin && actor.members && !t.secret ? publicSession(t.agent) : null)
    if (source && canSession(source)) {
      t.origin = source.id
      if (p.card && source.msgs.includes(p.card)) {
        Object.assign(p.card, {
          body: '任务已创建，后续进展会同步到这张卡片。',
          card: 'taskLink',
          data: t.id,
        })
      } else attachTaskCard(source, t, user)
    }
    ensureTaskSession(t)
    if (p.card) p.card.created = t.id
    delete D.forms[key]
    commit('已创建任务', '确认目标和范围', t)
    openTask(t)
  }
  if (!a)
    return (
      <Dock title="发起任务">
        <Empty title="还没有执行主体">
          <B on={() => manage('builder', { type: 'bot' }, true)}>创建 Bot</B>
        </Empty>
      </Dock>
    )
  return (
    <Dock
      title="发起任务"
      large
      foot={
        <>
          <B on={close}>取消</B>
          {tab !== '确认' ? (
            <B tone="primary" on={() => pick(tab === '目标' ? '范围与授权' : '确认')}>
              下一步
            </B>
          ) : (
            <B tone="primary" on={start}>
              确认创建任务
            </B>
          )}
        </>
      }
    >
      <Tabs items={['目标', '范围与授权', '确认']} value={tab} on={pick} />
      {tab === '目标' ? (
        <>
          {f('任务目标', 'name', null, { required: true, placeholder: '想完成什么？' })}
          <label className="field">
            <span>执行主体</span>
            <Select
              value={d.agent}
              options={opts(entities())}
              title="执行主体"
              on={(id) =>
                set({
                  agent: id,
                  policy: agent(id).policy || 'p0',
                  private: !agent(id).members && d.private,
                })
              }
            />
          </label>
          <div className="pair">
            {f('工作模式', 'mode', modes)}
            {actor?.members ? f('协作策略', 'policy', opts(T.policies)) : f('执行环境', 'env', envs)}
          </div>
          <Hint>
            {actor?.members ? get(T.policies, d.policy)?.desc : '由专业 Bot 单独执行。'}{' '}
            工作模式不会提升权限。
          </Hint>
          {f('成功条件', 'criteria', null, { required: true, area: true })}
          {f('期望产物', 'output')}
          {f('启动方式', 'start', ['立即执行', '先讨论'])}
          <div className="pair">
            {f('真人责任人', 'owner', humanOptions())}
            {f('成果验收人', 'reviewer', humanOptions())}
          </div>
          <div className="pair">
            {f('优先级', 'priority', ['高', '普通', '低'])}
            {f('截止日期', 'due', null, { type: 'date' })}
          </div>
        </>
      ) : tab === '范围与授权' ? (
        <>
          {f('范围与约束', 'scope', null, { area: true })}
          {f('工作对象（可选）', 'ref', null, { placeholder: '仓库 / 工单 / 项目' })}
          {f('关联目标', 'goal', [['', '不关联'], ...opts(T.goals)])}
          <div className="pair">
            {f('执行环境', 'env', envs)}
            {f('预算（点）', 'budget', null, { type: 'number' })}
          </div>
          {f('授权级别', 'access', readOnly ? levels.slice(0, 2) : levels)}
          {approvalNeeded(d) && <Hint warn>需额外批准。批准前任务不会执行。</Hint>}
          {!actor?.members && f('仅自己可见', 'private', null, { check: true })}
          {f('机密任务', 'secret', null, { check: true })}
          {d.secret && (
            <>
              <p>仅创建者、责任人、验收人和获准人员可读。</p>
              <Pick options={humanOptions()} values={d.allowed} on={(v) => set('allowed', v)} />
            </>
          )}
          <AssetPick d={d} set={set} />
          {!!p.quote && f('选定分享的原文', 'quote', null, { area: true })}
        </>
      ) : (
        <>
          <h2>{d.name || '请先填写任务目标'}</h2>
          <Line k="执行">
            {actor?.name} · {d.mode} · {get(T.policies, d.policy)?.name}
          </Line>
          <Line k="责任与验收">
            {who(d.owner)} / {who(d.reviewer)}
          </Line>
          <Line k="成功条件">{d.criteria}</Line>
          <Line k="工作范围">{d.scope}</Line>
          <Line k="执行条件">
            {d.env} · {d.budget} 点 · {d.access}
          </Line>
          <Line k="启动方式">{d.start}</Line>
          <Line k="输入资料">
            {usable()
              .filter((x) => d.assets.includes(x.id))
              .map((x) => x.name)
              .join('、') || '无'}
          </Line>
          {d.quote && <blockquote>{d.quote}</blockquote>}
          <Hint>
            {d.secret ? '仅获准人员可见。' : d.private ? '仅当前身份可见。' : '任务在本团队可见。'}{' '}
            不附带其余会话记录。任务执行及验证均为本地模拟。
          </Hint>
        </>
      )}
    </Dock>
  )
}
const taskArts = (t) => visibleArts().filter((x) => x.task === t.id)
const endItems = (t) => T.items.filter((i) => i.task === t.id).forEach((i) => (i.done = true))
function stateOf(t, state, reason = '') {
  const old = t.state,
    changed = old !== state || t.reason !== reason
  t.state = state
  t.reason = reason
  if (changed) changedState(t, old)
  const r = get(T.runs, t.run)
  if (r) Object.assign(r, { state, reason })
  const c = get(T.calls, t.call)
  if (c) c.state = state
}
function blockTask(t, reason, type = '异常') {
  stateOf(t, '已阻塞', reason)
  attention(T, t, type, reason, { who: t.owner })
}
function initialize(t) {
  if ((t.denied || approvalNeeded(t)) && !t.grant) return blockTask(t, '等待批准 ' + t.access, '授权')
  if (t.env !== '云端' && !T.online) {
    stateOf(t, '等待中', '等待本地环境连接')
    t.wait = '本地上线'
    return
  }
  stateOf(t, '执行中')
}
function ready(t, n) {
  return n.dep.every((k) => get(t.nodes, k)?.state === '已完成')
}
function advance(t, all = false) {
  if (!editable(t) || !['执行中', '返工中'].includes(t.state)) return
  if (t.env !== '云端' && !T.online) {
    initialize(t)
    return commit('等待本地上线', '本地离线，已保留进度', t)
  }
  if (t.grant && t.grant < Date.now()) {
    t.grant = 0
    initialize(t)
    return commit('授权已过期', '授权已过期', t)
  }
  do {
    const n = t.nodes.find((x) => x.state !== '已完成' && ready(t, x) && x.who)
    if (!n) {
      blockTask(t, '等待成员认领')
      return commit(t.reason, t.reason, t)
    }
    if (
      t.used + 320 > Math.min(t.budget, t.snapshot.policy?.budget || Infinity) ||
      T.tasks.reduce((sum, x) => sum + x.used, 0) + 320 > T.budget
    ) {
      blockTask(t, '预算不足，请调整预算')
      return commit(t.reason, t.reason, t)
    }
    if (agent(n.who)?.off) {
      blockTask(t, '执行成员不可用，请重新分配')
      return commit(t.reason, t.reason, t)
    }
    n.state = '已完成'
    n.evidence = n.name + ' · ' + who(n.who) + ' 已提交模拟结果'
    t.used += 320
    log(n.evidence, t)
    say(t.session, n.who, '已完成「' + n.name + '」。', { step: n.id })
    const next = t.nodes.filter((x) => x.state !== '已完成' && ready(t, x) && x.who)
    next.forEach((x) => (x.state = '执行中'))
    if (!all && t.snapshot.policy?.style !== 5 && next.some((x) => x.dep.includes(n.id))) postPlan(t)
    if (t.nodes.every((x) => x.state === '已完成')) {
      const body =
        t.name +
        '\n\n' +
        (t.agent === 'dev'
          ? '模拟代码变更\n保留旧接口，在隔离分支增加超时重试和错误处理。\n\n'
          : t.agent === 'ops'
            ? '模拟分析\n高频反馈集中于查找和权限说明，建议优先改善首次使用路径。\n\n'
            : '建议先验证高频路径，检查异常恢复，再确认交付范围。\n\n') +
        t.nodes.map((x, i) => i + 1 + '. ' + x.evidence).join('\n') +
        '\n\n验收依据\n' +
        t.criteria +
        (t.issue ? '\n\n已修订 · ' + t.issue : '')
      const art = artifact(T, t, body, '待验证')
      stateOf(t, '待验证')
      endItems(t)
      log('候选成果 v' + art.v + ' 已提交，等待验证', t)
      persist()
      panel('art', { id: art.id })
      return
    }
    if (t.snapshot.policy?.style === 5) {
      t.wait = '阶段放行'
      stateOf(t, '等待中', '等待阶段放行')
      attention(T, t, '放行', t.reason)
      break
    }
  } while (all)
  commit('任务进度已更新', '', t)
}
function retryTask(t) {
  const issue = capacity(t.budget)
  if (issue) return flash(issue)
  if (t.child && ['失败', '执行中'].includes(t.child.state)) return flash('请先处理子委托')
  if (agent(t.agent)?.off || agent(t.agent)?.archived) return flash('请先恢复执行主体')
  if (t.state === '待讨论' && !t.nodes.length) {
    const snapshot = t.snapshot
    t.nodes = plan(
      { ...T, rooms: snapshot.agent?.members ? [snapshot.agent] : [], policies: [snapshot.policy] },
      t,
    )
  }
  endItems(t)
  initialize(t)
  commit('状态已更新', '恢复执行检查', t)
}
function wake(t, signal) {
  if (t.state !== '等待中' || signal !== t.wait || (signal === '本地上线' && !T.online))
    return flash('条件未满足，继续等待')
  t.wait = ''
  retryTask(t)
}
function cancelTask(t) {
  ask(
    '取消任务',
    '尚未执行的工作和等待条件会停止。已经提交的操作仍需核对。',
    () => {
      stateOf(t, '已取消')
      if (t.child) t.child.state = '已取消'
      t.wait = ''
      endItems(t)
      hide()
      commit('已取消', '取消任务，保留执行记录', t)
    },
    '取消任务',
    true,
  )
}
function roleOf(t) {
  return t.snapshot.policy?.name || '单人执行'
}
function TaskBrief({ t }) {
  return (
    <article className="taskBrief">
      <div className="sectionhead">
        <div className="taskSubject">
          <SquareCheckBig size={16} />
          T-{t.number}
        </div>
        <small>
          {roleOf(t)} · {t.mode}模式
        </small>
      </div>
      <h3>{t.name}</h3>
      <p>{t.criteria}</p>
      {t.quote && <blockquote>{t.quote}</blockquote>}
      <div className="briefBottom">
        <Stack ids={taskMembers(t)} size={23} />
        <small>
          {who(t.owner)} 负责 · {t.due} 截止
        </small>
      </div>
    </article>
  )
}
function revealTaskGraph(t) {
  hide()
  prefs()[panelKey(null, t)] = true
  D.last['tab/' + slot(t.id)] = '任务图'
  persist()
  draw()
}
function Task({ t }) {
  const [signal, fire] = use('')
  const running = ['执行中', '返工中'].includes(t.state),
    can = editable(t),
    art = taskArts(t)[0]
  const permissions = visibleItems().find((x) => x.task === t.id && x.type === '授权')
  const config = () => panel('control', { t })
  const a = agent(t.agent) || t.snapshot.agent,
    s = t.session
  const sideGraph = !pane && showSide(null, t) && (D.last['tab/' + slot(t.id)] || '任务图') === '任务图'
  function controls() {
    if (!can) return null
    if (running)
      return (
        <>
          <B
            i={Pause}
            tone="outline"
            on={() => {
              stateOf(t, '已暂停')
              commit('任务已暂停', '手动暂停', t)
            }}
          >
            暂停
          </B>
          <B tone="outline" i={Play} on={() => advance(t)}>
            推进一步
          </B>
          <B i={CirclePlay} tone="primary" on={() => advance(t, true)}>
            模拟执行
          </B>
        </>
      )
    if (t.state === '等待中')
      return t.wait === '本地上线' ? (
        <B tone="primary" on={() => go('admin', 'env')}>
          连接本地环境
        </B>
      ) : (
        <B tone="primary" on={() => wake(t, t.wait)}>
          模拟条件满足
        </B>
      )
    if (permissions)
      return (
        <B tone="primary" on={() => panel('item', { i: permissions })}>
          处理授权
        </B>
      )
    if (['待讨论', '已暂停', '已阻塞', '失败'].includes(t.state))
      return (
        <B tone="primary" on={() => retryTask(t)}>
          {t.state === '待讨论' ? '开始执行' : t.state === '失败' ? '重试' : '恢复执行'}
        </B>
      )
    if (art)
      return (
        <B i={FileCheck2} tone="primary" on={() => panel('art', { id: art.id })}>
          {active(t) ? '检查成果' : '查看成果'}
        </B>
      )
  }

  return (
    <div className="chatview taskThread">
      <div className="taskBar">
        <TagState s={t.state} />
        <span className="cut taskBarName">任务会话</span>
        <div className="fill" />
        {controls()}
        {can && active(t) && <B i={Settings2} title="运行与权限" on={config} />}
        {can && active(t) && (
          <Drop
            title="任务操作"
            items={[
              ['变更约定', () => panel('contract', { t }), PenLine],
              ['取消任务', () => cancelTask(t), StopCircle, 'red'],
            ]}
          />
        )}
        {!sideGraph && (
          <B i={GitBranch} tone="soft" title="打开任务图" on={() => revealTaskGraph(t)}>
            任务图
          </B>
        )}
      </div>
      <ThreadMessages a={a} s={s} t={t}>
        {t.reason && <Hint warn>{t.reason}</Hint>}
        {t.child && <ChildStatus t={t} />}
        {t.state === '等待中' && t.wait !== '本地上线' && can && (
          <div className="toolbar">
            <input
              value={signal}
              className="entry"
              placeholder={'等待事件 · ' + t.wait}
              onChange={(e) => fire(e.target.value)}
            />
            <B tone="outline" on={() => wake(t, signal)}>
              发送模拟事件
            </B>
          </div>
        )}
      </ThreadMessages>
      <div className="measure">
        <Composer a={a} s={s} t={t} />
      </div>
    </div>
  )
}
function TaskGraph({ t }) {
  const running = ['执行中', '返工中'].includes(t.state),
    can = editable(t)
  const progress = t.nodes.filter((x) => x.state === '已完成').length
  const stage = (n) => (n.dep.length ? 1 + Math.max(...n.dep.map((id) => stage(get(t.nodes, id)))) : 0)
  const ranks = [...new Set(t.nodes.map(stage))].sort((a, b) => a - b)

  return (
    <section className="graphTab">
      <div className="sectionhead">
        <h3>{roleOf(t)}</h3>
        {running && can && (
          <B small i={Plus} tone="soft" on={() => panel('node', { t })}>
            添加工作
          </B>
        )}
      </div>
      {t.nodes.length === 0 ? (
        <Empty title="先讨论目标" desc="开始执行后，小队会按协作策略分工。" />
      ) : (
        <>
          <div className="statusline">
            <span>
              完成 {progress} / {t.nodes.length} 项
            </span>
            <div className="meter">
              <i style={{ width: (progress / t.nodes.length) * 100 + '%' }} />
            </div>
            <small>{Math.round((progress / t.nodes.length) * 100)}%</small>
          </div>
          <div className="flow">
            {ranks.map((i, index) => (
              <React.Fragment key={i}>
                {index > 0 && (
                  <div className="connector">
                    <ArrowDown size={19} />
                  </div>
                )}
                <div className="rank">
                  {t.nodes
                    .filter((n) => stage(n) === i)
                    .map((n) => (
                      <button
                        key={n.id}
                        className={'node ' + (n.state === '执行中' && running ? 'current' : '')}
                        onClick={() => panel('node', { t, n })}
                      >
                        <div className="sectionhead">
                          <Av id={n.who} size={33} />
                          <TagState s={n.state} />
                        </div>
                        <h3>{n.name}</h3>
                        <small>
                          {who(n.who)}
                          {n.dep.length ? ' · 依赖 ' + n.dep.length + ' 项' : ''}
                        </small>
                        {n.state === '执行中' && running && <span className="livebar" />}
                      </button>
                    ))}
                </div>
              </React.Fragment>
            ))}
          </div>

          <small className="graphHint">点工作项查看依赖、分工与证据</small>
        </>
      )}
    </section>
  )
}
function TaskPanel({ k, p }) {
  const { t, n, x } = p,
    ro = viewer || (t && (!editable(t) || !active(t)))
  const [d, set, f] = useData(
    k === 'goal'
      ? x || {
          name: '',
          target: '',
          source: '任务验收记录',
          state: '进行中',
          type: '有限目标',
          due: day(14),
        }
      : k === 'node'
        ? n || node('', '')
        : k === 'contract'
          ? {
              name: t.name,
              criteria: t.criteria,
              scope: p.request ? t.scope + '\n' + p.request : t.scope,
              due: t.due,
              ref: t.ref,
              reviewer: t.reviewer,
              goal: t.goal,
              assets: t.assets || [],
              allowed: t.allowed || [],
            }
          : { budget: t.budget, env: t.env, wait: '外部确认', extra: t.extra || [], owner: t.owner },
  )
  if (k === 'goal')
    return (
      <Dock
        title="目标与职责"
        foot={
          !ro && (
            <B
              tone="primary"
              on={() => {
                if (!d.name || !d.target) return flash('请填写目标和指标')
                if (x) Object.assign(x, d)
                else T.goals.unshift({ ...d, id: uid() })
                onSave('目标已保存')
              }}
            >
              保存目标
            </B>
          )
        }
      >
        {f('名称', 'name')}
        {f('类型', 'type', ['有限目标', '长期职责'])}
        {f('指标', 'target')}
        {f('指标来源', 'source')}
        {f('工作对象', 'ref')}
        {d.type === '有限目标' && f('截止日期', 'due', null, { type: 'date' })}
        {f('状态', 'state', ['进行中', '已暂停', '已结束'])}
        {x && (
          <Block
            title="关联工作"
            action={
              !viewer && (
                <B small on={() => panel('newTask', { goal: x.id }, true)}>
                  发起任务
                </B>
              )
            }
          >
            {visibleTasks()
              .filter((t) => t.goal === x.id)
              .map((t) => (
                <TaskRow t={t} key={t.id} />
              ))}
            {T.routines
              .filter((r) => r.goal === x.id)
              .map((r) => (
                <Row key={r.id} title={r.name} desc={r.rule} on={() => go('routines', r.id)} />
              ))}
            {visibleArts()
              .filter((a) => get(T.tasks, a.task)?.goal === x.id)
              .map((a) => (
                <ArtRow key={a.id} a={a} />
              ))}
          </Block>
        )}
      </Dock>
    )
  if (k === 'node') {
    const locked = ro || !['执行中', '返工中'].includes(t.state) || n?.state === '已完成'
    const save = () => {
      if (!d.name.trim()) return flash('请填写工作内容')
      const ancestral = (id) => id === d.id || get(t.nodes, id)?.dep.some(ancestral)
      if (d.dep.some(ancestral)) return flash('检测到循环依赖，调整后再保存')
      const item = { ...d, state: !d.who ? '待认领' : ready(t, d) ? '执行中' : '等待中' }
      if (n) Object.assign(n, item)
      else t.nodes.push(item)
      say(
        t.session,
        'system',
        '「' + item.name + '」' + (item.who ? '交由' + who(item.who) + '负责' : '等待认领'),
        { event: true },
      )
      onSave('任务图已更新', item.name + ' 交由 ' + who(item.who), t)
    }
    const assign = [...new Set([...(agent(t.agent)?.members || [t.agent]), t.owner, ...(t.extra || [])])]
    return (
      <Dock
        title={n ? n.name : '添加工作'}
        foot={
          !locked && (
            <>
              <B on={() => set('who', user)}>我来认领</B>
              <B tone="primary" on={save}>
                保存分工
              </B>
            </>
          )
        }
      >
        {f('工作内容', 'name', null, { disabled: locked })}
        {f('分配给', 'who', [['', '等待认领'], ...assign.map((id) => [id, who(id)])], { disabled: locked })}
        <Block title="前置工作">
          <Pick
            options={opts(t.nodes.filter((x) => x !== n))}
            values={d.dep}
            on={(v) => !locked && set('dep', v)}
          />
        </Block>
        <Line k="交付证据">{n?.evidence || '尚未提交'}</Line>
        <Hint>没有前置依赖的工作可同时执行。添加成员后可以在此交接。</Hint>
      </Dock>
    )
  }
  if (k === 'contract')
    return (
      <Dock
        title="变更约定"
        foot={
          !ro && (
            <B
              tone="primary"
              on={() => {
                if (!d.name.trim() || !d.criteria.trim()) return flash('请填写目标和成功条件')
                const history = t.name + ' / ' + t.criteria + ' → ' + d.name + ' / ' + d.criteria
                t.history.push(history)
                Object.assign(t, d)
                t.session.name = t.name
                say(t.session, user, '已确认任务约定。' + (p.request ? ' ' + p.request : ''), {
                  event: true,
                })
                T.items.filter((i) => i.task === t.id && !i.done).forEach((i) => (i.who = t.reviewer))
                onSave('变更已记录', history, t)
              }}
            >
              保存变更
            </B>
          )
        }
      >
        {p.request && <Hint>已将建议带入工作范围。请检查内容，保存后才会生效。</Hint>}
        {f('目标', 'name')}
        {f('成功条件', 'criteria', null, { area: true })}
        {f('工作范围', 'scope')}
        {f('工作对象', 'ref')}
        {f('截止日期', 'due', null, { type: 'date' })}
        {f('验收人', 'reviewer', humanOptions())}
        {f('关联目标', 'goal', [['', '不关联'], ...opts(T.goals)])}
        <AssetPick d={d} set={set} />
        {t.secret && (
          <Block title="获准成员">
            <Pick options={humanOptions()} values={d.allowed} on={(v) => set('allowed', v)} />
          </Block>
        )}
      </Dock>
    )
  const running = ['执行中', '返工中'].includes(t.state)
  function event(kind, reason) {
    endItems(t)
    stateOf(t, kind, reason)
    onSave(reason, reason, t)
  }
  return (
    <Dock
      title="运行与权限"
      foot={
        !ro && (
          <B
            tone="primary"
            on={() => {
              if (d.budget < t.used || d.budget < 1) return flash('预算不能低于已使用量')
              Object.assign(t, { extra: d.extra, owner: d.owner, budget: Number(d.budget), env: d.env })
              if (running || t.wait === '本地上线') initialize(t)
              onSave('已更新运行配置', '交接与运行配置已确认', t)
            }}
          >
            保存运行配置
          </B>
        )
      }
    >
      <Hint>当前已使用 {t.used} 点。预算与权限控制均为模拟。</Hint>
      {f('预算上限', 'budget', null, { type: 'number' })}
      {f('环境', 'env', envs)}
      {f('责任人', 'owner', humanOptions())}
      <Block title="邀请其他成员">
        <Pick options={[...humanOptions(), ...botOptions()]} values={d.extra} on={(v) => set('extra', v)} />
        <B small on={() => manage('builder', { type: 'bot' }, true)}>
          申请或创建新 Bot
        </B>
      </Block>
      {running && !ro && (
        <>
          <Block title="条件与干预">
            {f('等待事件名称', 'wait')}
            <div className="actions">
              <B
                tone="outline"
                on={() => {
                  if (!d.wait) return
                  t.wait = d.wait
                  event('等待中', '等待 ' + d.wait)
                }}
              >
                开始等待
              </B>
              <B tone="outline" on={() => event('失败', '模拟执行失败，请核对副作用后重试')}>
                模拟失败
              </B>
              <B
                tone="outline"
                on={() => {
                  blockTask(t, '验证门禁未通过，请补充输入')
                  onSave(t.reason, t.reason, t)
                }}
              >
                模拟门禁失败
              </B>
            </div>
          </Block>
          <Block title="授权与委托">
            <div className="actions">
              <B
                tone="outline"
                on={() => {
                  t.grant = 0
                  blockTask(t, '申请读取额外资料', '授权')
                  onSave('已发起授权', t.reason, t)
                }}
              >
                申请授权
              </B>
              {t.grant && <B on={() => revoke(t)}>撤回授权</B>}
              <B on={() => panel('delegate', { t }, true)}>跨团队委托</B>
            </div>
          </Block>
        </>
      )}
      {!ro && (
        <B on={() => cancelTask(t)} cl="destructive">
          取消任务
        </B>
      )}
    </Dock>
  )
}
