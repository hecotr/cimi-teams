package com.cimi.teams.platform.messaging.outbox;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.data.handler.AuditMetaObjectHandler;
import com.cimi.teams.platform.messaging.envelope.EventEnvelope;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/**
 * Transactional Outbox 持久化与状态流转服务。
 *
 * <p>供业务服务在本地数据库事务内调用 {@link #append(String, String, EventEnvelope)} 写入 {@code outbox_event}，
 * 保障业务状态变更与事件落库的原子性；同时供 {@link OutboxRelay} 拉取待投递批次、标记成功或执行指数退避重试/死信流转。
 */
public class OutboxService {

  private static final Logger log = LoggerFactory.getLogger(OutboxService.class);

  /** 单次拉取待发送批次的最大条数上限，防止单批过大拖垮数据库与消费者。 */
  public static final int MAX_BATCH_SIZE = 500;

  /** 指数退避基础延迟（5 秒）。 */
  public static final Duration BASE_BACKOFF_DELAY = Duration.ofSeconds(5);

  /** 指数退避最大延迟上限（5 分钟）。 */
  public static final Duration MAX_BACKOFF_DELAY = Duration.ofMinutes(5);

  /** Topic 字段最大长度（对齐 {@code V2__platform_capability_tables.sql}）。 */
  private static final int MAX_TOPIC_LENGTH = 128;

  /** PartitionKey 字段最大长度（对齐 {@code V2__platform_capability_tables.sql}）。 */
  private static final int MAX_PARTITION_KEY_LENGTH = 128;

  /** EventType 字段最大长度（对齐 {@code V2__platform_capability_tables.sql}）。 */
  private static final int MAX_EVENT_TYPE_LENGTH = 64;

  /** 指数退避位移上限，避免整数溢出。 */
  private static final int MAX_EXPONENT_SHIFT = 16;

  private static final String COL_ID = "id";
  private static final String COL_STATUS = "status";
  private static final String COL_ATTEMPTS = "attempts";
  private static final String COL_NEXT_RETRY_AT = "next_retry_at";
  private static final String COL_PUBLISHED_AT = "published_at";
  private static final String COL_CREATE_TIME = "create_time";

  private final OutboxEventMapper mapper;
  private final ObjectMapper objectMapper;
  private final Clock clock;

  /**
   * 使用北京时间系统时钟构造 Outbox 服务。
   *
   * @param mapper Outbox 事件 Mapper
   * @param objectMapper Jackson 序列化器
   */
  public OutboxService(OutboxEventMapper mapper, ObjectMapper objectMapper) {
    this(mapper, objectMapper, Clock.system(AuditMetaObjectHandler.BEIJING_ZONE));
  }

  /**
   * 使用自定义时钟构造 Outbox 服务（便于单元测试）。
   *
   * @param mapper Outbox 事件 Mapper
   * @param objectMapper Jackson 序列化器
   * @param clock 时钟实例
   */
  public OutboxService(OutboxEventMapper mapper, ObjectMapper objectMapper, Clock clock) {
    this.mapper = Objects.requireNonNull(mapper, "mapper must not be null");
    this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper must not be null");
    this.clock = Objects.requireNonNull(clock, "clock must not be null");
  }

  /**
   * 将事件信封序列化并写入 {@code outbox_event} 表（初始状态为 {@link OutboxStatus#PENDING}）。
   *
   * <p>建议在业务写操作的同一本地数据库事务中调用，以确保业务变更与事件落库原子提交。
   *
   * @param topic 目标 Kafka Topic（非空且长度不超过 128）
   * @param partitionKey Kafka 分区键（非空且长度不超过 128）
   * @param envelope 统一事件信封（非空）
   * @return 已插入的 Outbox 实体
   */
  public OutboxEventEntity append(String topic, String partitionKey, EventEnvelope<?> envelope) {
    validateAppendArguments(topic, partitionKey, envelope);

    String payloadJson = serializeToJson(envelope, "事件信封");
    String headersJson = serializeToJson(buildHeaders(envelope), "事件头元数据");

    OutboxEventEntity entity = new OutboxEventEntity();
    entity.setTopic(topic);
    entity.setPartitionKey(partitionKey);
    entity.setEventType(envelope.eventType());
    entity.setPayload(payloadJson);
    entity.setHeaders(headersJson);
    entity.setStatus(OutboxStatus.PENDING.name());
    entity.setAttempts(0);
    entity.setNextRetryAt(null);
    entity.setPublishedAt(null);

    mapper.insert(entity);
    return entity;
  }

