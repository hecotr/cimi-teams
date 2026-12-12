# 账号与认证模块文档（`iam`）

> 本文档说明 `cimiteam-controller/teams-app` 中 `com.cimi.teams.iam` 业务模块的功能范围、六边形分层结构、数据库表结构（`V3__iam_tables.sql`）、对外门面与领域事件、REST 接口契约以及单元测试覆盖情况。
> 权威依据：[一期数据库表结构](../architecture/java/phase1-db-schema.md)（§2）、[一期对外接口文档](../architecture/java/phase1-api.md)（§1–§2）与 [功能清单](../architecture/java/backend-java-features.md)（ACC-001 ~ 004、006、008、009）。

---

## 1. 功能总览与六边形分层

### 1.1 一期覆盖功能

| 功能编号 | 能力说明 | 实现入口 |
|---|---|---|
| ACC-001 / ACC-003 | SSO 首次登录自动建档与企业 IAM 用户资料同步（离职同步自动联动停用） | `IamFacade.syncUserFromSso` / `IamApplicationService` |
| ACC-002 / ACC-009 | 用户停用联动：置为 `DISABLED`、吊销所有未失效刷新令牌并发布 `UserDisabledEvent`（供 IM 强制 KICK 与会话/待办联动） | `POST /api/v1/users/{id}:disable` / `IamApplicationService.disableUser` |
| ACC-004 | 获取当前登录用户信息、平台角色与权限点（未显式分配角色默认视为 `USER`） | `GET /api/v1/auth/me`（兼容 `GET /api/v1/me`） |
| ACC-006 | 按关键字（姓名/工号）与部门检索活跃用户、查询用户详情 | `GET /api/v1/users`、`GET /api/v1/users/{id}` |
| ACC-008 | 签发与原子核销 30 秒一次性 WebSocket 连接票据（基于 Redis `GETDEL` 防重放） | `POST /api/v1/auth/ws-ticket`（兼容 `POST /api/v1/ws/ticket`）、`IamFacade.verifyAndConsumeWsTicket` |

### 1.2 六边形包结构

```text
com.cimi.teams.iam
├── package-info.java                              # @ApplicationModule(displayName = "Identity and access")
├── api/                                           # @NamedInterface("api") 对外契约（跨模块唯一允许依赖的包）
│   ├── package-info.java
│   ├── IamFacade.java                             # 对外门面接口
│   ├── UserSummaryDto.java                        # 用户摘要 DTO（对齐 UserBrief）
│   ├── UserDetailDto.java                         # 用户详情与 /me 响应 DTO
│   ├── SsoUserSyncCommand.java                    # 企业 SSO/IAM 同步命令
│   ├── WsTicketIssueResult.java                   # WS 票据签发结果
│   └── UserDisabledEvent.java                     # 用户停用领域事件（implements DomainEvent）
├── domain/                                        # 纯 Java 领域层（零 Spring/MyBatis/Kafka 导入，ArchitectureTest 强制校验）
│   ├── UserStatus.java                            # ACTIVE / DISABLED 状态枚举
│   ├── BuiltinRole.java                           # 一期内置角色编码常量
│   ├── UserAccount.java                           # 用户聚合根（SSO 建档、资料同步、登录校验、幂等停用）
│   └── WsTicket.java                              # 一次性 WS 票据值对象（30 秒 TTL、单次消费校验）
├── application/                                   # 用例编排与事务边界
│   └── IamApplicationService.java                 # 实现 IamFacade 与全部核心业务用例
├── infrastructure/                                # MyBatis-Plus 持久化与 Redis 票据存储
│   ├── IamUserEntity.java                         # iam_user（extends BaseEntity，含 @Version 乐观锁）
│   ├── IamRoleEntity.java                         # iam_role（extends BaseEntity）
│   ├── IamRolePermissionEntity.java               # iam_role_permission（extends BaseEntity）
│   ├── IamUserRoleEntity.java                     # iam_user_role（extends BaseEntity）
│   ├── IamRefreshTokenEntity.java                 # iam_refresh_token（extends BaseEntity）
│   ├── IamUserMapper.java                         # @Mapper
│   ├── IamRoleMapper.java                         # @Mapper
│   ├── IamRolePermissionMapper.java               # @Mapper
│   ├── IamUserRoleMapper.java                     # @Mapper
│   ├── IamRefreshTokenMapper.java                 # @Mapper
│   ├── WsTicketStore.java                         # 一次性票据存储端口
│   └── RedisWsTicketStore.java                    # 基于 StringRedisTemplate.getAndDelete 的原子消费实现
└── adapter/                                       # REST 入口（@ConditionalOnTeamsRole(TeamsRole.API)）
    ├── DisableUserRequest.java                    # 停用请求体（Bean Validation）
    ├── AuthController.java                        # /api/v1/auth/me、/api/v1/auth/ws-ticket
    └── UserController.java                        # /api/v1/users、/api/v1/users/{id}、/api/v1/users/{id}:disable
```

