# 平台基础模块文档（`platform-data` / `platform-web` / `platform-security`）

> 本文档说明 `cimiteam-controller/teams-platform/` 下数据访问、Web 基础治理与安全鉴权三个平台基础模块以及 Flyway 平台能力表脚本 `V2__platform_capability_tables.sql` 的职责划分、包结构、核心契约、接入方式与单元测试覆盖情况。
> 架构与接口权威来源：[一期数据库表结构](../architecture/java/phase1-db-schema.md)（§0、§17）、[Java 后端技术架构](../architecture/java/backend-java-imple.md)（§4.6、§7、§12）与 [一期对外接口文档](../architecture/java/phase1-api.md)（§0、§20）。

---

## 1. 模块职责与包结构

| Maven 模块 | 根包名 | 定位与职责 | 自动配置类 |
|---|---|---|---|
| `platform-data` | `com.cimi.teams.platform.data` | 公共审计字段基类 `BaseEntity`、MyBatis-Plus 自动填充与拦截器（PostgreSQL 分页 + 乐观锁）、基于数据库的接口幂等存储服务 | `MybatisPlusConfig` |
| `platform-web` | `com.cimi.teams.platform.web` | 全局 REST 异常统一转换、HTTP 请求上下文与 `X-Trace-Id` 过滤器、Java 17 有界隔离线程池配置、`@Idempotent` 接口声明注解 | `PlatformWebAutoConfiguration`、`TeamsThreadPoolConfig` |
| `platform-security` | `com.cimi.teams.platform.security` | 不可变主体 `TeamsPrincipal`、统一权限评估接口 `TeamsPermissionEvaluator` 与策略扩展点、Spring Security 到 `RequestContext` 桥接 | `PlatformSecurityAutoConfiguration` |

### 包结构一览

```text
com.cimi.teams.platform.data
├── entity/
│   └── BaseEntity.java                          # 6 个公共字段抽象基类（id/isDelete/createBy/createTime/updateBy/updateTime）
├── handler/
│   └── AuditMetaObjectHandler.java              # 从 RequestContextHolder 自动填充审计字段（缺省 "system"，北京时间）
├── idempotency/
│   ├── IdempotencyStatus.java                   # PROCESSING / DONE 状态枚举
│   ├── IdempotencyRecordEntity.java             # 映射 idempotency_record 表
│   ├── IdempotencyRecordMapper.java             # MyBatis-Plus Mapper (@Mapper)
│   ├── IdempotencyCheckResult.java              # 幂等检查结果 (ACQUIRED / REPLAY / IN_PROGRESS)
│   └── IdempotencyService.java                  # 幂等检查、占位、回放、冲突检测 (COMMON_4092)
└── config/
    └── MybatisPlusConfig.java                   # @AutoConfiguration：PostgreSQL 分页 + 乐观锁 + 审计填充 + 幂等服务

com.cimi.teams.platform.web
├── exception/
│   └── GlobalExceptionHandler.java              # @RestControllerAdvice：统一异常转换与脱敏兜底
├── filter/
│   └── RequestContextFilter.java                # OncePerRequestFilter：X-Trace-Id 提取/生成、上下文绑定与 finally 清理
├── idempotency/
│   └── Idempotent.java                          # Controller 方法级幂等声明注解 (Idempotency-Key)
└── config/
    ├── PlatformWebAutoConfiguration.java        # @AutoConfiguration：注册 GlobalExceptionHandler 与 RequestContextFilter
    └── TeamsThreadPoolConfig.java               # @AutoConfiguration：Java 17 有界隔离线程池 (imPush/externalCall/asyncEvent)

com.cimi.teams.platform.security
├── principal/
│   └── TeamsPrincipal.java                      # 不可变主体 record (userId/username/displayName/actorType/roles)
├── permission/
│   ├── TeamsPermissionEvaluator.java            # 统一权限评估接口 (hasProjectAccess/hasTeamAccess/hasRole)
│   ├── ProjectAccessStrategy.java               # 项目权限策略扩展点（供 project 模块实现）
│   ├── TeamAccessStrategy.java                  # 团队权限策略扩展点（供 org 模块实现）
│   └── DefaultTeamsPermissionEvaluator.java     # 默认 fail-closed 实现（SUPER_ADMIN 放行，其余委托策略）
├── context/
│   ├── CurrentUserResolver.java                 # 从 SecurityContextHolder (JWT/UserDetails/TeamsPrincipal) 解析主体
│   └── PrincipalContextBridge.java              # 将 TeamsPrincipal 合并填充至 RequestContextHolder
└── config/
    └── PlatformSecurityAutoConfiguration.java   # @AutoConfiguration：注册安全组件（不定义 SecurityFilterChain）
```

