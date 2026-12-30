# 平台基础模块文档（`platform-core` / `platform-statemachine` / `platform-expression`）

> 本文档说明 `cimiteam-controller/teams-platform/` 下三个零业务耦合核心基础模块的职责划分、包结构、API 契约、错误码约定、接入方式与单元测试覆盖情况。
> 架构与接口权威来源：[Java 后端技术架构](../architecture/java/backend-java-imple.md)（§4.6、§7）与 [一期对外接口文档](../architecture/java/phase1-api.md)（§0、§20）。

---

## 1. 模块职责与包结构

| Maven 模块 | 根包名 | 定位与职责 | 核心外部依赖 |
|---|---|---|---|
| `platform-core` | `com.cimi.teams.platform.core` | ID 生成、统一错误码与业务异常、统一响应与分页信封、请求上下文及线程传播、领域事件契约 | `slf4j-api`、`spring-core` |
| `platform-statemachine` | `com.cimi.teams.platform.statemachine` | 泛型声明式不可变状态机，支持守卫校验、后置动作、允许命令查询与统一业务异常 | `platform-core` |
| `platform-expression` | `com.cimi.teams.platform.expression` | 基于 Google CEL (`dev.cel:cel`) 的安全沙箱表达式求值器，支持长度限制、变量白名单与有界 LRU 编译缓存 | `platform-core`、`dev.cel:cel` |

### 包结构一览

```text
com.cimi.teams.platform.core
├── id/
│   └── IdGenerator.java                  # 32 位小写无横线十六进制 UUID 生成与校验
├── error/
│   ├── ErrorCode.java                    # 错误码契约接口
│   ├── CommonErrorCode.java              # 平台通用错误码 (COMMON_*)
│   ├── TeamsErrorCode.java               # 一期业务域分段错误码 (AUTH/PRJ/TEAM/IM/TASK/DEC/TODO/FILE/WSP/ART/MB/MCP/GUARD/WS)
│   └── BizException.java                 # 统一业务异常（携带 ErrorCode、message、不可变 details）
├── response/
│   ├── ApiResponse.java                  # 统一对外响应信封 {code, message, data, traceId, details, timestamp}
│   ├── PageResponse.java                 # 页码分页响应 {items, total, page, size}
│   └── CursorPageResponse.java           # 游标分页响应 {items, nextCursor, hasMore}
├── context/
│   ├── ActorType.java                    # 执行主体类型 (HUMAN / AGENT / SYSTEM)
│   ├── EntrySource.java                  # 请求入口来源 (WEB / WS / MCP / GRPC / MQ / SCHEDULER)
│   ├── RequestContext.java               # 不可变请求上下文 record + Builder
│   ├── RequestContextHolder.java         # ThreadLocal + SLF4J MDC 同步持有器
│   └── ContextAwareTaskDecorator.java    # Spring TaskDecorator，跨线程传播并清理上下文与 MDC
└── event/
    └── DomainEvent.java                  # 领域事件基础接口

com.cimi.teams.platform.statemachine
├── StateMachine.java                     # 不可变线程安全泛型状态机
├── StateMachineBuilder.java              # 流式转换规则构建器
└── TransitionResult.java                 # 状态转换结果 record

com.cimi.teams.platform.expression
├── CelSandboxOptions.java                # CEL 沙箱安全配置（长度上限、缓存上限、变量白名单）
└── CelExpressionEvaluator.java           # 安全沙箱表达式求值器（LRU 缓存 + 白名单拦截）
```

---

## 2. 核心类与接口清单

### 2.1 `platform-core`

