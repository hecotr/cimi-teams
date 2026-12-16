# 一期支撑与聚合模块文档（`admin` / `search` / `query` / `ops`）

> 模块范围：`com.cimi.teams.admin`、`com.cimi.teams.search`、`com.cimi.teams.query`、`com.cimi.teams.ops`  
> Flyway 迁移：`cimiteam-controller/teams-app/src/main/resources/db/migration/V16__admin_ops_tables.sql`  
> 架构基准：`docs/architecture/java/phase1-db-schema.md` 第 16–18 章、`docs/architecture/java/backend-java-features.md`、`docs/architecture/java/backend-java-imple.md`

---

## 1. `admin` 系统配置模块（`com.cimi.teams.admin`）

### 1.1 功能定位
覆盖 `AD-007`（全局 Guard 默认参数）与 `AD-011`（系统运行时配置），为全系统（`mailbox`、`guard`、`im`、`approval`、`ops` 等模块）提供集中式键值配置读取、安全类型解析与带乐观锁的配置变更能力。

### 1.2 数据表结构（`V16__admin_ops_tables.sql`）
- **`sys_config`**：
  - 业务字段：`key varchar(128) not null`、`value jsonb not null`、`description varchar(256)`、`version int4 not null default 0`。
  - 6 个公共字段：`id`、`is_delete`、`create_by`、`create_time`、`update_by`、`update_time`。
  - 索引：`uk_sys_config_key (key) WHERE is_delete = 0`。
  - 幂等预置配置（`ON CONFLICT (id) DO NOTHING`）：
    - `mailbox.wake_scan.interval_ms = 1000`（R16）
    - `worker.alive.interval_seconds = 10`（R20）
    - `guard.default.max_chain_depth = 6`
    - `guard.default.max_ping_pong_turns = 4`
    - 以及 §18.8 其余一期默认参数（`im.recall.window_seconds=120`、`im.message.max_length=20000`、`file.max_size_mb=200`、`todo.permission.timeout_seconds=600`、`todo.default_due_hours=24`、`mailbox.lease.ttl_seconds=60`、`mailbox.debounce.ms=2000`、`agent.session.idle_reclaim_seconds=900`）。

### 1.3 对外 Facade（`com.cimi.teams.admin.api.AdminConfigFacade`）
- `Optional<String> getConfigValue(String key)`
- `int getIntConfig(String key, int defaultValue)`（支持纯数字与带双引号 JSON 字符串数字，缺失或非法时回退默认值）
- `Optional<SysConfigDto> findConfigByKey(String key)`
- `SysConfigDto upsertConfig(UpsertSysConfigCommand command)`（支持 `expectedVersion` 乐观锁校验，冲突抛出 `COMMON_4090`）
- `List<SysConfigDto> listConfigs()` / `List<SysConfigDto> listConfigs(String prefix)`

### 1.4 REST 接口（`AdminController`，`@ConditionalOnTeamsRole(TeamsRole.API)`）
| 方法 | 路径 | 说明 |
|---|---|---|
| `GET` | `/api/v1/admin/configs` | 查询系统配置列表，支持 `?prefix=` 前缀筛选 |
| `PUT` | `/api/v1/admin/configs` | 幂等新增或更新配置项（支持 `expectedVersion` 乐观锁） |
| `GET` | `/api/v1/admin/configs/{key}` | 按配置键读取单个配置详情（不存在返回 404 `COMMON_4040`） |

### 1.5 单元测试
- `SysConfigPolicyTest`：键名合法性校验、非法字符/超长拦截、整型配置解析与兜底。
- `AdminConfigApplicationServiceTest`：读取与默认值回退、新增、乐观锁更新与版本冲突（`COMMON_4090`）、前缀列表查询。
- `AdminControllerTest`：列表、更新、按键查询及 404 异常映射。

---

## 2. `search` 搜索模块（`com.cimi.teams.search`）

### 2.1 功能定位
覆盖 `SR-001`（全局搜索）、`SR-002`（会话内消息搜索）、`SR-003`（团队任务搜索）与 `SR-004`（保留消息 `seq` 供跳转定位）。
严格遵守 Spring Modulith 边界：**不持有独立数据表，严禁跨模块直接查表或 JOIN**，通过 org、im、task 和 workspace 的公开 API 读取当前权限和数据。

