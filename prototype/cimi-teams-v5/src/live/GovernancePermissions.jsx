import React, { useState } from 'react'
import { KeyRound } from 'lucide-react'
import { Btn, Dialog, Empty, Field, Search, Tabs } from '../ui'
import { useApp } from '../store'
import { api } from './api'
import { GovernanceScope, useReads, Reading, WriteDialog, Details, clock, matches } from './Governance'

const kinds = { REPOSITORY: '代码仓库', KNOWLEDGE_BASE: '知识库', CONNECTOR: '连接器' }
const resultNames = { SUCCESS: '成功', FAILED: '失败', DENIED: '拒绝' }
const actions = {
  'grant.resource': '新增授权',
  'grant.revokeResource': '撤销授权',
  'grant.narrow': '缩小授权范围',
  'budget.configure': '调整预算',
  'budget.blocked': '预算拦截',
  'quota.configure': '调整平台额度',
  'todo.decide': '处理审批',
}

function GrantEditor({ base, team, current, done, close }) {
  const [kind, setKind] = useState('REPOSITORY')
  const [resource, setResource] = useState('')
  const [operation, setOperation] = useState('read')
  const [approvalRequired, setApproval] = useState(true)
  const valid = !!resource.trim() && /^[a-z][a-z0-9_.:-]{0,63}$/.test(operation)
  async function save() {
    if (current) await api(base + '/resource-grants/' + current.id, { method: 'DELETE' })
    else
      await api(base + '/resource-grants', {
        method: 'POST',
        body: { kind, resource: resource.trim(), operation, approvalRequired },
      })
    done()
  }
  return (
    <WriteDialog
      title={current ? '撤销授权' : '新增授权'}
      submit={current ? '确认撤权' : '确认授权'}
      close={close}
      danger={!!current}
      disabled={!current && !valid}
      save={save}
    >
      {current ? (
        <>
          <Details
            values={{
              团队: team.name,
              资源: current.resource,
              操作: current.operation,
              授权编号: current.id,
            }}
          />
          <p>撤销后，依赖此授权的后续操作将被拦截。已执行的操作和已下载的文件无法收回。</p>
        </>
      ) : (
        <>
          <p>仅配置 {team.name} 在 Cimi Teams 中允许请求的操作。上游系统仍需单独授权。</p>
          <Field label="资源类型">
            <select value={kind} onChange={(e) => setKind(e.target.value)}>
              {Object.entries(kinds).map(([id, label]) => (
                <option key={id} value={id}>
                  {label}
                </option>
              ))}
            </select>
          </Field>
          <Field label="资源标识">
            <input
              data-focus
              value={resource}
              maxLength={128}
              placeholder="项目或资源编号"
              onChange={(e) => setResource(e.target.value)}
            />
          </Field>
          <Field label="操作" hint="以小写字母开头，可包含小写字母、数字及 _ . : -">
            <input maxLength={64} value={operation} onChange={(e) => setOperation(e.target.value)} />
          </Field>
          <label className="row">
            <input
              type="checkbox"
              checked={approvalRequired}
              onChange={(e) => setApproval(e.target.checked)}
            />
            使用前需审批
          </label>
          {!approvalRequired && (
            <p role="alert" className="adm-risk">
              团队中符合条件的执行成员将可直接使用该操作。
            </p>
          )}
        </>
      )}
    </WriteDialog>
  )
}

function Grants({ base, team }) {
  const state = useReads(base + '/resource-grants')
  const [q, search] = useState('')
  const [filter, choose] = useState('')
  const [form, edit] = useState()
  if (!state.data) return <Reading state={state} />
  const rows = state.data[0].filter(
    (g) =>
      (!filter || filter === String(g.approvalRequired)) &&
      matches(q, g.id, g.resource, g.operation, kinds[g.kind]),
  )
  return (
    <>
      <div className="adm-toolbar">
        <Search value={q} onChange={search} placeholder="搜索资源或操作" />
        <select aria-label="按审批方式筛选" value={filter} onChange={(e) => choose(e.target.value)}>
          <option value="">全部授权</option>
          <option value="true">使用前审批</option>
          <option value="false">直接使用</option>
        </select>
        <Btn icon={KeyRound} onClick={() => edit('new')}>
          新增授权
        </Btn>
      </div>
      <div>
        {rows.map((g) => (
          <div className="adm-line" key={g.id}>
            <div className="adm-info">
              <strong>{g.resource}</strong>
              <span className="subtle">
                {kinds[g.kind]} · {g.operation} · {g.approvalRequired ? '使用前审批' : '直接使用'}
              </span>
            </div>
            <Btn size="sm" onClick={() => edit(g)}>
              撤权
            </Btn>
          </div>
        ))}
        {!rows.length && <Empty title={q || filter ? '没有匹配的记录' : '还没有授权'} />}
      </div>
      {form && (
        <GrantEditor
          team={team}
          base={base}
          current={form === 'new' ? null : form}
          close={() => edit(null)}
          done={() => {
            edit(null)
            state.refresh()
          }}
        />
      )}
    </>
  )
}