---

## 2. 数据库表结构（`V3__iam_tables.sql`）

脚本路径：`cimiteam-controller/teams-app/src/main/resources/db/migration/V3__iam_tables.sql`。

启用 `pg_trgm` 扩展，按 `phase1-db-schema.md §0.2` 与 `§2` 建表，5 张表均包含全部 6 个公共字段（`id`、`is_delete`、`create_by`、`create_time`、`update_by`、`update_time`），其中 `iam_user` 额外包含乐观锁字段 `version int4 not null default 0`。

| 表名 | 用途 | 核心索引 |
|---|---|---|
| `iam_user` | 平台用户账号 | `uk_iam_user_sso_subject`、`uk_iam_user_username`、`idx_iam_user_status`、`idx_iam_user_name_trgm`（GIN trgm） |
| `iam_role` | 平台角色 | `uk_iam_role_code (code) WHERE is_delete = 0` |
| `iam_role_permission` | 角色权限点 | `uk_iam_role_permission (role_code, permission) WHERE is_delete = 0` |
| `iam_user_role` | 用户平台角色关联 | `uk_iam_user_role (user_id, role_code) WHERE is_delete = 0`、`idx_iam_user_role_user_id` |
| `iam_refresh_token` | SSO 刷新令牌（仅存哈希） | `uk_iam_refresh_token_hash`、`idx_iam_refresh_token_active_user (user_id) WHERE revoked_at IS NULL AND is_delete = 0` |

### 预置内置角色与权限点

迁移脚本幂等预置以下一期内置角色（`builtin = true`）：

- `SUPER_ADMIN`：全局配置、角色与权限点管理（全部内置权限点）
- `PLATFORM_ADMIN`：平台管理员（`admin:user:manage`、`admin:agent:manage`、`project:create`、`audit:read`、`ops:read`）
- `ADMIN`：管理员（`admin:user:manage`、`admin:agent:manage`、`project:create`、`audit:read`）
- `AUDITOR`：审计员（`audit:read`、`ops:read`）
- `USER`：普通用户（`project:create`；未分配任何角色时自动回退该角色）

---

## 3. 对外门面与领域事件

### 3.1 `IamFacade`（跨模块同步契约）

其他业务模块仅可注入 `com.cimi.teams.iam.api.IamFacade`：

| 方法 | 说明 | 错误码 |
|---|---|---|
| `findUserById(String userId)` | 按 ID 查询用户摘要 | — |
| `findUsersByIds(Collection<String> userIds)` | 批量查询用户摘要映射（空集合直接短路） | — |
| `requireActiveUser(String userId)` | 校验并返回活跃用户 | 不存在 `COMMON_4040`；已停用 `AUTH_4031` |
| `verifyAndConsumeWsTicket(String ticket)` | 原子核销一次性 WS 票据并校验用户活跃，返回 `userId` | 无效/过期/重放 `WS_4011`；用户停用 `AUTH_4031` |
| `syncUserFromSso(SsoUserSyncCommand command)` | SSO 首次建档或资料同步，离职时联动停用 | 参数非法 `COMMON_4000` |

### 3.2 `UserDisabledEvent`（领域事件）

- **事件类型**：`iam.user.disabled`
- **实现接口**：`com.cimi.teams.platform.core.event.DomainEvent`
- **载荷字段**：`eventId`、`userId`、`username`、`reason`、`disabledBy`、`occurredAt`
- **触发时机**：管理员调用停用接口，或 SSO 同步将活跃用户变更为停用状态（幂等保护，已停用用户不重复发布）。
- **下游消费示例**（IM 模块监听强制 KICK 下线）：

```java
@ApplicationModuleListener
public void onUserDisabled(UserDisabledEvent event) {
  wsSessionRegistry.kickUser(event.userId(), "USER_DISABLED");
}
```

---

## 4. REST 接口契约与示例

所有控制器均标注 `@ConditionalOnTeamsRole(TeamsRole.API)`，统一返回 `ApiResponse<T>`。

