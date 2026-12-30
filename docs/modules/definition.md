# 协作定义模块文档（`definition`）

> 本文档说明 `teams-app` 中 `com.cimi.teams.definition`（协作定义与一期内置默认策略、防循环 Guard 参数）业务模块的职责边界、六边形分层架构、Flyway 表结构、对外 `DefinitionFacade` 契约、只读 REST 接口及单元测试覆盖情况。
> 架构与接口权威来源：[一期数据库表结构](../architecture/java/phase1-db-schema.md)（§0.2、§6、§18.3~18.5）与 [功能清单](../architecture/java/backend-java-features.md)（CD-005、CD-008）。

---

## 1. 功能总览（CD-005、CD-008）

| 编号 | 功能 | 一期范围与核心规则 |
|---|---|---|
| CD-005 | 响应与路由策略 | 一期内置唯一默认协作定义：`LEADER_CENTRALIZED`（Leader 中心化 + 显式 `@`），开启 `explicitMentionEnabled=true`、`leaderDefaultForHumanEnabled=true`（R26，仅真人消息触发 Leader 默认响应）、`fastAskDegradedToNormal=true`（R28，一期 `FAST_ASK` 降级按 `NORMAL` 路由） |
| CD-008 | 防循环与频控 Guard 参数 | 一期内置默认参数：`maxChainDepth=6`、`maxPingPongTurns=4`、`pingPongWindowSeconds=600`、`maxConcurrentTurnsPerTeam=4`、`debounceWindowMs=2000`；所有参数均在领域值对象 `GuardPolicyConfig` 构造时强制区间校验 |
| 只读查询 | 全局默认定义 & 团队生效定义 | 一期不开放编辑，仅提供只读查询接口与跨模块门面 `DefinitionFacade`；当团队未自定义或未显式绑定时自动回退至内置默认策略 |
| 默认快照绑定 | 新团队创建绑定 | 提供 `DefinitionFacade.bindDefaultDefinitionToTeam(teamId)`，供 `org` 模块在创建团队时幂等绑定默认协作定义版本快照 |

---

## 2. 六边形包结构

```text
com.cimi.teams.definition
├── package-info.java                              # @ApplicationModule(displayName = "Collaboration Definitions")
├── api/                                           # @NamedInterface("api") — 唯一对外可见包
│   ├── package-info.java
│   ├── DefinitionFacade.java                      # 跨模块只读查询与默认绑定门面
│   ├── CollabDefinitionDto.java                   # 协作定义与版本快照 DTO
│   ├── GuardPolicyDto.java                        # 防循环与频控 Guard 参数 DTO
│   └── RoutingPolicyDto.java                      # 路由与响应策略 DTO
├── domain/                                        # 纯 Java 领域层（零 Spring/MyBatis/Kafka 依赖）
│   ├── CollabMode.java                            # LEADER_CENTRALIZED / DIRECT / STAGED / ROUNDTABLE（兼容 CENTRALIZED）
│   ├── CollabDefinitionStatus.java                # ACTIVE / DISABLED
│   ├── GuardPolicyConfig.java                     # 不可变 Guard 参数 record 及上下界校验
│   ├── RoutingPolicyConfig.java                   # 不可变路由策略 record
│   └── BuiltinDefaultDefinition.java              # 一期内置默认策略工厂与常量
├── application/                                   # 用例编排与策略解析
│   └── DefinitionApplicationService.java          # 实现 DefinitionFacade（数据库加载 + 异常安全回退 + 团队快照绑定）
├── infrastructure/                                # MyBatis-Plus 持久化层
│   ├── CollabDefinitionEntity.java                # 映射 def_collab_definition（继承 BaseEntity + @Version）
│   ├── CollabDefinitionVersionEntity.java         # 映射 def_collab_definition_version（继承 BaseEntity）
│   ├── CollabDefinitionMapper.java                # @Mapper
│   └── CollabDefinitionVersionMapper.java         # @Mapper
└── adapter/                                       # REST 入站适配器
    └── CollabDefinitionController.java            # @ConditionalOnTeamsRole(TeamsRole.API)
```

