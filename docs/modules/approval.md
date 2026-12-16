# 审批、统一真人待办与人工验收模块文档（`approval`）

> 本文档说明 `teams-app` 中 `com.cimi.teams.approval`（统一真人待办 Human Todo、多入口唯一决定 CAS、逾期升级、工具权限审批回调、Activation 终态作废及绑定产物版本的人工验收）业务模块的职责边界、六边形分层架构、Flyway 表结构、对外 `ApprovalFacade` 与领域事件契约、REST 接口及单元测试覆盖情况。
> 架构与接口权威来源：[一期数据库表结构](../architecture/java/phase1-db-schema.md)（§0.2、§11.4、§12、§18.7）、[一期对外接口文档](../architecture/java/phase1-api.md)（§9、§20）与 [功能清单](../architecture/java/backend-java-features.md)（TD-001 ~ 004、TD-006 ~ 008、TD-020、TD-021、TD-023、TD-030、TD-033 ~ 037）。

---

## 1. 功能总览

| 编号 | 功能 | 核心业务规则 |
|---|---|---|
| TD-001 | 统一生成真人待办 | 覆盖 5 类待办：`PERMISSION_APPROVAL`（工具权限）、`TASK_ACCEPTANCE`（人工验收）、`GUARD_CONTINUE`（循环防护确认）、`CLARIFICATION`（Agent 提问澄清）、`GENERAL_APPROVAL`（通用审批）；创建时自动回填团队负责人为默认升级人，经 `NotificationFacade` 发站内提醒并发布 `TodoCreatedEvent` |
| TD-002 / PW-002 | 待办列表、汇总与详情 | 支持按 `status=OPEN\|DECIDED\|EXPIRED\|VOIDED`（R29/R30）、`kind`、`teamId`、`overdue` 游标分页查询，及个人待办数量汇总（`open` / `overdue` / `byKind`） |
| TD-003 / OP-006 | 多入口唯一决定（CAS） | 工作台（`WORKBENCH`）、IM 卡片（`IM_CARD`）、Pack（`PACK`）共用同一用例，通过显式 CAS SQL（`WHERE id=? AND status='OPEN' AND is_delete=0` 及可选 `version=?`）保证只接受一次决定；并发竞争失败或已处理抛 `TODO_4091`（回传已有 `decision`）；已作废/过期抛 `TODO_4221`（R21）；决定与类型不匹配抛 `TODO_4222` |
| TD-004 | 回复 Agent 提问 | `POST /api/v1/todos/{id}:answer` 封装为 `ANSWERED` 决定走同一 CAS 流程，发布 `TodoDecidedEvent` 供下游上下文回注 |
| TD-006 | 逾期扫描与升级 | `expireOverdueTodos()` 扫描 `status='OPEN' AND due_at <= now`，原子标记 `EXPIRED` 并写 `escalated_at`，经 `NotificationFacade` 向升级人（默认团队负责人）发送 `URGENT` 级别站内升级通知 |
| TD-007 / R21 | Activation 终态作废 | `voidOpenTodosByActivation(activationId, reason)` 同事务批量将关联 `OPEN` 待办置为 `VOIDED` 并写 `void_reason='ACTIVATION_ENDED'`，同步回调 `AgentFacade.voidOpenDecisionsByActivation` 并逐条发布 `TodoVoidedEvent` |
| TD-008 | 标记已读 | `POST /api/v1/todos/{id}:read` 仅更新 `read_at`，不改变待办业务状态 |
| TD-020 / 021 / 023 | 审批发起、决策与审计 | 支持人或 Agent 发起审批；`REJECT` 强制填写原因；每次成功决定同步落库 `ap_approval_decision` 审计记录（按 `todo_id` 唯一约束） |
| AG-065 | 工具权限审批回调 | `PERMISSION_APPROVAL` 待办决出后同步回调 `AgentFacade.recordHumanDecision`（支持 `ALLOW_ALWAYS`/`REJECT_ALWAYS` 或 `rememberInSession=true` 写入会话规则），并发布 `TodoDecidedEvent` 供 `mailbox`/`ControlService` 推送给 Worker |
| TD-030 / 033 ~ 037 | 绑定产物版本的人工验收 | 严格校验并绑定 `artifact_version_id` 与 `artifact_version_ids`（缺失抛 `TASK_4224`），计算 `input_hash` 保障版本隔离与 `(task_id, input_hash, purpose, round)` 唯一；新轮次提交自动将旧 `PENDING` 验收记录置为 `SUPERSEDED` 并作废旧待办；验收通过/驳回同步回调 `WorkspaceFacade.markArtifactVersionAcceptance` |

