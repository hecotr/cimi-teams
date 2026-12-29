/* Cimi Teams IM prototype · demo data and interactions.
   Everything here is illustrative. No backend, no real agents. */

(function () {
  'use strict';

  /* ---------- members ---------- */

  const MEMBERS = {
    yue: { name: '林越', short: '越', kind: 'human', role: '业务负责人', tint: 'indigo' },
    zhou: { name: '周岚', short: '岚', kind: 'human', role: 'QA 验收人', tint: 'cyan' },
    lan: { name: '阿蓝', short: '蓝', kind: 'agent', role: 'Leader Agent', tint: 'blue' },
    kite: { name: 'Kite', short: 'K', kind: 'agent', role: '开发 Agent', tint: 'indigo' },
    probe: { name: 'Probe', short: 'P', kind: 'agent', role: '测试 Agent', tint: 'cyan' },
    atlas: { name: 'Atlas', short: 'A', kind: 'agent', role: '数据 Agent', tint: 'violet' },
    ink: { name: 'Ink', short: 'I', kind: 'agent', role: '文档 Agent', tint: 'slate' },
    sec: { name: 'Sentry', short: 'S', kind: 'agent', role: '安全 Agent', tint: 'violet' },
    pm: { name: 'Prod', short: '产', kind: 'agent', role: '产品 Agent', tint: 'blue' },
    chen: { name: '陈默', short: '陈', kind: 'human', role: '业务观察者', tint: 'cyan' },
    observer: { name: '观察者', short: '观', kind: 'human', role: '只读观察者', tint: 'slate' }
  };

  const PROVENANCE = {
    at: { label: '被 @ 唤醒', icon: 'i-at' },
    leader: { label: 'Leader 响应', icon: 'i-users' },
    delegate: { label: 'Leader 委派', icon: 'i-users' },
    subscribe: { label: '订阅事件唤醒', icon: 'i-zap' },
    flow: { label: '流程触发', icon: 'i-shield' },
    manual: { label: '人工邀请', icon: 'i-link' }
  };

  /* ---------- demo conversations ---------- */

  const conversations = [
    {
      id: 'task-pay',
      kind: 'task',
      title: '支付 P95 超时修复',
      avatarText: '支',
      status: { text: '进行中', tone: 'run' },
      preview: '周岚：我看下报告，10 分钟后给结论。',
      time: '10:06',
      unread: 2,
      policy: 'leader',
      stageIndex: 1,
      paused: false,
      cancelled: false,
      ownerId: 'yue',
      verifierId: 'zhou',
      config: { team: 'v2', orchestration: 'v3' },
      source: { type: 'pack', projectId: 'PRJ-482' },
      due: '12-09 18:00',
      priority: 'P1',
      meta: [
        { label: '团队', value: '交易研发组 v2' },
        { label: '阶段', value: 'N2 生成—验证' },
        { label: '负责人', value: '林越' },
        { label: '截止', value: '12-09 18:00' }
      ],
      members: [
        { id: 'lan', stateText: '汇总中', tone: 'work', doing: '整理验证结果，准备 N3 交付', wake: '未 @ 时由 Leader 响应' },
        { id: 'kite', stateText: '已完成', tone: 'ok', doing: '等待下一轮返工', wake: '被委派或被 @ 时唤醒' },
        { id: 'probe', stateText: '等待验收', tone: 'wait', doing: 'qa-051 等人工验收，不占执行槽位', wake: '订阅工作项完成事件' },
        { id: 'zhou', stateText: '待审批', tone: 'wait', doing: '审批生产发布 v3', wake: '被审批请求唤醒' },
        { id: 'yue', stateText: '负责', tone: 'idle', doing: '关注进度，准备业务验收', wake: '人工' }
      ],
      messages: [
        { type: 'day', text: '今天 12月7日' },
        {
          type: 'event', kind: '委托', time: '09:12',
          text: '任务由 Cimi Pack 委托创建，配置版本 v2 已固定',
          meta: '来源 PRJ-482，需求变更需重新确认'
        },
        {
          type: 'msg', author: 'yue', time: '09:14',
          text: '支付接口 P95 1.8s，昨晚有 3 笔订单超时。@阿蓝 按 N1—N5 推进，先锁定验收条件再动手。'
        },
        {
          type: 'msg', author: 'lan', time: '09:14', provenance: 'at',
          text: '目标收到。建议验收条件定两条：预发压测 P95 ≤ 1s；生产灰度 10 分钟无 5xx。工作项拆成 3 个，Kite 负责定位和修复，Probe 订阅完成事件后回归。',
          blocks: [
            {
              type: 'subtasks',
              title: '任务拆解',
              meta: '3 个工作项',
              items: [
                { id: 'dev-041', title: '定位慢查询与超时原因', owner: 'kite', tag: '已完成', tone: 'ok' },
                { id: 'dev-042', title: '补索引与连接池调优', owner: 'kite', tag: '已完成', tone: 'ok', sub: 'v3 已提交' },
                { id: 'qa-051', title: 'v3 回归压测', owner: 'probe', tag: '待人工验收', tone: 'wait', sub: '依赖 dev-042，条件已满足' }
              ]
            }
          ]
        },
        {
          type: 'event', kind: '工作项', time: '09:16',
          text: '3 个工作项已创建，qa-051 依赖 dev-042',
          meta: '依赖未满足时不会显示为可执行'
        },
        {
          type: 'msg', author: 'kite', time: '09:20', provenance: 'delegate',
          text: '慢查询集中在 orders 表：缺少 (merchant_id, created_at) 复合索引，扫描 42 万行。修复方案是补索引并调整连接池上限，预计 P95 能压到 0.9s 左右。',
          blocks: [
            {
              type: 'tools',
              title: '工具调用',
              meta: '4 次，已记录审计',
              items: [
                { icon: 'i-file', title: '读取生产慢日志', sub: '权限不足被拒绝，已记录审计', state: 'error', tag: '失败', tone: 'fail' },
                { icon: 'i-file', title: '读取慢日志只读副本', sub: '耗时 8s，命中 6 条慢查询' },
                { icon: 'i-search', title: '执行 EXPLAIN 分析', sub: '耗时 3s，建议 1 个复合索引' },
                { icon: 'i-send', title: '提交迁移脚本 v3', sub: '等 Probe 在 v3 上验证' }
              ]
            }
          ]
        },
        {
          type: 'event', kind: '审计', time: '09:31',
          text: '生产日志权限申请未通过，执行已自动改用只读副本',
          meta: '未授权调用被拒绝，替代方案在授权范围内'
        },
        {
          type: 'msg', author: 'kite', time: '09:33', provenance: 'delegate',
          text: '生产日志核验需要人工完成，我拿不到生产读取权限。按交接规则把 dev-043 交给 林越，上下文和阻塞都写在交接包里。',
          blocks: [
            {
              type: 'handoff',
              id: 'hand-1',
              title: 'dev-043 生产日志核验',
              state: 'pending',
              next: 'kite',
              items: [
                ['交给谁', '林越（真人接管）'],
                ['目标', '用生产日志核对超时分布，补一份证据'],
                ['已完成', '只读副本分析、v3 修复、预发回归'],
                ['剩余', '生产日志核验与截图证据'],
                ['阻塞', '服务账号无生产日志读取权限'],
                ['下一步', '林越 完成后把证据交回 Kite，继续 N3']
              ]
            }
          ]
        },
        {
          type: 'msg', author: 'kite', time: '09:44', provenance: 'delegate',
          text: '索引迁移与连接池调参已提交 v3，本地压测 P95 0.86s。请 Probe 在 v3 上回归，报告单独挂在 qa-051。',
          blocks: [
            {
              type: 'artifacts',
              title: '产物',
              meta: 'v3 已提交',
              items: [
                { name: '索引迁移_20261207.sql', version: 'v3', state: '已提交', tone: 'ok' },
                { name: '连接池配置.json', version: 'v3', state: '已提交', tone: 'ok' },
                { name: '变更说明.md', version: 'v3', state: '已提交', tone: 'ok' }
              ],
              foot: '测试 v3 期间提交 v4 会另起版本记录，不覆盖 v3 的验证结论。'
            }
          ]
        },
        {
          type: 'event', kind: '事件', time: '09:45',
          text: 'dev-042 完成，已唤醒订阅该事件的 Probe',
          meta: '等待 31 分钟后恢复执行，重复事件已去重'
        },
        {
          type: 'msg', author: 'probe', time: '09:58', provenance: 'subscribe',
          text: 'v3 回归 30 分钟：P95 0.82s，P99 1.1s，5xx 为 0。压测报告已提交，qa-051 进入待人工验收。',
          blocks: [
            {
              type: 'artifacts',
              title: '产物',
              meta: 'v3 待验收',
              items: [
                { name: '压测报告.md', version: 'v3', state: '待人工验收', tone: 'wait' }
              ]
            }
          ]
        },
        {
          type: 'msg', author: 'me', time: '10:01',
          text: '@Probe 这轮压测是预发还是生产？'
        },
        {
          type: 'msg', author: 'probe', time: '10:02', provenance: 'at',
          text: '预发环境，基于 v3。生产发布需要 @周岚 授权，我没有生产执行权限。'
        },
        {
          type: 'msg', author: 'zhou', time: '10:03',
          text: '报告我看下，10 分钟后给结论。'
        },
        {
          type: 'msg', author: 'lan', time: '10:05', provenance: 'flow',
          text: '按 N4 门禁，生产发布需要人工审批：灰度 10%、持续 10 分钟，依据是压测报告 v3 和变更说明 v3。',
          blocks: [
            {
              type: 'approval',
              id: 'ap-1',
              title: '生产发布 v3',
              state: 'pending',
              items: [
                ['审批人', '周岚'],
                ['发布范围', '灰度 10%，持续 10 分钟'],
                ['依据版本', '压测报告 v3、变更说明 v3'],
                ['超时升级', '30 分钟后升级给 林越']
              ]
            }
          ]
        },
        {
          type: 'event', kind: '注意力', time: '10:06',
          text: '待办已同步到注意力中心与 Cimi Pack：部署审批',
          meta: '等待 周岚，30 分钟未处理升级给 林越'
        }
      ],
      inspector: {
        goal: '把支付链路 P95 时延压到 1s 以内，恢复双十二前的稳定性。',
        success: [
          { text: '预发压测 P95 ≤ 1s', done: true },
          { text: '生产灰度 10 分钟无 5xx', done: false },
          { text: '周岚 人工验收 v3 产物', done: false }
        ],
        stageNotes: [
          '已锁定验收条件、范围与截止时间。',
          '进行中：v3 已提交，qa-051 等人工验收。',
          '门禁：压测报告 v3 与变更说明齐备后，由 周岚 验收。',
          '门禁：人工审批通过后灰度 10%，10 分钟无 5xx 才继续。',
          '任务结束条件：灰度稳定后生成改进项。'
        ],
        workitems: [
          { id: 'dev-041', title: '定位慢查询与超时原因', owner: 'kite', tag: '已完成', tone: 'ok' },
          { id: 'dev-042', title: '补索引与连接池调优', owner: 'kite', tag: '已完成', tone: 'ok' },
          { id: 'qa-051', title: 'v3 回归压测', owner: 'probe', tag: '待人工验收', tone: 'wait', sub: '依赖 dev-042' }
        ],
        artifacts: [
          { name: '索引迁移_20261207.sql', version: 'v3', state: '已提交', tone: 'ok', workitem: 'dev-042' },
          { name: '连接池配置.json', version: 'v3', state: '已提交', tone: 'ok', workitem: 'dev-042' },
          { name: '变更说明.md', version: 'v3', state: '已提交', tone: 'ok', workitem: 'dev-042' },
          { name: '压测报告.md', version: 'v3', state: '待人工验收', tone: 'wait', workitem: 'qa-051' }
        ],
        events: [
          { time: '10:06', text: '待办同步到注意力中心与 Cimi Pack', src: '同一决定，多入口只处理一次' },
          { time: '10:05', text: 'N4 生产发布进入人工审批', src: '门禁 Hook 校验通过' },
          { time: '09:45', text: 'dev-042 完成事件匹配 Probe 订阅并唤醒', src: '事件引擎，去重后只触发一次' },
          { time: '09:16', text: '3 个工作项创建', src: 'Leader 阿蓝' },
          { time: '09:12', text: '任务由 Cimi Pack 委托创建，v2 快照固定', src: '来源 PRJ-482' }
        ],
        subscriptions: [
          { text: 'Probe 订阅「工作项完成」，条件 dev-042，已触发一次，任务结束后自动清理。' },
          { text: '阿蓝 监听 N4 审批结果，审批通过后自动进入部署阶段。' }
        ],
        runtime: [
          ['并发', '2 / 5'],
          ['活跃执行', '1'],
          ['等待成员', '2'],
          ['本轮消耗', '12.4k tokens']
        ]
      }
    },
    {
      id: 'task-return',
      kind: 'task',
      title: '华东退货归因',
      avatarText: '归',
      status: { text: '等待中', tone: 'wait' },
      preview: 'Atlas：等待「售后工单-华东」只读授权。',
      time: '11:26',
      unread: 1,
      policy: 'leader',
      stageIndex: 0,
      paused: false,
      cancelled: false,
      ownerId: 'yue',
      verifierId: 'zhou',
      config: { team: 'v2', orchestration: 'v3' },
      source: { type: 'discussion', discussionId: 'discussion', messageId: 'msg-8821' },
      due: '12-11 18:00',
      priority: 'P2',
      blocked: '阻塞：等待 周岚 授权「售后工单-华东」只读数据集，其他工作已暂停调度。',
      meta: [
        { label: '团队', value: '交易研发组 v2' },
        { label: '阶段', value: 'N1 意图锁定' },
        { label: '负责人', value: '林越' },
        { label: '关联', value: 'msg-8821' }
      ],
      members: [
        { id: 'atlas', stateText: '等待授权', tone: 'wait', doing: '数据集只读授权未通过', wake: '授权事件通过后自动唤醒' },
        { id: 'ink', stateText: '等待', tone: 'wait', doing: '报告框架已起，等口径确认', wake: '被委派或被 @ 时唤醒' },
        { id: 'lan', stateText: '等待', tone: 'idle', doing: '等数据授权后继续拆解', wake: '未 @ 时由 Leader 响应' },
        { id: 'zhou', stateText: '待授权', tone: 'wait', doing: '处理数据授权申请', wake: '被授权请求唤醒' },
        { id: 'yue', stateText: '负责', tone: 'idle', doing: '关注进度', wake: '人工' }
      ],
      messages: [
        { type: 'day', text: '今天 12月7日' },
        {
          type: 'event', kind: '创建', time: '11:20',
          text: '任务从公共讨论创建，引用 3 条消息',
          meta: '来源 msg-8821，权限按任务重新校验'
        },
        {
          type: 'msg', author: 'yue', time: '11:21',
          text: '查一下华东 11 月退货率环比上涨 4.2pp 的原因，先给证据，别急着下结论。需要什么权限直接说。'
        },
        {
          type: 'msg', author: 'lan', time: '11:22', provenance: 'at',
          text: '收到。验收条件：口径与财报一致；输出 Top 3 原因和证据；全程只读，不改业务系统。Atlas 先拉数，Ink 起草报告框架，两条并行。'
        },
        {
          type: 'msg', author: 'atlas', time: '11:24', provenance: 'delegate',
          text: '需要读取「售后工单-华东」近 90 天数据。当前服务账号没有该数据集权限，已发起只读授权申请。',
          blocks: [
            {
              type: 'waiting',
              id: 'grant-1',
              title: '数据授权',
              state: 'pending',
              items: [
                ['申请人', 'Atlas'],
                ['等待', '周岚'],
                ['范围', '售后工单-华东，只读 90 天'],
                ['原因', '服务账号无该数据集权限']
              ],
              actions: [
                ['approve', '授权只读'],
                ['reject', '拒绝']
              ]
            }
          ]
        },
        {
          type: 'msg', author: 'ink', time: '11:25', provenance: 'delegate',
          text: '报告框架已起好：口径说明、总览、Top 3 归因、证据附录。等数据口径确认后填结论。'
        },
        {
          type: 'event', kind: '阻塞', time: '11:26',
          text: '任务进入等待，Atlas 停止活跃执行，授权通过后自动唤醒',
          meta: '等待不占用执行槽位，也不会持续消耗模型调用'
        }
      ],
      inspector: {
        goal: '定位华东 11 月退货率环比上升 4.2pp 的主要原因，输出可验证的归因报告。',
        success: [
          { text: '口径与财报口径复核一致', done: false },
          { text: 'Top 3 原因附可核对证据', done: false },
          { text: '全程只读，不改动业务系统', done: true }
        ],
        stageNotes: [
          '意图锁定中：等数据授权后确认口径与验收条件。',
          '待开始：数据到位后进入分析。',
          '门禁：口径复核通过后才交付报告。',
          '本任务不需要部署。',
          '报告交付后归档，不保留长期运行。'
        ],
        workitems: [
          { id: 'data-01', title: '拉取华东退货数据', owner: 'atlas', tag: '阻塞', tone: 'fail', sub: '依赖数据授权' },
          { id: 'ana-02', title: '归因分析', owner: 'atlas', tag: '未开始', tone: '', sub: '依赖 data-01' },
          { id: 'rep-03', title: '归因报告起草', owner: 'ink', tag: '未开始', tone: '', sub: '等待口径确认' }
        ],
        artifacts: [],
        events: [
          { time: '11:26', text: '任务进入等待，Atlas 释放执行槽位', src: '等待不是阻塞，授权后自动恢复' },
          { time: '11:24', text: '数据授权申请待 周岚 处理', src: '只读 90 天，服务账号无权限' },
          { time: '11:22', text: 'Leader 拆解 2 条并行工作线', src: '阿蓝' },
          { time: '11:20', text: '任务从公共讨论创建', src: '引用 3 条消息' }
        ],
        subscriptions: [
          { text: 'Atlas 等待数据授权事件，通过后自动恢复，不占用执行槽位。' }
        ],
        runtime: [
          ['并发', '0 / 5'],
          ['活跃执行', '0'],
          ['等待成员', '3'],
          ['本轮消耗', '2.1k tokens']
        ]
      }
    },
    {
      id: 'discussion',
      kind: 'discussion',
      title: '交易研发组',
      avatarText: '组',
      status: { text: '讨论', tone: '' },
      preview: '林越：先不用建任务，等支付超时这个任务收尾。',
      time: '昨天',
      unread: 0,
      policy: 'silent',
      paused: false,
      meta: [
        { label: '成员', value: '6 位' },
        { label: '响应策略', value: '人工静默' },
        { label: '关联任务', value: '2' }
      ],
      members: [
        { id: 'yue', stateText: '空闲', tone: 'idle', doing: '关注两个进行中的任务', wake: '人工' },
        { id: 'zhou', stateText: '空闲', tone: 'idle', doing: '处理两项待审批', wake: '人工' },
        { id: 'lan', stateText: '静默', tone: 'idle', doing: '默认不参与讨论', wake: '@ 或邀请后参与' },
        { id: 'kite', stateText: '静默', tone: 'idle', doing: '无活跃任务会话', wake: '@ 或邀请后参与' },
        { id: 'probe', stateText: '静默', tone: 'idle', doing: '无活跃任务会话', wake: '@ 或邀请后参与' },
        { id: 'atlas', stateText: '静默', tone: 'idle', doing: '等任务授权后恢复', wake: '@ 或邀请后参与' }
      ],
      memberbarNote: 'Agent 默认静默，@ 或邀请后参与',
      messages: [
        { type: 'day', text: '昨天 12月6日' },
        {
          type: 'msg', id: 'msg-8821', author: 'yue', time: '18:40',
          text: '双十二前把支付链路的告警阈值再核一遍，别等出事。'
        },
        {
          type: 'msg', id: 'msg-verify-quote', author: 'zhou', time: '18:40',
          text: '@Probe 请验收这一版，验收标准在值班手册里。'
        },
        {
          type: 'msg', author: 'zhou', time: '18:41',
          text: '我补一下超时告警的看板，顺便把阈值写进值班手册。'
        },
        {
          type: 'msg', id: 'msg-cite', author: 'zhou', time: '18:42',
          text: '@阿蓝 上次发布的回滚脚本还能用吗？'
        },
        {
          type: 'msg', author: 'lan', time: '18:42', provenance: 'at',
          text: '可用。最近一次执行是 11 月 28 日，演练通过。需要我建一个任务跟踪复核吗？',
          blocks: [
            {
              type: 'suggest',
              title: '把这条讨论变成可跟踪的工作',
              items: [
                ['创建任务', '带入选中的消息与附件版本，单独授权'],
                ['关联已有任务', '支付 P95 超时修复 正在处理告警阈值']
              ]
            }
          ]
        },
        {
          type: 'msg', author: 'yue', time: '18:44',
          text: '先不用建任务，等支付超时这个任务收尾后一起做。'
        },
        { type: 'day', text: '今天 12月7日' },
        {
          type: 'event', kind: '关联', time: '10:06',
          text: '本讨论关联的 2 个任务有新进展',
          meta: '支付 P95 超时修复 等待审批；华东退货归因 等待授权'
        }
      ],
      inspector: {
        goal: '让交易链路的开发、测试和验收在同一处闭环。',
        teamRules: [
          '未 @ 时 Agent 不参与讨论，人工静默是默认策略。',
          '从讨论交办任务须确认目标、负责人和验收人。',
          '共享文件只对任务成员可见，讨论不自动继承任务权限。'
        ],
        relatedTasks: [
          { id: 'task-pay', title: '支付 P95 超时修复', state: '进行中', tone: 'run' },
          { id: 'task-return', title: '华东退货归因', state: '等待中', tone: 'wait' }
        ],
        workitems: [],
        artifacts: [],
        events: [
          { time: '10:06', text: '关联任务产生新待办：部署审批、数据授权', src: '注意力中心' },
          { time: '18:44', text: '讨论中未创建任务，等支付任务收尾', src: '林越' },
          { time: '18:42', text: '阿蓝被 @ 唤醒，回答回滚脚本可用性', src: '指定响应' }
        ],
        subscriptions: [
          { text: '公共讨论不注册持久订阅，任务级事件只推给任务成员。' }
        ],
        runtime: [
          ['成员', '6'],
          ['Agent 唤醒', '1 次'],
          ['关联任务', '2']
        ]
      }
    }
  ];

  /* ---------- stage definitions & orchestration presets ---------- */

  function stageDef(code, name, type, participants, gate, gateType, enter, exit, fail, timeout) {
    return {
      code: code,
      name: name,
      type: type,
      participants: participants,
      gate: gate,
      gateType: gateType,
      enter: enter,
      exit: exit,
      fail: fail,
      timeout: timeout,
      note: exit
    };
  }

  const ORCH_PRESETS = [
    {
      id: 'phased',
      name: '阶段化 · N1—N5',
      desc: '研发阶段门模板：每阶段有进入、退出条件与人工门禁',
      stages: [
        stageDef('N1', '意图锁定', '澄清', ['yue', 'zhou', 'lan'], '人工确认', 'human', '需求与验收条件齐备', '负责人确认范围与截止时间', '打回发起人重新澄清', '2 小时升级给 林越'),
        stageDef('N2', '生成—验证', '生成交付', ['lan', 'kite', 'probe'], '自动校验', 'auto', '需求版本已固定', '产物版本与测试证据齐备', '返工至 N2，保留已验证据', '4 小时升级给 阿蓝'),
        stageDef('N3', '交付确认', '评审', ['zhou', 'lan'], '人工审批', 'human', '必要工作项完成', '验收人确认交付并记录版本', '驳回返工至 N2', '1 天升级给 林越'),
        stageDef('N4', '部署执行', '部署执行', ['kite', 'zhou'], '人工审批', 'human', '审批通过且范围明确', '灰度验证通过', '回滚并回到 N2', '30 分钟升级给 林越'),
        stageDef('N5', '持续反馈', '等待事件', ['lan', 'ink'], '事件等待', 'event', '部署稳定并收到反馈', '改进项入库或任务关闭', '转人工收尾', '2 天升级给 林越')
      ]
    },
    {
      id: 'leader',
      name: 'Leader 中心化',
      desc: 'Leader 拆解、分派、汇总，成员在授权范围内直接协作',
      stages: [
        stageDef('S1', '目标确认', '澄清', ['yue', 'lan'], '人工确认', 'human', '目标、范围与截止时间给出', 'Leader 确认验收条件', '打回发起人', '2 小时升级给 林越'),
        stageDef('S2', '拆解与排期', '编排', ['lan'], '自动校验', 'auto', '验收条件确认', '工作项、责任人与依赖明确', '重新拆解', '30 分钟升级给 林越'),
        stageDef('S3', '并行执行', '生成交付', ['kite', 'probe', 'atlas'], '无门禁', 'none', '工作项可执行且依赖满足', '工作项完成或阻塞上报', '重新分派', '4 小时升级给 阿蓝'),
        stageDef('S4', '汇总交付', '评审', ['lan', 'ink'], '自动校验', 'auto', '主要工作项完成', '交付物与摘要齐备', '补充缺漏', '2 小时升级给 阿蓝'),
        stageDef('S5', '人工验收', '人工审批', ['zhou', 'yue'], '人工审批', 'human', '交付已提交', '验收通过或驳回', '驳回返工', '1 天升级给 林越')
      ]
    },
    {
      id: 'roundtable',
      name: '圆桌评审',
      desc: '固定参与者与轮次，先发散再收敛，结论形成任务',
      stages: [
        stageDef('R1', '议题与材料', '澄清', ['yue', 'zhou'], '人工确认', 'human', '议题与材料齐备', '参与者确认议题', '补充材料', '1 小时升级给 林越'),
        stageDef('R2', '第一轮发言', '圆桌讨论', ['lan', 'kite', 'probe'], '无门禁', 'none', '轮次开始', '每位参与者发言一次', '跳过缺席成员', '30 分钟'),
        stageDef('R3', '交叉质询', '圆桌讨论', ['lan', 'kite', 'probe', 'atlas'], '自动校验', 'auto', '第一轮发言完成', '争议点与各自证据明确', '收敛到争议清单', '45 分钟'),
        stageDef('R4', '收敛结论', '评审', ['yue', 'lan'], '人工确认', 'human', '争议已定位', '形成决策记录', '交给负责人裁决', '1 小时升级给 林越'),
        stageDef('R5', '形成任务', '编排', ['lan'], '自动校验', 'auto', '决策记录生成', '任务、负责人与验收人明确', '重新建任务', '30 分钟')
      ]
    },
    {
      id: 'decentral',
      name: '去中心化协作',
      desc: '成员自主认领，依赖与进度公开，按完成条件收口',
      stages: [
        stageDef('D1', '目标广播', '澄清', ['yue', 'lan'], '人工确认', 'human', '目标与成功条件给出', '成员确认目标', '打回发起人', '2 小时'),
        stageDef('D2', '自主认领', '编排', ['lan', 'kite', 'probe', 'atlas', 'ink'], '自动校验', 'auto', '工作项公开', '责任人唯一或显式共同负责', '重新认领', '4 小时'),
        stageDef('D3', '公开进度', '生成交付', ['kite', 'probe', 'atlas', 'ink'], '无门禁', 'none', '认领完成', '依赖与阻塞对全员可见', '升级 Leader', '无固定时限'),
        stageDef('D4', '交叉评审', '评审', ['lan', 'probe', 'ink'], '自动校验', 'auto', '主要工作项完成', '评审意见与证据齐备', '返工', '2 小时'),
        stageDef('D5', '责任收口', '人工审批', ['yue'], '人工审批', 'human', '交付与证据齐备', '负责人确认交付', '驳回返工', '1 天升级给 周岚')
      ]
    },
    {
      id: 'blank',
      name: '空白画布',
      desc: '从零开始，只保留入口与出口的最小校验',
      stages: []
    }
  ];

  const phasedDefaults = ORCH_PRESETS[0].stages;

  conversations.forEach(function (conv) {
    if (conv.kind !== 'task') return;
    conv.stages = phasedDefaults.map(function (stage, index) {
      return Object.assign({}, stage, { note: conv.inspector.stageNotes[index] || stage.exit });
    });
    conv.configVersion = 'v2';
  });

  const orchestration = {
    enabledVersion: 'v3',
    draftVersion: 'v4',
    presetId: 'phased',
    stages: phasedDefaults.map(function (stage) { return Object.assign({}, stage); }),
    enabledStages: phasedDefaults.map(function (stage) { return Object.assign({}, stage); }),
    selected: 0,
    dirty: false,
    generated: false
  };

  /* ---------- audit, archived tasks, artifacts, team ---------- */

  const auditLog = [
    { time: '11:26', actor: 'Atlas', member: 'atlas', action: '申请数据授权', object: '售后工单-华东，只读 90 天', result: '等待 周岚', tone: 'wait' },
    { time: '10:06', actor: '阿蓝', member: 'lan', action: '发起生产发布审批', object: '生产发布 v3', result: '等待 周岚', tone: 'wait' },
    { time: '09:33', actor: 'Kite', member: 'kite', action: '发起工作交接', object: 'dev-043 生产日志核验', result: '等待 林越', tone: 'wait' },
    { time: '09:31', actor: 'Kite', member: 'kite', action: '读取生产慢日志', object: '生产日志', result: '拒绝', tone: 'fail' },
    { time: '09:16', actor: '阿蓝', member: 'lan', action: '创建 3 个工作项', object: 'dev-041 / dev-042 / qa-051', result: '成功', tone: 'ok' },
    { time: '09:12', actor: '林越', member: 'yue', action: '从 Pack 委托任务', object: 'PRJ-482 / 支付 P95 超时修复', result: '成功', tone: 'ok' }
  ];

  const ARCHIVED_TASKS = [
    {
      id: 'arch-1',
      title: '库存接口优化',
      status: '已完成',
      team: '交易研发组 v1',
      stage: '已归档',
      owner: '林越',
      closed: '11-28 17:20',
      goal: '把库存查询接口 P95 压到 300ms 以内，并补齐库存变更事件。',
      success: ['P95 压到 300ms 以内', '库存变更事件接入消息总线', '周岚 验收通过'],
      artifacts: ['库存查询优化说明 v2', '压测报告 v2'],
      decisions: ['11-28 周岚 验收通过，任务归档']
    },
    {
      id: 'arch-2',
      title: '报表口径修复',
      status: '已完成',
      team: '交易研发组 v2',
      stage: '已归档',
      owner: '周岚',
      closed: '12-03 10:12',
      goal: '修复退款口径与财务口径不一致的问题，产出对照说明。',
      success: ['口径与财报复核一致', '对照说明归档'],
      artifacts: ['口径对照说明 v1'],
      decisions: ['12-03 林越 确认交付，任务归档']
    }
  ];

  const ARTIFACTS = [
    {
      id: 'art-index',
      name: '索引迁移_20261207.sql',
      kind: 'SQL',
      taskId: 'task-pay',
      task: '支付 P95 超时修复',
      workitem: 'dev-042',
      version: 'v3',
      state: '已提交',
      tone: 'ok',
      updated: '09:44',
      owner: 'kite',
      access: '任务成员与验收人',
      versions: [
        { version: 'v1', time: '09:22', note: '本地验证，单列索引', preview: '-- v1\nCREATE INDEX idx_orders_merchant ON orders (merchant_id);' },
        { version: 'v2', time: '09:31', note: '改为复合索引，补 created_at', preview: '-- v2\nCREATE INDEX idx_orders_merchant_created\n  ON orders (merchant_id, created_at);' },
        { version: 'v3', time: '09:44', note: '加入并发创建与回滚脚本', preview: '-- v3\nCREATE INDEX CONCURRENTLY idx_orders_merchant_created\n  ON orders (merchant_id, created_at);\n-- rollback\nDROP INDEX CONCURRENTLY idx_orders_merchant_created;' }
      ],
      reviews: [
        { by: 'Probe', text: 'v3 在预发回归通过，P95 0.82s', state: '通过' },
        { by: '周岚', text: '等待生产审批后复核', state: '待审批' }
      ]
    },
    {
      id: 'art-report',
      name: '压测报告.md',
      kind: 'Markdown',
      taskId: 'task-pay',
      task: '支付 P95 超时修复',
      workitem: 'qa-051',
      version: 'v3',
      state: '待人工验收',
      tone: 'wait',
      updated: '09:58',
      owner: 'probe',
      access: '任务成员与验收人',
      versions: [
        { version: 'v2', time: '09:20', note: '针对 v2 的预发压测', preview: '# v2 压测报告\nP95 1.12s，P99 1.6s，5xx 0\n结论：不达标' },
        { version: 'v3', time: '09:58', note: '针对 v3 的回归压测', preview: '# v3 压测报告\nP95 0.82s，P99 1.1s，5xx 0\n环境：预发\n结论：达到验收条件，等待人工验收' }
      ],
      reviews: [
        { by: '阿蓝', text: 'v3 报告与 v3 产物绑定', state: '通过' },
        { by: '周岚', text: '等待验收', state: '待审批' }
      ]
    },
    {
      id: 'art-note',
      name: '变更说明.md',
      kind: 'Markdown',
      taskId: 'task-pay',
      task: '支付 P95 超时修复',
      workitem: 'dev-042',
      version: 'v3',
      state: '已提交',
      tone: 'ok',
      updated: '09:44',
      owner: 'kite',
      access: '任务成员',
      versions: [
        { version: 'v3', time: '09:44', note: '说明索引、连接池与回滚步骤', preview: '# 变更说明 v3\n- 新增复合索引，覆盖 (merchant_id, created_at)\n- 连接池上限从 10 调到 20\n- 回滚：执行迁移脚本中的 rollback 段' }
      ],
      reviews: [{ by: 'Probe', text: '与 v3 产物一致', state: '通过' }]
    },
    {
      id: 'art-pool',
      name: '连接池配置.json',
      kind: 'JSON',
      taskId: 'task-pay',
      task: '支付 P95 超时修复',
      workitem: 'dev-042',
      version: 'v4',
      state: '冲突',
      tone: 'fail',
      updated: '10:20',
      owner: 'kite',
      access: '任务成员',
      conflict: {
        resolved: false,
        left: { label: 'v3 · Kite 提交', lines: ['{', '  "max": 20,', '  "timeout": 800,', '  "idle": 30', '}'] },
        right: { label: 'v4 · 周岚 手动修改', lines: ['{', '  "max": 40,', '  "timeout": 500,', '  "idle": 10', '}'] }
      },
      versions: [
        { version: 'v3', time: '09:44', note: 'Kite 提交', preview: '{\n  "max": 20,\n  "timeout": 800,\n  "idle": 30\n}' },
        { version: 'v4', time: '10:20', note: '外部修改（周岚），未确认来源', preview: '{\n  "max": 40,\n  "timeout": 500,\n  "idle": 10\n}' }
      ],
      reviews: [{ by: '系统', text: '检测到同一文件并发修改，等待人工解决', state: '冲突' }]
    },
    {
      id: 'art-return',
      name: '归因报告草稿.md',
      kind: 'Markdown',
      taskId: 'task-return',
      task: '华东退货归因',
      workitem: 'rep-03',
      version: 'v1',
      state: '草稿',
      tone: '',
      updated: '11:25',
      owner: 'ink',
      access: '任务成员',
      versions: [
        { version: 'v1', time: '11:25', note: '报告框架，占位口径', preview: '# 华东退货归因\n## 口径说明\n（待数据授权后确认）\n## 总览\n## Top 3 归因\n## 证据附录' }
      ],
      reviews: [{ by: '阿蓝', text: '框架可用，等数据口径确认', state: '通过' }]
    }
  ];

  const TEAM = {
    name: '交易研发组',
    version: 'v3',
    resources: [
      { name: '支付慢查询日志', type: '数据集', scope: '只读', state: '已授权', tone: 'ok' },
      { name: '售后工单-华东', type: '数据集', scope: '只读 90 天', state: '待授权', tone: 'wait' },
      { name: '发布流水线', type: '连接器', scope: '预发 + 生产灰度', state: '已授权', tone: 'ok' },
      { name: '飞书研发群', type: '连接器', scope: '发送消息', state: '已授权', tone: 'ok' }
    ],
    memory: [
      { text: '发布前必须跑 P95 压测，压测报告与被验证的产物版本绑定。', source: '11-28 发布复盘', scope: '团队 · 所有任务' },
      { text: '生产日志只读权限需要 周岚 单独授权，Agent 默认没有。', source: '09-31 权限拒绝事件', scope: '任务级' },
      { text: '返工只针对受影响工作项，已验收证据不重做。', source: '12-01 驳回返工记录', scope: '任务级' }
    ],
    versions: [
      { v: 'v1', note: '初版：支付、测试两个 Agent', state: '已归档' },
      { v: 'v2', note: '加入数据 Agent 与人工验收门禁', state: '快照使用中' },
      { v: 'v3', note: '加入生产发布人工审批与预算上限', state: '已启用' }
    ],
    roles: [
      { role: 'Leader / 协调者', who: '阿蓝', discussion: true, task: true, claim: true, approve: false, pause: true, artifact: true, manage: false },
      { role: '业务负责人', who: '林越', discussion: true, task: true, claim: true, approve: true, pause: true, artifact: true, manage: true },
      { role: '验收人', who: '周岚', discussion: true, task: true, claim: true, approve: true, pause: false, artifact: true, manage: false },
      { role: '协作成员', who: 'Kite / Probe / Atlas / Ink', discussion: true, task: true, claim: true, approve: false, pause: false, artifact: true, manage: false },
      { role: '观察者', who: '项目成员', discussion: true, task: false, claim: false, approve: false, pause: false, artifact: false, manage: false }
    ]
  };

  TEAM.memberIds = ['lan', 'kite', 'probe', 'atlas', 'ink', 'yue', 'zhou'];
  TEAM.draftMembers = TEAM.memberIds.slice();
  TEAM.versions.push({ v: 'v4', note: '加入合并工作项与争议裁决规则', state: '待启用' });
  TEAM.projectEnabledVersion = 'v3';

  const PROJECT = {
    id: 'PRJ-482',
    name: '双十二支付稳定性专项',
    ownerId: 'yue',
    status: '进行中',
    enabledTeam: '交易研发组',
    enabledTeamVersion: 'v3',
    authorized: true,
    delegations: []
  };

  const INVITE_POOL = [
    { id: 'pm', note: '已授权 · 产品评审与验收口径', authorized: true },
    { id: 'sec', note: '已授权 · 安全评审与发布检查', authorized: true },
    { id: 'atlas', note: '已在团队 · 数据归因', authorized: true },
    { id: 'probe', note: '已在团队 · 独立测试', authorized: true },
    { id: 'kite', note: '已在团队 · 开发执行', authorized: true },
    { id: 'ink', note: '已在团队 · 文档整理', authorized: true },
    { id: 'chen', note: '已授权 · 只读观察，不可审批', authorized: true },
    { id: 'analyst-x', note: '未授权 Agent，不可选择', authorized: false }
  ];

  const RESOURCES = {};
  TEAM.resources.forEach(function (resource) {
    RESOURCES[resource.name] = {
      name: resource.name,
      type: resource.type,
      scope: resource.scope,
      state: resource.state === '已授权' ? 'granted' : 'pending',
      grantedBy: resource.state === '已授权' ? 'zhou' : null,
      revokedAt: null,
      affectedWorkitems: resource.name === '售后工单-华东' ? ['data-01', 'ana-02'] : [],
      taskIds: resource.name === '售后工单-华东' ? ['task-return'] : ['task-pay']
    };
  });

  /* ---------- shared records after refactor ---------- */

  const WORKITEMS = {};
  const DECISIONS = {};
  const DELIVERIES = {};
  const VERIFICATIONS = {};
  const REWORK_ROUNDS = {};
  const EXTERNAL_OPS = {};
  const RESOURCE_EVENTS = [];

  const WORKITEM_DEP_MAP = {
    'qa-051': ['dev-042'],
    'data-01': ['售后工单-华东'],
    'ana-02': ['data-01'],
    'rep-03': ['ana-02']
  };

  conversations.forEach(function (conv) {
    if (conv.kind !== 'task') return;
    (conv.inspector.workitems || []).forEach(function (item) {
      WORKITEMS[item.id] = {
        id: item.id,
        taskId: conv.id,
        title: item.title,
        kind: 'work',
        assigneeId: item.owner,
        verifierId: conv.verifierId,
        status: item.tag,
        tone: item.tone || '',
        deps: WORKITEM_DEP_MAP[item.id] || [],
        blockedReason: item.tag === '阻塞' ? '等待数据授权' : '',
        source: 'leader-decompose',
        createdAt: '09:16',
        notes: item.sub || ''
      };
    });
    conv.inspector.workitems = conv.inspector.workitems.map(function (item) { return item.id; });
    conv.inspector.artifacts = (conv.inspector.artifacts || []).map(function (item) { return item.name; });
  });

  WORKITEMS['dev-043'] = {
    id: 'dev-043',
    taskId: 'task-pay',
    title: '生产日志核验',
    kind: 'handoff',
    assigneeId: 'kite',
    verifierId: 'probe',
    status: '待交接',
    tone: 'wait',
    deps: [],
    blockedReason: '服务账号无生产日志读取权限',
    source: 'handoff',
    createdAt: '09:33',
    notes: '交接给 林越 后完成'
  };

  conversations.forEach(function (conv) {
    (conv.messages || []).forEach(function (message, messageIndex) {
      (message.blocks || []).forEach(function (block) {
        if (!block.id || ['approval', 'waiting', 'handoff'].indexOf(block.type) < 0) return;
        const record = {
          id: block.id,
          taskId: conv.id,
          messageIndex: messageIndex,
          kind: block.type === 'approval' ? 'release-approval' : block.type === 'waiting' ? 'data-authorization' : 'handoff',
          title: block.title,
          state: block.state || 'pending',
          items: block.items || [],
          waitingFor: block.type === 'handoff' ? ['yue'] : ['zhou'],
          eligible: block.type === 'handoff' ? ['yue'] : ['zhou'],
          due: block.type === 'handoff' ? '11:33' : block.type === 'approval' ? '10:35' : '12:26',
          escalatedTo: 'yue',
          targetVersion: block.type === 'handoff' ? 'dev-043' : block.type === 'approval' ? 'v3' : '售后工单-华东 只读 90 天',
          basis: block.type === 'approval'
            ? ['压测报告 v3', '变更说明 v3']
            : block.type === 'handoff'
              ? ['交接包 dev-043', '权限拒绝审计 09:31']
              : ['服务账号无数据集权限', '只读 90 天'],
          decidedBy: null,
          decidedAt: null,
          outcome: null,
          reason: null,
          affectedWorkitems: block.type === 'waiting' ? ['data-01', 'ana-02'] : block.type === 'handoff' ? ['dev-043'] : ['qa-051'],
          reassignedTo: null,
          escalatedAt: null,
          decisionScope: block.type === 'approval' ? '团队验收 / 生产发布' : block.type === 'handoff' ? '工作项执行责任' : '资源授权'
        };
        DECISIONS[record.id] = record;
        block.recordId = record.id;
      });
    });
  });

  function taskById(id) {
    return conversations.find(function (conv) { return conv.id === id; }) || null;
  }

  function workitemsOf(taskId) {
    return Object.keys(WORKITEMS).map(function (id) { return WORKITEMS[id]; }).filter(function (item) { return item.taskId === taskId; });
  }

  function artifactsOf(taskId) {
    return ARTIFACTS.filter(function (artifact) { return artifact.taskId === taskId; });
  }

  function decisionsOf(taskId) {
    return Object.keys(DECISIONS).map(function (id) { return DECISIONS[id]; }).filter(function (record) { return record.taskId === taskId; });
  }

  function artifactByName(name) {
    return ARTIFACTS.find(function (artifact) { return artifact.name === name; }) || null;
  }

  function setArtifactState(artifact, state, tone) {
    if (!artifact) return;
    artifact.state = state;
    artifact.tone = tone || '';
  }

  function memberName(id) {
    return MEMBERS[id] ? MEMBERS[id].name : id;
  }

  function eligibleNames(record) {
    return (record.eligible || []).map(memberName).join('、');
  }

  function canDecide(record) {
    return !!record && (record.eligible || []).indexOf(state.identity) >= 0;
  }

  function decisionHandler(record) {
    return record.waitingFor && record.waitingFor.length ? record.waitingFor[0] : (record.eligible || [])[0];
  }

  const state = {
    activeId: 'task-pay',
    tab: 'overview',
    search: '',
    typingConv: null,
    msgSeq: 0,
    view: 'chat',
    identity: 'yue',
    quote: null,
    taskSelected: 'task-pay',
    taskFilter: 'all',
    artifactSelected: 'art-index',
    artifactVersion: 2,
    attentionTab: 'pending',
    budget: { tokensUsed: 34.6, tokensLimit: 120, concurrency: 2, concurrencyLimit: 5, durationUsed: '3h 12m', durationLimit: '8h' },
    subs: [
      { text: 'Probe · 工作项完成（dev-042）', state: '已触发一次', enabled: true },
      { text: '阿蓝 · N4 审批结果', state: '生效中', enabled: true },
      { text: 'Ink · 报告口径确认', state: '生效中', enabled: false }
    ],
    anomalies: [
      { title: '生产日志读取被拒绝', detail: 'Kite 无生产日志权限，已改用只读副本并记录审计', level: 'warn', time: '09:31' },
      { title: '成员等待超过 2 小时', detail: '华东退货归因等待数据授权，等待不占执行槽位', level: 'wait', time: '11:26' },
      { title: '重复事件已去重', detail: 'dev-042 完成事件收到 2 次，仅唤醒 1 次', level: 'ok', time: '09:45' }
    ]
  };

  /* ---------- helpers ---------- */

  const $ = (sel, root) => (root || document).querySelector(sel);
  const $$ = (sel, root) => Array.from((root || document).querySelectorAll(sel));

  function esc(value) {
    return String(value == null ? '' : value).replace(/[&<>"']/g, function (ch) {
      return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[ch];
    });
  }

  function icon(name, cls) {
    return '<svg class="' + (cls || '') + '" aria-hidden="true"><use href="#' + name + '"/></svg>';
  }

  function avatar(memberId, extraClass) {
    const m = MEMBERS[memberId];
    if (!m) return '';
    return '<span class="avatar tint-' + m.tint + (extraClass ? ' ' + extraClass : '') + '" aria-hidden="true">' + esc(m.short) + '</span>';
  }

  function activeConv() {
    return conversations.find(function (c) { return c.id === state.activeId; }) || conversations[0];
  }

  function memberOf(conv, id) {
    return conv.members.find(function (m) { return m.id === id; });
  }

  /* ---------- task roles, config snapshot, derived member state ---------- */

  function taskMemberIds(conv) {
    const ids = [];
    const push = function (id) {
      if (id && MEMBERS[id] && ids.indexOf(id) < 0) ids.push(id);
    };
    push(conv.ownerId);
    push(conv.verifierId);
    workitemsOf(conv.id).forEach(function (item) { push(item.assigneeId); });
    conv.members.forEach(function (member) { push(member.id); });
    if (conv.kind === 'task' && conv.stages && conv.stages.length) {
      conv.stages[conv.stageIndex || 0].participants.forEach(push);
    }
    return ids;
  }

  function memberRoleLabel(conv, id) {
    if (id === conv.ownerId) return '业务负责人';
    if (id === conv.verifierId) return '验收人';
    if (id === 'lan') return 'Leader Agent';
    return MEMBERS[id] ? MEMBERS[id].role : '成员';
  }

  function activeWorkitemFor(conv, id) {
    return workitemsOf(conv.id).find(function (item) {
      return item.assigneeId === id && ['进行中', '待交接', '返工中', '待验收'].indexOf(item.status) >= 0;
    });
  }

  function effectiveMemberState(conv, id) {
    const base = memberOf(conv, id);
    if (conv.cancelled) {
      return { stateText: '已停止', tone: 'idle', doing: '任务已取消，等待收尾确认', wake: base ? base.wake : '人工' };
    }
    if (conv.paused) {
      return { stateText: '已暂停', tone: 'wait', doing: '暂停中，不派发新工作', wake: base ? base.wake : '人工' };
    }
    const waiting = decisionsOf(conv.id).filter(function (record) {
      return record.state === 'pending' && record.waitingFor.indexOf(id) >= 0;
    });
    if (waiting.length) {
      return {
        stateText: '待处理',
        tone: 'wait',
        doing: waiting[0].title + '（等待 ' + memberName(id) + '）',
        wake: '被审批/授权/交接请求唤醒'
      };
    }
    const active = activeWorkitemFor(conv, id);
    if (active) {
      const tone = active.status === '待交接' || active.status === '返工中' ? 'wait' : 'work';
      return { stateText: active.status, tone: tone, doing: active.title, wake: '被委派、被 @ 或订阅事件唤醒' };
    }
    const failed = workitemsOf(conv.id).find(function (item) { return item.assigneeId === id && item.status === '失败'; });
    if (failed) return { stateText: '失败', tone: 'wait', doing: failed.title + ' 执行失败', wake: '人工恢复或重试' };
    const done = workitemsOf(conv.id).filter(function (item) { return item.assigneeId === id && item.status === '已完成'; });
    if (done.length) return { stateText: '已完成', tone: 'ok', doing: '已完成 ' + done.length + ' 个工作项', wake: base ? base.wake : '人工' };
    if (base) return base;
    return { stateText: '空闲', tone: 'idle', doing: '当前无指派工作', wake: '人工' };
  }

  function currentExecutor(conv) {
    const active = workitemsOf(conv.id).filter(function (item) { return ['进行中', '待交接', '返工中'].indexOf(item.status) >= 0; });
    if (!active.length) return conv.ownerId ? memberName(conv.ownerId) : '—';
    return active.map(function (item) { return memberName(item.assigneeId); }).filter(function (name, index, arr) { return arr.indexOf(name) === index; }).join('、');
  }

  function configLabel(conv) {
    if (!conv.config) return '团队 v2 / 编排 v3';
    return '团队 ' + conv.config.team + ' / 编排 ' + conv.config.orchestration;
  }

  function taskMetaItems(conv) {
    if (conv.kind !== 'task') return conv.meta;
    const stage = conv.stages && conv.stages.length ? conv.stages[conv.stageIndex || 0] : null;
    return [
      { label: '团队', value: conv.config ? conv.config.team : 'v2' },
      { label: '编排', value: conv.config ? conv.config.orchestration : 'v3' },
      { label: '阶段', value: stage ? stage.code + ' ' + stage.name : '轻量协作（无阶段）' },
      { label: '负责人', value: memberName(conv.ownerId) },
      { label: '验收人', value: memberName(conv.verifierId) },
      { label: '当前执行', value: currentExecutor(conv) }
    ];
  }

  function nowLabel() {
    const h = Math.floor(demoClock / 60) % 24;
    const m = demoClock % 60;
    demoClock += 1;
    return String(h).padStart(2, '0') + ':' + String(m).padStart(2, '0');
  }

  let demoClock = 11 * 60 + 30;

  function toast(text) {
    const box = $('#toasts');
    const node = document.createElement('div');
    node.className = 'toast';
    node.textContent = text;
    box.appendChild(node);
    window.setTimeout(function () {
      node.remove();
    }, 3200);
  }

  function markupMentions(text) {
    return esc(text).replace(/@([\u4e00-\u9fa5A-Za-z0-9_]+)/g, '<span class="mention">@$1</span>');
  }

  function provenanceTag(key) {
    const p = PROVENANCE[key];
    if (!p) return '';
    return '<span class="wake-tag">' + icon(p.icon) + esc(p.label) + '</span>';
  }

  /* ---------- rendering: conversation list ---------- */

  function renderChannels() {
    const q = state.search.trim().toLowerCase();
    const list = conversations.filter(function (c) {
      if (!q) return true;
      const hay = [c.title, c.preview].concat(c.members.map(function (m) { return MEMBERS[m.id].name; })).join(' ').toLowerCase();
      return hay.indexOf(q) >= 0;
    });

    const tasks = list.filter(function (c) { return c.kind === 'task'; });
    const talks = list.filter(function (c) { return c.kind === 'discussion'; });

    let html = '';
    if (tasks.length) {
      html += '<div class="list-label">任务会话 <span>' + tasks.length + '</span></div>';
      html += tasks.map(channelRow).join('');
    }
    if (talks.length) {
      html += '<div class="list-label">团队讨论 <span>' + talks.length + '</span></div>';
      html += talks.map(channelRow).join('');
    }
    if (!list.length) {
      html += '<div class="empty"><b>没有匹配的会话</b><p>换个关键词，或清空搜索回到全部会话。</p></div>';
    }
    $('#channel-list').innerHTML = html;
    updateAttention();
  }

  function channelRow(conv) {
    const active = conv.id === state.activeId ? ' is-active' : '';
    const stateTone = conv.status.tone ? ' is-' + conv.status.tone : '';
    const team = conv.kind === 'discussion' ? ' team' : '';
    const unread = conv.unread ? '<span class="unread">' + conv.unread + '</span>' : '';
    const titleExtra = conv.kind === 'discussion' ? '<span class="tag">公共讨论</span>' : '';
    return (
      '<button class="channel' + active + '" type="button" data-conv="' + conv.id + '"' + (active ? ' aria-current="true"' : '') + '>' +
        '<span class="channel-avatar' + team + '" aria-hidden="true">' + esc(conv.avatarText) + '</span>' +
        '<span class="channel-main">' +
          '<span class="channel-title"><span>' + esc(conv.title) + '</span>' + titleExtra + '</span>' +
          '<span class="channel-preview">' + esc(conv.preview) + '</span>' +
        '</span>' +
        '<span class="channel-side">' +
          '<span class="channel-time">' + esc(conv.time) + '</span>' +
          '<span class="channel-flags">' + unread +
            '<span class="channel-state' + stateTone + '">' + esc(conv.status.text) + '</span>' +
          '</span>' +
        '</span>' +
      '</button>'
    );
  }

  /* ---------- rendering: thread ---------- */

  function renderThread() {
    const conv = activeConv();

    $('#thread-title').textContent = conv.title;
    const status = $('#thread-status');
    status.textContent = conv.cancelled ? '已取消' : conv.paused ? '已暂停' : conv.status.text;
    const statusTone = conv.cancelled ? 'fail' : conv.paused ? 'wait' : conv.status.tone;
    status.className = 'pill' + (statusTone ? ' pill-' + statusTone : '');

    $('#thread-meta').innerHTML = taskMetaItems(conv).map(function (item) {
      return '<span class="meta-item">' + esc(item.label) + ' <b>' + esc(item.value) + '</b></span>';
    }).join('');

    const input = $('#input');
    input.value = '';
    input.style.height = 'auto';
    $('#send').disabled = true;
    state.quote = null;
    renderQuoteBar();
    input.placeholder = conv.kind === 'discussion'
      ? '回复 交易研发组，@ 成员可定向邀请'
      : '回复 ' + conv.title + '，@ 成员可定向唤醒';

    renderMemberbar(conv);
    renderBanners(conv);
    renderMessages(conv);
    renderPolicy(conv);

    $('#pause-btn').disabled = conv.kind !== 'task';
    $('#pause-btn').setAttribute('aria-label', conv.paused ? '恢复任务' : '暂停任务');
    $('#pause-btn').title = conv.paused ? '恢复任务' : '暂停任务';
    $('#pause-icon').innerHTML = '<use href="#' + (conv.paused ? 'i-play' : 'i-pause') + '"/>';

    $('#thread-scroll').scrollTop = $('#thread-scroll').scrollHeight;
  }

  function renderMemberbar(conv) {
    if (conv.kind === 'discussion') {
      let html = conv.members.map(function (member) {
        const m = MEMBERS[member.id];
        return (
          '<button class="member" type="button" data-mention="' + esc(m.name) + '" title="' + esc(m.name + '：' + member.doing) + '">' +
            avatar(member.id) + '<span class="member-name">' + esc(m.name) + '</span>' +
          '</button>'
        );
      }).join('');
      if (conv.memberbarNote) html += '<span class="memberbar-note">' + esc(conv.memberbarNote) + '</span>';
      $('#memberbar').innerHTML = html;
      return;
    }
    const ids = taskMemberIds(conv);
    const html = ids.map(function (id) {
      const member = effectiveMemberState(conv, id);
      const m = MEMBERS[id];
      return (
        '<button class="member" type="button" data-member="' + esc(id) + '" title="' + esc(memberName(id) + ' · ' + memberRoleLabel(conv, id) + '：' + member.doing) + '">' +
          avatar(id) +
          '<span class="member-name">' + esc(m.name) + '</span>' +
          '<span class="member-state ' + member.tone + '">' + esc(member.stateText) + '</span>' +
        '</button>'
      );
    }).join('');
    $('#memberbar').innerHTML = html;
  }

  function renderBanners(conv) {
    let html = '';
    if (conv.cancelled) {
      html += '<div class="banner">' + icon('i-x') +
        '<span>任务已取消：停止派发新工作，已完成结果保留；在途外部操作等待人工核实。</span>' +
        '<button class="btn-ghost" type="button" data-flow-action="control.open">查看执行控制</button></div>';
    } else if (conv.blocked && !conv.paused) {
      html += '<div class="banner">' + icon('i-lock') + '<span>' + esc(conv.blocked) + '</span>' +
        '<button class="btn-ghost" type="button" data-flow-action="control.open">执行控制</button></div>';
    } else if (conv.paused) {
      html += '<div class="banner">' + icon('i-pause') +
        '<span>任务已暂停：新的工作项不会调度，在途操作 1 项（Kite 收尾），恢复时重新校验权限与事件条件。</span>' +
        '<button class="btn-ghost" type="button" data-resume="1">恢复任务</button></div>';
    }
    $('#thread-banners').innerHTML = html;
  }

  function renderMessages(conv) {
    const html = conv.messages.map(function (item, index) {
      if (item.type === 'day') return '<div class="day"><span>' + esc(item.text) + '</span></div>';
      if (item.type === 'event') return renderEvent(item);
      return renderMessage(conv, item, index);
    }).join('');
    $('#messages').innerHTML = html;
  }

  function renderEvent(item) {
    return (
      '<div class="event">' +
        '<span class="event-icon">' + icon('i-info') + '</span>' +
        '<div class="event-body">' +
          '<span class="event-kind">' + esc(item.kind) + '</span>' +
          '<p>' + esc(item.text) + '</p>' +
          (item.meta ? '<span class="event-meta">' + esc(item.meta) + '</span>' : '') +
          '<time>' + esc(item.time) + '</time>' +
        '</div>' +
      '</div>'
    );
  }

  function renderMessage(conv, item, index) {
    const isMe = item.author === 'me';
    const member = isMe ? null : MEMBERS[item.author];
    const name = isMe ? '我' : member.name;
    const role = isMe ? '' : member.role;

    const head =
      '<div class="msg-head">' +
        '<span class="msg-name">' + esc(name) + '</span>' +
        (role ? '<span class="msg-role">' + esc(role) + '</span>' : '') +
        (!isMe && item.provenance ? provenanceTag(item.provenance) : '') +
        '<time>' + esc(item.time) + '</time>' +
      '</div>';

    const actions =
      '<div class="msg-actions">' +
        '<button type="button" data-quote-message="' + index + '">引用</button>' +
        (!isMe ? '<button type="button" data-mention="' + esc(name) + '">@</button>' : '') +
        '<button type="button" data-task-from="' + index + '">交办</button>' +
      '</div>';

    const quoteHtml = item.quote
      ? '<div class="message-quote"><b>' + esc(item.quote.author) + ' 引用 ' + esc(item.quote.time || '') + '</b>' + esc(item.quote.text) + '</div>'
      : '';

    const refs = item.taskRefs && item.taskRefs.length
      ? '<div class="task-refs"><div class="task-refs-label">原消息关联的 ' + item.taskRefs.length + ' 项工作</div>' +
        item.taskRefs.map(function (ref) {
          const target = taskById(ref.taskId);
          const denied = ref.restricted && state.identity === 'observer';
          const tone = target ? (target.status.tone ? 'tag-' + target.status.tone : '') : '';
          return '<button class="task-ref' + (denied ? ' is-denied' : '') + '" type="button" data-flow-action="taskref.open" data-target="' + esc(ref.taskId) + '">' +
            icon('i-tasks') +
            '<span>' + esc(denied ? '无权查看该任务' : (target ? target.title : ref.title)) + '</span>' +
            '<small>' + (denied ? '权限不足' : (target ? target.status.text : '已归档')) + '</small>' +
            (denied ? '' : '<span class="tag ' + tone + '">' + esc(ref.relation || '来自本消息') + '</span>') +
          '</button>';
        }).join('') + '</div>'
      : '';

    const body =
      (isMe
        ? '<div class="bubble">' + quoteHtml + markupMentions(item.text) + '</div>'
        : '<div class="msg-text">' + quoteHtml + markupMentions(item.text) + '</div>') +
      refs +
      (item.blocks ? item.blocks.map(renderBlock).join('') : '') +
      (isMe && item.receipt ? '<p class="receipt">' + esc(item.receipt) + '</p>' : '') +
      actions;

    if (isMe) {
      return '<article class="msg msg-out"' + (item.id ? ' id="' + esc(item.id) + '"' : '') + '>' + '<div class="msg-body">' + head + body + '</div></article>';
    }
    return (
      '<article class="msg"' + (item.id ? ' id="' + esc(item.id) + '"' : '') + '>' +
        avatar(item.author) +
        '<div class="msg-body">' + head + body + '</div>' +
      '</article>'
    );
  }

  function renderBlock(block) {
    if (block.type === 'subtasks') {
      return (
        '<section class="block">' +
          '<header class="block-head">' + icon('i-tasks') +
            '<span class="block-title">' + esc(block.title) + '</span>' +
            '<span class="block-meta">' + esc(block.meta) + '</span>' +
          '</header>' +
          '<div class="block-body">' + block.items.map(function (w) {
            return (
              '<div class="row">' +
                '<span class="id">' + esc(w.id) + '</span>' +
                '<div class="row-main">' +
                  '<div class="row-title">' + esc(w.title) + '</div>' +
                  (w.sub ? '<div class="row-sub">' + esc(w.sub) + '</div>' : '') +
                '</div>' +
                '<span class="owner">' + avatar(w.owner) + esc(MEMBERS[w.owner].name) + '</span>' +
                '<span class="tag ' + (w.tone ? 'tag-' + w.tone : '') + '">' + esc(w.tag) + '</span>' +
              '</div>'
            );
          }).join('') + '</div>' +
        '</section>'
      );
    }

    if (block.type === 'tools') {
      return (
        '<section class="block">' +
          '<header class="block-head">' + icon('i-shield') +
            '<span class="block-title">' + esc(block.title) + '</span>' +
            '<span class="block-meta">' + esc(block.meta) + '</span>' +
          '</header>' +
          '<div class="block-body">' + block.items.map(function (t) {
            return (
              '<div class="row' + (t.state === 'error' ? ' is-error' : '') + '">' +
                icon(t.icon || 'i-file') +
                '<div class="row-main">' +
                  '<div class="row-title">' + esc(t.title) + '</div>' +
                  '<div class="row-sub">' + esc(t.sub) + '</div>' +
                '</div>' +
                (t.tag ? '<span class="tag ' + (t.tone ? 'tag-' + t.tone : '') + '">' + esc(t.tag) + '</span>' : '') +
              '</div>'
            );
          }).join('') + '</div>' +
          '<footer class="block-foot">' + icon('i-check') + '<span>每次工具调用都带执行身份与授权来源，可在审计里回查。</span></footer>' +
        '</section>'
      );
    }

    if (block.type === 'artifacts') {
      return (
        '<section class="block">' +
          '<header class="block-head">' + icon('i-box') +
            '<span class="block-title">' + esc(block.title) + '</span>' +
            '<span class="block-meta">' + esc(block.meta) + '</span>' +
          '</header>' +
          '<div class="block-body">' + block.items.map(function (a) {
            return (
              '<div class="row">' +
                icon('i-file') +
                '<div class="row-main">' +
                  '<div class="row-title">' + esc(a.name) + '</div>' +
                  '<div class="row-sub">版本 ' + esc(a.version) + '</div>' +
                '</div>' +
                '<span class="tag ' + (a.tone ? 'tag-' + a.tone : '') + '">' + esc(a.state) + '</span>' +
              '</div>'
            );
          }).join('') + '</div>' +
          (block.foot ? '<footer class="block-foot">' + icon('i-info') + '<span>' + esc(block.foot) + '</span></footer>' : '') +
        '</section>'
      );
    }

    if (block.type === 'approval' || block.type === 'waiting' || block.type === 'handoff' || block.type === 'decision' || block.type === 'record') {
      return renderDecision(block);
    }

    if (block.type === 'suggest') {
      return (
        '<section class="block">' +
          '<header class="block-head">' + icon('i-tasks') +
            '<span class="block-title">' + esc(block.title) + '</span>' +
          '</header>' +
          '<div class="block-body">' + block.items.map(function (item, i) {
            return (
              '<div class="row">' +
                icon(i === 0 ? 'i-plus' : 'i-link') +
                '<div class="row-main">' +
                  '<div class="row-title">' + esc(item[0]) + '</div>' +
                  '<div class="row-sub">' + esc(item[1]) + '</div>' +
                '</div>' +
                '<button class="' + (i === 0 ? 'btn-primary' : 'btn-ghost') + '" type="button" data-flow-action="task.fromMessage" data-target="' + esc(item[0]) + '">' +
                  (i === 0 ? '创建' : '关联') +
                '</button>' +
              '</div>'
            );
          }).join('') + '</div>' +
        '</section>'
      );
    }

    if (block.type === 'evidence') {
      return (
        '<section class="block">' +
          '<header class="block-head">' + icon('i-search') +
            '<span class="block-title">' + esc(block.title) + '</span>' +
            '<span class="block-meta">' + esc(block.meta || '') + '</span>' +
          '</header>' +
          '<div class="block-body"><div class="evidence-grid">' + (block.items || []).map(function (item) {
            return '<div class="evidence-card"><b>' + esc(item.label) + '</b><p>' + esc(item.text) + '</p>' +
              '<small>' + esc(item.source || '') + ' · ' + esc(item.version || '') + '</small></div>';
          }).join('') + '</div></div>' +
        '</section>'
      );
    }

    return '';
  }

  function renderDecision(block) {
    const record = block.id ? DECISIONS[block.id] : null;
    if (record) return renderDecisionCard(record);
    return '';
  }

  function renderDecisionCard(record) {
    const pending = record.state === 'pending';
    const approved = ['approved', 'granted', 'accepted', 'passed'].indexOf(record.state) >= 0;
    const label = record.kind === 'release-approval'
      ? '审批'
      : record.kind === 'data-authorization'
        ? '授权'
        : record.kind === 'handoff'
          ? '交接'
          : record.kind === 'verification'
            ? '定向验证'
            : record.kind === 'adjudication'
              ? '争议裁决'
              : record.kind === 'merge'
                ? '合并确认'
                : record.kind === 'pack-acceptance'
                  ? '业务验收'
                  : record.kind === 'late-result'
                    ? '迟到结果复核'
                    : '处理';
    const title = pending ? '等待' + label : label + '结果';
    const handler = record.reassignedTo || decisionHandler(record);
    const can = canDecide(record);
    const cls = !pending && approved ? ' is-approved' : !pending ? ' is-rejected' : '';
    const positiveLabel = record.kind === 'handoff'
      ? '接受交接'
      : record.kind === 'data-authorization'
        ? '授权只读'
        : record.kind === 'adjudication'
          ? '作出裁决'
          : record.kind === 'verification'
            ? '开始验证'
            : record.kind === 'pack-acceptance'
              ? '通过业务验收'
              : record.kind === 'late-result'
                ? '复核并隔离'
                : '批准发布';
    const negativeLabel = record.kind === 'handoff'
      ? '拒绝交接'
      : record.kind === 'adjudication'
        ? '退回补充证据'
        : record.kind === 'verification'
          ? '暂停验证'
          : record.kind === 'pack-acceptance'
            ? '驳回交付'
            : record.kind === 'late-result'
              ? '退回补充说明'
              : '驳回返工';

    let actions = '';
    if (pending) {
      if (can) {
        actions =
          '<div class="block-actions">' +
            '<button class="btn-primary" type="button" data-decide="approve" data-decision="' + esc(record.id) + '">' +
              esc(positiveLabel) +
            '</button>' +
            '<button class="btn-ghost" type="button" data-decide="reject" data-decision="' + esc(record.id) + '">' +
              esc(negativeLabel) +
            '</button>' +
            '<button class="btn-ghost" type="button" data-flow-action="decision.transfer" data-target="' + esc(record.id) + '">转派</button>' +
            '<button class="btn-ghost" type="button" data-flow-action="decision.escalate" data-target="' + esc(record.id) + '">模拟超时</button>' +
          '</div>';
      } else {
        actions =
          '<div class="block-actions">' +
            '<span class="record-note is-warn" style="flex:1">' + icon('i-lock') +
              '<span>只有 ' + esc(eligibleNames(record)) + ' 可以处理。当前身份：' + esc(memberName(state.identity)) + '</span>' +
            '</span>' +
            '<button class="btn-ghost" type="button" data-flow-action="identity.open">切换身份</button>' +
            '<button class="btn-ghost" type="button" data-flow-action="decision.transfer" data-target="' + esc(record.id) + '">转派</button>' +
          '</div>';
      }
    } else {
      actions =
        '<div class="decision' + (approved ? '' : ' is-rejected') + '">' +
          icon(approved ? 'i-check' : 'i-x') +
          '<span>' + esc(record.decidedBy ? memberName(record.decidedBy) : '处理人') + ' ' +
            esc(record.outcome || (approved ? '已通过' : '已驳回')) +
            (record.decidedAt ? '（' + esc(record.decidedAt) + '）' : '') +
            (record.reason ? '：' + esc(record.reason) : '') +
          '</span>' +
        '</div>';
    }

    const statusPill = pending
      ? '<span class="pill pill-wait">' + esc(handler ? memberName(handler) : '待处理') + '</span>'
      : '<span class="pill ' + (approved ? 'pill-ok' : 'pill-fail') + '">' + (approved ? '已通过' : '已驳回') + '</span>';

    return (
      '<section class="block block-approval' + cls + '" id="' + esc(record.id) + '">' +
        '<header class="block-head">' + icon(record.kind === 'handoff' ? 'i-users' : record.kind === 'data-authorization' ? 'i-lock' : 'i-shield') +
          '<span class="block-title">' + esc(title) + '</span>' +
          '<span class="pill">' + esc(record.title) + '</span>' + statusPill +
        '</header>' +
        '<dl class="kv">' +
          '<dt>针对版本</dt><dd>' + esc(record.targetVersion || '—') + '</dd>' +
          '<dt>依据</dt><dd>' + esc((record.basis || []).join('、') || '—') + '</dd>' +
          '<dt>可处理人</dt><dd>' + esc(eligibleNames(record)) + (record.reassignedTo ? '（已转派给 ' + esc(memberName(record.reassignedTo)) + '）' : '') + '</dd>' +
          '<dt>超时升级</dt><dd>' + esc((record.escalatedTo ? memberName(record.escalatedTo) : '—') + (record.escalatedAt ? '（' + record.escalatedAt + ' 已升级）' : '')) + '</dd>' +
          '<dt>涉及工作项</dt><dd>' + esc((record.affectedWorkitems || []).join('、') || '—') + '</dd>' +
          '<dt>记录</dt><dd>' + esc(record.id) + ' · ' + esc(record.decisionScope || label) + '</dd>' +
        '</dl>' +
        actions +
      '</section>'
    );
  }

  /* ---------- inspector ---------- */

  function renderInspector() {
    const conv = activeConv();
    const tabs = $$('.inspector-tabs button');
    tabs.forEach(function (btn) {
      btn.setAttribute('aria-selected', String(btn.dataset.tab === state.tab));
    });

    if (state.tab === 'overview') {
      $('#inspector-body').innerHTML = conv.kind === 'task' ? taskOverview(conv) : discussionOverview(conv);
      return;
    }
    if (state.tab === 'members') {
      $('#inspector-body').innerHTML = membersPanelV2(conv);
      return;
    }
    if (state.tab === 'artifacts') {
      $('#inspector-body').innerHTML = artifactsPanelV2(conv);
      return;
    }
    $('#inspector-body').innerHTML = eventsPanel(conv);
  }

  function taskOverview(conv) {
    const ins = conv.inspector;
    const pending = pendingDecisions(conv);
    const hasStages = conv.stages && conv.stages.length > 0;
    const stages = hasStages ? conv.stages.map(function (stage, index) {
      const cls = index < conv.stageIndex ? ' is-done' : index === conv.stageIndex ? ' is-current' : '';
      return (
        '<button class="stage' + cls + '" type="button" data-stage="' + index + '"' +
          (index === conv.stageIndex ? ' aria-current="step"' : '') + '>' +
          '<b>' + esc(stage.code) + '</b><span>' + esc(stage.name) + '</span>' +
        '</button>'
      );
    }).join('') : '';
    const currentStage = hasStages ? (conv.stages[conv.stageIndex] || conv.stages[0]) : null;
    const workitems = workitemsOf(conv.id);

    const todos = pending.length
      ? pending.map(function (record) {
        const label = record.kind === 'release-approval' ? '待审批'
          : record.kind === 'handoff' ? '待交接'
            : record.kind === 'data-authorization' ? '待授权'
              : record.kind === 'verification' ? '待验证'
                : record.kind === 'adjudication' ? '待裁决' : '待处理';
        const handler = record.reassignedTo || decisionHandler(record);
        const text = record.title + '：等待 ' + memberName(handler) +
          '，针对 ' + (record.targetVersion || '当前版本') + '。处理结果会同步到会话、注意力中心与 Pack。';
        return (
          '<div class="todo">' +
            '<div class="todo-head">' + icon('i-clock') + esc(label) + '</div>' +
            '<p>' + esc(text) + (canDecide(record) ? '' : '（当前身份不可处理）') + '</p>' +
            '<button class="btn-ghost" type="button" data-locate="' + esc(record.id) + '">定位到会话中的卡片</button>' +
          '</div>'
        );
      }).join('')
      : '<div class="empty"><b>当前没有等你处理的待办</b><p>新的审批、授权、交接、验证与裁决会出现在这里，也会同步到注意力中心。</p></div>';

    return (
      '<section class="isection">' +
        '<div class="isection-head">' + icon('i-target') + '任务目标</div>' +
        '<p class="goal">' + esc(ins.goal) + '</p>' +
        '<div class="runtime"><span>业务负责人 <b>' + esc(memberName(conv.ownerId)) + '</b></span><span>验收人 <b>' + esc(memberName(conv.verifierId)) + '</b></span><span>当前执行 <b>' + esc(currentExecutor(conv)) + '</b></span></div>' +
        '<div class="workitem-actions">' +
          '<button type="button" data-flow-action="task.swapRoles">调整负责人 / 验收人</button>' +
          '<button type="button" data-flow-action="task.source">查看来源</button>' +
        '</div>' +
      '</section>' +
      '<section class="isection">' +
        '<div class="isection-head">成功条件</div>' +
        '<ul class="check-list">' + ins.success.map(function (s) {
          return '<li class="' + (s.done ? 'is-done' : '') + '">' + icon(s.done ? 'i-check' : 'i-circle') + esc(s.text) + '</li>';
        }).join('') + '</ul>' +
      '</section>' +
      '<section class="isection">' +
        '<div class="isection-head">' + (hasStages ? '阶段' : '协作方式') +
          (hasStages ? '<span class="tag tag-run">' + esc(currentStage.code) + ' 进行中</span>' : '<span class="tag">轻量协作 · 无阶段</span>') +
          '<button class="linkbtn" type="button" data-view="orchestration">查看编排</button>' +
        '</div>' +
        (hasStages
          ? '<div class="stages">' + stages + '</div>' +
            '<p class="stage-note" id="stage-note">' + esc(currentStage.note || currentStage.exit) + '</p>' +
            '<div class="runtime"><span>配置快照 团队 <b>' + esc(conv.config ? conv.config.team : 'v2') + '</b> / 编排 <b>' + esc(conv.config ? conv.config.orchestration : 'v3') + '</b></span><span>门禁 <b>' + esc(currentStage.gate) + '</b></span></div>'
          : '<p class="stage-note">该任务按工作项直接推进，不设结构化阶段；强制审批动作在执行前仍会检查门禁。</p>') +
      '</section>' +
      '<section class="isection">' +
        '<div class="isection-head">工作项<span class="tag">' + workitems.length + ' 项</span>' +
          '<button class="linkbtn" type="button" data-flow-action="workitem.add">新增工作项</button>' +
        '</div>' +
        (workitems.length
          ? '<div>' + workitems.map(function (w) {
            const deps = (w.deps || []).filter(function (dep) { return WORKITEMS[dep] || RESOURCES[dep]; });
            const blocked = w.status === '阻塞' || (w.deps || []).some(function (dep) {
              const target = WORKITEMS[dep];
              return target && target.status !== '已完成';
            });
            return (
              '<div class="workitem-row" data-workitem="' + esc(w.id) + '">' +
                '<div class="workitem-row-top">' +
                  '<span class="id">' + esc(w.id) + '</span>' +
                  '<span class="workitem-row-title">' + esc(w.title) + '</span>' +
                  '<span class="tag ' + (w.tone || '') + '">' + esc(w.status) + '</span>' +
                '</div>' +
                '<div class="workitem-row-meta">' +
                  '<span>执行 ' + avatar(w.assigneeId) + esc(memberName(w.assigneeId)) + '</span>' +
                  '<span>验收 ' + esc(memberName(w.verifierId)) + '</span>' +
                  (deps.length ? '<span>依赖 ' + esc(deps.join('、')) + '</span>' : '') +
                  (blocked && w.blockedReason ? '<span class="tag tag-wait">' + esc(w.blockedReason) + '</span>' : '') +
                '</div>' +
                '<div class="workitem-actions">' +
                  '<button type="button" data-flow-action="workitem.start" data-target="' + esc(w.id) + '">开始</button>' +
                  '<button type="button" data-flow-action="workitem.complete" data-target="' + esc(w.id) + '">完成</button>' +
                  '<button type="button" data-flow-action="workitem.claim" data-target="' + esc(w.id) + '">认领</button>' +
                  '<button type="button" data-flow-action="workitem.assign" data-target="' + esc(w.id) + '">委派/改派</button>' +
                  '<button type="button" data-flow-action="workitem.deps" data-target="' + esc(w.id) + '">设依赖</button>' +
                  '<button type="button" data-flow-action="workitem.open" data-target="' + esc(w.id) + '">详情</button>' +
                '</div>' +
              '</div>'
            );
          }).join('') + '</div>'
          : '<p class="stage-note">还没有工作项。可以新增、认领或从讨论中交办。</p>') +
      '</section>' +
      '<section class="isection">' +
        '<div class="isection-head">需要你处理</div>' + todos +
      '</section>' +
      '<section class="isection" id="flow-acceptance-section">' +
        '<div class="isection-head">版本与验收</div>' +
        '<div id="flow-acceptance-chain"><p class="hint">正在读取版本记录…</p></div>' +
      '</section>' +
      '<section class="isection" id="flow-control-section">' +
        '<div class="isection-head">执行控制</div>' +
        '<div id="flow-control-panel"></div>' +
      '</section>' +
      '<section class="isection">' +
        '<div class="isection-head">运行</div>' +
        '<div class="runtime">' + ins.runtime.map(function (pair) {
          return '<span>' + esc(pair[0]) + ' <b>' + esc(pair[1]) + '</b></span>';
        }).join('') + '</div>' +
      '</section>'
    );
  }

  function discussionOverview(conv) {
    const ins = conv.inspector;
    return (
      '<section class="isection">' +
        '<div class="isection-head">' + icon('i-users') + '团队</div>' +
        '<p class="goal">' + esc(ins.goal) + '</p>' +
      '</section>' +
      '<section class="isection">' +
        '<div class="isection-head">讨论规则</div>' +
        '<ul class="check-list">' + ins.teamRules.map(function (rule) {
          return '<li>' + icon('i-check') + esc(rule) + '</li>';
        }).join('') + '</ul>' +
      '</section>' +
      '<section class="isection">' +
        '<div class="isection-head">关联任务</div>' +
        '<div>' + ins.relatedTasks.map(function (task) {
          return (
            '<button class="team-link" type="button" data-conv="' + esc(task.id) + '">' +
              '<span class="avatar tint-blue" aria-hidden="true">' + icon('i-tasks') + '</span>' +
              '<span>' + esc(task.title) + '</span>' +
              '<small class="tag ' + (task.tone ? 'tag-' + task.tone : '') + '">' + esc(task.state) + '</small>' +
            '</button>'
          );
        }).join('') + '</div>' +
        '<p class="stage-note">讨论本身不产出正式产物；交办后每个任务独立保存目标、授权、产物与验收记录。</p>' +
      '</section>' +
      '<section class="isection">' +
        '<div class="isection-head">运行</div>' +
        '<div class="runtime">' + ins.runtime.map(function (pair) {
          return '<span>' + esc(pair[0]) + ' <b>' + esc(pair[1]) + '</b></span>';
        }).join('') + '</div>' +
      '</section>'
    );
  }

  function membersPanel(conv) {
    return (
      '<section class="isection">' +
        '<div class="isection-head">成员与唤醒条件</div>' +
        '<div>' + conv.members.map(function (member) {
          const m = MEMBERS[member.id];
          return (
            '<div class="member-row">' +
              avatar(member.id) +
              '<div class="member-info">' +
                '<div class="member-name">' + esc(m.name) +
                  '<small>' + esc(m.role) + '，' + (m.kind === 'human' ? '真人' : 'Agent') + '</small>' +
                '</div>' +
                '<div class="member-doing">当前：' + esc(member.doing) + '</div>' +
                '<div class="member-wake">唤醒：' + esc(member.wake) + '</div>' +
              '</div>' +
              '<span class="tag ' + (member.tone === 'work' ? 'tag-run' : member.tone === 'ok' ? 'tag-ok' : member.tone === 'wait' ? 'tag-wait' : '') + '">' + esc(member.stateText) + '</span>' +
            '</div>'
          );
        }).join('') + '</div>' +
        '<p class="stage-note">发言、被唤醒和执行授权是三件不同的事：看到消息不等于有权发言，发言不等于获得执行权限。</p>' +
      '</section>'
    );
  }

  function artifactsPanel(conv) {
    const ins = conv.inspector;
    if (!ins.artifacts.length) {
      return (
        '<div class="empty">' +
          '<b>还没有正式产物</b>' +
          '<p>' + (conv.kind === 'discussion'
            ? '公共讨论不产出正式产物。从消息创建任务后，产物会按版本挂在对应任务上。'
            : '任务还没有提交产物。数据授权通过后，Atlas 会先提交数据快照，再产出归因报告。') + '</p>' +
        '</div>' +
        '<p class="stage-note">产物按版本关联工作项与验收记录，测试 v2 的报告不会自动证明 v3。</p>'
      );
    }
    return (
      '<section class="isection">' +
        '<div class="isection-head">产物与版本</div>' +
        '<div>' + ins.artifacts.map(function (a) {
          return (
            '<div class="wrow">' +
              icon('i-file') +
              '<div class="wrow-main">' +
                '<div class="wrow-title">' + esc(a.name) + '</div>' +
                '<div class="wrow-meta"><span>版本 ' + esc(a.version) + '</span><span>关联 ' + esc(a.workitem) + '</span></div>' +
              '</div>' +
              '<span class="tag ' + (a.tone ? 'tag-' + a.tone : '') + '">' + esc(a.state) + '</span>' +
            '</div>'
          );
        }).join('') + '</div>' +
      '</section>' +
      '<p class="stage-note">已通过验收的版本保留原记录；新版本会另起一条验证，不覆盖旧结论。</p>'
    );
  }

  function eventsPanel(conv) {
    const ins = conv.inspector;
    return (
      '<section class="isection">' +
        '<div class="isection-head">最近事件</div>' +
        '<div class="feed">' + ins.events.map(function (e) {
          return (
            '<div class="feed-item">' +
              '<time>' + esc(e.time) + '</time>' +
              '<div><p>' + esc(e.text) + '</p><small>' + esc(e.src) + '</small></div>' +
            '</div>'
          );
        }).join('') + '</div>' +
      '</section>' +
      '<section class="isection">' +
        '<div class="isection-head">订阅与 Hook</div>' +
        ins.subscriptions.map(function (s) {
          return '<div class="subscription">' + icon('i-zap') + '<span>' + esc(s.text) + '</span></div>';
        }).join('') +
      '</section>'
    );
  }

  function pendingDecisions(conv) {
    return decisionsOf(conv.id).filter(function (record) { return record.state === 'pending'; });
  }

  function membersPanelV2(conv) {
    const ids = conv.kind === 'task' ? taskMemberIds(conv) : conv.members.map(function (item) { return item.id; });
    const rows = ids.map(function (id) {
      const member = conv.kind === 'task' ? effectiveMemberState(conv, id) : (memberOf(conv, id) || { stateText: '空闲', tone: 'idle', doing: '无指派', wake: '人工' });
      const role = conv.kind === 'task' ? memberRoleLabel(conv, id) : MEMBERS[id].role;
      const m = MEMBERS[id];
      return (
        '<div class="member-row">' +
          avatar(id) +
          '<div class="member-info">' +
            '<div class="member-name">' + esc(m.name) + '<small>' + esc(role) + '，' + (m.kind === 'human' ? '真人' : 'Agent') + '</small></div>' +
            '<div class="member-doing">当前：' + esc(member.doing) + '</div>' +
            '<div class="member-wake">唤醒：' + esc(member.wake) + '</div>' +
          '</div>' +
          '<span class="tag ' + (member.tone === 'work' ? 'tag-run' : member.tone === 'ok' ? 'tag-ok' : member.tone === 'wait' ? 'tag-wait' : '') + '">' + esc(member.stateText) + '</span>' +
        '</div>'
      );
    }).join('');
    return (
      '<section class="isection">' +
        '<div class="isection-head">成员、角色与唤醒条件</div>' +
        '<div>' + rows + '</div>' +
        '<p class="stage-note">业务负责人、工作项执行者、验收人是三种不同责任：交接只转移执行责任，不改变业务负责人和验收人。</p>' +
      '</section>'
    );
  }

  function latestDecisionFor(taskId, artifactName) {
    const records = decisionsOf(taskId).filter(function (record) {
      return record.state !== 'pending' && record.artifactName === artifactName;
    });
    return records.length ? records[records.length - 1] : null;
  }

  function artifactsPanelV2(conv) {
    const list = conv.kind === 'task' ? artifactsOf(conv.id) : [];
    if (!list.length) {
      return (
        '<div class="empty">' +
          '<b>还没有正式产物</b>' +
          '<p>' + (conv.kind === 'discussion'
            ? '公共讨论不产出正式产物。从消息创建任务后，产物会按版本挂在对应任务上。'
            : '任务还没有提交产物。数据授权通过后，Atlas 会先提交数据快照，再产出归因报告。') + '</p>' +
        '</div>' +
        '<p class="stage-note">产物按版本关联工作项与验收记录，测试 v2 的报告不会自动证明 v3。</p>'
      );
    }
    return (
      '<section class="isection">' +
        '<div class="isection-head">产物与版本<span class="tag">' + list.length + ' 个文件</span></div>' +
        '<div>' + list.map(function (artifact) {
          const latest = latestDecisionFor(conv.id, artifact.name);
          return (
            '<div class="wrow" data-flow-link="artifact" data-target="' + esc(artifact.id) + '">' +
              icon('i-file') +
              '<div class="wrow-main">' +
                '<div class="wrow-title">' + esc(artifact.name) + '</div>' +
                '<div class="wrow-meta"><span>版本 ' + esc(artifact.version) + '</span><span>关联 ' + esc(artifact.workitem) + '</span>' +
                  (latest ? '<span>决定 ' + esc(latest.id) + '</span>' : '') +
                '</div>' +
              '</div>' +
              '<span class="tag ' + (artifact.tone ? 'tag-' + artifact.tone : '') + '">' + esc(artifact.state) + '</span>' +
            '</div>'
          );
        }).join('') + '</div>' +
      '</section>' +
      '<p class="stage-note">所有视图读取同一条产物版本记录；团队验收、Pack 业务验收分别绑定具体版本与依据。</p>'
    );
  }

  function setMeta(conv, label, value) {
    const item = conv.meta.find(function (m) { return m.label === label; });
    if (item) item.value = value;
    else conv.meta.push({ label: label, value: value });
  }

  function setMember(conv, id, patch) {
    const member = memberOf(conv, id);
    if (member) Object.assign(member, patch);
  }

  function setWorkitem(conv, id, patch) {
    const w = conv.inspector.workitems.find(function (item) { return item.id === id; });
    if (w) Object.assign(w, patch);
  }

  function completeSuccess(conv, index) {
    const s = conv.inspector.success[index];
    if (s) s.done = true;
  }

  function setRuntime(conv, rows) {
    conv.inspector.runtime = rows;
  }

  function countPending() {
    return conversations.reduce(function (sum, conv) {
      return sum + pendingDecisions(conv).length;
    }, 0);
  }

  function updateAttention() {
    const n = countPending();
    const badge = document.getElementById('attention-badge');
    if (badge) {
      badge.textContent = String(n);
      badge.hidden = n === 0;
    }
    const btn = document.getElementById('attention-btn');
    if (btn) {
      btn.setAttribute('aria-label', n ? '注意力中心，' + n + ' 项待处理' : '注意力中心，暂无待处理');
      btn.title = n ? '注意力中心，' + n + ' 项待处理' : '注意力中心，暂无待处理';
    }
    const count = document.getElementById('attention-count');
    if (count) count.textContent = n + ' 项待处理';
  }

  function locateBlock(blockId) {
    const node = document.getElementById(blockId);
    if (!node) {
      toast('该待办已处理完成');
      return;
    }
    node.scrollIntoView({ block: 'center', behavior: 'smooth' });
    node.classList.add('is-located');
    window.setTimeout(function () { node.classList.remove('is-located'); }, 1800);
  }

  function resolveConflict(choice) {
    const artifact = selectedArtifact();
    if (!artifact || !artifact.conflict || artifact.conflict.resolved) return;
    const labels = {
      left: artifact.conflict.left.label + '（Kite 的版本）',
      right: artifact.conflict.right.label + '（周岚 的版本）',
      merge: '创建合并任务，交由 Kite 与 周岚 共同确认'
    };
    artifact.conflict.resolved = true;
    artifact.conflict.resolution = '采用 ' + labels[choice] + '，冲突已记录到任务决策。';
    artifact.state = choice === 'merge' ? '合并中' : '已解决';
    artifact.tone = choice === 'merge' ? 'wait' : 'ok';
    pushAudit({
      time: nowLabel(),
      actor: '林越',
      member: 'yue',
      action: '解决产物并发冲突',
      object: artifact.name,
      result: choice === 'merge' ? '合并中' : '已解决',
      tone: choice === 'merge' ? 'wait' : 'ok'
    });
    renderArtifactsView();
    toast('冲突处理已记录：' + artifact.conflict.resolution);
  }

  function toggleResource(name) {
    const resource = TEAM.resources.find(function (item) { return item.name === name; });
    if (!resource) return;
    const granting = resource.state !== '已授权';
    resource.state = granting ? '已授权' : '待授权';
    resource.tone = granting ? 'ok' : 'wait';
    pushAudit({
      time: nowLabel(),
      actor: '林越',
      member: 'yue',
      action: granting ? '授权资源' : '撤销资源授权',
      object: resource.name + '，' + resource.scope,
      result: granting ? '成功' : '已撤销',
      tone: granting ? 'ok' : 'fail'
    });
    renderTeamView();
    toast((granting ? '已授权：' : '已撤销：') + resource.name);
  }

  /* ---------- composer / policy ---------- */

  function policyHint(conv, policy) {
    if (conv.kind === 'discussion') {
      return '人工讨论：Agent 默认静默，明确 @ 才参与。';
    }
    if (policy === 'leader') return '未 @ 时由 Leader 判断是否响应或转派。';
    if (policy === 'mention') return '只有被 @ 的成员会响应，其他 Agent 不插话。';
    return '人工静默：Agent 不主动响应，明确 @ 才唤醒。';
  }

  function renderPolicy(conv) {
    $$('.segmented button').forEach(function (btn) {
      btn.setAttribute('aria-pressed', String(btn.dataset.policy === conv.policy));
    });
    $('#policy-hint').textContent = policyHint(conv, conv.policy);
    updateWakePreview();
  }

  function mentionedMembers(conv, text) {
    const names = [];
    conv.members.forEach(function (member) {
      const m = MEMBERS[member.id];
      if (m.kind !== 'agent') return;
      if (new RegExp('@' + m.name.replace(/[.*+?^${}()|[\]\\]/g, '\\$&') + '(?![\\u4e00-\\u9fa5A-Za-z0-9_])').test(text)) {
        names.push({ id: member.id, name: m.name });
      }
    });
    return names;
  }

  function predictedWakes(conv, text) {
    const mentioned = mentionedMembers(conv, text);
    if (conv.kind !== 'task') return mentioned;
    if (mentioned.length) return mentioned;
    if (conv.policy === 'leader') return [{ id: 'lan', name: '阿蓝' }];
    return [];
  }

  function updateWakePreview() {
    const conv = activeConv();
    const text = $('#input').value;
    const wakes = conv.paused ? [] : predictedWakes(conv, text);
    const box = $('#wake-preview');
    const label = $('#wake-text');
    if (!wakes.length) {
      box.classList.add('is-quiet');
      label.textContent = conv.kind === 'discussion' ? '发送后不会唤醒成员' : '发送后不会唤醒成员';
      return;
    }
    box.classList.remove('is-quiet');
    label.textContent = '发送后将唤醒 ' + wakes.map(function (w) { return w.name; }).join('、');
  }

  function insertText(text) {
    const input = $('#input');
    const start = input.selectionStart || input.value.length;
    const end = input.selectionEnd || input.value.length;
    input.value = input.value.slice(0, start) + text + input.value.slice(end);
    const pos = start + text.length;
    input.selectionStart = pos;
    input.selectionEnd = pos;
    input.focus();
    $('#send').disabled = !input.value.trim();
    autoGrow();
    updateWakePreview();
  }

  function autoGrow() {
    const input = $('#input');
    input.style.height = 'auto';
    input.style.height = Math.min(input.scrollHeight, 140) + 'px';
  }

  /* ---------- send + simulated replies ---------- */

  const REPLY_POOL = {
    lan: [
      '收到，我记进任务上下文，稍后汇总进 N3 交付说明。',
      '明白。这条如果影响验收条件，我先把版本固定，再通知相关成员。',
      '好的，我把这条当作新输入，等下一轮验证时一起核对。'
    ],
    kite: [
      '收到，下次提交会带上对应产物版本，并在变更说明里标注这条输入。',
      '明白，我先评估影响范围，必要时拆一个新的工作项。',
      '好的，这条先记下，等 Probe 这轮回归结束后一起改。'
    ],
    probe: [
      '收到，回归范围按当前 v3 产物重新校验，结论挂在 qa-051。',
      '明白，我把这条加进测试用例，报告里单独列一项。',
      '好的，需要重跑一轮压测的话，我 10 分钟内给结果。'
    ],
    atlas: [
      '收到，等数据授权通过后一并回填口径。',
      '明白，我先在样本上预检，授权到了再出全量结论。'
    ],
    ink: [
      '收到，报告措辞我按这个结论更新。',
      '明白，我先把口径说明补到附录里。'
    ]
  };

  function pickReply(memberId) {
    const pool = REPLY_POOL[memberId] || REPLY_POOL.lan;
    return pool[Math.floor(Math.random() * pool.length)];
  }

  function setQuote(index) {
    const conv = activeConv();
    const item = conv.messages[index];
    if (!item || item.type !== 'msg') return;
    const author = item.author === 'me' ? memberName(state.identity) : memberName(item.author);
    state.quote = {
      messageId: item.id || conv.id + ':' + index,
      author: author,
      text: item.text,
      time: item.time
    };
    renderQuoteBar();
    $('#input').focus();
    updateWakePreview();
  }

  function quoteLatest() {
    const conv = activeConv();
    for (let i = conv.messages.length - 1; i >= 0; i -= 1) {
      const item = conv.messages[i];
      if (item.type === 'msg') {
        setQuote(i);
        return;
      }
    }
  }

  function renderQuoteBar() {
    const bar = $('#quote-bar');
    if (!bar) return;
    if (!state.quote) {
      bar.hidden = true;
      return;
    }
    $('#quote-text').textContent = state.quote.author + '：' + state.quote.text.slice(0, 60);
    bar.hidden = false;
  }

  function sendMessage() {
    const conv = activeConv();
    const input = $('#input');
    const text = input.value.trim();
    const quote = state.quote;
    if (!text && !quote) return;

    state.msgSeq += 1;
    const time = nowLabel();
    const wakes = conv.paused || conv.cancelled ? [] : predictedWakes(conv, text);
    let receipt = '已送达';
    if (conv.paused) receipt = '已记录，任务暂停中，未唤醒成员';
    else if (conv.cancelled) receipt = '已记录，任务已取消，未唤醒成员';
    else if (wakes.length) receipt = '已送达，唤醒 ' + wakes.map(function (w) { return w.name; }).join('、');
    else if (quote) receipt = '已送达，引用不触发唤醒（正文没有主动 @）';
    else receipt = conv.kind === 'discussion' ? '已送达，Agent 保持静默' : '已送达，未唤醒成员';

    const item = {
      type: 'msg',
      author: 'me',
      time: time,
      text: text || '（引用了上一条消息）',
      receipt: receipt,
      quote: quote ? { author: quote.author, text: quote.text, time: quote.time, messageId: quote.messageId } : null,
      mentions: wakes.map(function (w) { return w.name; })
    };
    conv.messages.push(item);
    conv.preview = (conv.kind === 'discussion' ? memberName(state.identity) : '我') + '：' + (text || '引用了一条消息').slice(0, 40);
    conv.time = time;
    conv.unread = 0;

    input.value = '';
    input.style.height = 'auto';
    $('#send').disabled = true;
    state.quote = null;
    renderQuoteBar();
    updateWakePreview();
    appendItems(conv, [item]);
    renderChannels();

    if (!wakes.length) return;

    const replier = wakes[0];
    const convId = conv.id;
    const typingId = 'typing-' + Date.now();
    state.typingConv = convId;
    appendTyping(conv, replier.id, typingId);

    window.setTimeout(function () {
      const typing = document.getElementById(typingId);
      if (typing) typing.remove();
      if (state.typingConv === convId) state.typingConv = null;

      const reply = {
        type: 'msg',
        author: replier.id,
        time: nowLabel(),
        provenance: conv.policy === 'leader' && replier.id === 'lan' ? 'leader' : 'at',
        text: pickReply(replier.id)
      };
      conv.messages.push(reply);
      conv.preview = MEMBERS[replier.id].name + '：' + reply.text.slice(0, 34);
      conv.time = reply.time;

      if (state.activeId === convId) {
        appendItems(conv, [reply]);
        renderChannels();
      }
    }, 950);
  }

  function appendItems(conv, items) {
    const box = $('#messages');
    const html = items.map(function (item) {
      return renderMessage(conv, item, conv.messages.indexOf(item));
    }).join('');
    box.insertAdjacentHTML('beforeend', html);
    const scroll = $('#thread-scroll');
    scroll.scrollTop = scroll.scrollHeight;
  }

  function appendTyping(conv, memberId, id) {
    const box = $('#messages');
    const html =
      '<article class="msg" id="' + id + '">' +
        avatar(memberId) +
        '<div class="msg-body">' +
          '<div class="msg-head"><span class="msg-name">' + esc(MEMBERS[memberId].name) + '</span>' +
            '<span class="msg-role">正在响应</span></div>' +
          '<div class="typing" aria-label="正在输入"><i></i><i></i><i></i></div>' +
        '</div>' +
      '</article>';
    box.insertAdjacentHTML('beforeend', html);
    const scroll = $('#thread-scroll');
    scroll.scrollTop = scroll.scrollHeight;
  }

  /* ---------- decisions ---------- */

  function pushAudit(entry) {
    auditLog.unshift({
      time: entry.time,
      actor: entry.actor,
      member: entry.member || '',
      action: entry.action,
      object: entry.object,
      result: entry.result,
      tone: entry.tone || ''
    });
  }

  function stageLabel(conv) {
    const stage = conv.stages[conv.stageIndex];
    return stage ? stage.code + ' ' + stage.name : '';
  }

  function decide(blockId, decision) {
    const conv = activeConv();
    let block = null;
    conv.messages.forEach(function (item) {
      if (!item.blocks) return;
      item.blocks.forEach(function (b) {
        if (b.id === blockId) block = b;
      });
    });
    if (!block || block.state !== 'pending') return;

    const time = nowLabel();
    const isApproval = block.type === 'approval';
    const isHandoff = block.type === 'handoff';

    if (isHandoff) {
      block.state = decision === 'approve' ? 'accepted' : 'rejected';
      if (decision === 'approve') {
        block.decision = '林越 接受交接（' + time + '），dev-043 由他接手，Kite 停止相关执行。';
        conv.messages.push({
          type: 'event', kind: '交接', time: time,
          text: '林越 接受交接：dev-043 生产日志核验',
          meta: '交接包已带入目标、已完成、剩余、阻塞与下一步，权限不扩大'
        });
        conv.messages.push({
          type: 'msg', author: 'yue', time: time,
          text: '我来接手 dev-043。用生产只读账号核验超时分布，完成后把截图与结论交回 Kite，继续 N3。'
        });
        setMember(conv, 'yue', { stateText: '核验中', tone: 'work', doing: '生产日志核验 dev-043' });
        setMember(conv, 'kite', { stateText: '已交接', tone: 'idle', doing: 'dev-043 交给 林越，等待回证' });
        setRuntime(conv, [['并发', '2 / 5'], ['活跃执行', '2'], ['等待成员', '1'], ['本轮消耗', '13.4k tokens']]);
        conv.preview = '林越：我来接手 dev-043，完成后交回 Kite。';
        conv.status = { text: '进行中', tone: 'run' };
        pushAudit({ time: time, actor: '林越', member: 'yue', action: '接受工作交接', object: 'dev-043 生产日志核验', result: '成功', tone: 'ok' });
        toast('已模拟 林越 接受交接：责任唯一，权限不扩大');
      } else {
        block.decision = '林越 拒绝交接（' + time + '），dev-043 保留在 Kite，任务进入阻塞。';
        conv.messages.push({
          type: 'event', kind: '交接', time: time,
          text: '交接被拒绝，dev-043 保留原责任人',
          meta: '任务进入阻塞，需要负责人重新授权或换人'
        });
        setMember(conv, 'kite', { stateText: '阻塞', tone: 'wait', doing: 'dev-043 交接被拒绝' });
        conv.status = { text: '阻塞', tone: 'fail' };
        conv.preview = '林越 拒绝交接，dev-043 保持阻塞。';
        pushAudit({ time: time, actor: '林越', member: 'yue', action: '拒绝工作交接', object: 'dev-043 生产日志核验', result: '拒绝', tone: 'fail' });
        toast('已模拟 林越 拒绝交接：任务进入阻塞');
      }
    } else if (isApproval) {
      block.state = decision === 'approve' ? 'approved' : 'rejected';
      if (decision === 'approve') {
        block.decision = '周岚 批准生产发布 v3（' + time + '），任务进入 N4 部署执行。';
        conv.messages.push({
          type: 'event', kind: '决策', time: time,
          text: '周岚 批准生产发布 v3，灰度 10% 开始执行',
          meta: '审批与压测报告 v3、变更说明 v3 版本绑定'
        });
        conv.messages.push({
          type: 'msg', author: 'lan', time: time, provenance: 'flow',
          text: '审批已通过，已排入 N4 部署。灰度期间我会盯 5xx 和 P95，异常会自动回到 N2 并保留已验证据。'
        });
        conv.stageIndex = Math.min(3, conv.stages.length - 1);
        setMeta(conv, '阶段', stageLabel(conv));
        completeSuccess(conv, 2);
        setWorkitem(conv, 'qa-051', { tag: '已验收', tone: 'ok' });
        const report = conv.inspector.artifacts.find(function (a) { return a.name === '压测报告.md'; });
        if (report) { report.state = '已验收'; report.tone = 'ok'; }
        setMember(conv, 'lan', { stateText: '部署中', tone: 'work', doing: '盯灰度 5xx 与 P95' });
        setMember(conv, 'probe', { stateText: '已完成', tone: 'ok', doing: '回归结果已被验收' });
        setMember(conv, 'zhou', { stateText: '空闲', tone: 'idle', doing: '已审批生产发布 v3' });
        setRuntime(conv, [['并发', '2 / 5'], ['活跃执行', '2'], ['等待成员', '0'], ['本轮消耗', '13.6k tokens']]);
        conv.preview = '阿蓝：审批已通过，已排入 N4 部署。';
        conv.status = { text: 'N4 部署中', tone: 'run' };
        pushAudit({ time: time, actor: '周岚', member: 'zhou', action: '审批生产发布', object: '生产发布 v3', result: '通过', tone: 'ok' });
        toast('已模拟 周岚 处理审批：批准发布 v3');
      } else {
        block.decision = '周岚 驳回交付（' + time + '），返工范围仅 qa-051，任务回到 N2。';
        conv.messages.push({
          type: 'event', kind: '决策', time: time,
          text: '周岚 驳回交付，返工范围仅 qa-051',
          meta: 'v2 与 v3 的已验证据保留，只重做受影响的工作项'
        });
        conv.messages.push({
          type: 'msg', author: 'lan', time: time, provenance: 'flow',
          text: '收到驳回。返工只针对 qa-051 的生产验证部分，已通过的压测证据不重做，避免整队从头开始。'
        });
        conv.stageIndex = 1;
        setMeta(conv, '阶段', stageLabel(conv));
        setWorkitem(conv, 'qa-051', { tag: '返工中', tone: 'wait' });
        const rejected = conv.inspector.artifacts.find(function (a) { return a.name === '压测报告.md'; });
        if (rejected) { rejected.state = '待返工'; rejected.tone = 'wait'; }
        setMember(conv, 'lan', { stateText: '返工中', tone: 'work', doing: '组织 qa-051 返工' });
        setMember(conv, 'probe', { stateText: '返工中', tone: 'work', doing: '重做生产验证部分' });
        setMember(conv, 'zhou', { stateText: '空闲', tone: 'idle', doing: '已驳回交付' });
        setRuntime(conv, [['并发', '2 / 5'], ['活跃执行', '2'], ['等待成员', '0'], ['本轮消耗', '13.2k tokens']]);
        conv.preview = '阿蓝：收到驳回，返工只针对 qa-051。';
        conv.status = { text: '返工中', tone: 'wait' };
        pushAudit({ time: time, actor: '周岚', member: 'zhou', action: '审批生产发布', object: '生产发布 v3', result: '驳回', tone: 'fail' });
        toast('已模拟 周岚 驳回：仅 qa-051 返工');
      }
    } else {
      block.state = decision === 'approve' ? 'granted' : 'rejected';
      if (decision === 'approve') {
        block.decision = '周岚 已授权只读 90 天（' + time + '），Atlas 恢复执行。';
        conv.messages.push({
          type: 'event', kind: '决策', time: time,
          text: '数据授权通过，任务从等待恢复，Atlas 被唤醒',
          meta: '授权范围与数据集只读 90 天绑定'
        });
        conv.messages.push({
          type: 'msg', author: 'atlas', time: time, provenance: 'manual',
          text: '授权已到账，开始拉取华东退货数据。先出覆盖率和口径核对，Top 3 归因晚些提交。'
        });
        conv.blocked = '';
        conv.stageIndex = 0;
        conv.status = { text: '进行中', tone: 'run' };
        conv.preview = 'Atlas：授权已到账，开始拉取数据。';
        setMeta(conv, '阶段', stageLabel(conv));
        setWorkitem(conv, 'data-01', { tag: '进行中', tone: 'run' });
        setMember(conv, 'atlas', { stateText: '拉数中', tone: 'work', doing: '拉取华东退货数据并核对口径' });
        setMember(conv, 'ink', { stateText: '等待', tone: 'idle', doing: '等数据口径确认后填结论' });
        setMember(conv, 'lan', { stateText: '编排中', tone: 'work', doing: '等数据到位后推进归因' });
        setMember(conv, 'zhou', { stateText: '空闲', tone: 'idle', doing: '已处理数据授权' });
        setRuntime(conv, [['并发', '1 / 5'], ['活跃执行', '1'], ['等待成员', '2'], ['本轮消耗', '2.6k tokens']]);
        const resource = TEAM.resources.find(function (r) { return r.name === '售后工单-华东'; });
        if (resource) { resource.state = '已授权'; resource.tone = 'ok'; }
        pushAudit({ time: time, actor: '周岚', member: 'zhou', action: '授权数据集', object: '售后工单-华东，只读 90 天', result: '通过', tone: 'ok' });
        toast('已模拟 周岚 授权：Atlas 恢复执行');
      } else {
        block.decision = '周岚 拒绝授权（' + time + '），任务保持阻塞，等待新的数据来源。';
        conv.messages.push({
          type: 'event', kind: '决策', time: time,
          text: '数据授权被拒绝，任务保持阻塞',
          meta: '负责人需要提供新的数据来源或授权范围'
        });
        conv.status = { text: '阻塞', tone: 'fail' };
        conv.preview = '周岚 拒绝数据授权，任务保持阻塞。';
        setRuntime(conv, [['并发', '0 / 5'], ['活跃执行', '0'], ['等待成员', '3'], ['本轮消耗', '2.3k tokens']]);
        pushAudit({ time: time, actor: '周岚', member: 'zhou', action: '授权数据集', object: '售后工单-华东，只读 90 天', result: '拒绝', tone: 'fail' });
        toast('已模拟 周岚 拒绝授权：任务保持阻塞');
      }
    }

    state.tab = 'overview';
    renderThread();
    renderInspector();
    renderChannels();
    updateAttention();
    renderCurrentView();
  }

  /* ---------- task creation ---------- */

  let modalContext = { source: '', goal: '' };

  function syncTaskBlocked(conv) {
    if (!conv || conv.kind !== 'task') return;
    const revoked = Object.keys(RESOURCES).map(function (key) { return RESOURCES[key]; }).filter(function (resource) {
      return resource.state === 'revoked' && (resource.taskIds || []).indexOf(conv.id) >= 0;
    });
    const blockedItems = workitemsOf(conv.id).filter(function (item) { return item.status === '阻塞'; });
    if (conv.cancelled) {
      conv.blocked = '';
      return;
    }
    if (revoked.length) {
      conv.blocked = '阻塞：' + revoked.map(function (resource) { return resource.name; }).join('、') +
        ' 授权已撤销，相关读取停止；可继续的工作不依赖该资源。等待 ' + memberName(conv.verifierId) + ' 补授权。';
      conv.status = { text: '阻塞', tone: 'fail' };
      return;
    }
    if (blockedItems.length) {
      conv.blocked = '阻塞：' + blockedItems.map(function (item) { return item.title + '（' + (item.blockedReason || '依赖未满足') + '）'; }).join('；');
      conv.status = { text: '阻塞', tone: 'fail' };
      return;
    }
    conv.blocked = '';
  }

  function appendMessage(conv, item) {
    conv.messages.push(item);
    if (item.text) {
      conv.preview = (item.author && MEMBERS[item.author] ? MEMBERS[item.author].name : '系统') + '：' + item.text.slice(0, 36);
    }
    conv.time = item.time || nowLabel();
  }

  function resolveCoreDecision(record, decision, reason) {
    const conv = taskById(record.taskId);
    if (!conv) return;
    const time = nowLabel();
    const block = findDecisionBlock(record.id);
    const reasonText = reason || (decision === 'approve' ? '符合门禁条件' : '需要补充证据或返工');

    if (record.kind === 'release-approval') {
      const version = record.targetVersion || 'v3';
      const artifact = artifactByName(record.artifactName || '压测报告.md');
      if (decision === 'approve') {
        record.state = 'approved';
        record.outcome = '批准团队验收 v' + version.replace(/^v/, '');
        record.artifactName = artifact ? artifact.name : '压测报告.md';
        record.artifactVersion = version;
        if (artifact) {
          artifact.version = version;
          artifact.versions.forEach(function (item) { if (item.version === version) item.state = '团队已验收'; });
          setArtifactState(artifact, '团队已验收', 'ok');
        }
        const qa = WORKITEMS['qa-051'];
        if (qa) { qa.status = '已完成'; qa.tone = 'ok'; qa.blockedReason = ''; }
        conv.stageIndex = Math.min(3, Math.max(0, conv.stages.length - 1));
        conv.status = { text: 'N4 部署中', tone: 'run' };
        appendMessage(conv, {
          type: 'event', kind: '决策', time: time,
          text: '周岚 批准团队验收 ' + version + '：' + (artifact ? artifact.name : '压测产物') + ' 状态统一为「团队已验收」',
          meta: '决定绑定 ' + (artifact ? artifact.name + ' ' + version : version) + '；Pack 业务验收仍待提交'
        });
        appendMessage(conv, {
          type: 'msg', author: 'lan', time: time, provenance: 'flow',
          text: '团队验收通过，' + (artifact ? artifact.name + ' ' + version : version) + ' 已归档为「团队已验收」。下一步提交 Pack 业务验收；业务驳回只重做受影响工作，已确认证据保留。'
        });
        pushAudit({ time: time, actor: memberName(state.identity), member: state.identity, action: '审批团队验收', object: (artifact ? artifact.name + ' ' + version : version), result: '通过', tone: 'ok' });
      } else {
        record.state = 'rejected';
        record.outcome = '驳回团队交付 ' + version;
        record.reason = reasonText;
        if (artifact) {
          artifact.versions.forEach(function (item) { if (item.version === version) item.state = '待返工'; });
          setArtifactState(artifact, '待返工', 'wait');
        }
        WORKITEMS['qa-051'].status = '返工中';
        WORKITEMS['qa-051'].tone = 'wait';
        conv.stageIndex = 1;
        conv.status = { text: '返工中', tone: 'wait' };
        appendMessage(conv, {
          type: 'event', kind: '决策', time: time,
          text: '团队验收驳回 ' + version + '：返工范围仅 qa-051，已通过的证据保留',
          meta: '理由：' + reasonText
        });
        pushAudit({ time: time, actor: memberName(state.identity), member: state.identity, action: '审批团队验收', object: version, result: '驳回', tone: 'fail' });
      }
    } else if (record.kind === 'data-authorization') {
      const resource = RESOURCES['售后工单-华东'];
      if (decision === 'approve') {
        record.state = 'granted';
        record.outcome = '授权售后工单-华东只读 90 天';
        resource.state = 'granted';
        resource.grantedBy = state.identity;
        resource.revokedAt = null;
        WORKITEMS['data-01'].status = '进行中';
        WORKITEMS['data-01'].tone = 'run';
        WORKITEMS['data-01'].blockedReason = '';
        WORKITEMS['ana-02'].blockedReason = '等待 data-01';
        conv.inspector.success[0].done = false;
        appendMessage(conv, {
          type: 'event', kind: '决策', time: time,
          text: '周岚 授权售后工单-华东只读 90 天，Atlas 恢复执行',
          meta: '授权记录与任务、资源、工作项绑定'
        });
        appendMessage(conv, {
          type: 'msg', author: 'atlas', time: time, provenance: 'manual',
          text: '授权已到账，开始拉取华东退货数据。先出覆盖率与口径核对，Top 3 归因稍后提交。'
        });
        conv.status = { text: '进行中', tone: 'run' };
        pushAudit({ time: time, actor: memberName(state.identity), member: state.identity, action: '授权数据集', object: '售后工单-华东 / 只读 90 天', result: '通过', tone: 'ok' });
      } else {
        record.state = 'rejected';
        record.outcome = '拒绝授权';
        record.reason = reasonText;
        appendMessage(conv, {
          type: 'event', kind: '决策', time: time,
          text: '数据授权被拒绝，任务保持阻塞',
          meta: '理由：' + reasonText
        });
        pushAudit({ time: time, actor: memberName(state.identity), member: state.identity, action: '授权数据集', object: '售后工单-华东', result: '拒绝', tone: 'fail' });
      }
      syncTaskBlocked(conv);
    } else if (record.kind === 'handoff') {
      if (decision === 'approve') {
        record.state = 'accepted';
        record.outcome = '接受 dev-043 交接，仅转移执行责任';
        WORKITEMS['dev-043'].assigneeId = state.identity;
        WORKITEMS['dev-043'].status = '进行中';
        WORKITEMS['dev-043'].tone = 'run';
        WORKITEMS['dev-043'].blockedReason = '';
        appendMessage(conv, {
          type: 'event', kind: '交接', time: time,
          text: '林越 接受 dev-043 交接：执行责任转移，业务负责人与验收人不变',
          meta: '交接包带入目标、已完成、剩余、阻塞与下一步；权限不扩大'
        });
        appendMessage(conv, {
          type: 'msg', author: 'yue', time: time,
          text: '我来接手 dev-043，用生产只读账号核验超时分布，完成后把截图与结论交回 Kite，继续 N3。'
        });
        pushAudit({ time: time, actor: '林越', member: 'yue', action: '接受工作交接', object: 'dev-043 生产日志核验', result: '成功', tone: 'ok' });
      } else {
        record.state = 'rejected';
        record.outcome = '拒绝交接';
        record.reason = reasonText;
        WORKITEMS['dev-043'].status = '阻塞';
        WORKITEMS['dev-043'].blockedReason = '交接被拒绝';
        appendMessage(conv, {
          type: 'event', kind: '交接', time: time,
          text: '交接被拒绝，dev-043 保留在原执行者',
          meta: '理由：' + reasonText
        });
        pushAudit({ time: time, actor: memberName(state.identity), member: state.identity, action: '拒绝工作交接', object: 'dev-043', result: '拒绝', tone: 'fail' });
      }
    }
    if (block) block.state = record.state;
    record.decidedBy = state.identity;
    record.decidedAt = time;
    record.reason = reasonText;
    syncTaskBlocked(conv);
    refreshWorld();
  }

  function findDecisionBlock(recordId) {
    let found = null;
    conversations.forEach(function (conv) {
      (conv.messages || []).forEach(function (message) {
        (message.blocks || []).forEach(function (block) {
          if (block.id === recordId) found = block;
        });
      });
    });
    return found;
  }

  function refreshWorld() {
    renderAll();
    updateAttention();
    renderCurrentView();
    if (window.CIMI_FLOWS && typeof window.CIMI_FLOWS.afterChange === 'function') window.CIMI_FLOWS.afterChange();
  }

  function decideV2(recordId, decision, reason) {
    const record = DECISIONS[recordId];
    if (!record) {
      toast('这条待办已归档或不存在');
      return;
    }
    if (record.state !== 'pending') {
      toast('该待办已处理：' + (record.outcome || (record.state === 'rejected' ? '已驳回' : '已通过')));
      return;
    }
    if (!canDecide(record)) {
      toast('只有 ' + eligibleNames(record) + ' 可以处理；当前身份是 ' + memberName(state.identity));
      return;
    }
    if (['release-approval', 'data-authorization', 'handoff'].indexOf(record.kind) >= 0) {
      resolveCoreDecision(record, decision, reason);
    } else if (window.CIMI_FLOWS && typeof window.CIMI_FLOWS.resolveDecision === 'function') {
      window.CIMI_FLOWS.resolveDecision(record, decision, reason);
    } else {
      toast('这类决定暂由演示流程处理');
    }
  }

  function fillOrchestrationSelect() {
    const select = $('#task-orch');
    if (!select) return;
    select.innerHTML =
      '<option value="enabled">团队默认 ' + esc(orchestration.enabledVersion) + '（' + orchestration.enabledStages.length + ' 个阶段）</option>' +
      '<option value="draft">当前草稿 ' + esc(orchestration.draftVersion) + '（' + orchestration.stages.length + ' 个阶段，仅本次）</option>';
  }

  function openTaskModal(sourceText, goalText) {
    modalContext = { source: sourceText || '', goal: goalText || '' };
    fillOrchestrationSelect();
    $('#modal-source').textContent = sourceText
      ? '引用消息：“' + sourceText.slice(0, 72) + (sourceText.length > 72 ? '…' : '') + '”'
      : '不引用消息，直接从当前会话创建。';
    $('#task-goal').value = goalText || '';
    $('#task-success').value = '目标达成，且验收人确认结果与证据一致';
    $('#task-modal').hidden = false;
    $('#task-goal').focus();
  }

  function closeTaskModal() {
    $('#task-modal').hidden = true;
  }

  function nameToMemberId(name) {
    const id = Object.keys(MEMBERS).find(function (key) { return MEMBERS[key].name === name; });
    return id || 'yue';
  }

  function createTask() {
    const goal = $('#task-goal').value.trim();
    if (!goal) {
      $('#task-goal').focus();
      toast('先写一句任务目标，一句话也可以');
      return;
    }
    const success = $('#task-success').value.trim() || '验收人确认结果';
    const ownerId = nameToMemberId($('#task-owner').value);
    const verifierId = nameToMemberId($('#task-acceptor').value);
    const time = nowLabel();
    const id = 'task-new-' + Date.now();
    const title = goal.length > 18 ? goal.slice(0, 18) + '…' : goal;

    const orchMode = $('#task-orch') && $('#task-orch').value === 'draft' ? 'draft' : 'enabled';
    const sourceStages = orchMode === 'draft' ? orchestration.stages : orchestration.enabledStages;
    const configVersion = orchMode === 'draft' ? orchestration.draftVersion : orchestration.enabledVersion;
    const stages = (sourceStages || []).map(function (stage, index) {
      return Object.assign({}, stage, { code: 'S' + (index + 1), note: stage.exit });
    });
    const firstStage = stages[0] || null;
    const lightweight = stages.length === 0;

    conversations.unshift({
      id: id,
      kind: 'task',
      title: title,
      avatarText: '新',
      status: { text: lightweight ? '轻量协作' : '未开始', tone: 'run' },
      preview: '阿蓝：任务已建立，我先确认目标和验收条件。',
      time: time,
      unread: 0,
      policy: 'leader',
      stageIndex: 0,
      paused: false,
      cancelled: false,
      stages: stages,
      config: { team: TEAM.version, orchestration: configVersion },
      ownerId: ownerId,
      verifierId: verifierId,
      source: modalContext.source ? { type: 'discussion', discussionId: 'discussion', messageId: modalContext.sourceMessageId || '' } : { type: 'manual' },
      due: '12-12 18:00',
      priority: 'P2',
      meta: [
        { label: '团队', value: TEAM.name + ' ' + TEAM.version },
        { label: '阶段', value: lightweight ? '轻量协作（无阶段）' : firstStage.code + ' ' + firstStage.name },
        { label: '负责人', value: memberName(ownerId) },
        { label: '验收人', value: memberName(verifierId) }
      ],
      members: [
        { id: 'lan', stateText: '确认中', tone: 'work', doing: '确认目标与验收条件', wake: '未 @ 时由 Leader 响应' },
        { id: ownerId, stateText: '负责', tone: 'idle', doing: '关注进度', wake: '人工' },
        { id: verifierId, stateText: '待验收', tone: 'idle', doing: '等待产物提交', wake: '被验收请求唤醒' }
      ],
      messages: [
        { type: 'day', text: '今天 12月8日' },
        {
          type: 'event', kind: '创建', time: time,
          text: '任务创建：团队配置 ' + TEAM.version + ' 与编排 ' + configVersion + ' 已固定为启动快照',
          meta: (modalContext.source ? '引用消息与附件，权限按任务重新校验。' : '未引用消息。') +
            (lightweight ? '轻量协作，无结构化阶段。' : '共 ' + stages.length + ' 个阶段。')
        },
        {
          type: 'msg', author: 'lan', time: time, provenance: 'flow',
          text: lightweight
            ? '任务已建立，采用轻量协作，不设结构化阶段，直接按工作项推进。涉及生产发布等强制审批的动作会在执行前检查门禁。'
            : '任务已建立，按 ' + configVersion + ' 的 ' + stages.length + ' 个阶段推进。目标我记下了，先确认验收条件，再拆工作项；涉及未授权资源会先发起申请。'
        }
      ],
      inspector: {
        goal: goal,
        success: [
          { text: success, done: false },
          { text: (memberName(verifierId)) + ' 确认交付版本与验收记录一致', done: false }
        ],
        stageNotes: stages.map(function (stage) { return stage.exit; }),
        workitems: [],
        artifacts: [],
        events: [
          { time: time, text: '任务创建，团队与编排快照固定', src: '创建人 ' + memberName(state.identity) },
          { time: time, text: '业务负责人 ' + memberName(ownerId) + '，验收人 ' + memberName(verifierId), src: '角色记录' }
        ],
        subscriptions: [
          { text: '阿蓝 监听验收条件确认事件，确认后自动拆解工作项。' }
        ],
        runtime: [
          ['并发', '0 / 5'],
          ['活跃执行', '1'],
          ['等待成员', '0'],
          ['本轮消耗', '0.2k tokens']
        ]
      }
    });

    state.activeId = id;
    state.taskSelected = id;
    state.tab = 'overview';
    closeTaskModal();
    setView('chat');
    renderAll();
    pushAudit({ time: time, actor: memberName(state.identity), member: state.identity, action: '创建任务', object: title + '，团队 ' + TEAM.version + ' / 编排 ' + configVersion, result: '成功', tone: 'ok' });
    toast('任务已创建：团队快照 ' + TEAM.version + '，编排快照 ' + configVersion + (lightweight ? '，轻量协作无阶段' : '，共 ' + stages.length + ' 个阶段'));
  }

  /* ---------- navigation ---------- */

  function selectConversation(id) {
    if (!id) return;
    state.activeId = id;
    state.tab = 'overview';
    const conv = activeConv();
    conv.unread = 0;
    $('#app').classList.remove('list-open');
    closeMentionMenu();
    renderAll();
  }

  function renderAll() {
    renderChannels();
    renderThread();
    renderInspector();
    scheduleInject();
  }

  /* ==========================================================
     view router
     ========================================================== */

  const VIEW_RENDERERS = {
    chat: renderAll,
    tasks: renderTasksView,
    orchestration: renderOrchestrationView,
    team: renderTeamView,
    artifacts: renderArtifactsView,
    attention: renderAttentionViewV2,
    ops: renderOpsView
  };

  function setView(name) {
    if (!VIEW_RENDERERS[name]) return;
    state.view = name;
    $$('.view').forEach(function (view) {
      view.classList.toggle('is-active', view.id === 'view-' + name);
    });
    $$('.rail-nav .rail-btn').forEach(function (btn) {
      if (btn.dataset.view === name) btn.setAttribute('aria-current', 'page');
      else btn.removeAttribute('aria-current');
    });
    $("#app").classList.remove('list-open');
    renderCurrentView();
  }

  function renderCurrentView() {
    const renderer = VIEW_RENDERERS[state.view];
    if (renderer) renderer();
    scheduleInject();
  }

  let injectTimer = null;
  function scheduleInject() {
    if (injectTimer) return;
    injectTimer = window.setTimeout(function () {
      injectTimer = null;
      if (window.CIMI_FLOWS && typeof window.CIMI_FLOWS.inject === 'function') {
        try { window.CIMI_FLOWS.inject(state.view); } catch (error) { console.error(error); }
      }
    }, 0);
  }

  function updateIdentityUI() {
    const avatarEl = document.getElementById('rail-avatar');
    const idBtn = document.getElementById('identity-btn');
    if (avatarEl) {
      const m = MEMBERS[state.identity];
      avatarEl.className = 'avatar tint-' + m.tint;
      avatarEl.textContent = m.short;
    }
    if (idBtn) {
      idBtn.title = '当前身份：' + memberName(state.identity) + '（点击切换）';
      idBtn.setAttribute('aria-label', '当前身份：' + memberName(state.identity) + '，点击切换');
    }
  }

  function setIdentity(id) {
    if (!MEMBERS[id]) return;
    state.identity = id;
    updateIdentityUI();
    refreshWorld();
    if (window.CIMI_FLOWS && CIMI_FLOWS.afterIdentity) CIMI_FLOWS.afterIdentity(id);
  }

  function memberState(id) {
    const tasks = conversations.filter(function (conv) { return conv.kind === 'task'; });
    let fallback = null;
    for (let i = 0; i < tasks.length; i += 1) {
      if (!MEMBERS[id]) break;
      const member = effectiveMemberState(tasks[i], id);
      if (!member) continue;
      if (!fallback) fallback = member;
      if (member.tone && member.tone !== 'idle') return member;
    }
    if (fallback) return fallback;
    for (let i = 0; i < conversations.length; i += 1) {
      const member = memberOf(conversations[i], id);
      if (member && member.stateText) return member;
    }
    return { stateText: '空闲', tone: 'idle', doing: '无活跃任务会话', wake: '人工' };
  }

  function taskAttention(conv) {
    return pendingDecisions(conv).length;
  }

  /* ---------- task center ---------- */

  function renderTasksView() {
    const filter = state.taskFilter;
    const tasks = conversations.filter(function (conv) { return conv.kind === 'task'; });
    const counts = {
      all: tasks.length + ARCHIVED_TASKS.length,
      running: tasks.filter(function (c) { return c.status.tone === 'run'; }).length,
      waiting: tasks.filter(function (c) { return c.status.tone === 'wait' || c.status.tone === 'fail'; }).length,
      attention: tasks.filter(function (c) { return taskAttention(c) > 0; }).length,
      archived: ARCHIVED_TASKS.length
    };
    const chips = [
      ['all', '全部', counts.all],
      ['running', '进行中', counts.running],
      ['waiting', '等待与阻塞', counts.waiting],
      ['attention', '有待办', counts.attention],
      ['archived', '已归档', counts.archived]
    ].map(function (item) {
      return '<button class="chip" type="button" data-task-filter="' + item[0] + '" aria-pressed="' + (filter === item[0]) + '">' +
        esc(item[1]) + '<span class="count">' + item[2] + '</span></button>';
    }).join('');

    let visible = tasks.slice();
    if (filter === 'running') visible = visible.filter(function (c) { return c.status.tone === 'run'; });
    if (filter === 'waiting') visible = visible.filter(function (c) { return c.status.tone === 'wait' || c.status.tone === 'fail'; });
    if (filter === 'attention') visible = visible.filter(function (c) { return taskAttention(c) > 0; });
    if (filter === 'archived') visible = [];

    const rows = visible.map(function (conv) {
      const attention = taskAttention(conv);
      return (
        '<button class="task-row' + (state.taskSelected === conv.id ? ' is-active' : '') + '" type="button" data-task-select="' + esc(conv.id) + '">' +
          '<span>' +
            '<span class="task-row-top">' +
              '<span class="task-row-title">' + esc(conv.title) + '</span>' +
              '<span class="pill ' + (conv.status.tone ? 'pill-' + conv.status.tone : '') + '">' + esc(conv.status.text) + '</span>' +
              (attention ? '<span class="tag tag-wait">' + attention + ' 项待办</span>' : '') +
            '</span>' +
            '<span class="task-row-meta">' +
              taskMetaItems(conv).slice(0, 5).map(function (item) {
                return '<span>' + esc(item.label) + ' ' + esc(item.value) + '</span>';
              }).join('') +
            '</span>' +
          '</span>' +
          '<span class="task-row-side"><span>' + esc(conv.time) + '</span><span>' + esc(conv.preview.slice(0, 18)) + '</span></span>' +
        '</button>'
      );
    }).join('');

    if (filter === 'archived') {
      visible = [];
    }
    const archiveRows = (filter === 'all' || filter === 'archived')
      ? ARCHIVED_TASKS.map(function (task) {
        return (
          '<button class="task-row' + (state.taskSelected === task.id ? ' is-active' : '') + '" type="button" data-task-select="' + esc(task.id) + '">' +
            '<span>' +
              '<span class="task-row-top">' +
                '<span class="task-row-title">' + esc(task.title) + '</span>' +
                '<span class="pill">' + esc(task.status) + '</span>' +
              '</span>' +
              '<span class="task-row-meta"><span>' + esc(task.team) + '</span><span>负责人 ' + esc(task.owner) + '</span><span>归档 ' + esc(task.closed) + '</span></span>' +
            '</span>' +
            '<span class="task-row-side"><span>只读</span></span>' +
          '</button>'
        );
      }).join('')
      : '';

    const listContent = rows || archiveRows
      ? rows + archiveRows
      : '<div class="empty"><b>这个筛选下没有任务</b><p>切换到全部，或从右侧发起一个新任务。</p></div>';
    const archiveShown = (filter === 'all' || filter === 'archived') ? ARCHIVED_TASKS.length : 0;

    $('#tasks-body').innerHTML =
      '<div class="stack">' +
        '<div class="toolbar"><div class="chips">' + chips + '</div></div>' +
        '<div class="split-view">' +
          '<div class="card">' +
            '<div class="card-head">' + icon('i-tasks') + '<span class="card-title">任务列表</span>' +
              '<span class="card-meta">' + visible.length + ' 个进行中，' + archiveShown + ' 个归档</span>' +
            '</div>' +
            '<div class="card-body is-tight"><div class="task-list">' + listContent + '</div></div>' +
          '</div>' +
          '<div class="stack">' + renderTaskDetail() + '</div>' +
        '</div>' +
      '</div>';
  }

  function selectedTask() {
    const conv = conversations.find(function (c) { return c.id === state.taskSelected && c.kind === 'task'; });
    if (conv) return { conv: conv };
    const archived = ARCHIVED_TASKS.find(function (t) { return t.id === state.taskSelected; });
    return archived ? { archived: archived } : null;
  }

  function renderTaskDetail() {
    const selected = selectedTask();
    if (!selected) {
      return '<div class="card"><div class="card-body"><div class="empty"><b>选择一个任务</b><p>左侧列表里的任务会在右侧显示目标、阶段、成员与产物。</p></div></div></div>';
    }
    if (selected.archived) {
      const task = selected.archived;
      return (
        '<div class="card">' +
          '<div class="card-head">' + icon('i-tasks') + '<span class="card-title">' + esc(task.title) + '</span><span class="card-meta">已归档</span></div>' +
          '<div class="card-body"><div class="stack">' +
            '<div class="detail-block"><span class="detail-label">任务目标</span><p class="detail-text">' + esc(task.goal) + '</p></div>' +
            '<div class="detail-block"><span class="detail-label">成功条件</span><ul class="check-list">' + task.success.map(function (s) {
              return '<li class="is-done">' + icon('i-check') + esc(s) + '</li>';
            }).join('') + '</ul></div>' +
            '<div class="detail-block"><span class="detail-label">产物</span><div class="detail-list">' + task.artifacts.map(function (a) {
              return '<div class="detail-row">' + icon('i-file') + '<span>' + esc(a) + '</span><span class="tag tag-ok">已归档</span></div>';
            }).join('') + '</div></div>' +
            '<div class="detail-block"><span class="detail-label">决策记录</span><div class="detail-list">' + task.decisions.map(function (d) {
              return '<div class="detail-row">' + icon('i-check') + '<span>' + esc(d) + '</span></div>';
            }).join('') + '</div></div>' +
            '<p class="hint">归档任务只读，不能再唤醒成员或提交新产物；历史与审计保留。</p>' +
          '</div></div>' +
        '</div>'
      );
    }

    const conv = selected.conv;
    const attention = taskAttention(conv);
    const hasStages = conv.stages && conv.stages.length > 0;
    const stages = hasStages ? conv.stages.map(function (stage, index) {
      return (
        '<button class="stage' + (index < conv.stageIndex ? ' is-done' : index === conv.stageIndex ? ' is-current' : '') + '" type="button" data-task-stage="' + index + '">' +
          '<b>' + esc(stage.code) + '</b><span>' + esc(stage.name) + '</span>' +
        '</button>'
      );
    }).join('') : '';
    const pending = pendingDecisions(conv);
    return (
      '<div class="card">' +
        '<div class="card-head">' + icon('i-target') + '<span class="card-title">' + esc(conv.title) + '</span>' +
          '<span class="pill ' + (conv.status.tone ? 'pill-' + conv.status.tone : '') + '">' + esc(conv.status.text) + '</span>' +
          '<span class="card-meta">' + esc(configLabel(conv)) + '</span>' +
        '</div>' +
        '<div class="card-body"><div class="stack">' +
          '<div class="detail-block"><span class="detail-label">任务目标</span><p class="detail-text">' + esc(conv.inspector.goal) + '</p></div>' +
          '<div class="detail-block"><span class="detail-label">责任</span><div class="detail-list">' +
            '<div class="detail-row">' + avatar(conv.ownerId) + '<span>业务负责人 <b>' + esc(memberName(conv.ownerId)) + '</b></span></div>' +
            '<div class="detail-row">' + avatar(conv.verifierId) + '<span>验收人 <b>' + esc(memberName(conv.verifierId)) + '</b></span><span class="hint">当前执行 ' + esc(currentExecutor(conv)) + '</span></div>' +
          '</div></div>' +
          '<div class="detail-block"><span class="detail-label">成功条件</span><ul class="check-list">' + conv.inspector.success.map(function (s) {
            return '<li class="' + (s.done ? 'is-done' : '') + '">' + icon(s.done ? 'i-check' : 'i-circle') + esc(s.text) + '</li>';
          }).join('') + '</ul></div>' +
          '<div class="detail-block"><span class="detail-label">' + (hasStages ? '阶段' : '协作方式') + '</span>' +
            (hasStages
              ? '<div class="stages">' + stages + '</div><p class="stage-note">' + esc(stageNote(conv)) + '</p>'
              : '<p class="stage-note">轻量协作：无结构化阶段，工作项直接推进；强制审批动作执行前仍检查门禁。</p>') +
          '</div>' +
          '<div class="detail-block"><span class="detail-label">成员</span><div class="detail-list">' + taskMemberIds(conv).slice(0, 5).map(function (id) {
            const member = effectiveMemberState(conv, id);
            return '<div class="detail-row">' + avatar(id) + '<span><b>' + esc(memberName(id)) + '</b> ' + esc(memberRoleLabel(conv, id)) + ' · ' + esc(member.doing) + '</span>' +
              '<span class="tag ' + (member.tone === 'work' ? 'tag-run' : member.tone === 'wait' ? 'tag-wait' : member.tone === 'ok' ? 'tag-ok' : '') + '">' + esc(member.stateText) + '</span></div>';
          }).join('') + '</div></div>' +
          '<div class="detail-block"><span class="detail-label">工作项</span><div class="detail-list">' + workitemsOf(conv.id).map(function (w) {
            return '<div class="detail-row"><span class="id">' + esc(w.id) + '</span><span>' + esc(w.title) + '</span>' +
              '<span class="hint">' + esc(memberName(w.assigneeId)) + '</span><span class="tag ' + (w.tone || '') + '">' + esc(w.status) + '</span></div>';
          }).join('') + '</div></div>' +
          (attention
            ? '<div class="detail-block"><span class="detail-label">需要处理</span><div class="detail-list">' + pending.map(function (block) {
              return '<div class="detail-row">' + icon('i-clock') + '<span>' + esc(block.title) + '</span><span class="tag tag-wait">待处理</span></div>';
            }).join('') + '</div></div>'
            : '') +
        '</div></div>' +
        '<div class="card-foot">' +
          '<button class="btn-ghost" type="button" data-task-open="' + esc(conv.id) + '">打开会话</button>' +
          '<button class="linkbtn" type="button" data-view="orchestration">查看编排配置</button>' +
        '</div>' +
      '</div>'
    );
  }

  function stageNote(conv) {
    const stage = conv.stages[conv.stageIndex];
    if (!stage) return '';
    return (stage.code || '') + ' ' + (stage.name || '') + '：' + (stage.note || stage.exit || '');
  }

  /* ---------- team ---------- */

  function renderTeamView() {
    const memberRows = TEAM.memberIds.map(function (id) {
      const m = MEMBERS[id];
      const ms = memberState(id);
      const taskCount = conversations.filter(function (conv) {
        return conv.kind === 'task' && taskMemberIds(conv).indexOf(id) >= 0;
      }).length;
      return (
        '<tr>' +
          '<td><div class="member-cell">' + avatar(id) + '<span><b>' + esc(m.name) + '</b><small>' + esc(m.role) + '</small></span></div></td>' +
          '<td>' + (m.kind === 'human' ? '真人' : 'Agent') + '</td>' +
          '<td>' + esc(m.role) + '</td>' +
          '<td><span class="tag ' + (ms.tone === 'work' ? 'tag-run' : ms.tone === 'wait' ? 'tag-wait' : ms.tone === 'ok' ? 'tag-ok' : '') + '">' + esc(ms.stateText) + '</span></td>' +
          '<td class="hint">' + esc(ms.wake) + '</td>' +
          '<td class="num">' + taskCount + ' 个任务</td>' +
          '<td class="cell-actions"><button class="linkbtn" type="button" data-flow-action="member.edit" data-target="' + esc(id) + '">调整</button></td>' +
        '</tr>'
      );
    }).join('');

    const roleRows = TEAM.roles.map(function (role) {
      const cell = function (value) {
        return '<td class="' + (value ? 'is-yes' : 'is-no') + '">' + (value ? icon('i-check') : '无') + '</td>';
      };
      return (
        '<tr>' +
          '<td><b>' + esc(role.role) + '</b></td>' +
          '<td class="hint">' + esc(role.who) + '</td>' +
          cell(role.discussion) + cell(role.task) + cell(role.claim) + cell(role.approve) + cell(role.pause) + cell(role.artifact) + cell(role.manage) +
        '</tr>'
      );
    }).join('');

    const resourceRows = Object.keys(RESOURCES).map(function (key) {
      const resource = RESOURCES[key];
      const granted = resource.state === 'granted';
      return (
        '<tr>' +
          '<td><b>' + esc(resource.name) + '</b></td>' +
          '<td>' + esc(resource.type) + '</td>' +
          '<td>' + esc(resource.scope) + '</td>' +
          '<td><span class="tag ' + (granted ? 'tag-ok' : resource.state === 'revoked' ? 'tag-fail' : 'tag-wait') + '">' + (granted ? '已授权' : resource.state === 'revoked' ? '已撤销' : '待授权') + '</span>' +
            (resource.revokedAt ? '<span class="hint"> ' + esc(resource.revokedAt) + '</span>' : '') + '</td>' +
          '<td class="cell-actions"><button class="linkbtn" type="button" data-flow-action="resource.toggle" data-target="' + esc(resource.name) + '">' + (granted ? '撤销' : '授权') + '</button></td>' +
        '</tr>'
      );
    }).join('');

    const memoryRows = TEAM.memory.map(function (entry, index) {
      return (
        '<div class="memory-item">' + icon('i-layers') +
          '<div><div class="memory-text">' + esc(entry.text) + '</div>' +
            '<div class="memory-meta">来源：' + esc(entry.source) + '　适用：' + esc(entry.scope) + '</div>' +
          '</div>' +
          '<button class="icon-btn" type="button" data-memory="' + index + '" aria-label="移除记忆" title="移除这条记忆">' +
            '<svg aria-hidden="true"><use href="#i-x"/></svg></button>' +
        '</div>'
      );
    }).join('');

    const versionRows = TEAM.versions.map(function (version) {
      const active = version.v === TEAM.version;
      const projectTag = version.v === PROJECT.enabledTeamVersion ? '项目已启用' : '';
      return (
        '<div class="version-row"><b>' + esc(version.v) + '</b><span>' + esc(version.note) + '</span>' +
          (projectTag ? '<span class="tag tag-ok">' + projectTag + '</span>' : '') +
          '<span class="tag ' + (active ? 'tag-run' : '') + '">' + esc(active ? '已启用' : version.state) + '</span>' +
          (active ? '' : '<button class="linkbtn" type="button" data-flow-action="team.enableVersion" data-target="' + esc(version.v) + '">启用</button>') +
        '</div>'
      );
    }).join('');

    $('#team-body').innerHTML =
      '<div class="stack">' +
        '<div class="card">' +
          '<div class="card-head">' + icon('i-package') + '<span class="card-title">项目内启用与 Pack 委托</span>' +
            '<span class="card-meta">' + esc(PROJECT.name) + ' · ' + esc(PROJECT.id) + '</span></div>' +
          '<div class="card-body"><div class="detail-list">' +
            '<div class="detail-row"><span>项目内启用版本</span><span class="tag ' + (PROJECT.authorized ? 'tag-ok' : 'tag-fail') + '">' + esc(PROJECT.enabledTeamVersion) + (PROJECT.authorized ? ' 已授权' : ' 未授权') + '</span></div>' +
            '<div class="detail-row"><span>团队当前启用</span><span class="tag tag-run">' + esc(TEAM.version) + '</span><span class="hint">新任务使用此版本，已有任务保持快照</span></div>' +
            '<div class="detail-row"><span>Pack 委托</span><span class="hint">' + (PROJECT.delegations.length ? PROJECT.delegations.length + ' 个任务已受理' : '尚未委托') + '</span>' +
              '<button class="linkbtn" type="button" data-flow-action="pack.open">打开 Pack 项目卡</button></div>' +
          '</div></div>' +
          '<div class="drawer-actions" style="padding:0 16px 14px">' +
            '<button class="btn-ghost" type="button" data-flow-action="project.enable">项目内启用配置</button>' +
            '<button class="btn-ghost" type="button" data-flow-action="team.invite">邀请 / 临时组队</button>' +
            '<button class="btn-primary" type="button" data-flow-action="pack.delegate">从 Pack 委托任务</button>' +
          '</div>' +
        '</div>' +
        '<div class="grid-2">' +
          '<div class="card">' +
            '<div class="card-head">' + icon('i-users') + '<span class="card-title">成员与角色</span><span class="card-meta">' + TEAM.memberIds.length + ' 位成员</span></div>' +
            '<div class="table-wrap"><table class="table"><thead><tr><th>成员</th><th>类型</th><th>角色</th><th>当前状态</th><th>唤醒条件</th><th>参与</th><th></th></tr></thead><tbody>' + memberRows + '</tbody></table></div>' +
            '<div class="card-foot">运行时人工增删成员；加入后只获得许可上下文，离开后停止新任务分配。</div>' +
          '</div>' +
          '<div class="card">' +
            '<div class="card-head">' + icon('i-shield') + '<span class="card-title">角色与权限</span><span class="card-meta">最小权限</span></div>' +
            '<div class="table-wrap"><table class="table matrix"><thead><tr><th>角色</th><th>成员</th><th>讨论</th><th>建任务</th><th>认领</th><th>审批</th><th>暂停</th><th>产物</th><th>管理</th></tr></thead><tbody>' + roleRows + '</tbody></table></div>' +
            '<div class="card-foot">Leader 不自动获得所有权限；审批与执行授权分开配置。</div>' +
          '</div>' +
        '</div>' +
        '<div class="grid-2">' +
          '<div class="card">' +
            '<div class="card-head">' + icon('i-lock') + '<span class="card-title">资源授权</span><span class="card-meta">按任务校验</span></div>' +
            '<div class="table-wrap"><table class="table"><thead><tr><th>资源</th><th>类型</th><th>范围</th><th>状态</th><th></th></tr></thead><tbody>' + resourceRows + '</tbody></table></div>' +
            '<div class="card-foot">共享工作区不等于共享凭据；每次访问取团队、任务与成员权限的交集。</div>' +
          '</div>' +
          '<div class="card">' +
            '<div class="card-head">' + icon('i-layers') + '<span class="card-title">团队记忆</span><span class="card-meta">授权后跨任务复用</span></div>' +
            '<div class="card-body">' + memoryRows + '</div>' +
            '<div class="card-foot">候选经验需人工查看；来源与适用范围可追溯，过期经验可标记。</div>' +
          '</div>' +
        '</div>' +
        '<div class="grid-2">' +
          '<div class="card">' +
            '<div class="card-head">' + icon('i-branch') + '<span class="card-title">配置版本</span><span class="card-meta">当前 ' + esc(TEAM.version) + '</span></div>' +
            '<div class="card-body">' + versionRows + '</div>' +
            '<div class="card-foot">新任务使用启用版本；已有任务保持启动快照。</div>' +
          '</div>' +
          '<div class="card">' +
            '<div class="card-head">' + icon('i-tasks') + '<span class="card-title">模板与复用</span><span class="card-meta">固定团队</span></div>' +
            '<div class="card-body">' +
              '<div class="detail-list">' +
                '<div class="detail-row"><span>研发交付模板 · 6 个阶段</span><button class="linkbtn" type="button" data-toast="复制模板会重新校验成员与资源授权，凭证与运行历史不随模板复制">复制</button></div>' +
                '<div class="detail-row"><span>数据归因模板 · 4 个阶段</span><button class="linkbtn" type="button" data-toast="复制模板会重新校验成员与资源授权，凭证与运行历史不随模板复制">复制</button></div>' +
                '<div class="detail-row"><span>临时排障模板 · 3 个阶段</span><button class="linkbtn" type="button" data-toast="复制模板会重新校验成员与资源授权，凭证与运行历史不随模板复制">复制</button></div>' +
              '</div>' +
              '<p class="hint">同一 Team 并行承接 2 个任务；成员会话、授权与产物按任务隔离。</p>' +
            '</div>' +
          '</div>' +
        '</div>' +
        '<div id="flow-team-extra"></div>' +
      '</div>';
  }

  /* ---------- artifacts ---------- */

  function selectedArtifact() {
    return ARTIFACTS.find(function (a) { return a.id === state.artifactSelected; }) || ARTIFACTS[0];
  }

  function renderArtifactsView() {
    const groups = [
      { task: '支付 P95 超时修复', items: ARTIFACTS.filter(function (a) { return a.taskId === 'task-pay'; }) },
      { task: '华东退货归因', items: ARTIFACTS.filter(function (a) { return a.taskId === 'task-return'; }) }
    ];
    const list = groups.map(function (group) {
      return (
        '<div class="list-label">' + esc(group.task) + '</div>' +
        group.items.map(function (artifact) {
          return (
            '<button class="artifact-row' + (state.artifactSelected === artifact.id ? ' is-active' : '') + '" type="button" data-artifact="' + esc(artifact.id) + '">' +
              '<span>' +
                '<span class="artifact-name">' + icon('i-file') + esc(artifact.name) + '</span>' +
                '<span class="artifact-meta">' + esc(artifact.workitem) + '　' + esc(artifact.kind) + '　更新 ' + esc(artifact.updated) + '</span>' +
              '</span>' +
              '<span><span class="tag ' + (artifact.tone ? 'tag-' + artifact.tone : '') + '">' + esc(artifact.state) + '</span></span>' +
            '</button>'
          );
        }).join('')
      );
    }).join('');

    $('#artifacts-body').innerHTML =
      '<div class="split-view">' +
        '<div class="card">' +
          '<div class="card-head">' + icon('i-box') + '<span class="card-title">全部产物</span><span class="card-meta">' + ARTIFACTS.length + ' 个文件</span></div>' +
          '<div class="card-body is-tight"><div class="artifact-list">' + list + '</div></div>' +
          '<div class="card-foot">' + icon('i-shield') + '<span>预览按任务受众校验权限；撤权后历史摘要同样按当前受众过滤。</span></div>' +
        '</div>' +
        '<div class="stack">' + renderArtifactDetail() + '</div>' +
      '</div>';
  }

  function renderArtifactDetail() {
    const artifact = selectedArtifact();
    const versionIndex = Math.min(state.artifactVersion, artifact.versions.length - 1);
    const version = artifact.versions[versionIndex];
    const conflict = artifact.conflict;

    const versionButtons = artifact.versions.map(function (item, index) {
      return '<button class="version-row" type="button" data-artifact-version="' + index + '" style="width:100%;text-align:left;background:none;border:0;border-bottom:1px solid var(--line-2);cursor:pointer">' +
        '<b>' + esc(item.version) + '</b><span>' + esc(item.note) + '</span>' +
        (item.state ? '<span class="tag">' + esc(item.state) + '</span>' : '') +
        '<span class="tag ' + (index === versionIndex ? 'tag-run' : '') + '">' + (index === versionIndex ? '查看中' : esc(item.time)) + '</span>' +
      '</button>';
    }).join('');

    const reviewRows = artifact.reviews.map(function (review) {
      return '<div class="detail-row"><b>' + esc(review.by) + '</b><span>' + esc(review.text) + '</span>' +
        '<span class="tag ' + (review.state === '通过' ? 'tag-ok' : review.state === '冲突' ? 'tag-fail' : 'tag-wait') + '">' + esc(review.state) + '</span></div>';
    }).join('');

    let conflictBlock = '';
    if (conflict) {
      if (conflict.resolved) {
        conflictBlock = '<div class="validation is-ok">' + icon('i-check') + '<span>冲突已解决：' + esc(conflict.resolution || '') + '</span></div>';
      } else {
        conflictBlock =
          '<div class="validation is-bad">' + icon('i-alert') + '<span>并发修改未确认：同一文件被两个成员修改，不能静默覆盖。</span></div>' +
          '<div class="diff-grid">' +
            '<div class="diff-col"><span class="diff-title">' + esc(conflict.left.label) + '</span>' + conflict.left.lines.map(function (line) {
              return '<span class="diff-line diff-del">' + esc(line) + '</span>';
            }).join('') + '</div>' +
            '<div class="diff-col"><span class="diff-title">' + esc(conflict.right.label) + '</span>' + conflict.right.lines.map(function (line) {
              return '<span class="diff-line diff-add">' + esc(line) + '</span>';
            }).join('') + '</div>' +
          '</div>' +
          '<div class="cactions">' +
            '<button class="btn-ghost" type="button" data-flow-action="artifact.conflict" data-target="left">采用 ' + esc(conflict.left.label.split(' · ')[0]) + '</button>' +
            '<button class="btn-ghost" type="button" data-flow-action="artifact.conflict" data-target="right">采用 ' + esc(conflict.right.label.split(' · ')[0]) + '</button>' +
            '<button class="btn-primary" type="button" data-flow-action="artifact.conflict" data-target="merge">创建合并工作项</button>' +
          '</div>';
      }
    }
    if (artifact.mergeWorkitemId && WORKITEMS[artifact.mergeWorkitemId]) {
      conflictBlock += '<div class="record-note is-warn">' + icon('i-merge') +
        '<span>已生成合并工作项 ' + esc(artifact.mergeWorkitemId) + '，可跟踪处理人、来源版本与结果。</span>' +
        '<button class="linkbtn" type="button" data-flow-action="workitem.open" data-target="' + esc(artifact.mergeWorkitemId) + '">打开合并工作项</button></div>';
    }

    return (
      '<div class="card">' +
        '<div class="card-head">' + icon('i-file') + '<span class="card-title">' + esc(artifact.name) + '</span>' +
          '<span class="tag ' + (artifact.tone ? 'tag-' + artifact.tone : '') + '">' + esc(artifact.state) + '</span>' +
          '<span class="card-meta">' + esc(artifact.version) + '</span>' +
        '</div>' +
        '<div class="card-body"><div class="stack">' +
          '<div class="detail-block"><span class="detail-label">预览 · ' + esc(version.version) + '</span>' +
            '<pre class="preview-block">' + esc(version.preview) + '</pre></div>' +
          '<div class="detail-block"><span class="detail-label">版本历史</span>' + versionButtons + '</div>' +
          '<div class="detail-block"><span class="detail-label">验收记录</span><div class="detail-list">' + reviewRows + '</div></div>' +
          '<div class="detail-block"><span class="detail-label">访问与关联</span>' +
            '<div class="detail-row">' + icon('i-lock') + '<span>访问：' + esc(artifact.access) + '</span></div>' +
            '<div class="detail-row">' + icon('i-tasks') + '<span>关联：' + esc(artifact.task) + ' / ' + esc(artifact.workitem) + '</span></div>' +
          '</div>' +
          (conflictBlock ? '<div class="detail-block"><span class="detail-label">并发冲突</span>' + conflictBlock + '</div>' : '') +
        '</div></div>' +
        '<div class="card-foot">产物按版本和输入版本独立验证；测试 v2 的报告不会自动证明 v3。</div>' +
      '</div>'
    );
  }

  /* ---------- attention (records) ---------- */

  function collectAttentionV2() {
    const all = Object.keys(DECISIONS).map(function (id) { return DECISIONS[id]; });
    return {
      pending: all.filter(function (record) { return record.state === 'pending'; }),
      resolved: all.filter(function (record) { return record.state !== 'pending'; })
    };
  }

  function attentionKindLabel(record) {
    const map = {
      'release-approval': ['审批', 'wait'],
      'data-authorization': ['授权', 'wait'],
      handoff: ['交接', 'review'],
      verification: ['定向验证', 'review'],
      adjudication: ['争议裁决', 'review'],
      merge: ['合并确认', 'review'],
      'pack-acceptance': ['业务验收', 'wait'],
      'late-result': ['迟到结果复核', 'review']
    };
    return map[record.kind] || ['待办', 'wait'];
  }

  function renderAttentionViewV2() {
    const data = collectAttentionV2();
    const pending = data.pending;
    const resolved = data.resolved;
    const count = document.getElementById('attention-count');
    if (count) count.textContent = pending.length + ' 项待处理';

    const chips =
      '<button class="chip" type="button" data-attention-tab="pending" aria-pressed="' + (state.attentionTab === 'pending') + '">待处理<span class="count">' + pending.length + '</span></button>' +
      '<button class="chip" type="button" data-attention-tab="resolved" aria-pressed="' + (state.attentionTab === 'resolved') + '">已处理<span class="count">' + resolved.length + '</span></button>';

    let content = '';
    if (state.attentionTab === 'resolved') {
      content = '<div class="card">' +
        '<div class="card-head">' + icon('i-check') + '<span class="card-title">已处理的决定</span><span class="card-meta">' + resolved.length + ' 条</span></div>' +
        '<div class="table-wrap"><table class="table"><thead><tr><th>任务</th><th>事项</th><th>针对版本</th><th>处理结果</th><th>处理人</th><th>状态</th></tr></thead><tbody>' +
        resolved.map(function (record) {
          const ok = ['approved', 'granted', 'accepted', 'passed'].indexOf(record.state) >= 0;
          const conv = taskById(record.taskId);
          return '<tr><td>' + esc(conv ? conv.title : record.taskId) + '</td><td>' + esc(record.title) + '</td>' +
            '<td>' + esc(record.targetVersion || '') + '</td>' +
            '<td>' + esc((record.outcome || '') + (record.reason ? '（' + record.reason + '）' : '')) + '</td>' +
            '<td>' + esc(record.decidedBy ? memberName(record.decidedBy) : '') + ' ' + esc(record.decidedAt || '') + '</td>' +
            '<td><span class="tag ' + (ok ? 'tag-ok' : 'tag-fail') + '">' + (ok ? '通过' : '驳回') + '</span></td></tr>';
        }).join('') +
        '</tbody></table></div>' +
        '<div class="card-foot">同一决定只记录一次；群聊、待办中心与 Pack 显示同一结果。</div>' +
      '</div>';
    } else if (!pending.length) {
      content = '<div class="card"><div class="card-body"><div class="empty"><b>没有等待处理的待办</b><p>审批、授权、交接、验证与裁决处理后会在已处理列表，并同步到会话与 Pack。</p></div></div></div>';
    } else {
      content = '<div class="card">' +
        '<div class="card-head">' + icon('i-bell') + '<span class="card-title">待处理</span><span class="card-meta">同一决定多入口只处理一次</span></div>' +
        '<div class="attention-list">' + pending.map(function (record) {
          const kind = attentionKindLabel(record);
          const handler = record.reassignedTo || decisionHandler(record);
          const conv = taskById(record.taskId);
          const eligible = eligibleNames(record);
          const can = canDecide(record);
          return '<div class="attention-item">' +
            '<span class="tag tag-' + kind[1] + '">' + kind[0] + '</span>' +
            '<div>' +
              '<div class="attention-title">' + esc(record.title) + '</div>' +
              '<div class="attention-meta">' +
                '<span>任务：<b>' + esc(conv ? conv.title : record.taskId) + '</b></span>' +
                '<span>针对：<b>' + esc(record.targetVersion || '当前版本') + '</b></span>' +
                '<span>当前处理人：<b>' + esc(memberName(handler)) + '</b></span>' +
                '<span>可处理：' + esc(eligible) + '</span>' +
                '<span>超时：升级给 ' + esc(memberName(record.escalatedTo)) + (record.escalatedAt ? '（已升级 ' + record.escalatedAt + '）' : '') + '</span>' +
              '</div>' +
              (can ? '' : '<div class="hint">当前身份 ' + esc(memberName(state.identity)) + ' 无处理资格，可切换身份或转派。</div>') +
            '</div>' +
            '<div class="attention-actions">' +
              '<button class="btn-ghost" type="button" data-attend="' + esc(record.taskId + '|' + record.id) + '">去处理</button>' +
              '<button class="btn-ghost" type="button" data-flow-action="decision.transfer" data-target="' + esc(record.id) + '" data-from="attention">转派</button>' +
              '<button class="btn-ghost" type="button" data-flow-action="decision.escalate" data-target="' + esc(record.id) + '">超时</button>' +
            '</div>' +
          '</div>';
        }).join('') + '</div>' +
        '<div class="card-foot">群聊、注意力中心与 Pack 指向同一条决定记录；处理后其他入口显示已有决定。</div>' +
      '</div>';
    }

    return '<div class="split-view">' +
      '<div class="stack">' +
        '<div class="toolbar">' +
          '<div class="chips">' + chips + '</div>' +
          '<span class="identity-chip">' + avatar(state.identity) + esc(memberName(state.identity)) +
            '<button class="linkbtn" type="button" data-flow-action="identity.open">切换</button></span>' +
        '</div>' +
        content +
      '</div>' +
      '<div class="stack">' +
        '<div class="card">' +
          '<div class="card-head">' + icon('i-clock') + '<span class="card-title">超时与升级</span><span class="card-meta">' + pending.length + ' 项计时中</span></div>' +
          '<div class="card-body"><div class="detail-list">' +
            (pending.length
              ? pending.map(function (record) {
                const handler = record.reassignedTo || decisionHandler(record);
                return '<div class="detail-row">' + icon('i-clock') + '<span>' + esc(record.title) + '</span>' +
                  '<span class="tag tag-wait">' + esc(memberName(handler)) + '</span><span class="hint">升级 ' + esc(memberName(record.escalatedTo)) + '</span></div>';
              }).join('')
              : '<p class="hint">没有正在计时的待办。</p>') +
          '</div></div>' +
          '<div class="card-foot">逾期先提醒或转交升级人；只有合格处理人实际作出决定才解除等待。</div>' +
        '</div>' +
        '<div class="card">' +
          '<div class="card-head">' + icon('i-info') + '<span class="card-title">处理规则</span><span class="card-meta">多入口同步</span></div>' +
          '<div class="card-body"><ul class="check-list">' +
            '<li>' + icon('i-check') + '每项待办由拥有该决定的系统保存，其他入口只显示投影。</li>' +
            '<li>' + icon('i-check') + '在群聊里确认后，Pack 与待办中心同步显示同一结果。</li>' +
            '<li>' + icon('i-check') + '已读与已处理分别记录；转派后旧卡片显示最新处理人。</li>' +
            '<li>' + icon('i-check') + '只有拥有资格的人能提交决定，Agent 不能代替真人裁决。</li>' +
          '</ul></div>' +
        '</div>' +
        '<div class="card">' +
          '<div class="card-head">' + icon('i-check') + '<span class="card-title">最近处理</span><span class="card-meta">' + resolved.length + ' 条</span></div>' +
          '<div class="card-body"><div class="detail-list">' +
            (resolved.length
              ? resolved.slice(-4).reverse().map(function (record) {
                const conv = taskById(record.taskId);
                return '<div class="detail-row">' + icon('i-check') + '<span>' + esc(record.title) + '</span>' +
                  '<span class="hint">' + esc(conv ? conv.title : '') + ' · ' + esc(record.decidedBy ? memberName(record.decidedBy) : '') + '</span></div>';
              }).join('')
              : '<p class="hint">还没有处理记录。</p>') +
          '</div></div>' +
        '</div>' +
      '</div>' +
    '</div>';
  }

  /* ---------- operations ---------- */

  function renderOpsView() {
    const budget = state.budget;
    const tokenPercent = Math.min(100, Math.round((budget.tokensUsed / budget.tokensLimit) * 100));
    const concurrencyPercent = Math.min(100, Math.round((budget.concurrency / budget.concurrencyLimit) * 100));
    const runningTasks = conversations.filter(function (c) { return c.kind === 'task' && c.status.tone === 'run'; }).length;
    const waitingMembers = conversations.reduce(function (sum, conv) {
      if (conv.kind !== 'task') return sum;
      return sum + conv.members.filter(function (m) { return m.tone === 'wait'; }).length;
    }, 0);

    const stats =
      '<div class="stat-grid">' +
        '<div class="stat"><div class="stat-label">运行中任务</div><div class="stat-value">' + runningTasks + '</div><div class="stat-note">同一 Team 并行，会话与产物隔离</div></div>' +
        '<div class="stat"><div class="stat-label">活跃执行</div><div class="stat-value">' + budget.concurrency + '</div><div class="stat-note">并发上限 ' + budget.concurrencyLimit + '</div></div>' +
        '<div class="stat"><div class="stat-label">等待成员</div><div class="stat-value">' + waitingMembers + '</div><div class="stat-note">等待不占执行槽位</div></div>' +
        '<div class="stat"><div class="stat-label">本轮消耗</div><div class="stat-value">' + budget.tokensUsed.toFixed(1) + 'k</div><div class="stat-note">上限 ' + budget.tokensLimit + 'k tokens</div></div>' +
      '</div>';

    const budgetCard =
      '<div class="card">' +
        '<div class="card-head">' + icon('i-pulse') + '<span class="card-title">预算与限额</span><span class="card-meta">超限停止新调度</span></div>' +
        '<div class="card-body">' +
          '<div class="meter-row"><div class="meter-head"><span>Token</span><b>' + budget.tokensUsed.toFixed(1) + 'k / ' + budget.tokensLimit + 'k</b></div>' +
            '<div class="meter"><span style="width:' + tokenPercent + '%"></span></div></div>' +
          '<div class="meter-row"><div class="meter-head"><span>并发</span><b>' + budget.concurrency + ' / ' + budget.concurrencyLimit + '</b></div>' +
            '<div class="meter"><span style="width:' + concurrencyPercent + '%"></span></div></div>' +
          '<div class="meter-row"><div class="meter-head"><span>活跃执行时长</span><b>' + budget.durationUsed + ' / ' + budget.durationLimit + '</b></div>' +
            '<div class="meter is-warm"><span style="width:40%"></span></div></div>' +
          '<p class="hint">等待事件的墙钟时间与活跃执行时间分开统计；超限会进入队列并通知负责人。</p>' +
        '</div>' +
      '</div>';

    const anomalyCard =
      '<div class="card">' +
        '<div class="card-head">' + icon('i-alert') + '<span class="card-title">异常识别</span><span class="card-meta">基础规则</span></div>' +
        '<div class="card-body"><div class="detail-list">' + state.anomalies.map(function (item) {
          return '<div class="detail-row">' + icon(item.level === 'ok' ? 'i-check' : 'i-alert') +
            '<span><b>' + esc(item.title) + '</b><br><span class="hint">' + esc(item.detail) + '</span></span>' +
            '<span class="tag ' + (item.level === 'ok' ? 'tag-ok' : item.level === 'warn' ? 'tag-fail' : 'tag-wait') + '">' + esc(item.level === 'ok' ? '已去重' : item.level === 'warn' ? '需关注' : '等待') + '</span>' +
            '<span class="hint">' + esc(item.time) + '</span></div>';
        }).join('') + '</div></div>' +
        '<div class="card-foot">长期阻塞、重复认领、无进展循环与权限拒绝会进入这里。</div>' +
      '</div>';

    const auditCard =
      '<div class="card">' +
        '<div class="card-head">' + icon('i-shield') + '<span class="card-title">审计记录</span><span class="card-meta">真实操作者与代理执行</span></div>' +
        '<div class="table-wrap"><table class="table"><thead><tr><th>时间</th><th>操作者</th><th>动作</th><th>对象</th><th>结果</th></tr></thead><tbody>' +
        auditLog.map(function (row) {
          return '<tr><td class="num">' + esc(row.time) + '</td>' +
            '<td><div class="member-cell">' + (row.member ? avatar(row.member) : '') + '<span><b>' + esc(row.actor) + '</b></span></div></td>' +
            '<td>' + esc(row.action) + '</td><td>' + esc(row.object) + '</td>' +
            '<td><span class="tag ' + (row.tone ? 'tag-' + row.tone : '') + '">' + esc(row.result) + '</span></td></tr>';
        }).join('') +
        '</tbody></table></div>' +
        '<div class="card-foot">未授权调用被拒绝也会记录；审计查看本身也需要权限。</div>' +
      '</div>';

    const subsCard =
      '<div class="card">' +
        '<div class="card-head">' + icon('i-zap') + '<span class="card-title">订阅与 Hook</span><span class="card-meta">任务结束自动清理</span></div>' +
        '<div class="card-body"><div class="detail-list">' + state.subs.map(function (sub, index) {
          return '<div class="detail-row">' + icon('i-zap') + '<span>' + esc(sub.text) + '</span>' +
            '<span class="tag ' + (sub.enabled ? 'tag-run' : '') + '">' + esc(sub.enabled ? sub.state : '已停用') + '</span>' +
            '<button class="linkbtn" type="button" data-sub="' + index + '">' + (sub.enabled ? '停用' : '启用') + '</button></div>';
        }).join('') + '</div></div>' +
        '<div class="card-foot">前置 Hook 拒绝时阶段不越权推进；重复事件会被去重。</div>' +
      '</div>';

    const configCard =
      '<div class="card">' +
        '<div class="card-head">' + icon('i-flow') + '<span class="card-title">配置与版本</span><span class="card-meta">团队 ' + esc(TEAM.version) + '</span></div>' +
        '<div class="card-body"><div class="detail-list">' +
          '<div class="detail-row"><span>编排配置</span><span class="tag tag-run">' + esc(orchestration.enabledVersion) + ' 已启用</span></div>' +
          '<div class="detail-row"><span>草稿</span><span class="tag">' + esc(orchestration.draftVersion) + '</span><button class="linkbtn" type="button" data-view="orchestration">去编排</button></div>' +
          '<div class="detail-row"><span>项目内启用</span><span>交易研发组 · v' + esc(TEAM.version) + '</span></div>' +
          '<div class="detail-row"><span>任务快照</span><span>2 个任务使用 v2 快照</span></div>' +
        '</div></div>' +
        '<div class="card-foot">配置变更只用于新任务；在途任务保持启动快照，撤权即时重校验。</div>' +
      '</div>';

    $('#ops-body').innerHTML =
      '<div class="stack">' + stats +
        '<div class="grid-2">' + budgetCard + anomalyCard + '</div>' +
        auditCard +
        '<div class="grid-2">' + subsCard + configCard + '</div>' +
      '</div>';
  }

  /* ---------- orchestration ---------- */

  const STAGE_TYPES = ['澄清', '编排', '生成交付', '评审', '圆桌讨论', '人工审批', '部署执行', '等待事件', '并行执行'];
  const GATE_LABELS = { human: '人工审批', auto: '自动校验', event: '事件等待', none: '无门禁' };
  const GATE_TONE = { human: 'review', auto: 'run', event: 'wait', none: '' };

  function validateOrch(stages) {
    const errors = [];
    stages.forEach(function (stage, index) {
      if (!stage.name.trim()) errors.push('第 ' + (index + 1) + ' 个阶段还没有名称。');
      if (!stage.exit.trim()) errors.push('第 ' + (index + 1) + ' 个阶段缺少退出条件。');
    });
    if (stages.some(function (stage) { return stage.name.length > 16; })) {
      errors.push('阶段名称建议不超过 16 个字，否则画布换行过多。');
    }
    return errors;
  }

  function validateOrchWarnings(stages) {
    const warnings = [];
    if (!stages.length) warnings.push('轻量协作：不设结构化阶段，按工作项直接推进；强制审批动作在执行前仍会检查门禁。');
    stages.forEach(function (stage, index) {
      if (stage.type === '部署执行' && stage.gateType !== 'human') {
        warnings.push('第 ' + (index + 1) + ' 个阶段包含生产发布动作但没有人工门禁，执行时会被平台强制拦截。');
      }
    });
    return warnings;
  }

  function renderOrchestrationView() {
    const versionChip = $('#orch-version-chip');
    const draftChip = $('#orch-draft-chip');
    if (versionChip) versionChip.textContent = orchestration.enabledVersion + ' 已启用';
    if (draftChip) {
      draftChip.textContent = orchestration.dirty ? '草稿 ' + orchestration.draftVersion + ' 有修改' : '草稿 ' + orchestration.draftVersion;
      draftChip.hidden = false;
    }

    const presets = ORCH_PRESETS.map(function (preset) {
      return (
        '<button class="preset' + (orchestration.presetId === preset.id ? ' is-active' : '') + '" type="button" data-preset="' + preset.id + '">' +
          '<span class="preset-name">' + esc(preset.name) + '</span>' +
          '<span class="preset-desc">' + esc(preset.desc) + '</span>' +
          '<span class="preset-count">' + preset.stages.length + ' 个阶段</span>' +
        '</button>'
      );
    }).join('');

    const nodes = orchestration.stages.map(function (stage, index) {
      const members = stage.participants.slice(0, 3).map(function (id) { return avatar(id); }).join('');
      const gateTone = GATE_TONE[stage.gateType] || '';
      return (
        '<div class="flow-node' + (orchestration.selected === index ? ' is-selected' : '') + '" data-stage-pick="' + index + '">' +
          '<div class="flow-rail"><span class="flow-index">' + (index + 1) + '</span><span class="flow-line"></span></div>' +
          '<button class="flow-card" type="button" data-stage-pick="' + index + '">' +
            '<span class="flow-card-top"><span class="flow-name">' + esc(stage.name) + '</span>' +
              '<span class="tag ' + (gateTone ? 'tag-' + gateTone : '') + '">' + esc(GATE_LABELS[stage.gateType] || '无门禁') + '</span>' +
              '<span class="card-meta">' + esc(stage.code) + '</span></span>' +
            '<span class="flow-type">' + esc(stage.type) + '　' + esc(stage.participants.length) + ' 位参与者</span>' +
            '<span class="flow-meta">' + members + '<span>' + esc(stage.participants.map(function (id) { return MEMBERS[id].name; }).join('、')) + '</span></span>' +
            '<span class="flow-exit">出口：' + esc(stage.exit) + '</span>' +
          '</button>' +
        '</div>' +
        '<div class="flow-branch">失败：' + esc(stage.fail) + '</div>'
      );
    }).join('');

    const stage = orchestration.stages[orchestration.selected] || null;
    const errors = validateOrch(orchestration.stages);
    const warnings = validateOrchWarnings(orchestration.stages);

    const inspector = stage
      ? '<div class="card">' +
          '<div class="card-head">' + icon('i-flow') + '<span class="card-title">阶段配置</span><span class="card-meta">' + esc(stage.code) + '</span></div>' +
          '<div class="card-body"><div class="field-grid">' +
            '<div class="field"><label for="orch-name">名称</label><input id="orch-name" data-orch-field="name" value="' + esc(stage.name) + '"></div>' +
            '<div class="field"><label for="orch-type">类型</label><select id="orch-type" data-orch-field="type">' +
              STAGE_TYPES.map(function (type) { return '<option' + (type === stage.type ? ' selected' : '') + '>' + esc(type) + '</option>'; }).join('') +
            '</select></div>' +
            '<div class="field"><label>参与成员</label><div class="chip-select">' +
              ['yue', 'zhou', 'lan', 'kite', 'probe', 'atlas', 'ink'].map(function (id) {
                const pressed = stage.participants.indexOf(id) >= 0;
                return '<button class="chip-toggle" type="button" data-orch-member="' + id + '" aria-pressed="' + pressed + '">' +
                  avatar(id) + esc(MEMBERS[id].name) + '</button>';
              }).join('') +
            '</div></div>' +
            '<div class="field"><label for="orch-gate">门禁</label><select id="orch-gate" data-orch-field="gateType">' +
              Object.keys(GATE_LABELS).map(function (key) { return '<option value="' + key + '"' + (key === stage.gateType ? ' selected' : '') + '>' + GATE_LABELS[key] + '</option>'; }).join('') +
            '</select></div>' +
            '<div class="field"><label for="orch-enter">进入条件</label><input id="orch-enter" data-orch-field="enter" value="' + esc(stage.enter) + '"></div>' +
            '<div class="field"><label for="orch-exit">退出条件</label><input id="orch-exit" data-orch-field="exit" value="' + esc(stage.exit) + '"></div>' +
            '<div class="field"><label for="orch-fail">失败处理</label><input id="orch-fail" data-orch-field="fail" value="' + esc(stage.fail) + '"></div>' +
            '<div class="field"><label for="orch-timeout">超时升级</label><input id="orch-timeout" data-orch-field="timeout" value="' + esc(stage.timeout) + '"></div>' +
          '</div></div>' +
          '<div class="card-foot">' +
            '<button class="btn-ghost" type="button" data-orch-move="-1">上移</button>' +
            '<button class="btn-ghost" type="button" data-orch-move="1">下移</button>' +
            '<button class="btn-ghost" type="button" data-orch-remove="1">删除阶段</button>' +
          '</div>' +
        '</div>'
      : '<div class="card"><div class="card-body"><div class="empty"><b>还没有阶段</b><p>从左侧载入模板，或在画布底部添加第一个阶段。</p></div></div></div>';

    const versions = [
      { v: orchestration.enabledVersion, note: '团队默认，用于新任务', active: true },
      { v: orchestration.draftVersion, note: orchestration.dirty ? '草稿未保存修改' : '草稿已保存', active: false }
    ].map(function (item) {
      return '<div class="version-row"><b>' + esc(item.v) + '</b><span>' + esc(item.note) + '</span>' +
        '<span class="tag ' + (item.active ? 'tag-run' : '') + '">' + (item.active ? '已启用' : '草稿') + '</span></div>';
    }).join('');

    $('#orch-body').innerHTML =
      '<div class="orch-layout">' +
        '<div class="orch-col">' +
          '<div class="card">' +
            '<div class="card-head">' + icon('i-layers') + '<span class="card-title">预设模板</span><span class="card-meta">' + ORCH_PRESETS.length + ' 个</span></div>' +
            '<div class="card-body is-tight">' + presets + '</div>' +
            '<div class="card-foot">N1—N5 只是其中一种；载入后可以继续改阶段、角色和门禁。</div>' +
          '</div>' +
          '<div class="card">' +
            '<div class="card-head">' + icon('i-zap') + '<span class="card-title">自然语言生成</span><span class="card-meta">生成后可继续改</span></div>' +
            '<div class="card-body"><div class="nl-form">' +
              '<textarea id="orch-nl" placeholder="例如：先澄清需求，开发和测试并行，最后人工审批发布"></textarea>' +
              '<button class="btn-ghost" type="button" id="orch-generate">生成编排</button>' +
              '<p class="hint">结果会进入画布；正式启用前仍需通过人工门禁校验。</p>' +
            '</div></div>' +
          '</div>' +
        '</div>' +
        '<div class="orch-center">' +
          '<div class="card">' +
            '<div class="card-head">' + icon('i-flow') + '<span class="card-title">流程画布</span>' +
              '<span class="card-meta">' + orchestration.stages.length + ' 个阶段 · 点击阶段编辑</span>' +
              '<span class="tag tag-review">人工门禁 ' + orchestration.stages.filter(function (s) { return s.gateType === 'human'; }).length + ' 处</span>' +
            '</div>' +
            '<div class="card-body is-tight">' +
              '<div class="flow-canvas">' + nodes +
                '<button class="flow-add" type="button" data-orch-add="1">' + icon('i-plus') + '添加阶段</button>' +
              '</div>' +
            '</div>' +
          '</div>' +
        '</div>' +
        '<div class="orch-col">' +
          inspector +
          '<div class="card">' +
            '<div class="card-head">' + icon('i-shield') + '<span class="card-title">校验与启用</span><span class="card-meta">' + (errors.length ? errors.length + ' 个问题' : '通过') + '</span></div>' +
            '<div class="card-body"><div class="stack">' +
              (errors.length
                ? '<div class="validation is-bad">' + icon('i-alert') + '<span>' + esc(errors[0]) + '</span></div>'
                : orchestration.stages.length
                  ? '<div class="validation is-ok">' + icon('i-check') + '<span>校验通过：阶段名称、退出条件齐备。</span></div>'
                  : '<div class="validation is-ok">' + icon('i-check') + '<span>轻量协作模式：无阶段可启用，按工作项推进。</span></div>') +
              (warnings.length ? warnings.map(function (warning) {
                return '<div class="validation is-bad" style="background:var(--wait-bg);color:var(--wait-ink)">' + icon('i-alert') + '<span>' + esc(warning) + '</span></div>';
              }).join('') : '') +
              '<div class="detail-block"><span class="detail-label">阶段序列</span>' + orchestration.stages.map(function (item, index) {
                return '<div class="detail-row"><span class="id">' + esc(item.code) + '</span><span>' + esc(item.name) + '</span>' +
                  '<span class="tag ' + (item.gateType === 'human' ? 'tag-review' : item.gateType === 'auto' ? 'tag-run' : '') + '">' + esc(GATE_LABELS[item.gateType]) + '</span></div>';
              }).join('') + '</div>' +
              '<div class="detail-block"><span class="detail-label">版本</span>' + versions + '</div>' +
              '<div class="cactions">' +
                '<button class="btn-ghost" type="button" id="orch-save-2">保存草稿</button>' +
                '<button class="btn-primary" type="button" id="orch-enable-2">启用配置</button>' +
              '</div>' +
              '<button class="linkbtn" type="button" data-orch-newtask="1">用当前草稿发起任务</button>' +
            '</div></div>' +
            '<div class="card-foot">启用只影响后续新任务；在途任务保持启动快照。</div>' +
          '</div>' +
        '</div>' +
      '</div>';
  }

  function applyPreset(id) {
    const preset = ORCH_PRESETS.find(function (item) { return item.id === id; });
    if (!preset) return;
    orchestration.presetId = id;
    orchestration.stages = preset.stages.map(function (stage) { return Object.assign({}, stage); });
    orchestration.selected = 0;
    orchestration.dirty = true;
    orchestration.generated = false;
    renderOrchestrationView();
    toast('已载入模板「' + preset.name + '」，可继续修改后保存');
  }

  function generateOrchestration() {
    const text = $('#orch-nl').value.trim();
    if (!text) {
      toast('先描述一下你的流程，比如先澄清、再开发测试、最后审批');
      return;
    }
    const stages = [];
    const add = function (name, type, participants, gateType, enter, exit, fail, timeout) {
      stages.push(stageDef('S' + (stages.length + 1), name, type, participants, GATE_LABELS[gateType], gateType, enter, exit, fail, timeout));
    };
    const has = function (words) { return words.some(function (word) { return text.indexOf(word) >= 0; }); };

    if (has(['澄清', '需求', '目标', '对齐'])) {
      add('需求澄清', '澄清', ['yue', 'lan'], 'human', '发起人给出目标与背景', '需求范围与验收条件确认', '打回发起人补充', '2 小时升级给 林越');
    }
    if (has(['讨论', '圆桌', '评审', '评审会'])) {
      add('圆桌评审', '圆桌讨论', ['lan', 'kite', 'probe'], 'none', '议题与材料齐备', '争议点与结论明确', '缩小议题重新讨论', '1 小时');
    }
    if (has(['开发', '实现', '编码', '生成'])) {
      add('开发与实现', '生成交付', ['kite', 'probe'], 'auto', '验收条件确认', '代码与测试证据齐备', '返工到本阶段', '4 小时升级给 阿蓝');
    }
    if (has(['测试', '验证', '回归', '压测'])) {
      add('验证与回归', '生成交付', ['probe'], 'auto', '开发提交新版本', '回归通过并提交报告', '退回开发修复', '2 小时升级给 阿蓝');
    }
    if (has(['审批', '批准', '发布', '上线', '部署'])) {
      add('人工审批', '人工审批', ['zhou', 'yue'], 'human', '产物与证据齐备', '审批通过并记录版本', '驳回返工', '1 天升级给 林越');
      if (has(['发布', '上线', '部署'])) {
        add('灰度发布', '部署执行', ['kite', 'zhou'], 'human', '审批通过', '灰度验证通过', '回滚并回到验证', '30 分钟升级给 林越');
      }
    }
    if (has(['反馈', '复盘', '改进'])) {
      add('反馈与复盘', '等待事件', ['lan', 'ink'], 'event', '发布稳定', '改进项入库或任务关闭', '转人工收尾', '2 天升级给 林越');
    }
    if (!stages.length) {
      add('目标确认', '澄清', ['yue', 'lan'], 'human', '目标与背景给出', '验收条件确认', '打回发起人', '2 小时升级给 林越');
      add('执行与交付', '生成交付', ['kite', 'probe', 'atlas'], 'auto', '条件确认', '交付物与证据齐备', '返工到本阶段', '4 小时升级给 阿蓝');
      add('人工验收', '人工审批', ['zhou', 'yue'], 'human', '交付提交', '验收通过', '驳回返工', '1 天升级给 林越');
    }
    orchestration.stages = stages;
    orchestration.presetId = '';
    orchestration.selected = 0;
    orchestration.dirty = true;
    orchestration.generated = true;
    renderOrchestrationView();
    toast('已按描述生成 ' + stages.length + ' 个阶段，可继续修改后保存');
  }

  function saveOrchDraft() {
    orchestration.dirty = false;
    orchestration.presetId = orchestration.presetId || '';
    renderOrchestrationView();
    toast('草稿已保存：' + orchestration.draftVersion + '，尚未启用');
  }

  function enableOrch() {
    const errors = validateOrch(orchestration.stages);
    if (errors.length) {
      toast('配置未通过校验：' + errors[0]);
      renderOrchestrationView();
      return;
    }
    orchestration.enabledVersion = orchestration.draftVersion;
    orchestration.enabledStages = orchestration.stages.map(function (stage) { return Object.assign({}, stage); });
    const number = parseInt(orchestration.draftVersion.replace(/\D/g, ''), 10) || 4;
    orchestration.draftVersion = 'v' + (number + 1);
    orchestration.dirty = false;
    pushAudit({ time: nowLabel(), actor: '林越', member: 'yue', action: '启用编排配置', object: orchestration.enabledVersion + '，' + orchestration.enabledStages.length + ' 个阶段', result: '成功', tone: 'ok' });
    renderOrchestrationView();
    toast('编排 ' + orchestration.enabledVersion + ' 已启用：后续新任务使用该配置，已有任务保持快照');
  }

  function syncOrchField(field, value) {
    const stage = orchestration.stages[orchestration.selected];
    if (!stage) return;
    stage[field] = value;
    if (field === 'gateType') stage.gate = GATE_LABELS[value];
    orchestration.dirty = true;
    const card = document.querySelector('[data-stage-pick="' + orchestration.selected + '"] .flow-card');
    if (card) {
      if (field === 'name') {
        const name = card.querySelector('.flow-name');
        if (name) name.textContent = value;
      }
      if (field === 'exit') {
        const exit = card.querySelector('.flow-exit');
        if (exit) exit.textContent = '出口：' + value;
      }
      if (field === 'type') {
        const type = card.querySelector('.flow-type');
        if (type) type.textContent = value + '　' + stage.participants.length + ' 位参与者';
      }
      if (field === 'gateType') {
        const tag = card.querySelector('.flow-card-top .tag');
        if (tag) {
          tag.className = 'tag' + (GATE_TONE[value] ? ' tag-' + GATE_TONE[value] : '');
          tag.textContent = GATE_LABELS[value];
        }
      }
    }
    const draftChip = $('#orch-draft-chip');
    if (draftChip) draftChip.textContent = '草稿 ' + orchestration.draftVersion + ' 有修改';
  }

  function addOrchStage() {
    const index = orchestration.stages.length;
    orchestration.stages.push(stageDef('S' + (index + 1), '新阶段', '生成交付', ['lan'], '自动校验', 'auto', '上一阶段完成', '本阶段目标达成', '返工到本阶段', '2 小时升级给 阿蓝'));
    orchestration.selected = index;
    orchestration.dirty = true;
    renderOrchestrationView();
  }

  function moveOrchStage(direction) {
    const index = orchestration.selected;
    const target = index + direction;
    if (target < 0 || target >= orchestration.stages.length) return;
    const stages = orchestration.stages;
    const moved = stages.splice(index, 1)[0];
    stages.splice(target, 0, moved);
    orchestration.stages = stages.map(function (stage, i) { return Object.assign({}, stage, { code: 'S' + (i + 1) }); });
    orchestration.selected = target;
    orchestration.dirty = true;
    renderOrchestrationView();
  }

  function removeOrchStage() {
    if (!orchestration.stages.length) return;
    orchestration.stages.splice(orchestration.selected, 1);
    orchestration.stages = orchestration.stages.map(function (stage, index) { return Object.assign({}, stage, { code: 'S' + (index + 1) }); });
    orchestration.selected = Math.max(0, Math.min(orchestration.selected, orchestration.stages.length - 1));
    orchestration.dirty = true;
    renderOrchestrationView();
  }

  function toggleOrchMember(id) {
    const stage = orchestration.stages[orchestration.selected];
    if (!stage) return;
    const index = stage.participants.indexOf(id);
    if (index >= 0) stage.participants.splice(index, 1);
    else stage.participants.push(id);
    if (!stage.participants.length) stage.participants.push('lan');
    orchestration.dirty = true;
    renderOrchestrationView();
  }


  function openMenu(anchor) {
    const menu = $('#more-menu');
    menu.hidden = false;
    anchor.setAttribute('aria-expanded', 'true');
    const rect = anchor.getBoundingClientRect();
    const width = 186;
    const left = Math.min(rect.left, window.innerWidth - width - 12);
    menu.style.left = Math.max(12, left) + 'px';
    menu.style.top = rect.bottom + 6 + 'px';
    const first = menu.querySelector('button');
    if (first) first.focus();
  }

  function closeMenu() {
    $('#more-menu').hidden = true;
    $('#more-btn').setAttribute('aria-expanded', 'false');
    $('#thread-more').setAttribute('aria-expanded', 'false');
  }

  /* ---------- mention menu ---------- */

  function closeMentionMenu() {
    $('#mention-menu').hidden = true;
  }

  function openMentionMenu(query) {
    const conv = activeConv();
    const q = (query || '').toLowerCase();
    const list = conv.members.filter(function (member) {
      const m = MEMBERS[member.id];
      return !q || m.name.toLowerCase().indexOf(q) >= 0;
    });
    if (!list.length) {
      closeMentionMenu();
      return;
    }
    $('#mention-menu').innerHTML =
      '<div class="menu-label">选择成员，只有被点到的成员会被唤醒</div>' +
      list.map(function (member) {
        const m = MEMBERS[member.id];
        return (
          '<button class="menu-item" type="button" role="option" data-pick="' + esc(m.name) + '">' +
            avatar(member.id) + '<span>' + esc(m.name) + '</span><small>' + esc(m.kind === 'human' ? '真人' : 'Agent') + '</small>' +
          '</button>'
        );
      }).join('');
    $('#mention-menu').hidden = false;
  }

  function currentMentionQuery() {
    const input = $('#input');
    const before = input.value.slice(0, input.selectionStart || 0);
    const match = before.match(/@([\u4e00-\u9fa5A-Za-z0-9_]*)$/);
    return match ? match[1] : null;
  }

  function pickMention(name) {
    const input = $('#input');
    const cursor = input.selectionStart || input.value.length;
    const before = input.value.slice(0, cursor);
    const after = input.value.slice(cursor);
    const next = before.replace(/@([\u4e00-\u9fa5A-Za-z0-9_]*)$/, '@' + name + ' ');
    input.value = next + after;
    const pos = next.length;
    input.selectionStart = pos;
    input.selectionEnd = pos;
    closeMentionMenu();
    input.focus();
    $('#send').disabled = !input.value.trim();
    autoGrow();
    updateWakePreview();
  }

  /* ---------- events ---------- */

  document.addEventListener('click', function (event) {
    const target = event.target.closest('button, [data-toast]');
    if (!target) {
      closeMenu();
      return;
    }

    if (target.dataset.view) { setView(target.dataset.view); return; }

    if (target.dataset.toast) {
      toast(target.dataset.toast);
      return;
    }
    if (target.dataset.conv) { selectConversation(target.dataset.conv); return; }
    if (target.dataset.taskFilter) { state.taskFilter = target.dataset.taskFilter; renderTasksView(); return; }
    if (target.dataset.taskSelect) { state.taskSelected = target.dataset.taskSelect; renderTasksView(); return; }
    if (target.dataset.taskOpen) {
      setView('chat');
      selectConversation(target.dataset.taskOpen);
      return;
    }
    if (target.dataset.taskStage != null) {
      const selected = selectedTask();
      if (selected && selected.conv) {
        const stage = selected.conv.stages[Number(target.dataset.taskStage)];
        if (stage) toast(stage.code + ' ' + stage.name + '：' + (stage.note || stage.exit));
      }
      return;
    }
    if (target.dataset.preset) { applyPreset(target.dataset.preset); return; }
    if (target.dataset.stagePick != null) {
      orchestration.selected = Number(target.dataset.stagePick);
      renderOrchestrationView();
      return;
    }
    if (target.dataset.orchAdd) { addOrchStage(); return; }
    if (target.dataset.orchMove) { moveOrchStage(Number(target.dataset.orchMove)); return; }
    if (target.dataset.orchRemove) { removeOrchStage(); return; }
    if (target.dataset.orchMember) { toggleOrchMember(target.dataset.orchMember); return; }
    if (target.dataset.orchNewtask) {
      openTaskModal('', '用当前草稿 ' + orchestration.draftVersion + ' 发起一个任务');
      return;
    }
    if (target.dataset.artifact) {
      state.artifactSelected = target.dataset.artifact;
      state.artifactVersion = 0;
      const artifact = ARTIFACTS.find(function (a) { return a.id === state.artifactSelected; });
      if (artifact) state.artifactVersion = artifact.versions.length - 1;
      renderArtifactsView();
      return;
    }
    if (target.dataset.artifactVersion != null) {
      state.artifactVersion = Number(target.dataset.artifactVersion);
      renderArtifactsView();
      return;
    }
    if (target.dataset.conflict) { resolveConflict(target.dataset.conflict); return; }
    if (target.dataset.attentionTab) {
      state.attentionTab = target.dataset.attentionTab;
      renderAttentionView();
      return;
    }
    if (target.dataset.attend) {
      const parts = target.dataset.attend.split('|');
      setView('chat');
      selectConversation(parts[0]);
      window.setTimeout(function () { locateBlock(parts[1]); }, 180);
      return;
    }
    if (target.dataset.resource) { toggleResource(target.dataset.resource); return; }
    if (target.dataset.memory != null) {
      const removed = TEAM.memory.splice(Number(target.dataset.memory), 1)[0];
      renderTeamView();
      toast('已移除一条团队记忆' + (removed ? '：' + removed.text.slice(0, 18) + '…' : ''));
      return;
    }
    if (target.dataset.teamVersion) {
      TEAM.versions.forEach(function (version) { version.state = version.v === target.dataset.teamVersion ? '已启用' : version.state === '已启用' ? '已归档' : version.state; });
      TEAM.version = target.dataset.teamVersion;
      pushAudit({ time: nowLabel(), actor: '林越', member: 'yue', action: '启用团队配置版本', object: TEAM.name + ' ' + TEAM.version, result: '成功', tone: 'ok' });
      renderTeamView();
      toast('团队配置 ' + TEAM.version + ' 已启用：新任务使用该版本');
      return;
    }
    if (target.dataset.sub != null) {
      const sub = state.subs[Number(target.dataset.sub)];
      if (sub) {
        sub.enabled = !sub.enabled;
        renderOpsView();
        toast('订阅已' + (sub.enabled ? '启用' : '停用') + '：' + sub.text);
      }
      return;
    }
    if (target.dataset.quoteMessage != null) {
      setQuote(Number(target.dataset.quoteMessage));
      return;
    }
    if (target.dataset.policy) {
      const conv = activeConv();
      conv.policy = target.dataset.policy;
      renderPolicy(conv);
      toast('响应策略已切换：' + target.textContent.trim() + '，只影响当前会话');
      return;
    }
    if (target.dataset.tab) {
      state.tab = target.dataset.tab;
      renderInspector();
      return;
    }
    if (target.dataset.stage != null) {
      const conv = activeConv();
      const index = Number(target.dataset.stage);
      const stage = conv.stages[index];
      const note = $('#stage-note');
      if (note && stage) note.textContent = stage.note || stage.exit;
      $$('.stage').forEach(function (btn) {
        btn.classList.toggle('is-inspected', btn === target);
      });
      return;
    }
    if (target.dataset.decide) {
      decideV2(target.dataset.decision, target.dataset.decide);
      return;
    }
    if (target.dataset.locate) {
      locateBlock(target.dataset.locate);
      return;
    }
    if (target.dataset.reply) {
      if (target.dataset.reply === '我') {
        $('#input').focus();
        return;
      }
      insertText('@' + target.dataset.reply + ' ');
      return;
    }
    if (target.dataset.mention) {
      insertText('@' + target.dataset.mention + ' ');
      return;
    }
    if (target.dataset.pick) { pickMention(target.dataset.pick); return; }
    if (target.dataset.taskFrom != null) {
      if (window.CIMI_FLOWS && typeof window.CIMI_FLOWS.openTaskFromMessage === 'function') {
        window.CIMI_FLOWS.openTaskFromMessage(Number(target.dataset.taskFrom));
        return;
      }
      const conv = activeConv();
      const item = conv.messages[Number(target.dataset.taskFrom)];
      if (item) openTaskModal(item.text, item.text);
      return;
    }
    if (target.dataset.taskQuick != null) {
      openTaskModal('上次发布的回滚脚本还能用吗？', '复核回滚脚本可用性并更新值班手册');
      return;
    }
    if (target.dataset.resume) { togglePause(); return; }
    if (target.dataset.action) {
      if (target.dataset.action === 'read') {
        conversations.forEach(function (c) { c.unread = 0; });
        renderChannels();
        toast('全部会话已标记为已读');
      } else if (target.dataset.action === 'reset') {
        window.location.reload();
      } else {
        toast('原型说明：IM 形式承载任务协作，消息只负责沟通；任务状态、产物和验收由任务侧维护');
      }
      closeMenu();
      return;
    }

    if (target.id === 'new-task' || target.id === 'composer-new-task') {
      const input = $('#input');
      openTaskModal('', input.value.trim() || '');
      return;
    }
    if (target.id === 'tasks-new-task') { openTaskModal('', ''); return; }
    if (target.id === 'orch-generate') { generateOrchestration(); return; }
    if (target.id === 'orch-save' || target.id === 'orch-save-2') { saveOrchDraft(); return; }
    if (target.id === 'orch-enable' || target.id === 'orch-enable-2') { enableOrch(); return; }
    if (target.id === 'ops-budget') {
      state.budget.tokensLimit += 20;
      pushAudit({ time: nowLabel(), actor: '林越', member: 'yue', action: '追加预算', object: 'Token 上限 ' + state.budget.tokensLimit + 'k', result: '成功', tone: 'ok' });
      renderOpsView();
      toast('已追加预算：Token 上限调整为 ' + state.budget.tokensLimit + 'k');
      return;
    }
    if (target.id === 'channels-toggle') { $('#app').classList.add('list-open'); return; }
    if (target.id === 'channels-close') { $('#app').classList.remove('list-open'); return; }
    if (target.id === 'inspector-toggle') {
      const app = $('#app');
      const closed = app.classList.toggle('inspector-closed');
      target.setAttribute('aria-expanded', String(!closed));
      return;
    }
    if (target.id === 'pause-btn') { togglePause(); return; }
    if (target.id === 'resume-btn') { togglePause(); return; }
    if (target.id === 'more-btn' || target.id === 'thread-more') { openMenu(target); return; }
    if (target.id === 'quote-btn') { quoteLatest(); return; }
    if (target.id === 'quote-close') {
      state.quote = null;
      renderQuoteBar();
      $('#send').disabled = !$('#input').value.trim() && !state.quote;
      updateWakePreview();
      return;
    }
    if (target.id === 'send') { sendMessage(); return; }
    if (target.id === 'at-btn') {
      insertText('@');
      openMentionMenu('');
      return;
    }
    if (target.id === 'modal-cancel') { closeTaskModal(); return; }
    if (target.id === 'modal-create') { createTask(); return; }
    if (target.dataset.closeModal) { closeTaskModal(); return; }

    closeMenu();
  });

  function togglePause() {
    const conv = activeConv();
    if (conv.kind !== 'task') return;
    conv.paused = !conv.paused;
    if (conv.paused) {
      toast('任务已暂停：不再调度新的工作项，在途操作会收尾或等待确认');
    } else {
      toast('任务已恢复：重新校验权限、依赖和事件条件后继续');
    }
    renderThread();
    renderInspector();
    renderChannels();
  }

  $('#input').addEventListener('input', function () {
    autoGrow();
    $('#send').disabled = !$('#input').value.trim() && !state.quote;
    updateWakePreview();
    const query = currentMentionQuery();
    if (query !== null) openMentionMenu(query);
    else closeMentionMenu();
  });

  $('#input').addEventListener('keydown', function (event) {
    const menu = $('#mention-menu');
    if (!menu.hidden) {
      if (event.key === 'Escape') { closeMentionMenu(); event.preventDefault(); return; }
      if (event.key === 'Enter') {
        const first = menu.querySelector('[data-pick]');
        if (first) { pickMention(first.dataset.pick); event.preventDefault(); return; }
      }
    }
    if (event.key === 'Enter' && !event.shiftKey) {
      event.preventDefault();
      sendMessage();
    }
  });

  $('#channel-search').addEventListener('input', function (event) {
    state.search = event.target.value;
    renderChannels();
  });

  $('#task-modal').addEventListener('click', function (event) {
    if (event.target === $('#task-modal')) closeTaskModal();
  });

  document.addEventListener('input', function (event) {
    const field = event.target.closest('[data-orch-field]');
    if (field) syncOrchField(field.dataset.orchField, field.value);
  });

  document.addEventListener('change', function (event) {
    const field = event.target.closest('[data-orch-field]');
    if (field) syncOrchField(field.dataset.orchField, field.value);
  });

  document.addEventListener('keydown', function (event) {
    if (event.key === 'Escape') {
      closeMentionMenu();
      closeMenu();
      closeTaskModal();
    }
    if (event.key === '/' && document.activeElement !== $('#input') && document.activeElement !== $('#channel-search') && state.view === 'chat') {
      event.preventDefault();
      $('#channel-search').focus();
    }
  });

  document.addEventListener('click', function (event) {
    if (!event.target.closest('#mention-menu') && !event.target.closest('#at-btn')) closeMentionMenu();
  });

  function syncLayout() {
    const app = $('#app');
    if (window.innerWidth <= 1120) app.classList.add('inspector-closed');
    else app.classList.remove('inspector-closed');
    if (window.innerWidth > 900) app.classList.remove('list-open');
  }

  window.addEventListener('resize', syncLayout);

  /* ---------- public API for the flows layer ---------- */

  window.CIMI = {
    state: state,
    MEMBERS: MEMBERS,
    conversations: conversations,
    WORKITEMS: WORKITEMS,
    DECISIONS: DECISIONS,
    ARTIFACTS: ARTIFACTS,
    RESOURCES: RESOURCES,
    PROJECT: PROJECT,
    TEAM: TEAM,
    INVITE_POOL: INVITE_POOL,
    orchestration: orchestration,
    DELIVERIES: DELIVERIES,
    VERIFICATIONS: VERIFICATIONS,
    REWORK_ROUNDS: REWORK_ROUNDS,
    EXTERNAL_OPS: EXTERNAL_OPS,
    RESOURCE_EVENTS: RESOURCE_EVENTS,
    auditLog: auditLog,
    helpers: {
      $: $,
      $$: $$,
      esc: esc,
      icon: icon,
      avatar: avatar,
      toast: toast,
      nowLabel: nowLabel,
      memberName: memberName,
      memberRoleLabel: memberRoleLabel,
      effectiveMemberState: effectiveMemberState,
      currentExecutor: currentExecutor,
      taskMetaItems: taskMetaItems,
      configLabel: configLabel,
      taskById: taskById,
      workitemsOf: workitemsOf,
      artifactsOf: artifactsOf,
      decisionsOf: decisionsOf,
      pendingDecisions: pendingDecisions,
      canDecide: canDecide,
      decisionHandler: decisionHandler,
      eligibleNames: eligibleNames,
      artifactByName: artifactByName,
      setArtifactState: setArtifactState,
      pushAudit: pushAudit,
      appendMessage: appendMessage,
      syncTaskBlocked: syncTaskBlocked,
      refreshWorld: refreshWorld,
      setRuntime: setRuntime,
      completeSuccess: completeSuccess,
      stageDef: stageDef,
      openTaskModal: openTaskModal,
      closeTaskModal: closeTaskModal,
      fillOrchestrationSelect: fillOrchestrationSelect,
      setQuote: setQuote,
      renderQuoteBar: renderQuoteBar,
      validateOrch: validateOrch,
      validateOrchWarnings: validateOrchWarnings,
      renderTeamView: renderTeamView,
      renderTasksView: renderTasksView,
      renderArtifactsView: renderArtifactsView,
      renderAttentionView: renderAttentionViewV2,
      renderOpsView: renderOpsView,
      renderChannels: renderChannels,
      renderThread: renderThread,
      renderInspector: renderInspector,
      selectConversation: selectConversation,
      setView: setView,
      togglePause: togglePause,
      decide: decideV2,
      setIdentity: setIdentity,
      updateIdentityUI: updateIdentityUI,
      updateAttention: updateAttention,
      TERMINAL: null
    },
    setIdentity: setIdentity,
    refreshWorld: refreshWorld,
    decide: decideV2,
    setView: setView,
    selectConversation: selectConversation,
    renderAll: renderAll,
    openTaskModal: openTaskModal,
    togglePause: togglePause,
    updateAttention: updateAttention
  };

  /* ---------- boot ---------- */

  syncLayout();
  activeConv().unread = 0;
  updateIdentityUI();
  renderAll();
  setView('chat');
  updateAttention();
})();
