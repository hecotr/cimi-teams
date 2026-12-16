package com.cimi.teams.im.api;

import com.cimi.teams.platform.core.event.DomainEvent;
import com.cimi.teams.platform.core.id.IdGenerator;
import java.time.Instant;
import java.util.Objects;

/**
 * 消息撤回领域事件（IM-030 / R4）。
 *
 * <p>供 {@code mailbox}（取消该消息触发的、尚未领取的 Agent 待办）与 {@code audit} 等下游模块监听。
 *
 * @param eventId 事件唯一 ID
 * @param conversationId 会话 ID
 * @param messageId 被撤回的原消息 ID
 * @param seq 原消息序号
 * @param tombstoneMessageId 同事务追加的墓碑消息 ID（R4）
 * @param tombstoneSeq 墓碑消息占用的新序号（R4）
 * @param recalledBy 执行撤回的用户 ID
 * @param occurredAt 事件发生时间（UTC）
 */
public record MessageRecalledEvent(
    String eventId,
    String conversationId,
    String messageId,
    long seq,
    String tombstoneMessageId,
    long tombstoneSeq,
    String recalledBy,
    Instant occurredAt)
    implements DomainEvent {

  /** 领域事件类型常量。 */
  public static final String EVENT_TYPE = "im.message.recalled";

  /** 紧凑构造器：校验核心字段非空。 */
  public MessageRecalledEvent {
    Objects.requireNonNull(eventId, "eventId must not be null");
    Objects.requireNonNull(conversationId, "conversationId must not be null");
    Objects.requireNonNull(messageId, "messageId must not be null");
    Objects.requireNonNull(tombstoneMessageId, "tombstoneMessageId must not be null");
    Objects.requireNonNull(occurredAt, "occurredAt must not be null");
  }

  /**
   * 构造新的消息撤回领域事件。
   *
   * @param conversationId 会话 ID
   * @param messageId 原消息 ID
   * @param seq 原消息序号
   * @param tombstoneMessageId 墓碑消息 ID
   * @param tombstoneSeq 墓碑消息序号
   * @param recalledBy 撤回人 ID
   * @return 领域事件实例
   */
  public static MessageRecalledEvent of(
      String conversationId,
      String messageId,
      long seq,
      String tombstoneMessageId,
      long tombstoneSeq,
      String recalledBy) {
    return new MessageRecalledEvent(
        IdGenerator.nextId(),
        conversationId,
        messageId,
        seq,
        tombstoneMessageId,
        tombstoneSeq,
        recalledBy,
        Instant.now());
  }

  @Override
  public String eventType() {
    return EVENT_TYPE;
  }

  @Override
  public String aggregateId() {
    return conversationId;
  }
}
