# Mailbox 与 Agent 执行模块文档（`mailbox`）

> 本文档说明 `teams-app` 中 `com.cimi.teams.mailbox`（一期最核心的 Agent 协作执行调度模块）的职责边界、六边形分层架构、Flyway 表结构（`V17__mailbox_tables.sql`）、全量 `worker.proto` gRPC 服务契约、Spring AI MCP Server Tools、REST 接口、定时唤醒扫描（`mailbox-wake-scan`）、`ReportAlive` 故障对账与单元测试覆盖情况。
> 架构与接口权威来源：
> - [一期数据库表结构](../architecture/java/phase1-db-schema.md)（§0.2、§10，R6 / R7 / R16 / R18 / R19 / R20 / R21 / R22 / R24 / R25 / R27）
> - [一期对外接口文档](../architecture/java/phase1-api.md)（§11、§18、§19、§20）
> - [Worker gRPC 协议定义](../../contracts/proto/cimi/teams/worker/v1/worker.proto)

---

## 1. 功能总览

| 能力域 | 核心规则 |
|---|---|
| 事件驱动入队与防抖 | 监听 `RouteDecidedEvent`、`TaskAssignedEvent` 写 `mb_mailbox_item`（普通聊天带 `debounce-ms` 防抖延迟）并同事务经 `OutboxService` 写 `teams.mailbox` / `mailbox.ready`；监听 `MessageRecalledEvent` 取消未领 `READY` 待办 |
| 批量领取与独占租约（R16/R22/R24/R25） | `ClaimBatch` 先查 `status='READY' AND available_at <= now()` 按 `(priority, create_time)` 排序：无到期可领待办时返回空批次，**不递增 `fencing_token`、不占租约、不建 Activation**（R16）；团队并发统计排除处于审批等待中的 Activation（R22），满载返回 `MB_4291 / RESOURCE_EXHAUSTED`（R16）；换主调用 `SessionFacade.revokeCredentialIfHolderChanged` 作废旧凭证（R24）；聚合本批待办最大 `chain_depth` 落入 Activation（R25） |
| 统一 Fencing 校验（R18） | `RenewLease`、`ReleaseLease`、`AckBatch`、`GetActivationContext`、`IssueMcpCredential`、`Report`、`StreamProgress`、`CompleteTurn`、`RequestPermission`、`GetPermissionDecision` 统一校验 `mb_lease.activation_id = req.activation_id AND fencing_token = req.fencing_token AND holder_worker_id IS NOT NULL`（`RenewLease` 额外要求 `expires_at >= now()`），不满足抛 `MB_4091 / FAILED_PRECONDITION`；释放、确认与对账接管均递增 `fencing_token` 并清空持有者 |
| Turn 终态提交（R6/R7/R19/R21） | 先执行非终态 CAS `UPDATE mb_activation ... WHERE id=? AND status IN ('CLAIMED','SUBMITTED','RUNNING','UNKNOWN')` 保证幂等（R7）；除三期工具审批挂起外，同事务调用 `ApprovalFacade.voidOpenTodosByActivation` 与 `AgentFacade.voidOpenDecisionsByActivation` 作废未决待办与权限决策（R21）；仅 `SUCCEEDED`/`YIELDED` 推进 `consumed_seq`（R19）；调用 `BudgetFacade.recordUsage` 记账（含 `active_exec_ms`，R7）；按 R6 发 `STREAM_END` 或 `STREAM_ABORT`（`YIELDED` 无文本时发 `STREAM_ABORT(reason=YIELDED)`） |
| 级联取消与控制路由（R17/R27） | `POST /api/v1/activations/{id}:cancel` 及 `TaskPausedEvent`/`TaskCancelledEvent`/`TeamMemberPausedEvent` 同事务取消会话内 `chain_depth > 0` 的 `READY` 待办（R27），并经 `WorkerControlBus`（Redis `ctl:worker:{workerId}`）实时向 `ControlService.WatchControls` 推送 `CANCEL_ACTIVATION`；`TodoDecidedEvent` 实时推送 `PERMISSION_DECIDED` |
| 定时唤醒扫描（R16） | `MailboxWakeScanJob`（`@ConditionalOnTeamsRole(TeamsRole.SCHEDULER)` + `@SchedulerLock("mailbox-wake-scan")`）周期扫描存在到期 `READY` 待办且无有效租约的成员会话并补发 `mailbox.ready` Outbox |
| 存活上报与故障对账（R20） | `ReconcileService.ReportAlive` 对账在途 Activation：租约过期/已取消但 Worker 仍在跑的返回 `activation_ids_to_abort`；失联/缺失的标 `FAILED(retryable=true)`、`fencing_token + 1`、待办退避退回 `READY`、作废未决审批，并按 R6 读草稿快照落 `interrupted=true` 消息发 `STREAM_ABORT` |
| MCP Server Tools（R3/R24/R25） | 基于 Spring AI `@Tool` 暴露 `read_messages`（返回 `nextSeq` 与 `messageId`）、`post_message`（可选 `clientMsgId` + `turn:{activationId}:{conversationId}:{hash}` 去重，传播 `chain_depth + 1`）、`create_subtask`、`claim_task`、`publish_artifact`；统一校验 MCP 令牌与 `mb_lease.holder_worker_id` 一致（R24），不满足抛 `MCP_4031` |