搜索主体来自当前真人登录态。仅查询活跃团队中的有效成员关系。消息要求会话成员资格，SINCE_JOIN 按 joined_seq 过滤，排除已撤回消息。任务要求对应会话可见，过滤后再计数和截断。TEAM 产物对团队成员可见，TASK_MEMBERS 产物要求对应任务会话可见。全局搜索按团队依次汇总名称、成员、任务、产物和消息，返回 kind、teamId、id、label 和可用的定位字段，不返回文件下载链接。

### 2.2 对外 Facade（`com.cimi.teams.search.api.SearchFacade`）
- `MessageSearchResultDto searchConversationMessages(userId, conversationId, keyword, senderMemberId, fromTime, toTime, afterSeq, limit)`
  - 通过 `ImFacade.readMessagesAfterSeq` 分页扫描，自动跳过 `RECALLED` 消息，执行大小写不敏感关键词匹配、发送者与时间范围过滤，并生成上下文摘要 `snippet` 与定位锚点 `seq`。
- `TaskSearchResultDto searchTeamTasks(userId, teamId, keyword, status, priority, assigneeMemberId, limit)`
  - 通过 `TaskFacade.listTasksByTeam` 读取团队任务，按标题/描述关键词、状态、优先级、执行者过滤并按上限截断。

### 2.3 REST 接口（`SearchController`，`@ConditionalOnTeamsRole(TeamsRole.API)`）
| 方法 | 路径 | 说明 |
|---|---|---|
| `GET` | `/api/v1/search?q=报告&limit=20` | 全局字面关键词搜索，q 为 1–128 个字符，limit 最大 100 |
| `GET` | `/api/v1/conversations/{conversationId}/messages:search` | 会话内消息搜索（支持 `q`、`senderMemberId`、`fromTime`、`toTime`、`afterSeq`、`limit`） |
| `GET` | `/api/v1/teams/{teamId}/tasks:search` | 团队任务搜索（支持 `q`、`status`、`priority`、`assigneeMemberId`、`limit`） |

### 2.4 单元测试
- `SearchFilterPolicyTest`：已撤回消息跳过、关键词/发送者/时间范围组合过滤、任务多维过滤、倒置时间区间校验、上下文摘要截取。
- `SearchApplicationServiceTest`：经 `ImFacade` 扫描消息并保留 `seq`、经 `TaskFacade` 过滤团队任务。
- `SearchControllerTest`：两条搜索 REST 接口委托与响应封装。

---

## 3. `query` 只读工作台聚合模块（`com.cimi.teams.query`）

### 3.1 功能定位
覆盖 `PW-001 ~ PW-008`（个人工作台首页聚合）与 `TW-001 ~ TW-004`（团队主页概览、成员状态面板与任务看板聚合）。  
严格遵守跨模块边界：**不持有独立数据表**，仅通过 `OrgFacade`、`TaskFacade`、`ApprovalFacade`、`NotificationFacade`、`ProjectFacade` 只读聚合。

### 3.2 对外 Facade（`com.cimi.teams.query.api.WorkbenchQueryFacade`）
- `PersonalWorkbenchDto getPersonalWorkbench(String userId, List<String> projectIds, List<String> teamIds)`
  - 聚合个人待办汇总（`open` / `overdue` / `byKind`）、站内未读通知计数（含 99+ 溢出标志）、我的团队摘要（结合显式参数与待办关联团队并经 `OrgFacade.isTeamMember` 校验）及我的项目摘要（经 `ProjectFacade.isProjectMember` 校验）。
- `TeamWorkbenchDto getTeamWorkbench(String userId, String teamId, boolean bypassMembershipCheck)`
  - 校验团队存在性与成员归属（超级管理员可旁路），聚合团队基本信息、所属项目名称、成员状态面板（含每名成员当前活跃任务数与任务 ID 列表）、任务统计（总数/进行中/阻塞/暂停/已完成）与按状态分组的任务看板。

