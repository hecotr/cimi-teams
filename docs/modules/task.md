# 任务中心模块文档（`task`）

> 本文档说明 `teams-app` 中 `com.cimi.teams.task`（任务树、原子 CAS 认领、DAG 依赖校验与自动解锁、8 状态任务状态机、消息转任务幂等及 R12/R14/R27 领域事件）业务模块的职责边界、六边形分层架构、Flyway V11 表结构、状态机与 DAG 规则、对外 `TaskFacade` 与事件契约、REST 接口及单元测试覆盖情况。
> 架构与接口权威来源：[一期数据库表结构](../architecture/java/phase1-db-schema.md)（§0.2、§11.1 ~ §11.3）、[一期对外接口文档](../architecture/java/phase1-api.md)（§7 `POST /messages:toTask`、§8.1 ~ §8.4、§20）与 [功能清单](../architecture/java/backend-java-features.md)（TK-001 ~ 046、IM-035、TW-021、TW-031）。

---

## 1. 功能总览

| 编号 | 功能 | 核心业务规则 |
|---|---|---|
| TK-001 | 创建根任务（主任务） | 校验团队处于 `ACTIVE` 状态；同事务经 `ImFacade` 自动创建 `TASK_THREAD` 任务会话、经 `WorkspaceFacade` 自动创建 `Task Workspace`；支持 `autoStart=true` 直接进入 `IN_PROGRESS`；发布 `TaskCreatedEvent`（若指定执行者同步发布 `TaskAssignedEvent`） |
| TK-002 / IM-035 / R12 | 选定消息转任务（幂等） | `POST /api/v1/messages:toTask` **必须**携带 `Idempotency-Key`（≤ 128 字符，缺失或超长返回 400 `COMMON_4000`）；经 `IdempotencyService` 幂等防重；逐条写入 `SOURCE` 关联，在原会话发送 `TASK_CARD` 卡片消息并写入 `CARD` 关联 |
| TK-003 | 创建子任务 | 挂载至父任务与同一 `root_id` 任务图（`depth = parent.depth + 1`），复用根任务的 `conversation_id` 与 `workspace_id`；支持创建时声明 `dependsOn`，若有未完成前置依赖则自动置为 `BLOCKED` |
| TK-004 ~ 007 / 010 | 任务筛选、详情、任务图、编辑、删除与变更日志 | 多条件筛选（`teamId`/`rootOnly`/`status`/`assigneeMemberId`/`priority`/`archived`/`keyword`/`sort`）；`GET /tasks/{id}/graph` 返回整棵根任务图的节点与依赖边；编辑支持乐观锁 `expectedVersion` 校验；删除仅允许未开始（`BACKLOG`/`READY`）且无下游依赖的子任务；全量操作写入 `tk_task_activity` 字段级变更历史 |
| TK-011 / R14 | 归档终态根任务 | 仅允许终态（`COMPLETED`/`CANCELLED`）根任务归档；归档后只读不可修改，向任务会话推送 `TASK_ARCHIVED` 系统消息并发布 `TaskArchivedEvent`（通知 IM 归档会话并广播 `CONV_UPDATED{fields:["status"]}`） |
| TK-020 ~ 022 / 025 / 026 | 分配、原子 CAS 认领、放弃认领、变更负责人/验收人 | 分配发布 `TaskAssignedEvent`（执行者为 Agent 时供下游写入 Mailbox）；认领采用原子 CAS SQL（`WHERE id=? AND assignee_member_id IS NULL AND status IN ('BACKLOG','READY')`）防并发抢占，冲突抛 409 `TASK_4091`；支持当前执行者放弃认领回退至 `READY` |
| TK-030 / 031 / 033 | DAG 依赖管理与自动解锁 | 添加依赖前在纯领域层执行 BFS 检环，成环或自环抛 422 `TASK_4221` 并返回 `details.cycle`；上游未完成时自动将未启动下游置为 `BLOCKED`；前置任务完成或删除依赖后，若某 `BLOCKED` 下游的全部前置均已 `COMPLETED`，自动解锁为 `READY` 并发布 `TaskStatusChangedEvent` |
| TK-040 ~ 046 / R27 | 任务状态机与围栏控制 | 复用 `platform-statemachine` 驱动状态流转；启动前校验前置依赖均已完成（否则抛 422 `TASK_4222`）；`MANUAL` 验收提交必须绑定产物版本（否则抛 422 `TASK_4224`），`SELF` 模式直接完成并触发下游解锁；暂停/恢复/取消（级联取消未完成子任务）发布 `TaskPausedEvent`/`TaskResumedEvent`/`TaskCancelledEvent`，并提供 `isTaskPausedOrCancelled` 供 `mailbox`/`guard` 执行 R27 `No-New-Hops` 围栏校验 |
| TW-031 / R12 | 来源消息查询 | 返回任务关联的来源消息列表；原消息撤回后仍保留关联关系，返回 `status=RECALLED` 且清空正文 |

