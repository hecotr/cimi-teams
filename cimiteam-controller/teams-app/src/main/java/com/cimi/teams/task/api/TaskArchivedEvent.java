package com.cimi.teams.task.api;

import com.cimi.teams.platform.core.event.DomainEvent;
import com.cimi.teams.platform.core.id.IdGenerator;
import java.time.Instant;

/**
 * 任务归档领域事件（{@code task.archived}，TK-011 / R14）。
 *
 * <p>供 {@code im} 与 {@code workspace} 模块同步归档任务会话（并推送 {@code CONV_UPDATED{fields:["status"]}}）与 Task
 * Workspace。
 *
 * @param eventId 事件唯一 ID
 * @param taskId 根任务 ID
 * @param teamId 所属团队 ID
 * @param conversationId 任务会话 ID
 * @param workspaceId 任务工作空间 ID
 * @param operatorId 操作人 ID
 * @param occurredAt 发生时间（UTC）
 */
public record TaskArchivedEvent(
    String eventId,
    String taskId,
    String teamId,
    String conversationId,
    String workspaceId,
    String operatorId,
    Instant occurredAt)
    implements DomainEvent {

  /** 事件类型标识。 */
  public static final String EVENT_TYPE = "task.archived";

  /**
   * 构造任务归档事件。
   *
   * @param taskId 根任务 ID
   * @param teamId 团队 ID
   * @param conversationId 任务会话 ID
   * @param workspaceId 任务工作空间 ID
   * @param operatorId 操作人 ID
   * @return 领域事件实例
   */
  public static TaskArchivedEvent of(
      String taskId, String teamId, String conversationId, String workspaceId, String operatorId) {
    return new TaskArchivedEvent(
        IdGenerator.nextId(),
        taskId,
        teamId,
        conversationId,
        workspaceId,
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
