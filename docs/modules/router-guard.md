# 路由与防护模块文档（`router` / `guard`）

> 本文档说明 `teams-app` 中 `com.cimi.teams.guard`（防循环、唤醒深度、往返阈值、并发准入、任务暂停/取消围栏）与 `com.cimi.teams.router`（确定性规则路由、显式 `@`、Leader 默认路由、`FAST_ASK` 降级）两个业务模块的职责边界、六边形分层架构、Flyway V14 表结构、核心规则（R25 ~ R28）、对外门面与事件契约、REST 接口及单元测试覆盖情况。
> 架构与接口权威来源：[一期数据库表结构](../architecture/java/phase1-db-schema.md)（§0.2、§9）与 [功能清单](../architecture/java/backend-java-features.md)（AG-001、AG-004、AG-005、AG-044、AG-046、BG-007、OPS-007、OPS-008）。

---

## 1. 功能总览与核心规则（R25 ~ R28）

| 编号 / 规则 | 所属模块 | 核心语义 |
|---|---|---|
| R25 / AG-044 | `guard` | 追踪链式唤醒深度 `chainDepth`（真人触发为 `0`，Agent 链式触发逐级 `+1`）；超过团队生效策略 `maxChainDepth` 时拦截唤醒、落库 `gd_guard_event`（`rule=CHAIN_DEPTH`），并经 `ApprovalFacade` 为团队负责人创建 `GUARD_CONTINUE` 确认待办 |
| AG-044 | `guard` | 基于 Redis ZSET 滑动时间窗（`gd:pingpong:{teamSessionId}:{pairKey}`）统计无向成员对往返轮次（`A->B` 与 `B->A` 共用计数）；超过 `maxPingPongTurns` 时拦截唤醒、落库 `gd_guard_event`（`rule=ROUND_TRIP`）并创建 `GUARD_CONTINUE` 待办 |
| R27 | `guard` | 关联任务（或所属根任务）处于 `PAUSED` / `CANCELLED` 状态且本次为链式唤醒（`chainDepth > 0`）时，拒绝唤醒并落库 `gd_guard_event`（`rule=TASK_FENCE`），阻断在途/新增级联跳 |
| BG-007 | `guard` | 校验团队活跃并发 Turn 数 `activeConcurrentTurns >= maxConcurrentTurnsPerTeam` 时拦截准入并落库 `gd_guard_event`（`rule=CONCURRENCY`） |
| AG-002 首步 | `router` | 非圆桌 IM 消息触发默认 Leader 前，真人无提及、非引用的 NORMAL TEXT 若全文为“大家好、早上好、晚上好、谢谢大家、辛苦了、晚安”之一（允许首尾空白和末尾 !、！、。），记录 `SMALL_TALK_SKIP`，路径为 NONE。直接调用无正文的路由命令保留原行为。 |
| R26 / AG-001 | `router` | `LEADER_DEFAULT` 默认路由规则**严格限定 `senderType = HUMAN`**；Agent 发出的无显式 `@` 消息绝不触发 Leader 默认唤醒，避免隐式循环 |
| R28 / AG-001 | `router` | `senderType = ASSISTANT` 或 `causationType = FAST_PATH` 固定走 `NONE`（`ASSISTANT_OR_FAST_PATH_SKIP`）；一期 `interactionMode = FAST_ASK` 在 `fastAskDegradedToNormal = true` 时降级按 `NORMAL` 规则匹配，命中唤醒目标时记 `ruleCode = FAST_ASK_DEGRADED` |
| IM-021 / R10 | `router` | `ASIDE` 旁白与 `agentReadable = false` 消息在 Stage 0 直接跳过；结构化显式 `@` 仅唤醒团队活跃且非发送者自身的 Agent 成员，`@ALL_HUMANS` 永远不唤醒 Agent |

---

### 三期 M3.1 路由顺序和配置

非圆桌、非引用、可读的真人 TEXT 消息没有结构化提及时，任务会话中的普通或 FAST_ASK 进度短问（例如“现在任务进度如何？”）命中 FAST_PROGRESS。路径 FAST，目标为空。提交前按团队和会话校验根任务，只答状态和轮次。回复以 ASSISTANT / FAST_PATH 标记并引用提问，自己的路由为 NONE。同样的条件下，“成员状态”返回任务执行人和在组或 Agent 会话状态，“产物位置”返回当前任务最近发布的三个可见产物名称和版本，“简短总结”组合以上事实和进度。不会把历史消息或下载凭证发回群聊。其他 FAST_ASK 仍按原策略处理。