---

## 3. 数据库表结构与预置种子（`V6__definition_tables.sql`）

脚本位置：`cimiteam-controller/teams-app/src/main/resources/db/migration/V6__definition_tables.sql`。

两张表均包含完整 6 个公共字段（`id`、`is_delete`、`create_by`、`create_time`、`update_by`、`update_time`），所有逻辑删除表的唯一索引均带 `WHERE is_delete = 0`。

| 表名 | 关键业务字段 | 索引与约束 |
|---|---|---|
| `def_collab_definition` | `name`、`description`、`builtin`、`current_version_no`、`status`、`version` | `uk_def_collab_definition_name (name) WHERE is_delete = 0`、`idx_def_collab_definition_status (status) WHERE is_delete = 0`、`idx_def_collab_definition_builtin (builtin) WHERE is_delete = 0` |
| `def_collab_definition_version` | `definition_id`（FK → `def_collab_definition.id`）、`version_no`、`mode`、`instructions`、`response_policy`（`jsonb`）、`guard_policy`（`jsonb`）、`autonomy_policy`（`jsonb`） | `uk_def_version (definition_id, version_no) WHERE is_delete = 0` |

### 预置默认种子数据（幂等 `ON CONFLICT (id) DO NOTHING`）

- **定义 ID**：`00000000000000000000000000000601`（`builtin = true`，`current_version_no = 1`，`status = 'ACTIVE'`）
- **版本 ID**：`00000000000000000000000000000602`（`mode = 'LEADER_CENTRALIZED'`）
- **默认 Guard 参数**：`maxChainDepth = 6`、`maxPingPongTurns = 4`、`pingPongWindowSeconds = 600`、`maxConcurrentTurnsPerTeam = 4`、`debounceWindowMs = 2000`
- **默认路由与响应策略**：`explicitMentionEnabled = true`、`leaderDefaultForHumanEnabled = true`、`fastAskDegradedToNormal = true`、`humanChatSilent = true`、`agentMayInitiate = false`、`allHumansWakesAgents = false`

---

## 4. 对外契约（`DefinitionFacade`）

| 方法 | 说明 |
|---|---|
| `CollabDefinitionDto getEffectiveDefinitionForTeam(String teamId)` | 查询团队生效协作定义；未自定义/未绑定时自动回退至内置默认定义 |
| `CollabDefinitionDto getBuiltinDefaultDefinition()` | 查询一期全局内置默认协作定义；DB 尚未初始化或 JSON 异常时回退 `BuiltinDefaultDefinition` |
| `GuardPolicyDto getEffectiveGuardPolicy(String teamId)` | 获取指定团队生效的防循环 Guard 参数，供 `guard` / `router` / `mailbox` 使用 |
| `CollabDefinitionDto bindDefaultDefinitionToTeam(String teamId)` | 为新创建的团队幂等绑定一期默认协作定义版本快照 |

---

## 5. REST 只读接口契约

基础路径：`/api/v1`（仅在 `TeamsRole.API` 角色启用，需登录鉴权）。

| 方法 | 路径 | 说明 | 权限 |
|---|---|---|---|
| `GET` | `/api/v1/collab-definitions/default` | 查询一期全局内置默认协作定义、路由开关与 Guard 参数 | 登录用户 |
| `GET` | `/api/v1/teams/{teamId}/collab-definition` | 查询指定团队当前生效的协作定义与 Guard 参数 | 登录用户 |

### 响应示例

