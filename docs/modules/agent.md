# Agent 定义与工具权限策略模块文档（`agent`）

> 本文档说明 `teams-app` 中 `com.cimi.teams.agent`（Agent 白名单注册、版本管理、执行提供方管理、工具权限策略求值、会话级记住规则与权限决策记录）业务模块的职责边界、六边形分层架构、Flyway 表结构、对外 `AgentFacade` 契约、REST 接口及单元测试覆盖情况。
> 架构与接口权威来源：[一期数据库表结构](../architecture/java/phase1-db-schema.md)（§0.2、§5、§18.2）、[OpenCode ACP 接入设计](../architecture/java/agent-access-opencode-acp.md)（§4、§5）、[一期对外接口文档](../architecture/java/phase1-api.md)（§5、§18.2）与 [功能清单](../architecture/java/backend-java-features.md)（AG-060 ~ 062、064 ~ 067、069、AD-006）。

---

## 1. 功能总览

| 编号 | 功能 | 核心业务规则 |
|---|---|---|
| AG-060 / AD-006 | Agent 定义与白名单管理 | 新增、编辑、复制、启用/停用 Agent 定义；普通用户仅可见 `ACTIVE` 白名单，管理员可管理全部状态；停用后禁止新加入团队且不再唤醒 |
| AG-061 / AG-064 | 不可变版本管理 | 初始创建自动生成版本 1；修改模型、角色指令、`tool_policy`、额外 MCP 或限额时自动生成递增新版本，旧版本不可修改，支持乐观锁 `expectedVersion` |
| AG-062 | 执行提供方注册 | 预置 `OPENCODE_ACP`（一期启用）与 `CIMI_HARNESS`（V52 声明 yieldSuspend，默认停用，部署兼容 Worker 后由管理员启用），支持查询能力声明与管理员调整状态/配置 |
| AG-065 | 异步工具权限决策（R17 / R21） | 按 `PLATFORM_DENY` → `AGENT_POLICY` → `SESSION_RULE` → `PENDING(HUMAN)` 严格优先级求值；按 `(activation_id, tool_call_id)` 幂等落库 `agt_permission_decision`；支持 `pattern_hint` 落库（R21）与 `getDecisionByTodoId` 周期补查（R17）；Activation 进入终态时同事务将未决记录标为 `VOIDED`（R21） |
| AG-066 | 会话级记住规则 | 人工审批选择 `ALLOW_ALWAYS` / `REJECT_ALWAYS` 或 `rememberInSession=true` 时写入 `agt_session_permission_rule`，仅在当前 `member_session_id` 内生效，支持查看与随时撤销 |

---

## 2. 六边形包结构

```text
com.cimi.teams.agent
├── package-info.java                              # @ApplicationModule(displayName = "Agents")
├── api/                                           # @NamedInterface("api") — 唯一对外可见包
│   ├── package-info.java
│   ├── AgentFacade.java                           # 跨模块门面契约
│   ├── AgentProfileDto.java                       # Agent 定义 + 当前版本配置 DTO
│   ├── AgentVersionDto.java                       # Agent 历史版本 DTO
│   ├── AgentProviderDto.java                      # 执行提供方 DTO
│   ├── EvaluatePermissionCommand.java             # 工具权限求值命令
│   ├── PermissionDecisionDto.java                 # 工具权限决策记录 DTO
│   └── SessionPermissionRuleDto.java              # 会话级记住规则 DTO
├── domain/                                        # 纯 Java 领域层（零 Spring/MyBatis/Kafka 依赖）
│   ├── AgentProviderType.java                     # OPENCODE_ACP / CIMI_HARNESS
│   ├── AgentProfileStatus.java                    # ACTIVE / DISABLED
│   ├── PermissionAction.java                      # ALLOW / ASK / DENY
│   ├── PermissionDecisionStatus.java              # DECIDED / PENDING
│   ├── PermissionDecisionSource.java              # PLATFORM_DENY / AGENT_POLICY / SESSION_RULE / HUMAN / TIMEOUT / VOIDED
│   ├── PermissionDecisionValue.java               # ALLOW_ONCE / ALLOW_ALWAYS / REJECT_ONCE / REJECT_ALWAYS
│   ├── ToolPolicyRule.java                        # 单条工具权限规则值对象
│   ├── ToolPolicy.java                            # 工具权限策略值对象
│   ├── SessionPermissionRule.java                 # 会话级记住规则值对象
│   ├── PermissionEvaluationResult.java            # 求值引擎输出值对象
│   ├── PermissionEvaluatorEngine.java             # 纯领域权限优先级链与通配符/前缀求值引擎
│   └── AgentDomainRules.java                      # 名称/模型/指令/摘要截断/模式提示/乐观锁校验
├── application/                                   # 用例编排与事务边界
│   ├── CreateAgentProfileCommand.java
│   ├── UpdateAgentProfileCommand.java
│   ├── CreateAgentVersionCommand.java
│   └── AgentApplicationService.java               # 实现 AgentFacade 及目录、版本、策略与权限决策用例
├── infrastructure/                                # MyBatis-Plus 持久化层
│   ├── AgentProviderEntity.java                   # agt_provider（继承 BaseEntity + @Version）
│   ├── AgentProviderMapper.java                   # @Mapper
│   ├── AgentDefinitionEntity.java                 # agt_agent_definition（继承 BaseEntity + @Version）
│   ├── AgentDefinitionMapper.java                 # @Mapper
│   ├── AgentDefinitionVersionEntity.java          # agt_agent_definition_version（继承 BaseEntity）
│   ├── AgentDefinitionVersionMapper.java          # @Mapper
│   ├── SessionPermissionRuleEntity.java           # agt_session_permission_rule（继承 BaseEntity）
│   ├── SessionPermissionRuleMapper.java           # @Mapper
│   ├── PermissionDecisionEntity.java              # agt_permission_decision（继承 BaseEntity，含 pattern_hint）
│   └── PermissionDecisionMapper.java              # @Mapper
└── adapter/                                       # REST 入站适配器
    ├── CreateAgentProfileRequest.java
    ├── UpdateAgentProfileRequest.java
    ├── CreateAgentVersionRequest.java
    ├── UpdateAgentPolicyRequest.java
    ├── UpdateAgentProviderRequest.java
    └── AgentProfileController.java                # @ConditionalOnTeamsRole(TeamsRole.API)
```