仅普通消息已匹配默认 Leader 且未命中上述规则时才尝试模型。默认关闭。启用时设置以下环境变量并重启处理消息的实例。

| 变量 | 用途 |
|---|---|
| TEAMS_ROUTER_MODEL_ENABLED | 设为 true 启用 |
| TEAMS_ROUTER_MODEL_URL | 已批准的 OpenAI 兼容 HTTPS 网关基础地址，含 /v1。仅 127.0.0.1 允许 HTTP |
| TEAMS_ROUTER_MODEL_NAME | 专用轻量分类模型名称 |
| TEAMS_ROUTER_MODEL_KEY | 由环境注入的网关密钥 |

请求仅传入当前消息与候选 Agent 的 ID、职责，不传会话历史。每实例最多 4 个在途调用，不排队，不重试。路由线程最多等模型 80 ms，底层客户端超时 2 秒。正文超过 2048 个字符、超过 32 个候选、输入 JSON 超过 8192 个字符、并发已满、超时、异常、低于 0.8 或格式无效时保留原 Leader 决策。阈值待标注集校准。模型可返回 NONE（MODEL_SKIP）或单个活跃候选（MODEL_AGENT），后者仍经过 Guard 并以 MODEL_AGENT 写入 Mailbox。启用前应验证消息确认时延和路由准确率。

## 2. 六边形包结构

### 2.1 `com.cimi.teams.guard`

```text
com.cimi.teams.guard
├── package-info.java                            # @ApplicationModule(displayName = "Guard")
├── api/                                         # @NamedInterface("api") — 唯一对外可见包
│   ├── package-info.java
│   ├── GuardFacade.java                         # 跨模块防护准入与事件记录/查询门面
│   ├── GuardCheckCommand.java                   # 准入校验命令
│   ├── GuardCheckResultDto.java                 # 准入校验结果 DTO
│   ├── GuardEventDto.java                       # 防护拦截事件 DTO
│   └── GuardViolatedEvent.java                  # 防护拦截领域事件 (guard.violated)
├── domain/                                      # 纯 Java 领域层（零 Spring/MyBatis/Kafka 依赖）
│   ├── GuardViolationType.java                  # CHAIN_DEPTH_EXCEEDED / PING_PONG_EXCEEDED / TASK_PAUSED_OR_CANCELLED / CONCURRENCY_LIMIT_EXCEEDED
│   ├── GuardAction.java                         # BLOCK / WARN
│   ├── GuardCheckResult.java                    # 领域判定结果值对象
│   └── GuardEvaluationRules.java                # R25/R27/往返/并发纯规则判定与成员对规范化
├── infrastructure/                              # 持久化与 Redis 滑动时间窗适配器
│   ├── GuardEventEntity.java                    # 映射 gd_guard_event（继承 BaseEntity）
│   ├── GuardEventMapper.java                    # @Mapper
│   ├── PingPongCounterStore.java                # 往返滑动时间窗计数器端口
│   └── RedisPingPongCounterStore.java           # 基于 StringRedisTemplate ZSET 的滑动时间窗实现
├── application/                                 # 用例编排与事务边界
│   └── GuardApplicationService.java             # 实现 GuardFacade，联动 Definition/Task/Approval/Org
└── adapter/                                     # REST 入站适配器
    └── GuardController.java                     # @ConditionalOnTeamsRole(TeamsRole.API)
```

### 2.2 `com.cimi.teams.router`

