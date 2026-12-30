import React, { useEffect, useState } from 'react'
import { Copy, Users } from 'lucide-react'
import { ask, openModal, useApp } from '../store.js'
import { Btn, Dialog, Empty, Field, Status } from '../ui.jsx'
import { ErrorText, Meta } from '../resourceCommon.jsx'
import { api } from './api.js'
import { failure, modes } from './Workflow.js'

const slotLabel = (role) =>
  [
    role.displayName || (role.type === 'OWNER' ? '负责人' : '真人成员'),
    role.leader && 'Leader',
    role.responsibility,
  ]
    .filter(Boolean)
    .join(' · ')

function TemplateDialog({ room, close }) {
  const { t } = useApp()
  const base = '/projects/' + t.remoteId + '/team-templates'
  const [list, setList] = useState(null)
  const [source, setSource] = useState(null)
  const [selected, select] = useState(null)
  const [name, rename] = useState('')
  const [visibility, share] = useState('PRIVATE')
  const [bindings, bind] = useState({})
  const [busy, wait] = useState(false)
  const [error, fail] = useState('')
  const [created, done] = useState(null)
  useEffect(() => {
    const controller = new AbortController()
    const { signal } = controller
    api(base, { signal })
      .then(setList)
      .catch((e) => {
        if (!signal.aborted) fail(failure(e))
      })
    return () => controller.abort()
  }, [base])
  const run = async (fn) => {
    if (busy) return
    wait(true)
    fail('')
    try {
      await fn()
    } catch (e) {
      fail(failure(e))
    } finally {
      wait(false)
    }
  }
  const back = () => {
    setSource(null)
    select(null)
    bind({})
    fail('')
    share('PRIVATE')
  }
  const prepare = () =>
    run(async () => {
      const draft = await api('/teams/' + room.remoteId + '/copy-draft')
      setSource(draft)
      rename((room.name + ' · 分工模板').slice(0, 64))
    })
  const save = () =>
    run(async () => {
      const saved = await api('/team-templates', {
        method: 'POST',
        body: { sourceTeam: room.remoteId, name: name.trim(), visibility, expectedVersion: 0 },
      })
      setList([saved, ...list])
      back()
    })
  const create = () =>
    run(async () => {
      const team = await api(base + '/' + selected.id + '/teams', {
        method: 'POST',
        body: { version: selected.version, name: name.trim(), bindings },
      })
      done(team)
    })
  const draft = source || selected?.draft
  const slots = draft?.roles.filter((r) => r.type !== 'OWNER') || []
  const agents = slots.filter((r) => r.type === 'AGENT')
  const missingLeader = agents.length > 0 && !agents.some((r) => r.leader)
  const available = (role) =>
    (role.type === 'HUMAN'
      ? t.members.filter((m) => m.id !== 'me')
      : t.bots.filter((b) => !b.memberOnly && b.scope !== 'private' && b.status === '已启用')
    ).filter(
      (m) =>
        m.remoteId && (m.remoteId === bindings[role.key] || !Object.values(bindings).includes(m.remoteId)),
    )
  const confirm = () =>
    ask(
      '按模板创建团队？',
      '将为「' + name.trim() + '」绑定所选成员，原有私聊、设备授权和运行记录保持隔离。',
      create,
      '确认创建',
    )
  return (
    <Dialog
      title="团队分工模板"
      width={620}
      onClose={busy ? undefined : close}
      footer={
        created ? (
          <Btn variant="primary" onClick={() => window.location.reload()}>
            刷新团队列表
          </Btn>
        ) : draft ? (
          <>
            <Btn disabled={busy} onClick={back}>
              返回
            </Btn>
            <Btn
              variant="primary"
              disabled={
                busy || missingLeader || !name.trim() || (!!selected && slots.some((r) => !bindings[r.key]))
              }
              onClick={source ? save : confirm}
            >
              {source ? '保存模板' : '创建团队'}
            </Btn>
          </>
        ) : (
          <Btn disabled={busy} onClick={close}>
            关闭
          </Btn>
        )
      }
    >
      <div className="stack" inert={busy}>
        <p className="subtle">
          只保留岗位、职责和已发布的结构化规则。成员需重新绑定，私聊、任务、设备授权、环境和密钥均不复制。
        </p>
        {created ? (
          <p role="status">已创建团队「{created.name}」。刷新后可查看成员和协作版本。</p>
        ) : draft ? (
          <>
            <strong>{source ? room.name : selected.name}</strong>
            <Meta
              items={[
                ['协作方式', modes[draft.mode]],
                ['岗位', draft.roles.map(slotLabel).join('、')],
                ['阶段', draft.stages.map((s) => s.name).join(' → ') || '无固定阶段'],
                ['验收', draft.defaults.acceptanceMode === 'MANUAL' ? '人工验收' : '自主验收'],
              ]}
            />
            {missingLeader && (
              <div className="notice">
                <p role="alert">
                  团队版本中有 Bot 时必须指定一名 Leader。
                  {source
                    ? '请先在团队设置中指定 Leader，再保存模板。'
                    : '请由模板所有者补充 Leader 并重新保存模板。'}
                </p>
                {source && (
                  <Btn
                    size="sm"
                    onClick={() => {
                      close()
                      openModal('room', { id: room.id })
                    }}
                  >
                    打开团队设置
                  </Btn>
                )}
              </div>
            )}
            <Field label={source ? '模板名称' : '新团队名称'}>
              <input value={name} onChange={(e) => rename(e.target.value)} maxLength={64} />
            </Field>
            {source ? (
              <Field label="可见范围">
                <select value={visibility} onChange={(e) => share(e.target.value)}>
                  <option value="PRIVATE">仅自己</option>
                  <option value="PROJECT">工作空间成员</option>
                </select>
              </Field>
            ) : (
              <>
                <span className="subtle">你将担任负责人。请为其他岗位逐一选择成员。</span>
                {slots.map((r) => (
                  <Field key={r.key} label={slotLabel(r)}>
                    <select
                      value={bindings[r.key] || ''}
                      onChange={(e) => bind({ ...bindings, [r.key]: e.target.value })}
                    >
                      <option value="">
                        {r.type === 'HUMAN' ? '选择工作空间成员' : '选择已启用的工作空间 Bot'}
                      </option>
                      {available(r).map((m) => (
                        <option key={m.remoteId} value={m.remoteId}>
                          {m.name}
                        </option>
                      ))}
                    </select>
                  </Field>
                ))}
              </>
            )}
          </>
        ) : (
          list && (
            <>
              {room && (
                <div>
                  <Btn icon={Copy} onClick={prepare}>
                    将当前团队存为模板
                  </Btn>
                </div>
              )}
              {list.map((item) => (
                <div className="between wrap" key={item.id}>
                  <strong>
                    {item.name} · v{item.version}
                  </strong>
                  <Status value={item.visibility === 'PRIVATE' ? '仅自己' : '工作空间'} />
                  <Btn
                    size="sm"
                    onClick={() => {
                      select(item)
                      rename('')
                      fail('')
                    }}
                  >
                    使用模板
                  </Btn>
                </div>
              ))}
              {!list.length && <Empty title="暂无可用模板" icon={Users} />}
            </>
          )
        )}
        <ErrorText value={error} />
      </div>
    </Dialog>
  )
}

export function WorkflowTemplates({ room }) {
  const [open, show] = useState(false)
  return (
    <>
      <Btn icon={Users} onClick={() => show(true)}>
        团队模板
      </Btn>
      {open && <TemplateDialog room={room} close={() => show(false)} />}
    </>
  )
}
