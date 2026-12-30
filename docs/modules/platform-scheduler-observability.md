# 平台基础模块文档（`platform-scheduler` / `platform-observability`）

> 本文档说明 `cimiteam-controller/teams-platform/` 下 `platform-scheduler`（分布式锁与调度基础设施）和 `platform-observability`（统一指标与链路上下文传播）的职责划分、包结构、API 契约、自动装配机制、接入示例与单元测试覆盖情况。
> 架构与规范权威来源：[Java 后端技术架构](../architecture/java/backend-java-imple.md)（§4.6、§7、§14）与 [平台核心基础模块文档](platform-core.md)。

---

## 1. 模块职责与包结构

| Maven 模块 | 根包名 | 定位与职责 | 核心外部依赖 |
|---|---|---|---|
| `platform-scheduler` | `com.cimi.teams.platform.scheduler` | Redisson 分布式短租约锁、ShedLock 单活定时锁自动装配、一期持久化定时任务命名常量 | `platform-core`、`platform-data`、`redisson-spring-boot-starter`、`shedlock-spring`、`shedlock-provider-jdbc-template`、`db-scheduler-spring-boot-starter` |
| `platform-observability` | `com.cimi.teams.platform.observability` | Micrometer 统一业务/线程池指标封装、跨 MQ/gRPC/WebSocket 边界 W3C `traceparent` 与 `X-Trace-Id` 传播及 MDC 同步 | `platform-core`、`spring-boot-starter-actuator`、`spring-boot-starter-opentelemetry`、`micrometer-registry-prometheus`、`logstash-logback-encoder` |

### 包结构一览

```text
com.cimi.teams.platform.scheduler
├── DistributedLockService.java                 # 分布式短租约锁接口（executeWithLock / tryExecuteWithLock）
├── RedissonDistributedLockService.java         # Redisson RLock 实现（冲突 4090、中断标志恢复、安全释放）
├── ShedLockAutoConfiguration.java              # ShedLock JDBC 自动装配（shedlock 表、DB 时间、PT5M）
├── DistributedLockAutoConfiguration.java       # RedissonClient 条件装配 DistributedLockService
└── SchedulerTaskNaming.java                    # 一期持久化/单活定时任务名称常量

com.cimi.teams.platform.observability
├── TeamsMetrics.java                           # Micrometer Counter / Timer / Callable / ThreadPool Gauge 封装
├── TraceContextPropagator.java                 # W3C traceparent / X-Trace-Id 提取注入与 SLF4J MDC 同步工具
└── ObservabilityAutoConfiguration.java         # MeterRegistry 条件装配 TeamsMetrics
```

---

## 2. 核心类与接口清单

### 2.1 `platform-scheduler`

| 类 / 接口 | 核心方法 / 常量 | 说明 |
|---|---|---|
| `DistributedLockService` | `executeWithLock(lockKey, waitTime, leaseTime, action)`<br>`tryExecuteWithLock(lockKey, waitTime, leaseTime, action)` | 分布式短租约互斥契约；强一致业务（如 Mailbox 领取）仍以数据库行锁 + `fencing_token` 为准 |
| `RedissonDistributedLockService` | 实现 `DistributedLockService` | <ul><li>未获取到锁时：`executeWithLock` 抛出 `BizException(CommonErrorCode.COMMON_4090)`，`tryExecuteWithLock` 返回 `Optional.empty()`</li><li>释放前严格校验 `lock.isHeldByCurrentThread()`，避免租约过期后误删其他实例持有的锁</li><li>捕获 `InterruptedException` 立即执行 `Thread.currentThread().interrupt()` 恢复中断标志</li><li>允许 `action` 返回 `null` 而不误判为锁冲突</li></ul> |
| `ShedLockAutoConfiguration` | `SHEDLOCK_TABLE_NAME = "shedlock"`<br>`DEFAULT_LOCK_AT_MOST_FOR = "PT5M"`<br>`lockProvider(DataSource)` | `@AutoConfiguration` + `@ConditionalOnBean(DataSource.class)`，注册 `JdbcTemplateLockProvider`（`usingDbTime()` 消除多实例时钟漂移）并启用 `@EnableSchedulerLock(defaultLockAtMostFor = "PT5M")` |
| `DistributedLockAutoConfiguration` | `distributedLockService(RedissonClient)` | 当容器存在 `RedissonClient` 且未自定义 `DistributedLockService` 时自动注册默认实现 |
| `SchedulerTaskNaming` | `MAILBOX_WAKE_SCAN = "mailbox-wake-scan"`<br>`LEASE_RECONCILE = "lease-reconcile"`<br>`OUTBOX_RELAY = "outbox-relay"`<br>`TODO_OVERDUE_SCAN = "todo-overdue-scan"` | 一期 `db-scheduler`（`scheduled_tasks` 表）与 `shedlock` 任务名统一常量，避免魔法字符串 |

