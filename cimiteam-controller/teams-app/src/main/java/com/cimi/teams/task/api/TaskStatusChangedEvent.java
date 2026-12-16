package com.cimi.teams.task.api;

import com.cimi.teams.platform.core.event.DomainEvent;
import com.cimi.teams.platform.core.id.IdGenerator;
import java.time.Instant;

/**
 * 任务状态变更领域事件（{@code task.status.changed}）。
 *
 * @param eventId 事件唯一 ID
 * @param taskId 任务 ID
 * @param rootId 根任务 ID
 * @param teamId 所属团队 ID
 * @param conversationId 任务会话 ID
 * @param fromStatus 变更前状态
 * @param toStatus 变更后状态
 * @param reason 变更原因（可选）
 * @param operatorId 操作人 ID
 * @param occurredAt 发生时间（UTC）
 */
public record TaskStatusChangedEvent(
    String eventId,
    String taskId,
    String rootId,
    String teamId,
    String conversationId,
    String fromStatus,
    String toStatus,
    String reason,
    String operatorId,
    Instant occurredAt)
    implements DomainEvent {

  /** 事件类型标识。 */
  public static final String EVENT_TYPE = "task.status.changed";

  /**
   * 构造任务状态变更事件。
   *
   * @param taskId 任务 ID
   * @param rootId 根任务 ID
   * @param teamId 团队 ID
   * @param conversationId 任务会话 ID
   * @param fromStatus 变更前状态
   * @param toStatus 变更后状态
   * @param reason 变更原因
   * @param operatorId 操作人 ID
   * @return 领域事件实例
   */
  public static TaskStatusChangedEvent of(
      String taskId,
      String rootId,
      String teamId,
      String conversationId,
      String fromStatus,
      String toStatus,
      String reason,
      String operatorId) {
    return new TaskStatusChangedEvent(
        IdGenerator.nextId(),
        taskId,
        rootId,
        teamId,
        conversationId,
        fromStatus,
        toStatus,
        reason,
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
