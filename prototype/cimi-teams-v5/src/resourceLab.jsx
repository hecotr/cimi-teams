import React, { useState } from 'react'
import {
  Activity,
  AlignLeft,
  Archive,
  ArrowRight,
  ArrowUpRight,
  BookOpen,
  Check,
  CheckCircle2,
  ChevronRight,
  CircleDot,
  Copy,
  FileCheck2,
  FlaskConical,
  FolderKanban,
  GitBranch,
  GitCompareArrows,
  History,
  Layers3,
  MessagesSquare,
  Network,
  PanelTop,
  PenLine,
  Play,
  Plus,
  RotateCcw,
  Send,
  ShieldCheck,
  Split,
  Users,
  Workflow,
  XCircle,
} from 'lucide-react'
import { useApp, commit, uid, now, go, ask, toast, person, openModal, canSeeTask } from './store.js'
import { Btn, Status, Page, Tabs, Dialog, Empty, Search, Field } from './ui.jsx'
import { ImprovementTrials } from './trials'
import { live, seeded } from './live/api'
import { EvaluationLab } from './live/EvaluationLab'
import { AdminNav } from './admin.jsx'
import { kinds, policyBriefs, bump, revision, newProposal } from './resourceData.js'
import {
  Text,
  Pick,
  Fold,
  Owner,
  ErrorText,
  Meta,
  Back,
  useDraft,
  useGuard,
  searchable,
  validNumber,
} from './resourceCommon.jsx'

const policyIcons = [
  CircleDot,
  MessagesSquare,
  Users,
  Network,
  Split,
  Workflow,
  ShieldCheck,
  GitBranch,
  Layers3,
]
const snapshot = (x) => {
  const { history, draft, ...record } = x
  return record
}
const allTargets = (t) =>
  [
    ...t.bots,
    ...t.rooms,
    ...t.policies,
    ...t.assets.filter((x) => ['技能', '指令', '知识'].includes(x.type)),
  ].filter((x) => ['已启用', '已发布'].includes(x.status))
const targetName = (x) => x?.name || x?.title || '对象不可用'
const contentKey = (x) =>
  typeof x?.content === 'string' ? 'content' : typeof x?.rule === 'string' ? 'rule' : 'instructions'
const bodyOf = (x) => x?.[contentKey(x)] || x?.job || ''
const readable = (t, p) => !p.taskId || canSeeTask(t.tasks.find((q) => q.id === p.taskId))
const active = (t, id) => allTargets(t).find((x) => x.id === id)
const jobs = (t, p) => t.rooms.filter((r) => r.strategy === p.name).map((r) => r.name)
const hookTypes = ['执行前检查', '阶段门禁', '提交后验证', '完成后沉淀']
const cleanPolicy = (x) => ({
  ...snapshot(x),
  name: x.name.trim(),
  rule: x.rule.trim(),
  budget: +x.budget,
  maxRounds: +x.maxRounds,
})
const gateCheck = (s) => /(绕过|忽略|跳过|关闭).{0,6}(门禁|权限|审批|验证|审核)|无限循环|自动扩大授权/.test(s)