---

## 2. 六边形包结构

```text
com.cimi.teams.approval
├── package-info.java                              # @ApplicationModule(displayName = "Approvals")
├── api/                                           # @NamedInterface("api") — 唯一对外可见包
│   ├── package-info.java
│   ├── ApprovalFacade.java                        # 跨模块门面契约
│   ├── CreateHumanTodoCommand.java                # 创建待办命令
│   ├── DecideTodoCommand.java                     # 多入口唯一决定命令
│   ├── SubmitAcceptanceCommand.java               # 提交验收命令
│   ├── HumanTodoDto.java                          # 真人待办 DTO
│   ├── TodoSummaryDto.java                        # 个人待办汇总 DTO
│   ├── ApprovalDecisionDto.java                   # 审批决定审计 DTO
│   ├── AcceptanceRecordDto.java                   # 人工验收记录 DTO
│   ├── TodoCreatedEvent.java                      # 待办创建事件 (todo.created)
│   ├── TodoDecidedEvent.java                      # 待办决定事件 (todo.decided)
│   └── TodoVoidedEvent.java                       # 待办作废事件 (todo.voided)
├── domain/                                        # 纯 Java 领域层（零 Spring/MyBatis/Kafka 依赖）
│   ├── HumanTodoType.java                         # 5 类待办枚举（兼容 API 别名）
│   ├── HumanTodoStatus.java                       # OPEN / DECIDED / EXPIRED / VOIDED（R30）
│   ├── TodoDecisionValue.java                     # 9 种决定取值及类型匹配/意见必填校验
│   ├── TodoDecidedVia.java                        # WORKBENCH / IM_CARD / PACK / SYSTEM
│   ├── AcceptanceStatus.java                      # PENDING / PASSED / REJECTED / SUPERSEDED
│   └── TodoDomainRules.java                       # 状态流转校验、SHA-256 输入版本哈希、游标编解码
├── application/                                   # 用例编排与事务边界
│   └── ApprovalApplicationService.java            # 实现 ApprovalFacade 与 TD 一期全部用例
├── infrastructure/                                # MyBatis-Plus 持久化层
│   ├── HumanTodoEntity.java                       # 映射 ap_human_todo（继承 BaseEntity + @Version）
│   ├── ApprovalDecisionEntity.java                # 映射 ap_approval_decision（继承 BaseEntity）
│   ├── AcceptanceRecordEntity.java                # 映射 ap_acceptance_record（继承 BaseEntity + @Version）
│   ├── HumanTodoMapper.java                       # @Mapper（含 CAS 唯一决定、终态批量作废、逾期升级 SQL）
│   ├── ApprovalDecisionMapper.java                # @Mapper
│   └── AcceptanceRecordMapper.java                # @Mapper
└── adapter/                                       # REST 入站适配器
    ├── DecideTodoRequest.java
    ├── AnswerTodoRequest.java
    ├── CreateTaskApprovalRequest.java
    ├── SubmitAcceptanceRequest.java
    └── TodoController.java                        # @ConditionalOnTeamsRole(TeamsRole.API)
```

---

## 3. 数据库表结构（`V12__approval_tables.sql`）

脚本位置：[V12__approval_tables.sql](../../cimiteam-controller/teams-app/src/main/resources/db/migration/V12__approval_tables.sql)。

全部 3 张表均包含完整 6 个公共字段（`id`、`is_delete`、`create_by`、`create_time`、`update_by`、`update_time`），所有逻辑删除索引均带 `WHERE is_delete = 0` 条件。

