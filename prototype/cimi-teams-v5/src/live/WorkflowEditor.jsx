import React, { useState } from 'react'
import { AlignLeft, Plus, Trash2 } from 'lucide-react'
import { Btn, Dialog, Field, IconBtn, Status, Tabs } from '../ui.jsx'
import { ErrorText, Fold, Meta, Pick, Text } from '../resourceCommon.jsx'
import { kinds, policyBriefs } from '../resourceData.js'
import { ask, toast } from '../store.js'
import { api } from './api.js'
import { actions, candidate, failure, modes, revisionQuery, roles, stage, versionPath } from './Workflow.js'

const options = (map) => Object.entries(map).map(([id, name]) => ({ id, name }))
const toggled = (list, id) => (list.includes(id) ? list.filter((x) => x !== id) : [...list, id])
function Choices({ items, selected, set }) {
  const ids = [...new Set([...Object.keys(items), ...selected])]
  return (
    <div className="row wrap">
      {ids.map((id) => (
        <label className="row" key={id}>
          <input
            type="checkbox"
            checked={selected.includes(id)}
            onChange={() => set(toggled(selected, id))}
          />
          {items[id] || '已失效成员 ' + id}
        </label>
      ))}
    </div>
  )
}

function Stages({ stages, set }) {
  return (
    <div className="stack">
      {stages.map((s, i) => {
        const patch = (fields) => set(stages.map((old, n) => (n === i ? { ...old, ...fields } : old)))
        return (
          <div className="rs-preview stack" key={i}>
            <div className="row">
              <div className="grow">
                <Text d={s} patch={patch} k="name" label={'阶段 ' + (i + 1)} maxLength={64} />
              </div>
              <IconBtn
                icon={Trash2}
                label={'移除阶段 ' + (i + 1)}
                onClick={() => set(stages.filter((_, n) => n !== i))}
              />
            </div>
            <div className="row wrap">
              <label className="row">
                <input
                  type="checkbox"
                  checked={!!s.approvalRequired}
                  onChange={(e) => patch({ approvalRequired: e.target.checked })}
                />
                需要负责人批准
              </label>
              <label className="row">
                <input
                  type="checkbox"
                  checked={!!s.allChildrenCompleted}
                  onChange={(e) => patch({ allChildrenCompleted: e.target.checked })}
                />
                等待全部子任务完成
              </label>
            </div>
            <Text
              d={s}
              patch={({ exitHook }) => patch({ exitHook: exitHook || null })}
              k="exitHook"
              label="附加退出条件（CEL，可选）"
              placeholder="approved && openChildren == 0"
            />
          </div>
        )
      })}
      <div>
        <Btn size="sm" icon={Plus} onClick={() => set([...stages, stage()])}>
          添加阶段
        </Btn>
      </div>
    </div>
  )
}