| 方法 | 路径 | 说明 | 权限要求 |
|---|---|---|---|
| `GET` | `/api/v1/auth/me`（兼容 `/api/v1/me`） | 获取当前登录用户信息、角色与权限点 | 登录用户 |
| `POST` | `/api/v1/auth/ws-ticket`（兼容 `/api/v1/ws/ticket`） | 签发 30 秒一次性 WebSocket 连接票据 | 登录用户 |
| `GET` | `/api/v1/users?keyword=&department=&limit=20` | 检索活跃用户（`limit` 最大 100） | 登录用户 |
| `GET` | `/api/v1/users/{id}` | 获取用户详情 | 登录用户 |
| `POST` | `/api/v1/users/{id}:disable` | 停用用户并触发停用联动事件 | `SUPER_ADMIN` / `PLATFORM_ADMIN` / `ADMIN` |

### 4.1 `GET /api/v1/auth/me` 响应示例

```json
{
  "code": "OK",
  "message": "success",
  "data": {
    "id": "0123456789abcdef0123456789abcdef",
    "username": "E1001",
    "displayName": "张三",
    "email": "zhangsan@example.com",
    "mobile": null,
    "avatarUrl": "https://cdn.example.com/u1.png",
    "department": "平台研发部",
    "status": "ACTIVE",
    "roles": ["USER"],
    "permissions": ["project:create"],
    "lastLoginAt": "2027-01-10T16:00:00+08:00",
    "disabledAt": null
  },
  "traceId": "4bf92f3577b34da6a3ce929d0e0e4736",
  "details": null,
  "timestamp": "2027-01-10T16:00:00.000+08:00"
}
```

### 4.2 `POST /api/v1/auth/ws-ticket` 响应示例

```json
{
  "code": "OK",
  "message": "success",
  "data": {
    "ticket": "8f2a9c...64位随机令牌",
    "expiresIn": 30,
    "url": "wss://teams.example.com/ws"
  },
  "traceId": "4bf92f3577b34da6a3ce929d0e0e4736",
  "details": null,
  "timestamp": "2027-01-10T16:00:00.000+08:00"
}
```

### 4.3 `POST /api/v1/users/{id}:disable` 请求与响应示例

```json
// 请求
{ "reason": "员工离职" }

// 响应
{
  "code": "OK",
  "message": "success",
  "data": {
    "id": "0123456789abcdef0123456789abcdef",
    "username": "E1001",
    "displayName": "张三",
    "email": "zhangsan@example.com",
    "mobile": null,
    "avatarUrl": null,
    "department": "平台研发部",
    "status": "DISABLED"
  },
  "traceId": "4bf92f3577b34da6a3ce929d0e0e4736",
  "details": null,
  "timestamp": "2027-01-10T16:05:00.000+08:00"
}
```

---

## 5. 配置与测试说明

### 5.1 相关配置项

- `teams.ws.url`：签发 WS 票据时返回的接入地址，默认 `wss://localhost:8080/ws`。
- `spring.data.redis.*`：`RedisWsTicketStore` 复用全局 Redis 配置，键前缀固定为 `teams:iam:ws-ticket:`。

### 5.2 单元测试与架构测试覆盖

| 测试类 | 用例数 | 覆盖场景 |
|---|---|---|
| `IamDomainTest` | 4 | `UserStatus` 解析、`UserAccount` 建档/同步/登录/幂等停用/必填校验、`WsTicket` 30 秒 TTL 与一次性消费/过期拒绝 |
| `RedisWsTicketStoreTest` | 3 | Redis 键前缀与 TTL 写入、`getAndDelete` 原子单次消费、空白票据防御 |
| `IamApplicationServiceTest` | 9 | `requireActiveUser`、批量查询、`getCurrentUserProfile` 默认角色与显式角色权限、SSO 建档与离职停用、WS 票据签发/单次核销/停用拦截、用户停用幂等与发事件、用户检索 |
| `IamControllerTest` | 6 | `@ConditionalOnTeamsRole(TeamsRole.API)` 注解校验、`/auth/me` & `/me`、`/auth/ws-ticket` & `/ws/ticket`、401 未登录、用户检索与详情、停用权限拦截（403）与参数校验（400） |
| `ArchitectureTest` | 1 | 验证 `com.cimi.teams..domain..` 零 Spring / MyBatis-Plus / Kafka 依赖 |
| `ModularityTest` | 1 | 验证 Spring Modulith 模块边界与 `iam.api` 公开契约合规 |

本地验证命令（JDK 17）：

```bash
cd cimiteam-controller
./mvnw -pl teams-app -am \
  -Dtest="IamDomainTest,RedisWsTicketStoreTest,IamApplicationServiceTest,IamControllerTest,ArchitectureTest,ModularityTest" \
  -Dsurefire.failIfNoSpecifiedTests=false \
  test spotless:check
```
