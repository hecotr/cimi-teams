function ItemRow({ i }) {
  return (
    <Row
      lead={
        <DotIcon
          i={i.type === '授权' ? ShieldCheck : i.type === '验收' ? ClipboardCheck : Bell}
          tone={i.priority === '高' ? 'amber' : 'azure'}
        />
      }
      title={i.title}
      desc={i.type + ' · ' + who(i.who) + ' · ' + (i.due || i.time)}
      tail={<small>{i.later ? '稍后' : i.priority}</small>}
      on={() => {
        i.read = true
        persist()
        panel('item', { i })
      }}
    />
  )
}
function InboxPage() {
  const [tab, pick] = use('待处理'),
    [q, find] = use(''),
    [kind, filter] = use('全部类型')
  const items = visibleItems(),
    list = search(
      (tab === '已处理'
        ? T.items.filter(
            (i) =>
              i.done &&
              (!i.task || allowed(get(T.tasks, i.task))) &&
              (i.who === user || manager) &&
              !viewer,
          )
        : items.filter((i) => !!i.later === (tab === '稍后'))
      ).filter((i) => kind === '全部类型' || i.type === kind),
      q,
    )
  return (
    <Page title="待处理事项" subtitle="只列出需要决定或介入的工作。同一任务的同类请求会合并。">
      <Tabs
        items={[['待处理', '待处理', items.filter((i) => !i.later).length], '稍后', '已处理']}
        value={tab}
        on={pick}
      />
      <div className="toolbar">
        <Filter q={q} set={find} placeholder="搜索待处理事项" />
        <Select
          value={kind}
          on={filter}
          options={['全部类型', '授权', '复核', '验收', '异常', '放行', '申请', '确认']}
        />
      </div>
      {list.map((i) => (
        <ItemRow key={i.id} i={i} />
      ))}
      {!list.length && <Empty title="这里没有待处理事项" desc="后续需要你确认的工作会自动汇入。" />}
    </Page>
  )
}
function revoke(t) {
  t.grant = 0
  t.denied = true
  blockTask(t, '授权已撤回，未执行操作已暂停', '授权')
  hide()
  commit('已撤回。已执行部分请核对记录', '撤回授权', t)
}
function decide(i, yes) {
  const t = get(T.tasks, i.task)
  if (i.done || viewer) return
  if (i.type === '授权' && t) {
    if (!active(t)) return flash('任务已经结束')
    t.grant = yes ? Date.now() + 3600000 : 0
    t.denied = !yes
    if (yes) initialize(t)
    else stateOf(t, '已阻塞', '授权已拒绝，请重新申请')
  } else if (i.type === '申请' && yes && manager) {
    if (i.object === '团队管理') T.members[i.by] = '管理员'
    else if (!T.members[i.by] || T.members[i.by] === '观察者') T.members[i.by] = '成员'
  }
  i.done = true
  i.result = yes ? '已批准' : '已拒绝'
  onSave(i.result, i.title + ' · ' + i.result, t)
}
function routineTrigger(r, mode = '立即运行', event) {
  if (!requireWrite()) return
  if (r.state !== '已启用' && mode !== '试运行') return flash('请先启用自动化')
  const old = T.runs.find((x) => x.routine === r.id),
    key = event || uid()
  if (T.runs.some((x) => x.routine === r.id && x.event === key))
    return flash('相同事件已处理，未重复创建任务')
  const run = { id: uid(), routine: r.id, event: key, mode, time: day(0) + ' ' + now(), state: '执行中' }
  const fail = (reason) => {
    run.state = '失败'
    run.reason = reason
    T.runs.unshift(run)
    commit(reason)
    panel('run', { run })
  }
  if (mode === '模拟失败') return fail('来源暂时不可用，请检查数据授权后重试')
  if (mode === '试运行') {
    run.state = '已通过'
    run.reason = '仅预览触发条件和输入，不创建工作任务。'
    T.runs.unshift(run)
    commit('隔离试运行已完成')
    panel('run', { run })
    return
  }
  if (!entities().some((a) => a.id === r.agent)) return fail('执行主体不可用')
  const busy = T.runs.filter((x) => x.routine === r.id && x.task && active(get(T.tasks, x.task)))
  if (busy.length && (r.overlap === '跳过' || r.overlap === '合并' || busy.length >= r.limit)) {
    run.state = r.overlap === '合并' ? '已合并' : '已跳过'
    run.reason = '已有运行中的任务，按重叠规则处理。'
    T.runs.unshift(run)
    commit(run.reason)
    panel('run', { run })
    return
  }
  const why = capacity(r.budget)
  if (why) return fail(why)
  T.runs.unshift(run)
  const t = rawTask(T, {
    name: r.name + ' · ' + day(0),
    owner: user,
    reviewer: user,
    agent: r.agent,
    policy: agent(r.agent).policy || 'p0',
    goal: r.goal,
    routine: r.id,
    run: run.id,
    budget: Number(r.budget),
    access: r.access,
    assets: r.assets,
    criteria: r.criteria || '提供反馈摘要、异常清单与决策建议',
  })
  run.task = t.id
  initialize(t)
  if (r.notify !== '关闭' && t.state === '执行中') attention(T, t, '确认', '确认' + r.name + '的分类口径')
  commit('已生成独立任务', '自动化触发 ' + r.name, t)
  panel('run', { run })
}
function RoutinePage() {
  const r = get(T.routines, path().id),
    [q, set] = use('')
  if (!r)
    return (
      <Page
        title="自动化任务"
        subtitle="按时间或事件触发。演示中由你手动模拟触发，不在后台运行。"
        actions={!viewer && createBtn('routine', {}, '创建自动化')}
      >
        <Filter q={q} set={set} placeholder="搜索自动化任务" />
        <Block>
          {search(T.routines, q).map((x) => (
            <Row
              key={x.id}
              lead={
                <DotIcon
                  i={x.trigger === '定时' ? CalendarClock : Zap}
                  tone={x.trigger === '定时' ? 'azure' : 'violet'}
                />
              }
              title={x.name}
              desc={x.rule + ' · ' + who(x.agent)}
              tail={<TagState s={x.state} />}
              on={() => go('routines', x.id)}
            >
              <B small i={ChevronRight} title="运行历史" on={() => go('routines', x.id)} />
            </Row>
          ))}
          {!search(T.routines, q).length && <Empty />}
        </Block>
      </Page>
    )
  const runs = T.runs.filter((x) => x.routine === r.id && (!x.task || allowed(get(T.tasks, x.task))))
  return (
    <Page
      title={r.name}
      subtitle={r.trigger + ' · ' + r.rule + ' · ' + r.tz}
      actions={
        <>
          <B i={ArrowLeft} on={() => go('routines')}>
            返回列表
          </B>
          {!viewer && (
            <>
              <B i={PenLine} tone="outline" on={() => panel('routine', { r })}>
                配置
              </B>
              <B tone="primary" i={Play} on={() => routineTrigger(r)}>
                立即运行
              </B>
            </>
          )}
        </>
      }
    >
      <div className="paper">
        <div className="sectionhead">
          <h3>触发计划</h3>
          <TagState s={r.state} />
        </div>
        <Line k="下次触发">
          {r.state === '已启用' ? (r.trigger === '定时' ? r.rule : '等待 ' + r.rule) : '已暂停'}
        </Line>
        <Line k="执行主体">{who(r.agent)}</Line>
        <Line k="运行限制">
          {r.access} · {r.budget} 点 · 重叠时{r.overlap}
        </Line>
        {!viewer && (
          <div className="toolbar">
            <B
              tone="outline"
              on={() => {
                r.state = r.state === '已启用' ? '已暂停' : '已启用'
                commit(r.state)
              }}
            >
              {r.state === '已启用' ? '暂停计划' : '启用计划'}
            </B>
            <B on={() => routineTrigger(r, '试运行')}>试运行</B>
            <B on={() => routineTrigger(r, '模拟失败')}>模拟失败</B>
            <B on={() => routineTrigger(r, '模拟触发', r.rule + day(0))}>模拟触发</B>
            {runs.length > 0 && <B on={() => routineTrigger(r, '重复事件', runs[0].event)}>重复触发</B>}
          </div>
        )}
      </div>
      <Block title="运行历史">
        {runs.map((x) => (
          <Row
            key={x.id}
            title={x.mode + ' · ' + x.time}
            desc={x.reason || '独立任务'}
            tail={<TagState s={x.state} />}
            on={() => panel('run', { run: x })}
          />
        ))}
        {!runs.length && <Empty title="等待首次运行" />}
      </Block>
    </Page>
  )
}
function OpPanel({ k, p }) {
  const { i, r, run, card } = p,
    t = get(visibleTasks(), i?.task || run?.task),
    routine = get(T.routines, run?.routine)
  const [d, set, f] = useData(
    k === 'routine'
      ? r || {
          name: p.name || '',
          trigger: '定时',
          rule: p.rule || '每周一 09:00',
          tz: 'Asia/Shanghai',
          agent: visibleRooms()[0]?.id || entities()[0]?.id,
          access: levels[1],
          overlap: '跳过',
          budget: 3000,
          goal: '',
          limit: 2,
          notify: '仅异常和待确认',
          assets: [],
          state: '已启用',
        }
      : { who: i?.who, why: p.why || '', object: p.object || '团队成员' },
  )
  if (k === 'notifications')
    return (
      <Dock
        title="通知"
        foot={
          <>
            <B
              on={() => {
                visibleItems().forEach((x) => (x.read = true))
                commit('已标记已读', '')
              }}
            >
              全部已读
            </B>
            <B tone="primary" on={() => go('inbox')}>
              查看待处理事项
            </B>
          </>
        }
      >
        <Hint>未读 {visibleItems().filter((i) => !i.read).length} 项 · 授权、验收与异常提醒</Hint>
        {visibleItems().map((x) => (
          <ItemRow key={x.id} i={x} />
        ))}
        {!visibleItems().length && <Empty />}
      </Dock>
    )
  if (k === 'request')
    return (
      <Dock
        title="申请访问"
        foot={
          <B
            tone="primary"
            on={() => {
              const to = Object.keys(T.members).find((k) => T.members[k] === 'Owner')
              T.items.unshift({
                id: uid(),
                type: '申请',
                title: who(user) + ' 申请' + d.object,
                object: d.object,
                by: user,
                who: to,
                time: now(),
                detail: d.why,
                priority: '普通',
              })
              onSave('已发送给团队所有者', '申请访问')
            }}
          >
            发送申请
          </B>
        }
      >
        <Line k="所需权限">{d.object}</Line>
        {f('申请说明', 'why', null, { area: true })}
      </Dock>
    )
  if (k === 'item') {
    const approval = ['授权', '申请'].includes(i.type)
    return (
      <Dock
        title={i.type + '详情'}
        foot={
          i.done ? (
            <TagState s={i.result || '已处理'} />
          ) : approval ? (
            <>
              <B on={() => decide(i, false)}>拒绝</B>
              <B tone="primary" on={() => decide(i, true)}>
                批准
              </B>
            </>
          ) : i.art ? (
            <B tone="primary" on={() => panel('art', { id: i.art })}>
              查看成果与证据
            </B>
          ) : (
            <B
              tone="primary"
              on={() => {
                i.done = true
                if (i.type === '放行' && t) wake(t, t.wait)
                onSave('已处理', i.title, t)
              }}
            >
              确认处理
            </B>
          )
        }
      >
        <h3>{i.title}</h3>
        <Line k="优先级">{i.priority}</Line>
        <Line k="说明">{i.detail || t?.reason || t?.criteria || '请确认操作'}</Line>
        {approval && t && (
          <Hint warn>仅限此任务所需资料，有效期 1 小时。撤回后新操作停止，已产生的影响需另行核查。</Hint>
        )}
        {t && <TaskRow t={t} />}
        {!i.done && (
          <Block title="分配与提醒">
            {f('当前处理人', 'who', humanOptions())}
            <div className="actions">
              <B
                tone="outline"
                on={() => {
                  i.who = d.who
                  if (t && i.type === '验收') t.reviewer = d.who
                  onSave('已转派', '转派处理事项', t)
                }}
              >
                转派
              </B>
              <B
                on={() => {
                  i.later = !i.later
                  onSave('提醒已更新', '')
                }}
              >
                {i.later ? '恢复提醒' : '稍后处理'}
              </B>
            </div>
          </Block>
        )}
      </Dock>
    )
  }
  if (k === 'run')
    return (
      <Dock
        title="运行详情"
        foot={
          <>
            <B on={() => go('routines', routine.id)}>运行历史</B>
            {!viewer && run.state === '失败' && (
              <B tone="primary" on={() => routineTrigger(routine, '重试')}>
                重试运行
              </B>
            )}
            {t && editable(t) && active(t) && <B on={() => cancelTask(t)}>取消运行</B>}
          </>
        }
      >
        <TagState s={run.state} />
        <Line k="触发来源">
          {run.mode} · {routine.rule}
        </Line>
        <Line k="运行时间">{run.time}</Line>
        <Line k="事件标识">{run.event}</Line>
        {run.reason && <Hint warn={run.state === '失败'}>{run.reason}</Hint>}
        {t && (
          <>
            <TaskRow t={t} />
            {taskArts(t).map((a) => (
              <ArtRow a={a} key={a.id} />
            ))}
          </>
        )}
      </Dock>
    )
  return (
    <Dock
      title={r ? '编辑自动化' : '创建自动化'}
      large
      foot={
        <B
          tone="primary"
          on={() => {
            if (
              !requireWrite() ||
              !d.name.trim() ||
              !d.rule.trim() ||
              !d.agent ||
              d.budget < 1 ||
              d.limit < 1
            )
              return flash('请补全名称、触发规则、执行主体与预算')
            const x = r || { id: uid() }
            Object.assign(x, d)
            if (!r) T.routines.unshift(x)
            if (card) card.created = x.id
            commit('已保存自动化')
            go('routines', x.id)
          }}
        >
          保存自动化
        </B>
      }
    >
      {f('名称', 'name')}
      {f('触发方式', 'trigger', ['定时', '事件', '条件', '依赖', '指标'])}
      {f('触发规则', 'rule')}
      {f('时区', 'tz', ['Asia/Shanghai', 'UTC', 'America/New_York'])}
      {f('成功条件', 'criteria', null, { area: true })}
      {f('执行主体', 'agent', opts(entities()))}
      {f('关联目标', 'goal', [['', '不关联'], ...opts(T.goals)])}
      {f('运行授权', 'access', levels)}
      <div className="pair">
        {f('重叠规则', 'overlap', ['跳过', '合并', '并行'])}
        {f('并发上限', 'limit', null, { type: 'number' })}
      </div>
      {f('单次预算', 'budget', null, { type: 'number' })}
      {f('通知', 'notify', ['仅异常和待确认', '每次运行', '关闭'])}
      <AssetPick d={d} set={set} />
    </Dock>
  )
}