function Edit({ d, patch, room, agents, error }) {
  const [source, setSource] = useState('')
  const fields = { d, patch }
  const defaults = d.taskDefaults || { acceptanceMode: 'MANUAL', completionCriteria: '' }
  const table = d.roundtable || { participants: [], rounds: 1 }
  const configure = (kind, text = policyBriefs[kinds.indexOf(kind)]) =>
    patch(candidate(kind, text, room.leader))
  const generate = () => {
    const text = source.trim()
    if (!text) return error('请先描述协作规则。')
    configure(
      /圆桌|辩论/.test(text)
        ? '专家圆桌'
        : /→|->|阶段|交接/.test(text)
          ? '自动选择'
          : /负责人|协调|leader/i.test(text)
            ? 'Leader 协调'
            : /群体|自治|swarm/i.test(text)
              ? 'Swarm 自主协作'
              : /认领|成员自主/.test(text)
                ? '成员自主分工'
                : '自动选择',
      text,
    )
  }
  return (
    <>
      <Fold title="用自然语言生成规则">
        <textarea
          aria-label="描述协作规则"
          placeholder="需求澄清 → 开发与测试 → 人工复核"
          value={source}
          onChange={(e) => setSource(e.target.value)}
        />
        <div className="row wrap">
          <Btn icon={AlignLeft} onClick={generate}>
            生成候选
          </Btn>
          <span className="subtle">按关键词和箭头提取阶段，会替换规则与分工，请核对后发布。</span>
        </div>
      </Fold>
      <div className="grid2">
        <Text {...fields} k="name" label="策略名称" maxLength={64} />
        <Field label="套用分工模板">
          <select value="" onChange={(e) => configure(e.target.value)}>
            <option value="" disabled>
              选择后替换规则与分工
            </option>
            {kinds.map((kind) => (
              <option key={kind}>{kind}</option>
            ))}
          </select>
        </Field>
      </div>
      <Text {...fields} k="instructions" label="协作规则与成员职责" lines={3} />
      <div className="grid2">
        <Pick
          d={d}
          k="mode"
          label="组织方式"
          items={options(modes)}
          patch={({ mode }) =>
            patch({
              mode,
              stages: mode === 'STAGED' ? [stage('执行'), stage('复核')] : [],
              roundtable: mode === 'ROUNDTABLE' ? table : null,
            })
          }
        />
        <Pick
          d={defaults}
          patch={(x) => patch({ taskDefaults: { ...defaults, ...x } })}
          k="acceptanceMode"
          label="默认验收"
          items={options({ MANUAL: '人工验收', SELF: '自主验收' })}
        />
      </div>
      {d.mode === 'STAGED' && <Stages stages={d.stages || []} set={(stages) => patch({ stages })} />}
      {d.mode === 'ROUNDTABLE' && (
        <>
          <strong>按发言顺序选择至少两位 Bot</strong>
          <Choices
            selected={table.participants || []}
            set={(participants) => patch({ roundtable: { ...table, participants } })}
            items={agents}
          />
          <span className="subtle">
            {table.participants?.map((id) => agents[id] || '成员失效').join(' → ') || '尚未选择参与者'}
          </span>
          <Text
            d={table}
            patch={({ rounds }) => patch({ roundtable: { ...table, rounds: Number(rounds) } })}
            k="rounds"
            label="讨论轮数"
            type="number"
            min="1"
          />
        </>
      )}
      <Text
        d={defaults}
        patch={(x) => patch({ taskDefaults: { ...defaults, ...x } })}
        k="completionCriteria"
        label="默认完成条件"
        hint="建任务时明确指定的验收方式和条件优先。"
      />
      <Fold title="分工与任务权限">
        <p className="subtle">
          没有改动的操作沿用原权限。取消全部勾选将禁止该操作。此处不会授予资料、设备或工具权限。
        </p>
        {Object.entries(actions).map(([key, label]) => (
          <div key={key} className="stack">
            <strong>
              {label}
              {!d.autonomyPolicy?.[key] && ' · 沿用现有权限'}
            </strong>
            <Choices
              items={roles}
              selected={d.autonomyPolicy?.[key] || []}
              set={(value) => patch({ autonomyPolicy: { ...d.autonomyPolicy, [key]: value } })}
            />
          </div>
        ))}
      </Fold>
      {(Object.keys(agents).length > 0 || !!d.reviewers?.length) && (
        <Fold title="参与复核的 Bot">
          <Choices items={agents} selected={d.reviewers || []} set={(reviewers) => patch({ reviewers })} />
        </Fold>
      )}
    </>
  )
}

export function WorkflowSummary({ input, agents }) {
  const names = (ids) => ids?.map((id) => agents[id] || id).join(' → ')
  return (
    <>
      <strong>{modes[input.mode]}</strong>
      <p style={{ whiteSpace: 'pre-wrap', overflowWrap: 'anywhere' }}>
        {input.instructions || '未设置额外说明'}
      </p>
      {!!input.stages?.length && (
        <ol className="rs-trace">
          {input.stages.map((s, i) => (
            <li key={i}>
              <span>{i + 1}</span>
              <div>
                {s.name}
                <p>
                  {[s.approvalRequired && '需批准', s.allChildrenCompleted && '等待子任务', s.exitHook]
                    .filter(Boolean)
                    .join(' · ') || '无附加门禁'}
                </p>
              </div>
            </li>
          ))}
        </ol>
      )}
      <Meta
        items={[
          ...(input.roundtable
            ? [['圆桌', names(input.roundtable.participants) + ' · ' + input.roundtable.rounds + ' 轮']]
            : []),
          ...(input.reviewers?.length ? [['复核', names(input.reviewers)]] : []),
          ...(input.taskDefaults
            ? [
                ['默认验收', input.taskDefaults.acceptanceMode === 'MANUAL' ? '人工验收' : '自主验收'],
                ['完成条件', input.taskDefaults.completionCriteria || '由任务指定'],
              ]
            : []),
          ...Object.entries(actions)
            .filter(([key]) => input.autonomyPolicy?.[key])
            .map(([key, label]) => [
              label,
              input.autonomyPolicy[key].map((id) => roles[id]).join('、') || '禁止',
            ]),
        ]}
      />
    </>
  )
}

