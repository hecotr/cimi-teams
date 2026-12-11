# Cimi Teams 一期数据库表结构设计

> **文档定位**：一期（2026-12-07 ~ 2027-03-12）Java 侧需要的全部 PostgreSQL 表结构，供评审。评审通过后再生成 Flyway 迁移脚本。\
> 日期：2026-12-07（公共字段已按评审意见调整）\
> 状态：**草案待评审**\
> 范围依据：[《Java 侧分期排期计划》](java-delivery-plan.md) 第 2 章一期功能项；架构约束见 [《Java 后端技术架构》](backend-java-imple.md) 第 10、11 章。\
> 已确认的前提：**不做多租户**（表中不带 tenant_id）；**Teams 内建简单项目表**，团队必须挂在项目下；**附件与产物复用公司文件管理服务**，Teams 只保存引用；Task Workspace 使用共享文件系统；**公共字段**统一为 `id varchar(64)`（32 位无横线 UUID）、`is_delete int2`、`create_by varchar(32)`、`create_time timestamp`、`update_by varchar(32)`、`update_time timestamp`，时间存北京时间。

---

## 目录

0. [设计约定](#d00)
1. [表清单总览](#d01)
2. [账号与权限（iam）](#d02)
3. [项目（prj）](#d03)
4. [团队（org）](#d04)
5. [Agent 定义（agt）](#d05)
6. [协作定义（def）](#d06)
7. [协作会话（sess）](#d07)
8. [IM（im）](#d08)
9. [路由与防护（rt / gd）](#d09)
10. [Mailbox 与执行（mb）](#d10)
11. [任务（task）](#d11)
12. [待办与审批（ap）](#d12)
13. [文件、Workspace 与产物（fs / ws）](#d13)
14. [上下文（ctx）](#d14)
15. [事件、通知、用量（evt / nt / bg）](#d15)
16. [系统、审计与运维（sys / audit / ops）](#d16)
17. [平台基础表](#d17)
18. [附录：JSON 字段结构](#d18)
19. [待评审事项](#d19)

---

<a id="d00"></a>
## 0. 设计约定

### 0.1 命名与类型

| 约定 | 说明 |
|---|---|
| 表名 | `模块短码前缀_名称`，小写下划线。前缀为模块短码（对照表见第 1 章），跨模块不建外键、不做 JOIN 写入（R35） |
| 主键 | `id varchar(64)`，应用层生成 **32 位无横线 UUID**（MyBatis-Plus `IdType.ASSIGN_UUID`）。所有引用其他表 ID 的字段同样为 `varchar(64)` |
| 时间 | `timestamp`（不带时区），**统一存北京时间（Asia/Shanghai）**。JVM 与数据库会话时区都设为 `Asia/Shanghai` |
| 枚举 | `varchar(32)` 存英文大写字符串，取值见各表说明。不使用 PostgreSQL enum 类型，便于演进 |
| JSON | `jsonb`，结构见附录第 18 章，应用层做 Schema 校验 |
| 布尔 | 业务布尔字段用 `boolean not null default false`；逻辑删除标记按公共字段约定用 `int2` |
| 文本 | 短文本 `varchar(n)`，长文本 `text` |
| 外键 | 只在同一模块内部建立；跨模块只存 ID |
| 联合唯一 | 字段表中 `uk(1)`、`uk(2)` 表示这几列组成联合唯一约束（原先的自然主键都改为联合唯一，主键统一为 `id`） |

> **关于 UUID 无序**：32 位 UUID 是随机的，不按时间递增。因此列表排序与游标分页一律使用 `create_time`（或会话内的 `seq`）加 `id` 作为排序键，不依赖 `id` 本身的顺序。

### 0.2 公共字段

**每张表都包含以下公共字段**（由 MyBatis-Plus 自动填充）。为避免重复，下文的字段表中 `id` 单独列在第一行，其余公共字段用 **【公共字段】** 一行代替：

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | varchar(64) | PK | 32 位无横线 UUID |
| is_delete | int2 | not null default 0 | 逻辑删除：0 正常，1 已删除。只追加的表（消息、事件、审计、用量、日志类）永不置 1 |
| create_by | varchar(32) | | 创建人 ID：真人为 `iam_user.id`；Agent 为其团队成员 ID `org_team_member.id`；系统任务为固定值 `system` |
| create_time | timestamp | not null default now() | 创建时间（北京时间） |
| update_by | varchar(32) | | 最后修改人 ID，取值规则同 create_by |
| update_time | timestamp | not null default now() | 最后修改时间（北京时间） |

规则：
- 查询默认带 `is_delete = 0`（MyBatis-Plus 逻辑删除插件统一处理）。
- 带逻辑删除的唯一索引都加 `WHERE is_delete = 0` 条件，避免删除后无法重建同名数据。
- `create_by` 只记录 ID，不区分人、Agent 还是系统。需要在业务上区分操作者类型的表（消息发送者、任务变更历史、审计日志等），保留各自的 `*_type` 业务字段。

**【版本】** `version int4 not null default 0`：**不属于公共字段**，只在需要并发控制的表中作为业务字段保留。每次更新 +1，更新语句带 `WHERE version = ?`，接口中的 `expectedVersion` 即对应此字段。

> **框架自有表例外（R32）**：`shedlock`（ShedLock）、`scheduled_tasks`（db-scheduler）、`event_publication`（Spring Modulith）为**第三方框架自有表**，表结构由各自框架强约束（如 `event_publication.id` 必须为 `uuid`、时间列为 `timestamptz`），业务代码不直接读写，因此不套用上述公共字段，也不参与逻辑删除与审计。所有业务表以及其余平台基础表（`outbox_event`、`inbox_record`、`idempotency_record`）的公共字段均保持不变。

### 0.3 分区

数据量大、只追加的表按 `create_time` 月范围分区（`PARTITION BY RANGE (create_time)`）：`im_message`、`evt_event_store`、`audit_log`、`bg_usage_ledger`。分区由定时任务提前一个月创建。分区表的主键必须包含分区键，因此这些表的主键为 `(id, create_time)`。

### 0.4 扩展

需要启用 `pg_trgm`（消息与任务的中文模糊搜索）。一期不启用 pgvector。

---

<a id="d01"></a>
## 1. 表清单总览

| 模块 | 表 | 说明 | 对应功能 |
|---|---|---|---|
| iam | iam_user | 用户 | ACC-001 ~ 004、006、009 |
| iam | iam_role | 平台角色 | AD-003 |
| iam | iam_role_permission | 角色权限点 | AD-003 |
| iam | iam_user_role | 用户平台角色 | AD-002 |
| iam | iam_refresh_token | 刷新令牌 | ACC-001、002 |
| prj | prj_project | 项目 | PRJ-001 ~ 005 |
| prj | prj_project_member | 项目成员 | PRJ-006 ~ 008 |
| org | org_team | 团队 | TM-001 ~ 011 |
| org | org_team_member | 团队成员（人 / Agent） | TM-020 ~ 027 |
| org | org_team_version | 团队配置版本 | TM-030、031 |
| agt | agt_provider | 执行提供方 | AG-062 |
| agt | agt_agent_definition | Agent 定义 | AG-060 |
| agt | agt_agent_definition_version | Agent 定义版本 | AG-061、064 |
| agt | agt_session_permission_rule | 会话级「总是允许 / 总是拒绝」 | AG-066 |
| agt | agt_permission_decision | 工具权限决策记录 | AG-065 |
| def | def_collab_definition | 协作定义（一期仅内置） | CD-005、008 |
| def | def_collab_definition_version | 协作定义版本 | CD-005、008 |
| sess | sess_team_session | 协作会话 | TK-001、IM-002 |
| sess | sess_member_session | 成员会话（与执行提供方会话的映射） | AG-007 ~ 009、046、067 |
| im | im_conversation | 会话（群组 / 任务线程） | IM-001 ~ 011 |
| im | im_conversation_member | 会话成员 | IM-007、008 |
| im | im_message | 消息（按月分区） | IM-020 ~ 030 |
| im | im_message_send_dedup | 发送幂等 | IM-020 |
| im | im_message_mention | 结构化 @ | IM-021、PW-004 |
| im | im_read_cursor | 已读游标 | IM-032 |
| im | im_message_task_link | 消息与任务关联 | IM-035、TK-013 |
| rt | rt_route_decision | 路由决策 | AG-001、OPS-007 |
| gd | gd_guard_event | 防护拦截记录 | AG-044、OPS-008 |
| mb | mb_mailbox_item | Agent 待办 | AG-004、005 |
| mb | mb_lease | 成员会话租约 | AG-007 |
| mb | mb_activation | Activation 投影 | AG-010、047 |
| mb | mb_activation_item | Activation 与待办的批次关系 | AG-005、007 |
| task | task_task | 任务（根任务与子任务） | TK-001 ~ 046 |
| task | task_dependency | 任务依赖 | TK-030、031、033 |
| task | task_change_log | 任务变更历史 | TK-010 |
| task | task_acceptance_record | 验收记录 | TD-030、033、037 |
| task | task_decision | 决策记录 | TW-026、AG-029 |
| ap | ap_human_todo | 真人待办（审批、验收、提问、确认、工具权限） | TD-001 ~ 008、020 ~ 023 |
| fs | fs_file | 文件引用（指向文件管理服务） | IM-023、FA-004 |
| ws | ws_workspace | Workspace | FA-001 ~ 003、007 |
| ws | ws_path_grant | Workspace 路径写入授权 | FA-002 |
| ws | ws_file_lock | 文件锁 | FA-005 |
| ws | ws_artifact | 产物 | FA-008 ~ 012 |
| ws | ws_artifact_version | 产物版本 | FA-008、009 |
| ctx | ctx_conversation_summary | 会话分段摘要 | CX-002 |
| evt | evt_event_store | 领域事件存储（按月分区） | EV-002 |
| nt | nt_notification | 站内通知 | NT-001 ~ 003 |
| bg | bg_usage_ledger | 用量账本（按月分区） | BG-003、TW-030 |
| sys | sys_config | 系统配置（含全局 Guard 参数） | AD-007、011 |
| audit | audit_log | 审计日志（按月分区） | AD-009 |
| ops | ops_dead_letter | 死信记录 | OPS-005（一期只读） |
| 平台 | outbox_event | Transactional Outbox | — |
| 平台 | inbox_record | 消费去重 | — |
| 平台 | idempotency_record | 接口幂等 | — |
| 平台 | shedlock | 单活任务锁（框架自有表，R32） | — |
| 平台 | scheduled_tasks | 持久化定时器（db-scheduler 框架自有表，R32） | TD-006 等 |
| 平台 | event_publication | Spring Modulith 事件发布注册表（框架自有表，R32） | — |

共 57 张表（其中 `shedlock`、`scheduled_tasks`、`event_publication` 为第三方框架自有表，见 §0.2、§17.4–17.6，R32）。

### 1.0 模块短码对照表（R35）

| 表前缀短码 | 对应 Java 模块 / 包名 | 说明 |
|---|---|---|
| `iam` | `iam` | 账号、角色与令牌 |
| `prj` | `project` | 项目与项目成员 |
| `org` | `org` | 团队、团队成员与配置版本 |
| `agt` | `agent` | 执行提供方、Agent 定义与工具权限 |
| `def` | `definition` | 协作定义与版本 |
| `sess` | `session` | 协作会话与成员会话 |
| `im` | `im` | 会话、消息、@ 与已读游标 |
| `rt` | `router` | 路由决策 |
| `gd` | `guard` | 防护拦截记录 |
| `mb` | `mailbox` | Agent 待办、租约与 Activation 投影 |
| `task` | `task` | 任务、依赖、变更历史、验收与决策 |
| `ap` | `approval` | 真人待办与审批 |
| `fs` | `integration.filemgr` | 文件引用（对接文件管理服务） |
| `ws` | `workspace` | Workspace、路径授权、文件锁与产物 |
| `ctx` | `context` | 会话分段摘要与上下文 |
| `evt` | `event` | 领域事件存储 |
| `nt` | `notification` | 站内通知 |
| `bg` | `budget` | 用量账本与预算 |
| `sys` | `admin` | 系统配置 |
| `audit` | `audit` | 审计日志 |
| `ops` | `ops` | 死信与运维 |
| 无前缀 | `teams-platform` / 第三方框架 | 平台基础表与框架自有表（见第 17 章） |

### 1.1 核心关系图

```mermaid
erDiagram
    prj_project ||--o{ prj_project_member : has
    prj_project ||--o{ org_team : owns
    org_team ||--o{ org_team_member : has
    org_team ||--o{ org_team_version : versions
    org_team ||--o{ sess_team_session : runs
    agt_agent_definition ||--o{ agt_agent_definition_version : versions
    agt_agent_definition ||--o{ org_team_member : "referenced by (AGENT)"
    sess_team_session ||--|| im_conversation : binds
    sess_team_session ||--o{ sess_member_session : has
    sess_team_session ||--o| task_task : "root task"
    im_conversation ||--o{ im_message : contains
    im_conversation ||--o{ im_conversation_member : has
    im_message ||--o{ im_message_mention : mentions
    im_message ||--o{ rt_route_decision : routed
    sess_member_session ||--o{ mb_mailbox_item : inbox
    sess_member_session ||--o| mb_lease : lease
    sess_member_session ||--o{ mb_activation : turns
    task_task ||--o{ task_task : subtasks
    task_task ||--o{ task_dependency : deps
    task_task ||--o{ task_acceptance_record : acceptance
    task_task ||--o| ws_workspace : workspace
    task_task ||--o{ ws_artifact : artifacts
    ws_artifact ||--o{ ws_artifact_version : versions
    ap_human_todo }o--|| task_task : "about"
```

---

<a id="d02"></a>
## 2. 账号与权限（iam）

### 2.1 iam_user 用户

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | varchar(64) | PK | 32 位无横线 UUID |
| sso_subject | varchar(128) | not null, unique | SSO 中的用户唯一标识 |
| username | varchar(64) | not null, unique | 登录名 / 工号 |
| display_name | varchar(64) | not null | 姓名 |
| email | varchar(128) | | |
| mobile | varchar(32) | | |
| avatar_url | varchar(512) | | |
| department | varchar(128) | | 部门名称（一期只存展示用文本） |
| status | varchar(16) | not null | `ACTIVE` / `DISABLED` |
| disabled_at | timestamp | | 停用时间 |
| last_login_at | timestamp | | |
| synced_at | timestamp | | 最近一次从 IAM 同步时间 |
| 【公共字段】【版本】 | | | |

索引：`idx_iam_user_name_trgm`（display_name、username 的 trgm GIN，用于用户检索 ACC-006）。

### 2.2 iam_role 平台角色

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | varchar(64) | PK | 32 位无横线 UUID |
| code | varchar(32) | not null, unique | `SUPER_ADMIN` / `ADMIN` / `AUDITOR` / `USER`，可新增自定义角色 |
| name | varchar(64) | not null | |
| description | varchar(256) | | |
| builtin | boolean | not null | 内置角色不可删除 |
| 【公共字段】 | | | |

### 2.3 iam_role_permission 角色权限点

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | varchar(64) | PK | 32 位无横线 UUID |
| role_code | varchar(32) | uk(1) | |
| permission | varchar(64) | uk(2) | 权限点，如 `admin:user:manage`、`admin:agent:manage`、`audit:read`、`ops:read` |
| 【公共字段】 | | | |

### 2.4 iam_user_role 用户平台角色

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | varchar(64) | PK | 32 位无横线 UUID |
| user_id | varchar(64) | uk(1) | |
| role_code | varchar(32) | uk(2) | |
| granted_by | varchar(64) | | |
| 【公共字段】 | | | |

未分配任何角色的用户视为 `USER`。

### 2.5 iam_refresh_token 刷新令牌

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | varchar(64) | PK | 32 位无横线 UUID |
| user_id | varchar(64) | not null | |
| token_hash | varchar(128) | not null, unique | 只存哈希 |
| client_info | varchar(256) | | 设备 / 浏览器信息 |
| expires_at | timestamp | not null | |
| revoked_at | timestamp | | 登出或停用时写入 |
| 【公共字段】 | | | |

索引：`(user_id) WHERE revoked_at IS NULL`。

---

<a id="d03"></a>
## 3. 项目（prj）

### 3.1 prj_project 项目

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | varchar(64) | PK | 32 位无横线 UUID |
| code | varchar(32) | not null, unique | 项目编码，便于二期与 Pack 项目映射 |
| name | varchar(128) | not null | |
| description | text | | |
| owner_user_id | varchar(64) | not null | 项目负责人 |
| status | varchar(16) | not null | `ACTIVE` / `ARCHIVED` |
| archived_at | timestamp | | |
| external_ref | varchar(128) | | 预留：二期填入 Pack 项目 ID |
| 【公共字段】【版本】 | | | |

### 3.2 prj_project_member 项目成员

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | varchar(64) | PK | 32 位无横线 UUID |
| project_id | varchar(64) | uk(1) | |
| user_id | varchar(64) | uk(2) | |
| role | varchar(16) | not null | `OWNER` / `ADMIN` / `MEMBER` |
| joined_at | timestamp | not null | |
| 【公共字段】 | | | |

规则：只有项目成员才能被加入该项目下的团队；项目 `OWNER` / `ADMIN` 可以创建团队。

---

<a id="d04"></a>
## 4. 团队（org）

### 4.1 org_team 团队

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | varchar(64) | PK | 32 位无横线 UUID |
| project_id | varchar(64) | not null | 所属项目 |
| name | varchar(64) | not null | |
| description | text | | |
| icon | varchar(256) | | 图标 URL 或内置图标编码 |
| status | varchar(16) | not null | `DRAFT` / `ENABLED` / `DISABLED` / `ARCHIVED` |
| owner_user_id | varchar(64) | not null | |
| current_version_id | varchar(64) | | 当前生效的已确认版本 |
| collab_definition_id | varchar(64) | not null | 使用的协作定义（一期固定为内置默认） |
| default_conversation_id | varchar(64) | | 团队默认群组 |
| has_run | boolean | not null | 是否运行过任务；运行过的团队不能删除只能归档 |
| archived_at | timestamp | | |
| 【公共字段】【版本】 | | | |

索引：`uk_org_team_project_name (project_id, name) WHERE is_delete = 0`；`idx_org_team_project_status (project_id, status)`。

### 4.2 org_team_member 团队成员

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | varchar(64) | PK | 32 位无横线 UUID |
| team_id | varchar(64) | not null, FK → org_team | |
| member_type | varchar(16) | not null | `HUMAN` / `AGENT` |
| user_id | varchar(64) | | `HUMAN` 时必填 |
| agent_definition_id | varchar(64) | | `AGENT` 时必填 |
| display_name | varchar(64) | not null | 团队内显示名，Agent 可自定义如「开发 A」 |
| team_role | varchar(16) | not null | `OWNER` / `ADMIN` / `MEMBER` / `OBSERVER`；Agent 固定为 `MEMBER` |
| is_leader | boolean | not null | 是否 Leader；每个团队最多一个 |
| responsibility | text | | 职责说明，注入 Agent 上下文，也供路由使用 |
| status | varchar(16) | not null | `ACTIVE` / `REMOVED` |
| joined_at | timestamp | not null | |
| removed_at | timestamp | | |
| 【公共字段】【版本】 | | | |

约束与索引：
- `ck_member_type`：`(member_type = 'HUMAN' AND user_id IS NOT NULL) OR (member_type = 'AGENT' AND agent_definition_id IS NOT NULL)`。
- `uk_team_member_user (team_id, user_id) WHERE status = 'ACTIVE' AND member_type = 'HUMAN'`：同一个人在团队中只有一个有效身份。
- `uk_team_member_name (team_id, display_name) WHERE status = 'ACTIVE'`。
- `uk_team_leader (team_id) WHERE is_leader = true AND status = 'ACTIVE'`。
- 同一个 Agent 定义允许在同一团队中添加多次（例如两个开发 Agent）。

### 4.3 org_team_version 团队配置版本

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | varchar(64) | PK | 32 位无横线 UUID |
| team_id | varchar(64) | not null, FK → org_team | |
| version_no | int | not null | 从 1 递增 |
| snapshot | jsonb | not null | 成员、角色、职责、Leader、协作定义版本、Agent 定义版本的完整快照（附录 18.1） |
| remark | varchar(256) | | 版本说明 |
| confirmed_by | varchar(64) | not null | |
| confirmed_at | timestamp | not null | |
| 【公共字段】 | | | |

索引：`uk_team_version (team_id, version_no)`。版本一旦写入不可修改。

---

<a id="d05"></a>
## 5. Agent 定义（agt）

### 5.1 agt_provider 执行提供方

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | varchar(64) | PK | 32 位无横线 UUID |
| code | varchar(32) | not null, unique | `OPENCODE_ACP`（一期唯一）、`CIMI_HARNESS`（预留） |
| name | varchar(64) | not null | |
| status | varchar(16) | not null | `ACTIVE` / `DISABLED` |
| capabilities | jsonb | not null | `{loadSession, streaming, cancel, permissionRequest, mcpHttp}` |
| config | jsonb | | 提供方级配置（如默认空闲回收时长） |
| 【公共字段】【版本】 | | | |

### 5.2 agt_agent_definition Agent 定义

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | varchar(64) | PK | 32 位无横线 UUID |
| name | varchar(64) | not null, unique (is_delete = 0) | |
| description | text | | 能力描述，供路由与选人展示 |
| avatar_url | varchar(512) | | |
| provider_code | varchar(32) | not null | |
| status | varchar(16) | not null | `ACTIVE` / `DISABLED`；停用后不能被新加入团队，已在团队中的不再被唤醒 |
| current_version_no | int | not null | |
| 【公共字段】【版本】 | | | |

### 5.3 agt_agent_definition_version Agent 定义版本

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | varchar(64) | PK | 32 位无横线 UUID |
| definition_id | varchar(64) | not null, FK | |
| version_no | int | not null | |
| model | varchar(128) | not null | AI 网关中的模型标识 |
| instructions | text | not null | 角色指令 |
| tool_policy | jsonb | not null | 工具权限策略（附录 18.2） |
| extra_mcp_servers | jsonb | | 额外允许挂载的 MCP 服务 |
| limits | jsonb | not null | `{maxTurnSeconds, maxTokensPerTurn, maxConcurrentSessions}` |
| auto_post_output | boolean | not null default true | Turn 结束后是否自动把最终输出写成正式消息 |
| change_note | varchar(256) | | |
| 【公共字段】 | | | |

索引：`uk_agent_def_version (definition_id, version_no)`。版本不可修改。

### 5.4 agt_session_permission_rule 会话级权限规则

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | varchar(64) | PK | 32 位无横线 UUID |
| member_session_id | varchar(64) | not null | 只在该成员会话内生效 |
| tool_kind | varchar(64) | not null | 工具类型，如 `bash`、`edit`、`webfetch` |
| pattern | varchar(512) | | 匹配范围（命令前缀、路径前缀），为空表示该工具全部 |
| decision | varchar(16) | not null | `ALLOW_ALWAYS` / `REJECT_ALWAYS` |
| source_todo_id | varchar(64) | | 来自哪次人工决策 |
| revoked_at | timestamp | | 撤销时间 |
| revoked_by | varchar(64) | | |
| 【公共字段】 | | | |

索引：`(member_session_id) WHERE revoked_at IS NULL`。

### 5.5 agt_permission_decision 工具权限决策记录

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | varchar(64) | PK | 32 位无横线 UUID |
| activation_id | varchar(64) | not null | |
| member_session_id | varchar(64) | not null | |
| tool_call_id | varchar(128) | not null | 提供方给出的工具调用 ID |
| tool_kind | varchar(64) | not null | |
| tool_title | varchar(256) | | |
| args_digest | text | | 参数摘要（已脱敏，限长 2000 字） |
| pattern_hint | varchar(512) | | 建议写入会话级规则的匹配模式提示（来自 Worker `rule_pattern_hint`，R21） |
| decision | varchar(16) | | `ALLOW_ONCE` / `ALLOW_ALWAYS` / `REJECT_ONCE` / `REJECT_ALWAYS`；等待人工时为空 |
| source | varchar(16) | not null | `PLATFORM_DENY` / `AGENT_POLICY` / `SESSION_RULE` / `HUMAN` / `TIMEOUT` / `VOIDED`（Activation 进入终态时同事务作废其 OPEN 权限待办记为 `VOIDED`，R21） |
| todo_id | varchar(64) | | 转人工时的待办 |
| decided_by | varchar(64) | | 人工决策人 |
| requested_at | timestamp | not null | |
| decided_at | timestamp | | |
| 【公共字段】 | | | |

索引：`uk_perm_decision (activation_id, tool_call_id)`（同一次请求重复转发只决策一次）。

---

<a id="d06"></a>
## 6. 协作定义（def）

一期只有一条内置默认协作定义（Leader 中心化 + 显式 @），通过迁移脚本初始化，不开放编辑。表结构按二期可编辑的形态设计。

### 6.1 def_collab_definition 协作定义

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | varchar(64) | PK | 32 位无横线 UUID |
| name | varchar(64) | not null | |
| description | text | | |
| builtin | boolean | not null | 内置定义不可修改、不可删除 |
| current_version_no | int | not null | |
| status | varchar(16) | not null | `ACTIVE` / `DISABLED` |
| 【公共字段】【版本】 | | | |

### 6.2 def_collab_definition_version 协作定义版本

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | varchar(64) | PK | 32 位无横线 UUID |
| definition_id | varchar(64) | not null, FK | |
| version_no | int | not null | |
| mode | varchar(32) | not null | 一期固定 `CENTRALIZED` |
| instructions | text | | 自然语言协作说明 |
| response_policy | jsonb | not null | 响应策略（附录 18.3） |
| guard_policy | jsonb | not null | 防循环与频控参数（附录 18.4） |
| autonomy_policy | jsonb | not null | 谁可以建任务、分配、认领、改依赖（附录 18.5） |
| 【公共字段】 | | | |

索引：`uk_def_version (definition_id, version_no)`。

---

<a id="d07"></a>
## 7. 协作会话（sess）

### 7.1 sess_team_session 协作会话

每个 IM 会话都绑定一个协作会话：团队群组对应 `DISCUSSION` 会话，任务会话对应 `TASK` 会话。

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | varchar(64) | PK | 32 位无横线 UUID |
| team_id | varchar(64) | not null | |
| kind | varchar(16) | not null | `DISCUSSION` / `TASK` |
| team_version_id | varchar(64) | not null | 启动时使用的团队版本 |
| collab_definition_version_id | varchar(64) | not null | 启动时使用的协作定义版本 |
| snapshot | jsonb | not null | 运行快照（附录 18.1，与团队版本快照结构相同，可在运行中显式调整） |
| root_task_id | varchar(64) | | `TASK` 时必填 |
| conversation_id | varchar(64) | not null | 绑定的 IM 会话 |
| status | varchar(16) | not null | `ACTIVE` / `CLOSED` / `ARCHIVED` |
| agent_turn_count | int | not null default 0 | 已发生的 Agent Turn 数，Guard 用 |
| closed_at | timestamp | | |
| 【公共字段】【版本】 | | | |

索引：`(team_id, kind, status)`；`uk_sess_root_task (root_task_id) WHERE root_task_id IS NOT NULL`。

### 7.2 sess_member_session 成员会话

同一协作会话内，同一 Agent 成员默认复用一个成员会话（对应一个 opencode ACP 会话）。真人成员不建成员会话。

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | varchar(64) | PK | 32 位无横线 UUID |
| team_session_id | varchar(64) | not null, FK | |
| team_member_id | varchar(64) | not null | Agent 成员 |
| agent_definition_version_id | varchar(64) | not null | 使用的 Agent 定义版本 |
| provider_code | varchar(32) | not null | |
| provider_session_id | varchar(128) | | 执行提供方的会话 ID（ACP sessionId），首次 Turn 后回填 |
| status | varchar(16) | not null | `ACTIVE` / `PAUSED` / `ISOLATED` / `CLOSED` |
| paused_reason | varchar(256) | | 人工暂停成员时填写（AG-040） |
| mcp_credential_hash | varchar(128) | | 成员会话级 MCP 凭证的哈希 |
| credential_worker_id | varchar(128) | | 签发当前 MCP 凭证时绑定的 Worker ID；ClaimBatch 发现持有者变化时作废旧凭证，MCP 鉴权额外校验 `mb_lease.holder_worker_id = credential_worker_id`（R24） |
| credential_issued_at | timestamp | | |
| credential_revoked_at | timestamp | | |
| consumed_seq | bigint | not null default 0 | 该成员在所属 IM 会话中已注入上下文的消息位置（CX-003）；仅在 Activation `status` 为 `SUCCEEDED` 或 `YIELDED` 时推进（R19） |
| last_turn_at | timestamp | | |
| isolated_reason | varchar(256) | | 撤权或受众变化导致隔离时的原因 |
| 【公共字段】【版本】 | | | |

索引：`uk_member_session_active (team_session_id, team_member_id) WHERE status IN ('ACTIVE','PAUSED')`；`uk_member_session_credential (mcp_credential_hash)`。

---

<a id="d08"></a>
## 8. IM（im）

### 8.1 im_conversation 会话

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | varchar(64) | PK | 32 位无横线 UUID |
| team_id | varchar(64) | not null | |
| team_session_id | varchar(64) | not null | |
| type | varchar(16) | not null | `TEAM_CHANNEL` / `TASK_THREAD` |
| name | varchar(128) | not null | |
| description | varchar(512) | | |
| is_default | boolean | not null | 是否团队默认群组 |
| status | varchar(16) | not null | `ACTIVE` / `ARCHIVED` |
| response_mode | varchar(24) | not null default `'LEADER_MANAGED'` | 会话级响应模式：`LEADER_MANAGED` / `MENTION_ONLY` / `HUMAN_DISCUSSION`（团队群组默认 `MENTION_ONLY`，任务会话默认 `LEADER_MANAGED`） |
| agents_can_read | boolean | not null default true | `HUMAN_DISCUSSION` 模式下，静默期产生的消息是否允许后续唤醒的 Agent 读取 |
| history_visibility | varchar(16) | not null | `ALL` / `SINCE_JOIN`；一期由系统按类型设默认值，不开放修改 |
| last_seq | bigint | not null default 0 | 当前最大消息序号；发消息时 `UPDATE … SET last_seq = last_seq + 1 RETURNING` 分配 |
| last_message_id | varchar(64) | | |
| last_message_at | timestamp | | 会话列表排序用 |
| last_message_preview | varchar(256) | | 列表摘要（已撤回的显示「消息已撤回」） |
| archived_at | timestamp | | |
| 【公共字段】【版本】 | | | |

索引：`(team_id, status)`；`uk_conv_team_default (team_id) WHERE is_default = true`。

> `last_seq` 由行锁分配，不受乐观锁 `version` 控制；`version` 只用于名称、描述、状态等管理字段的修改。

### 8.2 im_conversation_member 会话成员

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | varchar(64) | PK | 32 位无横线 UUID |
| conversation_id | varchar(64) | uk(1) | |
| team_member_id | varchar(64) | uk(2) | |
| member_type | varchar(16) | not null | `HUMAN` / `AGENT`（冗余，便于过滤） |
| user_id | varchar(64) | | 真人冗余字段，便于按用户查会话列表 |
| status | varchar(16) | not null | `ACTIVE` / `REMOVED` |
| joined_at | timestamp | not null | |
| joined_seq | bigint | not null | 加入时会话的 last_seq；`SINCE_JOIN` 时只可见此后的消息 |
| removed_at | timestamp | | |
| pinned | boolean | not null | 个人置顶（二期开放，字段先建） |
| muted | boolean | not null | 个人免打扰（二期开放，字段先建） |
| 【公共字段】 | | | |

索引：`(user_id, status)`（我的会话列表）。

规则（R14）：成员重新加入会话时复用原记录（恢复 `status = 'ACTIVE'`）；若所属会话为 `history_visibility = 'SINCE_JOIN'`，则将 `joined_seq` 与 `im_read_cursor.last_read_seq` 一并重置为当前会话的 `last_seq`。

### 8.3 im_message 消息（按月分区）

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | varchar(64) | PK(1) | 32 位无横线 UUID；主键为 (id, create_time) |
| conversation_id | varchar(64) | not null | |
| seq | bigint | not null | 会话内序号 |
| sender_member_id | varchar(64) | | 系统消息为空 |
| sender_type | varchar(16) | not null | `HUMAN` / `AGENT` / `SYSTEM` / `ASSISTANT`（`ASSISTANT` 为二期 Fast Path 预留，Router 对其固定走 `NONE`，R28） |
| type | varchar(16) | not null | `TEXT` / `MARKDOWN` / `FILE` / `IMAGE` / `CARD` / `SYSTEM` / `AGENT_OUTPUT` |
| interaction_mode | varchar(16) | not null default `'NORMAL'` | 确定性交互意图：`NORMAL`（普通消息）/ `ASIDE`（仅群聊，Stage 0 禁唤 Agent）/ `FAST_ASK`（一期降级按 `NORMAL` 处理，`rule_code=FAST_ASK_DEGRADED`，R28） |
| visibility_scope | varchar(16) | not null default `'CONVERSATION'` | 可见范围：`CONVERSATION`（全会话，一期默认）/ `DIRECTED` / `EPHEMERAL`（为后续耳语与受众隔离预留） |
| agent_readable | boolean | not null default true | 消息写入时取会话 `agents_can_read` 的快照；上下文拼装跳过 `agent_readable = false` 的消息，避免开关切换追溯影响历史（R10） |
| classifications | jsonb | not null default `'[]'` | 数据分级与污点标签集合（一期默认空数组，为后续 RBAC / 个人污点门禁预留） |
| context_refs | jsonb | | 显式引用与溯源预留（`parentMessageIds`、`artifactAnchors`、`decisionIds`） |
| content | jsonb | not null | 按类型的结构（附录 18.6） |
| content_text | text | | 纯文本，用于搜索与摘要 |
| reply_to_message_id | varchar(64) | | 回复 / 引用 |
| causation_type | varchar(16) | | `MESSAGE` / `ACTIVATION` / `TASK` / `TODO` / `FAST_PATH`（`FAST_PATH` 为快问路径预留，R28）：由什么触发 |
| causation_id | varchar(64) | | |
| chain_depth | int | not null default 0 | 人发的消息为 0，Agent 触发的每级 +1 |
| activation_id | varchar(64) | | Agent 消息所属 Activation |
| draft_id | varchar(64) | | `AGENT_OUTPUT` 对应的流式草稿 ID，每个 Activation 新生成，供前端与瞬态流确定性去重收敛（R6） |
| attempt | int | | 关联流式生成尝试序号（从 1 递增），仅用于展示；前端判断迟到流帧只看 `draft_id`（R6） |
| interrupted | boolean | not null | Agent 输出因取消或失败而中断 |
| status | varchar(16) | not null | `NORMAL` / `RECALLED` |
| recalled_at | timestamp | | |
| recalled_by | varchar(64) | | |
| 【公共字段】 | | | |

索引：
- `idx_msg_conv_seq (conversation_id, seq)`：拉取历史与补齐。分区表上无法建立跨分区唯一约束，seq 的唯一性由会话行锁分配保证。
- `idx_msg_activation (activation_id) WHERE activation_id IS NOT NULL`。
- `idx_msg_text_trgm`：content_text 的 trgm GIN 索引（SR-002）。

> **撤回墓碑消息（R4）**：撤回消息时，在同一事务内除将原消息置为 `status = 'RECALLED'` 外，追加一条墓碑消息：`type = 'SYSTEM'`、`interaction_mode = 'ASIDE'`、`content = {"event":"MESSAGE_RECALLED","params":{"messageId":"…","seq":123}}`，占用一个新的 `seq`，确保断线补齐（`SYNC`）必达；WS `PUSH RECALLED` 仅起实时加速作用。

### 8.4 im_message_send_dedup 发送幂等

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | varchar(64) | PK | 32 位无横线 UUID |
| sender_member_id | varchar(64) | uk(1) | |
| client_msg_id | varchar(64) | uk(2) | 客户端生成 |
| message_id | varchar(64) | not null | |
| seq | bigint | not null | |
| conversation_id | varchar(64) | not null | |
| 【公共字段】 | | | |

与消息写入在同一事务。重复发送直接返回已有的 message_id 和 seq；若唯一键命中但 `conversation_id` 不同，返回 409 `COMMON_4092`。MCP `post_message` 未传 `clientMsgId` 时由服务端按 `turn:{activationId}:{conversationId}:{内容哈希}` 生成并写入（R3）。

### 8.5 im_message_mention 结构化 @

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | varchar(64) | PK | 32 位无横线 UUID |
| message_id | varchar(64) | not null | |
| conversation_id | varchar(64) | not null | |
| seq | bigint | not null | 冗余对应消息的会话内序号 `im_message.seq`，避免跨分区回查 `im_message`，支撑「@我」未读数按 seq 准确计算（R8） |
| target_type | varchar(16) | not null | `MEMBER` / `LEADER` / `ALL_HUMANS` |
| target_member_id | varchar(64) | | `MEMBER` 时必填；`LEADER` 写入时解析为当时的 Leader |
| target_user_id | varchar(64) | | 目标为真人时冗余，便于查「@我」 |
| 【公共字段】 | | | |

索引：`(target_user_id, create_time DESC)`；`(message_id)`；`idx_mention_conv_target_seq (conversation_id, target_member_id, seq)`（R8）。`ALL_HUMANS` 写一条记录，「@我」查询时按会话成员展开。

### 8.6 im_read_cursor 已读游标

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | varchar(64) | PK | 32 位无横线 UUID |
| conversation_id | varchar(64) | uk(1) | |
| team_member_id | varchar(64) | uk(2) | |
| last_read_seq | bigint | not null default 0 | |
| last_read_at | timestamp | | |
| 【公共字段】 | | | |

未读数 = `im_conversation.last_seq - last_read_seq`，最多计到 99（> 99 时返回 99 与溢出标记）。

游标推进规则（R9）：
- 发送消息时，同事务将发送者本人的 `last_read_seq` 推进至 `GREATEST(last_read_seq, 新消息 seq)`；
- 成员加入会话时，游标初始化为 `joined_seq`（重新加入且会话为 `SINCE_JOIN` 时按 R14 重置为当前 `last_seq`）；
- 处理客户端 `READ` 上报时，更新为 `LEAST(GREATEST(last_read_seq, 上报值), im_conversation.last_seq)`（防回退、防越界），处理后向本人的其他在线端推送 `UNREAD`。

### 8.7 im_message_task_link 消息与任务关联

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | varchar(64) | PK | 32 位无横线 UUID |
| message_id | varchar(64) | not null | |
| conversation_id | varchar(64) | not null | |
| task_id | varchar(64) | not null | |
| link_type | varchar(16) | not null | `SOURCE`（由消息创建任务）/ `RELATED`（关联已有任务）/ `CARD`（生成任务卡片时同事务写入，便于任务变更反查卡片消息，R12） |
| file_ids | jsonb | | 随消息一起选定的附件（fs_file.id 列表） |
| 【公共字段】 | | | |

索引：`uk_msg_task (message_id, task_id)`；`(task_id)`。源消息撤回后保留 link 记录，查询 `source-messages` 时返回 `RECALLED`（R12）。

---

<a id="d09"></a>
## 9. 路由与防护（rt / gd）

### 9.1 rt_route_decision 路由决策

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | varchar(64) | PK | 32 位无横线 UUID |
| message_id | varchar(64) | not null, unique | 每条消息一个决策 |
| conversation_id | varchar(64) | not null | |
| team_session_id | varchar(64) | not null | |
| path | varchar(16) | not null | `NONE` / `FAST` / `SLOW`；一期只会出现 `NONE`、`SLOW` |
| targets | jsonb | | 被唤醒的成员 ID 列表 |
| rule_code | varchar(64) | | 命中规则，如 `EXPLICIT_MENTION`、`LEADER_DEFAULT`、`HUMAN_CHAT_SILENT`、`FAST_ASK_DEGRADED`（一期 `FAST_ASK` 降级为 `NORMAL` 处理，R28） |
| rule_version | varchar(32) | | |
| reason | varchar(512) | | 可读的决策理由 |
| blocked_by_guard | boolean | not null | 是否被 Guard 拦截 |
| 【公共字段】 | | | |

索引：`(conversation_id, create_time DESC)`。规则补充：`LEADER_DEFAULT` 仅匹配 `sender_type = 'HUMAN'`（R26）；`sender_type = 'ASSISTANT'` 固定走 `NONE`（R28）。

### 9.2 gd_guard_event 防护拦截记录

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | varchar(64) | PK | 32 位无横线 UUID |
| team_session_id | varchar(64) | not null | |
| rule | varchar(32) | not null | `CHAIN_DEPTH` / `ROUND_TRIP` / `SESSION_TURN_LIMIT` / `CONCURRENCY` / `SELF_TRIGGER` |
| action | varchar(16) | not null | `BLOCK` / `WARN` |
| subject | jsonb | not null | 相关成员、消息、阈值与当前值 |
| todo_id | varchar(64) | | 生成的「是否继续」待办 |
| resolved | boolean | not null | 人工确认后置为 true |
| 【公共字段】 | | | |

索引：`(team_session_id, create_time DESC)`。往返次数等计数器放在 Redis 时间窗内，不入库。Router 或 Guard 发现关联任务处于 `paused = true` 或已取消时，拒绝链式唤醒并记录一条 `gd_guard_event`（R27）。

---

<a id="d10"></a>
## 10. Mailbox 与执行（mb）

### 10.1 mb_mailbox_item Agent 待办

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | varchar(64) | PK | 32 位无横线 UUID |
| member_session_id | varchar(64) | not null | |
| team_member_id | varchar(64) | not null | |
| team_session_id | varchar(64) | not null | |
| trigger_type | varchar(32) | not null | `MESSAGE_MENTION` / `LEADER_DEFAULT` / `TASK_ASSIGNED` / `DEPENDENCY_UNLOCKED` / `APPROVAL_RESULT` / `HUMAN_ANSWER` / `ACCEPTANCE_RESULT` / `MANUAL_WAKE` |
| trigger_ref_type | varchar(16) | not null | `MESSAGE` / `TASK` / `TODO` |
| trigger_ref_id | varchar(64) | not null | |
| task_id | varchar(64) | | 关联任务，用于聚合判断 |
| priority | smallint | not null | 0 最高；控制类 0、审批结果 1、普通 5 |
| dedup_key | varchar(256) | not null, unique | 去重键，如 `MSG:{messageId}:{memberId}` |
| mergeable | boolean | not null | 能否与同任务其他待办合并到一个 Turn |
| causation_id | varchar(64) | | |
| chain_depth | int | not null | 链路深度：真人触发为 0；Agent 通过 MCP 发起动作产生的待办为 `activation.chain_depth + 1`；系统超时触发继承来源深度（R25） |
| status | varchar(16) | not null | `READY` / `LEASED` / `DONE` / `SKIPPED` / `FAILED` / `CANCELLED` |
| activation_id | varchar(64) | | 被哪个 Activation 处理 |
| attempt | int | not null default 0 | 已尝试次数 |
| available_at | timestamp | not null | 可领取时间：审批/控制类为 `now()`；普通聊天触发默认加短防抖延迟（`mailbox.debounce.ms`）以合并连发消息；重试退避时推后 |
| result_note | varchar(512) | | |
| 【公共字段】【版本】 | | | |

索引：`idx_mb_ready (member_session_id, priority, create_time) WHERE status = 'READY'`；`(trigger_ref_type, trigger_ref_id)`（撤回消息时取消待办）。

领取与取消规则：
- 领取查询条件必须包含 `status = 'READY' AND available_at <= now()`，按 `(priority, create_time)` 排序（R16）。
- 用户执行 `:cancel`、暂停任务或暂停成员时，在同一事务内将该会话中 `chain_depth > 0` 的 `READY` 待办置为 `CANCELLED`（R27）。

### 10.2 mb_lease 成员会话租约

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | varchar(64) | PK | 32 位无横线 UUID |
| member_session_id | varchar(64) | not null, unique | 每个成员会话一行，保证串行 |
| fencing_token | bigint | not null | 每次成功领取、释放（AckBatch / ReleaseLease）或对账接管时 +1（R18） |
| holder_worker_id | varchar(128) | | 当前持有者；空闲时为空 |
| activation_id | varchar(64) | | |
| expires_at | timestamp | | |
| 【公共字段】 | | | |

领取与 fencing 规则：
- 领取前置条件（R16）：先校验存在满足 `status = 'READY' AND available_at <= now()` 的可领待办；**无到期可领待办时，不递增 `fencing_token`、不占租约、不建 Activation**。若团队并发达到上限，返回 `RESOURCE_EXHAUSTED / MB_4291`，后续由 `mailbox-wake-scan` 重新唤醒。
- 领取 SQL：`UPDATE mb_lease SET fencing_token = fencing_token + 1, holder_worker_id = ?, activation_id = ?, expires_at = ? WHERE member_session_id = ? AND (holder_worker_id IS NULL OR expires_at < now()) RETURNING fencing_token`。
- 统一 fencing 校验条件（R18）：`mb_lease.activation_id = req.activation_id AND fencing_token = req.fencing_token AND holder_worker_id IS NOT NULL`；`RenewLease` 额外要求 `expires_at >= now()`。
- 释放与接管（R18）：`AckBatch`、`ReleaseLease` 与对账接管（`lease-reconcile`）释放租约时，均将 `fencing_token = fencing_token + 1` 并清空 `holder_worker_id` 与 `activation_id`。

### 10.3 mb_activation Activation 投影

权威方为 Worker，Java 保存投影供界面、对账、Guard 使用。

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | varchar(64) | PK | 即 activation_id；32 位无横线 UUID |
| request_id | varchar(128) | not null, unique | 对执行提供方的稳定请求 ID，仅用于去重与追踪（对账改由 `ReportAlive` 判定，R20） |
| member_session_id | varchar(64) | not null | |
| team_member_id | varchar(64) | not null | |
| team_session_id | varchar(64) | not null | |
| task_id | varchar(64) | | |
| provider_code | varchar(32) | not null | |
| provider_session_id | varchar(128) | | |
| fencing_token | bigint | not null | 领取时的 token |
| worker_id | varchar(128) | not null | |
| status | varchar(16) | not null | `CLAIMED` / `SUBMITTED` / `RUNNING` / `SUCCEEDED` / `FAILED` / `CANCELLED` / `YIELDED` / `UNKNOWN`（`CLAIMED` 由 Java 写入，从 `SUBMITTED` 起由 Worker 上报，R19） |
| chain_depth | int | not null default 0 | 本批所领待办 `chain_depth` 的最大值，用于 Agent 经 MCP 发起后续动作时计算 `chain_depth + 1`（R25） |
| draft_id | varchar(64) | | 本次执行在 IM 临时通道中的流式草稿 ID |
| attempt | int | not null default 1 | 本次 Activation 的执行尝试序号 |
| stop_reason | varchar(32) | | ACP stopReason：`end_turn` / `cancelled` / `max_tokens` / `max_turn_requests` / `refusal` |
| yield_kind | varchar(32) | not null default `'NONE'` | 合作式让出语义：`NONE` / `YIELD_CHECKPOINT` / `YIELD_SUSPEND` / `YIELD_WAIT_EVENT`（一期 opencode 默认 `NONE`，为 Harness 零算力等待预留） |
| retryable | boolean | | 失败是否可重试 |
| error_code | varchar(64) | | |
| error_message | varchar(1024) | | |
| final_message_id | varchar(64) | | 落库的正式输出消息 |
| input_tokens | bigint | | |
| output_tokens | bigint | | |
| active_exec_ms | bigint | | 不含人工/事件等待的活跃执行时长（毫秒），用于执行超时与效率核算 |
| wait_duration_ms | bigint | not null default 0 | 等待工具审批、外部依赖或事件的墙钟时长（毫秒），不计入执行超时 |
| claimed_at | timestamp | not null | |
| started_at | timestamp | | |
| ended_at | timestamp | | |
| status_seq | int | not null default 0 | Worker 上报的状态序号，只接受更大的值 |
| 【公共字段】 | | | |

索引：`(member_session_id, claimed_at DESC)`；`(task_id, claimed_at DESC)`；`(status) WHERE status IN ('CLAIMED','SUBMITTED','RUNNING','UNKNOWN')`（对账扫描）。

状态映射与生命周期规则（R7、R19、R20）：

| 外部口径 | 来源文档 / 协议 | DB 对应表示 |
|---|---|---|
| `Pending` | design | 对应 `mb_mailbox_item.status = 'READY'`（尚未创建 `mb_activation`） |
| `WaitingCapacity` | design | 对应并发受限时返回 `RESOURCE_EXHAUSTED / MB_4291`（待办仍为 `READY`，由 `mailbox-wake-scan` 重试） |
| `FAILED_RETRYABLE` | ACP / ack_status | 对应 `mb_activation.status = 'FAILED'` 且 `retryable = true` |
| `WAITING_APPROVAL` | WS / 前端展示 | 派生状态，由该 Activation 存在 `status = 'OPEN'` 的 `TOOL_PERMISSION` 真人待办推导 |

- **CompleteTurn 幂等 CAS（R7）**：先执行 `UPDATE mb_activation SET status = ?, ... WHERE id = ? AND status IN ('CLAIMED','SUBMITTED','RUNNING','UNKNOWN')`；更新 0 行说明已终态，直接返回已有的 `final_message_id`，由该 CAS 保证不重复写入正式消息与用量账本。
- **游标推进（R19）**：`sess_member_session.consumed_seq` 仅在 Activation 进入 `SUCCEEDED` 或 `YIELDED` 时推进。
- **对账判定（R20）**：`lease-reconcile` 依据 Worker `ReportAlive`（周期配置 `worker.alive.interval_seconds`，默认 10 秒）判定：租约过期且 Worker 失联或 `running_activation_ids` 不含该 Activation 时，标记为 `FAILED` + `retryable = true`，租约 `fencing_token + 1` 并清空持有者，待办 `attempt + 1` 退避后退回 `READY`；租约过期但 Worker 仍存活时，将其放入 `ReportAliveResponse.activation_ids_to_abort`。

### 10.4 mb_activation_item 批次关系

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | varchar(64) | PK | 32 位无横线 UUID |
| activation_id | varchar(64) | uk(1) | |
| mailbox_item_id | varchar(64) | uk(2) | |
| ack_status | varchar(16) | | Worker 确认结果：`DONE` / `SKIPPED` / `FAILED_RETRYABLE` / `FAILED` |
| acked_at | timestamp | | |
| 【公共字段】 | | | |

---

<a id="d11"></a>
## 11. 任务（task）

### 11.1 task_task 任务

根任务与子任务共用一张表。

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | varchar(64) | PK | 32 位无横线 UUID |
| team_id | varchar(64) | not null | |
| team_session_id | varchar(64) | not null | |
| root_id | varchar(64) | not null | 根任务为自身 ID |
| parent_id | varchar(64) | | 根任务为空 |
| depth | smallint | not null | 根任务为 0 |
| title | varchar(256) | not null | |
| description | text | | |
| completion_criteria | text | | 完成条件 |
| status | varchar(32) | not null | `NOT_STARTED` / `RUNNING` / `BLOCKED` / `PENDING_APPROVAL` / `PENDING_ACCEPTANCE` / `COMPLETED` / `FAILED` / `CANCELLED` |
| paused | boolean | not null | 暂停是叠加在状态上的控制标记 |
| paused_at | timestamp | | |
| blocked_reason | varchar(512) | | |
| priority | varchar(16) | not null | `URGENT` / `HIGH` / `MEDIUM` / `LOW` |
| creator_member_id | varchar(64) | not null | |
| business_owner_member_id | varchar(64) | | 业务负责人（根任务必填） |
| assignee_member_id | varchar(64) | | 当前执行者，认领用 CAS 修改 |
| acceptor_member_id | varchar(64) | | 验收人 |
| acceptance_mode | varchar(16) | not null | 一期：`SELF`（提交即完成）/ `MANUAL`（人工验收） |
| due_at | timestamp | | |
| started_at | timestamp | | |
| completed_at | timestamp | | 进入终态的时间 |
| current_round | int | not null default 1 | 当前返工轮次 |
| conversation_id | varchar(64) | | 根任务的任务会话 |
| workspace_id | varchar(64) | | 根任务的 Task Workspace |
| archived | boolean | not null | |
| archived_at | timestamp | | |
| 【公共字段】【版本】 | | | |

约束与索引：
- `ck_root`：`(parent_id IS NULL AND depth = 0 AND root_id = id) OR (parent_id IS NOT NULL AND depth > 0)`。
- `(team_id, status) WHERE is_delete = 0 AND archived = false`：团队看板。
- `(root_id)`：加载任务图。
- `(assignee_member_id, status)`；`(acceptor_member_id, status)`；`(business_owner_member_id, status)`：我的任务。
- `idx_task_title_trgm`：title 的 trgm GIN（SR-003）。

认领（TK-021）：`UPDATE task_task SET assignee_member_id = ?, version = version + 1 WHERE id = ? AND assignee_member_id IS NULL AND version = ?`。

### 11.2 task_dependency 任务依赖

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | varchar(64) | PK | 32 位无横线 UUID |
| root_id | varchar(64) | not null | 同一任务图内才能建依赖 |
| upstream_task_id | varchar(64) | not null | 前置任务 |
| downstream_task_id | varchar(64) | not null | 后置任务 |
| 【公共字段】 | | | |

约束：`uk_dep (upstream_task_id, downstream_task_id)`；`ck_not_self (upstream_task_id <> downstream_task_id)`。无环校验在事务中进行：先对根任务行加 `FOR UPDATE`，再做深度优先检查。

### 11.3 task_change_log 任务变更历史

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | varchar(64) | PK | 32 位无横线 UUID |
| task_id | varchar(64) | not null | |
| root_id | varchar(64) | not null | |
| operation | varchar(32) | not null | `CREATE` / `UPDATE` / `ASSIGN` / `CLAIM` / `UNCLAIM` / `STATUS` / `DEPENDENCY_ADD` / `DEPENDENCY_REMOVE` / `DELETE` / `ARCHIVE` / `PAUSE` / `RESUME` |
| changes | jsonb | not null | `[{field, from, to}]` |
| actor_id | varchar(64) | | |
| actor_type | varchar(16) | not null | `USER` / `AGENT` / `SYSTEM` |
| source | varchar(16) | not null | `WEB` / `MCP` / `RULE` |
| activation_id | varchar(64) | | Agent 操作时 |
| 【公共字段】 | | | |

索引：`(task_id, create_time DESC)`。

### 11.4 task_acceptance_record 验收记录

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | varchar(64) | PK | 32 位无横线 UUID |
| task_id | varchar(64) | not null | |
| round | int | not null | 返工轮次 |
| purpose | varchar(32) | not null | 一期固定 `DELIVERY` |
| method | varchar(16) | not null | `SELF` / `MANUAL` |
| artifact_version_ids | jsonb | not null | 提交时绑定的产物版本列表 |
| input_hash | varchar(64) | not null | 产物版本列表的哈希 |
| submitted_by_member_id | varchar(64) | not null | |
| submit_note | text | | |
| status | varchar(16) | not null | `PENDING` / `PASSED` / `REJECTED` / `SUPERSEDED` |
| reason | text | | 驳回原因与返工要求 |
| decided_by | varchar(64) | | |
| decided_at | timestamp | | |
| todo_id | varchar(64) | | 人工验收待办 |
| 【公共字段】【版本】 | | | |

约束：`uk_acceptance (task_id, input_hash, purpose, round)`：同一版本同一轮只有一条记录。

### 11.5 task_decision 决策记录（轻量活共识黑板）

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | varchar(64) | PK | 32 位无横线 UUID |
| task_id | varchar(64) | not null | |
| team_session_id | varchar(64) | not null | |
| kind | varchar(24) | not null default `'DECISION'` | 条目类型：`GOAL`（目标）/ `DECISION`（拍板结论）/ `CONSTRAINT`（硬约束）/ `OPEN_CONFLICT`（待裁决冲突） |
| status | varchar(16) | not null default `'ACTIVE'` | 生命周期：`PROPOSED` / `ACTIVE` / `SUPERSEDED` |
| human_verified | boolean | not null default false | 真人确认或手动编辑后置 true；**Agent 禁止静默覆写，存在分歧只能新增 `OPEN_CONFLICT`** |
| title | varchar(256) | not null | |
| content | text | not null | 决策或约束内容 |
| reason | text | | |
| evidence | jsonb | | 证据：消息 ID、产物版本 ID、链接 |
| decided_by_member_id | varchar(64) | not null | |
| source_message_id | varchar(64) | | 主来源消息（兼容单条溯源） |
| source_message_ids | jsonb | | 多消息溯源 ID 列表 |
| 【公共字段】【版本】 | | | |

索引：`(task_id, status, create_time DESC)`。

---

<a id="d12"></a>
## 12. 待办与审批（ap）

### 12.1 ap_human_todo 真人待办

所有「需要某个人做一次决定或提供信息」的事项共用此表。

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | varchar(64) | PK | 32 位无横线 UUID |
| kind | varchar(32) | not null | `APPROVAL` / `ACCEPTANCE` / `QUESTION` / `GUARD_CONFIRM` / `TOOL_PERMISSION` |
| title | varchar(256) | not null | |
| content | jsonb | not null | 待办详情，结构随 kind 不同（附录 18.7） |
| team_id | varchar(64) | not null | |
| team_session_id | varchar(64) | | |
| task_id | varchar(64) | | |
| target_type | varchar(32) | | 决定针对的对象：`TASK` / `ACCEPTANCE_RECORD` / `PERMISSION_DECISION` / `GUARD_EVENT` |
| target_id | varchar(64) | | |
| target_version | int | | 发起时目标对象的版本，用于识别过期待办 |
| requested_by_member_id | varchar(64) | | 发起者（人或 Agent） |
| activation_id | varchar(64) | | Agent 发起时 |
| assignee_user_id | varchar(64) | not null | 处理人 |
| escalate_to_user_id | varchar(64) | | 升级人 |
| due_at | timestamp | | |
| escalated_at | timestamp | | |
| status | varchar(16) | not null | `OPEN` / `DECIDED` / `EXPIRED` / `VOIDED` |
| decision | varchar(16) | | `APPROVE` / `REJECT` / `ANSWERED` / `CONTINUE` / `STOP` / `ALLOW_ONCE` / `ALLOW_ALWAYS` / `REJECT_ONCE` / `REJECT_ALWAYS` |
| decision_comment | text | | 意见或答复内容 |
| decided_by | varchar(64) | | |
| decided_at | timestamp | | |
| decided_via | varchar(16) | | `WORKBENCH` / `IM_CARD` / `SYSTEM` |
| void_reason | varchar(256) | | 作废原因（来源任务取消、版本变化、`ACTIVATION_ENDED`——Activation 进入终态时同事务作废其 OPEN 权限待办，对已作废待办执行 `:decide` 返回 `TODO_4221`，R21） |
| card_message_id | varchar(64) | | 群聊中的卡片消息 |
| read_at | timestamp | | 已读只改变通知状态 |
| 【公共字段】【版本】 | | | |

索引：`idx_todo_assignee_open (assignee_user_id, due_at) WHERE status = 'OPEN'`；`(task_id)`；`(target_type, target_id)`。

唯一决定：`UPDATE ap_human_todo SET status = 'DECIDED', … , version = version + 1 WHERE id = ? AND status = 'OPEN' AND version = ?`。

---

<a id="d13"></a>
## 13. 文件、Workspace 与产物（fs / ws）

### 13.1 fs_file 文件引用

文件内容存放在公司文件管理服务，Teams 只保存引用与权限归属。上传人即公共字段 `create_by`。

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | varchar(64) | PK | 32 位无横线 UUID |
| file_service_id | varchar(128) | not null | 文件管理服务中的文件 ID |
| name | varchar(256) | not null | |
| size_bytes | bigint | not null | |
| mime_type | varchar(128) | | |
| sha256 | varchar(64) | | |
| scope_type | varchar(16) | not null | `MESSAGE` / `TEAM` / `TASK`：权限归属 |
| scope_id | varchar(64) | not null | 会话 ID / 团队 ID / 任务 ID |
| status | varchar(16) | not null | `UPLOADING` / `READY` / `FAILED` |
| 【公共字段】 | | | |

索引：`(scope_type, scope_id)`；`uk_fs_service (file_service_id)`。

### 13.2 ws_workspace Workspace

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | varchar(64) | PK | 32 位无横线 UUID |
| type | varchar(16) | not null | `TEAM` / `TASK` |
| team_id | varchar(64) | not null | |
| task_id | varchar(64) | | `TASK` 时为根任务 ID |
| root_path | varchar(512) | not null | 共享文件系统中的相对根路径 |
| status | varchar(16) | not null | `ACTIVE` / `ARCHIVED` |
| archived_at | timestamp | | |
| 【公共字段】 | | | |

索引：`uk_ws_team (team_id) WHERE type = 'TEAM'`；`uk_ws_task (task_id) WHERE task_id IS NOT NULL`。

### 13.3 ws_path_grant Workspace 路径写入授权

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | varchar(64) | PK | 32 位无横线 UUID |
| workspace_id | varchar(64) | not null | |
| team_member_id | varchar(64) | not null | |
| path_prefix | varchar(512) | not null | 相对路径前缀；`/` 表示整个 Workspace |
| access | varchar(8) | not null | `RO` / `RW` |
| 【公共字段】 | | | |

索引：`uk_path_grant (workspace_id, team_member_id, path_prefix)`。默认规则：Task Workspace 中每个 Agent 成员对 `/members/{memberId}/` 读写，对其余路径只读；人对全部路径读写。挂载时由 Worker 按此授权设置目录。

### 13.4 ws_file_lock 文件锁

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | varchar(64) | PK | 32 位无横线 UUID |
| workspace_id | varchar(64) | not null | |
| rel_path | varchar(1024) | not null | |
| holder_member_id | varchar(64) | not null | |
| activation_id | varchar(64) | | |
| fencing_token | bigint | not null | 每次获取锁时递增 |
| expires_at | timestamp | not null | 租约到期时间 |
| status | varchar(16) | not null | `HELD` / `RELEASED` / `EXPIRED` / `FORCE_RELEASED` |
| released_at | timestamp | | |
| released_by | varchar(64) | | 强制释放时的管理员 |
| 【公共字段】 | | | |

索引：`uk_file_lock_held (workspace_id, rel_path) WHERE status = 'HELD'`。

### 13.5 ws_artifact 产物

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | varchar(64) | PK | 32 位无横线 UUID |
| team_id | varchar(64) | not null | |
| task_id | varchar(64) | not null | 所属任务（可以是子任务） |
| root_task_id | varchar(64) | not null | |
| name | varchar(256) | not null | |
| description | text | | |
| visibility | varchar(16) | not null | `TASK_MEMBERS` / `TEAM` |
| latest_version_no | int | not null | |
| created_by_member_id | varchar(64) | not null | |
| 【公共字段】【版本】 | | | |

索引：`(task_id)`；`(root_task_id)`；`uk_artifact_name (task_id, name) WHERE is_delete = 0`。

### 13.6 ws_artifact_version 产物版本

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | varchar(64) | PK | 32 位无横线 UUID |
| artifact_id | varchar(64) | not null, FK | |
| version_no | int | not null | |
| source_path | varchar(1024) | | 来源于 Workspace 的路径 |
| file_service_id | varchar(128) | not null | publishArtifact 返回的文件引用 |
| content_hash | varchar(64) | not null | sha256 |
| size_bytes | bigint | not null | |
| mime_type | varchar(128) | | |
| note | text | | 版本说明 |
| status | varchar(16) | not null | `PUBLISHED` / `ACCEPTED` / `REJECTED` |
| published_by_member_id | varchar(64) | not null | |
| activation_id | varchar(64) | | |
| idempotency_key | varchar(128) | | 发布幂等键 |
| 【公共字段】 | | | |

索引：`uk_artifact_version (artifact_id, version_no)`；`uk_artifact_publish_idem (artifact_id, idempotency_key) WHERE idempotency_key IS NOT NULL`。版本内容不可修改，只有 `status` 可随验收结论变化。

---

<a id="d14"></a>
## 14. 上下文（ctx）

### 14.1 ctx_conversation_summary 会话分段摘要

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | varchar(64) | PK | 32 位无横线 UUID |
| conversation_id | varchar(64) | not null | |
| from_seq | bigint | not null | |
| to_seq | bigint | not null | |
| summary | text | not null | |
| model | varchar(128) | | 生成摘要的模型 |
| superseded | boolean | not null | 被更大范围的摘要替代 |
| 【公共字段】 | | | |

索引：`(conversation_id, to_seq DESC) WHERE superseded = false`。

共享上下文查询（CX-001）由任务、决策、产物、摘要组合读取，不单独建表。

---

<a id="d15"></a>
## 15. 事件、通知、用量（evt / nt / bg）

### 15.1 evt_event_store 领域事件存储（按月分区）

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | varchar(64) | PK(1) | 即 event_id；32 位无横线 UUID；主键为 (id, create_time) |
| type | varchar(64) | not null | 如 `task.status_changed`、`message.created` |
| schema_version | smallint | not null | |
| aggregate_type | varchar(32) | not null | |
| aggregate_id | varchar(64) | not null | |
| aggregate_version | int | | |
| team_id | varchar(64) | | |
| team_session_id | varchar(64) | | |
| task_id | varchar(64) | | |
| actor_id | varchar(64) | | |
| actor_type | varchar(16) | | |
| payload | jsonb | not null | |
| causation_id | varchar(64) | | |
| correlation_id | varchar(64) | | |
| trace_id | varchar(64) | | |
| 【公共字段】 | | | |

索引：`(task_id, create_time DESC)`；`(team_session_id, create_time DESC)`；`(aggregate_type, aggregate_id, create_time)`。

### 15.2 nt_notification 站内通知

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | varchar(64) | PK | 32 位无横线 UUID |
| user_id | varchar(64) | not null | 接收人 |
| type | varchar(32) | not null | `TODO_ASSIGNED` / `TODO_DUE_SOON` / `TODO_ESCALATED` / `MENTIONED` / `TASK_ASSIGNED` / `TASK_STATUS` / `ACCEPTANCE_RESULT` / `MEMBER_CHANGED` / `GUARD_BLOCKED` |
| title | varchar(256) | not null | |
| body | varchar(1024) | | |
| ref_type | varchar(32) | | `TODO` / `MESSAGE` / `TASK` / `TEAM` |
| ref_id | varchar(64) | | |
| link | varchar(512) | | 前端跳转路径 |
| read_at | timestamp | | |
| 【公共字段】 | | | |

索引：`(user_id, create_time DESC)`；`(user_id) WHERE read_at IS NULL`。保留 180 天。

### 15.3 bg_usage_ledger 用量账本（按月分区）

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | varchar(64) | PK(1) | 32 位无横线 UUID；主键为 (id, create_time) |
| team_id | varchar(64) | not null | |
| team_session_id | varchar(64) | | |
| task_id | varchar(64) | | |
| root_task_id | varchar(64) | | |
| team_member_id | varchar(64) | | |
| activation_id | varchar(64) | | |
| kind | varchar(16) | not null | `TURN` / `SUMMARY` |
| model | varchar(128) | | |
| input_tokens | bigint | not null default 0 | |
| output_tokens | bigint | not null default 0 | |
| duration_ms | bigint | | 总耗时（毫秒） |
| active_exec_ms | bigint | | 不含人工/事件等待的活跃执行时长（毫秒）；因 budget 模块不可跨模块 JOIN `mb_activation` 故冗余落账（`cached_tokens` 延至二期，R7） |
| 【公共字段】 | | | |

索引：`(root_task_id, create_time)`；`(team_id, create_time)`；`idx_usage_activation (activation_id, kind, create_time) WHERE activation_id IS NOT NULL`（普通索引；防重复记账改由 `CompleteTurn` 对 `mb_activation` 的状态 CAS 保证，R7）。

---

<a id="d16"></a>
## 16. 系统、审计与运维（sys / audit / ops）

### 16.1 sys_config 系统配置

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | varchar(64) | PK | 32 位无横线 UUID |
| key | varchar(128) | not null, unique | 如 `im.recall.window_seconds`、`guard.default`、`file.max_size_mb`、`todo.permission.timeout_seconds` |
| value | jsonb | not null | |
| description | varchar(256) | | |
| version | int4 | not null default 0 | |
| 【公共字段】 | | | |

一期初始化的配置项见附录 18.8。

### 16.2 audit_log 审计日志（按月分区）

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | varchar(64) | PK(1) | 32 位无横线 UUID；主键为 (id, create_time) |
| actor_id | varchar(64) | | |
| actor_type | varchar(16) | not null | `USER` / `AGENT` / `SYSTEM` |
| actor_name | varchar(64) | | 冗余，便于查询展示 |
| action | varchar(64) | not null | 如 `team.member.remove`、`todo.decide`、`message.recall`、`lease.force_release` |
| resource_type | varchar(32) | not null | |
| resource_id | varchar(64) | | |
| team_id | varchar(64) | | |
| summary | varchar(1024) | | 变更摘要（已脱敏） |
| client_ip | varchar(64) | | |
| source | varchar(16) | not null | `WEB` / `MCP` / `GRPC` / `SYSTEM` |
| trace_id | varchar(64) | | |
| result | varchar(16) | not null | `SUCCESS` / `DENIED` / `FAILED` |
| 【公共字段】 | | | |

索引：`(actor_id, create_time DESC)`；`(resource_type, resource_id, create_time DESC)`；`(action, create_time DESC)`。审计日志只追加，保留期待定（见第 19 章）。

### 16.3 ops_dead_letter 死信记录

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | varchar(64) | PK | 32 位无横线 UUID |
| consumer | varchar(64) | not null | 消费者名称 |
| topic | varchar(128) | not null | |
| partition_no | int | not null | |
| offset_no | bigint | not null | |
| message_key | varchar(256) | | |
| event_id | varchar(64) | | |
| payload | jsonb | | |
| error_message | text | | |
| attempts | int | not null | |
| status | varchar(16) | not null | `NEW` / `REPLAYED` / `IGNORED`（一期只有 `NEW`，处理功能在二期） |
| handled_by | varchar(64) | | |
| handled_at | timestamp | | |
| 【公共字段】 | | | |

索引：`uk_dlt (topic, partition_no, offset_no)`；`(status, create_time DESC)`。

---

<a id="d17"></a>
## 17. 平台基础表

### 17.1 outbox_event

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | varchar(64) | PK | 即 event_id；32 位无横线 UUID |
| topic | varchar(128) | not null | Kafka topic |
| partition_key | varchar(128) | not null | 如 conversationId、rootTaskId、memberSessionId |
| event_type | varchar(64) | not null | |
| payload | jsonb | not null | 事件信封（附录 18.9） |
| headers | jsonb | | traceparent 等 |
| status | varchar(16) | not null | `NEW` / `PUBLISHED` / `FAILED` |
| attempts | int | not null default 0 | |
| next_retry_at | timestamp | | |
| published_at | timestamp | | |
| 【公共字段】 | | | |

索引：`idx_outbox_pending (create_time) WHERE status = 'NEW'`。已发布记录保留 7 天。

### 17.2 inbox_record

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | varchar(64) | PK | 32 位无横线 UUID |
| consumer | varchar(64) | uk(1) | |
| event_id | varchar(64) | uk(2) | |
| processed_at | timestamp | not null | 保留 30 天 |
| 【公共字段】 | | | |

### 17.3 idempotency_record

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | varchar(64) | PK | 32 位无横线 UUID |
| idem_key | varchar(128) | uk(1) | 请求头 `Idempotency-Key` |
| principal_id | varchar(64) | uk(2) | 调用者 |
| request_hash | varchar(64) | not null | 同一键不同请求体时报错 |
| status | varchar(16) | not null | `PROCESSING` / `DONE` |
| response_code | int | | |
| response_body | jsonb | | |
| expires_at | timestamp | not null | 默认 24 小时 |
| 【公共字段】 | | | |

### 17.4 shedlock

使用 ShedLock 官方表结构：`name varchar(64) PK, lock_until timestamp, locked_at timestamp, locked_by varchar(255)`。

### 17.5 scheduled_tasks

使用 db-scheduler 官方表结构（task_name、task_instance、task_data、execution_time、picked、picked_by、last_success、last_failure、consecutive_failures、last_heartbeat、version）。一期使用的定时任务：

| 任务 | 说明 |
|---|---|
| `todo-due-remind` / `todo-escalate` | 待办到期提醒与升级（TD-006） |
| `permission-todo-timeout` | 工具权限待办超时默认拒绝（AG-065） |
| `lease-reconcile` | 租约过期与 UNKNOWN Activation 对账，依据 Worker `ReportAlive` 判定（AG-047，R20） |
| `mailbox-wake-scan` | 周期扫描（默认每 1 秒，`mailbox.wake_scan.interval_ms`）满足 `status = 'READY' AND available_at <= now()` 且无有效租约的成员会话，写入 outbox `mailbox.ready`，统一覆盖防抖、退避、释放、对账退回与并发拒绝后的唤醒（R16） |
| `file-lock-expire` | 文件锁过期 |
| `partition-maintain` | 提前创建下月分区 |
| `cleanup` | Outbox / Inbox / 幂等 / 发送去重记录清理 |
| `summary-build` | 会话增量摘要（CX-002） |

### 17.6 event_publication（R32）

使用 Spring Modulith 官方事件发布注册表结构（第三方框架自有表，见 §0.2 例外说明，不套用公共字段）：`id uuid PK, listener_id text not null, event_type text not null, serialized_event text not null, publication_date timestamptz not null, completion_date timestamptz, status text, completion_attempts int, last_resubmission_date timestamptz`。索引：`event_publication_serialized_event_hash_idx`（hash on `serialized_event`）、`event_publication_by_completion_date_idx (completion_date)`。

---

<a id="d18"></a>
## 18. 附录：JSON 字段结构

### 18.1 团队版本 / 运行快照 `snapshot`

```json
{
  "team": { "id": "…", "name": "接口改造小组", "projectId": "…" },
  "collabDefinitionVersionId": "…",
  "members": [
    { "memberId": "…", "type": "HUMAN", "userId": "…", "displayName": "张三",
      "teamRole": "ADMIN", "isLeader": false, "responsibility": "需求确认与验收" },
    { "memberId": "…", "type": "AGENT", "agentDefinitionId": "…", "agentDefinitionVersionNo": 3,
      "displayName": "开发 A", "teamRole": "MEMBER", "isLeader": true, "responsibility": "拆分任务并实现接口" }
  ]
}
```

### 18.2 工具权限策略 `tool_policy`

```json
{
  "default": "ask",
  "rules": [
    { "tool": "edit", "decision": "allow" },
    { "tool": "bash", "pattern": "git status*", "decision": "allow" },
    { "tool": "bash", "pattern": "rm -rf*", "decision": "deny" },
    { "tool": "bash", "decision": "ask" },
    { "tool": "webfetch", "decision": "deny" }
  ]
}
```

`decision` 取值：`allow` / `ask` / `deny`。规则自上而下匹配第一条。

### 18.3 响应策略 `response_policy`（内置默认）

```json
{
  "mode": "CONSERVATIVE",
  "defaultResponseMode": "LEADER_MANAGED",
  "leaderDefaultResponder": true,
  "humanChatSilent": true,
  "debounceMs": 2000,
  "agentMayInitiate": false,
  "allHumansWakesAgents": false
}
```

含义：Stage 0 先按消息 `interaction_mode`（`ASIDE` 必拦截）与会话 `response_mode`（`HUMAN_DISCUSSION` 静默）做确定性分流；显式 `@` 的 Agent 必然唤醒；在 `LEADER_MANAGED` 任务会话中没有 `@` 任何人且为 `NORMAL` 消息时，由 Leader 默认响应并在 `debounceMs` 内合并连发消息；`@全体真人` 不唤醒 Agent。

### 18.4 防护参数 `guard_policy`

```json
{
  "maxChainDepth": 8,
  "roundTrip": { "windowSeconds": 600, "maxRoundTrips": 6 },
  "maxAgentTurnsPerSession": 200,
  "maxConcurrentTurnsPerTeam": 5
}
```

### 18.5 自治权限 `autonomy_policy`（内置默认）

```json
{
  "createSubtask": ["LEADER", "ADMIN", "OWNER", "HUMAN_MEMBER"],
  "assignTask": ["LEADER", "ADMIN", "OWNER"],
  "claimTask": ["ANY_MEMBER"],
  "editDependency": ["LEADER", "ADMIN", "OWNER"]
}
```

### 18.6 消息内容 `content`

| type | 结构 |
|---|---|
| `TEXT` | `{ "text": "…" }` |
| `MARKDOWN` | `{ "markdown": "…" }` |
| `FILE` / `IMAGE` | `{ "fileId": "…", "name": "…", "size": 1024, "mimeType": "…", "caption": "…" }` |
| `CARD` | `{ "cardType": "TASK" \| "TODO" \| "ARTIFACT" \| "ACCEPTANCE", "refId": "…", "snapshot": { … } }`；snapshot 只用于首屏展示，客户端按 refId 拉取最新状态 |
| `SYSTEM` | `{ "event": "MEMBER_JOINED" \| "MEMBER_REMOVED" \| "RENAMED" \| "TASK_STATUS" \| "ARCHIVED" \| "GUARD_BLOCKED" \| "MESSAGE_RECALLED" …, "params": { … }, "text": "…" }`（`MESSAGE_RECALLED` 墓碑消息见 §8.3，R4） |
| `AGENT_OUTPUT` | `{ "markdown": "…", "draftId": "…", "attempt": 1, "toolCalls": [ { "id": "…", "title": "…", "status": "completed" } ], "stopReason": "end_turn" }` |

### 18.7 待办内容 `ap_human_todo.content`

| kind | 结构 |
|---|---|
| `APPROVAL` | `{ "action": "…", "scope": "…", "reason": "…" }` |
| `ACCEPTANCE` | `{ "acceptanceRecordId": "…", "artifactVersions": [ … ], "submitNote": "…" }` |
| `QUESTION` | `{ "question": "…", "options": ["…"] }`（options 可选） |
| `GUARD_CONFIRM` | `{ "guardEventId": "…", "rule": "ROUND_TRIP", "detail": "…" }` |
| `TOOL_PERMISSION` | `{ "permissionDecisionId": "…", "tool": "bash", "title": "…", "argsDigest": "…", "options": ["ALLOW_ONCE","ALLOW_ALWAYS","REJECT_ONCE","REJECT_ALWAYS"] }` |

### 18.8 一期初始化配置 `sys_config`

| key | 默认值 |
|---|---|
| `im.recall.window_seconds` | `120` |
| `im.message.max_length` | `20000` |
| `file.max_size_mb` | `200` |
| `guard.default` | 同 18.4 |
| `todo.permission.timeout_seconds` | `600` |
| `todo.default_due_hours` | `24` |
| `mailbox.lease.ttl_seconds` | `60` |
| `mailbox.debounce.ms` | `2000` |
| `mailbox.wake_scan.interval_ms` | `1000`（R16） |
| `worker.alive.interval_seconds` | `10`（R20） |
| `agent.session.idle_reclaim_seconds` | `900` |

### 18.9 事件信封（outbox 与 Kafka 消息体）

```json
{
  "eventId": "…", "type": "message.created", "schemaVersion": 1,
  "occurredAt": "2027-01-10T16:00:00.000+08:00",
  "aggregateType": "MESSAGE", "aggregateId": "…", "aggregateVersion": 1,
  "causationId": "…", "correlationId": "…",
  "data": { … }
}
```

---

<a id="d19"></a>
## 19. 待评审事项

| 编号 | 事项 | 当前处理 |
|---|---|---|
| S1 | 审计日志、消息、事件的在线保留期 | 暂按消息与事件 12 个月、审计 3 年设计分区；需要合规确认 |
| S2 | 新成员历史可见性 | `TASK_THREAD` 默认 `ALL`，`TEAM_CHANNEL` 默认 `SINCE_JOIN`；待产品确认 |
| S3 | 中文搜索 | 一期用 pg_trgm 模糊匹配；如果需要分词检索，需引入中文分词扩展或二期上 OpenSearch |
| S4 | 部门信息 | 一期只存部门名称文本；如需按部门授权，再增加组织架构表 |
| S5 | 任务优先级取值 | 暂用四档 `URGENT/HIGH/MEDIUM/LOW` |
| S6 | 32 位随机 UUID 对大表写入性能的影响 | 已确认使用；大表（消息、事件、审计）的查询与分页都走 `create_time` / `seq` 索引，不依赖主键顺序。压测时关注主键索引膨胀 |
