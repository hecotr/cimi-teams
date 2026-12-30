package com.cimi.teams.platform.messaging.inbox;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.cimi.teams.platform.data.entity.BaseEntity;
import java.time.LocalDateTime;

/** Inbox 消费幂等去重实体，映射数据库表 {@code inbox_record}（{@code V2__platform_capability_tables.sql}）。 */
@TableName("inbox_record")
public class InboxRecordEntity extends BaseEntity {

  private static final long serialVersionUID = 1L;

  /** 消费者组或消费者标识（≤ 64 字符）。 */
  @TableField("consumer")
  private String consumer;

  /** 事件全局唯一 ID（≤ 64 字符，与 {@code consumer} 构成联合唯一索引）。 */
  @TableField("event_id")
  private String eventId;

  /** 首次消费处理时间（北京时间）。 */
  @TableField("processed_at")
  private LocalDateTime processedAt;

  /**
   * 获取消费者标识。
   *
   * @return 消费者标识
   */
  public String getConsumer() {
    return consumer;
  }

  /**
   * 设置消费者标识。
   *
   * @param consumer 消费者标识
   */
  public void setConsumer(String consumer) {
    this.consumer = consumer;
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
   * 获取消费处理时间（北京时间）。
   *
   * @return 消费处理时间
   */
  public LocalDateTime getProcessedAt() {
    return processedAt;
  }

  /**
   * 设置消费处理时间（北京时间）。
   *
   * @param processedAt 消费处理时间
   */
  public void setProcessedAt(LocalDateTime processedAt) {
    this.processedAt = processedAt;
  }
}