---

## 2. 数据库迁移基线（`V2__platform_capability_tables.sql`）

脚本位置：`cimiteam-controller/teams-app/src/main/resources/db/migration/V2__platform_capability_tables.sql`。

严格对齐 `phase1-db-schema.md §0.2` 与 `§17.1–§17.3`，三张平台能力表均包含全部 6 个公共字段（`id varchar(64) primary key`、`is_delete int2 not null default 0`、`create_by varchar(32) not null`、`create_time timestamp not null default now()`、`update_by varchar(32) not null`、`update_time timestamp not null default now()`）：

| 表名 | 用途 | 关键唯一/查询索引 |
|---|---|---|
| `outbox_event` | Transactional Outbox，保障领域事件可靠投递 Kafka | `idx_outbox_pending (create_time) WHERE status = 'NEW'`、`idx_outbox_retry (next_retry_at) WHERE status IN ('NEW', 'FAILED')` |
| `inbox_record` | 消费端幂等去重 | `uk_inbox_consumer_event (consumer, event_id) WHERE is_delete = 0`、`idx_inbox_processed_at (processed_at)` |
| `idempotency_record` | HTTP / API 写接口幂等存储（默认 24 小时 TTL） | `uk_idempotency_key_principal (idem_key, principal_id) WHERE is_delete = 0`、`idx_idempotency_expires_at (expires_at)` |

---

## 3. 核心能力与契约说明

### 3.1 `platform-data`

- **`BaseEntity`**：所有业务实体与平台能力实体继承该抽象基类。主键使用 `IdType.ASSIGN_UUID`（32 位无横线 UUID），逻辑删除使用 `@TableLogic(value = "0", delval = "1")`，时间字段采用 `LocalDateTime`（北京时间 `Asia/Shanghai`），与 PostgreSQL `timestamp` 原生匹配。`version` 乐观锁字段按需在具体业务实体中声明。
- **`AuditMetaObjectHandler`**：插入时填充 `isDelete=0`、`createBy`、`createTime`、`updateBy`、`updateTime`；更新时强制刷新 `updateBy` 与 `updateTime`。操作人统一取自 `RequestContextHolder`（`actorIdentity()`），无上下文时回退为 `"system"`。
- **`MybatisPlusConfig`**：通过 Spring Boot `AutoConfiguration.imports` 自动装配，配置 `PaginationInnerInterceptor(DbType.POSTGRE_SQL)`（单页上限 `1000` 防无界查询）与 `OptimisticLockerInnerInterceptor`；当容器存在 `IdempotencyRecordMapper` 时自动注册 `IdempotencyService`。
- **`IdempotencyService`**：
  - `computeRequestHash(String)`：计算 SHA-256 64 位小写十六进制请求摘要。
  - `checkAndAcquire(idemKey, principalId, requestHash[, ttl])`：
    - 校验 `idemKey` 非空且长度 `≤ 128`（非法抛出 `COMMON_4000`）。
    - 新建或覆盖已过期记录 → 写入 `PROCESSING` 并返回 `Outcome.ACQUIRED`。
    - 命中未过期且 `request_hash` 相同的 `DONE` 记录 → 返回 `Outcome.REPLAY` 供调用方回放首次响应。
    - 命中未过期且 `request_hash` 相同的 `PROCESSING` 记录 → 返回 `Outcome.IN_PROGRESS`。
    - 命中未过期但 `request_hash` 不同的记录 → 抛出 `BizException(CommonErrorCode.COMMON_4092)`（HTTP 409）。
  - `complete(...)`：将记录置为 `DONE` 并持久化 `response_code` 与 `response_body`。
  - `releaseOnFailure(...)`：业务执行异常时清理 `PROCESSING` 占位记录，允许调用方重试。