### 2.2 `platform-observability`

| 类 / 接口 | 核心方法 / 常量 | 说明 |
|---|---|---|
| `TeamsMetrics` | `incrementCounter(name, tags...)`<br>`recordTimer(name, duration, tags...)`<br>`recordCallable(name, supplier, tags...)`<br>`bindThreadPoolMetrics(poolName, executor)` | 统一 Micrometer 指标封装；`recordCallable` 在 `finally` 中结束计时不吞异常；`bindThreadPoolMetrics` 按 `backend-java-imple.md §4.6` 暴露：<br>- `teams.threadpool.active`（活跃线程数）<br>- `teams.threadpool.queue.size`（队列长度）<br>- `teams.threadpool.completed.tasks`（累计完成任务数）<br>均带 `pool=<poolName>` 标签，纳入 Prometheus 告警 |
| `TraceContextPropagator` | `HEADER_TRACEPARENT = "traceparent"`<br>`HEADER_TRACE_ID = "X-Trace-Id"`<br>`extractTraceId(headers)`<br>`extractAndBindMdc(headers)`<br>`inject(targetHeaders)` / `inject(targetHeaders, traceId)`<br>`runWithExtractedTrace(headers, action)`<br>`callWithExtractedTrace(headers, supplier)`<br>`parseTraceparentTraceId(traceparent)`<br>`formatTraceparent(traceId, spanId)` | 跨 MQ / gRPC / WebSocket 边界的链路上下文传播工具：<ul><li>提取优先级：合法 W3C `traceparent`（非全零 32 位 traceId 与 16 位 spanId，大小写不敏感匹配头名）→ `X-Trace-Id` 兜底</li><li>注入优先级：`RequestContextHolder` → SLF4J `MDC` → `IdGenerator.nextId()`，同时写入 `X-Trace-Id` 与标准 `traceparent`</li><li>`runWithExtractedTrace` / `callWithExtractedTrace` 在 `finally` 中恢复原 MDC 值，防止线程池复用串号</li></ul> |
| `ObservabilityAutoConfiguration` | `teamsMetrics(MeterRegistry)` | `@AutoConfiguration` + `@ConditionalOnBean(MeterRegistry.class)` + `@ConditionalOnMissingBean(TeamsMetrics.class)`，通过 `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` 注册 |

---

## 3. 自动装配注册清单

- `platform-scheduler`: `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`
  - `com.cimi.teams.platform.scheduler.ShedLockAutoConfiguration`
  - `com.cimi.teams.platform.scheduler.DistributedLockAutoConfiguration`
- `platform-observability`: `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`
  - `com.cimi.teams.platform.observability.ObservabilityAutoConfiguration`

---

## 4. 接入使用示例

### 4.1 分布式短租约锁

