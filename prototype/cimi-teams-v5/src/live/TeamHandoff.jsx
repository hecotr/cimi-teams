import React, { useEffect, useState } from 'react'
import { Plus, RefreshCw } from 'lucide-react'
import { api, live, seeded } from './api.js'
import { canSeeTask, openTeamTask, toast, useApp } from '../store.js'
import { Btn, Dialog, Empty, Field, Search, Status, Tabs } from '../ui.jsx'

export const nativeHandoffs = live && !seeded
const labels = {
  ACTIVE: '已发布',
  PAUSED: '已停用',
  REVOKED: '已撤权',
  SENT: '已送达，待受理',
  NEEDS_INFO: '待补充',
  ACCEPTED: '已受理',
  REJECTED: '已拒绝',
  CANCELLED: '已取消',
  FAILED: '已失败',
  RETURNED: '已回传，待验收',
  CONFIRMED: '已验收',
  SEND: '发送',
  REQUEST_INFO: '要求补充',
  SUPPLEMENT: '补充资料',
  REJECT: '拒绝',
  ACCEPT: '受理委托',
  PROGRESS: '同步进度',
  RETURN: '回传结果',
  REVISE: '要求修订',
  CONFIRM: '确认验收',
  CANCEL: '取消委托',
  FAIL: '报告失败',
  REVOKE: '撤销授权',
}
const stamp = (time) => time?.replace('T', ' ').slice(0, 16)
const active = (job) =>
  !job.secret && !job.archived && canSeeTask(job) && ['待开始', '执行中', '已阻塞'].includes(job.status)
const rich = { whiteSpace: 'pre-wrap', overflowWrap: 'anywhere' }

export function TeamHandoffServices({ t, job, roomId, node }) {
  const rooms = t.rooms.filter((r) => r.canManage && r.remoteId && r.status === '已启用')
  const [selected, select] = useState('')
  const team =
    job?.remoteTeamId || selected || rooms.find((r) => r.id === roomId)?.remoteId || rooms[0]?.remoteId
  if (
    job &&
    (job.secret || !job.remoteId || !job.remoteTeamId || !canSeeTask(job) || (node && !node.remoteId))
  )
    return <Empty title="此工作项暂不可委托" description="仅限已同步且可见的非机密团队任务。" />
  if (!rooms.some((r) => r.remoteId === team))
    return (
      <Empty title="当前身份无权管理协作" description="由已启用团队的负责人或管理员发布服务和处理委托。" />
    )
  return (
    <div className="stack">
      {!job && (
        <Field label="当前团队">
          <select value={team} onChange={(e) => select(e.target.value)}>
            {rooms.map((r) => (
              <option key={r.remoteId} value={r.remoteId}>
                {r.name}
              </option>
            ))}
          </select>
        </Field>
      )}
      <HandoffPanel
        key={[t.remoteId, team, job?.remoteId, node?.remoteId].join('/')}
        t={t}
        team={team}
        job={job}
        node={node}
      />
    </div>
  )
}

