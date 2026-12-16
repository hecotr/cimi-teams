package com.cimi.teams.task.api;

import com.cimi.teams.platform.core.event.DomainEvent;
import com.cimi.teams.platform.core.id.IdGenerator;
import java.time.Instant;

/**
 * 任务创建领域事件（{@code task.created}）。
 *
 * @param eventId 事件唯一 ID
 * @param taskId 任务 ID
 * @param rootId 根任务 ID
 * @param parentId 父任务 ID（根任务为 {@code null}）
 * @param teamId 所属团队 ID
 * @param title 任务标题
 * @param status 初始状态
 * @param conversationId 任务会话 ID
 * @param workspaceId 任务工作空间 ID
 * @param operatorId 操作人 ID
 * @param occurredAt 发生时间（UTC）
 */
public record TaskCreatedEvent(
    String eventId,
    String taskId,
    String rootId,
    String parentId,
    String teamId,
    String title,
    String status,
    String conversationId,
    String workspaceId,
    String operatorId,
    Instant occurredAt)
    implements DomainEvent {

  /** 事件类型标识。 */
  public static final String EVENT_TYPE = "task.created";

  /**
   * 构造任务创建事件。
   *
   * @param taskId 任务 ID
   * @param rootId 根任务 ID
   * @param parentId 父任务 ID
   * @param teamId 团队 ID
   * @param title 任务标题
   * @param status 初始状态
   * @param conversationId 任务会话 ID
   * @param workspaceId 任务工作空间 ID
   * @param operatorId 操作人 ID
   * @return 领域事件实例
   */
  public static TaskCreatedEvent of(
      String taskId,
      String rootId,
      String parentId,
      String teamId,
      String title,
      String status,
      String conversationId,
      String workspaceId,
      String operatorId) {
    return new TaskCreatedEvent(
        IdGenerator.nextId(),
        taskId,
        rootId,
        parentId,
        teamId,
        title,
        status,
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
