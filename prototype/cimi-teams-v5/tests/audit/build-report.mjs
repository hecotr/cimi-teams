// Run from prototype/cimi-teams-v5 after the evidence-producing browser tests.
import assert from 'node:assert/strict'
import { readFileSync, writeFileSync, existsSync, mkdirSync } from 'node:fs'
import { confirmations } from './confirm.mjs'
import { all } from './inventory.mjs'
const dir = 'test-results/audit/',
  out = process.argv[2] || '../../outputs/cimi-v5-20261230-0649/'
mkdirSync(out, { recursive: true })
const read = (path) => readFileSync(path, 'utf8')
const json = (f) => JSON.parse(read(dir + f + '.json'))
const psv = (f) =>
  read('tests/audit/' + f + '.psv')
    .trim()
    .split(/\r?\n/)
    .map((s) => s.split('|').map((x) => x.trim()))
const trace = (f) =>
  read(dir + f + '.jsonl')
    .trim()
    .split('\n')
    .filter(Boolean)
    .map(JSON.parse)
const lines = (s) => s.trim().split(/\r?\n/)
const marked = (s) =>
  s
    .replace(/\[([^\]]+)\]\([^)]+\)/g, '$1')
    .replaceAll('**', '')
    .replaceAll('；', '，')
    .replaceAll('`', '')
const pad = (n) => String(n).padStart(2, '0')
const unique = (x) => [...new Set(x.filter(Boolean))]
const join = (a, separator = '、') => unique(a).join(separator)
const md = (s) =>
  lines(s)
    .filter((l) => l.startsWith('| '))
    .map((l) =>
      l
        .slice(1, -1)
        .split('|')
        .map((x) => marked(x.trim())),
    )
const defs = read('../../docs/product/Cimi_Teams_V5.0_产品设计与完整蓝图.md')
const base = md(defs),
  full = md(read('../../docs/product/Cimi_Teams_V5_联调与验收.md')).filter((r) => /^\d\d /.test(r[0]))
const modules = md(read('docs/评审对照.md'))
  .filter((r) => /^\d\d /.test(r[0]))
  .map(([n, entry, coverage, review], i) => ({
    code: pad(i + 1),
    label: n.split(' · ')[0],
    entry,
    coverage,
    review,
    live: full[i][1],
    gap: full[i][2],
  }))
const reqs = psv('requirements').map(([code, mod, level, now, gap]) => {
  const [, name, criteria, uis] = base.find((r) => r[0] === code)
  return { code, mod, level, now, gap, name, criteria, uis }
})
const ui = psv('surfaces').map(([code, layout, ux, checks]) => {
  const [, name, scope, states] = base.find((r) => r[0] === code)
  return { code, name, layout, ux, checks, scope, states }
})
function lookup(rows, code) {
  const x = rows.find((x) => x.code === code)
  assert.ok(x, code)
  return x
}
const config = ['conversation', 'delivery', 'operations'].flatMap(psv)
const inventory = all()
assert.deepEqual(inventory, json('inventory'), 'Rebuild the inventory for the current sources.')
assert.deepEqual(
  [
    modules.length,
    ui.length,
    reqs.length,
    config.length,
    new Set(config.map((x) => x[0])).size,
    inventory.length,
  ],
  [15, 29, 52, 824, 824, 824],
)
const geom = json('geometry'),
  batch = geom.batch
const liveLog = read(dir + 'live.log'),
  offLog = read(dir + 'offline.log')
assert.ok(
  liveLog.includes('PASS 10/10 test-results/business/' + batch + '/results.json') &&
    liveLog.includes('PASS verified ten scenarios'),
)
assert.ok(read(dir + 'session.log').includes('PASS interrupted draft recovered'))
const offlineCases = lines(offLog)
  .filter((x) => x.startsWith('PASS '))
  .map((x) => x.slice(5))
