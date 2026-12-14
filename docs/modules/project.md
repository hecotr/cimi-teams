# 项目管理模块文档（`project`）

> 本文档说明 `teams-app` 中 `com.cimi.teams.project`（项目与项目成员管理）业务模块的职责边界、六边形分层架构、Flyway 表结构、对外 `ProjectFacade` 与领域事件契约、REST 接口及单元测试覆盖情况。
> 架构与接口权威来源：[一期数据库表结构](../architecture/java/phase1-db-schema.md)（§0.2、§3）、[一期对外接口文档](../architecture/java/phase1-api.md)（§3）与 [功能清单](../architecture/java/backend-java-features.md)（PRJ-001 ~ PRJ-008）。

---

## 1. 功能总览（PRJ-001 ~ PRJ-008）

| 编号 | 功能 | 核心业务规则 |
|---|---|---|
| PRJ-001 | 新建项目 | 编码规范化为大写且唯一（2~32 位，字母开头）；创建人自动成为项目 `OWNER` |
| PRJ-002 | 编辑项目 | 仅项目 `OWNER` / `ADMIN`（或平台 `SUPER_ADMIN`）可修改名称与描述；支持乐观锁 `expectedVersion`；已归档项目只读禁止修改 |
| PRJ-003 | 我参与的项目列表 | 返回当前用户参与的全部项目及 `myRole`、`teamCount`，支持按 `status` 与 `keyword`（名称/编码）筛选 |
| PRJ-004 | 项目详情 | 仅项目成员（或平台 `SUPER_ADMIN`）可查看，返回基本信息、当前用户角色与团队数 |
| PRJ-005 | 归档 / 取消归档 | 仅项目 `OWNER`（或 `SUPER_ADMIN`）可操作；归档前校验项目下无启用中的团队（否则返回 `PRJ_4221`），归档成功后发布 `ProjectArchivedEvent` |
| PRJ-006 | 项目成员列表与批量添加 | `OWNER` / `ADMIN` 可批量添加成员；重复添加已有成员返回 `COMMON_4091`；仅 `OWNER` 可新增 `OWNER`；已归档项目禁止变更成员 |
| PRJ-007 | 移除项目成员 | `OWNER` / `ADMIN` 可移除成员（仅 `OWNER` 可移除其他 `OWNER`）；禁止移除最后一名 `OWNER`（返回 `COMMON_4221`）；移除后发布 `ProjectMemberRemovedEvent` 供 `org` 模块级联移出团队 |
| PRJ-008 | 修改项目成员角色 | 仅项目 `OWNER`（或 `SUPER_ADMIN`）可修改角色（`OWNER` / `ADMIN` / `MEMBER`）；禁止降级最后一名 `OWNER` |

---

## 2. 六边形包结构

```text
com.cimi.teams.project
├── package-info.java                            # @ApplicationModule(displayName = "Projects")
├── api/                                         # @NamedInterface("api") — 唯一对外可见包
│   ├── package-info.java
│   ├── ProjectFacade.java                       # 跨模块门面契约
│   ├── ProjectSummaryDto.java                   # 项目摘要/详情 DTO
│   ├── ProjectMemberDto.java                    # 项目成员 DTO
│   ├── ProjectArchivedEvent.java                # 项目归档领域事件 (project.archived)
│   ├── ProjectMemberRemovedEvent.java           # 项目成员移除领域事件 (project.member.removed)
│   └── ProjectActiveTeamProvider.java           # 可选 SPI：供 org 模块注入项目团队计数
├── domain/                                      # 纯 Java 领域层（零 Spring/MyBatis/Kafka 依赖）
│   ├── ProjectStatus.java                       # ACTIVE / ARCHIVED
│   ├── ProjectMemberRole.java                   # OWNER / ADMIN / MEMBER
│   └── ProjectDomainRules.java                  # 编码/名称校验、归档只读、最少一名 OWNER、乐观锁校验
├── application/                                 # 用例编排与事务边界
│   ├── CreateProjectCommand.java
│   ├── UpdateProjectCommand.java
│   ├── AddProjectMemberItem.java
│   ├── ProjectListQuery.java
│   └── ProjectApplicationService.java           # 实现 ProjectFacade 与 PRJ-001 ~ PRJ-008
├── infrastructure/                              # 持久化与安全策略适配器
│   ├── ProjectEntity.java                       # 映射 prj_project（继承 BaseEntity + @Version）
│   ├── ProjectMemberEntity.java                 # 映射 prj_project_member（继承 BaseEntity）
│   ├── ProjectMapper.java                       # @Mapper
│   ├── ProjectMemberMapper.java                 # @Mapper
│   └── ProjectAccessStrategyImpl.java           # 实现 ProjectAccessStrategy，自动接入 platform-security
└── adapter/                                     # REST 入站适配器
    ├── CreateProjectRequest.java
    ├── UpdateProjectRequest.java
    ├── AddProjectMembersRequest.java
    ├── UpdateProjectMemberRoleRequest.java
    └── ProjectController.java                   # @ConditionalOnTeamsRole(TeamsRole.API)
```