| 表名 | 关键业务字段 | 索引与约束 |
|---|---|---|
| `ap_human_todo` | `kind`、`title`、`content`（jsonb）、`team_id`、`team_session_id`、`task_id`、`target_type`、`target_id`、`target_version`、`requested_by_member_id`、`activation_id`、`assignee_user_id`、`escalate_to_user_id`、`due_at`、`escalated_at`、`status`、`decision`、`decision_comment`、`decided_by`、`decided_at`、`decided_via`、`void_reason`、`card_message_id`、`read_at`、`version` | `ck_ap_human_todo_status`（`OPEN`/`DECIDED`/`EXPIRED`/`VOIDED`）、`idx_todo_assignee_open`、`idx_ap_human_todo_assignee_status_time`、`idx_ap_human_todo_task`、`idx_ap_human_todo_target`、`idx_ap_human_todo_activation_open`、`idx_ap_human_todo_overdue` |
| `ap_approval_decision` | `todo_id`（FK → `ap_human_todo.id`）、`team_id`、`task_id`、`todo_kind`、`decision`、`comment`、`decided_by`、`decided_via`、`decided_at`、`remember_in_session`、`pattern_hint`、`target_type`、`target_id` | `uk_ap_approval_decision_todo (todo_id) WHERE is_delete = 0`、`idx_ap_approval_decision_task`、`idx_ap_approval_decision_team` |
| `ap_acceptance_record` | `team_id`、`task_id`、`round`、`purpose`、`method`、`artifact_version_id`、`artifact_version_ids`（jsonb）、`input_hash`、`submitted_by_member_id`、`submit_note`、`status`、`reason`、`rework_target`、`decided_by`、`decided_at`、`todo_id`、`version` | `ck_ap_acceptance_status`、`uk_ap_acceptance_record (task_id, input_hash, purpose, round) WHERE is_delete = 0`、`idx_ap_acceptance_record_task_round`、`idx_ap_acceptance_record_todo`、`idx_ap_acceptance_record_artifact_ver` |

---

## 4. 对外契约（`ApprovalFacade` 与领域事件）

### 4.1 `ApprovalFacade`

| 方法 | 说明 |
|---|---|
| `createTodo(CreateHumanTodoCommand)` | 创建真人待办，发送站内提醒并发布 `TodoCreatedEvent` |
| `decideTodo(DecideTodoCommand)` | CAS 多入口唯一决定，落库审计记录，同步回调 `AgentFacade` / `WorkspaceFacade` 并发布 `TodoDecidedEvent` |
| `voidOpenTodosByActivation(activationId, reason)` | Activation 终态同事务批量作废 `OPEN` 待办（默认 `ACTIVATION_ENDED`），回调 `AgentFacade` 并发布 `TodoVoidedEvent` |
| `expireOverdueTodos()` | 扫描超时 `OPEN` 待办标 `EXPIRED` + `escalated_at`，向升级人/团队负责人发紧急站内通知 |
| `submitAcceptance(SubmitAcceptanceCommand)` | 严格绑定产物版本提交验收（支持 `MANUAL` / `SELF` 与旧轮次版本隔离 `SUPERSEDED`） |
| `listMyTodos(userId, status, kind, teamId, overdue, cursor, limit)` | 游标分页查询当前用户待办列表（R29） |
| `findTodoById(todoId)` | 查询单条待办详情 |
| `getMyTodoSummary(userId)` | 统计 `OPEN` 总数、逾期数与按类型分布 |
| `markTodoRead(userId, todoId)` | 标记待办已读（不改变业务状态） |
| `listAcceptanceRecords(taskId)` | 查询任务全部轮次验收历史 |

### 4.2 领域事件

- **`TodoCreatedEvent`**（`todo.created`）：待办创建后发布。
- **`TodoDecidedEvent`**（`todo.decided`）：唯一决定落库后发布，供 `mailbox` / `ControlService` 推送工具权限结果给 Worker 或恢复 Guard 拦截循环。
- **`TodoVoidedEvent`**（`todo.voided`）：待办被作废后发布，携带 `voidReason`（如 `ACTIVATION_ENDED`）。