| 类 / 接口 | 核心方法 | 说明 |
|---|---|---|
| `IdGenerator` | `nextId()`, `isValidId(String)` | 生成/校验匹配 `^[0-9a-f]{32}$` 的 32 位小写十六进制 ID |
| `ErrorCode` | `code()`, `httpStatus()`, `defaultMessage()` | 统一错误码接口，所有错误码枚举实现本接口 |
| `CommonErrorCode` | `COMMON_4000` ~ `COMMON_5030` | 覆盖参数校验、鉴权、版本冲突(`COMMON_4090`)、幂等冲突(`COMMON_4092`)、业务规则(`COMMON_4221`) 等 |
| `TeamsErrorCode` | `AUTH_*` ~ `WS_4011`, `fromCode(String)` | 完整覆盖 `phase1-api.md §20` 全部业务错误码 |
| `BizException` | `getErrorCode()`, `getCode()`, `getHttpStatus()`, `getDetails()` | `details` 构造时做不可变防御性拷贝，供全局异常处理器输出 |
| `ApiResponse<T>` | `ok(T)`, `ok()`, `error(...)`, `isSuccess()` | 成功码固定 `"OK"`，默认消息 `"success"`，时间戳带北京时间 `+08:00` 偏移 |
| `PageResponse<T>` | `of(items, total, page, size)`, `empty(page, size)`, `totalPages()` | 管理后台页码分页，自动校验 `total >= 0, page >= 1, size >= 1` |
| `CursorPageResponse<T>` | `of(items, nextCursor, hasMore)`, `empty()` | 业务列表默认游标分页，内部 `items` 不可变 |
| `RequestContext` | `builder()`, `actorIdentity()` | `actorIdentity()` 统一映射落库 `create_by`/`update_by`（真人 `userId` / Agent `actorId` / `"system"`） |
| `RequestContextHolder` | `set`, `get`, `getOrNull`, `require`, `clear`, `runWith`, `callWith` | 自动同步 SLF4J MDC（`traceId`、`userId`、`actorId`），`runWith`/`callWith` 保证 `finally` 恢复/清理 |
| `ContextAwareTaskDecorator` | `decorate(Runnable)` | 复制父线程 `RequestContext` 与完整 MDC 快照到工作线程，执行后恢复原状态防止线程池复用串号 |
| `DomainEvent` | `eventId()`, `eventType()`, `occurredAt()`, `aggregateId()` | 进程内领域事件与 Outbox 事件的统一抽象 |

### 2.2 `platform-statemachine`

| 类 / 接口 | 核心方法 | 说明 |
|---|---|---|
| `StateMachine<S, C, CTX>` | `builder()`, `fire(S, C, CTX)`, `canFire(S, C, CTX)`, `allowedCommands(S)` | 构建后不可变、线程安全；非法转换或守卫拒绝抛出 `BizException` |
| `StateMachineBuilder<S, C, CTX>` | `transition()`, `addTransition(...)`, `invalidTransitionErrorCode(ErrorCode)`, `build()` | 重复注册相同 `(from, command)` 时立即抛出 `IllegalStateException` |
| `TransitionResult<S, C>` | `fromState()`, `toState()`, `command()`, `occurredAt()` | 不可变转换结果记录 |

### 2.3 `platform-expression`

| 类 / 接口 | 核心方法 | 说明 |
|---|---|---|
| `CelSandboxOptions` | `builder()`, `maxExpressionLength()`, `maxCacheSize()`, `allowedVariables()` | 默认最大长度 2048 字符，默认缓存上限 512 条 |
| `CelExpressionEvaluator` | `evaluateBoolean(String, Map)`, `evaluate(String, Map)`, `cacheSize()` | 长度校验 + 变量白名单双重拦截（编译期 + 运行期）+ 线程安全 LRU 编译缓存 |

---

## 3. 错误码与响应格式约定

### 3.1 统一响应格式（对齐 `phase1-api.md §0.2`）

成功响应：

```json
{
  "code": "OK",
  "message": "success",
  "data": { },
  "traceId": "4bf92f3577b34da6a3ce929d0e0e4736",
  "details": null,
  "timestamp": "2027-01-10T16:00:00.000+08:00"
}
```

失败响应（例如乐观锁冲突 `COMMON_4090` 或任务认领冲突 `TASK_4091`）：

```json
{
  "code": "TASK_4091",
  "message": "任务已被其他成员认领",
  "data": null,
  "traceId": "4bf92f3577b34da6a3ce929d0e0e4736",
  "details": { "currentVersion": 5 },
  "timestamp": "2027-01-10T16:00:00.000+08:00"
}
```

### 3.2 分段错误码摘要（对齐 `phase1-api.md §20`）

| 枚举类 | 错误码分段 | 典型错误码示例 |
|---|---|---|
| `CommonErrorCode` | `COMMON_*` | `COMMON_4000` (400)、`COMMON_4090` (409 乐观锁)、`COMMON_4092` (409 幂等冲突)、`COMMON_4221` (422 业务规则)、`COMMON_4290` (429) |
| `TeamsErrorCode` | `AUTH_*` / `PRJ_*` / `TEAM_*` / `IM_*` / `TASK_*` / `DEC_*` / `TODO_*` / `FILE_*` / `WSP_*` / `ART_*` / `MB_*` / `MCP_*` / `GUARD_*` / `WS_*` | `MB_4091` (409 fencing 过期)、`MB_4092` (409 已有有效租约)、`MB_4291` (429 团队并发上限)、`TODO_4221` (422 待办作废/过期)、`MCP_4031` (403 MCP 凭证无效)、`DEC_4221` (422 真人已锁定决策) |