---

## 3. 数据库表结构（`V4__project_tables.sql`）

脚本位置：`cimiteam-controller/teams-app/src/main/resources/db/migration/V4__project_tables.sql`。

两张表均包含完整 6 个公共字段（`id`、`is_delete`、`create_by`、`create_time`、`update_by`、`update_time`），所有逻辑删除表的唯一索引均带 `WHERE is_delete = 0`。

| 表名 | 关键业务字段 | 索引与约束 |
|---|---|---|
| `prj_project` | `code`、`name`、`description`、`owner_user_id`、`status`、`archived_at`、`external_ref`、`version` | `uk_prj_project_code (code) WHERE is_delete = 0`、`idx_prj_project_status (status) WHERE is_delete = 0`、`idx_prj_project_owner (owner_user_id) WHERE is_delete = 0` |
| `prj_project_member` | `project_id`（FK → `prj_project.id`）、`user_id`、`role`、`joined_at` | `uk_prj_project_member (project_id, user_id) WHERE is_delete = 0`、`idx_prj_project_member_user (user_id) WHERE is_delete = 0` |

---

## 4. 对外契约（`ProjectFacade`、领域事件与权限策略）

### 4.1 `ProjectFacade`

| 方法 | 说明 |
|---|---|
| `Optional<ProjectSummaryDto> findById(String projectId)` | 按 ID 查询项目摘要 |
| `ProjectSummaryDto requireActiveProject(String projectId)` | 要求项目存在且为 `ACTIVE`，否则抛出 `COMMON_4040` / `COMMON_4221` |
| `boolean isProjectMember(String projectId, String userId)` | 判断用户是否为项目有效成员 |
| `boolean hasProjectAdminRole(String projectId, String userId)` | 判断用户是否为项目 `OWNER` 或 `ADMIN` |

### 4.2 领域事件（实现 `DomainEvent`）

- **`ProjectArchivedEvent`**（`eventType = "project.archived"`）：携带 `projectId`、`projectCode`、`operatorUserId`、`occurredAt`。
- **`ProjectMemberRemovedEvent`**（`eventType = "project.member.removed"`）：携带 `projectId`、`removedUserId`、`operatorUserId`、`occurredAt`，供 `org` 模块监听并级联移出该项目下所有团队。

### 4.3 `ProjectAccessStrategyImpl` 权限接入

`ProjectAccessStrategyImpl` 注册为 Spring `@Component`，会被 `PlatformSecurityAutoConfiguration` 自动注入 `DefaultTeamsPermissionEvaluator`：

- `project:read` / `read` / `member`（或空权限）：任意项目成员放行；
- `project:manage` / `project:write` / `project:admin` / `team:create`：`OWNER` / `ADMIN` 放行；
- `project:owner` / `project:archive` / `project:member:role`：仅 `OWNER` 放行；
- 未知权限标识默认拒绝（fail-closed）。

### 4.4 `ProjectActiveTeamProvider` 扩展点