---

## 2. 六边形包结构

```text
com.cimi.teams.mailbox
├── package-info.java                              # @ApplicationModule(displayName = "Member Mailbox")
├── api/                                           # @NamedInterface("api") — 唯一对外可见包
│   ├── package-info.java
│   ├── MailboxFacade.java                         # 跨模块同步门面契约
│   ├── EnqueueMailboxItemCommand.java             # 待办入队命令
│   ├── MailboxItemDto.java                        # 待办 DTO
│   ├── ClaimBatchResultDto.java                   # 批量领取结果 DTO
│   ├── ItemAckCommand.java / AckBatchResultDto.java
│   ├── CompleteTurnCommand.java / CompleteTurnResultDto.java
│   ├── ActivationDto.java / ActivationTimelineEntryDto.java / ActivationDetailDto.java
│   ├── ActivationContextDto.java / IssuedMcpEndpointDto.java / McpActiveActivationDto.java
│   ├── PermissionRequestCommand.java / PermissionRequestResultDto.java / PermissionDecisionQueryResultDto.java
│   ├── ControlCommandDto.java / ReportAliveResultDto.java
├── domain/                                        # 纯 Java 领域层（零 Spring/MyBatis/Kafka 依赖）
│   ├── MailboxItemStatus.java                     # READY / CLAIMED / DONE / SKIPPED / CANCELLED / FAILED
│   ├── ActivationStatus.java                      # CLAIMED / SUBMITTED / RUNNING / SUCCEEDED / FAILED / CANCELLED / YIELDED / UNKNOWN
│   ├── YieldKind.java                             # NONE / YIELD_CHECKPOINT / YIELD_SUSPEND / YIELD_WAIT_EVENT
│   └── MailboxDomainRules.java                    # R18 fencing、指数退避、R7 终态/序号、R19 consumed_seq、R25 chain_depth、R6 终止帧、R3 去重键
├── infrastructure/                                # MyBatis-Plus 持久化与 Redis 控制总线
│   ├── MailboxItemEntity.java / MailboxItemMapper.java
│   ├── MailboxLeaseEntity.java / MailboxLeaseMapper.java
│   ├── ActivationEntity.java / ActivationMapper.java
│   ├── ActivationItemEntity.java / ActivationItemMapper.java
│   └── ControlCommandListener.java / WorkerControlBus.java / RedisWorkerControlBus.java
├── application/                                   # 用例编排、事务边界、事件监听与定时扫描
│   ├── MailboxApplicationService.java             # 实现 MailboxFacade + @EventListener
│   └── MailboxWakeScanJob.java                    # @ConditionalOnTeamsRole(SCHEDULER) + @SchedulerLock
└── adapter/                                       # gRPC、MCP Tools、REST 入站适配器
    ├── GrpcSupport.java                           # BizException -> gRPC Status + x-teams-error-reason 元数据
    ├── MailboxGrpcService.java                    # @ConditionalOnTeamsRole(CORE) MailboxService
    ├── ContextGrpcService.java                    # @ConditionalOnTeamsRole(CORE) ContextService
    ├── ExecutionContextGrpcService.java           # @ConditionalOnTeamsRole(CORE) ExecutionContextService
    ├── ActivationGrpcService.java                 # @ConditionalOnTeamsRole(CORE) ActivationService
    ├── PermissionGrpcService.java                 # @ConditionalOnTeamsRole(CORE) PermissionService
    ├── ControlGrpcService.java                    # @ConditionalOnTeamsRole(CORE) ControlService
    ├── ReconcileGrpcService.java                  # @ConditionalOnTeamsRole(CORE) ReconcileService
    ├── TeamsMcpToolService.java / TeamsMcpToolConfig.java  # @ConditionalOnTeamsRole(CORE) Spring AI @Tool
    └── ActivationController.java / CancelActivationRequest.java # @ConditionalOnTeamsRole(API)
```

