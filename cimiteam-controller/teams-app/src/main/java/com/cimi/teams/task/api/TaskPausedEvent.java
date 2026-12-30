package com.cimi.teams.task.api;

import com.cimi.teams.platform.core.event.DomainEvent;
import com.cimi.teams.platform.core.id.IdGenerator;
import java.time.Instant;

/**
 * 任务暂停领域事件（{@code task.paused}，R27）。
 *
 * <p>供 {@code mailbox} 与 {@code guard} 模块监听，落 R27 连锁取消（将 {@code chain_depth > 0} 的 READY 待办置为
 * CANCELLED、取消运行中 Turn）并在暂停期间启用 {@code No-New-Hops} 链式唤醒拦截围栏。
 *
 * @param eventId 事件唯一 ID
 * @param taskId 任务 ID
 * @param rootId 根任务 ID
 * @param teamId 所属团队 ID
 * @param conversationId 任务会话 ID
 * @param reason 暂停原因
 * @param operatorId 操作人 ID
 * @param occurredAt 发生时间（UTC）
 */
public record TaskPausedEvent(
    String eventId,
    String taskId,
    String rootId,
    String teamId,
    String conversationId,
    String reason,
    String operatorId,
    Instant occurredAt)
    implements DomainEvent {

  /** 事件类型标识。 */
  public static final String EVENT_TYPE = "task.paused";

  /**
   * 构造任务暂停事件。
   *
   * @param taskId 任务 ID
   * @param rootId 根任务 ID
   * @param teamId 团队 ID
   * @param conversationId 任务会话 ID
   * @param reason 暂停原因
   * @param operatorId 操作人 ID
   * @return 领域事件实例
   */
  public static TaskPausedEvent of(
      String taskId,
      String rootId,
      String teamId,
      String conversationId,
      String reason,
      String operatorId) {
    return new TaskPausedEvent(
        IdGenerator.nextId(),
        taskId,
        rootId,
        teamId,
        conversationId,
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