```java
// 强冲突语义：抢锁失败直接抛出 COMMON_4090 (HTTP 409)
String result = distributedLockService.executeWithLock(
    "teams:lock:config-refresh",
    Duration.ofSeconds(1),
    Duration.ofSeconds(10),
    () -> refreshConfigCache());

// 非阻塞尝试语义：抢锁失败返回 Optional.empty()
Optional<Integer> synced = distributedLockService.tryExecuteWithLock(
    "teams:lock:sync:" + teamId,
    Duration.ZERO,
    Duration.ofSeconds(15),
    () -> syncTeamProjection(teamId));
```

### 4.2 单活调度任务（ShedLock + `SchedulerTaskNaming`）

```java
@Scheduled(fixedDelayString = "PT30S")
@SchedulerLock(
    name = SchedulerTaskNaming.LEASE_RECONCILE,
    lockAtMostFor = "PT2M",
    lockAtLeastFor = "PT5S")
public void reconcileExpiredLeases() {
  // 仅单实例执行租约对账
}
```

### 4.3 统一业务指标与有界线程池监控

```java
// 业务计数与耗时
teamsMetrics.incrementCounter("teams.router.decision", "path", "fast");
String activationId = teamsMetrics.recordCallable(
    "teams.mailbox.claim",
    () -> claimNextMailboxItem(teamId),
    "source", "grpc");

// 绑定有界线程池指标（严禁使用 Executors.new*）
ThreadPoolExecutor wsPushExecutor = new ThreadPoolExecutor(
    4, 16, 60L, TimeUnit.SECONDS,
    new ArrayBlockingQueue<>(1024),
    r -> new Thread(r, "ws-push-worker"),
    new ThreadPoolExecutor.CallerRunsPolicy());
teamsMetrics.bindThreadPoolMetrics("ws-push", wsPushExecutor);
```

### 4.4 跨 MQ / gRPC / WebSocket 边界 Trace 传播

```java
// 生产端（发送 Kafka / Outbox / gRPC Metadata 前）
Map<String, String> headers = new HashMap<>();
TraceContextPropagator.inject(headers);

// 消费端（收到 Kafka 消息或 gRPC 请求时，自动恢复原 MDC 防串号）
TraceContextPropagator.runWithExtractedTrace(headers, () -> {
  // 业务处理，日志 MDC 自动携带 traceId
});
```

---

## 5. 单元测试覆盖清单

| 模块 | 测试类 | 用例数 | 核心覆盖场景 |
|---|---|---|---|
| `platform-scheduler` | `RedissonDistributedLockServiceTest` | 10 | 锁获取与安全释放、`action` 返回 `null` 不误判冲突、未获取到锁抛出 `COMMON_4090`、异常场景仍安全释放、非当前线程持锁跳过释放、`InterruptedException` 恢复中断标志、`tryExecuteWithLock` 成功/冲突/中断、非法参数校验 |
| `platform-scheduler` | `ShedLockAutoConfigurationTest` | 4 | `DataSource` 存在/缺失时 `JdbcTemplateLockProvider` 条件装配、`RedissonClient` 存在/缺失时 `DistributedLockService` 条件装配 |
| `platform-scheduler` | `SchedulerTaskNamingTest` | 1 | 一期 4 个持久化定时任务常量值与唯一性校验 |
| `platform-observability` | `TeamsMetricsTest` | 6 | `Counter` 标签累加、`Timer` 耗时记录、`recordCallable` 正常与异常均记录耗时、`bindThreadPoolMetrics` 暴露活跃线程/队列长度/完成任务数 Gauge、非法参数校验 |
| `platform-observability` | `TraceContextPropagatorTest` | 7 | W3C `traceparent` 优先提取、大小写不敏感头名、非法/全零 `traceparent` 回退 `X-Trace-Id`、空头处理、`extractAndBindMdc` 自动生成 32 位十六进制 ID、`inject` 按 `RequestContext` → `MDC` → 自动生成优先级注入、`runWithExtractedTrace` 正常与异常均恢复原 MDC |
| `platform-observability` | `ObservabilityAutoConfigurationTest` | 3 | `MeterRegistry` 存在/缺失条件装配、自定义 `TeamsMetrics` Bean 时自动退避 |