function HandoffPanel({ t, team, job, node }) {
  const path = '/teams/' + team
  const { sub } = useApp()
  const [tab, choose] = useState(job ? '跨团队委托' : sub === 'calls' ? '调用记录' : '已发布入口')
  const [needle, search] = useState('')
  const [modal, show] = useState(null)
  const [data, load] = useState(null)
  const [revision, setRevision] = useState(0)
  const [offset, page] = useState(0)
  const [error, fail] = useState('')
  const [busy, pending] = useState(true)
  const reload = () => setRevision((n) => n + 1)

  useEffect(() => {
    const controller = new AbortController()
    const { signal } = controller
    pending(true)
    fail('')
    Promise.all([
      api('/teams?scope=PROJECT&projectId=' + encodeURIComponent(t.remoteId), { signal }),
      api(path + '/handoff-services', { signal }),
      api(path + '/handoffs?offset=' + offset, { signal }),
    ])
      .then(([directory, offers, cards]) => {
        if (!signal.aborted) load({ directory, offers, cards })
      })
      .catch((e) => {
        if (signal.aborted) return
        fail(e.message)
        load(null)
        if ([401, 403, 404].includes(e.status)) show(null)
      })
      .finally(() => {
        if (!signal.aborted) pending(false)
      })
    return () => controller.abort()
  }, [t.remoteId, path, revision, offset])

  useEffect(() => {
    if (modal || busy || error || offset || tab === '已发布入口') return
    const id = setTimeout(() => {
      if (!document.hidden) reload()
    }, 15000)
    const visible = () => {
      if (!document.hidden) reload()
    }
    document.addEventListener('visibilitychange', visible)
    return () => {
      clearTimeout(id)
      document.removeEventListener('visibilitychange', visible)
    }
  }, [modal, busy, error, offset, tab, revision])

  function switchTab(next) {
    choose(next)
    search('')
    page(0)
    reload()
  }
  const { directory = [], offers = [], cards = [] } = data || {}
  const teamName = (id) => directory.find((r) => r.id === id)?.name || '已不可用的团队'
  const options = directory.filter((r) => r.id !== team && !r.directAgentId && r.status === 'ACTIVE')
  const services = offers.filter(
    (s) => s.callerId === team && s.status === 'ACTIVE' && options.some((r) => r.id === s.providerId),
  )
  const matches = (...values) => values.join(' ').toLowerCase().includes(needle.trim().toLowerCase())
  const target = node?.remoteId || job?.remoteId
  const tasks = t.tasks.filter(
    (q) => q.remoteTeamId === team && q.remoteId && active(q) && (!job || q === job),
  )
  const available = tasks
    .map((q) => ({ id: node?.remoteId || q.remoteId, title: node?.title || q.title }))
    .filter(() => !node?.done && !node?.block)
  const displayed = offers.filter((s) => matches(teamName(s.providerId), teamName(s.callerId), s.purpose))
  const history = cards.filter((r) => {
    const offer = offers.find((s) => s.id === r.offerId)
    return (
      (tab !== '跨团队委托' || !r.question) &&
      (!target ||
        r.localTaskId === target ||
        (!node && job.nodes.some((n) => n.remoteId === r.localTaskId))) &&
      matches(
        r.id,
        r.title,
        r.summary,
        labels[r.status],
        teamName(offer?.providerId),
        teamName(offer?.callerId),
      )
    )
  })
  const pin = async (service) => {
    pending(true)
    try {
      await api(path + '/handoff-services/' + service.id + '/pin', {
        method: 'PUT',
        body: { pinned: !service.pinned },
      })
      reload()
    } catch (e) {
      fail(e.message)
      pending(false)
    }
  }
  const pickAction = (card, action) => show({ kind: 'reply', card, action })
  return (
    <section className="stack" aria-label="团队协作">
      <div className="between wrap">
        {job ? (
          <strong>委托团队 · {node?.title || job.title}</strong>
        ) : (
          <Tabs value={tab} onChange={switchTab} items={['已发布入口', '调用记录', '跨团队委托']} />
        )}
        <div className="row wrap">
          <Btn size="sm" icon={RefreshCw} onClick={reload} disabled={busy}>
            刷新记录
          </Btn>
          {data && tab === '已发布入口' && (
            <Btn variant="primary" icon={Plus} onClick={() => show({ kind: 'publish' })}>
              新建发布
            </Btn>
          )}
          {data && tab === '跨团队委托' && services.length > 0 && available.length > 0 && (
            <Btn variant="primary" onClick={() => show({ kind: 'send' })}>
              发起委托
            </Btn>
          )}
        </div>
      </div>
      {error && <p role="alert">{error}</p>}
      {!data && busy && <p role="status">正在读取协作记录…</p>}
      {data && (
        <>
          {!job && (
            <div className="adm-toolbar">
              <Search
                value={needle}
                onChange={search}
                placeholder={tab === '已发布入口' ? '搜索团队或服务用途' : '搜索目标、团队或请求编号'}
              />
            </div>
          )}
          {tab === '已发布入口' ? (
            <div>
              {!displayed.length && (
                <Empty title="没有匹配的服务" description="发布时仅向指定团队开放。对方授权后才可调用。" />
              )}
              {displayed.map((s) => {
                const mine = s.providerId === team
                const partner = teamName(mine ? s.callerId : s.providerId)
                return (
                  <article key={s.id} className="adm-line" aria-label={partner + '的服务'}>
                    <div className="adm-row-main">
                      <div className="adm-info">
                        <div className="adm-title">
                          {mine ? '向 ' + partner + ' 开放' : partner + ' 提供'} · v{s.version}
                          <Status value={labels[s.status]} />
                        </div>
                        <span className="subtle">{s.purpose}</span>
                      </div>
                    </div>
                    <div className="row wrap">
                      {mine ? (
                        <>
                          <Btn
                            size="sm"
                            onClick={() =>
                              show({
                                kind: 'publish',
                                offer: s,
                                status: s.status === 'ACTIVE' ? 'PAUSED' : 'ACTIVE',
                              })
                            }
                          >
                            {s.status === 'ACTIVE' ? '停用' : '重新发布'}
                          </Btn>
                          {s.status !== 'REVOKED' && (
                            <Btn
                              size="sm"
                              onClick={() => show({ kind: 'publish', offer: s, status: 'REVOKED' })}
                            >
                              撤销授权
                            </Btn>
                          )}
                        </>
                      ) : (
                        services.includes(s) && (
                          <>
                            <Btn size="sm" disabled={busy} onClick={() => pin(s)}>
                              {s.pinned ? '移除常用' : '固定为常用'}
                            </Btn>
                            <Btn size="sm" onClick={() => show({ kind: 'send', offer: s, question: true })}>
                              直接问答
                            </Btn>
                            <Btn size="sm" onClick={() => show({ kind: 'send', offer: s })}>
                              委托任务
                            </Btn>
                          </>
                        )
                      )}
                    </div>
                  </article>
                )
              })}
            </div>
          ) : (
            <>
              {tab === '跨团队委托' && (!services.length || !available.length) && (
                <div className="notice">
                  {!services.length ? '接收方需要先向本团队发布服务。' : '当前没有可发起委托的工作项。'}
                </div>
              )}
              {history.map((card) => (
                <RequestCard key={card.id} {...{ t, card, offers, teamName, pickAction }} />
              ))}
              {!history.length && <Empty title="暂无匹配的协作记录" />}
              {(offset > 0 || cards.length === 100) && (
                <div className="row">
                  <Btn disabled={busy || !offset} onClick={() => page(offset - 100)}>
                    上一页
                  </Btn>
                  <Btn disabled={busy || cards.length < 100} onClick={() => page(offset + 100)}>
                    下一页
                  </Btn>
                </div>
              )}
            </>
          )}
        </>
      )}
      {modal && (
        <HandoffDialog
          {...{ path, modal, teamName, services, offers, options, available, team }}
          close={() => show(null)}
          onSuccess={() => {
            window.dispatchEvent(new Event('cimi-handoff-changed'))
            show(null)
            switchTab(modal.kind === 'publish' ? '已发布入口' : job ? '跨团队委托' : '调用记录')
          }}
        />
      )}
    </section>
  )
}