```text
com.cimi.teams.router
├── package-info.java                            # @ApplicationModule(displayName = "Collaboration Router")
├── api/                                         # @NamedInterface("api") — 唯一对外可见包
│   ├── package-info.java
│   ├── RouterFacade.java                        # 跨模块路由决策与历史查询门面
│   ├── RouteMessageCommand.java                 # 消息路由命令
│   ├── RouteDecisionDto.java                    # 路由决策 DTO
│   └── RouteDecidedEvent.java                   # 路由决策完成事件 (router.decision.decided)，供 mailbox 写入待办
├── domain/                                      # 纯 Java 领域层（零 Spring/MyBatis/Kafka 依赖）
│   ├── RouteAction.java                         # NONE / WAKE_AGENTS
│   ├── RoutePath.java                           # NONE / FAST / SLOW
│   ├── RouteRuleCode.java                       # 8 类确定性规则编码
│   ├── RoutingMention.java                      # 纯领域提及值对象
│   ├── RoutingContext.java                      # 纯领域路由输入上下文
│   ├── RouteDecision.java                       # 纯领域路由结果值对象
│   └── DeterministicRoutingEngine.java          # 确定性规则引擎（严格落实 R10 / R26 / R28）
├── infrastructure/                              # MyBatis-Plus 持久化层
│   ├── RouteDecisionEntity.java                 # 映射 rt_route_decision（继承 BaseEntity）
│   └── RouteDecisionMapper.java                 # @Mapper
├── application/                                 # 用例编排与事件监听
│   └── RouterApplicationService.java            # 实现 RouterFacade、监听 MessageCreatedEvent、调用 GuardFacade
└── adapter/                                     # REST 入站适配器
    └── RouterController.java                    # @ConditionalOnTeamsRole(TeamsRole.API)
```

---

## 3. 数据库表结构（`V14__router_guard_tables.sql`）

脚本位置：`cimiteam-controller/teams-app/src/main/resources/db/migration/V14__router_guard_tables.sql`。

两张表均包含完整 6 个公共字段（`id`、`is_delete`、`create_by`、`create_time`、`update_by`、`update_time`），所有局部索引均附带 `WHERE is_delete = 0`。

| 表名 | 关键业务字段 | 约束与索引 |
|---|---|---|
| `rt_route_decision` | `message_id`、`conversation_id`、`team_session_id`、`path`、`targets`（`jsonb`）、`rule_code`、`rule_version`、`reason`、`blocked_by_guard` | `uk_rt_route_decision_message (message_id) WHERE is_delete = 0`、`idx_rt_route_decision_conv_time (conversation_id, create_time DESC) WHERE is_delete = 0`、`idx_rt_route_decision_session_time (team_session_id, create_time DESC) WHERE is_delete = 0` |
| `gd_guard_event` | `team_id`、`team_session_id`、`rule`、`action`、`subject`（`jsonb`）、`todo_id`、`resolved` | `idx_gd_guard_event_session_time (team_session_id, create_time DESC) WHERE is_delete = 0`、`idx_gd_guard_event_team_time (team_id, create_time DESC) WHERE is_delete = 0` |

---

## 4. 对外契约与领域事件

### 4.1 `GuardFacade` 与 `GuardViolatedEvent`

- `checkWakeupAdmission(GuardCheckCommand)`：按 `R27 任务围栏 -> R25 链式深度 -> AG-044 往返时间窗 -> BG-007 并发上限` 顺序校验；拦截时落库 `gd_guard_event` 并发布 `GuardViolatedEvent`，深度/往返超限时额外通过 `ApprovalFacade` 为团队负责人创建 `GUARD_CONTINUE` 待办。
- `recordGuardViolation(teamId, teamSessionId, rule, action, subjectJson, todoId)`：显式写入防护拦截/告警记录并发布 `GuardViolatedEvent`。
- `listGuardEvents(teamId, limit)`：按创建时间倒序返回团队防护拦截历史（默认 50，最大 200）。

### 4.2 `RouterFacade` 与 `RouteDecidedEvent`

- `routeMessage(RouteMessageCommand)`：按 `messageId` 幂等执行确定性规则路由；若决策为 `WAKE_AGENTS`，调用 `GuardFacade.checkWakeupAdmission` 校验准入，被拦时覆写为 `path=NONE`、`ruleCode=GUARD_BLOCKED`、`blockedByGuard=true`；落库 `rt_route_decision` 并发布 `RouteDecidedEvent`（含 `conversationId`、`messageId`、`teamId`、`taskId`、`targetMemberIds`、`chainDepth`、`ruleCode`）供 `mailbox` 监听写入待办。
- `listRouteDecisions(conversationId, limit)`：按创建时间倒序返回会话路由决策历史（默认 50，最大 200）。
- 事件监听：`RouterApplicationService.onMessageCreated(MessageCreatedEvent)` 自动驱动消息路由。

---

## 5. REST 接口清单（`@ConditionalOnTeamsRole(TeamsRole.API)`）

