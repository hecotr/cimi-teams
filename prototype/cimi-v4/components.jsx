const root = createRoot(document.getElementById('root'))
let pane = null,
  notice = '',
  toastTimer,
  navOpen = false,
  folded = false,
  confirming = null,
  searchText = '',
  busy = {},
  lastHash = ''
const defaultPage = () => (T.main && !viewer && !agent(T.main)?.off ? 'chat/' + T.main : 'overview')
function path() {
  const [page, id = '', tab = '', key = ''] = decodeURI(location.hash.slice(1) || defaultPage()).split('/')
  return { page, id, tab, key }
}
function draw() {
  sync()
  root.render(<App />)
}
function flash(msg) {
  notice = msg
  clearTimeout(toastTimer)
  toastTimer = setTimeout(() => {
    notice = ''
    draw()
  }, 2600)
  draw()
}
function commit(msg, activity = msg, t) {
  if (activity) log(activity, t)
  persist()
  if (msg) flash(msg)
  else draw()
}
function hide() {
  pane = null
  confirming = null
  navOpen = false
  draw()
}
function panel(kind, data = {}, back = false) {
  pane = { kind, data, back: back ? pane : null, key: uid() }
  confirming = null
  navOpen = false
  draw()
}
function close() {
  pane = pane?.back || null
  confirming = null
  draw()
}
function go(page, id = '', tab = '', key = '') {
  pane = null
  confirming = null
  navOpen = false
  searchText = ''
  const href = [page, id, tab, key].join('/').replace(/\/+$/, '')
  if (location.hash.slice(1) !== href) {
    history.pushState({}, '', '#' + href)
  }
  draw()
}
function roomGo(id, s) {
  go('chat', id, s || '')
}
function openTask(t) {
  go('task', t.id)
}
function ask(title, desc, yes, action = '确认', danger = false) {
  confirming = { title, desc, yes, action, danger }
  draw()
}
function requireWrite() {
  if (viewer) {
    flash('当前身份或团队为只读，可在团队设置申请访问')
    return false
  }
  return true
}
function manage(kind, data = {}, back = false) {
  if (manager && !viewer) panel(kind, data, back)
  else panel('request', { object: '团队管理', why: '仅团队管理者可以更改此配置。' }, back)
}
function download(name, text) {
  const a = document.createElement('a')
  a.href = URL.createObjectURL(new Blob([text], { type: 'text/plain;charset=utf-8' }))
  a.download = name
  a.click()
  setTimeout(() => URL.revokeObjectURL(a.href), 500)
}
const facesByRoom = [Shapes, CodeXml, ChartColumn, ShieldCheck],
  roomColors = ['purple', 'sky', 'orange', 'mint']