```json
{
  "code": "OK",
  "message": "success",
  "data": {
    "definitionId": "00000000000000000000000000000601",
    "versionId": "00000000000000000000000000000602",
    "versionNo": 1,
    "name": "默认协作定义（Leader 中心化）",
    "description": "一期内置默认协作定义：Leader 中心化协作 + 显式 @ 触发 + 防循环 Guard 保护",
    "builtin": true,
    "status": "ACTIVE",
    "mode": "LEADER_CENTRALIZED",
    "instructions": "默认采用 Leader 中心化协作模式：真人消息未显式 @ 时由 Leader 默认响应，显式 @ 成员必然唤醒，严格遵守防循环与并发限制。",
    "guardPolicy": {
      "maxChainDepth": 6,
      "maxPingPongTurns": 4,
      "pingPongWindowSeconds": 600,
      "maxConcurrentTurnsPerTeam": 4,
      "debounceWindowMs": 2000
    },
    "routingPolicy": {
      "explicitMentionEnabled": true,
      "leaderDefaultForHumanEnabled": true,
      "fastAskDegradedToNormal": true
    }
  }
}
```

---

## 6. 参数校验边界（`GuardPolicyConfig`）

| 参数 | 默认值 | 合法区间 | 说明 |
|---|---|---|---|
| `maxChainDepth` | `6` | `[1, 32]` | 最大链式唤醒深度 |
| `maxPingPongTurns` | `4` | `[1, 20]` | 滑动时间窗内两成员间最大往返轮次 |
| `pingPongWindowSeconds` | `600` | `[10, 86400]` | 往返检测时间窗（秒） |
| `maxConcurrentTurnsPerTeam` | `4` | `[1, 64]` | 单团队最大并发 Agent Turn 数 |
| `debounceWindowMs` | `2000` | `[0, 60000]` | 普通聊天消息防抖合并窗口（毫秒） |

---

## 7. 测试与架构校验覆盖

| 测试类 | 覆盖范围 |
|---|---|
| `GuardPolicyConfigTest` | 5 项 Guard 参数的最小/最大合法边界与全部越界异常校验 |
| `BuiltinDefaultDefinitionTest` | 一期默认 Guard/路由策略常量、`BuiltinDefinitionSpec` 完整性、`CollabMode.fromCode` 及 `CENTRALIZED` 别名兼容 |
| `DefinitionApplicationServiceTest` | 数据库命中加载、无种子回退工厂、损坏 JSON 安全降级、未绑定团队回退、团队快照幂等绑定、`teamId` 空白校验 |
| `CollabDefinitionControllerTest` | MockMvc 验证 `GET /api/v1/collab-definitions/default` 与 `GET /api/v1/teams/{teamId}/collab-definition` 统一信封响应 |
| `ArchitectureTest` & `ModularityTest` | 验证 `com.cimi.teams.definition.domain` 零框架依赖及 Spring Modulith 模块边界合规 |

## 二期阶段化发布（V18）

团队 Owner 调用 `POST /api/v1/teams/{teamId}/collab-definition/versions`。首次发布传 0，后续传上次响应的 versionNo。名称全局唯一，版本过期或名称冲突返回业务冲突。发布与团队绑定同事务提交。运行时通过 OrgFacade 读取数据库绑定，未发布的团队使用一期默认策略。阶段化版本继承原响应、自治和 Guard 策略。

```json
{
  "name": "订单交付",
  "expectedVersion": 0,
  "instructions": "设计确认后开发",
  "stages": [
    {"name":"设计","approvalRequired":true,"allChildrenCompleted":false},
    {"name":"开发","approvalRequired":false,"allChildrenCompleted":true},
    {"name":"测试","approvalRequired":true,"allChildrenCompleted":false}
  ]
}
```

返回 CollabDefinitionDto。任务快照使用 versionId，后续发布只影响新根任务。子任务继承根任务版本并独立记录进度。

团队活跃人类成员可 GET 同一路径，按版本号倒序取得 versionId、versionNo、instructions、stages。发布操作写入 definition.publish 审计，任务阶段操作写入 stage.approve、stage.advance、stage.rollback 审计。

阶段可选填 exitHook，例如 `approved && openChildren == 0`。CEL 变量仅包括本阶段的批准状态 approved 和未完成直接子任务数 openChildren。发布时以 false、0 试算，表达式必须能返回布尔值。阶段推进和末阶段完成时使用数据库事实重新计算。返回 false 或求值出错时阻止操作，纠正后可用原 revision 重试。V20 的 tk_stage_hook_log 单独记录求值结果、原因和耗时，包含被拒绝的尝试。PASSED 仅说明表达式通过。