---

## 3. Flyway 表结构（`V17__mailbox_tables.sql`）

所有表均包含 6 个平台公共字段（`id`、`is_delete`、`create_by`、`create_time`、`update_by`、`update_time`）：

| 表名 | 用途 | 关键字段与索引 |
|---|---|---|
| `mb_mailbox_item` | Agent 待办队列 | `member_session_id`、`team_member_id`、`team_session_id`、`trigger_type`、`priority`、`dedup_key`（唯一索引）、`chain_depth`（R25）、`status`、`available_at`、`version`（乐观锁）；部分索引 `idx_mb_ready (member_session_id, priority, create_time) WHERE status='READY'`、`idx_mb_trigger_ref`、`idx_mb_team_session_ready` |
| `mb_lease` | 成员会话独占租约 | `member_session_id`（唯一索引）、`fencing_token`（R18 单调递增）、`holder_worker_id`、`activation_id`、`expires_at`；部分索引 `idx_mb_lease_holder_worker`、`idx_mb_lease_expires_at` |
| `mb_activation` | Activation 执行投影 | `request_id`（唯一索引）、`team_id`、`fencing_token`、`worker_id`、`status`（支持 `YIELDED` R19）、`chain_depth`（R25）、`draft_id`/`attempt`（R6）、`yield_kind`、`active_exec_ms`/`wait_duration_ms`（R7）、`status_seq`；索引 `idx_mb_activation_member_session`、`idx_mb_activation_task`、`idx_mb_activation_team`、`idx_mb_activation_in_flight` |
| `mb_activation_item` | Activation 与待办批次关系 | `(activation_id, mailbox_item_id)` 唯一索引、`ack_status`、`acked_at` |

---

## 4. Worker gRPC 服务契约（`TeamsRole.CORE`）

所有 gRPC 服务继承 `teams-contracts` 生成的 `*ImplBase` 并由 Spring Boot 4.2 `spring-boot-starter-grpc-server` 自动注册；业务异常由 `GrpcSupport` 映射为标准 gRPC 状态码并在 Trailer `x-teams-error-reason` 中透传错误码：

| gRPC Service | RPC 方法 | 核心行为与错误码 |
|---|---|---|
| `MailboxService` | `ClaimBatch` / `RenewLease` / `ReleaseLease` / `AckBatch` | 空批次不占租约（R16）；已占租约 `ALREADY_EXISTS (MB_4092)`；并发满载 `RESOURCE_EXHAUSTED (MB_4291)`；fencing 失效 `FAILED_PRECONDITION (MB_4091)` |
| `ContextService` | `GetActivationContext` | 校验 R18 fencing，返回结构化 L1/L3 协作事实包与 `consumed_seq_after`、`previous_turn_interrupted` |
| `ExecutionContextService` | `IssueMcpCredential` | 校验 R18 fencing，调用 `SessionFacade.issueMcpCredential` 签发/轮换短期凭证并绑定当前 `worker_id`（R24） |
| `ActivationService` | `Report` / `StreamProgress` / `CompleteTurn` | `Report` 按 `status_seq` 防乱序并回填 `provider_session_id`；`StreamProgress` 客户端流扇出 IM 草稿帧；`CompleteTurn` 落实 R6/R7/R19/R21 |
| `PermissionService` | `RequestPermission` / `GetPermissionDecision` | 策略命中立即 `DECIDED`；需人工审批时同事务建 `PERMISSION_APPROVAL` 待办（含 `rule_pattern_hint` R21）并返回 `PENDING`；`GetPermissionDecision` 支持 R17 轮询兜底与 R21 `VOIDED` |
| `ControlService` | `WatchControls` / `AckControl` | 服务端流订阅 `WorkerControlBus`（Redis `ctl:worker:{workerId}`），实时推取消与权限审批结果（R17） |
| `ReconcileService` | `ReportAlive` | R20 存活上报对账，返回 `activation_ids_to_abort` 并回收失联 Activation |

