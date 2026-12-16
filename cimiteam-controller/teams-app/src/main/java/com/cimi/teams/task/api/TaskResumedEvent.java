package com.cimi.teams.task.api;

import com.cimi.teams.platform.core.event.DomainEvent;
import com.cimi.teams.platform.core.id.IdGenerator;
import java.time.Instant;

/**
 * 任务恢复领域事件（{@code task.resumed}，R27）。
 *
 * <p>供 {@code guard} 模块解除暂停期间的链式唤醒拦截。
 *
 * @param eventId 事件唯一 ID
 * @param taskId 任务 ID
 * @param rootId 根任务 ID
 * @param teamId 所属团队 ID
 * @param conversationId 任务会话 ID
 * @param resumedStatus 恢复后的任务状态
 * @param operatorId 操作人 ID
 * @param occurredAt 发生时间（UTC）
 */
public record TaskResumedEvent(
    String eventId,
    String taskId,
    String rootId,
    String teamId,
    String conversationId,
    String resumedStatus,
    String operatorId,
    Instant occurredAt)
    implements DomainEvent {

  /** 事件类型标识。 */
  public static final String EVENT_TYPE = "task.resumed";

  /**
   * 构造任务恢复事件。
   *
   * @param taskId 任务 ID
   * @param rootId 根任务 ID
   * @param teamId 团队 ID
   * @param conversationId 任务会话 ID
   * @param resumedStatus 恢复后的状态
   * @param operatorId 操作人 ID
   * @return 领域事件实例
   */
  public static TaskResumedEvent of(
      String taskId,
      String rootId,
      String teamId,
      String conversationId,
      String resumedStatus,
      String operatorId) {
    return new TaskResumedEvent(
        IdGenerator.nextId(),
        taskId,
        rootId,
        teamId,
        conversationId,
        resumedStatus,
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