---

## 2. 六边形包结构

```text
com.cimi.teams.task
├── package-info.java                              # @ApplicationModule(displayName = "Tasks")
├── api/                                           # @NamedInterface("api") — 唯一对外可见包
│   ├── package-info.java
│   ├── TaskFacade.java                            # 跨模块门面契约
│   ├── CreateTaskCommand.java                     # 创建根任务命令
│   ├── CreateSubtaskCommand.java                  # 创建子任务命令
│   ├── CreateTaskFromMessageCommand.java          # 消息转任务命令
│   ├── UpdateTaskCommand.java                     # 编辑任务命令
│   ├── SubmitTaskCommand.java                     # 提交成果命令
│   ├── TaskListQuery.java                         # 列表筛选查询条件
│   ├── TaskDto.java                               # 任务详情 DTO
│   ├── TaskDependencyDto.java                     # 依赖边 DTO
│   ├── TaskGraphDto.java                          # 任务图 DTO（rootTaskId + tasks + dependencies）
│   ├── TaskActivityDto.java                       # 字段级变更日志 DTO
│   ├── SourceMessageDto.java                      # 来源消息 DTO（含 RECALLED 状态）
│   ├── AllowedActionsDto.java                     # 当前状态允许动作 DTO
│   ├── TaskSubmitResultDto.java                   # 成果提交结果 DTO
│   ├── TaskCreatedEvent.java                      # 任务创建事件
│   ├── TaskAssignedEvent.java                     # 任务分配事件
│   ├── TaskStatusChangedEvent.java                # 任务状态变更事件
│   ├── TaskPausedEvent.java                       # 任务暂停事件（R27）
│   ├── TaskResumedEvent.java                      # 任务恢复事件（R27）
│   ├── TaskCancelledEvent.java                    # 任务取消事件（R27，含级联子任务 ID）
│   └── TaskArchivedEvent.java                     # 任务归档事件（R14）
├── domain/                                        # 纯 Java 领域层（零 Spring/MyBatis/Kafka 依赖）
│   ├── TaskStatus.java                            # 8 状态枚举（BACKLOG ~ ARCHIVED）
│   ├── TaskCommand.java                           # 状态机命令枚举
│   ├── TaskPriority.java                          # 优先级枚举与排序权重（URGENT/HIGH/MEDIUM/LOW）
│   ├── AcceptanceMode.java                        # 验收模式枚举（SELF / MANUAL）
│   ├── TaskTransitionContext.java                 # 状态机守卫上下文
│   ├── TaskStateMachineFactory.java               # 任务状态机单例工厂（复用 platform-statemachine）
│   ├── TaskDependencyDagValidator.java            # DAG BFS 环检测（TASK_4221）与下游自动解锁计算
│   └── TaskDomainRules.java                       # 标题/版本/删除/归档纯领域规则校验
├── application/                                   # 用例编排与事务边界
│   └── TaskApplicationService.java                # 实现 TaskFacade 与 TK 一期全部用例
├── infrastructure/                                # MyBatis-Plus 持久化层
│   ├── TaskEntity.java                            # 映射 tk_task（继承 BaseEntity + @Version）
│   ├── TaskDependencyEntity.java                  # 映射 tk_task_dependency（继承 BaseEntity）
│   ├── TaskActivityEntity.java                    # 映射 tk_task_activity（继承 BaseEntity）
│   ├── TaskMapper.java                            # @Mapper（含 casClaimTask 原子 CAS SQL）
│   ├── TaskDependencyMapper.java                  # @Mapper
│   └── TaskActivityMapper.java                    # @Mapper
└── adapter/                                       # REST 入站适配器
    ├── CreateTaskRequest.java
    ├── CreateSubtaskRequest.java
    ├── UpdateTaskRequest.java
    ├── AssignTaskRequest.java
    ├── ChangeOwnerRequest.java
    ├── ChangeAcceptorRequest.java
    ├── AddDependencyRequest.java
    ├── SubmitTaskRequest.java
    ├── VersionOnlyRequest.java
    ├── ReasonVersionRequest.java
    ├── MessageToTaskRequest.java
    └── TaskController.java                        # @ConditionalOnTeamsRole(TeamsRole.API)
```

