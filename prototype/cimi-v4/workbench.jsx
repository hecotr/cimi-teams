const menuPages = [
  ['overview', '工作概览', LayoutDashboard],
  ['tasks', '协作任务', SquareCheckBig],
  ['routines', '自动化任务', CalendarClock],
  ['inbox', '待处理事项', Inbox],
]
const pageNames = {
  ...Object.fromEntries(menuPages.map(([k, n]) => [k, n])),
  teams: '团队空间',
  bots: '专业 Bot',
  rooms: '协作小队',
  assets: '共享资产',
  arts: '成果中心',
  admin: '管理与设置',
  guide: '体验指南',
  task: '任务详情',
}
function switchTeam(id, as = user) {
  const target = get(D.teams, id)
  if (!target?.members[as]) return flash('请先申请加入这个团队')
  const exec = () => {
    D.team = id
    D.user = as
    sync()
    busy = {}
    prepareConversations()
    persist()
    go(...defaultPage().split('/'))
    flash('已切换至' + T.name + ' / ' + who(user))
  }
  if (pane && ['builder', 'newTask', 'routine', 'policy'].includes(pane.kind))
    ask('切换工作空间', '未提交的设置可能丢失。会话草稿会留在原团队。', exec, '切换')
  else exec()
}
function Sidebar() {
  const { page, id } = path(),
    selected = (k, a) => page === k && (!a || a === id)
  const selectedTask = page === 'task' ? get(visibleTasks(), id) : null
  const activeRoom = page === 'chat' ? id : selectedTask?.agent
  const current = visibleRooms().find((r) => r.id === activeRoom)
  const [fold, foldTo] = use('')
  const roomMenu = useRef()
  useEffect(() => {
    foldTo('')
    const row = roomMenu.current?.querySelector('.threadNav.active')
    if (row) row.scrollIntoView({ block: 'nearest' })
  }, [T.id, user, page, id, path().tab, navOpen])
  function roomEntry(r) {
    if (current !== r) return btn('chat', r.name, null, null, r.id)
    const open = fold !== r.id,
      topics = T.sessions.filter(
        (s) => s.agent === r.id && s.kind === 'topic' && !s.archived && canSession(s),
      )
    const source = publicSession(r.id)
    return (
      <div key={r.id} className="roomBranch" ref={roomMenu}>
        <div className="branchHead">
          <button
            className="navrow"
            title={r.name}
            onClick={() => {
              foldTo('')
              roomGo(r.id)
            }}
          >
            <Av id={r.id} size={24} />
            <b className="cut fill">{r.name}</b>
          </button>
          <B
            i={open ? ChevronDown : ChevronRight}
            small
            title={open ? '折叠小队' : '展开小队'}
            on={() => foldTo(open ? r.id : '')}
          />
        </div>
        {open && (
          <div className="threadTree">
            <button
              className={'threadNav ' + (!selectedTask && session(r.id)?.kind === 'public' ? 'active' : '')}
              onClick={() => roomGo(r.id)}
            >
              <MessagesSquare size={15} />
              公共讨论
            </button>
            {topics.map((s) => (
              <button
                key={s.id}
                className={'threadNav ' + (!selectedTask && path().tab === s.id ? 'active' : '')}
                onClick={() => roomGo(r.id, s.id)}
              >
                <Hash size={14} />
                <span className="cut">{s.name}</span>
              </button>
            ))}
            <div className="navhead">
              <span>任务会话</span>
              {!viewer && (
                <B
                  small
                  i={Plus}
                  title="新建小队任务"
                  on={() => panel('newTask', { agent: r.id, origin: source.id, policy: source.policy })}
                />
              )}
            </div>
            {roomTasks(r.id).map((t) => (
              <button
                key={t.id}
                className={'threadNav taskNav ' + (selectedTask === t ? 'active' : '')}
                title={t.name + ' · ' + t.state}
                onClick={() => openTask(t)}
              >
                <span className="cut fill">{t.name}</span>
                <small className={active(t) ? 'workingState' : ''}>{t.state}</small>
              </button>
            ))}
            {!roomTasks(r.id).length && <small className="noThreads">暂无任务会话</small>}
          </div>
        )}
      </div>
    )
  }
  const others = D.teams.filter((t) => t.members[user] && t.state === '已启用')
  const btn = (k, n, I, ct, aid) => (
    <button
      type="button"
      key={aid || k}
      className={'navrow ' + (selected(k, aid) ? 'active' : '')}
      onClick={() => go(k, aid)}
      title={n}
    >
      {I ? <I size={18} strokeWidth={1.75} /> : <Av id={aid} size={24} />}
      <span className="cut fill">{n}</span>
      {!!ct && <span className="counter">{ct}</span>}
    </button>
  )
  const hub = (isRoom) => {
    const k = isRoom ? 'rooms' : 'bots',
      data = isRoom ? visibleRooms() : T.bots.filter((b) => b.id !== T.main && !b.off),
      list = [...data].sort((a, b) => Number(b.star) - Number(a.star)),
      amount = isRoom ? 3 : 4
    return (
      <div className="navgroup">
        <div className="navhead">
          <button type="button" onClick={() => go(k)} className={page === k ? 'ink' : ''}>
            {isRoom ? 'Rooms' : 'Bots'}
            <ChevronRight size={14} />
          </button>
          <B
            i={Plus}
            small
            title={isRoom ? '新建 Room' : '新建 Bot'}
            on={() => manage('builder', { type: isRoom ? 'room' : 'bot' })}
          />
        </div>
        {isRoom
          ? (current ? [current, ...list.filter((x) => x !== current)] : list)
              .slice(0, amount)
              .map(roomEntry)
          : list.slice(0, amount).map((b) => btn('chat', b.name, null, null, b.id))}
        {list.length > amount && (
          <button className="navrow subtle" onClick={() => go(k)}>
            <Ellipsis size={17} />
            全部{isRoom ? ' Room' : ' Bot'}
            <small>{list.length}</small>
          </button>
        )}
      </div>
    )
  }
  return (
    <aside className={'sidebar ' + (navOpen ? 'show' : '') + (folded ? ' collapsed' : '')}>
      <div className="brand">
        <strong>
          Cimi <span>Teams</span>
        </strong>
        <B
          i={PanelLeft}
          title="收起导航"
          on={() => {
            if (innerWidth < 960) navOpen = false
            else folded = true
            draw()
          }}
        />
      </div>
      <Drop
        title="切换团队"
        trigger="teamselect"
        align="start"
        items={[
          '我的团队',
          ...others.map((t) => [t.name, () => switchTeam(t.id), T === t ? Check : Building2]),
          '-',
          ['团队空间', () => go('teams'), LayoutGrid],
          ['创建团队', () => panel('builder', { type: 'team' }), Plus],
        ]}
      >
        <Building2 size={18} />
        <b className="cut fill">{T.name}</b>
        <ChevronsUpDown size={15} />
      </Drop>
      <nav className="scroll">
        <div className="navgroup primary-nav">
          {T.main && !viewer && !agent(T.main)?.off ? (
            btn('chat', 'Main Bot', Sparkles, 0, T.main)
          ) : (
            <button className="navrow subtle" onClick={() => manage('builder', { type: 'team', id: T.id })}>
              <Plus size={16} />
              设置 Main Bot
            </button>
          )}
          {menuPages.map(([k, n, I]) =>
            btn(k, n, I, k === 'inbox' ? visibleItems().filter((x) => !x.later).length : 0),
          )}
        </div>
        {!viewer && hub(false)}
        {hub(true)}
        <div className="navgroup">
          {btn('assets', '共享资产', FolderClosed)}
          {btn('arts', '成果中心', Package)}
          {btn('admin', '管理与设置', Settings)}
        </div>
      </nav>
      <div className="userbar">
        <Drop
          trigger="account"
          align="start"
          title="切换演示身份"
          items={[
            '演示身份',
            ...Object.entries(T.members).map(([k, r]) => [
              who(k) + ' / ' + r,
              () => switchTeam(T.id, k),
              user === k ? Check : UserRound,
            ]),
            '-',
            ['个人设置', () => go('admin', 'personal'), Settings2],
            ['体验指南', () => go('guide'), HelpCircle],
          ]}
        >
          <Av id={user} size={32} />
          <div className="fill">
            <b>{who(user)}</b>
            <small>{role === 'Owner' ? '所有者' : role}</small>
          </div>
          <ChevronsUpDown size={15} />
        </Drop>
        <B title="我的反馈" i={MessageSquarePlus} on={() => panel('feedback')} />
        <B title="体验指南" i={CircleHelp} on={() => go('guide')} />
      </div>
    </aside>
  )
}
function Header() {
  const { page, id } = path(),
    a = page === 'chat' ? entities().find((x) => x.id === id) : null,
    s = a && session(id),
    t = page === 'task' && get(visibleTasks(), id)
  return (
    <header className="bar">
      <B
        i={MenuIcon}
        cl={'toggle ' + (folded ? 'unfold' : '')}
        title="展开导航"
        on={() => {
          navOpen = true
          folded = false
          draw()
        }}
      />
      {a ? (
        <>
          <Av id={id} size={29} />
          <div className="barTitle">
            <b className="cut">{a.name}</b>
            {a.members ? (
              <small>{a.members.length} 位成员</small>
            ) : id !== T.main ? (
              <small>
                <LockKeyhole size={12} />
                独立对话
              </small>
            ) : null}
          </div>
          {a.members && (
            <Drop
              title="协作策略"
              trigger="policy-btn"
              align="start"
              items={T.policies.map((p) => [
                p.name,
                () => panel('switchPolicy', { id, policy: p.id, sid: s?.id }),
                p.id === (s?.policy || a.policy) ? Check : Workflow,
              ])}
            >
              {get(T.policies, s?.policy || a.policy)?.name}
              <ChevronDown size={13} />
            </Drop>
          )}
        </>
      ) : page === 'task' ? (
        <>
          <ThreadBack t={t} />
          <div className="barTitle taskTitle">
            <b className="cut" title={t?.name}>
              {t ? t.name : '受限任务'}
            </b>
            {t && (
              <small className="cut">
                T-{t.number} · {who(t.agent)}
              </small>
            )}
          </div>
        </>
      ) : (
        <b className="cut">{pageNames[page]}</b>
      )}
      <div className="fill" />
      {a && (
        <>
          {!viewer && (
            <B
              i={SquarePen}
              title={a.members ? '新建专题讨论' : '新建会话'}
              on={() => newSession(id)}
              cl="topNew"
            >
              <span>{a.members ? '新建专题讨论' : '新建会话'}</span>
            </B>
          )}
          <B title="会话历史" i={History} on={() => panel('sessions', { id })} />
          <i className="divider" />
        </>
      )}
      <B i={Search} title="全局搜索" on={() => panel('search')} cl="topSearch">
        <kbd>Ctrl K</kbd>
      </B>
      <B
        i={Bell}
        title="通知"
        cl={visibleItems().length && !prefs().mute ? 'bell' : ''}
        on={() => panel('notifications')}
      />
      {(a || t) && (
        <B i={pane ? PanelRightClose : PanelRight} title="详情面板" on={() => toggleSide(a, t)} />
      )}
      <span className="demo">
        <FlaskConical size={13} />
        模拟体验
      </span>
    </header>
  )
}
function ThreadBack({ t }) {
  const room = t && visibleRooms().find((x) => x.id === t.agent)
  const origin = get(T.sessions, t?.origin)
  const from = canSession(origin) && !origin.archived ? origin : null
  return (
    <>
      {room ? (
        <B i={ArrowLeft} title="返回公共讨论" cl="backRoom" on={() => roomGo(t.agent)}>
          <span>公共讨论</span>
        </B>
      ) : from ? (
        <B i={ArrowLeft} title="回到来源会话" on={() => roomGo(from.agent, from.id)} />
      ) : (
        <B i={ArrowLeft} title="任务列表" on={() => go('tasks')} />
      )}
      {room && from && from.id !== publicSession(t.agent)?.id && (
        <B i={MessageCircle} title="回到来源会话" on={() => roomGo(from.agent, from.id)} />
      )}
      <i className="divider" />
    </>
  )
}
function panelKey(a, t) {
  return 'panel/' + slot(a?.id || t?.id) + (innerWidth < 1040 ? '/narrow' : '')
}
function toggleSide(a, t) {
  if (pane) return hide()
  const k = panelKey(a, t)
  prefs()[k] = !showSide(a, t)
  persist()
  draw()
}
function showSide(a, t) {
  const setting = prefs()[panelKey(a, t)]
  return setting ?? (t ? innerWidth >= 1040 : innerWidth >= 1180 && !!a?.members)
}
function MainStart({ s, a }) {
  const [kind, kindTo] = use('全部')
  const previous = T.sessions
    .filter((x) => !x.archived && x.msgs.length && canSession(x) && x.id !== s?.id)
    .sort((x, y) => (y.at || 0) - (x.at || 0))
  const work = visibleTasks().filter((t) => !t.archive && !['已取消', '已暂停'].includes(t.state))
  const items = (
    kind === '会话'
      ? previous
      : kind === '任务'
        ? work
        : [
            ...previous.filter((x) => x.at),
            ...work.slice(0, 2),
            ...previous.filter((x) => !x.at),
            ...work.slice(2),
          ]
  ).slice(0, 4)
  return (
    <div className="scroll start">
      <div className="startinner">
        <div className="welcome">
          <Robot size={99} big color={a.color} />
          <h1>
            你好，{who(user)}！<span>今天想一起完成什么？</span>
          </h1>
        </div>
        <Composer a={a} s={s} home />
        <div className="suggestions">
          {[
            ['找专家', ScanFace, 'azure', '帮我找一位数据库专家，评估订单表的索引设计'],
            ['创建 Bot', Bot, 'violet', '创建一个市场研究 Bot，负责整理行业动态和竞品变化'],
            ['组建专家团', UsersRound, 'teal', '组建一个产品评审专家团，邀请产品、架构、体验专家和周岚'],
            ['委托任务', ListTodo, 'amber', '请软件开发小队完成结算模块重构，交付变更说明和测试证据'],
            ['查看进展', ChartNoAxesCombined, 'azure', '我的任务有哪些进展？'],
          ].map(([n, I, c, q]) => (
            <button key={n} onClick={() => fillDraft(a, s, q)}>
              <I size={17} className={c} />
              {n}
            </button>
          ))}
        </div>
        <section className="recent">
          <div className="sectionhead">
            <h3>
              <History size={17} />
              最近协作
            </h3>
            <Drop
              trigger="btn small"
              title="最近协作筛选"
              items={['全部', '会话', '任务'].map((k) => [k, () => kindTo(k), kind === k ? Check : null])}
            >
              {kind}
              <ChevronDown size={14} />
            </Drop>
          </div>
          {items.map((x, i) => {
            const task = !!x.nodes
            return (
              <button
                key={x.id}
                className="recentline"
                onClick={() => (task ? openTask(x) : roomGo(x.agent, x.id))}
              >
                <span
                  className={'recenticon ' + (task ? (x.state === '待验收' ? 'amber' : 'azure') : 'violet')}
                >
                  {task ? (
                    x.state === '待验收' ? (
                      <ClipboardCheck />
                    ) : (
                      <SquareCheckBig />
                    )
                  ) : (
                    <MessagesSquare />
                  )}
                </span>
                <div className="recentname cut">{x.name}</div>
                <span className="source cut">{who(x.agent)}</span>
                <span className="recentstatus">
                  {task ? <TagState s={x.state} /> : <small>会话</small>}
                </span>
                <small className="since">
                  {x.at
                    ? new Date(x.at).toLocaleTimeString('zh-CN', { hour: '2-digit', minute: '2-digit' })
                    : ['10:42', '09:58', '昨天', '周三'][i]}
                </small>
                <ChevronRight size={15} />
              </button>
            )
          })}
          {!items.length && <Empty title="还没有协作记录" desc="向上方的 Main Bot 说出你的想法。" />}
        </section>
      </div>
    </div>
  )
}
function Overview() {
  const tasks = visibleTasks(),
    items = visibleItems()
  return (
    <Page
      title={'你好，' + who(user)}
      subtitle={T.name + '的工作概览'}
      actions={!viewer && createBtn('newTask', {}, '发起任务')}
    >
      {!T.main && (
        <Hint>
          这个团队还未设置 Main Bot。可以直接使用专业 Bot 或 Room。
          <B small on={() => manage('builder', { type: 'team', id: T.id })}>
            团队设置
          </B>
        </Hint>
      )}
      <div className="overviewGrid">
        {[
          ['执行中', tasks.filter((x) => x.state === '执行中'), 'tasks'],
          ['待处理事项', items, 'inbox'],
          ['已验收成果', visibleArts().filter((x) => x.state === '已验收'), 'arts'],
        ].map(([n, l, k]) => (
          <button key={n} onClick={() => go(k)}>
            <span>
              {n}
              <ArrowUpRight size={16} />
            </span>
            <strong>{l.length}</strong>
          </button>
        ))}
      </div>
      <div className="cols">
        <Block
          title="当前任务"
          action={
            <B small on={() => go('tasks')}>
              全部任务
            </B>
          }
        >
          {tasks
            .filter(active)
            .slice(0, 6)
            .map((t) => (
              <TaskRow key={t.id} t={t} />
            ))}
          {!tasks.filter(active).length && <Empty />}
        </Block>
        <Block
          title="待我处理"
          action={
            <B small on={() => go('inbox')}>
              全部事项
            </B>
          }
        >
          {items.map((i) => (
            <ItemRow key={i.id} i={i} />
          ))}
          {!items.length && <Empty title="暂无待处理事项" desc="需要你做决定时，会在这里提醒。" />}
        </Block>
      </div>
      <div className="cols">
        <Block title="协作小队">
          {visibleRooms().map((r) => (
            <Row
              key={r.id}
              lead={<Av id={r.id} />}
              title={r.name}
              desc={tasks.filter((x) => active(x) && x.agent === r.id).length + ' 项进行中'}
              tail={<Stack ids={r.members} />}
              on={() => roomGo(r.id)}
            />
          ))}
        </Block>
        <Block title="最近成果">
          {visibleArts()
            .slice(0, 5)
            .map((a) => (
              <ArtRow key={a.id} a={a} />
            ))}
          {!visibleArts().length && <Empty />}
        </Block>
      </div>
    </Page>
  )
}
function Feedback() {
  const [value, edit] = use(''),
    [copied, show] = use(false)
  const { page, id } = path()
  const t = page === 'task' && get(visibleTasks(), id)
  const context =
    (page === 'chat'
      ? [agent(id)?.name, session(id)?.name].filter(Boolean).join(' / ')
      : t
        ? 'T-' + t.number + ' ' + t.name + ' / 任务会话'
        : pageNames[page]) || '工作台'
  const list = D.notes.filter((n) => n.user === user && n.team === T.id)
  const content = list
    .map((n) => n.time + '　' + who(user) + ' / ' + T.name + ' / ' + n.context + '\n' + n.body)
    .join('\n\n')
  async function copyNotes() {
    try {
      await navigator.clipboard.writeText(content)
      flash('已复制全部反馈')
    } catch {
      show(true)
    }
  }
  return (
    <Dock
      title="我的反馈"
      desc={'记录位置 · ' + context}
      foot={
        <>
          <B i={Copy} disabled={!list.length} on={copyNotes}>
            复制全部
          </B>
          <B i={Download} disabled={!list.length} on={() => download('Cimi Teams 反馈.txt', content)}>
            导出文本
          </B>
        </>
      }
    >
      <textarea
        className="entry"
        rows="5"
        placeholder="哪里不好用？你希望怎么改？"
        value={value}
        onChange={(e) => edit(e.target.value)}
      />
      <div className="toolbar">
        <B
          tone="primary"
          disabled={!value.trim()}
          on={() => {
            D.notes.unshift({
              id: uid(),
              time: day(0) + ' ' + now(),
              body: value.trim(),
              user,
              team: T.id,
              context,
            })
            edit('')
            commit('反馈已保存到当前浏览器', '')
          }}
        >
          保存反馈
        </B>
      </div>
      <p>仅保存在本机，按团队和身份分开。重置演示前请先导出。</p>
      {copied && <textarea className="entry" readOnly value={content} onFocus={(e) => e.target.select()} />}
      <Block title={'历史反馈 · ' + list.length}>
        {list.map((n) => (
          <article className="paper" key={n.id}>
            <div className="sectionhead">
              <small>
                {n.time} · {n.context}
              </small>
              <B
                small
                title="删除反馈"
                i={Trash2}
                on={() =>
                  ask(
                    '删除这条反馈',
                    '其余记录会保留。',
                    () => {
                      D.notes = D.notes.filter((x) => x !== n)
                      commit('反馈已删除', '')
                    },
                    '删除',
                    true,
                  )
                }
              />
            </div>
            {n.body}
          </article>
        ))}
      </Block>
    </Dock>
  )
}
