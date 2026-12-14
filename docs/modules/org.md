# 团队与成员管理模块文档（`org`）

> 本文档说明 `teams-app` 中 `com.cimi.teams.org`（团队、团队成员、团队配置版本、Leader 与停用归档）业务模块的职责边界、六边形分层架构、Flyway 表结构（`V5__org_tables.sql`）、对外 `OrgFacade` 与领域事件契约、REST 接口及单元测试覆盖情况。
> 架构与接口权威来源：[一期数据库表结构](../architecture/java/phase1-db-schema.md)（§0.2、§4、§18.1）、[一期对外接口文档](../architecture/java/phase1-api.md)（§4）与 [功能清单](../architecture/java/backend-java-features.md)（TM-001、002、005 ~ 009、011、020 ~ 025、027、030、031）。

---

## 1. 功能总览

| 编号 | 功能 | 核心业务规则 |
|---|---|---|
| TM-001 | 新建团队 | 校验所属项目活跃且操作人为项目 `OWNER`/`ADMIN`（或 `SUPER_ADMIN`）；同项目下团队名称唯一；自动创建创建人 `OWNER` 成员与不可变 v1 配置版本快照，发布 `TeamCreatedEvent` |
| TM-002 | 编辑团队基本信息 | 仅团队 `OWNER`/`ADMIN` 可修改名称、描述与图标；支持乐观锁 `expectedVersion`；归档团队只读禁止修改 |
| TM-005 | 团队列表 | 支持按 `projectId`、`status`、`scope`（`MINE` / `MANAGED` / `PROJECT`）与 `keyword` 筛选 |
| TM-006 | 团队详情 | 团队成员、所属项目成员或 `SUPER_ADMIN` 可查看，返回基本信息与当前在团成员数 |
| TM-007 / 008 | 停用 / 重新启用团队 | `OWNER`/`ADMIN` 可停用活跃团队（`ACTIVE -> DISABLED`）或重新启用停用团队（`DISABLED -> ACTIVE`）；归档团队禁止操作 |
| TM-009 | 归档团队 | 仅团队 `OWNER`（或 `SUPER_ADMIN`）可归档；归档后进入只读状态并发布 `TeamArchivedEvent` |
| TM-011 | 删除团队 | 仅团队 `OWNER`（或 `SUPER_ADMIN`）可删除从未运行过任务（`has_run = false`）的未归档团队，已运行过的返回 `TEAM_4223` |
| TM-020 / 021 | 添加真人 / Agent 成员 | 真人须为活跃 IAM 用户且为所属项目成员（否则 `PRJ_4222`），同团队内不重复（`TEAM_4091`）；Agent 角色固定为 `MEMBER`，允许同 Agent 定义多次添加，团队内显示名唯一；逐条发布 `TeamMemberAddedEvent` |
| TM-022 | 移除成员 | 实时撤权并清除 Leader 标记，发布 `TeamMemberRemovedEvent`（供 IM KICK 与 Session 撤销 MCP 凭证）；禁止移除最后一名 `OWNER`；同时监听 `ProjectMemberRemovedEvent` 级联移出 |
| TM-023 / 024 | 修改成员角色与职责 | 仅 `OWNER` 可授予/撤销 `OWNER` 角色；Agent 角色固定为 `MEMBER`；禁止降级最后一名 `OWNER` |
| TM-025 | 设置 / 取消 Leader | 仅活跃成员可设为 Leader，设置新 Leader 时自动取消原 Leader，保证团队内 Leader 唯一性 |
| — | 暂停 / 恢复 Agent 成员 | 仅支持对 Agent 成员执行暂停（`ACTIVE -> PAUSED`）与恢复（`PAUSED -> ACTIVE`），发布 `TeamMemberPausedEvent` |
| TM-027 | 成员列表与详情 | 支持按 `type`（`HUMAN`/`AGENT`）与 `status` 筛选 |
| TM-030 | 配置校验 | 校验协作定义、至少 1 名活跃真人成员与 `OWNER`、Leader 唯一且活跃、存在 Agent 时必须设置有效 Leader、Agent 职责说明警告提示 |
| TM-031 | 确认发布与查询版本 | 配置校验通过后生成递增 `version_no` 的不可变 JSON 快照（`org_team_version` 无 `status` 列，以 `confirmed_at` 非空表示已确认，R30）并更新 `current_version_id` |

---

## 2. 六边形包结构