---

## 3. 数据库表结构（`V11__task_tables.sql`）

脚本位置：[V11__task_tables.sql](../../cimiteam-controller/teams-app/src/main/resources/db/migration/V11__task_tables.sql)。

全部 3 张表均包含 6 个公共字段（`id`、`is_delete`、`create_by`、`create_time`、`update_by`、`update_time`），所有局部索引均附带 `WHERE is_delete = 0`。脚本前置启用 `pg_trgm` 扩展以支持标题模糊检索。

| 表名 | 关键业务字段 | 约束与索引 |
|---|---|---|
| `tk_task` | `team_id`、`team_session_id`、`root_id`、`parent_id`、`depth`、`title`、`description`、`completion_criteria`、`status`、`status_before_pause`、`paused`、`paused_at`、`paused_reason`、`blocked_reason`、`cancel_reason`、`priority`、`creator_member_id`、`business_owner_member_id`、`assignee_member_id`、`acceptor_member_id`、`acceptance_mode`、`due_at`、`started_at`、`completed_at`、`current_round`、`conversation_id`、`workspace_id`、`source_conversation_id`、`source_message_ids`（jsonb）、`archived`、`archived_at`、`version` | `ck_tk_task_root`（根任务 `parent_id IS NULL AND depth=0 AND root_id=id`，子任务 `parent_id IS NOT NULL AND depth>0`）；`idx_tk_task_team_status`、`idx_tk_task_root`、`idx_tk_task_parent`、`idx_tk_task_assignee_status`、`idx_tk_task_acceptor_status`、`idx_tk_task_owner_status`、`idx_tk_task_title_trgm`（GIN trigram） |
| `tk_task_dependency` | `root_id`、`upstream_task_id`（FK → `tk_task.id`）、`downstream_task_id`（FK → `tk_task.id`） | `ck_tk_dep_not_self (upstream_task_id <> downstream_task_id)`；`uk_tk_dep (upstream_task_id, downstream_task_id) WHERE is_delete = 0`；`idx_tk_dep_root`、`idx_tk_dep_downstream` |
| `tk_task_activity` | `task_id`（FK → `tk_task.id`）、`root_id`、`operation`、`changes`（jsonb，默认 `'[]'`）、`actor_id`、`actor_type`、`source`、`activation_id` | `idx_tk_activity_task_time (task_id, create_time DESC)`、`idx_tk_activity_root_time (root_id, create_time DESC)` |

---

## 4. 状态机与 DAG 依赖规则

### 4.1 任务状态机（`TaskStateMachineFactory`）

复用 `platform-statemachine`，共 8 个状态：`BACKLOG`、`READY`、`IN_PROGRESS`、`IN_REVIEW`、`BLOCKED`、`PAUSED`、`COMPLETED`、`CANCELLED`、`ARCHIVED`（其中 `COMPLETED`/`CANCELLED`/`ARCHIVED` 为终态，非法转换统一抛 422 `TASK_4220`）：