function RequestCard({ t, card, offers, teamName, pickAction }) {
  const offer = offers.find((s) => s.id === card.offerId)
  const partner = teamName(card.incoming ? offer?.callerId : offer?.providerId)
  const local =
    card.localTaskId &&
    t.tasks.find(
      (q) => q.remoteId === card.localTaskId || q.nodes.some((n) => n.remoteId === card.localTaskId),
    )
  const latest = card.history.at(-1)
  const actorName = (id) => t.members.find((m) => m.remoteId === id)?.name || '已离开成员'
  return (
    <article className="adm-section" aria-label={card.title}>
      <div className="between wrap">
        <strong style={rich}>{card.title}</strong>
        <Status value={card.question && card.status === 'SENT' ? '已送达，待答复' : labels[card.status]} />
      </div>
      <div className="adm-info">
        <span className="subtle">
          {card.incoming ? '来自' : '发往'} {partner} · {card.question ? '咨询' : '委托'} · 服务 v
          {card.offerVersion}
        </span>
        <span style={rich}>{card.summary}</span>
        <span className="subtle" style={rich}>
          允许回传与验收条件 · {card.returnScope}
        </span>
        {!card.question && (
          <span className="subtle">
            约定上限 {card.budget} 点 · {stamp(card.dueAt) || '未设期限'}
          </span>
        )}
      </div>
      {latest && (
        <div className="notice" style={rich}>
          {labels[latest.action]} · {latest.note}
        </div>
      )}
      <details>
        <summary>查看往来记录（{card.history.length}）</summary>
        <div className="adm-info">
          <span className="subtle">请求编号 {card.id}</span>
          {card.history.map((r) => (
            <div className="adm-line" key={r.version}>
              <div className="adm-info">
                <span className="subtle">
                  {stamp(r.createTime)} · {teamName(r.teamId)} · {actorName(r.createBy)}
                </span>
                <span style={rich}>
                  {labels[r.action]} · {r.note}
                </span>
              </div>
            </div>
          ))}
        </div>
      </details>
      <div className="row wrap">
        {card.actions.map((action, i) => (
          <Btn
            key={action}
            size="sm"
            variant={!i && action !== 'CANCEL' ? 'primary' : 'default'}
            onClick={() => pickAction(card, action)}
          >
            {card.question && action === 'CANCEL' ? '取消咨询' : labels[action]}
          </Btn>
        ))}
        {local && canSeeTask(local) && (
          <Btn size="sm" onClick={() => openTeamTask(local)}>
            查看本队任务
          </Btn>
        )}
        {card.localTaskId && !local && (
          <Btn size="sm" onClick={() => location.reload()}>
            重新载入本队任务
          </Btn>
        )}
      </div>
    </article>
  )
}

