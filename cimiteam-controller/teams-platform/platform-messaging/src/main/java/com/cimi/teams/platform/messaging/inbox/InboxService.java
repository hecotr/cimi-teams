package com.cimi.teams.platform.messaging.inbox;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.data.handler.AuditMetaObjectHandler;
import com.cimi.teams.platform.messaging.envelope.EventEnvelope;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;

/**
 * Inbox 消费端幂等去重服务。
 *
 * <p>基于 {@code inbox_record} 表及联合唯一索引 {@code uk_inbox_consumer_event(consumer, event_id) WHERE
 * is_delete = 0}，保障 Kafka 至少一次投递场景下的消费幂等。建议将 {@link #tryConsume(String, String, String, Runnable)}
 * 与业务写操作置于同一本地数据库事务中：若 {@code handler} 抛异常，事务整体回滚，确保消息可被安全重试。
 */
public class InboxService {

  private static final Logger log = LoggerFactory.getLogger(InboxService.class);

  /** {@code consumer} 字段最大长度（对齐 {@code V2__platform_capability_tables.sql}）。 */
  private static final int MAX_CONSUMER_LENGTH = 64;

  /** {@code event_id} 字段最大长度（对齐 {@code V2__platform_capability_tables.sql}）。 */
  private static final int MAX_EVENT_ID_LENGTH = 64;

  private static final String COL_CONSUMER = "consumer";
  private static final String COL_EVENT_ID = "event_id";

  private final InboxRecordMapper mapper;
  private final Clock clock;

  /**
   * 使用北京时间系统时钟构造 Inbox 幂等服务。
   *
   * @param mapper Inbox 记录 Mapper
   */
  public InboxService(InboxRecordMapper mapper) {
    this(mapper, Clock.system(AuditMetaObjectHandler.BEIJING_ZONE));
  }

  /**
   * 使用自定义时钟构造 Inbox 幂等服务（便于单元测试）。
   *
   * @param mapper Inbox 记录 Mapper
   * @param clock 时钟实例
   */
  public InboxService(InboxRecordMapper mapper, Clock clock) {
    this.mapper = Objects.requireNonNull(mapper, "mapper must not be null");
    this.clock = Objects.requireNonNull(clock, "clock must not be null");
  }

  /**
   * 以事件信封作为入参执行幂等消费。
   *
   * @param consumerGroup 消费者组标识
   * @param envelope 事件信封
   * @param handler 首次消费时执行的业务处理逻辑
   * @return {@code true} 表示首次消费并已执行 {@code handler}；{@code false} 表示重复事件已跳过
   */
  public boolean tryConsume(String consumerGroup, EventEnvelope<?> envelope, Runnable handler) {
    if (envelope == null) {
      throw new BizException(CommonErrorCode.COMMON_4000, "事件信封 envelope 不能为空");
    }
    return tryConsume(consumerGroup, envelope.eventId(), envelope.eventType(), handler);
  }

  /**
   * 尝试以幂等方式消费指定事件。
   *
   * <p>先查询 {@code (consumerGroup, eventId)} 是否已存在记录，不存在则插入 {@code inbox_record}；若并发写入触发 {@link
   * DuplicateKeyException}，同样视为重复消费并跳过 {@code handler}。
   *
   * @param consumerGroup 消费者组标识（非空且长度不超过 64）
   * @param eventId 事件唯一 ID（非空且长度不超过 64）
   * @param eventType 事件类型标识（非空，用于可观测日志记录）
   * @param handler 首次消费时执行的业务回调（非空）
   * @return {@code true} 表示首次消费并已执行回调；{@code false} 表示重复消费已跳过
   */
  public boolean tryConsume(
      String consumerGroup, String eventId, String eventType, Runnable handler) {
    validateArguments(consumerGroup, eventId, eventType, handler);

    QueryWrapper<InboxRecordEntity> query =
        new QueryWrapper<InboxRecordEntity>()
            .eq(COL_CONSUMER, consumerGroup)
            .eq(COL_EVENT_ID, eventId);
    Long existingCount = mapper.selectCount(query);
    if (existingCount != null && existingCount > 0L) {
      log.debug(
          "检测到重复事件，跳过消费: consumer={}, eventId={}, eventType={}", consumerGroup, eventId, eventType);
      return false;
    }

    InboxRecordEntity record = new InboxRecordEntity();
    record.setConsumer(consumerGroup);
    record.setEventId(eventId);
    record.setProcessedAt(LocalDateTime.now(clock));

    try {
      mapper.insert(record);
    } catch (DuplicateKeyException ex) {
      log.debug(
          "并发消费命中唯一约束，视为重复事件跳过: consumer={}, eventId={}, eventType={}",
          consumerGroup,
          eventId,
          eventType);
      return false;
    }

    handler.run();
    return true;
  }

  private static void validateArguments(
      String consumerGroup, String eventId, String eventType, Runnable handler) {
    if (consumerGroup == null
        || consumerGroup.isBlank()
        || consumerGroup.length() > MAX_CONSUMER_LENGTH) {
      throw new BizException(
          CommonErrorCode.COMMON_4000, "consumerGroup 不能为空且长度不能超过 " + MAX_CONSUMER_LENGTH + " 字符");
    }
    if (eventId == null || eventId.isBlank() || eventId.length() > MAX_EVENT_ID_LENGTH) {
      throw new BizException(
          CommonErrorCode.COMMON_4000, "eventId 不能为空且长度不能超过 " + MAX_EVENT_ID_LENGTH + " 字符");
    }
    if (eventType == null || eventType.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "eventType 不能为空");
    }
    if (handler == null) {
      throw new BizException(CommonErrorCode.COMMON_4000, "消费处理器 handler 不能为空");
    }
  }
}
