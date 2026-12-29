const roomPolicy = (s, a) => get(T.policies, s?.policy || a?.policy)
const slot = (id) => [D.team, user, id].join('/')
function session(id) {
  const sid = path().tab || (agent(id)?.members ? publicSession(id)?.id : D.last[slot(id)])
  return T.sessions.find(
    (x) => x.agent === id && canSession(x) && !x.archived && (sid ? x.id === sid : true),
  )
}
function newSession(id, keep = false) {
  if (!requireWrite()) return
  const a = agent(id)
  if (a.members && keep) return publicSession(id)
  const s = {
    agent: id,
    id: uid(),
    room: !!a.members,
    user,
    name: a.members ? '新专题' : '新会话',
    kind: a.members ? 'topic' : 'private',
    mode: '协作',
    policy: a.policy || 'p0',
    msgs: [],
    refs: [],
    extra: [],
  }
  T.sessions.unshift(s)
  D.last[slot(id)] = s.id
  persist()
  if (!keep) roomGo(id, s.id)
  return s
}
const draftKey = (a, s) => slot(a.id) + '/' + (s?.id || 'new')
function draft(a, s) {
  return (D.drafts[draftKey(a, s)] ??= { text: '', files: [], refs: [], mode: s?.mode || '协作' })
}
function fillDraft(a, s, text) {
  if (!requireWrite()) return
  draft(a, s).text = text
  persist()
  draw()
  setTimeout(() => document.querySelector('.prompt textarea')?.focus(), 50)
}
function say(s, from, body, more = {}) {
  const m = { id: uid(), from, body, time: now(), ...more }
  s.msgs.push(m)
  s.at = Date.now()
  return m
}
const roomMembers = (s, a) =>
  [...new Set([...(a.members || []), ...(s?.extra || [])])].filter((k) => !agent(k)?.off)
