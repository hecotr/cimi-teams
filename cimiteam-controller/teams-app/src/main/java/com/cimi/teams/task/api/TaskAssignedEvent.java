package com.cimi.teams.task.api;

import com.cimi.teams.platform.core.event.DomainEvent;
import com.cimi.teams.platform.core.id.IdGenerator;
import java.time.Instant;

/**
 * 任务分配/认领领域事件（{@code task.assigned}）。
 *
 * <p>供 {@code mailbox} 模块在执行者为 Agent 时投递待办并唤醒执行，以及 {@code notification} 模块通知真人执行者。
 *
 * @param eventId 事件唯一 ID
 * @param taskId 任务 ID
 * @param rootId 根任务 ID
 * @param teamId 所属团队 ID
 * @param conversationId 任务会话 ID
 * @param previousAssigneeMemberId 原执行者成员 ID（可为空）
 * @param assigneeMemberId 新执行者成员 ID
 * @param assigneeType 执行者类型（{@code HUMAN} / {@code AGENT}）
 * @param operatorId 操作人 ID
 * @param occurredAt 发生时间（UTC）
 */
public record TaskAssignedEvent(
    String eventId,
    String taskId,
    String rootId,
    String teamId,
    String conversationId,
    String previousAssigneeMemberId,
    String assigneeMemberId,
    String assigneeType,
    String operatorId,
    Instant occurredAt)
    implements DomainEvent {

  /** 事件类型标识。 */
  public static final String EVENT_TYPE = "task.assigned";

  /**
   * 构造任务分配事件。
   *
   * @param taskId 任务 ID
   * @param rootId 根任务 ID
   * @param teamId 团队 ID
   * @param conversationId 任务会话 ID
   * @param previousAssigneeMemberId 原执行者成员 ID
   * @param assigneeMemberId 新执行者成员 ID
   * @param assigneeType 执行者类型
   * @param operatorId 操作人 ID
   * @return 领域事件实例
   */
  public static TaskAssignedEvent of(
      String taskId,
      String rootId,
      String teamId,
      String conversationId,
      String previousAssigneeMemberId,
      String assigneeMemberId,
      String assigneeType,
      String operatorId) {
    return new TaskAssignedEvent(
        IdGenerator.nextId(),
        taskId,
        rootId,
        teamId,
        conversationId,
        previousAssigneeMemberId,
        assigneeMemberId,
        assigneeType,
        operatorId,
        Instant.now());
  }

  @Override
  public String eventType() {
    return EVENT_TYPE;
  }

  @Override
  public String aggregateId() {
    return taskId;
  }
}