export function WorkflowEditor({ room, data, initial, close, reload }) {
  const [input, set] = useState(initial.input)
  const [revision, setRevision] = useState(initial.revision)
  const [policy, show] = useState(null)
  const [error, fail] = useState('')
  const [busy, wait] = useState(false)
  const dismiss = revision !== initial.revision ? reload : close
  const path = versionPath(room.remoteId)
  const number = input.expectedVersion + 1
  const patch = (fields) => {
    set((old) => ({ ...old, ...fields }))
    fail('')
  }
  const request = async (fn) => {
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
  const preview = () =>
    request(async () => {
      if (!input.name?.trim() || !input.instructions?.trim()) throw Error('请补全策略名称和协作规则。')
      if (
        input.mode === 'ROUNDTABLE' &&
        (!Number.isInteger(input.roundtable?.rounds) || input.roundtable.rounds < 1)
      )
        throw Error('讨论轮数必须为正整数。')
      show(await api(path + '/preview', { method: 'POST', body: input }))
    })
  const save = (publish) =>
    request(async () => {
      const saved = await api(path + '/draft' + revisionQuery(revision), { method: 'PUT', body: input })
      setRevision(saved.revision)
      if (publish) {
        const result = await api(path + '/draft/publish' + revisionQuery(saved.revision), { method: 'POST' })
        toast('已发布 v' + result.versionNo + ' · 已有任务继续使用原版本')
      } else toast('已保存团队策略草稿')
      reload()
    })
  const confirm = () =>
    ask(
      '发布 v' + number + '？',
      room.name + ' 的新任务将使用此版本，已有任务与会话保留原有规则。',
      () => save(true),
      '确认发布',
    )
  return (
    <Dialog
      title={revision ? '编辑策略草稿' : '新建协作策略'}
      width={650}
      onClose={busy ? undefined : dismiss}
      footer={
        <>
          <Btn variant="ghost" disabled={busy} onClick={dismiss}>
            取消
          </Btn>
          <Btn disabled={busy} onClick={() => save(false)}>
            保存草稿
          </Btn>
          <Btn variant="primary" disabled={busy} onClick={policy ? confirm : preview}>
            {policy ? '发布 v' + number : '预览与校验'}
          </Btn>
        </>
      }
    >
      <div className="stack" aria-busy={busy}>
        <Tabs
          items={['编辑', '预览']}
          value={policy ? '预览' : '编辑'}
          onChange={(tab) => {
            if (!busy) tab === '编辑' ? show(null) : preview()
          }}
        />
        {input.expectedVersion !== data.expected && (
          <p className="notice">
            当前已发布 v{data.expected}，此草稿基于 v{input.expectedVersion}。请核对新版本后重新起草。
          </p>
        )}
        {policy ? (
          <>
            <div className="row">
              <Status value="校验通过" />
              <strong>{input.name}</strong>
            </div>
            <WorkflowSummary
              input={{ ...input, autonomyPolicy: policy.autonomy, taskDefaults: policy.defaults }}
              agents={data.agents}
            />
          </>
        ) : (
          <div className="stack" inert={busy}>
            <Edit d={input} patch={patch} room={room} agents={data.agents} error={fail} />
          </div>
        )}
        <ErrorText value={error} />
      </div>
    </Dialog>
  )
}
