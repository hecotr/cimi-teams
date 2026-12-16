# Cimi Teams Java 侧第一期模块文档总索引

> 本文档汇总第一期 `cimiteam-controller`（14 个 Maven 模块、平台基础能力层、22 个业务模块门面与 V1–V17 Flyway 迁移脚本）的全部模块技术文档、对外接口入口及端到端冒烟验收说明。
> 架构与排期权威基准：[Java 后端技术架构](../architecture/java/backend-java-imple.md) · [一期数据库表结构](../architecture/java/phase1-db-schema.md) · [一期对外接口文档](../architecture/java/phase1-api.md) · [Java 侧分期排期计划](../architecture/java/java-delivery-plan.md)

---

## 1. Maven 工程模块总览（14 个模块）

| # | Maven 模块 | 所属分层 | 职责说明 |
|---|---|---|---|
| 1 | `cimiteam-controller` | 父 POM | 依赖版本统一管理（Spring Boot 4.2、Java 17、Spring Modulith 2.2、Spring AI 2.1、MyBatis-Plus 3.5）、Spotless / Failsafe / ArchUnit 构建规范 |
| 2 | `teams-contracts` | 契约层 | Worker gRPC Proto 契约（`ActivationService`、`ContextService`、`ControlService`、`ExecutionContextService`、`MailboxService`、`PermissionService`、`ReconcileService`）及编译期代码生成 |
| 3 | `teams-platform` | 平台父 POM | 聚合 9 个平台基础子模块 |
| 4 | `platform-core` | 平台基础 | 分布式 ID（`IdGenerator`）、统一错误码（`CommonErrorCode` / `TeamsErrorCode`）、`BizException`、请求上下文（`RequestContext`）、统一响应与游标分页 |
| 5 | `platform-web` | 平台基础 | 全局异常处理、幂等拦截器（`Idempotency-Key`）、请求追踪与 Web 基础治理 |
| 6 | `platform-data` | 平台基础 | MyBatis-Plus 乐观锁、逻辑删除、审计字段填充、项目级数据隔离支撑 |
| 7 | `platform-messaging` | 平台基础 | Spring Modulith JDBC Outbox、Kafka 生产/消费封装、Inbox 幂等去重与死信兜底 |
| 8 | `platform-security` | 平台基础 | OAuth2 Resource Server / JWT 鉴权、WS 票据与 MCP 令牌安全抽象 |
| 9 | `platform-statemachine` | 平台基础 | 轻量声明式状态机引擎（供 Task 8 状态机等复用） |
| 10 | `platform-scheduler` | 平台基础 | `db-scheduler` 持久化定时任务与 ShedLock 分布式定时任务锁（含 `mailbox-wake-scan`） |
| 11 | `platform-expression` | 平台基础 | CEL 表达式求值引擎（路由/策略/门禁规则扩展） |
| 12 | `platform-observability` | 平台基础 | Micrometer 指标、Actuator 健康探针、结构化 JSON 日志与链路追踪字段 |
| 13 | `teams-app` | 业务应用 | 全部第一期 Spring Modulith 业务模块、REST / WS / gRPC / MCP 适配器、Flyway V1–V17 迁移与单测/架构边界测试 |
| 14 | `teams-it` | 集成测试 | 基于 Testcontainers（PostgreSQL 16 + Redis 7 + Kafka 3.9 KRaft）的启动校验与第一期端到端冒烟测试 |

---

## 2. 模块文档目录与 Flyway（V1–V17）对照表

### 2.1 平台基础层文档