### 3.2 `platform-web`

- **`GlobalExceptionHandler`**：统一异常映射契约如下：

| 异常类型 | HTTP 状态码 | 错误码 | 说明 |
|---|---|---|---|
| `BizException` | `ex.getHttpStatus()` | `ex.getCode()` | 透传 `message`、`details` 与 `traceId` |
| `MethodArgumentNotValidException` | `400` | `COMMON_4000` | `details.fieldErrors` 返回字段级校验明细 |
| `ConstraintViolationException` | `400` | `COMMON_4000` | `details.fieldErrors` 返回参数约束明细 |
| `HttpMessageNotReadableException` | `400` | `COMMON_4000` | 请求体 JSON 解析失败 |
| `OptimisticLockingFailureException` | `409` | `COMMON_4090` | 乐观锁并发冲突 |
| `AccessDeniedException` | `403` | `COMMON_4030` | 权限不足 |
| `Exception`（兜底） | `500` | `COMMON_5000` | 记录服务端 ERROR 日志，仅返回通用文案，不泄露堆栈或内部异常信息 |

- **`RequestContextFilter`**：优先复用合法的请求头 `X-Trace-Id`（缺省或超长时通过 `IdGenerator.nextId()` 生成），提取 `X-Project-Id`、`X-Team-Id` 与客户端 IP（`X-Forwarded-For` 首段回退 `remoteAddr`），以 `EntrySource.WEB` 绑定 `RequestContextHolder`，回写响应头 `X-Trace-Id`，并在 `finally` 中严格执行 `RequestContextHolder.clear()`。
- **`TeamsThreadPoolConfig`**：遵循 Java 17 无虚拟线程下的有界隔离规范（禁止 `Executors.new*`），全部线程池统一挂载 `ContextAwareTaskDecorator` 并开启优雅停机：

| Bean 名称 | 线程名前缀 | Core / Max | 有界队列容量 | 拒绝策略 | 适用场景 |
|---|---|---|---|---|---|
| `imPushExecutor` | `teams-im-push-` | `8 / 32` | `2000` | `AbortPolicy` | IM WebSocket 实时推送扇出（不阻塞调用线程） |
| `externalCallExecutor` | `teams-ext-call-` | `8 / 32` | `200` | `AbortPolicy` | AI 网关、文件服务、SSO 等外部依赖隔离调用 |
| `asyncEventExecutor` | `teams-async-evt-` | `4 / 16` | `500` | `CallerRunsPolicy` | 进程内轻量异步事件与后台任务 |

- **`@Idempotent`**：标注在 Controller 写接口方法上，声明 `headerName`（默认 `"Idempotency-Key"`）、`required`（默认 `false`）与 `ttlSeconds`（默认 `86400`）。

### 3.3 `platform-security`