---

## 3. 数据库表结构（`V7__agent_tables.sql`）

脚本位置：`cimiteam-controller/teams-app/src/main/resources/db/migration/V7__agent_tables.sql`。

全部 5 张表均包含完整 6 个公共字段（`id`、`is_delete`、`create_by`、`create_time`、`update_by`、`update_time`），所有逻辑删除唯一索引均带 `WHERE is_delete = 0`。

| 表名 | 关键业务字段 | 索引与约束 |
|---|---|---|
| `agt_provider` | `code`、`name`、`status`、`capabilities`（jsonb）、`config`（jsonb）、`version` | `uk_agt_provider_code (code) WHERE is_delete = 0`；幂等预置 `OPENCODE_ACP`（`ACTIVE`）与 `CIMI_HARNESS`（`DISABLED`） |
| `agt_agent_definition` | `name`、`description`、`avatar_url`、`provider_code`、`status`、`current_version_no`、`version` | `uk_agt_agent_definition_name (name) WHERE is_delete = 0`、`idx_agt_agent_definition_status (status) WHERE is_delete = 0` |
| `agt_agent_definition_version` | `definition_id`（FK → `agt_agent_definition.id`）、`version_no`、`model`、`instructions`、`tool_policy`（jsonb）、`extra_mcp_servers`（jsonb）、`limits`（jsonb）、`auto_post_output`、`change_note` | `uk_agent_def_version (definition_id, version_no) WHERE is_delete = 0` |
| `agt_session_permission_rule` | `member_session_id`、`tool_kind`、`pattern`、`decision`、`source_todo_id`、`revoked_at`、`revoked_by` | `idx_agt_session_perm_rule_active (member_session_id) WHERE revoked_at IS NULL AND is_delete = 0` |
| `agt_permission_decision` | `activation_id`、`member_session_id`、`tool_call_id`、`tool_kind`、`tool_title`、`args_digest`、`pattern_hint`（R21）、`decision`、`source`（含 `VOIDED`，R21）、`todo_id`、`decided_by`、`requested_at`、`decided_at` | `uk_perm_decision (activation_id, tool_call_id) WHERE is_delete = 0`、`idx_agt_perm_decision_todo (todo_id)`、`idx_agt_perm_decision_activation_pending (activation_id)` |

---

## 4. 权限决策优先级链（`PermissionEvaluatorEngine`）

```mermaid
flowchart LR
    Req["工具调用请求<br/>(toolKind, targetText)"] --> P1{"1. 平台硬拒绝<br/>PLATFORM_DENY"}
    P1 -- 命中 --> R1["DECIDED(REJECT_ONCE)<br/>source=PLATFORM_DENY"]
    P1 -- 未命中 --> P2{"2. Agent tool_policy<br/>自上而下首条命中 / default"}
    P2 -- DENY --> R2["DECIDED(REJECT_ONCE)<br/>source=AGENT_POLICY"]
    P2 -- ALLOW --> R3["DECIDED(ALLOW_ONCE)<br/>source=AGENT_POLICY"]
    P2 -- ASK --> P3{"3. 会话级记住规则<br/>SESSION_RULE"}
    P3 -- 命中 --> R4["DECIDED(ALLOW/REJECT_ALWAYS)<br/>source=SESSION_RULE"]
    P3 -- 未命中 --> R5["PENDING<br/>生成真人待办票据"]
```