| 当前状态 | 允许命令 | 目标状态 | 守卫 / 附加语义 |
|---|---|---|---|
| `BACKLOG` | `MARK_READY` / `START` / `BLOCK` / `PAUSE` / `CANCEL` | `READY` / `IN_PROGRESS` / `BLOCKED` / `PAUSED` / `CANCELLED` | `START` 要求全部前置依赖均已完成（否则抛 `TASK_4222`） |
| `READY` | `START` / `BLOCK` / `PAUSE` / `CANCEL` | `IN_PROGRESS` / `BLOCKED` / `PAUSED` / `CANCELLED` | `START` 校验前置依赖完成；认领 CAS 成功后直入 `IN_PROGRESS` |
| `IN_PROGRESS` | `SUBMIT` / `COMPLETE` / `BLOCK` / `PAUSE` / `CANCEL` | `IN_REVIEW` / `COMPLETED` / `BLOCKED` / `PAUSED` / `CANCELLED` | `MANUAL` 验收走 `SUBMIT`（必须绑定产物版本，否则抛 `TASK_4224`）；`SELF` 验收走 `COMPLETE` 并自动解锁下游 |
| `IN_REVIEW` | `COMPLETE` / `REWORK` / `BLOCK` / `PAUSE` / `CANCEL` | `COMPLETED` / `IN_PROGRESS` / `BLOCKED` / `PAUSED` / `CANCELLED` | `REWORK` 自动递增 `current_round`；`COMPLETE` 触发下游解锁 |
| `BLOCKED` | `UNBLOCK` / `PAUSE` / `CANCEL` | `READY` / `PAUSED` / `CANCELLED` | `UNBLOCK` 清空 `blocked_reason` |
| `PAUSED` | `RESUME` / `CANCEL` | `READY` / `IN_PROGRESS` / `BLOCKED` / `CANCELLED` | `RESUME` 重检前置依赖：未完成进 `BLOCKED`，原状态为 `IN_PROGRESS` 则恢复 `IN_PROGRESS`，否则进 `READY` |
| `COMPLETED` / `CANCELLED` | `ARCHIVE` | `ARCHIVED` | 仅限根任务归档，归档后只读不可变更 |

### 4.2 DAG 依赖与自动解锁规则（`TaskDependencyDagValidator`）

1. **同图限制**：仅允许同一 `root_id` 任务图内的任务建立依赖，跨图抛 `COMMON_4221`。
2. **自环与环检测（TK-030）**：新增边 `upstream -> downstream` 时，从 `downstream` 出发沿已有邻接表执行 BFS，若可达 `upstream` 则抛出 422 `TASK_4221` 并在 `details.cycle` 返回完整环路节点列表；已存在的相同依赖边幂等返回。
3. **自动阻塞**：新增依赖时若上游非 `COMPLETED` 且下游处于 `BACKLOG`/`READY`，自动将下游置为 `BLOCKED`。
4. **自动解锁（TK-033）**：当任意上游进入 `COMPLETED` 或删除依赖边后，扫描直接下游中处于 `BLOCKED` 且**所有**前置上游均已 `COMPLETED` 的任务，自动置为 `READY`、清空 `blocked_reason`、记系统活动日志并发布 `TaskStatusChangedEvent`。

---

## 5. 对外契约（`TaskFacade` 与领域事件）

### 5.1 `TaskFacade`