---

## 5. Spring AI MCP Server Tools（`TeamsRole.CORE`）

三期检索工具只接受当前 Activation 凭证，校验租约、活跃 Agent、会话成员、历史范围与可读开关。关联其他会话的任务不扩大访问范围。知识库条目按 KNOWLEDGE_BASE / read 逐次检查，不发起审批，不拉取外部正文。返回 kind、id、snippet，不返回凭证。


由 `TeamsMcpToolService` 声明 `@Tool` 并经 `TeamsMcpToolConfig` 注册为 `ToolCallbackProvider`：

| Tool 名称 | 核心参数 | 返回内容 | 关键规约 |
|---|---|---|---|
| `get_shared_context` | `authorization` | 团队及当前任务的共享条目摘要，最多 20 条 | AG-031 |
| `search_context` | `authorization`, `keyword` | 当前会话消息、任务产物、共享知识，每类最多 10 条 | CX-004 |
| `read_messages` | `authorization`, `conversationId?`, `afterSeq?`, `limit?` | `{ messages: [{ messageId, seq, senderMemberId, senderType, text, createdAt }], nextSeq, hasMore }` | R3 / R10 / R24 |
| `post_message` | `authorization`, `conversationId?`, `markdown`, `mentions?`, `replyToMessageId?`, `clientMsgId?` | `{ messageId, seq }` | R3（自动 `turn:{activationId}:{conversationId}:{hash}` 去重）/ R24 / R25（`chain_depth + 1`） |
| `create_subtask` | `authorization`, `parentTaskId?`, `title`, `description?`, `assigneeMemberId?`, `acceptanceMode?`, `priority?`, `dependsOn?` | `{ taskId }` | R24 |
| `claim_task` | `authorization`, `taskId`, `expectedVersion?` | `{ taskId, version }` | R24 |
| `publish_artifact` | `authorization`, `taskId?`, `sourcePath`, `artifactName`, `artifactId?`, `note?`, `visibility?` | `{ artifactId, versionId, versionNo }` | R24 + 幂等键 `art:{activationId}:{sourcePath}` |

---

## 6. REST 接口（`TeamsRole.API`）

| 方法 | 路径 | 说明 |
|---|---|---|
| `GET` | `/api/v1/activations/{id}` | 查询 Activation 执行详情（含 `timeline`、`toolCalls`、`triggers`，R23） |
| `GET` | `/api/v1/activations/{id}/stream-snapshot` | 查询进行中执行的流式草稿快照（断线续看，R5） |
| `POST` | `/api/v1/activations/{id}:cancel` | 取消在途执行（R27 同事务取消会话内 `chain_depth > 0` 的 READY 待办并推送控制命令） |
| `GET` | `/api/v1/teams/{teamId}/activations` | 按团队查询 Activation 列表（支持 `?status=&limit=`） |

---

## 7. 定时唤醒与故障对账流程

1. **`mailbox-wake-scan`（R16）**：`MailboxWakeScanJob` 每 5 秒在 `SCHEDULER` 角色实例上持 ShedLock 执行 `scanWakeableSessions`，查询 `mb_mailbox_item` 中 `status = 'READY' AND available_at <= now()` 且对应 `mb_lease` 空闲或已过期的成员会话，写入 `mailbox.ready` Outbox 事件唤醒 Worker 再次 `ClaimBatch`。
2. **`ReportAlive` 故障对账（R20）**：Worker 周期上报 `running_activation_ids`：
   - 仍在运行但租约已过期或 Activation 已终态/取消的 ID 放入 `activation_ids_to_abort`；
   - 账面在途但未出现在 `running_activation_ids` 中的 Activation，CAS 标为 `FAILED(retryable=true)`、`mb_lease.fencing_token + 1` 并清空持有者、未完成待办指数退避退回 `READY`、作废未决审批与权限决策（R21）、读取 Redis 流式草稿快照落 `interrupted=true` 消息并发送 `STREAM_ABORT`（R6）。

---

## 8. 单元测试覆盖说明