```text
com.cimi.teams.org
├── package-info.java                            # @ApplicationModule(displayName = "Organization")
├── api/                                         # @NamedInterface("api") — 唯一对外可见包
│   ├── package-info.java
│   ├── OrgFacade.java                           # 跨模块同步门面契约
│   ├── TeamSummaryDto.java                      # 团队摘要/详情 DTO
│   ├── TeamMemberDto.java                       # 团队成员 DTO
│   ├── TeamVersionDto.java                      # 团队配置版本 DTO（含 confirmed 标识）
│   ├── TeamValidationIssueDto.java              # 配置校验问题 DTO
│   ├── TeamValidationResponseDto.java           # 配置校验响应 DTO
│   ├── RemoveTeamMemberResultDto.java           # 移除成员响应 DTO
│   ├── TeamCreatedEvent.java                    # 团队创建事件 (org.team.created)
│   ├── TeamArchivedEvent.java                   # 团队归档事件 (org.team.archived)
│   ├── TeamMemberAddedEvent.java                # 成员添加事件 (org.team.member.added)
│   ├── TeamMemberRemovedEvent.java              # 成员移除事件 (org.team.member.removed)
│   └── TeamMemberPausedEvent.java               # Agent 暂停/恢复事件 (org.team.member.paused)
├── domain/                                      # 纯 Java 领域层（零 Spring/MyBatis/Kafka 依赖）
│   ├── TeamStatus.java                          # ACTIVE / DISABLED / ARCHIVED
│   ├── TeamMemberType.java                      # HUMAN / AGENT
│   ├── TeamMemberStatus.java                    # ACTIVE / PAUSED / REMOVED
│   ├── TeamMemberRole.java                      # OWNER / ADMIN / MEMBER / OBSERVER
│   ├── TeamValidationIssue.java                 # 校验问题值对象
│   ├── TeamValidationResult.java                # 校验结果值对象
│   ├── MemberSnapshot.java                      # 领域校验成员轻量快照
│   └── TeamDomainRules.java                     # Leader 唯一性、归档只读、角色/名称/配置校验等规则
├── application/                                 # 用例编排与事务边界
│   ├── CreateTeamCommand.java
│   ├── UpdateTeamCommand.java
│   ├── TeamListQuery.java
│   ├── AddTeamMemberItem.java
│   ├── UpdateTeamMemberCommand.java
│   ├── CreateTeamVersionCommand.java
│   └── OrgApplicationService.java               # 实现 OrgFacade、TM 全部用例与跨模块事件监听
├── infrastructure/                              # 持久化、权限策略与 SPI 适配器
│   ├── TeamEntity.java                          # 映射 org_team（继承 BaseEntity + @Version）
│   ├── TeamMemberEntity.java                    # 映射 org_team_member（继承 BaseEntity + @Version）
│   ├── TeamVersionEntity.java                   # 映射 org_team_version（继承 BaseEntity，无 status 列）
│   ├── TeamMapper.java                          # @Mapper
│   ├── TeamMemberMapper.java                    # @Mapper
│   ├── TeamVersionMapper.java                   # @Mapper
│   ├── TeamAccessStrategyImpl.java              # 实现 TeamAccessStrategy，自动接入 platform-security
│   └── ProjectActiveTeamProviderImpl.java       # 实现 ProjectActiveTeamProvider，供 project 模块统计团队数
└── adapter/                                     # REST 入站适配器
    ├── CreateTeamRequest.java
    ├── UpdateTeamRequest.java
    ├── CreateTeamVersionRequest.java
    ├── AddTeamMembersRequest.java
    ├── UpdateTeamMemberRequest.java
    ├── PauseMemberRequest.java
    └── TeamController.java                      # @ConditionalOnTeamsRole(TeamsRole.API)
```

---

## 3. 数据库表结构（`V5__org_tables.sql`）

脚本位置：`cimiteam-controller/teams-app/src/main/resources/db/migration/V5__org_tables.sql`。

三张表均包含完整 6 个公共字段（`id`、`is_delete`、`create_by`、`create_time`、`update_by`、`update_time`）。遵循 R30 规范，`org_team_version` 不设 `status` 列，以 `confirmed_at` 非空表示已确认且版本快照写入后不可修改。