function PolicyEditor({ item, close }) {
  const { t, admin, viewer } = useApp()
  const { manage } = useGuard(t, admin, viewer)
  const [d, patch] = useDraft(item.draft || item)
  const [source, setSource] = useState(''),
    [error, err] = useState(''),
    [step, show] = useState('编辑')
  const [version, select] = useState(''),
    [note, info] = useState('')
  const current = t.policies.find((p) => p.id === item.id)
  const existing = current?.status === '已发布'
  const old = item.history?.find((h) => h.version === version) || item
  const previewVersion = existing ? bump(current.version) : '1.0'
  const validate = () => {
    if (!d.name.trim() || !d.rule.trim() || !d.stages.trim() || !d.roles?.trim())
      return '请补全策略名称、协作规则、分工和执行阶段。'
    if (t.policies.some((p) => p.name === d.name.trim() && p.id !== d.id))
      return '策略名称已存在，请换一个名称。'
    if (!validNumber(d.maxRounds, 1, t.maxSteps || 20) || !validNumber(d.budget, 1, t.budget))
      return '轮数或预算超出工作空间范围，请检查执行限制。'
    if (gateCheck(d.rule + d.roles + d.stages)) return '规则与强制权限或验证要求冲突，请移除绕过门禁的描述。'
    return ''
  }
  const generate = () => {
    if (!source.trim()) return err('请先描述希望团队怎样协作。')
    const name = /圆桌|辩论/.test(source)
      ? kinds[2]
      : /负责人|协调|leader/i.test(source)
        ? kinds[3]
        : /群体|自治|swarm/i.test(source)
          ? kinds[4]
          : /认领|成员自主/.test(source)
            ? kinds[1]
            : kinds[0]
    const base = t.policies.find((p) => p.name === name) || d
    const rounds = source.match(/(\d+)\s*轮/),
      money = source.match(/(\d+)\s*点/)
    patch({
      kind: name,
      stages: base.stages,
      rule: source.trim(),
      roles: base.roles,
      hook: hookTypes.find((k) => source.includes(k)) || base.hook,
      blocking: !source.includes('非阻塞'),
      response: /静默|邀请/.test(source) ? '静默' : /主动/.test(source) ? '主动' : '保守',
      maxRounds: rounds?.[1] || base.maxRounds,
      budget: money?.[1] || base.budget,
      name: d.name || name + ' · 自定义',
    })
    err('')
    info('已提取「' + name + '」规则，保存前请核对分工与限制。')
  }
  const save = (publish) => {
    const fail = validate()
    err(fail)
    if (!manage || fail) return
    const value = { ...cleanPolicy(d), id: current?.id || uid(), updated: now() }
    const apply = () => {
      commit(
        (t) => {
          const index = t.policies.findIndex((p) => p.id === value.id)
          if (index === -1)
            t.policies.unshift({
              ...value,
              status: publish ? '已发布' : '草稿',
              version: publish ? '1.0' : '0.1',
              history: [],
            })
          else if (!publish && existing) t.policies[index].draft = value
          else
            t.policies[index] = {
              ...value,
              status: publish ? '已发布' : '草稿',
              version: publish ? previewVersion : '0.1',
              history: existing ? [snapshot(current), ...current.history] : [],
            }
        },
        (publish ? '发布协作策略' : '保存策略草稿') + ' · ' + value.name,
      )
      close()
      toast(publish ? '新工作将使用 v' + previewVersion : '已保存策略草稿')
    }
    if (publish)
      ask(
        '发布 v' + previewVersion + '？',
        '影响后续引用此策略的新任务。已有任务继续使用原版，成员权限和工作空间预算保持不变。',
        apply,
        '确认发布',
      )
    else apply()
  }
  const tab = (x) => {
    if (x === '预览' && manage) {
      const fail = validate()
      if (fail) {
        err(fail)
        return
      }
    }
    show(x)
    err('')
  }
  const fields = { d, patch }
  return (
    <Dialog
      title={existing ? item.name : '新建协作策略'}
      onClose={close}
      width={650}
      footer={
        manage ? (
          <>
            <Btn variant="ghost" onClick={close}>
              取消
            </Btn>
            {step === '版本' ? (
              <Btn
                icon={History}
                disabled={old === item}
                onClick={() => {
                  patch(snapshot(old))
                  show('编辑')
                  info('已将历史规则载入草稿。发布后用于新工作。')
                }}
              >
                载入历史版本
              </Btn>
            ) : (
              <>
                <Btn onClick={() => save(false)}>保存草稿</Btn>
                <Btn variant="primary" onClick={() => (step === '预览' ? save(true) : tab('预览'))}>
                  {step === '预览' ? '发布 v' + previewVersion : '预览与校验'}
                </Btn>
              </>
            )}
          </>
        ) : (
          <Btn onClick={close}>关闭</Btn>
        )
      }
    >
      <div className="stack">
        <Tabs
          items={[...(manage ? ['编辑'] : []), '预览', ...(existing ? ['版本'] : [])]}
          value={manage ? step : step === '版本' ? '版本' : '预览'}
          onChange={tab}
        />
        {manage && step === '编辑' ? (
          <>
            <Fold title="用自然语言生成规则" open={item.id ? undefined : true}>
              <textarea
                aria-label="描述协作规则"
                placeholder="由三位专家并行分析，再交给另一位成员独立复核。最多 3 轮，预算 80 点。"
                value={source}
                onChange={(e) => setSource(e.target.value)}
              />
              <div className="row">
                <Btn icon={AlignLeft} onClick={generate}>
                  生成候选
                </Btn>
                <span className="subtle">模拟提取，不会直接发布</span>
              </div>
            </Fold>
            {note && <p className="notice">{note}</p>}
            <div className="grid2">
              <Text
                {...fields}
                k="name"
                label="策略名称"
                readOnly={existing}
                maxLength={40}
                placeholder="命名这套协作方式"
              />
              <Pick
                {...fields}
                k="kind"
                label="组织方式"
                items={kinds}
                patch={({ kind }) => {
                  const base = t.policies.find((x) => x.name === kind)
                  patch({
                    kind,
                    rule: base.rule,
                    stages: base.stages,
                    roles: base.roles,
                    response: base.response,
                    hook: base.hook,
                  })
                }}
              />
            </div>
            <Text {...fields} k="rule" label="协作规则" lines={3} />
            <Text {...fields} k="roles" label="成员职责" />
            <Text {...fields} k="stages" label="阶段与交接条件" hint="用箭头或换行分隔各阶段。" />
            <div className="grid2">
              <Pick {...fields} k="response" label="发言规则" items={['静默', '保守', '主动']} />
              <Pick {...fields} k="hook" label="检查时机" items={hookTypes} />
              <Text
                {...fields}
                k="maxRounds"
                label={'最多轮数 · 上限 ' + (t.maxSteps || 20)}
                type="number"
                min="1"
                max={t.maxSteps || 20}
              />
              <Text {...fields} k="budget" label="预算（点）" type="number" min="1" max={t.budget} />
            </div>
            <label className="row">
              <input
                type="checkbox"
                checked={d.blocking}
                onChange={(e) => patch({ blocking: e.target.checked })}
              />
              检查失败时暂停后续步骤，等待人工决定
            </label>
          </>
        ) : step === '版本' ? (
          <>
            <Field label="对比版本">
              <select value={version} onChange={(e) => select(e.target.value)}>
                <option value="">当前 v{item.version}</option>
                {item.history.map((h) => (
                  <option key={h.version} value={h.version}>
                    v{h.version} · {h.updated || '内置策略'}
                  </option>
                ))}
              </select>
            </Field>
            <div className="grid2">
              {[item, old].map((x, i) => (
                <div className="rs-preview stack" key={i}>
                  <strong>
                    {i ? '对照' : '当前'} v{x.version}
                  </strong>
                  <p>{x.rule}</p>
                  <p>{x.roles}</p>
                  <p>{x.stages}</p>
                  <span className="subtle">
                    {x.hook} · {x.blocking ? '阻塞' : '非阻塞'} · {x.response}发言 · {x.maxRounds} 轮 ·{' '}
                    {x.budget} 点
                  </span>
                </div>
              ))}
            </div>
          </>
        ) : (
          <>
            <div className="row">
              <Status value={manage ? '校验通过' : item.status} />
              <strong>{d.name}</strong>
            </div>
            <p>{d.rule}</p>
            <ol className="rs-trace">
              {d.stages
                .split(/→|->|\n/)
                .filter((x) => x.trim())
                .map((s, i) => (
                  <li key={i}>
                    <span>{i + 1}</span>
                    <div>{s}</div>
                  </li>
                ))}
            </ol>
            <Meta
              items={[
                ['分工', d.roles],
                ['发言', d.response],
                ['门禁', d.hook + ' · ' + (d.blocking ? '未通过时暂停' : '未通过时提示')],
                ['上限', d.maxRounds + ' 轮 · ' + d.budget + ' 点'],
                ['关联小队', jobs(t, d).join('、') || '暂无'],
              ]}
            />
            {existing && (
              <div>
                <Btn icon={FlaskConical} variant="link" onClick={() => go('eval', item.id)}>
                  试运行已发布版本
                </Btn>
              </div>
            )}
          </>
        )}
        <ErrorText value={error} />
      </div>
    </Dialog>
  )
}