| 文档 | 覆盖模块 | Flyway 迁移 | 关键能力 / 入口 |
|---|---|---|---|
| [platform-core.md](platform-core.md) | `platform-core`、`platform-statemachine`、`platform-expression` | — | `IdGenerator`、`BizException`、`CommonErrorCode`、`TeamsErrorCode`（含 `COMMON_4092`、`MB_4291`、`TODO_4221`）、状态机框架、CEL 求值 |
| [platform-messaging.md](platform-messaging.md) | `platform-messaging` | `V1__platform_framework_tables.sql` | `event_publication` Outbox、Kafka 生产与消费、Inbox 去重 |
| [platform-scheduler-observability.md](platform-scheduler-observability.md) | `platform-scheduler`、`platform-observability` | `V1__platform_framework_tables.sql` | `scheduled_tasks`、`shedlock`、Actuator 探针、Prometheus 指标 |
| [platform-web-data-security.md](platform-web-data-security.md) | `platform-web`、`platform-data`、`platform-security` | `V2__platform_capability_tables.sql` | 全局异常响应、幂等表、乐观锁、OAuth2 JWT 资源服务器 |

### 2.2 业务模块文档（`teams-app`）

| # | 文档 | Java 包 / 业务域 | Flyway 迁移 | 关键 Facade / 接口入口 |
|---|---|---|---|---|
| 1 | [iam.md](iam.md) | `com.cimi.teams.iam`（账号、SSO 同步、一次性 WS 票据、停用联动） | `V3__iam_tables.sql` | `IamFacade`（`syncUserFromSso`、`verifyAndConsumeWsTicket`、`requireActiveUser`）；`AuthController`、`UserController` |
| 2 | [project.md](project.md) | `com.cimi.teams.project`（Teams 内建项目与项目成员权限） | `V4__project_tables.sql` | `ProjectFacade`（`requireActiveProject`、`isProjectMember`、`hasProjectAdminRole`）；`ProjectController` |
| 3 | [org.md](org.md) | `com.cimi.teams.org`（团队生命周期、成员/角色、Leader、不可变版本快照） | `V5__org_tables.sql` | `OrgFacade`（`requireActiveTeam`、`listActiveMembers`、`findLeaderMember`、`isTeamMember`）；`TeamController` |
| 4 | [definition.md](definition.md) | `com.cimi.teams.definition`（一期内置默认协作定义与 Guard 参数） | `V6__definition_tables.sql` | `DefinitionFacade`（`getEffectiveDefinitionForTeam`、`getBuiltinDefaultDefinition`、`getEffectiveGuardPolicy`） |
| 5 | [agent.md](agent.md) | `com.cimi.teams.agent`（Agent 白名单、`OPENCODE_ACP` 提供方、工具权限策略求值与会话记住规则） | `V7__agent_tables.sql` | `AgentFacade`（`findActiveProfile`、`evaluateToolPermission`、`recordHumanDecision`、`voidOpenDecisionsByActivation`）；`AgentProfileController` |
| 6 | [im.md](im.md) | `com.cimi.teams.im`（群组与任务会话、消息幂等去重、撤回墓碑 R4、未读 99 规则、ASIDE 过滤 R10、流式草稿 R5/R6、WS KICK） | `V8__im_tables.sql` | `ImFacade`（`createTeamChannel`、`createTaskThread`、`sendMessage`、`recallMessage`、`readMessagesAfterSeq`、`publishStreamFrame`、`kickUserConnections`）；IM REST / WS Gateway |
| 7 | [workspace.md](workspace.md) | `com.cimi.teams.workspace`（Team/Task Workspace、文件元数据、文件锁、产物发布与版本化验收状态） | `V9__workspace_tables.sql` | `WorkspaceFacade`（`ensureTeamWorkspace`、`ensureTaskWorkspace`、`registerFile`、`acquireFileLock`、`publishArtifactVersion`、`markArtifactVersionAcceptance`） |
| 8 | [notification.md](notification.md) | `com.cimi.teams.notification`（站内通知、未读汇总与实时提醒） | `V10__notification_tables.sql` | `NotificationFacade`；`NotificationController` |
| 9 | [task.md](task.md) | `com.cimi.teams.task`（任务树、消息转任务 R12、DAG 无环依赖 `TASK_4221`、CAS 并发认领 `TASK_4091`、暂停/取消围栏 R27） | `V11__task_tables.sql` | `TaskFacade`（`createTask`、`createTaskFromMessage`、`createSubtask`、`addDependency`、`claimTask`、`pauseTask`、`isTaskPausedOrCancelled`）；`TaskController` |
| 10 | [approval.md](approval.md) | `com.cimi.teams.approval`（统一真人待办、多入口 CAS 唯一决定 `TODO_4091`、逾期升级、权限审批回调、版本化人工验收） | `V12__approval_tables.sql` | `ApprovalFacade`（`createTodo`、`decideTodo`、`voidOpenTodosByActivation`、`expireOverdueTodos`、`submitAcceptance`、`listAcceptanceRecords`） |
| 11 | [session.md](session.md) | `com.cimi.teams.session`（Team/Member Session、Provider Session 绑定、`consumed_seq` 单调推进 R19、MCP 短期凭证与换主吊销 R24） | `V13__session_tables.sql` | `SessionFacade`（`ensureTeamSession`、`ensureMemberSession`、`advanceConsumedSeq`、`issueMcpCredential`、`validateMcpCredential`、`revokeCredentialIfHolderChanged`） |
| 12 | [router-guard.md](router-guard.md) | `com.cimi.teams.router` & `com.cimi.teams.guard`（确定性规则路由、显式 `@`、Leader 默认路由、链式深度/往返/暂停围栏 Guard R25–R28） | `V14__router_guard_tables.sql` | `RouterFacade`（`routeMessage`、`listRouteDecisions`）；`GuardFacade`（`checkWakeupAdmission`、`recordGuardViolation`、`listGuardEvents`） |
| 13 | [context-event-budget-audit.md](context-event-budget-audit.md) | `com.cimi.teams.context`、`event`、`budget`、`audit`（共享上下文与摘要、事件存储、用量账本含 `active_exec_ms` R7、审计日志） | `V15__context_event_budget_audit_tables.sql` | `ContextFacade`、`EventStoreFacade`、`BudgetFacade`（`recordUsage`、`summarizeTeamUsage`、`summarizeTaskUsage`）、`AuditFacade` |
| 14 | [admin-search-query-ops.md](admin-search-query-ops.md) | `com.cimi.teams.admin`、`search`、`query`、`ops`（预置系统配置、会话/任务搜索、个人与团队工作台只读聚合、死信管理与运维健康摘要） | `V16__admin_ops_tables.sql` | `AdminConfigFacade`（含 `mailbox.wake_scan.interval_ms=1000`、`worker.alive.interval_seconds=10`）、`SearchFacade`、`WorkbenchQueryFacade`、`OpsFacade` |
| 15 | [mailbox.md](mailbox.md) | `com.cimi.teams.mailbox`（Agent 待办队列、租约与 fencing R18、空批次不占租约 R16、Turn 终态 CAS 落盘 R6/R7/R19/R21、权限票据 R17、`mailbox-wake-scan`、`ReportAlive` 对账 R20、Worker gRPC & MCP Server） | `V17__mailbox_tables.sql` | `MailboxFacade`（`enqueueItems`、`claimBatch`、`renewLease`、`completeTurn`、`requestPermission`、`scanWakeableSessions`、`reconcileByReportAlive`、`validateMcpSessionAndGetActiveActivation`） |

