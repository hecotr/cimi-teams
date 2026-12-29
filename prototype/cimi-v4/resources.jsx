function UploadControl({ on }) {
  const ref = useRef()
  return (
    <>
      <B title="上传附件" i={Paperclip} on={() => ref.current.click()} />
      <input
        hidden
        type="file"
        ref={ref}
        onChange={async (e) => {
          let f = e.target.files[0]
          if (!f) return
          ref.current.value = ''
          on({
            id: uid(),
            name: f.name,
            body:
              f.size < 96000 && /text|json|xml/.test(f.type)
                ? await f.text()
                : '演示仅保留此文件的名称与大小。',
            size: f.size,
          })
        }}
      />
    </>
  )
}
const assetAllowed = (x) =>
  x &&
  (x.scope !== '指定人员' || x.author === user || x.allowed?.includes(user)) &&
  (x.state === '已发布' || manager || x.author === user)
function assetUsage(x) {
  return [...T.bots, ...visibleRooms(), ...visibleTasks()]
    .filter((a) => a.assets?.includes(x.id))
    .map((a) => a.name)
}
function saveFile(scope, file) {
  const prev = T.files.find(
    (x) => x.task === scope.task && x.session === scope.session && x.name === file.name && fileAllowed(x),
  )
  const x = {
    ...scope,
    ...file,
    owner: user,
    v: (prev?.v || 0) + 1,
    scope: prev?.scope || '协作内',
    allowed: prev?.allowed || [],
  }
  T.files.unshift(x)
  return x
}
function fileAllowed(x) {
  if (!x) return false
  if (x.scope === '指定人员' && x.owner !== user && !x.allowed.includes(user)) return false
  return x.task ? allowed(get(T.tasks, x.task)) : canSession(get(T.sessions, x.session))
}
function FilesPanel({ scope }) {
  const list = T.files.filter((x) =>
    scope.task ? x.task === scope.task : scope.session && x.session === scope.session,
  )
  const [q, set] = use('')
  const add = (file) => {
    const sessionId = scope.session || (!scope.task && newSession(scope.agent, true).id)
    const apply = () => {
      saveFile(scope.task ? scope : { session: sessionId }, file)
      commit('文件已添加', '更新工作文件', get(T.tasks, scope.task))
    }
    if (list.some((x) => x.name === file.name && fileAllowed(x)))
      ask('同名文件', '保留旧版本，并将本次上传作为新版本。', apply, '保存新版本')
    else apply()
  }
  return (
    <Block title="工作文件" action={!viewer && <UploadControl on={add} />}>
      <Filter q={q} set={set} placeholder="搜索工作文件" />
      {['输入资料', '过程文件'].map((name, i) => {
        const l = list.filter((x) => fileAllowed(x) && !!x.process === !!i)
        return (
          <details key={name} open>
            <summary>
              {name} · {l.length}
            </summary>
            {search(l, q).map((x) => (
              <Row
                key={x.id}
                lead={<DotIcon i={File} />}
                title={x.name}
                desc={'v' + x.v + ' · ' + x.scope}
                on={() => panel('file', { file: x })}
              />
            ))}
          </details>
        )
      })}
      {list.some((x) => !fileAllowed(x)) && <Hint>部分文件需要额外授权。</Hint>}
      {!viewer && (
        <B small i={FilePlus2} on={() => panel('file', { scope })}>
          新建过程文件
        </B>
      )}
    </Block>
  )
}
function Assets() {
  const [q, set] = use(''),
    [tab, pick] = use('全部')
  const list = search(
    T.assets.filter((x) => assetAllowed(x) && (tab === '全部' || tab === x.type)),
    q,
  )
  return (
    <Page
      title="共享资产"
      subtitle="给 Bot、小队和任务选择可用的知识与能力。"
      actions={!viewer && createBtn('asset', {}, '添加资产')}
    >
      <Tabs
        items={['全部', '知识', '指令', 'Skill', '验证 Skill', '工具', '记忆', '文件']}
        value={tab}
        on={pick}
      />
      <Filter q={q} set={set} placeholder="搜索名称、类型或内容" />
      <Block>
        {list.map((x) => (
          <Row
            key={x.id}
            title={x.name}
            lead={
              <DotIcon
                i={{ 知识: BookOpen, 文件: FileText, 记忆: BrainCircuit, 工具: Boxes }[x.type] || Zap}
                tone={x.type === '知识' ? 'violet' : 'azure'}
              />
            }
            desc={x.type + ' · v' + x.v + ' · ' + x.source + ' · ' + assetUsage(x).length + ' 处引用'}
            tail={<TagState s={x.expires && x.expires < day(0) ? '已过期' : x.state} />}
            on={() => panel('asset', { id: x.id })}
          />
        ))}
        {!list.length && <Empty />}
      </Block>
      <Block title="团队工作文件">
        {T.files.filter(fileAllowed).map((x) => (
          <Row
            key={x.id}
            title={x.name}
            desc={x.scope + ' · v' + x.v}
            on={() => panel('file', { file: x })}
          />
        ))}
        {!T.files.filter(fileAllowed).length && <p>在会话或任务内上传的获准文件会显示在这里。</p>}
      </Block>
    </Page>
  )
}
function ResourcePanel({ k, p }) {
  const { a, s, m, file, scope } = p,
    x = get(T.assets, p.id),
    saved = T.files.find((v) => v.id === file?.id),
    isFile = k === 'file'
  const initial =
    k === 'context'
      ? { refs: draft(a, s).refs, ref: draft(a, s).workerRef || s?.workerRef }
      : k === 'shareMessage'
        ? { body: m.body, room: visibleRooms()[0]?.id }
        : k === 'publish'
          ? { name: p.name, body: p.body, scope: '所在小队' }
          : isFile
            ? saved || file || { name: '', body: '', scope: '协作内', allowed: [] }
            : x || {
                name: '',
                type: '知识',
                source: '人工添加',
                scope: '团队',
                allowed: [],
                expires: day(90),
                body: '',
                state: '候选',
              }
  const [d, set, f] = useData(initial),
    [q, find] = use(''),
    [edit, change] = use(!file && !x)
  if (k === 'context')
    return (
      <Dock
        title="引用上下文"
        desc="仅下次发送时附带勾选的资料，可随时移除。"
        foot={
          <B
            tone="primary"
            on={() => {
              Object.assign(draft(a, s), { refs: d.refs, workerRef: d.ref })
              onSave('引用已更新', '')
            }}
          >
            应用引用
          </B>
        }
      >
        {f('工作对象（可选）', 'ref', null, { placeholder: '项目、工单或仓库' })}
        <Filter q={q} set={find} placeholder="搜索已获准的资源" />
        {search(usable(), q).map((x) => (
          <Row
            key={x.id}
            lead={<DotIcon i={BookOpen} />}
            title={x.name}
            desc={x.source + ' · v' + x.v + ' · ' + x.scope}
            on={() => panel('asset', { id: x.id }, true)}
          >
            <B
              tone={d.refs.includes(x.id) ? 'soft' : 'outline'}
              small
              on={() =>
                set('refs', d.refs.includes(x.id) ? d.refs.filter((v) => v !== x.id) : [...d.refs, x.id])
              }
            >
              {d.refs.includes(x.id) ? '移除' : '引用'}
            </B>
          </Row>
        ))}
      </Dock>
    )
  if (k === 'shareMessage')
    return (
      <Dock
        title="分享选定消息"
        desc="只向所选小队的公共讨论分享下方正文，请先检查内容。不会转发会话历史或附件。"
        foot={
          <B
            tone="primary"
            on={() => {
              if (!d.body.trim()) return flash('请确认分享内容')
              if (!d.room) {
                manage(
                  'builder',
                  {
                    type: 'room',
                    share: d.body,
                    init: { members: [user, s.agent].filter((v) => !agent(v)?.members) },
                  },
                  true,
                )
                return
              }
              const b = publicSession(d.room)
              if (!canSession(b)) return flash('请重新选择可以访问的小队')
              say(b, user, d.body)
              commit('已分享选定内容', '分享消息到指定 Room')
              roomGo(b.agent, b.id)
            }}
          >
            确认分享
          </B>
        }
      >
        {f('分享到', 'room', [...opts(visibleRooms()), ['', '组建新小队']])}
        {f('分享内容', 'body', null, { area: 8 })}
      </Dock>
    )
  if (k === 'publish')
    return (
      <Dock
        title="发布成果"
        desc="只保留以下结论，原始消息及附件继续保留在原会话。"
        foot={
          <B
            tone="primary"
            on={() => {
              if (!requireWrite() || !d.name.trim() || !d.body.trim()) return flash('请填写名称和正文')
              if (p.task) {
                const t = get(visibleTasks(), p.task)
                if (!t || !active(t)) return flash('已结束的任务不能追加候选成果')
                const art = artifact(T, t, d.body, '待验证', user)
                art.name = d.name
                stateOf(t, '待验证')
                commit('已提交验证', '从工作文件生成候选成果', t)
                panel('art', { id: art.id })
                return
              }
              const art = {
                ...d,
                id: uid(),
                source: p.source,
                session: p.session,
                author: user,
                v: 1,
                state: '已发布',
                published: true,
                created: day(0),
                proof: ['讨论结论经 ' + who(user) + ' 确认发布'],
              }
              T.arts.unshift(art)
              const b = get(T.sessions, p.session)
              if (b) say(b, user, '已发布讨论结论', { card: 'art', data: art.id })
              commit('已发布讨论成果')
              panel('art', { id: art.id })
            }}
          >
            {p.task ? '提交验证' : '确认发布'}
          </B>
        }
      >
        {f('成果名称', 'name')}
        {f('正文', 'body', null, { area: 10 })}
        {!p.task && f('可见范围', 'scope', ['所在小队', '团队'])}
      </Dock>
    )
  if (isFile) {
    const can = !viewer && (!file || saved?.owner === user)
    if (file && (!saved || !fileAllowed(saved))) return <Dock title="文件">{decline()}</Dock>
    function save() {
      if (!d.name.trim()) return flash('请填写名称')
      const ctx = saved
        ? { task: saved.task, session: saved.session }
        : scope.task
          ? scope
          : { session: scope.session || newSession(scope.agent, true).id }
      const apply = () => {
        const rec = saveFile(ctx, { ...d, id: uid(), process: true })
        rec.scope = d.scope
        rec.allowed = d.allowed
        onSave('文件版本已保留', '更新文件版本', get(T.tasks, ctx.task))
      }
      if (
        saved &&
        T.files.some(
          (x) => x.name === d.name && x.task === ctx.task && x.session === ctx.session && x.v > saved.v,
        )
      )
        ask('存在更新的版本', '将编辑内容另存为新版本，原有文件继续保留。', apply, '另存新版本')
      else apply()
    }
    return (
      <Dock
        title={file ? '文件预览' : '新建过程文件'}
        foot={
          can &&
          (edit ? (
            <B tone="primary" on={save}>
              保存文件
            </B>
          ) : (
            <>
              <B on={() => change(true)}>编辑新版本</B>
              {(saved.task || get(T.sessions, saved.session)?.room) && (
                <B
                  tone="primary"
                  on={() =>
                    panel('publish', { ...saved, source: get(T.sessions, saved.session)?.agent }, true)
                  }
                >
                  发布成果
                </B>
              )}
            </>
          ))
        }
      >
        {edit ? (
          <>
            {f('文件名', 'name')}
            {f('正文', 'body', null, { area: 9 })}
            {f('权限', 'scope', ['协作内', '指定人员'])}
            {d.scope === '指定人员' && (
              <Pick options={humanOptions()} values={d.allowed} on={(v) => set('allowed', v)} />
            )}
          </>
        ) : (
          <>
            <h3>
              {saved.name} · v{saved.v}
            </h3>
            <Line k="权限">{saved.scope}</Line>
            <article className="paper">{saved.body}</article>
            <B i={Download} on={() => download(saved.name + '.txt', saved.body)}>
              导出预览文本
            </B>
          </>
        )}
      </Dock>
    )
  }
  const can = !viewer && (!x || x.author === user || manager)
  function save(state) {
    if (!d.name.trim() || !d.body.trim()) return flash('请填写名称和内容')
    if (T.assets.some((v) => v !== x && v.name === d.name && v.type === d.type))
      return flash('存在同名资产，请更名或更新原版本')
    if (x) version(x, { ...d, state })
    else T.assets.unshift({ ...d, id: uid(), v: 1, author: user, versions: [], state })
    onSave('资产已保存')
  }
  return (
    <Dock
      title={edit ? '编辑资产' : '资产详情'}
      foot={
        can && (
          <>
            {edit ? (
              <>
                <B on={() => save('候选')}>保存候选</B>
                {manager && (
                  <B tone="primary" on={() => save('已发布')}>
                    确认发布
                  </B>
                )}
              </>
            ) : (
              <>
                <B on={() => change(true)}>编辑新版本</B>
                {manager && (
                  <B tone="primary" on={() => save(x.state === '候选' ? '已发布' : '候选')}>
                    {x.state === '候选' ? '审核通过' : '撤回发布'}
                  </B>
                )}
              </>
            )}
          </>
        )
      }
    >
      {edit ? (
        <>
          {f('名称', 'name')}
          {f('类型', 'type', ['知识', '指令', 'Skill', '验证 Skill', '工具', '记忆', '文件'])}
          {f('内容', 'body', null, { area: 7 })}
          {f('来源', 'source')}
          {f('有效期', 'expires', null, { type: 'date' })}
          {f('可见范围', 'scope', ['团队', '指定人员'])}
          {d.scope === '指定人员' && (
            <Pick options={humanOptions()} values={d.allowed} on={(v) => set('allowed', v)} />
          )}
        </>
      ) : (
        <>
          <h3>{x.name}</h3>
          <Line k="来源">{x.source}</Line>
          <Line k="有效期">{x.expires}</Line>
          <Line k="引用影响">{assetUsage(x).join('、') || '暂无引用'}</Line>
          <div className="paper">{x.body}</div>
          <Versions
            x={x}
            onRestore={(v) => {
              version(x, { ...v, scope: x.scope, allowed: x.allowed })
              onSave('已恢复并保留历史')
            }}
          />
        </>
      )}
    </Dock>
  )
}
function ArtRow({ a }) {
  return (
    <Row
      title={a.name}
      desc={'v' + a.v + ' · ' + (a.summaryOnly ? '团队发布' : who(a.source)) + ' · ' + a.created.slice(5)}
      lead={<DotIcon i={FileText} tone="violet" />}
      tail={<TagState s={a.state} />}
      on={() => panel('art', { id: a.id })}
    />
  )
}
function Arts() {
  const [q, find] = use(''),
    [source, pick] = use(''),
    [state, select] = use('全部')
  const list = search(visibleArts(), q).filter(
    (a) =>
      (!source || a.source === source) &&
      (state === '全部' || (state === '已发布' && a.published) || a.state === state),
  )
  return (
    <Page title="成果中心" subtitle="查看当前团队的报告、方案与验证记录。">
      <Tabs items={['全部', '待验证', '待复核', '待验收', '已验收', '已发布']} value={state} on={select} />
      <div className="toolbar">
        <Filter q={q} set={find} placeholder="搜索成果或正文" />
        <Select
          title="成果来源"
          value={source}
          options={[['', '所有来源'], ...opts(entities())]}
          on={pick}
        />
      </div>
      {list.map((a) => (
        <ArtRow a={a} key={a.id} />
      ))}
      {!list.length && <Empty />}
    </Page>
  )
}
function ArtDetail({ p }) {
  const a = get(visibleArts(), p.id),
    t = get(T.tasks, a?.task),
    [tab, pick] = use('正文')
  const [d, set, f] = useData({
    method: '验证 Skill',
    evidence: '',
    issue: '',
    scope: '团队',
    summary: '',
    checked: false,
  })
  if (!a) return <Dock title="成果">{decline()}</Dock>
  if (a.summaryOnly)
    return (
      <Dock title="脱敏报告" desc="仅包含发布人确认的摘要。">
        <article className="paper">{a.body}</article>
      </Dock>
    )
  const latest = t && taskArts(t)[0] === a,
    can = latest && editable(t) && active(t),
    publish = !viewer && (t ? editable(t) : manager || a.author === user)
  function review(ok) {
    if (!can || a.state !== '待复核' || !a.proof.length || (a.author === user && d.method === '人工复核'))
      return flash('需要独立复核人与有效证据')
    if (!ok) return reject()
    a.review = '独立复核通过 · ' + (d.method === '人工复核' ? who(user) : '独立验证员（模拟）')
    a.state = '待验收'
    stateOf(t, '待验收')
    endItems(t)
    attention(T, t, '验收', '验收' + t.name, { art: a.id })
    commit('已提交验收', a.review, t)
  }
  function reject() {
    a.state = '已驳回'
    t.issue = d.issue || '异常恢复路径缺少证据'
    a.issue = t.issue
    stateOf(t, '返工中', t.issue)
    const target = t.nodes.find((n) => n.who === 'code') || t.nodes.at(-1)
    const redo = (n) => n === target || n.dep.some((k) => redo(get(t.nodes, k)))
    for (const n of t.nodes.filter(redo)) {
      n.state = n === target ? '执行中' : '等待中'
      n.evidence = ''
    }
    endItems(t)
    commit('已退回相关分支', t.issue, t)
    openTask(t)
  }
  function verify() {
    if (!d.checked && !d.evidence.trim()) return flash('请先提供证据或完成模拟检查')
    a.proof.push(d.method + ' · ' + (d.evidence || '场景、范围和异常恢复检查通过（模拟）'))
    a.state = '待复核'
    stateOf(t, '待复核')
    attention(T, t, '复核', '独立复核' + t.name, { art: a.id })
    commit('已提交复核', '验证完成，关联 v' + a.v, t)
  }
  function accept() {
    if (!a.proof.length || !a.review || user !== t.reviewer || !can)
      return flash('需验收人核对该版本证据和独立复核记录')
    a.state = '已验收'
    a.accepted = who(user) + ' · ' + day(0)
    stateOf(t, '已完成')
    endItems(t)
    commit('已验收 v' + a.v, '已验收 v' + a.v + '，业务结果单独记录', t)
  }
  const actions = can && ['待验证', '待复核', '待验收'].includes(a.state)
  return (
    <Dock
      title={'成果预览 · v' + a.v}
      large
      foot={
        actions ? (
          <>
            {tab !== '验证与验收' ? (
              <B tone="primary" on={() => pick('验证与验收')}>
                查看验证与验收
              </B>
            ) : (
              <>
                <B on={reject}>驳回返工</B>
                {a.state === '待验证' ? (
                  <B tone="primary" on={verify}>
                    提交验证证据
                  </B>
                ) : a.state === '待复核' ? (
                  <B tone="primary" on={() => review(true)}>
                    独立复核通过
                  </B>
                ) : (
                  <B tone="primary" on={accept}>
                    验收 v{a.v}
                  </B>
                )}
              </>
            )}
          </>
        ) : (
          <>
            <B i={Download} on={() => download(a.name + '-v' + a.v + '.txt', a.body)}>
              下载
            </B>
            {!viewer && (
              <B
                tone="soft"
                on={() =>
                  panel(
                    'newTask',
                    { name: '基于' + a.name + '继续工作', quote: a.body, agent: a.source },
                    true,
                  )
                }
              >
                复用
              </B>
            )}
            {publish && (
              <B tone="primary" on={() => pick('发布与分享')}>
                管理发布
              </B>
            )}
          </>
        )
      }
    >
      <h2>{a.name}</h2>
      <div className="toolbar">
        <TagState s={a.state} />
        <small>
          {who(a.author)} · {a.created}
        </small>
      </div>
      <Tabs items={['正文', '验证与验收', '发布与分享']} value={tab} on={pick} />
      {tab === '正文' ? (
        <>
          <article className="paper">{a.body}</article>
          {t && (
            <>
              <B i={ArrowUpRight} on={() => openTask(t)}>
                来源任务 · T-{t.number}
              </B>
              <Block title="版本">
                {taskArts(t).map((v) => (
                  <Row
                    key={v.id}
                    title={'v' + v.v + ' · ' + v.state}
                    on={() => panel('art', { id: v.id })}
                  />
                ))}
              </Block>
            </>
          )}
        </>
      ) : tab === '验证与验收' ? (
        <>
          {t && <Line k="成功条件">{t.criteria}</Line>}
          <Line k="证据">{a.proof.join('\n') || '尚未提交'}</Line>
          {a.review && <Line k="独立复核">{a.review}</Line>}
          {a.issue && <Hint warn>{a.issue}</Hint>}
          {actions && (
            <>
              {a.state === '待验证' && (
                <>
                  {f('验证方式', 'method', ['验证 Skill', '独立测试', '人工复核'])}
                  {f('验证记录', 'evidence', null, { area: true })}
                  {f('模拟检查正常和异常路径', 'checked', null, { check: true })}
                </>
              )}
              {a.state === '待复核' && f('复核方式', 'method', ['独立测试', '人工复核'])}
              {f('返工原因', 'issue', null, { placeholder: '异常恢复路径缺少证据' })}
            </>
          )}
          {t && (
            <Line k="成果验收">
              {a.state === '已验收' ? a.accepted || '已通过' : '等待 ' + who(t.reviewer)}
            </Line>
          )}
          {a.state === '已验收' && (
            <Block title="业务结果">
              <Hint>成果验收完成后，仍需单独跟踪实际业务效果。</Hint>
              <Select
                value={a.business || '待观察'}
                options={['待观察', '业务达标', '业务未达标']}
                on={(v) => {
                  if (!publish) return flash('请由责任人更新')
                  a.business = v
                  commit('业务结果已更新', '记录业务结果 ' + v, t)
                }}
              />
            </Block>
          )}
        </>
      ) : (
        <>
          <Line k="发布状态">{a.published ? '已发布 · ' + a.scope : '尚未发布'}</Line>
          {publish && (a.state === '已验收' || !t) ? (
            a.published ? (
              <B
                tone="outline"
                on={() => {
                  a.published = false
                  a.link = ''
                  if (!t) a.state = '已撤回'
                  commit('分享已撤回', '撤回分享', t)
                }}
              >
                撤回分享
              </B>
            ) : (
              <>
                {t?.secret || t?.private ? (
                  <Hint>只发布脱敏摘要。任务名称、原文和附件继续受限。</Hint>
                ) : (
                  f('分享范围', 'scope', ['团队', '来源小队', '脱敏摘要'])
                )}
                {f('对外摘要', 'summary', null, { area: true })}
                <B
                  tone="primary"
                  on={() => {
                    if ((t?.secret || t?.private || d.scope === '脱敏摘要') && !d.summary.trim())
                      return flash('请先填写可共享的脱敏摘要')
                    Object.assign(a, {
                      published: true,
                      scope: t?.secret || t?.private ? '脱敏摘要' : d.scope,
                      summary: d.summary,
                    })
                    if (!t) a.state = '已发布'
                    const c = get(T.calls, t?.call)
                    if (c) {
                      c.result = d.summary || a.body
                      c.state = '已回传'
                    }
                    commit('已发布指定版本', '发布成果 v' + a.v, t)
                  }}
                >
                  发布成果
                </B>
              </>
            )
          ) : (
            <p>任务成果需通过验收后，由获准成员发布。</p>
          )}
        </>
      )}
    </Dock>
  )
}
