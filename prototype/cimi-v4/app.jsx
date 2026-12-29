function Panel() {
  const { kind: k, data: p } = pane
  switch (k) {
    case 'feedback':
      return <Feedback />
    case 'newTask':
      return <NewTask p={p} />
    case 'builder':
      return <Builder p={p} />
    case 'profile':
    case 'sessions':
    case 'people':
    case 'switchPolicy':
      return <AgentPanel k={k} p={p} />
    case 'node':
    case 'control':
    case 'goal':
    case 'contract':
      return <TaskPanel k={k} p={p} />
    case 'art':
      return <ArtDetail p={p} />
    case 'asset':
    case 'publish':
    case 'file':
    case 'context':
    case 'shareMessage':
      return <ResourcePanel k={k} p={p} />
    case 'routine':
    case 'run':
    case 'item':
    case 'request':
    case 'notifications':
      return <OpPanel k={k} p={p} />
    default:
      return <AdminPanel k={k} p={p} />
  }
}
function App() {
  const { page, id, tab } = path(),
    a = page === 'chat' ? entities().find((x) => x.id === id) : null,
    t = page === 'task' && get(visibleTasks(), id)
  function content() {
    switch (page) {
      case 'chat':
        return a ? <Chat a={a} /> : decline()
      case 'overview':
        return <Overview />
      case 'teams':
      case 'bots':
      case 'rooms':
        return <Hub type={page.slice(0, -1)} />
      case 'tasks':
        return <Tasks />
      case 'task':
        return t ? <Task t={t} /> : decline()
      case 'routines':
        return <RoutinePage />
      case 'inbox':
        return <InboxPage />
      case 'arts':
        return <Arts />
      case 'assets':
        return <Assets />
      case 'admin':
        return <Admin />
      case 'guide':
        return <Guide />
      default:
        return (
          <Empty title="找不到这个页面">
            <B on={() => go('overview')}>回到工作概览</B>
          </Empty>
        )
    }
  }
  const side = !pane && (a || t) && showSide(a, t)
  return (
    <div className={'shell ' + (pane || side ? 'withPane' : '') + (prefs().dense ? ' dense' : '')}>
      {navOpen && <button className="scrim" onClick={hide} aria-label="关闭导航" />}
      <Sidebar />
      <main className="main">
        <Header />
        {(restoreError || saveError) && <Hint warn>本地存储不可用，请清理空间，当前改动仅本次有效。</Hint>}
        <div className="bodyarea">
          <div className="stage" key={[T.id, user, page, id, tab].join('/')}>
            {content()}
          </div>
          {pane ? <Panel key={pane.key} /> : side ? <ContextSide key={id} a={a} t={t} /> : null}
        </div>
      </main>
      {notice && (
        <div className="toast" role="status">
          {notice}
        </div>
      )}
      {confirming && <Confirm />}
    </div>
  )
}
window.addEventListener('hashchange', hide)
window.addEventListener('keydown', (e) => {
  if (e.defaultPrevented) return
  if ((e.metaKey || e.ctrlKey) && e.key.toLowerCase() === 'k') {
    e.preventDefault()
    panel('search')
  }
  if (e.key === 'Escape' && !document.querySelector('.menu')) {
    if (confirming) {
      confirming = null
      draw()
    } else if (navOpen) {
      navOpen = false
      draw()
    } else if (pane) close()
  }
})
window.addEventListener('resize', draw)
prepareConversations()
draw()