---

## 3. 第一期端到端集成冒烟测试与验收说明

### 3.1 集成测试套件（`teams-it`）

- **环境依赖**：通过 Testcontainers 自动拉起真实 `postgres:16-alpine`、`redis:7-alpine` 与 `apache/kafka:3.9.1`（KRaft），全量执行 Flyway `V1`–`V17` 迁移与 `roles=all` 单进程应用启动。
- **测试入口**：
  1. [ApplicationStartupIT.java](../../cimiteam-controller/teams-it/src/test/java/com/cimi/teams/it/ApplicationStartupIT.java) — 验证全角色启动、`/actuator/health` UP、平台基础表基线与未认证请求返回 401。
  2. [Phase1EndToEndSmokeIT.java](../../cimiteam-controller/teams-it/src/test/java/com/cimi/teams/it/Phase1EndToEndSmokeIT.java) — 覆盖第一期 5 大端到端业务与可靠性场景：
     - **场景一（账号、项目、Agent 注册与团队创建）**：SSO 同步 2 名真人用户、一次性 WS 票据签发/核销与二次核销失败（`WS_4011`）、项目创建与成员添加、注册 2 个 `OPENCODE_ACP` Agent（含 `bash -> ask` 工具策略）、团队创建/成员添加/Leader 设置及默认协作定义生效校验。
     - **场景二（IM 群聊、幂等去重、撤回墓碑、未读 99 与 `ASIDE` 过滤）**：同会话 `client_msg_id` 幂等重放、跨会话复用抛 `COMMON_4092`、撤回同事务生成 `SYSTEM/ASIDE` 墓碑并推进 `seq`、未读数 99 上限查询、`ASIDE` 消息 Agent 视角不可见且路由返回 `NONE`。
     - **场景三（消息转任务、DAG 无环依赖与并发认领）**：`createTaskFromMessage` 幂等生成主任务及关联任务会话/Task Workspace、子任务 A→B 依赖成功、B→A 成环抛 `TASK_4221`、同一子任务连续认领第二次抛 `TASK_4091`。
     - **场景四（Agent 协作全闭环）**：群聊 `@Agent` 触发 `RouterFacade` → `MailboxFacade` 空批次不占租约校验 → 入队与 `claimBatch` 领取租约 + fencing 校验（`MB_4091`）→ `SessionFacade` MCP 凭证签发/校验与换主吊销（`MCP_4031`）→ `bash` 工具权限审批待办批准与二次决定抛 `TODO_4091` → `completeTurn` CAS 幂等落盘、推进 `consumed_seq` 与 `BudgetFacade` 记账 `active_exec_ms` → `WorkspaceFacade` 发布产物 v1（验收驳回 `REJECTED`）→ 发布 v2（验收通过 `ACCEPTED`）。
     - **场景五（可靠性与治理）**：`scanWakeableSessions`、`reconcileByReportAlive`（存活与失联回收两分支）、暂停任务触发 `isTaskPausedOrCancelled=true` 且 `GuardFacade` 拦截 `chainDepth > 0` 并落库 `gd_guard_event`、`WorkbenchQueryFacade` 个人/团队工作台聚合、`AdminConfigFacade` 预置配置校验（`mailbox.wake_scan.interval_ms=1000`、`worker.alive.interval_seconds=10`）与 `OpsFacade` 健康摘要。