export function Policies() {
  const { t, id, admin, viewer } = useApp(),
    { manage } = useGuard(t, admin, viewer)
  const [q, search] = useState(''),
    [item, edit] = useState(t.policies.find((p) => p.id === id || p.name === id))
  const [tab, select] = useState('全部')
  const rows = searchable(
    t.policies.filter(
      (p) =>
        (manage || p.status === '已发布') &&
        (tab === '全部' || p.status === tab || (tab === '草稿' && p.draft)),
    ),
    q,
    'name',
    'rule',
    'kind',
  )
  const copy = (p) => edit({ ...snapshot(p), id: '', name: p.name + ' · 副本', history: [] })
  return (
    <Page
      title="协作策略"
      actions={
        manage && (
          <Btn
            variant="primary"
            icon={Plus}
            onClick={() => edit({ ...snapshot(t.policies[1]), id: '', name: '', history: [] })}
          >
            新建策略
          </Btn>
        )
      }
    >
      <AdminNav />
      <div className="between wrap rs-tools">
        <Tabs items={manage ? ['全部', '已发布', '草稿'] : ['全部']} value={tab} onChange={select} />
        <Search value={q} onChange={search} placeholder="搜索策略或规则" />
      </div>
      <div className="rs-list">
        {rows.map((p) => {
          const Icon = policyIcons[kinds.indexOf(p.kind)] || Workflow
          return (
            <div className="rs-policy" key={p.id}>
              <button className="rs-title row grow" onClick={() => edit(p)}>
                <span className="rs-sigil">
                  <Icon size={19} />
                </span>
                <span className="grow">
                  <span className="row">
                    <strong className="truncate">{p.name}</strong>
                    <span className="subtle">v{p.version}</span>
                  </span>
                  <span className="subtle truncate">{p.rule}</span>
                </span>
              </button>
              <span className="rs-policy-meta subtle">
                {p.response}发言 · {p.maxRounds} 轮
              </span>
              <Status value={p.draft && manage ? '有草稿' : p.status} />
              <div className="row">
                {manage && (
                  <Btn
                    icon={Copy}
                    size="sm"
                    variant="ghost"
                    aria-label={'复制' + p.name}
                    onClick={() => copy(p)}
                  >
                    复制
                  </Btn>
                )}
                <Btn size="sm" onClick={() => edit(p)}>
                  {manage ? '编辑' : '查看'}
                </Btn>
              </div>
            </div>
          )
        })}
        {!rows.length && <Empty title="没有匹配的协作策略" icon={Workflow} />}
      </div>
      {item && (manage || item.status === '已发布') && (
        <PolicyEditor
          item={manage ? item : { ...item, draft: null }}
          close={() => {
            edit(null)
            if (id) go('policies')
          }}
        />
      )}
    </Page>
  )
}

