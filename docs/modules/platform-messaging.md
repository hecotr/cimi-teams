# 平台基础模块文档（`platform-messaging`）

> 本文档说明 `cimiteam-controller/teams-platform/platform-messaging` 的职责划分、包结构、核心契约（统一事件信封、Transactional Outbox 持久化与 Kafka 中继投递、Inbox 消费幂等去重）、自动装配策略、接入方式与单元测试覆盖情况。
> 架构与表结构权威来源：[Java 后端技术架构](../architecture/java/backend-java-imple.md)（§7）、[V2 平台能力表迁移脚本](../../cimiteam-controller/teams-app/src/main/resources/db/migration/V2__platform_capability_tables.sql) 与 [事件信封 JSON Schema](../../contracts/events/mailbox-ready.schema.json)。

---

## 1. 模块职责与包结构

| Maven 模块 | 根包名 | 定位与职责 | 自动配置类 |
|---|---|---|---|
| `platform-messaging` | `com.cimi.teams.platform.messaging` | 不可变统一事件信封 `EventEnvelope`、Transactional Outbox 持久化与 Kafka Relay 中继投递、Inbox 消费端幂等去重 | `PlatformMessagingAutoConfiguration` |

### 包结构一览

```text
com.cimi.teams.platform.messaging
├── package-info.java
├── envelope/
│   └── EventEnvelope.java                       # 不可变事件信封 record（32 位 hex UUID、北京时间 +08:00、默认版本 "1.0"）
├── outbox/
│   ├── OutboxStatus.java                        # PENDING / SENT / DEAD 投递状态枚举
│   ├── OutboxEventEntity.java                   # 映射 outbox_event 表（继承 BaseEntity，覆盖 V2 全列）
│   ├── OutboxEventMapper.java                   # MyBatis-Plus Mapper (@Mapper)
│   ├── OutboxService.java                       # append / fetchPendingBatch / markSent / markRetryOrDead + 指数退避
│   └── OutboxRelay.java                         # 拉取待发送批次并经 KafkaTemplate 按 partitionKey 投递（不硬编码 @Scheduled）
├── inbox/
│   ├── InboxRecordEntity.java                   # 映射 inbox_record 表（继承 BaseEntity，覆盖 V2 全列）
│   ├── InboxRecordMapper.java                   # MyBatis-Plus Mapper (@Mapper)
│   └── InboxService.java                        # tryConsume 基于 (consumer, event_id) 唯一约束实现消费幂等
└── config/
    └── PlatformMessagingAutoConfiguration.java  # @AutoConfiguration，所有 Bean 均带 @ConditionalOnBean + @ConditionalOnMissingBean
```

---

## 2. 数据库表映射基线（`V2__platform_capability_tables.sql`）

两张消息可靠性表均继承 `BaseEntity`（`id`、`is_delete`、`create_by`、`create_time`、`update_by`、`update_time` 6 个公共字段）：

| 表名 | 实体类 | 核心业务列 | 关键约束 / 索引 |
|---|---|---|---|
| `outbox_event` | `OutboxEventEntity` | `topic`、`partition_key`、`event_type`、`payload`、`headers`、`status`、`attempts`、`next_retry_at`、`published_at` | `idx_outbox_pending`、`idx_outbox_retry` |
| `inbox_record` | `InboxRecordEntity` | `consumer`、`event_id`、`processed_at` | `uk_inbox_consumer_event(consumer, event_id) WHERE is_delete = 0`、`idx_inbox_processed_at` |

---

## 3. 核心能力与契约说明

### 3.1 统一事件信封（`EventEnvelope<T>`）

- 不可变 Java `record`，包含 `eventId`、`eventType`、`schemaVersion`、`occurredAt`、`aggregateType`、`aggregateId`、`causationId`、`correlationId`、`data`。
- `eventId` 严格遵循 32 位小写无横线十六进制 UUID（`IdGenerator.nextId()` / `IdGenerator.isValidId(...)`），非法格式抛出 `BizException(CommonErrorCode.COMMON_4000)`。
- `schemaVersion` 默认 `"1.0"`；`occurredAt` 默认采用北京时间（`+08:00` 偏移）；静态工厂 `EventEnvelope.of(...)` 未显式指定 `correlationId` 时自动从 `RequestContextHolder` 读取当前 `traceId`。
- 标注 `@JsonInclude(JsonInclude.Include.NON_NULL)`，序列化的 JSON 自动省略为空的可选字段（`causationId` / `correlationId`）。

### 3.2 Transactional Outbox（`OutboxService` & `OutboxRelay`）

- **`OutboxService`**：
  - `append(topic, partitionKey, envelope)`：在业务本地数据库事务内将 `EventEnvelope` 序列化为 `payload`（同时将 `eventId`/`eventType`/`schemaVersion`/`aggregateType`/`aggregateId`/`causationId`/`correlationId` 写入 `headers`），以 `PENDING` 状态、`attempts = 0` 落库。
  - `fetchPendingBatch(limit)`：按 `create_time` 升序拉取 `status = PENDING` 且 `next_retry_at IS NULL OR next_retry_at <= now` 的批次，单批上限 `500` 条。
  - `markSent(id)`：更新状态为 `SENT`，写入 `published_at` 并清空 `next_retry_at`。
  - `markRetryOrDead(id, currentRetry, maxRetries, error)`：
    - `currentRetry + 1 < maxRetries`：保持 `PENDING`，`attempts` 加 1，按指数退避 `5s * 2^(attempt - 1)`（上限 `5 分钟`）计算并写入 `next_retry_at`，记录 WARN 日志。
    - `currentRetry + 1 >= maxRetries`：更新状态为 `DEAD`，记录 `attempts` 并清空 `next_retry_at`，记录 ERROR 日志告警。