function chatIntent(a, s, body) {
  const main = a.id === T.main,
    room = !!a.members
  if (/进度|进展|待办|到哪|谁在处理/.test(body)) return 'progress'
  if (main && /自动化|每周|工作日|定时/.test(body)) return 'routine'
  if (main && /组建|创建.*(小队|团队|专家团|Room)/i.test(body)) return 'room'
  if (main && /创建|新建|帮我做个.*Bot/.test(body) && /Bot|机器人|助手|专家/i.test(body)) return 'bot'
  if (main && /改进.*(知识|技能|Skill)|进化/.test(body)) return 'improve'
  if (
    !/先讨论|先不用|不要|暂不|如果|是否|能否|[?？]/.test(body) &&
    /发起任务|创建任务|委托|自主完成|开始执行|请.*完成|按.*方案.*执行|给我一份|交付/.test(body)
  )
    return 'task'
  if (
    main &&
    (/找|推荐|数据库|索引|咨询/.test(body) || entities().some((x) => body.includes('@' + x.name)))
  )
    return 'recommend'
  if (room && roomPolicy(s, a)?.speech === '静默' && !body.includes('@')) return 'silent'
  return 'answer'
}
const hints = {
  task: '先生成任务建议，确认后启动',
  silent: '仅记录发言，不唤醒成员',
  progress: '查询可见进度，不派工',
  room: '生成小队草稿',
  bot: '生成 Bot 草稿',
  routine: '生成自动化草稿',
  answer: '直接对话',
  recommend: '匹配专业成员',
  improve: '查看改进提案',
}
function send(a, s, force) {
  if (!requireWrite()) return
  const d = draft(a, s),
    body = force || d.text.trim() || (d.files.length ? '请查看附件' : '')
  if (!body) return flash('请先输入消息或添加附件')
  if (s && busy[s.id]) return
  const sessionNow = s || newSession(a.id, true)
  const kind = chatIntent(a, sessionNow, body),
    b = sessionNow
  if (!b.msgs.length && b.kind !== 'public')
    b.name = (b.kind === 'topic' ? '专题 · ' : '') + body.slice(0, 26)
  b.mode = d.mode
  b.workerRef = d.workerRef || b.workerRef
  const msg = say(b, user, body, { quote: d.quote, refs: [...d.refs], files: d.files, kind })
  for (const f of d.files) saveFile({ session: b.id }, f)
  if (!force) delete D.drafts[draftKey(a, s)]
  D.last[slot(a.id)] = b.id
  persist()
  if (!s) roomGo(a.id, b.id)
  if (kind !== 'silent') answer(a, b, msg)
  else draw()
}
function answer(a, b, m) {
  const current = T,
    owner = user,
    k = m.kind,
    body = m.body
  const ticket = uid()
  busy[b.id] = ticket
  m.interrupt = false
  draw()
  setTimeout(() => {
    if (busy[b.id] !== ticket || T !== current || owner !== user || !canSession(b)) return
    delete busy[b.id]
    const bots = roomMembers(b, a).filter((x) => get(T.bots, x)),
      mentions = bots.filter((x) => body.includes('@' + who(x)))
    const target = mentions[0] || (a.members ? (bots.includes(a.lead) ? a.lead : bots[0]) : a.id)
    const pick = (id) =>
      entities().find((x) => x.id === id)?.id || entities().find((x) => x.id !== T.main)?.id
    const direct = entities().find((x) => body.includes('@' + x.name))
    const specialist =
      direct?.id ||
      pick(
        /数据|索引|库/.test(body)
          ? 'db'
          : /架构|系统/.test(body)
            ? 'arch'
            : /设计|体验/.test(body)
              ? 'ux'
              : 'pm',
      )
    const assign =
      a.id === T.main
        ? direct?.id ||
          pick(/开发|重构|代码/.test(body) ? 'dev' : /分析|反馈/.test(body) ? 'ops' : 'studio')
        : a.id
    const reply = (text, card, data) => say(b, target || 'system', text, { card, data, request: m.id })
    if (k === 'recommend')
      reply(
        !specialist
          ? '当前团队还没有合适的专家。可以先在 Bots 里创建或引用一位专家。'
          : agent(specialist)?.members
            ? '可以进入小队继续讨论。私聊不会自动转发。'
            : '这位专家的职责与问题匹配。你可以先单独咨询，私聊记录只对当前身份可见。',
        'recommend',
        specialist,
      )
    else if (k === 'bot')
      reply('先确认职责和可引用的能力。新成员默认只有建议权限。', 'bot', {
        name:
          body.match(/(?:创建|新建)(?:一个|一位)?([^，。]{1,12}?)(?:\s*Bot|机器人|助手)/i)?.[1]?.trim() ||
          '市场研究专家',
        desc: body.split(/[，,]/).at(-1),
        assets: T.assets
          .filter((x) => x.type === 'Skill')
          .slice(0, 1)
          .map((x) => x.id),
        access: levels[0],
      })
    else if (k === 'room')
      reply('建议把产品判断、系统约束和使用体验放在同一场讨论里。', 'room', {
        name:
          body.match(/(?:组建|创建)(?:一个|一支)?([^，。]{2,18}(?:小队|团队|专家团))/)?.[1] ||
          '产品评审专家团',
        desc: '核对方案的可行性、使用体验与验收条件',
        members: ['pm', 'arch', 'ux', user, 'zhou'].filter((x) => T.members[x] || get(T.bots, x)),
        policy: 'p2',
      })
    else if (k === 'task')
      reply('我整理了目标和验收建议。确认后会在独立任务里跟踪，当前会话可以继续。', 'newTask', {
        agent: assign,
        name: body.replace(/^请/, '').slice(0, 49),
        origin: b.id,
        mode: b.mode,
        ref: b.workerRef,
        policy: b.room ? b.policy : agent(assign)?.policy || 'p0',
        criteria: '关键场景可复现，附变更说明和独立核验记录。',
      })
    else if (k === 'routine')
      reply('建议按下面的计划运行，每次保留独立记录。', 'routine', {
        name: body.slice(0, 32),
        rule: '每周一 09:00',
      })
    else if (k === 'progress') reply('我查到了你有权查看的协作进度。', 'progress')
    else if (k === 'improve') reply('可从重复返工记录提议改进。发布前需要评测和审批。', 'improve')
    else if (!target) say(b, 'system', '当前没有可响应的 Bot。请邀请已启用的成员。')
    else if (a.members && !mentions.length && [2, 4, 8].includes(roomPolicy(b, a)?.style)) {
      bots.forEach((x, i) =>
        say(
          b,
          x,
          [
            '先确定这次要解决的用户问题。建议保留现有入口，把高频操作提前。',
            '方案可行。需要先约定数据范围，并保留旧流程作为回退路径。',
            '我建议用首次使用和异常恢复两条路径检验方案，减少需要记忆的设置。',
          ][i % 3],
        ),
      )
      if (bots[1])
        say(b, bots[1], '补充一点，默认展示所有信息会影响首屏阅读。可以把依据和历史收进右侧详情。')
      reply(
        '大家同意先突出主要操作，详情按需展开。尚需确认失败时的提示。建议用两条路径验收，并保留回退入口。',
        'conclusion',
      )
    } else {
      const ans =
        target === 'db'
          ? '建议先按订单号与时间范围梳理查询。\n\n1. 优先复用现有订单号索引。\n2. 按门店筛选时，可评估门店与下单时间的联合索引。\n3. 在隔离副本对比查询计划和写入成本，再决定是否上线。'
          : target === 'arch'
            ? '建议把接口兼容和数据迁移分开验证。先保留原有读取入口，记录差异，确认验收条件后再安排切换。'
            : target === 'ux'
              ? '建议只保留一个主操作，保留已填写内容，并在原处说明下一步。可先试一次窄屏体验。'
              : target === 'code'
                ? '建议先锁定重构范围，为原行为补齐测试。实现和回归分别记录，确认通过后再合入。'
                : target === T.main
                  ? '你可以直接描述工作目标。我可以推荐专家、组建小队，或帮你检查进行中的任务。要安排实际工作，请告诉我期望交付的结果。'
                  : '我会先核对「' +
                    body.slice(0, 30) +
                    '」涉及的范围和成功条件，再逐项验证。建议先选一个典型场景，用现有资料对照。'
      reply(ans + (m.files?.length ? '\n已收到附件，演示回复未解析文件正文。' : ''))
    }
    persist()
    draw()
  }, 720)
}
function Composer({ a, s, home = false, t }) {
  const submit = () => (t ? sendTaskMessage(t, a, s) : send(a, s))
  const d = draft(a, s),
    r = useRef(),
    waiting = s && busy[s.id]
  function change(p) {
    Object.assign(d, p)
    persist()
    draw()
  }
  if (viewer) return <Hint>当前为只读视角。可以从左下角切换演示身份。</Hint>
  const choices = t
    ? taskMembers(t).map((id) => ({ id, name: who(id) }))
    : a.members
      ? roomMembers(s, a).map((id) => ({ id, name: who(id) }))
      : entities()
  return (
    <div className={'composewrap ' + (home ? 'heroCompose' : '')}>
      {d.quote && (
        <div className="citation">
          <Quote size={14} />
          <span className="cut fill">{d.quote}</span>
          <B i={X} small title="取消引用" on={() => change({ quote: '' })} />
        </div>
      )}
      <div className="prompt">
        {(d.files.length + d.refs.length > 0 || d.workerRef) && (
          <div className="actions attachments">
            {d.files.map((f) => (
              <B key={f.name} small i={X} on={() => change({ files: d.files.filter((x) => x !== f) })}>
                {f.name}
              </B>
            ))}
            {d.refs.map((k) => (
              <B key={k} small i={X} on={() => change({ refs: d.refs.filter((x) => x !== k) })}>
                {get(T.assets, k)?.name}
              </B>
            ))}
            {d.workerRef && (
              <B small i={X} on={() => change({ workerRef: '' })}>
                {d.workerRef}
              </B>
            )}
          </div>
        )}
        <textarea
          ref={r}
          aria-label="消息"
          rows={home ? 2 : 1}
          placeholder={
            home
              ? '描述你的目标，或 @ 一位专家、一个小队…'
              : t
                ? '发消息、@ 成员，或问「进度怎么样了？」'
                : a.members
                  ? '发送消息，输入 @ 提及成员…'
                  : '给 ' + a.name + ' 发消息…'
          }
          value={d.text}
          onChange={(e) => change({ text: e.target.value })}
          onKeyDown={(e) => {
            if (e.key === 'Enter' && !e.shiftKey && !e.nativeEvent.isComposing) {
              e.preventDefault()
              submit()
            }
          }}
        />
        {/@[^\s@]*$/.test(d.text) && (
          <div className="needle">
            {choices
              .filter((x) => x.name.includes(d.text.split('@').at(-1)))
              .map((x) => (
                <button
                  key={x.id}
                  onClick={() => {
                    change({ text: d.text.slice(0, d.text.lastIndexOf('@')) + '@' + x.name + ' ' })
                    r.current.focus()
                  }}
                >
                  <Av id={x.id} size={22} />
                  {x.name}
                </button>
              ))}
          </div>
        )}
        <div className="composebar">
          <UploadControl on={(f) => change({ files: [...d.files, f] })} />
          <Drop
            title="提及成员"
            icon={AtSign}
            align="start"
            items={choices.map((x) => [
              x.name,
              () => {
                change({ text: d.text + '@' + x.name + ' ' })
                r.current.focus()
              },
              humans[x.id] ? UserRound : x.members ? UsersRound : Bot,
            ])}
          />
          <B i={Layers} title="引用上下文" on={() => panel('context', { a, s })} />
          <i className="divider" />
          <Drop
            title="工作模式"
            trigger="btn mode"
            align="start"
            items={[
              '在当前会话使用',
              ...modes.map((x) => [
                x + '模式',
                () => {
                  if (s) s.mode = x
                  change({ mode: x })
                },
                x === d.mode ? Check : CircleDashed,
              ]),
            ]}
          >
            <Sparkles size={15} />
            {d.mode}模式
            <ChevronDown size={14} />
          </Drop>
          <div className="fill" />
          {!home && !t && (
            <B
              i={SquareCheckBig}
              cl="askTask"
              on={() =>
                panel('newTask', {
                  agent: a.id,
                  origin: s?.id,
                  policy: s?.policy,
                  mode: d.mode,
                  name: d.text,
                  ref: d.workerRef,
                })
              }
            >
              发起任务
            </B>
          )}
          {waiting ? (
            <B
              tone="primary"
              i={Square}
              title="停止响应"
              on={() => {
                delete busy[s.id]
                s.msgs.at(-1).interrupt = true
                commit('已停止', '')
              }}
            />
          ) : (
            <B i={ArrowUp} tone="primary" cl="send" title="发送" on={submit} />
          )}
        </div>
      </div>
      {!home && (
        <div className="routing">
          {waiting
            ? '正在思考…'
            : t
              ? d.text
                ? {
                    progress: '仅查询本任务进度',
                    change: '先讨论，确认后再变更任务约定',
                    discussion: '发送到当前任务会话',
                  }[taskIntent(t, d.text)]
                : '仅当前任务可见 · Enter 发送，Shift + Enter 换行'
              : d.text
                ? hints[chatIntent(a, s, d.text)]
                : a.members
                  ? '小队内可见，普通发言不会创建任务'
                  : '仅你可见，按需分享选定内容'}
        </div>
      )}
    </div>
  )
}
function MessageCard({ s, m }) {
  const { card: k, data: d } = m
  if (k === 'progress')
    return (
      <div className="inlinecard">
        {visibleTasks()
          .filter((t) => active(t) && (!s.room || t.agent === s.agent))
          .slice(0, s.room ? undefined : 4)
          .map((t) => (
            <TaskRow t={t} key={t.id} />
          ))}
        {s.room ? (
          !roomTasks(s.agent).some(active) && <p>本小队暂无进行中的任务。</p>
        ) : (
          <B small on={() => go('tasks')}>
            全部协作任务
          </B>
        )}
      </div>
    )
  if (k === 'improve')
    return (
      <B tone="soft" on={() => go('admin', 'evolve')}>
        查看改进提案
      </B>
    )
  if (k === 'conclusion')
    return (
      <B
        i={FileCheck2}
        tone="soft"
        on={() => panel('publish', { source: s.agent, session: s.id, body: m.body, name: s.name + '结论' })}
      >
        确认结论并发布
      </B>
    )
  if (k === 'recommend') {
    const x = agent(d)
    return x ? (
      <div className="inlinecard">
        <Row
          lead={<Av id={d} size={38} />}
          title={x.name}
          desc={x.desc}
          on={() => panel('profile', { id: d })}
        />
        <div className="actions">
          <B tone="primary" on={() => roomGo(d)}>
            开始对话
          </B>
          <B on={() => panel('newTask', { agent: d })}>委托任务</B>
        </div>
      </div>
    ) : null
  }
  if (k === 'taskLink') {
    const t = get(visibleTasks(), d)
    return t ? (
      <div className="inlinecard">
        <TaskRow t={t} />
        <B small i={MessageCircle} tone="soft" on={() => openTask(t)}>
          进入任务会话
        </B>
      </div>
    ) : (
      <Hint>关联内容当前不可访问</Hint>
    )
  }
  if (k === 'art') {
    const art = get(visibleArts(), d)
    return art ? (
      <div className="inlinecard">
        <ArtRow a={art} />
      </div>
    ) : null
  }
  if (!k) return null
  const title = { room: '组建小队', bot: '创建 Bot', newTask: '发起任务', routine: '创建自动化' }[k]
  const run = () => {
    if (k === 'newTask' || k === 'routine') panel(k, { ...d, card: m, origin: s.id })
    else manage('builder', { type: k, init: d, card: m })
  }
  return (
    <div className="inlinecard">
      <b>{d.name}</b>
      <p>{d.desc || d.criteria || d.rule}</p>
      {d.members && <Stack ids={d.members} />}
      <small>
        {k === 'bot'
          ? '建议权限，使用前确认能力'
          : k === 'room'
            ? '专家圆桌，需确认成员'
            : k === 'newTask'
              ? '交由 ' + who(d.agent) + ' 处理'
              : '按计划独立运行'}
      </small>
      <div className="actions">
        {m.created ? (
          <B
            tone="soft"
            on={() => go(k === 'newTask' ? 'task' : k === 'routine' ? 'routines' : 'chat', m.created)}
          >
            打开{title.slice(2)}
          </B>
        ) : m.cancelled ? (
          <span>草稿已取消</span>
        ) : (
          <>
            <B tone="primary" on={run}>
              {title}
            </B>
            <B on={run}>编辑</B>
            <B
              on={() => {
                m.cancelled = true
                commit('已取消草稿', '')
              }}
            >
              取消
            </B>
          </>
        )}
      </div>
    </div>
  )
}
function Chat({ a }) {
  const s = session(a.id),
    empty = !s?.msgs.length
  if ((path().tab && !s) || (!a.members && viewer)) return decline()
  if (a.off || a.archived) return <Empty title="当前入口已停用" desc="你可以联系团队管理者恢复使用。" />
  if (empty && a.id === T.main) return <MainStart s={s} a={a} />
  return (
    <div className="chatview">
      <div className="chatline">
        <Drop
          title="切换会话"
          trigger="btn small"
          align="start"
          items={[
            !viewer && [a.members ? '新建专题讨论' : '新建会话', () => newSession(a.id), Plus],
            ...T.sessions
              .filter((x) => x.agent === a.id && !x.archived && canSession(x))
              .sort((x, y) => Number(y.kind === 'public') - Number(x.kind === 'public'))
              .map((x) => [x.name, () => roomGo(a.id, x.id), x.id === s?.id ? Check : MessageCircle]),
            ...(a.members
              ? [
                  '-',
                  '任务会话',
                  ...roomTasks(a.id).map((t) => [
                    t.name + ' · ' + t.state,
                    () => openTask(t),
                    SquareCheckBig,
                  ]),
                ]
              : []),
          ]}
        >
          <MessageCircle size={15} />
          <span className="cut">{s?.name || '新会话'}</span>
          <ChevronDown size={14} />
        </Drop>
        {a.members && s?.kind === 'topic' && (
          <B small cl="topicHome" on={() => roomGo(a.id)}>
            返回公共讨论
          </B>
        )}
        <div className="fill" />
        {a.members ? (
          <B title="参与成员" on={() => panel('people', { a, s })}>
            <Stack ids={roomMembers(s, a)} size={23} />
          </B>
        ) : (
          <B
            small
            i={UserRoundPlus}
            on={() => manage('builder', { type: 'room', init: { members: [user, a.id] } })}
          >
            组建小队
          </B>
        )}
        <B small i={Settings2} title="查看配置" on={() => panel('profile', { id: a.id })} />
      </div>
      <ThreadMessages a={a} s={s} />
      <div className="measure">
        <Composer a={a} s={s} />
      </div>
    </div>
  )
}