| 表名 | 关键业务字段 | 约束与索引 |
|---|---|---|
| `org_team` | `project_id`、`name`、`description`、`icon`、`status`、`owner_user_id`、`current_version_id`、`collab_definition_id`、`default_conversation_id`、`has_run`、`archived_at`、`version` | `uk_org_team_project_name (project_id, name) WHERE is_delete = 0`、`idx_org_team_project_status (project_id, status) WHERE is_delete = 0` |
| `org_team_member` | `team_id`（FK → `org_team.id`）、`member_type`、`user_id`、`agent_definition_id`、`display_name`、`team_role`、`is_leader`、`responsibility`、`status`、`joined_at`、`removed_at`、`version` | `ck_member_type`、`uk_team_member_user`、`uk_team_member_name`、`uk_team_leader`、`idx_org_team_member_team`、`idx_org_team_member_user` |
| `org_team_version` | `team_id`（FK → `org_team.id`）、`version_no`、`snapshot`（`jsonb`）、`remark`、`confirmed_by`、`confirmed_at` | `uk_team_version (team_id, version_no) WHERE is_delete = 0` |

---

## 4. 对外契约与扩展点

### 4.1 `OrgFacade`

| 方法 | 说明 |
|---|---|
| `Optional<TeamSummaryDto> findTeamById(String teamId)` | 按 ID 查询团队摘要 |
| `TeamSummaryDto requireActiveTeam(String teamId)` | 要求团队存在且为 `ACTIVE`，否则抛出 `COMMON_4040` / `TEAM_4222` |
| `List<TeamMemberDto> listActiveMembers(String teamId)` | 列出团队全部活跃成员 |
| `Optional<TeamMemberDto> findLeaderMember(String teamId)` | 查询团队当前活跃 Leader |
| `boolean isTeamMember(String teamId, String userId)` | 判断真人用户是否为团队活跃成员 |
| `Optional<TeamMemberDto> findMemberById(String teamId, String memberId)` | 按成员 ID 查询成员 |
| `Optional<TeamMemberDto> findHumanMember(String teamId, String userId)` | 按用户 ID 查询团队真人成员 |

### 4.2 领域事件（均实现 `DomainEvent`）

- **`TeamCreatedEvent`**（`org.team.created`）：携带 `teamId`、`projectId`、`teamName`、`ownerUserId`、`ownerMemberId`、`versionId`。
- **`TeamArchivedEvent`**（`org.team.archived`）：携带 `teamId`、`projectId`、`operatorUserId`。
- **`TeamMemberAddedEvent`**（`org.team.member.added`）：携带 `teamId`、`projectId`、`memberId`、`memberType`、`userId`、`agentDefinitionId`、`displayName`、`teamRole`、`operatorUserId`。
- **`TeamMemberRemovedEvent`**（`org.team.member.removed`）：携带 `teamId`、`projectId`、`memberId`、`memberType`、`userId`、`agentDefinitionId`、`operatorUserId`、`reason`，供 IM 同步移出会话成员并 KICK、Session 撤销 MCP 凭证监听。
- **`TeamMemberPausedEvent`**（`org.team.member.paused`）：携带 `teamId`、`projectId`、`memberId`、`agentDefinitionId`、`paused`、`operatorUserId`、`reason`。

### 4.3 `TeamAccessStrategyImpl` 与 `ProjectActiveTeamProviderImpl`

- **`TeamAccessStrategyImpl`**：注册为 `@Component`，自动接入 `platform-security` 的 `DefaultTeamsPermissionEvaluator`：
  - `team:read` / `read` / `member`：任意活跃真人成员放行；
  - `team:speak` / `im:speak` / `speak`：`OWNER` / `ADMIN` / `MEMBER` 放行（`OBSERVER` 拒绝）；
  - `team:manage` / `team:write` / `team:admin` / `team:member:manage` / `team:version:publish`：`OWNER` / `ADMIN` 放行；
  - `team:owner` / `team:archive` / `team:delete`：仅 `OWNER` 放行；
  - 未知权限标识默认拒绝（fail-closed）。
- **`ProjectActiveTeamProviderImpl`**：实现 `project.api.ProjectActiveTeamProvider` SPI，为项目归档前置门禁提供 `countEnabledTeams(projectId)`，为项目视图提供 `countTeams(projectId)`。

---

## 5. REST 接口清单

基础路径：`/api/v1/teams`（`@ConditionalOnTeamsRole(TeamsRole.API)`）。

