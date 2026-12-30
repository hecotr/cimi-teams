package com.cimi.teams.platform.messaging.outbox;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.cimi.teams.platform.data.entity.BaseEntity;
import java.time.LocalDateTime;

/** Outbox 事件持久化实体，映射数据库表 {@code outbox_event}（{@code V2__platform_capability_tables.sql}）。 */
@TableName("outbox_event")
public class OutboxEventEntity extends BaseEntity {

  private static final long serialVersionUID = 1L;

  /** 目标 Kafka Topic（≤ 128 字符）。 */
  @TableField("topic")
  private String topic;

  /** Kafka 分区键（如 {@code memberSessionId}、{@code conversationId}，≤ 128 字符）。 */
  @TableField("partition_key")
  private String partitionKey;

  /** 事件类型标识（≤ 64 字符）。 */
  @TableField("event_type")
  private String eventType;

  /** 序列化后的事件信封 JSON（对应 PostgreSQL {@code jsonb}）。 */
  @TableField("payload")
  private String payload;

  /** 可选的事件头元数据 JSON（对应 PostgreSQL {@code jsonb}）。 */
  @TableField("headers")
  private String headers;

  /** 投递状态（{@link OutboxStatus} 枚举名）。 */
  @TableField("status")
  private String status;

  /** 已尝试投递次数（默认 0）。 */
  @TableField("attempts")
  private Integer attempts;

  /** 下次允许重试时间（北京时间，可为空）。 */
  @TableField("next_retry_at")
  private LocalDateTime nextRetryAt;

  /** 成功发布至 Kafka 的时间（北京时间，未发布时为空）。 */
  @TableField("published_at")
  private LocalDateTime publishedAt;

  /**
   * 获取目标 Kafka Topic。
   *
   * @return Topic 名称
   */
  public String getTopic() {
    return topic;
  }

  /**
   * 设置目标 Kafka Topic。
   *
   * @param topic Topic 名称
   */
  public void setTopic(String topic) {
    this.topic = topic;
  }

  /**
   * 获取 Kafka 分区键。
   *
   * @return 分区键
   */
  public String getPartitionKey() {
    return partitionKey;
  }

  /**
   * 设置 Kafka 分区键。
   *
   * @param partitionKey 分区键
   */
  public void setPartitionKey(String partitionKey) {
    this.partitionKey = partitionKey;
  }

  /**
   * 获取事件类型标识。
   *
   * @return 事件类型
   */
  public String getEventType() {
    return eventType;
  }

  /**
   * 设置事件类型标识。
   *
   * @param eventType 事件类型
   */
  public void setEventType(String eventType) {
    this.eventType = eventType;
  }

  /**
   * 获取序列化后的事件 JSON 载荷。
   *
   * @return JSON 字符串
   */
  public String getPayload() {
    return payload;
  }

  /**
   * 设置序列化后的事件 JSON 载荷。
   *
   * @param payload JSON 字符串
   */
  public void setPayload(String payload) {
    this.payload = payload;
  }

  /**
   * 获取可选事件头 JSON。
   *
   * @return 事件头 JSON 字符串
   */
  public String getHeaders() {
    return headers;
  }

  /**
   * 设置可选事件头 JSON。
   *
   * @param headers 事件头 JSON 字符串
   */
  public void setHeaders(String headers) {
    this.headers = headers;
  }

  /**
   * 获取投递状态。
   *
   * @return 状态名称
   */
  public String getStatus() {
    return status;
  }

  /**
   * 设置投递状态。
   *
   * @param status 状态名称
   */
  public void setStatus(String status) {
    this.status = status;
  }

  /**
   * 获取已重试次数。
   *
   * @return 重试次数
   */
  public Integer getAttempts() {
    return attempts;
  }

  /**
   * 设置已重试次数。
   *
   * @param attempts 重试次数
   */
  public void setAttempts(Integer attempts) {
    this.attempts = attempts;
  }

  /**
   * 获取下次允许重试时间（北京时间）。
   *
   * @return 下次重试时间
   */
  public LocalDateTime getNextRetryAt() {
    return nextRetryAt;
  }

  /**
   * 设置下次允许重试时间（北京时间）。
   *
   * @param nextRetryAt 下次重试时间
   */
  public void setNextRetryAt(LocalDateTime nextRetryAt) {
    this.nextRetryAt = nextRetryAt;
  }

  /**
   * 获取成功发布时间（北京时间）。
   *
   * @return 发布时间
   */
  public LocalDateTime getPublishedAt() {
    return publishedAt;
  }

  /**
   * 设置成功发布时间（北京时间）。
   *
   * @param publishedAt 发布时间
   */
  public void setPublishedAt(LocalDateTime publishedAt) {
    this.publishedAt = publishedAt;
  }
}