## V25 模式与静态验收

发布可传 mode 和 reviewers。省略 mode 沿用 STAGED，此时 stages 必须非空。DIRECT 与 LEADER_CENTRALIZED 传空 stages，分别关闭和开启真人未指定成员时由 Leader 默认响应。reviewers 是同一团队活跃 Agent 成员 ID 的去重列表。历史查询返回对应版本的模式和名单。旧任务沿用创建时的静态名单。圆桌配置见 V29。

## V28 草稿、预览和任务策略

以下路径相对于 `/api/v1/teams/{teamId}/collab-definition/versions`。管理操作要求当前用户为启用团队的所有者。每个团队最多保留一份活动草稿，已发布版本不可删除。

| 方法与路径 | 用途 |
|---|---|
| PUT `/draft` | 用发布请求体新建草稿，返回 revision 和 input。已有草稿时返回冲突 |
| GET `/draft` | 读取当前草稿。没有草稿时返回 404 |
| PUT `/draft?revision=…` | 替换整份草稿，返回新的 revision |
| POST `/{versionId}/copy` | 从本团队历史版本复制配置到新草稿，名称和 expectedVersion 采用当前定义的值 |
| DELETE `/draft?revision=…` | 删除指定修订的草稿 |
| POST `/preview` | 校验发布请求体，返回合并后的 autonomy 和 defaults，不写入数据 |
| POST `/draft/publish?revision=…` | 校验草稿并发布，成功后移除草稿，失败保留原修订 |

草稿允许暂存未完成的配置。发布同时检查草稿 revision 和请求体中的 expectedVersion。已有发布接口仍可直接使用。历史查询增加 autonomyPolicy 和 taskDefaults。以下为首次发布的请求示例。

```json
{
  "name": "交付流程",
  "expectedVersion": 0,
  "mode": "STAGED",
  "stages": [{"name":"设计","approvalRequired":true},{"name":"开发"},{"name":"测试"}],
  "autonomyPolicy": {
    "createTask": ["OWNER", "ADMIN", "HUMAN_MEMBER"],
    "createSubtask": ["LEADER", "OWNER"],
    "assignTask": ["OWNER"],
    "claimTask": ["AGENT"],
    "editDependency": ["OWNER", "ADMIN"]
  },
  "taskDefaults": {"completionCriteria":"附验收报告","acceptanceMode":"MANUAL"}
}
```

自治策略按操作覆盖旧版本，省略的操作继续沿用，空数组禁止所有人执行。角色按任一匹配，支持 OWNER、ADMIN、MEMBER、LEADER、HUMAN_MEMBER、AGENT 和 ANY_MEMBER。只有活跃的非观察者成员可操作。旧版未定义的 createTask 默认 ANY_MEMBER。创建时指定执行者需同时满足 assignTask，拆分时附带前置任务还需 editDependency。

省略整个 taskDefaults 会沿用上版默认值。提供该对象时完整替换默认值，验收方式可选 SELF 或 MANUAL，缺省为 SELF。任务显式给出的完成条件和验收方式优先。新根任务在创建时固定版本，子任务继承父任务版本。已固定版本的任务按原策略和成员当前角色检查权限。没有版本号的历史任务使用内置策略。

## V29 固定轮次圆桌

草稿、预览和发布共用以下配置。participants 是有序的团队成员 ID，必须是至少两名互不重复的本团队活跃 Agent。rounds 为正整数，每位参与者各发言一次算一轮。只有 ROUNDTABLE 模式可传 roundtable，stages 传空数组。版本历史和草稿复制保留名单顺序与轮次。

```json
{
  "name": "方案评审",
  "expectedVersion": 0,
  "mode": "ROUNDTABLE",
  "instructions": "评估迁移方案，最后一位总结分歧。",
  "stages": [],
  "roundtable": {"participants": ["agent-member-a", "agent-member-b"], "rounds": 2}
}
```