  /**
   * 拉取一批已到达可投递时间的待发送 Outbox 事件（按 {@code create_time} 升序）。
   *
   * @param limit 单批拉取上限（必须大于 0，超过 {@value #MAX_BATCH_SIZE} 时自动截断为上限值）
   * @return 待发送事件列表
   */
  public List<OutboxEventEntity> fetchPendingBatch(int limit) {
    if (limit <= 0) {
      throw new BizException(CommonErrorCode.COMMON_4000, "批次大小 limit 必须大于 0");
    }
    int effectiveLimit = Math.min(limit, MAX_BATCH_SIZE);
    LocalDateTime now = LocalDateTime.now(clock);

    QueryWrapper<OutboxEventEntity> wrapper =
        new QueryWrapper<OutboxEventEntity>()
            .eq(COL_STATUS, OutboxStatus.PENDING.name())
            .and(w -> w.isNull(COL_NEXT_RETRY_AT).or().le(COL_NEXT_RETRY_AT, now))
            .orderByAsc(COL_CREATE_TIME)
            .last("LIMIT " + effectiveLimit);
    return mapper.selectList(wrapper);
  }

  /**
   * 标记指定 Outbox 事件已成功发送至 Kafka。
   *
   * @param id Outbox 记录主键 ID
   */
  public void markSent(String id) {
    validateRecordId(id);
    LocalDateTime now = LocalDateTime.now(clock);

    UpdateWrapper<OutboxEventEntity> wrapper =
        new UpdateWrapper<OutboxEventEntity>()
            .eq(COL_ID, id)
            .set(COL_STATUS, OutboxStatus.SENT.name())
            .set(COL_PUBLISHED_AT, now)
            .set(COL_NEXT_RETRY_AT, null);
    mapper.update(null, wrapper);
  }

  /**
   * 投递失败时按指数退避更新重试时间，或在达到最大重试次数后转入死信状态 {@link OutboxStatus#DEAD}。
   *
   * @param id Outbox 记录主键 ID
   * @param currentRetry 当前已重试次数（非负整数）
   * @param maxRetries 最大允许重试次数（必须大于 0）
   * @param error 本次失败错误摘要
   * @return 更新后的目标状态（{@link OutboxStatus#PENDING} 或 {@link OutboxStatus#DEAD}）
   */
  public OutboxStatus markRetryOrDead(String id, int currentRetry, int maxRetries, String error) {
    validateRecordId(id);
    if (currentRetry < 0) {
      throw new BizException(CommonErrorCode.COMMON_4000, "currentRetry 不能为负数");
    }
    if (maxRetries <= 0) {
      throw new BizException(CommonErrorCode.COMMON_4000, "maxRetries 必须大于 0");
    }

    int nextAttempt = currentRetry + 1;
    if (nextAttempt >= maxRetries) {
      UpdateWrapper<OutboxEventEntity> wrapper =
          new UpdateWrapper<OutboxEventEntity>()
              .eq(COL_ID, id)
              .set(COL_STATUS, OutboxStatus.DEAD.name())
              .set(COL_ATTEMPTS, nextAttempt)
              .set(COL_NEXT_RETRY_AT, null);
      mapper.update(null, wrapper);
      log.error(
          "Outbox 事件达到最大重试次数已转入死信: id={}, attempts={}/{}, error={}",
          id,
          nextAttempt,
          maxRetries,
          error);
      return OutboxStatus.DEAD;
    }

    Duration backoff = calculateBackoffDelay(nextAttempt);
    LocalDateTime nextRetryAt = LocalDateTime.now(clock).plus(backoff);
    UpdateWrapper<OutboxEventEntity> wrapper =
        new UpdateWrapper<OutboxEventEntity>()
            .eq(COL_ID, id)
            .set(COL_STATUS, OutboxStatus.PENDING.name())
            .set(COL_ATTEMPTS, nextAttempt)
            .set(COL_NEXT_RETRY_AT, nextRetryAt);
    mapper.update(null, wrapper);
    log.warn(
        "Outbox 事件投递失败已安排指数退避重试: id={}, attempts={}/{}, nextRetryAt={}, error={}",
        id,
        nextAttempt,
        maxRetries,
        nextRetryAt,
        error);
    return OutboxStatus.PENDING;
  }