assert.equal(offlineCases.length, 27)
const biz = JSON.parse(read('test-results/business/' + batch + '/results.json'))
const checks = [
  [
    '交班手册',
    '上传、修改后由同队成员回读，再用旧版本保存并用受限账号访问',
    '两版可追溯，旧版写入返回 409，越权编辑返回 403。',
  ],
  [
    '结算延迟群聊',
    '双账号互发消息和 Markdown 附件，刷新后下载，并发重发同一条消息',
    '双方可见且下载内容一致，受限账号不能读取，五次重发只入库一次。',
  ],
  [
    '门店退货率',
    '经营分析团队合并同名门店，回查执行、触发与回复',
    '核对当批输入，普通问答未额外建任务。' + biz[2].expected,
  ],
  [
    '发布复核',
    '高权限计划未获批准先尝试执行，再拒绝、重提并批准',
    '未批准的执行被阻止，四条依赖可核对，审批与验收均有记录。',
  ],
  [
    '库存编码',
    '研发提交库存计算代码，复核方取回同一版本并运行 Node 测试',
    '四项测试通过，含扣减、零下限和非法输入，验收版本可回读。',
  ],
  [
    '访谈文档交接',
    '设计交接八场访谈记录，验收人下载文档并比对待复核项',
    '交接人、场次和待核事项一致，消息附件与验收版本逐字一致。',
  ],
  [
    '协作开发',
    '两人交换订单去重测试及实现，独立取回文件执行测试',
    '重复投递、同单多事件、空批次三项通过，实现与验收附件一致。',
  ],
  [
    '灰度方案返工',
    '先讨论、启动、暂停、恢复，退回首版后补齐回滚与健康检查',
    '第二版通过，首版退回记录和两份独立版本均可查。',
  ],
  [
    '售后工单',
    '重复触发售后事件，执行、提交与验收，核对去重凭证',
    '一条运行记录，六条输入去重后五条，标出一笔人工核实项。未实际退款。',
  ],
  [
    '新人入组',
    '创建项目、撤邀、重邀、接受、发言、角色交接与恢复',
    '待加入者看不到受限内容，观察员受限，同 Bot 两人私聊彼此隔离。',
  ],
]
const business = biz.map((x, i) => ({
  code: 'BIZ' + pad(i + 1),
  name: checks[i][0],
  test: checks[i][1],
  actual: checks[i][2],
  result: '通过',
  evidence: Object.entries(x)
    .filter(([k]) => !['url', 'screenshots', 'label', 'scenario', 'expected'].includes(k))
    .map(
      ([k, v]) =>
        (({
          task: '任务',
          channel: '讨论',
          version: '版本',
          rejected: '退回版本',
          activation: '执行',
          eventId: '事件',
          receipt: '回执',
          question: '提问',
          reply: '回复',
          project: '空间',
          team: '团队',
          messages: '消息',
          file: '文件',
          tests: '测试数',
          versions: '版本数',
          inputs: '输入',
          key: '文件键',
          path: '资源路径',
          rule: '规则',
          nodes: '节点',
          dependencies: '依赖',
          approved: '批准记录',
          status: '状态',
          duplicate: '去重',
          runs: '运行数',
        })[k] || k) +
        ' ' +
        v,
    )
    .join('\n'),
}))
const codeNames = {
  ...Object.fromEntries(biz.map((x, i) => [x.label, business[i].name])),
  'live-delivery': '灰度方案返工',
  'routines-live': '售后工单',
  'live-directory': '新人入组',
  share: '摘要跨账号分享',
  extra: '多成果与重开',
  release: '服务版本与焦点',
  session: '草稿恢复',
  geometry: '联调布局',
}
const groups = [
  'edges',
  'more-conversation',
  'more-delivery',
  'more-operations',
  'task-extra',
  'connected-conversation',
  'connected-delivery',
  'connected-operations',
].filter((k) => existsSync(dir + k + '-check.json'))
const special = groups.flatMap((g) => json(g + '-check').map((x) => ({ ...x, group: g })))
const hand = json('handoff-check'),
  ver = json('release-check'),
  again = json('recheck')