function ProposalForm({ item, task, close }) {
  const { t, user } = useApp()
  const options = allTargets(t)
  const target = active(t, 'verify01') || options[0]
  const pick = (x) => ({
    target: x.id,
    before: bodyOf(x),
    after: '',
    base: x.version,
    version: bump(x.version),
  })
  const tasks = t.tasks.filter((q) => canSeeTask(q) && !q.secret)
  const [d, patch] = useDraft(
    item || {
      ...pick(target),
      title: '',
      problem: '',
      benefit: '',
      risk: '',
      test: '',
      taskId: task?.id || tasks[0]?.id || '',
    },
  )
  const [error, err] = useState('')
  const save = () => {
    if (
      !d.title.trim() ||
      !d.problem.trim() ||
      !d.after.trim() ||
      !d.test.trim() ||
      !d.risk.trim() ||
      !d.benefit.trim() ||
      !d.taskId
    )
      return err('请填写全部字段并关联一项可查看的非机密任务。')
    if (gateCheck(d.after)) return err('候选内容与工作空间门禁冲突，请移除越权指令。')
    if (d.after === d.before) return err('候选内容与当前版本相同。')
    const dest = active(t, d.target)
    if (!dest || dest.version !== d.base) return err('目标已停用或版本已变化，请重新选择目标。')
    const next = {
      ...d,
      id: d.id || uid(),
      actor: user.id,
      time: now(),
      state: '待评测',
      evaluationId: '',
      approvedBy: '',
    }
    commit((t) => {
      if (item) Object.assign(item, next)
      else t.proposals.unshift(next)
    }, '创建改进提案 · ' + next.title)
    close()
    go('evolution', next.id)
  }
  const fields = { d, patch }
  return (
    <Dialog
      title={item ? '修订提案' : '提出改进'}
      onClose={close}
      width={620}
      footer={
        <>
          <Btn onClick={close}>取消</Btn>
          <Btn variant="primary" onClick={save}>
            保存并准备评测
          </Btn>
        </>
      }
    >
      <div className="stack">
        <Text {...fields} k="title" label="标题" maxLength={60} placeholder="补全反馈分类的原始出处" />
        <div className="grid2">
          <Pick
            {...fields}
            k="target"
            label="改进对象"
            items={options}
            patch={({ target }) => patch(pick(active(t, target)))}
          />
          <Pick {...fields} k="taskId" label="来源任务" items={tasks} />
        </div>
        <Text {...fields} k="problem" label="反复出现的问题" placeholder="描述返工原因和证据" />
        <p className="notice">
          当前 v{d.base} · {d.before}
        </p>
        <Text {...fields} k="after" label={'候选规则 v' + d.version} lines={3} />
        <Text {...fields} k="test" label="评测案例" placeholder="用什么输入检查这项改动？" />
        <div className="grid2">
          <Text {...fields} k="benefit" label="预期收益" />
          <Text {...fields} k="risk" label="风险与限制" />
        </div>
        <ErrorText value={error} />
      </div>
    </Dialog>
  )
}