- **`TeamsPrincipal`**：不可变 `record`，承载 `userId`、`username`、`displayName`、`actorType`（默认 `ActorType.HUMAN`）与不可变 `roles` 集合。
- **`TeamsPermissionEvaluator` & `DefaultTeamsPermissionEvaluator`**：默认采用 **fail-closed** 策略（除 `SUPER_ADMIN` 外均默认拒绝）；后续 `project` 与 `org` 模块只需向容器注册 `ProjectAccessStrategy`、`TeamAccessStrategy` Bean 即可完成注入。
- **`CurrentUserResolver` & `PrincipalContextBridge`**：兼容生产 JWT（`JwtAuthenticationToken`，解析 `user_id`/`uid`/`sub`、`preferred_username`、`name`、`roles`、`actor_type`）与开发/测试 `UserDetails` / `TeamsPrincipal`；`PrincipalContextBridge.enrichCurrentContext()` 将主体身份合并进当前线程 `RequestContext` 且保留已有 `traceId`/`projectId`/`teamId`/`clientIp`。
- **与 `teams-app` 安全配置隔离**：`PlatformSecurityAutoConfiguration` 不声明 `SecurityFilterChain`，与 `teams-app` 中已有的 `SecurityConfig` 零冲突。

---

## 4. 接入使用示例

### 4.1 业务实体继承 `BaseEntity`

```java
@TableName("prj_project")
public class ProjectEntity extends BaseEntity {
  private String code;
  private String name;
  @Version private Integer version;
}
```

### 4.2 写接口声明幂等与使用有界线程池

```java
@PostMapping("/messages:toTask")
@Idempotent(required = true, ttlSeconds = 86_400L)
public ApiResponse<TaskDto> createTaskFromMessages(@RequestBody CreateTaskRequest request) {
  return ApiResponse.ok(taskApplicationService.create(request));
}
```

### 4.3 业务模块注入权限策略

```java
@Bean
ProjectAccessStrategy projectAccessStrategy(ProjectMemberRepository repository) {
  return (principal, projectId, permission) ->
      repository.hasPermission(principal.userId(), projectId, permission);
}
```

---

## 5. 单元测试覆盖清单

| 模块 | 测试类 | 用例数 | 核心覆盖场景 |
|---|---|---|---|
| `platform-data` | `AuditMetaObjectHandlerTest` | 5 | 无上下文回退 `system`、真人/Agent 主体自动填充、更新强制刷新 `updateBy`/`updateTime`、`BaseEntity` MyBatis-Plus 注解校验 |
| `platform-data` | `IdempotencyServiceTest` | 9 | 首次占位、同摘要 `DONE` 回放、同摘要 `PROCESSING` 返回处理中、异摘要抛出 `COMMON_4092`、过期记录替换、并发 `DuplicateKeyException` 竞争处理、非法/超长键拦截、`complete` 回写、SHA-256 摘要确定性 |
| `platform-data` | `MybatisPlusConfigTest` | 1 | 自动配置注册 PostgreSQL 分页拦截器、乐观锁拦截器与审计填充处理器 |
| `platform-web` | `GlobalExceptionHandlerTest` | 7 | `BizException` 状态码/详情透传、Bean Validation 与约束违反 `fieldErrors`、JSON 不可读 400、乐观锁 409、权限拒绝 403、兜底 500 脱敏不泄露内部信息 |
| `platform-web` | `RequestContextFilterTest` | 3 | 透传 `X-Trace-Id`/`X-Project-Id`/`X-Team-Id`/`X-Forwarded-For`、缺失时自动生成 32 位 UUID、下游抛异常时 `finally` 严格清理上下文 |
| `platform-web` | `TeamsThreadPoolConfigTest` | 2 | 三个有界线程池边界与前缀校验、跨线程 `RequestContext` 传播、`@Idempotent` 默认属性校验 |
| `platform-security` | `TeamsPrincipalTest` | 3 | 不可变角色防御性拷贝、默认 `ActorType.HUMAN`、空白 `userId` 快速失败 |
| `platform-security` | `DefaultTeamsPermissionEvaluatorTest` | 3 | 无策略默认拒绝（fail-closed）、`SUPER_ADMIN` 放行、自定义项目/团队策略委托 |
| `platform-security` | `CurrentUserResolverAndBridgeTest` | 5 | JWT/UserDetails 解析、匿名/未登录返回空及 `requireCurrentUser` 抛 `COMMON_4010`、`PrincipalContextBridge` 合并保留 `traceId`/作用域、自动配置不冲突 `SecurityFilterChain` |