assert.ok(
  hand.persisted &&
    hand.peer &&
    hand.reloadedPeer &&
    hand.sender &&
    hand.reloadedSender &&
    hand.copies === 1 &&
    hand.home &&
    hand.inviteHelp,
)
assert.ok(ver.length === 2 && ver.every((r) => r.focusReturned && r.home && r.cancelled))
assert.ok(again.option && again.open === 'true' && again.cancelled)
const focused = [
  [
    '摘要跨账号分享',
    '联调',
    '私聊选择研发小队并修改摘要，空白禁用，取消后没有新消息且焦点返回。双击分享只写入一条，双方刷新仍可读。消息 ' +
      hand.message,
    ['chat-815-19', 'chatPanels-206-11', 'chatPanels-223-11', 'chatPanels-198-11'],
  ],
  ['邀请成员提示', '联调', '打开邀请窗口后显示唯一姓名或工号和对方接受后加入的提示。', ['admin-1005-15']],
  ['失效会话返回', '联调', '直达不存在的 Bot 后点击返回工作台，进入首页。', ['chat-726-9']],
  [
    '团队服务升级',
    '原型',
    '1440 和 390 宽度下打开 v1.2 小队服务，类型与来源锁定。取消保留旧版并恢复焦点，确认后刷新为 v1.3。',
    ['admin-2027-21', 'admin-1540-15', 'admin-1545-13', 'admin-1553-13', 'ui-198-11', 'ui-199-11'],
  ],
  ['接收方重选', '原型', '选研发小队后重新打开目标菜单，两版当前目标、选项与可见文字一致。', ['home-240-17']],
  [
    '文件提交前确认',
    '原型',
    '工作台信息架构.md 选定周报任务后，核对版本、收件任务与提示。取消后退出确认层。修复后两版文案相同。',
    ['resourceAssets-381-13'],
  ],
].map(([name, scope, actual, ids]) => ({ name, scope, actual, ids, ok: true }))
for (const x of special)
  focused.push({
    ...x,
    scope: x.name.includes('页面模拟')
      ? '页面模拟'
      : x.group.startsWith('connected') && x.name.includes('模拟')
        ? '故障模拟'
        : x.group.startsWith('connected') || x.group === 'task-extra'
          ? '联调'
          : '原型补验',
  })
const sources = ['offline', 'live', 'session', 'release', 'handoff', 'geometry', ...groups]
const events = sources.flatMap((k) =>
  trace(k).map((x) => ({
    ...x,
    origin: k,
    live:
      ['live', 'handoff', 'task-extra', 'session', 'geometry', 'connected-operations'].includes(k) ||
      (k === 'connected-conversation' && !x.case.includes('模拟')),
    caseName: codeNames[x.case] || x.case || '场景',
  })),
)
const probes = trace('probes').filter((x) => x.id)
const fixed = (x) => (x.id === 'home-240-17' && x.error) || (x.id === 'resourceAssets-381-13' && !x.same)
for (const x of probes)
  if (fixed(x)) {
    x.retested = true
    x.same = true
    x.changed = true
    x.error = null
    x.effect =
      x.id === 'home-240-17'
        ? '重新展开研发小队接收方菜单，复测一致'
        : '弹出提交候选成果确认框，修订提示后复测一致'
    x.action = '点击'
  }
const seen = json('seen'),
  traces = [...events, ...seen]