为避免 `project` 与 `org` 产生 Spring Modulith 循环依赖，`project` 在 `api/` 中定义了可选 SPI `ProjectActiveTeamProvider`。`org` 模块实现并注册该 Bean 后，`archiveProject` 将自动校验 `countEnabledTeams(projectId) == 0`，项目列表与详情也会自动展示真实 `teamCount`。

---

## 5. REST 接口契约与示例

基础路径：`/api/v1/projects`（仅在 `TeamsRole.API` 角色启用）。

| 方法 | 路径 | 说明 | 权限 |
|---|---|---|---|
| `POST` | `/api/v1/projects` | 新建项目，创建者成为 `OWNER` | 登录用户 |
| `GET` | `/api/v1/projects?status=&keyword=` | 我参与的项目列表 | 登录用户 |
| `GET` | `/api/v1/projects/{id}` | 项目详情 | 项目成员 |
| `PATCH` | `/api/v1/projects/{id}` | 修改名称、描述（支持 `expectedVersion`） | 项目 `OWNER` / `ADMIN` |
| `POST` | `/api/v1/projects/{id}:archive` | 归档项目 | 项目 `OWNER` |
| `POST` | `/api/v1/projects/{id}:unarchive` | 取消归档 | 项目 `OWNER` |
| `GET` | `/api/v1/projects/{id}/members` | 项目成员列表 | 项目成员 |
| `POST` | `/api/v1/projects/{id}/members` | 批量添加成员 | 项目 `OWNER` / `ADMIN` |
| `PATCH` | `/api/v1/projects/{id}/members/{userId}` | 修改成员角色 | 项目 `OWNER` |
| `DELETE` | `/api/v1/projects/{id}/members/{userId}` | 移除成员 | 项目 `OWNER` / `ADMIN` |

### 请求示例

```json
// POST /api/v1/projects
{
  "code": "CONN-AUTH",
  "name": "连接器授权改造",
  "description": "一期核心改造项目"
}

// PATCH /api/v1/projects/{id}
{
  "name": "连接器授权改造（一期）",
  "description": "补充权限隔离要求",
  "expectedVersion": 0
}

// POST /api/v1/projects/{id}/members
{
  "members": [
    { "userId": "3f2b9c0e8d7a4e1f9b6c5a4d3e2f1a0b", "role": "ADMIN" }
  ]
}

// PATCH /api/v1/projects/{id}/members/{userId}
{
  "role": "MEMBER"
}
```

---

## 6. 单元测试与架构验证

执行以下命令运行 `project` 模块全部单元测试、ArchUnit 架构规则校验、Spring Modulith 模块边界校验以及 Spotless 格式检查：

```bash
cd cimiteam-controller
JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home \
  ./mvnw -pl teams-app -am \
  -Dtest="com.cimi.teams.project..*,ArchitectureTest,ModularityTest" \
  -Dsurefire.failIfNoSpecifiedTests=false \
  test spotless:check
```

| 测试类 | 覆盖范围 |
|---|---|
| `ProjectDomainRulesTest` | 项目编码规范化/格式校验、名称与描述长度校验、归档只读门禁、存在启用团队拒绝归档（`PRJ_4221`）、防止移除/降级最后一名 `OWNER`、乐观锁版本冲突（`COMMON_4090`）、枚举解析 |
| `ProjectApplicationServiceTest` | PRJ-001~008 全用例：创建自动加 OWNER、重复编码拦截、列表筛选、归档后禁止修改、无权限拒绝、归档事件发布、取消归档、重复添加成员拦截、防止移除/降级最后一名 OWNER、移除成员事件发布、`ProjectFacade` 契约 |
| `ProjectAccessStrategyImplTest` | 非成员拒绝、`MEMBER`/`ADMIN`/`OWNER` 分级权限隔离、未知权限 fail-closed 拒绝 |
| `ProjectControllerTest` | 全部 10 个 REST 接口路径、参数绑定与统一 `ApiResponse` 响应信封校验 |
| `ArchitectureTest` & `ModularityTest` | 校验 `..domain..` 零框架依赖与 Spring Modulith 模块封装边界 |

参见[二期接口、升级与验收记录](phase2-acceptance.md)。
