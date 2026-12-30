package com.cimi.teams.im.api;

import com.cimi.teams.platform.core.event.DomainEvent;
import com.cimi.teams.platform.core.id.IdGenerator;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * 消息创建领域事件。
 *
 * <p>供 {@code router}（按 {@code senderType} / {@code interactionMode} / {@code mentions} / {@code
 * chainDepth} 执行路由决策）、{@code search}（搜索索引）与 {@code notification} 等下游模块监听。
 *
 * @param eventId 事件唯一 ID
 * @param conversationId 所属会话 ID
 * @param teamId 所属团队 ID
 * @param messageId 消息 ID
 * @param seq 会话内序号
 * @param senderMemberId 发送者团队成员 ID（系统消息可为 {@code null}）
 * @param senderType 发送者类型（{@code HUMAN} / {@code AGENT} / {@code SYSTEM} / {@code ASSISTANT}）
 * @param messageType 消息类型
 * @param interactionMode 交互意图（{@code NORMAL} / {@code ASIDE} / {@code FAST_ASK}）
 * @param agentReadable 写入时捕获的会话 {@code agents_can_read} 快照（R10）
 * @param mentions 结构化 @ 提及列表（含 {@code seq}，R8）
 * @param chainDepth 触发链深度
 * @param replyToMessageId 回复引用的消息 ID
 * @param contentText 纯文本内容
 * @param occurredAt 事件发生时间（UTC）
 */
public record MessageCreatedEvent(
    String eventId,
    String conversationId,
    String teamId,
    String messageId,
    long seq,
    String senderMemberId,
    String senderType,
    String messageType,
    String interactionMode,
    boolean agentReadable,
    List<MessageMentionDto> mentions,
    int chainDepth,
    String replyToMessageId,
    String contentText,
    Instant occurredAt)
    implements DomainEvent {

  /** 领域事件类型常量。 */
  public static final String EVENT_TYPE = "im.message.created";

  /** 紧凑构造器：校验核心字段并防御性拷贝提及列表。 */
  public MessageCreatedEvent {
    Objects.requireNonNull(eventId, "eventId must not be null");
    Objects.requireNonNull(conversationId, "conversationId must not be null");
    Objects.requireNonNull(teamId, "teamId must not be null");
    Objects.requireNonNull(messageId, "messageId must not be null");
    Objects.requireNonNull(senderType, "senderType must not be null");
    Objects.requireNonNull(messageType, "messageType must not be null");
    Objects.requireNonNull(interactionMode, "interactionMode must not be null");
    Objects.requireNonNull(occurredAt, "occurredAt must not be null");
    mentions = mentions == null ? List.of() : List.copyOf(mentions);
  }

  /**
   * 构造新的消息创建领域事件。
   *
   * @param conversationId 会话 ID
   * @param teamId 团队 ID
   * @param messageId 消息 ID
   * @param seq 消息序号
   * @param senderMemberId 发送者成员 ID
   * @param senderType 发送者类型
   * @param messageType 消息类型
   * @param interactionMode 交互意图
   * @param agentReadable Agent 可读快照
   * @param mentions 结构化提及列表
   * @param chainDepth 触发链深度
   * @param replyToMessageId 回复消息 ID
   * @param contentText 纯文本
   * @return 领域事件实例
   */
  public static MessageCreatedEvent of(
      String conversationId,
      String teamId,
      String messageId,
      long seq,
      String senderMemberId,
      String senderType,
      String messageType,
      String interactionMode,
      boolean agentReadable,
      List<MessageMentionDto> mentions,
      int chainDepth,
      String replyToMessageId,
      String contentText) {
    return new MessageCreatedEvent(
        IdGenerator.nextId(),
        conversationId,
        teamId,
        messageId,
        seq,
        senderMemberId,
        senderType,
        messageType,
        interactionMode,
        agentReadable,
        mentions,
        chainDepth,
        replyToMessageId,
        contentText,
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