function Audit({ team, platform }) {
  const [q, search] = useState('')
  const [actor, choose] = useState('')
  const [result, filter] = useState('')
  const [quota, showQuota] = useState(false)
  const [selected, inspect] = useState()
  const params = new URLSearchParams(quota ? { resourceType: 'QUOTA' } : { teamId: team.id })
  if (result) params.set('result', result)
  params.set('limit', '200')
  const state = useReads('/admin/audit-logs?' + params, '/teams/' + team.id + '/members')
  const members = new Map(
    (state.data?.[1] || []).filter((m) => m.userId).map((m) => [m.userId, m.displayName]),
  )
  const actorName = (x) =>
    x.actorName || members.get(x.actorId) || (x.actorType === 'SYSTEM' ? '系统' : x.actorId || x.actorType)
  const entries = state.data?.[0] || []
  const people = new Map(entries.filter((x) => x.actorId).map((x) => [x.actorId, actorName(x)]))
  const rows = entries.filter(
    (x) =>
      (!actor || x.actorId === actor) &&
      matches(
        q,
        x.id,
        actorName(x),
        x.actorId,
        x.action,
        actions[x.action],
        x.summary,
        x.resourceId,
        x.traceId,
        clock(x.createTime),
      ),
  )
  return (
    <>
      <div className="adm-toolbar">
        <Search placeholder="搜索操作或时间" value={q} onChange={search} />
        {platform && (
          <select
            aria-label="审计范围"
            value={quota ? 'quota' : 'team'}
            onChange={(e) => {
              showQuota(e.target.value === 'quota')
              choose('')
              search('')
            }}
          >
            <option value="team">当前团队</option>
            <option value="quota">平台额度</option>
          </select>
        )}
        <select aria-label="按操作者筛选" value={actor} onChange={(e) => choose(e.target.value)}>
          <option value="">全部身份</option>
          {[...people].map(([id, name]) => (
            <option key={id} value={id}>
              {name}
            </option>
          ))}
        </select>
        <select
          aria-label="按审计结果筛选"
          value={result}
          onChange={(e) => {
            filter(e.target.value)
            choose('')
          }}
        >
          <option value="">全部结果</option>
          {Object.entries(resultNames).map(([id, name]) => (
            <option key={id} value={id}>
              {name}
            </option>
          ))}
        </select>
      </div>
      {!state.data ? (
        <Reading state={state} />
      ) : (
        <div>
          {rows.map((x) => (
            <button key={x.id} className="adm-job" onClick={() => inspect(x)}>
              <div className="adm-info">
                <strong>{actions[x.action] || x.action}</strong>
                <span className="subtle">
                  {actorName(x)} · {x.resourceType} · {x.resourceId}
                </span>
              </div>
              <time>{clock(x.createTime)}</time>
              <span>{resultNames[x.result] || x.result}</span>
            </button>
          ))}
          {!rows.length && <Empty title="没有匹配的操作记录" />}
        </div>
      )}
      <small className="subtle">按执行结果读取最近 200 条审计记录。选择一条记录核对详情。</small>
      {selected && (
        <Dialog title="审计详情" onClose={() => inspect(null)}>
          <Details
            values={{
              时间: clock(selected.createTime),
              操作: selected.action,
              结果: resultNames[selected.result],
              操作人: actorName(selected),
              身份编号: selected.actorId,
              资源类型: selected.resourceType,
              资源编号: selected.resourceId,
              变更摘要: selected.summary,
              来源: selected.source,
              追踪编号: selected.traceId,
              审计编号: selected.id,
            }}
          />
        </Dialog>
      )}
    </>
  )
}

function Permissions({ owner, auditor, me, ...scope }) {
  const { id } = useApp()
  const [tab, select] = useState(auditor && id === 'audit' ? '操作记录' : '资源授权')
  return (
    <>
      <Tabs
        items={['资源授权', ...(auditor ? ['操作记录'] : []), '隐私规则']}
        value={tab}
        onChange={select}
      />
      {tab === '资源授权' ? (
        owner ? (
          <Grants {...scope} />
        ) : (
          <Empty title="仅团队所有者可管理资源授权" />
        )
      ) : tab === '操作记录' && auditor ? (
        <Audit {...scope} />
      ) : (
        <Details
          values={{
            当前身份: me.displayName,
            团队: scope.team.name,
            资源授权: owner ? '可管理本团队资源授权' : '仅团队所有者可管理',
            操作记录: auditor ? '可查询审计记录' : '仅平台管理员和审计员可查看',
            私有对话: '仅限获准参与者',
            用量: '团队成员可查用量，仅团队所有者可调整团队与任务预算',
          }}
        />
      )}
    </>
  )
}

export function GovernancePermissions() {
  return <GovernanceScope>{(scope) => <Permissions {...scope} />}</GovernanceScope>
}