---

## 4. 接入使用示例

### 4.1 ID 生成与统一响应

```java
String taskId = IdGenerator.nextId();
ApiResponse<String> response = ApiResponse.ok(taskId);
```

### 4.2 请求上下文绑定与异步线程池传播

```java
RequestContext ctx = RequestContext.builder()
    .traceId(IdGenerator.nextId())
    .userId(userId)
    .actorId(userId)
    .actorType(ActorType.HUMAN)
    .projectId(projectId)
    .teamId(teamId)
    .entrySource(EntrySource.WEB)
    .clientIp(clientIp)
    .build();

// 同步作用域：自动同步 MDC 并在 finally 恢复/清理
RequestContextHolder.runWith(ctx, () -> {
    String createBy = RequestContextHolder.require().actorIdentity();
    // 业务逻辑...
});

// Spring 异步线程池配置：注册统一 TaskDecorator
ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
executor.setTaskDecorator(new ContextAwareTaskDecorator());
```

### 4.3 声明式状态机

```java
StateMachine<TaskStatus, TaskCommand, TaskTransitionContext> machine =
    StateMachine.<TaskStatus, TaskCommand, TaskTransitionContext>builder()
        .invalidTransitionErrorCode(TeamsErrorCode.TASK_4220)
        .transition()
            .from(TaskStatus.PENDING)
            .on(TaskCommand.START)
            .to(TaskStatus.RUNNING)
            .guard(TaskTransitionContext::hasAssignee)
            .action(TaskTransitionContext::markStarted)
            .and()
        .build();

TransitionResult<TaskStatus, TaskCommand> result =
    machine.fire(TaskStatus.PENDING, TaskCommand.START, context);
```

### 4.4 CEL 安全沙箱表达式求值

```java
CelSandboxOptions options = CelSandboxOptions.builder()
    .maxExpressionLength(2048)
    .maxCacheSize(512)
    .allowVariable("role", SimpleType.STRING)
    .allowVariable("priority", SimpleType.INT)
    .allowVariable("enabled", SimpleType.BOOL)
    .build();

CelExpressionEvaluator evaluator = new CelExpressionEvaluator(options);
boolean matched = evaluator.evaluateBoolean(
    "role == 'OWNER' && priority >= 3 && enabled",
    Map.of("role", "OWNER", "priority", 5L, "enabled", true));
```

---

## 5. 单元测试覆盖清单

| 模块 | 测试类 | 用例数 | 核心覆盖场景 |
|---|---|---|---|
| `platform-core` | `IdGeneratorTest` | 3 | 32 位小写十六进制正则校验、1000 批量唯一性、非法格式（空/长度/大写/横线/非十六进制）拒绝 |
| `platform-core` | `ErrorCodeAndBizExceptionTest` | 4 | `phase1-api.md §20` 关键错误码与 HTTP 状态码校验、跨枚举唯一性、`BizException` 不可变 `details` 与默认消息回退 |
| `platform-core` | `ResponseModelTest` | 4 | `ApiResponse.ok`/`error`、上下文 `traceId` 自动填充、北京时间偏移、`PageResponse` 总页数与参数校验、`CursorPageResponse` 不可变性 |
| `platform-core` | `RequestContextAndDecoratorTest` | 3 | `actorIdentity()` 按主体类型解析、嵌套 `runWith` 与异常场景 MDC 恢复、`ContextAwareTaskDecorator` 复用线程池防串号验证 |
| `platform-core` | `DomainEventTest` | 1 | `DomainEvent` 基础元数据契约校验 |
| `platform-statemachine` | `StateMachineTest` | 6 | 合法转换与动作执行、守卫拒绝不执行动作、非法转换自定义错误码、`canFire`/`allowedCommands`、重复规则快速失败、多线程并发安全 |
| `platform-expression` | `CelExpressionEvaluatorTest` | 7 | 布尔与非布尔求值、非布尔结果拦截、空/超长表达式拦截、运行期与编译期变量白名单阻断、非法语法拦截、LRU 有界缓存淘汰、多线程并发安全 |