新版本只影响新会话及新根任务。圆桌发言和停止规则见 [路由与 Guard](router-guard.md#v29-圆桌发言与停止)。

## 三期团队模板与协作草稿

V47 新增 `def_team_template` 和 `def_team_template_revision`。前者控制项目范围、所有者、当前版本与逻辑删除，后者保存不可变配置。以下路径以 `/api/v1` 为前缀。

| 方法 | 路径 | 行为 |
|---|---|---|
| GET | `/teams/{teamId}/copy-draft` | 源团队所有者获取结构化草稿，不写入团队 |
| POST | `/team-templates` | 保存源团队快照，传 sourceTeam、name、visibility、expectedVersion（首次为 0） |
| PUT | `/team-templates/{id}` | 所有者根据同项目源团队更新模板，传入当前版本，旧版本冲突 |
| GET | `/projects/{project}/team-templates` | 项目成员查看自己的 PRIVATE 模板和项目可见的 PROJECT 模板 |
| GET | `/projects/{project}/team-templates/{id}/versions` | 模板所有者查看历史版本，旧的私有快照不会因共享而公开 |
| DELETE | `/projects/{project}/team-templates/{id}?version=2` | 所有者按当前版本删除，已有团队继续独立运行 |
| POST | `/projects/{project}/team-templates/{id}/teams` | 项目管理员按当前版本建队，失败时回滚 |
| POST | `/projects/{project}/team-designs:generate` | 项目管理员提交 description 获取可编辑的角色和阶段，不建队 |
| POST | `/projects/{project}/team-designs:confirm` | 对修改后的设计再次校验，明确确认后建队和发布规则 |

模板创建请求示例（角色键取自对应版本的 draft.roles）。

```json
{"version":2,"name":"交付二组","bindings":{"role-2":"agent-definition-id","role-3":"project-user-id"}}
```

创建人自动成为 OWNER。其他活跃角色必须重新绑定，真人仅以普通成员身份加入，Agent 必须处于启用状态。结构化快照保留职责、Leader、阶段、评审人、圆桌顺序、任务默认值和自治规则，评审及圆桌引用映射到新成员 ID。不会复制原始指令、成员凭证、资源授权、历史会话、任务或 Sandbox。共享模板前请检查职责、阶段条件与默认完成标准中的自由文本。

### 自然语言草稿

默认只识别中文工作阶段关键词。启用独立模型时配置 TEAMS_DESIGN_MODEL_ENABLED=true、TEAMS_DESIGN_MODEL_URL（含 /v1 的 HTTPS 基址）、TEAMS_DESIGN_MODEL_NAME 和 TEAMS_DESIGN_MODEL_KEY。仅本地 127.0.0.1 允许 HTTP。模型输入限 2000 字符，超时 15 秒，不重试。返回未知字段、越权配置、重复角色或无效阶段会拒绝生成。草稿由客户端保留，确认时传回编辑后的内容。

```json
{
  "name":"交付三组",
  "design":{"agents":[{"name":"评审负责人","responsibility":"核对验收结果"}],"stages":["设计","评审"]},
  "bindings":{"agent-1":"agent-definition-id"},
  "confirmed":true
}
```

支持 1–12 个 Agent，按数组顺序从 agent-1 开始绑定，首位为 Leader。阶段最多 16 个，非空时采用 STAGED 并要求审批及子任务完成，空时采用 LEADER_CENTRALIZED。验收固定为 MANUAL，任务自治操作限真人，不自动授予外部资源。

### 可视化编辑

`GET /teams/{teamId}/collab-definition/versions/schema` 向活跃团队所有者返回 JSON Schema 2020-12、expectedVersion 和可选 Agent 成员 ID 到显示名的映射。内置定义首次发布的预期版本为 0。编辑器先做结构校验，再向同一路径前缀的 `POST /preview` 提交完整定义，校验成员归属、阶段重名、CEL 表达式和当前版本。预览不发布。