| 测试类 | 覆盖范围 |
|---|---|
| `MailboxDomainRulesTest` | R18 fencing 校验（含 RenewLease 过期检查）、指数退避封顶、R19 `consumed_seq` 推进、R25 `chain_depth` 聚合与传播、R6 终止帧映射、R3 去重键、状态上报防乱序、枚举解析 |
| `MailboxApplicationServiceTest` | 入队去重与 Outbox、空批次不占租约（R16）、并发满载 `MB_4291` 与 R22 审批等待豁免、R24 换主作废凭证、R18 `MB_4091`、指数退避重试、R7 CAS 幂等与活跃耗时记账、R19 游标推进、R21 终态作废、R20 `ReportAlive` 对账与中断消息、R27 级联取消、R16 唤醒扫描、消息撤回取消、R24 MCP 持有者一致性校验 |
| `TeamsMcpToolServiceTest` | R24 `MCP_4031` 拦截、`read_messages` 返回 `messageId` & `nextSeq`（R3）、`post_message` 自动去重（R3）与 `chain_depth + 1`（R25）、`create_subtask` / `claim_task` / `publish_artifact` |
| `MailboxGrpcServicesTest` | 全量 7 个 gRPC 服务映射、`BizException` 到 gRPC Status/Trailer 映射、`StreamProgress` 客户端流、`WatchControls` 与 `RedisWorkerControlBus` 实时路由 |
| `ActivationControllerTest` | MockMvc 验证 `GET /api/v1/activations/{id}`（R23）、`POST /api/v1/activations/{id}:cancel`（R27）、`GET /api/v1/teams/{teamId}/activations` |
| `ArchitectureTest` & `ModularityTest` | 验证 `mailbox.domain` 零框架依赖及 Spring Modulith 跨模块边界合规 |

## 二期任务验收订阅（V19）

团队 Owner 使用 `PUT /api/v1/tasks/{taskId}/review-subscriptions/{memberId}`，请求体示例 `{"expiresAt":"2027-05-01T00:00:00Z"}`。成员必须是本团队 ACTIVE Agent。重复 PUT 更新到期时间，DELETE 同一路径取消。两个接口成功时 data 为 true。

任务进入 IN_REVIEW 后，系统重新检查成员状态，按任务、返工轮次和目标成员去重，向任务会话写入 REVIEW_REQUESTED 待办。到期和已取消的订阅不会触发。已入队的待办不因取消订阅被撤回。此类任务状态通知独立于下述按版本派发的验证。

## V25 订阅管理和手动唤醒

以下路径均以 `/api/v1/tasks/{taskId}` 为前缀，仅团队 Owner 可管理。

- GET `/review-subscriptions` 列出未到期的动态订阅。PUT `/review-subscriptions/{memberId}/enabled?enabled=false` 暂停，传 true 恢复。重新订阅自动启用。静态名单与动态名单取并集，同一成员只入队一次。
- POST `/agents/{memberId}/wake` 携带 Idempotency-Key（最多 96 字符），按任务、成员及请求标识去重。MANUAL_WAKE 优先级为 1，领取仍受预算和并发检查约束。
- 扫描器优先选择高优先级成员会话，同优先级先唤醒从未扫描或上次扫描最早的会话。

## 独立验证派发（V27）

1. 创建 purpose 为 VERIFICATION 的验收记录。系统按任务、输入版本哈希、验收目的和轮次复用记录。首次创建会通知任务固定流程中的静态验收人和仍有效的动态订阅者。
2. 在同一任务会话中由真人显式 @ Agent，消息附带 `"contextRefs":{"verificationId":"验收记录 ID"}`。服务端从已保存消息读取引用，校验团队、会话、待决状态、可调度任务、活跃 Agent 和产物所属根任务。普通 @、无效引用和跨会话引用沿用普通消息路由，不会关联验证。
3. 同一记录和同一目标 Agent 只生成一个 VERIFICATION_REQUESTED 待办，引用类型为 VERIFICATION。V27 表 mb_verification_source 按记录和成员保留 SUBSCRIPTION（记录 ID）与 MENTION（消息 ID）来源。重放相同来源不新增记录。不同版本、轮次和接收人分别派发。
4. 人工决定只取消该验证尚处于 READY 的待办。已领取的执行不会被强制中断。Worker 获取上下文时，待决验证的 TriggerItem 含字段 7 verification_artifact_version_ids 和字段 8 verification_round。外部 Worker 需重新生成客户端并读取这些字段。