function Robot({ color = 'blue', size = 28, big = false }) {
  const id = useId().replace(/:/g, ''),
    u = (k) => 'url(#' + id + k + ')'
  return (
    <svg
      aria-hidden="true"
      className={'robot ' + color}
      width={size * (big ? 1.44 : 1)}
      height={size}
      viewBox={big ? '-25 -5 154 109' : '0 0 104 100'}
    >
      <defs>
        <linearGradient id={id + 'frame'} x1=".3" y1="0" x2=".6" y2="1">
          <stop stopColor="var(--glint)" />
          <stop offset=".17" stopColor="var(--bright)" />
          <stop offset=".65" stopColor="var(--hue)" />
          <stop offset=".9" stopColor="var(--deep)" />
          <stop offset="1" stopColor="var(--bright)" />
        </linearGradient>
        <linearGradient id={id + 'face'} x1="0" x2=".3" y1="0" y2="1">
          <stop stopColor="var(--glass)" />
          <stop offset=".51" stopColor="var(--night)" />
          <stop offset="1" stopColor="var(--visor)" />
        </linearGradient>
        <radialGradient id={id + 'shine'} cx=".42" cy=".12" r=".86">
          <stop stopColor="white" />
          <stop offset=".45" stopColor="var(--glint)" />
          <stop offset="1" stopColor="var(--bright)" />
        </radialGradient>
        <radialGradient id={id + 'floor'}>
          <stop stopColor="var(--hue)" stopOpacity=".27" />
          <stop offset="1" stopColor="var(--hue)" stopOpacity="0" />
        </radialGradient>
      </defs>
      {big && (
        <>
          <ellipse cx="50" cy="95" rx="38" ry="6" fill={u('floor')} />
          <g fill="var(--hue)">
            <path d="M-5 18Q-4 28 5 29Q-4 30-5 40Q-6 30-15 29Q-6 28-5 18" />
            <path d="M110 50Q111 58 119 59Q111 60 110 68Q109 60 101 59Q109 58 110 50" opacity=".74" />
            <circle cx="101" cy="14" r="3" opacity=".53" />
            <circle cx="3" cy="64" r="2" opacity=".55" />
          </g>
        </>
      )}
      <g transform={big ? 'rotate(-7 52 50) translate(3 -1)' : 'translate(-6 -7) scale(1.12)'}>
        <path d="M35 29L30 13" stroke="var(--deep)" strokeWidth="4" />
        <circle cx="29" cy="11" r="6.6" fill={u('frame')} />
        <rect x="3" y="42" width="98" height="26" rx="11" fill="var(--deep)" />
        <rect x="1" y="42" width="12" height="25" rx="6" fill={u('frame')} />
        <rect x="91" y="42" width="12" height="25" rx="6" fill={u('frame')} />
        <rect x="10" y="18" width="84" height="67" rx="29" fill={u('frame')} />
        <path
          d="M21 30Q32 17 63 21"
          stroke="white"
          strokeOpacity=".7"
          strokeLinecap="round"
          strokeWidth="2"
          fill="none"
        />
        <rect x="16" y="30" width="73" height="49" rx="21" fill={u('shine')} />
        <rect x="19" y="32" width="67" height="44" rx="19" fill={u('face')} />
        <path d="M24 48Q27 33 56 35L40 39Q30 40 24 48" fill="white" opacity=".2" />
        {[38, 67].map((x) => (
          <g key={x}>
            <rect x={x - 5} y="43" width="10" height="19" rx="5" fill="var(--eye)" opacity=".2" />
            <rect x={x - 3.8} y="44" width="7.6" height="17" rx="4" fill="var(--eye)" />
          </g>
        ))}
        <path
          d="M47 62Q52 68 58 62"
          stroke="var(--eye)"
          strokeWidth="2.8"
          strokeLinecap="round"
          fill="none"
        />
      </g>
    </svg>
  )
}
function Av({ id, size = 30, obj }) {
  const a = obj || agent(id),
    person = humans[id],
    ri = Math.max(
      0,
      roomPresets.findIndex((r) => r[0] === id),
    ),
    index = a?.tone ?? ri
  if (person)
    return (
      <span
        className="avatar face"
        title={person[0]}
        style={{
          width: size,
          height: size,
          backgroundPosition: (person[2] % 3) * 50 + '% ' + Math.floor(person[2] / 3) * 50 + '%',
        }}
      />
    )
  if (a?.members)
    return (
      <span
        title={a.name}
        className={'avatar roomicon ' + roomColors[index % 4]}
        style={{ width: size, height: size }}
      >
        {React.createElement(facesByRoom[index % 4], { size: Math.round(size * 0.61) })}
      </span>
    )
  return (
    <span
      title={a?.name}
      className={'avatar boticon ' + (a?.color || 'blue')}
      style={{ width: size, height: size }}
    >
      <Robot color={a?.color} size={size * 0.86} />
    </span>
  )
}
function Stack({ ids = [], max = 4, size = 25 }) {
  return (
    <span className="stack">
      {[...new Set(ids)].slice(0, max).map((k) => (
        <Av key={k} id={k} size={size} />
      ))}
      {ids.length > max && <i>+{ids.length - max}</i>}
    </span>
  )
}
function B({ i: I, children, on, tone = '', title, small, cl = '', ...props }) {
  return (
    <button
      type="button"
      title={title}
      aria-label={title || undefined}
      className={'btn ' + tone + (small ? ' small' : '') + (!children ? ' iconOnly' : '') + ' ' + cl}
      onClick={on}
      {...props}
    >
      {I && <I size={small ? 15 : 17} strokeWidth={1.8} />}
      {children}
    </button>
  )
}
function Drop({ items, children, align = 'end', title = '更多操作', trigger, icon = Ellipsis }) {
  return (
    <Menu.Root modal={false}>
      <Menu.Trigger aria-label={title} title={title} className={trigger || 'btn iconOnly'}>
        {children || React.createElement(icon, { size: 18 })}
      </Menu.Trigger>
      <Menu.Portal>
        <Menu.Content className="menu" align={align} sideOffset={7} collisionPadding={10}>
          {items.filter(Boolean).map((it, i) =>
            it === '-' ? (
              <Menu.Separator key={i} />
            ) : typeof it === 'string' ? (
              <Menu.Label key={i}>{it}</Menu.Label>
            ) : (
              <Menu.Item key={i} className={'option ' + (it[3] || '')} onSelect={it[1]}>
                {it[2] && React.createElement(it[2], { size: 16 })}
                {it[0]}
              </Menu.Item>
            ),
          )}
        </Menu.Content>
      </Menu.Portal>
    </Menu.Root>
  )
}
function TagState({ s }) {
  const [I, c] =
    /验收$|待复核|阻塞|待审批|待确认|候选|风险|待评测/.test(s) && s !== '已验收'
      ? [Clock3, 'amber']
      : /已完成|已通过|已发布|开放|成功|已验收|在线|已启用|通过$/.test(s)
        ? [CircleCheck, 'green']
        : /进行中|执行中|返工|自治|协作|运行中/.test(s)
          ? [Loader2, 'azure']
          : /拒绝|失败|故障|离线|异常/.test(s)
            ? [CircleAlert, 'red']
            : [CircleDashed, 'gray']
  return (
    <span className={'tag ' + c}>
      <I size={13} strokeWidth="2" />
      {s}
    </span>
  )
}
function Tabs({ items, value, on, seg = false }) {
  return (
    <div className={seg ? 'segments' : 'tabs'}>
      {items.map((a) => {
        let [id, name, count] = Array.isArray(a) ? a : [a, a]
        return (
          <button
            type="button"
            aria-pressed={value === id}
            className={value === id ? 'picked' : ''}
            key={id}
            onClick={() => on(id)}
          >
            {name}
            {count != null && <span>{count}</span>}
          </button>
        )
      })}
    </div>
  )
}
function Field({
  label,
  k,
  data,
  opts,
  area = false,
  check = false,
  set,
  placeholder = '',
  type = 'text',
  hint,
  required = false,
  disabled = false,
}) {
  const props = {
    disabled,
    required,
    'aria-label': label,
    onChange: (e) => set(k, check ? e.target.checked : e.target.value),
  }
  const value = data[k] ?? ''
  return (
    <label className={'field ' + (check ? 'boolean' : '')}>
      <span>
        {label}
        {required && <em> *</em>}
      </span>
      {opts ? (
        <select {...props} value={value}>
          {opts.map((a) => {
            const [v, n] = Array.isArray(a) ? a : [a, a]
            return (
              <option key={v} value={v}>
                {n}
              </option>
            )
          })}
        </select>
      ) : area ? (
        <textarea rows={area === true ? 3 : area} {...props} placeholder={placeholder} value={value} />
      ) : check ? (
        <input {...props} type="checkbox" checked={!!value} />
      ) : (
        <input {...props} type={type} placeholder={placeholder} value={value} />
      )}
      {hint && <small>{hint}</small>}
    </label>
  )
}
function inputForm(d, set) {
  return (label, k, opts, props = {}) => <Field {...{ label, k, data: d, set, opts }} {...props} />
}
function useData(init, cacheKey) {
  const [d, update] = use(() => copy((cacheKey && D.forms[cacheKey]) || init))
  function set(k, v) {
    const next = { ...d, ...(typeof k === 'object' ? k : { [k]: v }) }
    update(next)
    if (cacheKey) {
      D.forms[cacheKey] = next
      persist()
    }
  }
  return [d, set, inputForm(d, set)]
}
function Pick({ options, values = [], on }) {
  return (
    <div className="pick">
      {options.map(([v, n]) => (
        <button
          type="button"
          key={v}
          aria-label={n}
          className={values.includes(v) ? 'chosen' : ''}
          aria-pressed={values.includes(v)}
          onClick={() => on(values.includes(v) ? values.filter((x) => x !== v) : [...values, v])}
        >
          {agent(v) || humans[v] ? (
            <Av id={v} size={22} />
          ) : values.includes(v) ? (
            <Check size={15} />
          ) : (
            <Plus size={15} />
          )}{' '}
          {n}
        </button>
      ))}
    </div>
  )
}
function Filter({ q, set, placeholder = '搜索' }) {
  return (
    <label className="filter">
      <Search size={16} />
      <input
        type="search"
        value={q}
        onChange={(e) => set(e.target.value)}
        placeholder={placeholder}
        aria-label={placeholder}
      />
    </label>
  )
}
function Select({ value, on, options, title = '筛选' }) {
  return (
    <select className="quickselect" aria-label={title} value={value} onChange={(e) => on(e.target.value)}>
      {options.map((a) =>
        Array.isArray(a) ? (
          <option key={a[0]} value={a[0]}>
            {a[1]}
          </option>
        ) : (
          <option key={a}>{a}</option>
        ),
      )}
    </select>
  )
}
function Empty({ title = '暂无记录', desc = '调整筛选条件，或创建一条新记录。', children }) {
  return (
    <div className="empty">
      <Inbox size={32} />
      <h3>{title}</h3>
      <p>{desc}</p>
      {children}
    </div>
  )
}
function Hint({ children, warn = false }) {
  return (
    <div className={'hint ' + (warn ? 'warn' : '')}>
      <Info size={16} />
      <span>{children}</span>
    </div>
  )
}
function Line({ k, children }) {
  return (
    <div className="line">
      <small>{k}</small>
      <div>{children || '未设置'}</div>
    </div>
  )
}
function Row({ title, desc, lead, on, tail, children, cl = '' }) {
  return (
    <div className={'row ' + cl}>
      {React.createElement(
        on ? 'button' : 'div',
        on ? { className: 'rowmain', onClick: on, type: 'button' } : { className: 'rowmain' },
        lead,
        <div className="fill">
          <b className="cut" title={typeof title === 'string' ? title : ''}>
            {title}
          </b>
          {desc && <small className="cut">{desc}</small>}
        </div>,
        tail,
      )}
      {children}
    </div>
  )
}
function DotIcon({ i: I = FileText, tone = 'azure' }) {
  return (
    <span className={'symbol ' + tone}>
      <I size={19} />
    </span>
  )
}
function Block({ title, action, children, cl = '' }) {
  return (
    <section className={'block ' + cl}>
      {title && (
        <div className="sectionhead">
          <h3>{title}</h3>
          {action}
        </div>
      )}
      {children}
    </section>
  )
}
function Page({ title, subtitle, actions, children, wide = false }) {
  return (
    <div className="scroll page">
      <div className={'container ' + (wide ? 'wide' : '')}>
        <div className="pagehead">
          <div className="fill">
            <h1>{title}</h1>
            {subtitle && <p>{subtitle}</p>}
          </div>
          <div className="actions">{actions}</div>
        </div>
        {children}
      </div>
    </div>
  )
}
function Dock({ title, desc, children, foot, large = false }) {
  return (
    <aside className={'dock ' + (large ? 'large' : '')} aria-label={title}>
      <header>
        {pane.back && <B i={ArrowLeft} title="返回" on={close} />}
        <h2 className="fill cut">{title}</h2>
        <B title="收起面板" i={X} on={close} />
      </header>
      <div className="scroll dockbody">
        {desc && <p className="desc">{desc}</p>}
        {children}
      </div>
      {foot && <div className="dockfoot">{foot}</div>}
    </aside>
  )
}
function decline(msg = '当前身份无权访问此内容') {
  return (
    <Empty title="访问受限" desc={msg}>
      <B tone="outline" on={() => panel('request', {})}>
        申请访问
      </B>
    </Empty>
  )
}
function Confirm() {
  const a = confirming
  return (
    <div className="confirm" role="alertdialog" aria-label={a.title}>
      <h3>{a.title}</h3>
      <p>{a.desc}</p>
      <div className="actions">
        <B
          on={() => {
            confirming = null
            draw()
          }}
        >
          返回
        </B>
        <B
          tone={a.danger ? 'danger' : 'primary'}
          on={() => {
            confirming = null
            a.yes()
            draw()
          }}
        >
          {a.action}
        </B>
      </div>
    </div>
  )
}
function search(arr, q) {
  return arr.filter(
    (x) =>
      !q ||
      [x.name, x.title, x.desc, x.ref, x.number, x.type, x.id, x.body]
        .join(' ')
        .toLowerCase()
        .includes(q.toLowerCase()),
  )
}
function EventList({ list }) {
  return list.length ? (
    <div className="timeline">
      {list.map((e, i) => (
        <article key={i}>
          <div>{e.body}</div>
          <small>
            {e.date} {e.time}　{who(e.by)}
          </small>
        </article>
      ))}
    </div>
  ) : (
    <Empty />
  )
}
function onSave(msg, activity = msg, t) {
  close()
  commit(msg, activity, t)
}
const opts = (a) => a.map((x) => [x.id, x.name]),
  humanOptions = () =>
    Object.keys(T.members)
      .filter((k) => T.members[k] !== '观察者')
      .map((k) => [k, who(k)]),
  botOptions = () => opts(T.bots.filter((x) => !x.off))
const createBtn = (what, data = {}, name = '新建') => (
  <B i={Plus} tone="primary" on={() => panel(what, data)}>
    {name}
  </B>
)