function HandoffDialog({
  path,
  modal,
  teamName,
  services,
  offers,
  options,
  available,
  team,
  close,
  onSuccess,
}) {
  const { kind, card, action, offer, question, status = 'ACTIVE' } = modal
  const [busy, pending] = useState(false)
  const [error, fail] = useState('')
  const [preview, confirm] = useState(false)
  const [clientKey] = useState(() => crypto.randomUUID())
  const [draft, set] = useState(() => ({
    callerId: offer?.callerId || '',
    purpose: offer?.purpose || '',
    offerId: offer?.id || services[0]?.id || '',
    title: '',
    summary: '',
    returnScope: '',
    budget: 0,
    dueAt: '',
    sourceTaskId: available[0]?.id || '',
    note: '',
  }))
  const chosen = services.find((s) => s.id === draft.offerId)
  const destinations = options.filter(
    (d) => !offers.some((s) => s.providerId === team && s.callerId === d.id),
  )
  const heading =
    kind === 'publish'
      ? !offer
        ? '新建发布'
        : { PAUSED: '停用服务', REVOKED: '撤销授权', ACTIVE: '重新发布' }[status]
      : kind === 'send'
        ? question
          ? '直接问答'
          : '委托团队'
        : action === 'CANCEL' && card.question
          ? '取消咨询'
          : labels[action]
  const label =
    kind === 'send'
      ? !preview
        ? '预览共享内容'
        : question
          ? '确认提问'
          : '确认委托'
      : kind === 'publish' && !offer
        ? '确认发布'
        : action === 'CONFIRM'
          ? heading
          : '确认' + heading
  const bind = (key) => ({
    value: draft[key],
    onChange: (e) => {
      set({ ...draft, [key]: e.target.value })
      fail('')
    },
  })
  const valid =
    kind === 'publish'
      ? draft.callerId && draft.purpose.trim()
      : kind === 'reply'
        ? draft.note.trim()
        : chosen &&
          draft.title.trim() &&
          draft.summary.trim() &&
          draft.returnScope.trim() &&
          (question ||
            (draft.sourceTaskId &&
              draft.budget !== '' &&
              Number(draft.budget) >= 0 &&
              /^\d{1,10}(\.\d{1,2})?$/.test(String(draft.budget))))
  const submit = async () => {
    if (!valid || busy) return
    if (kind === 'send' && !preview) return confirm(true)
    pending(true)
    fail('')
    try {
      if (kind === 'publish') {
        await api(path + '/handoff-services', {
          method: 'PUT',
          body: {
            callerId: draft.callerId,
            purpose: draft.purpose.trim(),
            status,
            version: offer?.version || 0,
          },
        })
      } else if (kind === 'send') {
        await api(path + '/handoffs', {
          method: 'POST',
          body: {
            offerId: chosen.id,
            offerVersion: chosen.version,
            clientKey,
            sourceTaskId: question ? null : draft.sourceTaskId,
            title: draft.title.trim(),
            summary: draft.summary.trim(),
            returnScope: draft.returnScope.trim(),
            budget: question ? 0 : Number(draft.budget),
            dueAt: question || !draft.dueAt ? null : draft.dueAt + ':00',
          },
        })
      } else {
        await api(path + '/handoffs/' + card.id + '/actions', {
          method: 'POST',
          body: { version: card.version, action, note: draft.note.trim() },
        })
      }
      onSuccess()
      toast(kind === 'send' ? '已送达接收团队' : heading + '已保存')
    } catch (e) {
      fail(e.status ? e.message : '未收到服务回执。请保持内容不变重试，或先刷新记录核对。')
    } finally {
      pending(false)
    }
  }
  return (
    <Dialog
      title={heading}
      onClose={() => {
        if (!busy) close()
      }}
      footer={
        <>
          <Btn disabled={busy} onClick={close}>
            取消
          </Btn>
          {preview && (
            <Btn disabled={busy} onClick={() => confirm(false)}>
              返回修改
            </Btn>
          )}
          <Btn variant="primary" disabled={busy || !valid} onClick={submit}>
            {busy ? '正在提交…' : label}
          </Btn>
        </>
      }
    >
      <div className="stack">
        {kind === 'publish' ? (
          <>
            {offer ? (
              <b>
                {teamName(offer.callerId)} · 服务 v{offer.version}
              </b>
            ) : (
              <Field label="授权团队">
                <select {...bind('callerId')}>
                  <option value="">请选择同一工作空间的团队</option>
                  {destinations.map((o) => (
                    <option key={o.id} value={o.id}>
                      {o.name}
                    </option>
                  ))}
                </select>
              </Field>
            )}
            {!offer && !destinations.length && <p>尚无可新增授权的团队。已有服务可在列表中重新发布。</p>}
            <Field label="服务用途与交付范围">
              <textarea
                {...bind('purpose')}
                disabled={status !== 'ACTIVE'}
                maxLength={500}
                rows={3}
                placeholder="说明接收的资料、提供的结果和使用限制"
              />
            </Field>
            <div className="notice">
              {status === 'REVOKED'
                ? '停止所有未结束的协作。保留已共享的记录，双方的独立任务不受影响。'
                : status === 'PAUSED'
                  ? '停止接收新请求，已送达的委托仍可处理。'
                  : '仅向所选团队开放咨询与委托。双方由团队负责人或管理员确认共享内容，不授予对方内部会话或任务权限。'}
            </div>
          </>
        ) : kind === 'reply' ? (
          <>
            <b style={rich}>{card.title}</b>
            <span style={rich}>回传范围 · {card.returnScope}</span>
            {action === 'ACCEPT' && (
              <div className="notice">受理后将创建本队独立任务，等待安排。约定上限 {card.budget} 点。</div>
            )}
            {action === 'CANCEL' && (
              <div className="notice">仅取消本次请求，已创建的独立任务由接收团队自行处理。</div>
            )}
            <Field label="与对方共享的说明" hint="仅发送此处填写的文字，不附带内部记录。">
              <textarea
                {...bind('note')}
                maxLength={4000}
                rows={4}
                data-focus
                placeholder={
                  action === 'RETURN' ? '填写约定结果、版本与验证结论' : '填写决定、原因或需要补充的资料'
                }
              />
            </Field>
          </>
        ) : preview ? (
          <>
            <b style={rich}>
              {teamName(team)} → {teamName(chosen.providerId)} · 服务 v{chosen.version}
            </b>
            <span style={rich}>目标 · {draft.title}</span>
            <span style={rich}>共享摘要 · {draft.summary}</span>
            <span style={rich}>允许回传与验收条件 · {draft.returnScope}</span>
            {!question && (
              <span>
                约定上限 {draft.budget} 点 · {stamp(draft.dueAt) || '未设期限'}
              </span>
            )}
            <div className="notice">
              对方仅收到预览内容、发送人和时间。双方在自己的团队中处理，不能继续转委托。
              {question ? '咨询不创建任务。' : '受理后才会建立对方的任务。'}
            </div>
          </>
        ) : (
          <>
            <Field label="接收团队">
              <select {...bind('offerId')}>
                {services.map((s) => (
                  <option key={s.id} value={s.id}>
                    {teamName(s.providerId)} · v{s.version}
                  </option>
                ))}
              </select>
            </Field>
            <span className="subtle" style={rich}>
              {chosen?.purpose}
            </span>
            {!question && (
              <Field label="来源任务" hint="仅用于本队跟踪，任务内容不会自动发送。">
                <select {...bind('sourceTaskId')}>
                  {!available.length && <option value="">暂无可委托的工作项</option>}
                  {available.map((q) => (
                    <option key={q.id} value={q.id}>
                      {q.title}
                    </option>
                  ))}
                </select>
              </Field>
            )}
            <Field label={question ? '咨询主题' : '独立交付目标'}>
              <input {...bind('title')} maxLength={200} />
            </Field>
            <Field label={question ? '将共享的问题' : '将共享的摘要'}>
              <textarea {...bind('summary')} maxLength={4000} rows={3} />
            </Field>
            <Field label="允许回传与验收条件">
              <textarea {...bind('returnScope')} maxLength={1000} rows={2} />
            </Field>
            {!question && (
              <>
                <Field label="分配预算（点）" hint="由发起方承担，作为双方约定上限，不自动扣费。">
                  <input type="number" {...bind('budget')} min="0" step="0.01" />
                </Field>
                <Field label="期限（北京时间，可选）">
                  <input type="datetime-local" {...bind('dueAt')} />
                </Field>
              </>
            )}
          </>
        )}
        {error && <p role="alert">{error}</p>}
      </div>
    </Dialog>
  )
}