- **不可逆覆盖规则**：`PLATFORM_DENY` 不可被 `AGENT_POLICY` 或 `SESSION_RULE` 覆盖；`AGENT_POLICY` 的 `DENY` 不可被 `SESSION_RULE` 覆盖。
- **模式匹配语义**：规则 `pattern` 为空或 `*` 时匹配该工具全部调用；含 `*` 时执行通配符（glob）匹配；不含 `*` 时执行命令/路径前缀匹配。

---

## 5. 对外契约（`AgentFacade`）

| 方法 | 说明 |
|---|---|
| `Optional<AgentProfileDto> findActiveProfile(String agentDefinitionId)` | 查询启用中的 Agent 定义详情（已停用或不存在返回空） |
| `List<AgentProfileDto> listActiveProfiles()` | 查询启用中的 Agent 白名单列表 |
| `PermissionDecisionDto evaluateToolPermission(EvaluatePermissionCommand command)` | 按优先级链评估权限并落库 `agt_permission_decision`（支持按 `(activationId, toolCallId)` 幂等，写入 `pattern_hint`） |
| `PermissionDecisionDto recordHumanDecision(String decisionId, String decision, boolean rememberInSession, String patternHint)` | 回填人工决策；若 `VOIDED`/`TIMEOUT` 抛 `TODO_4221`，已处理抛 `TODO_4091`；需记住时写 `agt_session_permission_rule` |
| `int voidOpenDecisionsByActivation(String activationId)` | Activation 进入终态时同事务将所有未决（`decision IS NULL`）权限记录标为 `source=VOIDED`（R21） |
| `Optional<PermissionDecisionDto> getDecisionByTodoId(String todoId)` | 按待办 ID 幂等补查权限决策状态（R17） |

---

## 6. REST 接口契约（`AgentProfileController`）

仅在 `TeamsRole.API` 角色启用，同时兼容 `/api/v1/agents` 与 `/api/v1/agent-definitions` 路径：

| 方法 | 路径 | 说明 | 权限 |
|---|---|---|---|
| `GET` | `/api/v1/agents`（`/agent-definitions`） | 查询 Agent 定义列表 `?status=&keyword=`（普通用户仅见 `ACTIVE`） | 登录用户 |
| `GET` | `/api/v1/agents/{id}` | 查询 Agent 定义详情（含当前版本配置） | 登录用户 |
| `POST` | `/api/v1/agents` | 新建 Agent 定义并生成版本 1 | 管理员 |
| `PATCH` | `/api/v1/agents/{id}` | 更新名称、描述、头像（支持 `expectedVersion`） | 管理员 |
| `GET` | `/api/v1/agents/{id}/policy` | 查询当前生效的工具权限策略 JSON | 登录用户 |
| `PATCH` | `/api/v1/agents/{id}/policy` | 更新工具权限策略（自动生成不可变新版本） | 管理员 |
| `GET` | `/api/v1/agents/{id}/versions` | 查询历史版本列表 | 管理员 |
| `POST` | `/api/v1/agents/{id}/versions` | 发布新配置版本（AG-061） | 管理员 |
| `POST` | `/api/v1/agents/{id}:copy` | 复制 Agent 定义为新定义 | 管理员 |
| `POST` | `/api/v1/agents/{id}:disable` / `:enable` | 停用 / 启用 Agent 定义 | 管理员 |
| `GET` | `/api/v1/agent-providers` | 执行提供方列表与能力声明 | 登录用户 |
| `PATCH` | `/api/v1/agent-providers/{code}` | 修改执行提供方状态与配置 | 管理员 |
| `GET` | `/api/v1/member-sessions/{memberSessionId}/permission-rules` | 查询成员会话有效记住规则（AG-066） | 登录用户 |
| `POST` | `/api/v1/session-permission-rules/{ruleId}:revoke` | 撤销会话级权限规则（AG-066） | 登录用户 |

---

## 7. 单元测试覆盖

| 测试类 | 覆盖范围 |
|---|---|
| `PermissionEvaluatorEngineTest` | `PLATFORM_DENY` > `AGENT_POLICY` > `SESSION_RULE` > `PENDING` 优先级链、通配符与前缀匹配、首条命中语义、默认策略回落、领域规则与枚举校验 |
| `AgentApplicationServiceTest` | `ACTIVE` 白名单过滤、创建定义+版本 1、权限评估落库含 `pattern_hint`、会话规则命中、人工审批写入 `agt_session_permission_rule`、已作废/已处理冲突拦截（`TODO_4221`/`TODO_4091`）、Activation 终态批量 `VOIDED`、`getDecisionByTodoId`、策略更新生成新版本与启停 |
| `AgentProfileControllerTest` | MockMvc 验证 `/api/v1/agents` CRUD、`/policy` 查询与更新、`:disable`、普通用户 403 越权拦截、`/agent-providers` 与会话规则撤销接口 |
| `ArchitectureTest` / `ModularityTest` | ArchUnit 校验 `..domain..` 零 Spring/MyBatis/Kafka 依赖；Spring Modulith 校验 `@NamedInterface("api")` 跨模块边界 |

参见[二期接口、升级与验收记录](phase2-acceptance.md)。