| 方法 | 路径 | 说明 | 对应功能 |
|---|---|---|---|
| `GET` | `/api/v1/teams/{teamId}/guard-events?limit=50` | 查询团队防护拦截事件列表 | AG-044 / OPS-008 |
| `GET` | `/api/v1/conversations/{conversationId}/route-decisions?limit=50` | 查询会话消息路由决策历史 | AG-001 / OPS-007 |

---

## 6. 单元测试与架构验证

本地验证命令（JDK 17）：

```bash
cd cimiteam-controller
JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home \
  ./mvnw -pl teams-app -am \
  -Dtest="com.cimi.teams.guard.**.*Test,com.cimi.teams.router.**.*Test,ArchitectureTest,ModularityTest" \
  -Dsurefire.failIfNoSpecifiedTests=false test spotless:check
```

| 测试类 | 用例数 | 覆盖范围 |
|---|---|---|
| `GuardEvaluationRulesTest` | 6 | R27 任务暂停/取消链式拒绝、R25 深度阈值边界、AG-044 往返阈值边界、BG-007 并发上限、成员对无向键、分页上限钳位 |
| `GuardApplicationServiceTest` | 6 | 正常放行、R27 任务暂停/取消拒绝与落库、深度超限建 `GUARD_CONTINUE` 待办、往返超限建 `GUARD_CONTINUE` 待办、并发上限拦截、历史列表查询 |
| `RedisPingPongCounterStoreTest` | 1 | ZSET 窗口裁剪、成员写入、TTL 续期与计数返回 |
| `GuardControllerTest` | 2 | `@ConditionalOnTeamsRole(TeamsRole.API)` 注解与 `GET /api/v1/teams/{teamId}/guard-events` 响应信封 |
| `DeterministicRoutingEngineTest` | 7 | 进度问句与执行请求的区分、 R28 `ASSISTANT`/`FAST_PATH` 固定 `NONE`、`ASIDE`/`agentReadable=false` 跳过、显式 `@MEMBER`/`@LEADER`（屏蔽自身与 `@ALL_HUMANS`）、R26 `LEADER_DEFAULT` 仅限 `HUMAN`、R28 `FAST_ASK_DEGRADED`、显式 `@` 真人不回退 Leader |
| `RouterApplicationServiceTest` | 17 | 单目标分流、超时、异常与无效预测降级、 寒暄跳过、显式提及优先、 `MessageCreatedEvent` 自动路由与事件发布、Guard 拦截覆写 `GUARD_BLOCKED`、`NONE` 跳过 Guard、`messageId` 幂等防重、路由历史查询 |
| `RouterControllerTest` | 2 | `@ConditionalOnTeamsRole(TeamsRole.API)` 注解与 `GET /api/v1/conversations/{conversationId}/route-decisions` 响应信封 |
| `ArchitectureTest` & `ModularityTest` | 2 | 验证 `guard.domain` / `router.domain` 零框架依赖及 Spring Modulith 模块边界合规 |

## V29 圆桌发言与停止

圆桌使用会话绑定版本的参与者顺序和轮次。每个协作会话只能启动一次圆桌。首条可供 Agent 读取、没有显式提及的真人 NORMAL 消息唤醒首位参与者。真人显式 @ 仍走普通路由，不改变轮次。旁白、系统消息和不可读消息不推进圆桌。

轮到的 Agent 发送一条可读 NORMAL 消息后，系统计一次发言，按名单顺序唤醒下一位。其他参与者提前发言、重复投递同一消息或真人补充说明均不推进。每轮全员各发言一次。所有发言完成后进入 COMPLETED。下一位已停用时进入 INACTIVE，Guard 拦截时进入 GUARD_BLOCKED。预算仍在领取时检查。

| 请求 | 权限及结果 |
|---|---|
| GET `/api/v1/team-sessions/{id}/roundtable` | 团队所有者或活跃真人成员查询 status、completedTurns 和 waitingFor。尚未启动时返回 404 |
| POST `/api/v1/team-sessions/{id}/roundtable/stop` | 所有者将 RUNNING 改为 STOPPED。重复停止保留终态 |

id 是协作会话 ID。每次轮换或停止都会取消该会话未领取的 ROUNDTABLE_TURN 待办。已领取的执行可继续返回消息，停止后的消息不会重新开启圆桌。Worker 上下文中的 response_mode 为 ROUNDTABLE。结论整理可写入协作说明，系统不自动生成总结。
