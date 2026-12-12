package com.cimi.teams.ops.infrastructure;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.cimi.teams.platform.data.entity.BaseEntity;
import java.time.LocalDateTime;

/**
 * 死信记录持久化实体，映射 {@code ops_dead_letter} 表（{@code phase1-db-schema.md §16.3}）。
 *
 * <p>继承 {@link BaseEntity} 获得 6 个公共审计与逻辑删除字段。
 */
@TableName("ops_dead_letter")
public class DeadLetterEntity extends BaseEntity {

  private static final long serialVersionUID = 1L;

  /** 消费者名称。 */
  @TableField("consumer")
  private String consumer;

  /** Kafka Topic 名称。 */
  @TableField("topic")
  private String topic;

  /** 分区号。 */
  @TableField("partition_no")
  private Integer partitionNo;

  /** 位移号。 */
  @TableField("offset_no")
  private Long offsetNo;

  /** 消息键。 */
  @TableField("message_key")
  private String messageKey;

  /** 领域事件 ID。 */
  @TableField("event_id")
  private String eventId;

  /** 原始消息载荷 JSON 字符串。 */
  @TableField("payload")
  private String payload;

  /** 异常错误摘要。 */
  @TableField("error_message")
  private String errorMessage;

  /** 已重试次数。 */
  @TableField("attempts")
  private Integer attempts;

  /** 状态（{@code NEW} / {@code RESOLVED} / {@code REPLAYED} / {@code IGNORED}）。 */
  @TableField("status")
  private String status;

  /** 处理人 ID。 */
  @TableField("handled_by")
  private String handledBy;

  /** 处理时间（北京时间）。 */
  @TableField("handled_at")
  private LocalDateTime handledAt;

  /**
   * 获取消费者名称。
   *
   * @return 消费者名称
   */
  public String getConsumer() {
    return consumer;
  }

  /**
   * 设置消费者名称。
   *
   * @param consumer 消费者名称
   */
  public void setConsumer(String consumer) {
    this.consumer = consumer;
  }

  /**
   * 获取 Kafka Topic 名称。
   *
   * @return Topic 名称
   */
  public String getTopic() {
    return topic;
  }

  /**
   * 设置 Kafka Topic 名称。
   *
   * @param topic Topic 名称
   */
  public void setTopic(String topic) {
    this.topic = topic;
  }

  /**
   * 获取分区号。
   *
   * @return 分区号
   */
  public Integer getPartitionNo() {
    return partitionNo;
  }

  /**
   * 设置分区号。
   *
   * @param partitionNo 分区号
   */
  public void setPartitionNo(Integer partitionNo) {
    this.partitionNo = partitionNo;
  }

  /**
   * 获取位移号。
   *
   * @return 位移号
   */
  public Long getOffsetNo() {
    return offsetNo;
  }

  /**
   * 设置位移号。
   *
   * @param offsetNo 位移号
   */
  public void setOffsetNo(Long offsetNo) {
    this.offsetNo = offsetNo;
  }

  /**
   * 获取消息键。
   *
   * @return 消息键
   */
  public String getMessageKey() {
    return messageKey;
  }

  /**
   * 设置消息键。
   *
   * @param messageKey 消息键
   */
  public void setMessageKey(String messageKey) {
    this.messageKey = messageKey;
  }

  /**
   * 获取事件 ID。
   *
   * @return 事件 ID
   */
  public String getEventId() {
    return eventId;
  }

  /**
   * 设置事件 ID。
   *
   * @param eventId 事件 ID
   */
  public void setEventId(String eventId) {
    this.eventId = eventId;
  }

  /**
   * 获取原始载荷 JSON 字符串。
   *
   * @return 载荷 JSON
   */
  public String getPayload() {
    return payload;
  }

  /**
   * 设置原始载荷 JSON 字符串。
   *
   * @param payload 载荷 JSON
   */
  public void setPayload(String payload) {
    this.payload = payload;
  }

  /**
   * 获取异常错误信息。
   *
   * @return 异常错误信息
   */
  public String getErrorMessage() {
    return errorMessage;
  }

  /**
   * 设置异常错误信息。
   *
   * @param errorMessage 异常错误信息
   */
  public void setErrorMessage(String errorMessage) {
    this.errorMessage = errorMessage;
  }

  /**
   * 获取重试次数。
   *
   * @return 重试次数
   */
  public Integer getAttempts() {
    return attempts;
  }

  /**
   * 设置重试次数。
   *
   * @param attempts 重试次数
   */
  public void setAttempts(Integer attempts) {
    this.attempts = attempts;
  }

  /**
   * 获取处理状态。
   *
   * @return 处理状态
   */
  public String getStatus() {
    return status;
  }

  /**
   * 设置处理状态。
   *
   * @param status 处理状态
   */
  public void setStatus(String status) {
    this.status = status;
  }

  /**
   * 获取处理人 ID。
   *
   * @return 处理人 ID
   */
  public String getHandledBy() {
    return handledBy;
  }

  /**
   * 设置处理人 ID。
   *
   * @param handledBy 处理人 ID
   */
  public void setHandledBy(String handledBy) {
    this.handledBy = handledBy;
  }

  /**
   * 获取处理时间。
   *
   * @return 处理时间
   */
  public LocalDateTime getHandledAt() {
    return handledAt;
  }

  /**
   * 设置处理时间。
   *
   * @param handledAt 处理时间
   */
  public void setHandledAt(LocalDateTime handledAt) {
    this.handledAt = handledAt;
  }
}