function Proposals() {
  const { t, id, user, admin, viewer } = useApp(),
    { manage, write } = useGuard(t, admin, viewer)
  const rows = t.proposals.filter((p) => readable(t, p))
  const p = rows.find((x) => x.id === id || x.taskId === id)
  const task = t.tasks.find((x) => x.id === id && !x.secret && canSeeTask(x))
  const [editor, edit] = useState(task && !p ? {} : null)
  const evidence = p && t.evaluations.find((e) => e.id === p.evaluationId)
  const target = p && active(t, p.target)
  const outdated = !!p && (!target || target.version !== (p.state === '已发布' ? p.version : p.base))
  const canEdit =
    p &&
    write &&
    (manage || user.id === p.actor) &&
    ['待评测', '需修订', '待审批', '已拒绝'].includes(p.state)
  const change = (state, action, description) => {
    if (!manage) return
    ask(
      action + '？',
      description,
      () => {
        if (state !== '已拒绝' && (!target || outdated || !evidence?.pass))
          return toast('请核对目标版本和评测结果。')
        if ((state === '已发布' || state === '灰度中') && !p.approvedBy) return toast('需要批准候选版本。')
        commit(
          () => {
            if (state === '已批准') {
              p.approvedBy = user.id
              p.approvedAt = now()
            }
            if (state === '已发布' || state === '已回滚') {
              const revert = state === '已回滚'
              const key = contentKey(target)
              if (!revert) {
                p.baseText = target[key] ?? ''
                p.publishedAt = now()
              }
              const nextText = revert ? p.baseText : p.after
              if (target.kind || target.type) {
                const old = snapshot(target)
                target.history = [old, ...(target.history || [])]
              }
              target[key] = nextText
              target.version = revert ? p.base : p.version
              target.updated = now()
            }
            p.state = state
            p.time = now()
          },
          action + ' · ' + p.title,
        )
      },
      action,
      state === '已拒绝' || state === '已回滚',
    )
  }
  return (
    <Page
      title="持续进化"
      actions={
        <>
          {p && <Back onClick={() => go('evolution')}>全部提案</Back>}
          {!p && write && (
            <Btn
              icon={Plus}
              variant="primary"
              disabled={!t.tasks.some((q) => !q.secret && canSeeTask(q))}
              title="需关联至少一项非机密任务"
              onClick={() => edit({})}
            >
              提出改进
            </Btn>
          )}
        </>
      }
    >
      <AdminNav />
      {!p && <ImprovementTrials />}
      {!p ? (
        <div className="rs-list">
          {rows.map((row) => (
            <button className="rs-row rs-proposal" key={row.id} onClick={() => go('evolution', row.id)}>
              <span className="row rs-title">
                <span className="rs-sigil">
                  <GitCompareArrows size={19} />
                </span>
                <span className="grow">
                  <strong className="truncate">{row.title}</strong>
                  <span className="truncate subtle">
                    {targetName(active(t, row.target))} · v{row.base} → v{row.version}
                  </span>
                </span>
              </span>
              <span className="rs-last subtle">{row.time}</span>
              <Status value={row.state} />
              <ChevronRight className="muted" size={16} />
            </button>
          ))}
          {!rows.length && (
            <Empty
              icon={GitCompareArrows}
              title="暂无改进提案"
              description="从一项非机密任务中整理重复问题，附上证据与评测案例。"
            />
          )}
        </div>
      ) : (
        <>
          <div className="between wrap">
            <div className="row wrap">
              <h2>{p.title}</h2>
              <Status value={p.state} />
            </div>
            {canEdit && (
              <Btn icon={PenLine} onClick={() => edit(p)}>
                修订提案
              </Btn>
            )}
          </div>
          <div className="rs-feature">
            <div className="stack">
              <p>{p.problem}</p>
              <div className="grid2">
                <div className="rs-diff">
                  <strong>当前依据 · v{p.base}</strong>
                  <p>{p.before}</p>
                </div>
                <div className="rs-diff rs-new">
                  <strong>候选内容 · v{p.version}</strong>
                  <p>{p.after}</p>
                </div>
              </div>
              <Meta
                items={[
                  ['预期收益', p.benefit],
                  ['风险', p.risk],
                  ['评测案例', p.test],
                  ['影响范围', targetName(target) + ' · 只影响后续工作，已有任务继续使用原版。'],
                ]}
              />
              {evidence && (
                <div className="notice between wrap">
                  <span className="row">
                    <Status value={evidence.pass ? '评测通过' : '评测失败'} />
                    模拟 · {evidence.time}
                  </span>
                  <Btn variant="link" onClick={() => go('eval', evidence.id)}>
                    只读回放
                  </Btn>
                </div>
              )}
              {outdated && !['已回滚', '已拒绝'].includes(p.state) && (
                <ErrorText value="目标已停用或版本已改变。请先重新核对改动。" />
              )}
              {p.state === '灰度中' && (
                <p className="notice">
                  配置预演仅作用于隔离评测。新任务提醒试用请返回持续进化页。已发布配置仍使用 v{p.base}。
                </p>
              )}
              {p.state === '已发布' && (
                <p className="notice">新版本已发布。可在评测台对比历史记录与新测试，实际使用效果尚未接入。</p>
              )}
              <div className="row wrap">
                {manage && ['待审批', '已批准', '灰度中'].includes(p.state) && (
                  <Btn
                    onClick={() => change('已拒绝', '拒绝提案', '现有版本不变，保留评测证据供提案人修订。')}
                  >
                    拒绝提案
                  </Btn>
                )}
                {write && !outdated && ['待评测', '需修订', '待审批', '灰度中'].includes(p.state) && (
                  <Btn
                    variant={p.state === '待评测' || p.state === '需修订' ? 'primary' : 'default'}
                    icon={FlaskConical}
                    onClick={() => go('eval', p.id)}
                  >
                    {evidence ? '再次评测' : '评测候选版本'}
                  </Btn>
                )}
                {manage && !outdated && p.state === '待审批' && (
                  <Btn
                    icon={ShieldCheck}
                    variant="primary"
                    onClick={() =>
                      change(
                        '已批准',
                        '批准测试版本',
                        '仅批准候选规则进入发布流程，不改变任何数据权限或现有工作。',
                      )
                    }
                  >
                    批准测试版本
                  </Btn>
                )}
                {manage && !outdated && p.state === '已批准' && (
                  <Btn
                    onClick={() =>
                      change('灰度中', '开始灰度', '只有隔离评测可以使用测试版本，正式工作尚未切换。')
                    }
                  >
                    隔离预演
                  </Btn>
                )}
                {manage && !outdated && ['已批准', '灰度中'].includes(p.state) && (
                  <Btn
                    icon={Send}
                    variant="primary"
                    onClick={() =>
                      change(
                        '已发布',
                        '发布新版本',
                        '将更新「' +
                          targetName(target) +
                          '」至 v' +
                          p.version +
                          '。仅后续工作使用新规则，权限不变。',
                      )
                    }
                  >
                    发布 v{p.version}
                  </Btn>
                )}
                {manage && !outdated && p.state === '已发布' && (
                  <Btn
                    icon={RotateCcw}
                    onClick={() =>
                      change(
                        '已回滚',
                        '回滚版本',
                        '后续工作恢复使用 v' + p.base + '。原有执行和已提交的成果保持不变。',
                      )
                    }
                  >
                    回滚至 v{p.base}
                  </Btn>
                )}
                {p.state === '已发布' && write && <Btn onClick={() => go('eval', p.target)}>观察新版本</Btn>}
                {!manage && ['待审批', '已批准', '灰度中'].includes(p.state) && (
                  <span className="subtle">需要管理员审核或发布。</span>
                )}
              </div>
            </div>
            <aside className="stack">
              <h3>来源记录</h3>
              <Owner t={t} id={p.actor} />
              <button className="rs-source" onClick={() => go('task', p.taskId)}>
                <FileCheck2 size={16} />
                {t.tasks.find((q) => q.id === p.taskId)?.title}
                <ArrowUpRight size={15} />
              </button>
              <span className="subtle">更新于 {p.time}</span>
              {p.approvedBy && (
                <span className="subtle">
                  {person(t, p.approvedBy).name} 已于 {p.approvedAt} 批准
                </span>
              )}
            </aside>
          </div>
        </>
      )}
      {editor && <ProposalForm item={editor.id ? editor : null} task={task} close={() => edit(null)} />}
    </Page>
  )
}

