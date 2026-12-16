# 支撑业务模块文档（`context` / `event` / `budget` / `audit`）

> 本文档说明 `teams-app` 中 4 个一期支撑业务模块（`com.cimi.teams.context`、`com.cimi.teams.event`、`com.cimi.teams.budget`、`com.cimi.teams.audit`）的职责边界、六边形分层架构、Flyway 表结构（`V15__context_event_budget_audit_tables.sql`）、对外 `Facade` 契约、REST 接口与单元测试覆盖情况。
> 架构与接口权威来源：[一期数据库表结构](../architecture/java/phase1-db-schema.md)（§0.2、§14、§15.1、§15.3 R7、§16.2）与 [功能清单](../architecture/java/backend-java-features.md)（CX-001 ~ CX-003、EV-002、BG-003、BG-004、BG-007、AD-009）。

---

## 0. 公共约束与 Flyway 脚本

- **脚本路径**：`cimiteam-controller/teams-app/src/main/resources/db/migration/V15__context_event_budget_audit_tables.sql`
- **公共字段**：全部 5 张表（`ctx_summary`、`ctx_item`、`ev_event_store`、`bg_usage_ledger`、`aud_audit_log`）均包含 6 个强制公共字段：`id`、`is_delete`、`create_by`、`create_time`、`update_by`、`update_time`，对应实体统一继承 `BaseEntity`。
- **六边形边界**：各模块均独立声明 `api/package-info.java`（`@NamedInterface("api")`）；`..domain..` 包严格保持纯 Java（零 Spring / MyBatis-Plus / Kafka 依赖）；所有 REST 控制器均标注 `@ConditionalOnTeamsRole(TeamsRole.API)` 并返回 `ApiResponse<T>`。

---

## 1. 共享上下文模块（`com.cimi.teams.context`）

### 1.1 功能定位（CX-001 ~ CX-003）

- **会话分段摘要（CX-002）**：记录长会话的区间摘要（`from_seq` ~ `to_seq`），写入更大覆盖范围的新摘要时自动将同会话下被覆盖的历史有效摘要标记为 `superseded = true`，便于 Agent 上下文增量注入。
- **作用域共享上下文条目（CX-001）**：支持按 `CONVERSATION` / `TEAM` / `TASK` / `SESSION` 作用域维护目标（`GOAL`）、决策（`DECISION`）、事实（`FACT`）、产物引用（`ARTIFACT_REF`）、记忆（`MEMORY`）与资源（`RESOURCE`）条目。

### 1.2 表结构

1. **`ctx_summary`**（会话分段摘要）：
   - 业务字段：`conversation_id`、`from_seq`、`to_seq`、`summary`、`model`、`superseded`（默认 `false`）+ 6 个公共字段。
   - 索引：`idx_ctx_summary_conv_to_seq (conversation_id, to_seq DESC) WHERE superseded = false AND is_delete = 0`。
2. **`ctx_item`**（作用域共享上下文条目）：
   - 业务字段：`scope_type`、`scope_id`、`item_type`、`title`、`content`、`ref_type`、`ref_id`、`version`（默认 `1`）+ 6 个公共字段。
   - 索引：`idx_ctx_item_scope_time (scope_type, scope_id, create_time DESC) WHERE is_delete = 0`、`idx_ctx_item_scope_type_time (scope_type, scope_id, item_type, create_time DESC) WHERE is_delete = 0`。

### 1.3 对外契约（`ContextFacade`）

| 方法 | 说明 |
|---|---|
| `Optional<ContextSummaryDto> getLatestSummary(String conversationId)` | 查询会话最新未被替代的分段摘要 |
| `ContextSummaryDto upsertSummary(UpsertContextSummaryCommand command)` | 校验 `fromSeq >= 1 && toSeq >= fromSeq`，替代历史覆盖摘要并写入新摘要 |
| `List<ContextItemDto> listContextItems(String scopeType, String scopeId)` | 按作用域查询共享上下文条目（按创建时间倒序） |
| `ContextItemDto addContextItem(AddContextItemCommand command)` | 校验并新增一条共享上下文条目 |
| `ConversationContextDto getConversationContext(String conversationId)` | 聚合查询会话最新摘要与会话级上下文条目 |

### 1.4 REST 接口

- `GET /api/v1/conversations/{id}/context`：`ContextController#getConversationContext`，返回 `ApiResponse<ConversationContextDto>`。

### 1.5 单元测试

- `ContextPolicyTest`（5 用例）：枚举解析、序号范围边界、替代规则与文本校验。
- `ContextApplicationServiceTest`（5 用例）：替代写入摘要、空查询、条目增查、聚合上下文与空命令校验。
- `ContextControllerTest`（1 用例）：MockMvc 验证 `GET /api/v1/conversations/{id}/context`。