- **`OutboxRelay`**：
  - 提供 `relayBatch()`（默认批次 `100`、最大重试 `5`、单条发送超时 `10s`）与 `relayBatch(int batchSize)`，返回不可变统计 `RelayResult(fetchedCount, sentCount, retriedCount, deadCount)`。
  - 逐条通过 `KafkaTemplate<String, String>.send(topic, partitionKey, payload)` 投递并同步等待 Broker 确认，单条失败不影响同批次其余事件投递；若线程被中断，立即恢复中断标记并提前退出当前批次。
  - **不硬编码 `@Scheduled`**：由 `platform-scheduler`（db-scheduler）或业务宿主按部署角色主动调度，避免干扰单元测试与只读节点启动。

### 3.3 Inbox 消费幂等（`InboxService`）

- `tryConsume(consumerGroup, eventId, eventType, handler)`（及重载 `tryConsume(consumerGroup, envelope, handler)`）：
  1. 校验参数非空及长度不超过表字段上限（`64` 字符），非法抛出 `COMMON_4000`。
  2. 先按 `(consumer, event_id)` 查询是否已有消费记录；已存在则直接跳过并返回 `false`。
  3. 不存在则插入 `inbox_record`；若并发消费触发 `DuplicateKeyException`，捕获并视为重复消费，跳过 `handler` 返回 `false`。
  4. 插入成功后执行 `handler.run()` 并返回 `true`。
- **事务协同建议**：将 `tryConsume(...)` 置于消费者的 `@Transactional` 方法中，使 `inbox_record` 写入与业务数据变更共享本地事务——一旦 `handler` 抛出异常，事务整体回滚，Kafka 重投后可安全重入。

### 3.4 自动配置（`PlatformMessagingAutoConfiguration`）

- 通过 `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` 注册为 Spring Boot `@AutoConfiguration`。
- 所有 Bean 均同时声明 `@ConditionalOnBean` 与 `@ConditionalOnMissingBean`：
  - `OutboxService`：仅在存在 `OutboxEventMapper` 与 `tools.jackson.databind.ObjectMapper` 时注册。
  - `OutboxRelay`：仅在存在 `OutboxService` 与 `KafkaTemplate` 时注册。
  - `InboxService`：仅在存在 `InboxRecordMapper` 时注册。
- 支持业务方自定义覆盖，且在无数据库/无 Kafka 的最小测试上下文中零冲突。

---

## 4. 接入使用示例

### 4.1 业务本地事务内写入 Outbox

```java
@Transactional(rollbackFor = Exception.class)
public void wakeUpMailbox(String memberSessionId, MailboxReadyPayload payload) {
  // 1. 执行本地业务写操作...
  // 2. 同事务写入 Outbox，保障与业务变更原子提交
  EventEnvelope<MailboxReadyPayload> envelope =
      EventEnvelope.of("mailbox.ready", "MEMBER_SESSION", memberSessionId, payload);
  outboxService.append("teams.mailbox", memberSessionId, envelope);
}
```

### 4.2 调度器触发 Outbox Relay

```java
OutboxRelay.RelayResult result = outboxRelay.relayBatch();
```

### 4.3 Kafka 消费者使用 Inbox 幂等去重

```java
@Transactional(rollbackFor = Exception.class)
public void onMessageCreated(EventEnvelope<MessageCreatedPayload> envelope) {
  inboxService.tryConsume("router-consumer", envelope, () -> {
    routeDecisionService.handle(envelope.data());
  });
}
```

---

## 5. 单元测试覆盖清单

| 测试类 | 用例数 | 核心覆盖场景 |
|---|---|---|
| `EventEnvelopeTest` | 4 | 默认值与 `RequestContextHolder` 自动填充 `correlationId`、显式因果/关联 ID、非法 32 位 hex `eventId` 与空必填字段拦截（`COMMON_4000`）、Jackson 3 序列化与空可选字段省略 |
| `OutboxServiceTest` | 8 | `append` 序列化与 `PENDING` 落库、非法入参拦截、序列化异常包装为 `COMMON_5000`、`fetchPendingBatch` 与上限校验、`markSent`、`markRetryOrDead` 指数退避重试与达上限转 `DEAD`、`OutboxEventEntity` 表映射校验 |
| `OutboxRelayTest` | 6 | 空批次短路、发送成功标 `SENT`、发送失败未达上限标重试、发送失败达上限标 `DEAD`、混合批次独立处理统计、禁止硬编码 `@Scheduled` 反射校验 |
| `InboxServiceTest` | 6 | 首次消费插入并执行回调、预查重复跳过、并发 `DuplicateKeyException` 唯一键冲突跳过、`EventEnvelope` 重载、非法入参拦截、`InboxRecordEntity` 表映射校验 |
| `PlatformMessagingAutoConfigurationTest` | 3 | 缺依赖时零注册不报错、依赖齐全时自动装配全部 3 个 Bean、用户自定义 Bean 时 `@ConditionalOnMissingBean` 优雅退避 |