| 方法 | 路径 | 说明 | 权限 |
|---|---|---|---|
| `POST` | `/api/v1/teams` | 新建团队（自动创建 v1 版本与 OWNER 成员） | 项目 `OWNER` / `ADMIN` |
| `GET` | `/api/v1/teams?projectId=&status=&scope=&keyword=` | 团队列表 | 登录用户 |
| `GET` | `/api/v1/teams/{id}` | 团队详情 | 团队成员 / 项目成员 |
| `PATCH` | `/api/v1/teams/{id}` | 修改名称、描述、图标（支持 `expectedVersion`） | 团队 `OWNER` / `ADMIN` |
| `DELETE` | `/api/v1/teams/{id}` | 删除未运行过的团队 | 团队 `OWNER` |
| `POST` | `/api/v1/teams/{id}:disable` | 停用团队 | 团队 `OWNER` / `ADMIN` |
| `POST` | `/api/v1/teams/{id}:enable` | 重新启用团队 | 团队 `OWNER` / `ADMIN` |
| `POST` | `/api/v1/teams/{id}:archive` | 归档团队 | 团队 `OWNER` |
| `POST` | `/api/v1/teams/{id}:validate` | 配置完整性校验 | 团队 `OWNER` / `ADMIN` |
| `POST` | `/api/v1/teams/{id}/versions` | 确认并发布新版本快照 | 团队 `OWNER` / `ADMIN` |
| `GET` | `/api/v1/teams/{id}/versions` | 版本历史列表 | 团队成员 / 项目成员 |
| `GET` | `/api/v1/teams/{id}/versions/{versionId}` | 版本详情（含快照） | 团队成员 / 项目成员 |
| `GET` | `/api/v1/teams/{id}/members?type=&status=` | 成员列表 | 团队成员 / 项目成员 |
| `GET` | `/api/v1/teams/{id}/members/{memberId}` | 成员详情 | 团队成员 / 项目成员 |
| `POST` | `/api/v1/teams/{id}/members` | 批量添加真人 / Agent 成员 | 团队 `OWNER` / `ADMIN` |
| `PATCH` | `/api/v1/teams/{id}/members/{memberId}` | 修改成员显示名、角色与职责 | 团队 `OWNER` / `ADMIN` |
| `POST` | `/api/v1/teams/{id}/members/{memberId}:setLeader` | 设置 Leader | 团队 `OWNER` / `ADMIN` |
| `POST` | `/api/v1/teams/{id}:clearLeader` | 取消 Leader | 团队 `OWNER` / `ADMIN` |
| `POST` | `/api/v1/teams/{id}/members/{memberId}:pause` | 暂停 Agent 成员 | 团队 `OWNER` / `ADMIN` |
| `POST` | `/api/v1/teams/{id}/members/{memberId}:resume` | 恢复 Agent 成员 | 团队 `OWNER` / `ADMIN` |
| `DELETE` | `/api/v1/teams/{id}/members/{memberId}` | 移除成员 | 团队 `OWNER` / `ADMIN` |

---

## 6. 单元测试与架构验证

本地验证命令（JDK 17）：

```bash
cd cimiteam-controller
JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home \
  ./mvnw -pl teams-app -am \
  -Dtest="com/cimi/teams/org/**/*Test,ArchitectureTest,ModularityTest" \
  -Dsurefire.failIfNoSpecifiedTests=false \
  test spotless:check
```

| 测试类 | 用例数 | 覆盖范围 |
|---|---|---|
| `TeamDomainRulesTest` | 5 | 状态/角色/成员类型枚举解析、名称与角色规则、归档只读/停用/启用/归档/删除门禁、最后 OWNER 保护、Leader 唯一性、Agent 暂停/恢复、乐观锁、配置完整性校验 |
| `TeamAccessStrategyImplTest` | 2 | 非成员/空入参拒绝、`OBSERVER`/`MEMBER`/`ADMIN`/`OWNER` 分级权限隔离与未知权限 fail-closed |
| `ProjectActiveTeamProviderImplTest` | 2 | 空项目 ID 短路、活跃团队数与团队总数查询委托 |
| `OrgApplicationServiceTest` | 8 | 团队创建（含 v1 版本与事件）、权限/重名拦截、停用/启用/归档/删除生命周期、成员批量添加与项目成员门禁、设 Leader/暂停/恢复/移除事件、配置校验与版本发布、项目成员移除级联监听、`OrgFacade` 全部方法 |
| `TeamControllerTest` | 3 | `@ConditionalOnTeamsRole(TeamsRole.API)` 角色门禁、全部 21 个 REST 接口路由与 `ApiResponse` 统一信封校验 |
| `ArchitectureTest` & `ModularityTest` | 2 | 验证 `..domain..` 零框架依赖与 Spring Modulith 模块封装边界 |

参见[二期接口、升级与验收记录](phase2-acceptance.md)。