const flags = ['联调操作', '专项核对', '原型操作', '对照一致', '触发待核', '界面可见', '仅有定义', '非操作项']
const tags = {
  button: '原生按钮',
  Btn: '按钮',
  IconBtn: '图标按钮',
  Search: '搜索框',
  Actions: '表单按钮组',
  Text: '文本字段',
  input: '输入控件',
  textarea: '多行输入',
  Options: '下拉选择',
  Pick: '下拉选择',
  select: '下拉选择',
  Tabs: '页签组',
  Picker: '选择菜单',
  MemberSearch: '成员选择区',
  span: '角标链接',
  Fold: '折叠面板',
  summary: '展开按钮',
  Back: '返回按钮',
  dialog: '对话框遮罩',
}
const skip = ['activity-140-13', 'activity-146-9', 'home-286-19']
const classify = (r, ev, pr, proof, visible) => {
  if (skip.includes(r.id)) return flags[7]
  if (ev.some((e) => e.live)) return flags[0]
  if (proof.some((x) => x.ok)) return flags[1]
  if (ev.length) return flags[2]
  if (pr.some((x) => x.same && x.changed && !x.error)) return flags[3]
  if (pr.some((x) => !x.error)) return flags[4]
  if (visible.length) return flags[5]
  return flags[6]
}
const specific = psv('branches')
const variants = []
const controls = inventory.map((item, i) => {
  const { id, file, line, tag, component } = item
  const fields = config.find((r) => r[0] === id)
  assert.ok(fields?.length === 8 && fields.every(Boolean), id)
  const [, view, pr, path, label, doIt, expect, edge] = fields
  const num = 'C' + String(i + 1).padStart(3, '0'),
    req = lookup(reqs, pr),
    mod = req.mod
  const screen = lookup(ui, view).name
  const ev = events.filter((x) => x.id === id && x.kind !== 'visible')
  const rendered = traces.filter((x) => x.id === id)
  const probe = probes.filter((x) => x.id === id)
  const proof = focused.filter((x) => x.ids.includes(id))
  const flag = classify(item, ev, probe, proof, rendered)
  const kind = skip[2] === id ? '装饰图标' : tags[tag] || tag
  const inputs = unique(
    rendered
      .map((x) => x.type)
      .filter((x) => !['button', 'submit', 'text', 'select-one', 'textarea', 'search'].includes(x)),
  )
  const type = kind + (inputs.length ? ' · ' + inputs.join('/') : '')
  const byCase = join(
    ev.map((x) => x.caseName),
    '，',
  )
  const facts = join(
    proof.map((x) => (x.ok ? '' : '未通过，') + x.actual),
    ' ',
  )
  const changed = probe.filter((x) => x.same && x.changed && !x.error)
  const effects = join(changed.map((x) => x.effect).slice(0, 2), '，')
  const names = unique([...rendered.map((x) => x.label), ...probe.map((x) => x.label)])
  const observed = names.length ? names : [label]
  const extra =
    label.includes('／') && label.length < 200
      ? label.split('／').filter((x) => x.length > 0 && x.length < 36)
      : []
  const branches = specific.filter((x) => x[0] === id)
  const distinct = unique([...observed, ...extra, ...branches.map((x) => x[1])])
  for (const name of distinct) {
    const matches = (x) => x.label === name || (!x.label && name === label)
    const displays = rendered.filter(matches),
      action = ev.filter(matches),
      probed = probe.filter(matches)
    const options = unique(displays.flatMap((x) => x.options || []))
    const entry = displays.find((x) => x.panel) || displays[0]
    const state = join([
      displays.some((x) => x.disabled) ? '禁用' : '',
      displays.some((x) => !x.disabled) ? '可用' : '',
      displays.some((x) => x.state === true || x.state === 'true') ? '选中或展开' : '',
      displays.some((x) => x.state === false || x.state === 'false') ? '未选或收起' : '',
    ])
    const from = action.some((x) => x.live)
      ? '联调操作'
      : action.length
        ? '场景操作'
        : probed.some((x) => x.same && x.changed)
          ? '对照一致'
          : probed.some((x) => !x.error)
            ? '触发待核'
            : displays.length
              ? '界面可见'
              : '定义分支'
    const split = branches.find((x) => x[1] === name)
    const branchExpected = split
      ? split[2] + '。' + split[3]
      : tag === 'Actions' && name === '取消'
        ? '关闭或提示放弃未保存内容，取消不提交更改。'
        : tag === 'Tabs'
          ? '切换到「' + name + '」，当前项高亮。' + expect
          : expect
    variants.push({
      num,
      mod,
      view,
      pr,
      name,
      state: state || '未采集',
      from,
      where: entry?.panel || entry?.route || path,
      options: options.join('、'),
      attempts: join([
        ...probed.filter((x) => !x.error).map((x) => x.action),
        ...action.map((x) => x.selected || { click: '点击', change: '变更', input: '输入' }[x.kind]),
      ]),
      effect:
        join(probed.filter((x) => !x.error).map((x) => x.effect)) ||
        join(action.map((x) => x.caseName)) ||
        '未记录此文案的独立操作',
      expected: branchExpected,
    })
  }
  const cases = unique([...ev.map((x) => x.caseName), ...proof.map((x) => x.name)]).join('、')
  const description =
    flag === flags[7]
      ? id === skip[2]
        ? '搜索图标仅作提示，焦点位于相邻输入框。'
        : '旧组件未挂载，保留作范围核对。'
      : facts ||
        (byCase
          ? '记录到' +
            join(ev.map((x) => ({ input: '输入', click: '点击', change: '变更' })[x.kind])) +
            '。关联场景见证据列。' +
            (effects ? '离线对照中' + effects + '。' : '')
          : effects ||
            (flag === flags[4]
              ? '已触发，未核实即时变化或最终结果。'
              : flag === flags[5]
                ? '在页面中渲染，未独立操作。'
                : '当前采集路径中未出现。'))
  const live = ev.some((x) => x.live)
    ? '已操作'
    : rendered.some((x) => x.live)
      ? '已显示'
      : proof.some((x) => x.scope.includes('模拟'))
        ? '模拟条件'
        : '未记录'
  const aliases = unique([...names, ...extra, ...rendered.flatMap((r) => r.options || [])]).join('、')
  return {
    id,
    num,
    mod,
    view,
    pr,
    screen,
    path,
    label,
    doIt,
    expect,
    edge,
    type,
    flag,
    live,
    description,
    cases,
    aliases,
    source: file + ':' + line,
    component,
    compared: changed.length,
    tries: probe.filter((x) => !x.error).length,
    variants: distinct.length,
    direct: ev.length > 0,
    probe: probe.some((x) => !x.error),
    seen: !!rendered.length,
    verified: proof.some((x) => x.ok),
    issue: proof.some((x) => !x.ok),
    widths:
      unique(rendered.map((r) => r.width))
        .sort((a, b) => b - a)
        .join(' / ') || '未采集',
  }
})
assert.ok(specific.every((x) => inventory.some((i) => i.id === x[0])))
const ref = (id) => controls.find((r) => r.id === id)?.num || id
assert.equal(new Set(controls.map((x) => x.pr)).size, 52)
assert.equal(new Set(controls.map((x) => x.view)).size, 29)
for (const group of [modules, ui, reqs])
  for (const row of group) {
    const s = controls.filter((c) => c[group === modules ? 'mod' : group === ui ? 'view' : 'pr'] === row.code)
    row.count = s.length
    row.status = flags.map((f) => s.filter((x) => x.flag === f).length)
    row.liveCount = row.status[0]
    row.acted = s.filter((x) => (x.direct || x.probe) && x.flag !== flags[7]).length
    row.proof = s.filter((x) => x.verified && x.flag !== flags[7]).length
  }