## 二期 R23 执行轨迹（V35）

`GET /api/v1/activations/{id}` 仅向活跃团队成员返回执行详情。

- `permissionDecisions` 按请求时间返回本次执行的工具权限决定摘要，排除参数摘要和会话规则提示。

- `timeline` 按写入顺序读取 `mb_activation_status_log`。数据库触发器捕获领取、Worker 状态上报和终态写入，包括取消和对账。旧数据按原有领取、开始、结束时间补齐，无法还原历史中间状态。
- `toolCalls` 按 attempt、seq 返回 `mb_activation_tool_call` 中的工具事件。每条包括工具调用 ID、标题、种类、状态及接收时间 at。同一调用可有多个状态，重复的执行 ID、轮次和事件序号只保留首次上报。没有持久化工具事件时回退至流式快照。
- 状态和工具事件要求有效租约。工具事件拒绝错误草稿、错误轮次和终态后的写入。两张明细表不保存工具参数、返回正文、文本增量或思考内容。

参见[二期接口、升级与验收记录](phase2-acceptance.md)。

## 三期工具审批挂起（V52）

Worker 通过现有 gRPC 字段接入。调度器从 mailbox.ready 的 data.providerCode 选择 Worker，ClaimBatch 返回成员会话的 providerCode 和 providerSessionId。Java 通过提供方的 yieldSuspend 能力判断是否允许挂起。

1. 先持久化可恢复的执行上下文，通过 ReportActivationState 上报 providerSessionId。RequestPermission 返回 PENDING 后保存 todoId 与工具调用的对应关系。当前仅支持一个 Turn 关联一条人工工具审批，不能把多笔申请合并为一次挂起。
2. 提交 CompleteTurn，outcome 为 YIELDED，yieldKind 为 YIELD_SUSPEND，不带最终文本。成功时服务端在同一事务内确认原批次、释放租约、保留审批并记账。Worker 此时应退出当前执行，不再调用 AckBatch 或续租。未声明该能力的提供方继续使用原有在线等待流程。
3. 等待期间同一成员会话不领取其他任务。人工决定或超时后生成单独的 PERMISSION_RESUME 批次，triggerRefType 为 PERMISSION_TODO，triggerRefId 为原 todoId。审批先于挂起提交时立即生成恢复项。取消或待办作废不会触发恢复。
4. 新 Worker 用新的 activationId、fencingToken 和原 todoId 调用 GetPermissionDecision。只有当前批次领取的恢复项可读取对应历史决定。超时按 REJECT_ONCE 处理。应用决定后按普通 Turn 完成并确认批次。

测试覆盖同一团队的两种成员会话、旧租约失效、换 Worker 恢复、审批与挂起的两种提交顺序、超时和取消。真实进程检查点保存、算力回收及进程重启需要外部 Worker 联调。

## 三期执行纠偏（AG-043，V53）

当前 Worker 控制协议没有实时插入指令的能力。团队负责人可在自己参加的会话中调用 `POST /api/v1/activations/{id}:steer`，为正在执行的 Agent 排队一条指令。

```json
{"requestId":"review-20261215-1","instruction":"只生成草稿，暂缓发布。"}
```

- requestId 为 1 至 64 个英文字母、数字、下划线、点或短横线。instruction 必填，最多 2000 字符。仅受理有效租约下的 CLAIMED、SUBMITTED、RUNNING 执行，要求成员、团队和会话有效。
- 返回 id、status 和 deliveryActivationId。首次受理为 QUEUED。相同执行、操作人、请求标识和内容重试返回原记录的当前状态，内容冲突返回 409。领取后可看到实际投递的执行 ID。DONE 仅代表 Worker 已确认该批次。
- 当前执行仍可继续产生外部操作。纠偏没有立即中止或撤销操作的效果。审批恢复优先，其次为独立纠偏批次，再处理普通消息。取消原执行、暂停成员及暂停或取消任务时，待领取的相关纠偏会随队列取消。
- Worker 通过 GetActivationContext 的 TriggerItem.summary 读取 STEER 指令。仅持有领取该条目的有效租约才能读取。指令是用户输入，沿用现有工具权限和审批限制。审计记录 activation.steer 和纠偏 ID，不复制正文。