---

## 2. 领域事件存储模块（`com.cimi.teams.event`）

### 2.1 功能定位（EV-002）

- 提供只追加的领域事件存储能力，记录聚合根变更事件、因果与链路追踪标识（`causation_id`、`correlation_id`、`trace_id`），并支持按团队与事件类型倒序检索事件流。

### 2.2 表结构

- **`ev_event_store`**（领域事件存储）：
  - 业务字段：`type`、`schema_version`（默认 `1`）、`aggregate_type`、`aggregate_id`、`aggregate_version`、`team_id`、`team_session_id`、`task_id`、`actor_id`、`actor_type`、`payload`（`jsonb`，默认 `'{}'::jsonb`）、`causation_id`、`correlation_id`、`trace_id` + 6 个公共字段。
  - 索引：`idx_ev_event_store_team_type_time`、`idx_ev_event_store_task_time`、`idx_ev_event_store_session_time`、`idx_ev_event_store_agg_time`（均带 `WHERE is_delete = 0`）。

### 2.3 对外契约（`EventStoreFacade`）

| 方法 | 说明 |
|---|---|
| `EventRecordDto recordEvent(RecordEventCommand command)` | 校验并追加一条领域事件至 `ev_event_store`（`schemaVersion` 默认 1，`payload` 默认 `"{}"`） |
| `List<EventRecordDto> listEvents(String teamId, String eventType, int limit)` | 按团队 ID、可选事件类型与条数上限（默认 50，最大 200）倒序查询事件流 |

### 2.4 REST 接口

- `GET /api/v1/teams/{teamId}/events?eventType=&limit=`：`EventController#listTeamEvents`，返回 `ApiResponse<List<EventRecordDto>>`。

### 2.5 单元测试

- `EventStorePolicyTest`（2 用例）：默认值规范化、条数上限截断与必填字段校验。
- `EventStoreApplicationServiceTest`（3 用例）：事件落库、列表映射与空命令校验。
- `EventControllerTest`（1 用例）：MockMvc 验证 `GET /api/v1/teams/{teamId}/events`。

---

## 3. 预算与用量账本模块（`com.cimi.teams.budget`）

### 3.1 功能定位（BG-003、BG-004、BG-007、R7）

- 记录每次 Activation（`TURN`）与摘要生成（`SUMMARY`）的 Token 与耗时消耗；严格落实 **R7**：
  - 新增 `active_exec_ms bigint` 冗余落账字段，记录不含人工/事件等待的活跃执行时长，使 `budget` 模块无需跨模块 JOIN `mb_activation` 即可独立汇总；
  - 将原唯一索引 `uk_usage_activation` 降级为普通索引 `idx_usage_activation (activation_id, kind, create_time) WHERE activation_id IS NOT NULL AND is_delete = 0`（防重记账改由 `CompleteTurn` 对 `mb_activation` 的状态 CAS 保证）。

### 3.2 表结构

- **`bg_usage_ledger`**（用量账本）：
  - 业务字段：`team_id`、`team_session_id`、`task_id`、`root_task_id`、`team_member_id`、`activation_id`、`kind`（`TURN`/`SUMMARY`）、`model`、`input_tokens`、`output_tokens`、`duration_ms`、`active_exec_ms`（R7）+ 6 个公共字段。
  - 索引：`idx_bg_usage_root_task_time`、`idx_bg_usage_team_time`、`idx_usage_activation`（R7 普通索引）。

### 3.3 对外契约（`BudgetFacade`）

| 方法 | 说明 |
|---|---|
| `UsageLedgerDto recordUsage(RecordUsageCommand command)` | 校验 Token 非负、时长非负且 `activeExecMs <= durationMs` 后写入账本（`rootTaskId` 为空时自动回落至 `taskId`） |
| `UsageSummaryDto summarizeTeamUsage(String teamId)` | 按团队汇总记录数、Turn/Summary 次数、输入/输出/总 Token、总耗时与活跃执行时长 |
| `UsageSummaryDto summarizeTaskUsage(String rootTaskId)` | 按根任务汇总消耗指标 |

### 3.4 REST 接口

- `GET /api/v1/teams/{teamId}/usage`：`BudgetController#summarizeTeamUsage`，返回 `ApiResponse<UsageSummaryDto>`。
- `GET /api/v1/tasks/{taskId}/usage`：`BudgetController#summarizeTaskUsage`，返回 `ApiResponse<UsageSummaryDto>`。

### 3.5 单元测试