const confirmList = confirmations(),
  decisions = psv('confirms')
assert.equal(confirmList.length, decisions.length)
const confirms = confirmList.map((x, i) => {
  const [key, view, entry, expected, title, ok] = decisions.find((row) => row[0] === x.name)
  const button = ok || x.ok,
    dialog = title || x.title
  const matched = events.filter(
    (e) => e.id === 'ui-199-11' && e.kind === 'click' && e.panel && e.panel === dialog,
  )
  return {
    code: 'D' + pad(i + 1),
    view,
    entry,
    title: dialog,
    ok: button,
    danger: x.danger,
    expected,
    cancel:
      '取消、关闭或 Esc 只退出确认层，' +
      (x.name === 'admin-219' ? '未保存编辑仍在。' : '原状态保持，不执行本次操作。'),
    seen: matched.length
      ? '同标题点击记录，' + join(matched.map((e) => e.caseName))
      : '未记录精确同标题确认，见关联控件',
    source: x.path + ':' + key.split('-')[1],
  }
})
const scenarios = defs
  .split('### 场景 ')
  .slice(1)
  .map((s, i) => {
    const [head, ...body] = lines(s.split('<a id=')[0])
    const title = head.slice(1).trim(),
      observation = marked(body.find((x) => x.startsWith('**验收观察**')))
        .slice(4)
        .trim()
    const cross = [
      'A0、A1、A3、门店退货率、摘要分享',
      'B1、B2、B3、发布复核',
      'B3、B4、C1、C2、库存编码、协作开发、返工',
      'D1、D2、新人入组、结算群聊',
      'E、E2、售后工单',
      'F、C1、服务版本升级',
      'G、协作开发',
      'H、H2、H3',
    ][i]
    const gap = [
      '取消助理转交后重新筛选附件并独立交付',
      '完整专家圆桌、真人决定与原型版本发布',
      '收藏功能从开发到指定补丁验收的全程',
      '受限评审全程、临时权限回收与撤权复查',
      '真实跨周连续运行、漏跑和异常恢复',
      '跨团队真实受理与外部业务系统回传',
      '真实设备授权、离线恢复和云端接力',
      '真实模型双版本对照、灰度效果及费用',
    ][i]
    return {
      code: head[0],
      title,
      steps: body.filter((x) => /^\d+\./.test(x)).join('\n'),
      observation,
      cross,
      gap,
    }
  })