### 3.2 本地执行命令

```bash
cd cimiteam-controller
export JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home

# 代码格式化校验/修复
./mvnw spotless:apply

# 全量 14 模块编译、单测、ArchUnit/Modulith 边界检查 + Testcontainers 集成冒烟
./mvnw verify
```

## 二期开发中的接口

| 迁移 | 文档 |
|---|---|
| V18、V20 | [协作发布和退出条件](definition.md)、[任务阶段](task.md) |
| V19 | [验收订阅](mailbox.md) |
| V21、既有 ctx_item | [预算、团队记忆与资源引用](context-event-budget-audit.md) |
| V22 | [个人连接器委托](grant.md) |
| V23 | [Pack 本地联调](integration.md) |
| V24 | [人工接管与交接包](task.md) |
| 复用 V12 | [独立验证和交付验收](approval.md) |

参见[二期接口、升级与验收记录](phase2-acceptance.md)。

## 三期 Java 进展

- [路由与只读助手](router-guard.md)、[MCP 检索](mailbox.md)、[全局搜索](admin-search-query-ops.md)
- [V47 团队模板、自然语言草稿和协作编辑 Schema](definition.md)
- [V48 个人设置、免打扰和通知聚合](notification.md)
- [V49 超级管理员通知模板与修改审计](notification.md)
- [V50 团队应用密钥、事件订阅和调用记录](integration.md)
- [V51 飞书群聊入站与 Agent 提及](integration.md)
- [V52 混合执行提供方、工具审批挂起与恢复](mailbox.md)
- [V53 执行纠偏与独立批次投递](mailbox.md)
- [V54 电子邮件和企业 IM 外部提醒](notification.md)
