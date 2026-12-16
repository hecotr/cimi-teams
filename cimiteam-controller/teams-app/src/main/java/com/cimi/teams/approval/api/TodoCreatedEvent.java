package com.cimi.teams.approval.api;

import com.cimi.teams.platform.core.event.DomainEvent;
import com.cimi.teams.platform.core.id.IdGenerator;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Objects;

/**
 * 真人待办已创建领域事件（TD-001）。
 *
 * @param eventId 事件唯一 ID
 * @param todoId 待办主键 ID
 * @param kind 待办类型
 * @param title 待办标题
 * @param teamId 所属团队 ID
 * @param taskId 关联任务 ID
 * @param activationId 关联 Activation ID
 * @param assigneeUserId 处理人用户 ID
 * @param dueAt 截止时间（北京时间）
 * @param occurredAt 事件发生时间（UTC）
 */
public record TodoCreatedEvent(
    String eventId,
    String todoId,
    String kind,
    String title,
    String teamId,
    String taskId,
    String activationId,
    String assigneeUserId,
    LocalDateTime dueAt,
    Instant occurredAt)
    implements DomainEvent {

  /** 领域事件类型常量。 */
  public static final String EVENT_TYPE = "todo.created";

  /** 紧凑构造器：校验关键字段非空。 */
  public TodoCreatedEvent {
    Objects.requireNonNull(eventId, "eventId must not be null");
    Objects.requireNonNull(todoId, "todoId must not be null");
    Objects.requireNonNull(kind, "kind must not be null");
    Objects.requireNonNull(assigneeUserId, "assigneeUserId must not be null");
    Objects.requireNonNull(occurredAt, "occurredAt must not be null");
  }

  /**
   * 构造新的待办创建领域事件。
   *
   * @param todoId 待办 ID
   * @param kind 待办类型
   * @param title 待办标题
   * @param teamId 团队 ID
   * @param taskId 任务 ID
   * @param activationId Activation ID
   * @param assigneeUserId 处理人用户 ID
   * @param dueAt 截止时间
   * @return 领域事件实例
   */
  public static TodoCreatedEvent of(
      String todoId,
      String kind,
      String title,
      String teamId,
      String taskId,
      String activationId,
      String assigneeUserId,
      LocalDateTime dueAt) {
    return new TodoCreatedEvent(
        IdGenerator.nextId(),
        todoId,
        kind,
        title,
        teamId,
        taskId,
        activationId,
        assigneeUserId,
        dueAt,
        Instant.now());
  }

  @Override
  public String eventType() {
    return EVENT_TYPE;
  }

  @Override
  public String aggregateId() {
    return todoId;
  }
}