function ThreadMessages({ a, s, t, children }) {
  const feed = useRef(),
    empty = !s?.msgs.length
  useEffect(() => {
    if (feed.current) feed.current.scrollTop = feed.current.scrollHeight
  }, [s?.msgs.length, s?.id, busy[s?.id], t?.state])
  const history = (s?.msgs || []).filter((m) => m.card !== 'taskLink' || allowed(get(T.tasks, m.data)))
  return (
    <div className="scroll feed" ref={feed}>
      <div className="measure">
        {empty ? (
          <div className="standby">
            <Av id={a.id} size={62} />
            <h2>{a.name}</h2>
            <p>{a.desc}</p>
            <B
              tone="outline"
              i={MessageSquare}
              on={() =>
                fillDraft(
                  a,
                  s,
                  a.id === 'db'
                    ? '请帮我评估订单表的索引设计'
                    : a.members
                      ? '一起讨论一下工作台改版方案，各位怎么看？'
                      : '你能帮我做什么？',
                )
              }
            >
              试一个问题
            </B>
          </div>
        ) : (
          history.map((m) =>
            m.brief && t ? (
              <TaskBrief key={m.id} t={t} />
            ) : m.event ? (
              <div className="threadEvent" key={m.id}>
                <span>{m.body}</span>
                <time>{m.time}</time>
              </div>
            ) : (
              <div key={m.id} className={'message ' + (m.from === user && !prefs().left ? 'mine' : '')}>
                <Av id={m.from} size={34} />
                <div className="bubble">
                  <div className="meta">
                    <b>{m.from === 'system' ? '协作助手' : who(m.from)}</b>
                    <time>{m.time}</time>
                  </div>
                  {m.quote && <blockquote>{m.quote}</blockquote>}
                  <div className="prose">{m.body}</div>
                  {m.files?.map((x) => (
                    <B key={x.name} tone="outline" i={File} on={() => panel('file', { file: x })}>
                      {x.name}
                    </B>
                  ))}
                  {m.refs
                    ?.filter((k) => assetAllowed(get(T.assets, k)))
                    .map((k) => (
                      <small key={k}>引用 {get(T.assets, k)?.name} </small>
                    ))}
                  {m.workRef && <small>工作对象 · {m.workRef}</small>}
                  {m.fileIds?.map((id) => {
                    const file = get(T.files, id)
                    return fileAllowed(file) ? (
                      <B key={id} tone="outline" i={File} on={() => panel('file', { file })}>
                        {file.name}
                      </B>
                    ) : (
                      <small key={id}>受限附件</small>
                    )
                  })}
                  {t && m.change && editable(t) && active(t) && (
                    <B tone="soft" small on={() => panel('contract', { t, request: m.change })}>
                      查看并确认变更
                    </B>
                  )}
                  <MessageCard s={s} m={m} />
                  {m.interrupt && (
                    <B i={RotateCcw} on={() => answer(a, s, m)}>
                      继续响应
                    </B>
                  )}
                  {!viewer && (
                    <div className="msgtools">
                      <B
                        small
                        title="引用消息"
                        i={Quote}
                        on={() => {
                          draft(a, s).quote = m.body
                          draw()
                        }}
                      />
                      {m.request && (
                        <B
                          small
                          i={RefreshCw}
                          title="重新回答"
                          on={() => answer(a, s, get(s.msgs, m.request))}
                        />
                      )}
                      {!t && (
                        <B
                          small
                          i={Share2}
                          title="分享所选消息"
                          on={() => panel('shareMessage', { m, s })}
                        />
                      )}
                      {!t && (
                        <B
                          small
                          i={SquareCheckBig}
                          title="转为任务"
                          on={() =>
                            panel('newTask', {
                              origin: s.id,
                              agent: a.id,
                              name: s.name,
                              quote: m.body,
                              policy: s.policy,
                            })
                          }
                        />
                      )}
                    </div>
                  )}
                </div>
              </div>
            ),
          )
        )}
        {children}
        {busy[s?.id] && (
          <p className="working">
            <Loader2 size={16} />
            整理回复中…
          </p>
        )}
      </div>
    </div>
  )
}