  /**
   * 计算第 {@code attempt} 次失败对应的指数退避延迟（上限为 {@link #MAX_BACKOFF_DELAY}）。
   *
   * @param attempt 失败次数（从 1 开始）
   * @return 退避时长
   */
  public Duration calculateBackoffDelay(int attempt) {
    int shift = Math.min(Math.max(attempt - 1, 0), MAX_EXPONENT_SHIFT);
    long multiplier = 1L << shift;
    long delaySeconds = BASE_BACKOFF_DELAY.toSeconds() * multiplier;
    long cappedSeconds = Math.min(delaySeconds, MAX_BACKOFF_DELAY.toSeconds());
    return Duration.ofSeconds(cappedSeconds);
  }

  private Map<String, String> buildHeaders(EventEnvelope<?> envelope) {
    Map<String, String> headers = new LinkedHashMap<>();
    headers.put("eventId", envelope.eventId());
    headers.put("eventType", envelope.eventType());
    headers.put("schemaVersion", envelope.schemaVersion());
    headers.put("aggregateType", envelope.aggregateType());
    headers.put("aggregateId", envelope.aggregateId());
    if (envelope.causationId() != null && !envelope.causationId().isBlank()) {
      headers.put("causationId", envelope.causationId());
    }
    if (envelope.correlationId() != null && !envelope.correlationId().isBlank()) {
      headers.put("correlationId", envelope.correlationId());
    }
    return headers;
  }

  private String serializeToJson(Object value, String description) {
    try {
      return objectMapper.writeValueAsString(value);
    } catch (JacksonException ex) {
      throw new BizException(CommonErrorCode.COMMON_5000, description + "序列化失败", null, ex);
    }
  }

  private static void validateAppendArguments(
      String topic, String partitionKey, EventEnvelope<?> envelope) {
    if (topic == null || topic.isBlank() || topic.length() > MAX_TOPIC_LENGTH) {
      throw new BizException(
          CommonErrorCode.COMMON_4000, "topic 不能为空且长度不能超过 " + MAX_TOPIC_LENGTH + " 字符");
    }
    if (partitionKey == null
        || partitionKey.isBlank()
        || partitionKey.length() > MAX_PARTITION_KEY_LENGTH) {
      throw new BizException(
          CommonErrorCode.COMMON_4000,
          "partitionKey 不能为空且长度不能超过 " + MAX_PARTITION_KEY_LENGTH + " 字符");
    }
    if (envelope == null) {
      throw new BizException(CommonErrorCode.COMMON_4000, "事件信封 envelope 不能为空");
    }
    if (envelope.eventType().length() > MAX_EVENT_TYPE_LENGTH) {
      throw new BizException(
          CommonErrorCode.COMMON_4000, "eventType 长度不能超过 " + MAX_EVENT_TYPE_LENGTH + " 字符");
    }
  }

  private static void validateRecordId(String id) {
    if (id == null || id.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "Outbox 记录 id 不能为空");
    }
  }
}