### 3.3 REST 接口（`WorkbenchQueryController`，`@ConditionalOnTeamsRole(TeamsRole.API)`）
| 方法 | 路径 | 说明 |
|---|---|---|
| `GET` | `/api/v1/me/workbench` | 个人工作台首页聚合（支持可选 `projectIds`、`teamIds`） |
| `GET` | `/api/v1/teams/{teamId}/workbench` | 团队主页与任务看板聚合 |

### 3.4 单元测试
- `WorkbenchAggregationPolicyTest`：ID 有序去重、任务按状态分组与计数、活跃/终态判定。
- `WorkbenchQueryApplicationServiceTest`：个人工作台多 Facade 聚合、团队工作台成员负载与看板聚合、非团队成员越权拦截（`COMMON_4030`）。
- `WorkbenchQueryControllerTest`：个人与团队工作台 REST 接口委托。

---

## 4. `ops` 运维与可观测模块（`com.cimi.teams.ops`）

### 4.1 功能定位
覆盖 `OPS-005`（死信记录查询与解决）、`OPS-006`（消费异常兜底追踪）、`OPS-011` / `OPS-012`（运维健康摘要与死信积压降级评估）。

### 4.2 数据表结构（`V16__admin_ops_tables.sql`）
- **`ops_dead_letter`**：
  - 业务字段：`consumer`、`topic`、`partition_no`、`offset_no`、`message_key`、`event_id`、`payload (jsonb)`、`error_message`、`attempts`、`status`（`NEW` / `RESOLVED` / `REPLAYED` / `IGNORED`）、`handled_by`、`handled_at`。
  - 6 个公共字段：`id`、`is_delete`、`create_by`、`create_time`、`update_by`、`update_time`。
  - 索引：`uk_dlt (topic, partition_no, offset_no) WHERE is_delete = 0`、`idx_ops_dead_letter_status_time (status, create_time desc) WHERE is_delete = 0`。

### 4.3 对外 Facade（`com.cimi.teams.ops.api.OpsFacade`）
- `DeadLetterDto recordDeadLetter(RecordDeadLetterCommand command)`（按 `(topic, partition_no, offset_no)` 幂等去重，重复写入时递增 `attempts` 并刷新错误摘要）
- `List<DeadLetterDto> listDeadLetters(String status, String topic, Integer limit)`
- `DeadLetterDto markDeadLetterResolved(String deadLetterId, String resolutionStatus, String operatorId)`（支持 `RESOLVED` / `REPLAYED` / `IGNORED`，同终态幂等，跨终态冲突抛出 `COMMON_4091`）
- `OpsHealthSummaryDto getHealthSummary()`（按死信积压数判定 `HEALTHY` / `DEGRADED`）

### 4.4 REST 接口（`OpsController`，`@ConditionalOnTeamsRole(TeamsRole.API)`）
| 方法 | 路径 | 说明 |
|---|---|---|
| `GET` | `/api/v1/ops/dead-letters` | 查询死信列表（支持 `status`、`topic`、`limit`） |
| `POST` | `/api/v1/ops/dead-letters/{id}:resolve` | 超级管理员处理死信。选择 `REPLAYED` 时等待 Kafka 确认，失败保留 NEW。另支持 RESOLVED 和 IGNORED |
| `GET` | `/api/v1/ops/health-summary` | 查询运维健康摘要与死信分布统计 |

### 4.5 单元测试
- `DeadLetterPolicyTest`：状态与终态解析、分区/位移非负校验、健康状态评估。
- `OpsApplicationServiceTest`：死信幂等落库与重试计数递增、标记解决与终态冲突（`COMMON_4091`）、列表查询与健康摘要聚合。
- `OpsControllerTest`：死信查询、解决与健康摘要 REST 接口委托。

---

## 5. 架构与工程校验结论
- **ArchUnit (`ArchitectureTest`)**：通过，`admin.domain`、`search.domain`、`query.domain`、`ops.domain` 零 Spring / MyBatis-Plus / Kafka 导入。
- **Spring Modulith (`ModularityTest`)**：通过，跨模块交互仅经 `*.api` 公开门面与 DTO，无非法跨边界访问。
- **Spotless (`spotless:check`)**：通过，全量格式符合 `google-java-format`。

参见[二期接口、升级与验收记录](phase2-acceptance.md)。