| 方法 | 说明 |
|---|---|
| `createTask(CreateTaskCommand)` | 创建根任务（联动 `ImFacade` 创建 `TASK_THREAD`、`WorkspaceFacade` 创建 `Task Workspace`） |
| `createSubtask(parentTaskId, CreateSubtaskCommand)` | 创建子任务并校验初始 `dependsOn` 无环 |
| `findTaskById(taskId)` | 查询单条任务详情 |
| `listTasksByTeam(teamId)` | 列出团队下全部未归档任务 |
| `assignTask(taskId, assigneeMemberId, expectedVersion, operatorId)` | 分配执行者并发布 `TaskAssignedEvent` |
| `claimTask(taskId, claimantMemberId, expectedVersion)` | 原子 CAS 认领（冲突抛 409 `TASK_4091`） |
| `transitionStatus(taskId, command, reason, expectedVersion, operatorId)` | 统一驱动任务状态机流转 |
| `pauseTask(taskId, reason, expectedVersion, operatorId)` | 暂停任务并发布 `TaskPausedEvent`（R27） |
| `resumeTask(taskId, expectedVersion, operatorId)` | 恢复任务、重检依赖并发布 `TaskResumedEvent`（R27） |
| `cancelTask(taskId, reason, expectedVersion, operatorId)` | 取消任务、级联取消未完成子任务并发布 `TaskCancelledEvent`（R27） |
| `isTaskPausedOrCancelled(taskId)` | R27 围栏查询：自身或所属根任务处于 `PAUSED`/`CANCELLED`（或不存在）返回 `true` |
| `addDependency(downstreamTaskId, upstreamTaskId, operatorId)` | 添加 DAG 依赖边（成环抛 422 `TASK_4221`） |
| `createTaskFromMessage(command, idempotencyKey, principalId)` | R12 幂等消息转任务，写 `SOURCE`/`CARD` 关联并发送任务卡片 |

### 5.2 领域事件

- **`TaskCreatedEvent`**：根任务或子任务创建后发布，携带 `taskId`/`rootId`/`parentId`/`conversationId`/`workspaceId`。
- **`TaskAssignedEvent`**：分配或认领后发布，携带 `assigneeMemberId` 与 `assigneeType`（`HUMAN`/`AGENT`），供 `mailbox` 在执行者为 Agent 时投递任务待办。
- **`TaskStatusChangedEvent`**：所有状态变更（含自动解锁、取消、归档）后发布，供下游审计、通知与看板刷新。
- **`TaskPausedEvent`**：任务暂停后发布，供 `mailbox`/`guard`/`ControlService` 取消 `chain_depth > 0` 的 READY 待办与运行中 Turn（R27）。
- **`TaskResumedEvent`**：任务恢复后发布，解除暂停期间的链式唤醒拦截（R27）。
- **`TaskCancelledEvent`**：任务取消后发布，携带 `cancelledSubtaskIds` 级联子任务清单，供下游清理待办与取消 Turn（R27）。
- **`TaskArchivedEvent`**：终态根任务归档后发布，供 `im`/`workspace` 归档任务会话与 Workspace 并广播 `CONV_UPDATED{fields:["status"]}`（R14）。

---

## 6. REST 接口契约与示例

基础路径：`/api/v1`（`TaskController` 标注 `@ConditionalOnTeamsRole(TeamsRole.API)`，统一返回 `ApiResponse<T>`）。

### 6.1 接口清单

