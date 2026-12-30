package com.cimi.teams.task.api;

import com.cimi.teams.platform.core.event.DomainEvent;
import com.cimi.teams.platform.core.id.IdGenerator;
import java.time.Instant;
import java.util.List;

/**
 * 任务取消领域事件（{@code task.cancelled}，R27）。
 *
 * <p>供 {@code mailbox} 与 {@code guard} 模块监听，级联取消未领取 Agent 待办与在途执行，并永久拒绝后续链式唤醒。
 *
 * @param eventId 事件唯一 ID
 * @param taskId 任务 ID
 * @param rootId 根任务 ID
 * @param teamId 所属团队 ID
 * @param conversationId 任务会话 ID
 * @param cancelledSubtaskIds 被级联取消的子任务 ID 列表
 * @param reason 取消/失败原因
 * @param operatorId 操作人 ID
 * @param occurredAt 发生时间（UTC）
 */
public record TaskCancelledEvent(
    String eventId,
    String taskId,
    String rootId,
    String teamId,
    String conversationId,
    List<String> cancelledSubtaskIds,
    String reason,
    String operatorId,
    Instant occurredAt)
    implements DomainEvent {

  /** 事件类型标识。 */
  public static final String EVENT_TYPE = "task.cancelled";

  /**
   * 构造任务取消事件。
   *
   * @param taskId 任务 ID
   * @param rootId 根任务 ID
   * @param teamId 团队 ID
   * @param conversationId 任务会话 ID
   * @param cancelledSubtaskIds 被级联取消的子任务 ID 列表
   * @param reason 取消原因
   * @param operatorId 操作人 ID
   * @return 领域事件实例
   */
  public static TaskCancelledEvent of(
      String taskId,
      String rootId,
      String teamId,
      String conversationId,
      List<String> cancelledSubtaskIds,
      String reason,
      String operatorId) {
    return new TaskCancelledEvent(
        IdGenerator.nextId(),
        taskId,
        rootId,
        teamId,
        conversationId,
        cancelledSubtaskIds == null ? List.of() : List.copyOf(cancelledSubtaskIds),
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