- `BudgetPolicyTest`（3 用例）：`UsageKind` 解析、R7 `activeExecMs <= durationMs` 约束校验与纯领域聚合统计。
- `BudgetApplicationServiceTest`（3 用例）：记账落库（含 `activeExecMs` 与 `rootTaskId` 回落）、团队/任务汇总与非法参数校验。
- `BudgetControllerTest`（1 用例）：MockMvc 验证团队与任务两个用量查询端点。

---

## 4. 审计日志模块（`com.cimi.teams.audit`）

### 4.1 功能定位（AD-009）

- 提供只追加的系统与业务操作审计留痕能力，记录操作人（`USER`/`AGENT`/`SYSTEM`）、动作编码、资源类型与 ID、调用来源（`WEB`/`MCP`/`GRPC`/`SYSTEM`）、脱敏摘要、客户端 IP、Trace ID 与执行结果（`SUCCESS`/`DENIED`/`FAILED`），并向审计员提供多维检索接口。

### 4.2 表结构

- **`aud_audit_log`**（审计日志）：
  - 业务字段：`actor_id`、`actor_type`、`actor_name`、`action`、`resource_type`、`resource_id`、`team_id`、`summary`、`client_ip`、`source`、`trace_id`、`result` + 6 个公共字段。
  - 索引：`idx_aud_audit_log_actor_time`、`idx_aud_audit_log_resource_time`、`idx_aud_audit_log_action_time`、`idx_aud_audit_log_team_time`（均带 `WHERE is_delete = 0`）。

### 4.3 对外契约（`AuditFacade`）

| 方法 | 说明 |
|---|---|
| `AuditLogDto record(RecordAuditCommand command)` | 校验并追加一条审计日志记录 |
| `List<AuditLogDto> listAuditLogs(AuditQuery query)` | 按操作人、资源、动作、团队、结果与时间区间倒序检索审计日志（默认 50 条，最大 200 条） |

### 4.4 REST 接口

- `GET /api/v1/admin/audit-logs`：`AuditController#listAuditLogs`，支持 `actorId`、`resourceType`、`resourceId`、`action`、`teamId`、`result`、`fromTime`、`toTime`、`limit` 查询参数，返回 `ApiResponse<List<AuditLogDto>>`。

### 4.5 单元测试

- `AuditPolicyTest`（2 用例）：`AuditActorType`/`AuditSource`/`AuditResult` 枚举解析、时间区间与条数上限校验。
- `AuditApplicationServiceTest`（3 用例）：审计日志落库、空查询与多维筛选、非法时间区间校验。
- `AuditControllerTest`（1 用例）：MockMvc 验证 `GET /api/v1/admin/audit-logs`。

---

## 5. 验证结果

- 执行命令：
  ```bash
  ./mvnw spotless:apply
  ./mvnw -pl teams-app -am \
    -Dtest="com.cimi.teams.context.**.*Test,com.cimi.teams.event.**.*Test,com.cimi.teams.budget.**.*Test,com.cimi.teams.audit.**.*Test,ArchitectureTest,ModularityTest" \
    -Dsurefire.failIfNoSpecifiedTests=false test spotless:check
  ```
- 结果：**32 tests run, 0 failures, 0 errors, 0 skipped**（含 `ArchitectureTest`、`ModularityTest` 及 4 个模块全部单元测试），`spotless:check` 全部通过。

## V21 团队与任务预算

Owner 调用 `GET /api/v1/teams/{teamId}/token-budget`，可选查询参数 rootTaskId 指向团队内根任务。未配置时 data 为空。PUT 同一路径设置总额度，例如 `{"tokens":20000,"expectedVersion":0}`。首次传 0，更新传上次返回的 version。返回 tokens、used、version、id 和关联的 todoId。

ClaimBatch 在领取租约前检查已记账的输入与输出 Token 之和。命中缓存的输入单列 cached_tokens，不重复计费。达到团队或根任务额度后返回空批次，生成一条追加预算待办。设置高于已用量的新额度时结清尚在 OPEN 的待办，下次领取重新检查。已运行的 Turn 不会被中止，未预留其预计用量。

## 团队记忆和资源引用

活跃成员 GET `/api/v1/teams/{teamId}/shared-context`。Owner POST 同路径，传 title、content 创建团队记忆。附 refType 和 refId 创建引用，类型为 DOCUMENT、KNOWLEDGE_BASE 或 MEMORY。可加 taskId 查询参数将引用限制在本团队指定任务。外部引用仅保存标识，不授予访问权限。

PUT 或 DELETE `/api/v1/teams/{teamId}/shared-context/{id}?version=1` 更新或删除。任务引用需要带原 taskId。版本冲突或仍有引用时拒绝删除。MEMORY 只能引用同一团队中有效的记忆。