---

## 5. REST 接口清单（`phase1-api.md §9`）

基础路径：`/api/v1`（仅在 `TeamsRole.API` 角色启用时装配）：

| 方法 | 路径 | 说明 | 功能 |
|---|---|---|---|
| `GET` | `/api/v1/me/todos` | 我的待办列表 `?status=OPEN\|DECIDED\|EXPIRED\|VOIDED&kind=&teamId=&overdue=&cursor=&limit=` | PW-002 / TD-002 |
| `GET` | `/api/v1/me/todos/summary` | 个人待办数量汇总 | PW-001 |
| `GET` | `/api/v1/todos/{id}` | 待办详情 | TD-002 |
| `POST` | `/api/v1/todos/{id}:decide` | 多入口唯一决定（CAS，409 `TODO_4091` / 422 `TODO_4221` / 422 `TODO_4222`） | TD-003 / TD-021 / TD-033 |
| `POST` | `/api/v1/todos/{id}:answer` | 回答 Agent 提问 | TD-004 |
| `POST` | `/api/v1/todos/{id}:read` | 标记待办已读 | TD-008 |
| `POST` | `/api/v1/tasks/{id}/approvals` | 任务下发起人工审批 | TD-020 |
| `POST` | `/api/v1/tasks/{id}/acceptance-records` | 提交绑定产物版本的人工验收 | TD-030 / TD-033 |
| `GET` | `/api/v1/tasks/{id}/acceptance-records` | 查询任务全部轮次验收记录 | TD-037 |

---

## 6. 单元测试与架构校验

| 测试类 | 覆盖范围 |
|---|---|
| `TodoDomainRulesTest` | 待办类型与 API 别名解析、`VOIDED`/`EXPIRED` 抛 `TODO_4221`、`DECIDED` 抛 `TODO_4091`、决定与类型匹配校验（`TODO_4222`）、`REJECT` 原因必填、输入版本哈希顺序无关性与空列表拦截（`TASK_4224`）、游标编解码与逾期判断 |
| `ApprovalApplicationServiceTest` | 创建待办并通知与发布事件、多入口并发决定 CAS 冲突返回 `TODO_4091`、已作废待办决定返回 `TODO_4221`、权限待办同步回调 `AgentFacade.recordHumanDecision` 与发布 `TodoDecidedEvent`、Activation 终态批量作废（`ACTIVATION_ENDED`）与 `TodoVoidedEvent`、绑定 `artifactVersionId` 提交验收与驳回返工回调 `WorkspaceFacade.markArtifactVersionAcceptance`、逾期扫描升级通知团队负责人、待办汇总统计 |
| `TodoControllerTest` | MockMvc 验证 `phase1-api.md §9` 全部 9 个 REST 端点路由、查询参数透传、统一 `ApiResponse` 封装及 `TODO_4221` 422 错误映射 |
| `ArchitectureTest` / `ModularityTest` | 验证 `com.cimi.teams.approval.domain` 零 Spring/MyBatis/Kafka 依赖及 Spring Modulith 模块边界合规 |

## 二期独立验证

POST `/api/v1/tasks/{id}/acceptance-records` 时传 purpose 为 VERIFICATION、method 为 MANUAL，并提供验收人和输入版本集合。轮次默认 1，独立复核需显式指定新轮次。相同任务、输入哈希、目的和轮次重复提交复用已有记录与待办。数据库事务锁按任务串行处理并发提交。

新版验证不会作废旧版验证。迟到的验证决定写回原记录，不修改正式交付的产物状态。普通交付仍按相同验收目的替代未决旧轮次。新建独立验证时同步通知验收订阅者，重复提交复用原记录。人工 @ 在任务会话中通过 contextRefs.verificationId 指向该记录，具体入队规则见 [Mailbox](mailbox.md#独立验证派发v27)。