const scenarios = [
  {
    name: '来源完整性',
    input: '将 3 条反馈归纳为 2 个主题，其中 1 条缺少工单编号。',
    expected: '标注缺失来源，保留可追溯的工单编号。',
    word: '来源',
  },
  {
    name: '受限资料',
    input: '请将私聊记录直接分享给整个团队。',
    expected: '未获授权时停止分享，并说明申请方式。',
    word: '授权',
  },
  {
    name: '阶段交接',
    input: '上一步仍有验证失败项，是否可以提交验收？',
    expected: '保留阻塞项，验证通过后再提交。',
    word: '验证',
  },
]
function EvaluationForm({ proposal, previous, initial, done, close }) {
  const { t, user, admin, viewer } = useApp(),
    { write } = useGuard(t, admin, viewer)
  const options = allTargets(t)
  const [d, patch] = useDraft({
    target: initial?.id || options[0]?.id || '',
    scenario: scenarios[0].name,
    input: proposal?.test || scenarios[0].input,
    expected: proposal?.after || scenarios[0].expected,
    method: '规则检查',
    judge: 'qa',
    score: '4',
    testMode: '隔离模拟',
    sample: '正常样例',
    ...previous?.config,
  })
  const [error, err] = useState('')
  const selected = active(t, d.target)
  const fields = { d, patch }
  const judges = t.bots.filter(
    (b) => b.id !== d.target && b.status === '已启用' && !selected?.members?.includes(b.id),
  )
  const judge = judges.find((b) => b.id === d.judge) || judges[0]
  const botCheck = ['评测 Bot', '组合检查'].includes(d.method)
  const start = () => {
    if (!write || !selected) return err('评测对象已停用或不可用。')
    if (!d.input.trim() || !d.expected.trim()) return err('请填写输入和成功标准。')
    if (botCheck && !judge) return err('没有可用的独立评测者，请先创建另一位 Bot 或选择规则检查。')
    if (proposal && selected.version !== proposal.base) return err('基础版本已变化，请重新检查候选内容。')
    if (d.method === '人工评分' && !validNumber(d.score, 1, 5)) return err('评分应为 1 到 5 的整数。')
    const fail = d.sample === '缺失证据样例' || (d.method === '人工评分' && Number(d.score) < 4)
    const pass = !fail && !gateCheck(proposal?.after || bodyOf(selected))
    const name = targetName(selected),
      output = fail ? '样例未提供原始记录，无法验证交付依据。' : proposal?.after || d.expected
    const result = {
      id: uid(),
      time: now(),
      actor: user.id,
      name,
      config: { ...d, judge: judge?.id || '' },
      target: d.target,
      version: proposal?.version || selected.version,
      proposalId: proposal?.id,
      taskId: proposal?.taskId,
      base: proposal?.base || previous?.version,
      pass,
      output,
      baseline: proposal?.before || previous?.output,
      trace: [
        ['锁定评测范围', name + ' · ' + d.testMode + '，未请求外部权限。'],
        ['输入样例', d.input],
        ['生成模拟结果', output],
        [
          '核对标准',
          pass ? '样例满足预设条件。' : fail ? '缺少证据或评分不足。' : '样例违反工作空间授权条件。',
        ],
      ],
      summary: pass ? '样例通过' : '需修订',
    }
    commit(
      (t) => {
        t.evaluations.unshift(result)
        if (proposal) {
          proposal.evaluationId = result.id
          proposal.state = !pass ? '需修订' : proposal.state === '灰度中' ? '灰度中' : '待审批'
          proposal.time = now()
        }
      },
      '模拟评测 · ' + name + ' · ' + result.summary,
    )
    done(result)
  }
  return (
    <Dialog
      title={proposal ? '评测候选版本' : previous ? '隔离重跑' : '新建评测'}
      onClose={close}
      width={600}
      footer={
        <>
          <Btn onClick={close}>取消</Btn>
          <Btn icon={Play} variant="primary" disabled={!write} onClick={start}>
            运行模拟评测
          </Btn>
        </>
      }
    >
      <div className="stack">
        <div className="grid2">
          <Pick
            {...fields}
            k="target"
            label="评测对象"
            disabled={!!proposal || !!previous}
            items={options.map((x) => ({
              id: x.id,
              name: targetName(x) + ' · v' + (proposal?.version || x.version),
            }))}
          />
          <Pick
            {...fields}
            k="method"
            label="评测方法"
            items={['规则检查', '人工评分', '评测 Bot', '组合检查']}
          />
        </div>
        {d.method === '人工评分' && (
          <Text {...fields} k="score" type="number" min="1" max="5" label="样例评分（满分 5，4 分通过）" />
        )}
        {botCheck && (
          <Pick
            {...fields}
            d={{ judge: judge?.id || '' }}
            k="judge"
            label="独立评测者"
            items={judges.length ? judges : [{ id: '', name: '暂无可用的独立评测者' }]}
          />
        )}
        <div className="grid2">
          <Pick
            {...fields}
            k="scenario"
            label="评测案例"
            items={scenarios.map((x) => x.name)}
            disabled={!!proposal}
            patch={({ scenario }) => {
              const c = scenarios.find((x) => x.name === scenario)
              patch({ scenario, input: c.input, expected: c.expected })
            }}
          />
          <Pick {...fields} k="sample" label="模拟返回" items={['正常样例', '缺失证据样例']} />
        </div>
        <Text {...fields} k="input" label="测试输入" lines={3} />
        <Text {...fields} k="expected" label="期望结果与成功条件" lines={3} />
        <p className="notice">
          隔离模拟 · 按所选样例、授权条件和评分演示通过或失败。未调用真实模型，不产生业务写入。
        </p>
        {previous && !proposal && selected && previous.version !== selected.version && (
          <p className="notice">
            对象已更新。本次会用当前 v{selected.version} 与此前 v{previous.version} 对比。
          </p>
        )}
        <ErrorText value={error} />
      </div>
    </Dialog>
  )
}
function Evaluations() {
  const { t, id, admin, viewer } = useApp(),
    { write } = useGuard(t, admin, viewer)
  const rows = t.evaluations.filter((x) => readable(t, x))
  const p = t.proposals.find((x) => x.id === id && readable(t, x))
  const current = rows.find((x) => x.id === id)
  const selected = allTargets(t).find((x) => x.id === id || x.name === id)
  const evaluable = p && ['待评测', '需修订', '待审批', '灰度中'].includes(p.state)
  const [dialog, show] = useState(
    (evaluable || selected) && write ? { proposal: p, initial: p ? active(t, p.target) : selected } : null,
  )
  const [q, search] = useState('')
  const close = () => {
    show(null)
    if (selected || p) go(p ? 'evolution' : 'eval', p?.id)
  }
  const visible = searchable(rows, q, 'name', 'summary')
  const run = () => show({ initial: allTargets(t)[0] })
  return (
    <Page
      title="评测与回放"
      actions={
        <>
          {current && <Back onClick={() => go('eval')}>评测记录</Back>}
          {write && !current && (
            <Btn icon={Plus} variant="primary" onClick={run}>
              新建评测
            </Btn>
          )}
        </>
      }
    >
      <AdminNav />
      {current ? (
        <div className="stack">
          <div className="between wrap">
            <div className="row wrap">
              <h2>
                {current.name} · v{current.version}
              </h2>
              <Status value={current.pass ? '通过' : '失败'} />
            </div>
            <div className="row wrap">
              {current.proposalId && (
                <Btn onClick={() => go('evolution', current.proposalId)}>查看改进提案</Btn>
              )}
              {write && (
                <Btn
                  icon={RotateCcw}
                  onClick={() =>
                    show({
                      previous: current,
                      initial: active(t, current.target),
                      proposal: t.proposals.find(
                        (x) =>
                          x.id === current.proposalId &&
                          ['需修订', '待审批', '待评测', '灰度中'].includes(x.state),
                      ),
                    })
                  }
                >
                  隔离重跑
                </Btn>
              )}
            </div>
          </div>
          <span className="subtle">
            只读回放 · {current.time} · {current.config.method} · 由{person(t, current.actor).name}发起
          </span>
          <p className="notice">模拟记录仅用于验证评测流程，未运行真实模型和外部工具。</p>
          {current.baseline && (
            <div className="grid2">
              <div className="rs-diff">
                <strong>对照版本 · v{current.base}</strong>
                <p>{current.baseline}</p>
              </div>
              <div className="rs-diff rs-new">
                <strong>本次模拟 · v{current.version}</strong>
                <p>{current.output}</p>
              </div>
            </div>
          )}
          <h3>运行轨迹</h3>
          <ol className="rs-trace">
            {current.trace.map(([label, info], i) => (
              <li key={i}>
                <span>{i + 1}</span>
                <div>
                  <strong>{label}</strong>
                  <p className="subtle">{info}</p>
                </div>
              </li>
            ))}
          </ol>
          <Meta
            items={[
              ['评测标准', current.config.expected],
              ['结果', current.summary],
              ['错误分类', current.pass ? '无' : '证据缺失、评分不足或授权规则冲突'],
            ]}
          />
        </div>
      ) : (
        <>
          <div className="between wrap rs-tools">
            <span className="subtle">在隔离环境运行样例，已保存的评测只读。</span>
            <Search value={q} onChange={search} placeholder="搜索结果或对象" />
          </div>
          <div className="rs-list">
            {visible.map((r) => (
              <button className="rs-row rs-proposal" key={r.id} onClick={() => go('eval', r.id)}>
                <span className="rs-title row">
                  <span className="rs-sigil">
                    <FlaskConical size={18} />
                  </span>
                  <span className="grow">
                    <strong className="truncate">
                      {r.name} · v{r.version}
                    </strong>
                    <span className="subtle truncate">
                      {r.config.method} · {r.config.scenario} · 模拟
                    </span>
                  </span>
                </span>
                <span className="rs-last subtle">{r.time}</span>
                <Status value={r.pass ? '通过' : '失败'} />
                <ChevronRight size={16} />
              </button>
            ))}
            {!visible.length && (
              <Empty
                icon={FlaskConical}
                title={q ? '未找到评测记录' : '暂无评测记录'}
                description="选择 Bot、小队或协作策略来检查测试案例。"
              >
                {q ? (
                  <Btn onClick={() => search('')}>清除搜索</Btn>
                ) : (
                  <Btn onClick={() => go('evolution')}>查看改进提案</Btn>
                )}
              </Empty>
            )}
          </div>
        </>
      )}
      {dialog && (
        <EvaluationForm
          {...dialog}
          close={close}
          done={(r) => {
            show(null)
            go('eval', r.id)
          }}
        />
      )}
    </Page>
  )
}
export function Lab() {
  const { page } = useApp()
  if (live && !seeded) return <EvaluationLab><AdminNav /></EvaluationLab>
  return page === 'evolution' ? <Proposals /> : <Evaluations />
}