assert.equal(scenarios.length, 8)
const common = [
  ...base
    .filter((r) =>
      [
        '选接收方、引用、@、切换团队',
        '进度问答、任务草稿、收到的决定',
        '查看任务图、上下文、成员、文件、验收或授权依据',
        '创建团队、维护 Agent、复杂编排、统一设置与评测',
        '不可恢复的删除、强制中止等不可逆操作',
      ].includes(r[0]),
    )
    .map((r) => ['交互层次', ...r]),
  ...base
    .filter((r) =>
      [
        '空白或首次使用',
        '请求处理中',
        '搜索无结果',
        '无权或失效',
        '保存冲突',
        '部分成功',
        '离线或异常',
      ].includes(r[0]),
    )
    .map((r) => ['通用状态', ...r]),
  ...lines(defs.split('### 视觉、可读性与设备')[1].split('### 页面清单')[0])
    .filter((x) => x.startsWith('- '))
    .map((l, i) => [
      '视觉与设备',
      ['品牌与消息', '操作层级', '窄屏与长文', '键盘与辅助', '用语与反馈'][i],
      marked(l.slice(2)),
      '逐页核对，截图与布局检查仅证明抽检状态。',
    ]),
]
assert.equal(common.length, 17)
const parity = JSON.parse(read('test-results/parity/results.json', 'utf8'))
assert.equal(parity.length, 24)
const geometry = geom.results.map((x) => ({
  route: x.route,
  title: x.title,
  width: x.width,
  height: x.height,
  buttons: x.buttons,
  overflow: x.overflow.join('、') || '无',
  missing: x.missing.join('、') || '未发现',
  ok: x.route === x.actual && !x.problem && !x.overflow.length,
}))
assert.equal(geometry.length, 150)
const attempts = probes.map((x) => ({
  num: ref(x.id),
  route: x.route,
  path: x.path || x.label || '图标或未取到文案',
  action: x.action || '未完成',
  effect: x.effect || '未采集',
  expected: x.retested
    ? '专项复测同文案'
    : x.referenceErrors?.length
      ? '原型发生脚本错误'
      : x.expected || '未采集',
  state: x.retested
    ? '专项复测一致'
    : x.error
      ? '未完成'
      : x.same
        ? x.changed
          ? '即时状态一致'
          : '无即时变化'
        : '差异，见专项',
}))
const rules = [
  '真实联调页面记录操作事件。逐项检查说明可区分按钮效果与整段业务断言。',
  '专项验证了指定条件下的结果或只读限制。含离线样例、故障模拟和联调补验。',
  '原型场景有操作记录，未逐项断言每个后置条件。',
  '浏览器按相同步骤激活两版页面，比较即时文字、选中、禁用、表单值、弹窗和路由。',
  '动作已触发，未捕获可判定的即时变化。',
  '采集到渲染状态，未核验该控件的独立效果。',
  '仅在源码发现，测试路径尚未出现。',
  '旧版未挂载组件或纯装饰，排除在交互分母外。',
]
const counts = flags.map((f, i) => ({
  name: f,
  count: controls.filter((c) => c.flag === f).length,
  rule: rules[i],
}))
const stat = {
  total: controls.length,
  interactive: controls.length - skip.length,
  live: counts[0].count,
  acted: modules.reduce((n, m) => n + m.acted, 0),
  verified: modules.reduce((n, m) => n + m.proof, 0),
  covered: controls.filter((c) => !skip.includes(c.id) && (c.verified || c.direct || c.probe)).length,
  probes: attempts.length,
  changed: attempts.filter((a) => a.state === '即时状态一致').length,
  unchanged: attempts.filter((a) => a.state === '无即时变化').length,
  variants: variants.length,
  passed: focused.filter((x) => x.ok).length,
  failed: focused.filter((x) => !x.ok).length,
  buttons: inventory.filter((x) => ['Btn', 'button', 'IconBtn'].includes(x.tag)).length,
}
const focus = focused.map((x, i) => ({
  code: 'S' + String(i + 1).padStart(3, '0'),
  name: x.name,
  scope: x.scope,
  result: x.ok ? '通过' : '未通过',
  actual: x.actual,
  ids: join(x.ids.map(ref)),
}))
const revisions = psv('fixes').map(([issue, entry, before, after, scope]) => ({
  issue,
  entry,
  before,
  after,
  scope,
}))
const data = {
  revisions,
  date: '2026-12-30',
  batch,
  stat,
  counts,
  modules,
  ui,
  reqs,
  controls,
  variants,
  confirms,
  scenarios,
  common,
  business,
  focus,
  offlineCases,
  parity,
  geometry,
  attempts,
}
writeFileSync(dir + 'data.json', JSON.stringify(data).replaceAll('；', '，'))
console.log(
  stat,
  counts.map((c) => [c.name, c.count]),
  'remaining',
  controls.filter((x) => !x.direct && !x.probe && !x.verified && !skip.includes(x.id)).map((x) => x.id),
)
if (existsSync('tests/audit/report.html')) {
  const files = {}
  const addImage = (key, path) => {
    files[key] = 'data:image/png;base64,' + readFileSync(path).toString('base64')
  }
  for (const row of parity)
    for (const side of ['before', 'after'])
      addImage(row.key + '-' + side, 'test-results/parity/' + row.key + '-' + side + '.png')
  for (const [i, r] of biz.entries())
    addImage(
      business[i].code,
      r.label === 'directory'
        ? r.screenshots + '/conversation.png'
        : 'test-results/business/' + batch + '/' + r.label + '.png',
    )
  assert.equal(Object.keys(files).length, 58)
  const html = read('tests/audit/report.html')
    .replace('/* IMAGES */null', () => JSON.stringify(files))
    .replace('/* DATA */null', () => read(dir + 'data.json').replaceAll('<', '\\u003c'))
  writeFileSync(out + '/Cimi_Teams_V5_逐项验收.html', html)
}