| 分类 | 方法 | 路径 | 说明 | 功能 |
|---|---|---|---|---|
| 基础操作 | `POST` | `/api/v1/tasks` | 新建根任务 | TK-001 |
| 基础操作 | `POST` | `/api/v1/tasks/{id}/subtasks` | 新建子任务 | TK-003 |
| 基础操作 | `GET` | `/api/v1/tasks` | 筛选与排序任务列表 `?teamId=&rootOnly=&status=&assigneeMemberId=&priority=&archived=&keyword=&sort=` | TK-006 |
| 基础操作 | `GET` | `/api/v1/tasks/{id}` | 查询任务详情 | TK-007 |
| 基础操作 | `GET` | `/api/v1/tasks/{id}/graph` | 查询根任务图（节点 + 依赖边） | TW-021 |
| 基础操作 | `PATCH` | `/api/v1/tasks/{id}` | 编辑基本信息（乐观锁） | TK-004 |
| 基础操作 | `DELETE` | `/api/v1/tasks/{id}` | 删除未开始且无下游依赖的子任务 | TK-005 |
| 基础操作 | `POST` | `/api/v1/tasks/{id}:archive` | 归档终态根任务（R14） | TK-011 |
| 基础操作 | `GET` | `/api/v1/tasks/{id}/change-logs` | 查询字段级变更历史 | TK-010 |
| 基础操作 | `GET` | `/api/v1/tasks/{id}/source-messages` | 查询来源消息（撤回返回 `RECALLED`，R12） | TW-031 |
| 分配认领 | `POST` | `/api/v1/tasks/{id}:assign` | 分配执行者 | TK-020 |
| 分配认领 | `POST` | `/api/v1/tasks/{id}:claim` | 原子 CAS 认领（冲突 409 `TASK_4091`） | TK-021 |
| 分配认领 | `POST` | `/api/v1/tasks/{id}:unclaim` | 放弃认领 | TK-022 |
| 分配认领 | `POST` | `/api/v1/tasks/{id}:changeOwner` | 变更业务负责人 | TK-025 |
| 分配认领 | `POST` | `/api/v1/tasks/{id}:changeAcceptor` | 变更验收人 | TK-026 |
| 依赖管理 | `POST` | `/api/v1/tasks/{id}/dependencies` | 添加前置依赖（成环 422 `TASK_4221`） | TK-030 |
| 依赖管理 | `DELETE` | `/api/v1/tasks/{id}/dependencies/{dependencyId}` | 删除依赖并重评自动解锁 | TK-031 |
| 状态流转 | `POST` | `/api/v1/tasks/{id}:start` | 启动任务（前置未完 422 `TASK_4222`） | TK-040 |
| 状态流转 | `POST` | `/api/v1/tasks/{id}:block` | 标记阻塞 | TK-041 |
| 状态流转 | `POST` | `/api/v1/tasks/{id}:unblock` | 解除阻塞 | TK-041 |
| 状态流转 | `POST` | `/api/v1/tasks/{id}:submit` | 提交成果（`MANUAL` 缺产物 422 `TASK_4224`） | TK-043 |
| 状态流转 | `POST` | `/api/v1/tasks/{id}:pause` | 暂停任务（R27） | TK-044 |
| 状态流转 | `POST` | `/api/v1/tasks/{id}:resume` | 恢复任务并重检依赖（R27） | TK-044 |
| 状态流转 | `POST` | `/api/v1/tasks/{id}:cancel` | 取消任务并级联取消子任务（R27） | TK-045 |
| 状态流转 | `POST` | `/api/v1/tasks/{id}:fail` | 标记失败 | TK-046 |
| 状态流转 | `GET` | `/api/v1/tasks/{id}/allowed-actions` | 查询当前状态允许执行的动作 | — |
| 消息转任务 | `POST` | `/api/v1/messages:toTask` | 选定消息转任务（**必须**带 `Idempotency-Key` Header，R12） | IM-035 / TK-002 |

### 6.2 关键请求示例

```http
POST /api/v1/messages:toTask
Content-Type: application/json
Idempotency-Key: msg-to-task-20261212-001

{
  "conversationId": "conv-001",
  "messageIds": ["msg-101", "msg-102"],
  "fileIds": ["file-201"],
  "task": {
    "teamId": "team-001",
    "title": "接口改为分页",
    "description": "将任务列表接口升级为游标分页",
    "assigneeMemberId": "mem-agent-01",
    "acceptanceMode": "MANUAL",
    "priority": "HIGH",
    "autoStart": false
  }
}
```

```http
POST /api/v1/tasks/{id}:submit
Content-Type: application/json

{
  "artifactVersionIds": ["ver-001"],
  "note": "已完成接口改造与单测",
  "expectedVersion": 2
}
```

---

## 7. 单元测试与架构校验

