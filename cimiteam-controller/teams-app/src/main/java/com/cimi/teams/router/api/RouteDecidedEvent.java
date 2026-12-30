package com.cimi.teams.router.api;

import com.cimi.teams.platform.core.event.DomainEvent;
import com.cimi.teams.platform.core.id.IdGenerator;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * 路由决策完成领域事件（供 {@code mailbox} 监听写入 Agent 待办，AG-001 / AG-004）。
 *
 * @param eventId 领域事件唯一 ID
 * @param decisionId 持久化路由决策主键 ID（{@code rt_route_decision.id}）
 * @param conversationId 所属 IM 会话 ID
 * @param messageId 消息 ID
 * @param teamId 所属团队 ID
 * @param teamSessionId 所属协作会话 ID
 * @param taskId 关联任务 ID（可为空）
 * @param targetMemberIds 待唤醒的目标 Agent 成员 ID 列表（未唤醒或被拦截时为空列表）
 * @param chainDepth 链路唤醒深度（R25）
 * @param ruleCode 命中规则编码
 * @param blockedByGuard 是否被 Guard 防护拦截
 * @param occurredAt 事件发生时间（UTC）
 */
public record RouteDecidedEvent(
    String eventId,
    String decisionId,
    String conversationId,
    String messageId,
    String teamId,
    String teamSessionId,
    String taskId,
    List<String> targetMemberIds,
    int chainDepth,
    String ruleCode,
    boolean blockedByGuard,
    Instant occurredAt)
    implements DomainEvent {

  /** 领域事件类型常量。 */
  public static final String EVENT_TYPE = "router.decision.decided";

  /** 紧凑构造器：校验核心字段并防御性拷贝目标列表。 */
  public RouteDecidedEvent {
    Objects.requireNonNull(eventId, "eventId must not be null");
    Objects.requireNonNull(decisionId, "decisionId must not be null");
    Objects.requireNonNull(conversationId, "conversationId must not be null");
    Objects.requireNonNull(messageId, "messageId must not be null");
    Objects.requireNonNull(teamId, "teamId must not be null");
    Objects.requireNonNull(ruleCode, "ruleCode must not be null");
    Objects.requireNonNull(occurredAt, "occurredAt must not be null");
    targetMemberIds = targetMemberIds == null ? List.of() : List.copyOf(targetMemberIds);
  }

  /**
   * 构造新的路由决策完成领域事件。
   *
   * @param decisionId 决策主键 ID
   * @param conversationId 会话 ID
   * @param messageId 消息 ID
   * @param teamId 团队 ID
   * @param teamSessionId 协作会话 ID
   * @param taskId 任务 ID
   * @param targetMemberIds 目标 Agent 成员 ID 列表
   * @param chainDepth 链式唤醒深度
   * @param ruleCode 命中规则编码
   * @param blockedByGuard 是否被 Guard 拦截
   * @return 领域事件实例
   */
  public static RouteDecidedEvent of(
      String decisionId,
      String conversationId,
      String messageId,
      String teamId,
      String teamSessionId,
      String taskId,
      List<String> targetMemberIds,
      int chainDepth,
      String ruleCode,
      boolean blockedByGuard) {
    return new RouteDecidedEvent(
        IdGenerator.nextId(),
        decisionId,
        conversationId,
        messageId,
        teamId,
        teamSessionId,
        taskId,
        targetMemberIds,
        chainDepth,
        ruleCode,
        blockedByGuard,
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