| 测试类 | 覆盖范围 |
|---|---|
| `TaskDomainRulesTest` | 标题合法性、乐观锁版本冲突（`COMMON_4090`）、删除前置约束与终态根任务归档校验 |
| `TaskStateMachineFactoryTest` | 8 状态合法流转、非法状态跳转拦截（`TASK_4220`）、`START` 前置依赖守卫与允许动作集合 |
| `TaskDependencyDagValidatorTest` | 自环/多跳环检测（`TASK_4221` 与 `details.cycle`）、无环放行与多前置汇聚自动解锁计算（TK-033） |
| `TaskApplicationServiceTest` | 根任务创建联动 IM/Workspace、子任务依赖阻塞、原子 CAS 认领成功与 409 `TASK_4091` 冲突、成环拦截 `TASK_4221`、上游完成自动解锁下游、暂停/恢复/取消级联与 R27 围栏检查、归档系统消息与事件、消息转任务 R12 幂等与 `SOURCE`/`CARD` 关联、来源消息撤回降级 `RECALLED` |
| `TaskControllerTest` | MockMvc 覆盖全部 27 个 REST 端点、参数校验（400）、`Idempotency-Key` 缺失/超长拦截（R12）、404/409 `TASK_4091`/422 `TASK_4221` & `TASK_4222` 错误映射 |
| `ArchitectureTest` / `ModularityTest` | 验证 `com.cimi.teams.task.domain` 零 Spring/MyBatis/Kafka 依赖及 Spring Modulith 模块边界合规 |

## 二期阶段门禁（V18）

- 团队成员调用 `GET /api/v1/tasks/{taskId}/stage` 获取 versionId、stage 与 progress（position、revision、approved，位置从 0 开始）。
- 团队 Owner 调用 `POST /api/v1/tasks/{taskId}/stage/{action}?revision=0`，使用读取到的 revision。APPROVE 批准当前阶段，ADVANCE 前进一阶段，ROLLBACK 回退一阶段。每次成功返回更新后的进度，跨阶段清除批准。
- allChildrenCompleted 要求所有未删除的直接子任务已完成。没有子任务时满足此条件。任务只能在末阶段且满足门禁时完成。未启用阶段的任务沿用一期行为。
- 并发修改、门禁不通过、越界、暂停或终态任务上的修改均返回业务冲突。重新读取进度后再决定操作。

## V24 交接、人工接管与回交

团队所有者或当前人类执行者 POST `/api/v1/tasks/{taskId}/handoffs`。请求字段为 version、targetMemberId、summary、progress、artifactVersions。接管时指定人类接收人，回交时指定 Agent。仅接受同一根任务下的产物版本。GET 同路径按任务版本返回交接记录。

改派后取消原成员在本任务上未领取的消息，对仍在执行的 Activation 发出取消控制。重新分配给 Agent 时沿用 TASK_ASSIGNED 唤醒。ContextService 的 TaskContextSnapshot 增加字段 11 至 13，分别传递 handoff_summary、handoff_progress、handoff_artifact_version_ids。只有当前接收者可获得最近一次交接摘要。外部 Worker 需更新契约并消费新字段。

## 阶段退出 Hook 的失败处理

推进阶段和完成末阶段时，服务端使用当前批准状态和未完成子任务数求值。配置项 `teams.stage-hook.timeout-ms` 必须为正整数，默认 1000 毫秒，限制单次 CEL 求值的等待时间。最多同时求值 8 次，不排队。超时请求尝试中断计算，不能保证表达式立即停止。拒绝、超时、执行异常分别记录 BLOCKED、TIMEOUT、ERROR，保留耗时和操作者。失败不推进阶段，可以重试原操作。

团队所有者可调用 `POST /api/v1/tasks/{taskId}/stage/skip-hook?revision=0`，JSON 请求体示例为 `{"reason":"已人工复核测试报告"}`。revision 必须取自当前进度，原因不能为空且最多 256 字符。仅当前任务、流程版本、阶段和修订有失败记录时可跳过。

成功后返回新修订，写入 SKIPPED 和 stage.skip_hook 审计。调用方需用新修订再次推进，或重新尝试完成任务。跳过只豁免该修订的退出表达式，审批和子任务条件仍生效。批准、前进或回退改变修订后，旧授权失效。

## V28 任务自治检查

创建、拆分、分配、认领及依赖增删统一按[协作定义的自治策略](definition.md#v28-草稿预览和任务策略)校验。无权限返回 COMMON_4030。通过消息建任务、MCP 拆分认领和交接改派也会经过任务应用服务。创建时写入 workflow_version_id，普通更新不改变该字段。

参见[二期接口、升级与验收记录](phase2-acceptance.md)。
